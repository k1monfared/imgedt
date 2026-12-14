# Code from other projects

## EXIF Remove, by Jakob Kreft (GPL-3.0-or-later)

https://github.com/jakobkreft/EXIF-Remove, commit 8aed5ab3bc9d3ee3d6cbf5bb895623ca46aa51df

- `editor/src/main/java/si/jakobkreft/exifremove/engine/`: `MetadataStripper.kt`, `IccSanitizer.kt`, `StripLog.kt` and `Mp4Boxes.kt`, unchanged, and `MetaEntry.kt` cut down to the one enum the others use.
- The random values in `PhotoMetadata.scramble` (position ranges, date range and camera list) follow its `ExifProcessor.kt`.

## Libraries in the app

- AndroidX ExifInterface (Apache-2.0)
- metadata-extractor, by Drew Noakes (Apache-2.0), with Adobe XMP Core (BSD-3-Clause)
- Kotlin standard library (Apache-2.0)
- AndroidX Annotation and JetBrains annotations (Apache-2.0), used by the libraries above

The license texts travel inside the APK, in `app/src/main/assets/THIRD_PARTY_LICENSES.txt`.
