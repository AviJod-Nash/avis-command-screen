# Avi's Command Screen

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Version](https://img.shields.io/badge/Version-1.1-red)]()
[![Minecraft](https://img.shields.io/badge/Minecraft-26.1.2%20%7C%2026.3%20%7C%2026.4%20%7C%2026.4.1-green)]()
[![Fabric](https://img.shields.io/badge/Mod%20Loader-Fabric-blue)]()

A Fabric mod for Minecraft that replaces the vanilla command block GUI with a custom editor supporting multi-line commands, comments, and creating multiple command blocks from a single input.

## Features

- **Multi-line commands** — write commands across multiple lines, separated by `Enter` or `;`
- **Comments** — use `//` to add comments inside the editor
- **Create multiple command blocks at once** — use the `@imp`, `@rep`, and `@chain` functions
- **Block type** — `@imp`, `@rep`, `@chain` create an impulse, repeating, or chain command block respectively
- **Condition** — `@cond` or `@uncond` sets the block's conditional state
- **Mode** — `@redstone` or `@always` sets the block's activation mode
- **Syntax highlighting and hints** — including hints for NBT and other "hidden" Minecraft methods
- **Experimental features** (unstable, use at your own risk):
    - Scoreboard reference via `:[scoreboard name]`
    - `if` conditions
    - `var [variable name]` (variables must be placed above all `@imp`, `@rep`, `@chain` blocks, i.e. at the very top)

## Usage

Each `@imp`, `@rep`, or `@chain` starts a new command block. Everything after it (until the next block tag) becomes that block's command.

```text
@imp
say "First command block"
@imp
say "Second command block"
say "Second command"