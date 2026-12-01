package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

/**
 * A spirit panther of the ancestral dream ({@link AncestralDream}): a great cat of pale light (drawn on the ocelot's frame, black
 * and see-through, by the client's {@code SpiritPantherRenderer}). It answers only to the dream: it hunts the dreamer it was
 * sent at, leaves no body, drops nothing, and is gone when the dream ends. The last of a trial is a great one, bigger and
 * stronger ({@link #setGreat}).
 */
public class SpiritPanther extends Monster {
	static final double HEALTH = 16.0, DAMAGE = 3.0, SPEED = 0.36;
	static final double GREAT_HEALTH = 40.0, GREAT_DAMAGE = 5.0;
	/** How much bigger the great one is drawn. */
	public static final float GREAT_SCALE = 1.5F;

	public static EntityType<SpiritPanther> TYPE;

	private static final EntityDataAccessor<Boolean> GREAT = SynchedEntityData.defineId(SpiritPanther.class, EntityDataSerializers.BOOLEAN);

	public SpiritPanther(EntityType<? extends SpiritPanther> type, Level level) {
		super(type, level);
		this.xpReward = 0;
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("spirit_panther"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SpiritPanther>of(SpiritPanther::new, MobCategory.MISC)
			.sized(0.9F, 1.0F).clientTrackingRange(8).noLootTable().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, createAttributes());
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.FOLLOW_RANGE, 32.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(GREAT, false);
	}

	public boolean great() {
		return this.entityData.get(GREAT);
	}

	void setGreat(boolean great) {
		this.entityData.set(GREAT, great);
		if (great) {
			getAttribute(Attributes.MAX_HEALTH).setBaseValue(GREAT_HEALTH);
			getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(GREAT_DAMAGE);
			setHealth((float) GREAT_HEALTH);
		}
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new LeapAtTargetGoal(this, 0.4F));
		this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.2, true));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (level() instanceof ServerLevel level && this.tickCount % 8 == 0) {
			level.sendParticles(MagicFx.mote(AncestralDream.SPIRIT, 0.5F), getX(), getY() + 0.5, getZ(), 1, 0.3, 0.2, 0.3, 0.0);
		}
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) {
			level.sendParticles(MagicFx.mote(AncestralDream.SPIRIT, 1.2F), getX(), getY() + 0.6, getZ(), 20, 0.4, 0.3, 0.4, 0.03);
		}
	}

	@Override
	protected void tickDeath() {
		// it fades at once, nothing left lying
		if (!level().isClientSide() && !isRemoved()) {
			remove(RemovalReason.KILLED);
		}
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.OCELOT_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.OCELOT_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.OCELOT_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return great() ? 0.5F : 0.7F;
	}
}
