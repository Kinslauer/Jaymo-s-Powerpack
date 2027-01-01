package com.jaymoskingdoms;

import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The last day under a falling world, counted down by the towns' bells (Andy's pick, 2026-12-28: "bells count down the last
 * day"). Every {@link #APART} ticks of what's left each town with a bell tolls it, {@link #MOST} strokes the first time and one
 * fewer each time after, down to one just before the end. It's a toll, not the alarm: nobody runs from it. Only over the
 * Overworld, where the towns are. How long is left is Powers' to say ({@link SkyTalk#sky}): slowed or thrown back, the world is
 * that much further off, and the count waits for it. Towns that have seen one before ({@link SkyBelief}) ring as it closes in too, a day sooner.
 */
final class SkyBells {
	// ---- tuning ----
	private static final int EVERY = 20;
	/** The strokes the first time, and how much of the time left each count stands for (ticks): two hours of the last day. */
	static final int MOST = 12, APART = 2000;
	/** Between two strokes (ticks); how loud and how low. */
	private static final int STROKE = 16;
	private static final float LOUD = 3.0F, LOW = 0.7F;
	/** Only a bell with somebody this near it is tolled (blocks). */
	private static final double HEARD = 96.0;

	/** The last count tolled: {@link #MOST} + 1 before the last day, 0 while it isn't known yet (the server has only just started). */
	private static int tolled;
	/** How near it was at the last look (0: not looked yet). */
	private static int stage;

	private SkyBells() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SkyBells::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> tolled = stage = 0);
	}

	/** How many strokes there are to toll with {@code left} ticks to go. */
	static int strokes(int left) {
		return Math.clamp((left + APART - 1) / APART, 1, MOST);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || server.getPlayerList().getPlayers().isEmpty()) {
			return;
		}
		ServerLevel level = server.overworld();
		SkyTalk.Sky sky = SkyTalk.sky(level);
		int was = stage;
		stage = sky == null || !sky.falling() ? 1 : sky.stage();
		if (was == 1 && stage == 2 && SkyBelief.believed(server)) {
			toll(level, MOST);
		}
		if (sky == null || !sky.falling() || sky.stage() < 3) {
			tolled = MOST + 1;
			return;
		}
		int now = strokes(sky.left());
		if (tolled != 0 && now < tolled) {
			toll(level, now);
		}
		// (thrown back a little, it doesn't toll the same count over again)
		tolled = tolled == 0 ? now : Math.min(tolled, now);
	}

	private static void toll(ServerLevel level, int strokes) {
		Set<BlockPos> bells = new HashSet<>();
		for (Faction f : Factions.all(level.getServer())) {
			BlockPos seat = f.seat();
			if (seat == null || f.fallen() || f.type() == FactionType.BARBARIAN || !level.isLoaded(seat)
				|| level.players().stream().noneMatch(p -> p.blockPosition().closerThan(seat, HEARD))) {
				continue;
			}
			BlockPos bell = WarAlert.findBell(level, seat);
			if (bell != null) {
				bells.add(bell);
			}
		}
		for (BlockPos bell : bells) {
			for (int i = 0; i < strokes; i++) {
				ErrandScenes.later(level, 1 + i * STROKE, () -> level.playSound(null, bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, LOUD, LOW));
			}
		}
	}
}
