package local.notificationpanel;

import android.app.*;
import android.content.*;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.widget.*;
import java.util.*;
import local.notificationpanel.NotificationPolicy.Entry;

public class PanelActivity extends Activity {
    private static final int BG=PanelColors.BACKGROUND, CARD=PanelColors.SURFACE, TEXT=PanelColors.TEXT, MUTED=PanelColors.MUTED, BLUE=PanelColors.ACCENT;
    private SharedPreferences prefs;
    private CategoryModel categories;
    private LinearLayout root, list;
    private FrameLayout panelHost;
    private int glassTint=PanelGlass.DEFAULT_TINT;
    private ScrollView scroll;
    private ListView groupList;
    private final GroupAdapter groupAdapter=new GroupAdapter();
    private int renderMode=-1;
    private ImageButton clearAll;
    private Button connectionNotice;
    private Button workButton;
    private final HermesWork work=new HermesWork();
    private HermesCard hermes;
    private final ListenerState listenerState=new ListenerState();
    private final Runnable finishRebind=()->{if(this.visible)render();};
    private boolean reconnectRequested;
    private List<StatusBarNotification> clearTargets=Collections.emptyList();
    private final PendingSwipe<StatusBarNotification> pendingSwipe=new PendingSwipe<>();
    private int builtCards;
    private final android.util.LruCache<String,android.graphics.drawable.Drawable.ConstantState> icons=new android.util.LruCache<>(64);
    private final android.util.LruCache<String,String> labels=new android.util.LruCache<>(128);
    private TextView clockLabel,dateLabel,weatherLabel,weatherPlaceLabel;
    private LinearLayout weatherBox;
    private WeatherIcon weatherIcon;
    private void updateWeather(){
        if(weatherBox!=null)weather.bind(weatherBox,weatherIcon,weatherLabel,weatherPlaceLabel);
    }
    private WeatherController weather;
    private PanelBackdrop backdrop;
    private MusicCard music;
    private final Set<String> expanded=new HashSet<>();
    private final Map<String,Integer> showAll=new HashMap<>();
    private final Map<String,Long> openedAt=new HashMap<>();
    private final Map<String,Long> missingSince=new HashMap<>();
    private final List<String> readingOrder=new ArrayList<>();
    private final Runnable expireMissing=()->{if(this.visible)render();};
    private final Runnable refreshAfterSwipe=()->{if(this.visible)render();};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean visible, demo;
    private String requestedGroup;
    private String motionGroup;
    private int motionHeight;
    private final Runnable observer=()-> { if(visible) render(); };
    private final Runnable tick=new Runnable(){ public void run(){
        if(!visible)return;
        if(hermes!=null)hermes.update(!demo);
        if(clockLabel!=null)clockLabel.setText(android.text.format.DateFormat.format("HH:mm",new Date()).toString());
        SmsSource.sync();weather.refresh(false);SpletaSource.sync(false,null);updateWeather();if(dateLabel!=null)dateLabel.setText(new java.text.SimpleDateFormat("EEEE, d MMMM",new Locale("ru")).format(new Date()));
        handler.postDelayed(this,30000);
    }};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        if(b!=null)pendingReport=b.getString("reportToSave");
        weather=new WeatherController(this,this::updateWeather);
        requestedGroup=getIntent().getStringExtra(PanelWidget.GROUP);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        prefs=getSharedPreferences("panel_settings",MODE_PRIVATE);
        root=column(); root.setBackground(new ShadeBackground());
        root.setPadding(dp(18),dp(8),dp(18),0);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int top,bottom;
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());top=i.top;bottom=i.bottom;}
            else {top=insets.getSystemWindowInsetTop();bottom=insets.getSystemWindowInsetBottom();}
            v.setPadding(dp(18),top+dp(8),dp(18),bottom); return insets;
        });
        panelHost=new FrameLayout(this);
        panelHost.addView(root,new FrameLayout.LayoutParams(-1,-1));
        panelHost.setOnClickListener(v->finish());
        panelHost.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        backdrop=new PanelBackdrop(this,root);
        applyPlacement(getResources().getConfiguration());
        setContentView(panelHost);root.requestApplyInsets();backdrop.attach();
    }
    @Override protected void onDestroy(){if(backdrop!=null)backdrop.detach();super.onDestroy();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);requestedGroup=intent.getStringExtra(PanelWidget.GROUP);demo=false;if(visible)render();}
    private void applyPlacement(android.content.res.Configuration config){
        int mode=PanelPlacement.effective(prefs.getInt(PanelPlacement.SETTING,PanelPlacement.CENTER),
                config.smallestScreenWidthDp,config.screenWidthDp);
        boolean compact=mode!=PanelPlacement.FULL;
        int width=compact?dp(PanelPlacement.COMPACT_WIDTH_DP):-1;
        int gravity=mode==PanelPlacement.LEFT?Gravity.LEFT:mode==PanelPlacement.RIGHT?Gravity.RIGHT:Gravity.CENTER_HORIZONTAL;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)root.getLayoutParams();
        if(lp.width!=width||lp.gravity!=gravity){lp.width=width;lp.gravity=gravity;root.setLayoutParams(lp);}
        panelHost.setClickable(compact);
        root.setClickable(compact); // Consume taps inside the panel, including empty space.
        root.setImportantForAccessibility(compact?View.IMPORTANT_FOR_ACCESSIBILITY_NO:View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        int tint=PanelGlass.tint(prefs.getInt(PanelGlass.TINT,PanelGlass.DEFAULT_TINT));
        if(tint!=glassTint){
            glassTint=tint;groupAdapter.cache.clear();renderMode=-1;
            if(music!=null)music.setBackground(PanelGlass.card(glassTint,dp(16),dp(1)));
            if(hermes!=null)hermes.setBackground(PanelGlass.card(glassTint,dp(16),dp(1)));
        }
        backdrop.setAppearance(compact,glassTint,PanelGlass.savedTransparency(prefs,glassTint));
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){super.onConfigurationChanged(config);applyPlacement(config);}
    @Override public void onResume(){super.onResume();applyPlacement(getResources().getConfiguration());visible=true;readingOrder.clear();reloadCategories();NotificationBridge.watch(observer);SpletaSource.sync(true,null);render();music.start();weather.resume();handler.post(tick);if(prefs.getBoolean("edge_pending",false)&&Settings.canDrawOverlays(this))handler.post(this::enableEdge);}
    @Override public void onPause(){visible=false;if(hermes!=null)hermes.update(false);if(music!=null)music.stop();weather.pause();updateWeather();NotificationBridge.unwatch(observer);handler.removeCallbacks(tick);handler.removeCallbacks(expireMissing);handler.removeCallbacks(refreshAfterSwipe);handler.removeCallbacks(finishRebind);super.onPause();}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);if(code==735&&results.length>0&&results[0]==0)startForegroundService(new Intent(this,SpletaPushService.class));if(code==421){prefs.edit().putBoolean("edge_pending",false).apply();if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)enableEdge();else toast("Боковая панель не включена: нужно разрешить служебное уведомление.");}if(code==420)weather.permissionResult(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED);}
    private boolean unlocked(){KeyguardManager k=getSystemService(KeyguardManager.class);return k!=null&&!k.isDeviceLocked();}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String value,int sp,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);t.setPadding(0,dp(3),0,dp(3));return t;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextColor(BLUE);b.setTextSize(13);b.setAllCaps(false);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(14),0,dp(14),0);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(PanelColors.RIPPLE),shape(PanelColors.BUTTON,20),null));b.setOnClickListener(v->action.run());return b;}
    private void gap(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
    private void note(LinearLayout parent,String message){parent.addView(text(message,13,MUTED));}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private boolean access(){
        NotificationManager nm=getSystemService(NotificationManager.class);
        return nm!=null&&nm.isNotificationListenerAccessGranted(new ComponentName(this,NotificationBridge.class));
    }
    private boolean categorized(){return categories!=null&&categories.enabled;}
    private void reloadCategories(){
        boolean wasCategorized=categorized();
        categories=CategoryPreferences.load(this);
        if(wasCategorized||categorized())groupAdapter.cache.clear();
        if(wasCategorized!=categorized()){
            expanded.clear();showAll.clear();openedAt.clear();missingSince.clear();
            groupAdapter.clear();
        }
    }
    private String categoryKey(Entry entry){
        return categories.displayKey(CategoryPreferences.sourceKey(entry.sbn),entry.appKey());
    }
    private void openListenerAccess(){
        try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
        catch(ActivityNotFoundException|SecurityException ex){toast("В настройках Android найдите «Доступ к уведомлениям» и выберите Шторку.");}
    }
    private void requestReconnect(){
        if(!visible||!unlocked())return;
        if(!access()){openListenerAccess();return;}
        if(NotificationBridge.connected()){render();return;}
        if(listenerState.remaining(SystemClock.elapsedRealtime())>0)return;
        listenerState.request(SystemClock.elapsedRealtime());reconnectRequested=true;
        try{android.service.notification.NotificationListenerService.requestRebind(new ComponentName(this,NotificationBridge.class));}
        catch(RuntimeException denied){listenerState.reset();toast("Android не принял запрос. Проверьте доступ к уведомлениям.");}
        renderMode=-1;render();
    }
    private static final String ACCESS_HELP="Если связь не восстановилась, выключите и снова включите доступ для Шторки в настройках Android.";
    private void connectionDetails(){
        if(!unlocked()||NotificationBridge.connected())return;
        new PanelDialog.Builder(this).setTitle("Нет связи с Android")
                .setMessage("Системные уведомления не поступают. "+ACCESS_HELP)
                .setNeutralButton("Настройки доступа",(d,w)->openListenerAccess())
                .setPositiveButton("Подключить снова",(d,w)->requestReconnect()).show();
    }
    private void placeTool(LinearLayout parent,ImageButton tool){
        // Use the vector's own size and colors; only the clear icon has a visible disc.
        tool.clearColorFilter();
        tool.setScaleType(ImageView.ScaleType.CENTER);
        tool.setPadding(0,0,0,0);
        tool.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(PanelColors.RIPPLE),null,
                new android.graphics.drawable.InsetDrawable(shape(Color.WHITE,16),dp(9))));
        parent.addView(tool,new LinearLayout.LayoutParams(dp(48),dp(48)));
    }
    private void openWork(){
        HermesWork.Result result=work.open(visible&&!isFinishing()&&!isDestroyed(),unlocked(),
                this instanceof OverlayPanelActivity,SystemClock.elapsedRealtime(),
                url->startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url))
                        .addCategory(Intent.CATEGORY_BROWSABLE)));
        if(result==HermesWork.Result.CLOSE_OVERLAY)finish();
        if(result==HermesWork.Result.UNAVAILABLE)
            toast("Не удалось открыть Гермеса. Выберите браузер по умолчанию в настройках Android.");
    }
    private void render(){
        if(scroll==null){
        int panelDp=getResources().getConfiguration().screenWidthDp;
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout clockBlock=column();
        clockLabel=text(android.text.format.DateFormat.format("HH:mm",new Date()).toString(),64,TEXT);
        clockLabel.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));clockLabel.setLetterSpacing(-.03f);
        clockLabel.setMaxLines(1);clockLabel.setPadding(0,0,0,0);
        // Bound by the available pixels, not by the user's scaled minimum font size.
        clockLabel.setAutoSizeTextTypeUniformWithConfiguration(18,64,2,android.util.TypedValue.COMPLEX_UNIT_DIP);
        clockLabel.setIncludeFontPadding(false);clockLabel.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        clockBlock.addView(clockLabel,new LinearLayout.LayoutParams(-1,dp(76)));
        dateLabel=text(new java.text.SimpleDateFormat("EEEE, d MMMM",new Locale("ru")).format(new Date()),14,TEXT);
        dateLabel.setMaxLines(2);dateLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        clockBlock.addView(dateLabel,new LinearLayout.LayoutParams(-1,-2));
        top.addView(clockBlock,new LinearLayout.LayoutParams(0,-2,1));
        weatherBox=column();weatherBox.setGravity(Gravity.CENTER);weatherBox.setPadding(dp(2),0,dp(2),0);
        weatherBox.setMinimumHeight(dp(48));weatherBox.setFocusable(true);weatherBox.setOnClickListener(v->weather.details());
        LinearLayout reading=new LinearLayout(this);reading.setGravity(Gravity.CENTER);
        weatherIcon=new WeatherIcon(this);int side=dp(PanelPlacement.weatherIcon(panelDp));
        reading.addView(weatherIcon,new LinearLayout.LayoutParams(side,side));
        weatherLabel=text("",14,TEXT);weatherLabel.setGravity(Gravity.CENTER);weatherLabel.setMaxLines(1);
        weatherLabel.setPadding(0,0,0,0);weatherLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        reading.addView(weatherLabel,new LinearLayout.LayoutParams(0,side,1));weatherBox.addView(reading,new LinearLayout.LayoutParams(-1,-2));
        weatherPlaceLabel=text("",14,TEXT);weatherPlaceLabel.setMaxLines(1);
        weatherPlaceLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);weatherPlaceLabel.setGravity(Gravity.CENTER);
        weatherPlaceLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);weatherBox.addView(weatherPlaceLabel);
        top.addView(weatherBox,new LinearLayout.LayoutParams(dp(PanelPlacement.weatherWidth(panelDp)),-2));
        LinearLayout tools=column();
        placeTool(tools,iconButton(R.drawable.ic_panel_settings,"Настройки Шторки",this::settings));
        clearAll=iconButton(R.drawable.ic_clear_all,"Очистить уведомления",this::confirmClear);
        // Reserve the bottom slot even with no clearable items, keeping settings in place.
        clearAll.setVisibility(View.INVISIBLE);placeTool(tools,clearAll);
        top.addView(tools,new LinearLayout.LayoutParams(dp(48),-2));
        root.addView(top);gap(root,10);
        workButton=button("Гермес · Поручение",this::openWork);
        workButton.setContentDescription("Гермес · Поручение, открыть в браузере");
        LinearLayout.LayoutParams workLp=new LinearLayout.LayoutParams(-1,-2);workLp.bottomMargin=dp(8);
        root.addView(workButton,workLp);
        hermes=new HermesCard(this,button("Обновить",()->hermes.request()));
        hermes.setBackground(PanelGlass.card(glassTint,dp(16),dp(1)));
        LinearLayout.LayoutParams hermesLp=new LinearLayout.LayoutParams(-1,-2);hermesLp.bottomMargin=dp(8);
        root.addView(hermes,hermesLp);
        connectionNotice=button("",this::connectionDetails);
        connectionNotice.setBackground(shape(0xf2344050,15));connectionNotice.setTextColor(0xffffd6a5);
        connectionNotice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        connectionNotice.setVisibility(View.GONE);
        LinearLayout.LayoutParams noticeLp=new LinearLayout.LayoutParams(-1,-2);noticeLp.bottomMargin=dp(8);
        root.addView(connectionNotice,noticeLp);
        music=new MusicCard(this);music.setBackground(PanelGlass.card(glassTint,dp(16),dp(1)));LinearLayout.LayoutParams musicLp=new LinearLayout.LayoutParams(-1,-2);musicLp.bottomMargin=dp(12);root.addView(music,musicLp);
        scroll=new ScrollView(this);scroll.setFillViewport(true);list=column();scroll.addView(list);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        groupList=new ListView(this);groupList.setDivider(null);groupList.setCacheColorHint(Color.TRANSPARENT);groupList.setItemsCanFocus(true);groupList.setAdapter(groupAdapter);groupList.setClipToPadding(false);
        root.addView(groupList,new LinearLayout.LayoutParams(-1,0,1));
        }
        updateWeather();
        // Protect text on busy wallpaper without filling the panel between cards.
        float shadow=PanelGlass.clear(glassTint)?dp(4):dp(2);
        clockLabel.setShadowLayer(shadow,0,dp(1),Color.BLACK);
        dateLabel.setShadowLayer(shadow,0,dp(1),Color.BLACK);
        weatherLabel.setShadowLayer(shadow,0,dp(1),Color.BLACK);
        weatherPlaceLabel.setShadowLayer(shadow,0,dp(1),Color.BLACK);
        long nowMs=SystemClock.elapsedRealtime();
        ListenerState.Status status=listenerState.check(access(),NotificationBridge.connected(),nowMs);
        boolean waiting=status==ListenerState.Status.WAITING;
        boolean offline=waiting||status==ListenerState.Status.DISCONNECTED;
        handler.removeCallbacks(finishRebind);
        if(waiting)handler.postDelayed(finishRebind,listenerState.remaining(nowMs));
        if(reconnectRequested&&!waiting){
            reconnectRequested=false;
            if(status==ListenerState.Status.CONNECTED)toast("Шторка подключена к Android");
        }
        int mode=!unlocked()?0:demo?1:status==ListenerState.Status.NO_ACCESS?2:
                offline&&!SpletaSource.enabled()?(waiting?5:3):4;
        boolean partial=mode==4&&offline;
        workButton.setVisibility(mode==0?View.GONE:View.VISIBLE);
        hermes.update(visible&&mode!=0&&mode!=1);
        connectionNotice.setVisibility(partial?View.VISIBLE:View.GONE);
        if(partial){
            connectionNotice.setText(waiting?"Подключаемся к Android…":"Нет связи с Android · Восстановить");
            connectionNotice.setEnabled(!waiting);
        }
        groupList.setVisibility(mode==4?View.VISIBLE:View.GONE);scroll.setVisibility(mode==4?View.GONE:View.VISIBLE);
        if(mode!=4){clearTargets=Collections.emptyList();clearAll.setVisibility(View.INVISIBLE);if(renderMode==mode)return;list.removeAllViews();groupAdapter.clear();}renderMode=mode;
        if(mode==0){note(card(),"Разблокируйте устройство, чтобы увидеть уведомления.");return;}
        if(mode==1){renderDemo();return;}
        if(mode==2){
            LinearLayout box=card();box.addView(text("Подключите уведомления",21,TEXT));
            note(box,"Шторка показывает активные уведомления Android. Сохранение текстовых копий на устройстве включается отдельно.");
            gap(box,12);box.addView(button("Открыть доступ к уведомлениям",this::openListenerAccess));
            gap(box,6);box.addView(button("Посмотреть пример",()->{demo=true;render();}));return;
        }
        if(mode==3||mode==5){
            LinearLayout box=card();box.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            box.addView(text(waiting?"Подключаемся к Android…":"Нет связи с Android",21,TEXT));
            note(box,waiting?"Ждём подтверждения от системы.":"Доступ разрешён, но Шторка не получает системные уведомления.");
            if(!waiting){
                gap(box,10);box.addView(new AuxiliaryUi(this).button("Подключить снова",true,this::requestReconnect));
                gap(box,8);note(box,ACCESS_HELP);box.addView(new AuxiliaryUi(this).button("Открыть настройки доступа",false,this::openListenerAccess));
            }
            return;
        }
        List<StatusBarNotification> snapshot=NotificationBridge.snapshot();
        List<Entry> entries=NotificationPolicy.entries(this,snapshot);
        boolean byCategory=categorized();
        LinkedHashMap<String,List<Entry>> groups=byCategory?Grouping.group(entries,this::categoryKey):Grouping.group(entries);
        if(byCategory)groups=categories.ordered(groups);
        long swipeNow=SystemClock.uptimeMillis();
        long swipeExpiry=pendingSwipe.update(snapshot,swipeNow);
        handler.removeCallbacks(refreshAfterSwipe);
        if(swipeExpiry!=Long.MAX_VALUE){
            // Filter after grouping so an acknowledged swipe cannot uncover a hidden summary.
            groups.values().removeIf(es->{es.removeIf(e->pendingSwipe.contains(e.sbn));return es.isEmpty();});
            handler.postAtTime(refreshAfterSwipe,swipeExpiry);
        }
        // Widget intents still identify the original app/profile; only open a category
        // if it actually contains a visible notification from that source.
        String focus=byCategory?categoryFocus(groups,requestedGroup):requestedGroup;
        if(focus!=null&&groups.containsKey(focus)){expanded.add(focus);openedAt.put(focus,SystemClock.elapsedRealtime());requestedGroup=null;}
        // Apps may cancel and repost all remaining notifications after a read action.
        // Keep UI state briefly, but never keep obsolete notification content or actions.
        Set<String> keys=groups.keySet();long now=SystemClock.elapsedRealtime();
        handler.removeCallbacks(expireMissing);long nextExpiry=Long.MAX_VALUE;
        for(String key:new HashSet<>(expanded)){
            if(keys.contains(key)){missingSince.remove(key);continue;}
            long since=missingSince.computeIfAbsent(key,k->now);
            if(now-since>=5000){expanded.remove(key);showAll.remove(key);openedAt.remove(key);missingSince.remove(key);}
            else nextExpiry=Math.min(nextExpiry,5000-(now-since));
        }
        missingSince.keySet().retainAll(expanded);
        if(nextExpiry!=Long.MAX_VALUE)handler.postDelayed(expireMissing,nextExpiry);
        if(byCategory||expanded.isEmpty()){readingOrder.clear();readingOrder.addAll(keys);}
        else{
            readingOrder.removeIf(k->!keys.contains(k)&&!expanded.contains(k));
            for(String key:keys)if(!readingOrder.contains(key))readingOrder.add(key);
            LinkedHashMap<String,List<Entry>> stable=new LinkedHashMap<>();
            for(String key:readingOrder)if(groups.containsKey(key))stable.put(key,groups.get(key));
            groups=stable;
        }
        int count=0;
        List<StatusBarNotification> targets=new ArrayList<>();
        for(List<Entry> es:groups.values())for(Entry e:es){
            count++;
            if(NotificationPolicy.canClearFromPanel(this,e.sbn))targets.add(e.sbn);
        }
        clearTargets=targets;
        clearAll.setVisibility(targets.isEmpty()?View.INVISIBLE:View.VISIBLE);
        int sections=0;for(String key:keys)if(CategoryModel.isCategoryKey(key))sections++;
        int apps=groups.size()-sections;
        String description=count+" "+plural(count,"уведомление","уведомления","уведомлений");
        if(sections>0)description+=" · "+sections+" "+plural(sections,"группа","группы","групп");
        if(apps>0)description+=" · "+apps+" "+plural(apps,"приложение","приложения","приложений")+(byCategory?" без раздела":"");
        groupList.setContentDescription(description);
        groupAdapter.update(groups,focus);
    }
    private String categoryFocus(Map<String,List<Entry>> groups,String source){
        if(source==null)return null;
        for(Map.Entry<String,List<Entry>> group:groups.entrySet())
            for(Entry entry:group.getValue())if(source.equals(entry.app))return group.getKey();
        return null;
    }
    private final class GroupAdapter extends BaseAdapter {
        private final List<String> keys=new ArrayList<>();
        private String pendingAnchor;private int pendingAnchorY;
        private Map<String,List<Entry>> data=new LinkedHashMap<>();
        private final Map<String,Long> ids=new HashMap<>();private long nextId=1;
        private final LinkedHashMap<String,CachedCard> cache=new LinkedHashMap<>(32,.75f,true);
        private final class CachedCard {
            View view;List<Entry> entries;boolean open;int limit;
            boolean same(String key,List<Entry> now){if(open!=expanded.contains(key)||limit!=showAll.getOrDefault(key,prefs.getInt("rows",3))||entries.size()!=now.size())return false;for(int i=0;i<now.size();i++)if(entries.get(i).sbn!=now.get(i).sbn)return false;return true;}
        }
        public int getCount(){return keys.size();}public Object getItem(int p){return data.get(keys.get(p));}public long getItemId(int p){return ids.get(keys.get(p));}public boolean hasStableIds(){return true;}
        public View getView(int p,View recycled,ViewGroup parent){
            String key=keys.get(p);List<Entry> entries=data.get(key);CachedCard cached=cache.get(key);
            if(cached==null||!cached.same(key,entries)){
                int previousHeight=key.equals(motionGroup)?motionHeight:0;
                cached=new CachedCard();cached.entries=new ArrayList<>(entries);cached.open=expanded.contains(key);cached.limit=showAll.getOrDefault(key,prefs.getInt("rows",3));cached.view=CategoryModel.isCategoryKey(key)?categoryCard(key,entries):appCard(key,entries);cache.put(key,cached);
                if(key.equals(motionGroup)){
                    motionGroup=null;
                    if(previousHeight>0&&android.animation.ValueAnimator.areAnimatorsEnabled())cached.view=new GroupMotionLayout(PanelActivity.this,cached.view,previousHeight,cached.open);
                }
                if(cache.size()>24){Iterator<String> it=cache.keySet().iterator();it.next();it.remove();}
            }return cached.view;
        }
        void prepareMotion(String key){
            CachedCard card=cache.get(key);
            motionGroup=key;
            motionHeight=card!=null&&card.view.isAttachedToWindow()?card.view.getHeight():0;
        }
        void clear(){data.clear();keys.clear();cache.clear();pendingAnchor=null;motionGroup=null;motionHeight=0;notifyDataSetChanged();}
        void update(LinkedHashMap<String,List<Entry>> groups,String focus){
            int first=groupList.getFirstVisiblePosition();String anchor=first<keys.size()?keys.get(first):null;int y=groupList.getChildCount()>0?groupList.getChildAt(0).getTop():0;
            if(pendingAnchor!=null){
                if(groups.containsKey(pendingAnchor)){anchor=pendingAnchor;y=pendingAnchorY;pendingAnchor=null;}
                else if(!expanded.contains(pendingAnchor))pendingAnchor=null;
            }
            if(pendingAnchor==null&&anchor!=null&&!groups.containsKey(anchor)&&expanded.contains(anchor)){pendingAnchor=anchor;pendingAnchorY=y;}
            View focused=findAccessFocus(groupList);String focusTag=focused!=null&&focused.getTag() instanceof String?(String)focused.getTag():null;
            data=groups;keys.clear();keys.addAll(groups.keySet());cache.keySet().retainAll(groups.keySet());
            for(String key:keys)if(!ids.containsKey(key))ids.put(key,nextId++);
            notifyDataSetChanged();
            if(focus!=null&&keys.contains(focus))groupList.setSelectionFromTop(keys.indexOf(focus),0);
            else if(anchor!=null&&keys.contains(anchor))groupList.setSelectionFromTop(keys.indexOf(anchor),y);
            if(focusTag!=null)groupList.post(()->{View target=groupList.findViewWithTag(focusTag);if(target!=null&&!target.isAccessibilityFocused())target.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,null);});
        }
    }
    private View findAccessFocus(View v){if(v.isAccessibilityFocused())return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=findAccessFocus(((ViewGroup)v).getChildAt(i));if(found!=null)return found;}return null;}
    private ImageButton iconButton(int icon,String label,Runnable action){ImageButton b=new ImageButton(this);b.setImageResource(icon);b.setColorFilter(BLUE);b.setContentDescription(label);b.setPadding(dp(12),dp(12),dp(12),dp(12));b.setMinimumHeight(dp(48));b.setMinimumWidth(dp(48));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(PanelColors.RIPPLE),null,shape(Color.WHITE,20)));b.setOnClickListener(v->action.run());return b;}
    private android.graphics.drawable.Drawable appIcon(String pkg)throws Exception{
        android.graphics.drawable.Drawable.ConstantState cached=icons.get(pkg);if(cached!=null)return cached.newDrawable(getResources());
        Context pc=createPackageContext(pkg,0);android.graphics.drawable.Drawable icon=pc.getApplicationInfo().loadIcon(pc.getPackageManager());if(icon.getConstantState()!=null)icons.put(pkg,icon.getConstantState());return icon;
    }

    private String appName(StatusBarNotification s){
        if(SmsSource.owns(s))return "SMS";
        if(SpletaSource.owns(s))return "Spleta";
        String cached=labels.get(s.getUser()+":"+s.getPackageName());if(cached!=null)return cached;
        String label=s.getPackageName();
        try { Context c=createPackageContext(s.getPackageName(),0); ApplicationInfo ai=c.getApplicationInfo();label=String.valueOf(c.getPackageManager().getApplicationLabel(ai)); }
        catch(Exception ignored){}
        if(!s.getUser().equals(android.os.Process.myUserHandle()))label+=" · другой профиль";
        labels.put(s.getUser()+":"+s.getPackageName(),label);return label;
    }
    private String plural(int n,String one,String few,String many){int m=n%100;if(m>=11&&m<=14)return many;return n%10==1?one:(n%10>=2&&n%10<=4?few:many);}
    private GradientDrawable glass(){return PanelGlass.card(glassTint,dp(24),dp(1));}
    private LinearLayout card(){LinearLayout c=column();c.setPadding(dp(16),dp(13),dp(16),dp(13));c.setBackground(glass());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);list.addView(c,lp);return c;}
    private TextView cardText(String value,int sp,int color){TextView t=text(value,sp,color);t.setIncludeFontPadding(false);t.setPadding(0,dp(1),0,dp(1));return t;}
    private View appCard(String key,List<Entry> entries){
        builtCards++;
        Entry first=entries.get(0);boolean open=expanded.contains(key);
        FrameLayout stack=new FrameLayout(this);stack.setTag(key);stack.setLayoutParams(new AbsListView.LayoutParams(-1,-2));stack.setPadding(0,0,0,dp(5));
        if(!open&&entries.size()>1){
            for(int i=2;i>=1;i--){View layer=new View(this);layer.setBackground(shape(PanelGlass.stack(glassTint,i==2),23));FrameLayout.LayoutParams layerLp=new FrameLayout.LayoutParams(-1,dp(24),Gravity.BOTTOM);layerLp.leftMargin=dp(i*7);layerLp.rightMargin=dp(i*7);layerLp.bottomMargin=dp((2-i)*5);stack.addView(layer,layerLp);}
        }
        LinearLayout c=column();c.setPadding(dp(12),dp(4),dp(12),dp(4));c.setBackground(glass());FrameLayout.LayoutParams contentLp=new FrameLayout.LayoutParams(-1,-2);contentLp.bottomMargin=dp(!open&&entries.size()>1?10:0);stack.addView(c,contentLp);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        try{ImageView icon=new ImageView(this);icon.setImageDrawable(SmsSource.owns(first.sbn)?getDrawable(R.drawable.ic_sms):SpletaSource.owns(first.sbn)?getDrawable(R.drawable.ic_spleta):appIcon(first.sbn.getPackageName()));icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(22),dp(22));ip.rightMargin=dp(10);header.addView(icon,ip);}catch(Exception ignored){}
        LinearLayout captions=column();TextView label=cardText(appName(first.sbn),12,MUTED);label.setTypeface(Typeface.create("sans-serif-medium",0));label.setMaxLines(1);label.setEllipsize(android.text.TextUtils.TruncateAt.END);captions.addView(label);
        header.addView(captions,new LinearLayout.LayoutParams(0,-2,1));
        TextView time=cardText(android.text.format.DateFormat.getTimeFormat(this).format(new Date(first.time())),11,MUTED);time.setPadding(dp(8),0,dp(9),0);header.addView(time);
        TextView badge=cardText(String.valueOf(entries.size()),12,TEXT);badge.setGravity(Gravity.CENTER);badge.setMinWidth(dp(25));badge.setMinHeight(dp(25));badge.setPadding(dp(5),0,dp(5),0);header.addView(badge,new LinearLayout.LayoutParams(-2,-2));
        header.setMinimumHeight(dp(open?48:28));header.setFocusable(true);header.setTag("group:"+key);header.setPadding(0,dp(3),0,dp(3));header.setContentDescription(appName(first.sbn)+", "+entries.size()+" уведомлений, "+(open?"свернуть":"раскрыть"));
        header.setOnClickListener(v->{groupAdapter.prepareMotion(key);if(open){expanded.remove(key);showAll.remove(key);}else{expanded.add(key);openedAt.put(key,SystemClock.elapsedRealtime());}render();});c.addView(header);
        if(!open){
            String subject=title(first.n,"");
            String snippet=CategoryPreview.preview(first.n);
            if(!subject.isEmpty()&&!subject.equals(appName(first.sbn))){
                TextView preview=cardText(subject,15,TEXT);preview.setTypeface(Typeface.create("sans-serif-medium",0));
                preview.setMaxLines(1);preview.setEllipsize(android.text.TextUtils.TruncateAt.END);c.addView(preview);
            }
            if(!snippet.isEmpty()&&!snippet.equals(subject)){
                TextView message=cardText(snippet,14,PanelColors.BODY);message.setMaxLines(2);
                message.setEllipsize(android.text.TextUtils.TruncateAt.END);c.addView(message);
            }
            c.setMinimumHeight(dp(48));c.setOnClickListener(v->header.performClick());c.setFocusable(true);
            header.setClickable(false);header.setFocusable(false);header.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            c.setContentDescription(appName(first.sbn)+", "+entries.size()+" "+plural(entries.size(),"уведомление","уведомления","уведомлений")+". "+subject+". "+snippet+". Раскрыть");
            return swipeStack(stack,key,entries,null);
        }
        addCollapseIndicator(header);
        int max=showAll.getOrDefault(key,prefs.getInt("rows",3));
        for(int i=0;i<Math.min(entries.size(),max);i++) child(c,entries.get(i));
        if(entries.size()>max)c.addView(button("Ещё "+(entries.size()-max),()->{groupAdapter.prepareMotion(key);showAll.put(key,max+10);render();}));
        return swipeStack(stack,key,entries,header);
    }
    private int categoryIcon(String id){
        switch(id){
            case CategoryModel.MESSAGES:return R.drawable.ic_category_messages;
            case CategoryModel.MAIL:return R.drawable.ic_category_mail;
            case CategoryModel.PURCHASES:return R.drawable.ic_category_purchases;
            default:return R.drawable.ic_category_other;
        }
    }
    private View categoryCard(String key,List<Entry> entries){
        builtCards++;
        Entry first=entries.get(0);
        CategoryModel.Group category=categories.groupFor(CategoryPreferences.sourceKey(first.sbn));
        boolean open=expanded.contains(key);
        FrameLayout stack=new FrameLayout(this);
        stack.setTag(key);stack.setLayoutParams(new AbsListView.LayoutParams(-1,-2));
        stack.setPadding(0,0,0,dp(6));
        int layers=open?0:Math.min(2,entries.size()-1);
        for(int i=layers;i>0;i--){
            View layer=new View(this);layer.setBackground(shape(PanelGlass.stack(glassTint,i==2),19));
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,dp(25),Gravity.BOTTOM);
            lp.setMargins(dp(i*8),0,dp(i*8),dp((layers-i)*4));stack.addView(layer,lp);
        }
        LinearLayout c=column();c.setPadding(dp(12),open?0:dp(6),dp(12),dp(8));
        c.setBackground(PanelGlass.card(glassTint,dp(20),dp(1)));
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2);
        cp.bottomMargin=dp(layers*4);stack.addView(c,cp);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(open?48:28));
        ImageView icon=new ImageView(this);icon.setImageResource(categoryIcon(category.id));
        icon.setColorFilter(AuxiliaryUi.ACCENT);icon.setBackground(shape(PanelColors.BADGE,7));icon.setPadding(dp(4),dp(4),dp(4),dp(4));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(26),dp(26));ip.rightMargin=dp(10);header.addView(icon,ip);
        TextView label=cardText(category.name,14,TEXT);label.setTypeface(Typeface.create("sans-serif-medium",0));
        label.setMaxLines(1);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        String time=android.text.format.DateFormat.getTimeFormat(this).format(new Date(first.time()));
        if(!open){
            TextView at=cardText(time,12,MUTED);at.setPadding(dp(5),0,dp(9),0);header.addView(at);
            View separator=new View(this);separator.setBackgroundColor(0x608ba4bc);
            header.addView(separator,new LinearLayout.LayoutParams(dp(1),dp(13)));
        }
        TextView badge=cardText(String.valueOf(entries.size()),14,TEXT);badge.setTypeface(null,Typeface.BOLD);
        badge.setPadding(dp(10),0,dp(3),0);header.addView(badge);
        String description=category.name+", "+entries.size()+" "+plural(entries.size(),"уведомление","уведомления","уведомлений");
        Runnable toggle=()->{
            groupAdapter.prepareMotion(key);
            if(open){expanded.remove(key);showAll.remove(key);}
            else{expanded.add(key);openedAt.put(key,SystemClock.elapsedRealtime());}
            render();
        };
        c.addView(header);
        if(!open){
            String app=appName(first.sbn);
            String subject=title(first.n,app);
            String preview=subject+(subject.equals(app)?"":" · "+app)+", "+time;
            boolean large=getResources().getConfiguration().fontScale>1.25f;
            LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
            heading.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            TextView latest=cardText(subject,15,TEXT);latest.setTypeface(Typeface.create("sans-serif-medium",0));
            latest.setMaxLines(large?2:1);latest.setEllipsize(android.text.TextUtils.TruncateAt.END);
            latest.setPadding(0,dp(3),0,dp(1));heading.addView(latest,new LinearLayout.LayoutParams(0,-2,1));
            if(!subject.equals(app)){
                TextView source=cardText(app,12,MUTED);source.setMaxLines(1);
                source.setMaxWidth(dp(Math.min(152,getResources().getConfiguration().screenWidthDp*.31f)));
                source.setEllipsize(android.text.TextUtils.TruncateAt.END);source.setPadding(dp(8),0,0,0);heading.addView(source);
            }
            c.addView(heading);
            String message=CategoryPreview.preview(first.n);
            boolean showMessage=!message.isEmpty()&&!message.equals(subject.trim());
            if(showMessage){
                TextView snippet=cardText(message,14,PanelColors.BODY);snippet.setMaxLines(large?2:1);
                snippet.setEllipsize(android.text.TextUtils.TruncateAt.END);
                snippet.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);c.addView(snippet);
            }
            Set<String> seen=new HashSet<>();seen.add(first.app);
            List<String> others=new ArrayList<>();int extra=0;
            for(Entry item:entries)if(seen.add(item.app)){
                if(others.size()<2)others.add(appName(item.sbn));else extra++;
            }
            String sources=others.isEmpty()?"":"Ещё: "+android.text.TextUtils.join(", ",others)+(extra>0?" +"+extra:"");
            if(!sources.isEmpty()){
                TextView text=cardText(sources,11,MUTED);text.setMaxLines(1);
                text.setEllipsize(android.text.TextUtils.TruncateAt.END);
                text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);c.addView(text);
            }
            c.setTag("group:"+key);c.setFocusable(true);
            c.setContentDescription(description+". "+preview+(showMessage?". "+message:"")+(sources.isEmpty()?"":". "+sources)+". Раскрыть");
            header.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            latest.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            c.setOnClickListener(v->toggle.run());
            return swipeStack(stack,key,entries,null);
        }
        header.setTag("group:"+key);header.setContentDescription(description+", свернуть");
        header.setFocusable(true);header.setOnClickListener(v->toggle.run());
        addCollapseIndicator(header);
        int max=showAll.getOrDefault(key,prefs.getInt("rows",3));
        for(int i=0;i<Math.min(entries.size(),max);i++)child(c,entries.get(i),true);
        if(entries.size()>max)c.addView(button("Ещё "+(entries.size()-max),()->{
            groupAdapter.prepareMotion(key);showAll.put(key,max+10);render();
        }));
        return swipeStack(stack,key,entries,header);
    }
    private void hideWhileSwipeSettles(List<StatusBarNotification> targets){
        pendingSwipe.add(targets,SystemClock.uptimeMillis());
        handler.removeCallbacks(refreshAfterSwipe);
        handler.post(refreshAfterSwipe);
    }
    private View swipeStack(FrameLayout stack,String key,List<Entry> entries,View header){
        boolean category=CategoryModel.isCategoryKey(key);
        List<StatusBarNotification> targets=new ArrayList<>();
        for(Entry item:entries){
            if(category?NotificationPolicy.canClearFromPanel(this,item.sbn):item.sbn.isClearable())targets.add(item.sbn);
        }
        if(targets.isEmpty())return stack;
        SwipeDismissLayout swipe=new SwipeDismissLayout(this,()->{
            if(!visible||!unlocked()||!access())return false;
            long duration=prefs.getInt("stack_snooze_minutes",15)*60000L;
            List<StatusBarNotification> accepted;
            if(category){
                accepted=NotificationBridge.swipeCategory(this,key,targets,duration);
            }else{
                boolean ok=duration>0?NotificationBridge.snoozeBatch(targets,duration):NotificationBridge.dismissBatch(targets);
                accepted=ok?targets:Collections.emptyList();
            }
            if(accepted.isEmpty()){
                toast("Не удалось убрать уведомления. Проверьте группу и повторите свайп.");
                handler.post(refreshAfterSwipe);return false;
            }
            hideWhileSwipeSettles(accepted);
            if(accepted.size()<targets.size())toast("Часть уведомлений изменилась или осталась в группе.");
            // Restore the container if it still has protected or unaccepted rows.
            if(accepted.size()!=entries.size())return false;
            expanded.remove(key);showAll.remove(key);openedAt.remove(key);missingSince.remove(key);
            return true;
        });
        swipe.setTag("stack:"+key);swipe.setLayoutParams(new AbsListView.LayoutParams(-1,-2));
        stack.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));swipe.addView(stack);
        if(header!=null)swipe.setGestureRegion(header);
        return swipe;
    }
    private String title(Notification n,String fallback){
        CharSequence t=n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if(t==null||t.toString().trim().isEmpty())t=n.extras.getCharSequence(Notification.EXTRA_TITLE);
        return t==null||t.toString().trim().isEmpty()?fallback:t.toString().trim();
    }
    private String title(Entry entry){return title(entry.n,appName(entry.sbn));}
    private String body(Notification n){
        String value=CategoryPreview.body(n);
        return value.isEmpty()?"Текст не передан или скрыт Android":value;
    }
    private void child(LinearLayout parent,Entry e){child(parent,e,false);}
    private void child(LinearLayout parent,Entry e,boolean showSource){
        LinearLayout content=e.sbn.isClearable()?new SwipeDismissLayout(this,()->{
            if(!current(e)||!NotificationBridge.dismiss(e.key()))return false;
            hideWhileSwipeSettles(Collections.singletonList(e.sbn));
            return true;
        }):column();
        content.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(content,new LinearLayout.LayoutParams(-1,-2));
        View line=new View(this);line.setBackgroundColor(PanelColors.DIVIDER);
        content.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));

        CompactRow row=new CompactRow(this);
        content.addView(row,new LinearLayout.LayoutParams(-1,-2));
        row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(PanelColors.RIPPLE),null,shape(Color.WHITE,10)));
        String app=appName(e.sbn),subject=title(e);
        String time=android.text.format.DateFormat.getTimeFormat(this).format(new Date(e.time()));
        boolean canOpen=e.n.contentIntent!=null||SmsSource.owns(e.sbn)||LocalNotifications.owns(e.sbn);
        row.setTag((canOpen?"open:":"detail:")+e.key());
        row.setFocusable(true);
        row.setOnClickListener(v->{if(canOpen)open(e);else showText(e);});
        row.setScreenReaderFocusable(true);

        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setBaselineAligned(false);
        row.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        if(showSource){
            ImageView icon=new ImageView(this);
            try{icon.setImageDrawable(SmsSource.owns(e.sbn)?getDrawable(R.drawable.ic_sms):SpletaSource.owns(e.sbn)?getDrawable(R.drawable.ic_spleta):appIcon(e.sbn.getPackageName()));}
            catch(Exception unavailable){icon.setImageResource(R.drawable.ic_panel);}
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(20),dp(20));
            ip.setMarginEnd(dp(8));ip.topMargin=dp(6);heading.addView(icon,ip);
        }
        TextView sender=cardText(subject,15,TEXT);sender.setTypeface(Typeface.create("sans-serif-medium",0));
        sender.setMaxLines(1);sender.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView source=showSource&&!subject.equals(app)?cardText(app,12,MUTED):null;
        if(source!=null)source.setMaxLines(1);
        CompactRow.Caption caption=new CompactRow.Caption(this,sender,source,dp(8));
        caption.setPadding(0,dp(6),0,0);
        heading.addView(caption,new LinearLayout.LayoutParams(0,-2,1));
        TextView at=cardText(time,11,MUTED);at.setPaddingRelative(dp(6),dp(6),0,0);at.setMaxLines(1);
        heading.addView(at,new LinearLayout.LayoutParams(-2,-2));
        ImageButton more=iconButton(R.drawable.ic_more,"Другие действия: "+subject,()->showActions(e));
        more.setPadding(dp(12),dp(15),dp(12),dp(9));more.setTag("more:"+e.key());
        heading.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));

        // The text starts below the menu's whole hit area, not underneath its right edge.
        TextView message=cardText(body(e.n),14,PanelColors.BODY);
        message.setPadding(0,0,0,dp(8));message.setMaxLines(2);
        message.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(message,new LinearLayout.LayoutParams(-1,-2));
        row.setContentDescription((showSource&&!subject.equals(app)?app+", ":"")+subject+", "+time+". "+message.getText()+". "+(canOpen?"Открыть":"Подробнее"));
    }
    private void showText(Entry e){
        if(!current(e))return;
        boolean hidden=CategoryPreview.redacted(e.n);
        String explanation="Вместо сообщения Шторка получила пометку о конфиденциальности. Android может показывать текст в системной шторке, но скрывать его от других приложений.\n\nПосмотрите сообщение в «"+appName(e.sbn)+"» или в системной шторке Android.";
        new PanelDialog.Builder(this).setTitle(hidden?"Почему текст скрыт?":title(e))
                .setMessage(hidden?explanation:body(e.n)).setPositiveButton("Закрыть",null).show();
    }
    private void showActions(Entry e){
        if(!current(e))return;
        List<String> labels=new ArrayList<>();List<Runnable> callbacks=new ArrayList<>();
        if(e.n.actions!=null)for(Notification.Action a:e.n.actions){
            if(a==null||a.actionIntent==null)continue;
            labels.add(isReadAction(a)?"Отметить прочитанным":String.valueOf(a.title));
            callbacks.add(()->action(e,a));
        }
        labels.add(CategoryPreview.redacted(e.n)?"Почему текст скрыт?":"Показать весь текст");
        callbacks.add(()->showText(e));
        labels.add("Диагностика уведомления");callbacks.add(()->showReport(e));
        int groupRow=labels.size();labels.add("Группа приложения");callbacks.add(()->assignCategory(e));
        int destructive=-1;
        if(e.sbn.isClearable()){
            destructive=labels.size();
            labels.add(SmsSource.owns(e.sbn)||SpletaSource.owns(e.sbn)?"Скрыть в Шторке…":"Убрать уведомление…");
            callbacks.add(()->confirmDismiss(e));
        }
        String group=categories.groupFor(CategoryPreferences.sourceKey(e.sbn)).label();
        new PanelDialog.Builder(this).setTitle(appName(e.sbn)).setMessage(title(e)+" · "+
                android.text.format.DateFormat.getTimeFormat(this).format(new Date(e.time())))
                .setItemDetail(groupRow,group).setDestructiveItem(destructive)
                .setItems(labels.toArray(new String[0]),(d,index)->{if(visible&&access()&&current(e))callbacks.get(index).run();}).show();
    }
    private static final int SAVE_REPORT=809;
    private String pendingReport;
    private void showReport(Entry e){
        if(!visible||!current(e))return;
        final String report=NotificationReport.create(e.sbn);
        new PanelDialog.Builder(this).setTitle("Диагностика уведомления")
                .setMessage(report+"\n\nВ отчёте нет имён, названий чатов и переписки. Для сохранения выберите папку на устройстве или в подключённом облаке.")
                .setItems(new String[]{"Скопировать отчёт","Сохранить отчёт…"},(d,index)->{
                    if(!visible||!current(e))return;
                    if(index==0)copyReport(report);else saveReport(report);
                }).show();
    }
    private void copyReport(String report){
        try{
            ClipData clip=ClipData.newPlainText("Диагностика Шторки",report);
            PersistableBundle flags=new PersistableBundle();
            flags.putBoolean("android.content.extra.IS_SENSITIVE",true);
            clip.getDescription().setExtras(flags);
            getSystemService(ClipboardManager.class).setPrimaryClip(clip);
            if(Build.VERSION.SDK_INT<33)toast("Отчёт скопирован");
        }catch(RuntimeException failure){toast("Не удалось скопировать отчёт");}
    }
    private void saveReport(String report){
        if(pendingReport!=null){toast("Сначала завершите сохранение отчёта");return;}
        pendingReport=report;
        Intent picker=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"Shtorka-report.txt");
        try{startActivityForResult(picker,SAVE_REPORT);}
        catch(RuntimeException failure){pendingReport=null;toast("Не удалось открыть выбор папки. Скопируйте отчёт.");}
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        if(pendingReport!=null)state.putString("reportToSave",pendingReport);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SAVE_REPORT)return;
        String report=pendingReport;pendingReport=null;
        if(result!=RESULT_OK)return;
        android.net.Uri uri=data==null?null:data.getData();
        if(report==null||uri==null||!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())||!unlocked()||!access()){
            toast("Отчёт не сохранён. Откройте диагностику заново.");return;
        }
        // Never block the UI while writing to a cloud-backed document provider.
        Context app=getApplicationContext();
        new Thread(()->{
            try(java.io.OutputStream out=app.getContentResolver().openOutputStream(uri,"w")){
                if(out==null)throw new java.io.IOException();
                out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }catch(java.io.IOException|RuntimeException failure){
                new Handler(Looper.getMainLooper()).post(()->Toast.makeText(app,"Не удалось сохранить отчёт. Выберите другую папку.",Toast.LENGTH_LONG).show());return;
            }
            new Handler(Looper.getMainLooper()).post(()->Toast.makeText(app,"Отчёт сохранён",Toast.LENGTH_SHORT).show());
        },"save-diagnostic-report").start();
    }
    private void confirmDismiss(Entry e){
        boolean local=SmsSource.owns(e.sbn)||SpletaSource.owns(e.sbn);
        String message=SmsSource.owns(e.sbn)?"SMS останется в приложении сообщений. Статус чтения не изменится.":
                SpletaSource.owns(e.sbn)?"На портале Spleta уведомление и статус чтения не изменятся.":
                LocalNotifications.owns(e.sbn)?"Сохранённая на устройстве копия будет удалена.":
                "Уведомление исчезнет и из системной шторки Android.";
        new PanelDialog.Builder(this).setTitle(local?"Скрыть в Шторке?":"Убрать уведомление?").setMessage(message)
                .setNegativeButton("Отмена",null).setPositiveButton(local?"Скрыть":"Убрать",(d,w)->{
                    if(current(e)&&!NotificationBridge.dismiss(e.key()))toast("Уведомление уже недоступно");
                }).show();
    }
    private void assignCategory(Entry entry){
        if(!current(entry))return;
        String key=CategoryPreferences.sourceKey(entry.sbn);
        CategoryPicker.show(this,key,appName(entry.sbn),updated->{
            reloadCategories();
            if(updated.enabled)requestedGroup=entry.app;
            render();
            CategoryModel.Group target=updated.groupFor(key);
            String result=target.standalone()?"Без раздела · отдельная стопка":"Группа: "+target.label();
            toast(result+(updated.enabled?"":" · применяется в режиме «По группам»"));
        });
    }
    private void addCollapseIndicator(LinearLayout header){
        ImageView arrow=new ImageView(this);arrow.setImageResource(R.drawable.ic_expand_less);
        arrow.setColorFilter(MUTED);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(arrow,new LinearLayout.LayoutParams(dp(36),dp(24)));
    }
    private boolean isReadAction(Notification.Action a){
        if(a==null||a.actionIntent==null||(a.getRemoteInputs()!=null&&a.getRemoteInputs().length>0))return false;
        if(a.getSemanticAction()==Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)return true;
        if(a.getSemanticAction()!=Notification.Action.SEMANTIC_ACTION_NONE)return false;
        String label=String.valueOf(a.title).trim().toLowerCase(Locale.ROOT).replace("ё","е");
        return Arrays.asList("прочитано","прочитать","пометить прочитанным","пометить как прочитанное","пометить как прочитанные","отметить как прочитанное","отметить прочитанным","mark as read","mark read").contains(label);
    }
    private boolean current(Entry e){if(!visible||!access()||!unlocked()||(!NotificationBridge.connected()&&!SpletaSource.owns(e.sbn)&&!SmsSource.owns(e.sbn)&&!LocalNotifications.owns(e.sbn))||!NotificationBridge.isCurrent(e.sbn)){toast("Уведомление изменилось или уже недоступно. Откройте его заново.");return false;}return true;}
    private boolean send(PendingIntent pi,Intent fill){
        try{
            Bundle opts=null;
            if(Build.VERSION.SDK_INT>=34)opts=ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            pi.send(this,0,fill,null,null,null,opts);return true;
        }catch(PendingIntent.CanceledException|SecurityException ex){toast("Исходное действие больше недоступно. Откройте приложение вручную.");return false;}
        catch(RuntimeException ex){toast("Android не разрешил выполнить действие.");return false;}
    }
    private void open(Entry e){
        if(!current(e))return;
        if(LocalNotifications.owns(e.sbn)){LocalNotifications.open(this,e.sbn);return;}
        if(SmsSource.owns(e.sbn)){SmsOpener.open(this,e.n.extras.getString(Notification.EXTRA_TITLE));return;}
        if(send(e.n.contentIntent,null)&&(e.n.flags&Notification.FLAG_AUTO_CANCEL)!=0)NotificationBridge.dismiss(e.key());
    }
    private void action(Entry e,Notification.Action a){
        if(!current(e))return;
        if(isReadAction(a)){openedAt.put(e.app,SystemClock.elapsedRealtime());if(SpletaSource.owns(e.sbn))SpletaSource.read(e.sbn);else send(a.actionIntent,null);return;}
        android.app.RemoteInput[] inputs=a.getRemoteInputs();
        if(inputs==null||inputs.length==0){new PanelDialog.Builder(this).setTitle(String.valueOf(a.title)).setMessage("Выполнить действие исходного приложения для «"+title(e)+"»?").setNegativeButton("Отмена",null).setPositiveButton("Выполнить",(d,w)->{if(current(e))send(a.actionIntent,null);}).show();return;}
        android.app.RemoteInput target=null;
        for(android.app.RemoteInput r:inputs)if(r.getAllowFreeFormInput()){target=r;break;}
        if(target==null){toast("Это действие требует специального ввода. Используйте системное уведомление.");return;}
        final android.app.RemoteInput reply=target;
        EditText field=new EditText(this);field.setHint("Текст ответа");field.setMinLines(2);field.setPadding(dp(20),dp(12),dp(20),dp(12));
        PanelDialog dialog=new PanelDialog.Builder(this).setTitle("Ответ: "+title(e)).setView(field).setNegativeButton("Отмена",null).setPositiveButton("Отправить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(PanelDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=field.getText().toString().trim();if(value.isEmpty()){field.setError("Введите текст");return;}if(!current(e)){dialog.dismiss();return;}
            Bundle result=new Bundle();result.putCharSequence(reply.getResultKey(),value);Intent fill=new Intent();android.app.RemoteInput.addResultsToIntent(inputs,fill,result);
            android.app.RemoteInput.setResultsSource(fill,android.app.RemoteInput.SOURCE_FREE_FORM_INPUT);
            if(send(a.actionIntent,fill)){toast("Ответ передан приложению. Доставку проверьте в чате.");dialog.dismiss();}
        }));dialog.show();
    }
    private void enableEdge(){
        if(EdgePanelService.running()){prefs.edit().putBoolean("edge_pending",false).apply();return;}
        if(!Settings.canDrawOverlays(this)){new PanelDialog.Builder(this).setTitle("Панель у левого края").setMessage("Разрешите показ поверх других приложений и вернитесь сюда. Включение продолжится автоматически.").setNegativeButton("Отмена",null).setPositiveButton("Открыть разрешение",(d,w)->{prefs.edit().putBoolean("edge_pending",true).apply();startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+getPackageName())));}).show();return;}
        prefs.edit().putBoolean("edge_pending",false).apply();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},421);return;}
        try{startForegroundService(new Intent(this,EdgePanelService.class));handler.postDelayed(()->toast(EdgePanelService.running()?"Полоска включена. Нажмите Домой — она появится слева.":"Полоска не запустилась. Проверьте разрешение поверх приложений."),800);}catch(RuntimeException e){EdgePanelService.lastError="Android запретил запуск: "+e.getClass().getSimpleName();toast("Android не разрешил запуск. Повторите включение из открытой панели.");}
    }
    private void confirmClear(){
        if(!visible||!unlocked()||clearTargets.isEmpty())return;
        List<StatusBarNotification> expected=new ArrayList<>(clearTargets);
        int sms=0,portal=0,copies=0;
        for(StatusBarNotification s:expected){
            if(SmsSource.owns(s))sms++;else if(SpletaSource.owns(s))portal++;else if(LocalNotifications.owns(s))copies++;
        }
        int count=expected.size(),system=count-sms-portal-copies;
        List<String> effects=new ArrayList<>();
        if(system>0)effects.add("Обычные уведомления исчезнут и из системной шторки Android"+(count==system?".":": "+system+"."));
        if(sms>0)effects.add("SMS: "+sms+". Скроются только в Шторке.");
        if(portal>0)effects.add("Spleta: "+portal+". На портале ничего не изменится.");
        if(copies>0)effects.add("Сохранённые копии на устройстве будут удалены: "+copies+".");
        effects.add("Сообщения в приложениях, защищённые и новые уведомления останутся.");
        new PanelDialog.Builder(this).setTitle("Убрать "+count+" "+plural(count,"уведомление","уведомления","уведомлений")+"?")
                .setMessage(android.text.TextUtils.join("\n\n",effects))
                .setNegativeButton("Отмена",null).setPositiveButton("Убрать "+count,(d,w)->{
                    if(!visible||!unlocked()||!access())return;
                    if(!NotificationBridge.clearFromPanel(this,expected))toast("Некоторые уведомления не удалось убрать");
                    render();
                }).show();
    }
    private void settings(){startActivity(new Intent(this,SettingsActivity.class));}
    private void renderDemo(){
        note(card(),"Пример · вымышленные уведомления");
        String[][] samples={{"Compass","3 уведомления","Инженерка · Портал Финансы · Другой чат"},{"Яндекс.Почта","2 уведомления","Рабочий аккаунт · Личный аккаунт"},{"Telegram","1 уведомление","Команда проекта"}};
        for(String[] sample:samples){LinearLayout c=card();TextView h=text(sample[0]+"  ⌄",18,TEXT);h.setTypeface(null,Typeface.BOLD);c.addView(h);c.addView(text(sample[1],13,BLUE));TextView detail=text(sample[2],14,MUTED);detail.setVisibility(View.GONE);c.addView(detail);c.setOnClickListener(v->detail.setVisibility(detail.getVisibility()==View.GONE?View.VISIBLE:View.GONE));}
        list.addView(button("Вернуться к уведомлениям",()->{demo=false;render();}));
    }
}

