// Shared by the background script and the dashboard page.
const HF_DEFAULTS = {
  rpcUrl: "http://192.168.1.10:6800/jsonrpc",
  secret: "",
  enabled: true,
  keepInFirefoxList: true,
};

async function getSettings() {
  const stored = await browser.storage.local.get(HF_DEFAULTS);
  return { ...HF_DEFAULTS, ...stored };
}

async function rpc(method, params = []) {
  const s = await getSettings();
  const payload = {
    jsonrpc: "2.0",
    id: "hilal-fetch",
    method: `aria2.${method}`,
    params: s.secret ? [`token:${s.secret}`, ...params] : params,
  };
  const res = await fetch(s.rpcUrl, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  const json = await res.json();
  if (json.error) throw new Error(json.error.message);
  return json.result;
}
