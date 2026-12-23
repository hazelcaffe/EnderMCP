// The adapter API: the example from docs/ADAPTERS.md works, and adapters that fail do no harm. Fabric only, like the example.
import assert from 'node:assert/strict';
import path from 'node:path';
import { ROOT } from '../lib/versions.mjs';
import { until } from '../lib/runner.mjs';

adapters.loaders = ['fabric', 'quilt'];
adapters.mods = () => [{ path: path.join(ROOT, 'build', 'test-mods', 'waypoints-example-1.0.0.jar') }];

export default async function adapters(t) {
  await t.step('tools of other mods are listed with their mod ID', async () => {
    const tools = (await t.mcp.client.listTools()).tools;
    const names = tools.map(x => x.name);
    for (const n of ['waypoints_list', 'waypoints_save', 'waypoints_open', 'broken_throws']) assert(names.includes(n), n);
    for (const n of ['never_there', 'broken_register_never_there', 'waypoints_fake']) assert(!names.includes(n), n);
    assert.equal(tools.find(x => x.name === 'waypoints_list').annotations?.readOnlyHint, true);
    assert.deepEqual(tools.find(x => x.name === 'waypoints_save').inputSchema.required, ['name']);
  });
  await t.step('the example adapter works, including its hand-drawn screen', async () => {
    await t.arena(700, 0);
    await t.call('waypoints_save', { name: 'home' });
    const r = await t.call('waypoints_save', { name: 'mine', x: 5, y: -60, z: 9 });
    assert.deepEqual(r.waypoints, [{ name: 'home', x: 700, y: -60, z: 0 }, { name: 'mine', x: 5, y: -60, z: 9 }]);
    assert.match(await t.fails('waypoints_save', { name: ' ' }), /1 to 30 characters/);
    assert.match(await t.fails('waypoints_save', { name: 'x', y: 9999 }), /Invalid arguments.*y/);
    await t.call('waypoints_open');
    let s = await t.call('read_screen');
    assert.deepEqual(s.waypoints.rows.map(x => [x.name, x.selected]), [['home', false], ['mine', false]]);
    assert(s.text_untrusted.some(p => p.text === 'mine'), JSON.stringify(s.text_untrusted));
    await t.shot('waypoints-before');
    await t.call('click_at', { x: s.waypoints.rows[1].x, y: s.waypoints.rows[1].y });
    s = await t.call('read_screen');
    assert.deepEqual(s.waypoints.rows.map(x => x.selected), [false, true]);
    await t.shot('waypoints-after');
    await t.call('close_screen');
  });
  await t.step('an adapter that fails breaks nothing else', async () => {
    let e = await t.fails('broken_throws');
    assert.match(e, /mod behind broken_throws failed \(IllegalStateException\)/);
    assert(!e.includes('secret'), e);
    assert.match(await t.fails('broken_overflows'), /StackOverflowError/);
    assert.match(await t.fails('broken_null'), /returned nothing/);
    assert.match(await t.fails('broken_kill'), /blocked a command/);
    // The same through a key of that mod, which it handles one tick later.
    assert.match(await t.fails('press_key', { key: 'key.broken.kill' }), /blocked a command/);
    await t.call('press_key', { key: 'key.inventory' });
    const s = await t.call('read_screen');
    assert.equal(s.screen, 'minecraft:inventory');
    assert.match(s.broken, /screen reader of this mod failed/);
    assert(s.container.empty_slots, JSON.stringify(s).slice(0, 500));
    await t.call('close_screen');
    assert.equal((await t.status()).health, '20.0/20.0');
    await until(async () => (await t.call('waypoints_list')).waypoints.length === 2);
  });
  await t.step('adapter tools obey the panic key', async () => {
    await t.me.press('end');
    await until(async () => (await t.status()).ai_control === 'off');
    assert.match(await t.fails('waypoints_save', { name: 'paused' }), /paused/i);
    await t.me.press('home');
    await until(async () => (await t.status()).ai_control === 'on');
  });
}
