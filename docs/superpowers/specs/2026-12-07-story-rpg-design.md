# Story RPG support: design

Date: 2026-12-07. Status: draft for Rimach's approval.

## Why

The 1.0 engine is for text-based, story-driven RPGs that give the player more
control than a terminal. Main has typewriter story boxes, labels, buttons and
scene switching, but nobody can build a real story game with it yet: the player
can't type, the story box forgets everything it said, there is no model of
rooms, items or game variables, and a game can't save the player's progress.

The reference game is the "Macbeth adventure" (Machine Problem 8): ten rooms
joined by corridors, some of them one-way; typed one- or two-word commands
(GO/MOVE + direction, a bare direction, TAKE, DROP, LOOK, INVENTORY, SCORE,
QUIT); five ingredients to carry back to the cauldron in room 1; room text that
changes with the situation (first visit, later visits, the win, the Newt poster
before and after); a 15-point score; save and restore as the suggested extra.
If that game can be built on main with engine components and a few small game
scripts, the engine is usable for this kind of story.

## Goals

- Typed commands and clicked buttons both drive the game, through one command
  system.
- A story log that keeps what the game said and what the player typed, scrolls
  back, keeps line breaks, and can be saved and loaded.
- A typed input box with autocomplete, suggestions and colour coding, so the
  player can see whether a command will be understood before pressing Enter.
- An object-level save API for scripts: `save("name", player)`,
  `load(player)`, `hasSave(player)`. Separate from saving scene files.
- Objects that survive a scene load, like Unity's `DontDestroyOnLoad`.
- Rooms are scenes. A World component is the hub that references the room
  scenes and holds items, inventory, visited rooms and game variables.
- The Macbeth adventure, fully playable, as the sample that proves it.

## Non-goals

- A dialogue-tree editor or a visual node graph. Branching here comes from
  commands, buttons, rooms and game variables. A dialogue system can come
  later on top of the same command system and log.
- Natural-language parsing. Commands are a verb plus an optional object, with
  synonyms, like the PDF asks for.
- Several save slots in the UI. The API takes a slot name, the sample uses one.
- Changes to how the editor saves scene files.

## Anti-goals (a failure even if it works)

- Polling or busy-waiting: no thread spinning to check for input, saves or
  commands. Everything reacts to events or runs in the frame that already runs.
- Story systems tangled together. Each piece must work and be tested alone:
  the input box must not know about rooms, the save API must not know about
  the story log, the World must not draw anything.
- Macbeth-specific code inside the engine. Anything the sample needs that only
  the Macbeth game would use stays in the sample's scripts.

## Constraints

- Java 17, Swing/Java2D, Gson only. Built by `./build.sh`, tested by the
  custom runner in `src/testScripts` (`./build.sh --run-tests`). All 1378
  current checks keep passing.
- Strict TDD: each part's tests are written from this design first, seen to
  fail, then the code is written.
- Work lands on main as Rimach, one commit per part, no AI attribution lines.
- Public fields on components are what the inspector edits and what scene JSON
  stores; `transient` fields are runtime-only.

## Approaches considered

How the log, input box, inventory and World survive walking from one room
scene to the next (the engine replaces the whole scene on a load today):

1. **Objects that survive a scene load** (picked by Rimach). An object marked
   "keep on load" is carried into the next scene. The hub scene holds the
   World and the UI; room scenes hold only the room.
2. A UI prefab in every room scene, with all state in static services. No
   engine change, but every room must remember the prefab and the UI is
   rebuilt on each move.
3. Additive loading: the hub scene stays loaded and rooms load into it. Most
   flexible, but two scenes would update and render at once, the biggest
   change of the three.

Rimach chose 1, modelled on Unity's `DontDestroyOnLoad`.

## The design

Seven parts, each decoupled. New engine code goes in `engine.story` (models
and services, no drawing) and `engine.save`; new components in `components`.

### 1. Keep on load (`SceneLoader`, `GameObject`)

- `GameObject.keepOnLoad` (saved in scene JSON, shown in the inspector) and
  `SceneLoader.keepOnLoad(GameObject)` for scripts, like `DontDestroyOnLoad`.
  Only top-level objects can be kept; keeping one keeps its children.
- When `SceneLoader` swaps scenes, kept objects are moved into the loaded
  scene. If the loaded scene has a top-level object with the same name that is
  also marked keep-on-load, the loaded copy is dropped and the kept one stays.
  This is what lets every room scene be played on its own in the editor while
  only one hub exists during a real playthrough.
- Kept scripts are not told play stopped or started. Scripts that need to
  know about the new scene implement a new `SceneLoadListener.onSceneLoaded(scene)`.
- Reloading the current scene (R) behaves the same way.
- Old scene files have no `keepOnLoad` and load as before (default false).
- Links between kept objects and room objects are found at runtime by type
  (for example a `CommandButton` finds the scene's `CommandProcessor`), not by
  references saved in a scene file, because a kept object is a different
  instance from the copy in the room's file. (Builder's call.)

### 2. Object-level save API (`engine.save.GameSave`)

- `GameSave.save("name", player)` reads the field `name` from the first script
  on `player` that has it and stores its value. `GameSave.save(player)` stores
  every public non-transient field of all its scripts.
- `GameSave.load(player)` writes every stored field back into that object's
  scripts and returns whether anything was stored. `GameSave.hasSave(player)`
  answers "if player is saved". `GameSave.delete(player)` forgets it.
- Objects are matched by name, fields by script class and field name, so a
  freshly loaded scene can load them back.
- One save file per slot, `saves/<slot>.json` next to the game, JSON written
  by Gson. `GameSave.useSlot("slot")` switches slots; the default is `save`.
- Every `save` call updates the slot in memory and hands the write to one
  writer thread that sleeps until there is something to write. The file is
  written to a temp file and renamed, so a crash never leaves half a save.
  `GameSave.flush()` waits for pending writes (tests, quitting).
- Unknown field names and missing objects log one warning and do nothing.
- The slot file is read once, on first use or on `useSlot`; after that memory
  is the truth and disk follows it. So `hasSave(player)` is right on a cold
  start, before anything has been written.
- Saved fields must be types Gson can write and read back (strings, numbers,
  booleans, lists, maps of those, simple classes). The World and the log keep
  their state in fields like that, not behind a custom hook. (Builder's call.)

### 3. Typed text input (`InputManager`, `components.UITextInputComponent`)

- `InputManager` records typed characters from `keyTyped` the same way it
  latches presses: characters typed since the last frame become the frame's
  text, read with `typedText()`. Mouse wheel moves are latched the same way
  (`wheelRotation()`), for scrolling the log.
- `UITextInputComponent` is a one-line text box: printable characters,
  Backspace, Delete, Left/Right, Home/End, Up/Down for earlier commands,
  Enter to submit, Tab to accept the top suggestion. It has a blinking caret
  (a Swing timer, like the typewriter) and keeps focus while it is active.
- It does not know what a command is. It asks an optional `InputAssist` for
  suggestions and word colours, and tells `SubmitListener`s what was entered.
  Without an assist it is a plain text box (useful for "What is your name?").

### 4. Commands (`engine.story.command`, `components.CommandProcessor`)

- A `Command` is a class with a name, its verb words and synonyms (`go`,
  `move`), the objects it accepts (none, a fixed list like directions, or a
  list it computes, like the items in the room) and `execute(ParsedCommand,
  CommandContext)`. Games add commands by writing a class.
- `CommandParser` turns "move north" into verb + object using a `Vocabulary`
  of words and synonyms (`toe` and `frog` are the same object). Shortcuts map
  a whole phrase to a command (`north` → `go north`). Case and extra spaces
  don't matter.
- `CommandProcessor` is the component that owns the commands of a game. It
  implements `InputAssist`, so the input box gets for free:
  - suggestions: verbs that start with what is typed, then objects that fit
    the verb right now (only exits that exist, only items you can take);
  - colours: known verb, known object, and unknown words in red.
- Unknown input gets a fixed reply ("I don't understand that.").
- `CommandButton` is a small component next to a `UIButtonComponent`: on a
  click it submits its `command` text to the processor. Typing and clicking
  are the same path. With `hideWhenUnavailable` on, the button hides itself
  while its command can't run (a "North" button in a room with no north
  exit), so exit buttons follow the room without game code. (Builder's call.)

### 5. Story log (`engine.story.StoryLog`, `components.UIStoryLogComponent`)

- `StoryLog` is the model: a list of entries, each with a speaker (player or
  narrator) and text. It tells `StoryLogListener`s about new entries and has
  a size limit (default 500 entries).
- `UIStoryLogComponent` draws it: word wrap that keeps `\n` line breaks and
  blank lines, player lines in their own colour with a `>` prompt, the newest
  narrator entry typed out, mouse wheel and Page Up/Down to scroll back. When
  scrolled up, new text doesn't yank the view down; a marker shows there is
  more below.
- The log saves through `GameSave` like any script field.

### 6. World and rooms (`components.WorldComponent`, `components.RoomComponent`)

- `WorldComponent` sits on the hub object (keep on load). In the inspector:
  the rooms (room name → scene file), the start room, and the items (name,
  nouns, the room it starts in, the text shown when it lies in a room).
- At runtime it holds the current room, where each item is (a room or the
  player's inventory), visited rooms, and game variables (`set`/`get` of
  string, int or boolean flags, e.g. `poster_defaced`).
- `RoomComponent` sits in each room scene: the room's name, its exits
  (north/south/east/west → room name; a missing exit means no corridor, so
  one-way corridors are just an exit on one side), its description and an
  optional first-visit description.
- Going through an exit asks `SceneLoader` to load that room's scene. The swap
  happens between frames, as it does today. In `onSceneLoaded` the World finds
  the new scene's `RoomComponent` and describes the room into the log: first-visit or
  normal description, then the items lying there.
- Rooms with situational text (the cauldron room, the poster) add a script
  that implements `RoomDescriber` and returns the text for the current state.
- The World tells `WorldListener`s about rooms entered, items taken and
  dropped, so game rules (score, winning) are scripts listening for those.
- Built-in commands that work with any World: GO/MOVE + direction and the bare
  directions, LOOK, TAKE, DROP, INVENTORY. The World registers them on the
  `CommandProcessor` it is linked to.
- The World saves its state (current room, item places, visited rooms,
  variables) through `GameSave`.

### 7. The Macbeth sample

- A hub scene with the World, the log, the input box and a row of buttons
  (exits that exist, LOOK, INVENTORY, SCORE), all keep-on-load.
- Every room scene contains the hub prefab, so any room can be played on its
  own in the editor; during a playthrough the kept hub wins and the copy is
  dropped. A `RoomComponent` with no World in the scene does nothing.
- Ten room scenes with the PDF's map, items and texts. Rooms 3, 4, 5, 6 and 8
  get new descriptions in the same spirit.
- Small game scripts: the score (1 point per item in room 1, 1 per room
  visited), the win check, the witches' and the poster's changing text,
  SCORE, QUIT, SAVE and RESTORE (through `GameSave`), and asking for the
  player's name on a new game, saved with `save("name", player)` and loaded
  with `load(player)` next time. That shows Rimach's example end to end.
- Lives in its own folder (`samples/macbeth/` with its scenes and scripts),
  so main stays the engine with a sample next to it, not a game in the
  engine's folders.

## Build order

Each step lands on main as its own commit with its tests, and the docs
(README, ENGINE_GUIDE, ARCHITECTURE) are updated in the same commit.

1. Keep on load.
2. `GameSave`.
3. Typed input in `InputManager` and the plain `UITextInputComponent`.
4. `StoryLog` and `UIStoryLogComponent`.
5. Commands, `CommandProcessor`, `CommandButton`, suggestions and colours.
6. `WorldComponent`, `RoomComponent` and the built-in adventure commands.
7. The Macbeth sample, played through with screenshots.

## Left to the builder

- Exact colours, fonts and layout of the log and input box (they follow the
  current UI components' style and the 768x432 design resolution).
- How the suggestion list is drawn (a list above the input box, at most 5).
- Names of private classes and helper methods.
- The new room texts for rooms 3, 4, 5, 6 and 8.
- `saves/` sits in the working directory: the repo when run from the editor,
  the game folder for an exported game.
