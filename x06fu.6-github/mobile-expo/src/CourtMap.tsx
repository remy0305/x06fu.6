import { Text, View } from 'react-native';
import Svg, { Rect, Circle, Path, Line, G } from 'react-native-svg';
import type { ShotPoint } from './domain';

export function CourtMap({ points, edited = false }: {points: ShotPoint[]; edited?: boolean}) {
  const located = points.filter(p => p.x !== null && p.y !== null && Number.isFinite(p.x) && Number.isFinite(p.y));
  return <View>
    <Text>逐球 {points.length} 球 · 已定位 {located.length} 球 · 位置未知 {points.length - located.length} 球</Text>
    <Text style={{marginVertical: 12}}>上方是籃框與底線。綠：進球　紅：未進　灰：結果未確認。位置是校正後估計。</Text>
    <Svg viewBox="-8 -0.5 16 15" width="100%" height={330} accessibilityLabel="球場出手位置圖">
      <Rect x={-7.5} y={0} width={15} height={14} rx={0.25} fill="#E8A668" />
      <G stroke="white" strokeWidth={0.055} fill="none">
        <Rect x={-7.5} y={0} width={15} height={14}/><Rect x={-2.45} y={0} width={4.9} height={5.8}/>
        <Circle cx={0} cy={5.8} r={1.8}/><Line x1={-.9} y1={1.2} x2={.9} y2={1.2}/>
        <Circle cx={0} cy={1.575} r={.225}/><Path d="M -6.6 0 V 2.99 A 6.75 6.75 0 0 0 6.6 2.99 V 0"/>
      </G>
      {located.map((p, i) => <Circle key={i} cx={p.x!} cy={p.y!} r={.2} stroke="white" strokeWidth={.04}
        fill={p.outcome === '確認進球' ? '#1A8B59' : p.outcome === '確認未進' ? '#BE313C' : '#556173'}/>) }
    </Svg>
    {!points.length && <Text>這筆紀錄沒有逐球位置資料，舊版訓練不會補造出手點。</Text>}
    {edited && <Text>合計曾被編輯；圖中仍保留原始 AI 逐球資料。</Text>}
  </View>;
}
