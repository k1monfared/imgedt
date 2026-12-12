# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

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
