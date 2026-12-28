// The modules a plugin can `require`. Everything under `@libs/` follows LNReader's src/plugins (MIT).
import { gcm } from '@noble/ciphers/aes.js';
import { bytesToUtf8, utf8ToBytes } from '@noble/ciphers/utils.js';
import { load } from 'cheerio';
import dayjs from 'dayjs';
import { Parser } from 'htmlparser2';
import { decode, encode } from 'urlencode';
import { storage, webStorage } from './storage.js';

const NovelStatus = {
  Unknown: 'Unknown',
  Ongoing: 'Ongoing',
  Completed: 'Completed',
  Licensed: 'Licensed',
  PublishingFinished: 'Publishing Finished',
  Cancelled: 'Cancelled',
  OnHiatus: 'On Hiatus',
  STUB: 'STUB',
  Inactive: 'Inactive',
};

const FilterTypes = {
  TextInput: 'Text',
  Picker: 'Picker',
  CheckboxGroup: 'Checkbox',
  Switch: 'Switch',
  ExcludableCheckboxGroup: 'XCheckbox',
  MultiText: 'MultiText',
};

const PluginError = {
  Captcha: 'Captcha error, please open in webview',
  Cloudflare: 'Cloudflare is blocking requests. Try again later.',
  RateLimited: 'Too many requests (429). Please try again later.',
  NotFound: 'Content not found (404), it may have been removed from this source.',
  NovelNotFound: 'Novel not found (404), it may have been removed from this source.',
  ChapterNotFound: 'Chapter not found (404), it may have been removed from this source.',
  AuthRequired: 'Authentication required. Please log in via WebView.',
  EmptyContent: 'No readable content was found.',
  InvalidResponse: 'Invalid response from source.',
  NetworkError: 'Could not reach site, please try to open in webview.',
};

const PLUGIN_ERROR_CODES = Object.keys(PluginError).map(key => PluginError[key]);

const STATUS_TO_CODE = {
  401: PluginError.AuthRequired,
  403: PluginError.Cloudflare,
  404: PluginError.NotFound,
  429: PluginError.RateLimited,
  503: PluginError.Cloudflare,
};

const CHALLENGE_TITLES = [
  'bot verification',
  'you are being redirected...',
  'un instant...',
  'one moment...',
  'just a moment...',
  'redirecting...',
  'attention required! | cloudflare',
];

function getHostnameBase(url) {
  const match = url.match(/^https?:\/\/([^/?#]+)/i);
  const host = (match ? match[1] : '').toLowerCase().replace(/^www\./, '');
  const parts = host.split('.');
  if (parts.length > 1) parts.pop();
  return parts.join('.');
}

function createPluginError(code, options = {}) {
  const error = new Error(options.message || code);
  error.name = 'PluginError';
  error.code = code;
  if (options.status !== undefined) error.status = options.status;
  if (options.url) error.url = options.url;
  return error;
}

function httpError(status, message, url) {
  const code = STATUS_TO_CODE[status] || PluginError.NetworkError;
  const fallbackMessage = code === PluginError.NetworkError && status
    ? `Could not reach site (${status}), please try to open in webview.`
    : code;
  return createPluginError(code, { status, message: message || fallbackMessage, url });
}

function checkResponse(response, options = {}) {
  if (response.ok || (options.search && response.status === 404)) return response;
  const url = response.url || undefined;
  if (response.status === 404 && options.notFoundCode) {
    throw createPluginError(options.notFoundCode, { status: response.status, message: options.message, url });
  }
  throw httpError(response.status, options.message, url);
}

function isChallengeHtml(html, requestUrl, responseUrl) {
  if (requestUrl && responseUrl) {
    const requestHost = getHostnameBase(requestUrl);
    const responseHost = getHostnameBase(responseUrl);
    if (requestHost && responseHost && requestHost !== responseHost) return true;
  }
  const match = html.match(/<title[^>]*>([^<]*)<\/title>/i);
  const title = match ? match[1].trim().toLowerCase() : '';
  return CHALLENGE_TITLES.includes(title) || /\bcloudflare\b/i.test(title);
}

function assertNoChallenge(html, requestUrl, responseUrl, message) {
  if (isChallengeHtml(html, requestUrl, responseUrl)) {
    throw createPluginError(PluginError.Captcha, { status: 403, message, url: responseUrl || requestUrl });
  }
}

const isPluginError = error => error instanceof Error && PLUGIN_ERROR_CODES.includes(error.code);

function isUrlAbsolute(url) {
  if (!url) return false;
  if (url.indexOf('//') === 0) return true;
  if (url.indexOf('://') === -1 || url.indexOf('.') === -1) return false;
  if (url.indexOf(':') > url.indexOf('/')) return false;
  return url.indexOf('://') < url.indexOf('.');
}

// The host adds LNReader's default request headers, so there is no difference from a plain fetch here.
const fetchApi = (url, init) => fetch(url, init);

function fetchText(url, init, encoding) {
  const decoder = new TextDecoder(encoding);
  return fetchApi(url, init)
    .then(response => (response.ok ? response.arrayBuffer().then(buffer => decoder.decode(buffer)) : ''))
    .catch(() => '');
}

const notSupported = name => () => Promise.reject(new Error(`${name} is not supported in this app`));

const packages = {
  htmlparser2: { Parser },
  cheerio: { load },
  dayjs,
  urlencode: { encode, decode },
  '@libs/novelStatus': { NovelStatus },
  '@libs/pluginError': {
    PluginError,
    createPluginError,
    httpError,
    checkResponse,
    isChallengeHtml,
    assertNoChallenge,
    isPluginError,
  },
  '@libs/fetch': {
    fetchApi,
    fetchText,
    fetchProto: notSupported('fetchProto'),
    fetchViaWebview: notSupported('fetchViaWebview'),
  },
  '@libs/storage': { storage, localStorage: webStorage, sessionStorage: webStorage },
  '@libs/isAbsoluteUrl': { isUrlAbsolute },
  '@libs/filterInputs': { FilterTypes },
  '@libs/defaultCover': {
    defaultCover: 'https://github.com/lnreader/lnreader-plugins/blob/master/public/static/coverNotAvailable.webp?raw=true',
  },
  '@libs/aes': { gcm },
  '@libs/utils': { utf8ToBytes, bytesToUtf8 },
};

export const requirePackage = name => packages[name];
