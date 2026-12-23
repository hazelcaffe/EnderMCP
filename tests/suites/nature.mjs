// A natural world with hills, trees and water, played from an empty inventory to an iron bucket, only with the high-level
// tools. Superflat test areas don't show what goes wrong in real terrain.
import assert from 'node:assert/strict';
import { until } from '../lib/runner.mjs';

nature.seed = '-4279498485731858370';
nature.minutes = 8;

export default async function nature(t) {
  const done = async (tool, args) => {
    const r = await t.task(tool, args, 150000);
    assert.equal(r.status, 'done', `${tool} ${JSON.stringify(args)}: ${JSON.stringify(r)}`);
    return r;
  };
  /** Puts a block down somewhere next to the player, like an AI that tries one place after the other. */
  const placeNearby = async item => {
    const [x, y, z] = (await t.status()).position.block, problems = [];
    for (const [dx, dy, dz] of [[1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1], [2, 0, 0], [-2, 0, 0], [0, 0, 2], [0, 0, -2], [1, 1, 0], [-1, 1, 0], [0, 1, 1], [0, 1, -1]]) {
      const r = await t.task('place_block', { item, x: x + dx, y: y + dy, z: z + dz }).catch(e => ({ reason: e.message }));
      if (r.status === 'done') return r.position;
      problems.push(r.reason);
    }
    throw new Error(`no place for ${item}: ${problems.join('; ')}`);
  };
  let table;
  const toTable = () => done('goto', { x: table[0], y: table[1], z: table[2], range: 3, allow_dig: true, allow_pillar: true });

  await t.step('nature: wood, a crafting table and a wooden pickaxe', async () => {
    assert.equal((await t.call('get_inventory')).slots.length, 0);
    assert.equal((await done('mine', { blocks: ['#minecraft:logs'], count: 6 })).mined, 6);
    const planks = (await t.call('get_inventory')).slots.find(s => s.item.endsWith('_log')).item.replace('_log', '_planks');
    await done('craft', { item: planks, count: 20 });
    await done('craft', { item: 'crafting_table' });
    await done('craft', { item: 'stick', count: 8 });
    table = await placeNearby('crafting_table');
    await done('craft', { item: 'wooden_pickaxe' });
  });
  await t.step('nature: stone, a stone pickaxe and a furnace', async () => {
    assert.equal((await done('mine', { blocks: ['stone'], count: 12 })).mined, 12);
    await toTable();
    await done('craft', { item: 'stone_pickaxe' });
    await done('craft', { item: 'furnace' });
  });
  await t.step('nature: coal and iron from underground', async () => {
    await done('mine', { blocks: ['coal_ore', 'deepslate_coal_ore'], count: 2, radius: 64 });
    const r = await done('mine', { blocks: ['iron_ore', 'deepslate_iron_ore'], count: 3, radius: 64 });
    assert.equal(r.collected['minecraft:raw_iron'], 3, JSON.stringify(r));
  });
  await t.step('nature: smelted into a bucket', async () => {
    await placeNearby('furnace');
    await done('smelt', { item: 'raw_iron', count: 3 });
    await toTable();
    await done('craft', { item: 'bucket' });
    assert.equal(await t.count('minecraft:bucket'), 1);
    await t.shot('nature');
  });
  await t.step('nature: a walk over hills and water and back', async () => {
    const [x, , z] = (await t.status()).position.block;
    for (const [tx, tz] of [[x - 45, z + 45], [x + 30, z - 40], [x, z]]) await done('goto', { x: tx, z: tz, range: 2 });
    const s = await t.status();
    assert(Math.hypot(s.position.x - x, s.position.z - z) < 4 && s.health === '20.0/20.0', JSON.stringify(s));
    await until(async () => !(await t.status()).task);
  });
}
