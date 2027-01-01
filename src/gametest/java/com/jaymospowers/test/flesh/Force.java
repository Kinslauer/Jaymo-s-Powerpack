package com.jaymospowers.test.flesh;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.resources.Identifier;

/**
 * Test-only: which clip a model plays in place of whatever it would, and which look a player wears, while a census case is
 * filmed. The mixins Forced* ask here. One body is on the set at a time, so nothing says whose. Render thread only.
 */
public final class Force {
	/** A Blockbench clip's name as the census writes it. */
	public static String clip;
	public static AnimationDefinition keys;
	/** A symbiote suit's own model and clip (our enum constant, and the clip's name as the census writes it). */
	public static Object suit;
	public static String suitClip;
	public static Identifier bauble;
	/** A shadowboxing move (our enum constant). */
	public static Object boxing;
	public static net.minecraft.world.entity.player.PlayerModelType arms;
	/** Our KeyframeClip laid on the player's limbs, and how far through it is (0 to 1). */
	public static Object limbs;
	public static float share;
	/** The player's skin has a cape. */
	public static boolean cape;
	/** Seconds into the move. */
	public static float seconds;
	/** How long the forced Blockbench clip is (seconds), once it has been played. */
	public static float length;
	/** How often the forced clip was played: 0 after a drawing means the model never plays it. */
	public static int played;
	private static boolean done, inside;
	private static final Map<KeyframeAnimation, AnimationDefinition> MADE_OF = new WeakHashMap<>();

	private Force() {
	}

	static void nothing() {
		clip = suitClip = null;
		keys = null;
		limbs = null;
		cape = false;
		share = 0.0F;
		suit = boxing = null;
		bauble = null;
		arms = null;
		seconds = length = 0.0F;
		played = 0;
		done = false;
	}

	/** A model is put back to rest, so the clip goes on it afresh. */
	public static void fresh() {
		done = false;
	}

	public static void made(final KeyframeAnimation animation, final AnimationDefinition of) {
		MADE_OF.put(animation, of);
	}

	/** A Blockbench model is about to play a clip: true if it mustn't (the forced one was played instead). */
	public static boolean blockbench(final Object model) {
		if (clip == null || inside) {
			return false;
		}
		final Map<?, ?> has = (Map<?, ?>) Mods.get(model, "anims");
		for (Object name : has.keySet()) {
			if (Names.part(name.toString()).equals(clip)) {
				length = Mods.get(has.get(name), "length") instanceof Float f ? f : 0.0F;
				if (!done) {
					inside = true;
					Mods.on(model, "play", name, seconds, 1.0F);
					inside = false;
					done = true;
					played++;
				}
				return true;
			}
		}
		return false;
	}

	/** The forced clip of a suit's model, or null: none, or the model hasn't got it. */
	public static Object suitClip(final Object model) {
		if (suitClip != null) {
			for (Map.Entry<?, ?> each : ((Map<?, ?>) Mods.get(model, "animations")).entrySet()) {
				if (Names.part(each.getKey().toString()).equals(suitClip)) {
					played++;
					return each.getValue();
				}
			}
		}
		return null;
	}

	/** The player's model has been posed by all there is. */
	public static void limbs(final net.minecraft.client.model.HumanoidModel<?> model) {
		if (limbs != null && Boolean.TRUE.equals(Mods.call("com.jaymospowers.client.fx.AvatarCastingPoses", "apply", model, limbs, share, 1.0F))) {
			played++;
		}
	}

	/** As {@link #blockbench}, for vanilla's keyframes. */
	public static boolean keyframes(final KeyframeAnimation animation) {
		if (keys == null || inside) {
			return false;
		}
		if (MADE_OF.get(animation) == keys && !done) {
			inside = true;
			animation.apply((long) (seconds * 1000.0F), 1.0F);
			inside = false;
			done = true;
			played++;
		}
		return true;
	}
}
