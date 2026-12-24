package com.jaymospowers.core;

import com.jaymospowers.api.Power;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.xenoform.XenoformPower;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The blood that never takes a power (Andy's picks, 2026-12-24): whoever is born with Jaymo's Kingdoms' Solmeri blood has
 * Gravitas, their golden arms, and nothing else of the kind, ever. They do not count it a lack: they scoff at anyone who would
 * call what other people have "power" at all (Andy, 2026-12-24), and say so when asked ({@code SolmereTalk}).
 * <ul>
 * <li><b>Nothing comes.</b> No awakening counts down, no affinity is offered, no calling, deed or dream reaches them
 * ({@link Powers} skips them as it skips one who gave a power up). Whatever would still hand them a power (a sealed phial, a
 * tuning fork, a wish, a trade) is turned away with a line ({@link #tell}), and an item is not used up.</li>
 * <li><b>But the band.</b> The Xeno-Band still closes on them ({@link #band}): Xenoform is the one power they can have, and only
 * from the band itself, never from a dream or a calling.</li>
 * <li><b>Symbiotes</b> still bond with them, as with anyone without the Web power; the Web itself never comes (the goo's mark
 * is a calling, and callings never reach them).</li>
 * <li>A gamemaster's {@code /power set} and the test unlock still give anything ({@link #bypassed}).</li>
 * </ul>
 * Kingdoms keeps Valor from them in its own {@code Valor.unbound}. A player who wins the Solmeri throne without being born to
 * the blood keeps whatever power they had: the blood is only theirs from their next life.
 */
public final class HeavyBlood {
	// ---- tuning ----
	/** Ticks between two of the refusal's lines to the same player. */
	static final int TELL_EVERY = 100;

	private static final Map<UUID, Integer> TOLD = new ConcurrentHashMap<>();
	private static int bypass, band;

	private HeavyBlood() {
	}

	/** Whether {@code player} was born to a blood that takes no power (the Solmeri). Works on both sides. */
	public static boolean is(Player player) {
		return KingdomsCompat.solmeriBlood(player);
	}

	/** Whether {@code power} is kept from {@code player}: their blood takes none, and this is not the band or a gamemaster. */
	public static boolean refuses(Player player, @Nullable Power power) {
		if (power == null || bypass > 0 || !is(player)) {
			return false;
		}
		return !(band > 0 && power == XenoformPower.INSTANCE);
	}

	/** {@link #refuses}, and if so the line that says so ({@link #tell}). */
	public static boolean refusesTold(ServerPlayer player, @Nullable Power power) {
		if (!refuses(player, power)) {
			return false;
		}
		tell(player);
		return true;
	}

	/** The line on the action bar: the blood will have none of it (at most once in {@link #TELL_EVERY} ticks). */
	public static void tell(ServerPlayer player) {
		int now = player.level().getServer().getTickCount();
		Integer last = TOLD.get(player.getUUID());
		if (last != null && now - last < TELL_EVERY && now >= last) {
			return;
		}
		TOLD.put(player.getUUID(), now);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.heavy_blood.refused").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
	}

	/** Runs {@code give} as a gamemaster's hand: the blood does not stop it. */
	public static void bypassed(Runnable give) {
		bypass++;
		try {
			give.run();
		} finally {
			bypass--;
		}
	}

	/** Runs {@code give} as the Xeno-Band closing: Xenoform gets through the blood. */
	public static void band(Runnable give) {
		band++;
		try {
			give.run();
		} finally {
			band--;
		}
	}
}
