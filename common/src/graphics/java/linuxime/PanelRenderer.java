package linuxime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public record PanelRenderer(GuiGraphics graphics) implements GamePanel {
    public void fill(int x1, int y1, int x2, int y2, int color) {
        graphics.fill(x1, y1, x2, y2, color);
    }
    public void text(String text, int x, int y, int color) {
        graphics.drawString(Minecraft.getInstance().font, text, x, y, color);
    }
}
