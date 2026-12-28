package com.jaymospowers.power.zfighter.farshore.life;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What every beast of the Far Shore shares: its kind ({@link ShoreKind}: how strong it is, how big, what it sounds like), the one thing
 * it's doing out of the ordinary ({@link #special}, shown on every screen), how it's drawn (GeckoLib; models by
 * {@code tools/gen_shore_beasts.py}), and how it grows with whoever it meets ({@link #grow}).
 */
public abstract class ShoreBeast extends PathfinderMob implements GeoEntity {
	private static final EntityDataAccessor<Boolean> SPECIAL = SynchedEntityData.defineId(ShoreBeast.class, EntityDataSerializers.BOOLEAN);
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), WALK = RawAnimation.begin().thenLoop("walk"), ATTACK = RawAnimation.begin().thenPlay("attack");
	private static final Identifier GROWN = JaymosPowers.id("far_shore_grown");
	/** Whoever meets one has this many levels for it to be twice as strong, and it's never more than this much stronger. */
	private static final double LEVELS = 60.0, MOST = 2.5;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** One that belongs here stays; one that was only passing goes when nobody's near. */
	private boolean kept;

	protected ShoreBeast(EntityType<? extends ShoreBeast> type, Level level) {
		super(type, level);
		this.xpReward = this.kind().hostile ? 12 : 4;
	}

	public abstract ShoreKind kind();

	static AttributeSupplier.Builder attributes(ShoreKind kind) {
		// (the grazers follow held food, and a mob that does without a TEMPT_RANGE stops the server)
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, kind.health).add(Attributes.ATTACK_DAMAGE, kind.damage).add(Attributes.ARMOR, kind.armor)
			.add(Attributes.MOVEMENT_SPEED, kind.speed).add(Attributes.FOLLOW_RANGE, 32.0).add(Attributes.TEMPT_RANGE, 10.0).add(Attributes.STEP_HEIGHT, kind.wide > 1.2F ? 1.2 : 0.7)
			.add(Attributes.KNOCKBACK_RESISTANCE, kind.wide > 1.4F ? 0.8 : 0.2);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SPECIAL, false);
	}

	public final boolean special() {
		return this.entityData.get(SPECIAL);
	}

	protected final void special(boolean on) {
		this.entityData.set(SPECIAL, on);
	}

	/** It's as strong as the world round it is for {@code player}: harder the more they've learned. */
	public final void grow(Player player) {
		double more = Math.min(MOST, 1.0 + player.experienceLevel / LEVELS) - 1.0;
		set(Attributes.MAX_HEALTH, more);
		set(Attributes.ATTACK_DAMAGE, more * 0.6);
		this.setHealth(this.getMaxHealth());
	}

	private void set(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double more) {
		AttributeInstance instance = this.getAttribute(attribute);
		if (instance != null) {
			instance.addOrReplacePermanentModifier(new AttributeModifier(GROWN, more, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}

	/** This one is somebody's, or stands for something: it never goes by itself. */
	protected final void keep() {
		this.kept = true;
	}

	protected final boolean kept() {
		return this.kept;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return !this.kept && !this.hasCustomName();
	}

	/** Whether {@code player} is worth going for. */
	protected static boolean fair(@Nullable LivingEntity player) {
		return player != null && player.isAlive() && !(player instanceof Player p && (p.isCreative() || p.isSpectator()));
	}

	/** The nearest player worth going for within {@code reach}, or null. */
	protected final @Nullable Player nearest(double reach) {
		Player best = null;
		double least = reach * reach;
		for (Player player : this.level().players()) {
			double off = player.distanceToSqr(this);
			if (fair(player) && off < least) {
				best = player;
				least = off;
			}
		}
		return best;
	}

	/** Struck: with its own bite or blow shown. */
	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		this.strikes();
		return super.doHurtTarget(level, target);
	}

	/** Its attack shown. */
	protected final void strikes() {
		this.triggerAnim("act", "attack");
	}

	/** Everyone round {@code at} but its own kind struck for {@code damage} and thrown off. */
	protected final void bursts(ServerLevel level, Vec3 at, double reach, float damage, double throwing) {
		for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(reach), e -> !(e instanceof ShoreBeast) && fair(e) && e.position().distanceTo(at) < reach + e.getBbWidth() * 0.5)) {
			if (one.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				Vec3 away = one.position().subtract(at).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(throwing);
				one.push(away.x, throwing * 0.5, away.z);
				one.needsSync = true;
			}
		}
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		// (Twain's are used to it)
		return ShoreWorld.of(this.level()) != ShoreWorld.TWAIN && super.causeFallDamage(distance, multiplier, source);
	}

	// ---- its voice

	private static SoundEvent sound(String id) {
		return BuiltInRegistries.SOUND_EVENT.getValue(Identifier.withDefaultNamespace(id));
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return this.kind().voice.isEmpty() ? null : sound(this.kind().voice);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return sound(this.kind().hurt);
	}

	@Override
	protected SoundEvent getDeathSound() {
		return sound(this.kind().dies);
	}

	@Override
	public float getVoicePitch() {
		return this.kind().pitch * (0.92F + this.random.nextFloat() * 0.16F);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("kept", this.kept);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.kept = input.getBooleanOr("kept", false);
	}

	// ---- GeckoLib

	/** What its special looks like: held for as long as it lasts, unless its model has none. */
	private RawAnimation held() {
		return this.kind().holds ? RawAnimation.begin().thenPlayAndHold("special") : RawAnimation.begin().thenLoop("special");
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		RawAnimation held = this.held();
		controllers.add(new AnimationController<ShoreBeast>("move", 5, test -> test.setAndContinue(this.kind().shows && test.animatable().special() ? held : test.isMoving() ? WALK : IDLE)));
		controllers.add(new AnimationController<ShoreBeast>("act", 2, test -> PlayState.STOP).triggerableAnim("attack", ATTACK));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
