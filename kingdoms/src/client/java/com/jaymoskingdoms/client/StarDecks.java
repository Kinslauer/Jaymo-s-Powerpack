package com.jaymoskingdoms.client;

import com.jaymoskingdoms.sailing.Hull;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.ShipNet;
import com.jaymoskingdoms.sailing.Ships;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client's part on a star ship's deck ({@code StarShips}). Your own game says where aboard you stand, every tick; everything
 * else on her deck is drawn where the server last said it stands on it ({@link Ship#DECK}), eased, so nothing trails behind her
 * however fast she goes. Come out into another world with her, you hang where you are till your game has her there.
 */
final class StarDecks {
	/** How much of the way to where it stands now a thing on her deck goes each tick. */
	private static final double EASE = 0.4;
	/** Your game waits for her this long after a crossing (ticks). */
	private static final int WAITS = 160;

	/** Where each thing on a deck was drawn last tick, in her frame. */
	private static final Map<Entity, Vec3> STOOD = new WeakHashMap<>();
	/** The deck you stood on last tick, and where in her frame. */
	private static @Nullable Ship deck;
	private static Vec3 stood = Vec3.ZERO;
	private static ShipNet.@Nullable Held held;
	private static int waited;
	private static @Nullable Vec3 hangs;

	private StarDecks() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ShipNet.Held.TYPE, (payload, context) -> {
			held = payload;
			waited = 0;
			hangs = null;
		});
		ClientTickEvents.END_CLIENT_TICK.register(StarDecks::tick);
	}

	/** Everything has moved this tick: everybody else on {@code ship}'s deck is put where they stand on it, now and a tick ago. */
	private static void carry(Ship ship) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!(ship.level() instanceof ClientLevel level) || ship.star() == 0) {
			return;
		}
		Vec3 before = new Vec3(ship.xo, ship.yo, ship.zo);
		for (Entity e : level.entitiesForRendering()) {
			Ship.OnDeck on = e == minecraft.player || e.isPassenger() ? null : e.getAttached(Ship.DECK);
			if (on == null || on.ship() != ship.getId()) {
				continue;
			}
			Vec3 stands = new Vec3(on.x(), on.y(), on.z()), was = STOOD.get(e);
			if (was == null || was.distanceToSqr(stands) > 16.0) {
				was = stands;
			}
			Vec3 now = was.lerp(stands, EASE);
			STOOD.put(e, now);
			if (e.getInterpolation() != null) {
				e.getInterpolation().cancel();
			}
			Vec3 from = Ship.toWorld(was.x, was.y, was.z, before, ship.yRotO), to = ship.toWorld(now.x, now.y, now.z);
			e.setPos(to);
			e.xo = e.xOld = from.x;
			e.yo = e.yOld = from.y;
			e.zo = e.zOld = from.z;
			if (e instanceof LivingEntity living) {
				// (its legs go by how far it walks on the deck, not how far she takes it)
				living.walkAnimation.update((float) Math.min(1.0, Math.hypot(now.x - was.x, now.z - was.z) * 4.0), 0.4F, 1.0F);
			}
		}
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer you = minecraft.player;
		if (you == null || minecraft.level == null) {
			deck = null;
			held = null;
			return;
		}
		for (Ship ship : Ships.in(minecraft.level)) {
			carry(ship);
		}
		if (held != null) {
			waits(minecraft, you);
			return;
		}
		Ship on = null;
		Vec3 at = Vec3.ZERO;
		if (!you.isPassenger() && !you.isSpectator() && you.isAlive()) {
			for (Ship ship : Ships.in(minecraft.level)) {
				Hull h = ship.star() == 0 ? null : ship.hull();
				Vec3 local = h == null ? null : ship.toLocal(you.position());
				if (local != null && (ship.aboard(local, 0.3) || ShipClient.clinging(you, ship, local))) {
					on = ship;
					at = local;
					break;
				}
			}
		}
		if (on != null) {
			ClientPlayNetworking.send(new ShipNet.Deck(on.getId(), at.x, at.y, at.z));
			// a tick ago you were where you stood on the deck as it lay then, so you and she move as one between ticks
			Vec3 was = deck == on && stood.distanceToSqr(at) < 4.0 ? stood : at;
			Vec3 from = Ship.toWorld(was.x, was.y, was.z, new Vec3(on.xo, on.yo, on.zo), on.yRotO);
			you.xo = you.xOld = from.x;
			you.yo = you.yOld = from.y;
			you.zo = you.zOld = from.z;
			stood = at;
		} else if (deck != null) {
			ClientPlayNetworking.send(new ShipNet.Deck(-1, 0.0, 0.0, 0.0));
		}
		deck = on;
	}

	/** Just across into another world: you hang still till she's there, and then you're on her deck where you were. */
	private static void waits(Minecraft minecraft, LocalPlayer you) {
		ShipNet.Held where = held;
		if (where == null || ++waited > WAITS || you.isPassenger()) {
			held = null;
			return;
		}
		if (minecraft.level.getEntity(where.ship()) instanceof Ship ship && ship.hull() != null) {
			you.setPos(ship.toWorld(where.x(), where.y() + 0.05, where.z()));
			you.setDeltaMovement(Vec3.ZERO);
			you.resetFallDistance();
			held = null;
			return;
		}
		if (hangs == null || hangs.distanceToSqr(you.position()) > 64.0) {
			hangs = you.position();
		}
		you.setPos(hangs);
		you.setDeltaMovement(Vec3.ZERO);
	}
}
