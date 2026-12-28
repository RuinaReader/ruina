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
 * Reads HTML into a tree, without the many rules that a browser has for broken pages: elements that needn't be closed are
 * closed, an end tag without a start is left out, and there is always an html, head and body.
 */
'use strict';

const {builder, XHTML} = require('dom');
const VOID = new Set('area base br col embed hr img input link meta param source track wbr'.split(' '));
const RAW = new Set('script style textarea title xmp iframe noembed noframes'.split(' '));
const ESCAPABLE = new Set(['textarea', 'title']);
const HEAD = new Set('base link meta title style script'.split(' '));

/** What a start tag closes: those in `ends`, but nothing outside of `inside`. */
const CLOSES = [
    {tags: 'li', ends: 'li', inside: 'ul ol menu'},
    {tags: 'dt dd', ends: 'dt dd', inside: 'dl'},
    {tags: 'option', ends: 'option', inside: 'select datalist'},
    {tags: 'optgroup', ends: 'option optgroup', inside: 'select'},
    {tags: 'td th', ends: 'td th', inside: 'table tr'},
    {tags: 'tr', ends: 'td th tr', inside: 'table'},
    {tags: 'thead tbody tfoot', ends: 'td th tr thead tbody tfoot', inside: 'table'},
    {
        tags: 'address article aside blockquote center details dialog dir div dl fieldset figcaption figure footer form h1 h2 h3 h4 ' +
            'h5 h6 header hgroup hr main menu nav ol p pre section summary table ul li dt dd',
        ends: 'p', inside: 'button td th table caption object'
    }
].map(({tags, ends, inside}) => ({tags: new Set(tags.split(' ')), ends: new Set(ends.split(' ')), inside: new Set(inside.split(' '))}));

const TOKEN = /<!--([^]*?)(?:--!?>|$)|<!doctype\s*([^\s>]*)[^>]*>|<[!?]([^>]*)>|<\/([a-zA-Z][^\s\/>]*)[^>]*>|<([a-zA-Z][^\s\/>]*)/giy;
const ATTRIBUTE = /[\s\/]*(?:([^\s\/>=][^\s\/>=]*)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>"'][^\s>]*)|))?|(>)|$)/y;

function decode(text) {
    if (!text.includes('&')) return text;
    const {HTML_ENTITIES} = require('./entities');
    return text.replace(/&(?:#(\d+)|#x([\da-f]+)|([a-z][a-z\d]*));?/gi, (all, decimal, hexadecimal, name) => {
        if (name) return Object.hasOwn(HTML_ENTITIES, name) && all.endsWith(';') ? HTML_ENTITIES[name] : all;
        const code = decimal ? parseInt(decimal, 10) : parseInt(hexadecimal, 16);
        return code === 0 || code > 0x10ffff || code >= 0xd800 && code <= 0xdfff ? '\ufffd' : String.fromCodePoint(code);
    });
}

exports.parse = function (source) {
    source = source.replace(/\r\n?/g, '\n');
    const document = builder.document(true, 'text/html');
    const make = (name) => builder.element(document, XHTML, name, null, name);
    const html = make('html'), head = make('head'), body = make('body');
    let doctype = null, isInBody = false;
    let open = [];

    const top = () => {
        if (open.length) return open[open.length - 1];
        isInBody = true;
        return body;
    };
    const addText = (text) => {
        if (!text) return;
        if (!isInBody && !open.length) {
            text = text.replace(/^[\t\n\f ]+/, '');
            if (!text) return;
        }
        const parent = top(), last = parent.lastChild;
        if (last?.nodeType === 3) last.appendData(text);
        else builder.append(parent, builder.text(document, text));
    };
    const readAttributes = (element) => {
        for (;;) {
            const match = ATTRIBUTE.exec(source);
            // A quote without its end: the rest belongs to no attribute
            if (!match) {
                const end = source.indexOf('>', at);
                return end < 0 ? source.length : end + 1;
            }
            const [, name, double, single, plain, end] = match;
            if (name === undefined) return end ? ATTRIBUTE.lastIndex : source.length;
            const lower = name.toLowerCase();
            if (!element.hasAttribute(lower)) {
                builder.attribute(element, null, lower, null, lower, decode(double ?? single ?? plain ?? ''));
            }
        }
    };

    let at = 0;
    while (at < source.length) {
        TOKEN.lastIndex = at;
        const token = source[at] === '<' ? TOKEN.exec(source) : null;
        if (!token) {
            const next = source.indexOf('<', at + 1);
            addText(decode(source.slice(at, next < 0 ? source.length : next)));
            at = next < 0 ? source.length : next;
            continue;
        }
        at = TOKEN.lastIndex;
        const [, comment, doctypeName, other, endName, startName] = token;
        if (doctypeName !== undefined) {
            doctype ??= builder.doctype(document, doctypeName.toLowerCase(), '', '');
        } else if (comment !== undefined || other !== undefined) {
            builder.append(isInBody || open.length ? top() : html, builder.comment(document, comment ?? other));
        } else if (endName !== undefined) {
            const name = endName.toLowerCase();
            const index = open.findLastIndex((one) => one.localName === name);
            if (index >= 0) open = open.slice(0, index);
        } else {
            const name = startName.toLowerCase();
            const known = {html, head, body}[name];
            const element = known ?? make(name);
            ATTRIBUTE.lastIndex = at;
            at = readAttributes(element);
            if (known) {
                if (name === 'body') isInBody = true;
                continue;
            }
            for (const {tags, ends, inside} of CLOSES) {
                if (!tags.has(name)) continue;
                for (let i = open.length - 1; i >= 0 && !inside.has(open[i].localName); i--) {
                    if (ends.has(open[i].localName)) open = open.slice(0, i);
                }
            }
            builder.append(!isInBody && !open.length && HEAD.has(name) ? head : top(), element);
            if (VOID.has(name)) continue;
            if (!RAW.has(name)) {
                open.push(element);
                continue;
            }
            const ending = new RegExp('</' + name + '(?=[\\s/>])[^>]*>|$', 'gi');
            ending.lastIndex = at;
            const end = ending.exec(source);
            const text = source.slice(at, end.index);
            if (text) builder.append(element, builder.text(document, ESCAPABLE.has(name) ? decode(text) : text));
            at = end.index + end[0].length;
        }
    }
    if (doctype) builder.append(document, doctype);
    builder.append(document, html);
    if (html.firstChild) html.insertBefore(head, html.firstChild);
    else builder.append(html, head);
    builder.append(html, body);
    return document;
};
