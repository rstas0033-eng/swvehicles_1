package dev.noen.swvehicles.client;

import dev.noen.swvehicles.Kind;
import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** Зацикленный звук двигателя (у AT-RT - шаги), следует за техникой. */
public class EngineSound extends AbstractTickableSoundInstance {
    private final VehicleEntity vehicle;

    public EngineSound(VehicleEntity vehicle) {
        super(SWVehicles.ENGINE_SOUNDS.get(vehicle.kind).get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.001f;
        follow();
    }

    private void follow() {
        this.x = vehicle.getX();
        this.y = vehicle.getY();
        this.z = vehicle.getZ();
    }

    @Override
    public boolean canStartSilent() { return true; }

    @Override
    public void tick() {
        if (vehicle.isRemoved()) {
            stop();
            return;
        }
        follow();
        double dx = vehicle.getX() - vehicle.xo, dy = vehicle.getY() - vehicle.yo, dz = vehicle.getZ() - vehicle.zo;
        float speed = Mth.clamp((float) Math.sqrt(dx * dx + dy * dy + dz * dz) / vehicle.kind.speed, 0, 1.6f);
        boolean on = !vehicle.isDestroyed() && (!vehicle.getPassengers().isEmpty() || vehicle.wasAir);
        float target = !on ? 0 : vehicle.kind.mode == Kind.Mode.WALKER
                ? (vehicle.moving ? 1f : 0) : 0.45f + 0.75f * speed;
        this.volume = Mth.lerp(0.2f, this.volume, target);
        this.pitch = vehicle.kind.mode == Kind.Mode.WALKER ? (vehicle.wasBoost ? 1.6f : 1f) : 0.85f + 0.35f * speed;
    }
}
