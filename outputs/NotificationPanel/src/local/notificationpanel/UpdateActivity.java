package local.notificationpanel;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

public final class UpdateActivity extends Activity {
    private static final String DEFAULT_URL="https://github.com/ANevazhno/notification-panel/releases/latest/download/latest.json";
    private static final int ERROR=0xffffbaa9;
    // One foreground request at a time. Only the main thread touches this state;
    // rotating the device never repeats a request or advances to the next step.
    private static final Set<UpdateActivity> viewers=Collections.newSetFromMap(new WeakHashMap<>());
    private static String progress, message="";
    private static boolean failed;
    private static Release offer;
    private AuxiliaryUi ui;
    private EditText address;
    private TextView status;
    private Button diagnostics;
    private static String technical;
    private Button primary;
    private LinearLayout sourceRow;
    private SharedPreferences prefs;
    private boolean returningFromPermission, advanced;

    private static final class Release {
        final long code;final String name,url,hash,notes;
        Release(JSONObject j) throws Exception {
            code=j.getLong("versionCode");name=j.getString("versionName");url=j.getString("apkUrl");hash=j.getString("sha256");notes=j.optString("notes","");
            UpdateCore.https(url);
            if(code<=0||!hash.matches("[a-fA-F0-9]{64}")||name.length()>100||notes.length()>10000)throw new IOException("Неверный файл версии");
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);prefs=getSharedPreferences("panel_updates",MODE_PRIVATE);ui=new AuxiliaryUi(this);
        returningFromPermission=state!=null&&state.getBoolean("permission");
        if(state!=null&&state.getBoolean("advanced"))showSource(state.getString("draft",source()));
        else showMain();
        if(android.os.Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
    }
    private void back(){if(advanced)showMain();else finish();}
    @Override protected void onSaveInstanceState(Bundle b){
        b.putBoolean("permission",returningFromPermission);b.putBoolean("advanced",advanced);
        if(advanced)b.putString("draft",address.getText().toString());
        super.onSaveInstanceState(b);
    }
    @Override protected void onStart(){super.onStart();viewers.add(this);}
    @Override protected void onStop(){viewers.remove(this);super.onStop();}
    @Override protected void onResume(){
        super.onResume();discardInstalledDownload();refresh();
        if(returningFromPermission){
            returningFromPermission=false;
            if(getPackageManager().canRequestPackageInstalls())install();
            else result("Установка не разрешена. Файл сохранён. Нажмите «Установить», чтобы попробовать снова.",true);
        }
    }
    @Override public void onBackPressed(){back();}
    private String source(){return prefs.getString("url",DEFAULT_URL);}
    private String version(){try{return own().versionName;}catch(Exception e){return "?";}}
    private PackageInfo own() throws Exception{return getPackageManager().getPackageInfo(getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);}

    private LinearLayout page(String title){
        LinearLayout root=ui.page(title,0,this::back);
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout box=ui.column();box.setPadding(ui.dp(20),ui.dp(20),ui.dp(20),ui.dp(24));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL);
        scroll.addView(box,lp);
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int width=Math.min(ui.dp(640),r-l);
            if(width>0&&lp.width!=width){lp.width=width;box.setLayoutParams(lp);}
        });
        setContentView(root);root.requestApplyInsets();return box;
    }
    private void add(LinearLayout box,View view,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=ui.dp(top);box.addView(view,lp);
    }
    private void showMain(){
        advanced=false;address=null;
        LinearLayout box=page("Обновления");
        add(box,ui.text("Установлена версия",15,PanelColors.MUTED),0);
        TextView installed=ui.text(version(),32,PanelColors.TEXT);installed.setTypeface(null,android.graphics.Typeface.BOLD);
        add(box,installed,3);
        primary=ui.button("Проверить обновления",true,this::nextStep);add(box,primary,24);
        status=ui.text("",16,PanelColors.BODY);status.setTextIsSelectable(true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(box,status,16);
        diagnostics=ui.button("Подробности ошибки",false,()->new PanelDialog.Builder(this)
                .setTitle("Подробности ошибки").setMessage(technical).show());add(box,diagnostics,0);
        add(box,ui.text("Проверяем только по вашему запросу. Содержимое уведомлений не передаётся.",14,PanelColors.MUTED),18);
        View divider=new View(this);divider.setBackgroundColor(PanelColors.DIVIDER);
        LinearLayout.LayoutParams rule=new LinearLayout.LayoutParams(-1,ui.dp(1));rule.topMargin=ui.dp(20);box.addView(divider,rule);
        sourceRow=new LinearLayout(this);sourceRow.setGravity(Gravity.CENTER_VERTICAL);sourceRow.setMinimumHeight(ui.dp(56));
        sourceRow.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(PanelColors.RIPPLE),null,null));
        sourceRow.setPadding(0,ui.dp(10),0,ui.dp(10));
        sourceRow.addView(ui.text("Источник обновлений",16,PanelColors.TEXT),new LinearLayout.LayoutParams(0,-2,1));
        TextView name=ui.text(DEFAULT_URL.equals(source())?"GitHub":"Другой",14,PanelColors.MUTED);
        name.setPadding(ui.dp(8),0,ui.dp(6),0);sourceRow.addView(name);
        ImageView arrow=new ImageView(this);arrow.setImageResource(R.drawable.ic_expand_more);arrow.setRotation(-90);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);arrow.setColorFilter(PanelColors.MUTED);
        sourceRow.addView(arrow,new LinearLayout.LayoutParams(ui.dp(22),ui.dp(22)));
        sourceRow.setFocusable(true);sourceRow.setOnClickListener(v->showSource(source()));add(box,sourceRow,0);
        refresh();
    }
    private void showSource(String draft){
        advanced=true;
        LinearLayout box=page("Источник обновлений");
        add(box,ui.text("Адрес файла версии (HTTPS)",16,PanelColors.TEXT),0);
        address=new EditText(this);address.setSingleLine(true);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("https://…/latest.json");address.setText(draft);address.setMinimumHeight(ui.dp(52));
        PanelDialog.style(address);add(box,address,10);
        add(box,ui.text("Меняйте адрес только для доверенного источника. Сохранение не запускает проверку и не удаляет уже загруженный файл.",14,PanelColors.MUTED),12);
        add(box,ui.button("Сохранить",true,()->{
            String url=address.getText().toString().trim();
            try{UpdateCore.https(url);}catch(Exception e){address.setError("Нужен адрес HTTPS без логина, пароля и фрагмента #");address.requestFocus();return;}
            if(progress!=null){showMain();return;}
            if(!url.equals(source())){
                prefs.edit().putString("url",url).apply();offer=null;
                result(UpdateProvider.file(this).isFile()?"Файл загружен из предыдущего источника. Новую версию можно проверить в настройках источника.":"Источник изменён. Нажмите «Проверить обновления».",false);
            }
            showMain();
        }),24);
        add(box,ui.button("Вернуть адрес GitHub",false,()->{address.setText(DEFAULT_URL);address.setError(null);}),4);
        if(offer!=null||UpdateProvider.file(this).isFile()){
            add(box,ui.button("Проверить версию заново",false,()->{
                if(!address.getText().toString().trim().equals(source())){address.setError("Сначала сохраните новый адрес");return;}
                showMain();check();
            }),4);
        }
    }
    private void discardInstalledDownload(){
        if(progress!=null)return;
        File file=UpdateProvider.file(this);if(!file.exists())return;
        try{PackageInfo next=getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),0);
            if(next!=null&&getPackageName().equals(next.packageName)&&next.getLongVersionCode()<=own().getLongVersionCode()){
                file.delete();message="Предыдущая загрузка уже установлена.";failed=false;
            }
        }catch(Exception ignored){}
    }
    private String downloadedVersion(){try{PackageInfo p=getPackageManager().getPackageArchiveInfo(UpdateProvider.file(this).getAbsolutePath(),0);if(p!=null)return p.versionName;}catch(Exception ignored){}return "";}
    private static void refreshViewers(){for(UpdateActivity a:new ArrayList<>(viewers))if(!a.isFinishing()&&!a.isDestroyed())a.refresh();}
    private static void result(String text,boolean error){technical=null;progress=null;message=text;failed=error;refreshViewers();}
    private static void report(String problem,Exception e){
        progress=null;failed=true;message=problem+" "+failure(e);
        // Never echo a custom URL or JSON response from a parser exception.
        technical=problem+"\n\n"+e.getClass().getSimpleName()+"\n"+failure(e);
        refreshViewers();
    }
    private void refresh(){
        if(advanced)return;
        boolean idle=progress==null;
        diagnostics.setVisibility(idle&&failed&&technical!=null?View.VISIBLE:View.GONE);
        primary.setEnabled(idle);primary.setAlpha(idle?1f:.75f);
        sourceRow.setEnabled(idle);sourceRow.setAlpha(idle?1f:.65f);
        boolean ready=UpdateProvider.file(this).isFile();
        String label=!idle?progress:offer!=null?(failed?"Повторить загрузку ":"Загрузить ")+offer.name:
                ready?"Установить "+downloadedVersion():failed?"Повторить проверку":"Проверить обновления";
        primary.setText(label);
        String text=idle?message:"";
        if(idle&&offer!=null&&!offer.notes.isEmpty())text+="\n\n"+offer.notes;
        status.setTextColor(failed?ERROR:PanelColors.BODY);status.setText(text);status.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void nextStep(){
        if(progress!=null)return;
        if(offer!=null)download(offer);
        else if(UpdateProvider.file(this).isFile())install();
        else check();
    }
    private static String failure(Exception e){
        if(e instanceof java.net.UnknownHostException||e instanceof java.net.ConnectException||e instanceof java.net.SocketTimeoutException)
            return "Проверьте интернет и повторите попытку.";
        if(e instanceof javax.net.ssl.SSLException)return "Не удалось проверить защищённое соединение с сервером.";
        if(e instanceof org.json.JSONException||e instanceof java.net.MalformedURLException)return "Проверьте адрес источника и формат файла версии.";
        String detail=e.getMessage();
        if(e instanceof IOException&&detail!=null&&detail.matches("[А-ЯЁ].*")&&!detail.contains("://"))return detail;
        return "Повторите попытку позже.";
    }
    private void check(){
        if(progress!=null)return;
        final String url=source();
        try{UpdateCore.https(url);}catch(Exception e){result("Проверьте HTTPS-адрес в разделе «Источник обновлений».",true);return;}
        offer=null;progress="Проверяем версию…";refreshViewers();
        new Thread(()->{
            try{
                ByteArrayOutputStream data=new ByteArrayOutputStream();UpdateCore.fetch(url,data,65536);
                Release r=new Release(new JSONObject(data.toString("UTF-8")));
                if(r.code<=own().getLongVersionCode())runOnUiThread(()->result("Установлена актуальная версия "+version(),false));
                else runOnUiThread(()->{offer=r;result("Доступна версия "+r.name,false);});
            }catch(Exception e){runOnUiThread(()->report("Не удалось проверить обновления.",e));}
        },"panel-update-check").start();
    }
    private void download(Release r){
        if(progress!=null)return;
        progress="Загружаем и проверяем APK…";refreshViewers();
        new Thread(()->{
            File temp=new File(getCacheDir(),"update.part");
            Exception error=null;
            try{
                try(FileOutputStream out=new FileOutputStream(temp)){UpdateCore.fetch(r.url,out,64L*1024*1024);out.getFD().sync();}
                UpdateCore.verifyHash(temp,r.hash);validate(temp,r.code);
                if(!temp.renameTo(UpdateProvider.file(this)))throw new IOException("Не удалось сохранить APK");
            }catch(Exception e){error=e;}finally{temp.delete();}
            final Exception reason=error;
            runOnUiThread(()->{
                if(reason!=null)report("Не удалось загрузить обновление.",reason);
                else{offer=null;result("Версия "+r.name+" загружена. Контрольная сумма, пакет и подпись проверены.",false);}
            });
        },"panel-update-download").start();
    }
    static Set<String> signers(PackageInfo p) throws IOException {
        if(p.signingInfo==null)throw new IOException("Не удалось прочитать подпись APK");
        Set<String> set=new HashSet<>();for(Signature s:p.signingInfo.getApkContentsSigners())set.add(s.toCharsString());
        if(set.isEmpty())throw new IOException("Пустая подпись APK");return set;
    }
    void validate(File file,long expected) throws Exception {
        PackageInfo local=own(),next=getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(next==null||!getPackageName().equals(next.packageName))throw new IOException("APK не является обновлением панели");
        if(next.getLongVersionCode()<=local.getLongVersionCode()||(expected>0&&next.getLongVersionCode()!=expected))throw new IOException("Версия загруженного APK: "+next.versionName+" ("+next.getLongVersionCode()+"), установленная: "+local.versionName+" ("+local.getLongVersionCode()+"). Нажмите «Проверить обновления» и загрузите новую версию");
        if(!signers(local).equals(signers(next)))throw new IOException("APK подписан другим ключом");
        if(next.applicationInfo!=null&&next.applicationInfo.minSdkVersion>android.os.Build.VERSION.SDK_INT)throw new IOException("Для APK нужна более новая версия Android");
    }
    private void install(){
        if(progress!=null)return;
        try{
            validate(UpdateProvider.file(this),0);
        }catch(Exception e){
            UpdateProvider.file(this).delete();
            report("Файл не прошёл проверку.",e);return;
        }
        try{
            if(!getPackageManager().canRequestPackageInstalls()){
                new PanelDialog.Builder(this).setTitle("Разрешение установки").setMessage("В настройках Android разрешите установку обновлений из «Шторки». После возвращения появится системное подтверждение установки.")
                    .setNegativeButton("Отмена",null).setPositiveButton("Открыть настройки",(d,w)->{
                        try{returningFromPermission=true;startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(Exception e){returningFromPermission=false;result("Не удалось открыть настройки Android. "+failure(e),true);}
                    }).show();return;
            }
            Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateProvider.URI,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("Обновление панели",UpdateProvider.URI));startActivity(i);
            result("Файл передан Android. Подтвердите установку в системном окне.",false);
        }catch(Exception e){report("Не удалось начать установку.",e);}
    }
}
