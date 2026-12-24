// JEI by itself, for the versions that the content mods of content.mjs don't exist for: finds recipes, shows them and reads its screens.
import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { until } from '../lib/runner.mjs';
import { MC, mcAtLeast } from '../lib/versions.mjs';

jei.mods = loader => locked(loader, 'jei');
jei.loaders = ['1.21.4', '1.21.5', '1.21.8'].includes(MC) ? ['neoforge'] : ['fabric', 'neoforge'];
jei.minutes = 5;

/** JEI's versions for 1.21.2 to 26.2 can't tell what their recipe screen shows. */
const readable = !mcAtLeast('1.21.2') || mcAtLeast('26.3');

export default async function jei(t) {
  await t.step('jei: finds recipes', async () => {
    await t.arena(2100, 0);
    let r = await until(async () => { try { return await t.call('jei_find_recipes', { item: 'minecraft:iron_ingot', limit: 50 }); } catch { return null; } }, { what: 'JEI has loaded', timeoutMs: 30000 });
    assert(r.recipes.some(x => /^minecraft:(smelting|furnace)$/.test(x.category)), JSON.stringify(r.per_category));
    const smelting = r.recipes.find(x => /^minecraft:(smelting|furnace)$/.test(x.category));
    assert(smelting.machines.includes('minecraft:furnace') && smelting.inputs.length > 0 && smelting.outputs[0] === '1x minecraft:iron_ingot', JSON.stringify(smelting));
    r = await t.call('jei_find_recipes', { item: 'minecraft:furnace', mode: 'use', limit: 1 });
    assert(r.total > 20 && r.next_offset === 1, JSON.stringify(r));
    assert.match(await t.fails('jei_find_recipes', { item: 'nope:nothing' }), /no item 'nope:nothing'/);
  });
  await t.step('jei: its list next to the inventory is read', async () => {
    await t.call('press_key', { key: 'key.inventory' });
    const s = await until(async () => { const r = await t.call('read_screen'); return r.jei?.items_shown > 0 && r; }, { what: 'the item list' });
    assert(s.jei.first_items.every(i => i.includes(':')), JSON.stringify(s.jei));
    assert.equal(s.jei.pages > 1, readable, JSON.stringify(s.jei));
    await t.call('close_screen');
  });
  await t.step('jei: shows recipes', async () => {
    assert.match(await t.fails('jei_show', { item: 'minecraft:bedrock' }), /no such recipe/);
    await t.call('jei_show', { item: 'minecraft:bucket' });
    const s = await until(async () => { const r = (await t.call('read_screen')).jei; return (r?.recipes?.length > 0 || r?.note) && r; }, { what: "JEI's recipe screen" });
    if (readable) {
      assert.equal(s.category, 'minecraft:crafting');
      assert.deepEqual(s.recipes[0].outputs, ['1x minecraft:bucket']);
    } else assert.match(s.note, /jei_find_recipes/);
    await t.shot('jei');
    await t.call('close_screen');
    await until(async () => !(await t.status()).open_screen, { what: 'no screen' });
  });
}
