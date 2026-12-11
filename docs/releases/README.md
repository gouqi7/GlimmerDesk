# 微光桌面（GlimmerDesk）构建、签名与交付规范

- `app/src/`：Android 源码、资源和测试，保持 `domain` / `data` / `controller` / `ui` 四层架构。
- `docs/architecture/`：核心架构与算法设计文档。
- `docs/releases/`：每个版本的原始更新说明。
- `scripts/package_delivery.py`：校验固定包名（`app.glimmerdesk`）与签名，生成标准交付目录与 SHA-256。
- `dist/`：本地构建交付产物（不提交到 Git）。

## 交付目录规范

每次发布输出一个以版本号和构建日命名的目录：

```text
dist/GlimmerDesk-v0.1.0-YYYY-MM-DD/
├── GlimmerDesk-v0.1.0-YYYY-MM-DD.apk
├── GlimmerDesk-v0.1.0-YYYY-MM-DD.apk.sha256
├── README.md
└── preview.png 或 screenshot.png
```

## 单一 APK 持续覆盖升级（老机型复用配置）

为了让老机型每次升级都能**直接覆盖安装并无损保留城市、彩云 Token、纪念日与桌面布局**：

1. **永不修改 `applicationId`**：始终保持 `app.glimmerdesk`。
2. **始终递增 `versionCode`**：`0.1.0` 为 `1`，下次发版改为 `2`、以此类推。
3. **固定同一把签名密钥**：
   - 本地固定调试签名：保持本机 `~/.android/debug.keystore` 不变（建议妥善备份），之后每次 `:app:assembleDebug` 都可直接覆盖安装。
   - 正式固定发布签名（推荐）：在项目根目录创建不入库的 `keystore.properties`：
     ```properties
     storeFile=C:/path/to/glimmerdesk-release.jks
     storePassword=你的口令
     keyAlias=glimmerdesk-release
     keyPassword=你的口令
     ```
     然后执行 `.\gradlew.bat :app:assembleRelease` 即可输出固定签名的正式包。

## Windows 出包流程

```powershell
$date = [DateTime]::UtcNow.AddHours(8).ToString('yyyy-MM-dd')
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
python scripts/package_delivery.py `
  --apk app/build/outputs/apk/debug/app-debug.apk `
  --date $date `
  --notes docs/releases/0.1.0.md `
  --image docs/images/app-icon.png `
  --image-kind preview
```

连接真机或模拟器时，推荐用 `adb shell screencap` 抓取真实运行画面并传入 `--image-kind screenshot`。

## 版本索引

- [0.3.0](0.3.0.md)：彻底解耦桌面背景与 8 款纯时钟样式、AI 余额组件正式接入 CLI Proxy API Management Center（剩余 Token + 消耗曲线）、修复多项编辑/传感/缓存/Lint 问题。
- [0.2.1](0.2.1.md)：全组件自由拖拽/滑块缩放（60%～150%）、修复 4 项核心业务流、精简三 Tab 编辑面板与通透悬浮时钟美化。
- [0.2.0](0.2.0.md)：开源动态背景引擎扩充（深空星海、流光波带、像素雨夜、AGSL 星云着色器）与线上 Public Domain 壁纸库／自定义图片与 MP4 接入。
- [0.1.0](0.1.0.md)：微光桌面首个独立版本（动态背景体系、预留功能槽位、本地人在传感算法、双源天气与单一 APK 升级底座）。
