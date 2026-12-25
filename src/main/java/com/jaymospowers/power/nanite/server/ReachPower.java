package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Long reach: with nanites in you and the switch on, you reach blocks 2 farther (a transient change to your
 * block reach, so the game's own rules for digging and building hold; the game sees it too), whatever shape you're in,
 * and not for hitting things. (It stays put through changes of shape on purpose: taking it off and putting it back
 * with each one sent your reach to your game every time, and on 26.3 that could leave your game sure you were standing
 * on something just after you'd been moved into the air.)
 */
public final class ReachPower {
	private ReachPower() {
	}

	/** How much farther (blocks). */
	public static final double MORE = 2.0;
	private static final Identifier MODIFIER = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_reach");

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ReachPower::tick);
	}

	/** Does this player reach farther now? */
	public static boolean reaches(final ServerPlayer player) {
		if (player.isSpectator() || !player.isAlive()) {
			return false;
		}
		return NanoAttachments.get(player).feature(NanoFeatures.REACH);
	}

	private static void tick(final MinecraftServer server) {
		if (server.getTickCount() % 5 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			final AttributeInstance reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
			if (reach == null) {
				continue;
			}
			final boolean has = reach.getModifier(MODIFIER) != null;
			final boolean wants = reaches(player);
			if (wants && !has) {
				reach.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER, MORE, AttributeModifier.Operation.ADD_VALUE));
			} else if (!wants && has) {
				reach.removeModifier(MODIFIER);
			}
		}
	}
}
