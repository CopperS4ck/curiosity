package io.github.vanillaideas.client;

import com.mojang.math.Transformation;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.raider.RaiderContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.renderer.item.ClientItem;
import net.minecraft.client.renderer.item.CompositeModel;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.SelectItemModel;
import net.minecraft.client.renderer.item.properties.select.TrimMaterialProperty;
import org.joml.Vector3f;

final class RubyTrimModels {
    private static final List<String> SLOTS = List.of("helmet", "chestplate", "leggings", "boots");
    private static final Optional<Transformation> OFFSET =
        Optional.of(new Transformation(null, null, new Vector3f(1, 1, 1.035F), null));

    private RubyTrimModels() {}

    static void register() {
        ModelLoadingPlugin.register(context -> context.modifyItemModelOnLoad().register((item, load) -> {
            if (!(item.model() instanceof SelectItemModel.Unbaked select)
                || !(select.unbakedSwitch().property() instanceof TrimMaterialProperty property)
                || select.fallback().isEmpty()) return item;
            for (String slot : SLOTS) {
                if (!load.itemId().getPath().endsWith("_" + slot)) continue;
                var cases = new ArrayList<net.minecraft.client.renderer.item.SelectItemModel.SwitchCase<
                    net.minecraft.resources.ResourceKey<net.minecraft.world.item.equipment.trim.TrimMaterial>>>();
                for (var existing : select.unbakedSwitch().cases()) {
                    if (existing.values().contains(RaiderContent.RUBY_TRIM)) return item;
                    var keys = existing.values().stream().map(net.minecraft.resources.ResourceKey.class::cast)
                        .map(key -> net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.TRIM_MATERIAL, key.identifier()))
                        .toList();
                    cases.add(new SelectItemModel.SwitchCase<>(keys, existing.model()));
                }
                var overlay = new CuboidItemModelWrapper.Unbaked(VanillaIdeas.id("item/ruby_" + slot + "_trim"),
                    OFFSET, List.of());
                var composite = new CompositeModel.Unbaked(List.of(select.fallback().get(), overlay), Optional.empty());
                cases.add(new SelectItemModel.SwitchCase<>(List.of(RaiderContent.RUBY_TRIM), composite));
                return new ClientItem(new SelectItemModel.Unbaked(select.transformation(),
                    new SelectItemModel.UnbakedSwitch<>(property, cases), select.fallback()), item.properties(), item.registrySwapper());
            }
            return item;
        }));
    }
}
