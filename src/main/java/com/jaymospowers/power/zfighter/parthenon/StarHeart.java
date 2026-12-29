package com.jaymospowers.power.zfighter.parthenon;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The {@link Parthenon}'s heart, hung in its chamber ({@link HullLand}). Nothing cuts it. It can be given more than it can hold: every power's
 * harm heats it ({@link #power}), whoever's and whatever kind, and {@link Inside} keeps count.
 */
public class StarHeart extends Mob {
	/** How near full it is (0-1), for the client to draw. */
	private static final EntityDataAccessor<Float> DATA_HEAT = SynchedEntityData.defineId(StarHeart.class, EntityDataSerializers.FLOAT);
	/** What an explosion nobody's power made is worth to it (share). */
	private static final float BLAST = 0.5F, BOLT = 8.0F;

	public StarHeart(EntityType<? extends StarHeart> type, Level level) {
		super(type, level);
		this.setNoAi(true);
		this.setNoGravity(true);
		this.setPersistenceRequired();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_HEAT, 0.0F);
	}

	public float heat() {
		return this.entityData.get(DATA_HEAT);
	}

	void heat(float heat) {
		if (Math.abs(heat - heat()) > 0.004F) {
			this.entityData.set(DATA_HEAT, heat);
		}
	}

	/** How much of {@code damage} is power it takes in: all of a power's, a spell's or a bolt's, half a plain blast's, none of a blade's, a fist's or an arrow's. */
	static float power(DamageSource source, float damage) {
		if (source.is(DamageTypeTags.IS_LIGHTNING)) {
			return damage * BOLT;
		}
		if (source.getEntity() instanceof ServerPlayer player && !(source.getDirectEntity() instanceof AbstractArrow)) {
			String move = Moves.of(player, source);
			if (!move.equals("fists") && !move.startsWith("hand:")) {
				return damage;
			}
		}
		return source.is(DamageTypeTags.IS_EXPLOSION) ? damage * BLAST : 0.0F;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return super.hurtServer(level, source, damage);
		}
		Inside.struck(level, this, source, power(source, damage));
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public void setDeltaMovement(Vec3 movement) {
		super.setDeltaMovement(Vec3.ZERO);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}
}
