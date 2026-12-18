# Tooltip Thread Fixes

A NeoForge 1.21.1 mod, made for the Create: Mint & Machine modpack. Mod ID: `tooltip_thread_fixes`.

Client only. Stops the creative-search crashes caused by mods whose tooltip code isn't safe the first time two threads run it (Applied Botanical Machinery, Create: Simulated, Curios with Relics, Accessories, Botania Revived), by running each first use ahead of time on the main thread. Every mod is optional.

Since 1.0.5 it also stops a start-up crash, "Duplicate client extensions registration for ...", when a mod registers a block's, item's, mob effect's or fluid type's client extensions twice **with the same class** (seen for Create's belt with Create Aeronautics: Gadgets & Gizmos 2.2.3). A mixin on NeoForge's `ClientExtensionsManager.register` keeps the first object and logs a warning naming the block or item. A duplicate of a different class still stops the game, since it isn't clear which one is right. The real fix belongs in the mod that registers twice; this only keeps the game starting meanwhile.

Since 1.0.6 it also fixes The Undergarden 0.9.7's Infuser page in JEI, which showed no recipes once a pack added an item infusing recipe: the Undergarden's JEI plugin passed every Infusing recipe to a category that only takes Infuser conversions, and JEI rejected the whole list. The list is filtered down to the conversions.

**Settings:** none

## Reporting a problem

Open an issue at [TheSkyFell/tooltip-thread-fixes/issues](https://github.com/TheSkyFell/tooltip-thread-fixes/issues/new/choose). The form asks for the mod and NeoForge versions and a link to the game log (`logs/latest.log`) or crash report.

## Building

```
./gradlew build
```

The jar lands in `build/libs/`. GitHub Actions builds every push; the latest jar and build log are pushed to the `ci-output` branch and attached to each run as an artifact.

Other mods' classes come from `stubs/`: compile-only stand-ins whose signatures are copied from the exact versions in the modpack. They are never packaged, and CI fails if a stub class ends up in the jar. If a mod this depends on changes its API, update the matching stub.

MIT-licensed (`LICENSE`). Moved here from [TheSkyFell/mint-machine-mods](https://github.com/TheSkyFell/mint-machine-mods), with its history.
