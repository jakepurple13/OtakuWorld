// Playful theme-change transitions. Each gets (ph, scr, next, x, y, dark) and must leave scr themed `next`.
{
const { apply, dur, ms } = S;
// rAF with a setTimeout fallback so a stalled rAF (background tab, headless) can't freeze an overlay on screen
const nextFrame = cb => { let done = false; const go = () => { if (!done) { done = true; cb(performance.now()); } }; requestAnimationFrame(go); setTimeout(go, 24); };
const frames = (len, f) => new Promise(res => { const T = dur(len), t0 = performance.now(); f(0); const step = now => { const t = Math.min(1, (now - t0) / T); f(t); t < 1 ? nextFrame(step) : res(); }; nextFrame(step); });
const ease = t => 1 - Math.pow(1 - t, 3), easeIO = t => t < .5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
const clone = (ph, scr, sc) => { const c = scr.cloneNode(true); c.classList.add('ovl'); c.querySelectorAll('[id]').forEach(n => n.removeAttribute('id')); if (sc) apply(c, sc); ph.appendChild(c); const a = scr.querySelectorAll('.body'), b = c.querySelectorAll('.body'); a.forEach((x, i) => b[i].scrollTop = x.scrollTop); return c; };
const swap = (scr, next) => { scr.style.transition = 'none'; apply(scr, next); void scr.offsetWidth; scr.style.transition = ''; };
const size = scr => [scr.clientWidth, scr.clientHeight];

const fun = {
  // new theme spreads as a wobbling paint blob
  async splash(ph, scr, next, x, y) {
    const c = clone(ph, scr, next), [W, H] = size(scr), R = Math.hypot(W, H) * 1.15, seed = Math.random() * 6;
    await frames(800, t => {
      const r = R * ease(t), wob = .22 * (1 - t), pts = [];
      for (let i = 0; i < 48; i++) { const a = i / 48 * Math.PI * 2, k = 1 + wob * (Math.sin(a * 5 + seed + t * 9) * .6 + Math.sin(a * 3 - seed * 2 + t * 5) * .4); pts.push(`${x + Math.cos(a) * r * k}px ${y + Math.sin(a) * r * k}px`); }
      c.style.clipPath = `polygon(${pts.join(',')})`;
    });
    swap(scr, next); c.remove();
  },
  // square pixels pop in as a wave from the tap point
  async pixels(ph, scr, next, x, y) {
    const c = clone(ph, scr, next), [W, H] = size(scr), S2 = 26, cols = Math.ceil(W / S2), rows = Math.ceil(H / S2), maxD = Math.hypot(W, H);
    await frames(900, t => {
      let p = '';
      for (let j = 0; j < rows; j++) for (let i = 0; i < cols; i++) {
        const cx = i * S2 + S2 / 2, cy = j * S2 + S2 / 2, d = Math.hypot(cx - x, cy - y) / maxD;
        const k = Math.max(0, Math.min(1, (t * 1.6 - d) * 3.2)); if (!k) continue;
        const h = S2 * (k < 1 ? k * 1.12 : 1) / 2 + .5; p += `M${cx - h} ${cy - h}H${cx + h}V${cy + h}H${cx - h}Z`;
      }
      c.style.clipPath = p ? `path('${p}')` : 'inset(50%)';
    });
    swap(scr, next); c.remove();
  },
  // venetian blinds open top to bottom
  async blinds(ph, scr, next) {
    const c = clone(ph, scr, next), [W, H] = size(scr), n = 12, sh = H / n;
    await frames(750, t => {
      let p = '';
      for (let i = 0; i < n; i++) { const k = easeIO(Math.max(0, Math.min(1, t * 1.7 - i / n * .7))); if (!k) continue; const mid = i * sh + sh / 2, h = sh * k / 2 + .5; p += `M0 ${mid - h}H${W}V${mid + h}H0Z`; }
      c.style.clipPath = p ? `path('${p}')` : 'inset(50%)';
    });
    swap(scr, next); c.remove();
  },
  // old theme peels off like a sticker from the top right corner
  async peel(ph, scr, next) {
    const old = clone(ph, scr); swap(scr, next);
    const [W, H] = size(scr), ux = -W / Math.hypot(W, H), uy = H / Math.hypot(W, H), L = Math.hypot(W, H) * 1.05;
    const flap = document.createElement('div'); flap.className = 'ovl';
    flap.style.cssText += `background:linear-gradient(${Math.atan2(uy, ux) * 180 / Math.PI + 90}deg,${old.style.getPropertyValue('--s3')},${old.style.getPropertyValue('--s1')} 70%,#0003);filter:drop-shadow(-6px 8px 10px #0005)`;
    ph.appendChild(flap);
    const rect = [[0, 0], [W, 0], [W, H], [0, H]];
    const cut = (poly, keepFar, d) => { const out = [], s = p => (p[0] - W) * ux + p[1] * uy - d; for (let i = 0; i < poly.length; i++) { const a = poly[i], b = poly[(i + 1) % poly.length], sa = s(a) * (keepFar ? 1 : -1), sb = s(b) * (keepFar ? 1 : -1); if (sa >= 0) out.push(a); if (sa * sb < 0) { const t = sa / (sa - sb); out.push([a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]); } } return out; };
    const P = q => q.length ? `polygon(${q.map(p => `${p[0]}px ${p[1]}px`).join(',')})` : 'inset(50%)';
    await frames(1000, t => {
      const d = L * easeIO(t);
      old.style.clipPath = P(cut(rect, true, d));
      const peeled = cut(rect, false, d).map(([px, py]) => { const s = (px - W) * ux + py * uy - d; return [px - 2 * s * ux, py - 2 * s * uy]; });
      flap.style.clipPath = P(cut(peeled, true, d).length ? peeled : []);
      flap.style.opacity = t > .9 ? (1 - t) * 10 : 1;
    });
    old.remove(); flap.remove();
  },
  // old screen cracks from the tap and falls apart in shards
  async shatter(ph, scr, next, x, y) {
    const [W, H] = size(scr), n = 14, per = [];
    for (let i = 0; i < n; i++) { const a = i / n * Math.PI * 2 + (Math.random() - .5) * .35, far = 2000; let px = x + Math.cos(a) * far, py = y + Math.sin(a) * far; const k = Math.min(Math.abs((Math.cos(a) > 0 ? W - x : -x) / Math.cos(a)) || 1e9, Math.abs((Math.sin(a) > 0 ? H - y : -y) / Math.sin(a)) || 1e9); px = x + Math.cos(a) * k; py = y + Math.sin(a) * k; per.push([px, py, a]); }
    const corners = [[0, 0, -Math.PI * .75], [W, 0, -Math.PI * .25], [W, H, Math.PI * .25], [0, H, Math.PI * .75]].map(c => [c[0], c[1], Math.atan2(c[1] - y, c[0] - x)]);
    const ring = [...per, ...corners].map(p => [p[0], p[1], (Math.atan2(p[1] - y, p[0] - x) + Math.PI * 2) % (Math.PI * 2)]).sort((a, b) => a[2] - b[2]);
    const shards = [];
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); svg.setAttribute('class', 'ovl'); svg.style.cssText += 'width:100%;height:100%;z-index:11';
    svg.innerHTML = per.map(p => `<line x1="${x}" y1="${y}" x2="${p[0]}" y2="${p[1]}" stroke="#fff" stroke-width="1.5" stroke-linecap="round" pathLength="1" stroke-dasharray="1" stroke-dashoffset="1" style="transition:stroke-dashoffset ${dur(180)}ms ease-out;filter:drop-shadow(0 0 2px #000a)"/>`).join('');
    for (let i = 0; i < ring.length; i++) {
      const a = ring[i], b = ring[(i + 1) % ring.length], s = clone(ph, scr);
      s.style.clipPath = `polygon(${x}px ${y}px,${a[0]}px ${a[1]}px,${b[0]}px ${b[1]}px)`;
      const cx = (x + a[0] + b[0]) / 3, cy = (y + a[1] + b[1]) / 3; s.style.transformOrigin = `${cx}px ${cy}px`; shards.push([s, cx - x, cy - y]);
    }
    ph.appendChild(svg); swap(scr, next);
    await new Promise(r => requestAnimationFrame(r)); svg.querySelectorAll('line').forEach(l => l.style.strokeDashoffset = 0);
    await S.wait(260); svg.style.transition = `opacity ${dur(200)}ms`; svg.style.opacity = 0;
    const v = shards.map(([s, dx, dy]) => { const m = Math.hypot(dx, dy) || 1; return [s, dx / m * (2 + Math.random() * 3), dy / m * 2 - 3 - Math.random() * 3, (Math.random() - .5) * 18]; });
    await frames(1000, t => { const T = t * 60; v.forEach(([s, vx, vy, vr]) => { s.style.transform = `translate(${vx * T}px,${vy * T + .5 * .55 * T * T}px) rotate(${vr * t * 40}deg) scale(${1 - t * .15})`; s.style.opacity = 1 - Math.max(0, t - .6) * 2.5; }); });
    shards.forEach(([s]) => s.remove()); svg.remove();
  },
  // a sun or moon rolls across, pulling the new theme behind it
  async roll(ph, scr, next, x, y, dark) {
    const c = clone(ph, scr, next), [W, H] = size(scr), r = 46;
    const ball = document.createElement('div'); ball.className = 'ovl';
    ball.style.cssText += `inset:auto;width:${r * 2}px;height:${r * 2}px;border-radius:50%;top:${H / 2 - r}px;left:0;display:grid;place-items:center;z-index:12;background:${dark ? 'radial-gradient(circle at 35% 35%,#f4f1e6,#b9b4a5)' : 'radial-gradient(circle at 40% 40%,#ffe066,#ff9f1c)'};box-shadow:0 0 ${dark ? 30 : 46}px ${dark ? '#fff6' : '#ffb703aa'}`;
    ball.innerHTML = `<span class="ms f" style="font-size:52px;color:${dark ? '#55524a' : '#fff8'}">${dark ? 'dark_mode' : 'light_mode'}</span>`;
    ph.appendChild(ball);
    await frames(1050, t => {
      const e = easeIO(t), bx = -r * 2 + (W + r * 4) * e, by = H / 2 - r - Math.sin(e * Math.PI) * H * .18;
      ball.style.transform = `translate(${bx}px,${by - (H / 2 - r)}px) rotate(${(bx / r) * 57}deg)`;
      const edge = bx + r; c.style.clipPath = `polygon(0 0,${edge - 30}px 0,${edge + 10}px ${by + r}px,${edge - 30}px ${H}px,0 ${H}px)`;
    });
    swap(scr, next); c.remove(); ball.remove();
  },
};
S.fun = fun;
S.funMotions = [
  ['splash', 'Paint splash', 'The new theme splashes out of your finger as a wobbly blob that settles into a circle.', 'Snapshot overlay; clip Path built each frame from 48 points, radius × (1 + wobble·sin(5θ + t)), wobble → 0. 800 ms.'],
  ['pixels', 'Pixel wave', 'Squares pop in outward from the tap, each with a tiny overshoot, like a dissolve.', 'One Path of rects added per frame (distance-delayed), drawn via clipPath on the new frame. 26 dp cells, 900 ms.'],
  ['blinds', 'Blinds', 'Twelve slats open top to bottom and the new theme shows through.', 'Path of 12 horizontal rects, each height eased with a stagger. 750 ms.'],
  ['peel', 'Sticker peel', 'The old theme peels off from the top corner with a folded, shaded flap.', 'Old bitmap clipped to the unpeeled half-plane; flap = peeled polygon mirrored across the fold line, filled with a gradient + shadow. 1 s.'],
  ['shatter', 'Shatter', 'Cracks shoot out from your tap, then the old screen falls apart in shards.', 'Old bitmap drawn N times, each clipped to a triangle fan from the tap point, with velocity + gravity + spin. 260 ms cracks, then 1 s fall.'],
  ['roll', 'Sun / moon roll', 'A sun (to light) or moon (to dark) rolls and bounces across, dragging the new theme behind it.', 'Animatable x on an arc; clip the new frame behind the ball edge; ball rotation = distance / radius. 1 s. Best for mode switches.'],
];
}
