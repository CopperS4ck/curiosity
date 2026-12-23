package io.github.vanillaideas;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.particle.AttackSweepParticle;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

@SuppressWarnings("UnstableApiUsage")
public final class VanillaIdeasClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                player.getInventory().setItem(0, new ItemStack(VanillaIdeas.VENOM_FANG));
                var realKnife = new ItemStack(VanillaIdeas.VENOM_FANG);
                realKnife.set(DataComponents.CUSTOM_NAME, Component.literal("Real Knife"));
                player.getInventory().setItem(1, realKnife);
                player.setItemInHand(InteractionHand.OFF_HAND, realKnife.copy());
            });
            context.waitFor(client -> client.player.getOffhandItem().is(VanillaIdeas.VENOM_FANG));
            context.waitTicks(8);
            context.takeScreenshot("fang-first-person");
            context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            context.waitTicks(2);
            context.takeScreenshot("fang-third-person");
            context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
            context.runOnClient(client -> {
                var pos = client.player.getEyePosition().add(client.player.getLookAngle().scale(2));
                var vanilla = client.particleEngine.createParticle(ParticleTypes.SWEEP_ATTACK, pos.x, pos.y, pos.z, 0, 0, 0);
                var regular = client.particleEngine.createParticle(VanillaIdeas.SLASH, pos.x, pos.y, pos.z, 0, 0, 0);
                var red = client.particleEngine.createParticle(VanillaIdeas.RED_SLASH, pos.x, pos.y, pos.z, 0, 0, 0);
                if (!(regular instanceof AttackSweepParticle) || !(red instanceof AttackSweepParticle)) {
                    throw new AssertionError("Both fangs must reuse the vanilla sweep particle");
                }
                if (regular.getLifetime() != vanilla.getLifetime() || red.getLifetime() != vanilla.getLifetime() + 1) {
                    throw new AssertionError("Only Real Knife has a 25% longer sweep");
                }
                if (!VanillaIdeas.SLASH.getOverrideLimiter() || !VanillaIdeas.RED_SLASH.getOverrideLimiter()) {
                    throw new AssertionError("Both fang sweeps must survive the reduced-particle setting");
                }
            });
            context.getInput().pressKey(options -> options.keyInventory);
            context.waitForScreen(InventoryScreen.class);
            var cursor = context.computeOnClient(client -> {
                var window = client.getWindow();
                int x = (window.getGuiScaledWidth() - 176) / 2 + 16;
                int y = (window.getGuiScaledHeight() - 166) / 2 + 150;
                return new double[]{x * (double) window.getScreenWidth() / window.getGuiScaledWidth(),
                    y * (double) window.getScreenHeight() / window.getGuiScaledHeight()};
            });
            context.getInput().setCursorPos(cursor[0], cursor[1]);
            context.waitTicks(2);
            context.takeScreenshot("fang-inventory-tooltip");
            context.getInput().pressKey(options -> options.keyInventory);
        }
    }
}
