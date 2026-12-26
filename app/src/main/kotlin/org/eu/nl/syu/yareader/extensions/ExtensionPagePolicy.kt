/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.extensions

import java.util.Locale

/**
 * What the WebView of [WebViewExtensionScript] may load.
 *
 * runtime.js takes WebRTC and the rest of the browser out of the page, but only out of that one page. Any other document,
 * in the frame or in one that the script makes, would have all of it back, and no policy of its own: a page from a `data:`
 * URL is enough. So once the page is ready, nothing at all is loaded: neither another page nor a part of one, whatever
 * its scheme.
 */
internal object ExtensionPagePolicy {
    /** loadDataWithBaseURL without a base URL loads the page as one of these. */
    private val PAGE_SCHEMES = setOf("data", "about")

    /** As in RFC 3986. */
    private val SCHEME = Regex("[a-z][a-z0-9+.-]*")

    /**
     * @param isPageReady whether the page has been loaded, after which the script runs in it.
     * @return whether [url] may be loaded, in any frame and for any purpose.
     */
    fun allowsRequest(url: String?, isPageReady: Boolean): Boolean {
        if (isPageReady || url == null) return false
        return schemeOf(url) in PAGE_SCHEMES
    }

    /** @return the scheme in lower case, or null if there is none. Browsers ignore spaces and controls before it. */
    fun schemeOf(url: String): String? {
        val text = url.trimStart { it <= ' ' }
        val end = text.indexOf(':')
        if (end <= 0) return null
        return text.substring(0, end).lowercase(Locale.ROOT).takeIf(SCHEME::matches)
    }
}
