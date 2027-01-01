package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.player.faith.Patrons;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Purity (Andy's pick E13, 2026-12-03, after Fable II's purity and corruption): how you live wears on how you look.
 * A small hidden meter of its own (0 to {@link #MOST}, everyone starting pure), apart from {@link Karma}: it never reaches
 * the spirits or the patrons. It shows only on your face (a coarser look in three stages, {@link KarmaMarks}) and in how
 * attractive folk find you ({@link Opinions}).
 * <ul>
 * <li>Worn down by getting drunk more than once a day ({@link #DRINK} a bout past the first, Jaymo's Kitchen's
 * drunkenness), courting someone else while you're married ({@link #CHEAT} a flirt or a kiss, once a villager a day),
 * and keeping more than one lover ({@link #LOVERS} a day for each past the first: anyone you've kissed in the last
 * {@link #LOVER_DAYS} days). High rent comes with the landlord's rent (pick A13, the last wave).</li>
 * <li>Restored by clean days ({@link #CLEAN} each day after a day with nothing wearing at it) and by keeping your faith's
 * tenets: sworn to a patron, every day with none of their commandments broken the day before restores
 * {@link #FAITH} more (Andy: "Adhering to your faith's tenets").</li>
 * </ul>
 * Meat against plain food (Fable II's) was left out, as picked. Ops read it with {@code /kingdom karma} (it's listed there).
 */
public final class Purity {
	// ---- tuning ----------------------------------------------------------------------------------------------------
	/** The purest; where everyone starts. */
	public static final float MOST = 100.0F;
	/** Drunk at least this many of Kitchen's drunk points counts as drunk (Kitchen's own "drunk", past tipsy). */
	static final int DRUNK_FROM = 4;
	/** Purity lost: a second (or later) drunken bout in a day; a flirt or kiss while married to someone else; each lover past the first, a day. */
	static final float DRINK = 6.0F, CHEAT = 8.0F, LOVERS = 3.0F;
	/** Purity back: each clean day; each day keeping a sworn patron's commandments. */
	static final float CLEAN = 3.0F, FAITH = 3.0F;
	/** Someone kissed this many days ago or less is a lover still. */
	static final int LOVER_DAYS = 14;
	/** How often (ticks) each player is looked at. */
	static final int EVERY = 200;

	/**
	 * A player's purity: {@code purity} (0 to {@link #MOST}); {@code soiled}, the last day something wore at it;
	 * {@code settled}, the last day the days were counted; {@code drinkDay} and {@code bouts}, today's drunken bouts and
	 * {@code drunk}, whether they were drunk when last looked at; {@code lovers}, each one kissed (id) to the day of it;
	 * {@code courted}, each one courted while married to the day it last counted.
	 */
	public record State(float purity, long soiled, long settled, long drinkDay, int bouts, boolean drunk, Map<String, Long> lovers,
		Map<String, Long> courted) {
		public static final State FRESH = new State(MOST, -1L, -1L, -1L, 0, false, Map.of(), Map.of());
		public static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.optionalFieldOf("purity", MOST).forGetter(State::purity),
			Codec.LONG.optionalFieldOf("soiled", -1L).forGetter(State::soiled),
			Codec.LONG.optionalFieldOf("settled", -1L).forGetter(State::settled),
			Codec.LONG.optionalFieldOf("drink_day", -1L).forGetter(State::drinkDay),
			Codec.INT.optionalFieldOf("bouts", 0).forGetter(State::bouts),
			Codec.BOOL.optionalFieldOf("drunk", false).forGetter(State::drunk),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("lovers", Map.of()).forGetter(State::lovers),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("courted", Map.of()).forGetter(State::courted)).apply(i, State::new));

		State worn(float by, long day) {
			return new State(Math.clamp(this.purity - by, 0.0F, MOST), day, this.settled, this.drinkDay, this.bouts, this.drunk, this.lovers, this.courted);
		}
	}

	/** Saved, kept through death, never synced (only its stage shows, through {@link KarmaMarks}). */
	public static final AttachmentType<State> PURITY = AttachmentRegistry.create(JaymosKingdoms.id("purity"),
		builder -> builder.persistent(State.CODEC).copyOnDeath());

	private Purity() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("purity attachment: {}", PURITY);
		ServerTickEvents.END_SERVER_TICK.register(Purity::tick);
	}

	public static State state(Player player) {
		return player.getAttachedOrElse(PURITY, State.FRESH);
	}

	/** {@code player}'s purity, 0 to {@link #MOST}. */
	public static float purity(Player player) {
		return state(player).purity();
	}

	private static boolean judged(Player player) {
		return player instanceof ServerPlayer sp && !sp.isCreative() && !sp.isSpectator();
	}

	private static long today(ServerPlayer player) {
		return Karma.today(player);
	}

	/**
	 * (MCA's talk, {@code McaDialogueMixin}) {@code player} flirted with or kissed ({@code act}) {@code who}, however it went.
	 * A kiss makes them a lover; either, while married to someone else, is courting behind their back.
	 */
	public static void courted(LivingEntity who, ServerPlayer player, String act) {
		if (!judged(player) || !act.equals("flirt") && !act.equals("kiss")) {
			return;
		}
		State s = state(player);
		long today = today(player);
		String id = who.getUUID().toString();
		Map<String, Long> lovers = s.lovers();
		if (act.equals("kiss")) {
			lovers = new HashMap<>(lovers);
			lovers.put(id, today);
			// (old flames forgotten)
			lovers.values().removeIf(day -> today - day > LOVER_DAYS);
		}
		Map<String, Long> courted = s.courted();
		float worn = 0.0F;
		UUID spouse = McaCompat.spouse(player);
		if (spouse != null && !spouse.equals(who.getUUID()) && !Long.valueOf(today).equals(courted.get(id))) {
			courted = new HashMap<>(courted);
			courted.put(id, today);
			courted.values().removeIf(day -> today - day > LOVER_DAYS);
			worn = CHEAT;
			JaymosKingdoms.LOGGER.debug("{} courted {} while married (purity -{})", player.getGameProfile().name(), who.getName().getString(), CHEAT);
		}
		State next = new State(s.purity(), s.soiled(), s.settled(), s.drinkDay(), s.bouts(), s.drunk(), Map.copyOf(lovers), Map.copyOf(courted));
		player.setAttached(PURITY, worn > 0.0F ? next.worn(worn, today) : next);
	}

	/** (Landlord) High rent wears at a landlord: {@code by} points, the week's worth for the tenants who paid it. */
	static void landlord(ServerPlayer player, float by) {
		if (!judged(player) || by <= 0.0F) {
			return;
		}
		player.setAttached(PURITY, state(player).worn(by, today(player)));
		JaymosKingdoms.LOGGER.debug("{} took high rent (purity -{})", player.getGameProfile().name(), by);
	}

	// ---- every so often ------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long tick = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((tick + player.getId() * 7L) % EVERY != 0L || !judged(player)) {
				continue;
			}
			State s = state(player);
			long today = today(player);
			s = drink(player, s, today);
			s = days(player, s, today);
			if (!s.equals(state(player))) {
				player.setAttached(PURITY, s);
			}
		}
	}

	/** A new drunken bout: past the first of the day, it wears at them. */
	private static State drink(ServerPlayer player, State s, long today) {
		boolean drunk = KitchenCompat.drunk(player, DRUNK_FROM);
		if (drunk == s.drunk()) {
			return s;
		}
		if (!drunk) {
			return new State(s.purity(), s.soiled(), s.settled(), s.drinkDay(), s.bouts(), false, s.lovers(), s.courted());
		}
		int bouts = s.drinkDay() == today ? s.bouts() + 1 : 1;
		State next = new State(s.purity(), s.soiled(), s.settled(), today, bouts, true, s.lovers(), s.courted());
		if (bouts >= 2) {
			JaymosKingdoms.LOGGER.debug("{} drunk again today (bout {}, purity -{})", player.getGameProfile().name(), bouts, DRINK);
			return next.worn(DRINK, today);
		}
		return next;
	}

	/** Once a day (for every day since last counted): lovers kept wear at it; clean days and a kept faith restore it. */
	private static State days(ServerPlayer player, State s, long today) {
		if (s.settled() < 0L) {
			return new State(s.purity(), s.soiled(), today, s.drinkDay(), s.bouts(), s.drunk(), s.lovers(), s.courted());
		}
		if (today <= s.settled()) {
			return s;
		}
		long days = Math.min(7L, today - s.settled());
		float purity = s.purity();
		long soiled = s.soiled();
		long lovers = s.lovers().values().stream().filter(day -> today - day <= LOVER_DAYS).count();
		if (lovers > 1L) {
			purity -= LOVERS * (lovers - 1L) * days;
			soiled = today;
		}
		// (the day something wore at it, and the day after, are not clean)
		long clean = Math.max(0L, Math.min(days, today - soiled - 1L));
		purity += CLEAN * clean;
		if (Patrons.of(player) != null) {
			// (a day kept to the book: nothing of theirs broken the day before)
			long broke = Commandments.state(player).day();
			purity += FAITH * Math.max(0L, Math.min(days, today - broke - 1L));
		}
		return new State(Math.clamp(purity, 0.0F, MOST), soiled, today, s.drinkDay(), s.bouts(), s.drunk(), s.lovers(), s.courted());
	}

	/** For {@code /kingdom karma}: the meter in words. */
	static String describe(Player player) {
		State s = state(player);
		return String.format(Locale.ROOT, "purity %.1f (coarse stage %d), lovers %d", s.purity(), KarmaMarks.stage(MOST - s.purity()), s.lovers().size());
	}

	/** Ops: set {@code player}'s purity. */
	static void set(ServerPlayer player, float purity) {
		State s = state(player);
		player.setAttached(PURITY, new State(Math.clamp(purity, 0.0F, MOST), s.soiled(), s.settled(), s.drinkDay(), s.bouts(), s.drunk(), s.lovers(), s.courted()));
	}
}
