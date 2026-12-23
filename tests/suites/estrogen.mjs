import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { sleep, until } from '../lib/runner.mjs';

// Estrogen, and on NeoForge its Create module with the centrifuge: recipes with fluids, a machine of an add-on that Create's
// own texts don't cover, pills, worn items and the dash. There is no Create for Fabric 1.21.1 that the module works with.

const withCreate = loader => loader === 'neoforge';
estrogen.mods = loader => locked(loader, withCreate(loader) ? 'create-estrogen' : 'estrogen', 'jei');
estrogen.loaders = ['fabric', 'neoforge'];
estrogen.minutes = 8;
// The dash is on X, like one of Minecraft's own keys. NeoForge then works for both, but on Fabric only one of them gets it.
// So a player there has to move one. The other two are for testing that the AI is told about this.
estrogen.options = loader => withCreate(loader) ? {} : { 'key_key.loadToolbarActivator': 'key.keyboard.unknown', 'key_key.smoothCamera': 'key.keyboard.f9', 'key_key.spectatorOutlines': 'key.keyboard.f9' };

export default async function estrogen(t) {
  const y = t.y, X = 1800;
  const done = async (tool, args, ms = 90000) => {
    const r = await t.task(tool, args, ms);
    assert.equal(r.status, 'done', `${tool} ${JSON.stringify(args)}: ${JSON.stringify(r)}`);
    return r;
  };
  const effects = async () => (await t.status()).effects ?? [];
  const calm = async () => { await t.cmd('effect clear @s'); await until(async () => (await effects()).length === 0, { what: 'no effects' }); };

  await t.step('estrogen: finds recipes that make and use fluids', async () => {
    assert.match(JSON.stringify((await t.call('list_mods')).own_tools), /key\.estrogen\.dash/);
    const made = (await t.call('find_recipes', { output: 'estrogen:liquid_estrogen' })).recipes;
    assert(made.length > 0 && made.every(r => r.station !== 'minecraft:crafting_table'), JSON.stringify(made));
    assert.deepEqual((await t.call('find_recipes', { output: 'estrogen:liquid_estrogen_bucket' })).recipes.map(r => r.recipe_id), made.map(r => r.recipe_id));
    const used = (await t.call('find_recipes', { input: 'estrogen:filtrated_horse_urine', limit: 50 })).recipes.map(r => r.recipe_id);
    if (!withCreate(t.loader)) return;
    assert(made.some(r => r.type === 'createestrogen:centrifuging'), JSON.stringify(made));
    assert(used.includes('createestrogen:liquid_estrogen') && !used.includes('createestrogen:mixing/filtrated_horse_urine'), JSON.stringify(used));
    assert((await t.call('find_recipes', { output: 'estrogen:filtrated_horse_urine' })).recipes.some(r => r.type === 'create:mixing'));
    assert((await t.call('find_recipes', { input: 'estrogen:molten_amethyst' })).recipes.some(r => r.type === 'create:filling'));
    const guide = (await t.call('create_guide', { search: 'centrifuge', limit: 30 })).pages;
    assert(guide.some(p => /256 RPM/.test(p.text.join(' '))) && new Set(guide.map(p => p.title + p.text)).size === guide.length, JSON.stringify(guide));
  });

  if (withCreate(t.loader)) await t.step('estrogen: builds a centrifuge, finds out why it stands still and gets it to work', async () => {
    const { x, z } = await t.arena(X, 0, { give: ['create:fluid_tank 2', 'createestrogen:centrifuge', 'create:cogwheel', 'create:creative_motor', 'dirt 6', 'create:goggles', 'estrogen:filtrated_horse_urine_bucket'] });
    const [cx, cz] = [x, z + 4], at = { x: cx, y: y + 1, z: cz };
    await done('build', { allow_pillar: true, parts: [
      { block: 'create:fluid_tank', from: [cx, y, cz] }, { block: 'createestrogen:centrifuge', from: [cx, y + 1, cz] }, { block: 'create:fluid_tank', from: [cx, y + 2, cz] },
      { block: 'create:creative_motor[facing=up]', from: [cx + 1, y, cz] }, { block: 'create:cogwheel[axis=y]', from: [cx + 1, y + 1, cz] }] });
    const machine = await t.call('create_inspect', at);
    if (t.verbose) console.log('       ' + JSON.stringify(machine));
    assert.equal(machine.needs_rpm, 256, JSON.stringify(machine));
    assert.match(machine.takes_rotation.cogwheel, /^small, around the y axis/);
    await t.call('equip', { item: 'create:goggles' });
    const tank = async dy => t.call('create_inspect', { x: cx, y: y + dy, z: cz });
    assert.match((await tank(0)).by_hand, /item drain/);
    // Only players in creative mode can fill a tank with a bucket.
    await t.cmd('gamemode creative');
    await done('interact_block', { x: cx, y, z: cz, item: 'estrogen:filtrated_horse_urine_bucket' });
    await t.cmd('gamemode survival');
    await until(async () => /Filtrated Horse Urine/.test((await tank(0)).goggles_show.join()), { what: 'the tank is filled' });
    await done('create_set_value', { x: cx + 1, y, z: cz, value: '128' });
    await until(async () => /too slowly/.test((await t.call('create_inspect', at)).problem), { what: 'it turns too slowly' });
    const slow = (await done('create_kinetics', {})).too_slow_to_work;
    assert.deepEqual([slow.length, slow[0].id, slow[0].needs_rpm, slow[0].rpm], [1, 'createestrogen:centrifuge', 256, 128], JSON.stringify(slow));
    await done('create_set_value', { x: cx + 1, y, z: cz, value: '256' });
    await until(async () => /Liquid Estrogen/.test((await tank(2)).goggles_show.join()), { timeoutMs: 20000, what: 'Liquid Estrogen in the upper tank' });
    const works = await t.call('create_inspect', at);
    assert(!works.problem && Math.abs(works.rpm) === 256, JSON.stringify(works));
    assert.equal((await done('create_kinetics', {})).too_slow_to_work, undefined);
    await t.shot('estrogen-centrifuge');
  });
  else await t.step('estrogen: makes Liquid Estrogen in a cauldron that a piston moves', async () => {
    const { x, z } = await t.arena(X, 0, { give: ['cauldron', 'sticky_piston', 'lever', 'estrogen:filtrated_horse_urine_bucket', 'stone'] });
    await done('place_block', { item: 'sticky_piston', x, y, z: z + 4, properties: 'facing=west' });
    await done('place_block', { item: 'cauldron', x: x - 1, y, z: z + 4 });
    await done('interact_block', { x: x - 1, y, z: z + 4, item: 'estrogen:filtrated_horse_urine_bucket' });
    await done('place_block', { item: 'lever', x: x + 1, y, z: z + 4, against: 'down' });
    let found;
    for (let i = 0; i < 80 && !found; i++) {
      await done('interact_block', { x: x + 1, y, z: z + 4 });
      await sleep(250);
      found = (await t.call('find_blocks', { blocks: ['estrogen:liquid_estrogen_cauldron'], radius: 10 })).found[0];
    }
    assert(found, 'no Liquid Estrogen after 80 moves');
  });

  await t.step('estrogen: turns a cookie into a pill, eats it and dashes', async () => {
    const { x, z } = await t.arena(X, 0, { give: ['cookie', 'cauldron', 'estrogen:liquid_estrogen_bucket'] });
    await calm();
    await done('place_block', { item: 'cauldron', x, y, z: z + 3 });
    await done('interact_block', { x, y, z: z + 3, item: 'estrogen:liquid_estrogen_bucket' });
    assert.equal((await t.call('get_block', { x, y, z: z + 3 })).block, 'estrogen:liquid_estrogen_cauldron');
    await done('interact_block', { x, y, z: z + 3, item: 'cookie' });
    assert.equal(await t.count('estrogen:estrogen_pill'), 1);
    await done('eat', { item: 'estrogen:estrogen_pill' });
    assert.match((await effects()).join(), /estrogen:estrogen/);
    await done('goto', { x: x - 6, y, z: z - 8 });
    await done('look_at', { x: x - 5.5, y: y + 1.6, z: z + 20 });
    const before = (await t.status()).position.z;
    await t.call('press_key', { key: 'key.estrogen.dash' });
    await until(async () => (await t.status()).position.z > before + 3, { what: 'the dash' });
    if (withCreate(t.loader)) return;
    assert.match((await t.call('press_key', { key: 'key.spectatorOutlines' })).note, /also uses this key for key\.smoothCamera/);
    await t.call('press_key', { key: 'key.smoothCamera' });
  });
  await t.step('estrogen: fills a patch and wears it', async () => {
    const { x, z } = await t.arena(X, 0, { give: ['estrogen:estrogen_patch', 'cauldron', 'estrogen:liquid_estrogen_bucket'] });
    await calm();
    await done('place_block', { item: 'cauldron', x, y, z: z + 3 });
    await done('interact_block', { x, y, z: z + 3, item: 'estrogen:liquid_estrogen_bucket' });
    await done('interact_block', { x, y, z: z + 3, item: 'estrogen:estrogen_patch' });
    const carried = (await t.call('get_inventory')).slots.find(i => i.item === 'estrogen:estrogen_patch').slot;
    await until(async () => /Liquid Estrogen: 1,?000/.test(JSON.stringify(await t.call('get_item_info', { slot: carried }))), { what: 'the patch is full' });
    await t.call('press_key', { key: 'key.inventory' });
    let screen = await t.call('read_screen');
    if (withCreate(t.loader)) {
      const button = screen.widgets.find(w => /Curios/.test(w.made_by));
      assert(button, JSON.stringify(screen.widgets));
      await t.call('click_button', { id: button.id });
      await until(async () => /curios/.test((await t.status()).open_screen), { what: 'the Curios screen' });
      screen = await t.call('read_screen');
    }
    const slot = [...screen.player.slots, ...(screen.container?.slots ?? [])].find(s => s.item === 'estrogen:estrogen_patch').slot;
    await t.call('click_slot', { slot, action: 'shift' });
    await t.shot('estrogen-patch');
    await t.call('close_screen');
    await until(async () => /estrogen:estrogen/.test((await effects()).join()), { what: 'the effect of the patch' });
    assert.equal(await t.count('estrogen:estrogen_patch'), 0);
  });
}
