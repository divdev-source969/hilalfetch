// Reroutes Firefox downloads through Hilal Fetch. Firefox's own Downloads panel shows the progress,
// because Firefox downloads the file from the phone while the phone is still receiving it.

async function cookieHeader(url) {
  try {
    const cookies = await browser.cookies.getAll({ url });
    return cookies.map((c) => `${c.name}=${c.value}`).join("; ");
  } catch {
    return "";
  }
}

// Sends the link to the phone, then asks Firefox to download the phone's relay URL.
async function reroute(url, { referrer } = {}) {
  const s = await getSettings();
  const cookie = await cookieHeader(url);
  const job = await api("/api/add", {
    method: "POST",
    body: { url, referer: referrer || "", cookie },
  });

  const relay = `${s.serverUrl.replace(/\/+$/, "")}/api/stream/${job.id}?t=${encodeURIComponent(job.token)}`;
  try {
    return await browser.downloads.download({ url: relay, conflictAction: "uniquify" });
  } catch (err) {
    // Firefox could not open the relay, so stop the phone's copy too.
    await api("/api/control", { method: "POST", body: { id: job.id, action: "remove" } }).catch(() => {});
    throw err;
  }
}

browser.downloads.onCreated.addListener(async (item) => {
  // Skip downloads this extension started itself (the relay), or the loop never ends.
  if (item.byExtensionId) return;
  const s = await getSettings();
  if (!s.enabled) return;
  const url = item.finalUrl || item.url;
  if (!/^https?:\/\//i.test(url)) return;

  try {
    await reroute(url, { referrer: item.referrer || undefined });
  } catch (err) {
    // The phone is unreachable or the relay failed: leave the download to Firefox.
    console.warn("Hilal Fetch: could not reroute, leaving the download to Firefox.", err);
    return;
  }

  try {
    await browser.downloads.cancel(item.id);
    await browser.downloads.erase({ id: item.id });
  } catch (err) {
    console.warn("Hilal Fetch: could not remove the original Firefox entry.", err);
  }
});

browser.runtime.onInstalled.addListener(() => {
  browser.contextMenus.create({
    id: "hilal-send-link",
    title: "Download with Hilal Fetch",
    contexts: ["link", "video", "audio"],
  });
});

browser.contextMenus.onClicked.addListener(async (info) => {
  if (info.menuItemId !== "hilal-send-link") return;
  const url = info.linkUrl || info.srcUrl;
  if (!url) return;
  try {
    await reroute(url, { referrer: info.pageUrl });
  } catch (err) {
    console.warn("Hilal Fetch: send failed", err);
  }
});

browser.action.onClicked.addListener(() => {
  browser.tabs.create({ url: browser.runtime.getURL("dashboard.html") });
});
