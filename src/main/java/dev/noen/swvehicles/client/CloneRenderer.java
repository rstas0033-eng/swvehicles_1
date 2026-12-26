package dev.noen.swvehicles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.noen.swvehicles.CloneEntity;
import dev.noen.swvehicles.SWVehicles;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

public class CloneRenderer extends EntityRenderer<CloneEntity> {
    private static final ResourceLocation GUN = new ResourceLocation(SWVehicles.ID, "textures/entity/dc15s.png");
    private static final String[] ARMS = {"rightArm", "rightforearm", "leftArm", "leftforearm", "body"};
    private static final String[] LEGS = {"rightLeg", "leftLeg", "lowerrightleg", "lowerleftleg", "waist"};

    public CloneRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.4f;
    }

    @Override
    public ResourceLocation getTextureLocation(CloneEntity e) {
        return new ResourceLocation(SWVehicles.ID, "textures/entity/" + e.clone.id + ".png");
    }

    @Override
    public void render(CloneEntity e, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        VehicleModel model = VehicleModel.get(e.clone.id, "clone");
        VehicleModel gun = VehicleModel.get("dc15s", null);
        float body = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        float[][] pose = pose(model, e, partial, body);
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(e.hurtTime > 0 || e.deathTime > 0));

        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(180 - body));
        float s = 0.9375f / 16f;
        stack.scale(s, s, s);
        Matrix4f[] bones = model.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e))),
                light, overlay, pose, new Matrix4f());
        int hand = model.bone("rightforearm");
        if (hand >= 0) {
            gun.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(GUN)), light, overlay, gun.newPose(), bones[hand]);
        }
        stack.popPose();
        super.render(e, yaw, partial, stack, buffers, light);
    }

    private static float[][] pose(VehicleModel m, CloneEntity e, float partial, float body) {
        float[][] pose = m.newPose();
        float time = (e.tickCount + partial + e.getId() * 7) / 20f;
        if (e.deathTime > 0) {
            m.apply(pose, "death", (e.deathTime + partial) / 20f);
            return pose;
        }
        boolean sitting = e.isPassenger();
        double dx = e.getX() - e.xo, dz = e.getZ() - e.zo;
        double speed = Math.sqrt(dx * dx + dz * dz);
        if (sitting) {
            m.apply(pose, "idle", time);
            m.clear(pose, ARMS);
            m.apply(pose, "sit", 0);
        } else if (speed > 0.02) {
            m.apply(pose, speed > 0.17 ? "run" : "walk", time);
        } else {
            m.apply(pose, "idle", time);
        }
        if (e.wounded() && !sitting) m.apply(pose, "wounded", time);
        if (e.kneeling() && speed <= 0.02) {
            m.clear(pose, LEGS);
            m.apply(pose, "kneel", 0);
        }
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(partial, e.yHeadRotO, e.yHeadRot) - body);
        float pitch = Mth.lerp(partial, e.xRotO, e.getXRot());
        if (e.aiming() || since(e, e.fireSince, partial) < 1) {
            m.clear(pose, ARMS);
            m.apply(pose, "aim", 0);
            m.add(pose, "rightArm", -pitch, 0, 0);
            m.add(pose, "leftArm", -pitch, 0, 0);
        }
        m.add(pose, "head", -pitch, -Mth.clamp(headYaw, -70, 70), 0);

        if (since(e, e.reloadSince, partial) < 1.6f) {
            m.clear(pose, ARMS);
            m.apply(pose, "reload", since(e, e.reloadSince, partial));
        } else if (since(e, e.fireSince, partial) < 0.2f) {
            m.apply(pose, "fire", since(e, e.fireSince, partial));
        }
        if (!e.aiming() && !sitting) {
            if (since(e, e.saluteSince, partial) < 1.8f) {
                m.clear(pose, "leftArm", "leftforearm");
                m.apply(pose, "salute", since(e, e.saluteSince, partial));
            } else if (since(e, e.signalSince, partial) < 1.3f) {
                m.clear(pose, "leftArm", "leftforearm");
                m.apply(pose, "signal", since(e, e.signalSince, partial));
            }
        }
        if (since(e, e.rollSince, partial) < 0.6f) {
            m.clear(pose, LEGS);
            m.apply(pose, "roll", since(e, e.rollSince, partial));
        }
        return pose;
    }

    private static float since(CloneEntity e, int tick, float partial) {
        return (e.tickCount - tick + partial) / 20f;
    }
}
