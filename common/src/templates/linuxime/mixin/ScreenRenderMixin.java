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
    @Inject(method = "${screenRender}", at = @At("TAIL"))
    private void linuxime$panel(${graphics} graphics, int x, int y, float delta, CallbackInfo ci) {
        FcitxIntegration.render(new PanelRenderer(graphics));
    }
}
