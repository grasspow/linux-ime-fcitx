package linuxime;

import net.minecraft.client.Minecraft;

public interface GamePanel extends ImeCore.Panel {
    default int width() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
    default int height() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }
    default int textWidth(String text) { return Minecraft.getInstance().font.width(text); }
    /** Called once after all drawing is complete; submits any pending GPU batches. */
    default void flush() {}
}
