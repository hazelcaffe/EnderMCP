// Baritone, with its own "api" build installed: its commands as a tool, and as the optional way to walk.
import assert from 'node:assert/strict';
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { locked } from '../lib/mods.mjs';
import * as n from '../lib/nbt.mjs';
import { sleep, until } from '../lib/runner.mjs';
import { mcAtLeast } from '../lib/versions.mjs';

baritone.loaders = ['fabric', 'neoforge', 'forge'];
baritone.mods = loader => locked(loader, 'baritone');
baritone.config = { useBaritone: true };
baritone.minutes = 8;

/** A tiny hut in the Sponge format: a floor of planks, two cobblestone walls and a slab on top. */
const hut = () => {
  const palette = ['minecraft:air', 'minecraft:oak_planks', 'minecraft:cobblestone', 'minecraft:stone_slab[type=bottom,waterlogged=false]'], w = 3, h = 3, l = 3;
  const at = (x, y, z) => y === 0 ? 1 : x !== 1 && y === 1 ? 2 : x === 0 && y === 2 ? 3 : 0;
  const data = [];
  for (let y = 0; y < h; y++) for (let z = 0; z < l; z++) for (let x = 0; x < w; x++) data.push(at(x, y, z));
  return { at, palette, w, h, l, nbt: n.writeNbt(n.compound({
    Version: n.int(2), DataVersion: n.int(3955), Width: n.short(w), Height: n.short(h), Length: n.short(l), PaletteMax: n.int(palette.length),
    Palette: n.compound(Object.fromEntries(palette.map((b, i) => [b, n.int(i)]))), BlockData: n.bytes(data), BlockEntities: n.list(10, []),
    Metadata: n.compound({ WEOffsetX: n.int(0), WEOffsetY: n.int(0), WEOffsetZ: n.int(0) }),
  }), 'Schematic') };
};

export default async function baritone(t) {
  const y = t.y;
  const run = (command, args) => t.task('baritone_run', { command, ...args }, 90000);
  await t.step('the AI is told about Baritone', async () => {
    assert.match(t.mcp.client.getInstructions(), /- baritone: .*baritone_run/);
    assert.match((await t.call('list_mods', { query: 'barito' })).own_tools.baritone, /baritone_run/);
    const tool = (await t.mcp.client.listTools()).tools.find(x => x.name === 'baritone_run');
    assert.match(tool.description, /mine 32 iron_ore/);
  });
  await t.step('Baritone mines a number of ores inside stone', async () => {
    const { x, z } = await t.arena(900, 0, { give: ['diamond_pickaxe'] });
    await t.cmd(`fill ${x - 6} ${y} ${z + 4} ${x + 6} ${y + 3} ${z + 11} stone`, `fill ${x - 1} ${y + 1} ${z + 7} ${x + 2} ${y + 1} ${z + 7} coal_ore`, `setblock ${x - 5} ${y} ${z + 9} coal_ore`);
    // On Fabric up to 1.20.4, Fabric API keeps Baritone from knowing what blocks drop. A number must be refused then.
    let r;
    if (t.loader === 'fabric' && !mcAtLeast('1.20.5')) {
      assert.match(await t.fails('baritone_run', { command: '#mine 4 coal_ore' }), /would not stop at that number/);
      r = await run('mine coal_ore');
      assert(r.status === 'done' || /Unable to find any path/.test(r.reason), JSON.stringify(r));
    } else {
      r = await run('#mine 4 coal_ore');
      assert.equal(r.status, 'done', JSON.stringify(r));
    }
    assert(r.gained['minecraft:coal'] >= 4, JSON.stringify(r));
  });
  await t.step('Baritone digs a tunnel, and fills and clears a selection', async () => {
    const { x, z } = await t.arena(900, 0, { give: ['diamond_pickaxe', 'cobblestone 64'] });
    await t.cmd(`fill ${x - 6} ${y} ${z + 3} ${x + 6} ${y + 3} ${z + 10} stone`);
    await t.call('look_at', { x: x + 0.5, y: y + 1.5, z: z + 10 });
    let r = await run('tunnel 2 1 8');
    assert.equal(r.status, 'done', JSON.stringify(r));
    for (const dz of [3, 6]) assert.equal((await t.call('get_block', { x, y: y + 1, z: z + dz })).block, 'minecraft:air', JSON.stringify(r));
    await t.cmd(`tp @s ${x + 0.5} ${y} ${z + 0.5}`);
    await run(`sel pos1 ${x + 3} ${y} ${z - 3}`);
    await run(`sel pos2 ${x + 4} ${y + 1} ${z - 3}`);
    r = await run('sel fill cobblestone');
    assert.equal(r.status, 'done', JSON.stringify(r));
    for (const [dx, dy] of [[3, 0], [4, 1]]) assert.equal((await t.call('get_block', { x: x + dx, y: y + dy, z: z - 3 })).block, 'minecraft:cobblestone');
    r = await run('sel cleararea');
    assert.equal(r.status, 'done', JSON.stringify(r));
    for (const [dx, dy] of [[3, 0], [3, 1], [4, 0], [4, 1]]) assert.equal((await t.call('get_block', { x: x + dx, y: y + dy, z: z - 3 })).block, 'minecraft:air', JSON.stringify(r));
    await run('sel clear');
  });
  await t.step('Baritone builds a schematic, and says which blocks are missing', async () => {
    const s = hut(), dir = path.join(t.instance.dir, 'schematics');
    await mkdir(dir, { recursive: true });
    await writeFile(path.join(dir, 'hut.schem'), s.nbt);
    const { x, z } = await t.arena(900, 0, { give: ['oak_planks 5'] });
    let r = await run(`build hut.schem ${x + 3} ${y} ${z + 3}`);
    assert.equal(r.status, 'failed', JSON.stringify(r));
    assert.match(r.reason, /cobblestone/, JSON.stringify(r));
    await t.cmd('give @s oak_planks 20', 'give @s cobblestone 20', 'give @s stone_slab 20');
    r = await run(`build hut.schem ${x + 3} ${y} ${z + 3}`);
    assert.equal(r.status, 'done', JSON.stringify(r));
    for (let dy = 0; dy < s.h; dy++) for (let dz = 0; dz < s.l; dz++) for (let dx = 0; dx < s.w; dx++)
      assert.equal((await t.call('get_block', { x: x + 3 + dx, y: y + dy, z: z + 3 + dz })).block, s.palette[s.at(dx, dy, dz)].split('[')[0], `${dx} ${dy} ${dz}`);
    await t.shot('baritone-hut');
  });
  await t.step('Baritone farms, and commands without an end stop after the given time', async () => {
    const { x, z } = await t.arena(900, 0, { give: ['wheat_seeds 10'] });
    await t.cmd(`fill ${x + 2} ${y - 1} ${z + 2} ${x + 4} ${y - 1} ${z + 4} farmland[moisture=7]`, `fill ${x + 2} ${y} ${z + 2} ${x + 4} ${y} ${z + 4} wheat[age=7]`);
    let r = await run('farm 12', { seconds: 30 });
    assert.equal(r.status, 'done', JSON.stringify(r));
    assert(r.gained['minecraft:wheat'] >= 6, JSON.stringify(r));
    r = await run('farm 12');
    assert(r.status === 'failed' && /finds nothing/.test(r.reason), JSON.stringify(r));
    r = await run('explore', { seconds: 4 });
    assert(r.status === 'done' && /as asked/.test(r.reason), JSON.stringify(r));
    assert.notEqual((await t.status()).position.block[0], x);
  });
  await t.step('walking commands leave the world alone, and questions are answered', async () => {
    const { x, z } = await t.arena(900, 0, { give: ['diamond_pickaxe', 'dirt 32'] });
    await t.cmd(`fill ${x - 5} ${y} ${z + 3} ${x + 5} ${y + 3} ${z + 3} dirt`);
    let r = await run(`goto ${x} ${y} ${z + 8}`);
    assert.equal(r.status, 'done', JSON.stringify(r));
    assert.deepEqual((await t.status()).position.block, [x, y, z + 8]);
    assert.equal(await t.count('minecraft:dirt'), 32);
    r = await run('help mine');
    assert(r.status === 'done' && r.baritone_says_untrusted.some(m => /mine/i.test(m)), JSON.stringify(r));
    // Baritone for 1.21.4 and later has lost this setting.
    if (mcAtLeast('1.21.4')) assert.match(await t.fails('baritone_run', { command: 'farm', settings: ['farmWaitForGrowth=true'] }), /has no setting farmWaitForGrowth/);
  });
  await t.step('what Baritone can not do is explained', async () => {
    assert.match(await t.fails('baritone_run', { command: 'set allowBreak true' }), /settings/);
    assert.match(await t.fails('baritone_run', { command: 'gc' }), /not a Baritone command that EnderMCP allows/);
    assert.match(await t.fails('baritone_run', { command: 'build ../x.schem' }), /schematics/);
    assert.match(await t.fails('baritone_run', { command: 'mine dirt', settings: ['chatControl=false'] }), /not a setting/);
    assert.match(await t.fails('baritone_run', { command: 'mine 3 iron_oree' }), /iron_ore/);
    assert.match(await t.fails('baritone_run', { command: 'build missing.schem' }), /hut\.schem/);
  });
  await t.step('a Baritone command stops with cancel_task and the panic key, and waits for screens', async () => {
    const { x, z } = await t.arena(900, 0);
    const still = async () => {
      await sleep(700);
      const a = (await t.status()).position;
      await sleep(700);
      const b = (await t.status()).position;
      assert.deepEqual([b.x, b.z], [a.x, a.z], 'still moving');
    };
    let r = await t.call('baritone_run', { command: `goto ${x + 90} ${z}` });
    assert.equal(r.status, 'running', JSON.stringify(r));
    await t.me.press('t');
    await until(async () => (await t.status()).open_screen === 'minecraft:chat');
    await still();
    await t.me.press('escape');
    const from = (await t.status()).position.x;
    await until(async () => (await t.status()).position.x > from + 3, { what: 'going on after the chat was closed' });
    await t.call('cancel_task');
    await still();
    await t.call('baritone_run', { command: `goto ${x - 90} ${z}` });
    await t.me.press('end');
    await until(async () => (await t.status()).task === undefined);
    await still();
    await t.me.press('home');
    await until(async () => (await t.status()).ai_control === 'on');
  });
  await t.step('Baritone walks around a wall without touching it', async () => {
    const { x, z } = await t.arena(900, 0, { give: ['diamond_pickaxe', 'dirt 32'] });
    await t.cmd(`fill ${x - 5} ${y} ${z + 3} ${x + 5} ${y + 3} ${z + 3} dirt`);
    const r = await t.task('goto', { x, y, z: z + 8, range: 0 });
    assert.deepEqual([r.status, r.reason, r.walked_by], ['done', 'arrived', 'baritone'], JSON.stringify(r));
    assert.deepEqual((await t.status()).position.block, [x, y, z + 8]);
    assert.equal(await t.count('minecraft:dirt'), 32);
    assert.equal((await t.call('get_block', { x, y, z: z + 3 })).block, 'minecraft:dirt');
  });
  await t.step('cancelling and the panic key stop Baritone', async () => {
    const { x, z } = await t.arena(900, 0);
    for (const stop of [() => t.call('cancel_task'), () => t.me.press('end')]) {
      const r = await t.call('goto', { x: x + 90, z }).catch(e => e);
      assert.equal(r.status, 'running', JSON.stringify(r));
      await stop();
      await until(async () => (await t.status()).task === undefined);
      await new Promise(q => setTimeout(q, 700));
      const a = (await t.status()).position;
      await new Promise(q => setTimeout(q, 700));
      const b = (await t.status()).position;
      assert.deepEqual([b.x, b.z], [a.x, a.z], 'still moving');
      await t.me.press('home');
      await until(async () => (await t.status()).ai_control === 'on');
      await t.cmd(`tp @s ${x} ${y} ${z}`);
    }
  });
  await t.step('Baritone waits while a screen is open', async () => {
    const { x, z } = await t.arena(900, 0);
    const pending = t.call('goto', { x: x + 60, z });
    await until(async () => (await t.status()).position.x > x + 3);
    await t.me.press('t');
    await until(async () => (await t.status()).open_screen === 'minecraft:chat');
    await new Promise(q => setTimeout(q, 700));
    const a = (await t.status()).position;
    await new Promise(q => setTimeout(q, 700));
    assert.deepEqual((await t.status()).position.x, a.x, 'still moving');
    await t.me.press('escape');
    await pending;
    const r = await t.call('task_status', { wait_seconds: 40 });
    assert.deepEqual([r.status, r.walked_by], ['done', 'baritone'], JSON.stringify(r));
  });
}
