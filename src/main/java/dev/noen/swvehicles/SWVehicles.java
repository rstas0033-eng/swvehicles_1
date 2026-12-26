package dev.noen.swvehicles;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

@Mod(SWVehicles.ID)
public class SWVehicles {
    public static final String ID = "swvehicles";

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final Map<Kind, RegistryObject<EntityType<VehicleEntity>>> TYPES = new EnumMap<>(Kind.class);
    public static final Map<Kind, RegistryObject<Item>> SPAWNERS = new EnumMap<>(Kind.class);

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ID);
    public static final Map<Kind, RegistryObject<SoundEvent>> ENGINE_SOUNDS = new EnumMap<>(Kind.class);
    public static final Map<Kind, RegistryObject<SoundEvent>> FIRE_SOUNDS = new EnumMap<>(Kind.class);
    public static final RegistryObject<SoundEvent> OPEN_SOUND = sound("open"), CLOSE_SOUND = sound("close"),
            OVERHEAT_SOUND = sound("overheat"), BOMB_SOUND = sound("bomb"), TORPEDO_SOUND = sound("torpedo");

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ID, name)));
    }

    public static final Map<Clone, RegistryObject<EntityType<CloneEntity>>> CLONES = new EnumMap<>(Clone.class);
    public static final Map<Clone, RegistryObject<Item>> CLONE_EGGS = new EnumMap<>(Clone.class);
    public static final RegistryObject<Item> COMLINK = ITEMS.register("comlink", ComlinkItem::new);
    public static final RegistryObject<SoundEvent> DC15_SOUND = sound("fire_dc15s");

    static {
        for (Clone c : Clone.values()) {
            CLONES.put(c, ENTITIES.register(c.id, () -> EntityType.Builder
                    .<CloneEntity>of((type, level) -> new CloneEntity(type, level, c), MobCategory.CREATURE)
                    .sized(0.6f, 1.8f).clientTrackingRange(10).build(c.id)));
            CLONE_EGGS.put(c, ITEMS.register(c.id + "_spawn_egg",
                    () -> new ForgeSpawnEggItem(CLONES.get(c), 0xe8e8e8, c.color, new Item.Properties())));
        }
        for (Kind k : Kind.values()) {
            TYPES.put(k, ENTITIES.register(k.id, () -> EntityType.Builder
                    .<VehicleEntity>of((type, level) -> new VehicleEntity(type, level, k), MobCategory.MISC)
                    .sized(k.width, k.height).clientTrackingRange(10).updateInterval(1).build(k.id)));
            SPAWNERS.put(k, ITEMS.register(k.id, () -> new VehicleItem(k)));
            ENGINE_SOUNDS.put(k, sound("engine_" + k.id));
            FIRE_SOUNDS.put(k, sound("fire_" + k.id));
        }
        TABS.register("vehicles", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.swvehicles"))
                .icon(() -> new ItemStack(SPAWNERS.get(Kind.LAAT).get()))
                .displayItems((params, out) -> {
                    SPAWNERS.values().forEach(i -> out.accept(i.get()));
                    CLONE_EGGS.values().forEach(i -> out.accept(i.get()));
                    out.accept(COMLINK.get());
                })
                .build());
    }

    public static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ID, "main"), () -> "1", "1"::equals, "1"::equals);

    /** Действие водителя: 0 - огонь, 1 - двери/кабина/присед, 2 - особый манёвр. */
    public record Action(int id) {
        static void encode(Action a, FriendlyByteBuf buf) { buf.writeByte(a.id); }
        static Action decode(FriendlyByteBuf buf) { return new Action(buf.readByte()); }
        static void handle(Action a, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer p = ctx.get().getSender();
                if (p != null && p.getVehicle() instanceof VehicleEntity v && v.getControllingPassenger() == p) {
                    v.action(a.id, p);
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public SWVehicles() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
        SOUNDS.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) ->
                CLONES.forEach((c, type) -> e.put(type.get(), CloneEntity.attributes(c).build())));
        NET.registerMessage(0, Action.class, Action::encode, Action::decode, Action::handle);
    }
}
