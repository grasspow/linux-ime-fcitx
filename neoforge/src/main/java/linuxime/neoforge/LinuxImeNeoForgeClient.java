package linuxime.neoforge;

import linuxime.FcitxIntegration;
import linuxime.ImeLog;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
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
        NeoForge.EVENT_BUS.register(this);
    }

    private static void logEnv(String key) {
        String v = System.getenv(key);
        ImeLog.info("env " + key + " = " + (v == null ? "<unset>" : v));
    }

    @SubscribeEvent
    private void onClientTickPost(ClientTickEvent.Post event) {
        FcitxIntegration.onTick();
    }
}
