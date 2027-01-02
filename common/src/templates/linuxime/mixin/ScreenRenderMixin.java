package linuxime.mixin;

import linuxime.FcitxIntegration;
import linuxime.PanelRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Merged into HudMixin (GameRenderer.render TAIL). This file is kept for build scaffolding
// but generates no injection; the actual rendering is done entirely in HudMixin.
@Mixin(GameRenderer.class)
public abstract class ScreenRenderMixin {
}
