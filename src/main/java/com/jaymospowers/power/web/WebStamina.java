package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * The tendrils tire. A bonded web slinger has a stamina (0 to {@link #MAX}, in tenths of a point) that the symbiote's
 * heavier tendril moves spend: Tendril Grab, Web Zip, Yank, the Lash, and every tick of clinging to a wall (Wall Crawl,
 * or a parkour cling). It comes back at rest, {@link #REST_TICKS} after the last spend. Out of it the moves refuse with
 * a line (rate-limited), and the client lets go of the wall below {@link #CLING_MIN}. Synced to its owner for the HUD.
 * Creative spends nothing.
 * <p>
 * On Wall Crawl's climb it doesn't drop you all at once: out of stamina the walking tendrils let go one at a time
 * ({@link #climb}, {@link #SLIP}; the upper ones first, every {@link WebStrainClimb#slipEvery} ticks), you slow and slide
 * lower with each, and with the last you fall. Hanging on is effort, so no rest comes while you hang there; off the wall
 * (on the ground or a ledge) they all take hold again and the rest begins.
 */
public final class WebStamina {
	/** A full stamina (tenths of a point). */
	public static final int MAX = 1000;
	/** What each move costs. */
	public static final int GRAB = 80, ZIP = 100, YANK = 80, LASH = 120;
	/** What a tick of clinging costs (about 25 seconds from full), and the least stamina a cling can start or go on with. */
	public static final int CLING_TICK = 2, CLING_MIN = 40;
	/** Ticks after the last spend before it comes back, how often it is topped up, and by how much (about 6 seconds from empty). */
	public static final int REST_TICKS = 30, REGEN_EVERY = 4, REGEN_STEP = 32;
	/** The least gap between its complaints (ticks), and how many lines it has for them. */
	private static final int COMPLAIN_GAP = 60, COMPLAINTS = 3;

	/** Stamina, 0 to {@link #MAX}. Saved, and synced to its owner for the HUD. */
	public static final AttachmentType<Integer> STAMINA = AttachmentRegistry.create(JaymosPowers.id("web_stamina"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/**
	 * How many of the walking tendrils have let go on Wall Crawl's climb for want of stamina (0: all hold). Synced to
	 * everyone, so the ones that have let go are drawn hanging free.
	 */
	public static final AttachmentType<Integer> SLIP = AttachmentRegistry.create(JaymosPowers.id("web_climb_slip"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** A tendril letting go: the jolt on your screen. */
	private static final float SLIP_SHAKE = 0.3F;

	/** Game time of each player's last spend and last complaint (server only). */
	private static final Map<UUID, Long> SPENT = new HashMap<>();
	private static final Map<UUID, Long> COMPLAINED = new HashMap<>();

	private WebStamina() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.tickCount % REGEN_EVERY == 0) {
					regen(player);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SPENT.remove(handler.getPlayer().getUUID());
			COMPLAINED.remove(handler.getPlayer().getUUID());
		});
	}

	/** Its stamina (tenths of a point); readable on both sides. */
	public static int get(Player player) {
		return Mth.clamp(player.getAttachedOrElse(STAMINA, MAX), 0, MAX);
	}

	/** Whether stamina matters for this player: bonded, and not in creative. */
	private static boolean applies(Player player) {
		return WebSymbiote.isBonded(player) && !player.isCreative();
	}

	/** Whether the player has {@code cost} to spend; if not, it says so (rate-limited). Spends nothing. */
	public static boolean afford(ServerPlayer player, int cost) {
		if (!applies(player) || get(player) >= cost) {
			return true;
		}
		complain(player);
		return false;
	}

	/** Spends {@code cost} (down to nothing); no check, no line: ask {@link #afford} first. */
	public static void spend(ServerPlayer player, int cost) {
		cost = com.jaymospowers.combat.strings.AbilityLinks.cost(player, cost); // a linked ability costs less
		if (!applies(player)) {
			return;
		}
		set(player, get(player) - cost);
		SPENT.put(player.getUUID(), player.level().getGameTime());
	}

	/** {@link #afford} then {@link #spend}: false (with its line) when the move is refused. */
	public static boolean pay(ServerPlayer player, int cost) {
		if (!afford(player, cost)) {
			return false;
		}
		spend(player, cost);
		return true;
	}

	/** A cling may start: there is enough stamina to hold on (says so if not). */
	public static boolean canCling(ServerPlayer player) {
		if (!applies(player) || get(player) >= CLING_MIN) {
			return true;
		}
		complain(player);
		return false;
	}

	/** One tick of clinging: spends it; false (with its line) once there is too little to hold on. */
	public static boolean cling(ServerPlayer player) {
		if (!applies(player)) {
			return true;
		}
		if (get(player) < CLING_MIN) {
			complain(player);
			return false;
		}
		spend(player, CLING_TICK);
		return true;
	}

	/** How many walking tendrils have let go on the climb (either side). */
	public static int slipped(Player player) {
		return player.getAttachedOrElse(SLIP, 0);
	}

	/**
	 * One tick on Wall Crawl's climb: spends stamina while there is some; out of it, the walking tendrils let go one at a
	 * time (see {@link #SLIP}). False once the last has let go: the climb can't hold you.
	 */
	public static boolean climb(ServerPlayer player) {
		if (!applies(player)) {
			offClimb(player);
			return true;
		}
		int slip = slipped(player);
		int walkers = WebStrainClimb.walkers(player);
		if (slip == 0) {
			if (get(player) >= CLING_MIN) {
				spend(player, CLING_TICK);
				return true;
			}
			// out of it: the first one's grip goes
			complain(player);
			slip(player, 1);
			return true;
		}
		// hanging on is effort: no rest while it holds you up
		SPENT.put(player.getUUID(), player.level().getGameTime());
		if (slip >= walkers) {
			return false;
		}
		if (player.tickCount % WebStrainClimb.slipEvery(player) == 0) {
			slip(player, slip + 1);
			return slip + 1 < walkers;
		}
		return true;
	}

	/** Off the climb (on the ground, or let go): every tendril takes hold again. */
	public static void offClimb(ServerPlayer player) {
		if (player.hasAttached(SLIP)) {
			player.removeAttached(SLIP);
		}
	}

	/** One more tendril lets go: a wet tear, lower each time, and a jolt on your screen. */
	private static void slip(ServerPlayer player, int slip) {
		player.setAttached(SLIP, slip);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.SLIME_SQUISH,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 0.9F - slip * 0.08F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.HONEY_BLOCK_SLIDE,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 0.7F + slip * 0.05F);
		com.jaymospowers.core.Shakes.send(player, SLIP_SHAKE);
	}

	/** The client's check: too tired to hold a wall. */
	public static boolean tired(Player player) {
		return applies(player) && get(player) < CLING_MIN;
	}

	private static void complain(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long was = COMPLAINED.get(player.getUUID());
		if (was != null && now - was >= 0 && now - was < COMPLAIN_GAP) {
			return;
		}
		COMPLAINED.put(player.getUUID(), now);
		WebSymbiote.whisper(player, "stamina.tired." + (1 + player.getRandom().nextInt(COMPLAINTS)));
	}

	private static void regen(ServerPlayer player) {
		int now = get(player);
		if (now >= MAX) {
			return;
		}
		Long spent = SPENT.get(player.getUUID());
		if (spent != null && player.level().getGameTime() - spent < REST_TICKS) {
			return;
		}
		set(player, now + REGEN_STEP);
	}

	private static void set(ServerPlayer player, int value) {
		int next = Mth.clamp(value, 0, MAX);
		if (next != get(player) || !player.hasAttached(STAMINA)) {
			player.setAttached(STAMINA, next);
		}
	}
}
