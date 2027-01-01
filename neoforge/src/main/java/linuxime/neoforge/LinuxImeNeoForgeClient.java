package linuxime.neoforge;

import linuxime.FcitxIntegration;
import linuxime.ImeKeyBinding;
import linuxime.ImeLog;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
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
        // Register key mapping on the mod bus (RegisterKeyMappingsEvent is IModBusEvent)
        IEventBus modBus = ModLoadingContext.get().getActiveContainer().getEventBus();
        modBus.register(this);
        // Game-bus events (tick) on the regular NeoForge event bus
        NeoForge.EVENT_BUS.register(this);
    }

    private static void logEnv(String key) {
        String v = System.getenv(key);
        ImeLog.info("env " + key + " = " + (v == null ? "<unset>" : v));
    }

    @SubscribeEvent
    public void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.registerCategory(ImeKeyBinding.CATEGORY);
        event.register(ImeKeyBinding.KEY_TOGGLE);
    }

    @SubscribeEvent
    public void onClientTickPost(ClientTickEvent.Post event) {
        FcitxIntegration.onTick();
    }
}
