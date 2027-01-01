package linuxime;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;

/**
 * Holds the "toggle IME" KeyMapping and exposes helpers used by both loader entry-points.
 * The actual registration (KeyMappingHelper / RegisterKeyMappingsEvent) happens in each
 * loader-specific module; this class only carries the shared instance.
 */
public final class ImeKeyBinding {

    private static final int GLFW_MOD_CONTROL = 2;

    /** Translation key shown in Controls screen. */
    public static final String KEY_NAME = "key.linux-ime-fcitx.toggle";

    /** Category shown in Controls screen. */
    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("linux-ime-fcitx", "ime"));

    /**
     * Default: Ctrl+Space (GLFW key 32 = SPACE).
     * Modifier check (Ctrl) is done explicitly in isToggleKey().
     */
    public static final KeyMapping KEY_TOGGLE = new KeyMapping(
            KEY_NAME,
            InputConstants.Type.KEYSYM,
            32,          // GLFW_KEY_SPACE
            CATEGORY
    );

    private ImeKeyBinding() {}

    /**
     * Returns true when the given KeyEvent matches the toggle binding and the required
     * modifier (Ctrl for the default Ctrl+Space) is held.
     *
     * When the user remaps the key to a plain key (no Ctrl), we honour that too — the
     * modifier requirement only applies when the default Ctrl+Space binding is active.
     */
    public static boolean isToggleKey(KeyEvent event) {
        if (!KEY_TOGGLE.matches(event)) {
            return false;
        }
        // Default binding is Ctrl+Space: require Ctrl to be held.
        // If the user has rebound it to something else, trust matches() alone.
        InputConstants.Key defaultKey = KEY_TOGGLE.getDefaultKey();
        if (KEY_TOGGLE.isDefault() && defaultKey.getValue() == 32 /* SPACE */) {
            return (event.modifiers() & GLFW_MOD_CONTROL) != 0;
        }
        return true;
    }
}
