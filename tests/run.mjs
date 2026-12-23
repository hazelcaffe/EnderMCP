// In-game tests: node run.mjs [loaders|all] [suites|all] [-v]
// Suites after a comma run in a game of their own, suites joined with + share one: node run.mjs fabric,forge see+move,act
import { runLoader } from './lib/runner.mjs';
import { LOADERS, freezeJars } from './lib/versions.mjs';

const args = process.argv.slice(2).filter(a => !a.startsWith('-'));
const verbose = process.argv.includes('-v');
const loaders = !args[0] || args[0] === 'all' ? LOADERS : args[0].split(',');
const groups = !args[1] || args[1] === 'all' ? ['server+smoke+see', 'move', 'mine+screen', 'act', 'content', 'adapters', 'baritone', 'lan', 'nature'] : args[1].split(',');
// Two games at a time: twice as fast, without filling the memory.
const parallel = Number(process.env.JOBS ?? 2);

freezeJars();
// A forgotten promise in one suite must not end the other games' tests, but it is a failure.
let stray = 0;
process.on('unhandledRejection', e => { stray++; console.log(`  FAIL unhandled: ${e?.stack ?? e}`); });
const jobs = loaders.flatMap(loader => groups.map(group => ({ loader, group })))
  // The example mod exists for Fabric only. The server rules don't depend on the loader.
  .filter(j => j.group !== 'adapters' || j.loader === 'fabric' || j.loader === 'quilt')
  .filter(j => j.group !== 'lan' || j.loader === 'fabric')
  .filter(j => j.group !== 'baritone' || j.loader !== 'quilt');
const results = [];
let next = 0;
async function worker(k) {
  while (next < jobs.length) {
    const { loader, group } = jobs[next++];
    const suites = await Promise.all(group.split('+').map(async n => (await import(`./suites/${n}.mjs`)).default));
    const r = await runLoader(loader, suites, { port: Number(process.env.PORT ?? 25600) + k, name: `test-${loader}${k ? '-' + (k + 1) : ''}`, verbose });
    results.push({ ...r, group });
    console.log(`${r.failed.length ? 'FAIL' : 'PASS'} ${loader} ${group}: ${r.passed.length} passed${r.failed.length ? `, ${r.failed.length} failed (${r.failed.join('; ')})` : ''}, ${r.seconds} s`);
  }
}
await Promise.all(Array.from({ length: parallel }, (_, k) => worker(k)));
const failed = results.filter(r => r.failed.length).length;
console.log(`${results.length - failed} of ${results.length} runs passed, ${results.reduce((n, r) => n + r.passed.length, 0)} checks in total`);
process.exit(failed || stray ? 1 : 0);
