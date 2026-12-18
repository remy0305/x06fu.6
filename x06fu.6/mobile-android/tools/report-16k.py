"""Record binary compatibility, immutable model/core evidence, and device FPS."""
import hashlib, json, pathlib, zipfile
root = pathlib.Path(__file__).resolve().parents[1]
out = root/'verification-a54/page-size-16k'
def digest(data): return hashlib.sha256(data).hexdigest()
def read_json(path):
    raw = path.read_bytes()
    return json.loads(raw.decode('utf-16' if raw.startswith((b'\xff\xfe', b'\xfe\xff')) else 'utf-8-sig'))
before = read_json(out/'before.json')
after = read_json(out/'after.json')
assert len(after) == 19 and all(r['elf_16k'] and r['zip_16k'] for r in after)
baseline = read_json(root/'verification-a54/model-format-ab/production-before.json')
core = {}
for name, expected in baseline.items():
    path = root/pathlib.Path(name)
    if (('src/main/java' in name and path.name not in {'Detector.java','MainActivity.java','OverlayView.java','ShotTraceLog.java'})
        or path.name in {'best.pt','basketball.onnx','pose_landmarker_lite.task'}):
        core[name] = {'sha256': digest(path.read_bytes()), 'unchanged': digest(path.read_bytes()) == expected}
assert all(r['unchanged'] for r in core.values())
with zipfile.ZipFile(root/'dist/SwishAI-Android-NCNN-1.3.9.apk') as old, zipfile.ZipFile(root/'dist/SwishAI-Android-debug.apk') as new:
    same = {name: old.read(name) == new.read(name) for name in old.namelist()
            if name.startswith('assets/') or name == 'lib/arm64-v8a/libncnn.so'}
assert all(same.values())
rows_before = [json.loads(line) for line in (out/'fps-before.jsonl').read_text(encoding='utf-8').splitlines() if line.strip()]
rows_after = [json.loads(line) for line in (out/'fps-after.jsonl').read_text(encoding='utf-8').splitlines() if line.strip()]
historical = [r for r in rows_before if r['mode']=='actual_camera_fps']
old = historical[-1]
new = [r for r in rows_after if r['mode']=='actual_camera_fps' and r['wall_ms']>old['wall_ms']]
def last_measurement(path):
    return [json.loads(line) for line in path.read_text(encoding='utf-8').splitlines() if line.strip()][-1]
if (out/'fps-new-isolated.jsonl').exists() and (out/'fps-old-control.jsonl').exists():
    isolated = last_measurement(out/'fps-new-isolated.jsonl')
    control = last_measurement(out/'fps-old-control.jsonl')
    assert control['wall_ms']>isolated['wall_ms']>new[0]['wall_ms']
    old = control
    new.append(isolated)
assert new, 'No new device measurement'
change = (new[-1]['analysis_fps']/old['analysis_fps']-1)*100
summary = {'version':'1.3.10','ndk':'28.2.13676358','agp':'8.7.3','cmake':'3.22.1',
           'ncnn':'20260526 (unchanged binary)','onnx':'1.23.2','mediapipe':'0.10.26.1','litert':'1.4.1 (test only, unchanged)',
           'apk_sha256':digest((root/'dist/SwishAI-Android-debug.apk').read_bytes()),
           'all_native_entries_elf_and_zip_16k':True,'core_integrity':core,'identical_assets_and_ncnn':same,
           'device_page_size':4096,'historical_fps':historical,'before_fps':old,'after_fps':new,'fps_change_percent':change,
           'actual_16k_device_runtime_test':False}
(out/'summary.json').write_text(json.dumps(summary,indent=2,ensure_ascii=False),encoding='utf-8')
text = f'''# Android 16 KB 相容性修正：1.3.10

正式 APK：`dist/SwishAI-Android-debug.apk`，SHA256 `{summary['apk_sha256']}`。
正式與測試 APK 已更新安裝到 Samsung A54。啟動 UI 與實機測試證據留在本目錄。

## 實際原因與修正

| Library | 來源 | 修正前 ELF | 處理 |
|---|---|---|---|
| libswish_ncnn.so | 自編譯正式相機 JNI | 4 KB | NDK r28 重編，明確設定 max/common-page-size=16384 |
| libformat_ab.so | 自編譯 A/B 測試 JNI | 4 KB | 同上，更新測試 APK |
| libc++_shared.so | NDK r26 預編譯 STL | 4 KB | 改用 NDK 28.2.13676358 的 STL |
| libmediapipe_tasks_vision_jni.so | MediaPipe 預編譯 | 4 KB | tasks-vision 0.10.21 → 0.10.26.1 |
| libonnxruntime4j_jni.so | ONNX Runtime 預編譯 JNI | 4 KB | ONNX Runtime 1.20.0 → 1.23.2 |
| libncnn.so | 官方 NCNN 20260526 預編譯 | 已通過 | 保留相同 binary 與 FP16 CPU 設定 |
| libtensorflowlite_jni.so / libtensorflowlite_gpu_jni.so | LiteRT 1.4.1 預編譯，僅測試 APK | 已通過 | 保留，核對實際 APK ELF |
| 其餘 CameraX / ONNX libraries | 第三方預編譯 | 已通過 | 在新 APK 再次核對 |

AGP 8.7.3、CMake 3.22.1 與 `useLegacyPackaging=false` 保留；AGP 的 APK 封裝已符合 16 KB。
不設定隱藏警告或強制相容模式。模型與全部資產、NCNN 本體 binary 完全相同；投籃、進球、追蹤核心檔案 SHA256 與原始基準一致。

## 驗證

- 正式 APK 12 個、測試 APK 7 個 `.so` 項目：每個 ELF LOAD segment 對齊至少 16384，offset/vaddr 同餘；未壓縮 APK entry 以 16384 對齊。`after.json` 包含逐項證據。
- Android SDK `zipalign -c -P 16 -v 4`：兩個 APK 都通過。
- 建置、121 個 JVM 測試及 lint 通過；實機測試結果見 `device-tests.log`。
- A54 更新後冷啟動 UI 未觀察到相容性警告，未改系統警告設定。UI dump 與裝置日誌附於本目錄。
- A54 `getconf PAGE_SIZE` = **4096**。這是 16 KB ELF/APK 靜態相容性與 4 KB A54 執行驗證，**未在真正 16 KB 系統執行**。

## CameraX FPS

條件：相同 NCNN FP16 CPU、4 threads、416 輸入；骨架與角度關閉。每次預熱 5 秒後測量 20 秒，使用正式 CameraX 最新影格流程。

| 版本 | 分析 FPS | 相機 callback FPS | 平均處理時間 |
|---|---:|---:|---:|
| 1.3.9（隔離測量） | {old['analysis_fps']:.2f} | {old['camera_callback_fps']:.2f} | {old['processing_ms']:.1f} ms |
| 1.3.10（隔離測量） | {new[-1]['analysis_fps']:.2f} | {new[-1]['camera_callback_fps']:.2f} | {new[-1]['processing_ms']:.1f} ms |

此單次窗口相對變動 {change:+.1f}%。最初新版整組測試後為 {new[0]['analysis_fps']:.2f} FPS，較歷史最後一輪 {historical[-1]['analysis_fps']:.2f} FPS 下降，因此追加隔離的新舊版本測量；兩輪新版數據都保留，不能以一次結果推論穩定的速度提升。版本比較保留應用資料，結束後裝回 1.3.10。

測試鏡頭場景為近乎全黑，結果用於判斷 native 修正是否造成效能退化；**不是實際投籃場景 FPS 或進球準確率測試**。相機畫面與原始數據保留；不以此宣稱 5 投 2 進已驗證。

## 重建與檢查

`build.ps1` 重編正式與測試 JNI 後建置 APK；`tools/build-format-ab.ps1` 同樣先重編測試 JNI，避免再次包入舊 `.so`。

```powershell
& ..\\BE\\.venv311\\Scripts\\python.exe tools/audit-native-alignment.py --check dist/SwishAI-Android-debug.apk dist/SwishAI-Android-test.apk
```

相容性依據：[Android 官方 16 KB 指南](https://developer.android.com/guide/practices/page-sizes?hl=zh-TW)、[MediaPipe 0.10.26 發行說明](https://github.com/google-ai-edge/mediapipe/releases/tag/v0.10.26)。以實際打包 binary 的檢查結果為準。
'''
(out/'REPORT.md').write_text(text,encoding='utf-8')
print(f'All native entries aligned; FPS {old["analysis_fps"]:.2f} -> {new[-1]["analysis_fps"]:.2f} ({change:+.1f}%)')
