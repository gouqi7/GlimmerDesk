# 微光桌面（GlimmerDesk）架构与人在传感设计说明

本文档记录 `0.1.0` 起确立的新桌面体系、预留扩展位规范、本地人在传感算法，以及单一 APK 持续覆盖升级机制。

---

## 1. 模块化动态桌面体系（Desk Architecture）

主界面由 `DeskShell` 统一托管，采用 **双层解耦架构**：

1. **全屏动态背景层（`DeskBackground`）**
   - `Portrait`（动态人物，默认）：循环暗影人物视频 + 首帧静图兜底。
   - `Tunnel`（星光隧道）：深空光影隧道循环视频 + 径向渐变兜底。
   - `Glitch`（微光律动）：赛博微光循环视频 + 靛青渐变兜底。
   - `Aurora`（静谧微光）：纯 Compose Canvas 实时渲染的暖金/淡青夜空呼吸流光，零视频解码功耗。
   - `Ink`（极夜素黑）：纯黑 OLED 极简省电底。
2. **可拖动组件层（`DeskWidgets`）**
   - 所有组件以安全区域相对比例 `(x, y) ∈ [0, 1]²` + 图层 `zIndex` 持久化。
   - 竖屏（`portrait`）与横屏（`landscape`）坐标完全独立保存。
   - 编辑桌面时采用内存草稿快照（`rememberSaveable`），旋转屏幕不丢失未保存改动，点「保存」一次性原子写入。

### 保留功能预制位置（Reserved Widget Slots）

为保证未来新能力接入时不破坏用户已排布好的桌面，系统在 `DeskWidgetId` 与 `DeskRepository` 中预置了稳定 Key 与默认防遮挡坐标：

| Key | 组件名 | 状态 | 默认竖屏中心 `(x, y)` | 默认横屏中心 `(x, y)` | 规划职责 |
| --- | --- | --- | --- | --- | --- |
| `clock` | 时钟 | Active | `(0.50, 0.22)` | `(0.50, 0.24)` | 8 款精选时钟样式、日期/农历/节日、翻页音效 |
| `weather` | 天气 | Active | `(0.50, 0.78)` | `(0.20, 0.80)` | Open-Meteo / 彩云双源天气，一行或卡片样式 |
| `pet` | 桌宠 | Reserved | `(0.18, 0.64)` | `(0.16, 0.54)` | 桌畔伴侣形象，订阅 `PresenceSnapshot` 主动打招呼与休眠 |
| `music` | 音乐 | Reserved | `(0.50, 0.89)` | `(0.50, 0.86)` | 媒体会话监听、正在播放与桌面切歌控制 |
| `ai_balance` | AI 余额 | Reserved | `(0.82, 0.64)` | `(0.84, 0.24)` | 模型 API 额度与消耗卡片 |
| `voice` | 小智语音 | Reserved | `(0.82, 0.89)` | `(0.84, 0.80)` | 语音唤醒、VAD 与实时对话状态栏 |

- **交互策略**：进入「编辑桌面」后可提前开关任意预留位、拖动摆放并保存坐标（编辑模式显示金色描边暗玻璃占位卡）；回到正常查看模式时，尚未上线的预留位自动隐藏不打扰背景；当后续版本实现该模块后，组件会自动出现在用户已预置好的坐标上。
- **存储契约**：键名严格遵循 `desk_<key>_<portrait|landscape>_<x|y|z>`，新增组件无需修改存储 Schema。

---

## 2. 本地「人在传感」算法（`PresenceDetector`）

源码位于 [PresenceState.kt](../../app/src/main/java/app/screenclock/domain/presence/PresenceState.kt) 与 [PresenceDetector.kt](../../app/src/main/java/app/screenclock/domain/presence/PresenceDetector.kt)，由 CameraX 前置摄像头单线程 `ImageAnalysis`（≤ 2 fps，仅取 Y 亮度平面，不预览、不录像、不存盘、不上传）驱动。

### 四阶段检测流水线

```text
灰度帧 (320x240 Y-plane)
  │
  ▼ 1. 空间降采样 (extractLumaGrid)
16×12 区块均值网格 (192 floats) + 全局均值 meanLuma + 标准差 stdLuma
  │  (彻底剥离人脸细节，单帧 < 0.5 ms)
  ▼ 2. 暗光 / 镜头遮挡过滤
meanLuma < 14 && stdLuma < 8 ? ──是──► PresenceState.LowLight (暂停更新基准)
  │ 否
  ▼ 3. 零均值光照归一化 (norm[i] = grid[i] - meanLuma)
  │  (免疫窗外日光漂移与屏幕背光亮暗变化)
  ├──► 通道 A（短期运动能量 motionScore）：|norm - prevNorm| 的 MAD 与显著区块占比
  └──► 通道 B（静态前景占有率 occupancyScore）：|norm - baselineNorm| 的显著区块占比与 MAD
  │
  ▼ 4. 滞回防抖状态机 + 冻结无人基准
  - Calibrating（前 3 帧 / ~1.5s）：建立初始空桌基准 baselineNorm
  - Absent → Present：需连续 2 帧满足强运动或强前景（防单帧噪点）
  - Present 维持：冻结 baselineNorm（解决“人静坐看书/办公不动”被误判离开的问题）
  - 静态防锁死：无任何运动超过 max(3 × 超时, 180s) 自动释放并重新学习基准（防椅子/杂物永久锁死）
  - Present → Absent：持续无活动超过用户设定时长（30s / 1m / 3m / 5m，默认 1m）
```

### 系统联动与扩展接口

- **无人微光省电**：当开启「人在传感」且「无人时自动压暗省电」打开时，进入 `Absent` 自动将窗口亮度压低至 `0.01f` 并叠加柔和暗幕；一旦检测到有人回归（`Present`）或用户轻触屏幕，立即唤醒恢复亮度。
- **未来伴侣订阅**：`ClockViewModel.presence: StateFlow<PresenceSnapshot>` 统一对外暴露状态与置信分数，后续桌宠与小智语音可直接订阅该流。

---

## 3. 单一 APK 持续更新与配置复用规范

- **固定包名**：`applicationId = "app.glimmerdesk"`（Debug 与 Release 保持同一包名，彻底告别 `.preview` 双应用割裂）。
- **版本递增**：每次发布只递增 `versionCode`（`1 → 2 → 3 ...`）与 `versionName`（`0.1.0 → 0.2.0 ...`）。
- **固定签名**：建议通过不入库的 `keystore.properties`（或环境变量 `GD_RELEASE_KEYSTORE`）配置个人长期固定密钥并离线备份；在本地开发阶段持续使用同一台电脑的固定签名密钥，即可在老机型上直接覆盖安装。
- **向后兼容配置**：所有设置存储在 `clock_settings.preferences_pb`（且已在 `backup_rules.xml` 中排除云备份保护 Token 隐私）与 `occasions.json`；字段新增均有默认值，旧废弃字段自动安全回退，保证老机型配置 100% 复用。
