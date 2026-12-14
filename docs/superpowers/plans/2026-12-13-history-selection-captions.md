# History, selection, captions, delete: implementation plan

**Goal:** build the approved design.

**Spec:** `docs/superpowers/specs/2026-12-13-history-selection-captions-design.log`

**Architecture:** every change is an `EditStep` in a per photo `EditHistory` kept in app storage. Saving renders the current step from disk on a background queue, independent of the editor screen. A step stores the sliders, the crop layer, the flattened drawing base and the drawing operations, so the overlay is always derived and a stroke costs only a few bytes.

**Constraints:** no runtime libraries, minSdk 21, nothing committed or pushed without the user asking.

## Tasks

1. **History model** (`history/EditStep`, `history/EditHistory`, `history/DrawOpCodec`, `CopyName`), JVM tests first.
2. **Storage and saving** (`PhotoHistory` rewritten, `SaveQueue`), device tests for save, reopen, undo to the original.
3. **Editor on history**: undo, redo, commit on finger lift, Save a copy, no Done or Cancel.
4. **Selection and merged editor**: circles always on, slide to pick, pick count and strip, edit bubble, `SelectionActivity` reduced to a hand off for other apps.
5. **Captions**: field in the editor, stored in history, sent as text when sharing one photo.
6. **Delete**: trash on Android 11 and later, the two choices for edited photos.
7. **Viewer gestures**: pinch and double tap zoom, swipe down to close, tap to hide controls.

## Review focus

1. Leaving the app right after a change: the step is already stored and the write is retried.
2. Another app changed the photo: a new history starts, nothing is overwritten with stale pixels.
3. A photo that cannot be overwritten (HEIF, shared in, permission refused): edits go to one copy.
4. Undo past a crop: earlier strokes come back editable.
5. Swiping while the previous photo is still saving.
