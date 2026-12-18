package com.swishai.mobile;

import android.app.*;
import android.os.Bundle;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Locale;

/** Entry always starts with a single-player roster, before asking for camera access. Design C (warm court), 2026-12-15. */
public final class IslandHomeActivity extends Activity {
    private TrainingStore store;
    private TrainingStore.Player selected;
    private TrainingGoal goal=new TrainingGoal(0,0,0,true);
    @Override public void onCreate(Bundle state){super.onCreate(state);store=new TrainingStore(this);try{store.recoverInterrupted();store.purgeExpired(System.currentTimeMillis());TrainingCleanupJob.schedule(this);}catch(RuntimeException e){IslandUi.error(this,e);}showRoster();saveGallery();}
    private void saveGallery(){if(TrainingGallery.permitted(this))TrainingGallery.sync(this);else requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},700);}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==700&&TrainingGallery.permitted(this))TrainingGallery.sync(this);}
    @Override protected void onResume(){super.onResume();if(store!=null){try{store.purgeExpired(System.currentTimeMillis());if(selected!=null&&store.players().stream().anyMatch(p->p.id()==selected.id()))showPlayer();else showRoster();}catch(RuntimeException e){IslandUi.error(this,e);}}}

    private void showRoster(){
        selected=null;LinearLayout body=CourtUi.screen(this);
        LinearLayout head=CourtUi.row(body,0);TextView brand=CourtUi.text(head,"x06fu.6",15,CourtUi.MUTED,false);brand.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
        moreButton(head,new String[]{"垃圾桶 · 保留 30 天","補存影片到手機相簿"},new Runnable[]{()->history(true),this::saveGallery});
        TextView title=CourtUi.text(body,"今天，誰來練球？",28,CourtUi.DARK,true);title.setPadding(0,CourtUi.dp(this,8),0,CourtUi.dp(this,4));
        CourtUi.text(body,"每個人的成績與影片會分開保存。",14,CourtUi.MUTED,false);
        try{
            var players=store.players();
            if(players.isEmpty()){LinearLayout empty=CourtUi.card(body,CourtUi.PAPER,22,16);CourtUi.text(empty,"還沒有球員，先建立第一位。",16,CourtUi.DARK,false);}
            for(var p:players){
                Button b=CourtUi.button(body,p.name()+"的球場  ›",()->{selected=p;goal=loadGoal(p.id());showPlayer();});b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);b.setPadding(CourtUi.dp(this,20),0,CourtUi.dp(this,20),0);b.setTextSize(18);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,CourtUi.dp(this,64));lp.topMargin=CourtUi.dp(this,12);body.addView(b,lp);
            }
        }catch(RuntimeException e){IslandUi.error(this,e);}
        CourtUi.spacer(body);
        CourtUi.primary(body,"＋ 新增球員",()->playerName(null));
    }

    private void showPlayer(){
        LinearLayout body=CourtUi.screen(this);
        LinearLayout head=CourtUi.row(body,0);
        Button name=new Button(this);name.setText(selected.name()+"的球場 ▾");name.setAllCaps(false);name.setTextSize(24);name.setTextColor(CourtUi.DARK);name.setBackground(null);name.setStateListAnimator(null);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-black",android.graphics.Typeface.NORMAL));name.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);name.setPadding(0,0,0,0);
        name.setContentDescription("切換球員，目前是 "+selected.name());name.setOnClickListener(v->showRoster());head.addView(name,new LinearLayout.LayoutParams(0,CourtUi.dp(this,52),1f));
        moreButton(head,new String[]{"編輯球員姓名","垃圾桶 · 保留 30 天","補存影片到手機相簿","刪除球員"},new Runnable[]{()->playerName(selected),()->history(true),this::saveGallery,this::deletePlayer});

        String today=LocalDate.now().toString();var results=store.results(selected.id());
        var day=TrainingStats.days(results,selected.id()).stream().filter(d->d.date().equals(today)).findFirst().orElse(new TrainingStats.Day(today,0,0,0));
        LinearLayout court=CourtUi.card(body,CourtUi.ORANGE,28,12);
        LinearLayout line=CourtUi.row(court,0);
        TextView label=CourtUi.text(line,"今天 · "+day.sessions()+" 輪",14,CourtUi.PAPER,false);label.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
        CourtUi.text(line,day.shots()+" 投 "+day.made()+" 進",26,CourtUi.PAPER,true);
        CourtUi.CourtView view=new CourtUi.CourtView(this);LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(-1,-2);vp.topMargin=CourtUi.dp(this,10);court.addView(view,vp);
        int[][] zones=todayZones(results,today);Integer[] rates=new Integer[5];int placed=0;
        for(int i=0;i<5;i++){placed+=zones[i][0];if(zones[i][0]>0)rates[i]=Math.round(100f*zones[i][1]/zones[i][0]);}
        view.setRates(rates);
        CourtUi.text(court,placed==0?"今天還沒有標記出手位置的球。\n1 左底角　2 左肘　3 弧頂　4 右肘　5 右底角":"淺色 = 命中率 50% 以上 · 有位置的 "+placed+" 球\n1 左底角　2 左肘　3 弧頂　4 右肘　5 右底角",12,CourtUi.PAPER,false).setPadding(0,CourtUi.dp(this,8),0,0);

        LinearLayout goalCard=CourtUi.card(body,CourtUi.PAPER,22,14);LinearLayout gl=CourtUi.row(goalCard,0);
        LinearLayout gt=new LinearLayout(this);gt.setOrientation(LinearLayout.VERTICAL);gl.addView(gt,new LinearLayout.LayoutParams(0,-2,1f));
        CourtUi.text(gt,"本輪目標",13,CourtUi.MUTED,false);CourtUi.text(gt,goal.description(),17,CourtUi.DARK,true);
        Button edit=new Button(this);edit.setText("修改");edit.setAllCaps(false);edit.setTextColor(CourtUi.BROWN);edit.setTextSize(15);edit.setBackground(null);edit.setStateListAnimator(null);edit.setOnClickListener(v->configureGoal());
        gl.addView(edit,new LinearLayout.LayoutParams(-2,CourtUi.dp(this,48)));

        LinearLayout links=CourtUi.row(body,12);
        links.addView(CourtUi.button(links,"歷史成績",()->history(false)),CourtUi.weight(this,0));
        TrainingStats.Result last=results.stream().filter(r->!r.state().equals("active")&&r.deletedAt()==0).max(Comparator.comparingLong(TrainingStats.Result::startedAt)).orElse(null);
        Button report=CourtUi.button(links,"上一輪報告",()->{Intent i=new Intent(this,ShotReportActivity.class);i.putExtra("player_id",selected.id());i.putExtra("result_id",last.id());startActivity(i);});
        report.setEnabled(last!=null);if(last==null)report.setAlpha(.45f);links.addView(report,CourtUi.weight(this,10));

        CourtUi.spacer(body);
        CourtUi.primary(body,"開始訓練",()->{Intent i=new Intent(this,MainActivity.class);i.putExtra("player_id",selected.id());i.putExtra("goal_shots",goal.shots());i.putExtra("goal_made",goal.made());i.putExtra("goal_seconds",goal.seconds());i.putExtra("goal_all",goal.all());startActivity(i);});
    }

    /** Today's shots per direction 1～5 (ShotSpot), only shots that have a spot: [i] = {shots, made}. */
    private int[][] todayZones(java.util.List<TrainingStats.Result> results,String today){
        int[][] z=new int[5][2];
        for(var r:results){
            if(!r.day().equals(today)||r.state().equals("active")||r.deletedAt()>0)continue;
            try{
                var spots=store.shotSpots(r.id());if(spots.isEmpty())continue;
                java.util.Map<Integer,String> outcome=new java.util.HashMap<>();for(var m:store.shotMetrics(r.id()))outcome.put(m.shotId(),m.outcome());
                for(var e:spots.entrySet()){int d=ShotSpot.direction(e.getValue())-1;z[d][0]++;if(ShotReport.MADE.equals(outcome.get(e.getKey())))z[d][1]++;}
            }catch(RuntimeException ignored){}
        }
        return z;
    }

    /** Round "⋯" button; rarely used actions live in its menu so the home screen stays clean. */
    private void moreButton(LinearLayout parent,String[] labels,Runnable[] actions){
        ImageButton more=new ImageButton(this);more.setImageResource(android.R.drawable.ic_menu_more);more.setColorFilter(CourtUi.DARK);more.setBackground(CourtUi.round(CourtUi.PAPER,CourtUi.dp(this,22)));more.setContentDescription("更多");
        more.setOnClickListener(v->{PopupMenu menu=new PopupMenu(this,v);for(int i=0;i<labels.length;i++)menu.getMenu().add(0,i,i,labels[i]);menu.setOnMenuItemClickListener(item->{actions[item.getItemId()].run();return true;});menu.show();});
        parent.addView(more,new LinearLayout.LayoutParams(CourtUi.dp(this,44),CourtUi.dp(this,44)));
    }

    private void deletePlayer(){var player=selected;new AlertDialog.Builder(this).setTitle("刪除球員「"+player.name()+"」？").setMessage("球員及所屬訓練紀錄、App 原影片會一起移入垃圾桶，30 天內可還原。手機相簿的影片副本會保留。")
        .setNegativeButton("取消",null).setPositiveButton("刪除球員",(d,w)->{try{store.trashPlayer(player.id(),System.currentTimeMillis());showRoster();}catch(RuntimeException e){IslandUi.error(this,e);}}).show();}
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
