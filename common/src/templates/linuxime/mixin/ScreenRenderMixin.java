package linuxime.mixin;

import linuxime.FcitxIntegration;
import linuxime.PanelRenderer;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenRenderMixin {
    // Inject at TAIL of Screen.renderWithTooltip.  The GUI projection matrix is
    // still active at this point (GameRenderer has not yet run its teardown).
    // We create a fresh PanelRenderer (new GuiGraphics / PoseStack) so it carries
    // no scissor state from the host screen – creative-inventory and any other
    // scissored screen cannot clip the candidate panel.  flush() is called by
    // FcitxIntegration.render(panel) (the flush=true overload).
    // Use the screen's own GuiGraphics directly, exactly like tooltip rendering does.
    // At renderWithTooltip TAIL the screen has balanced its own scissor calls, so
    // the scissor stack is empty and we never need to call disableScissor().
    // flush=false: the outer GameRenderer call flushes the buffer after we return.
    @Inject(method = "${screenRender}", at = @At("TAIL"))
    private void linuxime$panel(${graphics} graphics, int mx, int my, float delta, CallbackInfo ci) {
        FcitxIntegration.render(new PanelRenderer(graphics), false);
    }
}
