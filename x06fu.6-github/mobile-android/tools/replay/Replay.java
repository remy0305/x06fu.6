package com.swishai.mobile;

import java.io.*;
import java.nio.*;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/**
 * Offline replay of the phone pipeline: same HoopFocus crop choice, same YoloDecoder,
 * same AnalysisEngine, driven frame by frame. A Python child process supplies the raw
 * 9x3549 YOLO output for the requested crop of the frame at time t (ONNX FP32 instead of
 * the phone's NCNN FP16; pose is off, so HAND_RELEASE shots cannot occur).
 *
 * usage: Replay <python> <detect_server.py> <video> <fps> <longSide> <out.json>
 */
public final class Replay {
    public static void main(String[] a) throws Exception {
        String python=a[0],server=a[1],video=a[2];double fps=Double.parseDouble(a[3]);int longSide=Integer.parseInt(a[4]);
        Process p=new ProcessBuilder(python,server,video,String.valueOf(longSide),a.length>6?a[6]:"basketball.onnx").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        DataInputStream in=new DataInputStream(new BufferedInputStream(p.getInputStream(),1<<20));
        PrintStream out=new PrintStream(p.getOutputStream(),true);
        int w=in.readInt(),h=in.readInt();double duration=in.readDouble();
        AnalysisEngine engine=new AnalysisEngine();
        int completed=0;List<String> events=new ArrayList<>();int lastShots=0,lastMade=0;
        StringBuilder trace=new StringBuilder();
        for(double t=0;t<duration;t+=1/fps){
            HoopFocus.Region focus=HoopFocus.chooseLive(engine.recentHoop(t),engine.trail,t,w,h,completed);
            boolean searchingHoop=engine.recentHoop(t)==null;
            if(focus==null)out.printf(Locale.US,"%.6f 0 0 %d %d%n",t,w,h);
            else out.printf(Locale.US,"%.6f %d %d %d %d%n",t,focus.left(),focus.top(),focus.right(),focus.bottom());
            int ok=in.readInt();if(ok==0)break;
            float[][] raw=new float[9][3549];
            byte[] bytes=new byte[9*3549*4];in.readFully(bytes);
            FloatBuffer fb=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
            for(int c=0;c<9;c++)fb.get(raw[c]);
            int cw=focus==null?w:focus.width(),ch=focus==null?h:focus.height();
            List<Detection> local=YoloDecoder.decode(raw,cw,ch,416),dets=new ArrayList<>();
            for(Detection d:local)dets.add(focus==null?d:focus.restore(d));
            engine.update(dets,null,t,w,h,focus==null||searchingHoop);
            completed++;
            Detection hoop=engine.recentHoop(t);Detection ball=engine.trackedBall;
            trace.append(String.format(Locale.US,"[%.3f,%s,%s,%s]",t,
                hoop==null?"null":String.format(Locale.US,"[%.0f,%.0f,%.0f,%.0f]",hoop.x1(),hoop.y1(),hoop.x2(),hoop.y2()),
                ball==null?"null":String.format(Locale.US,"[%.0f,%.0f,%.2f]",ball.x(),ball.y(),ball.confidence()),
                focus==null?"0":"1")).append(",\n");
            if(engine.shots.size()!=lastShots||engine.made!=lastMade){lastShots=engine.shots.size();lastMade=engine.made;}
        }
        out.println("END");p.waitFor();
        StringBuilder json=new StringBuilder();
        json.append(String.format(Locale.US,"{\"video\":%s,\"fps\":%.2f,\"width\":%d,\"height\":%d,\"duration\":%.2f,\"frames\":%d,\"shots\":%d,\"made\":%d,\"events\":[",
            quote(new File(video).getName()),fps,w,h,duration,completed,engine.shots.size(),engine.made));
        for(int i=0;i<engine.shots.size();i++){Shot s=engine.shots.get(i);
            json.append(i==0?"":",").append(String.format(Locale.US,"{\"t\":%.2f,\"source\":%s,\"outcome\":%s}",s.time,quote(s.source),quote(s.outcome)));}
        json.append("],\"trace\":[").append(trace.length()>2?trace.substring(0,trace.length()-2):"").append("]}");
        try(Writer wr=new OutputStreamWriter(new FileOutputStream(a[5]),"UTF-8")){wr.write(json.toString());}
        System.out.printf(Locale.US,"%s shots=%d made=%d frames=%d%n",new File(video).getName(),engine.shots.size(),engine.made,completed);
    }
    static String quote(String s){return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";}
}
