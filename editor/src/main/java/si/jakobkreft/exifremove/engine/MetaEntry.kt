// SPDX-FileCopyrightText: 2026 Jakob Kreft
// SPDX-License-Identifier: GPL-3.0-or-later

package si.jakobkreft.exifremove.engine

// Cut down from EXIF Remove's file of this name for ImgEdt: only the enum the
// files beside this one use.

/** Metadata category a piece of metadata belongs to, shared by all engines. */
enum class MetaCategory { LOCATION, DATE, CAMERA, ORIENTATION, OTHER }
