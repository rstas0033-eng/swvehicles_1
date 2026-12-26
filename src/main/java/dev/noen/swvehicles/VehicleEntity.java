package dev.noen.swvehicles;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class VehicleEntity extends Entity {
    private static final EntityDataAccessor<Float> DAMAGE = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> OPEN = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> HEAT = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> OVERHEAT = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final byte EVENT_FIRE = 70, EVENT_SPECIAL = 71;

    public final Kind kind;

    // Ввод водителя, заполняется на клиенте (ClientEvents)
    public float inForward, inSide;
    public boolean inUp, inDown, inBoost;

    // Моменты начала анимаций (в тиках), только клиент; -1 = ещё не было
    public int openSince = -1, airSince = -1, boostSince = -1, fireSince = -1, specialSince = -1, deathSince = -1;
    public boolean wasOpen, wasAir, wasBoost, moving;

    private int cooldown, dying, specialCooldown, muzzle;

    private enum Shot { LASER, HEAVY, BOMB, TORPEDO }
    private static final class Bolt {
        Vec3 pos, vel; final Shot shot; final Player owner; int age;
        Bolt(Vec3 pos, Vec3 vel, Shot shot, Player owner) { this.pos = pos; this.vel = vel; this.shot = shot; this.owner = owner; }
    }
    /** Летящие снаряды, только сервер. */
    private final List<Bolt> bolts = new ArrayList<>();
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYaw, lerpPitch;

    public VehicleEntity(EntityType<?> type, Level level, Kind kind) {
        super(type, level);
        this.kind = kind;
        this.blocksBuilding = true;
        // гравитацию летающей техники считаем сами; иначе сервер кикает пилота за "полёт"
        if (kind.mode == Kind.Mode.FLYER || kind.mode == Kind.Mode.HOVER) setNoGravity(true);
        if (kind.mode == Kind.Mode.GROUND || kind.mode == Kind.Mode.WALKER) setMaxUpStep(1.25f);
        else setMaxUpStep(1.05f);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DAMAGE, 0f);
        entityData.define(OPEN, false);
        entityData.define(HEAT, 0f);
        entityData.define(OVERHEAT, false);
    }

    public boolean isOpen() { return entityData.get(OPEN); }
    public float heat() { return entityData.get(HEAT); }
    public boolean overheated() { return entityData.get(OVERHEAT); }
    public boolean isDestroyed() { return entityData.get(DAMAGE) >= kind.health; }

    @Override
    public void tick() {
        super.tick();
        if (cooldown > 0) cooldown--;
        if (specialCooldown > 0) specialCooldown--;
        if (!level().isClientSide) {
            float heat = Math.max(0, heat() - 0.012f);
            entityData.set(HEAT, heat);
            if (overheated() && heat < 0.3f) entityData.set(OVERHEAT, false);
            tickBolts();
        }

        if (isDestroyed() && !level().isClientSide) {
            if (dying++ == 0) ejectPassengers();
            if (dying > 50) {
                level().explode(this, getX(), getY() + 1, getZ(), 3f, Level.ExplosionInteraction.NONE);
                discard();
                return;
            }
        }

        if (isControlledByLocalInstance()) {
            lerpSteps = 0;
            syncPacketPositionCodec(getX(), getY(), getZ());
            drive();
            move(MoverType.SELF, getDeltaMovement());
        } else {
            if (lerpSteps > 0) {
                double f = 1.0 / lerpSteps;
                setPos(getX() + (lerpX - getX()) * f, getY() + (lerpY - getY()) * f, getZ() + (lerpZ - getZ()) * f);
                setYRot(getYRot() + (float) (Mth.wrapDegrees(lerpYaw - getYRot()) * f));
                setXRot(getXRot() + (float) ((lerpPitch - getXRot()) * f));
                lerpSteps--;
            }
            setDeltaMovement(Vec3.ZERO);
        }

        if (level().isClientSide) clientState();
    }

    private void clientState() {
        double dx = getX() - xo, dz = getZ() - zo;
        moving = dx * dx + dz * dz > 0.002;
        boolean air = kind.mode == Kind.Mode.FLYER && level().noCollision(this, getBoundingBox().move(0, -0.6, 0));
        // у чужой техники ускорение определяется по скорости
        boolean boost = isControlledByLocalInstance() ? inBoost && inForward > 0
                : Math.sqrt(dx * dx + dz * dz) > kind.speed * 1.2;
        if (air != wasAir) { wasAir = air; airSince = tickCount; }
        if (isOpen() != wasOpen) { wasOpen = isOpen(); openSince = tickCount; }
        if (boost != wasBoost) { wasBoost = boost; boostSince = tickCount; }
        if (isDestroyed() && deathSince < 0) deathSince = tickCount;
    }

    private void drive() {
        LivingEntity pilot = getControllingPassenger();
        boolean active = pilot != null && !isDestroyed();
        float forward = active ? inForward : 0;
        float side = active ? inSide : 0;
        float speed = kind.speed * (active && inBoost ? 1.6f : 1f);
        Vec3 v = getDeltaMovement();

        if (kind.mode == Kind.Mode.FLYER) {
            if (active) {
                float yaw = Mth.approachDegrees(getYRot(), pilot.getYRot(), 4f);
                setYRot(yaw);
                setXRot(Mth.approachDegrees(getXRot(), forward != 0 ? Mth.clamp(pilot.getXRot(), -40, 40) * 0.6f : 0, 3f));
                Vec3 dir = Vec3.directionFromRotation(0, yaw);
                Vec3 right = Vec3.directionFromRotation(0, yaw + 90);
                double climb = (inUp ? 0.45 : 0) - (inDown ? 0.45 : 0)
                        - Math.sin(pilot.getXRot() * Mth.DEG_TO_RAD) * forward * speed;
                Vec3 target = dir.scale(forward * speed).add(right.scale(-side * speed * 0.3)).add(0, climb, 0);
                setDeltaMovement(v.lerp(target, 0.08));
            } else {
                // без пилота плавно садится
                setXRot(Mth.approachDegrees(getXRot(), 0, 2f));
                setDeltaMovement(v.x * 0.9, onGround() ? -0.04 : Math.max(v.y - 0.02, -0.35), v.z * 0.9);
            }
        } else {
            if (side != 0) setYRot(getYRot() - side * (kind.mode == Kind.Mode.GROUND ? 2.2f : 4f));
            Vec3 target = Vec3.directionFromRotation(0, getYRot()).scale(forward * (forward < 0 ? speed * 0.4 : speed));
            double grip = kind.mode == Kind.Mode.HOVER ? 0.1 : 0.25;
            double vy = v.y - 0.06;
            if (kind.mode == Kind.Mode.HOVER) {
                vy = Math.max(vy, -0.4);
                if (!level().noCollision(this, getBoundingBox().move(0, -0.5, 0)) || isInWater()
                        || level().containsAnyLiquid(getBoundingBox().move(0, -0.5, 0))) {
                    vy = Math.max(vy, level().containsAnyLiquid(getBoundingBox()) ? 0.15 : -0.02);
                }
            }
            setDeltaMovement(Mth.lerp(grip, v.x, target.x), vy, Mth.lerp(grip, v.z, target.z));
        }
    }

    /** Точка модели (в пикселях) -> мировые координаты, с учётом наклона корпуса. */
    public Vec3 toWorld(float[] p) {
        double s = kind.scale / 16.0;
        return new Vec3(p[0] * s, p[1] * s, (p[2] - kind.centerZ) * s)
                .xRot(getXRot() * Mth.DEG_TO_RAD)
                .yRot((180 - getYRot()) * Mth.DEG_TO_RAD)
                .add(position());
    }

    public void action(int id, Player pilot) {
        if (isDestroyed()) return;
        if (id == 0) fire(pilot);
        else if (id == 1 && cooldown == 0) {
            entityData.set(OPEN, !isOpen());
            sound(isOpen() ? SWVehicles.OPEN_SOUND.get() : SWVehicles.CLOSE_SOUND.get(), 1.5f, 1f);
            cooldown = 10;
        } else if (id == 2) special(pilot);
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        level().playSound(null, getX(), getY() + 1, getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    /** B: бочка (Eta-2), бомба (Y-wing), торпеда (ARC-170). */
    private void special(Player pilot) {
        if (specialCooldown > 0) return;
        if (kind == Kind.ETA2) {
            level().broadcastEntityEvent(this, EVENT_SPECIAL);
            specialCooldown = 24;
        } else if (kind == Kind.YWING) {
            Vec3 from = position().add(0, -0.3, 0);
            bolts.add(new Bolt(from, getDeltaMovement().add(0, -0.2, 0), Shot.BOMB, pilot));
            sound(SWVehicles.BOMB_SOUND.get(), 3f, 1f);
            specialCooldown = 30;
        } else if (kind == Kind.ARC170) {
            Vec3 from = toWorld(new float[]{0, 20, -95});
            bolts.add(new Bolt(from, aim(pilot, from).scale(2.2), Shot.TORPEDO, pilot));
            sound(SWVehicles.TORPEDO_SOUND.get(), 4f, 1f);
            specialCooldown = 60;
        }
    }

    /** Направление выстрела: туда, куда смотрит пилот; у истребителей не дальше 30 градусов от носа. */
    private Vec3 aim(Player pilot, Vec3 from) {
        Vec3 eye = pilot.getEyePosition();
        Vec3 target = eye.add(pilot.getLookAngle().scale(120));
        HitResult sight = level().clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (sight.getType() != HitResult.Type.MISS) target = sight.getLocation();
        Vec3 dir = target.subtract(from).normalize();
        if (!kind.fighter()) return dir;
        Vec3 nose = Vec3.directionFromRotation(getXRot(), getYRot());
        double dot = dir.dot(nose);
        if (dot >= 0.866) return dir;
        Vec3 side = dir.subtract(nose.scale(dot)).normalize();
        return nose.scale(0.866).add(side.scale(0.5)).normalize();
    }

    private void fire(Player pilot) {
        if (cooldown > 0 || overheated() || level().isClientSide) return;
        boolean alternate = kind.fighter() && kind.muzzles.length > 1;
        cooldown = kind.explosive ? (alternate ? 8 : 16) : (alternate ? 3 : 6);
        float heat = Math.min(1f, heat() + (kind.explosive ? 0.17f : 0.08f));
        entityData.set(HEAT, heat);
        if (heat >= 1f) {
            entityData.set(OVERHEAT, true);
            sound(SWVehicles.OVERHEAT_SOUND.get(), 2f, 1f);
        }
        level().broadcastEntityEvent(this, EVENT_FIRE);

        int count = alternate ? 1 : kind.muzzles.length;
        for (int i = 0; i < count; i++) {
            float[] point = kind.muzzles[alternate ? muzzle++ % kind.muzzles.length : i];
            Vec3 from = toWorld(point);
            bolts.add(new Bolt(from, aim(pilot, from).scale(kind.explosive ? 3.0 : 4.0),
                    kind.explosive ? Shot.HEAVY : Shot.LASER, pilot));
        }
        sound(SWVehicles.FIRE_SOUNDS.get(kind).get(), 3f, 0.95f + random.nextFloat() * 0.1f);
    }

    private void tickBolts() {
        if (bolts.isEmpty() || !(level() instanceof ServerLevel server)) return;
        for (Iterator<Bolt> it = bolts.iterator(); it.hasNext(); ) {
            Bolt b = it.next();
            if (b.shot == Shot.BOMB) b.vel = b.vel.add(0, -0.06, 0);
            Vec3 from = b.pos, to = from.add(b.vel);
            HitResult block = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (block.getType() != HitResult.Type.MISS) to = block.getLocation();
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(level(), this, from, to,
                    new AABB(from, to).inflate(1),
                    e -> e.isPickable() && e != this && e != b.owner && e.getVehicle() != this);
            if (hit != null) to = hit.getLocation();
            trail(server, b.shot, from, to);
            b.pos = to;
            if (hit != null || block.getType() != HitResult.Type.MISS) {
                impact(server, b, hit == null ? null : hit.getEntity());
                it.remove();
            } else if (++b.age > (b.shot == Shot.BOMB ? 200 : 40)) it.remove();
        }
    }

    private void impact(ServerLevel server, Bolt b, Entity target) {
        Vec3 at = b.pos;
        if (target != null) {
            float damage = b.shot == Shot.LASER ? 7 : b.shot == Shot.HEAVY ? 14 : 30;
            target.hurt(damageSources().playerAttack(b.owner), damage);
        }
        if (b.shot == Shot.LASER) {
            server.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, .1, .1, .1, .2);
        } else {
            float power = b.shot == Shot.HEAVY ? 2f : b.shot == Shot.BOMB ? 4f : 3.5f;
            level().explode(this, at.x, at.y, at.z, power, Level.ExplosionInteraction.NONE);
        }
    }

    private void trail(ServerLevel server, Shot shot, Vec3 from, Vec3 to) {
        Vector3f color = shot == Shot.BOMB || shot == Shot.TORPEDO ? new Vector3f(1f, 0.55f, 0.1f)
                : new Vector3f(0.2f, 0.55f, 1f);
        var dust = new DustParticleOptions(color, shot == Shot.LASER ? 1.2f : 2.2f);
        double length = from.distanceTo(to);
        for (double d = 0; d < length; d += 0.4) {
            Vec3 p = from.lerp(to, d / length);
            // true: видно дальше обычных 32 блоков
            for (ServerPlayer viewer : server.players()) {
                server.sendParticles(viewer, dust, true, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_FIRE) fireSince = tickCount;
        else if (id == EVENT_SPECIAL) specialSince = tickCount;
        else super.handleEntityEvent(id);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (isInvulnerableTo(source) || isRemoved()) return false;
        Entity attacker = source.getEntity();
        if (attacker != null && attacker.getVehicle() == this) return false;
        if (!level().isClientSide) {
            if (attacker instanceof Player p && p.getAbilities().instabuild && p.isShiftKeyDown()) discard();
            else entityData.set(DAMAGE, entityData.get(DAMAGE) + amount);
        }
        return true;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (isDestroyed()) return InteractionResult.PASS;
        if (player.isSecondaryUseActive()) {
            // Shift + ПКМ по пустой технике - забрать обратно в инвентарь
            if (!getPassengers().isEmpty()) return InteractionResult.PASS;
            if (!level().isClientSide) {
                ItemStack stack = new ItemStack(SWVehicles.SPAWNERS.get(kind).get());
                if (!player.getInventory().add(stack)) spawnAtLocation(stack);
                discard();
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!level().isClientSide) return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
        return InteractionResult.SUCCESS;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) { return getPassengers().size() < kind.seats.length; }

    @Override
    public LivingEntity getControllingPassenger() {
        // пилот - только игрок: клон в кресле машиной не управляет
        for (Entity e : getPassengers()) if (e instanceof Player p) return p;
        return null;
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        // игроки занимают первые места, клоны - остальные
        List<Entity> order = new ArrayList<>(getPassengers());
        order.sort((a, b) -> Boolean.compare(!(a instanceof Player), !(b instanceof Player)));
        int i = Math.max(0, order.indexOf(passenger));
        Vec3 p = toWorld(kind.seats[Math.min(i, kind.seats.length - 1)]);
        move.accept(passenger, p.x, p.y - 0.65, p.z);
        passenger.setYBodyRot(getYRot());
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        lerpX = x; lerpY = y; lerpZ = z; lerpYaw = yaw; lerpPitch = pitch;
        lerpSteps = 3;
    }

    @Override
    public boolean isPickable() { return !isRemoved(); }

    @Override
    public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(16); }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(DAMAGE, tag.getFloat("Damage"));
        entityData.set(OPEN, tag.getBoolean("Open"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Damage", entityData.get(DAMAGE));
        tag.putBoolean("Open", isOpen());
    }
}
