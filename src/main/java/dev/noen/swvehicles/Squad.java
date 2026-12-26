package dev.noen.swvehicles;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/** Приказы отряду: команда /squad и комлинк. */
@Mod.EventBusSubscriber(modid = SWVehicles.ID)
public final class Squad {
    public static final List<String> COMMANDS = List.of("follow", "hold", "attack", "board", "dismount", "free");

    public static int order(Player player, String command) {
        List<CloneEntity> squad = player.level().getEntitiesOfClass(CloneEntity.class,
                player.getBoundingBox().inflate(64), c -> c.isAlive() && c.takesOrdersFrom(player));
        if (command.equals("attack")) {
            LivingEntity target = lookedAt(player);
            if (target == null) {
                player.displayClientMessage(Component.translatable("order.swvehicles.no_target"), true);
                return 0;
            }
            squad.forEach(c -> {
                c.setTarget(null);
                c.setTarget(target);
            });
        } else {
            squad.forEach(c -> {
                c.setTarget(null);
                switch (command) {
                    case "follow" -> c.command(player, CloneEntity.Order.FOLLOW);
                    case "hold" -> c.command(player, CloneEntity.Order.HOLD);
                    case "board" -> c.command(player, CloneEntity.Order.BOARD);
                    case "dismount" -> c.dismount(player);
                    default -> c.command(player, CloneEntity.Order.FREE);
                }
            });
        }
        player.displayClientMessage(Component.translatable("order.swvehicles." + command)
                .append(" (" + squad.size() + ")"), true);
        return squad.size();
    }

    private static LivingEntity lookedAt(Player player) {
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getLookAngle().scale(48));
        HitResult block = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) to = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player.level(), player, from, to, new AABB(from, to).inflate(1),
                e -> e instanceof LivingEntity && e.isPickable() && !(e instanceof Player) && !(e instanceof CloneEntity));
        return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("squad");
        for (String c : COMMANDS) {
            root.then(Commands.literal(c).executes(ctx -> order(ctx.getSource().getPlayerOrException(), c)));
        }
        event.getDispatcher().register(root);
    }
}
