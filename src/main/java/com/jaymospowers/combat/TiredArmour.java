package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Low feathers weaken armour (Andy's KingdomCome: Combat - Continue pick d9, 2026-12-18: "Yes, down to two-thirds of its
 * protection at empty"). Armour works whole while the row is at least half full; below that its armour and toughness fall
 * off evenly, to {@link #AT_EMPTY} with the row empty: too tired to take a blow on the plate well. Players only (NPCs tire in
 * Kingdoms' own way).
 *
 * <p>Costs: one look at each player's feathers every {@link #EVERY} ticks, and a modifier set only when it changes.
 */
public final class TiredArmour {
	/** What armour is worth with the row empty, and from how full a row it starts to fall (shares). */
	static final double AT_EMPTY = 2.0 / 3.0, FROM = 0.5;
	/** How often (ticks) it's looked at. */
	static final int EVERY = 10;
	private static final Identifier ID = JaymosPowers.id("tired_armour");

	private TiredArmour() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TiredArmour::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			double share = share(player);
			set(player, Attributes.ARMOR, share);
			set(player, Attributes.ARMOR_TOUGHNESS, share);
		}
	}

	/** What {@code player}'s armour is worth just now (1 whole, down to {@link #AT_EMPTY}). */
	public static double share(ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return 1.0;
		}
		Feathers.View view = Feathers.view(player);
		double full = view.cap() <= 0 ? 0.0 : Math.min(1.0, view.feathers() / (double) view.cap());
		if (full >= FROM) {
			return 1.0;
		}
		return AT_EMPTY + (1.0 - AT_EMPTY) * full / FROM;
	}

	private static void set(ServerPlayer player, Holder<Attribute> attribute, double share) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		// (a hundredth at a time, so it isn't set anew every look)
		double amount = Math.round((share - 1.0) * 100.0) / 100.0;
		AttributeModifier now = instance.getModifier(ID);
		if (amount >= 0.0) {
			if (now != null) {
				instance.removeModifier(ID);
			}
			return;
		}
		if (now == null || now.amount() != amount) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
