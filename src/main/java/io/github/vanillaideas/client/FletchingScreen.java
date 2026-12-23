package io.github.vanillaideas.client;

import io.github.vanillaideas.fletching.FletchingMenu;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.mixin.client.ContainerScreenAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public final class FletchingScreen extends AbstractRecipeBookScreen<FletchingMenu> {
    private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");
    private static final Identifier[] HINTS = {
        VanillaIdeas.id("container/fletching/feather"),
        VanillaIdeas.id("container/fletching/stick"),
        VanillaIdeas.id("container/fletching/flint")
    };
    private final FletchingRecipeBookComponent recipeBook;

    public FletchingScreen(FletchingMenu menu, Inventory inventory, Component title) {
        this(menu, inventory, title, new FletchingRecipeBookComponent(menu));
    }

    private FletchingScreen(FletchingMenu menu, Inventory inventory, Component title, FletchingRecipeBookComponent recipeBook) {
        super(menu, recipeBook, inventory, title);
        this.recipeBook = recipeBook;
        ((ContainerScreenAccessor) (Object) this).vanillaIdeas$setImageHeight(182);
        this.inventoryLabelY = 88;
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor graphics) {
        super.extractSlots(graphics);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        for (int index = 0; index < HINTS.length; index++) {
            Slot slot = menu.getSlot(index);
            if (slot.isActive() && !slot.hasItem() && !recipeBook.hasPreview(slot)) {
                graphics.blitSprite(GuiPipeline.TEXTURED, HINTS[index], slot.x, slot.y, 16, 16);
            }
        }
    }

    @Override
    protected ScreenPosition getRecipeBookButtonPosition() {
        return new ScreenPosition(leftPos + 14, topPos + 29);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        int x = leftPos;
        int y = topPos;
        graphics.fill(x + 1, y, x + 175, y + 182, 0xFF000000);
        graphics.fill(x, y + 1, x + 176, y + 181, 0xFF000000);
        graphics.fill(x + 1, y + 1, x + 175, y + 181, 0xFF555555);
        graphics.fill(x + 1, y + 1, x + 173, y + 179, 0xFFFFFFFF);
        graphics.fill(x + 3, y + 3, x + 173, y + 179, 0xFFC6C6C6);

        for (int index = 0; index < menu.slots.size(); index++) {
            var slot = menu.getSlot(index);
            if (index == 3) {
                int resultX = x + slot.x - 5;
                int resultY = y + slot.y - 5;
                graphics.fill(resultX, resultY, resultX + 26, resultY + 26, 0xFFFFFFFF);
                graphics.fill(resultX, resultY, resultX + 25, resultY + 25, 0xFF373737);
                graphics.fill(resultX + 1, resultY + 1, resultX + 25, resultY + 25, 0xFF8B8B8B);
            } else {
                graphics.blitSprite(GuiPipeline.TEXTURED, SLOT, x + slot.x - 1, y + slot.y - 1, 18, 18);
            }
        }
        // These pieces belong to the fletching layout; crafting-table atlases can move them.
        int arrowX = x + 96;
        int arrowY = y + 44;
        int arrowColor = 0xFF8B8B8B;
        graphics.fill(arrowX, arrowY + 5, arrowX + 17, arrowY + 13, arrowColor);
        for (int row = 0; row < 18; row++) {
            int width = Math.min(row, 17 - row) + 1;
            graphics.fill(arrowX + 16, arrowY + row, arrowX + 16 + width, arrowY + row + 1, arrowColor);
        }
    }
}
