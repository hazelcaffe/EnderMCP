// Axiom: the other tools go on working next to it, and in creative mode the AI changes many blocks at once and takes it back.
import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { sleep, until } from '../lib/runner.mjs';

axiom.mods = loader => locked(loader, 'axiom');
axiom.loaders = ['fabric'];
axiom.minutes = 6;
// Axiom greets new players with a screen that pauses the game.
axiom.opened = async mcp => {
  const button = await until(async () => {
    // Until the world is open there is nothing to read.
    const screen = await mcp.call('read_screen').catch(() => ({}));
    return /Axiom/.test(screen.title_untrusted) && screen.widgets.find(w => w.label_untrusted === 'Cancel');
  }, { timeoutMs: 60000, what: "Axiom's welcome screen" });
  await mcp.call('click_button', { id: button.id });
};

export default async function axiom(t) {
  const y = t.y, X = 1900;
  const done = async (tool, args = {}) => {
    const r = await t.task(tool, args, 60000);
    assert.equal(r.status, 'done', `${tool} ${JSON.stringify(args)}: ${JSON.stringify(r)}`);
    return r;
  };
  const block = async (x, y, z) => t.call('get_block', { x, y, z });
  const mode = async m => { await t.cmd(`gamemode ${m}`); await until(async () => (await t.status()).game_mode === m, { what: m }); };

  await t.step('axiom: only works in creative mode, and says so', async () => {
    const { x, z } = await t.arena(X, 0);
    assert.match(JSON.stringify((await t.call('list_mods')).own_tools), /axiom_edit/);
    assert.match(await t.fails('axiom_edit', { boxes: [`stone ${x} ${y} ${z + 5}`] }), /only works in creative mode/);
    assert.equal((await block(x, y, z + 5)).block, 'minecraft:air');
  });
  await t.step('axiom: builds a plan at once, replaces a part and undoes both', async () => {
    const { x, z } = await t.arena(X, 0);
    await mode('creative');
    const box = `${x - 4} ${y} ${z + 4} ${x + 4} ${y + 4} ${z + 12}`;
    const built = await done('axiom_edit', { boxes: [`oak_planks ${box} walls`, `air ${x} ${y} ${z + 4} ${x} ${y + 1} ${z + 4}`, `oak_stairs[facing=south,half=top] ${x - 4} ${y + 5} ${z + 4} ${x + 4} ${y + 5} ${z + 4}`] });
    // Four walls of 9, 5 high, without the two blocks of the doorway, and 9 stairs.
    assert.equal(built.changed, 32 * 5 - 2 + 9, JSON.stringify(built));
    assert.equal((await block(x, y, z + 4)).block, 'minecraft:air');
    const stairs = await block(x, y + 5, z + 4);
    assert(stairs.block === 'minecraft:oak_stairs' && /south/.test(JSON.stringify(stairs)) && /top/.test(JSON.stringify(stairs)), JSON.stringify(stairs));
    // The server has to agree, not only the player's own view of the world.
    const corner = `${x - 4} ${y} ${z + 4}`;
    await t.cmd(`fill ${corner} ${corner} gold_block replace oak_planks`);
    await until(async () => (await block(x - 4, y, z + 4)).block === 'minecraft:gold_block', { what: 'the server has the planks too' });
    await t.cmd(`setblock ${corner} oak_planks`);
    await t.shot('axiom-edit');
    const replaced = await done('axiom_edit', { boxes: [`glass ${box}`], replace: ['#minecraft:planks'] });
    assert.deepEqual([replaced.changed, replaced.left_other_kinds], [158, 9 * 9 * 5 - 158], JSON.stringify(replaced));
    assert.equal((await done('axiom_undo')).changed, 158);
    assert.equal((await block(x - 4, y, z + 4)).block, 'minecraft:oak_planks');
    assert.equal((await done('axiom_undo')).changed, built.changed);
    assert.deepEqual((await t.call('find_blocks', { blocks: ['oak_planks', 'oak_stairs', 'glass'], radius: 16 })).found, []);
    assert.match(await t.fails('axiom_undo'), /no axiom_edit/);
  });
  await t.step('axiom: leaves chests and later changes alone, and has limits', async () => {
    const { x, z } = await t.arena(X, 0);
    await mode('creative');
    await t.cmd(`setblock ${x} ${y} ${z + 5} chest`);
    const r = await done('axiom_edit', { boxes: [`stone ${x - 1} ${y} ${z + 5} ${x + 1} ${y} ${z + 5}`] });
    assert.deepEqual([r.changed, r.left_with_contents], [2, 1], JSON.stringify(r));
    await t.cmd(`setblock ${x + 1} ${y} ${z + 5} gold_block`);
    const back = await done('axiom_undo');
    assert.deepEqual([back.changed, back.left_changed_since], [1, 1], JSON.stringify(back));
    assert.equal((await block(x + 1, y, z + 5)).block, 'minecraft:gold_block');
    assert.match(await t.fails('axiom_edit', { boxes: ['glass 0 0 0 99 99 99'] }), /too big/);
    assert.match(await t.fails('axiom_edit', { boxes: ['glass 0 0'] }), /Can't read the box/);
    const far = await t.task('axiom_edit', { boxes: [`glass ${x} ${y} ${z + 5}`, `glass ${x + 9000} ${y} ${z}`] });
    assert(far.status === 'failed' && /not loaded/.test(far.reason), JSON.stringify(far));
    assert.equal((await block(x, y, z + 6)).block, 'minecraft:air');
  });
  await t.step('axiom: the AI cannot open the editor', async () => {
    await t.arena(X, 0);
    await mode('creative');
    // The AI can't get around the approval of /gamemode this way.
    assert.match(await t.fails('press_key', { key: 'right.shift' }), /Only the player may press it/);
    assert.equal((await t.status()).game_mode, 'creative');
    assert.match(await t.fails('press_key', { key: 'axiom.keybind.toggle_editor_ui' }), /Only the player may press it/);
    await t.shot('axiom-refused');
  });
  // Can't pass from 26.3 on while the games are on a hidden desktop: SDL drops keys that are posted to a window without focus.
  await t.step('axiom: the player opens and closes the editor, and axiom_edit waits for that', async () => {
    const { x, z } = await t.arena(X, 0);
    await mode('creative');
    await t.me.press('rightShift');
    // The first press may only end a greeting. A second one too early would close the editor again.
    for (let i = 0; i < 15 && (await t.status()).game_mode !== 'spectator'; i++) await sleep(200);
    if ((await t.status()).game_mode !== 'spectator') await t.me.press('rightShift');
    await until(async () => (await t.status()).game_mode === 'spectator', { what: 'the editor is open' });
    assert.match(await t.fails('axiom_edit', { boxes: [`stone ${x} ${y} ${z + 5}`] }), /close it first/);
    await t.me.press('rightShift');
    await until(async () => (await t.status()).game_mode === 'creative', { what: 'the editor is closed' });
  });
  await t.step('axiom: the other tools work next to it', async () => {
    const { x, z } = await t.arena(X, 0, { give: ['stone 2', 'iron_pickaxe'] });
    await mode('survival');
    await done('goto', { x: x + 3, y, z: z + 3 });
    await done('place_block', { item: 'stone', x: x + 3, y, z: z + 6 });
    await done('break_block', { x: x + 3, y, z: z + 6 });
    await t.call('press_key', { key: 'key.inventory' });
    assert.equal((await t.call('read_screen')).screen, 'minecraft:inventory');
    await t.call('close_screen');
  });
  await t.step('axiom: a command right after a key press is run', async () => {
    await t.call('press_key', { key: 'f9' });
    const r = await t.call('run_command', { command: 'gamemode creative' });
    assert.match(r.feedback_untrusted.join(), /Creative/);
    await mode('survival');
  });
}
