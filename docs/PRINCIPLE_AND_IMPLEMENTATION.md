# linux-ime-fcitx 原理与实现整理

> 分析基线：`master` / `v1.3.0`，提交 `00bb367`。
> 说明：源码保留了 CFR 反编译头注释，初始提交也是从 `linux-ime 1.0.0.0` 反编译得到的代码。本文按**当前仓库实现**整理，而不是对旧版二进制行为的推测。

## 1. 一句话概括

这是一个纯客户端的 Fabric 模组：它不依赖 Minecraft 自带的输入法路径，而是让模组自己通过 D-Bus 连接 fcitx5 的 `InputContext`，把键盘事件交给 fcitx5 组词，再把 fcitx5 返回的提交字符串写入 Minecraft 文本框，并由 Minecraft 在游戏内绘制预编辑、候选词和 aux 提示。

核心链路可以概括为：

```text
GLFW 键盘事件
  → Mixin 拦截
  → FcitxIntegration 统一转发
  → FcitxClient.ProcessKeyEvent（D-Bus 同步调用）
  → fcitx5 组词
  → CommitString / UpdateFormattedPreedit / UpdateClientSideUI 信号
  → 后台读线程转成队列与 volatile 状态
  → 客户端 tick 插入最终文本 + Screen 渲染阶段绘制候选面板
```

## 2. 要解决的问题与方案选择

Minecraft 的文本框（`EditBox`、`MultiLineEditBox`、告示牌编辑界面）默认依赖平台输入法集成。Linux 下尤其是 Wayland 环境，fcitx5 自己弹出的候选窗存在两个问题：

1. 候选窗由桌面环境/输入法框架管理，位置相对游戏窗口不稳定，容易脱离光标；
2. 候选窗可能覆盖游戏 UI，或者因为全屏、焦点策略而显示异常。

本项目的选择是**把输入面板的所有权收回到游戏客户端**：

- 只把按键事件通过 D-Bus 交给 fcitx5；
- 不使用 fcitx5 自己绘制的候选窗口；
- 接收 fcitx5 发出的预编辑、aux 文本、候选词和选中项，在 Minecraft 的渲染流程中自绘；
- 只有最终确认的字符串才通过 `insertText` 写入文本框，预编辑不进入游戏文本内容。

这不是“开启 Minecraft 原生 IME”，而是一套**绕过原生 IME UI、直接对接 fcitx5 D-Bus 接口**的实现。项目说明见 [README.md](../README.md)。

## 3. 总体架构

### 3.1 分层

| 层次 | 主要文件 | 职责 |
| --- | --- | --- |
| 模组入口 | [LinuxImeMod.java](../src/main/java/linuxime/LinuxImeMod.java#L19-L27) | Fabric 客户端初始化；注册 tick 回调；记录会话环境变量 |
| 游戏事件适配 | [mixin/](../src/main/java/linuxime/mixin) | 拦截顶层键盘事件、控件键盘事件、字符事件，并在 Screen 渲染末尾绘制候选面板 |
| 输入法编排 | [FcitxIntegration.java](../src/main/java/linuxime/FcitxIntegration.java) | 维护焦点目标、会话状态、提交队列、按键转发、Esc 处理、面板绘制 |
| 输入法客户端 | [FcitxClient.java](../src/main/java/linuxime/fcitx/FcitxClient.java) | 创建 InputContext；调用 fcitx 方法；解析输入法信号并转成回调 |
| D-Bus 协议栈 | [dbus/](../src/main/java/linuxime/dbus) | 自行实现 Unix socket 连接、SASL 认证、消息编解码、方法调用/回复、信号分发 |
| 诊断工具 | [Probe.java](../src/main/java/linuxime/dbus/Probe.java)、[SmokeTest.java](../src/main/java/linuxime/fcitx/SmokeTest.java) | 手动探测服务与做输入法冒烟测试的 `main` 类，不参与正常游戏流程 |

### 3.2 架构图

```mermaid
flowchart LR
    A[GLFW 键盘/字符事件] --> B[KeyboardHandlerMixin<br/>顶层入口]
    B --> C[Screen / EditBox /<br/>MultiLineEditBox / Sign 混合注入]
    C --> D[FcitxIntegration]
    D -->|ProcessKeyEvent| E[FcitxClient]
    E --> F[自实现 D-Bus 栈]
    F --> G[fcitx5 InputContext]
    G -->|CommitString / UpdateFormattedPreedit<br/>UpdateClientSideUI / NotifyFocusOut| H[D-Bus 读线程]
    H --> I[并发队列 / volatile 状态]
    I --> J[END_CLIENT_TICK<br/>插入提交文本]
    J --> C
    I --> K[ScreenRenderMixin<br/>自绘候选面板]
```

关键点是：**输入法协议线程和 Minecraft 主线程之间没有直接操作控件**。D-Bus 读线程只更新队列或 volatile 字段，真正的 `insertText` 在主线程的客户端 tick 里执行，候选面板在主线程的渲染阶段读取状态绘制。

## 4. 启动与 D-Bus 握手

### 4.1 客户端初始化

模组在 Fabric 的客户端入口中：

1. 打印 `XMODIFIERS`、`XDG_SESSION_TYPE`、`WAYLAND_DISPLAY`、`DISPLAY`，用于判断当前会话类型；
2. 调用 `FcitxIntegration.init()` 建立输入法连接；
3. 注册 `ClientTickEvents.END_CLIENT_TICK`，每 tick 处理异步提交。

对应 [LinuxImeMod.java](../src/main/java/linuxime/LinuxImeMod.java#L19-L27)。

`FcitxIntegration.init()` 先在 `FcitxClient` 上安装四类回调，然后连接 D-Bus、创建 InputContext，成功后设置能力位。对应 [FcitxIntegration.java](../src/main/java/linuxime/FcitxIntegration.java#L95-L116)。

如果连接失败，`ready` 保持 `false`，模组不崩溃，只是不再转发输入。

### 4.2 自建 D-Bus 连接

`DBusConnection.connect()` 完成以下步骤：

1. 解析会话总线地址：
   - 优先读取 `DBUS_SESSION_BUS_ADDRESS`，只处理 `unix:path=...` 形式；
   - 否则回退到 `$XDG_RUNTIME_DIR/bus`，再回退到 `/run/user/<uid>/bus`。
2. 通过 Java 的 Unix Domain `SocketChannel` 连接总线。
3. 用 SASL `EXTERNAL` 认证：发送初始 NUL、`AUTH EXTERNAL <十六进制 UID>`，等待 `OK`，再发送 `BEGIN`。
4. 启动名为 `linux-ime-dbus-reader` 的守护读线程。
5. 调用 `org.freedesktop.DBus.Hello`，取得本连接的 unique name。

对应 [DBusConnection.java](../src/main/java/linuxime/dbus/DBusConnection.java#L38-L122)。

这是“最小可用 D-Bus 会话总线客户端”，而不是完整的 libdbus 等价物。认证、消息头、消息体、方法调用和信号分发都由项目本身实现。

### 4.3 创建输入上下文

`FcitxClient` 使用 fcitx5 的 portal 风格服务：

- 目的地：`org.freedesktop.portal.Fcitx`
- 对象路径：`/org/freedesktop/portal/inputmethod`
- 接口：`org.fcitx.Fcitx.InputMethod1`
- 方法：`CreateInputContext`
- 参数签名：`a(ss)`，传入 `{program: minecraft, name: Minecraft}`

返回值是一个 InputContext 对象路径，后续所有输入法操作都针对这个路径，接口为 `org.fcitx.Fcitx.InputContext1`。对应 [FcitxClient.java](../src/main/java/linuxime/fcitx/FcitxClient.java#L16-L66)。

### 4.4 能力协商

初始化时调用 `SetCapability(549772591154L)`。该值等于 `0x8001000032`，按 fcitx5 的能力位定义拆开是：

| 位 | 名称 | 含义 |
| --- | --- | --- |
| 1 | `Preedit` | 客户端接收预编辑 |
| 4 | `FormattedPreedit` | 客户端接收带格式属性的预编辑 |
| 5 | `ClientUnfocusCommit` | 失焦场景下允许客户端提交 |
| 24 | `RelativeRect` | 光标矩形使用相对坐标语义 |
| 39 | `ClientSideInputPanel` | 由客户端绘制输入面板 |

五项相加正好是 `2 + 16 + 32 + 16777216 + 549755813888 = 549772591154`。能力位定义可参考 fcitx5 的 [capabilityflags.h](https://github.com/fcitx/fcitx5/blob/master/src/lib/fcitx-utils/capabilityflags.h)，方法签名可参考 [InputContext 接口定义](https://docs.rs/fcitx5-dbus/latest/src/fcitx5_dbus/input_context.rs.html)。

这里最关键的是 `ClientSideInputPanel`：它告诉 fcitx5“面板由客户端画”，fcitx5 不再自己弹候选窗，而是通过 `UpdateClientSideUI` 把面板内容交给客户端。注意代码**没有**设置 bit 0 的 `ClientSideUI`，而是使用了较新的“客户端输入面板”能力。

`SetCapability` 在初始化和 `focusIn()` 中都会发送；`SetSupportedCapability` 在 API 中已封装但当前未使用。

### 4.5 信号驱动

D-Bus 读线程收到信号后，`FcitxClient.dispatch` 只处理路径等于当前 IC、接口等于 `org.fcitx.Fcitx.InputContext1` 的消息：

| 信号 | 处理 |
| --- | --- |
| `CommitString` | 取出字符串，进入 `FcitxIntegration` 的提交队列 |
| `UpdateFormattedPreedit` | 将 `a(si)` 分段文本拼成字符串，记录光标位置，更新预编辑预览 |
| `UpdateClientSideUI` | 解析预编辑、上下 aux 文本、候选词标签/文本、当前选中索引 |
| `NotifyFocusOut` | 清除组词状态和预编辑预览 |

对应 [FcitxClient.java](../src/main/java/linuxime/fcitx/FcitxClient.java#L68-L104)。

`UpdateClientSideUI` 的完整 D-Bus 参数比当前解析的更多。fcitx5 定义包含：

```text
preedit_strs, preedit_cursor, aux_up_strs, aux_down_strs,
candidates, cursor_idx, layout_hint, has_prev, has_next
```

当前代码读取前 6 项，忽略 `layout_hint`、`has_prev`、`has_next`。因此候选面板目前只显示候选，不显示“上一页/下一页”指示，也不处理鼠标点击选择。

## 5. 从按键到文本提交

### 5.1 按键转发入口

按键转发的入口有两层，优先级如下：

1. **顶层入口**：[KeyboardHandlerMixin.keyPress](../src/main/java/linuxime/mixin/KeyboardHandlerMixin.java#L25-L37) 在 `HEAD` 注入。对于按下事件，先检查 IME 的 Esc 逻辑；然后通过当前 Screen 查找焦点文本控件，直接转发给输入法。如果输入法返回“已处理”，取消整个按键事件。
2. **控件级回退**：[EditBoxMixin](../src/main/java/linuxime/mixin/EditBoxMixin.java#L26-L39)、[MultiLineEditBoxMixin](../src/main/java/linuxime/mixin/MultiLineEditBoxMixin.java#L17-L29)、[SignEditScreenMixin](../src/main/java/linuxime/mixin/SignEditScreenMixin.java#L48-L60) 在各自 `keyPressed` 的 `HEAD` 注入，作为目标 Screen 不把事件转给文本框时的补充。

这一设计来自 1.2.0 → 1.3.0 的演进：某些自定义服务端界面不会把按键转发给 `EditBox.keyPressed`，只在顶层事件链上兜底才能覆盖它们。与此同时，普通 `EditBox` 的原有注入仍保留，用于兼容直接到达控件的路径。

### 5.2 按键如何变成 fcitx 事件

`FcitxIntegration.onKeyPressed(TextTarget, KeyEvent)` 中：

1. `ready` 为假或按键是 Esc 时直接返回；
2. GLFW key 经过 `Keysyms.keysym()` 转成 X11 keysym；
3. 通过 `Keysyms.xState()` 把 GLFW 修饰键映射为 fcitx 的 key state；
4. `activate(target)` 处理焦点切换，必要时发送 `FocusIn` 和 `SetCursorRect`；
5. 同步调用 `ProcessKeyEvent(keyval, scancode, state, release=false, time)`；
6. 返回值若为 `true`，表示 fcitx 消费了这个按键，同时设置 `swallowChar`。

对应 [Keysyms.java](../src/main/java/linuxime/Keysyms.java#L17-L92) 和 [FcitxIntegration.java](../src/main/java/linuxime/FcitxIntegration.java#L144-L161)。

`swallowChar` 的存在是因为 GLFW/Minecraft 的输入链通常先发 key 事件，再发 char 事件。如果 fcitx 已经消费了某个按键，随后平台仍可能产生一个原始字符事件，导致游戏文本框里同时出现“原始拉丁字符”和“输入法提交结果”。因此当 `swallowChar` 为真时，下一次 `charTyped` 会被吞掉；顶层 [KeyboardHandlerMixin.charTyped](../src/main/java/linuxime/mixin/KeyboardHandlerMixin.java#L39-L44) 和控件级 `charTyped` 都做了同样的检查。

### 5.3 异步提交与 tick 落文本

读线程收到 `CommitString` 后不会直接修改 `EditBox`，而是：

```text
onCommit(s) → COMMITS.add(s)
END_CLIENT_TICK → FcitxIntegration.onTick()
              → COMMITS.poll()
              → active.insert(s)
```

对应 [FcitxIntegration.java](../src/main/java/linuxime/FcitxIntegration.java#L273-L292)。

`active` 是当前 `TextTarget`，它封装了“文本是什么、光标在哪、如何插入、几何位置在哪里”。`insert` 对 `EditBox` 调用 `EditBox.insertText`，对多行文本框调用 `MultilineTextField.insertText`，对告示牌调用 `TextFieldHelper.insertText`。

这种做法的意义是：D-Bus 读线程不直接触碰 Minecraft 的 GUI 对象，避免跨线程改状态；所有真正写入文本框的动作都发生在客户端 tick 线程。

### 5.4 Esc 的两段式行为

Esc 处理经过 1.1.1 的调整后，放在顶层 `KeyboardHandler.keyPress`，而不是 `Screen.keyPressed`。原因是很多界面会覆写 `Screen.keyPressed`，在 Screen 层注入不一定能截到 Esc。

行为如下：

- 当存在输入法 UI 状态（正在组词，或预编辑/候选/aux 非空）时：
  1. 把 Esc 转发给 fcitx；
  2. 立刻清空组词标志、预编辑和自绘 UI；
  3. 消费这次按键。
- 此时界面的正常关闭逻辑收不到 Esc；用户再按一次 Esc，由于 UI 已被清空，`onScreenEsc` 返回 `false`，这次 Esc 才交给界面关闭界面。

对应 [FcitxIntegration.onScreenEsc](../src/main/java/linuxime/FcitxIntegration.java#L122-L142)。

这也是 README 中“输入未完成时按一次 Esc 清空组词与自绘 UI，再按一次才关闭界面”的实现来源。早期版本曾在 `Screen` 层拦截，且一次 Esc 的清理与关闭边界不够清晰，后来改成顶层拦截并移除了 `ScreenKeyMixin`。

### 5.5 焦点目标的发现

`FcitxIntegration.focusedTarget()` 从当前 `Screen` 开始，递归查找处于 focused 状态的文本控件：

- 先检查节点本身是否是 `EditBox` 或 `MultiLineEditBox`；
- 如果节点是 `ContainerEventHandler`，继续递归检查其子节点；
- 找到 `EditBox` 时用 `editBox(...)` 包装成 `TextTarget`；
- 找到 `MultiLineEditBox` 时通过 `MultiLineEditBoxAccessor` 拿到内部的 `MultilineTextField`，再包装；
- 找不到时打印一次当前界面和焦点控件类型，便于诊断自定义界面。

对应 [FcitxIntegration.java](../src/main/java/linuxime/FcitxIntegration.java#L163-L220)。

告示牌不使用上述全局查找，因为告示牌界面不是由普通 EditBox 组成的，而是 `AbstractSignEditScreen` 自己维护 `TextFieldHelper` 和 `messages[]`。它通过 [SignEditScreenMixin](../src/main/java/linuxime/mixin/SignEditScreenMixin.java#L62-L95) 的控件级注入直接构造 Target。

### 5.6 `TextTarget` 抽象

`TextTarget` 统一了不同输入控件的差异：

| 方法 | 作用 |
| --- | --- |
| `id()` | 判断是否切换了目标控件，用对象身份比较 |
| `value()` / `cursor()` | 计算光标矩形与候选面板锚点 |
| `insert(text)` | 写入提交字符串 |
| `x()` / `y()` / `height()` | 面板定位和 fcitx 光标矩形 |

实现对象：

- `EditBox`：直接读取 `getValue()`、`getCursorPosition()`，插入调用 `insertText`；
- `MultiLineEditBox`：通过 `@Accessor("textField")` 访问内部 `MultilineTextField`，因为文本和光标操作在该字段上；
- `AbstractSignEditScreen`：读取当前行的 `messages[line]`、`signField.getCursorPos()`，插入调用 `signField.insertText`；光标位置以界面中心 `width / 2` 和招牌 Y 偏移估算。

`activate()` 只在 `target.id()` 变化时发送 `FocusIn` 并更新光标矩形。这个 ID 比较避免了每按一个键都重新 `FocusIn`。

## 6. 客户端自绘输入面板

### 6.1 渲染入口

[ScreenRenderMixin](../src/main/java/linuxime/mixin/ScreenRenderMixin.java#L22-L27) 在 `Screen.extractRenderStateWithTooltipAndSubtitles` 的 `TAIL` 注入，调用 `FcitxIntegration.renderCandidate(g)`。

选择 Screen 渲染末尾的原因是：候选面板需要覆盖在界面控件之上，且必须处在 Minecraft 的游戏渲染上下文中，而不是依赖桌面窗口系统。

### 6.2 面板数据

`renderCandidate` 读取 `UiState`，按以下顺序组成行：

1. `auxUp`（上方提示，例如切输入法时显示的“拼音 / en”）；
2. 预编辑预览：
   - 优先使用 `UpdateFormattedPreedit` 得到的 `clientPreedit`；
   - 为空时退回 `UpdateClientSideUI` 提供的预编辑；
3. 每个候选词，格式为“标签 + 空格 + 候选文本”，当前选中项用背景高亮；
4. `auxDown`（下方提示）。

面板的最小宽度是 56，其余按最长行宽计算；行高 12，内边距 3。对应的颜色值使用 Minecraft 风格的 ARGB 整数。

### 6.3 动态定位与屏幕约束

有活动 Target 时：

- 锚点 X：`target.x() + 4 + 字体宽度(光标前文本)`；
- 锚点 Y：默认放在输入框下方 `target.y() + target.height() + 2`；
- 如果下方放不下，翻到输入框上方：`target.y() - h - 2`；
- 之后分别对左右和上下做屏幕内约束，保证面板不会越出界面。

没有活动 Target 时，面板放到屏幕底部水平居中位置。

对应 [FcitxIntegration.java](../src/main/java/linuxime/FcitxIntegration.java#L311-L394)。这套逻辑直接对应 README 中“候选框跟随光标；靠近屏幕底部自动翻到输入框上方；命令输入框等底部场景不会再看不到”的描述。

### 6.4 光标矩形回传

除了自绘面板，模组还会调用 `SetCursorRect(x, y, w, h)` 把光标位置回传给 fcitx。坐标通过 `Minecraft.getWindow().getGuiScale()` 从 GUI 坐标换算为像素尺度，宽度至少为 2 个 GUI 单位，高度等于控件高度。

对应 [FcitxIntegration.updateCursorRect](../src/main/java/linuxime/FcitxIntegration.java#L294-L309)。

这保证了即使 fcitx 不负责画候选窗，它仍然知道输入位置，便于输入法本身的定位或后续功能使用。

## 7. D-Bus 协议栈的实现细节

### 7.1 消息格式

`DBusConnection` 处理的是 D-Bus 文本协议之外的二进制消息：

- 固定 16 字节头：字节序 `'l'`、消息类型、flags、协议版本、body 长度、serial、header fields 数组长度；
- header fields 是 `(yv)` 结构数组，按 8 字节对齐；
- 支持字段：path(1)、interface(2)、member(3)、error name(4)、reply serial(5)、destination(6)、sender(7)、signature(8)；
- body 按签名序列化，消息整体按 8 字节对齐。

消息构建见 [DBusConnection.buildMessage](../src/main/java/linuxime/dbus/DBusConnection.java#L163-L206)。

### 7.2 类型编解码

- [Out.java](../src/main/java/linuxime/dbus/Out.java) 负责写：字节、32/64 位整数、布尔、字符串、对象路径、签名、变体、`a(ss)` 数组；
- [In.java](../src/main/java/linuxime/dbus/In.java) 负责读：支持 `y b n q i u x t d s o g v a`、结构体和字典项；
- [Marshaller.java](../src/main/java/linuxime/dbus/Marshaller.java) 提供对齐和单个完整类型边界解析；
- [Message.java](../src/main/java/linuxime/dbus/Message.java) 保存消息字段并按照 signature 解析顶层参数。

这是专门覆盖 fcitx 所需子集的“小协议栈”，而不是通用 D-Bus 库。它只支持小端字节序，未实现 Unix FD 传递，也省略了完整 D-Bus 生态中的大量可选能力。

### 7.3 方法调用与回复

`DBusConnection.call()` 的流程：

1. 分配递增的 serial；
2. 在 `pending` 表中注册一个阻塞队列；
3. 序列化并写出方法调用；
4. 在队列上最多等待 5 秒；
5. 读线程收到类型为 `METHOD_RETURN` 或 `ERROR` 的回复后，按 `replySerial` 找到队列并投递；
6. 超时后移除 pending 表项并返回 `null`。

对应 [DBusConnection.java](../src/main/java/linuxime/dbus/DBusConnection.java#L131-L152)。这也意味着所有 `ProcessKeyEvent`、`FocusIn`、`SetCursorRect` 调用在当前实现中都是**同步阻塞**的。

### 7.4 读线程分发

读线程循环读取消息：

- 类型 2/3：作为方法回复按 `replySerial` 投递给等待者；
- 类型 4：信号，逐个通知注册的 `signalListeners`；
- 类型 1：外部发来的方法调用，目前统一返回空成功回复（对 `Ping` 也是同样处理）。

对应 [DBusConnection.java](../src/main/java/linuxime/dbus/DBusConnection.java#L230-L309)。

Fcitx 相关的信号由 `FcitxClient.dispatch` 再按 IC 路径和接口过滤，避免把无关信号当成输入法状态。

## 8. 版本演进与实现过程

### 8.1 起点：反编译基线

仓库的第一个提交 `bec2725` 是对 `linux-ime 1.0.0.0` 的 CFR 反编译结果，已经包含：

- `FcitxIntegration`；
- `FcitxClient`；
- 自实现 D-Bus 栈；
- EditBox 和 Screen 注入；
- 候选面板雏形。

因此这个项目的一大部分“实现过程”不是从零写协议，而是**把已有实现恢复成可编译、可构建、可扩展的工程**，再逐步补齐本地化交互和控件覆盖。

### 8.2 修复反编译问题与建立构建

- `ecc2480`：修复反编译产物的语法/类型问题，包括 `DBusConnection.readLoop` 的控制流、`hexUid` 中 `%02x` 的类型、Mixin 中非法的强转，以及 `UpdateClientSideUI` 候选参数位置的解析。
- `14e8aff`：迁移为标准 Fabric Loom 工程，加入 Gradle wrapper、Java 25 配置，并使用 Minecraft 26.2 的 official 命名空间。
- 标签 `working-26.2-fcitx` 标记了早期能工作的 26.2 基线。

对应 [build.gradle](../build.gradle)、[gradle.properties](../gradle.properties) 和 [LinuxImeMod.java](../src/main/java/linuxime/LinuxImeMod.java)。

### 8.3 UI 交互的迭代

| 版本/提交 | 关键变化 |
| --- | --- |
| 约 `b13fb06` → `v1.0.0` | 解析并显示 auxUp/auxDown；候选面板动态定位并在屏幕内约束；Esc 一次清空组词 |
| `dcf209c` → `v1.0.1` | 不再把预编辑传给 Minecraft 原生 `preeditUpdated`，改为自绘；候选面板锚定到预编辑末端 |
| `447156f` → `412ea4e` → `v1.1.0` | 预编辑从输入框内联高亮改为面板中的一行；预览数据来源改为 `UpdateFormattedPreedit` |
| `6f9ca1b` → `v1.1.1` | Esc 拦截从 `Screen.keyPressed` 上移到 `KeyboardHandler.keyPress`，覆盖覆写 `Screen.keyPressed` 的界面 |

这一段体现了一个实际取舍：早期尝试复用 Minecraft 原生的预编辑绘制，后来改为完全自绘；最终把预编辑也放进候选面板，使显示更可控，也符合“所有输入法 UI 都由客户端负责”的设计方向。

### 8.4 输入目标泛化

| 版本/提交 | 关键变化 |
| --- | --- |
| `0e46cf7` → `v1.2.0` | 引入 `TextTarget`，把 `EditBox` 和告示牌编辑统一到同一套转发/提交/面板逻辑；修复告示牌 Mixin 中 `@Shadow` 继承成员失败的问题 |
| `85adcab`、`0005fb2` | 顶层 `KeyboardHandler` 也转发 focused input；开始记录界面控件类型 |
| `34ef6f4` → `v1.3.0` | 支持 `MultiLineEditBox`；通过 `@Accessor` 访问内部 `MultilineTextField`；焦点查找递归进入容器 |

告示牌部分有一个典型的 Mixin 经验：`@Shadow` 只能解析目标类自己声明的成员，不能解析从父类继承的字段。因此 `SignEditScreenMixin` 最初对 `width` 的 shadow 失败并导致类转换崩溃，后来改为直接访问 `self.width`（继承自 `Screen`）。相关提交为 `a50fe75`。

## 9. 工程结构与构建

- 构建系统：Fabric Loom 1.17-SNAPSHOT，Gradle Wrapper；
- Minecraft：26.2；
- Fabric Loader：0.19.3；
- Fabric API：0.161.0+26.2；
- Java：25；
- 模组环境：仅客户端（`fabric.mod.json` 的 `environment` 为 `client`）；
- Mixin 配置：[linux-ime-fcitx.client.mixins.json](../src/main/resources/linux-ime-fcitx.client.mixins.json)，`required=true`，`defaultRequire=1`。如果某个目标方法在新版本 Minecraft 中不存在，会尽早失败，而不是静默不生效。

构建命令：

```bash
./gradlew build
./gradlew deploy
```

`deploy` 默认复制到 `/mnt/ssd/MC/.minecraft/versions/26.2-Fabric/mods`，可以用 `-PmodsDir=...` 覆盖。对应 [build.gradle](../build.gradle#L31-L36)。

项目使用 official 命名空间，因此没有 intermediary 重映射步骤。代价是直接依赖 Minecraft 内部类名与方法名，升级 Minecraft 时需要重新检查 Mixin 目标。

## 10. 调试与验证资产

仓库中有两套不在正常游戏流程中使用的诊断代码：

- [Probe.java](../src/main/java/linuxime/dbus/Probe.java)：分别探测 fcitx portal 和 IBus 的 `CreateInputContext`，然后尝试调用 `Introspect` 查看 IC 的 D-Bus XML；
- [SmokeTest.java](../src/main/java/linuxime/fcitx/SmokeTest.java)：连接 fcitx、`FocusIn`、发送字母 `a` 的 `ProcessKeyEvent`，打印收到的 `CommitString` 和预编辑信号。

它们适合在协议适配或环境排障时手动运行。当前仓库没有自动化测试套件；本次整理也没有实际启动游戏或 fcitx5 验证运行时行为，代码结论来自静态阅读。

## 11. 设计评价

### 11.1 做得好的地方

1. **运行时零第三方 D-Bus 依赖**  
   不引入 dbus-java 等库，只实现所需协议子集，便于作为单个 Fabric mod jar 分发。代价是协议能力有限，但对 fcitx5 的 IC 场景已经够用。

2. **将 UI 所有权收回游戏客户端**  
   这是规避 Wayland 下候选窗位置和层级问题的根本措施：fcitx5 只负责输入法状态，候选面板由 Minecraft 在自己的 GUI 坐标系绘制。

3. **跨线程边界清晰**  
   D-Bus 读线程只写队列/volatile 状态，主线程在 tick 中插入文本，避免从协议线程直接操作 GUI。

4. **输入目标抽象可扩展**  
   `TextTarget` 把控件差异隔离在少量适配器中，后续新增输入控件只需实现接口并补一个 Mixin 注入点。

5. **事件覆盖有顶层兜底**  
   不只依赖 `EditBox.keyPressed`，而是在顶级键盘处理链上也查找焦点控件，这对服务端自定义界面尤其重要。

### 11.2 当前实现的边界与潜在风险

以下为基于源码的静态观察，未做运行时验证：

1. **输入面板不可交互**  
   当前只实现绘制，不处理鼠标点击候选词、翻页指示和 `has_prev/has_next`。候选选择仍依赖输入法自身处理的数字键、空格、翻页键等。

2. **预编辑不写入文本框**  
   预编辑仅作为面板中的一行显示，不进入 `TextTarget` 的文本内容。这样避免了原生 IME 高亮和状态同步问题，但用户在输入框里看不到内联预编辑，也无法用鼠标把光标点到预编辑内部。

3. **焦点生命周期不完整**  
   `FcitxClient.focusOut()` 已实现，但 `FcitxIntegration` 从未调用；切换目标时只发送新的 `FocusIn`，没有显式对旧目标 `FocusOut`。另外 `NotifyFocusOut` 清除了组词和预编辑，但没有清空 `ui`，也没有重置 `active`，若 fcitx 不再发一条空 UI 信号，旧候选状态可能残留并在渲染阶段继续使用旧 Target 的几何信息。

4. **光标定位对多行和告示牌是近似值**  
   `updateCursorRect` 与面板 X 坐标使用“单行文本前缀的字体宽度”计算；`MultiLineEditBox` 的换行、换行符，以及告示牌的中心锚点，都没有纳入精确的二维光标位置。单行 `EditBox` 场景最准确，多行和告示牌可能偏离。

5. **同步 D-Bus 调用可能阻塞主线程**  
   `ProcessKeyEvent`、`SetCursorRect`、`FocusIn` 都从主线程同步调用，且 `call()` 最多等待 5 秒。如果 fcitx5 在运行中卡死或不再回复，游戏输入路径可能被拖住。

6. **没有断线重连**  
   `ready` 只在初始化时确定。fcitx5 重启、会话总线变化或连接断开后，后续调用只会超时/失败，不会自动重新创建连接和 InputContext。

7. **自实现协议栈的能力边界**  
   仅支持小端消息、`unix:path=` 形式的会话总线和有限的 SASL 流程；没有 Unix FD、完整匹配规则或通用类型系统。用于当前 fcitx5 场景足够，但不宜当作通用 D-Bus 客户端复用。

8. **按键语义并不完整**  
   注入路径只处理按下并固定 `release=false`，没有把释放事件和自动重复完整转发给输入法；单个 `swallowChar` 布尔量也假设“消费一个按键后恰好紧跟一个字符事件”，若平台事件顺序异常，可能吞错或残留。顶层分发和控件级回退对普通 EditBox 路径又可能让“未被消费的按键”两次到达 fcitx。

9. **无自动化回归测试**  
   目前只有手动 `Probe` / `SmokeTest`。Minecraft 版本升级、Mixin 目标变化、不同输入法行为差异，都依赖人工验证。

10. **元数据描述略滞后**  
   [fabric.mod.json](../src/main/resources/fabric.mod.json) 的描述仍是“强制启用游戏原生 IME 路径”，而实际实现是绕过原生 UI、直接对接 fcitx5 D-Bus 的自绘方案。

## 12. 推荐的源码阅读顺序

如果只需要快速掌握实现，建议按以下顺序：

1. [LinuxImeMod.java](../src/main/java/linuxime/LinuxImeMod.java)：入口和 tick 注册；
2. [FcitxClient.java](../src/main/java/linuxime/fcitx/FcitxClient.java)：IC 创建、方法调用、信号解析；
3. [FcitxIntegration.java](../src/main/java/linuxime/FcitxIntegration.java)：按键转发、状态机、提交、渲染；
4. [KeyboardHandlerMixin.java](../src/main/java/linuxime/mixin/KeyboardHandlerMixin.java) 与各控件 Mixin：理解事件注入点；
5. [DBusConnection.java](../src/main/java/linuxime/dbus/DBusConnection.java)：理解底层连接、同步调用和读线程；
6. [In.java](../src/main/java/linuxime/dbus/In.java) / [Out.java](../src/main/java/linuxime/dbus/Out.java)：按需查看类型编码。

## 13. 总结

这个项目的实现重点不在“把输入框换成某种输入法组件”，而在于三个边界：

- **协议边界**：用自行实现的最小 D-Bus 栈，把 Minecraft 的按键变成 fcitx5 的 `ProcessKeyEvent`，再把 fcitx5 的信号变回文本和 UI 状态；
- **线程边界**：协议读线程只产生状态，文本插入和渲染留在 Minecraft 主线程；
- **控件边界**：用 `TextTarget` 把 `EditBox`、多行文本框和告示牌统一为“可插入文本、可定位光标”的目标。

它已经验证了“客户端完全接管 fcitx5 输入面板”在 Minecraft/Fabric 中的可行性，并通过 1.0 → 1.3 的迭代补齐了候选定位、预编辑预览、Esc 语义、告示牌和多行文本框支持。当前版本的主要技术债是焦点生命周期、多行光标精度、同步调用的阻塞风险，以及缺少自动化测试。
