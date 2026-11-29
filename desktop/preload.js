// Gives the app page two desktop-only abilities (it can't touch anything else on the PC)
const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("Desktop", {
  httpPost: (url, headers, body) => ipcRenderer.invoke("httpPost", { url, headers, body }),
  saveImage: (b64, title) => ipcRenderer.invoke("saveImage", { b64, title }),
  httpGet: (url, headers) => ipcRenderer.invoke("httpGet", { url, headers }),
  isPortable: () => ipcRenderer.invoke("isPortable"),
  installUpdate: (setupUrl, pageUrl) => ipcRenderer.invoke("installUpdate", { setupUrl, pageUrl }),
});
