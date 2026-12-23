package io.github.vanillaideas.bracer;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.client.BracerLayer;
import net.minecraft.client.renderer.entity.PiglinRenderer;
import net.minecraft.client.renderer.entity.state.PiglinRenderState;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.creativetab.v1.FabricCreativeModeInventoryScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

@SuppressWarnings("UnstableApiUsage")
public final class BracerClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            forceDefaultSkin(context, 15); // Wide Steve
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                player.setMainArm(HumanoidArm.RIGHT);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Bracers.GOLDEN_BRACER));
                player.snapTo(player.getX(), player.getY(), player.getZ(), 0, 0);
            });
            context.waitFor(client -> client.player.getOffhandItem().is(Bracers.GOLDEN_BRACER));
            context.waitTicks(10);
            context.takeScreenshot("bracer-first-person-idle");

            context.getInput().holdKey(options -> options.keyUse);
            context.waitFor(client -> client.player.isUsingItem() && client.player.isBlocking());
            context.takeScreenshot("bracer-first-person-guard");
            context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            context.waitTicks(3);
            context.takeScreenshot("bracer-third-person-guard");
            context.getInput().releaseKey(options -> options.keyUse);
            context.waitFor(client -> !client.player.isUsingItem());

            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            });
            context.waitFor(client -> client.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE));
            context.waitTicks(2);
            context.takeScreenshot("bracer-third-person-armored");

            forceDefaultSkin(context, 0); // Slim Alex
            context.waitTicks(2);
            context.takeScreenshot("bracer-third-person-slim-armored");
            context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
            context.getInput().holdKey(options -> options.keyUse);
            context.waitFor(client -> client.player.isUsingItem() && client.player.isBlocking());
            context.takeScreenshot("bracer-first-person-slim-armored-guard");
            context.getInput().releaseKey(options -> options.keyUse);
            context.waitFor(client -> !client.player.isUsingItem());
            context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));

            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bracers.GOLDEN_BRACER));
                player.setGameMode(GameType.CREATIVE);
            });
            context.waitFor(client -> client.player.getAbilities().instabuild
                && client.player.getMainHandItem().is(Bracers.GOLDEN_BRACER) && client.player.getOffhandItem().isEmpty());
            context.waitTicks(4);
            context.takeScreenshot("bracer-third-person-mainhand");

            context.getInput().pressKey(options -> options.keyInventory);
            context.waitForScreen(CreativeModeInventoryScreen.class);
            context.runOnClient(client -> {
                var tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(VanillaIdeas.id("items"));
                if (tab == null || tab.getDisplayItems().size() != 11 || !tab.getIconItem().is(VanillaIdeas.VENOM_FANG)
                    || tab.getDisplayItems().stream().noneMatch(stack -> stack.is(Bracers.GOLDEN_BRACER))) {
                    throw new AssertionError("The Vanilla ideas tab must contain eight mod items and three enchanted books");
                }
                var screen = (FabricCreativeModeInventoryScreen) client.gui.screen();
                screen.setSelectedTab(tab);
                if (screen.getSelectedTab() != tab) {
                    throw new AssertionError("The Vanilla ideas tab must be selectable on its Fabric page");
                }
                client.gui.toastManager().clear();
            });
            context.waitTicks(2);
            context.takeScreenshot("vanilla-ideas-creative-tab");
            context.getInput().pressKey(options -> options.keyInventory);
            context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
            int bruteId = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var brute = EntityTypes.PIGLIN_BRUTE.create(player.level(), EntitySpawnReason.COMMAND);
                brute.snapTo(player.getX(), player.getY(), player.getZ() + 2.5, 180, 0);
                brute.setYHeadRot(180);
                brute.setYBodyRot(180);
                brute.setNoAi(true);
                player.level().addFreshEntity(brute);
                return brute.getId();
            });
            context.getInput().lookAt(0.0F, 0.0F);
            context.waitFor(client -> client.level.getEntity(bruteId) instanceof PiglinBrute);
            context.takeScreenshot("brute-guard-idle");
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var brute = (PiglinBrute) player.level().getEntity(bruteId);
                brute.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, player);
                new BruteParry().start(player.level(), brute, player.level().getGameTime());
            });
            context.waitFor(client -> guardProgress(client, bruteId) >= 0.95F);
            context.takeScreenshot("brute-guard-raised");
            world.getServer().runOnServer(server -> BruteParry.stopGuarding((PiglinBrute)
                server.getPlayerList().getPlayers().getFirst().level().getEntity(bruteId)));
            context.waitFor(client -> guardProgress(client, bruteId) == 0.0F);
            context.takeScreenshot("brute-guard-released");
        }
    }

    private static float guardProgress(net.minecraft.client.Minecraft client, int id) {
        var brute = (PiglinBrute) client.level.getEntity(id);
        var renderer = (PiglinRenderer) client.getEntityRenderDispatcher().getRenderer(brute);
        var state = new PiglinRenderState();
        renderer.extractRenderState(brute, state, 0.0F);
        return state.getDataOrDefault(BracerLayer.BRUTE_GUARD, 0.0F);
    }
    private static void forceDefaultSkin(ClientGameTestContext context, int skinIndex) {
        context.runOnClient(client -> {
            PlayerInfo player = client.getConnection().getPlayerInfo(client.player.getUUID());
            PlayerSkin skin = DefaultPlayerSkin.get(new UUID(0, skinIndex));
            try {
                var lookup = PlayerInfo.class.getDeclaredField("skinLookup");
                lookup.setAccessible(true);
                lookup.set(player, (Supplier<PlayerSkin>) () -> skin);
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError("Could not switch the test player's skin", exception);
            }
        });
    }
}
