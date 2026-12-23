// RDV USTO, installed on the phone: keeps a copy of the app's own files so it opens at once, even when
// the connection is slow. The data (/api/...) is never kept: it always comes fresh from the server.
const CACHE = "rdv-usto-v3";
const SHELL = ["/", "/app.css", "/app.js", "/manifest.webmanifest", "/icon-180.png", "/icon-192.png",
               "/fonts/Geist-Regular.ttf", "/fonts/Geist-Bold.ttf", "/fonts/Tajawal-Regular.ttf", "/fonts/Tajawal-Bold.ttf"];

self.addEventListener("install", (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (e) => {           // old copies from a previous version are removed
  e.waitUntil(caches.keys()
    .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener("fetch", (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin || url.pathname.startsWith("/api/")) return;
  if (url.pathname.startsWith("/fonts/")) {           // fonts never change: the copy is enough
    e.respondWith(caches.match(e.request).then((hit) => hit || fetch(e.request)));
    return;
  }
  // the app's pages and files: the newest from the server, the copy only when the server cannot be reached
  e.respondWith(fetch(e.request)
    .then((res) => {
      if (res.ok) { const copy = res.clone(); caches.open(CACHE).then((c) => c.put(e.request, copy)); }
      return res;
    })
    .catch(() => caches.match(e.request).then((hit) => hit || caches.match("/"))));
});

// reminders sent by the server 2 hours before an appointment (shown even when the app is closed)
self.addEventListener("push", (e) => {
  let d = {};
  try { d = e.data ? e.data.json() : {}; } catch (err) { d = { body: e.data && e.data.text() }; }
  e.waitUntil(self.registration.showNotification(d.title || "RDV USTO", {
    body: d.body || "", tag: d.tag, icon: "/icon-192.png", badge: "/icon-192.png",
    data: { url: d.url || "/#/appointments" }, lang: d.lang,
  }));
});

// a tap on the reminder opens the app on "Mes rendez-vous" (the open window if there is one)
self.addEventListener("notificationclick", (e) => {
  e.notification.close();
  const url = new URL((e.notification.data && e.notification.data.url) || "/", location.origin).href;
  e.waitUntil(self.clients.matchAll({ type: "window", includeUncontrolled: true }).then((list) => {
    for (const c of list) {
      if (new URL(c.url).origin === location.origin && "focus" in c) { c.navigate(url).catch(() => {}); return c.focus(); }
    }
    return self.clients.openWindow(url);
  }));
});
