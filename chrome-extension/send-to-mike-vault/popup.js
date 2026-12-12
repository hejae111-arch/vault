function showStatus(message, isError) {
  const box = document.getElementById("statusBox");
  box.textContent = message;
  box.className = "status-box " + (isError ? "error" : "success");
}

function deriveDefaultPackageName(name, rawUrl) {
  try {
    const slug = (name || "webapp")
      .toLowerCase()
      .replace(/[^a-z0-9]/g, "")
      .slice(0, 24) || "webapp";
    const hostPart = new URL(rawUrl).hostname
      .toLowerCase()
      .replace(/[^a-z0-9]/g, "")
      .slice(0, 12);
    return `com.aistudio.${slug}${hostPart ? "." + hostPart : ""}`;
  } catch {
    return "com.aistudio.webapp";
  }
}

document.addEventListener("DOMContentLoaded", async () => {
  const tabUrlInput = document.getElementById("tabUrl");
  const appNameInput = document.getElementById("appName");
  const categorySelect = document.getElementById("category");
  const isGameCheckbox = document.getElementById("isGame");
  const sendBtn = document.getElementById("sendBtn");
  const openOptionsBtn = document.getElementById("openOptionsBtn");

  openOptionsBtn.addEventListener("click", () => {
    try {
      chrome.runtime.openOptionsPage();
    } catch (err) {
      showStatus("Could not open Options page: " + (err?.message || err), true);
    }
  });

  try {
    const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
    const currentUrl = tabs?.[0]?.url || "";
    tabUrlInput.value = currentUrl;

    if (!currentUrl.startsWith("https://")) {
      showStatus("Only live https:// URLs can be sent to Mike Vault.", true);
    }
  } catch (err) {
    showStatus("Unable to read current tab URL: " + (err?.message || err), true);
  }

  sendBtn.addEventListener("click", async () => {
    const webUrl = tabUrlInput.value.trim();
    const appName = appNameInput.value.trim();
    const category = categorySelect.value;
    const isGame = isGameCheckbox.checked;

    if (!webUrl.startsWith("https://")) {
      showStatus("Active tab must be a valid https:// URL.", true);
      return;
    }
    if (!appName) {
      showStatus("Please enter a game or app name first.", true);
      appNameInput.focus();
      return;
    }

    sendBtn.disabled = true;
    showStatus("Sending to Mike Vault...", false);

    try {
      const stored = await chrome.storage.local.get(["storeUrl", "developerToken"]);
      const storeUrl = (stored.storeUrl || "").trim().replace(/\/+$/, "");
      const developerToken = (stored.developerToken || "").trim();

      if (!storeUrl || !storeUrl.startsWith("https://")) {
        showStatus("Store URL is missing. Open Extension Options to configure your Mike Vault HTTPS URL.", true);
        sendBtn.disabled = false;
        return;
      }
      if (!developerToken) {
        showStatus("Developer API token is missing. Open Extension Options to paste your token.", true);
        sendBtn.disabled = false;
        return;
      }

      const payload = {
        name: appName,
        appName: appName,
        packageName: deriveDefaultPackageName(appName, webUrl),
        versionName: "1.0.0",
        versionCode: 1,
        description: `Published via Send to Mike Vault from ${webUrl}`,
        category: category,
        appType: isGame ? "web_game_url" : "web_url",
        isGame: isGame,
        webUrl: webUrl
      };

      const response = await fetch(`${storeUrl}/api/publish`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Authorization": `Bearer ${developerToken}`
        },
        body: JSON.stringify(payload)
      });

      const responseText = await response.text();
      let parsed = null;
      try {
        parsed = responseText ? JSON.parse(responseText) : null;
      } catch {
        parsed = null;
      }

      if (!response.ok) {
        const msg = parsed?.error || parsed?.message || responseText || `HTTP ${response.status}`;
        showStatus(`Store rejected submission (${response.status}): ${msg}`, true);
        return;
      }

      showStatus(`Sent "${appName}" to Mike Vault! Status: Pending admin approval.`, false);
    } catch (err) {
      showStatus("Network or request error: " + (err?.message || "Failed to contact store."), true);
    } finally {
      sendBtn.disabled = false;
    }
  });
});
