package linuxime.mixin;

import java.util.Arrays;
import linuxime.ImeKeyBinding;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Options.class)
public abstract class OptionsMixin {
    @Shadow @Final @Mutable public KeyMapping[] keyMappings;

    // Inject before options.txt is parsed. Some loaders invoke load more than once.
    @Inject(method = "load()V", at = @At("HEAD"))
    private void linuxime$register(CallbackInfo ci) {
        for (KeyMapping mapping : keyMappings) if (mapping == ImeKeyBinding.TOGGLE) return;
        keyMappings = Arrays.copyOf(keyMappings, keyMappings.length + 1);
        keyMappings[keyMappings.length - 1] = ImeKeyBinding.TOGGLE;
    }
}
