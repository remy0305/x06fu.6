package com.swishai.mobile;

import android.app.*;
import android.os.Bundle;
import android.content.Intent;
import android.graphics.Color;
import android.widget.*;
import java.time.LocalDate;

/** Entry always starts with a single-player roster, before asking for camera access. */
public final class IslandHomeActivity extends Activity {
    private TrainingStore store;
    private TrainingStore.Player selected;
    private TrainingGoal goal=new TrainingGoal(0,0,0,true);
    @Override public void onCreate(Bundle state){super.onCreate(state);store=new TrainingStore(this);try{store.recoverInterrupted();store.purgeExpired(System.currentTimeMillis());TrainingCleanupJob.schedule(this);}catch(RuntimeException e){IslandUi.error(this,e);}showRoster();}
    @Override protected void onResume(){super.onResume();if(store!=null){try{store.purgeExpired(System.currentTimeMillis());if(selected!=null)showPlayer();}catch(RuntimeException e){IslandUi.error(this,e);}}}
    private void showRoster(){
        selected=null;LinearLayout body=IslandUi.screen(this);IslandUi.text(body,"SWISH ISLAND",15,Color.WHITE);IslandUi.text(body,"今天，誰來練球？",28,Color.WHITE);IslandUi.hero(body);
        LinearLayout card=IslandUi.card(body);IslandUi.text(card,"選一位球員，開始今天的訓練",16,IslandUi.INK);
        try{
            var players=store.players();if(players.isEmpty())IslandUi.text(card,"建立你的第一位球員。\n每個人的成績與影片會分開保存。",16,IslandUi.INK);
            for(var p:players)IslandUi.button(card,p.name()+"  →",false,()->{selected=p;goal=loadGoal(p.id());showPlayer();});
        }catch(RuntimeException e){IslandUi.error(this,e);}
        IslandUi.button(card,"＋ 新增球員",true,()->playerName(null));
        IslandUi.button(body,"垃圾桶 · 保留 30 天",false,()->history(true));
    }
    private void showPlayer(){
        LinearLayout body=IslandUi.screen(this);IslandUi.button(body,"‹ 切換球員",false,this::showRoster);
        IslandUi.text(body,selected.name()+" 的練球小島",28,Color.WHITE);IslandUi.hero(body);
        LinearLayout card=IslandUi.card(body);String today=LocalDate.now().toString();
        var day=TrainingStats.days(store.results(selected.id()),selected.id()).stream().filter(d->d.date().equals(today)).findFirst().orElse(new TrainingStats.Day(today,0,0,0));
        IslandUi.text(card,"今天已完成 "+day.sessions()+" 輪",15,IslandUi.INK);IslandUi.text(card,TrainingStats.counts(day.shots(),day.made()),20,IslandUi.INK);
        IslandUi.text(card,"本輪目標\n"+goal.description(),17,IslandUi.INK);
        CheckBox locations=new CheckBox(this);locations.setText("記錄球場出手點（開始前校正）");locations.setTextColor(IslandUi.INK);locations.setChecked(getSharedPreferences("training-goals",MODE_PRIVATE).getBoolean("court_positions",true));card.addView(locations);locations.setOnCheckedChangeListener((b,value)->getSharedPreferences("training-goals",MODE_PRIVATE).edit().putBoolean("court_positions",value).apply());
        IslandUi.button(card,"開始訓練  →",true,()->{Intent i=new Intent(this,MainActivity.class);i.putExtra("player_id",selected.id());i.putExtra("goal_shots",goal.shots());i.putExtra("goal_made",goal.made());i.putExtra("goal_seconds",goal.seconds());i.putExtra("goal_all",goal.all());i.putExtra("track_court",locations.isChecked());startActivity(i);});
        IslandUi.button(card,"設定訓練目標",false,this::configureGoal);
        IslandUi.button(card,"歷史成績與進步比較",false,()->history(false));
        IslandUi.button(body,"編輯球員姓名",false,()->playerName(selected));IslandUi.button(body,"垃圾桶 · 保留 30 天",false,()->history(true));
    }
    private void history(boolean trash){Intent i=new Intent(this,TrainingHistoryActivity.class);i.putExtra("player_id",selected==null?0:selected.id());i.putExtra("trash",trash);startActivity(i);}
    private TrainingGoal loadGoal(long id){var p=getSharedPreferences("training-goals",MODE_PRIVATE);return new TrainingGoal(p.getInt(id+"s",0),p.getInt(id+"m",0),p.getInt(id+"t",0),p.getBoolean(id+"a",true));}
    private void configureGoal(){
        LinearLayout body=IslandUi.column(this);IslandUi.text(body,"可只填一項，也能組合目標。留空表示不設定。達標會響提示音，並繼續記錄加練成績。",15,IslandUi.INK);
        EditText shots=IslandUi.input(body,"出手次數",goal.shots()==0?"":""+goal.shots(),true),made=IslandUi.input(body,"進球數",goal.made()==0?"":""+goal.made(),true),minutes=IslandUi.input(body,"訓練分鐘",goal.seconds()==0?"":""+(goal.seconds()/60),true);
        RadioGroup rule=new RadioGroup(this);RadioButton all=new RadioButton(this),any=new RadioButton(this);all.setId(android.view.View.generateViewId());any.setId(android.view.View.generateViewId());all.setText("全部目標達成");any.setText("任一目標達成");all.setTextColor(IslandUi.INK);any.setTextColor(IslandUi.INK);rule.addView(all);rule.addView(any);rule.check(goal.all()?all.getId():any.getId());body.addView(rule);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("設定本輪目標").setView(IslandUi.scroll(this,body)).setNegativeButton("取消",null).setPositiveButton("儲存目標",null).create();
        d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{try{
            goal=new TrainingGoal(number(shots),number(made),Math.multiplyExact(number(minutes),60),all.isChecked());long id=selected.id();getSharedPreferences("training-goals",MODE_PRIVATE).edit().putInt(id+"s",goal.shots()).putInt(id+"m",goal.made()).putInt(id+"t",goal.seconds()).putBoolean(id+"a",goal.all()).apply();d.dismiss();showPlayer();
        }catch(RuntimeException e){minutes.setError(e instanceof NumberFormatException?"請輸入有效整數":e.getMessage());}}));d.show();
    }
    private int number(EditText e){String v=e.getText().toString().strip();return v.isEmpty()?0:Integer.parseInt(v);}
    private void playerName(TrainingStore.Player player){
        LinearLayout body=IslandUi.column(this);EditText name=IslandUi.input(body,"姓名或暱稱（1～30 字）",player==null?"":player.name(),false);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(player==null?"新增球員":"編輯球員").setView(IslandUi.scroll(this,body)).setNegativeButton("取消",null).setPositiveButton("儲存",null).create();
        d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{try{if(player==null)store.addPlayer(name.getText().toString());else{store.renamePlayer(player.id(),name.getText().toString());selected=new TrainingStore.Player(player.id(),name.getText().toString().strip());}d.dismiss();if(selected==null)showRoster();else showPlayer();}catch(RuntimeException e){name.setError(e.getMessage());}}));d.show();
    }
    @Override public void onBackPressed(){if(selected!=null)showRoster();else super.onBackPressed();}
    @Override protected void onDestroy(){if(store!=null)store.close();super.onDestroy();}
}
