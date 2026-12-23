// mine and collect_items.
import assert from 'node:assert/strict';
import { sleep, until } from '../lib/runner.mjs';
import { stack } from '../lib/versions.mjs';

export default async function mine(t) {
  const y = t.y;
  await t.step('mine breaks exactly the number asked for and collects the drops', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['stone_pickaxe'] });
    await t.cmd(`fill ${x + 3} ${y} ${z + 3} ${x + 5} ${y + 1} ${z + 4} iron_ore`);
    const r = await t.task('mine', { blocks: ['iron_ore'], count: 5 });
    assert.equal(r.reason, 'mined 5/5');
    assert.deepEqual(r.collected, { 'minecraft:raw_iron': 5 });
    assert.equal(await t.count('minecraft:raw_iron'), 5);
    assert.equal((await t.call('find_blocks', { blocks: ['iron_ore'], radius: 20 })).found.length, 7);
  });
  await t.step('mine digs to buried blocks', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['iron_pickaxe'] });
    await t.cmd(`fill ${x + 2} ${y} ${z + 2} ${x + 8} ${y + 6} ${z + 8} stone`, `setblock ${x + 5} ${y + 3} ${z + 5} diamond_ore`, `setblock ${x + 6} ${y} ${z + 5} diamond_ore`);
    let r = await t.task('mine', { blocks: ['diamond_ore'], count: 2, allow_dig: false });
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /no way found.*mined 0\/2/);
    r = await t.task('mine', { blocks: ['diamond_ore'], count: 2 });
    assert.equal(r.reason, 'mined 2/2', JSON.stringify(r));
    assert.equal(r.collected['minecraft:diamond'], 2);
  });
  await t.step('mine explains what it can not do', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['wooden_pickaxe'] });
    await t.cmd(`setblock ${x + 3} ${y} ${z} iron_ore`, `setblock ${x} ${y} ${z + 5} coal_ore`);
    let r = await t.task('mine', { blocks: ['iron_ore'] });
    assert.match(r.reason, /drops nothing with the tools you carry.*mined 0\/1/);
    r = await t.task('mine', { blocks: ['coal_ore'], count: 3, radius: 20 });
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /no more coal_ore within 20 blocks, mined 1\/3/);
    assert.match(await t.fails('mine', { blocks: ['no_such_ore'] }), /Unknown block/);
  });
  await t.step('mine stops when the inventory is full', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['stone_pickaxe', 'dirt 2176', 'raw_iron 62'] });
    await t.cmd(`fill ${x + 3} ${y} ${z} ${x + 3} ${y} ${z + 4} iron_ore`);
    assert.equal((await t.call('get_inventory')).free_slots, 0);
    const r = await t.task('mine', { blocks: ['iron_ore'], count: 5 });
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /inventory full, mined \d\/5/);
    assert.equal(await t.count('minecraft:raw_iron'), 64);
  });
  await t.step('mine leaves blocks next to lava alone', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['iron_pickaxe'] });
    await t.cmd(`fill ${x + 3} ${y} ${z} ${x + 5} ${y + 2} ${z + 2} stone`, `setblock ${x + 4} ${y + 1} ${z + 1} lava`, `setblock ${x + 3} ${y + 1} ${z + 1} gold_ore`);
    const r = await t.task('mine', { blocks: ['gold_ore'], radius: 16 });
    assert.match(r.reason, /1 next to lava were left alone/);
    await t.cmd(`setblock ${x + 4} ${y + 1} ${z + 1} stone`);
  });
  await t.step('mine takes a whole tree from the ground', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['iron_axe', 'dirt 10'] });
    await t.cmd(`fill ${x + 4} ${y} ${z + 1} ${x + 4} ${y + 4} ${z + 1} oak_log`, `fill ${x + 3} ${y + 3} ${z} ${x + 5} ${y + 5} ${z + 2} oak_leaves[persistent=true] keep`);
    const r = await t.task('mine', { blocks: ['#minecraft:logs'], count: 5, allow_pillar: true });
    assert.equal(r.reason, 'mined 5/5', JSON.stringify(r));
    assert.equal(r.collected['minecraft:oak_log'], 5);
  });
  await t.step('mine works under water and comes up for air', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['stone_pickaxe'] });
    // A deep pool with ore that hangs in the water, so it can only be broken from the bottom.
    await t.cmd(`fill ${x + 2} ${y} ${z + 2} ${x + 8} ${y + 4} ${z + 8} glass`, `fill ${x + 3} ${y} ${z + 3} ${x + 7} ${y + 4} ${z + 7} water`,
      `setblock ${x + 5} ${y + 3} ${z + 5} iron_ore`, `fill ${x + 4} ${y - 1} ${z + 4} ${x + 6} ${y - 1} ${z + 6} clay`, `tp @s ${x + 3.5} ${y + 4} ${z + 3.5}`);
    await until(async () => /under water/.test((await t.status()).danger));
    let r = await t.task('mine', { blocks: ['iron_ore'], radius: 12 });
    assert.equal(r.reason, 'mined 1/1', JSON.stringify(r));
    // By hand this takes longer than one breath.
    r = await t.task('mine', { blocks: ['clay'], count: 3, radius: 12 });
    assert.equal(r.reason, 'mined 3/3', JSON.stringify(r));
    assert.equal((await t.status()).health, '20.0/20.0');
  });
  await t.step('mine gives up on what it only sees from a ladder', async () => {
    const { x, z } = await t.arena(300, 0, { give: ['stone_pickaxe'] });
    await t.cmd(`fill ${x + 4} ${y} ${z} ${x + 4} ${y + 7} ${z} bedrock`, `setblock ${x + 4} ${y + 7} ${z} iron_ore`, `fill ${x + 3} ${y} ${z} ${x + 3} ${y + 6} ${z} ladder[facing=west]`);
    const r = await t.task('mine', { blocks: ['iron_ore'], radius: 12, allow_dig: false });
    assert.equal(r.status, 'failed', JSON.stringify(r));
    assert.match(r.reason, /mined 0\/1/);
  });
  await t.step('collect_items picks up what is asked for', async () => {
    const { x, z } = await t.arena(300, 0);
    await t.cmd(`summon item ${x + 6} ${y} ${z + 2} {Item:${stack('apple', 3)}}`, `summon item ${x - 5} ${y} ${z + 6} {Item:${stack('apple', 2)}}`, `summon item ${x} ${y} ${z + 8} {Item:${stack('stick', 1)}}`);
    await sleep(300);
    const r = await t.task('collect_items', { items: ['apple'] });
    assert.equal(r.status, 'done', JSON.stringify(r));
    assert.deepEqual(r.collected, { 'minecraft:apple': 5 });
    assert.match(await t.fails('collect_items', { items: ['bread'] }), /no dropped items/);
  });
}
