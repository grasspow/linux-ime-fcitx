# linux-ime-fcitx 向下适配可行性分析（目标：1.12.2 ～ 26.2）

> 结论先行：**"一套代码、一个 jar 通吃 1.12.2～26.2 + Forge/Fabric/NeoForge 三加载器"不可行**；
> 但以"分层的多分支/多产物"形式向下适配是可行的，工程量随目标版本下探急剧上升。
> 推荐：现代分支（1.19.4+，或至少 1.20.1+）+ 可选的 1.12.2 Legacy Forge 专用分支。

## 1. 硬约束（按不可逾越程度排序）

### 1.1 Java 运行时断崖

| MC 版本 | 运行时 Java | class major | 对本模组的影响 |
| --- | --- | --- | --- |
| 1.12.2 | Java 8 | 52 | D-Bus 的 AF_UNIX `SocketChannel` 是 JDK16+ API（JEP 380）；Java 8 必须 shade junixsocket（JNI .so）或降级走 `fcitx5-remote` 子进程 |
| 1.16.5 | Java 8 | 52 | 同上 |
| 1.18.2 | Java 17 | 61 | 内置 AF_UNIX 可用 |
| 1.20.1 | Java 17 | 61 | 同上 |
| 1.21.1 | Java 21 | 65 | 同上 |
| 26.x | Java 25 | 69 | 现状 |

单一 class 文件版本无法同时满足 Java 8 与 Java 25 运行时；即使代码不用新语法，`SocketChannel.open(StandardProtocolFamily.UNIX)` 也必须抽象成"传输层接口 + 按运行时选择实现"。

### 1.2 加载器覆盖范围

| 加载器 | 覆盖的 MC 版本 | 对本模组的意义 |
| --- | --- | --- |
| Fabric Loader | 1.14+（正式起点） | 1.12.2 只能用非官方的 Legacy Fabric 分叉，不属于"官方 multiloader"范畴 |
| NeoForge | 1.20.1 起（1.20.1 已停止维护，官方建议 1.20.2+） | **"包含 NeoForge 的 multiloader"版本下限就是 1.20.1**；更低版本只剩 Forge+Fabric 双加载器 |
| Forge | 1.12.2 ～ 1.21.x 全程存在 | 1.12.2 需 `mcmod.info` 元数据、SRG 命名空间、外置 Mixin（MixinBooter/UniMixins），`compatibilityLevel` 上限 JAVA_8 |
| Forge 1.16+ / NeoForge 全系 | 内置 Mixin（0.8.x → Fabric fork） | 1.16.3+ Mixin 0.8.2；1.20.1 0.8.5；1.20.4+/NeoForge 转向 FabricMC sponge-mixin fork |

### 1.3 输入/GUI API 断代（本模组的全部注入点）

| 世代 | 键盘入口 | 文本框 | 告示牌 | 多行框 | Screen 渲染入口 | 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| 1.12.2 | `GuiScreen.handleKeyboardInput()` + LWJGL2 `Keyboard` 轮询，`keyTyped(char,int)` | `GuiTextField`（`writeText/getText/getCursorPosition`） | `GuiEditSign` 直接写 `signText[]` | 无 | `drawScreen(int,int,float)` + `GlStateManager` | 键码是 LWJGL2 码，非 GLFW 码，Keysyms 映射需重写 |
| 1.14–1.16.5 | `KeyboardListener.keyPress(long,int,int,int,int)` / `charTyped(long,int,int)`；Screen 用 `keyPressed(int,int,int)`/`charTyped(char,int)` | `TextFieldWidget`(1.14–1.16)→`EditBox`(1.17+) | `EditSignScreen`(1.16.5) | 无（1.19.4 前不存在） | `render(PoseStack,int,int,float)`(1.16+) | GLFW 码，Mixin 可行 |
| 1.17–1.19.3 | `KeyboardHandler.keyPress(long,int,int,int,int)`（同签名） | `EditBox`（`insertText/getValue/getCursorPosition`） | `SignEditScreen` + `TextFieldHelper`(1.18+) | 无 | 同上 | |
| 1.19.4–1.21.8 | 同上（int 三参派发） | `EditBox` | `AbstractSignEditScreen`（`messages/line/signField`） | `MultiLineEditBox` + `MultilineTextField`（1.19.4 引入） | `render(GuiGraphics,int,int,float)` + `renderWithTooltip` | 本模组逻辑层最完整的最早世代 |
| 1.21.9–1.21.11 | `KeyboardHandler.keyPress(long,int,KeyEvent)` / `charTyped(long,CharacterEvent)`；Screen `keyPressed(KeyEvent)` | 同上（签名换事件对象） | 同上 | 同上 | 仍是 `GuiGraphics.render*` | KeyEvent/CharacterEvent/InputWithModifiers 于 1.21.9 引入 |
| 26.1–26.2 | 同 1.21.9 签名 | 同上 | 同上 | 同上 | `GuiGraphicsExtractor` + `extractRenderStateWithTooltipAndSubtitles`（26.1 GUI 重构，26.2 定稿入口） | 本模组当前实现 |
| 26.3+（SDL3） | Java 签名不变，事件源换 SDL3 | — | — | — | — | **按需求排除**；且 SDL3 原生 IME（`SDL_EVENT_TEXT_EDITING/INPUT` + Wayland text-input-v3）与本模组 D-Bus 转发会双重提交，不适配是正确决策 |

本地实证：26.1.2 与 26.2 的上述全部类/成员签名逐项 `javap` 核对一致（本仓库可下探至 26.1.2）；1.20.1/1.21.1 为混淆 jar（official→intermediary），Yarn 1.20.1/1.21.1 均显示 `Keyboard.onKey(JIIII)V`、`Keyboard.onChar(JII)V`、`Screen.renderWithTooltip`，即 KeyEvent record 体系在 1.21.9 才出现。

### 1.4 混淆与 refmap

- 1.12.2 运行时为 SRG 名；Forge 1.16–1.21.x 生产运行时同样以 SRG/searge 名加载 Mixin 目标，靠各工具链（ForgeGradle/NeoGradle/ModDevGradle、Loom）在构建期生成 refmap；
- Fabric 运行时为 intermediary；
- 因此**每个"加载器 × MC 大版本"组合都需要各自的 refmap**。这是社区（Architectury、MultiLoader-Template、Dramatic Doors 等）全部采用"common 源码集 + 每加载器/每版本分别出 jar"的原因：单 jar 内多 manifest 可共存（`fabric.mod.json` 忽略外来 manifest；Forge 读 `mods.toml`/`mcmod.info`；NeoForge 1.20.5+ 读 `neoforge.mods.toml`），但 refmap 无法共用，跨加载器单 jar 只在同映射空间（如 26.x official 命名空间，本模组现状）才成立。

## 2. 可行性分层（按工程量）

### Tier A：26.1–26.2（现状，已完成）
official 命名空间、无 refmap、单 jar 双加载器，Fabric + NeoForge 均已实测通过。

### Tier B：1.21.9–1.21.11（小改）
- Mixin 注入点签名与 26.x 相同（KeyEvent/CharacterEvent record 均已存在）；
- 差异只在渲染：`GuiGraphics` 替代 `GuiGraphicsExtractor`，`Screen.renderWithTooltip(GuiGraphics,int,int,float)` 替代 `extractRenderStateWithTooltipAndSubtitles`；面板绘制 API 从 `extractXxx` 改回 `fill/drawString` 形态；
- NeoForge 21.9.x、Forge 1.21.9+、Fabric Loader 三者齐备；
- refmap：Fabric 侧需 intermediary refmap，Forge/NeoForge 侧需各自生成。

### Tier C：1.19.4–1.21.8（中等，覆盖面最大）
- 全部注入点回退到 int 三参形态：`KeyboardHandler.keyPress(long,int,int,int,int)`、`EditBox.keyPressed(int,int,int)`、`charTyped(char,int)`；
- `AbstractSignEditScreen`、`MultiLineEditBox/MultilineTextField`、`TextFieldHelper` 均已存在，TextTarget 适配器可基本复用；
- 渲染为 `GuiGraphics`（1.20+）或 `PoseStack`（1.19.x），需两套小适配；
- 加载器：Forge+Fabric 全程，NeoForge 自 1.20.1/1.20.2 起；
- Java 17/21，内置 AF_UNIX 可用，D-Bus 栈原样可用。

### Tier D：1.16.5–1.19.3（中大）
- `EditBox` 仅 1.17+ 存在，1.16.5 是 `TextFieldWidget`；告示牌 1.16.5 是 `EditSignScreen`（`TextInputUtil`）、1.18+ 才有 `SignEditScreen`+`TextFieldHelper`；
- 多行文本框不存在，需放弃该特性或自实现；
- 渲染 1.19.x 前（1.16–1.18）是 `PoseStack` 直绘，候选面板绘制代码要单独写一版；
- Java 8（1.16.5）与 Java 17（1.18+）分裂，传输层需 junixsocket 分支。

### Tier E：1.12.2（大，等价于一个独立项目）
- Forge 专属（官方 Fabric 不支持；Legacy Fabric 属非官方分叉）；
- `GuiTextField`/`GuiEditSign`/`GuiScreen.keyTyped(char,int)`，LWJGL2 键码体系，Keysyms 重写；
- LWJGL2 时代输入是轮询模型，Mixin 拦截点要改到 `GuiScreen.handleKeyboardInput`/`keyTyped` 层；
- Mixin 需 MixinBooter 或 UniMixins 前置，SRG refmap，`mcmod.info` 元数据；
- Java 8 + junixsocket shaded（或 fcitx5-remote 降级）；
- D-Bus 协议栈与 FcitxClient 是纯 Java，可下移（这是唯一全世代通用的部分）。

## 3. 结论与建议

1. **能，但不能以"一个模组"的形态**：跨 1.12.2～26.2 必须拆成分层产物（每层一份 mixin 配置、一套版本适配器、一个 jar），共享的只有 `dbus/`、`fcitx/` 协议层与集成层骨架（`FcitxIntegration` 的 TextTarget 抽象按世代实现多份）。
2. **"包含 NeoForge"把 multiloader 下限锁定在 1.20.1**；1.16.5–1.19.x 只能做到 Forge+Fabric 双加载器；1.12.2 只剩 Forge（或非官方 Legacy Fabric）。
3. **推荐落地顺序**：
   - 第一优先 Tier B+C（1.19.4–1.21.11）：改动集中、覆盖 1.20/1.21 主流玩家群，NeoForge 可全程在场；其中 1.19.4–1.21.8 与 1.21.9–1.21.11 可合并为两个 source set 共享协议层；
   - 第二优先按需做 Tier D（1.16.5/1.18.2，Forge+Fabric）；
   - Tier E（1.12.2）仅在确有需求时立项：它是一个独立 Legacy Forge 工程（MixinBooter 前置 + junixsocket shading + LWJGL2 键码映射），与主仓库以分支/子仓库形式共存，不建议追求与其它世代共享构建。
4. **26.3+ 不适配**：SDL3 自带 `SDL_EVENT_TEXT_EDITING/INPUT` 与 Wayland text-input-v3，官方 IME 链路已通，本模组继续转发 D-Bus 会与游戏内建 IME 双重提交（且已知 MC-311297 等窗口期缺陷），维持上限 26.2 是正确决策。
5. 顺带更正一处调研噪音：有资料称 fcitx5 无 `org.freedesktop.portal.Fcitx` 服务名；本机两加载器客户端实测日志显示 IC 创建于 `/org/freedesktop/portal/inputcontext/46|47`，portal 前端在本环境确实可用（fcitx5 dbusfrontend 的 portal 支持），该说法不适用于本模组运行环境。

## 4. 主要来源

- JDK：[JEP 380 Unix-Domain Socket Channels](https://openjdk.org/jeps/380)；[junixsocket 兼容矩阵](https://kohlschutter.github.io/junixsocket/compatibility.html)；[dbus-java 版本矩阵](https://github.com/hypfvieh/dbus-java)
- 版本链：[1.21.8→1.21.9 迁移指南（KeyEvent 引入）](https://leclowndu93150.github.io/Porting-Primers/detailed-primers/1.21.9-from-1.21.8.html)；[mappings.dev KeyboardHandler 1.21.1/1.21.9](https://mappings.dev/1.21.9/net/minecraft/client/KeyboardHandler.html)；[NeoForge 26.1 GUI 重构公告](https://neoforged.net/news/26.1release)；[26.2 Screen 入口（fabric-api mixin）](https://github.com/FabricMC/fabric-api/blob/26.2/fabric-screen-api-v1/src/client/java/net/fabricmc/fabric/mixin/screen/ScreenMixin.java)
- 加载器：[Fabric FAQ 支持范围](https://wiki.fabricmc.net/faq:user)；[Legacy Fabric](https://legacyfabric.net/)；[NeoForge fork 说明](https://neoforged.net/news/theproject)；[NeoForge 20.5 mods.toml 改名](https://neoforged.net/news/20.5release/)；[Forge Java 版本表](https://github.com/MinecraftForge/MinecraftForge/blob/26.3/docs/README.md)
- Mixin 生态：[MixinBooter](https://github.com/CleanroomMC/MixinBooter)；[UniMixins](https://github.com/LegacyModdingMC/UniMixins)；[sponge-mixin 版本史](https://repo.maven.apache.org/maven2/net/fabricmc/sponge-mixin/)
- SDL3/IME：[26.3 Snapshot 4 SDL3 报道](https://www.gamingonlinux.com/2026/07/minecraft-26-3-snapshot-4-brings-sdl3-and-prefers-wayland-on-linux/)；[SDL3 SDL_StartTextInput](https://wiki.libsdl.org/SDL3/SDL_StartTextInput)；[MC-311297](https://mojira.dev/MC-311297)；[glfw IME issue #2097](https://github.com/glfw/glfw/issues/2097)
- 社区先例：[IME-Hotfix](https://github.com/Slaviaaa2/IME-Hotfix)；[BetterWayland](https://github.com/Br0bserver/better-wayland)；[Minecraft-IME-Support](https://github.com/mrp1geonn/Minecraft-IME-Support)；[glfw-mc（26.3 后废弃）](https://github.com/bczhc/glfw-mc)；[MultiLoader-Template](https://github.com/jaredlll08/MultiLoader-Template)；[Architectury](https://docs.architectury.dev/)
- 本地实证：26.1.2/26.2 jar `javap` 签名核对；1.20.1/1.21.1 混淆 jar + Yarn `1.20.1+build.10`、`1.21.1+build.3` 映射核对；两加载器客户端运行日志（IC 路径、commit 记录）。
