package com.swishai.mobile;

import java.util.*;

/**
 * 1.10 出手位置：半場座標（公尺）與使用者草圖的 1～5 方向＋距離分級。
 * 座標：籃框在上方。x = 左右（畫面左為負），0 為籃框正中；y = 離底線的距離。FIBA 尺寸。
 * 方向（站在場上面向籃框時的左右，與草圖相同，籃框在上）：
 *   1 左側靠底線、2 左邊 45°（禁區左下角／左肘）、3 正面、4 右邊 45°、5 右側靠底線。
 * 距離：籃下（離籃框 < 2.5 m，大致禁區內靠框）、中距離、三分（三分線外）。
 * 距離邊界尚未與使用者最終確認，先用這組，之後只改這裡。
 */
public final class ShotSpot {
    public static final double HALF_WIDTH=7.5,DEPTH=14,RIM_Y=1.575,THREE=6.75,CORNER_X=6.6,CORNER_Y=2.99,NEAR=2.5;
    public record Spot(double x,double y) {
        public Spot{x=Math.max(-HALF_WIDTH,Math.min(HALF_WIDTH,x));y=Math.max(0,Math.min(DEPTH,y));}
    }
    private ShotSpot(){}

    /** 與籃框的水平距離（公尺）。 */
    public static double distance(Spot s){return Math.hypot(s.x(),s.y()-RIM_Y);}
    /** 1～5 方向。 */
    public static int direction(Spot s){
        double angle=Math.toDegrees(Math.atan2(s.x(),s.y()-RIM_Y)); // 0° = 正面，負 = 左，±90° 以上 = 底線後方
        if(angle< -54)return 1;if(angle< -18)return 2;if(angle<=18)return 3;if(angle<=54)return 4;return 5;
    }
    public static boolean three(Spot s){
        return Math.abs(s.x())>=CORNER_X&&s.y()<=CORNER_Y||s.y()>CORNER_Y&&distance(s)>=THREE;
    }
    /** 0 籃下、1 中距離、2 三分。 */
    public static int range(Spot s){return three(s)?2:distance(s)<NEAR?0:1;}
    public static final String[] RANGE_NAMES={"籃下","中距離","三分"};
    public static String label(Spot s){return direction(s)+" 號位・"+RANGE_NAMES[range(s)];}
    /** 分組鍵，排序用：方向 1～5、距離由近到遠。 */
    public static int zone(Spot s){return direction(s)*10+range(s);}
    public static String zoneLabel(int zone){return zone/10+" 號位・"+RANGE_NAMES[zone%10];}

    public record ZoneStat(int zone,int shots,int made) {
        public String text(){return String.format(Locale.TAIWAN,"%s　%d 投 %d 進（%.0f%%）",zoneLabel(zone),shots,made,shots==0?0:100.0*made/shots);}
    }
    /** spots 與 made 一一對應；沒有位置的球不列入。 */
    public static List<ZoneStat> stats(List<Spot> spots,List<Boolean> made){
        TreeMap<Integer,int[]> map=new TreeMap<>();
        for(int i=0;i<spots.size();i++){Spot s=spots.get(i);if(s==null)continue;int[] a=map.computeIfAbsent(zone(s),k->new int[2]);a[0]++;if(Boolean.TRUE.equals(made.get(i)))a[1]++;}
        List<ZoneStat> out=new ArrayList<>();for(var e:map.entrySet())out.add(new ZoneStat(e.getKey(),e.getValue()[0],e.getValue()[1]));return out;
    }
}
