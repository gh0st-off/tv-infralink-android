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

    // User-Agent avec InfralinkTV-Android pour bypass Cloudflare
    private static final String UA =
        "Mozilla/5.0 (Linux; Android 9; SM-T510) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 InfralinkTV-Android";

    private WebView webView;
    private View splashView, loadingView, errorView;
    private TextView errorMsg;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
            getWindow().setStatusBarColor(Color.BLACK);

        setContentView(R.layout.activity_main);

        splashView  = findViewById(R.id.splash);
        loadingView = findViewById(R.id.loading);
        errorView   = findViewById(R.id.error_view);
        errorMsg    = findViewById(R.id.error_msg);
        webView     = findViewById(R.id.webview);

        ((Button) findViewById(R.id.retry_btn)).setOnClickListener(v -> {
            errorView.setVisibility(View.GONE);
            loadingView.setVisibility(View.VISIBLE);
            webView.loadUrl(TARGET_URL);
        });

        setupWebView();

        new Handler().postDelayed(() ->
            splashView.animate().alpha(0f).setDuration(400)
                .withEndAction(() -> splashView.setVisibility(View.GONE)), 2300);

        webView.loadUrl(TARGET_URL);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(UA);  // <-- InfralinkTV-Android ici

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        webView.addJavascriptInterface(new CredBridge(this), "AndroidCred");
        webView.setBackgroundColor(Color.BLACK);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
                h.proceed();
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                v.loadUrl(url); return true;
            }
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                loadingView.setVisibility(View.VISIBLE);
                errorView.setVisibility(View.GONE);
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                loadingView.setVisibility(View.GONE);
                try {
                    String host = new java.net.URL(url).getHost();
                    String[] cred = loadCreds(host);
                    if (cred != null) {
                        JSONArray a = new JSONArray();
                        a.put(cred[0]); a.put(cred[1]);
                        v.evaluateJavascript("(function(a){if(window.__ilFill)window.__ilFill(a[0],a[1]);})("+a+");", null);
                    }
                } catch (Exception ignored) {}
                v.evaluateJavascript(credScript(), null);
            }
            @Override
            public void onReceivedError(WebView v, int code, String desc, String url) {
                loadingView.setVisibility(View.GONE);
                errorMsg.setText(desc + "\n" + url);
                errorView.setVisibility(View.VISIBLE);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String u, String msg, JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton("OK",(d,w)->r.confirm()).setCancelable(false).show();
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String u, String msg, JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton("OK",(d,w)->r.confirm())
                    .setNegativeButton("Annuler",(d,w)->r.cancel()).show();
                return true;
            }
            @Override public boolean onJsPrompt(WebView v, String u, String msg, String def, JsPromptResult r) {
                EditText et = new EditText(MainActivity.this); et.setText(def);
                new AlertDialog.Builder(MainActivity.this).setMessage(msg).setView(et)
                    .setPositiveButton("OK",(d,w)->r.confirm(et.getText().toString()))
                    .setNegativeButton("Annuler",(d,w)->r.cancel()).show();
                return true;
            }
        });
    }

    private String credScript() {
        return "(function(){if(window.__ilAuto)return;window.__ilAuto=true;"
            +"var p=null,ls='';"
            +"function vis(e){return e&&e.offsetParent!==null;}"
            +"function pw(){var l=document.querySelectorAll('input[type=\"password\"]');for(var i=0;i<l.length;i++)if(vis(l[i]))return l[i];return null;}"
            +"function uf(pw){var a=Array.prototype.slice.call(document.querySelectorAll('input'));var i=a.indexOf(pw);for(var j=i-1;j>=0;j--){var t=(a[j].type||'text').toLowerCase();if(['text','email','tel'].indexOf(t)>=0&&vis(a[j]))return a[j];}return null;}"
            +"function sv(el,v){try{var s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;s.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){el.value=v;}}"
            +"function tf(){if(!p)return;var w=pw();if(!w)return;var u=uf(w);if(u&&!u.value)sv(u,p.u);if(!w.value)sv(w,p.p);p=null;}"
            +"window.__ilFill=function(u,pp){p={u:u,p:pp};tf();new MutationObserver(tf).observe(document.documentElement,{childList:true,subtree:true});setTimeout(function(){p=null;},60000);};"
            +"function send(){var w=pw();if(!w||!w.value)return;var u=uf(w);var uv=u?u.value:'';var k=uv+'|'+w.value;if(k===ls)return;ls=k;if(window.AndroidCred)window.AndroidCred.onCredential(uv,w.value,window.location.hostname);}"
            +"document.addEventListener('submit',send,true);"
            +"document.addEventListener('keydown',function(e){if(e.key==='Enter')send();},true);"
            +"})();";
    }

    public class CredBridge {
        private final Context ctx;
        CredBridge(Context c) { ctx = c; }
        @android.webkit.JavascriptInterface
        public void onCredential(String u, String p, String host) {
            String[] ex = loadCreds(host);
            boolean upd = ex != null;
            if (upd && ex[0].equals(u) && ex[1].equals(p)) return;
            runOnUiThread(() -> new AlertDialog.Builder(ctx)
                .setTitle(upd ? "Mettre à jour ?" : "Enregistrer le mot de passe ?")
                .setMessage(u.isEmpty() ? host : u + " sur " + host)
                .setNegativeButton("Pas maintenant", null)
                .setPositiveButton(upd ? "Mettre à jour" : "Enregistrer",
                    (d, w) -> saveCreds(host, u, p)).show());
        }
    }

    private void saveCreds(String h, String u, String p) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(h+"_u", u).putString(h+"_p", p).apply();
    }
    private String[] loadCreds(String h) {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String u = sp.getString(h+"_u", null), p = sp.getString(h+"_p", null);
        return (u!=null&&p!=null) ? new String[]{u,p} : null;
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }
}
