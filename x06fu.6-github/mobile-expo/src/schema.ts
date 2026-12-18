// Matches the preserved Android TrainingStore schema 3. Never change its columns independently.
export const schema = `
CREATE TABLE players (id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE);
CREATE TABLE sessions (
 id INTEGER PRIMARY KEY AUTOINCREMENT,player_id INTEGER NOT NULL REFERENCES players(id),
 started_at INTEGER NOT NULL,ended_at INTEGER NOT NULL,day TEXT NOT NULL,
 shots INTEGER NOT NULL DEFAULT 0 CHECK(shots>=0),made INTEGER NOT NULL DEFAULT 0 CHECK(made>=0 AND made<=shots),
 state TEXT NOT NULL CHECK(state IN ('active','saved','interrupted')),
 title TEXT NOT NULL DEFAULT '投籃訓練',note TEXT NOT NULL DEFAULT '',duration_ms INTEGER NOT NULL DEFAULT 0,
 goal_shots INTEGER NOT NULL DEFAULT 0,goal_made INTEGER NOT NULL DEFAULT 0,goal_seconds INTEGER NOT NULL DEFAULT 0,
 goal_all INTEGER NOT NULL DEFAULT 1,reached_ms INTEGER NOT NULL DEFAULT -1,
 before_shots INTEGER NOT NULL DEFAULT 0,before_made INTEGER NOT NULL DEFAULT 0,
 video TEXT NOT NULL DEFAULT '',deleted_at INTEGER NOT NULL DEFAULT 0,edited INTEGER NOT NULL DEFAULT 0);
CREATE INDEX sessions_player_day ON sessions(player_id,day);
CREATE TABLE shot_points (session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
 shot_id INTEGER NOT NULL,x REAL,y REAL,outcome TEXT NOT NULL,reason TEXT NOT NULL,PRIMARY KEY(session_id,shot_id));
PRAGMA user_version=3;
`;
export const goalsSchema = `CREATE TABLE IF NOT EXISTS expo_goals (
 player_id INTEGER PRIMARY KEY REFERENCES players(id),shots INTEGER NOT NULL,made INTEGER NOT NULL,
 seconds INTEGER NOT NULL,all_required INTEGER NOT NULL,court INTEGER NOT NULL DEFAULT 1)`;
