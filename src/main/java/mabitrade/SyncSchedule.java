package mabitrade;

import java.time.*;
import java.util.List;

/** Pure timing policy; no timers or network activity in this class. */
final class SyncSchedule {
    static final Duration NORMAL=Duration.ofHours(1), WAITING=Duration.ofMinutes(5);
    static Duration next(List<TradeItem> items,Instant now,int consecutiveFailures,Duration retryAfter){
        Duration base;
        if(consecutiveFailures>0){
            // 5,10,20,40,60 minutes; avoid hammering an unreachable server.
            long minutes=Math.min(60,5L << Math.min(consecutiveFailures-1,4));
            base=Duration.ofMinutes(minutes);
            if(retryAfter!=null&&retryAfter.compareTo(base)>0)base=retryAfter;
        }else if(!RemoteData.rotation(items).equals(RemoteData.month(now))){
            base=WAITING;
        }else{
            base=NORMAL;
            // If this app is open across the rotation boundary, check as soon as the new month begins.
            Instant boundary=StateManager.rotationBoundary(RemoteData.month(now).plusMonths(1)).toInstant();
            Duration until=Duration.between(now,boundary);
            if(!until.isNegative()&&until.compareTo(base)<0)base=until;
        }
        return base.isZero()?Duration.ofSeconds(1):base;
    }
    static int timerMillis(Duration delay){
        // Swing Timer accepts an int in milliseconds; clamp overflows without integer wraparound.
        if(delay.compareTo(Duration.ofMillis(Integer.MAX_VALUE))>=0)return Integer.MAX_VALUE;
        return Math.max(1000,(int)delay.toMillis());
    }
}
