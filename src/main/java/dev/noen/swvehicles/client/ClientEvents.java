package dev.noen.swvehicles.client;

import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Method;

@Mod.EventBusSubscriber(modid = SWVehicles.ID, value = Dist.CLIENT)
public final class ClientEvents {
    private static Method cameraMove;
    private static boolean cameraBroken;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !(p.getVehicle() instanceof VehicleEntity v) || v.getControllingPassenger() != p) {
            drain();
            return;
        }
        var options = Minecraft.getInstance().options;
        v.inForward = (options.keyUp.isDown() ? 1 : 0) - (options.keyDown.isDown() ? 1 : 0);
        v.inSide = (options.keyLeft.isDown() ? 1 : 0) - (options.keyRight.isDown() ? 1 : 0);
        v.inUp = options.keyJump.isDown();
        v.inDown = ClientSetup.DOWN.isDown();
        v.inBoost = ClientSetup.BOOST.isDown();

        if (ClientSetup.FIRE.isDown() || options.keyAttack.isDown()) send(0);
        while (ClientSetup.TOGGLE.consumeClick()) send(1);
        while (ClientSetup.SPECIAL.consumeClick()) send(2);
    }

    /** ЛКМ за штурвалом стреляет, а не бьёт и не ломает блоки. */
    @SubscribeEvent
    public static void attack(InputEvent.InteractionKeyMappingTriggered e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (e.isAttack() && p != null && p.getVehicle() instanceof VehicleEntity v && v.getControllingPassenger() == p) {
            e.setSwingHand(false);
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide && e.getEntity() instanceof VehicleEntity v) {
            Minecraft.getInstance().getSoundManager().queueTickingSound(new EngineSound(v));
        }
    }

    private static void drain() {
        while (ClientSetup.TOGGLE.consumeClick()) {}
        while (ClientSetup.SPECIAL.consumeClick()) {}
    }

    private static void send(int id) {
        SWVehicles.NET.sendToServer(new SWVehicles.Action(id));
    }

    /** Отодвигает камеру от третьего лица, чтобы крупная техника помещалась в кадр. */
    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        Camera camera = e.getCamera();
        if (cameraBroken || !camera.isDetached()
                || !(camera.getEntity().getVehicle() instanceof VehicleEntity v)) return;
        try {
            if (cameraMove == null) {
                cameraMove = ObfuscationReflectionHelper.findMethod(Camera.class, "m_90568_",
                        double.class, double.class, double.class);
            }
            cameraMove.invoke(camera, (double) -v.kind.camera, 0.0, 0.0);
        } catch (Exception ex) {
            cameraBroken = true;
        }
    }
}
