import { useCallback, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, AppState, Image, Modal, Platform, ScrollView, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useVideoPlayer, VideoView } from 'expo-video';
import { counts, days, duration, freeGoal, goalLabel, goalOf, localDay, rate, reached, retentionMs,
  type Goal, type Player, type Session, type ShotPoint } from './domain';
import { openStore, type TrainingStore } from './store';
import { startTraining, trainingModule } from './nativeTraining';
import { CourtMap } from './CourtMap';
import { Button, Card, Copy, Heading, SwitchRow, styles } from './ui';
import { PlayerForm, GoalForm, EditForm } from './forms';

type Sheet = {kind: 'player'; player?: Player} | {kind: 'goals'} | {kind: 'session'; session: Session}
  | {kind: 'edit'; session: Session} | {kind: 'map'; points: ShotPoint[]; edited: boolean}
  | {kind: 'video'; uri: string} | {kind: 'compare'; text: string};
const errorText = (error: unknown) => error instanceof Error ? error.message : String(error);
function Video({uri}: {uri: string}) {
  const player = useVideoPlayer(uri);
  return <VideoView player={player} style={{width: '100%', height: 420}} nativeControls />;
}
export default function IslandApp({screen = 'home'}: {screen?: 'home' | 'history' | 'trash'}) {
  const params = useLocalSearchParams<{player?: string}>();
  const id = Number(params.player);
  const selected = Number.isSafeInteger(id) && id > 0 ? id : undefined;
  const [store, setStore] = useState<TrainingStore>();
  const [fatal, setFatal] = useState('');
  const [players, setPlayers] = useState<Player[]>([]);
  const player = players.find(p => p.id === selected);
  const [rows, setRows] = useState<Session[]>([]);
  const [trashed, setTrashed] = useState<Session[]>([]);
  const [goal, setGoal] = useState<Goal>({...freeGoal});
  const [court, setCourt] = useState(true);
  const [sheet, setSheet] = useState<Sheet>();
  const [busy, setBusy] = useState(false);
  const [comparison, setComparison] = useState<string[]>([]);
  const [compareMode, setCompareMode] = useState<'day' | 'session'>('day');
  const [loadedPlayer, setLoadedPlayer] = useState<number>();
  const [snapshotTime, setSnapshotTime] = useState(() => Date.now());
  const refreshSequence = useRef(0);
  const refresh = useCallback(async (db: TrainingStore) => {
    const sequence = ++refreshSequence.current;
    await db.purgeExpired();
    const [ps, ts, rs, prefs] = await Promise.all([db.players(), db.trash(), selected ? db.results(selected) : Promise.resolve([]),
      selected ? db.goal(selected) : Promise.resolve({goal: {...freeGoal}, court: true})]);
    if (sequence !== refreshSequence.current) return;
    setPlayers(ps); setTrashed(ts); setRows(rs);
    setSnapshotTime(Date.now());
    setGoal(prefs.goal); setCourt(prefs.court); setLoadedPlayer(selected);
  }, [selected]);
  const run = async (operation: () => Promise<void>) => {
    if (busy) return;
    setBusy(true);
    try { await operation(); } catch (error) { Alert.alert('無法完成', errorText(error)); }
    finally { setBusy(false); }
  };
  const boot = useCallback(async () => {
    try { setStore(await openStore()); } catch (error) { setFatal(errorText(error)); }
  }, []);
  useEffect(() => {
    let active = true;
    openStore().then(db => { if (active) setStore(db); }, error => { if (active) setFatal(errorText(error)); });
    return () => { active = false; };
  }, []);
  useEffect(() => {
    if (!store) return;
    const update = () => { void refresh(store).catch(error => Alert.alert('讀取失敗', errorText(error))); };
    update();
    const app = AppState.addEventListener('change', state => { if (state === 'active') update(); });
    const native = trainingModule?.addListener('onTrainingReturn', update);
    return () => { app.remove(); native?.remove(); };
  }, [store, refresh]);
  useFocusEffect(useCallback(() => {
    if (store) void refresh(store).catch(error => Alert.alert('讀取失敗', errorText(error)));
  }, [store, refresh]));
  if (!store) return <SafeAreaView style={styles.root}><View style={styles.content}>
    <Text style={styles.title}>練球小島</Text>{fatal ? <Card><Copy>{fatal}</Copy><Button onPress={() => {setFatal(''); void boot();}}>重試</Button></Card> : <ActivityIndicator color="white" size="large"/>}
  </View></SafeAreaView>;
  const db = store;
  const daily = selected ? days(rows, selected) : [];
  const todayDay = localDay(new Date(snapshotTime));
  const today = daily.find(d => d.day === todayDay);
  const todayDuration = rows.filter(r => r.day === todayDay).reduce((sum, r) => sum + r.duration_ms, 0);
  const pick = (key: string) => setComparison(keys => keys.includes(key) ? keys.filter(k => k !== key) : [...keys.slice(-1), key]);
  const compare = () => {
    const items = compareMode === 'day' ? daily.map(d => ({key: d.day, label: d.day, shots: d.shots, made: d.made,
      ms: rows.filter(r => r.day === d.day).reduce((sum, r) => sum + r.duration_ms, 0)}))
      : rows.map(r => ({key: String(r.id), label: `${r.day} ${new Date(r.started_at).toLocaleTimeString()} ${r.title}`, shots: r.shots, made: r.made, ms: r.duration_ms}));
    const chosen = items.filter(r => comparison.includes(r.key)).reverse();
    if (chosen.length !== 2) {
      setComparison([]); Alert.alert('紀錄已更新', '請重新選取兩筆紀錄比較。'); return;
    }
    const [a, b] = chosen;
    const delta = rate(b.shots, b.made) - rate(a.shots, a.made);
    setSheet({kind: 'compare', text: `${a.label}\n↓\n${b.label}\n\n出手 ${a.shots} → ${b.shots}\n進球 ${a.made} → ${b.made}\n命中率 ${rate(a.shots, a.made).toFixed(1)}% → ${rate(b.shots, b.made).toFixed(1)}%\n變化 ${delta >= 0 ? '+' : ''}${delta.toFixed(1)} 個百分點\n訓練時間 ${duration(a.ms)} → ${duration(b.ms)}`});
  };
  const askRemove = (row: Session) => Alert.alert('移至垃圾桶？', '紀錄與影片可在 30 天內還原。', [
    {text: '取消', style: 'cancel'}, {text: '移至垃圾桶', style: 'destructive', onPress: () => void run(async () => {
      await db.remove(row.id); setSheet(undefined); setComparison([]); await refresh(db);
    })},
  ]);
  const back = () => {
    if (router.canGoBack()) router.back();
    else if (selected && screen !== 'home') router.replace({pathname: '/player/[player]', params: {player: String(selected)}});
    else router.replace('/');
  };
  const showTrash = () => router.push({pathname: '/trash', params: selected ? {player: String(selected)} : {}});
  return <SafeAreaView style={styles.root}>
    <StatusBar style="light"/>
    <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
      <Text style={styles.eyebrow}>SWISH ISLAND</Text>
      {(player || screen !== 'home') && <Button onPress={back}>{screen === 'home' ? '‹ 切換球員' : '‹ 回球員首頁'}</Button>}
      <Text style={styles.title}>{screen === 'trash' ? '垃圾桶' : screen === 'history' ? `${player?.name ?? ''} 的進步` : player ? `${player.name} 的練球小島` : '今天，誰來練球？'}</Text>
      {screen === 'home' && <>
        <Image source={require('../assets/island_court.png')} style={styles.hero} resizeMode="cover" accessibilityLabel="海洋中的海島籃球場"/>
        {!player ? <Card><Heading>選一位球員</Heading><Copy>每個人的成績與影片分開保存。</Copy>
          {players.map(p => <Button key={p.id} onPress={() => router.push({pathname: '/player/[player]', params: {player: String(p.id)}})}>{p.name}　→</Button>)}
          <Button primary onPress={() => setSheet({kind: 'player'})}>＋ 新增球員</Button>
        </Card> : loadedPlayer !== selected ? <ActivityIndicator color="white" accessibilityLabel="載入球員資料"/> : <>
          <Card><Copy>今天已完成 {today?.sessions ?? 0} 輪</Copy><Heading>{today?.made ?? 0} 球進球</Heading>
            <Copy>{counts(today?.shots ?? 0, today?.made ?? 0)}{`\n訓練 ${duration(todayDuration)}`}</Copy></Card>
          <Card><Heading>今天的目標</Heading><Copy>{goalLabel(goal)}</Copy>
            {Platform.OS === 'ios' ? <Button primary onPress={() => router.push({pathname: '/player/[player]/video', params: {player: String(player.id)}})}>選影片做 AI 分析　→</Button> : <>
            <Copy>達標有提示音，並繼續記錄加練。休息時暫停計數，影片繼續保存。</Copy>
            <Button primary disabled={busy || !trainingModule} onPress={() => void run(async () => { await startTraining(player.id, goal, court); })}>開始訓練　→</Button>
            {!trainingModule && <Copy>即時相機訓練需要 Android 開發版。</Copy>}</>}
            <Button onPress={() => setSheet({kind: 'goals'})}>{Platform.OS === 'ios' ? '設定訓練目標' : '設定目標與出手點'}</Button>
            <Button onPress={() => router.push({pathname: '/player/[player]/history', params: {player: String(player.id)}})}>歷史成績與進步比較</Button></Card>
          <Button onPress={() => setSheet({kind: 'player', player})}>編輯球員姓名</Button>
        </>}
        <Button onPress={showTrash}>垃圾桶 · 保留 30 天</Button>
      </>}
      {screen === 'history' && <>
        <Card><Heading>比較自己的進步</Heading><Copy>選兩個日期或兩輪訓練，查看出手、進球、命中率與時間。</Copy>
          <SwitchRow label="改為每輪比較" value={compareMode === 'session'} onChange={v => {setCompareMode(v ? 'session' : 'day'); setComparison([]);}}/>
          <Button primary disabled={comparison.length !== 2} onPress={compare}>比較已選的 {comparison.length} 筆</Button></Card>
        {!rows.length && <Card><Copy>完成第一輪訓練後，就能在這裡查看進步。</Copy></Card>}
        {compareMode === 'day' && daily.map(d => <Card key={d.day}><Heading>{d.day}</Heading><Copy>{d.sessions} 輪 · {counts(d.shots, d.made)}</Copy>
          <Button onPress={() => pick(d.day)}>{comparison.includes(d.day) ? '✓ 已選取' : '選取比較'}</Button>
          {Platform.OS !== 'ios' && <Button onPress={() => void run(async () => setSheet({kind: 'map', points: await db.dayPoints(player!.id, d.day), edited: rows.some(r => r.day === d.day && !!r.edited)}))}>當日出手位置圖</Button>}</Card>)}
        <Text style={[styles.title, {fontSize: 22}]}>每輪紀錄</Text>
        {rows.map(r => <Card key={r.id}><Heading>{r.title}</Heading><Copy>{r.day} · {new Date(r.started_at).toLocaleTimeString()}{'\n'}{counts(r.shots, r.made)}{'\n'}訓練 {duration(r.duration_ms)}{r.state === 'interrupted' ? ' · 中斷後復原' : ''}</Copy>
          {compareMode === 'session' && <Button onPress={() => pick(String(r.id))}>{comparison.includes(String(r.id)) ? '✓ 已選取' : '選取比較'}</Button>}
          <Button onPress={() => setSheet({kind: 'session', session: r})}>查看這輪結果</Button></Card>)}
      </>}
      {screen === 'trash' && <>
        <Card><Copy>紀錄與影片可還原 30 天。到期後在 App 開啟時清理；Android 也有系統排程清理。</Copy></Card>
        {!trashed.length && <Card><Copy>垃圾桶是空的。</Copy></Card>}
        {trashed.map(r => <Card key={r.id}><Heading>{r.title}</Heading><Copy>{players.find(p => p.id === r.player_id)?.name} · {r.day}{'\n'}{counts(r.shots, r.made)}{'\n'}剩餘 {Math.max(0, Math.ceil((r.deleted_at + retentionMs - snapshotTime) / 86400000))} 天可還原</Copy>
          <Button disabled={busy} onPress={() => void run(async () => {await db.restore(r.id); await refresh(db);})}>還原紀錄與影片</Button></Card>)}
      </>}
      {busy && <ActivityIndicator color="white" accessibilityLabel="處理中"/>}
    </ScrollView>
    <Modal visible={!!sheet} animationType="slide" onRequestClose={() => {if (!busy) setSheet(undefined);}}>
      <SafeAreaView style={styles.root}><ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
        <Button disabled={busy} onPress={() => setSheet(undefined)}>‹ 關閉</Button>
        {sheet?.kind === 'player' && <PlayerForm initial={sheet.player} busy={busy} onSave={name => void run(async () => {
          await db.savePlayer(name, sheet.player?.id); await refresh(db); setSheet(undefined);
        })}/>}
        {sheet?.kind === 'goals' && <GoalForm initial={goal} initialCourt={court} busy={busy} onSave={(g, c) => void run(async () => {
          await db.saveGoal(player!.id, g, c); setGoal(g); setCourt(c); setSheet(undefined);
        })}/>}
        {sheet?.kind === 'session' && <Card><Heading>{sheet.session.title}</Heading>
          <Copy>{sheet.session.day} · {counts(sheet.session.shots, sheet.session.made)}{'\n'}訓練 {duration(sheet.session.duration_ms)}</Copy>
          <Copy>今天目標：{goalLabel(goalOf(sheet.session))}{'\n'}實際達成：{reached(goalOf(sheet.session), sheet.session.shots, sheet.session.made, sheet.session.duration_ms) ? '已達成' : goalLabel(goalOf(sheet.session)) === goalLabel(freeGoal) ? '自由訓練' : '尚未達成'}</Copy>
          {sheet.session.reached_ms >= 0 && <Copy>首次達標：{duration(sheet.session.reached_ms)}{'\n'}達標前：{counts(sheet.session.before_shots, sheet.session.before_made)}{'\n'}{!sheet.session.edited && `達標後：${counts(sheet.session.shots - sheet.session.before_shots, sheet.session.made - sheet.session.before_made)}`}</Copy>}
          {!!sheet.session.edited && <Copy>整輪成績已人工修正。影片、逐球位置與首次達標分界保留當時 AI 記錄。</Copy>}
          {!!sheet.session.note && <Copy>{sheet.session.note}</Copy>}
          {Platform.OS !== 'ios' && <Button onPress={() => void run(async () => setSheet({kind: 'map', points: await db.points(sheet.session.id), edited: !!sheet.session.edited}))}>這輪球場出手點</Button>}
          {!!sheet.session.video && <Button onPress={() => void run(async () => setSheet({kind: 'video', uri: db.videoUri(sheet.session.video)}))}>播放 AI 軌跡與統計影片</Button>}
          <Button onPress={() => setSheet({kind: 'edit', session: sheet.session})}>編輯紀錄</Button>
          <Button onPress={() => askRemove(sheet.session)}>移至垃圾桶</Button></Card>}
        {sheet?.kind === 'edit' && <EditForm initial={sheet.session} players={players} busy={busy} onSave={values => void run(async () => {
          await db.edit(sheet.session.id, values); await refresh(db); setSheet(undefined);
        })}/>}
        {sheet?.kind === 'map' && <Card><Heading>球場出手位置</Heading><CourtMap points={sheet.points} edited={sheet.edited}/></Card>}
        {sheet?.kind === 'video' && <Card><Heading>這輪的訓練影片</Heading><Video uri={sheet.uri}/><Copy>保留訓練與休息過程、AI 軌跡及統計畫面。</Copy></Card>}
        {sheet?.kind === 'compare' && <Card><Heading>自己的進步</Heading><Copy>{sheet.text}</Copy></Card>}
      </ScrollView></SafeAreaView>
    </Modal>
  </SafeAreaView>;
}
