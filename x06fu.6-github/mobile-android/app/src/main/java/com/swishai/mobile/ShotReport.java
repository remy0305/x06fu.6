package com.swishai.mobile;

import java.util.*;

/** Turns per-shot measurements into the report: compares each shot with this round's made shots. */
public final class ShotReport {
    public static final String MADE="確認進球",MISSED="確認未進",UNSURE="無法判定";
    public record Row(int shotId,double time,String outcome,ShotPose.Metrics metrics) {
        public boolean made(){return MADE.equals(outcome);}
        public boolean missed(){return MISSED.equals(outcome);}
    }
    /** Averages over made shots; null where fewer than two made shots carry the measurement. */
    public record Baseline(Double knee,Double dip,Double elbow,Double forearm,Double height) {}
    private interface Field{Double get(ShotPose.Metrics m);}
    private static final Field KNEE=ShotPose.Metrics::knee,DIP=ShotPose.Metrics::dipToRelease,ELBOW=ShotPose.Metrics::elbow,FOREARM=ShotPose.Metrics::forearm,HEIGHT=ShotPose.Metrics::height;

    public static Baseline baseline(List<Row> rows){return new Baseline(avg(rows,KNEE,true),avg(rows,DIP,true),avg(rows,ELBOW,true),avg(rows,FOREARM,true),avg(rows,HEIGHT,true));}
    private static Double avg(List<Row> rows,Field f,boolean made){
        double sum=0;int n=0;for(Row r:rows)if(made?r.made():r.missed()){Double v=f.get(r.metrics());if(v!=null){sum+=v;n++;}}
        return n>=2?sum/n:null;
    }
    /** One short line per shot: what differs from this round's made shots, or why nothing can be said. */
    public static String note(Row row,Baseline b){
        ShotPose.Metrics m=row.metrics();
        if(m.empty())return "這球骨架看不清楚（被遮住或離鏡頭太遠），沒有姿勢數據。";
        List<String> parts=new ArrayList<>();
        if(m.knee()!=null&&b.knee()!=null&&m.knee()-b.knee()>=8)parts.add(String.format(Locale.TAIWAN,"膝蓋蹲得比較淺（%+.0f°）",m.knee()-b.knee()));
        if(m.knee()!=null&&b.knee()!=null&&b.knee()-m.knee()>=12)parts.add(String.format(Locale.TAIWAN,"膝蓋蹲得比較深（%+.0f°）",m.knee()-b.knee()));
        if(m.dipToRelease()!=null&&b.dip()!=null&&Math.abs(m.dipToRelease()-b.dip())>=.08)parts.add(String.format(Locale.TAIWAN,"出手%s %.2f 秒",m.dipToRelease()<b.dip()?"比較快":"比較慢",Math.abs(m.dipToRelease()-b.dip())));
        if(m.elbow()!=null&&b.elbow()!=null&&b.elbow()-m.elbow()>=8)parts.add(String.format(Locale.TAIWAN,"手肘沒完全伸直（%+.0f°）",m.elbow()-b.elbow()));
        if(m.forearm()!=null&&b.forearm()!=null&&Math.abs(m.forearm()-b.forearm())>=6)parts.add(String.format(Locale.TAIWAN,"前臂仰角%s（%+.0f°）",m.forearm()>b.forearm()?"偏高":"偏低",m.forearm()-b.forearm()));
        if(m.height()!=null&&b.height()!=null&&Math.abs(m.height()-b.height())>=.2)parts.add(String.format(Locale.TAIWAN,"出手點%s",m.height()>b.height()?"比較高":"比較低"));
        if(b.knee()==null&&b.dip()==null&&b.elbow()==null)return "這輪進球少於 2 球，還沒有可比較的基準。";
        if(parts.isEmpty())return row.made()?"和這輪進球的動作一致。":"姿勢和進球時差不多，可能是力道或方向的差別。";
        return String.join("、",parts)+"。";
    }
    /** The round's one-line takeaway: the measurement where missed shots differ most from made ones. */
    public static String summary(List<Row> rows){
        int made=0,missed=0;for(Row r:rows){if(r.made())made++;if(r.missed())missed++;}
        if(made<2||missed<2)return "進球和沒進的球各要 2 球以上才能比較，這輪先記錄下來。";
        String best=null;double score=0;
        Double k1=avg(rows,KNEE,true),k2=avg(rows,KNEE,false);
        if(k1!=null&&k2!=null&&k2-k1>=6&&(k2-k1)/8>score){score=(k2-k1)/8;best=String.format(Locale.TAIWAN,"沒進的球膝蓋平均比進球時淺 %.0f°，下一輪先注意下蹲。",k2-k1);}
        Double d1=avg(rows,DIP,true),d2=avg(rows,DIP,false);
        if(d1!=null&&d2!=null&&Math.abs(d2-d1)>=.06&&Math.abs(d2-d1)/.08>score){score=Math.abs(d2-d1)/.08;best=String.format(Locale.TAIWAN,"沒進的球從下蹲到出手平均%s %.2f 秒，試著保持一樣的節奏。",d2<d1?"快了":"慢了",Math.abs(d2-d1));}
        Double e1=avg(rows,ELBOW,true),e2=avg(rows,ELBOW,false);
        if(e1!=null&&e2!=null&&e1-e2>=6&&(e1-e2)/8>score){score=(e1-e2)/8;best=String.format(Locale.TAIWAN,"沒進的球手肘平均少伸直 %.0f°，出手時把手臂推到底。",e1-e2);}
        Double f1=avg(rows,FOREARM,true),f2=avg(rows,FOREARM,false);
        if(f1!=null&&f2!=null&&Math.abs(f2-f1)>=5&&Math.abs(f2-f1)/6>score){score=Math.abs(f2-f1)/6;best=String.format(Locale.TAIWAN,"沒進的球前臂仰角平均%s %.0f°，注意出手角度。",f2>f1?"高了":"低了",Math.abs(f2-f1));}
        return best!=null?best:"進球和沒進的球姿勢差不多，差別可能在力道或方向。";
    }
}
