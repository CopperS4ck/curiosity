package io.github.vanillaideas.client;

import io.github.vanillaideas.quiver.QuiverItem;
import io.github.vanillaideas.quiver.Quivers;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;

/** Renders the 3 arrow slots in the Quiver tooltip with the active slot highlighted. */
@Environment(EnvType.CLIENT)
public record QuiverTooltipComponent(QuiverItem.QuiverTooltip tooltip) implements ClientTooltipComponent {
    private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");
    private static final Identifier SELECTED_RING = Identifier.withDefaultNamespace("hud/hotbar_selection");

    @Override
    public int getWidth(Font font) {
        return 18 * Quivers.MAX_STACKS + 4;
    }

    @Override
    public int getHeight(Font font) {
        return 22;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
        BundleContents contents = tooltip.contents();
        int sel = contents.isEmpty() ? -1 : Math.clamp(tooltip.selected(), 0, contents.size() - 1);
        for (int i = 0; i < Quivers.MAX_STACKS; i++) {
            int left = x + i * 18;
            graphics.blitSprite(GuiPipeline.TEXTURED, SLOT, left, y + 1, 18, 18);
            if (i < contents.size()) {
                ItemStack stack = contents.items().get(i).create();
                graphics.item(stack, left + 1, y + 2);
                graphics.itemDecorations(font, stack, left + 1, y + 2);
            }
            if (i == sel) {
                graphics.blitSprite(GuiPipeline.TEXTURED, SELECTED_RING, left - 3, y - 2, 24, 23);
            }
        }
    }
}
