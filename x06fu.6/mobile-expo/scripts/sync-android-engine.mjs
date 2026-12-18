import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {createHash} from 'node:crypto';

const app = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const source = path.resolve(app, '../mobile-android/app/src/main');
const destination = path.join(app, 'modules/swish-training/android/engine');
const files = {};
for (const directory of ['java', 'res', 'assets', 'jniLibs']) {
  const from = path.join(source, directory);
  fs.cpSync(from, path.join(destination, directory), {recursive:true});
  function hashFiles(folder) {
    for (const item of fs.readdirSync(folder, {withFileTypes:true})) {
      const full = path.join(folder, item.name);
      if (item.isSymbolicLink()) throw Error(`Native engine must not contain symbolic links: ${full}`);
      if (item.isDirectory()) hashFiles(full);
      else files[path.relative(destination, full).replaceAll('\\', '/')] = createHash('sha256').update(fs.readFileSync(full)).digest('hex');
    }
  }
  hashFiles(path.join(destination, directory));
}
fs.writeFileSync(path.join(destination, 'SOURCE.json'), JSON.stringify({source:'mobile-android 1.5.0 / schema 3', files}, null, 2)+'\n');
console.log(`Copied ${Object.keys(files).length} original engine files. Original project and APKs were not changed.`);
