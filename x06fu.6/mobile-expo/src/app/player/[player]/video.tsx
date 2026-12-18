import { useEffect, useRef, useState } from 'react';
import { Alert, ScrollView } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { router, useLocalSearchParams } from 'expo-router';
import Constants from 'expo-constants';
import { Directory, File, Paths } from 'expo-file-system';
import { openStore, type VideoJob } from '../../../store';
import { api, analysisServer, type AnalysisStatus } from '../../../videoAnalysis';
import { Button, Card, Copy, Field, Heading, styles } from '../../../ui';

function defaultServer() {
  if (process.env.EXPO_PUBLIC_SWISH_API_URL) return process.env.EXPO_PUBLIC_SWISH_API_URL;
  const host = Constants.expoConfig?.hostUri;
  return host ? `http://${new URL('http://' + host).hostname}:8000` : '';
}

export default function VideoTraining() {
  const {player} = useLocalSearchParams<{player: string}>();
  const playerId = Number(player);
  const [server, setServer] = useState(defaultServer);
  const [job, setJob] = useState<VideoJob | null>(null);
  const [ready, setReady] = useState(false);
  const [message, setMessage] = useState('');
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const [busy, setBusy] = useState(false);
  const picking = useRef(false);
  const upload = useRef<AbortController | null>(null);
  useEffect(() => () => upload.current?.abort(), []);
  useEffect(() => {
    let active = true;
    openStore().then(db => db.videoJob(playerId)).then(saved => {
      if (active) { setJob(saved); setReady(true); }
    }).catch(e => { if (active) setMessage(String(e.message)); });
    return () => { active = false; };
  }, [playerId, retry]);
  useEffect(() => {
    if (!job || job.player_id !== playerId || !ready) return;
    const controller = new AbortController();
    const {signal} = controller;
    const options = {signal};
    let cache: Directory | undefined;
    async function monitor(task: VideoJob) {
      setFailed(false);
      setMessage('正在連線到分析電腦…');
      const path = '/status/' + task.job;
      let status = await api<AnalysisStatus>(task.server, path, options);
      if (status.status === 'not_found') {
        await api(task.server, '/process/' + task.job, {method: 'POST', signal});
        status = {status: 'processing'};
      }
      while (!signal.aborted && status.status === 'processing') {
        setMessage(`電腦正在分析　${status.percentage ?? 0}%`);
        await new Promise(resolve => setTimeout(resolve, 1200));
        if (signal.aborted) return;
        status = await api<AnalysisStatus>(task.server, path, options);
      }
      if (signal.aborted) return;
      if (status.status !== 'completed') throw Error(status.message || '分析已中斷，請重新選取影片。');
      if (!status.stats || !status.duration_ms) throw Error('未收到分析秒數，請更新並重啟電腦後端。');
      setMessage('正在將成績和分析影片存入 iPhone…');
      cache = new Directory(Paths.cache, 'swish-' + task.job + '-' + Date.now());
      cache.create();
      const movie = await File.downloadFileAsync(task.server + '/download/' + task.job, new File(cache, 'result.mp4'));
      if (signal.aborted) return;
      const db = await openStore();
      await db.finishVideoJob(task, status.stats.shots, status.stats.baskets, status.duration_ms, movie);
      if (!signal.aborted) router.replace({pathname: '/player/[player]/history', params: {player}});
    }
    monitor(job).catch(e => {
      if (!signal.aborted) { setMessage(String(e.message)); setFailed(true); }
    }).finally(() => { if (cache?.exists) cache.delete(); });
    return () => controller.abort();
  }, [job, player, playerId, ready]);

  async function choose() {
    if (picking.current) return;
    picking.current = true;
    setBusy(true);
    const controller = new AbortController();
    upload.current = controller;
    const {signal} = controller;
    try {
      const base = analysisServer(server);
      setMessage('正在確認模型…');
      const health = await api<{analysis_ready: boolean; pose_model_present: boolean}>(base, '/health', {signal});
      if (!health.analysis_ready || !health.pose_model_present) throw Error('電腦尚未載入投籃或姿態模型，請檢查後端視窗。');
      const picked = await File.pickFileAsync({mimeTypes: ['video/mp4', 'video/quicktime', 'video/x-m4v']});
      if (signal.aborted || picked.canceled || !picked.result) { setMessage(''); return; }
      const file = picked.result;
      const data = new FormData();
      data.append('file', {uri: file.uri, name: file.name, type: file.type || (/\.mov$/i.test(file.name) ? 'video/quicktime' : 'video/mp4')} as unknown as Blob);
      setMessage('正在上傳影片…');
      const {file_id} = await api<{file_id: string}>(base, '/upload', {method: 'POST', body: data, signal});
      if (!/^[0-9a-f-]{36}$/i.test(file_id)) throw Error('伺服器回傳的影片編號無效。');
      const db = await openStore();
      const {goal} = await db.goal(playerId);
      await db.addVideoJob(playerId, base, file_id, goal);
      if (!signal.aborted) setJob(await db.videoJob(playerId));
    } catch (e) {
      if (!signal.aborted) setMessage(e instanceof Error ? e.message : String(e));
    } finally { picking.current = false; if (!signal.aborted) setBusy(false); }
  }
  async function forget(task: VideoJob) {
    try {
      await (await openStore()).forgetVideoJob(task.job);
      setJob(null); setFailed(false); setMessage('');
    } catch (e) { Alert.alert('無法清除工作', String(e)); }
  }
  return <SafeAreaView style={styles.root}><ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
    <Button onPress={() => router.replace({pathname: '/player/[player]', params: {player}})}>‹ 球員首頁</Button>
    <Card><Heading>投籃影片分析</Heading>
      <Copy>先用 iPhone 錄下球員和籃框，在「照片」裡分享並選「儲存到檔案」。電腦會分析影片的前 3 分鐘，完成後可回看骨架、出手和進球。</Copy>
      <Field label="分析電腦位址" editable={!job && !busy} autoCapitalize="none" autoCorrect={false}
        keyboardType="url" value={job?.server ?? server} onChangeText={setServer} placeholder="http://192.168.1.10:8000"/>
      {!job && <Button primary disabled={!ready || busy} onPress={() => void choose()}>選擇影片並分析</Button>}
      {!!message && <Copy>{message}</Copy>}
      {job && failed && <><Button primary onPress={() => setRetry(n => n + 1)}>重新連線</Button>
        <Button onPress={() => void forget(job)}>放棄這次結果並重選</Button></>}
      {!ready && !job && !!message && <Button onPress={() => setRetry(n => n + 1)}>重新讀取</Button>}
    </Card>
  </ScrollView></SafeAreaView>;
}
