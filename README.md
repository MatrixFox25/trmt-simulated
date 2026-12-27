# TRMT: Simulated

A NeoForge 1.21.1 mod that connects [The Roads More Travelled](https://github.com/milkucha/trmt) (TRMT) with
[Create Aeronautics](https://modrinth.com/mod/create-aeronautics) / [Sable](https://modrinth.com/mod/sable).
Tires on moving vehicles wear the ground like footsteps do, so routes you drive often turn into tracks. Dragged
hulls and hard crashes leave their marks too.

## Requirements

| Mod | Version |
| --- | --- |
| NeoForge | 21.1.228 or newer (Minecraft 1.21.1) |
| The Roads More Travelled | 0.6.x |
| Create Aeronautics | 1.3.0 or newer |
| Sable | 2.x |
| Create | as required by Create Aeronautics |

Tested with TRMT 0.6, Create Aeronautics 1.3.3, Sable 2.0.7 and Create 6.0.10.

## How it works

### Tires

- Each tire on a wheel mount wears the block column it rolls into, once per pass. Anything Aeronautics accepts
  as a tire counts. Tires are at most one block wide, so a car leaves two one-block ruts.
- Wear depends on the number of passes, not on speed. Parked and airborne vehicles wear nothing, and neither
  does driving on another vehicle.

### Scraping and impacts

- Any simulated object that slides over the ground wears it, by the distance slid and by how hard it presses down. An
  airship that only brushes the ground hardly marks it, and something that rolls does not scrape.
- An object that hits the ground at 6 blocks per second or more (a fall of about two blocks) wears the blocks below
  it at once, more so the faster it is. Constant pressure is not an impact.
- Both use the contacts Sable already works out for its impact sounds, with fixed limits on the work per tick. The marks
  of very large objects are therefore patchy, and with many objects on uneven ground at once some marks can be missing.
- They depend on Sable's internals. If a Sable update breaks that, the log has a warning and only tires leave tracks.

### Shared with TRMT

- TRMT itself wears the grass, dirt, sand, snow, leaves and plants, as if they had been stepped on. Everything adds
  up, and tracks recover over time like any TRMT path.

## Configuration

`config/trmt_simulated-common.toml`:

| Setting | Default | Meaning |
| --- | --- | --- |
| `tires.enabled` | `true` | Turns tire wear on or off. |
| `tires.erosionMultiplier` | `1.0` | Wear per tire and block, relative to one player footstep. Raise it for faster tracks. |
| `tires.sideSpread` | `0.0` | Share of the wear given to the blocks beside the tire. `0` keeps two clear ruts; TRMT uses `0.5` for footsteps. |
| `scraping.enabled` | `true` | Turns wear from sliding objects on or off. |
| `scraping.erosionMultiplier` | `1.0` | Wear per block of distance slid over a ground block, relative to one player footstep. |
| `impacts.enabled` | `true` | Turns wear from hard hits on or off. |
| `impacts.erosionMultiplier` | `4.0` | Wear on each block hit at `minSpeed`, relative to one player footstep. Faster hits wear up to five times as much. |
| `impacts.minSpeed` | `6.0` | Slowest impact that wears the ground, in blocks per second. |

Which blocks erode, their thresholds and their recovery times are set in TRMT's `config/trmt.json`.
`erosionMultipliers.player` there also scales all wear from this mod.

With default settings a two-axle car needs about 2-4 passes for the first visible stage on grass.

## Building

```bash
./gradlew build
```

The jar ends up in `build/libs`. `./gradlew runClient` starts the game with all required mods, and
`./gradlew runGameTestServer` drives, drags and drops real objects on a headless server.

## License

[All Rights Reserved](LICENSE). Versions before 0.3.0 were released under CC BY-NC 4.0.

This mod contains no code or assets from TRMT, Sable or Create Aeronautics. They are separate mods with their own licenses.
