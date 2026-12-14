package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.NightProwler.Move;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Night Prowler fighting, as Soulslike Weaponry's {@code NightProwlerGoal} has her, move for move and tick for tick. She
 * rolls a move whenever she's rested and plays it out:
 * <ul>
 * <li>Trinity: a dive on her foe (handing the air to her twin), three blows and a burst; waves of night in her second
 * phase.</li>
 * <li>Reaping Slash: a lunge, scything all the way (first phase only).</li>
 * <li>Night's Embrace: she calls up eight Familiar Ghosts round her twin, or four Forlorn round her in her second phase.</li>
 * <li>Ripple Fang: rings of fangs (edges of night in her second phase) rippling out from her.</li>
 * <li>Blade's Reach: a line of edges of night at her foe, and a fan of skulls in her second phase.</li>
 * <li>Soul Reaper: a long chain of scythe blows, each harder than the last, with skulls, a slam and moonlight between.</li>
 * <li>Diminishing Light: fans of moonlight (and skulls in her second phase).</li>
 * <li>Darkness Rise: she strengthens and hastens herself, and rings of blackflame burst round her.</li>
 * <li>Engulf: a bank of blinding fog, a step behind her foe in her second phase, and a heavy blow.</li>
 * <li>Blackflame Snake: a snake of blackflame hunting her foe; in her second phase she leaps, crashes down and sends two
 * curving runs of blackflame round to meet them.</li>
 * <li>Deathbringer's Grasp: she drags all before her in, and in her second phase blinds them, slips away and throws skulls.</li>
 * <li>In her second phase, Eclipse (she rises and night skulls rain on all round her, the dead healing her) and Lunar
 * Displacement (a scream, a step behind her foe and a burst).</li>
 * </ul>
 * While empowered her blows hit harder, slow, and heal her by a slain foe's health. While her twin lives the two take turns
 * in the air (her twin keeps the turns), the one aloft hovering over their foe.
 */
class NightProwlerGoal extends Goal {
	/** How high she hovers over her foe (higher in Trinity), and how often she picks a new spot round them (ticks). */
	static final float FLY_Y = 6.0F, TRINITY_Y = 9.0F;
	static final int REPICK = 40;
	/** What empowerment and Strength add to her blows. */
	static final float EMPOWERED = 1.25F, STRENGTH = 1.25F;
	/** An edge of night's harm. */
	static final float EDGE_DAMAGE = 15.69F;
	private static final int[] SOUL_REAPER_ONE = {14, 29, 49, 72}, SOUL_REAPER_TWO = {17, 28, 50, 61, 74, 96, 109, 128};

	private final NightProwler boss;
	private final List<UUID> summons = new ArrayList<>();
	private final Set<Integer> mourned = new HashSet<>();
	private int attackCooldown, specialCooldown, status, length, repick, repath, flip;
	private float bonus;
	private boolean exploded;
	private @Nullable Vec3 offset;

	NightProwlerGoal(NightProwler boss) {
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
		this.exploded = false;
		this.bonus = 0.0F;
		this.flip = 0;
		this.repick = 0;
		this.mourned.clear();
		if (this.boss.phaseTwo()) {
			this.boss.setFlying(false);
		}
	}

	@Override
	public void tick() {
		if (this.boss.spawning() || this.boss.isDeadOrDying() || !(this.boss.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.boss.rising()) {
			this.boss.setMove(Move.IDLE);
			this.status = 0;
			return;
		}
		this.attackCooldown = Math.max(this.attackCooldown - 1, 0);
		this.specialCooldown = Math.max(this.specialCooldown - 1, 0);
		LivingEntity target = this.boss.getTarget();
		if (target == null) {
			return;
		}
		this.boss.setAggressive(true);
		if (this.boss.flying()) {
			if (this.boss.move() != Move.ECLIPSE) {
				this.hover(target);
			}
		} else if (this.boss.move() == Move.IDLE) {
			this.approach(target);
		}
		double dist = this.boss.distanceToSqr(target);
		if (this.attackCooldown <= 0 && this.boss.move() == Move.IDLE) {
			this.pick(level, target, dist);
		}
		switch (this.boss.move()) {
			case TRINITY -> this.trinity(level, target);
			case REAPING_SLASH -> this.reapingSlash(level, target);
			case NIGHTS_EMBRACE -> this.nightsEmbrace(level, target);
			case RIPPLE_FANG -> this.rippleFang(level, target);
			case BLADES_REACH -> this.bladesReach(level, target);
			case SOUL_REAPER -> this.soulReaper(level, target);
			case DIMINISHING_LIGHT -> this.diminishingLight(level, target);
			case DARKNESS_RISE -> this.darknessRise(level, target);
			case ECLIPSE -> this.eclipse(level, target);
			case ENGULF -> this.engulf(level, target);
			case BLACKFLAME_SNAKE -> this.blackflameSnake(level, target);
			case LUNAR_DISPLACEMENT -> this.lunarDisplacement(level, target);
			case DEATHBRINGERS_GRASP -> this.deathsGrasp(level, target);
			default -> {
			}
		}
	}

	/** Rolls one of her moves; it's taken only if it may be used from where she is now. */
	private void pick(ServerLevel level, LivingEntity target, double dist) {
		Move[] all = Move.values();
		Move move = all[this.boss.getRandom().nextInt(all.length)];
		boolean two = this.boss.phaseTwo(), flying = this.boss.flying(), melee = this.inMelee(target);
		boolean go = switch (move) {
			case TRINITY -> melee || flying;
			case REAPING_SLASH -> !two && dist < 300.0;
			case NIGHTS_EMBRACE -> two ? !this.summonsAlive(level) : this.specialCooldown <= 0;
			case RIPPLE_FANG, SOUL_REAPER -> melee;
			case DARKNESS_RISE -> melee && !flying;
			case BLADES_REACH -> dist < 200.0;
			case DIMINISHING_LIGHT, ENGULF, BLACKFLAME_SNAKE -> true;
			case ECLIPSE -> two && this.specialCooldown <= 0;
			case LUNAR_DISPLACEMENT -> two;
			case DEATHBRINGERS_GRASP -> dist < 81.0;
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
			case TRINITY -> two ? 90 : 110;
			case REAPING_SLASH, LUNAR_DISPLACEMENT -> 70;
			case NIGHTS_EMBRACE -> two ? 90 : 80;
			case RIPPLE_FANG -> two ? 45 : 30;
			case BLADES_REACH, DIMINISHING_LIGHT -> two ? 60 : 40;
			case SOUL_REAPER -> two ? 150 : 95;
			case DARKNESS_RISE -> two ? 70 : 40;
			case ECLIPSE -> 270;
			case ENGULF -> two ? 90 : 42;
			case BLACKFLAME_SNAKE -> two ? 140 : 60;
			case DEATHBRINGERS_GRASP -> two ? 60 : 35;
			default -> 0;
		};
	}

	/** Walks at her foe. */
	private void approach(LivingEntity target) {
		this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
		if (--this.repath <= 0) {
			this.repath = 10;
			this.boss.getNavigation().moveTo(target, 1.0);
		}
	}

	/** Hovers over her foe, drifting round them (straight over them in Trinity) and picking a new spot every so often. */
	private void hover(LivingEntity target) {
		this.boss.getNavigation().stop();
		this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
		boolean trinity = this.boss.move() == Move.TRINITY;
		Vec3 v = this.boss.getDeltaMovement().multiply(0.8, 0.6, 0.8);
		double dy = v.y;
		if (this.boss.getY() < target.getY() + (trinity ? TRINITY_Y : FLY_Y)) {
			dy = Math.max(0.0, dy);
			dy += 0.3 - dy * 0.6;
		}
		v = new Vec3(v.x, dy, v.z);
		if (this.offset == null || ++this.repick >= REPICK) {
			this.offset = new Vec3(this.side(3 + this.boss.getRandom().nextInt(8)), 0.0, this.side(3 + this.boss.getRandom().nextInt(8)));
			this.repick = 0;
		}
		Vec3 to = new Vec3(target.getX() - this.boss.getX() + (trinity ? 0.0 : this.offset.x), 0.0,
			target.getZ() - this.boss.getZ() + (trinity ? 0.0 : this.offset.z));
		if (to.horizontalDistanceSqr() > 9.0) {
			Vec3 n = to.normalize();
			v = v.add(n.x * 0.3 - v.x * 0.6, 0.0, n.z * 0.3 - v.z * 0.6);
		}
		this.boss.setDeltaMovement(v);
	}

	private int side(int n) {
		return this.boss.getRandom().nextBoolean() ? n : -n;
	}

	/** Once a move has run its length: back to idle, rested for `cooldown` (and her special moves for `special`). */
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
		this.bonus = 0.0F;
		this.flip = 0;
		if (this.boss.phaseTwo()) {
			this.boss.setFlying(false);
		}
	}

	private void hold() {
		this.boss.getNavigation().stop();
	}

	private void face(LivingEntity target) {
		this.boss.getLookControl().setLookAt(target, 60.0F, 60.0F);
	}

	private boolean inMelee(LivingEntity target) {
		float reach = this.boss.getBbWidth() * 2.0F;
		return this.boss.distanceToSqr(target) <= reach * reach + target.getBbWidth();
	}

	/** How hard a blow of `damage` lands: her growing chain of blows, empowerment and Strength. */
	private float modified(float damage) {
		float out = damage + this.bonus;
		if (this.boss.empowered()) {
			out *= EMPOWERED;
		}
		if (this.boss.hasEffect(MobEffects.STRENGTH)) {
			out *= STRENGTH;
		}
		return out;
	}

	/** Strikes one foe (never her twin or her summons); empowered, she slows them and drinks the life of the slain. */
	private boolean strike(ServerLevel level, LivingEntity e, float damage) {
		if (Twin.spared(this.boss, e) || this.boss.isAlliedTo(e)) {
			return false;
		}
		if (e.hurtServer(level, this.boss.damageSources().mobAttack(this.boss), this.modified(damage))) {
			if (this.boss.empowered()) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 0), this.boss);
				if (e.isDeadOrDying()) {
					this.boss.heal(e.getMaxHealth());
				}
			}
			return true;
		}
		return false;
	}

	/** Strikes all in `box`, throwing them away from her (or drawing them in). */
	private void aoe(ServerLevel level, AABB box, float damage, float knockback, boolean away, @Nullable MobEffectInstance effect) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this.boss && e.isAlive())) {
			if (this.strike(level, e, damage)) {
				if (knockback > 0.0F) {
					double dx = away ? this.boss.getX() - e.getX() : e.getX() - this.boss.getX();
					double dz = away ? this.boss.getZ() - e.getZ() : e.getZ() - this.boss.getZ();
					e.knockback(knockback, dx, dz, this.boss.damageSources().mobAttack(this.boss), 0.0F);
				}
				if (effect != null) {
					e.addEffect(new MobEffectInstance(effect), this.boss);
				}
			}
		}
	}

	private void sound(ServerLevel level, @Nullable BlockPos pos, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, pos == null ? this.boss.blockPosition() : pos, sound, SoundSource.HOSTILE, volume, pitch);
	}

	/** Swings her scythe (heard) every third tick from `from` to `to`, but not from `gapFrom` to `gapTo`. */
	private void swipes(ServerLevel level, int from, int to, int gapFrom, int gapTo) {
		if (this.status >= from && this.status <= to && (this.status < gapFrom || this.status > gapTo) && this.status % 3 == 0) {
			this.sound(level, null, Souls.SCYTHE_SWIPE, 1.0F, 1.0F);
		}
	}

	/** A point `blocks` ahead of her, the way she faces, at her feet. */
	private Vec3 ahead(double blocks) {
		Vec3 look = Vec3.directionFromRotation(0.0F, this.boss.getYRot());
		return this.boss.position().add(look.scale(blocks));
	}

	/** The way from her to her foe on the ground, as Spots measures yaw (degrees). */
	private float yawTo(Entity target) {
		return (float) Math.toDegrees(Math.atan2(target.getZ() - this.boss.getZ(), target.getX() - this.boss.getX()));
	}

	private void burstAt(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y + 0.5, at.z, 300, 1.5, 1.0, 1.5, 0.2);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, 200, 1.5, 1.0, 1.5, 0.1);
	}

	private void slamAt(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.2, at.z, 120, 1.5, 0.2, 1.5, 0.15);
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 80, 1.5, 0.2, 1.5, 0.15);
	}

	/** An X of soul fire before her, where her last great blow fell. */
	private void crossSlash(ServerLevel level) {
		Vec3 eye = this.boss.getEyePosition().add(0.0, -1.0, 0.0);
		Vec3 forward = Vec3.directionFromRotation(0.0F, this.boss.getYRot()), right = Vec3.directionFromRotation(0.0F, this.boss.getYRot() + 90.0F);
		for (int deg = -60; deg <= 60; deg += 4) {
			double a = Math.toRadians(deg);
			Vec3 arc = forward.scale(Math.cos(a) * 4.0).add(right.scale(Math.sin(a) * 4.0));
			double rise = Math.sin(a) * 2.0;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, eye.x + arc.x, eye.y + rise, eye.z + arc.z, 2, 0.05, 0.05, 0.05, 0.0);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, eye.x + arc.x, eye.y - rise, eye.z + arc.z, 2, 0.05, 0.05, 0.05, 0.0);
		}
	}

	private void sphereAt(ServerLevel level, Vec3 at, ParticleOptions a, ParticleOptions b) {
		level.sendParticles(a, at.x, at.y + 1.0, at.z, 500, 0.0, 0.0, 0.0, 0.5);
		level.sendParticles(b, at.x, at.y + 1.0, at.z, 500, 0.0, 0.0, 0.0, 0.4);
	}

	/** The way from her eye to her foe's. */
	private Vec3 aim(LivingEntity target) {
		return new Vec3(target.getX() - this.boss.getX(), target.getEyeY() - this.boss.getEyeY(), target.getZ() - this.boss.getZ());
	}

	/** A fan of `count` skulls that never slow, 5 degrees apart. */
	private void splitSkulls(ServerLevel level, LivingEntity target, int count, double speed) {
		Vec3 aim = this.aim(target);
		for (int i = 0; i < count; i++) {
			Vec3 dir = aim.yRot((float) Math.toRadians((i - (count - 1) / 2.0) * 5.0));
			NoDragSkull skull = new NoDragSkull(level, this.boss, dir, speed);
			skull.setPos(this.boss.getX(), this.boss.getEyeY(), this.boss.getZ());
			level.addFreshEntity(skull);
		}
		this.sound(level, null, SoundEvents.WITHER_SHOOT, 1.0F, 1.0F);
	}

	/** A fan of `count` great blades of moonlight, 8 degrees apart. */
	private void splitMoonlight(ServerLevel level, LivingEntity target, int count) {
		Vec3 aim = this.aim(target);
		for (int i = 0; i < count; i++) {
			Vec3 dir = aim.yRot((float) Math.toRadians((i - (count - 1) / 2.0) * 8.0));
			Moonlight blade = new Moonlight(Souls.MOONLIGHT, level, this.boss, this.modified(20.0F), 30, 150);
			blade.setPos(this.boss.getX(), this.boss.getEyeY(), this.boss.getZ());
			blade.shoot(dir, 1.75);
			level.addFreshEntity(blade);
		}
		this.sound(level, null, Souls.MOONLIGHT_BIG, 1.0F, 1.0F);
	}

	/** Skulls, then moonlight, turn about. */
	private void splitBoth(ServerLevel level, LivingEntity target, int count) {
		if (this.flip++ % 2 == 0) {
			this.splitSkulls(level, target, count, 1.75);
		} else {
			this.splitMoonlight(level, target, count);
		}
	}

	private void edge(ServerLevel level, Vec3 pos, int warmup) {
		NightsEdge edge = NightsEdge.of(level, this.boss, this.modified(EDGE_DAMAGE), warmup);
		edge.snapTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		level.addFreshEntity(edge);
	}

	private void blackflame(ServerLevel level, Vec3 pos, float radius, float damage, int warmup) {
		BlackflameExplosion blast = BlackflameExplosion.of(level, this.boss, this.modified(damage), radius, warmup);
		blast.snapTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		level.addFreshEntity(blast);
	}

	private void spiral(ServerLevel level, Vec3 at) {
		DeathSpiral spiral = new DeathSpiral(Souls.DEATH_SPIRAL, level);
		spiral.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		level.addFreshEntity(spiral);
	}

	/** Her twin, as one who can take to the air, while it lives. */
	private Twin.@Nullable Flier twin(ServerLevel level) {
		return this.boss.partner(level) instanceof Twin.Flier flier ? flier : null;
	}

	/** Trinity: up over her foe (in her second phase), down, and three blows that end in a burst. */
	private void trinity(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.face(target);
		if (two) {
			this.swipes(level, 16, 60, 38, 43);
		} else {
			this.swipes(level, 26, 68, 45, 51);
		}
		if (two && this.status == 5) {
			this.sound(level, null, SoundEvents.WITHER_SHOOT, 1.0F, 1.0F);
			this.boss.setFlying(true);
			this.boss.push(0.0, 0.75, 0.0);
		}
		if (this.status == (two ? 61 : 75) && this.boss.flying()) {
			Twin.Flier twin = this.twin(level);
			this.boss.setFlying(false);
			if (twin != null) {
				twin.setFlying(true);
				if (twin instanceof DayStalker stalker) {
					stalker.flightTimer = DayStalkerGoal.SWITCH;
				}
			}
			this.boss.setDeltaMovement(0.0, -2.0, 0.0);
		}
		boolean window = two ? this.status >= 65 && this.status <= 76 : this.status >= 77 && this.status <= 95;
		if (window && !this.exploded && this.boss.onGround()) {
			this.exploded = true;
			Vec3 at = this.ahead(4.0);
			this.aoe(level, new AABB(BlockPos.containing(at)).inflate(3.0), 40.0F, 3.0F, true, null);
			this.burstAt(level, at);
			this.sound(level, BlockPos.containing(at), Souls.TRINITY, 1.0F, 1.0F);
			if (two) {
				for (int deg = 0; deg < 360; deg += 15) {
					Vec3 dir = Vec3.directionFromRotation(0.0F, deg);
					NightWave wave = new NightWave(Souls.NIGHT_WAVE, level);
					wave.setup(this.boss, this.modified(20.0F), dir.scale(1.5));
					wave.snapTo(this.boss.getX() + dir.x, this.boss.getY(), this.boss.getZ() + dir.z, deg, 0.0F);
					level.addFreshEntity(wave);
				}
			}
		}
		this.endIfDone(two ? 40 : 60, 0);
	}

	/** Reaping Slash: a lunge at her foe, scything all the way. */
	private void reapingSlash(ServerLevel level, LivingEntity target) {
		this.status++;
		this.face(target);
		if (this.status >= 26 && this.status <= 40) {
			this.boss.setDeltaMovement(target.position().subtract(this.boss.position()).scale(0.1));
			if (this.status % 2 == 0) {
				this.sound(level, null, Souls.SCYTHE_SWIPE, 1.0F, 1.0F);
				this.aoe(level, this.boss.getBoundingBox().inflate(2.0), 25.0F, 0.0F, true, null);
			}
		}
		this.endIfDone(5, 0);
	}

	/** Whether any she called up still lives. */
	private boolean summonsAlive(ServerLevel level) {
		this.summons.removeIf(id -> !(level.getEntity(id) instanceof LivingEntity e) || !e.isAlive());
		return !this.summons.isEmpty();
	}

	/** Night's Embrace: she calls up ghosts round her twin (or Forlorn round her, in her second phase). */
	private void nightsEmbrace(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.hold();
		this.face(target);
		if (two) {
			this.swipes(level, 18, 46, 0, -1);
		} else {
			this.swipes(level, 13, 56, 0, -1);
		}
		if (this.status == (two ? 75 : 61)) {
			LivingEntity twin = this.boss.partner(level);
			Vec3 start = !two && twin != null && !(twin instanceof Twin.Flier f && f.flying()) ? twin.position() : this.boss.position();
			int count = two ? 4 : 8;
			EntityType<? extends Mob> type = two ? Souls.FORLORN : Souls.SOUL_REAPER_GHOST;
			for (int i = 0; i < count; i++) {
				double a = Math.PI * 2.0 * i / count;
				Vec3 at = this.open(level, start.add(Math.cos(a) * 5.0, -3.0, Math.sin(a) * 5.0)).add(0.0, 0.1, 0.0);
				Mob summon = type.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (summon == null) {
					continue;
				}
				summon.snapTo(at.x, at.y, at.z, this.boss.getYRot(), 0.0F);
				summon.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.MOB_SUMMONED, null);
				summon.setTarget(target);
				level.addFreshEntity(summon);
				this.summons.add(summon.getUUID());
				this.spiral(level, at);
				this.sound(level, BlockPos.containing(at), Souls.NIGHTFALL_SPAWN, 1.0F, 0.7F);
			}
			this.sound(level, null, Souls.SCYTHE_SWIPE, 1.0F, 0.75F);
		}
		this.endIfDone(two ? 10 : 60, two ? 120 : 200);
	}

	/** The first spot at or over `start` that nothing blocks (a few blocks up at most). */
	private Vec3 open(Level level, Vec3 start) {
		Vec3 pos = start;
		for (int i = 0; i < 8 && !level.getBlockState(BlockPos.containing(pos)).getCollisionShape(level, BlockPos.containing(pos)).isEmpty(); i++) {
			pos = pos.add(0.0, 1.0, 0.0);
		}
		return new Vec3(pos.x, Math.floor(pos.y), pos.z);
	}

	/** Ripple Fang: rings of fangs (edges of night, in her second phase) rippling out from her. */
	private void rippleFang(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.hold();
		this.face(target);
		if (this.status == 1) {
			this.sound(level, null, Souls.NIGHT_SKULL_DIE, 1.0F, 0.75F);
		}
		if (this.status == (two ? 29 : 18)) {
			double maxY = Math.abs(target.getY() - this.boss.getY()) + 2.0;
			Spots.circle(level, target.getYRot(), this.boss.position(), maxY, 5, 1.5F, 1.75F, (pos, warmup, yaw) -> {
				if (two) {
					this.edge(level, pos, warmup);
				} else {
					level.addFreshEntity(new EvokerFangs(level, pos.x, pos.y, pos.z, yaw * Mth.DEG_TO_RAD, warmup, this.boss));
				}
			});
		}
		this.endIfDone(5, 0);
	}

	/** Blade's Reach: a line of edges of night at her foe (and a fan of skulls after, in her second phase). */
	private void bladesReach(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.hold();
		this.face(target);
		if (this.status == (two ? 16 : 23)) {
			Spots.line(level, this.yawTo(target), this.boss.position(), 10.0, 20, 1.25F, (pos, warmup, yaw) -> this.edge(level, pos, warmup));
			this.sound(level, null, Souls.SCYTHE_SWIPE, 1.0F, 0.7F);
		}
		if (two && this.status == 43) {
			this.splitSkulls(level, target, 5, 1.75);
		}
		this.endIfDone(two ? 1 : 40, 0);
	}

	/** Soul Reaper: blow after blow, each harder than the last, with skulls, a slam and moonlight between. */
	private void soulReaper(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.face(target);
		int[] frames = two ? SOUL_REAPER_TWO : SOUL_REAPER_ONE;
		for (int frame : frames) {
			if (this.status != frame) {
				continue;
			}
			boolean round = two ? frame == 50 || frame == 96 : frame == 49 || frame == 72;
			AABB box = round ? this.boss.getBoundingBox().inflate(2.0) : new AABB(BlockPos.containing(this.ahead(4.0))).inflate(frame == 128 ? 3.0 : 2.0);
			this.sound(level, null, Souls.SCYTHE_SWIPE, 1.0F, 1.0F);
			this.aoe(level, box, 20.0F, 0.4F, true, null);
			this.bonus += two ? 3.0F : 5.0F;
			this.boss.setDeltaMovement(target.position().subtract(this.boss.position()).scale(0.1));
		}
		if (two) {
			if (this.status == 61) {
				this.splitSkulls(level, target, 3, 1.5);
			} else if (this.status == 74) {
				this.slamAt(level, this.ahead(4.0));
				this.sound(level, null, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 1.0F, 1.0F);
			} else if (this.status == 109) {
				this.splitMoonlight(level, target, 3);
			} else if (this.status == 128) {
				this.crossSlash(level);
			}
		}
		this.endIfDone(two ? 5 : 40, 0);
	}

	/** Diminishing Light: fans of moonlight (with skulls between, in her second phase). */
	private void diminishingLight(ServerLevel level, LivingEntity target) {
		this.status++;
		this.face(target);
		this.hold();
		if (this.boss.phaseTwo()) {
			if (this.status == 20 || this.status == 30 || this.status == 40) {
				this.splitBoth(level, target, 5);
			}
		} else if (this.status == 25) {
			this.splitMoonlight(level, target, 5);
		}
		this.endIfDone(this.boss.flying() ? 40 : 5, 0);
	}

	/** Darkness Rise: she strengthens and hastens herself, and rings of blackflame burst round her. */
	private void darknessRise(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		this.face(target);
		if (this.status == 24) {
			this.sound(level, null, Souls.DARKNESS_RISE, 1.0F, 1.0F);
			this.boss.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 300, 0));
			this.boss.addEffect(new MobEffectInstance(MobEffects.SPEED, 300, 1));
			double maxY = Math.abs(target.getY() - this.boss.getY()) + 2.0;
			Spots.circle(level, this.boss.getYRot(), this.boss.position(), maxY, this.boss.phaseTwo() ? 10 : 4, 1.5F, 1.75F, (pos, warmup, yaw) -> {
				this.blackflame(level, pos, 2.0F, 30.0F, warmup + 15);
				level.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y + 0.2, pos.z, 4, 0.2, 0.1, 0.2, 0.01);
			});
		}
		this.endIfDone(10, 0);
	}

	/** Eclipse: she rises, night falls round her, and skulls rain on all near; the dead heal her. */
	private void eclipse(ServerLevel level, LivingEntity target) {
		this.status++;
		this.face(target);
		if (this.status == 1) {
			this.sound(level, null, Souls.PARTNER_DIES, 0.8F, 0.8F);
			this.sound(level, target.blockPosition(), Souls.PARTNER_DIES, 0.8F, 0.8F);
			this.boss.setFlying(true);
			this.boss.push(0.0, 0.5, 0.0);
			this.mourned.clear();
		}
		if (this.status >= 40 && this.status <= 190 && this.status % 8 == 0) {
			for (int deg = 0; deg < 360; deg += 6) {
				double a = Math.toRadians(deg);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, this.boss.getX() + Math.cos(a) * 16.0, this.boss.getY() + 8.0, this.boss.getZ() + Math.sin(a) * 16.0,
					2, 0.3, 0.3, 0.3, 0.0);
			}
		}
		if (this.status >= 50 && this.status <= 220 && this.status % 6 == 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.boss.getBoundingBox().inflate(35.0), e -> e != this.boss)) {
				if (Twin.spared(this.boss, e) || this.boss.isAlliedTo(e)) {
					continue;
				}
				if (e.isDeadOrDying()) {
					if (this.mourned.add(e.getId())) {
						this.boss.heal(3.0F);
						this.spiral(level, e.position());
					}
					continue;
				}
				Vec3 from = new Vec3(this.boss.getX() + (this.boss.getRandom().nextDouble() - 0.5) * 20.0, this.boss.getY() + 8.0,
					this.boss.getZ() + (this.boss.getRandom().nextDouble() - 0.5) * 20.0);
				NightSkull skull = NightSkull.of(level, this.boss);
				skull.setPos(from.x, from.y, from.z);
				skull.shoot(e.getEyePosition().subtract(from), 1.75);
				level.addFreshEntity(skull);
			}
		}
		if (this.status >= 240) {
			this.boss.setFlying(false);
		}
		this.endIfDone(20, 300);
	}

	/** Engulf: a bank of blinding fog at her foe, then a heavy blow (from behind them, in her second phase). */
	private void engulf(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.face(target);
		if (this.status == (two ? 19 : 21)) {
			Fog fog = new Fog(Souls.FOG, level);
			fog.setup(this.boss, 0.0F, target.position().subtract(this.boss.position()).normalize());
			fog.snapTo(this.boss.getX(), this.boss.getY(), this.boss.getZ(), this.boss.getYRot(), 0.0F);
			level.addFreshEntity(fog);
			this.sound(level, null, SoundEvents.WITHER_SHOOT, 1.0F, 1.0F);
		}
		if (two && this.status == 45) {
			Vec3 behind = target.position().subtract(Vec3.directionFromRotation(0.0F, target.getYRot()).scale(3.0));
			this.boss.slipTo(behind.x, target.getY(), behind.z);
		}
		if (this.status == 54) {
			Vec3 at = this.ahead(4.0);
			this.aoe(level, new AABB(BlockPos.containing(at)).inflate(2.0), 30.0F, 1.5F, true, null);
			this.slamAt(level, at);
			this.sound(level, null, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 1.0F, 1.0F);
		}
		this.endIfDone(two ? 10 : 50, 0);
	}

	/** Blackflame Snake: a snake hunting her foe; in her second phase a leap, a crash and two runs of blackflame closing in. */
	private void blackflameSnake(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.hold();
		this.face(target);
		if (!two && this.status == 31) {
			this.sound(level, null, Souls.NIGHT_SKULL_DIE, 1.0F, 0.75F);
			LivingEntity twin = this.boss.partner(level);
			LivingEntity from = this.boss.flying() && twin != null ? twin : this.boss;
			this.snake(level, target, from);
		}
		if (two) {
			if (this.status <= 1) {
				this.sound(level, null, Souls.NIGHT_SKULL_DIE, 1.0F, 0.75F);
				this.boss.setFlying(true);
				this.boss.push(0.0, 0.5, 0.0);
			}
			if (this.status == 84 || this.status == 85) {
				this.boss.setFlying(false);
				this.boss.setDeltaMovement(0.0, -2.0, 0.0);
			}
			if (!this.exploded && this.boss.onGround() && this.status >= 88 && this.status <= 110) {
				this.exploded = true;
				this.slamAt(level, this.boss.position());
				this.aoe(level, this.boss.getBoundingBox().inflate(2.0), 35.0F, 2.0F, true, null);
				for (List<Vec3> side : curved(this.boss.getYRot(), 10.0F, this.boss.position(), target.position())) {
					for (int i = 0; i < side.size(); i++) {
						this.blackflame(level, side.get(i), 2.0F, 35.0F, i);
					}
				}
				this.snake(level, target, this.boss);
			}
		}
		this.endIfDone(this.boss.flying() ? 60 : two ? 5 : 30, 0);
	}

	private void snake(ServerLevel level, LivingEntity target, LivingEntity from) {
		BlackflameSnake snake = new BlackflameSnake(Souls.BLACKFLAME_SNAKE, level);
		snake.setup(from, this.modified(30.0F), target.position().subtract(from.position()).scale(0.2));
		snake.hunt(target);
		snake.snapTo(from.getX(), from.getY(), from.getZ(), 0.0F, 0.0F);
		level.addFreshEntity(snake);
	}

	/**
	 * Two runs of blackflame for her pincer (Soulslike Weaponry's {@code BlackflameSnakeUtil}): each curves out round one side of
	 * a circle `radius` across that starts at her and lies before her, then runs straight in at `end`, a point a block.
	 */
	static List<List<Vec3>> curved(float facing, float radius, Vec3 start, Vec3 end) {
		List<List<Vec3>> sides = new ArrayList<>();
		sides.add(side(true, facing, radius, start, end));
		sides.add(side(false, facing, radius, start, end));
		return sides;
	}

	private static List<Vec3> side(boolean left, float facing, float radius, Vec3 start, Vec3 end) {
		List<Vec3> out = new ArrayList<>();
		float yaw = facing + 90.0F;
		double ra = Math.toRadians(yaw);
		Vec3 centre = start.add(Math.cos(ra) * radius, 0.0, Math.sin(ra) * radius);
		Vec3 last = null;
		for (int i = 180; left ? i < 270 : i > 90; i += left ? 1 : -1) {
			if (i % 8 != 0) {
				continue;
			}
			double rad = Math.toRadians(yaw + i);
			Vec3 pos = centre.add(radius * Math.cos(rad), 0.0, radius * Math.sin(rad));
			if (i == (left ? 264 : 96)) {
				last = pos;
			}
			out.add(pos);
		}
		if (last != null) {
			Vec3 between = end.subtract(last);
			int len = Mth.floor(between.length());
			for (int j = 0; j < len; j++) {
				last = last.add(between.scale(1.0 / len));
				out.add(last);
			}
		}
		return out;
	}

	/** Lunar Displacement: a scream at her foe, a step behind them, and a burst. */
	private void lunarDisplacement(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		this.face(target);
		if (this.status == 1) {
			this.sound(level, target.blockPosition(), Souls.NIGHT_PROWLER_SCREAM, 1.0F, 1.0F);
		}
		if (this.status == 35) {
			Vec3 behind = target.position().subtract(Vec3.directionFromRotation(0.0F, target.getYRot()).scale(2.0));
			this.boss.slipTo(behind.x, target.getY(), behind.z);
			this.boss.getLookControl().setLookAt(target, 180.0F, 180.0F);
		}
		if (this.status == 42) {
			this.aoe(level, this.boss.getBoundingBox().inflate(3.0), 35.0F, 2.0F, true, null);
			this.sphereAt(level, this.boss.position(), ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.LARGE_SMOKE);
			this.sound(level, null, SoundEvents.GENERIC_EXPLODE.value(), 1.0F, 1.0F);
			this.sound(level, null, SoundEvents.GENERIC_EXPLODE.value(), 1.0F, 0.7F);
		}
		this.endIfDone(10, 0);
	}

	/** Deathbringer's Grasp: she drags in all before her (blinding them, slipping away and throwing skulls, in her second phase). */
	private void deathsGrasp(ServerLevel level, LivingEntity target) {
		this.status++;
		boolean two = this.boss.phaseTwo();
		this.hold();
		this.face(target);
		if (this.status == (two ? 18 : 23)) {
			Vec3 at = this.ahead(5.5);
			AABB box = new AABB(at.x, target.getY(), at.z, at.x, target.getY(), at.z).inflate(3.0);
			this.aoe(level, box, 10.0F, 1.0F, false, two ? new MobEffectInstance(MobEffects.BLINDNESS, 60, 0) : null);
			this.sound(level, null, Souls.SCYTHE_SWIPE, 1.0F, 0.75F);
			if (two) {
				this.boss.teleportNear(this.boss.getX(), this.boss.getY(), this.boss.getZ(), NightProwler.SLIP_REACH, -4.0, 11.0);
			}
		}
		if (two && this.status == 43) {
			this.splitSkulls(level, target, 3, 1.75);
		}
		this.endIfDone(two ? 1 : 10, 0);
	}
}
