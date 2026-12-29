package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.chrono.ChronoFx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (Andy, 2026-12-18) Sneak+B's leap winds up: for {@link #WIND_TICKS} (3 s) time runs backwards round the Chrono (a
 * tape-rewind under rising chimes, {@link #REWIND}) while gold motes spill from them, few at first and more and more
 * as the wind-up runs. Each mote hangs where it fell, so the Chrono can run (sprint, Overclock, anything) to lay a
 * trail over a bigger area. When the 3 s are up, every living thing within {@link #REACH} blocks of any mote (players,
 * villagers, animals, monsters) leaps with them, forward into the future or, from it, home; each lands round the
 * Chrono in the same spread it stood in. Sneak+B again lets it go: nothing leaps and no recharge is spent. Everyone near
 * sees the motes and hears the rewind, so they can step in or run out. The Overclock wormhole's leap is unchanged.
 * Andy's answers: https://claude.ai/artifact/1ndbdNkNSXz9KVvfKFf5gx.
 */
public final class FutureWindUp {
	/** How long the wind-up runs before the leap (ticks). */
	static final int WIND_TICKS = 60;
	/** How close to a mote (blocks) counts as inside. */
	static final double REACH = 2.5;
	/** Motes dropped a tick at the start and at the end (it ramps between). */
	static final double MOTES_FIRST = 0.5, MOTES_LAST = 6.0;
	/** Most motes one wind-up holds (a running speedster would lay thousands otherwise). */
	static final int MOTES_MAX = 600;
	/** Each mote is drawn again every this many ticks so it seems to hang where it fell. */
	static final int REDRAW = 8;
	/** How far round the Chrono a mote may fall (blocks out, and up from the feet). */
	static final double SPILL = 1.2, SPILL_UP = 2.0;
	/** How far up and down a landing spot is looked for before the ground's top is used (blocks). */
	static final int LAND_SEARCH = 6;
	static final int GOLD = 0xF2C14E;
	/** A CC0 tape rewind (Freesound 329715 by Ornitorrinco), cut to 3 s and sped up toward its end. */
	static final SoundEvent REWIND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("chrono.leap_rewind"));

	private static final ParticleOptions MOTE = MagicFx.mote(GOLD, 1.4F);
	private static final Map<UUID, Wind> WINDS = new HashMap<>();

	private static final class Wind {
		final ResourceKey<Level> dimension;
		final List<Vec3> motes = new ArrayList<>();
		int age;
		double owed;

		Wind(ResourceKey<Level> dimension) {
			this.dimension = dimension;
		}
	}

	private FutureWindUp() {
	}

	static void clear() {
		WINDS.clear();
	}

	/** Whether {@code player} is winding a leap up. */
	public static boolean winding(ServerPlayer player) {
		return WINDS.containsKey(player.getUUID());
	}

	/** Starts the wind-up (call {@link Future#allowed} first). */
	static void start(ServerPlayer player) {
		WINDS.put(player.getUUID(), new Wind(player.level().dimension()));
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), REWIND, SoundSource.PLAYERS, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.winding").withStyle(ChatFormatting.GOLD));
	}

	/** Sneak+B again: let it go. Nothing leaps, no recharge. */
	static void cancel(ServerPlayer player) {
		Wind wind = WINDS.remove(player.getUUID());
		if (wind == null) {
			return;
		}
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 0.6F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.let_go").withStyle(ChatFormatting.GOLD));
		// the motes fade by themselves; the rewind is cut short for everyone who hears it
		stopRewind(level, player.position());
	}

	private static void stopRewind(ServerLevel level, Vec3 at) {
		var packet = new net.minecraft.network.protocol.game.ClientboundStopSoundPacket(REWIND.location(), SoundSource.PLAYERS);
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(at) < 48.0 * 48.0) {
				p.connection.send(packet);
			}
		}
	}

	static void tick(MinecraftServer server) {
		if (WINDS.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Wind>> it = WINDS.entrySet().iterator();
		List<Map.Entry<ServerPlayer, Wind>> due = new ArrayList<>();
		while (it.hasNext()) {
			Map.Entry<UUID, Wind> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Wind wind = e.getValue();
			if (player == null || !player.isAlive() || player.isSpectator() || player.level().dimension() != wind.dimension
				|| com.jaymospowers.core.wounds.Downed.isDowned(player)) {
				if (player != null) {
					stopRewind(player.level(), player.position());
				}
				it.remove();
				continue;
			}
			step(player, wind);
			if (wind.age >= WIND_TICKS) {
				it.remove();
				due.add(Map.entry(player, wind));
			}
		}
		// leaps after the loop: they move players, which may touch the map
		for (Map.Entry<ServerPlayer, Wind> e : due) {
			leap(e.getKey(), e.getValue());
		}
	}

	private static void step(ServerPlayer player, Wind wind) {
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		float t = wind.age / (float) WIND_TICKS;
		// more and more motes as it runs
		wind.owed += MOTES_FIRST + (MOTES_LAST - MOTES_FIRST) * t * t;
		int style = ChronoFx.style(player);
		while (wind.owed >= 1.0) {
			wind.owed -= 1.0;
			if (wind.motes.size() >= MOTES_MAX) {
				wind.motes.remove(random.nextInt(wind.motes.size()));
			}
			Vec3 at = player.position().add((random.nextDouble() - 0.5) * 2.0 * SPILL, random.nextDouble() * SPILL_UP,
				(random.nextDouble() - 0.5) * 2.0 * SPILL);
			wind.motes.add(at);
			// a new one falls in with a spark
			ChronoFx.particles(level, style, MagicFx.LIGHT, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		// the ones already fallen hang where they are
		List<Vec3> motes = wind.motes;
		for (int i = (wind.age % REDRAW); i < motes.size(); i += REDRAW) {
			Vec3 m = motes.get(i);
			ChronoFx.particles(level, style, MOTE, m.x, m.y, m.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		// rising chimes over the rewind, faster and higher toward the leap
		int every = Math.max(2, Math.round(10 - 8 * t));
		if (wind.age % every == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
				0.35F + 0.5F * t, 0.6F + 1.3F * t);
		}
		if (wind.age % 20 == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS,
				0.25F + 0.3F * t, 1.6F - 0.6F * t);
		}
		wind.age++;
	}

	/** Every living thing within {@link #REACH} of a mote. The leader is always first. */
	private static List<LivingEntity> inside(ServerPlayer leader, Wind wind) {
		List<LivingEntity> list = new ArrayList<>();
		list.add(leader);
		if (wind.motes.isEmpty()) {
			return list;
		}
		AABB box = null;
		for (Vec3 m : wind.motes) {
			AABB b = new AABB(m, m);
			box = box == null ? b : box.minmax(b);
		}
		box = box.inflate(REACH + 1.0);
		double reach2 = REACH * REACH;
		for (LivingEntity e : leader.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != leader && e.isAlive() && !e.isSpectator())) {
			if (e instanceof ServerPlayer p && com.jaymospowers.power.chrono.ChronoWormhole.inTrip(p)) {
				continue;
			}
			Vec3 mid = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0);
			for (Vec3 m : wind.motes) {
				if (m.distanceToSqr(mid) <= reach2) {
					list.add(e);
					break;
				}
			}
		}
		return list;
	}

	private static void leap(ServerPlayer leader, Wind wind) {
		List<LivingEntity> going = inside(leader, wind);
		Vec3 from = leader.position();
		boolean home = leader.level().dimension() == Future.FUTURE;
		ServerLevel origin = leader.level();
		// the leader first (it sets where everyone else lands)
		if (home) {
			Future.goBack(leader);
		} else {
			Future.goForward(leader, 0, 1);
		}
		long now = leader.level().getServer().getTickCount();
		Future.recharge(leader, now);
		if (leader.level() == origin) {
			// the leap didn't go (the future isn't there): nobody else moves
			return;
		}
		com.jaymospowers.power.zfighter.incursion.Footprint.leave(leader, com.jaymospowers.power.zfighter.incursion.Footprint.Kind.WORMHOLE);
		ServerLevel to = leader.level();
		Vec3 land = leader.position();
		for (int i = 1; i < going.size(); i++) {
			LivingEntity e = going.get(i);
			if (!e.isAlive() || e.level() != origin) {
				continue;
			}
			Vec3 at = spot(to, land.add(e.position().subtract(from)), land);
			if (e.isPassenger()) {
				e.stopRiding();
			}
			if (e instanceof ServerPlayer p) {
				if (home) {
					p.removeAttached(Future.RETURN);
					p.removeAttached(Future.STRANDED);
				} else {
					p.setAttached(Future.RETURN, new Future.Return(origin.dimension(), p.position(), p.getYRot(), p.getXRot()));
				}
				Future.burst(origin, p.position());
				p.teleportTo(to, at.x, at.y, at.z, Set.of(), p.getYRot(), p.getXRot(), true);
				Future.burst(to, at);
				p.sendOverlayMessage(Component.translatable(home ? "message.jaymospowers.future.returned" : "message.jaymospowers.future.arrived")
					.withStyle(ChatFormatting.GOLD));
			} else {
				origin.sendParticles(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(),
					12, 0.3, e.getBbHeight() * 0.4, 0.3, 0.05);
				e.teleportTo(to, at.x, at.y, at.z, Set.of(), e.getYRot(), e.getXRot(), false);
			}
		}
	}

	/**
	 * Where someone who stood {@code want} (the leader's spread kept) lands: the nearest spot with room to stand within
	 * {@link #LAND_SEARCH} blocks up or down, else the ground's top there, else beside the leader if that column isn't loaded.
	 */
	private static Vec3 spot(ServerLevel level, Vec3 want, Vec3 leader) {
		int x = (int) Math.floor(want.x), z = (int) Math.floor(want.z);
		if (!level.getWorldBorder().isWithinBounds(x, z)) {
			return leader;
		}
		level.getChunk(x >> 4, z >> 4);
		int y0 = (int) Math.floor(want.y);
		for (int d = 0; d <= LAND_SEARCH; d++) {
			for (int s = 0; s < (d == 0 ? 1 : 2); s++) {
				int y = s == 0 ? y0 + d : y0 - d;
				if (standable(level, new BlockPos(x, y, z))) {
					return new Vec3(want.x, y, want.z);
				}
			}
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		return top > level.getMinY() ? new Vec3(want.x, top, want.z) : leader;
	}

	private static boolean standable(ServerLevel level, BlockPos feet) {
		return level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)
			&& level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
			&& level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
			&& level.getFluidState(feet).isEmpty();
	}
}
