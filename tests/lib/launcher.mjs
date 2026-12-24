// A small offline launcher for tests. It installs Minecraft and each mod loader under .mc-test/ in this project and
// runs the finished release jars there. It never reads or writes the real .minecraft folder and never signs in.
import { execFileSync, spawn, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { createWriteStream, existsSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { chmod, cp, mkdir, readdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { download, json, pool } from './net.mjs';
import { MC, WORK, jarFor, mcAtLeast, props } from './versions.mjs';
import { player, sdlInput } from './window.mjs';

const HOME = path.join(WORK, 'home');
const LIBS = path.join(HOME, 'libraries');
/** The game's Java, set by findJava: JAVA_HOME if it is the right version, else the one Mojang's launcher uses, inside .mc-test. */
let java = process.env.ENDERMCP_TEST_JAVA;
const RUNTIMES = 'https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json';

async function findJava({ component, majorVersion } = { component: 'jre-legacy', majorVersion: 8 }) {
  if (java) return;
  const home = process.env.JAVA_HOME, release = home && path.join(home, 'release');
  if (release && existsSync(release) && readFileSync(release, 'utf8').match(/JAVA_VERSION="(?:1\.)?(\d+)/)?.[1] === String(majorVersion)) {
    java = path.join(home, 'bin', 'java');
    return;
  }
  const platform = { win32: 'windows-x64', linux: 'linux', darwin: process.arch === 'arm64' ? 'mac-os-arm64' : 'mac-os' }[process.platform];
  const dir = path.join(WORK, 'java', component);
  if (!existsSync(path.join(dir, '.complete'))) {
    const runtime = (await json(RUNTIMES))[platform][component][0];
    const { files } = await json(runtime.manifest.url);
    await pool(Object.entries(files).filter(([, f]) => f.type === 'file'), 16, async ([name, f]) => {
      await download(f.downloads.raw.url, path.join(dir, name), f.downloads.raw);
      if (f.executable && process.platform !== 'win32') await chmod(path.join(dir, name), 0o755);
    });
    await writeFile(path.join(dir, '.complete'), runtime.version.name);
  }
  java = path.join(dir, ...(process.platform === 'darwin' ? ['jre.bundle', 'Contents', 'Home'] : []), 'bin', 'java');
}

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
  await findJava(v.javaVersion);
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

async function runInstaller(url, id) {
  const versions = path.join(HOME, 'versions');
  const find = async () => {
    // Some early Forge builds, such as 49.0.2, name theirs 1.20.3-forge49.0.2.
    const made = [id, id.replace('-forge-', '-forge')].find(name => existsSync(path.join(versions, name, name + '.json')));
    if (!made) throw new Error(`The installer made no version ${id}, only ${(await readdir(versions)).join(', ')}`);
    return made;
  };
  const jar = path.join(WORK, 'installers', path.basename(url));
  // Written only after success, so an interrupted install is repeated.
  if (existsSync(jar + '.installed')) return find();
  await download(url, jar);
  // The installers insist on a launcher profile file. This one is ours, inside .mc-test.
  await writeFile(path.join(HOME, 'launcher_profiles.json'), JSON.stringify({ profiles: {}, settings: {}, version: 3 }));
  const r = spawnSync(java, ['-jar', jar, '--installClient', HOME], { cwd: path.dirname(jar), encoding: 'utf8', maxBuffer: 1 << 28 });
  if (r.status !== 0) throw new Error(`Installer failed: ${(r.stdout + r.stderr).slice(-1500)}`);
  await writeFile(jar + '.installed', '');
  return find();
}

async function installLoader(loader) {
  switch (loader) {
    case 'fabric': return saveVersion(await json(`https://meta.fabricmc.net/v2/versions/loader/${MC}/${props.fabric_loader_version}/profile/json`));
    case 'quilt': return saveVersion(await json(`https://meta.quiltmc.org/v3/versions/loader/${MC}/${props.quilt_loader_version}/profile/json`));
    case 'neoforge': return runInstaller(`https://maven.neoforged.net/releases/net/neoforged/neoforge/${props.neoforge_version}/neoforge-${props.neoforge_version}-installer.jar`, `neoforge-${props.neoforge_version}`);
    case 'forge': return runInstaller(`https://maven.minecraftforge.net/net/minecraftforge/forge/${MC}-${props.forge_version}/forge-${MC}-${props.forge_version}-installer.jar`, `${MC}-forge-${props.forge_version}`);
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

/** Older games can't open a world from the command line. */
export const QUICK_PLAY = mcAtLeast('1.20');

const FABRIC_API = () => ({
  url: `https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/${props.fabric_api_version}/fabric-api-${props.fabric_api_version}.jar`,
  file: `fabric-api-${props.fabric_api_version}.jar`,
});

const OPTIONS = {
  version: props.data_version, onboardAccessibility: false, tutorialStep: 'none', skipMultiplayerWarning: true, narrator: 0, joinedFirstServer: true,
  soundCategory_master: 0.0, renderDistance: 6, simulationDistance: 5, maxFps: 60, guiScale: 2, enableVsync: false, autoJump: false,
};

/** Creates a fresh game folder for one loader, with this project's jar and any extra mods in it. */
export async function prepareInstance(loader, { name = loader, mods = [], config = {}, options = {}, withMod = true } = {}) {
  await vanilla();
  const versionId = await installLoader(loader);
  const dir = path.join(WORK, 'instances', name);
  await rm(dir, { recursive: true, force: true });
  await mkdir(path.join(dir, 'mods'), { recursive: true });
  await mkdir(path.join(dir, 'config', 'endermcp'), { recursive: true });
  await writeFile(path.join(dir, 'options.txt'), Object.entries({ ...OPTIONS, ...options }).map(([k, v]) => `${k}:${v}`).join('\n') + '\n');
  await writeFile(path.join(dir, 'config', 'endermcp', 'config.json'), JSON.stringify(config, null, 2));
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

/** All test runs on this computer together open at most this many games. ENDERMCP_MAX_GAMES changes it. */
const MAX_GAMES = Number(process.env.ENDERMCP_MAX_GAMES ?? 2);

/** Waits for one of the places for a game. A place is a file with the process ID of the run that has it. */
async function takePlace() {
  const dir = path.join(WORK, 'places');
  await mkdir(dir, { recursive: true });
  for (let i = 0; ; i++) {
    for (let n = 1; n <= MAX_GAMES; n++) {
      const file = path.join(dir, String(n));
      try {
        writeFileSync(file, String(process.pid), { flag: 'wx' });
        const free = () => rmSync(file, { force: true });
        process.on('exit', free);
        return () => { process.off('exit', free); free(); };
      } catch (e) {
        if (e.code !== 'EEXIST' && e.code !== 'EPERM') throw e;
        try {
          process.kill(Number(readFileSync(file, 'utf8')) || process.pid, 0); // only asks whether it still runs
        } catch (gone) {
          if (gone.code === 'ESRCH') rmSync(file, { force: true });
        }
      }
    }
    if (i === 0) console.log(`  (waiting, ${MAX_GAMES} games are open already)`);
    if (i > 900) throw new Error('No place for a game became free in 30 minutes');
    await new Promise(r => setTimeout(r, 2000));
  }
}

/** Starts the game. Returns the process and its log file. */
/** Compiles tests/agent, which hands input to games that use SDL. */
async function inputAgent() {
  const source = path.resolve(import.meta.dirname, '..', 'agent', 'SdlInput.java'), dir = path.join(WORK, 'agent');
  const jar = path.join(dir, createHash('sha1').update(await readFile(source)).digest('hex').slice(0, 10) + '.jar');
  if (existsSync(jar)) return jar;
  const out = path.join(dir, 'classes-' + process.pid), tool = name => path.join(process.env.JAVA_HOME ?? '', 'bin', name);
  await mkdir(out, { recursive: true });
  await writeFile(path.join(out, 'manifest'), 'Premain-Class: SdlInput\n');
  execFileSync(tool('javac'), ['--release', '21', '-d', out, source]);
  execFileSync(tool('jar'), ['cfm', jar + '.' + process.pid, path.join(out, 'manifest'), '-C', out, 'SdlInput.class']);
  await rename(jar + '.' + process.pid, jar).catch(() => {});
  return jar;
}

export async function launch(instance, { world, server, width = 1280, height = 720, jvm = [], username = 'EnderMcpTest' } = {}) {
  const leave = await takePlace();
  await waitForMemory();
  const v = await resolveVersion(instance.versionId);
  const cp_ = await classpath(v);
  const natives = path.join(instance.dir, 'natives');
  await mkdir(natives, { recursive: true });
  const vars = {
    auth_player_name: username, version_name: instance.versionId, game_directory: instance.dir, assets_root: path.join(HOME, 'assets'),
    assets_index_name: v.assetIndex.id, auth_uuid: '00000000-0000-3000-8000-000000000001', auth_access_token: '0', clientid: '0', auth_xuid: '0',
    user_type: 'legacy', version_type: 'release', natives_directory: natives, launcher_name: 'endermcp-test', launcher_version: '1',
    classpath: cp_.join(path.delimiter), library_directory: LIBS, classpath_separator: path.delimiter,
  };
  const fill = args => args.flatMap(a => typeof a === 'string' ? [a] : allowed(a.rules) ? [a.value].flat() : [])
    .map(s => s.replace(/\$\{(\w+)\}/g, (m, k) => vars[k] ?? m));
  const input = path.join(instance.dir, 'test-input.txt');
  await rm(input, { force: true });
  const agent = mcAtLeast('26.3') ? [`-javaagent:${await inputAgent()}=${input}`] : [];
  const args = [
    // Forge 49.0.2 looks for this under the current folder unless told. Version files that set it themselves still win.
    '-Xmx2G', '-Xms512M', `-DlibraryDirectory=${LIBS}`, ...jvm, ...agent, ...fill(v.arguments.jvm), v.mainClass, ...fill(v.arguments.game),
    '--width', String(width), '--height', String(height),
    ...(world && QUICK_PLAY ? ['--quickPlaySingleplayer', world] : []), ...(server ? ['--quickPlayMultiplayer', server] : []),
  ];
  const logFile = path.join(instance.dir, 'console.log');
  const log = createWriteStream(logFile);
  const child = spawn(java, args, { cwd: instance.dir, stdio: ['ignore', 'pipe', 'pipe'] });
  if (agent.length) sdlInput.set(child.pid, input);
  child.stdout.pipe(log, { end: false });
  child.stderr.pipe(log, { end: false });
  const exited = new Promise(res => child.on('exit', code => { leave(); res(code); }));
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
  // Not taskkill: on the hidden desktop it doesn't reach the windows of SDL (26.3).
  await player(game.child.pid).close();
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
