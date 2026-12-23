package io.github.vanillaideas.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.belt.ToolBelts;
import io.github.vanillaideas.quiver.Quivers;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;

/**
 * Slot-Cycler style vertical 3-slot HUD to the left of the hotbar.
 * Uses native vanilla hotbar sprites (`hud/hotbar_offhand_left` + `hud/hotbar_selection`)
 * with subtle smooth fade/slide animation when pressing ALT while wearing a Quiver.
 */
@Environment(EnvType.CLIENT)
public final class QuiverHud {
    private static final Identifier HOTBAR_OFFHAND_LEFT = Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final Identifier HOTBAR_SELECTION = Identifier.withDefaultNamespace("hud/hotbar_selection");
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(VanillaIdeas.id("main"));
    private static final int DISPLAY_DURATION_TICKS = 45;

    private static KeyMapping cycleKey;
    private static int displayTicks;
    private static float prevAnim;
    private static float anim;

    private QuiverHud() {}

    static KeyMapping cycleKey() {
        return cycleKey;
    }

    public static void register() {
        cycleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.vanilla_ideas.quiver_cycle",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_LALT,
            CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            prevAnim = anim;
            if (client.player == null || client.isPaused()) {
                displayTicks = 0;
                anim = 0.0F;
                prevAnim = 0.0F;
                return;
            }
            boolean pressed = cycleKey.consumeClick();
            if (!pressed && displayTicks == 0 && anim == 0F) return;
            ItemStack quiver = QuiverLayer.displayQuiver(client.player, ToolBelts.getEquippedBelt(client.player));
            if (quiver.isEmpty()) {
                while (cycleKey.consumeClick()) {}
                displayTicks = 0;
                anim = Math.max(0.0F, anim - 0.25F);
                return;
            }
            while (pressed) {
                pressed = cycleKey.consumeClick();
                displayTicks = DISPLAY_DURATION_TICKS;
                if (Quivers.contents(quiver).size() > 1) {
                    ClientPlayNetworking.send(new Quivers.CyclePayload(1));
                }
            }
            if (displayTicks > 0) {
                displayTicks--;
                anim = Math.min(1.0F, anim + 0.25F);
            } else {
                anim = Math.max(0.0F, anim - 0.18F);
            }
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, VanillaIdeas.id("quiver_hud"), QuiverHud::render);
    }

    private static void render(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden()) {
            return;
        }
        float t = Mth.lerp(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), prevAnim, anim);
        if (t <= 0.01F) {
            return;
        }
        ItemStack quiver = QuiverLayer.displayQuiver(mc.player, ToolBelts.getEquippedBelt(mc.player));
        if (quiver.isEmpty()) {
            return;
        }

        float eased = 1.0F - (1.0F - t) * (1.0F - t);
        int alphaColor = ARGB.white(eased);
        int slideX = Math.round((1.0F - eased) * 8.0F);
        boolean drawItems = eased >= 0.2F;

        BundleContents contents = Quivers.contents(quiver);
        int size = contents.size();
        int sel = size > 0 ? Quivers.selectedIndex(quiver) : 0;

        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();
        boolean offhandLeft = mc.player.getMainArm() == HumanoidArm.RIGHT && !mc.player.getOffhandItem().isEmpty();
        int slotWidth = 22;
        int slotStep = 20;
        int hotbarLeft = guiW / 2 - 91 - (offhandLeft ? 29 : 0);
        int baseX = hotbarLeft - slotStep - slotWidth + slideX;
        int topY = guiH - slotWidth - 2 * slotStep;

        ItemStack prevStack = drawItems && size >= 3 ? contents.items().get(Math.floorMod(sel - 1, size)).create() : ItemStack.EMPTY;
        ItemStack currStack = drawItems && size >= 1 ? contents.items().get(sel).create() : ItemStack.EMPTY;
        ItemStack nextStack = drawItems && size >= 2 ? contents.items().get(Math.floorMod(sel + 1, size)).create() : ItemStack.EMPTY;

        // Draw 3 vertical hotbar slots (22x22 each, 20px step) and native 24x23 selection frame on center
        drawSlot(graphics, mc, baseX, topY, prevStack, alphaColor, drawItems, false);
        drawSlot(graphics, mc, baseX, topY + 2 * slotStep, nextStack, alphaColor, drawItems, false);
        drawSlot(graphics, mc, baseX, topY + slotStep, currStack, alphaColor, drawItems, true);
    }

    private static void drawSlot(
        GuiGraphicsExtractor graphics, Minecraft mc, int x, int y,
        ItemStack stack, int color, boolean drawItems, boolean selected
    ) {
        graphics.blitSprite(GuiPipeline.TEXTURED, HOTBAR_OFFHAND_LEFT, 29, 24, 0, 1, x, y, 22, 22, color);
        if (drawItems && !stack.isEmpty()) {
            graphics.item(stack, x + 3, y + 3);
            graphics.itemDecorations(mc.font, stack, x + 3, y + 3);
        }
        if (selected) {
            graphics.blitSprite(GuiPipeline.TEXTURED, HOTBAR_SELECTION, x - 1, y - 1, 24, 23, color);
        }
    }
}
