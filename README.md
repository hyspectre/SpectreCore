# SpectreCore

SpectreCore is a content-agnostic RPG framework for Paper. It provides shared contracts and runtime infrastructure for independently configurable RPG systems. It contains no Hydev-specific content.

## Modules

- `api`: platform-independent contracts, identifiers, player profiles, item models, economy, progression and resource models.
- `core-runtime`: capability registry, lifecycle coordinator, player-profile repository, shared transaction executor, economy persistence and transfers, progression persistence, attribute aggregation, cooldown service, loot roller, quest progress service and item-stack rules.
- `content-runtime`: secure pack manifests, deterministic dependency resolution, definition discovery and atomic content snapshots.
- `event-runtime`: typed synchronous domain event dispatch with listener-failure isolation.
- `storage-sqlite`: asynchronous SQLite persistence, bounded single-writer queue, optimistic compare-and-set and atomic multi-record batches.
- `item-runtime`: typed item-definition parser and generation-based item catalog.
- `resource-runtime`: generic mining, fishing, farming, foraging and hunting action service with tool-tag checks, loot and cooldown rules.
- `progression-runtime`: content-backed progression track catalog and persistent, idempotent experience grants.
- `production-runtime`: content-backed recipe catalog and deterministic multi-craft planning.
- `equipment-runtime`: content-backed reforges and reforge-stone compatibility/application rules.
- `social-runtime`: bounded party membership and expiring invitations.
- `adventure-runtime`: content-backed quest catalog and persistent objective progress.
- `dungeon-runtime`: content-backed multi-stage dungeon definitions and bounded run state machine.
- `activity-runtime`: content-backed activity definitions and bounded, idempotent scoring/run lifecycle.
- `combat-runtime`: attribute-driven damage calculation with critical hits, armor, resistance and bounded rules.
- `platform-paper`: Paper entry point, async bootstrap, Paper item/inventory adapters, resource/quest/dungeon event bridges, player commands, content reload and diagnostics.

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
targets:
  - minecraft:stone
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

Ingredients marked `consumed: false` act as catalysts. The planner validates available stacks, calculates multi-craft consumption and output capacity, then returns a revisioned inventory plan without mutating the supplied snapshot. The Paper adapter commits this plan on the server thread only after checking the inventory has not changed during preparation; unrelated vanilla items are preserved.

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

Quest progress advances only when an event type and target ID match an objective. Objective progress, revision and the idempotency ledger entry are committed atomically. A quest completes when every objective reaches its required amount. The Paper adapter currently routes player mob kills and right-click block interactions to matching quest objectives; matching quests are tracked automatically without an acceptance step.

Activity:

```yaml
id: demo:race
type: spectre:activity
schema-version: 1
minimum-participants: 2
maximum-participants: 8
maximum-duration-seconds: 600
scoring-mode: time
```

Activity runs enforce participant and duration bounds, maintain per-player scores, reject duplicate score events and expire using monotonic time. The scoring service is ready for race, minigame and competition adapters; Paper event scoring and leaderboards are not wired yet.

Dungeon:

```yaml
id: demo:crypt
type: spectre:dungeon
schema-version: 2
minimum-party-size: 2
maximum-party-size: 5
maximum-duration-seconds: 1800
region:
  world: world
  id: demo_crypt
stages:
  - id: demo:entry
    objectives:
      - id: demo:guards
        event: spectre:event.mob_killed
        target: minecraft:zombie
        required: 2
  - id: demo:seal
    objectives:
      - id: demo:seal_objective
        event: spectre:event.interacted
        target: minecraft:lodestone
        required: 1
```

Dungeon definitions use schema version 2 and must reference an existing WorldGuard region by world name and region ID. WorldGuard is a required plugin dependency. A run can start only when every party member is online and physically inside the configured region; mob kills and block interactions count only when the event location is inside that same region. Dungeon runs snapshot party membership, enforce party-size and active-run limits, advance through stages, reject duplicate event IDs and persist active progress, processed event IDs and absolute expiry timestamps to SQLite. Compatible active runs are restored after restart only when their original party membership and dungeon definition still match; incompatible runs are discarded. Party IDs, leaders, members and revisions are also persisted; invitations intentionally expire on restart. Encounter spawning, reward settlement and extraction teleport providers are not wired yet.

Supported dependency ranges include exact versions (`1.2.0`), minimum versions (`>=1.2.0`) and bounded ranges (`>=1.2.0 <2.0.0`). Unknown manifest fields, duplicate YAML keys, unsafe YAML aliases, invalid dependency graphs and duplicate definition IDs are rejected.

A complete starter pack is included at `examples/demo-rpg`; copy its directory into `plugins/SpectreCore/content-packs/` to load it. Run `/spectrecore reload` to discover and validate packs off the server thread. Content, item, resource and progression catalogs use immutable generation snapshots. A failed catalog rebuild preserves its previous active snapshot. Engine catalog failures are isolated from unrelated content definitions.

## Runtime commands

- `/spectrecore status`: administrator diagnostics for runtime, storage, transactions, engines and catalogs.
- `/spectrecore reload`: administrator command to reload content packs and rebuild typed catalogs.
- `/spectrecore backup`: administrator command to create a consistent online SQLite snapshot in `plugins/SpectreCore/backups/`; existing files are never overwritten.
- `/spectrecore give <player> <item-id> [amount]`: administrator test utility for delivering a configured item.
- `/spectrecore craft <recipe-id> [crafts]`: execute a configured recipe against the player's live storage inventory; ordinary non-SpectreCore items are preserved as opaque occupied slots.
- `/spectrecore party create|invite|invites|accept|leave|disband`: player party lifecycle.
- `/spectrecore dungeon start <dungeon-id>|status|extract`: start a configured dungeon run with your party, inspect progress or extract.
- `/spectrecore quest list|show <quest-id>`: inspect automatically tracked persistent quest progress.
- `/spectrecore progression <track-id>`: view a player's persistent level and XP.
- `/spectrecore progression grant <player> <track-id> <xp>`: administrator XP grant for testing/integration.
- `/spectrecore money balance [player]`: view the configured currency balance.
- `/spectrecore money pay <player> <amount>`: atomically transfer integer currency units between online players.
- `/spectrecore money give|take <player> <amount>`: administrator balance adjustment.

## Implemented shared systems

- SQLite-backed player profiles with optimistic revision checks.
- Consistent online SQLite backups using `VACUUM INTO`, serialized with storage operations and published without replacing existing files.
- Atomic multi-record storage compare-and-set.
- Shared idempotent transaction ledger used by domain services.
- Deterministic attribute aggregation with additive, base-multiplier and total-multiplier operations.
- Pure combat damage resolution with critical hits, physical/magical defense and true damage.
- Persistent economy balances with idempotent deposits/withdrawals and atomic two-account transfers.
- Persistent experience tracks with cumulative thresholds and idempotent grants.
- Bounded monotonic cooldown service.
- Weighted loot rolling with bounded output and item-stack splitting.
- Platform-neutral item instances, immutable item catalogs and Paper PDC identity.
- Generic resource gathering service for mining, fishing, farming, foraging and hunting definitions.
- Content-backed recipe planning, reforges, quest objectives and staged dungeon objectives.
- Party creation, invitations, membership changes and dungeon objective event routing.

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

This is an executable alpha foundation, not a finished production release. The Paper plugin boots asynchronously, packages SQLite and the runtime modules, loads content packs, exposes diagnostics and test commands, and has CI coverage for unit and integration contracts.

The currently wired Paper workflows are item delivery, live inventory crafting, player profile lifecycle, SQLite-backed party commands, recoverable dungeon run commands, persistent quest/dungeon objectives driven by mob kills and right-click block interactions, and target-based resource gathering for configured block breaks, fishing catches and hunting kills. Party membership and active dungeon runs survive restart; invitations are intentionally temporary. Dungeon world instancing, room generation, encounter spawning, reward settlement and teleport extraction are not implemented.

Several domain services are implemented but do not yet have complete player-facing Paper workflows: combat damage is a pure resolver rather than an entity-damage replacement; status effects do not yet drive entity potion/effect lifecycles; crafting now commits plans against live Paper storage inventories while preserving unrelated vanilla items, but lacks a recipe GUI and station rules; reforges validate and transform logical item instances but do not yet provide a complete inventory transaction/UI; progression has basic inspection and admin XP grants, while economy has basic balance, transfer and admin adjustment commands. Shops, auction house, banking, quest acceptance/rewards and full player-facing menus remain pending. Resource definitions can now bind target materials/entities; Paper event adapters deliver configured mining, farming, foraging, fishing and hunting rewards. Advanced node regeneration, world-specific spawn providers and richer farming state remain pending.

Companion and world engines, activity event scoring integrations, and broader economy/social features remain incomplete. SpectreScript, PostgreSQL, optional third-party plugin adapters, multi-instance dungeon orchestration, migration tooling and production backup/restore workflows are also pending. Dungeon recovery currently targets one server process using its local SQLite store, not a multi-server cluster. Do not treat the current alpha as safe for a live economy or a production server without additional integration and recovery testing.
