# 發布

[English](RELEASING.md) · [简体中文](RELEASING.zh-Hans.md) · **繁體中文** · [日本語](RELEASING.ja.md)

首次公開發布（1.0.0）及之後各版本的檢查清單。

## 版本號碼和變更日誌

1. `gradle.properties`：設定 `hometint.versionName`（首次發布為 `1.0.0`），並提高 `hometint.versionCode`。首次發布之前版本名稱維持 0.x；版本代碼只增不減。
2. `CHANGELOG.md`：為該版本標上日期。
3. 再檢查一次設定應用程式：在 HomeTint_API37 模擬器上執行 `tools/ui_regress.sh check`，它會列出與上次 `baseline`（在上一個版本發布時產生）顯示不同的頁面；逐一查看 build/ui-regress/check 中所列頁面的 PNG。
4. 用新版本重新啟動桌面之前（以及桌面更新之後），對照桌面檢查掛鉤：取出桌面的 APK（`adb shell pm path com.android.launcher`，然後 `adb pull`；Pixel 為 `com.google.android.apps.nexuslauncher`），執行 `python -I tools/hook_precheck.py <apk>`。它用 SDK 的 dexdump 讀取 APK 中的 dex 檔案，回報掛鉤程式碼查找的每個類別、方法和欄位：`MISSING`（缺少必要項目：模組將無法啟動）、`ABSTRACT`（LSPosed 拒絕掛鉤）或 `missing-optional`（略過並記入記錄）。出現前兩種情況之一時，結束狀態為 1。掛鉤程式碼新增查找目標時，請在同一項變更中將其加入 `tools/hook_targets.json`；`--dump <class>` 可列出桌面在某個類別中宣告的內容。如果工具找不到 dexdump（從 Microsoft Store 安裝的 Python 看不到 AppData 下的 SDK），請將 `build-tools/<version>` 中的 `dexdump.exe` 及其旁邊的 DLL 複製到自己的資料夾，再以 `--dexdump` 指定。
   重新啟動後在裝置上的檢查見 [docs/DEVICE_CHECKS.zh-Hant.md](docs/DEVICE_CHECKS.zh-Hant.md)。

## GitHub（原始碼存放庫 `ShiomiMio/HomeTint`）

1. 用於簽署的存放庫密鑰（secrets）：`SIGNING_KEYSTORE_BASE64`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_ALIAS`、`SIGNING_KEY_PASSWORD`。每個版本都必須以同一把金鑰簽署，否則使用者須先解除安裝才能更新。切勿提交金鑰庫或 `keystore.properties`。
   發布金鑰為 `signing/hometint.p12`（別名 `hometint`，`CN=ShiomiMio`，憑證 SHA-256 `79:62:35:4C:C2:20:18:3E:08:C3:FA:4C:AA:A9:FE:EE:53:AD:0C:E8:4A:F0:F1:81:89:D9:0C:4A:95:58:1C:19`），其密碼在 `keystore.properties` 中。兩者都須在專案之外備份。
2. 首次推送之前：不得留有改寫歷史的備份（`git for-each-ref refs/original` 沒有輸出；以 `git update-ref -d` 刪除，再執行 `git gc --prune=now`），歷史中也不得含有本存放庫無權收錄的他人作品。
3. 建立標籤 `v<version>` 並推送；工作流程會建構並建立一個草稿發布，附上 APK、社群伺服器 jar 和圖示庫工具（`hometint-libtools.jar`，名稱固定不變：工具的指南連結到這個檔案）。

## LSPosed 模組存放庫（modules.lsposed.org）

套件名稱 `moe.shiomi.hometint` 位於作者自己的網域 shiomi.moe 之下。該存放庫在核准提交之前要求證明這一點：在根網域（shiomi.moe，而非子網域）上新增一筆 TXT 記錄，值為 `lsposed-modules-repo-verification=ShiomiMio`（提交所用的 GitHub 使用者名稱）。請在第 1 步之前於網域的 DNS 服務商完成設定。（沒有自己的網域時，規則是使用 `io.github.<GitHub 使用者名稱>` 前綴，HomeTint 在 0.6.0 之前使用的就是這種套件名稱。）

1. 首次：在 `Xposed-Modules-Repo/submission` 中建立標題為 `[submission] moe.shiomi.hometint` 的 issue。機器人會建立 `Xposed-Modules-Repo/moe.shiomi.hometint`，並邀請你成為維護者。
2. 在該存放庫中（不存放原始碼）：
   - `SUMMARY` 和 `README.md`：從 [docs/lsposed-repo](docs/lsposed-repo) 複製。
   - Description 填 `HomeTint`，Home page 填 `https://github.com/ShiomiMio/HomeTint`（兩者都須在瀏覽器中設定，API 無法修改）。
   - 網站支援的其他中繼資料檔案列在提交說明 README 所連結的範例存放庫中；建立存放庫時請查看。
3. 每次發布：建立一個發布，標籤為 `<versionCode>-<versionName>`（例如 `148-0.4.8`，取自 `gradle.properties`），標題為版本名稱，內文為變更日誌中的對應條目，並附上 GitHub 發布中已簽署的 LSPosed 版 APK（`HomeTint-v<version>.apk`，不是 `-noroot` 那個）。建立發布時須同時附上 APK：機器人只會取用建立時已附帶 APK 的發布。

## 應用程式商店（免 root 版）

- 商店介紹文字：`fastlane/metadata/android/<locale>/`（`title.txt`、`short_description.txt`、`full_description.txt`；en-US、zh-CN、zh-TW），即 F-Droid、IzzyOnDroid 和 fastlane 讀取的目錄結構。這些文字介紹的是免 root 版。
- 螢幕截圖：在 HomeTint_API37 模擬器上執行 `PACK=<一個已安裝的 HomeTint 圖示包> tools/store_shots.sh`，為每種介紹語言向 `fastlane/metadata/android/<locale>/images/phoneScreenshots/` 寫入六張截圖（1080 × 2160：商店最多接受 2:1；使用 System UI 示範模式讓狀態列保持整齊）。請在裝有真實圖示和圖示包的環境中執行：模擬器上有哪些應用程式、規則和圖示包，商店頁面就顯示哪些。
- App Bundle：`./gradlew :app:bundleNorootRelease`（以發布金鑰簽署）→ `app/build/outputs/bundle/norootRelease/app-noroot-release.aab`。
- 隱私權政策網址：公開存放庫中的 docs/PRIVACY.md（zh-CN 介紹用 docs/PRIVACY.zh-Hans.md，zh-TW 用 docs/PRIVACY.zh-Hant.md）。
- 無論來自哪個管道，兩個版本都必須以同一把金鑰簽署：它們宣告了同一項簽章權限（`moe.shiomi.hometint.permission.MOVE_SETTINGS`），而某項權限已由另一個簽章不同的應用程式宣告時，Android 會拒絕安裝宣告該權限的應用程式。因此，以商店自有金鑰簽署的商店（F-Droid 的一般建構）會導致另一個版本無法安裝：請選擇按原樣發布正式版 APK 的商店（IzzyOnDroid），或保留開發者簽章的 F-Droid 可重現建構。
- 不上架 Google Play（2026-12-01 決定）：免 root 版會安裝它產生的圖示包，因此需要 `REQUEST_INSTALL_PACKAGES`，而 Play 只允許核心用途屬於其所列用途之一的應用程式使用該權限（瀏覽器、可收發附件的通訊應用程式、檔案管理、企業管理、備份與還原、換機、穿戴式裝置配套應用程式）。發布管道：GitHub Releases、F-Droid / IzzyOnDroid 及其他應用程式商店，均按原樣使用 APK。
