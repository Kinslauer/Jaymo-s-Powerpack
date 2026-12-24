package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Wok & Bowl (docs/WokBowl-Plan.md; Andy: learned from a Mohknee cook, for a small fee, then made anywhere). "Ask About
 * the Wok" on the Interact page of a cook on Mohknee (or of a Blossom settlement): for {@link #FEE} emeralds' worth they
 * show how the wok is tossed and the steamer stacked. That sets Jaymo's Kitchen's player tag {@link #KNOWN}, which lets
 * the Tinker's Anvil (Jaymo's Powers) make a wok and the grid a bamboo steamer. The Kitchen keeps it through death.
 */
final class WokLessons {
	/** The Interact action. */
	static final String ACTION = "ask_wok";
	/** The Kitchen's tag for a player who has been taught (wok/WokBowl#KNOWN_TAG there). */
	static final String KNOWN = "jaymoskitchen.wok_known";
	/** The lesson's price, in emeralds' worth; how near the cook must stand. */
	static final int FEE = 3;
	static final double NEAR = 6.0;

	private WokLessons() {
	}

	static boolean knows(ServerPlayer player) {
		return player.entityTags().contains(KNOWN);
	}

	/** A cook of Mohknee's (or of a Blossom settlement anywhere): who cooks at the wok. */
	static boolean mohkneeCook(ServerLevel level, LivingEntity v) {
		if (!(v instanceof Villager villager) || !Meals.cook(villager) || villager.isBaby()) {
			return false;
		}
		if (com.jaymoskingdoms.seas.Mohknee.on(level, v.blockPosition())) {
			return true;
		}
		Faction f = Factions.at(level.getServer(), level, v.blockPosition());
		return f != null && BlossomVillages.blossom(level, f);
	}

	/** {@code v} is a Mohknee cook near enough to ask, and {@code player} hasn't been taught yet. */
	static boolean offers(ServerPlayer player, LivingEntity v) {
		return v.distanceTo(player) <= NEAR && !knows(player) && mohkneeCook(player.level(), v);
	}

	/** {@code player} pressed "Ask About the Wok": paid, they're shown; short, they're told the price. */
	static void talk(ServerPlayer player, LivingEntity v) {
		if (!offers(player, v)) {
			return;
		}
		ServerLevel level = player.level();
		long price = Money.worth(FEE);
		if (!player.isCreative() && !Money.charge(player, price)) {
			Speech.tell(level, v, player, Component.translatable("talk.jaymoskingdoms.wok.price", Money.text(player, price)), Speech.WHITE);
			return;
		}
		player.addTag(KNOWN);
		Speech.tell(level, v, player, Component.translatable("talk.jaymoskingdoms.wok.taught"), Speech.WHITE);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.wok.taught"));
	}
}
