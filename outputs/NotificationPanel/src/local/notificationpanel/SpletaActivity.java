package local.notificationpanel;

import android.app.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;

/** Official portal login, isolated from the system browser. No JavaScript bridge. */
public final class SpletaActivity extends Activity {
    private WebView web;
    private TextView state;
    private Button connect;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        boolean opening=getIntent().getBooleanExtra("open",false);
        AuxiliaryUi ui=new AuxiliaryUi(this);
        LinearLayout root=ui.page("Spleta",R.drawable.ic_spleta,this::finish);
        state=ui.text(opening?"portal.skenergoresurs.ru":"Войдите на сайте Spleta, затем подключите уведомления кнопкой внизу.",14,PanelColors.BODY);
        state.setPadding(ui.dp(16),ui.dp(4),ui.dp(16),ui.dp(10));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(state);
        web=new WebView(this);web.setBackgroundColor(PanelColors.BACKGROUND);web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(SpletaSource.allowed(r.getUrl().toString()))return false;state.setText("Внешняя ссылка недоступна в окне Spleta");return true;}
            public void onReceivedSslError(WebView v,android.webkit.SslErrorHandler h,android.net.http.SslError e){h.cancel();state.setText("Не удалось проверить защищённое соединение");}
            public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())state.setText("Не удалось открыть Spleta. Проверьте подключение.");}
            public void onPageFinished(WebView v,String url){CookieManager.getInstance().flush();}
        });
        LinearLayout.LayoutParams body=new LinearLayout.LayoutParams(-1,0,1);
        body.setMargins(ui.dp(16),0,ui.dp(16),opening?ui.dp(12):0);root.addView(web,body);
        // Page navigation is not proof of login. Only an explicit tap asks the existing
        // portal connector to verify the session; opening a notification never reconnects.
        if(!opening){
            connect=ui.button("Подключить уведомления",true,this::connectNotifications);
            LinearLayout.LayoutParams action=new LinearLayout.LayoutParams(-1,-2);
            action.setMargins(ui.dp(16),ui.dp(10),ui.dp(16),ui.dp(12));root.addView(connect,action);
        }
        setContentView(root);root.requestApplyInsets();
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
        web.loadUrl(opening?SpletaSource.safeUrl(getIntent().getDataString()):SpletaSource.ORIGIN+"/login");
    }
    private void connectNotifications(){
        connect.setEnabled(false);connect.setText("Проверяем подключение…");
        state.setText("Проверяем вход в Spleta и загружаем уведомления…");
        SpletaSource.connect(ok->{
            if(isFinishing()||isDestroyed())return;
            if(ok){SpletaPushService.restore(this);finish();return;}
            state.setText(SpletaSource.status());connect.setText("Повторить подключение");connect.setEnabled(true);
        });
    }
    private void back(){if(web.canGoBack())web.goBack();else finish();}
    @Override public void onBackPressed(){back();}
    @Override protected void onDestroy(){if(web!=null)web.destroy();super.onDestroy();}
}
