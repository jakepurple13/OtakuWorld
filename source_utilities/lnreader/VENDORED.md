# Bundled JavaScript

`src/jvmAndroidShared/resources/lnreader/runtime.js` is generated from `runtime-js` and committed, so Gradle and
CI need no Node. Never edit it by hand. After a change in `runtime-js`, rebuild it and commit both:

```bash
cd source_utilities/lnreader/runtime-js
npm ci --ignore-scripts
npm run build
```

`LnPluginRuntime` evaluates it before each plugin. It holds the globals that Zipline's QuickJS lacks and the
modules that LNReader plugins `require`. QuickJS never runs native promise callbacks, so the bundle replaces
`Promise`, and `build.mjs` turns `async` syntax in libraries into code that uses that replacement. Zipline also
has no `eval` or `Function(…)`.

## LNReader

The `@libs/*` modules in `runtime-js/src/libs.js` and `runtime-js/src/storage.js` follow `src/plugins` of
[LNReader](https://github.com/lnreader/lnreader) 2.1.5, MIT, Copyright (c) 2021 Rajarshee Chatterjee.

No LNReader plugin is part of this repository. Tests download them (see `LnPluginFixture`).

## npm packages

Direct dependencies, pinned in `runtime-js/package.json`:

| Package | Version | License | Used for |
|---|---|---|---|
| `cheerio` | 1.0.0-rc.12 | MIT | `require('cheerio')`, same version as LNReader |
| `htmlparser2` | 12.0.0 | MIT | `require('htmlparser2')` |
| `dayjs` | 1.11.23 | MIT | `require('dayjs')` |
| `urlencode` | 2.0.0 | MIT | `require('urlencode')` |
| `@noble/ciphers` | 2.5.0 | MIT | `@libs/aes`, `@libs/utils` |
| `core-js` | 3.52.0 | MIT | `URL`, `URLSearchParams`, `Object.hasOwn`, `at` |
| `buffer` | 6.0.3 | MIT | `Buffer`, base64 and UTF-8 |
| `string_decoder` | 1.3.0 | MIT | needed by `iconv-lite` |
| `esbuild` | 0.28.2 | MIT | build only, not in the bundle |

Packages those bring into the bundle, pinned in `runtime-js/package-lock.json`:

| Package | Version | License |
|---|---|---|
| `base64-js` | 1.5.1 | MIT |
| `boolbase` | 1.0.0 | ISC |
| `cheerio-select` | 2.1.0 | BSD-2-Clause |
| `css-select` | 5.2.2 | BSD-2-Clause |
| `css-what` | 6.2.2 | BSD-2-Clause |
| `dom-serializer` | 2.0.0, 3.2.0 | MIT |
| `domelementtype` | 2.3.0, 3.0.0 | BSD-2-Clause |
| `domhandler` | 5.0.3, 6.0.1 | BSD-2-Clause |
| `domutils` | 3.2.2, 4.1.2 | BSD-2-Clause |
| `entities` | 4.5.0, 6.0.1, 8.1.0, 9.0.0 | BSD-2-Clause |
| `htmlparser2` | 8.0.2 | MIT |
| `iconv-lite` | 0.6.3 | MIT |
| `ieee754` | 1.2.1 | BSD-3-Clause |
| `nth-check` | 2.1.1 | BSD-2-Clause |
| `parse5` | 7.3.0 | MIT |
| `parse5-htmlparser2-tree-adapter` | 7.1.0 | MIT |
| `safe-buffer` | 5.2.1 | MIT |
| `safer-buffer` | 2.1.2 | MIT |
