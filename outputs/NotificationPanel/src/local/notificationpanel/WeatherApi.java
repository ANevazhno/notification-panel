package local.notificationpanel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Only named Open-Meteo endpoints; no notification data is used. */
final class WeatherApi {
    private static final String GEO="https://geocoding-api.open-meteo.com/v1/";
    static final class Point {
        final double lat,lon;
        Point(double lat,double lon){
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)
                throw new IllegalArgumentException("Invalid weather location");
            this.lat=Math.round(lat*100)/100.0;this.lon=Math.round(lon*100)/100.0;
        }
        boolean same(Point point){return point!=null&&lat==point.lat&&lon==point.lon;}
        String label(){return String.format(Locale.ROOT,"%.2f, %.2f",lat,lon);}
    }
    static final class City {
        final long id;
        final String name,label;
        final Point point;
        City(JSONObject item)throws Exception{
            id=item.getLong("id");name=item.getString("name").trim();
            if(id<=0||name.isEmpty()||name.length()>120)throw new IOException("Invalid city");
            String region=item.optString("admin1",""),country=item.optString("country","");
            label=name+(region.isEmpty()||region.equals(name)?"":", "+region)+(country.isEmpty()?"":", "+country);
            point=new Point(item.getDouble("latitude"),item.getDouble("longitude"));
        }
    }
    private static JSONObject request(String url)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        UpdateCore.fetch(url,bytes,65536);
        return new JSONObject(bytes.toString("UTF-8"));
    }
    static List<City> search(String query)throws Exception{
        JSONArray items=request(GEO+"search?name="+URLEncoder.encode(query,"UTF-8")+"&count=7&language=ru&format=json").optJSONArray("results");
        List<City> cities=new ArrayList<>();
        if(items!=null)for(int i=0;i<items.length()&&i<7;i++){
            try{cities.add(new City(items.getJSONObject(i)));}catch(Exception malformed){/* skip this result */}
        }
        return cities;
    }
    static Point lookup(long id)throws Exception{
        City city=new City(request(GEO+"get?id="+id+"&language=ru&format=json"));
        if(city.id!=id)throw new IOException("Unexpected city");
        return city.point;
    }
    static WeatherState current(Point point)throws Exception{
        String url=String.format(Locale.ROOT,"https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code,is_day&temperature_unit=celsius&timeformat=unixtime",point.lat,point.lon);
        return parse(request(url),System.currentTimeMillis());
    }
    static WeatherState parse(JSONObject data,long now)throws Exception{
        JSONObject current=data.getJSONObject("current");
        long observed=Math.multiplyExact(current.getLong("time"),1000L);
        WeatherState state=WeatherState.create(current.getDouble("temperature_2m"),current.optInt("weather_code",-1),
                current.optInt("is_day",1)==0,observed,now,now);
        if(state==null)throw new IOException("No recent weather reading");
        return state;
    }
}
