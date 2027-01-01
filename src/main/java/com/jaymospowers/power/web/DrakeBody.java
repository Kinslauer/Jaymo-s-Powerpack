package com.jaymospowers.power.web;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.KeyFrameEvent;
import com.geckolib.cache.animation.keyframeevent.SoundKeyframeData;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Whose body the Black Reef's drakes wear (Andy's pick, 2027-01-01): Raevyx's, by Leon Saint, from Saint's Dragons. His model, animations
 * and skins ship in Jaymo's Kingdoms with his permission and credit ({@code textures/entity/saints/CREDITS.txt} there), and are drawn from
 * there as they are; only the white eyes laid over them are ours ({@code tools/gen_drake_eyes.py}). The pale one
 * ({@link PaleDrake}) is him too, paled as his skin is loaded. Without Kingdoms the drakes keep the Black Panther Mod's symbiote dragon (CC0 1.0).
 *
 * <p>Everything measured off a body is here: how large it's drawn, where its back and its jaws are (blocks, as it flies), how much room it takes.
 */
public final class DrakeBody {
	public static final boolean RAEVYX = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");

	// ---- a drake of the Reef's ----
	/** Raevyx's size a drake is drawn at: eleven blocks from wing to wing. */
	public static final float SCALE = RAEVYX ? 0.25F : 1.0F;
	static final float WIDTH = RAEVYX ? 2.6F : 3.0F, HEIGHT = RAEVYX ? 1.7F : 2.0F, EYES = RAEVYX ? 0.5F : 1.4F;
	static final Vec3 SEAT = RAEVYX ? new Vec3(0.0, 0.56, 0.8) : new Vec3(0.0, 1.7, 0.0);
	/** The corners of its jaws as it's ridden: ahead, up, and out to each side. */
	static final double JAWS_AHEAD = RAEVYX ? 1.6 : 2.6, JAWS_UP = RAEVYX ? 0.25 : 1.3, JAWS_OUT = RAEVYX ? 0.12 : 0.5;

	// ---- the great drake ----
	/** As wide as it ever was (45 blocks from wing to wing), on Raevyx's shorter body. */
	public static final float GREAT_SCALE = RAEVYX ? 1.0F : 8.0F;
	static final float GREAT_WIDTH = RAEVYX ? 10.0F : 14.0F, GREAT_HEIGHT = RAEVYX ? 6.5F : 7.0F, GREAT_EYES = RAEVYX ? 2.5F : 5.0F;
	static final Vec3 GREAT_SEAT = RAEVYX ? new Vec3(0.0, 2.6, 3.05) : new Vec3(0.0, 6.4, 0.0);
	/** How much lower than its feet it reaches as it flies. */
	static final double GREAT_HANGS = RAEVYX ? 1.5 : 0.0;
	/** How long the great drake's wings take to beat once (ticks). */
	static final int GREAT_BEAT = RAEVYX ? 36 : 24;

	// ---- movements ----
	static final RawAnimation FLY = loop("flap", "fly"), GLIDE = loop("fly_glide", "glide"), SINKS = loop("glide_down", "glide"), HOVER = loop("fly_idle", "hover"),
		DIVING = loop("falling", "dive"), REINED = loop("sprint_flap", "dive");
	static final RawAnimation CRASHED = RAEVYX ? loop("stunned", "") : RawAnimation.begin().thenPlay("animation.grendel_dragon.crash").thenLoop("animation.grendel_dragon.landed");
	/** Killed in the air its wings fold and it drops, head first. */
	static final RawAnimation DEATH = RAEVYX ? DIVING : RawAnimation.begin().thenPlayAndHold("animation.grendel_dragon.death");
	/** Chained down; and up again on the ground (his wings shut; the other body has no such movement, and hovers). */
	static final RawAnimation LIES = loop("sit", "landed"), STANDS = loop("idle", "hover");
	private static final RawAnimation ROAR = RawAnimation.begin().thenPlay("animation.raevyx.roar");
	/** Raevyx's flap and his hover hold four beats in 7.2 seconds, and his roar lasts two. */
	private static final float BEAT_TICKS = 36.0F, ROAR_TICKS = 40.0F;
	/** A drake of the Reef's beats faster than the great one: once in this long (ticks). */
	static final float BEAT = 24.0F;

	private DrakeBody() {
	}

	private static RawAnimation loop(String raevyx, String grendel) {
		return RawAnimation.begin().thenLoop(RAEVYX ? "animation.raevyx." + raevyx : "animation.grendel_dragon." + grendel);
	}

	/**
	 * Its movements: {@code moves} says which plays, its wings beating once every {@code beat} ticks; while {@code roars} says how long it
	 * roars for (ticks, 0 when it doesn't), its neck and jaws roar over them.
	 */
	static <T extends LivingEntity & GeoEntity> void register(AnimatableManager.ControllerRegistrar controllers, int blend, float beat, Function<T, RawAnimation> moves, Function<T, Integer> roars) {
		controllers.add(new AnimationController<T>("move", blend, test -> {
			RawAnimation plays = moves.apply(test.animatable());
			test.setControllerSpeed(RAEVYX && (plays == FLY || plays == HOVER) ? BEAT_TICKS / beat : 1.0F);
			return test.setAndContinue(plays);
		}).setSoundKeyframeHandler(DrakeBody::hushed));
		if (!RAEVYX) {
			return;
		}
		controllers.add(new AnimationController<T>("roar", 4, test -> {
			int lasts = test.animatable().isDeadOrDying() ? 0 : roars.apply(test.animatable());
			if (lasts <= 0) {
				if (test.controller().getCurrentRawAnimation() != null) {
					// (so the next one starts from its beginning)
					test.controller().reset();
				}
				return PlayState.STOP;
			}
			test.setControllerSpeed(ROAR_TICKS / lasts);
			return test.setAndContinue(ROAR);
		}).setSoundKeyframeHandler(DrakeBody::hushed));
	}

	/** The sounds keyed in Raevyx's animations are his: a drake has its own voice. */
	private static <T extends Entity & GeoEntity> void hushed(KeyFrameEvent<T, SoundKeyframeData> event) {
	}
}
