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

/*
 * DOMParser and XMLSerializer. The parser of xmldom reads XML; its tree isn't used, as it differs from a browser's in many
 * small things. A mistake gives a document with a <parsererror>, as in a browser.
 */
'use strict';

const {builder, XHTML, XML, XMLNS} = require('dom');

const XML_TYPES = ['text/xml', 'application/xml', 'application/xhtml+xml', 'image/svg+xml'];
const NO_CHARACTER = /[\0-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]/;
/** So that a few entities that are made of each other don't fill the memory. */
const MAX_ENTITY_LENGTH = 1024 * 1024;

exports.parse = function (source, type) {
    if (type === 'text/html') return require('html').parse(source);
    if (!XML_TYPES.includes(type)) throw new TypeError('"' + type + '" is no type of document that can be read');
    const {ParseError} = require('./errors');
    try {
        return parseXml(source.replace(/^\ufeff/, '').replace(/\r\n?/g, '\n'), type, ParseError);
    } catch (error) {
        if (!(error instanceof ParseError)) throw error;
        return makeErrorDocument(type, error.message);
    }
};

function makeErrorDocument(type, message) {
    const document = builder.document(false, type);
    let parent = document;
    for (const name of ['html', 'body', 'parsererror']) {
        const element = builder.element(document, XHTML, name, null, name);
        builder.append(parent, element);
        parent = element;
    }
    builder.append(parent, builder.text(document, String(message)));
    return document;
}

/** Finds what the parser of xmldom lets through: characters that XML doesn't have, and an & that begins nothing. */
function checkCharacters(source, fail) {
    if (NO_CHARACTER.test(source)) fail('there is a character that XML doesn\'t allow');
    const parts = /<!--[^]*?-->|<!\[CDATA\[[^]*?\]\]>|<\?[^]*?\?>|&#(?:(\d+)|x([\da-fA-F]+));|&(?![^\s&;<>"'#]+;)/g;
    for (const [part, decimal, hexadecimal] of source.matchAll(parts)) {
        if (part === '&') fail('there is an & that is not the start of an entity');
        if (decimal === undefined && hexadecimal === undefined) continue;
        const code = decimal ? parseInt(decimal, 10) : parseInt(hexadecimal, 16);
        if (code > 0x10ffff || code >= 0xd800 && code <= 0xdfff || code < 0x10000 && NO_CHARACTER.test(String.fromCharCode(code))) {
            fail(part + ' is not a character');
        }
    }
}

/** Adds the texts that a document declares itself. Those with elements in them are left out and give an error when used. */
function readEntities(subset, entities) {
    const declarations = /<!--[^]*?-->|<!ENTITY\s+([^\s%"'<>&;]+)\s+(?:"([^"]*)"|'([^']*)')\s*>/g;
    let length = 0;
    for (const [, name, first, second] of subset.matchAll(declarations)) {
        if (!name || Object.hasOwn(entities, name)) continue;
        let isKnown = true;
        const text = (first ?? second)
            .replace(/&#(?:(\d+)|x([\da-fA-F]+));/g, (_, decimal, code) => String.fromCodePoint(decimal ? Number(decimal) : parseInt(code, 16)))
            .replace(/&([^\s&;]+);/g, (_, other) => {
                const value = Object.hasOwn(entities, other) ? entities[other] : '';
                isKnown &&= Object.hasOwn(entities, other);
                length += value.length;
                return length > MAX_ENTITY_LENGTH ? '' : value;
            });
        length += text.length;
        if (isKnown && length <= MAX_ENTITY_LENGTH && !text.includes('<')) entities[name] = text;
    }
}

function parseXml(source, type, ParseError) {
    const fail = (message) => {
        throw new ParseError(String(message));
    };
    checkCharacters(source, fail);
    const {XMLReader} = require('./sax');
    const {XML_ENTITIES, HTML_ENTITIES} = require('./entities');
    const entities = Object.assign(Object.create(null), XML_ENTITIES);
    const document = builder.document(false, type);
    let current = null, isInCdata = false;

    const handler = {
        mimeType: type,
        doc: document,
        get currentElement() {
            return current;
        },
        startDocument() {},
        endDocument() {},
        startPrefixMapping() {},
        endPrefixMapping() {},
        endDTD() {},
        startElement(namespace, local, name, attributes) {
            const colon = name.indexOf(':');
            if (colon > 0 && !namespace) fail('the prefix of "' + name + '" is not declared');
            const element = builder.element(document, namespace || null, name, colon > 0 ? name.slice(0, colon) : null, local);
            if (!current && document.documentElement) fail('there is a second root element');
            for (let i = 0; i < attributes.length; i++) {
                const {qName, localName, value} = attributes[i];
                const prefix = qName === localName ? null : qName.slice(0, qName.indexOf(':'));
                const uri = qName === 'xmlns' || prefix === 'xmlns' ? XMLNS : prefix === null ? null : attributes[i].uri;
                if (prefix !== null && !uri) fail('the prefix of "' + qName + '" is not declared');
                if (uri !== null && element.hasAttributeNS(uri, localName)) fail('the attribute "' + qName + '" is there twice');
                builder.attribute(element, uri, qName, prefix, localName, value);
            }
            builder.append(current ?? document, element);
            current = element;
        },
        endElement() {
            current = current.parentElement;
        },
        characters(text, from, length) {
            text = text.substr(from, length);
            // Only white space can be outside of the root element
            if (!current) return;
            if (isInCdata) {
                builder.append(current, builder.cdata(document, text));
                return;
            }
            const last = current.lastChild;
            if (last?.nodeType === 3) last.appendData(text);
            else if (text) builder.append(current, builder.text(document, text));
        },
        startCDATA() {
            isInCdata = true;
        },
        endCDATA() {
            isInCdata = false;
        },
        comment(text, from, length) {
            builder.append(current ?? document, builder.comment(document, text.substr(from, length)));
        },
        processingInstruction(target, data = '') {
            if (target === 'xml') {
                const valueOf = (name) => new RegExp('\\b' + name + '\\s*=\\s*["\']([^"\']*)').exec(data)?.[1] ?? null;
                document._declaration = {version: valueOf('version'), encoding: valueOf('encoding'), standalone: valueOf('standalone')};
                return;
            }
            builder.append(current ?? document, builder.instruction(document, target, data));
        },
        startDTD(name, publicId, systemId, subset) {
            const plain = (text) => text ? text.slice(1, -1) : '';
            if (document.doctype) fail('there is a second doctype');
            builder.append(document, builder.doctype(document, name, plain(publicId), plain(systemId)));
            // Browsers know the names in the definition of XHTML without reading it
            if (/^-\/\/W3C\/\/DTD XHTML /.test(plain(publicId))) Object.assign(entities, HTML_ENTITIES);
            if (subset) readEntities(subset, entities);
        },
        warning(message) {
            // The only one that isn't about a mistake
            if (!message.startsWith('Unicode replacement character')) fail(message);
        },
        error: fail,
        fatalError: fail
    };
    const reader = new XMLReader();
    reader.domBuilder = reader.errorHandler = handler;
    reader.parse(source, {'': null, xml: XML}, entities);
    if (!document.documentElement) fail('the document is empty');
    return document;
}

// ---- Writing ----

const VOID = new Set(('area base basefont bgsound br col embed frame hr img input keygen link meta param source track wbr').split(' '));
const ENTITIES = {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', '\t': '&#9;', '\n': '&#10;', '\r': '&#13;'};
const escapeText = (text) => text.replace(/[&<>]/g, (character) => ENTITIES[character]);
const escapeValue = (text) => text.replace(/[&<>"\t\n\r]/g, (character) => ENTITIES[character]);

/** Writes a start tag with the declarations that it needs. @return the namespaces inside, and the end tag. */
function openElement(element, outer, state, parts) {
    const attributes = element._attributes ?? [], namespace = element.namespaceURI;
    // By their prefix; the one without is ''
    let scope = outer;
    const declare = (prefix, uri) => {
        if (scope === outer) scope = new Map(outer);
        scope.set(prefix, uri);
    };
    const own = new Set();
    for (const one of attributes) {
        if (one.namespaceURI !== XMLNS) continue;
        const prefix = one.prefix === null ? '' : one.localName;
        own.add(prefix);
        // One that says something else than the element itself is left out below
        if (prefix !== (element.prefix ?? '') || one.value === (namespace ?? '')) declare(prefix, one.value);
    }
    const written = [];
    const define = (prefix, uri) => {
        declare(prefix, uri);
        written.push(prefix ? 'xmlns:' + prefix : 'xmlns', uri);
    };
    const prefixOf = (uri) => {
        for (const [prefix, value] of scope) {
            if (prefix && value === uri) return prefix;
        }
        return null;
    };

    let prefix = element.prefix ?? '';
    if (namespace === XML) {
        prefix = 'xml';
    } else if ((scope.get(prefix) ?? '') !== (namespace ?? '')) {
        const known = prefix === '' && namespace !== null && !own.has('') ? prefixOf(namespace) : null;
        if (known !== null) prefix = known;
        else define(prefix, namespace ?? '');
    }
    const name = prefix ? prefix + ':' + element.localName : element.localName;
    const texts = [];
    for (const one of attributes) {
        let attributeName = one.name;
        if (one.namespaceURI === XMLNS) {
            const declared = one.prefix === null ? '' : one.localName;
            if (scope.get(declared) !== one.value || written.includes(attributeName)) continue;
        } else if (one.namespaceURI === XML) {
            attributeName = 'xml:' + one.localName;
        } else if (one.namespaceURI !== null) {
            let used = one.prefix;
            if (used === null || scope.get(used) !== one.namespaceURI) {
                const known = prefixOf(one.namespaceURI);
                if (known !== null) {
                    used = known;
                } else {
                    if (used === null || scope.has(used)) used = 'ns' + ++state.count;
                    define(used, one.namespaceURI);
                }
            }
            attributeName = used + ':' + one.localName;
        }
        texts.push(' ', attributeName, '="', escapeValue(one.value), '"');
    }
    parts.push('<', name);
    for (let i = 0; i < written.length; i += 2) parts.push(' ', written[i], '="', escapeValue(written[i + 1]), '"');
    parts.push(...texts);
    if (element.firstChild || namespace === XHTML && !VOID.has(element.localName)) {
        parts.push('>');
        return {scope, end: '</' + name + '>'};
    }
    parts.push(namespace === XHTML ? ' />' : '/>');
    return {scope, end: ''};
}

function writeLeaf(node, parts) {
    switch (node.nodeType) {
        case 3:
            parts.push(escapeText(node.data));
            break;
        case 4:
            parts.push('<![CDATA[', node.data, ']]>');
            break;
        case 7:
            parts.push('<?', node.target, ' ', node.data, '?>');
            break;
        case 8:
            parts.push('<!--', node.data, '-->');
            break;
        case 10:
            parts.push('<!DOCTYPE ', node.name);
            if (node.publicId) parts.push(' PUBLIC "', node.publicId, '"');
            else if (node.systemId) parts.push(' SYSTEM');
            if (node.systemId) parts.push(' "', node.systemId, '"');
            parts.push('>');
    }
}

exports.serialize = function (root) {
    const parts = [], state = {count: 0}, ends = [];
    let scope = new Map([['', ''], ['xml', XML]]);
    const declaration = root._declaration;
    if (declaration) {
        parts.push('<?xml version="', declaration.version ?? '1.0', '"');
        if (declaration.encoding) parts.push(' encoding="', declaration.encoding, '"');
        if (declaration.standalone) parts.push(' standalone="', declaration.standalone, '"');
        parts.push('?>');
    }
    // Without recursion, as a tree can be very deep
    for (let node = root; ;) {
        if (node.nodeType === 1) {
            const opened = openElement(node, scope, state, parts);
            ends.push([scope, opened.end]);
            scope = opened.scope;
        } else if (node.nodeType !== 9 && node.nodeType !== 11) {
            writeLeaf(node, parts);
        }
        if (node.firstChild) {
            node = node.firstChild;
            continue;
        }
        for (;;) {
            if (node.nodeType === 1) {
                const [before, end] = ends.pop();
                scope = before;
                parts.push(end);
            }
            if (node === root) return parts.join('');
            if (node.nextSibling) {
                node = node.nextSibling;
                break;
            }
            node = node.parentNode;
        }
    }
};
