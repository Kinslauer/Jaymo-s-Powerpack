package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.ReturningKnight.Move;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Returning Knight fighting: picks his moves and plays them out, as Soulslike Weaponry's {@code ReturningKnightGoal}
 * does. Mace of Spades sweeps where his foe stood and then crushes where they stand; Obliterate brings the mace down on
 * them and raises a Remnant where a foe dies under it; Blinding Reflection flashes in a close foe's eyes; Rupture breaks
 * the ground for eighteen blocks round; and his summons calls Remnants and Dark Sorcerers (only Remnants below half his
 * health) while none of his sorcerers live. Below half his health he stands unbreakable once.
 */
class ReturningKnightGoal extends Goal {
	/** His rests (ticks): between moves, before Rupture or a summons, and between summonses. Each foe on him cuts them. */
	static final int ATTACK_COOLDOWN = 40, SPECIAL_COOLDOWN = 80, SUMMON_COOLDOWN = 200;
	/** How long he stands unbreakable, and when his shield rings (ticks). */
	static final int UNBREAKABLE_TICKS = 38, UNBREAKABLE_RING = 19;
	/** Squared reaches of his moves. */
	static final double MACE_REACH_SQ = 50.0, OBLITERATE_REACH_SQ = 75.0, BLIND_REACH_SQ = 25.0, RUPTURE_REACH_SQ = 300.0;
	/** How far round him he calls his warriors (blocks), how far down and up he looks for ground, and tries per warrior. */
	static final int SUMMON_RADIUS = 10, SUMMON_DOWN = 8, SUMMON_UP = 5, SUMMON_TRIES = 10;
	/** Ticks idle past his rest before he gives up on a move he can't reach and picks another. */
	static final int GIVE_UP = 40;
	/** How often he looks for a new path to his foe (ticks). */
	static final int REPATH = 10;
	/** The moves he picks from: Obliterate twice, as the original's sixth roll fell to it. */
	private static final Move[] PICKS = {Move.OBLITERATE, Move.BLINDING, Move.RUPTURE, Move.SUMMON, Move.OBLITERATE, Move.MACE};

	private final ReturningKnight boss;
	private int attackCooldown, specialCooldown, summonCooldown, status, unseen, repath, unbreakableTimer;
	private boolean usedUnbreakable;
	/** The move he means to make next; he opens with a summons. */
	private Move next = Move.SUMMON;
	private BlockPos at;

	ReturningKnightGoal(ReturningKnight boss) {
		this.boss = boss;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.boss.getTarget();
		return !this.boss.rising() && target != null && target.isAlive() && this.boss.canAttack(target);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void stop() {
		this.boss.setAggressive(false);
		this.boss.getNavigation().stop();
		if (this.boss.move() != Move.DEATH && this.boss.move() != Move.RISE) {
			this.boss.setMove(Move.IDLE);
		}
		this.attackCooldown = 10;
		this.status = 0;
		this.at = null;
	}

	private int cooldown(int base, float scale) {
		return (int) Math.floor(base * scale) - this.boss.attackersCut() * 2;
	}

	/** Ends a move: back to idle, rested by `scale` of his rest, the next move rolled. */
	private void end(float scale) {
		this.boss.setMove(Move.IDLE);
		this.attackCooldown = this.cooldown(ATTACK_COOLDOWN, scale);
		this.status = 0;
		this.at = null;
		this.boss.getNavigation().stop();
		this.roll();
	}

	private void roll() {
		this.next = PICKS[this.boss.getRandom().nextInt(PICKS.length)];
	}

	private void hold() {
		this.boss.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 20, false, false));
	}

	private static void burst(ServerLevel level, ParticleOptions a, ParticleOptions b, double x, double y, double z, int count, double spread) {
		level.sendParticles(a, x, y, z, count, spread, spread / 2, spread, 0.1);
		level.sendParticles(b, x, y, z, count / 2, spread, spread / 2, spread, 0.1);
	}

	@Override
	public void tick() {
		if (this.boss.rising() || this.boss.isDeadOrDying() || !(this.boss.level() instanceof ServerLevel level)) {
			return;
		}
		this.attackCooldown--;
		this.specialCooldown--;
		this.summonCooldown--;
		this.unbreakableTimer--;
		LivingEntity target = this.boss.getTarget();
		if (target == null) {
			return;
		}
		this.boss.setAggressive(true);
		this.boss.getLookControl().setLookAt(target.getX(), target.getEyeY(), target.getZ());
		this.unseen = this.boss.getSensing().hasLineOfSight(target) ? 0 : this.unseen + 1;
		double dist = this.boss.distanceToSqr(target);

		if (this.boss.move() == Move.UNBREAKABLE) {
			this.hold();
			if (this.unbreakableTimer == UNBREAKABLE_RING) {
				level.playSound(null, this.boss.blockPosition(), Souls.KNIGHT_SHIELD, SoundSource.HOSTILE, 0.75F, 1.0F);
			}
			if (this.unbreakableTimer < 0) {
				this.boss.setMove(Move.IDLE);
			}
			return;
		}
		if (this.boss.move() == Move.IDLE) {
			if (this.boss.weakened() && !this.usedUnbreakable && this.attackCooldown > 20) {
				this.usedUnbreakable = true;
				this.unbreakableTimer = UNBREAKABLE_TICKS;
				this.boss.setMove(Move.UNBREAKABLE);
				this.boss.getNavigation().stop();
				return;
			}
			this.start(target, dist);
		}
		switch (this.boss.move()) {
			case SUMMON -> this.summon(level, target);
			case MACE -> this.mace(level, target);
			case OBLITERATE -> this.obliterate(level);
			case BLINDING -> this.blinding(level, target, dist);
			case RUPTURE -> this.rupture(level);
			default -> this.approach(target);
		}
	}

	/** Starts his next move if it's rested and in reach; past a while waiting on one, rolls another. */
	private void start(LivingEntity target, double dist) {
		if (this.next == Move.RUPTURE && this.specialCooldown > 60 || this.next == Move.SUMMON && this.specialCooldown > 100
			|| this.attackCooldown < -GIVE_UP) {
			this.roll();
			if (this.attackCooldown < -GIVE_UP) {
				this.attackCooldown = 0;
			}
		}
		if (this.attackCooldown >= 0) {
			return;
		}
		boolean go = switch (this.next) {
			case SUMMON -> this.specialCooldown < 0 && this.summonCooldown < 0 && !this.boss.healersAlive();
			case MACE -> dist < MACE_REACH_SQ;
			case OBLITERATE -> dist < OBLITERATE_REACH_SQ;
			case BLINDING -> dist < BLIND_REACH_SQ;
			case RUPTURE -> this.specialCooldown < 0 && dist < RUPTURE_REACH_SQ;
			default -> false;
		};
		if (go) {
			this.status = 0;
			this.at = target.blockPosition();
			this.boss.getNavigation().stop();
			this.boss.setMove(this.next);
		}
	}

	/** Walks at his foe while he can see them. */
	private void approach(LivingEntity target) {
		if (this.unseen < 5 && --this.repath <= 0) {
			this.repath = REPATH;
			this.boss.getNavigation().moveTo(target, 1.0);
		}
	}

	private boolean strike(ServerLevel level, LivingEntity e, float damage) {
		return e.hurtServer(level, this.boss.damageSources().mobAttack(this.boss), damage);
	}

	private Iterable<LivingEntity> near(ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this.boss && e.isAlive());
	}

	private void face(BlockPos pos) {
		this.boss.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
	}

	/** Children of the grave: calls Remnants and Dark Sorcerers up round him, and slows his foe. */
	private void summon(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		if (this.status == 30) {
			int remnants = 2 + this.boss.getRandom().nextInt(3), sorcerers = 1 + this.boss.getRandom().nextInt(2);
			if (this.boss.weakened()) {
				remnants += sorcerers;
				sorcerers = 0;
			}
			this.call(level, remnants, false);
			this.call(level, sorcerers, true);
			burst(level, ParticleTypes.LARGE_SMOKE, ParticleTypes.SOUL, target.getX(), target.getY(), target.getZ(), 150, 3.0);
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 80, 1), this.boss);
			level.playSound(null, target.blockPosition(), Souls.NIGHTFALL_SPAWN, SoundSource.HOSTILE, 0.7F, 1.0F);
		}
		if (this.status >= 48) {
			this.end(1.0F);
			this.summonCooldown = this.cooldown(SUMMON_COOLDOWN, 1.0F);
			this.specialCooldown = this.cooldown(SPECIAL_COOLDOWN, 1.5F);
		}
	}

	/** Calls `count` warriors up on open ground round him, giving up on each after a few tries. */
	private void call(ServerLevel level, int count, boolean healer) {
		int fails = 0;
		for (int made = 0; made < count && fails < SUMMON_TRIES;) {
			BlockPos pos = this.ground(level);
			if (pos == null) {
				fails++;
			} else {
				this.raise(level, Vec3.atBottomCenterOf(pos), healer);
				made++;
			}
		}
	}

	/** A spot of open air over ground somewhere round him (the highest in a random column), or none. */
	private BlockPos ground(ServerLevel level) {
		BlockPos start = this.boss.blockPosition();
		int x = start.getX() + this.boss.getRandom().nextInt(SUMMON_RADIUS * 2) - SUMMON_RADIUS;
		int z = start.getZ() + this.boss.getRandom().nextInt(SUMMON_RADIUS * 2) - SUMMON_RADIUS;
		for (int y = start.getY() + SUMMON_UP; y >= start.getY() - SUMMON_DOWN; y--) {
			BlockPos pos = new BlockPos(x, y, z);
			if (open(level, pos)) {
				return pos;
			}
		}
		return null;
	}

	static boolean open(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).isAir() && !level.getBlockState(pos.below()).isAir();
	}

	/** Raises one Remnant, or one Dark Sorcerer bound to heal him. */
	private void raise(ServerLevel level, Vec3 pos, boolean healer) {
		Mob mob = healer ? Souls.DARK_SORCERER.create(level, EntitySpawnReason.MOB_SUMMONED) : Souls.REMNANT.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (mob == null) {
			return;
		}
		mob.snapTo(pos.x, pos.y, pos.z, this.boss.getRandom().nextFloat() * 360.0F, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.MOB_SUMMONED, null);
		if (!healer) {
			mob.setTarget(this.boss.getTarget());
		}
		level.addFreshEntity(mob);
		if (healer) {
			this.boss.addHealer(mob.getUUID());
		}
		level.playSound(null, mob.blockPosition(), Souls.NIGHTFALL_SPAWN, SoundSource.HOSTILE, 1.0F, 1.0F);
		burst(level, ParticleTypes.SOUL, ParticleTypes.SCULK_SOUL, pos.x, pos.y + 0.5, pos.z, 40, 0.6);
	}

	/** Mace of Spades: sweeps the ground where his foe stood, then crushes where they stand now. */
	private void mace(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		if (this.at == null) {
			this.end(1.0F);
			return;
		}
		this.face(this.at);
		if (this.status == 7) {
			for (LivingEntity e : this.near(level, new AABB(this.at).inflate(5.0, 2.0, 5.0))) {
				e.knockback(2.0, this.boss.getX() - e.getX(), this.boss.getZ() - e.getZ(), this.boss.damageSources().mobAttack(this.boss), 0.0F);
				this.strike(level, e, 20.0F);
			}
			level.playSound(null, this.at, Souls.KNIGHT_SWIPE, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.status == 13) {
			this.at = target.blockPosition();
		}
		if (this.status == 21) {
			for (LivingEntity e : this.near(level, new AABB(this.at).inflate(3.0))) {
				e.push(0.0, 1.0, 0.0);
				e.needsSync = true;
				this.strike(level, e, 25.0F);
			}
			level.playSound(null, this.at, Souls.NIGHTFALL_BONK, SoundSource.HOSTILE, 1.0F, 1.0F);
			burst(level, ParticleTypes.EXPLOSION, ParticleTypes.SOUL_FIRE_FLAME, this.at.getX() + 0.5, this.at.getY() + 0.2, this.at.getZ() + 0.5, 60, 1.5);
		}
		if (this.status >= 36) {
			this.end(1.0F);
		}
	}

	/** Obliterate: brings the mace down where his foe stood; whoever dies under it rises a Remnant (two below half his health). */
	private void obliterate(ServerLevel level) {
		this.status++;
		this.hold();
		if (this.at == null) {
			this.end(1.0F);
			return;
		}
		this.face(this.at);
		if (this.status == 18) {
			for (LivingEntity e : this.near(level, new AABB(this.at).inflate(3.0))) {
				this.strike(level, e, 60.0F);
				e.setDeltaMovement(e.getDeltaMovement().x, 1.0, e.getDeltaMovement().z);
				e.needsSync = true;
				if (e.isDeadOrDying() && open(level, e.blockPosition())) {
					this.raise(level, e.position(), false);
					if (this.boss.weakened()) {
						this.raise(level, e.position(), false);
					}
				}
			}
			level.playSound(null, this.at, Souls.NIGHTFALL_BONK, SoundSource.HOSTILE, 1.0F, 1.0F);
			burst(level, ParticleTypes.EXPLOSION, ParticleTypes.SOUL_FIRE_FLAME, this.at.getX() + 0.5, this.at.getY() + 0.2, this.at.getZ() + 0.5, 80, 1.5);
		}
		if (this.status >= 32) {
			this.end(1.0F);
		}
	}

	/** Blinding Reflection: a flash off his mace in a close foe's eyes that blinds, slows and throws them. */
	private void blinding(ServerLevel level, LivingEntity target, double dist) {
		this.status++;
		this.hold();
		if (this.status == 12 && dist < BLIND_REACH_SQ) {
			this.strike(level, target, 10.0F);
			target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0), this.boss);
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 0), this.boss);
			target.knockback(2.0, this.boss.getX() - target.getX(), this.boss.getZ() - target.getZ(), this.boss.damageSources().mobAttack(this.boss), 0.0F);
			level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_FALL, SoundSource.HOSTILE, 1.0F, 1.0F);
			burst(level, ParticleTypes.END_ROD, ParticleTypes.WAX_OFF, target.getX(), target.getEyeY(), target.getZ(), 60, 0.8);
		}
		if (this.status >= 19) {
			this.end(0.0F);
		}
	}

	/** Rupture: two warning blows on the ground, then it bursts under everyone for eighteen blocks round. */
	private void rupture(ServerLevel level) {
		this.status++;
		this.hold();
		if (this.status == 21 || this.status == 33) {
			level.playSound(null, this.boss.blockPosition(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 2.0F, 1.0F);
		}
		if (this.status == 52) {
			for (LivingEntity e : this.near(level, this.boss.getBoundingBox().inflate(18.0, 8.0, 18.0))) {
				this.strike(level, e, 30.0F);
				e.setDeltaMovement(e.getDeltaMovement().x, 1.5, e.getDeltaMovement().z);
				e.needsSync = true;
				level.playSound(null, e.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
				burst(level, ParticleTypes.LARGE_SMOKE, ParticleTypes.SOUL_FIRE_FLAME, e.getX(), e.getY(), e.getZ(), 60, 1.0);
			}
		}
		if (this.status >= 70) {
			this.end(0.0F);
			this.specialCooldown = this.cooldown(SPECIAL_COOLDOWN, 1.0F);
		}
	}
}
