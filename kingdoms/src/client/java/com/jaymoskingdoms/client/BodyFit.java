package com.jaymoskingdoms.client;

import com.jaymoskingdoms.McaCompat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * Whatever is drawn on a player fitted to the body as it is actually drawn, not as the Mojang skin says (Powers' own
 * {@code BodyFit}, the same rule). Andy (2026-12-19): "make sure EVERYTHING drawn on characters acknowledges their skin".
 * MCA's villager look draws every player with wide arms (4 pixels), whatever their Mojang skin is, and MCA can swap the
 * player renderer's model for a wide one; a piece sized from a slim skin (3 pixels) sat a pixel inside the arm, and the
 * arm came through it. The arm's own box says how wide it is, and MCA's look is wide.
 */
public final class BodyFit {
	/** Under this many pixels across, an arm is a slim one. */
	static final float SLIM_BELOW = 3.5F;
	private static final RandomSource ANY = RandomSource.create(0L);

	private BodyFit() {
	}

	/** Whether a player's arms, as drawn on {@code body} (the renderer's model now) with {@code state}, are slim ones. */
	public static boolean slim(HumanoidModel<?> body, AvatarRenderState state) {
		if (McaCompat.LOADED && McaLookModels.villagerBody(state)) {
			return false;
		}
		float width = width(body.rightArm);
		return width > 0.0F ? width < SLIM_BELOW : state.skin != null && state.skin.model() == PlayerModelType.SLIM;
	}

	/** Whether a player's arms are slim as drawn with {@code state}, where the body isn't to hand: MCA's look is wide. */
	public static boolean slim(AvatarRenderState state) {
		return !(McaCompat.LOADED && McaLookModels.villagerBody(state)) && state.skin != null && state.skin.model() == PlayerModelType.SLIM;
	}

	/** Whether your own first-person {@code arm} is drawn slim: MCA's villager arm, when it draws your hand, is wide. */
	public static boolean slimHand(AbstractClientPlayer player, ModelPart arm, boolean right) {
		if (McaCompat.LOADED && McaLookModels.drawsHand(player.getUUID(), right)) {
			return false;
		}
		float width = width(arm);
		return width > 0.0F ? width < SLIM_BELOW : player.getSkin().model() == PlayerModelType.SLIM;
	}

	/** How wide {@code arm}'s box is (pixels), or 0 if it has none (a model another mod rebuilt). */
	private static float width(ModelPart arm) {
		if (arm.isEmpty()) {
			return 0.0F;
		}
		ModelPart.Cube cube = arm.getRandomCube(ANY);
		return cube.maxX - cube.minX;
	}
}
