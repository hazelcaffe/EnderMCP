// Runs in-game suites: one real game per loader, driven only through MCP and the keyboard and mouse.
import './headless.mjs'; // first, because it may start everything again
import assert from 'node:assert/strict';
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { QUICK_PLAY, close, closeNormally, launch, prepareInstance, waitForLog } from './launcher.mjs';
import { createWorld } from './world.mjs';
import { mcAtLeast } from './versions.mjs';
import { connect, readToken, sleep, until, waitForWorld } from './mcp.mjs';
import { player } from './window.mjs';

/** Commands the tests need to set up the world. They are on the allowlist of the test instances only. */
const SETUP_COMMANDS = ['time set *', 'setblock **', 'fill **', 'give **', 'tp **', 'summon **', 'kill **', 'clear **', 'effect **', 'data **',
  'item **', 'difficulty *', 'gamerule **', 'tellraw **', 'damage **', 'spawnpoint **', 'execute in **', 'enchant **', 'gamemode survival', 'gamemode creative', 'experience **',
  // Cobblemon
  'spawnpokemonat **', 'givepokemon **', 'clearparty **', 'healpokemon'];

export const results = path.resolve(import.meta.dirname, '..', 'results');

/** Everything a suite works with. Each suite builds its own area, `area` blocks away from the others. */
class Test {
  constructor(o) { Object.assign(this, o); this.passed = []; this.failed = []; this.y = -60; }

  async step(name, fn) {
    // ONLY=regex runs matching steps, for a quick second look at one of them.
    if (process.env.ONLY && !new RegExp(process.env.ONLY).test(name)) return;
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

  /** Leaves the world and joins it again, as a person does with the mouse. */
  async rejoin() {
    // While an AI is connected, the game doesn't pause without focus, and tests don't take the focus. After End it does.
    await this.me.press('end');
    await sleep(1000);
    if ((await this.status()).open_screen !== 'minecraft:pause_menu') await this.me.press('escape');
    const quit = await until(async () => (await this.call('read_screen')).widgets?.find(w => /Save and Quit/.test(w.label_untrusted ?? '')), { what: 'pause menu' });
    const { width } = await this.me.info(), scale = width / (await this.shot('pause')).width;
    await this.me.click(quit.x * scale, quit.y * scale);
    await until(async () => (await this.status()).open_screen === 'minecraft:title', { timeoutMs: 30000, what: 'title screen' });
    await openOnlyWorld(this.mcp, this.me, this.loader);
    await until(async () => (await this.status()).position, { timeoutMs: 60000, what: 'world joined' });
    await sleep(1500);
    await this.me.press('home');
    await sleep(1000);
    if ((await this.status()).open_screen === 'minecraft:pause_menu') await this.call('close_screen');
    await waitForWorld(this.mcp);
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

/** Title screen, Singleplayer, first world in the list. The test options set the GUI scale to 2. */
async function openOnlyWorld(mcp, me, loader) {
  const open = async () => (await mcp.call('get_status')).open_screen;
  await until(async () => await open() === 'minecraft:title', { timeoutMs: 90000 });
  const { width, height } = await me.info();
  const w = width / 2, h = height / 2;
  // A click can get lost, and a slow screen change can make a click land on the next screen, so go by what is open.
  for (let i = 0; i < 12; i++) {
    const screen = await open();
    if (screen === 'minecraft:title') {
      // NeoForge moves the buttons up by one row to make room for its own.
      await me.click(w, 2 * (Math.floor(h / 4) + (loader === 'neoforge' ? 24 : 48) + 10));
      for (let n = 0; n < 8 && await open() === 'minecraft:title'; n++) await sleep(250);
    } else if (screen === 'minecraft:select_world') {
      await me.click(w, 2 * (48 + 22));
      await sleep(300);
      if (await open() === 'minecraft:select_world') await me.click(2 * (w / 2 - 79), 2 * (h - 42));
      await sleep(1000);
    } else return;
  }
  throw new Error('The world list does not open. The open screen is ' + await open());
}

/** Launches one loader and runs the suites in order. Returns { loader, passed, failed, seconds }. */
export async function runLoader(loader, suites, { port, verbose = false, mods = suites.flatMap(s => s.mods?.(loader) ?? []), config = Object.assign({}, ...suites.map(s => s.config)), options = Object.assign({}, ...suites.map(s => s.options?.(loader))), name = 'test-' + loader, maxMinutes = Math.max(5, ...suites.map(s => s.minutes ?? 0)) } = {}) {
  const t0 = Date.now();
  const done = { loader, passed: [], failed: [] };
  let game;
  // Whatever happens, a test game never outlives its run.
  const tooLong = async () => { console.log(`  FAIL ${loader}: took longer than ${maxMinutes} minutes`); if (game) await close(game); process.exit(1); };
  // Until the game starts there may be a wait for memory and downloads.
  let watchdog = setTimeout(tooLong, (maxMinutes + 35) * 60000);
  try {
    const instance = await prepareInstance(loader, { name, mods, options, config: { port, approvalTimeoutSeconds: 5, commandAllowlist: SETUP_COMMANDS, ...config } });
    const world = await createWorld(instance.dir, { seed: suites.find(s => s.seed)?.seed });
    // Forge 52 starts its event bus only after opening a --quickPlaySingleplayer world, and then block drops are missing
    // (see forge-loot-check.mjs). So on Forge the world is opened from the title screen, like a player does it.
    // Since 1.21.6 its event buses need no start. The mine suite would notice missing drops.
    const byHand = loader === 'forge' && !mcAtLeast('1.21.6') || !QUICK_PLAY;
    game = await launch(instance, byHand ? {} : { world });
    clearTimeout(watchdog);
    watchdog = setTimeout(tooLong, maxMinutes * 60000);
    await waitForLog(game, /MCP server ready/);
    const token = await readToken(instance);
    const mcp = await connect(token, { port });
    const me = player(game.pid);
    if (byHand) await openOnlyWorld(mcp, me, loader);
    // Some mods show a screen of their own first.
    for (const suite of suites) await suite.opened?.(mcp);
    await waitForWorld(mcp);
    await me.aside();
    const t = new Test({ loader, instance, game, token, port, mcp, me, verbose });
    done.passed = t.passed;
    done.failed = t.failed;
    for (const suite of suites) await suite(t);
    await mcp.close();
    // Like clicking the X of the window. A leftover thread would keep the game from ending.
    await t.step('the game closes normally', async () => assert.equal(await closeNormally(game), 0));
  } catch (e) {
    done.failed.push('start');
    console.log(`  FAIL ${loader}: ${e.stack}`);
  } finally {
    if (game) {
      const log = await game.readLog();
      const lines = log.split('\n').filter(l => /\[EnderMCP\/?\].*|\tat io\.github\.hazelcaffe|endermcp.*(Exception|Error)/.test(l) && /ERROR|\tat |Exception/.test(l));
      if (lines.length) console.log(`  log of ${loader}:\n    ` + lines.slice(0, 12).map(l => l.slice(0, 300)).join('\n    '));
      await close(game);
    }
  }
  clearTimeout(watchdog);
  done.seconds = Math.round((Date.now() - t0) / 1000);
  return done;
}

export { sleep, until };
