// Copies the jars that the website doesn't take from GitHub to the owner's file server: node tools/upload-old-versions.mjs [--from <folder>]
// The folder has one folder per Minecraft version, as build/release does, or is what `gh run download` made of a Build run. STORAGE_DIR is where the storage is mounted.
import { copyFileSync, existsSync, mkdirSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import { downloads } from './site.mjs';

const root = path.resolve(import.meta.dirname, '..');
const from = process.argv.includes('--from') ? process.argv[process.argv.indexOf('--from') + 1] : path.join(root, 'build', 'release');
const storage = process.env.STORAGE_DIR ?? 'S:/files/unlisted/endermcp_mod';
if (!existsSync(path.dirname(storage))) throw new Error(`The storage is not mounted: ${path.dirname(storage)} is missing`);
let missing = 0, same = 0;
for (const d of downloads.filter(d => !d.github)) {
  const source = [d.build, 'endermcp-jars-' + d.build].map(dir => path.join(from, dir, d.file)).find(f => existsSync(f)), target = path.join(storage, d.release, d.build, d.file);
  if (!source) { console.log('No jar built:', d.file); missing++; continue; }
  if (existsSync(target) && statSync(target).size === statSync(source).size && readFileSync(target).equals(readFileSync(source))) { same++; continue; }
  mkdirSync(path.dirname(target), { recursive: true });
  copyFileSync(source, target);
  console.log('Copied', d.file);
}
console.log(`${same} were there already, ${missing} are missing`);
