// A content mod per loader, together with JEI: find, mine, place, open and read modded things with the generic tools.
import assert from 'node:assert/strict';
import { MODS } from '../lib/mods.mjs';
import { sleep, until } from '../lib/runner.mjs';

const STORAGE_DRAWERS = {
  id: 'storagedrawers', ore: 'storagedrawers:oak_full_drawers_1', drop: 'storagedrawers:oak_full_drawers_1', tool: 'iron_axe',
  machine: 'storagedrawers:oak_full_drawers_2', title: 'Oak Drawers 1x2', recipeFor: 'storagedrawers:oak_full_drawers_1', sneakOpen: true,
};
const SETS = {
  fabric: {
    jars: ['techreborn-fabric', 'reborncore-fabric', 'jei-fabric', 'config-fabric'], id: 'techreborn', ore: 'techreborn:tin_ore', drop: 'techreborn:raw_tin', tool: 'iron_pickaxe',
    machine: 'techreborn:iron_alloy_furnace', title: 'Iron Alloy Furnace', recipeFor: 'techreborn:tin_ingot', inside: 'techreborn:raw_tin',
  },
  // Tech Reborn doesn't allow Quilt.
  quilt: { jars: ['storagedrawers-fabric', 'jei-fabric', 'config-fabric'], ...STORAGE_DRAWERS },
  neoforge: {
    jars: ['mekanism-neoforge', 'jei-neoforge', 'config-neoforge'], id: 'mekanism', ore: 'mekanism:tin_ore', drop: 'mekanism:raw_tin', tool: 'iron_pickaxe',
    machine: 'mekanism:enrichment_chamber', title: 'Enrichment Chamber', recipeFor: 'mekanism:ingot_tin', inside: 'mekanism:raw_tin', jei: ['mekanism:enriched_redstone', 'mekanism:enriching'],
  },
  forge: { jars: ['storagedrawers-forge', 'jei-forge', 'config-forge'], ...STORAGE_DRAWERS },
};

content.mods = loader => SETS[loader].jars.map(j => MODS[j]);

export default async function content(t) {
  const set = SETS[t.loader], y = t.y;
  await t.step(`${set.id}: its content can be looked up`, async () => {
    assert(JSON.stringify(await t.call('list_mods')).includes(`"${set.id}"`));
    const found = await t.call('search_registry', { query: set.ore.split(':')[1], registry: 'block' });
    assert(JSON.stringify(found).includes(set.ore), JSON.stringify(found));
    const info = await t.call('get_item_info', { item: set.ore });
    assert(JSON.stringify(info).includes(set.ore), JSON.stringify(info));
    const recipes = await t.call('find_recipes', { output: set.recipeFor });
    assert(recipes.recipes.length > 0, JSON.stringify(recipes));
    if (t.verbose) console.log('       ' + JSON.stringify(recipes.recipes[0]));
  });
  let spot;
  await t.step(`${set.id}: a modded block is found and mined`, async () => {
    spot = await t.arena(800, 0, { give: [set.tool, set.machine] });
    await t.cmd(`setblock ${spot.x + 4} ${y} ${spot.z + 6} ${set.ore}`, `setblock ${spot.x + 5} ${y} ${spot.z + 6} ${set.ore}`);
    const f = await t.call('find_blocks', { blocks: [set.ore] });
    assert(JSON.stringify(f).includes(set.ore), JSON.stringify(f));
    const r = await t.task('mine', { blocks: [set.ore], count: 2 });
    assert.equal(r.status, 'done', JSON.stringify(r));
    assert.equal(await t.count(set.drop), 2, JSON.stringify(await t.call('get_inventory')));
  });
  await t.step(`${set.id}: a modded machine is placed and its screen read`, async () => {
    const { x, z } = spot;
    const placed = await t.task('place_block', { item: set.machine, x: x - 3, y, z: z + 3 });
    assert.equal(placed.status, 'done', JSON.stringify(placed));
    assert.equal((await t.call('get_block', { x: x - 3, y, z: z + 3 })).block, set.machine);
    const r = await t.task('interact_block', { x: x - 3, y, z: z + 3, ...(set.sneakOpen ? { sneak: true } : {}) });
    assert(r.open_screen, JSON.stringify(r));
    await sleep(300);
    const s = await t.call('read_screen');
    assert(s.container?.slots, JSON.stringify(s).slice(0, 800));
    assert(s.text_untrusted?.some(p => p.text === set.title), JSON.stringify(s.text_untrusted));
    await t.shot(set.id + '-machine');
    if (t.verbose) console.log(`       ${s.screen}: ${JSON.stringify(s.text_untrusted.map(p => p.text))}, ${JSON.stringify(s.container).slice(0, 300)}`);
    if (set.inside) {
      assert.equal((await t.task('move_items', { item: set.inside, count: 1, to: 'container' })).moved, 1);
      const inside = (await t.call('read_screen')).container.slots.filter(q => q.owner !== 'player' && q.item === set.inside);
      assert.equal(inside.length, 1, JSON.stringify(inside));
    }
    // JEI draws its item list next to the machine.
    assert(s.jei?.items_shown > 0, JSON.stringify(s.jei));
    await t.call('close_screen');
  });
  await t.step('JEI adapter: finds recipes and shows them', async () => {
    let r = await t.call('jei_find_recipes', { item: 'minecraft:iron_ingot', limit: 50 });
    assert(r.recipes.some(x => x.category === 'minecraft:smelting' || x.category === 'minecraft:furnace'), JSON.stringify(r.per_category));
    if (set.jei) {
      r = await t.call('jei_find_recipes', { item: set.jei[0] });
      const m = r.recipes.find(x => x.category === set.jei[1]);
      assert(m, JSON.stringify(r));
      assert(m.machines.includes(set.machine) && m.inputs.length > 0 && m.outputs[0].includes(set.jei[0]), JSON.stringify(m));
      if (t.verbose) console.log('       ' + JSON.stringify(m));
    }
    r = await t.call('jei_find_recipes', { item: 'minecraft:furnace', mode: 'use', limit: 1 });
    assert(r.total > 20 && r.next_offset === 1, JSON.stringify(r));
    assert.match(await t.fails('jei_find_recipes', { item: 'nope:nothing' }), /no item 'nope:nothing'/);
    await t.call('jei_show', { item: 'minecraft:bucket' });
    await until(async () => (await t.call('read_screen')).jei?.recipes?.length > 0);
    const s = await t.call('read_screen');
    assert.equal(s.jei.category, 'minecraft:crafting');
    assert.deepEqual(s.jei.recipes[0].outputs, ['1x minecraft:bucket']);
    await t.shot('jei');
    await t.call('close_screen');
  });
}
