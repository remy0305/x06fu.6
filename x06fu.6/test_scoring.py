import sys
from pathlib import Path
import unittest
import csv
import json
sys.path.insert(0, str(Path(__file__).resolve().parent / 'BE'))
from scoring import BasketTrajectory
from app import GameStats, VideoProcessor, ProcessingMode

def observations(x, y):
    return [{'class': 3, 'confidence': .8, 'box': (100, 100, 200, 200)},
            {'class': 0, 'confidence': .15, 'box': (x-5, y-5, x+5, y+5)}]

class ScoringTests(unittest.TestCase):
    def trajectory(self, points, shot_open=True):
        detector = BasketTrajectory()
        return [detector.update(observations(x, y), i/30, 1, shot_open, .7)
                for i, (x, y) in enumerate(points)]

    def test_downward_pass_is_confirmed(self):
        results = self.trajectory([(150,80), (150,105), (150,140), (150,185), (150,220)])
        self.assertEqual(sum(p is not None for p in results), 1)

    def test_rim_bounce_is_not_a_make(self):
        results = self.trajectory([(150,80), (150,125), (150,85), (230,110), (240,220)])
        self.assertFalse(any(results))

    def test_ball_held_below_hoop_is_not_a_make(self):
        self.assertFalse(any(self.trajectory([(150,220), (150,230), (150,240)])))

    def test_no_shot_cannot_score(self):
        self.assertFalse(any(self.trajectory([(150,80), (150,140), (150,220)], False)))

    def test_ball_falling_outside_hoop_is_not_a_make(self):
        self.assertFalse(any(self.trajectory([(150,80), (220,140), (230,220)])))

    def test_only_one_basket_per_shot(self):
        stats = GameStats(30)
        stats.register_shot(0)
        self.assertTrue(stats.register_basket(30))
        self.assertFalse(stats.register_basket(60))
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (1, 1))

    def test_sustained_pose_counts_once(self):
        stats = GameStats(30)
        for frame in range(120):
            stats.observe_shot(True, frame)
        self.assertEqual(stats.shots_attempted, 1)
        for frame in range(120, 135):
            stats.observe_shot(False, frame)
        stats.observe_shot(True, 135)
        self.assertEqual(stats.shots_attempted, 2)

    def test_expired_approach_cannot_score(self):
        detector = BasketTrajectory()
        detector.update(observations(150,80), 0, 1, True, .7)
        detector.update(observations(150,100), .03, 1, True, .7)
        self.assertIsNone(detector.update(observations(150,220), 1.5, 1, True, .7))

    def test_short_occlusion_preserves_a_downward_crossing(self):
        detector = BasketTrajectory()
        detector.update(observations(230,50), 0, 1, True, .7)
        detector.update(observations(210,70), .03, 1, True, .7)
        detector.update(observations(195,90), .06, 1, True, .7)
        detector.update(observations(150,180), .76, 1, True, .7)
        self.assertIsNotNone(detector.update(observations(150,220), .8, 1, True, .7))

    def test_occluded_ball_falling_beside_rim_is_rejected(self):
        detector = BasketTrajectory()
        detector.update(observations(230,50), 0, 1, True, .7)
        detector.update(observations(220,70), .03, 1, True, .7)
        detector.update(observations(215,90), .06, 1, True, .7)
        self.assertIsNone(detector.update(observations(215,180), .76, 1, True, .7))
        self.assertIsNone(detector.update(observations(215,220), .8, 1, True, .7))

    def test_weak_pose_without_ball_release_is_rejected(self):
        stats = GameStats(30)
        detections = [{'class': 2, 'confidence': .8, 'box': (100,200,200,500)},
                      {'class': 4, 'confidence': .35, 'box': (100,200,200,500)}]
        for frame in range(10):
            stats.observe_detections(detections, .5, frame)
        self.assertEqual(stats.shots_attempted, 0)

    def test_weak_pose_with_rising_ball_is_confirmed(self):
        stats = GameStats(30)
        for frame, y in enumerate([180,160,140]):
            detections = [{'class': 2, 'confidence': .8, 'box': (100,200,200,500)},
                          {'class': 4, 'confidence': .35, 'box': (100,200,200,500)},
                          {'class': 0, 'confidence': .6, 'box': (140,y-10,160,y+10)}]
            stats.observe_detections(detections, .5, frame)
        self.assertEqual(stats.shots_attempted, 1)

    def test_jumping_with_a_held_ball_is_not_a_weak_shot(self):
        stats = GameStats(30)
        for frame, shift in enumerate([0,20,40]):
            detections = [{'class': 2, 'confidence': .8, 'box': (100,200-shift,200,500-shift)},
                          {'class': 4, 'confidence': .35, 'box': (100,200-shift,200,500-shift)},
                          {'class': 0, 'confidence': .6, 'box': (140,160-shift,160,180-shift)}]
            stats.observe_detections(detections, .5, frame)
        self.assertEqual(stats.shots_attempted, 0)

    def test_user_labeled_recordings(self):
        root = Path(__file__).resolve().parent
        clips = [('890289c7-bf2f-43b6-9885-4643b38adb0a', 5, 1),
                 ('ec4b4427-981e-4215-98b5-b4f19a941ef2', 8, 3),
                 ('f04481b3-1f7d-4f94-9a44-58ff27153af9', 1, 0)]
        for clip, shots, baskets in clips:
            with self.subTest(clip=clip):
                folder = root / 'diagnostics' / clip
                metadata = json.loads((folder / 'report.json').read_text())
                grouped = {}
                with (folder / 'detections.csv').open() as file:
                    for row in csv.DictReader(file):
                        grouped.setdefault(int(row['frame']), []).append({'class': int(row['class']),
                            'confidence': float(row['confidence']),
                            'box': tuple(float(row[k]) for k in ['x1','y1','x2','y2'])})
                processor = VideoProcessor('test', None, None, False, ProcessingMode.STATS_ONLY)
                stats = GameStats(metadata['fps'])
                for frame in range(metadata['frames']):
                    processor._process_observations(grouped.get(frame, []), stats, frame)
                self.assertEqual((stats.shots_attempted, stats.baskets_made), (shots, baskets))

    def process_path(self, stats, points, start=0):
        processor = VideoProcessor('test', None, None, False, ProcessingMode.STATS_ONLY)
        for frame, (x, y) in enumerate(points, start):
            processor._process_observations(observations(x, y), stats, frame)

    def test_unseen_shooter_make_adds_attempt_and_score(self):
        stats = GameStats(30)
        self.process_path(stats, [(150,80), (150,140), (150,220), (150,230), (150,240)])
        stats.observe_shot(True, 5)
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (1, 1))

    def test_visible_shot_make_does_not_add_an_attempt(self):
        stats = GameStats(30)
        stats.register_shot(0)
        self.process_path(stats, [(150,80), (150,140), (150,220)], 30)
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (1, 1))

    def test_unseen_rim_bounce_does_not_add_attempt_or_score(self):
        stats = GameStats(30)
        self.process_path(stats, [(150,80), (150,125), (150,85), (230,110), (240,220)])
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (0, 0))

    def test_new_unseen_make_after_expired_miss(self):
        stats = GameStats(30)
        stats.register_shot(0)
        self.process_path(stats, [(150,80), (150,140), (150,220)], 180)
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (2, 1))

    def test_separate_unseen_makes_count_separately(self):
        stats = GameStats(30)
        self.process_path(stats, [(150,80), (150,140), (150,220)])
        self.process_path(stats, [(150,80), (150,140), (150,220)], 60)
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (2, 2))

    def test_in_basket_box_alone_cannot_infer_a_shot(self):
        stats = GameStats(30)
        processor = VideoProcessor('test', None, None, False, ProcessingMode.STATS_ONLY)
        for frame in range(90):
            processor._process_observations([{'class': 1, 'confidence': .99,
                'box': (100,100,200,200)}], stats, frame)
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (0, 0))

    def test_half_second_basket_cooldown(self):
        stats = GameStats(30)
        stats.register_shot(0)
        self.assertTrue(stats.register_basket(40))
        stats.register_shot(45)
        self.assertFalse(stats.register_basket(54))
        self.assertTrue(stats.register_basket(55))
        self.assertEqual((stats.shots_attempted, stats.baskets_made), (2, 2))

    def test_hoop_reacquisition_resets_previous_path(self):
        detector = BasketTrajectory()
        detector.update(observations(150,80), 0, 1, True, .7)
        detector.update(observations(150,140), .03, 1, True, .7)
        moved = [{'class': 3, 'confidence': .8, 'box': (300, 100, 400, 200)},
                 {'class': 0, 'confidence': .5, 'box': (345, 215, 355, 225)}]
        self.assertIsNone(detector.update(moved, 1.5, 1, True, .7))
        self.assertEqual(detector.hoop, (300,100,400,200))

if __name__ == '__main__':
    unittest.main()
