# SpectreCore

SpectreCore is a content-agnostic RPG framework for Paper. It provides shared contracts and runtime infrastructure for independently configurable RPG systems. It contains no Hydev-specific content.

## Modules

- `api`: platform-independent contracts, identifiers, player profiles, item models, economy, progression and resource models.
- `core-runtime`: capability registry, lifecycle coordinator, player-profile repository, shared transaction executor, economy ledger, progression persistence, attribute aggregation, cooldown service, loot roller and item-stack rules.
- `content-runtime`: secure pack manifests, deterministic dependency resolution, definition discovery and atomic content snapshots.
- `event-runtime`: typed synchronous domain event dispatch with listener-failure isolation.
- `storage-sqlite`: asynchronous SQLite persistence, bounded single-writer queue, optimistic compare-and-set and atomic multi-record batches.
- `item-runtime`: typed item-definition parser and generation-based item catalog.
- `resource-runtime`: generic mining, fishing, farming, foraging and hunting action service with tool-tag checks, loot and cooldown rules.
- `progression-runtime`: content-backed progression track catalog and persistent, idempotent experience grants.
- `combat-runtime`: attribute-driven damage calculation with critical hits, armor, resistance and bounded rules.
- `platform-paper`: Paper entry point, async bootstrap, Paper item adapter, content reload and diagnostics.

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
      resources/
        copper_vein.yml
      progression/
        mining.yml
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

Item definition:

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

Resource definition:

```yaml
id: demo:copper_vein
type: spectre:resource
schema-version: 1
kind: mining
cooldown-ms: 2500
required-tool-tags:
  - spectre:tool.pickaxe
loot-table:
  id: demo:copper_drops
  rolls: 2
  entries:
    - item: demo:copper_ore
      weight: 5
      min: 1
      max: 3
```

Progression track:

```yaml
id: demo:mining
type: spectre:progression_track
schema-version: 1
levels:
  - 0
  - 100
  - 250
  - 500
```

The `levels` list contains cumulative XP thresholds: its first entry is level one at zero XP, and each subsequent entry unlocks the next level.

Recipe:

```yaml
id: demo:planks
type: spectre:recipe
schema-version: 1
category: crafting
maximum-crafts: 8
ingredients:
  - item: demo:wood
    amount: 2
    consumed: true
  - item: demo:hammer
    amount: 1
    consumed: false
outputs:
  - item: demo:plank
    amount: 4
```

Ingredients marked `consumed: false` act as catalysts. The planner validates available stacks, calculates multi-craft consumption and output capacity, then returns a revisioned inventory plan without mutating the supplied snapshot.

Reforge:

```yaml
id: demo:sharp
type: spectre:reforge
schema-version: 1
required-item-tags:
  - spectre:equipment.weapon
modifiers:
  - id: demo:sharp.attack
    attribute: spectre:attribute.attack
    operation: add
    amount: 5.0
    priority: 0
```

Reforge stone:

```yaml
id: demo:sharp_stone_rule
type: spectre:reforge_stone
schema-version: 1
item: demo:sharp_stone
reforge: demo:sharp
```

A reforge stone references an existing item definition and reforge. Reforge application validates item compatibility, assigns a stable unique item identity when needed, and stores the reforge ID in item data. The inventory adapter is responsible for consuming the stone and committing the updated item.

Quest:

```yaml
id: demo:first_hunt
type: spectre:quest
schema-version: 1
objectives:
  - id: demo:wolves
    event: spectre:event.mob_killed
    target: demo:wolf
    required: 3
  - id: demo:herbs
    event: spectre:event.resource_gathered
    target: demo:herb
    required: 5
```

Quest progress advances only when an event type and target ID match an objective. Objective progress, revision and the idempotency ledger entry are committed atomically. A quest completes when every objective reaches its required amount.

Dungeon:

```yaml
id: demo:crypt
type: spectre:dungeon
schema-version: 1
minimum-party-size: 2
maximum-party-size: 5
maximum-duration-seconds: 1800
stages:
  - id: demo:entry
    objectives:
      - id: demo:guards
        event: spectre:event.mob_killed
        target: demo:crypt_guard
        required: 2
  - id: demo:seal
    objectives:
      - id: demo:seal_objective
        event: spectre:event.interacted
        target: demo:crypt_seal
        required: 1
```

Dungeon runs snapshot party membership, enforce party-size and active-run limits, advance through stages, reject duplicate event IDs and expire using monotonic time. The current runtime owns run state only; world instancing, room generation, encounter spawning and extraction teleport providers are not wired yet.

Supported dependency ranges include exact versions (`1.2.0`), minimum versions (`>=1.2.0`) and bounded ranges (`>=1.2.0 <2.0.0`). Unknown manifest fields, duplicate YAML keys, unsafe YAML aliases, invalid dependency graphs and duplicate definition IDs are rejected.

Run `/spectrecore reload` to discover and validate packs off the server thread. Content, item, resource and progression catalogs use immutable generation snapshots. A failed catalog rebuild preserves its previous active snapshot. Engine catalog failures are isolated from unrelated content definitions.

## Runtime commands

- `/spectrecore status`: runtime, storage, transaction, attributes, combat, profile, economy, progression, content, item and resource status.
- `/spectrecore reload`: reload content packs and rebuild typed catalogs.
- `/spectrecore give <player> <item-id> [amount]`: administrator test utility for delivering a configured item.

## Implemented shared systems

- SQLite-backed player profiles with optimistic revision checks.
- Atomic multi-record storage compare-and-set.
- Shared idempotent transaction ledger used by domain services.
- Deterministic attribute aggregation with additive, base-multiplier and total-multiplier operations.
- Pure combat damage resolution with critical hits, physical/magical defense and true damage.
- Persistent economy balances with append-only transaction records.
- Persistent experience tracks with cumulative thresholds and idempotent grants.
- Bounded monotonic cooldown service.
- Weighted loot rolling with bounded output and item-stack splitting.
- Platform-neutral item instances, immutable item catalogs and Paper PDC identity.
- Generic resource gathering service for mining, fishing, farming, foraging and hunting definitions.

## Engineering rules

- Keep the public API free of Bukkit and Paper types.
- Keep content and platform adapters out of shared cores.
- Use immutable snapshots for runtime-visible configuration.
- Never perform blocking storage or file I/O on the server thread.
- Keep lifecycle startup ordered and shutdown reversed.
- Persist versioned data; do not use Java object serialization.
- Keep economic and progression mutations with their idempotency records in one atomic storage batch.
- Add tests for contracts, failure paths and concurrency-sensitive behavior.

## Current implementation status

The executable foundation now includes Paper bootstrap, SQLite persistence, player profiles, a shared transaction coordinator, persistent economy and progression services, capabilities, lifecycle coordination, event dispatch, content-pack loading, item catalogs, weighted loot, cooldowns and a generic resource engine.

This is still an alpha framework, not a finished production release. Party state is currently in-memory and resets on restart; persistent guilds, factions, mail and territory ownership remain future work. Quest objectives are implemented, but multi-stage quest flows, dialogue, rewards and player-facing quest UI remain pending. Dungeon run state is implemented, but world instances, room generation, encounter providers and player-facing dungeon UI remain pending. The progression track catalog is content-backed, but player-facing progression UI and rewards integration remain pending. The resource engine currently exposes its domain service; automatic Paper triggers and reward delivery workflows are not yet wired. Combat currently exposes its domain damage resolver; Paper entity hooks, abilities and status-effect execution are not yet wired. Combat, production, adventure, dungeon, equipment, companion, social, world and activity engines and SpectreScript remain to be implemented. PostgreSQL and optional third-party plugin adapters are also pending.
