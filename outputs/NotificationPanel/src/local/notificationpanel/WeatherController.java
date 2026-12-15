package local.notificationpanel;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.location.Address;
import android.net.Uri;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.Date;
import java.util.List;

/** Panel-local controls. The shared feed never keeps an inactive Activity. */
final class WeatherController {
    private final Activity activity;
    private final WeatherFeed feed;
    private final Runnable changed,observer=this::update;
    private boolean active;
    private WeatherIcon detailIcon;
    private TextView detailText;
    private PanelDialog dialog;
    private int searchToken;
    WeatherController(Activity a,Runnable changed){activity=a;this.changed=changed;feed=WeatherFeed.get(a);}
    static String nameFromAddresses(List<Address> addresses){
        if(addresses==null||addresses.isEmpty()||addresses.get(0)==null)return null;
        Address a=addresses.get(0);
        for(String name:new String[]{a.getLocality(),a.getSubAdminArea(),a.getAdminArea()})if(name!=null&&!name.trim().isEmpty())return name.trim();
        return null;
    }
    void resume(){active=true;feed.start(observer);}
    void pause(){
        active=false;feed.stop(observer);++searchToken;
        if(dialog!=null)dialog.dismiss();
    }
    void refresh(boolean force){if(active){feed.refresh(force);if(detailText!=null)bindDetail();}}
    void permissionResult(boolean granted){
        if(granted)feed.select(null);
        else Toast.makeText(activity,"Можно выбрать город без доступа к геолокации",Toast.LENGTH_LONG).show();
    }
    private void update(){if(active){changed.run();if(detailText!=null)bindDetail();}}
    private String stamp(WeatherState w){return android.text.format.DateFormat.format("HH:mm",new Date(w.observed)).toString();}
    private boolean historical(WeatherState w){return w!=null&&(feed.fallback()||w.stale(System.currentTimeMillis()));}
    private void bindSky(WeatherIcon icon,WeatherState w){
        boolean known=w!=null&&w.sky!=WeatherState.Sky.UNKNOWN;
        icon.setVisibility(known?View.VISIBLE:View.GONE);
        icon.show(known?w.sky:WeatherState.Sky.UNKNOWN,known&&w.night,active&&known&&!historical(w));
    }
    void bind(View box,WeatherIcon icon,TextView value,TextView place){
        WeatherState w=feed.reading();
        bindSky(icon,w);
        String label,caption,description;
        if(w==null){
            label="Погода";
            caption=feed.busy()?"Загрузка…":feed.configured()?"Нет данных":"Настроить";
            description=label+". "+caption;
        }else{
            label=w.temperature();
            caption=historical(w)?"На "+stamp(w):!feed.place().isEmpty()?feed.place():w.description();
            if(caption.isEmpty())caption="На "+stamp(w);
            description="Погода. "+feed.place()+". "+label+". "+w.description()+". Данные на "+stamp(w);
        }
        if(!value.getText().toString().equals(label)){
            value.setAutoSizeTextTypeUniformWithConfiguration(12,w==null?20:36,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
            value.setText(label);
        }
        if(!place.getText().toString().equals(caption))place.setText(caption);
        box.setContentDescription(description+". Открыть сведения");
    }
    private void bindDetail(){
        WeatherState w=feed.reading();bindSky(detailIcon,w);
        StringBuilder text=new StringBuilder();
        if(w!=null){
            text.append(w.temperature());if(!w.description().isEmpty())text.append(" · ").append(w.description());
            text.append(historical(w)?"\nПоследние данные на ":"\nДанные на ").append(stamp(w));
        }
        if(feed.configured()){
            if(!feed.place().isEmpty())text.append("\n").append(feed.place());
            if(!feed.locationLabel().isEmpty())text.append("\n").append(feed.locationLabel());
            if(feed.busy())text.append("\nОбновляем…");
            else if(!feed.problem().isEmpty())text.append("\n").append(feed.problem());
        }else text.append("Выберите город вручную или разрешите приблизительное местоположение.");
        if(!feed.manual())text.append("\n\nПри автоопределении Open-Meteo получает координаты, округлённые примерно до 1 км. Фоновая геолокация не нужна.");
        text.append("\n\nOpen-Meteo · CC BY 4.0");
        detailText.setText(text.toString().trim());
    }
    void details(){
        if(!active)return;
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        detailIcon=new WeatherIcon(activity);int size=PanelDialog.dp(activity,76);
        content.addView(detailIcon,new LinearLayout.LayoutParams(size,size));
        detailText=PanelDialog.label(activity,"",15,PanelColors.BODY);detailText.setGravity(Gravity.CENTER);
        detailText.setPadding(0,0,0,PanelDialog.dp(activity,14));content.addView(detailText);
        bindDetail();
        PanelDialog.Builder builder=new PanelDialog.Builder(activity).setTitle("Погода").setView(content);
        boolean manual=feed.manual();
        String[] choices=manual?new String[]{"Изменить город","По местоположению"}:new String[]{"Выбрать город"};
        builder.setItems(choices,(d,i)->{if(i==0)search();else automatic();});
        builder.setNegativeButton("Закрыть",null).setNeutralButton("Источник",(d,w)->{
            try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://open-meteo.com/")));}
            catch(RuntimeException noBrowser){Toast.makeText(activity,"Не удалось открыть Open-Meteo",Toast.LENGTH_SHORT).show();}
        });
        boolean enabled=feed.configured();
        PanelDialog sheet=builder.setPositiveButton(enabled?"Обновить":"Разрешить",null).show();
        dialog=sheet;
        sheet.setOnDismissListener(d->{detailText=null;detailIcon=null;if(dialog==sheet)dialog=null;});
        sheet.getButton(PanelDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(enabled)refresh(true);else{sheet.dismiss();automatic();}
        });
    }
    private void automatic(){
        if(!active)return;
        if(feed.permitted()){feed.select(null);return;}
        activity.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION},420);
    }
    private void search(){
        if(!active)return;
        EditText field=new EditText(activity);field.setSingleLine(true);field.setHint("Название города");
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        PanelDialog sheet=new PanelDialog.Builder(activity).setTitle("Выбрать город")
                .setMessage("Поиск по названию через Open-Meteo. Шторка запомнит выбранный город. Геолокация телефона не нужна.")
                .setView(field).setPositiveButton("Найти",null).setNegativeButton("Отмена",null).show();
        dialog=sheet;
        sheet.setOnDismissListener(d->{++searchToken;if(dialog==sheet)dialog=null;});
        Button find=sheet.getButton(PanelDialog.BUTTON_POSITIVE);
        find.setOnClickListener(v->{
            String query=field.getText().toString().trim();
            if(query.length()<2){field.setError("Введите название города");return;}
            int token=++searchToken;find.setEnabled(false);find.setText("Ищем…");field.setEnabled(false);
            new Thread(()->{
                try{
                    List<WeatherApi.City> cities=WeatherApi.search(query);
                    activity.runOnUiThread(()->results(token,sheet,field,find,cities));
                }catch(Exception failure){activity.runOnUiThread(()->results(token,sheet,field,find,null));}
            },"weather-search").start();
        });
    }
    private void results(int token,PanelDialog sheet,EditText field,Button find,List<WeatherApi.City> cities){
        if(!active||token!=searchToken||!sheet.isShowing())return;
        if(cities==null||cities.isEmpty()){
            field.setEnabled(true);field.requestFocus();find.setText("Найти");find.setEnabled(true);
            field.setError(cities==null?"Проверьте интернет и повторите поиск":"Город не найден. Уточните название");return;
        }
        sheet.dismiss();String[] labels=new String[cities.size()];
        for(int i=0;i<cities.size();i++)labels[i]=cities.get(i).label;
        dialog=new PanelDialog.Builder(activity).setTitle("Выберите город").setItems(labels,(d,i)->{
            if(active)feed.select(cities.get(i));
        }).setNegativeButton("Назад",(d,w)->search()).show();
    }
}
