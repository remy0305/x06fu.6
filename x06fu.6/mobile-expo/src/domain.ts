export type Goal = { shots: number; made: number; seconds: number; all: boolean };
export const freeGoal: Goal = { shots: 0, made: 0, seconds: 0, all: true };
export type Player = { id: number; name: string };
export type Session = {
  id: number; player_id: number; started_at: number; ended_at: number; day: string;
  shots: number; made: number; state: 'active' | 'saved' | 'interrupted';
  title: string; note: string; duration_ms: number; goal_shots: number; goal_made: number;
  goal_seconds: number; goal_all: number; reached_ms: number; before_shots: number;
  before_made: number; video: string; deleted_at: number; edited: number;
};
export type ShotPoint = { shot_id: number; x: number | null; y: number | null; outcome: string; reason: string };
export type Day = { day: string; sessions: number; shots: number; made: number };
export const retentionMs = 30 * 24 * 60 * 60 * 1000;

export function validateGoal(goal: Goal): Goal {
  if (typeof goal.all !== 'boolean' || ![goal.shots, goal.made, goal.seconds].every(Number.isSafeInteger)
      || goal.shots < 0 || goal.shots > 10000 || goal.made < 0 || goal.made > 10000
      || goal.seconds < 0 || goal.seconds > 86400) throw Error('目標需為整數；球數最多 10000、時間最多 24 小時');
  return goal;
}
export function goalOf(s: Session): Goal {
  return { shots: s.goal_shots, made: s.goal_made, seconds: s.goal_seconds, all: !!s.goal_all };
}
export function reached(goal: Goal, shots: number, made: number, durationMs: number): boolean {
  const checks = [goal.shots > 0 ? shots >= goal.shots : null,
    goal.made > 0 ? made >= goal.made : null, goal.seconds > 0 ? durationMs >= goal.seconds * 1000 : null]
    .filter((v): v is boolean => v !== null);
  return checks.length > 0 && (goal.all ? checks.every(Boolean) : checks.some(Boolean));
}
export function duration(ms: number): string {
  const seconds = Math.floor(Math.max(0, ms) / 1000);
  return `${Math.floor(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}`;
}
export function goalLabel(goal: Goal): string {
  const parts = [goal.shots ? `出手 ${goal.shots} 次` : '', goal.made ? `進球 ${goal.made} 球` : '',
    goal.seconds ? `時間 ${duration(goal.seconds * 1000)}` : ''].filter(Boolean);
  return parts.length ? parts.join(' ／ ') + (parts.length > 1 ? (goal.all ? ' · 全部達成' : ' · 任一達成') : '')
    : '自由訓練 · 手動結束';
}
export function rate(shots: number, made: number): number { return shots ? 100 * made / shots : 0; }
export function counts(shots: number, made: number): string {
  return `出手 ${shots}　進球 ${made}　命中率 ${rate(shots, made).toFixed(1)}%`;
}
export function days(rows: Session[], playerId: number): Day[] {
  const grouped = new Map<string, Day>();
  for (const r of rows) {
    if (r.player_id !== playerId || r.deleted_at || r.state === 'active') continue;
    const day = grouped.get(r.day) ?? { day: r.day, sessions: 0, shots: 0, made: 0 };
    day.sessions++; day.shots += r.shots; day.made += r.made; grouped.set(r.day, day);
  }
  return [...grouped.values()].sort((a, b) => b.day.localeCompare(a.day));
}
export function localDay(date = new Date()): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}
export function validateEdit(input: Pick<Session, 'player_id' | 'day' | 'title' | 'note' | 'shots' | 'made' | 'duration_ms'>) {
  const { player_id, day, title, note, shots, made, duration_ms } = input;
  if (!Number.isSafeInteger(player_id) || player_id <= 0) throw Error('請選擇球員');
  const parsed = new Date(`${day}T12:00:00`);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(day) || !Number.isFinite(parsed.getTime()) || localDay(parsed) !== day)
    throw Error('日期格式為 YYYY-MM-DD，請填有效日期');
  if (!title.trim() || title.length > 80 || note.length > 2000) throw Error('名稱限 1～80 字、備註最多 2000 字');
  if (![shots, made, duration_ms].every(Number.isSafeInteger) || shots < 0 || shots > 2147483647 || made < 0 || made > shots
      || duration_ms < 0 || duration_ms > 7 * 86400000) throw Error('進球不可大於出手，時間與球數需為合理的非負整數');
}
export function playerName(raw: string): string {
  const name = raw.trim();
  if (!name || [...name].length > 30) throw Error('姓名請填 1～30 字');
  return name;
}
export function videoName(name: string): boolean { return /^training-[0-9]+\.mp4$/.test(name); }
