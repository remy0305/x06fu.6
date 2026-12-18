package com.swishai.mobile;
import android.graphics.*;
import android.media.*;
import java.io.File;
import java.nio.ByteBuffer;

/** AVC export with source timestamps; write flexible YUV planes respecting device strides. */
public final class VideoExporter implements AutoCloseable {
    private final MediaCodec codec;private final MediaMuxer muxer;private final int width,height;
    private final int[] pixels;
    private int track=-1;private boolean started;private long origin=-1,lastPts=-1;
    public VideoExporter(File file,int sourceWidth,int sourceHeight,int fps)throws Exception{
        float scale=Math.min(1f,720f/Math.max(sourceWidth,sourceHeight));
        width=Math.max(2,Math.round(sourceWidth*scale)/2*2);height=Math.max(2,Math.round(sourceHeight*scale)/2*2);
        pixels=new int[width*height];
        codec=MediaCodec.createEncoderByType("video/avc");
        MediaFormat format=MediaFormat.createVideoFormat("video/avc",width,height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        format.setInteger(MediaFormat.KEY_BIT_RATE,3_000_000);format.setInteger(MediaFormat.KEY_FRAME_RATE,fps);format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        MediaMuxer next;
        try{codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start();next=new MediaMuxer(file.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);}
        catch(Exception error){codec.release();throw error;}
        muxer=next;
    }
    public void write(Bitmap original,long timestampUs)throws Exception{
        if(origin<0)origin=timestampUs;long pts=Math.max(lastPts+1,timestampUs-origin);
        int index=codec.dequeueInputBuffer(500_000);if(index<0){drain(false);index=codec.dequeueInputBuffer(500_000);}
        if(index<0)throw new IllegalStateException("Video encoder has no input buffer");
        Bitmap bitmap=Bitmap.createScaledBitmap(original,width,height,true);bitmap.getPixels(pixels,0,width,0,0,width,height);
        if(bitmap!=original)bitmap.recycle();
        try(Image input=codec.getInputImage(index)){
            if(input==null)throw new IllegalStateException("Encoder does not expose flexible YUV input");
            Image.Plane[] planes=input.getPlanes();
            ByteBuffer yPlane=planes[0].getBuffer(),uPlane=planes[1].getBuffer(),vPlane=planes[2].getBuffer();
            int yRow=planes[0].getRowStride(),yPixel=planes[0].getPixelStride();
            int uRow=planes[1].getRowStride(),uPixel=planes[1].getPixelStride();
            int vRow=planes[2].getRowStride(),vPixel=planes[2].getPixelStride();
            for(int y=0;y<height;y++)for(int x=0;x<width;x++){
                int pixel=pixels[y*width+x],r=(pixel>>16)&255,g=(pixel>>8)&255,b=pixel&255;
                yPlane.put(y*yRow+x*yPixel,(byte)clamp((66*r+129*g+25*b+128)/256+16));
                if((x&1)==0&&(y&1)==0){
                    int rs=0,gs=0,bs=0;for(int yy=0;yy<2;yy++)for(int xx=0;xx<2;xx++){int v=pixels[(y+yy)*width+x+xx];rs+=(v>>16)&255;gs+=(v>>8)&255;bs+=v&255;}
                    r=rs/4;g=gs/4;b=bs/4;
                    uPlane.put((y/2)*uRow+(x/2)*uPixel,(byte)clamp((-38*r-74*g+112*b+128)/256+128));
                    vPlane.put((y/2)*vRow+(x/2)*vPixel,(byte)clamp((112*r-94*g-18*b+128)/256+128));
                }
            }
        }
        codec.queueInputBuffer(index,0,width*height*3/2,pts,0);lastPts=pts;drain(false);
    }
    private static int clamp(int v){return Math.max(0,Math.min(255,v));}
    private void drain(boolean eos)throws Exception{
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();int waits=0;
        while(true){int index=codec.dequeueOutputBuffer(info,eos?100_000:0);
            if(index==MediaCodec.INFO_TRY_AGAIN_LATER){if(!eos)return;if(++waits>100)throw new IllegalStateException("Encoder EOS timeout");continue;}
            if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){track=muxer.addTrack(codec.getOutputFormat());muxer.start();started=true;continue;}
            if(index>=0){ByteBuffer buffer=codec.getOutputBuffer(index);
                if((info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)!=0)info.size=0;
                if(info.size>0&&started){buffer.position(info.offset);buffer.limit(info.offset+info.size);muxer.writeSampleData(track,buffer,info);}
                boolean done=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;codec.releaseOutputBuffer(index,false);if(done)return;
            }
        }
    }
    public void close(){
        try{int index=codec.dequeueInputBuffer(500_000);if(index>=0){codec.queueInputBuffer(index,0,0,Math.max(0,lastPts+1),MediaCodec.BUFFER_FLAG_END_OF_STREAM);drain(true);}}
        catch(Exception e){throw new IllegalStateException("Cannot finalize analysis video",e);}
        finally{try{codec.stop();}finally{try{codec.release();}finally{try{if(started)muxer.stop();}finally{muxer.release();}}}}
    }
}
