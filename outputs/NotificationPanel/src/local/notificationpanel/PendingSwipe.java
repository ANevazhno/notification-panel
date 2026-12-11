package local.notificationpanel;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Briefly omits the exact notification instances accepted for dismissal. */
final class PendingSwipe<T> {
    private static final long TIMEOUT_MS=2000;
    private final Map<T,Long> deadlines=new IdentityHashMap<>();

    void add(Collection<T> targets,long now){
        for(T target:targets)deadlines.put(target,now+TIMEOUT_MS);
    }
    boolean contains(T target){return deadlines.containsKey(target);}
    long update(Collection<T> current,long now){
        if(deadlines.isEmpty())return Long.MAX_VALUE;
        Set<T> live=Collections.newSetFromMap(new IdentityHashMap<>());
        live.addAll(current);
        long next=Long.MAX_VALUE;
        for(Iterator<Map.Entry<T,Long>> i=deadlines.entrySet().iterator();i.hasNext();){
            Map.Entry<T,Long> e=i.next();
            if(e.getValue()<=now||!live.contains(e.getKey()))i.remove();
            else next=Math.min(next,e.getValue());
        }
        return next;
    }
}
