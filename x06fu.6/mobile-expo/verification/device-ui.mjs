import {execFileSync} from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const folder = path.dirname(fileURLToPath(import.meta.url));
const executable = path.resolve(folder, '../../mobile-android/.tools/sdk/platform-tools/adb.exe');
const [action, serial, selector, value] = process.argv.slice(2);
if (!serial || !/^[A-Za-z0-9:-]+$/.test(serial)) throw Error('Pass an authorized device serial');
const adb = (...args) => execFileSync(executable, ['-s', serial, ...args], {encoding:'utf8', timeout:30000});
function nodes() {
  const remote = '/sdcard/swish-expo-20261020-qa.xml';
  adb('shell', 'uiautomator', 'dump', remote);
  const xml = adb('shell', 'cat', remote);
  adb('shell', 'rm', remote);
  fs.writeFileSync(path.join(folder, 'current.xml'), xml);
  const decode = s => s.replaceAll('&quot;', '"').replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&amp;', '&');
  return [...xml.matchAll(/<node\s+([^>]+)>/g)].map(match => Object.fromEntries(
    [...match[1].matchAll(/([\w-]+)="([^"]*)"/g)].map(([, key, text]) => [key, decode(text)])));
}
function find(current, text) {
  const exact = current.filter(n => n.text === text || n['content-desc'] === text);
  const partial = current.filter(n => n.text?.includes(text) || n['content-desc']?.includes(text));
  const target = exact.find(n => n.clickable === 'true') ?? exact[0]
    ?? partial.find(n => n.clickable === 'true') ?? partial[0];
  if (!target) throw Error(`No visible control: ${text}`);
  if (target.enabled === 'false') throw Error(`Control is not ready: ${text}`);
  if (target.package !== 'com.swishai.island.expo' && target.package !== 'com.google.android.permissioncontroller')
    throw Error(`Refusing interaction outside test app: ${target.package}`);
  return target;
}
function tap(target) {
  const bounds = target.bounds.match(/\[(\d+),(\d+)\]\[(\d+),(\d+)\]/)?.slice(1).map(Number);
  if (!bounds) throw Error('Missing bounds');
  if (bounds[2] <= bounds[0] || bounds[3] <= bounds[1]) throw Error('Control is outside the visible area');
  adb('shell', 'input', 'tap', String(Math.floor((bounds[0]+bounds[2])/2)), String(Math.floor((bounds[1]+bounds[3])/2)));
}
if (action === 'dump') {
  console.log(JSON.stringify(nodes().filter(n => n.text || n['content-desc']).map(n => ({text:n.text, desc:n['content-desc'], type:n.class, bounds:n.bounds, enabled:n.enabled, package:n.package})), null, 2));
} else if (action === 'tap') tap(find(nodes(), selector));
else if (action === 'fill') {
  if (!/^[A-Za-z0-9_.:-]+$/.test(value)) throw Error('Use safe ASCII fixture values');
  const target = find(nodes().filter(n => n.class === 'android.widget.EditText'), selector);
  if (target.class !== 'android.widget.EditText') throw Error('Expected an editable field');
  tap(target);
  adb('shell', 'input', 'keyevent', '123');
  adb('shell', 'input', 'keyevent', ...Array.from({length:Math.min(200, [...target.text].length+2)}, () => '67'));
  adb('shell', 'input', 'text', value);
} else if (action === 'shot') {
  if (!/^[a-z0-9_-]+$/.test(selector)) throw Error('Use a test screenshot name');
  const remote = '/sdcard/swish-expo-20261020-qa.png';
  adb('shell', 'screencap', '-p', remote);
  adb('pull', remote, path.join(folder, `${selector}.png`));
  adb('shell', 'rm', remote);
} else throw Error('Actions: dump, tap, fill, shot');
