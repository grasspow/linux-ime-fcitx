package linuxime;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiComponent;

public record PanelRenderer(PoseStack pose) implements GamePanel {
    public void fill(int x1, int y1, int x2, int y2, int z, int color) {
        GuiComponent.fill(pose, x1, y1, x2, y2, z, color);
    }

    public void text(String text, int x, int y, int color) {
        // Translate z to 400 so that text sits at the same depth as fill() (z=400),
        // passing the depth test (LEQUAL: 400 <= 400).
        pose.pushPose();
        pose.translate(0, 0, 450);
        Minecraft.getInstance().font.drawShadow(pose, text, x, y, color);
        pose.popPose();
    }

    /** In 1.19.4 the PoseStack is from the active render frame; no extra flush needed. */
    public static PanelRenderer create() {
        return new PanelRenderer(new PoseStack());
    }
}
