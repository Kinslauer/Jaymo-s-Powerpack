package com.jaymoskingdoms.wild;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/**
 * Primal's walrus ways (Andy's pick {@code ot_walrus}), on Cube Animals' walrus: hurt one of a herd, and it (or the nearest
 * grown one, if it's young) turns on you while the rest make off ({@link #FLEE}). On the ice it rears and comes down with all
 * its weight ({@link #SLAM}), throwing up whoever is near and breaking the ice over water, under itself and them. In the
 * water it spins through whatever it's after ({@link #SPIN}).
 */
public final class WalrusWays {
	static final double HERD = 16.0, SLAM_NEAR = 3.6, SLAM_REACH = 4.0, SPIN_NEAR = 9.0, SPIN_PACE = 0.55;
	static final float SLAM = 6.0F, SPIN_BLOW = 4.0F;
	static final int FLEE = 200, STAND = 300, SLAM_AGAIN = 70, SPIN_TICKS = 36, SPIN_AGAIN = 110;
	static final int BREAKS = 2;

	private static final class Stand {
		LivingEntity at;
		long until, next, slamAt = -1L, spinTill = -1L;
		final Set<LivingEntity> hit = new HashSet<>();

		Stand(LivingEntity at, long until) {
			this.at = at;
			this.until = until;
		}
	}

	private record Flight(LivingEntity from, long until) {
	}

	private static final Map<Mob, Stand> STANDS = new WeakHashMap<>();
	private static final Map<Mob, Flight> FLIGHTS = new WeakHashMap<>();

	private WalrusWays() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WalrusWays::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity instanceof Mob walrus && Nature.is(walrus, Nature.WALRUSES) && source.getEntity() instanceof LivingEntity by
				&& by != walrus && !Nature.is(by, Nature.WALRUSES) && !(by instanceof Player p && (p.isCreative() || p.isSpectator()))
				&& walrus.level() instanceof ServerLevel level) {
				hurt(level, walrus, by);
			}
		});
	}

	static void hurt(ServerLevel level, Mob walrus, LivingEntity by) {
		long now = level.getGameTime();
		Mob stands = walrus.isBaby() || !walrus.isAlive() ? null : walrus;
		var herd = level.getEntitiesOfClass(Mob.class, walrus.getBoundingBox().inflate(HERD), o -> o != walrus && o.isAlive() && o.getType() == walrus.getType());
		if (stands == null) {
			for (Mob o : herd) {
				if (!o.isBaby() && (stands == null || o.distanceToSqr(walrus) < stands.distanceToSqr(walrus))) {
					stands = o;
				}
			}
		}
		if (stands != null) {
			FLIGHTS.remove(stands);
			Stand s = STANDS.get(stands);
			if (s == null) {
				STANDS.put(stands, new Stand(by, now + STAND));
			} else {
				s.at = by;
				s.until = now + STAND;
			}
			stands.setTarget(by);
		}
		for (Mob o : herd) {
			// (one already standing up to somebody stays)
			if (o != stands && !STANDS.containsKey(o)) {
				FLIGHTS.put(o, new Flight(by, now + FLEE));
			}
		}
		if (walrus.isBaby() && walrus.isAlive()) {
			FLIGHTS.put(walrus, new Flight(by, now + FLEE));
		}
	}

	private static void tick(MinecraftServer server) {
		if (!FLIGHTS.isEmpty() && server.getTickCount() % 5 == 0) {
			for (Mob m : FLIGHTS.keySet().toArray(Mob[]::new)) {
				Flight f = m == null ? null : FLIGHTS.get(m);
				if (f == null) {
					continue;
				}
				if (!m.isAlive() || m.level().getGameTime() > f.until || m.level() != f.from.level()) {
					FLIGHTS.remove(m);
					continue;
				}
				Postures.forget(m);
				if (m.getNavigation().isDone() && m instanceof PathfinderMob pm) {
					Vec3 to = Nature.away(pm, f.from.position(), 16);
					if (to != null) {
						Nature.go(m, to, 1.6);
					}
				}
			}
		}
		if (STANDS.isEmpty()) {
			return;
		}
		for (Mob m : STANDS.keySet().toArray(Mob[]::new)) {
			Stand s = m == null ? null : STANDS.get(m);
			if (s != null && !(m.level() instanceof ServerLevel level && stand(level, m, s))) {
				STANDS.remove(m);
				Postures.release(m);
			}
		}
	}

	/** One tick of the one that stands up to them; false once it's done. */
	private static boolean stand(ServerLevel level, Mob m, Stand s) {
		long now = level.getGameTime();
		if (!m.isAlive() || !s.at.isAlive() || s.at.level() != level || now > s.until || m.distanceTo(s.at) > 24.0F) {
			return false;
		}
		if (s.slamAt >= 0L) {
			if (now >= s.slamAt) {
				s.slamAt = -1L;
				slam(level, m);
			}
			return true;
		}
		if (now < s.spinTill) {
			spin(level, m, s);
			return true;
		}
		if (now < s.next || Postures.held(m)) {
			return true;
		}
		double d = m.distanceTo(s.at);
		if (m.isInWater()) {
			if (d <= SPIN_NEAR && s.at.isInWater()) {
				s.spinTill = now + SPIN_TICKS;
				s.next = now + SPIN_AGAIN;
				s.hit.clear();
				Postures.hold(m, Postures.Kind.SPIN, SPIN_TICKS);
				level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.NEUTRAL, 1.0F, 0.7F);
			}
		} else if (m.onGround() && d <= SLAM_NEAR) {
			s.slamAt = now + Postures.REAR_DOWN;
			s.next = now + SLAM_AGAIN;
			Postures.hold(m, Postures.Kind.REAR, Postures.REAR);
			m.playAmbientSound();
		}
		return true;
	}

	private static void spin(ServerLevel level, Mob m, Stand s) {
		if (!m.isInWater()) {
			return;
		}
		Vec3 to = s.at.getBoundingBox().getCenter().subtract(m.getBoundingBox().getCenter());
		if (to.length() > 1.5) {
			// (past them it runs on the way it was going)
			m.setDeltaMovement(m.getDeltaMovement().scale(0.6).add(to.normalize().scale(SPIN_PACE * 0.4)));
			m.setYRot((float) (Math.atan2(to.z, to.x) * 180.0 / Math.PI) - 90.0F);
			m.yBodyRot = m.getYRot();
			m.needsSync = true;
		}
		level.sendParticles(ParticleTypes.BUBBLE, m.getX(), m.getY() + m.getBbHeight() * 0.5, m.getZ(), 6, 0.7, 0.5, 0.7, 0.1);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(0.4), e -> struck(m, e) && !s.hit.contains(e))) {
			s.hit.add(e);
			e.hurtServer(level, level.damageSources().mobAttack(m), SPIN_BLOW);
			e.knockback(0.8, m.getX() - e.getX(), m.getZ() - e.getZ(), level.damageSources().mobAttack(m), SPIN_BLOW);
		}
	}

	private static boolean struck(Mob m, LivingEntity e) {
		return e != m && e.isAlive() && e.getType() != m.getType() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
	}

	/** Down it comes: everyone near is hurt and thrown up, and the ice over water breaks. */
	static void slam(ServerLevel level, Mob m) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(SLAM_REACH - m.getBbWidth() * 0.5, 1.0, SLAM_REACH - m.getBbWidth() * 0.5),
			e -> struck(m, e) && e.onGround())) {
			e.hurtServer(level, level.damageSources().mobAttack(m), SLAM);
			Vec3 off = e.position().subtract(m.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.35);
			e.push(off.x, 0.4, off.z);
			e.needsSync = true;
		}
		BlockPos under = m.getOnPos();
		BlockState ground = level.getBlockState(under);
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), m.getX(), m.getY() + 0.1, m.getZ(), 40, 1.4, 0.1, 1.4, 0.2);
		}
		level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.MACE_SMASH_GROUND, SoundSource.NEUTRAL, 1.2F, 0.7F);
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		boolean broke = false;
		for (BlockPos p : BlockPos.betweenClosed(under.offset(-BREAKS, -1, -BREAKS), under.offset(BREAKS, 0, BREAKS))) {
			BlockState ice = level.getBlockState(p);
			if (p.distToCenterSqr(m.getX(), p.getY() + 0.5, m.getZ()) > (BREAKS + 0.6) * (BREAKS + 0.6) || !(ice.is(Blocks.ICE) || ice.is(Blocks.FROSTED_ICE))) {
				continue;
			}
			BlockState below = level.getBlockState(p.below());
			if (level.getFluidState(p.below()).is(FluidTags.WATER) || below.is(Blocks.ICE) || below.is(Blocks.FROSTED_ICE)) {
				level.levelEvent(2001, p, Block.getId(ice));
				level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
				broke = true;
			}
		}
		if (broke) {
			level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.4F, 0.6F);
		}
	}
}
