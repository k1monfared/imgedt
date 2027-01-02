# Activities and the share provider are kept through the merged manifest.
# Shader sources are plain strings, so nothing else needs keeping.
# metadata-extractor makes its directory objects by reflection.
-keep class * extends com.drew.metadata.Directory { <init>(); }
# The text reader's native code calls back into these classes by name.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
