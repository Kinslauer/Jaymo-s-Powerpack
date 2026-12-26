package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;

/** Talking to one of a hold's crew ({@link WrothHolds}), for one of their own: one of their side gets a word, and a stranger they only go for. */
public final class WrothTalk {
	private static final String KEY = "talk.jaymospowers.wroth.";
	private static final int LINES = 4, COLOR = 0xFFD8A090;

	private WrothTalk() {
	}

	private static Component line(LivingEntity npc, String what) {
		return Component.translatable(KEY + what + "." + npc.getRandom().nextInt(LINES));
	}

	/** One of them says something out loud. */
	static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, line(mob, what), COLOR, 32.0);
	}

	/** {@code player} talks to {@code npc}. False if they aren't one of a hold's. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (WrothWorlds.talk(player, npc)) {
			return true;
		}
		String id = WrothHolds.id(npc);
		if (id == null || !(npc instanceof PathfinderMob mob) || !(npc.level() instanceof ServerLevel level)) {
			return false;
		}
		WrothHolds.Hold hold = WrothHolds.of(level, id);
		int mine = hold == null ? -1 : hold.rung(player.getStringUUID()), theirs = hold == null ? -1 : hold.rung(id);
		if (mine < 0) {
			say(mob, hold != null && WrothSides.of(player) == hold.life().side() ? "kin" : "stranger");
			return true;
		}
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of(KEY + "opt.stores", true, () -> ZFighterNpcs.ask(player, npc, line(npc, "stores." + stores(hold)), List.of())));
		if (WrothWays.ready(level, hold)) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.ice", true, () -> say(mob, WrothWays.send(level, hold, player) ? "ice.goes" : "stores.enough")));
		}
		if (mine == 0) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.takings", true, () -> takings(player, npc, id, level)));
			WrothWorlds.options(player, npc, options);
		} else if (theirs == mine - 1) {
			options.add(ZFighterNpcs.Option.of(KEY + (theirs == 0 ? "opt.rule" : "opt.place"), true, () -> {
				say(mob, "fights");
				WrothHolds.settle(player, mob);
			}));
		}
		ZFighterNpcs.ask(player, npc, line(npc, mine == 0 ? "yours" : theirs < mine ? "above" : "below"), options);
		return true;
	}

	/** How {@code hold} is doing for food and drink, by how many days it would last. */
	private static String stores(WrothHolds.Hold hold) {
		float days = WrothLife.days(hold.life(), hold.people());
		return days > 4.0F ? "plenty" : days > 1.5F ? "enough" : hold.life().drink() < hold.life().food() ? "dry" : "hungry";
	}

	/** What the hold has kept for its owner. */
	private static void takings(ServerPlayer player, LivingEntity npc, String id, ServerLevel level) {
		WrothHolds.Hold hold = WrothHolds.of(level, id);
		if (hold == null || !hold.owned(player)) {
			return;
		}
		List<ItemStack> takings = WrothHolds.takings(level, hold);
		if (!takings.isEmpty()) {
			WrothHolds.put(level, hold.paid(level.getGameTime()));
			takings.forEach(stack -> player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY));
		}
		ZFighterNpcs.ask(player, npc, line(npc, takings.isEmpty() ? "nothing" : "takings"), List.of());
	}
}
