# Pocket Office — FreeCell

Offline FreeCell for the Gemini PDA, hosted by the [Pocket Office launcher](https://github.com/tader/pocket-office-launcher).

Four free cells, eight columns, suit foundations, legal sequence moves, tap/drag and keyboard controls, hints, conservative safe-home moves, numbered deals, restart, and automatic session saving with 200 undo/redo steps. Numbered deals use a stable Pocket Office shuffle, not Microsoft deal numbering. Hints suggest legal moves; they are not a solver or a guarantee of solvability.

## Build and test

Clone `pocket-office-toolkit` beside this checkout. With JDK 17 and Android SDK 36 configured:

```sh
cd android
./gradlew :freecell:testDebugUnitTest :freecell:assembleDebug :play:assembleDebug
```

This produces an AAR and the optional standalone game APK at `play/build/outputs/apk/debug/play-debug.apk`. The standalone app uses package `nl.tader.pocketoffice.freecell` and keeps its saves separate from the suite. Use the launcher to build the integrated suite APK. The app has no network or native-core dependency. Playing-card art is drawn in code, with no external artwork.

## Controls

Tap a card/run, then its destination, or drag. Use arrows to navigate, Enter/Space to pick/place, 1–8 for columns, A–D for free cells, F to send a card to its foundation, H for a hint and Esc to cancel. Ctrl+Z/Y undo/redo, Ctrl+N deals a new game, Ctrl+R restarts the current deal, and Ctrl+H sends safe cards home. Menus provide deal selection and rules. Replacing an in-progress game requires confirmation.

Cards stack down in alternating colours; foundations build up by suit. A sequence can move only when `(empty free cells + 1) × 2^(usable empty columns)` provides enough space; the empty destination column is not counted as temporary storage. Foundations are final except through Undo. Rules reference: [PySol FreeCell](https://pysolfc.sourceforge.io/doc/rules/freecell.html).

## Automation

CI checks each branch and pull request. Release Please delivers versioned AARs with checksums. See the [CI/CD documentation](https://github.com/tader/pocket-office-launcher/blob/main/docs/ci-cd.md).
