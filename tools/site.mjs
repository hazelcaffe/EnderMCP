// Makes the website in build/site from site/ and versions/tested.json: node tools/site.mjs [--check]
// A version and loader gets into the download table as soon as it is in tested.json, which means that it ran in the game.
// With --check, a file that isn't online yet is shown without a link. The workflow does that.
import { cpSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(import.meta.dirname, '..');
const OUT = path.join(ROOT, 'build', 'site');
const LOADERS = { fabric: 'Fabric', quilt: 'Quilt', neoforge: 'NeoForge', forge: 'Forge' };
/** Versions from here on are downloaded from GitHub, older ones from the owner's file server. */
const GITHUB_FROM = '26.1';
const STORAGE = 'https://dl.qwq.sh/u/endermcp_mod';

const read = f => readFileSync(path.join(ROOT, f), 'utf8');
const props = f => Object.fromEntries(read(f).split(/\r?\n/).filter(l => /^\w+=/.test(l)).map(l => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1).trim()]));
const compare = (a, b) => { const x = a.split('.').map(Number), y = b.split('.').map(Number); for (let i = 0; i < 3; i++) if ((x[i] ?? 0) !== (y[i] ?? 0)) return (x[i] ?? 0) - (y[i] ?? 0); return 0; };

const { mod_version: release, mod_url: repo } = props('gradle.properties');
const tested = JSON.parse(read('versions/tested.json'));
const files = new Map();
/** Every jar the site links to, once. */
export const downloads = [];
const rows = Object.keys(tested).sort(compare).reverse().map(mc => {
  // Neighbouring versions can share a jar.
  const build = existsSync(path.join(ROOT, 'versions', mc + '.properties')) ? mc : props(`versions/also/${mc}.properties`).build;
  const links = Object.fromEntries(tested[mc].map(loader => {
    if (!LOADERS[loader]) throw new Error(`Unknown loader ${loader} for ${mc} in versions/tested.json`);
    const file = `endermcp-${loader === 'quilt' ? 'fabric' : loader}-${build}-${release}.jar`;
    const github = compare(mc, GITHUB_FROM) >= 0;
    const url = github ? `${repo}/releases/download/v${release}/${file}` : `${STORAGE}/${release}/${build}/${file}`;
    if (!files.has(url)) downloads.push({ file, url, build, release, github });
    files.set(url, true);
    return [loader, { file, url }];
  }));
  return { mc, links };
});

if (process.argv[1] === fileURLToPath(import.meta.url)) await make();

function writeReadme() {
  const lines = [['Minecraft', ...Object.values(LOADERS)], Array(5).fill('---'), ...rows.map(r => [r.mc, ...Object.keys(LOADERS).map(id => r.links[id] ? 'yes' : '-')])];
  const old = read('README.md').replace(/\r\n/g, '\n');
  const table = lines.map(l => `| ${l.join(' | ')} |`).join('\n');
  const text = old.replace(/(<!-- versions:.*-->\n)[^]*?(<!-- \/versions -->)/, (all, start, end) => `${start}\n${table}\n\n${end}`);
  if (text !== old) writeFileSync(path.join(ROOT, 'README.md'), text);
}

async function make() {
  if (process.argv.includes('--check')) {
    await Promise.all([...files.keys()].map(async url => {
      // One byte is enough. Some servers don't answer HEAD.
      const ok = await fetch(url, { headers: { Range: 'bytes=0-0' }, signal: AbortSignal.timeout(20000) }).then(async r => { await r.body?.cancel(); return r.ok; }, () => false);
      files.set(url, ok);
      if (!ok) console.log('Not online yet:', url);
    }));
  }

  const cell = (row, id) => {
    const l = row.links[id];
    if (!l) return `<td class="none"><span aria-hidden="true">–</span><span class="sr">not available</span></td>`;
    if (!files.get(l.url)) return `<td class="soon">soon</td>`;
    return `<td><a href="${l.url}" download aria-label="EnderMCP for Minecraft ${row.mc}, ${LOADERS[id]}">Jar</a></td>`;
  };
  const table = rows.map(r => `<tr><th scope="row">${r.mc}</th>${Object.keys(LOADERS).map(id => cell(r, id)).join('')}</tr>`).join('\n');
  const data = rows.map(r => ({ mc: r.mc, links: Object.fromEntries(Object.entries(r.links).map(([id, l]) => [id, { ...l, online: files.get(l.url) }])) }));
  const values = { RELEASE: release, REPO: repo, TABLE: table, COUNT: String(rows.length), NEWEST: rows[0].mc, OLDEST: rows.at(-1).mc, DATA: JSON.stringify(data).replace(/</g, '\\u003c') };

  rmSync(OUT, { recursive: true, force: true });
  mkdirSync(OUT, { recursive: true });
  cpSync(path.join(ROOT, 'site'), OUT, { recursive: true });
  const page = read('site/index.html').replace(/\{\{(\w+)\}\}/g, (all, name) => { if (!(name in values)) throw new Error('Unknown placeholder ' + all); return values[name]; });
  writeFileSync(path.join(OUT, 'index.html'), page);
  // Only by hand: the workflow doesn't commit.
  if (!process.argv.includes('--check')) writeReadme();
  console.log(`${rows.length} Minecraft versions, ${[...files.values()].filter(Boolean).length} of ${files.size} files linked, in ${path.relative(process.cwd(), OUT)}`);
}
