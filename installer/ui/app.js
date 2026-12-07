// Forza Optimizer installer window. Talks to the Go side through window.forza_<name>(...) (WebView2 binding) or,
// when opened in a browser for development, through POST /api/<name>.
"use strict";

const api = new Proxy({}, {
  get: (_, name) => async (...args) => {
    const bound = window["forza_" + name];
    if (bound) return bound(...args);
    const response = await fetch("/api/" + name, { method: "POST", body: JSON.stringify(args) });
    const reply = await response.json();
    if (reply.error) throw new Error(reply.error);
    return reply.result;
  }
});

const ui = {
  state: null,
  page: "home",
  selected: new Set(),   // game folders chosen on the home page
  config: null,          // mod settings being edited
  configDirty: false,
  operation: null,       // running install/uninstall
  pollTimer: 0
};

const $ = (sel, root) => (root || document).querySelector(sel);
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);

function t(key, params) {
  const lang = (ui.state && ui.state.language) || "en";
  let text = (I18N[lang] && I18N[lang][key]) || I18N.en[key] || key;
  if (params) for (const k in params) text = text.split("{" + k + "}").join(params[k]);
  return text;
}

function fillIcons(root) {
  (root || document).querySelectorAll("[data-icon]").forEach((el) => { el.innerHTML = icon(el.dataset.icon); });
}

function applyStatic() {
  document.documentElement.lang = ui.state.language;
  document.querySelectorAll("[data-i18n]").forEach((el) => { el.textContent = t(el.dataset.i18n); });
  document.documentElement.dataset.theme = ui.state.theme;
  const running = ui.state.launcherRunning;
  $("#mc-state").textContent = running ? t("status.launcher") : t("status.idle");
  $("#mc-dot").classList.toggle("on", !!running);
  $("#panorama").classList.toggle("hidden", !ui.state.panorama || ui.page !== "home");
}

function toast(text, isError) {
  const el = $("#toast");
  el.textContent = text;
  el.classList.toggle("error", !!isError);
  el.classList.add("show");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => el.classList.remove("show"), isError ? 6000 : 2600);
}

async function guarded(action) {
  try {
    return await action();
  } catch (e) {
    toast(e && e.message ? e.message : String(e), true);
    return undefined;
  }
}

// ---------------------------------------------------------------------------------------------------------------
// Modes (cards): "standalone" — own launcher profile; "fabric" — the Fabric mod. Folders: every game folder found,
// each with a checkbox. Installing puts every chosen mode into every chosen folder.

function initialSelection() {
  ui.selected = new Set(ui.state.targets.map((tg) => tg.dir));
  // the mode already used in the found folders is preselected; standalone if there is none
  const fabricUsed = ui.state.targets.some((x) => x.fabric);
  const standaloneUsed = ui.state.targets.some((x) => x.installed);
  ui.modes = new Set(fabricUsed && !standaloneUsed ? ["fabric"] : fabricUsed ? ["standalone", "fabric"] : ["standalone"]);
}

function selectedTargets() {
  return ui.state.targets.filter((tg) => ui.selected.has(tg.dir));
}

/** A folder has Forza Optimizer in either form. */
function hasMod(x) {
  return !!(x.installed || x.fabric);
}

/** State of a mode in a folder: "current", "older" or "", and the version. */
function modeState(x, mode) {
  return mode === "fabric" ? [x.fabric, x.fabricVersion] : [x.installed, x.version];
}

function toggleMode(mode) {
  ui.modes.has(mode) ? ui.modes.delete(mode) : ui.modes.add(mode);
  renderHome();
}

// ---------------------------------------------------------------------------------------------------------------
// Home

function modeCard(mode, iconName, chips) {
  const list = selectedTargets().length ? selectedTargets() : ui.state.targets;
  const selected = ui.modes.has(mode);
  const states = list.map((x) => [x, ...modeState(x, mode)]).filter(([, st]) => st);
  const older = states.find(([, st]) => st === "older");
  // the badge says which folder holds which version (one launcher can use several game folders)
  const details = states.map(([x, , v]) => x.dir + ": " + (v || "?")).join("\n");
  const badge = older ? `<span class="badge old" title="${esc(details)}">${esc(older[2]
        ? t("home.updateFrom", { from: older[2], to: ui.state.modVersion }) : t("home.olderInstalled"))}</span>`
    : states.length ? `<span class="badge" title="${esc(details)}">${icon("check")}${esc(t("home.installed"))} ${esc(ui.state.modVersion)}</span>` : "";
  let foot;
  if (mode === "fabric") {
    const loader = list.map((x) => x.fabricLoader).find((l) => l);
    foot = loader ? t("home.fabric.loaderFound", { id: loader }) : t("home.fabric.loaderMissing", { id: ui.state.fabricProfile });
  } else {
    foot = t("home.standalone.foot", { profile: ui.state.profileName, id: ui.state.profileId });
  }
  return `<button class="card ${selected ? "selected" : ""}" data-mode="${mode}">
      <span class="check">${icon("check")}</span>
      <div class="card-icon">${icon(iconName)}</div>
      <h3>${esc(t("home." + mode + ".title"))}</h3>
      <p>${esc(t("home." + mode + ".desc"))}</p>
      <div class="chips">${chips.map((c, i) => `<span class="chip">${icon(c)}${esc(t("home." + mode + ".c" + (i + 1)))}</span>`).join("")}</div>
      <div class="card-foot">${badge}<span class="where" title="${esc(foot)}">${esc(foot)}</span></div>
    </button>`;
}

function renderHome() {
  const s = ui.state;
  const chosen = selectedTargets();
  const modes = [...ui.modes];
  const states = chosen.flatMap((x) => modes.map((m) => modeState(x, m)[0]));
  const buttonText = states.includes("older") ? t("home.update")
    : states.length && states.every((st) => st === "current") ? t("home.reinstall") : t("home.install");
  const conflicts = ui.modes.has("fabric") ? [...new Set(chosen.flatMap((x) => x.conflicts || []))] : [];
  let hint = "", warn = false;
  if (s.launcherRunning) { hint = t("home.launcherOpen"); warn = true; }
  else if (chosen.length === 0) hint = t("home.selectFolder");
  else if (modes.length === 0) hint = t("home.selectFirst");
  else hint = chosen.map((x) => x.dir).join("  ·  ");
  $("#page-home").innerHTML = `
    <h1>${esc(t("home.welcome"))} <span class="accent">Forza Optimizer</span></h1>
    <p class="lead">${esc(t("home.subtitle", { mc: s.minecraft }))}</p>
    ${updateBanner()}
    <h2>${esc(t("home.how"))}</h2>
    <div class="cards">
      ${modeCard("standalone", "monitor", ["bolt", "shield", "cube"])}
      ${modeCard("fabric", "ticket", ["cube", "layers", "rocket"])}
    </div>
    ${conflicts.length ? `<div class="info warn-box">${icon("info")}<div><b>${esc(t("home.conflicts.title"))}</b><div>${esc(t("home.conflicts.text", { mods: conflicts.join(", ") }))}</div></div></div>` : ""}
    <h2 class="small">${esc(t("home.where"))}</h2>
    <div class="others">${s.targets.length ? s.targets.map((tg) =>
      `<button class="row-check ${ui.selected.has(tg.dir) ? "on" : ""}" data-dir="${esc(tg.dir)}"><span class="box">${icon("check")}</span><span class="path">${esc(tg.dir)}</span>
       <span class="row-tag">${esc(tg.launchers.map((l) => t("launcher." + l)).join(", "))}</span></button>`).join("")
      : `<div class="muted">${esc(t("home.noFolders"))}</div>`}</div>
    <div class="info">${icon("info")}<div><b>${esc(t("home.help.title"))}</b><div>${esc(t("home.help.text"))}</div></div></div>
    <div class="footer">
      <div class="hint ${warn ? "warn" : ""}">${esc(hint)}</div>
      <button class="btn" id="install" ${chosen.length === 0 || modes.length === 0 || s.launcherRunning || s.busy ? "disabled" : ""}>${esc(buttonText)} ${icon("arrow")}</button>
    </div>`;
  $("#page-home").querySelectorAll("[data-mode]").forEach((el) => el.addEventListener("click", () => toggleMode(el.dataset.mode)));
  $("#page-home").querySelectorAll("[data-dir]").forEach((el) => el.addEventListener("click", () => {
    ui.selected.has(el.dataset.dir) ? ui.selected.delete(el.dataset.dir) : ui.selected.add(el.dataset.dir);
    renderHome();
  }));
  $("#install").addEventListener("click", startInstall);
  const update = $("#update");
  if (update) update.addEventListener("click", startUpdate);
  const notes = $("#update-notes");
  if (notes) notes.addEventListener("click", () => guarded(() => api.openLink("release")));
}

/** The "new version" box: shown when the update check found a newer release on GitHub. */
function updateBanner() {
  const s = ui.state, u = s.update;
  if (!u || u.status !== "available") return "";
  return `<div class="info update-box">${icon("download")}<div><b>${esc(t("upd.title", { v: u.latest }))}</b>
      <div>${esc(t("upd.text", { cur: s.modVersion }))}</div></div>
      <div class="update-actions"><button class="btn secondary" id="update-notes">${esc(t("upd.notes"))}</button>
      <button class="btn" id="update" ${s.launcherRunning || s.busy ? "disabled" : ""}>${esc(t("upd.button"))}</button></div></div>`;
}

// ---------------------------------------------------------------------------------------------------------------
// Install / uninstall progress

function showOverlay(html) {
  const overlay = $("#overlay");
  overlay.innerHTML = html;
  overlay.classList.add("show");
}

function hideOverlay() {
  $("#overlay").classList.remove("show");
  document.body.classList.remove("busy");
}

async function startInstall() {
  const dirs = selectedTargets().map((x) => x.dir);
  const modes = [...ui.modes];
  await runOperation("install", () => api.install({ dirs, modes, config: ui.config }), dirs.length, modes);
}

async function startUpdate() {
  // every folder with the mod gets the update in the modes it already uses
  const steps = ui.state.targets.filter(hasMod)
    .reduce((n, x) => n + 2 + (x.installed ? 3 : 0) + (x.fabric ? 2 : 0), 1);
  await runOperation("update", () => api.update(), 1, [], steps);
}

async function startUninstall(dirs) {
  await runOperation("uninstall", () => api.uninstall(dirs), dirs.length);
}

async function runOperation(op, start, folders, modes, steps) {
  showPage("home");
  const perFolder = op !== "install" ? 1 : 2 + (modes.includes("standalone") ? 3 : 0) + (modes.includes("fabric") ? 2 : 0);
  ui.operation = { op, folders, modes: modes || [], stepsDone: 0, totalSteps: steps || perFolder * folders };
  document.body.classList.add("busy"); // the menu waits until the operation has finished
  showOverlay(`
    <div class="progress-head"><div class="spinner"></div><h1 style="margin:0;font-size:30px">${esc(t({ install: "progress.installing", update: "progress.updating" }[op] || "progress.removing"))}</h1></div>
    <div class="bar"><i id="bar"></i></div>
    <div class="step-text" id="step-text"></div>
    <div class="log" id="log"></div>`);
  const ok = await guarded(async () => { await start(); return true; });
  if (!ok) { hideOverlay(); ui.operation = null; return; }
  pollEvents();
}

async function pollEvents() {
  const events = await guarded(() => api.poll());
  if (events) for (const e of events) handleEvent(e);
  if (ui.operation) setTimeout(pollEvents, 150);
}

function logLine(text) {
  const log = $("#log");
  if (!log) return;
  const atBottom = log.scrollHeight - log.scrollTop - log.clientHeight < 30;
  log.textContent += text + "\n";
  if (atBottom) log.scrollTop = log.scrollHeight;
}

function handleEvent(e) {
  const op = ui.operation;
  if (!op) return;
  if (e.type === "step") {
    op.stepsDone++;
    $("#step-text").textContent = e.text + "…";
    $("#bar").style.width = Math.min(100, (op.stepsDone - 0.5) / op.totalSteps * 100) + "%";
    logLine("▸ " + e.text);
  } else if (e.type === "log") {
    if (op.op === "uninstall") { op.stepsDone++; $("#bar").style.width = Math.min(100, op.stepsDone / op.totalSteps * 100) + "%"; }
    logLine("   " + e.text);
  } else if (e.type === "progress") {
    const pct = e.total > 0 ? Math.floor(e.done * 100 / e.total) : 0;
    $("#step-text").textContent = e.label + " — " + pct + "% (" + (e.done / 1048576).toFixed(1) + " / " + (e.total / 1048576).toFixed(1) + " MB)";
  } else if (e.type === "done") {
    ui.operation = null;
    finishOperation(op, e);
  }
}

async function finishOperation(op, e) {
  document.body.classList.remove("busy");
  $("#bar").style.width = "100%";
  const head = document.querySelector(".progress-head");
  const r = e.result || {};
  const title = !e.ok ? t("progress.failed")
    : op.op === "install" ? t("progress.done") : op.op === "update" ? t("progress.updated", { v: r.updated }) : t("progress.removed");
  head.innerHTML = `<div class="result-icon ${e.ok ? "" : "fail"}">${icon(e.ok ? "check" : "close")}</div><h1 style="margin:0;font-size:30px">${esc(title)}</h1>`;
  const next = [];
  if (!e.ok) {
    $("#step-text").textContent = e.error;
  } else if (op.op === "install") {
    $("#step-text").textContent = "";
    const s = ui.state;
    if (r.shortcut) next.push(`<div>${esc(t("progress.next.shortcut"))}</div>`);
    if (op.modes.includes("standalone")) {
      if (r.profileAdded) next.push(`<div>${esc(t("progress.next.official", { profile: s.profileName }))}</div>`);
      next.push(`<div>${esc(t("progress.next.legacy", { id: s.profileId }))}</div>`);
      if (r.legacyMissingJar && r.legacyMissingJar.length) next.push(`<div class="warn">${esc(t("progress.next.legacyMissing", { mc: s.minecraft }))}</div>`);
    }
    if (op.modes.includes("fabric")) {
      next.push(`<div>${esc(t("progress.next.fabric", { profile: s.fabricName, id: r.fabricLoader || s.fabricProfile }))}</div>`);
      if (r.conflicts && r.conflicts.length) next.push(`<div class="warn">${esc(t("home.conflicts.text", { mods: r.conflicts.join(", ") }))}</div>`);
    }
  } else if (op.op === "update") {
    $("#step-text").textContent = r.updatedFolders > 0 ? t("progress.updatedText", { v: r.updated, n: r.updatedFolders })
      : t("progress.updatedNone", { v: r.updated });
    if (r.conflicts && r.conflicts.length) next.push(`<div class="warn">${esc(t("home.conflicts.text", { mods: r.conflicts.join(", ") }))}</div>`);
  } else {
    $("#step-text").textContent = t("progress.removedText");
  }
  const overlay = $("#overlay");
  overlay.insertAdjacentHTML("beforeend", `<div class="next">${next.join("")}</div>
    <div class="footer"><span></span><button class="btn" id="overlay-close">${esc(t(e.ok ? "progress.close" : "progress.back"))}</button></div>`);
  $("#overlay-close").addEventListener("click", () => { hideOverlay(); });
  await refreshState();
  if (e.ok && op.op === "install") ui.configDirty = false;
}

// ---------------------------------------------------------------------------------------------------------------
// Optimization

const PRESET_ICONS = { off: "power", safe: "shield", balanced: "layers", aggressive: "rocket" };

function presetMatches(cfg) {
  return ui.state.features.every((f) => cfg.features[f.id] === includedIn(f, cfg.preset));
}

function includedIn(f, preset) {
  return !f.experimental && preset !== "off" && ui.state.presets.indexOf(preset) >= ui.state.presets.indexOf(f.minimum);
}

function renderOptimization() {
  const s = ui.state, cfg = ui.config;
  const custom = !presetMatches(cfg);
  const installedSel = s.targets.filter(hasMod); // the settings go to every folder with the mod
  $("#page-optimization").innerHTML = `
    <h1>${esc(t("opt.title"))}</h1>
    <p class="lead">${esc(t("opt.subtitle"))}</p>
    <h2>${esc(t("opt.strength"))}${custom ? ` <span class="tag" style="vertical-align:middle;margin-left:8px">${esc(t("opt.custom"))}</span>` : ""}</h2>
    <div class="presets">${s.presets.map((p) => `<button class="preset ${cfg.preset === p ? "selected" : ""}" data-preset="${p}">
        ${icon(PRESET_ICONS[p])}<b>${esc(t("preset." + p))}</b><span>${esc(t("preset." + p + ".d"))}</span></button>`).join("")}</div>
    <h2>${esc(t("opt.features"))}</h2>
    <div class="features">${s.features.map((f) => `<button class="feature ${cfg.features[f.id] ? "on" : ""}" data-feature="${f.id}" title="${esc(t("f." + f.id + ".d"))}">
        <div class="text"><b>${esc(t("f." + f.id + ".t"))}${f.id === "lod" ? warnIcon() : ""}</b><div class="desc">${esc(t("f." + f.id + ".d"))}</div>
        ${f.visual || !f.live ? `<div class="tags">${f.visual ? `<span class="tag">${esc(t("opt.visualTag"))}</span>` : ""}${!f.live ? `<span class="tag">${esc(t("opt.restartTag"))}</span>` : ""}</div>` : ""}</div>
        <span class="toggle"></span></button>`).join("")}</div>
    <h2>${esc(t("opt.lod"))}${warnIcon()}</h2>
    <div class="setting"><div><span class="d">${esc(t("opt.lod.d"))}</span></div>
      <div class="segmented">${s.lodDistances.map((d) => `<button class="${cfg.lodDistance === d ? "selected" : ""}" data-lod="${d}">${esc(t("opt.chunks", { n: d }))}</button>`).join("")}</div></div>
    <div class="sticky-footer"><span class="hint muted" style="font-size:14px">${esc(installedSel.length ? installedSel.map((x) => x.dir).join("  ·  ") : t("opt.savedWhenInstalled"))}</span>
      <button class="btn" id="save-config" ${installedSel.length ? "" : "disabled"}>${esc(t("opt.save"))}</button></div>`;
  const page = $("#page-optimization");
  page.querySelectorAll("[data-preset]").forEach((el) => el.addEventListener("click", () => {
    cfg.preset = el.dataset.preset;
    s.features.forEach((f) => { cfg.features[f.id] = includedIn(f, cfg.preset); });
    ui.configDirty = true;
    keepScroll(page, renderOptimization);
  }));
  page.querySelectorAll("[data-feature]").forEach((el) => el.addEventListener("click", () => {
    cfg.features[el.dataset.feature] = !cfg.features[el.dataset.feature];
    ui.configDirty = true;
    keepScroll(page, renderOptimization);
  }));
  page.querySelectorAll("[data-lod]").forEach((el) => el.addEventListener("click", () => {
    cfg.lodDistance = Number(el.dataset.lod);
    ui.configDirty = true;
    keepScroll(page, renderOptimization);
  }));
  $("#save-config").addEventListener("click", async () => {
    const dirs = ui.state.targets.filter(hasMod).map((x) => x.dir);
    if (await guarded(async () => { await api.saveConfig(dirs, cfg); return true; })) {
      ui.configDirty = false;
      toast(t("opt.saved"));
    }
  });
}

/** "!" with a hint that the distant terrain (LOD) changes how the world looks. */
function warnIcon() {
  return `<span class="warn-icon" tabindex="0" data-tip="${esc(t("opt.lodWarn"))}">!</span>`;
}

function keepScroll(page, render) {
  const top = page.scrollTop;
  render();
  page.scrollTop = top;
}

async function loadConfig() {
  const installed = ui.state.targets.find((x) => x.installed === "current" || x.fabric === "current") || ui.state.targets.find(hasMod) || ui.state.targets[0];
  ui.config = installed ? await guarded(() => api.loadConfig(installed.dir)) : null;
  if (!ui.config) {
    ui.config = { preset: "aggressive", lodDistance: 64, features: {} };
    ui.state.features.forEach((f) => { ui.config.features[f.id] = includedIn(f, "aggressive"); });
  }
}

// ---------------------------------------------------------------------------------------------------------------
// Appearance

const THEME_COLORS = { mono: "#ffffff", purple: "#a855f7", green: "#22c55e", orange: "#fb923c", red: "#f43f5e" };

function renderVisual() {
  const s = ui.state;
  $("#page-visual").innerHTML = `
    <h1>${esc(t("vis.title"))}</h1>
    <p class="lead">${esc(t("vis.subtitle"))}</p>
    <h2>${esc(t("vis.theme"))}</h2>
    <div class="themes">${s.themes.map((th) => `<button class="theme ${s.theme === th ? "selected" : ""}" data-theme-pick="${th}" style="--tc:${THEME_COLORS[th]}">
        <div class="preview"><i class="p-side"></i><i class="p-l1"></i><i class="p-l2"></i><i class="p-card"></i><i class="p-btn"></i></div>
        <b>${esc(t("theme." + th))}<span class="check">${icon("check")}</span></b></button>`).join("")}</div>
    <button class="setting ${s.panorama ? "on" : ""}" id="panorama-toggle" style="width:100%;text-align:left;margin-top:26px">
      <div><b>${esc(t("vis.panorama"))}</b><span class="d">${esc(t("vis.panorama.d"))}</span></div><span class="toggle"></span></button>`;
  $("#page-visual").querySelectorAll("[data-theme-pick]").forEach((el) => el.addEventListener("click", () => setPrefs({ theme: el.dataset.themePick })));
  $("#panorama-toggle").addEventListener("click", () => setPrefs({ panorama: !s.panorama }));
}

// Theme and language are applied right away; the Go side only stores them (and resolves "auto").
async function setPrefs(update) {
  const s = ui.state;
  if (update.theme) s.theme = update.theme;
  if (update.panorama !== undefined) s.panorama = update.panorama;
  if (update.offline !== undefined) s.offline = update.offline;
  if (update.language) {
    s.languageSetting = update.language;
    if (update.language !== "auto") s.language = update.language;
  }
  rerender();
  const result = await guarded(() => api.setPrefs(update));
  if (result && (result.language !== s.language || result.languageSetting !== s.languageSetting)) {
    s.language = result.language;
    s.languageSetting = result.languageSetting;
    rerender();
  }
}

function rerender() {
  const page = document.querySelector(".page.active");
  keepScroll(page, renderAll);
}

// ---------------------------------------------------------------------------------------------------------------
// Settings

const LANGS = [["auto", null], ["en", "English"], ["uk", "Українська"], ["ru", "Русский"]];

function renderSettings() {
  const s = ui.state;
  const installedSel = s.targets.filter(hasMod);
  $("#page-settings").innerHTML = `
    <h1>${esc(t("set.title"))}</h1>
    <p class="lead">${esc(t("set.subtitle"))}</p>
    <h2>${esc(t("set.language"))}</h2>
    <div class="langs">${LANGS.map(([code, name]) => `<button class="lang ${s.languageSetting === code ? "selected" : ""}" data-lang="${code}">
        <b>${esc(name || t("set.lang.auto"))}</b><span>${esc(code === "auto" ? t("set.lang.auto.d") : code.toUpperCase())}</span></button>`).join("")}</div>
    <h2>${esc(t("set.folders"))}</h2>
    <p class="muted" style="margin:-8px 0 14px">${esc(t("set.folders.d"))}</p>
    <div class="folders">${s.targets.map((tg) => `<div class="folder">${icon("folder")}<div class="ftext"><div title="${esc(tg.dir)}">${esc(tg.dir)}</div>
        <span>${esc(tg.launchers.map((l) => t("launcher." + l)).join(", "))}${folderStatus(tg)}</span></div>
        <button class="link-btn" data-open="${esc(tg.dir)}">${icon("folder")}${esc(t("set.open"))}</button>
        ${tg.custom ? `<button class="link-btn" data-forget="${esc(tg.dir)}">${icon("trash")}${esc(t("set.remove"))}</button>` : ""}</div>`).join("")}
      <div><button class="btn secondary" id="add-folder">${icon("plus")}${esc(t("set.addFolder"))}</button></div></div>
    <h2>${esc(t("set.installation"))}</h2>
    <button class="setting ${s.offline ? "" : "on"}" id="download-toggle" style="width:100%;text-align:left">
      <div><b>${esc(t("set.download"))}</b><span class="d">${esc(t("set.download.d", { mc: s.minecraft }))}</span></div><span class="toggle"></span></button>
    <h2>${esc(t("set.uninstall"))}</h2>
    <div class="setting danger-zone"><div><b>${esc(t("set.uninstall"))}</b><span class="d">${esc(installedSel.length ? t("set.uninstall.d") : t("set.nothingInstalled"))}</span></div>
      <button class="btn danger" id="uninstall" ${installedSel.length && !s.launcherRunning ? "" : "disabled"}>${icon("trash")}${esc(t("set.uninstallBtn"))}</button></div>`;
  const page = $("#page-settings");
  page.querySelectorAll("[data-lang]").forEach((el) => el.addEventListener("click", () => setPrefs({ language: el.dataset.lang })));
  page.querySelectorAll("[data-open]").forEach((el) => el.addEventListener("click", () => guarded(() => api.openFolder(el.dataset.open))));
  page.querySelectorAll("[data-forget]").forEach((el) => el.addEventListener("click", async () => {
    const state = await guarded(() => api.removeFolder(el.dataset.forget));
    if (state) { ui.selected.delete(el.dataset.forget); ui.state = state; renderAll(); }
  }));
  $("#add-folder").addEventListener("click", async () => {
    const before = new Set(ui.state.targets.map((x) => x.dir));
    const state = await guarded(() => api.addFolder(t("set.pickTitle")));
    if (state) {
      state.targets.filter((x) => !before.has(x.dir)).forEach((x) => ui.selected.add(x.dir));
      ui.state = state;
      renderAll();
    }
  });
  $("#download-toggle").addEventListener("click", () => setPrefs({ offline: !s.offline }));
  $("#uninstall").addEventListener("click", () => {
    const dirs = installedSel.map((x) => x.dir);
    confirmDialog(t("set.confirm", { n: dirs.length }), t("set.confirmYes"), () => startUninstall(dirs));
  });
}

/** " · Standalone 0.8.0 · Fabric 0.8.0" for a folder in the settings list. */
function folderStatus(tg) {
  const parts = [];
  for (const mode of ["standalone", "fabric"]) {
    const [st, v] = modeState(tg, mode);
    if (!st) continue;
    const label = t("home." + mode + ".title");
    parts.push(st === "current" ? label + " " + v : label + ": " + (v ? t("home.updateFrom", { from: v, to: ui.state.modVersion }) : t("home.olderInstalled")));
  }
  return parts.length ? " · " + esc(parts.join(" · ")) : "";
}

function confirmDialog(text, yes, onYes) {
  const d = document.createElement("div");
  d.className = "dialog";
  d.innerHTML = `<div class="box"><p>${esc(text)}</p><div class="actions"><button class="btn secondary" data-no>${esc(t("set.cancel"))}</button>
    <button class="btn danger" data-yes>${esc(yes)}</button></div></div>`;
  $("#content").appendChild(d);
  d.querySelector("[data-no]").addEventListener("click", () => d.remove());
  d.querySelector("[data-yes]").addEventListener("click", () => { d.remove(); onYes(); });
}

// ---------------------------------------------------------------------------------------------------------------
// About

function renderAbout() {
  const s = ui.state;
  $("#page-about").innerHTML = `
    <h1>${esc(t("about.title"))}</h1>
    <div class="about"><div class="logo">${document.querySelector(".brand .logo").innerHTML}</div>
      <div><div style="font-size:30px;font-weight:700">Forza Optimizer</div>
        <div class="muted" style="margin-top:6px">${esc(t("about.version", { v: s.version, m: s.modVersion, mc: s.minecraft }))}</div>
        <div class="muted update-line">${esc(updateLine(s.update))} <button class="link-btn" id="open-releases">${esc(t("upd.releases"))}</button></div>
        <p>${esc(t("about.text"))}</p>
        <div class="chips" style="justify-content:flex-start"><span class="chip">${icon("bolt")}${esc(t("about.h1"))}</span><span class="chip">${icon("layers")}${esc(t("about.h2"))}</span><span class="chip">${icon("rocket")}${esc(t("about.h3"))}</span></div>
        <div class="legal">${esc(t("about.legal"))}<br>${esc(t("about.font"))}</div></div></div>`;
  $("#open-releases").addEventListener("click", () => guarded(() => api.openLink("releases")));
}

function updateLine(u) {
  if (!u || u.status === "checking") return t("upd.checking");
  if (u.status === "error") return t("upd.error", { e: u.error });
  if (u.status === "available") return t("upd.title", { v: u.latest });
  return u.latest ? t("upd.latest", { v: u.latest }) : t("upd.none");
}

// ---------------------------------------------------------------------------------------------------------------

function renderAll() {
  applyStatic();
  renderHome();
  renderOptimization();
  renderVisual();
  renderSettings();
  renderAbout();
}

function showPage(name) {
  if (ui.operation) return;
  hideOverlay(); // a finished installation's summary closes when another page is chosen
  ui.page = name;
  document.querySelectorAll(".nav-item").forEach((el) => el.classList.toggle("active", el.dataset.page === name));
  document.querySelectorAll(".page").forEach((el) => el.classList.toggle("active", el.id === "page-" + name));
  if (name === "optimization" || name === "settings") (name === "optimization" ? renderOptimization : renderSettings)();
  applyStatic();
}

async function refreshState() {
  const state = await guarded(() => api.state());
  if (!state) return;
  if (ui.state && JSON.stringify(state) === JSON.stringify(ui.state)) return; // nothing changed: keep the page as it is
  const known = new Set(ui.state ? ui.state.targets.map((x) => x.dir) : []);
  ui.state = state;
  state.targets.filter((x) => !known.has(x.dir)).forEach((x) => ui.selected.add(x.dir));
  if (!ui.operation) {
    const page = document.querySelector(".page.active");
    keepScroll(page, renderAll);
  }
}

async function start() {
  fillIcons();
  ui.state = await guarded(() => api.state());
  if (!ui.state) return;
  initialSelection();
  await loadConfig();
  renderAll();
  document.querySelectorAll(".nav-item").forEach((el) => el.addEventListener("click", () => showPage(el.dataset.page)));
  $("#btn-min").addEventListener("click", () => api.minimize());
  $("#btn-max").addEventListener("click", () => api.toggleMaximize());
  $("#btn-close").addEventListener("click", () => api.close());
  const bar = $("#titlebar");
  bar.addEventListener("mousedown", (e) => { if (e.button === 0 && !e.target.closest("button") && e.detail === 1) api.startDrag(); });
  bar.addEventListener("dblclick", (e) => { if (!e.target.closest("button")) api.toggleMaximize(); });
  document.addEventListener("contextmenu", (e) => e.preventDefault());
  // the launcher state (shown bottom left, blocks installing) is refreshed every few seconds
  setInterval(() => { if (!ui.operation && !document.querySelector(".dialog")) refreshState(); }, 4000);
}

start();
