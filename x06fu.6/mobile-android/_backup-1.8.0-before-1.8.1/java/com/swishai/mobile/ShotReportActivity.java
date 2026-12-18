package com.swishai.mobile;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** 1.7 training report: one simple row per shot; tap a row for its MediaPipe measurements. */
public final class ShotReportActivity extends Activity {
    private static final int PAGE=Color.rgb(247,243,234),INK=Color.rgb(20,33,46),MUTED=Color.rgb(90,107,124),NAVY=Color.rgb(11,61,92),
        GREEN=Color.rgb(31,122,67),RED=Color.rgb(178,59,59),AMBER=Color.rgb(180,83,9),LINE=Color.rgb(236,230,216),ORANGE=Color.rgb(245,158,11);
    private TrainingStore store;private long sessionId;private LinearLayout body;private int open=-1;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);store=new TrainingStore(this);sessionId=getIntent().getLongExtra("result_id",0);
        getWindow().setStatusBarColor(PAGE);getWindow().setNavigationBarColor(PAGE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(PAGE);scroll.setFillViewport(true);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(16),dp(16),dp(28));scroll.addView(body);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        render();
    }
    @Override protected void onDestroy(){store.close();super.onDestroy();}
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private TextView label(ViewGroup parent,String value,float size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));parent.addView(t);return t;
    }
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}

    private void render(){
        body.removeAllViews();
        List<TrainingStore.ShotRecord> shots;try{shots=store.shotMetrics(sessionId);}catch(RuntimeException e){shots=List.of();}
        List<ShotReport.Row> rows=new ArrayList<>();int made=0,unsure=0;
        for(TrainingStore.ShotRecord s:shots){rows.add(s.row());if(ShotReport.MADE.equals(s.outcome()))made++;if(ShotReport.UNSURE.equals(s.outcome()))unsure++;}
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);body.addView(top,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView done=label(top,"完成",15,INK,false);done.setPadding(0,0,dp(16),0);done.setMinHeight(dp(48));done.setGravity(Gravity.CENTER_VERTICAL);done.setOnClickListener(v->openHistory());
        TextView spacer=label(top,"",1,INK,false);spacer.setLayoutParams(new LinearLayout.LayoutParams(0,1,1));
        TextView history=label(top,"歷史成績 ›",15,Color.rgb(154,91,0),false);history.setMinHeight(dp(48));history.setGravity(Gravity.CENTER_VERTICAL);history.setOnClickListener(v->openHistory());
        int count=shots.size();
        label(body,String.format(Locale.TAIWAN,"%d 投 %d 進 · %.0f%%",count,made,count==0?0:100.0*made/count),26,INK,true);
        label(body,unsure>0?"點一球看姿勢數據 · "+unsure+" 球待你確認":"點一球看姿勢數據",13,MUTED,false);
        if(count==0){
            TextView none=label(body,"這輪沒有逐球紀錄。1.7 之前的訓練，或訓練被中斷時，只會保留總投進數。",14,INK,false);none.setPadding(0,dp(16),0,0);return;
        }
        TextView summary=label(body,ShotReport.summary(rows),14,Color.WHITE,false);summary.setBackground(round(NAVY,14));summary.setPadding(dp(14),dp(10),dp(14),dp(10));summary.setLineSpacing(0,1.2f);
        LinearLayout.LayoutParams sp=(LinearLayout.LayoutParams)summary.getLayoutParams();sp.topMargin=dp(12);
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);list.setBackground(round(Color.WHITE,16));list.setClipToOutline(true);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);body.addView(list,lp);
        ShotReport.Baseline base=ShotReport.baseline(rows);
        for(int i=0;i<shots.size();i++)shotRow(list,shots.get(i),rows.get(i),base,i);
        TextView foot=label(body,"括號內是這輪進球的平均。姿勢由 MediaPipe 從單鏡頭 2D 畫面估計，角度會受拍攝角度影響；看不清楚的關節顯示「無法確認」。",11,MUTED,false);
        foot.setPadding(0,dp(12),0,0);foot.setLineSpacing(0,1.2f);
    }
    private void shotRow(LinearLayout list,TrainingStore.ShotRecord s,ShotReport.Row row,ShotReport.Baseline base,int index){
        String outcome=s.outcome();boolean pending=ShotReport.UNSURE.equals(outcome)&&s.userOutcome()==null;
        String result=ShotReport.MADE.equals(outcome)?"進":ShotReport.MISSED.equals(outcome)?"沒進":"待確認";
        int color=ShotReport.MADE.equals(outcome)?GREEN:ShotReport.MISSED.equals(outcome)?RED:AMBER;
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(dp(14),0,dp(14),0);head.setMinimumHeight(dp(52));
        head.setContentDescription("第 "+s.shotId()+" 球，"+result+"，點開看數據");head.setClickable(true);
        label(head,"#"+s.shotId(),13,MUTED,false).setLayoutParams(new LinearLayout.LayoutParams(dp(44),-2));
        label(head,s.userOutcome()!=null?"已由你確認":"",12,MUTED,false).setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        label(head,result,14,color,true);
        TextView arrow=label(head,open==index?"  ▴":"  ▾",13,MUTED,false);
        list.addView(head,new LinearLayout.LayoutParams(-1,-2));
        if(open==index){
            LinearLayout detail=new LinearLayout(this);detail.setOrientation(LinearLayout.VERTICAL);detail.setPadding(dp(14),0,dp(14),dp(14));list.addView(detail);
            ShotPose.Metrics m=s.metrics();
            metric(detail,"膝蓋最深彎曲",deg(m.knee()),deg(base.knee()));
            metric(detail,"下蹲→出手",sec(m.dipToRelease()),sec(base.dip()));
            metric(detail,"出手時手肘",deg(m.elbow()),deg(base.elbow()));
            metric(detail,"前臂仰角",deg(m.forearm()),deg(base.forearm()));
            metric(detail,"出手高度",head(m.height()),head(base.height()));
            TextView note=label(detail,ShotReport.note(row,base),13,INK,false);note.setBackground(round(PAGE,10));note.setPadding(dp(10),dp(8),dp(10),dp(8));note.setLineSpacing(0,1.2f);
            ((LinearLayout.LayoutParams)note.getLayoutParams()).topMargin=dp(8);
            if(pending){
                LinearLayout pick=new LinearLayout(this);LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,dp(48));pp.topMargin=dp(10);detail.addView(pick,pp);
                pickButton(pick,"進",Color.rgb(227,243,231),Color.rgb(31,81,48),s.shotId(),true);
                pickButton(pick,"沒進",Color.rgb(236,239,243),Color.rgb(44,58,72),s.shotId(),false);
            }
        }
        View line=new View(this);line.setBackgroundColor(LINE);list.addView(line,new LinearLayout.LayoutParams(-1,1));
        head.setOnClickListener(v->{open=open==index?-1:index;render();});
    }
    private void pickButton(LinearLayout row,String text,int bg,int fg,int shotId,boolean made){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(fg);b.setBackground(round(bg,12));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.setMargins(dp(4),0,dp(4),0);row.addView(b,p);
        b.setOnClickListener(v->{try{store.confirmShot(sessionId,shotId,made);render();}catch(RuntimeException e){IslandUi.error(this,e);}});
    }
    private void metric(LinearLayout parent,String name,String value,String madeAvg){
        LinearLayout r=new LinearLayout(this);r.setPadding(0,dp(3),0,dp(3));parent.addView(r);
        label(r,name,13,MUTED,false).setLayoutParams(new LinearLayout.LayoutParams(dp(104),-2));
        label(r,value,13,INK,true).setLayoutParams(new LinearLayout.LayoutParams(dp(88),-2));
        if(!madeAvg.equals("無法確認"))label(r,"（"+madeAvg+"）",12,MUTED,false);
    }
    private static String deg(Double v){return v==null?"無法確認":String.format(Locale.TAIWAN,"%.0f°",v);}
    private static String sec(Double v){return v==null?"無法確認":String.format(Locale.TAIWAN,"%.2f 秒",v);}
    private static String head(Double v){return v==null?"無法確認":String.format(Locale.TAIWAN,"肩上 %.1f 頭",v);}
    private void openHistory(){
        Intent next=new Intent(this,TrainingHistoryActivity.class);next.putExtras(getIntent());startActivity(next);finish();
    }
}
