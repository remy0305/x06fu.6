package com.swishai.mobile;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Frozen raw camera image, so points use the same coordinates as the pose detector. */
final class CourtCalibrationDialog {
    private CourtCalibrationDialog(){}
    static void show(Context c,Bitmap photo,Consumer<CourtCalibration> apply,Runnable skip){
        LinearLayout body=IslandUi.column(c);
        IslandUi.text(body,"固定手機，完整拍到矩形禁區與腳部。\n依序點禁區：①底線左角 → ②底線右角 → ③罰球線側右角 → ④罰球線側左角。左右以面向籃框為準。",15,IslandUi.INK);
        TextView prompt=IslandUi.text(body,"請點 ①底線左角",17,IslandUi.INK);
        CornerView view=new CornerView(c,photo,prompt);body.addView(view,new LinearLayout.LayoutParams(-1,IslandUi.dp(c,310)));
        CheckBox standard=new CheckBox(c);standard.setText("確認是 FIBA 矩形禁區：寬 4.90 公尺、深 5.80 公尺");standard.setTextColor(IslandUi.INK);body.addView(standard);
        IslandUi.text(body,"四點是禁區長方形的地板角落，不是籃框、籃板或罰球線兩端。非此規格的球場請略過定位。轉向、移動或縮放相機後需重新校正。",13,IslandUi.INK);
        AlertDialog dialog=new AlertDialog.Builder(c).setTitle("校正球場出手點").setView(IslandUi.scroll(c,body)).setPositiveButton("套用並開始",null).setNeutralButton("重新點選",null).setNegativeButton("略過定位",(d,w)->skip.run()).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{view.points.clear();view.update();});
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    if(!standard.isChecked())throw new IllegalArgumentException("請先確認球場規格，或略過定位");
                    double[] corners=new double[view.points.size()*2];for(int i=0;i<view.points.size();i++){corners[2*i]=view.points.get(i).x;corners[2*i+1]=view.points.get(i).y;}
                    CourtCalibration calibration=new CourtCalibration(corners);apply.accept(calibration);dialog.dismiss();
                }catch(RuntimeException e){prompt.setText(e.getMessage());}
            });
        });
        dialog.setOnDismissListener(d->photo.recycle());dialog.show();
    }
    private static final class CornerView extends View {
        private final Bitmap photo;private final TextView prompt;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ArrayList<PointF> points=new ArrayList<>();private final RectF image=new RectF();private int dragged=-1;
        CornerView(Context c,Bitmap photo,TextView prompt){super(c);this.photo=photo;this.prompt=prompt;setContentDescription("點選禁區四個地板角落，可拖曳調整");}
        void update(){String[] names={"①底線左角","②底線右角","③罰球線端右角","④罰球線端左角"};prompt.setText(points.size()<4?"請點 "+names[points.size()]:"四點完成，可拖曳調整，再確認球場規格");invalidate();}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);if(photo.isRecycled())return;float scale=Math.min((float)getWidth()/photo.getWidth(),(float)getHeight()/photo.getHeight());float w=photo.getWidth()*scale,h=photo.getHeight()*scale;
            image.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);c.drawColor(Color.rgb(15,35,60));c.drawBitmap(photo,null,image,null);
            paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);
            for(int i=1;i<points.size();i++)c.drawLine(px(points.get(i-1)),py(points.get(i-1)),px(points.get(i)),py(points.get(i)),paint);
            if(points.size()==4)c.drawLine(px(points.get(3)),py(points.get(3)),px(points.get(0)),py(points.get(0)),paint);
            for(int i=0;i<points.size();i++){PointF p=points.get(i);paint.setStyle(Paint.Style.FILL);paint.setColor(IslandUi.ORANGE);c.drawCircle(px(p),py(p),IslandUi.dp(getContext(),12),paint);paint.setColor(IslandUi.INK);paint.setTextSize(IslandUi.dp(getContext(),16));paint.setTextAlign(Paint.Align.CENTER);c.drawText(""+(i+1),px(p),py(p)+IslandUi.dp(getContext(),5),paint);}
        }
        private float px(PointF p){return image.left+p.x*image.width();}private float py(PointF p){return image.top+p.y*image.height();}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(image.width()<=0)return false;
            if(e.getAction()==MotionEvent.ACTION_DOWN){
                dragged=-1;double closest=IslandUi.dp(getContext(),26);for(int i=0;i<points.size();i++){double d=Math.hypot(e.getX()-px(points.get(i)),e.getY()-py(points.get(i)));if(d<closest){closest=d;dragged=i;}}
                if(dragged<0&&points.size()<4&&image.contains(e.getX(),e.getY())){points.add(new PointF((e.getX()-image.left)/image.width(),(e.getY()-image.top)/image.height()));dragged=points.size()-1;}
                getParent().requestDisallowInterceptTouchEvent(true);update();return true;
            }
            if(e.getAction()==MotionEvent.ACTION_MOVE&&dragged>=0){points.set(dragged,new PointF(Math.max(0,Math.min(1,(e.getX()-image.left)/image.width())),Math.max(0,Math.min(1,(e.getY()-image.top)/image.height()))));update();return true;}
            if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_CANCEL){dragged=-1;getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;}return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
