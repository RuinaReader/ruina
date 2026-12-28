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
 * The selectors of querySelector() and its relatives: names, *, #id, .class, [attribute] with its comparisons, the four
 * combinations, lists with commas, :not, :empty, :first-child, :last-child and :nth-child. Anything else is a SyntaxError,
 * as an unknown selector is in a browser.
 */
'use strict';

const {following, XHTML} = require('dom');
const ELEMENT = 1;

const ESCAPE = '\\\\(?:[0-9a-fA-F]{1,6}(?:\\r\\n|[ \\t\\n\\r\\f])?|[^\\n\\r\\f0-9a-fA-F])';
const LETTER = '[_a-zA-Z\\u0080-\\u{10ffff}]|' + ESCAPE;
const IDENTIFIER = '(?:--|-?(?:' + LETTER + '))(?:[-0-9]|' + LETTER + ')*';
const patterns = {
    space: /[ \t\n\r\f]*/yu,
    combinator: /[ \t\n\r\f]*([>+~])[ \t\n\r\f]*|[ \t\n\r\f]+/yu,
    identifier: new RegExp(IDENTIFIER, 'yu'),
    string: new RegExp('"((?:[^"\\\\\\n\\r\\f]|\\\\(?:\\r\\n|[\\n\\r\\f])|' + ESCAPE + ')*)"|\'((?:[^\'\\\\\\n\\r\\f]|\\\\(?:\\r\\n|[\\n\\r\\f])|' +
        ESCAPE + ')*)\'', 'yu'),
    comparison: /[~|^$*]?=/yu,
    flag: /[isIS]/yu,
    nth: /(even|odd)|([+-]?\d*)n(?:[ \t\n\r\f]*([+-])[ \t\n\r\f]*(\d+))?|([+-]?\d+)/iyu
};

function unescape(text) {
    return text.replace(/\\(?:([0-9a-fA-F]{1,6})(?:\r\n|[ \t\n\r\f])?|\r\n|[\n\r\f]|([^]))/gu, (_, code, character) => {
        if (!code) return character ?? '';
        const number = parseInt(code, 16);
        return number === 0 || number > 0x10ffff || number >= 0xd800 && number <= 0xdfff ? '\ufffd' : String.fromCodePoint(number);
    });
}

/** A selector becomes a list of chains. A chain is [{tests, link}], where link says how a part hangs on the one before. */
function parse(selector) {
    const source = String(selector);
    let at = 0;

    function fail() {
        throw new DOMException('\'' + source.slice(0, 200) + '\' is not a valid selector.', 'SyntaxError');
    }

    function take(pattern) {
        pattern.lastIndex = at;
        const match = pattern.exec(source);
        if (match) at = pattern.lastIndex;
        return match;
    }

    function takeCharacter(character) {
        if (source[at] !== character) return false;
        at++;
        return true;
    }

    const name = () => unescape((take(patterns.identifier) ?? fail())[0]);

    function attribute() {
        take(patterns.space);
        const wanted = name();
        take(patterns.space);
        if (takeCharacter(']')) return attributeTest(wanted, () => true);
        const comparison = (take(patterns.comparison) ?? fail())[0];
        take(patterns.space);
        const text = take(patterns.string);
        const value = text ? unescape(text[1] ?? text[2]) : name();
        take(patterns.space);
        const ignoresCase = (take(patterns.flag)?.[0] ?? '').toLowerCase() === 'i';
        take(patterns.space);
        if (!takeCharacter(']')) fail();
        return attributeTest(wanted, compare(comparison, value, ignoresCase));
    }

    function pseudoClass() {
        const kind = name().toLowerCase();
        switch (kind) {
            case 'empty': return isEmpty;
            case 'first-child': return (element, state) => placeOf(element, state).index === 1;
            case 'last-child': return (element, state) => placeOf(element, state).isLast;
            case 'not':
            case 'nth-child': break;
            default: fail();
        }
        if (!takeCharacter('(')) fail();
        let test;
        if (kind === 'not') {
            const chains = list(true);
            test = (element, state) => !chains.some((chain) => fits(element, chain, state));
        } else {
            take(patterns.space);
            const [, word, step, sign, more, single] = take(patterns.nth) ?? fail();
            const every = word ? 2 : step === undefined ? 0 : step === '' || step === '+' ? 1 : step === '-' ? -1 : Number(step);
            const first = word ? (word.toLowerCase() === 'odd' ? 1 : 0) : single ? Number(single) : Number((sign ?? '') + (more ?? 0));
            test = (element, state) => {
                const distance = placeOf(element, state).index - first;
                return every === 0 ? distance === 0 : distance % every === 0 && distance / every >= 0;
            };
            take(patterns.space);
        }
        if (!takeCharacter(')')) fail();
        return test;
    }

    function compound() {
        const tests = [];
        if (!takeCharacter('*')) {
            patterns.identifier.lastIndex = at;
            if (patterns.identifier.test(source)) tests.push(nameTest(name()));
        } else {
            tests.push(() => true);
        }
        for (;;) {
            if (takeCharacter('#')) {
                const id = name();
                tests.push(attributeTest('id', (value) => value === id));
            } else if (takeCharacter('.')) {
                tests.push(attributeTest('class', compare('~=', name(), false)));
            } else if (takeCharacter('[')) {
                tests.push(attribute());
            } else if (takeCharacter(':')) {
                tests.push(pseudoClass());
            } else {
                return tests.length ? tests : fail();
            }
        }
    }

    function list(isInner) {
        const chains = [];
        const isAtEnd = () => at === source.length || isInner && source[at] === ')';
        do {
            take(patterns.space);
            const chain = [{tests: compound(), link: null}];
            for (;;) {
                const match = take(patterns.combinator);
                if (isAtEnd() || source[at] === ',') {
                    if (match?.[1]) fail();
                    break;
                }
                if (!match) fail();
                chain.push({link: match[1] ?? ' ', tests: compound()});
            }
            chains.push(chain);
        } while (takeCharacter(','));
        if (!isAtEnd()) fail();
        return chains;
    }

    return list(false);
}

function nameTest(name) {
    const lower = name.toLowerCase();
    return (element) => element._local === (element._document._isHtml && element._namespace === XHTML ? lower : name);
}

function attributeTest(name, test) {
    const lower = name.toLowerCase();
    return (element) => {
        const wanted = element._document._isHtml && element._namespace === XHTML ? lower : name;
        return element._attributes?.some((one) => one._namespace === null && one._local === wanted && test(one._value)) ?? false;
    };
}

function compare(comparison, wanted, ignoresCase) {
    // Only the letters of ASCII are the same in both cases
    const plain = (text) => ignoresCase ? text.replace(/[A-Z]+/g, (letters) => letters.toLowerCase()) : text;
    wanted = plain(wanted);
    switch (comparison) {
        case '=': return (value) => plain(value) === wanted;
        case '~=': return (value) => wanted !== '' && plain(value).split(/[\t\n\f\r ]+/).includes(wanted);
        case '|=': return (value) => plain(value) === wanted || plain(value).startsWith(wanted + '-');
        case '^=': return (value) => wanted !== '' && plain(value).startsWith(wanted);
        case '$=': return (value) => wanted !== '' && plain(value).endsWith(wanted);
        default: return (value) => wanted !== '' && plain(value).includes(wanted);
    }
}

function isEmpty(element) {
    for (let node = element._first; node; node = node._next) {
        if (node._type === ELEMENT || (node._type === 3 || node._type === 4) && node._data) return false;
    }
    return true;
}

/** Which of the elements next to it this one is. Counted once for all of them, as a list can have thousands. */
function placeOf(element, state) {
    if (!element._parent) return {index: 1, isLast: true};
    let places = state.get(element._parent);
    if (!places) {
        places = new Map();
        let index = 0, last = null;
        for (let node = element._parent._first; node; node = node._next) {
            if (node._type !== ELEMENT) continue;
            last = {index: ++index, isLast: false};
            places.set(node, last);
        }
        if (last) last.isLast = true;
        state.set(element._parent, places);
    }
    return places.get(element);
}

const parentElement = (element) => element._parent?._type === ELEMENT ? element._parent : null;

function previousElement(element) {
    let node = element._previous;
    while (node && node._type !== ELEMENT) node = node._previous;
    return node;
}

function fits(element, chain, state, index = chain.length - 1) {
    const {tests, link} = chain[index];
    if (!tests.every((test) => test(element, state))) return false;
    switch (link) {
        case null: return true;
        case '>': {
            const parent = parentElement(element);
            return parent !== null && fits(parent, chain, state, index - 1);
        }
        case '+': {
            const previous = previousElement(element);
            return previous !== null && fits(previous, chain, state, index - 1);
        }
        default: {
            const next = link === '~' ? previousElement : parentElement;
            for (let one = next(element); one; one = next(one)) {
                if (fits(one, chain, state, index - 1)) return true;
            }
            return false;
        }
    }
}

exports.find = function (root, selector, isFirstEnough) {
    const chains = parse(selector), state = new Map(), found = [];
    for (let node = following(root, root); node; node = following(node, root)) {
        if (node._type !== ELEMENT || !chains.some((chain) => fits(node, chain, state))) continue;
        found.push(node);
        if (isFirstEnough) break;
    }
    return found;
};

exports.matches = function (element, selector) {
    const state = new Map();
    return parse(selector).some((chain) => fits(element, chain, state));
};

exports.closest = function (element, selector) {
    const chains = parse(selector), state = new Map();
    for (let one = element; one; one = parentElement(one)) {
        if (chains.some((chain) => fits(one, chain, state))) return one;
    }
    return null;
};
