package linuxime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;

public record PanelRenderer(GuiGraphics graphics) implements GamePanel {
    public void fill(int x1, int y1, int x2, int y2, int color) {
        graphics.fill(RenderType.guiOverlay(), x1, y1, x2, y2, color);
    }

    public void text(String text, int x, int y, int color) {
        // SEE_THROUGH disables the depth test so the panel text always renders
        // above items, blocks, and any other geometry already in the depth buffer.
        Minecraft.getInstance().font.drawInBatch(
            text, x, y, color, false,
            graphics.pose().last().pose(),
            graphics.bufferSource(),
            Font.DisplayMode.SEE_THROUGH,
            0, 0xF000F0);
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
