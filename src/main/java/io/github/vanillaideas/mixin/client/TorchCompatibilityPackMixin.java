package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.client.PumpkinCompatibilityPack;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Mixin(MultiPackResourceManager.class)
abstract class TorchCompatibilityPackMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static List<PackResources> vanillaIdeas$addTorchCompatibility(List<PackResources> packs, PackType type) {
        if (type != PackType.CLIENT_RESOURCES) return packs;
        packs = PumpkinCompatibilityPack.addTo(packs);
        if (FabricLoader.getInstance().isModLoaded("real-arrow-tip")) {
            var ratDir = FabricLoader.getInstance().getModContainer(VanillaIdeas.ID)
                .flatMap(container -> container.findPath("resourcepacks/real_arrow_tip_compat"));
            if (ratDir.isPresent()) {
                var ratLoc = new PackLocationInfo("vanilla_ideas:real_arrow_tip_compat",
                    Component.literal("Curiosity Real Arrow Tip Compat"), PackSource.BUILT_IN, Optional.empty());
                var withRat = new ArrayList<>(packs);
                int insertAt = withRat.size();
                for (int i = 0; i < withRat.size(); i++) {
                    if ("real-arrow-tip".equals(withRat.get(i).packId())) {
                        insertAt = i + 1;
                        break;
                    }
                }
                withRat.add(insertAt, new PathPackResources(ratLoc, ratDir.get()));
                packs = withRat;
            }
        }
        int position = -1;
        for (int i = packs.size() - 1; i >= 0; i--) {
            PackResources pack = packs.get(i);
            if (pack.getResource(type, Identifier.withDefaultNamespace("models/item/torch_hand.json")) != null
                && pack.getResource(type, Identifier.withDefaultNamespace("models/item/torch_hand_left.json")) != null
                && pack.getResource(type, Identifier.withDefaultNamespace("models/item/torch_hand_right.json")) != null
                && pack.getResource(type, Identifier.withDefaultNamespace("textures/item/torch_flame.png")) != null
                && pack.getResource(type, Identifier.withDefaultNamespace("textures/block/torch_hand.png")) != null
                && pack.getResource(type, Identifier.withDefaultNamespace("models/block/torch.json")) != null
                && pack.getResource(type, Identifier.withDefaultNamespace("models/block/wall_torch.json")) != null) {
                position = i;
                break;
            }
        }
        if (position == -1) return packs;

        var directory = FabricLoader.getInstance().getModContainer(VanillaIdeas.ID)
            .flatMap(container -> container.findPath("resourcepacks/weskerson_expanded"));
        if (directory.isEmpty()) return packs;

        var location = new PackLocationInfo("vanilla_ideas:weskerson_expanded",
            Component.translatable("pack.vanilla_ideas.weskerson_expanded"), PackSource.BUILT_IN, Optional.empty());
        var result = new ArrayList<>(packs);
        // Keep explicit assets from the user pack above the generated compatibility assets.
        result.add(position, new PathPackResources(location, directory.get()));
        return result;
    }
}
