const ids = ["serverUrl", "secret", "enabled", "keepInFirefoxList"];

async function load() {
  const s = await getSettings();
  for (const id of ids) {
    const el = document.getElementById(id);
    if (el.type === "checkbox") el.checked = s[id];
    else el.value = s[id];
  }
}

document.getElementById("save").addEventListener("click", async () => {
  const values = {};
  for (const id of ids) {
    const el = document.getElementById(id);
    values[id] = el.type === "checkbox" ? el.checked : el.value.trim();
  }
  await browser.storage.local.set(values);
  document.getElementById("status").textContent = "Saved.";
});

load();
