package io.github.vanillaideas.raider;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.mining.MiningEnchantments;
import io.github.vanillaideas.mining.Stickiness;
import io.github.vanillaideas.mixin.MerchantOfferUsesAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.timeline.Timelines;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class RaiderTrades {
    public static final MenuType<MerchantMenu> MENU = Registry.register(BuiltInRegistries.MENU,
        VanillaIdeas.id("raider_trade"), new MenuType<>(RaiderMerchantMenu::new, FeatureFlags.DEFAULT_FLAGS));
    private static final int ANGER_TICKS = 600;
    private static final int STOCK_VERSION = 2;
    private static final int RESTOCK_INTERVAL = 2400;
    private static final int RESTOCK_RESET_INTERVAL = 12000;
    private static final double TRADE_RANGE_SQUARED = 36;
    private static final Component OMINOUS_NAME = Component.translatable("block.minecraft.ominous_banner");
    public static final Equippable DISGUISE = Equippable.builder(EquipmentSlot.HEAD)
        .setDamageOnHurt(false).setEquipOnInteract(false).build();
    private static final Item[] RARE_TRIMS = {
        Items.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE, Items.WARD_ARMOR_TRIM_SMITHING_TEMPLATE,
        Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE, Items.SNOUT_ARMOR_TRIM_SMITHING_TEMPLATE,
        Items.SPIRE_ARMOR_TRIM_SMITHING_TEMPLATE, Items.FLOW_ARMOR_TRIM_SMITHING_TEMPLATE
    };
    private static final AttachmentType<Stock> STOCK = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("raider_stock"), Stock.CODEC);
    private static final AttachmentType<Map<UUID, Long>> ANGER = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("raider_anger"), Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG));
    private static final AttachmentType<Map<UUID, Long>> LAST_ALERT = AttachmentRegistry.create(VanillaIdeas.id("raider_alerts"));
    private static final AttachmentType<Session> SESSION = AttachmentRegistry.create(VanillaIdeas.id("raider_trade"));

    private RaiderTrades() {}

    static void register() {
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register(
            (entity, source, baseDamage, damageTaken, blocked) -> {
                if (damageTaken > 0 && entity instanceof Raider raider) closeTrade(raider);
            });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof Raider raider) closeTrade(raider);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> migrateBanner(handler.player));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!IdeasConfig.forPlayer(player, Feature.ILLAGER_TRADING) || hand != InteractionHand.MAIN_HAND || !(entity instanceof Raider raider)
                || !isTrader(raider) || player.isSpectator() || !canTrade(raider, player)) {
                return InteractionResult.PASS;
            }
            if (player instanceof ServerPlayer serverPlayer && raider.getAttached(SESSION) == null) {
                Stock stock = loadStock(raider);
                restock(raider, serverPlayer.level(), stock);
                Session session = new Session(raider, stock.offers());
                serverPlayer.closeContainer();
                session.setTradingPlayer(serverPlayer);
                raider.setAttached(SESSION, session);
                session.openTradingScreen(serverPlayer, raider.getDisplayName(), 1);
                if (!session.stillValid(serverPlayer) || serverPlayer.containerMenu == serverPlayer.inventoryMenu) {
                    session.setTradingPlayer(null);
                }
            }
            return InteractionResult.SUCCESS;
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!player.isSpectator() && isOminous(stack)) {
                return DISGUISE.swapWithEquipmentSlot(stack, player);
            }
            return InteractionResult.PASS;
        });
    }

    private static void closeTrade(Raider raider) {
        Session session = raider.getAttached(SESSION);
        if (session != null && session.getTradingPlayer() instanceof ServerPlayer player) {
            if (player.containerMenu instanceof RaiderMerchantMenu) player.closeContainer();
            session.setTradingPlayer(null);
        }
    }

    public static void registerTradeGoal(Raider raider) {
        if (isTrader(raider)) raider.getGoalSelector().addGoal(0, new TradeGoal(raider));
    }

    private static final class TradeGoal extends net.minecraft.world.entity.ai.goal.Goal {
        private final Raider raider;

        TradeGoal(Raider raider) {
            this.raider = raider;
            setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.JUMP, Flag.LOOK));
        }

        @Override public boolean canUse() {
            Session session = raider.getAttached(SESSION);
            return session != null && session.getTradingPlayer() instanceof ServerPlayer player
                && player.containerMenu instanceof RaiderMerchantMenu && session.stillValid(player);
        }

        @Override public void start() { raider.getNavigation().stop(); }
        @Override public void tick() {
            Session session = raider.getAttached(SESSION);
            if (session != null && session.getTradingPlayer() != null) {
                raider.getLookControl().setLookAt(session.getTradingPlayer(), 30.0F, 30.0F);
            }
        }
    }

    public static boolean isTrader(Raider raider) {
        return raider instanceof Pillager || raider instanceof Vindicator || raider instanceof Evoker || raider instanceof Witch;
    }

    public static boolean isOminous(ItemStack stack) {
        return stack.is(Items.BANNER.white()) && OMINOUS_NAME.equals(stack.get(DataComponents.ITEM_NAME))
            && stack.has(DataComponents.BANNER_PATTERNS);
    }

    public static boolean disguised(Player player) {
        return IdeasConfig.forPlayer(player, Feature.ILLAGER_TRADING) && isOminous(player.getItemBySlot(EquipmentSlot.HEAD));
    }

    private static void migrateBanner(ServerPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!isOminous(chest)) {
            return;
        }
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        if (player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            player.setItemSlot(EquipmentSlot.HEAD, chest);
        } else {
            var inventory = player.getInventory();
            if (inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(chest) >= 0) {
                inventory.add(chest);
            }
            if (!chest.isEmpty()) {
                player.drop(chest, false, Prediction.SERVER_ONLY);
            }
        }
    }

    public static boolean respectsDisguise(Raider raider, Player player) {
        return !raider.hasActiveRaid() && isTrader(raider) && disguised(player) && !isAngry(raider, player);
    }

    public static boolean isAngry(Raider raider, Player player) {
        Map<UUID, Long> anger = raider.getAttached(ANGER);
        return anger != null && anger.getOrDefault(player.getUUID(), 0L) > raider.level().getGameTime();
    }

    static void provoke(Raider victim, ServerPlayer player) {
        if (!isTrader(victim) || victim.hasActiveRaid() || !disguised(player) || RaiderSummons.isSummon(victim)) {
            return;
        }
        anger(victim, player);
        long now = victim.level().getGameTime();
        Map<UUID, Long> lastAlert = victim.getAttachedOrCreate(LAST_ALERT, HashMap::new);
        if (lastAlert.getOrDefault(player.getUUID(), 0L) > now) {
            return;
        }
        lastAlert.values().removeIf(expiry -> expiry <= now);
        lastAlert.put(player.getUUID(), now + 20);
        for (Raider ally : victim.level().getEntitiesOfClass(Raider.class, victim.getBoundingBox().inflate(16),
            raider -> raider != victim && isTrader(raider) && !raider.hasActiveRaid() && !RaiderSummons.isSummon(raider))) {
            anger(ally, player);
        }
    }

    private static void anger(Raider raider, ServerPlayer player) {
        long now = raider.level().getGameTime();
        Map<UUID, Long> previous = raider.getAttached(ANGER);
        Map<UUID, Long> anger = previous;
        if (!(anger instanceof HashMap)) {
            anger = previous == null ? new HashMap<>() : new HashMap<>(previous);
            raider.setAttached(ANGER, anger);
        }
        if (anger.put(player.getUUID(), now + ANGER_TICKS) == null) {
            anger.values().removeIf(expiry -> expiry <= now);
        }
        LivingEntity target = raider.getTarget();
        if (target == null || !target.isAlive()) {
            raider.setTarget(player);
        }
    }

    private static boolean canTrade(Raider raider, Player player) {
        return raider.isAlive() && !raider.hasActiveRaid() && !RaiderSummons.isSummon(raider)
            && disguised(player) && !isAngry(raider, player) && raider.distanceToSqr(player) <= TRADE_RANGE_SQUARED;
    }

    private static Stock loadStock(Raider raider) {
        Stock previous = raider.getAttached(STOCK);
        if (previous != null && previous.version() == STOCK_VERSION) {
            return previous;
        }
        MerchantOffers offers = offersFor(raider, previous);
        if (previous != null) {
            for (MerchantOffer offer : offers) {
                for (MerchantOffer oldOffer : previous.offers()) {
                    if (ItemStack.isSameItemSameComponents(offer.getResult(), oldOffer.getResult())) {
                        ((MerchantOfferUsesAccessor) offer).vanillaIdeas$setUses(
                            Math.min(oldOffer.getUses(), offer.getMaxUses()));
                        break;
                    }
                }
            }
        }
        Stock stock = previous != null && previous.version() > 0
            ? new Stock(offers, STOCK_VERSION, previous.lastRestock(), previous.lastDay(), previous.restocksToday())
            : new Stock(offers, STOCK_VERSION, raider.level().getGameTime(), 0, 0);
        raider.setAttached(STOCK, stock);
        return stock;
    }

    private static boolean restock(Raider raider, ServerLevel level, Stock stock) {
        long now = level.getGameTime();
        long day = level.registryAccess().get(Timelines.OVERWORLD_DAY)
            .map(timeline -> timeline.value().getPeriodCount(level.clockManager())).orElse(0).longValue();
        long lastRestock = stock.lastRestock();
        int restocks = stock.restocksToday();
        boolean needsRestock = stock.offers().stream().anyMatch(MerchantOffer::needsRestock);
        boolean refreshed = false;
        if (now > lastRestock + RESTOCK_RESET_INTERVAL || (stock.lastDay() > 0 && day > stock.lastDay())) {
            if (restocks < 2 && needsRestock) {
                stock.offers().forEach(MerchantOffer::resetUses);
                refreshed = true;
                needsRestock = false;
            }
            lastRestock = now;
            restocks = 0;
        }
        if (needsRestock && (restocks == 0 || (restocks < 2 && now > lastRestock + RESTOCK_INTERVAL))) {
            stock.offers().forEach(MerchantOffer::resetUses);
            lastRestock = now;
            restocks++;
            refreshed = true;
        }
        if (day != stock.lastDay() || lastRestock != stock.lastRestock() || restocks != stock.restocksToday()) {
            raider.setAttached(STOCK, new Stock(stock.offers(), STOCK_VERSION, lastRestock, day, restocks));
        }
        return refreshed;
    }

    private static Item rareTrim(Raider raider, Stock previous) {
        if (previous != null) {
            for (Item trim : RARE_TRIMS) {
                if (previous.offers().stream().anyMatch(offer -> offer.getResult().is(trim))) {
                    return trim;
                }
            }
        }
        return RARE_TRIMS[raider.getRandom().nextInt(RARE_TRIMS.length)];
    }

    private static MerchantOffers offersFor(Raider raider, Stock previous) {
        MerchantOffers offers = new MerchantOffers();
        if (raider instanceof Pillager) {
            shards(offers, 2, RaiderContent.RAIDERS_HORN, 1);
            emeralds(offers, 5, ModArrows.GALE, 16);
            emeralds(offers, 5, ModArrows.EXPLOSIVE, 8);
            emeralds(offers, 5, ModArrows.TORCH, 32);
            emeralds(offers, 5, ModArrows.PRISMARINE, 16);
            emeralds(offers, 5, ModArrows.SLIME, 16);
            emeralds(offers, 5, Items.SPECTRAL_ARROW, 32);
            emeralds(offers, 5, Items.OMINOUS_BOTTLE, 1);
            book(offers, raider, RaiderEnchantments.AGILITY);
            book(offers, raider, RaiderEnchantments.REACH);
        } else if (raider instanceof Vindicator) {
            book(offers, raider, RaiderEnchantments.LAST_STAND);
            book(offers, raider, MiningEnchantments.VEIN_MINER);
            book(offers, raider, MiningEnchantments.LUMBERJACK);
            book(offers, raider, MiningEnchantments.EXCAVATOR);
            book(offers, raider, MiningEnchantments.CRUCIBLE);
            shards(offers, 2, Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 1);
            shards(offers, 1, rareTrim(raider, previous), 1);
            shards(offers, 1, Items.WITHER_SKELETON_SKULL, 1);
            shards(offers, 1, Items.NETHERITE_SCRAP, 2);
        } else if (raider instanceof Evoker) {
            trade(offers, RaiderContent.RUBY, 2, new ItemStack(RaiderContent.SOUL_AMULET), 1);
            book(offers, raider, RaiderEnchantments.WISDOM);
            shards(offers, 1, RaiderContent.EXPERIENCE_POUCH, 1);
            shards(offers, 1, Items.TOTEM_OF_UNDYING, 2);
            shards(offers, 2, Items.ENCHANTED_GOLDEN_APPLE, 1);
            shards(offers, 1, Items.ECHO_SHARD, 4);
            shards(offers, 1, Items.SHULKER_SHELL, 2);
            shards(offers, 1, Items.OMINOUS_TRIAL_KEY, 2);
        } else {
            trade(offers, Items.EMERALD, 15, RaiderContent.potionStack(RaiderContent.HASTE), 4);
            trade(offers, Items.EMERALD, 15, RaiderContent.potionStack(RaiderContent.CLEANSING), 4);
            trade(offers, Items.EMERALD, 15, RaiderContent.potionStack(RaiderContent.RAGE), 4);
            emeralds(offers, 5, Items.FERMENTED_SPIDER_EYE, 3);
            emeralds(offers, 5, Items.BLAZE_POWDER, 5);
            emeralds(offers, 3, Items.SLIME_BALL, 5);
            emeralds(offers, 3, Items.GUNPOWDER, 5);
            emeralds(offers, 3, Items.REDSTONE, 5);
            emeralds(offers, 5, Items.BROWN_MUSHROOM, 10);
            emeralds(offers, 5, Items.RED_MUSHROOM, 10);
            emeralds(offers, 5, Items.NETHER_WART, 3);
            emeralds(offers, 5, Items.GHAST_TEAR, 1);
            emeralds(offers, 5, Items.MAGMA_CREAM, 5);
            shards(offers, 1, Items.DRAGON_BREATH, 16);
            shards(offers, 1, Items.PHANTOM_MEMBRANE, 16);
            shards(offers, 1, Items.GOLDEN_CARROT, 64);
            book(offers, raider, Stickiness.KEY);
        }
        return offers;
    }

    private static void book(MerchantOffers offers, Raider raider, ResourceKey<Enchantment> enchantment) {
        raider.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(enchantment).ifPresent(holder -> {
            ItemStack stack = EnchantmentHelper.createBook(new EnchantmentInstance(holder, 1));
            trade(offers, RaiderContent.RUBY, 1, stack, 1);
        });
    }

    private static void emeralds(MerchantOffers offers, int price, Item item, int count) {
        trade(offers, Items.EMERALD, price, new ItemStack(item, count), 4);
    }

    private static void shards(MerchantOffers offers, int price, Item item, int count) {
        trade(offers, RaiderContent.RUBY_SHARD, price, new ItemStack(item, count), 4);
    }

    private static void trade(MerchantOffers offers, Item currency, int price, ItemStack result, int uses) {
        if (result.getCount() > result.getMaxStackSize()) {
            result.set(DataComponents.MAX_STACK_SIZE, result.getCount());
        }
        offers.add(new MerchantOffer(new ItemCost(currency, price), result, uses, 0, 0));
    }

    private record Stock(MerchantOffers offers, int version, long lastRestock, long lastDay, int restocksToday) {
        private static final Codec<Stock> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            MerchantOffers.CODEC.fieldOf("offers").forGetter(Stock::offers),
            Codec.INT.optionalFieldOf("version", 0).forGetter(Stock::version),
            Codec.LONG.optionalFieldOf("last_restock", 0L).forGetter(Stock::lastRestock),
            Codec.LONG.optionalFieldOf("last_day", 0L).forGetter(Stock::lastDay),
            Codec.INT.optionalFieldOf("restocks_today", 0).forGetter(Stock::restocksToday)
        ).apply(instance, Stock::new));
    }

    private static final class Session implements Merchant {
        private final Raider raider;
        private MerchantOffers offers;
        private Player player;

        Session(Raider raider, MerchantOffers offers) {
            this.raider = raider;
            this.offers = offers;
        }

        @Override public void setTradingPlayer(Player player) {
            this.player = player;
            if (player == null && raider.getAttached(SESSION) == this) {
                raider.removeAttached(SESSION);
            }
        }
        @Override public Player getTradingPlayer() { return player; }
        @Override public MerchantOffers getOffers() { return offers; }
        @Override public void overrideOffers(MerchantOffers offers) { this.offers = offers; }
        @Override public void openTradingScreen(Player player, Component title, int level) {
            player.openMenu(new SimpleMenuProvider((id, inventory, owner) ->
                new RaiderMerchantMenu(id, inventory, this) {
                    private long nextRestockCheck;

                    @Override
                    public void broadcastChanges() {
                        if (player instanceof ServerPlayer customer && stillValid(customer)) {
                            ServerLevel serverLevel = customer.level();
                            long now = serverLevel.getGameTime();
                            if (now >= nextRestockCheck) {
                                nextRestockCheck = now + 20;
                                Stock stock = raider.getAttached(STOCK);
                                if (stock != null && restock(raider, serverLevel, stock)) {
                                    updateSellItem();
                                    customer.sendMerchantOffers(id, offers, level, 0, false, true);
                                }
                            }
                        }
                        super.broadcastChanges();
                    }

                    @Override
                    public void clicked(int slot, int button, ContainerInput type, Player customer) {
                        if (!stillValid(customer)) {
                            return;
                        }
                        if (slot == RESULT_SLOT) {
                            ItemStack result = getSlot(slot).getItem();
                            if (result.getCount() > result.getItem().getDefaultMaxStackSize()) {
                                if (type == ContainerInput.PICKUP || type == ContainerInput.QUICK_MOVE) {
                                    buyIntoInventory(customer);
                                }
                                return;
                            }
                        }
                        super.clicked(slot, button, type, customer);
                    }

                    @Override
                    public ItemStack quickMoveStack(Player customer, int slot) {
                        return slot == RESULT_SLOT ? buyIntoInventory(customer) : super.quickMoveStack(customer, slot);
                    }

                    private ItemStack buyIntoInventory(Player customer) {
                        var output = getSlot(RESULT_SLOT);
                        if (!stillValid(customer) || !output.mayPickup(customer) || !output.hasItem()) {
                            return ItemStack.EMPTY;
                        }
                        ItemStack result = output.getItem().copy();
                        result.set(DataComponents.MAX_STACK_SIZE, result.getItem().getDefaultMaxStackSize());
                        int space = 0;
                        for (int i = 3; i < 39 && space < result.getCount(); i++) {
                            var slot = getSlot(i);
                            ItemStack current = slot.getItem();
                            if (current.isEmpty() || ItemStack.isSameItemSameComponents(current, result)) {
                                space += Math.max(0, slot.getMaxStackSize(result) - current.getCount());
                            }
                        }
                        if (space < result.getCount()) {
                            return ItemStack.EMPTY;
                        }
                        output.onTake(customer, output.remove(result.getCount()));
                        customer.getInventory().placeItemBackInInventory(result.copy(), Prediction.SERVER_ONLY);
                        return result;
                    }
                }, title)).ifPresent(id -> player.sendMerchantOffers(id, offers, level, 0, false, true));
        }
        @Override public boolean stillValid(Player player) {
            return IdeasConfig.forPlayer(player, Feature.ILLAGER_TRADING) && this.player == player && player.isAlive() && player.level() == raider.level() && canTrade(raider, player);
        }
        @Override public void notifyTrade(MerchantOffer offer) {
            // Villager trade-lock tweaks can hook increaseUses and alter the offer's limit.
            ((MerchantOfferUsesAccessor) offer).vanillaIdeas$setUses(offer.getUses() + 1);
            raider.level().playSound(null, raider, getNotifyTradeSound(), SoundSource.HOSTILE, 0.8F, 1.0F);
        }
        @Override public void notifyTradeUpdated(ItemStack stack) {}
        @Override public int getVillagerXp() { return 0; }
        @Override public void overrideXp(int xp) {}
        @Override public boolean showProgressBar() { return false; }
        @Override public boolean canRestock() { return true; }
        @Override public SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
        @Override public boolean isClientSide() { return false; }
    }
}
