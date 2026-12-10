# 线上开源壁纸与动态效果审查与接入规范

本文档记录对外部开源壁纸 / 动态背景源的版权与可用性审查结论，以及微光桌面 `0.2.0` 的多引擎接入实现。

---

## 1. 候选开源来源审查结论

| 来源 | 类型 | 核查与授权结论 | 接入决策 |
| --- | --- | --- | --- |
| [`kmikeym/motion-backgrounds`](https://github.com/kmikeym/motion-backgrounds) | 纯 CSS / SVG 零依赖动态背景 | **已核实存在，CC0 1.0（公有领域）**，可自由改编、内嵌及商用 | **采纳思路并原生重写**：在 Android 端以零功耗 Compose Canvas 实现了「深空星海 (`Starfield`)」「流光波带 (`Waves`)」等原生动态场景，无需内嵌 WebView |
| `TrendCatcher2/shader-wallpapers` | 拟引入 GLSL 动态壁纸 | **核查仓库不存在**；同类高星 MIT 参考源为 [`dimitris-nik/ShaderWallpaper`](https://github.com/dimitris-nik/ShaderWallpaper) 与 [`alan7383/OpenDiffuse`](https://github.com/alan7383/OpenDiffuse) | **原生 AGSL 实现**：新增「星云着色器 (`NebulaShader`)」，Android 13+（API 33+）调用原生 **AGSL `RuntimeShader`** 实时运行 fBM 域扭曲流体星云，API 26–32 自动优雅降级为同色系多频微光 Canvas |
| `OpenGameArt animated-lofi-pixel-art-background-320x180` | 动态像素场景 | **精确 URL 路径不存在**；OpenGameArt 上像素素材需逐条核验 CC0 | **原生自研 CC0 像素动效**：新增「像素雨夜 (`PixelRain`)」，纯代码在像素网格上实时绘制夜景天际线、暖光窗格、斜落霓虹雨丝与水面倒影，横竖屏自适应且零版权风险 |
| [`itch.io` Free + Animated + CC0](https://itch.io/game-assets/free/tag-animated/tag-cc0) | 动画游戏美术资源筛选页 | **站点真实存在**，但属于创作者集合页，无法整站打包，需按单资产核验 CC0 | **提供自选接入通道**：支持用户将自行核验并下载的静图或 MP4 循环视频通过系统文件选择器直接导入到微光桌面私有缓存 |
| [`adiambassador/wallpapers`](https://github.com/adiambassador/wallpapers) | 二次元 / 游戏动态视频合集 | **核实无任何 LICENSE 文件**，README 明言收集自网络与二次元/游戏社区，默认受版权保护 | **严禁内置**：绝不将未授权第三方合集打包或预置到应用中；仅保留合规的「自定义 HTTPS 直链 / 本机导入」接口，由用户对个人本地素材自负合规责任 |

---

## 2. 多引擎动态背景与安全接入架构

`DeskBackground` 统一调度三大渲染引擎 + 一个安全缓存接入层：

1. **内置循环视频引擎**：`Portrait`（动态人物）、`Tunnel`（星光隧道）、`Glitch`（微光律动），`TextureView` + 静图/渐变首帧兜底。
2. **原生程序化 / 着色器引擎**（零视频解码、无限分辨率）：
   - `Aurora`（静谧微光）、`Starfield`（深空星海）、`Waves`（流光波带）、`PixelRain`（像素雨夜）、`NebulaShader`（Android 13+ AGSL `RuntimeShader` / API 26–32 Canvas 平滑回退）。
3. **精选线上开源图库 & 自定义媒体接入层**（`WallpaperCatalog.kt` + `WallpaperStorage.kt`）：
   - **精选库（NASA Public Domain）**：预置 5 张已核验公共领域深空与地球影像（船底座星云、创生之柱、夜地球城市星光、空间站轨道极光、哈勃超深场）；首次选择时下载至 `filesDir/wallpapers/`，后续完全离线复用。
   - **安全与资源约束**：强制 HTTPS（拦截 `http://`、`localhost` 及常见局域网段）、限制最多 3 次 HTTPS 跳转、校验 `Content-Type` 与图片解码头、限制单图 ≤ 12 MB / 单视频 ≤ 35 MB、`BitmapFactory` 自动降采样至 ≤ 1920px 防 OOM。
   - **静态图呼吸微动（Ken Burns）**：默认为静图叠加缓慢缩放平移（26 秒往复），可在弹窗中一键开关。
