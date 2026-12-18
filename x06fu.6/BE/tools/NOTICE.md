# FFmpeg

`ffmpeg.exe` 是本機既有 imageio-ffmpeg 套件內的 FFmpeg 7.1 Windows 執行檔副本，用於將電腦分析影片轉為瀏覽器可播放的 H.264。原本套件與專案沒有刪除；SwishAI 執行時不再依賴其路徑。

執行 `ffmpeg.exe -L` 可查看 GPL v3 或更新版授權資訊。專案：[FFmpeg](https://ffmpeg.org/)，原始碼：[FFmpeg 7.1](https://ffmpeg.org/releases/ffmpeg-7.1.tar.xz)，Windows 建置來源：[Gyan](https://www.gyan.dev/ffmpeg/builds/)。

可透過 `SWISHAI_FFMPEG` 指定自己的相容執行檔。移除本檔後，後端仍能輸出原版 MP4V，但瀏覽器播放支援可能不足。
