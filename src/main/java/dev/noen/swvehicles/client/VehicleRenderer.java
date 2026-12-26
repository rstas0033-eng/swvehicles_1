package dev.noen.swvehicles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.noen.swvehicles.Kind;
import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public class VehicleRenderer extends EntityRenderer<VehicleEntity> {
    public VehicleRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(VehicleEntity v) {
        return new ResourceLocation(SWVehicles.ID, "textures/entity/" + v.kind.id + ".png");
    }

    @Override
    public void render(VehicleEntity v, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        VehicleModel model = VehicleModel.get(v.kind);
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, v.yRotO, v.getYRot())));
        stack.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, v.xRotO, v.getXRot())));
        float s = v.kind.scale / 16f;
        stack.scale(s, s, s);
        stack.translate(0, 0, -v.kind.centerZ);
        model.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(v))), light,
                pose(model, v, partial));
        stack.popPose();
        super.render(v, yaw, partial, stack, buffers, light);
    }

    private static float seconds(VehicleEntity v, int since, float partial) {
        return (v.tickCount - since + partial) / 20f;
    }

    private static float[][] pose(VehicleModel m, VehicleEntity v, float partial) {
        float[][] pose = m.newPose();
        if (v.deathSince >= 0) {
            m.apply(pose, "destroyed", seconds(v, v.deathSince, partial));
            return pose;
        }
        float time = (v.tickCount + partial) / 20f;
        boolean crewed = !v.getPassengers().isEmpty();

        // базовый слой
        if (v.moving) {
            m.apply(pose, v.kind.mode == Kind.Mode.WALKER && v.wasBoost ? "run" : "move", time);
        } else if (crewed || v.wasAir) {
            m.apply(pose, "idle", time);
            m.apply(pose, "scan", time);
        }

        // двери / кабина / присед
        if (v.openSince >= 0 || v.isOpen()) {
            float t = v.openSince < 0 ? 100 : seconds(v, v.openSince, partial);
            boolean walker = v.kind.mode == Kind.Mode.WALKER;
            if (v.isOpen()) m.apply(pose, walker ? "crouch" : "open", t);
            else m.apply(pose, walker ? "stand" : "close", t);
        }
        // шасси и S-крылья в полёте
        if (v.airSince >= 0) {
            float t = seconds(v, v.airSince, partial);
            m.apply(pose, v.wasAir ? "gear_up" : "gear_down", t);
            m.apply(pose, v.wasAir ? "sfoils_open" : "sfoils_close", t);
        }
        if (v.boostSince >= 0) {
            m.apply(pose, v.wasBoost ? "boost_on" : "boost_off", seconds(v, v.boostSince, partial));
        }
        oneShot(m, pose, v, "fire", v.fireSince, partial);
        oneShot(m, pose, v, "barrel_roll", v.specialSince, partial);
        return pose;
    }

    private static void oneShot(VehicleModel m, float[][] pose, VehicleEntity v, String name, int since, float partial) {
        VehicleModel.Animation a = m.animation(name);
        if (a == null || since < 0) return;
        float t = seconds(v, since, partial);
        if (t < a.length()) m.apply(pose, name, t);
    }
}
