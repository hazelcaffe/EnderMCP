// Create, played as intended: read how a machine works, build it, set its dials and filters, and find out why it stands
// still.
import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { sleep, until } from '../lib/runner.mjs';
import { mcAtLeast } from '../lib/versions.mjs';

// On Fabric it is a project of its own.
create.mods = loader => locked(loader, loader === 'fabric' || loader === 'quilt' ? 'create-fabric' : 'create');
create.loaders = mcAtLeast('1.21') ? ['neoforge'] : ['forge', 'fabric'];
create.minutes = 8;

export default async function create(t) {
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

  await t.step('create: the AI is told about the create tools and can read the ponder texts', async () => {
    assert.match(t.mcp.client.getInstructions(), /- create: .*create_guide/);
    const r = await t.call('create_guide', { search: 'mechanical press' });
    assert(r.pages.some(p => p.about === 'create:mechanical_press' && p.text.some(l => /beneath/.test(l))), JSON.stringify(r).slice(0, 1500));
    assert((await t.call('create_guide', { search: 'goggles' })).pages.length > 0);
    assert.match(await t.fails('create_guide', { search: 'qwertz' }), /Nothing found/);
  });
  await t.step('create: builds a press, sets the speed of its motor and presses iron', async () => {
    const { x, z } = await t.arena(1300, 0, { give: ['create:creative_motor', 'create:mechanical_press', 'create:depot', 'iron_ingot 3', 'create:goggles', 'create:wrench'] });
    await t.cmd(`fill ${x - 1} ${y} ${z + 4} ${x - 1} ${y + 2} ${z + 4} stone`, `fill ${x} ${y} ${z + 5} ${x} ${y + 1} ${z + 5} stone`);
    await done('place_block', { item: 'create:depot', x, y, z: z + 4 });
    const press = await done('place_block', { item: 'create:mechanical_press', x, y: y + 2, z: z + 4, properties: 'facing=north' });
    assert.equal(press.properties.facing, 'north', JSON.stringify(press));
    const motor = await done('place_block', { item: 'create:creative_motor', x, y: y + 2, z: z + 5, properties: 'facing=north' });
    assert.equal(motor.properties.facing, 'north', JSON.stringify(motor));
    const before = await t.call('create_inspect', { x, y: y + 2, z: z + 5 });
    assert(before.boxes[0].dial && before.boxes[0].max === 256 && before.boxes[0].rows.length === 2, JSON.stringify(before));
    assert(before.note && !before.goggles_show, JSON.stringify(before));
    const set = await done('create_set_value', { x, y: y + 2, z: z + 5, value: '128' });
    assert.equal(set.value, 128, JSON.stringify(set));
    await until(async () => Math.abs((await t.call('create_inspect', { x, y: y + 2, z: z + 4 })).rpm) === 128);
    assert.match((await fails('create_set_value', { x, y: y + 2, z: z + 5, value: '9999' })).reason, /0 to 256/);
    assert.match((await fails('create_set_value', { x, y, z: z + 4, value: '1' })).reason, /no dial/);
    assert.match((await done('interact_block', { x, y, z: z + 4, item: 'iron_ingot', face: 'north' })).note, /face up/);
    assert.match((await t.call('create_inspect', { x, y, z: z + 4 })).how, /face up/);
    await done('interact_block', { x, y, z: z + 4, item: 'iron_ingot', face: 'up' });
    await until(async () => (await t.call('create_inspect', { x, y, z: z + 4 })).holds.item === 'create:iron_sheet', { what: 'the iron is pressed' });
    const r = await done('interact_block', { x, y, z: z + 4, face: 'up' });
    assert(r.gained['create:iron_sheet'] >= 1, JSON.stringify(r));
    await t.call('equip', { item: 'create:goggles' });
    const with_goggles = await t.call('create_inspect', { x, y: y + 2, z: z + 4 });
    assert(with_goggles.goggles_show.some(l => /stress/i.test(l)), JSON.stringify(with_goggles));
    if (t.verbose) console.log('       ' + JSON.stringify(with_goggles));
    await t.shot('create-press');
  });
  await t.step('create: connects two shafts with a belt that carries items', async () => {
    const { x, z } = await t.arena(1300, 0, { give: ['create:shaft 2', 'create:belt_connector', 'create:creative_motor', 'iron_ingot'] });
    for (const dx of [-2, 2]) {
      const r = await done('place_block', { item: 'create:shaft', x: x + dx, y, z: z + 4, properties: 'axis=z' });
      assert.equal(r.properties.axis, 'z', JSON.stringify(r));
    }
    await done('interact_block', { x: x - 2, y, z: z + 4, item: 'create:belt_connector' });
    await done('interact_block', { x: x + 2, y, z: z + 4, item: 'create:belt_connector' });
    for (let dx = -2; dx <= 2; dx++) assert.equal((await t.call('get_block', { x: x + dx, y, z: z + 4 })).block, 'create:belt', `${dx}`);
    const motor = await done('place_block', { item: 'create:creative_motor', x: x + 2, y, z: z + 5, properties: 'facing=north' });
    assert.equal(motor.properties.facing, 'north', JSON.stringify(motor));
    await done('create_set_value', { x: x + 2, y, z: z + 5, value: '32' });
    const net = await done('create_kinetics', {});
    assert(net.networks.length === 1 && net.networks[0].rpm === 32 && net.networks[0].blocks['create:belt'] === 5 && net.networks[0].driven_by[0].id === 'create:creative_motor' && !net.networks[0].problem, JSON.stringify(net));
    await done('goto', { x: x - 1, y, z: z + 2 });
    await done('look_at', { x: x - 1 + 0.5, y: y + 0.8, z: z + 4.5 });
    await t.call('drop_item', { item: 'iron_ingot', count: 1 });
    await until(async () => JSON.stringify((await t.call('create_inspect', { x, y, z: z + 4 })).carries).includes('minecraft:iron_ingot'), { what: 'the ingot is on the belt' });
    await until(async () => JSON.stringify(await t.call('get_entities', { category: 'item', radius: 16 })).includes('minecraft:iron_ingot'), { what: 'the ingot falls off the end of the belt' });
  });
  await t.step('create: sets a filter and its amount', async () => {
    const { x, z } = await t.arena(1300, 0, { give: ['chest', 'create:brass_funnel', 'iron_ingot'] });
    await done('place_block', { item: 'chest', x, y, z: z + 4 });
    const f = await done('place_block', { item: 'create:brass_funnel', x, y, z: z + 3, against: 'south' });
    assert.equal(f.block, 'create:brass_funnel', JSON.stringify(f));
    assert.equal((await done('create_set_filter', { x, y, z: z + 3, item: 'iron_ingot' })).filter, 'minecraft:iron_ingot');
    assert.equal(await t.count('minecraft:iron_ingot'), 1);
    const seen = await t.call('create_inspect', { x, y, z: z + 3 });
    if (t.verbose) console.log('       ' + JSON.stringify(seen));
    if (seen.boxes[0].dial) assert.equal((await done('create_set_value', { x, y, z: z + 3, value: '8' })).value, 8);
    assert.match((await fails('create_set_filter', { x, y, z: z + 3, item: 'diamond' })).reason, /don't carry/);
    assert.equal((await done('create_set_filter', { x, y, z: z + 3 })).filter, 'none');
  });
  await t.step('create: finds an overstressed network and what does not turn', async () => {
    const { x, z } = await t.arena(1300, 0, { give: ['iron_pickaxe'] });
    await t.cmd(`setblock ${x + 5} ${y + 1} ${z + 3} create:hand_crank[facing=west]`, `setblock ${x + 4} ${y + 1} ${z + 3} create:shaft[axis=x]`);
    // A water wheel turns slowly and is weak: enough for a few presses, too weak for many.
    await t.cmd(`setblock ${x} ${y + 1} ${z + 2} create:water_wheel[facing=north]`, ...[3, 4, 5, 6, 7, 8].map(dz => `setblock ${x} ${y + 1} ${z + dz} create:mechanical_press[facing=north]`),
      `setblock ${x - 1} ${y + 3} ${z + 2} water`);
    const problem = async () => (await done('create_kinetics', {})).networks.map(n => n.problem ?? '').join('');
    await until(async () => /overstressed/.test(await problem()), { timeoutMs: 15000, what: 'the wheel is too weak' });
    // Create connects one press after the other.
    await until(async () => /overstressed/.test((await t.call('create_inspect', { x, y: y + 1, z: z + 5 })).problem), { timeoutMs: 15000, what: 'the press knows it too' });
    const all = await done('create_kinetics', {});
    assert(all.not_turning.some(b => b.id === 'create:shaft'), JSON.stringify(all));
    await done('break_block', { x, y: y + 1, z: z + 5 });
    await until(async () => !/overstressed/.test(await problem()), { what: 'it turns again with fewer machines' });
    assert(Math.abs((await t.call('create_inspect', { x, y: y + 1, z: z + 4 })).rpm) > 0);
  });
}
