package io.github.vanillaideas.raider;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;

public class RaiderMerchantMenu extends MerchantMenu {
    RaiderMerchantMenu(int id, Inventory inventory) {
        super(id, inventory);
    }

    RaiderMerchantMenu(int id, Inventory inventory, Merchant merchant) {
        super(id, inventory, merchant);
    }

    @Override
    public MenuType<?> getType() {
        return RaiderTrades.MENU;
    }
}
