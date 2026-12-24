# Other mods

What the AI can do with popular mods, as long as they are installed. It learns about them by itself: say what you want, such as
"have my ME system craft 64 logic processors", and it looks for the right tools.

| Mod | On 1.21.1 | On other versions | Page |
| --- | --- | --- | --- |
| Baritone | Fabric, NeoForge, Forge | 1.20.1 to 26.3, see its page | [baritone.md](baritone.md) |
| Applied Energistics 2 | NeoForge | 1.20.1: Fabric, Forge. 26.1.2, 26.2, 26.3, 26.4.1: NeoForge | [ae2.md](ae2.md) |
| Create and its add-ons | NeoForge | 1.20.1: Fabric, Forge (add-ons not tried) | [create.md](create.md) |
| Litematica | Fabric | 1.20.1 and all from the list below: Fabric | [litematica.md](litematica.md) |
| Cobblemon | Fabric, NeoForge | 1.20.1: no tools yet | [cobblemon.md](cobblemon.md) |
| Xaero's Minimap and World Map | Fabric, NeoForge | 1.20.1: Fabric, Forge. All from the list below: Fabric. 26.4.1 also NeoForge, Forge | [xaero.md](xaero.md) |
| VeinMiner | Fabric, NeoForge | not tried | [veinminer.md](veinminer.md) |
| Estrogen | Fabric, NeoForge | not tried | [estrogen.md](estrogen.md) |
| Axiom | Fabric | 1.20.1 and all from the list below: Fabric | [axiom.md](axiom.md) |
| JEI | Fabric, NeoForge, Forge | 1.21.4, 1.21.5, 1.21.8: NeoForge. 1.21.10, 1.21.11, 26.1.2, 26.2, 26.3, 26.4.1: Fabric | [Tools](../../README.md) |

The table says where the tools were seen to work in the game. The list: 1.21.3, 1.21.4, 1.21.5, 1.21.8, 1.21.10, 1.21.11, 26.1.2, 26.2, 26.3
and 26.4.1. The jars have the tools for every loader that the mod exists for, also where only one was played: Xaero's Minimap on NeoForge and
Forge, JEI on the other of Fabric and NeoForge. Neighbouring versions that share a jar, such as 1.21.7 and 1.21.8, were not tried with these mods.

- Xaero's Minimap 26.6.6 itself crashes with NeoForge 26.4.1.4 and later. It was tested with 26.4.1.3.
- JEI for 1.21.4 to 26.2 can't tell what its recipe screen shows. The AI finds the same recipes with `jei_find_recipes`.
- Axiom on 26.3 and 26.4.1: that `axiom_edit` refuses to work while the player has the editor open could not be tested there.
- Create, Cobblemon and Estrogen have no version after 1.21.1.

Versions tried on 1.20.1: Baritone 1.10.5, Applied Energistics 2 15.4.12, Create 6.0.8 (on Fabric Create Fabric 6.0.8.1), Litematica 0.15.4,
Minimap 26.6.0 with World Map 1.47.0, Axiom 6.2.1. Quilt takes the Fabric jar, and these mods were not tried on it. There are
no JEI tools on 1.20.1: the API of JEI 15 can't tell what its screens show.

Everything happens by normal play: the player walks there, needs the items, and clicks. Only Axiom is different: it edits at
once and from a distance, so its tools need creative mode. `End` stops it.
