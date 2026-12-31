package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** The scale modifier marks a transformation. All three Sovereigns share one standing envelope. */
public final class Riftstrider {
	private static final Identifier FORM = JaymosPowers.id("arsenal_riftstrider");
	private static final float GROWTH = 1.6F;
	private static final float TALL = 2.15F;
	public static final int NONE = 0, VOID = 1, INFERNAL = 2, CONVERGENCE = 3;

	private Riftstrider() {}

	public static boolean active(Player player) {
		var scale = player.getAttribute(Attributes.SCALE);
		return scale != null && scale.hasModifier(FORM);
	}

	public static int sovereign(Player player) {
		return player.getAttachedOrElse(ArsenalCannons.SOVEREIGN, NONE);
	}

	private static boolean linked(ServerPlayer player) {
		return ArsenalEmber.emberborn(player) && ArsenalEmber.escaped(player) && !ArsenalEmber.stranded(player);
	}

	private static int road(ServerPlayer player) {
		return (linked(player) ? ArsenalEmber.netherMode(player) : Stacked.in(player, Level.NETHER)) ? INFERNAL : VOID;
	}

	private static void tell(ServerPlayer player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal." + key, args));
	}

	private static void enter(ServerPlayer player, int form) {
		player.setAttached(ArsenalCannons.SOVEREIGN, form);
		tell(player, switch (form) {
			case INFERNAL -> "infernal_sovereign";
			case CONVERGENCE -> "convergence";
			default -> "void_sovereign";
		});
		var center = player.getBoundingBox().getCenter();
		if (form != INFERNAL) MagicFx.ring(player.level(), center, 2.2F, MagicFx.VOID_COLOR);
		if (form != VOID) MagicFx.ring(player.level(), center, 1.8F, MagicFx.EMBER_COLOR);
	}

	static void toggle(ServerPlayer player) {
		boolean active = active(player);
		boolean awaken = player.getXRot() < -45;
		int form = sovereign(player);
		long now = player.level().getGameTime();
		// The furnace can answer before ascension. The End and the joined roads require it.
		if (awaken && !Fate.isAscended(player) && (form != NONE || road(player) != INFERNAL)) {
			tell(player, "sovereign_locked");
			return;
		}
		if (awaken && form != NONE) {
			if (form == CONVERGENCE) return;
			if (!ArsenalSeal.unlocked(player) || !(linked(player) || Stacked.in(player, Level.NETHER))) {
				tell(player, "convergence_locked");
				return;
			}
			long ready = player.getAttachedOrElse(ArsenalCannons.CONVERGENCE_READY, 0L);
			if (ready > now) {
				tell(player, "convergence_wait", (ready - now + 19) / 20);
				return;
			}
			player.setAttached(ArsenalCannons.CONVERGENCE_END, now + 400);
			player.setAttached(ArsenalCannons.CONVERGENCE_READY, now + 1800);
			enter(player, CONVERGENCE);
			return;
		}
		boolean leaving = active && !awaken;
		if (leaving) {
			end(player);
			tell(player, "riftstrider_end");
		} else {
			float size = awaken ? TALL : GROWTH;
			var box = player.getDimensions(Pose.STANDING).scale(active ? size / GROWTH : size).makeBoundingBox(player.position());
			if (player.isPassenger() || player.isSleeping() || !player.level().noCollision(player, box.deflate(1.0E-6))) {
				tell(player, "riftstrider_space");
				return;
			}
			player.getAttribute(Attributes.SCALE).addOrUpdateTransientModifier(new AttributeModifier(FORM, size - 1.0,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			if (awaken) enter(player, road(player));
			else tell(player, "riftstrider");
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT,
			SoundSource.PLAYERS, 0.75F, leaving ? 1.3F : 0.65F);
	}

	static void tick(ServerPlayer player) {
		if (!active(player)) return;
		int form = sovereign(player);
		if (!ArsenalBlinks.voided(player) || !ArsenalCannons.unlocked(player) || !player.isAlive()
				|| player.isSpectator() || (form == VOID || form == CONVERGENCE) && !Fate.isAscended(player)) {
			end(player);
		} else if (form == CONVERGENCE) {
			if (player.level().getGameTime() >= player.getAttachedOrElse(ArsenalCannons.CONVERGENCE_END, 0L)) {
				player.removeAttached(ArsenalCannons.CONVERGENCE_END);
				enter(player, road(player));
			}
		} else if (form != NONE && player.tickCount % 5 == 0) {
			int next = road(player);
			if (next == VOID && !Fate.isAscended(player)) {
				end(player);
				tell(player, "riftstrider_end");
			} else if (form != next) {
				enter(player, next);
			}
		}
	}

	static void end(ServerPlayer player) {
		player.removeAttached(ArsenalCannons.SOVEREIGN);
		player.removeAttached(ArsenalCannons.CONVERGENCE_END);
		player.getAttribute(Attributes.SCALE).removeModifier(FORM);
	}
}
