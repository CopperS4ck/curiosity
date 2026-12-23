package io.github.vanillaideas;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Screenshot;

public final class PackProbe implements ClientModInitializer {
    private int ticks;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null || client.getSingleplayerServer() == null) return;
            ticks++;
            String command = switch (ticks) {
                case 40 -> "weather clear";
                case 60 -> "time set 11000";
                case 160 -> "time set 14700";
                case 260 -> "bloodmoon start";
                case 380 -> "bloodmoon stop";
                default -> null;
            };
            if (command != null) {
                var server = client.getSingleplayerServer();
                server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
            }
            if (ticks == 120 || ticks == 220 || ticks == 340 || ticks == 460) {
                Screenshot.grab(client, false);
                LogUtils.getLogger().info("PACK_PROBE tick {} selected packs {}", ticks, client.getResourcePackRepository().getSelectedIds());
            }
        });
    }
}
