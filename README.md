# ImgEdt

**Open source, GPU-accelerated photo editor for Android**

[Website](https://k1monfared.github.io/imgedt/) | [Documentation](https://k1monfared.github.io/imgedt/wiki/) | [Download APK](https://github.com/k1monfared/imgedt/releases/latest) | [Changelog](CHANGELOG.md)

**Status**: Beta | **Version**: 0.6.0 | **License**: GPL v3 | **Min Android**: 5.0+

---

## What is ImgEdt?

ImgEdt is a standalone Android photo editing application built from scratch with a focus on real-time performance and clean architecture. The image processing pipeline runs entirely on the GPU using OpenGL ES 2.0 fragment shaders, delivering instant visual feedback as you adjust parameters.

The project has two goals:

- Be a useful standalone photo editor that respects user privacy (no ads, no tracking, no network permissions)
- Serve as a reusable Android library (AAR) that other developers can embed in their own apps

---

## Features (v0.6.0)

### Tune (GPU-accelerated)

Changes appear instantly as you drag. Hold the photo to compare with the original.

| Parameter | Technique |
|-----------|-----------|
| Enhance | Histogram-based local contrast (CDT) baked into the tone lookup texture |
| Exposure | Gamma curve power function |
| Contrast | Center-relative linear scaling |
| Saturation | Luminance-weighted desaturation mix |
| Warmth | YUV color shift with luma-dependent curve |
| Fade | Polynomial curve that lifts blacks |
| Highlights | Power curve on bright tones with white target interpolation |
| Shadows | Power curve on dark tones with black target interpolation |
| Vignette | Radial distance with sigmoid falloff |
| Grain | 3D Perlin noise with luma-dependent density |
| Sharpen | Laplacian edge enhancement (separate pass) |

- **Tint**: Eight colors each for shadows and highlights, as the last two rows of the list
- **Curves**: five-point curves for all channels together and for red, green and blue, drawn over the photo
- **Blur**: radial or linear, placed by dragging, sized by pinching, linear band turned by twisting
- The Adjust, Blur and Curves icons above the list switch between the three; the sliders drag only from their knob, and a cut-off row, a fade and a scroll bar show that the list goes on

### Crop and Rotate

- Perspective: vertical, horizontal and shear dials beside rotate, zooming in so no empty corners show
- Corners: drag four dots onto a page, sign or painting to flatten it, in about its real proportions (after Zhang and He, "Whiteboard scanning and image enhancement")
- Auto: sets rotate, vertical and horizontal from the straight lines in the photo (a small line finder after the LSD method, written for this app, no added libraries)
- 13 aspect ratios: Free, Original, Square, 3:2, 2:3, 4:3, 3:4, 5:4, 4:5, 7:5, 5:7, 16:9, 9:16
- Rotate wheel from -90 to +90 degrees, with flips left to right and top to bottom at its left and 90-degree turns at its right
- Expand mode: allow black areas when rotating, or zoom to fill the frame
- Pinch-to-zoom and pan
- Reset each tool by itself, or all at once, with a button for each. Tools in effect are shown in blue
- Crops are made from the full-resolution photo (up to 4096 px on the long side)

### Draw

- Brushes: pen, arrow, marker, neon, blur, censor and eraser. Pinch to zoom while drawing
- Shapes: rectangle, ellipse, star and arrow, outlined or filled
- Text with four styles (plain, outline, frame, soft frame), four fonts and three alignments
- Emoji stickers
- Shapes, text and stickers can be moved, resized, turned, mirrored and deleted until you press Done. Text and stickers have two handles, and two fingers also resize and turn them
- Tap selected text to edit it. Separate icons clear all drawings or delete all texts
- 14-color palette plus a custom color picker; the circle in the tool row and the brush icon show the color in use
- Size set with a wedge slider on the left edge, with a preview dot while you drag
- Unlimited undo and redo, and everything drawn stays editable when you open Draw again (until a crop)
- Drawings sit on their own layer above the photo, so adjustments never recolor them

### Text from a photo

- Read the whole photo, or only the text inside a box that you draw, move, size and turn to follow a slanted line
- Several numbered boxes, each read as its own part; pinch to zoom in on small text
- Every part found, in any font or size, is outlined on the photo; the text is copied at once and listed, each part with its own copy button, or all of them one per line
- Texts are kept with the photo, to read again, change, copy or delete, from the text screen or Texts in the editor's menu
- Runs on the phone with Tesseract 5 and its best English model (tessdata_best). The photo is cleaned first (light evened out, a dark screen turned over, contrast stretched), parts the reader isn't sure of are dropped, and O or l read among digits become 0 or 1. Nothing is sent anywhere

### App

- Gallery of your photos by date taken, in three views: Browse (folders), Albums side by side, or All photos. Pinch to show 2 to 6 across
- Select whole albums, then edit, move, delete or share their photos
- Edit together: adjust several picked photos at once, previewing each, with undo and redo
- Move picked photos to a folder or a new album, picked from tiles sorted by name. These are real folders under Pictures, so other apps see them too
- Undo after a move or a delete (the delete on Android 11 and later), rename an album, and a date button for album names
- In All photos, a colored dot shows which album a photo is in
- Copy a photo's adjustments, tints, blur and curves, and paste them onto one photo from the editor or onto many from the gallery, with undo and redo. Crop and drawings are not copied
- Tap a photo to edit it; a pencil mark shows the photos you've edited
- Long press a photo to start picking, then tap circles or slide across several. Share them, save copies or delete them. In the editor, drag the picked thumbnails to reorder them
- A short guided tour of the gallery the first time you see your photos, and of the editor the first time you open one. Skip it, or replay it from Settings
- A Settings tab: About (version, source code, report an issue), "Media management" so saving and deleting do not ask each time, backup, the tour, and Support
- Edits save by themselves when you leave a photo. There is no Save button (JPEG quality 95, PNG and WebP keep their type). Edited files keep the date taken, camera and location. A shared edit of one photo leaves the location out
- The original and every step are kept in the app, so Undo and Redo work at any later time and Original brings the untouched photo back
- Save a copy makes a new photo named after the original with -e1, -e2 and so on. Types that can't be rewritten, such as HEIC, photos shared from other apps, and a refused save all go into a copy
- A caption for each photo, written into JPEG and PNG files so it stays after uninstalling and other apps can read it. WebP captions stay in the app. Uninstalling loses the undo history and stored originals unless you choose to keep the app's data (Android 10 and later)
- Export backup and Import backup in Settings. The backup holds the edit history and captions, plus the original photos if you tick them. Photos are matched by their exact contents, and no photo is changed. Without originals, edits can be redone on the unedited photo. An already edited photo gets its caption only
- Metadata, in the three dot menu: for one photo a window lists everything stored in it, with Delete and Scramble (a random place, date and camera) at the top. For a selection it shows the two buttons and how many photos are original, scrambled or erased
- Thumbnails show a broom at the top left for erased metadata and crossed arrows for scrambled. The app keeps this note itself: it is lost if the app and its data are removed, and it is not part of the exported backup
- Delete photos (Android 11 and later move them to the trash)
- Swipe left or right for the next photo, swipe down to close, pinch or double tap to zoom, hold to see the original, tap to hide the controls
- Drag the date handle on the right edge to jump through the gallery by month
- Receives one or several photos shared from other apps (Share, Edit, Open with)
- Without photo access, "Choose photos" opens the system photo picker, which needs no permission
- No network permission, no ads, no tracking
- Few libraries, all FOSS: AndroidX ExifInterface, metadata-extractor, the Kotlin library, Tesseract4Android for reading text, and the metadata stripper from EXIF Remove (see [THIRD_PARTY.md](THIRD_PARTY.md))

### Not included yet

- Skin smoothing
- Reading handwriting, and languages in scripts other than the Latin alphabet

---

### Permissions

| Permission | Why | When |
|---|---|---|
| `READ_MEDIA_IMAGES` (Android 13+), `READ_EXTERNAL_STORAGE` (Android 12 and earlier) | Only to show the gallery grid on the home screen | Asked once on first launch; the app works without it |
| `READ_MEDIA_VISUAL_USER_SELECTED` (Android 14+) | Lets you allow only some photos instead of all of them | Same prompt as above |
| `ACCESS_MEDIA_LOCATION` (Android 10+) | Keeping the location in the stored original, and saving without a question when Media management is on | With photo access; Android shows no extra prompt on recent versions |
| `WRITE_EXTERNAL_STORAGE` (Android 10 and earlier) | Saving an edit over the photo, or as a copy in Pictures/ImgEdt | Once, the first time you save |
| `MANAGE_MEDIA` "Media management" (Android 12+) | Saving over and deleting photos without Android asking about each one | Suggested on the first run, the first save and the first delete, once each, and available in the Settings tab. You turn it on in Android's settings, and without it Android asks per photo |

If you say no, "Choose photos" opens the system photo picker and photos shared from other apps still open, because both come with their own one-time access.

## Technical Overview

### Architecture

ImgEdt is a two-module Gradle project:

- **app/** (`com.imgedt.app`): Gallery, picking several photos, and receiving photos from other apps. Launches the editor.
- **editor/** (`com.imgedt.editor`): The editor library. Contains all editing logic, UI, shaders, and activities. Designed to eventually be distributed as a standalone AAR.

All UI is built programmatically in Java (no XML layouts). This keeps the codebase compact and makes the rendering pipeline easier to follow.

### Filter Pipeline

The rendering happens on a dedicated `HandlerThread` with its own EGL context:

1. **Source upload**: the photo is uploaded as a GL texture, scaled to the preview size
2. **Pass 1 (Sharpen)**: unsharp mask via neighboring texel sampling
3. **Pass 2 (Tools)**: one fragment shader applies all adjustments, tint and a 256x1 tone lookup texture that holds curves and enhance
4. **Blur (optional)**: downscale to 512 px, two rounds of separable Gaussian blur, then a radial or linear mix with the sharp image
5. **Composite**: the drawing layer is blended on top and the result is shown on a `TextureView`

For saving, the same chain runs at full resolution (up to the GPU's texture limit) into an offscreen framebuffer, and `glReadPixels` gives rows top-down because the offscreen passes copy the photo straight through. Only the on-screen pass flips the image to match the screen's orientation.

### Crop System

- `CropAreaView`: Draws the crop overlay (dimmed surround, rule-of-thirds grid, corner handles) and handles resize touch events with aspect ratio constraints
- `CropView`: Displays the image with `Matrix`-based transformations via `ScaleGestureDetector`. Enforces a content-covers-frame constraint after gesture release.
- `CropRotationWheel`: Horizontal drag-to-rotate control with tick marks and snap-to-zero
- `Homography`, `Perspective`: the perspective math, applied between the photo and the pan and zoom
- `CornersView`: four draggable dots with a magnifier
- `LineFinder`, `AutoPerspective`: find straight edges and solve for the dials

### Paint System

- Every stroke, shape, text and sticker is stored as a vector `DrawOp` in photo coordinates
- `PaintView` draws them over a fitted photo and keeps a screen-size cache for fast redraws
- On Done, `OverlayPainter` draws every op onto a full-resolution transparent layer
- The layer travels with the photo through crop and is composited after the filters

### Tech Stack

| | |
|---|---|
| Language | Java |
| Min SDK | API 21 (Android 5.0) |
| Target SDK | API 35 |
| Build | Gradle 8.7, AGP 8.6.1 |
| Rendering | OpenGL ES 2.0 via EGL |
| Runtime dependencies | AndroidX ExifInterface, metadata-extractor, Kotlin library, Tesseract4Android |
| CI/CD | GitHub Actions (build, JVM tests, emulator tests) |

---

## Roadmap

### Near Term
- Test on more physical devices
- F-Droid submission
- Skin smoothing (multi-pass high-pass filter with mask)

### Medium Term

### Long Term
- Package editor module as standalone AAR for library distribution
- Video frame editing

---

## Building

### Requirements
- Android SDK (platform 35, build tools 36.1.0)
- Android NDK r27c (27.2.12479018) and CMake 3.22.1, which Gradle installs itself if the SDK licenses are accepted
- JDK 17 or later

### Build and Install

The text reader's engine, Tesseract4Android, is built from its source in the `third_party/tesseract4android` submodule, the same way F-Droid builds it, so clone with submodules. The first build compiles it and takes several minutes.

```bash
git clone --recurse-submodules https://github.com/k1monfared/imgedt.git
cd imgedt
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

### Releases

APKs are published on [GitHub Releases](https://github.com/k1monfared/imgedt/releases). `bash scripts/publish.sh` tests, builds and signs the version in `app/build.gradle` on the owner's computer, using `release.sh` from the [k1pp](https://github.com/k1monfared/k1pp) kit, and uploads the APK to a GitHub release. The signing key is never stored on GitHub.

For automatic updates on your device, use [Obtainium](https://github.com/ImranR98/Obtainium) pointed at this repository.

---

## Contributing

Contributions are welcome. Here is how to get involved.

### Getting Started

1. Fork the repository
2. Create a feature branch from `master`
3. Make your changes and ensure `./gradlew assembleDebug` passes
4. Submit a pull request with a clear description of what you changed and why

### What to Work On

- Check the [Roadmap](#roadmap) for planned features
- Bug reports and fixes are always appreciated
- UI/UX polish
- Performance optimizations, especially for the GL pipeline on lower-end devices
- New brush types or filter effects

### Code Conventions

- **Java, not Kotlin**, to match the existing codebase
- All UI is built programmatically (no XML layouts)
- New image processing should use GLSL shaders where possible for GPU acceleration
- Follow existing patterns: `FilterShaders` for shader source strings, `FilterRenderer` for the GL pipeline, `FilterParams` for parameter mapping

### Pull Request Guidelines

- One feature or fix per PR
- Include a description of what the change does and how to test it
- If adding a new filter parameter, document the shader math and the slider-to-uniform mapping
- Run `scripts/run-smart-tests.sh --all` before pushing. CI also runs the device tests on an emulator, but test on a physical device when you change rendering or touch handling

---

## Project Structure

```
imgedt/
├── app/
│   └── src/main/java/com/imgedt/app/
│       ├── MainActivity.java           # Gallery grid, views, picking, share, move, paste, delete, settings
│       ├── SelectionActivity.java      # Receives photos shared from other apps
│       └── gallery/                    # MediaStore query, folders, thumbnails, date handle
├── editor/
│   └── src/main/java/com/imgedt/editor/
│       ├── EditorActivity.java         # Main editor: tools, history, caption, gestures
│       ├── PhotoHistory.java           # Keeps each photo's original and history in app storage
│       ├── SaveQueue.java              # Writes photos from their history in the background
│       ├── history/                    # Edit steps, undo and redo
│       ├── CopyName.java               # -e1, -e2 names for copies
│       ├── Picks.java                  # The picked photos, shared by gallery and editor
│       ├── SelectionModel.java         # Pick order
│       ├── SaveConsent.java            # Android's questions before a photo changes
│       ├── Deleter.java                # Deleting photos
│       ├── Mover.java                  # Moving photos between folders
│       ├── WriteAccess.java            # One question for leave to change many photos
│       ├── EditClipboard.java          # The copied edits
│       ├── Paster.java                 # Previewing and pasting them
│       ├── ManageMedia.java            # Android's "Media management" access
│       ├── NeighborCache.java          # Preloads the photos a swipe can reach
│       ├── PhotoWriter.java            # Writes over a photo, asking Android for consent when needed
│       ├── PhotoNavigator.java         # The gallery's order, for swiping to the next or previous photo
│       ├── ToolSlider.java             # Value slider
│       ├── TuneToolRow.java            # One slider row in the Adjust list
│       ├── TintToolRow.java            # Tint color row in the Adjust list
│       ├── RadioDot.java               # Round radio button
│       ├── EditSession.java            # The photo and drawing layer shared by the screens
│       ├── ImageUtils.java             # Decoding, EXIF orientation, saving
│       ├── Backup.java                 # Export and import of history and captions
│       ├── MetadataDialog.java         # See, delete or scramble metadata
│       ├── tour/                       # The guided tour
│       ├── ocr/                        # Text from a photo: screen, turned box, Tesseract runner
│       ├── ShareProvider.java          # Shares the edited photo with other apps
│       ├── ShareIntents.java           # Builds and reads share intents for one or several photos
│       ├── CurvesView.java             # Curves editor, drawn over the photo
│       ├── BlurControlView.java        # Blur position, size and angle handles
│       ├── Ui.java                     # Small helpers for code-built UI
│       ├── filter/
│       │   ├── FilterShaders.java      # All GLSL shader source code
│       │   ├── FilterRenderer.java     # OpenGL pipeline (EGL, textures, passes)
│       │   ├── FilterParams.java       # Slider-to-uniform conversion
│       │   ├── CurveChannel.java       # One curve channel
│       │   └── ToneLut.java            # Curves and enhance lookup texture
│       ├── crop/
│       │   ├── CropActivity.java       # Crop screen with ratios and controls
│       │   ├── CropView.java           # Image pan/zoom/rotate gestures, full-size crop
│       │   ├── CropAreaView.java       # Crop overlay with draggable handles
│       │   ├── CropRotationWheel.java  # Rotate and perspective wheel
│       │   ├── CropState.java          # Transform state
│       │   ├── Homography.java         # 3 by 3 perspective transforms
│       │   ├── Perspective.java        # Dials, four corners and real proportions
│       │   ├── CornersView.java        # Drag the four corners
│       │   ├── LineFinder.java         # Straight edges in a photo
│       │   └── AutoPerspective.java    # Dial settings from those edges
│       └── paint/
│           ├── PaintActivity.java      # Draw screen with tools and options
│           ├── PaintView.java          # Vector drawing, entities, undo and redo
│           ├── SizeSlider.java         # Brush size wedge on the left edge
│           ├── DrawOp.java             # Strokes, shapes, text and stickers
│           ├── OverlayPainter.java     # Draws ops on a canvas
│           ├── ColorPicker.java        # Palette and custom color dialog
│           └── StickerPicker.java      # Emoji sticker dialog
├── k1pp/                               # About and Support sections shared with the author's other apps
├── fastlane/                           # Store texts and screenshots for F-Droid
├── fdroid/                             # F-Droid build recipe
├── tesseract/                          # Builds Tesseract4Android from source, reproducibly
├── third_party/tesseract4android/      # Tesseract4Android 4.9.0 (git submodule)
├── scripts/                            # Publishing, wiki build, tests
├── docs/
│   ├── index.html                      # GitHub Pages site
│   ├── wiki-src/                       # Documentation text, in loglog
│   └── wiki/                           # Built documentation pages
├── .github/workflows/
│   ├── build.yml                       # CI: build, tests and emulator tests on every push
│   └── prerelease.yml                  # Debug APK for test tags
├── CHANGELOG.md
└── LICENSE                             # GNU GPL v3.0
```

---

## License

ImgEdt is licensed under the **GNU General Public License v3.0** (GPL-3.0).

### Why GPL v3?

GPL v3 provides copyleft protection and adds clearer language around patents, anti-circumvention, and compatibility with other modern free licenses.

### What this means for contributors

All contributions to ImgEdt will be licensed under GPL v3. You can freely use, modify, and distribute ImgEdt, but any distributed derivative must also be GPL v3 and include source code.

### What this means for users

You will always have access to the full source code. You can build the app yourself from source at any time. No one can take this project proprietary.

### Embedding the editor library

If you embed the editor library (AAR) in your own app, your app must also be GPL v3 compatible.
