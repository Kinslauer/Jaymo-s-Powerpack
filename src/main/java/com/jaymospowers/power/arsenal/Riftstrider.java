package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/** The transient, synced scale modifier is also the signal for the wings and skin. */
public final class Riftstrider {
	private static final Identifier FORM = JaymosPowers.id("arsenal_riftstrider");
	private static final float GROWTH = 1.6F;

	private Riftstrider() {}

	public static boolean active(Player player) {
		var scale = player.getAttribute(Attributes.SCALE);
		return scale != null && scale.hasModifier(FORM);
	}

	static void toggle(ServerPlayer player) {
		boolean leaving = active(player);
		if (leaving) {
			end(player);
		} else {
			// The player is sneaking. Reserve the full standing envelope before growing.
			var box = player.getDimensions(Pose.STANDING).scale(GROWTH).makeBoundingBox(player.position());
			if (player.isPassenger() || player.isSleeping() || !player.level().noCollision(player, box.deflate(1.0E-6))) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.riftstrider_space"));
				return;
			}
			player.getAttribute(Attributes.SCALE).addTransientModifier(new AttributeModifier(FORM, GROWTH - 1.0,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT,
			SoundSource.PLAYERS, 0.75F, leaving ? 1.3F : 0.65F);
		player.sendOverlayMessage(Component.translatable(leaving ? "message.jaymospowers.arsenal.riftstrider_end"
			: "message.jaymospowers.arsenal.riftstrider"));
	}

	static void end(ServerPlayer player) {
		player.getAttribute(Attributes.SCALE).removeModifier(FORM);
	}
}
