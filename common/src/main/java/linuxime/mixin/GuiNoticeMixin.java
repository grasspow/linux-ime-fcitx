package linuxime.mixin;

import linuxime.FcitxIntegration;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiNoticeMixin {
    // At the end of GUI extraction, even when there is no Screen. Optional on older clients.
    @Inject(method = "applyCursor", at = @At("HEAD"), require = 0)
    private void linuxime$renderHudNotice(CallbackInfo ci) {
        FcitxIntegration.renderHudNotice((GuiGraphicsExtractor)(Object)this);
    }
}
