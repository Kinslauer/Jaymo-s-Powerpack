package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NaniteBody;
import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * What still holds a nanite body (Andy's nanite picks E9, G5 and Q4): streaming through as a body (SlipRules) doesn't get
 * you out of a jail cell or through a locked door, and a captive's collar or rope keeps your nanites from coming apart
 * into the scout swarm until it's broken. The swarm itself, once you're one, gets through both. Kingdoms keeps the
 * cells, the locks and the shackles; this asks it (by reflection, it's another mod) and keeps the answer on the player,
 * synced to their own game, which does the moving.
 */
public final class HeldRules {
	/** In the cells. */
	public static final int JAILED = 1;
	/** Collared or roped to a stake. */
	public static final int TETHERED = 2;
	/** How often the answer is asked again (ticks). */
	private static final int EVERY = 10;

	/** What holds this player now ({@link #JAILED}, {@link #TETHERED}); synced to them. */
	public static final AttachmentType<Integer> HELD = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "held"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private static final @Nullable MethodHandle JAILED_AT = find("Busts", "jailed", MethodType.methodType(boolean.class, ServerPlayer.class));
	private static final @Nullable MethodHandle TETHERED_AT = find("Shackles", "tethered", MethodType.methodType(boolean.class, Player.class));
	private static final @Nullable MethodHandle LOCKED = find("Locks", "shut", MethodType.methodType(boolean.class, Level.class, BlockPos.class));

	private HeldRules() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				final int was = player.getAttachedOrElse(HELD, 0);
				int now = 0;
				if (NanoAttachments.get(player).absorbed() || RubberRules.rubber(player)) {
					now = (ask(JAILED_AT, player) ? JAILED : 0) | (ask(TETHERED_AT, player) ? TETHERED : 0);
				}
				if (now != was) {
					if (now == 0) {
						player.removeAttached(HELD);
					} else {
						player.setAttached(HELD, now);
					}
				}
			}
		});
	}

	/** Held by this ({@link #JAILED}, {@link #TETHERED}) right now, as the player's own game last heard. */
	public static boolean held(final Player player, final int what) {
		return (player.getAttachedOrElse(HELD, 0) & what) != 0;
	}

	/**
	 * This block holds a body streaming through (not the swarm): a jailed player's every bar and door, and a locked door
	 * (or gate or hatch) for anyone.
	 */
	public static boolean holdsBody(final Player player, final BlockState state, final Level level, final BlockPos pos) {
		if (held(player, JAILED)) {
			return true;
		}
		if (LOCKED == null || !(state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof FenceGateBlock)) {
			return false;
		}
		try {
			return (boolean) LOCKED.invoke(level, pos);
		} catch (Throwable e) {
			return false;
		}
	}

	private static boolean ask(final @Nullable MethodHandle handle, final Object player) {
		if (handle == null) {
			return false;
		}
		try {
			return (boolean) handle.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	private static @Nullable MethodHandle find(final String cls, final String method, final MethodType type) {
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms." + cls), method, type);
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}
}
