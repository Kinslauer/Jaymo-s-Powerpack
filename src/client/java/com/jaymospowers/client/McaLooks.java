package com.jaymospowers.client;

import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;

/**
 * (0.21.13) Where a look laid over a player's skin goes when MCA draws the player. Andy (2026-11-05): "is anything else
 * drawn on the player model instead of where it needs to be?" With MCA, a player is drawn as MCA's villager body (its
 * own head size, its own face and eyes, posed from the copy of the body its skin layer takes). A look drawn on the
 * player renderer's own model is posed a second time on its own and comes apart from that body as it moves, and eyes
 * found on the player's Mojang skin sit where that skin's eyes are, not on MCA's face. Kingdoms does the same
 * ({@code VampireLooks.skinBody/glowBody/faceEyes}). MCA's classes are touched only in {@link McaSkin}.
 */
public final class McaLooks {
	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");

	private McaLooks() {
	}

	/** The body to lay skin-deep looks on: MCA's skin body in MCA's pose when MCA draws this player, else {@code parent}. */
	public static PlayerModel skinBody(PlayerModel parent) {
		PlayerModel mca = MCA ? McaSkin.marks(parent) : null;
		return mca != null ? mca : parent;
	}

	/** The body to lay glowing looks on: MCA's, just over its face, when MCA draws this player, else {@code parent}. */
	public static PlayerModel glowBody(PlayerModel parent) {
		PlayerModel mca = MCA ? McaSkin.glow(parent) : null;
		return mca != null ? mca : parent;
	}

	/**
	 * Whether MCA draws the body with this render state (the villager look). Its arms are then always wide (4 pixels,
	 * whatever the player's Mojang skin is), and posed from the copy of the body its skin layer took ({@link #poseLikeBody}).
	 */
	public static boolean villagerBody(Object state) {
		return MCA && McaSkin.villagerBody(state);
	}

	/**
	 * Something drawn on a player as a model of its own, posed as MCA's look is: call it at the end of that model's
	 * setupAnim. A model that only runs setupAnim from the render state misses whatever posed the body as it was submitted
	 * (Better Combat's animations, held poses), which MCA's look carries, and comes apart from the body it's on. True if
	 * it took MCA's pose: the model is then a {@link PosedCopy} this draw (our poses are in that copy already).
	 */
	public static boolean poseLikeBody(Object state, net.minecraft.client.model.HumanoidModel<?> model) {
		return MCA && McaSkin.poseLikeBody(state, model);
	}

	/** Whether your own first-person hand is MCA's villager arm (always wide), not the game's own skin arm. */
	public static boolean drawsHand(java.util.UUID player, boolean right) {
		return MCA && McaSkin.drawsHand(player, right);
	}

	/** Glowing eyes: on a player MCA draws, MCA's own eye pixels lit {@code color}; else {@code fromSkin}. */
	public static Identifier faceEyes(AvatarRenderState state, PlayerModel parent, int color, Supplier<Identifier> fromSkin) {
		if (MCA && McaSkin.draws(parent)) {
			Identifier eyes = McaSkin.eyes(state, color | 0xFF000000);
			if (eyes != null) {
				return eyes;
			}
		}
		return fromSkin.get();
	}
}
