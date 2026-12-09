package com.jaymospowers.power.nanite.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.jaymospowers.power.nanite.form.NanoTools;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The nano tool's other hand: what a block dug with the nano tool drops goes straight into your inventory (whatever
 * doesn't fit still falls out, the usual way), and everyone who can see you (with the mod) sees your other arm dart
 * out as a chain of nanites, grab it where it popped out and pull it in (see GrabLook).
 *
 * It never slows digging down or changes what you get: the drops are worked out the normal way (Fortune, Silk Touch,
 * the game's drop rule and all), they're simply yours the moment the block breaks, and the arm is only the look of it.
 * What drops from the block (and the Seed Nanites in it, and anything that comes off with it, like a torch on its
 * side), not what was in it: a chest's contents still spill out, and experience still comes as orbs.
 */
public final class DropGrab {
	private DropGrab() {
	}

	/** The player whose nano tool is breaking a block right now (what it drops is theirs), or null. */
	private static @Nullable ServerPlayer digging;
	/** What went into their inventory from this block, to show in the arm (a few at most). */
	private static final List<ItemStack> TAKEN = new ArrayList<>();
	/** Where the first of it popped out. */
	private static @Nullable Vec3 spot;

	/** The block being dug (only drops right around it are caught). */
	private static @Nullable Vec3 block;

	/**
	 * A block is about to be dug by this player: catch what it drops if they're digging with a nano tool (its own drops,
	 * the Seed Nanites that drop out of it, and anything that comes off with it, like a torch on its side).
	 */
	public static void begin(final ServerPlayer player, final net.minecraft.core.BlockPos pos) {
		digging = NanoTools.active(player) ? player : null;
		block = Vec3.atCenterOf(pos);
		TAKEN.clear();
		spot = null;
	}

	/** (After every tick, in case a break never finished: nothing else gets caught by mistake.) */
	public static void forget() {
		digging = null;
		block = null;
		TAKEN.clear();
		spot = null;
	}

	/** The block has dropped everything: show the grab to whoever can see it. */
	public static void end() {
		final ServerPlayer player = digging;
		digging = null;
		block = null;
		if (player == null || TAKEN.isEmpty() || spot == null) {
			TAKEN.clear();
			return;
		}
		final NanoPayloads.Grab grab = new NanoPayloads.Grab(player.getId(), (float) spot.x, (float) spot.y, (float) spot.z, List.copyOf(TAKEN));
		TAKEN.clear();
		spot = null;
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.Grab.TYPE)) {
				ServerPlayNetworking.send(watcher, grab);
			}
		}
	}

	/**
	 * A drop about to fall out into the world (the game has already decided it drops at all): if it's from a block a
	 * nano tool is digging, into the digger's inventory with as much of it as fits. True when all of it went in (so it
	 * never appears in the world); otherwise the rest falls out as usual.
	 */
	public static boolean take(final Level level, final ItemEntity item) {
		final ServerPlayer player = digging;
		if (player == null || player.level() != level || player.isRemoved() || !player.isAlive()) {
			return false;
		}
		final ItemStack stack = item.getItem();
		final Vec3 dug = block;
		if (stack.isEmpty() || dug == null || item.position().distanceToSqr(dug) > 2.5 * 2.5) {
			return false;
		}
		final ItemStack before = stack.copy();
		player.getInventory().add(stack);
		final int taken = before.getCount() - stack.getCount();
		if (taken <= 0) {
			return false; // no room: it falls out like any drop
		}
		player.awardStat(Stats.ITEM_PICKED_UP.get(before.getItem()), taken);
		if (spot == null) {
			spot = item.position();
		}
		if (TAKEN.size() < 3) {
			TAKEN.add(before.copyWithCount(taken));
		}
		if (stack.isEmpty()) {
			return true;
		}
		item.setItem(stack.copy());
		return false;
	}
}
