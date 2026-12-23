package io.github.vanillaideas.client;

import io.github.vanillaideas.arrow.PouchArrowItem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

record PouchArrowTooltip(PouchArrowItem.PouchTooltip tooltip) implements ClientTooltipComponent {
    private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");

    @Override
    public int getWidth(Font font) {
        return 18 * PouchArrowItem.CAPACITY;
    }

    @Override
    public int getHeight(Font font) {
        return 20;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
        for (int i = 0; i < PouchArrowItem.CAPACITY; i++) {
            int left = x + i * 18;
            graphics.blitSprite(GuiPipeline.TEXTURED, SLOT, left, y, 18, 18);
            if (i < tooltip.contents().size()) {
                graphics.item(tooltip.contents().items().get(i).create(), left + 1, y + 1);
            }
        }
    }
}
