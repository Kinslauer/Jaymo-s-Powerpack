package com.jaymoskingdoms;

import com.jaymoskingdoms.PeopleLedger.Person;
import com.jaymoskingdoms.PeopleLedger.Tie;
import com.jaymoskingdoms.Temperaments.Temperament;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Letters to a foe (Andy's pick i2, 2026-12-23, after Perpetuity's letters): a sealed letter ({@link Letters}) addressed
 * to someone on your People page, by the name it has there, sent as any letter is (a pigeon of yours, or a townsman:
 * {@link PigeonPost}, {@link Couriers}). What it is, they can tell:
 * <ul>
 * <li><b>Coin</b>: copper bits in your other hand when you hand the letter over go with it, to pay them off. Enough for
 * the grudge they hold ({@link #COIN_EACH} a point) and it's settled, unless they're too proud to be bought; the greedy
 * take half as much. Too little eases it by what it buys.</li>
 * <li><b>A threat</b>: words of blood ({@link #THREATS}). The timid and the gloomy back off for days; the rest hold it
 * against you.</li>
 * <li><b>Peace</b>: anything else. One whose hate hasn't gone to murder lets some of it go and keeps a truce with you for
 * {@link #PEACE_DAYS} days; a murderous one (and the spiteful from Vengeful on) won't have it.</li>
 * </ul>
 * Their answer comes the next time the post reaches you, by pigeon or courier as the news does ({@link Post#letter}).
 * The dead get no letters.
 */
final class FoeLetters {
	/** Copper bits to buy off one point of grudge, and the days a peace holds. */
	static final int COIN_EACH = 4, PEACE_DAYS = 4, THREAT_BACKS = 3;
	/** Words that make a letter a threat. */
	static final List<String> THREATS = List.of("kill", "dead", "die", "blood", "burn", "gut", "hang", "grave", "bury", "hunt", "come for", "coming for",
		"throat", "bleed", "last warning", "regret", "pay for", "or else");
	static final int LINES = 2;

	private FoeLetters() {
	}

	/** The one on {@code sender}'s People page called {@code to}, alive, or null. */
	static @Nullable UUID addressed(ServerPlayer sender, String to) {
		PeopleLedger ledger = PeopleLedger.get(sender.level().getServer());
		UUID life = Recollections.life(sender);
		String want = to.strip().toLowerCase(Locale.ROOT);
		UUID[] found = new UUID[1];
		ledger.each((id, p) -> {
			if (found[0] == null && !p.dead() && p.name().toLowerCase(Locale.ROOT).equals(want) && p.ties().containsKey(life)) {
				found[0] = id;
			}
		});
		return found[0];
	}

	/**
	 * (From {@link PigeonPost#send} and {@link Couriers}) {@code sender} sends a letter for {@code to} saying {@code words}:
	 * if that's someone on their People page it's taken (true), read, and answered by the post.
	 */
	static boolean out(ServerPlayer sender, String to, String words) {
		UUID id = addressed(sender, to);
		if (id == null) {
			return false;
		}
		MinecraftServer server = sender.level().getServer();
		PeopleLedger ledger = PeopleLedger.get(server);
		UUID life = Recollections.life(sender);
		Person p = ledger.person(id);
		Tie t = p == null ? null : p.ties().get(life);
		if (t == null) {
			return false;
		}
		Temperament temper = Foes.temper(p);
		int breaking = Foes.breaking(temper);
		long today = Deeds.today(server);
		ItemStack off = sender.getOffhandItem();
		int coins = off.is(com.jaymoskingdoms.money.MoneyItems.COPPER_BIT) ? off.getCount() : 0;
		String lower = words.toLowerCase(Locale.ROOT);
		String answer;
		if (coins > 0) {
			off.shrink(coins);
			int each = temper == Temperament.GREEDY ? COIN_EACH / 2 : COIN_EACH;
			int bought = coins / each;
			if (temper == Temperament.PROUD && t.step() >= Foes.VENGEFUL) {
				// (too proud to be bought once it's gone this far: the coin comes back with the answer)
				answer = "coin.proud";
				Post.later(sender.getUUID(), new ItemStack(com.jaymoskingdoms.money.MoneyItems.COPPER_BIT, coins));
			} else {
				int left = Math.max(0, t.grudge() - bought);
				ledger.change(id, life, was -> Foes.weighed(was.dealt(Foes.WROTE_COIN, today, was.where(), was.dim()), left - was.grudge(), breaking));
				answer = left == 0 ? "coin.settled" : "coin.some";
			}
		} else if (THREATS.stream().anyMatch(lower::contains)) {
			if (temper == Temperament.TIMID || temper == Temperament.GLOOMY) {
				ledger.change(id, life, was -> was.dealt(Foes.BACKED, today, was.where(), was.dim()).withTruce(Math.max(was.truce(), today + THREAT_BACKS)));
				answer = "threat.cowed";
			} else {
				ledger.change(id, life, was -> Foes.weighed(was.dealt(Foes.WROTE_THREAT, today, was.where(), was.dim()), Foes.WEIGH.get(Foes.WROTE_THREAT), breaking));
				answer = "threat.angered";
			}
		} else if (t.step() >= Foes.MURDEROUS || temper == Temperament.SPITEFUL && t.step() >= Foes.VENGEFUL) {
			answer = "peace.refused";
		} else {
			ledger.change(id, life, was -> Foes.weighed(was.dealt(Foes.WROTE_PEACE, today, was.where(), was.dim()), Foes.WEIGH.get(Foes.WROTE_PEACE), breaking)
				.withTruce(Math.max(was.truce(), today + PEACE_DAYS)));
			answer = "peace.taken";
		}
		Person now = ledger.person(id);
		if (now != null) {
			ledger.put(id, PeopleLedger.foeMarked(now));
		}
		Component from = Component.literal(p.name());
		Post.letter(sender, from, List.of(Component.translatable("letter.jaymoskingdoms.foe." + answer + "." + sender.getRandom().nextInt(LINES), Post.nameOf(sender))),
			new CompoundTag());
		return true;
	}
}
