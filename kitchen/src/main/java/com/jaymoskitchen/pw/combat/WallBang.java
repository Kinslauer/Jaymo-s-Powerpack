package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.Shakes;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The wall bang (Andy, 2026-12-08: "add it to any knockback into a wall", after Deepwoken's wall-bang talents): anything
 * knocked back (vanilla's knockback, and our own shoves, bashes, kicks, parries, vents and heavy throws) that slams
 * sideways into a wall within {@link #FLIGHT_TICKS} takes {@link #DAMAGE} more (and {@link #PER_SPEED} for each block a
 * tick it was going), and is dazed: a player's sight blurs ({@code BoxingEvades#BLUR}) and anything else stands stunned,
 * {@link #DAZE} ticks. The block it met bursts into debris and the thud is felt nearby. Blocks aren't broken.
 * Bodies already flying for a Z Fighter's finisher keep their own slam ({@code ZFighterImpact}).
 */
public final class WallBang {
	/** How long after the knock a wall still counts (ticks), and how fast (blocks a tick, sideways) it must hit it. */
	static final int FLIGHT_TICKS = 15;
	static final double SPEED = 0.25;
	/** The bang's hurt, and how long it dazes (ticks). */
	public static final float DAMAGE = 2.0F, PER_SPEED = 4.0F, MOST = 8.0F;
	public static final int DAZE = 30;

	private static final class Flight {
		final @Nullable Entity by;
		final long from;
		Vec3 last;
		Vec3 before = Vec3.ZERO;

		Flight(@Nullable Entity by, long from, Vec3 at) {
			this.by = by;
			this.from = from;
			this.last = at;
		}
	}

	private static final Map<LivingEntity, Flight> FLYING = new IdentityHashMap<>();

	private WallBang() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> FLYING.clear());
	}

	/** {@code target} was just knocked back by {@code by} (null: by nothing living): a wall it slams into soon bangs it. */
	public static void knocked(LivingEntity target, @Nullable Entity by) {
		// a blade dug into the ground cuts the push short: no flight, no bang (GroundStab)
		if (GroundStab.knocked(target, by)) {
			return;
		}
		// (Vanilla+) only a body knocked back in one of our fights bangs on the wall
		if (target.level() instanceof ServerLevel level && target.isAlive() && !(by == target) && Fights.lands(target, by)) {
			Flight was = FLYING.get(target);
			FLYING.put(target, new Flight(by, level.getGameTime(), was != null ? was.last : target.position()));
		}
	}

	private static void tick() {
		if (FLYING.isEmpty()) {
			return;
		}
		// bang after the walk: its hurt knocks the body back, and knocked() writes to FLYING
		List<Runnable> bangs = new ArrayList<>();
		Iterator<Map.Entry<LivingEntity, Flight>> it = FLYING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<LivingEntity, Flight> entry = it.next();
			LivingEntity entity = entry.getKey();
			Flight flight = entry.getValue();
			if (entity.isRemoved() || !entity.isAlive() || !(entity.level() instanceof ServerLevel level)
				|| level.getGameTime() - flight.from > FLIGHT_TICKS) {
				it.remove();
				continue;
			}
			// read off where it went, not its motion: a player's motion lives on their own client
			Vec3 moved = entity.position().subtract(flight.last);
			Vec3 was = flight.before;
			flight.before = moved;
			flight.last = entity.position();
			double sideways = Math.sqrt(was.x * was.x + was.z * was.z);
			if (entity.horizontalCollision && sideways > SPEED && level.getGameTime() - flight.from > 0) {
				it.remove();
				Vec3 into = new Vec3(was.x, 0.0, was.z).normalize();
				bangs.add(() -> bang(level, entity, flight, into, sideways));
			}
		}
		bangs.forEach(Runnable::run);
	}

	private static void bang(ServerLevel level, LivingEntity entity, Flight flight, Vec3 into, double speed) {
		Vec3 at = entity.getBoundingBox().getCenter().add(into.scale(entity.getBbWidth() * 0.5));
		BlockState state = null;
		for (double d = 0.0; d <= 1.0 && state == null; d += 0.25) {
			BlockState here = level.getBlockState(BlockPos.containing(at.add(into.scale(d + 0.05))));
			state = here.isAir() ? null : here;
		}
		if (state != null) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, 24, 0.3, 0.4, 0.3, 0.12);
			level.playSound(null, at.x, at.y, at.z, state.getSoundType().getBreakSound(), SoundSource.PLAYERS, 1.0F, 0.6F);
		}
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 10, 0.2, 0.3, 0.2, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.55F);
		Shakes.around(level, at, 10.0, 0.4F);
		Entity by = flight.by;
		DamageSource source = by instanceof Player player ? level.damageSources().playerAttack(player)
			: by instanceof LivingEntity living ? level.damageSources().mobAttack(living) : level.damageSources().flyIntoWall();
		entity.damageCooldownTime = 0;
		// (thrown into a wall they're dazed on their feet, not laid flat by the big-hit floor)
		Bash.staggersOnly(entity);
		entity.hurtServer(level, source, Math.min(MOST, DAMAGE + PER_SPEED * (float)speed));
		if (entity instanceof ServerPlayer player) {
		} else if (!Stances.immovable(entity)) {
			com.jaymoskitchen.pw.power.darktide.DarktideStatus.stun(entity, DAZE);
		}
		Vulnerable.down(entity, DAZE);
		FieryCombat.event(entity, "stunned", DAZE);
	}
}
