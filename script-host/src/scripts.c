/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

#include "scripts.h"

#include <stddef.h>
#include <string.h>

// CMakeLists.txt gives the folder and makes this file depend on these
#define EMBED(symbol, path) \
    extern const char symbol##_start[], symbol##_end[]; \
    __asm__(".pushsection .rodata\n" \
            #symbol "_start:\n.incbin \"" SOURCE_FOLDER "/" path "\"\n" \
            #symbol "_end:\n.byte 0\n.popsection\n")

EMBED(base, "js/base.js");
EMBED(dom, "js/dom.js");
EMBED(selectors, "js/selectors.js");
EMBED(xml, "js/xml.js");
EMBED(html, "js/html.js");
EMBED(path, "js/xpath.js");
EMBED(url, "js/url.js");
EMBED(encodings, "js/encodings.js");
EMBED(conventions, "vendor/xmldom/lib/conventions.js");
EMBED(entities, "vendor/xmldom/lib/entities.js");
EMBED(errors, "vendor/xmldom/lib/errors.js");
EMBED(grammar, "vendor/xmldom/lib/grammar.js");
EMBED(sax, "vendor/xmldom/lib/sax.js");
EMBED(xpath_library, "vendor/xpath/xpath.js");

static const Script scripts[] = {
    {"base", base_start, base_end},
    {"dom", dom_start, dom_end},
    {"selectors", selectors_start, selectors_end},
    {"xml", xml_start, xml_end},
    {"html", html_start, html_end},
    {"xpath", path_start, path_end},
    {"url", url_start, url_end},
    {"encodings", encodings_start, encodings_end},
    // The names that the files of xmldom use for each other
    {"./conventions", conventions_start, conventions_end},
    {"./entities", entities_start, entities_end},
    {"./errors", errors_start, errors_end},
    {"./grammar", grammar_start, grammar_end},
    {"./sax", sax_start, sax_end},
    {"xpath-library", xpath_library_start, xpath_library_end},
};

const Script *script_find(const char *name) {
    for (size_t i = 0; i < sizeof scripts / sizeof *scripts; i++) {
        if (!strcmp(scripts[i].name, name)) return &scripts[i];
    }
    return NULL;
}
