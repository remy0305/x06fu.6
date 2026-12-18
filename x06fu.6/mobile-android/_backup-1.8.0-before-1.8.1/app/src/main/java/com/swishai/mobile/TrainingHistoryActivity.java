package com.swishai.mobile;

import android.app.*;
import android.os.Bundle;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.time.*;
import java.util.*;

public final class TrainingHistoryActivity extends Activity {
    private TrainingStore store;
    private long playerId;
    private boolean trash;
    @Override public void onCreate(Bundle state){super.onCreate(state);store=new TrainingStore(this);playerId=getIntent().getLongExtra("player_id",0);trash=getIntent().getBooleanExtra("trash",false);render();long result=getIntent().getLongExtra("result_id",0);if(result>0)details(result);String warning=getIntent().getStringExtra("video_warning");if(warning!=null&&!warning.isEmpty())IslandUi.error(this,new IllegalStateException(warning));}
    private void render(){
        LinearLayout body=IslandUi.screen(this);IslandUi.button(body,"‹ 返回球員首頁",false,this::finish);IslandUi.text(body,trash?"紀錄垃圾桶":"每一次，都在進步",27,Color.WHITE);
        try{
            store.purgeExpired(System.currentTimeMillis());
            if(trash){renderTrash(body);return;}
            var player=store.players().stream().filter(p->p.id()==playerId).findFirst().orElse(null);if(player==null){IslandUi.text(body,"請先選擇球員。",18,Color.WHITE);return;}
            IslandUi.text(body,player.name()+" 的歷史成績",18,Color.WHITE);
            List<TrainingStats.Result> results=new ArrayList<>();for(var r:store.results(playerId))if(!r.state().equals("active"))results.add(r);
            List<TrainingStats.Day> days=TrainingStats.days(results,playerId);LinearLayout card=IslandUi.card(body);
            if(results.isEmpty())IslandUi.text(card,"還沒有訓練紀錄。\n回到球員首頁，開始第一次訓練吧。",18,IslandUi.INK);
            else{
                IslandUi.text(card,"進步比較",21,IslandUi.INK);
                if(days.size()>1)IslandUi.button(card,"比較不同日期",true,()->compareDays(days));else IslandUi.text(card,"累積兩天紀錄後，可比較每日合計。",14,IslandUi.INK);
                if(results.size()>1)IslandUi.button(card,"比較不同輪訓練",false,()->compareSessions(results));else IslandUi.text(card,"累積兩輪紀錄後，可比較每次訓練。",14,IslandUi.INK);
                IslandUi.text(card,"每日合計",21,IslandUi.INK);
                for(var day:days)IslandUi.button(card,day.date()+" · "+day.sessions()+" 輪\n"+TrainingStats.counts(day.shots(),day.made()),false,()->dayDetails(day,results));
            }
            IslandUi.button(body,"垃圾桶 · 保留 30 天",false,()->{trash=true;render();});
        }catch(RuntimeException e){IslandUi.error(this,e);}
    }
    private Spinner spinner(LinearLayout parent,List<?> values,String label){
        IslandUi.text(parent,label,15,IslandUi.INK);Spinner s=new Spinner(this);s.setContentDescription(label);
        s.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new ArrayList<>(values)));
        parent.addView(s,new LinearLayout.LayoutParams(-1,IslandUi.dp(this,56)));return s;
    }
    private interface Comparison {String text(int a,int b);}
    private void compare(List<?> items,String title,Comparison compare){
        LinearLayout body=IslandUi.column(this);Spinner before=spinner(body,items,"比較基準"),after=spinner(body,items,"比較對象");before.setSelection(1);
        TextView output=IslandUi.text(body,compare.text(1,0),18,IslandUi.INK);
        AdapterView.OnItemSelectedListener listener=new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int position,long id){int a=before.getSelectedItemPosition(),b=after.getSelectedItemPosition();output.setText(a==b?"請選擇兩筆不同的紀錄。":compare.text(a,b));}
            public void onNothingSelected(AdapterView<?> p){}
        };before.setOnItemSelectedListener(listener);after.setOnItemSelectedListener(listener);
        new AlertDialog.Builder(this).setTitle(title).setView(IslandUi.scroll(this,body)).setPositiveButton("完成",null).show();
    }
    private void compareDays(List<TrainingStats.Day> days){
        List<String> names=new ArrayList<>();for(var d:days)names.add(d.date());compare(names,"每日合計比較",(a,b)->TrainingStats.comparison(days.get(a),days.get(b)));
    }
    private void compareSessions(List<TrainingStats.Result> results){compare(results,"每輪訓練比較",(a,b)->{
        var x=results.get(a);var y=results.get(b);
        return TrainingStats.comparison(new TrainingStats.Day(x.label(),1,x.shots(),x.made()),new TrainingStats.Day(y.label(),1,y.shots(),y.made()))
            +"\n實際訓練時間 "+TrainingGoal.duration(x.durationMs())+" → "+TrainingGoal.duration(y.durationMs());
    });}
    private void dayDetails(TrainingStats.Day day,List<TrainingStats.Result> results){
        LinearLayout body=IslandUi.column(this);IslandUi.text(body,TrainingStats.counts(day.shots(),day.made()),18,IslandUi.INK);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(day.date()+" · 每輪成績").setView(IslandUi.scroll(this,body)).setPositiveButton("返回",null).create();
        for(var r:results)if(r.day().equals(day.date()))IslandUi.button(body,r.title()+" · "+Instant.ofEpochMilli(r.startedAt()).atZone(ZoneId.systemDefault()).toLocalTime().withNano(0)+"\n"+TrainingStats.counts(r.shots(),r.made()),false,()->{dialog.dismiss();details(r.id());});dialog.show();
    }
    private void details(long id){
        try{
            var r=store.get(id);LinearLayout body=IslandUi.column(this);
            IslandUi.text(body,"當次目標\n"+r.goal().description(),18,IslandUi.INK);
            IslandUi.text(body,"實際達成\n"+TrainingStats.counts(r.shots(),r.made())+"\n實際訓練時間 "+TrainingGoal.duration(r.durationMs()),20,IslandUi.INK);
            IslandUi.text(body,r.goal().enabled()?(r.actualGoalReached()?"✓ 實際成績已達目標":"實際成績尚未達成目標"):"自由訓練",17,IslandUi.INK);
            if(r.reachedMs()>=0)IslandUi.text(body,"當時達標提示：訓練 "+TrainingGoal.duration(r.reachedMs())+" 時",15,IslandUi.INK);
            if(r.reachedMs()>=0){
                IslandUi.text(body,"達標前（當時 AI 記錄）\n"+TrainingStats.counts(r.beforeShots(),r.beforeMade()),16,IslandUi.INK);
                if(!r.edited())IslandUi.text(body,"達標後加練\n"+TrainingStats.counts(Math.max(0,r.shots()-r.beforeShots()),Math.max(0,r.made()-r.beforeMade()))+"\n加練時間 "+TrainingGoal.duration(Math.max(0,r.durationMs()-r.reachedMs())),16,IslandUi.INK);
            }
            if(r.edited())IslandUi.text(body,"已人工編輯整輪成績。原達標提示與分界保留供參考，影片上的統計維持錄影當下數字。",14,IslandUi.INK);
            if(r.state().equals("interrupted"))IslandUi.text(body,"此輪因 App 中斷而保留，影片可能不完整。",14,IslandUi.INK);
            if(!r.note().isEmpty())IslandUi.text(body,"備註\n"+r.note(),16,IslandUi.INK);
            AlertDialog d=new AlertDialog.Builder(this).setTitle(r.day()+" · "+r.title()).setView(IslandUi.scroll(this,body)).setPositiveButton("返回",null).create();
            IslandUi.button(body,"▶ 回看 AI 分析影片",true,()->play(r));
            IslandUi.text(body,"影片會另存至手機相簿「投籃訓練」。相簿副本可獨立保留，刪除 App 紀錄不會刪除相簿副本。",14,IslandUi.INK);
            IslandUi.button(body,"編輯紀錄",false,()->{d.dismiss();edit(r);});
            IslandUi.button(body,"移到垃圾桶",false,()->new AlertDialog.Builder(this).setTitle("刪除此輪紀錄？").setMessage("成績與 App 原影片將移入垃圾桶，30 天內可還原；期間不計入成績比較。手機相簿的副本會保留。")
                .setNegativeButton("取消",null).setPositiveButton("移到垃圾桶",(a,b)->{try{store.trash(id,System.currentTimeMillis());d.dismiss();render();}catch(RuntimeException e){IslandUi.error(this,e);}}).show());d.show();
        }catch(RuntimeException e){IslandUi.error(this,e);}
    }
    private void edit(TrainingStats.Result r){
        LinearLayout body=IslandUi.column(this);var players=store.players();Spinner player=spinner(body,players,"所屬球員");for(int i=0;i<players.size();i++)if(players.get(i).id()==r.playerId())player.setSelection(i);
        EditText title=IslandUi.input(body,"訓練名稱",r.title(),false),date=IslandUi.input(body,"訓練日期 YYYY-MM-DD",r.day(),false);
        date.setFocusable(false);date.setOnClickListener(v->{LocalDate day=LocalDate.parse(date.getText().toString());new DatePickerDialog(this,(p,y,m,d)->date.setText(LocalDate.of(y,m+1,d).toString()),day.getYear(),day.getMonthValue()-1,day.getDayOfMonth()).show();});
        EditText shots=IslandUi.input(body,"實際出手次數",""+r.shots(),true),made=IslandUi.input(body,"實際進球數",""+r.made(),true),seconds=IslandUi.input(body,"實際訓練秒數",""+(r.durationMs()/1000),true),note=IslandUi.input(body,"備註",r.note(),false);note.setSingleLine(false);note.setMinLines(2);
        IslandUi.text(body,"目標與影片保留原始內容；修改後每日合計與比較會更新。",14,IslandUi.INK);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("編輯訓練紀錄").setView(IslandUi.scroll(this,body)).setNegativeButton("取消",null).setPositiveButton("儲存修改",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{try{
            store.edit(r.id(),players.get(player.getSelectedItemPosition()).id(),date.getText().toString(),title.getText().toString(),note.getText().toString(),Integer.parseInt(shots.getText().toString()),Integer.parseInt(made.getText().toString()),Math.multiplyExact(Long.parseLong(seconds.getText().toString()),1000));dialog.dismiss();render();details(r.id());
        }catch(RuntimeException e){title.setError(e instanceof NumberFormatException?"請填寫有效的數字":e.getMessage());}}));dialog.show();
    }
    private void renderTrash(LinearLayout body){
        IslandUi.text(body,"紀錄與影片保留 30 天，還原後會重新納入統計。到期後由手機背景排程清除；也會在開啟 App 時清理。",15,Color.WHITE);
        var deletedPlayers=store.deletedPlayers();var records=store.trash();if(records.isEmpty()&&deletedPlayers.isEmpty())IslandUi.text(body,"垃圾桶目前是空的。",18,Color.WHITE);
        for(var deleted:deletedPlayers){LinearLayout card=IslandUi.card(body);long left=Math.max(0,(TrainingStore.RETENTION_MS-(System.currentTimeMillis()-deleted.deletedAt())+86400000-1)/86400000);IslandUi.text(card,"球員："+deleted.player().name()+"\n剩餘 "+left+" 天可還原",18,IslandUi.INK);
            IslandUi.button(card,"還原球員與一併刪除的紀錄",true,()->{try{store.restorePlayer(deleted.player().id(),System.currentTimeMillis());render();}catch(RuntimeException e){IslandUi.error(this,e);}});}
        for(var r:records){
            var deleted=deletedPlayers.stream().filter(p->p.player().id()==r.playerId()).findFirst().orElse(null);
            LinearLayout card=IslandUi.card(body);String name=deleted!=null?deleted.player().name():store.players().stream().filter(p->p.id()==r.playerId()).map(TrainingStore.Player::name).findFirst().orElse("球員");
            long left=Math.max(0,(TrainingStore.RETENTION_MS-(System.currentTimeMillis()-r.deletedAt())+86400000-1)/86400000);
            IslandUi.text(card,name+" · "+r.day()+"\n"+r.title()+"\n"+TrainingStats.counts(r.shots(),r.made())+"\n剩餘 "+left+" 天可還原",17,IslandUi.INK);
            if(deleted==null)IslandUi.button(card,"還原紀錄與影片",true,()->{try{store.restore(r.id(),System.currentTimeMillis());render();}catch(RuntimeException e){IslandUi.error(this,e);}});
            else IslandUi.text(card,"請先還原上方的球員。",14,IslandUi.INK);
        }
        if(playerId!=0)IslandUi.button(body,"返回歷史成績",false,()->{trash=false;render();});
    }
    private void play(TrainingStats.Result r){
        File file=store.videoFile(r.video());if(file==null||!file.isFile()||file.length()==0){IslandUi.error(this,new IllegalStateException("這輪沒有可播放的影片，或錄影曾中斷。成績紀錄仍保留。"));return;}
        VideoView video=new VideoView(this);MediaController controls=new MediaController(this);controls.setAnchorView(video);video.setMediaController(controls);video.setVideoPath(file.getAbsolutePath());
        FrameLayout frame=new FrameLayout(this);frame.setMinimumHeight(IslandUi.dp(this,360));frame.addView(video,new FrameLayout.LayoutParams(-1,IslandUi.dp(this,360),Gravity.CENTER));
        AlertDialog d=new AlertDialog.Builder(this).setTitle("AI 分析影片").setView(frame).setPositiveButton("關閉",null).create();d.setOnDismissListener(v->video.stopPlayback());
        video.setOnErrorListener((p,w,e)->{d.dismiss();IslandUi.error(this,new IllegalStateException("影片未完成或無法播放。此輪成績仍保留。"));return true;});video.setOnPreparedListener(p->video.start());d.show();
    }
    @Override public void onBackPressed(){if(trash&&playerId!=0){trash=false;render();}else super.onBackPressed();}
    @Override protected void onDestroy(){if(store!=null)store.close();super.onDestroy();}
}
