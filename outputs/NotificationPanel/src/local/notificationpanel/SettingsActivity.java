package local.notificationpanel;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Each destination has the same routes in a single pane and in the tablet layout. */
public final class SettingsActivity extends Activity {
    private static final int TEXT=PanelColors.TEXT, MUTED=0xffc4d5e4, ACCENT=0xff82e6d3,
            SURFACE=0xff233b52, SELECTED=0xff284e60, DANGER=0xffffb6a7, DIVIDER=0xff3b5267;
    private enum Page {
        HOME("Настройки"), GROUPS("Группы и фильтры"), PANEL("Панель и жесты"),
        APPEARANCE("Оформление"), SOURCES("Источники и доступ"), WIDGET("Виджет"), UPDATES("Обновления"),
        APPS("Распределить приложения"), GROUP("Группа"), ADD_APP("Добавить приложение"), FILTERS("Что показывать"),
        ROWS("Карточек при раскрытии"), SWIPE("Смахивание групп и стопок"), POSITION(PanelPlacement.LABEL),
        TINT("Оттенок стекла"), TRANSPARENCY("Прозрачность фона");
        final String title;
        Page(String title){this.title=title;}
        Page parent(){
            switch(this){
                case APPS: case GROUP: case FILTERS: return GROUPS;
                case ADD_APP: return GROUP;
                case ROWS: case SWIPE: return PANEL;
                case POSITION: case TINT: case TRANSPARENCY: return APPEARANCE;
                default: return HOME;
            }
        }
        Page destination(){return parent()==HOME?this:parent().destination();}
    }
    private static final Page[] DESTINATIONS={Page.GROUPS,Page.PANEL,Page.APPEARANCE,Page.SOURCES,Page.WIDGET,Page.UPDATES};
    private static final int[] ROWS={3,5,10}, MINUTES={1,15,30,60,120,0};
    private static final String[] ROW_LABELS={"3 карточки","5 карточек","10 карточек"};
    private static final String[] SWIPE_LABELS={"Вернуть через 1 минуту","Вернуть через 15 минут","Вернуть через 30 минут","Вернуть через 1 час","Вернуть через 2 часа","Убирать без возврата"};
    private SharedPreferences prefs;
    private Page page=Page.HOME;
    private String groupId,version;
    private LinearLayout root,body,section;
    private ScrollView master,detail;
    private Bundle offsets=new Bundle();
    private boolean wide;
    private int availableWidth;
    private Switch edge,sms;
    private TextView portal,portalPush,accessValue,connection,androidSummary,smsState,edgeState,retry;
    private final ListenerState listenerState=new ListenerState();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){@Override public void run(){
        updateStatuses();handler.postDelayed(this,1000);
    }};

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        prefs=getSharedPreferences("panel_settings",MODE_PRIVATE);
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException e){version="";}
        if(saved!=null){
            try{page=Page.valueOf(saved.getString("page","HOME"));}catch(IllegalArgumentException ignored){}
            groupId=saved.getString("groupId");
            if(saved.getBundle("offsets")!=null)offsets=saved.getBundle("offsets");
        }
        root=new LinearLayout(this);root.setBackgroundColor(PanelColors.BACKGROUND);root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){
                Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(b.left,b.top,b.right,b.bottom);
            }else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            v.post(this::adjustLayout);return i;
        });
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l!=or-ol)v.post(this::adjustLayout);
        });
        setContentView(root);root.requestApplyInsets();
        if(Build.VERSION.SDK_INT>=33)BackApi.register(this);
    }
    // Android 16 targeting API 36 no longer dispatches the legacy back callback.
    private static final class BackApi {
        static void register(SettingsActivity activity){
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,activity::back);
        }
    }
    @Override public void onBackPressed(){back();}
    private void back(){
        if(page==Page.HOME||(wide&&page.parent()==Page.HOME)){finish();return;}
        Page parent=page.parent();remember();offsets.remove(page.name());page=parent;render();
    }
    private void open(Page next){
        if(next==Page.UPDATES){startActivity(new Intent(this,UpdateActivity.class));return;}
        if(next==page)return;
        remember();page=next;offsets.remove(page.name());render();
    }
    private void remember(){
        if(master!=null)offsets.putInt(Page.HOME.name(),master.getScrollY());
        if(detail!=null)offsets.putInt(page.name(),detail.getScrollY());
    }
    private void restore(ScrollView scroll,Page route){
        int y=offsets.getInt(route.name(),0);
        if(y>0)scroll.post(()->scroll.scrollTo(0,y));
    }
    private void adjustLayout(){
        if(isFinishing()||isDestroyed())return;
        int width=root.getWidth()-root.getPaddingLeft()-root.getPaddingRight();
        if(width<=0||width==availableWidth)return;
        remember();availableWidth=width;
        wide=width>=dp(840)&&width>=dp(700*getResources().getConfiguration().fontScale);
        if(wide&&page==Page.HOME)page=Page.GROUPS;
        render();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        remember();out.putString("page",page.name());out.putString("groupId",groupId);
        out.putBundle("offsets",new Bundle(offsets));super.onSaveInstanceState(out);
    }
    @Override protected void onResume(){
        super.onResume();
        if(prefs.getBoolean("edge_pending",false)&&Settings.canDrawOverlays(this))enableEdge();
        if(availableWidth>0)redraw();
        handler.removeCallbacks(refresh);handler.post(refresh);
    }
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
    private void redraw(){remember();render();}
    private void render(){
        root.removeAllViews();master=detail=null;section=null;edge=sms=null;
        portal=portalPush=accessValue=connection=androidSummary=smsState=edgeState=retry=null;
        if((page==Page.GROUP||page==Page.ADD_APP)&&currentGroup()==null)page=Page.GROUPS;
        int width=Math.min(availableWidth,dp(wide?1180:680));
        int rail=Math.min(dp(348),Math.round(width*.36f));
        if(wide||page==Page.HOME){
            master=pane(Page.HOME.title,wide?rail:width,true);
            mainPage();restore(master,Page.HOME);
        }
        if(wide){View divider=new View(this);divider.setBackgroundColor(DIVIDER);root.addView(divider,new LinearLayout.LayoutParams(dp(1),-1));}
        if(page!=Page.HOME){
            String heading=page==Page.GROUP?currentGroup().label():page.title;
            detail=pane(heading,wide?width-rail-dp(1):width,false);
            switch(page){
                case GROUPS: groupsPage();break;
                case APPS: case GROUP: case ADD_APP: appsPage();break;
                case FILTERS: filtersPage();break;
                case PANEL: panelPage();break;
                case ROWS: choices("rows",ROWS,ROW_LABELS,3);break;
                case SWIPE: choices("stack_snooze_minutes",MINUTES,SWIPE_LABELS,15);break;
                case APPEARANCE: case TINT: case TRANSPARENCY: appearancePage();break;
                case POSITION:
                    int[] values={PanelPlacement.CENTER,PanelPlacement.LEFT,PanelPlacement.RIGHT,PanelPlacement.FULL};
                    String[] labels=new String[values.length];
                    for(int i=0;i<values.length;i++)labels[i]=PanelPlacement.label(values[i]);
                    choices(PanelPlacement.SETTING,values,labels,PanelPlacement.CENTER);
                    hint("При ширине окна и меньшей стороны экрана от 600 dp узкая панель занимает 480 dp. На телефоне и в узком окне панель всегда полноэкранная.");break;
                case SOURCES: sourcesPage();break;
                case WIDGET: widgetPage();break;
                default: break;
            }
            restore(detail,page);
        }
        updateStatuses();
    }
    private ScrollView pane(String title,int width,boolean menu){
        LinearLayout pane=column();pane.setAccessibilityPaneTitle(title);
        LinearLayout nav=new LinearLayout(this);nav.setGravity(Gravity.CENTER_VERTICAL);nav.setMinimumHeight(dp(62));
        boolean showBack=menu||!wide||page.parent()!=Page.HOME;
        nav.setPadding(dp(showBack?4:20),dp(4),dp(16),dp(4));
        if(showBack){
            ImageButton button=new ImageButton(this);button.setImageDrawable(new Mark("back",TEXT));
            button.setContentDescription(menu?"Назад к Шторке":"Назад: "+page.parent().title);
            button.setBackground(ripple(0,24));button.setOnClickListener(v->{if(menu)finish();else back();});
            nav.addView(button,new LinearLayout.LayoutParams(dp(48),dp(48)));
        }
        TextView label=text(title,21,TEXT);medium(label);label.setAccessibilityHeading(true);
        nav.addView(label,new LinearLayout.LayoutParams(0,-2,1));pane.addView(nav);
        ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);
        scroll.setPadding(dp(16),dp(8),dp(16),dp(24));body=column();section=null;scroll.addView(body);
        pane.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(pane,new LinearLayout.LayoutParams(width,-1));return scroll;
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String value,int sp,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);return t;
    }
    private void medium(TextView t){t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));}
    private GradientDrawable surface(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private Drawable ripple(int color,int radius){
        return new RippleDrawable(ColorStateList.valueOf(PanelColors.RIPPLE),surface(color,radius),surface(Color.WHITE,radius));
    }
    private ImageView icon(String id,int color){
        ImageView v=new ImageView(this);v.setImageDrawable(new Mark(id,color));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;
    }
    private void clickable(View row,Runnable click){
        row.setFocusable(true);row.setScreenReaderFocusable(true);row.setOnClickListener(v->click.run());
    }
    private void section(String name){
        if(!name.isEmpty()){
            TextView t=text(name,14,ACCENT);medium(t);t.setAccessibilityHeading(true);t.setPadding(dp(9),dp(18),dp(9),dp(8));body.addView(t);
        }
        section=column();section.setBackground(surface(SURFACE,16));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        if(name.isEmpty()&&body.getChildCount()>0)lp.topMargin=dp(12);body.addView(section,lp);
    }
    private void add(View row){
        if(section.getChildCount()>0){
            View divider=new View(this);divider.setBackgroundColor(DIVIDER);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(1));p.setMargins(dp(15),0,dp(15),0);section.addView(divider,p);
        }
        section.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private TextView hint(String message){
        TextView hint=text(message,14,MUTED);hint.setPadding(dp(10),dp(8),dp(10),dp(4));body.addView(hint);return hint;
    }
    // Measure both labels using the actual scaled fonts; long values move below instead of clipping the title.
    private final class Labels extends LinearLayout {
        final TextView label,value;
        Labels(String name,String detail){
            super(SettingsActivity.this);setGravity(Gravity.CENTER_VERTICAL);
            label=text(name,16,TEXT);value=text(detail,14,MUTED);addView(label);addView(value);
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            boolean hasValue=value.length()>0;
            float needed=android.text.Layout.getDesiredWidth(label.getText(),label.getPaint())+
                    android.text.Layout.getDesiredWidth(value.getText(),value.getPaint())+dp(28);
            boolean stack=hasValue&&needed>MeasureSpec.getSize(widthSpec);
            int orientation=stack?VERTICAL:HORIZONTAL;if(getOrientation()!=orientation)setOrientation(orientation);
            LayoutParams lp=(LayoutParams)label.getLayoutParams();lp.width=stack?-1:0;lp.weight=stack?0:1;lp.height=-2;
            LayoutParams vp=(LayoutParams)value.getLayoutParams();vp.width=stack?-1:-2;vp.height=-2;
            vp.topMargin=stack?dp(3):0;vp.leftMargin=stack?0:dp(8);
            if(value.getVisibility()!=(hasValue?VISIBLE:GONE))value.setVisibility(hasValue?VISIBLE:GONE);
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    private LinearLayout row(){
        LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);r.setMinimumHeight(dp(55));
        r.setPadding(dp(16),dp(11),dp(12),dp(11));return r;
    }
    private TextView entry(String title,String detail,Runnable click){
        LinearLayout r=row();Labels labels=new Labels(title,detail);r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        if(click!=null){
            r.setBackground(ripple(0,12));r.addView(icon("next",MUTED),new LinearLayout.LayoutParams(dp(24),dp(24)));clickable(r,click);
        }else r.setScreenReaderFocusable(true);
        add(r);return labels.value;
    }
    private void link(Page route,String value){entry(route.title,value,()->open(route));}
    private TextView action(String label,int color,Runnable click){
        TextView t=text(label,16,color);medium(t);t.setGravity(Gravity.CENTER_VERTICAL);t.setPadding(dp(16),dp(9),dp(16),dp(9));
        t.setMinHeight(dp(52));t.setBackground(ripple(0,12));clickable(t,click);add(t);return t;
    }
    private Switch toggle(String label,boolean checked,Consumer<Boolean> onClick){
        Switch control=new Switch(this);control.setText(label);control.setTextSize(16);control.setTextColor(TEXT);control.setMinHeight(dp(56));
        control.setPadding(dp(16),dp(10),dp(16),dp(10));control.setSwitchPadding(dp(12));control.setSwitchMinWidth(dp(46));
        control.setBackground(ripple(0,12));control.setThumbTintList(ColorStateList.valueOf(TEXT));
        control.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff28877d,0xff617589}));
        // Refreshes and permission results must not trigger changes to persisted preferences.
        control.setChecked(checked);control.setShowText(false);
        if(onClick!=null)control.setOnClickListener(v->onClick.accept(control.isChecked()));
        add(control);return control;
    }
    private void choices(String key,int[] values,String[] labels,int fallback){
        section("");int selected=prefs.getInt(key,fallback);
        for(int i=0;i<values.length;i++){
            final int choice=values[i];boolean chosen=selected==choice;LinearLayout r=row();
            r.addView(text(labels[i],16,TEXT),new LinearLayout.LayoutParams(0,-2,1));
            if(chosen)r.addView(icon("check",ACCENT),new LinearLayout.LayoutParams(dp(24),dp(24)));
            r.setSelected(chosen);r.setBackground(ripple(0,12));clickable(r,()->{prefs.edit().putInt(key,choice).apply();back();});add(r);
        }
    }
    private String rowsLabel(){return prefs.getInt("rows",3)==3?ROW_LABELS[0]:prefs.getInt("rows",3)==5?ROW_LABELS[1]:ROW_LABELS[2];}
    private String swipeLabel(){
        int value=prefs.getInt("stack_snooze_minutes",15);
        for(int i=0;i<MINUTES.length;i++)if(MINUTES[i]==value)return SWIPE_LABELS[i];
        return SWIPE_LABELS[1];
    }
    private int tint(){return PanelGlass.tint(prefs.getInt(PanelGlass.TINT,PanelGlass.DEFAULT_TINT));}
    private int transparency(){return PanelGlass.savedTransparency(prefs,tint());}
    private boolean translucentWidget(){return prefs.getBoolean(PanelWidget.TRANSLUCENT_BACKGROUND,false);}
    private String summary(Page destination){
        switch(destination){
            case GROUPS:return CategoryPreferences.load(this).enabled?"По группам":"По приложениям";
            case PANEL:return "По "+rowsLabel();
            case APPEARANCE:return PanelGlass.tintLabel(tint());
            case SOURCES:return sourcesSummary();
            case WIDGET:return translucentWidget()?"Прозрачный фон":"Непрозрачный фон";
            case UPDATES:return "Версия "+version;
            default:return "";
        }
    }
    private void mainPage(){
        for(Page route:DESTINATIONS){
            LinearLayout row=row();row.setPadding(dp(12),dp(10),dp(10),dp(10));
            boolean active=wide&&page.destination()==route;
            row.setBackground(ripple(active?SELECTED:wide?0:SURFACE,13));row.setSelected(active);
            row.addView(icon(route.name(),active||!wide?ACCENT:MUTED),new LinearLayout.LayoutParams(dp(24),dp(24)));
            LinearLayout labels=column();labels.setPadding(dp(12),0,dp(5),0);TextView title=text(route.title,16,TEXT);medium(title);labels.addView(title);
            if(!wide){
                TextView subtitle=text(summary(route),14,MUTED);subtitle.setPadding(0,dp(3),0,0);labels.addView(subtitle);
                if(route==Page.SOURCES)androidSummary=subtitle;
            }
            row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            if(!wide)row.addView(icon("next",MUTED),new LinearLayout.LayoutParams(dp(20),dp(24)));
            clickable(row,()->open(route));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(5);body.addView(row,lp);
        }
        if(wide){
            androidSummary=hint(sourcesSummary());androidSummary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            hint("Шторка "+version);
        }
    }

    private void groupsPage(){
        CategoryModel settings=CategoryPreferences.load(this);
        RadioGroup selector=new RadioGroup(this);selector.setPadding(dp(4),dp(4),dp(4),dp(4));
        selector.setBackground(surface(0xff102236,15));
        boolean stacked=(!wide&&availableWidth<dp(350))||getResources().getConfiguration().fontScale>1.2f;
        selector.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        for(boolean categories:new boolean[]{false,true}){
            RadioButton mode=new RadioButton(this);mode.setId(View.generateViewId());mode.setSaveEnabled(false);
            mode.setButtonDrawable((Drawable)null);mode.setAllCaps(false);mode.setGravity(Gravity.CENTER);
            mode.setText(categories?"По группам":"По приложениям");mode.setTextSize(15);mode.setTextColor(TEXT);mode.setMinHeight(dp(48));
            mode.setPadding(dp(6),dp(8),dp(6),dp(8));boolean checked=settings.enabled==categories;
            mode.setBackground(ripple(checked?0xff35655f:0,11));
            selector.addView(mode,stacked?new RadioGroup.LayoutParams(-1,-2):new RadioGroup.LayoutParams(0,-2,1));
            if(checked)selector.check(mode.getId());
            mode.setOnClickListener(v->{
                if(categories==settings.enabled)return;
                CategoryPreferences.save(this,CategoryPreferences.load(this).withEnabled(categories));redraw();
            });
        }
        body.addView(selector);
        Map<String,String> visible=visibleSources();
        section("");link(Page.APPS,"Видимых: "+visible.size());
        categoryRow(settings,CategoryModel.STANDALONE_OPTION,visible);
        section("Группы");
        for(CategoryModel.Group category:settings.groups)categoryRow(settings,category,visible);
        action("+  Добавить группу",ACCENT,()->editCategory(null));
        section("");link(Page.FILTERS,"Фильтры");
        hint(settings.enabled?"Пока вы не выберете группу, уведомления приложения будут в общем списке под группами. Группу «Остальные» можно выбрать вручную.":
                "Назначения сохраняются. Чтобы увидеть категории в Шторке, выберите «По группам».");
    }
    private void categoryRow(CategoryModel settings,CategoryModel.Group category,Map<String,String> visible){
        List<String> assigned=new ArrayList<>();
        for(Map.Entry<String,String> app:visible.entrySet())if(settings.groupFor(app.getKey()).id.equals(category.id))assigned.add(app.getValue());
        String summary=assigned.isEmpty()?(category.standalone()?"Отдельные стопки под группами":"Нет видимых уведомлений"):
                String.join(", ",assigned.subList(0,Math.min(3,assigned.size())))+(assigned.size()>3?" +"+(assigned.size()-3):"");
        entry(category.label(),summary,()->{groupId=category.id;open(Page.GROUP);});
    }
    private CategoryModel.Group currentGroup(){
        for(CategoryModel.Group item:CategoryPreferences.load(this).options)if(item.id.equals(groupId))return item;
        return null;
    }
    private void editCategory(CategoryModel.Group category){
        EditText name=new EditText(this);name.setSingleLine(true);name.setHint("Название группы");
        if(category!=null){name.setText(category.name);name.setSelection(name.length());}
        PanelDialog dialog=new PanelDialog.Builder(this).setTitle(category==null?"Новая группа":"Переименовать группу")
                .setView(name).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            CategoryModel settings=CategoryPreferences.load(this);String value=name.getText().toString().trim();
            String id=category==null?CategoryModel.CUSTOM_PREFIX+UUID.randomUUID():category.id;
            if(!settings.canName(value,id)){
                name.setError(value.isEmpty()?"Введите название":value.length()>CategoryModel.MAX_NAME?
                        "Не более "+CategoryModel.MAX_NAME+" символов":"Выберите другое название");return;
            }
            CategoryPreferences.save(this,settings.withCustomGroup(id,value));dialog.dismiss();
            if(category==null){groupId=id;open(Page.GROUP);}else redraw();
        });
    }
    private void deleteCategory(CategoryModel.Group category){
        new PanelDialog.Builder(this).setTitle("Удалить группу?")
                .setMessage("Все приложения группы «"+category.name+"» перейдут в «Остальные». Уведомления не удаляются.")
                .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{
                    CategoryPreferences.save(this,CategoryPreferences.load(this).withoutCustomGroup(category.id));back();
                }).show();
    }
    private String labelFor(String key){
        if(CategoryPreferences.SMS.equals(key))return "SMS (прямое чтение)";
        if(CategoryPreferences.SPLETA.equals(key))return "Spleta";
        try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(key,0)).toString();}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){return key;}
    }
    private boolean unlocked(){KeyguardManager k=getSystemService(KeyguardManager.class);return k!=null&&!k.isDeviceLocked();}
    // Never seed the picker with installed packages, saved assignments, or excluded sources.
    private Map<String,String> visibleSources(){
        Map<String,String> names=new LinkedHashMap<>();
        if(!unlocked()||!hasAccess()||(!NotificationBridge.connected()&&!SpletaSource.enabled()))return names;
        for(NotificationPolicy.Entry entry:Grouping.visibleItems(NotificationPolicy.entries(this,NotificationBridge.snapshot()))){
            String key=CategoryPreferences.sourceKey(entry.sbn);names.computeIfAbsent(key,this::labelFor);
        }
        return names;
    }
    private List<String> sortedKeys(Map<String,String> apps){
        List<String> keys=new ArrayList<>(apps.keySet());keys.sort((a,b)->apps.get(a).compareToIgnoreCase(apps.get(b)));return keys;
    }
    private void appsPage(){
        CategoryModel settings=CategoryPreferences.load(this);CategoryModel.Group group=currentGroup();
        Map<String,String> apps=visibleSources();
        if(page==Page.APPS)hint("Только приложения с видимыми уведомлениями на момент открытия. Назначения сохраняются после исчезновения уведомлений.");
        else if(group.standalone())hint(page==Page.ADD_APP?
                "Выберите приложение. Его уведомления будут собраны в отдельную стопку под группами.":
                "У каждого приложения своя стопка под группами. Нажмите на приложение, чтобы вернуть его в группу.");
        else if(page==Page.ADD_APP)hint("Выберите приложение. Все его уведомления перейдут в «"+group.name+"».");
        else hint("Здесь только приложения с видимыми уведомлениями. Нажмите на приложение, чтобы изменить группу.");
        boolean empty=true;
        for(String key:sortedKeys(apps)){
            CategoryModel.Group assigned=settings.groupFor(key);
            if(page==Page.GROUP&&!assigned.id.equals(groupId)||page==Page.ADD_APP&&assigned.id.equals(groupId))continue;
            if(empty){section("");empty=false;}
            String name=apps.get(key);
            entry(name,page==Page.GROUP?"":assigned.label(),()->{
                if(page==Page.ADD_APP){
                    CategoryPreferences.save(this,CategoryPreferences.load(this).withAssignment(key,groupId));back();
                }else CategoryPicker.show(this,key,name,updated->redraw());
            });
        }
        if(empty)hint(page==Page.ADD_APP?"Нет других приложений с видимыми уведомлениями.":
                "Сейчас нет видимых уведомлений. Выбрать группу можно и через ⋯ на карточке.");
        if(page==Page.GROUP){
            section("");link(Page.ADD_APP,"");
            if(group.custom()){
                action("Переименовать группу",ACCENT,()->editCategory(group));
                action("Удалить группу…",DANGER,()->deleteCategory(group));
            }
        }
    }
    private void filtersPage(){
        section("Типы уведомлений");
        filter("Постоянные и служебные","hide_ongoing");
        filter("Звонки, будильники, навигация и музыка","hide_special");
        filter("Android и System UI","hide_system");
        hint("Включено — показывать. Если подходит несколько фильтров, должны быть включены все. Управление плеером от этих фильтров не зависит.");
        if(!unlocked())return;
        // Unlike assignment, exclusions must remain reversible after an app's last card goes away.
        Set<String> excluded=new HashSet<>(prefs.getStringSet("excluded",Collections.emptySet()));
        Map<String,String> names=new LinkedHashMap<>();
        for(StatusBarNotification s:NotificationBridge.snapshot()){
            if(s.getPackageName().equals(getPackageName())&&!SmsSource.owns(s)&&!SpletaSource.owns(s))continue;
            names.putIfAbsent(SmsSource.groupKey(s),labelFor(CategoryPreferences.sourceKey(s))+profileSuffix(s.getUser().toString()));
        }
        for(String key:excluded)names.computeIfAbsent(key,this::savedLabel);
        if(names.isEmpty()){hint("Здесь появятся приложения, от которых получены уведомления.");return;}
        section("Показывать в Шторке");
        for(String key:sortedKeys(names))toggle(names.get(key),!excluded.contains(key),show->{
            Set<String> hidden=new HashSet<>(prefs.getStringSet("excluded",Collections.emptySet()));
            if(show)hidden.remove(key);else hidden.add(key);
            prefs.edit().putStringSet("excluded",hidden).apply();
        });
    }
    private String profileSuffix(String user){return user.equals(android.os.Process.myUserHandle().toString())?"":" · другой профиль";}
    private String savedLabel(String key){
        // Preserve the exact profile-aware key used by SmsSource.groupKey; decode only for display.
        int sep=key.indexOf(':');String pkg=key.substring(sep+1);
        if(pkg.equals(getPackageName()+":sms"))pkg=CategoryPreferences.SMS;
        else if(pkg.equals(getPackageName()))pkg=CategoryPreferences.SPLETA;
        return labelFor(pkg)+(sep<0?"":profileSuffix(key.substring(0,sep)));
    }
    private void filter(String title,String hiddenKey){
        toggle(title,!prefs.getBoolean(hiddenKey,true),show->prefs.edit().putBoolean(hiddenKey,!show).apply());
    }
    private void panelPage(){
        section("");edge=toggle("Боковая кнопка",EdgePanelService.running(),on->{if(on)enableEdge();else EdgePanelService.stop(this);});
        edgeState=hint("");section("");link(Page.ROWS,rowsLabel());link(Page.SWIPE,swipeLabel());
        hint("Смахните влево свёрнутую группу или заголовок раскрытой группы. Настройка действует и на стопки приложений. Свайп по сообщению убирает только его.");
        hermesSettings();
    }
    private void hermesSettings(){
        SharedPreferences local=HermesCard.settings(this);
        section("Гермес");
        toggle("Показывать под часами",local.getBoolean(HermesCard.ENABLED,false),on->{
            String address=local.getString(HermesCard.ADDRESS,"");
            if(on&&HermesStatus.origin(address)==null){
                redraw();
                editHermes(local,true);
            }else HermesCard.configure(local,on,address);
        });
        action("Сканировать QR-код",ACCENT,this::scanHermes);
        entry("Адрес закрытой панели",local.getString(HermesCard.ADDRESS,"").isEmpty()?"Указать":"Изменить",
                ()->editHermes(local,local.getBoolean(HermesCard.ENABLED,false)));
        hint("Проверка только по кнопке «Обновить». Время рядом с названием — последняя успешная проверка. Через 5 минут или при ошибке данные помечаются как устаревшие.");
    }

    private void editHermes(SharedPreferences local,boolean enable){
        editHermes(local,enable,null);
    }

    private static final int SCAN_HERMES=804;
    private void scanHermes(){
        startActivityForResult(new Intent(this,HermesQrActivity.class),SCAN_HERMES);
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SCAN_HERMES||result!=RESULT_OK||data==null)return;
        String origin=HermesStatus.origin(data.getStringExtra(HermesQrActivity.ORIGIN));
        if(origin!=null)editHermes(HermesCard.settings(this),true,origin);
    }

    private void editHermes(SharedPreferences local,boolean enable,String scanned){
        EditText address=new EditText(this);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI
                |android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        address.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        address.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        address.setSingleLine(true);address.setSaveEnabled(false);address.setHint("https://");
        address.setText(scanned==null?local.getString(HermesCard.ADDRESS,""):scanned);
        address.setSelection(scanned==null?address.length():0);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        Button scan=new Button(this);
        scan.setText(scanned==null?"Сканировать QR-код":"Сканировать ещё раз");
        form.addView(scan,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams field=new LinearLayout.LayoutParams(-1,-2);
        field.topMargin=dp(10);
        form.addView(address,field);
        if(scanned!=null){
            address.setSingleLine(false);
            address.setMaxLines(5);
            address.setHorizontallyScrolling(false);
            scan.setFocusableInTouchMode(true);
            scan.requestFocus();
        }
        PanelDialog.Builder builder=new PanelDialog.Builder(this).setTitle("Адрес панели Гермеса")
                .setMessage(scanned==null?"Отсканируйте QR-код или введите HTTPS-адрес панели без пути и параметров."
                        :"Сверьте адрес со своей панелью. «Сохранить» включит карточку под часами. Для проверки связи нажмите «Обновить» в Шторке.")
                .setView(form).setNegativeButton("Отмена",null);
        if(scanned==null&&!local.getString(HermesCard.ADDRESS,"").isEmpty())
            builder.setNeutralButton("Забыть",(d,w)->{HermesCard.configure(local,false,"");redraw();});
        PanelDialog dialog=builder.setPositiveButton("Сохранить",null).show();
        scan.setOnClickListener(v->{dialog.dismiss();scanHermes();});
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            String base=HermesStatus.origin(address.getText().toString());
            if(base==null){address.setError("Нужен адрес вида https://имя-сервера без пути");return;}
            HermesCard.configure(local,enable,base);
            dialog.dismiss();redraw();
        });
    }
    private void appearancePage(){
        int tint=tint(),level=transparency();
        sample(false);
        if(page==Page.TINT){choices(PanelGlass.TINT,new int[]{0,1,2,3,PanelGlass.CLEAR},PanelGlass.tintChoices(),PanelGlass.DEFAULT_TINT);return;}
        if(page==Page.TRANSPARENCY){
            String[] labels=PanelGlass.transparencyChoices(tint);
            int[] values=new int[labels.length];
            for(int i=0;i<values.length;i++)values[i]=i;
            choices(PanelGlass.levelKey(tint),values,labels,level);
            if(PanelGlass.clear(tint))hint("Чем выше прозрачность, тем лучше виден фон за Шторкой. При полной прозрачности остаются только карточки и элементы управления.");
            return;
        }
        section("");link(Page.TINT,PanelGlass.tintLabel(tint));
        link(Page.TRANSPARENCY,PanelGlass.transparencyLabel(level));
        section("");link(Page.POSITION,PanelPlacement.label(prefs.getInt(PanelPlacement.SETTING,PanelPlacement.CENTER)));
    }
    private void sample(boolean widget){
        TextView heading=text("Образец",14,ACCENT);medium(heading);heading.setPadding(dp(9),0,0,dp(9));body.addView(heading);
        FrameLayout wallpaper=new FrameLayout(this);
        GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff516379,0xff867669,0xff254753});
        gradient.setCornerRadius(dp(18));wallpaper.setBackground(gradient);wallpaper.setClipToOutline(true);
        LinearLayout glass=column();glass.setPadding(dp(14),dp(14),dp(14),dp(14));
        if(widget)glass.setBackgroundResource(translucentWidget()?R.drawable.widget_background_translucent:R.drawable.widget_background);
        else glass.setBackground(PanelGlass.backdrop(tint(),transparency(),0));
        wallpaper.addView(glass,new FrameLayout.LayoutParams(-1,-2));
        LinearLayout card=column();card.setPadding(dp(14),dp(10),dp(14),dp(12));
        if(widget)card.setBackgroundResource(R.drawable.widget_row_background);else card.setBackground(PanelGlass.card(tint(),dp(18),dp(1)));
        glass.addView(card);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon=new ImageView(this);icon.setImageResource(widget?R.drawable.ic_sms:R.drawable.ic_category_messages);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);header.addView(icon,new LinearLayout.LayoutParams(dp(22),dp(22)));
        TextView label=text(widget?"SMS":"Сообщения",14,TEXT);medium(label);label.setPadding(dp(8),0,dp(6),0);
        header.addView(label,new LinearLayout.LayoutParams(0,-2,1));header.addView(text(widget?"2":"14:24",13,MUTED));card.addView(header);
        TextView sender=text("Анна",15,TEXT);medium(sender);sender.setPadding(0,dp(5),0,dp(2));card.addView(sender);
        card.addView(text("Буду через 10 минут.",14,PanelColors.BODY));
        wallpaper.setContentDescription("Образец с вымышленным уведомлением");glass.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        body.addView(wallpaper);
    }
    private void widgetPage(){
        sample(true);section("");
        action("Добавить на рабочий стол",ACCENT,this::pin);
        toggle("Прозрачный фон виджета",translucentWidget(),on->{
            prefs.edit().putBoolean(PanelWidget.TRANSLUCENT_BACKGROUND,on).apply();redraw();
        });
        hint("Виджет группирует по приложениям. Текст может быть виден на рабочем столе и оставаться в памяти лаунчера. Настройка фона общая для всех экземпляров виджета.");
    }
    private boolean hasAccess(){
        NotificationManager manager=getSystemService(NotificationManager.class);
        return manager!=null&&manager.isNotificationListenerAccessGranted(new ComponentName(this,NotificationBridge.class));
    }
    private String sourcesSummary(){
        return androidStatus()+(SpletaSource.enabled()?"\nSpleta: "+SpletaSource.connectionLabel():"");
    }
    private String androidStatus(){
        if(!hasAccess())return "Android: нужен доступ";
        if(NotificationBridge.connected())return "Android подключён";
        return listenerState.remaining(SystemClock.elapsedRealtime())>0?"Подключаемся к Android…":"Нет связи с Android";
    }
    private void update(TextView view,String value){
        if(view!=null&&!android.text.TextUtils.equals(view.getText(),value))view.setText(value);
    }
    private void updateStatuses(){
        if(edge!=null){
            boolean running=EdgePanelService.running();edge.setChecked(running);
            update(edgeState,running?"Кнопка появится слева, когда вы выйдете из Шторки.":
                    "Открывайте Шторку нажатием или смахиванием от левого края. Нужен доступ поверх других приложений.");
        }
        if(sms!=null){sms.setChecked(SmsSource.enabled());update(smsState,SmsSource.enabled()?SmsSource.status():"Выключено");}
        if(portal!=null){
            update(portal,SpletaSource.status());
            update(portalPush,!SpletaSource.enabled()?"Выключен":SpletaPushService.running()?SpletaPushService.state:"Не запущен");
        }
        if(androidSummary!=null||connection!=null){
            boolean granted=hasAccess(),connected=granted&&NotificationBridge.connected();
            ListenerState.Status status=listenerState.check(granted,connected,SystemClock.elapsedRealtime());
            if(androidSummary!=null){update(androidSummary,sourcesSummary());androidSummary.setTextColor(connected?ACCENT:0xfff9c28b);}
            if(connection!=null){
                boolean waiting=status==ListenerState.Status.WAITING;
                update(accessValue,granted?"Разрешён":"Разрешить");
                update(connection,!granted?"Нет доступа":connected?"Подключено":waiting?"Подключаемся…":"Нет связи");
                connection.setTextColor(connected?ACCENT:0xfff9c28b);
                retry.setVisibility(granted&&!connected?View.VISIBLE:View.GONE);retry.setEnabled(!waiting);
                update(retry,waiting?"Подключаемся…":"Подключить снова");
            }
        }
    }
    private void openAccess(){
        try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
        catch(ActivityNotFoundException|SecurityException ex){toast("В настройках Android найдите «Доступ к уведомлениям» и выберите Шторку.");}
    }
    private void reconnect(){
        if(!hasAccess()){openAccess();return;}
        try{
            NotificationListenerService.requestRebind(new ComponentName(this,NotificationBridge.class));
            listenerState.request(SystemClock.elapsedRealtime());
        }catch(RuntimeException ex){toast("Не удалось отправить запрос. Проверьте доступ в настройках Android.");}
        updateStatuses();
    }
    private void sourcesPage(){
        section("Android");accessValue=entry("Доступ к уведомлениям",hasAccess()?"Разрешён":"Разрешить",this::openAccess);
        connection=entry("Связь с Android","",null);connection.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        retry=action("Подключить снова",ACCENT,this::reconnect);
        hint("Если доступ разрешён, но связи нет, попробуйте подключить снова. Не помогло? Нажмите «Доступ к уведомлениям», выключите и снова включите доступ для Шторки.");
        section("Системная шторка Android");
        Switch transfer=toggle("Переносить в Шторку",LocalNotifications.enabled(),null);
        transfer.setOnClickListener(v->{
            if(!transfer.isChecked()){
                prefs.edit().putBoolean(LocalNotifications.SETTING,false).apply();return;
            }
            // Never enable the transfer while a confirmation is open, including cancellation by Back.
            transfer.setChecked(false);
            new PanelDialog.Builder(this).setTitle("Переносить уведомления?")
                    .setMessage("Шторка сохранит подходящие текстовые уведомления на устройстве и уберёт оригиналы из системной шторки Android. Это касается и уже активных уведомлений.\n\nДо 200 копий, до 7 дней. Звонки, будильники, музыка и защищённые уведомления останутся в Android. У копий могут быть недоступны действия приложения.\n\nВыключение режима остановит перенос, но не вернёт оригиналы и не удалит сохранённые копии.")
                    .setNegativeButton("Отмена",null).setPositiveButton("Включить",(d,w)->{
                        prefs.edit().putBoolean(LocalNotifications.SETTING,true).apply();transfer.setChecked(true);
                    }).show();
        });
        hint("Подходящие уведомления убираются из Android после сохранения текстовой копии на устройстве. До 200 копий на срок до 7 дней. Выключение не возвращает оригиналы.");
        section("SMS");sms=toggle("Читать SMS напрямую",SmsSource.enabled(),on->{
            if(!on)SmsSource.setEnabled(false);
            else if(SmsSource.granted())SmsSource.setEnabled(true);
            else{sms.setChecked(false);requestPermissions(new String[]{android.Manifest.permission.READ_SMS},501);}
        });
        smsState=entry("Непрочитанные SMS","",null);
        hint("До 100 непрочитанных входящих за 7 дней. SMS читаются на устройстве и не отправляются на сервер.");
        section("Spleta");portal=entry("Синхронизация",SpletaSource.status(),null);
        portalPush=entry("Фоновый приём",SpletaPushService.state,null);
        entry(SpletaSource.enabled()?"Открыть Spleta":"Подключить Spleta","",()->startActivity(new Intent(this,SpletaActivity.class)));
        if(SpletaSource.enabled()){
            action("Обновить сейчас",ACCENT,()->SpletaSource.sync(true,ok->{
                if(!isFinishing()&&!isDestroyed()){updateStatuses();toast(SpletaSource.status());}
            }));
            action("Отключить Spleta…",DANGER,()->new PanelDialog.Builder(this).setTitle("Отключить Spleta?")
                    .setMessage("Уведомления портала исчезнут из Шторки. Для повторного подключения потребуется вход.")
                    .setNegativeButton("Отмена",null).setPositiveButton("Отключить",(d,w)->{SpletaSource.disconnect();redraw();}).show());
        }
    }
    private void enableEdge(){
        if(!Settings.canDrawOverlays(this)){
            prefs.edit().putBoolean("edge_pending",true).apply();
            if(edge!=null)edge.setChecked(false);
            try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+getPackageName())));}
            catch(ActivityNotFoundException|SecurityException ex){prefs.edit().putBoolean("edge_pending",false).apply();toast("Разрешите показ поверх приложений в настройках Android.");}
            return;
        }
        prefs.edit().putBoolean("edge_pending",false).apply();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},502);return;
        }
        startEdge();
    }
    private void startEdge(){
        try{startForegroundService(new Intent(this,EdgePanelService.class));}
        catch(RuntimeException e){if(edge!=null)edge.setChecked(false);toast("Не удалось включить боковую кнопку");}
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        boolean granted=results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(code==501){if(granted)SmsSource.setEnabled(true);else toast("Доступ к SMS не разрешён");}
        if(code==502){if(granted)enableEdge();else toast("Для боковой кнопки разрешите уведомления Шторки в настройках Android.");}
        updateStatuses();
    }
    private void pin(){
        android.appwidget.AppWidgetManager m=android.appwidget.AppWidgetManager.getInstance(this);
        try{if(m.isRequestPinAppWidgetSupported()&&m.requestPinAppWidget(new ComponentName(this,PanelWidget.class),null,null))return;}
        catch(RuntimeException ignored){}
        toast("Удерживайте рабочий стол → Виджеты → Шторка");
    }
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}

    /** Local outline icons, drawn in a 24 dp grid to match the notification panel. */
    private final class Mark extends Drawable {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final String id;
        Mark(String id,int color){
            this.id=id;paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.7f);
            paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override public void draw(Canvas c){
            Rect b=getBounds();float scale=Math.min(b.width(),b.height())/24f;
            c.save();c.translate(b.exactCenterX(),b.exactCenterY());c.scale(scale,scale);
            Path p=new Path();
            switch(id){
                case "back":case "next":
                    float x=id.equals("back")?5:-3,y=id.equals("back")?8:5;
                    p.moveTo(x,-y);p.lineTo(-x,0);p.lineTo(x,y);break;
                case "check":p.moveTo(-7,0);p.lineTo(-2,5);p.lineTo(7,-5);break;
                case "GROUPS":
                    for(int i=-9;i<=2;i+=11)for(int j=-9;j<=2;j+=11)c.drawRoundRect(i,j,i+7,j+7,1.5f,1.5f,paint);break;
                case "PANEL":c.drawRoundRect(-10,-8,10,8,3,3,paint);c.drawLine(-4,-8,-4,8,paint);break;
                case "APPEARANCE":c.drawCircle(0,0,4,paint);for(int i=0;i<8;i++){c.drawLine(7,0,10,0,paint);c.rotate(45);}break;
                case "SOURCES":
                    p.moveTo(-8,5);p.lineTo(-6,1);p.lineTo(-6,-3);p.cubicTo(-6,-11,6,-11,6,-3);p.lineTo(6,1);p.lineTo(8,5);p.close();
                    c.drawLine(-2,9,2,9,paint);break;
                case "WIDGET":
                    for(int i=-6;i<=6;i+=6){int k=i==0?4:-4;c.drawLine(-10,i,k-2,i,paint);c.drawLine(k+2,i,10,i,paint);c.drawCircle(k,i,2,paint);}break;
                case "UPDATES":
                    c.drawLine(0,-10,0,3,paint);p.moveTo(-5,-1);p.lineTo(0,4);p.lineTo(5,-1);
                    p.moveTo(-9,5);p.lineTo(-9,9);p.lineTo(9,9);p.lineTo(9,5);break;
            }
            c.drawPath(p,paint);c.restore();
        }
        @Override public void setAlpha(int a){paint.setAlpha(a);}
        @Override public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public int getIntrinsicWidth(){return dp(24);}
        @Override public int getIntrinsicHeight(){return dp(24);}
    }
}
