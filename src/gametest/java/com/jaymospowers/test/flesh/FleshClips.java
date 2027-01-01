package com.jaymospowers.test.flesh;

import com.zigythebird.playeranim.animation.PlayerAnimResources;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.Animation;
import com.zigythebird.playeranimcore.enums.PlayState;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Test-only: any player animation clip in the packs, on your own body, over whatever else would move it. */
public final class FleshClips implements ClientModInitializer {
	private static final Identifier LAYER = Identifier.fromNamespaceAndPath("flesh", "clip");

	@Override
	public void onInitializeClient() {
		if (System.getenv("FLESH_CASES") != null) {
			PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 9000, avatar -> new PlayerAnimationController(avatar, (controller, state, setter) -> PlayState.STOP));
		}
	}

	private static PlayerAnimationController layer() {
		return (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(Minecraft.getInstance().player, LAYER);
	}

	/** The clip the census calls {@code name}: its id and its length (ticks), or null. */
	static Object[] find(final String name) {
		for (Map.Entry<Identifier, Animation> each : PlayerAnimResources.getAnimations().entrySet()) {
			if (Names.same(each.getKey().getNamespace() + "." + each.getKey().getPath(), name)) {
				return new Object[] {each.getKey(), (float) each.getValue().length()};
			}
		}
		return null;
	}

	/** Starts the clip the census calls {@code name} ("namespace.clip"); how long it is (ticks), or -1 if the game has none such. */
	static int play(final String name) {
		for (Map.Entry<Identifier, Animation> each : PlayerAnimResources.getAnimations().entrySet()) {
			if (Names.same(each.getKey().getNamespace() + "." + each.getKey().getPath(), name)) {
				return layer().triggerAnimation(each.getKey()) ? (int) Math.ceil(each.getValue().length()) : -1;
			}
		}
		return -1;
	}

	static void stop() {
		layer().stopTriggeredAnimation();
		layer().stop();
	}
}
