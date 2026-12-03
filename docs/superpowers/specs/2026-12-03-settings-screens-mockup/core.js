// Shared helpers: color schemes, phone frame, M3-ish components, page wiring.
window.S = (() => {
  const H = { Dynamic: 285, Blue: 215, Red: 4, Green: 140, Yellow: 50, Cyan: 190, Magenta: 315 };
  const hx = (h, s, l) => `hsl(${h} ${s}% ${l}%)`;
  function scheme(name = 'Dynamic', dark = false, amoled = false) {
    if (name === 'Ugly') return dark
      ? { p: '#00ff00', op: '#ff69b4', pc: '#4c5803', opc: '#e8ff00', sc: '#b0b0b0', osc: '#3a004c', bg2: '#e8ff00', s1: '#ff4500', s2: '#ff4500', s3: '#ff69b4', on: '#00ff00', onv: '#8b4513', ol: '#4c5803', ec: '#3a004c', oec: '#ff69b4' }
      : { p: '#00ff00', op: '#ff69b4', pc: '#ff4500', opc: '#3a004c', sc: '#8b4513', osc: '#e8ff00', bg2: '#ff4500', s1: '#ff69b4', s2: '#ff69b4', s3: '#4c5803', on: '#e8ff00', onv: '#3a004c', ol: '#e8ff00', ec: '#3a004c', oec: '#e8ff00' };
    if (name === 'MyEyes') return dark
      ? { p: '#ff00ff', op: '#00ff00', pc: '#00ffff', opc: '#000080', sc: '#ff0000', osc: '#ffff00', bg2: '#ffff00', s1: '#4e342e', s2: '#4e342e', s3: '#0000ff', on: '#ff0000', onv: '#0000ff', ol: '#ff00ff', ec: '#8b0000', oec: '#ffff00' }
      : { p: '#00ff00', op: '#ff00ff', pc: '#00ffff', opc: '#8b0000', sc: '#ffff00', osc: '#0000ff', bg2: '#ff0000', s1: '#0000ff', s2: '#0000ff', s3: '#00ffff', on: '#000080', onv: '#8b0000', ol: '#ffff00', ec: '#ffff00', oec: '#8b0000' };
    const h = H[name] ?? 285, h2 = h + 30;
    if (!dark) return { p: hx(h, 48, 40), op: '#fff', pc: hx(h, 75, 89), opc: hx(h, 60, 16), sc: hx(h2, 30, 88), osc: hx(h2, 30, 18), bg2: hx(h, 35, 98), s1: hx(h, 28, 95), s2: hx(h, 24, 92.5), s3: hx(h, 20, 89), on: hx(h, 15, 11), onv: hx(h, 9, 33), ol: hx(h, 8, 58), ec: '#ffdad6', oec: '#410002' };
    return { p: hx(h, 65, 80), op: hx(h, 60, 20), pc: hx(h, 40, 30), opc: hx(h, 75, 90), sc: hx(h2, 18, 30), osc: hx(h2, 30, 88), bg2: amoled ? '#000' : hx(h, 14, 7), s1: amoled ? hx(h, 10, 5) : hx(h, 13, 10), s2: amoled ? hx(h, 10, 8) : hx(h, 12, 13), s3: amoled ? hx(h, 9, 12) : hx(h, 11, 17), on: hx(h, 15, 90), onv: hx(h, 9, 72), ol: hx(h, 8, 45), ec: '#93000a', oec: '#ffdad6' };
  }
  const apply = (el, sc) => { for (const k in sc) el.style.setProperty('--' + k, sc[k]); };
  const ms = (n, f) => `<span class="ms${f ? ' f' : ''}">${n}</span>`;
  const sw = (on, a = '') => `<span class="sw${on ? ' on' : ''}" ${a}></span>`;
  const bgp = (opts, sel, a = '') => `<div class="bgp" ${a}>${opts.map(o => { const [v, l, i] = Array.isArray(o) ? o : [o, o]; return `<button data-v="${v}" class="${v === sel ? 'sel' : ''}">${i ? ms(i) : ''}${l}</button>`; }).join('')}</div>`;
  const chips = (opts, sel, a = '') => `<div class="chips" ${a}>${opts.map(o => { const [v, l, i] = Array.isArray(o) ? o : [o, o]; return `<button class="chip${v === sel ? ' sel' : ''}" data-v="${v}">${i ? ms(i) : ''}${l}</button>`; }).join('')}</div>`;
  const it = ({ i, t, s = '', tr = '', a = '', c = '' }) => `<div class="it ${c}" ${a}>${i ? ms(i) : ''}<div class="tx"><div class="tt">${t}</div>${s ? `<div class="st">${s}</div>` : ''}</div>${tr}</div>`;
  const grp = (...rows) => `<div class="grp">${rows.join('')}</div>`;
  const hdr = t => `<div class="hdr">${t}</div>`;
  const phone = ({ title, body, id = '', back = true, tb = '', over = '' }) => `
    <div class="phone" ${id ? `id="${id}"` : ''}><div class="scr-in">
      <div class="sb"><span>9:41</span><span>${ms('signal_cellular_alt')} ${ms('wifi')} ${ms('battery_full')}</span></div>
      <div class="tb">${back ? `<button class="ib">${ms('arrow_back')}</button>` : '<span style="width:10px"></span>'}<div class="t">${title}</div>${tb}</div>
      <div class="body">${body}</div>${over}
    </div></div>`;
  const prop = ({ k, name, pitch, rec, html, notes = [], mo = [] }) => `
    <article class="prop${rec ? ' rec' : ''}">
      <div class="hd"><span class="key">${k}</span><div><h3>${name}</h3>${rec ? `<div class="rectag">${rec}</div>` : ''}</div></div>
      <p class="pitch">${pitch}</p>${html}
      <div class="notes">${mo.length ? `<b>Motion</b>${mo.map(m => `<div class="mo">${m.play ? `<button class="play" data-play="${m.play}">${ms('play_arrow', 1)}Play</button>` : ''}<div>${m.t}<div class="sub">${m.api}</div></div></div>`).join('')}` : ''}
      ${notes.length ? `<b>Notes</b><ul>${notes.map(n => `<li>${n}</li>`).join('')}</ul>` : ''}</div>
    </article>`;
  const dur = ms => ms * parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--slow') || 1);
  const wait = ms => new Promise(r => setTimeout(r, dur(ms)));
  const plays = {};
  // delegated behaviour shared by every phone
  document.addEventListener('click', e => {
    const p = e.target.closest('[data-play]');
    if (p) { plays[p.dataset.play]?.(p); return; }
    const b = e.target.closest('.bgp button, .chips .chip');
    if (b && !b.closest('[data-multi]')) {
      const g = b.parentElement; g.querySelectorAll('.sel').forEach(x => x.classList.remove('sel')); b.classList.add('sel');
      g.dispatchEvent(new CustomEvent('pick', { bubbles: true, detail: b.dataset.v })); return;
    }
    if (b) { b.classList.toggle('sel'); b.parentElement.dispatchEvent(new CustomEvent('pick', { bubbles: true, detail: b.dataset.v })); return; }
    const row = e.target.closest('.it');
    const s = e.target.closest('.sw') || row?.querySelector(':scope > .sw');
    if (s) { s.classList.toggle('on'); s.dispatchEvent(new CustomEvent('flip', { bubbles: true, detail: s.classList.contains('on') })); }
  });
  return { scheme, apply, ms, sw, bgp, chips, it, grp, hdr, phone, prop, plays, wait, dur, screens: [] };
})();
