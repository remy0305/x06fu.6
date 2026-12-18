# 離線投籃診斷日誌

1.3.1 會在 App 私有儲存空間持續寫入 `shot-trace.jsonl`。不需要 USB、網路或電腦；停止分析與重新開啟 App 不會清除日誌。解除安裝或清除 App 資料會刪除日誌。單檔達 16 MiB 時輪替，保留目前與上一份，較早資料會被覆寫。

每個已完成分析的影格記錄：來源時間、日期時間、分析工作與相機綁定識別碼、FPS、處理時間、全部偵測框與信心值、目前連續球軌跡、出手拒絕原因、穿框狀態與原因、向下移動與 X 範圍、Entry／Center／Exit 條件、投籃 ID／來源／結果及統計。偵測框陣列為 `[class, confidence, x1, y1, x2, y2]`；軌跡點為 `[source_seconds, x, y]`。日誌不包含影片或影像，不能用來確認模型是否看到了真正的球。

JSON 快照在分析執行緒建立，檔案寫入使用独立執行緒及最多 256 筆的佇列。若儲存速度不足，捨棄日誌而不阻塞分析，下一筆記錄 `log_dropped_frames`。每筆寫入後關閉檔案；強制終止或裝置當機可能失去尚在佇列的最後幾筆。

測試後重新連接手機，執行：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tools\pull-shot-log.ps1
```

日誌保存到電腦 `verification-a54/shot-log-日期時間/`。可用 `python tools/summarize-shot-log.py <shot-trace.jsonl路徑>` 查看原因統計與狀態變化；有上一份時一併傳入其路徑。相機錯誤和生命週期紀錄也一起取回。讀取功能適用目前安裝的 debug APK。
