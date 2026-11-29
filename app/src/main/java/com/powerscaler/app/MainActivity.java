package com.powerscaler.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.os.Environment;
import android.provider.Settings;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

public class MainActivity extends Activity {
    private static final int PICK_IMAGE = 1001;
    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                try {
                    startActivityForResult(Intent.createChooser(intent, "Choose picture"), PICK_IMAGE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
        webView.addJavascriptInterface(new Bridge(), "Android");
        webView.setBackgroundColor(0xFF0D0F14);
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    /** Functions the app's JavaScript can call. */
    public class Bridge {
        /** Save a PNG (base64) to Pictures/Powerscaler and open the share menu. */
        @JavascriptInterface
        public void shareImage(final String base64, final String title) {
            runOnUiThread(() -> {
                try {
                    byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                    Uri uri;
                    String name = "powerscaler_" + System.currentTimeMillis() + ".png";
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues v = new ContentValues();
                        v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                        v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Powerscaler");
                        uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                        if (uri == null) throw new Exception("no uri");
                        OutputStream out = getContentResolver().openOutputStream(uri);
                        out.write(bytes);
                        out.close();
                    } else {
                        Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                        String url = MediaStore.Images.Media.insertImage(getContentResolver(), bmp, name, title);
                        if (url == null) throw new Exception("insert failed");
                        uri = Uri.parse(url);
                    }
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("image/png");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, title));
                    Toast.makeText(MainActivity.this, "Saved to Pictures/Powerscaler", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Could not share image", Toast.LENGTH_SHORT).show();
                }
            });
        }

        /** POST a request in the background; the answer comes back via window.__httpCb(id, status, body). */
        @JavascriptInterface
        public void httpGet(final String id, final String url, final String headersJson) {
            doRequest(id, "GET", url, headersJson, null);
        }

        @JavascriptInterface
        public void httpPost(final String id, final String url, final String headersJson, final String body) {
            doRequest(id, "POST", url, headersJson, body);
        }

        /** Download the new APK and open Android's installer (data is kept: same signing key). */
        @JavascriptInterface
        public void installUpdate(final String url) {
            runOnUiThread(() -> {
                try {
                    if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                        Toast.makeText(MainActivity.this, "Allow Powerscaler to install updates, then tap Update again", Toast.LENGTH_LONG).show();
                        return;
                    }
                    final DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                    req.setTitle("Powerscaler update");
                    req.setMimeType("application/vnd.android.package-archive");
                    req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    req.setDestinationInExternalFilesDir(MainActivity.this, Environment.DIRECTORY_DOWNLOADS, "Powerscaler-update-" + System.currentTimeMillis() + ".apk");
                    final long dlId = dm.enqueue(req);
                    BroadcastReceiver done = new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context c, Intent i) {
                            if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != dlId) return;
                            try { unregisterReceiver(this); } catch (Exception ignored) { }
                            Uri apk = dm.getUriForDownloadedFile(dlId);
                            if (apk == null) {
                                Toast.makeText(MainActivity.this, "Update download failed", Toast.LENGTH_LONG).show();
                                return;
                            }
                            Intent install = new Intent(Intent.ACTION_VIEW);
                            install.setDataAndType(apk, "application/vnd.android.package-archive");
                            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(install);
                        }
                    };
                    IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
                    if (Build.VERSION.SDK_INT >= 33) registerReceiver(done, filter, Context.RECEIVER_EXPORTED);
                    else registerReceiver(done, filter);
                    Toast.makeText(MainActivity.this, "Downloading update…", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    // fall back to the browser
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                }
            });
        }

        private void doRequest(final String id, final String method, final String url, final String headersJson, final String body) {
            new Thread(() -> {
                int code = 0;
                String resp;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setRequestMethod(method);
                    if (body != null) c.setDoOutput(true);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(120000);
                    JSONObject h = new JSONObject(headersJson);
                    Iterator<String> keys = h.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        c.setRequestProperty(k, h.getString(k));
                    }
                    if (body != null) {
                        OutputStream os = c.getOutputStream();
                        os.write(body.getBytes(StandardCharsets.UTF_8));
                        os.close();
                    }
                    code = c.getResponseCode();
                    InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while (is != null && (n = is.read(buf)) > 0) bo.write(buf, 0, n);
                    resp = bo.toString("UTF-8");
                } catch (Exception e) {
                    resp = "{\"error\":{\"message\":" + JSONObject.quote(String.valueOf(e.getMessage())) + "}}";
                }
                final String js = "window.__httpCb(" + JSONObject.quote(id) + "," + code + "," + JSONObject.quote(resp) + ")";
                webView.post(() -> webView.evaluateJavascript(js, null));
            }).start();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == PICK_IMAGE && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onBackPressed() {
        // Let the app close open screens first; exit only if nothing was open
        webView.evaluateJavascript("window.handleBack ? window.handleBack() : false", value -> {
            if (!"true".equals(value)) {
                MainActivity.super.onBackPressed();
            }
        });
    }
}
