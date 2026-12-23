package io.github.vanillaideas.client;

import io.github.vanillaideas.belt.ToolBelts;
import java.util.Locale;
import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

public final class ToolBeltSlotFrames {
    private static final Identifier INVENTORY = Identifier.withDefaultNamespace("textures/gui/container/inventory.png");

    private ToolBeltSlotFrames() {}

    private static volatile boolean recolourful;

    static void register() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
            VanillaIdeas.id("belt_slot_frames"), (ResourceManagerReloadListener) resources ->
                recolourful = resources.getResource(INVENTORY).map(resource -> {
                    String id = resource.sourcePackId().toLowerCase(Locale.ROOT);
                    return id.contains("recolourful") || id.contains("recolorful");
                }).orElse(false));
    }

    public static boolean usesRecolourful() {
        return recolourful;
    }

    public static void drawRow(GuiGraphicsExtractor graphics, int x, int y, boolean recolourful) {
        if (recolourful) {
            graphics.blit(GuiPipeline.TEXTURED, INVENTORY, x, y,
                7, 83, ToolBelts.BELT_SLOTS * 18, 18, 256, 256);
            return;
        }

        for (int slot = 0; slot < ToolBelts.BELT_SLOTS; slot++) {
            graphics.blit(GuiPipeline.TEXTURED, INVENTORY, x + slot * 18, y,
                76, 61, 18, 18, 256, 256);
        }
    }
}
