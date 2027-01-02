# Code from other projects

## EXIF Remove, by Jakob Kreft (GPL-3.0-or-later)

https://github.com/jakobkreft/EXIF-Remove, commit 8aed5ab3bc9d3ee3d6cbf5bb895623ca46aa51df

- `editor/src/main/java/si/jakobkreft/exifremove/engine/`: `MetadataStripper.kt`, `IccSanitizer.kt`, `StripLog.kt` and `Mp4Boxes.kt`, unchanged, and `MetaEntry.kt` cut down to the one enum the others use.
- The random values in `PhotoMetadata.scramble` (position ranges, date range and camera list) follow its `ExifProcessor.kt`.

## Libraries in the app

- AndroidX ExifInterface (Apache-2.0)
- metadata-extractor, by Drew Noakes (Apache-2.0), with Adobe XMP Core (BSD-3-Clause)
- Kotlin standard library (Apache-2.0)
- Tesseract4Android 4.9.0, by Adaptech (Apache-2.0), for reading text. It builds in Tesseract 5.5.1 (Apache-2.0), Leptonica 1.85.0 (BSD-2-Clause style), libjpeg 9f (Independent JPEG Group license) and libpng 1.6.48 (libpng license). It is built here from its source, in the `third_party/tesseract4android` git submodule pinned to the 4.9.0 tag (commit 15c534717b1cb58261b58d4e4c1200c7f81f668c), by the `tesseract` module
- AndroidX Annotation and JetBrains annotations (Apache-2.0), used by the libraries above

## Data in the app

- `editor/src/main/assets/tessdata/eng.traineddata`: the best English model from https://github.com/tesseract-ocr/tessdata_best (Apache-2.0), unchanged. SHA-256 8280aed0782fe27257a68ea10fe7ef324ca0f8d85bd2fd145d1c2b560bcb66ba
- `editor/src/androidTest/assets/tessdata-fast/eng.traineddata`: the small English model from https://github.com/tesseract-ocr/tessdata_fast (Apache-2.0), unchanged, only in the device tests, which compare the two. SHA-256 7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2

The license texts travel inside the APK, in `app/src/main/assets/THIRD_PARTY_LICENSES.txt`.
