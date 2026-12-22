# Fox's Music Player

一個隨便搓著玩的音樂播放器！

## Release 構建與固定簽名

GitHub Actions 工作流（`.github/workflows/build.yml`）已整合為僅構建 **Release APK**。請在 GitHub 儲存庫的 `Settings -> Secrets and variables -> Actions` 設定以下 Secrets 以固定應用簽名（別名固定為 `upload`）：

- `KEYSTORE_BASE64`：`my-upload-key.jks` 的 Base64 內容
- `STORE_PASSWORD`：Keystore 密碼
- `KEY_PASSWORD`：金鑰密碼