const list = document.getElementById("list");
const statusEl = document.getElementById("status");

function formatBytes(b) {
  const n = Number(b) || 0;
  if (n <= 0) return "—";
  const units = ["B", "KB", "MB", "GB"];
  let v = n;
  let i = 0;
  while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
  return i === 0 ? `${n} B` : `${v.toFixed(1)} ${units[i]}`;
}

function card(d) {
  const pct = d.total > 0 ? Math.round((d.done / d.total) * 100) : 0;

  const el = document.createElement("article");
  el.className = "glass card";

  const title = document.createElement("h2");
  title.textContent = d.name;
  el.appendChild(title);

  const bar = document.createElement("div");
  bar.className = "bar";
  const fill = document.createElement("div");
  fill.style.width = `${pct}%`;
  bar.appendChild(fill);
  el.appendChild(bar);

  const meta = document.createElement("p");
  meta.className = "muted";
  meta.textContent = `${d.state} · ${formatBytes(d.done)} / ${formatBytes(d.total)}`;
  el.appendChild(meta);

  if (d.error) {
    const err = document.createElement("p");
    err.className = "error";
    err.textContent = d.error;
    el.appendChild(err);
  }

  const actions = document.createElement("div");
  actions.className = "row";
  const add = (label, action) => {
    const b = document.createElement("button");
    b.className = "pill small";
    b.textContent = label;
    b.addEventListener("click", () =>
      api("/api/control", { method: "POST", body: { id: d.id, action } })
        .then(refresh)
        .catch(showError)
    );
    actions.appendChild(b);
  };
  if (d.state === "running") add("Pause", "pause");
  if (d.state === "paused" || d.state === "failed" || d.state === "canceled") add("Resume", "resume");
  add("Remove", "remove");
  el.appendChild(actions);

  return el;
}

function showError(e) {
  statusEl.textContent = `Error: ${e.message || e}`;
}

async function refresh() {
  try {
    const downloads = await api("/api/downloads");
    list.replaceChildren(...downloads.map(card));
    statusEl.textContent = "Connected to Hilal Fetch.";
  } catch (e) {
    list.replaceChildren();
    statusEl.textContent = `Cannot reach the phone (${e.message || e}). Check the address and secret in the extension settings.`;
  }
}

document.getElementById("add").addEventListener("submit", async (ev) => {
  ev.preventDefault();
  const input = document.getElementById("url");
  try {
    await api("/api/add", { method: "POST", body: { url: input.value.trim() } });
    input.value = "";
    refresh();
  } catch (e) {
    showError(e);
  }
});

refresh();
setInterval(refresh, 1000);
