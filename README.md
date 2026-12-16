# SpectreCore

SpectreCore is a content-agnostic RPG framework for Paper. It provides shared contracts and runtime infrastructure for independently configurable RPG systems. It contains no Hydev-specific content.

## Project structure

- `api`: stable platform-independent contracts and domain types.
- `core-runtime`: shared runtime services, capability publication and lifecycle coordination.
- `content-runtime`: immutable content snapshots and atomic generation replacement.
- `event-runtime`: typed synchronous domain event dispatch.
- `storage-sqlite`: asynchronous SQLite persistence with a bounded single-writer queue.
- `platform-paper`: Paper entry point, asynchronous storage bootstrap and platform diagnostics.

## Requirements

- Java 21
- Paper 1.21.10
- Gradle 9.x (CI currently uses the Gradle version supplied by setup-gradle)

## Build

```bash
gradle clean test
gradle :platform-paper:build
```

The Paper plugin artifact is produced by `platform-paper/build/libs` and includes SpectreCore runtime modules and SQLite JDBC. Paper API remains provided by the server.

## Runtime command

`/spectrecore status` reports runtime state, persistence readiness and registry generations.

## Engineering rules

- Keep the public API free of Bukkit and Paper types.
- Keep content and platform adapters out of shared cores.
- Use immutable snapshots for runtime-visible configuration.
- Never perform blocking storage or file I/O on the server thread.
- Keep lifecycle startup ordered and shutdown reversed.
- Add tests for contracts, failure paths and concurrency-sensitive behavior.

## Current status

Early executable foundation. Paper bootstrap, lifecycle, event dispatch, capability registry, immutable content snapshots and SQLite persistence exist. RPG Engines, transaction ledger, content-pack parsing and SpectreScript are not implemented yet.
