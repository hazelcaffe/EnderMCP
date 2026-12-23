import { cpSync, existsSync, readFileSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

export const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
// MCMCP_TEST_DIR lets several checkouts share the downloaded games.
export const WORK = process.env.MCMCP_TEST_DIR ?? path.join(ROOT, '.mc-test');

const read = file => Object.fromEntries(readFileSync(path.join(ROOT, file), 'utf8')
  .split(/\r?\n/).filter(l => /^[a-z_.]+=/i.test(l)).map(l => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]));
const mod = read('gradle.properties');

/** The Minecraft version to play: MCMCP_MC=1.20.1 node run.mjs ... The default is the default of the build. */
export const MC = process.env.MCMCP_MC ?? mod.default_minecraft;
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
let jars = path.join(ROOT, 'build', 'release', BUILD);
/** Copies the jars, so a build during a test run can't change what is tested. */
export function freezeJars() {
  const copy = path.join(WORK, 'jars', String(process.pid));
  cpSync(jars, copy, { recursive: true });
  process.on('exit', () => rmSync(copy, { recursive: true, force: true }));
  jars = copy;
}
export const jarFor = loader => path.join(jars,
  `mcmcp-${loader === 'quilt' ? 'fabric' : loader}-${BUILD}-${props.mod_version}.jar`);
