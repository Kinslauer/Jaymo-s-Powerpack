package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road, mutagens: what the body side ({@link Mutagens}) asks of Jaymo's Powers' toxicity, reached by reflection so
 * Kingdoms never needs Powers (as {@link HunterLink} and {@link PowersCompat} do): the load a body holds, its tolerance, which
 * poison leans it has been taking, the hunter's eyes a first mutation earns, and three hooks Powers offers: the gauge's list
 * of mutagens ({@code Toxicity.MUTAGENS}), a soak or a fire sweating toxin out ({@code Toxicity.SWEATS}) and a longer black before
 * a wake ({@code Mortality.LONGER_BLACK}). Each is zero, empty or nothing without Powers.
 */
public final class ToxinLink {
	private static boolean looked;
	private static @Nullable MethodHandle total, harmLine, leans, earn, leanKey;

	private ToxinLink() {
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		try {
			Class<?> toxicity = Class.forName("com.jaymospowers.alchemy.toxic.Toxicity");
			total = lookup.findStatic(toxicity, "total", MethodType.methodType(int.class, Player.class));
			harmLine = lookup.findStatic(toxicity, "harmLine", MethodType.methodType(int.class, Player.class));
			leans = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.hunter.Leans"), "leans", MethodType.methodType(Map.class, Player.class));
			leanKey = lookup.findVirtual(Class.forName("com.jaymospowers.alchemy.hunter.Leans$Lean"), "id", MethodType.methodType(String.class));
			earn = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.toxic.HunterEyes"), "earn", MethodType.methodType(void.class, ServerPlayer.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			total = null;
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' toxicity; no body will mutate by toxin", e);
		}
	}

	/** Whether Powers' toxicity is there to ask. */
	public static boolean present() {
		look();
		return total != null && leans != null && earn != null;
	}

	/** The load {@code player}'s body holds, 0 to 1000 (Powers' {@code Toxicity.total}); 0 without Powers. */
	public static int total(Player player) {
		look();
		try {
			return total == null ? 0 : (int)total.invoke(player);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** The load past which {@code player}'s body is hurt (their tolerance moves it up); 750 without Powers. */
	public static int harmLine(Player player) {
		look();
		try {
			return harmLine == null ? 750 : (int)harmLine.invoke(player);
		} catch (Throwable e) {
			return 750;
		}
	}

	/** What {@code player} has been taking lately, by lean id ({@link HunterLink#LEANS}); empty entries left out; empty without Powers. */
	public static Map<String, Integer> leans(Player player) {
		look();
		Map<String, Integer> out = new HashMap<>();
		try {
			if (leans != null && leanKey != null && leans.invoke(player) instanceof Map<?, ?> taken) {
				for (Map.Entry<?, ?> e : taken.entrySet()) {
					if (e.getKey() != null && e.getValue() instanceof Integer n && n > 0) {
						out.put(((String)leanKey.invoke(e.getKey())).toLowerCase(Locale.ROOT), n);
					}
				}
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Couldn't read the leans taken: {}", e.toString());
		}
		return out;
	}

	/** Gives {@code player} the hunter's eyes for good (Powers' {@code HunterEyes.earn}); false without Powers. */
	public static boolean earnEyes(ServerPlayer player) {
		look();
		try {
			if (earn != null) {
				earn.invoke(player);
				return true;
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Couldn't give the hunter's eyes: {}", e.toString());
		}
		return false;
	}

	/** Called each second for each player sweating toxin out (a hot spring soak or a seat by a fire): Powers' {@code Toxicity.SWEATS}. */
	@SuppressWarnings("unchecked")
	static void onSweat(Consumer<ServerPlayer> sweat) {
		add("com.jaymospowers.alchemy.toxic.Toxicity", "SWEATS", sweat);
	}

	/** What the toxin gauge lists as a body's mutagens: Powers' {@code Toxicity.MUTAGENS}. */
	static void onMutagens(Function<Player, List<Component>> lines) {
		add("com.jaymospowers.alchemy.toxic.Toxicity", "MUTAGENS", lines);
	}

	/** A longer black before a wake: Powers' {@code Mortality.LONGER_BLACK}; the answer is {@code {extra ticks, vignette RGB}} or null. */
	static void onLongerBlack(Function<ServerPlayer, int @Nullable []> longer) {
		add("com.jaymospowers.core.wounds.Mortality", "LONGER_BLACK", longer);
	}

	@SuppressWarnings("unchecked")
	private static void add(String type, String field, Object hook) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			((List<Object>)Class.forName(type).getField(field).get(null)).add(hook);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' {}.{} (older Powers?)", type, field, e);
		}
	}
}
