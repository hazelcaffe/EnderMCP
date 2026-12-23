// The remaining actions: follow, look, place, use, interact, attack, equip, drop, eat, craft, smelt, sleep.
import assert from 'node:assert/strict';
import { sleep, until } from '../lib/runner.mjs';
import { rule } from '../lib/versions.mjs';

export default async function act(t) {
  const y = t.y;
  const done = async (name, args, timeout) => {
    const r = await t.task(name, args, timeout);
    assert.equal(r.status, 'done', JSON.stringify(r));
    return r;
  };
  const block = async (x, yy, z) => (await t.call('get_block', { x, y: yy, z }));

  await t.step('craft lays out recipes by hand and at a crafting table', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['oak_log 2', 'birch_log 1', 'iron_ingot 3'] });
    await t.cmd(`setblock ${x + 5} ${y} ${z + 3} crafting_table`);
    let r = await done('craft', { item: 'oak_planks', count: 8 });
    assert.equal(r.crafted, 8);
    assert.equal((await done('craft', { item: 'stick', count: 4 })).crafted, 4);
    assert.match(await t.fails('craft', { item: 'iron_pickaxe', count: 2 }), /Missing: 3x minecraft:iron_ingot/);
    r = await done('craft', { item: 'minecraft:bucket' });
    assert.equal(r.crafted, 1);
    assert.deepEqual(r.station, [x + 5, y, z + 3]);
    assert.equal(await t.count('minecraft:iron_ingot'), 0);
    // Two kinds of planks in one recipe.
    await done('craft', { item: 'birch_planks', count: 4 });
    r = await done('craft', { item: 'chest' });
    assert.equal(r.crafted, 1);
    assert.equal((await t.status()).open_screen, undefined);
    assert.match(await t.fails('craft', { item: 'bedrock' }), /no crafting recipe/);
  });
  await t.step('craft makes many at once and says when no table is near', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['cobblestone 64', 'cobblestone 40', 'stick 5'] });
    let r = await t.task('craft', { item: 'furnace' });
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /no crafting table within 16 blocks/);
    await t.cmd(`setblock ${x} ${y} ${z + 2} crafting_table`);
    r = await done('craft', { item: 'furnace', count: 13 }, 60000);
    assert.equal(r.crafted, 13);
    assert.equal(await t.count('minecraft:cobblestone'), 0);
  });
  await t.step('smelt loads a furnace, waits and takes the result', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['raw_iron 3', 'coal 2'] });
    await t.cmd(`setblock ${x + 3} ${y} ${z + 3} furnace`, `setblock ${x + 4} ${y} ${z + 3} smoker`);
    assert.match(await t.fails('smelt', { item: 'iron_ingot' }), /can't be smelted/);
    const r = await done('smelt', { item: 'raw_iron', count: 2 }, 60000);
    assert.deepEqual(r.collected, { 'minecraft:iron_ingot': 2 });
    assert.equal(await t.count('minecraft:raw_iron'), 1);
    assert.equal(await t.count('minecraft:coal'), 1);
  });
  await t.step('place_block', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['stone 5', 'torch 2', 'oak_log 1', 'chest 1', 'hopper 1'] });
    let r = await done('place_block', { item: 'stone', x: x + 7, y, z: z + 2 });
    assert.equal(r.block, 'minecraft:stone');
    await done('place_block', { item: 'stone', x: x + 7, y: y + 1, z: z + 2 });
    r = await done('place_block', { item: 'torch', x: x + 6, y: y + 1, z: z + 2, against: 'east' });
    assert.equal(r.block, 'minecraft:wall_torch');
    r = await done('place_block', { item: 'oak_log', x: x + 7, y: y + 1, z: z + 3, against: 'north' });
    assert.equal(r.properties.axis, 'z');
    // Next to a chest: the click must not open it.
    await done('place_block', { item: 'chest', x: x + 3, y, z: z + 5 });
    r = await done('place_block', { item: 'hopper', x: x + 3, y: y + 1, z: z + 5, against: 'down' });
    assert.equal(r.block, 'minecraft:hopper');
    // Where the player stands.
    const [px, , pz] = (await t.status()).position.block;
    await done('place_block', { item: 'stone', x: px, y, z: pz });
    assert.match(await t.fails('place_block', { item: 'stone', x: x + 7, y, z: z + 2 }), /already minecraft:stone/);
    assert.match(await t.fails('place_block', { item: 'stone', x, y: y + 5, z }), /Nothing next to/);
    assert.match(await t.fails('place_block', { item: 'dirt', x, y, z: z + 2 }), /don't carry/);
  });
  await t.step('interact_block uses doors, levers, chests and tools', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['iron_hoe', 'wheat_seeds 3'] });
    await t.cmd(`setblock ${x + 4} ${y} ${z} lever[face=floor]`, `setblock ${x + 4} ${y} ${z + 3} chest`);
    let r = await done('interact_block', { x: x + 4, y, z });
    assert.equal(r.block_changed, true);
    assert.equal(r.properties.powered, 'true');
    r = await done('interact_block', { x: x + 2, y: y - 1, z: z + 4, item: 'iron_hoe', face: 'up' });
    assert.equal(r.block, 'minecraft:farmland');
    r = await done('interact_block', { x: x + 2, y: y - 1, z: z + 4, item: 'wheat_seeds', face: 'up' });
    assert.equal((await block(x + 2, y, z + 4)).block, 'minecraft:wheat');
    r = await done('interact_block', { x: x + 4, y, z: z + 3 });
    assert.equal(r.open_screen, 'minecraft:generic_9x3');
    assert.match(await t.fails('goto', { x, z }), /generic_9x3 is open. Call close_screen/);
    await t.call('close_screen');
    assert.match(await t.fails('interact_block', { x, y: y + 1, z: z + 3 }), /nothing to click/);
  });
  await t.step('interact_entity, look_at and follow', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['shears'] });
    await t.cmd(`summon sheep ${x + 6} ${y} ${z + 3} {NoAI:1b,Age:0}`);
    await until(async () => (await t.call('get_entities', { types: ['sheep'] })).total === 1);
    await done('interact_entity', { type: 'sheep', item: 'shears' });
    await until(async () => (await t.call('get_entities', { category: 'item' })).total > 0, { what: 'wool' });
    await done('look_at', { type: 'sheep' });
    assert.equal((await t.call('look_at_target')).type, 'minecraft:sheep');
    await done('look_at', { x: x + 0.5, y: y - 0.5, z: z + 6.5 });
    await t.cmd(`tp @e[type=sheep] ${x - 8} ${y} ${z - 8}`);
    const f = await done('follow', { type: 'sheep', distance: 2, seconds: 5 });
    assert(f.distance < 4, JSON.stringify(f));
    assert.match(await t.fails('follow', { type: 'cow' }), /no cow in sight/);
    assert.match(await t.fails('look_at', { x: 1 }), /all of x, y and z/);
  });
  await t.step('attack kills what was asked for, and spares pets', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['iron_sword'] });
    await t.cmd('difficulty easy', 'time set night', `summon zombie ${x + 5} ${y} ${z + 5} {Health:14f}`, `summon zombie ${x - 6} ${y} ${z + 3} {Health:14f}`,
      `summon wolf ${x + 2} ${y} ${z + 1} {Owner:[I;1,2,3,4],NoAI:1b}`, `summon pig ${x} ${y} ${z + 3} {CustomName:'"Bacon"',NoAI:1b}`);
    await until(async () => (await t.call('get_entities', { category: 'living' })).total >= 4);
    let r = await done('attack', { types: ['zombie'], count: 2 }, 60000);
    assert.equal(r.killed, 2);
    r = await t.task('attack', { types: ['wolf', 'pig'], count: 1 });
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /killed 0\/1/);
    await t.cmd('time set day', 'difficulty peaceful');
  });
  await t.step('equip and drop_item', async () => {
    await t.arena(400, 0, { give: ['iron_helmet', 'shield', 'diamond_helmet', 'dirt 70', 'stick'] });
    assert.equal((await t.call('equip', { item: 'iron_helmet' })).slot, 'head');
    assert.equal((await t.call('equip', { item: 'diamond_helmet' })).slot, 'head');
    assert.equal((await t.call('equip', { item: 'shield' })).slot, 'offhand');
    assert.equal((await t.call('equip', { item: 'stick' })).slot, 'mainhand');
    assert.match(await t.fails('equip', { item: 'stick', slot: 'feet' }), /can't be worn/);
    await sleep(300);
    const inv = await t.call('get_inventory');
    assert.equal(inv.slots.find(s => s.worn === 'offhand')?.item, 'minecraft:shield');
    assert.equal(inv.slots.find(s => s.worn === 'head')?.item, 'minecraft:diamond_helmet');
    assert.equal((await t.call('drop_item', { item: 'dirt', count: 67 })).left, 3);
    await sleep(300);
    assert.equal(await t.count('minecraft:dirt'), 3);
  });
  await t.step('eat', async () => {
    await t.arena(400, 0, { give: ['cooked_beef 3', 'rotten_flesh 2', 'golden_apple 1'] });
    await t.cmd('difficulty easy', 'effect give @s hunger 60 200');
    await until(async () => parseInt((await t.status()).food) <= 12, { what: 'hunger', timeoutMs: 20000 });
    await t.cmd('effect clear @s');
    const r = await done('eat');
    assert.deepEqual(Object.keys(r.eaten), ['minecraft:cooked_beef']);
    assert(parseInt(r.food) >= 18, r.food);
    await done('eat', { item: 'golden_apple' });
    assert.equal((await done('eat')).reason, 'not hungry');
    await t.cmd('difficulty peaceful');
  });
  await t.step('use_item throws and draws', async () => {
    const { x, z } = await t.arena(400, 0, { give: ['bow', 'arrow 4', 'snowball 2', 'water_bucket', 'bucket'] });
    await done('use_item', { item: 'snowball' });
    assert.equal(await t.count('minecraft:snowball'), 1);
    await done('use_item', { item: 'bow', hold_seconds: 1.1, x: x + 0.5, y: y + 2, z: z + 10 });
    assert.equal(await t.count('minecraft:arrow'), 3);
    await done('use_item', { item: 'water_bucket', x: x + 0.5, y: y - 0.1, z: z + 2.5 });
    assert.equal((await block(x, y, z + 2)).block, 'minecraft:water');
    await done('use_item', { item: 'bucket', x: x + 0.5, y: y + 0.5, z: z + 2.5 });
    assert.equal(await t.count('minecraft:water_bucket'), 1);
  });
  await t.step('sleep', async () => {
    const { x, z } = await t.arena(400, 0);
    await t.cmd(`setblock ${x + 4} ${y} ${z + 5} red_bed[facing=south,part=head]`, `setblock ${x + 4} ${y} ${z + 4} red_bed[facing=south,part=foot]`, 'time set day');
    let r = await t.task('sleep');
    assert.equal(r.status, 'failed');
    assert.match(JSON.stringify(r.game_messages_untrusted), /only at night|You can sleep/);
    // The night only ends in a world where time passes.
    await t.cmd('time set night', `gamerule ${rule('doDaylightCycle')} true`);
    r = await done('sleep', {}, 40000);
    assert.equal(r.reason, 'slept through the night');
    assert.equal((await t.status()).time.phase, 'day');
    await t.cmd(`gamerule ${rule('doDaylightCycle')} false`);
  });
}
