package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * The witness (Andy's beat sheet, 2026-12-02): someone who saw what you really did in a tale (a foe you spared, one you
 * cut down after they'd yielded, a bribe, a threat, a choice against what they hold dear) comes to you a few days later,
 * in private ({@link PrivateWords}), and says so:
 * <ul>
 * <li>a good deed: they thank you for it;</li>
 * <li>a bad one, and they're greedy: a price for their silence. Pay it, lean on them, or let them tell it (your name in
 * their town suffers, and they tell those about them);</li>
 * <li>a bad one against what they believe: they tell you to your face what they think of it;</li>
 * <li>else a warning: they weren't the only one watching.</li>
 * </ul>
 * Witnesses are real villagers who stood within {@link #RANGE} with the player in sight at the time.
 */
final class Witnesses {
	/** How near a witness stood (blocks); how many days later they come (least, most); how long they'll still come after (days). */
	static final double RANGE = 20.0;
	static final int DAYS_LEAST = 1, DAYS_MOST = 3, STALE_DAYS = 5;
	/** How many witnessed deeds are kept waiting per player; the chance a choice made against a belief is seen at all. */
	static final int MOST = 4;
	static final float AFFRONT_SEEN = 0.6F;
	/** Silence: its price (emeralds' worth), the name lost with their town if they tell, the hearts it costs with them. */
	static final int PRICE = 4, TOLD_REPUTE = 6, CONFRONT_HEARTS = 10, THANK_HEARTS = 6;
	/** How many near them a witness who tells, tells. */
	static final int TELLS = 4;
	/** Leaning on a witness: the chance they keep quiet. */
	static final float THREAT_HOLDS = 0.5F;

	/** A deed seen: by whom, what ("spared", "cut_down", "bribe", "threaten", "affront:belief"), of whom, when they come, where. */
	record Seen(UUID who, String deed, String detail, long due, int faction) {
		static final Codec<Seen> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.STRING_CODEC.fieldOf("who").forGetter(Seen::who),
				Codec.STRING.fieldOf("deed").forGetter(Seen::deed),
				Codec.STRING.optionalFieldOf("detail", "").forGetter(Seen::detail),
				Codec.LONG.fieldOf("due").forGetter(Seen::due),
				Codec.INT.optionalFieldOf("faction", -1).forGetter(Seen::faction))
			.apply(i, Seen::new));

		boolean good() {
			return this.deed.equals("spared");
		}
	}

	/** On a player: the deeds of theirs seen, waiting for the witness to come. Saved. */
	static final AttachmentType<List<Seen>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("witnessed"),
		builder -> builder.persistent(Seen.CODEC.listOf()));

	private Witnesses() {
	}

	static void register() {
		// (the attachment is made when the class loads: load it with the mod)
		JaymosKingdoms.LOGGER.debug("witnessed deeds attachment: {}", SEEN);
	}

	/**
	 * {@code player} did {@code deed} at {@code scene} (about {@code about}, named {@code detail}): the nearest villager
	 * who saw it, if any, will come to them about it.
	 */
	static void saw(ServerPlayer player, Entity scene, String deed, String detail, @Nullable Entity about) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, scene.getBoundingBox().inflate(RANGE))) {
			if (v == about || v.isBaby() || !v.isAlive() || !v.hasLineOfSight(player)) {
				continue;
			}
			double d = v.distanceToSqr(player);
			if (d < bestD) {
				best = v;
				bestD = d;
			}
		}
		if (best == null) {
			return;
		}
		List<Seen> all = new ArrayList<>(player.getAttachedOrElse(SEEN, List.of()));
		UUID who = best.getUUID();
		if (all.stream().anyMatch(s -> s.who().equals(who) && s.deed().equals(deed))) {
			return;
		}
		RandomSource random = level.getRandom();
		long due = Tales.day(level) + DAYS_LEAST + random.nextInt(DAYS_MOST - DAYS_LEAST + 1);
		Faction f = Quests.settlement(level, best);
		all.add(new Seen(who, deed, detail, due, f == null ? -1 : f.id()));
		while (all.size() > MOST) {
			all.removeFirst();
		}
		player.setAttached(SEEN, List.copyOf(all));
	}

	/** A choice in a tale went against {@code beliefs}: maybe someone saw it. */
	static void affronted(ServerPlayer player, List<String> beliefs, String detail) {
		if (beliefs.isEmpty() || player.getRandom().nextFloat() >= AFFRONT_SEEN) {
			return;
		}
		saw(player, player, "affront:" + beliefs.getFirst(), detail, null);
	}

	/** The deed {@code mob} saw of {@code player}'s and is due to come about now, or null (stale ones are dropped). */
	static @Nullable Seen due(ServerLevel level, ServerPlayer player, Mob mob) {
		List<Seen> all = player.getAttachedOrElse(SEEN, List.of());
		if (all.isEmpty()) {
			return null;
		}
		long today = Tales.day(level);
		if (all.stream().anyMatch(s -> today > s.due() + STALE_DAYS)) {
			all = all.stream().filter(s -> today <= s.due() + STALE_DAYS).toList();
			player.setAttached(SEEN, all);
		}
		for (Seen s : all) {
			if (s.who().equals(mob.getUUID()) && today >= s.due()) {
				return s;
			}
		}
		return null;
	}

	/** Whether {@code player} has a witness due today (so {@link PrivateWords} looks for them). */
	static boolean any(ServerLevel level, ServerPlayer player) {
		long today = Tales.day(level);
		return player.getAttachedOrElse(SEEN, List.of()).stream().anyMatch(s -> today >= s.due() && today <= s.due() + STALE_DAYS);
	}

	/** The witness {@code mob} has {@code player} aside: they say what they saw. */
	static void speak(ServerLevel level, ServerPlayer player, Mob mob, Seen s) {
		List<Seen> all = new ArrayList<>(player.getAttachedOrElse(SEEN, List.of()));
		all.remove(s);
		player.setAttached(SEEN, List.copyOf(all));
		RandomSource random = level.getRandom();
		String deed = s.deed().startsWith("affront:") ? "affront" : s.deed();
		Component detail = Component.literal(s.detail());
		if (s.good()) {
			Speech.tell(level, mob, player, Component.translatable("witness.jaymoskingdoms.thanks." + deed + "." + random.nextInt(3), detail), Speech.GOLD);
			McaCompat.hearts(mob, player, THANK_HEARTS);
			Recollections.remember(mob, player, Recollections.Kind.SAW_DEED, Component.translatable("witness.jaymoskingdoms.recall." + deed, detail));
			return;
		}
		Set<Convictions.Belief> beliefs = Convictions.of(mob);
		Convictions.Belief against = belief(s.deed());
		if (beliefs.contains(Convictions.Belief.GAIN)) {
			price(level, player, mob, s, deed, detail);
		} else if (against != null && beliefs.contains(against)) {
			Speech.tell(level, mob, player, Component.translatable("witness.jaymoskingdoms.confront." + deed + "." + random.nextInt(3), detail), Speech.RED);
			McaCompat.hearts(mob, player, -CONFRONT_HEARTS);
			Recollections.remember(mob, player, Recollections.Kind.SAW_DEED, Component.translatable("witness.jaymoskingdoms.recall." + deed, detail));
		} else {
			Speech.tell(level, mob, player, Component.translatable("witness.jaymoskingdoms.warn." + deed + "." + random.nextInt(2), detail), Speech.YELLOW);
		}
	}

	/** A greedy witness names their price for keeping quiet. */
	private static void price(ServerLevel level, ServerPlayer player, Mob mob, Seen s, String deed, Component detail) {
		Faction f = s.faction() < 0 ? null : Factions.get(level.getServer(), s.faction());
		long price = Money.worth(PRICE);
		Menus.ask(player, mob, Component.translatable("witness.jaymoskingdoms.price." + deed, detail, Money.text(player, price)), List.of(
			Menus.Choice.of(Component.translatable("witness.jaymoskingdoms.pay", Money.text(player, price)), p -> {
				if (Money.charge(p, f, price)) {
					Speech.tell(level, mob, p, Component.translatable("witness.jaymoskingdoms.paid." + level.getRandom().nextInt(2)), Speech.WHITE);
				} else {
					Speech.tell(level, mob, p, Component.translatable("witness.jaymoskingdoms.short"), Speech.RED);
					told(level, p, mob, s, f, detail);
				}
			}),
			Menus.Choice.of(Component.translatable("witness.jaymoskingdoms.lean"), p -> {
				Recollections.remember(mob, p, Recollections.Kind.THREATENED, Component.empty());
				if (level.getRandom().nextFloat() < THREAT_HOLDS) {
					Speech.tell(level, mob, p, Component.translatable("witness.jaymoskingdoms.cowed"), Speech.WHITE);
				} else {
					Speech.tell(level, mob, p, Component.translatable("witness.jaymoskingdoms.defiant"), Speech.RED);
					told(level, p, mob, s, f, detail);
				}
			}),
			Menus.Choice.of(Component.translatable("witness.jaymoskingdoms.let"), p -> {
				Speech.tell(level, mob, p, Component.translatable("witness.jaymoskingdoms.will_tell"), Speech.RED);
				told(level, p, mob, s, f, detail);
			})));
	}

	/** The witness tells it: the player's name suffers in their town, and those about them hear of it. */
	private static void told(ServerLevel level, ServerPlayer player, Mob mob, Seen s, @Nullable Faction f, Component detail) {
		if (f != null) {
			Reputation.change(player, f, -TOLD_REPUTE);
		}
		String deed = s.deed().startsWith("affront:") ? "affront" : s.deed();
		Recollections.Kind kind = switch (s.deed()) {
			case "cut_down" -> Recollections.Kind.CUT_DOWN;
			case "bribe" -> Recollections.Kind.BRIBED;
			case "threaten" -> Recollections.Kind.THREATENED;
			default -> Recollections.Kind.SAW_DEED;
		};
		Component what = kind == Recollections.Kind.SAW_DEED ? Component.translatable("witness.jaymoskingdoms.recall." + deed, detail) : detail;
		int told = 0;
		for (LivingEntity v : level.getEntitiesOfClass(Villager.class, mob.getBoundingBox().inflate(32.0), v -> v != mob && !v.isBaby())) {
			if (told++ >= TELLS) {
				break;
			}
			Recollections.rememberHeard(v, player, kind, what, mob.getName().getString());
		}
	}

	/** The belief a deed goes against, or null. */
	private static Convictions.@Nullable Belief belief(String deed) {
		if (deed.startsWith("affront:")) {
			return Convictions.Belief.byKey(deed.substring("affront:".length()));
		}
		return switch (deed) {
			case "cut_down", "threaten" -> Convictions.Belief.MERCY;
			case "bribe" -> Convictions.Belief.LAW;
			// (Jaymo's Powers, Under the Full Moon: told a farm family it wasn't you who wrecked their barn, when it was)
			case "moon_lie" -> Convictions.Belief.HONOUR;
			default -> null;
		};
	}
}
