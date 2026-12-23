// Mining without knowing where the ore is: mine with fair, and the setting fairMining.
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { sleep, until } from '../lib/runner.mjs';

fair.minutes = 12;

export default async function fair(t) {
  const y = t.y;
  /** A block of stone with the player in a little room at its north end, looking south along the first tunnel. */
  const rock = async (x, z, ...ores) => {
    await t.arena(x, z, { give: ['netherite_pickaxe', 'torch 16'] });
    await t.cmd(`fill ${x - 14} ${y} ${z - 3} ${x + 14} ${y + 8} ${z + 60} stone`, `fill ${x} ${y + 2} ${z} ${x} ${y + 3} ${z} air`, ...ores.map(([dx, dy, dz, id]) => `setblock ${x + dx} ${y + dy} ${z + dz} ${id}`),
      `tp @s ${x + 0.5} ${y + 2} ${z + 0.5} 0 0`);
    await until(async () => (await t.status()).position.block[1] === y + 2);
  };

  await t.step('fair mining takes what it uncovers, not the nearer ore that is hidden', async () => {
    const x = 1500, z = 0;
    // The first one is close to the start, but can't be seen from the tunnel. The others are next to it.
    await rock(x, z, [5, 2, 2, 'diamond_ore'], [1, 2, 17, 'diamond_ore'], [-1, 3, 24, 'diamond_ore']);
    const r = await t.task('mine', { blocks: ['diamond_ore'], count: 2, fair: true, fair_height: y + 2 }, 150000);
    assert.equal(r.reason, 'mined 2/2', JSON.stringify(r));
    assert.equal(r.collected['minecraft:diamond'], 2);
    assert(r.search.tunnel_length >= 15, JSON.stringify(r));
    assert.equal((await t.call('get_block', { x: x + 5, y: y + 2, z: z + 2 })).block, 'minecraft:diamond_ore');
    // A straight way, not one that leads to ore.
    assert.equal((await t.call('get_block', { x: x + 3, y: y + 2, z: z + 2 })).block, 'minecraft:stone');
    assert((await t.call('find_blocks', { blocks: ['wall_torch', 'torch'], radius: 40 })).found.length >= 1, 'no torches in the tunnel');
    await t.shot('fair-tunnel');
  });
  await t.step('fair mining goes down a staircase first', async () => {
    const x = 1500, z = 100;
    await rock(x, z, [0, 1, 40, 'iron_ore']);
    await t.cmd(`tp @s ${x + 0.5} ${y + 9} ${z + 5.5} 0 0`, `fill ${x - 14} ${y} ${z - 3} ${x + 14} ${y + 1} ${z + 60} iron_ore`);
    const r = await t.task('mine', { blocks: ['iron_ore'], count: 4, fair: true, fair_height: y + 2 }, 150000);
    assert.equal(r.reason, 'mined 4/4', JSON.stringify(r));
  });
  await t.step('fair mining explains what stops it', async () => {
    await rock(1500, 200);
    assert.match(await t.fails('mine', { blocks: ['diamond_ore'], fair: true, allow_dig: false }), /allow_dig/);
    const r = await t.task('mine', { blocks: ['oak_log'], fair: true });
    assert.match(r.reason, /no oak_log in sight, mined 0\/1/);
    await t.cmd('clear @s', 'give @s wooden_pickaxe');
    assert.match(await t.fails('mine', { blocks: ['diamond_ore'], fair: true }), /drops nothing with the tools/);
  });
  await t.step('fair mining in a mountain: trees in sight, then stone by hand', async () => {
    const { x, z } = await t.arena(1500, 300, { give: ['iron_axe'] });
    await t.cmd(`fill ${x + 4} ${y} ${z + 6} ${x + 4} ${y + 3} ${z + 6} oak_log`, `fill ${x - 9} ${y} ${z + 3} ${x - 4} ${y + 3} ${z + 8} stone`, `setblock ${x - 7} ${y + 1} ${z + 5} oak_log`);
    const r = await t.task('mine', { blocks: ['oak_log'], count: 5, fair: true });
    assert.match(r.reason, /no more oak_log in sight, mined 4\/5/);
  });

  // The setting. It is read again when a world is joined, so this comes last.
  await t.step('the setting fairMining keeps everything hidden', async () => {
    const x = 1500, z = 400;
    await rock(x, z, [5, 2, 2, 'diamond_ore'], [0, 2, 3, 'gold_ore']);
    await t.cmd(`fill ${x} ${y + 2} ${z + 1} ${x} ${y + 3} ${z + 2} air`);
    const file = path.join(t.instance.dir, 'config', 'endermcp', 'config.json');
    await writeFile(file, JSON.stringify({ ...JSON.parse(await readFile(file, 'utf8')), fairMining: true }));
    await t.rejoin();
    const found = await t.call('find_blocks', { blocks: ['diamond_ore', 'gold_ore'], radius: 20 });
    assert.deepEqual(found.found.map(f => f.block), ['minecraft:gold_ore'], JSON.stringify(found));
    assert.match(found.note, /fair play/);
    const hidden = await t.call('get_block', { x: x + 5, y: y + 2, z: z + 2 });
    assert(hidden.hidden && !hidden.block, JSON.stringify(hidden));
    // Without being asked to be fair.
    const r = await t.call('mine', { blocks: ['diamond_ore'], count: 1, fair_height: y + 2 });
    assert(r.status === 'running', JSON.stringify(r));
    await sleep(3000);
    assert.equal((await t.call('task_status')).search.in_sight, 0);
    await t.call('cancel_task');
  });
}
