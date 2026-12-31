package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.FightMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.45, Andy's NOEA picks) Lock-on, the server half, for everyone (Andy: "make lock on middle mouse, and it should
 * work across the board"). The client picks the living thing nearest the crosshair and sends its id ({@link Packet});
 * the server checks it (alive, in sight, within {@link #RANGE}) and keeps it. The client turns the camera to it, so
 * every power, bow and blow aims there; a Z Fighter's hold combo, Flash Step and ki blasts also aim at it directly
 * ({@link #target}, {@link #aim}). It lets go on its own past {@link #RANGE}, or after {@link #BLIND_TICKS} out of sight.
 * The packet also says which region of the target the scroll wheel picked ({@link LockOnRegions}): his hits on it land
 * there, and {@link #aim} goes there.
 * <p>Out of combat mode the lock is the social one (Andy, 2026-12-01: "outside of combat mode, the lock on is a
 * single small dot, only to signify what you are looking at"): it is kept, and Kingdoms reads it ({@link #focus}) for whom
 * you greet, compliment or antagonize, but {@link #target} says no one and {@link #LOCKED} is off, so nothing of a fight
 * follows it. Turn combat mode on and the same lock is the fight's.
 * <p>Andy (2026-12-01): "even in combat mode, the lock on changes to a dot if you are unseen by the target, so that when you
 * get close you get the stealth takedown/kill prompt". While the one locked hasn't seen you ({@link #unseen}: Kingdoms'
 * senses where it's loaded) the player carries {@link #UNSEEN}, and their client draws the dot instead of the bracket,
 * combat mode or not.
 */
public final class LockOn {
	public static final double RANGE = 32.0;
	/** Extra range for keeping an existing lock at the edge of acquisition range. */
	public static final double SLACK = 4.0;
	/** Ticks out of sight before the lock lets go (a pillar flickering past isn't losing sight). */
	public static final int BLIND_TICKS = 50;

	/**
	 * Client to server: lock onto entity {@code id}, or let go (-1), aiming at {@code region} of it
	 * ({@link LockOnRegions.Region}'s ordinal; the scroll wheel picks it).
	 */
	public record Packet(int id, int region) implements CustomPacketPayload {
		public static final Type<Packet> TYPE = new Type<>(JaymosPowers.id("lock_on"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Packet> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.id);
				buf.writeVarInt(p.region);
			},
			buf -> new Packet(buf.readVarInt(), buf.readVarInt()));

		/** A lock on {@code id} aimed at the torso (Kingdoms' Battle Stance builds this one by reflection). */
		public Packet(int id) {
			this(id, LockOnRegions.Region.TORSO.ordinal());
		}

		@Override
		public Type<Packet> type() {
			return TYPE;
		}
	}

	private static final class Lock {
		final UUID target;
		final LockOnRegions.Region region;
		int blind;
		/** Whether this lock, held as the social one, has been put in {@link #HAILED} yet. */
		boolean hailed;

		Lock(UUID target, LockOnRegions.Region region) {
			this.target = target;
			this.region = region;
		}
	}

	private static final Map<UUID, Lock> LOCKS = new HashMap<>();
	/**
	 * (Motion patch 1) On a player while they're locked onto something, synced to everyone so every client draws their
	 * fighter's side-step ({@code client.BodyMotion}). Only whether, never who.
	 */
	public static final AttachmentType<Boolean> LOCKED = AttachmentRegistry.create(JaymosPowers.id("locked_on"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** On a player whose locked target hasn't seen them, synced to that player alone: the lock is drawn as a dot. */
	public static final AttachmentType<Boolean> UNSEEN = AttachmentRegistry.create(JaymosPowers.id("lock_unseen"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
	/**
	 * Andy (2026-12-04): everyone this player has hailed (held with the social lock, out of combat mode), oldest first, at
	 * most {@link #HAILED_MAX}. Synced to them alone: Jade shows the panel of anyone in it under their crosshair
	 * ({@code client.compat.JadeOnHails}).
	 */
	public static final AttachmentType<List<UUID>> HAILED = AttachmentRegistry.create(JaymosPowers.id("hailed"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()).copyOnDeath()
			.syncWith(UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));
	/** The most people {@link #HAILED} remembers; the longest-ago are forgotten first. */
	static final int HAILED_MAX = 512;
	/** Ticks between checks of whether the locked one has seen you. */
	static final int UNSEEN_EVERY = 5;
	/** Out of the front of its view, past this cosine, a target doesn't see you (without Kingdoms). */
	static final double BEHIND_COS = 0.0;
	/**
	 * Whether {@code target} hasn't seen {@code player}. Without Kingdoms: not set on them, not hurt by them lately, and them
	 * behind it or out of its sight. Kingdoms swaps in its senses ({@code Senses.unaware}: the light, sneaking, its view cone).
	 */
	public static BiPredicate<ServerPlayer, LivingEntity> unseen = LockOn::unseenByDefault;
	/** (0.17.130) The client's own lock (LockOnClient fills it in), so code run on both sides can ask either. */
	public static Function<Player, @Nullable LivingEntity> clientTarget = player -> null;
	/** The client's own picked region (LockOnClient fills it in). */
	public static Function<Player, LockOnRegions.Region> clientRegion = player -> LockOnRegions.Region.TORSO;

	private LockOn() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Packet.TYPE, Packet.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Packet.TYPE, (payload, ctx) -> set(ctx.player(), payload.id(), payload.region()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> drop(handler.player));
		LockOnRegions.init();
		HailSight.init();
	}

	private static void set(ServerPlayer player, int id, int region) {
		if (id < 0 || !player.isAlive()) {
			drop(player);
			return;
		}
		if (player.level().getEntity(id) instanceof LivingEntity living && usable(player, living)) {
			Lock held = LOCKS.get(player.getUUID());
			if (held != null && held.target.equals(living.getUUID()) && held.region.ordinal() == region) {
				// (told again of the one held: the client does so while it holds a hail, LockOnClient.TELL_TICKS)
				held.blind = 0;
				return;
			}
			LOCKS.put(player.getUUID(), new Lock(living.getUUID(), LockOnRegions.Region.of(region)));
			fighting(player, FightMode.on(player));
		}
	}

	private static boolean usable(ServerPlayer player, LivingEntity living) {
		return living != player && living.isAlive() && living.level() == player.level() && !living.isSpectator()
			&& player.distanceTo(living) <= RANGE + SLACK;
	}

	/** Every tick: drops a lock whose target is gone, too far, or has been out of sight too long. */
	private static void tick(ServerPlayer player) {
		Lock lock = LOCKS.get(player.getUUID());
		if (lock == null) {
			return;
		}
		Entity found = player.level().getEntity(lock.target);
		if (!(found instanceof LivingEntity living) || !usable(player, living) || !player.isAlive()) {
			drop(player);
			return;
		}
		boolean fight = FightMode.on(player);
		// (Andy 2026-12-18) the social lock holds through a grate or a thin wall, as the hail does (HailSight); a fight's
		// needs a clear line as before
		lock.blind = (fight ? player.hasLineOfSight(living) : HailSight.sight(player, living) != HailSight.NONE) ? 0 : lock.blind + 1;
		if (lock.blind > BLIND_TICKS) {
			drop(player);
			return;
		}
		fighting(player, fight);
		if (!fight && !lock.hailed) {
			lock.hailed = true;
			remember(player, living.getUUID());
		}
		if (player.tickCount % UNSEEN_EVERY == 0) {
			boolean hidden = unseen.test(player, living);
			if (hidden != player.hasAttached(UNSEEN)) {
				if (hidden) {
					player.setAttached(UNSEEN, true);
				} else {
					player.removeAttached(UNSEEN);
				}
			}
		}
	}

	private static boolean unseenByDefault(ServerPlayer player, LivingEntity target) {
		if (target instanceof Mob mob && mob.getTarget() == player || target.getLastHurtByMob() == player || target instanceof Player) {
			return false;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, target.getYHeadRot());
		Vec3 to = player.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		return !target.hasLineOfSight(player) || to.lengthSqr() > 1.0E-4 && facing.dot(to.normalize()) < BEHIND_COS;
	}

	/** Puts {@code who} last in {@code player}'s {@link #HAILED}, forgetting the longest-ago past {@link #HAILED_MAX}. */
	private static void remember(ServerPlayer player, UUID who) {
		List<UUID> known = player.getAttached(HAILED);
		if (known != null && !known.isEmpty() && known.getLast().equals(who)) {
			return;
		}
		List<UUID> next = new ArrayList<>(known == null ? List.of() : known);
		next.remove(who);
		next.add(who);
		while (next.size() > HAILED_MAX) {
			next.removeFirst();
		}
		player.setAttached(HAILED, List.copyOf(next));
	}

	/** Whether {@code player} has ever hailed {@code who} ({@link #HAILED}; on a client, known of its own player alone). */
	public static boolean hailed(Player player, Entity who) {
		List<UUID> known = player.getAttached(HAILED);
		return known != null && known.contains(who.getUUID());
	}

	/** Whether {@code player}'s locked target hasn't seen them (either side; the client knows it only of its own player). */
	public static boolean unseen(Player player) {
		return Boolean.TRUE.equals(player.getAttached(UNSEEN));
	}

	/** {@link #LOCKED} follows whether the lock is a fight's (in combat mode) or the social one. */
	private static void fighting(ServerPlayer player, boolean on) {
		if (on && !player.hasAttached(LOCKED)) {
			player.setAttached(LOCKED, true);
		} else if (!on && player.hasAttached(LOCKED)) {
			player.removeAttached(LOCKED);
		}
	}

	public static void drop(ServerPlayer player) {
		LOCKS.remove(player.getUUID());
		if (player.hasAttached(UNSEEN)) {
			player.removeAttached(UNSEEN);
		}
		if (player.hasAttached(LOCKED)) {
			player.removeAttached(LOCKED);
		}
	}

	/** (Motion patch 1) Whether {@code player} is locked onto something, on either side, for anyone in view. */
	public static boolean locked(Player player) {
		return Boolean.TRUE.equals(player.getAttached(LOCKED));
	}

	/** Who he's locked onto for a fight, or null (the social lock, out of combat mode, is no one's here: {@link #focus}). */
	public static @Nullable LivingEntity target(ServerPlayer player) {
		return FightMode.on(player) ? focus(player) : null;
	}

	/** Who his lock is on, the social lock's or a fight's, or null (Kingdoms' greetings read it). */
	public static @Nullable LivingEntity focus(ServerPlayer player) {
		Lock lock = LOCKS.get(player.getUUID());
		if (lock == null) {
			return null;
		}
		return player.level().getEntity(lock.target) instanceof LivingEntity living && usable(player, living) ? living : null;
	}

	/** (0.17.130) Who {@code player} is locked onto on whichever side this runs, or null. */
	public static @Nullable LivingEntity target(Player player) {
		return player instanceof ServerPlayer serverPlayer ? target(serverPlayer)
			: player.level().isClientSide() ? clientTarget.apply(player) : null;
	}

	/** The region of his target that {@code player} aims at (the torso when not locked), on whichever side this runs. */
	public static LockOnRegions.Region region(Player player) {
		if (player instanceof ServerPlayer) {
			Lock lock = LOCKS.get(player.getUUID());
			// (Called Shots, the perk this once needed, is gone: Andy, 2026-12-20)
			return lock == null ? LockOnRegions.Region.TORSO : lock.region;
		}
		return player.level().isClientSide() ? clientRegion.apply(player) : LockOnRegions.Region.TORSO;
	}

	/** The way his shot goes: at the picked region of the locked foe, else wherever he looks. */
	public static Vec3 aim(ServerPlayer player) {
		LivingEntity locked = target(player);
		if (locked != null) {
			Vec3 eye = player.getEyePosition();
			Vec3 to = LockOnRegions.point(locked, LockOnRegions.fit(locked, region(player)), eye).subtract(eye);
			if (to.lengthSqr() > 1.0E-4) {
				return to.normalize();
			}
		}
		return player.getViewVector(1.0F);
	}
}
