import { mkdir, rm, writeFile } from 'node:fs/promises';
import path from 'node:path';
import * as n from './nbt.mjs';
import { MC, mcAtLeast, props, rule } from './versions.mjs';

const layer = (block, height) => n.compound({ block: n.str(block), height: n.int(height) });

/** Writes a new survival world with cheats, without monsters: superflat with the surface at y = -60, or natural if a seed is given. */
export async function createWorld(instanceDir, { name = 'endermcp-test', seed } = {}) {
  const dir = path.join(instanceDir, 'saves', name);
  await rm(dir, { recursive: true, force: true });
  await mkdir(dir, { recursive: true });
  const noise = (settings, preset) => n.compound({
    type: n.str('minecraft:noise'), settings: n.str(settings),
    biome_source: n.compound({ type: n.str('minecraft:multi_noise'), preset: n.str(preset) }),
  });
  const rules = {
    doDaylightCycle: 'false', doWeatherCycle: 'false', doMobSpawning: 'false', doTraderSpawning: 'false',
    doInsomnia: 'false', doPatrolSpawning: 'false', spawnRadius: '0', randomTickSpeed: '0', keepInventory: 'true',
  };
  // Spawn and game rules changed several times between 1.21.5 and 1.21.11. There the world is one of 1.21.4, and the game upgrades it.
  const version = n.int(mcAtLeast('1.21.5') && !mcAtLeast('26.1') ? 4189 : +props.data_version);
  const level = {
    DataVersion: version, version: n.int(19133), LevelName: n.str(name), GameType: n.int(0), allowCommands: n.byte(1),
    initialized: n.byte(seed === undefined ? 1 : 0), Time: n.long(0), LastPlayed: n.long(Date.now()),
    // NeoForge asks about "experimental settings" before it opens such a world, unless that was answered before.
    confirmedExperimentalSettings: n.byte(1),
    Version: n.compound({ Id: version, Name: n.str(MC), Series: n.str('main'), Snapshot: n.byte(0) }),
  };
  const settings = {
    seed: n.long(seed ?? 1), [mcAtLeast('26.1') ? 'generate_structures' : 'generate_features']: n.byte(0), bonus_chest: n.byte(0),
    dimensions: n.compound({
      'minecraft:overworld': n.compound({
        type: n.str('minecraft:overworld'),
        generator: seed !== undefined ? noise('minecraft:overworld', 'minecraft:overworld') : n.compound({
          type: n.str('minecraft:flat'),
          settings: n.compound({
            biome: n.str('minecraft:plains'), lakes: n.byte(0), features: n.byte(0),
            structure_overrides: n.list(8, []),
            layers: n.list(10, [layer('minecraft:bedrock', 1), layer('minecraft:dirt', 2), layer('minecraft:grass_block', 1)]),
          }),
        }),
      }),
      'minecraft:the_nether': n.compound({ type: n.str('minecraft:the_nether'), generator: noise('minecraft:nether', 'minecraft:nether') }),
      'minecraft:the_end': n.compound({
        type: n.str('minecraft:the_end'),
        generator: n.compound({ type: n.str('minecraft:noise'), settings: n.str('minecraft:end'), biome_source: n.compound({ type: n.str('minecraft:the_end') }) }),
      }),
    }),
  };
  // Since 26.1 most of it has its own file.
  if (mcAtLeast('26.1')) {
    Object.assign(level, {
      difficulty_settings: n.compound({ difficulty: n.str('normal'), hardcore: n.byte(0), locked: n.byte(0) }),
      spawn: n.compound({ dimension: n.str('minecraft:overworld'), pos: n.list(3, [n.int(0), n.int(-60), n.int(0)]), yaw: n.float(0), pitch: n.float(0) }),
    });
    const data = path.join(dir, 'data', 'minecraft');
    await mkdir(data, { recursive: true });
    const save = (file, content) => writeFile(path.join(data, file + '.dat'), n.writeNbt(n.compound({ DataVersion: version, data: n.compound(content) })));
    await save('world_gen_settings', settings);
    await save('game_rules', Object.fromEntries(Object.entries(rules).map(([k, v]) => [rule(k), /^\d+$/.test(v) ? n.int(+v) : n.byte(v === 'true' ? 1 : 0)])));
    await save('world_clocks', { 'minecraft:overworld': n.compound({ total_ticks: n.long(1000) }) });
    await save('weather', { clear_weather_time: n.int(1000000), rain_time: n.int(0), thunder_time: n.int(0), raining: n.byte(0), thundering: n.byte(0) });
  } else {
    Object.assign(level, {
      Difficulty: n.byte(2), hardcore: n.byte(0), DayTime: n.long(1000),
      SpawnX: n.int(0), SpawnY: n.int(-60), SpawnZ: n.int(0), SpawnAngle: n.float(0),
      raining: n.byte(0), thundering: n.byte(0), clearWeatherTime: n.int(1000000),
      GameRules: n.compound(Object.fromEntries(Object.entries(rules).map(([k, v]) => [k, n.str(v)]))),
      WorldGenSettings: n.compound(settings),
    });
  }
  await writeFile(path.join(dir, 'level.dat'), n.writeNbt(n.compound({ Data: n.compound(level) })));
  return name;
}
