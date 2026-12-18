import { useState } from 'react';
import { Platform } from 'react-native';
import type { Goal, Player, Session } from './domain';
import type { Edit } from './store';
import { Button, Card, Copy, Field, Heading, SwitchRow } from './ui';

export function PlayerForm({initial, busy, onSave}: {initial?: Player; busy: boolean; onSave: (name: string) => void}) {
  const [name, setName] = useState(initial?.name ?? '');
  return <Card><Heading>{initial ? '編輯球員' : '新增球員'}</Heading><Field label="姓名或暱稱（1～30 字）" value={name} onChangeText={setName} autoFocus/>
    <Button primary disabled={busy} onPress={() => onSave(name)}>儲存球員</Button></Card>;
}
export function GoalForm({initial, initialCourt, busy, onSave}: {initial: Goal; initialCourt: boolean; busy: boolean; onSave: (g: Goal, c: boolean) => void}) {
  const [shots, setShots] = useState(initial.shots ? String(initial.shots) : '');
  const [made, setMade] = useState(initial.made ? String(initial.made) : '');
  const [minutes, setMinutes] = useState(initial.seconds ? String(initial.seconds / 60) : '');
  const [all, setAll] = useState(initial.all);
  const [court, setCourt] = useState(initialCourt);
  return <Card><Heading>設定今天的目標</Heading><Copy>{Platform.OS === 'ios' ? '分析完成後，可在這輪結果查看是否達標。' : '留空表示不設定。達標後提示並繼續記錄。'}</Copy>
    <Field label="出手次數" value={shots} onChangeText={setShots} keyboardType="number-pad"/>
    <Field label="進球數" value={made} onChangeText={setMade} keyboardType="number-pad"/>
    <Field label="訓練分鐘" value={minutes} onChangeText={setMinutes} keyboardType="decimal-pad"/>
    <SwitchRow label={all ? '全部目標達成' : '任一目標達成'} value={all} onChange={setAll}/>
    {Platform.OS !== 'ios' && <SwitchRow label="記錄球場出手點（開始前校正）" value={court} onChange={setCourt}/>}
    <Button primary disabled={busy} onPress={() => onSave({shots: Number(shots), made: Number(made), seconds: Number(minutes) * 60, all}, court)}>儲存目標</Button></Card>;
}
export function EditForm({initial, players, busy, onSave}: {initial: Session; players: Player[]; busy: boolean; onSave: (v: Edit) => void}) {
  const [player, setPlayer] = useState(initial.player_id);
  const [day, setDay] = useState(initial.day);
  const [title, setTitle] = useState(initial.title);
  const [note, setNote] = useState(initial.note);
  const [shots, setShots] = useState(String(initial.shots));
  const [made, setMade] = useState(String(initial.made));
  const [seconds, setSeconds] = useState(String(initial.duration_ms / 1000));
  return <Card><Heading>編輯這輪紀錄</Heading><Copy>可修正 AI 漏算或誤判。影片、逐球位置與首次達標分界保留原始資料。</Copy>
    <Copy>球員</Copy>{players.map(p => <Button key={p.id} onPress={() => setPlayer(p.id)}>{player === p.id ? '✓ ' : ''}{p.name}</Button>)}
    <Field label="日期 YYYY-MM-DD" value={day} onChangeText={setDay}/><Field label="訓練名稱" value={title} onChangeText={setTitle}/>
    <Field label="出手次數" value={shots} onChangeText={setShots} keyboardType="number-pad"/>
    <Field label="進球數" value={made} onChangeText={setMade} keyboardType="number-pad"/>
    <Field label="訓練秒數（不含暫停）" value={seconds} onChangeText={setSeconds} keyboardType="decimal-pad"/>
    <Field label="備註" value={note} onChangeText={setNote} multiline/>
    <Button primary disabled={busy} onPress={() => onSave({player_id: player, day, title, note, shots: Number(shots), made: Number(made), duration_ms: Math.round(Number(seconds) * 1000)})}>儲存修改</Button></Card>;
}
