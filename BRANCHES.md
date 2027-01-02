# 分支详情

## 文档索引

| 文件 | 内容 |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | 原理与实现：D-Bus 架构、Mixin 注入链、各版本 API 差异 |
| [BACKPORT_FEASIBILITY.md](BACKPORT_FEASIBILITY.md) | 向下适配可行性分析（1.12.2–26.2 版本矩阵、硬约束） |
| [MULTILOADER_MIGRATION_PLAN.md](MULTILOADER_MIGRATION_PLAN.md) | 26.1.2-26.2 多加载器迁移实施记录 |

## 26.1.2-26.2

### 支持范围

| 项目 | 版本 |
|---|---|
| Minecraft | 26.1.2 – 26.2（26.3+ 因 SDL3 原生 IME 不适配） |
| Fabric Loader | >= 0.15.0 |
| NeoForge | >= 26.1.2.76 |
| Java | >= 25 |

### 实现方式

该版本的 Minecraft/Fabric 组合使用 **official（Mojang 官方）命名空间**运行，
因此无需 intermediary 重映射，单个 jar 同时适配 Fabric 与 NeoForge。

工程为四子项目结构：`common / fabric / neoforge / universal`。`universal` 子项目
将 fabric 与 neoforge 产物合并为单 jar，并通过 `verifyUniversalJar` 校验其完整性。

**渲染**：`GameRenderer.render` TAIL 注入，调用 `PanelRenderer.create()` 新建
`GuiGraphics` + `flush()`，全程 official 命名空间，无需 refmap。

**构建产物**：单个 `linux-ime-fcitx-mc26.1.2-26.2-<version>.jar`，同时支持 Fabric 与 NeoForge。

### 安装

1. 安装 Fabric Loader 或 NeoForge，Fabric 用户还需 Fabric API。
2. 把 `linux-ime-fcitx-mc26.1.2-26.2-<version>.jar` 放进 `mods/` 目录。
3. 启动游戏，按 **右 Shift** 开关输入法（可在按键设置中更改）。

### 项目结构

```
build-logic/          Gradle 约定插件（multiloader-common / multiloader-loader）
common/src/main/java/linuxime/
  FcitxIntegration.java   Minecraft 侧集成
  ImeCore.java            输入法状态机与候选框渲染
  fcitx/FcitxClient.java  fcitx5 D-Bus 客户端
  dbus/                   自实现的 D-Bus 协议栈
  mixin/                  EditBox / Screen / Sign / HUD 注入
fabric/                 Fabric 入口
neoforge/               NeoForge 入口
universal/              合并 jar
```

### 构建

```bash
./gradlew build          # 构建，产物在 build/libs/
./gradlew deploy         # 构建并部署到测试客户端
```

---

## 1.19.4-1.21.11

### 支持范围

| Minecraft | 加载器 |
|---|---|
| 1.19.4 | Fabric · Forge |
| 1.20 – 1.20.1 | Fabric · NeoForge |
| 1.20.2 – 1.21.11 | Fabric · NeoForge |

> Forge 仅支持 1.19.4；1.20.1 起改用 NeoForge。

Java：1.19.4 – 1.20.4 用 Java 17，1.20.5+ 用 Java 21。

### 实现方式

该分支跨越多个 Minecraft 版本，存在三处主要代码分叉：

#### 渲染架构

注入点为 `Screen.renderWithTooltip` TAIL（有 Screen 时）与 `GameRenderer.render` TAIL
（无 Screen 时，用于显示切换提示）。

候选框以 **z=450** 的深度层绘制（Tooltip 为 z=400），确保显示在物品 tooltip 之上。

候选框背景使用 `GuiGraphics.fill(x,y,x2,y2,z,color)` 在深度缓冲写入 z=450；
文字绘制前通过 `PoseStack.translate(0,0,450)` 对齐到相同深度层，
再调用 `drawString()`，通过 LEQUAL 深度测试。

#### PanelRenderer 三个变体

| 变体 | 版本 | 说明 |
|---|---|---|
| `src/pose/` | 1.19.4 | 基于 `PoseStack` + `GuiComponent`，无 `GuiGraphics` |
| `src/graphics/` | 1.20 – 1.21.5 | 基于 `GuiGraphics`，有 6 参数 `fill(z)` |
| `src/stratum/` | 1.21.6 – 1.21.11 | 基于 `GuiRenderState` stratum 系统，通过反射取 `GameRenderer.guiRenderState`，调用 `nextStratum()` 获得独立渲染层，z 参数无意义 |

#### Mixin 模板变量

`src/templates/` 下的 Mixin 通过 Gradle 模板展开，按版本差异注入不同签名：

| 变量 | 说明 |
|---|---|
| `${graphics}` | 1.19.4 为 `PoseStack`，1.20+ 为 `GuiGraphics` |
| `${deltaType}` | 1.21+ 为 `DeltaTracker`，之前为 `float` |
| `${renderExtraParams}` | 1.20.x 及以下补 `long time,`（`GameRenderer.render` 有此参数） |
| `${screenRender}` | 1.21.9+ 为 `renderWithTooltipAndSubtitles`，之前为 `renderWithTooltip` |
| `${hudBody}` | `HudMixin` 注入体（调用 `PanelRenderer.create()`） |

#### 构建模型

每个 MC 版本单独出一对 jar（Fabric + Forge/NeoForge），通过 `-Pmc=<版本>` 指定：

```bash
./gradlew verifyJars -Pmc=1.21.1   # 构建并校验
./gradlew deploy -Pmc=1.21.1        # 部署到测试客户端
```

### 进度与已知状态

| 版本 | Fabric | Forge/NeoForge | 渲染 | 备注 |
|---|---|---|---|---|
| 1.19.4 | ✓ 测试通过 | ✓ 测试通过 | pose | |
| 1.20.1 | ✓ 测试通过 | ✓ 测试通过 | graphics | |
| 1.21.1 | ✓ 测试通过 | ✓ 测试通过 | graphics | |
| 1.21.11 | 部署完成 | 部署完成 | stratum | 待用户测试 |
| 其余版本 | 构建通过 | 构建通过 | — | 仅 CI 验证，未手动测试 |

### 安装

1. 安装对应版本的 Fabric Loader / NeoForge / Forge（Fabric 还需 Fabric API）。
2. 从 Releases 下载 `linux-ime-fcitx-mc<版本>-<加载器>-<模组版本>.jar` 放入 `mods/`。
3. 启动游戏，按 **右 Shift** 开关输入法。

### 项目结构

```
common/src/main/java/linuxime/
  FcitxIntegration.java   Minecraft 侧集成（注入点、target 解析）
  ImeCore.java            输入法状态机与候选框渲染
  GamePanel.java          渲染抽象接口
  fcitx/                  fcitx5 D-Bus 客户端
  dbus/                   自实现的 D-Bus 协议栈
  mixin/                  EditBox / Screen / Sign / HUD 注入
common/src/graphics/java/ PanelRenderer（1.20–1.21.5）
common/src/pose/java/     PanelRenderer（1.19.4）
common/src/stratum/java/  PanelRenderer（1.21.6+）
common/src/templates/     Mixin 模板（版本变量展开）
fabric/                   Fabric 入口
forge/                    Forge 入口（1.19.4）
neoforge/                 NeoForge 入口
```
