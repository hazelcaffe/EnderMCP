// Looks up mods with everything they require on Modrinth and pins file, address and checksum in mods.lock.json:
// node resolve-mods.mjs 1.21.1 neoforge ae2 create     Only addresses are stored here, never the mods themselves.
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import { createHash } from 'node:crypto';
import path from 'node:path';

const LOCK = path.join(import.meta.dirname, 'mods.lock.json');
const API = 'https://api.modrinth.com/v2/';
const get = async p => {
  const r = await fetch(API + p, { headers: { 'User-Agent': 'mod-version-check' } });
  if (!r.ok) throw new Error(`${r.status} for ${p}`);
  return r.json();
};
const [mc, loader, ...wanted] = process.argv.slice(2);
const lock = existsSync(LOCK) ? JSON.parse(readFileSync(LOCK, 'utf8')) : {};
const seen = new Map();

/** Baritone (LGPL-3.0) is only on GitHub, without checksums, so this downloads it once to compute one. */
async function baritone(version) {
  const file = `baritone-api-${loader}-${version}.jar`, url = `https://github.com/cabaletta/baritone/releases/download/v${version}/${file}`;
  const r = await fetch(url);
  if (!r.ok) throw new Error(`${r.status} for ${url}`);
  const data = Buffer.from(await r.arrayBuffer());
  lock[`baritone@${mc}-${loader}`] = { version, file, url, size: data.length, sha512: createHash('sha512').update(data).digest('hex'), deps: [] };
  console.log(`baritone@${mc}-${loader}  ${version}`);
}

/** Adds a mod, given as slug or slug=version number, and returns its key. */
async function add(what, versionId) {
  const [slug, number] = what.split('=');
  const project = await get('project/' + slug);
  if (seen.has(project.id)) return seen.get(project.id);
  const key = `${project.slug}@${mc}-${loader}`;
  seen.set(project.id, key);
  const all = await get(`project/${project.id}/version?game_versions=["${mc}"]&loaders=["${loader}"]`);
  const v = versionId ? await get('version/' + versionId) : number ? all.find(x => x.version_number === number)
    : all.find(x => x.version_type === 'release') ?? all[0];
  if (!v) throw new Error(`${slug} has no ${number ?? 'version'} for ${mc} on ${loader}`);
  const f = v.files.find(x => x.primary) ?? v.files[0];
  const deps = [];
  for (const d of v.dependencies) if (d.dependency_type === 'required' && (d.project_id || d.version_id))
    deps.push(await add(d.project_id ?? (await get('version/' + d.version_id)).project_id, undefined).catch(e => { console.log(`  ${key}: dependency left out: ${e.message}`); return null; }));
  lock[key] = { version: v.version_number, file: f.filename, url: f.url, size: f.size, sha512: f.hashes.sha512, deps: deps.filter(Boolean) };
  console.log(`${key}  ${v.version_number}  ${f.filename}  ${(f.size / 1e6).toFixed(1)} MB${deps.length ? '  needs ' + deps.join(', ') : ''}`);
  return key;
}

for (const w of wanted) await (w.startsWith('baritone=') ? baritone(w.slice(9)) : add(w));
writeFileSync(LOCK, JSON.stringify(Object.fromEntries(Object.entries(lock).sort(([a], [b]) => a < b ? -1 : 1)), null, 1) + '\n');
