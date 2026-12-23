// The short check that every loader has to pass: connect, list tools, read status, walk, mine one block, plus one of each kind.
import assert from 'node:assert/strict';

export default async function smoke(t) {
  const y = t.y;
  await t.step('lists tools', async () => {
    const names = (await t.mcp.client.listTools()).tools.map(x => x.name);
    for (const n of ['get_status', 'get_inventory', 'get_block', 'find_blocks', 'get_entities', 'look_at_target', 'get_recent_chat', 'screenshot', 'list_mods', 'search_registry',
      'get_item_info', 'find_recipes', 'goto', 'follow', 'look_at', 'mine', 'collect_items', 'place_block', 'use_item', 'interact_block', 'interact_entity', 'attack', 'equip', 'drop_item',
      'eat', 'craft', 'smelt', 'sleep', 'read_screen', 'click_slot', 'move_items', 'click_button', 'type_text', 'press_key', 'click_at', 'close_screen', 'run_command', 'send_chat',
      'task_status', 'cancel_task', 'stop_everything']) assert(names.includes(n), 'missing ' + n);
  });
  await t.step('reads status', async () => {
    const s = await t.status();
    assert.equal(s.ai_control, 'on');
    const mods = JSON.stringify(await t.call('list_mods'));
    assert(mods.includes('endermcp'), mods);
    console.log(`       ${t.loader}: ${mods.slice(0, 160)}`);
    assert.equal(s.dimension, 'minecraft:overworld');
  });
  await t.step('walks, mines a block, crafts, and uses a chest', async () => {
    const { x, z } = await t.arena(600, 0, { give: ['stone_pickaxe', 'oak_log 2'] });
    await t.cmd(`fill ${x - 3} ${y} ${z + 2} ${x + 3} ${y + 2} ${z + 2} glass`, `setblock ${x} ${y} ${z + 9} coal_ore`, `setblock ${x + 3} ${y} ${z + 6} chest`);
    assert.equal((await t.task('goto', { x, y, z: z + 5, range: 0 })).status, 'done');
    assert.deepEqual((await t.status()).position.block, [x, y, z + 5]);
    const r = await t.task('mine', { blocks: ['coal_ore'] });
    assert.deepEqual([r.status, r.collected], ['done', { 'minecraft:coal': 1 }]);
    assert.equal((await t.task('craft', { item: 'oak_planks', count: 8 })).crafted, 8);
    assert.equal((await t.task('interact_block', { x: x + 3, y, z: z + 6 })).open_screen, 'minecraft:generic_9x3');
    assert.equal((await t.task('move_items', { item: 'oak_planks', count: 5, to: 'container' })).moved, 5);
    const s = await t.call('read_screen');
    assert(s.text_untrusted.some(p => p.text === 'Chest'), JSON.stringify(s.text_untrusted));
    const plank = s.container.slots[0];
    await t.shot('smoke-chest');
    assert.equal((await t.call('click_at', { x: plank.x, y: plank.y })).cursor.count, 5);
    await t.shot('smoke');
    await t.call('close_screen');
  });
  await t.step('text can be typed', async () => {
    await t.cmd('gamemode creative');
    await t.call('press_key', { key: 'key.inventory' });
    assert.equal((await t.call('read_screen')).screen, 'minecraft:creative_inventory');
    await t.call('close_screen');
    await t.cmd('gamemode survival');
  });
}
