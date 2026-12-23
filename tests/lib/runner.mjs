// Runs in-game suites: one real game per loader, driven only through MCP and the keyboard and mouse.
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { close, launch, prepareInstance, waitForLog } from './launcher.mjs';
import { createFlatWorld } from './world.mjs';
import { connect, readToken, sleep, until, waitForWorld } from './mcp.mjs';
import { player } from './window.mjs';

/** Commands the tests need to set up the world. They are on the allowlist of the test instances only. */
const SETUP_COMMANDS = ['time set *', 'setblock **', 'fill **', 'give **', 'tp **', 'summon **', 'kill **', 'clear **', 'effect **', 'data **',
  'item **', 'difficulty *', 'gamerule **', 'tellraw **', 'damage **', 'spawnpoint **', 'execute in **', 'enchant **', 'gamemode survival'];

export const results = path.resolve(import.meta.dirname, '..', 'results');

/** Everything a suite works with. Each suite builds its own area, `area` blocks away from the others. */
class Test {
  constructor(o) { Object.assign(this, o); this.passed = []; this.failed = []; this.y = -60; }

  async step(name, fn) {
    const t0 = Date.now();
    try {
      await fn();
      this.passed.push(name);
      if (this.verbose) console.log(`  ok   ${this.loader}: ${name} (${Date.now() - t0} ms)`);
    } catch (e) {
      this.failed.push(name);
      console.log(`  FAIL ${this.loader}: ${name}\n       ${(e.stack ?? String(e)).split('\n').filter(l => !l.includes('node:internal')).slice(0, 5).join('\n       ').slice(0, 1500)}`);
      await this.shot('fail-' + name.replace(/\W+/g, '-')).catch(() => {});
      await this.mcp.call('stop_everything').catch(() => {});
      await this.mcp.call('close_screen').catch(() => {});
    }
  }

  call(name, args) { return this.mcp.call(name, args); }
  fails(name, args) { return this.mcp.fails(name, args); }
  task(name, args, timeoutMs) { return this.mcp.task(name, args, timeoutMs); }
  status() { return this.mcp.call('get_status'); }

  /** Runs setup commands. */
  async cmd(...commands) {
    for (const command of commands) await this.mcp.call('run_command', { command });
  }

  /** Clears an area, empties the inventory and puts the player at (x, z), looking south. */
  async arena(x, z, { size = 12, height = 8, give = [] } = {}) {
    const y = this.y;
    await this.cmd(`tp @s ${x + 0.5} ${y} ${z + 0.5} 0 0`);
    await until(async () => (await this.fails2('get_block', { x: x + size, y, z: z + size })) === null, { what: 'arena loaded' });
    await this.cmd(`kill @e[type=!player,distance=..60]`, `fill ${x - size} ${y} ${z - size} ${x + size} ${y + height} ${z + size} air`,
      `fill ${x - size} ${y - 1} ${z - size} ${x + size} ${y - 1} ${z + size} grass_block`, 'clear @s', 'gamemode survival',
      ...give.map(g => 'give @s ' + g));
    await until(async () => { const p = (await this.status()).position; return p.block[0] === x && p.block[1] === y && p.block[2] === z; }, { what: 'player in arena' });
    return { x, y, z };
  }

  async fails2(name, args) { try { await this.mcp.call(name, args); return null; } catch (e) { return e.message; } }

  /** Total count of an item in the inventory. */
  async count(item) {
    return (await this.call('get_inventory')).slots.filter(s => s.item === item).reduce((n, s) => n + s.count, 0);
  }

  /** Saves a screenshot in results/ and returns its size. */
  async shot(name) {
    const r = await this.mcp.raw('screenshot');
    if (r.isError) throw new Error(r.content[0].text);
    const image = r.content.find(c => c.type === 'image');
    const file = path.join(results, `${this.loader}-${name}.jpg`);
    await mkdir(results, { recursive: true });
    await writeFile(file, Buffer.from(image.data, 'base64'));
    return { ...JSON.parse(r.content[0].text), mimeType: image.mimeType, file };
  }
}

/** Launches one loader and runs the suites in order. Returns { loader, passed, failed, seconds }. */
export async function runLoader(loader, suites, { port, verbose = false, mods = [], config = {}, name = 'test-' + loader, maxMinutes = 5 } = {}) {
  const t0 = Date.now();
  const done = { loader, passed: [], failed: [] };
  let game;
  // Whatever happens, a test game never outlives its run.
  const watchdog = setTimeout(async () => { console.log(`  FAIL ${loader}: took longer than ${maxMinutes} minutes`); if (game) await close(game); process.exit(1); }, maxMinutes * 60000);
  try {
    const instance = await prepareInstance(loader, { name, mods, config: { port, approvalTimeoutSeconds: 5, commandAllowlist: SETUP_COMMANDS, ...config } });
    game = await launch(instance, { world: await createFlatWorld(instance.dir) });
    await waitForLog(game, /MCP server ready/);
    const token = await readToken(instance);
    const mcp = await connect(token, { port });
    await waitForWorld(mcp);
    const me = player(game.pid);
    await me.toBack();
    const t = new Test({ loader, instance, game, token, port, mcp, me, verbose });
    for (const suite of suites) await suite(t);
    done.passed = t.passed;
    done.failed = t.failed;
    await mcp.close();
  } catch (e) {
    done.failed.push('start');
    console.log(`  FAIL ${loader}: ${e.stack}`);
  } finally {
    if (game) {
      const log = await game.readLog();
      const lines = log.split('\n').filter(l => /\[mc-mcp\/?\].*|\tat io\.github\.hazelcaffle|mcmcp.*(Exception|Error)/.test(l) && /ERROR|\tat |Exception/.test(l));
      if (lines.length) console.log(`  log of ${loader}:\n    ` + lines.slice(0, 12).map(l => l.slice(0, 300)).join('\n    '));
      await close(game);
    }
  }
  clearTimeout(watchdog);
  done.seconds = Math.round((Date.now() - t0) / 1000);
  return done;
}

export { sleep, until };
