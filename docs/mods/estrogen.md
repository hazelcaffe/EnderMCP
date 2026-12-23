# Estrogen

Loaders: Fabric, NeoForge. On NeoForge the separate mod Create: Estrogen (`createestrogen`) adds the centrifuge and more
machine recipes. It has no version for Fabric 1.21.1.

There are no tools of its own. The normal ones and those for Create do it, and a hint names what can't be guessed:

- `find_recipes` also takes fluids, such as `estrogen:liquid_estrogen`, and finds recipes of machines that make or use them.
- Pills: `eat` with the name. The effect is in `get_status`.
- Patches and thigh highs go into a Trinkets slot (Fabric) or Curios slot (NeoForge) of the inventory screen. An empty patch
  is filled at a full cauldron of Liquid Estrogen with `interact_block`.
- The dash: `press_key key.estrogen.dash` while the effect lasts. It is on X, like Minecraft's "Load Hotbar Activator". On
  Fabric only one of the two gets the key. `press_key` says so, and the player has to change one of them.
- Liquid Estrogen without Create: a sticky piston moves a cauldron of Filtrated Horse Urine back and forth.
- The centrifuge: `build` places it with its tanks. `create_inspect` shows the speed that it needs (256 RPM), from which
  side it takes rotation, and what is wrong. `create_kinetics` lists machines that turn too slowly.

The parts for Create work for machines of any add-on, because they come from Create's own block classes.

In survival a bucket doesn't fill a Create tank. The fluid lands next to it. `create_inspect` warns about this, and names the
item drain and the spout, which work.

Tested with Estrogen on Fabric, and with Create: Estrogen 2.0.0 on NeoForge (`tests/suites/estrogen.mjs`). Not tested: the
other items and the cosmetics of the mod.
