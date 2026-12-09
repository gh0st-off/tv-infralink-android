package com.moi.tvinfralink;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;

public class MainActivity extends AppCompatActivity {

    private static final String TARGET_URL = "https://tv.infralink.store";
    private static final String PREFS_NAME = "infralink_creds";
    private static final String MODERN_UA =
        "Mozilla/5.0 (Linux; Android 9; SM-T510) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private WebView webView;
    private View splashView;
    private View loadingView;
    private View errorView;
    private TextView errorMsg;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.BLACK);
        }

        enableTls12();

        setContentView(R.layout.activity_main);

        splashView  = findViewById(R.id.splash);
        loadingView = findViewById(R.id.loading);
        errorView   = findViewById(R.id.error_view);
        errorMsg    = findViewById(R.id.error_msg);
        webView     = findViewById(R.id.webview);

        Button retryBtn = findViewById(R.id.retry_btn);
        retryBtn.setOnClickListener(v -> {
            errorView.setVisibility(View.GONE);
            loadingView.setVisibility(View.VISIBLE);
            webView.loadUrl(TARGET_URL);
        });

        setupWebView();

        // Cacher splash après 2.3s
        new Handler().postDelayed(() -> {
            splashView.animate().alpha(0f).setDuration(400).withEndAction(() ->
                    splashView.setVisibility(View.GONE));
        }, 2300);

        webView.loadUrl(TARGET_URL);
    }

    private void enableTls12() {
        try {
            Class<?> cls = Class.forName("com.google.android.gms.security.ProviderInstaller");
            java.lang.reflect.Method m = cls.getMethod("installIfNeeded", Context.class);
            m.invoke(null, this);
        } catch (Exception ignored) {}
        try {
            javax.net.ssl.SSLContext sc = javax.net.ssl.SSLContext.getInstance("TLSv1.2");
            sc.init(null, null, null);
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
        } catch (Exception ignored) {}
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        settings.setUserAgentString(MODERN_UA);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }

        webView.addJavascriptInterface(new CredBridge(this, webView), "AndroidCred");
        webView.setBackgroundColor(Color.BLACK);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.proceed();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                view.loadUrl(url);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                loadingView.setVisibility(View.VISIBLE);
                errorView.setVisibility(View.GONE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                loadingView.setVisibility(View.GONE);
                try {
                    String host = extractHost(url);
                    String[] cred = loadCreds(host);
                    if (cred != null) {
                        JSONArray arr = new JSONArray();
                        arr.put(cred[0]);
                        arr.put(cred[1]);
                        view.evaluateJavascript(
                                "(function(a){ if(window.__ilFill) window.__ilFill(a[0],a[1]); })(" + arr + ");",
                                null);
                    }
                } catch (Exception ignored) {}
                view.evaluateJavascript(getCredScript(), null);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                loadingView.setVisibility(View.GONE);
                errorMsg.setText(description + "\n" + failingUrl);
                errorView.setVisibility(View.VISIBLE);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton("OK", (d, w) -> result.confirm())
                        .setCancelable(false).show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton("OK", (d, w) -> result.confirm())
                        .setNegativeButton("Annuler", (d, w) -> result.cancel())
                        .show();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message,
                                      String defaultValue, JsPromptResult result) {
                EditText input = new EditText(MainActivity.this);
                input.setText(defaultValue);
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message).setView(input)
                        .setPositiveButton("OK", (d, w) -> result.confirm(input.getText().toString()))
                        .setNegativeButton("Annuler", (d, w) -> result.cancel())
                        .show();
                return true;
            }
        });
    }

    private String getCredScript() {
        return "(function(){"
                + "if(window.__ilAuto)return; window.__ilAuto=true;"
                + "var pending=null,lastSent='';"
                + "function visible(e){return e&&e.offsetParent!==null;}"
                + "function pwField(){var l=document.querySelectorAll('input[type=\"password\"]');for(var i=0;i<l.length;i++){if(visible(l[i]))return l[i];}return null;}"
                + "function userField(pw){var all=Array.prototype.slice.call(document.querySelectorAll('input'));var idx=all.indexOf(pw);for(var i=idx-1;i>=0;i--){var t=(all[i].type||'text').toLowerCase();if(['text','email','tel'].indexOf(t)>=0&&visible(all[i]))return all[i];}return null;}"
                + "function setVal(el,v){try{var s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;s.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){el.value=v;}}"
                + "function tryFill(){if(!pending)return;var pw=pwField();if(!pw)return;var u=userField(pw);if(u&&!u.value)setVal(u,pending.u);if(!pw.value)setVal(pw,pending.p);pending=null;}"
                + "window.__ilFill=function(u,p){pending={u:u,p:p};tryFill();new MutationObserver(tryFill).observe(document.documentElement,{childList:true,subtree:true});setTimeout(function(){pending=null;},60000);};"
                + "function send(){var pw=pwField();if(!pw||!pw.value)return;var u=userField(pw);var uv=u?u.value:'';var key=uv+'|'+pw.value;if(key===lastSent)return;lastSent=key;if(window.AndroidCred)window.AndroidCred.onCredential(uv,pw.value,window.location.hostname);}"
                + "document.addEventListener('submit',send,true);"
                + "document.addEventListener('keydown',function(e){if(e.key==='Enter')send();},true);"
                + "})();";
    }

    public class CredBridge {
        private final Context ctx;
        private final WebView wv;
        CredBridge(Context ctx, WebView wv) { this.ctx = ctx; this.wv = wv; }

        @android.webkit.JavascriptInterface
        public void onCredential(String user, String pass, String host) {
            String[] existing = loadCreds(host);
            boolean isUpdate = existing != null;
            if (isUpdate && existing[0].equals(user) && existing[1].equals(pass)) return;
            String msg = user.isEmpty() ? host : user + " sur " + host;
            runOnUiThread(() ->
                    new AlertDialog.Builder(ctx)
                            .setTitle(isUpdate ? "Mettre à jour ?" : "Enregistrer le mot de passe ?")
                            .setMessage(msg)
                            .setNegativeButton("Pas maintenant", null)
                            .setPositiveButton(isUpdate ? "Mettre à jour" : "Enregistrer",
                                    (d, w) -> saveCreds(host, user, pass))
                            .show());
        }
    }

    private void saveCreds(String host, String user, String pass) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(host + "_u", user).putString(host + "_p", pass).apply();
    }

    private String[] loadCreds(String host) {
        SharedPreferences p = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String u = p.getString(host + "_u", null);
        String pw = p.getString(host + "_p", null);
        return (u != null && pw != null) ? new String[]{u, pw} : null;
    }

    private String extractHost(String url) {
        try { return new java.net.URL(url).getHost(); } catch (Exception e) { return url; }
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }
}
