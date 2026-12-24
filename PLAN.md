# Plan

Milestones as checklists. A box is ticked only when the thing was built **and** run, not when it compiled.
"Tested on" always means the finished jar in a real game, started by `tests/`.

## 1. Foundation

- [x] Gradle projects for `common`, `fabric`, `neoforge`, `forge`; one command builds all (`gradlew buildAll`)
- [x] All loaders launch with an empty mod (Fabric, Quilt, NeoForge, Forge)
- [x] CI builds every loader, runs unit tests, uploads jars (its jars are identical to the tested ones)
- [x] First push to GitHub

## 2. Server

- [x] MCP protocol layer, both protocol generations, with unit tests
- [x] HTTP transport: loopback only, token, Origin and Host checks, size cap, with unit tests
- [x] Client-thread queue with timeouts
- [x] `get_status`, `get_inventory`
- [x] `run_command` with allowlist and on-screen approval
- [x] Panic key and HUD indicator
- [x] Verified with official MCP client SDKs, in game, on all four loaders

## 3. Seeing

- [x] See: `get_block`, `find_blocks`, `get_entities`, `look_at_target`, `get_recent_chat`, `screenshot`
- [x] Look up: `list_mods`, `search_registry`, `get_item_info`, `find_recipes`

## 4. Tasks and movement

- [x] Task system: one controller at a time, progress, final reasons, clean end on death, disconnect, dimension change
- [x] Pathfinder with unit tests: walk, jump, fall, swim, ladders, doors, hazards, optional dig and pillar
- [x] `goto`, `mine`, `collect_items`, `task_status`, `cancel_task`, `stop_everything`
- [x] Works while the window isn't focused
- [x] Optional Baritone backend (run on Fabric only)

## 5. Playing

- [x] Act: `follow`, `look_at`, `place_block`, `use_item`, `interact_block`, `interact_entity`, `attack`, `equip`, `drop_item`, `eat`, `craft`, `smelt`, `sleep`
- [x] Screens: `read_screen`, `click_slot`, `move_items`, `click_button`, `type_text`, `press_key`, `click_at`, `close_screen`
- [x] `send_chat`

## 6. Mod support

- [x] Adapter API with documentation and a compiling example
- [x] One real adapter: JEI, on Fabric, NeoForge and Forge
- [x] Content mod test: find, mine or place a modded block, read a modded screen

## 7. All loaders

- [x] Automated scenarios 1 to 8 (on all four loaders)
- [x] Natural world, from an empty inventory to an iron bucket, on all four loaders
- [x] Played by hand in Prism Launcher with Fabric, following the README
- [x] Smoke test on Fabric, Quilt, NeoForge, Forge
- [x] Screenshots checked by eye: HUD, approval prompt, click coordinates

## 8. Release

- [x] Skeptical review of the whole codebase, findings fixed
- [x] README, `docs/ADAPTERS.md`
- [x] Draft release `v0.1.0` with jars (publishing it is up to the owner)

## 9. Popular mods (asked for on 2026-12-23, first on 1.21.1)

The goal: the user tells Claude something like "use Baritone to dig a tunnel" or "make my AE2 network craft 64 processors",
and Claude finds the right tool and does it. Work happens on the branch `mods-and-versions`.

- [x] Adapter API: adapters can offer tasks and a short hint for the AI. Instructions and tool texts stay below 2 KB each,
  because Claude Code cuts them there
- [x] Baritone: run its commands (mine, build, farm, explore, follow, tunnel) as tasks. Fabric, NeoForge and Forge
- [x] AE2: search the network, take, put, autocraft, crafting status, device state, guide pages
- [x] Create: speed, stress and goggle text, value boxes, filters, contraptions, ponder text
- [x] Create: Estrogen: its items, machines and recipes work
- [x] Litematica: placements, materials, build them
- [x] Axiom: works next to EnderMCP, and the AI can edit with it
- [x] Xaero's Minimap and World Map: read and add waypoints, go to them
- [x] VeinMiner: `mine` counts right when whole veins break
- [x] Cobblemon: party, battles, catching
- [x] Fair mining (asked for on 2026-12-23): `mine` with `fair` and the setting `fairMining` search by digging, without x-ray.
  In a natural world it found 12 iron ore in 54 s from a cave, and 4 diamonds in about 4 minutes
- [x] Release workflow: a tag builds the jars and drafts a release
- [x] An AI that knows nothing of the mod repaired an AE2 network and set up autocrafting with the tools alone
- [x] The same with a Baritone job: 12 iron ore, back to the start, then a 6x6 hole. It worked, but took 254 `get_block` calls to check, so there is `get_area` now

Loaders on 1.21.1: AE2 and Create exist only for NeoForge, Axiom and Litematica only for Fabric.

## 10. Other Minecraft versions

- [x] One source tree for all versions, a build and CI per version
- [x] 1.21 to 1.21.11
- [x] 26.1 to 26.4.1
- [x] 1.20 to 1.20.6
- Older than 1.20 is not planned. The owner dropped it on 2026-12-23
- [x] Smoke test of every loader on every version that the README lists
- [x] The mods above on 1.20.1: AE2, Create, Litematica, Xaero's maps, Axiom. Cobblemon 1.5 and JEI 15 differ too much
- [x] Baritone on every version it has a release for, 1.20.1 to 26.3
- [x] The mods above on 26.x and 1.21.3 to 1.21.11: Litematica, Xaero's maps, Axiom, JEI, and AE2 from 26.1.2 on
- [x] Stop key, approvals and click protection with the jar of every version

## 11. Website (asked for on 2026-12-23)

- [x] The page and its download index: `site/`, made by `tools/site.mjs` from `versions/tested.json`, so a version appears once it passed
- [x] Deploy it with `.github/workflows/site.yml`. GitHub Pages needs the repo to be public first
- [x] 26.1 and newer link to GitHub releases, older ones to `https://dl.qwq.sh/u/endermcp_mod/<version>/<Minecraft version>/`. That is where
  `files/unlisted` of the owner's storage is public. `qwq.sh/u/` gives a 404
- [x] Mount that storage on Windows as a drive. `node tools/upload-old-versions.mjs` copies the jars there
- [x] Upload the jars of every older version. The file server caches files, so a replaced jar shows up late
- [x] Put the site on `ender.qwq.sh`. In this order, right after the repo is public, because a DNS record that points at GitHub
  before the site has the address lets any other GitHub user claim it:
  1. turn Pages on with GitHub Actions as the source, and run the Website workflow
  2. set the custom domain: `gh api -X PUT repos/hazelcaffe/endermcp/pages -f cname=ender.qwq.sh`
  3. at Cloudflare add `CNAME ender -> hazelcaffe.github.io`, DNS only, so that GitHub can make the certificate
     If no certificate comes, set `cname` to null and back again: GitHub only asks for one when the DNS record exists
  4. when the certificate is there, turn on "enforce HTTPS", and set the repo's homepage to the address
- [x] After the final checks and the release draft: make the repo public, as the owner asked. First check the whole history for
  tokens, personal details, Minecraft code and other mods' files. The release stays a draft until the owner publishes it

## Blocked or waiting

- Nothing at the moment.

## Not tested

- Claude Desktop itself. Its helper `mcp-remote` was tested with the official SDK.
- macOS, Linux, the official launcher, public servers, and a game with an online account.
- Multiplayer on anything but Fabric, the example adapter on NeoForge and Forge, and Baritone on Quilt.
- Mods on the versions that share a jar with another one, such as 1.21.7.
