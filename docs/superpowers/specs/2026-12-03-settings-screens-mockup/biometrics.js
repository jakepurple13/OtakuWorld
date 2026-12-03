{
const { ms, sw, it, grp, hdr, phone, prop, plays, wait } = S;
const css = `<style>
.lockhero{display:flex;flex-direction:column;align-items:center;text-align:center;padding:22px 16px 18px}
.lockorb{width:104px;height:104px;border-radius:36px;background:var(--pc);color:var(--opc);display:grid;place-items:center;margin-bottom:12px;transition:all calc(.45s*var(--slow)) cubic-bezier(.34,1.4,.64,1)}
.lockorb .ms{font-size:52px;color:var(--opc)}
.off .lockorb{background:var(--s3);border-radius:52px}
.off .lockorb .ms{color:var(--onv)}
.lockhero h4{margin:0;font-size:22px;font-weight:500}
.lockhero p{margin:4px 0 0;color:var(--onv);font-size:13px;max-width:26ch}
.fp{position:relative;width:88px;height:88px;border-radius:50%;margin:6px auto 10px;display:grid;place-items:center;background:var(--sc);color:var(--osc);cursor:pointer;border:0;overflow:hidden;transition:background calc(.3s*var(--slow))}
.fp .ms{font-size:48px;transition:transform calc(.3s*var(--slow)) cubic-bezier(.34,1.5,.64,1)}
.fp::after{content:'';position:absolute;left:0;right:0;height:3px;background:var(--p);top:-4px;opacity:0}
.fp.scan::after{animation:scan calc(.9s*var(--slow)) ease-in-out 2;opacity:1}
@keyframes scan{0%{top:10%}50%{top:88%}100%{top:10%}}
.fp.ok{background:#1e8e3e;color:#fff}
.fp.bad{background:var(--ec);color:var(--oec);animation:shake calc(.4s*var(--slow))}
@keyframes shake{20%,60%{transform:translateX(-7px)}40%,80%{transform:translateX(7px)}}
.testmsg{text-align:center;font-size:13px;color:var(--onv);min-height:18px}
.opt{display:flex;gap:12px;align-items:flex-start;padding:14px 16px;cursor:pointer}
.opt .rad{flex:none;width:20px;height:20px;border-radius:50%;border:2px solid var(--onv);margin-top:2px;position:relative}
.opt.sel .rad{border-color:var(--p)}
.opt.sel .rad::after{content:'';position:absolute;inset:3px;border-radius:50%;background:var(--p)}
.opt .ttl{font-size:15.5px}
.opt .st{font-size:13px;color:var(--onv)}
.opt.sel{background:var(--pc)!important;color:var(--opc)}
.opt.sel .st{color:var(--opc)}
.opt.na{opacity:.55}
.lockpv{height:210px;border-radius:28px;background:var(--s1);position:relative;overflow:hidden;margin-bottom:14px}
.lockpv .app{position:absolute;inset:18px 18px auto;display:flex;flex-direction:column;align-items:center;gap:6px;color:var(--onv);font-size:12px}
.lockpv .app b{width:46px;height:46px;border-radius:14px;background:var(--p);display:block}
.lockpv .prompt{position:absolute;left:12px;right:12px;bottom:12px;background:var(--s3);border-radius:20px;padding:12px;display:flex;align-items:center;gap:12px;transition:transform calc(.38s*var(--slow)) cubic-bezier(.2,.9,.25,1.15),opacity calc(.2s*var(--slow))}
.lockpv .prompt .ms{font-size:34px;color:var(--p)}
.lockpv .prompt.out{transform:translateY(120%);opacity:0}
.lockpv .pinrow{display:flex;gap:6px;margin-top:4px}
.lockpv .pinrow i{width:10px;height:10px;border-radius:50%;background:var(--ol)}
</style>`;

const methods = (na) => grp(
  it({ i: 'fingerprint', t: 'Fingerprint or face', s: `Strong biometrics (Class 3)<br>${na ? '<span class="pill warn">' + ms('error') + 'Not set up · Set up ›</span>' : '<span class="pill">' + ms('check') + 'Ready</span>'}`, tr: sw(!na, 'data-k="bio"'), c: 'm-bio' }),
  it({ i: 'pin', t: 'PIN, pattern or password', s: 'Your phone\'s screen lock<br><span class="pill">' + ms('check') + 'Ready</span>', tr: sw(false, 'data-k="pin"') }),
);
const testCard = id => `<div class="card" style="text-align:center"><div style="font-weight:500;margin-bottom:2px">Try it</div><div class="testmsg" style="margin-bottom:6px">Make sure the lock works before you rely on it</div>
  <button class="fp" id="${id}">${ms('fingerprint')}</button><div class="testmsg" data-res>Tap to test</div></div>`;

const A = phone({ id: 'bioA', title: 'App lock', body: `
  <div class="card lockhero" data-hero>${'<div class="lockorb">' + ms('lock', 1) + '</div>'}<h4 data-ht>App lock is on</h4><p data-hs>Asks for your fingerprint or face when MangaWorld opens</p></div>
  ${hdr('Unlock with')}${methods(false)}
  ${testCard('fpA')}` });

const opts = [
  ['off', 'Off', 'Anyone with your phone can open the app', 'lock_open'],
  ['bio', 'Fingerprint or face', 'Strong biometrics only', 'fingerprint'],
  ['both', 'Fingerprint, face or PIN', 'Falls back to your screen lock', 'enhanced_encryption'],
  ['pin', 'PIN, pattern or password', 'Your phone\'s screen lock only', 'pin'],
];
const B = phone({ id: 'bioB', title: 'App lock', tb: `<button class="ib" data-test>${S.ms('science')}</button>`, body: `
  <div class="lockpv"><div class="app"><b></b>MangaWorld</div>
    <div class="prompt" data-pr>${ms('fingerprint')}<div><div style="font-weight:500">Unlock MangaWorld</div><div class="st" style="font-size:12px;color:var(--onv)">Touch the fingerprint sensor</div></div></div></div>
  <div class="grp" data-opts>${opts.map(([v, t, s]) => `<div class="opt${v === 'bio' ? ' sel' : ''}" data-v="${v}"><span class="rad"></span><div><div class="ttl">${t}</div><div class="st">${s}</div></div></div>`).join('')}</div>
  <button class="btn out" style="width:100%;justify-content:center" data-test>${ms('science')}Test the lock</button>
  <div class="testmsg" data-res style="margin-top:8px"></div>` });

const C = phone({ id: 'bioC', title: 'Privacy & Security', body: `
  ${hdr('App lock')}
  ${grp(it({ i: 'lock', t: 'Lock the app', s: 'Ask to unlock when MangaWorld opens', tr: sw(true, 'data-master') }))}
  <div class="expand on" data-more><div>${methods(false)}${grp(it({ i: 'science', t: 'Test the lock', s: 'Last test: passed', tr: `<span class="ms f" style="color:#1e8e3e" data-tri>check_circle</span>`, a: 'data-tst' }))}</div></div>
  ${hdr('Browsing')}
  ${grp(it({ i: 'visibility_off', t: 'Incognito sources', s: '2 sources skip history', tr: ms('chevron_right') }))}
  ${hdr('Usage & crash data')}
  ${grp(it({ i: 'query_stats', t: 'Share usage analytics', tr: sw(true) }), it({ i: 'bug_report', t: 'Send crash reports', tr: sw(true) }), it({ i: 'description', t: 'Full details', s: 'Include device and app state', tr: sw(false) }))}` });

S.screens.push({
  id: 'biometrics', tab: 'Biometrics',
  html: css + `<div class="intro"><div><h2>Biometrics</h2><p>Today it's a Legend card, two switches titled by the system's strings, and a Test row with a tri-state checkbox. The warning icon means "not set up" but you have to read the legend to know that.</p><p>All three proposals put the state in words, show "not set up" right on the row with a way to fix it, and make testing a real moment.</p></div>
    <div class="today"><b>Settings kept</b><ul><li>Strong biometrics switch (<code>useStrongSecurity</code>)</li><li>Device credential switch (<code>useDeviceCredentials</code>)</li><li>Test biometrics</li><li>Desktop: test only (no method rows)</li></ul></div></div>
    <div class="appsw"><span>Preview state</span><button data-na>Fingerprint not set up</button></div>
    <div class="props">${[
      prop({ k: 'A', name: 'Status hero', rec: 'Chosen', pitch: 'A hero card says whether the lock is on in plain words. Method rows carry their own "Ready" or "Not set up" pill. Testing is a big fingerprint button.', html: A,
        mo: [{ t: 'Hero orb morphs square→circle and dims when both switches go off', api: 'animateDpAsState on RoundedCornerShape + animateColorAsState, MaterialTheme.motionScheme.defaultSpatialSpec()' },
             { t: 'Test: scan line sweeps, then check (pass) or shake (fail)', api: 'rememberInfiniteTransition for scan; Animatable offset keyframes for shake; AnimatedContent icon swap', play: 'bioA' }],
        notes: ['Hero text from the two booleans: none = off, bio, PIN, or both', '"Not set up" pill opens <code>Settings.ACTION_BIOMETRIC_ENROLL</code>', 'Desktop: hero + Try it only (Touch ID / Windows Hello)'] }),
      prop({ k: 'B', name: 'One choice', pitch: 'The two switches become one radio list of four plain choices. A mini lock screen above shows exactly what you\'ll see when the app opens.', html: B,
        mo: [{ t: 'Prompt card slides out and back with the new method', api: 'AnimatedContent(targetState = choice) with slideInVertically + fadeIn, spring(dampingRatio = 0.8f)', play: 'bioB' }],
        notes: ['Off = both false, Fingerprint = strong only, PIN = credential only, Both = both', 'A choice that is not set up stays tappable and routes to system enroll', 'Test lives in the top bar and as a button'] }),
      prop({ k: 'C', name: 'Fold into Privacy & Security', pitch: 'No separate screen. App lock becomes the first section of Privacy & Security, with methods unfolding under one "Lock the app" switch.', html: C,
        mo: [{ t: 'Method rows unfold under the master switch', api: 'AnimatedVisibility(expandVertically(Alignment.Top) + fadeIn) inside the LazyColumn item' }],
        notes: ['Removes <code>Screen.SecuritySettings</code> and one tap', 'Master switch is new: off clears both booleans, on restores the last pair', 'Works with A or B\'s method UI inside it'] }),
    ].join('')}</div>`,
  init(root) {
    const hero = root.querySelector('#bioA [data-hero]');
    root.querySelector('#bioA').addEventListener('flip', () => {
      const bio = root.querySelector('#bioA [data-k=bio]').classList.contains('on'), pin = root.querySelector('#bioA [data-k=pin]').classList.contains('on');
      hero.classList.toggle('off', !bio && !pin);
      hero.querySelector('.lockorb .ms').textContent = bio || pin ? 'lock' : 'lock_open';
      hero.querySelector('[data-ht]').textContent = bio || pin ? 'App lock is on' : 'App lock is off';
      hero.querySelector('[data-hs]').textContent = bio && pin ? 'Asks for fingerprint, face or your PIN when MangaWorld opens' : bio ? 'Asks for your fingerprint or face when MangaWorld opens' : pin ? 'Asks for your PIN, pattern or password when MangaWorld opens' : 'Anyone with your phone can open MangaWorld';
    });
    let pass = true;
    const runFp = async () => {
      const b = root.querySelector('#fpA'), r = b.parentElement.querySelector('[data-res]');
      b.className = 'fp scan'; r.textContent = 'Scanning…'; await wait(1800);
      b.className = 'fp ' + (pass ? 'ok' : 'bad'); b.querySelector('.ms').textContent = pass ? 'check' : 'close';
      r.textContent = pass ? 'Unlocked. The lock works.' : 'Didn\'t match. Try again.'; pass = !pass;
      await wait(1600); b.className = 'fp'; b.querySelector('.ms').textContent = 'fingerprint';
    };
    root.querySelector('#fpA').onclick = runFp; plays.bioA = runFp;
    const pr = root.querySelector('#bioB [data-pr]');
    const P = { off: ['lock_open', 'Opens right away', 'No lock'], bio: ['fingerprint', 'Unlock MangaWorld', 'Touch the fingerprint sensor'], both: ['fingerprint', 'Unlock MangaWorld', 'Fingerprint, face, or Use PIN'], pin: ['pin', 'Unlock MangaWorld', '<span class="pinrow"><i></i><i></i><i></i><i></i></span>'] };
    const setB = async v => {
      pr.classList.add('out'); await wait(220);
      const [i, t, s] = P[v]; pr.innerHTML = `${ms(i)}<div><div style="font-weight:500">${t}</div><div class="st" style="font-size:12px;color:var(--onv)">${s}</div></div>`;
      pr.classList.remove('out');
    };
    root.querySelector('#bioB [data-opts]').addEventListener('click', e => {
      const o = e.target.closest('.opt'); if (!o) return;
      o.parentElement.querySelectorAll('.opt').forEach(x => x.classList.toggle('sel', x === o)); setB(o.dataset.v);
    });
    let cyc = 0; plays.bioB = () => { const vs = ['both', 'pin', 'off', 'bio']; root.querySelector(`#bioB .opt[data-v=${vs[cyc++ % 4]}]`).click(); };
    root.querySelectorAll('#bioB [data-test]').forEach(b => b.onclick = async () => { const r = root.querySelector('#bioB [data-res]'); r.textContent = 'Prompt shown… passed ✓'; await wait(2000); r.textContent = ''; });
    root.querySelector('#bioC').addEventListener('flip', e => { if (e.target.matches('[data-master]')) root.querySelector('#bioC [data-more]').classList.toggle('on', e.detail); });
    root.querySelector('[data-na]').onclick = e => {
      const on = e.currentTarget.classList.toggle('on');
      root.querySelectorAll('#bioA .m-bio, #bioC .m-bio').forEach(r => {
        r.querySelector('.st').innerHTML = 'Strong biometrics (Class 3)<br>' + (on ? '<span class="pill warn">' + ms('error') + 'Not set up · Set up ›</span>' : '<span class="pill">' + ms('check') + 'Ready</span>');
      });
      root.querySelectorAll('#bioB .opt[data-v=bio], #bioB .opt[data-v=both]').forEach(o => { o.classList.toggle('na', on); o.querySelector('.st').innerHTML = on ? '<span class="pill warn">' + ms('error') + 'Not set up · Set up ›</span>' : (o.dataset.v === 'bio' ? 'Strong biometrics only' : 'Falls back to your screen lock'); });
    };
  },
});
}
