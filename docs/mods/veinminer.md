# VeinMiner

The mod with the ID `veinminer` (by Miraculixx). It works on the server, so it can also be active on a server without the
player having it. Loaders: Fabric, NeoForge.

There are no tools of its own, because it changes what the normal ones do:

- `mine` and `break_block` see which connected blocks vanish together with the one that was broken. They count them, wait
  until the vein is done, pick up all drops and don't go for blocks that are gone already.
- `mine` stops as soon as it has the wanted number. A vein goes as a whole, so it can be more. The result says so.
- `mine` has the parameter `sneak`, for servers where only sneaking players break whole veins, or only those who don't.
- A hint tells the AI all of this, and that the player's client add-on (`veinminer_client`) wants a key held instead.

This doesn't depend on the mod: it also works with others that break connected blocks, as long as the server does it.

With the mod's own settings, all ores that touch each other go at once, also different ones, with a fitting pickaxe and
without sneaking. Afterwards there is a pause of a second.

Tested on Fabric and NeoForge with VeinMiner 2.14.1 (`tests/suites/veinminer.mjs`). Not tested: the client add-on, and the
version of VeinMiner that is a datapack.
