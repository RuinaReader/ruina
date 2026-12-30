/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.desktop

import org.eu.nl.syu.yareader.ui.screens.licenses.LicenseEntry

/** For PDF files, which can't be read here. */
internal val NOT_ON_LINUX = setOf("poppler", "urw-base35")

internal val LINUX_LICENSES = listOf(
    LicenseEntry("openjdk", "OpenJDK", "GPL-2.0 with the Classpath Exception", "gpl-2.0.html"),
    LicenseEntry("compose", "Compose Multiplatform / Skiko", "Apache License 2.0", "Apache-2.0-license.html"),
    LicenseEntry("skia", "Skia", "BSD-3-Clause", "skia-bsd-3-clause-license.html"),
    LicenseEntry("quickjs", "QuickJS-ng", "MIT", "quickjs-mit-license.html"),
    LicenseEntry("xmldom", "xmldom", "MIT", "xmldom-mit-license.html"),
    LicenseEntry("xpath", "xpath", "MIT", "xpath-mit-license.html"),
    LicenseEntry("dbus-java", "dbus-java", "MIT", "dbus-java-mit-license.html"),
    LicenseEntry("slf4j", "SLF4J", "MIT", "slf4j-mit-license.html")
)
