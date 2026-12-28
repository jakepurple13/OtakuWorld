// Builds the script that LnPluginRuntime runs before each plugin. Run `npm ci && npm run build` after a change.
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const path = relative => fileURLToPath(new URL(relative, import.meta.url));

await build({
  entryPoints: [path('src/index.js')],
  outfile: path('../src/jvmAndroidShared/resources/lnreader/runtime.js'),
  bundle: true,
  minify: true,
  format: 'iife',
  target: 'es2019',
  // QuickJS never runs native promise callbacks, so native async code would hang. Lower it to our Promise.
  supported: { 'async-await': false, 'async-generator': false, 'for-await': false },
  define: { global: 'globalThis' },
  charset: 'utf8',
  legalComments: 'eof',
  logLevel: 'info',
});
