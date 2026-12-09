package com.jaymoskingdoms.powder;

import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A powder charge laid down ({@link Explosives}): a trap or a mine. Whoever steps on it once it has armed sets it off, its
 * setter too; its setter can sneak and use it to take it back. It remembers who laid it, when, and the spell of the
 * blueprint fitted to it.
 */
public abstract class PlacedCharge extends Entity {
	/** Who laid it (a UUID's text, empty if no one): its setter sees a hidden trap. */
	static final EntityDataAccessor<String> OWNER = SynchedEntityData.defineId(PlacedCharge.class, EntityDataSerializers.STRING);

	private @Nullable String spell;
	private long laidAt;
	private int age;
	private boolean counted;

	protected PlacedCharge(EntityType<? extends PlacedCharge> type, Level level) {
		super(type, level);
	}

	/** Lays it at {@code at} for {@code owner}, with the spell of {@code from} (the item it was). */
	void lay(Vec3 at, float yaw, @Nullable Player owner, ItemStack from) {
		this.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		this.entityData.set(OWNER, owner == null ? "" : owner.getUUID().toString());
		this.spell = Explosives.spellOf(from);
		this.laidAt = this.level().getGameTime();
	}

	public @Nullable UUID owner() {
		String s = this.entityData.get(OWNER);
		try {
			return s.isEmpty() ? null : UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	long laidAt() {
		return this.laidAt;
	}

	@Nullable String spell() {
		return this.spell;
	}

	/** It as an item again, its blueprint's spell kept. */
	abstract ItemStack asItem();

	/** It goes off. */
	abstract void explode();

	/** Whether {@code body} standing where it is sets it off. */
	protected boolean steppedOnBy(LivingEntity body) {
		return body.isAlive() && !body.isSpectator() && !(body instanceof Player p && p.isCreative())
			&& body.getBoundingBox().intersects(this.getBoundingBox().inflate(0.1, 0.4, 0.1));
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (!this.counted && this.owner() != null) {
			this.counted = true;
			Explosives.placed(level, this.owner(), this);
		}
		if (++this.age < Explosives.ARM_TICKS || this.isRemoved()) {
			return;
		}
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.5, 1.0, 0.5))) {
			if (this.steppedOnBy(body)) {
				this.trip(body);
				return;
			}
		}
	}

	/** {@code body} stepped on it. */
	protected void trip(LivingEntity body) {
		this.explode();
	}

	/** Gone from the world for good. */
	protected void spent() {
		Explosives.gone(this.owner(), this);
		this.discard();
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (!player.isShiftKeyDown() || !player.getUUID().equals(this.owner())) {
			return InteractionResult.PASS;
		}
		if (this.level() instanceof ServerLevel) {
			Explosives.takeBack(this);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return false;
	}

	@Override
	public ItemStack getPickResult() {
		return this.asItem();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(OWNER, "");
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		this.entityData.set(OWNER, in.getStringOr("Owner", ""));
		String s = in.getStringOr("Spell", "");
		this.spell = s.isEmpty() ? null : s;
		this.laidAt = in.getLongOr("LaidAt", 0L);
		this.age = in.getIntOr("Age", Explosives.ARM_TICKS);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putString("Owner", this.entityData.get(OWNER));
		out.putString("Spell", this.spell == null ? "" : this.spell);
		out.putLong("LaidAt", this.laidAt);
		out.putInt("Age", this.age);
	}
}
