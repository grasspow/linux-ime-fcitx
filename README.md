# linux-ime-fcitx — 26.1.2-26.2

让 Linux 上的 Minecraft（26.1.2 – 26.2）文本框支持 **fcitx5** 输入法。

完整文档见 [`docs` 分支 → BRANCHES.md](../../tree/docs/BRANCHES.md)。

## 快速开始

1. 安装 Fabric Loader（>= 0.15.0）或 NeoForge（>= 26.1.2.76），Fabric 还需 Fabric API。
2. 把 `linux-ime-fcitx-mc26.1.2-26.2-<version>.jar` 放入 `mods/`。
3. 启动游戏，按 **右 Shift** 开关输入法。

## 构建

```bash
./gradlew build    # 产物在 build/libs/
./gradlew deploy   # 部署到测试客户端
```

## 致谢

基于 [aningQwQ/linux-ime-fcitx](https://github.com/aningQwQ/linux-ime-fcitx) 开发。

## 许可证

[GPL-3.0-only](LICENSE)
