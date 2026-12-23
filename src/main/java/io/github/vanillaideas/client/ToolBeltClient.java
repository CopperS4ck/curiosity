package io.github.vanillaideas.client;

import io.github.vanillaideas.belt.ToolBelts;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.lang.reflect.Field;

/**
 * Integrates Tool Belt's Spyglass slot with Spyglass Improvements hotkey (Zoomify already works via InventoryMixin).
 */
@Environment(EnvType.CLIENT)
public final class ToolBeltClient {
    private static Field useSpyglassField;
    private static KeyMapping spyglassKey;
    private static Field forceSpyglassField;
    private static boolean beltActivatedSpyglass;

    private ToolBeltClient() {}

    public static void register() {
        if (!FabricLoader.getInstance().isModLoaded("spyglass_improvements")) {
            return;
        }
        try {
            Class<?> cls = Class.forName("me.juancarloscp52.spyglass_improvements.client.SpyglassImprovementsClient");
            useSpyglassField = cls.getField("useSpyglass");
            forceSpyglassField = cls.getField("force_spyglass");
        } catch (ReflectiveOperationException ignored) {
            return;
        }

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Player player = client.player;
            try {
                boolean pressed = player != null && client.gui.screen() == null;
                if (pressed) {
                    // The other mod can register its key after this initializer.
                    if (spyglassKey == null) spyglassKey = (KeyMapping) useSpyglassField.get(null);
                    pressed = spyglassKey != null && spyglassKey.isDown();
                }
                if (!pressed && !beltActivatedSpyglass) return;

                boolean forced = forceSpyglassField.getBoolean(null);
                if (pressed && !player.getMainHandItem().is(Items.SPYGLASS)
                        && !player.getOffhandItem().is(Items.SPYGLASS) && ToolBelts.hasSpyglass(player)) {
                    if (!forced) {
                        forceSpyglassField.setBoolean(null, true);
                        player.playSound(SoundEvents.SPYGLASS_USE, 1.0F, 1.0F);
                        beltActivatedSpyglass = true;
                    }
                } else if (beltActivatedSpyglass) {
                    beltActivatedSpyglass = false;
                    if (forced) {
                        forceSpyglassField.setBoolean(null, false);
                        if (player != null) player.playSound(SoundEvents.SPYGLASS_STOP_USING, 1.0F, 1.0F);
                    }
                }
            } catch (IllegalAccessException ignored) {
            }
        });
    }
}
