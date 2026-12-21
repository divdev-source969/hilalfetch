// Takes Firefox downloads over. The phone downloads the file on its own connections; the extension
// only watches progress and opens its download page. Firefox never downloads the file a second time.

async function cookieHeader(url) {
  try {
    const cookies = await browser.cookies.getAll({ url });
    return cookies.map((c) => `${c.name}=${c.value}`).join("; ");
  } catch {
    return "";
  }
}

// Sends the link to the phone. Returns the phone's job details.
async function sendToPhone(url, { referrer } = {}) {
  const cookie = await cookieHeader(url);
  return api("/api/add", {
    method: "POST",
    body: { url, referer: referrer || "", cookie },
  });
}

// Opens the extension's download page, or focuses it if it is already open.
async function showDownloadPage() {
  const pageUrl = browser.runtime.getURL("dashboard.html");
  const [existing] = await browser.tabs.query({ url: pageUrl });
  if (existing) {
    await browser.tabs.update(existing.id, { active: true });
    await browser.windows.update(existing.windowId, { focused: true });
  } else {
    await browser.tabs.create({ url: pageUrl });
  }
}

browser.downloads.onCreated.addListener(async (item) => {
  // Ignore downloads this extension starts itself.
  if (item.byExtensionId) return;
  const s = await getSettings();
  if (!s.enabled) return;
  const url = item.finalUrl || item.url;
  if (!/^https?:\/\//i.test(url)) return;

  try {
    await sendToPhone(url, { referrer: item.referrer || undefined });
  } catch (err) {
    // The phone is unreachable: leave the download to Firefox.
    console.warn("Hilal Fetch: could not reach the phone, leaving the download to Firefox.", err);
    return;
  }

  // Stop Firefox's copy, then hide its entry so the progress lives on the extension's page.
  try {
    await browser.downloads.cancel(item.id);
    await browser.downloads.erase({ id: item.id });
  } catch (err) {
    console.warn("Hilal Fetch: could not stop the Firefox copy.", err);
  }
  await showDownloadPage().catch(() => {});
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
    await sendToPhone(url, { referrer: info.pageUrl });
    await showDownloadPage();
  } catch (err) {
    console.warn("Hilal Fetch: send failed", err);
  }
});

browser.action.onClicked.addListener(() => showDownloadPage());
