package linuxime.mixin;

import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractSignEditScreen.class)
public interface SignAccessor {
    @Accessor("signField") TextFieldHelper linuxime$field();
    @Accessor("messages") String[] linuxime$messages();
    @Accessor("line") int linuxime$line();
}
