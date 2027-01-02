package com.jaymospowers.armory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The Morning Star's build-up (the Gritshell mod's, MIT: there, holding a shield up two seconds with the Morning Star in
 * hand), on every flail now. Andy: "i'd like the morning star's flail mechanics ported to ours too". While the old fight is
 * rebuilt (2026-12-25) it is the mod's own way again: a guard held up (F, or a shield) with a flail in the main hand builds
 * the next blow up a tick at a time, and it runs
 * back down a tick at a time once let go (the mod's). At {@link #FULL} the next blow that lands is {@link #STRONG_LEAST}
 * to {@link #STRONG_MOST} as hard, and spends it; putting the flail away loses it. A Morning Star's blow that isn't
 * built up is weak ({@link MorningStarItem#weak}).
 */
public final class FlailBuildUp {
	/** Ticks of guard for a full build-up (the mod's 2 s), and what a built-up blow does (the mod's x1.5-2). */
	public static final int FULL = 40;
	public static final float STRONG_LEAST = 1.5F, STRONG_MOST = 2.0F;

	private static final Map<UUID, Integer> BUILT = new HashMap<>();

	private FlailBuildUp() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(FlailBuildUp::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> BUILT.remove(handler.player.getUUID()));
	}

	/** How far {@code player}'s next blow is built up (ticks, up to {@link #FULL}). */
	public static int built(ServerPlayer player) {
		return BUILT.getOrDefault(player.getUUID(), 0);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ItemStack main = player.getMainHandItem();
			if (!Lash.isFlail(main)) {
				BUILT.remove(player.getUUID());
				continue;
			}
			int was = built(player);
			int now = player.isBlocking() || com.jaymospowers.fight.Guard.guards(player) ? Math.min(FULL, was + 1) : Math.max(0, was - 1);
			if (now == FULL && was < FULL) {
				// full: a rattle of the chain, for the one holding it
				player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), MorningStars.CHAIN, SoundSource.PLAYERS, 0.6F, 1.3F);
			}
			if (now == 0) {
				BUILT.remove(player.getUUID());
			} else {
				BUILT.put(player.getUUID(), now);
			}
		}
	}

	/** Every blow a flail's head lands ({@code Lash#strike}): built up (and spending it), or, from a Morning Star, weak. */
	static float adjust(ServerPlayer player, LivingEntity victim, float damage) {
		ItemStack main = player.getMainHandItem();
		if (!Lash.isFlail(main)) {
			return damage;
		}
		boolean full = built(player) >= FULL;
		BUILT.remove(player.getUUID());
		if (full) {
			return damage * Mth.lerp(player.getRandom().nextFloat(), STRONG_LEAST, STRONG_MOST);
		}
		return MorningStarItem.is(main) ? damage * MorningStarItem.weak(player, victim) : damage;
	}
}
