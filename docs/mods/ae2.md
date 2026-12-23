# Applied Energistics 2

| Tool | What for |
| --- | --- |
| `ae2_guide` | Reads AE2's own guide: channels, energy, autocrafting, every device |
| `ae2_storage`, `ae2_take`, `ae2_put` | See what the network stores and can craft, take and store exact numbers |
| `ae2_craft`, `ae2_crafting` | Order something from the crafting CPUs, watch jobs, see which step waits for what, cancel |
| `ae2_encode_pattern` | Teach the network a recipe, for crafting or for machines |
| `ae2_place_part`, `ae2_use_part` | Build cables, buses, terminals and panels; open them, add upgrade cards, take them off |
| `ae2_set_filter` | Filters of buses, interfaces and level emitters |
| `ae2_network`, `ae2_inspect` | Find out what is wrong: no channel, no power, controller conflict, full cells, full cables, networks that are not connected and the gap between them |

The AI needs a terminal in reach of a walk, or a wireless one in the inventory. A network has no single place that knows all
of it, so `ae2_network` sees only the devices in loaded chunks around the player.

Try: "Why does my assembler wall stand still?", "Autocraft 16 pattern providers and put them on the west side of the room."
