import assert from 'node:assert/strict';
import { readdir, readFile } from 'node:fs/promises';
import path from 'node:path';
import { locked } from '../lib/mods.mjs';
import { sleep, until } from '../lib/runner.mjs';
import { mcAtLeast } from '../lib/versions.mjs';

// Xaero's Minimap and World Map: "mark this place on my map", "go to my waypoint Home", and the map screen.

xaero.mods = loader => locked(loader, 'xaeros-minimap', 'xaeros-world-map');
xaero.loaders = mcAtLeast('1.21.2') ? ['fabric', 'neoforge', 'forge'] : ['fabric', mcAtLeast('1.21') ? 'neoforge' : 'forge'];
// Its own key for the map is M, which Litematica uses too when both are in one game.
xaero.options = () => ({ 'key_gui.xaero_open_map': 'key.keyboard.j' });
xaero.minutes = 6;

export default async function xaero(t) {
  const y = t.y;
  const all = async (args = {}) => (await t.call('xaerominimap_waypoints', args)).waypoints;
  /** The map changes a moment after the player, and its tools say so until then. */
  const back = () => until(async () => (await t.fails2('xaerominimap_waypoints')) === null && (await t.call('xaerominimap_waypoints')).current_dimension === 'minecraft:overworld', { what: 'the overworld again' });
  /** What the mod has written to its folder. */
  const saved = async () => {
    const dir = path.join(t.instance.dir, 'xaero', 'minimap');
    const files = (await readdir(dir, { recursive: true, withFileTypes: true })).filter(f => f.isFile() && f.name.endsWith('.txt'));
    return (await Promise.all(files.map(f => readFile(path.join(f.parentPath, f.name), 'utf8')))).join('\n').split('\n').filter(l => l.startsWith('waypoint:'));
  };

  await t.step('xaero: the AI is told about the map and marks where the player stands', async () => {
    assert.match(t.mcp.client.getInstructions(), /- xaerominimap: .*xaerominimap_add_waypoint/);
    const { x, z } = await t.arena(1600, 0);
    assert.deepEqual(await all(), []);
    const { added } = await t.call('xaerominimap_add_waypoint', { name: 'Home' });
    assert.deepEqual([added.name_untrusted, added.x, added.y, added.z, added.dimension], ['Home', x, y, z, 'minecraft:overworld'], JSON.stringify(added));
    assert.match(await t.fails('xaerominimap_add_waypoint', { name: 'home' }), /already a waypoint/);
    assert.match(await t.fails('xaerominimap_add_waypoint', { name: 'Half', x: 5 }), /x and z/);
    assert.match(await t.fails('xaerominimap_add_waypoint', { name: ' ' }), /1 to 50/);
  });
  await t.step('xaero: marks a place by its coordinates, also without a height, and saves it', async () => {
    const name = 'Village: big\none';
    const { added } = await t.call('xaerominimap_add_waypoint', { name, x: 1640, z: 30, color: 'red', symbol: 'Vi' });
    assert.equal(added.name_untrusted, 'Village: big one');
    assert(!('y' in added) && added.distance === 50, JSON.stringify(added));
    await t.call('xaerominimap_add_waypoint', { name: 'Tower', x: 1590, y: y + 20, z: -200 });
    assert.deepEqual((await all()).map(w => w.name_untrusted), ['Home', 'Village: big one', 'Tower']);
    assert.deepEqual((await all({ search: 'vill' })).map(w => w.x), [1640]);
    await until(async () => (await saved()).length === 3, { what: 'the waypoints are on disk' });
    assert((await saved()).some(l => l.includes(':1640:~:30:')), (await saved()).join('\n'));
    await t.shot('xaero-minimap');
  });
  await t.step('xaero: walks to a waypoint with goto', async () => {
    const [home] = await all({ search: 'village' });
    const r = await t.task('goto', { x: home.x, z: home.z }, 60000);
    assert.equal(r.status, 'done', JSON.stringify(r));
    assert((await all({ search: 'village' }))[0].distance <= 2);
  });
  await t.step('xaero: tells dimensions apart', async () => {
    await t.cmd('execute in minecraft:the_nether run tp @s 200 128 5');
    await until(async () => (await t.status()).dimension === 'minecraft:the_nether', { what: 'the nether' });
    await until(async () => (await t.fails2('xaerominimap_add_waypoint', { name: 'Fortress' })) === null, { what: 'the map of the nether' });
    const [fortress, ...others] = await all();
    assert(fortress.dimension === 'minecraft:the_nether' && fortress.distance < 5, JSON.stringify(fortress));
    const home = others.find(w => w.name_untrusted === 'Home');
    assert(home.x === 1600 && home.dimension === 'minecraft:overworld' && home.distance === undefined && home.same_spot_in_this_dimension.x === 200, JSON.stringify(home));
    assert.equal((await all({ all_dimensions: false })).length, 1);
    await t.cmd('execute in minecraft:overworld run tp @s 1600 -60 0');
    await back();
    assert.equal((await all())[0].name_untrusted, 'Home');
    assert.deepEqual((await all({ search: 'fortress' })).map(w => [w.dimension, w.same_spot_in_this_dimension.x]), [['minecraft:the_nether', 8 * fortress.x]]);
  });
  await t.step('xaero: removes a waypoint, and asks which one if several have the name', async () => {
    assert.match(await t.fails('xaerominimap_remove_waypoint', { name: 'Tow' }), /no waypoint of exactly/);
    assert.equal((await t.call('xaerominimap_remove_waypoint', { name: 'tower' })).removed.x, 1590);
    await t.cmd('execute in minecraft:the_nether run tp @s 200 128 5');
    await until(async () => (await t.fails2('xaerominimap_add_waypoint', { name: 'Home' })) === null, { what: 'the map of the nether' });
    assert.match(await t.fails('xaerominimap_remove_waypoint', { name: 'Home' }), /Several.*1600, -60, 0 in minecraft:overworld/);
    assert.equal((await t.call('xaerominimap_remove_waypoint', { name: 'Home', x: 1600, z: 0 })).removed.dimension, 'minecraft:overworld');
    await t.cmd('execute in minecraft:overworld run tp @s 1600 -60 0');
    await back();
    assert.deepEqual((await all({ all_dimensions: false })).map(w => w.name_untrusted), ['Village: big one']);
    await until(async () => (await saved()).length === 3, { what: 'the changes are on disk' });
  });
  await t.step('xaero: the world map opens with its key and can be read, clicked and closed', async () => {
    await sleep(1000);
    const map = await t.call('press_key', { key: 'j' });
    assert.match(map.open_screen, /GuiMap/);
    const screen = await t.call('read_screen');
    const button = screen.widgets.find(w => /waypoint mini-menu/.test(w.label_untrusted));
    assert(button, JSON.stringify(screen).slice(0, 1500));
    await t.shot('xaero-map');
    assert.match((await t.status()).game_paused, /close_screen/);
    await t.call('click_button', { id: button.id });
    await sleep(500);
    assert.match(JSON.stringify(await t.call('read_screen')), /Village/);
    await t.shot('xaero-map-menu');
    await t.call('close_screen');
    await until(async () => !(await t.status()).open_screen, { what: 'no screen' });
    const r = await t.task('goto', { x: 1605, y, z: 5 }, 30000);
    assert.equal(r.status, 'done', JSON.stringify(r));
  });
}
