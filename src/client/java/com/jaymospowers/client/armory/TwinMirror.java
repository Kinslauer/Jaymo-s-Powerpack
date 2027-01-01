package com.jaymospowers.client.armory;

import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.animation.AnimationController;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.MirrorModifier;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import org.jspecify.annotations.Nullable;

/** TaCZ's animations of a player turned left for right, as the right hand loads the left one's pistol; only loaded when the Player Animation Library is. */
final class TwinMirror {
	private static Identifier @Nullable [] layers;

	private TwinMirror() {
	}

	static void set(Avatar who, boolean mirrored) throws ReflectiveOperationException {
		if (layers == null) {
			Class<?> names = Class.forName("com.tacz.guns.compat.playeranimator.PlayerAnimatorCompat");
			layers = new Identifier[] {(Identifier) names.getField("LOWER_ANIMATION").get(null), (Identifier) names.getField("LOOP_UPPER_ANIMATION").get(null),
				(Identifier) names.getField("ONCE_UPPER_ANIMATION").get(null), (Identifier) names.getField("ROTATION_ANIMATION").get(null)};
		}
		for (Identifier layer : layers) {
			if (!(PlayerAnimationAccess.getPlayerAnimationLayer(who, layer) instanceof AnimationController controller)) {
				continue;
			}
			Turned turned = null;
			for (AbstractModifier modifier : controller.getModifiers()) {
				if (modifier instanceof Turned ours) {
					turned = ours;
				}
			}
			if (turned == null) {
				if (!mirrored) {
					continue;
				}
				turned = new Turned();
				controller.addModifierLast(turned);
			}
			turned.enabled = mirrored;
		}
	}

	/** Ours, told from any other mod's. */
	private static final class Turned extends MirrorModifier {
	}
}
