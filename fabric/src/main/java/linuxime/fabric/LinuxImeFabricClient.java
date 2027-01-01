package linuxime.fabric;

import linuxime.FcitxIntegration;
import linuxime.ImeLog;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public class LinuxImeFabricClient implements ClientModInitializer {
    public static final String MOD_ID = "linux-ime-fcitx";

    @Override
    public void onInitializeClient() {
        ImeLog.info("Linux IME (fcitx5 D-Bus) loading [fabric]");
        LinuxImeFabricClient.logEnv("XMODIFIERS");
        LinuxImeFabricClient.logEnv("XDG_SESSION_TYPE");
        LinuxImeFabricClient.logEnv("WAYLAND_DISPLAY");
        LinuxImeFabricClient.logEnv("DISPLAY");
        FcitxIntegration.init();
        ClientTickEvents.END_CLIENT_TICK.register(client -> FcitxIntegration.onTick());
    }

    private static void logEnv(String key) {
        String v = System.getenv(key);
        ImeLog.info("env " + key + " = " + (v == null ? "<unset>" : v));
    }
}
