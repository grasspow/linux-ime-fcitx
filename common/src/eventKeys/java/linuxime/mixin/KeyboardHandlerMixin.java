package linuxime.mixin;

import linuxime.FcitxIntegration;
import linuxime.ImeKeyBinding;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void linuxime$key(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (FcitxIntegration.key(event.key(), event.scancode(), action, event.modifiers(),
                ImeKeyBinding.TOGGLE.matches(event))) ci.cancel();
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void linuxime$character(long window, CharacterEvent event, CallbackInfo ci) {
        if (FcitxIntegration.swallowChar()) ci.cancel();
    }
}
