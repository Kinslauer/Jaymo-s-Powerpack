package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The Night Prowler, the moon's half of the pair of knights the Chaos Orb calls down: Soulslike Weaponry's
 * {@code NightProwler}, rewritten. By night, or in her second phase, she's empowered: her blows hit harder, slow, and heal
 * her when they kill, and when struck she may slip away (or close on whoever struck her from afar), and below half her health
 * she drinks in shots. She fights with darkness ({@link NightProwlerGoal}): a scythe, edges of night, blackflame, skulls,
 * moonlight, fog, summoned ghosts and Forlorn, and while her twin walks she flies over their foe. When her twin falls (or she
 * has none) she rises again whole in her second phase, with Eclipse and Lunar Displacement.
 */
public class NightProwler extends SoulsBoss implements Twin, Twin.Flier, GeoEntity {
	static final double HEALTH = 500.0, ARMOR = 10.0, DAMAGE = 20.0, SPEED = 0.3, FOLLOW = 120.0, KNOCKBACK = 10.0, FLYING_SPEED = 0.8;
	static final int XP = 500;
	/** Her death in each phase, her spawning, and her rise into her second phase (ticks). */
	static final int DEATH_TICKS = 80, DEATH_TICKS_TWO = 140, SPAWN_TICKS = 50, TRANSITION_TICKS = 120;
	/** When in her rise she screams, and when it bursts (ticks). */
	static final int TRANSITION_SOUND = 78, TRANSITION_BURST = 81;
	/** The odds she slips a blow while empowered (shots more), and how far she then goes. */
	static final float SLIP_CHANCE = 0.3F, SLIP_SHOT = 1.5F;
	static final double CLOSE_IN_SQ = 250.0, SLIP_REACH = 16.0;
	/** What a shot heals her below half health while empowered, and what her moves take off harm. */
	static final float SHOT_HEAL = 5.0F, ECLIPSE_CUT = 0.75F, BLAST_CUT = 0.25F;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(NightProwler.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> PHASE_TWO = SynchedEntityData.defineId(NightProwler.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> RISING = SynchedEntityData.defineId(NightProwler.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(NightProwler.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable UUID partner;
	private int transitionTicks, spawnTicks;

	public NightProwler(EntityType<? extends NightProwler> type, Level level) {
		super(type, level, BossEvent.BossBarColor.PURPLE);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.FLYING_SPEED, FLYING_SPEED);
	}

	/** Her moves, each one animation in each phase. */
	public enum Move {
		IDLE, DEATH, SPAWN, TRINITY, REAPING_SLASH, NIGHTS_EMBRACE, RIPPLE_FANG, BLADES_REACH, SOUL_REAPER, DIMINISHING_LIGHT, DARKNESS_RISE,
		ECLIPSE, ENGULF, BLACKFLAME_SNAKE, LUNAR_DISPLACEMENT, DEATHBRINGERS_GRASP;

		/** The moves only her first phase has, and only her second. */
		boolean firstOnly() {
			return this == REAPING_SLASH;
		}

		boolean secondOnly() {
			return this == ECLIPSE || this == LUNAR_DISPLACEMENT;
		}

		private String anim() {
			return this == DEATHBRINGERS_GRASP ? "deaths_grasp" : this.name().toLowerCase(Locale.ROOT);
		}

		final RawAnimation one = RawAnimation.begin().thenLoop(this.anim() + "_1");
		final RawAnimation two = RawAnimation.begin().thenLoop(this.anim() + "_2");
	}

	static final RawAnimation DEATH_ONE = RawAnimation.begin().thenLoop("death_1"), DEATH_TWO = RawAnimation.begin().thenLoop("death_2");
	static final RawAnimation WINGS_ONE = RawAnimation.begin().thenLoop("wings_1"), WINGS_TWO = RawAnimation.begin().thenLoop("wings_2"),
		FLYING_ONE = RawAnimation.begin().thenLoop("flying_1"), FLYING_TWO = RawAnimation.begin().thenLoop("flying_2"),
		CAPE = RawAnimation.begin().thenLoop("cape_2"), EMPTY_ONE = RawAnimation.begin().thenLoop("empty_1"),
		EMPTY_TWO = RawAnimation.begin().thenLoop("empty_2");
	static final RawAnimation RISE = RawAnimation.begin().thenPlay("start_phase_2"), SPAWN = RawAnimation.begin().thenPlay("spawn_1");

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new NightProwlerGoal(this));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(5, new HurtByTargetGoal(this, NightProwler.class, DayStalker.class, SoulReaperGhost.class, Forlorn.class,
			Warmth.class));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MOVE, Move.IDLE.ordinal());
		builder.define(PHASE_TWO, false);
		builder.define(RISING, false);
		builder.define(FLYING, false);
	}

	public Move move() {
		int i = this.entityData.get(MOVE);
		return i >= 0 && i < Move.values().length ? Move.values()[i] : Move.IDLE;
	}

	void setMove(Move move) {
		this.entityData.set(MOVE, move.ordinal());
	}

	public boolean phaseTwo() {
		return this.entityData.get(PHASE_TWO);
	}

	/** Whether she's rising into her second phase (she can't be harmed, and stands healing). */
	public boolean rising() {
		return this.entityData.get(RISING);
	}

	@Override
	public boolean flying() {
		return this.entityData.get(FLYING);
	}

	@Override
	public void setFlying(boolean flying) {
		this.entityData.set(FLYING, flying);
		this.setNoGravity(flying);
	}

	boolean spawning() {
		return this.move() == Move.SPAWN;
	}

	/** By night, or in her second phase, her blows bite deeper and she slips away from harm. */
	public boolean empowered() {
		return this.phaseTwo() || this.level().isDarkOutside();
	}

	/** Binds her to her twin (the Day Stalker, who comes with her from the Chaos Orb). */
	public void pair(Entity twin) {
		this.partner = twin.getUUID();
	}

	@Override
	public boolean isPartner(Entity other) {
		return this.partner != null && this.partner.equals(other.getUUID());
	}

	/** Her twin and the souls she calls up stand with her. */
	@Override
	public boolean considersEntityAsAlly(Entity other) {
		return this.isPartner(other) || other instanceof SoulReaperGhost || other instanceof Forlorn || super.considersEntityAsAlly(other);
	}

	/** Her twin, while it lives where she is. */
	@Nullable LivingEntity partner(ServerLevel level) {
		return this.partner != null && level.getEntity(this.partner) instanceof LivingEntity twin && twin.isAlive() ? twin : null;
	}

	/** Has her come in as the old mod's summons does: a moment standing before she fights. */
	public void arrive() {
		this.spawnTicks = 0;
		this.setMove(Move.SPAWN);
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
		if (reason == EntitySpawnReason.SPAWN_ITEM_USE || reason == EntitySpawnReason.MOB_SUMMONED) {
			this.arrive();
		}
		return out;
	}

	@Override
	protected int xp() {
		return XP;
	}

	@Override
	protected int deathTicks() {
		return this.phaseTwo() ? DEATH_TICKS_TWO : DEATH_TICKS;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.spawning()) {
			this.getNavigation().stop();
			if (this.spawnTicks++ == 0) {
				level.playSound(null, this.blockPosition(), Souls.HARD_BOSS_SPAWN, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.spawnTicks >= SPAWN_TICKS) {
				this.setMove(Move.IDLE);
				// her twin's partner switch decides which of them flies
				this.setFlying(false);
			}
			return;
		}
		if (!this.phaseTwo() && !this.rising() && this.partner(level) == null) {
			this.removeAllEffects();
			this.entityData.set(RISING, true);
			this.transitionTicks = 0;
			this.setFlying(false);
			this.setMove(Move.IDLE);
		}
		if (this.rising()) {
			this.rise(level);
		}
	}

	/** Her rise into her second phase: standing, healing to full, a scream, then a burst of darkness. */
	private void rise(ServerLevel level) {
		this.transitionTicks++;
		this.getNavigation().stop();
		this.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 255, false, false));
		this.setFlying(false);
		this.heal(this.getMaxHealth() / (TRANSITION_TICKS - 40));
		if (this.transitionTicks == TRANSITION_SOUND) {
			level.playSound(null, this.blockPosition(), Souls.PARTNER_DIES, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.transitionTicks == TRANSITION_BURST) {
			level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 2.0, this.getZ(), 600, 2.0, 2.0, 2.0, 0.4);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 2.0, this.getZ(), 400, 2.0, 2.0, 2.0, 0.3);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(4.0), e -> e != this && e.isAlive()
				&& !Twin.spared(this, e))) {
				if (e.hurtServer(level, this.damageSources().mobAttack(this), 50.0F)) {
					e.knockback(4.0, this.getX() - e.getX(), this.getZ() - e.getZ(), this.damageSources().mobAttack(this), 0.0F);
				}
			}
		}
		if (this.transitionTicks >= TRANSITION_TICKS) {
			this.entityData.set(RISING, false);
			this.entityData.set(PHASE_TWO, true);
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide() && !this.isDeadOrDying() && this.getHealth() < this.getMaxHealth() / 2.0F && this.random.nextInt(3) == 0) {
			this.level().addParticle(this.random.nextBoolean() ? ParticleTypes.END_ROD : ParticleTypes.SQUID_INK, this.getRandomX(1.0),
				this.getRandomY(), this.getRandomZ(1.0), 0.0, 0.02, 0.0);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.rising() || this.spawning() || source.is(DamageTypeTags.IS_FALL)) {
			return false;
		}
		boolean shot = source.getDirectEntity() instanceof Projectile;
		if (this.empowered() && this.move() == Move.IDLE && !this.flying() && source.getEntity() instanceof LivingEntity attacker
			&& this.random.nextFloat() < SLIP_CHANCE * (shot ? SLIP_SHOT : 1.0F)) {
			boolean moved = this.distanceToSqr(attacker) > CLOSE_IN_SQ ? this.teleportNear(attacker.getX(), attacker.getY(), attacker.getZ(), 6.0, 0.0, 0.0)
				: this.teleportNear(this.getX(), this.getY(), this.getZ(), SLIP_REACH, -4.0, 11.0);
			if (moved) {
				return false;
			}
		}
		if (this.empowered() && shot && this.getHealth() < this.getMaxHealth() / 2.0F) {
			level.playSound(null, this.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.0F, 1.0F);
			this.heal(SHOT_HEAL);
			return false;
		}
		if (this.move() == Move.ECLIPSE) {
			amount *= ECLIPSE_CUT;
		}
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			amount *= BLAST_CUT;
		}
		return super.hurtServer(level, source, amount);
	}

	/** Tries a few times to slip to a spot round (x, y, z), `reach` across and `low` to `high` up; she needs ground, not water. */
	boolean teleportNear(double x, double y, double z, double reach, double low, double high) {
		for (int i = 0; i < 16; i++) {
			double tx = x + (this.random.nextDouble() - 0.5) * 2.0 * reach;
			double ty = y + low + this.random.nextDouble() * (high - low);
			double tz = z + (this.random.nextDouble() - 0.5) * 2.0 * reach;
			if (this.slipTo(tx, ty, tz)) {
				return true;
			}
		}
		return false;
	}

	/** Slips to (x, y, z) if there's ground under it and no water; sounds as an enderman does. */
	boolean slipTo(double x, double y, double z) {
		BlockPos at = BlockPos.containing(x, y, z);
		if (!this.level().getFluidState(at).isEmpty()) {
			return false;
		}
		double ox = this.getX(), oy = this.getY(), oz = this.getZ();
		if (!this.randomTeleport(x, y, z, true, state -> false)) {
			return false;
		}
		this.level().playSound(null, ox, oy, oz, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
		this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
		return true;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setMove(Move.DEATH);
		this.setFlying(false);
	}

	@Override
	protected void died(ServerLevel level) {
		level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 2.0, this.getZ(), 150, 1.5, 3.0, 1.5, 0.05);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 2.0, this.getZ(), 100, 1.5, 3.0, 1.5, 0.05);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("phase_two", this.phaseTwo());
		output.putBoolean("rising", this.rising());
		output.putBoolean("flying", this.flying());
		output.putInt("transition", this.transitionTicks);
		output.putString("partner", this.partner == null ? "" : this.partner.toString());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(PHASE_TWO, input.getBooleanOr("phase_two", false));
		this.entityData.set(RISING, input.getBooleanOr("rising", false));
		this.setFlying(input.getBooleanOr("flying", false));
		this.transitionTicks = input.getIntOr("transition", 0);
		String id = input.getStringOr("partner", "");
		try {
			this.partner = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException ignored) {
			this.partner = null;
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<NightProwler>("idles", 0, test -> {
			NightProwler me = test.animatable();
			if (me.move() == Move.DEATH || me.isDeadOrDying()) {
				return test.setAndContinue(me.phaseTwo() ? DEATH_TWO : DEATH_ONE);
			}
			if (me.rising()) {
				return PlayState.STOP;
			}
			return test.setAndContinue(me.phaseTwo() ? WINGS_TWO : WINGS_ONE);
		}));
		controllers.add(new AnimationController<NightProwler>("flying", 0, test -> {
			NightProwler me = test.animatable();
			if (!me.flying() || me.isDeadOrDying() || me.rising()) {
				return PlayState.STOP;
			}
			return test.setAndContinue(me.phaseTwo() ? FLYING_TWO : FLYING_ONE);
		}));
		controllers.add(new AnimationController<NightProwler>("cape", 0, test -> {
			NightProwler me = test.animatable();
			if (!me.phaseTwo() || me.isDeadOrDying() || me.rising()) {
				return PlayState.STOP;
			}
			return test.setAndContinue(CAPE);
		}));
		controllers.add(new AnimationController<NightProwler>("attacks", 0, test -> {
			NightProwler me = test.animatable();
			if (me.isDeadOrDying()) {
				return PlayState.STOP;
			}
			if (me.rising()) {
				return test.setAndContinue(RISE);
			}
			Move move = me.move();
			if (move == Move.SPAWN) {
				return test.setAndContinue(SPAWN);
			}
			if (move == Move.IDLE || move == Move.DEATH) {
				return test.setAndContinue(me.phaseTwo() ? EMPTY_TWO : EMPTY_ONE);
			}
			if (me.phaseTwo()) {
				return test.setAndContinue(move.firstOnly() ? EMPTY_TWO : move.two);
			}
			return test.setAndContinue(move.secondOnly() ? EMPTY_ONE : move.one);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PHANTOM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return this.phaseTwo() ? Souls.HARD_BOSS_DEATH_LONG : Souls.HARD_BOSS_DEATH_SHORT;
	}
}
