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
 * Goes through KEPT_CLASSES and KEPT_MEMBERS of runtime.js: each name has at least one check here of what it does, not only
 * that it is there. checkList(classes, members) gets the two lists and gives the texts of all that is wrong.
 * It also runs in a browser: Firefox only lacks xmlVersion, xmlEncoding and xmlStandalone and writes three of the XML texts
 * in another way.
 */
function checkList(classes, members) {
    'use strict';

    const XHTML = 'http://www.w3.org/1999/xhtml', XML = 'http://www.w3.org/XML/1998/namespace', LINK = 'http://www.w3.org/1999/xlink';
    const read = (text, type = 'application/xml') => new DOMParser().parseFromString(text, type);
    const write = (node) => new XMLSerializer().serializeToString(node);
    const book = () => read('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><!DOCTYPE b PUBLIC "p" "s"><!--c--><b xmlns:l="' + LINK +
        '" id="top" class="x  y"><i id="1" l:href="h">one</i>two<i id="2"/><![CDATA[<3>]]><?go now?><u><i id="3" class="y"/></u></b>');
    const ids = (list) => Array.from(list, (one) => one.id).join();
    const nameOf = (run) => {
        try {
            run();
            return 'nothing';
        } catch (error) {
            return error.name;
        }
    };
    /** Runs `change` on the root of a small tree and writes what has become of it. */
    const changed = (change, text = '<r><a/><b/></r>') => {
        const document = read(text);
        change(document.documentElement, document);
        return write(document);
    };
    const attribute = () => book().querySelector('i').getAttributeNodeNS(LINK, 'href');
    const word = (data) => read('<r>' + data + '</r>').documentElement.firstChild;
    const edit = (run) => {
        const node = word('abcdef');
        run(node);
        return node.data;
    };
    const find = (expression, type, node) => {
        const document = book();
        return document.evaluate(expression, node ? node(document) : document, (prefix) => prefix === 'l' ? LINK : null, type, null);
    };
    const chained = (list) => [...list].join();
    const bytes = (...values) => new Uint8Array(values);

    // [names, how, expected]
    const checks = [
        // ---- The language ----
        ['Object', () => Object.entries({a: 1}).join(), 'a,1'],
        ['Function', () => new Function('a', 'return a + 1')(1), 2],
        ['Array', () => [1, 2, 3].at(-1), 3],
        ['Number', () => Number('0x10'), 16],
        ['Boolean', () => Boolean(''), false],
        ['String', () => 'aXbX'.replaceAll('X', '-'), 'a-b-'],
        ['Symbol', () => typeof Symbol.iterator, 'symbol'],
        ['BigInt', () => String(BigInt(2) ** BigInt(70)), '1180591620717411303424'],
        ['Date', () => new Date(Date.UTC(2020, 1, 29)).toISOString(), '2020-02-29T00:00:00.000Z'],
        ['Promise', () => typeof Promise.allSettled([]).then, 'function'],
        ['RegExp', () => /(?<=a)(?<x>\p{Lu})/u.exec('aÄ').groups.x, 'Ä'],
        ['Map', () => new Map([[1, 2]]).get(1), 2],
        ['Set', () => new Set([1, 1]).size, 1],
        ['WeakMap', () => { const key = {}; return new WeakMap([[key, 1]]).get(key); }, 1],
        ['WeakSet', () => { const key = {}; return new WeakSet([key]).has(key); }, true],
        ['WeakRef', () => { const key = {a: 1}; return new WeakRef(key).deref().a; }, 1],
        ['FinalizationRegistry', () => typeof new FinalizationRegistry(() => {}).register, 'function'],
        ['Proxy', () => new Proxy({}, {get: (_, key) => key}).abc, 'abc'],
        ['Iterator', () => typeof Iterator.prototype, 'object'],
        ['ArrayBuffer', () => new ArrayBuffer(8).slice(2).byteLength, 6],
        ['DataView', () => new DataView(bytes(1, 2).buffer).getUint16(0), 258],
        ['Int8Array', () => new Int8Array([200])[0], -56],
        ['Uint8Array', () => new Uint8Array([300])[0], 44],
        ['Uint8ClampedArray', () => new Uint8ClampedArray([300])[0], 255],
        ['Int16Array', () => new Int16Array([40000])[0], -25536],
        ['Uint16Array', () => new Uint16Array([70000])[0], 4464],
        ['Int32Array', () => new Int32Array([2 ** 31])[0], -(2 ** 31)],
        ['Uint32Array', () => new Uint32Array([-1])[0], 2 ** 32 - 1],
        ['BigInt64Array', () => String(new BigInt64Array([BigInt(-1)])[0]), '-1'],
        ['BigUint64Array', () => String(new BigUint64Array([BigInt(-1)])[0]), '18446744073709551615'],
        ['Float32Array', () => new Float32Array([0.5])[0], 0.5],
        ['Float64Array', () => new Float64Array([0.1])[0], 0.1],
        ['Error', () => new Error('a', {cause: 'b'}).cause, 'b'],
        ['AggregateError', () => new AggregateError([1, 2]).errors.length, 2],
        ['EvalError RangeError ReferenceError SyntaxError TypeError URIError', () => [EvalError, RangeError, ReferenceError, SyntaxError,
            TypeError, URIError].map((type) => new type('a') instanceof Error && new type('a').name).join(),
        'EvalError,RangeError,ReferenceError,SyntaxError,TypeError,URIError'],
        ['DOMException', () => { const error = new DOMException('a', 'NotFoundError'); return [error.name, error.code, error.message].join(); },
            'NotFoundError,8,a'],

        // ---- Texts and bytes ----
        ['TextEncoder', () => chained(new TextEncoder().encode('ä€😀\ud800')), '195,164,226,130,172,240,159,152,128,239,191,189'],
        ['TextEncoder', () => { const {read: got, written} = new TextEncoder().encodeInto('aä€', new Uint8Array(4)); return [got, written].join(); }, '2,3'],
        ['TextDecoder', () => new TextDecoder().decode(bytes(0xef, 0xbb, 0xbf, 0xc3, 0xa4)), 'ä'],
        ['TextDecoder', () => new TextDecoder().decode(bytes(0x61, 0xf0, 0x9f, 0x92, 0x41, 0xe2, 0x82, 0xff, 0xed, 0xa0, 0x80)),
            'a\ufffdA\ufffd\ufffd\ufffd\ufffd\ufffd'],
        ['TextDecoder', () => nameOf(() => new TextDecoder('utf-8', {fatal: true}).decode(bytes(0xff))), 'TypeError'],
        ['TextDecoder', () => nameOf(() => new TextDecoder('no-such')), 'RangeError'],
        ['TextDecoder', () => new TextDecoder('windows-1251').decode(bytes(0xcf, 0xf0, 0xe8, 0xe2, 0xe5, 0xf2, 0xb8, 0x88)), 'Приветё€'],
        ['TextDecoder', () => ['ibm866', 'koi8-r', 'macintosh', 'iso-8859-2', 'iso-8859-7', 'windows-1250', 'windows-1253', 'latin1', 'x-mac-cyrillic']
            .map((name) => new TextDecoder(name).decode(bytes(0xe1, 0xa4))).join(), 'сд,А╓,·§,á¤,α€,á¤,α¤,á¤,б§'],
        ['TextDecoder', () => new TextDecoder('ASCII').encoding + new TextDecoder(' Utf-16 ').encoding, 'windows-1252utf-16le'],
        ['TextDecoder', () => new TextDecoder('utf-16be').decode(bytes(0xd8, 0x3d, 0xde, 0x00, 0xdc, 0x00, 0x41)), '😀\ufffd\ufffd'],
        ['TextDecoder', () => {
            const decoder = new TextDecoder();
            return Array.from([0xef, 0xbb, 0xbf, 0xf0, 0x9f, 0x98, 0x80, 0x41], (byte) => decoder.decode(bytes(byte), {stream: true})).join('|') + decoder.decode();
        }, '||||||😀|A'],
        ['TextDecoder', () => { const decoder = new TextDecoder('utf-16le'); return Array.from([0x3d, 0xd8, 0, 0xde], (byte) =>
            decoder.decode(bytes(byte), {stream: true})).join('|'); }, '|||😀'],

        // ---- Addresses; tests/url.js has many more ----
        ['URL', () => new URL('../b?q=1#h', 'HTTPS://User:pw@Example.ORG:443/a/x/y').href, 'https://User:pw@example.org/a/b?q=1#h'],
        ['URL', () => { const url = new URL('http://a/'); url.searchParams.append('k', 'ä &'); url.port = '81'; return String(url); }, 'http://a:81/?k=%C3%A4+%26'],
        ['URL', () => nameOf(() => new URL('/a')), 'TypeError'],
        ['URLSearchParams', () => { const list = new URLSearchParams('?b=2&a=1&b=3'); list.sort(); list.delete('b', '3'); return list + '|' + chained(list.keys()); },
            'a=1&b=2|a,b'],

        // ---- Reading and writing ----
        ['DOMParser DOMParser.parseFromString', () => read('<a>&lt;&#x41;&amp;</a>').documentElement.textContent, '<A&'],
        ['DOMParser.parseFromString', () => ['<a>', '<a></b>', '<a b=1/>', '<a>&x;</a>', '<a/><b/>', '<p:a/>', '', '<a>a & b</a>', '<a b="1" b="2"/>', '<a b="<"/>',
            '<a/>x', '<a>&#0;</a>'].map((text) => read(text).getElementsByTagName('parsererror').length).join(''), '111111111111'],
        ['DOMParser.parseFromString', () => nameOf(() => read('<a/>', 'text/plain')), 'TypeError'],
        ['DOMParser.parseFromString', () => read('<!DOCTYPE a [<!ENTITY x "y&#33;"><!ENTITY z "&x;z">]><a b="&z;">&x;</a>').documentElement.textContent, 'y!'],
        ['DOMParser.parseFromString', () => { const page = read('<title>T &amp; t</title><p class=x>a<br>b<p>c<ul><li>1<li>2</ul>', 'text/html');
            return page.querySelector('title').textContent + page.querySelectorAll('p').length + page.querySelectorAll('ul > li').length + page.querySelector('.x').tagName; },
        'T & t22P'],
        ['XMLSerializer XMLSerializer.serializeToString', () => write(read('<a x="&quot;&lt;&#10;"><b/>&lt;&gt;"<c></c></a>')), '<a x="&quot;&lt;&#10;"><b/>&lt;&gt;"<c/></a>'],
        ['XMLSerializer.serializeToString', () => changed((root, document) => {
            const child = document.createElementNS('u', 'p:c');
            child.setAttributeNS(LINK, 'l:href', 'x');
            root.replaceChildren?.();
            root.textContent = '';
            root.appendChild(child).appendChild(document.createElementNS('u', 'd'));
            root.appendChild(document.createElementNS('v', 'e')).appendChild(document.createElementNS(null, 'f'));
        }), '<r><p:c xmlns:p="u" xmlns:l="' + LINK + '" l:href="x"><p:d/></p:c><e xmlns="v"><f xmlns=""/></e></r>'],

        // ---- Nodes ----
        ['Node.nodeType Node.nodeName Node.nodeValue Node.childNodes', () => [...book().childNodes, ...book().documentElement.childNodes]
            .map((node) => [node.nodeType, node.nodeName, node.nodeValue].join(':')).join(' '),
        '10:b: 8:#comment:c 1:b: 1:i: 3:#text:two 1:i: 4:#cdata-section:<3> 7:go:now 1:u:'],
        ['Node Node.textContent', () => changed((root) => { root.textContent = root.textContent + '<'; }, '<r>a<b>c</b><!--d--></r>'), '<r>ac&lt;</r>'],
        ['Node.parentNode Node.parentElement', () => { const root = book().documentElement; return [root.parentNode.nodeType, root.parentElement, root.firstChild.parentElement === root].join(); }, '9,,true'],
        ['Node.firstChild Node.lastChild Node.previousSibling Node.nextSibling', () => { const root = book().documentElement;
            return [root.firstChild.nextSibling.data, root.lastChild.previousSibling.target, root.firstChild.previousSibling, root.lastChild.nextSibling].join(); }, 'two,go,,'],
        ['Node.ownerDocument Node.isConnected Node.baseURI', () => { const one = document.createElement('a');
            return [one.ownerDocument === document, document.ownerDocument, one.isConnected, typeof one.baseURI, book().documentElement.isConnected].join(); }, 'true,,false,string,true'],
        ['Node.namespaceURI Node.prefix Node.localName Node.attributes Node.hasAttributes', () => { const one = book().createElementNS('u', 'p:q');
            return [one.namespaceURI, one.prefix, one.localName, one.attributes.length, one.hasAttributes()].join(); }, 'u,p,q,0,false'],
        ['Node.hasChildNodes Node.contains', () => { const root = book().documentElement; return [root.hasChildNodes(), root.firstChild.firstChild.hasChildNodes(),
            root.contains(root.lastChild.firstChild), root.lastChild.contains(root), root.contains(null)].join(); }, 'true,false,true,false,false'],
        ['Node.cloneNode Node.isEqualNode Node.isSameNode', () => { const root = book().documentElement, copy = root.cloneNode(true), flat = root.cloneNode();
            return [copy.isEqualNode(root), copy.isSameNode(root), flat.isEqualNode(root), flat.childNodes.length, copy.parentNode, copy.lastChild.firstChild.id].join(); }, 'true,false,false,0,,3'],
        ['Node.normalize', () => changed((root, document) => { root.textContent = ''; for (const text of ['a', '', 'b']) root.appendChild(document.createTextNode(text));
            root.normalize(); root.setAttribute('n', root.childNodes.length); }), '<r n="1">ab</r>'],
        ['Node.compareDocumentPosition', () => { const root = book().documentElement, a = root.firstChild, b = root.lastChild;
            return [root.compareDocumentPosition(a), a.compareDocumentPosition(root), a.compareDocumentPosition(b), b.compareDocumentPosition(a), a.compareDocumentPosition(a),
                a.compareDocumentPosition(a.attributes[0]), document.compareDocumentPosition(root) & 1].join(); }, '20,10,4,2,0,20,1'],
        ['Node.lookupPrefix Node.lookupNamespaceURI Node.isDefaultNamespace', () => { const one = read('<a xmlns="d" xmlns:p="u"><b/></a>').documentElement.firstChild;
            return [one.lookupPrefix('u'), one.lookupNamespaceURI('p'), one.lookupNamespaceURI(null), one.lookupPrefix('d'), one.isDefaultNamespace('d')].join(); }, 'p,u,d,,true'],
        ['Node.getRootNode', () => { const one = document.createElement('a'), two = one.appendChild(document.createElement('b')); return two.getRootNode() === one; }, true],
        ['Node.appendChild Node.insertBefore Node.replaceChild Node.removeChild', () => changed((root, document) => {
            root.appendChild(root.firstChild);
            root.insertBefore(document.createElement('c'), root.lastChild);
            root.replaceChild(document.createComment('d'), root.firstChild);
            const part = document.createDocumentFragment();
            part.appendChild(document.createElement('e'));
            part.appendChild(document.createElement('f'));
            root.insertBefore(part, root.firstChild);
            root.removeChild(root.lastChild);
        }), '<r><e/><f/><!--d--><c/></r>'],
        ['Node.appendChild Node.removeChild Node.insertBefore', () => [(root) => root.firstChild.appendChild(root), (root) => root.removeChild(root), (root, document) => document.appendChild(document.createElement('x')),
            (root, document) => root.insertBefore(document.createElement('x'), document), (root, document) => document.appendChild(document.createTextNode('x'))]
            .map((run) => nameOf(() => changed(run))).join(), 'HierarchyRequestError,NotFoundError,HierarchyRequestError,NotFoundError,HierarchyRequestError'],

        // ---- Documents ----
        ['Document Document.documentElement Document.doctype', () => { const one = book(); return [new Document().documentElement, one.documentElement.id, one.doctype.name].join(); }, ',top,b'],
        ['Document.xmlVersion Document.xmlEncoding Document.xmlStandalone', () => { const one = book(); return [one.xmlVersion, one.xmlEncoding, one.xmlStandalone].join(); },
            '1.0,UTF-8,true'],
        ['Document.characterSet Document.contentType', () => [book().characterSet, book().contentType, document.contentType].join(), 'UTF-8,application/xml,text/html'],
        ['Document.getElementById DocumentFragment.getElementById', () => { const part = document.createDocumentFragment(); part.appendChild(document.createElement('p')).id = 'q';
            return [book().getElementById('3').parentNode.nodeName, book().getElementById('4'), part.getElementById('q').tagName].join(); }, 'u,,P'],
        ['Document.createElement Document.createElementNS', () => { const page = document.createElement('Ab'), plain = book().createElement('Ab');
            return [page.tagName, page.localName, page.namespaceURI, plain.tagName, plain.namespaceURI, nameOf(() => book().createElement('a b')), nameOf(() => book().createElementNS(null, 'a:b'))].join(); },
        'AB,ab,' + XHTML + ',Ab,,InvalidCharacterError,NamespaceError'],
        ['Document.createTextNode Document.createComment Document.createCDATASection Document.createProcessingInstruction Document.createDocumentFragment', () => changed((root, one) => {
            const part = one.createDocumentFragment();
            for (const node of [one.createTextNode('<'), one.createComment('c'), one.createCDATASection('<'), one.createProcessingInstruction('t', 'd')]) part.appendChild(node);
            root.appendChild(part);
        }), '<r><a/><b/>&lt;<!--c--><![CDATA[<]]><?t d?></r>'],
        ['Document.createAttribute Document.createAttributeNS', () => { const one = book().createAttribute('a'), two = book().createAttributeNS('u', 'p:b'); return [one.name, one.value, two.prefix, two.localName].join(); }, 'a,,p,b'],
        ['Document.importNode Document.adoptNode', () => { const from = book(), to = read('<r/>'), node = from.documentElement.firstChild;
            const copy = to.importNode(node, true), moved = to.adoptNode(node);
            return [copy.ownerDocument === to, copy.textContent, copy === node, moved === node, moved.ownerDocument === to, moved.parentNode, from.documentElement.firstChild.data].join(); }, 'true,one,false,true,true,,two'],
        ['XMLDocument', () => [book() instanceof XMLDocument, book() instanceof Document, nameOf(() => new XMLDocument())].join(), 'true,true,TypeError'],
        ['DocumentFragment', () => new DocumentFragment().nodeName, '#document-fragment'],
        ['DocumentType DocumentType.name DocumentType.publicId DocumentType.systemId DocumentType.remove', () => { const one = book(), type = one.doctype; type.remove();
            return [type.name, type.publicId, type.systemId, one.doctype, type instanceof DocumentType].join(); }, 'b,p,s,,true'],

        // ---- What documents and elements share ----
        ['Document.getElementsByTagName Element.getElementsByTagName', () => { const one = book(); return [ids(one.getElementsByTagName('i')), one.getElementsByTagName('*').length, ids(one.querySelector('u').getElementsByTagName('i'))].join('|'); }, '1,2,3|5|3'],
        ['Document.getElementsByTagNameNS Element.getElementsByTagNameNS', () => { const one = read('<a xmlns="u"><b/><b xmlns="v"/></a>');
            return [one.getElementsByTagNameNS('v', 'b').length, one.getElementsByTagNameNS('*', 'b').length, one.documentElement.getElementsByTagNameNS('u', '*').length].join(); }, '1,2,1'],
        ['Document.getElementsByClassName Element.getElementsByClassName', () => { const one = book(); return [ids(one.getElementsByClassName('y')), ids(one.getElementsByClassName('y x')), ids(one.documentElement.getElementsByClassName('y'))].join('|'); }, 'top,3|top|3'],
        ['Document.querySelector DocumentFragment.querySelector Element.querySelector', () => { const one = book(), part = one.createDocumentFragment(); part.appendChild(one.documentElement.lastChild);
            return [one.querySelector('i:nth-child(2)').id, part.querySelector('i').id, one.querySelector('q'), part.querySelector('u').querySelector('u i').id].join(); }, '2,3,,3'],
        ['Document.querySelectorAll DocumentFragment.querySelectorAll Element.querySelectorAll', () => { const one = book(), part = one.createDocumentFragment(); part.appendChild(one.documentElement.lastChild);
            return [ids(one.querySelectorAll('i')), ids(part.querySelectorAll('i')), ids(book().documentElement.querySelectorAll('u, .y'))].join('|'); }, '1,2|3|,3'],
        ['Document.children DocumentFragment.children Element.children', () => { const one = book(), part = one.createDocumentFragment(); part.appendChild(one.createComment('')); part.appendChild(one.createElement('q'));
            return [one.children.length, part.children[0].nodeName, one.documentElement.children.length].join(); }, '1,q,3'],
        ['Document.firstElementChild DocumentFragment.firstElementChild Element.firstElementChild Document.lastElementChild DocumentFragment.lastElementChild Element.lastElementChild ' +
            'Document.childElementCount DocumentFragment.childElementCount Element.childElementCount', () => { const one = book(), root = one.documentElement, part = one.createDocumentFragment();
            part.appendChild(root.cloneNode(true));
            return [one, part, root].map((node) => [node.firstElementChild.nodeName, node.lastElementChild.nodeName, node.childElementCount].join('')).join(); }, 'bb1,bb1,iu3'],

        // ---- Elements ----
        ['Element Element.tagName Element.namespaceURI Element.prefix Element.localName', () => { const one = book().createElementNS('u', 'p:Q'); return [one.tagName, one.namespaceURI, one.prefix, one.localName, one instanceof Element].join(); }, 'p:Q,u,p,Q,true'],
        ['Element.id Element.className', () => changed((root) => { root.id = 'a"'; root.className = 'b'; }, '<r/>'), '<r id="a&quot;" class="b"/>'],
        ['Element.attributes Element.hasAttributes Element.getAttributeNames', () => { const one = book().querySelector('i'); return [one.attributes.length, one.attributes[1].name, one.hasAttributes(), one.getAttributeNames().join('+')].join(); }, '2,l:href,true,id+l:href'],
        ['Element.getAttribute Element.getAttributeNS Element.getAttributeNode Element.getAttributeNodeNS Element.hasAttribute Element.hasAttributeNS', () => { const one = book().querySelector('i');
            return [one.getAttribute('l:href'), one.getAttribute('no') === null, one.getAttributeNS(LINK, 'href'), one.getAttributeNS(null, 'href') === null, one.getAttributeNode('id').value, one.getAttributeNodeNS(LINK, 'href').name,
                one.hasAttribute('href'), one.hasAttributeNS(LINK, 'href')].join(); }, 'h,true,h,true,1,l:href,false,true'],
        ['Element.setAttribute Element.setAttributeNS Element.setAttributeNode Element.setAttributeNodeNS', () => changed((root, one) => {
            root.setAttribute('a', 1);
            root.setAttribute('a', 2);
            root.setAttributeNS('u', 'p:b', 3);
            root.setAttributeNS('u', 'q:b', 4);
            const plain = one.createAttribute('c'), other = one.createAttributeNS(XML, 'xml:lang');
            plain.value = '5';
            other.value = 'en';
            root.setAttributeNode(plain);
            root.setAttributeNodeNS(other);
        }, '<r/>'), '<r xmlns:p="u" a="2" p:b="4" c="5" xml:lang="en"/>'],
        ['Element.removeAttribute Element.removeAttributeNS Element.removeAttributeNode', () => { const one = book().querySelector('i'); one.setAttribute('x', 1); one.removeAttribute('no');
            one.removeAttribute('id'); one.removeAttributeNS(LINK, 'href'); const node = one.removeAttributeNode(one.getAttributeNode('x')); return [one.attributes.length, node.value, node.ownerElement].join(); }, '0,1,'],
        ['Element.matches Element.closest', () => { const one = book().getElementById('3'); return [one.matches('b i.y'), one.matches('b > i'), one.closest('.x').id, one.closest('i').id, one.closest('q'), nameOf(() => one.matches('['))].join(); }, 'true,false,top,3,,SyntaxError'],
        ['Element.nextElementSibling Element.previousElementSibling Element.remove', () => { const one = book().getElementById('2'), before = [one.previousElementSibling.id, one.nextElementSibling.nodeName, one.nextElementSibling.nextElementSibling].join(); one.remove(); return before + one.parentNode; }, '1,u,null'],

        // ---- Attributes and texts ----
        ['Attr Attr.name Attr.value Attr.localName Attr.prefix Attr.namespaceURI Attr.specified Attr.ownerElement', () => { const one = attribute(); one.value = 'n';
            return [one.name, one.value, one.localName, one.prefix, one.namespaceURI, one.specified, one.ownerElement.getAttribute('l:href'), one instanceof Attr].join(); }, 'l:href,n,href,l,' + LINK + ',true,n,true'],
        ['CharacterData CharacterData.data CharacterData.length', () => { const node = word('abc'); node.data += 'd'; return [node.length, node.nodeValue, node.textContent, node.parentNode.textContent, node instanceof CharacterData].join(); }, '4,abcd,abcd,abcd,true'],
        ['CharacterData.substringData CharacterData.appendData CharacterData.insertData CharacterData.deleteData CharacterData.replaceData', () => [word('abcdef').substringData(1, 2), edit((node) => node.appendData('g')), edit((node) => node.insertData(1, '-')),
            edit((node) => node.deleteData(1, 3)), edit((node) => node.replaceData(4, 9, '!')), nameOf(() => edit((node) => node.insertData(9, '')))].join(), 'bc,abcdefg,a-bcdef,aef,abcd!,IndexSizeError'],
        ['CharacterData.nextElementSibling CharacterData.previousElementSibling CharacterData.remove', () => { const one = book().documentElement.childNodes[1]; const around = one.previousElementSibling.id + one.nextElementSibling.id; one.remove(); return around + one.parentNode; }, '12null'],
        ['Text Text.wholeText Text.splitText', () => { const node = word('abcd'), rest = node.splitText(1); return [node.data, rest.data, rest.wholeText, rest.parentNode.childNodes.length, new Text('x').data, node instanceof Text].join(); }, 'a,bcd,abcd,2,x,true'],
        ['CDATASection', () => { const node = book().documentElement.childNodes[3]; return [node instanceof CDATASection, node instanceof Text, node.data].join(); }, 'true,true,<3>'],
        ['Comment', () => [new Comment('x').data, book().childNodes[1] instanceof Comment].join(), 'x,true'],
        ['ProcessingInstruction ProcessingInstruction.target', () => { const node = book().documentElement.childNodes[4]; return [node instanceof ProcessingInstruction, node.target, node.data].join(); }, 'true,go,now'],

        // ---- Lists ----
        ['NodeList NodeList.length NodeList.item NodeList.forEach NodeList.keys NodeList.values NodeList.entries', () => { const list = book().querySelectorAll('i'), seen = []; list.forEach((one, i) => seen.push(i + one.id));
            return [list instanceof NodeList, list.length, list.item(1).id, list.item(3), list[3], seen.join('+'), chained(list.keys()), ids(list.values()), [...list.entries()][2][1].id].join('|'); }, 'true|3|2|||01+12+23|0,1,2|1,2,3|3'],
        ['HTMLCollection HTMLCollection.length HTMLCollection.item HTMLCollection.namedItem', () => { const one = book(), list = one.getElementsByTagName('i'), before = list.length; list[0].remove();
            return [list instanceof HTMLCollection, before, list.length, list.item(0).id, list.namedItem('3').id, list.namedItem('9'), ids([].slice.call(list))].join('|'); }, 'true|3|2|2|3||2,3'],
        ['NamedNodeMap NamedNodeMap.length NamedNodeMap.item NamedNodeMap.getNamedItem NamedNodeMap.getNamedItemNS', () => { const map = book().querySelector('i').attributes;
            return [map instanceof NamedNodeMap, map.length, map.item(0).name, map.item(2), map.getNamedItem('id').value, map.getNamedItemNS(LINK, 'href').value, map.getNamedItem('no'), Array.from(map, (one) => one.name).join('+')].join(); }, 'true,2,id,,1,h,,id+l:href'],
        ['NamedNodeMap.setNamedItem NamedNodeMap.setNamedItemNS NamedNodeMap.removeNamedItem NamedNodeMap.removeNamedItemNS', () => { const one = book(), map = one.querySelector('i').attributes;
            map.setNamedItem(one.createAttribute('a')); map.setNamedItemNS(one.createAttributeNS('u', 'p:b')); map.removeNamedItem('id'); map.removeNamedItemNS(LINK, 'href');
            return [Array.from(map, (each) => each.name).join('+'), nameOf(() => map.removeNamedItem('no'))].join(); }, 'a+p:b,NotFoundError'],

        // ---- XPath ----
        ['Document.evaluate XPathResult XPathResult.resultType XPathResult.numberValue XPathResult.stringValue XPathResult.booleanValue', () => [find('count(//i)', 0).numberValue, find('string(//i[2]/@id)', 2).stringValue, find('//i = "one"', 0).booleanValue,
            find('//i', 0).resultType, find('.', 9) instanceof XPathResult, nameOf(() => find('//i', 7).numberValue)].join(), '3,2,true,4,true,TypeError'],
        ['XPathResult.singleNodeValue Document.evaluate', () => [find('//i[@l:href]', 9).singleNodeValue.id, find('//q', 9).singleNodeValue, find('i[last()]', 9, (one) => one.querySelector('u')).singleNodeValue.id, find('id("2")', 9).singleNodeValue.id,
            nameOf(() => find('//x:i', 0)), nameOf(() => find('//[', 0))].join(), '1,,3,2,NamespaceError,SyntaxError'],
        ['XPathResult.snapshotLength XPathResult.snapshotItem', () => { const list = find('//i/@id | //u', 7); return [list.snapshotLength, list.snapshotItem(2).nodeName, list.snapshotItem(3).value, list.snapshotItem(4)].join(); }, '4,u,3,'],
        ['XPathResult.iterateNext XPathResult.invalidIteratorState', () => { const list = find('//i', 5), first = list.iterateNext(), second = list.iterateNext(), before = list.invalidIteratorState; first.remove();
            return [first.id, second.id, before, list.invalidIteratorState, nameOf(() => list.iterateNext())].join(); }, '1,2,false,true,InvalidStateError'],

        // ---- Small things ----
        ['Crypto Crypto.getRandomValues', () => { const array = new Uint32Array(8), same = crypto.getRandomValues(array); return [same === array, new Set(array).size > 4, nameOf(() => crypto.getRandomValues(new Uint8Array(65537))), crypto instanceof Crypto].join(); }, 'true,true,QuotaExceededError,true'],
        ['Crypto.randomUUID', () => /^[\da-f]{8}-[\da-f]{4}-4[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/.test(crypto.randomUUID()), true],
        ['Performance Performance.now', () => { const now = performance.now(); return now >= 0 && performance.now() >= now && performance instanceof Performance; }, true],
        ['Navigator Navigator.language Navigator.languages Navigator.userAgent', () => [typeof navigator.language, navigator.languages[0] === navigator.language, typeof navigator.userAgent, navigator instanceof Navigator].join(), 'string,true,string,true']
    ];

    // Not in every WebView either, so a script can't count on them
    const optional = 'SharedArrayBuffer Float16Array DisposableStack AsyncDisposableStack SuppressedError InternalError webkitURL'.split(' ');
    // The list has these for old versions, in which the classes were divided in another way. Today they are where it says here.
    const elsewhere = {Node: 'Element', DocumentFragment: null};

    const problems = [], names = new Set();
    for (const [entries, how, expected] of checks) {
        for (const name of entries.split(' ')) names.add(name);
        let got;
        try {
            got = how();
        } catch (error) {
            got = error + ' ' + (error.stack ?? '').split('\n')[0];
        }
        if (got !== expected) problems.push(entries.split(' ')[0] + ': ' + JSON.stringify(got) + ' and not ' + JSON.stringify(expected));
    }
    for (const name of classes) {
        if (optional.includes(name)) {
            if (typeof globalThis[name] !== 'undefined' && typeof globalThis[name] !== 'function') problems.push(name + ' is no class');
            continue;
        }
        if (typeof globalThis[name] !== 'function') problems.push(name + ' is missing');
        if (!names.has(name)) problems.push(name + ' has no check');
    }
    for (const type of Object.keys(members)) {
        if (typeof globalThis[type] !== 'function') problems.push(type + ' is missing');
        if (!names.has(type)) problems.push(type + ' has no check');
        for (const member of members[type].split(' ').filter(Boolean)) {
            const isThere = member in globalThis[type].prototype;
            const isInOldPlace = !isThere && type in elsewhere && (elsewhere[type] ? member in globalThis[elsewhere[type]].prototype :
                member.startsWith('getElementsBy'));
            if (!isThere && !isInOldPlace) problems.push(type + '.' + member + ' is missing');
            if (isThere && !names.has(type + '.' + member)) problems.push(type + '.' + member + ' has no check');
        }
    }
    return problems;
}
