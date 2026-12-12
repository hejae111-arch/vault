package com.example.util

internal object LaptopPortalHtml {

    fun buildHtmlPage(deviceLabel: String = "Mike Vault"): String {
        val safeTitle = deviceLabel
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
        return """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>$safeTitle (Phone) — Laptop Sender</title>
  <style>
    :root {
      color-scheme: dark;
      --bg: #070d16;
      --surface: #0f1a29;
      --surface-2: #152438;
      --border: #253a54;
      --accent: #00e5ff;
      --accent-2: #4ef2b8;
      --warn: #ffbe55;
      --err: #ff6b7a;
      --text: #eef6ff;
      --muted: #93acc7;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      min-height: 100vh;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
      background: radial-gradient(circle at top right, #102a42 0%, var(--bg) 52%);
      color: var(--text);
      padding: 24px 16px 48px;
    }
    .wrap { max-width: 720px; margin: 0 auto; }
    .hero {
      display: flex; align-items: center; justify-content: space-between;
      gap: 16px; flex-wrap: wrap; margin-bottom: 18px;
    }
    .brand { display: flex; align-items: center; gap: 12px; }
    .logo {
      width: 44px; height: 44px; border-radius: 12px;
      background: linear-gradient(135deg, var(--accent), var(--accent-2));
      color: #031018; font-weight: 800; font-size: 19px;
      display: flex; align-items: center; justify-content: center;
      box-shadow: 0 8px 24px rgba(0, 229, 255, 0.25);
    }
    h1 { margin: 0; font-size: 21px; letter-spacing: -0.02em; }
    .sub { margin: 3px 0 0; font-size: 13px; color: var(--muted); }
    .pill {
      display: inline-flex; align-items: center; gap: 7px;
      padding: 6px 12px; border-radius: 999px; font-size: 12px; font-weight: 600;
      background: rgba(78, 242, 184, 0.12); color: var(--accent-2);
      border: 1px solid rgba(78, 242, 184, 0.35);
    }
    .dot { width: 8px; height: 8px; border-radius: 50%; background: var(--accent-2); }
    .card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 18px;
      padding: 20px;
      box-shadow: 0 18px 42px rgba(0, 0, 0, 0.35);
    }
    .pin-bar {
      display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap;
      background: var(--surface-2); border: 1px solid var(--border);
      border-radius: 12px; padding: 12px 14px; margin-bottom: 16px;
    }
    .pin-bar label { font-size: 13px; font-weight: 600; color: var(--text); }
    .pin-bar small { display: block; font-size: 12px; color: var(--muted); font-weight: 400; margin-top: 2px; }
    .pin-input {
      width: 112px; text-align: center; letter-spacing: 0.28em; font-size: 18px; font-weight: 700;
      padding: 9px 10px; border-radius: 10px; border: 1px solid var(--accent);
      background: #09131f; color: var(--accent); outline: none;
    }
    .tabs {
      display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px;
      background: #0a1421; padding: 5px; border-radius: 13px; border: 1px solid var(--border);
      margin-bottom: 16px;
    }
    .tab {
      border: 1px solid transparent; background: transparent; color: var(--muted);
      padding: 10px 8px; border-radius: 9px; font-size: 13px; font-weight: 600;
      cursor: pointer; transition: 140ms ease;
    }
    .tab.active {
      background: rgba(0, 229, 255, 0.14); color: var(--accent);
      border-color: rgba(0, 229, 255, 0.45);
    }
    .drop {
      border: 1.8px dashed rgba(0, 229, 255, 0.5); border-radius: 14px;
      background: rgba(0, 229, 255, 0.05); padding: 26px 16px; text-align: center;
      cursor: pointer; transition: 150ms ease;
    }
    .drop.dragover { background: rgba(0, 229, 255, 0.14); border-color: var(--accent); }
    .drop strong { display: block; font-size: 15px; margin-bottom: 4px; }
    .drop span { font-size: 13px; color: var(--muted); }
    .file-chip {
      margin-top: 10px; display: inline-flex; align-items: center; gap: 8px;
      padding: 6px 12px; border-radius: 999px; font-size: 12px; font-weight: 600;
      background: rgba(78, 242, 184, 0.14); color: var(--accent-2);
    }
    .hidden { display: none !important; }
    .field { margin-top: 14px; }
    .field > label { display: block; font-size: 12px; font-weight: 600; color: var(--muted); margin-bottom: 6px; }
    input[type="text"], input[type="url"], select, textarea {
      width: 100%; border-radius: 11px; border: 1px solid var(--border);
      background: #0a1320; color: var(--text); padding: 11px 12px; font-size: 14px;
      font-family: inherit; outline: none;
    }
    input:focus, select:focus, textarea:focus { border-color: var(--accent); }
    textarea { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; min-height: 135px; resize: vertical; font-size: 12.5px; }
    .row2 { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
    @media (max-width: 560px) { .row2 { grid-template-columns: 1fr; } .tabs { grid-template-columns: 1fr; } }
    .toggle-row {
      margin-top: 16px; display: flex; align-items: center; justify-content: space-between; gap: 12px;
      padding: 12px 14px; border-radius: 12px; background: var(--surface-2); border: 1px solid var(--border);
      cursor: pointer;
    }
    .toggle-row span { font-size: 13.5px; font-weight: 600; }
    .toggle-row small { display: block; font-size: 12px; color: var(--muted); margin-top: 2px; }
    .btn {
      margin-top: 16px; width: 100%; border: none; border-radius: 12px;
      padding: 14px 18px; font-size: 15px; font-weight: 700; cursor: pointer;
      background: linear-gradient(135deg, var(--accent), #36f3c8); color: #04131d;
      box-shadow: 0 10px 24px rgba(0, 229, 255, 0.22);
    }
    .btn:disabled { opacity: 0.48; cursor: not-allowed; }
    .prog-wrap { margin-top: 12px; background: #09131f; border-radius: 999px; height: 8px; overflow: hidden; border: 1px solid var(--border); }
    .prog-bar { height: 100%; width: 0%; background: linear-gradient(90deg, var(--accent), var(--accent-2)); transition: width 120ms; }
    .msg {
      margin-top: 14px; padding: 12px 14px; border-radius: 12px; font-size: 13.5px; line-height: 1.45;
    }
    .msg.ok { background: rgba(78, 242, 184, 0.13); border: 1px solid rgba(78, 242, 184, 0.45); color: #d8fff0; }
    .msg.err { background: rgba(255, 107, 122, 0.13); border: 1px solid rgba(255, 107, 122, 0.45); color: #ffd9de; }
    .tips {
      margin-top: 16px; padding: 14px 16px; border-radius: 14px;
      background: rgba(15, 26, 41, 0.72); border: 1px solid var(--border);
      font-size: 12.5px; color: var(--muted); line-height: 1.55;
    }
    .tips b { color: var(--text); }
  </style>
</head>
<body>
  <div class="wrap">
    <div class="hero">
      <div class="brand">
        <div class="logo">MV</div>
        <div>
          <h1>$safeTitle (Phone) — Laptop Sender</h1>
          <p class="sub">Send unpublished Google AI Studio builds straight from this laptop to your phone</p>
        </div>
      </div>
      <div class="pill"><span class="dot"></span> Phone Connected</div>
    </div>

    <div class="card">
      <div class="pin-bar">
        <div>
          <label for="pin">Phone Pairing PIN</label>
          <small>Match the 4-digit PIN shown inside Mike Vault on your phone</small>
        </div>
        <input id="pin" class="pin-input" type="text" inputmode="numeric" maxlength="6" placeholder="0000" />
      </div>

      <div class="tabs">
        <button type="button" class="tab active" data-mode="file">ZIP / HTML / APK File</button>
        <button type="button" class="tab" data-mode="code">Paste App.tsx / HTML</button>
        <button type="button" class="tab" data-mode="link">AI Studio / Preview URL</button>
      </div>

      <div id="pane-file">
        <div id="dropzone" class="drop" tabindex="0">
          <strong>Drop your Google AI Studio .zip, .html, or .apk here</strong>
          <span>Or click to browse files on your laptop (up to 50 MB)</span>
          <div id="pickedChip" class="file-chip hidden"></div>
        </div>
        <input id="fileInput" type="file" accept=".zip,.html,.htm,.tsx,.jsx,.apk,application/zip,text/html,application/vnd.android.package-archive" class="hidden" />
      </div>

      <div id="pane-code" class="hidden field">
        <label for="sourceCode">Paste index.html or App.tsx from Google AI Studio</label>
        <textarea id="sourceCode" placeholder="export default function App() { ... } or <!DOCTYPE html>..."></textarea>
      </div>

      <div id="pane-link" class="hidden field">
        <label for="sourceUrl">Google AI Studio Preview, Draft, Cloud Run, or GitHub URL</label>
        <input id="sourceUrl" type="url" placeholder="https://ais-pre-....run.app or https://aistudio.google.com/apps/..." />
      </div>

      <div class="row2">
        <div class="field">
          <label for="title">Game Name (optional)</label>
          <input id="title" type="text" maxlength="80" placeholder="Auto-filled from project" />
        </div>
        <div class="field">
          <label for="category">Genre</label>
          <select id="category">
            <option value="">Auto-detect</option>
            <option value="Arcade">Arcade</option>
            <option value="Puzzle">Puzzle</option>
            <option value="Action">Action</option>
            <option value="Racing">Racing</option>
            <option value="Strategy">Strategy</option>
            <option value="Simulation">Simulation</option>
            <option value="AI Tools">AI Tools</option>
          </select>
        </div>
      </div>

      <div class="row2">
        <div class="field">
          <label for="description">Short Description (optional)</label>
          <input id="description" type="text" maxlength="400" placeholder="What happens in this game?" />
        </div>
        <div class="field">
          <label for="iconInput">Game Icon Image (optional)</label>
          <input id="iconInput" type="file" accept="image/png,image/jpeg,image/webp" />
        </div>
      </div>

      <label class="toggle-row" for="publishNow">
        <div>
          <span id="publishLabel">Keep unpublished as Draft in My Apps</span>
          <small>Turn on to publish straight to the Store Home &amp; Games tabs</small>
        </div>
        <input id="publishNow" type="checkbox" style="width:20px;height:20px;accent-color:#00e5ff;" />
      </label>

      <button id="sendBtn" type="button" class="btn">Send to Phone (Mike Vault)</button>
      <div id="progWrap" class="prog-wrap hidden"><div id="progBar" class="prog-bar"></div></div>
      <div id="statusMsg" class="msg hidden"></div>
    </div>

    <div class="tips">
      <b>Tip for Google AI Studio on your laptop:</b> Click <b>Download app</b> in AI Studio to save the <code>.zip</code> on your laptop, drop it above, and click <b>Send to Phone (Mike Vault)</b>. No Cloud Run deployment or Store publishing required — it installs straight onto your phone!
    </div>
  </div>

  <script>
    (function() {
      var mode = 'file';
      var selectedFile = null;
      var pinInput = document.getElementById('pin');
      var params = new URLSearchParams(window.location.search);
      if (params.get('pin')) { pinInput.value = params.get('pin'); }

      var tabs = document.querySelectorAll('.tab');
      var panes = {
        file: document.getElementById('pane-file'),
        code: document.getElementById('pane-code'),
        link: document.getElementById('pane-link')
      };
      tabs.forEach(function(btn) {
        btn.addEventListener('click', function() {
          mode = btn.getAttribute('data-mode');
          tabs.forEach(function(t) { t.classList.toggle('active', t === btn); });
          Object.keys(panes).forEach(function(k) {
            panes[k].classList.toggle('hidden', k !== mode);
          });
        });
      });

      var dropzone = document.getElementById('dropzone');
      var fileInput = document.getElementById('fileInput');
      var pickedChip = document.getElementById('pickedChip');
      var titleInput = document.getElementById('title');

      function pickFile(file) {
        if (!file) return;
        selectedFile = file;
        var kb = Math.max(1, Math.round(file.size / 1024));
        pickedChip.textContent = file.name + ' (' + kb + ' KB)';
        pickedChip.classList.remove('hidden');
        if (!titleInput.value.trim()) {
          titleInput.value = file.name.replace(/\.(zip|html?|tsx|jsx|apk)$/i, '').replace(/[_-]+/g, ' ').trim();
        }
      }

      dropzone.addEventListener('click', function() { fileInput.click(); });
      dropzone.addEventListener('dragover', function(e) { e.preventDefault(); dropzone.classList.add('dragover'); });
      dropzone.addEventListener('dragleave', function() { dropzone.classList.remove('dragover'); });
      dropzone.addEventListener('drop', function(e) {
        e.preventDefault(); dropzone.classList.remove('dragover');
        if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0]) {
          pickFile(e.dataTransfer.files[0]);
        }
      });
      fileInput.addEventListener('change', function() {
        if (fileInput.files && fileInput.files[0]) pickFile(fileInput.files[0]);
      });

      var publishNow = document.getElementById('publishNow');
      var publishLabel = document.getElementById('publishLabel');
      publishNow.addEventListener('change', function() {
        publishLabel.textContent = publishNow.checked
          ? 'Publish straight to Store Home & Games'
          : 'Keep unpublished as Draft in My Apps';
      });

      var sendBtn = document.getElementById('sendBtn');
      var progWrap = document.getElementById('progWrap');
      var progBar = document.getElementById('progBar');
      var statusMsg = document.getElementById('statusMsg');

      function showMsg(ok, text) {
        statusMsg.className = 'msg ' + (ok ? 'ok' : 'err');
        statusMsg.textContent = text;
        statusMsg.classList.remove('hidden');
      }

      sendBtn.addEventListener('click', function() {
        var pin = pinInput.value.trim();
        if (!pin) { showMsg(false, 'Enter the 4-digit PIN shown on Mike Vault first.'); return; }
        var form = new FormData();
        form.append('pin', pin);
        form.append('mode', mode);
        form.append('title', titleInput.value.trim());
        form.append('category', document.getElementById('category').value);
        form.append('description', document.getElementById('description').value.trim());
        form.append('publishNow', publishNow.checked ? 'true' : 'false');

        if (mode === 'file') {
          if (!selectedFile) { showMsg(false, 'Choose or drop a .zip, .html, .tsx, or .apk file first.'); return; }
          form.append('file', selectedFile, selectedFile.name);
        } else if (mode === 'code') {
          var code = document.getElementById('sourceCode').value;
          if (!code.trim()) { showMsg(false, 'Paste your index.html or App.tsx code first.'); return; }
          form.append('sourceCode', code);
        } else {
          var url = document.getElementById('sourceUrl').value.trim();
          if (!url) { showMsg(false, 'Paste the Google AI Studio or GitHub link first.'); return; }
          form.append('sourceUrl', url);
        }

        var iconInput = document.getElementById('iconInput');
        if (iconInput.files && iconInput.files[0]) {
          form.append('iconFile', iconInput.files[0], iconInput.files[0].name);
        }

        sendBtn.disabled = true;
        progWrap.classList.remove('hidden');
        progBar.style.width = '12%';
        statusMsg.classList.add('hidden');

        var xhr = new XMLHttpRequest();
        xhr.open('POST', '/api/upload', true);
        xhr.setRequestHeader('X-Vault-Pin', pin);
        xhr.upload.onprogress = function(ev) {
          if (ev.lengthComputable) {
            progBar.style.width = Math.max(15, Math.round((ev.loaded / ev.total) * 90)) + '%';
          }
        };
        xhr.onload = function() {
          sendBtn.disabled = false;
          progBar.style.width = '100%';
          try {
            var data = JSON.parse(xhr.responseText || '{}');
            if (xhr.status >= 200 && xhr.status < 300 && data.ok) {
              showMsg(true, (data.summary || ('Sent "' + data.name + '" to Mike Vault!')) + ' Open Mike Vault on your device to play it now.');
            } else {
              showMsg(false, data.error || ('Upload failed (HTTP ' + xhr.status + ')'));
            }
          } catch (e) {
            showMsg(false, 'Unexpected response from Mike Vault (HTTP ' + xhr.status + ').');
          }
        };
        xhr.onerror = function() {
          sendBtn.disabled = false;
          progWrap.classList.add('hidden');
          showMsg(false, 'Could not reach Mike Vault on your device. Make sure Wi-Fi Receiver is active and both devices share the same Wi-Fi/Hotspot.');
        };
        xhr.send(form);
      });
    })();
  </script>
</body>
</html>
        """.trimIndent()
    }
}
