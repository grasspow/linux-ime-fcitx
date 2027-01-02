package linuxime;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import linuxime.fcitx.FcitxClient.UiState;
import linuxime.fcitx.InputContext;

/** No game, display, or running Fcitx daemon required. */
public final class ImeCoreTest {
    private static final class Fake implements InputContext {
        Consumer<String> commit;
        Consumer<UiState> ui;
        Runnable lost;
        int focus, releases, keys, lastSymbol, lastState;
        boolean online = true;
        public void setOnCommit(Consumer<String> c) { commit = c; }
        public void setOnPreedit(BiConsumer<String, Integer> c) {}
        public void setOnUi(Consumer<UiState> c) { ui = c; }
        public void setOnFocusOut(Runnable c) { lost = c; }
        public boolean connect() { return online; }
        public boolean focusIn() { focus++; return online; }
        public void focusOut() { releases++; lost.run(); }
        public void reset() {}
        public void setCursorRect(int x, int y, int w, int h) {}
        public String currentIM() { return "rime"; }
        public boolean processKeyEvent(int symbol, int scan, int state, boolean release, int time) {
            keys++;
            lastSymbol = symbol;
            lastState = state;
            if (symbol == 32) commit.accept("你");
            return true;
        }
    }

    private static final class Box implements ImeCore.TextTarget {
        String value = "";
        public Object id() { return this; }
        public String value() { return value; }
        public int cursor() { return value.length(); }
        public void insert(String text) { value += text; }
        public int x() { return 315; }
        public int y() { return 184; }
        public int height() { return 12; }
    }

    private static final class Panel implements ImeCore.Panel {
        String text = "";
        public int width() { return 320; }
        public int height() { return 200; }
        public int textWidth(String s) { return s.length() * 8; }
        public void fill(int x, int y, int right, int bottom, int z, int color) {
            check(x >= 0 && y >= 0 && right <= width() && bottom <= height(), "panel bounds");
        }
        public void text(String s, int x, int y, int color) { text += s; }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Fake client = new Fake();
        long[] time = {0};
        ImeCore core = new ImeCore(client, () -> time[0]);
        Box a = new Box(), b = new Box();
        Panel panel = new Panel();
        core.init();
        check(!core.key(a, 65, 38, 0, false, false), "disabled");
        check(core.key(null, 344, 62, 0, true, false), "toggle without focus");
        core.key(null, 344, 62, 0, true, true);
        check(core.enabled() && client.focus == 0, "repeat does not toggle");
        check(core.key(a, 78, 57, 2, false, false), "first key");
        check(client.lastSymbol == 'n' && client.lastState == 4 && client.keys == 1, "X11 conversion");
        check(core.swallowChar() && !core.swallowChar(), "one raw character");
        core.render(a, panel);
        check(panel.text.contains("rime"), "activation notice");
        client.ui.accept(new UiState("ni", 2, List.of("你"), List.of("1."), 0, "", ""));
        core.tick(a);
        panel.text = "";
        core.render(a, panel);
        check(panel.text.equals("ni1. 你"), "candidate replaces notice");
        check(core.key(a, 256, 9, 0, false, false) && client.lastSymbol == 65307, "cancel");
        check(!core.key(a, 256, 9, 0, false, false), "second Esc passes");
        core.key(a, 32, 65, 0, false, false);
        check(a.value.equals("你") && client.focus == 1, "commit before next tick");
        client.commit.accept("旧");
        core.tick(b);
        check(a.value.equals("你") && b.value.isEmpty() && client.releases == 1, "no stale commit");
        core.key(b, 65, 38, 0, false, false);
        client.lost.run();
        core.key(b, 65, 38, 0, false, false);
        check(client.focus == 3, "focus recovery");
        core.key(b, 344, 62, 0, true, false);
        panel.text = "";
        core.render(null, panel);
        check(panel.text.contains("关闭") && !core.swallowChar(), "HUD notice");
        time[0] += 1_300_000_000L;
        panel.text = "";
        core.render(b, panel);
        check(panel.text.isEmpty(), "notice timeout");
        client.online = false;
        core.key(b, 344, 62, 0, true, false);
        check(!core.enabled(), "focus failure");
        System.out.println("ImeCore checks passed");
    }
}
