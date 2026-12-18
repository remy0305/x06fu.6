package com.swishai.mobile;

import android.content.Context;
import android.graphics.*;
import ai.onnxruntime.*;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.core.Delegate;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import java.nio.*;
import java.util.*;
import java.io.*;
import com.swishai.mobile.AnalysisEngine.*;

public final class Detector implements AutoCloseable {
    public static final int LIVE_RESOLUTION=512;
    private final OrtEnvironment environment=OrtEnvironment.getEnvironment();
    private final OrtSession session; private NcnnRuntime ncnn; private PoseLandmarker pose,cropPose;
    private final String backend;
    private final Context context;
    private long lastPoseTime=-1;
    private int[] inputPixels;
    private FloatBuffer inputBuffer;
    public int resolution=320; public boolean analyzePose=true; public boolean leftHand=false;
    public record Result(List<Detection> detections,Arm arm,List<List<Joint>> poses) {}
    public Detector(Context context)throws Exception{this(context,"CPU4");}
    Detector(Context context,String backend)throws Exception{
        this.context=context.getApplicationContext();
        this.backend=backend;
        if(backend.equals("NCNN_FP16_CPU")){
            session=null;ncnn=new NcnnRuntime(context.getAssets());resolution=NcnnRuntime.SIZE;
            return;
        }
        byte[] bytes;try(InputStream input=context.getAssets().open("basketball.onnx");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] chunk=new byte[65536];int n;while((n=input.read(chunk))!=-1)out.write(chunk,0,n);bytes=out.toByteArray();
        }
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(backend.startsWith("CPU4")?4:2);options.setInterOpNumThreads(1);
            if(backend.endsWith("NOSPIN")){options.addConfigEntry("session.intra_op.allow_spinning","0");options.addConfigEntry("session.inter_op.allow_spinning","0");}
            if(backend.startsWith("XNN")){options.setIntraOpNumThreads(1);options.addConfigEntry("session.intra_op.allow_spinning","0");options.addXnnpack(Map.of("intra_op_num_threads",backend.equals("XNN4")?"4":"2"));}
            if(backend.startsWith("NNAPI")){EnumSet<ai.onnxruntime.providers.NNAPIFlags> flags=EnumSet.of(ai.onnxruntime.providers.NNAPIFlags.CPU_DISABLED);if(backend.endsWith("FP16"))flags.add(ai.onnxruntime.providers.NNAPIFlags.USE_FP16);options.addNnapi(flags);}
            session=environment.createSession(bytes,options);
        }
        try{
            TensorInfo info=(TensorInfo)session.getInputInfo().values().iterator().next().getInfo();
            if(info.type!=OnnxJavaType.FLOAT||info.getShape().length!=4)throw new IOException("YOLO model must be NCHW float32");
            resetPose();
        }catch(Throwable error){close();throw error;}
    }
    /** 1.13: pose on the GPU so the CPU cores stay free for the ball detector. Falls back to CPU. */
    public static volatile boolean preferGpuPose=true;
    public volatile String poseDelegate="CPU";
    public synchronized void resetPose(){
        if(pose!=null){pose.close();pose=null;}if(cropPose!=null){cropPose.close();cropPose=null;}lastPoseTime=-1;
        BaseOptions base=BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build();
        PoseLandmarker.PoseLandmarkerOptions options=PoseLandmarker.PoseLandmarkerOptions.builder().setBaseOptions(base)
            .setRunningMode(RunningMode.VIDEO).setNumPoses(3).setMinPoseDetectionConfidence(.5f)
            .setMinPosePresenceConfidence(.5f).setMinTrackingConfidence(.5f).build();
        pose=null;
        if(preferGpuPose)try{
            BaseOptions gpu=BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").setDelegate(Delegate.GPU).build();
            pose=PoseLandmarker.createFromOptions(context,PoseLandmarker.PoseLandmarkerOptions.builder().setBaseOptions(gpu)
                .setRunningMode(RunningMode.VIDEO).setNumPoses(3).setMinPoseDetectionConfidence(.5f)
                .setMinPosePresenceConfidence(.5f).setMinTrackingConfidence(.5f).build());
            poseDelegate="GPU";
        }catch(Throwable error){pose=null;poseDelegate="CPU（GPU 失敗："+error.getClass().getSimpleName()+"）";}
        if(pose==null){pose=PoseLandmarker.createFromOptions(context,options);if(!preferGpuPose)poseDelegate="CPU";}
        cropPose=PoseLandmarker.createFromOptions(context,PoseLandmarker.PoseLandmarkerOptions.builder().setBaseOptions(base)
            .setRunningMode(RunningMode.IMAGE).setNumPoses(1).setMinPoseDetectionConfidence(.5f).setMinPosePresenceConfidence(.5f).build());
    }
    public Result detect(Bitmap image,double seconds)throws Exception{
        if(isNcnn()&&resolution!=NcnnRuntime.SIZE)throw new IllegalArgumentException("NCNN 模型輸入固定為 416");
        int size=resolution,w=image.getWidth(),h=image.getHeight();float scale=Math.min((float)size/w,(float)size/h);
        int nw=Math.round(w*scale),nh=Math.round(h*scale),left=(size-nw)/2,top=(size-nh)/2;
        Bitmap input=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(input);canvas.drawColor(Color.rgb(114,114,114));
        Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);canvas.drawBitmap(image,null,new Rect(left,top,left+nw,top+nh),paint);
        if(inputPixels==null||inputPixels.length!=size*size){inputPixels=new int[size*size];inputBuffer=ByteBuffer.allocateDirect(size*size*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();}
        int[] pixels=inputPixels;input.getPixels(pixels,0,size,0,0,size,size);input.recycle();
        FloatBuffer buffer=inputBuffer;buffer.clear();
        for(int channel=0;channel<3;channel++)for(int pixel:pixels)buffer.put(((pixel>>(16-channel*8))&255)/255f);buffer.rewind();
        List<Detection> detections;
        if(ncnn!=null)detections=YoloDecoder.decode(ncnn.infer(buffer),w,h,size);
        else try(OnnxTensor tensor=OnnxTensor.createTensor(environment,buffer,new long[]{1,3,size,size});
            OrtSession.Result output=session.run(Collections.singletonMap(session.getInputNames().iterator().next(),tensor))){
            float[][][] values=(float[][][])output.get(0).getValue();detections=YoloDecoder.decode(values[0],w,h,size);
        }
        return analyzePose?detectPose(image,seconds,detections):new Result(detections,null,List.of());
    }
    public Result detectRegion(Bitmap image,double seconds,HoopFocus.Region region)throws Exception{
        if(region==null)return detect(image,seconds);
        if(analyzePose)throw new IllegalStateException("Hoop focus requires independent full-frame pose inference");
        Bitmap crop=Bitmap.createBitmap(image,region.left(),region.top(),region.width(),region.height());
        try{
            Result local=detect(crop,seconds);List<Detection> restored=new ArrayList<>();
            for(Detection d:local.detections())restored.add(region.restore(d));
            return new Result(List.copyOf(restored),null,List.of());
        }finally{if(crop!=image&&!crop.isRecycled())crop.recycle();}
    }
    public synchronized Result detectPose(Bitmap image,double seconds,List<Detection> detections){
        if(pose==null)resetPose();
        int w=image.getWidth(),h=image.getHeight();
        Arm arm=null;List<List<Joint>> poses=new ArrayList<>();
        {
            lastPoseTime=Math.max(lastPoseTime+1,Math.round(seconds*1000));
            // MPImage owns its bitmap and may recycle it when closed; keep caller's frame alive.
            Bitmap poseInput=image.copy(Bitmap.Config.ARGB_8888,false);
            try(var mpImage=new BitmapImageBuilder(poseInput).build()){
                PoseLandmarkerResult result=pose.detectForVideo(mpImage,lastPoseTime);
                for(List<NormalizedLandmark> landmarks:result.landmarks()){
                    List<Joint> joints=new ArrayList<>();for(NormalizedLandmark point:landmarks)joints.add(joint(point,w,h));poses.add(List.copyOf(joints));
                }
                arm=PoseSelection.select(poses,detections);
            }finally{if(!poseInput.isRecycled())poseInput.recycle();}
            if(arm==null&&poses.isEmpty()){
                List<Detection> shooters=new ArrayList<>(),players=new ArrayList<>();for(Detection d:detections){if(d.cls()==4&&d.confidence()>=.25)shooters.add(d);if(d.cls()==2&&d.confidence()>=.5)players.add(d);}
                List<Detection> candidates=shooters.isEmpty()?players:shooters;
                if(candidates.size()==1||!shooters.isEmpty()&&candidates.size()>1&&candidates.get(0).confidence()-candidates.get(1).confidence()>.15){
                    Detection d=candidates.get(0);int x1=Math.max(0,(int)(d.x1()-.15*d.width())),y1=Math.max(0,(int)(d.y1()-.1*d.height()));
                    int x2=Math.min(w,(int)(d.x2()+.15*d.width())),y2=Math.min(h,(int)(d.y2()+.1*d.height()));
                    if(x2-x1>=20&&y2-y1>=20){Bitmap crop=Bitmap.createBitmap(image,x1,y1,x2-x1,y2-y1);
                        Bitmap cropInput=crop.copy(Bitmap.Config.ARGB_8888,false);
                        try(var mpImage=new BitmapImageBuilder(cropInput).build()){
                            PoseLandmarkerResult result=cropPose.detect(mpImage);
                            if(!result.landmarks().isEmpty()){List<NormalizedLandmark> points=result.landmarks().get(0);
                                List<Joint> fullPose=new ArrayList<>();
                                for(NormalizedLandmark point:points){Joint p=joint(point,crop.getWidth(),crop.getHeight());fullPose.add(new Joint(p.x()+x1,p.y()+y1,p.confidence()));}
                                // Reuse full pose for automatic shooting-side selection and skeleton display.
                                poses= new ArrayList<>(List.of(List.copyOf(fullPose)));arm=PoseSelection.select(poses,detections);
                            }
                        }finally{if(!cropInput.isRecycled())cropInput.recycle();if(crop!=image&&!crop.isRecycled())crop.recycle();}
                    }
                }
            }
        }
        return new Result(detections,arm,List.copyOf(poses));
    }
    private Joint joint(NormalizedLandmark p,int w,int h){float confidence=Math.min(p.visibility().orElse(0f),p.presence().orElse(0f));if(!Float.isFinite(p.x())||!Float.isFinite(p.y())||!Float.isFinite(confidence))confidence=0;return new Joint(p.x()*w,p.y()*h,confidence);}
    public boolean isNcnn(){return backend.equals("NCNN_FP16_CPU");}

    // ---- 1.8: two inference lanes (CPU + optional Vulkan GPU) working on different frames ----
    private NcnnRuntime gpuLane;
    private final int[][] lanePixels=new int[2][];
    private final FloatBuffer[] laneInput=new FloatBuffer[2];
    public volatile String laneReport="僅 CPU";
    public boolean hasGpuLane(){return gpuLane!=null;}
    /** Lane 0 = CPU, lane 1 = GPU. Each lane owns its buffers, so the two may run at the same time. */
    public List<Detection> detectLane(int lane,Bitmap image,HoopFocus.Region region){
        NcnnRuntime runtime=lane==1&&gpuLane!=null?gpuLane:ncnn;
        if(runtime==null)throw new IllegalStateException("NCNN lane unavailable");
        Bitmap crop=region==null?image:Bitmap.createBitmap(image,region.left(),region.top(),region.width(),region.height());
        try{
            float[][] out=inferLane(runtime,lane,crop);
            List<Detection> local=YoloDecoder.decode(out,crop.getWidth(),crop.getHeight(),NcnnRuntime.SIZE);
            if(region==null)return local;
            List<Detection> restored=new ArrayList<>();for(Detection d:local)restored.add(region.restore(d));return List.copyOf(restored);
        }finally{if(crop!=image&&!crop.isRecycled())crop.recycle();}
    }
    private float[][] inferLane(NcnnRuntime runtime,int lane,Bitmap image){
        int size=NcnnRuntime.SIZE,w=image.getWidth(),h=image.getHeight();float scale=Math.min((float)size/w,(float)size/h);
        int nw=Math.round(w*scale),nh=Math.round(h*scale),left=(size-nw)/2,top=(size-nh)/2;
        Bitmap input=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(input);canvas.drawColor(Color.rgb(114,114,114));
        canvas.drawBitmap(image,null,new Rect(left,top,left+nw,top+nh),new Paint(Paint.FILTER_BITMAP_FLAG));
        if(lanePixels[lane]==null){lanePixels[lane]=new int[size*size];laneInput[lane]=ByteBuffer.allocateDirect(size*size*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();}
        int[] pixels=lanePixels[lane];input.getPixels(pixels,0,size,0,0,size,size);input.recycle();
        FloatBuffer buffer=laneInput[lane];buffer.clear();
        for(int channel=0;channel<3;channel++)for(int pixel:pixels)buffer.put(((pixel>>(16-channel*8))&255)/255f);buffer.rewind();
        return runtime.infer(buffer);
    }
    /**
     * Try a Vulkan lane on this phone. Kept only if it gives the same answer as the CPU (confidence
     * difference below 0.08 on a court image) and is no slower than 2.5x the CPU, so on a phone
     * without a usable GPU the app quietly stays on the proven CPU path.
     */
    public synchronized void tryGpuLane(){
        if(ncnn==null||gpuLane!=null)return;
        NcnnRuntime candidate=null;Bitmap probe=null;
        try{
            probe=BitmapFactory.decodeResource(context.getResources(),R.drawable.island_court);
            if(probe==null){probe=Bitmap.createBitmap(640,480,Bitmap.Config.ARGB_8888);new Canvas(probe).drawColor(Color.rgb(47,109,176));}
            candidate=new NcnnRuntime(context.getAssets(),true);
            for(int i=0;i<3;i++)inferLane(candidate,1,probe); // Vulkan builds its pipelines on first use
            float[][] cpu=copy(inferLane(ncnn,0,probe)),gpu=copy(inferLane(candidate,1,probe));
            double diff=0;for(int c=4;c<9;c++)for(int i=0;i<NcnnRuntime.CANDIDATES;i++)diff=Math.max(diff,Math.abs(cpu[c][i]-gpu[c][i]));
            long t0=System.nanoTime();for(int i=0;i<5;i++)inferLane(ncnn,0,probe);double cpuMs=(System.nanoTime()-t0)/5e6;
            t0=System.nanoTime();for(int i=0;i<5;i++)inferLane(candidate,1,probe);double gpuMs=(System.nanoTime()-t0)/5e6;
            String measured=String.format(Locale.US,"CPU %.0f ms、GPU %.0f ms、差異 %.3f",cpuMs,gpuMs,diff);
            if(diff<.08&&gpuMs<=2.5*cpuMs){gpuLane=candidate;candidate=null;laneReport="CPU＋GPU 雙線（"+measured+"）";}
            else laneReport="僅 CPU（GPU 未採用："+measured+"）";
        }catch(Throwable error){laneReport="僅 CPU（此手機無可用 GPU："+error.getClass().getSimpleName()+"）";}
        finally{if(candidate!=null)candidate.close();if(probe!=null&&!probe.isRecycled())probe.recycle();}
    }
    private static float[][] copy(float[][] a){float[][] b=new float[a.length][];for(int i=0;i<a.length;i++)b[i]=a[i].clone();return b;}
    public String backendName(){return backend;}
    public synchronized void close(){if(pose!=null){pose.close();pose=null;}if(cropPose!=null){cropPose.close();cropPose=null;}if(ncnn!=null){ncnn.close();ncnn=null;}if(gpuLane!=null){gpuLane.close();gpuLane=null;}try{if(session!=null)session.close();}catch(Exception ignored){}}
}
