# Tier B+C 落地实施计划（分支 `1.19.4-1.21.11`）

> 依据 `docs/BACKPORT_FEASIBILITY.md` 第 3 节推荐落地顺序：第一优先 **Tier B（1.21.9–1.21.11）+ Tier C（1.19.4–1.21.8）**。
> 本分支仍采用 multiloader 结构（common 协议层 + 每加载器/每版本适配），但加载器覆盖范围按版本段划分。

## 1. 版本矩阵与加载器边界

| MC 版本 | Fabric | Forge | NeoForge | 输入/渲染世代 |
| --- | --- | --- | --- | --- |
| 1.19.4 | ✅ | ✅ | ❌ | C：int 事件 + `PoseStack` |
| 1.20.1 | ✅ | ✅ | ✅ | C：int 事件 + `GuiGraphics` |
| 1.21.1 | ✅ | ✅ | ✅ | C：int 事件 + `GuiGraphics` |
| 1.21.11 | ✅ | ✅（1.21.9+ 存在） | ✅ | B：`KeyEvent` record + `GuiGraphics` |

- **Forge 只出 ≤1.20.1**（1.20.1 是 Forge 最后一代；之后由 NeoForge 接手）；
- **NeoForge 只出 ≥1.20.1**（1.20.1 为 `net.neoforged:forge` 47.x fork）；
- **Fabric 全覆盖**本分支所有版本。

构建采用 **每「加载器 × MC 版本」独立子项目**（各自 refmap、各自 jar），共享：
- `common/`：纯 Java 协议层（`dbus/`、`fcitx/`、`ImeLog`、`Keysyms`、与 MC 无关的 `FcitxCore` 状态机）；
- `common-119/`：Tier C 的 MC 适配层（mixin + `FcitxIntegration` 面板/目标适配，1.19.4 与 1.20+ 仅渲染差异）；
- `common-1219/`：Tier B 的 MC 适配层（KeyEvent record 版）。

## 2. 关键 API 差异（实现依据）

| 项 | Tier C（1.19.4–1.21.8） | Tier B（1.21.9–1.21.11） |
| --- | --- | --- |
| 键盘入口 | `KeyboardHandler.keyPress(long,int,int,int,int)` / `charTyped(long,int,int)` | `keyPress(long,int,KeyEvent)` / `charTyped(long,CharacterEvent)` |
| 控件按键 | `EditBox.keyPressed(int,int,int)` / `charTyped(char,int)` | `keyPressed(KeyEvent)` / `charTyped(CharacterEvent)` |
| 渲染入口 | `Screen.render(GuiGraphics,int,int,float)`（1.20+）/ `render(PoseStack,...)`（1.19.4） | `Screen.renderWithTooltip(GuiGraphics,int,int,float)` |
| 面板绘制 | `GuiGraphics.fill/drawString`（1.20+）；1.19.4 `GuiGraphics` 不存在，用 `GuiGraphics`→`PoseStack`+`Gui.fill` | `GuiGraphics.fill/drawString` |
| 告示牌 | `AbstractSignEditScreen`：`signField/messages/line/sign` 同 26.x | 同 26.x |
| 多行框 | `MultiLineEditBox` + `MultilineTextField`（1.19.4+） | 同 26.x |
| 映射/refmap | Fabric=intermediary；Forge/NeoForge=各自工具链 refmap | 同 |

## 3. 实施步骤（每步独立 commit）

1. **docs: Tier B+C 计划**（本文件）。
2. **refactor: 拆出协议层 `common/`**
   - `dbus/`、`fcitx/`、`ImeLog`、`Keysyms` 迁入 `common`，去除对 MC 类的依赖；
   - 把 `FcitxIntegration` 拆为：`ImeCore`（纯 Java：enabled/composing/toggle/焦点上下文/状态提示计时，回调式接口 `TextTarget`）+ 每世代 `FcitxIntegration` 薄适配。
3. **build: 多版本构建骨架**
   - 根 `settings.gradle`/`gradle.properties` 定义版本矩阵（`mc_versions=1.19.4,1.20.1,1.21.1,1.21.11` 及各加载器可用性）；
   - `build-logic` 增加 `fabric-version` / `forge-version` / `neoforge-version` 约定插件，按属性注入对应 MC/Loom/ModDev/ForgeGradle 版本；
   - 生成 `fabric-1.19.4`、`fabric-1.20.1`、`fabric-1.21.1`、`fabric-1.21.11`、`forge-1.19.4`、`forge-1.20.1`、`forge-1.21.11`、`neoforge-1.20.1`、`neoforge-1.21.1`、`neoforge-1.21.11` 子项目；
   - 校验点：`./gradlew help` 与至少一个版本 `compileJava` 通过。
4. **feat: Tier C 适配层（common-119）**
   - int 事件 mixin（`KeyboardHandlerMixin`、`EditBoxMixin`、`MultiLineEditBoxMixin`、`SignEditScreenMixin`）；
   - `ScreenRenderMixin` 注入 `render`（1.20+ `GuiGraphics`；1.19.4 `PoseStack` 变体经 source set 或编译开关区分）；
   - `FcitxIntegration` 的 int 事件包装（构造 `KeyEvent` 等价物给 `ImeCore`）；
   - 校验点：`fabric-1.20.1`、`forge-1.20.1`、`neoforge-1.20.1`、`fabric-1.21.1`、`neoforge-1.21.1`、`fabric-1.19.4`、`forge-1.19.4` 编译通过。
5. **feat: Tier B 适配层（common-1219）**
   - 复用 26.x 的 KeyEvent 版 mixin，渲染改 `GuiGraphics`/`renderWithTooltip`；
   - `fabric-1.21.11`、`neoforge-1.21.11`、`forge-1.21.11` 编译通过。
6. **build: 产物与 CI**
   - 每版本产物命名 `linux-ime-fcitx-mc<ver>-<loader>-<version>.jar`；
   - `deploy` 任务按版本复制到 `/mnt/media/game/mc/main/.minecraft_dev/versions/<ver>-<Loader>/mods`（仅存在的实例）；
   - `.github/workflows/gradle.yml` 触发分支加 `1.19.4-1.21.11`，构建矩阵上传各 jar。
7. **test: 用测试客户端验证**（`/mnt/media/game/mc/main/.minecraft_dev/versions`）
   - 1.19.4-Forge、1.20.1-{Fabric,Forge,NeoForge}、1.21.1-{Fabric,NeoForge} 部署并检查日志 `fcitx integration ready=true`。

## 4. 风险

| 风险 | 对策 |
| --- | --- |
| ForgeGradle/ModDev 下载量大、代理慢 | 先只跑编译与 `build`，避免 `runClient`；下载失败即向用户报告 |
| 1.19.4 `PoseStack` 与 1.20+ `GuiGraphics` 差异 | 面板绘制抽成 `PanelRenderer` 接口，1.19.4 单独实现 |
| Mixin 映射（refmap） | 每子项目各自生成 refmap，`defaultRequire=1` 快速暴露不匹配 |
| 1.21.11 Forge 支持状况 | 若 Forge 1.21.11 构建工具不可用，则 Forge 覆盖到 1.21.1/1.20.1 为止并记录 |
