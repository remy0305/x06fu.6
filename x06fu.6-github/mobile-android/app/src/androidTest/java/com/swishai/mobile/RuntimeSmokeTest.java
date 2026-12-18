package com.swishai.mobile;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import android.graphics.*;
import android.content.Context;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.*;

@RunWith(AndroidJUnit4.class)
public class RuntimeSmokeTest {
    @Test public void compareLiveCpuPolicies()throws Exception{
        Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();Bitmap image;
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("fixture.jpg")){image=BitmapFactory.decodeStream(in);}
        StringBuilder report=new StringBuilder();List<AnalysisEngine.Detection> baseline=null;
        try{for(String backend:new String[]{"CPU4","CPU2","CPU4_NOSPIN","CPU2_NOSPIN"}){
            try(Detector d=new Detector(app,backend)){d.resolution=Detector.LIVE_RESOLUTION;d.analyzePose=false;
                var found=d.detect(image,0).detections();if(baseline==null)baseline=found;
                for(var b:baseline)if(b.confidence()>=.5)assertTrue(found.stream().anyMatch(o->o.cls()==b.cls()&&YoloDecoder.iou(o,b)>.95&&Math.abs(o.confidence()-b.confidence())<.02));
                for(int i=0;i<3;i++)d.detect(image,i*.05);long begin=System.nanoTime();for(int i=0;i<12;i++)d.detect(image,i*.05);
                report.append(backend).append(" mean ms=").append((System.nanoTime()-begin)/12e6).append('\n');
            }
        }try(var out=new FileWriter(new File(app.getFilesDir(),"live-cpu-policy.txt"))){out.write(report.toString());}}
        finally{image.recycle();}
    }
    @Test public void compareBallInferenceBackends()throws Exception{
        Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bitmap;try(InputStream input=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("fixture.jpg")){bitmap=BitmapFactory.decodeStream(input);}
        StringBuilder report=new StringBuilder();List<AnalysisEngine.Detection> reference=null;
        try{
            for(String backend:new String[]{"CPU2","CPU4","XNN2","XNN4","NNAPI","NNAPI_FP16"}){
                try(Detector detector=new Detector(app,backend)){
                    detector.resolution=320;detector.analyzePose=false;Detector.Result output=detector.detect(bitmap,0);
                    if(reference==null)reference=output.detections();
                    boolean matching=true;for(AnalysisEngine.Detection d:reference)if(d.confidence()>=.5){boolean found=false;for(AnalysisEngine.Detection other:output.detections())if(other.cls()==d.cls()&&YoloDecoder.iou(other,d)>.95&&Math.abs(other.confidence()-d.confidence())<.02)found=true;matching&=found;}
                    for(int i=0;i<3;i++)detector.detect(bitmap,i*.05);
                    long began=System.nanoTime();for(int i=0;i<12;i++)detector.detect(bitmap,i*.05);
                    report.append(backend).append(" mean ms=").append((System.nanoTime()-began)/12e6).append(" matching=").append(matching).append('\n');
                }catch(Exception error){report.append(backend).append(" unavailable: ").append(error.getMessage()).append('\n');}
            }
            assertNotNull(reference);
            try(java.io.FileWriter file=new java.io.FileWriter(new java.io.File(app.getFilesDir(),"backend-benchmark.txt"))){file.write(report.toString());}
        }finally{bitmap.recycle();}
    }
    @Test public void measureBallInferenceSizes()throws Exception{
        Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bitmap;try(InputStream input=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("fixture.jpg")){bitmap=BitmapFactory.decodeStream(input);}
        try(Detector detector=new Detector(app)){
            detector.analyzePose=false;StringBuilder report=new StringBuilder();
            for(int size:new int[]{320,416,512,640}){
                detector.resolution=size;detector.detect(bitmap,0);long began=System.nanoTime();
                for(int i=0;i<8;i++)detector.detect(bitmap,i*.05);
                report.append(size).append(" mean ms=").append((System.nanoTime()-began)/8e6).append('\n');
            }
            try(java.io.FileWriter file=new java.io.FileWriter(new java.io.File(app.getFilesDir(),"ball-benchmark.txt"))){file.write(report.toString());}
        }finally{bitmap.recycle();}
    }
    @Test public void ballAndPoseCanRunIndependently()throws Exception{
        Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bitmap;try(InputStream input=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("fixture.jpg")){bitmap=BitmapFactory.decodeStream(input);}
        java.util.concurrent.ExecutorService poseWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
        try(Detector detector=new Detector(app)){
            detector.resolution=320;detector.analyzePose=false;
            Detector.Result first=detector.detect(bitmap,0);
            java.util.concurrent.Future<?> pending=poseWorker.submit(()->{
                for(int i=0;i<5;i++){Detector.Result pose=detector.detectPose(bitmap,i*.25,first.detections());assertNotNull(pose.poses());assertFalse(bitmap.isRecycled());}
            });
            for(int i=0;i<15;i++){Detector.Result ball=detector.detect(bitmap,i*.05);assertNotNull(ball);assertFalse(bitmap.isRecycled());}
            pending.get(30,java.util.concurrent.TimeUnit.SECONDS);
        }finally{poseWorker.shutdownNow();bitmap.recycle();}
    }
    @Test public void packagedModelRunsOnAndroid()throws Exception{
        Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bitmap;try(InputStream input=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("fixture.jpg")){bitmap=BitmapFactory.decodeStream(input);}
        assertNotNull(bitmap);
        try(Detector detector=new Detector(app)){
            detector.resolution=640;Detector.Result result=detector.detect(bitmap,0);assertFalse(result.detections().isEmpty());
            assertFalse("MediaPipe must not recycle caller's frame",bitmap.isRecycled());
            for(AnalysisEngine.Detection d:result.detections()){assertTrue(d.cls()>=0&&d.cls()<5);assertTrue(d.x1()>=0&&d.x2()<=bitmap.getWidth());assertTrue(d.y1()>=0&&d.y2()<=bitmap.getHeight());}
            detector.leftHand=true;Detector.Result second=detector.detect(bitmap,.1);assertNotNull(second);
        }finally{bitmap.recycle();}
    }
    @Test public void exporterPreservesSourcePlaybackSpeed()throws Exception{
        Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();File file=new File(app.getCacheDir(),"export-smoke.mp4");
        Bitmap bitmap=Bitmap.createBitmap(320,240,Bitmap.Config.ARGB_8888);new Canvas(bitmap).drawColor(Color.BLUE);
        try(VideoExporter exporter=new VideoExporter(file,320,240,10)){for(int i=0;i<20;i++)exporter.write(bitmap,i*100_000L);}
        MediaMetadataRetriever reader=new MediaMetadataRetriever();try{
            reader.setDataSource(file.getAbsolutePath());long duration=Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));assertTrue("Duration "+duration,duration>=1700&&duration<=2300);assertNotNull(reader.getFrameAtTime(500_000));
        }finally{reader.release();bitmap.recycle();}
    }
    @Test public void overlayUsesFitAndMirrorCoordinates(){
        Matrix mirror=new Matrix();mirror.setScale(-2,2);mirror.postTranslate(640,40);float[] p={100,50};mirror.mapPoints(p);assertEquals(440,p[0],.001);assertEquals(140,p[1],.001);
        Matrix fit=new Matrix();fit.setRectToRect(new RectF(0,0,640,320),new RectF(0,0,320,640),Matrix.ScaleToFit.CENTER);float[] center={320,160};fit.mapPoints(center);assertEquals(160,center[0],.001);assertEquals(320,center[1],.001);
    }
}
