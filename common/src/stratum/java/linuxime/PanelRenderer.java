package linuxime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.GameRenderer;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/**
 * PanelRenderer for 1.21.6+ (stratum / RenderPipeline era).
 *
 * We reuse the GameRenderer's own GuiRenderState instance so that nextStratum()
 * inserts a new layer above all prior GUI strata (Screen, HUD, overlays).
 * The state is shared with GameRenderer and will be submitted at frame end.
 */
public record PanelRenderer(GuiGraphics graphics) implements GamePanel {

    public void fill(int x1, int y1, int x2, int y2, int color) {
        graphics.fill(x1, y1, x2, y2, color);
    }

    public void text(String text, int x, int y, int color) {
        // SEE_THROUGH disables the depth test so the panel text always renders
        // above items and any other geometry in the depth buffer.
        Minecraft.getInstance().font.drawInBatch(
            text, x, y, color, false,
            graphics.pose().last().pose(),
            graphics.bufferSource(),
            net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH,
            0, 0xF000F0);
    }

    public static PanelRenderer create() {
        Minecraft mc = Minecraft.getInstance();
        GuiRenderState state = getGuiRenderState(mc.gameRenderer);
        if (state == null) return null;
        // Advance one stratum so our draws land above all prior GUI content.
        state.nextStratum();
        GuiGraphics g = newGuiGraphics(mc, state);
        return g == null ? null : new PanelRenderer(g);
    }

    private static GuiRenderState getGuiRenderState(GameRenderer gr) {
        try {
            for (Field f : GameRenderer.class.getDeclaredFields()) {
                if (f.getType() == GuiRenderState.class) {
                    f.setAccessible(true);
                    return (GuiRenderState) f.get(gr);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static GuiGraphics newGuiGraphics(Minecraft mc, GuiRenderState state) {
        try {
            // 1.21.6–1.21.10: GuiGraphics(Minecraft, GuiRenderState)
            // 1.21.11+:       GuiGraphics(Minecraft, GuiRenderState, int, int)
            for (Constructor<?> c : GuiGraphics.class.getConstructors()) {
                Class<?>[] p = c.getParameterTypes();
                if (p.length == 2 && p[1] == GuiRenderState.class) {
                    return (GuiGraphics) c.newInstance(mc, state);
                }
                if (p.length == 4 && p[1] == GuiRenderState.class) {
                    int w = mc.getWindow().getGuiScaledWidth();
                    int h = mc.getWindow().getGuiScaledHeight();
                    return (GuiGraphics) c.newInstance(mc, state, w, h);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }
}
