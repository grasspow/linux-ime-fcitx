package linuxime.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(GameRenderer.class)
public abstract class HudMixin {
    @Inject(method = ${hudMethod},
            at = @At(value = ${hudAtValue}),
            locals = LocalCapture.CAPTURE_FAILSOFT)
    private void linuxime$panel(${hudSig}) {
        ${hudBody};
    }
}
