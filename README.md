# Replayed

**Watch how you died.** Replayed is a client-side Minecraft mod that keeps recording the last
seconds of gameplay. Every time you die, you can watch a replay of those seconds, whatever killed you:
mobs, other players, lava, fire, drowning, fall damage, the void, explosions, starvation,
suffocation, `/kill`, projectiles and everything else.

> Status: early development (v0.1). Milestones 1 and 2 (recording, death detection, playback with
> a chase camera) are done. See the [roadmap](#roadmap).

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
- **Detached camera**: the replay is watched through a client-side camera entity; the player never moves.
- **Death message** on screen during the replay, plus a timeline with a death marker.
- **Never blocks respawning**: closing the replay always returns to the vanilla respawn screen.
- **Client only**: works in singleplayer and on any server, no server-side mod needed.

### Commands

| Command            | Description                                         |
|--------------------|-----------------------------------------------------|
| `/replayed play`   | Watch the replay of your most recent death again    |
| `/replayed stop`   | Stop the replay that is playing                     |
| `/replayed buffer` | Debug information about the recording buffer        |

## Requirements

- Minecraft 1.21.11
- [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer
- [Fabric API](https://modrinth.com/mod/fabric-api)

## Roadmap

1. ~~Project setup, core/platform split, ring buffer recording~~
2. ~~Death detection for all causes, playback with ghost entities, chase camera~~
3. All camera modes (first person, chase, killer, orbit) and playback controls
   (pause, speed, restart, scrubbing)
4. Death screen integration (`AUTO` / `BUTTON` / `OFF`)
5. Saving replays to disk and a replay browser
6. JSON config and Mod Menu integration, polish

Later: NeoForge and Forge ports and more Minecraft versions (1.20.x, other 1.21.x, 26.x).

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
│   ├── replay            immutable Replay, metadata, file format constants
│   ├── death             death info and cause classification
│   ├── playback          timeline and frame interpolation
│   ├── camera            camera modes and camera math
│   └── config            settings model
└── platform.fabric       everything that touches Fabric or Minecraft
    ├── record            copies the client world into frames
    ├── death             death and damage tracking
    ├── playback          ghost entities, replay session, camera entity
    ├── screen            replay overlay
    ├── command           /replayed
    └── mixin             packet hooks, rendering and skin hooks
```

## Releases

Releases are built by GitHub Actions. Raising `mod_version` in `gradle.properties` (it is copied
into `fabric.mod.json` at build time) and pushing to `main` creates a GitHub release with the jar.
Uploading to Modrinth is optional, see `.github/workflows/release.yml` for the required variable and secret.

## License

[MIT](LICENSE)
