const KEYS = ["gid", "status", "totalLength", "completedLength", "downloadSpeed", "files", "errorMessage"];
const list = document.getElementById("list");
const statusEl = document.getElementById("status");

function formatBytes(b) {
  const units = ["B", "KB", "MB", "GB"];
  let v = Number(b) || 0;
  let i = 0;
  while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
  return i === 0 ? `${v} B` : `${v.toFixed(1)} ${units[i]}`;
}

function nameOf(t) {
  const path = t.files?.[0]?.path || "";
  if (path) return path.split("/").pop();
  const uri = t.files?.[0]?.uris?.[0]?.uri || "";
  return uri.split("?")[0].split("/").pop() || t.gid;
}

function card(t) {
  const total = Number(t.totalLength) || 0;
  const done = Number(t.completedLength) || 0;
  const pct = total > 0 ? Math.round((done / total) * 100) : 0;

  const el = document.createElement("article");
  el.className = "glass card";

  const title = document.createElement("h2");
  title.textContent = nameOf(t);
  el.appendChild(title);

  const bar = document.createElement("div");
  bar.className = "bar";
  const fill = document.createElement("div");
  fill.style.width = `${pct}%`;
  bar.appendChild(fill);
  el.appendChild(bar);

  const meta = document.createElement("p");
  meta.className = "muted";
  meta.textContent = `${t.status} · ${formatBytes(done)} / ${formatBytes(total)} · ${formatBytes(t.downloadSpeed)}/s`;
  el.appendChild(meta);

  if (t.errorMessage) {
    const err = document.createElement("p");
    err.className = "error";
    err.textContent = t.errorMessage;
    el.appendChild(err);
  }

  const actions = document.createElement("div");
  actions.className = "row";
  const add = (label, fn) => {
    const b = document.createElement("button");
    b.className = "pill small";
    b.textContent = label;
    b.addEventListener("click", () => fn().then(refresh).catch(showError));
    actions.appendChild(b);
  };
  if (t.status === "active" || t.status === "waiting") add("Pause", () => rpc("pause", [t.gid]));
  if (t.status === "paused") add("Resume", () => rpc("unpause", [t.gid]));
  add("Remove", () => rpc("forceRemove", [t.gid]));
  el.appendChild(actions);

  return el;
}

function showError(e) {
  statusEl.textContent = `Error: ${e.message || e}`;
}

async function refresh() {
  try {
    const active = await rpc("tellActive", [KEYS]);
    const waiting = await rpc("tellWaiting", [0, 100, KEYS]);
    const stopped = await rpc("tellStopped", [0, 50, KEYS]);
    list.replaceChildren(...[...active, ...waiting, ...stopped].map(card));
    statusEl.textContent = "Connected to aria2.";
  } catch (e) {
    list.replaceChildren();
    statusEl.textContent = `Cannot reach aria2 (${e.message || e}). Check the RPC address in Hilal Fetch settings.`;
  }
}

document.getElementById("add").addEventListener("submit", async (ev) => {
  ev.preventDefault();
  const input = document.getElementById("url");
  try {
    await rpc("addUri", [[input.value.trim()], {}]);
    input.value = "";
    refresh();
  } catch (e) {
    showError(e);
  }
});

refresh();
setInterval(refresh, 1000);
