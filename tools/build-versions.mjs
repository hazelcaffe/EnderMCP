// Builds several Minecraft versions one after the other: node tools/build-versions.mjs [1.20.1 1.21.4 ...]
// Without versions it builds every one in versions/. The jars go to build/release/<version>.
import { spawnSync } from 'node:child_process';
import { readdirSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const known = readdirSync(path.join(root, 'versions')).filter(f => f.endsWith('.properties')).map(f => f.slice(0, -'.properties'.length));
const wanted = process.argv.slice(2);
const unknown = wanted.filter(v => !known.includes(v));
if (unknown.length) {
  console.error(`No file in versions/ for ${unknown.join(', ')}. Known: ${known.join(', ')}`);
  process.exit(1);
}
const failed = [];
for (const version of wanted.length ? wanted : known) {
  console.log(`\n==== Minecraft ${version} ====`);
  const windows = process.platform === 'win32';
  const run = spawnSync(windows ? '.\\gradlew.bat' : './gradlew', ['buildAll', `-Pmc=${version}`, '--console=plain', '--quiet'], { cwd: root, stdio: 'inherit', shell: windows });
  if (run.status !== 0) failed.push(version);
}
console.log(failed.length ? `\nFailed: ${failed.join(', ')}` : '\nAll built.');
process.exit(failed.length ? 1 : 0);
