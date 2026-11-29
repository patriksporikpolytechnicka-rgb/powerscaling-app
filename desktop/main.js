// Powerscaler for Windows: shows the same app as the Android version in a desktop window.
const { app, BrowserWindow, ipcMain, dialog, shell, net, Menu } = require("electron");
const path = require("path");
const fs = require("fs");

let win;

function createWindow() {
  win = new BrowserWindow({
    width: 1100,
    height: 860,
    minWidth: 380,
    minHeight: 500,
    title: "Powerscaler",
    backgroundColor: "#0d0f14",
    icon: path.join(__dirname, "build", "icon.png"),
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
    },
  });
  Menu.setApplicationMenu(null);
  win.loadFile(path.join(__dirname, "app", "index.html"));
  // Links open in the normal browser, not inside the app
  win.webContents.setWindowOpenHandler(({ url }) => {
    shell.openExternal(url);
    return { action: "deny" };
  });
  win.webContents.on("will-navigate", (e, url) => {
    if (!url.startsWith("file://")) { e.preventDefault(); shell.openExternal(url); }
  });
}

// AI scan reader: requests are sent from here, so the browser's cross-site rules don't block them
ipcMain.handle("httpPost", async (_e, { url, headers, body }) => {
  try {
    const r = await net.fetch(url, { method: "POST", headers, body });
    return { status: r.status, text: await r.text() };
  } catch (err) {
    return { status: 0, text: JSON.stringify({ error: { message: String(err && err.message || err) } }) };
  }
});

// Share as image: save the PNG where the user chooses, then show it in Explorer
ipcMain.handle("saveImage", async (_e, { b64, title }) => {
  const { canceled, filePath } = await dialog.showSaveDialog(win, {
    title: "Save image",
    defaultPath: path.join(app.getPath("pictures"), "powerscaler_" + Date.now() + ".png"),
    filters: [{ name: "PNG image", extensions: ["png"] }],
  });
  if (canceled || !filePath) return false;
  fs.writeFileSync(filePath, Buffer.from(b64, "base64"));
  shell.showItemInFolder(filePath);
  return true;
});

app.whenReady().then(createWindow);
app.on("window-all-closed", () => app.quit());
