package com.jaymoskingdoms.sailing;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ships with a {@link StarEngineBlock star engine} in them. In a world's air {@link Ship} flies herself; out in deep space Jaymo's
 * Powers does the flying ({@code pod.Wayfarers}) and moves her with {@link #put}, and takes her in and out of worlds with
 * {@link #cross}. Everything here that takes an {@link Entity} is called from there by reflection.
 * <p>
 * She goes far faster than a ship under sail (eight blocks a tick on a clear run), so whoever is on her deck is kept by where they
 * are aboard and not by where they are in the world: a player's own game says where on the deck they stand ({@link ShipNet.Deck}),
 * and they are put there again each time she moves ({@link #carried}). Everybody else's place aboard is sent to the players near
 * ({@link Ship#DECK}), so nobody is seen trailing behind her.
 */
public final class StarShips {
	/** With no word of where on the deck they stand for this long, a player is let go (ticks); just across into another world, this long. */
	static final int LET_GO = 60, LET_GO_CROSSING = 200;
	/** A word of where somebody stands is taken with them within this of there (blocks), when they weren't aboard before. */
	static final double STEPS_ABOARD = 40.0;

	/** Where a player stands on a ship's deck, in her frame. */
	private static final class Hold {
		Ship ship;
		Vec3 at;
		int until;

		Hold(Ship ship, Vec3 at, int until) {
			this.ship = ship;
			this.at = at;
			this.until = until;
		}
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	private static final Map<String, java.util.Optional<Method>> CALLS = new java.util.concurrent.ConcurrentHashMap<>();
	/** Set while she is taken from one world to another: nobody getting off is leaving her wheel. */
	static boolean crossing;

	private StarShips() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (HOLDS.isEmpty()) {
				return;
			}
			int now = server.getTickCount();
			HOLDS.entrySet().removeIf(e -> {
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				Hold hold = e.getValue();
				return player == null || now > hold.until || hold.ship.isRemoved() || player.level() != hold.ship.level() || player.isPassenger() || !player.isAlive();
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HOLDS.remove(handler.getPlayer().getUUID()));
	}

	// ---------------------------------------------------------------- Jaymo's Powers

	/** Calls Powers' {@code com.jaymospowers.power.zfighter.<cls>.<method>}; {@code otherwise} without Powers. */
	static @Nullable Object powers(String cls, String method, Class<?>[] types, @Nullable Object otherwise, Object... args) {
		java.util.Optional<Method> found = CALLS.computeIfAbsent(cls + "#" + method, k -> {
			try {
				return java.util.Optional.of(Class.forName("com.jaymospowers.power.zfighter." + cls).getMethod(method, types));
			} catch (ReflectiveOperationException | LinkageError e) {
				return java.util.Optional.empty();
			}
		});
		if (found.isEmpty()) {
			return otherwise;
		}
		try {
			return found.get().invoke(null, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return otherwise;
		}
	}

	/** How much fuel one of {@code stack} is worth to a star engine (0: it isn't fuel): what it is to a pod. */
	static int worth(ItemStack stack) {
		return !stack.isEmpty() && powers("fuel.PodFuel", "worth", new Class<?>[] {ItemStack.class}, 0, stack) instanceof Integer n ? n : 0;
	}

	/** Whether {@code level} is deep space. */
	public static boolean deep(Level level) {
		return level.dimension().identifier().toString().equals("jaymospowers:deep_space");
	}

	// ---------------------------------------------------------------- for Powers to call

	/** Every star ship loaded on {@code server}. */
	public static List<Entity> all(MinecraftServer server) {
		List<Entity> out = new ArrayList<>();
		for (Ship ship : Ships.server()) {
			Hull h = ship.isRemoved() ? null : ship.hull();
			if (h != null && h.engine >= 0) {
				out.add(ship);
			}
		}
		return out;
	}

	public static @Nullable ServerPlayer pilot(Entity ship) {
		return ship instanceof Ship s ? s.pilot() : null;
	}

	/** Every player aboard, at the wheel or a gun or on her deck. */
	public static List<ServerPlayer> people(Entity ship) {
		List<ServerPlayer> out = new ArrayList<>();
		if (ship instanceof Ship s && s.level() instanceof ServerLevel level) {
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator() && (player.getVehicle() == s || held(player) == s || s.aboard(s.toLocal(player.position()), 0.5))) {
					out.add(player);
				}
			}
		}
		return out;
	}

	/** What is in her tank. */
	public static int fuel(Entity ship) {
		Hull h = ship instanceof Ship s ? s.hull() : null;
		return h == null || h.engine < 0 ? 0 : h.pieces.get(h.engine).blockState().getValue(StarEngineBlock.FUEL);
	}

	public static void fuel(Entity ship, int fuel) {
		if (ship instanceof Ship s && s.hull() instanceof Hull h && h.engine >= 0) {
			BlockState state = h.pieces.get(h.engine).blockState();
			int clean = Math.clamp(fuel, 0, StarEngineBlock.TANK);
			if (state.getValue(StarEngineBlock.FUEL) != clean) {
				s.setPiece(h.engine, state.setValue(StarEngineBlock.FUEL, clean));
			}
		}
	}

	/** How many star guns she has. */
	public static int guns(Entity ship) {
		Hull h = ship instanceof Ship s ? s.hull() : null;
		return h == null ? 0 : h.starGuns;
	}

	/** Whether a Waydial drive is wired into her star engine. */
	public static boolean dial(Entity ship) {
		Hull h = ship instanceof Ship s ? s.hull() : null;
		return h != null && h.engine >= 0 && h.pieces.get(h.engine).blockState().getValue(StarEngineBlock.DIAL);
	}

	/** Her length, beam and height (blocks). */
	public static Vec3 size(Entity ship) {
		Hull h = ship instanceof Ship s ? s.hull() : null;
		return h == null ? new Vec3(1.0, 1.0, 1.0) : new Vec3(h.maxX - h.minX + 1, h.maxY - h.minY + 1, h.maxZ - h.minZ + 1);
	}

	/** Whether she is flying (not lying on the water, nor going down). */
	public static boolean flying(Entity ship) {
		return ship instanceof Ship s && s.flying() && !s.foundering();
	}

	/** How her star engine burns ({@link Ship#star()}), on either side. */
	public static int burn(Entity ship) {
		return ship instanceof Ship s ? s.star() : 0;
	}

	/** The ship {@code who} is aboard, on either side, or null. */
	public static @Nullable Entity on(Entity who) {
		return Ships.aboard(who);
	}

	/** The level's word on {@code who}: whether they are aboard a star ship, where there is air and weight. */
	public static boolean sheltered(Entity who) {
		if (who instanceof ServerPlayer player && held(player) != null) {
			return true;
		}
		Ship ship = Ships.aboard(who);
		Hull h = ship == null ? null : ship.hull();
		return h != null && h.engine >= 0 && !ship.foundering();
	}

	/** Moves her to {@code at}, turned to {@code yaw}, everyone aboard with her; {@code burn}: how her engine burns ({@link Ship#star()}). */
	public static void put(Entity ship, Vec3 at, float yaw, int burn) {
		if (ship instanceof Ship s && s.level() instanceof ServerLevel level && s.hull() instanceof Hull h) {
			s.moved(level, h, at, yaw);
			s.star(burn);
		}
	}

	/** Takes her, and all aboard, to {@code at} in {@code to}, moving {@code way}. The ship there, or null if she couldn't go. */
	public static @Nullable Entity cross(Entity ship, ServerLevel to, Vec3 at, float yaw, Vec3 way) {
		if (!(ship instanceof Ship s) || !(s.level() instanceof ServerLevel from)) {
			return null;
		}
		List<Entity> deck = new ArrayList<>();
		List<Vec3> spots = new ArrayList<>();
		for (Entity e : from.getEntities(s, s.getBoundingBox().inflate(1.0), e -> !(e instanceof Ship) && !e.isPassenger() && !e.isSpectator())) {
			Hold hold = e instanceof ServerPlayer player ? HOLDS.get(player.getUUID()) : null;
			Vec3 local = hold != null && hold.ship == s ? hold.at : s.toLocal(e.position());
			if (hold != null || s.aboard(local, 0.3)) {
				deck.add(e);
				spots.add(local);
			}
		}
		Entity moved;
		crossing = true;
		try {
			moved = s.teleport(new TeleportTransition(to, at, Vec3.ZERO, yaw, 0.0F, TeleportTransition.DO_NOTHING));
		} finally {
			crossing = false;
		}
		if (!(moved instanceof Ship there)) {
			return null;
		}
		there.under(way);
		int until = to.getServer().getTickCount() + LET_GO_CROSSING;
		float turned = yaw - s.getYRot();
		for (int i = 0; i < deck.size(); i++) {
			Entity e = deck.get(i);
			Vec3 spot = there.toWorld(spots.get(i).x, spots.get(i).y, spots.get(i).z);
			if (e instanceof ServerPlayer player) {
				player.teleportTo(to, spot.x, spot.y, spot.z, java.util.Set.of(), player.getYRot() + turned, player.getXRot(), true);
				player.setDeltaMovement(Vec3.ZERO);
				player.resetFallDistance();
				HOLDS.put(player.getUUID(), new Hold(there, spots.get(i), until));
				if (ServerPlayNetworking.canSend(player, ShipNet.Held.TYPE)) {
					Vec3 local = spots.get(i);
					ServerPlayNetworking.send(player, new ShipNet.Held(there.getId(), local.x, local.y, local.z));
				}
			} else {
				e.teleport(new TeleportTransition(to, spot, Vec3.ZERO, e.getYRot() + turned, e.getXRot(), TeleportTransition.DO_NOTHING));
			}
		}
		return there;
	}

	/** Her engine is done: she falls out of the sky, and lies a wreck where she comes down. */
	public static void falls(Entity ship) {
		if (ship instanceof Ship s) {
			s.falls();
		}
	}

	// ---------------------------------------------------------------- who is on her deck

	/** The ship {@code player} is held aboard, or null. */
	public static @Nullable Ship held(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		return hold == null || hold.ship.isRemoved() ? null : hold.ship;
	}

	/** {@code player} stands at {@code local} on {@code ship}'s deck from now on (their own game has been told so). */
	static void hold(Ship ship, ServerPlayer player, Vec3 local) {
		HOLDS.put(player.getUUID(), new Hold(ship, local, ship.level().getServer().getTickCount() + LET_GO_CROSSING));
	}

	/** {@code player} has gone from the deck they were on. */
	static void letGo(ServerPlayer player) {
		HOLDS.remove(player.getUUID());
	}

	/** {@code player}'s game says they stand at {@code at} on ship {@code id}'s deck (or on none, with an id under 0). */
	static void stands(ServerPlayer player, int id, Vec3 at) {
		if (id < 0 || player.isPassenger()) {
			HOLDS.remove(player.getUUID());
			return;
		}
		if (!(player.level().getEntity(id) instanceof Ship ship) || !(ship.hull() instanceof Hull h) || h.engine < 0 || !ship.aboard(at, 2.0)) {
			return;
		}
		Hold hold = HOLDS.get(player.getUUID());
		if (hold == null || hold.ship != ship) {
			if (ship.toWorld(at.x, at.y, at.z).distanceTo(player.position()) > STEPS_ABOARD) {
				return;
			}
			hold = new Hold(ship, at, 0);
			HOLDS.put(player.getUUID(), hold);
		}
		hold.at = at;
		hold.until = player.level().getServer().getTickCount() + LET_GO;
		place(player, hold);
	}

	private static void place(ServerPlayer player, Hold hold) {
		Vec3 spot = hold.ship.toWorld(hold.at.x, hold.at.y, hold.at.z);
		player.setPos(spot.x, spot.y, spot.z);
		player.resetFallDistance();
		player.level().getChunkSource().move(player);
	}

	/** {@code ship} has moved: everyone held on her deck is put where they stand on it. */
	static void carried(Ship ship) {
		for (Map.Entry<UUID, Hold> e : HOLDS.entrySet()) {
			if (e.getValue().ship == ship && ship.level().getPlayerByUUID(e.getKey()) instanceof ServerPlayer player && !player.isPassenger()) {
				place(player, e.getValue());
			}
		}
	}
}
