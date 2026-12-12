# Send to Mike Vault — Chrome Extension (Manifest V3)

Quickly send any Google AI Studio Cloud Run web app or web game URL from your Chrome toolbar straight to your Mike Vault store `/api/publish` endpoint as `pending` for admin approval.

- **Privacy-first**: Uses only `activeTab` and `storage` permissions. It reads only the current tab's URL when you click the toolbar icon and never reads or modifies any page content inside Google AI Studio.
- **Credentials stay private**: Your Developer API token and store URL are saved in Chrome extension storage via the Options page—never embedded in any webpage.

## How to Load in Chrome (Developer Mode)

1. Open Google Chrome and navigate to `chrome://extensions`.
2. Turn ON **Developer mode** using the toggle in the top-right corner.
3. Click **Load unpacked**.
4. Select the `chrome-extension/send-to-mike-vault` folder from this repository.
5. Click the puzzle-piece Extensions icon in Chrome's toolbar and **pin "Send to Mike Vault"** for quick access.

## Setup & Usage

1. In the **Mike Vault** Android app, open **Profile -> Developer Studio -> Connect AI Studio** and generate a Developer API token.
2. Right-click the **Send to Mike Vault** toolbar icon -> **Options** (or click **Extension Options** inside the popup).
3. Enter your **Store Base URL** (`https://...`) and paste your **Developer API Token**, then click **Save Settings**.
4. Open any deployed Google AI Studio web game or web app tab, click **Send to Mike Vault**, enter the **Game or App Name**, and click **Send to store**.
5. Sign into the Mike Vault **Admin Console** to review and approve the pending submission so it goes live.
