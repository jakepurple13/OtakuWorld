// Follows LNReader's src/plugins/helpers/storage.ts (MIT). Kotlin loads every value up front, because reads are synchronous.
import { store } from './host.js';

const items = new Map();

export const loadStorage = values => Object.keys(values).forEach(key => items.set(key, values[key]));

export const storage = {
  set(key, value, expires) {
    const item = JSON.stringify({
      created: new Date(),
      value,
      expires: expires instanceof Date ? expires.getTime() : expires,
    });
    items.set(String(key), item);
    store(String(key), item);
  },

  get(key, raw) {
    const stored = items.get(String(key));
    if (!stored) return undefined;
    const item = JSON.parse(stored);
    if (item.expires && Date.now() > item.expires) {
      this.delete(key);
      return undefined;
    }
    return raw ? item : item.value;
  },

  delete(key) {
    if (items.delete(String(key))) store(String(key), null);
  },

  clearAll() {
    this.getAllKeys().forEach(key => this.delete(key));
  },

  getAllKeys() {
    return [...items.keys()];
  },
};

// LNReader fills these from its WebView, which this app does not have. Empty is what a plugin sees before a login.
export const webStorage = { get: () => undefined };
