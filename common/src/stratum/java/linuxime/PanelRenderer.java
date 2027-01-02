package linuxime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * PanelRenderer for 1.21.6+ (stratum / RenderPipeline era).
 *
 * GuiGraphics no longer exposes a MultiBufferSource or RenderType-based fill.
 * We call nextStratum() once when the panel is created so all subsequent draw
 * calls land in a layer above all prior GUI content (item icons, sign overlays,
 * creative-tab backgrounds, etc.).  fill() and drawString() are depth-independent
 * within a GUI stratum.
 */
public record PanelRenderer(GuiGraphics graphics) implements GamePanel {

    public PanelRenderer {
        // Advance to a new stratum once so every draw call in this panel renders
        // above whatever was drawn in earlier strata (Screen, HUD, overlays).
        graphics.nextStratum();
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        graphics.fill(x1, y1, x2, y2, color);
    }

    public void text(String text, int x, int y, int color) {
        graphics.drawString(Minecraft.getInstance().font, text, x, y, color, false);
    }
}
