package linuxime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;

public record PanelRenderer(GuiGraphics graphics) implements GamePanel {
    public void fill(int x1, int y1, int x2, int y2, int color) {
        // Use guiOverlay RenderType (NO_DEPTH_TEST) so the candidate panel is never
        // occluded by 3D geometry (sign models, item icons) queued in the same bufferSource.
        graphics.fill(RenderType.guiOverlay(), x1, y1, x2, y2, color);
    }

    public void text(String text, int x, int y, int color) {
        // Use SEE_THROUGH so text is not depth-tested against sign/item 3D geometry.
        Font font = Minecraft.getInstance().font;
        font.drawInBatch(text, (float) x, (float) y, color, false,
            graphics.pose().last().pose(), graphics.bufferSource(),
            Font.DisplayMode.SEE_THROUGH, 0, 15728880);
    }
}
