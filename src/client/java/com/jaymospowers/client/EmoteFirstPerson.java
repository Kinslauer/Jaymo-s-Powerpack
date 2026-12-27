package com.jaymospowers.client;

import com.jaymospowers.core.Emotes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The ] wheel's emotes in your own first-person view (Andy, 2026-12-03: "why not? the clap happens on the model no?
 * ... we should see it regardless"). With First-person Model your own body shows them (EmotePose on its arms). Without
 * it the game draws only the two held-item hands, so the emotes that use the hands draw them here
 * ({@code mixin.EmoteFirstPersonMixin}), in place of the usual hands, while they last: the clap's hands meeting before
 * you, the wave, the beckon, the whistle's and the shush's hand up to the mouth, both cupped for the bird call, the snap
 * out at chest height, both arms flung up for the cheer, and the Hails wheel's thumb to the nose and backhand wave off.
 * The laugh, the bow, the stomp, the spit and the hair tie (the hands up behind the head) keep the hands out of sight.
 * <p>
 * Each arm is placed by a pivot below the view {x, y, z} (x toward its own side), how far it tips forward and how far it
 * leans in (degrees), then vanilla's own placement undone ({@link LedgePose#undoVanillaArm}); it rises in from below.
 */
public final class EmoteFirstPerson {
	/** How far below its place an arm starts as it eases in (view units). */
	static final float RISE = 0.6F;

	/** One arm's place: pivot, tip forward, lean in (degrees). */
	public record Place(float x, float y, float z, float tip, float lean) {
	}

	/** What the hands are doing now: which arms show, where, and how far eased in. */
	public record Hands(@Nullable Place main, @Nullable Place off, float k) {
	}

	private EmoteFirstPerson() {
	}

	/** The emote {@code player} is making that shows the hands in first person, or null. */
	public static @Nullable Hands hands(Player player, float partialTicks) {
		float c = Emotes.clapping(player, partialTicks);
		if (c >= 0.0F) {
			float k = Mth.clamp((Emotes.CLAP_HOLD - c) / 5.0F, 0.0F, 1.0F) * Mth.clamp((c + 3.0F) / 3.0F, 0.0F, 1.0F);
			float open = Mth.clamp(c / Emotes.CLAP_OPEN, 0.0F, 1.0F);
			open = 1.0F - (1.0F - open) * (1.0F - open);
			Place p = new Place(0.36F, -0.95F, -0.6F, 15.0F, Mth.lerp(open, 40.0F, 30.0F));
			return new Hands(p, p, smooth(k));
		}
		float w = Emotes.whistling(player, partialTicks);
		if (w >= 0.0F) {
			return new Hands(new Place(0.30F, -0.88F, -0.45F, 8.0F, 22.0F), null, EmotePose.ease(w, Emotes.WHISTLE_TICKS));
		}
		float wave = Emotes.waving(player, partialTicks);
		if (wave >= 0.0F) {
			return new Hands(new Place(0.42F, -0.6F, -0.6F, 5.0F, -8.0F + 14.0F * Mth.sin(wave * 0.55F)), null, EmotePose.ease(wave, Emotes.WAVE_TICKS));
		}
		float b = Emotes.taunting(player, partialTicks);
		if (b >= 0.0F) {
			float curl = Math.max(0.0F, Mth.sin(b * 0.42F));
			return new Hands(new Place(0.30F, -0.8F, -0.7F, 40.0F + 30.0F * curl, 10.0F), new Place(0.36F, -0.85F, -0.7F, 50.0F, 5.0F),
				EmotePose.ease(b, Emotes.TAUNT_TICKS));
		}
		float g = Emotes.gestureTime(player, partialTicks);
		if (g < 0.0F) {
			return null;
		}
		int kind = Emotes.gesture(player);
		float k = EmotePose.ease(g, Emotes.TICKS[kind - Emotes.SNAP]);
		return switch (kind) {
			case Emotes.SNAP -> {
				float flick = g > 3.0F && g < 6.0F ? 6.0F : 0.0F;
				yield new Hands(new Place(0.42F, -0.9F, -0.6F, 25.0F + flick, 8.0F + flick), null,
					Mth.clamp(Math.min(g, Emotes.TICKS[0] - g) / 3.0F, 0.0F, 1.0F));
			}
			case Emotes.SHUSH -> new Hands(new Place(0.28F, -0.84F, -0.45F, 8.0F, 25.0F), null, k);
			// (the Hails wheel's slights: the thumb to the nose, waggled; a backhand flick away. A spit keeps the hands down)
			case Emotes.RUDE -> new Hands(new Place(0.28F, -0.84F, -0.45F, 8.0F, 25.0F + 8.0F * Mth.sin(g * 1.6F)), null, k);
			case Emotes.WAVE_OFF -> {
				float flick = Mth.clamp((g - 6.0F) / 5.0F, 0.0F, 1.0F);
				yield new Hands(new Place(0.36F, -0.8F, -0.6F, 20.0F, Mth.lerp(flick * flick * (3.0F - 2.0F * flick), 30.0F, -25.0F)), null, k);
			}
			case Emotes.KNOCK -> {
				float rap = g > 3.0F && g < 15.0F ? 12.0F * Math.max(0.0F, Mth.sin((g - 3.0F) * 1.05F)) : 0.0F;
				yield new Hands(new Place(0.38F, -0.85F, -0.55F, 20.0F - rap, 5.0F), null, k);
			}
			case Emotes.BIRD_CALL -> {
				Place p = new Place(0.30F, -0.88F, -0.45F, 8.0F, 22.0F);
				yield new Hands(p, p, k);
			}
			case Emotes.CHEER -> {
				float pump = 0.05F * Mth.sin(g * 0.7F);
				yield new Hands(new Place(0.45F, -0.45F + pump, -0.55F, -5.0F, -10.0F), new Place(0.45F, -0.45F - pump, -0.55F, -5.0F, -10.0F), k);
			}
			default -> null;
		};
	}

	/** Places one arm ({@code main}: the main hand's) as {@code place} says, eased in by {@code k}; vanilla's own placement undone. */
	public static void place(PoseStack poseStack, Place place, float k, HumanoidArm arm, float equip) {
		float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		poseStack.translate(side * place.x, place.y - (1.0F - k) * RISE, place.z);
		poseStack.rotateDegrees(Axis.XP, -place.tip);
		// (model space faces the other way: the arm's own side is -x there)
		poseStack.rotateDegrees(Axis.YP, 180.0F);
		poseStack.rotateDegrees(Axis.ZP, -side * place.lean);
		LedgePose.undoVanillaArm(poseStack, side, equip);
	}

	private static float smooth(float k) {
		return k * k * (3.0F - 2.0F * k);
	}
}
