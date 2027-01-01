package com.jaymoskingdoms.beasts;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.329) The minotaur, a monster of legend ({@code monsters/Monsters}): a bull-headed giant in gold-banded plate with
 * a great hammer, drawn as eanncrod's Minotaur (Blockbench Workshop, CC BY 4.0). It roams the mountains and comes as a
 * wilderness encounter there. It swings its hammer at anyone close, brings it down in a slam that throws everyone about
 * it off their feet, and from farther off lowers its horns and charges, goring whoever it runs into.
 * <p>
 * Its fight is the one Mythos &amp; Mortals gave its minotaur (Mythos track k5; the moves are our own code, Mythos'
 * classes read only for their timings), shared by the hall minotaur ({@link HallMinotaur}), which has its own numbers:
 * <ul>
 * <li>The first time it sees a foe it roars ({@link #ROAR_TICKS}): everyone within {@link #ROAR_RANGE} blocks is slowed
 * for {@link #ROAR_SLOW_TICKS}, and villagers who don't stand their ground and can see it run.</li>
 * <li>Close in it swings twice, one swing after the other, or now and then shoves ({@link #SHOVE_COOLDOWN}) a foe back.</li>
 * <li>Its overhead (the slam) is told by a red glint in its eyes and a snort; a shield raised against it is knocked out
 * of the hand to the ground.</li>
 * <li>A charge that ends in a wall stuns it for {@link #STUN_TICKS}, taking half again damage meanwhile.</li>
 * <li>It goes after players, guards, soldiers and villagers alike, shows a health bar to everyone within
 * {@link #BAR_RANGE} blocks while it fights, and has Mythos' eight sounds.</li>
 * </ul>
 */
public class Minotaur extends ActingMonster implements GeoEntity {
	static final double HEALTH = 140.0, ARMOR = 10.0, DAMAGE = 14.0, SPEED = 0.27, KNOCKBACK_RESIST = 0.8;
	/** Its swing: how long (ticks), when it lands, its reach. */
	static final int SWING_TICKS = 15, SWING_HIT = 8;
	static final double SWING_REACH = 2.5;
	/** Its slam: how long, when it lands, how far it reaches, how hard, how often (ticks). */
	static final int SLAM_TICKS = 40, SLAM_HIT = 22, SLAM_COOLDOWN = 140;
	static final double SLAM_REACH = 4.5;
	static final float SLAM_DAMAGE = 16.0F;
	/** Its charge: the most it runs (ticks), how fast (blocks a tick), its gore, how often, and the range it charges from. */
	static final int CHARGE_TICKS = 40, CHARGE_COOLDOWN = 200;
	static final double CHARGE_SPEED = 0.55, CHARGE_MIN = 6.0, CHARGE_MAX = 16.0;
	static final float GORE_DAMAGE = 12.0F;
	/** Ticks between blows, and the animation cross-fades. */
	static final int GAP = 12, ANIMATION_BLEND = 4;

	/** Its roar: how long, the tick it bellows, how long it slows (and how hard: Slowness II), how often it may roar again. */
	static final int ROAR_TICKS = 34, ROAR_PEAK = 10, ROAR_SLOW_TICKS = 40, ROAR_SLOW_LEVEL = 1, ROAR_COOLDOWN = 600;
	/** How far its roar carries (blocks). */
	static final double ROAR_RANGE = 16.0;
	/** Its shove: how long, when it lands, how often; its reach, how far it throws, its damage and its share of close blows. */
	static final int SHOVE_TICKS = 19, SHOVE_HIT = 10, SHOVE_COOLDOWN = 100;
	static final double SHOVE_REACH = 2.5, SHOVE_KNOCK = 2.5;
	static final float SHOVE_DAMAGE = 8.0F, SHOVE_CHANCE = 0.35F;
	/** Dazed by a wall it charged into: how long, and how much more it takes meanwhile. */
	static final int STUN_TICKS = 60;
	static final float STUNNED_TAKES = 1.5F;
	/** How long before its overhead lands the red glint and snort warn of it (ticks). */
	static final int TELL_TICKS = 16;
	/** How hard a knocked-away shield is thrown, and how long before it can be picked up again (ticks). */
	static final double SHIELD_THROW = 0.35;
	static final int SHIELD_PICKUP_DELAY = 20;
	/** Its health bar shows to everyone this near (blocks) while it fights. */
	static final double BAR_RANGE = 32.0;
	/** How often its charging sound plays while it runs (ticks). */
	static final int CHARGE_SOUND_EVERY = 10;

	/** Mythos &amp; Mortals' minotaur sounds, for both kinds. */
	public static SoundEvent AMBIENT_SOUND, CHARGE_SOUND, DEATH_SOUND, HURT_SOUND, PUSH_SOUND, ROAR_SOUND, SLAM_SOUND, SWING_SOUND;

	private static final String[] ACTIONS = {"swing_1", "slam", "running", "roar", "shove", "stunned", "swing_2"};
	private static final EntityDataAccessor<Boolean> HOSTILE = SynchedEntityData.defineId(Minotaur.class, EntityDataSerializers.BOOLEAN);
	private static final DustParticleOptions GLINT = new DustParticleOptions(0xFF2A1A, 1.2F);
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	private static final RawAnimation IDLE_CALM = RawAnimation.begin().thenLoop("idle_calm");
	private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
	private static final RawAnimation RUN = RawAnimation.begin().thenLoop("run");
	private static final RawAnimation SLAM = RawAnimation.begin().thenPlay("slam");
	private static final RawAnimation SWING_1 = RawAnimation.begin().thenPlay("swing_1");
	private static final RawAnimation SWING_2 = RawAnimation.begin().thenPlay("swing_2");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int gap, slamCooldown = SLAM_COOLDOWN / 2, chargeCooldown = CHARGE_COOLDOWN / 2, shoveCooldown, roarCooldown;
	private Vec3 chargeDir = Vec3.ZERO;
	/** (Server) the move it last started; whether its second swing follows; whether it had a foe last tick. */
	private @Nullable String current;
	private boolean comboNext, wasHostile;
	/** (Server) whether the blow being struck now goes through part of the foe's armour ({@link #pierce}). */
	private boolean piercing;
	private @Nullable ServerBossEvent bar;

	public Minotaur(EntityType<? extends Minotaur> type, Level level) {
		super(type, level);
		this.xpReward = 40;
	}

	static void registerSounds() {
		AMBIENT_SOUND = sound("ambient");
		CHARGE_SOUND = sound("charge_loop");
		DEATH_SOUND = sound("death");
		HURT_SOUND = sound("hurt");
		PUSH_SOUND = sound("push");
		ROAR_SOUND = sound("roar");
		SLAM_SOUND = sound("slam");
		SWING_SOUND = sound("swing");
	}

	private static SoundEvent sound(String name) {
		net.minecraft.resources.Identifier id = com.jaymoskingdoms.JaymosKingdoms.id("minotaur." + name);
		return net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(HOSTILE, false);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR).add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_RESIST).add(Attributes.FOLLOW_RANGE, 32.0)
			.add(Attributes.STEP_HEIGHT, 1.0);
	}

	// ---- its numbers (the hall minotaur has its own) ---------------------------------------------------------------

	/** A swing's damage. */
	protected float swingDamage() {
		return (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	/** The overhead slam's damage. */
	protected float slamDamage() {
		return SLAM_DAMAGE;
	}

	/** The shove's damage. */
	protected float shoveDamage() {
		return SHOVE_DAMAGE;
	}

	/** The charge's gore. */
	protected float goreDamage() {
		return GORE_DAMAGE;
	}

	/** The share of a foe's armour (and toughness) its slam and gore go through. */
	protected float pierce() {
		return 0.0F;
	}

	/** A swing's length and the tick it lands. */
	protected int swingTicks() {
		return SWING_TICKS;
	}

	protected int swingHit() {
		return SWING_HIT;
	}

	/** The overhead's length and the tick it lands. */
	protected int slamTicks() {
		return SLAM_TICKS;
	}

	protected int slamHit() {
		return SLAM_HIT;
	}

	/** Whether it shows a health bar while it fights (only the hall minotaur). */
	protected boolean barred() {
		return false;
	}

	/** Whether it has a foe (synced, for its stance). */
	public boolean hostile() {
		return this.entityData.get(HOSTILE);
	}

	/** Whether it is still dazed from a wall it charged into. */
	public boolean stunned() {
		return this.acting("stunned");
	}

	@Override
	protected String[] actions() {
		return ACTIONS;
	}

	/** Keep GeckoLib's one-off blows in step with the server move that lands them. */
	@Override
	protected void act(String anim, int ticks) {
		super.act(anim, ticks);
		if (this.level().isClientSide()) {
			return;
		}
		this.current = anim;
		this.animate(anim);
	}

	/** (Server) plays {@code anim}'s one-off animation, where its model has one. */
	protected void animate(String anim) {
		switch (anim) {
			case "swing_1", "shove" -> this.triggerAnim("action", "swing_1");
			case "swing_2" -> this.triggerAnim("action", "swing_2");
			case "slam" -> this.triggerAnim("action", "slam");
			default -> {
			}
		}
	}

	@Override
	protected void onActionEnd() {
		// its first swing is followed by the second
		this.comboNext = "swing_1".equals(this.current);
		this.current = null;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Minotaur>("move", ANIMATION_BLEND, test -> {
			Minotaur minotaur = test.animatable();
			if ("running".equals(minotaur.action())) {
				return test.setAndContinue(RUN);
			}
			if ("stunned".equals(minotaur.action())) {
				// dazed: it stands slack, head down
				return test.setAndContinue(IDLE_CALM);
			}
			if (test.isMoving()) {
				return test.setAndContinue(WALK);
			}
			return test.setAndContinue(minotaur.entityData.get(HOSTILE) ? IDLE : IDLE_CALM);
		}));
		controllers.add(new AnimationController<Minotaur>("action", ANIMATION_BLEND, test -> PlayState.STOP)
			.triggerableAnim("swing_1", SWING_1).triggerableAnim("swing_2", SWING_2).triggerableAnim("slam", SLAM));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true,
			(target, level) -> level.getDifficulty() != Difficulty.PEACEFUL));
		// guards, soldiers and plain villagers alike (all of them villagers)
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.npc.villager.AbstractVillager.class, true));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		this.slamCooldown--;
		this.chargeCooldown--;
		this.shoveCooldown--;
		this.roarCooldown--;
		LivingEntity target = this.getTarget();
		boolean hostile = target != null && target.isAlive();
		if (this.entityData.get(HOSTILE) != hostile) {
			this.entityData.set(HOSTILE, hostile);
		}
		this.updateBar(level, hostile);
		if (this.acting("running")) {
			this.charge(level);
			return;
		}
		if (this.acting()) {
			this.getNavigation().stop();
			if (target != null && !this.stunned()) {
				this.getLookControl().setLookAt(target, 30.0F, 30.0F);
			}
			this.moveFrame(level);
			return;
		}
		if (!hostile) {
			this.wasHostile = false;
			this.comboNext = false;
			return;
		}
		if (!this.wasHostile) {
			// a foe first seen: it roars before it fights
			this.wasHostile = true;
			if (this.roarCooldown <= 0) {
				this.roarCooldown = ROAR_COOLDOWN;
				this.getLookControl().setLookAt(target, 30.0F, 30.0F);
				this.act("roar", ROAR_TICKS);
				return;
			}
		}
		double d = this.distanceTo(target);
		this.getLookControl().setLookAt(target, 30.0F, 30.0F);
		if (this.comboNext) {
			this.comboNext = false;
			if (d < SWING_REACH + 1.0) {
				this.act("swing_2", this.swingTicks());
				this.gap = GAP;
				return;
			}
		}
		if (--this.gap > 0) {
			this.getNavigation().moveTo(target, 1.1);
			return;
		}
		if (d > CHARGE_MIN && d < CHARGE_MAX && this.chargeCooldown <= 0 && this.hasLineOfSight(target)) {
			Vec3 to = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
			this.chargeDir = to.normalize();
			this.chargeCooldown = CHARGE_COOLDOWN;
			this.act("running", CHARGE_TICKS);
		} else if (d < SLAM_REACH && this.slamCooldown <= 0) {
			this.slamCooldown = SLAM_COOLDOWN;
			this.act("slam", this.slamTicks());
		} else if (d < SHOVE_REACH + 1.0 && this.shoveCooldown <= 0 && this.random.nextFloat() < SHOVE_CHANCE) {
			this.shoveCooldown = SHOVE_COOLDOWN;
			this.act("shove", SHOVE_TICKS);
		} else if (d < SWING_REACH + 1.0) {
			this.act("swing_1", this.swingTicks());
		} else {
			this.getNavigation().moveTo(target, 1.1);
			return;
		}
		this.gap = GAP;
	}

	/** (Server) one tick of the move it is making: its blow lands, its overhead is told, its roar sounds. */
	private void moveFrame(ServerLevel level) {
		int run = this.actionRun();
		if ((this.acting("swing_1") || this.acting("swing_2")) && run == this.swingHit()) {
			this.strike(level, this.swingDamage(), SWING_REACH, true, 0.8, 0.1);
			this.playSound(SWING_SOUND, 1.2F, 1.0F);
		} else if (this.acting("slam")) {
			int tell = this.slamHit() - TELL_TICKS;
			if (run == tell) {
				this.playSound(SoundEvents.HOGLIN_ANGRY, 1.5F, 0.6F);
			}
			if (run >= tell && run < this.slamHit()) {
				this.glint(level);
			}
			if (run == this.slamHit()) {
				this.slam(level);
			}
		} else if (this.acting("shove") && run == SHOVE_HIT) {
			this.strike(level, this.shoveDamage(), SHOVE_REACH, true, SHOVE_KNOCK, 0.3);
			this.playSound(PUSH_SOUND, 1.2F, 1.0F);
		} else if (this.acting("roar") && run == ROAR_PEAK) {
			this.roar(level);
		}
	}

	/** The overhead's tell: a red glint in its eyes. */
	private void glint(ServerLevel level) {
		Vec3 eyes = this.getEyePosition().add(Vec3.directionFromRotation(0.0F, this.getYHeadRot()).scale(0.5));
		level.sendParticles(GLINT, eyes.x, eyes.y, eyes.z, 2, 0.15, 0.05, 0.15, 0.0);
	}

	/** Its roar: everyone near slowed, villagers who don't stand their ground running. */
	private void roar(ServerLevel level) {
		this.playSound(ROAR_SOUND, 3.0F, 1.0F);
		double r2 = ROAR_RANGE * ROAR_RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(ROAR_RANGE),
			e -> e != this && e.isAlive() && !(e instanceof Minotaur) && e.distanceToSqr(this) <= r2)) {
			if (e instanceof Player player && (player.isCreative() || player.isSpectator())) {
				continue;
			}
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ROAR_SLOW_TICKS, ROAR_SLOW_LEVEL, false, true, true), this);
			if (e instanceof Villager villager && !com.jaymoskingdoms.BlastFright.standsGround(villager)
				&& com.jaymoskingdoms.Sightlines.sees(level, villager, this, ROAR_RANGE)) {
				com.jaymoskingdoms.Frights.scare(level, villager, this.position());
			}
		}
	}

	/** Charging: head down along its line, goring whoever it meets; a wall stops it, stunned. */
	private void charge(ServerLevel level) {
		this.getNavigation().stop();
		this.setYRot((float) (Math.atan2(this.chargeDir.z, this.chargeDir.x) * 180.0 / Math.PI) - 90.0F);
		this.yBodyRot = this.getYRot();
		this.setDeltaMovement(this.chargeDir.x * CHARGE_SPEED, this.getDeltaMovement().y, this.chargeDir.z * CHARGE_SPEED);
		if (this.actionRun() % CHARGE_SOUND_EVERY == 1) {
			this.playSound(CHARGE_SOUND, 1.5F, 1.0F);
		}
		this.piercing = true;
		int gored = this.strike(level, this.goreDamage(), 0.6, true, 2.0, 0.4);
		this.piercing = false;
		if (gored > 0) {
			this.playSound(SoundEvents.RAVAGER_ATTACK, 1.5F, 0.8F);
			this.stopActing();
			this.gap = GAP;
		} else if (this.horizontalCollision && this.actionRun() > 4) {
			this.playSound(SoundEvents.ANVIL_LAND, 1.0F, 0.5F);
			this.stopActing();
			this.act("stunned", STUN_TICKS);
			this.gap = GAP;
		}
	}

	/** The overhead slam: the ground breaks round it, everyone near thrown up, any shield raised against it knocked away. */
	private void slam(ServerLevel level) {
		List<LivingEntity> shielded = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(SLAM_REACH),
			e -> e != this && e.isAlive() && this.strikes(e) && this.shieldRaised(e))) {
			shielded.add(e);
		}
		this.piercing = true;
		this.strike(level, this.slamDamage(), SLAM_REACH, false, 1.2, 0.6);
		this.piercing = false;
		for (LivingEntity e : shielded) {
			this.knockShield(level, e);
		}
		BlockPos below = this.blockPosition().below();
		BlockState ground = level.getBlockState(below);
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), this.getX(), this.getY() + 0.1, this.getZ(), 60, 2.0, 0.2, 2.0, 0.2);
		}
		level.sendParticles(ParticleTypes.EXPLOSION, this.getX(), this.getY() + 0.2, this.getZ(), 3, 1.5, 0.1, 1.5, 0.0);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SLAM_SOUND, SoundSource.HOSTILE, 2.0F, 1.0F);
	}

	/** Whether {@code e} holds a shield up facing it. */
	private boolean shieldRaised(LivingEntity e) {
		boolean raised = e.isBlocking() || e instanceof Mob mob && com.jaymoskingdoms.fight.tactics.MobShields.guarding(mob);
		if (!raised) {
			return false;
		}
		Vec3 toMe = this.position().subtract(e.position()).multiply(1.0, 0.0, 1.0);
		Vec3 facing = e.getLookAngle().multiply(1.0, 0.0, 1.0);
		return toMe.lengthSqr() < 0.01 || facing.lengthSqr() < 0.01 || toMe.normalize().dot(facing.normalize()) > 0.0;
	}

	/** {@code e}'s shield is struck out of its hand and lands on the ground near it. */
	private void knockShield(ServerLevel level, LivingEntity e) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = e.getItemInHand(hand);
			if (!held.has(DataComponents.BLOCKS_ATTACKS)) {
				continue;
			}
			e.stopUsingItem();
			e.setItemInHand(hand, ItemStack.EMPTY);
			Vec3 away = e.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 0.01 ? Vec3.ZERO : away.normalize().scale(SHIELD_THROW);
			ItemEntity dropped = new ItemEntity(level, e.getX(), e.getY() + 1.0, e.getZ(), held);
			dropped.setDeltaMovement(away.x, 0.25, away.z);
			dropped.setPickUpDelay(SHIELD_PICKUP_DELAY);
			level.addFreshEntity(dropped);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.2F, 0.6F);
			return;
		}
	}

	@Override
	protected float blowOn(LivingEntity e, DamageSource source, float damage) {
		float pierce = this.piercing ? this.pierce() : 0.0F;
		if (pierce <= 0.0F) {
			return damage;
		}
		float armour = e.getArmorValue(), tough = (float) e.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
		float full = CombatRules.getDamageAfterAbsorb(e, damage, source, armour, tough);
		float through = CombatRules.getDamageAfterAbsorb(e, damage, source, armour * (1.0F - pierce), tough * (1.0F - pierce));
		return full > 0.0F ? damage * through / full : damage;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return super.hurtServer(level, source, this.stunned() ? amount * STUNNED_TAKES : amount);
	}

	// ---- its bar ---------------------------------------------------------------------------------------------------

	/** While it fights, everyone within {@link #BAR_RANGE} sees its health bar. */
	private void updateBar(ServerLevel level, boolean fighting) {
		if (!this.barred()) {
			return;
		}
		if (!fighting) {
			if (this.bar != null) {
				this.bar.removeAllPlayers();
			}
			return;
		}
		if (this.bar == null) {
			this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
		}
		this.bar.setProgress(this.getHealth() / this.getMaxHealth());
		double r2 = BAR_RANGE * BAR_RANGE;
		for (ServerPlayer player : List.copyOf(this.bar.getPlayers())) {
			if (player.isRemoved() || player.level() != level || player.distanceToSqr(this) > r2) {
				this.bar.removePlayer(player);
			}
		}
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(this) <= r2 && !this.bar.getPlayers().contains(player)) {
				this.bar.addPlayer(player);
			}
		}
	}

	@Override
	public void remove(RemovalReason reason) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
			this.bar = null;
		}
		super.remove(reason);
	}

	@Override
	public void die(DamageSource source) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
			this.bar = null;
		}
		super.die(source);
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
		// (its blows are its own moves)
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return AMBIENT_SOUND;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return HURT_SOUND;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return DEATH_SOUND;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.RAVAGER_STEP, 0.8F, 0.9F);
	}
}
