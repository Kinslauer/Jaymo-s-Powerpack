package com.jaymospowers.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/**
 * Entity Model Features (LGPL-3.0, by Traben; compiled against, touched only from {@link EmfAccess} and only when it's
 * loaded) runs Fresh Animations: Player Extension's animations on the player model. They move the limbs' pivots as well
 * as turning them, so while one of our own poses is on a player EMF pauses its animations for that player, the way it
 * already does for Better Combat's swings (through Player Animation Library) and for emotes.
 */
public final class EmfCompat {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("entity_model_features");

	private EmfCompat() {
	}

	/**
	 * (0.11.78) Whether EMF has just animated {@code body} for {@code state} (called just before the render layers): then
	 * the pose its parts hold is Fresh Animations', which models drawn over the body must take (CostumeBody).
	 */
	public static boolean bodyAnimated(EntityRenderState state, Model<?> body) {
		return LOADED && body instanceof HumanoidModel<?> humanoid && EmfAccess.animatedNow(state, humanoid);
	}

	/**
	 * Whether a resource pack (Fresh Animations) has replaced this model's own parts through EMF, so the parts aren't
	 * vanilla's shape any more and poses worked out on vanilla's parts don't fit it (PetPoses).
	 */
	public static boolean customModel(Model<?> model) {
		return LOADED && EmfAccess.customModel(model);
	}

	/**
	 * Whether a resource pack has rebuilt this mob's model in its own shape, so our poses must leave its parts alone and
	 * let EMF animate it. Andy: "a few models are broken like the iron golem and wolf". Fresh Animations' golem keeps
	 * vanilla's part names only as handles: its {@code right_arm}, {@code left_arm} and {@code left_leg} are empty,
	 * {@code right_leg} carries both legs, and {@code body} carries the head, both arms and the waist. Its animation also
	 * reads {@code right_arm.rx} and {@code left_leg.rx} to move the body. Its wolf hangs everything off a {@code body}
	 * that vanilla's setupAnim tips a quarter turn. So a pose that turns those parts by name moves the wrong boxes, and
	 * pausing EMF leaves the bare rig, which only looks like a golem or a wolf once it's animated. Humanoid models are
	 * left out: our poses on players and humanoid mobs pause EMF and work with Fresh Animations: Player Extension.
	 */
	public static boolean foreignRig(Model<?> model) {
		return LOADED && !(model instanceof HumanoidModel<?>) && EmfAccess.customModel(model);
	}

	/**
	 * (0.15.147) Keeps EMF paused for a player while one of our poses is on, by EMF's own per-player pause, which nothing
	 * lifts. The pause condition alone isn't enough with Touch'n Motion: its EMF Compat Core lifts EMF's pause for a player
	 * any of its addons holds a pose for (Touch'n Motion's riding pose), and Fresh Animations would come back over ours.
	 * Paused, Touch'n Motion's own gestures step aside too (they run inside EMF's animation).
	 */
	static void hold(int id, boolean posed) {
		if (LOADED) {
			EmfAccess.hold(id, posed);
		}
	}

	static void init() {
		if (LOADED) {
			EmfAccess.registerPause();
		}
	}
}
