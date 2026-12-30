package io.github.qwermz33.drumedit;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class MainActivity extends Activity {
    private WebView web;
    private ValueCallback<Uri[]> chooser;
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
        settings.setAllowContentAccess(true);
        settings.setBlockNetworkLoads(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                                       FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = callback;
                try {
                    startActivityForResult(document(Intent.ACTION_OPEN_DOCUMENT), 1);
                } catch (RuntimeException ex) {
                    chooser.onReceiveValue(null);
                    chooser = null;
                    message("Не удалось открыть выбор файлов");
                }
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
    public final class PdfBridge {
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
        if (request == 1 && chooser != null) {
            chooser.onReceiveValue(uri == null ? null : new Uri[]{uri});
            chooser = null;
        }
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
