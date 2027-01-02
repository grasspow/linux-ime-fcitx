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
    // Inject at TAIL of Screen.renderWithTooltip so we get the live GuiGraphics
    // that already has the correct projection matrix set up for GUI coordinates.
    // We call disableScissor() first so creative-inventory and other scissored
    // screens cannot clip the candidate panel.
    @Inject(method = "${screenRender}", at = @At("TAIL"))
    private void linuxime$panel(${graphics} graphics, int mx, int my, float delta, CallbackInfo ci) {
        ${disableScissor}FcitxIntegration.render(new PanelRenderer(graphics), false);
    }
}
