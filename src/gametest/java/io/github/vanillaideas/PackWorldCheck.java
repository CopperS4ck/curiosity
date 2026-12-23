package io.github.vanillaideas;

import java.util.ArrayList;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

public final class PackWorldCheck implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        var reload = context.computeOnClient(client -> {
            var repository = client.getResourcePackRepository();
            var selected = new ArrayList<String>();
            selected.add("vanilla");
            repository.getAvailableIds().stream().filter(id -> id.startsWith("file/")).sorted().forEach(selected::add);
            repository.setSelected(selected);
            return client.reloadResourcePacks();
        });
        context.waitFor(client -> reload.isDone(), 1200);
        reload.join();
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("weather clear");
            world.getServer().runCommand("time set day");
            context.waitTicks(80);
            context.takeScreenshot("all-packs-day");
            world.getServer().runCommand("time set midnight");
            context.waitTicks(80);
            context.takeScreenshot("all-packs-night");
            world.getServer().runCommand("bloodmoon start");
            context.waitTicks(80);
            context.takeScreenshot("all-packs-blood-moon");
            world.getServer().runCommand("bloodmoon stop");
            context.waitTicks(80);
        }
    }
}
