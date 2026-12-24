// Connection, token, protocol versions, commands and their approval, panic key.
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { connect, connectThroughBridge } from '../lib/mcp.mjs';
import { sleep, until } from '../lib/runner.mjs';

export default async function server(t) {
  const { mcp, me, port, token } = t;
  const legacy = await connect(token, { port, era: 'legacy', name: 'Old Client' });
  await t.step('a wrong token is rejected', async () => {
    for (const era of ['modern', 'legacy']) await assert.rejects(connect('wrong', { port, era }), /401|unauthor/i);
  });
  await t.step('the token is not in the log', async () => assert(!(await t.game.readLog()).includes(token)));
  await t.step('both protocol versions work and list the same tools', async () => {
    assert.equal(mcp.client.getNegotiatedProtocolVersion(), '2026-07-28');
    assert.match(mcp.client.getInstructions(), /_untrusted/);
    const names = async s => (await s.client.listTools()).tools.map(x => x.name);
    assert.deepEqual(await names(mcp), await names(legacy));
    // Claude Code cuts longer texts.
    for (const x of (await mcp.client.listTools()).tools) assert(x.description.length <= 2048, `${x.name}: ${x.description.length} characters`);
    assert(mcp.client.getInstructions().length <= 2048);
  });
  await t.step('status and inventory', async () => {
    for (const s of [mcp, legacy]) {
      const st = await s.call('get_status');
      assert.equal(st.dimension, 'minecraft:overworld');
      assert.equal(st.position.y, -60);
      assert.equal(st.health, '20.0/20.0');
    }
    await t.cmd('clear @s', 'give @s stone 5');
    assert.deepEqual((await t.call('get_inventory')).slots, [{ slot: 0, item: 'minecraft:stone', count: 5 }]);
    await t.cmd('clear @s');
  });
  await t.step('bad arguments are explained', async () =>
    assert.match(await t.fails('run_command', { cmd: 'x' }), /missing required argument 'command'/));
  await t.step('an allowed command runs and returns its feedback', async () => {
    const r = await t.call('run_command', { command: '/time set night' });
    assert.match(r.feedback_untrusted.join(), /13000|minecraft:night/);
    await until(async () => (await legacy.call('get_status')).time.phase === 'night');
    await t.cmd('time set day');
  });
  await t.step('a disallowed command is denied when nobody answers', async () => {
    const start = Date.now();
    const pending = t.fails('run_command', { command: 'execute as @s run gamemode creative' });
    await sleep(1500);
    await t.shot('approval');
    assert.match(await pending, /did not allow/);
    assert(Date.now() - start >= 4500, 'must wait for the player');
    assert.equal((await t.status()).game_mode, 'survival');
    assert.match(await t.fails('run_command', { command: 'execute as @s run gamemode creative' }), /just denied/);
  });
  await t.step('typing can not approve a command', async () => {
    const pending = t.fails('run_command', { command: 'xp add @s 5' });
    await sleep(1600);
    for (const k of ['enter', 'space', 'enter']) await me.press(k);
    assert.match(await pending, /did not allow/);
  });
  await t.step('the player can approve a command with the mouse', async () => {
    const { width, height } = await me.info();
    const pending = t.call('run_command', { command: 'gamemode adventure' });
    await sleep(1800);
    // GUI scale 2: "Allow once" is right of the centre, near the bottom of a box that is 106 high.
    const gw = width / 2, gh = height / 2;
    await me.click((gw / 2 + 77) * 2, (Math.floor((gh - 106) / 2) + 106 - 18) * 2);
    assert.equal((await pending).sent, '/gamemode adventure');
    await until(async () => (await t.status()).game_mode === 'adventure');
    await t.cmd('gamemode survival');
  });
  await t.step('the panic key pauses AI control until the player resumes', async () => {
    await me.press('end');
    await until(async () => (await t.status()).ai_control === 'off');
    assert.match(await t.fails('run_command', { command: 'time set day' }), /paused by the player/);
    await me.press('home');
    await until(async () => (await t.status()).ai_control === 'on');
    await t.cmd('time set day');
  });
  await t.step('the panic key works in a screen while the AI holds a key', async () => {
    await t.call('press_key', { key: 'key.inventory', hold_seconds: 9 });
    await until(async () => (await t.status()).open_screen === 'minecraft:inventory');
    for (const key of ['home', 'end', 'key.endermcp.resume']) assert.match(await t.fails('press_key', { key }), /safety controls/);
    await me.press('end');
    await until(async () => (await t.status()).ai_control === 'off', { timeoutMs: 3000 });
    await me.press('escape');
    // Without focus the game may open its pause menu now, since the AI no longer keeps it running.
    await until(async () => (await t.status()).open_screen !== 'minecraft:inventory');
    assert.equal((await t.status()).ai_control, 'off');
    await me.press('home');
    await until(async () => (await t.status()).ai_control === 'on');
  });
  await t.step('a click lands where the player points, not where the AI pointed', async () => {
    const { width, height } = await me.info();
    await t.call('press_key', { key: 'key.inventory' });
    await until(async () => (await t.status()).open_screen === 'minecraft:inventory');
    await me.move(20, height - 20);
    const shot = await t.shot('pointer'), scale = shot.width / width;
    const gw = width / 2, gh = height / 2;
    // The AI puts the pointer on the place where "Allow once" is going to be.
    await t.call('click_at', { action: 'hover', x: Math.round((gw / 2 + 77) * 2 * scale), y: Math.round((Math.floor((gh - 106) / 2) + 106 - 18) * 2 * scale) });
    const pending = t.fails('run_command', { command: 'xp add @s 7' });
    await sleep(1800);
    await me.clickWithoutMoving();
    assert.match(await pending, /did not allow/);
    await t.call('close_screen');
  });
  await t.step('the README lists every tool', async () => {
    const readme = await readFile(new URL('../../README.md', import.meta.url), 'utf8');
    const documented = new Set(readme.match(/\| (See|Look up|Act|Screens|Chat and commands|Tasks) \|.*/g).flatMap(row => row.match(/`[a-z_]+`/g)).map(name => name.slice(1, -1)));
    assert.deepEqual([...documented].sort(), (await mcp.client.listTools()).tools.map(x => x.name).sort());
  });
  await t.step('Claude Desktop can connect through mcp-remote', async () => {
    const bridge = await connectThroughBridge(token, port);
    assert.equal((await bridge.client.listTools()).tools.length, (await mcp.client.listTools()).tools.length);
    assert.equal((await bridge.call('get_status')).ai_control, 'on');
    await bridge.close();
  });
  await t.step('the game runs without focus', async () => assert.equal((await me.info()).focused, false));
  await legacy.close();
}
