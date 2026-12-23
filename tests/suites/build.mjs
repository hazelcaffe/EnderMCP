// Placing blocks the right way round, breaking single blocks and building from a plan.
import assert from 'node:assert/strict';

export default async function build(t) {
  const y = t.y;
  const done = async (tool, args) => {
    const r = await t.task(tool, args, 170000);
    assert.equal(r.status, 'done', `${tool} ${JSON.stringify(args)}: ${JSON.stringify(r)}`);
    return r;
  };
  const failure = async (tool, args) => {
    const r = await t.task(tool, args, 90000).catch(e => ({ status: 'failed', reason: e.message }));
    assert.equal(r.status, 'failed', JSON.stringify(r));
    return r;
  };
  const block = async (x, y, z) => { const b = await t.call('get_block', { x, y, z }); return { id: b.block, ...b.properties }; };

  await t.step('place_block turns blocks the way they are wanted', async () => {
    const { x, z } = await t.arena(1400, 0, { give: ['furnace 2', 'oak_stairs 3', 'oak_log 2', 'oak_slab', 'observer 3', 'oak_trapdoor', 'stone', 'lever'] });
    let dx = -4;
    for (const [item, properties] of [['furnace', 'facing=north'], ['furnace', 'facing=south'], ['oak_stairs', 'facing=east,half=bottom'], ['oak_stairs', 'facing=west'], ['oak_log', 'axis=x'], ['observer', 'facing=down'], ['observer', 'facing=west']]) {
      const r = await done('place_block', { item, x: x + dx, y, z: z + 4, properties });
      for (const p of properties.split(',')) assert.equal(r.properties[p.split('=')[0]], p.split('=')[1], JSON.stringify(r));
      dx += 1;
    }
    // Facing up takes a look up, which is only possible against something above.
    assert.match((await failure('place_block', { item: 'observer', x: x + 6, y, z: z + 6, properties: 'facing=up' })).reason, /\bup\b/);
    // A log only lies down against something at its end.
    assert.match((await failure('place_block', { item: 'oak_log', x: x - 6, y, z: z + 6, properties: 'axis=z' })).reason, /north or south/);
    await t.cmd(`setblock ${x - 6} ${y} ${z + 7} stone`);
    assert.equal((await done('place_block', { item: 'oak_log', x: x - 6, y, z: z + 6, properties: 'axis=z' })).properties.axis, 'z');
    await done('place_block', { item: 'stone', x: x - 6, y, z: z + 2 });
    assert.equal((await done('place_block', { item: 'oak_slab', x: x - 6, y, z: z + 1, properties: 'type=top' })).properties.type, 'top');
    assert.equal((await done('place_block', { item: 'oak_stairs', x: x - 6, y, z: z + 3, properties: 'facing=north,half=top' })).properties.half, 'top');
    assert.equal((await done('place_block', { item: 'lever', x: x - 5, y, z: z + 2, properties: 'face=wall,facing=east' })).properties.face, 'wall');
    // A trapdoor can't be told to float with its back to nothing.
    assert.match((await failure('place_block', { item: 'oak_trapdoor', x: x + 8, y, z: z + 8, properties: 'half=top,facing=north' })).reason, /half=top/);
    assert.match((await failure('place_block', { item: 'oak_trapdoor', x: x + 8, y, z: z + 8, properties: 'half=side' })).reason, /half/);
  });
  await t.step('break_block breaks one block and picks up the drop', async () => {
    const { x, z } = await t.arena(1400, 0, { give: ['iron_pickaxe', 'iron_axe'] });
    await t.cmd(`fill ${x + 5} ${y} ${z + 5} ${x + 7} ${y} ${z + 7} cobblestone`);
    const r = await done('break_block', { x: x + 6, y, z: z + 6 });
    assert.deepEqual(r.gained, { 'minecraft:cobblestone': 1 });
    assert.equal((await block(x + 5, y, z + 5)).id, 'minecraft:cobblestone');
    assert.match((await failure('break_block', { x: x + 6, y, z: z + 6 })).reason, /nothing to break/);
    assert.match((await failure('break_block', { x: x + 6, y: y - 4, z: z + 6 })).reason, /bedrock can't be broken/);
  });
  await t.step('build puts up a small house', async () => {
    const { x, z } = await t.arena(1400, 0, { give: ['iron_shovel', 'oak_planks 128', 'oak_log 16', 'oak_door', 'glass_pane 4', 'oak_stairs 64', 'cobblestone 64', 'torch 4', 'oak_slab 8', 'dirt 32'] });
    const [a, b, c, d] = [x + 3, z + 3, x + 7, z + 7];
    const parts = [
      { block: 'cobblestone', from: [a, y - 1, b], to: [c, y - 1, d] },
      { block: 'oak_planks', from: [a, y, b], to: [c, y + 2, d], shape: 'walls' },
      ...[[a, b], [a, d], [c, b], [c, d]].map(([px, pz]) => ({ block: 'oak_log[axis=y]', from: [px, y, pz], to: [px, y + 2, pz] })),
      { block: 'oak_door[facing=south]', from: [x + 5, y, b] },
      { block: 'glass_pane', from: [a, y + 1, z + 5] }, { block: 'glass_pane', from: [c, y + 1, z + 5] },
      { block: 'oak_slab[type=double]', from: [x + 4, y + 3, z + 4], to: [x + 4, y + 3, z + 4] }, { block: 'oak_slab[type=bottom]', from: [x + 5, y + 3, z + 4], to: [x + 6, y + 3, z + 4] },
      { block: 'oak_stairs[facing=south]', from: [a, y + 3, b], to: [c, y + 3, b] }, { block: 'oak_stairs[facing=north]', from: [a, y + 3, d], to: [c, y + 3, d] },
      { block: 'wall_torch[facing=north]', from: [x + 4, y + 1, z + 2] },
    ];
    assert.match((await failure('build', { parts: [{ block: 'diamond_block', from: [x, y, z + 2] }] })).reason, /Missing: 1 minecraft:diamond_block/);
    const blocked = await failure('build', { parts: parts.slice(0, 1) });
    assert(blocked.in_the_way === 25 && /in the way/.test(blocked.problems[0].problem), JSON.stringify(blocked));
    const r = await done('build', { parts, replace: true, allow_pillar: true });
    if (t.verbose) console.log('       ' + JSON.stringify(r));
    await t.cmd(`tp @s ${x + 1.5} ${y} ${z - 1.5} -30 5`);
    await t.shot('build-house');
    const door = await block(x + 5, y, b), log = await block(a, y + 2, b), stairs = await block(x + 5, y + 3, d);
    assert(door.id === 'minecraft:oak_door' && door.facing === 'south', JSON.stringify(door));
    assert(log.id === 'minecraft:oak_log' && log.axis === 'y', JSON.stringify(log));
    assert(stairs.id === 'minecraft:oak_stairs' && stairs.facing === 'north' && stairs.half === 'bottom', JSON.stringify(stairs));
    assert.equal((await block(x + 4, y + 3, z + 4)).type, 'double');
    assert.equal((await block(x + 5, y, z + 5)).id, 'minecraft:air');
    // Doing it again finds nothing left to do.
    assert.equal((await done('build', { parts, replace: true })).placed_now, 0);
  });
  await t.step('build sets what is chosen by clicking: delays, modes, open doors, hinges', async () => {
    const { x, z } = await t.arena(1400, 0, { give: ['repeater 2', 'comparator', 'oak_trapdoor', 'oak_fence_gate', 'oak_door 2', 'oak_slab 2'] });
    const wanted = [['repeater', 'delay=3,facing=north'], ['comparator', 'facing=east,mode=subtract'], ['oak_trapdoor', 'facing=south,half=bottom,open=true'], ['oak_fence_gate', 'facing=north,open=true'],
      ['oak_door', 'facing=south,hinge=right,open=false'], ['oak_door', 'facing=south,hinge=left,open=true'], ['oak_slab', 'type=double']];
    const r = await done('build', { parts: wanted.map(([id, p], i) => ({ block: `${id}[${p}]`, from: [x - 6 + i * 2, y, z + 4] })) });
    assert.equal(r.note, undefined, JSON.stringify(r));
    for (const [i, [id, p]] of wanted.entries()) {
      const b = await block(x - 6 + i * 2, y, z + 4);
      assert.equal(b.id, 'minecraft:' + id);
      for (const [k, v] of p.split(',').map(e => e.split('='))) assert.equal(b[k], v, `${id} ${k}: ${JSON.stringify(b)}`);
    }
    assert.match((await failure('place_block', { item: 'repeater', x: x + 1, y, z: z + 1, properties: 'delay=4' })).reason, /interact_block/);
  });
  await t.step('build climbs when it may, and says what is left when it may not', async () => {
    const { x, z } = await t.arena(1400, 0, { give: ['stone_bricks 20', 'dirt 32'] });
    const parts = [{ block: 'stone_bricks', from: [x + 3, y, z + 3], to: [x + 3, y + 7, z + 3] }];
    const low = await failure('build', { parts });
    // Without jumping, a player on the ground sees the top of one block, not of two.
    assert(low.right === 2 && low.problems.length > 0, JSON.stringify(low));
    assert.equal((await done('build', { parts, allow_pillar: true })).right, 8);
    assert.equal(await t.count('minecraft:dirt'), 32, 'the scaffolding is still there');
    // Floating blocks have nothing to be placed against.
    const floating = await failure('build', { parts: [{ block: 'stone_bricks', from: [x - 4, y + 2, z] }] });
    assert(floating.without_support === 1, JSON.stringify(floating));
  });
}
