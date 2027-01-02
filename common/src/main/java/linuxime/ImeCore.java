package linuxime;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;
import linuxime.fcitx.FcitxClient;
import linuxime.fcitx.InputContext;

/**
 * The UI-independent IME state machine. Global keyboard capture, focus resolution, cursor
 * measurement, screen-specific refresh, and rendering run on the client thread. D-Bus signals
 * update the callback queues until {@link #tick(TextTarget)} drains them.
 */
public final class ImeCore {
    private static final long TOGGLE_NOTICE_NANOS = 1_200_000_000L;
    private static final int PAD = 3;
    private static final int LINE_HEIGHT = 12;
    private static final int AUX_COLOR = -5592406;
    private static final int CANDIDATE_COLOR = -2236963;
    private static final int NOTICE_ACTIVE_COLOR = 0xFF80FF9E;
    private static final int NOTICE_WAIT_COLOR = 0xFFFFBC80;
    public interface TextTarget {
        Object id();

        String value();

        int cursor();

        void insert(String text);

        int x();

        int y();

        int height();

        /** Calls client.setCursorRect using window coordinates for this target's caret. */
        default void updateCursor(InputContext client) {
        }
    }

    public interface Panel {
        int width();

        int height();

        int textWidth(String text);

        void fill(int x1, int y1, int x2, int y2, int z, int color);

        void text(String text, int x, int y, int color);
    }

    private final InputContext client;
    private final LongSupplier nanoTime;
    private final ConcurrentLinkedQueue<Runnable> signals = new ConcurrentLinkedQueue<>();
    private TextTarget active;
    private boolean ready, enabled, swallowChar, showingToggleNotice;
    private long toggleNoticeDeadline;
    private FcitxClient.UiState ui;
    private String clientPreedit = "";

    public ImeCore() { this(new FcitxClient(), System::nanoTime); }

    ImeCore(InputContext client, LongSupplier clock) {
        this.client = client;
        this.nanoTime = clock;
    }

    public void init() {
        // Never call Minecraft or wait for a synchronous D-Bus reply on the reader thread.
        client.setOnCommit(text -> signals.add(() -> {
            if (active != null) {
                active.insert(text);
                active.updateCursor(client);
            }
        }));
        client.setOnPreedit((text, cursor) -> signals.add(() -> clientPreedit = text));
        client.setOnUi(state -> signals.add(() -> ui = state));
        client.setOnFocusOut(() -> signals.add(() -> {
            active = null;
            clearUi();
        }));
        ready = client.connect();
        ImeLog.info("fcitx integration ready=" + ready);
    }

    public boolean enabled() { return enabled; }

    private void clearUi() {
        ui = null;
        clientPreedit = "";
        swallowChar = false;
    }

    private void release() {
        if (active != null) {
            active = null;
            client.reset();
            client.focusOut();
        }
        // The reader delivers signals in order, before the synchronous FocusOut reply.
        signals.clear();
        clearUi();
    }

    public void tick(TextTarget target) {
        if (active == null) return;
        if (target == null || target.id() != active.id()) {
            release();
            return;
        }
        active = target;
        Runnable event;
        while ((event = signals.poll()) != null) event.run();
    }

    private boolean focus(TextTarget target) {
        if (active != null) return true;
        signals.clear();
        if (!client.focusIn()) return false;
        active = target;
        target.updateCursor(client);
        return true;
    }

    public boolean key(TextTarget target, int key, int scan, int mods, boolean toggle, boolean repeat) {
        if (!ready) return false;
        tick(target);
        swallowChar = false;
        if (toggle) {
            if (!repeat) {
                if (enabled) release();
                enabled = !enabled && (target == null || focus(target));
                showingToggleNotice = true;
                toggleNoticeDeadline = nanoTime.getAsLong() + TOGGLE_NOTICE_NANOS;
            }
            swallowChar = key >= 32 && key <= 126;
            return true;
        }
        if (!enabled || target == null) return false;
        int symbol = Keysyms.keysym(key);
        if (symbol == 0) return false;
        if (key == 256 && !hasUi()) return false;
        if (!focus(target)) return false;
        boolean handled = client.processKeyEvent(symbol, scan, Keysyms.xState(mods), false,
                (int) (nanoTime.getAsLong() / 1_000_000L & Integer.MAX_VALUE));
        if (key == 256) {
            client.reset();
            signals.clear();
            clearUi();
            return true;
        }
        // Process synchronous commits before a following Enter or a sign line change.
        tick(target);
        swallowChar = handled && key >= 32 && key <= 126;
        return handled;
    }

    public boolean swallowChar() {
        boolean result = swallowChar;
        swallowChar = false;
        return result;
    }

    private boolean hasUi() {
        return !clientPreedit.isEmpty() || ui != null && (!ui.preedit.isEmpty()
            || !ui.candidates.isEmpty() || !ui.auxUp.isEmpty() || !ui.auxDown.isEmpty());
    }

    public void render(TextTarget target, Panel panel) {
        if (!showingToggleNotice && !hasUi()) return;
        boolean focused = active != null && target != null && target.id() == active.id();
        FcitxClient.UiState state = focused ? ui : null;
        String preview = focused && !clientPreedit.isEmpty() ? clientPreedit : state != null ? state.preedit : "";
        renderPanel(panel, state, preview, target);
    }

    private void renderPanel(Panel panel, FcitxClient.UiState state, String preview, TextTarget target) {
        if (panel == null) {
            return;
        }
        List<String> candidates = state != null ? state.candidates : List.of();
        List<String> labels = state != null ? state.labels : List.of();
        int cursor = state != null ? state.cursor : -1;
        String auxUp = state != null ? state.auxUp : "";
        String auxDown = state != null ? state.auxDown : "";
        boolean notice = preview.isEmpty() && candidates.isEmpty() && auxUp.isEmpty() && auxDown.isEmpty();
        if (notice) {
            if (!showingToggleNotice || nanoTime.getAsLong() - toggleNoticeDeadline >= 0) {
                showingToggleNotice = false;
                return;
            }
            String engine = client.currentIM();
            if (!enabled) preview = "输入法已关闭";
            else if (active == null) preview = "输入法已开启 · 等待输入框";
            else if (engine.startsWith("keyboard-")) preview = "当前为键盘布局 · " + engine;
            else if (engine.isEmpty()) preview = "输入法已开启";
            else preview = "输入法已激活 · " + engine;
        } else {
            // Composition replaces the notice, even if it finishes before the timeout.
            showingToggleNotice = false;
        }
        int screenW = panel.width();
        int screenH = panel.height();
        List<String> texts = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        List<Integer> candIdx = new ArrayList<>();
        if (!auxUp.isEmpty()) addRow(texts, colors, candIdx, auxUp, AUX_COLOR, -1);
        if (!preview.isEmpty()) {
            boolean keyboard = client.currentIM().startsWith("keyboard-");
            int color = notice ? (enabled && !keyboard ? NOTICE_ACTIVE_COLOR : NOTICE_WAIT_COLOR) : -1;
            addRow(texts, colors, candIdx, preview, color, -1);
        }
        for (int i = 0; i < candidates.size(); ++i) {
            addRow(texts, colors, candIdx, candidateLabel(i, labels) + " " + candidates.get(i), i == cursor ? -1 : CANDIDATE_COLOR, i);
        }
        if (!auxDown.isEmpty()) addRow(texts, colors, candIdx, auxDown, AUX_COLOR, -1);
        if (texts.isEmpty()) {
            return;
        }
        int w = 56;
        for (String text : texts) {
            w = Math.max(w, panel.textWidth(text) + PAD * 2);
        }
        int h = texts.size() * LINE_HEIGHT + PAD * 2;
        int cx;
        int cy;
        int caret = target == null ? -1 : caretIndex(target);
        if (target != null && caret >= 0) {
            cx = target.x() + 4 + panel.textWidth(target.value().substring(0, caret));
            int below = target.y() + target.height() + 2;
            cy = below + h + 2 <= screenH ? below : target.y() - h - 2;
        } else {
            cx = (screenW - w) / 2;
            cy = screenH - h - 40;
        }
        if (cx + w + 2 > screenW) cx = screenW - w - 2;
        if (cx < 2) cx = 2;
        if (cy + h + 2 > screenH) cy = screenH - h - 2;
        if (cy < 2) cy = 2;
        panel.fill(cx - 1, cy - 1, cx + w + 1, cy + h + 1, 400, -16777216);
        panel.fill(cx, cy, cx + w, cy + h, 400, -266330072);
        for (int row = 0; row < texts.size(); ++row) {
            int iy = cy + PAD + row * LINE_HEIGHT;
            int ci = candIdx.get(row);
            if (ci >= 0 && ci == cursor) {
                panel.fill(cx + 1, iy - 2, cx + w - 1, iy + LINE_HEIGHT - 2, 400, -2142992129);
            }
            panel.text(texts.get(row), cx + PAD, iy - 1, colors.get(row));
        }
    }

    private static void addRow(List<String> texts, List<Integer> colors, List<Integer> indices,
                               String text, int color, int candidateIndex) {
        texts.add(text);
        colors.add(color);
        indices.add(candidateIndex);
    }

    private static int caretIndex(TextTarget target) {
        try {
            String value = target.value();
            return value == null ? -1 : Math.min(Math.max(target.cursor(), 0), value.length());
        } catch (RuntimeException e) {
            ImeLog.warn("target caret unavailable: " + e);
            return -1;
        }
    }

    private static String candidateLabel(int index, List<String> labels) {
        return index < labels.size() ? labels.get(index) : index + 1 + ".";
    }

}
