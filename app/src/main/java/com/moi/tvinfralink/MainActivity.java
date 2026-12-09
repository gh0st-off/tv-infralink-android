package com.moi.tvinfralink;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.xwalk.core.XWalkPreferences;
import org.xwalk.core.XWalkResourceClient;
import org.xwalk.core.XWalkUIClient;
import org.xwalk.core.XWalkView;

public class MainActivity extends AppCompatActivity {

    private static final String TARGET_URL = "https://tv.infralink.store";
    private static final String PREFS_NAME  = "infralink_creds";

    private XWalkView xwalkView;
    private View splashView;
    private View loadingView;
    private View errorView;
    private TextView errorMsg;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.BLACK);
        }

        // Activer JS et débogage Crosswalk
        XWalkPreferences.setValue(XWalkPreferences.SUPPORT_MULTIPLE_WINDOWS, false);
        XWalkPreferences.setValue(XWalkPreferences.JAVASCRIPT_CAN_OPEN_WINDOW, false);
        XWalkPreferences.setValue(XWalkPreferences.ALLOW_UNIVERSAL_ACCESS_FROM_FILE, true);

        setContentView(R.layout.activity_main);

        splashView  = findViewById(R.id.splash);
        loadingView = findViewById(R.id.loading);
        errorView   = findViewById(R.id.error_view);
        errorMsg    = findViewById(R.id.error_msg);
        xwalkView   = findViewById(R.id.xwalkview);

        Button retryBtn = findViewById(R.id.retry_btn);
        retryBtn.setOnClickListener(v -> {
            errorView.setVisibility(View.GONE);
            loadingView.setVisibility(View.VISIBLE);
            xwalkView.load(TARGET_URL, null);
        });

        setupXWalk();

        new Handler().postDelayed(() -> {
            splashView.animate().alpha(0f).setDuration(400).withEndAction(() ->
                    splashView.setVisibility(View.GONE));
        }, 2300);

        xwalkView.load(TARGET_URL, null);
    }

    private void setupXWalk() {
        xwalkView.setResourceClient(new XWalkResourceClient(xwalkView) {
            @Override
            public void onLoadStarted(XWalkView view, String url) {
                loadingView.setVisibility(View.VISIBLE);
                errorView.setVisibility(View.GONE);
            }

            @Override
            public void onLoadFinished(XWalkView view, String url) {
                loadingView.setVisibility(View.GONE);
                try {
                    String host = Uri.parse(url).getHost();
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
            public void onReceivedLoadError(XWalkView view, int errorCode,
                                            String description, String failingUrl) {
                loadingView.setVisibility(View.GONE);
                runOnUiThread(() -> {
                    errorMsg.setText(description + "\n" + failingUrl);
                    errorView.setVisibility(View.VISIBLE);
                });
            }
        });

        xwalkView.setUIClient(new XWalkUIClient(xwalkView) {
            @Override
            public boolean onJavascriptModalDialog(XWalkView view, JavascriptMessageType type,
                                                   String url, String message,
                                                   String defaultValue, XWalkJavascriptResult result) {
                if (type == JavascriptMessageType.JAVASCRIPT_ALERT) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setMessage(message)
                            .setPositiveButton("OK", (d, w) -> result.confirmWithResult(null))
                            .setCancelable(false).show();
                    return true;
                } else if (type == JavascriptMessageType.JAVASCRIPT_CONFIRM) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setMessage(message)
                            .setPositiveButton("OK", (d, w) -> result.confirmWithResult(null))
                            .setNegativeButton("Annuler", (d, w) -> result.cancel())
                            .show();
                    return true;
                } else if (type == JavascriptMessageType.JAVASCRIPT_PROMPT) {
                    EditText input = new EditText(MainActivity.this);
                    input.setText(defaultValue);
                    new AlertDialog.Builder(MainActivity.this)
                            .setMessage(message).setView(input)
                            .setPositiveButton("OK", (d, w) -> result.confirmWithResult(input.getText().toString()))
                            .setNegativeButton("Annuler", (d, w) -> result.cancel())
                            .show();
                    return true;
                }
                return false;
            }
        });

        xwalkView.addJavascriptInterface(new CredBridge(this), "AndroidCred");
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
        CredBridge(Context ctx) { this.ctx = ctx; }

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

    @Override
    public void onBackPressed() {
        if (xwalkView.getNavigationHistory().canGoBack())
            xwalkView.getNavigationHistory().navigate(
                    org.xwalk.core.XWalkNavigationHistory.Direction.BACKWARD, 1);
        else super.onBackPressed();
    }

    @Override
    protected void onPause()    { super.onPause();    xwalkView.pauseTimers(); }
    @Override
    protected void onResume()   { super.onResume();   xwalkView.resumeTimers(); }
    @Override
    protected void onDestroy()  { super.onDestroy();  xwalkView.onDestroy(); }
    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        xwalkView.onActivityResult(req, res, data);
    }
}
