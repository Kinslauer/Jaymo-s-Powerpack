package com.jaymospowers.power.nanite.server;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.pickup.Belongings;
import com.jaymospowers.power.nanite.pickup.PickupFilter;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Drops come to you: with nanites in you and the switch on, anything lying within {@link #REACH} blocks that you
 * could pick up, and can see, is drawn in to you along a thread of cubes (see client PullLook). The game's own pickup
 * then takes it as it reaches you, so every rule about picking things up still holds (and the pop, and the stats).
 *
 * Never what a person dropped or owns (Andy's pick h1, see Belongings), and nothing while you're disguised as a block or a
 * mob (a thread of cubes would give you away). With no room for it it stays where it is, and you're told once (and then only
 * now and then while it stays full).
 */
public final class PullServer {
	private PullServer() {
	}

	/** How far drops come from: this far from you (blocks). */
	public static final double REACH = 3.0;
	/** How fast a drop comes in at most (blocks a tick): slower the last bit of the way. */
	private static final double SPEED = 0.42;
	/** Each player looks for drops this often (ticks). */
	private static final int LOOK_EVERY = 4;
	/** A drop being pulled that still hasn't arrived after this long is let go (ticks): it's stuck on something. */
	private static final int GIVE_UP = 50;
	/** "No room" is said at most this often (ticks): once, then only every five minutes while it stays full. */
	private static final int NO_ROOM_EVERY = 6000;

	/** Who's pulling which drop (by its entity id), and since when (game time). */
	private static final Map<Integer, Pull> PULLS = new HashMap<>();
	/** Players told their inventory is full, and when: once, then again only after a while (or once something is pulled again). */
	private static final Map<UUID, Long> TOLD_FULL = new HashMap<>();

	private record Pull(UUID player, long since) {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(PullServer::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			final UUID id = handler.player.getUUID();
			PULLS.values().removeIf(pull -> pull.player().equals(id));
			TOLD_FULL.remove(id);
		});
	}

	/** Does this player draw drops in right now? */
	public static boolean pulls(final ServerPlayer player) {
		if (player.isSpectator() || !player.isAlive() || player.isSleeping()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.feature(NanoFeatures.PULL) && state.form() != NanoForm.BLOCK && state.form() != NanoForm.MOB;
	}

	private static void tick(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (pulls(player)) {
				final ServerLevel level = player.level();
				if ((level.getGameTime() + player.getId()) % LOOK_EVERY == 0L) {
					look(level, player);
				}
			}
		}
		if (PULLS.isEmpty()) {
			return;
		}
		final Set<Integer> done = new HashSet<>();
		for (Map.Entry<Integer, Pull> entry : PULLS.entrySet()) {
			final ServerPlayer player = server.getPlayerList().getPlayer(entry.getValue().player());
			if (player == null || !pulls(player) || !draw(player.level(), player, entry.getKey(), entry.getValue().since())) {
				done.add(entry.getKey());
			}
		}
		PULLS.keySet().removeAll(done);
	}

	/** Starts pulling whatever this player can pull that isn't being pulled already. */
	private static void look(final ServerLevel level, final ServerPlayer player) {
		final AABB body = player.getBoundingBox();
		boolean full = false;
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, body.inflate(REACH, REACH, REACH), item -> !PULLS.containsKey(item.getId()))) {
			if (!mayPull(player, item) || body.distanceToSqr(item.position()) > REACH * REACH || !seen(level, player, item)) {
				continue;
			}
			if (!room(player, item.getItem())) {
				full = true;
				continue;
			}
			PULLS.put(item.getId(), new Pull(player.getUUID(), level.getGameTime()));
			TOLD_FULL.remove(player.getUUID());
			show(player, item);
		}
		if (full) {
			final Long told = TOLD_FULL.get(player.getUUID());
			if (told == null || level.getGameTime() - told > NO_ROOM_EVERY) {
				TOLD_FULL.put(player.getUUID(), level.getGameTime());
				player.sendOverlayMessage(Txt.t("pull.no_room", "No room for more: your inventory is full"));
			}
		}
	}

	/** Could this player pick this up (in time), and is it theirs to pull? */
	public static boolean mayPull(final ServerPlayer player, final ItemEntity item) {
		if (!item.isAlive() || item.getItem().isEmpty() || item.hasPickUpDelay()) {
			return false;
		}
		// (what you've told your nanites to leave alone, and anything that's somebody's)
		return !PickupFilter.of(player).leaves(item.getItem().getItem()) && Belongings.free(item, player);
	}

	/** Can they see it (from their eyes, or from down by their feet: a drop in a little dip)? Never through a wall. */
	private static boolean seen(final ServerLevel level, final ServerPlayer player, final ItemEntity item) {
		final Vec3 to = item.position().add(0.0, 0.15, 0.0);
		for (Vec3 from : new Vec3[] {player.getEyePosition(), player.position().add(0.0, 0.4, 0.0)}) {
			if (level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	/** Is there room for at least some of it? */
	private static boolean room(final ServerPlayer player, final ItemStack stack) {
		final Inventory inventory = player.getInventory();
		return inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(stack) >= 0;
	}

	/** One tick of pulling a drop in: false once it's gone (picked up), stuck, out of reach, or there's no room left. */
	private static boolean draw(final ServerLevel level, final ServerPlayer player, final int id, final long since) {
		final Entity entity = level.getEntity(id);
		if (!(entity instanceof ItemEntity item) || !item.isAlive() || level.getGameTime() - since > GIVE_UP) {
			return false;
		}
		final Vec3 to = player.position().add(0.0, player.getBbHeight() * 0.45, 0.0);
		final Vec3 gap = to.subtract(item.position());
		final double distance = gap.length();
		if (distance > REACH + 2.0 || !room(player, item.getItem())) {
			return false; // (you walked off, or filled up on the way)
		}
		final double speed = Math.min(SPEED, 0.08 + 0.12 * distance);
		item.setDeltaMovement(distance < 0.05 ? Vec3.ZERO : gap.scale(speed / distance));
		item.needsSync = true;
		return true;
	}

	/** The thread of cubes, for you and everyone who can see you. */
	private static void show(final ServerPlayer player, final ItemEntity item) {
		final NanoPayloads.Pull pull = new NanoPayloads.Pull(player.getId(), item.getId());
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.Pull.TYPE)) {
				ServerPlayNetworking.send(watcher, pull);
			}
		}
	}

	/** Is this drop being pulled by someone right now (for tests)? */
	public static boolean pulling(final ItemEntity item) {
		return PULLS.containsKey(item.getId());
	}
}
