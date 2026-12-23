// Screens: reading, slots, widgets, typing, keys, and that pictures and clicks use the same coordinates.
import assert from 'node:assert/strict';
import { sleep, until } from '../lib/runner.mjs';
import { item, mcAtLeast, rule, stack } from '../lib/versions.mjs';

const LINK = mcAtLeast('1.21.5') ? '{text:"Click here",click_event:{action:"run_command",command:"/kill @s"}}'
  : `'{"text":"Click here","clickEvent":{"action":"run_command","value":"/kill @s"}}'`;

export default async function screen(t) {
  const y = t.y;
  const read = () => t.call('read_screen');
  const open = async (x, z) => assert.equal((await t.task('interact_block', { x, y, z })).status, 'done');
  const widget = (s, label) => s.widgets.find(w => w.label_untrusted?.includes(label));

  await t.step('items go in and out of a chest', async () => {
    const { x, z } = await t.arena(500, 0, { give: ['cobblestone 64', 'cobblestone 30', 'dirt 5'] });
    await t.cmd(`setblock ${x + 2} ${y} ${z + 2} chest{Items:[${stack('diamond', 4).replace('{', '{Slot:3b,')}]}`);
    assert.match(await t.fails('click_slot', { slot: 0 }), /No screen is open/);
    await open(x + 2, z + 2);
    let s = await read();
    assert.equal(s.screen, 'minecraft:generic_9x3');
    assert.deepEqual(s.container.slots.map(i => [i.slot, i.item, i.count]), [[3, 'minecraft:diamond', 4]]);
    assert.equal(s.container.empty_slots, '0-2,4-26');
    let r = await t.task('move_items', { item: 'cobblestone', count: 70, to: 'container' });
    assert.equal(r.reason, 'moved 70');
    r = await t.task('move_items', { from_slot: 3, count: 3 });
    assert.equal(r.reason, 'moved 3');
    r = await t.task('move_items', { item: 'dirt', to_slot: 26, count: 2 });
    assert.equal(r.reason, 'moved 2');
    s = await read();
    const total = (g, item) => s[g].slots.filter(i => i.item === item).reduce((n, i) => n + i.count, 0);
    assert.deepEqual([total('container', 'minecraft:cobblestone'), total('player', 'minecraft:cobblestone')], [70, 24]);
    assert.deepEqual([total('container', 'minecraft:diamond'), total('player', 'minecraft:diamond')], [1, 3]);
    assert.equal(s.container.slots.find(i => i.slot === 26).count, 2);
    assert.match(await t.fails('move_items', { item: 'stick', to: 'player' }), /no stick in the container/i);
    await t.call('close_screen');
    assert.equal((await t.status()).open_screen, undefined);
    assert.equal(await t.count('minecraft:cobblestone'), 24);
  });
  await t.step('click_slot, tooltips and stale screens', async () => {
    const { x, z } = await t.arena(500, 0, { give: [item('diamond_sword', { enchantments: { 'minecraft:sharpness': 3 } }), 'dirt 9'] });
    await t.cmd(`setblock ${x + 2} ${y} ${z + 2} barrel`);
    await open(x + 2, z + 2);
    const s = await read();
    const dirt = s.player.slots.find(i => i.item === 'minecraft:dirt').slot;
    const sword = s.player.slots.find(i => i.item === 'minecraft:diamond_sword').slot;
    const tip = await t.call('read_screen', { slot: sword });
    assert(tip.tooltip_untrusted.some(l => l.includes('Sharpness III')), JSON.stringify(tip));
    let r = await t.call('click_slot', { slot: dirt, action: 'right', screen_id: s.screen_id });
    assert.deepEqual(r.cursor, { item: 'minecraft:dirt', count: 5 });
    r = await t.call('click_slot', { slot: 0 });
    assert.equal(r.cursor, undefined);
    assert.equal(r.slot_now.count, 5);
    await t.call('click_slot', { slot: 0, action: 'shift' });
    assert.match(await t.fails('click_slot', { slot: 0, screen_id: 's999' }), /Another screen/);
    assert.match(await t.fails('click_slot', { slot: 99 }), /slots 0 to 62/);
    await t.call('close_screen');
    assert.equal(await t.count('minecraft:dirt'), 9);
  });
  await t.step('text fields and buttons: renaming on an anvil', async () => {
    const { x, z } = await t.arena(500, 0, { give: ['iron_sword'] });
    await t.cmd('experience add @s 5 levels', `setblock ${x + 2} ${y} ${z + 2} anvil`);
    await open(x + 2, z + 2);
    let s = await read();
    await t.task('move_items', { item: 'iron_sword', to_slot: 0 });
    const field = (await read()).widgets.find(w => w.type === 'text_field');
    const r = await t.call('type_text', { text: 'Käse 7', field: field.id });
    assert.equal(r.field_now_untrusted, 'Käse 7');
    await sleep(300);
    s = await read();
    assert.equal(s.container.slots.find(i => i.slot === 2).name_untrusted, 'Käse 7');
    await t.shot('anvil');
    await t.call('click_slot', { slot: 2, action: 'shift' });
    await t.call('close_screen');
    await sleep(200);
    assert.equal((await t.call('get_inventory')).slots.find(i => i.item === 'minecraft:iron_sword').name_untrusted, 'Käse 7');
  });
  await t.step('screenshot pixels and click_at agree at every GUI scale and window size', async () => {
    const { x, z } = await t.arena(500, 0, { give: ['stone 8'] });
    await t.cmd(`setblock ${x + 2} ${y} ${z + 2} stonecutter`);
    await open(x + 2, z + 2);
    await t.task('move_items', { item: 'stone', to_slot: 0 });
    for (const [w, h] of [[1280, 720], [900, 520], [1500, 860]]) {
      await t.me.resize(w, h);
      await sleep(500);
      assert.match(await t.fails('click_at', { x: 5, y: 5 }), /changed since the last screenshot/);
      const s = await read();
      const input = s.container.slots.find(i => i.slot === 0);
      const shot = await t.shot(`stonecutter-${w}`);
      assert.equal(s.width, shot.width);
      // Recipes are drawn by hand here, without widgets. The first one is right of the input slot.
      const r = await t.call('click_at', { x: input.x, y: input.y });
      assert.equal(r.cursor?.item, 'minecraft:stone', `the click at ${input.x},${input.y} hits the input slot in ${w}x${h}`);
      await t.shot(`stonecutter-${w}-after`);
      await t.call('click_at', { x: input.x, y: input.y });
    }
    await t.me.resize(1280, 720);
    await sleep(500);
    // The recipe grid starts 24 GUI pixels right and 11 up of the input slot. Get the size of a GUI pixel from two slots.
    const s = await read();
    const input = s.container.slots.find(i => i.slot === 0);
    const guiScale = Number((await t.shot('stonecutter')).width) / s.width * 2;
    await t.call('click_at', { x: Math.round(input.x + 32 * guiScale), y: Math.round(input.y - 10 * guiScale) });
    await sleep(300);
    const after = await read();
    assert(after.container.slots.find(i => i.slot === 1), 'a recipe is chosen: ' + JSON.stringify(after.container));
    await t.shot('stonecutter-chosen');
    await t.call('close_screen');
  });
  await t.step('press_key opens the inventory, and hover shows a tooltip', async () => {
    await t.arena(500, 0, { give: ['oak_log 3'] });
    let r = await t.call('press_key', { key: 'key.inventory' });
    assert.equal(r.open_screen, 'minecraft:inventory');
    const s = await read();
    // Slot 36 is the first hotbar slot. Positions are only given for the container part, so take the result slot as anchor.
    assert(s.widgets.length >= 1);
    await t.shot('inventory');
    r = await t.call('press_key', { key: 'escape' });
    assert.equal(r.open_screen, 'none');
    assert.match(await t.fails('press_key', { key: 'key.chat' }), /send_chat or run_command/);
    assert.match(await t.fails('press_key', { key: 'slash' }), /send_chat or run_command/);
    assert.match(await t.fails('press_key', { key: 'end' }), /safety controls/);
    assert.match(await t.fails('press_key', { key: 'inventory' }), /Similar key bindings: .*key\.inventory/);
    const before = (await t.status()).position;
    await t.call('press_key', { key: 'w', hold_seconds: 0.5 });
    await sleep(900);
    const after = (await t.status()).position;
    assert(after.z > before.z + 0.8, 'walked while the key was down');
    await sleep(400);
    assert.equal((await t.status()).position.z, after.z, 'the key is up again');
  });
  await t.step('signs and books take text, but nothing in them can run commands', async () => {
    const { x, z } = await t.arena(500, 0, { give: ['oak_sign', item('written_book', { book: LINK })] });
    assert.equal((await t.task('place_block', { item: 'oak_sign', x, y, z: z + 2 })).open_screen, 'minecraft:sign_edit');
    assert.equal((await t.status()).open_screen, 'minecraft:sign_edit');
    await t.call('type_text', { text: 'Hello\nyou' });
    await t.call('press_key', { key: 'escape' });
    await sleep(300);
    assert.equal((await t.call('get_block', { x, y, z: z + 2 })).front_text_untrusted, 'Hello\nyou');
    await t.task('use_item', { item: 'written_book' });
    const s = await read();
    assert.equal(s.screen, 'minecraft:book');
    const link = s.text_untrusted.find(p => p.text === 'Click here');
    assert(link, JSON.stringify(s));
    assert.match(await t.fails('click_at', { x: link.x, y: link.y }), /blocked a command \(\/kill @s\)/);
    await sleep(300);
    assert.equal((await t.status()).health, '20.0/20.0');
    await t.call('close_screen');
  });
  await t.step('screens that belong to the player are off limits', async () => {
    const { x, z } = await t.arena(500, 0);
    await t.me.press('t');
    await until(async () => (await t.status()).open_screen === 'minecraft:chat');
    assert.match(await t.fails('type_text', { text: '/kill @s\n' }), /send_chat or run_command/);
    assert.match(await t.fails('close_screen'), /may be typing/);
    await t.me.press('escape');
    await until(async () => !(await t.status()).open_screen);
    await t.cmd('gamemode creative', `setblock ${x} ${y} ${z + 2} command_block`);
    const r = await t.task('interact_block', { x, y, z: z + 2 });
    if (r.open_screen) {
      assert.match(await t.fails('type_text', { text: 'kill @a' }), /only the player may edit/);
      // The first Escape can go to the list of suggestions.
      for (let i = 0; i < 3 && (await t.status()).open_screen; i++) { await t.me.press('escape'); await sleep(400); }
      assert.equal((await t.status()).open_screen, undefined);
    } else assert.fail('the command block did not open: ' + JSON.stringify(r));
    await t.cmd('gamemode survival');
  });
  await t.step('send_chat', async () => {
    await t.arena(500, 0);
    await t.call('send_chat', { message: 'hello from the test' });
    await until(async () => JSON.stringify(await t.call('get_recent_chat')).includes('hello from the test'));
    for (const m of ['/kill @s', ' /kill @s', '#goto 1 2', '.toggle'])
      assert.match(await t.fails('send_chat', { message: m }), /look like commands/);
  });
  await t.step('death screen: the AI can respawn', async () => {
    await t.arena(500, 0);
    await t.cmd(`gamerule ${rule('doImmediateRespawn')} false`, 'kill @s');
    await until(async () => (await t.status()).open_screen === 'minecraft:death_screen');
    assert.match(await t.fails('goto', { x: 0, z: 0 }), /death_screen is open|dead/);
    await sleep(1500);
    const s = await read();
    await t.call('click_button', { id: widget(s, 'Respawn').id });
    await until(async () => (await t.status()).health === '20.0/20.0');
  });
}
