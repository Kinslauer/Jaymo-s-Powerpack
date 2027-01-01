package com.jaymoskingdoms;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * People stop laughing (Andy's Sky-watchers picks, 2026-12-30). Once a world has fallen at ours and it's over, however it ended, the towns
 * believe the ones who watch the sky, for good:
 * <ul>
 * <li>nobody makes a joke of a stargazer pointing at one ({@link SkyCriers}), and the stargazer says so ({@link SkyWatchers});</li>
 * <li>while there's one to be seen, one in {@link #ONE_IN} of the townsfolk near you stays up the first half of the night to look at it;</li>
 * <li>they get ready sooner: the bells ring as it closes in ({@link SkyBells}) and not only on its last day, the great gun is mended and has
 * {@link #METAL} pieces of star metal put in it, and those out of doors begin to go in before the last day comes.</li>
 * </ul>
 */
public final class SkyBelief {
	// ---- tuning ----
	private static final int EVERY = 10, LOOK_EVERY = 100, CALL_EVERY = 300;
	/** Who stays up: one in so many, this near a player, this many near each; they stand no farther than this from where they were, and are let go this far from everybody (blocks). */
	static final int ONE_IN = 3;
	private static final double WITHIN = 40.0, LEFT = 72.0;
	private static final int MOST = 6, AROUND = 8;
	/** From when to when in the day (ticks). */
	static final int UP_FROM = 12500, UP_TO = 19000;
	/** One of them says something about once in so many looks. */
	private static final int SAYS = 90;
	static final int LINES = 4;
	private static final double SPEECH = 16.0;
	/** What the town has put by for the great gun, and how near it somebody is who did it (blocks). */
	static final int METAL = 3;
	private static final double BY_THE_GUN = 48.0;
	/** They begin to go in with this long left (ticks of play), those this near a player, a few at a time, and stay in this long. */
	private static final int GO_IN = 36000, AT_A_TIME = 3, STAY_IN = 2400;
	private static final String K = "speech.jaymoskingdoms.sky_belief.";

	/** On the Overworld: one has fallen at ours and it's over; and the great gun has been seen to for the one that's falling. */
	static final AttachmentType<Boolean> BELIEVED = AttachmentRegistry.create(JaymosKingdoms.id("sky_believed"), b -> b.persistent(Codec.BOOL));
	static final AttachmentType<Boolean> READY = AttachmentRegistry.create(JaymosKingdoms.id("sky_gun_ready"), b -> b.persistent(Codec.BOOL));

	/** Those who are staying up, and where each stands to look. */
	private static final Map<UUID, BlockPos> UP = new HashMap<>();

	private SkyBelief() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("sky belief attachments: {} {}", BELIEVED, READY);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> UP.clear());
	}

	static boolean believed(MinecraftServer server) {
		return Boolean.TRUE.equals(Factions.level(server).getAttached(BELIEVED));
	}

	/** {@code v} is staying up to look. */
	static boolean up(Villager v) {
		return UP.containsKey(v.getUUID());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (!UP.isEmpty()) {
			looking(level);
		}
		if (server.getTickCount() % LOOK_EVERY != 0 || level.players().isEmpty() || !SkyWord.ready()) {
			return;
		}
		if (!believed(server)) {
			if (!level.hasAttached(BELIEVED) && SkyWord.ended(server).stream().anyMatch(e -> e.target() == SkyWord.HOME)) {
				level.setAttached(BELIEVED, true);
				Post.news(server, Component.translatable("news.jaymoskingdoms.sky_belief." + level.getRandom().nextInt(2)));
			}
			return;
		}
		if (!PowersCompat.worldFalling(server)) {
			level.removeAttached(READY);
			return;
		}
		List<SkyWord.Fall> falls = SkyWord.falls(server);
		SkyWord.Fall home = falls.stream().filter(SkyWord.Fall::home).findFirst().orElse(null);
		if (home == null) {
			level.removeAttached(READY);
		} else {
			if (home.stage() >= 2 && !level.hasAttached(READY)) {
				ready(level);
			}
			if (home.left() < GO_IN && server.getTickCount() % CALL_EVERY == 0) {
				for (ServerPlayer player : level.players()) {
					callIn(level, player.blockPosition(), WITHIN, AT_A_TIME);
				}
			}
		}
		// (nobody stands about under one on its last day)
		if (!falls.isEmpty() && (home == null || home.stage() < 3) && hour(level) && !level.isRaining()) {
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					staysUp(level, player);
				}
			}
		}
	}

	// ---- staying up ------------------------------------------------------------------------------------------------------

	private static boolean hour(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), (long)SkyWord.DAY);
		return t >= UP_FROM && t < UP_TO;
	}

	/** Whether {@code v} is one of those who would: the same ones each night. */
	static boolean would(Villager v) {
		return Math.floorMod(v.getUUID().hashCode() >> 3, ONE_IN) == 0;
	}

	/** One more of those near {@code player} stays up, if there are few enough about. */
	private static void staysUp(ServerLevel level, ServerPlayer player) {
		AABB near = player.getBoundingBox().inflate(WITHIN, 16.0, WITHIN);
		int about = 0;
		Villager next = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, near, v -> FirstSkyScene.townsperson(v) && would(v))) {
			if (up(v)) {
				about++;
			} else if (next == null && Approaches.free(v) && !Frights.scared(v.getUUID()) && !HermitGunner.is(v)) {
				next = v;
			}
		}
		BlockPos spot = next == null || about >= MOST ? null : spot(level, next.blockPosition());
		if (spot != null) {
			stayUp(next, spot);
		}
	}

	static void stayUp(Villager v, BlockPos spot) {
		// (they may have been on their way in already)
		Frights.calm(v.getUUID());
		UP.put(v.getUUID(), spot);
	}

	/** Somewhere to stand by {@code at} with the sky over it, or null. */
	private static @Nullable BlockPos spot(ServerLevel level, BlockPos at) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 8; i++) {
			BlockPos spot = Construction.standable(level, at.offset(random.nextInt(2 * AROUND + 1) - AROUND, 0, random.nextInt(2 * AROUND + 1) - AROUND), 1);
			if (level.canSeeSky(spot.above()) && Math.abs(spot.getY() - at.getY()) <= 4 && level.getFluidState(spot).isEmpty()) {
				return spot;
			}
		}
		return null;
	}

	private static void looking(ServerLevel level) {
		boolean on = hour(level) && !level.isRaining() && PowersCompat.worldFalling(level.getServer());
		double[] way = on ? PowersCompat.skyLook(level.getServer()) : null;
		for (Iterator<Map.Entry<UUID, BlockPos>> it = UP.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, BlockPos> e = it.next();
			if (!on || !(level.getEntity(e.getKey()) instanceof Villager v) || !Approaches.free(v) || Frights.scared(e.getKey()) || level.getNearestPlayer(v, LEFT) == null) {
				it.remove();
				continue;
			}
			Vec3 spot = Vec3.atBottomCenterOf(e.getValue());
			if (v.position().distanceTo(spot) > 2.0) {
				Shadowers.walk(v, e.getValue(), 0.5F);
				continue;
			}
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
			Vec3 to = way == null ? new Vec3(4.0, 10.0, 0.0) : new Vec3(way[0], way[1], way[2]).scale(16.0);
			v.getLookControl().setLookAt(v.getX() + to.x, v.getEyeY() + to.y, v.getZ() + to.z);
			if (v.getRandom().nextInt(SAYS) == 0) {
				Speech.say(level, v, Component.translatable(K + "up." + v.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH);
			}
		}
	}

	// ---- getting ready ---------------------------------------------------------------------------------------------------

	/** The great gun is mended, and what the town has put by goes in it: once a fall, by whoever's near. */
	private static void ready(ServerLevel level) {
		MinecraftServer server = level.getServer();
		BlockPos gun = PowersCompat.gunStands(server);
		if (gun == null || !level.isLoaded(gun)) {
			return;
		}
		Villager by = level.getEntitiesOfClass(Villager.class, new AABB(gun).inflate(BY_THE_GUN), v -> FirstSkyScene.townsperson(v) && !v.isSleeping()).stream()
			.min(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(gun)))).orElse(null);
		if (by == null) {
			return;
		}
		level.setAttached(READY, true);
		PowersCompat.gunMended(server, 100.0F);
		for (int i = 0; i < METAL; i++) {
			PowersCompat.gunFed(server, null);
		}
		Speech.say(level, by, Component.translatable(K + "gun." + by.getRandom().nextInt(2)), Speech.WHITE, SPEECH * 2.0);
	}

	/** Up to {@code most} of the townsfolk out under the sky within {@code range} of {@code at} go in under a roof, and stay a while. How many did. */
	static int callIn(ServerLevel level, BlockPos at, double range, int most) {
		long now = level.getGameTime();
		int in = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at).inflate(range, 24.0, range), v -> FirstSkyScene.townsperson(v) && Approaches.free(v)
			&& !Temperaments.fearless(v) && !Frights.afraid(v.getUUID()) && !LastHour.has(level, v) && !HermitGunner.is(v) && level.canSeeSky(v.blockPosition().above()))) {
			if (in >= most) {
				break;
			}
			BlockPos to = TakeCover.roof(level, v, now);
			if (to != null) {
				UP.remove(v.getUUID());
				Frights.cover(level, v, to, now + STAY_IN, true);
				in++;
			}
		}
		return in;
	}

	/** An operator's {@code /skywatch believed}: the towns believe it from now on, or (again) they don't. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("believed").executes(c -> {
			ServerLevel level = Factions.level(c.getSource().getServer());
			boolean now = !believed(c.getSource().getServer());
			level.setAttached(BELIEVED, now);
			c.getSource().sendSuccess(() -> Component.translatable("commands.jaymoskingdoms.skywatch.believed." + now), true);
			return now ? 1 : 0;
		});
	}
}
