# 手機抬球離手判斷

參考 basketball-shot-analysis-main/src/run.py 的抬球、靠近手、離手流程，新增 HandRelease，接入 AnalysisEngine。

- 球與可靠手腕先在肩膀上方靠近，再連續兩個真實球位置上升、遠離手腕並朝最近可靠籃框移動，才補記出手。
- 門檻依前臂長度與球大小調整，不使用參考專案固定的 100/120 像素。
- 姿態不可靠、換人、球追蹤歧義、時間中斷、暫停重置均丟棄持球證據。
- 離手與後續拋物線共用一次出手；既有無姿態球路判斷保留。
- 進球仍由 ShotDebug 的下降穿框證據確認，不因球在框下或離手就計進球。
- releaseTime 記錄最後觀測到持球的來源時間，confirmedAt 記錄確認離手時間；角度取最後持球姿態，不宣稱精確離手瞬間。

限制：需要投籃側手臂、球及可靠籃框可見。尚需手機實拍驗證持球門檻；合成與既有影片回放不能代表所有角度的準確率。

驗證：testDebugUnitTest、assembleDebug、lintDebug 成功。158 項測試全部通過，包含 7 項新增離手回歸。Lint 0 errors / 5 warnings（MainActivity 文字與圖示相關）。已更新 dist/SwishAI-Android-debug.apk；未進行新版手機實拍或安裝。
