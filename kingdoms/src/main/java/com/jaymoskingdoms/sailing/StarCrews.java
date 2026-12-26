package com.jaymoskingdoms.sailing;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fighting aboard a star ship (Andy's picks: "Batter a big ship, climb in a pod and punch through its side" and "beat the captain,
 * take the key, ship is yours"). Her raiders ride her at their stations and walk her decks as any crew here does
 * ({@link Deck}, {@link Ship#SEAT}), so they fight on her whatever she's doing; this walks them to whoever is aboard and has them
 * strike. A ship that is somebody else's is {@link #LOCKED}: her wheel wants her captain's key. Who the raiders are, when they come
 * and where she flies is Jaymo's Powers' ({@code pod.RaidShips}), which calls all this by reflection.
 */
public final class StarCrews {
	/** On one of a star ship's raiders, and on their captain. */
	public static final String TAG = "jaymoskingdoms.star_crew", CAPTAIN = "jaymoskingdoms.star_captain";
	/** On a ship: whose she is that isn't yours (0 or none: nobody else's; 1 a raiders' ship; 2 one they took). */
	public static final AttachmentType<Integer> LOCKED = AttachmentRegistry.create(JaymosKingdoms.id("star_locked"), b -> b.persistent(Codec.INT));

	// ---- tuning ----
	/** How fast they come (blocks a tick), how near they strike (blocks), how often (ticks), and how often each looks for the way (ticks). */
	static final double PACE = 0.19, REACH = 2.1;
	static final int STRIKE_EVERY = 24, LOOK_EVERY = 12;
	/** How wide and high a pod's hole is (blocks each way of its middle; up from the floor). */
	static final int HOLE_WIDE = 1, HOLE_HIGH = 2;
	/** How far outside the hole the pod is left (blocks). */
	static final double LEFT_AT = 3.0;

	private static final class Hand {
		List<Vec3> way = new ArrayList<>();
		int look, strike;
	}

	private static final Map<UUID, Hand> HANDS = new HashMap<>();
	private static final Map<Ship, Deck> DECKS = new WeakHashMap<>();

	private StarCrews() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StarCrews::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (!dead.entityTags().contains(CAPTAIN) || !(dead.level() instanceof ServerLevel level)) {
				return;
			}
			ItemStack key = new ItemStack(Sailing.CAPTAINS_KEY);
			if (source.getEntity() instanceof ServerPlayer player) {
				player.getInventory().placeItemBackInInventory(key, net.minecraft.util.Prediction.SERVER_ONLY);
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.key"));
				level.playSound(null, player.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 1.3F);
			} else {
				net.minecraft.world.Containers.dropItemStack(level, dead.getX(), dead.getY() + 0.5, dead.getZ(), key);
			}
		});
	}

	// ---------------------------------------------------------------- whose she is

	public static int locked(Entity ship) {
		return ship.getAttachedOrElse(LOCKED, 0);
	}

	public static void lock(Entity ship, int how) {
		if (how == 0) {
			ship.removeAttached(LOCKED);
		} else {
			ship.setAttached(LOCKED, how);
		}
	}

	/** {@code player} at the wheel of a ship that isn't theirs: her captain's key makes her so. True when she's theirs to steer. */
	static boolean turnsKey(Ship ship, ServerPlayer player) {
		if (locked(ship) == 0) {
			return true;
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(Sailing.CAPTAINS_KEY)) {
				stack.consume(1, player);
				lock(ship, 0);
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.yours"));
				ship.level().playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 0.8F);
				return true;
			}
		}
		player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.locked"));
		return false;
	}

	// ---------------------------------------------------------------- her raiders

	private static @Nullable Deck deck(Ship ship) {
		Hull h = ship.hull();
		if (h == null) {
			return null;
		}
		Deck deck = DECKS.get(ship);
		if (deck == null || deck.of != h) {
			deck = new Deck(h, Fleet.stations(ship));
			DECKS.put(ship, deck);
		}
		return deck;
	}

	/** Whether a place on her deck has a roof over it. */
	private static boolean indoors(Hull h, Vec3 p) {
		int x = Mth.floor(p.x + 0.5), z = Mth.floor(p.z + 0.5);
		for (int y = Mth.floor(p.y + 0.01) + 2; y <= Mth.floor(p.y) + 5; y++) {
			if (h.at(x, y, z) >= 0) {
				return true;
			}
		}
		return false;
	}

	/** {@code crew} take their stations about {@code ship}, the captain among them by her wheel. */
	public static void man(Entity entity, List<Entity> crew) {
		if (!(entity instanceof Ship ship) || !(ship.hull() instanceof Hull h) || !(deck(ship) instanceof Deck deck)) {
			return;
		}
		Vec3 wheel = h.helm < 0 ? Vec3.ZERO : new Vec3(h.pieces.get(h.helm).x(), h.pieces.get(h.helm).y(), h.pieces.get(h.helm).z() - 2.0);
		Vec3 by = deck.nearest(wheel);
		if (by == null) {
			return;
		}
		List<Vec3> rooms = new ArrayList<>(deck.reachable(by));
		rooms.removeIf(p -> !indoors(h, p) || deck.climb(p));
		Set<Vec3> taken = new HashSet<>();
		for (Entity each : crew) {
			if (!(each instanceof Mob mob)) {
				continue;
			}
			Vec3 at = by;
			if (!mob.entityTags().contains(CAPTAIN) && !rooms.isEmpty()) {
				at = rooms.get(mob.getRandom().nextInt(rooms.size()));
				for (int tries = 0; tries < 12 && (taken.contains(at) || at.distanceTo(by) < 4.0); tries++) {
					at = rooms.get(mob.getRandom().nextInt(rooms.size()));
				}
			}
			taken.add(at);
			aboard(ship, mob, at);
		}
	}

	private static void aboard(Ship ship, Mob mob, Vec3 at) {
		mob.addTag(TAG);
		mob.setNoAi(true);
		if (!ship.takeAboard(mob, at)) {
			mob.discard();
		}
	}

	/** Her raiders still on their feet. */
	public static List<LivingEntity> crew(Entity entity) {
		List<LivingEntity> out = new ArrayList<>();
		for (Entity e : entity.getPassengers()) {
			if (e instanceof Mob mob && mob.isAlive() && mob.entityTags().contains(TAG)) {
				out.add(mob);
			}
		}
		return out;
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Ship ship : List.copyOf(Ships.server())) {
			Hull h = ship.isRemoved() ? null : ship.hull();
			if (h == null || h.engine < 0 || !(ship.level() instanceof ServerLevel level) || ship.getPassengers().isEmpty()) {
				continue;
			}
			List<LivingEntity> crew = crew(ship);
			if (crew.isEmpty()) {
				continue;
			}
			List<ServerPlayer> foes = new ArrayList<>();
			for (ServerPlayer player : StarShips.people(ship)) {
				if (player.isAlive() && !player.isCreative() && !player.isSpectator()) {
					foes.add(player);
				}
			}
			if (foes.isEmpty()) {
				continue;
			}
			Deck deck = deck(ship);
			for (LivingEntity one : crew) {
				if (deck != null && one instanceof Mob mob) {
					fight(level, ship, deck, mob, foes, now);
				}
			}
		}
		if (now % 1200 == 0) {
			HANDS.clear();
		}
	}

	private static void fight(ServerLevel level, Ship ship, Deck deck, Mob mob, List<ServerPlayer> foes, int now) {
		Vec3 seat = mob.getAttached(Ship.SEAT);
		if (seat == null) {
			return;
		}
		Hand hand = HANDS.computeIfAbsent(mob.getUUID(), k -> new Hand());
		ServerPlayer foe = null;
		double best = Double.MAX_VALUE;
		for (ServerPlayer player : foes) {
			double d = player.distanceToSqr(mob);
			if (d < best) {
				best = d;
				foe = player;
			}
		}
		if (foe == null) {
			return;
		}
		Vec3 to = foe.position().subtract(mob.position());
		float yaw = (float)Math.toDegrees(Math.atan2(-to.x, to.z));
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setYHeadRot(yaw);
		double flat = to.horizontalDistance();
		if (flat < REACH && Math.abs(to.y) < 1.8) {
			hand.way.clear();
			if (now >= hand.strike) {
				hand.strike = now + STRIKE_EVERY + mob.getRandom().nextInt(8);
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				mob.doHurtTarget(level, foe);
			}
			return;
		}
		if (now >= hand.look) {
			hand.look = now + LOOK_EVERY + mob.getRandom().nextInt(6);
			Vec3 near = deck.nearest(ship.toLocal(foe.position()));
			List<Vec3> way = near == null ? null : deck.path(seat, near);
			hand.way = way == null ? new ArrayList<>() : new ArrayList<>(way);
		}
		if (hand.way.isEmpty()) {
			return;
		}
		Vec3 next = hand.way.get(0), off = next.subtract(seat);
		double d = off.length();
		if (d <= PACE) {
			hand.way.remove(0);
			mob.setAttached(Ship.SEAT, next);
		} else {
			mob.setAttached(Ship.SEAT, seat.add(off.scale(PACE / d)));
		}
	}

	// ---------------------------------------------------------------- coming aboard

	/** {@code who} stand on {@code ship}'s deck at {@code local} from now on. */
	private static void stand(Ship ship, ServerLevel level, Entity who, Vec3 local) {
		if (who instanceof Mob mob && mob.entityTags().contains(TAG)) {
			aboard(ship, mob, local);
			return;
		}
		who.stopRiding();
		Vec3 at = ship.toWorld(local.x, local.y, local.z);
		if (who instanceof ServerPlayer player) {
			player.teleportTo(level, at.x, at.y + 0.02, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
			StarShips.hold(ship, player, local.add(0.0, 0.02, 0.0));
			if (ServerPlayNetworking.canSend(player, ShipNet.Held.TYPE)) {
				ServerPlayNetworking.send(player, new ShipNet.Held(ship.getId(), local.x, local.y + 0.02, local.z));
			}
		}
	}

	/**
	 * A pod from {@code from} breaks through {@code entity}'s side into whichever of her rooms is nearest, and {@code who} step out of
	 * it. Where the pod is left, outside the hole; null if there's no way in.
	 */
	public static @Nullable Vec3 breach(Entity entity, Vec3 from, List<Entity> who) {
		if (!(entity instanceof Ship ship) || !(ship.level() instanceof ServerLevel level) || !(ship.hull() instanceof Hull h) || !(deck(ship) instanceof Deck deck)) {
			return null;
		}
		Vec3 local = ship.toLocal(from);
		Vec3 room = null;
		double best = Double.MAX_VALUE;
		for (Vec3 p : deck.places.values()) {
			if (deck.climb(p) || Math.abs(p.x) < 1.0 || !indoors(h, p) || !clearSide(h, p)) {
				continue;
			}
			double d = p.distanceToSqr(local);
			if (d < best) {
				best = d;
				room = p;
			}
		}
		if (room == null) {
			return null;
		}
		int side = room.x > 0.0 ? 1 : -1, y0 = Mth.floor(room.y + 0.01), z0 = Mth.floor(room.z + 0.5);
		Set<Integer> gone = new HashSet<>();
		for (int i = 0; i < h.pieces.size(); i++) {
			Ship.Piece p = h.pieces.get(i);
			if (p.x() * side > room.x * side + 0.4 && Math.abs(p.z() - z0) <= HOLE_WIDE && p.y() >= y0 && p.y() <= y0 + HOLE_HIGH - (Math.abs(p.z() - z0) == HOLE_WIDE ? 1 : 0)) {
				gone.add(i);
			}
		}
		Vec3 hole = ship.toWorld(room.x + side * 2.0, room.y + 1.0, room.z);
		ship.broken(level, gone);
		level.explode(null, hole.x, hole.y, hole.z, 0.1F, net.minecraft.world.level.Level.ExplosionInteraction.NONE);
		for (int i = 0; i < who.size(); i++) {
			Vec3 at = room;
			if (i > 0) {
				for (Vec3 p : deck.reachable(room)) {
					if (p.distanceTo(room) > i * 0.9 && p.distanceTo(room) < i + 2.0) {
						at = p;
						break;
					}
				}
			}
			stand(ship, level, who.get(i), at);
		}
		double out = (side > 0 ? h.maxX : -h.minX) + LEFT_AT;
		return ship.toWorld(side * Math.min(out, Math.abs(room.x) + 5.0), room.y - 0.5, room.z);
	}

	/** What a pod never comes in through: her engine, guns and hatches, chests, beds and ladders. */
	private static boolean kept(net.minecraft.world.level.block.Block block) {
		return block instanceof EntityBlock || block instanceof DeckUse || block instanceof LadderBlock || block instanceof net.minecraft.world.level.block.BedBlock;
	}

	/** Whether the way out sideways from {@code p} goes through nothing but her side (no wheel, engine, ladder or chest in it). */
	private static boolean clearSide(Hull h, Vec3 p) {
		int side = p.x > 0.0 ? 1 : -1, x = Mth.floor(p.x + 0.5), y = Mth.floor(p.y + 0.01), z = Mth.floor(p.z + 0.5), through = 0;
		for (int out = 1; x + side * out >= h.minX && x + side * out <= h.maxX; out++) {
			for (int dz = -HOLE_WIDE; dz <= HOLE_WIDE; dz++) {
				for (int dy = 0; dy < HOLE_HIGH; dy++) {
					int i = h.at(x + side * out, y + dy, z + dz);
					if (i >= 0) {
						through += dz == 0 ? 1 : 0;
						if (i == h.helm || kept(h.pieces.get(i).blockState().getBlock())) {
							return false;
						}
					}
				}
			}
		}
		return through > 0 && through <= 8;
	}

	/** {@code who} step off a pod at {@code from} onto {@code entity}'s open deck. False if she has none. */
	public static boolean board(Entity entity, Vec3 from, List<Entity> who) {
		if (!(entity instanceof Ship ship) || !(ship.level() instanceof ServerLevel level) || !(ship.hull() instanceof Hull h) || !(deck(ship) instanceof Deck deck)) {
			return false;
		}
		Vec3 local = ship.toLocal(from), best = null;
		double d = Double.MAX_VALUE;
		for (Vec3 p : deck.places.values()) {
			double off = p.distanceToSqr(local) + (indoors(h, p) ? 400.0 : 0.0);
			if (off < d && !deck.climb(p)) {
				d = off;
				best = p;
			}
		}
		if (best == null) {
			return false;
		}
		for (Entity one : who) {
			stand(ship, level, one, best);
		}
		return true;
	}

	/** An escape hatch of hers with no pod behind it takes {@code entity}'s caller's in. False when they are all full (or she has none). */
	public static boolean stow(Entity entity) {
		if (entity instanceof Ship ship && ship.hull() instanceof Hull h) {
			for (int i = 0; i < h.pieces.size(); i++) {
				var state = h.pieces.get(i).blockState();
				if (state.getBlock() instanceof EscapeHatchBlock && state.getValue(EscapeHatchBlock.SPENT)) {
					ship.setPiece(i, state.setValue(EscapeHatchBlock.SPENT, false));
					return true;
				}
			}
		}
		return false;
	}

	/** Puts {@code loot} about {@code entity}'s chests and barrels. */
	public static void stock(Entity entity, List<ItemStack> loot) {
		if (!(entity instanceof Ship ship)) {
			return;
		}
		List<Container> holds = ship.holds();
		for (int i = 0; i < loot.size() && !holds.isEmpty(); i++) {
			Container hold = holds.get(i % holds.size());
			for (int tries = 0; tries < 20; tries++) {
				int slot = ship.level().getRandom().nextInt(hold.getContainerSize());
				if (hold.getItem(slot).isEmpty()) {
					hold.setItem(slot, loot.get(i));
					break;
				}
			}
		}
	}
}
