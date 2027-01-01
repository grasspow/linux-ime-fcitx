package linuxime.neoforge;

import linuxime.FcitxIntegration;
import linuxime.ImeKeyBinding;
import linuxime.ImeLog;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = LinuxImeNeoForgeClient.MOD_ID, dist = Dist.CLIENT)
public class LinuxImeNeoForgeClient {
    public static final String MOD_ID = "linux_ime_fcitx";

    public LinuxImeNeoForgeClient() {
        ImeLog.info("Linux IME (fcitx5 D-Bus) loading [neoforge]");
        logEnv("XMODIFIERS");
        logEnv("XDG_SESSION_TYPE");
        logEnv("WAYLAND_DISPLAY");
        logEnv("DISPLAY");
        FcitxIntegration.init();
        // Mod-bus event: key mapping registration
        IEventBus modBus = ModLoadingContext.get().getActiveContainer().getEventBus();
        modBus.addListener(this::onRegisterKeyMappings);
        // Game-bus event: per-tick processing
        NeoForge.EVENT_BUS.addListener(this::onClientTickPost);
    }

    private static void logEnv(String key) {
        String v = System.getenv(key);
        ImeLog.info("env " + key + " = " + (v == null ? "<unset>" : v));
    }

    private void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.registerCategory(ImeKeyBinding.CATEGORY);
        event.register(ImeKeyBinding.KEY_TOGGLE);
    }

    private void onClientTickPost(ClientTickEvent.Post event) {
        FcitxIntegration.onTick();
    }
}
