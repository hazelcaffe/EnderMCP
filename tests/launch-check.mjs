// Milestone 1 check: does each loader start and load the mod? node launch-check.mjs [loader...]
import { close, launch, prepareInstance, waitForLog } from './lib/launcher.mjs';
import { createFlatWorld } from './lib/world.mjs';
import { LOADERS } from './lib/versions.mjs';

const loaders = process.argv.slice(2).length ? process.argv.slice(2) : LOADERS;
let failed = 0;
for (const loader of loaders) {
  const t0 = Date.now();
  let game;
  try {
    const instance = await prepareInstance(loader, { name: 'launch-' + loader });
    const world = await createFlatWorld(instance.dir);
    game = await launch(instance, { world });
    const init = await waitForLog(game, /mc-mcp starting on (\w+) (\S+)/);
    if (init[1] !== loader) throw new Error(`Expected ${loader}, mod reported ${init[1]}`);
    await waitForLog(game, /McMcpTest joined the game/);
    console.log(`PASS ${loader} ${init[2]}: mod loaded, world joined (${((Date.now() - t0) / 1000).toFixed(0)}s)`);
  } catch (e) {
    failed++;
    console.log(`FAIL ${loader}: ${e.message}`);
  } finally {
    if (game) await close(game);
  }
}
process.exit(failed ? 1 : 0);
