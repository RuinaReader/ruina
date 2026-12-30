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
 * What the script of an extension finds when it starts. SandboxedExtensionScript.kt calls this function with its
 * configuration. Nothing here protects the app, except for closePage(): the rest is done in Kotlin, which gets all that
 * is sent.
 *
 * This has to run in the WebView of Android 6, so it is ES5 with promises.
 */
(function (configText) {
    'use strict';

    var global = window;
    var bridge = global.yareaderBridge;
    var parse = JSON.parse;
    var stringify = JSON.stringify;
    var run = global.eval;
    var PromiseType = global.Promise;
    var Bytes = global.Uint8Array;
    var toBase64 = global.btoa.bind(global);
    var fromBase64 = global.atob.bind(global);
    var fromCharCodes = String.fromCharCode;
    // In the language itself since 2025, and a hundred times as fast
    var toBase64Fast = Bytes.prototype.toBase64 && Function.prototype.call.bind(Bytes.prototype.toBase64);
    var fromBase64Fast = Bytes.fromBase64 && Bytes.fromBase64.bind(Bytes);
    var WRITE_LENGTH = 1024 * 1024;

    var config = parse(configText);
    var language = config.language;
    var settings = config.settings;
    var actionHandlers = Object.create(null);
    var speechHandler = null;
    var decryptHandler = null;
    var fulfillHandler = null;
    var decryptProblems = ['missingKey', 'wrongKey', 'damaged', 'unsupported'];
    var fulfillProblems = decryptProblems.concat(['expired', 'network']);

    // What the app is doing for the script, by an id: the functions that end the promise
    var tasks = Object.create(null);
    var lastTaskId = 0;

    // The book that onDecrypt works on, and the id of that call. The app only knows the id as long as the call runs.
    var currentBook = null;
    var currentBookId = '';

    // The storage as JSON texts by key, so that nobody can change a value without set()
    var stored = Object.create(null);
    var storedLength = 1;
    var isStorageChanged = false;

    // All of the browser that a script can have. What the language itself has stays as it is.
    var KEPT_CLASSES = ('Object Function Array Number Boolean String Symbol BigInt Date Promise RegExp Map Set WeakMap WeakSet ' +
        'WeakRef FinalizationRegistry Proxy Iterator DisposableStack AsyncDisposableStack ArrayBuffer SharedArrayBuffer DataView ' +
        'Int8Array Uint8Array Uint8ClampedArray Int16Array Uint16Array Int32Array Uint32Array BigInt64Array BigUint64Array ' +
        'Float16Array Float32Array Float64Array Error AggregateError EvalError RangeError ReferenceError SyntaxError TypeError ' +
        'URIError SuppressedError InternalError DOMException TextEncoder TextDecoder URL webkitURL URLSearchParams').split(' ');

    // Enough to read XML, to change it and to write it. Old versions have some of these in other places.
    var ELEMENT_LISTS = 'getElementsByTagName getElementsByTagNameNS getElementsByClassName querySelector querySelectorAll children ' +
        'firstElementChild lastElementChild childElementCount ';
    var KEPT_MEMBERS = {
        DOMParser: 'parseFromString',
        XMLSerializer: 'serializeToString',
        Node: 'nodeType nodeName nodeValue textContent parentNode parentElement childNodes firstChild lastChild previousSibling ' +
            'nextSibling ownerDocument isConnected baseURI namespaceURI prefix localName attributes hasChildNodes hasAttributes ' +
            'contains cloneNode normalize isEqualNode isSameNode compareDocumentPosition lookupPrefix lookupNamespaceURI ' +
            'isDefaultNamespace getRootNode appendChild insertBefore replaceChild removeChild',
        Document: ELEMENT_LISTS + 'documentElement doctype getElementById createElement createElementNS createTextNode createComment ' +
            'createCDATASection createProcessingInstruction createDocumentFragment createAttribute createAttributeNS importNode ' +
            'adoptNode evaluate xmlVersion xmlEncoding xmlStandalone characterSet contentType',
        XMLDocument: '',
        DocumentFragment: ELEMENT_LISTS + 'getElementById',
        DocumentType: 'name publicId systemId remove',
        Element: ELEMENT_LISTS + 'namespaceURI prefix localName tagName id className attributes hasAttributes getAttribute ' +
            'getAttributeNS getAttributeNames getAttributeNode getAttributeNodeNS setAttribute setAttributeNS setAttributeNode ' +
            'setAttributeNodeNS removeAttribute removeAttributeNS removeAttributeNode hasAttribute hasAttributeNS matches closest ' +
            'nextElementSibling previousElementSibling remove',
        Attr: 'name value localName prefix namespaceURI specified ownerElement',
        CharacterData: 'data length substringData appendData insertData deleteData replaceData nextElementSibling ' +
            'previousElementSibling remove',
        Text: 'wholeText splitText',
        CDATASection: '',
        Comment: '',
        ProcessingInstruction: 'target',
        NodeList: 'length item forEach keys values entries',
        HTMLCollection: 'length item namedItem',
        NamedNodeMap: 'length item getNamedItem getNamedItemNS setNamedItem setNamedItemNS removeNamedItem removeNamedItemNS',
        XPathResult: 'resultType numberValue stringValue booleanValue singleNodeValue invalidIteratorState snapshotLength ' +
            'iterateNext snapshotItem',
        Crypto: 'getRandomValues randomUUID',
        Performance: 'now',
        Navigator: 'language languages userAgent'
    };

    /**
     * Takes away what the browser has for pages. The WebView blocks loading, but not WebRTC, which would give every
     * extension a way to the network and into the home of the user. A script would get back what is only deleted here with
     * a frame, as each has a window of its own. So nothing can be added to the page either: it is empty, and what could
     * put something into it is gone or refuses the page. Workers, which have a global of their own, are gone as well.
     *
     * location can't be taken away, so the script can still send its frame to another page, such as a data: URL, which
     * would have all of it back. WebViewScriptRunner.kt refuses that: the WebView loads nothing once this has run.
     */
    function closePage() {
        var page = global.document;
        while (page.firstChild) page.removeChild(page.firstChild);

        Object.getOwnPropertyNames(global).forEach(function (name) {
            var descriptor = Object.getOwnPropertyDescriptor(global, name);
            var type = descriptor && descriptor.value;
            if (typeof type !== 'function' || KEPT_CLASSES.indexOf(name) >= 0) return;
            // Functions that make nothing have no prototype
            var prototype = has(type, 'prototype') ? type.prototype : null;
            if (!prototype || typeof prototype !== 'object') return;
            var isKept = has(KEPT_MEMBERS, name);
            var members = isKept ? KEPT_MEMBERS[name].split(' ').concat('constructor') : [];
            Object.getOwnPropertyNames(prototype).forEach(function (member) {
                // Constants can't be deleted
                if (members.indexOf(member) < 0 && Object.getOwnPropertyDescriptor(prototype, member).configurable) delete prototype[member];
            });
            if (!isKept && descriptor.configurable) delete global[name];
        });
        ['fetch', 'fetchLater', 'open'].forEach(function (name) {
            delete global[name];
        });

        ['appendChild', 'insertBefore', 'replaceChild'].forEach(function (name) {
            // A script can change what apply() does, but not this
            var change = Function.prototype.call.bind(global.Node.prototype[name]);
            Object.defineProperty(global.Node.prototype, name, {
                value: function (first, second) {
                    if (this === page) throw new Error('the page of the script can\'t be changed');
                    return change(this, first, second);
                }
            });
        });

        // Better no extensions than some with a way out
        ['RTCPeerConnection', 'webkitRTCPeerConnection', 'RTCDataChannel', 'WebSocket', 'WebTransport', 'XMLHttpRequest',
            'EventSource', 'Worker', 'SharedWorker', 'ServiceWorker', 'Blob', 'Range', 'HTMLIFrameElement', 'HTMLFrameElement',
            'HTMLObjectElement', 'HTMLEmbedElement', 'HTMLAnchorElement', 'HTMLFormElement', 'HTMLMetaElement', 'fetch',
            'fetchLater', 'open'].forEach(function (name) {
            if (name in global) throw new Error(name + ' is still there');
        });
        ['write', 'writeln', 'open', 'append', 'prepend', 'replaceChildren', 'execCommand', 'body', 'head'].forEach(function (name) {
            if (name in page) throw new Error(name + ' is still there');
        });
        if ('serviceWorker' in global.navigator) throw new Error('serviceWorker is still there');
        if (page.firstChild) throw new Error('the page is not empty');
    }

    function send(name, first, second) {
        var problem = bridge.send(name, first, second === undefined ? '' : second);
        if (problem) throw new Error(problem);
    }

    function has(object, key) {
        return Object.prototype.hasOwnProperty.call(object, key);
    }

    function textOf(value, what) {
        if (value === undefined || value === null) throw new Error(what + ' is missing');
        return String(value);
    }

    function functionOf(value) {
        if (typeof value !== 'function') throw new Error('the handler has to be a function');
        return value;
    }

    function messageOf(error) {
        var text = '';
        try {
            text = String(error && error.name === 'Error' && error.message ? error.message : error);
        } catch (e) {
            // An object that can't be a text
        }
        return (text || 'unknown error').slice(0, 2000);
    }

    function describe(value) {
        if (typeof value === 'string') return value;
        try {
            if (value instanceof Error) return String(value.stack || value);
            if (value && typeof value === 'object') return stringify(value);
            return String(value);
        } catch (e) {
            return '[object]';
        }
    }

    function writeLog(level, values) {
        var texts = [];
        for (var i = 0; i < values.length; i++) texts.push(describe(values[i]));
        bridge.send('log', level, texts.join(' ').slice(0, 2000));
    }

    function lengthInStorage(key, json) {
        return stringify(key).length + json.length + 2;
    }

    function saveStorage() {
        if (!isStorageChanged) return;
        isStorageChanged = false;
        var parts = [];
        Object.keys(stored).forEach(function (key) {
            parts.push(stringify(key) + ':' + stored[key]);
        });
        send('storage', '{' + parts.join(',') + '}');
    }

    function trySaveStorage() {
        try {
            saveStorage();
        } catch (e) {
            writeLog('error', [e]);
        }
    }

    function storageChanged() {
        if (isStorageChanged) return;
        isStorageChanged = true;
        // Once for all changes that are made together
        PromiseType.resolve().then(trySaveStorage);
    }

    function setStored(key, value) {
        key = textOf(key, 'the key');
        var json = stringify(value);
        if (json === undefined) throw new Error('the storage can only keep JSON values');
        var length = storedLength + lengthInStorage(key, json) - (key in stored ? lengthInStorage(key, stored[key]) : 0);
        if (length > config.maxStorage) {
            throw new Error('the storage is full: it can keep ' + Math.floor(config.maxStorage / 1024) + ' KB');
        }
        stored[key] = json;
        storedLength = length;
        storageChanged();
    }

    function readStorage() {
        var values;
        try {
            values = parse(config.storage);
        } catch (e) {
            return;
        }
        if (!values || typeof values !== 'object' || Array.isArray(values)) return;
        Object.keys(values).forEach(function (key) {
            stored[key] = stringify(values[key]);
            storedLength += lengthInStorage(key, stored[key]);
        });
    }

    function getSetting(key) {
        if (!has(config.types, key)) return undefined;
        var value = settings[key];
        switch (config.types[key]) {
            case 'boolean': return value === '1';
            case 'number': return Number(value);
            default: return value;
        }
    }

    function setSetting(key, value) {
        if (!has(config.types, key)) throw new Error('there is no setting "' + key + '"');
        var type = config.types[key];
        if (typeof value !== type) throw new Error('setting "' + key + '" needs a ' + type);
        var text = type === 'boolean' ? (value ? '1' : '0') : String(value);
        send('setting', key, text);
        settings[key] = text;
    }

    function bytesOf(value, what) {
        if (!(value instanceof Bytes)) throw new Error(what + ' has to be a Uint8Array');
        if (value.length > config.maxBytes) {
            throw new Error(what + ' is too big: it can have ' + Math.floor(config.maxBytes / 1024 / 1024) + ' MB');
        }
        return value;
    }

    function encode(bytes) {
        if (toBase64Fast) return toBase64Fast(bytes);
        var parts = [];
        // A multiple of 3, so that the parts fit together, and not more than a function can have arguments
        for (var i = 0; i < bytes.length; i += 8190) {
            parts.push(toBase64(fromCharCodes.apply(null, bytes.subarray(i, i + 8190))));
        }
        return parts.join('');
    }

    function decode(text) {
        if (fromBase64Fast) return fromBase64Fast(text);
        var characters = fromBase64(text);
        var bytes = new Bytes(characters.length);
        for (var i = 0; i < bytes.length; i++) bytes[i] = characters.charCodeAt(i);
        return bytes;
    }

    /** What ExtensionDataCalls.kt answers: bytes, a JSON value or null. */
    function ask(name, options, bytes) {
        var answer = bridge.data(name, stringify(options), bytes ? encode(bytes) : '');
        if (!answer) return null;
        var content = answer.slice(1);
        switch (answer.charAt(0)) {
            case '=': return decode(content);
            case ':': return parse(content);
            default: throw new Error(content);
        }
    }

    function wholeNumberOf(value, what) {
        if (typeof value !== 'number' || !isFinite(value) || Math.floor(value) !== value) {
            throw new Error(what + ' has to be a whole number');
        }
        return value;
    }

    function digest(algorithm, bytes) {
        return ask('digest', {algorithm: textOf(algorithm, 'the algorithm')}, bytesOf(bytes, 'the data'));
    }

    function isThere(value) {
        return value !== undefined && value !== null;
    }

    function aesCbc(name) {
        return function (key, bytes, options) {
            options = options || {};
            return ask(name, {
                key: encode(bytesOf(key, 'the key')),
                iv: isThere(options.iv) ? encode(bytesOf(options.iv, 'iv')) : null,
                padding: isThere(options.padding) ? String(options.padding) : 'none'
            }, bytesOf(bytes, 'the data'));
        };
    }

    function rsa(name) {
        return function (key, bytes) {
            return ask(name, {key: encode(bytesOf(key, 'the key'))}, bytesOf(bytes, 'the data'));
        };
    }

    function rsaSign(key, bytes, algorithm) {
        return ask('rsaSign', {key: encode(bytesOf(key, 'the key')), digest: textOf(algorithm, 'the digest')}, bytesOf(bytes, 'the data'));
    }

    function pkcs12(bytes, password) {
        var found = ask('pkcs12', {password: textOf(password, 'the password')}, bytesOf(bytes, 'the data'));
        return found && {privateKeyDer: decode(found.privateKeyDer), certificateDer: decode(found.certificateDer)};
    }

    /** What ExtensionTasks.kt does. An error anywhere is one of the promise. */
    function startTask(name, options, bytes) {
        return new PromiseType(function (resolve, reject) {
            var id = String(++lastTaskId);
            options.task = id;
            var problem = bridge.start(name, stringify(options), bytes ? encode(bytes) : '');
            if (problem) throw new Error(problem);
            tasks[id] = {resolve: resolve, reject: reject};
        });
    }

    function settleTask(message) {
        var task = tasks[message.task];
        if (!task) return;
        delete tasks[message.task];
        if (has(message, 'error')) task.reject(new Error(message.error));
        else task.resolve({id: message.task, value: message.value});
    }

    function utf8(text) {
        if (typeof TextEncoder !== 'undefined') return new TextEncoder().encode(text);
        var characters = unescape(encodeURIComponent(text));
        var bytes = new Bytes(characters.length);
        for (var i = 0; i < bytes.length; i++) bytes[i] = characters.charCodeAt(i);
        return bytes;
    }

    function startRequest(name, url, options, more) {
        return new PromiseType(function (resolve) {
            options = options || {};
            var headers = {};
            Object.keys(options.headers || {}).forEach(function (key) {
                headers[key] = textOf(options.headers[key], 'the header "' + key + '"');
            });
            var body = null;
            if (isThere(options.body)) body = bytesOf(typeof options.body === 'string' ? utf8(options.body) : options.body, 'the body');
            more.url = textOf(url, 'the address');
            more.method = isThere(options.method) ? String(options.method) : 'GET';
            more.headers = headers;
            resolve(startTask(name, more, body));
        });
    }

    function fetch(url, options) {
        return startRequest('fetch', url, options, {}).then(function (answer) {
            var response = answer.value;
            response.body = ask('taskBytes', {task: answer.id});
            return response;
        });
    }

    function generateRsaKey(bits) {
        return new PromiseType(function (resolve) {
            resolve(startTask('rsaKey', {bits: wholeNumberOf(bits, 'the length')}));
        }).then(function (answer) {
            return {privateKeyDer: decode(answer.value.privateKeyDer), publicKeyDer: decode(answer.value.publicKeyDer)};
        });
    }

    function readBook(id) {
        return function (offset, length) {
            return ask('read', {
                book: id,
                offset: wholeNumberOf(offset, 'offset'),
                length: wholeNumberOf(length, 'length')
            });
        };
    }

    function writeBook(id) {
        return function (bytes) {
            if (!(bytes instanceof Bytes)) throw new Error('the data has to be a Uint8Array');
            // In parts, so that a whole book can be written at once
            for (var i = 0; i < bytes.length; i += WRITE_LENGTH) {
                ask('write', {book: id}, bytes.subarray(i, i + WRITE_LENGTH));
            }
        };
    }

    function addEntry(call, id) {
        return function (name, bytes, options) {
            options = options || {};
            ask(call, {
                book: id,
                name: textOf(name, 'the name'),
                stored: options.stored === true,
                time: isThere(options.time) ? wholeNumberOf(options.time, 'time') : null
            }, bytesOf(bytes, 'the data'));
        };
    }

    function makeTicket(id, input) {
        return Object.freeze({
            kind: input.kind,
            size: input.size,
            read: readBook(id),
            write: writeBook(id),
            download: function (url, options) {
                return startRequest('download', url, options, {book: id}).then(function (answer) {
                    return answer.value;
                });
            },
            addToZip: addEntry('addToWrittenZip', id),
            suggestName: function (name) {
                ask('suggestName', {book: id, name: textOf(name, 'the name')});
            }
        });
    }

    function makeBook(id, input) {
        return Object.freeze({
            encryption: input.encryption,
            size: input.size,
            info: input.info,
            read: readBook(id),
            write: writeBook(id)
        });
    }

    function idOf(book) {
        if (!currentBook || book !== currentBook) throw new Error('this needs the book that onDecrypt works on');
        return currentBookId;
    }

    function openZip(book) {
        var id = idOf(book);
        ask('zipOpen', {book: id});
        return Object.freeze({
            names: function () {
                return ask('zipNames', {book: id});
            },
            entry: function (name) {
                return ask('zipEntry', {book: id, name: textOf(name, 'the name')});
            },
            read: function (name) {
                return ask('zipRead', {book: id, name: textOf(name, 'the name')});
            }
        });
    }

    function createZip(book) {
        var id = idOf(book);
        ask('zipCreate', {book: id});
        return Object.freeze({
            add: addEntry('zipAdd', id),
            copy: function (name) {
                ask('zipCopy', {book: id, name: textOf(name, 'the name')});
            },
            close: function () {
                ask('zipClose', {book: id});
            }
        });
    }

    var api = {
        api: config.api,
        onAction: function (id, handler) {
            if (config.actions.indexOf(id) < 0) throw new Error('there is no action "' + id + '" in manifest.json');
            actionHandlers[id] = functionOf(handler);
        },
        onSpeech: function (handler) {
            if (!config.hasSpeech) throw new Error('the hook "speech" is missing in manifest.json');
            speechHandler = functionOf(handler);
        },
        onDecrypt: function (handler) {
            if (!config.hasDecrypt) throw new Error('the hook "decrypt" is missing in manifest.json');
            decryptHandler = functionOf(handler);
        },
        onFulfill: function (handler) {
            if (!config.hasFulfill) throw new Error('the hook "fulfill" is missing in manifest.json');
            fulfillHandler = functionOf(handler);
        },
        fetch: fetch,
        random: function (count) {
            return ask('random', {count: wholeNumberOf(count, 'the count')});
        },
        settings: Object.freeze({get: getSetting, set: setSetting}),
        storage: Object.freeze({
            get: function (key, fallback) {
                return key in stored ? parse(stored[key]) : fallback;
            },
            set: setStored,
            remove: function (key) {
                if (!(key in stored)) return;
                storedLength -= lengthInStorage(key, stored[key]);
                delete stored[key];
                storageChanged();
            }
        }),
        files: Object.freeze({
            read: function (key) {
                return ask('file', {key: textOf(key, 'the key')});
            }
        }),
        base64: Object.freeze({
            encode: function (bytes) {
                return encode(bytesOf(bytes, 'the data'));
            },
            decode: function (text) {
                text = textOf(text, 'the text');
                // Line ends and spaces come on top of what the data needs
                if (text.length > config.maxBytes * 2) throw new Error('the text is too long');
                var bytes;
                try {
                    bytes = decode(text);
                } catch (e) {
                    return null;
                }
                return bytesOf(bytes, 'the data');
            }
        }),
        crypto: Object.freeze({
            digest: digest,
            aesCbcDecrypt: aesCbc('aesCbcDecrypt'),
            aesCbcEncrypt: aesCbc('aesCbcEncrypt'),
            rsaDecrypt: rsa('rsaDecrypt'),
            rsaDecryptRaw: rsa('rsaDecryptRaw'),
            rsaEncrypt: rsa('rsaEncrypt'),
            rsaSign: rsaSign,
            generateRsaKey: generateRsaKey,
            pkcs12: pkcs12
        }),
        compress: Object.freeze({
            inflateRaw: function (bytes) {
                return ask('inflateRaw', {}, bytesOf(bytes, 'the data'));
            },
            deflateRaw: function (bytes) {
                return ask('deflateRaw', {}, bytesOf(bytes, 'the data'));
            }
        }),
        zip: Object.freeze({open: openZip, create: createZip}),
        toast: function (text) {
            send('toast', textOf(text, 'the text'));
        },
        showText: function (content) {
            if (!content || typeof content !== 'object') throw new Error('showText needs {title, text}');
            var title = content.title === undefined || content.title === null ? '' : String(content.title);
            send('text', title, textOf(content.text, 'the text'));
        },
        copy: function (text) {
            send('copy', textOf(text, 'the text'));
        },
        share: function (text) {
            send('share', textOf(text, 'the text'));
        },
        openLink: function (url) {
            send('link', textOf(url, 'the link'));
        }
    };
    Object.defineProperty(api, 'language', {
        enumerable: true,
        get: function () {
            return language;
        }
    });

    function answerOf(result, handlerName, problems) {
        if (result === true) return 'done';
        if (result === false || result === undefined || result === null) return 'notHandled';
        if (problems.indexOf(result) >= 0) return result;
        throw new Error(handlerName + ' has to return true, false or one of ' + problems.join(', '));
    }

    function handleDecrypt(call) {
        if (!decryptHandler) return 'notHandled';
        var book = currentBook = makeBook(call.id, call.input);
        currentBookId = call.id;
        function leave() {
            if (currentBook === book) currentBook = null;
        }
        return new PromiseType(function (resolve) {
            resolve(decryptHandler(book));
        }).then(function (result) {
            leave();
            return answerOf(result, 'onDecrypt', decryptProblems);
        }, function (error) {
            leave();
            throw error;
        });
    }

    function handleFulfill(call) {
        if (!fulfillHandler) return 'notHandled';
        return PromiseType.resolve(fulfillHandler(makeTicket(call.id, call.input))).then(function (result) {
            return answerOf(result, 'onFulfill', fulfillProblems);
        });
    }

    function handle(call) {
        if (call.kind === 'fulfill') return handleFulfill(call);
        if (call.kind === 'decrypt') return handleDecrypt(call);
        if (call.kind === 'speech') {
            if (!speechHandler) return call.input;
            return PromiseType.resolve(speechHandler(call.input)).then(function (result) {
                return typeof result === 'string' ? result : call.input;
            });
        }
        var handler = actionHandlers[call.name];
        if (!handler) throw new Error('the script has no handler for action "' + call.name + '"');
        return PromiseType.resolve(handler(call.input)).then(function () {
            return '';
        });
    }

    function startCall(call) {
        settings = call.settings;
        language = call.language;
        new PromiseType(function (resolve) {
            resolve(handle(call));
        }).then(function (result) {
            trySaveStorage();
            send('done', call.id, result);
        }).then(null, function (error) {
            trySaveStorage();
            writeLog('error', [error]);
            bridge.send('fail', call.id, messageOf(error));
        });
    }

    function loadScript(source) {
        try {
            run(source + '\n//# sourceURL=' + encodeURI(config.main));
            return '';
        } catch (error) {
            writeLog('error', [error]);
            return messageOf(error);
        }
    }

    ['log', 'info', 'debug', 'warn', 'error'].forEach(function (level) {
        global.console[level] = function () {
            writeLog(level, arguments);
        };
    });

    closePage();
    readStorage();

    Object.defineProperty(global, 'yareader', {value: Object.freeze(api), enumerable: true});
    Object.defineProperty(global, '__yareader', {
        value: function (command, text) {
            if (command === 'load') return loadScript(text);
            if (command === 'settle') {
                settleTask(parse(text));
                return true;
            }
            startCall(parse(text));
            return true;
        }
    });
})
