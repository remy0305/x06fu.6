package com.swishai.mobile;

import java.util.*;

/** Dates are captured on the phone when a training session starts. */
public final class TrainingStats {
    private TrainingStats() {}
    public record Result(long id,long playerId,long startedAt,long endedAt,String day,int shots,int made,String state,
        String title,String note,long durationMs,TrainingGoal goal,long reachedMs,int beforeShots,int beforeMade,String video,long deletedAt,boolean edited) {
        public Result {
            if(shots<0||made<0||made>shots)throw new IllegalArgumentException("無效的投籃統計");
        }
        public double rate(){return shots==0?0:100.0*made/shots;}
        public boolean actualGoalReached(){return goal.reached(shots,made,durationMs);}
        public String label(){return day+" "+java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss").format(java.time.Instant.ofEpochMilli(startedAt).atZone(java.time.ZoneId.systemDefault()))+" · "+title;}
        @Override public String toString(){return label();}
    }
    public record Day(String date,int sessions,int shots,int made) {
        public double rate(){return shots==0?0:100.0*made/shots;}
    }
    public static List<Day> days(List<Result> results,long playerId){
        Map<String,int[]> sums=new TreeMap<>(Comparator.reverseOrder());
        for(Result r:results){
            if(r.playerId()!=playerId||r.state().equals("active")||r.deletedAt()>0)continue;
            int[] sum=sums.computeIfAbsent(r.day(),d->new int[3]);sum[0]++;sum[1]+=r.shots();sum[2]+=r.made();
        }
        List<Day> days=new ArrayList<>();
        sums.forEach((date,sum)->days.add(new Day(date,sum[0],sum[1],sum[2])));
        return days;
    }
    public static String counts(int shots,int made){
        return String.format(Locale.TAIWAN,"出手 %d　進球 %d　命中率 %.1f%%",shots,made,shots==0?0:100.0*made/shots);
    }
    public static String comparison(Day before,Day after){
        return String.format(Locale.TAIWAN,"%s → %s\n出手 %d → %d（%+d）\n進球 %d → %d（%+d）\n命中率 %.1f%% → %.1f%%（%+.1f 個百分點）",
            before.date(),after.date(),before.shots(),after.shots(),after.shots()-before.shots(),
            before.made(),after.made(),after.made()-before.made(),before.rate(),after.rate(),after.rate()-before.rate());
    }
}
