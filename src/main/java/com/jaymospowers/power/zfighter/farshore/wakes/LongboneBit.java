package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The end of Wendle's drill, that broke off in Longbone ({@link LongboneSplinter}): how far out it is, and the cable it's hauled by. It stands
 * at the hole, and is drawn as far up out of it as it has come. Once it's out it hangs in the drill's own tower, for good. It isn't saved:
 * {@link LongboneSplinter#keeps} puts it there again.
 */
public final class LongboneBit extends Entity {
	/** How long it is, and how far up the hole's edge it's lifted to be out (blocks). */
	public static final float LONG = 10.5F, LIFT = 11.0F;
	/** Where the cable goes from the top of the tower, and where those hauling have hold of it, from the hole (south is z). */
	public static final Vec3 PULLEY = new Vec3(0.0, 11.4, 1.4), HELD_FROM = new Vec3(0.0, 1.1, 7.5), HELD_TO = new Vec3(0.0, 0.9, 25.0);

	private static final EntityDataAccessor<Float> OUT = SynchedEntityData.defineId(LongboneBit.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Boolean> CABLE = SynchedEntityData.defineId(LongboneBit.class, EntityDataSerializers.BOOLEAN),
		TAUT = SynchedEntityData.defineId(LongboneBit.class, EntityDataSerializers.BOOLEAN);
	public static EntityType<LongboneBit> TYPE;

	/** (Client) How far out it's shown, and how taut the cable is, this tick and the last. */
	private float shown = -1.0F, before, taut, tautBefore;

	public LongboneBit(EntityType<? extends LongboneBit> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("longbone_bit"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<LongboneBit>of(LongboneBit::new, MobCategory.MISC).sized(1.3F, LIFT).clientTrackingRange(8).updateInterval(2).noSave().fireImmune().build(key));
	}

	/** One at the hole {@code at}, {@code out} of the way out of it (0 to 1). */
	static @Nullable LongboneBit put(ServerLevel level, Vec3 at, float out) {
		LongboneBit bit = new LongboneBit(TYPE, level);
		bit.entityData.set(OUT, out);
		bit.setPos(at);
		return level.addFreshEntity(bit) ? bit : null;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(OUT, 0.0F);
		builder.define(CABLE, false);
		builder.define(TAUT, false);
	}

	/** How far out of the hole it is (0 to 1). */
	public float out() {
		return this.entityData.get(OUT);
	}

	void out(float out) {
		this.entityData.set(OUT, Mth.clamp(out, 0.0F, 1.0F));
	}

	/** Whether there's a cable on it, and whether it's being hauled on. */
	void cable(boolean on, boolean taut) {
		this.entityData.set(CABLE, on);
		this.entityData.set(TAUT, taut);
	}

	public boolean cable() {
		return this.entityData.get(CABLE);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			// (one that's hanging there when it's first seen was there already)
			this.before = this.shown < 0.0F ? this.out() : this.shown;
			this.shown = this.before + (this.out() - this.before) * 0.4F;
			this.tautBefore = this.taut;
			this.taut += ((this.entityData.get(TAUT) ? 1.0F : 0.0F) - this.taut) * 0.3F;
		}
	}

	/** (Client) How far out it's drawn, and how taut the cable (0 to 1), {@code partial} of the way through a tick. */
	public float shown(float partial) {
		return this.shown < 0.0F ? this.out() : Mth.lerp(partial, this.before, this.shown);
	}

	public float taut(float partial) {
		return Mth.lerp(partial, this.tautBefore, this.taut);
	}

	/** Out, it's as solid as it looks. */
	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return this.out() >= 1.0F;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}
}
