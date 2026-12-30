package org.eu.nl.syu.yareader.ui.screens.licenses

// Simple repository of third-party components and their license asset filenames.
// Asset files live under app/src/main/assets/licenses/*.html, those only for Linux in the resources of :desktop
data class LicenseEntry(
    val id: String,
    val displayName: String,
    val licenseName: String,
    val assetFileName: String
)

val LICENSES: List<LicenseEntry> = listOf(
    LicenseEntry("poppler", "Poppler (poppler / poppler-cpp)", "GNU General Public License v2+", "gpl-2.0.html"),
    LicenseEntry("crengine-ng", "crengine-ng", "GNU General Public License v2+", "gpl-2.0.html"),
    LicenseEntry("antiword", "antiword", "GNU General Public License v2+", "gpl-2.0.html"),
    LicenseEntry("apache_components", "Android Jetpack / Material / Kotlin coroutines", "Apache License 2.0", "Apache-2.0-license.html"),
    LicenseEntry("iroh", "iroh", "Apache License 2.0", "Apache-2.0-license.html"),
    LicenseEntry("jna", "Java Native Access", "Apache License 2.0", "Apache-2.0-license.html"),
    LicenseEntry("freetype", "FreeType", "FreeType Project License / GPLv2+", "freetype-license.html"),
    LicenseEntry("freetype_ftl", "FreeType (FTL variant)", "FreeType Project License (FTL)", "FTL.html"),
    LicenseEntry("harfbuzz", "HarfBuzz", "Old MIT", "harfbuzz-4-old-mit-license.html"),
    LicenseEntry("zlib", "zlib", "zlib", "zlib-license.html"),
    LicenseEntry("libunibreak", "libunibreak", "zlib", "libunibreak-zlib-license.html"),
    LicenseEntry("nanosvg", "nanosvg", "zlib", "nanosvg-zlib-license.html"),
    LicenseEntry("zstd", "Zstandard (zstd)", "BSD-style", "zstd-bsd-license.html"),
    LicenseEntry("libpng", "libpng", "libpng license", "libpng-license.html"),
    LicenseEntry("libjpeg_turbo", "libjpeg-turbo", "BSD-style", "libjpeg-turbo-license.html"),
    LicenseEntry("libjpeg", "libjpeg", "libjpeg license", "libjpeg-license.html"),
    LicenseEntry("lgpl_2_1", "FriBiDi / chmlib / libiconv", "LGPL-2.1+", "lgpl-2.1.html"),
    LicenseEntry("utf8proc", "utf8proc", "MIT/Expat", "utf8proc-license.html"),
    LicenseEntry("qimagescale", "qimagescale", "LGPL/GPL/BSD (multi)", "qimagescale-license.html"),
    LicenseEntry("rfc6234_shas", "rfc6234-shas", "BSD-3-Clause", "rfc6234-shas-bsd-3-clause.html"),
    LicenseEntry("md4c", "MD4C", "MIT", "md4c-mit-license.html"),
    LicenseEntry("xxhash", "xxHash", "BSD", "xxhash-bsd-license.html"),
    LicenseEntry("fontconfig", "fontconfig / fc-lang", "MIT", "fontconfig-mit-license.html"),
    LicenseEntry("ebgaramond", "EB Garamond", "OFL-1.1", "ebgaramond-ofl-1.1.html"),
    LicenseEntry("literata", "Literata", "OFL-1.1", "literata-ofl-1.1.html"),
    LicenseEntry("urw-base35", "URW++ base 35 fonts", "AGPL-3.0", "urw-base35-agpl-3.0.html")
)
