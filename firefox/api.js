// Talks to the Hilal Fetch server on the phone. Shared by the background script and the dashboard.
const HF_DEFAULTS = {
  serverUrl: "http://192.168.1.10:6800",
  secret: "",
  enabled: true,
  keepInFirefoxList: true,
};

async function getSettings() {
  const stored = await browser.storage.local.get(HF_DEFAULTS);
  return { ...HF_DEFAULTS, ...stored };
}

async function api(path, { method = "GET", body } = {}) {
  const s = await getSettings();
  const res = await fetch(s.serverUrl.replace(/\/+$/, "") + path, {
    method,
    headers: { "Content-Type": "application/json", "X-Hilal-Token": s.secret },
    body: body ? JSON.stringify(body) : undefined,
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(json.error || `HTTP ${res.status}`);
  return json;
}
