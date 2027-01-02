# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Text from a photo, with the new T button in the editor. Read the whole photo, or draw a box around some text, turn it with its knob or two fingers to follow a slanted line, and read only that. Every part found, in any font, is outlined and copied, with a blank line between parts, and shown so a part of it can be selected
- Several boxes: the plus keeps a box and starts another, and reading gives a list with a copy button for each part, or all of them one per line. Pinch to zoom in on small text while placing boxes
- Texts are kept with the photo. The text screen lists them with their date, to change, copy, delete or show where they came from, and Texts in the editor's menu opens that list
- Reading happens on the phone with Tesseract and its best English model, and the app still has no internet permission. The photo is cleaned first: light evened out, a dark screen turned over, contrast stretched. Parts the reader isn't sure of are left out, and O or l read among digits become 0 or 1

### Changed
- The app includes Tesseract4Android (Tesseract and Leptonica), built from its source in a git submodule so F-Droid can build the same APK. It makes the APK larger (see THIRD_PARTY.md). The release APK grows from about 0.4 MB to about 20 MB, most of it the English model. Its native code is kept for ARM phones only; on x86 devices the app works but can't read text

## [0.6.0] - 2026-12-29

### Added
- Blur and censor brushes in Draw. Blur softens the photo where you paint, censor turns it into large squares. They become part of the photo, under the drawings, and Undo takes them back
- Pinch to zoom in and out while drawing
- The Adjust panel has a reset for the open tab only, and a check mark that closes it and saves the photo
- Hold any button to see what it does
- The crop screen can crop the original photo again instead of the cropped one, and keeps doing so for later crops until it is turned off
- Moving photos shows the albums as tiles with their newest photo, sorted by name, after a dashed "New album" tile
- A date button for album names puts the photos' date at the cursor: one day, a range of days in one month, or two dates
- When a new album's name is taken, you see what is in that album, a photo at a time, and choose to add to it or make a new one
- Rename album, in the menu when the picked photos are exactly one album
- Undo after moving photos, and after deleting them on Android 11 and later
- In All photos, a colored dot shows which album a photo is in, one of ten colors per album, and the album's folder icon has the same color

### Changed
- The crop tools are icons instead of words
- Turning the photo on the crop screen zooms in only as much as the angle needs, and turning back gives the photo its size back
- Album names start each word with a capital, which can be changed word by word
- Back from an album, and from swiping through photos in the editor, leaves the gallery showing that album or the last photo seen
- After a move, the gallery shows the album the photos went to

### Fixed
- Pinching the photo out in the editor could stop at 98 or 99%, which kept swiping to the next photo from working

## [0.5.0] - 2026-12-14

### Added
- Perspective correction on the crop screen: vertical, horizontal and shear dials
- Corners: drag four dots onto a page, sign or painting to flatten it, in about its real proportions
- Auto: straightens and fixes perspective from the straight lines in the photo
- A short guided tour of the gallery and the editor, shown the first time you reach each. Replay it from Settings
- Metadata, in the menu of a photo or a selection: one photo lists everything stored in it, a selection shows how many are original, scrambled or erased, and both have Delete and Scramble
- A broom or crossed arrows on the thumbnail of an erased or scrambled photo
- Captions are written into JPEG and PNG photos, so they stay after uninstalling and other apps can read them
- Android 10 and later offer to keep the app's data when uninstalling
- Export and import a backup of the edit history and captions from Settings. Original photos are left out unless you tick them

### Changed
- A new icon: the I inside the corners of a crop frame
- Settings starts with About (version, source code, report an issue) and ends with Support, the same in all of the author's apps
- A rule of thirds grid on the crop screen, with finer ninths while rotating
- The separate "Aa" button is gone from the editor. Text is under Draw
- Draw opens with nothing selected, so you pick Draw, Sticker or Text first
- The straightening wheel is now called Rotate, and turns up to 90 degrees each way, not 45
- The crop screen has one reset button for the selected tool and one for everything. Tools in effect have their names in blue
- Double tap and pinch zoom on the spot you touch, not the middle of the screen
- Edited photos keep the location they were taken at. A shared edit of one photo still leaves it out
- The edit history and stored originals are no longer part of Android's cloud backup
- The app now includes AndroidX ExifInterface and the Kotlin library, both Apache-2.0, and code from EXIF Remove (see THIRD_PARTY.md)

### Fixed
- Zooming in to hide empty corners could, at some angles, leave one showing
- The preview could open as one flat color, most often with Edit together

## [0.4.0] - 2026-12-13

- ImgEdt is now an independent app: the filter shaders and the straightening wheel were written anew, so adjustments may look a little different from earlier builds
- Support links in Settings
- Release builds, store listing and screenshots for F-Droid

### Added
- Edits save by themselves: there is no Save or Done button. Leaving a photo writes it, and the original is kept in the app
- Every change is kept, so Undo and Redo work at any later time, each drawn line or sticker being its own step. Original goes back to the untouched photo as one more step
- Save a copy makes a new photo named after the original with -e1, -e2 and so on
- "Original" undoes every step, so redo leads back, and "Last edit" redoes them all
- Swiping shows the next photo right beside the current one, without a black screen between
- Edit together: pick several photos and adjust them at once. Swipe to preview, Done applies to all, with Undo and Redo
- An Albums view: every folder that holds photos, side by side
- Long press an album or folder to select all its photos, then edit, move, delete or share them. Up to 1000 photos can be picked
- Pinch the gallery to show 2 to 6 photos across
- Long press and drag a thumbnail in the editor's picked strip to change the order
- Text and stickers have two handles to resize and turn them with one finger, and two fingers work from anywhere
- The draw screen has two icons in place of "Clear all": clear all drawings, and delete all texts
- The crop screen can flip top to bottom as well as left to right
- Staying inside the photo while cropping now holds when dragging the frame, when tilted and when turned back on
- "Aa" opens text entry, not the stickers
- Tapping selected text edits it, even when the finger shakes a little
- The preview no longer shows a second, smaller copy of the photo after a panel or the picked strip opens
- A power loss or crash just after an edit can no longer lead to "Undo" or "Original" emptying the photo
- The picking bar's menu no longer falls off narrow screens or large text sizes
- Long press and drag picks a run of photos, scrolling at the top and bottom edges
- The picking bar is all icons in one neutral color, with a small count
- Move picked photos to a folder or a new album (real folders under Pictures)
- Two gallery views: Browse, with each folder as a tile at its newest photo, and All photos
- Copy edits from a photo (adjustments, tints, blur, curves) and paste them onto one photo in the editor or many in the gallery, where Undo and Redo apply to all of them
- The Settings tab shows the app's name and version
- A Settings tab, starting with "Save and delete without asking" (Android 12's "Media management")
- "Media management" is also suggested on the first run and before the first delete
- Captions, one per photo, kept in the app and sent along when sharing a single photo
- Delete, from the gallery or the editor. Android 11 and later move photos to the trash
- Long press a photo to start picking; then every photo shows a circle. Slide across circles to pick several; the editor shows the count, and tapping it shows the picked photos
- Pinch or double tap to zoom, swipe down to close, tap to hide the controls
- Swipe left or right in the editor to go to the next or previous photo
- Edited photos show a pencil mark in the gallery
- A date handle on the right edge of the gallery: drag it to jump through your photos, with the month and year shown as you go
- Saving no longer has to ask about every photo: Android 12 and later offer "Media management" once, and Android 10 asks once for storage access. Android 11 still asks per photo

### Changed
- The gallery sorts by date taken (date added when a photo has none), and the folder dropdown is replaced by the two views
- Selection circles show in the gallery only once a photo is picked
- Opening a photo while others are picked swipes through every photo, not just the picked ones
- Text is centered by its letters, so it no longer looks low, and the back, menu and check symbols are icons
- The gallery's date handle shows as soon as you scroll, and whenever there is more than one screen of photos
- Swiping to the next or previous photo in the editor is quicker: both neighbours are loaded ahead of time
- The editor has a new layout:
  - A rounded bar of tools: crop, text and stickers, draw, adjust
  - Adjust, Blur and Curves icons in place of the text tabs
  - Sliders that drag only from their knob
  - The tint colors as the last two rows of the list, at a fixed strength
  - The curve drawn over the photo, with colored channel buttons
  - Blur choices with icons
- The crop screen has a straightening wheel (-45 to +45 degrees, with the angle shown), mirror and rotate beside the wheel and lit while in effect, and cancel and done icons
- The draw screen has undo and redo at the top left, Clear all at the top right, the size wedge on the left edge, and a color circle that shows the color in use
- The Browse button is gone from the gallery. The system photo picker is still there as "Choose photos" when the app has no photo access
- Shapes, text, stickers and lines stay editable after you leave the Draw screen: open Draw again to move, change, delete or undo them. Drawings become flat only after a crop or rotate.

### Fixed
- The kept original now includes the photo's location, which Android was removing, so Original restores it. This needs the media location permission
- With "Media management" on, Android no longer asks before each save
- Test builds now share one debug key, so a new test build installs over the last one
- The brush now shows which color is selected
- Saved and shared photos keep the date they were taken and the camera name, so they sort in the right place in gallery apps. Edited photos do not carry the location; the original keeps it.

## [0.3.0] - 2026-12-12

### Added
- Gallery on the home screen with all photos, newest first, and an album menu
- Select several photos with numbered checks in tap order (long press, or tap the circle)
- Share several photos at once from the gallery
- Review screen for several photos: swipe through, edit any of them, remove some, share all, or save the edited ones
- Receive several photos at once from other apps (Share with several photos selected)
- One photo shared from another app opens straight in the editor
- "Browse" opens the system photo picker, with several photos allowed
- Partial photo access on Android 14 and later, with a banner to change it

### Changed
- Photo access is asked once, only for the gallery grid; the app works without it
- Sharing keeps earlier share files for a day instead of deleting them, so a slow app can still read them
- Saved photos get unique names, so saving several in the same second no longer overwrites one

### Fixed
- Photos opened from other apps on Android 5 and 6 now come in the right way up

## [0.2.0] - 2026-12-12

### Added
- Enhance slider
- Tint for shadows and highlights
- Curves for all channels and for red, green and blue
- Radial and linear blur with on-photo handles
- Hold the photo to compare with the original
- Seven more crop ratios (Original, 3:2, 2:3, 5:4, 4:5, 7:5, 5:7)
- Arrow, marker and neon brushes
- Rectangle, ellipse, star and arrow shapes, outlined or filled
- Text with four styles, four fonts and three alignments
- Emoji stickers
- Move, resize, turn, mirror and delete shapes, text and stickers
- Custom color picker and a 14-color palette
- Unlimited undo and redo
- Share the edited photo to another app
- Open photos shared from other apps (Share, Edit, Open with)
- Revert to the original photo
- Device tests that check the preview and the saved photo are the right way up
- CI runs on every branch, reports APK sizes and runs device tests on an emulator

### Changed
- Crop now works from the full-resolution photo instead of a 1280 px copy
- Screens pass the photo in memory instead of re-encoding it as JPEG each time
- Drawings are kept on their own layer, so adjustments no longer recolor them
- Drawings are stored as vectors and drawn at full resolution on Done
- Large photos are downsampled when opened to avoid running out of memory
- Removed AndroidX, Material and other runtime libraries; the app uses only the Android platform
- Release builds are minified and resources shrunk
- Uses the system photo picker, so no storage or camera permission is needed to open photos

### Fixed
- Drawings were misaligned and stretched on photos that did not match the screen shape
- Saving failed on Android 9 and earlier
- Crop reset did not undo every change

### Removed
- Unused READ_MEDIA_IMAGES, READ_EXTERNAL_STORAGE and CAMERA permissions
- Unused GL brush shaders

## [0.1.0] - 2026-04-01

### Added
- OpenGL ES 2.0 filter pipeline with 10 real-time adjustments: exposure, contrast, saturation, warmth, highlights, shadows, sharpen, fade, grain, vignette
- GLSL filter shaders
- Crop and rotate with 6 aspect ratio presets (Free, 1:1, 4:3, 3:4, 16:9, 9:16)
- Free rotation from -90 to +90 degrees with rotation wheel
- 90-degree rotation button and horizontal mirror
- Rotation mode toggle (keep in frame vs. allow black areas)
- Freehand drawing with 8 color options and adjustable brush size
- Brush opacity slider
- Eraser tool
- Undo support (up to 20 steps)
- Photo picker with Android 13+ permission handling
- Save edited photos to gallery via MediaStore
- Two-module architecture: app shell + editor library
- GPL v2 license

### Fixed
- Saved photos were black (GL rendering ran on wrong thread)
- Eraser had no effect (was clearing an already-transparent layer)
- Tool highlight was off by 2 positions
- Crop reset did not restore orientation or mirror state

[Unreleased]: https://github.com/k1monfared/imgedt/compare/v0.6.0...HEAD
[0.6.0]: https://github.com/k1monfared/imgedt/releases/tag/v0.6.0
[0.5.0]: https://github.com/k1monfared/imgedt/releases/tag/v0.5.0
[0.4.0]: https://github.com/k1monfared/imgedt/releases/tag/v0.4.0
