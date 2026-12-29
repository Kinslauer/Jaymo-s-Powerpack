package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The seven spells the Gatekeeper keeps for last (step 6 of docs/Gatekeeper-Plan.md; Andy's picks). From the time the black wreath's suit is on him:
 * Disintegration Ray, Unmake, and one of Temporal Stasis, Edict and Petrify, which all stop whoever they catch. As the Kingslayer: Godsun and Ascension too.
 * What draws them, and how long anything of his holds somebody, is {@link GatekeeperSpells}'.
 */
public final class GatekeeperLastSpells {
	/** Disintegration Ray: when he stops following his foe with its line, when it goes, how far, how wide of its middle, and the share of anybody's whole life it takes. */
	public static final int RAY_AIMED = 34, RAY_OUT = 52;
	static final double RAY_RANGE = 32.0;
	private static final double RAY_WIDE = 0.35;
	static final float RAY_TAKES = 1.0F / 3.0F;
	private static final ResourceKey<DamageType> DISINTEGRATION = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosKingdoms.id("disintegration"));
	/** Temporal Stasis: how far round the mark, how long it's shown, and what it does as time comes back to them. */
	static final double STASIS_RADIUS = 3.5;
	private static final int STASIS_WARNS = 24;
	private static final float STASIS_HURTS = 6.0F;
	/** Edict: how far it carries, when each of its three bells is, when after the last he starts to look, and when he's seen who moved. */
	static final double EDICT_RANGE = 14.0;
	private static final int BELLS = 14;
	public static final int EDICT_SAID = BELLS * 3;
	static final int EDICT_LOOKS = EDICT_SAID + 5, EDICT_SEES = EDICT_LOOKS + 6;
	/** How far somebody may still have gone in that time (blocks). */
	private static final double STILL = 0.25;
	private static final float EDICT_HURTS = 4.0F;
	/** Petrify: when he stops turning, when it goes, how far, how wide to each side (degrees), and what it does as the stone breaks off them. */
	public static final int PETRIFY_AIMED = 22, PETRIFY_OUT = 40;
	static final double PETRIFY_RANGE = 13.0, PETRIFY_WIDE = 30.0;
	private static final float PETRIFY_HURTS = 6.0F;
	/** Unmake: when it's gone (ticks into it), how far off he can take one, how far round that hurts and what it does, and what it gives him. */
	public static final int UNMAKE_OUT = 34;
	static final double UNMAKE_RANGE = 20.0, UNMAKE_RADIUS = 4.0;
	private static final float UNMAKE_HURTS = 12.0F, UNMAKE_GIVES = 20.0F;
	/** Godsun: when it rises, how long it burns, how high over him, how far it reaches, how often it burns and what that does. */
	public static final int GODSUN_OUT = 24;
	static final int GODSUN_TICKS = 160, GODSUN_EVERY = 20;
	private static final double GODSUN_HIGH = 7.0, GODSUN_LOW = 3.5;
	static final double GODSUN_RANGE = 14.0;
	private static final float GODSUN_HURTS = 3.0F;
	/** Ascension: when it begins, how long he takes to grow (and to shrink), how long it lasts in all, how much taller he is and how much harder he hits. */
	public static final int ASCEND_OUT = 20;
	static final int GROWS = 20, GROWN = 300;
	static final double TALLER = 0.6, HARDER = 0.35;

	private static final int RED = 0xFF3B2E, TIME = 0x7FE3D4, WORD = 0xF2D36B, STONE = 0x9A9A94, NOTHING = 0x0E0A14, SUN = 0xFFC94A, SUN_EDGE = 0xFF7A2E;

	private GatekeeperLastSpells() {
	}

	static List<TheGatekeeper.Move> moves() {
		return List.of(new Ray(), new Stasis(), new Edict(), new Petrify(), new Unmake(), new Godsun(), new Ascend());
	}

	// ---- whom three of them hold ----

	/** What's seen of it while {@code who} is held. */
	static void held(ServerLevel level, LivingEntity who, int kind) {
		Vec3 middle = who.getBoundingBox().getCenter();
		if (kind == TheGatekeeper.PETRIFY) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), middle.x, middle.y, middle.z, 14, 0.25, 0.5, 0.25, 0.0);
		} else {
			Fx.ring(level, middle, 1.1F, kind == TheGatekeeper.STASIS ? TIME : WORD);
		}
	}

	/** It lets go of {@code who}. */
	static void lets(GatekeeperSpells spells, ServerLevel level, LivingEntity who, int kind) {
		if (kind == TheGatekeeper.STASIS) {
			// all of it at once
			Fx.ring(level, who.position().add(0.0, 0.1, 0.0), 1.8F, TIME);
			spells.hurts(level, who, STASIS_HURTS);
			GatekeeperSpells.sound(level, who.position(), SoundEvents.BEACON_DEACTIVATE, 1.0F, 1.6F);
		} else if (kind == TheGatekeeper.PETRIFY) {
			Fx.shardBurst(level, who.getBoundingBox().getCenter(), 12, 1.6F, 0.25F, STONE, 24);
			spells.hurts(level, who, PETRIFY_HURTS);
			GatekeeperSpells.sound(level, who.position(), SoundEvents.STONE_BREAK, 1.6F, 0.6F);
		}
	}

	// ---- what goes on by itself ----

	static void goesOn(TheGatekeeper g, ServerLevel level, GatekeeperSpells.Ground ground) {
		if (ground.kind() == TheGatekeeper.STASIS) {
			stills(g, level, ground.at(), STASIS_RADIUS, 0.05);
		} else {
			shines(g, level, ground);
		}
	}

	/** Arrows in the air round {@code at} all but stop ({@code left} of how they were going); not his own. */
	private static void stills(TheGatekeeper g, ServerLevel level, Vec3 at, double radius, double left) {
		for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, new AABB(at, at).inflate(radius), a -> a.getOwner() != g && a.distanceToSqr(at) <= radius * radius)) {
			if (arrow.getDeltaMovement().lengthSqr() > 0.02) {
				arrow.setDeltaMovement(arrow.getDeltaMovement().scale(left));
				arrow.syncVelocity = true;
			}
		}
	}

	/** Whoever it can see burns. Anything solid between is shade. */
	private static void shines(TheGatekeeper g, ServerLevel level, GatekeeperSpells.Ground ground) {
		int left = ground.until() - g.tickCount;
		Vec3 sun = ground.at();
		if (left <= 0) {
			Fx.blast(level, sun, 1.6F, SUN_EDGE);
			GatekeeperSpells.sound(level, sun, SoundEvents.FIRE_EXTINGUISH, 1.2F, 0.6F);
			return;
		}
		if (left % 10 == 0) {
			Fx.orb(level, sun, 1.1F, SUN, 12);
			Fx.orb(level, sun, 1.5F, SUN_EDGE, 12);
		}
		level.sendParticles(ParticleTypes.FLAME, sun.x, sun.y, sun.z, 2, 0.8, 0.8, 0.8, 0.02);
		if (left % GODSUN_EVERY != 0 || left >= GODSUN_TICKS) {
			return;
		}
		GatekeeperSpells.sound(level, sun, SoundEvents.BLAZE_BURN, 1.6F, 0.6F);
		for (LivingEntity e : g.foes(level, new AABB(sun, sun).inflate(GODSUN_RANGE))) {
			if (shone(level, sun, e) && e.hurtServer(level, level.damageSources().inFire(), GODSUN_HURTS)) {
				e.igniteForSeconds(1.0F);
				Fx.stroke(level, sun, e.getEyePosition(), 0.06F, SUN);
			}
		}
	}

	/** Whether that sun reaches {@code e}. */
	static boolean shone(ServerLevel level, Vec3 sun, LivingEntity e) {
		Vec3 eyes = e.getEyePosition();
		return eyes.distanceTo(sun) <= GODSUN_RANGE
			&& level.clip(new ClipContext(sun, eyes, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
	}

	/** Whether he can grow where he stands. */
	static boolean room(TheGatekeeper g) {
		double wide = g.getBbWidth() * (1.0 + TALLER) / 2.0, high = g.getBbHeight() * (1.0 + TALLER);
		return !g.spells.ascended() && g.level().noCollision(g, new AABB(g.getX() - wide, g.getY() + 0.01, g.getZ() - wide, g.getX() + wide, g.getY() + high, g.getZ() + wide));
	}

	/**
	 * Whether he can unmake {@code m}: a false self of his own, or a wild monster as his Domination would turn, if nobody has anything to do with it.
	 * One that would never go away by itself (it has picked up somebody's things, or it was put there) isn't his to take.
	 */
	static boolean unmakes(TheGatekeeper g, Mob m) {
		if (m instanceof FalseGatekeeper machine) {
			return machine.master == g && machine.isAlive() && !machine.broken();
		}
		return GatekeeperSpells.reaches(m) && !m.isPersistenceRequired() && !m.isLeashed() && !m.isPassenger() && !m.isVehicle();
	}

	// ---- the spells ----

	/** A thin line that follows his foe, stops, and a moment later is a ray that takes a third of whoever's whole life. A wall stops it. */
	private static final class Ray extends GatekeeperSpells.Spell {
		private Vec3 aimed = Vec3.ZERO;

		Ray() {
			super(TheGatekeeper.RAY, "disintegration_ray", RAY_OUT + 20, 640);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.reaches(RAY_RANGE - 4.0) && g.hasLineOfSight(target);
		}

		@Override
		boolean follows(int t) {
			return t < RAY_AIMED;
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.BEACON_POWER_SELECT, 1.6F, 0.5F);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			Vec3 palm = TheGatekeeper.Blast.palm(g);
			if (t < RAY_OUT && t % 5 == 0) {
				Fx.orb(level, palm, 0.1F + 0.3F * t / RAY_OUT, RED, 7);
			}
			LivingEntity target = g.getTarget();
			if (t <= RAY_AIMED && target != null) {
				this.aimed = target.getBoundingBox().getCenter().subtract(palm).normalize();
			}
			if (t < RAY_AIMED && t >= 8 && t % 2 == 0) {
				Fx.beam(level, palm, this.ends(g, level, palm), 0.02F, RED, 3);
			} else if (t == RAY_AIMED) {
				Fx.beam(level, palm, this.ends(g, level, palm), 0.06F, RED, RAY_OUT - RAY_AIMED);
				g.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 1.8F, 0.7F);
			} else if (t == RAY_OUT) {
				this.fires(g, level, palm);
			}
		}

		private Vec3 ends(TheGatekeeper g, ServerLevel level, Vec3 palm) {
			return level.clip(new ClipContext(palm, palm.add(this.aimed.scale(RAY_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g)).getLocation();
		}

		private void fires(TheGatekeeper g, ServerLevel level, Vec3 palm) {
			Vec3 end = this.ends(g, level, palm);
			Fx.beam(level, palm, end, (float) RAY_WIDE, RED, 14);
			Fx.beam(level, palm, end, 0.12F, 0xFFF1E6, 14);
			Fx.blast(level, end, 1.4F, RED);
			g.playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.8F, 0.6F);
			g.playSound(SoundEvents.GUARDIAN_ATTACK, 1.4F, 0.6F);
			// (no armour is any help against it, and no part of them takes the whole of it)
			DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DISINTEGRATION), null, g);
			for (LivingEntity e : g.foes(level, new AABB(palm, end).inflate(1.0))) {
				AABB box = e.getBoundingBox().inflate(RAY_WIDE);
				if ((box.contains(palm) || box.clip(palm, end).isPresent()) && e.hurtServer(level, source, e.getMaxHealth() * RAY_TAKES)) {
					level.sendParticles(ParticleTypes.ASH, e.getX(), e.getY(0.5), e.getZ(), 40, 0.3, 0.5, 0.3, 0.02);
				}
			}
		}
	}

	/** Time stops on a wide mark round his foe, for them and for any arrow there, and comes back to them all at once. */
	private static final class Stasis extends GatekeeperSpells.Snare {
		Stasis() {
			super(TheGatekeeper.STASIS, "temporal_stasis", 560, STASIS_RADIUS, TIME, STASIS_WARNS);
		}

		@Override
		void shows(ServerLevel level, Vec3 at) {
			Fx.ring(level, at.add(0.0, 0.1, 0.0), (float) STASIS_RADIUS, TIME);
			Fx.pool(level, at.add(0.0, 0.05, 0.0), (float) STASIS_RADIUS, TIME, GatekeeperSpells.HELD);
			GatekeeperSpells.sound(level, at, SoundEvents.BELL_RESONATE, 1.6F, 1.6F);
		}

		@Override
		void comes(TheGatekeeper g, ServerLevel level, GatekeeperSpells.Mark mark) {
			g.spells.grounds.add(new GatekeeperSpells.Ground(mark.at(), TheGatekeeper.STASIS, g.tickCount + GatekeeperSpells.HELD));
			super.comes(g, level, mark);
		}

		@Override
		void takes(TheGatekeeper g, ServerLevel level, LivingEntity e) {
			g.spells.hold(e, TheGatekeeper.STASIS);
		}
	}

	/** Three bells. Whoever still moves once the third has rung is stopped where they are, and every arrow in the air falls. */
	private static final class Edict extends GatekeeperSpells.Spell {
		private final Map<LivingEntity, Vec3> stood = new HashMap<>();

		Edict() {
			super(TheGatekeeper.EDICT, "edict", EDICT_SEES + 14, 560);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			// (nobody can stand still in his whirl, or in his fire)
			return g.spells.mayHold() && g.spells.grounds.isEmpty() && g.reaches(EDICT_RANGE - 3.0) && g.hasLineOfSight(target);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			this.stood.clear();
			Fx.sigil(level, g.position().add(0.0, 0.06, 0.0), (float) EDICT_RANGE, WORD, EDICT_SEES);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			if (t > 0 && t <= EDICT_SAID && t % BELLS == 0) {
				g.playSound(SoundEvents.BELL_BLOCK, 2.0F, t == EDICT_SAID ? 0.5F : 0.9F);
				Fx.ring(level, g.position().add(0.0, 0.1, 0.0), (float) EDICT_RANGE * t / EDICT_SAID, WORD);
			}
			if (t == EDICT_SAID) {
				stills(g, level, g.chest(), EDICT_RANGE, 0.0);
			} else if (t == EDICT_LOOKS) {
				this.hear(g, level).forEach(e -> this.stood.put(e, e.position()));
			} else if (t == EDICT_SEES) {
				for (LivingEntity e : this.hear(g, level)) {
					Vec3 was = this.stood.get(e);
					if (was != null && was.distanceTo(e.position()) > STILL && g.spells.hurts(level, e, EDICT_HURTS)) {
						g.spells.hold(e, TheGatekeeper.EDICT);
						GatekeeperSpells.sound(level, e.position(), SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 1.2F, 0.6F);
					}
				}
				this.stood.clear();
			}
		}

		private List<LivingEntity> hear(TheGatekeeper g, ServerLevel level) {
			return g.foes(level, g.getBoundingBox().inflate(EDICT_RANGE)).stream().filter(e -> g.distanceTo(e) <= EDICT_RANGE && g.hasLineOfSight(e)).toList();
		}
	}

	/** Whoever's before him and in his sight as he bares his eyes is stone for a moment. */
	private static final class Petrify extends GatekeeperSpells.Spell {
		private Vec3 ahead = Vec3.ZERO;

		Petrify() {
			super(TheGatekeeper.PETRIFY, "petrify", PETRIFY_OUT + 18, 560);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.spells.mayHold() && g.reaches(PETRIFY_RANGE - 3.0) && g.hasLineOfSight(target);
		}

		@Override
		boolean follows(int t) {
			return t < PETRIFY_AIMED;
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.GRINDSTONE_USE, 1.2F, 0.5F);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			if (t == PETRIFY_AIMED) {
				LivingEntity target = g.getTarget();
				Vec3 to = target == null ? g.getLookAngle() : target.position().subtract(g.position());
				this.ahead = new Vec3(to.x, 0.0, to.z).normalize();
				this.shows(g, level);
				g.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 1.2F, 0.6F);
			} else if (t == PETRIFY_OUT) {
				Fx.wave(level, g.position().add(0.0, 0.1, 0.0), this.ahead, PETRIFY_RANGE, 6.0F, STONE, 8);
				g.playSound(SoundEvents.STONE_PLACE, 2.0F, 0.5F);
				g.playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 0.7F, 0.5F);
				for (LivingEntity e : g.foes(level, g.getBoundingBox().inflate(PETRIFY_RANGE))) {
					if (g.hasLineOfSight(e) && this.sees(g, e)) {
						g.spells.hold(e, TheGatekeeper.PETRIFY);
					}
				}
			}
		}

		private boolean sees(TheGatekeeper g, LivingEntity e) {
			Vec3 to = e.position().subtract(g.position());
			double far = to.horizontalDistance();
			return far <= PETRIFY_RANGE && (far < 1.0 || new Vec3(to.x, 0.0, to.z).normalize().dot(this.ahead) >= Math.cos(PETRIFY_WIDE * Mth.DEG_TO_RAD));
		}

		/** Its two sides and its far edge, along the ground. */
		private void shows(TheGatekeeper g, ServerLevel level) {
			Vec3 from = g.position().add(0.0, 0.15, 0.0);
			Vec3 last = null;
			for (int i = -2; i <= 2; i++) {
				Vec3 edge = from.add(this.ahead.yRot((float) (i * PETRIFY_WIDE / 2.0 * Mth.DEG_TO_RAD)).scale(PETRIFY_RANGE));
				if (Math.abs(i) == 2) {
					Fx.beam(level, from, edge, 0.06F, STONE, PETRIFY_OUT - PETRIFY_AIMED);
				}
				if (last != null) {
					Fx.beam(level, last, edge, 0.06F, STONE, PETRIFY_OUT - PETRIFY_AIMED);
				}
				last = edge;
			}
		}
	}

	/** A monster near, or a false self of his, is gone from the world: what it was goes into him, and the place it stood falls in. Killed first, it's no use to him. */
	private static final class Unmake extends GatekeeperSpells.Spell {
		private @Nullable Mob prey;

		Unmake() {
			super(TheGatekeeper.UNMAKE, "unmake", UNMAKE_OUT + 14, 620);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.level() instanceof ServerLevel level && picks(g, level) != null;
		}

		/** Whether one he's chosen is still his to take: alive, and nobody's since (what else it does meanwhile doesn't save it). */
		private static boolean stays(Mob m) {
			return m.isAlive() && (m instanceof FalseGatekeeper machine ? !machine.broken() : !m.hasCustomName() && !m.isPersistenceRequired() && !m.isLeashed());
		}

		/** The one nearest his foe. */
		private static @Nullable Mob picks(TheGatekeeper g, ServerLevel level) {
			LivingEntity target = g.getTarget();
			return level.getEntitiesOfClass(Mob.class, g.getBoundingBox().inflate(UNMAKE_RANGE), m -> unmakes(g, m) && m.distanceTo(g) <= UNMAKE_RANGE && g.hasLineOfSight(m)).stream()
				.min(Comparator.comparingDouble(m -> m.distanceToSqr(target == null ? g : target))).orElse(null);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			this.prey = picks(g, level);
			g.playSound(SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, 1.6F, 0.5F);
		}

		@Override
		public boolean canContinue(TheGatekeeper g) {
			return g.behaviorTicks() > UNMAKE_OUT || this.prey != null && this.prey.level() == g.level() && stays(this.prey);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			if (this.prey == null) {
				return;
			}
			Vec3 at = this.prey.position();
			if (t < UNMAKE_OUT) {
				if (t % 6 == 0) {
					Fx.sigil(level, at.add(0.0, 0.06, 0.0), (float) UNMAKE_RADIUS, RED, 8);
					Fx.beam(level, g.chest(), this.prey.getBoundingBox().getCenter(), 0.03F, RED, 7);
				}
			} else if (t == UNMAKE_OUT) {
				Mob gone = this.prey;
				this.prey = null;
				Vec3 middle = gone.getBoundingBox().getCenter();
				Fx.shardBurst(level, middle, 18, 2.4F, 0.25F, NOTHING, 30);
				Fx.blast(level, middle, (float) UNMAKE_RADIUS, NOTHING);
				Fx.stroke(level, middle, g.chest(), 0.2F, RED);
				GatekeeperSpells.sound(level, at, SoundEvents.BEACON_DEACTIVATE, 1.6F, 0.5F);
				GatekeeperSpells.sound(level, at, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.6F, 0.5F);
				gone.discard();
				g.mends(UNMAKE_GIVES);
				for (LivingEntity e : g.spells.within(level, at, UNMAKE_RADIUS)) {
					g.spells.hurts(level, e, UNMAKE_HURTS);
				}
			}
		}
	}

	/** A small sun over where he stood, that burns whoever it can see. */
	private static final class Godsun extends GatekeeperSpells.Spell {
		Godsun() {
			super(TheGatekeeper.GODSUN, "godsun", GODSUN_OUT + 20, 700);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.level() instanceof ServerLevel level && g.reaches(GODSUN_RANGE - 4.0) && over(g, level) != null
				&& g.spells.grounds.stream().noneMatch(ground -> ground.kind() == TheGatekeeper.GODSUN);
		}

		/** Where it'd hang (null: there isn't the room). */
		private static @Nullable Vec3 over(TheGatekeeper g, ServerLevel level) {
			Vec3 from = g.getEyePosition();
			BlockHitResult hit = level.clip(new ClipContext(from, g.position().add(0.0, GODSUN_HIGH + 1.2, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
			Vec3 at = hit.getLocation().subtract(0.0, 1.2, 0.0);
			return at.y - g.getY() < GODSUN_LOW ? null : at;
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.BEACON_ACTIVATE, 1.8F, 0.6F);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			Vec3 at = t <= GODSUN_OUT ? over(g, level) : null;
			if (at == null) {
				return;
			}
			if (t < GODSUN_OUT && t % 4 == 0) {
				Fx.orb(level, g.getEyePosition().lerp(at, t / (double) GODSUN_OUT), 0.3F + 0.6F * t / GODSUN_OUT, SUN, 5);
			} else if (t == GODSUN_OUT) {
				g.spells.grounds.add(new GatekeeperSpells.Ground(at, TheGatekeeper.GODSUN, g.tickCount + GODSUN_TICKS));
				Fx.blast(level, at, 2.0F, SUN);
				g.playSound(SoundEvents.FIRECHARGE_USE, 1.8F, 0.5F);
			}
		}
	}

	/** He stands half as tall again and hits harder for a while, and can't turn a blow aside till it's over. */
	private static final class Ascend extends GatekeeperSpells.Spell {
		Ascend() {
			super(TheGatekeeper.ASCEND, "ascension", ASCEND_OUT + GROWS + 6, 1100);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.spells.images.isEmpty() && g.onGround() && room(g);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.END_PORTAL_SPAWN, 0.5F, 1.2F);
			Fx.sigil(level, g.position().add(0.0, 0.06, 0.0), 3.5F, WORD, ASCEND_OUT + GROWS);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			g.setDeltaMovement(0.0, Math.min(0.0, g.getDeltaMovement().y), 0.0);
			if (t == ASCEND_OUT) {
				g.spells.ascends();
				g.playSound(SoundEvents.TOTEM_USE, 1.4F, 0.5F);
			} else if (t == ASCEND_OUT + GROWS) {
				Fx.ring(level, g.position().add(0.0, 0.1, 0.0), 6.0F, WORD);
				g.playSound(SoundEvents.RAVAGER_ROAR, 1.4F, 0.5F);
			} else if (t % 4 == 0) {
				double turn = t * 0.7;
				Fx.stroke(level, g.position().add(Math.cos(turn) * 3.0, 0.2, Math.sin(turn) * 3.0), g.chest(), 0.1F, new int[] {0xC8242A, 0xFFF6E6, SUN}[t / 4 % 3]);
			}
		}
	}
}
