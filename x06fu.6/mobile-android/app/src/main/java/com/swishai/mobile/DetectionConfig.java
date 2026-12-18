package com.swishai.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 1.9 所有可調門檻集中在這裡。App 啟動時依序讀取：
 *   1. assets/detection.properties（隨 APK 出廠的預設值）
 *   2. 手機 Android/data/com.swishai.mobile/files/detection.properties（若存在，覆蓋上面的值；改完重開訓練即可，不用重裝）
 * 座標單位說明：
 *   「框寬」= 目前鎖定籃框框寬（像素）。用框寬當尺規，手機遠近、解析度不同都能沿用同一組數字。
 *   遮罩座標用 0～1 的畫面比例（左上角 0,0；右下角 1,1），橫拍直拍各自設定。
 */
public final class DetectionConfig {
    // ---- 問題 1：兩段式偵測 ----
    /** 相機分析影像的長邊像素。640 = 舊版行為；1280 或 1920 讓籃框 ROI 從高解析度原圖裁切。 */
    public int cameraLongSide=1920;
    /** 全畫面縮到這個長邊給「追蹤球和人」用；整個判斷引擎都在這個座標系運作（舊門檻以 640 調校）。 */
    public int trackingLongSide=640;
    /** 是否啟用第二段：每 N 幀從高解析度原圖裁籃框附近一塊另外偵測。 */
    public boolean twoStage=true;
    /** 1.11：優先使用超廣角鏡頭（同一個位置拍到更大範圍，不用把手機拉那麼遠）。手機不開放時自動用一般鏡頭。 */
    public boolean ultraWide=true;
    /** 1.11：還沒找到籃框時，從高解析度原圖切這麼大的方塊（原圖像素）一塊一塊找；越小越清楚，但掃完整個畫面越久。 */
    public int searchTileSide=480;
    /** 1.11：籃框暫時跟丟後，這麼多秒內優先回原位置找，不從頭掃整個畫面。 */
    public double lastHoopMemorySeconds=30;
    /**
     * 1.12 遠距離看球：已鎖定籃框後，每隔一幀把「整張」換成高解析度的「跟球」區塊——
     * 有球的軌跡就跟著球（預測下一個位置），沒有就看投籃者的上半身與頭上方（球出手的地方）。
     * 模型次數不變（每幀 2 次）。手機很近時球本來就夠大，影響不大。
     */
    public boolean ballFocus=true;
    /** 1.12：新出現的球第一個點就在籃框上方附近（出手被身體擋住）也可當作已出手，仍需框上 N 幀＋落到框口／框下。 */
    public boolean allowLatePickup=true;
    /** 1.12.2：上面各「N 幀」是以每秒分析幾張調校的；實際分析較慢時自動等比例減少（最少 1）。 */
    public double referenceFps=8;
    // 1.13 speed: keep the CPU for ball detection. Pose runs on the GPU, the second (Vulkan) detection
    // lane is off by default because it fought the CPU lane and pose for the same cores.
    public boolean gpuDetectLane=false;
    public boolean poseOnGpu=true;
    public double poseIntervalSeconds=.25;
    /** 跟球區塊邊長（框寬倍數）與最小邊長（高解析度原圖像素）。 */
    public float ballRoiRimWidths=10f;
    public int ballRoiMinSide=320;
    /** 第二段每幾幀跑一次。1 = 每幀都跑（最準，但模型次數加倍）；2 = 隔一幀。 */
    public int roiEveryNFrames=1;
    /** ROI 邊長 = 框寬 × 這個倍數（在高解析度原圖上量）。要包含籃板紅框和框下 2～3 顆球的高度。 */
    public float roiRimWidths=7f;
    /** ROI 最小邊長（高解析度原圖像素）。太小時球進框前就出 ROI。 */
    public int roiMinSide=320;
    /** ROI 中心相對籃框中心往上偏移（框寬倍數）。籃框上方的球路比下方重要。 */
    public float roiShiftUpRimWidths=.8f;
    /** 全畫面與 ROI 同一物件的合併門檻（IoU）。 */
    public float roiMergeIou=.3f;

    // ---- 問題 2：紅框誤判成球 ----
    /** 手動遮罩：畫面比例座標 x1,y1,x2,y2，多個以分號分隔。遮罩內的「球」偵測一律忽略。 */
    public String ballMaskRects="";
    /** 自動籃板遮罩：以籃框為準，籃框正上方一塊（籃板瞄準框的位置）。預設關，請先用手動遮罩。 */
    public boolean autoBackboardMask=false;
    /** 自動籃板遮罩範圍：左右各 ±寬度（框寬倍數）、從框頂往上高度（框寬倍數）。 */
    public float autoMaskHalfWidthRims=.6f, autoMaskHeightRims=1.2f;
    /** 靜止過濾：同一位置連續出現至少 N 次就視為假球。 */
    public int staticFrames=6;
    /** 靜止過濾：而且這 N 次至少跨越這麼多秒（避免高 FPS 時太快誤殺持球準備）。 */
    public double staticMinSeconds=1.0;
    /** 「幾乎不動」：中心移動不超過 球寬 × 這個倍數，且至少 staticMinPx 像素。 */
    public float staticRadiusBallWidths=.3f;
    public float staticMinPx=3f;
    /** 被判為靜止假球的位置，多久沒再看到就解除。 */
    public double staticForgetSeconds=8;

    // ---- 問題 3：嚴格出手判定 ----
    /** 嚴格模式：只有完整拋物線（上升→超過籃框高度→下降進入框下判定區）才算出手。false = 舊版判定。 */
    public boolean strictShots=true;
    /** 防瞬移：相鄰兩幀球最大速度（框寬／秒）。超過就當不同顆球，重新開始追蹤。 */
    public float maxBallSpeedRimsPerSec=30f;
    /** 防瞬移：不論時間差多長，兩次觀測間最大位移（框寬）。 */
    public float maxJumpRims=8f;
    /** 尚未鎖定籃框時的防瞬移上限（畫面對角線比例／秒）。 */
    public float maxBallSpeedDiagPerSec=1.6f;
    /** 上升段：至少連續上升幾次觀測。 */
    public int minRiseFrames=2;
    /** 上升段：總上升高度至少幾個框寬。 */
    public float minRiseRims=.5f;
    /** 球在框上方區域（框頂以上、水平 ±aboveZoneHalfWidthRims 框寬內）至少連續 N 幀。 */
    public int minAboveFrames=2;
    public float aboveZoneHalfWidthRims=4f;
    /** 再進入框下判定區（框底以下 belowZoneDepthRims、水平 ±belowZoneHalfWidthRims）至少連續 N 幀。 */
    public int minBelowFrames=2;
    public float belowZoneHalfWidthRims=10f;
    public float belowZoneDepthRims=8f;
    /** 球進網被擋住看不到時：同一顆球、同一條軌跡由穿框判定（ShotDebug）確認進球，可抵掉「框下 N 幀」。 */
    public boolean netCrossingCountsAsBelow=true;
    /**
     * 從後方拍（視角 3）時球落到籃框後常被籃網／籃板完全遮住，永遠看不到框下。
     * true：已完成上升＋框上、往下落到籃框高度且水平在 ±rimArrivalHalfWidthRims 框寬內，之後追丟，也算一次出手。
     * 運球不可能先完成「上升＋框上 N 幀」，所以不會因此誤算。
     */
    public boolean rimArrivalCountsAsBelow=true;
    public float rimArrivalHalfWidthRims=1.5f;
    /** 進球判定（穿框線）水平範圍 ±框寬倍數。舊值 0.6 會把擦框外緣落下的球算進；兩段式看得更清楚後建議 0.45。 */
    public float makeZoneHalfWidthRims=.45f;
    /** 上升開始到進入框下判定區的最長時間（秒）。 */
    public double maxFlightSeconds=4.0;
    /** 兩次出手最短間隔（秒）。 */
    public double minShotIntervalSeconds=1.2;
    /** 觀測中斷超過這麼久（秒）就當作追丟，軌跡重來。 */
    public double maxGapSeconds=.7;
    /** 可選：出手時球必須離開手腕至少 前臂長 × 倍數（需要骨架；沒抓到骨架時不擋）。 */
    public boolean requireHandSeparation=false;
    public float handSeparationForearms=1f;
    /** 可選：出手時球員（肩膀）離籃框水平距離至少幾個框寬（需要骨架；沒抓到骨架時不擋）。 */
    public boolean requireShooterDistance=false;
    public float minShooterDistanceRims=2f;

    public static DetectionConfig defaults(){return new DetectionConfig();}
    /** 1.8.1 以前的行為：單段偵測、不過濾假球、舊的寬鬆出手判定。供單元測試、回放比較、出問題時退回。 */
    public static DetectionConfig legacy(){
        DetectionConfig c=new DetectionConfig();
        c.cameraLongSide=640;c.twoStage=false;c.strictShots=false;c.staticFrames=0;c.autoBackboardMask=false;
        return c;
    }

    public static DetectionConfig load(InputStream... sources){
        DetectionConfig config=new DetectionConfig();
        for(InputStream in:sources){
            if(in==null)continue;
            Properties p=new Properties();
            try(Reader reader=new InputStreamReader(in,StandardCharsets.UTF_8)){p.load(reader);}catch(IOException ignored){continue;}
            config.apply(p);
        }
        return config;
    }

    /** 只套用認得的鍵；格式錯的值保留原值並記在 warnings。 */
    public final List<String> warnings=new ArrayList<>();
    public void apply(Properties p){
        for(String key:p.stringPropertyNames()){
            String value=p.getProperty(key).trim();
            try{
                java.lang.reflect.Field field=DetectionConfig.class.getField(key);
                Class<?> type=field.getType();
                if(type==int.class)field.setInt(this,Integer.parseInt(value));
                else if(type==float.class)field.setFloat(this,Float.parseFloat(value));
                else if(type==double.class)field.setDouble(this,Double.parseDouble(value));
                else if(type==boolean.class){
                    if(!value.equalsIgnoreCase("true")&&!value.equalsIgnoreCase("false"))throw new IllegalArgumentException(value);
                    field.setBoolean(this,Boolean.parseBoolean(value));
                }
                else if(type==String.class)field.set(this,value);
                else warnings.add("未知型別 "+key);
            }catch(NoSuchFieldException e){warnings.add("未知參數 "+key);}
            catch(Exception e){warnings.add("格式錯誤 "+key+"="+value);}
        }
        masks=parseMasks(ballMaskRects,warnings);
    }

    public record Rect(float x1,float y1,float x2,float y2){
        boolean contains(float nx,float ny){return nx>=x1&&nx<=x2&&ny>=y1&&ny<=y2;}
    }
    private List<Rect> masks=List.of();
    public List<Rect> masks(){return masks;}
    static List<Rect> parseMasks(String text,List<String> warnings){
        List<Rect> out=new ArrayList<>();
        if(text==null||text.isBlank())return List.of();
        for(String part:text.split(";")){
            if(part.isBlank())continue;
            String[] v=part.split(",");
            try{
                if(v.length!=4)throw new IllegalArgumentException();
                float a=Float.parseFloat(v[0].trim()),b=Float.parseFloat(v[1].trim()),c=Float.parseFloat(v[2].trim()),d=Float.parseFloat(v[3].trim());
                out.add(new Rect(Math.min(a,c),Math.min(b,d),Math.max(a,c),Math.max(b,d)));
            }catch(RuntimeException e){warnings.add("遮罩格式錯誤（要 x1,y1,x2,y2）："+part);}
        }
        return List.copyOf(out);
    }

    public String summary(){
        return String.format(Locale.US,"twoStage=%s camera=%d roiEvery=%d strict=%s masks=%d static=%d/%.1fs above=%d below=%d speed=%.0frim/s",
            twoStage,cameraLongSide,roiEveryNFrames,strictShots,masks.size(),staticFrames,staticMinSeconds,minAboveFrames,minBelowFrames,maxBallSpeedRimsPerSec);
    }
}
