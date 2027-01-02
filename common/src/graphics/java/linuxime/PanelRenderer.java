package linuxime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;

public record PanelRenderer(GuiGraphics graphics) implements GamePanel {
    public void fill(int x1, int y1, int x2, int y2, int color) {
        graphics.fill(RenderType.guiOverlay(), x1, y1, x2, y2, color);
    }

    public void text(String text, int x, int y, int color) {
        graphics.drawString(Minecraft.getInstance().font, text, x, y, color, false);
    }

    /** Create a fresh GuiGraphics for the top-layer panel and flush it when done. */
    public static PanelRenderer create() {
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        return new PanelRenderer(g);
    }

    /** Must be called after all drawing to submit the batch. */
    public void flush() { graphics.flush(); }
}
