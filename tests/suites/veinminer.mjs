import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { until } from '../lib/runner.mjs';

// VeinMiner: one break takes a whole vein. mine and break_block have to count it, pick everything up and not get lost.

veinminer.mods = loader => locked(loader, 'veinminer');
veinminer.loaders = ['fabric', 'neoforge'];
veinminer.minutes = 6;
veinminer.config = { commandAllowlist: ['tp **', 'setblock **', 'fill **', 'give **', 'kill **', 'clear **', 'gamemode *', 'veinminer **'] };

export default async function veinminer(t) {
  const y = t.y;
  const left = async block => (await t.call('find_blocks', { blocks: [block], radius: 24 })).found.length;
  const lying = async () => (await t.call('get_entities', { category: 'item', radius: 24 })).total;

  await t.step('veinminer: the AI is told that veins break at once', async () => {
    assert.match(t.mcp.client.getInstructions(), /veinminer/);
    assert.match(JSON.stringify((await t.call('list_mods')).own_tools), /whole connected vein/);
  });
  await t.step('veinminer: mine counts a whole vein and collects every drop', async () => {
    const { x, z } = await t.arena(1700, 0, { give: ['iron_pickaxe'] });
    await t.cmd(`fill ${x + 3} ${y} ${z + 3} ${x + 6} ${y + 2} ${z + 4} iron_ore`);
    const r = await t.task('mine', { blocks: ['iron_ore'], count: 24 });
    assert.match(r.reason, /^mined 24\/24$/, JSON.stringify(r));
    assert.equal(r.collected['minecraft:raw_iron'], 24, JSON.stringify(r));
    assert.equal(await lying(), 0);
  });
  await t.step('veinminer: mine says why it became more, and leaves the next vein alone', async () => {
    const { x, z } = await t.arena(1700, 0, { give: ['iron_pickaxe'] });
    await t.cmd(`fill ${x + 3} ${y} ${z + 3} ${x + 5} ${y + 1} ${z + 3} coal_ore`, `fill ${x - 6} ${y} ${z + 6} ${x - 5} ${y + 1} ${z + 6} coal_ore`);
    const r = await t.task('mine', { blocks: ['coal_ore'], count: 2 });
    assert.equal(r.status, 'done', JSON.stringify(r));
    assert.match(r.reason, /mined 6\/2\. .*vein miner/);
    assert.equal(await left('coal_ore'), 4);
  });
  await t.step('veinminer: mine goes on with other veins until it has enough', async () => {
    const { x, z } = await t.arena(1700, 0, { give: ['iron_pickaxe'] });
    for (const [dx, dz] of [[3, 3], [-4, 4], [0, 8], [6, -4]]) await t.cmd(`fill ${x + dx} ${y} ${z + dz} ${x + dx + 1} ${y + 1} ${z + dz} iron_ore`);
    const r = await t.task('mine', { blocks: ['iron_ore'], count: 12 }, 90000);
    assert.match(r.reason, /^mined 12\/12$/, JSON.stringify(r));
    assert.equal(r.collected['minecraft:raw_iron'], 12);
    assert.equal(await left('iron_ore'), 4);
  });
  await t.step('veinminer: break_block picks up a long vein and says what went', async () => {
    const { x, z } = await t.arena(1700, 0, { give: ['iron_pickaxe'] });
    await t.cmd(`fill ${x - 9} ${y} ${z + 4} ${x + 9} ${y} ${z + 4} iron_ore`);
    const r = await t.task('break_block', { x: x - 9, y, z: z + 4 }, 90000);
    assert.match(r.reason, /and 18 more that went with it/, JSON.stringify(r));
    assert.equal(r.gained['minecraft:raw_iron'], 19, JSON.stringify(r));
    assert.equal(await lying(), 0);
  });
  await t.step('veinminer: blocks that are not in a group still go one by one', async () => {
    const { x, z } = await t.arena(1700, 0, { give: ['iron_pickaxe'] });
    await t.cmd(`fill ${x + 2} ${y} ${z + 3} ${x + 5} ${y + 1} ${z + 3} cobblestone`);
    const r = await t.task('mine', { blocks: ['cobblestone'], count: 3 });
    assert.equal(r.reason, 'mined 3/3', JSON.stringify(r));
    assert.equal(await left('cobblestone'), 5);
  });
  await t.step('veinminer: sneak decides where the server is set to it', async () => {
    const { x, z } = await t.arena(1700, 0, { give: ['iron_pickaxe'] });
    await t.cmd('veinminer settings mustSneak on', `fill ${x + 3} ${y} ${z + 3} ${x + 6} ${y + 1} ${z + 4} iron_ore`);
    let r = await t.task('mine', { blocks: ['iron_ore'], count: 3 });
    assert.equal(r.reason, 'mined 3/3', JSON.stringify(r));
    r = await t.task('mine', { blocks: ['iron_ore'], count: 13, sneak: true });
    assert.equal(r.reason, 'mined 13/13', JSON.stringify(r));
    assert(r.seconds < 8, 'the vein went at once: ' + JSON.stringify(r));
    await t.cmd('veinminer settings mustSneak off');
  });
  await t.step('veinminer: a delay between the blocks does not confuse the count', async () => {
    const { x, z } = await t.arena(1700, 0, { give: ['iron_pickaxe'] });
    await t.cmd('veinminer settings delay 3', `fill ${x + 3} ${y} ${z + 3} ${x + 6} ${y + 2} ${z + 4} iron_ore`);
    const r = await t.task('mine', { blocks: ['iron_ore'], count: 5 }, 60000);
    assert.match(r.reason, /mined 24\/5/, JSON.stringify(r));
    assert.equal(r.collected['minecraft:raw_iron'], 24);
    await t.cmd('veinminer settings delay 0');
  });
  await t.step('mine counts plants that fall together', async () => {
    const { x, z } = await t.arena(1700, 0);
    await t.cmd(`setblock ${x + 4} ${y - 1} ${z + 5} water`, `setblock ${x + 4} ${y - 1} ${z + 4} sand`, `fill ${x + 4} ${y} ${z + 4} ${x + 4} ${y + 2} ${z + 4} sugar_cane`);
    const r = await t.task('mine', { blocks: ['sugar_cane'], count: 3 });
    assert.equal(r.reason, 'mined 3/3', JSON.stringify(r));
    await until(async () => await t.count('minecraft:sugar_cane') === 3, { what: 'three canes' });
  });
}
