"use strict";
const { contextBridge, ipcRenderer } = require("electron");
contextBridge.exposeInMainWorld("account", {
  action: (name) => ipcRenderer.send("tokens:action", name),
  listen: (callback) => ipcRenderer.on("tokens:view", (_, view) => callback(view)),
});
