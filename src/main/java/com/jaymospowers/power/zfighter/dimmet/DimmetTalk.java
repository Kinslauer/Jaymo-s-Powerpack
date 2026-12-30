package com.jaymospowers.power.zfighter.dimmet;

import com.jaymospowers.power.web.BlackShell;
import com.jaymospowers.power.web.ReefCrown;
import com.jaymospowers.power.web.ReefHosts;
import com.jaymospowers.power.web.WebSymbioteStrain;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Talking to one of {@link Dimmet}'s people: in whispers while the King lives, and out loud afterward. */
public final class DimmetTalk {
	private static final String KEY = "talk.jaymospowers.dimmet.";
	private static final int HELLOS = 4, FREE_HELLOS = 3, STARS = 5;

	private DimmetTalk() {
	}

	/** False when {@code npc} isn't one of them. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!Dimmet.lives(npc)) {
			return false;
		}
		boolean free = BlackShell.finished(player.level().getServer());
		menu(player, npc, free, Component.translatable(KEY + hello(player, npc, free)));
		return true;
	}

	private static boolean elder(LivingEntity npc) {
		return npc.entityTags().contains(Dimmet.ELDER);
	}

	private static String hello(ServerPlayer player, LivingEntity npc, boolean free) {
		int which = Math.floorMod(npc.getUUID().hashCode(), free ? FREE_HELLOS : HELLOS);
		if (free) {
			return ReefCrown.has(player) ? "free.crown" : elder(npc) ? "free.elder" : "free.hello." + which;
		}
		return Dimmet.carries(player) ? "hello.light" : ReefHosts.wears(player, WebSymbioteStrain.BLACK) ? "hello.black" : elder(npc) ? "hello.elder" : "hello." + which;
	}

	private static void menu(ServerPlayer player, LivingEntity npc, boolean free, Component words) {
		List<Option> options = new ArrayList<>();
		if (free) {
			if (elder(npc) && !player.getAttachedOrElse(Dimmet.THANKED, false)) {
				options.add(Option.of(KEY + "opt.thanks", true, () -> {
					thank(player);
					menu(player, npc, true, Component.translatable(KEY + "free.thanks"));
				}));
			}
			options.add(asks(player, npc, true, "free.now"));
		} else {
			options.add(asks(player, npc, false, "who"));
			options.add(asks(player, npc, false, "sun"));
			options.add(asks(player, npc, false, "live"));
			if (elder(npc)) {
				options.add(asks(player, npc, false, "king"));
				options.add(asks(player, npc, false, "finish"));
			}
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	private static Option asks(ServerPlayer player, LivingEntity npc, boolean free, String what) {
		return Option.of(KEY + "opt." + what, true, () -> menu(player, npc, free, Component.translatable(KEY + "says." + what)));
	}

	/** Once for each of you: star pieces they dug up in the dark and had no use for, and the first lamp they lit. */
	private static void thank(ServerPlayer player) {
		if (player.getAttachedOrElse(Dimmet.THANKED, false)) {
			return;
		}
		player.setAttached(Dimmet.THANKED, true);
		player.getInventory().placeItemBackInInventory(new ItemStack(PodFuel.STAR_PIECE, STARS), Prediction.SERVER_ONLY);
		ItemStack lamp = new ItemStack(Items.LANTERN);
		lamp.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.first_lamp"));
		player.getInventory().placeItemBackInInventory(lamp, Prediction.SERVER_ONLY);
	}
}
