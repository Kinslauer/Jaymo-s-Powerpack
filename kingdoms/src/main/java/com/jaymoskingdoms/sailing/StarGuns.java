package com.jaymoskingdoms.sailing;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who is at a star ship's {@link StarGunBlock deck guns}, and their fire. A gunner rides her where they stood ({@link Ship#SEAT}),
 * looks where they want it to go and holds Space; sneak steps away. In a world's air a gun throws a bolt that strikes as round
 * shot does; out in deep space Jaymo's Powers works out what it hit ({@code pod.Wayfarers}).
 */
final class StarGuns {
	// ---- tuning ----
	/** Between shots (ticks), how far off the way it points a gun still bears (the least of the cosine), and its muzzle (blocks out from its middle). */
	static final int RELOAD = 16;
	static final double BEARS = 0.12, MUZZLE = 1.1;
	/** How near a gun somebody must be to man it (blocks, flat), and how often they're told it won't bear (ticks). */
	static final double NEAR = 2.6;
	static final int TELL_EVERY = 30;

	private static final class Gunner {
		final UUID ship;
		final int piece;
		int ready, told;

		Gunner(UUID ship, int piece) {
			this.ship = ship;
			this.piece = piece;
		}
	}

	private static final Map<UUID, Gunner> GUNNERS = new HashMap<>();

	private StarGuns() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StarGuns::tick);
	}

	/** {@code player} takes gun {@code piece} of {@code ship}, if nobody has it. */
	static void man(Ship ship, int piece, ServerPlayer player) {
		Hull h = ship.hull();
		if (h == null || player.isPassenger()) {
			return;
		}
		if (h.engine < 0) {
			player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.gun_dead"));
			return;
		}
		for (Map.Entry<UUID, Gunner> e : GUNNERS.entrySet()) {
			if (e.getValue().ship.equals(ship.getUUID()) && e.getValue().piece == piece && !e.getKey().equals(player.getUUID())) {
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.gun_taken"));
				return;
			}
		}
		Ship.Piece p = h.pieces.get(piece);
		Vec3 stands = ship.toLocal(player.position()), off = stands.subtract(p.x(), stands.y, p.z());
		if (off.length() > NEAR) {
			return;
		}
		if (ship.takeAboard(player, stands)) {
			GUNNERS.put(player.getUUID(), new Gunner(ship.getUUID(), piece));
			player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.gun"));
			ship.level().playSound(null, player.blockPosition(), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.7F, 0.8F);
		}
	}

	private static void tick(MinecraftServer server) {
		if (GUNNERS.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		GUNNERS.entrySet().removeIf(e -> {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Gunner g = e.getValue();
			// (crossing between worlds she is another entity with the same id)
			if (player == null || !player.isAlive() || !(player.getVehicle() instanceof Ship ship) || !ship.getUUID().equals(g.ship) || !player.hasAttached(Ship.SEAT)) {
				return true;
			}
			Hull h = ship.hull();
			if (h == null || g.piece >= h.pieces.size() || !(h.pieces.get(g.piece).blockState().getBlock() instanceof StarGunBlock)) {
				// (the gun has been shot away)
				player.stopRiding();
				return true;
			}
			if (player.getLastClientInput().jump() && now >= g.ready && ship.level() instanceof ServerLevel level) {
				fire(level, ship, h.pieces.get(g.piece), player, g, now);
			}
			return false;
		});
	}

	private static void fire(ServerLevel level, Ship ship, Ship.Piece gun, ServerPlayer player, Gunner g, int now) {
		BlockState state = gun.blockState();
		Direction way = state.getValue(StarGunBlock.FACING);
		Vec3 at = ship.toWorld(gun.x(), gun.y() + 0.65, gun.z());
		Vec3 out = ship.toWorld(gun.x() + way.getStepX(), gun.y() + 0.65, gun.z() + way.getStepZ()).subtract(at).normalize();
		Vec3 aim = player.getLookAngle();
		if (aim.dot(out) < BEARS) {
			if (now >= g.told) {
				g.told = now + TELL_EVERY;
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.gun_bears"));
			}
			return;
		}
		g.ready = now + RELOAD;
		Vec3 muzzle = at.add(aim.scale(MUZZLE));
		if (StarShips.deep(level)) {
			StarShips.powers("pod.Wayfarers", "gunned", new Class<?>[] {ServerPlayer.class, Entity.class, Vec3.class, Vec3.class}, null, player, ship, muzzle, aim);
			return;
		}
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.2F, 0.7F);
		ShipShot.bolt(level, player, ship, muzzle, aim);
	}
}
