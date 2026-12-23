import { cpSync, existsSync, readFileSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

export const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
// ENDERMCP_TEST_DIR lets several checkouts share the downloaded games.
export const WORK = process.env.ENDERMCP_TEST_DIR ?? path.join(ROOT, '.mc-test');

const read = file => Object.fromEntries(readFileSync(path.join(ROOT, file), 'utf8')
  .split(/\r?\n/).filter(l => /^[a-z_.]+=/i.test(l)).map(l => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]));
const mod = read('gradle.properties');

/** The Minecraft version to play: ENDERMCP_MC=1.20.1 node run.mjs ... The default is the default of the build. */
export const MC = process.env.ENDERMCP_MC ?? mod.default_minecraft;
/** A jar can accept several versions. versions/also/<version>.properties then names the build, and the loaders to test it with. */
const also = existsSync(path.join(ROOT, 'versions', 'also', MC + '.properties')) ? read(`versions/also/${MC}.properties`) : { build: MC };
export const BUILD = also.build;
/** Versions come from the files of the build, so tests can't drift from it. */
export const props = { ...mod, ...read(`versions/${BUILD}.properties`), ...also };
export const LOADERS = props.loaders.split(',');

/** Is the game at least this version? For commands and rules that changed. */
export function mcAtLeast(version) {
  const a = MC.split('.').map(Number), b = version.split('.').map(Number);
  for (let i = 0; i < Math.max(a.length, b.length); i++) if ((a[i] ?? 0) !== (b[i] ?? 0)) return (a[i] ?? 0) > (b[i] ?? 0);
  return true;
}

/** Game rules got new names in 1.21.11, and some were turned around. */
const RULES = { doDaylightCycle: 'advance_time', doWeatherCycle: 'advance_weather', doMobSpawning: 'spawn_mobs', doTraderSpawning: 'spawn_wandering_traders', doInsomnia: 'spawn_phantoms',
  doPatrolSpawning: 'spawn_patrols', spawnRadius: 'respawn_radius', randomTickSpeed: 'random_tick_speed', keepInventory: 'keep_inventory', doImmediateRespawn: 'immediate_respawn' };
export function rule(name) {
  if (!(name in RULES)) throw new Error('Add the new name of ' + name);
  return mcAtLeast('1.21.11') ? 'minecraft:' + RULES[name] : name;
}

/** A text in item and block data. Written as JSON in a string until 1.21.4. */
export const text = s => mcAtLeast('1.21.5') ? JSON.stringify(s) : `'${JSON.stringify(s)}'`;
/** A stack as it is saved in an entity, for /summon item. */
export const stack = (id, count) => mcAtLeast('1.20.5') ? `{id:"minecraft:${id}",count:${count}}` : `{id:"minecraft:${id}",Count:${count}b}`;
/** An item for /give, with components or, before 1.20.5, NBT. */
export function item(id, { name, enchantments, book } = {}) {
  const levels = q => Object.entries(enchantments).map(([k, v]) => q(k, v)).join(',');
  const parts = mcAtLeast('1.20.5')
    ? [name && `custom_name=${text(name)}`, enchantments && `enchantments={${levels((k, v) => `"${k}":${v}`)}}`,
      book && `written_book_content={title:"T",author:"A",pages:[${book}]}`]
    : [name && `display:{Name:${text(name)}}`, enchantments && `Enchantments:[${levels((k, v) => `{id:"${k}",lvl:${v}s}`)}]`,
      book && `title:"T",author:"A",pages:[${book}]`];
  const all = parts.filter(Boolean).join(',');
  return id + (mcAtLeast('1.20.5') ? `[${all}]` : `{${all}}`);
}

let jars = path.join(ROOT, 'build', 'release', BUILD);
/** Copies the jars, so a build during a test run can't change what is tested. */
export function freezeJars() {
  const copy = path.join(WORK, 'jars', String(process.pid));
  cpSync(jars, copy, { recursive: true });
  process.on('exit', () => rmSync(copy, { recursive: true, force: true }));
  jars = copy;
}
export const jarFor = loader => path.join(jars,
  `endermcp-${loader === 'quilt' ? 'fabric' : loader}-${BUILD}-${props.mod_version}.jar`);
