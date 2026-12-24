# Xaero's Minimap and World Map

Needs Xaero's Minimap for the waypoint tools. Xaero's World Map shows the same waypoints. Loaders: Fabric, NeoForge, Forge.

What the AI can do:

- `xaerominimap_waypoints` lists the saved places of this world or server, nearest first, with their dimension. Places in
  another dimension also show which spot of the current dimension corresponds to them (Nether and Overworld).
- "Go to my waypoint Home": it looks up the coordinates and calls `goto`.
- `xaerominimap_add_waypoint` marks a place, or where the player stands. The height can be left out, as in the mod itself.
- `xaerominimap_remove_waypoint` deletes one. If several have the name, it asks for the coordinates.
- The world map: `press_key` with the key of the map (m), then `read_screen`, `click_button` and `screenshot`.

Names of waypoints are untrusted text, because players can share waypoints in chat.

Not covered: waypoints that a server or another mod adds to the map, new waypoints in a dimension where the player is not,
and the Fair-play edition of the minimap, which has another mod ID.

Tested on Fabric and NeoForge with Minimap 26.6.0 and World Map 1.47.0 (`tests/suites/xaero.mjs`): all of the above in two
dimensions, the files that the mod saves, and walking after the map was open.
