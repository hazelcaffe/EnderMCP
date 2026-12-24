// Applied Energistics 2, as a player with a growing ME network uses it: the tools build it, fill it, craft in it and
// find out what is wrong with it.
import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { sleep, until } from '../lib/runner.mjs';
import { mcAtLeast } from '../lib/versions.mjs';

ae2.mods = loader => locked(loader, 'ae2');
ae2.loaders = mcAtLeast('1.21') ? ['neoforge'] : ['forge', 'fabric'];
ae2.minutes = 8;

/** A charged terminal that knows its access point: components, or NBT before 1.20.5. */
const linked = pos => {
  const target = `{dimension:"minecraft:overworld",pos:[I;${pos}]}`;
  return mcAtLeast('1.20.5') ? `[ae2:stored_energy=100000.0d,ae2:wireless_link_target=${target}]` : `{internalCurrentPower:100000.0d,accessPoint:${target}}`;
};

export default async function ae2(t) {
  const y = t.y;
  const done = async (tool, args) => {
    const r = await t.task(tool, args, 90000);
    assert.equal(r.status, 'done', `${tool} ${JSON.stringify(args)}: ${JSON.stringify(r)}`);
    return r;
  };
  const fails = async (tool, args) => {
    const r = await t.task(tool, args, 60000).catch(e => ({ status: 'failed', reason: e.message }));
    assert.equal(r.status, 'failed', JSON.stringify(r));
    return r;
  };
  const stored = async id => (await done('ae2_storage', { search: id })).entries.find(e => e.id === 'minecraft:' + id || e.id === id)?.stored ?? 0;
  /** Everything of one kind goes from the inventory into the open container. */
  const fill = async (item, count) => done('move_items', { item, to: 'container', ...(count && { count }) });
  let x, z;

  await t.step('ae2: the AI is told about the ae2 tools and finds pages in the guide', async () => {
    assert.match(t.mcp.client.getInstructions(), /- ae2: .*ae2_/);
    const found = await t.call('ae2_guide', { search: 'channels' });
    assert(found.pages.some(p => p.page === 'ae2-mechanics/channels'), JSON.stringify(found));
    const page = await t.call('ae2_guide', { page: 'ae2-mechanics/channels' });
    assert(/controller/i.test(page.text) && !/<GameScene/.test(page.text), page.text.slice(0, 300));
    assert.match(await t.fails('ae2_guide', { page: 'nope' }), /Search first/);
  });
  await t.step('ae2: builds a small network with cables, a drive and terminals', async () => {
    ({ x, z } = await t.arena(1200, 0, {
      give: ['ae2:creative_energy_cell', 'ae2:drive', 'ae2:item_storage_cell_4k 2', 'ae2:fluix_glass_cable 12', 'ae2:crafting_terminal', 'ae2:pattern_encoding_terminal', 'cobblestone 128',
        'oak_log 8', 'iron_ingot 30', 'ae2:blank_pattern 8', 'ae2:pattern_provider', 'ae2:molecular_assembler', 'ae2:1k_crafting_storage', 'chest', 'ae2:import_bus', 'ae2:network_tool'],
    }));
    await done('place_block', { item: 'ae2:creative_energy_cell', x: x - 3, y, z: z + 4 });
    await done('ae2_place_part', { item: 'ae2:fluix_glass_cable', x: x - 2, y, z: z + 4, to_x: x + 4 });
    await done('place_block', { item: 'ae2:drive', x: x - 1, y: y + 1, z: z + 4 });
    await done('ae2_place_part', { item: 'ae2:crafting_terminal', x: x + 1, y, z: z + 4, side: 'north' });
    await done('ae2_place_part', { item: 'ae2:pattern_encoding_terminal', x: x + 3, y, z: z + 4, side: 'north' });
    assert.match((await fails('ae2_place_part', { item: 'ae2:import_bus', x: x + 2, y, z: z + 4 })).reason, /which side/);
    assert.match((await fails('place_block', { item: 'ae2:import_bus', x: x + 2, y, z: z + 3 })).reason, /ae2_place_part|not a block/);
    await done('interact_block', { x: x - 1, y: y + 1, z: z + 4 });
    await fill('ae2:item_storage_cell_4k');
    await t.call('close_screen');
    const cable = await t.call('ae2_inspect', { x: x + 1, y, z: z + 4 });
    assert.deepEqual(cable.parts.map(p => p.id + '@' + p.place), ['ae2:fluix_glass_cable@center', 'ae2:crafting_terminal@north'], JSON.stringify(cable));
    const drive = await t.call('ae2_inspect', { x: x - 1, y: y + 1, z: z + 4 });
    assert(drive.cells.length === 2 && drive.cells.every(c => c.state === 'empty') && drive.free_bays === 8 && drive.problem === undefined, JSON.stringify(drive));
    await t.shot('ae2-network');
  });
  await t.step('ae2: stores and takes exact numbers of items', async () => {
    assert.equal((await done('ae2_storage', {})).kinds_in_network, 0);
    assert.equal((await done('ae2_put', { items: ['cobblestone'], count: 100 })).stored, 100);
    assert.equal(await t.count('minecraft:cobblestone'), 28);
    assert.equal(await stored('cobblestone'), 100);
    await done('ae2_put', { items: ['minecraft:cobblestone', 'oak_log', 'iron_ingot'] });
    assert.equal(await t.count('minecraft:cobblestone'), 0);
    assert.equal((await done('ae2_take', { item: 'cobblestone', count: 70 })).taken, 70);
    assert.equal(await t.count('minecraft:cobblestone'), 70);
    assert.equal(await stored('cobblestone'), 58);
    assert.equal((await done('ae2_take', { item: '#minecraft:logs' })).taken, 1);
    assert.match((await fails('ae2_take', { item: 'cobblestone', count: 500 })).reason, /only 58/);
    assert.match((await fails('ae2_put', { items: ['diamond'] })).reason, /no diamond/);
    const all = await done('ae2_storage', { limit: 2 });
    assert.deepEqual(all.entries.map(e => [e.id, e.stored]), [['minecraft:cobblestone', 58], ['minecraft:iron_ingot', 30]]);
    assert.equal(all.next_offset, 2);
    await done('ae2_put', { items: ['oak_log'] });
  });
  await t.step('ae2: teaches the network recipes and lets it craft', async () => {
    assert.match((await fails('ae2_craft', { item: 'stick', count: 8 })).reason, /no pattern/);
    await done('place_block', { item: 'ae2:pattern_provider', x: x + 1, y: y + 1, z: z + 4 });
    await done('place_block', { item: 'ae2:molecular_assembler', x: x + 1, y: y + 2, z: z + 4 });
    await done('place_block', { item: 'ae2:1k_crafting_storage', x: x + 3, y: y + 1, z: z + 4 });
    assert.match((await fails('ae2_encode_pattern', { item: 'red_dye' })).reason, /minecraft:red_dye_from_/);
    const planks = await done('ae2_encode_pattern', { item: 'oak_planks' });
    assert.deepEqual(planks.outputs, [{ id: 'minecraft:oak_planks', amount: 4 }], JSON.stringify(planks));
    assert.equal(planks.pattern, 'ae2:crafting_pattern');
    await done('ae2_encode_pattern', { recipe: 'minecraft:stick' });
    const mine = (await t.call('get_inventory')).slots;
    assert.equal(mine.filter(s => s.item === 'ae2:blank_pattern').reduce((n, s) => n + s.count, 0), 6, 'the other blank patterns are not in the inventory');
    assert(mine.filter(s => s.item === 'ae2:crafting_pattern').some(s => /Stick/.test(s.details_untrusted)), JSON.stringify(mine));
    await done('interact_block', { x: x + 1, y: y + 1, z: z + 4 });
    await fill('ae2:crafting_pattern');
    await t.call('close_screen');
    const plan = await done('ae2_craft', { item: 'stick', count: 16, plan_only: true });
    assert.deepEqual(plan.plan.uses, [{ id: 'minecraft:oak_log', amount: 2 }], JSON.stringify(plan));
    assert.equal(await stored('stick'), 0);
    const r = await done('ae2_craft', { item: 'stick', count: 16 });
    assert.match(r.reason, /crafted 16/, JSON.stringify(r));
    assert.equal(await stored('stick'), 16);
    const missing = await fails('ae2_craft', { item: 'stick', count: 400 });
    assert(missing.plan.missing.some(m => m.id === 'minecraft:oak_log'), JSON.stringify(missing));
  });
  await t.step('ae2: watches and cancels a job', async () => {
    const before = await stored('oak_log');
    const r = await done('ae2_craft', { item: 'stick', count: 40, wait: false });
    assert.equal(r.started, true, JSON.stringify(r));
    const jobs = await done('ae2_crafting', {});
    assert(jobs.cpus.length === 1 && jobs.cpus[0].crafting.id === 'minecraft:stick' && jobs.cpus[0].steps.length > 0, JSON.stringify(jobs));
    assert.equal((await done('ae2_crafting', { cancel: 'stick' })).cancelled, 1);
    assert.equal((await done('ae2_crafting', {})).cpus[0].idle, true);
    assert.match((await fails('ae2_crafting', { cancel: 'stick' })).reason, /no CPU is crafting/);
    assert(await stored('oak_log') >= before - 5);
  });
  await t.step('ae2: writes a pattern for a machine', async () => {
    const r = await done('ae2_encode_pattern', { inputs: ['8 iron_ingot', '1000 water'], outputs: ['1 minecraft:diamond', '2 minecraft:coal'] });
    assert.equal(r.pattern, 'ae2:processing_pattern');
    assert.deepEqual(r.outputs, [{ id: 'minecraft:diamond', amount: 1 }, { id: 'minecraft:coal', amount: 2 }]);
    assert(r.inputs.some(i => i.id === 'minecraft:water' && i.amount === 1000), JSON.stringify(r));
    assert.equal(await t.count('ae2:processing_pattern'), 1);
  });
  await t.step('ae2: connects a chest with an import bus and sets its filter', async () => {
    await done('place_block', { item: 'chest', x: x + 5, y, z: z + 3 });
    await done('ae2_place_part', { item: 'ae2:import_bus', x: x + 5, y, z: z + 4, side: 'north' });
    await done('ae2_place_part', { item: 'ae2:fluix_glass_cable', x: x + 5, y, z: z + 4 });
    assert.equal((await done('ae2_use_part', { x: x + 5, y, z: z + 4, side: 'north' })).part, 'ae2:import_bus');
    const screen = await t.call('read_screen');
    assert(screen.ae2.icon_buttons.length > 0 && screen.ae2.filter_slots, JSON.stringify(screen.ae2));
    await t.call('ae2_set_filter', { item: 'gold_ingot' });
    await until(async () => (await t.call('read_screen')).ae2.filters.some(f => f.id === 'minecraft:gold_ingot'));
    await t.call('close_screen');
    await t.cmd(`item replace block ${x + 5} ${y} ${z + 3} container.0 with gold_ingot 5`, `item replace block ${x + 5} ${y} ${z + 3} container.1 with diamond 5`);
    await until(async () => await stored('gold_ingot') === 5, { what: 'gold arrives in the network' });
    assert.equal(await stored('diamond'), 0);
    await t.cmd('give @s ae2:certus_quartz_wrench', 'give @s ae2:speed_card');
    await done('ae2_use_part', { x: x + 5, y, z: z + 4, side: 'north', item: 'ae2:speed_card' });
    // Before 1.20.5 the now empty hand's turn of the same click opens the bus, as it does for a person.
    if ((await t.status()).open_screen) await t.call('close_screen');
    assert.equal(await t.count('ae2:speed_card'), 0, 'the upgrade card is still there');
    assert.equal((await done('ae2_use_part', { x: x + 3, y, z: z + 4, side: 'north', item: 'ae2:certus_quartz_wrench', sneak: true })).part, 'removed');
    assert.match((await fails('ae2_use_part', { x: x + 3, y, z: z + 4, side: 'north' })).reason, /no part/);
  });
  await t.step('ae2: uses a wireless terminal from the inventory', async () => {
    await t.cmd(`setblock ${x + 5} ${y + 1} ${z + 4} ae2:wireless_access_point[facing=up]`,
      `give @s ae2:wireless_terminal${linked([x + 5, y + 1, z + 4])}`, `tp @s ${x + 0.5} ${y} ${z - 9.5}`);
    await sleep(500);
    assert.equal(await stored('gold_ingot'), 5);
    const p = (await t.status()).position.block;
    assert.equal(p[2], z - 10, 'walked although it has a wireless terminal');
  });
  await t.step('ae2: finds out what is wrong', async () => {
    const ok = await done('ae2_network', {});
    assert.deepEqual(ok.problems, [], JSON.stringify(ok));
    assert.equal(ok.devices['ae2:drive'], 1);
    assert(ok.network.channels_used >= 4 && ok.network.power_capacity_ae > 0 && ok.network.machines.some(m => m.id === 'ae2:drive'), JSON.stringify(ok));
    if (t.verbose) console.log('       ' + JSON.stringify(ok.network));
    assert.equal(ok.separate_networks, undefined, JSON.stringify(ok));
    await t.cmd('clear @s ae2:wireless_terminal', `setblock ${x - 2} ${y} ${z + 4} air`);
    await sleep(1500);
    const cut = await done('ae2_network', {});
    assert.equal(cut.separate_networks.length, 2, JSON.stringify(cut));
    assert.deepEqual(cut.gaps_of_one_block.map(g => g.position), [[x - 2, y, z + 4]], JSON.stringify(cut));
    assert(cut.separate_networks.some(n => n.has_power === false && n.energy_from === 'nothing'), JSON.stringify(cut));
    assert.match((await t.call('ae2_inspect', { x: x + 1, y: y + 1, z: z + 4 })).problem, /no power/);
    await t.cmd(`setblock ${x - 3} ${y} ${z + 4} air`);
    await sleep(1500);
    const bad = await done('ae2_network', {});
    assert(bad.problems.some(p => p.id === 'ae2:drive' && /power/.test(p.problem)), JSON.stringify(bad));
    assert.equal((await t.status()).open_screen, undefined, 'a screen is still open');
    assert.match((await fails('ae2_storage', {})).reason, /no connection/);
  });
}
