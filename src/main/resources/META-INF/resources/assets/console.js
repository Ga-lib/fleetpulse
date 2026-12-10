/*
 * FleetPulse operations console: a dependency-free page on top of the REST API.
 * Live fleet status, the incident queue (acknowledge / resolve, escalation countdowns) and each
 * incident's timeline. Every request is made as the signed-in operator, so a company only ever
 * sees its own devices. Refreshes every 3 seconds.
 */
(() => {
  'use strict';

  const app = document.getElementById('app');
  const drawer = document.getElementById('drawer');
  const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));

  let auth = null;
  try { auth = JSON.parse(sessionStorage.getItem('fleetpulse')); } catch { auth = null; }
  let timer = null;
  let openIncident = null;
  let busy = false;
  let serverSkewMs = 0;

  const now = () => Date.now() + serverSkewMs;
  function ago(iso) {
    if (!iso) return 'never';
    const s = Math.max(0, Math.round((now() - new Date(iso).getTime()) / 1000));
    if (s < 60) return `${s}s ago`;
    if (s < 3600) return `${Math.floor(s / 60)}m ${s % 60}s ago`;
    return `${Math.floor(s / 3600)}h ${Math.floor((s % 3600) / 60)}m ago`;
  }
  function until(iso) {
    const s = Math.round((new Date(iso).getTime() - now()) / 1000);
    if (s <= 0) return { text: 'escalating now', late: true };
    return { text: `escalates in ${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`, late: s < 30 };
  }
  const duration = (sec) => {
    if (sec == null) return '—';
    if (sec < 90) return `${Math.round(sec)} s`;
    if (sec < 5400) return `${(sec / 60).toFixed(1)} min`;
    return `${(sec / 3600).toFixed(1)} h`;
  };
  const time = (iso) => new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });

  function toast(text, isErr) {
    const el = document.createElement('div');
    el.className = `toast ${isErr ? 'err' : ''}`;
    el.textContent = text;
    document.getElementById('toasts').appendChild(el);
    setTimeout(() => el.remove(), 4500);
  }

  async function api(path, { method = 'GET', body } = {}) {
    const headers = { Accept: 'application/json', Authorization: `Basic ${auth.token}` };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    const res = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
    const date = res.headers.get('Date');
    if (date) serverSkewMs = new Date(date).getTime() - Date.now();
    const text = await res.text();
    const data = text ? JSON.parse(text) : null;
    if (!res.ok) {
      const err = new Error(data?.detail || `Request failed (${res.status})`);
      err.status = res.status;
      throw err;
    }
    return data;
  }

  // ---------- sign in ----------

  const DEMO = [
    { user: 'bengal.ops', label: 'Bengal Vending Co.', what: 'vending machines and cash recyclers in Dhaka, Chattogram, Sylhet' },
    { user: 'metro.ops', label: 'Metro Kiosk Systems', what: 'ticket and information kiosks at Dhaka Metro Rail stations' }
  ];

  function login() {
    clearInterval(timer);
    drawer.hidden = true;
    app.innerHTML = `
      <div class="login"><form id="f">
        <div class="brand"><img src="assets/favicon.svg" alt="">FleetPulse</div>
        <h1>Operations console</h1>
        <label>Username<input name="u" value="bengal.ops" autocomplete="username" required></label>
        <label>Password<input name="p" type="password" value="ops-secret" autocomplete="current-password" required></label>
        <button class="btn primary" type="submit">Sign in</button>
        <div class="quick">
          <span class="note">Two demo companies share this platform. Each sees only its own fleet:</span>
          ${DEMO.map((d) => `<button type="button" class="btn" data-user="${d.user}"><b>${esc(d.label)}</b><br>
            <span class="muted" style="font-weight:400;font-size:12px">${esc(d.what)}</span></button>`).join('')}
        </div>
      </form></div>`;
    const form = document.getElementById('f');
    const go = async (u, p) => {
      auth = { token: btoa(`${u}:${p}`) };
      try {
        const me = await api('/api/v1/me');
        auth.me = me;
        sessionStorage.setItem('fleetpulse', JSON.stringify(auth));
        shell();
      } catch (e) {
        auth = null;
        toast(e.status === 401 ? 'Wrong username or password.' : e.message, true);
      }
    };
    form.addEventListener('submit', (e) => {
      e.preventDefault();
      go(form.u.value.trim(), form.p.value);
    });
    form.querySelectorAll('[data-user]').forEach((b) => b.addEventListener('click', () => go(b.dataset.user, 'ops-secret')));
  }

  // ---------- main screen ----------

  function shell() {
    app.innerHTML = `
      <div class="top">
        <div class="brand"><img src="assets/favicon.svg" alt="">FleetPulse</div>
        <span class="tenant">${esc(auth.me.tenantName)}</span>
        <div class="spacer"></div>
        <span class="live"><i></i>Live · refreshes every 3 s</span>
        <span class="muted">${esc(auth.me.displayName)} · <button class="link" id="out">sign out</button></span>
        <a class="btn" href="/q/swagger-ui" target="_blank" rel="noopener">API docs</a>
      </div>
      <main>
        <section class="kpis" id="kpis"></section>
        <section class="grid">
          <div class="panel"><div class="head"><h2>Incident queue</h2>
            <span class="muted">Open and acknowledged, most urgent first. Unacknowledged incidents escalate on a timer.</span></div>
            <div id="incidents"></div></div>
          <div class="panel"><div class="head"><h2>Fleet</h2><span class="muted" id="fleetNote"></span></div>
            <div class="devices" id="devices"></div></div>
        </section>
      </main>`;
    document.getElementById('out').addEventListener('click', () => {
      sessionStorage.removeItem('fleetpulse');
      auth = null;
      login();
    });
    refresh();
    clearInterval(timer);
    timer = setInterval(refresh, 3000);
  }

  async function refresh() {
    if (!auth || busy) return;
    try {
      const [ov, incidents, devices] = await Promise.all([
        api('/api/v1/overview'), api('/api/v1/incidents'), api('/api/v1/devices')]);
      renderKpis(ov);
      renderIncidents(incidents);
      renderDevices(devices);
      if (openIncident) showIncident(openIncident, true);
    } catch (e) {
      if (e.status === 401) {
        sessionStorage.removeItem('fleetpulse');
        login();
      }
    }
  }

  function renderKpis(o) {
    const s = o.devicesByStatus;
    const a = o.activeBySeverity;
    const active = a.P1 + a.P2 + a.P3;
    document.getElementById('kpis').innerHTML = `
      <div class="kpi"><div class="label">Devices online</div>
        <div class="value" style="color:var(--ok)">${s.ONLINE}<span class="muted" style="font-size:15px"> / ${o.devices}</span></div>
        <div class="sub">${s.PENDING ? `${s.PENDING} waiting for first heartbeat` : 'reporting normally'}</div></div>
      <div class="kpi"><div class="label">Degraded</div><div class="value" style="color:var(--warn)">${s.DEGRADED}</div>
        <div class="sub">reporting a fault code</div></div>
      <div class="kpi"><div class="label">Offline</div><div class="value" style="color:var(--bad)">${s.OFFLINE}</div>
        <div class="sub">missed heartbeats</div></div>
      <div class="kpi"><div class="label">Active incidents</div><div class="value">${active}</div>
        <div class="chips"><span class="sev P1">P1 ${a.P1}</span><span class="sev P2">P2 ${a.P2}</span><span class="sev P3">P3 ${a.P3}</span></div></div>
      <div class="kpi"><div class="label">Unacknowledged</div><div class="value" style="color:${o.unacknowledged ? 'var(--bad)' : 'var(--text)'}">${o.unacknowledged}</div>
        <div class="sub">${o.escalated} escalated past L1</div></div>
      <div class="kpi"><div class="label">MTTA · MTTR (7 days)</div><div class="value" style="font-size:20px;margin-top:8px">${duration(o.mttaSeconds)} · ${duration(o.mttrSeconds)}</div>
        <div class="sub">${o.openedLast24h} incidents in 24 h</div></div>`;
  }

  function renderIncidents(list) {
    const el = document.getElementById('incidents');
    if (!list.length) {
      el.innerHTML = '<div class="empty">No active incidents. Every device is healthy.</div>';
      return;
    }
    el.innerHTML = list.map((i) => {
      const cd = i.status === 'OPEN' && i.nextEscalationAt ? until(i.nextEscalationAt) : null;
      return `<div class="incident" data-id="${i.id}">
        <div class="row"><span class="sev ${i.severity}">${i.severity}</span><span class="title">${esc(i.title)}</span></div>
        <div class="row meta">
          <span class="pill ${i.status}">${i.status}</span>
          <span class="lvl ${i.escalationLevel > 1 ? 'up' : ''}">L${i.escalationLevel}</span>
          <span>${esc(i.status === 'ACKNOWLEDGED' ? `owned by ${i.acknowledgedBy}` : i.assignedTo)}</span>
          <span>· ${esc(i.deviceExternalId)} · opened ${ago(i.openedAt)}</span>
          ${cd ? `<span class="countdown ${cd.late ? 'late' : ''}">· ${cd.text}</span>` : ''}
          <span class="actions">
            ${i.status === 'OPEN' ? `<button class="btn ack sm" data-act="acknowledge" data-id="${i.id}">Acknowledge</button>` : ''}
            <button class="btn res sm" data-act="resolve" data-id="${i.id}">Resolve</button>
          </span>
        </div></div>`;
    }).join('');
    el.querySelectorAll('.incident').forEach((row) => row.addEventListener('click', (e) => {
      if (e.target.closest('button')) return;
      showIncident(Number(row.dataset.id));
    }));
    el.querySelectorAll('[data-act]').forEach((b) => b.addEventListener('click', () => act(Number(b.dataset.id), b.dataset.act, '', b)));
  }

  function renderDevices(list) {
    const note = document.getElementById('fleetNote');
    note.textContent = `${list.length} devices`;
    const order = { OFFLINE: 0, DEGRADED: 1, PENDING: 2, ONLINE: 3 };
    const sorted = [...list].sort((a, b) => order[a.status] - order[b.status] || a.name.localeCompare(b.name));
    document.getElementById('devices').innerHTML = sorted.map((d) => `
      <div class="dev ${d.status}">
        <div class="line" style="margin:0"><span class="st ${d.status}">${d.status}</span><span class="mono">${esc(d.externalId)}</span></div>
        <div class="name">${esc(d.name)}${d.critical ? ' <span class="sev P1" title="Critical device: outages are P1">!</span>' : ''}</div>
        <div class="loc">${esc(d.location)}</div>
        <div class="line"><span>seen ${ago(d.lastSeenAt)}</span><span>${d.temperatureC != null ? `${d.temperatureC} °C` : ''}</span></div>
        ${d.lastErrorCode ? `<div class="line"><span class="code mono">${esc(d.lastErrorCode)}</span></div>` : ''}
      </div>`).join('');
  }

  async function act(id, action, note, button) {
    if (button) button.disabled = true;
    busy = true;
    try {
      const r = await api(`/api/v1/incidents/${id}/${action}`, { method: 'POST', body: { note: note || null } });
      toast(`Incident #${id} ${r.incident.status.toLowerCase()}.`);
      const noteBox = drawer.querySelector('#note');
      if (noteBox) noteBox.value = '';
    } catch (e) {
      toast(e.message, true);
    } finally {
      busy = false;
      refresh();
    }
  }

  // ---------- incident drawer ----------

  async function showIncident(id, quiet) {
    openIncident = id;
    let d;
    try {
      d = await api(`/api/v1/incidents/${id}`);
    } catch (e) {
      if (!quiet) toast(e.message, true);
      return;
    }
    if (openIncident !== id) return;
    const typing = drawer.querySelector('textarea');
    // keep an unsent note only while the same incident refreshes, never when another one is opened
    const draft = quiet && typing ? typing.value : '';
    if (quiet && typing && document.activeElement === typing) {
      drawer.querySelector('.timeline').innerHTML = timeline(d.timeline);
      return;
    }
    const i = d.incident;
    drawer.hidden = false;
    drawer.innerHTML = `
      <div class="head">
        <div style="display:flex;gap:8px;align-items:center"><span class="sev ${i.severity}">${i.severity}</span>
          <span class="pill ${i.status}">${i.status}</span><span class="lvl ${i.escalationLevel > 1 ? 'up' : ''}">L${i.escalationLevel}</span>
          <span class="spacer"></span><button class="link" id="close">close</button></div>
        <div style="font-weight:700;font-size:16px">#${i.id} · ${esc(i.title)}</div>
      </div>
      <div class="body">
        <dl class="facts">
          <dt>Device</dt><dd>${esc(i.deviceName)} <span class="mono muted">${esc(i.deviceExternalId)}</span></dd>
          <dt>Location</dt><dd>${esc(i.location)}</dd>
          <dt>Type</dt><dd>${esc(i.type)}${i.errorCode ? ` · <span class="mono code">${esc(i.errorCode)}</span>` : ''}</dd>
          <dt>Responsible</dt><dd>${esc(i.status === 'OPEN' ? i.assignedTo : (i.acknowledgedBy || i.resolvedBy || '—'))}</dd>
          <dt>Opened</dt><dd>${time(i.openedAt)} (${ago(i.openedAt)})</dd>
          ${i.status === 'OPEN' && i.nextEscalationAt ? `<dt>Escalation</dt><dd class="countdown">${until(i.nextEscalationAt).text}</dd>` : ''}
        </dl>
        ${i.status !== 'RESOLVED' ? `
          <textarea id="note" placeholder="Note (e.g. 'Technician dispatched, ETA 20 min')">${esc(draft)}</textarea>
          <div style="display:flex;gap:8px">
            ${i.status === 'OPEN' ? '<button class="btn ack" data-a="acknowledge">Acknowledge</button>' : ''}
            <button class="btn res" data-a="resolve">Resolve</button>
          </div>` : ''}
        <div><div class="muted" style="font-size:12px;margin-bottom:8px">Timeline</div>
          <ul class="timeline">${timeline(d.timeline)}</ul></div>
      </div>`;
    drawer.querySelector('#close').addEventListener('click', () => {
      openIncident = null;
      drawer.hidden = true;
    });
    drawer.querySelectorAll('[data-a]').forEach((b) => b.addEventListener('click', () => {
      act(id, b.dataset.a, drawer.querySelector('#note')?.value, b);
    }));
  }

  const timeline = (events) => events.map((e) => `
    <li class="${esc(e.kind)}"><div class="when">${time(e.at)} · ${esc(e.actor)}</div>
      <div class="what">${esc(e.kind.replace(/_/g, ' ').toLowerCase())}</div><div>${esc(e.message)}</div></li>`).join('');

  if (auth?.me) shell(); else login();
})();
