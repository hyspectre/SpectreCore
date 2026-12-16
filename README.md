# SpectreCore

SpectreCore is a content-agnostic RPG framework for Paper. It provides shared contracts and runtime infrastructure for independently configurable RPG systems. It contains no Hydev-specific content.

## Modules

- `api`: platform-independent contracts, identifiers, player profiles and item models.
- `core-runtime`: capability registry, lifecycle coordinator, player-profile repository and shared item-stack rules.
- `content-runtime`: secure pack manifests, deterministic dependency resolution, definition discovery and atomic content snapshots.
- `event-runtime`: typed synchronous domain event dispatch with listener-failure isolation.
- `storage-sqlite`: asynchronous SQLite persistence, bounded single-writer queue and atomic compare-and-set.
- `item-runtime`: typed item-definition parser and generation-based item catalog.
- `platform-paper`: Paper entry point, async bootstrap, content reload and diagnostics.

## Requirements

- Java 21
- Paper 1.21.10
- Gradle 9.x

## Build

```bash
gradle clean test :platform-paper:build
```

The packaged plugin JAR is produced in `platform-paper/build/libs`. It includes the SpectreCore runtime modules and SQLite JDBC; Paper API is provided by the server.

CI runs all tests, builds the Paper plugin and uploads the JAR as a short-lived workflow artifact.

## Content packs

Place each pack in its own directory:

```text
plugins/SpectreCore/content-packs/
  demo-rpg/
    manifest.yml
    definitions/
      items/
        copper_ore.yml
```

Minimal `manifest.yml`:

```yaml
id: demo:rpg
version: 1.0.0
minimum-engine-version: 0.1.0
dependencies: {}
required-capabilities: []
optional-capabilities: []
```

Current item definition format:

```yaml
id: demo:copper_ore
type: spectre:item
schema-version: 1
display-name: Copper Ore
base-material: minecraft:raw_copper
max-stack-size: 64
tags:
  - demo:material
properties:
  grade: common
```

Supported dependency ranges include exact versions (`1.2.0`), minimum versions (`>=1.2.0`) and bounded ranges (`>=1.2.0 <2.0.0`). Unknown manifest fields, duplicate YAML keys, unsafe YAML aliases, invalid dependency graphs and duplicate definition IDs are rejected.

Run `/spectrecore reload` to discover and validate packs off the server thread. A failed content reload preserves the previous active content snapshot. Item definitions are then projected into their own immutable catalog; an item-catalog failure does not corrupt the previous item catalog.

## Runtime commands

- `/spectrecore status`: runtime, storage, profile, content and item-catalog status.
- `/spectrecore reload`: reload content packs and rebuild the item catalog.

## Engineering rules

- Keep the public API free of Bukkit and Paper types.
- Keep content and platform adapters out of shared cores.
- Use immutable snapshots for runtime-visible configuration.
- Never perform blocking storage or file I/O on the server thread.
- Keep lifecycle startup ordered and shutdown reversed.
- Persist versioned data; do not use Java object serialization.
- Add tests for contracts, failure paths and concurrency-sensitive behavior.

## Current implementation status

The executable foundation includes Paper bootstrap, SQLite persistence, optimistic player-profile writes, capabilities, lifecycle coordination, event dispatch, content-pack loading, atomic content snapshots and typed item catalogs.

The twelve planned RPG Engines are not all implemented yet. Production systems such as combat, equipment, economy, quests, dungeons, fishing and the SpectreScript execution runtime remain future implementation work. This repository is an active alpha, not a finished production release.
