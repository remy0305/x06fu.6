import json,pathlib,re,hashlib
root=pathlib.Path(__file__).resolve().parents[1];out=root/'verification-a54/short-flight-20261006'
windows=[(0,3.5),(9.4,12),(12.5,16),(17.1,20),(21.8,25),(26.2,30),(33.7,37),(39.3,42)]
groups=[];part=[]
for line in (out/'phase-replay.txt').read_text(encoding='utf-8').splitlines():
    match=re.match(r'GROUP (\S+) shots=(\d+) made=(\d+)',line)
    if match:
        events=[];previous=(0,0);counts=[0]*8;made=[0]*8
        for text in part:
            m=re.match(r'^([\d.]+) (\d+):(\d+):([^:]*):([^:]*):(.*)$',text)
            if not m:continue
            t=float(m[1]);current=(int(m[2]),int(m[3]))
            if current!=previous:
                events.append({'t':t,'shots':current[0],'made':current[1],'state':m[4],'reason':m[5],'arc_reason':m[6]})
                for i,(start,end) in enumerate(windows):
                    if start<=t<end:counts[i]+=current[0]-previous[0];made[i]+=current[1]-previous[1]
                previous=current
        groups.append(dict(name=match[1],shots=int(match[2]),made=int(match[3]),shot_windows=counts,made_windows=made,events=events));part=[]
    else:part.append(line)
(out/'phase-summary.json').write_text(json.dumps(groups,ensure_ascii=False,indent=2),encoding='utf-8')
table='\n'.join(f'| {g["name"].split("/")[0]} | {g["shots"]} | {g["made"]} | '+', '.join(map(str,g['shot_windows']))+' |' for g in groups)
text=f'''# 近距離／短球路驗證（2026-10-06）

影片：投籃4(3-8).mp4，42 秒、30 FPS、1260 影格；使用者真值 8 投 3 進。
本次未修改 Android 程式、模型、投籃／進球規則，也未安裝 APK。

## 實驗

同一 basketball.onnx（來源 YOLO11n best.pt），CPU 本機完整推論每幀；先縮到 640×360，再用既有 RGB/255、letterbox114、416 輸入與相同解碼。全部1260幀輸出為 full30.jsonl。
同一份輸出餵給現行 Java AnalysisEngine；先完整30FPS，再模擬12與7FPS。每個低幀率設定試四個取幀相位：週期的0、1/4、1/2、3/4。只改取幀，不改球框、判斷或門檻；沒有 MediaPipe。

| 設定 | 投籃 | 進球 | 八個投籃時段各自增加的投籃數 |
|---|---:|---:|---|
{table}

欄位按人工觀看影片定位的八個時間窗口統計，並非逐幀物件ID標註；原始事件／時間保留於 phase-summary.json。

## 影像核對

逐次查看0.1秒間隔的8張接觸表（shot-1.jpg 到 shot-8.jpg）。人工目視球離手到首次接觸框／板的粗略區間，誤差約0.1秒，並非離手感測或物理量測：

| 球次 | 離手附近 | 接觸框／板附近 | 粗略時間 |
|---|---:|---:|---:|
| 1 | 0.2–0.3 s | 1.1–1.2 s | 0.8–1.0 s |
| 2 | 9.9–10.0 s | 10.6–10.7 s | 0.6–0.8 s |
| 3 | 12.9–13.0 s | 13.5–13.6 s | 0.5–0.7 s |
| 4 | 17.4–17.5 s | 18.0–18.1 s | 0.5–0.7 s |
| 5 | 22.5–22.6 s | 23.0–23.1 s | 0.4–0.6 s |
| 6 | 27.0–27.1 s | 27.5–27.6 s | 0.4–0.6 s |
| 7 | 34.2–34.3 s | 34.7–34.8 s | 0.4–0.6 s |
| 8 | 39.8–39.9 s | 40.4–40.5 s | 0.5–0.7 s |

比較後幾球與第一球，短飛行時間的推測有影像支持。但7FPS下0.5秒仍有約3–4個採樣機會，不能說必然只有2點；模型漏偵測、框附近遮擋、追蹤選點會再減少有效點。

例如第4球的完整30FPS日誌，17.43–17.73秒反覆出現多球歧義／缺球，17.77才重新累積乾淨軌跡，17.87又被最短0.16秒條件拒絕，之後上升不足。最終30FPS在18.33秒取得穿框證據才補記投籃並算進。抽到較少影格時，這條救回路徑可能也失去證據。

## 結論

已以受控實驗證明：現有系統對較低採樣率與取幀時機敏感，足以造成這支影片漏投與漏進；現有模型在原始清楚影片完整逐幀條件下可取得8/3。因此目前優先改善有效球路保留、短軌跡與穿框時序，尚沒有必須換模型的證據。

不把此結果推廣為模型對所有場景足夠，也不把相機2/1完全歸因於短飛行時間。相機拍螢幕的縮放、曝光、焦距，以及球／框弱偵測仍未由影像逐球對照；12FPS仍會失敗，表示不能保證只提高到12FPS就解決。

這是桌面 ONNX 同權重分析与 Java 數值回放，**不是新的 A54 NCNN 相機實投測試**。規律採樣也不等同手機的非固定延遲。完整30FPS的8/3是本片整體計數符合真值，尚不是八球逐一配對的precision/recall證明。
'''
(out/'REPORT.md').write_text(text,encoding='utf-8')
print(table)
