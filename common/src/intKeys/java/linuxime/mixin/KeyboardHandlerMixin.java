package linuxime.mixin;

import linuxime.FcitxIntegration;
import linuxime.ImeKeyBinding;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void linuxime$key(long window, int key, int scan, int action, int mods, CallbackInfo ci) {
        if (FcitxIntegration.key(key, scan, action, mods, ImeKeyBinding.TOGGLE.matches(key, scan))) ci.cancel();
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void linuxime$character(long window, int codepoint, int mods, CallbackInfo ci) {
        if (FcitxIntegration.swallowChar()) ci.cancel();
    }
}
