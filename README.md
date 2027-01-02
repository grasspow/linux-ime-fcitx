# linux-ime-fcitx

让 Linux 上的 Minecraft（Fabric **或** NeoForge）文本框支持 **fcitx5** 输入法（中文 / 日文 / 韩文）。

本模组通过 fcitx5 的 D-Bus portal（`org.freedesktop.portal.Fcitx`）连接输入法，
并把预编辑与候选词**全部交给客户端自绘**——fcitx5 自身不再弹出候选窗，
从根本上避免了 Wayland 下 fcitx 窗口位置错乱、以及它遮挡游戏内 UI 的问题。

## 环境要求

| 项目          | 版本                                           |
| ------------- | ---------------------------------------------- |
| Minecraft     | 26.1.2 – 26.2（26.3+ 因 SDL3 原生 IME 不适配） |
| Fabric Loader | >= 0.15.0                                      |
| NeoForge      | >= 26.1.2.76                                   |
| Java          | >= 25                                          |
| fcitx5        | 已运行，并启用 D-Bus portal                    |

> 该 Minecraft/Fabric 组合使用 **official（Mojang 官方）命名空间**运行，
> 因此本模组无需 intermediary 重映射，单个 jar 同时适配 Fabric 与 NeoForge。

## 安装与使用

1. 安装与 Minecraft 版本匹配的 Fabric Loader 或 NeoForge。使用 Fabric 时还需安装 Fabric API。
2. 把 `linux-ime-fcitx-mc26.1.2-26.2-<version>.jar` 放进游戏实例的 `mods` 目录。
3. 启动游戏，打开聊天框或告示牌编辑界面，按 **右 Shift** 开启输入法，再按一次关闭。可在游戏的按键设置中更改快捷键。

切换时，游戏会短暂显示输入法状态。若提示 `keyboard-us`，说明 Fcitx 当前使用美式键盘布局。请在 Fcitx 中切换到包含目标输入法的分组，并选中对应的输入法（如 Rime）。

## 功能

- **客户端自绘候选框**：候选词与预编辑完全由模组绘制，fcitx5 不画窗。
- **动态定位**：候选框跟随光标；靠近屏幕底部时自动翻到输入框上方，并做屏幕内约束，
  命令输入框等底部场景不会再看不到。
- **输入法提示**：显示 fcitx 的 aux 文本（如切换输入法时的「拼音 / en」）。
- **Esc 行为**：输入未完成时按一次 Esc 清空组词与自绘 UI，再按一次才关闭界面。
- **多输入控件支持**：单行文本框、多行文本框（服务端对话框）、告示牌均已适配。

## 从源码构建

工程为多加载器 Gradle 工程（common / fabric / neoforge / universal 四子项目）：

```bash
# 构建，产物在 build/libs/
./gradlew build

# 构建并复制到两个测试客户端的 mods 目录
./gradlew deploy

# 只复制到指定目录（单加载器 / 自定义路径）
./gradlew deploy -PversionsDir=/path/to/.minecraft/versions
```

`deploy` 默认复制到 `/mnt/media/game/mc/main/.minecraft_dev/versions/{26.1.2,26.2}-{Fabric,NeoForge}/mods`，
可用 `-PversionsDir=` 覆盖版本根目录。

## 项目结构

```
build-logic/                  Gradle 约定插件（multiloader-common / multiloader-loader）
common/src/main/java/linuxime/
  FcitxIntegration.java       输入法集成与候选框渲染
  fcitx/FcitxClient.java      fcitx5 D-Bus 客户端
  dbus/                       自实现的 D-Bus 协议栈
  mixin/                      EditBox / Screen / Sign 注入
common/src/main/resources/
  linux-ime-fcitx.mixins.json Mixin 配置（common，两个加载器共用）
fabric/src/main/java/linuxime/fabric/
  LinuxImeFabricClient.java   Fabric 客户端入口
fabric/src/main/resources/
  fabric.mod.json
neoforge/src/main/java/linuxime/neoforge/
  LinuxImeNeoForgeClient.java NeoForge 客户端入口
neoforge/src/main/resources/
  META-INF/neoforge.mods.toml
universal/build.gradle        合并 jar + verifyUniversalJar
```

## 致谢

本分支基于 [aningQwQ/linux-ime-fcitx](https://github.com/aningQwQ/linux-ime-fcitx) 开发。
在此基础上，`26.1.2-26.2` 分支扩展了 NeoForge 支持，新增了可自定义的输入法切换键和状态提示。

## 许可证

[GPL-3.0-only](LICENSE)
