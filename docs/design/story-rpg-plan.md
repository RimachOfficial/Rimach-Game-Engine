# Story RPG support Implementation Plan

**Goal:** Make main able to build a typed-and-clicked text adventure (the Macbeth adventure) out of decoupled engine components.

**Architecture:** Models and services without drawing live in `engine.story`, `engine.story.command` and `engine.save`; components the editor attaches live in `components`. Objects marked keep-on-load (World, log, input box, buttons) ride along when `SceneLoader` swaps room scenes. Everything reacts to events or runs inside the frame that already runs; the only extra thread is the save writer, which sleeps on a queue.

**Tech Stack:** Java 17, Swing/Java2D, Gson 2.14 (records supported), custom test runner `testScripts.TestRunner`.

**Spec:** `docs/design/story-rpg-design.md`

## Global Constraints

- Java 17, Gson only, built by `./build.sh`, tested by `./build.sh --run-tests`; all 1378 existing checks keep passing.
- TDD: each task's test class is written first and seen to fail (compile failure counts) before code.
- Each task is one commit on main, authored by Rimach. Docs (README, docs/ENGINE_GUIDE.md, docs/ARCHITECTURE.md) updated in the task that lands the feature.
- No polling or busy-waiting; no new thread except the save writer.
- New test classes are registered in `TestRunner.main` like the existing ones.

## Review Focus

1. A save file that is corrupt or half-written: `GameSave` warns once and treats the slot as empty instead of throwing (Task 2 test `testACorruptSaveFileIsTreatedAsEmpty`).
2. Holding Backspace or an arrow key: auto-repeat must keep editing, unlike game keys (Task 3 test `testHeldBackspaceKeepsDeleting`).
3. A story text with `\n`, blank lines and a word longer than the box: kept, kept, hard-broken (Task 4 test `testLayoutKeepsLineBreaksAndBreaksLongWords`).
4. Mixed case and extra spaces in commands (`  Go   NORTH `) parse the same as `go north` (Task 5 test `testCaseAndSpacesDoNotMatter`).
5. Walking a one-way corridor and trying to come back says there is no way, and does not load a scene (Task 6 test `testOneWayCorridor`).

---

### Task 1: Keep on load

**Files:**
- Modify: `src/engine/GameObject.java` (field `keepOnLoad`), `src/engine/SceneLoader.java` (`keepOnLoad`, carry-over in `applyPending`), `src/engine/ScriptHooks.java` (`notifySceneLoaded`), `src/main/PropertiesWindowPanel.java` (checkbox next to the object's active toggle, if the panel has one; else skip)
- Create: `src/engine/SceneLoadListener.java`
- Test: `src/testScripts/TestKeepOnLoad.java`

**Interfaces:**
- Produces: `boolean GameObject.isKeepOnLoad()`, `void GameObject.setKeepOnLoad(boolean)`; `static boolean SceneLoader.keepOnLoad(GameObject obj)` (false + one log line for a child object); `interface SceneLoadListener { void onSceneLoaded(Scene scene); }`; `static void ScriptHooks.notifySceneLoaded(Scene scene)`.

Order inside `applyPending` after a successful load: take kept top-level objects out of `played`; drop loaded top-level keep-on-load objects whose names match a kept one; `notifyPlayStopped(played)`; `prepareLocalPlay(loaded)`; `notifyPlayStarted(loaded)` (kept not yet in it); add kept objects to `loaded`; `EngineContext.initialize`; `notifySceneLoaded(loaded)`; host.

- [ ] Write `TestKeepOnLoad` with: `testAKeptObjectIsCarriedIntoTheLoadedScene` (same instance found in new scene), `testItsChildrenComeWithIt`, `testUnmarkedObjectsStayBehind`, `testTheLoadedCopyOfAKeptObjectIsDropped`, `testASameNamedObjectThatIsNotKeptStays`, `testKeptScriptsAreNotToldPlayStoppedOrStarted`, `testSceneLoadListenersHearTheNewScene` (kept and loaded scripts both), `testAReloadCarriesKeptObjectsToo`, `testKeptObjectsKeepUpdatingAfterTheLoad`, `testScriptsCanMarkAnObject`, `testAChildCannotBeKeptAlone`, `testKeepOnLoadIsSavedAndOldScenesDefaultToFalse`.
- [ ] Run `./build.sh --run-tests` → compile failure.
- [ ] Implement.
- [ ] Run → all pass. Commit "Let objects survive a scene load (keep on load)".

### Task 2: GameSave

**Files:**
- Create: `src/engine/save/GameSave.java` (static facade), `src/engine/save/SaveSlot.java` (in-memory slot + file IO), `src/engine/save/SaveWriter.java` (one daemon thread, `LinkedBlockingQueue`), `src/engine/save/LoadListener.java`
- Test: `src/testScripts/TestGameSave.java`

**Interfaces:**
- Produces: `GameSave.setDirectory(String dir)` (default `"saves"`), `useSlot(String)`, `boolean save(String field, GameObject obj)`, `boolean save(GameObject obj)`, `boolean load(GameObject obj)`, `boolean hasSave(GameObject obj)`, `void delete(GameObject obj)`, `void flush()`, `void forgetMemory()` (tests: next use reads disk). `interface LoadListener { void onLoaded(); }` called on each script that got fields from `load`.
- File: `<dir>/<slot>.json` = `{"objects":{"<objectName>":{"<scriptClassName>.<field>": <json>}}}`; written to `<slot>.json.tmp` then moved with `ATOMIC_MOVE`/`REPLACE_EXISTING`.
- Fields: public or not, non-static, non-transient, declared on the script's class or superclasses; values written with Gson using the field's generic type.

- [ ] Write `TestGameSave`: `testSaveThenLoadRestoresAField` (save on one object, load into a fresh object of the same name), `testSavingOneFieldStoresOnlyThatField`, `testSavingAnObjectStoresAllItsFieldsButTransientOnes`, `testHasSave`, `testSavesSurviveARestart` (flush, forgetMemory, load), `testSlotsAreSeparate`, `testAnUnknownFieldStoresNothing`, `testLoadingAnUnsavedObjectChangesNothing`, `testListsMapsNumbersAndBooleansRoundTrip`, `testDeleteForgets`, `testLoadListenersAreCalled`, `testNoTempFileIsLeft`, `testACorruptSaveFileIsTreatedAsEmpty`.
- [ ] Run → fail. Implement. Run → pass. Commit "Add GameSave: save and load script fields of game objects".

### Task 3: Typed input

**Files:**
- Modify: `src/engine/InputManager.java` (typed text, edit keys with auto-repeat, wheel; implements `MouseWheelListener`), `src/main/GamePanel.java` and `src/main/StandalonePlayer.java` (register wheel listener, disable focus traversal keys so Tab arrives)
- Create: `src/engine/story/InputAssist.java`, `src/engine/story/Suggestion.java` (record `(String text, String label)`), `src/engine/story/WordSpan.java` (record `(int start, int end, WordKind kind)`), `src/engine/story/WordKind.java` (enum `VERB, OBJECT, UNKNOWN`), `src/engine/story/SubmitListener.java`, `src/components/UITextInputComponent.java`
- Test: `src/testScripts/TestTextInput.java`

**Interfaces:**
- Produces: `String InputManager.typedText()` (printable chars typed since last frame, in order); `List<Integer> InputManager.editKeys()` (every key press incl. auto-repeat this frame, in order); `int InputManager.wheelRotation()` (sum this frame). `interface InputAssist { List<Suggestion> suggest(String text); List<WordSpan> classify(String text); }` — `Suggestion.text` is the whole new input. `interface SubmitListener { void submitted(String text); }`. `UITextInputComponent`: `getText()`, `setText(String)`, `getCaret()`, `addSubmitListener`, `setAssist(InputAssist)`, `getSuggestions()`, `public boolean focused = true`, `public String placeholder`, layout/colour fields like `UIButtonComponent`, `screenSpace`.

- [ ] Write `TestTextInput`: `testTypedTextIsLatchedPerFrame`, `testControlCharactersAreNotText`, `testWheelIsLatchedPerFrame`, `testTypingInsertsAtTheCaret`, `testHeldBackspaceKeepsDeleting`, `testCaretKeys` (Left/Right/Home/End/Delete), `testEnterSubmitsAndClears`, `testEmptyEnterSubmitsNothing`, `testUpAndDownWalkEarlierCommands`, `testTabAcceptsTheTopSuggestion`, `testWithoutAnAssistTabDoesNothing`, `testAnUnfocusedBoxIgnoresTyping`.
- [ ] Run → fail. Implement. Run → pass. Commit "Add a typed text input box".

### Task 4: Story log

**Files:**
- Create: `src/engine/story/StoryLog.java` (+ nested `enum Speaker { PLAYER, NARRATOR }`, `record Entry(Speaker speaker, String text)`), `src/engine/story/StoryLogListener.java`, `src/engine/story/LogLayout.java` (pure wrap function), `src/components/UIStoryLogComponent.java`
- Test: `src/testScripts/TestStoryLog.java`

**Interfaces:**
- Produces: `StoryLog(List<Entry> backing)`, `narrate(String)`, `player(String)`, `entries()`, `addListener`, `setLimit(int)` (default 500, drops oldest), `clear()`. `LogLayout.wrap(List<Entry>, FontMetrics, int width) -> List<LogLayout.Line>` with `Line(String text, Speaker speaker)`. `UIStoryLogComponent`: saved field `public ArrayList<StoryLog.Entry> history`, `StoryLog log()`, `scrollBy(int lines)`, `isAtBottom()`, `hasMoreBelow()`; implements `LoadListener` to rebind the log after `GameSave.load`; newest narrator entry typed out with `TypewriterEffect`; player lines drawn as `> text` in their own colour.

- [ ] Write `TestStoryLog`: `testNarrateAndPlayerLinesAreKeptInOrder`, `testListenersHearNewEntries`, `testTheLimitDropsTheOldest`, `testLayoutKeepsLineBreaksAndBreaksLongWords`, `testScrolledUpTheViewStaysPut`, `testAtTheBottomTheViewFollows`, `testTheWheelScrolls`, `testTheLogSavesAndLoads` (through `GameSave`).
- [ ] Run → fail. Implement. Run → pass. Commit "Add the story log".

### Task 5: Commands

**Files:**
- Create in `src/engine/story/command/`: `Command.java`, `CommandContext.java`, `Vocabulary.java`, `ParsedCommand.java` (record `(Command command, String verb, String object, String input)`), `CommandParser.java`, `CommandListener.java`. Create `src/components/CommandProcessor.java`, `src/components/CommandButton.java`. Modify `src/components/UIButtonComponent.java` (`public boolean visible = true`: hidden buttons neither draw nor click).
- Test: `src/testScripts/TestStoryCommands.java`

**Interfaces:**
- `interface Command { String name(); List<String> verbs(); default boolean takesObject() {false} ; default List<String> objects(CommandContext c) {List.of()} ; default boolean canRun(ParsedCommand p, CommandContext c) {true}; void execute(ParsedCommand p, CommandContext c); }` — `objects` are canonical words.
- `interface CommandContext { void say(String text); <T extends ScriptObject> T find(Class<T> type); }`.
- `Vocabulary`: `addSynonyms(String canonical, String... words)`, `String canonical(String word)` (lower-cased; unknown → null).
- `CommandParser.parse(String input) -> Result` where `Result` is `ParsedCommand` or an error text: unknown verb → `"I don't understand that."`; object missing → `"<Verb> what?"` (e.g. "Take what?"); unknown object → `"I don't know what \"xyzzy\" is."`; object not in `objects()` → `"You can't <verb> that."`.
- `CommandProcessor implements ScriptObject, InputAssist, CommandContext, PlayStartListener, SceneLoadListener`: `register(Command)`, `vocabulary()`, `addShortcut(String phrase, String expansion)`, `submit(String input)` (writes the player line to the scene's `UIStoryLogComponent`, runs or replies), `boolean canRun(String input)`, `addCommandListener`, `addChangeListener(Runnable)` (fired after every submit and scene load). It wires every `UITextInputComponent` in the scene (assist + submit) on play start and scene load. Max 5 suggestions.
- `CommandButton`: `public String command`, `public boolean hideWhenUnavailable`; clicks submit to the scene's processor; on change events sets the sibling button's `visible`.

- [ ] Write `TestStoryCommands`: `testAVerbWithItsObjectRuns`, `testSynonymsAreTheSameWord`, `testShortcutsExpand`, `testCaseAndSpacesDoNotMatter`, `testErrorReplies` (four texts above), `testThePlayerLineAndTheReplyGoToTheLog`, `testSuggestionsCompleteVerbsThenObjects`, `testSuggestionsOnlyOfferObjectsThatFitNow`, `testWordsAreColouredByKind`, `testTheInputBoxIsWiredOnPlay`, `testAButtonSubmitsItsCommand`, `testAButtonHidesWhileItsCommandCannotRun`.
- [ ] Run → fail. Implement. Run → pass. Commit "Add commands with suggestions, colours and command buttons".

### Task 6: World and rooms

**Files:**
- Create: `src/components/WorldComponent.java`, `src/components/RoomComponent.java`, `src/engine/story/RoomDescriber.java`, `src/engine/story/WorldListener.java`, `src/engine/story/commands/` `GoCommand.java`, `LookCommand.java`, `TakeCommand.java`, `DropCommand.java`, `InventoryCommand.java`
- Test: `src/testScripts/TestWorld.java`

**Interfaces:**
- `WorldComponent` definition fields (scene JSON; set by scripts with `addRoom(name, scenePath)`, `addItem(name, roomText, startRoom, words...)`): `public ArrayList<Room> rooms`, `public String startRoom`, `public ArrayList<Item> items`. Saved state fields: `public String currentRoom`, `public HashMap<String,String> itemPlaces` (item → room name or `"@player"`), `public ArrayList<String> visited`, `public HashMap<String,String> variables`.
- Runtime API: `goTo(String room)`, `boolean move(String direction)`, `String currentRoom()`, `List<String> itemsIn(String room)`, `List<String> inventory()`, `boolean take(String item)`, `boolean drop(String item)`, `boolean isVisited(String room)`, `set(String key, Object value)`, `String getString(key)`, `int getInt(key)`, `boolean getBool(key)`, `void describeCurrentRoom()`, `addWorldListener`. Implements `PlayStartListener, SceneLoadListener, LoadListener`.
- `RoomComponent`: `public String roomName, north, south, east, west, description, firstVisitDescription`; `String exit(String direction)`.
- `interface RoomDescriber { String describe(WorldComponent world, String text); }` on room-scene scripts, applied in scene order.
- `interface WorldListener { default void roomEntered(String room, boolean firstVisit) {} default void itemTaken(String item) {} default void itemDropped(String item, String room) {} }`.
- Play start: if the scene has a `RoomComponent`, that room is current; else `goTo(startRoom)`. `onLoaded` (after `GameSave.load`) loads the saved current room's scene. Built-in commands are registered on the scene's `CommandProcessor` at play start: go/move/walk + north/south/east/west (shortcuts `n s e w north south east west`), look/l, take/get, drop, inventory/inv/i. Replies: no exit → `"You can't go that way."`; take not here → `"You don't see that here."`; drop not carried → `"You aren't carrying that."`; empty inventory → `"You are carrying nothing."`.

- [ ] Write `TestWorld` (scene files in a temp dir, real `GameLoopRunner.tick`): `testPlayStartsInTheRoomOfTheScene`, `testGoingThroughAnExitLoadsTheRoomScene`, `testOneWayCorridor`, `testFirstVisitAndLaterDescriptions`, `testItemsLyingInARoomAreListed`, `testTakeAndDropMoveItemsBetweenRoomsAndInventory`, `testDroppedItemsStayWhenYouComeBack`, `testDescribersChangeTheText`, `testVariables`, `testListenersHearRoomsAndItems`, `testTheWorldSavesAndLoadsItsState`, `testBuiltInCommandsAndTheirReplies`.
- [ ] Run → fail. Implement. Run → pass. Commit "Add World and Room components for text adventures".

### Task 7: The Macbeth sample and docs

**Files:**
- Create: sample under `samples/macbeth/` (scenes, scripts, README), a way to run it (`./run.sh` option or script), screenshots via a headless playthrough.
- Modify: README (move dialogue/save from "planned" to built), docs/ENGINE_GUIDE.md (story chapter), docs/ARCHITECTURE.md.
- Test: `src/testScripts/TestMacbethSample.java` — plays the PDF's full winning run through `CommandProcessor.submit` and checks room order, score 15 and the win text.

Game scripts: score, win check, QUIT, SCORE, SAVE/RESTORE, witches' and poster text (`RoomDescriber`), name prompt using `GameSave.save("name", player)` / `load(player)`, particle bursts (cauldron, thunder) from `ParticleEffectComponent` on world events.

- [ ] Write `TestMacbethSample` → fail. Build the sample → pass. Screenshots. Commit "Add the Macbeth adventure sample". Push.
