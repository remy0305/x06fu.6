package com.swishai.mobile;

import android.content.Context;
import android.util.Log;
import org.json.*;
import java.io.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Numeric frame evidence only; bounded asynchronous IO never blocks inference. */
public final class ShotTraceLog {
    private final File file;
    private final AtomicInteger dropped=new AtomicInteger();
    private final ThreadPoolExecutor writer=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(256),r->new Thread(r,"shot-trace-writer"),new ThreadPoolExecutor.AbortPolicy());
    private final String session=Long.toString(System.currentTimeMillis());
    private final String version;
    public ShotTraceLog(Context context){file=new File(context.getFilesDir(),"shot-trace.jsonl");String name;
        try{name=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException error){name="unknown";}
        version=name==null?"unknown":name;
    }
    private static Object point(AnalysisEngine.Point p)throws JSONException{
        return p==null?JSONObject.NULL:new JSONArray().put(p.t()).put(p.x()).put(p.y());
    }
    public void frame(AnalysisEngine e,List<AnalysisEngine.Detection> detections,double t,int token,int binding,int w,int h,double fps,double cameraFps,double latency){
        frame(e,detections,t,token,binding,w,h,fps,cameraFps,latency,null);
    }
    public void frame(AnalysisEngine e,List<AnalysisEngine.Detection> detections,double t,int token,int binding,int w,int h,double fps,double cameraFps,double latency,HoopFocus.Region focus){
        frame(e,detections,t,token,binding,w,h,fps,cameraFps,latency,focus,Detector.LIVE_RESOLUTION);
    }
    public void frame(AnalysisEngine e,List<AnalysisEngine.Detection> detections,double t,int token,int binding,int w,int h,double fps,double cameraFps,double latency,HoopFocus.Region focus,int inputSize){
        frame(e,detections,t,token,binding,w,h,fps,cameraFps,latency,focus,inputSize,"CPU4",false,false);
    }
    public void frame(AnalysisEngine e,List<AnalysisEngine.Detection> detections,double t,int token,int binding,int w,int h,double fps,double cameraFps,double latency,HoopFocus.Region focus,int inputSize,String backend,boolean skeleton,boolean angles){
        try{
            JSONObject row=new JSONObject().put("wall_ms",System.currentTimeMillis()).put("session",session)
                .put("app_version",version).put("model_input_size",inputSize)
                .put("backend",backend).put("skeleton_enabled",skeleton).put("angles_enabled",angles)
                .put("source_seconds",t).put("analysis_token",token).put("camera_binding",binding)
                .put("width",w).put("height",h).put("fps",fps).put("camera_fps",cameraFps).put("latency_ms",latency)
                .put("arc_reason",e.arcReason).put("state",e.state).put("shots",e.shots.size()).put("made",e.made);
            JSONArray boxes=new JSONArray(),trail=new JSONArray();
            row.put("inference_mode",focus==null?"FULL":"HOOP_FOCUS");
            if(focus!=null)row.put("inference_region",new JSONArray().put(focus.left()).put(focus.top()).put(focus.right()).put(focus.bottom()));
            for(AnalysisEngine.Detection d:detections)boxes.put(new JSONArray().put(d.cls()).put(d.confidence()).put(d.x1()).put(d.y1()).put(d.x2()).put(d.y2()));
            for(AnalysisEngine.Point p:e.trail)trail.put(point(p));
            if(e.trackedBall!=null)row.put("tracked_ball",new JSONArray().put(e.trackedBall.confidence()).put(e.trackedBall.x()).put(e.trackedBall.y()));
            ShotDebug s=e.debug;
            row.put("detections",boxes).put("trajectory",trail).put("hoop_ball",point(s.ball)).put("previous_hoop_ball",point(s.previous))
                .put("hoop_state",s.state).put("hoop_result",s.result).put("hoop_reason",s.reason)
                .put("ball_detected",s.ballDetected).put("basket_detected",s.basketDetected).put("downward",s.down)
                .put("inside_x",s.inside).put("entry",s.entry).put("center",s.center).put("exit",s.exit);
            if(s.hoop!=null)row.put("tracked_hoop",new JSONArray().put(s.hoop.x1()).put(s.hoop.y1()).put(s.hoop.x2()).put(s.hoop.y2())).put("tracked_hoop_confidence",s.hoop.confidence()).put("entry_line_y",ShotDebug.entryLine(s.hoop)).put("center_line_y",s.hoop.y1()+.5*s.hoop.height()).put("exit_line_y",ShotDebug.exitLine(s.hoop));
            if(!e.shots.isEmpty()){AnalysisEngine.Shot shot=e.shots.get(e.shots.size()-1);row.put("shot_id",shot.id).put("shot_source",shot.source).put("shot_outcome",shot.outcome);}
            row.put("log_dropped_frames",dropped.getAndSet(0));
            String line=row.toString();
            try{writer.execute(()->append(line));}catch(RejectedExecutionException busy){dropped.incrementAndGet();}
        }catch(JSONException error){Log.e("SwishAI","Cannot serialize shot evidence",error);}
    }
    private void append(String line){
        try{
            if(file.length()>16*1024*1024){
                File old=new File(file.getParentFile(),"shot-trace.previous.jsonl");
                if(old.exists()&&!old.delete())throw new IOException("Cannot rotate previous trace");
                if(!file.renameTo(old))throw new IOException("Cannot rotate trace");
            }
            try(Writer out=new BufferedWriter(new FileWriter(file,true))){out.write(line);out.write('\n');}
        }catch(IOException error){Log.e("SwishAI","Cannot write shot evidence",error);}
    }
    public void close(){writer.shutdown();}
}
