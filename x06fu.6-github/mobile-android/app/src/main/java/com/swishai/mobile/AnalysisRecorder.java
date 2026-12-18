package com.swishai.mobile;

import android.graphics.*;
import android.os.SystemClock;
import java.io.File;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded 8 FPS annotated recording, independent of inference and fixed-size across rotations. */
final class AnalysisRecorder implements AutoCloseable {
    private record VideoFrame(Bitmap bitmap,long timestamp,OverlayView.Frame overlay,boolean paused,boolean skeleton,String player,String progress,int shots,int made) {
        void close(){bitmap.recycle();}
    }
    private final LatestFrameBuffer<VideoFrame> frames=new LatestFrameBuffer<>(VideoFrame::close);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy=new AtomicBoolean();
    private final File file;
    private VideoExporter exporter;
    private Bitmap output;
    private Canvas canvas;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile Exception error;
    private boolean accepting=true;
    private long lastOffer;
    AnalysisRecorder(File file){this.file=file;}
    synchronized void offer(Bitmap bitmap,OverlayView.Frame overlay,boolean paused,boolean skeleton,String player,String progress,int shots,int made){
        long now=SystemClock.elapsedRealtimeNanos()/1000;
        if(!accepting||error!=null||now-lastOffer<125_000)return;lastOffer=now;
        frames.offer(new VideoFrame(bitmap.copy(Bitmap.Config.ARGB_8888,false),now,overlay,paused,skeleton,player,progress,shots,made));schedule();
    }
    private void schedule(){
        if(!busy.compareAndSet(false,true))return;
        worker.execute(()->{
            VideoFrame f=frames.take();
            try{if(f!=null&&error==null)write(f);}catch(Exception e){error=e;}
            finally{if(f!=null)f.close();busy.set(false);synchronized(this){if(accepting&&frames.pending())schedule();}}
        });
    }
    private void write(VideoFrame f)throws Exception{
        if(exporter==null){exporter=new VideoExporter(file,540,720,8);output=Bitmap.createBitmap(540,720,Bitmap.Config.ARGB_8888);canvas=new Canvas(output);}
        Canvas c=canvas;c.drawColor(Color.rgb(12,34,59));c.save();c.scale(.75f,.75f);
        try{
            Matrix map=new Matrix();map.setRectToRect(new RectF(0,0,f.bitmap.getWidth(),f.bitmap.getHeight()),new RectF(0,0,720,720),Matrix.ScaleToFit.CENTER);c.drawBitmap(f.bitmap,map,null);
            Paint p=paint;
            if(!f.paused&&f.overlay!=null&&f.overlay.width()==f.bitmap.getWidth()&&f.overlay.height()==f.bitmap.getHeight())OverlayView.drawGeometry(c,f.overlay,map,f.skeleton,p,1.5f);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextSize(27);
            c.drawText(f.player+(f.paused?" · 暫停中":" · 訓練中"),24,770,p);p.setTextSize(25);c.drawText(TrainingStats.counts(f.shots,f.made),24,815,p);
            p.setTextSize(21);int y=855;for(String line:f.progress.split("\n")){c.drawText(line,24,y,p);y+=29;}
            exporter.write(output,f.timestamp);
        }finally{c.restore();}
    }
    Exception error(){return error;}
    @Override public void close(){
        synchronized(this){if(!accepting)return;accepting=false;}
        Future<?> finish=worker.submit(()->{
            VideoFrame f=frames.take();try{if(f!=null&&error==null)write(f);}catch(Exception e){error=e;}finally{if(f!=null)f.close();}
            try{if(exporter!=null)exporter.close();}catch(RuntimeException e){error=e;}finally{if(output!=null)output.recycle();}
        });
        try{finish.get(30,TimeUnit.SECONDS);}catch(Exception e){error=e;}finally{worker.shutdown();}
        if(error!=null)throw new IllegalStateException("影片錄製未完整完成，成績會保留",error);
    }
}
