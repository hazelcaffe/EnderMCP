// goto, and how tasks end.
import assert from 'node:assert/strict';
import { sleep, until } from '../lib/runner.mjs';
import { rule } from '../lib/versions.mjs';

export default async function move(t) {
  const y = t.y;
  const at = async () => (await t.status()).position.block;
  const go = async (x, z, extra = {}, yy = y) => {
    const r = await t.task('goto', { x, y: yy, z, range: 0, ...extra }, 40000);
    return r;
  };
  const arrives = async (x, z, extra, yy = y) => {
    const r = await go(x, z, extra, yy);
    assert.equal(r.status, 'done', JSON.stringify(r));
    assert.deepEqual(await at(), [x, yy, z]);
    return r;
  };

  await t.step('goto walks around an obstacle', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`fill ${x - 4} ${y} ${z + 3} ${x + 4} ${y + 2} ${z + 3} stone`);
    const r = await arrives(x, z + 7);
    assert(r.seconds > 2, 'must go around, not through');
  });
  await t.step('goto jumps up steps and drops down safely', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`fill ${x - 12} ${y} ${z + 3} ${x + 12} ${y} ${z + 3} stone`, `fill ${x - 12} ${y} ${z + 4} ${x + 12} ${y + 1} ${z + 4} stone`,
      `fill ${x - 12} ${y} ${z + 5} ${x + 12} ${y + 2} ${z + 5} stone`);
    await arrives(x, z + 8);
    assert.equal((await t.status()).health, '20.0/20.0');
  });
  await t.step('goto climbs a ladder and comes down again', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`fill ${x - 1} ${y} ${z + 5} ${x + 1} ${y + 5} ${z + 7} stone`, `fill ${x} ${y} ${z + 4} ${x} ${y + 5} ${z + 4} ladder[facing=north]`);
    await arrives(x, z + 6, {}, y + 6);
    await arrives(x + 5, z + 2);
    assert.equal((await t.status()).health, '20.0/20.0');
  });
  await t.step('goto opens a door and closes it behind', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`fill ${x - 12} ${y} ${z + 4} ${x + 12} ${y + 3} ${z + 4} bricks`, `setblock ${x + 1} ${y} ${z + 4} oak_door[facing=south,half=lower]`, `setblock ${x + 1} ${y + 1} ${z + 4} oak_door[facing=south,half=upper]`);
    await arrives(x, z + 8);
    assert.equal((await t.call('get_block', { x: x + 1, y, z: z + 4 })).properties.open, 'false');
  });
  await t.step('goto swims and climbs out', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`fill ${x - 12} ${y - 2} ${z + 3} ${x + 12} ${y - 1} ${z + 6} water`);
    await arrives(x, z + 9);
    await t.cmd(`fill ${x - 12} ${y - 2} ${z + 3} ${x + 12} ${y - 1} ${z + 6} dirt`);
  });
  await t.step('goto avoids lava', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`fill ${x - 12} ${y - 1} ${z + 3} ${x + 8} ${y - 1} ${z + 5} lava`);
    await arrives(x, z + 8);
    assert.equal((await t.status()).health, '20.0/20.0');
    await t.cmd(`fill ${x - 12} ${y - 1} ${z + 3} ${x + 8} ${y - 1} ${z + 5} dirt`);
  });
  await t.step('goto digs and pillars only when allowed', async () => {
    const { x, z } = await t.arena(200, 0, { give: ['iron_pickaxe', 'dirt 16'] });
    await t.cmd(`fill ${x - 2} ${y} ${z - 2} ${x + 2} ${y + 3} ${z + 2} stone hollow`);
    let r = await go(x, z + 6);
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /no way found.*allow_dig/);
    await arrives(x, z + 6, { allow_dig: true });
    await t.cmd(`setblock ${x} ${y + 3} ${z + 9} stone`);
    r = await go(x, z + 9, {}, y + 4);
    assert.equal(r.status, 'failed');
    await arrives(x, z + 9, { allow_pillar: true }, y + 4);
  });
  await t.step('a task is cancelled partway and lets go of the keys', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`fill ${x - 1} ${y} ${z - 1} ${x + 1} ${y + 40} ${z - 1} stone`, `fill ${x} ${y} ${z} ${x} ${y + 40} ${z} ladder[facing=south]`);
    const started = await t.call('goto', { x, y: y + 41, z: z - 1, range: 0 });
    assert.equal(started.status, 'running');
    assert.match(await t.fails('goto', { x, z }), new RegExp(`Task ${started.task_id} .* still running`));
    assert.match((await t.status()).task, /going to/);
    await t.shot('hud-acting');
    const r = await t.call('cancel_task', { task_id: started.task_id });
    assert.equal(r.status, 'cancelled');
    await sleep(700);
    const a = (await t.status()).position;
    await sleep(700);
    assert(a.y < y + 41);
    // Without keys held, the player slides down the ladder.
    assert((await t.status()).position.y <= a.y);
    assert.equal((await t.call('task_status', { task_id: started.task_id })).status, 'cancelled');
    await t.cmd(`tp @s ${x + 5} ${y} ${z + 5}`, `fill ${x - 1} ${y} ${z - 1} ${x + 1} ${y + 40} ${z} air`);
  });
  await t.step('the panic key stops a task', async () => {
    const { x, z } = await t.arena(200, 0);
    const pending = t.call('goto', { x: x + 100, z });
    await sleep(800);
    await t.me.press('end');
    const r = await pending;
    assert.equal(r.status, 'cancelled');
    assert.match(r.reason, /panic key/);
    await t.shot('hud-paused');
    await t.me.press('home');
    await until(async () => (await t.status()).ai_control === 'on');
    await t.call('close_screen').catch(() => {});
  });
  await t.step('a task ends when the player dies', async () => {
    const { x, z } = await t.arena(200, 0);
    await t.cmd(`gamerule ${rule('doImmediateRespawn')} true`);
    const pending = t.call('goto', { x: x + 100, z });
    await sleep(800);
    await t.cmd('kill @s');
    const r = await pending;
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /died/);
    await until(async () => (await t.status()).health === '20.0/20.0');
  });
  await t.step('a task ends on a change of dimension', async () => {
    const { x, z } = await t.arena(200, 0);
    const pending = t.call('goto', { x: x + 100, z });
    await sleep(800);
    await t.cmd('execute in the_nether run tp @s 0 200 0');
    const r = await pending;
    assert.equal(r.status, 'failed');
    assert.match(r.reason, /the_nether/);
    await t.cmd(`execute in overworld run tp @s ${x} ${y} ${z}`);
    await until(async () => (await t.status()).dimension === 'minecraft:overworld');
  });
}
