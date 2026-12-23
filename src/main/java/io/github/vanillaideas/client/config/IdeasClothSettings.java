package io.github.vanillaideas.client.config;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import java.math.BigDecimal;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.api.Requirement;
import me.shedaniel.clothconfig2.gui.entries.BooleanListEntry;
import me.shedaniel.clothconfig2.impl.builders.SubCategoryBuilder;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;

import net.minecraft.network.chat.Component;


import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import static io.github.vanillaideas.client.config.IdeasSettingsHome.label;

final class IdeasClothSettings {

    private final ConfigBuilder builder;
    private final ConfigEntryBuilder entries;

    private IdeasClothSettings(Screen parent) {
        builder = ConfigBuilder.create().setParentScreen(parent).setTitle(label("title")).alwaysShowTabs();
        entries = builder.entryBuilder();
    }

    static Screen create(Screen parent, IdeasConfig.Server server) {
        var settings = new IdeasClothSettings(parent);
        var basic = settings.builder.getOrCreateCategory(label("basic"));
        var advanced = settings.builder.getOrCreateCategory(label("advanced"));
        var client = IdeasConfig.clientDraft();

        settings.clientSettings(basic, client);
        if (server != null) {
            settings.serverSettings(basic, advanced, server);
        } else {
            basic.addEntry(settings.entries.startTextDescription(label("remote")).build());
        }
        return settings.builder
            .setAfterInitConsumer(screen -> arrangeTabs(parent, screen, server != null))
            .setSavingRunnable(() -> IdeasSettingsHome.save(client, server)).build();
    }

    private static void arrangeTabs(Screen parent, Screen screen, boolean canEditServer) {
        var buttons = Screens.getWidgets(screen);
        for (var widget : screen.children()) {
            if (widget instanceof net.minecraft.client.gui.components.AbstractWidget button
                && button.getWidth() == 12 && button.getHeight() == 18 && button.getMessage().getString().isEmpty()) {
                button.setVisible(false);
                button.active = false;
            }
        }
        // Cloth starts the tab strip at x=24 with 8 px padding and 2 px between tabs.
        var font = Screens.getFont(screen);
        int x = 46 + font.width(label("basic")) + font.width(label("advanced"));
        int buttonWidth = font.width(label("reset_button")) + 12;
        int y = 43;
        if (x + buttonWidth + 4 > screen.width) {
            x = screen.width - buttonWidth - 4;
            y = 4;
        }
        buttons.add(Button.builder(label("reset_button"), button -> IdeasSettingsHome.confirmReset(parent, screen, canEditServer))
            .bounds(x, y, buttonWidth, 20).build());
    }

    private void clientSettings(ConfigCategory basic, IdeasConfig.Client values) {
        var defaults = new IdeasConfig.Client();
        var local = section("local", true);
        toggle(local, "moon_visuals", values.moonVisuals, defaults.moonVisuals, v -> values.moonVisuals = v);
        toggle(local, "snowy_leaves", values.snowyLeaves, defaults.snowyLeaves, v -> values.snowyLeaves = v);
        basic.addEntry(local.build());
    }

    private void serverSettings(ConfigCategory basic, ConfigCategory advanced, IdeasConfig.Server values) {
        var defaults = new IdeasConfig.Server();
        var events = section("events", true);
        Requirement scarlet = feature(events, Feature.SCARLET_MOON, values, defaults);
        Requirement azure = feature(events, Feature.AZURE_MOON, values, defaults);
        Requirement eitherMoon = Requirement.any(scarlet, azure);
        Requirement rituals = feature(events, Feature.MOON_RITUALS, values, defaults, eitherMoon);
        Requirement starRain = feature(events, Feature.STAR_RAIN, values, defaults);
        feature(events, Feature.FOG, values, defaults);
        basic.addEntry(events.build());

        var gameplay = section("gameplay", true);
        feature(gameplay, Feature.PARRY, values, defaults);
        feature(gameplay, Feature.ILLAGER_TRADING, values, defaults);
        feature(gameplay, Feature.LEVETHITE_BLOCK_EFFECT, values, defaults);
        toggle(gameplay, "passive_aggression", values.passiveAggression, defaults.passiveAggression,
            enabled -> values.passiveAggression = enabled);
        basic.addEntry(gameplay.build());

        var vanilla = section("vanilla", true);
        feature(vanilla, Feature.SULFUR_CUBE_POTIONS, values, defaults);
        feature(vanilla, Feature.RESTRICT_ELYTRA_FIREWORKS, values, defaults);
        feature(vanilla, Feature.GOLDEN_ARMOR_FOOD, values, defaults);
        feature(vanilla, Feature.PAINTING_BRUSH, values, defaults);
        feature(vanilla, Feature.CONDUIT_CORAL_PROTECTION, values, defaults);
        feature(vanilla, Feature.THROW_MUSIC_DISCS, values, defaults);
        feature(vanilla, Feature.END_CRYSTAL_REWORK, values, defaults);
        feature(vanilla, Feature.CHAINMAIL_HELMET_BLOCKS, values, defaults);
        feature(vanilla, Feature.SLIME_BLOCK_DEFLECT, values, defaults);
        feature(vanilla, Feature.INFINITY_NO_ARROW, values, defaults);
        feature(vanilla, Feature.TURTLE_HELMET_FALLING_BLOCKS, values, defaults);
        basic.addEntry(vanilla.build());

        var stars = section("star_rain", true);
        integer(stars, "star_rain_min_days", values.starRainMinDays, defaults.starRainMinDays, 1, 30,
            v -> values.starRainMinDays = v, starRain);
        integer(stars, "star_rain_max_days", values.starRainMaxDays, defaults.starRainMaxDays, 1, 30,
            v -> values.starRainMaxDays = v, starRain);
        scaled(stars, "star_rain_fall_chance", values.starRainFallChance / 100.0, defaults.starRainFallChance / 100.0,
            0, 100, 100, 0, "%", v -> values.starRainFallChance = (int) Math.round(v * 100), starRain);

        var lunar = section("lunar", true);
        scaled(lunar, "rage_chance", values.lunar.rageChance, defaults.lunar.rageChance, 0, 100, 100, 0, "%",
            v -> values.lunar.rageChance = (float) v, scarlet);
        scaled(lunar, "scarlet_chance", values.lunar.nightChance, defaults.lunar.nightChance, 0, 1000, 1000, 1, "%",
            v -> values.lunar.nightChance = v, scarlet);
        scaled(lunar, "azure_chance", values.lunar.azureChance, defaults.lunar.azureChance, 0, 1000, 1000, 1, "%",
            v -> values.lunar.azureChance = v, azure);
        integer(lunar, "ritual_nights", values.ritualCooldownNights, defaults.ritualCooldownNights, 1, 100,
            v -> values.ritualCooldownNights = v, Requirement.all(rituals, eitherMoon));
        toggle(lunar, "scarlet_sleep", values.lunar.allowSleep, defaults.lunar.allowSleep,
            v -> values.lunar.allowSleep = v, scarlet);
        scaled(lunar, "monster_spawns", values.lunar.spawnRate, defaults.lunar.spawnRate, 100, 400, 100, 2, "x",
            v -> values.lunar.spawnRate = (float) v, scarlet);
        scaled(lunar, "monster_cap", values.lunar.monsterCap, defaults.lunar.monsterCap, 100, 300, 100, 2, "x",
            v -> values.lunar.monsterCap = (float) v, scarlet);
        scaled(lunar, "mob_equipment", values.lunar.equipmentChance, defaults.lunar.equipmentChance, 0, 1000, 1000, 1, "%",
            v -> values.lunar.equipmentChance = (float) v, scarlet);
        scaled(lunar, "escorted_zombie_chance", values.lunar.escortedZombieChance, defaults.lunar.escortedZombieChance,
            0, 1000, 1000, 1, "%", v -> values.lunar.escortedZombieChance = v, scarlet);
        var vanillaAdvanced = section("vanilla", true);
        scaled(vanillaAdvanced, "levethite_knockback", values.levethiteKnockback, defaults.levethiteKnockback,
            50, 200, 100, 2, "x", v -> values.levethiteKnockback = v, Requirement.all());
        advanced.addEntry(lunar.build());
        advanced.addEntry(stars.build());
        advanced.addEntry(vanillaAdvanced.build());
    }

    private SubCategoryBuilder section(String key, boolean expanded) {
        return entries.startSubCategory(label(key)).setExpanded(expanded);
    }

    private Requirement feature(SubCategoryBuilder section, Feature feature, IdeasConfig.Server values,
                                IdeasConfig.Server defaults, Requirement... requirements) {
        var entry = toggle(section, feature.name().toLowerCase(Locale.ROOT), values.enabled(feature),
            defaults.enabled(feature), v -> values.setEnabled(feature, v), requirements);
        return Requirement.isTrue(entry);
    }

    private BooleanListEntry toggle(SubCategoryBuilder section, String key, boolean value, boolean defaultValue,
                                    Consumer<Boolean> save, Requirement... requirements) {
        var entry = entries.startBooleanToggle(label(key), value).setDefaultValue(defaultValue)
            .setTooltip(label(key + ".tip")).setSaveConsumer(save).setRequirement(Requirement.all(requirements)).build();
        section.add(entry);
        return entry;
    }

    private void integer(SubCategoryBuilder section, String key, int value, int defaultValue, int min, int max,
                         IntConsumer save, Requirement requirement) {
        section.add(entries.startIntSlider(label(key), value, min, max).setDefaultValue(defaultValue)
            .setTooltip(label(key + ".tip")).setSaveConsumer(save::accept).setRequirement(requirement).build());
    }

    private void scaled(SubCategoryBuilder section, String key, double value, double defaultValue, int min, int max,
                        int scale, int displayDecimals, String unit, DoubleConsumer save, Requirement requirement) {
        int initial = (int) Math.round(value * scale);
        section.add(entries.startIntSlider(label(key), initial, min, max).setDefaultValue((int) Math.round(defaultValue * scale))
            .setTextGetter(v -> Component.literal(BigDecimal.valueOf(v, displayDecimals).stripTrailingZeros().toPlainString() + unit))
            .setTooltip(label(key + ".tip")).setSaveConsumer(v -> save.accept(v == initial ? value : v / (double) scale))
            .setRequirement(requirement).build());
    }
}
