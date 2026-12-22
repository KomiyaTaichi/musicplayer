# Fox's Music Player

一個隨便搓著玩的音樂播放器！

## Release 構建與固定簽名

GitHub Actions 工作流（`.github/workflows/build.yml`）已整合為僅構建 **Release APK**。請在 GitHub 儲存庫的 `Settings -> Secrets and variables -> Actions` 設定以下 Secrets 以固定應用簽名：

- `KEYSTORE_BASE64`：簽名金鑰檔（`.jks` / `.p12`）的 Base64 內容
- `KEYSTORE_PASSWORD`：Keystore 密碼（亦相容舊名稱 `STORE_PASSWORD`）
- `KEY_ALIAS`：金鑰別名（工作流會自動對應至簽名設定）
- `KEY_PASSWORD`：金鑰密碼

> 請勿將金鑰檔或密碼直接寫入程式碼倉庫，一律透過 GitHub Secrets 管理。