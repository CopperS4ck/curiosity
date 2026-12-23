package io.github.vanillaideas.moon;

import com.mojang.logging.LogUtils;
import io.github.vanillaideas.client.BloodMoonClient;
import java.util.Arrays;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.BedPart;

@SuppressWarnings("UnstableApiUsage")
public final class BloodMoonClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        var water = new BlockPos(-15, -61, 0);
        TestWorldSave save;
        int base;
        long event;
        try (var world = context.worldBuilder().create()) {
            save = world.getWorldSave();
            world.getConnection().waitForChunksRender();
            var server = world.getServer();
            server.runCommand("time set 14700");
            server.runCommand("bloodmoon stop");
            server.runCommand("weather clear");
            server.runCommand("gamemode spectator @a");
            server.runCommand("tp @a 0 -57 0 90 -8");
            server.runCommand("fill -25 -63 -12 -6 -63 12 minecraft:smooth_stone");
            server.runCommand("fill -25 -62 -12 -6 -61 12 minecraft:water");

            context.waitTicks(70);
            faceMoon(context);
            base = context.computeOnClient(client -> BloodMoonClient.waterColor(client.level.getBlockTint(water, BiomeColors.WATER_COLOR_RESOLVER)));
            context.takeScreenshot("blood-moon-baseline");
            measure(context, "ordinary night", server.computeOnServer(minecraft -> minecraft.getAverageTickTimeNanos()));

            server.runCommand("bloodmoon start");
            event = server.computeOnServer(minecraft -> BloodMoon.eventId(minecraft.overworld()));
            context.waitFor(client -> BloodMoonClient.strength(1) >= 0.99F);
            int tinted = context.computeOnClient(client -> BloodMoonClient.waterColor(client.level.getBlockTint(water, BiomeColors.WATER_COLOR_RESOLVER)));
            if (tinted == base || ARGB.red(tinted) <= ARGB.blue(tinted)) {
                throw new AssertionError("Blood Moon did not tint the water red");
            }
            context.waitTicks(20);
            context.takeScreenshot("blood-moon-clear");
            measure(context, "Blood Moon", server.computeOnServer(minecraft -> minecraft.getAverageTickTimeNanos()));

            server.runCommand("weather rain");
            context.waitTicks(120);
            context.takeScreenshot("blood-moon-rain");
            server.runCommand("weather clear");
            server.runCommand("tp @a -15 -63 0 90 0");
            context.waitTicks(30);
            context.takeScreenshot("blood-moon-underwater");

            server.runCommand("tp @a 0 -60 0 90 0");
            server.runCommand("gamemode creative @a");
            server.runOnServer(minecraft -> {
                var player = minecraft.getPlayerList().getPlayers().getFirst();
                var level = player.level();
                var pos = player.blockPosition().north();
                var bed = (BedBlock) BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("red_bed"));
                var head = bed.defaultBlockState().setValue(BedBlock.PART, BedPart.HEAD).setValue(BedBlock.FACING, Direction.NORTH);
                level.setBlockAndUpdate(pos.south(), head.setValue(BedBlock.PART, BedPart.FOOT));
                level.setBlockAndUpdate(pos, head);
                var result = player.startSleepInBed(bed, head, bed.getBedRule(level, pos), pos);
                var message = Component.translatable("event.vanilla_ideas.blood_moon.no_sleep");
                var respawn = player.getRespawnConfig();
                if (result.left().filter(problem -> message.equals(problem.message())).isEmpty() || respawn == null) {
                    throw new AssertionError("The bed should reject sleep and store the spawn point");
                }
            });
        }

        try (var world = save.open()) {
            long restoredEvent = world.getServer().computeOnServer(server -> BloodMoon.eventId(server.overworld()));
            if (event == 0 || restoredEvent != event) {
                throw new AssertionError("The Blood Moon changed after reopening the saved world");
            }
            context.waitFor(client -> BloodMoonClient.strength(1) >= 0.99F);
            world.getServer().runCommand("time set day");
            context.waitFor(client -> BloodMoonClient.strength(1) <= 0.01F);
            int restored = context.computeOnClient(client -> BloodMoonClient.waterColor(client.level.getBlockTint(water, BiomeColors.WATER_COLOR_RESOLVER)));
            if (restored != base) {
                throw new AssertionError("Dawn did not restore the biome water tint");
            }
        }
    }

    private static void faceMoon(ClientGameTestContext context) {
        context.runOnClient(client -> {
            float angle = client.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.MOON_ANGLE, 1);
            double radians = Math.toRadians(angle);
            client.player.setYRot(Math.sin(radians) > 0 ? 90 : -90);
            client.player.setXRot((float) -Math.toDegrees(Math.asin(Math.cos(radians))) * 0.55F);
        });
        context.waitTicks(4);
    }

    private static void measure(ClientGameTestContext context, String scene, long serverNanos) {
        long[] frameNanos = new long[90];
        for (int i = 0; i < frameNanos.length; i++) {
            context.waitTicks(1);
            frameNanos[i] = context.computeOnClient(client -> client.getFrameTimeNs());
        }
        Arrays.sort(frameNanos);
        long sum = Arrays.stream(frameNanos).sum();
        double mspt = serverNanos / 1_000_000.0;
        LogUtils.getLogger().info("Blood Moon benchmark {}: average FPS {}, 1% low FPS {}, p50 frame ms {}, p99 frame ms {}, estimated TPS {}, MSPT {}",
            scene, 1_000_000_000.0 * frameNanos.length / sum, 1_000_000_000.0 / frameNanos[89],
            frameNanos[45] / 1_000_000.0, frameNanos[89] / 1_000_000.0, Math.min(20, 1000 / mspt), mspt);
    }
}
