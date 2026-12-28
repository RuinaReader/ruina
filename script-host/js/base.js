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
 * What a script finds in a browser and the engine doesn't have. runtime.js expects a WebView and takes away what isn't in
 * its KEPT_CLASSES and KEPT_MEMBERS; the names here are these. The program calls this function once with its own functions.
 *
 * Nothing here protects the app: the sandbox does, and the app checks all that it is asked for.
 */
(function (host) {
    'use strict';

    const global = globalThis;
    const modules = new Map();
    let language = 'en-US';

    /** The other files are only read when a script needs them. Those of the libraries expect this too. */
    function require(name) {
        let module = modules.get(name);
        if (!module) {
            module = {exports: {}};
            modules.set(name, module);
            try {
                host.openModule(name)(require, module.exports, module, host);
            } catch (error) {
                modules.delete(name);
                throw error;
            }
        }
        return module.exports;
    }

    function define(name, value) {
        Object.defineProperty(global, name, {value, writable: true, enumerable: false, configurable: true});
    }

    /** Classes from a file that is read when one of them is used. */
    function defineLater(module, names) {
        for (const name of names) {
            Object.defineProperty(global, name, {
                enumerable: false,
                configurable: true,
                get() {
                    const value = require(module)[name];
                    define(name, value);
                    return value;
                },
                set(value) {
                    define(name, value);
                }
            });
        }
    }

    // ---- Texts and bytes ----

    function bytesOf(data) {
        if (data === undefined) return new Uint8Array(0);
        if (ArrayBuffer.isView(data)) return new Uint8Array(data.buffer, data.byteOffset, data.byteLength);
        if (data instanceof ArrayBuffer || data instanceof SharedArrayBuffer) return new Uint8Array(data);
        throw new TypeError('the data has to be an ArrayBuffer or a view of one');
    }

    class TextEncoder {
        get encoding() {
            return 'utf-8';
        }

        encode(text = '') {
            return new Uint8Array(host.toUtf8(String(text).toWellFormed()));
        }

        encodeInto(text, target) {
            if (!(target instanceof Uint8Array)) throw new TypeError('the target has to be a Uint8Array');
            const bytes = this.encode(text);
            let written = Math.min(bytes.length, target.length);
            // Only whole characters
            while (written < bytes.length && (bytes[written] & 0xc0) === 0x80) written--;
            target.set(bytes.subarray(0, written));
            return {read: host.fromUtf8(bytes.subarray(0, written), false).length, written};
        }
    }

    /** How many bytes at the end are the beginning of a character that may go on in the next part. */
    function openEnd(bytes) {
        for (let count = 1; count <= 3 && count <= bytes.length; count++) {
            const first = bytes[bytes.length - count];
            if ((first & 0xc0) === 0x80) continue;
            const length = first >= 0xf0 && first <= 0xf4 ? 4 : first >= 0xe0 && first <= 0xef ? 3 : first >= 0xc2 && first <= 0xdf ? 2 : 1;
            if (length <= count) return 0;
            if (count > 1) {
                const second = bytes[bytes.length - count + 1];
                if (first === 0xe0 && second < 0xa0 || first === 0xed && second > 0x9f ||
                    first === 0xf0 && second < 0x90 || first === 0xf4 && second > 0x8f) return 0;
            }
            return count;
        }
        return 0;
    }

    function decodeUtf16(bytes, isBigEndian, isFatal, isLast) {
        const units = new Uint16Array(bytes.length >> 1);
        const [low, high] = isBigEndian ? [1, 0] : [0, 1];
        for (let i = 0; i < units.length; i++) units[i] = bytes[2 * i + low] | bytes[2 * i + high] << 8;
        let length = units.length;
        const last = units[length - 1];
        // The first half of a pair waits for the second one
        if (!isLast && length && last >= 0xd800 && last <= 0xdbff) length--;
        let text = host.fromUtf16(units.subarray(0, length));
        const isCut = isLast && bytes.length % 2 === 1;
        if (isFatal && (isCut || !text.isWellFormed())) throw new TypeError('the data is not UTF-16');
        text = text.toWellFormed();
        // A half pair and a single byte at the end are one mistake
        if (isCut && !(last >= 0xd800 && last <= 0xdbff)) text += '\ufffd';
        return {text, used: length * 2};
    }

    class TextDecoder {
        #encoding;
        #isFatal;
        #keepsMark;
        #table = null;
        #rest = new Uint8Array(0);
        #isAtStart = true;

        constructor(label = 'utf-8', options = {}) {
            const name = String(label).replace(/^[\t\n\f\r ]+|[\t\n\f\r ]+$/g, '').toLowerCase();
            if (name === 'utf-8' || name === 'utf8') {
                this.#encoding = 'utf-8';
            } else {
                const {labels, tables} = require('encodings');
                this.#encoding = Object.keys(labels).find((key) => labels[key].split(' ').includes(name));
                if (!name || !this.#encoding) throw new RangeError('the encoding "' + label + '" is not supported');
                const table = tables[this.#encoding];
                if (table) this.#table = Uint16Array.from({length: 256}, (_, i) => i < 128 ? i : table.charCodeAt(i - 128));
            }
            this.#isFatal = Boolean(options?.fatal);
            this.#keepsMark = Boolean(options?.ignoreBOM);
        }

        get encoding() {
            return this.#encoding;
        }

        get fatal() {
            return this.#isFatal;
        }

        get ignoreBOM() {
            return this.#keepsMark;
        }

        decode(data, options) {
            let bytes = bytesOf(data);
            const isLast = !options?.stream;
            if (this.#table) return this.#decodeWithTable(bytes);
            if (this.#rest.length) {
                const all = new Uint8Array(this.#rest.length + bytes.length);
                all.set(this.#rest);
                all.set(bytes, this.#rest.length);
                bytes = all;
            }
            const isAtStart = this.#isAtStart;
            this.#rest = new Uint8Array(0);
            this.#isAtStart = true;
            let text, used;
            if (this.#encoding === 'utf-8') {
                used = bytes.length - (isLast ? 0 : openEnd(bytes));
                text = host.fromUtf8(bytes.subarray(0, used), this.#isFatal);
                if (text === null) throw new TypeError('the data is not UTF-8');
            } else {
                ({text, used} = decodeUtf16(bytes, this.#encoding === 'utf-16be', this.#isFatal, isLast));
            }
            if (!isLast) {
                this.#rest = bytes.slice(used);
                this.#isAtStart = isAtStart && !text;
            }
            return isAtStart && !this.#keepsMark && text.charCodeAt(0) === 0xfeff ? text.slice(1) : text;
        }

        #decodeWithTable(bytes) {
            const units = new Uint16Array(bytes.length);
            for (let i = 0; i < bytes.length; i++) units[i] = this.#table[bytes[i]];
            const text = host.fromUtf16(units);
            if (this.#isFatal && text.includes('\ufffd')) throw new TypeError('the data is not ' + this.#encoding);
            return text;
        }
    }

    // ---- Small things ----

    class Crypto {
        getRandomValues(array) {
            if (!ArrayBuffer.isView(array) || array instanceof DataView || array instanceof Float32Array ||
                array instanceof Float64Array || array instanceof Float16Array) {
                throw new DOMException('the array has to be one of whole numbers', 'TypeMismatchError');
            }
            if (array.byteLength > 65536) throw new DOMException('at most 65536 bytes', 'QuotaExceededError');
            bytesOf(array).set(new Uint8Array(host.random(array.byteLength)));
            return array;
        }

        randomUUID() {
            const bytes = new Uint8Array(host.random(16));
            bytes[6] = bytes[6] & 0x0f | 0x40;
            bytes[8] = bytes[8] & 0x3f | 0x80;
            return bytes.toHex().replace(/^(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-');
        }
    }

    const start = host.now();

    class Performance {
        now() {
            return host.now() - start;
        }
    }

    class Navigator {
        get language() {
            return language;
        }

        get languages() {
            return Object.freeze([language]);
        }

        get userAgent() {
            return 'Ruina script-host';
        }
    }

    /** What postMessage() can send in a browser, without what there are no classes for. */
    function structuredClone(value) {
        const copies = new Map();
        const errors = {EvalError, RangeError, ReferenceError, SyntaxError, TypeError, URIError};
        function copy(from) {
            if (typeof from === 'function' || typeof from === 'symbol') throw new DOMException('this can\'t be copied', 'DataCloneError');
            if (from === null || typeof from !== 'object') return from;
            if (copies.has(from)) return copies.get(from);
            const type = Object.prototype.toString.call(from).slice(8, -1);
            let to;
            if (ArrayBuffer.isView(from)) {
                const buffer = copy(from.buffer);
                to = new from.constructor(buffer, from.byteOffset, from instanceof DataView ? from.byteLength : from.length);
            } else if (from instanceof ArrayBuffer) {
                to = from.slice(0);
            } else if (from instanceof Date) {
                to = new Date(from.getTime());
            } else if (from instanceof RegExp) {
                to = new RegExp(from.source, from.flags);
            } else if (from instanceof Boolean || from instanceof Number || from instanceof String || from instanceof BigInt) {
                to = Object(from.valueOf());
            }
            if (to) {
                copies.set(from, to);
                return to;
            }
            if (from instanceof Map) {
                copies.set(from, to = new Map());
                for (const [key, item] of [...from]) to.set(copy(key), copy(item));
                return to;
            }
            if (from instanceof Set) {
                copies.set(from, to = new Set());
                for (const item of [...from]) to.add(copy(item));
                return to;
            }
            if (from instanceof Error) {
                to = Object.create((Object.hasOwn(errors, from.name) ? errors[from.name] : Error).prototype);
                copies.set(from, to);
                for (const key of ['message', 'stack', 'cause']) {
                    if (Object.hasOwn(from, key)) {
                        Object.defineProperty(to, key, {value: copy(from[key]), writable: true, enumerable: false, configurable: true});
                    }
                }
                return to;
            }
            if (!Array.isArray(from) && type !== 'Object' && type !== 'Arguments') {
                throw new DOMException('this can\'t be copied', 'DataCloneError');
            }
            to = Array.isArray(from) ? new Array(from.length) : {};
            copies.set(from, to);
            for (const key of Object.keys(from)) to[key] = copy(from[key]);
            return to;
        }
        return copy(value);
    }

    // ---- Timers ----

    const timers = new Map();
    let lastTimer = 0;

    function addTimer(handler, delay, values, isRepeated) {
        const wait = Math.max(isRepeated ? 4 : 0, Math.min(Number(delay) || 0, 0x7fffffff));
        const run = typeof handler === 'function' ? () => handler.apply(global, values) : () => (0, eval)(String(handler));
        timers.set(++lastTimer, {due: host.now() + wait, wait: isRepeated ? wait : -1, run});
        return lastTimer;
    }

    /** @return how many ms until the next one, or -1. */
    function runTimers() {
        if (!timers.size) return -1;
        const now = host.now();
        const due = [...timers].filter(([, timer]) => timer.due <= now).sort(([, a], [, b]) => a.due - b.due);
        for (const [id, timer] of due) {
            // One before it may have ended it
            if (!timers.has(id)) continue;
            if (timer.wait < 0) timers.delete(id);
            else timer.due = now + timer.wait;
            try {
                timer.run();
            } catch (error) {
                host.problem(error);
            }
        }
        let next = Infinity;
        for (const timer of timers.values()) next = Math.min(next, timer.due);
        return next === Infinity ? -1 : Math.max(0, next - host.now());
    }

    // ---- The page ----

    define('window', global);
    define('self', global);
    define('TextEncoder', TextEncoder);
    define('TextDecoder', TextDecoder);
    define('Crypto', Crypto);
    define('crypto', new Crypto());
    define('Performance', Performance);
    define('performance', new Performance());
    define('Navigator', Navigator);
    define('navigator', new Navigator());
    define('structuredClone', structuredClone);
    define('setTimeout', (handler, delay, ...values) => addTimer(handler, delay, values, false));
    define('setInterval', (handler, delay, ...values) => addTimer(handler, delay, values, true));
    define('clearTimeout', (id) => void timers.delete(id));
    define('clearInterval', (id) => void timers.delete(id));

    // runtime.js sends what is written with log, info, debug, warn and error to the app
    const console = {};
    for (const name of ['log', 'info', 'debug', 'warn', 'error', 'assert', 'clear', 'count', 'countReset', 'dir', 'dirxml', 'group',
        'groupCollapsed', 'groupEnd', 'table', 'time', 'timeEnd', 'timeLog', 'trace']) {
        console[name] = () => {};
    }
    define('console', console);

    // runtime.js looks at the classes one by one, so they are here from the start. What they need for more is read later.
    const dom = require('dom');
    for (const name of Object.keys(dom.classes)) define(name, dom.classes[name]);
    define('document', dom.page);
    defineLater('xpath', ['XPathResult']);
    defineLater('url', ['URL', 'webkitURL', 'URLSearchParams']);

    Object.defineProperty(global, 'yareaderBridge', {value: host.bridge});

    return {
        runTimers,
        setLanguage(value) {
            language = value;
        }
    };
})
