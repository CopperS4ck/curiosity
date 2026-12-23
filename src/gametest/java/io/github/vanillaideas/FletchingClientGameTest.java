package io.github.vanillaideas;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.arrow.PouchArrowItem;
import io.github.vanillaideas.bracer.Bracers;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import io.github.vanillaideas.client.FletchingRecipeBookComponent;
import io.github.vanillaideas.client.FletchingScreen;
import io.github.vanillaideas.fletching.Fletching;
import io.github.vanillaideas.fletching.FletchingMenu;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.recipebook.SearchRecipeBookCategory;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("UnstableApiUsage")
public final class FletchingClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            var table = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var pos = player.blockPosition().relative(player.getDirection(), 2);
                player.level().setBlockAndUpdate(pos, Blocks.FLETCHING_TABLE.defaultBlockState());
                player.getInventory().setItem(1, new ItemStack(ModArrows.GALE));
                player.getInventory().setItem(2, new ItemStack(ModArrows.EXPLOSIVE));
                player.getInventory().setItem(3, new ItemStack(ModArrows.TORCH));
                player.getInventory().setItem(4, new ItemStack(ModArrows.PRISMARINE));
                player.getInventory().setItem(5, new ItemStack(ModArrows.POUCH));
                player.getInventory().setItem(6, new ItemStack(ModArrows.SLIME));
                player.getInventory().setItem(7, new ItemStack(Items.DIAMOND, 3));
                player.getInventory().setItem(8, new ItemStack(Items.IRON_SWORD));
                player.getInventory().setItem(9, new ItemStack(Items.FEATHER, 8));
                player.getInventory().setItem(10, new ItemStack(Items.STICK, 8));
                player.getInventory().setItem(11, new ItemStack(Items.FLINT, 8));
                player.getInventory().setItem(12, new ItemStack(Items.TNT, 4));
                return pos;
            });

            context.waitFor(client -> client.level.getBlockState(table).is(Blocks.FLETCHING_TABLE));
            context.runOnClient(client -> {
                var itemCtx = Item.TooltipContext.of(client.level);
                for (Item item : new Item[]{
                    ModArrows.GALE, ModArrows.EXPLOSIVE, ModArrows.TORCH,
                    ModArrows.PRISMARINE, ModArrows.POUCH, ModArrows.SLIME, Bracers.GOLDEN_BRACER
                }) {
                    var lines = new ItemStack(item).getTooltipLines(itemCtx, client.player, TooltipFlag.Default.NORMAL);
                    if (lines.size() < 3) {
                        throw new AssertionError("Missing tooltip lines for " + item);
                    }
                    for (int idx = 1; idx <= 2; idx++) {
                        Component line = lines.get(idx);
                        var style = line.getStyle();
                        if (line.getString().startsWith("tooltip.vanilla_ideas.")
                            || style.getColor() == null || style.getColor().getValue() != 0xAAAAAA
                            || style.isItalic()) {
                            throw new AssertionError("Tooltip format mismatch on " + item + ": " + line.getString());
                        }
                    }
                }
            });
            context.runOnClient(client -> client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(table).add(0, 0.5, 0), Direction.UP, table, false)));
            context.waitForScreen(FletchingScreen.class);
            var explosiveDisplayId = context.computeOnClient(client -> {
                var screen = (FletchingScreen) client.gui.screen();
                screen.children().stream()
                    .filter(ImageButton.class::isInstance)
                    .map(ImageButton.class::cast)
                    .findFirst()
                    .orElseThrow()
                    .onPress(new net.minecraft.client.input.MouseButtonInfo(0, 0));
                var book = screen.children().stream()
                    .filter(FletchingRecipeBookComponent.class::isInstance)
                    .map(FletchingRecipeBookComponent.class::cast)
                    .findFirst()
                    .orElseThrow();
                if (!book.isVisible()) {
                    throw new AssertionError("Fletching recipe book button must toggle visibility");
                }
                var collections = client.player.getRecipeBook().getCollection(Fletching.BOOK_CATEGORY);
                if (collections.isEmpty()) {
                    throw new AssertionError("Fletching category must populate unlocked arrow recipes");
                }
                for (var col : client.player.getRecipeBook().getCollection(SearchRecipeBookCategory.CRAFTING)) {
                    for (var entry : col.getRecipes()) {
                        if (entry.display().craftingStation() instanceof net.minecraft.world.item.crafting.display.SlotDisplay.ItemSlotDisplay station
                            && station.item().value() == Items.FLETCHING_TABLE) {
                            throw new AssertionError("Fletching recipe leaked into workbench recipe book");
                        }
                    }
                }
                ContextMap slotCtx = SlotDisplayContext.fromLevel(client.level);
                var searchHits = client.getConnection().searchTrees().recipes().search("explosive");
                net.minecraft.world.item.crafting.display.RecipeDisplayId explosiveId = null;
                net.minecraft.world.item.crafting.display.RecipeDisplayId arrowId = null;
                for (var col : collections) {
                    for (var entry : col.getRecipes()) {
                        if (entry.display().craftingStation() instanceof net.minecraft.world.item.crafting.display.SlotDisplay.ItemSlotDisplay station
                            && station.item().value() != Items.FLETCHING_TABLE) {
                            throw new AssertionError("Non-fletching recipe leaked into fletching book");
                        }
                        if (entry.resultItems(slotCtx).stream().anyMatch(s -> s.is(ModArrows.EXPLOSIVE))) {
                            explosiveId = entry.id();
                            if (!col.isCraftable(explosiveId)) {
                                throw new AssertionError("Explosive Arrow should be craftable with inventory items");
                            }
                            if (!searchHits.contains(col)) {
                                throw new AssertionError("Recipe search tree did not match Explosive Arrow");
                            }
                        }
                        if (entry.resultItems(slotCtx).stream().anyMatch(s -> s.is(Items.ARROW))) {
                            arrowId = entry.id();
                        }
                        if (entry.resultItems(slotCtx).stream().anyMatch(s -> s.is(ModArrows.GALE))) {
                            throw new AssertionError("Undiscovered Gale Arrow must stay locked without breeze rod");
                        }
                    }
                }
                if (explosiveId == null || arrowId == null) {
                    throw new AssertionError("Unlocked Arrow/Explosive recipes missing in fletching collections");
                }
                return new net.minecraft.world.item.crafting.display.RecipeDisplayId[]{explosiveId, arrowId};
            });
            context.takeScreenshot("fletching-recipe-book");

            // Unlock Gale Arrow by picking up/holding breeze_rod, then remove it so Gale is known but missing an ingredient.
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                player.getInventory().setItem(13, new ItemStack(Items.BREEZE_ROD, 1));
            });
            context.waitFor(client -> client.player.getInventory().getItem(13).is(Items.BREEZE_ROD));
            context.waitTicks(2);
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                player.getInventory().setItem(13, ItemStack.EMPTY);
            });
            context.waitFor(client -> client.player.getInventory().getItem(13).isEmpty());
            context.waitTicks(2);
            var galeId = context.computeOnClient(client -> {
                ContextMap slotCtx = SlotDisplayContext.fromLevel(client.level);
                for (var col : client.player.getRecipeBook().getCollection(Fletching.BOOK_CATEGORY)) {
                    for (var entry : col.getRecipes()) {
                        if (entry.resultItems(slotCtx).stream().anyMatch(s -> s.is(ModArrows.GALE))) {
                            if (col.isCraftable(entry.id())) {
                                throw new AssertionError("Gale Arrow must not be craftable without breeze rod");
                            }
                            return entry.id();
                        }
                    }
                }
                throw new AssertionError("Gale Arrow failed to unlock after receiving breeze rod");
            });

            context.runOnClient(client -> client.gameMode.handlePlaceRecipe(
                client.player.containerMenu.containerId, galeId, false));
            context.waitTicks(2);
            context.takeScreenshot("fletching-ghost-recipe");

            // Single-click placement for Explosive Arrow.
            context.runOnClient(client -> client.gameMode.handlePlaceRecipe(
                client.player.containerMenu.containerId, explosiveDisplayId[0], false));
            context.waitFor(client -> client.player.containerMenu.getSlot(3).getItem().is(ModArrows.EXPLOSIVE));

            // Shift+click (useMaxItems=true) placement for Vanilla Arrow uses all remaining sticks/flints.
            context.runOnClient(client -> client.gameMode.handlePlaceRecipe(
                client.player.containerMenu.containerId, explosiveDisplayId[1], true));
            context.waitFor(client -> client.player.containerMenu.getSlot(3).getItem().is(Items.ARROW)
                && client.player.containerMenu.getSlot(0).getItem().getCount() > 1);
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var menu = (FletchingMenu) player.containerMenu;
                for (int i = 0; i < 3; i++) {
                    ItemStack stack = menu.getSlot(i).getItem().copy();
                    menu.getSlot(i).set(ItemStack.EMPTY);
                    player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
                }
            });
            context.waitFor(client -> client.player.containerMenu.getSlot(3).getItem().isEmpty());
            context.runOnClient(client -> {
                var screen = (FletchingScreen) client.gui.screen();
                screen.children().stream()
                    .filter(ImageButton.class::isInstance)
                    .map(ImageButton.class::cast)
                    .findFirst()
                    .orElseThrow()
                    .onPress(new net.minecraft.client.input.MouseButtonInfo(0, 0));
            });
            context.takeScreenshot("fletching-empty");

            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var menu = (FletchingMenu) player.containerMenu;
                menu.getSlot(0).set(new ItemStack(Items.FEATHER, 2));
                menu.getSlot(1).set(new ItemStack(Items.STICK, 2));
                menu.getSlot(2).set(new ItemStack(Items.FLINT, 2));
            });
            context.waitFor(client -> client.player.containerMenu.getSlot(3).getItem().getCount() == 8);
            context.takeScreenshot("fletching-result");
            context.runOnClient(client -> client.gameMode.handleContainerInput(client.player.containerMenu.containerId,
                3, 0, ContainerInput.QUICK_MOVE, client.player));
            world.getServer().waitFor(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                return player.containerMenu.getSlot(0).getItem().isEmpty() && player.getInventory().countItem(Items.ARROW) == 16;
            }, 100);
            context.waitFor(client -> client.player.containerMenu.getSlot(3).getItem().isEmpty()
                && client.player.getInventory().countItem(Items.ARROW) == 16);
            context.runOnClient(client -> client.player.closeContainer());
            context.waitFor(client -> client.player.containerMenu == client.player.inventoryMenu);
            context.getInput().pressKey(options -> options.keyInventory);
            context.waitForScreen(InventoryScreen.class);
            context.runOnClient(client -> {
                int id = client.player.inventoryMenu.containerId;
                for (int slot : new int[]{43, 41, 43, 44, 41}) {
                    client.gameMode.handleContainerInput(id, slot, 0, ContainerInput.PICKUP, client.player);
                }
            });
            world.getServer().waitFor(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                return PouchArrowItem.contents(player.getInventory().getItem(5)).size() == 2;
            }, 100);
            context.waitFor(client -> PouchArrowItem.contents(client.player.getInventory().getItem(5)).size() == 2);
            var cursor = context.computeOnClient(client -> {
                var window = client.getWindow();
                int x = (window.getGuiScaledWidth() - 176) / 2 + 16 + 5 * 18;
                int y = (window.getGuiScaledHeight() - 166) / 2 + 150;
                return new double[]{x * (double) window.getScreenWidth() / window.getGuiScaledWidth(),
                    y * (double) window.getScreenHeight() / window.getGuiScaledHeight()};
            });
            context.getInput().setCursorPos(cursor[0], cursor[1]);
            context.waitTicks(2);
            context.takeScreenshot("pouch-arrow-tooltip");
            context.getInput().pressKey(options -> options.keyInventory);
            String emptyParticles = context.computeOnClient(client -> {
                client.particleEngine.clearParticles();
                return client.particleEngine.countParticles();
            });
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var start = player.position();
                player.snapTo(start.x, start.y, start.z, 0, 0);
                var wall = player.blockPosition().above().south(3);
                player.level().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                player.level().setBlockAndUpdate(wall.west(), Blocks.STONE.defaultBlockState());
                player.level().setBlockAndUpdate(wall.east(), Blocks.STONE.defaultBlockState());
                var bow = new ItemStack(Items.BOW);
                player.setItemInHand(InteractionHand.MAIN_HAND, bow);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModArrows.EXPLOSIVE));
                if (!((BowItem) bow.getItem()).releaseUsing(bow, player.level(), player, bow.getUseDuration(player) - 20)) {
                    throw new AssertionError("Could not fire the explosive arrow");
                }
            });
            context.waitFor(client -> !client.particleEngine.countParticles().equals(emptyParticles));
        }
    }
}
