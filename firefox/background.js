// Intercepts Firefox downloads and hands them to aria2.

async function cookieHeader(url) {
  try {
    const cookies = await browser.cookies.getAll({ url });
    return cookies.map((c) => `${c.name}=${c.value}`).join("; ");
  } catch {
    return "";
  }
}

async function sendToAria2(url, { referrer } = {}) {
  const options = {};
  const cookie = await cookieHeader(url);
  if (cookie) options.header = [`Cookie: ${cookie}`];
  if (referrer) options.referer = referrer;
  return rpc("addUri", [[url], options]);
}

browser.downloads.onCreated.addListener(async (item) => {
  const s = await getSettings();
  if (!s.enabled) return;
  const url = item.finalUrl || item.url;
  if (!/^https?:\/\//i.test(url)) return;

  try {
    // Send first. If aria2 is unreachable, the Firefox download keeps going untouched.
    await sendToAria2(url, { referrer: item.referrer || undefined });
  } catch (err) {
    console.warn("Hilal Fetch: could not reach aria2, leaving the download to Firefox.", err);
    return;
  }

  try {
    await browser.downloads.cancel(item.id);
    if (!s.keepInFirefoxList) await browser.downloads.erase({ id: item.id });
  } catch (err) {
    console.warn("Hilal Fetch: could not cancel the Firefox copy.", err);
  }
});

browser.runtime.onInstalled.addListener(() => {
  browser.contextMenus.create({
    id: "hilal-send-link",
    title: "Send to Hilal Fetch",
    contexts: ["link", "video", "audio"],
  });
});

browser.contextMenus.onClicked.addListener(async (info) => {
  if (info.menuItemId !== "hilal-send-link") return;
  const url = info.linkUrl || info.srcUrl;
  if (!url) return;
  try {
    await sendToAria2(url, { referrer: info.pageUrl });
  } catch (err) {
    console.warn("Hilal Fetch: send failed", err);
  }
});

browser.action.onClicked.addListener(() => {
  browser.tabs.create({ url: browser.runtime.getURL("dashboard.html") });
});
