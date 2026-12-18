import { registerHooks } from 'node:module';
import { DatabaseSync } from 'node:sqlite';
import { mkdtempSync, mkdirSync, existsSync, writeFileSync, unlinkSync, statSync, copyFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import test from 'node:test';
import assert from 'node:assert/strict';

// Run the actual repository against SQLite and a private temporary filesystem.
const root = mkdtempSync(path.join(tmpdir(), 'swish-expo-'));
class Directory {
  constructor(...parts) { this.path = path.join(...parts.map(p => p.path ?? p)); this.uri = pathToFileURL(this.path).href; }
  create() { mkdirSync(this.path, {recursive:true}); }
}
class File {
  constructor(dir, name) { this.path = path.join(dir.path, name); this.uri = pathToFileURL(this.path).href; }
  get exists() { return existsSync(this.path); }
  get size() { return statSync(this.path).size; }
  async copy(target) { copyFileSync(this.path, target.path); }
  delete() { unlinkSync(this.path); }
}
let raw;
globalThis.__swishSQLite = {
  async openDatabaseAsync(name) {
    raw = new DatabaseSync(path.join(root, name));
    const db = {
      async execAsync(sql) { raw.exec(sql); },
      async getFirstAsync(sql, ...args) { return raw.prepare(sql).get(...args); },
      async getAllAsync(sql, ...args) { return raw.prepare(sql).all(...args); },
      async runAsync(sql, ...args) {
        const {changes, lastInsertRowid} = raw.prepare(sql).run(...args);
        return {changes, lastInsertRowId: lastInsertRowid};
      },
      async closeAsync() { raw.close(); },
      async withExclusiveTransactionAsync(body) {
        raw.exec('BEGIN');
        try { await body(db); raw.exec('COMMIT'); } catch (e) { raw.exec('ROLLBACK'); throw e; }
      },
    };
    return db;
  },
};
globalThis.__swishFiles = {Directory, File, Paths: {document: root}};
registerHooks({resolve(specifier, context, next) {
  const shims = {
    'expo-sqlite': 'export const openDatabaseAsync=globalThis.__swishSQLite.openDatabaseAsync;',
    'expo-file-system': 'export const {Directory,File,Paths}=globalThis.__swishFiles;',
    'react-native': "export const Platform={OS:'ios'};",
    './nativeTraining': 'export const trainingModule=null;',
  };
  if (shims[specifier]) return {url: 'data:text/javascript,' + encodeURIComponent(shims[specifier]), shortCircuit: true};
  if (specifier.startsWith('.') && context.parentURL?.endsWith('.ts') && !path.extname(specifier))
    return next(specifier + '.ts', context);
  return next(specifier, context);
}});
const {TrainingStore} = await import('../src/store.ts');
const {retentionMs} = await import('../src/domain.ts');
const store = await TrainingStore.open();

test('real repository round trip: player/goal/edit/soft delete/restore/expiry retains videos and points', async () => {
  await store.savePlayer('小島');
  await assert.rejects(store.savePlayer('小島'));
  const [player] = await store.players();
  await store.savePlayer('球員一', player.id);
  const goal = {shots: 10, made: 5, seconds: 60, all: false};
  await store.saveGoal(player.id, goal, true);
  assert.deepEqual(await store.goal(player.id), {goal, court: true});
  raw.prepare("INSERT INTO sessions(player_id,started_at,ended_at,day,shots,made,state,video) VALUES (?,1,2,'2026-10-19',10,5,'saved','training-1.mp4')").run(player.id);
  raw.prepare("INSERT INTO shot_points VALUES (1,1,2,3,'確認進球','')").run();
  mkdirSync(path.join(root, 'training-videos'));
  const video = path.join(root, 'training-videos', 'training-1.mp4'); writeFileSync(video, 'test-owned-video');
  const edit = {player_id: player.id, day:'2026-10-18', title:'修正', note:'漏算', shots:12, made:6, duration_ms:120000};
  await store.edit(1, edit);
  assert.equal((await store.results(player.id))[0].shots, 12);
  assert.equal((await store.points(1)).length, 1);
  await assert.rejects(store.edit(1, {...edit, made:13}));
  await store.remove(1);
  assert.equal((await store.results(player.id)).length, 0);
  const [trash] = await store.trash();
  await store.purgeExpired(trash.deleted_at + retentionMs - 1);
  assert.equal(existsSync(video), true);
  assert.equal((await store.points(1)).length, 1);
  await store.restore(1, trash.deleted_at + retentionMs - 1);
  assert.equal((await store.results(player.id)).length, 1);
  await store.remove(1);
  const [again] = await store.trash();
  await assert.rejects(store.restore(1, again.deleted_at + retentionMs));
  await store.purgeExpired(again.deleted_at + retentionMs);
  assert.equal(existsSync(video), false);
  assert.equal((await store.trash()).length, 0);
  assert.equal((await store.points(1)).length, 0);
});
test('foreign key validation and invalid video paths preserve records and files', async () => {
  await assert.rejects(store.saveGoal(999, {shots:1,made:0,seconds:0,all:true}, false));
  const [{id}] = await store.players();
  raw.prepare("INSERT INTO sessions(player_id,started_at,ended_at,day,state,video,deleted_at) VALUES (?,1,2,'2026-10-19','saved','../outside.mp4',1)").run(id);
  const outside = path.join(root, 'outside.mp4'); writeFileSync(outside, 'keep');
  await assert.rejects(store.purgeExpired(retentionMs + 1), /路徑/);
  assert.equal(existsSync(outside), true);
  assert.equal((await store.trash()).length, 1);
});

test('iPhone import resumes, rolls back on a failed copy and saves the result once', async () => {
  await store.savePlayer('iPhone');
  const player = (await store.players()).find(p => p.name === 'iPhone').id;
  const goal = {shots: 4, made: 2, seconds: 0, all: true};
  await store.addVideoJob(player, 'http://192.168.1.2:8000', 'test-job', goal);
  const job = await store.videoJob(player);
  const movie = new File(new Directory(root), 'input.mp4');
  writeFileSync(movie.path, 'movie');
  await assert.rejects(store.finishVideoJob(job, 3, 4, 4000, movie));
  await assert.rejects(store.finishVideoJob(job, 4, 2, 4000, {exists:true, size:1, copy:async () => {throw Error('disk full');}}));
  assert.equal((await store.results(player)).length, 0);
  assert.equal((await store.videoJob(player)).job, job.job);
  await store.finishVideoJob(job, 4, 2, 4000, movie);
  await store.finishVideoJob(job, 4, 2, 4000, movie);
  const rows = await store.results(player);
  assert.equal(rows.length, 1);
  assert.deepEqual([rows[0].shots, rows[0].made, rows[0].duration_ms, rows[0].goal_shots], [4, 2, 4000, 4]);
  assert.match(store.videoUri(rows[0].video), /training-\d+\.mp4$/);
  assert.ok(!(await store.videoJob(player)));
});
