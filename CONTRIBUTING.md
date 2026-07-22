# Contributing to Rimach Game Engine

First off, thank you for considering contributing! 🎉

The following is a set of guidelines for contributing to the Rimach Game Engine. These are mostly guidelines, not rules. Use your best judgment, and feel free to propose changes to this document in a pull request.

---

## Table of Contents

1. [Code of Conduct](#code-of-conduct)
2. [How Can I Contribute?](#how-can-i-contribute)
   - [Reporting Bugs](#reporting-bugs)
   - [Suggesting Features](#suggesting-features)
   - [Improving Documentation](#improving-documentation)
   - [Submitting Code Changes](#submitting-code-changes)
3. [Development Setup](#development-setup)
4. [Coding Conventions](#coding-conventions)
5. [Commit Message Guidelines](#commit-message-guidelines)
6. [Pull Request Process](#pull-request-process)

---

## Code of Conduct

This project and everyone participating in it is governed by the [Code of Conduct](CODE_OF_CONDUCT.md). By participating, you are expected to uphold this code. Please report unacceptable behavior.

---

## How Can I Contribute?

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
- If it's a new component or utility, consider outlining the API.

### Improving Documentation

Good documentation is critical. You can help by:
- Fixing typos or unclear explanations.
- Adding missing Javadoc comments.
- Writing examples or tutorials.
- Translating documentation.

### Submitting Code Changes

We accept contributions via GitHub Pull Requests. Here's the process:

1. Fork the repository.
2. Create a new branch (`git checkout -b feature/your-feature-name`).
3. Make your changes following the [Coding Conventions](#coding-conventions).
4. Test your changes locally.
5. Commit with a descriptive message (see [guidelines](#commit-message-guidelines)).
6. Push to your fork and open a Pull Request.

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
├── engine/       # Core game logic (no Swing dependency)
├── components/   # Native engine components (ScriptObject implementations)
├── main/         # Editor UI (Swing panels)
└── userScripts/  # User-authored runtime scripts
```

When adding new features:
- **Engine logic** → `src/engine/` (pure Java, no GUI)
- **Native components** → `src/components/` (ScriptObject implementations)
- **Editor features** → `src/main/` (Swing panels)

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
- **Console logging**: Use `ConsolePanel.writeLine()` instead of `System.out.println()` for runtime messages.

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

Thank you for helping make Rimach Engine better! 🚀