import cv2
import numpy as np
from ultralytics import YOLO
from fastapi import FastAPI, File, UploadFile, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse
from pathlib import Path
import shutil
import uuid
import uvicorn
import threading
from collections import deque
from enum import Enum
import time
import json  # Added to parse custom thresholds
import os
import subprocess
from scoring import BasketTrajectory
import v19_engine  # 1.9.0：出手／進球數改用 Android App 1.9.0 的判定
from analysis_overlay import AnalysisOverlay, POSE_PATH

PROJECT_ROOT = Path(__file__).resolve().parent

# ==================== CONFIGURATION ====================
class Config:
    """Centralized configuration for the application."""
    DEBUG_VISUALIZATION = True
    # Paths
    UPLOAD_DIR = PROJECT_ROOT / "uploads"
    PROCESSED_DIR = PROJECT_ROOT / "processed"
    MODEL_PATH = Path(os.environ.get("SWISHAI_MODEL_PATH", str(PROJECT_ROOT.parent / "train-4/weights/best.pt"))).resolve()

    # Video Constraints
    MAX_DURATION_SECONDS = 180  # Max processing limit (3 mins)
    TEST_MODE_DURATION = 15     # Duration for test mode

    # Retention Policy
    RETENTION_SECONDS = int(os.environ.get('SWISHAI_RETENTION_SECONDS', '0'))  # Keep source videos by default.
    CLEANUP_INTERVAL = 60       # Run cleanup check every 60 seconds

    # Physics & Rules (Time in seconds)
    SHOT_COOLDOWN = 1.5     # if the model recognizes a shot,  it wait 1.5 seconds before counting another. Prevente a single shot from being counted 10 times in 10 consecutive frames 
    BASKET_COOLDOWN = 0.5   # Minimum video-time interval between counted baskets.
    ANIMATION_DURATION = 2.0

    # Confidence Thresholds
    THRESHOLDS = {
        0: 0.15,    # Ball display; scoring independently uses continuity at lower confidence.
        1: 0.25,    # Ball in Basket
        2: 0.5,     # Player
        3: 0.5,     # Basket
        4: 0.5      # Player Shooting
    }

    # Colors (BGR Format for OpenCV)
    COLORS = {
        0: (0, 255, 255),    # Ball (Yellow)
        1: (0, 215, 255),    # Ball in Basket (Gold)
        2: (255, 120, 40),   # Player (Blue)
        3: (255, 255, 0),    # Basket (Cyan)
        4: (255, 100, 0),    # Player Shooting (Blue)
    }
    
    CLASSES = {
        0: "Ball",
        1: "Ball in Basket",
        2: "Player",
        3: "Basket",
        4: "Player Shooting"
    }

# Ensure directories exist
Config.UPLOAD_DIR.mkdir(exist_ok=True)
Config.PROCESSED_DIR.mkdir(exist_ok=True)

# ==================== ENUMS ====================
class ProcessingMode(str, Enum):
    STATS_ONLY = "stats_only"
    STATS_EFFECTS = "stats_effects"
    FULL_TRACKING = "full_tracking"

# ==================== GLOBAL STATE ====================
processing_status = {}
preview_frames = {}
stop_flags = {}

# ==================== AI MODEL ====================
def load_model():
    """Loads the YOLO model with error handling."""
    print("🔄 Loading AI Model...")
    if not Config.MODEL_PATH.exists():
        raise FileNotFoundError(f"❌ Model not found at {Config.MODEL_PATH}")
    model = YOLO(str(Config.MODEL_PATH))
    if len(model.names) != 5:
        raise ValueError('SwishAI requires the original five-class basketball model.')
    # This checkpoint stores numeric labels; its validation images use the
    # original SwishAI class order. Keep readable names in tracking results.
    if all(str(model.names[i]) == str(i) for i in Config.CLASSES):
        model.model.names = Config.CLASSES.copy()
    elif any(model.names[i].lower() != name.lower() for i, name in Config.CLASSES.items()):
        raise ValueError('Model class order does not match SwishAI.')
    print("✅ Model loaded successfully!")
    return model

yolo_model = None
model_lock = threading.Lock()

def get_model():
    global yolo_model
    with model_lock:
        if yolo_model is None:
            yolo_model = load_model()
    return yolo_model

# ==================== CLEANUP SERVICE ====================
class AutoCleanup:
    """Background service to delete old files and free up space."""
    
    @staticmethod
    def start():
        """Starts the cleanup thread."""
        thread = threading.Thread(target=AutoCleanup._cleanup_loop, daemon=True)
        thread.start()
        print(f"🧹 Auto-Cleanup started. Retention: {Config.RETENTION_SECONDS}s")

    @staticmethod
    def _cleanup_loop():
        """Runs periodically to remove old files."""
        while True:
            time.sleep(Config.CLEANUP_INTERVAL)
            try:
                now = time.time()
                deleted_count = 0
                
                # 1. Clean Uploads
                for f in Config.UPLOAD_DIR.iterdir():
                    if f.is_file() and (now - f.stat().st_mtime) > Config.RETENTION_SECONDS:
                        try:
                            f.unlink()
                            deleted_count += 1
                        except Exception: pass

                # 2. Clean Processed Videos
                for f in Config.PROCESSED_DIR.iterdir():
                    if f.is_file() and (now - f.stat().st_mtime) > Config.RETENTION_SECONDS:
                        try:
                            f.unlink()
                            deleted_count += 1
                        except Exception: pass

                # 3. Clean Memory (Status Dictionary) (To avoid Memory Leak)
                # Remove keys that haven't been updated in a while (using a simplified heuristic here)
                # Since we don't timestamp status updates, we'll just check if the file exists on disk.
                # If file is gone (deleted above), remove status.
                keys_to_remove = []
                for file_id in processing_status:
                    # Check if any file related to this ID still exists
                    has_files = any(Config.UPLOAD_DIR.glob(f"{file_id}.*")) or \
                                any(Config.PROCESSED_DIR.glob(f"{file_id}*"))
                    
                    if not has_files and processing_status[file_id]['status'] != 'processing':
                        keys_to_remove.append(file_id)
                
                for k in keys_to_remove:
                    del processing_status[k]

                if deleted_count > 0:
                    print(f"🧹 Auto-Cleanup: Removed {deleted_count} old files.")

            except Exception as e:
                print(f"⚠️ Cleanup Error: {e}")

# ==================== LOGIC CLASSES ====================

class GameStats:
    """Handles the logic for tracking shots, baskets, and percentages."""
    def __init__(self, fps):
        self.fps = fps
        self.shots_attempted = 0
        self.baskets_made = 0
        
        #calculate how many frames the cooldown lasts based on the FPS of the video
        self.shot_cooldown_frames = int(fps * Config.SHOT_COOLDOWN)
        self.basket_cooldown_frames = int(fps * Config.BASKET_COOLDOWN)
        self.anim_duration_frames = int(fps * Config.ANIMATION_DURATION)
        
        self.last_shot_frame = -self.shot_cooldown_frames
        self.last_basket_frame = -self.basket_cooldown_frames
        
        self.basket_position = None
        self.last_known_basket_pos = None
        self.animation_frames = deque(maxlen=self.anim_duration_frames)
        self.last_shot_signal = -100.0
        self.shot_latched = False
        self.scored_shot = None
        self.trajectory = BasketTrajectory()
        self.weak_shot_signals = deque()
        self.release_balls = deque(maxlen=6)

    def observe_detections(self, detections, threshold, frame_idx):
        seconds = frame_idx / self.fps
        strong = any(d['class'] == 4 and d['confidence'] >= threshold for d in detections)
        # Weak pose detections need several frames and a matching player body.
        # This prevents a single weak box (or a ball mislabeled as a shooter)
        # from adding an attempt.
        def matches_player(box):
            x1, y1, x2, y2 = box
            area = max(0, x2-x1)*max(0, y2-y1)
            for player in detections:
                if player['class'] != 2 or player['confidence'] < 0.5:
                    continue
                px1, py1, px2, py2 = player['box']
                overlap = max(0, min(x2,px2)-max(x1,px1))*max(0, min(y2,py2)-max(y1,py1))
                player_area = max(0,px2-px1)*max(0,py2-py1)
                union = area+player_area-overlap
                if union > 0 and overlap/union >= 0.3:
                    return True
            return False
        weak = any(d['class'] == 4 and d['confidence'] >= threshold*0.5
                   and matches_player(d['box']) for d in detections)
        if weak:
            self.weak_shot_signals.append(seconds)
            release_candidates = []
            for player in detections:
                if player['class'] != 2 or player['confidence'] < 0.5:
                    continue
                px1, py1, px2, py2 = player['box']
                pw, ph = px2-px1, py2-py1
                for ball in detections:
                    if ball['class'] != 0 or ball['confidence'] < 0.15:
                        continue
                    bx1, by1, bx2, by2 = ball['box']
                    bx, by = (bx1+bx2)/2, (by1+by2)/2
                    if px1-1.5*pw <= bx <= px2+1.5*pw and py1-0.75*ph <= by <= py1+0.25*ph:
                        release_candidates.append((ball['confidence'], by-py1, by2-by1))
            if release_candidates:
                _, relative_y, ball_height = max(release_candidates)
                self.release_balls.append((seconds, relative_y, ball_height))
            else:
                self.release_balls.clear()
        else:
            self.weak_shot_signals.clear()
            self.release_balls.clear()
        while self.weak_shot_signals and seconds-self.weak_shot_signals[0] > 0.25:
            self.weak_shot_signals.popleft()
        while self.release_balls and seconds-self.release_balls[0][0] > 0.25:
            self.release_balls.popleft()
        releasing = (len(self.release_balls) >= 3
                     and self.release_balls[0][1]-self.release_balls[-1][1] > max(5, self.release_balls[-1][2]*0.35)
                     and self.release_balls[-1][1] < 0)
        confirmed = (len(self.weak_shot_signals) >= 3 and releasing
                     and seconds-self.weak_shot_signals[0] >= 2/self.fps-1e-6)
        return self.observe_shot(strong or confirmed, frame_idx)

    def observe_shot(self, present, frame_idx):
        seconds = frame_idx / self.fps
        if not present:
            if seconds - self.last_shot_signal >= 0.3:
                self.shot_latched = False
            return False
        self.last_shot_signal = seconds
        if self.shot_latched:
            return False
        accepted = self.register_shot(frame_idx)
        if accepted:
            self.shot_latched = True
        return accepted

    def shot_open(self, frame_idx):
        return (self.shots_attempted > 0 and self.scored_shot != self.shots_attempted
                and 0 <= (frame_idx-self.last_shot_frame)/self.fps <= 5.0)

    # called when the model recognized a player shooting 
    def register_shot(self, frame_idx):
        if frame_idx - self.last_shot_frame >= self.shot_cooldown_frames:
            self.shots_attempted += 1
            self.last_shot_frame = frame_idx
            return True
        return False

    # called when the model recognized the ball in basket 
    def register_basket(self, frame_idx, position=None, infer_shot=False):
        if frame_idx - self.last_basket_frame < self.basket_cooldown_frames:
            return False
        if not self.shot_open(frame_idx):
            if not infer_shot:
                return False
            # Only a confirmed trajectory can infer a missing attempt. Never
            # infer an attempt directly from a "Ball in Basket" detection.
            self.shots_attempted += 1
            self.last_shot_frame = frame_idx
            self.shot_latched = True
            self.last_shot_signal = frame_idx / self.fps
        if self.shot_open(frame_idx):
            self.scored_shot = self.shots_attempted
            self.baskets_made += 1
            self.last_basket_frame = frame_idx
            self.basket_position = position
            
            self.animation_frames.clear()
            for i in range(self.anim_duration_frames):
                self.animation_frames.append(frame_idx + i)
            return True
        return False

    #calculate the shoot percentage (%)
    @property
    def accuracy(self):
        if self.shots_attempted == 0: return 0.0
        return (self.baskets_made / self.shots_attempted) * 100

    def get_animation_progress(self, current_frame):
        if current_frame not in self.animation_frames: return 0.0
        delta = current_frame - self.last_basket_frame
        return min(1.0, delta / self.anim_duration_frames)


class Visualizer:
    """Handles all drawing operations on the video frames."""
    
    # Draw animation (pulsing concentric circles) when you score a basket. (Use math,sin and alpha, to make a fade effect)
    @staticmethod
    def draw_basket_effect(frame, center_pos, progress):
        if not center_pos: return
        cx, cy = center_pos
        alpha = 1.0
        if progress < 0.15: alpha = progress / 0.15
        elif progress > 0.85: alpha = (1.0 - progress) / 0.15
        
        overlay = frame.copy()
        for i in range(4):
            delay = i * 0.1
            local_prog = max(0, min(1, (progress - delay) / (1 - delay)))
            if local_prog > 0:
                radius = int(20 + local_prog * 100)
                thickness = max(2, int(8 * (1 - local_prog)))
                cv2.circle(overlay, (cx, cy), radius, (0, 215, 255), thickness)
        
        pulse = 1.0 + np.sin(progress * np.pi * 4) * 0.3
        cv2.circle(overlay, (cx, cy), int(15 * pulse), (0, 255, 255), -1)
        cv2.addWeighted(overlay, alpha * 0.7, frame, 1 - alpha * 0.3, 0, frame)

    # Draw the scoreboard at the bottom (Shots, Baskets, Accuracy). Make it semi-transparent to make it readable.
    @staticmethod
    def draw_hud(frame, stats, w, h):
        panel_h, panel_w = 100, min(700, w - 30)
        x, y = 15, h - panel_h - 15
        
        sub_img = frame[y:y+panel_h, x:x+panel_w]
        white_rect = np.full(sub_img.shape, 30, dtype=np.uint8)
        res = cv2.addWeighted(sub_img, 0.2, white_rect, 0.8, 0)
        frame[y:y+panel_h, x:x+panel_w] = res
        cv2.rectangle(frame, (x, y), (x+panel_w, y+panel_h), (0, 200, 255), 2)
        
        font = cv2.FONT_HERSHEY_SIMPLEX
        def draw_stat_col(offset_x, label, value, color=(255,255,255)):
            cv2.putText(frame, label, (x + offset_x, y + 30), font, 0.5, (180,180,180), 1)
            cv2.putText(frame, str(value), (x + offset_x, y + 70), font, 1.3, color, 3)

        col_w = panel_w // 3
        draw_stat_col(20, "SHOTS", stats.shots_attempted)
        draw_stat_col(20 + col_w, "BASKETS", stats.baskets_made, (0, 255, 100))
        
        acc_x = x + 2 * col_w + 20
        cv2.putText(frame, "ACCURACY", (acc_x, y + 30), font, 0.5, (180,180,180), 1)
        cv2.putText(frame, f"{stats.accuracy:.1f}%", (acc_x, y + 70), font, 1.0, (0, 255, 255), 2)
        
        bar_x, bar_y = acc_x, y + 80
        bar_w = col_w - 40
        cv2.rectangle(frame, (bar_x, bar_y), (bar_x + bar_w, bar_y + 8), (60,60,60), -1)
        fill_w = int((stats.accuracy / 100) * bar_w)
        if fill_w > 0:
            cv2.rectangle(frame, (bar_x, bar_y), (bar_x + fill_w, bar_y + 8), (0, 200, 255), -1)

    # Creates the final green/gray screen with a summary of all statistics.
    @staticmethod
    def draw_final_screen(w, h, stats, total_frames, fps):
        canvas = np.zeros((h, w, 3), dtype=np.uint8)
        for i in range(h): canvas[i, :] = [(20 + i/h*20)]*3
        font = cv2.FONT_HERSHEY_SIMPLEX
        
        cv2.putText(canvas, "PERFORMANCE SUMMARY", (w//2 - 250, h//4), font, 1.5, (255,255,255), 3)
        data = [
            ("Total Shots", str(stats.shots_attempted)),
            ("Baskets Made", str(stats.baskets_made)),
            ("Not confirmed made", str(stats.shots_attempted - stats.baskets_made)),
            ("Accuracy", f"{stats.accuracy:.1f}%"),
            ("Duration", f"{int(total_frames/fps)} sec")
        ]
        start_y = h//3
        for i, (label, val) in enumerate(data):
            y_pos = start_y + (i * 60)
            cv2.putText(canvas, label, (w//2 - 200, y_pos), font, 1.0, (200,200,200), 2)
            cv2.putText(canvas, val, (w//2 + 100, y_pos), font, 1.0, (0,255,100) if "%" in val else (255,255,255), 2)
            cv2.line(canvas, (w//2 - 200, y_pos + 20), (w//2 + 200, y_pos + 20), (50,50,50), 1)
        return canvas

class VideoProcessor:
    """Manages the video processing loop."""
    def __init__(self, file_id, input_path, output_path, test_mode, mode: ProcessingMode, thresholds: dict = None, visualization: dict = None):
        self.file_id = file_id
        self.input_path = input_path
        self.output_path = output_path
        self.test_mode = test_mode
        self.mode = mode
        # Use custom thresholds if provided, otherwise use defaults
        self.thresholds = thresholds if thresholds else Config.THRESHOLDS
        defaults = {'debug': Config.DEBUG_VISUALIZATION, 'boxes': mode == ProcessingMode.FULL_TRACKING, 'trail': True, 'hud': True,
                    'pose': True, 'angles': True, 'hand': 'right'}
        self.visualization = {**defaults, **(visualization or {})}
        self.overlay = None
        
    def run(self):
        cap = writer = None
        try:
            # open video 
            cap = cv2.VideoCapture(str(self.input_path))
            if not cap.isOpened(): raise RuntimeError("Could not open video file.")

            # reading video settings (FPS, width, height, total frames)    
            fps = cap.get(cv2.CAP_PROP_FPS)
            w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
            h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
            total_frames = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
            
            if fps <= 0 or w <= 0 or h <= 0:
                raise RuntimeError('Video metadata is invalid.')
            if self.test_mode: max_frames = min(total_frames, int(fps * Config.TEST_MODE_DURATION))
            else: max_frames = min(total_frames, int(fps * Config.MAX_DURATION_SECONDS))
            
            # prepare a "blank cassette" where we'll record the edited video. It must have the same dimensions (width, height) and frame rate (fps) as the original.
            writer = cv2.VideoWriter(str(self.output_path), cv2.VideoWriter_fourcc(*'mp4v'), fps, (w + (AnalysisOverlay.panel_width(w) if self.visualization.get('debug', True) else 0), h))
            if not writer.isOpened():
                raise RuntimeError('Could not create output video.')
            # prepare the "scoreboard" by resetting it
            stats = GameStats(fps)
            self.overlay = AnalysisOverlay(self.visualization, self.thresholds)
            frame_idx = 0
            # Per-video model prevents trackers and callbacks leaking between jobs.
            model = YOLO(str(Config.MODEL_PATH))
            raw_results = []
            def capture_detections(predictor):
                raw_results.clear()
                for result in predictor.results:
                    snapshot = result.new()
                    snapshot.update(boxes=result.boxes.data.clone())
                    raw_results.append(snapshot)
            model.add_callback('on_predict_postprocess_end', capture_detections)
            
            # 1.9.0：同一支影片在背景用 App 1.9.0 的判定跑一次，完成後覆蓋「投／進」。
            v19 = {}
            def run_v19():
                try: v19['result'] = v19_engine.analyse(self.input_path, max_frames / fps)
                except Exception as error: v19['error'] = str(error)
            v19_thread = threading.Thread(target=run_v19, daemon=True); v19_thread.start()
            self.v19 = v19
            self._update_status("processing", 0, max_frames, stats)
            print(f"🎬 Processing {self.file_id} | Mode: {self.mode.value} | Frames: {max_frames}")

            # read frame by frame using a while loop
            while cap.isOpened() and frame_idx < max_frames:
                # check if the user is pressed "Stop"
                if stop_flags.get(self.file_id, False):
                    print(f"🛑 Stopped by user.")
                    break

                # take the single current frame    
                success, frame = cap.read()
                if not success: break
                
                # create a copy of the original frame (it is a good practice)
                annotated = frame.copy()
                
                # --- TRACKING --- (the model analyzes the original frame, but modifies the copy )
                # detection using the model
                results = model.track(
                    frame, persist=True, verbose=False, 
                    conf=0.05, tracker="bytetrack.yaml", imgsz=640
                )
                
                # --- LOGIC --- 
                # Update scores if it finds shots or baskets. 
                self._process_detections(raw_results, stats, frame_idx)
                detections = [{'class': int(box.cls[0]), 'confidence': float(box.conf[0]),
                    'box': tuple(map(float, box.xyxy[0]))} for result in raw_results for box in result.boxes]
                self.overlay.update(frame, detections, stats, frame_idx)
                
                # --- DRAWING LOGIC BASED ON MODE ---
                
                # 1. Boxes (Only in FULL_TRACKING)
                annotated = self.overlay.draw(annotated, detections, stats, frame_idx)
                
                # 2. Effects (In FULL_TRACKING or STATS_EFFECTS)
                if self.mode in [ProcessingMode.FULL_TRACKING, ProcessingMode.STATS_EFFECTS]:
                    if stats.get_animation_progress(frame_idx) > 0:
                        Visualizer.draw_basket_effect(annotated, stats.basket_position, stats.get_animation_progress(frame_idx))
                
                # 3. HUD (Always visible in all modes)
                if frame_idx % max(1, int(fps / 5)) == 0:
                    aw = annotated.shape[1]
                    preview = annotated if aw <= 960 else cv2.resize(annotated, (960, round(h*960/aw)))
                    encoded, buffer = cv2.imencode('.jpg', preview, [cv2.IMWRITE_JPEG_QUALITY, 80])
                    if encoded:
                        preview_frames[self.file_id] = buffer.tobytes()
                
                # Writes the modified frame to the new video file.
                writer.write(annotated)
                frame_idx += 1
                
                # every 30 frames the status is updated (and the progress bar)
                if frame_idx % 30 == 0:
                    self._update_status("processing", frame_idx, max_frames, stats)

            if frame_idx == 0 and not stop_flags.get(self.file_id, False):
                raise RuntimeError('No video frames could be decoded.')
            if stop_flags.get(self.file_id, False):
                pass  # Final status follows writer close and browser-compatible encoding.
            else:
                self._update_status("processing", max(0, max_frames - 1), max_frames, stats)
                v19_thread.join()
                if 'result' in v19:
                    stats.shots_attempted = v19['result']['shots']; stats.baskets_made = v19['result']['baskets']
                    print(f"🏀 1.9.0 判定：{stats.shots_attempted} 投 {stats.baskets_made} 進")
                else:
                    print(f"⚠️ 1.9.0 判定失敗，沿用舊判定：{v19.get('error')}")
                # create final screen and add it to the final video for 5 seconds
                summary_frame = Visualizer.draw_final_screen(w + (AnalysisOverlay.panel_width(w) if self.visualization['debug'] else 0), h, stats, frame_idx, fps)
                for _ in range(int(fps * 5)): writer.write(summary_frame)
                print(f"✅ Finished. Acc: {stats.accuracy:.1f}%")

            # close the files
            if frame_idx == 0 and stop_flags.get(self.file_id, False):
                # Keep a playable source preview when stopped during model setup.
                # It is explicitly marked as unanalysed in the records.
                success, preview = cap.read()
                if success:
                    if self.visualization['debug']:
                        preview = np.concatenate((preview, np.zeros((h,AnalysisOverlay.panel_width(w),3), dtype=np.uint8)), axis=1)
                    writer.write(preview)
            cap.release()
            writer.release()
            ffmpeg = Path(os.environ.get('SWISHAI_FFMPEG', str(PROJECT_ROOT / 'tools/ffmpeg.exe')))
            if ffmpeg.is_file():
                converted = self.output_path.with_name(self.output_path.stem + '_h264.mp4')
                command = [str(ffmpeg), '-hide_banner', '-loglevel', 'error', '-y', '-i', str(self.output_path),
                    '-c:v', 'libx264', '-preset', 'fast', '-crf', '23', '-pix_fmt', 'yuv420p', '-an',
                    '-movflags', '+faststart', str(converted)]
                subprocess.run(command, check=True, capture_output=True, timeout=300)
                converted.replace(self.output_path)
            self._update_status('stopped' if stop_flags.get(self.file_id, False) else 'completed', frame_idx, max_frames, stats)
            if self.file_id in stop_flags: del stop_flags[self.file_id]

        except Exception as e:
            print(f"❌ Error: {e}")
            processing_status[self.file_id] = {"status": "error", "message": str(e)}
        finally:
            if cap is not None:
                cap.release()
            if writer is not None:
                writer.release()
            if self.overlay is not None:
                self.overlay.close()

    # Used to understand what is happening in the game and update the score
    def _process_detections(self, results, stats, frame_idx):
        detections = []
        if results:
            for box in results[0].boxes:
                detections.append({'class': int(box.cls[0]), 'confidence': float(box.conf[0]),
                                   'box': tuple(map(float, box.xyxy[0]))})
        self._process_observations(detections, stats, frame_idx)

    def _process_observations(self, detections, stats, frame_idx):
        stats.observe_detections(detections, self.thresholds[4], frame_idx)
        position = stats.trajectory.update(detections, frame_idx / stats.fps,
            stats.shots_attempted, stats.shot_open(frame_idx), self.thresholds[3], allow_unobserved_shot=True)
        if position is not None:
            stats.register_basket(frame_idx, position, infer_shot=True)

    # Used to show the human what the model sees. Draw the colored rectangles.
    def _draw_yolo_boxes(self, frame, results):
        if not results[0].boxes: return
        for box in results[0].boxes:
            cls = int(box.cls[0])
            conf = float(box.conf[0])
            # Use instance-specific thresholds
            if conf < self.thresholds.get(cls, 0.3): continue

            x1, y1, x2, y2 = map(int, box.xyxy[0])
            color = Config.COLORS.get(cls, (255,255,255))
            label = f"{Config.CLASSES.get(cls)} {conf:.2f}"
            
            cv2.rectangle(frame, (x1, y1), (x2, y2), color, 2)
            cv2.putText(frame, label, (x1, y1-10), cv2.FONT_HERSHEY_SIMPLEX, 0.5, color, 2)

    # Used to update the status and the progress bar.
    def _update_status(self, status, current, total, stats):
        records = self.overlay.records if self.overlay else []
        if status in ('completed', 'stopped'):
            (Config.PROCESSED_DIR / f'{self.file_id}_analysis.json').write_text(json.dumps({
                'version': 'visual-pose-v1', 'angles': '2D image estimates; null means undetermined',
                'visualization': self.visualization, 'thresholds': self.thresholds, 'shots': records, 'processed_frames': current,
                'unanalysed_source_preview_only': current == 0}, ensure_ascii=False, indent=2), encoding='utf-8')
        processing_status[self.file_id] = {
            "status": status,
            "progress": current,
            "duration_ms": round(1000 * current / stats.fps),
            "total": total,
            "percentage": int((current/total)*100) if total > 0 else 0,
            "stats": {"shots": stats.shots_attempted, "baskets": stats.baskets_made, "accuracy": stats.accuracy},
            'analysis_state': self.overlay.state if self.overlay else '無法判定', 'shot_records': records,
            'engine': '1.9.0' if 'result' in getattr(self, 'v19', {}) else 'legacy', 'engine_error': getattr(self, 'v19', {}).get('error'),
            'engine_events': getattr(self, 'v19', {}).get('result', {}).get('events'),
            'shot_debug': {'state': stats.trajectory.state, 'result': stats.trajectory.result,
                'reason': stats.trajectory.reason, 'conditions': stats.trajectory.conditions,
                'values': stats.trajectory.values, 'transitions': list(stats.trajectory.transitions)}
        }

# ==================== FASTAPI APP ====================
app = FastAPI(title="Basketball AI Tracker")
app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["*"], allow_headers=["*"], allow_credentials=True)

@app.on_event("startup")
def startup_event():
    """Starts background services on app startup."""
    if Config.RETENTION_SECONDS > 0:
        AutoCleanup.start()
    try:
        get_model()
    except Exception as exc:
        print(f'Model unavailable: {exc}')

@app.get("/")
def home(): return {"message": "Basketball AI Tracker is Running", "docs": "/docs"}

@app.get('/health')
def health():
    return {'server': 'running', 'model_file_present': Config.MODEL_PATH.is_file(),
            'model_loaded': yolo_model is not None, 'analysis_ready': yolo_model is not None,
            'scoring_version': '1.9.0 (mobile-android ShotGate) + overlay trajectory-v4-debug', 'default_thresholds': Config.THRESHOLDS,
            'basket_cooldown_seconds': Config.BASKET_COOLDOWN, 'pose_model_present': POSE_PATH.is_file()}

@app.post("/upload")
async def upload_video(file: UploadFile = File(...)):
    if not (file.content_type or '').startswith("video/"): raise HTTPException(400, "File must be a video.")
    file_id = str(uuid.uuid4())
    ext = Path(file.filename or 'video.mp4').suffix
    save_path = Config.UPLOAD_DIR / f"{file_id}{ext}"
    with open(save_path, "wb") as f: shutil.copyfileobj(file.file, f)
    return {"file_id": file_id, "filename": file.filename}

@app.post("/process/{file_id}")
async def start_process(file_id: str, test_mode: bool = False, mode: ProcessingMode = ProcessingMode.FULL_TRACKING, thresholds: str = None, visualization: str = None):
    if processing_status.get(file_id, {}).get('status') == 'processing':
        raise HTTPException(409, 'This video is already processing.')
    input_files = list(Config.UPLOAD_DIR.glob(f"{file_id}.*"))
    if not input_files: raise HTTPException(404, "Video not found.")
    try:
        get_model()
    except FileNotFoundError:
        raise HTTPException(503, 'Basketball model weights are missing. Install the original five-class best.pt or set SWISHAI_MODEL_PATH.')
    except Exception as exc:
        raise HTTPException(503, f'Model could not be loaded: {type(exc).__name__}')
    
    # Parse custom thresholds if provided
    active_thresholds = Config.THRESHOLDS.copy()
    if thresholds:
        try:
            custom_vals = json.loads(thresholds)
            # Convert string keys to integers
            for k, v in custom_vals.items():
                active_thresholds[int(k)] = float(v)
            print(f"⚙️ Using custom thresholds for {file_id}: {active_thresholds}")
        except Exception as e:
            print(f"⚠️ Failed to parse thresholds: {e}. Using defaults.")

    options = {}
    if visualization:
        try:
            options = json.loads(visualization)
            if not isinstance(options, dict) or any(k not in AnalysisOverlay.DEFAULTS for k in options):
                raise ValueError('Unknown visualization option')
            if options.get('hand', 'right') not in ('right', 'left'):
                raise ValueError('Invalid shooting hand')
            if any(not isinstance(v, bool) for k,v in options.items() if k != 'hand'):
                raise ValueError('Display switches must be booleans')
        except (ValueError, TypeError) as exc:
            raise HTTPException(400, str(exc))
    if (options.get('pose', True) or options.get('angles', True)) and not POSE_PATH.is_file():
        raise HTTPException(503, 'Pose model missing. Download assets or disable both pose and angles.')
    preview_frames.pop(file_id, None)
    stop_flags.pop(file_id, None)
    processor = VideoProcessor(file_id, input_files[0], Config.PROCESSED_DIR / f"{file_id}_processed.mp4", test_mode, mode, active_thresholds, options)
    processing_status[file_id] = {'status': 'processing', 'percentage': 0, 'stats': {'shots':0,'baskets':0,'accuracy':0}}
    thread = threading.Thread(target=processor.run)
    thread.start()
    return {"status": "started", "file_id": file_id, "mode": mode}

@app.get("/status/{file_id}")
def get_status(file_id: str): return processing_status.get(file_id, {"status": "not_found"})

@app.get('/preview/{file_id}')
def preview_frame(file_id: str):
    from fastapi.responses import Response
    data = preview_frames.get(file_id)
    if data is None: return Response(status_code=204)
    return Response(data, media_type='image/jpeg', headers={'Cache-Control': 'no-store'})

@app.get('/records/{file_id}')
def download_records(file_id: str):
    path = Config.PROCESSED_DIR / f'{file_id}_analysis.json'
    if not path.is_file(): raise HTTPException(404, 'Analysis records are not ready')
    return FileResponse(path, media_type='application/json', filename=f'swishai_{file_id}.json')

@app.post("/stop/{file_id}")
def stop_process(file_id: str):
    if file_id in processing_status and processing_status[file_id]['status'] == 'processing':
        stop_flags[file_id] = True
        return {"message": "Stopping..."}
    return {"message": "Not processing or not found"}

@app.get("/download/{file_id}")
def download_result(file_id: str):
    path = Config.PROCESSED_DIR / f"{file_id}_processed.mp4"
    if not path.exists(): raise HTTPException(404, "File not ready.")
    
    # We don't delete immediately here to allow retries. 
    # The AutoCleanup service will handle it after RETENTION_SECONDS.
    return FileResponse(path, media_type="video/mp4", filename=f"basket_ai_{file_id}.mp4")

if __name__ == "__main__":
    print("\n🏀 SERVER STARTING...")
    uvicorn.run(app, host="0.0.0.0", port=8000)
