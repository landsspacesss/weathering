# Repository Guidelines

## Project Structure & Module Organization

This repository is a Java 25 Fabric 26.2 server-side mod. Production code lives under `src/main/java/dev/servercontent/`:

- `weathering/` implements ecological scheduling, moss and plant changes, commands, and world-state persistence.
- `genetics/` implements animal/plant gene storage, targeting, commands, and the virtual chest editor.
- `src/main/resources/fabric.mod.json` defines the Fabric entrypoints and dependencies.

`build/` contains generated JARs. `run/` contains the local test world, logs, and server configuration; treat it as disposable runtime data. Add automated tests under `src/test/java/` using the same package layout.

## Build, Test, and Development Commands

Run commands from the repository root:

```powershell
.\gradlew.bat build
.\gradlew.bat test
.\gradlew.bat runServer
.\gradlew.bat resolveRuntimeDependencies
```

`build` compiles, tests, and creates `build/libs/weathering-<version>.jar`. `test` runs unit tests. `runServer` launches the development server in `run/`. `resolveRuntimeDependencies` preloads dependencies for later offline work. When dependencies are cached, append `--offline --no-daemon`; use JDK 25 or newer.

## Coding Style & Naming Conventions

Follow the existing Java style: tabs for indentation, braces on the same line, and one public top-level type per file. Use `PascalCase` for classes/enums, `camelCase` for methods and fields, and `UPPER_SNAKE_CASE` for constants. Keep packages lowercase beneath `dev.servercontent`.

Prefer small, feature-focused classes and explicit server-side validation. Preserve UTF-8 Chinese player messages. No formatter or linter is configured, so compile before submitting and avoid unrelated formatting changes.

## Testing Guidelines

There is currently no committed automated test suite or coverage threshold. Name new tests `*Test.java` and keep deterministic logic—gene packing, clamping, persistence keys, and scheduling—separate enough to unit test.

For gameplay changes, also run a manual smoke test: start the server, verify both entrypoints load without exceptions, exercise relevant commands, and test Java plus Geyser interactions. Chest UI changes must verify save, close-to-rollback, shift-click, drag, drop, and virtual-item leak prevention.

## Commit & Pull Request Guidelines

No Git history is available in this workspace, so no existing convention can be inferred. Use concise imperative commits, optionally scoped, such as `feat(genetics): open editor with amethyst shard`.

Pull requests should describe behavior changes, compatibility impact, verification commands, and manual test results. Include screenshots for visible UI changes and link related issues. Do not commit generated worlds, logs, Gradle caches, or build artifacts.

## Compatibility & Safety

Keep the mod server-only: use vanilla entities, blocks, items, menus, and packets so unmodified Java and Geyser clients can connect. Avoid destructive world migrations; version persisted JSON formats and write state atomically.
