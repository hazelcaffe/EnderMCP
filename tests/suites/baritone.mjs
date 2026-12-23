// The optional Baritone backend, with Baritone's own "api" build installed. Fabric only.
import assert from 'node:assert/strict';
import { MODS } from '../lib/mods.mjs';
import { until } from '../lib/runner.mjs';

baritone.mods = () => [MODS['baritone-fabric']];
baritone.config = { useBaritone: true };

export default async function baritone(t) {
  const y = t.y;
  await t.step('Baritone walks around a wall without touching it', async () => {
    const { x, z } = await t.arena(900, 0, { give: ['diamond_pickaxe', 'dirt 32'] });
    await t.cmd(`fill ${x - 5} ${y} ${z + 3} ${x + 5} ${y + 3} ${z + 3} dirt`);
    const r = await t.task('goto', { x, y, z: z + 8, range: 0 });
    assert.deepEqual([r.status, r.reason, r.walked_by], ['done', 'arrived', 'baritone'], JSON.stringify(r));
    assert.deepEqual((await t.status()).position.block, [x, y, z + 8]);
    assert.equal(await t.count('minecraft:dirt'), 32);
    assert.equal((await t.call('get_block', { x, y, z: z + 3 })).block, 'minecraft:dirt');
  });
  await t.step('cancelling and the panic key stop Baritone', async () => {
    const { x, z } = await t.arena(900, 0);
    for (const stop of [() => t.call('cancel_task'), () => t.me.press('end')]) {
      const r = await t.call('goto', { x: x + 90, z }).catch(e => e);
      assert.equal(r.status, 'running', JSON.stringify(r));
      await stop();
      await until(async () => (await t.status()).task === undefined);
      await new Promise(q => setTimeout(q, 700));
      const a = (await t.status()).position;
      await new Promise(q => setTimeout(q, 700));
      const b = (await t.status()).position;
      assert.deepEqual([b.x, b.z], [a.x, a.z], 'still moving');
      await t.me.press('home');
      await until(async () => (await t.status()).ai_control === 'on');
      await t.cmd(`tp @s ${x} ${y} ${z}`);
    }
  });
  await t.step('Baritone waits while a screen is open', async () => {
    const { x, z } = await t.arena(900, 0);
    const pending = t.call('goto', { x: x + 60, z });
    await until(async () => (await t.status()).position.x > x + 3);
    await t.me.press('t');
    await until(async () => (await t.status()).open_screen === 'minecraft:chat');
    await new Promise(q => setTimeout(q, 700));
    const a = (await t.status()).position;
    await new Promise(q => setTimeout(q, 700));
    assert.deepEqual((await t.status()).position.x, a.x, 'still moving');
    await t.me.press('escape');
    await pending;
    const r = await t.call('task_status', { wait_seconds: 40 });
    assert.deepEqual([r.status, r.walked_by], ['done', 'baritone'], JSON.stringify(r));
  });
}
