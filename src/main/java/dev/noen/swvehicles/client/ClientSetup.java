package dev.noen.swvehicles.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.noen.swvehicles.Kind;
import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import dev.noen.swvehicles.Clone;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = SWVehicles.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    public static final KeyMapping FIRE = key("fire", GLFW.GLFW_KEY_R);
    public static final KeyMapping TOGGLE = key("toggle", GLFW.GLFW_KEY_G);
    public static final KeyMapping SPECIAL = key("special", GLFW.GLFW_KEY_B);
    public static final KeyMapping DOWN = key("down", GLFW.GLFW_KEY_C);
    public static final KeyMapping BOOST = key("boost", GLFW.GLFW_KEY_V);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.swvehicles." + name, InputConstants.Type.KEYSYM, code, "key.categories.swvehicles");
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(FIRE);
        e.register(TOGGLE);
        e.register(SPECIAL);
        e.register(DOWN);
        e.register(BOOST);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        for (Clone c : Clone.values()) {
            e.registerEntityRenderer(SWVehicles.CLONES.get(c).get(), CloneRenderer::new);
        }
        for (Kind k : Kind.values()) {
            e.registerEntityRenderer(SWVehicles.TYPES.get(k).get(), VehicleRenderer::new);
        }
    }

    /** Шкала перегрева пушек под прицелом. */
    @SubscribeEvent
    public static void hud(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("weapon_heat", (gui, graphics, partial, width, height) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.options.hideGui || mc.player == null
                    || !(mc.player.getVehicle() instanceof VehicleEntity v)
                    || v.getControllingPassenger() != mc.player) return;
            int x = width / 2 - 40, y = height / 2 + 16;
            graphics.fill(x - 1, y - 1, x + 81, y + 5, 0x90000000);
            graphics.fill(x, y, x + (int) (80 * v.heat()), y + 4, v.overheated() ? 0xFFFF3030 : 0xFF40A0FF);
            if (v.overheated()) {
                graphics.drawCenteredString(mc.font, Component.translatable("hud.swvehicles.overheat"),
                        width / 2, y + 8, 0xFF5555);
            }
        });
    }

    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((ResourceManagerReloadListener) manager -> VehicleModel.clearCache());
    }
}
