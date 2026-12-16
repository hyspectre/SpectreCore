# SpectreCore

SpectreCore is a content-agnostic RPG framework for Paper. It provides shared contracts and runtime infrastructure for independently configurable RPG systems. It contains no Hydev-specific content.

## Project structure

- `api`: stable platform-independent contracts and domain types.
- `core-runtime`: shared runtime services, capability publication and lifecycle coordination.
- `content-runtime`: immutable content snapshots and atomic generation replacement.
- `event-runtime`: typed synchronous domain event dispatch.
- `platform-paper`: Paper entry point and platform adapter.

## Requirements

- Java 21
- Paper 1.21.10
- Gradle 9.x (CI currently uses the Gradle version supplied by setup-gradle)

## Build

```bash
gradle clean test
gradle :platform-paper:build
```

The Paper plugin artifact is produced by `platform-paper/build/libs` and includes SpectreCore runtime modules. Paper API remains provided by the server.

## Runtime command

`/spectrecore status` reports runtime state and current registry generations.

## Engineering rules

- Keep the public API free of Bukkit and Paper types.
- Keep content and platform adapters out of shared cores.
- Use immutable snapshots for runtime-visible configuration.
- Never perform blocking storage or file I/O on the server thread.
- Keep lifecycle startup ordered and shutdown reversed.
- Add tests for contracts, failure paths and concurrency-sensitive behavior.

## Current status

Early executable foundation. The Paper bootstrap, lifecycle, event dispatch, capability registry and content snapshot registry exist. RPG Engines, persistent storage, content-pack parsing and SpectreScript are not implemented yet.
