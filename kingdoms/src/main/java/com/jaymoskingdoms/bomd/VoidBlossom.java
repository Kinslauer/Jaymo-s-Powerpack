package com.jaymoskingdoms.bomd;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.jaymoskingdoms.Fx;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Void Blossom, the great thorned flower rooted in its cavern at the bottom of the world: Bosses of Mass Destruction's
 * {@code VoidBlossomEntity} (LGPL-3.0, miyo6032), rewritten. It never moves from where it grew. It burrows spikes up under
 * its foe three times running, sends three rings of spikes rolling out from its roots, and, as it weakens, spits a spore
 * that bursts into a ring of poison where it lands and flings fans of petal blades. Each time its health passes a quarter
 * it grows eight healing blossoms round itself, which mend it until they're broken (the later ones walled in brambles).
 * Its stalk is thorned: whoever stands within three blocks, or strikes the stalk rather than the flower, is cut. Dying, it
 * falls, its light fading, and leaves two Void Thorns.
 *
 * <p>The old mod's hitbox parts (the stalk thorned, the flower not, both moving with each attack's pose) are kept as the
 * height a blow lands at: below the flower's bottom in the pose it's in, it's the stalk.
 *
 * <p>The demon master's boss rush (and anything else) calls it up with {@link #rise}.
 */
public final class VoidBlossom extends BomdBoss {
	static final double HEALTH = 350.0, ARMOR = 4.0, ATTACK = 12.0, FOLLOW = 32.0, KNOCKBACK = 10.0;
	/** Its armour while it has no foe. */
	static final int IDLE_ARMOR = 20;
	static final float IDLE_HEAL = 0.5F;
	static final int XP = 1000, XP_TICKS = 20, DEATH_TICKS = 70, FALL_AT = 49, FLUFF_FROM = 30;
	static final float[] STAGES = {0.0F, 0.25F, 0.5F, 0.75F, 1.0F};
	static final int FIRST_REST = 80;
	/** How near its thorns cut (blocks). */
	static final double THORN_REACH = 3.0;
	/** How far its spike rings run out (blocks) and how near a foe must be for them. */
	static final double RING_1 = 7.0, RING_2 = 14.0, RING_3 = 21.0, NEAR = 21.0;
	/** How long spikes and spore rifts take to burst once marked (ticks). */
	static final int SPIKE_LAG = 20, WAVE_LAG = 30, SPORE_LAG = 30;
	/** Where its blossoms grow (blocks out) and how fast its petal blades fly. */
	static final double BLOSSOM_REACH = 15.0;
	static final float BLADE_SPEED = 0.9F, SPORE_SPEED = 0.75F;
	/** Its colours: void purple, the darkest purple, its green, petal pink, the dead grey. */
	static final int PURPLE = 0xB34D99, DARK_PURPLE = 0x4D0033, GREEN = 0x4DCC4D, PINK = 0xE699CC, GREY = 0x4D4D4D;

	static final List<Vec3> CLOSE = BomdMath.blockCircle(2.0);
	static final List<Vec3> WAVE_1 = BomdMath.blockCircle(RING_1);
	static final List<Vec3> WAVE_2 = without(BomdMath.blockCircle(RING_2), WAVE_1);
	static final List<Vec3> WAVE_3 = without(without(BomdMath.blockCircle(RING_3), WAVE_2), WAVE_1);
	static final List<Vec3> SPORE_RING = BomdMath.blockCircle(7.0);

	/**
	 * Its poses through its moves, each with the height (blocks over its roots) below which a blow lands on its thorned
	 * stalk rather than its flower (the old mod's hitbox sets).
	 */
	enum Pose {
		IDLE(4.5), SPIKE(2.75), PETAL(9.0), WAVE_1(6.5), WAVE_2(4.0), WAVE_3(Double.MAX_VALUE), SPORE(8.0);

		final double flower;

		Pose(double flower) {
			this.flower = flower;
		}
	}

	enum Move {
		SPIKE, WAVE, SPORE, BLADE, BLOSSOM
	}

	private Pose pose = Pose.IDLE;
	private int rest = FIRST_REST;
	private boolean blossomsDue;
	/** Whether it has risen (played its rising and its sound). */
	private boolean risen;
	@Nullable
	private BlockPos light;

	public VoidBlossom(EntityType<? extends VoidBlossom> type, Level level) {
		super(type, level, BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_12);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK).add(Attributes.ATTACK_DAMAGE, ATTACK).add(Attributes.ARMOR, ARMOR);
	}

	/**
	 * Calls up a Void Blossom at {@code at} (its roots), turned on {@code foe} if one is given: for the boss rush, or any
	 * other thing that wants one. Returns it, or null if it couldn't be made.
	 */
	public static @Nullable VoidBlossom rise(ServerLevel level, Vec3 at, @Nullable LivingEntity foe) {
		VoidBlossom blossom = VoidCavern.VOID_BLOSSOM.create(level, EntitySpawnReason.EVENT);
		if (blossom == null) {
			return null;
		}
		float yaw = foe != null ? BomdMath.yaw(foe.position().subtract(at)) : 0.0F;
		blossom.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		blossom.yBodyRot = yaw;
		blossom.yHeadRot = yaw;
		if (foe != null) {
			blossom.setTarget(foe);
		}
		level.addFreshEntity(blossom);
		level.sendParticles(Fx.mote(PURPLE, 1.0F), at.x, at.y + 1.0, at.z, 40, 1.5, 0.5, 1.5, 0.05);
		return blossom;
	}

	private static List<Vec3> without(List<Vec3> all, List<Vec3> less) {
		List<Vec3> out = new ArrayList<>(all);
		out.removeAll(less);
		return out;
	}

	@Override
	protected void registerGoals() {
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
	}

	@Override
	protected int deathTicks() {
		return DEATH_TICKS;
	}

	// ---- its tick ---------------------------------------------------------------------------------------------------

	@Override
	protected void serverTick(ServerLevel level) {
		if (!this.risen) {
			this.risen = true;
			this.events.add(2, () -> this.play("spawn"));
			this.sound(level, BomdSounds.SPIKE_WAVE_INDICATOR, 2.0F, 0.7F);
		}
		this.shine(level, 15);
		this.thorns(level);
		LivingEntity target = this.getTarget();
		if (target != null && target.isAlive()) {
			this.face(target);
			if (--this.rest <= 0) {
				this.rest = this.move(level, target);
			}
		} else {
			if (this.rest < FIRST_REST) {
				this.rest = FIRST_REST;
				this.events.clear();
				this.pose = Pose.IDLE;
				this.play("idle");
			}
			BomdMath.cappedHeal(this, STAGES, IDLE_HEAL);
		}
	}

	/** Its light: a light block where it stands, {@code level} bright (the old mod's LightBlockPlacer). */
	private void shine(ServerLevel level, int bright) {
		BlockPos at = this.blockPosition();
		if (this.light != null && !this.light.equals(at)) {
			this.darken(level);
		}
		BlockState there = level.getBlockState(at);
		if (there.isAir() || there.is(Blocks.LIGHT)) {
			BlockState want = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, Mth.clamp(bright, 0, 15));
			if (there != want) {
				level.setBlockAndUpdate(at, want);
			}
			this.light = at;
		}
	}

	private void darken(ServerLevel level) {
		if (this.light != null && level.getBlockState(this.light).is(Blocks.LIGHT)) {
			level.setBlockAndUpdate(this.light, Blocks.AIR.defaultBlockState());
		}
		this.light = null;
	}

	/** Its thorns cut whatever stands within three blocks of its roots (the old mod's VoidBlossomSpikeTick). */
	private void thorns(ServerLevel level) {
		AABB near = new AABB(this.position(), this.position()).inflate(THORN_REACH).move(0.0, 1.5, 0.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, near, e -> e != this && e.isAlive())) {
			if (e.position().distanceToSqr(this.position()) < THORN_REACH * THORN_REACH) {
				e.hurtServer(level, level.damageSources().thorns(this), this.attack());
			}
		}
	}

	private void face(LivingEntity target) {
		float want = BomdMath.yaw(target.position().subtract(this.position()));
		float yaw = Mth.approachDegrees(this.getYRot(), want, 10.0F);
		this.setYRot(yaw);
		this.yBodyRot = yaw;
		this.yHeadRot = yaw;
		this.getLookControl().setLookAt(target, 10.0F, 10.0F);
	}

	@Override
	public void move(MoverType type, Vec3 movement) {
		// rooted: it only falls
		super.move(type, new Vec3(0.0, movement.y, 0.0));
	}

	@Override
	public int getArmorValue() {
		return this.getTarget() != null ? super.getArmorValue() : IDLE_ARMOR;
	}

	@Override
	public boolean onClimbable() {
		return false;
	}

	// ---- its moves --------------------------------------------------------------------------------------------------

	private int move(ServerLevel level, LivingEntity target) {
		this.switchTarget();
		LivingEntity foe = this.getTarget() != null ? this.getTarget() : target;
		return switch (this.pick(foe)) {
			case SPIKE -> this.spike(level, foe);
			case WAVE -> this.wave(level);
			case SPORE -> this.spore(level, foe);
			case BLADE -> this.blade(level, foe);
			case BLOSSOM -> this.blossom(level);
		};
	}

	private Move pick(LivingEntity foe) {
		if (this.blossomsDue) {
			this.blossomsDue = false;
			return Move.BLOSSOM;
		}
		float health = this.getHealth() / this.getMaxHealth();
		double near = foe.distanceTo(this) > NEAR ? 0.0 : 1.0;
		double spike = 1.0;
		double wave = near;
		double spore = health < STAGES[3] ? near : 0.0;
		double blade = health < STAGES[2] ? 1.0 : 0.0;
		double roll = this.random.nextDouble() * (spike + wave + spore + blade);
		return (roll -= spike) < 0 ? Move.SPIKE : (roll -= wave) < 0 ? Move.WAVE : (roll -= spore) < 0 ? Move.SPORE : Move.BLADE;
	}

	private boolean gone() {
		return !this.isAlive() || this.getTarget() == null;
	}

	/** Holds {@code pose} from {@code from} ticks on, then goes back to standing after {@code length}. */
	private void pose(Pose pose, int from, int length) {
		this.events.add(from, () -> this.pose = pose, this::gone);
		this.events.add(from + length, () -> this.pose = Pose.IDLE);
	}

	private void sound(ServerLevel level, SoundEvent sound, float volume, float pitch) {
		this.sound(level, this.position(), sound, volume, pitch);
	}

	private void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch);
	}

	float attack() {
		return (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	/** Spikes burrowed up under its foe, three times, each where its foe is going (the old mod's SpikeAction). */
	private int spike(ServerLevel level, LivingEntity target) {
		this.play("spike");
		this.sound(level, BomdSounds.VOID_BLOSSOM_BURROW, 1.5F, 1.0F);
		this.pose(Pose.SPIKE, 20, 100);
		for (int i = 0; i < 3; i++) {
			this.events.add(30 + i * 30, () -> {
				Vec3 at = target instanceof ServerPlayer p ? MoveHistory.ahead(p) : target.position();
				this.sound(level, at, BomdSounds.VOID_SPIKE_INDICATOR, 1.0F, 1.0F);
				Set<BlockPos> spikes = new LinkedHashSet<>();
				for (Vec3 p : CLOSE) {
					spikes.addAll(this.spikesAt(level, at.add(p)));
				}
				this.spikes(level, spikes, SPIKE_LAG, PURPLE);
				this.events.add(SPIKE_LAG, () -> this.sound(level, at, BomdSounds.VOID_BLOSSOM_SPIKE, 1.2F, 1.0F), this::gone);
			}, this::gone);
		}
		return 150;
	}

	/** Three rings of spikes rolling out from its roots, each marked before it bursts (the old mod's SpikeWaveAction). */
	private int wave(ServerLevel level) {
		this.play("spike_wave");
		this.pose(Pose.WAVE_1, 20, 26);
		this.pose(Pose.WAVE_2, 46, 26);
		this.pose(Pose.WAVE_3, 72, 26);
		this.events.add(20, () -> {
			this.ring(level, WAVE_1);
			this.sound(level, BomdSounds.SPIKE_WAVE_INDICATOR, 2.0F, 0.7F);
			this.events.add(WAVE_LAG, () -> this.sound(level, BomdSounds.VOID_BLOSSOM_SPIKE, 1.2F, 1.0F), this::gone);
		}, this::gone);
		this.events.add(45, () -> {
			this.ring(level, WAVE_2);
			this.compass(level, RING_2, BomdSounds.SPIKE_WAVE_INDICATOR, 2.0F, 0.7F);
			this.events.add(WAVE_LAG, () -> this.compass(level, RING_2, BomdSounds.VOID_BLOSSOM_SPIKE, 1.2F, BomdMath.pitch(this.random)), this::gone);
		}, this::gone);
		this.events.add(70, () -> {
			this.ring(level, WAVE_3);
			this.compass(level, RING_3, BomdSounds.SPIKE_WAVE_INDICATOR, 2.0F, 0.7F);
			this.events.add(WAVE_LAG, () -> this.compass(level, RING_3, BomdSounds.VOID_BLOSSOM_SPIKE, 1.2F, BomdMath.pitch(this.random)), this::gone);
		}, this::gone);
		return 120;
	}

	private void ring(ServerLevel level, List<Vec3> ring) {
		Set<BlockPos> spikes = new LinkedHashSet<>();
		for (Vec3 p : ring) {
			spikes.addAll(this.spikesAt(level, this.position().add(p)));
		}
		this.spikes(level, spikes, WAVE_LAG, DARK_PURPLE);
	}

	/** A sound at the four compass points {@code radius} out. */
	private void compass(ServerLevel level, double radius, SoundEvent sound, float volume, float pitch) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			this.sound(level, this.position().add(d.getStepX() * radius, 0.0, d.getStepZ() * radius), sound, volume, pitch);
		}
	}

	/**
	 * Where spikes come up near {@code at}: on the ground under it, under six blocks over it and under twelve over it (so
	 * a step or a ledge doesn't stop them), each a block over solid ground with room for it (the old mod's Spikes).
	 */
	private List<BlockPos> spikesAt(ServerLevel level, Vec3 at) {
		List<BlockPos> out = new ArrayList<>(3);
		for (int up = 0; up <= 12; up += 6) {
			BlockPos above = BlockPos.containing(at.add(0.0, up, 0.0));
			for (int y = 0; y <= 6; y++) {
				BlockPos ground = above.below(y);
				if (ground.getY() <= level.getMinY()) {
					break;
				}
				if (level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP) && open(level, ground.above())) {
					if (ground.getY() + 1 + 5 >= above.getY()) {
						out.add(ground.above());
					}
					break;
				}
			}
		}
		return out;
	}

	static boolean open(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.canBeReplaced() || state.is(Blocks.MOSS_CARPET);
	}

	/** Marks each spike's place, and {@code lag} ticks later they burst up, cutting whatever stands over them. */
	private void spikes(ServerLevel level, Set<BlockPos> spikes, int lag, int colour) {
		for (BlockPos p : spikes) {
			level.sendParticles(Fx.rune(colour, 0.6F), p.getX() + 0.5, p.getY() + 0.1, p.getZ() + 0.5, 1, 0.0, 0.0, 0.0, 0.0);
		}
		this.events.add(lag, () -> {
			for (BlockPos p : spikes) {
				Vec3 base = new Vec3(p.getX() + 0.5 + (this.random.nextDouble() - 0.5) * 0.5, p.getY(), p.getZ() + 0.5 + (this.random.nextDouble() - 0.5) * 0.5);
				Vec3 tip = base.add((this.random.nextDouble() - 0.5) * 0.8, 2.0 + this.random.nextDouble() * 1.5, (this.random.nextDouble() - 0.5) * 0.8);
				Fx.beam(level, base, tip, 0.14F, PURPLE, 10);
				level.sendParticles(Fx.spark(DARK_PURPLE, 0.5F), base.x, base.y + 0.2, base.z, 2, 0.2, 0.1, 0.2, 0.02);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p).inflate(0.0, 4.0, 0.0), e -> e != this && e.isAlive())) {
					e.hurtServer(level, Bomd.piercing(level, this), this.attack());
				}
			}
		}, this::gone);
	}

	/** A spore spat at its foe, that bursts into a ring of poison where it lands (the old mod's SporeAction). */
	private int spore(ServerLevel level, LivingEntity target) {
		this.play("spore");
		this.pose(Pose.SPORE, 20, 27);
		this.events.add(26, () -> this.sound(level, BomdSounds.SPORE_PREPARE, 1.5F, 1.0F));
		this.events.add(45, () -> {
			SporeBall ball = new SporeBall(level, this);
			Vec3 eye = this.getEyePosition();
			ball.setPos(eye.x, eye.y, eye.z);
			BomdMath.shoot(ball, target.getEyePosition(), SPORE_SPEED, 0.0F, 0.2);
		}, this::gone);
		return 100;
	}

	/** Three fans of petal blades flung across its foe (the old mod's BladeAction). */
	private int blade(ServerLevel level, LivingEntity target) {
		this.play("leaf_blade");
		this.pose(Pose.PETAL, 10, 90);
		for (int at : new int[] {28, 52, 75}) {
			this.events.add(at, () -> {
				Vec3 centre = target.getBoundingBox().getCenter();
				Vec3 dir = this.getEyePosition().subtract(centre);
				Vec3 left = dir.cross(BomdMath.Y);
				left = left.lengthSqr() < 1.0E-6 ? BomdMath.X : left.normalize();
				Vec3 angled = BomdMath.rotate(left, dir, BomdMath.sign(this.random) * 20.0);
				this.sound(level, BomdSounds.PETAL_BLADE, 3.0F, BomdMath.pitch(this.random));
				BomdMath.line(centre.add(angled.scale(7.0)), centre.add(angled.scale(-7.0)), 11, (p, i) -> {
					PetalBlade blade = new PetalBlade(level, this);
					Vec3 from = this.getEyePosition().add(0.0, 1.0, 0.0);
					blade.setPos(from.x, from.y, from.z);
					blade.setNoGravity(true);
					BomdMath.shoot(blade, p, BLADE_SPEED, 0.0F, 0.2);
				});
			}, this::gone);
		}
		return 120;
	}

	/**
	 * Eight healing blossoms grown in a ring fifteen blocks out, one at a time, each on a block of moss; under half health
	 * three of them are walled in brambles, under a quarter six (the old mod's BlossomAction).
	 */
	private int blossom(ServerLevel level) {
		this.play("blossom");
		this.pose(Pose.WAVE_3, 20, 80);
		List<BlockPos> spots = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			Vec3 way = BomdMath.rotate(BomdMath.X, BomdMath.Y, i * 45.0);
			spots.add(BlockPos.containing(this.position().add(way.scale(BLOSSOM_REACH))));
		}
		Collections.shuffle(spots, new java.util.Random(this.random.nextLong()));
		float health = this.getHealth() / this.getMaxHealth();
		int walled = health < STAGES[1] ? 6 : health < STAGES[2] ? 3 : 0;
		this.sound(level, BomdSounds.SPIKE_WAVE_INDICATOR, 2.0F, 0.7F);
		for (int i = 0; i < 8; i++) {
			BlockPos spot = spots.get(i);
			boolean wall = i < walled;
			this.events.add(40 + i * 8, () -> this.grow(level, spot, wall), this::gone);
		}
		return 120;
	}

	private void grow(ServerLevel level, BlockPos spot, boolean wall) {
		this.place(level, spot, Blocks.MOSS_BLOCK.defaultBlockState());
		BlockState blossom = VoidCavern.HEALING_BLOSSOM.defaultBlockState();
		if (blossom.canSurvive(level, spot.above())) {
			this.place(level, spot.above(), blossom);
		}
		Vec3 at = Vec3.atCenterOf(spot.above());
		level.sendParticles(Fx.mote(PINK, 0.6F), at.x, at.y - 0.3, at.z, 12, 0.3, 0.1, 0.3, 0.08);
		this.sound(level, at, BomdSounds.PETAL_BLADE, 1.0F, BomdMath.pitch(this.random));
		if (wall) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					for (int y = 0; y <= 2; y++) {
						if (x != 0 || z != 0) {
							this.place(level, spot.offset(x, y + 1, z), VoidCavern.VINE_WALL.defaultBlockState());
						}
					}
				}
			}
		}
	}

	/** Sets {@code state} at {@code pos} if what's there gives way (anything, with mob griefing on). */
	private void place(ServerLevel level, BlockPos pos, BlockState state) {
		BlockState there = level.getBlockState(pos);
		if (there.getDestroySpeed(level, pos) < 0.0F) {
			return;
		}
		if (there.canBeReplaced() || level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			level.setBlockAndUpdate(pos, state);
		}
	}

	// ---- its hurts and death ----------------------------------------------------------------------------------------

	/** How high over its roots a blow lands: where the striker's aim meets it, or their eyes' height. */
	private double struckAt(LivingEntity by) {
		Vec3 eye = by.getEyePosition();
		Vec3 far = eye.add(by.getLookAngle().scale(8.0));
		Optional<Vec3> hit = this.getBoundingBox().clip(eye, far);
		return (hit.isPresent() ? hit.get().y : eye.y) - this.getY();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.IN_WALL)) {
			return false;
		}
		float before = this.getHealth() / this.getMaxHealth();
		boolean hurt = super.hurtServer(level, source, amount);
		if (!hurt) {
			return false;
		}
		float after = this.getHealth() / this.getMaxHealth();
		for (float stage : STAGES) {
			if (before > stage && after <= stage && stage > 0.0F && stage < 1.0F) {
				this.blossomsDue = true;
				break;
			}
		}
		// a blow struck by hand on its stalk is answered by its thorns
		if (!source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof LivingEntity by && source.getEntity() == by && by != this
			&& this.struckAt(by) < this.pose.flower) {
			by.hurtServer(level, level.damageSources().thorns(this), this.attack());
		}
		return true;
	}

	@Override
	public void die(DamageSource source) {
		this.events.clear();
		this.pose = Pose.IDLE;
		this.play("death");
		super.die(source);
	}

	/** Which way it falls: away from where it was looking. */
	private Vec3 fallWay() {
		Vec3 look = BomdMath.flat(this.getLookAngle(), BomdMath.Y);
		return look.lengthSqr() < 1.0E-6 ? BomdMath.X : look.normalize().scale(-1.0);
	}

	@Override
	protected void dying(ServerLevel level) {
		int t = this.deathTime;
		float fade = Math.max(0.0F, Mth.clamp(t / (float) DEATH_TICKS, 0.0F, 1.0F) - 0.5F) / 0.5F * 0.7F;
		this.shine(level, Math.round((1.0F - fade) * 15.0F));
		Vec3 origin = this.position().add(0.0, 2.0, 0.0);
		Vec3 fall = this.fallWay();
		if (t >= FLUFF_FROM) {
			Vec3 at = origin.add(BomdMath.randVec(this.random).scale(5.0)).add(fall.scale(6.0 + this.random.nextDouble() * 6.0));
			Vec3 v = BomdMath.randVec(this.random).add(BomdMath.Y).scale(0.05);
			level.sendParticles(Fx.miasma(GREY, 0.6F), at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
		}
		if (t == FALL_AT) {
			this.sound(level, BomdSounds.VOID_BLOSSOM_FALL, 1.5F, 1.0F);
			BomdMath.dripXp(level, Events.of(level), XP, 0, XP_TICKS,
				() -> origin.add(BomdMath.randVec(level.getRandom()).scale(2.0)).add(fall.scale(6.0 + level.getRandom().nextDouble() * 6.0)));
		}
	}

	@Override
	protected void died(ServerLevel level) {
		this.darken(level);
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (this.level() instanceof ServerLevel level && reason.shouldDestroy()) {
			this.darken(level);
		}
		super.remove(reason);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return BomdSounds.VOID_BLOSSOM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return BomdSounds.VOID_BLOSSOM_HURT;
	}

	@Override
	protected float getSoundVolume() {
		return 1.5F;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("BomdRisen", this.risen);
		output.putBoolean("BomdBlossomsDue", this.blossomsDue);
		if (this.light != null) {
			output.putLong("BomdLight", this.light.asLong());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.risen = input.getBooleanOr("BomdRisen", false);
		this.blossomsDue = input.getBooleanOr("BomdBlossomsDue", false);
		long light = input.getLongOr("BomdLight", Long.MIN_VALUE);
		this.light = light == Long.MIN_VALUE ? null : BlockPos.of(light);
	}

	// ---- its looks --------------------------------------------------------------------------------------------------

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<VoidBlossom>("action", 5, test -> test.setAndContinue(IDLE))
			.triggerableAnim("idle", IDLE)
			.triggerableAnim("spawn", RawAnimation.begin().thenPlay("spawn").thenLoop("idle"))
			.triggerableAnim("spike", RawAnimation.begin().thenPlay("spike").thenLoop("idle"))
			.triggerableAnim("spike_wave", RawAnimation.begin().thenPlay("spike_wave").thenLoop("idle"))
			.triggerableAnim("spore", RawAnimation.begin().thenPlay("spore").thenLoop("idle"))
			.triggerableAnim("leaf_blade", RawAnimation.begin().thenPlay("leaf_blade").thenLoop("idle"))
			.triggerableAnim("blossom", RawAnimation.begin().thenPlay("blossom").thenLoop("idle"))
			.triggerableAnim("death", RawAnimation.begin().thenPlay("death")));
	}
}
