// In-game tests: node run.mjs [loaders,comma,separated|all] [suites,comma,separated|all] [-v]
import { runLoader } from './lib/runner.mjs';
import { LOADERS } from './lib/versions.mjs';

const args = process.argv.slice(2).filter(a => !a.startsWith('-'));
const verbose = process.argv.includes('-v');
const loaders = !args[0] || args[0] === 'all' ? LOADERS : args[0].split(',');
const all = ['server', 'see', 'move', 'mine'];
const names = !args[1] || args[1] === 'all' ? all : args[1].split(',');
const suites = await Promise.all(names.map(async n => (await import(`./suites/${n}.mjs`)).default));

const results = [];
// Two games at a time: twice as fast, without filling the memory.
for (let i = 0; i < loaders.length; i += 2)
  results.push(...await Promise.all(loaders.slice(i, i + 2).map((l, k) => runLoader(l, suites, { port: Number(process.env.PORT ?? 25600) + i + k, name: `test-${l}${process.env.SUFFIX ?? ''}`, verbose }))));
for (const r of results)
  console.log(`${r.failed.length ? 'FAIL' : 'PASS'} ${r.loader}: ${r.passed.length} passed${r.failed.length ? `, ${r.failed.length} failed (${r.failed.join('; ')})` : ''}, ${r.seconds} s`);
process.exit(results.some(r => r.failed.length) ? 1 : 0);
