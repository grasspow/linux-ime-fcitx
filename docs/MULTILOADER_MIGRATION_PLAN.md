# linux-ime-fcitx 多加载器迁移计划（Fabric + NeoForge，MC 26.2）

> 目标：把当前仅支持 Fabric 的客户端模组迁移为 **单 jar 同时支持 Fabric 与 NeoForge** 的多加载器工程，
> 保持 MC 26.2、Java 25、官方命名空间与现有功能（fcitx5 D-Bus 输入、自绘候选面板、告示牌与多行输入）不变。
> 测试客户端位于 `/mnt/media/game/mc/main/.minecraft_dev/versions`，26.2-Fabric 与 26.2-NeoForge 均已有 `start.sh`。

## 1. 调研结论

### 1.1 目标运行环境

| 项 | Fabric 客户端 | NeoForge 客户端 |
| --- | --- | --- |
| 目录 | `versions/26.2-Fabric` | `versions/26.2-NeoForge` |
| 启动器 | Fabric Loader `0.19.5`（Knot） | FML `11.0.16`，NeoForge `26.2.0.88`，NeoForm `2` |
| Mixin 运行时 | sponge-mixin `0.17.4+mixin.0.8.7` | sponge-mixin `0.17.3+mixin.0.8.7` |
| Java | zulu-25 | zulu-25 |
| 启动脚本 | `start.sh`（含 fcitx 环境变量与代理） | `start.sh`（同上，`INST_NEOFORGE=1`） |

两个客户端都以 **official（Mojang）命名空间** 运行 26.2 客户端 jar，因此：

- 现有 Mixin 无需 remap/refmap；
- `linuxime` 公共代码可以原样在两个加载器下编译运行；
- Fabric 与 NeoForge 都自带 sponge-mixin，公共模块只需 `compileOnly net.fabricmc:sponge-mixin:0.17.3+mixin.0.8.7`。

### 1.2 Mixin 目标在 26.2 客户端 jar 中的核对结果（javap）

| 目标 | 签名 | 结论 |
| --- | --- | --- |
| `KeyboardHandler.keyPress` | `private void keyPress(long, int, KeyEvent)` | 与现注入一致 |
| `KeyboardHandler.charTyped` | `private void charTyped(long, CharacterEvent)` | 一致 |
| `EditBox.keyPressed / charTyped / insertText / getCursorPosition / getValue` | 存在 | 一致 |
| `MultiLineEditBox.keyPressed / charTyped`、字段 `textField` | 存在 | 一致 |
| `MultilineTextField.value/cursor/insertText` | 存在 | 一致 |
| `AbstractSignEditScreen` 字段 `messages/line/signField/sign`、方法 `getSignYOffset` | 存在 | 一致（`getTextLineHeight` 需在告示牌 mixin 编译时复核，必要时改用固定行高） |
| `Screen.extractRenderStateWithTooltipAndSubtitles(GuiGraphicsExtractor,int,int,float)` | public final | 一致 |
| `GuiGraphicsExtractor.fill/text` | 存在 | 一致 |

### 1.3 参考工程

本机 `/home/grasspow/develop/UniversalClick` 是同 MC 26.x 世代的 **单 jar 双加载器** 工程：

- 结构：`common` + `fabric` + `neoforge` + `universal` 四模块，`build-logic` 复合构建提供 `multiloader-common` / `multiloader-loader` 约定插件；
- `common` 通过 `net.neoforged.moddev` 的 `neoFormVersion` 获得 MC 编译类路径，Mixin 用 `compileOnly` sponge-mixin；
- `fabric`/`neoforge` 各自持加载器入口类，最终 `universalJar` 把 common 代码、两份 manifest、两套入口类合成一个 jar；
- 其产物 `universal_click-mc26.x-1-dev.jar` 目前就运行在 `26.2-NeoForge` 客户端里，证明 **NeoForge 26.2 + 公共 Mixin + 双 manifest 单 jar** 方案已在本机验证可行；
- `fabric.mod.json` / `neoforge.mods.toml` / mixin json 通过 `processResources` 的属性展开生成，避免手写版本号。

结论：迁移采用与 UniversalClick 相同的四模块 + build-logic 结构，而不是维护两个源码树或发布两个 jar。

### 1.4 加载器差异点（唯一需要适配的代码）

现有 `LinuxImeMod` 是 Fabric 专属入口：

1. `ClientModInitializer.onInitializeClient()`；
2. `ClientTickEvents.END_CLIENT_TICK` 每 tick 调 `FcitxIntegration.onTick()`。

NeoForge 侧需要等价入口：

- `@Mod(value = MOD_ID, dist = Dist.CLIENT)` 构造器；
- `NeoForge.EVENT_BUS` 上 `@SubscribeEvent ClientTickEvent.Pre`（或 Post）调用同一个 `FcitxIntegration.onTick()`；
- 其余全部逻辑（D-Bus 栈、fcitx 客户端、Mixin、渲染）与加载器无关，放入 common。

## 2. 目标工程结构

```text
linux-ime-fcitx/
  build.gradle               # 插件别名（loom + moddev，apply false）
  settings.gradle            # includeBuild build-logic; include common/fabric/neoforge/universal
  gradle.properties          # 统一版本属性（MC/loader/neoforge/neoform/版本号）
  build-logic/               # multiloader-common / multiloader-loader 约定插件
  common/
    src/main/java/linuxime/          # FcitxIntegration, fcitx/, dbus/, mixin/, Keysyms, ImeLog
    src/main/resources/
      linux-ime-fcitx.mixins.json    # 原 client mixins 配置，改为 ${mod_id} 展开属性
  fabric/
    src/main/java/linuxime/fabric/LinuxImeFabricClient.java
    src/main/resources/fabric.mod.json
  neoforge/
    src/main/java/linuxime/neoforge/LinuxImeNeoForgeClient.java
    src/main/resources/META-INF/neoforge.mods.toml
  universal/build.gradle     # universalJar 合并 + verifyUniversalJar 校验
```

发布物：`build/libs/linux-ime-fcitx-mc26.x-<version>.jar`（单 jar 双加载器）。

## 3. 实施步骤（每步独立 commit）

1. **docs: 迁移计划**（本文件）
2. **build: 多加载器骨架**
   - 新增 `build-logic`（multiloader-common/multiloader-loader，属性展开含 `mod_id/version/minecraft_version/…`）；
   - 根 `build.gradle` / `settings.gradle` / `gradle.properties` 重写：
     - `minecraft_version=26.2`，`fabric_loader_version=0.19.3+`，`fabric_version=0.161.0+26.2`；
     - `neoforge_version=26.2.0.88`，`neoforge_loader_version_range=[4,)`；
     - `neo_form_version` 以能从 NeoForm maven 解析到的 26.2 版本为准（先尝试 `26.2-1`，构建解析失败再查元数据调整）；
     - Gradle wrapper 沿用现有 9.5.1（若 moddev 2.0.141 需要 9.6 再升级 wrapper）；
   - 校验点：`./gradlew help` 成功。
3. **refactor: 公共代码迁入 common**
   - `git mv src/main/java/linuxime/* common/src/main/java/linuxime/`（排除 `LinuxImeMod.java`）；
   - mixin 配置迁至 common 资源，占位符化（`compatibilityLevel` 保持 JAVA_25，`defaultRequire=1` 保持快速失败）；
   - Fabric 入口类新建于 fabric 子项目（原 `LinuxImeMod` 逻辑等价迁移）；
   - NeoForge 入口类新建于 neoforge 子项目；
   - 两份 manifest 模板就位（`fabric.mod.json` depends minecraft 26.x 范围；`neoforge.mods.toml` 含 `[[mixins]]` 与 CLIENT 侧依赖声明）；
   - 校验点：`./gradlew :fabric:compileJava :neoforge:compileJava :common:compileJava` 通过；Mixin 目标方法名与 26.2 jar 核对表一致。
4. **build: universal jar 与校验**
   - `universal` 模块实现 `universalJar`（common 全量 + 两加载器入口类与 manifest；`DuplicatesStrategy.FAIL`）与 `verifyUniversalJar`（必备条目恰一份、禁 `pack.mcmeta`/重复条目）；
   - 根项目 `deploy` 任务改为把 universal jar 复制到 `26.2-Fabric/mods` 与 `26.2-NeoForge/mods`（支持 `-PmodsDir=` 覆盖为单目录）；
   - 更新 README（结构、构建、部署说明、环境要求补 NeoForge）；
   - 校验点：`./gradlew build` 产出单个 universal jar 且 verify 通过。
5. **chore: 清理旧单加载器残留**
   - 删除旧 `src/`、旧 `build.gradle` 任务、`summary.txt` 保留（历史反编译记录）或移入 docs，视 diff 大小决定；
   - 校验点：仓库内无指向旧路径的引用（grep 校验）。

## 4. 风险与对策

| 风险 | 对策 |
| --- | --- |
| NeoForm 26.2 版本号解析失败 | 构建时按 maven 元数据修正 `neo_form_version`；必要时以 `neoforge_version` 的 moddev 解析路径替代 neoForm 直连 |
| 告示牌 mixin 中 `sign.getTextLineHeight()` 在 NeoForge 补丁后的类上不存在 | 编译期由 common 编译暴露；若有差异，改为常量行高并保留 TODO |
| NeoForge 下 Mixin 对 FML 补丁类的注入点偏移 | `defaultRequire=1` 保证失败即崩，测试客户端日志立即可见；必要时把注入目标从 `KeyboardHandler` 改为 loader 均不改名的等价入口 |
| 双 jar 内容冲突 | `universalJar` 的 `DuplicatesStrategy.FAIL` + `verifyUniversalJar` 强校验 |
| Gradle/插件版本组合不兼容 | 先 `help` 再全量 build；wrapper 版本按需升级并单独 commit |

## 5. 验收标准

1. `./gradlew build` 在仓库根一次通过，产物为单个 `linux-ime-fcitx-mc26.x-<version>.jar`；
2. `verifyUniversalJar` 通过：包含且仅包含一份 `fabric.mod.json`、`META-INF/neoforge.mods.toml`、`linux-ime-fcitx.mixins.json`、`linuxime/**` 公共类、`linuxime/fabric/**` 与 `linuxime/neoforge/**` 入口类、LICENSE；
3. `./gradlew deploy` 后：
   - `versions/26.2-Fabric/mods/linux-ime-fcitx-mc26.x-<version>.jar` 存在；
   - `versions/26.2-NeoForge/mods/linux-ime-fcitx-mc26.x-<version>.jar` 存在；
4. 两个客户端各自用其 `start.sh` 启动后日志出现 `fcitx integration ready=true`，聊天/命令/告示牌/服务端对话框中可用 fcitx5 输入中文（人工验收，超出本次自动化范围则至少以日志与 mixin 应用成功为准）。
