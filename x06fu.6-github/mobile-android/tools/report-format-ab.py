"""Produce a reviewable report from measured JSON; no guessed performance values."""
import pathlib,json
root=pathlib.Path(__file__).resolve().parents[1];folder=root/'verification-a54/model-format-ab'
data=json.loads((folder/'summary.json').read_text(encoding='utf-8'))
meta=json.loads((folder/'test-conditions.json').read_text(encoding='utf-8'))
agreement=json.loads((folder/'frame-agreement.json').read_text(encoding='utf-8'))
lines=['# Galaxy A54：同權重 ONNX / LiteRT / NCNN A/B 實測','',
       '測試在已連線 Samsung Galaxy A54（SM-A5460、Android 16、4 KB pages）本機執行。正式 ONNX APK 1.3.8、主程式、YOLO 權重與投籃／進球邏輯均未更換；`production-integrity.json` 已確認雜湊一致。','',
       '## 固定條件','',
       '- 權重：`../train-4/weights/best.pt`，SHA256 `4c8154213d668011960e65b17a409d1f456821399826967b016c8f3e45c80453`；沒有訓練。',
       f'- 影片：`{meta["video"]}`；{meta["frames"]} 幀、30 FPS、約 16.77 秒，已知 5 投 2 進。',
       '- 輸入 416 × 416，骨架與角度均關閉，CPU 使用 4 threads；相同 JPEG95 / 640×360 影格、RGB/255、置中 letterbox 114。',
       '- 所有格式沿用原 `YoloDecoder`（含信心門檻與 NMS）及原 `AnalysisEngine`。TFLite 的 NHWC 與 NCNN/ONNX 的 NCHW 只作輸入布局適配。',
       '- ONNX Runtime 1.20.0；LiteRT legacy Interpreter/GPU delegate 1.4.1；NCNN 20260526。候選模型皆由相同 best.pt 匯出 FP32，NCNN FP16 另開啟 storage/packing/arithmetic 模式。',
       '- 每格式兩輪：正向、反向順序，每次暖機 8 幀、切換後等 10 秒。FP16 追加實驗帶上獨立 ONNX 對照。手機 USB 供電、保持喚醒；熱狀態記錄見 `*-thermal.txt`。','',
       '## 怎麼量 FPS','',
       '`all_frames` 完整處理全部 503 幀，以影片原時間戳餵給判斷程式；`latest_only` 以原影片 30 FPS 即時回放，只處理最新影格、不讓舊影格排隊。','',
       '平均 FPS = 兩輪處理幀數合計 ÷ 兩輪耗時合計。計時包含 JPEG 解碼、letterbox/布局轉換、模型推論、原解碼與進球程式及逐幀日誌；不含載入與暖機。這是實機影片回放分析吞吐量，**不是實際相機預覽 FPS**，也不含 CameraX / YUV 轉換與疊圖。測試同時準備兩種布局，與正式相機前處理有些開銷差異。','']
for phase,label in [('fp32','FP32 格式比較'),('fp16','NCNN FP16 追加比較')]:
    rows=[s for s in data['summaries'] if s['experiment']==phase and s['mode']=='latest_only']
    if not rows:continue
    lines += [f'## {label}：即時只處理最新影格','',
              '| 引擎 | 平均分析 FPS | 兩輪處理幀數 | 兩輪投籃數 | 兩輪進球數 |',
              '|---|---:|---|---|---|']
    for row in rows:
        fmt=lambda values:' / '.join(map(str,values))
        lines.append(f'| {row["backend"]} | {row["average_analysis_fps"]:.2f} | {fmt(row["processed_frames"])} | {fmt(row["shots"])} | {fmt(row["made"])} |')
    errors=[e for e in data['errors'] if e['experiment']==phase]
    if errors:lines += ['','TFLite GPU 兩輪均無法執行：SPLIT 不受支援、OpenCL 缺 `clEnqueueReleaseEGLObjectsKHR`，回退 OpenGL 後出現 batch size mismatch（expected 1 / got 169）。未把失敗當成 GPU 加速成功；詳細錯誤見 `fp32-logcat.txt`。']
    lines += ['']
lines += ['## 完整逐幀與球偵測一致性','',
          '| 實驗 | 引擎 | 平均逐幀吞吐 FPS | 兩輪投籃 / 進球 | 球偵測幀數（confidence ≥ 0.15） |',
          '|---|---|---:|---|---|']
for row in data['summaries']:
    if row['mode']!='all_frames':continue
    totals=' / '.join(f'{s}投{m}進' for s,m in zip(row['shots'],row['made']))
    balls=' / '.join(map(str,row['ball_frames']))
    lines.append(f'| {row["experiment"]} | {row["backend"]} | {row["average_analysis_fps"]:.2f} | {totals} | {balls} |')
lines += ['','每輪 ONNX 有 322 個高信心球參考偵測（confidence ≥ 0.30）。候選以同幀、confidence ≥ 0.15、IoU ≥ 0.50 比對；全部成功版本均沒有額外漏掉這些球。這是與 ONNX 的一致性，**不是人工標註的 recall / 準確率**；ONNX 自己未偵測到的球不在這個分母。','',
          'FP32 候選連較低信心球亦完全一致。FP16 的門檻附近差異見下表，不能隱藏：','',
          '| 引擎 | 輪次 | 未達同幀比對的低信心球影格 | 最大球信心差 | 最低匹配 IoU |',
          '|---|---:|---|---:|---:|']
for row in agreement:
    if 'FP16' not in row['backend']:continue
    lines.append(f'| {row["backend"]} | {row["run"]+1} | {row["missing_ball_frames_at_conf_015"] or "無"} | {row["max_matched_ball_confidence_error"]:.6f} | {row["min_matched_ball_iou"]:.6f} |')
best=[s for s in data['summaries'] if s['experiment']=='fp16' and s['mode']=='latest_only' and s['backend']=='NCNN_CPU4_FP16']
control=[s for s in data['summaries'] if s['experiment']=='fp16' and s['mode']=='latest_only' and s['backend']=='ONNX_CPU4']
lines += ['','FP16 CPU 在影格 206 的球信心由 0.160474 降為 0.143799，在影格 409 的次要球框由 0.150710 降為 0.146484；兩個框仍存在於原解碼結果（原解碼門檻 0.05）。因此這是 0.15 比對門檻附近的差異，不是球框完全消失。整體球偵測幀數淨少 1 幀，因影格 409 仍有另一個高信心球框。','',
          '已人工查看這兩張原始影格：206 是球落地後，雙方狀態與計分均相同；409 的低信心次要框位於球員手臂附近，實際空中的球在另一處，該球仍以 ONNX 0.5756 / FP16 CPU 0.5747 偵測。這只是差異影格檢查，沒有聲稱整支影片已逐球人工標註。','',
          '表列最大信心差是「NMS 後球框以最大 IoU 配對」的差，不是原始 tensor 誤差。例如 CPU FP16 最大值在影格 358：ONNX 對同一顆球留了 0.4982 與 0.1577 兩個相鄰框；FP16 留下 0.4932 的主框。較低信心參考框也配到主框，產生 0.3355 的差值。FP16 的數值及 NMS 選框確實不完全等價，原始結果完整保留於逐幀日誌。','',
          '## 判斷與限制','']
if best and control:
    gain=100*(best[0]['average_analysis_fps']/control[0]['average_analysis_fps']-1)
    lines.append(f'本次最快為 **NCNN FP16 CPU**：平均 {best[0]["average_analysis_fps"]:.2f} FPS，比同輪 ONNX {control[0]["average_analysis_fps"]:.2f} FPS 提升約 **{gain:.1f}%**。完整逐幀計分維持 5 投 2 進，未新增高信心球漏失；這支影片沒有明顯格式造成的偵測退步。')
lines += ['','即時模式的進球數仍隨跳過影格而變動；提高 FPS 並未保證每次都抓到 2 球。不能宣稱進球判斷已修好，也不能把單支影片推廣到所有角度、距離與光線。正式 ONNX 保留；NCNN FP16 CPU 可作下一個有限試用候選，尚未整合／驗證正式 CameraX 長時間相機運行。','',
          '## 證據與重跑','',
          '- `summary.json`：分實驗、分模式的平均結果；`device-results.jsonl`：全部原始摘要。',
          '- `fp32-frames.jsonl` / `fp16-frames.jsonl`：逐幀框、confidence、狀態、原因與計分。',
          '- `frame-agreement.json`：同幀球框比對；`desktop-tflite-parity.json`：14 幀 TFLite / ONNX 數值核對。',
          '- `export-*.json`：來源／匯出模型 SHA；`production-integrity.json`：正式檔案未變更。',
          '- `instrumentation*.log`：實機測試；`test-build*.log`：建置與原 119 個 JVM 測試通過。GPU 失敗是另外記錄，JUnit 完成不代表 GPU 成功。',
          '- 測試 APK：`../../dist/SwishAI-format-ab-test.apk`，只包含測試，不是手機桌面的新分析版本。','',
          '在 `mobile-android` 目錄重跑（A54 保持連線，先保存上一輪日誌，因裝置日誌會覆寫）：','',
          '```powershell',
          'powershell -ExecutionPolicy Bypass -File tools/build-format-ab.ps1',
          '& ./.tools/sdk/platform-tools/adb.exe install -r dist/SwishAI-format-ab-test.apk',
          '& ./.tools/sdk/platform-tools/adb.exe shell am instrument -w -e class com.swishai.mobile.ModelFormatBenchmarkTest com.swishai.mobile.test/androidx.test.runner.AndroidJUnitRunner',
          'powershell -ExecutionPolicy Bypass -File tools/pull-format-ab.ps1 -Run fp32',
          '# 追加 FP16：同一 test APK，僅指定測試引擎',
          '& ./.tools/sdk/platform-tools/adb.exe shell am instrument -w -e class com.swishai.mobile.ModelFormatBenchmarkTest -e backends ONNX_CPU4,NCNN_CPU4_FP16,NCNN_VULKAN_FP16 com.swishai.mobile.test/androidx.test.runner.AndroidJUnitRunner',
          'powershell -ExecutionPolicy Bypass -File tools/pull-format-ab.ps1 -Run fp16',
          '& ./.tools/model-export-env/Scripts/python.exe tools/compare-format-ab-frames.py',
          '& ./.tools/model-export-env/Scripts/python.exe tools/summarize-format-ab.py',
          '& ./.tools/model-export-env/Scripts/python.exe tools/report-format-ab.py',
          '```','']
(folder/'REPORT.md').write_text('\n'.join(lines),encoding='utf-8')
print('Wrote REPORT.md')
