package com.swishai.mobile;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Shared ocean palette and touch targets for the portrait screens. */
final class IslandUi {
    static final int OCEAN=Color.rgb(48,113,191),INK=Color.rgb(25,65,107),CREAM=Color.rgb(255,247,224),BLUE=Color.rgb(219,238,255),ORANGE=Color.rgb(244,171,79);
    private IslandUi(){}
    static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    static LinearLayout column(Context c){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);v.setPadding(dp(c,20),dp(c,12),dp(c,20),dp(c,20));return v;}
    static LinearLayout screen(Activity a){
        a.getWindow().setStatusBarColor(OCEAN);a.getWindow().setNavigationBarColor(OCEAN);
        ScrollView scroll=new ScrollView(a);scroll.setBackgroundColor(OCEAN);scroll.setFillViewport(true);LinearLayout body=column(a);scroll.addView(body);a.setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});return body;
    }
    static TextView text(LinearLayout parent,String value,int size,int color){
        TextView t=new TextView(parent.getContext());t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif-rounded",Typeface.NORMAL));t.setPadding(0,dp(t.getContext(),7),0,dp(t.getContext(),7));parent.addView(t);return t;
    }
    static Button button(LinearLayout parent,String value,boolean primary,Runnable click){
        Context c=parent.getContext();Button b=new Button(c);b.setText(value);b.setAllCaps(false);b.setTextSize(17);b.setTextColor(INK);b.setTypeface(Typeface.create("sans-serif-rounded",Typeface.BOLD));b.setBackground(round(primary?ORANGE:BLUE,dp(c,20)));b.setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(c,10);b.setMinHeight(dp(c,56));parent.addView(b,params);b.setOnClickListener(v->click.run());return b;
    }
    static LinearLayout card(LinearLayout parent){Context c=parent.getContext();LinearLayout v=column(c);v.setBackground(round(CREAM,dp(c,24)));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(c,16);parent.addView(v,p);return v;}
    static void hero(LinearLayout parent){ImageView image=new ImageView(parent.getContext());image.setImageResource(R.drawable.island_court);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(round(OCEAN,dp(parent.getContext(),24)));image.setClipToOutline(true);image.setContentDescription("藍色海洋中的海島籃球場");parent.addView(image,new LinearLayout.LayoutParams(-1,dp(parent.getContext(),210)));}
    static EditText input(LinearLayout parent,String label,String value,boolean number){
        text(parent,label,14,INK);EditText e=new EditText(parent.getContext());e.setText(value);e.setTextColor(INK);e.setHintTextColor(INK);e.setTextSize(17);e.setSingleLine(true);e.setContentDescription(label);e.setMinHeight(dp(parent.getContext(),48));
        e.setInputType(number?android.text.InputType.TYPE_CLASS_NUMBER:android.text.InputType.TYPE_CLASS_TEXT);parent.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
    }
    static void error(Context context,Exception e){new AlertDialog.Builder(context).setTitle("暫時無法完成").setMessage(e.getMessage()==null?"請檢查手機儲存空間後重試。":e.getMessage()).setPositiveButton("知道了",null).show();}
    static ScrollView scroll(Context c,LinearLayout body){ScrollView s=new ScrollView(c);s.setBackgroundColor(CREAM);s.addView(body);return s;}
}
