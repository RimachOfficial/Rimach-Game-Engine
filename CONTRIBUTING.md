# Contributing to Rimach Game Engine

The Rimach Game Engine is **proprietary, closed-source software**. By submitting a Pull Request, you agree to the terms outlined in this document.

---

## Table of Contents

1. [Contributor License Agreement (CLA)](#contributor-license-agreement-cla)
2. [Code of Conduct](#code-of-conduct)
3. [How Can I Contribute?](#how-can-i-contribute)
   - [Reporting Bugs](#reporting-bugs)
   - [Suggesting Features](#suggesting-features)
   - [Improving Documentation](#improving-documentation)
   - [Submitting Code Changes](#submitting-code-changes)
4. [Development Setup](#development-setup)
5. [Coding Conventions](#coding-conventions)
6. [Commit Message Guidelines](#commit-message-guidelines)
7. [Pull Request Process](#pull-request-process)

---

## Contributor License Agreement (CLA)

By submitting a Pull Request, you agree to the following:

1. **Copyright Assignment.** You grant RimachOfficial full and exclusive copyright ownership of all code, documentation, and other materials you contribute. RimachOfficial may use, modify, and distribute your contributions as part of the project under its proprietary license without restriction or compensation.

2. **Original Work.** You represent that your contributions are your original work and that you have the legal right to grant the rights described in this CLA.

3. **No Implied License.** Nothing in this agreement grants you any license or right to use the project's code beyond what is explicitly stated in the project's license.

---

## Code of Conduct

This project and everyone participating in it is governed by the [Code of Conduct](CODE_OF_CONDUCT.md). By participating, you are expected to uphold this code. Please report unacceptable behavior.

---

## How Can I Report Issues?

### Reporting Bugs

**Before submitting a bug report:**
- Check the [issues](https://github.com/RimachOfficial/Rimach-Game-Engine/issues) to see if the problem has already been reported.
- Try to reproduce the issue with the latest version from the `main` branch.

**When submitting a bug report, include:**
- A clear and descriptive title.
- Steps to reproduce the behavior.
- Expected behavior vs. actual behavior.
- Screenshots or GIFs if applicable.
- Your environment (OS, Java version, etc.).

### Suggesting Features

Feature suggestions are welcome! When suggesting:
- **Explain why** the feature would be useful to the engine.
- **Describe how** it might work, with code examples if possible.

---

## Development Setup

### Prerequisites

- **JDK 17+** with `javax.tools.JavaCompiler` (a JDK, not a JRE)
- **Gson 2.14.0** (included at `lib/gson-2.14.0.jar`)
- Any Java IDE (VS Code, IntelliJ, Eclipse, etc.)

### Getting Started

```bash
# Fork and clone
git clone https://github.com/YOUR_USERNAME/Rimach-Game-Engine.git
cd Rimach-Game-Engine

# Compile from terminal
javac -cp "lib/gson-2.14.0.jar:src" -d bin src/main/Main.java

# Run
java -cp "lib/gson-2.14.0.jar:bin" main.Main
```

### Project Structure

```
src/
├── engine/       # Core game logic
│   ├── net/          # Client-server networking (UDP)
│   ├── collision/    # SpatialGrid, MovementResolver, TilemapCollider
│   ├── pathfinding/  # AStarSolver, FlowField
│   ├── particles/    # ParticleSimulator, ParticleRenderer
│   ├── scene/        # SceneSerializer, CrossReferenceResolver
│   ├── math/         # BoundingBox, ColorUtils, GeometryUtils
│   └── commands/     # Undo/redo command pattern
├── components/   # Native engine components (ScriptObject implementations)
├── main/         # Editor UI (Swing panels) + StandalonePlayer launcher
│   └── inspector/     # Dynamic field UI + ScriptCompiler
├── userScripts/  # User-authored runtime scripts
└── testScripts/  # Unit tests + performance benchmarks
```

When adding new features:
- **Engine logic** → `src/engine/` (avoid adding new Swing or `main.*` dependencies)
- **Native components** → `src/components/` (ScriptObject implementations)
- **Editor features** → `src/main/` (Swing panels)
- **User scripts** → `src/userScripts/` (for runtime behaviors)
- **Networking state sync** → attach a `NetworkIdentity`, list the script in `syncOverrides` in the scene JSON, and optionally override `writeSyncData()` / `readSyncData()`
- **Tests** → `src/testScripts/` (every new feature requires test coverage)
- **Engine performance changes** → add benchmarks to `PerformanceBenchmark.java`

**Build/test workflow:**
```bash
./build.sh            # Build only (no tests)
./test.sh             # Build + run the full test suite
./build.sh --validate # Validate scene JSON files only
```
Default `./build.sh` does **not** run tests — use `./test.sh` or `./build.sh --run-tests`.

---

## Coding Conventions

### Java

- Follow standard Java naming conventions:
  - **Classes**: `PascalCase` (e.g., `GameObject`, `InputManager`)
  - **Methods/fields**: `camelCase` (e.g., `getGameObject_XPos`, `isOverlapping`)
  - **Constants**: `UPPER_SNAKE_CASE` (e.g., `MAX_UNDO_STACK`)
- **Indentation**: 4 spaces (no tabs).
- **Braces**: Opening brace on same line (K&R style).
- `@Override` annotations on all overridden methods.
- Public fields for inspector-exposed properties (non-transient, non-static, non-final).
- Mark runtime-only state as `transient` to exclude from JSON serialization.

### Engine-Specific Conventions

- **ScriptObject**: Override `getExecutionOrder()` / `getRenderOrder()` for ordering.
- **Component uniqueness**: Native components (package `components`) are unique per GameObject — enforce in `Add_Script()`.
- **Commands**: All editor mutations should use the Command pattern for undo/redo.
- **Console logging**: In `engine/` and `components/`, use `EngineLog.info()` instead of `System.out.println()`. It writes to the editor console when the editor is running and to standard output otherwise. Editor code in `main/` can use `ConsolePanel.writeLine()`.
- **No editor references in the runtime**: Code in `engine/` and `components/` must not import `main.*`, and nothing outside `userScripts/` should name a game script. Use `EditorHooks`, `EngineSettings` and the script interfaces instead (`TestEngineDesign` checks this).

---

## Commit Message Guidelines

We follow [Conventional Commits](https://www.conventionalcommits.org/):

```
<type>(<scope>): <description>

[optional body]
```

**Types:**
- `feat` — New feature (e.g., `feat(engine): add collision detection`)
- `fix` — Bug fix (e.g., `fix(editor): prevent NPE on empty scene`)
- `docs` — Documentation (e.g., `docs: update engine guide`)
- `refactor` — Code change that neither fixes a bug nor adds a feature
- `perf` — Performance improvement
- `test` — Adding or fixing tests
- `chore` — Tooling, dependencies, CI

**Scope** (optional): `engine`, `editor`, `components`, `docs`, etc.

**Examples:**
```
feat(engine): add ObjectPool with pre-allocation support
fix(editor): resolve duplicate name crash in hierarchy tree
docs: add contributing guidelines
refactor(engine): simplify ScreenShake decay logic
```

---

## Pull Request Process

1. **Ensure your PR is focused.** One feature/fix per PR.
2. **Update documentation** if you're changing behavior.
3. **Add comments** to any non-obvious code.
4. **Keep the PR description clear** — explain what and why, not just how.
5. **CI checks** must pass (if applicable).
6. **Request review** from maintainers.

### PR Template

Use the [pull request template](.github/PULL_REQUEST_TEMPLATE.md) when creating your PR.

---

## Questions?

If you have questions, feel free to open a [discussion](https://github.com/RimachOfficial/Rimach-Game-Engine/discussions) or ask in an issue.
