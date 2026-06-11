# More Note Block Sounds

A clientside Fabric mod for **Minecraft 26.1.1** that loads a config file specifying additional sounds for note blocks to play based on the block below them.

It comes with three sounds in the default config:

| Block below the note block | Sound played                                    |
| -------------------------- | ----------------------------------------------- |
| Amethyst Block             | amethyst footstep (`block.amethyst_block.step`) |
| Bone Block                 | bone block break (`block.bone_block.break`)     |
| Block of Bamboo            | bamboo break (`block.bamboo.break`)             |

## Requirements

- Minecraft 26.1.1
- Fabric Loader >= 0.19.0
- Fabric API

## Configuration

On first launch the mod writes `config/morenoteblocksounds.json` with the defaults. Edit it and restart the client to apply changes.

### Schema

```json
{
  "schemaVersion": 1,
  "_comment": "...",
  "mappings": {
    "<block id>": [
      {
        "when": { "<property>": "<value>" },
        "sound": "<sound id>",
        "semitones": 0
      },
      { "sound": "<sound id>", "semitones": 0 }
    ]
  }
}
```

- **`mappings`** - keys are block registry ids (the block placed below the note block).
- Each block maps to an **ordered list of rules**. The first rule whose `when` predicate matches wins. A rule with no `when` is the catch-all default (put it last).
- **`when`** _(optional)_ - a map of blockstate property name -> expected value, compared as strings (e.g. `{"powered": "true"}`). Every entry must match.
- **`sound`** - a sound registry id, eg. `minecraft:block.amethyst_block.step`.
- **`semitones`** - transpose applied on top of the note value, so `note=12` lands on the intended reference pitch. Vanilla instruments are tuned to **F#4**; match that to keep the sound in tune with real instruments. See _Tuning_ below.
- **`variant`** _(optional, default 0)_ - which `.ogg` variant of the sound to play, as a 0-based index into the sound event's list. Many block sounds ship several differently-pitched variants; pinning one keeps the note-block pitch consistent from play to play. Out-of-range values fall back to the normal random variant. `tools/analyze-sound.sh` prints each variant's index, frequency, and offset so you can choose one.

### Example: state-dependent sound

```json
"mappings": {
  "minecraft:redstone_lamp": [
    { "when": { "lit": "true" }, "sound": "minecraft:block.bell.use", "semitones": -2 },
    { "sound": "minecraft:block.wood.hit", "semitones": 0 }
  ]
}
```

## Tuning (the `semitones` offset)

Vanilla instrument samples are recorded at the note-block reference pitch (F#4), so `note=12` plays them at F#4. Repurposed sound effects are not - their natural pitch is arbitrary. The `semitones` offset corrects this so `note=12` lands on F#4 and the sound is musically centered.

To find the offset for a sound, use the included tool:

```sh
tools/analyze-sound.sh minecraft:block.amethyst_block.step
```

It extracts the sound's `.ogg` from your Minecraft asset store, estimates its fundamental frequency, and prints the `semitones` value to drop into your config. By default it looks for assets in the vanilla launcher location and in the Fabric Loom dev cache (`~/.gradle/caches/fabric-loom/assets`); if neither has them, run `./gradlew downloadAssets` first, or pass `--assets <dir>`.

Percussive sounds (the break sounds) have no clean fundamental, so the tool's estimate is a starting point - fine-tune by ear.

## Building

```sh
./gradlew build
```

Outputs a jar under `build/libs/`. Run a dev client with `./gradlew runClient`.

Requires JDK 25 (Minecraft 26.1+ targets Java 25). Uses Gradle 9.4.1 and the `net.fabricmc.fabric-loom` plugin; Minecraft 26.1 ships deobfuscated, so there are no Yarn mappings.

## License

MIT (see `LICENSE`).
