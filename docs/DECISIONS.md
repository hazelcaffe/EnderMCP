# Decisions

Significant choices, why they were made, and what was checked. Newest sections go at the bottom.

## Build

### Versions (checked 2026-12-23)

| Thing | Version | Why |
| --- | --- | --- |
| Gradle | 9.9.4 | Loom 1.20 needs 9.9 or later. Gradle runs on Java 25 and fetches it if there is none |
| Fabric Loom | 1.20.2, plugin `net.fabricmc.fabric-loom-remap` | The first line that can read Minecraft 26.4.1. It needs Java 25 to run Gradle |
| ModDevGradle | 2.0.151 | NeoForge's current plugin. Also gives `common` a plain, loader-free Minecraft |
| ForgeGradle | 7.0.42 | What the official Forge 1.21.1 starter kit uses. ForgeGradle 6 doesn't support Gradle 9 |
| Fabric Loader / API | 0.20.1 / 0.116.19+1.21.1 | Latest for 1.21.1 |
| NeoForge | 21.1.268 | Latest for 1.21.1 |
| Forge | 52.1.22 | Latest and recommended for 1.21.1 |

### One set of sources for all Minecraft versions

The sources are plain Java for 1.21.1. Other versions compile a copy that is changed by rename tables, replaced files and a few
`//#if` blocks (`docs/PORTING.md`). A branch or module per version would need every fix many times. Existing preprocessors
such as Stonecutter want to rewrite the sources in place or bring their own project layout, and this one is small enough to own.

### Java 21 code on older Java

JvmDowngrader rewrites the class files for Minecraft versions on an older Java, so the sources can keep records and pattern
matching. Its replacements for library methods are under the LGPL, so ours are used instead and the jar stays MIT.

### Loader modules compile the common sources

`common` is compiled on its own against plain Minecraft, so a loader class can't slip in, and that is
where the unit tests run. Each loader module then compiles the same sources again against its own patched
Minecraft. The jars need no Architectury API and no nested jars.

### The name EnderMCP

The project was called mc-mcp, with the mod ID `mcmcp`, until 23 December 2026. The owner renamed it before anything was
published, so the mod ID, packages, jars, settings folder and repo changed too, and nothing reads the old settings.

### Package `io.github.hazelcaffe.endermcp`

The brief said `hazelcaffle`, but the GitHub account is `hazelcaffe`. Everything was renamed before the first push, because
a new package name later would break the adapters of other mods.

### Java 25 only for running the build

Loom and ForgeGradle's setup tools run on Java 25. Gradle picks an installed one or downloads it for the build only
(foojay resolver). The mod itself is compiled for, tested on and run with Java 21.

### The example mod is a Gradle project of its own

`example/` holds the code shown in [ADAPTERS.md](ADAPTERS.md). Every build compiles it, a unit test compares it with
the document, and the in-game tests use it. So the documented example can't go stale.

### Mixins and accessors instead of access wideners

Fabric, NeoForge and Forge each have a different file format for widening access. Mixin accessors work the
same on all of them, so there is one mechanism to maintain, in `common/.../mixin`.

## MCP server

### Protocol versions

The current specification is **2026-07-28**. It removed the `initialize` handshake and sessions: every
request carries its own version and capabilities. Many clients still speak the older protocol, so the
server handles both on the same endpoint, which the specification calls "dual-era":

- `2026-07-28`: stateless, with `server/discover`, the required `Mcp-Method` / `Mcp-Name` headers, and
  header-to-body validation.
- `2025-11-25` and `2025-06-18`: the `initialize` handshake. Session IDs are optional in those versions, and
  this server doesn't issue any.

`2025-03-26` is not offered because it requires JSON-RPC batches, which later versions removed.

### Transport: the JDK's HTTP server and Minecraft's Gson

No libraries are shaded. `jdk.httpserver` was confirmed in the manifests of the Java 21 runtime that the
official launcher downloads (`java-runtime-delta`, on Windows, Linux and macOS arm64).

### Plain JSON responses, no streams

The specification lets a server answer any request with a single JSON object. Long actions return a task ID
after a short wait, so nothing needs a stream. The tool list is fixed once the game has started, so
`listChanged` isn't advertised and `subscriptions/listen` isn't needed.

### Every result is JSON text

Field names that end in `_untrusted` hold text that players, servers or map makers wrote. The rule is stated once in the
server instructions and repeated in the descriptions of the tools that return such text.

## Threads and tasks

### One queue, one runner

HTTP threads never touch the game. They queue work for the client thread and wait on a future with a timeout. Long
searches (blocks, recipes, paths) run in slices of a few milliseconds per tick.

`PlayerControl` runs at most one task, once per tick. It knows the game only through a small interface, so its rules
(death, world change, open screens, low health, cleaning up) have unit tests.

### Inputs are asked for again on every tick

`Controls` is wiped at the start of each tick and a task has to ask again for each key it wants to hold. A task that ends,
fails or is cancelled can't leave a key pressed, because nothing has to be released. The game's own key bindings are not
touched: mixins read `Controls` where Minecraft reads the keys. That also works without window focus.

### Actions go through Minecraft's own click path

Attacks and item use call the same methods as a mouse click, after Minecraft's own crosshair test. Reach, line of sight,
tool speed and cooldowns are therefore the game's, not ours.

## Movement

### What the pathfinder may dig

Only with `allow_dig`, and only what looks natural. It never breaks blocks people build with, blocks with contents or
redstone, or anything next to water or lava. `mine` breaks exactly the kinds it was asked for, but leaves blocks next to
lava alone.

### Vein miners

There is no adapter for them. `Vein` watches which connected blocks vanish after one was broken, so any vein miner that works
on the server should be counted right, and so are plants that fall when their lower part goes.

### Axiom

Only its public API, only in creative mode, and with our own undo, because the API has none. Blocks with contents are left
alone, because undo couldn't bring the contents back. Axiom's editor switches to spectator with a packet of its own instead of a
command. `press_key` refuses its key (`reserveKey` in the adapter API). For players who have moved that key, `AiScope` also stops the
packet, and those for the time, world settings and teleports, when the AI's input caused them.

### Fair mining

`mine` with `fair` never asks where ore is. `Sighting` remembers the wanted blocks that have had a free line to the player's
eyes, up to 24 blocks away and in any direction, since a player can turn around. `Prospect` says where to dig while nothing is
in sight: a square staircase to a good height for the ore, then lanes of 40 blocks, each 4 blocks
from the last. One column between two lanes stays unseen, but most veins are wider than that, and closer lanes would find
less per dug block. The heights come from the ore distribution of Minecraft 1.18 and later, with a second
table for worlds that end at 0. For ore of other mods, the AI passes `fair_height`. `fairMining` in the config makes it the
only way, because only the user can change that file. The path search still knows about hidden lava and water: dying is not
what anyone means by fair.

### Where `mine` stands

Breaking needs ground under the feet: floating or on a ladder it is five times slower, and once it kept a task busy forever.
With the head under water it is five times slower too, so such a spot costs 60 ticks extra in the path search. A dry spot
nearby wins, but clay on the ground of a lake can still be mined. The player comes up for air in time, and a block that takes
longer than one breath is given up.

### Climbing up by pillaring, but no bridges

`allow_pillar` places dirt or cobblestone below the feet. Building bridges over gaps was left out: it is slow to do safely
and a mistake drops the player. This is listed as a limitation in the README.

### Tests in natural terrain

Most in-game tests build their own area in a superflat world, so they are quick and exact. That hid problems with water and
slopes, so the `nature` suite plays a normal world with a fixed seed from an empty inventory to an iron bucket.

### Baritone is optional and called by reflection

It is LGPL and not every build exposes its API, so EnderMCP neither contains nor compiles against it. It is off until
`useBaritone` is set. If it stops short or can't be used, the built-in pathfinder takes over, and Baritone's settings are
put back afterwards. Only its "api" build works, because the normal one has renamed classes.

## Playing

- **Crafting** lays the ingredients out by clicking slots. The recipe book would need the recipe to be unlocked.
- **Inventory clicks** for equipping, dropping and 2x2 crafting use the player's own menu without opening the screen, as
  the hotbar keys do.
- **Fuel** comes from a short list of ordinary fuels, unless one is named. Otherwise a furnace might eat a wooden tool.
- **Attack** never picks players, tamed animals or named mobs by itself. Those need their `entity_id`.
- **Eating** skips food with side effects and golden apples unless it is named.

## Screens

### One coordinate system

`screenshot`, `read_screen` and `click_at` all use the pixels of the screenshot image. Its size depends only on the
window and the config, not on the GUI scale. `click_at` is refused if the screen or the window size changed since the AI
last looked, so it can't hit something else.

### Reading text from any screen

For one frame, all text that goes through Minecraft's font is recorded with its position. This finds text in hand-drawn
screens too. The recording starts and stops in `GameRenderer`, not in `Screen`, because some mods (Mekanism, for example)
replace the method that draws a screen.

### AI clicks enter where real ones do

They go in through Minecraft's mouse and keyboard handlers, so mods that listen there see them. The computer's own
pointer isn't moved. When the player touches the mouse, the game sees the player's pointer again, so a click can't land
where the AI pointed last.

## Safety

### Allowlist, not blocklist

A command runs without asking only if it matches a pattern word by word. `/execute run ...` never does. The exact text
that is checked is also what the prompt shows and what is sent.

### AiScope: what a click may not cause

While an AI click, key press or task step is being handled, commands, chat, command block edits, links and the clipboard
are blocked at the point where they would leave the game. Without this, a link in a book or a button of some mod could
run a command that nobody approved.

### Screens that belong to the player

The chat, settings, command blocks, reports, link warnings and EnderMCP's own prompt take no AI input. Outside of a world
the AI can't act at all. So it can't rebind the panic key, approve its own command, delete a world or join a server.

### The panic key works everywhere

It is checked before screens see the key, and it also works while the AI holds a key or a text field has the focus. No
tool can press it or the resume key.

### Servers are allowed by the address the game connects to

It is compared with host and port, without wildcards. If a server hands the player on to another one, that
address must be allowed as well.

## Adapters

- Tool names start with the mod's ID, so mods can't replace each other's tools or ours.
- Handlers run on the client thread inside AiScope. Everything they throw is caught, including `StackOverflowError` and
  `LinkageError`.
- An adapter whose registration fails is left out as a whole, so half an adapter never shows up.
- The tool list is fixed at the first client tick, since clients cache it.
- **JEI** was chosen as the real adapter. It is on every loader, and it knows the recipes of machines from almost any mod,
  which helps more than an adapter for one machine mod.

### Adapters for popular mods are in `compat/`

- Each is a folder of sources that is compiled into a loader's jar only if the mod exists for that loader and Minecraft
  version. `compat/adapters.json` names the mods, `tests/mods.lock.json` pins their versions, so the build and the tests
  use the same ones.
- The mods come from Modrinth's Maven and are compile-only. Nothing of them is in this repository or in our jars, whatever
  their licence. `BuiltInAdapters` loads an adapter by name only when its mod is there.
- An adapter does what a player could do: it clicks slots, value boxes and blocks through the normal paths. Where a mod's own
  screen or key sends a packet, the adapter calls the mod's code for it, with the mod's own checks for distance and view.
- Mods whose knowledge is in a guide or in ponder scenes get a `_guide` tool, because the AI's own knowledge of them is often
  for another version.

### One hint per mod, not one long manual

Claude Code cuts server instructions and tool descriptions at 2 KB. So each adapter gives one sentence there, and the rest is
in the results of its tools: what to do next, and what went wrong.

## Building

### Blocks are placed by predicting the click

`place_block` with `properties` and `build` ask Minecraft's own placement code what a click from a spot would give, and search
for a spot and a point where it gives what is wanted. That also works for blocks of mods. The click waits one tick after
the last turn of the head, because the server uses the direction it heard of at the end of the tick.

### Climbing blocks go away again

`build` with `allow_pillar` may climb on dirt or cobblestone, and puts a helping block where there is nothing to place against.
It remembers these blocks and takes them away at the end, or sooner when the player is stuck on top of them.

### The website is a plain page made from the tested versions

`tools/site.mjs` fills `site/index.html` from `versions/tested.json`, and also writes the table in the README. So a version can't be offered
before it ran in the game. The page has no framework and works without JavaScript, then with the table alone. 26.1 and later link to
the GitHub release, older versions to the owner's file server, which the owner asked for. The workflow asks for every file first, and
one that isn't there yet shows as "soon" instead of a dead link.

## Testing

### The finished jars in real games

`tests/` installs each loader into `.mc-test`, starts the real client with an offline account and drives it through the
official MCP SDKs. The player's part (keys, mouse, losing focus) is played with window messages sent to that one window,
so the computer stays usable.

### Forge test worlds are opened by hand

On Forge 52 a world opened with `--quickPlaySingleplayer` has no loot modifiers, so blocks drop nothing. This was
reproduced without EnderMCP (`tests/forge-loot-check.mjs`). The tests click through the title screen instead, and the README
warns about it.
