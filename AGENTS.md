# Engineering contract

## Scope
SpectreCore Engine is a general-purpose RPG framework. Never introduce Hydev-specific concepts, item names, mobs, progression, lore or balance into engine code.

## Architecture
- Keep the public API independent of Bukkit/Paper and third-party plugins.
- Shared Cores own cross-cutting infrastructure; Engines own domain behavior.
- Integrations depend on public contracts and expose capabilities/providers; Engines must not branch on plugin names.
- Content Packs are external data and scripts. Do not hard-code pack content.
- Avoid module proliferation: create a module only for a real dependency or lifecycle boundary.

## Reliability
- Validate inputs at boundaries.
- Prefer immutable values and snapshots.
- No blocking I/O on the server thread.
- Use bounded queues and explicit backpressure for asynchronous work.
- Critical operations must be idempotent and recoverable where possible.
- Never claim database/inventory operations are globally ACID.

## Performance
- Measure before optimizing.
- Avoid repeated parsing, unbounded caches, N+1 queries and unnecessary writes.
- Keep runtime registries immutable and indexed.

## Changes
- Add tests for behavior and regression cases.
- Keep warnings actionable; CI must compile with Java 21.
- Do not add Bukkit types to API signatures.
