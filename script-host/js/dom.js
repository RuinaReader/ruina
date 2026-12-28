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
 * The documents that a script reads, changes and writes: the classes in KEPT_MEMBERS of runtime.js, as the DOM Standard
 * describes them. runtime.js deletes every other member it finds on their prototypes, so what is only for this program has
 * names that can't be deleted, or lies on Tree, which no script can reach by a name.
 */
'use strict';

const XHTML = 'http://www.w3.org/1999/xhtml';
const XML = 'http://www.w3.org/XML/1998/namespace';
const XMLNS = 'http://www.w3.org/2000/xmlns/';
const ELEMENT = 1, ATTRIBUTE = 2, TEXT = 3, CDATA = 4, INSTRUCTION = 7, COMMENT = 8, DOCUMENT = 9, DOCTYPE = 10, FRAGMENT = 11;

const START = ':A-Z_a-z\\u00c0-\\u00d6\\u00d8-\\u00f6\\u00f8-\\u02ff\\u0370-\\u037d\\u037f-\\u1fff\\u200c\\u200d\\u2070-\\u218f' +
    '\\u2c00-\\u2fef\\u3001-\\ud7ff\\uf900-\\ufdcf\\ufdf0-\\ufffd\\u{10000}-\\u{effff}';
const NAME = new RegExp('^[' + START + '][' + START + '\\-.0-9\\u00b7\\u0300-\\u036f\\u203f\\u2040]*$', 'u');

/** Only this file makes nodes of the classes that a script can't make. */
const KEY = Symbol('key');
const LIST = Symbol('list');

function fail(name, message) {
    throw new DOMException(message, name);
}

function checkKey(key) {
    if (key !== KEY) throw new TypeError('Illegal constructor');
}

function checkName(name) {
    if (!NAME.test(name)) fail('InvalidCharacterError', '"' + name + '" is not a valid name');
}

/** Splits a qualified name and checks it against its namespace. */
function splitName(namespace, name) {
    namespace = namespace === null || namespace === undefined || namespace === '' ? null : String(namespace);
    name = String(name);
    checkName(name);
    const parts = name.split(':');
    if (parts.length > 2 || parts.some((part) => !NAME.test(part))) fail('InvalidCharacterError', '"' + name + '" is not a valid name');
    const prefix = parts.length === 2 ? parts[0] : null;
    if (prefix !== null && namespace === null || prefix === 'xml' && namespace !== XML ||
        (name === 'xmlns' || prefix === 'xmlns') !== (namespace === XMLNS)) {
        fail('NamespaceError', '"' + name + '" doesn\'t fit its namespace');
    }
    return {namespace, name, prefix, local: parts[parts.length - 1]};
}

// ---- Lists ----

/** What the lists of this file have in common: `source` has size(), at(index) and maybe named(name). */
const listHandler = {
    get(target, key) {
        if (typeof key === 'string') {
            const index = indexOf(key);
            if (index >= 0) return target[LIST].at(index);
            if (!(key in target)) return target[LIST].named?.(key) ?? undefined;
        }
        return Reflect.get(target, key);
    },
    has(target, key) {
        const index = typeof key === 'string' ? indexOf(key) : -1;
        return index >= 0 ? index < target[LIST].size() : Reflect.has(target, key);
    },
    ownKeys(target) {
        return Array.from({length: target[LIST].size()}, (_, i) => String(i)).concat(Reflect.ownKeys(target));
    },
    getOwnPropertyDescriptor(target, key) {
        const index = typeof key === 'string' ? indexOf(key) : -1;
        if (index < 0) return Reflect.getOwnPropertyDescriptor(target, key);
        const value = target[LIST].at(index);
        return value ? {value, writable: false, enumerable: true, configurable: true} : undefined;
    }
};

function indexOf(key) {
    const first = key.charCodeAt(0);
    if (first < 48 || first > 57) return -1;
    const index = Number(key);
    return Number.isInteger(index) && String(index) === key ? index : -1;
}

function makeList(type, source) {
    const target = Object.create(type.prototype);
    Object.defineProperty(target, LIST, {value: source, configurable: true});
    return new Proxy(target, listHandler);
}

class NodeList {
    constructor() {
        checkKey();
    }

    get length() {
        return this[LIST].size();
    }

    item(index) {
        return this[LIST].at(index >>> 0) ?? null;
    }

    forEach(run, that) {
        for (let i = 0; i < this.length; i++) run.call(that, this[LIST].at(i), i, this);
    }

    * keys() {
        for (let i = 0; i < this.length; i++) yield i;
    }

    * values() {
        for (let i = 0; i < this.length; i++) yield this[LIST].at(i);
    }

    * entries() {
        for (let i = 0; i < this.length; i++) yield [i, this[LIST].at(i)];
    }
}

class HTMLCollection {
    constructor() {
        checkKey();
    }

    get length() {
        return this[LIST].size();
    }

    item(index) {
        return this[LIST].at(index >>> 0) ?? null;
    }

    namedItem(name) {
        return this[LIST].named(String(name));
    }
}

class NamedNodeMap {
    constructor() {
        checkKey();
    }

    get length() {
        return this[LIST].size();
    }

    item(index) {
        return this[LIST].at(index >>> 0) ?? null;
    }

    getNamedItem(name) {
        return this[LIST].element.getAttributeNode(name);
    }

    getNamedItemNS(namespace, name) {
        return this[LIST].element.getAttributeNodeNS(namespace, name);
    }

    setNamedItem(attribute) {
        return this[LIST].element.setAttributeNode(attribute);
    }

    setNamedItemNS(attribute) {
        return this[LIST].element.setAttributeNode(attribute);
    }

    removeNamedItem(name) {
        const attribute = this.getNamedItem(name) ?? fail('NotFoundError', 'there is no attribute "' + name + '"');
        return this[LIST].element.removeAttributeNode(attribute);
    }

    removeNamedItemNS(namespace, name) {
        const attribute = this.getNamedItemNS(namespace, name) ?? fail('NotFoundError', 'there is no attribute "' + name + '"');
        return this[LIST].element.removeAttributeNode(attribute);
    }
}

for (const type of [NodeList, HTMLCollection, NamedNodeMap]) {
    Object.defineProperty(type.prototype, Symbol.iterator, {
        value: NodeList.prototype.values, writable: true, enumerable: false, configurable: true
    });
}

/** The nodes that `find` gives for `root`, looked for again only when the document has changed. */
class LiveSource {
    constructor(root, find) {
        this.root = root;
        this.find = find;
        this.document = null;
        this.version = -1;
        this.nodes = [];
    }

    all() {
        const owner = this.root._document;
        if (this.document !== owner || this.version !== owner._version) {
            this.nodes = this.find(this.root);
            this.document = owner;
            this.version = owner._version;
        }
        return this.nodes;
    }

    size() {
        return this.all().length;
    }

    at(index) {
        return this.all()[index];
    }

    named(name) {
        if (!name) return null;
        return this.all().find((node) => node.getAttribute('id') === name ||
            node._namespace === XHTML && node.getAttribute('name') === name) ?? null;
    }
}

/** Taking away the first child until there is none is a common loop, so both ends are answered without a list. */
class ChildSource extends LiveSource {
    constructor(node) {
        super(node, childrenOf);
    }

    size() {
        return this.root._count;
    }

    at(index) {
        if (index >= this.root._count) return undefined;
        if (index === 0) return this.root._first;
        if (index === this.root._count - 1) return this.root._last;
        return super.at(index);
    }

    named() {
        return null;
    }
}

function fixedList(nodes) {
    return makeList(NodeList, {size: () => nodes.length, at: (index) => nodes[index]});
}

// ---- The tree ----

/** What a node has as long as nothing else is known about it, so that small nodes stay small. */
class Tree {}
Object.assign(Tree.prototype, {_parent: null, _previous: null, _next: null, _first: null, _last: null, _count: 0, _list: null});

function childrenOf(node) {
    const nodes = [];
    for (let child = node._first; child; child = child._next) nodes.push(child);
    return nodes;
}

/** The next node below `root` in the order of the document, or null. Without recursion, as a tree can be very deep. */
function following(node, root) {
    if (node._first) return node._first;
    while (node !== root) {
        if (node._next) return node._next;
        node = node._parent;
    }
    return null;
}

function findElements(root, matches) {
    const found = [];
    for (let node = following(root, root); node; node = following(node, root)) {
        if (node._type === ELEMENT && matches(node)) found.push(node);
    }
    return found;
}

function rootOf(node) {
    while (node._parent) node = node._parent;
    return node;
}

function isInside(node, ancestor) {
    for (; node; node = node._parent) {
        if (node === ancestor) return true;
    }
    return false;
}

/** Puts a node that has no parent into the tree. */
function link(parent, node, before) {
    const previous = before ? before._previous : parent._last;
    node._parent = parent;
    node._previous = previous;
    node._next = before;
    if (previous) previous._next = node;
    else parent._first = node;
    if (before) before._previous = node;
    else parent._last = node;
    parent._count++;
    parent._document._version++;
}

function unlink(node) {
    const parent = node._parent;
    if (node._previous) node._previous._next = node._next;
    else parent._first = node._next;
    if (node._next) node._next._previous = node._previous;
    else parent._last = node._previous;
    node._parent = node._previous = node._next = null;
    parent._count--;
    parent._document._version++;
}

function adopt(root, owner) {
    if (root._document === owner) return;
    for (let node = root; node; node = following(node, root)) {
        node._document = owner;
        if (node._attributes) for (const attribute of node._attributes) attribute._document = owner;
    }
}

/** Throws unless the node can be put before `child`, in place of `replaced` if there is one. */
function checkInsertion(parent, node, child, replaced) {
    const wrong = () => fail('HierarchyRequestError', 'the node can\'t be put there');
    if (!(node instanceof Node)) throw new TypeError('this is not a node');
    const type = node._type, isInDocument = parent._type === DOCUMENT;
    if (parent._type !== ELEMENT && parent._type !== FRAGMENT && !isInDocument) wrong();
    if (isInside(parent, node)) wrong();
    if (child && child._parent !== parent) fail('NotFoundError', 'the node is not a child of this one');
    if (type === ATTRIBUTE || type === DOCUMENT || type === DOCTYPE && !isInDocument) wrong();
    if (!isInDocument) return;
    const isText = (one) => one._type === TEXT || one._type === CDATA;
    const parts = type === FRAGMENT ? childrenOf(node) : [node];
    const elements = parts.filter((one) => one._type === ELEMENT).length;
    if (parts.some(isText) || elements > 1) wrong();
    const others = childrenOf(parent).filter((one) => one !== replaced);
    const position = child ? childrenOf(parent).indexOf(child) : Infinity;
    const placeOf = (one) => childrenOf(parent).indexOf(one);
    if (elements && others.some((one) => one._type === ELEMENT || one._type === DOCTYPE && placeOf(one) >= position)) wrong();
    if (type === DOCTYPE && others.some((one) => one._type === DOCTYPE || one._type === ELEMENT && placeOf(one) < position)) wrong();
}

function insert(parent, node, before) {
    const nodes = node._type === FRAGMENT ? childrenOf(node) : [node];
    for (const one of nodes) {
        if (one._parent) unlink(one);
        adopt(one, parent._document);
        link(parent, one, before);
    }
}

function copyOne(node, owner) {
    switch (node._type) {
        case ELEMENT: {
            const copy = new Element(KEY, owner, node._namespace, node._name, node._prefix, node._local);
            if (node._attributes) copy._attributes = node._attributes.map((one) => {
                const attribute = copyOne(one, owner);
                attribute._owner = copy;
                return attribute;
            });
            return copy;
        }
        case ATTRIBUTE: return new Attr(KEY, owner, node._namespace, node._name, node._prefix, node._local, node._value);
        case TEXT: return makeData(Text, owner, node._data);
        case CDATA: return makeData(CDATASection, owner, node._data);
        case COMMENT: return makeData(Comment, owner, node._data);
        case INSTRUCTION: return makeInstruction(owner, node._target, node._data);
        case DOCTYPE: return new DocumentType(KEY, owner, node._name, node._publicId, node._systemId);
        case DOCUMENT: return makeDocument(node.constructor, node);
        default: {
            const copy = new DocumentFragment();
            copy._document = owner;
            return copy;
        }
    }
}

function copyTree(node, owner, isDeep) {
    const root = copyOne(node, owner);
    if (!isDeep) return root;
    const target = root._type === DOCUMENT ? root : owner;
    let from = node, to = root;
    for (;;) {
        if (from._first) {
            from = from._first;
            const copy = copyOne(from, target);
            link(to, copy, null);
            to = copy;
            continue;
        }
        while (from !== node && !from._next) {
            from = from._parent;
            to = to._parent;
        }
        if (from === node) return root;
        from = from._next;
        const copy = copyOne(from, target);
        link(to._parent, copy, null);
        to = copy;
    }
}

function areEqual(a, b) {
    if (a._type !== b._type || a._count !== b._count) return false;
    switch (a._type) {
        case ELEMENT: {
            const of = a._attributes ?? [], others = b._attributes ?? [];
            if (a._namespace !== b._namespace || a._prefix !== b._prefix || a._local !== b._local || of.length !== others.length ||
                !of.every((one) => others.some((other) => areEqual(one, other)))) return false;
            break;
        }
        case ATTRIBUTE: return a._namespace === b._namespace && a._local === b._local && a._value === b._value;
        case INSTRUCTION: return a._target === b._target && a._data === b._data;
        case DOCTYPE: return a._name === b._name && a._publicId === b._publicId && a._systemId === b._systemId;
        case TEXT:
        case CDATA:
        case COMMENT: return a._data === b._data;
    }
    for (let x = a._first, y = b._first; x; x = x._next, y = y._next) {
        if (!areEqual(x, y)) return false;
    }
    return true;
}

/** The element whose declarations count for a node, or null. */
function elementOf(node) {
    switch (node._type) {
        case ELEMENT: return node;
        case DOCUMENT: return node.documentElement;
        case ATTRIBUTE: return node._owner;
        case DOCTYPE:
        case FRAGMENT: return null;
        default: return node._parent?._type === ELEMENT ? node._parent : null;
    }
}

function findNamespace(node, prefix) {
    if (prefix === 'xml') return XML;
    if (prefix === 'xmlns') return XMLNS;
    for (let element = elementOf(node); element?._type === ELEMENT; element = element._parent) {
        if (element._namespace !== null && element._prefix === prefix) return element._namespace;
        for (const one of element._attributes ?? []) {
            if (one._namespace === XMLNS && (prefix === null ? one._name === 'xmlns' : one._prefix === 'xmlns' && one._local === prefix)) {
                return one._value || null;
            }
        }
    }
    return null;
}

const orNull = (value) => value === undefined || value === null || value === '' ? null : String(value);

class Node extends Tree {
    constructor(key) {
        super();
        checkKey(key);
    }

    get nodeType() {
        return this._type;
    }

    get nodeName() {
        switch (this._type) {
            case ELEMENT: return this.tagName;
            case TEXT: return '#text';
            case CDATA: return '#cdata-section';
            case INSTRUCTION: return this._target;
            case COMMENT: return '#comment';
            case DOCUMENT: return '#document';
            case FRAGMENT: return '#document-fragment';
            default: return this._name;
        }
    }

    get nodeValue() {
        return this._type === ATTRIBUTE ? this._value : this._data ?? null;
    }

    set nodeValue(value) {
        value = value === null || value === undefined ? '' : String(value);
        if (this._type === ATTRIBUTE) this.value = value;
        else if (this._data !== undefined) this._data = value;
    }

    get textContent() {
        if (this._type === DOCUMENT || this._type === DOCTYPE) return null;
        if (this._type !== ELEMENT && this._type !== FRAGMENT) return this.nodeValue;
        const texts = [];
        for (let node = following(this, this); node; node = following(node, this)) {
            if (node._type === TEXT || node._type === CDATA) texts.push(node._data);
        }
        return texts.join('');
    }

    set textContent(value) {
        if (this._type !== ELEMENT && this._type !== FRAGMENT) {
            this.nodeValue = value;
            return;
        }
        while (this._first) unlink(this._first);
        value = value === null || value === undefined ? '' : String(value);
        if (value) link(this, makeData(Text, this._document, value), null);
    }

    get parentNode() {
        return this._parent;
    }

    get parentElement() {
        return this._parent?._type === ELEMENT ? this._parent : null;
    }

    get childNodes() {
        if (!this._list) this._list = makeList(NodeList, new ChildSource(this));
        return this._list;
    }

    get firstChild() {
        return this._first;
    }

    get lastChild() {
        return this._last;
    }

    get previousSibling() {
        return this._previous;
    }

    get nextSibling() {
        return this._next;
    }

    get ownerDocument() {
        return this._type === DOCUMENT ? null : this._document;
    }

    get isConnected() {
        return rootOf(this._type === ATTRIBUTE && this._owner ? this._owner : this)._type === DOCUMENT;
    }

    get baseURI() {
        return 'about:blank';
    }

    hasChildNodes() {
        return this._first !== null;
    }

    contains(other) {
        return other ? isInside(other, this) : false;
    }

    cloneNode(isDeep) {
        return copyTree(this, this._document, Boolean(isDeep));
    }

    normalize() {
        for (let node = following(this, this); node;) {
            if (node._type !== TEXT) {
                node = following(node, this);
                continue;
            }
            const parts = [node._data];
            while (node._next?._type === TEXT) {
                parts.push(node._next._data);
                unlink(node._next);
            }
            node._data = parts.join('');
            const after = following(node, this);
            if (!node._data) unlink(node);
            node = after;
        }
    }

    isEqualNode(other) {
        return other ? areEqual(this, other) : false;
    }

    isSameNode(other) {
        return this === other;
    }

    compareDocumentPosition(other) {
        if (!(other instanceof Node)) throw new TypeError('this is not a node');
        if (this === other) return 0;
        const pathOf = (node) => {
            const path = [node];
            for (let up = node._owner ?? node._parent; up; up = up._parent) path.push(up);
            return path.reverse();
        };
        const mine = pathOf(this), its = pathOf(other);
        if (mine[0] !== its[0]) return 1 | 32 | (this._document === other._document ? 4 : 2);
        let depth = 0;
        while (depth < mine.length && depth < its.length && mine[depth] === its[depth]) depth++;
        if (depth === mine.length) return 16 | 4;
        if (depth === its.length) return 8 | 2;
        const a = mine[depth], b = its[depth];
        if (a._type === ATTRIBUTE && b._type === ATTRIBUTE) {
            return 32 | (a._owner._attributes.indexOf(a) < b._owner._attributes.indexOf(b) ? 4 : 2);
        }
        // The attributes of an element come before what is in it
        if (a._type === ATTRIBUTE) return 4;
        if (b._type === ATTRIBUTE) return 2;
        for (let node = a._next; node; node = node._next) {
            if (node === b) return 4;
        }
        return 2;
    }

    lookupPrefix(namespace) {
        namespace = orNull(namespace);
        if (namespace === null) return null;
        for (let element = elementOf(this); element?._type === ELEMENT; element = element._parent) {
            if (element._namespace === namespace && element._prefix !== null) return element._prefix;
            for (const one of element._attributes ?? []) {
                if (one._prefix === 'xmlns' && one._value === namespace) return one._local;
            }
        }
        return null;
    }

    lookupNamespaceURI(prefix) {
        return findNamespace(this, orNull(prefix));
    }

    isDefaultNamespace(namespace) {
        return findNamespace(this, null) === orNull(namespace);
    }

    getRootNode() {
        return rootOf(this);
    }

    appendChild(node) {
        checkInsertion(this, node, null, null);
        insert(this, node, null);
        return node;
    }

    insertBefore(node, before = null) {
        checkInsertion(this, node, before, null);
        insert(this, node, before === node ? node._next : before);
        return node;
    }

    replaceChild(node, child) {
        if (!(child instanceof Node)) throw new TypeError('this is not a node');
        checkInsertion(this, node, child, child);
        if (node === child) return child;
        const next = child._next === node ? node._next : child._next;
        unlink(child);
        insert(this, node, next);
        return child;
    }

    removeChild(child) {
        if (!(child instanceof Node)) throw new TypeError('this is not a node');
        if (child._parent !== this) fail('NotFoundError', 'the node is not a child of this one');
        unlink(child);
        return child;
    }
}

const CONSTANTS = {
    ELEMENT_NODE: 1, ATTRIBUTE_NODE: 2, TEXT_NODE: 3, CDATA_SECTION_NODE: 4, ENTITY_REFERENCE_NODE: 5, ENTITY_NODE: 6,
    PROCESSING_INSTRUCTION_NODE: 7, COMMENT_NODE: 8, DOCUMENT_NODE: 9, DOCUMENT_TYPE_NODE: 10, DOCUMENT_FRAGMENT_NODE: 11,
    NOTATION_NODE: 12, DOCUMENT_POSITION_DISCONNECTED: 1, DOCUMENT_POSITION_PRECEDING: 2, DOCUMENT_POSITION_FOLLOWING: 4,
    DOCUMENT_POSITION_CONTAINS: 8, DOCUMENT_POSITION_CONTAINED_BY: 16, DOCUMENT_POSITION_IMPLEMENTATION_SPECIFIC: 32
};
for (const name of Object.keys(CONSTANTS)) {
    for (const target of [Node, Node.prototype]) Object.defineProperty(target, name, {value: CONSTANTS[name], enumerable: true});
}

// ---- What several classes have ----

function elementsNamed(root, name) {
    name = String(name);
    const lower = name.toLowerCase(), isHtml = root._document._isHtml;
    return makeList(HTMLCollection, new LiveSource(root, (from) => findElements(from,
        name === '*' ? () => true : (one) => one._name === (isHtml && one._namespace === XHTML ? lower : name))));
}

function elementsNamedNS(root, namespace, name) {
    namespace = orNull(namespace);
    name = String(name);
    return makeList(HTMLCollection, new LiveSource(root, (from) => findElements(from,
        (one) => (namespace === '*' || one._namespace === namespace) && (name === '*' || one._local === name))));
}

const wordsOf = (text) => text.split(/[\t\n\f\r ]+/).filter(Boolean);

function elementsWithClass(root, names) {
    const wanted = wordsOf(String(names));
    return makeList(HTMLCollection, new LiveSource(root, (from) => wanted.length ? findElements(from, (one) => {
        const words = wordsOf(one.className);
        return wanted.every((name) => words.includes(name));
    }) : []));
}

function add(type, members) {
    Object.defineProperties(type.prototype, Object.fromEntries(Object.entries(Object.getOwnPropertyDescriptors(members)).map(
        ([name, descriptor]) => [name, {...descriptor, enumerable: false}])));
}

const parentMembers = {
    querySelector(selector) {
        return require('selectors').find(this, selector, true)[0] ?? null;
    },
    querySelectorAll(selector) {
        return fixedList(require('selectors').find(this, selector, false));
    },
    get children() {
        return makeList(HTMLCollection, new LiveSource(this, (from) => childrenOf(from).filter((one) => one._type === ELEMENT)));
    },
    get firstElementChild() {
        return elementFrom(this._first, '_next');
    },
    get lastElementChild() {
        return elementFrom(this._last, '_previous');
    },
    get childElementCount() {
        let count = 0;
        for (let child = this._first; child; child = child._next) if (child._type === ELEMENT) count++;
        return count;
    }
};

const queryMembers = {
    getElementsByTagName(name) {
        return elementsNamed(this, name);
    },
    getElementsByTagNameNS(namespace, name) {
        return elementsNamedNS(this, namespace, name);
    },
    getElementsByClassName(names) {
        return elementsWithClass(this, names);
    }
};

const idMember = {
    getElementById(id) {
        id = String(id);
        if (!id) return null;
        for (let node = following(this, this); node; node = following(node, this)) {
            if (node._type === ELEMENT && attributeOf(node, null, 'id')?._value === id) return node;
        }
        return null;
    }
};

const siblingMembers = {
    get nextElementSibling() {
        return elementFrom(this._next, '_next');
    },
    get previousElementSibling() {
        return elementFrom(this._previous, '_previous');
    }
};

const removeMember = {
    remove() {
        if (this._parent) unlink(this);
    }
};

function elementFrom(node, direction) {
    while (node && node._type !== ELEMENT) node = node[direction];
    return node;
}

// ---- Elements ----

function attributeOf(element, namespace, local) {
    return element._attributes?.find((one) => one._local === local && one._namespace === namespace) ?? null;
}

function addAttribute(element, attribute) {
    attribute._owner = element;
    (element._attributes ??= []).push(attribute);
    element._document._version++;
}

class Element extends Node {
    constructor(key, owner, namespace, name, prefix, local) {
        super(key);
        this._document = owner;
        this._namespace = namespace;
        this._name = name;
        this._prefix = prefix;
        this._local = local;
        this._attributes = null;
    }

    get namespaceURI() {
        return this._namespace;
    }

    get prefix() {
        return this._prefix;
    }

    get localName() {
        return this._local;
    }

    get tagName() {
        return this._document._isHtml && this._namespace === XHTML ? this._name.toUpperCase() : this._name;
    }

    get id() {
        return attributeOf(this, null, 'id')?._value ?? '';
    }

    set id(value) {
        this.setAttribute('id', value);
    }

    get className() {
        return attributeOf(this, null, 'class')?._value ?? '';
    }

    set className(value) {
        this.setAttribute('class', value);
    }

    get attributes() {
        const element = this;
        return makeList(NamedNodeMap, {
            element,
            size: () => element._attributes?.length ?? 0,
            at: (index) => element._attributes?.[index],
            named: (name) => element.getAttributeNode(name)
        });
    }

    hasAttributes() {
        return Boolean(this._attributes?.length);
    }

    getAttributeNode(name) {
        name = String(name);
        if (this._document._isHtml && this._namespace === XHTML) name = name.toLowerCase();
        return this._attributes?.find((one) => one._name === name) ?? null;
    }

    getAttributeNodeNS(namespace, name) {
        return attributeOf(this, orNull(namespace), String(name));
    }

    getAttribute(name) {
        return this.getAttributeNode(name)?._value ?? null;
    }

    getAttributeNS(namespace, name) {
        return this.getAttributeNodeNS(namespace, name)?._value ?? null;
    }

    getAttributeNames() {
        return (this._attributes ?? []).map((one) => one._name);
    }

    hasAttribute(name) {
        return this.getAttributeNode(name) !== null;
    }

    hasAttributeNS(namespace, name) {
        return this.getAttributeNodeNS(namespace, name) !== null;
    }

    setAttribute(name, value) {
        name = String(name);
        value = String(value);
        checkName(name);
        const attribute = this.getAttributeNode(name);
        if (attribute) {
            attribute.value = value;
            return;
        }
        if (this._document._isHtml && this._namespace === XHTML) name = name.toLowerCase();
        addAttribute(this, new Attr(KEY, this._document, null, name, null, name, value));
    }

    setAttributeNS(namespace, qualified, value) {
        const parts = splitName(namespace, qualified);
        value = String(value);
        const attribute = attributeOf(this, parts.namespace, parts.local);
        if (attribute) attribute.value = value;
        else addAttribute(this, new Attr(KEY, this._document, parts.namespace, parts.name, parts.prefix, parts.local, value));
    }

    setAttributeNode(attribute) {
        if (!(attribute instanceof Attr)) throw new TypeError('this is not an attribute');
        if (attribute._owner === this) return attribute;
        if (attribute._owner) fail('InUseAttributeError', 'the attribute belongs to another element');
        attribute._document = this._document;
        const old = attributeOf(this, attribute._namespace, attribute._local);
        if (!old) {
            addAttribute(this, attribute);
            return null;
        }
        this._attributes[this._attributes.indexOf(old)] = attribute;
        attribute._owner = this;
        old._owner = null;
        this._document._version++;
        return old;
    }

    setAttributeNodeNS(attribute) {
        return this.setAttributeNode(attribute);
    }

    removeAttributeNode(attribute) {
        const index = this._attributes?.indexOf(attribute) ?? -1;
        if (index < 0) fail('NotFoundError', 'the element doesn\'t have this attribute');
        this._attributes.splice(index, 1);
        attribute._owner = null;
        this._document._version++;
        return attribute;
    }

    removeAttribute(name) {
        const attribute = this.getAttributeNode(name);
        if (attribute) this.removeAttributeNode(attribute);
    }

    removeAttributeNS(namespace, name) {
        const attribute = this.getAttributeNodeNS(namespace, name);
        if (attribute) this.removeAttributeNode(attribute);
    }

    matches(selector) {
        return require('selectors').matches(this, selector);
    }

    closest(selector) {
        return require('selectors').closest(this, selector);
    }
}

class Attr extends Node {
    constructor(key, owner, namespace, name, prefix, local, value) {
        super(key);
        this._document = owner;
        this._namespace = namespace;
        this._name = name;
        this._prefix = prefix;
        this._local = local;
        this._value = value;
        this._owner = null;
    }

    get name() {
        return this._name;
    }

    get value() {
        return this._value;
    }

    set value(value) {
        this._value = String(value);
        this._document._version++;
    }

    get localName() {
        return this._local;
    }

    get prefix() {
        return this._prefix;
    }

    get namespaceURI() {
        return this._namespace;
    }

    get specified() {
        return true;
    }

    get ownerElement() {
        return this._owner;
    }
}

// ---- Texts ----

function makeData(type, owner, data) {
    const node = Reflect.construct(CharacterData, [KEY], type);
    node._document = owner;
    node._data = data;
    return node;
}

function makeInstruction(owner, target, data) {
    const node = makeData(ProcessingInstruction, owner, data);
    node._target = target;
    return node;
}

class CharacterData extends Node {
    get data() {
        return this._data;
    }

    set data(value) {
        this._data = value === null ? '' : String(value);
    }

    get length() {
        return this._data.length;
    }

    substringData(offset, count) {
        offset >>>= 0;
        if (offset > this._data.length) fail('IndexSizeError', 'the text is shorter');
        return this._data.slice(offset, offset + (count >>> 0));
    }

    replaceData(offset, count, text) {
        offset >>>= 0;
        if (offset > this._data.length) fail('IndexSizeError', 'the text is shorter');
        this._data = this._data.slice(0, offset) + String(text) + this._data.slice(offset + (count >>> 0));
    }

    appendData(text) {
        this._data += String(text);
    }

    insertData(offset, text) {
        this.replaceData(offset, 0, text);
    }

    deleteData(offset, count) {
        this.replaceData(offset, count, '');
    }
}

class Text extends CharacterData {
    constructor(data = '') {
        super(KEY);
        this._document = page;
        this._data = String(data);
    }

    get wholeText() {
        let first = this;
        const isText = (node) => node?._type === TEXT || node?._type === CDATA;
        while (isText(first._previous)) first = first._previous;
        const parts = [];
        for (let node = first; isText(node); node = node._next) parts.push(node._data);
        return parts.join('');
    }

    splitText(offset) {
        offset >>>= 0;
        if (offset > this._data.length) fail('IndexSizeError', 'the text is shorter');
        const rest = makeData(this.constructor, this._document, this._data.slice(offset));
        this._data = this._data.slice(0, offset);
        if (this._parent) link(this._parent, rest, this._next);
        return rest;
    }
}

class CDATASection extends Text {
    constructor() {
        checkKey();
        super();
    }
}

class Comment extends CharacterData {
    constructor(data = '') {
        super(KEY);
        this._document = page;
        this._data = String(data);
    }
}

class ProcessingInstruction extends CharacterData {
    get target() {
        return this._target;
    }
}

class DocumentType extends Node {
    constructor(key, owner, name, publicId, systemId) {
        super(key);
        this._document = owner;
        this._name = name;
        this._publicId = publicId;
        this._systemId = systemId;
    }

    get name() {
        return this._name;
    }

    get publicId() {
        return this._publicId;
    }

    get systemId() {
        return this._systemId;
    }
}

class DocumentFragment extends Node {
    constructor() {
        super(KEY);
        this._document = page;
    }
}

// ---- Documents ----

/** @param like a document or an object with the same fields: _isHtml, _contentType, _declaration. */
function makeDocument(type, like) {
    const document = new Document();
    if (type !== Document) Object.setPrototypeOf(document, type.prototype);
    document._isHtml = like._isHtml;
    document._contentType = like._contentType;
    document._declaration = like._declaration ?? null;
    return document;
}

class Document extends Node {
    constructor() {
        super(KEY);
        this._document = this;
        // Counts the changes of the tree, so that lists know when they are out of date
        this._version = 0;
        this._isHtml = false;
        this._contentType = 'application/xml';
        // What stood in <?xml ...?>: {version, encoding, standalone}
        this._declaration = null;
    }

    get documentElement() {
        return elementFrom(this._first, '_next');
    }

    get doctype() {
        let node = this._first;
        while (node && node._type !== DOCTYPE) node = node._next;
        return node;
    }

    get xmlVersion() {
        return this._isHtml ? null : this._declaration?.version ?? '1.0';
    }

    get xmlEncoding() {
        return this._declaration?.encoding ?? null;
    }

    get xmlStandalone() {
        return this._declaration?.standalone === 'yes';
    }

    get characterSet() {
        return 'UTF-8';
    }

    get contentType() {
        return this._contentType;
    }

    createElement(name) {
        name = String(name);
        checkName(name);
        if (this._isHtml) name = name.toLowerCase();
        const isXhtml = this._isHtml || this._contentType === 'application/xhtml+xml';
        return new Element(KEY, this, isXhtml ? XHTML : null, name, null, name);
    }

    createElementNS(namespace, qualified) {
        const parts = splitName(namespace, qualified);
        return new Element(KEY, this, parts.namespace, parts.name, parts.prefix, parts.local);
    }

    createTextNode(data) {
        return makeData(Text, this, String(data));
    }

    createComment(data) {
        return makeData(Comment, this, String(data));
    }

    createCDATASection(data) {
        data = String(data);
        if (this._isHtml) fail('NotSupportedError', 'HTML has no CDATA sections');
        if (data.includes(']]>')) fail('InvalidCharacterError', 'the text has the end of the section in it');
        return makeData(CDATASection, this, data);
    }

    createProcessingInstruction(target, data) {
        target = String(target);
        data = String(data);
        checkName(target);
        if (data.includes('?>')) fail('InvalidCharacterError', 'the text has the end of the instruction in it');
        return makeInstruction(this, target, data);
    }

    createDocumentFragment() {
        const fragment = new DocumentFragment();
        fragment._document = this;
        return fragment;
    }

    createAttribute(name) {
        name = String(name);
        checkName(name);
        if (this._isHtml) name = name.toLowerCase();
        return new Attr(KEY, this, null, name, null, name, '');
    }

    createAttributeNS(namespace, qualified) {
        const parts = splitName(namespace, qualified);
        return new Attr(KEY, this, parts.namespace, parts.name, parts.prefix, parts.local, '');
    }

    importNode(node, isDeep) {
        if (!(node instanceof Node)) throw new TypeError('this is not a node');
        if (node._type === DOCUMENT) fail('NotSupportedError', 'a document can\'t be imported');
        return copyTree(node, this, Boolean(isDeep));
    }

    adoptNode(node) {
        if (!(node instanceof Node)) throw new TypeError('this is not a node');
        if (node._type === DOCUMENT) fail('NotSupportedError', 'a document can\'t be adopted');
        if (node._owner) node._owner.removeAttributeNode(node);
        if (node._parent) unlink(node);
        adopt(node, this);
        return node;
    }

    evaluate(expression, node, resolver, type, result) {
        return require('xpath').evaluate(this, expression, node, resolver, type, result);
    }
}

class XMLDocument extends Document {
    constructor() {
        checkKey();
        super();
    }
}

for (const type of [Document, DocumentFragment, Element]) add(type, parentMembers);
for (const type of [Document, Element]) add(type, queryMembers);
for (const type of [Document, DocumentFragment]) add(type, idMember);
for (const type of [Element, CharacterData]) add(type, siblingMembers);
for (const type of [Element, CharacterData, DocumentType]) add(type, removeMember);

const types = [[Element, ELEMENT], [Attr, ATTRIBUTE], [Text, TEXT], [CDATASection, CDATA], [ProcessingInstruction, INSTRUCTION],
    [Comment, COMMENT], [Document, DOCUMENT], [DocumentType, DOCTYPE], [DocumentFragment, FRAGMENT]];
// Can't be deleted, so it survives runtime.js
for (const [type, number] of types) Object.defineProperty(type.prototype, '_type', {value: number});

class DOMParser {
    parseFromString(source, type) {
        return require('xml').parse(String(source), String(type));
    }
}

class XMLSerializer {
    serializeToString(node) {
        if (!(node instanceof Node)) throw new TypeError('this is not a node');
        return require('xml').serialize(node);
    }
}

exports.classes = {
    Node, Document, XMLDocument, DocumentFragment, DocumentType, Element, Attr, CharacterData, Text, CDATASection, Comment,
    ProcessingInstruction, NodeList, HTMLCollection, NamedNodeMap, DOMParser, XMLSerializer
};
for (const name of Object.keys(exports.classes)) {
    Object.defineProperty(exports.classes[name].prototype, Symbol.toStringTag, {value: name, configurable: true});
}

/** The page that the script runs in: an empty HTML document, which runtime.js locks. */
const page = makeDocument(Document, {_isHtml: true, _contentType: 'text/html'});
exports.page = page;

/** For the parsers, which have checked everything themselves. */
exports.builder = {
    document: (isHtml, contentType) => makeDocument(isHtml ? Document : XMLDocument, {_isHtml: isHtml, _contentType: contentType}),
    element: (owner, namespace, name, prefix, local) => new Element(KEY, owner, namespace, name, prefix, local),
    attribute(element, namespace, name, prefix, local, value) {
        addAttribute(element, new Attr(KEY, element._document, namespace, name, prefix, local, value));
    },
    text: (owner, data) => makeData(Text, owner, data),
    cdata: (owner, data) => makeData(CDATASection, owner, data),
    comment: (owner, data) => makeData(Comment, owner, data),
    instruction: makeInstruction,
    doctype: (owner, name, publicId, systemId) => new DocumentType(KEY, owner, name, publicId, systemId),
    append: (parent, node) => link(parent, node, null)
};
exports.following = following;
exports.XHTML = XHTML;
exports.XML = XML;
exports.XMLNS = XMLNS;
