package io.github.vanillaideas.moon;

import com.mojang.logging.LogUtils;
import io.github.vanillaideas.client.BloodMoonClient;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.AABB;

@SuppressWarnings("UnstableApiUsage")
public final class BloodMoonReworkClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (FabricLoader.getInstance().isModLoaded("polytone")) {
            context.computeOnClient(client -> {
                var repo = client.getResourcePackRepository();
                var selected = new ArrayList<>(repo.getSelectedIds());
                for (String name : List.of("file/Environmental-Water-Polytone-Fix-26.3.zip", "file/sunbathing-v1.14.zip")) {
                    if (!repo.getAvailableIds().contains(name)) {
                        throw new AssertionError("Missing installed pack " + name);
                    }
                    if (!selected.contains(name)) {
                        selected.add(name);
                    }
                }
                repo.setSelected(selected);
                return client.reloadResourcePacks();
            }).join();
        }
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            var server = world.getServer();
            server.runCommand("time set 14700");
            server.runCommand("bloodmoon stop");
            server.runCommand("weather clear");
            server.runCommand("gamemode spectator @a");
            server.runCommand("tp @a 0 -57 0 90 -8");
            server.runCommand("fill -25 -63 -12 -6 -63 12 smooth_stone");
            server.runCommand("fill -25 -62 -12 -6 -61 12 water");
            server.runCommand("setblock -4 -60 0 lantern");
            context.waitTicks(45);
            var water = new BlockPos(-15, -61, 0);
            int original = context.computeOnClient(client -> client.level.getBlockTint(water, BiomeColors.WATER_COLOR_RESOLVER));
            context.runOnClient(client -> {
                float angle = client.gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.MOON_ANGLE, 1);
                double radians = Math.toRadians(angle);
                client.player.setYRot(Math.sin(radians) > 0 ? 90 : -90);
                client.player.setXRot((float) -Math.toDegrees(Math.asin(Math.cos(radians))) * 0.55F);
            });
            context.waitTicks(4);
            context.takeScreenshot("rework-ordinary-night");
            measure(context, "ordinary night", server.computeOnServer(minecraft -> minecraft.getAverageTickTimeNanos()));

            server.runCommand("bloodmoon start");
            context.waitFor(client -> BloodMoonClient.strength(1) > 0.99F);
            int red = BloodMoonClient.waterColor(original);
            if (!BloodMoonClient.tintsWater() || net.minecraft.util.ARGB.red(red) <= net.minecraft.util.ARGB.blue(red)) {
                throw new AssertionError("Fluid tint is not red");
            }
            context.waitTicks(15);
            context.takeScreenshot("rework-blood-moon");
            measure(context, "Blood Moon", server.computeOnServer(minecraft -> minecraft.getAverageTickTimeNanos()));

            server.runCommand("summon cow 7 -60 0 {Tags:[\"vi_rework\"]}");
            server.runCommand("summon zombie 11 -60 0 {Tags:[\"vi_rework\"]}");
            server.waitFor(minecraft -> {
                var level = minecraft.overworld();
                var region = new AABB(-32, -65, -32, 32, 0, 32);
                return level.getEntitiesOfClass(Zombie.class, region, mob -> mob.entityTags().contains("vi_rework"))
                    .stream().anyMatch(mob -> mob.getTarget() instanceof Cow cow && cow.getHealth() < cow.getMaxHealth());
            }, 180);

            server.runCommand("bloodmoon stop");
            context.waitFor(client -> BloodMoonClient.strength(1) < 0.01F);
            if (BloodMoonClient.tintsWater() || BloodMoonClient.waterColor(original) != original) {
                throw new AssertionError("Ordinary water color was not restored");
            }
            context.takeScreenshot("rework-restored");
        }
    }

    private static void measure(ClientGameTestContext context, String scene, long serverNanos) {
        long[] frames = new long[72];
        for (int i = 0; i < frames.length; i++) {
            context.waitTick();
            frames[i] = context.computeOnClient(client -> client.getFrameTimeNs());
        }
        Arrays.sort(frames);
        var mspt = serverNanos / 1_000_000.0;
        LogUtils.getLogger().info("Rework {}: FPS {}, p50 frame ms {}, p99 frame ms {}, MSPT {}, estimated TPS {}", scene,
            1_000_000_000.0 * frames.length / Arrays.stream(frames).sum(), frames[36] / 1_000_000.0, frames[71] / 1_000_000.0,
            mspt, Math.min(20, 1000 / mspt));
    }
}

