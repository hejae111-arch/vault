function showOptionsStatus(message, isError) {
  const box = document.getElementById("statusBox");
  box.textContent = message;
  box.className = "status-box " + (isError ? "error" : "success");
}

document.addEventListener("DOMContentLoaded", async () => {
  const storeUrlInput = document.getElementById("storeUrl");
  const tokenInput = document.getElementById("developerToken");
  const toggleBtn = document.getElementById("toggleTokenBtn");
  const saveBtn = document.getElementById("saveBtn");

  try {
    const stored = await chrome.storage.local.get(["storeUrl", "developerToken"]);
    if (stored.storeUrl) storeUrlInput.value = stored.storeUrl;
    if (stored.developerToken) tokenInput.value = stored.developerToken;
  } catch (err) {
    showOptionsStatus("Failed to load saved settings: " + (err?.message || err), true);
  }

  toggleBtn.addEventListener("click", () => {
    const hidden = tokenInput.type === "password";
    tokenInput.type = hidden ? "text" : "password";
    toggleBtn.textContent = hidden ? "Hide" : "Show";
  });

  saveBtn.addEventListener("click", async () => {
    const storeUrl = storeUrlInput.value.trim().replace(/\/+$/, "");
    const developerToken = tokenInput.value.trim();

    if (!storeUrl.startsWith("https://")) {
      showOptionsStatus("Please enter a valid https:// store URL.", true);
      return;
    }
    if (!developerToken) {
      showOptionsStatus("Please enter your Developer API token.", true);
      return;
    }

    try {
      await chrome.storage.local.set({ storeUrl, developerToken });
      showOptionsStatus("Settings saved securely to Chrome extension storage.", false);
    } catch (err) {
      showOptionsStatus("Failed to save settings: " + (err?.message || err), true);
    }
  });
});
