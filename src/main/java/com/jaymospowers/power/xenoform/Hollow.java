package com.jaymospowers.power.xenoform;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The hollow: the mindless things that drop out of a tear in the sky ({@link SkyTear}). Tall, long-limbed shapes of void
 * (drawn on the enderman's frame, filled with the void's starfield, by the client's {@code HollowRenderer}). They don't
 * think: they walk to the nearest living thing, folk or beast, and strike it. They take no harm from the fall, never go
 * down (body/simple), and come apart into nothing (no corpse; Kitchen's no_corpse tag). Each one remembers its tear, so
 * putting one down weakens it.
 */
public class Hollow extends Monster {
	static final double HEALTH = 30.0, DAMAGE = 6.0, SPEED = 0.27, FOLLOW = 32.0, STEADY = 0.5;

	public static EntityType<Hollow> TYPE;

	/** The tear it dropped out of. */
	private @Nullable UUID tear;

	public Hollow(EntityType<? extends Hollow> type, Level level) {
		super(type, level);
		this.xpReward = 8;
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("hollow"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Hollow>of(Hollow::new, MobCategory.MONSTER)
			.sized(0.6F, 2.9F).eyeHeight(2.55F).clientTrackingRange(10).noLootTable().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, createAttributes());
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.KNOCKBACK_RESISTANCE, STEADY);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 12.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, Hollow.class));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		// anything else alive: folk and beasts alike, never its own or another monster
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
			(target, level) -> !(target instanceof Hollow) && !(target instanceof Enemy) && !(target instanceof Player)
				&& !(target instanceof net.minecraft.world.entity.decoration.ArmorStand)));
	}

	void from(SkyTear tear) {
		this.tear = tear.getUUID();
	}

	/** The tear it came from (null: none, or forgotten). */
	@Nullable UUID tear() {
		return this.tear;
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (level() instanceof ServerLevel level && this.tickCount % 10 == 0) {
			level.sendParticles(MagicFx.mote(SkyTear.VOID, 0.8F), getX(), getY() + getBbHeight() * 0.6, getZ(), 1, 0.25, 0.6, 0.25, 0.0);
		}
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) {
			// it comes apart into nothing
			level.sendParticles(MagicFx.miasma(SkyTear.VOID, 2.0F), getX(), getY() + 1.4, getZ(), 30, 0.4, 0.9, 0.4, 0.02);
			MagicFx.blast(level, getX(), getY() + 1.4, getZ(), 1.2F, SkyTear.VOID);
		}
	}

	@Override
	protected void tickDeath() {
		// gone at once, not left lying
		if (!level().isClientSide() && !isRemoved()) {
			remove(RemovalReason.KILLED);
		}
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.ENDERMAN_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ENDERMAN_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.ENDERMAN_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.45F + getRandom().nextFloat() * 0.1F;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (this.tear != null) {
			output.store("tear", UUIDUtil.CODEC, this.tear);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.tear = input.read("tear", UUIDUtil.CODEC).orElse(null);
	}
}
