package dev.noen.swvehicles;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class VehicleItem extends Item {
    private final Kind kind;

    public VehicleItem(Kind kind) {
        super(new Item.Properties().stacksTo(1));
        this.kind = kind;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!level.isClientSide) {
            VehicleEntity v = SWVehicles.TYPES.get(kind).get().create(level);
            if (v == null) return InteractionResult.FAIL;
            Vec3 at = ctx.getClickLocation();
            v.moveTo(at.x, at.y + 0.1, at.z, ctx.getRotation(), 0);
            if (!level.noCollision(v)) return InteractionResult.FAIL;
            level.addFreshEntity(v);
            if (ctx.getPlayer() != null && !ctx.getPlayer().getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
