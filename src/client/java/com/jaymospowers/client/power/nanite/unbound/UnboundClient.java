package com.jaymospowers.client.power.nanite.unbound;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.power.nanite.NanoInput;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.unbound.Unbound;
import com.jaymospowers.power.nanite.unbound.UnboundKinds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * The Unbound's keys (Andy's nanite mob pick u2): Back + the ultimate key as the scout swarm sets it off, the ultimate key
 * splits and joins it, left click streams cubes, right click dives (a tap) or draws the spear (a hold).
 */
public final class UnboundClient {
	private static boolean ultimateWas;
	/** The press of the ultimate key that's down now went to The Unbound (so it stays its till it's let go). */
	private static boolean mine;
	private static boolean firing;
	private static boolean aiming;

	private UnboundClient() {
	}

	public static void init() {
		EntityRendererRegistry.register(UnboundKinds.CUBE, UnboundCubeRenderer::new);
		EntityRendererRegistry.register(UnboundKinds.PIECE, UnboundPieceRenderer::new);
		LevelRenderEvents.COLLECT_SUBMITS.register(UnboundCloud::draw);
		ClientTickEvents.END_CLIENT_TICK.register(UnboundClient::tick);
	}

	/** Is the ultimate key The Unbound's for this player now (so neither their power nor their Rig answers it)? */
	public static boolean takes(final LocalPlayer player) {
		return mine || Unbound.on(player)
			|| NanoAttachments.get(player).form() == NanoForm.SWARM && Unbound.opened(player) && Minecraft.getInstance().options.keyDown.isDown();
	}

	private static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			ultimateWas = mine = firing = aiming = false;
			return;
		}
		final boolean free = minecraft.gui.screen() == null;
		final boolean ultimate = free && JaymosPowersClient.ultimateKey().isDown();
		if (ultimate && !ultimateWas && takes(player)) {
			mine = true;
			act(Unbound.on(player) ? NanoPayloads.Action.UNBOUND_SPLIT : NanoPayloads.Action.UNBOUND);
		} else if (!ultimate) {
			mine = false;
		}
		ultimateWas = ultimate;
		final boolean on = Unbound.on(player);
		final boolean fire = on && free && minecraft.options.keyAttack.isDown();
		if (fire != firing) {
			firing = fire;
			if (on) {
				act(fire ? NanoPayloads.Action.UNBOUND_FIRE : NanoPayloads.Action.UNBOUND_UNFIRE);
			}
		}
		final boolean aim = on && free && minecraft.options.keyUse.isDown();
		if (aim != aiming) {
			aiming = aim;
			if (on) {
				act(aim ? NanoPayloads.Action.UNBOUND_AIM : NanoPayloads.Action.UNBOUND_UNAIM);
			}
		}
	}

	private static void act(final int action) {
		NanoInput.send(new NanoPayloads.Action(action));
	}
}
