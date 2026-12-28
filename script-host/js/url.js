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
 * URL and URLSearchParams, after the URL Standard, https://url.spec.whatwg.org. What an extension may reach is decided by
 * the app with its own reading of an address, never with this one.
 */
'use strict';

const PORTS = {'ftp': 21, 'file': null, 'http': 80, 'https': 443, 'ws': 80, 'wss': 443};
const isSpecialScheme = (scheme) => Object.hasOwn(PORTS, scheme);

// ---- Percent signs ----

const encoder = new TextEncoder(), decoder = new TextDecoder('utf-8', {ignoreBOM: true});
const isControl = (code) => code < 0x20 || code > 0x7e;
const setOf = (characters, base = isControl) => (code) => base(code) || characters.includes(String.fromCharCode(code));
const FRAGMENT = setOf(' "<>`');
const QUERY = setOf(' "#<>');
const SPECIAL_QUERY = setOf('\'', QUERY);
const PATH = setOf('?^`{}', QUERY);
const USER = setOf('/:;=@[\\]|', PATH);
const FORM = (code) => !(code >= 0x30 && code <= 0x39 || code >= 0x41 && code <= 0x5a || code >= 0x61 && code <= 0x7a ||
    '*-._ '.includes(String.fromCharCode(code)));

function encode(text, mustEncode) {
    let result = '';
    for (const byte of encoder.encode(text)) {
        result += mustEncode(byte) ? '%' + byte.toString(16).toUpperCase().padStart(2, '0') : String.fromCharCode(byte);
    }
    return result;
}

function decodeBytes(text) {
    const bytes = encoder.encode(text);
    let length = 0;
    for (let i = 0; i < bytes.length; i++) {
        const digits = bytes[i] === 0x25 ? String.fromCharCode(bytes[i + 1], bytes[i + 2]) : '';
        if (/^[\da-fA-F]{2}$/.test(digits)) {
            bytes[length++] = parseInt(digits, 16);
            i += 2;
        } else {
            bytes[length++] = bytes[i];
        }
    }
    return decoder.decode(bytes.subarray(0, length));
}

// ---- Hosts ----

/** The numbers of Punycode, RFC 3492. */
const BASE = 36, FIRST = 1, LAST = 26, SKEW = 38, DAMP = 700;

function adapt(delta, count, isFirst) {
    delta = Math.floor(delta / (isFirst ? DAMP : 2));
    delta += Math.floor(delta / count);
    let k = 0;
    for (; delta > (BASE - FIRST) * LAST / 2; k += BASE) delta = Math.floor(delta / (BASE - FIRST));
    return k + Math.floor((BASE - FIRST + 1) * delta / (delta + SKEW));
}

function toPunycode(label) {
    const codes = Array.from(label, (character) => character.codePointAt(0));
    let result = codes.filter((code) => code < 0x80).map((code) => String.fromCharCode(code)).join('');
    const basic = result.length;
    if (basic) result += '-';
    let next = 0x80, delta = 0, bias = 72;
    for (let done = basic; done < codes.length;) {
        const smallest = Math.min(...codes.filter((code) => code >= next));
        delta += (smallest - next) * (done + 1);
        next = smallest;
        for (const code of codes) {
            if (code < next) delta++;
            if (code !== next) continue;
            let rest = delta;
            for (let k = BASE; ; k += BASE) {
                const limit = Math.min(Math.max(k - bias, FIRST), LAST);
                if (rest < limit) break;
                result += (limit + (rest - limit) % (BASE - limit)).toString(36);
                rest = Math.floor((rest - limit) / (BASE - limit));
            }
            result += rest.toString(36);
            bias = adapt(delta, done + 1, done === basic);
            delta = 0;
            done++;
        }
        delta++;
        next++;
    }
    return 'xn--' + digitsToLetters(result, basic ? basic + 1 : 0);
}

/** toString(36) counts from 0 to z, Punycode from a to 9. */
function digitsToLetters(text, from) {
    return text.slice(0, from) + text.slice(from).replace(/[\da-z]/g, (digit) => {
        const value = parseInt(digit, 36);
        return value < 26 ? String.fromCharCode(97 + value) : String(value - 26);
    });
}

/** @return null if it is none. */
function fromPunycode(text) {
    const end = text.lastIndexOf('-');
    const codes = Array.from(text.slice(0, Math.max(end, 0)), (character) => character.charCodeAt(0));
    let next = 0x80, place = 0, bias = 72;
    for (let i = end + 1; i < text.length;) {
        const before = place;
        for (let weight = 1, k = BASE; ; k += BASE) {
            const c = text.charCodeAt(i++);
            const digit = c >= 97 && c <= 122 ? c - 97 : c >= 48 && c <= 57 ? c - 22 : -1;
            if (digit < 0) return null;
            place += digit * weight;
            const limit = Math.min(Math.max(k - bias, FIRST), LAST);
            if (digit < limit) break;
            weight *= BASE - limit;
            if (weight > 0x7fffffff) return null;
        }
        bias = adapt(place - before, codes.length + 1, before === 0);
        next += Math.floor(place / (codes.length + 1));
        place %= codes.length + 1;
        if (next > 0x10ffff || next >= 0xd800 && next <= 0xdfff) return null;
        codes.splice(place++, 0, next);
    }
    return String.fromCodePoint(...codes);
}

/**
 * Close to UTS #46, but without its large table: capital letters, wide forms and what nobody sees are changed as there, and
 * a few characters that it forbids get through.
 */
function domainToAscii(domain) {
    if (!/[^\0-\x7f]/.test(domain)) return domain.toLowerCase();
    const map = (text) => text.replace(/[\u00ad\u034f\u200b\u2060\u2064\ufeff\ufe00-\ufe0f\u180b-\u180d\u180f]/g, '')
        .toLowerCase().normalize('NFKC').toLowerCase().normalize('NFC').replace(/[\u3002\uff0e\uff61]/g, '.');
    const labels = map(domain).split('.').map((label) => {
        if (label.startsWith('xn--')) {
            const plain = fromPunycode(label.slice(4));
            // One with nothing to encode, or one that nobody would have made so, could stand for another
            if (!plain || !/[^\0-\x7f]/.test(plain) || map(plain) !== plain || toPunycode(plain) !== label || !isLabel(plain)) return null;
            return label;
        }
        if (!/[^\0-\x7f]/.test(label)) return label;
        return isLabel(label) ? toPunycode(label) : null;
    });
    return labels.includes(null) ? null : labels.join('.');
}

const isLabel = (label) => !/^\p{M}/u.test(label) && !/[\ufffd\u2028\u2029\u200e\u200f\u202a-\u202e\u2066-\u2069]|[\p{Co}\p{Cn}\p{Zs}]/u.test(label);

function parseNumber(text) {
    if (!text) return NaN;
    if (/^0x/i.test(text)) return text.length === 2 ? 0 : /^0x[\da-f]+$/i.test(text) ? parseInt(text, 16) : NaN;
    if (/^0[0-7]*$/.test(text)) return parseInt(text, 8);
    return /^[1-9]\d*$/.test(text) ? parseInt(text, 10) : NaN;
}

/** @return the number of the address, null if it is a wrong one, or undefined if it is a name. */
function parseIpv4(host) {
    const parts = host.split('.');
    if (parts[parts.length - 1] === '' && parts.length > 1) parts.pop();
    const last = parts[parts.length - 1];
    if (!/^\d+$/.test(last) && Number.isNaN(parseNumber(last))) return undefined;
    if (parts.length > 4) return null;
    const numbers = parts.map(parseNumber);
    if (numbers.some(Number.isNaN) || numbers.slice(0, -1).some((number) => number > 255)) return null;
    const end = numbers.pop();
    if (end >= 256 ** (4 - numbers.length)) return null;
    return numbers.reduce((sum, number, i) => sum + number * 256 ** (3 - i), end);
}

function parseIpv6(text) {
    let tail = null;
    const v4 = /^(.*:)(\d+)\.(\d+)\.(\d+)\.(\d+)$/.exec(text);
    if (v4) {
        const bytes = v4.slice(2);
        if (bytes.some((byte) => byte.length > 1 && byte[0] === '0' || Number(byte) > 255)) return null;
        tail = [bytes[0] * 256 + Number(bytes[1]), bytes[2] * 256 + Number(bytes[3])];
        // The colon before it belongs to it, unless it is one of two
        text = v4[1].endsWith('::') ? v4[1] : v4[1].slice(0, -1);
    }
    const halves = text.split('::');
    if (halves.length > 2) return null;
    const groups = halves.map((half) => half === '' ? [] : half.split(':'));
    if (groups.flat().some((group) => !/^[\da-fA-F]{1,4}$/.test(group))) return null;
    const [start, end = []] = groups.map((half) => half.map((group) => parseInt(group, 16)));
    if (tail) (halves.length === 2 ? end : start).push(...tail);
    const missing = 8 - start.length - end.length;
    if (halves.length === 2 ? missing < 1 : missing !== 0) return null;
    return [...start, ...new Array(missing).fill(0), ...end];
}

function writeIpv6(groups) {
    let best = -1, length = 1;
    for (let i = 0; i < 8; i++) {
        let end = i;
        while (end < 8 && groups[end] === 0) end++;
        if (end - i > length) [best, length] = [i, end - i];
        if (end > i) i = end;
    }
    const texts = groups.map((group) => group.toString(16));
    return best < 0 ? texts.join(':') : texts.slice(0, best).join(':') + '::' + texts.slice(best + length).join(':');
}

/** @return null if it is wrong. */
function parseHost(text, isSpecial) {
    if (text[0] === '[') {
        const groups = text.endsWith(']') ? parseIpv6(text.slice(1, -1)) : null;
        return groups && '[' + writeIpv6(groups) + ']';
    }
    if (!isSpecial) return /[\0\t\n\r #\/:<>?@[\\\]^|]/.test(text) ? null : encode(text, isControl);
    const ascii = domainToAscii(decodeBytes(text));
    if (!ascii || /[\0-\x20#%\/:<>?@[\\\]^|\x7f]/.test(ascii)) return null;
    const number = parseIpv4(ascii);
    if (number === undefined) return ascii;
    return number === null ? null : [24, 16, 8, 0].map((shift) => Math.floor(number / 2 ** shift) % 256).join('.');
}

// ---- The parser ----

const isLetter = (character) => /^[a-zA-Z]$/.test(character);
const isDriveLetter = (text) => /^[a-zA-Z][:|]$/.test(text);
const startsWithDriveLetter = (text) => /^[a-zA-Z][:|](?:$|[\/\\?#])/.test(text);
const isDot = (text) => /^(?:\.|%2e)$/i.test(text);
const isDoubleDot = (text) => /^(?:\.|%2e){2}$/i.test(text);

function shortenPath(url) {
    if (url.scheme === 'file' && url.path.length === 1 && /^[a-zA-Z]:$/.test(url.path[0])) return;
    url.path.pop();
}

/**
 * The state machine of the standard. A path is a list of parts, or a text for addresses such as data:.
 *
 * @param given the address that a setter changes, with the state to begin in. Then it is changed in place.
 * @return the address, or null if it is none.
 */
function parse(input, base, given, override) {
    let url = given ?? {scheme: '', user: '', password: '', host: null, port: null, path: [], query: null, fragment: null};
    if (!given) input = input.replace(/^[\0-\x20]+|[\0-\x20]+$/g, '');
    input = Array.from(input.replace(/[\t\n\r]/g, ''));
    let state = override ?? 'scheme start', buffer = '', isAtSeen = false, isInBrackets = false, isPasswordSeen = false;
    const isSpecial = () => isSpecialScheme(url.scheme);
    const rest = (from) => input.slice(from).join('');

    for (let i = 0; ; i++) {
        const c = i < input.length ? input[i] : '';
        switch (state) {
            case 'scheme start':
                if (isLetter(c)) {
                    buffer += c.toLowerCase();
                    state = 'scheme';
                } else if (!override) {
                    state = 'no scheme';
                    i--;
                } else {
                    return null;
                }
                break;
            case 'scheme':
                if (/^[a-zA-Z\d+\-.]$/.test(c)) {
                    buffer += c.toLowerCase();
                } else if (c === ':') {
                    if (override) {
                        if (isSpecial() !== isSpecialScheme(buffer) || (url.user || url.password || url.port !== null) && buffer === 'file' ||
                            url.scheme === 'file' && !url.host) return url;
                        url.scheme = buffer;
                        if (url.port === PORTS[buffer]) url.port = null;
                        return url;
                    }
                    url.scheme = buffer;
                    buffer = '';
                    if (url.scheme === 'file') {
                        state = 'file';
                    } else if (isSpecial()) {
                        state = base?.scheme === url.scheme ? 'special relative or authority' : 'special authority slashes';
                    } else if (input[i + 1] === '/') {
                        state = 'path or authority';
                        i++;
                    } else {
                        url.path = '';
                        state = 'opaque path';
                    }
                } else if (!override) {
                    buffer = '';
                    state = 'no scheme';
                    i = -1;
                } else {
                    return null;
                }
                break;
            case 'no scheme':
                if (!base || typeof base.path === 'string' && c !== '#') return null;
                if (typeof base.path === 'string') {
                    url = {...base, fragment: ''};
                    state = 'fragment';
                } else {
                    state = base.scheme === 'file' ? 'file' : 'relative';
                    i--;
                }
                break;
            case 'special relative or authority':
                if (c === '/' && input[i + 1] === '/') {
                    state = 'special authority ignore slashes';
                    i++;
                } else {
                    state = 'relative';
                    i--;
                }
                break;
            case 'path or authority':
                if (c === '/') {
                    state = 'authority';
                } else {
                    state = 'path';
                    i--;
                }
                break;
            case 'relative':
                url.scheme = base.scheme;
                if (c === '/' || isSpecial() && c === '\\') {
                    state = 'relative slash';
                    break;
                }
                url = {...base, path: base.path.slice(), fragment: null};
                if (c === '?') {
                    url.query = '';
                    state = 'query';
                } else if (c === '#') {
                    url.fragment = '';
                    state = 'fragment';
                } else if (c !== '') {
                    url.query = null;
                    shortenPath(url);
                    state = 'path';
                    i--;
                }
                break;
            case 'relative slash':
                if (isSpecial() && (c === '/' || c === '\\')) {
                    state = 'special authority ignore slashes';
                } else if (c === '/') {
                    state = 'authority';
                } else {
                    Object.assign(url, {user: base.user, password: base.password, host: base.host, port: base.port});
                    state = 'path';
                    i--;
                }
                break;
            case 'special authority slashes':
                if (c === '/' && input[i + 1] === '/') i++;
                else i--;
                state = 'special authority ignore slashes';
                break;
            case 'special authority ignore slashes':
                if (c !== '/' && c !== '\\') {
                    state = 'authority';
                    i--;
                }
                break;
            case 'authority':
                if (c === '@') {
                    if (isAtSeen) buffer = '%40' + buffer;
                    isAtSeen = true;
                    for (const one of buffer) {
                        if (one === ':' && !isPasswordSeen) isPasswordSeen = true;
                        else if (isPasswordSeen) url.password += encode(one, USER);
                        else url.user += encode(one, USER);
                    }
                    buffer = '';
                } else if (c === '' || c === '/' || c === '?' || c === '#' || isSpecial() && c === '\\') {
                    if (isAtSeen && buffer === '') return null;
                    i -= Array.from(buffer).length + 1;
                    buffer = '';
                    state = 'host';
                } else {
                    buffer += c;
                }
                break;
            case 'host':
            case 'hostname':
                if (override && url.scheme === 'file') {
                    i--;
                    state = 'file host';
                } else if (c === ':' && !isInBrackets) {
                    if (buffer === '' || override === 'hostname') return null;
                    const host = parseHost(buffer, isSpecial());
                    if (host === null) return null;
                    url.host = host;
                    buffer = '';
                    state = 'port';
                } else if (c === '' || c === '/' || c === '?' || c === '#' || isSpecial() && c === '\\') {
                    i--;
                    if (isSpecial() && buffer === '') return null;
                    if (override && buffer === '' && (url.user || url.password || url.port !== null)) return null;
                    const host = buffer === '' ? '' : parseHost(buffer, isSpecial());
                    if (host === null) return null;
                    url.host = host;
                    buffer = '';
                    state = 'path start';
                    if (override) return url;
                } else {
                    if (c === '[') isInBrackets = true;
                    if (c === ']') isInBrackets = false;
                    buffer += c;
                }
                break;
            case 'port':
                if (/^\d$/.test(c)) {
                    buffer += c;
                } else if (c === '' || c === '/' || c === '?' || c === '#' || isSpecial() && c === '\\' || override) {
                    if (buffer !== '') {
                        const port = parseInt(buffer, 10);
                        if (port > 65535) return null;
                        url.port = port === PORTS[url.scheme] ? null : port;
                        buffer = '';
                        if (override) return url;
                    }
                    if (override) return null;
                    state = 'path start';
                    i--;
                } else {
                    return null;
                }
                break;
            case 'file':
                url.scheme = 'file';
                url.host = '';
                if (c === '/' || c === '\\') {
                    state = 'file slash';
                } else if (base?.scheme === 'file') {
                    url = {...base, path: base.path.slice(), fragment: null};
                    if (c === '?') {
                        url.query = '';
                        state = 'query';
                    } else if (c === '#') {
                        url.fragment = '';
                        state = 'fragment';
                    } else if (c !== '') {
                        url.query = null;
                        if (startsWithDriveLetter(rest(i))) url.path = [];
                        else shortenPath(url);
                        state = 'path';
                        i--;
                    }
                } else {
                    state = 'path';
                    i--;
                }
                break;
            case 'file slash':
                if (c === '/' || c === '\\') {
                    state = 'file host';
                } else {
                    if (base?.scheme === 'file') {
                        url.host = base.host;
                        if (!startsWithDriveLetter(rest(i)) && /^[a-zA-Z]:$/.test(base.path[0] ?? '')) url.path.push(base.path[0]);
                    }
                    state = 'path';
                    i--;
                }
                break;
            case 'file host':
                if (c === '' || c === '/' || c === '\\' || c === '?' || c === '#') {
                    i--;
                    if (!override && isDriveLetter(buffer)) {
                        state = 'path';
                    } else {
                        const host = buffer === '' ? '' : parseHost(buffer, isSpecial());
                        if (host === null) return null;
                        url.host = host === 'localhost' ? '' : host;
                        if (override) return url;
                        buffer = '';
                        state = 'path start';
                    }
                } else {
                    buffer += c;
                }
                break;
            case 'path start':
                if (isSpecial()) {
                    state = 'path';
                    if (c !== '/' && c !== '\\') i--;
                } else if (!override && c === '?') {
                    url.query = '';
                    state = 'query';
                } else if (!override && c === '#') {
                    url.fragment = '';
                    state = 'fragment';
                } else if (c !== '') {
                    state = 'path';
                    if (c !== '/') i--;
                } else if (override && url.host === null) {
                    url.path.push('');
                }
                break;
            case 'path': {
                const isSlash = c === '/' || isSpecial() && c === '\\';
                if (c !== '' && !isSlash && (override || c !== '?' && c !== '#')) {
                    buffer += encode(c, PATH);
                    break;
                }
                if (isDoubleDot(buffer)) {
                    shortenPath(url);
                    if (!isSlash) url.path.push('');
                } else if (isDot(buffer)) {
                    if (!isSlash) url.path.push('');
                } else {
                    if (url.scheme === 'file' && !url.path.length && isDriveLetter(buffer)) buffer = buffer[0] + ':';
                    url.path.push(buffer);
                }
                buffer = '';
                if (c === '?') {
                    url.query = '';
                    state = 'query';
                } else if (c === '#') {
                    url.fragment = '';
                    state = 'fragment';
                }
                break;
            }
            case 'opaque path':
                if (c === '?') {
                    url.query = '';
                    state = 'query';
                } else if (c === '#') {
                    url.fragment = '';
                    state = 'fragment';
                } else if (c === ' ') {
                    // A space at the end would be lost when the address is read again
                    url.path += input[i + 1] === '?' || input[i + 1] === '#' ? '%20' : ' ';
                } else if (c !== '') {
                    url.path += encode(c, isControl);
                }
                break;
            case 'query': {
                const end = override ? -1 : input.indexOf('#', i);
                const text = input.slice(i, end < 0 ? input.length : end).join('');
                url.query += encode(text, isSpecial() ? SPECIAL_QUERY : QUERY);
                if (end < 0) return url;
                url.fragment = '';
                state = 'fragment';
                i = end;
                break;
            }
            case 'fragment':
                url.fragment += encode(rest(i), FRAGMENT);
                return url;
        }
        if (i >= input.length) return url;
    }
}

function writePath(url) {
    return typeof url.path === 'string' ? url.path : url.path.map((part) => '/' + part).join('');
}

function write(url) {
    let text = url.scheme + ':';
    if (url.host !== null) {
        text += '//';
        if (url.user || url.password) text += url.user + (url.password ? ':' + url.password : '') + '@';
        text += url.host + (url.port === null ? '' : ':' + url.port);
    } else if (typeof url.path !== 'string' && url.path.length > 1 && url.path[0] === '') {
        // Without it, the path would look like a host
        text += '/.';
    }
    return text + writePath(url) + (url.query === null ? '' : '?' + url.query) + (url.fragment === null ? '' : '#' + url.fragment);
}

// ---- URLSearchParams ----

function parseForm(text) {
    return text.split('&').filter(Boolean).map((part) => {
        const at = part.indexOf('=');
        return (at < 0 ? [part, ''] : [part.slice(0, at), part.slice(at + 1)]).map((one) => decodeBytes(one.replaceAll('+', ' ')));
    });
}

const writeForm = (list) => list.map((pair) => pair.map((text) => encode(text, FORM).replaceAll(' ', '+')).join('=')).join('&');

const textOf = (value) => String(value).toWellFormed();

/** The lists of URLSearchParams and what they belong to, out of reach of the script. */
const lists = new WeakMap();

class URLSearchParams {
    constructor(init = '') {
        const state = {list: [], changed: null};
        lists.set(this, state);
        if (init !== null && (typeof init === 'object' || typeof init === 'function')) {
            if (init[Symbol.iterator]) {
                for (const pair of init) {
                    const values = [...pair];
                    if (values.length !== 2) throw new TypeError('each entry needs a name and a value');
                    state.list.push(values.map(textOf));
                }
            } else {
                for (const name of Object.keys(init)) state.list.push([textOf(name), textOf(init[name])]);
            }
        } else {
            state.list = parseForm(textOf(init).replace(/^\?/, ''));
        }
    }

    get size() {
        return lists.get(this).list.length;
    }

    append(name, value) {
        const state = lists.get(this);
        state.list.push([textOf(name), textOf(value)]);
        state.changed?.();
    }

    delete(name, value) {
        const state = lists.get(this);
        name = textOf(name);
        state.list = state.list.filter((pair) => pair[0] !== name || value !== undefined && pair[1] !== textOf(value));
        state.changed?.();
    }

    get(name) {
        name = textOf(name);
        return lists.get(this).list.find((pair) => pair[0] === name)?.[1] ?? null;
    }

    getAll(name) {
        name = textOf(name);
        return lists.get(this).list.filter((pair) => pair[0] === name).map((pair) => pair[1]);
    }

    has(name, value) {
        name = textOf(name);
        return lists.get(this).list.some((pair) => pair[0] === name && (value === undefined || pair[1] === textOf(value)));
    }

    set(name, value) {
        const state = lists.get(this);
        name = textOf(name);
        value = textOf(value);
        const first = state.list.find((pair) => pair[0] === name);
        if (first) {
            first[1] = value;
            state.list = state.list.filter((pair) => pair === first || pair[0] !== name);
        } else {
            state.list.push([name, value]);
        }
        state.changed?.();
    }

    sort() {
        const state = lists.get(this);
        state.list.sort(([a], [b]) => a < b ? -1 : a > b ? 1 : 0);
        state.changed?.();
    }

    forEach(run, that) {
        for (const [name, value] of this) run.call(that, value, name, this);
    }

    * keys() {
        for (const [name] of this) yield name;
    }

    * values() {
        for (const [, value] of this) yield value;
    }

    * entries() {
        for (let i = 0; i < lists.get(this).list.length; i++) yield lists.get(this).list[i].slice();
    }

    toString() {
        return writeForm(lists.get(this).list);
    }
}

Object.defineProperty(URLSearchParams.prototype, Symbol.iterator, {
    value: URLSearchParams.prototype.entries, writable: true, enumerable: false, configurable: true
});

// ---- URL ----

function parseWithBase(address, base) {
    let parsedBase = null;
    if (base !== undefined) {
        parsedBase = parse(textOf(base), null);
        if (!parsedBase) return null;
    }
    return parse(textOf(address), parsedBase);
}

class URL {
    #url;
    #parameters;

    constructor(address, base) {
        const url = parseWithBase(address, base);
        if (!url) throw new TypeError('Invalid URL');
        this.#set(url);
    }

    static canParse(address, base) {
        return parseWithBase(address, base) !== null;
    }

    static parse(address, base) {
        try {
            return new URL(address, base);
        } catch {
            return null;
        }
    }

    #set(url) {
        this.#url = url;
        if (!this.#parameters) {
            this.#parameters = new URLSearchParams();
            const state = lists.get(this.#parameters);
            state.changed = () => {
                this.#url.query = writeForm(state.list) || null;
            };
        }
        this.#readQuery();
    }

    #readQuery() {
        lists.get(this.#parameters).list = parseForm(this.#url.query ?? '');
    }

    /** Leaves everything as it is if the new part is wrong. */
    #change(text, state, prepare) {
        const copy = {...this.#url, path: typeof this.#url.path === 'string' ? this.#url.path : this.#url.path.slice()};
        prepare?.(copy);
        const changed = parse(textOf(text), null, copy, state);
        if (changed) this.#url = changed;
    }

    #canHaveUser() {
        return Boolean(this.#url.host) && this.#url.scheme !== 'file';
    }

    get href() {
        return write(this.#url);
    }

    set href(value) {
        const url = parse(textOf(value), null);
        if (!url) throw new TypeError('Invalid URL');
        this.#set(url);
    }

    get origin() {
        const url = this.#url;
        if (url.scheme === 'blob') {
            const inner = parse(writePath(url), null);
            return inner && /^https?$/.test(inner.scheme) ? inner.scheme + '://' + inner.host + (inner.port === null ? '' : ':' + inner.port) : 'null';
        }
        return isSpecialScheme(url.scheme) && url.scheme !== 'file' ? url.scheme + '://' + this.host : 'null';
    }

    get protocol() {
        return this.#url.scheme + ':';
    }

    set protocol(value) {
        this.#change(textOf(value) + ':', 'scheme start');
    }

    get username() {
        return this.#url.user;
    }

    set username(value) {
        if (this.#canHaveUser()) this.#url.user = encode(textOf(value), USER);
    }

    get password() {
        return this.#url.password;
    }

    set password(value) {
        if (this.#canHaveUser()) this.#url.password = encode(textOf(value), USER);
    }

    get host() {
        return (this.#url.host ?? '') + (this.#url.port === null ? '' : ':' + this.#url.port);
    }

    set host(value) {
        if (typeof this.#url.path !== 'string') this.#changeHost(value, 'host');
    }

    get hostname() {
        return this.#url.host ?? '';
    }

    set hostname(value) {
        if (typeof this.#url.path !== 'string') this.#changeHost(value, 'hostname');
    }

    /** A wrong port behind the host doesn't undo the host. */
    #changeHost(value, state) {
        const copy = {...this.#url};
        const before = copy.host;
        const changed = parse(textOf(value), null, copy, state);
        if (changed || copy.host !== before) this.#url = copy;
    }

    get port() {
        return this.#url.port === null ? '' : String(this.#url.port);
    }

    set port(value) {
        if (!this.#canHaveUser()) return;
        if (textOf(value) === '') this.#url.port = null;
        else this.#change(value, 'port');
    }

    get pathname() {
        return writePath(this.#url);
    }

    set pathname(value) {
        if (typeof this.#url.path === 'string') return;
        this.#change(value, 'path start', (url) => {
            url.path = [];
        });
    }

    get search() {
        return this.#url.query ? '?' + this.#url.query : '';
    }

    set search(value) {
        value = textOf(value);
        if (value === '') {
            this.#url.query = null;
        } else {
            this.#change(value.replace(/^\?/, ''), 'query', (url) => {
                url.query = '';
            });
        }
        this.#readQuery();
    }

    get searchParams() {
        return this.#parameters;
    }

    get hash() {
        return this.#url.fragment ? '#' + this.#url.fragment : '';
    }

    set hash(value) {
        value = textOf(value);
        if (value === '') {
            this.#url.fragment = null;
        } else {
            this.#change(value.replace(/^#/, ''), 'fragment', (url) => {
                url.fragment = '';
            });
        }
    }

    toString() {
        return this.href;
    }

    toJSON() {
        return this.href;
    }
}

for (const type of [URL, URLSearchParams]) {
    Object.defineProperty(type.prototype, Symbol.toStringTag, {value: type.name, configurable: true});
}
exports.URL = exports.webkitURL = URL;
exports.URLSearchParams = URLSearchParams;
