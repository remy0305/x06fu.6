package com.swishai.mobile;

import java.io.*;
import java.nio.*;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/**
 * 1.9 電腦端回放：用和手機相同的 TwoStage.plan / BallFilter / AnalysisEngine / ShotJudge 逐幀跑一支影片。
 * 推論由 replay_server.py（ONNX FP32）提供；骨架關閉（HandRelease、ShotJudge 的姿勢條件不會出現）。
 *
 * usage: ReplayStrict <python> <replay_server.py> <model.onnx> <video> <fps> <config.properties|legacy> <out.json>
 *   config = legacy       → 1.8.1 行為（單段、無過濾、舊判定）
 *   config = 某個 .properties → 先套 assets 預設值，再套這個檔
 */
public final class ReplayStrict {
    public static void main(String[] a) throws Exception {
        String python=a[0],server=a[1],model=a[2],video=a[3];double fps=Double.parseDouble(a[4]);String config=a[5],outPath=a[6];
        DetectionConfig cfg;
        if(config.equals("legacy"))cfg=DetectionConfig.legacy();
        else{List<InputStream> in=new ArrayList<>();for(String part:config.split(java.io.File.pathSeparator))in.add(new FileInputStream(part));cfg=DetectionConfig.load(in.toArray(new InputStream[0]));}
        if(!cfg.warnings.isEmpty())System.err.println("config warnings: "+cfg.warnings);
        int camera=cfg.twoStage?cfg.cameraLongSide:cfg.trackingLongSide;
        Process p=new ProcessBuilder(python,server,video,String.valueOf(cfg.trackingLongSide),String.valueOf(camera),model).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        DataInputStream in=new DataInputStream(new BufferedInputStream(p.getInputStream(),1<<20));
        PrintStream out=new PrintStream(p.getOutputStream(),true);
        int w=in.readInt(),h=in.readInt(),hiW=in.readInt(),hiH=in.readInt();double duration=in.readDouble();
        if(a.length>7)duration=Math.min(duration,Double.parseDouble(a[7])); // 可選：只分析前 N 秒（iPhone 上傳分析最多 3 分鐘）
        float scale=(float)hiW/w;
        AnalysisEngine engine=new AnalysisEngine(cfg);ShotJudge judge=new ShotJudge();
        int frame=0,passes=0,masked=0,staticDropped=0;boolean eof=false;
        StringBuilder log=new StringBuilder();String lastEvent="";
        for(double t=0;t<duration&&!eof;t+=1/fps){
            Detection hoop=engine.recentHoop(t);
            List<TwoStage.Pass> plan=TwoStage.plan(cfg,hoop,engine.hoopCandidate(t),engine.lastHoop(t,cfg.lastHoopMemorySeconds),TwoStage.ballTarget(engine.trail,engine.shooterBox(t),t),engine.trail,t,w,h,hiW,hiH,frame);
            List<List<Detection>> results=new ArrayList<>();
            for(TwoStage.Pass pass:plan){
                int iw=pass.hires()?hiW:w,ih=pass.hires()?hiH:h;HoopFocus.Region r=pass.region();
                if(r==null)out.printf(Locale.US,"%.6f %d 0 0 %d %d%n",t,pass.hires()?1:0,iw,ih);
                else out.printf(Locale.US,"%.6f %d %d %d %d %d%n",t,pass.hires()?1:0,r.left(),r.top(),r.right(),r.bottom());
                if(in.readInt()==0){eof=true;break;}
                int n=in.readInt();byte[] bytes=new byte[9*n*4];in.readFully(bytes);
                FloatBuffer fb=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
                float[][] raw=new float[9][n];for(int c=0;c<9;c++)fb.get(raw[c]);
                int cw=r==null?iw:r.width(),ch=r==null?ih:r.height();
                List<Detection> local=YoloDecoder.decode(raw,cw,ch,416),restored=new ArrayList<>();
                for(Detection d:local)restored.add(r==null?d:r.restore(d));
                results.add(restored);passes++;
            }
            if(eof)break;
            TwoStage.Combined c=TwoStage.combine(plan,results,scale,cfg,hoop==null);
            int before=engine.shots.size(),madeBefore=engine.made;
            engine.update(c.detections(),null,t,w,h,c.fullView());
            masked+=engine.ballFilter.maskedLastFrame;staticDropped+=engine.ballFilter.staticLastFrame;
            Detection rim=engine.recentHoop(t);Detection judgeBall=engine.trackedBall;
            if(judgeBall==null)for(Detection d:engine.filtered)if(d.cls()==0&&d.confidence()>=.15&&(judgeBall==null||d.confidence()>judgeBall.confidence()))judgeBall=d;
            List<String> outcomes=null;if(cfg.strictShots){outcomes=new ArrayList<>();for(Shot s:engine.shots)outcomes.add(s.outcome);}
            if(cfg.strictShots&&engine.gate.phase==ShotGate.Phase.ABOVE_DONE)judge.follow(t);
            judge.engine(t,engine.shots.size(),engine.made,engine.shots.isEmpty()?-1:engine.shots.get(engine.shots.size()-1).time,outcomes);
            judge.update(t,judgeBall,rim,null);
            if(engine.shots.size()!=before||engine.made!=madeBefore||(!engine.gateEvent.isEmpty()&&!engine.gateEvent.equals(lastEvent))){
                log.append(String.format(Locale.US,"%7.2fs shots=%d made=%d %s%n",t,engine.shots.size(),engine.made,engine.gateEvent));lastEvent=engine.gateEvent;
            }
            if(System.getenv("REPLAY_DEBUG")!=null){
                StringBuilder b=new StringBuilder();for(Detection d:c.detections())if(d.cls()==0||d.cls()==3)b.append(String.format(Locale.US," %s%.2f@%.0f,%.0f(w%.0f)",d.cls()==0?"B":"H",d.confidence(),d.x(),d.y(),d.width()));
                System.err.printf(Locale.US,"%6.3f rim=%s ball=%s track=%d gate=%s|%s dets:%s%n",t,rim==null?"-":String.format(Locale.US,"%.0f,%.0f,w%.0f",rim.x(),rim.y(),rim.width()),
                    engine.trackedBall==null?"-":String.format(Locale.US,"%.0f,%.0f",engine.trackedBall.x(),engine.trackedBall.y()),engine.trackId,engine.gate.progress(),engine.gate.reason,b);
            }
            frame++;
        }
        out.println("END");p.waitFor();
        StringBuilder json=new StringBuilder();
        json.append(String.format(Locale.US,"{\"video\":%s,\"config\":%s,\"fps\":%.2f,\"tracking\":\"%dx%d\",\"hires\":\"%dx%d\",\"duration\":%.2f,\"frames\":%d,\"passes\":%d,\"masked\":%d,\"static\":%d,\"shots\":%d,\"made\":%d,\"judge_shots\":%d,\"judge_made\":%d,\"events\":[",
            q(new File(video).getName()),q(config.equals("legacy")?"legacy":cfg.summary()),fps,w,h,hiW,hiH,duration,frame,passes,masked,staticDropped,engine.shots.size(),engine.made,judge.shots.size(),judge.made));
        for(int i=0;i<engine.shots.size();i++){Shot s=engine.shots.get(i);json.append(i==0?"":",").append(String.format(Locale.US,"{\"t\":%.2f,\"source\":%s,\"outcome\":%s}",s.time,q(s.source),q(s.outcome)));}
        json.append("],\"log\":").append(q(log.toString())).append("}");
        try(Writer wr=new OutputStreamWriter(new FileOutputStream(outPath),"UTF-8")){wr.write(json.toString());}
        System.out.printf(Locale.US,"%s [%s] shots=%d made=%d judge=%d/%d frames=%d passes=%d masked=%d static=%d%n",new File(video).getName(),config.equals("legacy")?"legacy":"1.9",engine.shots.size(),engine.made,judge.shots.size(),judge.made,frame,passes,masked,staticDropped);
    }
    static String q(String s){return "\""+s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")+"\"";}
}
