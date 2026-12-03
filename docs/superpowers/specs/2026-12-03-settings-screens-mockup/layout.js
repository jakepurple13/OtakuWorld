{
const { ms, sw, bgp, chips, it, grp, hdr, phone, prop, plays, wait } = S;
const css = `<style>
.lpv{background:var(--s1);border-radius:28px;padding:10px;margin-bottom:12px;position:relative}
.lpv .dev{display:flex;justify-content:center;gap:6px;margin-bottom:8px}
.lpv .dev button{border:0;background:var(--s3);color:var(--on);border-radius:999px;height:28px;padding:0 12px;font-size:12px;cursor:pointer}
.lpv .dev button.on{background:var(--p);color:var(--op)}
.mini{margin:0 auto;background:var(--bg2);border-radius:18px;height:230px;position:relative;overflow:hidden;border:3px solid var(--s3);transition:width calc(.45s*var(--slow)) cubic-bezier(.2,.9,.3,1)}
.mini .panes{position:absolute;inset:8px 8px 52px;display:flex;gap:6px}
.mini .gridv{flex:1;display:grid;gap:5px;align-content:start;transition:all calc(.3s*var(--slow))}
.mini .gridv i{aspect-ratio:2/3;border-radius:5px;background:var(--pc);display:block;animation:pop calc(.35s*var(--slow)) cubic-bezier(.34,1.5,.64,1) backwards}
.mini .gridv i:nth-child(3n+2){background:var(--sc)}
.mini .gridv i:nth-child(4n+3){background:var(--s3)}
@keyframes pop{from{transform:scale(.6);opacity:0}}
.mini .detail{width:0;border-radius:8px;background:var(--s2);transition:width calc(.4s*var(--slow)) cubic-bezier(.2,.9,.3,1);overflow:hidden}
.mini .detail.on{width:45%}
.mini .nav{position:absolute;left:0;right:0;bottom:0;height:46px;background:var(--s2);display:flex;align-items:center;justify-content:space-around;transition:all calc(.4s*var(--slow)) cubic-bezier(.34,1.3,.64,1)}
.mini .nav.fl{left:18%;right:18%;bottom:8px;height:40px;border-radius:20px;background:var(--s3);box-shadow:0 4px 12px #0003}
.mini .nav .ms{font-size:18px;color:var(--onv)}
.mini .nav .mid{width:38px;height:28px;border-radius:14px;background:var(--pc);display:grid;place-items:center;transition:all calc(.3s*var(--slow))}
.mini .nav .mid .ms{color:var(--opc)}
.mini .nav .mid.multi{width:64px;display:flex;justify-content:space-around}
.hot{position:absolute;border:2px dashed var(--p);border-radius:12px;cursor:pointer;animation:hp calc(1.6s*var(--slow)) infinite}
.hot span{position:absolute;top:-11px;left:8px;background:var(--p);color:var(--op);font-size:10.5px;font-weight:600;border-radius:999px;padding:1px 7px;white-space:nowrap}
@keyframes hp{50%{border-color:transparent}}
.gt{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px}
.gtile{border:0;background:var(--s3);color:var(--on);border-radius:18px;padding:8px;cursor:pointer;font-size:12px;text-align:center;transition:all calc(.25s*var(--slow))}
.gtile.sel{background:var(--pc);color:var(--opc);outline:2px solid var(--p)}
.gtile .g{display:grid;gap:2px;height:44px;margin-bottom:5px;align-content:start}
.gtile .g i{background:currentColor;opacity:.35;border-radius:2px;height:13px}
.navt{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}
.navt .gtile i{display:block;height:34px;border-radius:8px;background:var(--bg2);position:relative;margin-bottom:5px}
.navt .gtile i::after{content:'';position:absolute;background:currentColor;opacity:.45}
.navt .gtile[data-v=dock] i::after{left:0;right:0;bottom:0;height:9px;border-radius:0 0 8px 8px}
.navt .gtile[data-v=float] i::after{left:25%;right:25%;bottom:4px;height:8px;border-radius:5px}
.mtool{display:flex;justify-content:center;align-items:center;gap:6px;background:var(--p);color:var(--op);border-radius:999px;padding:6px;margin:10px auto 2px;width:max-content}
.mtool button{border:0;background:transparent;color:var(--op);width:40px;height:40px;border-radius:50%;cursor:pointer;display:grid;place-items:center}
.mtool .c{background:var(--op);color:var(--p);width:56px;border-radius:20px}
.ss{display:flex;gap:8px;overflow-x:auto;padding-bottom:4px;scrollbar-width:none}
.ss button{flex:none;width:92px;border:0;background:var(--s3);color:var(--on);border-radius:16px;padding:6px;font-size:11.5px;cursor:pointer}
.ss button.sel{background:var(--pc);color:var(--opc);outline:2px solid var(--p)}
.ss i{display:block;height:50px;border-radius:10px;background:#111;margin-bottom:4px;position:relative;overflow:hidden}
.ss i::before{content:'';position:absolute;inset:10px 22px;border-radius:4px;background:linear-gradient(135deg,var(--p),var(--sc))}
</style>`;
const MID = { All: 'apps', Notifications: 'notifications', Lists: 'list', Favorites: 'favorite', Search: 'search', Multiple: 'unfold_less' };
const midOpts = Object.keys(MID).map(k => [k, k === 'All' ? 'All' : k, MID[k]]);
const cols = (g, tab) => tab ? { FullAdaptive: 8, Adaptive: 6, Fixed: 5 }[g] : { FullAdaptive: 4, Adaptive: 3, Fixed: 3 }[g];
const preview = (st, hot) => `<div class="lpv" data-pv>${hot ? '' : `<div class="dev"><button data-dev="phone" class="${st.tab ? '' : 'on'}">Phone</button><button data-dev="tab" class="${st.tab ? 'on' : ''}">Tablet</button></div>`}
  <div class="mini" style="width:${st.tab ? 100 : 46}%"><div class="panes"><div class="gridv" style="grid-template-columns:repeat(${cols(st.grid, st.tab)},1fr)">${'<i></i>'.repeat(cols(st.grid, st.tab) * 3)}</div><div class="detail${st.tab && st.ld ? ' on' : ''}"></div></div>
  <div class="nav${st.fl ? ' fl' : ''}">${ms('schedule')}${ms('favorite')}<span class="mid${st.mid === 'Multiple' ? ' multi' : ''}">${st.mid === 'Multiple' ? ms(MID[st.ms]) + ms(MID[st.me]) : ms(MID[st.mid])}</span>${ms('notifications')}${ms('settings')}</div>
  ${hot ? `<div class="hot" style="inset:6px 6px 52px"><span>Grid</span></div><div class="hot" style="left:4px;right:4px;bottom:2px;height:48px" data-h="nav"><span>Navigation</span></div>` : ''}</div></div>`;
const gridTiles = sel => `<div class="gt" data-grid>${[['FullAdaptive', 'Full adaptive', 4], ['Adaptive', 'Adaptive', 3], ['Fixed', 'Fixed', 3]].map(([v, l, n]) => `<button class="gtile${v === sel ? ' sel' : ''}" data-v="${v}"><div class="g" style="grid-template-columns:repeat(${n},1fr)">${'<i></i>'.repeat(n * 2)}</div>${l}</button>`).join('')}</div>`;
const gridSub = { FullAdaptive: 'As many columns as fit. Covers keep their size.', Adaptive: 'Columns adjust, covers can grow.', Fixed: '3 on phones, 5 on medium, 6 on large screens.' };
const multi = st => `<div class="expand${st.mid === 'Multiple' ? ' on' : ''}" data-mx><div><div class="sub" style="text-align:center;font-size:12px;color:var(--onv);margin-top:8px">Tap a side to change it</div><div class="mtool"><button data-side="ms">${ms(MID[st.ms])}</button><button class="c">${ms('unfold_less')}</button><button data-side="me">${ms(MID[st.me])}</button></div></div></div>`;
const screensaver = () => `${hdr('Screensaver')}<div class="ss">${['Dashboard', 'Cover carousel', 'History feed', 'Stats', 'List rotation'].map((v, i) => `<button class="${i === 1 ? 'sel' : ''}"><i></i>${v}</button>`).join('')}</div>`;
const st0 = () => ({ grid: 'Adaptive', tab: false, ld: true, fl: true, mid: 'All', ms: 'Favorites', me: 'Search' });
const st = { A: st0(), B: st0(), C: st0(), D: st0() };

const bodyA = () => `<div style="position:sticky;top:-4px;z-index:2;background:var(--bg2);padding-top:4px">${preview(st.A)}</div>
  ${hdr('Library grid')}<div class="card">${gridTiles(st.A.grid)}<div class="st" data-gs style="margin-top:8px;font-size:13px;color:var(--onv)">${gridSub[st.A.grid]}</div></div>
  ${grp(it({ i: 'vertical_split', t: 'List detail pane', s: 'Lists open beside the list on wide screens', tr: sw(st.A.ld, 'data-k="ld"') }))}
  ${hdr('Navigation bar')}${grp(it({ i: 'navigation', t: 'Floating navigation', tr: sw(st.A.fl, 'data-k="fl"') }), `<div class="it" style="flex-direction:column;align-items:stretch;cursor:default"><div class="tt" style="margin-bottom:8px">Middle button</div>${chips(midOpts, st.A.mid, 'data-mid')}${multi(st.A)}</div>`)}
  ${screensaver()}`;
const bodyB = () => `<div class="sub" style="font-size:13px;color:var(--onv);margin:0 4px 8px">Tap a part of the app to change it</div>${preview(st.B, true)}
  ${grp(it({ i: 'vertical_split', t: 'List detail pane', s: 'Tablets and desktop', tr: sw(st.B.ld, 'data-k="ld"') }), it({ i: 'bedtime', t: 'Screensaver', s: 'Cover carousel', tr: ms('chevron_right') }))}`;
const sheetB = () => `<div class="scrim" data-scrim></div><div class="sheet" data-sheet><div class="grab"></div><div data-sc></div></div>`;
const bodyD = () => `<div style="position:sticky;top:-4px;z-index:2;background:var(--bg2);padding-top:4px">${preview(st.D)}</div>
  ${hdr('Library grid')}<div class="card">${gridTiles(st.D.grid)}<div class="st" data-gs style="margin-top:8px;font-size:13px;color:var(--onv)">${gridSub[st.D.grid]}</div></div>
  ${grp(it({ i: 'vertical_split', t: 'List detail pane', s: 'Lists open beside the list on wide screens', tr: sw(st.D.ld, 'data-k="ld"') }))}
  ${hdr('Navigation bar')}<div class="card"><div class="navt" data-nav>${[['float', 'Floating'], ['dock', 'Docked']].map(([v, l]) => `<button class="gtile${v === 'float' ? ' sel' : ''}" data-v="${v}"><i></i>${l}</button>`).join('')}</div>
  <div class="tt" style="margin:14px 2px 8px">Middle button</div>${chips(midOpts, st.D.mid, 'data-mid')}${multi(st.D)}</div>${screensaver()}`;

const bodyC = () => `${hdr('Library grid')}<div class="card">${gridTiles(st.C.grid)}</div>
  ${grp(it({ i: 'vertical_split', t: 'List detail pane', s: 'Tablets and desktop', tr: sw(true) }))}
  ${hdr('Navigation bar')}<div class="card"><div class="navt" data-nav>${[['float', 'Floating'], ['dock', 'Docked']].map(([v, l]) => `<button class="gtile${v === 'float' ? ' sel' : ''}" data-v="${v}"><i></i>${l}</button>`).join('')}</div>
  <div class="tt" style="margin:14px 2px 8px">Middle button</div>${chips(midOpts, 'All', 'data-mid')}${multi(st.C)}</div>${screensaver()}`;

function wireP(ph, s, re) {
  const upd = () => { const pv = ph.querySelector('[data-pv]'); pv.outerHTML = preview(s, ph.id === 'layB'); };
  ph.addEventListener('click', e => {
    const d = e.target.closest('[data-dev]'); if (d) { s.tab = d.dataset.dev === 'tab'; upd(); }
    const side = e.target.closest('[data-side]');
    if (side) { const o = Object.keys(MID).filter(k => k !== 'Multiple'); s[side.dataset.side] = o[(o.indexOf(s[side.dataset.side]) + 1) % o.length]; side.innerHTML = ms(MID[s[side.dataset.side]]); upd(); }
  });
  ph.addEventListener('pick', e => {
    const g = e.target;
    if (g.matches('[data-grid]')) { s.grid = e.detail; const gs = ph.querySelector('[data-gs]'); if (gs) gs.textContent = gridSub[s.grid]; }
    if (g.matches('[data-mid]')) { s.mid = e.detail; g.parentElement.querySelector('[data-mx]')?.classList.toggle('on', s.mid === 'Multiple'); }
    if (g.matches('[data-nav]')) s.fl = e.detail === 'float';
    upd(); re?.();
  });
  ph.addEventListener('flip', e => { const k = e.target.dataset.k; if (k) { s[k] = e.detail; upd(); } });
}
// gtile groups behave like chips
document.addEventListener('click', e => {
  const b = e.target.closest('.gt .gtile, .navt .gtile'); if (!b) return;
  b.parentElement.querySelectorAll('.gtile').forEach(x => x.classList.toggle('sel', x === b));
  b.parentElement.dispatchEvent(new CustomEvent('pick', { bubbles: true, detail: b.dataset.v }));
});

S.screens.push({
  id: 'layout', tab: 'Layout',
  html: css + `<div class="intro"><div><h2>Layout</h2><p>Today: a Grid Type row that opens a dialog with a long text summary, a list-detail switch, a floating-nav switch, and the middle-button picker with a toolbar that only appears for Multiple. None of it shows what the app will look like.</p><p>Every proposal draws the choice. Try the phone/tablet toggle: grid columns and the detail pane only differ on wide screens.</p></div>
    <div class="today"><b>Settings kept</b><ul><li>Grid type: Full adaptive, Adaptive, Fixed</li><li>Show list detail pane for lists</li><li>Floating navigation</li><li>Middle button: All, Notifications, Lists, Favorites, Search, Multiple (+ start/end)</li><li>Android: screensaver type</li></ul></div></div>
    <div class="props">${[
      prop({ k: 'A', name: 'Live preview', pitch: 'A pinned mini app at the top redraws as you change things. Grid type is three drawn tiles, the middle button is icon chips.', html: phone({ id: 'layA', title: 'Layout', body: bodyA() }),
        mo: [{ t: 'Covers pop in when the column count changes; nav bar morphs docked ↔ floating', api: 'LazyVerticalGrid items with Modifier.animateItem(); nav uses animateDpAsState on padding + corner, spring(0.7f)', play: 'layA' },
          { t: 'Multiple toolbar unfolds under the chips', api: 'AnimatedVisibility(expandVertically) around HorizontalFloatingToolbar' }],
        notes: ['Preview is a static composable, not the real nav host', 'Column counts in the mock are illustrative', 'Screensaver row moves here as thumbnails (Android only)'] }),
      prop({ k: 'B', name: 'Tap to edit', pitch: 'The preview is the menu. Tap the grid or the nav bar and a sheet comes up with just those options.', html: phone({ id: 'layB', title: 'Layout', body: bodyB(), over: sheetB() }),
        mo: [{ t: 'Hotspots pulse; sheet springs up; preview updates live above the scrim', api: 'ModalBottomSheet(sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)); InfiniteTransition alpha on hotspots', play: 'layB' }],
        notes: ['Few rows on screen, discoverable by tapping', 'Hotspots need labels for TalkBack', 'Less obvious on desktop (hover outlines instead of pulse)'] }),
      prop({ k: 'D', name: 'A + C navigation', rec: 'Chosen', pitch: 'A\'s pinned live preview and grid tiles, with C\'s Floating / Docked picture tiles and middle-button chips for the navigation bar.', html: phone({ id: 'layD', title: 'Layout', body: bodyD() }),
        mo: [{ t: 'Docked/Floating morphs the preview\'s nav bar; Multiple unfolds the start/end toolbar', api: 'animateDpAsState padding + corner, spring(0.7f); AnimatedVisibility(expandVertically)', play: 'layD' }],
        notes: ['Floating switch becomes two tiles (same boolean)', 'Middle button: chips; Multiple shows the toolbar, tap a side to change it'] }),
      prop({ k: 'C', name: 'Picture tiles', pitch: 'No preview, just make every option a little picture. Smallest change from today; dialogs go away.', html: phone({ id: 'layC', title: 'Layout', body: bodyC() }),
        mo: [{ t: 'Selected tile gains outline and container color', api: 'animateColorAsState + Modifier.border with animated width' }],
        notes: ['Floating switch becomes Floating / Docked tiles', 'Cheapest to build'] }),
    ].join('')}</div>`,
  init(root) {
    const A = root.querySelector('#layA'), B = root.querySelector('#layB'), C = root.querySelector('#layC');
    wireP(A, st.A); wireP(C, st.C);
    const Dp = root.querySelector('#layD'); wireP(Dp, st.D);
    plays.layD = async () => { Dp.querySelector('[data-nav] [data-v=dock]').click(); await wait(900); Dp.querySelector('[data-nav] [data-v=float]').click(); await wait(900); Dp.querySelector('[data-mid] [data-v=Multiple]').click(); await wait(1200); Dp.querySelector('[data-mid] [data-v=All]').click(); };
    const sheet = B.querySelector('[data-sheet]'), scrim = B.querySelector('[data-scrim]'), sc = B.querySelector('[data-sc]');
    const close = () => { sheet.classList.remove('on'); scrim.classList.remove('on'); };
    scrim.onclick = close;
    const openS = which => {
      sc.innerHTML = which === 'nav'
        ? `<div style="font-size:18px;margin-bottom:12px">Navigation bar</div><div class="navt" data-nav>${[['float', 'Floating'], ['dock', 'Docked']].map(([v, l]) => `<button class="gtile${(v === 'float') === st.B.fl ? ' sel' : ''}" data-v="${v}"><i></i>${l}</button>`).join('')}</div><div class="tt" style="margin:14px 2px 8px">Middle button</div>${chips(midOpts, st.B.mid, 'data-mid')}${multi(st.B)}`
        : `<div style="font-size:18px;margin-bottom:12px">Library grid</div>${gridTiles(st.B.grid)}<div data-gs style="margin-top:8px;font-size:13px;color:var(--onv)">${gridSub[st.B.grid]}</div><div style="display:flex;gap:6px;margin-top:12px" ><button data-dev="phone" class="btn ton" style="height:32px">Phone</button><button data-dev="tab" class="btn ton" style="height:32px">Tablet</button></div>`;
      sheet.classList.add('on'); scrim.classList.add('on');
    };
    B.addEventListener('click', e => { const h = e.target.closest('.hot'); if (h) openS(h.dataset.h); });
    wireP(B, st.B);
    plays.layA = async () => { for (const v of ['FullAdaptive', 'Fixed', 'Adaptive']) { A.querySelector(`[data-grid] [data-v=${v}]`).click(); await wait(700); } A.querySelector('[data-k=fl]').click(); await wait(900); A.querySelector('[data-k=fl]').click(); };
    plays.layB = async () => { openS('nav'); await wait(900); sc.querySelector('[data-nav] [data-v=dock]').click(); await wait(800); sc.querySelector('[data-mid] [data-v=Search]').click(); await wait(900); close(); };
  },
});
}
