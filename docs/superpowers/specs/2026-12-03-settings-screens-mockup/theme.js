{
const { ms, sw, bgp, chips, it, grp, hdr, phone, prop, plays, wait, dur, scheme, apply } = S;
const css = `<style>
.swr{display:flex;gap:10px;overflow-x:auto;padding:2px 2px 6px;scrollbar-width:none}
.swc{flex:none;width:54px;border:0;background:transparent;color:var(--on);font-size:11px;cursor:pointer;display:flex;flex-direction:column;align-items:center;gap:4px;padding:0}
.swc b{width:48px;height:48px;border-radius:50%;display:block;position:relative;overflow:hidden;transition:border-radius calc(.35s*var(--slow)) cubic-bezier(.34,1.4,.64,1),transform calc(.2s*var(--slow))}
.swc b::before{content:'';position:absolute;inset:0;background:conic-gradient(var(--a) 0 50%,var(--b) 0 75%,var(--c) 0)}
.swc.sel b{border-radius:16px;outline:3px solid var(--p);outline-offset:2px}
.swc.sel b::after{content:'check';font-family:'Material Symbols Rounded';position:absolute;inset:0;display:grid;place-items:center;color:#fff;font-size:22px;text-shadow:0 1px 3px #0008}
.swc:active b{transform:scale(.9)}
.cbs{display:flex;height:22px;border-radius:8px;overflow:hidden;margin-top:10px}
.cbs i{flex:1}
.dpv{border-radius:20px;overflow:hidden;margin-top:12px;display:flex;gap:12px;padding:12px;align-items:center;transition:background calc(.4s*var(--slow))}
.dpv .cov{width:62px;height:90px;border-radius:10px;flex:none;background:linear-gradient(160deg,#f2b134 0 30%,#d94f3d 30% 55%,#2e5e8c 55% 80%,#1d2c3e 80%)}
.dpv .t1{font-size:16px;font-weight:600}
.dpv .t2{font-size:12px;opacity:.8}
.dpv .bt{margin-top:8px;display:inline-block;border-radius:999px;padding:5px 12px;font-size:12px;font-weight:600;transition:all calc(.4s*var(--slow))}
.gal{display:flex;gap:10px;overflow-x:auto;scroll-snap-type:x mandatory;padding:2px 2px 8px;margin:0 -14px;padding-left:14px;scrollbar-width:none}
.gcard{flex:none;width:150px;scroll-snap-align:start;border:0;padding:0;background:transparent;cursor:pointer;color:var(--on);font-size:12.5px;text-align:center}
.gcard .shot{height:200px;border-radius:20px;overflow:hidden;position:relative;margin-bottom:5px;display:flex;transition:outline-color calc(.2s*var(--slow))}
.gcard.sel .shot{outline:3px solid var(--p);outline-offset:2px}
.gal.m-light .half:last-child,.gal.m-dark .half:first-child{filter:saturate(.45) brightness(.82)}
.bigpv{height:230px;border-radius:24px;overflow:hidden;display:flex;margin-bottom:12px;position:relative}
.bigpv .shotw{display:flex;flex:1;animation:pvin calc(.4s*var(--slow)) cubic-bezier(.2,.9,.3,1)}
@keyframes pvin{from{opacity:0;transform:scale(1.04)}}
.bigpv .half{flex:1;padding:14px 12px;display:flex;flex-direction:column;gap:6px;transition:filter calc(.35s*var(--slow))}
.bigpv.m-light .half:last-child,.bigpv.m-dark .half:first-child{filter:saturate(.45) brightness(.82)}
.bigpv .tag{position:absolute;bottom:8px;left:50%;transform:translateX(-50%);background:#000a;color:#fff;font-size:11px;border-radius:999px;padding:2px 10px}
.bigpv .half i{display:block;border-radius:6px}
.swall{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:12px 4px;justify-items:center}
.gal .half{transition:filter calc(.35s*var(--slow))}
.gcard .half{flex:1;padding:8px 6px;display:flex;flex-direction:column;gap:4px}
.gcard .half i{display:block;border-radius:4px}
.modehero{display:flex;align-items:center;gap:14px;background:var(--s2);border-radius:28px;padding:10px;margin-bottom:12px}
.mtrack{position:relative;flex:1;display:grid;grid-template-columns:repeat(3,1fr);background:var(--s3);border-radius:999px;height:56px}
.mtrack button{position:relative;z-index:1;border:0;background:transparent;color:var(--onv);display:flex;flex-direction:column;align-items:center;justify-content:center;font-size:11px;cursor:pointer;gap:1px}
.mtrack button.sel{color:var(--op)}
.mtrack .knob{position:absolute;top:4px;bottom:4px;width:calc(33.33% - 8px);left:4px;border-radius:999px;background:var(--p);transition:left calc(.45s*var(--slow)) cubic-bezier(.34,1.35,.64,1)}
.page2{position:absolute;inset:0;background:var(--bg2);z-index:3;transform:translateX(100%);transition:transform calc(.4s*var(--slow)) cubic-bezier(.2,.9,.25,1);display:flex;flex-direction:column}
.page2.on{transform:none}
.page2 .body{padding-top:4px}
.ovl{position:absolute;inset:0;border-radius:34px;pointer-events:none;z-index:9}
.thgrid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px}
.thgrid .swc{width:auto;background:var(--s3);border-radius:18px;padding:10px 4px 8px}
.rc{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:6px}
.rc i{aspect-ratio:2/3;border-radius:8px;display:block;background:var(--pc)}
.rc i:nth-child(2n){background:var(--sc)}
.rc i:nth-child(3n){background:var(--s3)}
.fakenav{position:absolute;left:50%;transform:translateX(-50%);bottom:14px;background:var(--s3);border-radius:999px;display:flex;gap:4px;padding:6px;z-index:2;box-shadow:0 4px 12px #0003;transition:background calc(.3s*var(--slow))}
.fakenav span{width:44px;height:36px;border-radius:18px;display:grid;place-items:center;color:var(--onv)}
.fakenav span.on{background:var(--pc);color:var(--opc)}
</style>
<svg width="0" height="0" style="position:absolute"><filter id="cb-Protanopia"><feColorMatrix values="0.567 0.433 0 0 0 0.558 0.442 0 0 0 0 0.242 0.758 0 0 0 0 0 1 0"/></filter><filter id="cb-Deuteranopia"><feColorMatrix values="0.625 0.375 0 0 0 0.7 0.3 0 0 0 0 0.3 0.7 0 0 0 0 0 1 0"/></filter><filter id="cb-Tritanopia"><feColorMatrix values="0.95 0.05 0 0 0 0 0.433 0.567 0 0 0 0.475 0.525 0 0 0 0 0 1 0"/></filter></svg>`;
const THEMES = ['Dynamic', 'Blue', 'Red', 'Green', 'Yellow', 'Cyan', 'Magenta', 'Ugly', 'MyEyes'];
const label = t => t === 'Dynamic' ? 'Wallpaper' : t === 'MyEyes' ? 'My eyes' : t;
const swc = (t, sel) => { const a = scheme(t, false), b = scheme(t, true); return `<button class="swc${t === sel ? ' sel' : ''}" data-th="${t}" style="--a:${a.p};--b:${a.pc};--c:${b.sc}"><b></b>${label(t)}</button>`; };
const modeOpts = [['sys', 'System', 'brightness_auto'], ['light', 'Light', 'light_mode'], ['dark', 'Dark', 'dark_mode']];
const cbOpts = ['None', 'Protanopia', 'Deuteranopia', 'Tritanopia'];
const SW = ['Vibrant', 'Muted', 'Dominant', 'LightVibrant', 'DarkVibrant', 'LightMuted', 'DarkMuted'];
const STY = ['TonalSpot', 'Neutral', 'Vibrant', 'Expressive', 'Rainbow', 'FruitSalad', 'Monochrome', 'Fidelity', 'Content'];
const swHue = { Vibrant: [8, 75, 52], Muted: [210, 25, 45], Dominant: [212, 50, 35], LightVibrant: [40, 85, 70], DarkVibrant: [5, 65, 30], LightMuted: [205, 25, 72], DarkMuted: [215, 30, 18] };
const detailCols = (swt, sty, dark) => {
  let [h, s] = swHue[swt]; s = { Neutral: 10, Monochrome: 0, Vibrant: Math.min(95, s + 20), Expressive: s, Rainbow: s, FruitSalad: s, Fidelity: s, Content: s, TonalSpot: Math.min(s, 45) }[sty];
  if (sty === 'Expressive') h += 60; if (sty === 'FruitSalad') h -= 50; if (sty === 'Rainbow') h += 120;
  return dark ? [`hsl(${h} ${s * .6}% 14%)`, `hsl(${h} ${s}% 85%)`, `hsl(${h} ${s}% 75%)`, `hsl(${h} ${s}% 20%)`] : [`hsl(${h} ${s * .8}% 92%)`, `hsl(${h} ${s}% 15%)`, `hsl(${h} ${s}% 38%)`, '#fff'];
};
const cbStrip = `<div class="cbs" data-cbs>${['#d93025', '#f29900', '#188038', '#1a73e8', '#a142f4', '#e52592'].map(c => `<i style="background:${c}"></i>`).join('')}</div>`;
const details = (on = true) => `${grp(it({ i: 'palette', t: 'Use cover colors', s: 'Tint the details screen from the cover', tr: sw(on, 'data-pal') }))}
  <div class="expand${on ? ' on' : ''}" data-palx><div><div class="card"><div class="dpv" data-dpv><div class="cov"></div><div><div class="t1">Harbor Lights</div><div class="t2">Ch. 112 · ongoing</div><span class="bt">Continue</span></div></div>
  <div class="tt" style="margin:14px 2px 8px">Which cover color</div>${chips(SW.map(v => [v, v.replace(/([a-z])([A-Z])/, '$1 $2')]), 'Vibrant', 'data-swt')}
  <div class="tt" style="margin:14px 2px 8px">Palette style</div>${chips(STY.map(v => [v, v.replace(/([a-z])([A-Z])/, '$1 $2')]), 'TonalSpot', 'data-sty')}</div></div></div>`;
const access = () => `<div class="card"><div class="tt" style="margin-bottom:8px">Color blindness</div>${chips(cbOpts, 'None', 'data-cb')}${cbStrip}<div class="st" style="font-size:12px;color:var(--onv);margin-top:6px" data-cbd>No adjustment</div></div>`;
const cbDesc = { None: 'No adjustment', Protanopia: 'Red-green (red weak)', Deuteranopia: 'Red-green (green weak)', Tritanopia: 'Blue-yellow' };

const bodyA = () => `${hdr('Mode')}<div class="card" style="padding:12px">${bgp(modeOpts, 'light', 'data-mode')}</div>
  ${grp(it({ i: 'contrast', t: 'Pure black in dark mode', s: 'AMOLED', tr: sw(false, 'data-amo'), c: 'dis amo' }), it({ i: 'animation', t: 'Expressive motion', s: 'Bouncier springs and shape morphs', tr: sw(true) }))}
  ${hdr('Color')}<div class="card"><div class="swr" data-ths>${THEMES.map(t => swc(t, 'Blue')).join('')}</div></div>
  ${hdr('Details screen')}${details()}
  ${hdr('Accessibility')}${access()}`;

const shot = (t, amo) => { const L = scheme(t, false), D = scheme(t, true, amo); const half = c => `<div class="half" style="background:${c.bg2}"><i style="height:10px;width:60%;background:${c.on};opacity:.7"></i><div style="display:grid;grid-template-columns:1fr 1fr;gap:4px;margin-top:4px">${[c.pc, c.sc, c.s3, c.pc].map(x => `<i style="height:34px;background:${x}"></i>`).join('')}</div><i style="margin-top:auto;height:16px;border-radius:8px;background:${c.s3}"></i><i style="height:22px;width:22px;border-radius:7px;background:${c.p};align-self:flex-end;margin-top:-50px"></i></div>`; return half(L) + half(D); };
const bodyB = () => `<div class="gal" data-gal>${THEMES.map(t => `<button class="gcard${t === 'Blue' ? ' sel' : ''}" data-th="${t}"><div class="shot">${shot(t)}</div>${label(t)}</button>`).join('')}</div>
  <div class="card" style="padding:12px">${bgp(modeOpts, 'light', 'data-mode')}</div>
  ${grp(it({ i: 'contrast', t: 'Pure black in dark mode', tr: sw(false, 'data-amo'), c: 'dis amo' }), it({ i: 'animation', t: 'Expressive motion', tr: sw(true) }))}
  ${grp(it({ i: 'palette', t: 'Details screen colors', s: 'Cover · Vibrant · Tonal spot', tr: ms('expand_more'), a: 'data-fold="d"' }))}<div class="expand" data-f="d"><div>${details()}</div></div>
  ${grp(it({ i: 'visibility', t: 'Color blindness', s: 'None', tr: ms('expand_more'), a: 'data-fold="c"' }))}<div class="expand" data-f="c"><div>${access()}</div></div>`;

const bodyD = () => `<div class="gal m-light" data-gal>${THEMES.map(t => `<button class="gcard${t === 'Blue' ? ' sel' : ''}" data-th="${t}"><div class="shot">${shot(t)}</div>${label(t)}</button>`).join('')}</div>
  ${hdr('Mode')}<div class="card" style="padding:12px">${bgp(modeOpts, 'light', 'data-mode')}</div>
  ${grp(it({ i: 'contrast', t: 'Pure black in dark mode', s: 'AMOLED', tr: sw(false, 'data-amo'), c: 'dis amo' }), it({ i: 'animation', t: 'Expressive motion', s: 'Bouncier springs and shape morphs', tr: sw(true) }))}
  ${hdr('Details screen')}${details()}
  ${hdr('Accessibility')}${access()}`;

const bodyE = () => `<div class="bigpv m-light" data-bigpv><div class="shotw">${shot('Blue')}</div><span class="tag" data-tag>Blue</span></div>
  ${hdr('Color')}<div class="card"><div class="swall" data-ths>${THEMES.map(t => swc(t, 'Blue')).join('')}</div></div>
  ${hdr('Mode')}<div class="card" style="padding:12px">${bgp(modeOpts, 'light', 'data-mode')}</div>
  ${grp(it({ i: 'contrast', t: 'Pure black in dark mode', s: 'AMOLED', tr: sw(false, 'data-amo'), c: 'dis amo' }), it({ i: 'animation', t: 'Expressive motion', s: 'Bouncier springs and shape morphs', tr: sw(true) }))}
  ${hdr('Details screen')}${details()}
  ${hdr('Accessibility')}${access()}`;

const bodyC = () => `<div class="modehero"><div class="mtrack" data-mtrack><span class="knob"></span>${modeOpts.map(([v, l, i]) => `<button data-v="${v}" class="${v === 'sys' ? 'sel' : ''}">${ms(i)}${l}</button>`).join('')}</div></div>
  ${hdr('Theme color')}<div class="thgrid" data-ths>${THEMES.map(t => swc(t, 'Blue')).join('')}</div>
  <div style="height:12px"></div>${grp(it({ i: 'contrast', t: 'AMOLED mode', tr: sw(false, 'data-amo'), c: 'dis amo' }), it({ i: 'animation', t: 'Show expressiveness', tr: sw(true) }), it({ i: 'colorize', t: 'Colors', s: 'Cover colors, color blindness', tr: ms('chevron_right'), a: 'data-p2' }))}`;
const page2 = () => `<div class="page2" data-page2><div class="sb"></div><div class="tb"><button class="ib" data-back>${ms('arrow_back')}</button><div class="t">Colors</div></div><div class="body">${hdr('Details screen')}${details()}${hdr('Accessibility')}${access()}</div></div>`;

// ---- theme change transitions (shared by every phone on these tabs)
let anim = 'peel';
const R = el => { const r = el.getBoundingClientRect(); return Math.hypot(r.width, r.height); };
async function retheme(ph, next, from, dark) {
  const scr = ph.querySelector('.scr-in'), pr = ph.getBoundingClientRect();
  const fr = from?.getBoundingClientRect(), x = fr ? fr.left + fr.width / 2 - pr.left - 10 : pr.width / 2, y = fr ? fr.top + fr.height / 2 - pr.top - 10 : pr.height / 2;
  const old = {}; for (const k in next) old[k] = scr.style.getPropertyValue('--' + k);
  if (anim === 'off') { apply(scr, next); return; }
  if (S.fun[anim]) { if (ph.dataset.busy) return; ph.dataset.busy = 1; try { await S.fun[anim](ph, scr, next, x, y, dark); } finally { delete ph.dataset.busy; } return; }
  const cl = scr.cloneNode(true); cl.classList.add('ovl'); cl.querySelectorAll('[id]').forEach(n => n.removeAttribute('id'));
  const bodies = scr.querySelectorAll('.body'), cb = cl.querySelectorAll('.body');
  ph.appendChild(cl); bodies.forEach((b, i) => cb[i].scrollTop = b.scrollTop);
  let shrink = anim === 'eclipse' && !dark;
  if (anim === 'fade' || shrink) { // old snapshot on top
    scr.style.transition = 'none'; apply(scr, next); void scr.offsetWidth; scr.style.transition = '';
    if (shrink) { cl.style.clipPath = `circle(${R(ph)}px at ${x}px ${y}px)`; void cl.offsetWidth; cl.style.transition = `clip-path ${dur(520)}ms cubic-bezier(.3,0,.2,1)`; cl.style.clipPath = `circle(0px at ${x}px ${y}px)`; }
    else { cl.style.transition = `opacity ${dur(450)}ms ease`; void cl.offsetWidth; cl.style.opacity = 0; }
    await wait(540); cl.remove(); return;
  }
  apply(cl, next);
  if (anim === 'wipe') {
    Object.assign(cl.style, { maskImage: 'linear-gradient(#000 0 40%,transparent 60%)', webkitMaskImage: 'linear-gradient(#000 0 40%,transparent 60%)', maskSize: '100% 300%', webkitMaskSize: '100% 300%', maskPosition: '0 100%', webkitMaskPosition: '0 100%', maskRepeat: 'no-repeat', webkitMaskRepeat: 'no-repeat' });
    void cl.offsetWidth; cl.style.transition = `mask-position ${dur(650)}ms cubic-bezier(.4,0,.2,1),-webkit-mask-position ${dur(650)}ms cubic-bezier(.4,0,.2,1)`;
    cl.style.maskPosition = cl.style.webkitMaskPosition = '0 0';
  } else {
    cl.style.clipPath = `circle(0px at ${x}px ${y}px)`; void cl.offsetWidth;
    cl.style.transition = `clip-path ${dur(anim === 'eclipse' ? 600 : 520)}ms cubic-bezier(.05,.7,.1,1)`;
    cl.style.clipPath = `circle(${R(ph)}px at ${x}px ${y}px)`;
  }
  await wait(anim === 'wipe' ? 680 : 620);
  scr.style.transition = 'none'; apply(scr, next); void scr.offsetWidth; scr.style.transition = ''; cl.remove();
}

function wireTheme(ph, st) {
  const scr = ph.querySelector('.scr-in');
  const isDark = () => st.mode === 'dark';
  const cur = () => scheme(st.th, isDark(), st.amo && isDark());
  apply(scr, cur());
  const go = from => { ph.querySelectorAll('.amo').forEach(r => r.classList.toggle('dis', !isDark())); retheme(ph, cur(), from, isDark()); recolor(); };
  const recolor = () => ph.querySelectorAll('[data-dpv]').forEach(d => {
    const swt = ph.querySelector('[data-swt] .sel')?.dataset.v || 'Vibrant', sty = ph.querySelector('[data-sty] .sel')?.dataset.v || 'TonalSpot';
    const [bg, on, acc, onacc] = detailCols(swt, sty, isDark()); d.style.background = bg; d.style.color = on; const bt = d.querySelector('.bt'); bt.style.background = acc; bt.style.color = onacc;
  });
  recolor();
  ph.addEventListener('click', e => {
    const t = e.target.closest('[data-th]');
    if (t) { if (t.dataset.th === st.th) return; t.parentElement.querySelectorAll('.sel').forEach(x => x.classList.remove('sel')); t.classList.add('sel'); st.th = t.dataset.th; go(t); return; }
    const m = e.target.closest('[data-mtrack] button');
    if (m) { const bs = [...m.parentElement.querySelectorAll('button')], i = bs.indexOf(m); bs.forEach(b => b.classList.toggle('sel', b === m)); m.parentElement.querySelector('.knob').style.left = `calc(${i * 33.33}% + 4px)`; setMode(m.dataset.v, m); }
    const f = e.target.closest('[data-fold]'); if (f) { const x = ph.querySelector(`[data-f=${f.dataset.fold}]`); x.classList.toggle('on'); f.querySelector('.ms:last-child').style.transform = x.classList.contains('on') ? 'rotate(180deg)' : ''; }
    if (e.target.closest('[data-p2]')) ph.querySelector('[data-page2]').classList.add('on');
    if (e.target.closest('[data-back]')) ph.querySelector('[data-page2]').classList.remove('on');
  });
  const setMode = (v, from) => { const was = isDark(); st.mode = v === 'sys' ? 'light' : v; if (was !== isDark()) go(from); };
  ph.addEventListener('pick', e => {
    const g = e.target;
    if (g.matches('[data-mode]')) setMode(e.detail, g.querySelector('.sel'));
    if (g.matches('[data-swt],[data-sty]')) recolor();
    if (g.matches('[data-cb]')) { const card = g.closest('.card'); card.querySelector('[data-cbs]').style.filter = e.detail === 'None' ? '' : `url(#cb-${e.detail})`; card.querySelector('[data-cbd]').textContent = cbDesc[e.detail]; }
  });
  ph.addEventListener('flip', e => {
    if (e.target.matches('[data-amo]')) { st.amo = e.detail; go(e.target); }
    if (e.target.matches('[data-pal]')) e.target.closest('.grp').nextElementSibling.classList.toggle('on', e.detail);
  });
}

const motions = [
  ['reveal', 'Reveal from tap', 'The new theme grows as a circle from the swatch or switch you touched.', 'Snapshot the old frame with rememberGraphicsLayer() at the theme root, swap the scheme, draw the old bitmap on top clipped with clipPath(circle, ClipOp.Difference) while an Animatable radius runs 0 → hypot(w, h), tween(520, EmphasizedDecelerate).'],
  ['eclipse', 'Eclipse (mode aware)', 'Going dark, night spreads from the button. Going light, night shrinks back into it.', 'Same snapshot overlay; direction picks which bitmap is clipped. Mode icon: AnimatedContent with rotation + scale. Only light ↔ dark uses the eclipse; color swaps use reveal.'],
  ['wipe', 'Soft wipe', 'The new colors pour down the screen behind a soft edge.', 'Snapshot overlay drawn with a Brush.verticalGradient mask (BlendMode.DstIn) whose offset animates top → bottom, 650 ms.'],
  ['fade', 'Crossfade', 'What happens now, tightened: the old frame fades out over the new one.', 'Today: animateColorScheme (materialkolor) tweening every color. Snapshot crossfade is cheaper and keeps colors from passing through muddy midpoints.'],
  ['off', 'Off', 'Instant swap. Also used when system animations are off.', 'Check LocalReducedMotion / ANIMATOR_DURATION_SCALE == 0 before running any of the above.'],
];
const demoBody = () => `<div class="chips" style="margin-bottom:10px"><span class="chip sel">All</span><span class="chip">MangaDex</span><span class="chip">Webcomics</span></div>
  <div class="rc" style="grid-template-columns:repeat(4,minmax(0,1fr))">${'<i></i>'.repeat(8)}</div><div class="card" style="margin-top:12px"><div class="tt" style="margin-bottom:8px">Quick theme</div><div class="swr" data-ths>${THEMES.slice(0, 7).map(t => swc(t, 'Blue')).join('')}</div>${bgp(modeOpts, 'light', 'data-mode')}</div>`;

S.screens.push({
  id: 'theme', tab: 'Theme & Colors',
  html: css + `<div class="intro"><div><h2>Theme + Colors, merged</h2><p>Today Theme has the mode buttons, a "Theme Color" row that expands into a grid of palettes, AMOLED, Expressiveness, and a "Show Blur" switch that belongs on the Blur screen. Colors is a separate screen with a color-blindness dialog and three palette rows in dialogs.</p><p>A and B merge them into one "Theme & Colors" screen. C keeps two screens but rebuilds both. Every phone here recolors itself; tap a color or switch mode to see the change animation (pick it on the next tab).</p></div>
    <div class="today"><b>Settings kept</b><ul><li>Mode: System, Light, Dark · AMOLED · Expressiveness</li><li>Theme color: Wallpaper (Dynamic), Blue, Red, Green, Yellow, Cyan, Magenta, Ugly, My eyes</li><li>Color blindness: None, Protanopia, Deuteranopia, Tritanopia</li><li>Use palette · swatch type (7) · swatch style (9)</li><li>Moved out: "Show Blur" → Blur screen</li></ul></div></div>
    <div class="props">${[
      prop({ k: 'E', name: 'One big preview + all circles', rec: 'Chosen', pitch: 'One large light/dark preview of the selected theme on top, then every color as a circle, all visible at once (no scrolling). The rest is A.', html: phone({ id: 'thE', title: 'Theme & Colors', body: bodyE() }),
        mo: [{ t: 'Tap a circle: circle morphs to a rounded square, preview swaps, then the screen reveals from the circle', api: 'Crossfade/AnimatedContent(themeColor) for the preview (scaleIn 1.04→1 + fadeIn); reveal = snapshot overlay + clipPath(circle)', play: 'thE' },
          { t: 'Mode switch dims the other half of the preview', api: 'animateFloatAsState → ColorMatrix saturation/brightness per half' }],
        notes: ['Circles in a 5-wide FlowRow: 9 themes = 2 rows', 'Preview drawn from the light + dark ColorScheme of the selected color', 'AMOLED turns the preview\'s dark half black'] }),
      prop({ k: 'A', name: 'One screen, controls first', pitch: 'Mode, color, then the details-screen palette with a live sample, then accessibility. Every list dialog becomes chips you can see at once.', html: phone({ id: 'thA', title: 'Theme & Colors', body: bodyA() }),
        mo: [{ t: 'Selected swatch morphs circle → rounded square with a check', api: 'animateDpAsState corner radius, spring(0.6f); AnimatedVisibility(scaleIn) for the check' },
          { t: 'Sample details card retints when swatch type or style changes', api: 'animateColorScheme(dynamicColorScheme(…)) — same call DetailsScreen uses', play: 'thA' }],
        notes: ['AMOLED row disables (not hides) outside dark mode', 'Color-blind strip previews the filter; app-wide behavior unchanged', 'Theme change uses whichever motion you pick on the next tab'] }),
      prop({ k: 'B', name: 'Gallery first', pitch: 'A swipeable row of real light/dark screenshots for each theme. Palette and color-blindness tuck into folding rows below.', html: phone({ id: 'thB', title: 'Theme & Colors', body: bodyB() }),
        mo: [{ t: 'Gallery snaps, picked card outlines, then the whole screen retints', api: 'HorizontalMultiBrowseCarousel (M3) with maskClip; selection via animateColorAsState', play: 'thB' },
          { t: 'Folded sections open with chevron turn', api: 'AnimatedVisibility(expandVertically) + animateFloatAsState rotation' }],
        notes: ['Screenshots are drawn from each ColorScheme, not images', 'Ugly / My eyes shown honestly, which is half the joke'] }),
      prop({ k: 'D', name: 'A + B gallery', rec: '', pitch: 'A\'s screen, but the swatch circles become B\'s light/dark preview cards at the top. The half matching your mode stays bright; AMOLED turns the dark halves black.', html: phone({ id: 'thD', title: 'Theme & Colors', body: bodyD() }),
        mo: [{ t: 'Tap a card: it outlines, then the new theme reveals from that card', api: 'HorizontalMultiBrowseCarousel; reveal = snapshot overlay + clipPath(circle) from the card center', play: 'thD' },
          { t: 'Switching mode dims the other half of every card', api: 'animateFloatAsState saturation/alpha per half, ColorMatrix in drawWithContent' }],
        notes: ['Card halves drawn from each ColorScheme (light + dark), not screenshots', 'Selected card scrolls into view on open: carouselState.animateScrollToItem', 'Everything below the cards is identical to A'] }),
      prop({ k: 'C', name: 'Two screens, rebuilt', pitch: 'Theme stays its own screen with a sliding mode knob and a 3×3 color grid. Colors is one tap deeper but rebuilt the same way as A.', html: phone({ id: 'thC', title: 'Theme', body: bodyC(), over: page2() }),
        mo: [{ t: 'Mode knob slides with overshoot; icon swaps', api: 'Box offset via animateDpAsState(spring(0.65f)) behind three buttons', play: 'thC' }, { t: 'Colors page pushes in', api: 'Nav3 detail entry, standard slide' }],
        notes: ['Least change to navigation and search registry', 'Keeps Screen.ThemeSettings and Screen.Settings.Colors'] }),
    ].join('')}</div>`,
  init(root) {
    const st = { A: { th: 'Blue', mode: 'light' }, B: { th: 'Blue', mode: 'light' }, C: { th: 'Blue', mode: 'light' }, D: { th: 'Blue', mode: 'light' }, E: { th: 'Blue', mode: 'light' } };
    wireTheme(root.querySelector('#thE'), st.E);
    wireTheme(root.querySelector('#thD'), st.D);
    wireTheme(root.querySelector('#thA'), st.A); wireTheme(root.querySelector('#thB'), st.B); wireTheme(root.querySelector('#thC'), st.C);
    plays.thA = async () => { const p = root.querySelector('#thA'); for (const v of ['DarkVibrant', 'LightMuted', 'Vibrant']) { p.querySelector(`[data-swt] [data-v=${v}]`).click(); await wait(700); } for (const v of ['Monochrome', 'Rainbow', 'TonalSpot']) { p.querySelector(`[data-sty] [data-v=${v}]`).click(); await wait(700); } };
    plays.thB = async () => { const p = root.querySelector('#thB'); for (const t of ['Green', 'Magenta', 'Blue']) { const c = p.querySelector(`.gcard[data-th=${t}]`); c.scrollIntoView({ block: 'nearest', inline: 'center', behavior: 'smooth' }); await wait(400); c.click(); await wait(1000); } };
    { const D = root.querySelector('#thD'), gal = D.querySelector('[data-gal]');
      D.addEventListener('pick', e => { if (e.target.matches('[data-mode]')) { gal.classList.toggle('m-dark', st.D.mode === 'dark'); gal.classList.toggle('m-light', st.D.mode !== 'dark'); } });
      D.addEventListener('flip', e => { if (e.target.matches('[data-amo]')) gal.querySelectorAll('.gcard').forEach(c => c.querySelector('.shot').innerHTML = shot(c.dataset.th, e.detail)); });
      plays.thD = async () => { for (const t of ['Red', 'Cyan', 'Blue']) { const c = D.querySelector(`.gcard[data-th=${t}]`); c.scrollIntoView({ block: 'nearest', inline: 'center', behavior: 'smooth' }); await wait(450); c.click(); await wait(1100); } D.querySelector('[data-mode] [data-v=dark]').click(); await wait(1200); D.querySelector('[data-mode] [data-v=light]').click(); }; }
    { const E = root.querySelector('#thE'), pv = E.querySelector('[data-bigpv]'); let amo = false;
      const draw = () => { pv.querySelector('.shotw').outerHTML = `<div class="shotw">${shot(st.E.th, amo)}</div>`; pv.querySelector('[data-tag]').textContent = label(st.E.th); };
      E.addEventListener('click', e => { if (e.target.closest('[data-th]')) draw(); });
      E.addEventListener('pick', e => { if (e.target.matches('[data-mode]')) { pv.classList.toggle('m-dark', st.E.mode === 'dark'); pv.classList.toggle('m-light', st.E.mode !== 'dark'); } });
      E.addEventListener('flip', e => { if (e.target.matches('[data-amo]')) { amo = e.detail; draw(); } });
      plays.thE = async () => { for (const t of ['Red', 'Green', 'Magenta', 'Blue']) { E.querySelector(`.swc[data-th=${t}]`).click(); await wait(1100); } E.querySelector('[data-mode] [data-v=dark]').click(); await wait(1200); E.querySelector('[data-mode] [data-v=light]').click(); }; }
    plays.thC = async () => { const p = root.querySelector('#thC'); for (const v of ['dark', 'light', 'sys']) { p.querySelector(`[data-mtrack] [data-v=${v}]`).click(); await wait(1000); } };
  },
});

S.screens.push({
  id: 'motion', tab: 'Theme change motion',
  html: `<div class="intro"><div><h2>Theme change animation</h2><p>Today colors tween through <code>animateColorScheme</code>, so a switch from Blue to Red passes through brown for a moment and nothing says where the change came from. Pick one below; it drives every phone on the Theme & Colors tab too.</p><p>All snapshot options work the same way on Android and desktop: grab the old frame as a bitmap, switch the theme underneath, then animate the old bitmap away.</p></div>
    <div class="today"><b>Watch out</b><ul><li>Clip with <code>drawWithContent { clipPath(…) }</code>, not a <code>graphicsLayer</code> Generic outline: that blanks content on Android 12 and lower (seen in the chapter-open work)</li><li>One snapshot per change; skip while a previous change is still animating</li><li>Optional: make it a setting (Reveal / Wipe / Fade / Off)</li></ul></div></div>
    <div class="props"><article class="prop rec"><div class="hd"><span class="key">▶</span><div><h3>Try it</h3><div class="rectag">Tap a color or the mode buttons</div></div></div><p class="pitch">Pick a motion on the right, then change the theme in this phone.</p>
      ${phone({ id: 'thM', title: 'Recent', back: false, tb: `<button class="ib">${ms('search')}</button>`, body: demoBody(), over: `<div class="fakenav"><span class="on">${ms('schedule', 1)}</span><span>${ms('favorite')}</span><span>${ms('notifications')}</span><span>${ms('settings')}</span></div>` })}</article>
      <div style="flex:1;min-width:300px;max-width:560px;display:flex;flex-direction:column;gap:10px" data-motions>${[...motions, ...S.funMotions].map(([v, n, d, api], i) => `${v === 'splash' ? '<h3 style="margin:18px 0 0;font-size:20px">Fun ones</h3>' : ''}
        <label class="notes" style="margin:0;display:flex;gap:12px;cursor:pointer;align-items:flex-start${v === 'peel' ? ';outline:2px solid var(--acc)' : ''}" data-m="${v}"><input type="radio" name="mo" value="${v}" ${v === 'peel' ? 'checked' : ''} style="accent-color:var(--acc);width:20px;height:20px;margin-top:3px">
        <div style="flex:1"><b style="font-size:16px">${n}</b>${v === 'peel' ? ' <span style="color:var(--acc);font-weight:600;font-size:13px">Chosen</span>' : ''}<div>${d}</div><div class="sub" style="margin-top:4px">${api}</div></div>
        ${v !== 'off' ? `<button class="play" data-play="m-${v}">${ms('play_arrow', 1)}Play</button>` : ''}</label>`).join('')}</div></div>`,
  init(root) {
    const ph = root.querySelector('#thM'), st = { th: 'Blue', mode: 'light' }; wireTheme(ph, st);
    const box = root.querySelector('[data-motions]');
    box.addEventListener('change', e => { anim = e.target.value; box.querySelectorAll('[data-m]').forEach(l => l.style.outline = l.dataset.m === anim ? '2px solid var(--acc)' : ''); });
    [...motions, ...S.funMotions].forEach(([v]) => plays['m-' + v] = async () => {
      box.querySelector(`input[value=${v}]`).click();
      if (v === 'eclipse' || v === 'fade' || v === 'roll') { const dark = st.mode === 'dark'; ph.querySelector(`[data-mode] [data-v=${dark ? 'light' : 'dark'}]`).click(); await wait(1100); ph.querySelector(`[data-mode] [data-v=${dark ? 'dark' : 'light'}]`).click(); return; }
      const next = THEMES.slice(0, 7).filter(t => t !== st.th)[Math.floor(Math.random() * 6)]; ph.querySelector(`[data-ths] [data-th=${next}]`).click();
    });
  },
});
}
