package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Waking up. Andy (2026-12-17, the jails picks, h2): "if you're out cold you should wake being carried. you should also
 * always wake up and have to physically stand when you wake from a respawn or otherwise, (scrollprone, face up,
 * letterboxing buffers then opens like eyelids)".
 * <ul>
 * <li><b>The eyes</b> ({@link Eyes}, drawn by Powers' client, {@code WakeEyes}): every wake (a respawn, a knock-out's or a
 * faint's end, coming round from passing out, the coma's end, a death turned away) opens on the eyes shut; they flutter part
 * open and close a couple of times, then open, with the HUD held back till they're open.</li>
 * <li><b>Lying</b>: one who wakes on the ground (not down, not carried) wakes prone on their back, as the stance wheel's prone
 * (Sneak + scroll) turned over; getting up is theirs to do (Sneak + scroll up, Jump or the Crawl key, as from any prone).</li>
 * <li><b>Carried</b>: one taken out cold by captors, a realm's guards, a village or spiders ({@link Mortality#takenBy}, a
 * shelter) isn't put down where they were taken: the nearest of them about the place picks them up ({@link #carriedOff}),
 * they come round over that one's shoulder and are carried the rest of the way, and are laid down on their back when
 * they're there and awake.</li>
 * </ul>
 */
public final class WakeUp {
	/** How far (blocks) round where one out cold was taken a carrier is looked for. */
	static final double CARRIER_FIND = 24.0;
	/** The longest a carry lasts (ticks), whatever holds it up: then they're laid down where the carrier stands. */
	static final int CARRY_MOST = 20 * 45;
	/**
	 * Awake on the carrier's shoulder this long (ticks) at the place before they're laid down: the eyes coming open
	 * ({@link CarriedOut}, Andy's picks 2026-12-17: "Little by little over about 20 s").
	 */
	static final int SET_DOWN_AFTER = CarriedOut.OPENING_TICKS;
	/** Within this (blocks) of the place, the carrier has brought them (or as near as he can get). */
	static final double THERE = 3.0;
	/** Standing this long (ticks) without getting nearer, the carrier is as near as he can get. */
	static final int STUCK_TICKS = 60;
	/** The carrier's pace. */
	static final double CARRY_SPEED = 0.7;

	/** To the player waking: open the eyes (the flutter), and lie down on the back first. */
	public record Eyes(boolean open, boolean lie) implements CustomPacketPayload {
		public static final Type<Eyes> TYPE = new Type<>(JaymosPowers.id("wake_eyes"));
		public static final StreamCodec<ByteBuf, Eyes> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, Eyes::open,
			ByteBufCodecs.BOOL, Eyes::lie,
			Eyes::new);

		@Override
		public Type<Eyes> type() {
			return TYPE;
		}
	}

	/** One being carried to where they were taken. */
	private static final class Carrying {
		final UUID carrier;
		final ServerLevel level;
		final BlockPos to;
		final long since;
		long awake = -1L;
		double nearest = Double.MAX_VALUE;
		long nearerAt;

		Carrying(UUID carrier, ServerLevel level, BlockPos to, long since) {
			this.carrier = carrier;
			this.level = level;
			this.to = to;
			this.since = since;
			this.nearerAt = since;
		}
	}

	private static final Map<UUID, Carrying> CARRIED = new HashMap<>();

	private WakeUp() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Eyes.TYPE, Eyes.CODEC);
		// a respawn: the eyes open on the ground, lying on their back
		ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> {
			if (!alive) {
				woke(now);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(WakeUp::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CARRIED.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CARRIED.clear());
	}

	/**
	 * {@code player} wakes: the eyes open, and lying on their back unless they're still down (the downed state holds its own
	 * crawl), riding or being carried.
	 */
	public static void woke(ServerPlayer player) {
		boolean lie = !player.isPassenger() && !Downed.isDowned(player) && !CARRIED.containsKey(player.getUUID());
		send(player, true, lie);
	}

	static void send(ServerPlayer player, boolean open, boolean lie) {
		if (player.isSpectator() || player.isCreative()) {
			return;
		}
		ServerPlayNetworking.send(player, new Eyes(open, lie));
	}

	/** Whether {@code player} is being carried to where they were taken. */
	public static boolean carried(ServerPlayer player) {
		return CARRIED.containsKey(player.getUUID());
	}

	/**
	 * Out cold and taken to {@code at} in {@code level} ({@code line}: by whom, Mortality's wake lines), already laid out
	 * there: the nearest who'd carry them about the place picks them up instead and walks them in. False if there's nobody
	 * to (they lie where they were put, as before).
	 */
	static boolean carriedOff(ServerPlayer player, ServerLevel level, BlockPos at, String line) {
		if (!"captor".equals(line) && !"gaol".equals(line) && !"lair".equals(line) && !"sheltered".equals(line)) {
			return false;
		}
		PathfinderMob carrier = carrier(level, at, line);
		if (carrier == null || player.level() != level) {
			return false;
		}
		Vec3 c = carrier.position();
		player.teleportTo(level, c.x, c.y, c.z, Set.of(), carrier.getYRot(), 0.0F, true);
		// (Andy's picks, 2026-12-17) the same coming-to as every carry: out cold for the line's time, then the eyes open on the way
		Downed.knockFor(player, CarriedOut.OUT_TICKS);
		if (!take(player, carrier, lair(carrier))) {
			player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), player.getYRot(), 0.0F, true);
			return false;
		}
		carrier.setTarget(null);
		carrier.getNavigation().stop();
		CARRIED.put(player.getUUID(), new Carrying(carrier.getUUID(), level, at.immutable(), level.getGameTime()));
		level.playSound(null, carrier.getX(), carrier.getY(), carrier.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 0.8F);
		JaymosPowers.LOGGER.info("{} is carried in ({}) by {}", player.getScoreboardName(), line, carrier.getName().getString());
		return true;
	}

	/** A spider taking one to its lair: it bears them on its back. */
	private static boolean lair(PathfinderMob carrier) {
		return carrier instanceof Spider;
	}

	/**
	 * (Andy's carry pick c1, 2026-12-19: "when you are carried you need to be ragdolled overshoulder, not sitting on them")
	 * Up onto {@code carrier}'s shoulder as {@link Carry}'s carry, limp while they're out ({@link Carry#npcLift}), fighting it
	 * once they've come round ({@link Carry#npcSnatch}); a spider bears them on its back. False if it can't.
	 */
	private static boolean take(ServerPlayer player, PathfinderMob carrier, boolean lair) {
		if (lair) {
			return player.startRiding(carrier, true, true);
		}
		return Carry.limp(player) ? Carry.npcLift(carrier, player) : Carry.npcSnatch(carrier, player);
	}

	/** Whether {@code carrier} has {@code player} up (on its shoulder, or its back). */
	private static boolean held(ServerPlayer player, PathfinderMob carrier) {
		return player.getVehicle() == carrier || Carry.npcDragging(carrier) == player;
	}

	/** Who'd carry one out cold in to {@code at}: a spider for a lair, else someone who walks on two legs and isn't a monster (captors may be). */
	private static @Nullable PathfinderMob carrier(ServerLevel level, BlockPos at, String line) {
		boolean lair = "lair".equals(line);
		boolean captor = "captor".equals(line);
		PathfinderMob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (PathfinderMob mob : level.getEntitiesOfClass(PathfinderMob.class, new AABB(at).inflate(CARRIER_FIND))) {
			if (!mob.isAlive() || mob.isBaby() || Downed.isDowned(mob) || mob.isPassenger() || mob.isVehicle() || mob.isNoAi()) {
				continue;
			}
			boolean fits = lair ? mob instanceof Spider
				: (mob instanceof AbstractVillager || BodyPlan.of(mob) == BodyPlan.HUMANOID) && (captor || !(mob instanceof Enemy));
			if (!fits) {
				continue;
			}
			double d = mob.distanceToSqr(Vec3.atBottomCenterOf(at));
			if (d < bestDistance) {
				bestDistance = d;
				best = mob;
			}
		}
		return best;
	}

	/**
	 * (From {@link Downed}'s knock-out end) {@code player} came round on their feet while being carried, which takes them
	 * off what they rode: back up onto the carrier's shoulder.
	 */
	static void stillCarried(ServerPlayer player) {
		Carrying c = CARRIED.get(player.getUUID());
		if (c == null || player.isPassenger() || !(c.level.getEntity(c.carrier) instanceof PathfinderMob carrier) || !carrier.isAlive()) {
			return;
		}
		if (Carry.npcDragging(carrier) == player) {
			// held limp till now: shifted to the grip on one awake (Carry lets go of the limp hold once they're up)
			Carry.npcLetGo(carrier);
		}
		take(player, carrier, lair(carrier));
	}

	private static void tick(MinecraftServer server) {
		if (CARRIED.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Carrying>> it = CARRIED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Carrying> e = it.next();
			Carrying c = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive()) {
				it.remove();
				continue;
			}
			long now = c.level.getGameTime();
			Entity found = c.level.getEntity(c.carrier);
			boolean awake = !Downed.isDowned(player) || Downed.awake(player);
			if (!(found instanceof PathfinderMob carrier) || !carrier.isAlive() || Downed.isDowned(carrier) || player.level() != c.level) {
				// the one carrying them is gone or down: they drop where they are
				it.remove();
				setDown(player, null);
				continue;
			}
			if (!held(player, carrier)) {
				if (awake) {
					// awake and off his shoulder (wriggled off): on the ground, theirs to get up from
					it.remove();
					send(player, false, !Downed.isDowned(player));
					continue;
				}
				take(player, carrier, lair(carrier));
			}
			carrier.setTarget(null);
			double distance = carrier.position().distanceTo(Vec3.atBottomCenterOf(c.to));
			if (distance < c.nearest - 0.5) {
				c.nearest = distance;
				c.nearerAt = now;
			}
			boolean there = distance <= THERE || now - c.nearerAt >= STUCK_TICKS;
			if (!there && now % 10 == 0) {
				carrier.getNavigation().moveTo(c.to.getX() + 0.5, c.to.getY(), c.to.getZ() + 0.5, CARRY_SPEED);
			} else if (there) {
				carrier.getNavigation().stop();
				carrier.getLookControl().setLookAt(Vec3.atBottomCenterOf(c.to));
			}
			if (awake && c.awake < 0L) {
				c.awake = now;
			}
			boolean done = there && c.awake >= 0L && now - c.awake >= SET_DOWN_AFTER;
			if (done || now - c.since >= CARRY_MOST) {
				it.remove();
				setDown(player, there ? c.to : null);
			}
		}
	}

	/** {@code player} struggles on the shoulder ({@code Carry}'s struggle keys): enough of it, and they're dropped where they are. */
	public static void struggle(ServerPlayer player) {
		if (CARRIED.containsKey(player.getUUID()) && CarriedOut.struggled(player)) {
			CARRIED.remove(player.getUUID());
			setDown(player, null);
		}
	}

	/** Off the carrier and laid on their back ({@code at}: where they were taken, once they're there), theirs to get up from. */
	private static void setDown(ServerPlayer player, @Nullable BlockPos at) {
		player.stopRiding();
		if (Carry.holderOf(player) instanceof net.minecraft.world.entity.Mob carrier) {
			Carry.npcLetGo(carrier);
		}
		if (at != null && player.level() instanceof ServerLevel level) {
			player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
		}
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.7F, 0.6F);
		send(player, false, !Downed.isDowned(player));
	}
}
