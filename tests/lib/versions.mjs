import { cpSync, readFileSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

export const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
// MCMCP_TEST_DIR lets several checkouts share the downloaded games.
export const WORK = process.env.MCMCP_TEST_DIR ?? path.join(ROOT, '.mc-test');

/** Versions come from gradle.properties, so tests can't drift from the build. */
export const props = Object.fromEntries(readFileSync(path.join(ROOT, 'gradle.properties'), 'utf8')
  .split(/\r?\n/).filter(l => /^[a-z_.]+=/i.test(l)).map(l => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]));

export const MC = props.minecraft_version;
export const QUILT_LOADER = '0.30.2';
export const LOADERS = ['fabric', 'quilt', 'neoforge', 'forge'];
let jars = path.join(ROOT, 'build', 'release');
/** Copies the jars, so a build during a test run can't change what is tested. */
export function freezeJars() {
  const copy = path.join(WORK, 'jars', String(process.pid));
  cpSync(jars, copy, { recursive: true });
  process.on('exit', () => rmSync(copy, { recursive: true, force: true }));
  jars = copy;
}
export const jarFor = loader => path.join(jars,
  `mcmcp-${loader === 'quilt' ? 'fabric' : loader}-${MC}-${props.mod_version}.jar`);
