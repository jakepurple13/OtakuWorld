import './promise.js';
import './dates.js';
import { setTimeZone } from './globals.js';
import './fetch.js';
import { beginCall, endCall, settle, settleCall, takeEvents } from './host.js';
import { requirePackage } from './libs.js';
import { loadStorage } from './storage.js';

let plugin;

const text = value => {
  if (value === undefined || value === null) return null;
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value.toISOString();
  return String(value);
};

const number = value => {
  const parsed = value === undefined || value === null || value === '' ? NaN : Number(value);
  return Number.isFinite(parsed) ? parsed : null;
};

const integer = value => {
  const parsed = number(value);
  return parsed !== null && parsed >= 0 && parsed <= 0x7FFFFFFF ? Math.trunc(parsed) : null;
};

const plainObject = value => (value && typeof value === 'object' && !Array.isArray(value) ? value : {});

function resolveUrl(path, isNovel) {
  if (!plugin.resolveUrl) return null;
  try {
    return text(plugin.resolveUrl(path, isNovel));
  } catch (e) {
    console.warn(`resolveUrl failed for ${path}:`, e);
    return null;
  }
}

const novelItems = items => (items || []).filter(item => item && item.path).map(item => ({
  name: text(item.name) || '',
  path: text(item.path),
  cover: text(item.cover),
  url: resolveUrl(item.path, true),
}));

const chapterItems = chapters => (chapters || []).filter(chapter => chapter && chapter.path).map(chapter => ({
  name: text(chapter.name) || '',
  path: text(chapter.path),
  releaseTime: text(chapter.releaseTime),
  chapterNumber: number(chapter.chapterNumber),
  page: text(chapter.page),
  url: resolveUrl(chapter.path, false),
}));

// Reading an error can throw too, and then the call would never settle.
const readError = read => {
  try {
    return text(read());
  } catch (e) {
    return null;
  }
};

const call = (method, ...args) => Promise.resolve(plugin[method](...args));

const methods = {
  info: hasLatest => ({
    id: text(plugin.id) || '',
    name: text(plugin.name) || '',
    site: text(plugin.site) || '',
    version: text(plugin.version) || '',
    settings: plainObject(plugin.pluginSettings),
    imageHeaders: Object.fromEntries(new Headers((plugin.imageRequestInit || {}).headers)._entries.values()),
    hasLatest,
    hasParsePage: typeof plugin.parsePage === 'function',
  }),
  popularNovels: (page, showLatestNovels) => (
    call('popularNovels', page, { showLatestNovels, filters: plugin.filters }).then(novelItems)
  ),
  searchNovels: (term, page) => call('searchNovels', term, page).then(novelItems),
  parseNovel: path => call('parseNovel', path).then(novel => ({
    name: text(novel.name) || '',
    path: text(novel.path) || path,
    cover: text(novel.cover),
    summary: text(novel.summary),
    author: text(novel.author),
    artist: text(novel.artist),
    status: text(novel.status),
    genres: text(novel.genres),
    chapters: chapterItems(novel.chapters),
    totalPages: integer(novel.totalPages),
    url: resolveUrl(novel.path || path, true),
  })),
  parsePage: (path, page) => call('parsePage', path, page).then(result => chapterItems(result.chapters)),
  parseChapter: path => call('parseChapter', path).then(html => text(html) || ''),
};

globalThis.__ln = {
  /** `run` is the plugin's code in a function, as in LNReader's `initPlugin`. */
  load(run, storageJson, timeZone) {
    setTimeZone(timeZone);
    loadStorage(JSON.parse(storageJson));
    plugin = run(requirePackage, {});
    if (!plugin) throw new Error('The plugin has no default export');
  },

  start(callId, method, argsJson) {
    beginCall(callId);
    new Promise(resolve => resolve(methods[method](...JSON.parse(argsJson)))).then(
      value => settleCall(callId, { value }),
    ).catch(
      error => {
        console.warn(`${method} failed:`, error);
        settleCall(callId, {
          error: {
            message: readError(() => error.message) || readError(() => String(error)) || 'The plugin failed',
            code: readError(() => error.code),
          },
        });
      },
    );
  },

  takeEvents,
  settle,
  endCall,
};
