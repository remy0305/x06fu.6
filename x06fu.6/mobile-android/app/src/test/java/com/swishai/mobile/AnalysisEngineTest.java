package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.nio.file.*;
import com.swishai.mobile.AnalysisEngine.*;

public class AnalysisEngineTest {
    @Test public void expiredRecentHoopNeedsTwoMatchingSupportedObservations(){AnalysisEngine e=new AnalysisEngine();e.update(List.of(new Detection(3,.8f,100,100,200,200)),null,0,500,500);
        e.update(List.of(new Detection(3,.25f,102,100,202,200)),null,1.3,500,500);assertNull(e.recentHoop(1.3));
        e.update(List.of(new Detection(3,.18f,101,100,201,200)),null,1.5,500,500);assertNotNull(e.recentHoop(1.5));assertEquals(0,e.made);
    }
    @Test public void oldOrShiftedHoopCannotUseFastReacquisition(){for(float x:new float[]{100,250}){AnalysisEngine e=new AnalysisEngine();e.update(List.of(new Detection(3,.8f,100,100,200,200)),null,0,500,500);
        double t=x==100?4:1.3;e.update(List.of(new Detection(3,.25f,x,100,x+100,200)),null,t,500,500);e.update(List.of(new Detection(3,.18f,x,100,x+100,200)),null,t+.2,500,500);assertNull(e.recentHoop(t+.2));}}
    @Test public void cropObservationsRefreshHoopWithoutMovingActiveLines(){AnalysisEngine e=new AnalysisEngine();var h=new AnalysisEngine.Detection(3,.8f,100,100,200,200);var b=new AnalysisEngine.Detection(0,.8f,145,55,155,65);e.update(List.of(h,b),null,0,640,480,true);for(int i=1;i<=12;i++)e.update(List.of(new AnalysisEngine.Detection(3,.8f,104,102,204,202),b),null,i*.1,640,480,false);assertNotNull(e.recentHoop(1.21));assertEquals(100,e.debug.hoop.x1(),0);assertEquals(100,e.debug.hoop.y1(),0);}
    @Test public void longConsistentWeakHoopNeedsIndependentSupportedHits(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<8;i++)e.update(List.of(new Detection(3,i<2?.17f:.1f,100,100,200,200)),null,i*.15,500,500);assertNotNull(e.recentHoop(1.05));assertEquals(0,e.made);}
    @Test public void allVeryWeakHoopsCannotSeed(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<20;i++)e.update(List.of(new Detection(3,.1f,100,100,200,200)),null,i*.15,500,500);assertNull(e.recentHoop(2.85));}
    @Test public void weakMatchedHoopContinuesConfirmedCrossing(){AnalysisEngine e=new AnalysisEngine();float[] ys={60,80,140,220};for(int i=0;i<ys.length;i++)e.update(List.of(new Detection(3,i==0?.8f:.35f,100,100,200,200),new Detection(0,.8f,145,ys[i]-5,155,ys[i]+5)),null,i*.4,500,500);assertEquals(1,e.made);}
    @Test public void weakHoopConsensusDoesNotBackfillCrossings(){AnalysisEngine e=new AnalysisEngine();float[] ys={60,80,140,220};for(int i=0;i<ys.length;i++)e.update(List.of(new Detection(3,.35f,100,100,200,200),new Detection(0,.8f,145,ys[i]-5,155,ys[i]+5)),null,i*.4,500,500);assertEquals(0,e.made);assertNotNull(e.debug.hoop);}
    @Test public void shiftedWeakHoopNeedsNewConsensus(){AnalysisEngine e=new AnalysisEngine();e.update(List.of(new Detection(3,.8f,100,100,200,200)),null,0,500,500);for(int i=1;i<=2;i++)e.update(List.of(new Detection(3,.35f,200,100,300,200)),null,i*.4,500,500);assertEquals(150,e.debug.hoop.x(),.01);for(int i=3;i<=4;i++)e.update(List.of(new Detection(3,.35f,200,100,300,200)),null,i*.4,500,500);assertEquals(250,e.debug.hoop.x(),.01);assertEquals(0,e.made);}
    @Test public void isolatedLowConfidenceHoopCannotSeed(){AnalysisEngine e=new AnalysisEngine();e.update(List.of(new Detection(3,.2f,100,100,200,200)),null,0,500,500);assertNull(e.debug.hoop);}
    @Test public void sixWeakConsistentHoopsCanSeed(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<6;i++){e.update(List.of(new Detection(3,.17f,100,100,200,200)),null,i*.1,500,500);if(i<5)assertNull(e.debug.hoop);}assertNotNull(e.debug.hoop);}
    @Test public void intermittentGeometryDoesNotSeed(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<10;i++){float x=i%2==0?100:300;e.update(List.of(new Detection(3,.25f,x,100,x+60,160)),null,i*.1,500,500);}assertNull(e.debug.hoop);}
    private Detection ball(float x,float y){return new Detection(0,.8f,x-5,y-5,x+5,y+5);}
    private List<Detection> scene(float x,float y){return List.of(new Detection(3,.8f,100,100,200,200),ball(x,y));}
    private void path(AnalysisEngine e,float[][] points,double start){int i=0;for(float[] p:points)e.update(scene(p[0],p[1]),null,start+i++/30.,500,500);}
    @Test public void elbowCanExceedNinety(){Arm arm=new Arm(new Joint(0,0,1),new Joint(10,0,1),new Joint(20,0,1));assertEquals(180,AnalysisEngine.elbowAngle(arm),.001);}
    @Test public void forearmIsIndependent(){Arm arm=new Arm(new Joint(0,10,1),new Joint(10,10,1),new Joint(20,0,1));assertEquals(135,AnalysisEngine.elbowAngle(arm),.001);assertEquals(45,AnalysisEngine.forearmAngle(arm),.001);}
    @Test public void invisibleWristHasNoAngle(){assertNull(AnalysisEngine.elbowAngle(new Arm(new Joint(0,0,1),new Joint(10,10,1),new Joint(20,0,.2f))));}
    @Test public void unseenMakeInfersOneAttempt(){AnalysisEngine e=new AnalysisEngine();path(e,new float[][]{{150,80},{150,140},{150,220},{150,240}},0);assertEquals(1,e.shots.size());assertEquals(1,e.made);}
    @Test public void classOneAloneNeverScores(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<60;i++)e.update(List.of(new Detection(1,.99f,100,100,200,200)),null,i/30.,500,500);assertEquals(0,e.shots.size());assertEquals(0,e.made);}
    @Test public void rimBounceNeverScores(){AnalysisEngine e=new AnalysisEngine();path(e,new float[][]{{150,80},{150,125},{150,85},{230,110},{240,220}},0);assertEquals(0,e.made);assertEquals(0,e.shots.size());}
    @Test public void heldBelowNeverScores(){AnalysisEngine e=new AnalysisEngine();path(e,new float[][]{{150,220},{150,230},{150,240}},0);assertEquals(0,e.made);}
    @Test public void poseClassAloneNoLongerCounts(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<100;i++)e.update(List.of(new Detection(4,.8f,100,200,200,500)),null,i/30.,500,500);assertEquals(0,e.shots.size());}
    @Test public void separateMakesCountTwice(){AnalysisEngine e=new AnalysisEngine();path(e,new float[][]{{150,80},{150,140},{150,220}},0);path(e,new float[][]{{150,80},{150,140},{150,220}},2);assertEquals(2,e.shots.size());assertEquals(2,e.made);}
    @Test public void missingBallCannotConfirmArc(){AnalysisEngine e=new AnalysisEngine();e.update(List.of(new Detection(4,.8f,0,0,100,100)),null,0,500,500);e.update(List.of(),null,6,500,500);assertTrue(e.shots.isEmpty());}
    @Test public void jumpingBallIsRejectedFromTrail(){AnalysisEngine e=new AnalysisEngine();e.updateBall(List.of(ball(100,100)),0,500,500);assertNull(e.updateBall(List.of(ball(450,450)),.03,500,500));assertEquals(1,e.trail.size());}
    @Test public void multipleBallsDoNotStartOneTrail(){AnalysisEngine e=new AnalysisEngine();assertNull(e.updateBall(List.of(ball(100,100),ball(300,100)),0,500,500));}
    @Test public void staleTrailIsCleared(){AnalysisEngine e=new AnalysisEngine();e.updateBall(List.of(ball(100,100)),0,500,500);e.updateBall(List.of(),1,500,500);assertEquals(0,e.trail.size());}
    @Test public void wristSeparationAloneNoLongerCounts(){AnalysisEngine e=new AnalysisEngine();Arm arm=new Arm(new Joint(100,200,1),new Joint(130,150,1),new Joint(140,100,1));for(int i=0;i<3;i++)e.update(List.of(ball(140+20*i,100-40*i)),arm,i*.05,1000,1000);assertTrue(e.shots.isEmpty());assertNull(e.release);}
    @Test public void letterboxMappingReturnsOriginalPixels(){float[][] raw=new float[9][1];raw[0][0]=160;raw[1][0]=160;raw[2][0]=64;raw[3][0]=32;raw[4][0]=.9f;Detection d=YoloDecoder.decode(raw,640,320,320).get(0);assertEquals(256,d.x1(),.001);assertEquals(128,d.y1(),.001);assertEquals(384,d.x2(),.001);assertEquals(192,d.y2(),.001);}
    @Test public void decoderRejectsWrongClassCount(){assertThrows(IllegalArgumentException.class,()->YoloDecoder.decode(new float[8][1],640,640,320));}
    @Test public void straightLateBallNoLongerCounts(){AnalysisEngine e=new AnalysisEngine();Arm arm=new Arm(new Joint(360,700,1),new Joint(390,650,1),new Joint(400,600,1));for(int i=0;i<3;i++)e.update(List.of(ball(420+10*i,560-20*i)),arm,.1+.05*i,1000,1000);assertTrue(e.shots.isEmpty());}
    @Test public void loweredHandDribbleIsNotAShot(){AnalysisEngine e=new AnalysisEngine();Arm arm=new Arm(new Joint(100,100,1),new Joint(100,200,1),new Joint(100,250,1));for(int i=0;i<3;i++)e.update(List.of(ball(100+i*20,250-i*40)),arm,i*.05,1000,1000);assertEquals(0,e.shots.size());assertNull(e.release);}
    @Test public void twoParabolicFlightsCountTwice(){AnalysisEngine e=new AnalysisEngine();for(int start:new int[]{0,3})for(int i=0;i<11;i++){double t=i*.1;e.update(scene((float)(50+100*t),(float)(300-600*t+300*t*t)),null,start+t,500,500);}assertEquals(2,e.shots.size());assertNull(e.shots.get(0).releaseTime);assertNotNull(e.shots.get(0).trajectory);}
    @Test public void decoderNmsIsClassAware(){float[][] raw=new float[9][3];for(int i=0;i<3;i++){raw[0][i]=160;raw[1][i]=160;raw[2][i]=40;raw[3][i]=40;}raw[4][0]=.9f;raw[4][1]=.8f;raw[7][2]=.85f;assertEquals(2,YoloDecoder.decode(raw,320,320,320).size());}
    @Test public void recordedUserClipsPreserveMadeAndUseArcEvidence()throws Exception{
        Path root=Path.of(System.getProperty("user.dir"));while(root!=null&&!Files.exists(root.resolve("diagnostics")))root=root.getParent();assertNotNull(root);
        String[] clips={"890289c7-bf2f-43b6-9885-4643b38adb0a","ec4b4427-981e-4215-98b5-b4f19a941ef2","f04481b3-1f7d-4f94-9a44-58ff27153af9"};int[] attempts={5,8,1},made={1,3,0};
        for(int c=0;c<clips.length;c++){
            Map<Integer,List<Detection>> frames=new HashMap<>();int maxFrame=0;
            List<String> lines=Files.readAllLines(root.resolve("diagnostics/"+clips[c]+"/detections.csv"));String[] header=lines.get(0).split(",");Map<String,Integer> columns=new HashMap<>();for(int i=0;i<header.length;i++)columns.put(header[i],i);
            for(String line:lines.subList(1,lines.size())){String[] fields=line.split(",");int frame=Integer.parseInt(fields[columns.get("frame")]);maxFrame=Math.max(maxFrame,frame);frames.computeIfAbsent(frame,k->new ArrayList<>()).add(new Detection(Integer.parseInt(fields[columns.get("class")]),Float.parseFloat(fields[columns.get("confidence")]),Float.parseFloat(fields[columns.get("x1")]),Float.parseFloat(fields[columns.get("y1")]),Float.parseFloat(fields[columns.get("x2")]),Float.parseFloat(fields[columns.get("y2")])));}
            AnalysisEngine e=new AnalysisEngine();for(int i=0;i<=maxFrame;i++)e.update(frames.getOrDefault(i,List.of()),null,i/30.,1920,1080);
            assertEquals(clips[c],made[c],e.made);assertTrue(e.shots.size()>=e.made);for(Shot shot:e.shots)assertFalse(shot.source.startsWith("YOLO"));System.out.println(clips[c]+" arc attempts="+e.shots.size()+" made="+e.made);
        }
    }
}
