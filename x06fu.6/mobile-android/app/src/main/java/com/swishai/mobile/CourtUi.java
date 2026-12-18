package com.swishai.mobile;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Warm court look for the home screens (design C, 2026-12-15). */
final class CourtUi {
    static final int SAND=Color.rgb(243,227,200),PAPER=Color.rgb(255,246,230),ORANGE=Color.rgb(224,122,58),
        BROWN=Color.rgb(122,46,14),DARK=Color.rgb(43,22,8),MUTED=Color.rgb(122,74,46),TRACK=Color.rgb(234,211,176);
    private CourtUi(){}
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable round(int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}

    static LinearLayout screen(Activity a){
        Window w=a.getWindow();w.setStatusBarColor(SAND);w.setNavigationBarColor(SAND);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll=new ScrollView(a);scroll.setBackgroundColor(SAND);scroll.setFillViewport(true);
        LinearLayout body=new LinearLayout(a);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(a,20),dp(a,16),dp(a,20),dp(a,24));
        scroll.addView(body,new FrameLayout.LayoutParams(-1,-1));a.setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        return body;
    }
    static TextView text(ViewGroup parent,String value,float size,int color,boolean bold){
        TextView t=new TextView(parent.getContext());t.setText(value);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-black":"sans-serif",Typeface.NORMAL));parent.addView(t);return t;
    }
    static LinearLayout card(LinearLayout parent,int color,float radius,float topMargin){
        Context c=parent.getContext();LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);v.setPadding(dp(c,16),dp(c,16),dp(c,16),dp(c,16));
        v.setBackground(round(color,dp(c,radius)));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(c,topMargin);parent.addView(v,p);return v;
    }
    /** Flat button: paper on sand, dark text. */
    static Button button(ViewGroup parent,String value,Runnable click){
        Context c=parent.getContext();Button b=new Button(c);b.setText(value);b.setAllCaps(false);b.setTextSize(16);b.setTextColor(DARK);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));b.setBackground(round(PAPER,dp(c,16)));b.setStateListAnimator(null);b.setMinHeight(dp(c,52));
        b.setOnClickListener(v->click.run());return b;
    }
    /** The one big action: dark pill. */
    static Button primary(LinearLayout parent,String value,Runnable click){
        Context c=parent.getContext();Button b=new Button(c);b.setText(value);b.setAllCaps(false);b.setTextSize(22);b.setTextColor(PAPER);
        b.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));b.setBackground(round(DARK,dp(c,38)));b.setStateListAnimator(null);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(c,76));p.topMargin=dp(c,16);parent.addView(b,p);b.setOnClickListener(v->click.run());return b;
    }
    static void spacer(LinearLayout parent){View v=new View(parent.getContext());parent.addView(v,new LinearLayout.LayoutParams(-1,0,1f));}
    static LinearLayout row(LinearLayout parent,float topMargin){
        Context c=parent.getContext();LinearLayout r=new LinearLayout(c);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(c,topMargin);parent.addView(r,p);return r;
    }
    static LinearLayout.LayoutParams weight(Context c,float leftMargin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(c,52),1f);p.leftMargin=dp(c,leftMargin);return p;}

    /** Half court seen from the baseline, basket at the top, the five shooting spots of the user's sketch.
     *  rates[i] is null when there is no data for spot i+1 (shown as "—"). */
    static final class CourtView extends View {
        private final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG),dot=new Paint(Paint.ANTI_ALIAS_FLAG),label=new Paint(Paint.ANTI_ALIAS_FLAG);
        private Integer[] rates=new Integer[5];
        CourtView(Context c){super(c);line.setStyle(Paint.Style.STROKE);line.setColor(Color.argb(140,255,246,230));line.setStrokeWidth(dp(c,1.5f));
            label.setTextAlign(Paint.Align.CENTER);label.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));label.setTextSize(dp(c,12));
            setContentDescription("半場五個出手位置的命中率");}
        void setRates(Integer[] r){rates=r;invalidate();}
        @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);setMeasuredDimension(width,Math.round(width*190f/320f));}
        @Override protected void onDraw(Canvas canvas){
            float s=getWidth()/320f;canvas.save();canvas.scale(s,s);
            canvas.drawRoundRect(new RectF(2,2,318,188),10,10,line);
            Path arc=new Path();arc.moveTo(30,2);arc.lineTo(30,60);arc.arcTo(new RectF(30,-70,290,190),180,-180,false);arc.lineTo(290,2);canvas.drawPath(arc,line);
            canvas.drawRect(120,2,200,98,line);
            Paint rim=new Paint(line);rim.setColor(PAPER);rim.setStrokeWidth(3);canvas.drawCircle(160,24,9,rim);
            float[][] spots={{40,34},{96,128},{160,160},{224,128},{280,34}};
            label.setTextSize(13);
            for(int i=0;i<5;i++){
                Integer r=rates[i];boolean high=r!=null&&r>=50;
                dot.setColor(r==null?Color.argb(115,122,46,14):high?PAPER:BROWN);canvas.drawCircle(spots[i][0],spots[i][1],20,dot);
                label.setColor(high?BROWN:PAPER);canvas.drawText(r==null?String.valueOf(i+1):r+"%",spots[i][0],spots[i][1]+5,label);
            }
            canvas.restore();
        }
    }
}
