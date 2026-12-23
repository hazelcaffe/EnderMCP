// Connection, token, protocol versions, commands and their approval, panic key.
import assert from 'node:assert/strict';
import { connect } from '../lib/mcp.mjs';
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
    assert.match(r.feedback_untrusted.join(), /13000/);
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
  await t.step('the game runs without focus', async () => assert.equal((await me.info()).focused, false));
  await legacy.close();
}
