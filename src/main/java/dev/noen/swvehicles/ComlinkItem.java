package dev.noen.swvehicles;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** ПКМ - отдать выбранный приказ, Shift + ПКМ - выбрать следующий. */
public class ComlinkItem extends Item {
    public ComlinkItem() { super(new Item.Properties().stacksTo(1)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            int mode = stack.getOrCreateTag().getInt("Mode") % Squad.COMMANDS.size();
            if (player.isSecondaryUseActive()) {
                mode = (mode + 1) % Squad.COMMANDS.size();
                stack.getOrCreateTag().putInt("Mode", mode);
                player.displayClientMessage(Component.translatable("item.swvehicles.comlink.selected",
                        Component.translatable("order.swvehicles." + Squad.COMMANDS.get(mode))), true);
            } else {
                Squad.order(player, Squad.COMMANDS.get(mode));
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
