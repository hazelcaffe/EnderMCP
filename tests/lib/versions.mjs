import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

export const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
export const WORK = path.join(ROOT, '.mc-test');

/** Versions come from gradle.properties, so tests can't drift from the build. */
export const props = Object.fromEntries(readFileSync(path.join(ROOT, 'gradle.properties'), 'utf8')
  .split(/\r?\n/).filter(l => /^[a-z_.]+=/i.test(l)).map(l => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]));

export const MC = props.minecraft_version;
export const QUILT_LOADER = '0.30.2';
export const LOADERS = ['fabric', 'quilt', 'neoforge', 'forge'];
export const jarFor = loader => path.join(ROOT, 'build', 'release',
  `mcmcp-${loader === 'quilt' ? 'fabric' : loader}-${MC}-${props.mod_version}.jar`);
