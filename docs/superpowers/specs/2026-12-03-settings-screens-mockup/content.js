{
const { ms, sw, bgp, it, grp, hdr, phone, prop, plays, wait, dur } = S;
const css = `<style>
.swp{position:relative;border-radius:16px;overflow:hidden;margin-bottom:10px;touch-action:pan-y;user-select:none}
.swp .bg{position:absolute;inset:0;display:flex;align-items:center;padding:0 18px;gap:8px;font-weight:600;font-size:13px;opacity:0}
.swp .bg.l{background:var(--pc);color:var(--opc)}
.swp .bg.r{background:var(--sc);color:var(--osc);justify-content:flex-end}
.swp .row{position:relative;background:var(--s3);padding:12px 14px;display:flex;align-items:center;gap:12px;cursor:grab}
.swp .row .n{font-size:15px}
.swp .row .d{font-size:12px;color:var(--onv)}
.swlbl{display:flex;align-items:center;gap:6px;font-size:13px;color:var(--onv);margin:10px 2px 6px}
.swlbl .ms{font-size:18px}
.big{font-size:40px;line-height:1;font-weight:500;color:var(--p);font-variant-numeric:tabular-nums}
.pstyles{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px;margin-bottom:12px}
.pst{border:0;background:var(--s3);border-radius:16px;padding:8px 6px 6px;cursor:pointer;color:var(--on);font-size:12px;transition:all calc(.25s*var(--slow))}
.pst.sel{background:var(--pc);color:var(--opc);outline:2px solid var(--p)}
.pst i{display:block;height:46px;border-radius:8px;background:#111;position:relative;margin-bottom:5px;overflow:hidden}
.pst i::before,.pst i::after{content:'';position:absolute;background:#fff8;border-radius:3px}
.pst[data-v=Classic] i::before{left:4px;right:4px;bottom:4px;height:4px}
.pst[data-v=Floating] i::before{left:10px;right:10px;bottom:5px;height:9px;border-radius:6px;background:#fff5}
.pst[data-v=Theater] i{background:linear-gradient(#000 22%,#333 22% 78%,#000 78%)}
.pst[data-v=Theater] i::before{left:4px;right:4px;bottom:3px;height:3px}
.tabsb{position:sticky;top:-4px;z-index:2;background:var(--bg2);padding:4px 0 10px;margin:0 -2px}
.pane{animation:pin calc(.32s*var(--slow)) cubic-bezier(.2,.9,.3,1)}
.pane.rev{animation-name:pinr}
@keyframes pin{from{transform:translateX(30%);opacity:0}}
@keyframes pinr{from{transform:translateX(-30%);opacity:0}}
.tiles{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}
.tile{background:var(--s2);border-radius:24px;padding:14px;min-height:112px;display:flex;flex-direction:column;gap:6px;cursor:pointer;border:0;text-align:left;color:var(--on)}
.tile .ms{width:40px;height:40px;border-radius:14px;background:var(--pc);color:var(--opc);display:grid;place-items:center;font-size:22px}
.tile b{font-weight:500;font-size:15px}
.tile span.v{font-size:12.5px;color:var(--onv)}
.tile.wide{grid-column:1/-1;min-height:0;flex-direction:row;align-items:center}
.xpanel{position:absolute;z-index:4;background:var(--s2);border-radius:24px;overflow:hidden;color:var(--on)}
.xpanel .xin{padding:14px;opacity:0;transition:opacity calc(.2s*var(--slow)) calc(.18s*var(--slow))}
.xpanel.full .xin{opacity:1}
.xpanel .xh{display:flex;align-items:center;gap:10px;margin-bottom:10px;font-size:18px}
.txtprev{background:var(--s3);border-radius:16px;padding:12px;font-family:Georgia,serif;line-height:1.5;margin-bottom:8px;transition:font-size calc(.2s*var(--slow))}
.wcard{display:flex;gap:12px;align-items:center;background:var(--pc);color:var(--opc);border-radius:20px;padding:12px 14px;margin-bottom:12px}
.wcard .ms{color:var(--opc)}
</style>`;

const W = { manga: ['MangaWorld', 'Chapter', 'Read', 'Mark read', 'Share chapter'], anime: ['AnimeWorld', 'Episode', 'Watch', 'Mark watched', 'Share episode'], novel: ['NovelWorld', 'Chapter', 'Read', 'Mark read', 'Share chapter'] };
let app = 'manga';
const swipeOpts = () => [['Nothing', 'Nothing'], ['MarkAsRead', W[app][3]], ['Read', W[app][2]]];
const swipe = () => `<div class="swp" data-swp><div class="bg l"></div><div class="bg r"></div>
  <div class="row">${ms('drag_indicator')}<div style="flex:1"><div class="n">${W[app][1]} 112 · The Long Night</div><div class="d">Today · drag me</div></div>${ms('download')}</div></div>`;
const swipeCtl = () => `<div class="swlbl">${ms('swipe_right')}Swipe right</div>${bgp(swipeOpts(), 'MarkAsRead', 'data-sw="se"')}
  <div class="swlbl">${ms('swipe_left')}Swipe left</div>${bgp(swipeOpts(), 'Nothing', 'data-sw="es"')}`;
const chapters = () => `<div class="card">${swipe()}${swipeCtl()}</div>`;
const dl = () => app === 'novel' ? grp(it({ i: 'share', t: W[app][4], s: 'Show a share button on each chapter', tr: sw(true) })) :
  grp(it({ i: 'share', t: W[app][4], s: `Show a share button on each ${W[app][1].toLowerCase()}`, tr: sw(true) }),
    it({ i: 'download', t: 'Show download button', tr: sw(true, 'data-dl'), c: '' }),
    `<div class="expand on" data-dlx><div><div class="it" style="flex-direction:column;align-items:stretch;gap:8px;cursor:default"><div class="st">When downloading</div>${bgp([['keep', 'Keep unread'], ['mark', W[app][3]]], 'keep')}</div></div></div>`);
const history = () => `<div class="card"><div style="display:flex;align-items:flex-end;gap:10px;margin-bottom:6px"><div class="big" data-hv>50</div><div style="padding-bottom:4px;color:var(--onv)">items kept in history</div></div>
  <input class="rng" type="range" min="-1" max="100" value="50" data-hist><div style="display:flex;justify-content:space-between;font-size:12px;color:var(--onv)"><span>No limit</span><span>Default 50</span><span>100</span></div></div>`;
const player = () => `<div class="pstyles">${['Classic', 'Floating', 'Theater'].map(v => `<button class="pst${v === 'Floating' ? ' sel' : ''}" data-v="${v}"><i></i>${v}</button>`).join('')}</div>
  ${grp(`<div class="it" style="flex-direction:column;align-items:stretch;gap:8px;cursor:default"><div style="display:flex;gap:14px;align-items:center">${ms('auto_awesome')}<div class="tt">Upscaling</div></div>${bgp(['Off', 'FSR', 'Anime4K'], 'FSR')}</div>`,
    it({ i: 'subtitles', t: 'Subtitles', s: 'Size, color, background', tr: ms('chevron_right') }),
    it({ i: 'blur_on', t: 'Blur player controls', s: 'Uses your blur kind', tr: sw(true) }),
    it({ i: 'personal_video', t: 'Use the new video player', tr: sw(true) }),
    it({ i: 'security', t: 'Ignore SSL', s: 'Only for sources with broken certificates', tr: sw(false) }))}`;
const extras = () => app === 'anime' ? grp(it({ i: 'cast', t: 'Cast', s: 'Living room TV · not connected', tr: ms('chevron_right') }), it({ i: 'folder', t: 'Download folder', s: '/storage/emulated/0/Movies/AnimeWorld/', tr: ms('chevron_right') }))
  : app === 'novel' ? `<div class="card"><div class="txtprev" data-tp style="font-size:16px">The rain had not stopped for three days when the letter arrived.</div><div style="display:flex;align-items:center;gap:10px">${ms('text_decrease')}<input class="rng" type="range" min="12" max="26" value="16" data-ts>${ms('text_increase')}</div></div>` : '';
const widget = () => `<div class="wcard">${ms('widgets', 1)}<div style="flex:1;font-size:13px">See saved notifications on your home screen</div><button class="btn" style="height:34px;padding:0 12px">Add</button></div>`;
const extraName = () => app === 'anime' ? 'Casting & files' : app === 'novel' ? 'Text size' : '';

const bodyA = () => `${hdr(`${W[app][1]} list`)}${chapters()}${dl()}
  ${app === 'anime' ? hdr('Player') + player() : ''}
  ${hdr('History')}${history()}
  ${extraName() ? hdr(extraName()) + extras() : ''}${widget()}`;
const tabsFor = () => app === 'anime' ? [['ch', 'Episodes'], ['pl', 'Player'], ['hi', 'History']] : app === 'novel' ? [['ch', 'Chapters'], ['tx', 'Text'], ['hi', 'History']] : [['ch', 'Chapters'], ['hi', 'History']];
const paneB = t => t === 'ch' ? chapters() + dl() : t === 'pl' ? player() + hdr('Casting & files') + extras() : t === 'tx' ? extras() : history() + widget();
const bodyB = () => `<div class="tabsb">${bgp(tabsFor(), 'ch', 'data-tabs')}</div><div class="pane" data-pane>${paneB('ch')}</div>`;
const tilesC = () => {
  const t = [['swipe', 'Swipes', `Right: ${W[app][3].toLowerCase()} · Left: nothing`, 'sw'], ...(app !== 'novel' ? [['download', 'Downloads', 'Button on · keep unread', 'dl']] : [['share', 'Sharing', 'Share button on', 'dl']]),
    ['history', 'History', 'Keep 50 items', 'hi'], ...(app === 'anime' ? [['smart_display', 'Player', 'Floating · FSR', 'pl'], ['cast', 'Casting & files', 'Not connected', 'ex']] : app === 'novel' ? [['format_size', 'Text size', '16 sp', 'ex']] : [])];
  return `<div class="tiles">${t.map(([i, n, v, k], x) => `<button class="tile${t.length % 2 && x === t.length - 1 ? ' wide' : ''}" data-x="${k}"><span class="ms">${i}</span><div><b>${n}</b><br><span class="v">${v}</span></div></button>`).join('')}</div><div style="height:12px"></div>${widget()}`;
};
const paneC = k => k === 'sw' ? chapters() : k === 'dl' ? dl() : k === 'hi' ? history() : k === 'pl' ? player() : extras();

const props = () => [
  prop({ k: 'A', name: 'One page, grouped', rec: 'Chosen', pitch: 'Details and Player screens go away. Everything sits on one scroll under plain headers, and the swipe settings get a row you can actually swipe.', html: phone({ id: 'crA', title: 'Content & Reading', body: bodyA() }),
    mo: [{ t: 'Swipe demo: row follows your finger, action color fades in, springs back on release', api: 'SwipeToDismissBox (same as chapter list) with confirmValueChange = false; animateColorAsState on progress', play: 'crA' },
      { t: '"When downloading" folds away with the download switch', api: 'AnimatedVisibility(expandVertically + fadeIn) — replaces the current hard if' }],
    notes: ['Player section only exists in AnimeWorld (via <code>contentReadingSettings</code>); MangaWorld and NovelWorld drop the Player row and the <code>OtherSettings</code> screen', 'Ignore SSL moves to the bottom of Player with a warning subline', 'Widget card stays for Android only'] }),
  prop({ k: 'B', name: 'Tabs', pitch: 'Same contents, split by a sticky connected button group. Short pages, no long scroll. Tabs change per app.', html: phone({ id: 'crB', title: 'Content & Reading', body: bodyB() }),
    mo: [{ t: 'Pane slides in from the side you tapped toward', api: 'AnimatedContent with slideInHorizontally { ±it/3 } + fadeIn, direction from index compare', play: 'crB' },
      { t: 'Selected button morphs to full pill', api: 'ButtonGroup + ToggleButton (M3 Expressive shape morph)' }],
    notes: ['MangaWorld: Chapters · History. AnimeWorld adds Player. NovelWorld adds Text', 'Desktop: tabs become a left rail inside the pane'] }),
  prop({ k: 'C', name: 'Summary tiles', pitch: 'A grid of tiles that each show the current value. Tap one and it grows into its settings card, then shrinks back.', html: phone({ id: 'crC', title: 'Content & Reading', body: tilesC() }),
    mo: [{ t: 'Tile grows into a full card (container transform), back shrinks it into place', api: 'SharedTransitionLayout + sharedBounds(rememberSharedContentState("tile-$key")), content fades after bounds', play: 'crC' }],
    notes: ['Values on tiles read straight from DataStore', 'Most fun, but one extra tap per change', 'Back gesture uses predictive back to scrub the shrink'] }),
].join('');

function wire(root) {
  root.querySelectorAll('[data-swp]').forEach(sp => {
    const row = sp.querySelector('.row'), l = sp.querySelector('.bg.l'), r = sp.querySelector('.bg.r');
    const ph = sp.closest('.phone');
    const act = side => ph.querySelector(`[data-sw=${side}] .sel`)?.dataset.v || 'Nothing';
    const lab = { MarkAsRead: ['done_all', W[app][3]], Read: [app === 'anime' ? 'play_arrow' : 'menu_book', W[app][2]] };
    const show = x => {
      const a = act(x > 0 ? 'se' : 'es'), el = x > 0 ? l : r, other = x > 0 ? r : l;
      other.style.opacity = 0;
      if (a === 'Nothing') { el.style.opacity = 0; return x * .15; }
      el.innerHTML = x > 0 ? `${ms(lab[a][0])}${lab[a][1]}` : `${lab[a][1]}${ms(lab[a][0])}`;
      el.style.opacity = Math.min(1, Math.abs(x) / 80); return x;
    };
    let sx = null;
    row.onpointerdown = e => { sx = e.clientX; row.setPointerCapture(e.pointerId); row.style.transition = 'none'; };
    row.onpointermove = e => { if (sx == null) return; const x = e.clientX - sx; row.style.transform = `translateX(${show(x)}px)`; };
    row.onpointerup = row.onpointercancel = () => { sx = null; row.style.transition = `transform ${dur(400)}ms cubic-bezier(.34,1.5,.64,1)`; row.style.transform = ''; l.style.opacity = r.style.opacity = 0; };
    sp.demo = async () => {
      for (const x of [140, -140]) { row.style.transition = `transform ${dur(450)}ms cubic-bezier(.2,.9,.3,1)`; row.style.transform = `translateX(${show(x)}px)`; await wait(800); row.style.transition = `transform ${dur(400)}ms cubic-bezier(.34,1.5,.64,1)`; row.style.transform = ''; l.style.opacity = r.style.opacity = 0; await wait(500); }
    };
  });
  root.querySelectorAll('[data-hist]').forEach(h => h.oninput = () => { h.closest('.card').querySelector('[data-hv]').textContent = h.value == -1 ? '∞' : h.value; });
  root.querySelectorAll('[data-ts]').forEach(h => h.oninput = () => { h.closest('.card').querySelector('[data-tp]').style.fontSize = h.value + 'px'; });
  root.querySelectorAll('.pstyles').forEach(g => g.onclick = e => { const b = e.target.closest('.pst'); if (!b) return; g.querySelectorAll('.pst').forEach(x => x.classList.toggle('sel', x === b)); });
}

function init(root) {
  const host = root.querySelector('[data-crprops]');
  const render = () => { host.innerHTML = props(); host.querySelectorAll('.scr-in').forEach(el => S.apply(el, S.scheme('Blue', false))); wire(host); setup(host); };
  root.querySelector('[data-apps]').addEventListener('click', e => {
    const b = e.target.closest('button'); if (!b) return; app = b.dataset.app;
    root.querySelectorAll('[data-apps] button').forEach(x => x.classList.toggle('on', x === b)); render();
  });
  render();
}
function setup(host) {
  if (!host.dataset.w) { host.dataset.w = 1; host.addEventListener('flip', e => { if (e.target.matches('[data-dl]')) e.target.closest('.grp').querySelector('[data-dlx]').classList.toggle('on', e.detail); }); }
  plays.crA = () => host.querySelector('#crA [data-swp]').demo();
  // B tabs
  const B = host.querySelector('#crB'); let cur = 0;
  B.querySelector('[data-tabs]').addEventListener('pick', e => {
    const keys = tabsFor().map(t => t[0]), ni = keys.indexOf(e.detail), p = B.querySelector('[data-pane]');
    p.className = 'pane' + (ni < cur ? ' rev' : ''); void p.offsetWidth; p.innerHTML = paneB(e.detail); cur = ni; wire(p);
  });
  plays.crB = async () => { for (const b of B.querySelectorAll('[data-tabs] button')) { b.click(); await wait(900); } B.querySelector('[data-tabs] button').click(); };
  // C container transform
  const C = host.querySelector('#crC'), body = C.querySelector('.body');
  const open = async tile => {
    const br = body.getBoundingClientRect(), tr = tile.getBoundingClientRect(), k = tile.dataset.x;
    const p = document.createElement('div'); p.className = 'xpanel';
    const top = tr.top - br.top + body.scrollTop, left = tr.left - br.left;
    Object.assign(p.style, { top: top + 'px', left: left + 'px', width: tr.width + 'px', height: tr.height + 'px' });
    p.innerHTML = `<div class="xin"><div class="xh"><button class="ib" data-close>${ms('arrow_back')}</button>${tile.querySelector('b').textContent}</div>${paneC(k)}</div>`;
    body.appendChild(p); wire(p);
    await new Promise(r => requestAnimationFrame(r));
    const h = Math.max(body.clientHeight - 20, p.querySelector('.xin').scrollHeight);
    p.style.transition = `all ${dur(420)}ms cubic-bezier(.2,.9,.25,1)`;
    Object.assign(p.style, { top: body.scrollTop + 'px', left: '6px', width: (body.clientWidth - 12) + 'px', height: h + 'px', background: 'var(--s1)' });
    p.classList.add('full');
    p.querySelector('[data-close]').onclick = async () => { p.classList.remove('full'); Object.assign(p.style, { top: top + 'px', left: left + 'px', width: tr.width + 'px', height: tr.height + 'px', background: 'var(--s2)' }); await wait(430); p.remove(); };
    return p;
  };
  C.querySelectorAll('.tile').forEach(t => t.onclick = () => open(t));
  plays.crC = async () => { const p = await open(C.querySelector('.tile')); await wait(1500); p.querySelector('[data-close]').click(); };
}

S.screens.push({
  id: 'content', tab: 'Content & Reading',
  html: css + `<div class="intro"><div><h2>Content & Reading (with Details and Player merged in)</h2><p>Today: Content & Reading is two link rows (Details, Player), a History slider, and whatever each app injects. Details is two swipe pickers in dialogs plus three toggles. Player only means anything in AnimeWorld, yet the row shows in every app.</p><p>All three proposals merge Details into this screen. Player settings join it in AnimeWorld only; MangaWorld and NovelWorld lose the Player row and the screen. Switch app to see each version.</p></div>
    <div class="today"><b>Settings kept</b><ul><li>Swipe right / swipe left: Nothing, Mark read, Read</li><li>Share chapter, Show download button, When downloading</li><li>History limit (-1 = no limit … 100)</li><li>Anime: player style, upscaling, subtitles, new player, blur controls, ignore SSL, cast, folder</li><li>Novel: text size. Android: widget card</li></ul></div></div>
    <div class="appsw" data-apps><span>App</span><button data-app="manga" class="on">MangaWorld</button><button data-app="anime">AnimeWorld</button><button data-app="novel">NovelWorld</button></div>
    <div class="props" data-crprops></div>`,
  init,
});
}
