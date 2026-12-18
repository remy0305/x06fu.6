package com.swishai.mobile;

import android.content.res.AssetManager;
import java.nio.FloatBuffer;
import java.util.concurrent.*;

/** Same FP32 exported weights with the A54-validated NCNN FP16 options; 1.8 adds an optional Vulkan lane. */
final class NcnnRuntime implements AutoCloseable {
    static final int SIZE=416, CANDIDATES=3549;
    static { System.loadLibrary("ncnn"); System.loadLibrary("swish_ncnn"); }
    // Keep each native master thread alive across Activity recreation. Creating a new worker
    // after its predecessor exits triggered A54 affinity aborts. One long-lived thread per lane.
    private static final ExecutorService CPU_WORKER=Executors.newSingleThreadExecutor(r->new Thread(r,"ncnn-cpu"));
    private static final ExecutorService GPU_WORKER=Executors.newSingleThreadExecutor(r->new Thread(r,"ncnn-gpu"));
    private <T> T onNativeThread(Callable<T> operation){
        try{return (gpu?GPU_WORKER:CPU_WORKER).submit(operation).get();}
        catch(InterruptedException error){Thread.currentThread().interrupt();throw new IllegalStateException("NCNN 工作中斷",error);}
        catch(ExecutionException error){Throwable cause=error.getCause();if(cause instanceof RuntimeException runtime)throw runtime;throw new IllegalStateException("NCNN 工作失敗",cause);}
    }
    private long handle;
    final boolean gpu;
    private final float[][] output=new float[9][CANDIDATES];
    private static native long create(AssetManager assets,boolean gpu);
    private static native float[] forward(long handle,FloatBuffer input);
    private static native void destroy(long handle);
    NcnnRuntime(AssetManager assets){this(assets,false);}
    NcnnRuntime(AssetManager assets,boolean gpu){this.gpu=gpu;handle=onNativeThread(()->create(assets,gpu));if(handle==0)throw new IllegalStateException(gpu?"GPU 推論初始化失敗":"NCNN 初始化失敗");}
    synchronized float[][] infer(FloatBuffer input){
        if(handle==0)throw new IllegalStateException("NCNN 已關閉");
        if(input.remaining()!=SIZE*SIZE*3)throw new IllegalArgumentException("NCNN 模型只接受 416 × 416 RGB");
        float[] values=onNativeThread(()->forward(handle,input));
        if(values==null||values.length!=9*CANDIDATES)throw new IllegalStateException("NCNN 輸出尺寸錯誤");
        for(int channel=0;channel<9;channel++)System.arraycopy(values,channel*CANDIDATES,output[channel],0,CANDIDATES);
        return output;
    }
    public synchronized void close(){if(handle!=0){long active=handle;onNativeThread(()->{destroy(active);return null;});handle=0;}}
}
