package com.swishai.mobile;

import android.content.res.AssetManager;
import android.graphics.*;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import ai.onnxruntime.*;
import ai.onnxruntime.providers.NNAPIFlags;
import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.gpu.GpuDelegate;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;
import com.swishai.mobile.AnalysisEngine.Detection;

/** Isolated test APK only. Production weights, decoder, and scoring engine are unchanged. */
@RunWith(AndroidJUnit4.class)
public class ModelFormatBenchmarkTest {
    private static final int SIZE=416,N=3549;
    private static native long ncnnCreate(AssetManager assets,boolean gpu,boolean fp16);
    private static native float[] ncnnForward(long handle,FloatBuffer input);
    private static native void ncnnClose(long handle);
    private interface Backend extends AutoCloseable {
        float[][] infer(Input input)throws Exception;
        String description();
        void close()throws Exception;
    }
    private static byte[] bytes(AssetManager assets,String name)throws IOException{
        try(InputStream in=assets.open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] chunk=new byte[65536];int n;while((n=in.read(chunk))!=-1)out.write(chunk,0,n);return out.toByteArray();
        }
    }
    private static final class Input implements AutoCloseable {
        final Bitmap padded=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
        final Canvas canvas=new Canvas(padded);final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        final int[] pixels=new int[SIZE*SIZE];
        final FloatBuffer chw=ByteBuffer.allocateDirect(SIZE*SIZE*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        final FloatBuffer hwc=ByteBuffer.allocateDirect(SIZE*SIZE*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        void prepare(Bitmap image){int w=image.getWidth(),h=image.getHeight();float s=Math.min((float)SIZE/w,(float)SIZE/h);int nw=Math.round(w*s),nh=Math.round(h*s),x=(SIZE-nw)/2,y=(SIZE-nh)/2;
            canvas.drawColor(Color.rgb(114,114,114));canvas.drawBitmap(image,null,new Rect(x,y,x+nw,y+nh),paint);padded.getPixels(pixels,0,SIZE,0,0,SIZE,SIZE);
            chw.clear();for(int channel=0;channel<3;channel++)for(int pixel:pixels)chw.put(((pixel>>(16-channel*8))&255)/255f);chw.rewind();
            hwc.clear();for(int pixel:pixels){hwc.put(((pixel>>16)&255)/255f);hwc.put(((pixel>>8)&255)/255f);hwc.put((pixel&255)/255f);}hwc.rewind();
        }
        public void close(){padded.recycle();}
    }
    private Backend backend(String name,AssetManager testAssets)throws Exception{
        if(name.startsWith("ONNX_")&&!name.equals("ONNX_CPU4"))return new Backend(){
            final boolean int8=name.contains("INT8"),nnapi=name.contains("NNAPI");
            final OrtEnvironment env=OrtEnvironment.getEnvironment();final OrtSession session=create();
            OrtSession create()throws Exception{try(var options=new OrtSession.SessionOptions()){
                options.setIntraOpNumThreads(nnapi?2:4);options.setInterOpNumThreads(1);
                if(nnapi){EnumSet<NNAPIFlags> flags=EnumSet.noneOf(NNAPIFlags.class);if(!int8)flags.add(NNAPIFlags.USE_FP16);if(name.contains("NOCPU"))flags.add(NNAPIFlags.CPU_DISABLED);options.addNnapi(flags);}
                byte[] model=int8?bytes(InstrumentationRegistry.getInstrumentation().getContext().getAssets(),"format-ab/basketball-int8.onnx"):bytes(InstrumentationRegistry.getInstrumentation().getTargetContext().getAssets(),"basketball.onnx");
                return env.createSession(model,options);
            }}
            public float[][] infer(Input input)throws Exception{try(var tensor=OnnxTensor.createTensor(env,input.chw,new long[]{1,3,SIZE,SIZE});var output=session.run(Map.of(session.getInputNames().iterator().next(),tensor))){float[][][] o=(float[][][])output.get(0).getValue();return o[0];}}
            public String description(){return "ONNX Runtime "+(int8?"INT8 QDQ":"FP32")+(nnapi?" NNAPI"+(name.contains("NOCPU")?" cpu-disabled":""):" CPU4");}
            public void close()throws Exception{session.close();}
        };
        if(name.equals("ONNX_CPU4"))return new Backend(){
            final OrtEnvironment env=OrtEnvironment.getEnvironment();final OrtSession session=create();
            OrtSession create()throws Exception{try(var options=new OrtSession.SessionOptions()){
                options.setIntraOpNumThreads(4);options.setInterOpNumThreads(1);
                return env.createSession(bytes(InstrumentationRegistry.getInstrumentation().getTargetContext().getAssets(),"basketball.onnx"),options);
            }}
            public float[][] infer(Input input)throws Exception{try(var tensor=OnnxTensor.createTensor(env,input.chw,new long[]{1,3,SIZE,SIZE});var output=session.run(Map.of(session.getInputNames().iterator().next(),tensor))){return ((float[][][])output.get(0).getValue())[0];}}
            public String description(){return "ONNX Runtime 1.20.0 CPU4; existing production asset";}
            public void close()throws Exception{session.close();}
        };
        if(name.startsWith("LITERT"))return new Backend(){
            final GpuDelegate delegate=name.contains("GPU")?new GpuDelegate(new GpuDelegate.Options().setPrecisionLossAllowed(false).setInferencePreference(1)):null;
            final Interpreter interpreter=create();final boolean planar=interpreter.getInputTensor(0).shape()[1]==3;
            final int[] shape=interpreter.getOutputTensor(0).shape();final boolean channelsFirst=shape[1]==9;
            final float[][][] output=new float[1][shape[1]][shape[2]];final float[][] decoded=new float[9][N];
            Interpreter create()throws Exception{byte[] model=bytes(testAssets,"format-ab/basketball-fp32.tflite");ByteBuffer buffer=ByteBuffer.allocateDirect(model.length).order(ByteOrder.nativeOrder());buffer.put(model).rewind();
                Interpreter.Options options=new Interpreter.Options().setNumThreads(4).setUseXNNPACK(delegate==null);if(delegate!=null)options.addDelegate(delegate);
                Interpreter i=new Interpreter(buffer,options);i.allocateTensors();return i;
            }
            public float[][] infer(Input input){interpreter.run(planar?input.chw:input.hwc,output);
                for(int c=0;c<9;c++)for(int j=0;j<N;j++)decoded[c][j]=channelsFirst?output[0][c][j]:output[0][j][c];return decoded;
            }
            public String description(){return "LiteRT 1.4.1 FP32 "+(delegate==null?"CPU/XNNPACK4":"GPU delegate precision-loss=false")+" input="+Arrays.toString(interpreter.getInputTensor(0).shape())+" output="+Arrays.toString(shape)+" coordinate scale=1 (pixel coordinates verified)";}
            public void close(){interpreter.close();if(delegate!=null)delegate.close();}
        };
        if(name.startsWith("NCNN")){
            System.loadLibrary("c++_shared");System.loadLibrary("ncnn");System.loadLibrary("format_ab");
            return new Backend(){final long session=ncnnCreate(testAssets,name.contains("VULKAN"),name.contains("FP16"));final float[][] output=new float[9][N];
                public float[][] infer(Input input){float[] flat=ncnnForward(session,input.chw);for(int c=0;c<9;c++)System.arraycopy(flat,c*N,output[c],0,N);return output;}
                public String description(){return "NCNN 20260526 "+(name.contains("VULKAN")?"Vulkan":"CPU4")+(name.contains("FP16")?" FP16":" FP32")+" storage/packing/arithmetic; same FP32 exported weights";}
                public void close(){ncnnClose(session);}
            };
        }
        throw new IllegalArgumentException(name);
    }
    private Bitmap frame(AssetManager assets,String name)throws IOException{try(InputStream in=assets.open("format-ab/"+name)){Bitmap b=BitmapFactory.decodeStream(in);if(b==null)throw new IOException(name);return b;}}
    private static JSONArray boxes(List<Detection> detections)throws JSONException{JSONArray result=new JSONArray();for(var d:detections)result.put(new JSONArray().put(d.cls()).put(d.confidence()).put(d.x1()).put(d.y1()).put(d.x2()).put(d.y2()));return result;}
    private static double percentile(List<Double> values,double p){ArrayList<Double> sorted=new ArrayList<>(values);Collections.sort(sorted);return sorted.get(Math.min(sorted.size()-1,(int)Math.floor(p*(sorted.size()-1))));}

    @Test public void compareSameWeightsVideoAnd416WithoutPose()throws Exception{
        var instrumentation=InstrumentationRegistry.getInstrumentation();var assets=instrumentation.getContext().getAssets();var target=instrumentation.getTargetContext();
        List<String> names=new ArrayList<>();List<Double> times=new ArrayList<>();
        try(var reader=new BufferedReader(new InputStreamReader(assets.open("format-ab/frames.tsv"),StandardCharsets.UTF_8))){String line;while((line=reader.readLine())!=null){String[] p=line.split("\t");times.add(Double.parseDouble(p[0]));names.add(p[1]);}}
        assertEquals(503,names.size());List<List<Detection>> golden=new ArrayList<>(Collections.nCopies(names.size(),null));
        File resultFile=new File(target.getFilesDir(),"model-format-ab.jsonl"),traceFile=new File(target.getFilesDir(),"model-format-ab-frames.jsonl");
        try(var results=new PrintWriter(new OutputStreamWriter(new FileOutputStream(resultFile),StandardCharsets.UTF_8));var trace=new PrintWriter(new OutputStreamWriter(new FileOutputStream(traceFile),StandardCharsets.UTF_8));Input input=new Input()){
            String requested=InstrumentationRegistry.getArguments().getString("backends","ONNX_CPU4,LITERT_CPU4,NCNN_CPU4,LITERT_GPU,NCNN_VULKAN");
            List<String> order=new ArrayList<>(Arrays.asList(requested.split(",")));
            // Matched forward/reverse passes mitigate order/thermal bias; never run backends concurrently.
            for(int pass=0;pass<2;pass++){
                if(pass==1)Collections.reverse(order);
                for(String name:order){
                    try(Backend backend=backend(name,assets)){
                        for(int i=0;i<8;i++){Bitmap b=frame(assets,names.get(i));try{input.prepare(b);backend.infer(input);}finally{b.recycle();}}
                        for(String mode:List.of("all_frames","latest_only")){
                            AnalysisEngine engine=new AnalysisEngine();List<Double> latency=new ArrayList<>();int count=0,missing=0,eligible=0,ballFrames=0,extra=0,previous=-1;
                            double duration=names.size()/30.;long began=SystemClock.elapsedRealtimeNanos();
                            for(int cursor=0;cursor<names.size();cursor++){
                                int index=cursor;
                                if(mode.equals("latest_only")){
                                    double elapsed=(SystemClock.elapsedRealtimeNanos()-began)/1e9;if(elapsed>=duration)break;
                                    index=Math.max(previous+1,(int)(elapsed*30));if(index>=names.size())break;
                                    double wait=times.get(index)-elapsed;if(wait>0)Thread.sleep(Math.max(1,(long)(wait*1000)));
                                }
                                long frameBegan=SystemClock.elapsedRealtimeNanos();Bitmap image=frame(assets,names.get(index));List<Detection> detections;
                                try{input.prepare(image);detections=YoloDecoder.decode(backend.infer(input),image.getWidth(),image.getHeight(),SIZE);engine.update(detections,null,times.get(index),image.getWidth(),image.getHeight());}
                                finally{image.recycle();}
                                double ms=(SystemClock.elapsedRealtimeNanos()-frameBegan)/1e6;latency.add(ms);count++;previous=index;
                                if(detections.stream().anyMatch(d->d.cls()==0&&d.confidence()>=.15))ballFrames++;
                                if(name.equals("ONNX_CPU4")&&pass==0&&mode.equals("all_frames"))golden.set(index,List.copyOf(detections));
                                var reference=golden.get(index);
                                if(reference!=null){
                                    for(var ball:reference)if(ball.cls()==0&&ball.confidence()>=.3){eligible++;if(detections.stream().noneMatch(d->d.cls()==0&&d.confidence()>=.15&&YoloDecoder.iou(d,ball)>=.5))missing++;}
                                    for(var ball:detections)if(ball.cls()==0&&ball.confidence()>=.3&&reference.stream().noneMatch(d->d.cls()==0&&d.confidence()>=.15&&YoloDecoder.iou(d,ball)>=.5))extra++;
                                }
                                trace.println(new JSONObject().put("backend",name).put("pass",pass).put("mode",mode).put("frame",index).put("source_seconds",times.get(index)).put("ms",ms).put("boxes",boxes(detections)).put("shots",engine.shots.size()).put("made",engine.made).put("shot_state",engine.debug.state).put("reason",engine.debug.reason));
                            }
                            double seconds=(SystemClock.elapsedRealtimeNanos()-began)/1e9;
                            JSONObject result=new JSONObject().put("backend",name).put("pass",pass).put("mode",mode).put("description",backend.description()).put("input_size",SIZE).put("pose",false).put("angles",false)
                                .put("frames",count).put("source_frames",names.size()).put("seconds",seconds).put("analysis_fps",count/seconds).put("mean_frame_ms",latency.stream().mapToDouble(Double::doubleValue).average().orElse(0)).put("p50_frame_ms",percentile(latency,.5)).put("p95_frame_ms",percentile(latency,.95))
                                .put("ball_detected_frames",ballFrames).put("reference_ball_instances",eligible).put("missed_reference_balls",missing).put("extra_high_confidence_balls",extra).put("shots",engine.shots.size()).put("made",engine.made).put("status","ok");
                            results.println(result);results.flush();trace.flush();android.util.Log.i("SwishAI-AB",result.toString());
                        }
                    }catch(Throwable error){JSONObject failure=new JSONObject().put("backend",name).put("pass",pass).put("status","error").put("error",error.toString());results.println(failure);results.flush();android.util.Log.e("SwishAI-AB",failure.toString(),error);}
                    Thread.sleep(10_000);
                }
            }
        }
        assertTrue(resultFile.length()>0);
    }
}
