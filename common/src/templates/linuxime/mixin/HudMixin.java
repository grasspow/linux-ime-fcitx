package linuxime.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class HudMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void linuxime$panel(${deltaType} delta, ${renderExtraParams}boolean bl, CallbackInfo ci) {
        ${hudBody};
    }
}
