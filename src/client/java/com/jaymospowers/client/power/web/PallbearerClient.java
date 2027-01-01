package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.PallJoint;
import com.jaymospowers.power.web.Pallbearer;
import com.jaymospowers.power.web.pall.PallBody;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Walking the {@link Pallbearer}, on your own side: left click stamps, right click swats, and from behind it you see the whole of it. */
public final class PallbearerClient {
	/** From behind: how far back and how high over its brow the view sits (blocks). */
	private static final double BACK = PallBody.HEIGHT * 1.05, UP = PallBody.HEIGHT * 0.06;

	private PallbearerClient() {
	}

	public static void init() {
		EntityRenderers.register(Pallbearer.TYPE, PallbearerRenderer::new);
		EntityRenderers.register(Pallbearer.JOINT, NoopRenderer<PallJoint>::new);
		ClientPreAttackCallback.EVENT.register((minecraft, player, clicks) -> {
			if (!walking(player)) {
				return false;
			}
			if (clicks > 0) {
				ClientPlayNetworking.send(new Pallbearer.Bids(0));
			}
			return true;
		});
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			if (minecraft.player == null || minecraft.gui.screen() != null || !walking(minecraft.player)) {
				return;
			}
			boolean swats = false;
			while (minecraft.options.keyUse.consumeClick()) {
				swats = true;
			}
			if (swats) {
				ClientPlayNetworking.send(new Pallbearer.Bids(1));
			}
		});
		// (nothing in hand is used from up there)
		UseItemCallback.EVENT.register((player, level, hand) -> level.isClientSide() && walking(player) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	static boolean walking(Player player) {
		return player.getVehicle() instanceof Pallbearer;
	}

	/** Where the view sits behind the one {@code player} is walking, or null if they aren't. */
	public static @Nullable Vec3 view(LocalPlayer player, float partial) {
		return walking(player) ? player.getEyePosition(partial).subtract(player.getViewVector(partial).scale(BACK)).add(0.0, UP, 0.0) : null;
	}
}
