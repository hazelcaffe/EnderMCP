# Baritone

Install the **api** build of [Baritone](https://github.com/cabaletta/baritone/releases), whose file name starts with
`baritone-api`. The normal builds have renamed classes that other mods can't use.

- `baritone_run` runs one of Baritone's commands as a task, such as `mine 32 diamond_ore`, `tunnel 3 2 50`, `farm 40`, `explore`,
  `follow players` or `build house.schem`. The AI sees what Baritone answers, can wait for the end and can stop it.
- Set `useBaritone` in the config if the normal tools, such as `goto`, should walk with Baritone too.

Try: "Use Baritone to dig a 2 by 3 tunnel 40 blocks north."

## Which Baritone for which Minecraft

Only what was run in the game is listed. Each Baritone release is for the Minecraft versions it names on its release page.

| Minecraft | Baritone | Seen working on |
| --- | --- | --- |
| 1.20.1 | 1.10.5 | Fabric, Forge |
| 1.20.2 | 1.10.6 | Fabric |
| 1.20.4 | 1.10.7 | Fabric |
| 1.20.6 | 1.10.8 | Fabric |
| 1.21.1 | 1.11.3 | Fabric, NeoForge, Forge |
| 1.21.3 | 1.12.0 | Fabric |
| 1.21.4 | 1.13.1 | Fabric |
| 1.21.5 | 1.14.0 | Fabric |
| 1.21.8 | 1.15.0 | Fabric |
| 1.21.10 | 1.16.0 | Fabric |
| 1.21.11 | 1.17.0 | Fabric |
| 26.1.2 | 1.18.0 | Fabric |
| 26.2 | 1.19.0 | Fabric, NeoForge |
| 26.3 | 1.20.0 | Fabric |

There is no Baritone for Minecraft 26.4 yet. Other loaders, other patch versions and Quilt were not tried.

On versions other than 1.21.1 the run covered: mining, a tunnel, filling and clearing a selection, walking, cancelling,
the panic key and `goto` walking with Baritone. Building schematics, farming and exploring were not run there.

## Known limits

- **Fabric 1.20.1 to 1.20.4:** Baritone can't tell what blocks drop (Fabric API gets in its way), so it can't count what it
  mines. `mine 32 iron_ore` is refused there. Without a number it mines what it knows of, but does not go after dropped items.
- **Minecraft 1.21.4 and later:** Baritone has no setting `farmWaitForGrowth` any more. EnderMCP says so if it is asked for.
- **Minecraft 26.2 and 26.3:** closing the game takes about 15 seconds longer and ends with a crash report, because threads of
  Baritone keep running until Minecraft gives up on them. The world is saved before that. It happens without EnderMCP too (tried on 26.2).
