# TRMT: Simulated

A NeoForge 1.21.1 mod that connects [The Roads More Travelled](https://github.com/milkucha/trmt) (TRMT) or
[TRMT: Reimagined](https://github.com/Xeptix/TRMTR) (TRMTR) with [Create Aeronautics](https://modrinth.com/mod/create-aeronautics) / [Sable](https://modrinth.com/mod/sable).
Tires on moving vehicles wear the ground like footsteps do, so routes you drive often turn into tracks. Dragged
hulls and hard crashes leave their marks too.

## Requirements

| Mod | Version |
| --- | --- |
| NeoForge | 21.1.228 or newer (Minecraft 1.21.1) |
| The Roads More Travelled **or** TRMT: Reimagined | 0.6.x or 1.x |
| Create Aeronautics | 1.3.0 or newer |
| Sable | 2.x |
| Create | as required by Create Aeronautics |

Tested with TRMT 0.6, TRMT: Reimagined 1.0.2, Create Aeronautics 1.3.3, Sable 2.0.7 and Create 6.0.10.

### Supported add-ons

All optional:

| Mod | Tested with | What leaves tracks |
| --- | --- | --- |
| [Create: Tracks](https://modrinth.com/mod/create-tracks) | 1.0.1 | Belts, where every wheel inside a belt counts as a tire, and wheel mounts whose wheel was moved. |
| [Create: Lift n' Load](https://modrinth.com/mod/create-lift-n-load) | 1.0c | Tires placed as blocks, on the ground only and not on walls or ceilings. |
| [Let it Walk!](https://www.curseforge.com/minecraft/mc-mods/let-it-walk) | 1.0.0 | Feet, by the rules for [scraping and impacts](#scraping-and-impacts). |

## How it works

### Tires

- Each tire on a wheel mount wears the block column it rolls into, once per pass. Anything Aeronautics accepts
  as a tire counts. Tires are at most one block wide, so a car leaves two one-block ruts.
- Wear depends on the number of passes, not on speed. Parked and airborne vehicles wear nothing, and neither
  does driving on another vehicle.
- Tires that slip wear the ground more, by the distance slipped: when they skid sideways, when they are braked with
  redstone, and when they are driven while the vehicle is stuck. Ordinary turns are not skids.
- Heavy vehicles wear the ground faster and light ones slower. What counts is the vehicle's mass per tire,
  including parts connected by bearings, so more tires spread the load. With default settings, four times the load wears twice as much.

### Scraping and impacts

- Any simulated object that slides over the ground wears it, by the distance slid and by how hard it presses down. An
  airship that only brushes the ground hardly marks it, and something that rolls does not scrape.
- An object that hits the ground at 6 blocks per second or more (a fall of about two blocks) wears the blocks below
  it at once, more so the faster it is. Constant pressure is not an impact.
- Both use the contacts Sable already works out for its impact sounds, with fixed limits on the work per tick. The marks
  of very large objects are therefore patchy, and with many objects on uneven ground at once some marks can be missing.
- They depend on Sable's internals. If a Sable update breaks that, the log has a warning and only tires leave tracks.

### Shared with TRMT and TRMT: Reimagined

- This mod only reports where there was a step. TRMT or TRMTR itself wears the ground, so everything adds up with
  footsteps, and tracks recover over time like any other path.
- **TRMT** wears grass, dirt, sand, snow, leaves and plants, and replaces them with its own blocks.
- **TRMTR** also wears gravel, cobblestone, stone and more, in many small steps that sink into ruts. Pinned
  ground and reinforcements hold against vehicles too. Its options for trampling plants and leaves
  (off by default) only apply to walkers. By default it removes a block that is worn all the way through; turn off
  `trampling.groundWearsAway` in its settings to keep busy roads from getting holes.
- Installing both is possible, but not recommended. Both then wear the ground, as they do under footsteps.

## Configuration

`config/trmt_simulated-common.toml`:

| Setting | Default | Meaning |
| --- | --- | --- |
| `tires.enabled` | `true` | Turns tire wear on or off. |
| `tires.erosionMultiplier` | `1.0` | Wear per tire and block, relative to one player footstep. Raise it for faster tracks. |
| `tires.sideSpread` | `0.0` | Share of the wear given to the blocks beside the tire. `0` keeps two clear ruts; TRMT uses `0.5` for footsteps. |
| `tires.slipMultiplier` | `1.0` | Additional wear per block of distance slipped, relative to `tires.erosionMultiplier`. `0` turns it off. |
| `tires.weightInfluence` | `0.5` | How much the load on a tire matters: `0` not at all, `1` in proportion. The effect stays between half and three times the wear at `normalLoad`. |
| `tires.normalLoad` | `20.0` | Mass per tire that wears the ground at the normal rate. In Sable most blocks have a mass of 1, wood 0.5, stone 2 and metal blocks 4. |
| `scraping.enabled` | `true` | Turns wear from sliding objects on or off. |
| `scraping.erosionMultiplier` | `1.0` | Wear per block of distance slid over a ground block, relative to one player footstep. |
| `impacts.enabled` | `true` | Turns wear from hard hits on or off. |
| `impacts.erosionMultiplier` | `4.0` | Wear on each block hit at `minSpeed`, relative to one player footstep. Faster hits wear up to five times as much. |
| `impacts.minSpeed` | `6.0` | Slowest impact that wears the ground, in blocks per second. |

Which blocks erode, their thresholds and their recovery times are set in TRMT's `config/trmt.json` or TRMTR's
`config/trmtgtnh.cfg`. TRMT's `erosionMultipliers.player` also scales all wear from this mod. TRMTR's
`multipliers.player` does not, but its `general.erosionSpeed` does.

With default settings a two-axle car at `normalLoad` needs about 2-4 passes for the first visible stage on grass with
TRMT. TRMTR is slower by design: about 5-10 passes for the first faint mark, and hundreds for a deep rut. Its author suggests
`general.erosionSpeed = 8.0` for TRMT's pace. Light cars need up to twice as many passes.

## Building

```bash
./gradlew build
```

The jar ends up in `build/libs`. `./gradlew runClient` starts the game with all required mods, and
`./gradlew runGameTestServer` drives, drags and drops real objects on a headless server. Add `-PwithAddons` to load the
supported add-ons and test them too, and `-Proads=trmtr` to use TRMT: Reimagined instead of TRMT (`-Proads=trmt,trmtr` for both).

## License

[All Rights Reserved](LICENSE). Versions before 0.3.0 were released under CC BY-NC 4.0.

This mod contains no code or assets from TRMT, TRMT: Reimagined, Sable, Create Aeronautics or the add-ons. They are separate mods with
their own licenses.
