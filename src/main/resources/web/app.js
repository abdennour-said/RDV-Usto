/*
 * RDV USTO, phone version. One page that draws every screen itself (no framework).
 *
 * - The data comes from the server at /api/... as JSON (see the Java package "web").
 * - Every label is written in French and translated with the same language files as the desktop app
 *   (t("Réserver") -> "Book" / "حجز"); Arabic turns the page right-to-left.
 * - Texts typed by people are always put in the page as text (textContent), never as HTML.
 */
"use strict";

// =====================================================================
// State, translation, small helpers
// =====================================================================
const S = {
  lang: localStorage.getItem("rdv.lang") || (navigator.language || "fr").slice(0, 2),
  table: {},
  me: null,          // {user, lang, mode, accent, unread, mustChangePassword}
  cache: {},         // lists kept between a list and its detail page
  booking: null,     // the appointment being booked: {service, date, time, reason}
};
if (!["fr", "en", "ar"].includes(S.lang)) S.lang = "fr";

const ACCENTS = {
  BLEU: ["#007AFF", "#0A84FF"], VERT: ["#248A3D", "#30D158"],
  BORDEAUX: ["#C9234D", "#FF375F"], BRUN: ["#8B6A45", "#C4A47C"],
};
const LOCALES = { fr: "fr-FR", en: "en-GB", ar: "ar-DZ" };

/** The text in the user's language (the French text is the key, like on the desktop). */
function t(fr) { return S.table[fr] || fr; }
/** t() with {0}, {1}... replaced. */
function f(pattern, ...args) { return t(pattern).replace(/\{(\d)\}/g, (_, i) => String(args[i] ?? "")); }

/** Makes an element: h("div", {class: "x", onclick: fn}, "text", child...). */
function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props || {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k === "class") el.className = v;
    else if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
    else if (k === "value") el.value = v;
    else if (k === "style") el.style.cssText = v;     // through the DOM: the page's security policy blocks style="" attributes
    else el.setAttribute(k, v === true ? "" : v);
  }
  for (const kid of kids.flat()) {
    if (kid === null || kid === undefined || kid === false) continue;
    el.append(kid instanceof Node ? kid : document.createTextNode(String(kid)));
  }
  return el;
}

const ICONS = {
  home: "M3 11 12 4l9 7M5 10v10h5v-6h4v6h5V10",
  book: "M4 6.5A1.5 1.5 0 0 1 5.5 5h13A1.5 1.5 0 0 1 20 6.5V19a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 19zM8 3v4M16 3v4M4 10h16M12 13v5M9.5 15.5h5",
  cal: "M4 6.5A1.5 1.5 0 0 1 5.5 5h13A1.5 1.5 0 0 1 20 6.5V19a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 19zM8 3v4M16 3v4M4 10h16M8 14h2M14 14h2M8 17h2",
  more: "M5 12h.01M12 12h.01M19 12h.01",
  bell: "M6 9a6 6 0 0 1 12 0c0 6 3 7 3 7H3s3-1 3-7M10 20a2 2 0 0 0 4 0",
  user: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0",
  users: "M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20a6.5 6.5 0 0 1 13 0M16 4.5a3.5 3.5 0 0 1 0 6.5M18 14a6 6 0 0 1 3.5 6",
  inbox: "M4 13l2-8h12l2 8v6H4zM4 13h5l1 2h4l1-2h5",
  chat: "M5 5h14a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-9l-5 4v-4H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z",
  shield: "M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z",
  chart: "M3 20h18M6 16v-5M11 16V6M16 16v-8",
  search: "M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM20 20l-4-4",
  chev: "M9 6l6 6-6 6",
  back: "M15 6l-6 6 6 6",
  check: "M5 12.5l4.5 4.5L19 7",
  headset: "M4 14v-2a8 8 0 0 1 16 0v2M4 14h3v5H5a1 1 0 0 1-1-1zM20 14h-3v5h2a1 1 0 0 0 1-1z",
  folder: "M3 7a1 1 0 0 1 1-1h5l2 2h9a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z",
  send: "M4 12l16-8-6 16-2-7z",
  lock: "M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3",
  logout: "M15 4h4v16h-4M10 8l-4 4 4 4M6 12h10",
  globe: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
  key: "M15 9a3 3 0 1 0 0-.01M13 11l-9 9M7 17l2 2M5 19l2 2",
  pen: "M4 20h4L19 9l-4-4L4 16zM14 6l4 4",
  eye: "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
  eyeOff: "M3 3l18 18M10.6 5.1A10 10 0 0 1 12 5c6.5 0 10 7 10 7a17 17 0 0 1-3.2 4.2M6.6 6.6C3.8 8.4 2 12 2 12s3.5 7 10 7a9.7 9.7 0 0 0 4.4-1M9.9 9.9a3 3 0 0 0 4.2 4.2",
  help: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.7.3-1 .9-1 1.7M12 17h.01",
  palette: "M12 3a9 9 0 1 0 0 18c1 0 1.5-.7 1.5-1.5 0-1.2-1-1.5-1-2.5S13.3 15 14.5 15H17a4 4 0 0 0 4-4c0-4.4-4-8-9-8zM7.5 11h.01M10 7.5h.01M14.5 7.5h.01",
  pin: "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21zM12 12a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z",
  clock: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 2",
  info: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v6M12 7.5h.01",
  star: "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8L3.5 9.7l5.9-.9z",
  refresh: "M20 11a8 8 0 0 0-14.3-4.9L4 8M4 4v4h4M4 13a8 8 0 0 0 14.3 4.9L20 16M20 20v-4h-4",
  grid: "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z",
  sparkle: "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z",
  mail: "M4 6h16v12H4zM4 7l8 6 8-6",
  phone: "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a1 1 0 0 1-1 1A16 16 0 0 1 4 5a1 1 0 0 1 1-1z",
  id: "M4 6h16v12H4zM9 11a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM6 16a3 3 0 0 1 6 0M14 9h4M14 13h3",
  school: "M2 9l10-5 10 5-10 5zM6 11v5c3 2.5 9 2.5 12 0v-5M22 9v6",
  x: "M6 6l12 12M18 6L6 18",
  sun: "M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4",
  doc: "M7 3h7l5 5v13H7zM14 3v5h5M10 13h6M10 17h6",
  list: "M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01",
  board: "M4 4h4v16H4zM10 4h4v10h-4zM16 4h4v13h-4z",
  week: "M4 5h16v15H4zM4 10h16M9 10v10M14 10v10",
  face: "M7 3H5a2 2 0 0 0-2 2v2M17 3h2a2 2 0 0 1 2 2v2M7 21H5a2 2 0 0 1-2-2v-2M17 21h2a2 2 0 0 0 2-2v-2M9 9v1M15 9v1M12 9v4h-1M9 16c1.7 1.3 4.3 1.3 6 0",
};

/** Maw3idi's face (the assistant): a small calendar that smiles, with a gold spark. Eyes blink by CSS. */
function maw3idi(size = 28) {
  const ns = "http://www.w3.org/2000/svg";
  const el = (tag, attrs) => { const e = document.createElementNS(ns, tag); for (const k in attrs) e.setAttribute(k, attrs[k]); return e; };
  const svg = el("svg", { width: size, height: size, viewBox: "0 0 24 24", class: "mark", "aria-hidden": "true" });
  svg.append(
    el("path", { d: "M7.2 4.2v3.4M13.8 4.2v3.4", stroke: "currentColor", "stroke-width": "1.8", "stroke-linecap": "round", class: "mk-body-s" }),
    el("rect", { x: "3.6", y: "6.4", width: "13.8", height: "13", rx: "3.4", class: "mk-body" }),
    el("g", { class: "mk-eyes" }, el("circle", { cx: "8.1", cy: "12.2", r: "1.15" }), el("circle", { cx: "12.9", cy: "12.2", r: "1.15" })),
    el("path", { d: "M7.6 15.3q2.9 2.3 5.8 0", fill: "none", "stroke-width": "1.6", "stroke-linecap": "round", class: "mk-smile" }),
    el("path", { d: "M19.6 2.6l.9 2.4 2.4.9-2.4.9-.9 2.4-.9-2.4-2.4-.9 2.4-.9z", class: "mk-spark" }));
  return svg;
}
function icon(name, size = 24) {
  const ns = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(ns, "svg");
  svg.setAttribute("width", size); svg.setAttribute("height", size); svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("fill", "none"); svg.setAttribute("stroke", "currentColor");
  svg.setAttribute("stroke-width", name === "more" ? "3" : "1.8");
  svg.setAttribute("stroke-linecap", "round"); svg.setAttribute("stroke-linejoin", "round");
  svg.setAttribute("aria-hidden", "true");
  const p = document.createElementNS(ns, "path");
  p.setAttribute("d", ICONS[name] || "");
  svg.append(p);
  return svg;
}

/** Latin codes (RDV-0011, #0001, e-mails, numbers) kept left-to-right inside Arabic text. */
function ltr(text) { return text ? "\u2066" + text + "\u2069" : text; }

function initials(name) {
  return (name || "?").split(/\s+/).filter(Boolean).slice(0, 2).map(w => w[0]).join("").toUpperCase();
}

/** The pill of a status, coloured like on the desktop. */
function pill(status, label) {
  const tone = {
    PENDING: "warn", CONFIRMED: "ok", IN_PROGRESS: "accent", DONE: "", ABSENT: "bad", CANCELLED: "bad",
    NEW: "accent", IN_REVIEW: "warn", ACCEPTED: "ok", REJECTED: "bad", WAITING: "", RESOLVED: "ok",
  }[status] ?? "";
  return h("span", { class: "pill " + tone }, h("span", { class: "dot" }), label);
}

function toast(text) {
  const box = document.getElementById("toast");
  box.replaceChildren(h("div", { class: "hide" }, text));
  const el = box.firstChild;
  requestAnimationFrame(() => el.classList.remove("hide"));
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => { el.classList.add("hide"); setTimeout(() => el.remove(), 250); }, 2600);
}

// =====================================================================
// Talking to the server
// =====================================================================
async function api(method, path, body) {
  let res;
  try {
    res = await fetch("/api" + path, {
      method, credentials: "same-origin",
      headers: { "X-Lang": S.lang, "X-RDV": "1", "Content-Type": "application/json" },
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch (e) {
    throw new Error(t("Le serveur ne répond pas. Vérifiez que l'ordinateur est allumé et sur le même Wi-Fi."));
  }
  let data = {};
  try { data = await res.json(); } catch (e) { /* empty answer */ }
  if (res.status === 401 && path !== "/login") { S.me = null; go("login"); throw new Error(data.error || ""); }
  if (!res.ok) throw new Error(data.error || t("Erreur du serveur."));
  return data;
}
// ---- speed: answers are kept 45 s (a page you come back to opens at once), refreshed quietly after 4 s,
// and the data of each page is learned so it can be loaded before you open it.
const CACHE = new Map();
const NO_CACHE = /^\/(assistant|me\b|i18n|login|logout|lang|push)/;
const ROUTE_PATHS = JSON.parse(localStorage.getItem("rdv.paths") || "{}");
let routeKey = null;                      // the page being built (to learn its data)
function get(path, opts = {}) {
  if (NO_CACHE.test(path)) return api("GET", path);
  const key = S.lang + path;
  if (routeKey && !opts.ahead) learn(routeKey, path);
  const c = CACHE.get(key);
  const age = c ? Date.now() - c.t : Infinity;
  if (c && age < 45000) {
    if (age > 4000 && !c.refreshing) refresh(key, path, c);
    return c.p.then(clone);
  }
  const p = api("GET", path);
  CACHE.set(key, { t: Date.now(), p });
  p.catch(() => CACHE.delete(key));
  return p.then(clone);
}
const clone = (d) => (typeof structuredClone === "function" ? structuredClone(d) : JSON.parse(JSON.stringify(d)));
function refresh(key, path, c) {
  c.refreshing = true;
  api("GET", path).then(async (fresh) => {
    const old = await c.p.catch(() => null);
    CACHE.set(key, { t: Date.now(), p: Promise.resolve(fresh) });
    if (JSON.stringify(old) !== JSON.stringify(fresh)) quietRender();
  }).catch(() => { c.refreshing = false; });
}
function learn(route, path) {
  const list = ROUTE_PATHS[route] || (ROUTE_PATHS[route] = []);
  if (!list.includes(path) && !/[?&](id|date)=/.test(path)) {
    list.push(path); if (list.length > 6) list.shift();
    clearTimeout(learn.t); learn.t = setTimeout(() => localStorage.setItem("rdv.paths", JSON.stringify(ROUTE_PATHS)), 500);
  }
}
/** Loads a page's data before it is opened (finger down on a tab or a row). */
function prefetch(route) { (ROUTE_PATHS[route] || []).forEach(p => { if (!CACHE.has(S.lang + p)) get(p, { ahead: true }).catch(() => {}); }); }
async function post(path, body) {
  const r = await api("POST", path, body || {});
  if (!path.startsWith("/assistant")) CACHE.clear();      // something changed: ask again
  return r;
}
/** Draws the page again with fresher data, without moving (only when nothing is being typed or opened). */
let quietTimer = null;
function quietRender() {
  clearTimeout(quietTimer);
  quietTimer = setTimeout(() => {
    const a = document.activeElement;
    if (!shell || document.querySelector(".sheet-wrap, .sheet") || (a && /INPUT|TEXTAREA|SELECT/.test(a.tagName))) return;
    if (lastRoute && lastRoute.key === "assistant") return;
    render({ quiet: true });
  }, 150);
}

async function loadLanguage(code) {
  S.lang = code;
  localStorage.setItem("rdv.lang", code);
  const data = await get("/i18n?lang=" + code);
  S.table = data.table || {};
  document.documentElement.lang = code;
  document.documentElement.dir = data.rtl ? "rtl" : "ltr";
  document.title = "RDV USTO";
}

/** The account's accent colour and light / dark mode (as chosen in the desktop app). */
function applyLook() {
  const dark = S.me?.mode === "DARK" || (S.me?.mode === "SYSTEM" && matchMedia("(prefers-color-scheme: dark)").matches);
  document.documentElement.classList.toggle("dark", !!dark);
  const pair = ACCENTS[S.me?.accent] || ACCENTS.BLEU;
  const accent = dark ? pair[1] : pair[0];
  document.documentElement.style.setProperty("--accent", accent);
  document.documentElement.style.setProperty("--accent-soft", accent + (dark ? "33" : "1F"));
  document.querySelector('meta[name="theme-color"]').setAttribute("content", dark ? "#000000" : "#F2F2F7");
}

// =====================================================================
// Pages: the address after # says which one ("#/book", "#/request/12")
// =====================================================================
function go(path) {
  if (location.hash === "#/" + path) render(); else location.hash = "#/" + path;
}
window.addEventListener("hashchange", () => render());

/** The bottom tabs of each role (Maw3idi has its own round button next to them). */
function tabsFor(role) {
  switch (role) {
    case "STUDENT": return [["home", "Accueil", "home"], ["book", "Réserver", "book"], ["appointments", "Mes RDV", "cal"], ["more", "Plus", "more"]];
    case "MANAGER": case "DEPT_MANAGER": return [["dash", "Accueil", "home"], ["agenda", "Agenda", "cal"], ["requests", "Demandes", "chat"], ["mgrMore", "Plus", "more"]];
    case "ADMIN": return [["overview", "Accueil", "chart"], ["adminAppts", "RDV", "cal"], ["users", "Utilisateurs", "users"], ["adminMore", "Plus", "more"]];
    case "SUPPORT": return [["tickets", "Demandes", "inbox"], ["students", "Étudiants", "folder"], ["notifications", "Alertes", "bell"], ["account", "Compte", "user"]];
  }
  return [];
}

const PAGES = {};   // filled below: PAGES.home = async (page, args) => {...}

/** The pages each role may open (the server refuses the others' data anyway). */
const ROLE_PAGES = {
  STUDENT: ["home", "book", "appointments", "appt", "more", "requestsStudent", "support", "ticket"],
  MANAGER: ["dash", "agenda", "requests", "request", "mgrMore", "stats", "slots", "news", "serviceFaq"],
  DEPT_MANAGER: ["dash", "agenda", "requests", "request", "mgrMore", "stats", "slots", "news", "serviceFaq"],
  ADMIN: ["overview", "adminAppts", "users", "user", "audit", "adminMore", "services", "departments", "managers", "reports", "news"],
  SUPPORT: ["tickets", "sticket", "students", "student"],
};
const COMMON_PAGES = ["notifications", "account", "password", "assistant", "faq"];

/** Which tab a page belongs to (for the tab bar's highlight). */
const TAB_PARENT = { book: "book", appt: "appointments", request: "requests", ticket: "more", requestsStudent: "more", support: "more",
  password: "account", sticket: "tickets", student: "students", user: "users", audit: "adminMore", services: "adminMore", faq: "more",
  stats: "mgrMore", slots: "mgrMore", serviceFaq: "mgrMore", departments: "adminMore", managers: "adminMore", reports: "adminMore" };

const reduceMotion = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
const wait = (ms) => new Promise(r => setTimeout(r, ms));
let lastRoute = null;
let shell = null;

async function render(opts = {}) {
  const app = document.getElementById("app");
  if (!opts.quiet) closeSheet();
  if (!S.me || S.me.mustChangePassword) {
    shell = null; lastRoute = null;
    if (!S.me) loginPage(app); else passwordPage(app, true);
    return;
  }
  const [name, ...args] = location.hash.replace(/^#\/?/, "").split("/").filter(Boolean);
  const tabs = tabsFor(S.me.user.role);
  const mine = [...(ROLE_PAGES[S.me.user.role] || []), ...COMMON_PAGES];
  const key = PAGES[name] && mine.includes(name) ? name : tabs[0][0];
  const isTab = tabs.some(([k]) => k === key);
  const depth = (isTab ? 0 : 1) + args.length;
  const route = key + "/" + args.join("/");
  let dir = "none";
  if (opts.quiet) dir = "none";
  else if (lastRoute && lastRoute.route !== route) {
    dir = depth > lastRoute.depth ? "push" : depth < lastRoute.depth ? "pop" : key !== lastRoute.key ? "tab" : "fade";
  }
  if (opts.quiet && (!lastRoute || lastRoute.route !== route)) return;
  lastRoute = { key, depth, route };

  const firstShell = !shell || !app.contains(shell.nav);
  if (firstShell) { shell = buildShell(app, tabs); prefetchTabs(tabs); if (!reduceMotion()) app.classList.add("app-enter"); setTimeout(() => app.classList.remove("app-enter"), 900); }
  updateTabs(tabs, key);
  shell.fab.classList.toggle("on", key === "assistant");

  const page = h("main", { class: "page" });
  let done = false;
  routeKey = key;
  const work = (async () => {
    try {
      await PAGES[key](page, args);
    } catch (e) {
      if (e.message) page.append(h("div", { class: "card" }, h("p", { class: "error-text" }, e.message),
        h("button", { class: "btn soft", onclick: () => render() }, t("Réessayer"))));
    } finally { done = true; if (routeKey === key) routeKey = null; }
  })();
  // a page kept in memory is ready at once; otherwise move now with a skeleton, the data fills it in
  await Promise.race([work, wait(dir === "none" ? 0 : 70)]);
  let skeleton = null;
  if (!done) { skeleton = skeletonOf(); page.prepend(skeleton); work.then(() => skeleton.remove()); }
  const y = window.scrollY;
  if (opts.quiet) {
    if (!done) await work;
    skeleton?.remove();
    shell.main.replaceWith(page); shell.main = page;
    window.scrollTo(0, y);
  } else {
    slidePages(dir, shell.main, page, y);
    shell.main = page;
  }
  shell.nav.classList.remove("compact");
  await work;
  updateMiniHead();
}

/** Grey shapes in the page's place while its data arrives. */
function skeletonOf() {
  return h("div", { class: "skeleton", "aria-hidden": "true" }, h("i", { class: "sk-title" }), h("i", { class: "sk-card" }),
    h("i", { class: "sk-row" }), h("i", { class: "sk-row" }), h("i", { class: "sk-row" }));
}

/** Loads the data of every tab in the background, so the first tap on a tab is instant too. */
function prefetchTabs(tabs) {
  const run = () => tabs.forEach(([k]) => prefetch(k));
  ("requestIdleCallback" in window) ? requestIdleCallback(run, { timeout: 1500 }) : setTimeout(run, 600);
}

/** The old page and the new one move together like iOS (only transform and opacity: smooth on phones). */
let sliding = [];
function slidePages(dir, old, page, y) {
  sliding.forEach(a => a.finish()); sliding = [];
  document.querySelectorAll(".page.leaving").forEach(p => p.remove());
  if (dir === "none" || reduceMotion() || !old.isConnected) {
    old.replaceWith(page); window.scrollTo(0, 0);
    if (dir !== "none" && !old.isConnected) page.classList.add("enter-tab");
    return;
  }
  const rtl = document.documentElement.dir === "rtl" ? -1 : 1;
  old.classList.add("leaving");
  old.style.top = -y + "px";
  old.after(page);
  window.scrollTo(0, 0);
  const ease = "cubic-bezier(.32,.72,0,1)";
  const mine = [];
  const go2 = (el, frames, ms) => { const a = el.animate(frames, { duration: ms, easing: ease, fill: "both" }); sliding.push(a); mine.push(a); return a; };
  let last;
  if (dir === "push") {
    page.classList.add("on-top");
    go2(old, [{ transform: "translateX(0)", opacity: 1 }, { transform: `translateX(${-28 * rtl}%)`, opacity: .55 }], 420);
    last = go2(page, [{ transform: `translateX(${100 * rtl}%)` }, { transform: "translateX(0)" }], 420);
  } else if (dir === "pop") {
    old.classList.add("on-top");
    go2(page, [{ transform: `translateX(${-28 * rtl}%)`, opacity: .55 }, { transform: "translateX(0)", opacity: 1 }], 380);
    last = go2(old, [{ transform: "translateX(0)" }, { transform: `translateX(${100 * rtl}%)` }], 380);
  } else {
    go2(old, [{ opacity: 1 }, { opacity: 0 }], 120);
    last = go2(page, [{ opacity: 0, transform: "translateY(10px) scale(.985)" }, { opacity: 1, transform: "none" }], 260);
  }
  const end = () => { old.remove(); page.classList.remove("on-top"); mine.forEach(a => a.cancel()); sliding = sliding.filter(a => !mine.includes(a)); };
  last.finished.then(end, end);
}

/** The parts that stay while pages change: the page, the floating glass tab bar, Maw3idi's round button. */
function buildShell(app, tabs) {
  const main = h("main", { class: "page" });
  const indicator = h("span", { class: "tab-ind", "aria-hidden": "true" });
  const links = tabs.map(([k, label, ic]) => h("a", { href: "#/" + k, "data-tab": k, onclick: (e) => {
    if (lastRoute && lastRoute.key === k && lastRoute.depth === 0) { e.preventDefault(); window.scrollTo({ top: 0, behavior: "smooth" }); }
    if (navigator.vibrate) navigator.vibrate(6);
  } }, h("span", { class: "tab-ic" }, icon(ic, 25)), h("span", { class: "tab-label" }, t(label))));
  const nav = h("nav", { class: "tabbar glass", "aria-label": t("Navigation") }, indicator, ...links);
  nav.style.setProperty("--n", tabs.length);
  liquidDrag(nav, indicator, links, tabs);
  const fab = h("button", { class: "fab glass", "aria-label": "Maw3idi", onclick: () => go("assistant") }, maw3idi(30));
  const mini = h("header", { class: "minihead glass", "aria-hidden": "true" }, h("button", { class: "mini-back", tabindex: "-1" }, icon("back", 22)), h("b", {}));
  app.replaceChildren(mini, main, nav, fab);
  return { main, nav, fab, indicator, links, mini };
}

/**
 * Hold the tab bar and slide the finger: the glass drop lifts like a lens, follows the finger and stretches
 * with its speed; the tab under it grows. Let go: it settles on that tab (with a little spring) and opens it.
 */
function liquidDrag(nav, ind, links, tabs) {
  let drag = null;
  const n = tabs.length;
  const rtl = () => document.documentElement.dir === "rtl";
  const slot = () => (nav.clientWidth - 10) / n;
  const indexAt = (x) => {
    const r = nav.getBoundingClientRect();
    const from = rtl() ? r.right - x : x - r.left;
    return Math.max(0, Math.min(n - 1, Math.floor((from - 5) / slot())));
  };
  const place = (x, vx) => {
    const r = nav.getBoundingClientRect(), w = slot();
    const from = (rtl() ? r.right - x : x - r.left) - 5 - w / 2;
    const px = Math.max(-6, Math.min((n - 1) * w + 6, from));
    const stretch = Math.min(Math.abs(vx) * 0.22, 0.32);
    ind.style.translate = (rtl() ? -px : px) + "px 0";
    ind.style.scale = (1.14 + stretch) + " " + (1.14 - stretch * 0.55);
  };
  nav.addEventListener("pointerdown", (e) => {
    if (e.button > 0 || drag) return;
    drag = { id: e.pointerId, x0: e.clientX, x: e.clientX, t: performance.now(), vx: 0, moved: false, hover: indexAt(e.clientX),
      hold: setTimeout(() => lift(), 160) };
    prefetch(tabs[drag.hover][0]);
  });
  const lift = () => {
    if (!drag || drag.lifted) return;
    drag.lifted = true;
    try { nav.setPointerCapture(drag.id); } catch (e) { /* the finger already left */ }
    nav.classList.add("dragging");
    ind.classList.remove("hidden");
    place(drag.x, 0);
    hoverTab(drag.hover);
    if (navigator.vibrate) navigator.vibrate(8);
  };
  const hoverTab = (i) => links.forEach((a, j) => a.classList.toggle("under", j === i));
  nav.addEventListener("pointermove", (e) => {
    if (!drag || e.pointerId !== drag.id) return;
    const now = performance.now(), dt = Math.max(1, now - drag.t);
    drag.vx = drag.vx * 0.6 + ((e.clientX - drag.x) / dt) * 0.4;          // pixels per millisecond
    drag.x = e.clientX; drag.t = now;
    if (!drag.lifted && Math.abs(e.clientX - drag.x0) > 8) lift();
    if (!drag.lifted) return;
    drag.moved = true;
    place(e.clientX, drag.vx);
    clearTimeout(drag.rest);                                   // the finger stops: the drop becomes round again
    const x = e.clientX;
    drag.rest = setTimeout(() => { if (drag && drag.lifted) { drag.vx = 0; place(x, 0); } }, 90);
    const i = indexAt(e.clientX);
    if (i !== drag.hover) { drag.hover = i; hoverTab(i); prefetch(tabs[i][0]); if (navigator.vibrate) navigator.vibrate(4); }
  });
  const end = (e, cancelled) => {
    if (!drag || (e && e.pointerId !== drag.id)) return;
    clearTimeout(drag.hold); clearTimeout(drag.rest);
    const d = drag; drag = null;
    if (!d.lifted) return;                                   // a simple tap: the link opens the tab as usual
    nav.classList.remove("dragging");
    hoverTab(-1);
    const i = cancelled ? null : indexAt(d.x);
    // from where the finger left it, back to the tab's place with a spring
    // clearing the finger's position lets the CSS spring carry the drop from there to its tab
    ind.style.translate = ""; ind.style.scale = "";
    if (i !== null) ind.style.setProperty("--i", i);
    nav.dataset.justDragged = "1";
    setTimeout(() => delete nav.dataset.justDragged, 350);
    if (i !== null) { const k = tabs[i][0]; if (!lastRoute || lastRoute.route !== k + "/") go(k); }
  };
  nav.addEventListener("pointerup", (e) => end(e, false));
  nav.addEventListener("pointercancel", (e) => end(e, true));
  // after a drag the finger is lifted over a link: that click must not open it a second time
  nav.addEventListener("click", (e) => { if (nav.dataset.justDragged) { e.preventDefault(); e.stopPropagation(); } }, true);
  nav.addEventListener("contextmenu", (e) => e.preventDefault());
}

function updateTabs(tabs, current) {
  const moreTab = tabs.some(([k]) => k === "adminMore") ? "adminMore" : tabs.some(([k]) => k === "mgrMore") ? "mgrMore" : "more";
  const active = tabs.some(([k]) => k === current) ? current
    : (["account", "notifications", "assistant", "faq", "password", "news"].includes(current) && tabs.some(([k]) => k === moreTab) && !tabs.some(([k]) => k === "account")
        ? (current === "password" ? moreTab : moreTab) : (TAB_PARENT[current] || ""));
  const i = tabs.findIndex(([k]) => k === active);
  shell.links.forEach((a, j) => {
    a.toggleAttribute("aria-current", j === i);
    if (j === i) a.setAttribute("aria-current", "page");
    a.querySelector(".badge")?.remove();
    const k = tabs[j][0];
    const n = k === "notifications" ? S.me.unread : 0;
    if (n > 0) a.querySelector(".tab-ic").append(h("span", { class: "badge" }, n > 99 ? "99+" : n));
  });
  const ind = shell.indicator;
  const before = ind.style.getPropertyValue("--i");
  ind.classList.toggle("hidden", i < 0);
  if (i >= 0) ind.style.setProperty("--i", i);
  // the liquid stretch while it slides (when the browser shows no page transition)
  if (before !== "" && i >= 0 && String(i) !== before && !reduceMotion() && !shell.nav.dataset.justDragged) {
    ind.animate([{ scale: "1 1" }, { scale: "1.25 .86" }, { scale: "1 1" }], { duration: 420, easing: "cubic-bezier(.3,.7,.4,1)" });
  }
}

// a finger on a link: its page's data starts loading before the finger is lifted
document.addEventListener("pointerdown", (e) => {
  const a = e.target.closest && e.target.closest('a[href^="#/"]');
  if (a) prefetch(a.getAttribute("href").slice(2).split("/")[0]);
}, { passive: true, capture: true });

// the tab bar gets smaller while you scroll down and comes back when you scroll up; the small title appears
let lastY = 0;
window.addEventListener("scroll", () => {
  if (!shell) return;
  const y = window.scrollY;
  if (y > 80 && y > lastY + 6) shell.nav.classList.add("compact");
  else if (y < lastY - 6 || y < 40) shell.nav.classList.remove("compact");
  lastY = y;
  updateMiniHead();
}, { passive: true });

function updateMiniHead() {
  if (!shell) return;
  const top = shell.main.querySelector(".top h1");
  const show = !!top && top.getBoundingClientRect().bottom < 8;
  shell.mini.classList.toggle("show", show);
  shell.mini.setAttribute("aria-hidden", String(!show));
}

/** The top of a page: an optional back link, the title, the bell. */
function pageTop(page, title, opts = {}) {
  if (opts.back) {
    page.append(h("button", { class: "back", onclick: () => (typeof opts.back === "function" ? opts.back() : go(opts.back)) },
      icon("back", 22), t("Retour")));
  }
  if (shell) {
    shell.mini.querySelector("b").textContent = title;
    const mb = shell.mini.querySelector(".mini-back");
    mb.hidden = !opts.back;
    mb.onclick = () => (typeof opts.back === "function" ? opts.back() : go(opts.back));
  }
  const row = h("div", { class: "top" }, h("h1", {}, title, opts.sub ? h("span", { class: "sub" }, opts.sub) : null));
  if (opts.bell !== false && !opts.back && !tabsFor(S.me.user.role).some(([k]) => k === "notifications")) {
    const bell = h("button", { class: "icon-btn", "aria-label": t("Notifications"), onclick: () => go("notifications") }, icon("bell", 22));
    if (S.me.unread > 0) bell.append(h("span", { class: "badge" }, S.me.unread));
    row.append(bell);
  }
  page.append(row);
}

function spinner() { return h("div", { class: "loading" }, h("div", { class: "spinner", role: "progressbar", "aria-label": t("Chargement…") })); }

/** Shows a spinner in {@code box} while {@code work} runs, then what it returns. */
async function loadInto(box, work) {
  box.replaceChildren(spinner());
  try {
    const content = await work();
    box.replaceChildren(...[content].flat().filter(Boolean));
  } catch (e) {
    if (e.message) box.replaceChildren(h("p", { class: "error-text" }, e.message));
  }
}

function empty(text, emoji = "📭") { return h("div", { class: "empty" }, h("span", { class: "big", "aria-hidden": "true" }, emoji), text); }

function seg(options, current, onPick) {
  const bar = h("div", { class: "seg", role: "group" });
  for (const [value, label] of options) {
    bar.append(h("button", { type: "button", "aria-pressed": String(value === current), onclick: () => {
      bar.querySelectorAll("button").forEach(b => b.setAttribute("aria-pressed", "false"));
      bar.children[options.findIndex(o => o[0] === value)].setAttribute("aria-pressed", "true");
      onPick(value);
    } }, t(label)));
  }
  return bar;
}

// ---------- bottom sheet: choices and confirmations ----------
function openSheet(...content) {
  closeSheet();
  const scrim = h("div", { class: "scrim", onclick: closeSheet });
  const sheet = h("div", { class: "sheet", role: "dialog", "aria-modal": "true" }, h("div", { class: "grab" }), ...content);
  document.body.append(scrim, sheet);
  requestAnimationFrame(() => { scrim.classList.add("open"); sheet.classList.add("open"); });
  const first = sheet.querySelector("button, textarea, input, select");
  if (first) setTimeout(() => first.focus(), 50);
  document.addEventListener("keydown", escClose);
  return sheet;
}
function escClose(e) { if (e.key === "Escape") closeSheet(); }
function closeSheet() {
  document.removeEventListener("keydown", escClose);
  document.querySelectorAll(".sheet, .scrim").forEach(el => {
    el.classList.remove("open");
    setTimeout(() => el.remove(), 260);
  });
}

/** "Are you sure?" with one action; {@code run} returns a promise. */
function confirmSheet(title, lines, actionLabel, run, danger = false) {
  const err = h("p", { class: "error-text" });
  const go = h("button", { class: "btn " + (danger ? "danger" : ""), onclick: async () => {
    go.disabled = true;
    try { await run(); closeSheet(); } catch (e) { err.textContent = e.message; go.disabled = false; }
  } }, actionLabel);
  openSheet(h("h3", {}, title), lines.length ? summary(lines) : null, err, go,
    h("button", { class: "btn plain", onclick: closeSheet }, t("Annuler")));
}

function summary(lines) {
  return h("div", { class: "summary" }, lines.filter(l => l[1]).map(([k, v]) => h("div", {}, h("span", {}, t(k)), h("b", {}, v))));
}

function row(opts) {
  const tag = opts.onclick ? "button" : "div";
  return h(tag, { class: "row", type: opts.onclick ? "button" : null, onclick: opts.onclick },
    opts.lead || null,
    h("div", { class: "main" }, h("div", { class: "title" }, opts.title), opts.meta ? h("div", { class: "meta" }, opts.meta) : null,
      opts.below || null),
    opts.end ? h("div", { class: "end" }, opts.end) : null,
    opts.onclick ? h("span", { class: "chev" }, icon("chev", 18)) : null);
}

function timeBox(a) {
  return h("div", { class: "time-box" }, h("b", {}, a.time), h("span", {}, a.end));
}

// =====================================================================
// Login, password, account (every role)
// =====================================================================
function loginPage(app) {
  const id = h("input", { type: "text", autocomplete: "username", autocapitalize: "none", spellcheck: "false", id: "login-id",
    placeholder: " ", inputmode: "email" });
  const pw = h("input", { type: "password", autocomplete: "current-password", id: "login-pw", placeholder: " " });
  const field = (input, ic, label, extra) => h("label", { class: "in float", for: input.id },
    h("span", { class: "in-ic" }, icon(ic, 20)), h("span", { class: "in-box" }, input, h("span", { class: "in-label" }, label)), extra || null);
  const eye = h("button", { type: "button", class: "eye", "aria-label": t("Afficher le mot de passe"), onclick: (e) => {
    e.preventDefault();
    const show = pw.type === "password";
    pw.type = show ? "text" : "password";
    eye.replaceChildren(icon(show ? "eyeOff" : "eye", 22));
    eye.classList.remove("blink"); void eye.offsetWidth; eye.classList.add("blink");
    eye.setAttribute("aria-label", t(show ? "Masquer le mot de passe" : "Afficher le mot de passe"));
    pw.focus();
  } }, icon("eye", 22));
  const err = h("p", { class: "error-text", role: "alert" });
  const label = h("span", { class: "btn-label" }, t("Se connecter"), icon("chev", 18));
  const btn = h("button", { class: "btn big shine", type: "submit" }, label);
  const fail = (text) => {
    err.textContent = text;
    if (!reduceMotion()) card.animate([{ translate: "0" }, { translate: "-10px" }, { translate: "8px" }, { translate: "-5px" }, { translate: "2px" }, { translate: "0" }],
      { duration: 420, easing: "ease-out" });
    if (navigator.vibrate) navigator.vibrate([12, 40, 12]);
  };
  const card = h("form", { class: "login-card glass", novalidate: "", onsubmit: async (e) => {
    e.preventDefault();
    if (!id.value.trim() || !pw.value) { fail(t("Veuillez remplir tous les champs.")); return; }
    btn.disabled = true; err.textContent = "";
    btn.replaceChildren(h("span", { class: "spin" }), h("span", {}, t("Connexion…")));
    try {
      const me = await post("/login", { id: id.value.trim(), password: pw.value, lang: S.lang });
      pw.value = "";
      btn.classList.add("success");
      btn.replaceChildren(h("span", { class: "check-draw" }, icon("check", 24)));
      if (navigator.vibrate) navigator.vibrate(10);
      if (!reduceMotion()) { await wait(380); root.classList.add("leaving"); await wait(420); }
      S.me = me;
      applyLook();
      go("");
      if (!me.mustChangePassword) setTimeout(offerFaceId, 1300);
    } catch (ex) {
      btn.disabled = false; btn.replaceChildren(label);
      fail(ex.message); pw.select();
    }
  } },
    field(id, "user", t("E-mail ou matricule")),
    field(pw, "lock", t("Mot de passe"), eye),
    err, btn);
  const langs = h("div", { class: "langs glass", role: "group", "aria-label": t("Langue") },
    [["fr", "FR"], ["en", "EN"], ["ar", "عربي"]].map(([code, name]) =>
      h("button", { type: "button", "aria-pressed": String(S.lang === code), lang: code, onclick: async () => {
        await loadLanguage(code); render(); } }, name)));
  const logo = h("div", { class: "login-logo" }, h("span", { class: "logo-ring", "aria-hidden": "true" }),
    h("span", { class: "logo-face" }, h("img", { src: "/api/brand/logo", alt: "", width: "84", height: "84" }), h("i", { class: "logo-shine" })));
  const brand = h("p", { class: "login-brand" }, "USTO-MB");
  get("/brand").then(b => { brand.textContent = b.name; }).catch(() => {});
  // the welcome words rise one after the other (whole words: Arabic letters must stay joined)
  const title = h("h1", { class: "login-title" }, t("Bienvenue").split(" ").flatMap((w, i) => {
    const sp = h("span", {}, w); sp.style.animationDelay = (160 + i * 90) + "ms"; return [sp, " "]; }));
  // a line that changes every few seconds: what the app does
  const lines = ["Réservez un rendez-vous en quelques secondes", "Suivez vos demandes en temps réel", "Maw3idi répond à vos questions"].map(t);
  const tagline = h("p", { class: "tagline", "aria-live": "off" }, h("span", { class: "tg tg-in" }, lines[0]));
  let li = 0;
  const cycle = setInterval(() => {
    if (!tagline.isConnected) { clearInterval(cycle); return; }
    li = (li + 1) % lines.length;
    const old = tagline.firstChild, next = h("span", { class: "tg tg-in" }, lines[li]);
    old.classList.replace("tg-in", "tg-out");
    tagline.append(next);
    setTimeout(() => old.remove(), 500);
  }, 3200);
  const dots = h("div", { class: "particles", "aria-hidden": "true" }, Array.from({ length: 14 }, (_, i) => {
    const d = h("i"); d.style.setProperty("--x", (Math.random() * 100).toFixed(1) + "%");
    d.style.setProperty("--d", (7 + Math.random() * 8).toFixed(1) + "s"); d.style.setProperty("--s", (3 + Math.random() * 5).toFixed(1) + "px");
    d.style.animationDelay = (-Math.random() * 12).toFixed(1) + "s"; return d; }));
  const pills = demoTicket();
  const saved = savedPasskey();
  const faceBtn = saved ? h("button", { type: "button", class: "face-btn glass", onclick: async () => {
    faceBtn.disabled = true; faceBtn.classList.add("scanning"); err.textContent = "";
    try {
      const me = await signInWithFaceId();
      faceBtn.classList.replace("scanning", "ok");
      if (navigator.vibrate) navigator.vibrate(10);
      if (!reduceMotion()) { await wait(450); root.classList.add("leaving"); await wait(420); }
      S.me = me; applyLook(); go("");
    } catch (ex) {
      faceBtn.disabled = false; faceBtn.classList.remove("scanning");
      if (ex.name !== "NotAllowedError" && ex.name !== "AbortError") fail(ex.message || t("Erreur du serveur."));
      if (/plus actif/.test(ex.message || "")) { localStorage.removeItem("rdv.passkey"); faceBtn.remove(); orLine.remove(); }
    }
  } }, h("span", { class: "face-ic" }, icon("face", 30), h("i", { class: "scan" })),
    h("span", { class: "face-txt" }, h("b", {}, f("Se connecter avec {0}", bioName())), h("small", {}, f("Continuer en tant que {0}", saved.name)))) : null;
  const orLine = saved ? h("div", { class: "or-line" }, h("span", {}, t("ou avec le mot de passe"))) : null;
  if (saved) { card.prepend(faceBtn, orLine); faceIdPossible().then(ok => { if (!ok) { faceBtn.remove(); orLine.remove(); } }); }
  const root = h("main", { class: "login" },
    h("div", { class: "login-bg", "aria-hidden": "true" }, h("i"), h("i"), h("i"), h("i")),
    dots, langs,
    h("div", { class: "login-head" }, logo, title, brand, tagline),
    card, pills,
    h("p", { class: "login-foot" }, t("Connectez-vous avec votre e-mail ou votre matricule.")));
  // the coloured shapes follow the finger a little (depth)
  root.addEventListener("pointermove", (e) => {
    if (reduceMotion()) return;
    root.style.setProperty("--px", ((e.clientX / innerWidth - .5) * 2).toFixed(3));
    root.style.setProperty("--py", ((e.clientY / innerHeight - .5) * 2).toFixed(3));
  }, { passive: true });
  app.replaceChildren(root);
  setTimeout(() => { if (!matchMedia("(pointer: coarse)").matches) id.focus(); }, 600);
}

function passwordPage(app, forced) {
  const page = h("main", { class: "page no-bar fade-in" });
  app.replaceChildren(page);
  if (!forced) page.append(h("button", { class: "back", onclick: () => go("account") }, icon("back", 22), t("Retour")));
  page.append(h("div", { class: "top" }, h("h1", {}, t(forced ? "Choisissez votre mot de passe" : "Changer le mot de passe"))));
  if (forced) page.append(h("p", { class: "muted" }, t("Votre mot de passe est temporaire. Choisissez-en un nouveau pour continuer.")));
  const cur = h("input", { type: "password", autocomplete: "current-password" });
  const nw = h("input", { type: "password", autocomplete: "new-password" });
  const again = h("input", { type: "password", autocomplete: "new-password" });
  const err = h("p", { class: "error-text", role: "alert" });
  const btn = h("button", { class: "btn", type: "submit" }, t("Enregistrer"));
  page.append(h("form", { class: "card", onsubmit: async (e) => {
    e.preventDefault();
    if (nw.value !== again.value) { err.textContent = t("Les deux mots de passe ne sont pas identiques."); return; }
    btn.disabled = true;
    try {
      await post("/password", { current: forced ? null : cur.value, new: nw.value });
      [cur, nw, again].forEach(i => (i.value = ""));
      S.me.mustChangePassword = false;
      toast(t("Mot de passe modifié."));
      go(forced ? "" : "account");
    } catch (ex) { err.textContent = ex.message; btn.disabled = false; }
  } },
    forced ? null : h("label", { class: "field" }, h("span", {}, t("Mot de passe actuel")), cur),
    h("label", { class: "field" }, h("span", {}, t("Nouveau mot de passe")), nw),
    h("label", { class: "field" }, h("span", {}, t("Confirmer le mot de passe")), again),
    h("p", { class: "muted small" }, t("Au moins 8 caractères, dont une lettre et un chiffre.")),
    err, btn));
  if (forced) page.append(h("button", { class: "btn plain", style: null, onclick: logout }, t("Se déconnecter")));
}
PAGES.password = (page) => passwordPage(document.getElementById("app"), false);

// =====================================================================
// Face ID (a passkey: the phone signs a challenge after Face ID; the server checks it with the public key)
// =====================================================================
const b64e = (buf) => btoa(String.fromCharCode(...new Uint8Array(buf))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const b64d = (str) => Uint8Array.from(atob(str.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((str.length + 3) % 4)), c => c.charCodeAt(0));
const savedPasskey = () => { try { return JSON.parse(localStorage.getItem("rdv.passkey") || "null"); } catch (e) { return null; } };
async function faceIdPossible() {
  try {
    return !!(window.PublicKeyCredential && window.isSecureContext && PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable
      && await PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable());
  } catch (e) { return false; }
}
/** "Face ID" on iPhone, "Touch ID" on a Mac, a neutral name elsewhere. */
function bioName() {
  const ua = navigator.userAgent;
  if (/iPhone|iPad/.test(ua)) return "Face ID";
  if (/Macintosh/.test(ua)) return navigator.maxTouchPoints > 1 ? "Face ID" : "Touch ID";
  return t("l'empreinte ou le visage");
}
async function enableFaceId() {
  const c = await post("/passkey/challenge");
  const u = S.me.user;
  const cred = await navigator.credentials.create({ publicKey: {
    challenge: b64d(c.challenge), rp: { id: c.rpId, name: "RDV USTO" },
    user: { id: new TextEncoder().encode("rdv-" + u.id), name: u.email || u.name, displayName: u.name },
    pubKeyCredParams: [{ type: "public-key", alg: -7 }],
    authenticatorSelection: { authenticatorAttachment: "platform", userVerification: "required", residentKey: "preferred" },
    timeout: 60000, attestation: "none" } });
  const r = cred.response;
  if (!r.getPublicKey) throw new Error(t("Ce téléphone ne permet pas Face ID ici."));
  await post("/passkey/register", { id: cred.id, alg: r.getPublicKeyAlgorithm(), publicKey: b64e(r.getPublicKey()),
    clientData: b64e(r.clientDataJSON), authData: b64e(r.getAuthenticatorData()), device: (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || "" });
  localStorage.setItem("rdv.passkey", JSON.stringify({ id: cred.id, name: u.first || u.name, userId: u.id }));
}
async function signInWithFaceId() {
  const saved = savedPasskey();
  const c = await post("/passkey/challenge");
  const a = await navigator.credentials.get({ publicKey: { challenge: b64d(c.challenge), rpId: c.rpId,
    allowCredentials: [{ type: "public-key", id: b64d(saved.id) }], userVerification: "required", timeout: 60000 } });
  return post("/passkey/login", { id: a.id, clientData: b64e(a.response.clientDataJSON), authData: b64e(a.response.authenticatorData),
    signature: b64e(a.response.signature), lang: S.lang });
}
async function disableFaceId() {
  const saved = savedPasskey();
  if (saved) { try { await post("/passkey/remove", { id: saved.id }); } catch (e) { /* removed here anyway */ } }
  localStorage.removeItem("rdv.passkey");
}
/** Once after a password sign-in on a phone that can: "Turn on Face ID?" */
async function offerFaceId() {
  if (savedPasskey() || localStorage.getItem("rdv.passkey.asked") === String(S.me.user.id) || !(await faceIdPossible())) return;
  localStorage.setItem("rdv.passkey.asked", String(S.me.user.id));
  const name = bioName();
  const yes = h("button", { class: "btn", onclick: async () => {
    yes.disabled = true;
    try { await enableFaceId(); closeSheet(); toast(f("{0} est activé.", name)); }
    catch (e) { yes.disabled = false; if (e.name !== "NotAllowedError") toast(e.message || t("Erreur du serveur.")); }
  } }, f("Activer {0}", name));
  openSheet(h("div", { class: "face-offer" }, h("div", { class: "face-anim" }, icon("face", 54), h("i", { class: "scan" })),
      h("h3", {}, f("Se connecter avec {0} ?", name)),
      h("p", { class: "muted" }, f("La prochaine fois, regardez simplement votre téléphone : plus besoin du mot de passe. {0} reste sur ce téléphone ; le serveur ne garde qu'une clé publique.", name))),
    yes, h("button", { class: "btn plain", onclick: closeSheet }, t("Plus tard")));
}

async function logout() {
  try { await post("/logout"); } catch (e) { /* signed out anyway */ }
  S.me = null; S.cache = {}; S.booking = null;
  go("login");
}

// ---------- reminders on this phone 2 hours before an appointment (Web Push) ----------
const pushSupported = () => window.isSecureContext && "serviceWorker" in navigator && "PushManager" in window && "Notification" in window;
const iosBrowserTab = () => /iPhone|iPad|iPod/.test(navigator.userAgent) && !(navigator.standalone || matchMedia("(display-mode: standalone)").matches);
/** The installed service worker (null when there is none: never waits for one). */
async function swRegistration() {
  if (!pushSupported()) return null;
  return (await navigator.serviceWorker.getRegistration()) || null;
}
async function pushSubscription() {
  const reg = await swRegistration();
  return reg ? reg.pushManager.getSubscription() : null;
}
/** Whether this phone receives the reminders of the signed-in student. */
async function remindersOn() {
  const sub = await pushSubscription().catch(() => null);
  if (!sub || Notification.permission !== "granted") return false;
  try { return (await get("/push/status?endpoint=" + encodeURIComponent(sub.endpoint))).on; } catch (e) { return false; }
}
async function enableReminders() {
  const perm = await Notification.requestPermission();         // must follow a tap (iPhone)
  if (perm !== "granted") throw new Error(t("Les notifications sont bloquées pour RDV USTO. Autorisez-les dans les réglages du téléphone."));
  const { key } = await get("/push/key");
  const reg = (await swRegistration()) || (await navigator.serviceWorker.register("/sw.js"));
  await navigator.serviceWorker.ready;
  let sub = await reg.pushManager.getSubscription();
  if (!sub) sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: b64d(key) });
  const j = sub.toJSON();
  await post("/push/subscribe", { endpoint: j.endpoint, p256dh: j.keys.p256dh, auth: j.keys.auth });
}
async function disableReminders() {
  const sub = await pushSubscription();
  if (!sub) return;
  try { await post("/push/unsubscribe", { endpoint: sub.endpoint }); } finally { await sub.unsubscribe(); }
}
/** The "Rappel 2 h avant" row of the account page: a switch, or why it cannot be turned on here. */
function remindersRow() {
  const holder = h("div", { class: "list" });
  const lead = h("span", { class: "lead-ic" }, icon("bell", 20));
  const title = t("Rappel 2 h avant");
  const say = (meta) => holder.replaceChildren(row({ lead, title, meta }));
  if (iosBrowserTab()) { say(t("Ajoutez d'abord RDV USTO à l'écran d'accueil (Partager → Sur l'écran d'accueil), puis ouvrez-le depuis l'icône.")); return holder; }
  if (!pushSupported()) { say(t("Ce navigateur ne permet pas les rappels.")); return holder; }
  if (Notification.permission === "denied") { say(t("Les notifications sont bloquées pour RDV USTO. Autorisez-les dans les réglages du téléphone.")); return holder; }
  say(t("Une notification sur ce téléphone 2 heures avant chaque rendez-vous"));
  remindersOn().then((on) => {
    const sw = h("button", { type: "button", role: "switch", class: "switch", "aria-checked": String(on), "aria-label": title, onclick: async () => {
      sw.disabled = true;
      try {
        if (sw.getAttribute("aria-checked") === "true") { await disableReminders(); sw.setAttribute("aria-checked", "false"); toast(t("Rappels désactivés sur ce téléphone.")); }
        else { await enableReminders(); sw.setAttribute("aria-checked", "true"); toast(t("Rappels activés : vous serez prévenu 2 heures avant.")); }
      } catch (e) { toast(e.message || t("Erreur du serveur.")); }
      sw.disabled = false;
    } }, h("i"));
    holder.replaceChildren(row({ lead, title, meta: t("Une notification sur ce téléphone 2 heures avant chaque rendez-vous"), end: sw }));
  });
  return holder;
}
/** Home page: offers the reminders once (until turned on or "Plus tard"). */
async function remindersOffer() {
  if (!pushSupported() || iosBrowserTab() || Notification.permission === "denied" || localStorage.getItem("rdv.remind.later") === "1") return null;
  if (await remindersOn()) return null;
  const card = h("div", { class: "card remind-offer" },
    h("div", { class: "ro-head" }, h("span", { class: "lead-ic" }, icon("bell", 20)),
      h("div", {}, h("b", {}, t("Ne manquez plus un rendez-vous")),
        h("p", {}, t("Recevez une notification sur ce téléphone 2 heures avant chaque rendez-vous.")))),
    h("div", { class: "ro-actions" },
      h("button", { class: "btn soft small", onclick: () => { localStorage.setItem("rdv.remind.later", "1"); card.remove(); } }, t("Plus tard")),
      h("button", { class: "btn small", onclick: async (e) => {
        e.currentTarget.disabled = true;
        try { await enableReminders(); toast(t("Rappels activés : vous serez prévenu 2 heures avant.")); card.remove(); }
        catch (err) { toast(err.message || t("Erreur du serveur.")); e.currentTarget.disabled = false; }
      } }, t("Activer les rappels"))));
  return card;
}

PAGES.account = async (page) => {
  pageTop(page, t("Mon compte"), { bell: false, back: moreOf() });
  const p = await get("/profile");
  const pic = p.hasAvatar ? h("img", { class: "avatar xl", src: "/api/avatar?v=" + Date.now(), alt: "" })
                          : h("div", { class: "avatar xl" }, initials(p.name));
  page.append(h("div", { class: "profile-card" }, pic,
    h("div", { class: "pc-name" }, p.name), h("span", { class: "pill accent" }, p.roleLabel)));

  const details = [["mail", "E-mail", ltr(p.email)]];
  if (p.number) details.push(["id", "Matricule", ltr(p.number)]);
  if (p.faculty) details.push(["school", "Faculté", p.faculty]);
  if (p.level) details.push(["book", "Niveau", p.level]);
  if (p.phone) details.push(["phone", "Téléphone", ltr(p.phone)]);
  page.append(h("h2", {}, t("Profil")));
  page.append(h("div", { class: "list" }, details.map(([ic, k, v]) => row({ lead: h("span", { class: "lead-ic" }, icon(ic, 20)), title: v, meta: t(k) }))));

  // appearance: the same choices as the desktop, saved on the account
  page.append(h("h2", {}, t("Apparence")));
  const save = async (mode, accent) => {
    S.me.mode = mode; S.me.accent = accent; applyLook();
    try { await post("/appearance", { mode, accent }); } catch (e) { toast(e.message); }
  };
  const swatches = h("div", { class: "swatches", role: "radiogroup", "aria-label": t("Couleur") },
    Object.keys(ACCENTS).map(k => {
      const b = h("button", { type: "button", role: "radio", "aria-checked": String((S.me.accent || "BLEU") === k), "aria-label": t(ACCENT_NAMES[k]),
        onclick: () => { swatches.querySelectorAll("button").forEach(x => x.setAttribute("aria-checked", String(x === b))); save(S.me.mode || "LIGHT", k); } },
        h("i"));
      b.style.setProperty("--c", ACCENTS[k][document.documentElement.classList.contains("dark") ? 1 : 0]);
      return b;
    }));
  page.append(h("div", { class: "card" },
    seg([["LIGHT", "Clair"], ["DARK", "Sombre"]], S.me.mode === "DARK" ? "DARK" : "LIGHT", (m) => save(m, S.me.accent || "BLEU")),
    h("div", { class: "swatch-row" }, h("span", {}, t("Couleur")), swatches)));

  page.append(h("h2", {}, t("Langue")));
  page.append(seg([["fr", "Français"], ["en", "English"], ["ar", "العربية"]], S.lang, async (code) => {
    await loadLanguage(code);
    try { await post("/lang", { lang: code }); } catch (e) { /* kept on this phone anyway */ }
    shell = null;
    render();
  }));

  page.append(h("h2", {}, t("Aide")));
  page.append(h("div", { class: "list" },
    row({ lead: h("span", { class: "lead-ic" }, maw3idi(22)), title: "Maw3idi", meta: t("Votre assistant"), onclick: () => go("assistant") }),
    row({ lead: h("span", { class: "lead-ic" }, icon("help", 20)), title: t("Questions fréquentes"), onclick: () => go("faq") }),
    S.me.user.role !== "STUDENT" && S.me.user.role !== "SUPPORT" ? row({ lead: h("span", { class: "lead-ic" }, icon("bell", 20)), title: t("Notifications"),
      end: S.me.unread > 0 ? h("span", { class: "pill bad" }, S.me.unread) : null, onclick: () => go("notifications") }) : null));

  if (S.me.user.role === "STUDENT") {
    page.append(h("h2", {}, t("Rappels")));
    page.append(remindersRow());
  }

  page.append(h("h2", {}, t("Sécurité")));
  const faceRow = h("div");
  faceIdPossible().then(async (ok) => {
    if (!ok) return;
    const saved = savedPasskey();
    let on = !!saved && saved.userId === S.me.user.id;
    if (on) { try { on = (await get("/passkey/status?id=" + encodeURIComponent(saved.id))).enabled; } catch (e) { /* keep */ } if (!on) localStorage.removeItem("rdv.passkey"); }
    const sw = h("button", { type: "button", role: "switch", class: "switch", "aria-checked": String(on), "aria-label": bioName(), onclick: async () => {
      sw.disabled = true;
      try {
        if (sw.getAttribute("aria-checked") === "true") { await disableFaceId(); sw.setAttribute("aria-checked", "false"); toast(f("{0} est désactivé.", bioName())); }
        else { await enableFaceId(); sw.setAttribute("aria-checked", "true"); toast(f("{0} est activé.", bioName())); }
      } catch (e) { if (e.name !== "NotAllowedError") toast(e.message || t("Erreur du serveur.")); }
      sw.disabled = false;
    } }, h("i"));
    faceRow.replaceWith(h("div", { class: "list" }, row({ lead: h("span", { class: "lead-ic" }, icon("face", 20)), title: bioName(),
      meta: t("Se connecter sans mot de passe sur ce téléphone"), end: sw })));
  });
  page.append(faceRow);
  page.append(h("div", { class: "list" },
    row({ lead: h("span", { class: "lead-ic" }, icon("key", 20)), title: t("Changer le mot de passe"), onclick: () => go("password") }),
    row({ lead: h("span", { class: "lead-ic danger" }, icon("logout", 20)), title: t("Se déconnecter"), onclick: logout })));
};

/** The "Plus" page of the signed-in role (null when the role has none). */
function moreOf() { return ({ STUDENT: "more", ADMIN: "adminMore", MANAGER: "mgrMore", DEPT_MANAGER: "mgrMore" })[S.me.user.role] || null; }

const ACCENT_NAMES = { BLEU: "Bleu", VERT: "Vert", BORDEAUX: "Bordeaux", BRUN: "Brun" };

PAGES.notifications = async (page) => {
  const isTab = tabsFor(S.me.user.role).some(([k]) => k === "notifications");
  pageTop(page, t("Notifications"), { back: isTab ? null : (moreOf() || "account"), bell: false });
  const box = h("div");
  page.append(box);
  const draw = async () => loadInto(box, async () => {
    const data = await get("/notifications");
    S.me.unread = data.unread;
    if (!data.items.length) return empty(t("Aucune notification."), "🔔");
    const out = [];
    if (data.unread > 0) out.push(h("button", { class: "btn soft small", onclick: async () => {
      await post("/notifications/read"); draw(); refreshBadges(); } }, t("Tout marquer comme lu")));
    out.push(h("div", { class: "list", style: null }, data.items.map(n => row({
      lead: h("div", { class: "avatar" }, icon(n.kind === "APPOINTMENT" || n.kind === "REMINDER" ? "cal" : n.kind === "SUPPORT" ? "headset" : n.kind === "REQUEST" ? "chat" : "bell", 20)),
      title: n.text, meta: (n.detail ? n.detail + " · " : "") + n.when,
      end: n.read ? null : h("span", { class: "pill accent" }, t("Nouveau")),
      onclick: n.read ? null : async () => { await post("/notifications/read", { id: n.id }); draw(); refreshBadges(); },
    }))));
    return out;
  });
  draw();
};

function refreshBadges() {
  const bar = document.querySelector(".tabbar");
  if (!bar || !S.me) return;
  bar.replaceWith(tabBar(tabsFor(S.me.user.role), location.hash.replace(/^#\/?/, "").split("/")[0]));
}

// =====================================================================
// Student
// =====================================================================
PAGES.home = async (page) => {
  const data = await get("/student/home");
  S.me.unread = data.unread;
  pageTop(page, f("Bonjour {0}", S.me.user.first), { sub: new Date().toLocaleDateString(LOCALES[S.lang], { weekday: "long", day: "numeric", month: "long" }) });
  const next = data.next[0];
  page.append(next
    ? h("button", { class: "hero", onclick: () => go("appt/" + next.id) }, h("div", { class: "label" }, t("Prochain rendez-vous")),
        h("div", { class: "big" }, next.service), h("div", {}, next.day + " · " + next.time),
        h("div", { style: null }, h("p", {}, pill(next.status, next.statusLabel))))
    : h("div", { class: "hero" }, h("div", { class: "label" }, t("Aucun rendez-vous à venir")),
        h("div", { class: "big" }, t("Besoin de passer à un service ?")),
        h("p", {}, h("button", { class: "btn small", style: null, onclick: () => go("book") }, t("Prendre rendez-vous")))));
  page.append(h("div", { class: "stats" },
    h("button", { class: "stat", onclick: () => go("appointments") }, h("b", {}, data.upcoming), h("span", {}, t("À venir"))),
    h("button", { class: "stat", onclick: () => go("appointments") }, h("b", {}, data.pending), h("span", {}, t("En attente"))),
    h("button", { class: "stat", onclick: () => go("requestsStudent") }, h("b", {}, data.openRequests), h("span", {}, t("Demandes en cours")))));
  const offerSpot = h("div");
  page.append(offerSpot);
  remindersOffer().then((card) => { if (card) offerSpot.replaceWith(card); else offerSpot.remove(); }).catch(() => offerSpot.remove());
  page.append(h("h2", {}, t("Que voulez-vous faire ?")));
  page.append(h("div", { class: "quick" },
    h("button", { onclick: () => go("book") }, icon("book", 28), t("Prendre rendez-vous")),
    h("button", { onclick: () => go("requestsStudent/new") }, icon("chat", 28), t("Écrire à un service")),
    h("button", { onclick: () => go("support") }, icon("headset", 28), t("Contacter le support")),
    h("button", { onclick: () => go("notifications") }, icon("bell", 28), t("Notifications"))));
  if (data.next.length > 1) {
    page.append(h("h2", {}, t("Ensuite")));
    page.append(h("div", { class: "list" }, data.next.slice(1).map(a => row({ lead: timeBox(a), title: a.service, meta: a.day,
      end: pill(a.status, a.statusLabel), onclick: () => go("appt/" + a.id) }))));
  }
};

PAGES.more = async (page) => {
  pageTop(page, t("Plus"));
  const ic = (name) => h("span", { class: "lead-ic" }, icon(name, 20));
  page.append(h("div", { class: "list" },
    row({ lead: h("span", { class: "lead-ic" }, maw3idi(22)), title: "Maw3idi", meta: t("Réserver, annuler ou poser une question"), onclick: () => go("assistant") }),
    row({ lead: ic("chat"), title: t("Mes demandes"), meta: t("Questions et documents envoyés aux services"), onclick: () => go("requestsStudent") }),
    row({ lead: ic("headset"), title: t("Support"), meta: t("Un problème avec votre compte ou l'application"), onclick: () => go("support") }),
    row({ lead: ic("help"), title: t("Questions fréquentes"), onclick: () => go("faq") }),
    row({ lead: ic("bell"), title: t("Notifications"), end: S.me.unread > 0 ? h("span", { class: "pill bad" }, S.me.unread) : null, onclick: () => go("notifications") }),
    row({ lead: ic("user"), title: t("Mon compte"), onclick: () => go("account") })));
};

// ---------- booking: service -> day and time -> reason -> done ----------
/** The 3 steps at the top: a line that fills, the done steps ticked, the current one pulsing. */
function stepper(n) {
  const names = ["Service", "Date et heure", "Motif"];
  const bar = h("div", { class: "stepper", role: "img", "aria-label": f("Étape {0} sur 3", Math.min(n, 3)) },
    h("div", { class: "st-line" }, h("i")),
    names.map((nm, i) => h("div", { class: "st" + (i + 1 < n ? " st-done" : i + 1 === n ? " st-now" : "") },
      h("span", { class: "st-dot" }, i + 1 < n ? icon("check", 14) : String(i + 1)), h("small", {}, t(nm)))));
  // the line grows from the previous step to this one
  const line = bar.querySelector(".st-line i");
  const to = Math.min(1, (n - 1) / 2), from = Math.max(0, (n - 2) / 2);
  line.style.transform = `scaleX(${to})`;
  if (!reduceMotion() && to !== from) line.animate([{ transform: `scaleX(${from})` }, { transform: `scaleX(${to})` }],
    { duration: 600, delay: 200, easing: "cubic-bezier(.32,.72,0,1)", fill: "backwards" });
  return bar;
}

/** Children appear one after the other (a short cascade). */
function cascade(el, step = 40, max = 12) {
  [...el.children].forEach((c, i) => { c.classList.add("cascade"); c.style.animationDelay = Math.min(i, max) * step + "ms"; });
  return el;
}

PAGES.book = async (page, args) => {
  const step = args[0] || "service";
  const b = S.booking || (S.booking = {});
  page.classList.add("booking");

  if (step === "service") {
    pageTop(page, t("Prendre rendez-vous"), { sub: t("Choisissez un service") });
    page.append(stepper(1));
    const data = await get("/student/services");
    if (!data.items.length) { page.append(empty(t("Aucun service disponible pour le moment."))); return; }
    page.append(cascade(h("div", { class: "svc-grid" }, data.items.map((s, i) => h("button", { class: "svc", type: "button",
      onclick: (e) => { e.currentTarget.classList.add("picked"); S.booking = { service: s }; setTimeout(() => go("book/time"), 140); } },
      h("span", { class: "svc-ic hue" + (i % 5) }, icon(["book", "school", "users", "globe", "folder"][i % 5], 24)),
      h("b", {}, s.name),
      h("small", {}, [f("{0} min", s.duration), s.location].filter(Boolean).join(" · ")),
      s.description ? h("p", {}, s.description) : null,
      h("span", { class: "svc-go" }, icon("chev", 18)))))));
    return;
  }
  if (!b.service) return go("book");

  if (step === "time") {
    pageTop(page, b.service.name, { back: "book", sub: t("Choisissez le jour et l'heure") });
    page.append(stepper(2));
    const data = await get("/student/dates?service=" + b.service.id);
    if (!data.items.length) { page.append(empty(t("Aucun créneau libre pour le moment. Réessayez plus tard."), "🗓️")); return; }
    const open = new Map(data.items.map(d => [d.date, d]));
    const first = new Date(data.items[0].date + "T12:00"), last = new Date(data.items[data.items.length - 1].date + "T12:00");
    let shown = new Date((b.date ? new Date(b.date + "T12:00") : first).getFullYear(), (b.date ? new Date(b.date + "T12:00") : first).getMonth(), 1);
    const cal = h("div", { class: "cal card" });
    const times = h("div", { class: "times-box" });
    const go2 = h("button", { class: "btn next-btn", disabled: "" }, t("Continuer"));
    const bar = h("div", { class: "next-bar glass" }, h("div", { class: "nb-text" }, h("small", {}, t("Votre créneau")), h("b", {}, "—")), go2);
    go2.onclick = () => go("book/reason");
    page.append(cal, times, bar);
    const updateBar = () => {
      const ok = b.date && b.time;
      go2.disabled = !ok;
      bar.classList.toggle("ready", !!ok);
      bar.querySelector("b").textContent = ok ? b.time + " · " + b.day : (b.day || "—");
    };
    const drawMonth = (dir) => {
      const y = shown.getFullYear(), m = shown.getMonth();
      const title = shown.toLocaleDateString(LOCALES[S.lang], { month: "long", year: "numeric" });
      const canPrev = new Date(y, m, 1) > new Date(first.getFullYear(), first.getMonth(), 1);
      const canNext = new Date(y, m + 1, 1) <= new Date(last.getFullYear(), last.getMonth(), 1);
      const rtl = document.documentElement.dir === "rtl";
      const head = h("div", { class: "cal-head" },
        h("button", { class: "icon-btn", disabled: canPrev ? null : "", "aria-label": t("Mois précédent"), onclick: () => { shown = new Date(y, m - 1, 1); drawMonth(-1); } },
          h("span", { class: rtl ? "" : "flip" }, icon("chev", 20))),
        h("b", {}, title),
        h("button", { class: "icon-btn", disabled: canNext ? null : "", "aria-label": t("Mois suivant"), onclick: () => { shown = new Date(y, m + 1, 1); drawMonth(1); } },
          h("span", { class: rtl ? "flip" : "" }, icon("chev", 20))));
      const names = [];
      for (let i = 0; i < 7; i++) names.push(h("small", {}, new Date(2024, 0, 1 + i).toLocaleDateString(LOCALES[S.lang], { weekday: "narrow" })));
      const grid = h("div", { class: "cal-grid", role: "grid", "aria-label": title });
      const lead = (new Date(y, m, 1).getDay() + 6) % 7;            // Monday first, like the desktop calendar
      for (let i = 0; i < lead; i++) grid.append(h("span"));
      const days = new Date(y, m + 1, 0).getDate();
      const todayIso = isoDay(new Date());
      for (let d = 1; d <= days; d++) {
        const iso = isoDay(new Date(y, m, d));
        const o = open.get(iso);
        const btn = h("button", { type: "button", class: "cd" + (o ? " open" : "") + (iso === todayIso ? " today" : ""),
          disabled: o ? null : "", "aria-pressed": String(iso === b.date), "aria-label": o ? o.day : String(d),
          onclick: () => pick(o, btn) }, String(d));
        grid.append(btn);
      }
      const body = h("div", { class: "cal-body" }, h("div", { class: "cal-names" }, names), grid);
      cal.replaceChildren(head, body);
      if (dir && !reduceMotion()) body.animate([{ opacity: 0, transform: `translateX(${(rtl ? -1 : 1) * dir * 40}px)` }, { opacity: 1, transform: "none" }],
        { duration: 320, easing: "cubic-bezier(.32,.72,0,1)" });
    };
    const pick = async (d, btn) => {
      if (b.date !== d.date) b.time = null;
      b.date = d.date; b.day = d.day;
      cal.querySelectorAll(".cd").forEach(x => x.setAttribute("aria-pressed", String(x === btn)));
      if (btn && !reduceMotion()) btn.animate([{ transform: "scale(.7)" }, { transform: "scale(1.12)" }, { transform: "scale(1)" }], { duration: 380, easing: "cubic-bezier(.34,1.56,.64,1)" });
      if (navigator.vibrate) navigator.vibrate(5);
      updateBar();
      times.replaceChildren(h("h2", {}, d.day), skeletonTimes());
      try {
        const tm = await get("/student/times?service=" + b.service.id + "&date=" + d.date);
        if (b.date !== d.date) return;
        b.instructions = tm.instructions;
        const out = [h("h2", {}, d.day)];
        if (tm.problem) out.push(h("div", { class: "note" }, tm.problem));
        else if (!tm.items.length) out.push(empty(t("Plus de créneau libre ce jour-là.")));
        else {
          const am = tm.items.filter(x => x < "12:00"), pm = tm.items.filter(x => x >= "12:00");
          [["Matin", "sun", am], ["Après-midi", "clock", pm]].forEach(([label, ic, list]) => {
            if (!list.length) return;
            out.push(h("div", { class: "half" }, icon(ic, 16), t(label), h("small", {}, f("{0} créneaux", list.length))));
            out.push(cascade(h("div", { class: "times", role: "group", "aria-label": t(label) }, list.map(x =>
              h("button", { type: "button", "aria-pressed": String(b.time === x), onclick: (e) => {
                b.time = x;
                times.querySelectorAll(".times button").forEach(k => k.setAttribute("aria-pressed", String(k === e.currentTarget)));
                if (navigator.vibrate) navigator.vibrate(5);
                updateBar();
              } }, x))), 22, 20));
          });
        }
        if (tm.instructions) out.push(h("div", { class: "note info" }, tm.instructions));
        times.replaceChildren(...out);
      } catch (e) { times.replaceChildren(h("p", { class: "error-text" }, e.message)); }
    };
    const skeletonTimes = () => h("div", { class: "skeleton times-sk" }, Array.from({ length: 8 }, () => h("i")));
    drawMonth(0);
    updateBar();
    const startDay = open.get(b.date) || data.items[0];
    pick(startDay, cal.querySelector(`.cd[aria-label="${CSS.escape(startDay.day)}"]`));
    return;
  }
  if (!b.date || !b.time) return go("book/time");

  if (step === "reason") {
    pageTop(page, t("Confirmer"), { back: "book/time", sub: t("Le motif du rendez-vous") });
    page.append(stepper(3));
    page.append(h("div", { class: "mini-ticket" },
      h("div", { class: "mt-when" }, h("b", {}, b.time), h("small", {}, b.day)),
      h("div", { class: "mt-what" }, h("b", {}, b.service.name), h("small", {}, [f("{0} min", b.service.duration), b.service.location].filter(Boolean).join(" · ")))));
    const reason = h("textarea", { maxlength: "200", rows: "3", placeholder: t("Précisez votre motif") });
    const otherBox = h("label", { class: "field other-box" }, reason);
    const tiles = h("div", { class: "reason-tiles", role: "radiogroup", "aria-label": t("Motif") });
    page.append(h("h2", {}, t("Motif")), tiles, otherBox);
    const err = h("p", { class: "error-text", role: "alert" });
    const btn = h("button", { class: "btn big", onclick: async () => {
      const text = (b.reason || "").trim();
      if (!text) { err.textContent = t("Écrivez le motif du rendez-vous."); return; }
      btn.disabled = true; btn.replaceChildren(h("span", { class: "spin" }), h("span", {}, t("Envoi…")));
      try {
        b.result = await post("/student/book", { service: b.service.id, date: b.date, time: b.time, reason: text });
        go("book/done");
      } catch (e) { err.textContent = e.message; btn.disabled = false; btn.replaceChildren(t("Confirmer le rendez-vous")); }
    } }, t("Confirmer le rendez-vous"));
    page.append(err, btn);
    if (b.instructions) page.append(h("div", { class: "note info" }, b.instructions));
    const rs = await get("/student/reasons?service=" + b.service.id).catch(() => ({ items: [] }));
    let otherOn = false;
    const choose = (item, el) => {
      tiles.querySelectorAll("button").forEach(x => x.setAttribute("aria-checked", String(x === el)));
      otherOn = item.other;
      otherBox.classList.toggle("show", otherOn);
      if (otherOn) { b.reason = reason.value; setTimeout(() => reason.focus(), 200); } else b.reason = item.label;
      err.textContent = "";
    };
    reason.addEventListener("input", () => { if (otherOn) b.reason = reason.value; });
    rs.items.forEach(item => {
      const el = h("button", { type: "button", role: "radio", "aria-checked": "false", onclick: () => choose(item, el) },
        h("span", { class: "rt-tick" }, icon("check", 14)), item.label);
      tiles.append(el);
      if (b.reason && b.reason === item.label) { el.setAttribute("aria-checked", "true"); }
    });
    if (b.reason && !rs.items.some(i => i.label === b.reason)) {
      const other = rs.items.find(i => i.other);
      if (other) { reason.value = b.reason; choose(other, [...tiles.children].find(x => x.textContent.includes(other.label))); }
    }
    if (!rs.items.length) { otherOn = true; otherBox.classList.add("show"); }
    cascade(tiles, 35);
    return;
  }

  if (step === "done" && b.result) {
    const r = b.result;
    page.classList.add("done-page");
    page.append(confetti());
    page.append(h("div", { class: "done-mark" }, h("span", { class: "check-draw" }, icon("check", 44))));
    page.append(h("div", { class: "top done-top" }, h("h1", {}, t(r.confirmed ? "Rendez-vous confirmé" : "Demande de rendez-vous envoyée"),
      h("span", { class: "sub" }, r.confirmed ? t("Le service a confirmé votre rendez-vous.") : t("Le service va le confirmer ; vous recevrez une notification.")))));
    const tk = h("div", { class: "ticket print" },
      h("div", { class: "tk-top" }, h("span", { class: "pill " + (r.confirmed ? "ok" : "warn") }, t(r.confirmed ? "Confirmé" : "En attente")), h("span", { class: "tk-ref" }, ltr(r.ref))),
      h("div", { class: "tk-when" }, h("b", {}, r.time), h("span", {}, r.day)),
      h("div", { class: "tk-facts" }, fact("grid", t("Service"), r.service), r.location ? fact("pin", t("Lieu"), r.location) : null));
    if (r.id) tk.append(h("div", { class: "tk-cut", "aria-hidden": "true" }),
      h("div", { class: "tk-qr" }, h("img", { src: "/api/student/qr?id=" + r.id, alt: t("Code QR du reçu"), width: "128", height: "128" }),
        h("div", {}, h("small", {}, t("Montrez ce code à l'accueil du service.")))));
    page.append(tk);
    if (r.instructions) page.append(h("div", { class: "note info" }, r.instructions));
    if (r.id) page.append(h("div", { class: "btns done-actions" },
      h("button", { class: "btn", onclick: () => openReceipt(r.id, r.ref) }, icon("doc", 20), t("Voir le justificatif (PDF)")),
      h("a", { class: "btn soft", href: "/api/student/ics?id=" + r.id }, icon("cal", 20), t("Ajouter à mon calendrier"))));
    page.append(h("div", { class: "btns" },
      h("button", { class: "btn plain", onclick: () => { S.booking = null; go(r.id ? "appt/" + r.id : "appointments"); } }, t("Voir le rendez-vous")),
      h("button", { class: "btn plain", onclick: () => { S.booking = null; go("home"); } }, t("Retour à l'accueil"))));
    return;
  }
  go("book");
};

/**
 * The login page's live demo, like the desktop's: a ticket that books an appointment by itself (service,
 * day, time, then the "Confirmé" stamp and its QR code), slides away and starts again with another service.
 * Decoration only: hidden from screen readers; with reduced motion it stays on the confirmed ticket.
 */
function demoTicket() {
  const services = [["Scolarité", "book"], ["Vie étudiante", "users"], ["Relations internationales", "globe"], ["Bureau des examens", "school"]];
  const hours = ["09:30", "10:00", "11:15", "14:30"];
  const name = h("b", { class: "dt-name" });
  const ic = h("span", { class: "dt-ic" });
  const day = h("span", { class: "dt-chip dt-day" }, icon("cal", 13), h("span"));
  const time = h("span", { class: "dt-chip dt-time" }, icon("clock", 13), h("span"));
  const stamp = h("span", { class: "dt-stamp" }, icon("check", 14), t("Confirmé"));
  const qr = h("span", { class: "dt-qr" }, Array.from({ length: 25 }, () => h("i", { class: Math.random() > .45 ? "on" : "" })));
  const dots = h("span", { class: "dt-dots" }, h("i"), h("i"), h("i"), h("i"));
  const card = h("div", { class: "demo-ticket glass", "aria-hidden": "true" },
    h("div", { class: "dt-main" }, h("div", { class: "dt-row" }, ic, name), h("div", { class: "dt-row chips" }, day, time), dots),
    h("div", { class: "dt-stub" }, qr, stamp));
  let n = 0;
  const type = (text, done) => {                    // the service name is typed, letter by letter
    let i = 0; name.textContent = "";
    const tick = () => { if (!card.isConnected && i > 0) return; name.textContent = text.slice(0, ++i); if (i < text.length) setTimeout(tick, 28); else done(); };
    tick();
  };
  const set = (stage) => { card.dataset.stage = stage; dots.querySelectorAll("i").forEach((d, i) => d.classList.toggle("on", i < stage)); };
  const run = () => {
    if (!card.isConnected && n > 0) return;
    const [svc, icn] = services[n % services.length];
    const d = new Date(); d.setDate(d.getDate() + 1 + (n % 5));
    ic.replaceChildren(icon(icn, 18));
    day.lastChild.textContent = d.toLocaleDateString(LOCALES[S.lang], { weekday: "short", day: "numeric", month: "short" });
    time.lastChild.textContent = hours[n % hours.length];
    qr.querySelectorAll("i").forEach(q => q.className = Math.random() > .45 ? "on" : "");
    n++;
    if (reduceMotion()) { name.textContent = t(svc); set(4); return; }
    card.classList.remove("leave"); set(0);
    card.classList.add("enter");
    setTimeout(() => { card.classList.remove("enter"); set(1); type(t(svc), () => {
      setTimeout(() => set(2), 380);
      setTimeout(() => set(3), 900);
      setTimeout(() => set(4), 1500);
      setTimeout(() => card.classList.add("leave"), 3600);
      setTimeout(run, 4100);
    }); }, 380);
  };
  setTimeout(run, 700);
  return card;
}

/**
 * The appointment's receipt inside the app: the page as a picture (it slides up), and a button that shares or
 * saves the real PDF (Files, print, a message...). Opening the PDF in a new tab could lose the sign-in on a
 * phone where the app was added to the home screen, so it stays here.
 */
async function openReceipt(id, ref) {
  const name = "Justificatif-" + (ref || "RDV") + ".pdf";
  const img = h("img", { class: "rv-page", alt: t("Justificatif"), src: "/api/student/receipt?format=image&id=" + id });
  const loading = h("div", { class: "loading" }, h("div", { class: "spinner" }));
  img.addEventListener("load", () => { loading.remove(); img.classList.add("shown"); });
  img.addEventListener("error", () => { loading.replaceWith(h("p", { class: "error-text" }, t("Le justificatif n'a pas pu être créé."))); });
  const share = h("button", { class: "btn", onclick: async () => {
    share.disabled = true;
    try {
      const res = await fetch("/api/student/receipt?id=" + id, { credentials: "same-origin", headers: { "X-Lang": S.lang } });
      if (!res.ok) throw new Error(t("Le justificatif n'a pas pu être créé."));
      const blob = await res.blob();
      const file = new File([blob], name, { type: "application/pdf" });
      if (navigator.canShare && navigator.canShare({ files: [file] })) {
        await navigator.share({ files: [file], title: name }).catch(() => {});
      } else {
        const url = URL.createObjectURL(blob);
        const a = h("a", { href: url, download: name });
        document.body.append(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 30000);
      }
    } catch (e) { toast(e.message); }
    share.disabled = false;
  } }, icon("send", 18), t("Enregistrer ou partager le PDF"));
  const close = () => { wrap.classList.add("out"); setTimeout(() => wrap.remove(), 300); };
  const wrap = h("div", { class: "viewer", role: "dialog", "aria-modal": "true", "aria-label": t("Justificatif") },
    h("div", { class: "rv-bar glass" }, h("b", {}, t("Justificatif")), h("button", { class: "icon-btn", "aria-label": t("Fermer"), onclick: close }, icon("x", 20))),
    h("div", { class: "rv-scroll" }, loading, img),
    h("div", { class: "rv-actions glass" }, share));
  document.body.append(wrap);
}

/** Little paper pieces falling once (the booking is done). */
function confetti() {
  const box = h("div", { class: "confetti", "aria-hidden": "true" });
  if (reduceMotion()) return box;
  const colors = ["var(--accent)", "#FFC83D", "#3DD6F5", "#8E7CFF", "#34C759", "#FF6B6B"];
  for (let i = 0; i < 36; i++) {
    const p = h("i");
    p.style.left = Math.random() * 100 + "%";
    p.style.background = colors[i % colors.length];
    p.style.setProperty("--r", (Math.random() * 720 - 360) + "deg");
    p.style.setProperty("--x", (Math.random() * 120 - 60) + "px");
    p.style.animationDelay = (Math.random() * 300) + "ms";
    p.style.animationDuration = (1400 + Math.random() * 1200) + "ms";
    box.append(p);
  }
  setTimeout(() => box.remove(), 3200);
  return box;
}

PAGES.appointments = async (page) => {
  pageTop(page, t("Mes rendez-vous"));
  const view = getView("student", "list");
  page.append(viewBar("student", ["list", "cards", "month", "week", "board"], view));
  if (view !== "list") {
    const items = (await get("/student/appointments")).items;
    page.append(apptViews(view, items, (a) => go("appt/" + a.id), false));
    return;
  }
  let which = "next";
  const box = h("div");
  page.append(seg([["next", "À venir"], ["past", "Passés"]], which, (v) => { which = v; draw(); }), box);
  let all = null;
  const draw = () => loadInto(box, async () => {
    all = all || (await get("/student/appointments")).items;
    const list = all.filter(a => (which === "next") === a.upcoming);
    if (!list.length) return empty(which === "next" ? t("Aucun rendez-vous à venir.") : t("Aucun rendez-vous passé."), "🗓️");
    return h("div", { class: "list" }, list.map(a => row({
      lead: timeBox(a), title: a.service, meta: a.day + " · " + ltr(a.ref), end: pill(a.status, a.statusLabel),
      onclick: () => go("appt/" + a.id) })));
  });
  draw();
};

function appointmentSheet(a, changed) {
  openSheet(h("h3", {}, a.service), h("p", {}, pill(a.status, a.statusLabel)),
    summary([["Référence", ltr(a.ref)], ["Date", a.day], ["Heure", a.time + " – " + a.end], ["Motif", a.reason]]),
    a.canCancel ? h("button", { class: "btn danger", onclick: () => confirmSheet(t("Annuler ce rendez-vous ?"),
      [["Service", a.service], ["Date", a.day + " · " + a.time]], t("Oui, annuler"), async () => {
        await post("/student/cancel", { id: a.id }); toast(t("Rendez-vous annulé.")); changed(); }, true) }, t("Annuler ce rendez-vous")) : null,
    h("button", { class: "btn plain", onclick: closeSheet }, t("Fermer")));
}

// ---------- written requests to a service ----------
PAGES.requestsStudent = async (page, args) => {
  if (args[0] === "new") return newRequestPage(page);
  pageTop(page, t("Mes demandes"), { back: "more" });
  page.append(h("button", { class: "btn", onclick: () => go("requestsStudent/new") }, icon("pen", 20), t("Nouvelle demande")));
  const box = h("div", { style: null });
  page.append(h("h2", {}, t("Envoyées")), box);
  loadInto(box, async () => {
    const data = await get("/student/requests");
    if (!data.items.length) return empty(t("Vous n'avez encore envoyé aucune demande."));
    return h("div", { class: "list" }, data.items.map(r => row({
      title: r.subject, meta: r.service + " · " + r.when, end: pill(r.status, r.statusLabel),
      onclick: () => openSheet(h("h3", {}, r.subject), h("p", {}, pill(r.status, r.statusLabel)),
        h("div", { class: "thread" }, h("div", { class: "bubble mine" }, h("small", {}, t("Vous") + " · " + r.when), r.message),
          r.reply ? h("div", { class: "bubble" }, h("small", {}, r.service), r.reply) : h("p", { class: "muted small" }, t("Pas encore de réponse."))),
        h("button", { class: "btn plain", style: null, onclick: closeSheet }, t("Fermer"))) })));
  });
};

async function newRequestPage(page) {
  pageTop(page, t("Nouvelle demande"), { back: "requestsStudent", sub: t("Une question ou un document pour un service") });
  const services = (await get("/student/services")).items;
  const service = h("select", {}, services.map(s => h("option", { value: s.id }, s.name)));
  const subject = h("input", { type: "text", maxlength: "120" });
  const message = h("textarea", { maxlength: "2000" });
  const err = h("p", { class: "error-text", role: "alert" });
  const btn = h("button", { class: "btn", type: "submit" }, icon("send", 20), t("Envoyer"));
  page.append(h("form", { onsubmit: async (e) => {
    e.preventDefault();
    btn.disabled = true;
    try {
      await post("/student/request", { service: service.value, subject: subject.value, message: message.value });
      toast(t("Demande envoyée."));
      go("requestsStudent");
    } catch (ex) { err.textContent = ex.message; btn.disabled = false; }
  } },
    h("label", { class: "field" }, h("span", {}, t("Service")), service),
    h("label", { class: "field" }, h("span", {}, t("Objet")), subject),
    h("label", { class: "field" }, h("span", {}, t("Message")), message), err, btn));
}

// ---------- help requests to the support team ----------
PAGES.support = async (page, args) => {
  if (args[0] === "new") return newTicketPage(page);
  pageTop(page, t("Support"), { back: "more", sub: t("Une personne de l'équipe vous répond, en général dans la journée.") });
  page.append(h("button", { class: "btn", onclick: () => go("support/new") }, icon("headset", 20), t("Contacter le support")));
  const box = h("div");
  page.append(h("h2", {}, t("Mes demandes d'aide")), box);
  loadInto(box, async () => {
    const data = await get("/student/tickets");
    if (!data.items.length) return empty(t("Aucune demande d'aide."), "💬");
    return h("div", { class: "list" }, data.items.map(tk => row({
      title: tk.subject, meta: ltr(tk.ref) + " · " + tk.when, end: pill(tk.status, tk.statusLabel), onclick: () => go("ticket/" + tk.id) })));
  });
};

async function newTicketPage(page) {
  pageTop(page, t("Contacter le support"), { back: "support" });
  const cats = [["ACCOUNT", "Compte et connexion"], ["BOOKING", "Réservation"], ["RECEIPT", "Justificatif"], ["OTHER", "Autre"]];
  const category = h("select", {}, cats.map(([v, l]) => h("option", { value: v }, t(l))));
  const subject = h("input", { type: "text", maxlength: "120" });
  const message = h("textarea", { maxlength: "2000", placeholder: t("Décrivez le problème : ce que vous avez fait, ce qui s'est passé.") });
  const err = h("p", { class: "error-text", role: "alert" });
  const btn = h("button", { class: "btn", type: "submit" }, icon("send", 20), t("Envoyer"));
  page.append(h("form", { onsubmit: async (e) => {
    e.preventDefault();
    btn.disabled = true;
    try {
      const r = await post("/student/ticket", { category: category.value, subject: subject.value, message: message.value });
      toast(t("Demande envoyée."));
      go("ticket/" + r.id);
    } catch (ex) { err.textContent = ex.message; btn.disabled = false; }
  } },
    h("label", { class: "field" }, h("span", {}, t("De quoi s'agit-il ?")), category),
    h("label", { class: "field" }, h("span", {}, t("Sujet")), subject),
    h("label", { class: "field" }, h("span", {}, t("Message")), message), err, btn));
}

PAGES.ticket = async (page, args) => {
  const id = args[0];
  const data = await get("/student/ticket?id=" + encodeURIComponent(id));
  const tk = data.ticket;
  pageTop(page, tk.subject, { back: "support", sub: ltr(tk.ref) + " · " + tk.categoryLabel });
  page.append(h("p", {}, pill(tk.status, tk.statusLabel)));
  page.append(h("div", { class: "thread" }, data.messages.map(m =>
    h("div", { class: "bubble " + (m.support ? "" : "mine") }, h("small", {}, (m.support ? m.author : t("Vous")) + " · " + m.when), m.body))));
  if (tk.status !== "RESOLVED") page.append(composer(async (text) => {
    await post("/student/ticket/reply", { id: tk.id, body: text }); render(); }));
};

/** A reply box with a send button. */
function composer(send, extra) {
  const text = h("textarea", { maxlength: "2000", placeholder: t("Écrivez votre réponse…"), style: null });
  const err = h("p", { class: "error-text", role: "alert" });
  const btn = h("button", { class: "btn", onclick: async () => {
    if (!text.value.trim()) { text.focus(); return; }
    btn.disabled = true;
    try { await send(text.value.trim()); } catch (e) { err.textContent = e.message; btn.disabled = false; }
  } }, icon("send", 20), t("Envoyer"));
  return h("div", { class: "card", style: null }, h("label", { class: "field" }, h("span", {}, t("Votre réponse")), text), extra || null, err, btn);
}

// =====================================================================
// Service manager and department manager
// =====================================================================
function isoDay(d) { return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-" + String(d.getDate()).padStart(2, "0"); }

/** A department manager chooses the service they work on (one service: nothing to choose). */
async function serviceChooser(page) {
  const data = await get("/manager/services");
  if (!data.canChoose) return;
  const sel = h("select", { "aria-label": t("Service"), onchange: async () => { await post("/manager/service", { id: sel.value }); render(); } },
    data.items.map(s => h("option", { value: s.id, selected: s.id === data.current ? "" : null }, s.name)));
  page.append(h("label", { class: "field" }, h("span", {}, t("Service")), sel));
}

PAGES.agenda = async (page, args) => {
  const date = args[0] || isoDay(new Date());
  pageTop(page, t("Agenda"));
  await serviceChooser(page);
  const view = getView("manager", "day");
  page.append(viewBar("manager", ["day", "list", "cards", "month", "week", "board"], view));
  if (view !== "day") {
    const d = await get("/manager/appointments");
    page.append(apptViews(view, d.items, (a) => managerSheet(a, () => { CACHE.clear(); render(); }), true));
    return;
  }
  // the week from today (and yesterday, to finish the day before)
  const days = h("div", { class: "days", role: "group", "aria-label": t("Jour") });
  for (let i = -1; i < 7; i++) {
    const d = new Date(); d.setDate(d.getDate() + i);
    const iso = isoDay(d);
    days.append(h("button", { type: "button", "aria-pressed": String(iso === date), onclick: () => go("agenda/" + iso) },
      h("small", {}, i === 0 ? t("Auj.") : d.toLocaleDateString(LOCALES[S.lang], { weekday: "short" })),
      h("b", {}, d.getDate()), h("small", {}, d.toLocaleDateString(LOCALES[S.lang], { month: "short" }))));
  }
  page.append(days);
  const box = h("div");
  page.append(box);
  const reload = () => render();
  loadInto(box, async () => {
    const data = await get("/manager/agenda?date=" + date);
    const out = [h("h2", {}, data.day + " · " + data.service.name)];
    out.push(data.items.length
      ? h("div", { class: "list" }, data.items.map(a => apptRow(a, reload)))
      : empty(t("Aucun rendez-vous ce jour-là."), "☕"));
    if (data.pending.length) {
      out.push(h("h2", {}, f("À confirmer ({0})", data.pending.length)));
      out.push(h("div", { class: "list" }, data.pending.map(a => apptRow(a, reload, true))));
    }
    if (data.newRequests > 0) out.push(h("button", { class: "btn soft", style: null, onclick: () => go("requests") },
      icon("chat", 20), f("{0} nouvelle(s) demande(s)", data.newRequests)));
    return out;
  });
};

function apptRow(a, changed, withDay) {
  return row({ lead: timeBox(a), title: a.student, meta: (withDay ? a.day + " · " : "") + (a.reason || ltr(a.ref)),
    end: pill(a.status, a.statusLabel), onclick: () => managerSheet(a, changed) });
}

const ACTION_TEXT = {
  CONFIRMED: ["Confirmer", "Confirmer ce rendez-vous ?", ""],
  CANCELLED: ["Refuser", "Refuser ce rendez-vous ? L'étudiant verra qu'il est annulé.", "danger"],
  DONE: ["Terminé", "Marquer ce rendez-vous comme terminé ?", "soft"],
  ABSENT: ["Absent", "Marquer l'étudiant absent ?", "plain"],
};

function managerSheet(a, changed) {
  openSheet(h("h3", {}, a.student), h("p", {}, pill(a.status, a.statusLabel)),
    summary([["Référence", ltr(a.ref)], ["Date", a.day], ["Heure", a.time + " – " + a.end], ["Motif", a.reason]]),
    h("div", { class: "btns" }, a.actions.map(s => {
      const [label, question, style] = ACTION_TEXT[s];
      return h("button", { class: "btn small " + style, onclick: () => confirmSheet(t(question),
        [["Étudiant", a.student], ["Date", a.day + " · " + a.time]], t(label), async () => {
          await post("/manager/status", { id: a.id, status: s });
          toast(t("Fait. L'étudiant est prévenu."));
          changed();
        }, s === "CANCELLED") }, t(label));
    })),
    a.actions.length ? null : h("p", { class: "muted small" }, t("Plus aucune action possible pour ce rendez-vous.")),
    h("button", { class: "btn plain", style: null, onclick: closeSheet }, t("Fermer")));
}

PAGES.requests = async (page) => {
  pageTop(page, t("Demandes"));
  await serviceChooser(page);
  let status = "NEW";
  const box = h("div");
  page.append(seg([["NEW", "Nouvelles"], ["IN_REVIEW", "En examen"], ["", "Toutes"]], status, v => { status = v; draw(); }), box);
  const draw = () => loadInto(box, async () => {
    const data = await get("/manager/requests" + (status ? "?status=" + status : ""));
    S.cache.requests = data.items;
    if (!data.items.length) return empty(t("Aucune demande ici."));
    return h("div", { class: "list" }, data.items.map(r => row({
      lead: h("div", { class: "avatar" }, initials(r.student)), title: r.subject, meta: r.student + " · " + r.when,
      end: pill(r.status, r.statusLabel), onclick: () => go("request/" + r.id) })));
  });
  draw();
};

PAGES.request = async (page, args) => {
  const id = Number(args[0]);
  let r = (S.cache.requests || []).find(x => x.id === id);
  if (!r) r = (await get("/manager/requests")).items.find(x => x.id === id);
  if (!r) throw new Error(t("Introuvable."));
  pageTop(page, r.subject, { back: "requests", sub: r.student + " · " + r.when });
  page.append(h("p", {}, pill(r.status, r.statusLabel)));
  page.append(h("div", { class: "thread" },
    h("div", { class: "bubble" }, h("small", {}, r.student), r.message),
    r.reply ? h("div", { class: "bubble mine" }, h("small", {}, t("Réponse du service")), r.reply) : null));
  if (r.status === "ACCEPTED" || r.status === "REJECTED") return;
  const text = h("textarea", { maxlength: "2000", placeholder: t("Votre réponse à l'étudiant…") });
  const err = h("p", { class: "error-text", role: "alert" });
  const answer = (status, label, style) => h("button", { class: "btn small " + style, onclick: async (e) => {
    e.target.disabled = true;
    try {
      await post("/manager/respond", { id: r.id, status, reply: text.value.trim() });
      toast(t("Réponse envoyée. L'étudiant est prévenu."));
      go("requests");
    } catch (ex) { err.textContent = ex.message; e.target.disabled = false; }
  } }, t(label));
  page.append(h("div", { class: "card", style: null }, h("label", { class: "field" }, h("span", {}, t("Votre réponse")), text), err,
    h("div", { class: "btns" }, answer("ACCEPTED", "Accepter et répondre", ""), answer("REJECTED", "Refuser", "danger"),
      r.status === "NEW" ? answer("IN_REVIEW", "Mettre en examen", "plain") : null)));
};

// =====================================================================
// Administrator
// =====================================================================
PAGES.overview = async (page) => {
  const d = await get("/admin/overview");
  pageTop(page, t("Vue d'ensemble"), { sub: d.day });
  page.append(h("div", { class: "stats" },
    h("div", { class: "stat" }, h("b", {}, d.today), h("span", {}, t("Rendez-vous aujourd'hui"))),
    h("div", { class: "stat" }, h("b", {}, d.pending), h("span", {}, t("En attente"))),
    h("div", { class: "stat" }, h("b", {}, d.presence + "%"), h("span", {}, t("Présence (30 jours)"))),
    h("div", { class: "stat" }, h("b", {}, d.students), h("span", {}, t("Étudiants"))),
    h("div", { class: "stat" }, h("b", {}, d.managers), h("span", {}, t("Responsables"))),
    h("div", { class: "stat" }, h("b", {}, d.inactive), h("span", {}, t("Comptes inactifs")))));
  const max = Math.max(1, ...d.week.map(w => w.booked));
  page.append(h("h2", {}, t("Les 7 derniers jours")));
  page.append(h("div", { class: "card" }, h("div", { class: "bars", role: "img",
    "aria-label": d.week.map(w => w.weekday + " " + w.booked).join(", ") },
    d.week.map(w => h("div", {}, h("small", {}, w.booked), h("i", { style: null, "data-h": Math.round(w.booked / max * 100) }), h("small", {}, w.weekday))))));
  page.querySelectorAll(".bars i").forEach(i => (i.style.height = i.dataset.h + "%"));
  page.append(h("h2", {}, t("Services aujourd'hui")));
  page.append(h("div", { class: "list" }, d.services.map(s => {
    const meter = h("div", { class: "meter" }, h("i", {}));
    meter.firstChild.style.width = (s.capacity ? Math.min(100, Math.round(s.booked / s.capacity * 100)) : 0) + "%";
    return row({ title: s.name, meta: s.manager ? s.manager : t("Sans responsable"), below: meter,
      end: s.active ? s.booked + " / " + s.capacity : h("span", { class: "pill" }, t("Fermé")) });
  })));
};

PAGES.users = async (page) => {
  pageTop(page, t("Utilisateurs"));
  let role = "", q = "";
  const input = h("input", { type: "search", placeholder: t("Nom ou e-mail"), "aria-label": t("Rechercher") });
  const box = h("div");
  let timer;
  input.addEventListener("input", () => { clearTimeout(timer); timer = setTimeout(() => { q = input.value.trim(); draw(); }, 250); });
  page.append(h("div", { class: "search" }, icon("search", 18), input),
    seg([["", "Tous"], ["STUDENT", "Étudiants"], ["MANAGER", "Responsables"], ["SUPPORT", "Support"], ["ADMIN", "Admins"]], role, v => { role = v; draw(); }), box);
  const draw = () => loadInto(box, async () => {
    const data = await get("/admin/users?q=" + encodeURIComponent(q) + (role ? "&role=" + role : ""));
    if (!data.items.length) return empty(t("Aucun utilisateur trouvé."), "🔍");
    return h("div", { class: "list" }, data.items.map(u => row({
      lead: h("div", { class: "avatar" }, initials(u.name)), title: u.name, meta: u.roleLabel + (u.place ? " · " + u.place : ""),
      end: u.active ? null : h("span", { class: "pill bad" }, t("Inactif")), onclick: () => go("user/" + u.id) })));
  });
  draw();
};

PAGES.user = async (page, args) => {
  const u = await get("/admin/user?id=" + encodeURIComponent(args[0]));
  pageTop(page, u.name, { back: "users", sub: u.roleLabel });
  page.append(h("div", { class: "card summary" },
    ...[["E-mail", ltr(u.email)], ["Matricule", u.studentNumber], ["Service", u.service], ["Département", u.department],
      ["Compte", u.active ? t("Actif") : t("Inactif")], ["Mot de passe", u.mustChange ? t("Temporaire") : null]]
      .filter(l => l[1]).map(([k, v]) => h("div", {}, h("span", {}, t(k)), h("b", {}, v)))));
  if (u.locked) {
    page.append(h("div", { class: "note" }, f("Compte bloqué après trop de mots de passe erronés, jusqu'à {0}.", u.lockedUntil)));
    page.append(h("button", { class: "btn", onclick: () => confirmSheet(t("Débloquer ce compte ?"), [["Utilisateur", u.name]], t("Débloquer"),
      async () => { await post("/admin/unlock", { id: u.id }); toast(t("Compte débloqué.")); render(); }) }, icon("lock", 20), t("Débloquer le compte")));
  }
  page.append(h("p", { class: "muted small", style: null }, t("Pour modifier ce compte, utilisez l'application sur l'ordinateur.")));
};

PAGES.audit = async (page) => {
  pageTop(page, t("Journal d'audit"), { back: "adminMore" });
  let q = "", pageNo = 0;
  const input = h("input", { type: "search", placeholder: t("Rechercher une action ou une personne"), "aria-label": t("Rechercher") });
  const list = h("div", { class: "list" });
  const more = h("button", { class: "btn plain", style: null }, t("Afficher plus"));
  const box = h("div");
  let timer;
  input.addEventListener("input", () => { clearTimeout(timer); timer = setTimeout(() => { q = input.value.trim(); pageNo = 0; draw(true); }, 300); });
  more.addEventListener("click", () => { pageNo++; draw(false); });
  page.append(h("div", { class: "search" }, icon("search", 18), input), box);
  const draw = async (fresh) => {
    if (fresh) box.replaceChildren(spinner());
    const data = await get("/admin/audit?q=" + encodeURIComponent(q) + "&page=" + pageNo);
    if (fresh) list.replaceChildren();
    data.items.forEach(e => list.append(row({ title: e.action, meta: e.user + " · " + e.when })));
    box.replaceChildren(list.children.length ? list : empty(t("Aucune action trouvée."), "🔍"));
    if ((pageNo + 1) * 25 < data.total) box.append(more);
  };
  draw(true);
};

// =====================================================================
// Support team
// =====================================================================
PAGES.tickets = async (page) => {
  pageTop(page, t("Demandes d'aide"));
  let status = "OPEN";
  const box = h("div");
  page.append(seg([["OPEN", "Ouvertes"], ["NEW", "Nouvelles"], ["WAITING", "En attente"], ["RESOLVED", "Résolues"]], status, v => { status = v; draw(); }), box);
  const draw = () => loadInto(box, async () => {
    const data = await get("/support/tickets?status=" + status);
    if (!data.items.length) return empty(t("Aucune demande ici."), "✅");
    return h("div", { class: "list" }, data.items.map(tk => row({
      lead: h("div", { class: "avatar" }, initials(tk.student)), title: tk.subject,
      meta: ltr(tk.ref) + " · " + tk.student + " · " + tk.when,
      below: tk.needsAnswer ? h("span", { class: "pill warn", style: null }, t("À répondre")) : null,
      end: pill(tk.status, tk.statusLabel), onclick: () => go("sticket/" + tk.id) })));
  });
  draw();
};

PAGES.sticket = async (page, args) => {
  const data = await get("/support/ticket?id=" + encodeURIComponent(args[0]));
  const tk = data.ticket;
  pageTop(page, tk.subject, { back: "tickets", sub: ltr(tk.ref) + " · " + tk.student + " · " + tk.categoryLabel });
  const statuses = [["NEW", "Nouvelle"], ["IN_PROGRESS", "En cours"], ["WAITING", "En attente de l'étudiant"], ["RESOLVED", "Résolue"]];
  page.append(h("div", { class: "btns" },
    pill(tk.status, tk.statusLabel),
    tk.assigned ? h("span", { class: "pill" }, f("Suivie par {0}", tk.assigned)) : null));
  page.append(h("div", { class: "btns" },
    tk.assigned ? null : h("button", { class: "btn small", onclick: async () => {
      await post("/support/take", { id: tk.id }); toast(t("Vous suivez cette demande.")); render(); } }, t("Prendre en charge")),
    h("button", { class: "btn small plain", onclick: () => openSheet(h("h3", {}, t("Changer le statut")),
      ...statuses.filter(([v]) => v !== tk.status).map(([v, l]) => h("button", { class: "btn " + (v === "RESOLVED" ? "" : "plain"), onclick: async () => {
        await post("/support/status", { id: tk.id, status: v }); closeSheet(); toast(t("Statut modifié.")); render(); } }, t(l))),
      h("button", { class: "btn plain", onclick: closeSheet }, t("Annuler"))) }, t("Changer le statut")),
    h("button", { class: "btn small plain", onclick: () => go("student/" + tk.studentId) }, t("Dossier de l'étudiant"))));
  page.append(h("h2", {}, t("Échange")));
  page.append(h("div", { class: "thread" }, data.messages.map(m =>
    h("div", { class: "bubble " + (m.internal ? "note-in" : m.support ? "mine" : "") },
      h("small", {}, m.author + " · " + m.when + (m.internal ? " · " + t("Note interne") : "")), m.body))));
  if (data.transcript) {
    page.append(h("details", { class: "card", style: null }, h("summary", {}, t("Conversation avec Maw3idi jointe")),
      h("p", { class: "small", style: null }, data.transcript)));
    page.querySelector("details p").style.whiteSpace = "pre-wrap";
  }
  const internal = h("input", { type: "checkbox" });
  page.append(composer(async (text) => {
    await post("/support/reply", { id: tk.id, body: text, internal: internal.checked });
    toast(internal.checked ? t("Note ajoutée.") : t("Réponse envoyée. L'étudiant est prévenu."));
    render();
  }, h("label", { class: "check" }, internal, t("Note interne (l'étudiant ne la voit pas)"))));
};

PAGES.students = async (page) => {
  pageTop(page, t("Dossiers étudiants"));
  const input = h("input", { type: "search", placeholder: t("Nom, e-mail ou matricule"), "aria-label": t("Rechercher") });
  const box = h("div");
  box.append(empty(t("Tapez au moins 2 lettres pour chercher un étudiant."), "🔍"));
  let timer;
  input.addEventListener("input", () => {
    clearTimeout(timer);
    timer = setTimeout(() => {
      const q = input.value.trim();
      if (q.length < 2) { box.replaceChildren(empty(t("Tapez au moins 2 lettres pour chercher un étudiant."), "🔍")); return; }
      loadInto(box, async () => {
        const data = await get("/support/students?q=" + encodeURIComponent(q));
        if (!data.items.length) return empty(t("Aucun étudiant trouvé."), "🔍");
        return h("div", { class: "list" }, data.items.map(s => row({
          lead: h("div", { class: "avatar" }, initials(s.name)), title: s.name, meta: [s.number, s.email].filter(Boolean).map(ltr).join(" · "),
          end: s.locked ? h("span", { class: "pill bad" }, t("Bloqué")) : null, onclick: () => go("student/" + s.id) })));
      });
    }, 300);
  });
  page.append(h("div", { class: "search" }, icon("search", 18), input), box);
  setTimeout(() => input.focus(), 100);
};

PAGES.student = async (page, args) => {
  const s = await get("/support/student?id=" + encodeURIComponent(args[0]));
  pageTop(page, s.name, { back: "students", sub: s.number || s.email });
  page.append(h("div", { class: "card summary" },
    ...[["E-mail", ltr(s.email)], ["Matricule", ltr(s.number)], ["Faculté", s.faculty], ["Niveau", s.level], ["Téléphone", ltr(s.phone)],
      ["Compte", s.active ? t("Actif") : t("Inactif")], ["Mot de passe", s.mustChange ? t("Temporaire") : null]]
      .filter(l => l[1]).map(([k, v]) => h("div", {}, h("span", {}, t(k)), h("b", {}, v)))));
  if (s.locked) {
    page.append(h("div", { class: "note" }, t("Compte bloqué après trop de mots de passe erronés.")));
    page.append(h("button", { class: "btn", onclick: () => confirmSheet(t("Débloquer ce compte ?"), [["Étudiant", s.name]], t("Débloquer"),
      async () => { await post("/support/unlock", { id: s.id }); toast(t("Compte débloqué.")); render(); }) }, icon("lock", 20), t("Débloquer le compte")));
  }
  page.append(h("h2", {}, t("Demandes d'aide")));
  page.append(s.tickets.length ? h("div", { class: "list" }, s.tickets.map(tk => row({
    title: tk.subject, meta: ltr(tk.ref) + " · " + tk.when, end: pill(tk.status, tk.statusLabel), onclick: () => go("sticket/" + tk.id) })))
    : empty(t("Aucune demande d'aide."), "💬"));
  page.append(h("p", { class: "muted small", style: null }, t("Le mot de passe temporaire se donne depuis l'ordinateur.")));
};

// =====================================================================
// Student: one appointment, like the desktop's ticket (with its QR receipt)
// =====================================================================
PAGES.appt = async (page, args) => {
  const a = await get("/student/appointment?id=" + encodeURIComponent(args[0]));
  pageTop(page, a.service, { back: "appointments", sub: ltr(a.ref) });
  const ticket = h("div", { class: "ticket" },
    h("div", { class: "tk-top" }, pill(a.status, a.statusLabel), h("span", { class: "tk-ref" }, ltr(a.ref))),
    h("div", { class: "tk-when" }, h("b", {}, a.time), h("span", {}, a.day)),
    h("div", { class: "tk-facts" },
      fact("clock", t("Durée"), f("{0} min", a.duration) + " · " + a.time + " – " + a.end),
      a.location ? fact("pin", t("Lieu"), a.location) : null,
      a.reason ? fact("info", t("Motif"), a.reason) : null));
  if (a.code) {
    ticket.append(h("div", { class: "tk-cut", "aria-hidden": "true" }),
      h("div", { class: "tk-qr" }, h("img", { src: "/api/student/qr?id=" + a.id, alt: t("Code QR du reçu"), width: "168", height: "168" }),
        h("div", {}, h("small", {}, t("Code du reçu")), h("b", { class: "code" }, ltr(a.code)),
          h("p", { class: "muted small" }, t("Montrez ce code à l'accueil du service.")))));
  }
  page.append(ticket);
  if (a.canReceipt) page.append(h("button", { class: "btn cal-btn", onclick: () => openReceipt(a.id, a.ref) }, icon("doc", 20), t("Voir le justificatif (PDF)")));
  if (a.canCalendar) page.append(h("a", { class: "btn soft cal-btn", href: "/api/student/ics?id=" + a.id, download: a.ref + ".ics" },
    icon("cal", 20), t("Ajouter à mon calendrier")));
  if (a.instructions) page.append(h("h2", {}, t("À savoir")), h("div", { class: "card note" }, a.instructions));
  if (a.rating) page.append(h("h2", {}, t("Votre avis")), h("div", { class: "card" }, stars(a.rating.stars),
    a.rating.comment ? h("p", { class: "muted" }, a.rating.comment) : null));
  if (a.canRate) page.append(h("h2", {}, t("Votre avis")), rateBox(a));
  if (a.canCancel) page.append(h("button", { class: "btn danger", onclick: () => confirmSheet(t("Annuler ce rendez-vous ?"),
    [["Service", a.service], ["Date", a.day + " · " + a.time]], t("Oui, annuler"), async () => {
      await post("/student/cancel", { id: a.id }); toast(t("Rendez-vous annulé.")); go("appointments"); }, true) }, t("Annuler ce rendez-vous")));
};

function fact(ic, label, value) {
  return h("div", { class: "fact" }, h("span", { class: "lead-ic" }, icon(ic, 18)), h("div", {}, h("small", {}, label), h("div", {}, value)));
}

// =====================================================================
// Everyone: frequent questions
// =====================================================================
PAGES.faq = async (page) => {
  pageTop(page, t("Questions fréquentes"), { back: moreOf() || "account" });
  const input = h("input", { type: "search", placeholder: t("Rechercher une question"), "aria-label": t("Rechercher") });
  page.append(h("div", { class: "search" }, icon("search", 20), input));
  const box = h("div");
  page.append(box);
  const items = (await get("/faq")).items;
  const draw = () => {
    const q = input.value.trim().toLowerCase();
    const shown = items.filter(i => !q || (i.question + " " + i.answer).toLowerCase().includes(q));
    if (!shown.length) { box.replaceChildren(empty(t("Aucune question ne correspond."), "🔎")); return; }
    const groups = {};
    shown.forEach(i => (groups[i.service] = groups[i.service] || []).push(i));
    box.replaceChildren(...Object.entries(groups).flatMap(([service, list]) => [h("h2", {}, service),
      h("div", { class: "list faq" }, list.map(i => h("details", {}, h("summary", {}, h("span", {}, i.question), icon("chev", 18)),
        h("p", {}, i.answer))))]));
  };
  input.addEventListener("input", draw);
  draw();
};

// =====================================================================
// Maw3idi, the assistant (same AI, tools and confirmation cards as the desktop)
// =====================================================================
S.chat = { items: [], after: 0, busy: false, status: null, redraw: null };

const SUGGESTIONS = {
  STUDENT: ["Prends-moi un rendez-vous", "Quels sont mes prochains rendez-vous ?", "Comment annuler un rendez-vous ?"],
  MANAGER: ["Quels rendez-vous aujourd'hui ?", "Combien de demandes en attente ?", "Résume ma semaine"],
  DEPT_MANAGER: ["Quels rendez-vous aujourd'hui ?", "Combien de demandes en attente ?", "Résume ma semaine"],
  ADMIN: ["Résume l'activité de la semaine", "Quels comptes sont bloqués ?", "Quel service est le plus demandé ?"],
  SUPPORT: ["Quelles demandes d'aide sont ouvertes ?", "Résume la dernière demande", "Comment débloquer un compte ?"],
};

PAGES.assistant = async (page) => {
  page.classList.add("chat-page");
  const c = S.chat;
  c.status = await get("/assistant/status").catch(() => ({ ready: false }));
  const face = h("div", { class: "ai-face" }, maw3idi(56));
  const status = h("span", { class: "pill " + (c.status.ready ? "ok" : "") },
    h("i", { class: "dot" }), c.status.ready ? t("En ligne") + (c.status.engine ? " · " + c.status.engine : "") : t("Pas encore disponible"));
  const reset = h("button", { class: "icon-btn", "aria-label": t("Nouvelle conversation"), onclick: async () => {
    try { await post("/assistant/reset", {}); c.items = []; c.after = 0; draw(); } catch (e) { toast(e.message); }
  } }, icon("refresh", 20));
  page.append(h("div", { class: "ai-head" }, face, h("div", { class: "ai-title" }, h("h1", {}, "Maw3idi"), status), reset));
  const log = h("div", { class: "chat-log", "aria-live": "polite" });
  page.append(log);
  const field = h("textarea", { rows: "1", placeholder: t("Écrivez à Maw3idi…"), "aria-label": t("Message"), enterkeyhint: "send" });
  const sendBtn = h("button", { class: "send", "aria-label": t("Envoyer"), onclick: () => send(field.value) }, icon("send", 20));
  field.addEventListener("input", () => { field.style.height = "auto"; field.style.height = Math.min(field.scrollHeight, 120) + "px"; sendBtn.classList.toggle("ready", !!field.value.trim()); });
  field.addEventListener("keydown", (e) => { if (e.key === "Enter" && !e.shiftKey && !matchMedia("(pointer: coarse)").matches) { e.preventDefault(); send(field.value); } });
  const composer = h("div", { class: "composer glass" }, field, sendBtn);
  if (c.status.ready) {
    page.append(composer);
    // where the messages go (an external AI service, or none): told before the student writes
    if (c.status.notice) composer.append(h("p", { class: "ai-privacy" }, icon("info", 13), h("span", {}, c.status.notice)));
  }
  else page.append(h("div", { class: "card note" }, t("Maw3idi n'est pas encore disponible : l'administrateur doit choisir l'IA dans l'application de bureau.")));

  function bubble(item) {
    if (item.who === "me") return h("div", { class: "msg me" }, h("div", { class: "bubble" }, item.text));
    if (item.who === "ai") return h("div", { class: "msg ai" }, h("span", { class: "ai-av" }, maw3idi(22)), h("div", { class: "bubble" }, ...richText(item.text)));
    if (item.who === "done") return h("div", { class: "msg-note " + (item.ok ? "ok" : "bad") }, icon(item.ok ? "check" : "info", 16), item.text);
    if (item.who === "error") return h("div", { class: "msg-note bad" }, icon("info", 16), item.text);
    if (item.who === "card") {
      const yes = h("button", { class: "btn small" }, t("Confirmer"));
      const no = h("button", { class: "btn small plain" }, t("Annuler"));
      const answer = async (v) => {
        yes.disabled = no.disabled = true;
        try { await post("/assistant/confirm", { yes: v }); item.answered = v; c.busy = true; poll(); draw(); }
        catch (e) { yes.disabled = no.disabled = false; toast(e.message); }
      };
      yes.onclick = () => answer(true); no.onclick = () => answer(false);
      return h("div", { class: "ai-card glass" }, h("div", { class: "ai-card-title" }, icon("sparkle", 18), item.title),
        summary(item.details.map(([k, v]) => [k, v])),
        item.answered === undefined ? h("div", { class: "btns" }, no, yes)
          : h("p", { class: "muted small" }, item.answered ? t("Vous avez confirmé.") : t("Vous avez annulé.")));
    }
    return null;
  }

  function draw() {
    const out = [];
    if (!c.items.length) {
      out.push(h("div", { class: "msg ai" }, h("span", { class: "ai-av" }, maw3idi(22)),
        h("div", { class: "bubble" }, f("Bonjour {0} ! Je suis Maw3idi. Comment puis-je vous aider ?", S.me.user.first))));
      if (c.status.ready) out.push(h("div", { class: "chips" }, (SUGGESTIONS[S.me.user.role] || []).map(q =>
        h("button", { class: "chip", onclick: () => send(t(q)) }, t(q)))));
    }
    c.items.forEach(i => out.push(bubble(i)));
    const waitingCard = c.items.some(i => i.who === "card" && i.answered === undefined);
    if (c.busy && !waitingCard) out.push(h("div", { class: "msg ai" }, h("span", { class: "ai-av" }, maw3idi(22)),
      h("div", { class: "bubble typing", "aria-label": t("Maw3idi écrit…") }, h("i"), h("i"), h("i"))));
    face.classList.toggle("thinking", c.busy);
    log.replaceChildren(...out.filter(Boolean));
    sendBtn.disabled = c.busy;
    if (page.isConnected && c.items.length) requestAnimationFrame(() => window.scrollTo({ top: document.body.scrollHeight, behavior: reduceMotion() ? "auto" : "smooth" }));
  }

  async function send(text) {
    text = (text || "").trim();
    if (!text || c.busy) return;
    field.value = ""; field.style.height = "auto"; sendBtn.classList.remove("ready");
    c.items.push({ who: "me", text });
    c.busy = true; draw();
    try { await post("/assistant/send", { text }); poll(); }
    catch (e) { c.busy = false; c.items.push({ who: "error", text: e.message }); draw(); }
  }

  c.redraw = draw;
  draw();
  if (c.busy) poll();
};

/** Asks the Mac what Maw3idi did, every half second, until the answer is finished (or a card waits). */
async function poll() {
  const c = S.chat;
  if (c.polling) return;
  c.polling = true;
  try {
    for (;;) {
      const r = await get("/assistant/events?after=" + c.after);
      for (const e of r.items) {
        c.after = e.n;
        if (e.type === "text") c.items.push({ who: "ai", text: e.text });
        else if (e.type === "confirm") c.items.push({ who: "card", title: e.title, details: e.details });
        else if (e.type === "done") c.items.push({ who: "done", text: e.text, ok: e.ok });
        else if (e.type === "error") c.items.push({ who: "error", text: e.text });
      }
      c.busy = r.busy;
      if (r.items.length || !r.busy) c.redraw?.();
      const waitingCard = c.items.some(i => i.who === "card" && i.answered === undefined);
      if (!r.busy || waitingCard) break;
      await wait(600);
    }
  } catch (e) {
    c.busy = false; c.items.push({ who: "error", text: e.message }); c.redraw?.();
  } finally { c.polling = false; }
}

/** Maw3idi's text with its simple formatting: paragraphs, "- " lists, **bold** (never as HTML). */
function richText(text) {
  const out = [];
  let list = null;
  for (const line of String(text || "").split("\n")) {
    const m = line.match(/^\s*(?:[-*•]|\d+[.)])\s+(.*)$/);
    if (m) { if (!list) { list = h("ul"); out.push(list); } list.append(h("li", {}, ...bold(m[1]))); continue; }
    list = null;
    if (line.trim()) out.push(h("p", {}, ...bold(line)));
  }
  return out.length ? out : [h("p", {}, "")];
}
function bold(s) {
  return s.split(/(\*\*[^*]+\*\*)/).filter(Boolean).map(part => part.startsWith("**") && part.endsWith("**") ? h("b", {}, part.slice(2, -2)) : part);
}

// =====================================================================
// Managers: dashboard of the chosen service
// =====================================================================
PAGES.dash = async (page) => {
  const d = await get("/manager/dashboard");
  pageTop(page, f("Bonjour {0}", S.me.user.first), { sub: d.service || "" });
  await serviceChooser(page);
  if (!d.service) { page.append(empty(t("Aucun service ne vous est attribué."), "🗂️")); return; }
  page.append(h("div", { class: "stats two" },
    statBox(d.today, "Rendez-vous aujourd'hui", () => go("agenda")),
    statBox(d.pending, "À confirmer", () => go("agenda")),
    statBox(d.presence + "%", "Présence (30 jours)"),
    statBox(d.rating ? "★ " + d.rating.average : "—", d.rating ? f("{0} avis", d.rating.count) : "Pas encore d'avis")));
  const max = Math.max(1, ...d.week.map(w => w.count));
  page.append(h("h2", {}, t("Les 7 prochains jours")));
  const bars = h("div", { class: "bars", role: "img", "aria-label": d.week.map(w => w.label + " " + w.count).join(", ") },
    d.week.map(w => { const i = h("i"); i.style.height = Math.max(4, Math.round(w.count / max * 100)) + "%";
      return h("button", { type: "button", onclick: () => go("agenda/" + w.date) }, h("small", {}, w.count), i, h("small", {}, w.label)); }));
  page.append(h("div", { class: "card" }, bars));
  page.append(h("h2", {}, t("Prochains rendez-vous")));
  page.append(d.next.length ? h("div", { class: "list" }, d.next.map(a => apptRow(a, () => render(), true)))
    : empty(t("Aucun rendez-vous à venir."), "☕"));
  page.append(h("div", { class: "stats" },
    statBox(d.done, "Terminés (30 j)"), statBox(d.absent, "Absents (30 j)"), statBox(d.cancelled, "Annulés (30 j)")));
};

function statBox(value, label, onclick) {
  return h(onclick ? "button" : "div", { class: "stat", onclick }, h("b", {}, value), h("span", {}, t(label)));
}

// =====================================================================
// Administrator: appointments of a day, services, more
// =====================================================================
PAGES.adminAppts = async (page, args) => {
  const date = args[0] || isoDay(new Date());
  pageTop(page, t("Rendez-vous"));
  const view = getView("admin", "day");
  page.append(viewBar("admin", ["day", "list", "cards", "month", "week", "board"], view));
  if (view !== "day") {
    const d = await get("/admin/appointments/all");
    page.append(apptViews(view, d.items, adminApptSheet, true));
    return;
  }
  page.append(dayStrip(date, (iso) => go("adminAppts/" + iso)));
  const box = h("div");
  page.append(box);
  loadInto(box, async () => {
    const d = await get("/admin/appointments?date=" + date);
    if (!d.items.length) return [h("h2", {}, d.day), empty(t("Aucun rendez-vous ce jour-là."), "☕")];
    return [h("h2", {}, d.day + " · " + d.items.length),
      h("div", { class: "list" }, d.items.map(a => row({ lead: timeBox(a), title: a.student, meta: a.service + (a.reason ? " · " + a.reason : ""),
        end: pill(a.status, a.statusLabel), onclick: () => openSheet(h("h3", {}, a.student), h("p", {}, pill(a.status, a.statusLabel)),
          summary([["Service", a.service], ["Référence", ltr(a.ref)], ["Date", a.day], ["Heure", a.time + " – " + a.end], ["Motif", a.reason]]),
          h("button", { class: "btn plain", onclick: closeSheet }, t("Fermer"))) })))];
  });
};

/** The week as a row of days (yesterday to 6 days ahead), like the manager's agenda. */
function dayStrip(selected, pick) {
  const days = h("div", { class: "days", role: "group", "aria-label": t("Jour") });
  for (let i = -1; i < 7; i++) {
    const d = new Date(); d.setDate(d.getDate() + i);
    const iso = isoDay(d);
    days.append(h("button", { type: "button", "aria-pressed": String(iso === selected), onclick: () => pick(iso) },
      h("small", {}, i === 0 ? t("Auj.") : d.toLocaleDateString(LOCALES[S.lang], { weekday: "short" })),
      h("b", {}, d.getDate()), h("small", {}, d.toLocaleDateString(LOCALES[S.lang], { month: "short" }))));
  }
  return days;
}

PAGES.services = async (page) => {
  pageTop(page, t("Services"), { back: "adminMore" });
  const d = await get("/admin/services");
  page.append(h("div", { class: "list" }, d.items.map(s => row({
    lead: h("span", { class: "lead-ic" }, icon("grid", 20)), title: s.name,
    meta: [f("{0} min", s.duration), s.location].filter(Boolean).join(" · "),
    end: h("div", { class: "end-stack" }, s.active ? h("span", { class: "pill ok" }, f("{0} à venir", s.upcoming)) : h("span", { class: "pill" }, t("Fermé")),
      s.rating ? h("small", {}, "★ " + s.rating) : null) }))));
  page.append(h("p", { class: "muted small center" }, t("Les services se modifient dans l'application de bureau.")));
};

PAGES.adminMore = async (page) => {
  pageTop(page, t("Plus"));
  const ic = (name) => h("span", { class: "lead-ic" }, icon(name, 20));
  page.append(h("div", { class: "list" },
    row({ lead: h("span", { class: "lead-ic" }, maw3idi(22)), title: "Maw3idi", meta: t("Votre assistant"), onclick: () => go("assistant") }),
    row({ lead: ic("grid"), title: t("Services"), meta: t("Rendez-vous à venir et avis"), onclick: () => go("services") }),
    row({ lead: ic("chart"), title: t("Rapports"), meta: t("Chiffres par mois et par service"), onclick: () => go("reports") }),
    row({ lead: ic("school"), title: t("Départements"), onclick: () => go("departments") }),
    row({ lead: ic("users"), title: t("Responsables"), onclick: () => go("managers") }),
    row({ lead: ic("bell"), title: t("Annonces"), meta: t("Messages envoyés aux étudiants"), onclick: () => go("news") }),
    row({ lead: ic("shield"), title: t("Journal d'audit"), meta: t("Qui a fait quoi, et quand"), onclick: () => go("audit") }),
    row({ lead: ic("bell"), title: t("Notifications"), end: S.me.unread > 0 ? h("span", { class: "pill bad" }, S.me.unread) : null, onclick: () => go("notifications") }),
    row({ lead: ic("help"), title: t("Questions fréquentes"), onclick: () => go("faq") }),
    row({ lead: ic("user"), title: t("Mon compte"), onclick: () => go("account") })));
};

// =====================================================================
// Version 3: the desktop screens the phone did not have
// =====================================================================
function stars(n, size = 20) {
  return h("span", { class: "stars", role: "img", "aria-label": f("{0} sur 5", n) },
    [1, 2, 3, 4, 5].map(i => h("i", { class: i <= n ? "on" : "" }, icon("star", size))));
}

/** The student rates a finished appointment: 1 to 5 stars and a comment (like the desktop's rating window). */
function rateBox(a) {
  let chosen = 0;
  const words = ["", "Très déçu", "Déçu", "Correct", "Bien", "Excellent"];
  const say = h("b", { class: "rate-word" }, t("Touchez une étoile"));
  const row = h("div", { class: "rate-stars", role: "radiogroup", "aria-label": t("Note") }, [1, 2, 3, 4, 5].map(i =>
    h("button", { type: "button", role: "radio", "aria-checked": "false", "aria-label": f("{0} sur 5", i), onclick: () => {
      chosen = i;
      row.querySelectorAll("button").forEach((b, j) => { b.classList.toggle("on", j < i); b.setAttribute("aria-checked", String(j + 1 === i)); });
      row.querySelectorAll("button")[i - 1].animate([{ transform: "scale(1)" }, { transform: "scale(1.35) rotate(-8deg)" }, { transform: "scale(1)" }],
        { duration: 380, easing: "cubic-bezier(.34,1.56,.64,1)" });
      say.textContent = t(words[i]);
      send.disabled = false;
      if (navigator.vibrate) navigator.vibrate(5);
    } }, icon("star", 34))));
  const comment = h("textarea", { rows: "3", maxlength: "500", placeholder: t("Un commentaire (facultatif)") });
  const send = h("button", { class: "btn", disabled: "", onclick: async () => {
    send.disabled = true;
    try { await post("/student/rate", { id: a.id, stars: chosen, comment: comment.value }); toast(t("Merci pour votre avis !")); render(); }
    catch (e) { send.disabled = false; toast(e.message); }
  } }, t("Envoyer mon avis"));
  return h("div", { class: "card rate" }, row, say, comment, send);
}

/** Managers' "Plus": the desktop's other screens. */
PAGES.mgrMore = async (page) => {
  pageTop(page, t("Plus"));
  const ic = (name) => h("span", { class: "lead-ic" }, icon(name, 20));
  page.append(h("div", { class: "list" },
    row({ lead: h("span", { class: "lead-ic" }, maw3idi(22)), title: "Maw3idi", meta: t("Votre assistant"), onclick: () => go("assistant") }),
    row({ lead: ic("chart"), title: t("Statistiques"), meta: t("Présence, avis et motifs"), onclick: () => go("stats") }),
    row({ lead: ic("clock"), title: t("Disponibilités"), meta: t("Les créneaux des 14 prochains jours"), onclick: () => go("slots") }),
    row({ lead: ic("bell"), title: t("Annonces"), meta: t("Messages envoyés aux étudiants"), onclick: () => go("news") }),
    row({ lead: ic("help"), title: t("Questions fréquentes du service"), onclick: () => go("serviceFaq") }),
    row({ lead: ic("inbox"), title: t("Notifications"), end: S.me.unread > 0 ? h("span", { class: "pill bad" }, S.me.unread) : null, onclick: () => go("notifications") }),
    row({ lead: ic("user"), title: t("Mon compte"), onclick: () => go("account") })));
};

PAGES.stats = async (page) => {
  const d = await get("/manager/stats");
  pageTop(page, t("Statistiques"), { back: "mgrMore", sub: d.service || "" });
  if (!d.service) { page.append(empty(t("Aucun service ne vous est attribué."), "🗂️")); return; }
  page.append(h("div", { class: "stats two" },
    statBox(d.presence + "%", "Présence (8 semaines)"), statBox(d.total, "Rendez-vous (8 semaines)"),
    statBox(d.done, "Terminés"), statBox(d.absent, "Absents")));
  // weeks: stacked bars (done, absent, cancelled, other)
  const max = Math.max(1, ...d.weeks.map(w => w.done + w.absent + w.cancelled + w.other));
  page.append(h("h2", {}, t("Par semaine")));
  page.append(h("div", { class: "card" }, h("div", { class: "stack-bars", role: "img",
      "aria-label": d.weeks.map(w => w.label + " " + (w.done + w.absent + w.cancelled + w.other)).join(", ") },
    d.weeks.map(w => { const col = h("div", { class: "sb" });
      [["done", w.done], ["absent", w.absent], ["cancelled", w.cancelled], ["other", w.other]].forEach(([k, v]) => {
        if (v) { const i = h("i", { class: k }); i.style.height = (v / max * 100) + "%"; col.append(i); } });
      return h("div", { class: "sb-col" }, col, h("small", {}, w.label)); })),
    h("div", { class: "legend" }, [["done", "Terminés"], ["absent", "Absents"], ["cancelled", "Annulés"], ["other", "À venir / en attente"]]
      .map(([k, l]) => h("span", {}, h("i", { class: k }), t(l))))));
  // ratings like the desktop: average, spread per star, latest comments
  const r = d.rating;
  page.append(h("h2", {}, t("Avis des étudiants")));
  if (!r.count) page.append(empty(t("Pas encore d'avis"), "⭐"));
  else {
    page.append(h("div", { class: "card rating-sum" },
      h("div", { class: "rs-big" }, h("b", {}, r.average), stars(Math.round(r.average), 16), h("small", {}, f("{0} avis", r.count))),
      h("div", { class: "rs-bars" }, [5, 4, 3, 2, 1].map(n => { const v = r.perStar[n - 1] || 0; const i = h("i"); i.style.width = (v / r.count * 100) + "%";
        return h("div", {}, h("small", {}, n), h("span", { class: "meter" }, i), h("small", {}, v)); }))));
    if (r.latest.length) page.append(h("div", { class: "list" }, r.latest.map(x => row({ lead: stars(x.stars, 13),
      title: x.comment || t("Sans commentaire"), meta: (x.student || "") + " · " + x.when }))));
  }
  if (d.reasons.length) {
    page.append(h("h2", {}, t("Motifs les plus fréquents")));
    const top = d.reasons[0].count;
    page.append(h("div", { class: "card" }, d.reasons.map(x => { const i = h("i"); i.style.width = (x.count / top * 100) + "%";
      return h("div", { class: "reason" }, h("div", {}, h("span", {}, x.reason), h("b", {}, x.count)), h("span", { class: "meter" }, i)); })));
  }
};

PAGES.slots = async (page) => {
  const d = await get("/manager/availabilities");
  pageTop(page, t("Disponibilités"), { back: "mgrMore", sub: d.service || "" });
  if (!d.service) { page.append(empty(t("Aucun service ne vous est attribué."), "🗂️")); return; }
  if (!d.days.length) { page.append(empty(t("Aucun créneau dans les 14 prochains jours."), "🗓️")); }
  d.days.forEach(day => {
    page.append(h("h2", {}, day.day));
    page.append(h("div", { class: "list" }, day.windows.map(w => {
      const i = h("i"); i.style.width = Math.min(100, w.booked / Math.max(1, w.places) * 100) + "%";
      return row({ lead: h("div", { class: "time-box" }, h("b", {}, w.start), h("span", {}, w.end)),
        title: w.blocked ? t("Bloqué") : f("{0} / {1} places réservées", w.booked, w.places),
        below: w.blocked ? null : h("span", { class: "meter" }, i),
        end: w.blocked ? h("span", { class: "pill bad" }, t("Bloqué")) : h("span", { class: "pill" }, f("× {0}", w.capacity)) });
    })));
  });
  page.append(h("p", { class: "muted small center" }, t("Les créneaux se modifient dans l'application de bureau.")));
};

PAGES.news = async (page) => {
  const d = await get("/announcements");
  pageTop(page, t("Annonces"), { back: moreOf() || "account" });
  if (!d.items.length) { page.append(empty(t("Aucune annonce envoyée."), "📣")); return; }
  page.append(h("div", { class: "news" }, d.items.map(a => {
    const pct = a.recipients ? Math.round(a.read / a.recipients * 100) : 0;
    const i = h("i"); i.style.width = pct + "%";
    return h("article", { class: "card news-item" + (a.important ? " important" : "") },
      h("div", { class: "ni-top" }, a.important ? h("span", { class: "pill bad" }, t("Important")) : null, h("small", {}, a.when)),
      h("h3", {}, a.title), h("p", {}, a.body),
      h("div", { class: "ni-meta" }, h("small", {}, a.sender + " · " + a.audience)),
      h("div", { class: "ni-read" }, h("span", { class: "meter" }, i), h("small", {}, f("Lu par {0} / {1}", a.read, a.recipients))));
  })));
  page.append(h("p", { class: "muted small center" }, t("Les annonces s'envoient depuis l'application de bureau.")));
};

PAGES.serviceFaq = async (page) => {
  const d = await get("/manager/faq");
  pageTop(page, t("Questions fréquentes"), { back: "mgrMore", sub: d.service || "" });
  if (!d.items.length) { page.append(empty(t("Aucune question pour ce service."), "💬")); return; }
  page.append(h("div", { class: "list faq" }, d.items.map(i => h("details", {},
    h("summary", {}, h("span", {}, i.question, i.published ? null : h("span", { class: "pill", style: "margin-inline-start:8px" }, t("Brouillon"))), icon("chev", 18)),
    h("p", {}, i.answer)))));
};

PAGES.departments = async (page) => {
  pageTop(page, t("Départements"), { back: "adminMore" });
  const d = await get("/admin/departments");
  if (!d.items.length) { page.append(empty(t("Aucun département."), "🏛️")); return; }
  page.append(h("div", { class: "list" }, d.items.map(x => row({ lead: h("span", { class: "lead-ic" }, icon("school", 20)), title: x.name,
    meta: [f("{0} services", x.services), f("{0} étudiants", x.students), x.managers].filter(Boolean).join(" · "),
    end: x.active ? null : h("span", { class: "pill" }, t("Fermé")) }))));
};

PAGES.managers = async (page) => {
  pageTop(page, t("Responsables"), { back: "adminMore" });
  const d = await get("/admin/managers");
  page.append(h("div", { class: "list" }, d.items.map(m => row({ lead: h("div", { class: "avatar" }, initials(m.name)), title: m.name,
    meta: (m.service || t("Aucun service")) + " · " + m.email, end: m.active ? null : h("span", { class: "pill bad" }, t("Inactif")) }))));
};

PAGES.reports = async (page) => {
  pageTop(page, t("Rapports"), { back: "adminMore" });
  const d = await get("/admin/reports");
  page.append(h("div", { class: "stats two" }, statBox(d.total, "Rendez-vous au total"), statBox(d.confirmed, "Confirmés"),
    statBox(d.pending, "En attente"), statBox(d.cancelled, "Annulés")));
  const max = Math.max(1, ...d.months.map(m => m.count));
  page.append(h("h2", {}, t("Les 6 derniers mois")));
  page.append(h("div", { class: "card" }, h("div", { class: "bars", role: "img", "aria-label": d.months.map(m => m.label + " " + m.count).join(", ") },
    d.months.map(m => { const i = h("i"); i.style.height = Math.max(4, m.count / max * 100) + "%"; return h("div", {}, h("small", {}, m.count), i, h("small", {}, m.label)); }))));
  const top = Math.max(1, ...d.services.map(s => s.count));
  page.append(h("h2", {}, t("Par service")));
  page.append(h("div", { class: "card" }, d.services.map(x => { const i = h("i"); i.style.width = (x.count / top * 100) + "%";
    return h("div", { class: "reason" }, h("div", {}, h("span", {}, x.name), h("b", {}, x.count)), h("span", { class: "meter" }, i)); })));
};

// =====================================================================
// The desktop's ways of looking at appointments: Liste, Cartes, Calendrier, Agenda (the week), Kanban
// =====================================================================
const VIEW_KINDS = { day: ["Jour", "clock"], list: ["Liste", "list"], cards: ["Cartes", "grid"], month: ["Calendrier", "cal"],
  week: ["Agenda", "week"], board: ["Kanban", "board"] };
const getView = (key, def) => localStorage.getItem("rdv.view." + key) || def;

/** The view chooser (remembered on this phone, per screen, like the desktop). */
function viewBar(key, kinds, current) {
  const bar = h("div", { class: "viewbar", role: "tablist", "aria-label": t("Affichage") }, kinds.map(k => {
    const [label, ic] = VIEW_KINDS[k];
    return h("button", { type: "button", role: "tab", "aria-selected": String(k === current), onclick: () => {
      if (k === current) return;
      localStorage.setItem("rdv.view." + key, k);
      if (navigator.vibrate) navigator.vibrate(4);
      render();
    } }, icon(ic, 17), h("span", {}, t(label)));
  }));
  requestAnimationFrame(() => bar.querySelector('[aria-selected="true"]')?.scrollIntoView({ inline: "center", block: "nearest" }));
  return bar;
}

const sortAppts = (l) => l.slice().sort((x, y) => (x.date + x.time).localeCompare(y.date + y.time));
const STATUS_ORDER = [["PENDING", "En attente"], ["CONFIRMED", "Confirmé"], ["IN_PROGRESS", "En cours"], ["DONE", "Terminé"], ["ABSENT", "Absent"], ["CANCELLED", "Annulé"]];

/**
 * One of the views for these appointments. {@code staff}: show the student's name (managers, administrator).
 * {@code open(a)}: what a tap on an appointment does.
 */
function apptViews(kind, items, open, staff) {
  const title = (a) => staff ? a.student : a.service;
  const sub = (a) => staff ? a.service : ltr(a.ref);
  const box = h("div", { class: "view-in" });
  if (!items.length) { box.append(empty(t("Aucun rendez-vous."), "🗓️")); return box; }
  const today = isoDay(new Date());

  if (kind === "list") {
    const next = sortAppts(items.filter(a => a.date >= today)), past = sortAppts(items.filter(a => a.date < today)).reverse();
    const part = (label, l) => l.length ? [h("h2", {}, t(label) + " · " + l.length), h("div", { class: "list" }, l.map(a => row({
      lead: timeBox(a), title: title(a), meta: a.day + " · " + sub(a), end: pill(a.status, a.statusLabel), onclick: () => open(a) })))] : [];
    box.append(...part("À venir", next), ...part("Passés", past));
  }

  if (kind === "cards") {
    const next = sortAppts(items.filter(a => a.date >= today)), past = sortAppts(items.filter(a => a.date < today)).reverse();
    const cards = (l) => cascade(h("div", { class: "acards" }, l.slice(0, 40).map(a => h("button", { class: "acard s-" + a.status, onclick: () => open(a) },
      h("div", { class: "ac-top" }, h("b", {}, a.time), pill(a.status, a.statusLabel)),
      h("small", { class: "ac-day" }, a.day),
      h("div", { class: "ac-title" }, title(a)), h("small", {}, sub(a)),
      a.reason ? h("p", {}, a.reason) : null))), 30);
    if (next.length) box.append(h("h2", {}, t("À venir")), cards(next));
    if (past.length) box.append(h("h2", {}, t("Passés")), cards(past));
  }

  if (kind === "month") {
    const byDay = {};
    items.forEach(a => (byDay[a.date] = byDay[a.date] || []).push(a));
    const near = sortAppts(items.filter(a => a.date >= today))[0];
    let shown = new Date((near ? near.date : today) + "T12:00"); shown = new Date(shown.getFullYear(), shown.getMonth(), 1);
    let picked = near ? near.date : today;
    const cal = h("div", { class: "cal card" }), dayList = h("div");
    const drawDay = () => {
      const l = sortAppts(byDay[picked] || []);
      dayList.replaceChildren(h("h2", {}, new Date(picked + "T12:00").toLocaleDateString(LOCALES[S.lang], { weekday: "long", day: "numeric", month: "long" })),
        l.length ? cascade(h("div", { class: "list" }, l.map(a => row({ lead: timeBox(a), title: title(a), meta: sub(a),
          end: pill(a.status, a.statusLabel), onclick: () => open(a) }))), 30) : empty(t("Aucun rendez-vous ce jour-là."), "☕"));
    };
    const draw = (dir) => {
      const y = shown.getFullYear(), m = shown.getMonth();
      const rtl = document.documentElement.dir === "rtl";
      const label = shown.toLocaleDateString(LOCALES[S.lang], { month: "long", year: "numeric" });
      const head = h("div", { class: "cal-head" },
        h("button", { class: "icon-btn", "aria-label": t("Mois précédent"), onclick: () => { shown = new Date(y, m - 1, 1); draw(-1); } }, h("span", { class: rtl ? "" : "flip" }, icon("chev", 20))),
        h("b", {}, label),
        h("button", { class: "icon-btn", "aria-label": t("Mois suivant"), onclick: () => { shown = new Date(y, m + 1, 1); draw(1); } }, h("span", { class: rtl ? "flip" : "" }, icon("chev", 20))));
      const names = []; for (let i = 0; i < 7; i++) names.push(h("small", {}, new Date(2024, 0, 1 + i).toLocaleDateString(LOCALES[S.lang], { weekday: "narrow" })));
      const grid = h("div", { class: "cal-grid" });
      for (let i = 0; i < (new Date(y, m, 1).getDay() + 6) % 7; i++) grid.append(h("span"));
      for (let d = 1; d <= new Date(y, m + 1, 0).getDate(); d++) {
        const iso = isoDay(new Date(y, m, d));
        const l = byDay[iso] || [];
        const btn = h("button", { type: "button", class: "cd open" + (iso === today ? " today" : ""), "aria-pressed": String(iso === picked),
          "aria-label": d + (l.length ? " · " + f("{0} rendez-vous", l.length) : ""), onclick: () => {
            picked = iso; grid.querySelectorAll(".cd").forEach(x => x.setAttribute("aria-pressed", String(x === btn)));
            if (!reduceMotion()) btn.animate([{ transform: "scale(.75)" }, { transform: "scale(1.1)" }, { transform: "scale(1)" }], { duration: 340, easing: "cubic-bezier(.34,1.56,.64,1)" });
            drawDay();
          } }, String(d), l.length ? h("span", { class: "cd-dots" }, l.slice(0, 3).map(a => h("i", { class: "s-" + a.status }))) : null);
        grid.append(btn);
      }
      const body = h("div", { class: "cal-body" }, h("div", { class: "cal-names" }, names), grid);
      cal.replaceChildren(head, body);
      if (dir && !reduceMotion()) body.animate([{ opacity: 0, transform: `translateX(${(rtl ? -1 : 1) * dir * 40}px)` }, { opacity: 1, transform: "none" }], { duration: 320, easing: "cubic-bezier(.32,.72,0,1)" });
    };
    draw(0); drawDay();
    box.append(cal, dayList);
  }

  if (kind === "week") {
    let start = new Date(); start.setDate(start.getDate() - (start.getDay() + 6) % 7); start.setHours(12, 0, 0, 0);
    const head = h("div", { class: "cal-head week-head" }), grid = h("div", { class: "wk card" });
    const H0 = 8, H1 = 18, PX = 46;
    const draw = (dir) => {
      const rtl = document.documentElement.dir === "rtl";
      const end = new Date(start); end.setDate(end.getDate() + 6);
      const fmt = (d) => d.toLocaleDateString(LOCALES[S.lang], { day: "numeric", month: "short" });
      head.replaceChildren(
        h("button", { class: "icon-btn", "aria-label": t("Semaine précédente"), onclick: () => { start.setDate(start.getDate() - 7); draw(-1); } }, h("span", { class: rtl ? "" : "flip" }, icon("chev", 20))),
        h("b", {}, fmt(start) + " – " + fmt(end)),
        h("button", { class: "icon-btn", "aria-label": t("Semaine suivante"), onclick: () => { start.setDate(start.getDate() + 7); draw(1); } }, h("span", { class: rtl ? "flip" : "" }, icon("chev", 20))));
      const hours = h("div", { class: "wk-hours" }, h("span", { class: "wk-corner" }));
      for (let x = H0; x < H1; x++) hours.append(h("small", { style: `height:${PX}px` }, String(x).padStart(2, "0") + ":00"));
      const cols = [];
      for (let i = 0; i < 7; i++) {
        const d = new Date(start); d.setDate(d.getDate() + i);
        const iso = isoDay(d);
        const col = h("div", { class: "wk-col" + (iso === today ? " today" : "") },
          h("div", { class: "wk-day" }, h("small", {}, d.toLocaleDateString(LOCALES[S.lang], { weekday: "narrow" })), h("b", {}, d.getDate())));
        const lane = h("div", { class: "wk-lane", style: `height:${(H1 - H0) * PX}px` });
        items.filter(a => a.date === iso).forEach(a => {
          const [hh, mm] = a.time.split(":").map(Number);
          const top = Math.max(0, ((hh + mm / 60) - H0) * PX), height = Math.max(22, (a.duration || 30) / 60 * PX - 2);
          lane.append(h("button", { class: "wk-ev s-" + a.status, style: `top:${top}px;height:${height}px`, "aria-label": a.day + " " + a.time + " " + title(a),
            onclick: () => open(a) }, h("b", {}, a.time), h("small", {}, title(a))));
        });
        col.append(lane);
        cols.push(col);
      }
      grid.replaceChildren(hours, ...cols);
      if (dir && !reduceMotion()) grid.animate([{ opacity: 0, transform: `translateX(${(rtl ? -1 : 1) * dir * 40}px)` }, { opacity: 1, transform: "none" }], { duration: 320, easing: "cubic-bezier(.32,.72,0,1)" });
    };
    draw(0);
    box.append(head, grid);
  }

  if (kind === "board") {
    const board = h("div", { class: "board" }, STATUS_ORDER.map(([st, label]) => {
      const l = sortAppts(items.filter(a => a.status === st));
      if (st === "IN_PROGRESS" && !l.length) return null;
      return h("section", { class: "bcol s-" + st }, h("header", {}, h("i"), h("b", {}, t(label)), h("span", { class: "pill" }, l.length)),
        l.length ? cascade(h("div", { class: "bcards" }, l.slice(-30).map(a => h("button", { class: "bcard", onclick: () => open(a) },
          h("b", {}, title(a)), h("small", {}, a.day + " · " + a.time), staff ? h("small", {}, a.service) : null))), 25)
          : h("p", { class: "muted small" }, t("Aucun")));
    }));
    box.append(board);
  }
  return box;
}

function adminApptSheet(a) {
  openSheet(h("h3", {}, a.student), h("p", {}, pill(a.status, a.statusLabel)),
    summary([["Service", a.service], ["Référence", ltr(a.ref)], ["Date", a.day], ["Heure", a.time + " – " + a.end], ["Motif", a.reason]]),
    h("button", { class: "btn plain", onclick: closeSheet }, t("Fermer")));
}

// =====================================================================
// Start
// =====================================================================
(async function start() {
  try {
    await loadLanguage(S.lang);
  } catch (e) {
    document.getElementById("app").replaceChildren(h("main", { class: "login" }, h("h1", {}, "RDV USTO"),
      h("p", { class: "error-text" }, e.message)));
    return;
  }
  try {
    S.me = await get("/me");                // the language chosen on this phone stays (it is sent with every request)
  } catch (e) { S.me = null; }
  applyLook();
  render();
})();

// Installed on the phone (online, over HTTPS): the service worker keeps the app's files for a quick start.
if ("serviceWorker" in navigator && (location.protocol === "https:" || location.hostname === "localhost" || location.hostname === "127.0.0.1")) {
  window.addEventListener("load", () => navigator.serviceWorker.register("/sw.js").catch(() => {}));
}
