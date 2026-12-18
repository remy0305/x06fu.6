package com.swishai.mobile;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;
import com.swishai.mobile.AnalysisEngine.Point;

/** Only geometry on preview. Statistics and angles live outside the camera image. */
public final class OverlayView extends View {
    public java.util.function.Consumer<Frame> onPresented;
    public long receivedNanos;
    private Frame lastPresented;
    public volatile boolean skeleton=true;
    public Frame frame;
    public Matrix geometry=new Matrix();
    public java.util.function.Consumer<Throwable> onFailure;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int[][] CONNECTIONS={{0,1},{1,2},{2,3},{3,7},{0,4},{4,5},{5,6},{6,8},{9,10},
        {11,12},{11,13},{13,15},{15,17},{15,19},{15,21},{17,19},{12,14},{14,16},{16,18},{16,20},{16,22},{18,20},
        {11,23},{12,24},{23,24},{23,25},{25,27},{27,29},{29,31},{27,31},{24,26},{26,28},{28,30},{30,32},{28,32}};
    public record Frame(int width,int height,List<Detection> detections,List<Point> points,List<List<Joint>> poses,
        String angleText,int shots,int made,String state,double latency,double fps,Detection hoop,String diagnostic) {}
    public OverlayView(Context context){super(context);setWillNotDraw(false);}
    public void clear(){frame=null;invalidate();}
    public static Frame snapshot(AnalysisEngine engine,Detector.Result result,int w,int h,double ms,double fps,double t){
        List<Point> points=engine.trail.isEmpty()?List.copyOf(engine.debug.path):List.copyOf(engine.trail);
        // Expire every visible trail using source time, even while the ball is occluded.
        List<Point> recent=new ArrayList<>();for(Point p:points)if(t-p.t()<=1.2)recent.add(p);
        return new Frame(w,h,display(engine,result),List.copyOf(recent),smooth(result.poses(),w,h),LiveReadout.angles(engine),
            engine.shots.size(),engine.made,LiveReadout.state(engine),ms,fps,engine.debug.hoop,engine.arcReason);
    }
    /**
     * 1.12.1 畫面穩定：只畫判斷引擎真正在追的那顆球（加上信心很高的其他球）與籃框，
     * 不畫被遮罩／靜止過濾拿掉的假球，也不畫一閃即逝的低信心框（以前 0.05 以上全畫，看起來球在亂飄）。
     */
    static List<Detection> display(AnalysisEngine engine,Detector.Result result){
        List<Detection> out=new ArrayList<>();Detection tracked=engine.trackedBall;
        List<Detection> source=engine.filtered.isEmpty()?result.detections():engine.filtered;
        for(Detection d:source){
            if(d.cls()==3&&d.confidence()>=.5)out.add(d);
            else if(d.cls()==0&&(d==tracked||d.equals(tracked)||d.confidence()>=.45))out.add(d);
        }
        if(tracked!=null&&!out.contains(tracked))out.add(tracked);
        return List.copyOf(out);
    }
    /** 骨架平滑：同一個人的關節和上一張畫面做加權平均，跳動太大（換人）就重來。只影響畫面，不影響判斷。 */
    private static List<List<Joint>> lastPoses=List.of();
    static synchronized List<List<Joint>> smooth(List<List<Joint>> poses,int w,int h){
        if(poses==null||poses.isEmpty()){lastPoses=List.of();return List.of();}
        float limit=.08f*(float)Math.hypot(w,h);List<List<Joint>> out=new ArrayList<>();
        for(int i=0;i<poses.size();i++){
            List<Joint> now=poses.get(i),before=i<lastPoses.size()?lastPoses.get(i):null;
            if(before==null||before.size()!=now.size()||now.size()<13
                ||Math.hypot(now.get(0).x()-before.get(0).x(),now.get(0).y()-before.get(0).y())>limit){out.add(now);continue;}
            List<Joint> blended=new ArrayList<>(now.size());
            for(int k=0;k<now.size();k++){Joint a=now.get(k),b=before.get(k);
                blended.add(a.confidence()<.6||b.confidence()<.6?a:new Joint(.55f*a.x()+.45f*b.x(),.55f*a.y()+.45f*b.y(),a.confidence()));}
            out.add(List.copyOf(blended));
        }
        lastPoses=List.copyOf(out);return lastPoses;
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);Frame current=frame;if(current==null)return;
        try{drawGeometry(canvas,current,geometry,skeleton,paint,getResources().getDisplayMetrics().density);if(current!=lastPresented){lastPresented=current;if(onPresented!=null)onPresented.accept(current);}}
        catch(RuntimeException error){frame=null;if(onFailure!=null)onFailure.accept(error);}
    }
    public static void drawGeometry(Canvas canvas,Frame frame,Matrix mapping,boolean skeleton,Paint p,float density){
        p.setStrokeWidth(2*density);p.setTextSize(12*density);
        for(Detection d:frame.detections){
            if(d.cls()!=0&&d.cls()!=3||d.confidence()<(d.cls()==0?.05:.5))continue;
            RectF box=new RectF(d.x1(),d.y1(),d.x2(),d.y2());mapping.mapRect(box);
            p.setColor(d.cls()==0?Color.YELLOW:Color.CYAN);p.setStyle(Paint.Style.STROKE);canvas.drawRect(box,p);
            float[] center={d.x(),d.y()};mapping.mapPoints(center);p.setStyle(Paint.Style.FILL);canvas.drawCircle(center[0],center[1],3*density,p);
            String label=(d.cls()==0?"球":"籃框")+String.format(Locale.TAIWAN," %.2f",d.confidence());
            canvas.drawText(label,Math.max(2*density,box.left),Math.max(14*density,box.top-3*density),p);
        }
        p.setColor(Color.YELLOW);p.setStyle(Paint.Style.STROKE);
        for(int i=1;i<frame.points.size();i++){
            Point a=frame.points.get(i-1),b=frame.points.get(i);float[] line={a.x(),a.y(),b.x(),b.y()};mapping.mapPoints(line);canvas.drawLine(line[0],line[1],line[2],line[3],p);
        }
        if(frame.hoop!=null){
            Detection hoop=frame.hoop;float left=hoop.x()-ShotDebug.ZONE_HALF_WIDTH*hoop.width(),right=hoop.x()+ShotDebug.ZONE_HALF_WIDTH*hoop.width();
            float[] levels={ShotDebug.entryLine(hoop),hoop.y1()+.5f*hoop.height(),ShotDebug.exitLine(hoop)};
            RectF zone=new RectF(left,levels[0],right,levels[2]);mapping.mapRect(zone);p.setColor(Color.rgb(80,230,130));canvas.drawRect(zone,p);
            for(float level:levels){float[] line={left,level,right,level};mapping.mapPoints(line);canvas.drawLine(line[0],line[1],line[2],line[3],p);}
        }
        if(skeleton){
            p.setColor(Color.rgb(110,200,255));p.setStrokeWidth(2*density);
            for(List<Joint> pose:frame.poses){
                for(int[] edge:CONNECTIONS){
                    if(edge[0]>=pose.size()||edge[1]>=pose.size())continue;
                    Joint a=pose.get(edge[0]),b=pose.get(edge[1]);if(a.confidence()<.6||b.confidence()<.6)continue;
                    float[] line={a.x(),a.y(),b.x(),b.y()};mapping.mapPoints(line);canvas.drawLine(line[0],line[1],line[2],line[3],p);
                }
                p.setStyle(Paint.Style.FILL);
                for(Joint joint:pose){if(joint.confidence()<.6)continue;float[] point={joint.x(),joint.y()};mapping.mapPoints(point);canvas.drawCircle(point[0],point[1],2.5f*density,p);}
                p.setStyle(Paint.Style.STROKE);
            }
        }
    }
}
