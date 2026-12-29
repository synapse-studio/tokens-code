"use strict";
const { app, BrowserWindow, ipcMain, safeStorage, shell } = require("electron");
const fs = require("node:fs");
const path = require("node:path");
const crypto = require("node:crypto");

const site = "https://22372-tokens.y5.s1dev.ru";
const pages = Object.freeze({
  login: "/user/login?destination=/tokens/connect",
  register: "/user/register?destination=/tokens/connect",
  connect: "/tokens/connect",
  billing: "/angular#billing",
  logs: "/angular#logs",
  keys: "/angular#keys",
  home: "/angular",
});
const releases = "https://github.com/synapse-studio/tokens-code/releases/latest";

async function request(action, secret, id) {
  const headers = { Accept: "application/json" };
  if (secret) headers.Authorization = "Bearer " + secret;
  if (id) headers["Idempotency-Key"] = id;
  const response = await fetch(site + "/api/tokens/" + action, {
    method: "POST",
    headers,
    redirect: "error",
    credentials: "omit",
    cache: "no-store",
    signal: AbortSignal.timeout(14000),
  });
  if (!response.ok) throw Object.assign(new Error("Service error"), { status: response.status });
  return response.json();
}

exports.connect = async function connect() {
  const profile = path.join(app.getPath("userData"), "tokens-device.bin");
  const directory = __dirname;
  let token,
    pending,
    page,
    lastTest,
    busy = false,
    opened = false,
    end;
  const ready = new Promise((resolve) => {
    end = resolve;
  });
  let state = {};
  if (!safeStorage.isEncryptionAvailable())
    throw new Error("Windows secure storage is unavailable");
  if (fs.existsSync(profile)) {
    try {
      token = safeStorage.decryptString(fs.readFileSync(profile));
    } catch {
      state.message = "Не удалось прочитать профиль Windows. Войдите заново.";
    }
  }
  function forget() {
    token = pending = lastTest = undefined;
    state = {};
    fs.rmSync(profile, { force: true });
  }
  function send() {
    if (page && !page.isDestroyed())
      page.webContents.send("tokens:view", { ...state, busy, opened });
  }
  function show() {
    if (page && !page.isDestroyed()) {
      page.show();
      page.focus();
      send();
      return;
    }
    page = new BrowserWindow({
      width: 520,
      height: 700,
      minHeight: 590,
      minWidth: 445,
      title: "Tokens Code",
      autoHideMenuBar: true,
      backgroundColor: "#0b1718",
      webPreferences: {
        preload: path.join(directory, "preload.cjs"),
        contextIsolation: true,
        sandbox: true,
        nodeIntegration: false,
        partition: "tokens-account",
      },
    });
    page.setMenu(null);
    page.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
    page.webContents.on("will-navigate", (e) => e.preventDefault());
    page.webContents.on("did-finish-load", send);
    page.on("close", (e) => {
      if (!opened) {
        e.preventDefault();
        app.quit();
      }
    });
    page.on("closed", () => {
      page = undefined;
    });
    page.loadFile(path.join(directory, "index.html"));
  }
  async function refresh() {
    if (!token) return;
    const { account, company, suffix, expires, balance, perRequest, tokens, packs, sandbox } =
      await request("device/account", token);
    if (!sandbox || !account || !Number.isSafeInteger(balance) || !perRequest)
      throw new Error("Unexpected service");
    state.account = { account, company, suffix, expires, balance, perRequest, tokens, packs };
    state.offline = false;
  }
  async function act(action) {
    if (action === "releases") return shell.openExternal(releases);
    if (
      Object.hasOwn(pages, action) &&
      ((action !== "login" && action !== "register") || pending)
    ) {
      return shell.openExternal(site + pages[action]);
    }
    if (busy) return;
    busy = true;
    send();
    try {
      if (action !== "poll") state.message = "";
      if (action === "cancel") {
        pending = undefined;
        state = {};
      } else if ((action === "login" || action === "register") && !token) {
        const { code, secret, ttl } = await request("device/start");
        if (!/^[A-Z2-9]{4}-[A-Z2-9]{4}$/.test(code) || !/^[a-f0-9]{64}$/.test(secret))
          throw new Error("Bad response");
        pending = secret;
        state = { code, deadline: Date.now() + ttl * 1000 };
        send();
        await shell.openExternal(site + pages[action]);
      } else if (action === "poll" && pending) {
        if (Date.now() > state.deadline) throw Object.assign(new Error("Expired"), { status: 410 });
        const data = await request("device/redeem", pending);
        if (data.pending) return;
        if (!/^tk_dev_[0-9a-f]{64}$/.test(data.token)) throw new Error("Bad response");
        pending = undefined;
        token = data.token;
        state = { message: data.granted ? "Начислено 12 000 тестовых токенов." : "" };
        try {
          fs.writeFileSync(profile + ".tmp", safeStorage.encryptString(token), { mode: 0o600 });
          fs.renameSync(profile + ".tmp", profile);
        } catch {
          state.message = "Сохранить вход не удалось. Доступ сохранится до закрытия.";
        }
        await refresh();
      } else if (action === "logout" && token) {
        await request("device/logout", token);
        forget();
        if (opened) app.quit();
      } else if (action === "forget" && token) {
        forget();
        state.message = "Вход удалён с ПК. Отзовите ключ в личном кабинете.";
        if (opened) app.quit();
      } else if (action === "test" && token) {
        lastTest ??= crypto.randomUUID();
        const result = await request("sandbox", token, lastTest);
        lastTest = undefined;
        state.message = "Проверка прошла · " + result.reference;
        await refresh();
      } else if (action === "open" && token) {
        await refresh();
        opened = true;
        page.hide();
        const current = page;
        if (!end) current.destroy();
        else {
          app.once("browser-window-created", () => {
            if (!current.isDestroyed()) current.destroy();
          });
          end();
          end = undefined;
        }
      } else if (action === "refresh") {
        await refresh();
      }
    } catch (error) {
      if (error.status === 401 || error.status === 410) {
        forget();
        state.message = "Код или доступ больше не действует. Войдите снова.";
        if (opened) app.quit();
      } else if (error.status === 409) {
        pending = undefined;
        state = { message: "Лимит ключей исчерпан. Отзовите ненужный в кабинете." };
      } else {
        state.offline = !!token && !state.account;
        state.message =
          {
            402: "Недостаточно средств. Выберите пакет в кабинете.",
            403: "Доступ ограничен.",
            429: "Слишком много попыток. Подождите минуту.",
            503: "Журнал недоступен. Повторите проверку позже.",
          }[error.status] || "Нет связи с Tokens. Проверьте сеть и повторите.";
      }
    } finally {
      busy = false;
      send();
    }
  }
  ipcMain.on("tokens:action", (e, action) => {
    if (
      !page ||
      page.isDestroyed() ||
      e.sender !== page.webContents ||
      e.senderFrame !== page.webContents.mainFrame ||
      typeof action !== "string"
    )
      return;
    void act(action).catch(() => {
      state.message = "Не удалось открыть браузер.";
      send();
    });
  });
  ipcMain.on("tokens:show", () => {
    if (opened) {
      show();
      void act("refresh");
    }
  });
  app.on("before-quit", () => {
    opened = true;
  });
  setInterval(() => {
    if (pending && !busy) void act("poll");
  }, 5000).unref();
  show();
  if (token) await act("refresh");
  return ready;
};
