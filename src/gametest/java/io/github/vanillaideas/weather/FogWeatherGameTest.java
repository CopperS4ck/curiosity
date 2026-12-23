package io.github.vanillaideas.weather;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.Set;

public final class FogWeatherGameTest {
    @GameTest
    public void ordinaryWeatherCanReplaceFog(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        server.setWeatherParameters(0, 0, false, false);
        level.setRainLevel(0F);
        level.setThunderLevel(0F);
        var source = server.createCommandSourceStack();
        try {
            server.getCommands().performPrefixedCommand(source, "weather fog 300");
            test.assertTrue(FogWeather.active(level), "Fog starts in clear weather");
            test.assertTrue(!level.getWeatherData().isRaining() && level.getWeatherData().getClearWeatherTime() == 6000,
                "The normal clear-weather interval controls rain during fog");
            server.getCommands().performPrefixedCommand(source, "weather clear");
            test.assertTrue(!FogWeather.active(level), "Clear weather ends fog");
            server.getCommands().performPrefixedCommand(source, "weather fog 300s");
            test.assertTrue(level.getWeatherData().getClearWeatherTime() == 6000, "The seconds suffix also works");
            server.getCommands().performPrefixedCommand(source, "weather rain 30s");
            test.assertTrue(!FogWeather.active(level) && level.getWeatherData().isRaining(),
                "A normal weather override clears fog and applies rain");
        } finally {
            server.setWeatherParameters(0, 0, false, false);
        }
        test.succeed();
    }

    @GameTest
    public void mysteryItemsPoolMatchesSpecification(GameTestHelper test) {
        var expected = Set.of(
            Items.DIAMOND,
            Items.EMERALD,
            Items.REDSTONE,
            Items.QUARTZ,
            Items.SALMON_BUCKET,
            Items.GOLD_NUGGET,
            Items.SPIDER_EYE,
            Items.BONE,
            Items.CLOCK,
            Items.COMPASS,
            Items.FEATHER,
            Items.POISONOUS_POTATO,
            Items.AMETHYST_SHARD,
            Items.INK_SAC,
            Items.APPLE,
            Items.LEAD,
            Items.BOOK
        );
        test.assertTrue(FogMysteries.MYSTERY_ITEMS.size() == 17, "Expected 17 mystery items");
        test.assertTrue(Set.copyOf(FogMysteries.MYSTERY_ITEMS).equals(expected),
            "Mystery items must match exact 17 vanilla items");
        test.succeed();
    }
}
