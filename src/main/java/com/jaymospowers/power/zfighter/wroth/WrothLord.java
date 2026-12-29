package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.WreathKeepers;
import com.mojang.serialization.Codec;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * The strongest lord in the Wroth, who has Amber Dread, one of the nine sigil wreaths ({@link WreathKeepers}): the ruler of the hold that's grown
 * the furthest with the most in it. Once it's settled on them it stays while they rule, however the others grow. Beaten by a player, it's that
 * player's; killed or put out by one of their own, it goes to whoever is the strongest then. A hold a player rules is never it.
 */
final class WrothLord {
	/** On the Wroth: who has it (their id in their hold). */
	public static final AttachmentType<String> LORD = AttachmentRegistry.create(JaymosPowers.id("wroth_lord"), b -> b.persistent(Codec.STRING));

	private WrothLord() {
	}

	/** Every couple of seconds with anybody about there: settles who has it, and sees that they've got it on. */
	static void look(ServerLevel level) {
		String lord = level.getAttached(LORD);
		if (!WreathKeepers.has(level.getServer(), SigilWreath.DREAD)) {
			if (lord != null) {
				level.removeAttached(LORD);
			}
			return;
		}
		if (lord == null || !rules(WrothHolds.all(level), lord)) {
			lord = strongest(WrothHolds.all(level));
			level.setAttached(LORD, lord);
		}
		PathfinderMob body = lord == null ? null : WrothHolds.seen(lord);
		if (body != null && body.isAlive() && !WreathKeepers.wears(body)) {
			WreathKeepers.wear(body, SigilWreath.DREAD);
		}
	}

	private static boolean rules(List<WrothHolds.Hold> holds, String id) {
		return holds.stream().anyMatch(hold -> hold.rung(id) == 0);
	}

	/** The ruler, no player, of the hold that's grown the furthest, and of those the one with the most in it; null with none. */
	static @Nullable String strongest(List<WrothHolds.Hold> holds) {
		return holds.stream().filter(hold -> hold.ruler() != null && !hold.ruler().player())
			.max(Comparator.<WrothHolds.Hold>comparingInt(hold -> hold.life().step()).thenComparingInt(WrothHolds.Hold::people).thenComparingLong(hold -> hold.at().asLong()))
			.map(hold -> hold.ruler().id()).orElse(null);
	}
}
