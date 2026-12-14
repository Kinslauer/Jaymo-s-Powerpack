package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Fallen Icon, a knight of the old moon with a great mace and a holy moonlight greatsword: Soulslike Weaponry's
 * {@code Moonknight}, rewritten. In his first phase he fights with the mace ({@link FallenIconGoal}): Mace of Spades,
 * Obliterate, Rupture, a summons of Remnants, Blinding Light and Unbreakable. Struck down, he doesn't die: he rises again
 * healed to full as the Harbinger of Moonlight, with the greatsword: Sword of Light, Moonfall, Moonveil, Thrust, the Core
 * Beam, a spiral of moonlight pillars, a heavy swing, Blinding Light that throws moonlight blades about, and Unbreakable, which
 * hurls back every shot he swallowed. Shots never harm him: he swallows each, three times over, for that.
 */
public class FallenIcon extends SoulsBoss implements GeoEntity {
	static final double HEALTH = 550.0, ARMOR = 20.0, DAMAGE = 15.0, SPEED = 0.15, FOLLOW = 50.0;
	static final int XP = 600;
	/** His rising from the altar, his rise into his second phase, and his death (ticks). */
	static final int RISE_TICKS = 80, TRANSITION_TICKS = 120, DEATH_TICKS = 100;
	/** In his rise into his second phase: when he starts healing, stops bursting, bursts, and turns to moonlight (ticks). */
	static final int HEAL_FROM = 40, GLOW_UNTIL = 92, TRANSITION_BURST = 89, TRANSITION_LOOK = 96;
	/** When in his death he laughs (ticks). */
	static final int DEATH_LAUGH = 40;
	/** How many times over he keeps each shot he swallows. */
	static final int SWALLOWED_TIMES = 3;
	/** His falls do him no harm up to this far (blocks). */
	static final float SAFE_FALL = 6.0F;

	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(FallenIcon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> PHASE_TWO = SynchedEntityData.defineId(FallenIcon.class, EntityDataSerializers.BOOLEAN);
	/** Whether he wears his moonlit look yet (partway through his rise into his second phase). */
	private static final EntityDataAccessor<Boolean> MOONLIT = SynchedEntityData.defineId(FallenIcon.class, EntityDataSerializers.BOOLEAN);
	/** Whether his greatsword is charged with light (its glow shows). */
	private static final EntityDataAccessor<Boolean> CHARGED = SynchedEntityData.defineId(FallenIcon.class, EntityDataSerializers.BOOLEAN);
	/** Whether the Core Beam is burning, where it strikes, and how far it has climbed above that. */
	private static final EntityDataAccessor<Boolean> BEAMING = SynchedEntityData.defineId(FallenIcon.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<BlockPos> BEAM_AT = SynchedEntityData.defineId(FallenIcon.class, EntityDataSerializers.BLOCK_POS);
	private static final EntityDataAccessor<Float> BEAM_HEIGHT = SynchedEntityData.defineId(FallenIcon.class, EntityDataSerializers.FLOAT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** The shots he has swallowed (their kinds and what each would have done), till Unbreakable throws them back. */
	private final List<EntityType<?>> swallowed = new ArrayList<>();
	private final List<Float> swallowedDamage = new ArrayList<>();
	private int riseTicks, transitionTicks;
	/** The beam's height a tick ago, and where the client last drew it (for its smooth climb). */
	public float beamHeightO, beamHeightDrawn;

	public FallenIcon(EntityType<? extends FallenIcon> type, Level level) {
		super(type, level, BossEvent.BossBarColor.WHITE);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.ARMOR, ARMOR);
	}

	/** His moves, each one animation; some only in his first phase, some only in his second. */
	public enum Move {
		IDLE("idle", 0), RISE("spawn_phase_1", 0), TRANSITION("initiate_phase_2", 0), DEATH("death_phase_2", 0),
		BLINDING_LIGHT("blinding_light", 0), UNBREAKABLE("unbreakable", 0),
		MACE_OF_SPADES("mace_of_spades_phase_1", 1), OBLITERATE("obliterate_phase_1", 1), SUMMON("summon_warriors_phase_1", 1),
		RUPTURE("rupture_phase_1", 1),
		SWORD_OF_LIGHT("sword_of_light_phase_2", 2), MOONFALL("obliterate_phase_2", 2), MOONVEIL("moon_explosion_phase_2", 2),
		THRUST("thrust_phase_2", 2), CORE_BEAM("core_beam_phase_2", 2), SPIRAL("rupture_phase_2", 2), HEAVY_SWING("heavy_swing_phase_2", 2);

		final RawAnimation anim;
		/** The phase it belongs to (1 or 2), or 0 for both and for his states. */
		final int phase;

		Move(String name, int phase) {
			this.anim = RawAnimation.begin().thenPlayAndHold(name);
			this.phase = phase;
		}
	}

	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk"), STAND = RawAnimation.begin().thenLoop("idle"),
		CAPE = RawAnimation.begin().thenLoop("idle_cape"), HEART = RawAnimation.begin().thenLoop("idle_heart"),
		MACE = RawAnimation.begin().thenLoop("phase_1"), SWORD = RawAnimation.begin().thenLoop("phase_2");

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new FallenIconGoal(this));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(5, new HurtByTargetGoal(this, Remnant.class).setAlertOthers());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MOVE, Move.IDLE.ordinal());
		builder.define(PHASE_TWO, false);
		builder.define(MOONLIT, false);
		builder.define(CHARGED, false);
		builder.define(BEAMING, false);
		builder.define(BEAM_AT, BlockPos.ZERO);
		builder.define(BEAM_HEIGHT, 0.0F);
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

	/** Whether he wears the Harbinger's look: his second phase, or late in his rise into it. */
	public boolean moonlit() {
		return this.phaseTwo() || this.entityData.get(MOONLIT);
	}

	/** Whether his greatsword glows with gathered light. */
	public boolean charged() {
		return this.entityData.get(CHARGED);
	}

	void setCharged(boolean charged) {
		this.entityData.set(CHARGED, charged);
	}

	/** Whether the Core Beam burns now. */
	public boolean beaming() {
		return this.entityData.get(BEAMING);
	}

	/** Where the Core Beam strikes, and how far above that it has climbed. */
	public BlockPos beamAt() {
		return this.entityData.get(BEAM_AT);
	}

	public float beamHeight() {
		return this.entityData.get(BEAM_HEIGHT);
	}

	void setBeam(boolean on, BlockPos at, float height) {
		this.entityData.set(BEAMING, on);
		this.entityData.set(BEAM_AT, at);
		this.entityData.set(BEAM_HEIGHT, height);
	}

	boolean rising() {
		return this.move() == Move.RISE;
	}

	/** Whether he's rising into his second phase (nothing harms him, and he heals). */
	public boolean transforming() {
		return this.move() == Move.TRANSITION;
	}

	/** Has him rise as the old mod's altar has him: a long climb from the ground in soul smoke. */
	public void rise() {
		this.riseTicks = 0;
		this.setMove(Move.RISE);
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
		// an egg brings him up out of the ground, as the altar does
		if (reason == EntitySpawnReason.SPAWN_ITEM_USE) {
			this.rise();
		}
		return out;
	}

	/** The Remnants he calls up stand with him. */
	@Override
	public boolean considersEntityAsAlly(Entity other) {
		return other instanceof Remnant || super.considersEntityAsAlly(other);
	}

	@Override
	protected Component getTypeName() {
		return this.phaseTwo() ? Component.translatable("entity.jaymoskingdoms.fallen_icon.phase_2") : super.getTypeName();
	}

	@Override
	protected int xp() {
		return XP;
	}

	@Override
	protected int deathTicks() {
		return DEATH_TICKS;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	/** Poison never takes hold of him. */
	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return !effect.getEffect().is(MobEffects.POISON) && super.canBeAffected(effect);
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return distance > SAFE_FALL && super.causeFallDamage(distance, multiplier, source);
	}

	@Override
	public void tick() {
		this.beamHeightO = this.beamHeight();
		super.tick();
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.rising()) {
			this.getNavigation().stop();
			this.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 50, false, false));
			if (++this.riseTicks % 10 == 0) {
				level.playSound(null, this.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.riseTicks >= RISE_TICKS) {
				this.setMove(Move.IDLE);
			}
		}
		if (this.transforming()) {
			this.transform(level);
		}
		if (this.phaseTwo() && this.charged() && this.move() == Move.IDLE) {
			this.setCharged(false);
		}
	}

	/** His rise into his second phase: standing, healing to full in moonlight, a burst, then the Harbinger. */
	private void transform(ServerLevel level) {
		this.transitionTicks++;
		this.getNavigation().stop();
		if (this.transitionTicks >= HEAL_FROM) {
			this.heal(this.getMaxHealth() / (TRANSITION_TICKS - HEAL_FROM));
			if (this.transitionTicks <= GLOW_UNTIL) {
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 1.0, this.getZ(), 15, 1.0, 0.5, 1.0, 0.25);
				level.sendParticles(ParticleTypes.END_ROD, this.getX(), this.getY() + 1.0, this.getZ(), 15, 1.0, 0.5, 1.0, 0.25);
			}
		}
		if (this.transitionTicks == TRANSITION_BURST) {
			this.burst(level);
		}
		if (this.transitionTicks == TRANSITION_LOOK) {
			this.entityData.set(MOONLIT, true);
		}
		if (this.transitionTicks >= TRANSITION_TICKS) {
			this.entityData.set(PHASE_TWO, true);
			this.setMove(Move.IDLE);
			this.barColor(BossEvent.BossBarColor.BLUE);
		}
	}

	/** The old mod's death blast: its sound and a great cloud of soul fire and smoke. */
	private void burst(ServerLevel level) {
		level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 2.0, this.getZ(), 300, 1.5, 3.0, 1.5, 0.3);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 2.0, this.getZ(), 200, 1.5, 3.0, 1.5, 0.2);
		level.sendParticles(ParticleTypes.SCULK_SOUL, this.getX(), this.getY() + 2.0, this.getZ(), 100, 1.5, 3.0, 1.5, 0.2);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!this.level().isClientSide() || this.isDeadOrDying()) {
			return;
		}
		if (this.rising()) {
			for (int i = 0; i < 50; i++) {
				double x = this.random.nextDouble() - 0.5 + this.random.nextGaussian() * 0.15, z = this.random.nextDouble() - 0.5
					+ this.random.nextGaussian() * 0.15, y = this.random.nextDouble() - 0.5 + this.random.nextDouble() * 0.5;
				this.level().addParticle(ParticleTypes.SOUL, this.getX(), this.getY(), this.getZ(), x / 2, y / 2, z / 2);
				this.level().addParticle(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(), this.getZ(), x / 2, y / 2, z / 2);
			}
		}
		if (this.phaseTwo() && this.move() == Move.CORE_BEAM && this.beaming()) {
			this.beamParticles();
		}
		if (this.phaseTwo() && this.charged()) {
			this.bladeParticles();
		}
	}

	/** Soul fire blown along the Core Beam, and a glint at its source over his heart. */
	private void beamParticles() {
		Vec3 start = this.position().add(0.0, 6.0, 0.0);
		Vec3 end = Vec3.atCenterOf(this.beamAt()).add(0.0, this.beamHeightDrawn, 0.0);
		Vec3 along = end.subtract(start);
		for (int i = 0; i < 20; i++) {
			Vec3 p = start.add(along.scale(i / 20.0));
			this.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, this.random.nextDouble() - 0.05, this.random.nextDouble() - 0.05,
				this.random.nextDouble() - 0.05);
		}
		for (int i = 0; i < 2; i++) {
			double x = this.random.nextDouble() - 0.5 + this.random.nextGaussian() * 0.15, z = this.random.nextDouble() - 0.5
				+ this.random.nextGaussian() * 0.15, y = this.random.nextDouble() - 0.5 + this.random.nextDouble() * 0.5;
			this.level().addParticle(ParticleTypes.WAX_OFF, this.getX(), this.getY() + 5.5, this.getZ(), x * 25, y * 18, z * 25);
		}
	}

	/** Light running along his charged greatsword, held up before him. */
	private void bladeParticles() {
		float yaw = this.yBodyRot * ((float) Math.PI / 180.0F);
		Vec3 ahead = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw)), side = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
		Vec3 hilt = this.position().add(side.scale(-1.2)).add(ahead.scale(1.2)).add(0.0, 3.5, 0.0);
		for (int i = 0; i <= 8; i++) {
			Vec3 p = hilt.add(ahead.scale(i * 0.45)).add(0.0, i * 0.2, 0.0);
			this.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, (this.random.nextDouble() - 0.5) * 0.25,
				(this.random.nextDouble() - 0.5) * 0.25, (this.random.nextDouble() - 0.5) * 0.25);
		}
	}

	/**
	 * Struck down in his first phase he rises again instead of dying; while he rises nothing harms him. Shots never harm him:
	 * he swallows each (three times over) for Unbreakable to throw back, and his own he simply puts out.
	 */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return super.hurtServer(level, source, amount);
		}
		if (this.transforming() || this.rising()) {
			return false;
		}
		if (!this.phaseTwo() && this.getHealth() - amount < 1.0F) {
			this.removeAllEffects();
			this.transitionTicks = 0;
			this.setCharged(false);
			this.setBeam(false, BlockPos.ZERO, 0.0F);
			this.setMove(Move.TRANSITION);
			this.getNavigation().stop();
			level.playSound(null, this.blockPosition(), Souls.KNIGHT_DEATH, SoundSource.HOSTILE, 1.0F, 1.0F);
			return false;
		}
		if (this.isInvulnerableTo(level, source)) {
			return false;
		}
		if (source.getDirectEntity() instanceof Projectile shot) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, shot.getX(), shot.getY(), shot.getZ(), 10, 0.3, 0.3, 0.3, 0.05);
			level.sendParticles(ParticleTypes.SQUID_INK, shot.getX(), shot.getY(), shot.getZ(), 10, 0.3, 0.3, 0.3, 0.05);
			if (shot.getOwner() == this) {
				shot.discard();
				return false;
			}
			for (int i = 0; i < SWALLOWED_TIMES; i++) {
				this.swallowed.add(shot.getType());
				this.swallowedDamage.add(amount);
			}
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	/** Whether he holds any swallowed shots. */
	boolean hasSwallowed() {
		return !this.swallowed.isEmpty();
	}

	/** Hands his swallowed shots to an orb to throw back, and forgets them. */
	void release(AbsorbedShots orb) {
		orb.load(this.swallowed, this.swallowedDamage);
		this.swallowed.clear();
		this.swallowedDamage.clear();
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.setMove(Move.DEATH);
		this.setCharged(false);
		this.setBeam(false, BlockPos.ZERO, 0.0F);
	}

	@Override
	protected void tickDeath() {
		super.tickDeath();
		if (this.deathTime == DEATH_LAUGH && this.level() instanceof ServerLevel level) {
			level.playSound(null, this.blockPosition(), Souls.KNIGHT_DEATH_LAUGH, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
	}

	@Override
	protected void died(ServerLevel level) {
		this.burst(level);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("phase_two", this.phaseTwo());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		boolean two = input.getBooleanOr("phase_two", false);
		this.entityData.set(PHASE_TWO, two);
		if (two) {
			this.barColor(BossEvent.BossBarColor.BLUE);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<FallenIcon>("main", 0, test -> {
			FallenIcon me = test.animatable();
			if (me.isDeadOrDying()) {
				return test.setAndContinue(Move.DEATH.anim);
			}
			if (me.move() == Move.IDLE) {
				return test.setAndContinue(test.isMoving() ? WALK : STAND);
			}
			return test.setAndContinue(me.move().anim);
		}));
		controllers.add(new AnimationController<FallenIcon>("cape", 0, test -> test.setAndContinue(CAPE)));
		// (which weapon he holds: the mace, the greatsword, or neither while he rises into his second phase)
		controllers.add(new AnimationController<FallenIcon>("phase", 0, test -> {
			FallenIcon me = test.animatable();
			return test.setAndContinue(me.transforming() ? STAND : me.phaseTwo() ? SWORD : MACE);
		}));
		controllers.add(new AnimationController<FallenIcon>("heart", 0, test -> test.setAndContinue(HEART)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return Souls.DEATH_SCREAMS;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Souls.KNIGHT_HIT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Souls.KNIGHT_DEATH;
	}
}
