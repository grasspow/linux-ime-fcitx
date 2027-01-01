/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.GuiGraphicsExtractor
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.input.KeyEvent
 */
package linuxime;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import linuxime.ImeLog;
import linuxime.Keysyms;
import linuxime.fcitx.FcitxClient;
import linuxime.mixin.MultiLineEditBoxAccessor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

public final class FcitxIntegration {
    private static final FcitxClient FCITX = new FcitxClient();
    private static final ConcurrentLinkedQueue<String> COMMITS = new ConcurrentLinkedQueue();
    private static final AtomicReference<PreeditUpdate> PENDING_PREEDIT = new AtomicReference();
    private static TextTarget active;
    private static volatile boolean contextFocused;
    private static boolean logNextKey;
    private static boolean ready;
    private static volatile boolean swallowChar;
    private static volatile boolean composing;
    /** User-controlled master switch: the IME only engages after the toggle key is pressed. */
    private static volatile boolean enabled;
    private static final long TOGGLE_NOTICE_NANOS = 1_200_000_000L;
    private static long toggleNoticeUntil;
    private static boolean showingToggleNotice;
    private static volatile FcitxClient.UiState ui;
    private static volatile String clientPreedit = "";
    private static volatile String lastFocusedClass = "";

    private FcitxIntegration() {
    }

    /**
     * Compat shim: in 26.2+ the active Screen was moved to Gui.screen(); in 26.1.x it is still a
     * public field on Minecraft. Try the new accessor first, fall back to the old field.
     */
    private static Screen getScreen(Minecraft mc) {
        try {
            return mc.gui.screen();
        } catch (NoSuchMethodError e) {
            // 26.1.x: Screen is still Minecraft.screen (public field)
            try {
                Field f = mc.getClass().getField("screen");
                return (Screen) f.get(mc);
            } catch (Exception ex) {
                ImeLog.info("getScreen fallback failed: " + ex);
                return null;
            }
        }
    }

    /**
     * Some screens refresh their result list from their own charTyped/keyPressed overrides
     * (e.g. CreativeModeInventoryScreen.refreshSearchResults) instead of an EditBox responder.
     * Our commit path inserts text directly, so those overrides never run. Call the screen's
     * no-arg refreshSearchResults() reflectively after a commit when it exists.
     */
    private static void triggerScreenRefreshAfterCommit() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = FcitxIntegration.getScreen(mc);
        if (screen == null) {
            return;
        }
        Class<?> cls = screen.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Method m = cls.getDeclaredMethod("refreshSearchResults");
                m.setAccessible(true);
                m.invoke(screen);
                return;
            } catch (NoSuchMethodException no) {
                cls = cls.getSuperclass();
            } catch (Exception ex) {
                ImeLog.info("refreshSearchResults invoke failed: " + ex);
                return;
            }
        }
    }

    /** Screens such as signs own a text helper rather than a focused EditBox. */
    public interface TextTargetProvider {
        TextTarget linuxime$target();
    }

    public interface TextTarget {
        Object id();

        String value();

        int cursor();

        void insert(String text);

        int x();

        int y();

        int height();
    }

    public static TextTarget editBox(final EditBox box) {
        return new TextTarget(){

            public Object id() {
                return box;
            }

            public String value() {
                return box.getValue();
            }

            public int cursor() {
                return box.getCursorPosition();
            }

            public void insert(String text) {
                box.insertText(text);
            }

            public int x() {
                return box.getX();
            }

            public int y() {
                return box.getY();
            }

            public int height() {
                return box.getHeight();
            }
        };
    }

    public static void init() {
        FCITX.setOnCommit(s -> COMMITS.add((String)s));
        FCITX.setOnPreedit((text, cursor) -> {
            composing = !text.isEmpty();
            clientPreedit = (String)text;
            PENDING_PREEDIT.set(new PreeditUpdate((String)text, (int)cursor));
        });
        FCITX.setOnFocusOut(() -> {
            contextFocused = false;
            clearUi();
            ImeLog.info("fcitx NotifyFocusOut");
        });
        FCITX.setOnUi(u -> {
            ui = u;
            composing = !u.preedit.isEmpty() || !u.candidates.isEmpty();
        });
        ready = FCITX.connect();
        if (ready) {
            FCITX.setCapability(549772591154L);
        }
        ImeLog.info("fcitx integration ready=" + ready);
    }

    public static boolean isComposing() {
        return composing;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Toggle-key gate evaluated on every raw key press before any IME logic.
     * Returns true when the press was the toggle binding, in which case the caller
     * must swallow the event: activating consumes the keystroke that triggered it.
     */
    public static boolean onToggleKeyPressed(KeyEvent event) {
        if (!ready || !ImeKeyBinding.isToggleKey(event)) {
            return false;
        }
        if (enabled) {
            // Deactivate: clear UI and drop target
            enabled = false;
            FcitxIntegration.clearUi();
            FCITX.reset();
            if (contextFocused) FCITX.focusOut();
            contextFocused = false;
            swallowChar = false;
            active = null;
            ImeLog.info("ime deactivated (toggle key)");
        } else {
            TextTarget target = FcitxIntegration.focusedTarget();
            enabled = true;
            if (target != null) {
                enabled = activate(target);
            } else {
                // The next text input event will acquire focus.
                ImeLog.info("ime activated (toggle key), waiting for focused input");
            }
        }
        toggleNoticeUntil = System.nanoTime() + TOGGLE_NOTICE_NANOS;
        showingToggleNotice = true;
        return true;
    }

    public static boolean onScreenEsc(KeyEvent event) {
        if (!(ready && enabled && event.isEscape() && FcitxIntegration.hasUi())) {
            return false;
        }
        FCITX.processKeyEvent(Keysyms.keysym(event.key()), event.scancode(), Keysyms.xState(event.modifiers()), false, FcitxIntegration.now());
        FcitxIntegration.clearUi();
        ImeLog.info("Esc: \u53d6\u6d88\u7ec4\u8bcd\u5e76\u541e\u6389\u6309\u952e");
        return true;
    }

    private static boolean hasUi() {
        FcitxClient.UiState u = ui;
        return composing || u != null && (!u.preedit.isEmpty() || !u.candidates.isEmpty() || !u.auxUp.isEmpty() || !u.auxDown.isEmpty());
    }

    private static void clearUi() {
        composing = false;
        clientPreedit = "";
        PENDING_PREEDIT.set(new PreeditUpdate("", 0));
        ui = null;
    }

    public static boolean onKeyPressed(TextTarget target, KeyEvent e) {
        boolean handled;
        if (!ready || !enabled || e.isEscape()) {
            return false;
        }
        int keyval = Keysyms.keysym(e.key());
        if (keyval == 0) {
            return false;
        }
        if (!activate(target)) return false;
        int keycode = e.scancode();
        int state = Keysyms.xState(e.modifiers());
        swallowChar = handled = FCITX.processKeyEvent(keyval, keycode, state, false, FcitxIntegration.now());
        if (logNextKey) {
            ImeLog.info("fcitx first ProcessKeyEvent handled=" + handled);
            logNextKey = false;
        }
        return handled;
    }

    public static boolean onGlobalKeyPressed(KeyEvent e, boolean repeat) {
        if (!ready || !enabled) {
            return false;
        }
        // Normal widgets already receive repeats in their keyPressed mixins.
        if (repeat && !(getScreen(Minecraft.getInstance()) instanceof TextTargetProvider)) return false;
        TextTarget target = FcitxIntegration.focusedTarget();
        if (target == null) {
            return false;
        }
        return FcitxIntegration.onKeyPressed(target, e);
    }

    private static TextTarget focusedTarget() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = FcitxIntegration.getScreen(mc);
        if (screen == null) {
            return null;
        }
        if (screen instanceof TextTargetProvider provider) {
            return provider.linuxime$target();
        }
        GuiEventListener focused = FcitxIntegration.findFocusedInput(screen);
        if (focused instanceof EditBox) {
            return FcitxIntegration.editBox((EditBox)focused);
        }
        if (focused instanceof MultiLineEditBox) {
            return FcitxIntegration.multiLineEditBox((MultiLineEditBox)focused);
        }
        String screenCls = screen.getClass().getName();
        if (!lastFocusedClass.equals(screenCls)) {
            lastFocusedClass = screenCls;
            StringBuilder sb = new StringBuilder();
            for (GuiEventListener child : screen.children()) {
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(child.getClass().getSimpleName());
                if (sb.length() > 400) {
                    sb.append("...");
                    break;
                }
            }
            GuiEventListener raw = screen.getFocused();
            ImeLog.info("ime screen=" + screenCls + " focused=" + (raw == null ? "(null)" : raw.getClass().getName()) + " children=[" + sb + "]");
        }
        return null;
    }

    private static GuiEventListener findFocusedInput(GuiEventListener node) {
        if ((node instanceof EditBox || node instanceof MultiLineEditBox) && node.isFocused()) {
            return node;
        }
        if (node instanceof ContainerEventHandler ceh) {
            for (GuiEventListener child : ceh.children()) {
                GuiEventListener found = FcitxIntegration.findFocusedInput(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    public static TextTarget multiLineEditBox(final MultiLineEditBox box) {
        final MultilineTextField field = ((MultiLineEditBoxAccessor)box).linuxime$textField();
        return new TextTarget(){

            public Object id() {
                return box;
            }

            public String value() {
                return field.value();
            }

            public int cursor() {
                return field.cursor();
            }

            public void insert(String text) {
                field.insertText(text);
            }

            public int x() {
                return box.getX();
            }

            public int y() {
                return box.getY();
            }

            public int height() {
                return box.getHeight();
            }
        };
    }

    public static boolean onCharTyped() {
        if (swallowChar) {
            swallowChar = false;
            return true;
        }
        return false;
    }

    private static boolean activate(TextTarget target) {
        if (!contextFocused || active == null || target.id() != active.id()) {
            contextFocused = FCITX.focusIn();
            ImeLog.info("fcitx FocusIn target=" + target.id().getClass().getSimpleName() + " ok=" + contextFocused);
            if (!contextFocused) return false;
            FcitxIntegration.updateCursorRect(target);
            logNextKey = true;
        }
        active = target;
        return true;
    }

    public static void onTick() {
        String c;
        if (!ready) {
            return;
        }
        boolean changed = false;
        boolean committed = false;
        while ((c = COMMITS.poll()) != null) {
            if (active == null) continue;
            ImeLog.info("fcitx CommitString received");
            active.insert(c);
            changed = true;
            committed = true;
        }
        // Some screens (e.g. creative inventory) refresh search from their own charTyped override
        // rather than an EditBox responder. Trigger that refresh here after any commit.
        if (committed) {
            FcitxIntegration.triggerScreenRefreshAfterCommit();
        }
        PreeditUpdate p = PENDING_PREEDIT.getAndSet(null);
        if (p != null) {
            changed = true;
        }
        if (changed) {
            FcitxIntegration.updateCursorRect(active);
        }
    }

    private static void updateCursorRect(TextTarget target) {
        if (target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        String value = target.value();
        int cursor = Math.min(target.cursor(), value.length());
        String prefix = value.substring(0, cursor);
        double cursorX = target.x() + 4 + mc.font.width(prefix);
        int x = (int)Math.round(cursorX * scale);
        int y = (int)Math.round((double)target.y() * scale);
        int w = Math.max(2, (int)Math.round(2.0 * scale));
        int h = (int)Math.round((double)target.height() * scale);
        FCITX.setCursorRect(x, y, w, h);
    }

    public static void renderHudNotice(GuiGraphicsExtractor g) {
        if (showingToggleNotice && getScreen(Minecraft.getInstance()) == null) {
            renderPanel(g, null, "");
        }
    }

    public static void renderCandidate(GuiGraphicsExtractor g) {
        FcitxClient.UiState u = enabled ? ui : null;
        String preview = enabled && !clientPreedit.isEmpty() ? clientPreedit : u != null ? u.preedit : "";
        renderPanel(g, u, preview);
    }

    private static void renderPanel(GuiGraphicsExtractor g, FcitxClient.UiState u, String preview) {
        List<String> candidates = u != null ? u.candidates : List.of();
        List<String> labels = u != null ? u.labels : List.of();
        int cursor = u != null ? u.cursor : -1;
        String auxUp = u != null ? u.auxUp : "";
        String auxDown = u != null ? u.auxDown : "";
        boolean notice = preview.isEmpty() && candidates.isEmpty() && auxUp.isEmpty() && auxDown.isEmpty();
        if (notice) {
            if (!showingToggleNotice || System.nanoTime() - toggleNoticeUntil >= 0) {
                showingToggleNotice = false;
                return;
            }
            String engine = FCITX.currentIM();
            if (!enabled) preview = "输入法已关闭";
            else if (!contextFocused) preview = "输入法已开启 · 等待输入框";
            else if (engine.startsWith("keyboard-")) preview = "当前为键盘布局 · " + engine;
            else if (engine.isEmpty()) preview = "输入法已开启";
            else preview = "输入法已激活 · " + engine;
        } else {
            // Composition replaces the notice, even if it finishes before the timeout.
            showingToggleNotice = false;
        }
        Minecraft mc = Minecraft.getInstance();
        int pad = 3;
        int lineH = 12;
        int auxColor = -5592406;
        // Deactivation clears active; use the current focus for both transitions.
        TextTarget target = notice ? focusedTarget() : active;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        List<String> texts = new ArrayList<String>();
        List<Integer> colors = new ArrayList<Integer>();
        List<Integer> candIdx = new ArrayList<Integer>();
        if (!auxUp.isEmpty()) {
            texts.add(auxUp);
            colors.add(auxColor);
            candIdx.add(-1);
        }
        if (!preview.isEmpty()) {
            texts.add(preview);
            boolean keyboard = FCITX.currentIM().startsWith("keyboard-");
            colors.add(notice ? (enabled && !keyboard ? 0xFF80FF9E : 0xFFFFBC80) : -1);
            candIdx.add(-1);
        }
        for (int i = 0; i < candidates.size(); ++i) {
            texts.add(FcitxIntegration.candLabel(i, labels) + " " + candidates.get(i));
            colors.add(i == cursor ? -1 : -2236963);
            candIdx.add(i);
        }
        if (!auxDown.isEmpty()) {
            texts.add(auxDown);
            colors.add(auxColor);
            candIdx.add(-1);
        }
        if (texts.isEmpty()) {
            return;
        }
        int w = 56;
        for (String s : texts) {
            w = Math.max(w, mc.font.width(s) + pad * 2);
        }
        int h = texts.size() * lineH + pad * 2;
        int cx;
        int cy;
        if (target != null) {
            String value = target.value();
            int cursorPos = Math.min(target.cursor(), value.length());
            cx = target.x() + 4 + mc.font.width(value.substring(0, cursorPos));
            int below = target.y() + target.height() + 2;
            cy = below + h + 2 <= screenH ? below : target.y() - h - 2;
        } else {
            cx = (screenW - w) / 2;
            cy = screenH - h - 40;
        }
        if (cx + w + 2 > screenW) {
            cx = screenW - w - 2;
        }
        if (cx < 2) {
            cx = 2;
        }
        if (cy + h + 2 > screenH) {
            cy = screenH - h - 2;
        }
        if (cy < 2) {
            cy = 2;
        }
        g.fill(cx - 1, cy - 1, cx + w + 1, cy + h + 1, -16777216);
        g.fill(cx, cy, cx + w, cy + h, -266330072);
        for (int r = 0; r < texts.size(); ++r) {
            int iy = cy + pad + r * lineH;
            int ci = candIdx.get(r);
            if (ci >= 0 && ci == cursor) {
                g.fill(cx + 1, iy - 2, cx + w - 1, iy + lineH - 2, -2142992129);
            }
            g.text(mc.font, texts.get(r), cx + pad, iy - 1, colors.get(r));
        }
    }

    private static String candLabel(int i, List<String> labels) {
        return i < labels.size() ? labels.get(i) : i + 1 + ".";
    }

    private static int now() {
        return (int)(System.currentTimeMillis() & Integer.MAX_VALUE);
    }

    private static final class PreeditUpdate {
        final String text;
        final int cursor;

        PreeditUpdate(String text, int cursor) {
            this.text = text;
            this.cursor = cursor;
        }
    }
}
