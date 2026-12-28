// Globals and built-ins that plugins and the bundled libraries expect and Zipline's QuickJS lacks.
import 'core-js/actual/array/at.js';
import 'core-js/actual/object/has-own.js';
import 'core-js/actual/string/at.js';
import 'core-js/actual/url/index.js';
import 'core-js/actual/url-search-params/index.js';
import { Buffer } from 'buffer';
import { abort, ask } from './host.js';

globalThis.Buffer = Buffer;

globalThis.TextEncoder = class TextEncoder {
  get encoding() {
    return 'utf-8';
  }

  encode(text = '') {
    return new Uint8Array(Buffer.from(String(text), 'utf8'));
  }
};

const toBytes = data => (ArrayBuffer.isView(data)
  ? new Uint8Array(data.buffer, data.byteOffset, data.byteLength)
  : new Uint8Array(data));

globalThis.TextDecoder = class TextDecoder {
  constructor(label = 'utf-8') {
    if (!/^\s*utf-?8\s*$/i.test(label)) throw new RangeError(`TextDecoder does not support ${label}`);
    this.encoding = 'utf-8';
  }

  decode(data = new Uint8Array()) {
    return Buffer.from(toBytes(data)).toString('utf8').replace(/^\uFEFF/, '');
  }
};

globalThis.atob = text => {
  const base64 = String(text).replace(/[\t\n\f\r ]/g, '').replace(/={1,2}$/, '');
  if (base64.length % 4 === 1 || /[^A-Za-z0-9+/]/.test(base64)) {
    throw new Error('atob: the text is not valid base64');
  }
  return Buffer.from(base64, 'base64').toString('latin1');
};

globalThis.btoa = text => {
  if (/[^\0-\xFF]/.test(text)) throw new Error('btoa: the text has characters outside Latin1');
  return Buffer.from(String(text), 'latin1').toString('base64');
};

globalThis.setTimeout = (run, delay, ...args) => ask(
  // Browsers run a timer whose delay is not finite at once.
  { type: 'timer', delay: Number.isFinite(+delay) ? Math.min(Math.max(0, Math.floor(delay)), 0x7FFFFFFF) : 0 },
  () => {
    try {
      run(...args);
    } catch (e) {
      console.error('Error in setTimeout:', e);
    }
  },
);

globalThis.clearTimeout = abort;

const abortError = () => {
  const error = new Error('The operation was aborted');
  error.name = 'AbortError';
  return error;
};

class AbortSignal {
  constructor() {
    this.aborted = false;
    this.reason = undefined;
    this.onabort = null;
    this._listeners = new Set();
  }

  addEventListener(type, listener) {
    if (type === 'abort') this._listeners.add(listener);
  }

  removeEventListener(type, listener) {
    this._listeners.delete(listener);
  }

  throwIfAborted() {
    if (this.aborted) throw this.reason;
  }
}

globalThis.AbortSignal = AbortSignal;

globalThis.AbortController = class AbortController {
  constructor() {
    this.signal = new AbortSignal();
  }

  abort(reason = abortError()) {
    const signal = this.signal;
    if (signal.aborted) return;
    signal.aborted = true;
    signal.reason = reason;
    const event = { type: 'abort', target: signal };
    if (signal.onabort) signal.onabort(event);
    signal._listeners.forEach(listener => listener.call(signal, event));
  }
};

/** The one part of `Intl` that a plugin uses. */
export function setTimeZone(timeZone) {
  globalThis.Intl = {
    DateTimeFormat: function DateTimeFormat() {
      return { resolvedOptions: () => ({ timeZone }) };
    },
  };
}
