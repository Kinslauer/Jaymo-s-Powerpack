package com.jaymoskingdoms.soulslike;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * An orb of the shots the Fallen Icon swallowed (Soulslike Weaponry's {@code AbsorbedProjectilesOrb}): it hangs over his foe
 * and, after a second, throws them back at them one by one, a quarter second apart, each as hard as it struck him, then is
 * gone. Arrows and tridents from it can't be picked up.
 */
public class AbsorbedShots extends Entity {
	/** How long it waits before it throws, and how often it throws then (ticks). */
	static final int WAIT = 20, EVERY = 5;
	/** How fast it throws (blocks a tick), and how much the shots lift to arc. */
	static final float SPEED = 1.6F, ARC = 0.2F;

	private final List<EntityType<?>> shots = new ArrayList<>();
	private final List<Float> damage = new ArrayList<>();
	private int next;
	private @Nullable UUID owner, target;

	public AbsorbedShots(EntityType<? extends AbsorbedShots> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	static AbsorbedShots of(ServerLevel level, FallenIcon owner, LivingEntity target) {
		AbsorbedShots orb = new AbsorbedShots(Souls.ABSORBED_SHOTS, level);
		orb.owner = owner.getUUID();
		orb.target = target.getUUID();
		orb.setPos(target.getX(), target.getEyeY() + 8.0, target.getZ());
		owner.release(orb);
		return orb;
	}

	/** Takes these shots, and what each does, to throw. */
	void load(List<EntityType<?>> kinds, List<Float> damages) {
		this.shots.addAll(kinds);
		this.damage.addAll(damages);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.tickCount % EVERY == 0) {
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(), this.getZ(), 25, 0.6, 0.6, 0.6, 0.0);
			level.sendParticles(ParticleTypes.SCULK_SOUL, this.getX(), this.getY(), this.getZ(), 10, 0.6, 0.6, 0.6, 0.0);
		}
		Entity foe = this.target == null ? null : level.getEntity(this.target);
		if (this.next >= this.shots.size() || foe == null || !foe.isAlive()) {
			this.discard();
			return;
		}
		if (this.tickCount > WAIT && this.tickCount % EVERY == 0) {
			this.fire(level, foe);
		}
	}

	private void fire(ServerLevel level, Entity foe) {
		EntityType<?> kind = this.shots.get(this.next);
		float hit = this.damage.get(this.next);
		this.next++;
		if (!(kind.create(level, EntitySpawnReason.TRIGGERED) instanceof Projectile shot)) {
			return;
		}
		double dx = foe.getX() - this.getX(), dy = foe.getEyeY() - this.getY(), dz = foe.getZ() - this.getZ();
		shot.setPos(this.getX(), this.getEyeY(), this.getZ());
		shot.setOwner(this.owner == null ? null : level.getEntity(this.owner));
		shot.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * ARC, dz, SPEED, 1.0F);
		if (shot instanceof AbstractArrow arrow) {
			arrow.setBaseDamage(hit);
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		}
		level.addFreshEntity(shot);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.0;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.owner = uuid(input.getStringOr("owner", ""));
		this.target = uuid(input.getStringOr("target", ""));
		this.next = input.getIntOr("next", 0);
		this.shots.clear();
		this.damage.clear();
		String[] kinds = input.getStringOr("shots", "").split(",");
		String[] hits = input.getStringOr("damage", "").split(",");
		for (int i = 0; i < kinds.length && i < hits.length; i++) {
			Identifier id = Identifier.tryParse(kinds[i]);
			EntityType<?> kind = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
			if (kind == null) {
				continue;
			}
			try {
				this.damage.add(Float.parseFloat(hits[i]));
				this.shots.add(kind);
			} catch (NumberFormatException ignored) {
				// a broken entry: leave it out
			}
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putString("owner", this.owner == null ? "" : this.owner.toString());
		output.putString("target", this.target == null ? "" : this.target.toString());
		output.putInt("next", this.next);
		output.putString("shots", String.join(",", this.shots.stream().map(k -> BuiltInRegistries.ENTITY_TYPE.getKey(k).toString()).toList()));
		output.putString("damage", String.join(",", this.damage.stream().map(String::valueOf).toList()));
	}

	private static @Nullable UUID uuid(String id) {
		try {
			return id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
