package com.swishai.mobile;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.*;

/** Estimated shot chart, with unresolved outcomes and unlocated shots kept separate. */
public final class CourtMapView extends View {
    private final List<CourtShotTracker.ShotPoint> points;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    public CourtMapView(Context c,List<CourtShotTracker.ShotPoint> points){super(c);this.points=List.copyOf(points);setContentDescription("球場出手位置圖，位置為校正後估計；綠色進球、紅色未進、灰色結果未確認");}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);float margin=28*getResources().getDisplayMetrics().density;
        float scale=Math.min((getWidth()-2*margin)/15,(getHeight()-2*margin)/14);if(scale<=0)return;
        canvas.save();canvas.translate((getWidth()-15*scale)/2,(getHeight()-14*scale)/2);canvas.scale(scale,scale);canvas.translate(7.5f,0);
        paint.setStyle(Paint.Style.FILL);paint.setColor(IslandUi.ORANGE);canvas.drawRect(-7.5f,0,7.5f,14,paint);
        paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.055f);canvas.drawRect(-7.5f,0,7.5f,14,paint);canvas.drawRect(-2.45f,0,2.45f,5.8f,paint);canvas.drawCircle(0,5.8f,1.8f,paint);
        canvas.drawLine(-.9f,1.2f,.9f,1.2f,paint);canvas.drawCircle(0,1.575f,.225f,paint);canvas.drawLine(-6.6f,0,-6.6f,2.99f,paint);canvas.drawLine(6.6f,0,6.6f,2.99f,paint);canvas.drawArc(new RectF(-6.75f,1.575f-6.75f,6.75f,1.575f+6.75f),12.1f,155.8f,false,paint);
        for(var p:points)if(p.x()!=null&&p.y()!=null){
            paint.setStyle(Paint.Style.FILL);paint.setColor(p.outcome().equals("確認進球")?Color.rgb(26,139,89):p.outcome().equals("確認未進")?Color.rgb(190,49,60):Color.rgb(85,97,115));canvas.drawCircle(p.x().floatValue(),p.y().floatValue(),.2f,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.04f);paint.setColor(Color.WHITE);canvas.drawCircle(p.x().floatValue(),p.y().floatValue(),.2f,paint);
        }
        canvas.restore();
    }
    static void show(Context c,List<CourtShotTracker.ShotPoint> points,boolean edited){
        android.widget.LinearLayout body=IslandUi.column(c);long located=points.stream().filter(p->p.x()!=null).count();
        IslandUi.text(body,"逐球紀錄 "+points.size()+" 球 · 可定位 "+located+" 球 · 位置無法確認 "+(points.size()-located)+" 球",17,IslandUi.INK);
        IslandUi.text(body,"上方為籃框／底線，左右以面向籃框為準。\n綠：進球　紅：未進　灰：結果未確認\n位置為 FIBA 球場校正後的估計。",14,IslandUi.INK);
        if(edited)IslandUi.text(body,"本輪合計已編輯；此圖保留原始逐球 AI 記錄，不會把修改的球數硬配到位置。",14,IslandUi.INK);
        body.addView(new CourtMapView(c,points),new android.widget.LinearLayout.LayoutParams(-1,IslandUi.dp(c,330)));
        if(points.isEmpty())IslandUi.text(body,"這輪沒有逐球位置資料；舊版訓練不會補造出手點。",15,IslandUi.INK);
        new android.app.AlertDialog.Builder(c).setTitle("球場出手點").setView(IslandUi.scroll(c,body)).setPositiveButton("返回",null).show();
    }
}
