package linuxime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public record PanelRenderer(GuiGraphics graphics) implements GamePanel {
    public void fill(int x1, int y1, int x2, int y2, int z, int color) {
        // 6-arg fill uses RenderType.gui() with z-depth, matching tooltip rendering.
        // z=400 places the panel above items (z≈0) in the depth buffer.
        graphics.fill(x1, y1, x2, y2, z, color);
    }

    public void text(String text, int x, int y, int color) {
        // Translate z to 400 so that text sits at the same depth as the fill()
        // background (z=400), passing the LEQUAL depth test.
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        graphics.drawString(Minecraft.getInstance().font, text, x, y, color, false);
        graphics.pose().popPose();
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
