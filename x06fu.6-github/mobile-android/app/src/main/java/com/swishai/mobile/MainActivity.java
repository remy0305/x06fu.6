package com.swishai.mobile;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.Size;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*;
import androidx.camera.core.resolutionselector.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.camera.view.transform.*;
import androidx.core.content.ContextCompat;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@androidx.annotation.OptIn(markerClass = androidx.camera.view.TransformExperimental.class)
public class MainActivity extends ComponentActivity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService cameraWorker=Executors.newSingleThreadExecutor();
    /** image = 追蹤用（長邊 trackingLongSide）；hires = 相機高解析度原圖（兩段式關閉或相機本身就小時為 null）。 */
    private record BallFrame(Bitmap image,Bitmap hires,OutputTransform source,double time,int token,int binding,long receivedNanos) {
        void close(){if(!image.isRecycled())image.recycle();if(hires!=null&&hires!=image&&!hires.isRecycled())hires.recycle();}
        int sourceWidth(){return hires==null?image.getWidth():hires.getWidth();}
        int sourceHeight(){return hires==null?image.getHeight():hires.getHeight();}
    }
    private final LatestFrameBuffer<BallFrame> frames=new LatestFrameBuffer<>(BallFrame::close);
    private final AtomicBoolean ballBusy=new AtomicBoolean(); // lane 0 (CPU) busy
    // 1.8: a second inference lane (Vulkan GPU) works on a different frame at the same time. Results
    // are applied to the engine on `worker` strictly in dispatch order, so judging sees frames in time order.
    private final AtomicBoolean gpuBusy=new AtomicBoolean();
    private final ExecutorService[] laneExec={Executors.newSingleThreadExecutor(r->new Thread(r,"lane-cpu")),Executors.newSingleThreadExecutor(r->new Thread(r,"lane-gpu"))};
    private final java.util.concurrent.atomic.AtomicLong dispatchSeq=new java.util.concurrent.atomic.AtomicLong();
    private long applySeq;private final TreeMap<Long,Runnable> ready=new TreeMap<>(); // touched on worker only
    private volatile AnalysisEngine.Detection focusHoop,focusCandidate,focusLastHoop,focusShooter;private volatile List<AnalysisEngine.Point> focusTrail=List.of();
    private final java.util.concurrent.atomic.AtomicInteger dispatchCount=new java.util.concurrent.atomic.AtomicInteger();
    private volatile double gpuDetMs;
    private record Prepared(List<AnalysisEngine.Detection> detections,HoopFocus.Region focus,boolean fullView,int lane) {}
    private boolean dualLanes(){Detector d=detector;return d!=null&&d.isNcnn()&&d.hasGpuLane();}
    private boolean lanesBusy(){return ballBusy.get()&&(!dualLanes()||gpuBusy.get());}
    private final ExecutorService poseWorker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean poseBusy=new AtomicBoolean();
    private record PoseFrame(double time,int width,int height,Detector.Result result) {}
    private volatile PoseFrame latestPose;
    private double lastPoseSchedule=-100,lastDiagnostic=-100;
    private double previousCapture=-100;
    private volatile double captureFps;
    private final ArrayDeque<Double> completionTimes=new ArrayDeque<>();
    // 1.9：參數在 onCreate 由 assets/detection.properties 與手機上的覆寫檔填入（見 DetectionConfig）。
    private final DetectionConfig detectionConfig=DetectionConfig.defaults();
    private final AnalysisEngine engine=new AnalysisEngine(detectionConfig);
    final LiveCameraMetrics liveMetrics=new LiveCameraMetrics();
    private String selectedBackend;
    private final CameraSession session=new CameraSession();
    private volatile Detector detector;
    private ProcessCameraProvider provider;
    private ImageAnalysis analysis;
    private Preview live;
    private androidx.camera.core.Camera camera;
    private PreviewView preview;
    private OverlayView overlay;
    private TextView status,anglesText,statistics;
    private Button start,retry,backendSwitch,spotButton;
    // 1.10 出手位置：訓練中「目前位置」，之後出手的每一球都記在這個位置（練完可在報告逐球修改）。
    private volatile ShotSpot.Spot currentSpot;
    private final List<ShotSpot.Spot> shotSpots=new ArrayList<>(); // 只在 worker 執行緒使用，索引 = 第幾球 - 1
    private LinearLayout root,controls;
    private FrameLayout display;
    private ScrollView controlScroll;
    private ActivityResultLauncher<String> permission;
    private AppLog log;
    private ShotTraceLog shotTrace;
    private volatile boolean destroyed=false,showSkeleton=true,showAngles=true;
    private boolean askingPermission=false,askedPermission=false,binding=false;
    private volatile int bindingGeneration;
    private final Handler recovery=new Handler(Looper.getMainLooper());
    private boolean recoveryQueued;
    private int recoveryAttempts;
    private String failure="";
    private double lastAnalysis=-100,measureStart;
    private int completed;
    private volatile int initializedToken=-1;
    private Thread.UncaughtExceptionHandler previousHandler,diagnosticHandler;
    private TrainingStore trainingStore;
    private TrainingStore.Player selectedPlayer;
    private volatile long trainingId;
    private long persistedTrainingId;
    private int persistedShots=-1,persistedMade=-1;
    private volatile boolean trainingBusy;
    private boolean trainingAvailable;
    private Button playerButton,saveTraining,historyButton,resetButton;
    private TextView todaySummary;
    private TrainingProgress trainingProgress;
    private volatile AnalysisRecorder recorder;
    private volatile OverlayView.Frame recordedOverlay;
    private record Counts(int shots,int made) {}
    private volatile Counts liveCounts=new Counts(0,0);
    // Shot and make counting (ported from basketball-shot-analysis): follows hold → flight → rim over many
    // frames, so the same video gives the same count. Runs on `worker` only.
    private final ShotJudge judge=new ShotJudge();
    private volatile List<AnalysisEngine.Joint> judgeBody;private volatile double judgeBodyTime=-100;
    private android.media.ToneGenerator goalSound;
    private TextView goalReadout;
    private boolean showDiagnostics;
    // 1.6 borderless training screen: camera fills the display; one translucent settings button.
    private TextView framingChip,hudCounts,notice;private ImageButton settingsButton;private boolean drawerOpen,showHud;
    private volatile Float framingRim;private volatile int framingW,framingH;private long goodSince=-1;
    private volatile float rimCx=-1,rimCy=-1;private long lastAutoFocus,lastTapFocus;
    // 1.7.1 per-stage timing (ms, smoothed) logged with the 2 s tracking line.
    private volatile double convMs,recMs,detMs,engMs,poseMs;private volatile int skippedFrames,convertedFrames;private volatile long lastRecordOffer;
    private static double ema(double old,double now){return old==0?now:.8*old+.2*now;}
    private long persistedSecond=-1;
    private boolean autoStart,leaving;
    private final Handler ticker=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){
        if(destroyed)return;
        if(trainingProgress!=null&&trainingId!=0&&!trainingBusy){
            trainingProgress.running(session.frameToken()>=0,SystemClock.elapsedRealtime());
            Counts counts=liveCounts;if(trainingProgress.observe(counts.shots(),counts.made(),SystemClock.elapsedRealtime()))goalReached();
            updateGoalReadout();worker.execute(()->{try{persistTraining();}catch(RuntimeException e){runOnUiThread(()->{if(!destroyed){stopAnalysis("儲存失敗，請結束並重試儲存。");trainingError(e);}});}});
        }
        ticker.postDelayed(this,500);
    }};

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){@Override public void handleOnBackPressed(){leaveTraining();}});
        selectedBackend=getPreferences(MODE_PRIVATE).getString("inference_backend",Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a")?"NCNN_FP16_CPU":"CPU4");
        if(!selectedBackend.equals("NCNN_FP16_CPU"))selectedBackend="CPU4";
        log=new AppLog(this);
        shotTrace=new ShotTraceLog(this);
        log.write("Activity create; device="+Build.MANUFACTURER+" "+Build.MODEL+" Android="+Build.VERSION.SDK_INT,null);
        previousHandler=Thread.getDefaultUncaughtExceptionHandler();
        diagnosticHandler=(thread,error)->{log.write("Uncaught failure on "+thread.getName(),error);if(previousHandler!=null)previousHandler.uncaughtException(thread,error);};
        Thread.setDefaultUncaughtExceptionHandler(diagnosticHandler);
        permission=registerForActivityResult(new ActivityResultContracts.RequestPermission(),granted->{
            askingPermission=false;session.permission(granted);log.write("Camera permission result="+granted,null);
            if(granted){failure="";ensureCamera();}else{failure="相機權限未允許，請按重試授權。";renderControls();}
        });
        trainingStore=new TrainingStore(this);
        autoStart=getIntent().getBooleanExtra("auto_start",true)&&getIntent().getLongExtra("player_id",0)>0;
        trainingProgress=new TrainingProgress(new TrainingGoal(getIntent().getIntExtra("goal_shots",0),getIntent().getIntExtra("goal_made",0),getIntent().getIntExtra("goal_seconds",0),getIntent().getBooleanExtra("goal_all",true)));
        loadDetectionConfig();
        buildUi();initializeTraining();loadModels();ticker.post(tick);
    }
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(Color.WHITE);v.setTypeface(Typeface.create("sans-serif-rounded",Typeface.NORMAL));v.setPadding(dp(12),dp(4),dp(12),dp(4));return v;}
    private void buildUi(){
        root=new LinearLayout(this);root.setBackgroundColor(IslandUi.OCEAN);setContentView(root);
        controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        controlScroll=new ScrollView(this);controlScroll.setFillViewport(false);controlScroll.addView(controls);
        // 1.6.1: true full screen. System bars hidden (swipe shows them briefly); content under the cutout.
        root.setOnApplyWindowInsetsListener((v,insets)->{root.setPadding(0,0,0,0);return insets;});
        hideSystemBars();
        LinearLayout playerRow=new LinearLayout(this);
        playerButton=new Button(this);playerButton.setId(R.id.select_player);playerButton.setAllCaps(false);playerButton.setText("＋ 新增／選擇球員");
        historyButton=new Button(this);historyButton.setId(R.id.training_history);historyButton.setText("回球員首頁");
        playerRow.addView(playerButton,new LinearLayout.LayoutParams(0,dp(56),1));playerRow.addView(historyButton,new LinearLayout.LayoutParams(0,dp(56),1));controls.addView(playerRow);
        playerButton.setOnClickListener(v->leaveTraining());historyButton.setOnClickListener(v->leaveTraining());
        todaySummary=text("",14);todaySummary.setId(R.id.today_summary);todaySummary.setVisibility(View.GONE);controls.addView(todaySummary);
        goalReadout=text("",15);controls.addView(goalReadout);updateGoalReadout();
        statistics=text("投籃 0　進球 0　命中率 0.0%",18);statistics.setId(R.id.statistics);controls.addView(statistics);
        status=text("正在載入本機模型…",15);status.setId(R.id.analysis_status);controls.addView(status);
        display=new FrameLayout(this);
        preview=new PreviewView(this);preview.setId(R.id.camera_preview);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        display.addView(preview,new FrameLayout.LayoutParams(-1,-1));
        overlay=new OverlayView(this);overlay.onFailure=error->{log.write("Overlay drawing failure; continuing analysis",error);overlay.clear();failure=message("疊加畫面暫時失敗，分析持續執行",error);renderControls();};display.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        overlay.onPresented=frame->liveMetrics.draw(overlay.receivedNanos,SystemClock.elapsedRealtimeNanos());
        overlay.setId(R.id.camera_overlay);
        preview.getPreviewStreamState().observe(this,stream->{
            if(stream==PreviewView.StreamState.STREAMING&&session.isForeground()&&analysis!=null){
                session.preview(true);
                recoveryAttempts=0;failure="";resumeAnalysis();
                renderControls();
            }else if(stream==PreviewView.StreamState.IDLE&&session.previewReady()){
                boolean wasRunning=session.analyzing();session.preview(false);
                if(wasRunning){worker.execute(engine::clearTemporal);overlay.clear();}
                scheduleCameraRecovery();renderControls();
            }
        });
        anglesText=text("手肘內角：無法確認　前臂仰角：無法確認\n出手瞬間：無法確認（皆為畫面中的二維角度）",14);
        anglesText.setId(R.id.angle_readout);controls.addView(anglesText);
        LinearLayout switches=new LinearLayout(this);
        CheckBox skeleton=new CheckBox(this);skeleton.setId(R.id.show_skeleton);skeleton.setText("顯示骨架");skeleton.setTextColor(Color.WHITE);skeleton.setTextSize(16);skeleton.setChecked(true);
        CheckBox angles=new CheckBox(this);angles.setId(R.id.show_angles);angles.setText("顯示角度");angles.setTextColor(Color.WHITE);angles.setTextSize(16);angles.setChecked(true);
        switches.addView(skeleton,new LinearLayout.LayoutParams(0,dp(48),1));switches.addView(angles,new LinearLayout.LayoutParams(0,dp(48),1));controls.addView(switches);
        showSkeleton=getPreferences(MODE_PRIVATE).getBoolean("show_skeleton",false);showAngles=getPreferences(MODE_PRIVATE).getBoolean("show_angles",false);
        skeleton.setChecked(showSkeleton);angles.setChecked(showAngles);overlay.skeleton=showSkeleton;anglesText.setVisibility(showAngles?View.VISIBLE:View.GONE);
        skeleton.setOnCheckedChangeListener((b,value)->{showSkeleton=value;getPreferences(MODE_PRIVATE).edit().putBoolean("show_skeleton",value).apply();overlay.skeleton=value;overlay.invalidate();log.write("Skeleton="+value+" Pose needed="+PoseSelection.needsPose(showSkeleton,showAngles),null);});
        angles.setOnCheckedChangeListener((b,value)->{showAngles=value;getPreferences(MODE_PRIVATE).edit().putBoolean("show_angles",value).apply();anglesText.setVisibility(value?View.VISIBLE:View.GONE);log.write("Angles="+value+" Pose needed="+PoseSelection.needsPose(showSkeleton,showAngles),null);});
        LinearLayout buttons=new LinearLayout(this);buttons.setPadding(dp(8),0,dp(8),dp(6));
        start=new Button(this);start.setId(R.id.start_analysis);start.setText("開始分析");start.setTextSize(18);
        Button reset=new Button(this);reset.setId(R.id.reset_statistics);reset.setText("重開一輪");reset.setTextSize(18);
        resetButton=reset;
        buttons.addView(start,new LinearLayout.LayoutParams(0,dp(60),1));buttons.addView(reset,new LinearLayout.LayoutParams(0,dp(60),1));controls.addView(buttons);
        start.setOnClickListener(v->{if(session.analyzing())stopAnalysis("暫停中 · 錄影繼續，訓練計時與 AI 計數暫停。");else beginAnalysis();});
        reset.setOnClickListener(v->{
            if(trainingId==0){resetStats();return;}
            new AlertDialog.Builder(this).setTitle("結束這輪並重新開始？").setMessage("目前成績與影片會先儲存，返回球員首頁後可開始新一輪。")
                .setNegativeButton("取消",null).setPositiveButton("儲存這輪",(d,w)->finishTraining()).show();
        });
        saveTraining=new Button(this);saveTraining.setId(R.id.save_training);saveTraining.setText("結束並儲存");saveTraining.setTextSize(18);
        controls.addView(saveTraining,new LinearLayout.LayoutParams(-1,dp(56)));
        saveTraining.setOnClickListener(v->finishTraining());
        retry=new Button(this);retry.setId(R.id.retry_analysis);retry.setText("重試");retry.setTextSize(16);retry.setVisibility(View.GONE);controls.addView(retry,new LinearLayout.LayoutParams(-1,dp(48)));
        retry.setOnClickListener(v->retry());
        backendSwitch=new Button(this);backendSwitch.setId(R.id.inference_backend);backendSwitch.setTextSize(14);controls.addView(backendSwitch,new LinearLayout.LayoutParams(-1,dp(48)));backendSwitch.setVisibility(View.GONE);
        Button advanced=new Button(this);advanced.setId(R.id.advanced_settings);advanced.setText("進階推論設定");advanced.setTextSize(12);controls.addView(advanced,new LinearLayout.LayoutParams(-1,dp(48)));advanced.setOnClickListener(v->{showDiagnostics=!showDiagnostics;backendSwitch.setVisibility(showDiagnostics?View.VISIBLE:View.GONE);resetButton.setVisibility(showDiagnostics?View.VISIBLE:View.GONE);});
        spotButton=new Button(this);spotButton.setTextSize(16);
        currentSpot=loadSpot();refreshSpotButton();
        spotButton.setOnClickListener(v->CourtPickerView.pick(this,"我現在的出手位置",currentSpot,List.of(),p->{currentSpot=p;saveSpotPref(p);refreshSpotButton();},
            currentSpot==null?null:()->{currentSpot=null;saveSpotPref(null);refreshSpotButton();}));
        backendSwitch.setOnClickListener(v->{
            if(session.analyzing()||session.isLoading())return;
            selectedBackend=selectedBackend.equals("NCNN_FP16_CPU")?"CPU4":"NCNN_FP16_CPU";
            getPreferences(MODE_PRIVATE).edit().putString("inference_backend",selectedBackend).apply();
            log.write("Inference backend requested="+selectedBackend,null);loadModels();
        });
        controls.removeView(saveTraining);buttons.removeView(reset);buttons.addView(saveTraining,new LinearLayout.LayoutParams(0,dp(60),1));controls.removeView(buttons);controls.addView(buttons,4);controls.addView(reset,new LinearLayout.LayoutParams(-1,dp(52)));reset.setVisibility(View.GONE);
        controls.addView(spotButton,controls.indexOfChild(buttons)+1,new LinearLayout.LayoutParams(-1,dp(52)));
        for(Button button:new Button[]{playerButton,historyButton,start,reset,saveTraining,retry,backendSwitch,advanced,spotButton}){button.setAllCaps(false);button.setTextColor(IslandUi.INK);button.setBackground(IslandUi.round(button==start||button==saveTraining?IslandUi.ORANGE:IslandUi.BLUE,dp(16)));LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)button.getLayoutParams();p.setMargins(dp(3),dp(3),dp(3),dp(3));button.setLayoutParams(p);}
        buildOverlayChrome();
        arrangeScreen(getResources().getConfiguration());
    }

    private void hideSystemBars(){
        Window window=getWindow();androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false);
        if(Build.VERSION.SDK_INT>=28){WindowManager.LayoutParams a=window.getAttributes();a.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;window.setAttributes(a);}
        androidx.core.view.WindowInsetsControllerCompat bars=androidx.core.view.WindowCompat.getInsetsController(window,window.getDecorView());
        bars.setSystemBarsBehavior(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus&&!destroyed)hideSystemBars();}
    private TextView floating(int size){TextView v=text("",size);v.setShadowLayer(dp(3),0,dp(1),0xCC000000);return v;}
    private void buildOverlayChrome(){
        CheckBox hud=new CheckBox(this);hud.setText("畫面上顯示投進數");hud.setTextColor(Color.WHITE);hud.setTextSize(16);
        showHud=getPreferences(MODE_PRIVATE).getBoolean("show_hud_v2",true);hud.setChecked(showHud);
        hud.setOnCheckedChangeListener((b,value)->{showHud=value;getPreferences(MODE_PRIVATE).edit().putBoolean("show_hud_v2",value).apply();hudCounts.setVisibility(value?View.VISIBLE:View.GONE);});
        controls.addView(hud,2,new LinearLayout.LayoutParams(-1,dp(48)));
        // Same translucent pill as the settings button: no frame, readable over any court.
        hudCounts=text("",20);hudCounts.setTypeface(Typeface.create("sans-serif-rounded",Typeface.BOLD));hudCounts.setVisibility(showHud?View.VISIBLE:View.GONE);
        hudCounts.setGravity(Gravity.CENTER_VERTICAL);hudCounts.setMinHeight(dp(48));hudCounts.setPadding(dp(18),0,dp(18),0);
        GradientDrawable hudPill=new GradientDrawable();hudPill.setCornerRadius(dp(24));hudPill.setColor(0x47000000);hudCounts.setBackground(hudPill);
        FrameLayout.LayoutParams hudAt=new FrameLayout.LayoutParams(-2,dp(48),Gravity.TOP|Gravity.START);hudAt.setMargins(dp(40),dp(10),0,0);display.addView(hudCounts,hudAt);
        framingChip=text("",14);framingChip.setVisibility(View.GONE);framingChip.setPadding(dp(12),dp(6),dp(12),dp(6));
        FrameLayout.LayoutParams chip=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);chip.topMargin=dp(12);display.addView(framingChip,chip);
        notice=floating(15);notice.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams bottom=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);bottom.bottomMargin=dp(12);display.addView(notice,bottom);
        settingsButton=new ImageButton(this);settingsButton.setContentDescription("設定");settingsButton.setImageResource(android.R.drawable.ic_menu_preferences);
        GradientDrawable round=new GradientDrawable();round.setShape(GradientDrawable.OVAL);round.setColor(0x47000000);settingsButton.setBackground(round);
        FrameLayout.LayoutParams gear=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.END);gear.setMargins(0,dp(10),dp(10),0);display.addView(settingsButton,gear);
        settingsButton.setOnClickListener(v->setDrawer(!drawerOpen));
        controlScroll.setBackgroundColor(0xEB0B2F45);controlScroll.setVisibility(View.GONE);display.addView(controlScroll);
        // 1.7: compact drawer. Counts already float on screen, so the drawer drops them; it scrolls when full.
        statistics.setVisibility(View.GONE);controlScroll.setVerticalScrollBarEnabled(true);controls.setPadding(dp(8),dp(8),dp(8),dp(16));
        compact(controls);
        settingsButton.bringToFront();
    }
    private void compact(ViewGroup group){
        for(int i=0;i<group.getChildCount();i++){View v=group.getChildAt(i);
            if(v instanceof Button||v instanceof CheckBox){((TextView)v).setTextSize(12);((TextView)v).setPadding(dp(4),0,dp(4),0);ViewGroup.LayoutParams p=v.getLayoutParams();if(p!=null&&p.height>0){p.height=dp(40);v.setLayoutParams(p);}if(v instanceof Button){v.setMinimumHeight(dp(40));((Button)v).setMinHeight(dp(40));}}
            else if(v instanceof TextView)((TextView)v).setTextSize(Math.min(11,((TextView)v).getTextSize()/getResources().getDisplayMetrics().scaledDensity));
            else if(v instanceof ViewGroup){ViewGroup.LayoutParams p=v.getLayoutParams();if(p!=null&&p.height>dp(40)){p.height=dp(40);v.setLayoutParams(p);}if(v instanceof LinearLayout row&&row.getOrientation()==LinearLayout.HORIZONTAL&&group==controls){row.setOrientation(LinearLayout.VERTICAL);if(p!=null){p.height=ViewGroup.LayoutParams.WRAP_CONTENT;v.setLayoutParams(p);}for(int k=0;k<row.getChildCount();k++){LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(40));cp.setMargins(0,dp(2),0,dp(2));row.getChildAt(k).setLayoutParams(cp);}}compact((ViewGroup)v);}
        }
    }
    private void setDrawer(boolean open){drawerOpen=open;controlScroll.setVisibility(open?View.VISIBLE:View.GONE);settingsButton.bringToFront();syncNotice();}
    private void syncNotice(){
        if(notice==null)return;
        boolean normal=failure.isEmpty()&&session.analyzing();
        notice.setText(status.getText());notice.setVisibility(normal||drawerOpen?View.GONE:View.VISIBLE);
    }
    private void updateFraming(){
        if(framingChip==null)return;
        if(!session.analyzing()){framingChip.setVisibility(View.GONE);return;}
        FramingAdvice.Advice advice=FramingAdvice.of(framingRim,framingW,framingH);
        long now=SystemClock.elapsedRealtime();
        if(advice.level()!=FramingAdvice.Level.GOOD)goodSince=-1;else if(goodSince<0)goodSince=now;
        boolean hide=advice.level()==FramingAdvice.Level.GOOD&&now-goodSince>3000;
        framingChip.setVisibility(hide?View.GONE:View.VISIBLE);framingChip.setText(advice.text());
        int bg,fg;switch(advice.level()){
            case TOO_FAR->{bg=0xE6FCE4E4;fg=0xFF7A1C1C;}
            case USABLE->{bg=0xE6FDF0D5;fg=0xFF6B4206;}
            case GOOD->{bg=0xE6E3F3E7;fg=0xFF1F5130;}
            default->{bg=0x99000000;fg=Color.WHITE;}
        }
        GradientDrawable pill=new GradientDrawable();pill.setCornerRadius(dp(14));pill.setColor(bg);framingChip.setBackground(pill);framingChip.setTextColor(fg);
    }

    private void arrangeScreen(Configuration config){
        root.removeAllViews();
        boolean landscape=config.orientation==Configuration.ORIENTATION_LANDSCAPE;
        root.setOrientation(landscape?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        root.addView(display,new LinearLayout.LayoutParams(-1,-1));
        controlScroll.setLayoutParams(landscape?new FrameLayout.LayoutParams(dp(150),-1,Gravity.END):new FrameLayout.LayoutParams(-1,Math.round(getResources().getDisplayMetrics().heightPixels*.25f),Gravity.BOTTOM));
    }

    /** 先讀 APK 內預設，再讀手機 Android/data/com.swishai.mobile/files/detection.properties 覆寫。 */
    private void loadDetectionConfig(){
        try(java.io.InputStream in=getAssets().open("detection.properties")){
            Properties p=new Properties();p.load(new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8));detectionConfig.apply(p);
        }catch(Exception error){log.write("detection.properties (assets) unreadable; using built-in defaults",error);}
        java.io.File dir=getExternalFilesDir(null),override=dir==null?null:new java.io.File(dir,"detection.properties");
        if(override!=null&&override.isFile()){
            try(java.io.InputStream in=new java.io.FileInputStream(override)){
                Properties p=new Properties();p.load(new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8));detectionConfig.apply(p);
                log.write("Detection override applied: "+override.getAbsolutePath(),null);
            }catch(Exception error){log.write("Detection override unreadable: "+override,error);}
        }
        for(String warning:detectionConfig.warnings)log.write("Detection config warning: "+warning,null);
        log.write("Detection config "+detectionConfig.summary(),null);
    }
    private int trackingWidth(Bitmap hires){int l=Math.max(hires.getWidth(),hires.getHeight());return l<=detectionConfig.trackingLongSide?hires.getWidth():Math.max(1,Math.round(hires.getWidth()*(float)detectionConfig.trackingLongSide/l));}
    private int trackingHeight(Bitmap hires){int l=Math.max(hires.getWidth(),hires.getHeight());return l<=detectionConfig.trackingLongSide?hires.getHeight():Math.max(1,Math.round(hires.getHeight()*(float)detectionConfig.trackingLongSide/l));}

    private void loadModels(){
        if(session.isLoading())return;
        session.loading();failure="";renderControls();log.write("Model loading",null);
        overlay.clear();
        worker.execute(()->{
            try{
                if(detector!=null){detector.close();detector=null;}
                engine.clearTemporal();judge.clearTemporal();judgeBody=null;latestPose=null;
                Detector.preferGpuPose=detectionConfig.poseOnGpu;
                Detector next=new Detector(getApplicationContext(),selectedBackend);
                if(next.isNcnn()&&detectionConfig.gpuDetectLane)next.tryGpuLane();log.write("Inference lanes: "+next.laneReport+" pose="+next.poseDelegate,null);
                if(destroyed){next.close();return;}
                detector=next;
                runOnUiThread(()->{if(destroyed)return;session.loaded();log.write("Models ready backend="+next.backendName()+" input="+next.resolution,null);resumeAnalysis();renderControls();});
            }catch(Throwable error){
                log.write("Model load failed",error);
                runOnUiThread(()->{if(destroyed)return;session.modelFailed();failure=message("模型載入失敗",error);renderControls();});
            }
        });
    }

    private boolean hasPermission(){return ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    private void requestPermission(boolean manual){
        if(!session.isForeground()||destroyed||askingPermission)return;
        boolean granted=hasPermission();session.permission(granted);
        if(granted){ensureCamera();return;}
        if(manual&&askedPermission&&!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)){
            status.setText("請在系統設定允許相機，再返回此畫面。");
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));return;
        }
        if(!askedPermission||manual){askingPermission=true;askedPermission=true;log.write("Request camera permission",null);permission.launch(Manifest.permission.CAMERA);}
        renderControls();
    }

    private void ensureCamera(){
        if(!session.isForeground()||destroyed||!hasPermission()||binding||analysis!=null)return;
        binding=true;int request=++bindingGeneration;renderControls();log.write("Camera provider requested; generation="+request,null);
        ListenableFuture<ProcessCameraProvider> future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{
            if(destroyed||request!=bindingGeneration||!session.isForeground())return;
            try{provider=future.get();preview.post(()->bindCamera(request));}
            catch(Throwable error){cameraFailure(request,error);}
        },ContextCompat.getMainExecutor(this));
    }

    private void bindCamera(int request){
        if(destroyed||request!=bindingGeneration||!session.isForeground())return;
        try{
            if(preview.getWidth()==0||preview.getHeight()==0||preview.getDisplay()==null){preview.postDelayed(()->bindCamera(request),60);return;}
            int rotation=preview.getDisplay().getRotation();
            live=new Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_16_9).setTargetRotation(rotation).setTargetFrameRate(new android.util.Range<>(30,30)).build();
            live.setSurfaceProvider(preview.getSurfaceProvider());
            // Full-screen fill (user's choice A): 16:9 analysis (640x360) covers everything the
            // FILL_CENTER preview shows plus a margin above and below; replay thresholds used 640x360.
            // 1.9 兩段式：相機分析改用高解析度（預設長邊 1280），整張縮到 640 追蹤，籃框 ROI 從原圖裁。
            int cameraLong=detectionConfig.twoStage?Math.max(detectionConfig.trackingLongSide,detectionConfig.cameraLongSide):detectionConfig.trackingLongSide;
            ResolutionSelector analysisSize=new ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(new ResolutionStrategy(new Size(cameraLong,cameraLong*9/16),ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .setResolutionFilter((sizes,degrees)->{List<Size> small=new ArrayList<>();for(Size size:sizes)if(size.getWidth()<=cameraLong&&size.getHeight()<=cameraLong)small.add(size);return small.isEmpty()?sizes:small;}).build();
            analysis=new ImageAnalysis.Builder().setResolutionSelector(analysisSize).setTargetRotation(rotation)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
            analysis.setAnalyzer(cameraWorker,image->analyzeFrame(image,request));
            UseCaseGroup.Builder group=new UseCaseGroup.Builder().addUseCase(live).addUseCase(analysis);
            // No shared viewport: the full-screen preview is wider than the 4:3 sensor, and a viewport
            // would crop the analysed frame to the screen's shape. Overlay mapping uses OutputTransform.
            CameraSelector selector=detectionConfig.ultraWide?widestBackCamera(provider):CameraSelector.DEFAULT_BACK_CAMERA;
            camera=provider.bindToLifecycle(this,selector,group.build());
            if(detectionConfig.ultraWide)useWidestZoom(camera);
            preview.setOnTouchListener((v,e)->{
                if(e.getAction()!=MotionEvent.ACTION_UP||camera==null)return true;
                lastTapFocus=SystemClock.elapsedRealtime();focusAt(e.getX(),e.getY(),"tap");v.performClick();return true;
            });
            camera.getCameraInfo().getCameraState().observe(this,value->{
                if(request!=bindingGeneration||destroyed||!session.isForeground())return;
                if(value.getError()!=null)cameraFailure(request,new IllegalStateException("CameraX error code="+value.getError().getCode(),value.getError().getCause()));
            });
            binding=false;log.write("Preview and analyzer bound; rotation="+rotation+" viewport="+preview.getWidth()+"x"+preview.getHeight(),null);renderControls();
            preview.postDelayed(()->{if(!destroyed&&request==bindingGeneration&&session.isForeground()&&!session.previewReady())cameraFailure(request,new IllegalStateException("相機預覽未回應，請重試"));},15_000);
        }catch(Throwable error){cameraFailure(request,error);}
    }

    /** 1.11：後鏡頭中視角最寬的那顆（超廣角）。手機沒開放給其他 App 時只會看到主鏡頭，就用主鏡頭。 */
    @androidx.annotation.OptIn(markerClass=androidx.camera.camera2.interop.ExperimentalCamera2Interop.class)
    private CameraSelector widestBackCamera(ProcessCameraProvider provider){
        CameraInfo widest=null;double best=0;StringBuilder seen=new StringBuilder();
        for(CameraInfo info:provider.getAvailableCameraInfos()){
            try{
                if(info.getLensFacing()!=CameraSelector.LENS_FACING_BACK)continue;
                var c2=androidx.camera.camera2.interop.Camera2CameraInfo.from(info);
                float[] focal=c2.getCameraCharacteristic(android.hardware.camera2.CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                android.util.SizeF sensor=c2.getCameraCharacteristic(android.hardware.camera2.CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                if(focal==null||focal.length==0||sensor==null)continue;
                double fov=Math.toDegrees(2*Math.atan(sensor.getWidth()/(2*focal[0])));
                seen.append(c2.getCameraId()).append('=').append(String.format(Locale.US,"%.0f°",fov)).append(' ');
                if(fov>best){best=fov;widest=info;}
            }catch(RuntimeException ignored){}
        }
        log.write("Back cameras: "+seen+" -> widest "+String.format(Locale.US,"%.0f°",best),null);
        widestFov=best;
        return widest==null?CameraSelector.DEFAULT_BACK_CAMERA:widest.getCameraSelector();
    }
    private double widestFov;
    /** 同一顆邏輯鏡頭可縮到 0.5x 以下時（部分 Samsung），直接用最小倍率。 */
    private void useWidestZoom(androidx.camera.core.Camera c){
        ZoomState zoom=c.getCameraInfo().getZoomState().getValue();
        float min=zoom==null?1:zoom.getMinZoomRatio();
        if(min<.99f)c.getCameraControl().setZoomRatio(min);
        log.write(String.format(Locale.US,"Zoom min=%.2f applied=%s fov=%.0f",min,min<.99f,widestFov),null);
        String text=min<.99f||widestFov>=95?"已使用超廣角鏡頭":"這支手機沒有開放超廣角給 App，使用一般鏡頭";
        runOnUiThread(()->Toast.makeText(this,text,Toast.LENGTH_LONG).show());
    }
    private void cameraFailure(int request,Throwable error){
        if(request!=bindingGeneration||destroyed)return;
        log.write("Camera binding/runtime failure",error);releaseCamera();failure=message("相機暫時中斷，正在自動重試",error);scheduleCameraRecovery();renderControls();
    }

    private void scheduleCameraRecovery(){
        if(destroyed||!session.isForeground()||!hasPermission()||recoveryQueued)return;
        recoveryQueued=true;
        int delay=Math.min(10_000,1000*(1<<Math.min(recoveryAttempts++,3)));
        recovery.postDelayed(()->{
            recoveryQueued=false;
            if(destroyed||!session.isForeground()||!hasPermission()||session.previewReady())return;
            log.write("Automatic camera recovery",null);releaseCamera();ensureCamera();
        },delay);
    }

    private void beginAnalysis(){
        if(trainingBusy||!trainingAvailable)return;
        if(selectedPlayer==null){finish();return;}
        if(!session.canStart())return;
        try{if(trainingId==0)trainingId=trainingStore.start(selectedPlayer.id(),System.currentTimeMillis(),java.time.ZoneId.systemDefault(),trainingProgress.goal());if(recorder==null)recorder=new AnalysisRecorder(trainingStore.prepareVideo(trainingId));}
        catch(RuntimeException error){trainingError(error);return;}
        if(!session.start()){renderControls();return;}
        trainingProgress.running(true,SystemClock.elapsedRealtime());failure="";resumeAnalysis();renderControls();
    }

    private void resumeAnalysis(){
        int token=session.frameToken();
        if(token<0||token==initializedToken)return;
        overlay.clear();log.write("Initialize/resume continuous analysis token="+token,null);
        worker.execute(()->{
            if(!session.accepts(token))return;
            engine.clearTemporal();judge.clearTemporal();judgeBody=null;latestPose=null;lastPoseSchedule=-100;lastAnalysis=-100;completed=0;completionTimes.clear();liveMetrics.reset();measureStart=SystemClock.elapsedRealtime()/1000.;
            initializedToken=token;
        });
    }

    private void stopAnalysis(String text){
        if(trainingProgress!=null)trainingProgress.running(false,SystemClock.elapsedRealtime());
        session.stop();frames.clear();log.write("Stop inference; preview remains bound",null);
        worker.execute(()->{engine.clearTemporal();});overlay.clear();renderControls();status.setText(text);
    }

    private ShotSpot.Spot loadSpot(){
        var prefs=getPreferences(MODE_PRIVATE);if(!prefs.contains("spot_x"))return null;
        return new ShotSpot.Spot(prefs.getFloat("spot_x",0),prefs.getFloat("spot_y",0));
    }
    private void saveSpotPref(ShotSpot.Spot p){
        var e=getPreferences(MODE_PRIVATE).edit();if(p==null)e.remove("spot_x").remove("spot_y");else e.putFloat("spot_x",(float)p.x()).putFloat("spot_y",(float)p.y());e.apply();
    }
    private void refreshSpotButton(){if(spotButton!=null)spotButton.setText(currentSpot==null?"出手位置：未設定（點此設定）":"出手位置："+ShotSpot.label(currentSpot)+"　更改");}
    private void resetStats(){
        int token=session.reset();frames.clear();overlay.clear();log.write("Reset statistics generation="+token,null);
        statistics.setText("投籃 0　進球 0　命中率 0.0%");anglesText.setText("手肘內角：無法確認　前臂仰角：無法確認\n出手瞬間：無法確認");
        worker.execute(()->{engine.reset();judge.reset();shotSpots.clear();judgeBody=null;latestPose=null;liveMetrics.reset();initializedToken=token;});
    }

    private void initializeTraining(){
        try{
            trainingStore.recoverInterrupted();
            List<TrainingStore.Player> players=trainingStore.players();long selected=getIntent().getLongExtra("player_id",0);
            selectedPlayer=players.stream().filter(p->p.id()==selected).findFirst().orElse(selected>0||players.isEmpty()?null:players.get(0));
            trainingAvailable=true;refreshPlayerSummary();
        }catch(RuntimeException error){trainingAvailable=false;trainingError(error);}
        renderControls();
    }
    private void refreshPlayerSummary(){
        playerButton.setText(selectedPlayer==null?"返回選擇球員":"球員："+selectedPlayer.name());playerButton.setMaxLines(2);playerButton.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(selectedPlayer==null){todaySummary.setText("先選擇球員，再開始訓練。成績儲存在這支手機。");return;}
        String today=java.time.LocalDate.now().toString();
        var day=TrainingStats.days(trainingStore.results(selectedPlayer.id()),selectedPlayer.id()).stream().filter(d->d.date().equals(today)).findFirst().orElse(new TrainingStats.Day(today,0,0,0));
        todaySummary.setText("今日已存 · "+day.sessions()+" 輪\n"+TrainingStats.counts(day.shots(),day.made()));
    }
    private void finishTraining(){
        if(trainingBusy||trainingId==0)return;
        trainingBusy=true;stopAnalysis("正在儲存本輪訓練…");renderControls();
        long id=trainingId;
        // Queue behind the last inference so its final counts belong to the outgoing player.
        worker.execute(()->{
            try{
                trainingStore.update(id,judge.shots.size(),judge.made,System.currentTimeMillis(),trainingProgress);
                try{List<TrainingStore.ShotRecord> records=new ArrayList<>();
                    for(ShotJudge.Shot shot:judge.shots)records.add(new TrainingStore.ShotRecord(shot.id,shot.time,shot.outcome,null,"judge",shotPose.measure(shot.time)));
                    trainingStore.saveShotMetrics(id,records);
                    for(int i=0;i<judge.shots.size()&&i<shotSpots.size();i++)if(shotSpots.get(i)!=null)trainingStore.setShotSpot(id,judge.shots.get(i).id,shotSpots.get(i),"訓練時設定");
                }catch(RuntimeException error){log.write("Per-shot report not saved; totals kept",error);}
                shotPose.clear();
                String videoError="";AnalysisRecorder current=recorder;recorder=null;
                if(current!=null)try{current.close();}catch(RuntimeException error){videoError="影片錄製曾中斷，成績已保留，影片可能無法完整播放。";log.write("Finalize recording failed",error);}
                trainingStore.finish(id,true,System.currentTimeMillis());
                try{TrainingGallery.save(this,trainingStore,trainingStore.get(id));}
                catch(java.io.IOException|RuntimeException error){videoError+=(videoError.isEmpty()?"":"\n")+"成績與 App 原影片已保留；相簿副本未完成，請回首頁補存。";log.write("Gallery export failed",error);}
                String warning=videoError;engine.reset();judge.reset();shotSpots.clear();judgeBody=null;latestPose=null;liveMetrics.reset();
                trainingId=0;persistedTrainingId=0;persistedShots=persistedMade=-1;
                runOnUiThread(()->{
                    if(destroyed)return;trainingBusy=false;
                    statistics.setText("投籃 0　進球 0　命中率 0.0%");anglesText.setText("手肘內角：無法確認　前臂仰角：無法確認");
                    renderControls();
                    if(leaving||!session.isForeground()){finish();return;}
                    Intent history=new Intent(this,ShotReportActivity.class);history.putExtra("player_id",selectedPlayer.id());history.putExtra("result_id",id);history.putExtra("video_warning",warning);startActivity(history);finish();
                });
            }catch(RuntimeException error){runOnUiThread(()->{if(destroyed)return;trainingBusy=false;trainingError(error);renderControls();});}
        });
    }
    private void persistTraining(){
        long id=trainingId;int shots=judge.shots.size(),made=judge.made;
        long second=trainingProgress.elapsed(SystemClock.elapsedRealtime())/1000;
        if(id==0||(persistedTrainingId==id&&persistedShots==shots&&persistedMade==made&&persistedSecond==second))return;
        trainingStore.update(id,shots,made,System.currentTimeMillis(),trainingProgress);persistedTrainingId=id;persistedShots=shots;persistedMade=made;persistedSecond=second;
    }
    private void updateGoalReadout(){
        if(goalReadout==null||trainingProgress==null)return;
        goalReadout.setText("本輪目標："+trainingProgress.goal().description()+"\n實際訓練 "+TrainingGoal.duration(trainingProgress.elapsed(SystemClock.elapsedRealtime()))+(trainingProgress.reachedMs()>=0?"  ✓ 已達標 · 加練中":""));
    }
    private void goalReached(){
        if(destroyed)return;updateGoalReadout();Toast.makeText(this,"目標達成！繼續加練，成績會分段記錄。",Toast.LENGTH_LONG).show();
        try{android.media.ToneGenerator sound=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,100);goalSound=sound;sound.startTone(android.media.ToneGenerator.TONE_PROP_ACK,600);ticker.postDelayed(()->{if(goalSound==sound){sound.release();goalSound=null;}},900);}catch(RuntimeException e){log.write("Goal audio unavailable",e);}
    }
    private void leaveTraining(){leaving=true;if(trainingId!=0)finishTraining();else finish();}
    // 1.7: pose always runs, the per-shot report needs it; the skeleton is only drawn when switched on.
    private boolean needsPose(){return true;}
    private final ShotPose shotPose=new ShotPose();
    private void trainingError(RuntimeException error){
        log.write("Training storage failure; preserve current statistics",error);
        new AlertDialog.Builder(this).setTitle("訓練紀錄暫時無法讀寫").setMessage("請確認手機儲存空間。為避免遺失成績，請保留 App 並重試儲存；目前這輪不會自動清除。")
            .setPositiveButton("知道了",null).show();
    }

    private void analyzeFrame(ImageProxy image,int bindingToken){
        long received=SystemClock.elapsedRealtimeNanos();
        Bitmap full=null,cropped=null,upright=null,tracking=null;boolean transferred=false;int token=session.frameToken();
        try{
            if(bindingToken!=bindingGeneration||!session.isForeground()||trainingBusy||trainingId==0)return;
            double t=image.getImageInfo().getTimestamp()/1e9;
            liveMetrics.capture(t);
            double gap=t-previousCapture;previousCapture=t;
            if(gap>0&&gap<1)captureFps=captureFps==0?1/gap:.8*captureFps+.2/gap;else captureFps=0;
            // 1.7.1: the camera delivers up to 30 frames/s but the model takes one every ~150-250 ms.
            // Converting and rotating frames nobody uses stole CPU from inference; skip them unless
            // the ball worker is free or the 8 FPS recorder is due.
            boolean recorderDue=recorder!=null&&received-lastRecordOffer>=120_000_000L;
            if(!recorderDue&&(lanesBusy()||frames.pending())){skippedFrames++;return;}
            if(recorderDue)lastRecordOffer=received;
            long convStart=SystemClock.elapsedRealtimeNanos();convertedFrames++;
            ImageProxyTransformFactory factory=new ImageProxyTransformFactory();factory.setUsingCropRect(true);factory.setUsingRotationDegrees(true);
            OutputTransform source=factory.getOutputTransform(image);
            full=image.toBitmap();Rect crop=image.getCropRect();
            cropped=Bitmap.createBitmap(full,crop.left,crop.top,crop.width(),crop.height());
            Matrix rotation=new Matrix();rotation.postRotate(image.getImageInfo().getRotationDegrees());
            upright=Bitmap.createBitmap(cropped,0,0,cropped.getWidth(),cropped.getHeight(),rotation,true);
            int tw=trackingWidth(upright),th=trackingHeight(upright);
            tracking=tw==upright.getWidth()&&th==upright.getHeight()?upright:Bitmap.createScaledBitmap(upright,tw,th,true);
            convMs=ema(convMs,(SystemClock.elapsedRealtimeNanos()-convStart)/1e6);
            AnalysisRecorder recording=recorder;long recStart=SystemClock.elapsedRealtimeNanos();
            if(recording!=null){
                String progress="目標："+trainingProgress.goal().description()+"\n實際訓練 "+TrainingGoal.duration(trainingProgress.elapsed(SystemClock.elapsedRealtime()))+(trainingProgress.reachedMs()>=0?" · 已達標，加練中":"");
                Counts counts=liveCounts;recording.offer(tracking,recordedOverlay,!session.analyzing(),showSkeleton,selectedPlayer.name(),progress,counts.shots(),counts.made());
                if(recording.error()!=null){runOnUiThread(()->{if(!destroyed&&!trainingBusy){Toast.makeText(this,"錄影中斷，正在儲存成績。",Toast.LENGTH_LONG).show();finishTraining();}});return;}
                recMs=ema(recMs,(SystemClock.elapsedRealtimeNanos()-recStart)/1e6);
            }
            if(!session.accepts(token)||bindingToken!=bindingGeneration)return;
            frames.offer(new BallFrame(tracking,tracking==upright?null:upright,source,t,token,bindingToken,received));transferred=true;
            scheduleBall();
        }catch(Throwable error){log.write("Camera frame conversion failure; skipping frame",error);runOnUiThread(()->{if(!destroyed&&session.accepts(token)){failure=message("相機影格讀取失敗，正在繼續嘗試",error);renderControls();}});}
        finally{
            if(!transferred&&tracking!=null&&tracking!=upright&&!tracking.isRecycled())tracking.recycle();
            if(!transferred&&upright!=null&&!upright.isRecycled())upright.recycle();
            if(cropped!=null&&cropped!=upright&&!cropped.isRecycled())cropped.recycle();
            if(full!=null&&full!=cropped&&full!=upright&&!full.isRecycled())full.recycle();
            try{image.close();}catch(RuntimeException error){log.write("ImageProxy close failed",error);}
        }
    }

    private synchronized void scheduleBall(){
        if(destroyed){frames.clear();return;}
        tryLane(0);if(dualLanes())tryLane(1);
    }
    private void tryLane(int lane){
        AtomicBoolean busy=lane==0?ballBusy:gpuBusy;
        if(!frames.pending()||!busy.compareAndSet(false,true))return;
        BallFrame frame=frames.take();if(frame==null){busy.set(false);return;}
        long seq=dispatchSeq.getAndIncrement();
        try{laneExec[lane].execute(()->runLane(lane,seq,frame,busy));}
        catch(RejectedExecutionException error){busy.set(false);submitApply(seq,frame,null);}
    }
    /** Inference only; the judging engine is never touched off `worker`. */
    private void runLane(int lane,long seq,BallFrame frame,AtomicBoolean busy){
        Prepared prepared=null;
        try{
            Detector d=detector;int token=frame.token();
            if(!destroyed&&d!=null&&session.accepts(token)&&frame.binding()==bindingGeneration&&token==initializedToken){
                if(!d.isNcnn())prepared=new Prepared(null,null,false,-1); // ONNX backend: legacy single path in apply
                else{
                    AnalysisEngine.Detection hoop=focusHoop;int w=frame.image().getWidth(),h=frame.image().getHeight();
                    Bitmap hires=frame.hires()==null?frame.image():frame.hires();
                    List<TwoStage.Pass> plan=TwoStage.plan(detectionConfig,hoop,focusCandidate,focusLastHoop,TwoStage.ballTarget(focusTrail,focusShooter,frame.time()),focusTrail,frame.time(),w,h,hires.getWidth(),hires.getHeight(),dispatchCount.getAndIncrement());
                    long start=SystemClock.elapsedRealtimeNanos();
                    List<List<AnalysisEngine.Detection>> results=new ArrayList<>();
                    for(TwoStage.Pass pass:plan)results.add(d.detectLane(lane,pass.hires()?hires:frame.image(),pass.region()));
                    TwoStage.Combined combined=TwoStage.combine(plan,results,(float)hires.getWidth()/w,detectionConfig,hoop==null);
                    double ms=(SystemClock.elapsedRealtimeNanos()-start)/1e6;if(lane==0)detMs=ema(detMs,ms);else gpuDetMs=ema(gpuDetMs,ms);
                    prepared=new Prepared(combined.detections(),combined.focus(),combined.fullView(),lane);
                }
            }
        }catch(Throwable error){log.write("Lane "+lane+" inference failure; frame skipped",error);}
        finally{busy.set(false);submitApply(seq,frame,prepared);scheduleBall();}
    }
    private void submitApply(long seq,BallFrame frame,Prepared prepared){
        try{worker.execute(()->{
            ready.put(seq,()->{try{if(prepared!=null)processBall(frame,prepared);}finally{frame.close();}});
            while(!ready.isEmpty()&&ready.firstKey()<=applySeq){Runnable next=ready.pollFirstEntry().getValue();applySeq++;next.run();}
        });}catch(RejectedExecutionException error){frame.close();}
    }

    private void processBall(BallFrame frame,Prepared prepared){
        int token=frame.token(),bindingToken=frame.binding();double t=frame.time();
        try{
            if(destroyed||!session.accepts(token)||bindingToken!=bindingGeneration||token!=initializedToken||detector==null)return;
            if(t<=lastAnalysis)return;lastAnalysis=t;
            long began=SystemClock.elapsedRealtimeNanos();
            detector.resolution=detector.isNcnn()?NcnnRuntime.SIZE:LiveResolution.choose(detector.resolution,engine.recentHoop(t),engine.debug.above!=null);detector.analyzePose=false;
            boolean fullView;HoopFocus.Region focus;Detector.Result result;
            if(prepared.lane()>=0){fullView=prepared.fullView();focus=prepared.focus();result=new Detector.Result(prepared.detections(),null,List.of());}
            else{
                // ONNX 後備：同樣的兩段式計畫，依序推論。
                AnalysisEngine.Detection hoop=engine.recentHoop(t);int w=frame.image().getWidth(),h=frame.image().getHeight();
                Bitmap hires=frame.hires()==null?frame.image():frame.hires();
                List<TwoStage.Pass> plan=detectionConfig.twoStage?TwoStage.plan(detectionConfig,hoop,engine.hoopCandidate(t),engine.lastHoop(t,detectionConfig.lastHoopMemorySeconds),TwoStage.ballTarget(engine.trail,engine.shooterBox(t),t),engine.trail,t,w,h,hires.getWidth(),hires.getHeight(),dispatchCount.getAndIncrement()):List.of(new TwoStage.Pass(false,null,false));
                long detStart=SystemClock.elapsedRealtimeNanos();
                List<List<AnalysisEngine.Detection>> results=new ArrayList<>();
                for(TwoStage.Pass pass:plan)results.add(detector.detectRegion(pass.hires()?hires:frame.image(),t,pass.region()).detections());
                TwoStage.Combined combined=TwoStage.combine(plan,results,(float)hires.getWidth()/w,detectionConfig,hoop==null);
                fullView=combined.fullView();focus=combined.focus();result=new Detector.Result(combined.detections(),null,List.of());
                detMs=ema(detMs,(SystemClock.elapsedRealtimeNanos()-detStart)/1e6);
            }
            long engStart=SystemClock.elapsedRealtimeNanos();
            if(!session.accepts(token))return;
            if(needsPose()){
                schedulePose(frame.image(),result.detections(),t,token,bindingToken);
                PoseFrame cached=latestPose;
                if(cached!=null&&t-cached.time()>=0&&t-cached.time()<=.45&&cached.width()==frame.image().getWidth()&&cached.height()==frame.image().getHeight())
                    result=new Detector.Result(result.detections(),cached.result().arm(),cached.result().poses());
            }else latestPose=null;
            engine.update(result.detections(),result.arm(),t,frame.image().getWidth(),frame.image().getHeight(),fullView);
            engMs=ema(engMs,(SystemClock.elapsedRealtimeNanos()-engStart)/1e6);
            AnalysisEngine.Detection rim=engine.recentHoop(t);framingRim=rim==null?null:rim.width();framingW=frame.image().getWidth();framingH=frame.image().getHeight();
            if(rim!=null){rimCx=rim.x();rimCy=rim.y();}else rimCx=rimCy=-1;
            focusHoop=rim;focusShooter=engine.shooterBox(t);focusCandidate=engine.hoopCandidate(t);focusLastHoop=engine.lastHoop(t,detectionConfig.lastHoopMemorySeconds);focusTrail=List.copyOf(engine.trail);
            AnalysisEngine.Detection judgeBall=engine.trackedBall;
            if(judgeBall==null)for(AnalysisEngine.Detection d:engine.filtered)if(d.cls()==0&&d.confidence()>=.15&&(judgeBall==null||d.confidence()>judgeBall.confidence()))judgeBall=d;
            List<AnalysisEngine.Joint> body=judgeBody;double bodyAge=t-judgeBodyTime;
            List<String> engineOutcomes=null;
            if(detectionConfig.strictShots){engineOutcomes=new ArrayList<>(engine.shots.size());for(AnalysisEngine.Shot s:engine.shots)engineOutcomes.add(s.outcome);}
            if(detectionConfig.strictShots&&engine.gate.phase==ShotGate.Phase.ABOVE_DONE)judge.follow(t);
            judge.engine(t,engine.shots.size(),engine.made,engine.shots.isEmpty()?-1:engine.shots.get(engine.shots.size()-1).time,engineOutcomes);
            judge.update(t,judgeBall,rim,body!=null&&bodyAge>=0&&bodyAge<=.3?body:null);
            if(judge.shots.size()<shotSpots.size())shotSpots.clear();
            while(shotSpots.size()<judge.shots.size())shotSpots.add(currentSpot);
            Counts counts=new Counts(judge.shots.size(),judge.made);liveCounts=counts;
            if(trainingProgress.observe(counts.shots(),counts.made(),SystemClock.elapsedRealtime()))runOnUiThread(this::goalReached);
            try{persistTraining();}catch(RuntimeException error){
                runOnUiThread(()->{if(!destroyed){stopAnalysis("紀錄儲存失敗，已暫停。請重試「結束並儲存」。");trainingError(error);}});return;
            }
            liveMetrics.complete(frame.receivedNanos(),SystemClock.elapsedRealtimeNanos(),(SystemClock.elapsedRealtimeNanos()-began)/1e6);
            completed++;double now=SystemClock.elapsedRealtime()/1000.;completionTimes.add(now);while(!completionTimes.isEmpty()&&now-completionTimes.peekFirst()>2)completionTimes.removeFirst();
            double fps=completionTimes.size()<2?0:(completionTimes.size()-1)/Math.max(.001,now-completionTimes.peekFirst());
            shotTrace.frame(engine,result.detections(),t,token,bindingToken,frame.image().getWidth(),frame.image().getHeight(),fps,captureFps,(SystemClock.elapsedRealtimeNanos()-began)/1e6,focus,detector.resolution,detector.backendName(),showSkeleton,showAngles);
            if(t-lastDiagnostic>=2){
                lastDiagnostic=t;int balls=0,baskets=0;
                for(AnalysisEngine.Detection d:result.detections()){if(d.cls()==0&&d.confidence()>=.15)balls++;if(d.cls()==3&&d.confidence()>=.5)baskets++;}
                var metrics=liveMetrics.sample();
                log.write(String.format(Locale.US,"Tracking backend=%s input=%d fps=%.1f camera=%.1f draw=%.1f callback_to_draw_ms=%.1f image=%dx%d ball=%d hoop=%d points=%d shots=%d made=%d judge=%d/%d %s reason=%s | lanes=%s stage_ms conv=%.0f rec=%.0f det_cpu=%.0f det_gpu=%.0f eng=%.0f pose=%.0f converted=%d skipped=%d",detector.backendName(),detector.resolution,fps,captureFps,metrics.overlayDrawFps(),metrics.meanCaptureToDrawMs(),frame.image().getWidth(),frame.image().getHeight(),balls,baskets,engine.trail.size(),engine.shots.size(),engine.made,judge.shots.size(),judge.made,judge.state,engine.arcReason,dualLanes()?"cpu+gpu":"cpu",convMs,recMs,detMs,gpuDetMs,engMs,poseMs,convertedFrames,skippedFrames),null);convertedFrames=skippedFrames=0;
                log.write(String.format(Locale.US,"Strict(1.9) %s track=%d gate=%s|%s masked=%d static=%d fakeSpots=%d roi=%s last=%s",detectionConfig.strictShots?"on":"off",engine.trackId,engine.gate.progress(),engine.gate.reason,engine.ballFilter.maskedLastFrame,engine.ballFilter.staticLastFrame,engine.ballFilter.fakeSpots().size(),focus==null?"-":focus.left()+","+focus.top()+","+focus.right()+","+focus.bottom(),engine.gateEvent),null);
            }
            OverlayView.Frame snapshot=OverlayView.snapshot(engine,result,frame.image().getWidth(),frame.image().getHeight(),(SystemClock.elapsedRealtimeNanos()-began)/1e6,fps,t);
            recordedOverlay=snapshot;
            int sw=frame.sourceWidth(),sh=frame.sourceHeight();
            runOnUiThread(()->publish(snapshot,frame.source(),sw,sh,token,bindingToken,frame.receivedNanos()));
        }catch(Throwable error){
            log.write("Frame analysis failure token="+token,error);
            runOnUiThread(()->{if(!destroyed&&session.accepts(token)){overlay.clear();failure=message("影格處理失敗，略過此影格後繼續分析",error);renderControls();}});
        }
    }

    private void schedulePose(Bitmap frame,List<AnalysisEngine.Detection> detections,double t,int token,int bindingToken){
        if(t-lastPoseSchedule<detectionConfig.poseIntervalSeconds||!poseBusy.compareAndSet(false,true))return;
        lastPoseSchedule=t;
        int w=frame.getWidth(),h=frame.getHeight();float scale=Math.min(1,480f/Math.max(w,h));
        Bitmap copy=null;
        try{
            copy=Bitmap.createScaledBitmap(frame,Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),true);
            if(copy==frame)copy=frame.copy(Bitmap.Config.ARGB_8888,false);
            Bitmap input=copy;Detector active=detector;
            float sx=(float)input.getWidth()/w,sy=(float)input.getHeight()/h;
            List<AnalysisEngine.Detection> resized=new ArrayList<>();for(AnalysisEngine.Detection d:detections)resized.add(new AnalysisEngine.Detection(d.cls(),d.confidence(),d.x1()*sx,d.y1()*sy,d.x2()*sx,d.y2()*sy));
            poseWorker.execute(()->{
                try{
                    if(destroyed||active!=detector||bindingToken!=bindingGeneration||!session.accepts(token)||!needsPose())return;
                    long poseStart=SystemClock.elapsedRealtimeNanos();
                    Detector.Result result=active.detectPose(input,t,resized);
                    poseMs=ema(poseMs,(SystemClock.elapsedRealtimeNanos()-poseStart)/1e6);
                    List<List<AnalysisEngine.Joint>> mapped=new ArrayList<>();for(List<AnalysisEngine.Joint> pose:result.poses()){
                        List<AnalysisEngine.Joint> joints=new ArrayList<>();for(AnalysisEngine.Joint j:pose)joints.add(new AnalysisEngine.Joint(j.x()/sx,j.y()/sy,j.confidence()));mapped.add(List.copyOf(joints));
                    }
                    List<AnalysisEngine.Joint> body=null;float tallest=0;for(List<AnalysisEngine.Joint> p:mapped){if(p.size()<33)continue;float top=Float.MAX_VALUE,bottom=-Float.MAX_VALUE;for(AnalysisEngine.Joint j:p){top=Math.min(top,j.y());bottom=Math.max(bottom,j.y());}if(bottom-top>tallest){tallest=bottom-top;body=p;}}
                    if(body!=null){shotPose.add(t,body);judgeBody=body;judgeBodyTime=t;}
                    if(session.accepts(token)&&bindingToken==bindingGeneration&&active==detector&&needsPose())latestPose=new PoseFrame(t,w,h,new Detector.Result(List.of(),PoseSelection.select(mapped,detections),List.copyOf(mapped)));
                }catch(Throwable error){latestPose=null;log.write("Pose frame failure; ball tracking continues",error);}
                finally{if(!input.isRecycled())input.recycle();poseBusy.set(false);}
            });
        }catch(RuntimeException error){if(copy!=null&&copy!=frame&&!copy.isRecycled())copy.recycle();poseBusy.set(false);log.write("Pose scheduling failure; ball tracking continues",error);}
    }

    private void publish(OverlayView.Frame snapshot,OutputTransform source,int sourceWidth,int sourceHeight,int token,int bindingToken,long received){
        if(destroyed||!session.accepts(token)||bindingToken!=bindingGeneration)return;
        try{
            OutputTransform target=preview.getOutputTransform();if(target==null)return;
            // 相機轉換描述的是高解析度原圖；疊圖座標在追蹤圖（較小）上，先放大到原圖再映射。
            Matrix geometry=FrameMapping.toPreview(source,target,sourceWidth,sourceHeight);
            geometry.preScale((float)sourceWidth/snapshot.width(),(float)sourceHeight/snapshot.height());
            overlay.geometry=geometry;focusOnRim();
            failure="";retry.setVisibility(View.GONE);overlay.receivedNanos=received;overlay.frame=snapshot;overlay.invalidate();
            Counts shown=liveCounts;
            statistics.setText(String.format(Locale.TAIWAN,"投籃 %d　進球 %d　命中率 %.1f%%",shown.shots(),shown.made(),shown.shots()==0?0:100.0*shown.made()/shown.shots()));
            anglesText.setText(snapshot.angleText());
            hudCounts.setText(String.format(Locale.TAIWAN,"投 %d　進 %d　%.0f%%",shown.shots(),shown.made(),shown.shots()==0?0:100.0*shown.made()/shown.shots()));updateFraming();
            syncNoticeLater();status.setText(showDiagnostics?String.format(Locale.TAIWAN,"%s　球追蹤 %.1f FPS／%.0f ms\n%s · %d　%s",snapshot.state(),snapshot.fps(),snapshot.latency(),detector.isNcnn()?"NCNN FP16 CPU":"ONNX CPU",detector.resolution,snapshot.diagnostic()):snapshot.state()+" · 錄影中");
        }catch(Throwable error){log.write("Overlay transform failure; continuing analysis",error);overlay.clear();failure=message("畫面對齊暫時失敗，分析持續執行",error);renderControls();}
    }

    private void retry(){
        if(destroyed)return;log.write("Retry requested",null);failure="";
        if(!session.modelReady())loadModels();
        if(!hasPermission()){requestPermission(true);return;}
        if(analysis==null)ensureCamera();
        renderControls();
    }

    /** Focus and expose on a preview point; the A54 otherwise often focuses on the near floor. */
    private void focusAt(float x,float y,String why){
        try{androidx.camera.core.Camera c=camera;if(c==null)return;
            MeteringPoint point=preview.getMeteringPointFactory().createPoint(x,y,.12f);
            c.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(point,FocusMeteringAction.FLAG_AF|FocusMeteringAction.FLAG_AE).setAutoCancelDuration(4,TimeUnit.SECONDS).build());
        }catch(RuntimeException error){log.write("Focus request failed ("+why+")",error);}
    }
    /** Keep the rim sharp: refocus on it every 4 s, unless the user tapped in the last 10 s. */
    private void focusOnRim(){
        long now=SystemClock.elapsedRealtime();float cx=rimCx,cy=rimCy;Matrix map=overlay.geometry;
        if(cx<0||map==null||now-lastAutoFocus<4000||now-lastTapFocus<10000)return;
        float[] p={cx,cy};map.mapPoints(p);if(p[0]<0||p[1]<0||p[0]>preview.getWidth()||p[1]>preview.getHeight())return;
        lastAutoFocus=now;focusAt(p[0],p[1],"rim");
    }
    private void syncNoticeLater(){if(notice!=null)notice.post(this::syncNotice);}
    private void renderControls(){
        renderControlsInner();syncNotice();updateFraming();
    }
    private void renderControlsInner(){
        if(destroyed||start==null)return;
        if(trainingProgress!=null)trainingProgress.running(session.frameToken()>=0,SystemClock.elapsedRealtime());
        preview.setKeepScreenOn(session.analyzing()&&session.isForeground());
        start.setText(session.analyzing()?"暫停訓練":trainingId!=0?"繼續訓練":"開始訓練");start.setEnabled(!trainingBusy&&trainingAvailable&&(session.analyzing()||session.canStart()));
        playerButton.setEnabled(!trainingBusy);historyButton.setEnabled(!trainingBusy&&trainingAvailable);
        saveTraining.setEnabled(!trainingBusy&&trainingId!=0);resetButton.setEnabled(!trainingBusy);
        if(backendSwitch!=null){backendSwitch.setText("引擎："+(selectedBackend.equals("NCNN_FP16_CPU")?"NCNN FP16 CPU（416）":"ONNX CPU（自動尺寸）")+"　點擊切換");backendSwitch.setEnabled(!trainingBusy&&!session.analyzing()&&!session.isLoading()&&Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a"));}
        retry.setVisibility(failure.isEmpty()?View.GONE:View.VISIBLE);
        if(!failure.isEmpty()){status.setText(failure);return;}
        if(session.isLoading()){status.setText("正在載入 YOLO 與 MediaPipe，完成後才能開始…");return;}
        if(!hasPermission()){status.setText(askingPermission?"請允許相機權限…":"需要相機權限才能顯示預覽。");return;}
        if(!session.previewReady()){status.setText("正在開啟相機預覽…");return;}
        if(autoStart&&selectedPlayer!=null&&trainingAvailable&&session.canStart()){autoStart=false;beginAnalysis();return;}
        status.setText(session.analyzing()?"訓練中 · AI 自動記錄與錄影":trainingId!=0?"暫停中 · 錄影繼續":"準備好後開始訓練。");
    }
    private String message(String prefix,Throwable error){
        if(error instanceof SecurityException)return prefix+"：相機權限未允許，請重新授權。";
        if(error instanceof LinkageError)return prefix+"：本機推論元件無法載入，請重新安裝此 APK。";
        if(error instanceof OutOfMemoryError)return prefix+"：可用記憶體不足，請關閉其他 App 後重試。";
        String detail=error.getMessage();return prefix+"："+(detail==null?error.getClass().getSimpleName():detail)+"。可按重試；詳細原因已記錄。";
    }

    private void releaseCamera(){
        ++bindingGeneration;binding=false;session.preview(false);frames.clear();recordedOverlay=null;
        if(trainingProgress!=null)trainingProgress.running(false,SystemClock.elapsedRealtime());
        try{
            if(camera!=null)camera.getCameraInfo().getCameraState().removeObservers(this);
            if(analysis!=null)analysis.clearAnalyzer();
            if(provider!=null){if(analysis!=null)provider.unbind(analysis);if(live!=null)provider.unbind(live);}
        }catch(RuntimeException error){log.write("Camera release failed",error);}
        finally{camera=null;analysis=null;live=null;overlay.clear();}
    }
    @Override protected void onResume(){super.onResume();if(destroyed)return;session.foreground(true);log.write("Foreground; restoring preview without resetting statistics",null);preview.post(()->requestPermission(false));}
    @Override protected void onStop(){
        if(trainingProgress!=null)trainingProgress.running(false,SystemClock.elapsedRealtime());
        session.foreground(false);recovery.removeCallbacksAndMessages(null);recoveryQueued=false;releaseCamera();
        if(trainingId!=0&&!trainingBusy){leaving=true;finishTraining();}
        worker.execute(engine::clearTemporal);log.write("Background; training and video auto-saved",null);renderControls();super.onStop();
    }
    @Override protected void onDestroy(){
        destroyed=true;ticker.removeCallbacksAndMessages(null);recovery.removeCallbacksAndMessages(null);session.foreground(false);releaseCamera();cameraWorker.shutdown();poseWorker.shutdown();
        if(goalSound!=null){goalSound.release();goalSound=null;}
        worker.execute(()->{if(detector!=null){detector.close();detector=null;}shotTrace.close();trainingStore.close();});worker.shutdown();
        if(Thread.getDefaultUncaughtExceptionHandler()==diagnosticHandler)Thread.setDefaultUncaughtExceptionHandler(previousHandler);
        log.write("Activity destroyed",null);super.onDestroy();
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);releaseCamera();arrangeScreen(config);
        worker.execute(engine::clearTemporal);log.write("Configuration changed; rebind to current crop and rotation",null);preview.post(this::ensureCamera);
    }
}
