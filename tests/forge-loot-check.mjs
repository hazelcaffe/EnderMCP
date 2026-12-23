// Shows that Forge 52 itself loses block drops in a world opened with --quickPlaySingleplayer. mc-mcp isn't installed here.
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { close, launch, prepareInstance, waitForLog } from './lib/launcher.mjs';
import { createFlatWorld } from './lib/world.mjs';

const loader = process.argv[2] ?? 'forge';
const instance = await prepareInstance(loader, { name: 'loot-' + loader, withMod: false });
const world = await createFlatWorld(instance.dir);
const pack = path.join(instance.dir, 'saves', world, 'datapacks', 'loot');
await mkdir(path.join(pack, 'data/minecraft/tags/function'), { recursive: true });
await mkdir(path.join(pack, 'data/t/function'), { recursive: true });
await writeFile(path.join(pack, 'pack.mcmeta'), JSON.stringify({ pack: { pack_format: 48, description: 't' } }));
await writeFile(path.join(pack, 'data/minecraft/tags/function/tick.json'), JSON.stringify({ values: ['t:tick'] }));
await writeFile(path.join(pack, 'data/t/function/tick.mcfunction'), 'execute as @p run loot give @s loot minecraft:blocks/stone\nexecute as @p if items entity @s container.* * run say GOT LOOT\n');
const game = await launch(instance, { world });
try {
  await waitForLog(game, /joined the game/);
  await new Promise(r => setTimeout(r, 4000));
  const log = await game.readLog();
  console.log(loader, 'without mc-mcp:', /GOT LOOT/.test(log) ? 'drops work' : 'NO drops', '| LootModifierManager errors:', (log.match(/LootModifierManager until/g) ?? []).length, '| mc-mcp loaded:', /mc-mcp starting/.test(log));
} finally { await close(game); }
