# SpectreCore Engine

SpectreCore is a platform-oriented RPG framework for Paper. The engine is content-agnostic: game-specific content belongs in independently versioned Content Packs, not in Java code inside the engine.

## Design principles

- One source of truth for each domain datum.
- Public API does not expose Bukkit implementation types.
- Shared Cores provide infrastructure; RPG Engines implement domain behavior.
- Integrations adapt external plugins through capability/provider contracts.
- Content is validated and compiled before activation.
- Persistence and player-facing operations must not block the server thread.
- Correctness, recoverability, observability and measured performance take priority over premature optimization.

## Repository layout

- `api/`: stable public contracts and domain primitives.
- `content-runtime/`: immutable content snapshots and atomic registry replacement.
- Further runtime modules will be introduced only when their boundaries are justified.

## Build

Requires JDK 21 and Gradle 8.10 or newer.

```sh
gradle clean test
```

This branch is the clean remaster foundation. The previous implementation is preserved in `archive/pre-remaster-2026-12-16`; it is historical reference material, not runtime code.

## Status

Early development. No compatibility with the previous Hydev-specific plugin is implied.
