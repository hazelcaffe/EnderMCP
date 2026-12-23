// A small offline launcher for tests. It installs Minecraft and each mod loader under .mc-test/ in this project and
// runs the finished release jars there. It never reads or writes the real .minecraft folder and never signs in.
import { spawn, spawnSync } from 'node:child_process';
import { createWriteStream, existsSync } from 'node:fs';
import { cp, mkdir, readdir, readFile, rm, writeFile } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { download, json, pool } from './net.mjs';
import { MC, QUILT_LOADER, WORK, jarFor, props } from './versions.mjs';

const HOME = path.join(WORK, 'home');
const LIBS = path.join(HOME, 'libraries');
export const JAVA = process.env.MCMCP_TEST_JAVA
  ?? (process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', 'java') : 'java');

const mavenPath = name => {
  const [coords, ext = 'jar'] = name.split('@');
  const [g, a, v, c] = coords.split(':');
  return `${g.replaceAll('.', '/')}/${a}/${v}/${a}-${v}${c ? '-' + c : ''}.${ext}`;
};
const OS = { win32: 'windows', darwin: 'osx', linux: 'linux' }[process.platform];
const allowed = rules => !rules || rules.reduce((ok, r) => {
  const match = (!r.os?.name || r.os.name === OS) && (!r.os?.arch || r.os.arch === (process.arch === 'ia32' ? 'x86' : process.arch)) && !r.features;
  return match ? r.action === 'allow' : ok;
}, false);

async function saveVersion(v) {
  const file = path.join(HOME, 'versions', v.id, v.id + '.json');
  await mkdir(path.dirname(file), { recursive: true });
  await writeFile(file, JSON.stringify(v));
  return v.id;
}

async function vanilla() {
  const file = path.join(HOME, 'versions', MC, MC + '.json');
  if (!existsSync(file)) {
    const manifest = await json('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json');
    const entry = manifest.versions.find(v => v.id === MC);
    await download(entry.url, file, { sha1: entry.sha1 });
  }
  const v = JSON.parse(await readFile(file, 'utf8'));
  await download(v.downloads.client.url, path.join(HOME, 'versions', MC, MC + '.jar'), v.downloads.client);
  const index = path.join(HOME, 'assets', 'indexes', v.assetIndex.id + '.json');
  await download(v.assetIndex.url, index, v.assetIndex);
  const done = path.join(HOME, 'assets', '.complete-' + v.assetIndex.id);
  if (!existsSync(done)) {
    const objects = Object.values(JSON.parse(await readFile(index, 'utf8')).objects);
    await pool(objects, 48, o => download(`https://resources.download.minecraft.net/${o.hash.slice(0, 2)}/${o.hash}`,
      path.join(HOME, 'assets', 'objects', o.hash.slice(0, 2), o.hash), { sha1: o.hash }));
    await writeFile(done, '');
  }
}

async function runInstaller(url, prefix) {
  const versions = path.join(HOME, 'versions');
  const find = async () => (await readdir(versions)).find(d => d.startsWith(prefix) && existsSync(path.join(versions, d, d + '.json')));
  const jar = path.join(WORK, 'installers', path.basename(url));
  // Written only after success, so an interrupted install is repeated.
  if (existsSync(jar + '.installed')) return find();
  await download(url, jar);
  // The installers insist on a launcher profile file. This one is ours, inside .mc-test.
  await writeFile(path.join(HOME, 'launcher_profiles.json'), JSON.stringify({ profiles: {}, settings: {}, version: 3 }));
  const r = spawnSync(JAVA, ['-jar', jar, '--installClient', HOME], { cwd: path.dirname(jar), encoding: 'utf8', maxBuffer: 1 << 28 });
  if (r.status !== 0) throw new Error(`Installer failed: ${(r.stdout + r.stderr).slice(-1500)}`);
  await writeFile(jar + '.installed', '');
  return find();
}

async function installLoader(loader) {
  switch (loader) {
    case 'fabric': return saveVersion(await json(`https://meta.fabricmc.net/v2/versions/loader/${MC}/${props.fabric_loader_version}/profile/json`));
    case 'quilt': return saveVersion(await json(`https://meta.quiltmc.org/v3/versions/loader/${MC}/${QUILT_LOADER}/profile/json`));
    case 'neoforge': return runInstaller(`https://maven.neoforged.net/releases/net/neoforged/neoforge/${props.neoforge_version}/neoforge-${props.neoforge_version}-installer.jar`, 'neoforge-');
    case 'forge': return runInstaller(`https://maven.minecraftforge.net/net/minecraftforge/forge/${MC}-${props.forge_version}/forge-${MC}-${props.forge_version}-installer.jar`, `${MC}-forge-`);
    default: throw new Error('Unknown loader ' + loader);
  }
}

/** Reads a version file, merged over the one it inherits from. The child's libraries win. */
async function resolveVersion(id) {
  const v = JSON.parse(await readFile(path.join(HOME, 'versions', id, id + '.json'), 'utf8'));
  if (!v.inheritsFrom) return v;
  const parent = await resolveVersion(v.inheritsFrom);
  return {
    ...parent, ...v, libraries: [...v.libraries, ...parent.libraries],
    arguments: {
      jvm: [...parent.arguments.jvm, ...(v.arguments?.jvm ?? [])],
      game: [...parent.arguments.game, ...(v.arguments?.game ?? [])],
    },
  };
}

async function classpath(version) {
  const seen = new Set(), files = [];
  const wanted = version.libraries.filter(l => allowed(l.rules)).filter(l => {
    const p = l.name.split(':');
    const key = [p[0], p[1], p[3] ?? ''].join(':');
    return !seen.has(key) && seen.add(key);
  });
  await pool(wanted, 16, async lib => {
    const rel = lib.downloads?.artifact?.path ?? mavenPath(lib.name);
    const file = path.join(LIBS, rel);
    const url = lib.downloads?.artifact?.url || (lib.url ? new URL(rel, lib.url).href : null);
    if (url) await download(url, file, { sha1: lib.downloads?.artifact?.sha1 });
    else if (!existsSync(file)) throw new Error('No source for library ' + lib.name);
  });
  for (const lib of wanted) files.push(path.join(LIBS, lib.downloads?.artifact?.path ?? mavenPath(lib.name)));
  // Like the official launcher: the game jar carries the loader version's name. NeoForge relies on that.
  const gameJar = path.join(HOME, 'versions', version.id, version.id + '.jar');
  if (!existsSync(gameJar)) await cp(path.join(HOME, 'versions', MC, MC + '.jar'), gameJar);
  return [...files, gameJar];
}

const FABRIC_API = () => ({
  url: `https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/${props.fabric_api_version}/fabric-api-${props.fabric_api_version}.jar`,
  file: `fabric-api-${props.fabric_api_version}.jar`,
});

const OPTIONS = {
  version: 3955, onboardAccessibility: false, tutorialStep: 'none', skipMultiplayerWarning: true, narrator: 0, joinedFirstServer: true,
  soundCategory_master: 0.0, renderDistance: 6, simulationDistance: 5, maxFps: 60, guiScale: 2, enableVsync: false, autoJump: false,
};

/** Creates a fresh game folder for one loader, with this project's jar and any extra mods in it. */
export async function prepareInstance(loader, { name = loader, mods = [], config = {}, options = {}, withMod = true } = {}) {
  await vanilla();
  const versionId = await installLoader(loader);
  const dir = path.join(WORK, 'instances', name);
  await rm(dir, { recursive: true, force: true });
  await mkdir(path.join(dir, 'mods'), { recursive: true });
  await mkdir(path.join(dir, 'config', 'mcmcp'), { recursive: true });
  await writeFile(path.join(dir, 'options.txt'), Object.entries({ ...OPTIONS, ...options }).map(([k, v]) => `${k}:${v}`).join('\n') + '\n');
  await writeFile(path.join(dir, 'config', 'mcmcp', 'config.json'), JSON.stringify(config, null, 2));
  if (withMod) await cp(jarFor(loader), path.join(dir, 'mods', path.basename(jarFor(loader))));
  const extra = [...mods];
  if (loader === 'fabric' || loader === 'quilt') extra.push(FABRIC_API());
  for (const m of extra) {
    if (m.path) { await cp(m.path, path.join(dir, 'mods', path.basename(m.path))); continue; }
    const cached = await download(m.url, path.join(WORK, 'mod-cache', m.file), { sha512: m.sha512 });
    await cp(cached, path.join(dir, 'mods', m.file));
  }
  return { loader, dir, versionId };
}

/** Several test runs may go on at once. A game that starts without enough memory slows the whole computer down. */
async function waitForMemory(gigabytes = 4, minutes = 5) {
  for (let i = 0; os.freemem() < gigabytes * 2 ** 30 && i < minutes * 12; i++) {
    if (i === 0) console.log(`  (waiting for ${gigabytes} GB of free memory)`);
    await new Promise(r => setTimeout(r, 5000));
  }
}

/** Starts the game. Returns the process and its log file. */
export async function launch(instance, { world, server, width = 1280, height = 720, jvm = [], username = 'McMcpTest' } = {}) {
  await waitForMemory();
  const v = await resolveVersion(instance.versionId);
  const cp_ = await classpath(v);
  const natives = path.join(instance.dir, 'natives');
  await mkdir(natives, { recursive: true });
  const vars = {
    auth_player_name: username, version_name: instance.versionId, game_directory: instance.dir, assets_root: path.join(HOME, 'assets'),
    assets_index_name: v.assetIndex.id, auth_uuid: '00000000-0000-3000-8000-000000000001', auth_access_token: '0', clientid: '0', auth_xuid: '0',
    user_type: 'legacy', version_type: 'release', natives_directory: natives, launcher_name: 'mcmcp-test', launcher_version: '1',
    classpath: cp_.join(path.delimiter), library_directory: LIBS, classpath_separator: path.delimiter,
  };
  const fill = args => args.flatMap(a => typeof a === 'string' ? [a] : allowed(a.rules) ? [a.value].flat() : [])
    .map(s => s.replace(/\$\{(\w+)\}/g, (m, k) => vars[k] ?? m));
  const args = [
    '-Xmx2G', '-Xms512M', ...jvm, ...fill(v.arguments.jvm), v.mainClass, ...fill(v.arguments.game),
    '--width', String(width), '--height', String(height),
    ...(world ? ['--quickPlaySingleplayer', world] : []), ...(server ? ['--quickPlayMultiplayer', server] : []),
  ];
  const logFile = path.join(instance.dir, 'console.log');
  const log = createWriteStream(logFile);
  const child = spawn(JAVA, args, { cwd: instance.dir, stdio: ['ignore', 'pipe', 'pipe'] });
  child.stdout.pipe(log, { end: false });
  child.stderr.pipe(log, { end: false });
  const exited = new Promise(res => child.on('exit', code => res(code)));
  return { child, pid: child.pid, logFile, exited, readLog: () => readFile(logFile, 'utf8').catch(() => '') };
}

/** Closes only the process this launcher started, and what that started (Quilt shows its errors from a second process). */
export async function close(game) {
  if (game.child.exitCode !== null) return;
  if (process.platform === 'win32') spawnSync('taskkill', ['/PID', String(game.child.pid), '/T', '/F']);
  else game.child.kill();
  await Promise.race([game.exited, new Promise(r => setTimeout(r, 8000))]);
}

/** Asks the window to close, and returns the exit code or 'still running'. */
export async function closeNormally(game, timeoutMs = 20000) {
  spawnSync('taskkill', ['/PID', String(game.child.pid)]);
  return Promise.race([game.exited, new Promise(r => setTimeout(() => r('still running'), timeoutMs))]);
}

export async function waitForLog(game, pattern, timeoutMs = 120000) {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) {
    const text = await game.readLog();
    const m = text.match(pattern);
    if (m) return m;
    // The loaders show such errors in a window and keep running.
    const broken = text.match(/Incompatible mods found[^]*|Missing or unsupported mandatory dependencies[^]*|Mod loading has failed[^]*|---- Quilt Loader: Failed to load[^]*|---- Minecraft Crash Report ----[^]*/);
    if (broken) throw new Error('The game did not start:\n' + broken[0].slice(0, 2000));
    if (game.child.exitCode !== null) throw new Error(`Game exited with ${game.child.exitCode}.\n${text.slice(-3000)}`);
    await new Promise(r => setTimeout(r, 250));
  }
  throw new Error(`No ${pattern} in the log after ${timeoutMs / 1000}s.\n${(await game.readLog()).slice(-3000)}`);
}
