package com.swishai.mobile;

import java.util.*;

public record TrainingGoal(int shots,int made,int seconds,boolean all) {
    public TrainingGoal {
        if(shots<0||shots>10000||made<0||made>10000||seconds<0||seconds>86400)throw new IllegalArgumentException("目標請填合理的正整數；最長 24 小時");
    }
    public boolean enabled(){return shots>0||made>0||seconds>0;}
    public boolean reached(int actualShots,int actualMade,long elapsedMs){
        if(!enabled())return false;
        boolean s=shots>0&&actualShots>=shots,m=made>0&&actualMade>=made,t=seconds>0&&elapsedMs>=seconds*1000L;
        return all?(shots==0||s)&&(made==0||m)&&(seconds==0||t):s||m||t;
    }
    public String description(){
        List<String> parts=new ArrayList<>();if(shots>0)parts.add("出手 "+shots+" 次");if(made>0)parts.add("進球 "+made+" 球");if(seconds>0)parts.add("時間 "+duration(seconds*1000L));
        return parts.isEmpty()?"自由訓練 · 手動結束":String.join(" ／ ",parts)+(parts.size()>1?(all?"\n全部達成":"\n任一達成"):"");
    }
    public static String duration(long ms){long s=Math.max(0,ms/1000);return String.format(Locale.TAIWAN,"%02d:%02d",s/60,s%60);}
}
