const urlInput = document.getElementById("storeUrl");
const saveButton = document.getElementById("saveUrl");
const openButton = document.getElementById("openStore");
const statusText = document.getElementById("status");

function validStoreUrl(value) {
  try {
    const parsed = new URL(value);
    return parsed.protocol === "https:" || parsed.protocol === "http:";
  } catch (_) {
    return false;
  }
}

function setStoreUrl(value) {
  const clean = (value || "").trim();
  const valid = validStoreUrl(clean);
  openButton.disabled = !valid;
  statusText.textContent = valid
    ? "Saved. Your KPM Store is ready to open."
    : "Enter a valid website address beginning with https://";
}

chrome.storage.local.get(["kpmStoreUrl"], (data) => {
  if (data.kpmStoreUrl) urlInput.value = data.kpmStoreUrl;
  setStoreUrl(urlInput.value);
});

saveButton.addEventListener("click", () => {
  const value = urlInput.value.trim();
  if (!validStoreUrl(value)) {
    setStoreUrl(value);
    urlInput.focus();
    return;
  }
  chrome.storage.local.set({ kpmStoreUrl: value }, () => {
    statusText.textContent = "Website address saved on this Chrome profile.";
    openButton.disabled = false;
  });
});

urlInput.addEventListener("input", () => {
  openButton.disabled = !validStoreUrl(urlInput.value.trim());
});

openButton.addEventListener("click", () => {
  const value = urlInput.value.trim();
  if (!validStoreUrl(value)) return;
  chrome.tabs.create({ url: value });
});