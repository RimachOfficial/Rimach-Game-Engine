# Sample: In the Middle, a Cauldron Boiling

A small text adventure loosely based on Act IV, scene 1 of *Macbeth*: the three witches need five ingredients for their charm, and you explore ten rooms to bring them back to the cauldron. It follows the classic "Machine Problem 8" assignment, and it is the proof that the engine's story pieces are enough to make a game like it.

```bash
./samples/macbeth/play.sh
```

Or open any room scene (`samples/macbeth/scenes/roomN_scene.json`) in the editor and press Play. Every room holds a copy of the hub, so any room can be played on its own. After a `git pull`, run `./build.sh --user-scripts` so the editor uses the current game scripts.

## Playing

Type commands, or click the buttons. Typing suggests what can come next (Tab takes it) and colours words: green for a command, blue for something it understands here, red for what it doesn't.

| Command | Meaning |
|---|---|
| `go north`, `move north`, `north`, `n` (and south, east, west) | Walk through a corridor |
| `take eye`, `get frog` | Pick an ingredient up |
| `drop eye` | Put it down |
| `look` / `l` | Describe the room again |
| `inventory` / `i` | What you carry |
| `score` | One point per room visited and per ingredient at the cauldron (15 in all) |
| `save`, `restore` | Save the game, or go back to the save |
| `quit` | Leave the adventure |

Ingredients and their words: eye of newt (`eye`, `newt`), toe of frog (`toe`, `frog`), lizard's leg (`leg`, `lizard`), owlet's wing (`wing`, `owlet`), cat hair (`hair`, `cat`). Bring all five to room 1 to win.

The map, with its one-way corridors (from room 7 you can go north to room 2, but not back):

| Room | North | South | East | West |
|---|---|---|---|---|
| 1 The Witches' Cave | 3 | 8 | 6 | 5 |
| 2 Georgia, 1994 | | 2 | 3 | 2 |
| 3 The Blasted Heath | | 1 | 4 | 2 |
| 4 Glamis Castle | | 6 | 6 | |
| 5 Birnam Wood | | | 1 | 7 |
| 6 The Gallows Crossroads | 4 | 8 | 9 | 1 |
| 7 The Crunchy Frog Sketch | 2 | | | 5 |
| 8 The Owlery | | | 6 | |
| 9 The Kitchen Door | 6 | | | 10 |
| 10 The Dormitory Kitchen | | | 9 | |

## How it is built

Almost everything is engine components; the game itself is three small scripts.

- **Hub** (kept on load, in every room scene): `WorldComponent` (the rooms, the five items and where they start), `CommandProcessor`, `UIStoryLogComponent` and `MacbethGame`. Its children are the `UITextInputComponent`, the `Player` (`PlayerProfile`) and the buttons (`UIButtonComponent` + `CommandButton`; the compass buttons hide where there is no exit).
- **Each room scene**: a `RoomComponent` with the room's exits and text, a backdrop and a title. Room 1 also has the cauldron's `ParticleEffectComponent`s.
- **`src/userScripts/macbeth/MacbethGame.java`**: the rules. It asks the player's name and confirms it with `CommandProcessor.ask`, saves it with `GameSave.save("name", player)` and greets a returning player after `GameSave.load(player)`. It adds SCORE, SAVE, RESTORE and QUIT, defaces the Newt poster once the eye is taken (a `RoomDescriber`), and listens to the World: thunder (particles and a screen shake) when you enter the cave, and the cauldron boiling over when the fifth ingredient is dropped.
- **`PlayerProfile.java`** holds the player's name; **`MacbethText.java`** holds the long texts.

The scenes were written by `tools/BuildMacbethScenes.java` (how to run it is at the top of the file). The scene files are the game: edit them in the editor, or change the builder and run it again.

The room texts for rooms 1, 2, 7, 9 and 10 come from the assignment; rooms 3, 4, 5, 6 and 8 were written for this sample.
