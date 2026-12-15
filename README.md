<img src="src/main/resources/assets/replayed/icon.png" alt="Replayed icon" width="96" align="right">

# Replayed

**Watch how you died.** Replayed is a client-side Minecraft mod that keeps recording the last
seconds of gameplay. Every time you die, you can watch a replay of those seconds, whatever killed you:
mobs, other players, lava, fire, drowning, fall damage, the void, explosions, starvation,
suffocation, `/kill`, projectiles and everything else.

> Status: all six milestones of the first version are done. Next up are more loaders and
> Minecraft versions, see the [roadmap](#roadmap).

| Rewind intro | Replay at the moment of death | Settings |
|---|---|---|
| ![Rewind intro](docs/screenshots/rewind-intro.png) | ![Replay](docs/screenshots/replay.png) | ![Settings](docs/screenshots/settings.png) |

## Features

- **Always-on recording**: a ring buffer keeps the last 15 seconds (configurable) of the local
  player and all nearby players, mobs, projectiles, dropped items and primed TNT. Recording
  allocates nothing per tick once warm and keeps running across dimension changes.
- **Works for every death**: detection uses the server's death packet, which is sent for every
  player death, plus a health-based fallback. The final damage type and the responsible entity
  (attacker, projectile owner or nothing) are captured from the server's damage events.
- **Replay with real-looking entities**: recorded entities are rebuilt as client-only "ghost"
  entities: players with their real skins and armor, mobs with their variants, projectiles and items.
  Nothing is ever spawned on the server.
- **Four cameras**, switchable during the replay: first person (through the recorded eyes), chase
  (behind you), killer (over the shoulder of whatever killed you, looking at you; falls back to the
  chase camera when there is no killer) and orbit (circles the death location). All of them use a
  client-side camera entity; the player never moves.
- **Playback controls**: pause, restart, speed (0.25x, 0.5x, 1x, 2x), seeking and a timeline you
  can click and drag. The controls are hidden while the replay plays and fade in when you move
  the mouse, like in a video player.
- **Clean overlay**: optional cinematic bars, the vanilla death message and a small time display
  in the bottom right corner. Nothing else.
- **Animations**: an intro between the death and the replay (Rewind, Fade, Flash, Blink or none)
  and an outro that leads to the vanilla respawn screen (Fade, Flash, Blink or none), each with an
  adjustable length.
- **Death screen integration**: the replay starts automatically after death (`Automatic`): you see
  your death live, the replay follows right away, and the vanilla respawn screen only comes after
  it. Or the respawn screen offers a "Rewatch Death" button (`Button`), or neither (`Off`). Esc
  skips to the outro, a second Esc leaves at once.
- **Never blocks respawning**: the replay always ends on the vanilla respawn screen.
- **Saving**: a Save button (or `K`) during the replay, or automatic saving of every death.
  Replays are stored as small gzip files in `.minecraft/replayed/`, named after date, world and
  cause of death, with a format version in the header for future compatibility.
- **Replay browser**: lists saved replays with their death message, world, length and date;
  play, rename and delete them or open the folder. Open it from the title screen (button left of
  "Singleplayer"), the settings, `/replayed browser` or a key you can bind.
- **Watch from the main menu**: every replay stores the blocks around the death. From the main
  menu, a replay opens in a temporary world with those surroundings rebuilt; afterwards the world
  is deleted again and never shows up in your world list. In a world, saved replays play right
  where they were recorded.
- **Works with servers that move you after death**: if the server respawns or teleports you
  away, the replay is saved instead of being shown in an empty, unloaded area, and you can watch
  it from the main menu.
- **Robust**: errors inside the mod are logged and end the replay cleanly instead of crashing the
  game or disconnecting you; very crowded scenes (mob farms, item piles) are limited to the 256
  nearest entities per tick, plus whatever hurt you.
- **Settings screen** with all options, available through [Mod Menu](https://modrinth.com/mod/modmenu)
  or `/replayed config`. Stored in `config/replayed.json`.
- **Client only**: works in singleplayer and on any server, no server-side mod needed.

### Keys during a replay

All keys can be changed in Options > Controls > Key Binds under "Replayed".

| Key          | Action                         |
|--------------|--------------------------------|
| `Space`      | Pause / resume                 |
| `←` / `→`    | Slower / faster                |
| `J` / `L`    | One second back / forward      |
| `R`          | Restart                        |
| `C`          | Next camera                    |
| `K`          | Save the replay                |
| `Esc`        | Skip to the outro, again to leave |

### Commands

| Command            | Description                                         |
|--------------------|-----------------------------------------------------|
| `/replayed play`   | Watch the replay of your most recent death again    |
| `/replayed stop`   | Stop the replay that is playing                     |
| `/replayed config` | Open the settings                                   |
| `/replayed browser`| Open the saved replays                              |
| `/replayed buffer` | Debug information about the recording buffer        |

## Requirements

- Minecraft 1.21.11
- [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer
- [Fabric API](https://modrinth.com/mod/fabric-api)
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu) for the settings button

## Roadmap

1. ~~Project setup, core/platform split, ring buffer recording~~
2. ~~Death detection for all causes, playback with ghost entities, chase camera~~
3. ~~All camera modes (first person, chase, killer, orbit) and playback controls
   (pause, speed, restart, scrubbing)~~
4. ~~Death screen integration (`AUTO` / `BUTTON` / `OFF`)~~, intro and outro animations
5. ~~Saving replays to disk and a replay browser~~
6. ~~JSON config and Mod Menu integration, polish~~

Later: NeoForge and Forge ports and more Minecraft versions (1.20.x, other 1.21.x, 26.x).

## Known limitations

- The world around the death is shown as it is now, not as it was: blocks that changed during the
  last seconds (an explosion crater, placed or broken blocks) already look changed in the replay.
- Static entities such as paintings, item frames, boats and minecarts are not recorded; they stay
  visible as part of the live world. Falling blocks are not recorded either.
- In a world, saved replays play at their recorded coordinates and only where that place is
  loaded. From the main menu they play with their recorded surroundings, which cover up to
  64 × 64 × 64 blocks around the death and do not include block contents such as chest items or
  sign text.
- With the `doImmediateRespawn` game rule there is no death screen, so the replay does not start by
  itself; use `/replayed play` or the replay browser.

## Building

Fabric Loom requires **Java 25** to run Gradle (the mod itself targets Java 21).

```bash
./gradlew build
```

The mod jar is written to `build/libs/`. In-game tests that die in several ways and check that a
replay starts every time can be run with `./gradlew runClientGameTest` (needs a display or `xvfb-run`).

## Project structure

The code is split so that most of it can be shared with future loaders and Minecraft versions:

```
com.fernsehheft.replayed
├── core                  loader-independent, no Minecraft or Fabric imports
│   ├── data              frame structures (TickFrame, EntityInfo, StringPool)
│   ├── record            ring buffer and the recording state machine
│   ├── replay            immutable Replay, metadata, format constants
│   ├── death             death info and cause classification
│   ├── playback          timeline, frame interpolation, intro/outro sequence
│   ├── storage           replay file format (gzip) and the replay folder
│   ├── camera            camera modes and camera math
│   └── config            settings model
└── platform.fabric       everything that touches Fabric or Minecraft
    ├── record            copies the client world into frames
    ├── death             death and damage tracking
    ├── playback          ghost entities, replay session, camera entity
    ├── screen            replay overlay, transitions, settings, replay browser
    ├── storage           background saving
    ├── theater           temporary world for watching replays from the main menu
    ├── config            JSON config file
    ├── compat            Mod Menu integration
    ├── input             rebindable replay keys
    ├── command           /replayed
    └── mixin             packet hooks, rendering and skin hooks
```

## Releases

Releases are built by GitHub Actions. Raising `mod_version` in `gradle.properties` (it is copied
into `fabric.mod.json` at build time) and pushing to `main` creates a GitHub release with the jar.
Uploading to Modrinth is optional, see `.github/workflows/release.yml` for the required variable and secret.

## License

[MIT](LICENSE)
