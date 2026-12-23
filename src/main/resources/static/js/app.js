const $ = s => document.querySelector(s);
let providers = [], conversationId = null;

async function api(path, options = {}) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 125000);
  let r;
  try {
    r = await fetch(path, {
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      ...options,
      signal: controller.signal
    });
  } catch (error) {
    if (error.name === 'AbortError') {
      throw new Error('The request timed out. Check your connection and provider availability, then try again.');
    }
    throw new Error('Cannot reach the MultiMind backend. Start it with .\\mvnw.cmd spring-boot:run, then open http://localhost:8080.');
  } finally {
    clearTimeout(timeout);
  }
  if (r.status === 401) { location.href = 'login.html'; return; }
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(data.message || data.error || `Request failed (HTTP ${r.status}). Try again or check the backend logs.`);
  return data;
}
const setStatus = t => $('#status').textContent = t || '';

async function loadProviders() {
  try {
    providers = await api('/api/providers');
    const box = $('#providers'); box.textContent = '';
    if (!providers.length) { box.textContent = 'No providers connected yet.'; return; }
    providers.forEach(p => {
      const chip = document.createElement('div');
      chip.className = 'chip' + (p.enabled ? '' : ' off');
      const providerLabel = document.createElement('label');
      const cb = Object.assign(document.createElement('input'),
        { type: 'checkbox', disabled: !p.enabled, value: p.id });
      cb.style.width = 'auto';
      const name = document.createElement('span');
      name.textContent = p.name + (p.enabled ? ' · key configured' : ' · API key missing');
      const sel = document.createElement('select'); sel.dataset.provider = p.id;
      (p.models || []).forEach(m => sel.add(new Option(m, m)));
      providerLabel.append(cb, name);
      chip.append(providerLabel, sel);
      if (!p.enabled && p.setupUrl) {
        const setup = document.createElement('a');
        setup.href = p.setupUrl;
        setup.target = '_blank';
        setup.rel = 'noopener noreferrer';
        setup.textContent = 'Get key';
        setup.title = `Create a key for ${p.environmentVariable}`;
        chip.append(setup);
      }
      box.append(chip);
    });
  } catch (e) { $('#providers').textContent = 'Could not load provider configuration. ' + e.message; }
}
const selected = () => [...document.querySelectorAll('#providers input:checked')].map(cb => ({
  provider: cb.value,
  model: document.querySelector(`select[data-provider="${cb.value}"]`).value
}));

function makeCard(r) {
  const card = document.createElement('div');
  card.className = 'rcard' + (r.error ? ' error' : '');
  const h = document.createElement('h3');
  const title = document.createElement('span'); title.textContent = `${r.provider} · ${r.model}`;
  h.append(title);
  const body = document.createElement('div'); body.className = 'body';
  const meta = document.createElement('div'); meta.className = 'meta';
  if (r.loading) { h.append(Object.assign(document.createElement('div'), { className: 'spinner' })); }
  else if (r.error) body.textContent = r.error;
  else if (r.imageDataUrl) {
    const image = document.createElement('img');
    image.src = r.imageDataUrl;
    image.alt = r.prompt || 'AI-generated image';
    meta.textContent = `${r.latencyMs ?? '?'} ms`;
    card.append(h, image, meta); return card;
  }
  else {
    body.textContent = r.content;
    meta.textContent = `${r.latencyMs ?? '?'} ms · ${r.totalTokens ?? 'n/a'} tokens`;
    const pick = document.createElement('button'); pick.className = 'ghost'; pick.textContent = 'Prefer this';
    pick.onclick = () => { document.querySelectorAll('.rcard').forEach(c => c.classList.remove('picked')); card.classList.add('picked'); };
    card.append(h, body, meta, pick); return card;
  }
  card.append(h, body, meta); return card;
}

$('#generate').onclick = async () => {
  const prompt = $('#prompt').value.trim(), chosen = selected();
  if (!prompt) return setStatus('Enter a prompt first.');
  if (!chosen.length) return setStatus('Select at least one model.');
  setStatus(''); $('#judgeBox').classList.add('hidden');
  const grid = $('#responses'); grid.textContent = '';
  chosen.forEach(c => grid.append(makeCard({ ...c, loading: true })));
  $('#generate').disabled = true;
  try {
    const res = await api('/api/chat/compare', { method: 'POST', body: JSON.stringify({ conversationId, prompt, models: chosen }) });
    conversationId = res.conversationId;
    grid.textContent = ''; res.responses.forEach(r => grid.append(makeCard(r)));
    $('#judgeBtn').disabled = !res.responses.some(r => !r.error);
    loadHistory();
  } catch (e) { grid.textContent = ''; setStatus(e.message); }
  finally { $('#generate').disabled = false; }
};

$('#generateImage').onclick = async () => {
  const prompt = $('#prompt').value.trim();
  if (!prompt) return setStatus('Enter an image prompt first.');
  $('#judgeBox').classList.add('hidden');
  $('#judgeBtn').disabled = true;
  setStatus('Generating image with OpenAI…');
  const grid = $('#responses'); grid.textContent = '';
  grid.append(makeCard({ provider: 'OpenAI', model: 'Image generation', loading: true }));
  $('#generateImage').disabled = true;
  try {
    const image = await api('/api/images/generate', {
      method: 'POST',
      body: JSON.stringify({ prompt })
    });
    grid.textContent = '';
    grid.append(makeCard({ ...image, prompt }));
    setStatus('');
  } catch (e) {
    grid.textContent = '';
    setStatus(e.message);
  } finally {
    $('#generateImage').disabled = false;
  }
};

$('#judgeBtn').onclick = async () => {
  const chosen = selected(); if (!chosen.length) return setStatus('Select a model to act as judge.');
  setStatus('Judge is analysing…');
  try {
    const res = await api('/api/chat/judge', { method: 'POST', body: JSON.stringify({ conversationId, judge: chosen[0] }) });
    $('#judgeBody').textContent = res.finalAnswer + '\n\nWhy: ' + res.reasoning;
    $('#judgeBox').classList.remove('hidden'); setStatus('');
  } catch (e) { setStatus(e.message); }
};
$('#enhance').onclick = async () => {
  const prompt = $('#prompt').value.trim(); if (!prompt) return;
  const chosen = selected();
  if (!chosen.length) return setStatus('Select a configured model to enhance the prompt.');
  setStatus('Enhancing…');
  try {
    const res = await api('/api/prompts/enhance', { method: 'POST', body: JSON.stringify({ prompt, model: chosen[0] }) });
    $('#prompt').value = res.enhancedPrompt; setStatus('Edit the enhanced prompt before sending.');
  } catch (e) { setStatus(e.message); }
};

async function loadHistory(q = '') {
  try {
    const list = await api('/api/conversations' + (q ? '?q=' + encodeURIComponent(q) : ''));
    const box = $('#history'); box.textContent = '';
    list.forEach(c => {
      const b = document.createElement('button'); b.textContent = c.title;
      b.onclick = async () => {
        const full = await api('/api/conversations/' + c.id);
        conversationId = c.id; $('#prompt').value = full.lastPrompt || '';
        $('#responses').textContent = ''; full.responses.forEach(r => $('#responses').append(makeCard(r)));
      };
      box.append(b);
    });
  } catch (error) {
    const box = $('#history');
    box.textContent = 'History unavailable: ' + error.message;
  }
}
$('#search').oninput = e => loadHistory(e.target.value);
$('#newChat').onclick = () => { conversationId = null; $('#prompt').value = ''; $('#responses').textContent = ''; $('#judgeBox').classList.add('hidden'); };

$('#themeBtn').onclick = () => {
  const t = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
  document.documentElement.dataset.theme = t; localStorage.setItem('theme', t);
};
document.documentElement.dataset.theme = localStorage.getItem('theme') || 'dark';

loadProviders(); loadHistory();
