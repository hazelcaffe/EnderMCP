// In-game tests: node run.mjs [loaders|all] [suites|all] [-v]
// Suites after a comma run in a game of their own, suites joined with + share one: node run.mjs fabric,forge see+move,act
import { runLoader } from './lib/runner.mjs';
import { LOADERS, freezeJars } from './lib/versions.mjs';

const args = process.argv.slice(2).filter(a => !a.startsWith('-'));
const verbose = process.argv.includes('-v');
const loaders = !args[0] || args[0] === 'all' ? LOADERS : args[0].split(',');
const groups = !args[1] || args[1] === 'all' ? ['server+smoke+see', 'move', 'mine+screen', 'fair', 'act', 'build', 'content', 'adapters', 'baritone', 'jei', 'ae2', 'create', 'litematica', 'cobblemon', 'xaero', 'veinminer', 'estrogen', 'axiom', 'lan', 'nature'] : args[1].split(',');
// Two games at a time: twice as fast, without filling the memory.
const parallel = Number(process.env.JOBS ?? 2);

freezeJars();
// A forgotten promise in one suite must not end the other games' tests, but it is a failure.
let stray = 0;
process.on('unhandledRejection', e => { stray++; console.log(`  FAIL unhandled: ${e?.stack ?? e}`); });
// Some mods exist for one loader only, and the server rules don't depend on the loader. Such suites say where they run.
const jobs = [];
for (const loader of loaders) for (const group of groups) {
  const suites = await Promise.all(group.split('+').map(async n => (await import(`./suites/${n}.mjs`)).default));
  if (suites.every(s => s.loaders?.includes(loader) ?? true)) jobs.push({ loader, group, suites });
}
const results = [];
async function worker(k, jobs) {
  while (jobs.length) {
    const { loader, group, suites } = jobs.shift();
    const r = await runLoader(loader, suites, { port: Number(process.env.PORT ?? 25600) + k, name: `test-${loader}${k ? '-' + (k + 1) : ''}`, verbose });
    results.push({ ...r, group });
    console.log(`${r.failed.length ? 'FAIL' : 'PASS'} ${loader} ${group}: ${r.passed.length} passed${r.failed.length ? `, ${r.failed.length} failed (${r.failed.join('; ')})` : ''}, ${r.seconds} s`);
  }
}
// lan opens a second game, and only two may be open at once. So it has to wait until the others are done.
const alone = jobs.filter(j => j.group === 'lan'), together = jobs.filter(j => j.group !== 'lan');
await Promise.all(Array.from({ length: parallel }, (_, k) => worker(k, together)));
await worker(0, alone);
const failed = results.filter(r => r.failed.length).length;
console.log(`${results.length - failed} of ${results.length} runs passed, ${results.reduce((n, r) => n + r.passed.length, 0)} checks in total`);
process.exit(failed || stray ? 1 : 0);
