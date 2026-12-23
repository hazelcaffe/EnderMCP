import { mkdir, rm, writeFile } from 'node:fs/promises';
import path from 'node:path';
import * as n from './nbt.mjs';
import { MC, props } from './versions.mjs';

const layer = (block, height) => n.compound({ block: n.str(block), height: n.int(height) });

/** Writes a new survival world with cheats, without monsters: superflat with the surface at y = -60, or natural if a seed is given. */
export async function createWorld(instanceDir, { name = 'mcmcp-test', seed } = {}) {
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
  await writeFile(path.join(dir, 'level.dat'), n.writeNbt(n.compound({
    Data: n.compound({
      DataVersion: n.int(+props.data_version), version: n.int(19133), LevelName: n.str(name), GameType: n.int(0), allowCommands: n.byte(1),
      Difficulty: n.byte(2), hardcore: n.byte(0), initialized: n.byte(seed === undefined ? 1 : 0), Time: n.long(0), DayTime: n.long(1000), LastPlayed: n.long(Date.now()),
      SpawnX: n.int(0), SpawnY: n.int(-60), SpawnZ: n.int(0), SpawnAngle: n.float(0),
      raining: n.byte(0), thundering: n.byte(0), clearWeatherTime: n.int(1000000),
      Version: n.compound({ Id: n.int(+props.data_version), Name: n.str(MC), Series: n.str('main'), Snapshot: n.byte(0) }),
      GameRules: n.compound(Object.fromEntries(Object.entries(rules).map(([k, v]) => [k, n.str(v)]))),
      WorldGenSettings: n.compound({
        seed: n.long(seed ?? 1), generate_features: n.byte(0), bonus_chest: n.byte(0),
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
      }),
    }),
  })));
  return name;
}
