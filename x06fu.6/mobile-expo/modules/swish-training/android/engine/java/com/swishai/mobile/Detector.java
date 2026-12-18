package com.swishai.mobile;

import android.content.Context;
import android.graphics.*;
import ai.onnxruntime.*;
import com.google.mediapipe.tasks.core.BaseOptions;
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
    public synchronized void resetPose(){
        if(pose!=null){pose.close();pose=null;}if(cropPose!=null){cropPose.close();cropPose=null;}lastPoseTime=-1;
        BaseOptions base=BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build();
        PoseLandmarker.PoseLandmarkerOptions options=PoseLandmarker.PoseLandmarkerOptions.builder().setBaseOptions(base)
            .setRunningMode(RunningMode.VIDEO).setNumPoses(3).setMinPoseDetectionConfidence(.5f)
            .setMinPosePresenceConfidence(.5f).setMinTrackingConfidence(.5f).build();
        pose=PoseLandmarker.createFromOptions(context,options);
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
    public String backendName(){return backend;}
    public synchronized void close(){if(pose!=null){pose.close();pose=null;}if(cropPose!=null){cropPose.close();cropPose=null;}if(ncnn!=null){ncnn.close();ncnn=null;}try{if(session!=null)session.close();}catch(Exception ignored){}}
}
