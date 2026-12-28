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
 * Document.evaluate() and XPathResult, on the library xpath. Its file is unchanged, but two functions that become very slow
 * with large documents are replaced here.
 */
'use strict';

const {classes} = require('dom');
const library = require('xpath-library');
const {XNodeSet, XString, XNumber, XBoolean} = library;

const ANY = 0, NUMBER = 1, STRING = 2, BOOLEAN = 3, UNORDERED_ITERATOR = 4, ORDERED_ITERATOR = 5, UNORDERED_SNAPSHOT = 6,
    ORDERED_SNAPSHOT = 7, ANY_NODE = 8, FIRST_NODE = 9;

// ---- The two functions ----

/** The library looks through the whole list for each node that is added. */
XNodeSet.prototype.add = function (node) {
    if (this.known?.size !== this.nodes.length) this.known = new Set(this.nodes);
    if (this.known.has(node)) return;
    this.known.add(node);
    this.tree = null;
    this.nodes.push(node);
    this.size++;
};

/**
 * The library compares nodes by going through all of their siblings again and again. Here each node gets its way from the
 * root as a list of places, and the places below one parent are counted once.
 *
 * @return null if the library has to do it, as for its own nodes that stand for namespaces.
 */
function sortNodes(nodes) {
    const places = new Map();
    const placeOf = (node, parent) => {
        let children = places.get(parent);
        if (!children) {
            places.set(parent, children = new Map());
            // The attributes come before the first child
            const count = parent._attributes?.length ?? 0;
            for (let i = 0; i < count; i++) children.set(parent._attributes[i], i - count);
            let place = 0;
            for (let child = parent._first; child; child = child._next) children.set(child, place++);
        }
        return children.get(node);
    };
    const entries = [];
    let root = null;
    for (const node of nodes) {
        if (!(node instanceof classes.Node)) return null;
        const path = [];
        let one = node;
        for (let parent; (parent = one._owner ?? one._parent); one = parent) path.push(placeOf(one, parent));
        if (root && root !== one) return null;
        root = one;
        entries.push({node, path: path.reverse()});
    }
    entries.sort((a, b) => {
        const length = Math.min(a.path.length, b.path.length);
        for (let i = 0; i < length; i++) {
            if (a.path[i] !== b.path[i]) return a.path[i] - b.path[i];
        }
        return a.path.length - b.path.length;
    });
    return entries.map((entry) => entry.node);
}

const slowToArray = XNodeSet.prototype.toArray, slowFirst = XNodeSet.prototype.first;

XNodeSet.prototype.toArray = function () {
    return this.nodes.length < 2 ? this.nodes.slice() : sortNodes(this.nodes) ?? slowToArray.call(this);
};

XNodeSet.prototype.first = function () {
    if (this.nodes.length < 2) return this.nodes[0] ?? null;
    const sorted = sortNodes(this.nodes);
    return sorted ? sorted[0] : slowFirst.call(this);
};

// ---- What a script sees ----

class XPathResult {
    #type;
    #value = null;
    #nodes = null;
    #index = 0;
    #document;
    #version;

    constructor(key, value, type, document) {
        if (key !== library) throw new TypeError('Illegal constructor');
        const isNodes = value instanceof XNodeSet;
        if (type === ANY) {
            type = isNodes ? UNORDERED_ITERATOR : value instanceof XString ? STRING : value instanceof XNumber ? NUMBER : BOOLEAN;
        }
        if (type > BOOLEAN && !isNodes) throw new TypeError('the result is not a list of nodes');
        this.#type = type;
        this.#document = document;
        this.#version = document._version;
        if (type === NUMBER) this.#value = value.numberValue();
        else if (type === STRING) this.#value = value.stringValue();
        else if (type === BOOLEAN) this.#value = value.booleanValue();
        else if (type === ANY_NODE || type === FIRST_NODE) this.#value = value.first();
        else this.#nodes = value.toArray();
    }

    #check(...types) {
        if (!types.includes(this.#type)) throw new TypeError('the result has another type');
    }

    get resultType() {
        return this.#type;
    }

    get numberValue() {
        this.#check(NUMBER);
        return this.#value;
    }

    get stringValue() {
        this.#check(STRING);
        return this.#value;
    }

    get booleanValue() {
        this.#check(BOOLEAN);
        return this.#value;
    }

    get singleNodeValue() {
        this.#check(ANY_NODE, FIRST_NODE);
        return this.#value;
    }

    get invalidIteratorState() {
        return (this.#type === UNORDERED_ITERATOR || this.#type === ORDERED_ITERATOR) && this.#document._version !== this.#version;
    }

    get snapshotLength() {
        this.#check(UNORDERED_SNAPSHOT, ORDERED_SNAPSHOT);
        return this.#nodes.length;
    }

    iterateNext() {
        this.#check(UNORDERED_ITERATOR, ORDERED_ITERATOR);
        if (this.invalidIteratorState) throw new DOMException('the document has changed', 'InvalidStateError');
        return this.#nodes[this.#index++] ?? null;
    }

    snapshotItem(index) {
        this.#check(UNORDERED_SNAPSHOT, ORDERED_SNAPSHOT);
        return this.#nodes[index >>> 0] ?? null;
    }
}

const CONSTANTS = {
    ANY_TYPE: ANY, NUMBER_TYPE: NUMBER, STRING_TYPE: STRING, BOOLEAN_TYPE: BOOLEAN, UNORDERED_NODE_ITERATOR_TYPE: UNORDERED_ITERATOR,
    ORDERED_NODE_ITERATOR_TYPE: ORDERED_ITERATOR, UNORDERED_NODE_SNAPSHOT_TYPE: UNORDERED_SNAPSHOT,
    ORDERED_NODE_SNAPSHOT_TYPE: ORDERED_SNAPSHOT, ANY_UNORDERED_NODE_TYPE: ANY_NODE, FIRST_ORDERED_NODE_TYPE: FIRST_NODE
};
for (const name of Object.keys(CONSTANTS)) {
    for (const target of [XPathResult, XPathResult.prototype]) {
        Object.defineProperty(target, name, {value: CONSTANTS[name], enumerable: true});
    }
}
Object.defineProperty(XPathResult.prototype, Symbol.toStringTag, {value: 'XPathResult', configurable: true});

exports.XPathResult = XPathResult;

exports.evaluate = function (document, expression, node = document, resolver = null, type = ANY) {
    if (!(node instanceof classes.Node)) throw new TypeError('this is not a node');
    type = Number(type) || 0;
    if (type < ANY || type > FIRST_NODE) throw new DOMException('there is no result of this type', 'NotSupportedError');
    const namespaces = {
        getNamespace(prefix) {
            if (prefix === 'xml') return 'http://www.w3.org/XML/1998/namespace';
            const found = typeof resolver === 'function' ? resolver(prefix) : resolver?.lookupNamespaceURI(prefix);
            if (!found) throw new DOMException('the prefix "' + prefix + '" is unknown', 'NamespaceError');
            return String(found);
        }
    };
    let value;
    try {
        value = library.parse(String(expression)).evaluate({node, namespaces, isHtml: (node._document ?? document)._isHtml});
    } catch (error) {
        // The engine's own, such as no memory left, are not about the expression
        if (error instanceof DOMException || error instanceof RangeError || error instanceof InternalError) throw error;
        throw new DOMException('"' + String(expression).slice(0, 200) + '" is not a valid XPath expression: ' + error, 'SyntaxError');
    }
    return new XPathResult(library, value, type, node._document);
};
