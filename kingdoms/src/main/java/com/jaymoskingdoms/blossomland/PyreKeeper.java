package com.jaymoskingdoms.blossomland;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.bosses.BossPosture;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.world.hunters.HunterLink;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.beasts.ActingMonster;
import java.util.Map;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Pyre Keeper (Andy's Chimera's Knights pick k7: theblackchimera's oni, under our own name and in our own story): a horned
 * thing in black and red armour with a great sword, that gets up in the dark of the moon at the burial places of Mohknee nobody
 * tends any more ({@link NightThings#pyre}), and is gone by morning.
 * <ul>
 * <li><b>Its sword</b>: a sweep, a thrust, two cuts and a leaping turn, each landing when its blade comes round
 * ({@link Move}). The light ones ({@link #LIGHT}) a guard can hold; the heavy ones show Powers' red star as they wind up, and only
 * a parry in time turns them.</li>
 * <li><b>Its fire</b>: the two cuts and the turn again with the blade alight ({@link #FIRE}), and a ring of fire about its feet
 * with the first of them. Whoever they touch burns. Below half its health it fights so twice as often.</li>
 * <li><b>Its leap</b>: at someone who keeps away. Its shadow spreads on the ground where it will come down; no guard helps
 * against that ({@link #stomp}).</li>
 * <li><b>Its guard</b>: between moves it turns arrows shot at its front back where they came from, and now and then a blow.</li>
 * </ul>
 * Its blows are on Powers' fight core whatever the switch for monsters says ({@link #CORE}): they come along its own blade
 * ({@code fight/blow_lines.json}), so guards meet them and swords clash with them there. Fire does nothing to it. Left alone it
 * mends. When it lands and strikes is read off his animations; the rest is our own.
 */
public class PyreKeeper extends ActingMonster implements GeoEntity {
	static final double HEALTH = 260.0, ARMOUR = 8.0, SPEED = 0.26, KNOCKBACK_RESIST = 0.9, FOLLOW = 48.0;
	/** What a light blow does, a heavy one, one with fire in it, and the stomp it lands with. */
	static final float LIGHT = 9.0F, HEAVY = 12.0F, FIRE = 14.0F, STOMP = 14.0F;
	/** How far its sword reaches, thrusting, and how far the ring of fire and the stomp do (blocks past its own middle). */
	static final double REACH = 3.2, THRUST_REACH = 4.0, RING = 3.0, STOMP_REACH = 4.5;
	/** How long its fire burns someone (seconds). */
	static final float BURN = 4.0F;
	/** Ticks between two moves, at least and up to this many more; between two leaps, two moves with fire, two blows turned. */
	static final int GAP = 12, GAP_MORE = 12, LEAP_GAP = 220, FIRE_GAP = 120, TURN_GAP = 40;
	/** It leaps at someone this far off. */
	static final double LEAP_MIN = 6.0, LEAP_MAX = 18.0;
	/** Its leap: the tick it takes off, the tick it is down, how high it goes, and how long before it lands the tell comes. */
	static final int LEAP_OFF = 21, LEAP_DOWN = 54, LEAP_TELL = 16;
	static final double LEAP_HEIGHT = 5.0;
	/** A heavy blow's star comes this long before it lands; it no longer turns to follow anyone this long before any blow lands (ticks). */
	static final int TELL = 12, SET = 4;
	/** The chance it turns a blow from the front, between moves. */
	static final float TURN_CHANCE = 0.3F;
	/** Left alone this long it mends one health every so many ticks. */
	static final int REST = 100, MEND_EVERY = 10;
	/** Below this share of its health its fire comes twice as often. */
	static final float FURY = 0.5F;
	static final int BLEND = 3;

	/** Powers' mark on one that fights on its core whatever the switches say. */
	static final String CORE = "jaymospowers.core_fighter";

	/** One of its moves: how long, when its blows land (ticks), what each does, whether it burns, whether it's red, how often it's picked, and how it throws. */
	enum Move {
		SWEEP("sweep", 23, new int[] {17}, LIGHT, false, false, 50, 1.0, 0.1),
		THRUST("thrust", 20, new int[] {16}, HEAVY, false, true, 50, 1.2, 0.1),
		CUTS("cuts", 37, new int[] {17, 31}, LIGHT, false, false, 50, 0.7, 0.1),
		WHIRL("whirl", 41, new int[] {17, 35}, HEAVY, false, true, 25, 1.2, 0.35),
		FIRE_CUTS("fire_cuts", 42, new int[] {17, 31}, FIRE, true, true, 50, 1.3, 0.4),
		FIRE_WHIRL("fire_whirl", 41, new int[] {17, 35}, FIRE, true, true, 25, 1.3, 0.4);

		final String clip;
		final int ticks;
		final int[] hits;
		final float damage;
		final boolean fire, red;
		final int weight;
		final double knock, up;

		Move(String clip, int ticks, int[] hits, float damage, boolean fire, boolean red, int weight, double knock, double up) {
			this.clip = clip;
			this.ticks = ticks;
			this.hits = hits;
			this.damage = damage;
			this.fire = fire;
			this.red = red;
			this.weight = weight;
			this.knock = knock;
			this.up = up;
		}

		/** The tick of a leaping turn it hops in, or -1. */
		int hop() {
			return this == WHIRL || this == FIRE_WHIRL ? 27 : -1;
		}

		static @Nullable Move of(@Nullable String clip) {
			for (Move move : values()) {
				if (move.clip.equals(clip)) {
					return move;
				}
			}
			return null;
		}
	}

	private static final String[] ACTIONS = {"sweep", "thrust", "cuts", "whirl", "fire_cuts", "fire_whirl", "leap", "draw"};
	private static final String[] GUARDS = {"guard_1", "guard_2", "guard_3"};
	private static final int LEAP_TICKS = 60, DRAW_TICKS = 34;
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), WALK = RawAnimation.begin().thenLoop("walk"),
		RUN = RawAnimation.begin().thenLoop("run");

	/** His fire (a flame that turns as it rises) and the shadow that spreads where it will land; the client draws both. */
	public static SimpleParticleType FLAME, SHADOW;
	static SoundEvent GROWL, LAUGH, DEATH, FIRE_SWING;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final ServerBossEvent bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
	private int gap, leapGap = LEAP_GAP / 3, fireGap = FIRE_GAP / 2, turnGap, alone;
	private boolean drawn;
	private Vec3 from = Vec3.ZERO, to = Vec3.ZERO;

	public PyreKeeper(EntityType<? extends PyreKeeper> type, Level level) {
		super(type, level);
		this.xpReward = 50;
		this.addTag(CORE);
		this.bar.setDarkenScreen(true);
	}

	static void register() {
		FLAME = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("pyre_fire"), FabricParticleTypes.simple());
		SHADOW = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("pyre_shadow"), FabricParticleTypes.simple(true));
		GROWL = sound("growl");
		LAUGH = sound("laugh");
		DEATH = sound("death");
		FIRE_SWING = sound("fire_swing");
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("pyre_keeper." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOUR).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, LIGHT).add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_RESIST).add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.STEP_HEIGHT, 1.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 16.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	// ---- how it's drawn ------------------------------------------------------------------------------------------------

	@Override
	protected String[] actions() {
		return ACTIONS;
	}

	@Override
	protected void act(String anim, int ticks) {
		super.act(anim, ticks);
		if (!this.level().isClientSide()) {
			this.triggerAnim("action", anim);
		}
	}

	@Override
	protected void stopActing() {
		if (this.acting()) {
			this.stopTriggeredAnim("action", null);
		}
		super.stopActing();
		this.setNoGravity(false);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<PyreKeeper>("move", BLEND, test -> !test.isMoving() ? test.setAndContinue(IDLE)
			: test.setAndContinue(test.animatable().isAggressive() ? RUN : WALK)));
		AnimationController<PyreKeeper> action = new AnimationController<>("action", BLEND, test -> PlayState.STOP);
		for (String name : ACTIONS) {
			action.triggerableAnim(name, RawAnimation.begin().thenPlay(name));
		}
		for (String name : GUARDS) {
			action.triggerableAnim(name, RawAnimation.begin().thenPlay(name));
		}
		controllers.add(action);
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	/** (Client) its fire: on the blade's way round, about its feet with the first of the burning cuts, and where it comes down. */
	private void flames() {
		String action = this.action();
		int age = this.actionAge();
		if (action == null) {
			if (this.tickCount % 8 == 0) {
				// (it is never quite out)
				flame(0.35, this.getBbHeight() * (0.4 + 0.5 * this.random.nextDouble()), 1, 0.01);
			}
			return;
		}
		Move move = Move.of(action);
		if (move != null && move.fire) {
			for (int hit : move.hits) {
				if (age >= hit - 2 && age <= hit + 3) {
					// (the blade goes round it in these few ticks, a hand over its waist)
					flame(2.4, 0.9, 5, 0.03);
				}
			}
			if (move == Move.FIRE_CUTS && age >= move.hits[0] - 3 && age <= move.hits[0] + 9) {
				flame(RING * Mth.clamp((age - move.hits[0] + 4) / 6.0, 0.2, 1.0), 0.15, 4, 0.05);
			}
		} else if ("leap".equals(action) && age >= LEAP_DOWN - 1 && age <= LEAP_DOWN + 1) {
			flame(1.6, 0.2, 9, 0.12);
		}
	}

	private void flame(double radius, double up, int count, double rise) {
		for (int i = 0; i < count; i++) {
			double turn = this.random.nextDouble() * Math.PI * 2.0;
			this.level().addParticle(FLAME, this.getX() + Math.cos(turn) * radius, this.getY() + up + this.random.nextDouble() * 0.3, this.getZ() + Math.sin(turn) * radius,
				Math.cos(turn) * rise * 0.5, rise, Math.sin(turn) * rise * 0.5);
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			flames();
		}
	}

	// ---- its fight -----------------------------------------------------------------------------------------------------

	/** It gets up where it stands, out of a fire that wasn't there. */
	void rise(ServerLevel level) {
		this.drawn = true;
		this.act("draw", DRAW_TICKS);
		level.sendParticles(FLAME, this.getX(), this.getY() + 0.5, this.getZ(), 40, 0.5, 0.8, 0.5, 0.04);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 20, 0.5, 1.0, 0.5, 0.02);
		this.playSound(SoundEvents.FIRECHARGE_USE, 1.5F, 0.6F);
		this.playSound(GROWL, 2.0F, 1.0F);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.tickCount % 5 == 0) {
			this.bar.setProgress(this.getHealth() / this.getMaxHealth());
			BossBars.show(level, this, this.bar);
		}
		if (level.isBrightOutside() && this.tickCount % 20 == 0 && !this.acting()) {
			gone(level);
			return;
		}
		this.leapGap--;
		this.fireGap--;
		this.turnGap--;
		if (BossPosture.kneeling(this)) {
			if (this.acting()) {
				this.stopActing();
			}
			return;
		}
		LivingEntity target = this.getTarget();
		boolean hostile = target != null && target.isAlive();
		this.setAggressive(hostile);
		if (this.acting()) {
			this.getNavigation().stop();
			if (this.acting("leap")) {
				leapFrame(level, target);
			} else {
				moveFrame(level, target);
			}
			return;
		}
		if (this.isNoGravity()) {
			// (a leap the game was closed on)
			this.setNoGravity(false);
		}
		if (!hostile) {
			if (++this.alone > REST && this.tickCount % MEND_EVERY == 0) {
				this.heal(1.0F);
			}
			return;
		}
		this.alone = 0;
		this.getLookControl().setLookAt(target, 30.0F, 30.0F);
		if (!this.drawn) {
			this.drawn = true;
			this.act("draw", DRAW_TICKS);
			this.playSound(GROWL, 2.0F, 1.0F);
			return;
		}
		double d = this.distanceTo(target);
		this.getNavigation().moveTo(target, 1.0);
		if (--this.gap > 0) {
			return;
		}
		if (d >= LEAP_MIN && d <= LEAP_MAX && this.leapGap <= 0 && this.onGround() && this.hasLineOfSight(target)) {
			begin("leap", LEAP_TICKS);
			this.leapGap = LEAP_GAP;
			this.playSound(GROWL, 2.0F, 0.8F);
		} else if (d <= REACH && this.hasLineOfSight(target)) {
			Move move = pick();
			begin(move.clip, move.ticks);
			if (move.fire) {
				this.fireGap = this.getHealth() < this.getMaxHealth() * FURY ? FIRE_GAP / 2 : FIRE_GAP;
			}
			if (move == Move.SWEEP && this.random.nextInt(3) == 0) {
				this.playSound(LAUGH, 1.5F, 1.0F);
			}
		}
	}

	private void begin(String move, int ticks) {
		this.gap = GAP + this.random.nextInt(GAP_MORE + 1);
		this.act(move, ticks);
	}

	private Move pick() {
		int all = 0;
		for (Move move : Move.values()) {
			all += move.fire && this.fireGap > 0 ? 0 : move.weight;
		}
		int at = this.random.nextInt(all);
		for (Move move : Move.values()) {
			at -= move.fire && this.fireGap > 0 ? 0 : move.weight;
			if (at < 0) {
				return move;
			}
		}
		return Move.SWEEP;
	}

	/** (Server) one tick of a move with the sword. */
	private void moveFrame(ServerLevel level, @Nullable LivingEntity target) {
		Move move = Move.of(this.action());
		if (move == null) {
			return;
		}
		int run = this.actionRun();
		int next = -1;
		for (int hit : move.hits) {
			if (run <= hit) {
				next = hit;
				break;
			}
		}
		if (target != null && next > 0 && run < next - SET) {
			face(target, 15.0F);
		}
		if (run == move.hop() || next > 0 && run == next - SET && this.onGround()) {
			// (a step into each blow; the turn is made in the air)
			Vec3 ahead = Vec3.directionFromRotation(0.0F, this.getYRot());
			double far = target == null ? 0.0 : Mth.clamp((this.distanceTo(target) - 1.8) * 0.25, 0.0, move == Move.THRUST ? 0.6 : 0.4);
			this.setDeltaMovement(ahead.x * far, run == move.hop() ? 0.32 : this.getDeltaMovement().y, ahead.z * far);
			this.needsSync = true;
		}
		if (move.red && next > 0 && run == Math.max(1, next - TELL)) {
			HunterLink.redTell(level, this.getEyePosition().add(0.0, 0.8, 0.0), next - run);
		}
		if (run != next) {
			return;
		}
		if (move.fire) {
			this.playSound(FIRE_SWING, 1.6F, 0.9F + this.random.nextFloat() * 0.2F);
		} else {
			this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.55F + this.random.nextFloat() * 0.1F);
		}
		String tag = move.red ? MobCombat.UNPARRYABLE_TAG : null;
		blow(level, move.damage, move == Move.THRUST ? THRUST_REACH : REACH, true, move.knock, move.up, move.fire, tag);
		if (move == Move.FIRE_CUTS && run == move.hits[0]) {
			// the ring about its feet, for whoever got behind it
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(RING, 0.5, RING), e -> e != this && this.strikes(e)
				&& e.distanceToSqr(this) <= RING * RING)) {
				e.igniteForSeconds(BURN);
			}
		}
	}

	/** One blow lands on everyone it reaches, under {@code tag} (red, violet or none) while it does. */
	private int blow(ServerLevel level, float damage, double reach, boolean front, double knock, double up, boolean fire, @Nullable String tag) {
		boolean tagged = tag != null && this.addTag(tag);
		this.burning = fire;
		try {
			return this.strike(level, damage, reach, front, knock, up);
		} finally {
			this.burning = false;
			if (tagged) {
				this.removeTag(tag);
			}
		}
	}

	/** Whether the blow landing now sets fire to whom it hits. */
	private boolean burning;

	@Override
	protected boolean strikes(LivingEntity e) {
		return !(e instanceof PyreKeeper) && super.strikes(e);
	}

	@Override
	public boolean killedEntity(ServerLevel level, LivingEntity entity, DamageSource source) {
		this.playSound(LAUGH, 1.8F, 0.95F);
		return super.killedEntity(level, entity, source);
	}

	/** The fire takes hold of whoever a burning blow hurt (one a guard stopped hurts nobody). */
	@Override
	protected void landed(LivingEntity e) {
		if (this.burning) {
			e.igniteForSeconds(BURN);
		}
	}

	private void face(LivingEntity target, float most) {
		double x = target.getX() - this.getX(), z = target.getZ() - this.getZ();
		if (x * x + z * z > 1.0E-4) {
			float yaw = Mth.approachDegrees(this.getYRot(), (float)(Mth.atan2(z, x) * Mth.RAD_TO_DEG) - 90.0F, most);
			this.setYRot(yaw);
			this.setYBodyRot(yaw);
			this.setYHeadRot(yaw);
		}
	}

	/** (Server) one tick of its leap: crouched, then over and down on where its quarry stood as it took off. */
	private void leapFrame(ServerLevel level, @Nullable LivingEntity target) {
		int run = this.actionRun();
		if (run < LEAP_OFF) {
			if (target != null) {
				face(target, 20.0F);
			}
			return;
		}
		if (run == LEAP_OFF) {
			this.from = this.position();
			this.to = target == null ? this.from : landing(level, target);
			this.setNoGravity(true);
			level.sendParticles(SHADOW, this.to.x, this.to.y + 0.06, this.to.z, 1, 0.0, 0.0, 0.0, 0.0);
			this.playSound(SoundEvents.RAVAGER_STEP, 2.0F, 0.6F);
		}
		if (run == LEAP_DOWN - LEAP_TELL) {
			HunterLink.yellowTell(level, this.to.add(0.0, 1.2, 0.0), LEAP_TELL);
		}
		if (run <= LEAP_DOWN) {
			double s = (run - LEAP_OFF + 1.0) / (LEAP_DOWN - LEAP_OFF + 1.0);
			Vec3 at = this.from.lerp(this.to, s).add(0.0, LEAP_HEIGHT * 4.0 * s * (1.0 - s), 0.0);
			this.setDeltaMovement(at.subtract(this.position()));
			this.needsSync = true;
		}
		if (run == LEAP_DOWN + 1) {
			this.setNoGravity(false);
			this.setDeltaMovement(0.0, -0.5, 0.0);
			stomp(level);
		}
	}

	/** Where it means to come down: the ground under {@code target}, no further off than it can leap. */
	private Vec3 landing(ServerLevel level, LivingEntity target) {
		Vec3 way = target.position().subtract(this.position());
		if (way.length() > LEAP_MAX) {
			way = way.normalize().scale(LEAP_MAX);
		}
		Vec3 at = this.position().add(way);
		BlockPos.MutableBlockPos ground = BlockPos.containing(at.x, at.y + 0.1, at.z).mutable();
		for (int i = 0; i < 6 && level.getBlockState(ground.below()).getCollisionShape(level, ground.below()).isEmpty(); i++) {
			ground.move(0, -1, 0);
		}
		return new Vec3(at.x, Math.min(at.y, ground.getY()), at.z);
	}

	/** It comes down: the ground jumps, fire goes out from under it, and nobody close keeps their feet. */
	private void stomp(ServerLevel level) {
		blow(level, STOMP, STOMP_REACH, false, 1.2, 0.45, true, MobCombat.UNBLOCKABLE_TAG);
		Vec3 at = this.position().add(0.0, 0.1, 0.0);
		BlockState ground = this.getBlockStateOn();
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y, at.z, 50, 1.6, 0.2, 1.6, 0.2);
		}
		Fx.ring(level, at, (float)STOMP_REACH, 0xFF7A2A);
		Fx.scorch(level, at, new Vec3(0.0, 1.0, 0.0), 2.2F, 0xFF5A1A, 0x201008, 120);
		HunterLink.shake(level, at, 20.0, 2.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.4F, 0.6F);
		this.playSound(FIRE_SWING, 2.0F, 0.6F);
	}

	// ---- what's done to it ---------------------------------------------------------------------------------------------

	private boolean before(Vec3 at) {
		Vec3 way = at.subtract(this.position()).multiply(1.0, 0.0, 1.0);
		return way.lengthSqr() > 1.0E-4 && way.normalize().dot(Vec3.directionFromRotation(0.0F, this.yBodyRot)) > 0.3;
	}

	/** Between moves, an arrow at its front goes back the way it came. */
	@Override
	public ProjectileDeflection deflection(Projectile projectile) {
		boolean free = this.level().isClientSide() ? this.action() == null : !this.acting() && !BossPosture.kneeling(this);
		if (!free || !this.isAlive() || projectile.getOwner() == this || !before(projectile.position())) {
			return super.deflection(projectile);
		}
		if (this.level() instanceof ServerLevel) {
			turned();
		}
		return ProjectileDeflection.REVERSE;
	}

	private void turned() {
		this.triggerAnim("action", GUARDS[this.random.nextInt(GUARDS.length)]);
		this.playSound(SoundEvents.ANVIL_LAND, 0.6F, 1.5F + this.random.nextFloat() * 0.2F);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() instanceof LivingEntity by && source.getDirectEntity() == by && this.turnGap <= 0 && !this.acting() && this.getTarget() != null
			&& !BossPosture.kneeling(this) && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD) && before(by.position()) && this.random.nextFloat() < TURN_CHANCE) {
			this.turnGap = TURN_GAP;
			turned();
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		// (its blows are its own moves)
		return false;
	}

	/** Morning: the fire goes out, and there is nobody there. */
	private void gone(ServerLevel level) {
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.2, this.getZ(), 40, 0.4, 1.0, 0.4, 0.02);
		this.playSound(SoundEvents.FIRE_EXTINGUISH, 1.5F, 0.6F);
		this.discard();
	}

	@Override
	public void die(DamageSource source) {
		this.setNoGravity(false);
		super.die(source);
	}

	@Override
	public void remove(RemovalReason reason) {
		this.bar.removeAllPlayers();
		super.remove(reason);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return GROWL;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 260;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PIGLIN_BRUTE_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.9F + this.random.nextFloat() * 0.1F;
	}

	/** The moves' lengths and hits, for the tests. */
	static Map<String, int[]> hits() {
		Map<String, int[]> all = new java.util.LinkedHashMap<>();
		for (Move move : Move.values()) {
			all.put(move.clip, move.hits);
		}
		return all;
	}
}
