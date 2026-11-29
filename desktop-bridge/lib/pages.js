'use strict';

function escapeHtml(value) {
  return String(value == null ? '' : value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function layout(title, body, script) {
  return '<!doctype html><html lang="en"><head><meta charset="utf-8">' +
    '<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">' +
    '<meta name="color-scheme" content="dark"><title>' + escapeHtml(title) + '</title>' +
    '<style>:root{color-scheme:dark}*{box-sizing:border-box}body{margin:0;min-height:100vh;background:#08080d;color:#f3f3f8;font:16px/1.55 system-ui,-apple-system,Segoe UI,sans-serif;display:grid;place-items:center;padding:24px}main{width:100%;max-width:430px;background:#13131c;border:1px solid #2a2a38;border-radius:22px;padding:26px;box-shadow:0 22px 70px #0009}.logo{display:flex;align-items:center;gap:11px;margin-bottom:20px}.mark{width:38px;height:38px;border-radius:12px;background:#2b2f72;display:grid;place-items:center;font-weight:800;font-size:20px;color:#fff}h1{font-size:21px;line-height:1.25;margin:0}.sub,p{color:#a4a4b8;font-size:14px}p{margin:14px 0}.sub{margin-top:5px}label{display:block;font-size:13px;color:#a4a4b8;margin:20px 0 7px}input{width:100%;padding:13px 14px;border-radius:13px;border:1px solid #2a2a38;background:#0c0c13;color:#f3f3f8;font:inherit;outline:none}button{width:100%;margin-top:14px;padding:13px 16px;border:0;border-radius:13px;background:#7c8cff;color:#070710;font:inherit;font-weight:750;cursor:pointer}.status{min-height:22px;margin-top:12px;font-size:13px;color:#a4a4b8}.error{color:#ff7b88}.meta{border-top:1px solid #2a2a38;margin-top:20px;padding-top:15px;font-size:12px;color:#a4a4b8}code{color:#cfd3ff}a{color:#cfd3ff}@media(max-width:380px){main{padding:20px;border-radius:18px}}</style></head><body><main>' + body + '</main>' +
    (script ? '<script>' + script + '</script>' : '') + '</body></html>';
}

function landingPage(backendLabel) {
  const body = '<div class="logo"><div class="mark">D</div><div><h1>DeepAI Code Remote</h1><div class="sub">Secure bridge is running</div></div></div>' +
    '<p>Scan the pairing QR in the Android app, or paste the bridge token below. The token is never sent in a URL.</p>' +
    '<form id="pair"><label for="token">Bridge token</label><input id="token" type="password" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="Paste the token from the QR payload"><button id="go" type="submit">Open workspace</button><div id="status" class="status"></div></form>' +
    '<div class="meta">Workspace backend: <code>' + escapeHtml(backendLabel || '127.0.0.1:3773') + '</code><br>Protected by a local bridge session.</div>';
  const script = 'const form=document.getElementById("pair"),input=document.getElementById("token"),go=document.getElementById("go"),out=document.getElementById("status");' +
    'form.addEventListener("submit",async(e)=>{e.preventDefault();const token=input.value.trim();if(!token){out.className="status error";out.textContent="Enter the bridge token.";return}go.disabled=true;out.className="status";out.textContent="Checking...";try{const r=await fetch("/__bridge/session",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({token})});if(!r.ok)throw new Error(r.status===429?"Too many attempts. Wait and retry.":"The token was not accepted.");location.replace("/")}catch(err){out.className="status error";out.textContent=err.message||"Connection failed.";go.disabled=false}});' +
    'input.focus();';
  return layout('DeepAI Code Remote', body, script);
}

function connectPage() {
  const body = '<div class="logo"><div class="mark">D</div><div><h1>Connecting</h1><div class="sub">Opening the secure workspace</div></div></div>' +
    '<p>Verifying this device with the local bridge...</p><div id="status" class="status">Please wait.</div>' +
    '<div class="meta">If this screen does not continue, scan the QR again from the bridge terminal.</div>';
  const script = 'const raw=location.hash.replace(/^#/,"");const params=new URLSearchParams(raw);const token=(params.get("token")||raw).trim();const out=document.getElementById("status");' +
    'if(!token){out.className="status error";out.textContent="The pairing token is missing. Scan the QR again."}else{fetch("/__bridge/session",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({token})}).then(r=>{if(!r.ok)throw new Error(r.status===429?"Too many attempts. Wait and retry.":"The token was not accepted.");location.replace("/")}).catch(err=>{out.className="status error";out.textContent=err.message||"Connection failed."})}';
  return layout('Connecting - DeepAI Code Remote', body, script);
}

function setupPage(message) {
  const detail = message ? '<p>' + escapeHtml(message) + '</p>' : '';
  const body = '<div class="logo"><div class="mark">D</div><div><h1>Desktop authentication needed</h1><div class="sub">The bridge is running, but the desktop session is not ready.</div></div></div>' +
    '<p>Keep DeepAI Code open on the computer. The bridge normally discovers the desktop session automatically through its local debugging port.</p>' +
    '<p>If discovery is blocked, add <code>DEEPAI_BACKEND_TOKEN</code> to <code>desktop-bridge/.env</code> using an official desktop pairing link or token, then restart the bridge.</p>' + detail +
    '<button onclick="location.reload()">Retry desktop connection</button>' +
    '<div class="meta">No secret is shown on this page. Check the bridge terminal for diagnostics.</div>';
  return layout('Desktop authentication needed', body, '');
}

function errorPage(title, message) {
  const body = '<div class="logo"><div class="mark">D</div><div><h1>' + escapeHtml(title) + '</h1><div class="sub">DeepAI Code Remote</div></div></div><p>' + escapeHtml(message) + '</p><button onclick="location.reload()">Retry</button>';
  return layout(title, body, '');
}

function pairingPage(qrCode) {
  const body = '<div class="logo"><div class="mark">D</div><div><h1>Pair this desktop</h1><div class="sub">Local-only pairing view</div></div></div>' +
    '<p>Scan this QR from the Android app. It contains the bridge token and the current local, Tailscale, and tunnel addresses.</p>' +
    '<pre style="background:#fff;color:#000;padding:14px;border-radius:12px;overflow:auto;font:9px/1.05 ui-monospace,SFMono-Regular,Consolas,monospace">' + escapeHtml(qrCode) + '</pre>' +
    '<div class="meta">This page is available only from the computer itself. It is not exposed through the tunnel.</div>';
  return layout('Pairing - DeepAI Code Remote', body, '');
}

module.exports = { landingPage, connectPage, setupPage, errorPage, pairingPage, escapeHtml };