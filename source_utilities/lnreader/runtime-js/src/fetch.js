import { Buffer } from 'buffer';
import { abort, ask } from './host.js';

class Headers {
  constructor(init) {
    this._entries = new Map(); // lower-case name -> [name as given, value]
    if (!init) return;
    if (typeof init[Symbol.iterator] === 'function') {
      for (const [name, value] of init) this.append(name, value);
    } else {
      Object.keys(init).forEach(name => this.set(name, init[name]));
    }
  }

  append(name, value) {
    const old = this.get(name);
    this.set(name, old === null ? value : `${old}, ${value}`);
  }

  set(name, value) {
    this._entries.set(String(name).toLowerCase(), [String(name), String(value).trim()]);
  }

  get(name) {
    const entry = this._entries.get(String(name).toLowerCase());
    return entry ? entry[1] : null;
  }

  has(name) {
    return this._entries.has(String(name).toLowerCase());
  }

  delete(name) {
    this._entries.delete(String(name).toLowerCase());
  }

  forEach(callback, thisArg) {
    for (const [name, value] of this) callback.call(thisArg, value, name, this);
  }

  * entries() {
    for (const [name, entry] of this._entries) yield [name, entry[1]];
  }

  * keys() {
    for (const [name] of this) yield name;
  }

  * values() {
    for (const [, value] of this) yield value;
  }

  [Symbol.iterator]() {
    return this.entries();
  }
}

class FormData {
  constructor() {
    this._entries = [];
  }

  append(name, value) {
    this._entries.push([String(name), String(value)]);
  }

  set(name, value) {
    this.delete(name);
    this.append(name, value);
  }

  delete(name) {
    this._entries = this._entries.filter(entry => entry[0] !== name);
  }

  get(name) {
    const entry = this._entries.find(e => e[0] === name);
    return entry ? entry[1] : null;
  }

  getAll(name) {
    return this._entries.filter(entry => entry[0] === name).map(entry => entry[1]);
  }

  has(name) {
    return this._entries.some(entry => entry[0] === name);
  }

  forEach(callback, thisArg) {
    this._entries.forEach(([name, value]) => callback.call(thisArg, value, name, this));
  }

  entries() {
    return this._entries[Symbol.iterator]();
  }

  [Symbol.iterator]() {
    return this.entries();
  }
}

function encodeForm(form) {
  const boundary = `----LnFormBoundary${Math.random().toString(36).slice(2)}`;
  const escapeName = name => name.replace(/\n/g, '%0A').replace(/\r/g, '%0D').replace(/"/g, '%22');
  const parts = [...form].map(([name, value]) => (
    `--${boundary}\r\nContent-Disposition: form-data; name="${escapeName(name)}"\r\n\r\n${value}\r\n`
  ));
  return {
    body: `${parts.join('')}--${boundary}--\r\n`,
    contentType: `multipart/form-data; boundary=${boundary}`,
  };
}

function encodeBody(body) {
  if (body === undefined || body === null) return {};
  if (body instanceof FormData) return encodeForm(body);
  if (body instanceof URLSearchParams) {
    return { body: body.toString(), contentType: 'application/x-www-form-urlencoded;charset=UTF-8' };
  }
  if (body instanceof ArrayBuffer || ArrayBuffer.isView(body)) {
    const bytes = ArrayBuffer.isView(body) ? Buffer.from(body.buffer, body.byteOffset, body.byteLength) : Buffer.from(body);
    return { body: bytes.toString('base64'), base64: true };
  }
  return { body: String(body), contentType: 'text/plain;charset=UTF-8' };
}

/** `body` is text, or a Uint8Array when the bytes are not valid UTF-8. */
class Response {
  constructor(body = '', { status = 200, statusText = '', url = '', headers } = {}) {
    this._body = body;
    this.status = status;
    this.statusText = statusText;
    this.url = url;
    this.headers = new Headers(headers);
    this.ok = status >= 200 && status < 300;
  }

  clone() {
    return new Response(this._body, this);
  }

  text() {
    return Promise.resolve(typeof this._body === 'string'
      ? this._body.replace(/^\uFEFF/, '')
      : new TextDecoder().decode(this._body));
  }

  json() {
    return this.text().then(JSON.parse);
  }

  arrayBuffer() {
    const bytes = typeof this._body === 'string' ? new TextEncoder().encode(this._body) : this._body.slice();
    return Promise.resolve(bytes.buffer);
  }

  blob() {
    return this.arrayBuffer().then(buffer => ({
      size: buffer.byteLength,
      type: this.headers.get('content-type') || '',
      text: () => this.text(),
      arrayBuffer: () => this.arrayBuffer(),
    }));
  }
}

globalThis.Headers = Headers;
globalThis.FormData = FormData;
globalThis.Response = Response;

/** `fetch`, but with a `charset` the body of the response is text that Kotlin decoded from it. */
export const request = (url, init = {}, charset = undefined) => new Promise((resolve, reject) => {
  const { signal } = init;
  if (signal) signal.throwIfAborted();

  const { body, base64, contentType } = encodeBody(init.body);
  const headers = new Headers(init.headers);
  if (contentType && !headers.has('Content-Type')) headers.set('Content-Type', contentType);

  let id = 0;
  const onAbort = () => {
    abort(id);
    reject(signal.reason);
  };
  id = ask({
    type: 'request',
    url: String(url),
    method: String(init.method || 'GET').toUpperCase(),
    headers: Object.fromEntries(headers._entries.values()),
    body,
    base64,
    charset: charset && String(charset),
  }, result => {
    if (signal) signal.removeEventListener('abort', onAbort);
    if (result.error) reject(new TypeError(result.error));
    else resolve(new Response(result.base64 ? new Uint8Array(Buffer.from(result.body, 'base64')) : result.body, result));
  });
  if (signal) signal.addEventListener('abort', onAbort);
});

globalThis.fetch = (url, init) => request(url, init);
