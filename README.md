# linux-ime-fcitx

让 Linux 上的 Minecraft 文本框支持 **fcitx5** 输入法（中文 / 日文 / 韩文）。

本模组通过 fcitx5 的 D-Bus portal（`org.freedesktop.portal.Fcitx`）连接输入法，
并把预编辑与候选词**全部交给客户端自绘**——fcitx5 自身不再弹出候选窗，
从根本上避免了 Wayland 下 fcitx 窗口位置错乱、以及它遮挡游戏内 UI 的问题。

## 支持版本

| Minecraft     | 加载器                          |
| ------------- | ------------------------------- |
| 1.19.4        | Fabric · Forge                  |
| 1.20 – 1.20.1 | Fabric · NeoForge               |
| 1.20.2 – 1.21.11 | Fabric · NeoForge            |

> **Forge 仅支持 1.19.4 及以下**；1.20.1 起改用 NeoForge。

## 环境要求

- **fcitx5** 已运行，并启用 D-Bus portal（`org.freedesktop.portal.Fcitx`）
- **Java 17**（1.19.4 – 1.20.4）或 **Java 21**（1.20.5 及以上）
- Fabric 用户还需安装对应版本的 **Fabric API**

## 安装

1. 安装与 Minecraft 版本匹配的 Fabric Loader 或 NeoForge（或 Forge，仅 1.19.4）。
2. 从 [Releases](../../releases) 下载对应版本的 jar，放进游戏实例的 `mods/` 目录。
   - 文件命名格式：`linux-ime-fcitx-mc<版本>-<加载器>-<模组版本>.jar`
3. 启动游戏。

## 使用

打开聊天框、命令框、书本或告示牌编辑界面，按 **右 Shift** 开启输入法，再按一次关闭。
快捷键可在游戏的「按键设置」中更改。

切换时屏幕中央会短暂显示状态提示。若提示 `keyboard-us`，说明 fcitx 当前使用美式键盘布局，
请在 fcitx 设置中切换到含有目标输入法的分组。

## 功能

- **客户端自绘候选框**：候选词与预编辑由模组绘制，fcitx5 不弹出原生窗口。
- **动态定位**：候选框跟随光标，靠近屏幕边缘时自动翻转并做屏幕内约束。
- **多输入控件支持**：单行文本框、多行文本框、告示牌均已适配。
- **Esc 行为**：有未完成组词时按 Esc 先清空预编辑，再按一次才关闭界面。
- **输入法提示**：按右 Shift 切换时显示当前输入法状态（引擎名称或「等待输入框」）。

## 从源码构建

工程为多加载器 Gradle 工程，每个 Minecraft 版本单独出 jar：

```bash
# 构建当前默认版本（默认 1.21.1）并校验
./gradlew verifyJars

# 构建指定 MC 版本
./gradlew verifyJars -Pmc=1.20.1

# 构建并复制到测试客户端 mods 目录
./gradlew deploy -Pmc=1.21.1

# 自定义部署目录
./gradlew deploy -Pmc=1.21.1 -PversionsDir=/path/to/.minecraft/versions
```

产物位于各子项目的 `build/libs/` 目录。

## 项目结构

```
common/src/main/java/linuxime/
  FcitxIntegration.java   Minecraft 侧集成（Mixin 注入点、target 解析）
  ImeCore.java            输入法状态机与候选框渲染逻辑
  GamePanel.java          渲染抽象接口（版本无关）
  fcitx/                  fcitx5 D-Bus 客户端
  dbus/                   自实现的 D-Bus 协议栈
  mixin/                  EditBox / Screen / Sign / HUD 注入
common/src/graphics/java/ PanelRenderer（1.20–1.21.5，GuiGraphics）
common/src/pose/java/     PanelRenderer（1.19.4，PoseStack）
common/src/stratum/java/  PanelRenderer（1.21.6+，GuiRenderState stratum）
common/src/templates/     HudMixin / ScreenRenderMixin 模板（版本变量展开）
fabric/                   Fabric 加载器入口
forge/                    Forge 加载器入口（1.19.4 及以下）
neoforge/                 NeoForge 加载器入口
```

## 致谢

本项目基于 [aningQwQ/linux-ime-fcitx](https://github.com/aningQwQ/linux-ime-fcitx) 开发，
在原项目基础上增加了 NeoForge 支持、多版本兼容、客户端自绘候选框等功能。

## 许可证

[GPL-3.0-only](LICENSE)
