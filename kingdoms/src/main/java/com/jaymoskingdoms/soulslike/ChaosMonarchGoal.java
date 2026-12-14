package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.ChaosMonarch.Move;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Monarch of Chaos's moves (Soulslike Weaponry's {@code ChaosMonarchGoal}), one at a time with a rest between that
 * shortens as he weakens and as foes crowd him:
 * <ul>
 * <li>Teleport: a swirl of portal light, then a blink up to 32 blocks away; with nowhere to land, a blast that throws back
 * and hurts all round him instead.</li>
 * <li>Melee (only near his foe): two staff sweeps, a thrust and a crushing blow, all where his foe stood as he began.</li>
 * <li>Lightning: three rings of bolts round him, each wider than the last.</li>
 * <li>Shoot: a chaos skull ({@link ChaosSkull}) every few ticks.</li>
 * <li>Barrage: a stream of shots, either all of one kind aimed at his foe (shulker bullets, bottles o' enchanting, fireballs,
 * snowballs or spectral arrows) or each one of any kind.</li>
 * </ul>
 */
class ChaosMonarchGoal extends Goal {
	/** His rest between moves (ticks), cut by four for each time his health would fit in his full health. */
	static final float COOLDOWN = 20.0F;
	static final int WEAKNESS_CUT = 4;
	/** The farthest (squared, blocks) he starts his staff chain from. */
	static final double MELEE_RANGE_SQ = 40.0;
	/** Teleport: its swirl's ticks, the tick he goes, its end; how far he may land, the blast's reach, push and damage. */
	static final int TELEPORT_SWIRL = 10, TELEPORT_GO = 23, TELEPORT_END = 30;
	static final double TELEPORT_REACH = 64.0, BLAST_REACH = 5.0, BLAST_PUSH = 10.0;
	static final float BLAST_DAMAGE = 30.0F;
	/** Melee: the ticks he marks his foe's place, of his blows, and its end; the blows' reach and damage. */
	static final int MELEE_MARK = 5, SWEEP_ONE = 8, SWEEP_TWO = 16, THRUST = 27, BONK = 39, MELEE_END = 45;
	static final float SWEEP_DAMAGE = 15.0F, THRUST_DAMAGE = 20.0F, BONK_DAMAGE = 30.0F;
	/** Lightning: the tick of its call, of each ring, its end; the rings' spacing (blocks) and bolts' (degrees). */
	static final int LIGHTNING_CALL = 5, LIGHTNING_END = 30, RING_STEP = 5, BOLT_STEP = 30;
	static final int[] RINGS = {15, 20, 25};
	/** Shoot: ticks between skulls, and its end. */
	static final int SKULL_EVERY = 6, SHOOT_END = 40;
	/** Barrage: the ticks it shoots between, its end; its shots' speed (of the way to the foe), arrows' damage. */
	static final int BARRAGE_FROM = 9, BARRAGE_TO = 25, BARRAGE_END = 30;
	static final double SHOT_SPEED = 0.15, ARROW_DAMAGE = 6.0, SPECTRAL_DAMAGE = 8.0;
	static final float MOONLIGHT_DAMAGE = 12.0F;
	/** What a mixed barrage may throw. */
	static final List<EntityType<? extends Projectile>> ANY = List.of(EntityTypes.ARROW, EntityTypes.DRAGON_FIREBALL, EntityTypes.FIREBALL,
		EntityTypes.LLAMA_SPIT, EntityTypes.SMALL_FIREBALL, EntityTypes.SPECTRAL_ARROW, EntityTypes.WITHER_SKULL, EntityTypes.EGG,
		EntityTypes.EXPERIENCE_BOTTLE, EntityTypes.SNOWBALL, EntityTypes.TRIDENT, Souls.SHADOW_ORB, Souls.MOONLIGHT);

	private final ChaosMonarch boss;
	private int cooldown;
	private int status;
	/** Whether this barrage is mixed, and what a single-kind one throws. */
	private boolean mixed;
	private int kind;
	private BlockPos mark;

	ChaosMonarchGoal(ChaosMonarch boss) {
		this.boss = boss;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.boss.getTarget();
		return !this.boss.rising() && this.boss.isAlive() && target != null && target.isAlive() && this.boss.canAttack(target);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void stop() {
		if (this.boss.isAlive() && !this.boss.rising()) {
			this.boss.setMove(Move.IDLE);
		}
		this.boss.setAggressive(false);
		this.status = 0;
		this.mark = null;
	}

	private void rest(float scale) {
		this.status = 0;
		this.mark = null;
		this.boss.setMove(Move.IDLE);
		this.mixed = this.boss.getRandom().nextBoolean();
		this.kind = this.boss.getRandom().nextInt(5);
		int weak = Mth.floor(this.boss.getMaxHealth() / Math.max(1.0F, this.boss.getHealth())) * WEAKNESS_CUT;
		this.cooldown = Mth.floor(COOLDOWN * scale - weak) - this.boss.attackersCut();
	}

	private void pick(LivingEntity target) {
		Move[] moves = {Move.TELEPORT, Move.MELEE, Move.LIGHTNING, Move.SHOOT, Move.BARRAGE};
		Move move = moves[this.boss.getRandom().nextInt(moves.length)];
		if (move == Move.MELEE && this.boss.distanceToSqr(target) > MELEE_RANGE_SQ) {
			return;
		}
		this.boss.setMove(move);
	}

	@Override
	public void tick() {
		this.cooldown--;
		LivingEntity target = this.boss.getTarget();
		if (target == null || !(this.boss.level() instanceof ServerLevel level)) {
			return;
		}
		this.boss.setAggressive(true);
		this.boss.getLookControl().setLookAt(target.getX(), target.getEyeY(), target.getZ());
		if (this.cooldown >= 0) {
			return;
		}
		if (this.boss.move() == Move.IDLE) {
			this.pick(target);
		}
		switch (this.boss.move()) {
			case TELEPORT -> this.teleport(level);
			case MELEE -> this.melee(level, target);
			case LIGHTNING -> this.lightning(level);
			case SHOOT -> {
				this.status++;
				if (this.status % SKULL_EVERY == 0) {
					this.skull(level, target);
				}
				if (this.status >= SHOOT_END) {
					this.rest(1.0F);
				}
			}
			case BARRAGE -> {
				this.status++;
				if (this.status >= BARRAGE_FROM && this.status < BARRAGE_TO) {
					level.playSound(null, this.boss.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 2.0F, 1.0F);
					if (this.mixed) {
						this.anyShot(level, target);
					} else {
						this.oneKind(level, target);
					}
				}
				if (this.status >= BARRAGE_END) {
					this.rest(1.0F);
				}
			}
			default -> {
			}
		}
	}

	private void teleport(ServerLevel level) {
		this.status++;
		if (this.status % 2 == 0 && this.status < TELEPORT_SWIRL) {
			level.sendParticles(ParticleTypes.PORTAL, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 200, 0.3, 0.3, 0.3, 6.0);
		}
		if (this.status == TELEPORT_GO) {
			level.playSound(null, this.boss.getX(), this.boss.getY(), this.boss.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
			if (this.blinkAway(level)) {
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 300, 0.3, 0.3, 0.3, 1.0);
			} else {
				this.blast(level);
			}
		}
		if (this.status >= TELEPORT_END) {
			this.rest(0.5F);
		}
	}

	/** A blink to a random spot on solid, dry ground nearby. */
	private boolean blinkAway(ServerLevel level) {
		double x = this.boss.getX() + (this.boss.getRandom().nextDouble() - 0.5) * TELEPORT_REACH;
		double y = this.boss.getY() + (this.boss.getRandom().nextInt((int) TELEPORT_REACH) - 16);
		double z = this.boss.getZ() + (this.boss.getRandom().nextDouble() - 0.5) * TELEPORT_REACH;
		BlockPos.MutableBlockPos pos = BlockPos.containing(x, y, z).mutable();
		while (pos.getY() > level.getMinY() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
			pos.move(0, -1, 0);
		}
		BlockState ground = level.getBlockState(pos);
		if (ground.getCollisionShape(level, pos).isEmpty() || ground.getFluidState().is(FluidTags.WATER)) {
			return false;
		}
		double ox = this.boss.getX(), oy = this.boss.getY(), oz = this.boss.getZ();
		if (!this.boss.randomTeleport(x, y, z, true, state -> false)) {
			return false;
		}
		level.playSound(null, ox, oy, oz, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
		level.playSound(null, this.boss.getX(), this.boss.getY(), this.boss.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
		return true;
	}

	private void blast(ServerLevel level) {
		level.playSound(null, this.boss.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 5.0F, 1.0F);
		AABB box = new AABB(this.boss.blockPosition()).inflate(BLAST_REACH);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this.boss && e.isAlive())) {
			e.knockback(BLAST_PUSH, -(e.getX() - this.boss.getX()), -(e.getZ() - this.boss.getZ()), this.boss.damageSources().mobAttack(this.boss), 0.0F);
			e.hurtServer(level, this.boss.damageSources().mobAttack(this.boss), BLAST_DAMAGE);
		}
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 300, 1.0, 1.0, 1.0, 0.4);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 200, 1.0, 1.0, 1.0, 0.3);
	}

	private void melee(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status < MELEE_MARK) {
			this.mark = target.blockPosition();
		}
		if (this.mark != null) {
			this.boss.getLookControl().setLookAt(this.mark.getX(), this.mark.getY(), this.mark.getZ());
			switch (this.status) {
				case SWEEP_ONE, SWEEP_TWO -> {
					level.playSound(null, this.mark, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.0F, 1.0F);
					this.strike(level, 3.0, SWEEP_DAMAGE);
				}
				case THRUST -> {
					level.playSound(null, this.mark, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.0F, 1.0F);
					this.strike(level, 2.0, THRUST_DAMAGE);
				}
				case BONK -> {
					this.strike(level, 2.0, BONK_DAMAGE);
					level.playSound(null, this.mark, SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 1.0F, 1.0F);
					level.sendParticles(ParticleTypes.LARGE_SMOKE, this.mark.getX() + 0.5, this.mark.getY() + 0.5, this.mark.getZ() + 0.5, 60, 0.5, 0.5, 0.5, 0.1);
					level.sendParticles(ParticleTypes.REVERSE_PORTAL, this.mark.getX() + 0.5, this.mark.getY() + 0.5, this.mark.getZ() + 0.5, 60, 0.5, 0.5, 0.5, 0.3);
				}
				default -> {
				}
			}
		}
		if (this.status >= MELEE_END) {
			this.rest(1.0F);
		}
	}

	/** A blow on all round the marked spot. */
	private void strike(ServerLevel level, double reach, float damage) {
		for (Entity e : level.getEntities(this.boss, new AABB(this.mark).inflate(reach))) {
			if (e instanceof LivingEntity victim) {
				victim.hurtServer(level, this.boss.damageSources().mobAttack(this.boss), damage);
				victim.knockback(this.boss.getRandom().nextDouble(), this.boss.getX() - victim.getX(), this.boss.getZ() - victim.getZ(),
					this.boss.damageSources().mobAttack(this.boss), 0.0F);
			}
		}
	}

	private void lightning(ServerLevel level) {
		this.status++;
		if (this.status == LIGHTNING_CALL) {
			level.playSound(null, this.boss.getX(), this.boss.getY(), this.boss.getZ(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.HOSTILE, 1.0F, 1.5F);
		}
		for (int i = 0; i < RINGS.length; i++) {
			if (this.status == RINGS[i]) {
				this.ring(level, RING_STEP * (i + 1));
			}
		}
		if (this.status >= LIGHTNING_END) {
			this.rest(1.0F);
		}
	}

	private void ring(ServerLevel level, int radius) {
		for (int theta = 0; theta < 360; theta += BOLT_STEP) {
			double a = Math.toRadians(theta);
			BlockPos pos = BlockPos.containing(this.boss.getX() + radius * Math.cos(a), this.boss.getY(), this.boss.getZ() + radius * Math.sin(a));
			LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (bolt != null) {
				bolt.snapTo(pos.getX(), pos.getY(), pos.getZ());
				level.addFreshEntity(bolt);
			}
		}
	}

	/** The way to his foe, from his middle to its. */
	private Vec3 toward(LivingEntity target) {
		return new Vec3(target.getX() - this.boss.getX(), target.getY(0.5) - this.boss.getY(1.0), target.getZ() - this.boss.getZ());
	}

	private void skull(ServerLevel level, LivingEntity target) {
		ChaosSkull skull = new ChaosSkull(level, this.boss, this.toward(target).add(0.0, 1.0, 0.0));
		skull.setPos(this.boss.getX(), this.boss.getEyeY(), this.boss.getZ());
		level.addFreshEntity(skull);
		level.playSound(null, this.boss.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 1.0F, 1.0F);
	}

	/** A barrage of one kind, aimed. */
	private void oneKind(ServerLevel level, LivingEntity target) {
		Vec3 to = this.toward(target), shot = to.scale(SHOT_SPEED);
		switch (this.kind) {
			case 1 -> this.add(level, new ShulkerBullet(level, this.boss, target, this.boss.getMotionDirection().getAxis()), null);
			case 2 -> this.add(level, EntityTypes.EXPERIENCE_BOTTLE.create(level, EntitySpawnReason.MOB_SUMMONED), shot);
			case 3 -> {
				if (this.status % 2 == 0 && this.status > 18) {
					this.add(level, new LargeFireball(level, this.boss, to, this.boss.getRandom().nextInt(3) + 1), null);
				} else if (this.status < 16) {
					this.add(level, new SmallFireball(level, this.boss, to.normalize()), null);
				}
			}
			case 4 -> this.add(level, EntityTypes.SNOWBALL.create(level, EntitySpawnReason.MOB_SUMMONED), shot);
			default -> {
				AbstractArrow arrow = EntityTypes.SPECTRAL_ARROW.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (arrow != null) {
					arrow.setBaseDamage(SPECTRAL_DAMAGE);
					this.add(level, arrow, shot.add(0.0, 0.2, 0.0));
				}
			}
		}
	}

	/** One shot of any kind. */
	private void anyShot(ServerLevel level, LivingEntity target) {
		Vec3 to = this.toward(target), shot = to.add(0.0, 1.0, 0.0).scale(SHOT_SPEED);
		EntityType<? extends Projectile> type = ANY.get(this.boss.getRandom().nextInt(ANY.size()));
		if (type == EntityTypes.FIREBALL) {
			this.add(level, new LargeFireball(level, this.boss, to, this.boss.getRandom().nextInt(3) + 1), shot);
		} else if (type == Souls.MOONLIGHT) {
			Moonlight blade = new Moonlight(Souls.MOONLIGHT, level, this.boss, MOONLIGHT_DAMAGE, Moonlight.BIG_LIFE, Moonlight.BIG_BURST);
			blade.setPos(this.boss.getX(), this.boss.getEyeY(), this.boss.getZ());
			blade.shoot(shot, shot.length());
			level.addFreshEntity(blade);
		} else {
			Projectile p = type.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (p instanceof AbstractArrow arrow) {
				arrow.setBaseDamage(ARROW_DAMAGE);
			}
			this.add(level, p, shot);
		}
	}

	/** Sets a shot off from his eyes, his own, and (when given) at the given speed; arrows and tridents can't be picked up. */
	private void add(ServerLevel level, Projectile p, Vec3 motion) {
		if (p == null) {
			return;
		}
		p.setOwner(this.boss);
		p.setPos(this.boss.getX(), this.boss.getEyeY(), this.boss.getZ());
		if (motion != null) {
			p.setDeltaMovement(motion);
		}
		if (p instanceof AbstractArrow arrow) {
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		}
		level.addFreshEntity(p);
	}
}
