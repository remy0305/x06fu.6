import test from 'node:test';
import assert from 'node:assert/strict';
import { days, freeGoal, goalLabel, reached, validateGoal, validateEdit, playerName, videoName } from '../src/domain.ts';

test('free training never reaches a zero target; any/all ignore unset goals', () => {
  assert.equal(reached(freeGoal, 100, 80, 999999), false);
  const g = {shots: 10, made: 5, seconds: 0, all: true};
  assert.equal(reached(g, 10, 4, 0), false);
  assert.equal(reached({...g, all: false}, 10, 4, 0), true);
  assert.equal(reached(g, 10, 5, 0), true);
  assert.equal(reached({...freeGoal, seconds: 60}, 0, 0, 59999), false);
  assert.equal(reached({...freeGoal, seconds: 60}, 0, 0, 60000), true);
  assert.match(goalLabel(g), /全部達成/);
});
test('goals reject nonfinite, fractional and excessive values', () => {
  for (const g of [{...freeGoal, made: NaN}, {...freeGoal, shots: 1.5}, {...freeGoal, seconds: 86401}, {...freeGoal, made: -1}])
    assert.throws(() => validateGoal(g));
});
test('daily rate uses weighted counts and excludes other players, active and trash', () => {
  const row = {player_id: 1, day: '2026-10-19', state: 'saved', deleted_at: 0};
  const result = days([{...row, shots: 1, made: 1}, {...row, shots: 9, made: 0},
    {...row, shots: 100, made: 99, deleted_at: 1}, {...row, shots: 100, made: 99, state: 'active'},
    {...row, shots: 100, made: 99, player_id: 2}], 1);
  assert.deepEqual(result, [{day: row.day, sessions: 2, shots: 10, made: 1}]);
});
test('record edits validate dates, player, counts and duration', () => {
  const edit = {player_id: 1, day: '2026-10-19', title: '練球', note: '', shots: 10, made: 8, duration_ms: 60000};
  validateEdit(edit);
  for (const values of [{day: '2026-02-30'}, {day: '2026-2-1'}, {made: 11}, {shots: 1.5}, {shots: 2147483648}, {duration_ms: -1}, {player_id: 0}, {title: ' '}])
    assert.throws(() => validateEdit({...edit, ...values}));
});
test('names count Unicode characters; video paths cannot leave private directory', () => {
  assert.equal(playerName('  球員 🏀  '), '球員 🏀');
  assert.throws(() => playerName('🏀'.repeat(31)));
  assert.equal(videoName('training-12.mp4'), true);
  for (const name of ['../training-12.mp4', '/training-12.mp4', 'training-12.mp4/../a', '']) assert.equal(videoName(name), false);
});
