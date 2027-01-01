package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.PowersCompat;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Training pays off in your sleep (Andy, 2026-12-26: "every training method should only give gains while you sleep ... goes for
 * everyone that can benefit"): what practice of ours earns is put by in Jaymo's Powers' {@code core.Rested}, a day's worth of each at
 * the most, and comes on waking from a night's sleep. Without Powers (or with an older one) it comes at once, as it always did.
 */
public final class Slept {
	private static final Map<String, BiConsumer<ServerPlayer, Map.Entry<String, Float>>> PAYS = new HashMap<>();

	private Slept() {
	}

	/** A sort of training: at most {@code most} of each {@code id/which} waits, in {@code whole} points or not; {@code pays} gets the which and how much. */
	public static void kind(String id, float most, boolean whole, BiConsumer<ServerPlayer, Map.Entry<String, Float>> pays) {
		PAYS.put(id, pays);
		PowersCompat.restedKind("kingdoms_" + id, most, whole, pays);
	}

	/** {@code amount} of {@code id/which} for {@code player}, with their next night's sleep. */
	public static void bank(ServerPlayer player, String id, String which, float amount) {
		if (amount > 0.0F && !PowersCompat.restedBank(player, "kingdoms_" + id + "/" + which, amount)) {
			PAYS.get(id).accept(player, Map.entry(which, amount));
		}
	}

	/** How much of {@code id/which} waits for {@code player}'s next night's sleep. Either side. */
	public static float waiting(Player player, String id, String which) {
		return PowersCompat.restedWaiting(player, "kingdoms_" + id + "/" + which);
	}
}
