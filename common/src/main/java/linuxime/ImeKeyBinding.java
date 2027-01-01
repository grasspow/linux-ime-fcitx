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

    /** Translation key shown in Controls screen. */
    public static final String KEY_NAME = "key.linux-ime-fcitx.toggle";

    /** Category shown in Controls screen. */
    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("linux-ime-fcitx", "ime"));

    /**
     * Default: Right Shift (GLFW key 344 = RIGHT_SHIFT).
     * No modifier required for Right Shift.
     */
    public static final KeyMapping KEY_TOGGLE = new KeyMapping(
            KEY_NAME,
            InputConstants.Type.KEYSYM,
            344,         // GLFW_KEY_RIGHT_SHIFT
            CATEGORY
    );

    private ImeKeyBinding() {}

    public static boolean isToggleKey(KeyEvent event) {
        return KEY_TOGGLE.matches(event);
    }
}
