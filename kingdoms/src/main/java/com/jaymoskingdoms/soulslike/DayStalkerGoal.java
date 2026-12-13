package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.DayStalker.Move;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The Day Stalker fighting, as Soulslike Weaponry's {@code DayStalkerGoal} has him, move for move and tick for tick. He
 * rolls a move whenever he's rested and plays it out:
 * <ul>
 * <li>Air Combustion: the air where his foe stood bursts into flame.</li>
 * <li>Decimate: a rising blow that launches, then a sunlight blade (and a line of fire in his second phase).</li>
 * <li>Dawnbreaker: two sweeps and a third, each throwing sunlight in his second phase.</li>
 * <li>Chaos Storm: sixteen flame pillars round him (thirty-two, leaving molten metal, in his second phase).</li>
 * <li>Flamethrower: a stream of fire at his foe (with sweeps in his second phase).</li>
 * <li>Sunfire Rush: five sunlight blades, the last two big and tilted, then a great upright one.</li>
 * <li>Conflagration: a volley of fireballs, or in his second phase one sun that swells over him and then falls on his foe.</li>
 * <li>Blaze Barrage: a storm of small fireballs from all round him.</li>
 * <li>Flames Edge: a ring of flame that gathers round him and bursts.</li>
 * <li>Flames Reach: a pull along a chain of fire, then a slam.</li>
 * <li>In his second phase, Radiance (a great burst of light), Warmth (four {@link Warmth}s that strengthen him), Overheat (nine
 * lines of pillars marching out at his foe), Inferno (a leap and two blasts) and Sky High (up into the sky and down in a ring
 * of pillars).</li>
 * </ul>
 * While his twin lives the two take turns in the air, the one aloft hovering over their foe.
 */
class DayStalkerGoal extends Goal {
	/** Ticks the twins hold each turn on the ground and in the air. */
	static final int SWITCH = 400;
	/** How high he hovers over his foe (blocks), and how often he picks a new spot round them (ticks). */
	static final float FLY_Y = 6.0F, SKY_Y = 30.0F;
	static final int REPICK = 40;
	/** The flamethrower's and the pull's reach (squared blocks), in each phase for the pull. */
	static final double STREAM_REACH_SQ = 260.0, PULL_REACH_SQ = 120.0, PULL_REACH_TWO_SQ = 140.0;
	/** The frames in his second phase's flamethrower where he also sweeps. */
	private static final int[] STREAM_SWEEPS = {18, 27, 41, 50, 58, 63};

	private final DayStalker boss;
	private int attackCooldown, specialCooldown, status, length, repick, repath;
	private float rotation;
	private double lowest;
	private boolean exploded;
	private float flyY = FLY_Y, fell;
	private @Nullable Vec3 offset;
	private @Nullable BlockPos at;

	DayStalkerGoal(DayStalker boss) {
		this.boss = boss;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.boss.getTarget();
		return target != null && target.isAlive() && this.boss.canAttack(target);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void stop() {
		this.boss.setAggressive(false);
		this.boss.getNavigation().stop();
		if (this.boss.move() != Move.DEATH && this.boss.move() != Move.SPAWN) {
			this.boss.setMove(Move.IDLE);
		}
		this.attackCooldown = 20;
		this.specialCooldown = 20;
		this.status = 0;
		this.length = 0;
		this.boss.setFlames(0);
		this.exploded = false;
		this.boss.setFlying(false);
		this.repick = 0;
		this.flyY = FLY_Y;
		this.fell = 0.0F;
		this.boss.flightTimer = 0;
	}

	@Override
	public void tick() {
		if (this.boss.spawning() || this.boss.isDeadOrDying() || !(this.boss.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.boss.rising()) {
			this.boss.setMove(Move.IDLE);
			this.status = 0;
			this.boss.setFlames(0);
			return;
		}
		this.attackCooldown = Math.max(this.attackCooldown - 1, 0);
		this.specialCooldown = Math.max(this.specialCooldown - 1, 0);
		LivingEntity target = this.boss.getTarget();
		if (target == null) {
			return;
		}
		this.boss.setAggressive(true);
		if (!this.boss.phaseTwo()) {
			this.switchFlight(level);
		}
		if (this.boss.flying()) {
			this.hover(target);
		} else if (this.boss.move() == Move.IDLE) {
			this.approach(target);
		}
		double dist = this.boss.distanceToSqr(target);
		if (this.attackCooldown <= 0 && this.boss.move() == Move.IDLE) {
			this.pick(target, dist);
		}
		switch (this.boss.move()) {
			case AIR_COMBUSTION -> this.airCombustion(level, target);
			case DECIMATE -> this.decimate(level, target);
			case DAWNBREAKER -> this.dawnbreaker(level, target);
			case CHAOS_STORM -> this.chaosStorm(level);
			case FLAMETHROWER -> this.flamethrower(level, target, dist);
			case SUNFIRE_RUSH -> this.sunfireRush(level, target);
			case CONFLAGRATION -> this.conflagration(level, target);
			case BLAZE_BARRAGE -> this.blazeBarrage(level, target);
			case FLAMES_EDGE -> this.flamesEdge(level);
			case RADIANCE -> this.radiance(level);
			case WARMTH -> this.warmth(level);
			case OVERHEAT -> this.overheat(level, target);
			case INFERNO -> this.inferno(level);
			case FLAMES_REACH -> this.flamesReach(level, target, dist);
			case SKY_HIGH -> this.skyHigh(level);
			default -> {
			}
		}
	}

	/** Rolls one of his moves; it's taken only if it may be used from where he stands now. */
	private void pick(LivingEntity target, double dist) {
		Move[] all = Move.values();
		Move move = all[this.boss.getRandom().nextInt(all.length)];
		boolean two = this.boss.phaseTwo(), flying = this.boss.flying(), melee = this.inMelee(target);
		boolean go = switch (move) {
			case AIR_COMBUSTION -> true;
			case BLAZE_BARRAGE, SUNFIRE_RUSH -> (flying || two) && !melee;
			case CONFLAGRATION -> flying || two && this.specialCooldown <= 0;
			case DECIMATE, DAWNBREAKER -> melee && !flying || two;
			case FLAMES_EDGE -> dist < (two ? 80.0 : 55.0) && !flying;
			case CHAOS_STORM -> !flying && dist < 80.0 && this.specialCooldown <= 0;
			case FLAMETHROWER -> (flying || two) && dist < STREAM_REACH_SQ;
			case RADIANCE -> two && melee && this.specialCooldown <= 0;
			case WARMTH -> two && this.specialCooldown <= 0 && this.boss.getRandom().nextBoolean();
			case OVERHEAT, INFERNO -> two && dist < 200.0;
			case FLAMES_REACH -> !flying && dist < (two ? PULL_REACH_TWO_SQ : PULL_REACH_SQ);
			case SKY_HIGH -> two && this.specialCooldown <= 0;
			default -> false;
		};
		if (go) {
			this.status = 0;
			this.length = length(move, two);
			this.boss.getNavigation().stop();
			this.boss.setMove(move);
		}
	}

	static int length(Move move, boolean two) {
		return switch (move) {
			case AIR_COMBUSTION -> 55;
			case DECIMATE -> 60;
			case DAWNBREAKER -> 40;
			case CHAOS_STORM, FLAMETHROWER -> 90;
			case SUNFIRE_RUSH -> 117;
			case CONFLAGRATION -> two ? 140 : 60;
			case BLAZE_BARRAGE, WARMTH, OVERHEAT -> 100;
			case FLAMES_EDGE -> two ? 90 : 60;
			case RADIANCE -> 120;
			case INFERNO -> 160;
			case FLAMES_REACH -> 60;
			case SKY_HIGH -> 210;
			default -> 0;
		};
	}

	/** Swaps which twin flies every so often, and makes sure one of them does. */
	private void switchFlight(ServerLevel level) {
		LivingEntity twin = this.boss.partner(level);
		if (!(twin instanceof Twin.Flier other)) {
			return;
		}
		if (--this.boss.flightTimer <= 0) {
			this.boss.flightTimer = SWITCH;
			boolean fly = !this.boss.flying();
			this.boss.setFlying(fly);
			other.setFlying(!fly);
		} else if (other.flying() == this.boss.flying()) {
			this.boss.flightTimer = SWITCH;
			boolean fly = this.boss.getRandom().nextBoolean();
			this.boss.setFlying(fly);
			other.setFlying(!fly);
		}
	}

	/** Walks at his foe. */
	private void approach(LivingEntity target) {
		this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
		if (--this.repath <= 0) {
			this.repath = 10;
			this.boss.getNavigation().moveTo(target, 1.0);
		}
	}

	/** Hovers over his foe, drifting round them and picking a new spot every so often. */
	private void hover(LivingEntity target) {
		this.boss.getNavigation().stop();
		this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
		Vec3 v = this.boss.getDeltaMovement().multiply(0.8, 0.6, 0.8);
		double dy = v.y;
		if (this.boss.getY() < target.getY() + this.flyY) {
			dy = Math.max(0.0, dy);
			dy += 0.3 - dy * 0.6;
		}
		v = new Vec3(v.x, dy, v.z);
		if (this.offset == null || ++this.repick >= REPICK) {
			this.offset = this.randomOffset();
			this.repick = 0;
		}
		Vec3 to = new Vec3(target.getX() - this.boss.getX() + this.offset.x, 0.0, target.getZ() - this.boss.getZ() + this.offset.z);
		if (to.horizontalDistanceSqr() > 9.0) {
			Vec3 n = to.normalize();
			v = v.add(n.x * 0.3 - v.x * 0.6, 0.0, n.z * 0.3 - v.z * 0.6);
		}
		this.boss.setDeltaMovement(v);
	}

	private Vec3 randomOffset() {
		return new Vec3(this.side(3 + this.boss.getRandom().nextInt(8)), 0.0, this.side(3 + this.boss.getRandom().nextInt(8)));
	}

	private int side(int n) {
		return this.boss.getRandom().nextBoolean() ? n : -n;
	}

	/** Once a move has run its length: back to idle, rested for `cooldown` (and his special moves for `special`). */
	private void endIfDone(int cooldown, int special) {
		if (this.status <= this.length) {
			return;
		}
		this.status = 0;
		this.attackCooldown = cooldown;
		if (special != 0) {
			this.specialCooldown = special;
		}
		this.length = 0;
		this.boss.setMove(Move.IDLE);
		this.exploded = false;
		this.flyY = FLY_Y;
		this.fell = 0.0F;
		this.at = null;
	}

	private void hold() {
		this.boss.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 255, false, false));
	}

	private boolean inMelee(LivingEntity target) {
		float reach = this.boss.getBbWidth() * 2.0F;
		return this.boss.distanceToSqr(target) <= reach * reach + target.getBbWidth();
	}

	/** Strikes one foe (never his twin or a Warmth), setting them alight while he's empowered. */
	private boolean strike(ServerLevel level, LivingEntity e, float damage) {
		if (Twin.spared(this.boss, e)) {
			return false;
		}
		if (e.hurtServer(level, this.boss.damageSources().mobAttack(this.boss), damage)) {
			if (this.boss.empowered()) {
				e.igniteForSeconds(2.0F);
			}
			return true;
		}
		return false;
	}

	private Iterable<LivingEntity> near(ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this.boss && e.isAlive());
	}

	private void sound(ServerLevel level, @Nullable BlockPos pos, SoundEvent sound, float pitch) {
		level.playSound(null, pos == null ? this.boss.blockPosition() : pos, sound, SoundSource.HOSTILE, 1.0F, pitch);
	}

	/** Air Combustion: marks where his foe stands, then the air there bursts. */
	private void airCombustion(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status < 24) {
			this.at = target.blockPosition();
		}
		this.hold();
		if (this.at != null) {
			this.boss.getLookControl().setLookAt(Vec3.atCenterOf(this.at));
		}
		if (this.status == 25 && this.at != null) {
			Vec3 pos = Vec3.atCenterOf(this.at);
			AirCombustion blast = AirCombustion.of(level, this.boss, 35.0F, this.boss.phaseTwo() ? 5.0F : 3.0F, 12, this.boss.empowered());
			blast.snapTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
			level.addFreshEntity(blast);
		}
		this.endIfDone(15, 0);
	}

	/** Decimate: a rising blow that launches his foe, then a sunlight blade. */
	private void decimate(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		this.boss.getLookControl().setLookAt(target);
		if (this.status == 17) {
			this.sound(level, null, Souls.DAY_STALKER_DECIMATE, 1.0F);
		}
		if (this.status == 29) {
			if (this.inMelee(target) && this.strike(level, target, 30.0F)) {
				target.push(0.0, 1.0, 0.0);
				target.needsSync = true;
			}
			if (this.boss.phaseTwo()) {
				float yaw = (float) Math.toDegrees(Mth.atan2(target.getZ() - this.boss.getZ(), target.getX() - this.boss.getX()));
				this.line(level, yaw, this.boss.position(), 4, 16, 1.25F, (pos, warmup, y) -> {
					BlockPos block = BlockPos.containing(pos);
					if (level.getBlockState(block).isAir()) {
						level.setBlockAndUpdate(block, Blocks.FIRE.defaultBlockState());
					}
				});
			}
		}
		if (this.status == 42) {
			boolean two = this.boss.phaseTwo();
			this.sunlight(level, target, two ? 1 : 0, two ? 25.0F : 15.0F, 0.0F);
		}
		this.endIfDone(30, 0);
	}

	/** Dawnbreaker: two sweeps and a heavier third. */
	private void dawnbreaker(ServerLevel level, LivingEntity target) {
		this.status++;
		this.boss.getNavigation().stop();
		if (this.status == 11 || this.status == 21) {
			this.sweep(level, target, 10.0F + this.status / 2.0F, 1.0F);
			if (this.boss.phaseTwo()) {
				this.sunlight(level, target, 0, 20.0F, 0.0F);
			}
		}
		if (this.status == 32) {
			this.sweep(level, target, 25.0F, 0.75F);
			if (this.boss.phaseTwo()) {
				this.sunlight(level, target, 2, 30.0F, 0.0F);
			}
		}
		this.endIfDone(this.boss.phaseTwo() ? 10 : 20, 0);
	}

	private void sweep(ServerLevel level, LivingEntity target, float damage, float pitch) {
		this.sound(level, null, SoundEvents.PLAYER_ATTACK_SWEEP, pitch);
		if (this.inMelee(target)) {
			this.strike(level, target, damage);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getEyeY(), target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** Chaos Storm: flame pillars rising one after another round him. */
	private void chaosStorm(ServerLevel level) {
		this.status++;
		this.hold();
		this.boss.getNavigation().stop();
		boolean two = this.boss.phaseTwo();
		if (this.status == 18) {
			this.sound(level, null, SoundEvents.GUARDIAN_ATTACK, 1.0F);
			float radius = two ? 2.1F : 1.85F;
			int count = two ? 32 : 16;
			for (int i = 0; i < count; i++) {
				int x = this.boss.getBlockX() + this.boss.getRandom().nextInt(16) - 8, z = this.boss.getBlockZ() + this.boss.getRandom().nextInt(16) - 8;
				FlamePillar pillar = FlamePillar.of(level, this.boss, 48.0F, radius, i * 2);
				if (two) {
					pillar.metal(6.0F, 3.0F);
				}
				pillar.snapTo(x, this.boss.getBlockY(), z, 0.0F, 0.0F);
				level.addFreshEntity(pillar);
			}
		}
		this.endIfDone(two ? 10 : 40, two ? 0 : 60);
	}

	/** Flamethrower: a stream of fire at his foe, reaching no further than it can. */
	private void flamethrower(ServerLevel level, LivingEntity target, double dist) {
		this.status++;
		if (this.status >= 20 && this.status < 65) {
			BlockPos to = dist < STREAM_REACH_SQ ? BlockPos.containing(target.getX(), target.getY(0.5), target.getZ())
				: this.toward(target, STREAM_REACH_SQ, dist, target.getY(0.5));
			this.boss.setFlameTarget(to);
			this.boss.setFlames(1);
			this.boss.getLookControl().setLookAt(target);
			if (this.status % 4 == 0) {
				for (LivingEntity e : this.near(level, new AABB(Vec3.atCenterOf(to), this.boss.position()).inflate(1.0))) {
					if (!Twin.spared(this.boss, e)) {
						e.hurtServer(level, this.boss.damageSources().magic(), this.boss.phaseTwo() ? 2.0F : 1.0F);
						e.igniteForSeconds(3.0F);
					}
				}
				this.sound(level, to, SoundEvents.BLAZE_SHOOT, 1.0F);
			}
			if (this.boss.phaseTwo()) {
				for (int frame : STREAM_SWEEPS) {
					if (this.status == frame) {
						this.aoeMelee(level, target, dist, 2.0, 15.0F);
						this.sound(level, null, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F);
					}
				}
			}
		}
		if (this.status >= 65) {
			this.boss.setFlames(0);
		}
		this.endIfDone(this.boss.phaseTwo() ? 10 : 50, 0);
	}

	/**
	 * A spot on the way to his foe, as far out as the original's reach: its formula scales by the squared reach over the squared
	 * distance, which we keep.
	 */
	private BlockPos toward(LivingEntity target, double reach, double dist, double y) {
		double k = reach / dist;
		return BlockPos.containing(this.boss.getBlockX() + k * (target.getBlockX() - this.boss.getBlockX()), this.boss.getBlockY() + k
			* (y - this.boss.getBlockY()), this.boss.getBlockZ() + k * (target.getBlockZ() - this.boss.getBlockZ()));
	}

	/** Strikes all round his foe if they're in reach, or round a spot on the way to them. */
	private void aoeMelee(ServerLevel level, LivingEntity target, double dist, double grow, float damage) {
		BlockPos pos = this.inMelee(target) ? target.blockPosition() : this.toward(target, this.boss.distanceToSqr(target), dist, target.getEyeY());
		for (LivingEntity e : this.near(level, new AABB(pos).inflate(grow))) {
			this.strike(level, e, damage);
		}
	}

	/** Sunfire Rush: blade after blade of sunlight. */
	private void sunfireRush(ServerLevel level, LivingEntity target) {
		this.status++;
		this.boss.getLookControl().setLookAt(target);
		if (this.status == 45 || this.status == 60) {
			this.sunlight(level, target, 0, 15.0F, 0.0F);
		} else if (this.status == 71) {
			this.sunlight(level, target, 1, 20.0F, -45.0F);
		} else if (this.status == 83) {
			this.sunlight(level, target, 1, 20.0F, 45.0F);
		} else if (this.status == 96) {
			this.sunlight(level, target, 2, 25.0F, 0.0F);
		}
		this.endIfDone(this.boss.phaseTwo() ? 10 : 70, 0);
	}

	/** Throws a sunlight blade at his foe: 0 small, 1 big, 2 the great upright one; turned `roll` degrees about its flight. */
	private void sunlight(ServerLevel level, LivingEntity target, int size, float damage, float roll) {
		EntityType<Moonlight> type = size == 0 ? Souls.SUNLIGHT : size == 1 ? Souls.SUNLIGHT_BIG : Souls.SUNLIGHT_WAVE;
		int life = size == 0 ? 15 : 30, burst = size == 0 ? 30 : size == 1 ? 75 : 150, fire = size == 0 ? 20 : size == 1 ? 40 : 60;
		Moonlight blade = new Moonlight(type, level, this.boss, damage, life, burst).roll(roll);
		if (this.boss.empowered()) {
			blade.fire(fire);
		}
		blade.setPos(this.boss.getX(), this.boss.getEyeY(), this.boss.getZ());
		blade.shoot(new Vec3(target.getX() - this.boss.getX(), target.getEyeY() - this.boss.getY(1.0), target.getZ() - this.boss.getZ()), 1.5);
		level.addFreshEntity(blade);
		this.sound(level, null, SoundEvents.BLAZE_SHOOT, 1.0F);
		this.sound(level, target.blockPosition(), SoundEvents.BLAZE_SHOOT, 1.0F);
	}

	/** Conflagration: a volley of fireballs; in his second phase one sun swelling over him that then falls on his foe. */
	private void conflagration(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.boss.getLookControl().setLookAt(target);
		if (!two) {
			if (this.status >= 20 && this.status <= 40 && this.status % 4 == 0) {
				Vec3 dir = new Vec3(target.getX() - this.boss.getX(), target.getY(0.5) - (this.boss.getEyeY() + 1.5), target.getZ() - this.boss.getZ());
				SunFireball ball = SunFireball.thrown(level, this.boss, dir, 2.0F);
				ball.setPos(this.boss.getX(), this.boss.getEyeY() + 1.0, this.boss.getZ());
				level.addFreshEntity(ball);
			}
		} else {
			this.boss.getNavigation().stop();
			if (this.status == 15) {
				SunFireball ball = SunFireball.growing(level, this.boss, target, 5.0F);
				ball.setPos(this.boss.getX(), this.boss.getEyeY() + 4.0, this.boss.getZ());
				level.addFreshEntity(ball);
			}
		}
		this.endIfDone(two ? 20 : 80, two ? 160 : 0);
	}

	/** Blaze Barrage: small fireballs from all round him. */
	private void blazeBarrage(ServerLevel level, LivingEntity target) {
		this.status++;
		this.boss.getNavigation().stop();
		this.boss.getLookControl().setLookAt(target);
		Vec3 facing = this.boss.getViewVector(1.0F);
		for (int i = 0; i < (this.boss.phaseTwo() ? 2 : 1); i++) {
			Vec3 dir = new Vec3(target.getX() - this.boss.getX(), target.getEyeY() - this.boss.getY(1.0), target.getZ() - this.boss.getZ());
			SmallFireball ball = new SmallFireball(level, this.boss, dir.normalize());
			ball.setPos(this.boss.getX() + facing.x * this.side(this.boss.getRandom().nextInt(6)), this.boss.getY(0.5) + this.boss.getRandom().nextInt(4)
				- 1, this.boss.getZ() + facing.z * this.side(this.boss.getRandom().nextInt(6)));
			level.addFreshEntity(ball);
			if (this.status % 4 == 0) {
				this.sound(level, null, SoundEvents.BLAZE_SHOOT, 1.0F);
			}
		}
		this.endIfDone(40, 0);
	}

	/** Flames Edge: a ring of flame gathers round him, then bursts. */
	private void flamesEdge(ServerLevel level) {
		this.status++;
		this.boss.getNavigation().stop();
		boolean two = this.boss.phaseTwo();
		this.boss.setEdgeRadius(two ? 8.0F : 6.0F);
		int start = two ? 20 : 5, burst = two ? 41 : 22;
		if (this.status >= start && this.status < burst) {
			this.boss.setFlames(2);
		} else if (this.status >= burst && this.status <= burst + 2) {
			this.boss.setFlames(3);
		} else if (this.status > burst + 2) {
			this.boss.setFlames(0);
		}
		if (this.status == burst) {
			this.sound(level, null, two ? Souls.DAY_STALKER_SPIN_EMPOWERED : Souls.DAY_STALKER_SPIN, 1.0F);
			this.aoe(level, two ? 6.2 : 4.3, two ? 40.0F : 35.0F, two ? 1.5F : 1.0F);
		}
		this.endIfDone(two ? 10 : 30, 0);
	}

	/** Strikes everyone round him, throwing them back. */
	private void aoe(ServerLevel level, double grow, float damage, float knockback) {
		for (LivingEntity e : this.near(level, this.boss.getBoundingBox().inflate(grow))) {
			if (this.strike(level, e, damage) && knockback > 0.0F) {
				e.knockback(knockback, this.boss.getX() - e.getX(), this.boss.getZ() - e.getZ(), this.boss.damageSources().mobAttack(this.boss), 0.0F);
			}
		}
	}

	/** Radiance: he gathers light and bursts. */
	private void radiance(ServerLevel level) {
		this.status++;
		this.boss.getNavigation().stop();
		if (this.status == 75) {
			this.sound(level, null, Souls.DAY_STALKER_RADIANCE, 1.0F);
		}
		if (this.status == 80) {
			this.sound(level, null, Souls.DAWNBREAKER, 1.0F);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 150, 1.5, 1.0, 1.5, 0.2);
			level.sendParticles(ParticleTypes.FLAME, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 150, 1.5, 1.0, 1.5, 0.2);
			this.aoe(level, 4.0, 60.0F, 4.0F);
		}
		this.endIfDone(40, 140);
	}

	/** Warmth: calls four Warmths round him into the air. */
	private void warmth(ServerLevel level) {
		this.status++;
		if (this.status == 84) {
			this.sound(level, null, SoundEvents.LAVA_EXTINGUISH, 1.0F);
			for (int i = 0; i < 4; i++) {
				Warmth warmth = Souls.WARMTH.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (warmth == null) {
					continue;
				}
				Vec3 pos = this.air(level, new Vec3(this.boss.getX() + this.side(2 + this.boss.getRandom().nextInt(4)), this.boss.getY()
					+ this.boss.getRandom().nextInt(4) + 2, this.boss.getZ() + this.side(2 + this.boss.getRandom().nextInt(4))));
				warmth.snapTo(pos.x, pos.y, pos.z, this.boss.getRandom().nextFloat() * 360.0F, 0.0F);
				warmth.finalizeSpawn(level, level.getCurrentDifficultyAt(warmth.blockPosition()), EntitySpawnReason.MOB_SUMMONED, null);
				warmth.setTarget(this.boss.getTarget());
				level.addFreshEntity(warmth);
			}
		}
		this.endIfDone(20, 160);
	}

	/** The first open air at or a few blocks over `start`. */
	private Vec3 air(Level level, Vec3 start) {
		Vec3 pos = start;
		for (int i = 0; i < 5 && !level.getBlockState(BlockPos.containing(pos)).isAir(); i++) {
			pos = pos.add(0.0, 1.0, 0.0);
		}
		return pos;
	}

	/** Overheat: nine lines of flame pillars march out at his foe. */
	private void overheat(ServerLevel level, LivingEntity target) {
		this.status++;
		this.boss.getNavigation().stop();
		if (this.status == 1) {
			this.sound(level, null, Souls.OVERHEAT_CHARGE, 1.0F);
			this.sound(level, target.blockPosition(), Souls.OVERHEAT_CHARGE, 1.0F);
		}
		if (this.status <= 57) {
			this.lowest = Math.min(target.getY(), this.boss.getY());
			this.rotation = (float) Math.toDegrees(Mth.atan2(target.getZ() - this.boss.getZ(), target.getX() - this.boss.getX()));
			this.boss.getLookControl().setLookAt(target);
		}
		if (this.status == 67 && this.rotation != 0.0F && this.lowest != 0.0) {
			float rad = (float) Math.toRadians(this.rotation);
			Vec3 forward = new Vec3(Math.cos(rad), 0.0, Math.sin(rad));
			Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			for (int i = -4; i <= 4; i++) {
				Vec3 start = this.boss.position().add(right.scale(i * 2.0));
				int delay = -6 + Math.abs(i * 6);
				this.line(level, this.rotation, start, 10, 20, 2.0F, (pos, warmup, yaw) -> this.pillar(level, pos, delay, yaw));
			}
		}
		this.endIfDone(40, 0);
	}

	/** Inferno: a leap up, a blast where he lands, and a greater one after. */
	private void inferno(ServerLevel level) {
		this.status++;
		this.boss.getNavigation().stop();
		if (this.status == 23) {
			this.sound(level, null, SoundEvents.BLAZE_SHOOT, 1.0F);
			this.boss.setFlying(true);
			this.boss.push(0.0, 0.75, 0.0);
		}
		if (this.status == 69) {
			this.boss.setFlying(false);
			this.boss.setDeltaMovement(0.0, -2.0, 0.0);
		}
		if (this.status >= 70 && this.status <= 100 && this.boss.onGround() && !this.exploded) {
			this.blast(level, 6.0F);
			this.exploded = true;
		}
		if (this.status == 125) {
			this.blast(level, 8.0F);
		}
		this.endIfDone(30, 0);
	}

	private void blast(ServerLevel level, float power) {
		level.explode(this.boss, this.boss.getX(), this.boss.getY(), this.boss.getZ(), power, Level.ExplosionInteraction.MOB);
	}

	/** Sky High: up into the sky over his foe, then down in a ring of pillars, the harder the further he fell. */
	private void skyHigh(ServerLevel level) {
		this.status++;
		this.boss.getNavigation().stop();
		if (this.status == 23) {
			this.sound(level, null, SoundEvents.BLAZE_SHOOT, 1.0F);
			this.sound(level, null, Souls.NIGHT_PROWLER_SCREAM, 1.0F);
			this.boss.setFlying(true);
			this.flyY = SKY_Y;
			this.boss.push(0.0, 1.5, 0.0);
		}
		if (this.status == 142) {
			this.boss.setFlying(false);
			this.boss.setDeltaMovement(0.0, -3.0, 0.0);
		}
		this.fell = Math.max(this.fell, (float) this.boss.fallDistance);
		if (this.status >= 146 && this.status <= 190 && this.boss.onGround() && !this.exploded) {
			for (LivingEntity e : this.near(level, this.boss.getBoundingBox().inflate(this.fell / 2.5F))) {
				this.strike(level, e, 20.0F + this.fell);
			}
			this.ring(level, this.boss.getYRot(), this.boss.position(), 10, 10, 1.5F, 1.75F);
			level.playSound(null, this.boss.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
			float scale = this.fell >= 10.0F ? this.fell / 10.0F : 1.0F;
			level.sendParticles(ParticleTypes.FLAME, this.boss.getX(), this.boss.getY() + 0.5, this.boss.getZ(), Mth.floor(200 * scale), 2.0 * scale, 0.5,
				2.0 * scale, 0.3);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.boss.getX(), this.boss.getY() + 0.5, this.boss.getZ(), Mth.floor(100 * scale),
				2.0 * scale, 0.5, 2.0 * scale, 0.2);
			this.exploded = true;
		}
		this.endIfDone(5, 80);
	}

	/** Flames Reach: a pull along a chain of fire, then a slam in front of him. */
	private void flamesReach(ServerLevel level, LivingEntity target, double dist) {
		this.status++;
		this.boss.getNavigation().stop();
		double reach = this.boss.phaseTwo() ? PULL_REACH_TWO_SQ : PULL_REACH_SQ;
		if (this.status <= 29) {
			this.boss.getLookControl().setLookAt(target);
		}
		if (this.status == 5) {
			this.sound(level, null, Souls.DAY_STALKER_WINDUP, 1.0F);
		}
		if (this.status == 29) {
			BlockPos to = dist < reach ? target.blockPosition() : this.toward(target, reach, dist, target.getEyeY());
			for (LivingEntity e : this.near(level, new AABB(Vec3.atCenterOf(to), this.boss.position()).inflate(1.0))) {
				if (this.strike(level, e, 20.0F)) {
					e.knockback(3.0, e.getX() - this.boss.getX(), e.getZ() - this.boss.getZ(), this.boss.damageSources().mobAttack(this.boss), 0.0F);
				}
			}
			this.sound(level, to, Souls.DAY_STALKER_PULL, 1.0F);
		}
		if (this.status == 43) {
			Vec3 facing = this.boss.getViewVector(1.0F);
			Vec3 pos = new Vec3(this.boss.getBlockX() + facing.x * 3.0, this.boss.getBlockY(), this.boss.getBlockZ() + facing.z * 3.0);
			BlockPos block = BlockPos.containing(pos);
			level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.3, pos.z, 100, 1.5, 0.3, 1.5, 0.2);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y + 0.3, pos.z, 50, 1.5, 0.3, 1.5, 0.1);
			this.sound(level, block, SoundEvents.GENERIC_EXPLODE.value(), 1.0F);
			if (this.boss.phaseTwo()) {
				this.pillar(level, pos, -6, this.boss.getYRot());
			}
			for (LivingEntity e : this.near(level, new AABB(block).inflate(3.0))) {
				this.strike(level, e, 25.0F);
			}
		}
		this.endIfDone(this.boss.phaseTwo() ? 10 : 40, 0);
	}

	/** One of his great pillars (fire left behind) at `pos`, rising after `warmup` ticks. */
	private void pillar(ServerLevel level, Vec3 pos, int warmup, float yaw) {
		FlamePillar pillar = FlamePillar.of(level, this.boss, 40.0F, 2.5F, warmup).sparks(1.5F);
		pillar.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		level.addFreshEntity(pillar);
		level.playSound(null, BlockPos.containing(pos), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
	}

	/** What's done at each spot of a line or ring: its place on the ground, its delay (ticks) and its facing. */
	interface Spot {
		void at(Vec3 pos, int warmup, float yaw);
	}

	/** Does `spot` at `amount` points along a line out from `start` at `yaw`, `spacing` apart, each on the ground there. */
	private void line(ServerLevel level, float yaw, Vec3 start, double maxY, int amount, float spacing, Spot spot) {
		float f = (float) Math.toRadians(yaw);
		for (int i = 0; i < amount; i++) {
			double h = spacing * (i + 1.0);
			this.ground(level, start.x + Mth.cos(f) * h, start.z + Mth.sin(f) * h, start.y - maxY, start.y + maxY, -6 + i * 2, yaw, spot);
		}
	}

	/** Pillars in `ripples` rings round `start`, each ring wider (and more crowded) than the last and rising after it. */
	private void ring(ServerLevel level, float yaw, Vec3 start, double maxY, int ripples, float radius, float grow) {
		float rad = (float) Math.toRadians(yaw);
		for (int wave = 0; wave < ripples; wave++) {
			double dist = radius + wave * grow;
			int step = Mth.floor(80.0F / (wave + 1.0F));
			for (int deg = 0; deg < 360; deg += step) {
				float angle = rad + deg * Mth.DEG_TO_RAD;
				this.ground(level, start.x + dist * Math.cos(angle), start.z + dist * Math.sin(angle), start.y - maxY, start.y + maxY, 3 * (wave + 1),
					yaw + deg, (pos, warmup, y) -> this.pillar(level, pos, warmup - 6, y));
			}
		}
	}

	/** Does `spot` on the ground at x, z, looking down from `maxY` to `minY`; nothing if there's none. */
	private void ground(ServerLevel level, double x, double z, double minY, double maxY, int warmup, float yaw, Spot spot) {
		BlockPos pos = BlockPos.containing(x, maxY, z);
		do {
			BlockPos below = pos.below();
			BlockState under = level.getBlockState(below);
			if (under.isFaceSturdy(level, below, Direction.UP)) {
				double lift = 0.0;
				if (!level.getBlockState(pos).isAir()) {
					VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
					if (!shape.isEmpty()) {
						lift = shape.max(Direction.Axis.Y);
					}
				}
				spot.at(new Vec3(x, pos.getY() + lift, z), warmup, yaw);
				return;
			}
			pos = below;
		} while (pos.getY() >= Mth.floor(minY) - 1);
	}
}
