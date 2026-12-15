package local.notificationpanel;

import static local.notificationpanel.WeatherState.*;

public final class WeatherStateTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void codes(Sky expected,int... codes){for(int c:codes)check(sky(c)==expected,"WMO "+c);}
    public static void main(String[] args){
        codes(Sky.CLEAR,0);codes(Sky.PARTLY,1,2);codes(Sky.CLOUD,3);codes(Sky.FOG,45,48);
        codes(Sky.RAIN,51,53,55,56,57,61,63,65,66,67,80,81,82);
        codes(Sky.SNOW,71,73,75,77,85,86);codes(Sky.STORM,95,96,99);codes(Sky.UNKNOWN,-1,88,100);
        long now=1797357600000L;
        WeatherState fresh=create(-3.8,73,true,now-10*MIN,now,now);
        check(fresh!=null&&fresh.night&&fresh.temperature().equals("-4°")&&fresh.description().equals("Снег"),"snow by code, signed temperature");
        check(!fresh.refreshDue(now+14*MIN)&&fresh.refreshDue(now+15*MIN),"update interval");
        check(!fresh.stale(now+19*MIN)&&fresh.stale(now+20*MIN)&&fresh.usable(now+20*MIN),"30 minutes from model time, not fetch");
        WeatherState restored=create(fresh.degrees,fresh.code,fresh.night,fresh.observed,fresh.received,now+4*60*MIN);
        check(restored!=null&&restored.stale(now+4*60*MIN)&&restored.refreshDue(now+4*60*MIN),"offline after process restart");
        check(!fresh.usable(fresh.observed+EXPIRE)&&create(1,63,false,now-EXPIRE,now,now)==null,"strict six-hour limit");
        check(create(Double.NaN,45,true,now,now,now)==null&&create(106,45,false,now,now,now)==null,"malformed temperatures");
        check(create(1,0,true,now+6*MIN,now,now)==null&&create(1,0,true,now,now,now-MIN)==null&&!fresh.usable(now-1),"future dated cache and clock rollback");
        check(create(0,-1,false,now,now,now).sky==Sky.UNKNOWN,"missing code does not invent sunshine");
        check(backoff(1)==30000&&backoff(2)==MIN&&backoff(10)==5*MIN,"bounded retries");
        check(usableFix(25*MIN,20000)&&!usableFix(31*MIN,150)&&!usableFix(-1,500)&&!usableFix(MIN,20001),"fix validity");
        System.out.println("PASS WeatherState: WMO, night, refresh, stale/restart, expiry, invalid data, retry, location age");
    }
}
