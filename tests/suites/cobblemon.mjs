// Cobblemon: choose a starter, send it out, battle, switch, run away and catch.
import assert from 'node:assert/strict';
import { locked } from '../lib/mods.mjs';
import { sleep, until } from '../lib/runner.mjs';

cobblemon.mods = loader => locked(loader, 'cobblemon');
cobblemon.loaders = ['neoforge', 'fabric'];
cobblemon.minutes = 10;

export default async function cobblemon(t) {
  const y = t.y;
  const run = async (tool, args) => t.task(tool, args, 120000);
  const done = async (tool, args = {}) => {
    const r = await run(tool, args);
    assert.equal(r.status, 'done', `${tool} ${JSON.stringify(args)}: ${JSON.stringify(r)}`);
    if (t.verbose) console.log(`       ${tool}: ${JSON.stringify(r).slice(0, 900)}`);
    return r;
  };
  const refused = async (tool, args = {}) => (await run(tool, args).catch(e => ({ reason: e.message }))).reason;
  const status = () => t.call('cobblemon_status', { radius: 24 });
  /** A wild Pokémon that stands still, as the only one around. */
  const wild = async (x, z, properties) => {
    await t.cmd('kill @e[type=cobblemon:pokemon]', `spawnpokemonat ${x} ${y} ${z} ${properties} no_ai=true`);
    const species = 'cobblemon:' + properties.split(' ')[0];
    return until(async () => (await status()).wild.find(p => p.species === species), { what: `${species} appears` });
  };

  await t.step('cobblemon: the AI is told about it and the player chooses a starter', async () => {
    await t.arena(2000, 0, { size: 14 });
    assert.match(t.mcp.client.getInstructions(), /- cobblemon: .*cobblemon_status/);
    const s = await status();
    assert(s.party.length === 0 && /cobblemon_starter/.test(s.note), JSON.stringify(s));
    assert.match(await refused('cobblemon_send_out', { slot: 1 }), /cobblemon_starter/);
    const list = await done('cobblemon_starter');
    assert(list.starters.length >= 5 && list.starters.some(g => g.pokemon.includes('charmander')), JSON.stringify(list));
    assert.match(await refused('cobblemon_starter', { pokemon: 'mewtwo' }), /no starter called/);
    await done('cobblemon_starter', { pokemon: 'Charmander' });
    const [mine] = (await status()).party;
    assert(mine.species === 'cobblemon:charmander' && mine.moves.length > 0 && mine.slot === 1, JSON.stringify(mine));
    assert.match(await refused('cobblemon_starter', { pokemon: 'squirtle' }), /already/);
  });
  await t.step('cobblemon: sends a Pokémon out and calls it back', async () => {
    await t.arena(2000, 0, { size: 14 });
    assert.equal((await t.call('cobblemon_send_out', { slot: 1 })).sent_out, 'cobblemon:charmander');
    await until(async () => (await status()).party[0].out, { what: 'it is out' });
    await sleep(1500);
    assert.equal((await t.call('cobblemon_send_out', { slot: 1 })).called_back, 'cobblemon:charmander');
    await until(async () => !(await status()).party[0].out, { what: 'it is back' });
    assert.match(await refused('cobblemon_send_out', { slot: 4 }), /empty/);
  });
  await t.step('cobblemon: wins a battle against a wild Pokémon, with a switch', async () => {
    const { x, z } = await t.arena(2000, 0, { size: 14 });
    await t.cmd('givepokemon blastoise level=60 moves=watergun,tackle,withdraw,bite', 'healpokemon');
    await until(async () => (await status()).party.length === 2);
    assert.match(await refused('cobblemon_battle_turn', { action: 'move', move: 'tackle' }), /no battle/);
    const foe = await wild(x + 7, z + 7, 'geodude level=20');
    let b = await done('cobblemon_start_battle', { entity_id: foe.entity_id, slot: 1 });
    assert(b.battle.kind === 'wild' && b.battle.your_turn && b.battle.moves.length > 0 && b.battle.opponents[0].species === 'cobblemon:geodude' && b.battle.yours[0].species === 'cobblemon:charmander', JSON.stringify(b));
    assert.match(await refused('cobblemon_battle_turn', { action: 'move', move: 'hyperbeam' }), /There are: /);
    assert.match(await refused('cobblemon_battle_turn', { action: 'forfeit' }), /Use run/);
    await t.shot('cobblemon-battle');
    b = await done('cobblemon_battle_turn', { action: 'switch', slot: 2 });
    for (let i = 0; i < 8 && b.battle; i++) {
      if (b.battle.must_switch) b = await done('cobblemon_battle_turn', { action: 'switch', slot: b.battle.can_switch_to[0].slot });
      else b = await done('cobblemon_battle_turn', { action: 'move', move: b.battle.yours[0].species.endsWith('blastoise') ? 'water gun' : b.battle.moves[0].move });
    }
    assert(!b.battle && b.log.some(l => /fainted/.test(l)), JSON.stringify(b));
    assert.equal((await t.call('get_state', {})).open_screen ?? null, null);
  });
  await t.step('cobblemon: runs from a battle', async () => {
    const { x, z } = await t.arena(2000, 0, { size: 14 });
    await t.cmd('healpokemon');
    const foe = await wild(x + 4, z + 5, 'rattata level=3');
    await done('cobblemon_start_battle', { entity_id: foe.entity_id, slot: 2 });
    let b;
    for (let i = 0; i < 6; i++) if (!(b = await done('cobblemon_battle_turn', { action: 'run' })).battle) break;
    assert(!b.battle, JSON.stringify(b));
  });
  await t.step('cobblemon: catches Pokémon by throwing balls, in and out of battle', async () => {
    const { x, z } = await t.arena(2000, 0, { size: 14 });
    let foe = await wild(x + 6, z + 8, 'pidgey level=5');
    assert.match(await refused('cobblemon_catch', { entity_id: foe.entity_id }), /no such ball/);
    await t.cmd('give @s cobblemon:master_ball 4', 'give @s cobblemon:poke_ball 16', 'healpokemon');
    const free = await done('cobblemon_catch', { entity_id: foe.entity_id, ball: 'cobblemon:master_ball' });
    assert(free.balls_thrown <= 2, JSON.stringify(free));
    await until(async () => (await status()).party.some(p => p.species === 'cobblemon:pidgey'), { what: 'the pidgey is in the party' });
    foe = await wild(x + 3, z + 7, 'magikarp level=30');
    await done('cobblemon_start_battle', { entity_id: foe.entity_id, slot: 2 });
    const caught = await done('cobblemon_catch', { max_throws: 16, ball: 'master_ball' });
    if (t.verbose) console.log('       ' + JSON.stringify(caught));
    await until(async () => (await status()).party.some(p => p.species === 'cobblemon:magikarp'), { what: 'the magikarp is in the party' });
    const s = await status();
    assert(!s.battle, JSON.stringify(s.battle));
    await t.shot('cobblemon-party');
  });
}
