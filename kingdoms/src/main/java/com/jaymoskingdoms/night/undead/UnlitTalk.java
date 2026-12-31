package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.DeadBodies;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.StoryHard;
import com.jaymoskingdoms.forms.Lasso;
import com.jaymoskingdoms.money.Money;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * Talking with the Unlit (Andy's pick d7, 2026-12-18): not a faction you join, but one who walks near their road (high
 * malice, a corrupted power or the Ash Whisperer's oath, {@link Unlit#passes}) can hail them.
 * <ul>
 * <li><b>Let go</b> ({@link Hails.Act#UNLIT_FREE}): shackled in one of their cells, ask one of them to let you out. One they
 * let by is unchained and the cell door is opened ({@link UnlitCrypts#open}); anyone else is told no.</li>
 * <li><b>Sell</b> ({@link Hails.Act#UNLIT_SELL}): someone alive on your rope ({@link Lasso}), or a villager's body in your arms,
 * sold to them for coin. The living go to a free cell of their crypt ({@link UnlitCrypts#take}), missed at home as any they
 * take; a scholar or a priest fetches more (d1). A body is counted to their crypt ({@link UnlitCrypts#brought}). Both weigh
 * on you ({@link Karma#malice}).</li>
 * </ul>
 */
public final class UnlitTalk {
	// ---- tuning ----
	/** What they pay (emeralds' worth): for one alive, one learned (a librarian or a cleric), a body. */
	static final int LIVING_PRICE = 6, LEARNED_PRICE = 10, BODY_PRICE = 2;
	/** Malice for selling one alive to them, and a body. */
	static final float LIVING_MALICE = 4.0F, BODY_MALICE = 1.5F;
	/** Lines each answer has. */
	static final int LINES = 3;

	private UnlitTalk() {
	}

	public static void register() {
		// (nothing kept: what's offered is worked out on each hail)
	}

	/** (from {@link Hails}' wayfarers) What {@code player} can say to {@code who}, one of the Unlit, just now ({@link Hails.Act#hiBit}s). */
	public static long offered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Mob m) || Unlit.rank(m) == null || Downed.isDowned(m) || !(player.level() instanceof ServerLevel level)) {
			return 0L;
		}
		if (StoryHard.shackled(player)) {
			return UnlitCrypts.cellOf(level, player) != null ? Hails.Act.UNLIT_FREE.hiBit() : 0L;
		}
		return Comrades.target(m) != player && Unlit.passes(player) && sellable(player) != null ? Hails.Act.UNLIT_SELL.hiBit() : 0L;
	}

	/** Who or what {@code player} has to sell: one alive on their rope, else a villager's body in their arms; null for none. */
	private static @Nullable Entity sellable(ServerPlayer player) {
		LivingEntity held = Lasso.heldBy(player);
		if (held instanceof Villager v && v.isAlive() && !v.isBaby() && !Unlit.sect(v)) {
			return v;
		}
		Entity carried = KitchenCompat.carriedBy(player);
		return carried != null && DeadBodies.isVillagerBody(carried) ? carried : null;
	}

	/** "Let me out": one they let by is unchained and the cell opened; anyone else is told no. */
	public static void free(ServerLevel level, ServerPlayer player, Mob m) {
		UnlitCrypts.Held h = UnlitCrypts.cellOf(level, player);
		if (h == null || !StoryHard.shackled(player)) {
			return;
		}
		if (!Unlit.passes(player)) {
			tell(level, m, player, "free.no");
			return;
		}
		StoryHard.release(player);
		UnlitCrypts.open(level, h, player);
		tell(level, m, player, "free.yes");
	}

	/** "I've one for you": the one on the rope to a cell, or the body to the crypt, for coin. */
	public static void sell(ServerLevel level, ServerPlayer player, Mob m) {
		Entity what = sellable(player);
		Long holds = m.getAttached(Unlit.HOLDS);
		if (what == null || holds == null || !Unlit.passes(player)) {
			return;
		}
		if (what instanceof Villager v) {
			if (!UnlitCrypts.hasCell(level, holds)) {
				tell(level, m, player, "sell.full");
				return;
			}
			boolean learned = v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN) || v.getVillagerData().profession().is(VillagerProfession.CLERIC);
			Lasso.drop(v);
			if (!UnlitCrypts.take(level, holds, v)) {
				tell(level, m, player, "sell.full");
				return;
			}
			paid(level, player, m, learned ? LEARNED_PRICE : LIVING_PRICE, LIVING_MALICE);
			return;
		}
		if (DeadBodies.lower(what) == null) {
			return;
		}
		UnlitCrypts.brought(level, holds, 1);
		paid(level, player, m, BODY_PRICE, BODY_MALICE);
	}

	private static void paid(ServerLevel level, ServerPlayer player, Mob m, int price, float malice) {
		long worth = Money.worth(price);
		Money.pay(player, worth);
		Karma.malice(player, malice, "sold to the Unlit");
		Speech.tell(level, m, player, Component.translatable("speech.jaymoskingdoms.unlit.sell.yes." + level.getRandom().nextInt(LINES),
			Money.text(level, player.blockPosition(), worth)), Unlit.COLOR);
	}

	private static void tell(ServerLevel level, Mob m, ServerPlayer player, String what) {
		Speech.tell(level, m, player, Component.translatable("speech.jaymoskingdoms.unlit." + what + "." + level.getRandom().nextInt(LINES)), Unlit.COLOR);
	}
}
