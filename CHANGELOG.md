# Changelog

## 0.2.0

- The mod is now called EnderMCP. Its settings are in `config/endermcp`.
- Many more Minecraft versions, from 1.20 on. See [Versions](README.md#versions).
- Tools for other mods: Baritone, Applied Energistics 2, Create and its add-ons, Litematica, Cobblemon, Xaero's Minimap and
  World Map, Axiom and JEI. Which Minecraft versions have them depends on the mod. VeinMiner and Estrogen work with the
  general tools. See [Other mods](docs/mods/README.md).
- Fair mining: ask for mining without x-ray, or set `fairMining` in the config file. The AI then searches by digging and only
  takes ore that has come into view.
- `build` puts up whole structures from a plan, `place_block` can choose directions and other properties, and `break_block`
  removes single blocks.
- `get_area` shows all blocks of a box at once, or the height of the ground.
- Whole veins and trees that a mod breaks at once are counted and collected.
- `get_inventory` and other lists also tell what is special about an item, such as the recipe on a pattern or a potion's effect.
- Other mods can offer longer tasks, hints for the AI, and keys that only the player may press.

## 0.1.0

- First version, for Minecraft 1.21.1 on Fabric, Quilt, NeoForge and Forge.
