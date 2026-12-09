# KPM Chrome Extension

A lightweight Manifest V3 extension that provides:
- A KPM-branded popup.
- A saved shortcut to your live KPM website.
- WhatsApp and email contact shortcuts.

## Install locally in Chrome or ChromeOS

1. Download the `chrome-extension` folder from this repository (or download the `KPM-Chrome-Extension` ZIP artifact from GitHub Actions).
2. If using the ZIP, extract it first.
3. Open `chrome://extensions` in Chrome.
4. Turn on **Developer mode**.
5. Click **Load unpacked**.
6. Select the extracted `chrome-extension` folder.
7. Open the KPM extension from the Extensions puzzle-piece menu.
8. Enter the actual live KPM website URL, then click **Save website address**.

The extension intentionally asks for the live website URL rather than guessing it. GitHub Pages is currently not enabled for this repository, so a guessed Pages address may not open your store.

## Publish

For public distribution, create a Chrome Web Store developer account, upload the ZIP package, complete the store listing and privacy disclosures, then submit it for review. The local Developer mode installation is for testing only.