package com.swishai.mobile;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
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
    private record BallFrame(Bitmap image,OutputTransform source,double time,int token,int binding,long receivedNanos) {
        void close(){if(!image.isRecycled())image.recycle();}
    }
    private final LatestFrameBuffer<BallFrame> frames=new LatestFrameBuffer<>(BallFrame::close);
    private final AtomicBoolean ballBusy=new AtomicBoolean();
    private final ExecutorService poseWorker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean poseBusy=new AtomicBoolean();
    private record PoseFrame(double time,int width,int height,Detector.Result result) {}
    private volatile PoseFrame latestPose;
    private double lastPoseSchedule=-100,lastDiagnostic=-100;
    private double previousCapture=-100;
    private volatile double captureFps;
    private final ArrayDeque<Double> completionTimes=new ArrayDeque<>();
    private final AnalysisEngine engine=new AnalysisEngine();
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
    private Button start,retry,backendSwitch;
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
    private android.media.ToneGenerator goalSound;
    private final CourtShotTracker courtTracker=new CourtShotTracker();
    private volatile CourtCalibration courtCalibration;
    private volatile boolean trackCourt,captureCalibration;
    private int courtWidth,courtHeight,courtBinding;
    private volatile List<CourtShotTracker.ShotPoint> courtPoints=List.of();
    private List<CourtShotTracker.ShotPoint> persistedCourtPoints=List.of();
    private TextView courtReadout;
    private Button courtSetup;
    private TextView goalReadout;
    private boolean showDiagnostics;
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
        trackCourt=getIntent().getBooleanExtra("track_court",false);
        autoStart=getIntent().getBooleanExtra("auto_start",true)&&getIntent().getLongExtra("player_id",0)>0;
        trainingProgress=new TrainingProgress(new TrainingGoal(getIntent().getIntExtra("goal_shots",0),getIntent().getIntExtra("goal_made",0),getIntent().getIntExtra("goal_seconds",0),getIntent().getBooleanExtra("goal_all",true)));
        buildUi();initializeTraining();loadModels();ticker.post(tick);
    }
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(Color.WHITE);v.setTypeface(Typeface.create("sans-serif-rounded",Typeface.NORMAL));v.setPadding(dp(12),dp(4),dp(12),dp(4));return v;}
    private void buildUi(){
        root=new LinearLayout(this);root.setBackgroundColor(IslandUi.OCEAN);setContentView(root);
        controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        controlScroll=new ScrollView(this);controlScroll.setFillViewport(false);controlScroll.addView(controls);
        root.setOnApplyWindowInsetsListener((v,insets)->{root.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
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
        preview=new PreviewView(this);preview.setId(R.id.camera_preview);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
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
        backendSwitch.setOnClickListener(v->{
            if(session.analyzing()||session.isLoading())return;
            selectedBackend=selectedBackend.equals("NCNN_FP16_CPU")?"CPU4":"NCNN_FP16_CPU";
            getPreferences(MODE_PRIVATE).edit().putString("inference_backend",selectedBackend).apply();
            log.write("Inference backend requested="+selectedBackend,null);loadModels();
        });
        controls.removeView(saveTraining);buttons.removeView(reset);buttons.addView(saveTraining,new LinearLayout.LayoutParams(0,dp(60),1));controls.removeView(buttons);controls.addView(buttons,4);controls.addView(reset,new LinearLayout.LayoutParams(-1,dp(52)));reset.setVisibility(View.GONE);
        for(Button button:new Button[]{playerButton,historyButton,start,reset,saveTraining,retry,backendSwitch,advanced}){button.setAllCaps(false);button.setTextColor(IslandUi.INK);button.setBackground(IslandUi.round(button==start||button==saveTraining?IslandUi.ORANGE:IslandUi.BLUE,dp(16)));LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)button.getLayoutParams();p.setMargins(dp(3),dp(3),dp(3),dp(3));button.setLayoutParams(p);}
        LinearLayout courtRow=new LinearLayout(this);
        courtSetup=new Button(this);courtSetup.setId(R.id.court_calibration);courtSetup.setText("校正球場");courtSetup.setAllCaps(false);courtSetup.setTextColor(IslandUi.INK);courtSetup.setBackground(IslandUi.round(IslandUi.BLUE,dp(16)));courtSetup.setOnClickListener(v->requestCourtCalibration());
        Button map=new Button(this);map.setId(R.id.court_map);map.setText("本輪出手點");map.setAllCaps(false);map.setTextColor(IslandUi.INK);map.setBackground(IslandUi.round(IslandUi.BLUE,dp(16)));map.setOnClickListener(v->{if(trainingBusy)return;if(session.analyzing())stopAnalysis("暫停中 · 錄影繼續；關閉位置圖後可繼續訓練。");CourtMapView.show(this,courtPoints,false);});
        courtRow.addView(courtSetup,new LinearLayout.LayoutParams(0,dp(50),1));courtRow.addView(map,new LinearLayout.LayoutParams(0,dp(50),1));controls.addView(courtRow,6);
        courtReadout=text("出手點：尚未校正球場",13);courtReadout.setId(R.id.court_readout);controls.addView(courtReadout,7);
        arrangeScreen(getResources().getConfiguration());
    }

    private void arrangeScreen(Configuration config){
        root.removeAllViews();
        boolean landscape=config.orientation==Configuration.ORIENTATION_LANDSCAPE;
        root.setOrientation(landscape?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        root.addView(display,landscape?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
        root.addView(controlScroll,landscape?new LinearLayout.LayoutParams(dp(300),-1):new LinearLayout.LayoutParams(-1,0,1));
    }

    private void loadModels(){
        if(session.isLoading())return;
        session.loading();failure="";renderControls();log.write("Model loading",null);
        overlay.clear();
        worker.execute(()->{
            try{
                if(detector!=null){detector.close();detector=null;}
                engine.clearTemporal();latestPose=null;
                Detector next=new Detector(getApplicationContext(),selectedBackend);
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
            live=new Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_4_3).setTargetRotation(rotation).setTargetFrameRate(new android.util.Range<>(30,30)).build();
            live.setSurfaceProvider(preview.getSurfaceProvider());
            ResolutionSelector analysisSize=new ResolutionSelector.Builder()
                .setResolutionStrategy(new ResolutionStrategy(new Size(640,480),ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .setResolutionFilter((sizes,degrees)->{List<Size> small=new ArrayList<>();for(Size size:sizes)if(size.getWidth()<=640&&size.getHeight()<=640)small.add(size);return small.isEmpty()?sizes:small;}).build();
            analysis=new ImageAnalysis.Builder().setResolutionSelector(analysisSize).setTargetRotation(rotation)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
            analysis.setAnalyzer(cameraWorker,image->analyzeFrame(image,request));
            UseCaseGroup.Builder group=new UseCaseGroup.Builder().addUseCase(live).addUseCase(analysis);
            if(preview.getViewPort()==null)throw new IllegalStateException("Preview viewport is not ready");
            group.setViewPort(preview.getViewPort());
            camera=provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,group.build());
            camera.getCameraInfo().getCameraState().observe(this,value->{
                if(request!=bindingGeneration||destroyed||!session.isForeground())return;
                if(value.getError()!=null)cameraFailure(request,new IllegalStateException("CameraX error code="+value.getError().getCode(),value.getError().getCause()));
            });
            binding=false;log.write("Preview and analyzer bound; rotation="+rotation+" viewport="+preview.getWidth()+"x"+preview.getHeight(),null);renderControls();
            preview.postDelayed(()->{if(!destroyed&&request==bindingGeneration&&session.isForeground()&&!session.previewReady())cameraFailure(request,new IllegalStateException("相機預覽未回應，請重試"));},15_000);
        }catch(Throwable error){cameraFailure(request,error);}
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
        if(trackCourt&&courtCalibration==null){requestCourtCalibration();return;}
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
            engine.clearTemporal();courtTracker.clearTemporal();latestPose=null;lastPoseSchedule=-100;lastAnalysis=-100;completed=0;completionTimes.clear();liveMetrics.reset();measureStart=SystemClock.elapsedRealtime()/1000.;
            initializedToken=token;
        });
    }

    private void stopAnalysis(String text){
        if(trainingProgress!=null)trainingProgress.running(false,SystemClock.elapsedRealtime());
        session.stop();frames.clear();log.write("Stop inference; preview remains bound",null);
        worker.execute(()->{engine.clearTemporal();courtTracker.clearTemporal();});overlay.clear();renderControls();status.setText(text);
    }

    private void resetStats(){
        int token=session.reset();frames.clear();overlay.clear();log.write("Reset statistics generation="+token,null);
        statistics.setText("投籃 0　進球 0　命中率 0.0%");anglesText.setText("手肘內角：無法確認　前臂仰角：無法確認\n出手瞬間：無法確認");
        worker.execute(()->{engine.reset();latestPose=null;liveMetrics.reset();initializedToken=token;});
    }

    private void initializeTraining(){
        try{
            trainingStore.recoverInterrupted();
            List<TrainingStore.Player> players=trainingStore.players();long selected=getIntent().getLongExtra("player_id",0);
            selectedPlayer=players.stream().filter(p->p.id()==selected).findFirst().orElse(players.isEmpty()?null:players.get(0));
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
                trainingStore.update(id,engine.shots.size(),engine.made,System.currentTimeMillis(),trainingProgress,courtTracker.points(engine.shots));
                String videoError="";AnalysisRecorder current=recorder;recorder=null;
                if(current!=null)try{current.close();}catch(RuntimeException error){videoError="影片錄製曾中斷，成績已保留，影片可能無法完整播放。";log.write("Finalize recording failed",error);}
                trainingStore.finish(id,true,System.currentTimeMillis());
                String warning=videoError;engine.reset();latestPose=null;liveMetrics.reset();
                trainingId=0;persistedTrainingId=0;persistedShots=persistedMade=-1;
                runOnUiThread(()->{
                    if(destroyed)return;trainingBusy=false;
                    statistics.setText("投籃 0　進球 0　命中率 0.0%");anglesText.setText("手肘內角：無法確認　前臂仰角：無法確認");
                    renderControls();
                    if(leaving||!session.isForeground()){finish();return;}
                    Intent history=new Intent(this,TrainingHistoryActivity.class);history.putExtra("player_id",selectedPlayer.id());history.putExtra("result_id",id);history.putExtra("video_warning",warning);startActivity(history);finish();
                });
            }catch(RuntimeException error){runOnUiThread(()->{if(destroyed)return;trainingBusy=false;trainingError(error);renderControls();});}
        });
    }
    private void persistTraining(){
        long id=trainingId;int shots=engine.shots.size(),made=engine.made;
        boolean pointsChanged=!courtPoints.equals(persistedCourtPoints);
        long second=trainingProgress.elapsed(SystemClock.elapsedRealtime())/1000;
        if(id==0||(!pointsChanged&&persistedTrainingId==id&&persistedShots==shots&&persistedMade==made&&persistedSecond==second))return;
        trainingStore.update(id,shots,made,System.currentTimeMillis(),trainingProgress,pointsChanged?courtPoints:null);persistedCourtPoints=courtPoints;persistedTrainingId=id;persistedShots=shots;persistedMade=made;persistedSecond=second;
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
    private boolean needsPose(){return PoseSelection.needsPose(showSkeleton,showAngles)||(trackCourt&&courtCalibration!=null);}
    private void requestCourtCalibration(){
        if(trainingBusy||captureCalibration)return;
        if(!session.previewReady()){Toast.makeText(this,"請等相機預覽就緒後再校正",Toast.LENGTH_SHORT).show();return;}
        if(session.analyzing())stopAnalysis("校正中 · AI 與計時暫停，錄影繼續。");
        courtCalibration=null;worker.execute(courtTracker::clearTemporal);captureCalibration=true;courtSetup.setText("擷取畫面中…");
    }
    private void showCourtCalibration(Bitmap photo,int binding){
        if(destroyed||!session.isForeground()||binding!=bindingGeneration){photo.recycle();return;}courtSetup.setText("校正球場");int width=photo.getWidth(),height=photo.getHeight();
        CourtCalibrationDialog.show(this,photo,calibration->{
            if(binding!=bindingGeneration)throw new IllegalArgumentException("相機方向已改變，請關閉後重新擷取校正");
            courtWidth=width;courtHeight=height;courtBinding=binding;courtCalibration=calibration;trackCourt=true;courtReadout.setText("出手點：已校正，等待可靠的離手與腳部觀測");beginAnalysis();
        },()->{trackCourt=false;courtCalibration=null;courtReadout.setText("本輪略過出手點定位，仍會記錄統計與影片");beginAnalysis();});
    }
    private void trainingError(RuntimeException error){
        log.write("Training storage failure; preserve current statistics",error);
        new AlertDialog.Builder(this).setTitle("訓練紀錄暫時無法讀寫").setMessage("請確認手機儲存空間。為避免遺失成績，請保留 App 並重試儲存；目前這輪不會自動清除。")
            .setPositiveButton("知道了",null).show();
    }

    private void analyzeFrame(ImageProxy image,int bindingToken){
        long received=SystemClock.elapsedRealtimeNanos();
        Bitmap full=null,cropped=null,upright=null;boolean transferred=false;int token=session.frameToken();
        try{
            if(bindingToken!=bindingGeneration||!session.isForeground()||trainingBusy||(trainingId==0&&!captureCalibration))return;
            double t=image.getImageInfo().getTimestamp()/1e9;
            liveMetrics.capture(t);
            double gap=t-previousCapture;previousCapture=t;
            if(gap>0&&gap<1)captureFps=captureFps==0?1/gap:.8*captureFps+.2/gap;else captureFps=0;
            ImageProxyTransformFactory factory=new ImageProxyTransformFactory();factory.setUsingCropRect(true);factory.setUsingRotationDegrees(true);
            OutputTransform source=factory.getOutputTransform(image);
            full=image.toBitmap();Rect crop=image.getCropRect();
            cropped=Bitmap.createBitmap(full,crop.left,crop.top,crop.width(),crop.height());
            Matrix rotation=new Matrix();rotation.postRotate(image.getImageInfo().getRotationDegrees());
            upright=Bitmap.createBitmap(cropped,0,0,cropped.getWidth(),cropped.getHeight(),rotation,true);
            if(captureCalibration){captureCalibration=false;Bitmap photo=upright.copy(Bitmap.Config.ARGB_8888,false);runOnUiThread(()->showCourtCalibration(photo,bindingToken));}
            AnalysisRecorder recording=recorder;
            if(recording!=null){
                String progress="目標："+trainingProgress.goal().description()+"\n實際訓練 "+TrainingGoal.duration(trainingProgress.elapsed(SystemClock.elapsedRealtime()))+(trainingProgress.reachedMs()>=0?" · 已達標，加練中":"");
                Counts counts=liveCounts;recording.offer(upright,recordedOverlay,!session.analyzing(),showSkeleton,selectedPlayer.name(),progress,counts.shots(),counts.made());
                if(recording.error()!=null){runOnUiThread(()->{if(!destroyed&&!trainingBusy){Toast.makeText(this,"錄影中斷，正在儲存成績。",Toast.LENGTH_LONG).show();finishTraining();}});return;}
            }
            if(!session.accepts(token)||bindingToken!=bindingGeneration)return;
            frames.offer(new BallFrame(upright,source,t,token,bindingToken,received));transferred=true;
            scheduleBall();
        }catch(Throwable error){log.write("Camera frame conversion failure; skipping frame",error);runOnUiThread(()->{if(!destroyed&&session.accepts(token)){failure=message("相機影格讀取失敗，正在繼續嘗試",error);renderControls();}});}
        finally{
            if(!transferred&&upright!=null&&!upright.isRecycled())upright.recycle();
            if(cropped!=null&&cropped!=upright&&!cropped.isRecycled())cropped.recycle();
            if(full!=null&&full!=cropped&&full!=upright&&!full.isRecycled())full.recycle();
            try{image.close();}catch(RuntimeException error){log.write("ImageProxy close failed",error);}
        }
    }

    private void scheduleBall(){
        if(destroyed){frames.clear();return;}
        if(!ballBusy.compareAndSet(false,true))return;
        try{worker.execute(()->{
            BallFrame frame=frames.take();
            try{if(frame!=null)processBall(frame);}
            finally{if(frame!=null)frame.close();ballBusy.set(false);if(frames.pending())scheduleBall();}
        });}catch(RejectedExecutionException error){ballBusy.set(false);frames.clear();}
    }

    private void processBall(BallFrame frame){
        int token=frame.token(),bindingToken=frame.binding();double t=frame.time();
        try{
            if(destroyed||!session.accepts(token)||bindingToken!=bindingGeneration||token!=initializedToken||detector==null)return;
            if(t<=lastAnalysis)return;lastAnalysis=t;
            long began=SystemClock.elapsedRealtimeNanos();
            detector.resolution=detector.isNcnn()?NcnnRuntime.SIZE:LiveResolution.choose(detector.resolution,engine.recentHoop(t),engine.debug.above!=null);detector.analyzePose=false;
            boolean searchingHoop=engine.recentHoop(t)==null;
            HoopFocus.Region focus=detector.isNcnn()?HoopFocus.chooseLive(engine.recentHoop(t),engine.trail,t,frame.image().getWidth(),frame.image().getHeight(),completed):null;
            Detector.Result result=focus==null?detector.detect(frame.image(),t):detector.detectRegion(frame.image(),t,focus);
            if(!session.accepts(token))return;
            if(needsPose()){
                schedulePose(frame.image(),result.detections(),t,token,bindingToken);
                PoseFrame cached=latestPose;
                if(cached!=null&&t-cached.time()>=0&&t-cached.time()<=.45&&cached.width()==frame.image().getWidth()&&cached.height()==frame.image().getHeight())
                    result=new Detector.Result(result.detections(),cached.result().arm(),cached.result().poses());
                CourtCalibration calibration=courtCalibration;
                if(calibration!=null&&cached!=null&&t-cached.time()>=0&&t-cached.time()<=.45&&courtWidth==frame.image().getWidth()&&courtHeight==frame.image().getHeight()&&courtBinding==bindingToken)
                    courtTracker.observe(cached.result().poses(),cached.time(),cached.width(),cached.height(),calibration);
            }else latestPose=null;
            engine.update(result.detections(),result.arm(),t,frame.image().getWidth(),frame.image().getHeight(),focus==null||searchingHoop);
            courtPoints=courtTracker.points(engine.shots);
            Counts counts=new Counts(engine.shots.size(),engine.made);liveCounts=counts;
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
                log.write(String.format(Locale.US,"Tracking backend=%s input=%d fps=%.1f camera=%.1f draw=%.1f callback_to_draw_ms=%.1f image=%dx%d ball=%d hoop=%d points=%d shots=%d made=%d reason=%s",detector.backendName(),detector.resolution,fps,captureFps,metrics.overlayDrawFps(),metrics.meanCaptureToDrawMs(),frame.image().getWidth(),frame.image().getHeight(),balls,baskets,engine.trail.size(),engine.shots.size(),engine.made,engine.arcReason),null);
            }
            OverlayView.Frame snapshot=OverlayView.snapshot(engine,result,frame.image().getWidth(),frame.image().getHeight(),(SystemClock.elapsedRealtimeNanos()-began)/1e6,fps,t);
            recordedOverlay=snapshot;
            runOnUiThread(()->publish(snapshot,frame.source(),token,bindingToken,frame.receivedNanos()));
        }catch(Throwable error){
            log.write("Frame analysis failure token="+token,error);
            runOnUiThread(()->{if(!destroyed&&session.accepts(token)){overlay.clear();failure=message("影格處理失敗，略過此影格後繼續分析",error);renderControls();}});
        }
    }

    private void schedulePose(Bitmap frame,List<AnalysisEngine.Detection> detections,double t,int token,int bindingToken){
        if(t-lastPoseSchedule<.25||!poseBusy.compareAndSet(false,true))return;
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
                    Detector.Result result=active.detectPose(input,t,resized);
                    List<List<AnalysisEngine.Joint>> mapped=new ArrayList<>();for(List<AnalysisEngine.Joint> pose:result.poses()){
                        List<AnalysisEngine.Joint> joints=new ArrayList<>();for(AnalysisEngine.Joint j:pose)joints.add(new AnalysisEngine.Joint(j.x()/sx,j.y()/sy,j.confidence()));mapped.add(List.copyOf(joints));
                    }
                    if(session.accepts(token)&&bindingToken==bindingGeneration&&active==detector&&needsPose())latestPose=new PoseFrame(t,w,h,new Detector.Result(List.of(),PoseSelection.select(mapped,detections),List.copyOf(mapped)));
                }catch(Throwable error){latestPose=null;log.write("Pose frame failure; ball tracking continues",error);}
                finally{if(!input.isRecycled())input.recycle();poseBusy.set(false);}
            });
        }catch(RuntimeException error){if(copy!=null&&copy!=frame&&!copy.isRecycled())copy.recycle();poseBusy.set(false);log.write("Pose scheduling failure; ball tracking continues",error);}
    }

    private void publish(OverlayView.Frame snapshot,OutputTransform source,int token,int bindingToken,long received){
        if(destroyed||!session.accepts(token)||bindingToken!=bindingGeneration)return;
        try{
            OutputTransform target=preview.getOutputTransform();if(target==null)return;
            overlay.geometry=FrameMapping.toPreview(source,target,snapshot.width(),snapshot.height());
            failure="";retry.setVisibility(View.GONE);overlay.receivedNanos=received;overlay.frame=snapshot;overlay.invalidate();
            statistics.setText(String.format(Locale.TAIWAN,"投籃 %d　進球 %d　命中率 %.1f%%",snapshot.shots(),snapshot.made(),snapshot.shots()==0?0:100.0*snapshot.made()/snapshot.shots()));
            anglesText.setText(snapshot.angleText());
            if(courtCalibration==null)courtReadout.setText(trackCourt?"出手點：請重新校正球場":"出手點：尚未啟用校正");
            else if(courtPoints.isEmpty())courtReadout.setText("出手點：已校正，等待出手");
            else{var point=courtPoints.get(courtPoints.size()-1);courtReadout.setText("第 "+point.shotId()+" 球出手點："+(point.x()==null?"無法確認（"+point.reason()+"）":CourtCalibration.region(new CourtCalibration.Point(point.x(),point.y()))+"（估計）"));}
            status.setText(showDiagnostics?String.format(Locale.TAIWAN,"%s　球追蹤 %.1f FPS／%.0f ms\n%s · %d　%s",snapshot.state(),snapshot.fps(),snapshot.latency(),detector.isNcnn()?"NCNN FP16 CPU":"ONNX CPU",detector.resolution,snapshot.diagnostic()):snapshot.state()+" · 錄影中");
        }catch(Throwable error){log.write("Overlay transform failure; continuing analysis",error);overlay.clear();failure=message("畫面對齊暫時失敗，分析持續執行",error);renderControls();}
    }

    private void retry(){
        if(destroyed)return;log.write("Retry requested",null);failure="";
        if(!session.modelReady())loadModels();
        if(!hasPermission()){requestPermission(true);return;}
        if(analysis==null)ensureCamera();
        renderControls();
    }

    private void renderControls(){
        if(destroyed||start==null)return;
        if(trainingProgress!=null)trainingProgress.running(session.frameToken()>=0,SystemClock.elapsedRealtime());
        preview.setKeepScreenOn(session.analyzing()&&session.isForeground());
        start.setText(session.analyzing()?"暫停訓練":trainingId!=0?"繼續訓練":"開始訓練");start.setEnabled(!trainingBusy&&trainingAvailable&&(session.analyzing()||session.canStart()));
        playerButton.setEnabled(!trainingBusy);historyButton.setEnabled(!trainingBusy&&trainingAvailable);
        saveTraining.setEnabled(!trainingBusy&&trainingId!=0);resetButton.setEnabled(!trainingBusy);
        if(courtSetup!=null)courtSetup.setEnabled(!trainingBusy&&session.previewReady()&&!captureCalibration);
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
        courtCalibration=null;captureCalibration=false;
        worker.execute(courtTracker::clearTemporal);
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
