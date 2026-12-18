import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {createHash} from 'node:crypto';
import {fileURLToPath} from 'node:url';

const app = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
test('vendored Android engine matches preserved source, including models and native libraries', () => {
  const engine = path.join(app, 'modules/swish-training/android/engine');
  const manifest = JSON.parse(fs.readFileSync(path.join(engine, 'SOURCE.json'), 'utf8'));
  for (const [file, hash] of Object.entries(manifest.files)) {
    for (const location of [path.join(engine, file), path.join(app, '../mobile-android/app/src/main', file)])
      assert.equal(createHash('sha256').update(fs.readFileSync(location)).digest('hex'), hash, file);
  }
});
test('Expo package can coexist with original Android APK', () => {
  const config = JSON.parse(fs.readFileSync(path.join(app, 'app.json'), 'utf8')).expo;
  assert.equal(config.android.package, 'com.swishai.island.expo');
  assert.notEqual(config.android.package, 'com.swishai.mobile');
  assert.equal(config.orientation, 'portrait');
  assert.equal(config.android.allowBackup, false);
});
