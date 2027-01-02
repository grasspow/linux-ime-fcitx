# linux-ime-fcitx — 1.19.4-1.21.11

让 Linux 上的 Minecraft（1.19.4 – 1.21.11）文本框支持 **fcitx5** 输入法。

完整文档见 [`docs` 分支 → BRANCHES.md](../../tree/docs/BRANCHES.md)。

## 快速开始

1. 安装对应版本的 Fabric Loader / NeoForge / Forge（1.19.4），Fabric 还需 Fabric API。
2. 从 Releases 下载 `linux-ime-fcitx-mc<版本>-<加载器>-<模组版本>.jar` 放入 `mods/`。
3. 启动游戏，按 **右 Shift** 开关输入法。

## 支持范围

| Minecraft | 加载器 |
|---|---|
| 1.19.4 | Fabric · Forge |
| 1.20 – 1.20.1 | Fabric · NeoForge |
| 1.20.2 – 1.21.11 | Fabric · NeoForge |

## 构建

```bash
./gradlew verifyJars -Pmc=1.21.1   # 构建并校验指定版本
./gradlew deploy -Pmc=1.21.1        # 部署到测试客户端
```

## 致谢

基于 [aningQwQ/linux-ime-fcitx](https://github.com/aningQwQ/linux-ime-fcitx) 开发。

## 许可证

[GPL-3.0-only](LICENSE)
