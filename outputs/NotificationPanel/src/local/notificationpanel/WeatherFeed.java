package local.notificationpanel;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.*;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.*;
import java.util.*;

/** One foreground feed shared by the launcher and overlay. All state lives on main. */
final class WeatherFeed {
    private static WeatherFeed instance;
    static WeatherFeed get(Context c){
        if(instance==null)instance=new WeatherFeed(c.getApplicationContext());
        return instance;
    }
    private final Context app;
    private final SharedPreferences prefs;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final LocationManager manager;
    private final ConnectivityManager network;
    private final Set<Runnable> observers=new HashSet<>();
    private LocationListener listener;
    private ConnectivityManager.NetworkCallback connection;
    private Network lastNetwork;
    private boolean resolvingPlace;
    private int generation,failures;
    private long retryAt;
    private boolean loading;
    private WeatherApi.Point point;
    private WeatherState cached;
    private long cityId;
    private String place="",problem="";
    private static final String LOCATION_ERROR="Не удалось определить место. Включите геолокацию или выберите город вручную.";
    private static final String FETCH_ERROR="Не удалось обновить погоду. Проверьте интернет или повторите позже.";

    private WeatherFeed(Context context){
        app=context;manager=app.getSystemService(LocationManager.class);
        network=app.getSystemService(ConnectivityManager.class);
        prefs=app.getSharedPreferences("panel_weather",Context.MODE_PRIVATE);
        try{
            cityId=prefs.getLong("city",0);place=prefs.getString("name","");
            if(cityId<0||manual()==place.isEmpty())throw new IllegalArgumentException();
            cached=WeatherState.create(prefs.getInt("temperature",999),prefs.getInt("code",-1),prefs.getBoolean("night",false),
                    prefs.getLong("observed",0),prefs.getLong("received",0),System.currentTimeMillis());
            if(cached==null||!configured()){cached=null;save();}
        }catch(RuntimeException invalid){cityId=0;place="";cached=null;prefs.edit().clear().apply();}
    }
    private void save(){
        // Replace a single snapshot. Never persist an automatic city name or coordinates.
        SharedPreferences.Editor edit=prefs.edit().clear();
        if(manual())edit.putLong("city",cityId).putString("name",place);
        if(cached!=null)edit.putInt("temperature",cached.degrees).putInt("code",cached.code)
                .putBoolean("night",cached.night).putLong("observed",cached.observed).putLong("received",cached.received);
        edit.apply();
    }
    boolean manual(){return cityId>0;}
    boolean permitted(){return app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    boolean configured(){return manual()||permitted();}
    boolean busy(){return loading||listener!=null;}
    String problem(){return problem;}
    String place(){return place;}
    String locationLabel(){return !manual()&&point!=null?point.label():"";}
    WeatherState reading(){return configured()&&cached!=null&&cached.usable(System.currentTimeMillis())?cached:null;}
    boolean fallback(){return !problem.isEmpty()||(!manual()&&point==null);}
    void select(WeatherApi.City city){
        reset();cityId=city==null?0:city.id;place=city==null?"":city.name;point=city==null?null:city.point;
        save();notifyViews();refresh(true);
    }
    private void reset(){
        ++generation;stopLocation();loading=false;failures=0;retryAt=0;
        cached=null;point=null;place="";problem="";
    }
    private void notifyViews(){for(Runnable r:new ArrayList<>(observers))r.run();}
    void start(Runnable observer){
        if(!observers.add(observer))return;
        if(connection==null&&network!=null){
            connection=new ConnectivityManager.NetworkCallback(){
                @Override public void onAvailable(Network n){
                    if(connection!=this)return;
                    boolean restored=!n.equals(lastNetwork);lastNetwork=n;
                    if(restored&&failures>0&&FETCH_ERROR.equals(problem))refresh(true);
                }
                @Override public void onLost(Network n){
                    if(connection==this&&n.equals(lastNetwork))lastNetwork=null;
                }
            };
            try{network.registerDefaultNetworkCallback(connection,main);}catch(RuntimeException unavailable){connection=null;}
        }
        refresh(false);
        // If a request finished while hidden, defer reverse geocoding until reopening.
        if(!busy()&&!manual()&&permitted()&&reading()!=null&&point!=null&&place.isEmpty()&&!resolvingPlace)
            resolvePlace(point,generation);
        observer.run();
    }
    void stop(Runnable observer){
        observers.remove(observer);
        if(!observers.isEmpty())return;
        if(connection!=null){
            try{network.unregisterNetworkCallback(connection);}catch(RuntimeException ignored){}
            connection=null;
        }
        // Never wait for new coordinates in background. An already started weather
        // response can still populate the cache; it holds no Activity references.
        if(listener!=null){++generation;stopLocation();}
    }
    void refresh(boolean force){
        if(observers.isEmpty())return;
        if(!configured()){
            if(cached!=null||busy()||point!=null||!problem.isEmpty()){reset();save();notifyViews();}
            return;
        }
        if(busy())return;
        long now=System.currentTimeMillis();
        if(cached!=null&&!cached.usable(now)){cached=null;save();notifyViews();}
        if(!force){
            if(SystemClock.elapsedRealtime()<retryAt)return;
            if(failures==0&&cached!=null&&!cached.refreshDue(now)&&(manual()||point!=null))return;
        }
        final int token=++generation;
        resolvingPlace=false;
        if(manual()){
            if(point!=null)fetch(point,token);
            else{
                final long id=cityId;loading=true;notifyViews();
                new Thread(()->{
                    try{
                        WeatherApi.Point p=WeatherApi.lookup(id);
                        main.post(()->{
                            if(token!=generation)return;
                            loading=false;point=p;
                            if(!observers.isEmpty())fetch(p,token);
                        });
                    }catch(Exception failure){main.post(()->fail(FETCH_ERROR,token));}
                },"weather-city").start();
            }
            return;
        }
        try{
            if(manager==null||!manager.isLocationEnabled()){fail(LOCATION_ERROR,token);return;}
            List<String> providers=manager.getProviders(true);
            Location best=null;
            for(String provider:providers){
                try{
                    Location l=manager.getLastKnownLocation(provider);
                    if(valid(l)&&(best==null||l.getElapsedRealtimeNanos()>best.getElapsedRealtimeNanos()))best=l;
                }catch(RuntimeException unavailable){/* Try the remaining providers. */}
            }
            if(best!=null){useLocation(best,token);return;}
            listener=new LocationListener(){
                public void onLocationChanged(Location location){
                    if(this==listener&&generation==token&&valid(location))useLocation(location,token);
                }
                public void onProviderEnabled(String p){}public void onProviderDisabled(String p){}
                public void onStatusChanged(String p,int s,Bundle b){}
            };
            boolean requested=false;
            for(String provider:new String[]{"fused",LocationManager.NETWORK_PROVIDER}){
                if(!providers.contains(provider))continue;
                try{manager.requestLocationUpdates(provider,0,0,listener,Looper.getMainLooper());requested=true;}
                catch(RuntimeException unavailable){/* A broken fused provider need not block network. */}
            }
            if(!requested){fail(LOCATION_ERROR,token);return;}
            main.postDelayed(locationTimeout,12000);notifyViews();
        }catch(RuntimeException denied){fail(LOCATION_ERROR,token);}
    }
    private boolean valid(Location l){
        return l!=null&&l.hasAccuracy()&&WeatherState.usableFix((SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos())/1000000L,l.getAccuracy());
    }
    private final Runnable locationTimeout=()->{if(listener!=null)fail(LOCATION_ERROR,generation);};
    private void stopLocation(){
        main.removeCallbacks(locationTimeout);
        if(listener!=null)try{manager.removeUpdates(listener);}catch(RuntimeException ignored){}
        listener=null;
    }
    private void useLocation(Location l,int token){
        stopLocation();
        if(observers.isEmpty()||!permitted())return;
        try{fetch(new WeatherApi.Point(l.getLatitude(),l.getLongitude()),token);}
        catch(IllegalArgumentException invalid){fail(LOCATION_ERROR,token);}
    }
    private void fail(String message,int token){
        if(token!=generation)return;
        loading=false;stopLocation();problem=message;
        retryAt=SystemClock.elapsedRealtime()+WeatherState.backoff(++failures);notifyViews();
    }
    private void fetch(WeatherApi.Point p,int token){
        if(observers.isEmpty()||!configured()||generation!=token)return;
        loading=true;notifyViews();
        new Thread(()->{
            try{
                WeatherState state=WeatherApi.current(p);
                main.post(()->{
                    if(generation!=token)return;
                    loading=false;
                    if(!configured()){reset();save();notifyViews();return;}
                    if(!state.usable(System.currentTimeMillis())||(cached!=null&&p.same(point)&&state.observed<cached.observed)){
                        fail(FETCH_ERROR,token);return;
                    }
                    if(!manual()&&!p.same(point))place="";
                    point=p;cached=state;problem="";failures=0;retryAt=0;save();notifyViews();
                    if(!manual()&&place.isEmpty()&&!observers.isEmpty())resolvePlace(p,token);
                });
            }catch(Exception failure){main.post(()->fail(FETCH_ERROR,token));}
        },"panel-weather").start();
    }
    private void resolvePlace(WeatherApi.Point p,int token){
        resolvingPlace=true;
        try{
            if(!Geocoder.isPresent())return;
            Geocoder geo=new Geocoder(app,new Locale("ru"));
            if(Build.VERSION.SDK_INT>=33)geo.getFromLocation(p.lat,p.lon,1,addresses->applyPlace(addresses,token));
            else new Thread(()->{
                try{applyPlace(geo.getFromLocation(p.lat,p.lon,1),token);}catch(Exception unavailable){}
            },"panel-place").start();
        }catch(RuntimeException unavailable){/* The temperature does not depend on geocoding. */}
    }
    private void applyPlace(List<Address> addresses,int token){
        String name=WeatherController.nameFromAddresses(addresses);
        if(name!=null)main.post(()->{
            if(generation==token&&!manual()&&permitted()){place=name;notifyViews();}
        });
    }
}
