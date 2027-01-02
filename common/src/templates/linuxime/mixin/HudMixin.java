package linuxime.mixin;

import linuxime.FcitxIntegration;
import linuxime.PanelRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class HudMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void linuxime$notice(${graphics} graphics, ${deltaType} delta, CallbackInfo ci) {
        if (Minecraft.getInstance().screen == null) FcitxIntegration.render(new PanelRenderer(graphics));
    }
}
