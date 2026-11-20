# Music App（暂名）

一个只跑洛雪（LX Music）自定义音源的 Android 播放器：本体不带曲库，音源脚本热插拔，界面参照网易云音乐。

- 项目路径：`~/AI/Project/music`
- 设计草稿：`~/AI/.tmp/music-app-draft.html`
- Android 参数表：`~/AI/.tmp/music-app-android-spec.md`

## 一、技术选型（性能优先）

| 层 | 选型 | 为什么 |
|---|---|---|
| UI | Kotlin + Jetpack Compose（BOM 最新，强跳过模式） | 动画走 RenderThread；共享元素、手势、弹簧曲线原生支持，做网易云那种封面放大和下拉关闭最省事 |
| 列表 | `LazyColumn` / `LazyVerticalGrid`，`key` + `contentType` + 固定行高 | 复用稳定，避免测量抖动 |
| 图片 | Coil 3 + 固定尺寸解码（`size()` 显式指定） | 防止加载 3000px 原图导致的内存与解码卡顿 |
| 播放 | Media3 `ExoPlayer` + `MediaSessionService` | 系统级锁屏/耳机键/音频焦点，前台服务保活 |
| 音源运行时 | QuickJS（`wang.harlon.quickjs`） | 洛雪移动端同款；比 WebView 轻两个数量级，比 J2V8 小，ES2020 够用 |
| 网络 | OkHttp + kotlinx-serialization | 脚本所有请求都经宿主，天然绕 CORS/UA/Referer |
| 存储 | Room | 歌单、播放历史、音源命中率 |
| DI | Hilt | 编译期校验，无反射 |
| 构建 | 多模块 + R8 + Baseline Profile | 冷启动与滚动帧率 |

不选 Flutter / RN / WebView 套壳：共享元素、模糊、唱片旋转这类动效在跨端方案里要么失真、要么掉帧；QuickJS 是唯一必须引入的 native 依赖。

## 二、模块划分

```
music/
├── app/                     # 单 Activity、导航、主题装配
├── core/
│   ├── design/              # 令牌、组件、图标（VectorDrawable）
│   ├── data/                # Room、Repository、缓存
│   └── player/              # ExoPlayer、MediaSessionService、本地代理
├── feature/
│   ├── music/               # 音乐页：搜索框 / 我喜欢的音乐 / 最近播放
│   ├── nowplaying/          # 播放页、歌词、共享元素
│   └── source/              # QuickJS 运行时 + 音源管理
└── baselineprofile/
```

`feature` 之间不互相依赖，跨页只走 `core:data` 的 `StateFlow`。

## 三、范围（v2）

只做两个 Tab：**音乐**（搜索框 + 我喜欢的音乐 + 最近播放）和**音源**（3 张音源卡 + 添加 + 说明）。播客、推荐歌单、排行榜、金刚区不做——脚本只有 `musicUrl` 能力，这些入口点了没有数据。搜索本身由 App 自建接口负责，脚本只把歌曲 ID 解析成播放地址。

## 四、音源运行时

脚本只认 `globalThis.lx` 这六个字段，运行时按此注入：

| 字段 | 实现 |
|---|---|
| `EVENT_NAMES` | 宿主常量表：`request` / `inited` / `updateAlert` |
| `request(url, options, cb)` | 投递到 OkHttp 协程，回主线程回调；支持 headers、超时 8s |
| `on(event, handler)` | 登记处理器，宿主在播放请求时调用 |
| `send(event, data)` | `inited` 时收 `sources` 与 `qualitys`，写进源清单 |
| `utils` | base64、buffer、AES/RSA（`crypto`）、inflate（酷我解密用） |
| `env` / `version` | 固定 `mobile` / App 版本号，部分脚本靠它分支 |

约束：

- 每个源一个 QuickJS 实例，串行队列，禁止并发重入。
- 脚本无文件、无反射、无 `require`，只能通过 `lx.request` 出网。
- 单次 `musicUrl` 超时 8s，失败自动切下一个源（按命中率排序）。
- 源清单订阅三个仓库的 `latest.js`：版本号比对 → 落盘 `filesDir/sources/` → 失败回滚上一版。

## 五、播放链路

```
播放请求
 → SourceManager 选源（命中率 × 音质优先级）
 → QuickJS 脚本 musicUrl
 → PlayUrl(url, headers)
 → 本地代理 127.0.0.1:随机端口（补 Referer/UA，透传 Range）
 → ExoPlayer
```

代理是必需层，不是可选优化：大部分直链带 Referer/UA 校验，且酷我/酷狗部分源需要解密，统一在代理里做，ExoPlayer 只认干净 URL。

## 六、动效与性能约束

- 所有动画只改 `graphicsLayer`（`translationX/Y`、`scale`、`rotationZ`、`alpha`），不触发测量与布局。
- 唱片旋转用 `rememberInfiniteTransition`，暂停时记录当前角度而非重置。
- 模糊只在播放页静止时算一次并缓存；滚动中禁 `Modifier.blur`。
- 列表内不读会频繁变化的 `State`；播放进度用 `derivedStateOf` 或 `snapshotFlow` 节流到 1Hz。
- 基准：首页滚动 60fps、播放页首帧 < 200ms、冷启动可交互 < 700ms。

### 装机包不许走调试解释器（2026-11-15 定，与方寸同一条规范，硬约束）

装机包一律 `isDebuggable = false`：`debuggable=true` 会让 ART 走调试解释器、安装时不做 AOT 编译，Compose 首帧要现 JIT，冷启动头几秒必然发涩——上面那条「冷启动可交互 < 700ms」在 debuggable 包里根本不可能达到，改界面代码也改不好。

- 默认值钉在 `app/build.gradle.kts` 的 `buildTypes.debug`（读 `-Pdebuggable`，缺省 `false`），任何人不得把缺省值改回 true。
- 日常构建、装机、回归都用这一档；`POST /v1/android/build`（body `{"project":"music"}`）产出的就是它。
- 临时断点/布局检查：只在命令行加 `-Pdebuggable=true` 构建一次，用完立刻按默认参数重装。
- 验收：`aapt2 dump xmltree app-debug.apk --file AndroidManifest.xml` 里 `<application>` 不带 `debuggable` 属性。
- `androidx.compose.ui:ui-tooling` 不进装机包。

## 七、里程碑

1. **M1 壳**：单 Activity + 两个 Tab（音乐 / 音源）+ 迷你条 + 播放页骨架（纯假数据、动效齐）。
2. **M2 运行时**：QuickJS + lx shim，跑通一个源的 `musicUrl`，日志可见。
3. **M3 播放**：本地代理 + ExoPlayer + 前台服务 + 锁屏控制。
4. **M4 源管理**：订阅三仓库、版本比对、优先级与熔断。
5. **M5 数据**：Room 歌单/历史/命中率，搜索聚合去重。
6. **M6 打磨**：共享元素、歌词滚动、Baseline Profile、大字体与平板适配。

## 八、已知风险

- 三个仓库里最省事的源是薄客户端（转发到第三方后端），后端起不来即失效；需自己维护 API 层兜底。
- 部分脚本混淆 + 内嵌密钥，行为不可审计，沙箱只能限制能力不能限制逻辑。
- 各家接口随时改版，脚本可用性以周为单位波动，UI 必须默认「会失败」而不是「一定能播」。
