# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Done or Back saves the edit over the original photo, as an editor should. The original is kept in the app, so an edited photo opens with its edit still adjustable, and Original puts it back exactly as it was. Android 10 and later ask once per photo; other file types, or a refusal, save a copy instead
- Edited photos show a pencil mark in the gallery
- Select button in the gallery for picking several photos; a tap on a photo now opens it for editing
- Swipe the photo left or right in the editor to save it and go to the next or previous photo in the gallery
- A date handle on the right edge of the gallery: drag it to jump through your photos, with the month and year shown as you go
- Saving no longer has to ask about every photo: Android 12 and later offer "Media management" once, and Android 10 asks once for storage access. Android 11 still asks per photo

### Changed
- The editor now follows Telegram's layout and feel:
  - Cancel and done icons at the ends of the bottom bar, with crop, adjust and draw between them
  - Adjust, Blur and Curves icons in place of the text tabs
  - Telegram's sliders, which drag only from their knob
  - The tint colors as the last two rows of the list, in Telegram's colors at Telegram's fixed strength
  - The curve drawn over the photo, with Telegram's colored channel buttons
  - Blur choices with icons
- The crop screen follows Telegram's too: its straightening wheel (-45 to +45 degrees, with the angle shown), mirror and rotate beside the wheel and lit while in effect, and cancel and done icons
- The draw screen follows Telegram's: undo and redo at the top left, Clear all at the top right, the size wedge on the left edge, and a color circle that shows the color in use
- Sharing moved to an icon in the editor and to Select in the gallery
- The Browse button is gone from the gallery. The system photo picker is still there as "Choose photos" when the app has no photo access
- Shapes, text, stickers and lines stay editable after you leave the Draw screen: open Draw again to move, change, delete or undo them. Drawings become flat only after a crop or rotate.

### Fixed
- Test builds now share one debug key, so a new test build installs over the last one
- The brush now shows which color is selected
- An unsaved edit now survives Android closing the app in the background: the crop, drawings and sliders come back
- Saved and shared photos keep the date they were taken and the camera name, so they sort in the right place in gallery apps. Location is not copied.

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
- Enhance slider, with the tools in Telegram's order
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
- GLSL shaders ported from Telegram's photo editor (GPL v2)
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

[Unreleased]: https://github.com/k1monfared/imgedt/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/k1monfared/imgedt/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/k1monfared/imgedt/releases/tag/v0.1.0
