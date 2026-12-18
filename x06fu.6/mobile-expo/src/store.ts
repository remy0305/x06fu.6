import * as SQLite from 'expo-sqlite';
import { Directory, File, Paths } from 'expo-file-system';
import { Platform } from 'react-native';
import { freeGoal, localDay, playerName, retentionMs, validateEdit, validateGoal, videoName, type Goal,
  type Player, type Session, type ShotPoint } from './domain';
import { schema, goalsSchema } from './schema';
import { trainingModule } from './nativeTraining';

export type Edit = Pick<Session, 'player_id' | 'day' | 'title' | 'note' | 'shots' | 'made' | 'duration_ms'>;
export type VideoJob = {player_id: number; server: string; job: string; started_at: number; goal: string};
export class TrainingStore {
  private constructor(private db: SQLite.SQLiteDatabase, private videos: Directory) {}
  static async open() {
    if (Platform.OS === 'android' && !trainingModule) throw Error('請安裝 Expo 開發版；Expo Go 無法載入原生 AI 引擎。');
    const storage = await trainingModule?.initialize();
    const db = await SQLite.openDatabaseAsync('training.db', {}, storage?.databaseDirectory);
    try {
      await db.execAsync('PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000;');
      const version = (await db.getFirstAsync<{user_version: number}>('PRAGMA user_version'))!.user_version;
      if (version === 0) {
        await db.withExclusiveTransactionAsync(async tx => { await tx.execAsync(schema); });
      } else if (version !== 3) throw Error(`資料庫版本 ${version} 不相容，請保留資料並更新 App。`);
      await db.execAsync(goalsSchema);
      await db.execAsync(`CREATE TABLE IF NOT EXISTS expo_video_jobs (
        player_id INTEGER PRIMARY KEY REFERENCES players(id), server TEXT NOT NULL, job TEXT NOT NULL UNIQUE,
        started_at INTEGER NOT NULL, goal TEXT NOT NULL)`);
      await db.runAsync("UPDATE sessions SET state='interrupted' WHERE state='active'");
      const videos = storage ? new Directory(storage.videoDirectory) : new Directory(Paths.document, 'training-videos');
      const store = new TrainingStore(db, videos);
      await store.purgeExpired();
      return store;
    } catch (error) { await db.closeAsync(); throw error; }
  }
  players() { return this.db.getAllAsync<Player>('SELECT id,name FROM players ORDER BY id'); }
  videoJob(player: number) {
    return this.db.getFirstAsync<VideoJob>('SELECT * FROM expo_video_jobs WHERE player_id=?', player);
  }
  async addVideoJob(player: number, server: string, job: string, goal: Goal) {
    await this.db.runAsync('INSERT INTO expo_video_jobs VALUES (?,?,?,?,?)',
      player, server, job, Date.now(), JSON.stringify(validateGoal(goal)));
  }
  async forgetVideoJob(job: string) {
    await this.db.runAsync('DELETE FROM expo_video_jobs WHERE job=?', job);
  }
  async finishVideoJob(job: VideoJob, shots: number, made: number, ms: number, downloaded: File) {
    const goal = validateGoal(JSON.parse(job.goal));
    const day = localDay(new Date(job.started_at));
    const title = '投籃影片分析';
    validateEdit({player_id: job.player_id, day, title, note: '', shots, made, duration_ms: ms});
    if (!downloaded.exists || downloaded.size <= 0 || ms <= 0) throw Error('影片或分析結果不完整。');
    this.videos.create({intermediates: true, idempotent: true});
    let copied: File | undefined;
    try {
      await this.db.withExclusiveTransactionAsync(async tx => {
        const removed = await tx.runAsync('DELETE FROM expo_video_jobs WHERE job=? AND player_id=?', job.job, job.player_id);
        if (!removed.changes) return;
        const row = await tx.runAsync(`INSERT INTO sessions(player_id,started_at,ended_at,day,shots,made,duration_ms,state,title,
          goal_shots,goal_made,goal_seconds,goal_all) VALUES (?,?,?,?,?,?,?,'saved',?,?,?,?,?)`,
          job.player_id, job.started_at, job.started_at + ms, day, shots, made, ms, title,
          goal.shots, goal.made, goal.seconds, +goal.all);
        const name = `training-${row.lastInsertRowId}.mp4`;
        const target = new File(this.videos, name);
        copied = target;
        await downloaded.copy(target, {overwrite: true});
        await tx.runAsync('UPDATE sessions SET video=? WHERE id=?', name, row.lastInsertRowId);
      });
    } catch (error) {
      if (copied?.exists) copied.delete();
      throw error;
    }
  }
  async savePlayer(raw: string, id?: number) {
    const name = playerName(raw);
    if (id === undefined) await this.db.runAsync('INSERT INTO players(name) VALUES (?)', name);
    else if ((await this.db.runAsync('UPDATE players SET name=? WHERE id=?', name, id)).changes !== 1) throw Error('找不到球員');
  }
  results(playerId: number) {
    return this.db.getAllAsync<Session>("SELECT * FROM sessions WHERE player_id=? AND deleted_at=0 AND state!='active' ORDER BY day DESC,started_at DESC,id DESC", playerId);
  }
  trash() { return this.db.getAllAsync<Session>('SELECT * FROM sessions WHERE deleted_at>0 ORDER BY deleted_at DESC'); }
  async edit(id: number, input: Edit) {
    validateEdit(input);
    const v = input;
    const result = await this.db.runAsync("UPDATE sessions SET player_id=?,day=?,title=?,note=?,shots=?,made=?,duration_ms=?,edited=1 WHERE id=? AND deleted_at=0 AND state!='active'",
      v.player_id, v.day, v.title.trim(), v.note, v.shots, v.made, v.duration_ms, id);
    if (result.changes !== 1) throw Error('這筆紀錄目前無法編輯');
  }
  async remove(id: number) {
    const result = await this.db.runAsync("UPDATE sessions SET deleted_at=?,state='saved' WHERE id=? AND deleted_at=0 AND state!='active'", Date.now(), id);
    if (result.changes !== 1) throw Error('這筆紀錄目前無法刪除');
  }
  async restore(id: number, now = Date.now()) {
    const result = await this.db.runAsync('UPDATE sessions SET deleted_at=0 WHERE id=? AND deleted_at>0 AND deleted_at>?', id, now - retentionMs);
    if (result.changes !== 1) throw Error('紀錄已過 30 天還原期限或不存在');
  }
  async purgeExpired(now = Date.now()) {
    const rows = await this.db.getAllAsync<Session>('SELECT * FROM sessions WHERE deleted_at>0 AND deleted_at<=?', now - retentionMs);
    for (const row of rows) {
      if (row.video) {
        if (!videoName(row.video)) throw Error('無效的影片路徑，已保留紀錄');
        const file = new File(this.videos, row.video);
        if (file.exists) file.delete();
      }
      await this.db.runAsync('DELETE FROM sessions WHERE id=? AND deleted_at=?', row.id, row.deleted_at);
    }
  }
  points(id: number) { return this.db.getAllAsync<ShotPoint>('SELECT shot_id,x,y,outcome,reason FROM shot_points WHERE session_id=? ORDER BY shot_id', id); }
  async dayPoints(player: number, day: string) {
    return this.db.getAllAsync<ShotPoint>(`SELECT p.shot_id,p.x,p.y,p.outcome,p.reason FROM shot_points p JOIN sessions s ON s.id=p.session_id
      WHERE s.player_id=? AND s.day=? AND s.deleted_at=0 AND s.state!='active' ORDER BY s.started_at,p.shot_id`, player, day);
  }
  async goal(player: number): Promise<{goal: Goal; court: boolean}> {
    const row = await this.db.getFirstAsync<{shots: number; made: number; seconds: number; all_required: number; court: number}>('SELECT * FROM expo_goals WHERE player_id=?', player);
    return row ? { goal: {shots: row.shots, made: row.made, seconds: row.seconds, all: !!row.all_required}, court: !!row.court }
      : { goal: {...freeGoal}, court: true };
  }
  async saveGoal(player: number, goal: Goal, court: boolean) {
    validateGoal(goal);
    await this.db.runAsync(`INSERT INTO expo_goals(player_id,shots,made,seconds,all_required,court) VALUES (?,?,?,?,?,?)
      ON CONFLICT(player_id) DO UPDATE SET shots=excluded.shots,made=excluded.made,seconds=excluded.seconds,all_required=excluded.all_required,court=excluded.court`,
      player, goal.shots, goal.made, goal.seconds, +goal.all, +court);
  }
  videoUri(name: string): string {
    if (!videoName(name)) throw Error('無效的影片路徑');
    const file = new File(this.videos, name);
    if (!file.exists) throw Error('找不到這輪的影片');
    return file.uri;
  }
}

// One connection across React re-renders and Strict Mode effect replays.
let opening: Promise<TrainingStore> | undefined;
export function openStore() {
  return opening ??= TrainingStore.open().catch(error => { opening = undefined; throw error; });
}
