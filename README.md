# linux-ime-fcitx

让 Linux 上的 Minecraft 文本框支持 **fcitx5** 输入法（中文 / 日文 / 韩文）。

本模组通过 fcitx5 的 D-Bus portal（`org.freedesktop.portal.Fcitx`）连接输入法，
并把预编辑与候选词**全部交给客户端自绘**——fcitx5 自身不再弹出候选窗，
从根本上避免了 Wayland 下 fcitx 窗口位置错乱、以及它遮挡游戏 UI 的问题。

## 分支说明

| 分支 | Minecraft 版本 | 加载器 | 状态 |
|---|---|---|---|
| [`26.1.2-26.2`](../26.1.2-26.2) | 26.1.2 – 26.2 | Fabric · NeoForge | 可用 |
| [`1.19.4-1.21.11`](../1.19.4-1.21.11) | 1.19.4 – 1.21.11 | Fabric · Forge(1.19.4) · NeoForge(1.20.1+) | 测试中 |

详见 [BRANCHES.md](BRANCHES.md)。

## 环境要求

- **fcitx5** 已运行并启用 D-Bus portal
- Fabric 用户还需安装对应版本的 **Fabric API**

## 功能

- **客户端自绘候选框**：候选词与预编辑由模组绘制，fcitx5 不弹出原生窗口
- **动态定位**：候选框跟随光标，靠近屏幕边缘时自动翻转并做屏幕内约束
- **多输入控件**：单行文本框、多行文本框、告示牌均已适配
- **Esc 行为**：有未完成组词时先清空预编辑，再按一次才关闭界面
- **输入法提示**：按右 Shift 切换时显示当前状态（引擎名称或「等待输入框」）

## 致谢

基于 [aningQwQ/linux-ime-fcitx](https://github.com/aningQwQ/linux-ime-fcitx) 开发。

## 许可证

[GPL-3.0-only](LICENSE)
