package linuxime;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;

public record PanelRenderer(PoseStack pose) implements GamePanel {
    public void fill(int x1, int y1, int x2, int y2, int color) {
        GuiComponent.fill(pose, x1, y1, x2, y2, color);
    }

    public void text(String text, int x, int y, int color) {
        // SEE_THROUGH disables the depth test so the panel text always renders
        // above items and any other geometry in the depth buffer.
        Minecraft mc = Minecraft.getInstance();
        mc.font.drawInBatch(
            text, x, y, color, false,
            pose.last().pose(),
            mc.renderBuffers().bufferSource(),
            Font.DisplayMode.SEE_THROUGH,
            0, 0xF000F0);
    }

    /** In 1.19.4 the PoseStack is from the active render frame; no extra flush needed. */
    public static PanelRenderer create() {
        return new PanelRenderer(new PoseStack());
    }
}
