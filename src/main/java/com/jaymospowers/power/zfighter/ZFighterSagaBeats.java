package com.jaymospowers.power.zfighter;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Where each saga step's beat is played (Andy's Z Fighter beat sheet, rows A, K and H), whether the saga is told as a
 * Kingdoms tale or runs alone: as a step opens ({@link #opened}), while it's open ({@link #watch}, every
 * {@link ZFighterSagas#SCAN_TICKS}) and as it's done ({@link #done}). The beats themselves are {@link ZFighterAshes}
 * (the first saga), {@link ZFighterSkyBeats} (the second) and {@link ZFighterCrown} (the third). Also a small clock for
 * their scenes ({@link #later}).
 */
final class ZFighterSagaBeats {
	private record Later(long at, Runnable run) {
	}

	private static final List<Later> LATER = new ArrayList<>();
	private static long now;

	private ZFighterSagaBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterSagaBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LATER.clear());
		ZFighterAshes.init();
		ZFighterSkyBeats.init();
		ZFighterCrown.init();
		ZFighterRival.init();
	}

	/** Runs {@code run} in {@code ticks} (a scene's next moment). Not kept over a restart. */
	static void later(int ticks, Runnable run) {
		LATER.add(new Later(now + Math.max(1, ticks), run));
	}

	private static void tick(MinecraftServer server) {
		now = server.overworld().getGameTime();
		if (LATER.isEmpty()) {
			return;
		}
		List<Later> due = new ArrayList<>();
		LATER.removeIf(l -> {
			if (l.at() <= now) {
				due.add(l);
				return true;
			}
			return false;
		});
		for (Later l : due) {
			l.run().run();
		}
	}

	/** {@code sound} where {@code player} stands, heard by them alone. */
	static void hear(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, net.minecraft.sounds.SoundSource source, float volume, float pitch) {
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
			net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source, player.getX(), player.getY(), player.getZ(), volume,
			pitch, player.getRandom().nextLong()));
	}

	/** A step has just opened. */
	static void opened(ServerPlayer player, ZFighterSagas.Data data, ZFighterSagas.Step step) {
		switch (ZFighterSagas.key(data.saga()) + data.step()) {
			// (A3) someone came to the shrine before you: a cloth tied to a post, footprints round the stone
			case "ashes2" -> ZFighterAshes.traces(player);
			default -> {
			}
		}
	}

	/** A step is open (every {@link ZFighterSagas#SCAN_TICKS}). */
	static void watch(ServerPlayer player, ZFighterSagas.Data data, ZFighterSagas.Step step) {
		String saga = ZFighterSagas.key(data.saga());
		if (saga.equals("ashes") && data.step() == 2) {
			ZFighterAshes.footprints(player);
		} else if (saga.equals("crown") && data.step() >= 1 && data.step() <= 3) {
			// (H2) sky-glass sings to amethyst: amethyst near you chimes
			ZFighterCrown.chime(player);
		}
	}

	/** A step is done ({@code giver}: who it was done with, or null), before the next opens. */
	static void done(ServerPlayer player, ZFighterSagas.Data data, ZFighterSagas.Step step, @Nullable Entity giver) {
		switch (ZFighterSagas.key(data.saga()) + data.step()) {
			// (A3) the stone hums, the camera goes round it, and standing where the sky fell you can fly (Andy's note)
			case "ashes2" -> ZFighterAshes.stoneHums(player);
			// (H2) the master makes the ward in front of you
			case "crown1" -> ZFighterCrown.ward(player, giver);
			default -> {
			}
		}
	}
}
