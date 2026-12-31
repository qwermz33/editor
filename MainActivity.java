package io.github.qwermz33.drumedit;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import android.content.res.Configuration;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.util.Base64;
import org.json.JSONObject;
import java.util.zip.InflaterInputStream;
import java.nio.charset.StandardCharsets;

public final class MainActivity extends Activity {
    private WebView web;
    private volatile String incoming;
    private String pending;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(0xff11141b);
        setContentView(web);
        web.setOnApplyWindowInsetsListener((v,insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                         insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        if (android.os.Build.VERSION.SDK_INT >= 29) settings.setForceDark(WebSettings.FORCE_DARK_OFF);
        settings.setBlockNetworkLoads(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                return true;
            }
        });
        web.addJavascriptInterface(new PdfBridge(), "DrumAndroid");
        web.loadUrl("file:///android_asset/index.html");
    }

    private Intent document(String action) {
        return new Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf");
    }
    private void message(String text) {
        Toast.makeText(this,text,Toast.LENGTH_SHORT).show();
    }
    private byte[] readLimited(InputStream input) throws IOException {
        if (input == null) throw new IOException();
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) != -1;) {
                if (out.size() + n > 12 * 1024 * 1024) throw new IOException("limit");
                out.write(buf,0,n);
            }
            return out.toByteArray();
        }
    }

    private void importDocument(Uri uri) {
        new Thread(() -> {
            try {
                String name = "DrumEdit.pdf";
                try (Cursor c = getContentResolver().query(uri,
                        new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                    if (c != null && c.moveToFirst() && !c.isNull(0)) name = c.getString(0);
                } catch (RuntimeException ignored) {}
                byte[] bytes = readLimited(getContentResolver().openInputStream(uri));
                incoming = Base64.encodeToString(bytes, Base64.NO_WRAP);
                String call = "receivePDF(" + JSONObject.quote(name) + ")";
                runOnUiThread(() -> web.evaluateJavascript(call,null));
            } catch (Exception ex) {
                String why = "limit".equals(ex.getMessage()) ? "PDF больше 12 МБ" : "Нет доступа к файлу. Скопируйте PDF в Загрузки.";
                runOnUiThread(() -> message(why));
            }
        }).start();
    }

    public final class PdfBridge {
        @JavascriptInterface public boolean night() {
            return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        }
        @JavascriptInterface public void draft(String json) {
            getPreferences(MODE_PRIVATE).edit().putString("last",json).apply();
        }
        @JavascriptInterface public String restore() {
            return getPreferences(MODE_PRIVATE).getString("last","");
        }
        @JavascriptInterface public void open() {
            runOnUiThread(() -> {
                try { startActivityForResult(document(Intent.ACTION_OPEN_DOCUMENT),1); }
                catch (RuntimeException e) { message("Не удалось открыть выбор файлов"); }
            });
        }
        @JavascriptInterface public String take() {
            String result = incoming;
            incoming = null;
            return result;
        }
        @JavascriptInterface public String inflate(String data) {
            try {
                InputStream stream = new ByteArrayInputStream(Base64.decode(data,Base64.DEFAULT));
                return new String(readLimited(new InflaterInputStream(stream)), StandardCharsets.ISO_8859_1);
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface public void save(String name,String pdf) {
            if (pdf == null || !pdf.startsWith("%PDF-") || name == null) return;
            runOnUiThread(() -> {
                if (pending != null) return;
                pending = pdf;
                try {
                    startActivityForResult(document(Intent.ACTION_CREATE_DOCUMENT)
                        .putExtra(Intent.EXTRA_TITLE,name),2);
                } catch (RuntimeException ex) {
                    pending = null;
                    message("Не удалось выбрать место сохранения");
                }
            });
        }
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == 1 && uri != null) importDocument(uri);
        if (request == 2) {
            String content = pending;
            pending = null;
            if (uri == null) return;
            if (content == null) { message("Откройте партию заново"); return; }
            new Thread(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri,"wt")) {
                    out.write(content.getBytes(StandardCharsets.US_ASCII));
                } catch (Exception ex) {
                    runOnUiThread(() -> message("Ошибка записи PDF"));
                    return;
                }
                runOnUiThread(() -> message("PDF сохранён"));
            }).start();
        }
    }
}
