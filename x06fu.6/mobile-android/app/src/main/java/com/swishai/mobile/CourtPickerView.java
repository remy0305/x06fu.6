package com.swishai.mobile;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** 1.10 半場圖：顯示每一球的位置點（綠＝進、紅＝沒進、橘＝待確認），可點選設定出手位置。籃框在上。 */
public final class CourtPickerView extends View {
    public record Dot(ShotSpot.Spot spot,int color) {}
    public static final int MADE=Color.rgb(31,122,67),MISSED=Color.rgb(178,59,59),UNSURE=Color.rgb(217,119,6);
    private final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG),fill=new Paint(Paint.ANTI_ALIAS_FLAG),text=new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Dot> dots=List.of();
    private ShotSpot.Spot selected;
    private Consumer<ShotSpot.Spot> onPick;

    public CourtPickerView(Context c){
        super(c);
        line.setStyle(Paint.Style.STROKE);line.setStrokeWidth(dp(1.5f));line.setColor(Color.rgb(120,72,24));
        text.setColor(Color.argb(110,120,72,24));text.setTextAlign(Paint.Align.CENTER);text.setTextSize(dp(15));text.setFakeBoldText(true);
        setContentDescription("半場圖，點選出手位置");
    }
    private float dp(float v){return v*getResources().getDisplayMetrics().density;}
    public void setDots(List<Dot> d){dots=List.copyOf(d);invalidate();}
    public void setSelected(ShotSpot.Spot s){selected=s;invalidate();}
    public ShotSpot.Spot selected(){return selected;}
    public void setOnPick(Consumer<ShotSpot.Spot> c){onPick=c;setClickable(c!=null);}

    @Override protected void onMeasure(int w,int h){
        int width=MeasureSpec.getSize(w);setMeasuredDimension(width,(int)(width*ShotSpot.DEPTH/(2*ShotSpot.HALF_WIDTH)));
    }
    private float px(double x){return (float)((x+ShotSpot.HALF_WIDTH)/(2*ShotSpot.HALF_WIDTH)*getWidth());}
    private float py(double y){return (float)(y/ShotSpot.DEPTH*getHeight());}
    private float scale(){return getWidth()/(float)(2*ShotSpot.HALF_WIDTH);}

    @Override protected void onDraw(Canvas c){
        fill.setColor(Color.rgb(240,214,170));c.drawRect(0,0,getWidth(),getHeight(),fill);
        float s=scale();
        c.drawRect(1,1,getWidth()-1,getHeight()-1,line);
        c.drawRect(px(-2.45),py(0),px(2.45),py(5.8),line);                              // 禁區
        c.drawCircle(px(0),py(5.8),1.8f*s,line);                                          // 罰球圈
        c.drawLine(px(-.9),py(1.2),px(.9),py(1.2),line);                                 // 籃板
        c.drawCircle(px(0),py(ShotSpot.RIM_Y),.225f*s,line);                              // 籃框
        // 三分線：兩側直線 + 6.75 m 弧
        c.drawLine(px(-ShotSpot.CORNER_X),py(0),px(-ShotSpot.CORNER_X),py(ShotSpot.CORNER_Y),line);
        c.drawLine(px(ShotSpot.CORNER_X),py(0),px(ShotSpot.CORNER_X),py(ShotSpot.CORNER_Y),line);
        float r=(float)ShotSpot.THREE*s;RectF arc=new RectF(px(0)-r,py(ShotSpot.RIM_Y)-r,px(0)+r,py(ShotSpot.RIM_Y)+r);
        double start=Math.toDegrees(Math.asin((ShotSpot.CORNER_Y-ShotSpot.RIM_Y)/ShotSpot.THREE));
        c.drawArc(arc,(float)start,(float)(180-2*start),false,line);
        // 1～5 方向的分界（淡虛線）與號碼
        Paint dash=new Paint(line);dash.setColor(Color.argb(70,120,72,24));dash.setPathEffect(new DashPathEffect(new float[]{dp(4),dp(4)},0));
        for(double a:new double[]{-54,-18,18,54}){double rad=Math.toRadians(a);double len=12;
            c.drawLine(px(0),py(ShotSpot.RIM_Y),px(Math.sin(rad)*len),py(ShotSpot.RIM_Y+Math.cos(rad)*len),dash);}
        double[] mid={-72,-36,0,36,72};
        for(int i=0;i<5;i++){double rad=Math.toRadians(mid[i]);double d=i==0||i==4?5.2:8.6;
            c.drawText(String.valueOf(i+1),px(Math.sin(rad)*d),py(ShotSpot.RIM_Y+Math.cos(rad)*d)+dp(5),text);}
        for(Dot d:dots){fill.setColor(d.color());c.drawCircle(px(d.spot().x()),py(d.spot().y()),dp(6),fill);}
        if(selected!=null){
            fill.setColor(Color.rgb(11,61,92));c.drawCircle(px(selected.x()),py(selected.y()),dp(10),fill);
            fill.setColor(Color.WHITE);c.drawCircle(px(selected.x()),py(selected.y()),dp(4),fill);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(onPick==null)return false;
        if(e.getAction()==MotionEvent.ACTION_DOWN||e.getAction()==MotionEvent.ACTION_MOVE||e.getAction()==MotionEvent.ACTION_UP){
            selected=new ShotSpot.Spot(e.getX()/getWidth()*2*ShotSpot.HALF_WIDTH-ShotSpot.HALF_WIDTH,e.getY()/getHeight()*ShotSpot.DEPTH);
            invalidate();
            if(e.getAction()==MotionEvent.ACTION_UP){onPick.accept(selected);performClick();}
            return true;
        }
        return false;
    }
    @Override public boolean performClick(){return super.performClick();}

    /** 彈出半場圖讓使用者點位置。onClear 為 null 時不顯示「清除」。 */
    public static void pick(Context context,String title,ShotSpot.Spot initial,List<Dot> dots,Consumer<ShotSpot.Spot> onDone,Runnable onClear){
        LinearLayout box=new LinearLayout(context);box.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(16*context.getResources().getDisplayMetrics().density);box.setPadding(pad,pad/2,pad,0);
        TextView hint=new TextView(context);hint.setText(initial==null?"點你出手的位置":ShotSpot.label(initial));hint.setTextSize(15);hint.setTextColor(Color.rgb(20,33,46));box.addView(hint);
        CourtPickerView court=new CourtPickerView(context);court.setDots(dots);court.setSelected(initial);
        court.setOnPick(s->hint.setText(ShotSpot.label(s)));
        box.addView(court,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog.Builder b=new AlertDialog.Builder(context).setTitle(title).setView(box)
            .setNegativeButton("取消",null)
            .setPositiveButton("確定",(d,w)->{if(court.selected()!=null)onDone.accept(court.selected());});
        if(onClear!=null)b.setNeutralButton("清除",(d,w)->onClear.run());
        b.show();
    }
}
