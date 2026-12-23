# Axiom

Loader: Fabric. The tools use the interface that Axiom offers to other mods (AxiomClientAPI), nothing else of it.

- `axiom_edit` fills, clears or replaces boxes of blocks at once, or places a whole plan of them: up to 50000 blocks, also
  hollow boxes (`walls`, `shell`) and blocks with properties. `replace` limits it to some kinds of blocks.
- `axiom_undo` takes the last edits back, up to 20 of them until the world is left. Blocks that were changed since then stay.

Limits, on purpose:

- Only in creative mode, and like all tools only in singleplayer or on servers that the player has allowed in the config.
- Only in loaded chunks. If one part is not loaded, nothing is changed.
- Blocks with contents, such as chests, are never replaced, because undo could not bring back what was in them.
- After an edit the tool looks at the world, and says so if the server did not accept it.

Axiom's editor is not controlled by the AI. While it is open the player can't walk or place blocks, and the game mode is
spectator. The AI can't open or close it: `press_key` refuses right shift. If the player has put the editor on another key, the
game mode, time and teleport changes that Axiom sends without a command are still stopped when the AI's input caused them.

On a server without Axiom nothing is changed, and the tool reports that. Axiom asks its own website whether the player has a
commercial licence. The tools worked with an offline test account without one. Whether somebody needs such a licence is
between them and Axiom.

Tested on Fabric with Axiom 6.2.1 (`tests/suites/axiom.mjs`), in singleplayer, together with walking, placing, breaking and
screens before and after the editor was open. By hand: a guest with Axiom in a LAN world without it. Not tested: a server
that has Axiom.
