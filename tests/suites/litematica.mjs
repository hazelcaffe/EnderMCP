// Litematica: the AI saves a structure, places it as a hologram, checks what it needs and builds it by hand.
import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { until } from '../lib/runner.mjs';

litematica.mods = loader => locked(loader, 'litematica');
litematica.loaders = ['fabric'];
litematica.minutes = 8;

export default async function litematica(t) {
  const y = t.y;
  const done = async (tool, args) => {
    const r = await t.task(tool, args, 170000);
    assert.equal(r.status, 'done', `${tool} ${JSON.stringify(args)}: ${JSON.stringify(r)}`);
    return r;
  };

  await t.step('litematica: the AI is told about it', async () => {
    assert.match(t.mcp.client.getInstructions(), /- litematica: .*litematica_build/);
    assert.deepEqual((await t.call('litematica_list')).placements, []);
    assert.match(await t.fails('litematica_check'), /No schematic is placed/);
  });
  await t.step('litematica: saves a structure from the world', async () => {
    const { x, z } = await t.arena(1500, 0);
    // A small hut with things that must be turned the right way.
    await t.cmd(`fill ${x + 3} ${y} ${z + 3} ${x + 6} ${y + 2} ${z + 6} oak_planks hollow`, `fill ${x + 3} ${y + 3} ${z + 3} ${x + 6} ${y + 3} ${z + 3} cobblestone_stairs[facing=south]`,
      `setblock ${x + 4} ${y} ${z + 3} oak_door[facing=south,half=lower]`, `setblock ${x + 4} ${y + 1} ${z + 3} oak_door[facing=south,half=upper]`,
      `setblock ${x + 3} ${y + 3} ${z + 6} oak_log[axis=x]`, `setblock ${x + 5} ${y + 1} ${z + 2} wall_torch[facing=north]`, `setblock ${x + 3} ${y} ${z + 2} repeater[facing=north,delay=4]`);
    const r = await t.call('litematica_save', { name: 'hut', x1: x + 3, y1: y, z1: z + 2, x2: x + 6, y2: y + 3, z2: z + 6 });
    assert(r.file === 'hut.litematic' && r.blocks > 40, JSON.stringify(r));
    assert.match(await t.fails('litematica_save', { name: 'hut', x1: x, y1: y, z1: z, x2: x, y2: y, z2: z }), /exists already/);
    assert.match(await t.fails('litematica_save', { name: '../hut2', x1: x, y1: y, z1: z, x2: x, y2: y, z2: z }), /letters, digits/);
    assert.deepEqual((await t.call('litematica_list')).files, ['hut.litematic']);
  });
  await t.step('litematica: places a turned hologram, names the materials and builds it', async () => {
    const { x, z } = await t.arena(1500, 0);
    assert.match(await t.fails('litematica_place', { file: '../../options.txt' }), /no such schematic/);
    const p = await t.call('litematica_place', { file: 'hut', x: x - 4, y, z: z + 3, rotation: '90' });
    assert(p.placement === 'hut' && p.rotation === 90, JSON.stringify(p));
    const check = await until(async () => { try { return await t.call('litematica_check'); } catch { return null; } }, { what: 'the hologram is there' });
    if (t.verbose) console.log('       ' + JSON.stringify(check));
    assert(check.right === 0 && check.missing > 40 && check.materials_to_get['minecraft:oak_door'] === 1 && check.materials_to_get['minecraft:torch'] === 1, JSON.stringify(check));
    await t.cmd(`tp @s ${x + 1.5} ${y} ${z - 1.5} 50 5`);
    await t.shot('litematica-hologram');
    const lacking = await t.task('litematica_build', {}).catch(e => ({ reason: e.message }));
    assert.match(lacking.reason, /Missing: /);
    await t.cmd(...Object.entries(check.materials_to_get).map(([id, n]) => `give @s ${id} ${n}`));
    // The roof is out of reach from the ground.
    const half = await t.task('litematica_build', {}, 170000);
    assert(half.status === 'failed' && half.right >= 40 && /allow_pillar/.test(JSON.stringify(half.problems)), JSON.stringify(half));
    await t.cmd('give @s dirt 16');
    const built = await done('litematica_build', { allow_pillar: true });
    assert((await t.count('minecraft:dirt')) >= 15, 'the scaffolding is still there');
    assert.equal(built.right, built.blocks, JSON.stringify(built));
    const after = await t.call('litematica_check', { placement: 'hut' });
    assert(after.missing === 0 && after.wrong === 0, JSON.stringify(after));
    await t.cmd(`tp @s ${x + 1.5} ${y} ${z - 1.5} 50 5`);
    await t.shot('litematica-built');
    // Turned by 90 degrees, stairs that faced south now face west.
    assert((await t.call('find_blocks', { blocks: ['cobblestone_stairs[facing=west]'], radius: 16, limit: 10 })).found.length === 4, 'stairs');
  });
  await t.step('litematica: moves and removes a placement', async () => {
    const o = (await t.call('litematica_place', { placement: 'hut', y: y + 1, rotation: '0' }));
    assert(o.origin[1] === y + 1 && o.rotation === 0, JSON.stringify(o));
    assert.equal((await t.call('litematica_remove', { placement: 'hut' })).removed, 'hut');
    assert.deepEqual((await t.call('litematica_list')).placements, []);
  });
}
