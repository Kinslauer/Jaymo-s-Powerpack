package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Titles bought from a town crier (Andy's pick E11, after Fable's titles). Each crier sells {@link #SOLD} of
 * {@link #TITLES}, which ones by the town; the grand ones cost dearest. Worn through the title choice like any other
 * ({@link TitleChoice}), and folk greet you by it ({@link DeedTitles}); a silly one makes some of them laugh instead
 * (the funny scale, {@link Opinions#laughed}).
 */
public final class CrierTitles {
	/** The id prefix of a bought title in {@link TitleChoice}. */
	public static final String PREFIX = "crier:";
	/** How many titles each crier has to sell. */
	static final int SOLD = 10;
	static final int COLOUR = 0xE0B860, SILLY_COLOUR = 0xC0D870;
	static final int LINES = 3;

	/** A title for sale: its key, its price (coins) and whether it's a silly one. */
	record Title(String key, int coins, boolean silly) {
		Component name() {
			return Component.translatable("title.jaymoskingdoms.crier." + this.key);
		}
	}

	static final List<Title> TITLES = List.of(
		new Title("bold", 25, false), new Title("just", 30, false), new Title("magnificent", 40, false), new Title("lionheart", 35, false),
		new Title("wise", 30, false), new Title("gallant", 25, false),
		new Title("kind", 10, false), new Title("steadfast", 12, false), new Title("friend_of_all", 10, false),
		new Title("chicken_chaser", 5, true), new Title("lord_of_mud", 5, true), new Title("sneezy", 4, true), new Title("muttonchops", 6, true),
		new Title("twinkletoes", 5, true));

	/** On a player: the titles they've bought (keys). Saved, kept through death. */
	static final AttachmentType<List<String>> OWNED = AttachmentRegistry.create(JaymosKingdoms.id("crier_titles"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	private CrierTitles() {
	}

	static @Nullable Title of(String key) {
		for (Title t : TITLES) {
			if (t.key.equals(key)) {
				return t;
			}
		}
		return null;
	}

	/** The titles {@code player} has bought, for {@link TitleChoice#earned}. */
	static List<TitleChoice.Entry> earned(Player player) {
		List<TitleChoice.Entry> out = new ArrayList<>();
		for (String key : player.getAttachedOrElse(OWNED, List.of())) {
			Title t = of(key);
			if (t != null) {
				out.add(new TitleChoice.Entry(PREFIX + key, t.name(), t.silly ? SILLY_COLOUR : COLOUR));
			}
		}
		return out;
	}

	/** The title of the bought id {@code id} ({@link #PREFIX} and a key), or null. */
	static @Nullable Component shown(String id) {
		Title t = id.startsWith(PREFIX) ? of(id.substring(PREFIX.length())) : null;
		return t == null ? null : t.name();
	}

	/** The worn title {@code id} is a silly bought one. */
	static boolean silly(String id) {
		Title t = id.startsWith(PREFIX) ? of(id.substring(PREFIX.length())) : null;
		return t != null && t.silly;
	}

	/** Whether {@code who}, greeting you by a silly title, laughs at it: the merry, the bold and the spiteful. */
	static boolean laughs(Villager who) {
		Temperament t = Temperaments.of(who);
		return t == Temperament.CHEERFUL || t == Temperament.BRAVE || t == Temperament.HOTHEADED || t == Temperament.SPITEFUL || t == Temperament.GREEDY;
	}

	/** The titles {@code f}'s crier sells: {@link #SOLD} of them, fixed by the town. */
	static List<Title> sold(Faction f) {
		List<Title> all = new ArrayList<>(TITLES);
		java.util.Collections.shuffle(all, new Random(f.id() * 31L + 7L));
		return all.subList(0, Math.min(SOLD, all.size()));
	}

	/** Buy a title is offered: to the crier of the town you stand in. */
	static boolean offered(ServerPlayer player, Villager v) {
		return TownCrier.isCrier(player.level(), v);
	}

	/** The hail wheel's Buy a title: the crier's list, by price, those you own left out. */
	static void sell(ServerLevel level, ServerPlayer player, Villager crier) {
		Faction f = Theft.lawAt(level, crier.blockPosition());
		if (f == null) {
			return;
		}
		List<String> owned = player.getAttachedOrElse(OWNED, List.of());
		List<Title> sold = new ArrayList<>(sold(f));
		sold.removeIf(t -> owned.contains(t.key));
		sold.sort((a, b) -> Integer.compare(b.coins, a.coins));
		List<Menus.Choice> choices = new ArrayList<>();
		for (Title t : sold) {
			long price = Money.worth(t.coins);
			choices.add(Menus.Choice.of(Component.translatable("crier_title.jaymoskingdoms.buy", t.name(), Money.text(f, price)),
				Money.canPay(player, f, price), p -> buy(p, crier, f, t)));
		}
		choices.add(Menus.Choice.of(Component.translatable("crier_title.jaymoskingdoms.never_mind"), p -> {
		}));
		Menus.ask(player, crier, Component.translatable(sold.isEmpty() ? "crier_title.jaymoskingdoms.none" : "crier_title.jaymoskingdoms.offer." + level.getRandom().nextInt(LINES)),
			choices);
	}

	private static void buy(ServerPlayer player, Villager crier, Faction f, Title t) {
		List<String> owned = new ArrayList<>(player.getAttachedOrElse(OWNED, List.of()));
		if (owned.contains(t.key) || !Money.charge(player, f, Money.worth(t.coins))) {
			return;
		}
		owned.add(t.key);
		player.setAttached(OWNED, owned);
		ServerLevel level = player.level();
		level.playSound(null, crier.getX(), crier.getY(), crier.getZ(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 0.8F, 1.1F);
		// the crier calls it out for all to hear (your name and the title)
		Speech.say(level, crier, Component.translatable("crier_title.jaymoskingdoms.cried." + level.getRandom().nextInt(LINES), Post.nameOf(player), t.name()),
			Speech.GOLD, 24.0);
	}
}
