package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.FallenIcon.Move;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Fallen Icon fighting: picks his moves and plays them out, as Soulslike Weaponry's {@code MoonknightGoal} does. Every
 * quarter second while he's rested he rolls a move of his phase and makes it if his foe is in its reach (the moves that call
 * on the old moon need a longer rest, the special one). With the mace: Mace of Spades sweeps where his foe stood and crushes
 * where they stand; Obliterate brings it down on them; Rupture breaks the ground under everyone twelve blocks round; his
 * summons raises Remnants in netherite. With the greatsword: Sword of Light (four waves of moonlight, a smash, and a line of
 * moonlight pillars), Moonfall (a smash and seven lines of pillars), Moonveil (a leap and two blasts), Thrust (a stab that
 * weakens, a smash, a swipe and a flash), the Core Beam (a beam from his heart that blasts where his foe stood and climbs),
 * a spiral of pillars round him, and a heavy swing that sends one wide wave. Blinding Light (in his second phase with a ring
 * of moonlight blades) and Unbreakable (slowing, weakening and sickening all round him; in his second phase throwing back the
 * shots he swallowed) come in both. Whoever dies undead under his smashes rises a Remnant.
 */
class FallenIconGoal extends Goal {
	/** His rest between moves in each phase, and before a special move (ticks); each foe on him cuts them. */
	static final int REST_ONE = 30, REST_TWO = 0, SPECIAL_REST = 50;
	/** How often he rolls a move while rested (ticks), and how long past his rest some moves wait on reach before giving up. */
	static final int ROLL_EVERY = 5, GIVE_UP = 10;
	/** How often he looks for a new path to his foe (ticks). */
	static final int REPATH = 10;
	/** Squared reaches of his moves. */
	static final double BLIND_ONE_SQ = 30.0, MACE_SQ = 50.0, OBLITERATE_SQ = 75.0, BLIND_TWO_SQ = 50.0, BEAM_SQ = 750.0, MOONFALL_SQ = 120.0,
		SWORD_SQ = 300.0, THRUST_SQ = 128.0, SWORD_CLOSE_SQ = 65.0;
	/** The chance he stands Unbreakable when he rolls it in his first phase. */
	static final double UNBREAKABLE_ONE = 0.1;
	/** His summons: 3 to 5 Remnants round him (blocks across, down and up, tries each). */
	static final int REMNANTS_MIN = 3, REMNANTS_MAX = 5, SUMMON_RADIUS = 10, SUMMON_DOWN = 8, SUMMON_UP = 5, SUMMON_TRIES = 10;
	/** How far round him Rupture and his spiral reach, Unbreakable reaches, and his Moonveil blasts reach (blocks). */
	static final double RUPTURE_REACH = 12.0, UNBREAKABLE_REACH = 20.0, MOONVEIL_REACH = 6.0;
	/** A line of moonlight pillars: how many, how far apart, how far up and down it finds ground (blocks). */
	static final int LINE = 14;
	static final float LINE_SPACING = 1.75F;
	static final double LINE_SLOPE = 10.0;
	/** A moonlight pillar's damage, width and lift. */
	static final float PILLAR_DAMAGE = 30.0F, PILLAR_RADIUS = 3.5F, PILLAR_LIFT = 1.0F, PILLAR_SPARKS = 1.5F;
	/** A wave's speed (blocks a tick) and flight (ticks); the heavy swing's wave's width. */
	static final double WAVE_SPEED = 1.5;
	static final int WAVE_LIFE = 40;
	static final float HEAVY_WIDTH = 8.0F;
	/** How fast the Core Beam climbs (blocks a tick) and its blasts' power. */
	static final float BEAM_CLIMB = 0.35F, BEAM_BLAST = 4.0F;

	private final FallenIcon boss;
	private int attackCooldown, specialCooldown, status, unseen, repath;
	private Vec3 at;
	private float yaw, beamHeight;
	private int roll = -45;
	private double height;

	FallenIconGoal(FallenIcon boss) {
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
		this.reset();
		this.boss.setAggressive(false);
		this.boss.getNavigation().stop();
		if (this.boss.move().phase != 0 || this.boss.move() == Move.BLINDING_LIGHT || this.boss.move() == Move.UNBREAKABLE) {
			this.boss.setMove(Move.IDLE);
		}
	}

	/** Forgets the move in hand and every rest. */
	private void reset() {
		this.attackCooldown = 0;
		this.specialCooldown = 0;
		this.status = 0;
		this.beamHeight = 0.0F;
		this.roll = -45;
		this.at = null;
		this.yaw = 0.0F;
		this.boss.setCharged(false);
		this.boss.setBeam(false, BlockPos.ZERO, 0.0F);
	}

	private int cooldown(float base, float scale) {
		return (int) Math.floor(base * scale) - this.boss.attackersCut() * 2;
	}

	/** Ends a move: back to idle, rested by `scale` of his rest (and of his special rest, after a special move). */
	private void end(float scale, boolean special, float specialScale) {
		this.boss.setMove(Move.IDLE);
		this.boss.setCharged(false);
		this.status = 0;
		this.at = null;
		this.yaw = 0.0F;
		this.attackCooldown = this.cooldown(this.boss.phaseTwo() ? REST_TWO : REST_ONE, scale);
		if (special) {
			this.specialCooldown = this.cooldown(SPECIAL_REST, specialScale);
		}
	}

	private void hold() {
		this.boss.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 20, false, false));
	}

	private void face(Vec3 pos) {
		this.boss.getLookControl().setLookAt(pos.x, pos.y, pos.z);
	}

	private static void burst(ServerLevel level, ParticleOptions a, ParticleOptions b, double x, double y, double z, int count, double spread) {
		level.sendParticles(a, x, y, z, count, spread, spread / 2, spread, 0.1);
		level.sendParticles(b, x, y, z, count / 2, spread, spread / 2, spread, 0.1);
	}

	private Iterable<LivingEntity> near(ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this.boss && e.isAlive() && !(e instanceof Remnant));
	}

	private boolean strike(ServerLevel level, LivingEntity e, float damage) {
		return e.hurtServer(level, this.boss.damageSources().mobAttack(this.boss), damage);
	}

	private void away(LivingEntity e, double strength) {
		e.knockback(strength, this.boss.getX() - e.getX(), this.boss.getZ() - e.getZ(), this.boss.damageSources().mobAttack(this.boss), 0.0F);
	}

	private static void lift(LivingEntity e, double up) {
		e.push(0.0, up, 0.0);
		e.needsSync = true;
		e.syncVelocity = true;
	}

	private void sound(ServerLevel level, BlockPos pos, SoundEvent sound, float pitch) {
		level.playSound(null, pos, sound, SoundSource.HOSTILE, 1.0F, pitch);
	}

	@Override
	public void tick() {
		if (!(this.boss.level() instanceof ServerLevel level)) {
			return;
		}
		this.attackCooldown--;
		this.specialCooldown--;
		if (this.boss.transforming()) {
			this.reset();
			return;
		}
		LivingEntity target = this.boss.getTarget();
		if (target == null || this.boss.isDeadOrDying() || this.boss.rising()) {
			return;
		}
		this.boss.setAggressive(true);
		this.boss.getLookControl().setLookAt(target.getX(), target.getEyeY(), target.getZ());
		this.unseen = this.boss.getSensing().hasLineOfSight(target) ? 0 : this.unseen + 1;
		if (this.boss.move() == Move.IDLE && this.attackCooldown < 0 && this.attackCooldown % ROLL_EVERY == 0) {
			this.pick(target);
		}
		switch (this.boss.move()) {
			case BLINDING_LIGHT -> this.blindingLight(level);
			case UNBREAKABLE -> this.unbreakable(level, target);
			case MACE_OF_SPADES -> this.maceOfSpades(level, target);
			case OBLITERATE -> this.obliterate(level, target, 13, 3, 28, 50.0F, Souls.NIGHTFALL_BONK, false);
			case SUMMON -> this.summon(level, target);
			case RUPTURE -> this.rupture(level);
			case SWORD_OF_LIGHT -> this.swordOfLight(level, target);
			case MOONFALL -> this.moonfall(level, target);
			case MOONVEIL -> this.moonveil(level, target);
			case THRUST -> this.thrust(level, target);
			case CORE_BEAM -> this.coreBeam(level, target);
			case SPIRAL -> this.spiral(level);
			case HEAVY_SWING -> this.heavySwing(level, target);
			default -> this.approach(target);
		}
	}

	/** Rolls a move of his phase and makes it if his foe is in its reach and it's rested. */
	private void pick(LivingEntity target) {
		double dist = this.boss.distanceToSqr(target);
		Move[] moves = this.boss.phaseTwo()
			? new Move[] {Move.SWORD_OF_LIGHT, Move.MOONFALL, Move.MOONVEIL, Move.THRUST, Move.BLINDING_LIGHT, Move.CORE_BEAM, Move.SPIRAL,
				Move.HEAVY_SWING, Move.UNBREAKABLE}
			: new Move[] {Move.MACE_OF_SPADES, Move.OBLITERATE, Move.SUMMON, Move.RUPTURE, Move.BLINDING_LIGHT, Move.UNBREAKABLE};
		Move move = moves[this.boss.getRandom().nextInt(moves.length)];
		boolean special = this.specialCooldown < 0;
		Move go = switch (move) {
			case BLINDING_LIGHT -> dist < (this.boss.phaseTwo() ? BLIND_TWO_SQ : BLIND_ONE_SQ) ? move : null;
			case MACE_OF_SPADES -> dist < MACE_SQ ? move : null;
			case OBLITERATE -> dist < OBLITERATE_SQ ? move : null;
			case RUPTURE, SUMMON -> special ? move : null;
			case UNBREAKABLE -> (this.boss.phaseTwo() ? this.boss.hasSwallowed() : this.boss.getRandom().nextDouble() < UNBREAKABLE_ONE) ? move : null;
			case CORE_BEAM, MOONVEIL -> special && dist < BEAM_SQ ? move : null;
			case MOONFALL, SPIRAL -> dist < MOONFALL_SQ ? move : null;
			// (out of reach a while, he closes with the Sword of Light, which strides halfway to a far foe)
			case SWORD_OF_LIGHT, HEAVY_SWING -> dist < SWORD_SQ ? move : this.attackCooldown < -GIVE_UP ? Move.SWORD_OF_LIGHT : null;
			case THRUST -> dist < THRUST_SQ ? move : null;
			default -> null;
		};
		if (go != null) {
			this.status = 0;
			this.at = null;
			this.yaw = 0.0F;
			this.boss.getNavigation().stop();
			this.boss.setMove(go);
		}
	}

	/** Walks at his foe while he can see them. */
	private void approach(LivingEntity target) {
		if (this.unseen < 5 && --this.repath <= 0) {
			this.repath = REPATH;
			this.boss.getNavigation().moveTo(target, 1.0);
		}
	}

	/** Unbreakable: a ring of iron that slows, weakens and sickens everyone round him; in his second phase his swallowed shots come back. */
	private void unbreakable(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		if (this.status == 19) {
			this.sound(level, this.boss.blockPosition(), Souls.KNIGHT_SHIELD, 1.0F);
			for (LivingEntity e : this.near(level, this.boss.getBoundingBox().inflate(UNBREAKABLE_REACH))) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 300, 1), this.boss);
				e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300, 0), this.boss);
				e.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 150, 0), this.boss);
			}
			if (this.boss.phaseTwo() && this.boss.hasSwallowed()) {
				AbsorbedShots orb = AbsorbedShots.of(level, this.boss, target);
				level.addFreshEntity(orb);
				this.sound(level, orb.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CURE, 1.0F);
			}
		}
		if (this.status >= 37) {
			this.end(1.0F, false, 1.0F);
		}
	}

	/** Heavy Swing: one great sweep that sends a wave of moonlight eight blocks wide. */
	private void heavySwing(ServerLevel level, LivingEntity target) {
		this.status++;
		this.face(target.position());
		this.hold();
		if (this.status == 15) {
			this.boss.setCharged(true);
		}
		if (this.status == 22) {
			this.sound(level, this.boss.blockPosition(), Souls.MOONVEIL_HORIZONTAL, 0.75F);
			Vec3 to = new Vec3(target.getX() - this.boss.getX(), target.getEyeY() - this.boss.getY(0.5), target.getZ() - this.boss.getZ());
			level.addFreshEntity(Moonveil.of(level, this.boss, to, WAVE_SPEED, 40.0F, WAVE_LIFE).width(HEAVY_WIDTH).sparks(15, 40));
		}
		if (this.status >= 35) {
			this.end(1.0F, false, 1.0F);
		}
	}

	/** The Core Beam: a beam from his heart onto where his foe stood that blasts the ground there, climbing as it burns. */
	private void coreBeam(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status == 1) {
			this.sound(level, this.boss.blockPosition(), SoundEvents.GUARDIAN_ATTACK, 1.0F);
		}
		if (this.status < 20) {
			this.at = target.position();
		}
		if (this.at != null) {
			Vec3 aim = this.at.add(0.0, this.beamHeight, 0.0);
			this.face(aim);
			this.hold();
			if (this.status >= 21 && this.status <= 47) {
				BlockPos spot = BlockPos.containing(this.at);
				if (this.status == 21) {
					this.sound(level, spot, Souls.KNIGHT_CORE_BEAM, 1.0F);
				}
				this.boss.setBeam(true, spot, this.beamHeight);
				if (this.status % 2 == 0) {
					level.explode(this.boss, aim.x, aim.y, aim.z, BEAM_BLAST, Level.ExplosionInteraction.NONE);
					burst(level, ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.END_ROD, aim.x, aim.y, aim.z, 20, 0.8);
					this.sound(level, BlockPos.containing(aim), SoundEvents.GENERIC_EXPLODE.value(), 1.0F);
					for (LivingEntity e : this.near(level, new AABB(this.at, this.boss.position().add(0.0, 4.0, 0.0)))) {
						this.strike(level, e, 20.0F);
						e.igniteForSeconds(4.0F);
					}
				}
				if (this.status >= 26) {
					this.beamHeight += BEAM_CLIMB;
					this.boss.setBeam(true, spot, this.beamHeight);
				}
			}
			if (this.status > 47) {
				this.boss.setBeam(false, BlockPos.ZERO, 0.0F);
			}
		}
		if (this.status >= 85) {
			this.boss.getNavigation().stop();
			this.beamHeight = 0.0F;
			this.boss.setBeam(false, BlockPos.ZERO, 0.0F);
			this.end(1.0F, true, 0.8F);
		}
	}

	/** Sword of Light: four sweeps that send waves of moonlight, a smash, and a line of moonlight pillars from it. */
	private void swordOfLight(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status == 5) {
			this.boss.setCharged(true);
		}
		if (this.boss.distanceToSqr(target) < SWORD_CLOSE_SQ) {
			this.at = target.position();
		} else {
			// a far foe: he strides halfway to them
			this.at = this.boss.position().add(new Vec3(target.getX() - this.boss.getBlockX(), 0.0, target.getZ() - this.boss.getBlockZ()).scale(0.5));
		}
		this.yaw = this.boss.getYHeadRot();
		this.face(this.at);
		this.hold();
		BlockPos spot = BlockPos.containing(this.at);
		switch (this.status) {
			case 10, 16, 22, 27 -> {
				this.sound(level, this.boss.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.75F);
				for (LivingEntity e : this.near(level, new AABB(spot).inflate(3.0))) {
					this.strike(level, e, 25.0F);
					this.away(e, 2.0);
				}
				this.sound(level, spot, Souls.MOONLIGHT_BIG, 1.0F);
				Vec3 to = new Vec3(target.getX() - this.boss.getX(), target.getEyeY() - this.boss.getY(0.5), target.getZ() - this.boss.getZ());
				level.addFreshEntity(Moonveil.of(level, this.boss, to, WAVE_SPEED, 25.0F, WAVE_LIFE).roll(this.roll).sparks(10, 40));
				this.roll = this.roll == -45 ? 45 : 0;
			}
			case 30 -> this.sound(level, this.boss.blockPosition(), Souls.KNIGHT_CHARGE_SWORD, 1.0F);
			case 39 -> this.sound(level, spot, Souls.KNIGHT_SWORD_SMASH, 1.0F);
			case 43 -> {
				this.smash(level, 30.0F, Souls.KNIGHT_SWORD_SMASH, true);
				this.pillars(level, this.yaw + 90.0F);
			}
			default -> {
			}
		}
		if (this.status >= 52) {
			this.boss.getNavigation().stop();
			this.roll = -45;
			this.end(1.0F, false, 1.0F);
		}
	}

	/** A line of moonlight pillars out from where he aimed, bursting one after another. */
	private void pillars(ServerLevel level, float yaw) {
		Spots.line(level, yaw, this.at, LINE_SLOPE, LINE, LINE_SPACING, (pos, warmup, y) -> this.pillar(level, pos, warmup));
	}

	private void pillar(ServerLevel level, Vec3 pos, int warmup) {
		MoonlightPillar pillar = MoonlightPillar.of(level, this.boss, PILLAR_DAMAGE, PILLAR_RADIUS, warmup).lift(PILLAR_LIFT).sparks(PILLAR_SPARKS);
		pillar.setPos(pos.x, pos.y, pos.z);
		level.addFreshEntity(pillar);
	}

	/** Thrust: a stab where his foe stood that saps and slows, a smash, a swipe ahead, and a blinding flash. */
	private void thrust(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		if (this.status == 1) {
			this.sound(level, this.boss.blockPosition(), Souls.KNIGHT_CHARGE_SWORD, 1.0F);
		}
		if (this.status == 5) {
			this.boss.setCharged(true);
		}
		if (this.status < 13) {
			this.at = target.position();
			this.height = target.getEyeY();
		} else if (this.at != null) {
			this.face(this.at);
			BlockPos spot = BlockPos.containing(this.at);
			switch (this.status) {
				case 15 -> this.sound(level, spot, Souls.KNIGHT_THRUST_SWORD, 1.0F);
				case 17 -> {
					if (this.boss.distanceToSqr(target) < THRUST_SQ) {
						for (LivingEntity e : this.near(level, new AABB(spot).inflate(1.0))) {
							this.strike(level, e, 40.0F);
							e.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 200, 1), this.boss);
							e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 200, 1), this.boss);
						}
						burst(level, ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.SMALL_FLAME, this.at.x, this.height, this.at.z, 250, 0.5);
					}
				}
				case 29 -> this.smash(level, 40.0F, SoundEvents.GENERIC_EXPLODE.value(), false);
				case 39 -> {
					Vec3 eyes = this.boss.getEyePosition();
					Vec3 dir = Vec3.atCenterOf(spot).subtract(eyes).normalize();
					Vec3 ahead = this.boss.position().add(dir.scale(5.0));
					BlockPos swipe = new BlockPos(Mth.floor(ahead.x), this.boss.getBlockY(), Mth.floor(ahead.z));
					for (LivingEntity e : this.near(level, new AABB(swipe).inflate(2.0, 4.0, 2.0))) {
						this.strike(level, e, 35.0F);
					}
					this.sound(level, spot, Souls.SCYTHE_SWIPE, 1.0F);
				}
				default -> {
				}
			}
		}
		if (this.status == 48) {
			this.flash(level, level.getDifficulty() == Difficulty.HARD);
		}
		if (this.status >= 56) {
			this.boss.getNavigation().stop();
			this.end(0.75F, false, 1.0F);
		}
	}

	/** Moonfall: the greatsword brought down where his foe stood, and seven lines of moonlight pillars out from it. */
	private void moonfall(ServerLevel level, LivingEntity target) {
		this.obliterate(level, target, 25, 15, 43, 65.0F, Souls.KNIGHT_SWORD_SMASH, true);
		if (this.status == 1) {
			this.sound(level, this.boss.blockPosition(), Souls.KNIGHT_CHARGE_SWORD, 1.0F);
		}
		if (this.status == 3) {
			this.boss.setCharged(true);
		}
		if (this.status == 18) {
			this.sound(level, this.boss.blockPosition(), Souls.KNIGHT_SWORD_SMASH, 1.0F);
		}
		if (this.status == 26 && this.at != null) {
			float facing = this.yaw + 90.0F;
			for (int i = 0; i < 360; i += 45) {
				if (i != 180) {
					this.pillars(level, facing + i);
				}
			}
		}
	}

	/** Moonveil: a leap toward his foe, and two blasts round him that hurl everyone away. */
	private void moonveil(ServerLevel level, LivingEntity target) {
		this.status++;
		this.boss.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 5, false, false));
		switch (this.status) {
			case 24 -> {
				this.boss.push((target.getX() - this.boss.getX()) / 8.0, 1.0, (target.getZ() - this.boss.getZ()) / 8.0);
				this.boss.needsSync = true;
				this.sound(level, this.boss.blockPosition(), SoundEvents.BLAZE_SHOOT, 1.0F);
			}
			case 38, 63 -> {
				this.sound(level, this.boss.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), 1.0F);
				for (LivingEntity e : this.near(level, this.boss.getBoundingBox().inflate(MOONVEIL_REACH))) {
					this.away(e, 10.0);
					this.strike(level, e, 50.0F);
				}
				burst(level, ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.LARGE_SMOKE, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 400, 3.0);
			}
			default -> {
			}
		}
		if (this.status >= 76) {
			this.end(1.2F, true, 0.6F);
		}
	}

	/** Brings his weapon down where he aimed: everyone there is struck and thrown up, and the undead who die there rise Remnants. */
	private void smash(ServerLevel level, float damage, SoundEvent sound, boolean soundDone) {
		BlockPos spot = BlockPos.containing(this.at);
		for (LivingEntity e : this.near(level, new AABB(spot).inflate(3.0))) {
			this.strike(level, e, damage);
			lift(e, 1.0);
			if (e.isInvertedHealAndHarm() && e.isDeadOrDying() && open(level, e.blockPosition())) {
				this.raise(level, e.position());
			}
		}
		if (!soundDone) {
			this.sound(level, spot, sound, 1.0F);
		}
		burst(level, ParticleTypes.EXPLOSION, ParticleTypes.SOUL_FIRE_FLAME, this.at.x, this.at.y + 0.2, this.at.z, 80, 1.5);
	}

	/** Obliterate (and Moonfall's blow): follows his foe a while, then brings the weapon down where they were. */
	private void obliterate(ServerLevel level, LivingEntity target, int hit, int follow, int finish, float damage, SoundEvent sound, boolean soundDone) {
		this.status++;
		if (this.status < follow) {
			this.at = target.position();
		} else if (this.at != null) {
			this.face(this.at);
			this.yaw = this.boss.getYHeadRot();
			this.hold();
			if (this.status == hit) {
				this.smash(level, damage, sound, soundDone);
			}
			if (this.status >= finish) {
				this.boss.getNavigation().stop();
				this.end(1.0F, false, 1.0F);
			}
		}
	}

	/** Mace of Spades: sweeps the ground where his foe stood, then crushes where they stand now. */
	private void maceOfSpades(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status < 3) {
			this.at = target.position();
			return;
		}
		if (this.at == null) {
			this.end(1.0F, false, 1.0F);
			return;
		}
		this.hold();
		this.face(this.at);
		if (this.status == 7) {
			for (LivingEntity e : this.near(level, new AABB(this.at.x - 5.0, this.at.y - 2.0, this.at.z - 5.0, this.at.x + 5.0, this.at.y + 2.0,
				this.at.z + 5.0))) {
				this.away(e, 2.0);
				this.strike(level, e, 20.0F);
			}
			this.sound(level, BlockPos.containing(this.at), Souls.KNIGHT_SWIPE, 1.0F);
		}
		if (this.status == 13) {
			this.at = target.position();
		}
		if (this.status == 21) {
			for (LivingEntity e : this.near(level, new AABB(BlockPos.containing(this.at)).inflate(3.0))) {
				lift(e, 1.0);
				this.strike(level, e, 25.0F);
			}
			this.sound(level, BlockPos.containing(this.at), Souls.NIGHTFALL_BONK, 1.0F);
			burst(level, ParticleTypes.EXPLOSION, ParticleTypes.SOUL_FIRE_FLAME, this.at.x, this.at.y + 0.2, this.at.z, 80, 1.5);
		}
		if (this.status >= 36) {
			this.boss.getNavigation().stop();
			this.end(1.0F, false, 1.0F);
		}
	}

	/** Rupture: two warning blows on the ground, then it bursts under everyone twelve blocks round. */
	private void rupture(ServerLevel level) {
		this.status++;
		this.hold();
		AABB round = this.boss.getBoundingBox().inflate(RUPTURE_REACH);
		if (this.status == 21 || this.status == 33) {
			for (LivingEntity e : this.near(level, round)) {
				this.sound(level, e.blockPosition(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 1.0F);
			}
		}
		if (this.status == 52) {
			for (LivingEntity e : this.near(level, round)) {
				this.strike(level, e, 35.0F);
				this.sound(level, e.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), 1.0F);
				lift(e, 1.0);
				burst(level, ParticleTypes.LARGE_SMOKE, ParticleTypes.SOUL_FIRE_FLAME, e.getX(), e.getY(), e.getZ(), 80, 1.0);
			}
		}
		if (this.status >= 70) {
			this.end(0.5F, true, 1.0F);
		}
	}

	/** His second phase's rupture: a curse on all round him, a scatter of moonlight pillars round him, and a smash at his feet. */
	private void spiral(ServerLevel level) {
		this.status++;
		this.hold();
		if (this.status == 5) {
			for (LivingEntity e : this.near(level, this.boss.getBoundingBox().inflate(RUPTURE_REACH))) {
				this.sound(level, e.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, 0.6F);
			}
		}
		if (this.status == 26) {
			int delay = 0;
			for (int theta = 0; theta < 720; theta += 10) {
				// (the old mod turns by the bare number, not degrees, so the pillars fall scattered round him rather than in a neat spiral)
				double r = theta * 0.03;
				this.pillar(level, new Vec3(this.boss.getX() + r * Math.cos(theta), this.boss.getY(), this.boss.getZ() + r * Math.sin(theta)), delay);
				if (theta % 20 == 0) {
					delay++;
				}
			}
		}
		if (this.status == 29) {
			this.at = this.boss.position();
			this.smash(level, 25.0F, SoundEvents.GENERIC_EXPLODE.value(), false);
		}
		if (this.status >= 58) {
			this.end(0.5F, true, 1.0F);
		}
	}

	/** Blinding Light: a flash round him. */
	private void blindingLight(ServerLevel level) {
		this.status++;
		this.hold();
		if (this.status == 9) {
			this.flash(level, this.boss.phaseTwo());
		}
		if (this.status >= 24) {
			this.end(0.5F, false, 1.0F);
		}
	}

	/** A flash that strikes, throws, blinds and slows everyone close round him; with `blades`, a wheel of moonlight blades too. */
	private void flash(ServerLevel level, boolean blades) {
		burst(level, ParticleTypes.END_ROD, ParticleTypes.SOUL_FIRE_FLAME, this.boss.getX(), this.boss.getY() + 1.0, this.boss.getZ(), 300, 2.0);
		this.sound(level, this.boss.blockPosition(), Souls.BLINDING_LIGHT_EXPLOSION, 1.0F);
		for (LivingEntity e : this.near(level, this.boss.getBoundingBox().inflate(4.5, 2.0, 4.5))) {
			this.strike(level, e, 20.0F);
			this.away(e, 3.0);
			e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0), this.boss);
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 1), this.boss);
		}
		if (blades) {
			double y = this.boss.getBlockY() + 1;
			for (int theta = 0; theta < 360; theta += 15) {
				double a = Math.toRadians(theta);
				Moonlight blade = new Moonlight(Souls.MOONLIGHT, level, this.boss, 20.0F, 15, 30);
				blade.setPos(this.boss.getX() + 3.0 * Math.cos(a), y, this.boss.getZ() + 3.0 * Math.sin(a));
				// (each flies off along its own heading, so the ring turns as it spreads, as the old mod's did)
				blade.shoot(new Vec3(-Math.sin(a), 0.0, Math.cos(a)), 1.5);
				level.addFreshEntity(blade);
			}
		}
	}

	/** Children of the grave: three to five Remnants in netherite rise round him, and his foe is slowed. */
	private void summon(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		if (this.status == 30) {
			int count = REMNANTS_MIN + this.boss.getRandom().nextInt(REMNANTS_MAX - REMNANTS_MIN + 1);
			int fails = 0;
			for (int made = 0; made < count && fails < SUMMON_TRIES;) {
				BlockPos pos = this.ground(level);
				if (pos == null) {
					fails++;
				} else {
					this.raise(level, Vec3.atBottomCenterOf(pos));
					made++;
				}
			}
			burst(level, ParticleTypes.LARGE_SMOKE, ParticleTypes.SOUL, target.getX(), target.getY(), target.getZ(), 150, 3.0);
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 140, 1), this.boss);
			this.sound(level, target.blockPosition(), Souls.NIGHTFALL_SPAWN, 1.0F);
		}
		if (this.status >= 48) {
			this.end(1.0F, true, 2.0F);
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

	/** Raises one Remnant in protected netherite that it never drops. */
	private void raise(ServerLevel level, Vec3 pos) {
		Remnant remnant = Souls.REMNANT.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (remnant == null) {
			return;
		}
		remnant.snapTo(pos.x, pos.y, pos.z, this.boss.getRandom().nextFloat() * 360.0F, 0.0F);
		remnant.finalizeSpawn(level, level.getCurrentDifficultyAt(remnant.blockPosition()), EntitySpawnReason.MOB_SUMMONED, null);
		var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		Item[] armour = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (int i = 0; i < armour.length; i++) {
			ItemStack stack = new ItemStack(armour[i]);
			enchantments.get(Enchantments.PROTECTION).ifPresent(h -> stack.enchant(h, 2));
			enchantments.get(Enchantments.VANISHING_CURSE).ifPresent(h -> stack.enchant(h, 1));
			remnant.setItemSlot(slots[i], stack);
			remnant.setDropChance(slots[i], 0.0F);
		}
		remnant.setTarget(this.boss.getTarget());
		level.addFreshEntity(remnant);
		this.sound(level, remnant.blockPosition(), Souls.NIGHTFALL_SPAWN, 1.0F);
		burst(level, ParticleTypes.SOUL, ParticleTypes.SCULK_SOUL, pos.x, pos.y + 0.5, pos.z, 40, 0.6);
	}
}
