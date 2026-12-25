package com.jaymospowers.power.nanite.server;

import java.util.HashMap;
import java.util.Map;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;
import org.jspecify.annotations.Nullable;

/**
 * The scan points home: with every scan your game is told where home is from here, and shows it on your screen for as long as
 * the scan's lights last. Home is the hub of a Recall Vial you carry when it's in this world, else your bed (or respawn anchor)
 * when it's in this world, else the world's spawn when that's in this world; in the Nether (or another world you came into) it's
 * where you came in, the portal back; in the End, the way out in the middle. Your cocoons have marks of their own (CocoonLook).
 */
public final class HomeServer {
	private HomeServer() {
	}

	public static final int BED = 0;
	public static final int SPAWN = 1;
	public static final int PORTAL = 2;
	public static final int WAY_OUT = 3;
	public static final int HUB = 4;

	public static void init() {
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> cameInto(player, destination.dimension()));
	}

	/** They've come into another world: where they came in is the way back. */
	private static void cameInto(final ServerPlayer player, final ResourceKey<Level> here) {
		final Map<String, BlockPos> ways = new HashMap<>(player.getAttachedOrElse(NanoAttachments.WAY_BACK, Map.of()));
		ways.put(here.identifier().toString(), player.blockPosition());
		player.setAttached(NanoAttachments.WAY_BACK, Map.copyOf(ways));
	}

	/** Where home is from where this player is now (null: nowhere known in this world). */
	public static NanoPayloads.@Nullable Home home(final ServerPlayer player) {
		final ResourceKey<Level> here = player.level().dimension();
		// a Recall Vial's hub, if you carry one with its hub in this world
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			final net.minecraft.world.item.ItemStack stack = player.getInventory().getItem(slot);
			final net.minecraft.core.GlobalPos hub = stack.is(com.jaymospowers.power.nanite.gadget.Gadgets.RECALL_VIAL) ? stack.get(com.jaymospowers.power.nanite.gadget.Recall.HUB) : null;
			if (hub != null && hub.dimension() == here) {
				return new NanoPayloads.Home(HUB, hub.pos());
			}
		}
		final ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn != null && respawn.respawnData().dimension() == here) {
			return new NanoPayloads.Home(BED, respawn.respawnData().pos());
		}
		final LevelData.RespawnData spawn = player.level().getServer().getRespawnData();
		if (spawn.dimension() == here) {
			return new NanoPayloads.Home(SPAWN, spawn.pos());
		}
		if (here == Level.END) {
			return new NanoPayloads.Home(WAY_OUT, new BlockPos(0, 64, 0));
		}
		final BlockPos portal = player.getAttachedOrElse(NanoAttachments.WAY_BACK, Map.of()).get(here.identifier().toString());
		return portal != null ? new NanoPayloads.Home(PORTAL, portal) : null;
	}

	/** A scan went out: tell their game where home is. */
	public static void scanned(final ServerPlayer player) {
		final NanoPayloads.Home home = home(player);
		if (home != null && ServerPlayNetworking.canSend(player, NanoPayloads.Home.TYPE)) {
			ServerPlayNetworking.send(player, home);
		}
	}
}
