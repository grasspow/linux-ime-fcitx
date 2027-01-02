package linuxime;

import linuxime.fcitx.InputContext;
import linuxime.mixin.CreativeSearchAccessor;
import linuxime.mixin.MultiLineEditBoxAccessor;
import linuxime.mixin.SignAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.screens.Screen;

/** All calls into Minecraft (including delivery of D-Bus commits) stay on the client thread. */
public final class FcitxIntegration {
    private static final ImeCore IME = new ImeCore();
    private static boolean initialized;

    private FcitxIntegration() {}

    public static void tick() {
        if (!initialized) {
            initialized = true;
            IME.init();
        }
        if (IME.enabled()) IME.tick(target());
    }

    public static boolean key(int key, int scan, int action, int mods, boolean toggle) {
        if (action != 1 && action != 2) return false;
        if (!toggle && !IME.enabled()) return false;
        return IME.key(target(), key, scan, mods, toggle, action == 2);
    }

    public static boolean swallowChar() { return IME.swallowChar(); }

    public static void render(GamePanel panel) { render(panel, true); }
    public static void render(GamePanel panel, boolean flush) {
        if (panel == null) return;
        IME.render(target(), panel);
        if (flush) panel.flush();
    }

    private static ImeCore.TextTarget target() {
        Screen screen = Minecraft.getInstance().screen;
        if (screen == null) return null;
        if (screen instanceof SignAccessor sign && sign.linuxime$field() != null) {
            return new Sign(screen, sign, sign.linuxime$field());
        }
        // Creative search is not necessarily the Screen's focused child.
        if (screen instanceof CreativeSearchAccessor creative) {
            EditBox box = creative.linuxime$search();
            if (box != null && box.canConsumeInput()) return new Single(box, creative);
        }
        GuiEventListener node = screen;
        while (node instanceof ContainerEventHandler container) {
            node = container.getFocused();
        }
        if (node instanceof EditBox box && box.canConsumeInput()) return new Single(box, null);
        if (node instanceof MultiLineEditBox box && box.isFocused()) {
            return new Multi(box, ((MultiLineEditBoxAccessor) box).linuxime$textField());
        }
        return null;
    }

    private interface Target extends ImeCore.TextTarget {
        @Override default void updateCursor(InputContext client) {
            Minecraft mc = Minecraft.getInstance();
            double scale = mc.getWindow().getGuiScale();
            String value = value();
            int caret = Math.max(0, Math.min(cursor(), value.length()));
            int left = x() + 4 + mc.font.width(value.substring(0, caret));
            client.setCursorRect((int) Math.round(left * scale), (int) Math.round(y() * scale),
                (int) Math.round(2 * scale), (int) Math.round(height() * scale));
        }
    }

    private record Single(EditBox box, CreativeSearchAccessor creative) implements Target {
        public Object id() { return box; }
        public String value() { return box.getValue(); }
        public int cursor() { return box.getCursorPosition(); }
        public void insert(String text) {
            box.insertText(text);
            if (creative != null) creative.linuxime$refresh();
        }
        public int x() { return box.getX(); }
        public int y() { return box.getY(); }
        public int height() { return box.getHeight(); }
    }

    private record Multi(MultiLineEditBox box, MultilineTextField field) implements Target {
        public Object id() { return box; }
        public String value() { return field.value(); }
        public int cursor() { return field.cursor(); }
        public void insert(String text) { field.insertText(text); }
        public int x() { return box.getX(); }
        public int y() { return box.getY(); }
        public int height() { return box.getHeight(); }
    }

    private record Sign(Screen screen, SignAccessor sign, TextFieldHelper field) implements Target {
        public Object id() { return field; }
        public String value() { return sign.linuxime$messages()[sign.linuxime$line()]; }
        public int cursor() { return field.getCursorPos(); }
        public void insert(String text) { field.insertText(text); }
        public int x() { return (screen.width - Minecraft.getInstance().font.width(value())) / 2; }
        public int y() { return screen.height / 2 + (sign.linuxime$line() - 2) * height(); }
        public int height() { return Minecraft.getInstance().font.lineHeight + 1; }
    }
}
