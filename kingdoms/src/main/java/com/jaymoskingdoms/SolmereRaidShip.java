package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Hull;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import com.mojang.serialization.Codec;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ship the Solmeri come to conquer in (Andy, 2026-12-24: "more of a steampunk airship, as they conquered one and use that
 * tech"): copper boiler, funnels and screws under a hooped bag, drawn by {@code tools/airships/draw_prize.py}. She comes in
 * over a castle and hangs there, her ladders let down to just over its roofs; {@link SolmereConquests} says over which, who is
 * aboard, and when she goes. Nobody else can take her wheel. Like {@link SolmereShips} she is only in the world with a player
 * about.
 */
final class SolmereRaidShip {
	// ---- tuning ----
	/** {@link Crew#flag}. */
	static final String FLAG = "solmere_raid";
	static final Identifier BLOCKS = JaymosKingdoms.id("solmere_raid_ship");
	/** Put out in open sky at least this far from every player, and up to this far from her mark to manage it. */
	static final double HIDE = 96.0;
	static final int FROM = 144, FROM_NEARER = 112;
	/** Or this high over it, if there is this much sky at least. */
	static final double HIGH = 110.0, HIGH_LEAST = 40.0;
	/** Her ladders end this far over the highest roof under her; half her length, for looking under her. */
	static final int OVER = 4, HALF = 32;
	/** How tall she stands, ladders and all. */
	static final int TALL = 41;
	/** Her cloth on the way in and easing up; how near she eases, how near she's there, and how far off she makes for it again. */
	static final double CRUISE = 0.5, CREEP = 0.08, EASE = 40.0, THERE = 5.0, ADRIFT = 20.0;
	/** This far clear of her side, one who goes over it. */
	static final double RAIL = 1.5;
	/** On the way down, how far out from her side and under her keel they keep, or her planks catch them. */
	static final double CLEAR = 6.0, UNDER = 4.0;
	/** Leaving, she climbs this much, and is gone with no player this near, or after this long (ticks) anyway. */
	static final double CLIMB = 24.0, GONE = 128.0;
	static final int LEAVES = 20 * 90;

	private static final double FUNNEL_UP = 2.2;
	/** The mouths of her funnels, from her wheel (her bow is ahead, along z). */
	static final List<Vec3> FUNNELS = List.of(new Vec3(-5.0, FUNNEL_UP, 21.0), new Vec3(5.0, FUNNEL_UP, 17.0), new Vec3(5.0, FUNNEL_UP, 21.0), new Vec3(-5.0, FUNNEL_UP, 17.0));

	/** On her: the realm she came for. */
	static final AttachmentType<Integer> REALM = AttachmentRegistry.create(JaymosKingdoms.id("solmere_raid_realm"), builder -> builder.persistent(Codec.INT));

	/** Where each hangs: her ladders' foot. Asked of {@link SolmereConquests} each second, kept here for her helm. */
	private static final Map<Ship, Vec3> MARKS = new WeakHashMap<>();
	/** Those that have come to it, and stay. */
	private static final Set<Ship> ARRIVED = Collections.newSetFromMap(new WeakHashMap<>());
	/** Those on their way out, and since when. */
	private static final Map<Ship, Long> LEAVING = new WeakHashMap<>();

	/** Powers' {@code SkyRiders.escort(ServerLevel, Entity)}: her two outriders, round her in the sky as out in the dark. Null without it. */
	private static java.lang.invoke.@Nullable MethodHandle escort;

	private SolmereRaidShip() {
	}

	private static java.lang.invoke.@Nullable MethodHandle escortOf() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.SkyRiders"), "escort",
				java.lang.invoke.MethodType.methodType(void.class, ServerLevel.class, net.minecraft.world.entity.Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	private static void escorted(ServerLevel level, Ship ship) {
		if (escort == null) {
			return;
		}
		try {
			escort.invoke(level, (net.minecraft.world.entity.Entity)ship);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("The Solmeri's outriders can't fly", e);
			escort = null;
		}
	}

	static void register() {
		Crew.LIFTED.add(FLAG);
		Crew.KEPT.add(FLAG);
		escort = escortOf();
		JaymosKingdoms.LOGGER.debug("The Solmeri's raid ship: {}", REALM);
	}

	static boolean is(@Nullable Crew crew) {
		return crew != null && FLAG.equals(crew.flag);
	}

	/** Every one of them in the world. */
	static List<Ship> all(ServerLevel level) {
		return Ships.in(level).stream().filter(s -> is(s.crew)).toList();
	}

	static int realm(Ship ship) {
		return ship.getAttachedOrElse(REALM, -1);
	}

	/** Where she hangs over {@code seat}: her ladders just clear of whatever is under her; null where the sky is too low for her. */
	static @Nullable Vec3 mark(ServerLevel level, BlockPos seat) {
		int top = level.getMinY();
		for (int x = -HALF; x <= HALF; x += 2) {
			for (int z = -HALF; z <= HALF; z += 2) {
				if (Loaded.made(level, seat.getX() + x, seat.getZ() + z)) {
					top = Math.max(top, level.getHeight(Heightmap.Types.MOTION_BLOCKING, seat.getX() + x, seat.getZ() + z));
				}
			}
		}
		int y = top + OVER;
		return y + TALL >= level.getMaxY() ? null : new Vec3(seat.getX() + 0.5, y, seat.getZ() + 0.5);
	}

	/** She's put out: over {@code mark} with nobody near enough to see it, else out in the sky, to fly in. Null if she can't be yet. */
	static @Nullable Ship launch(ServerLevel level, int realm, Vec3 mark) {
		if (!near(level, mark, HIDE)) {
			Ship ship = put(level, realm, mark, Direction.NORTH);
			if (ship != null) {
				return ship;
			}
		}
		int turn = level.getRandom().nextInt(8);
		for (int i = 0; i < 16; i++) {
			double a = (i + turn) * Math.PI / 4.0;
			int from = i < 8 ? FROM : FROM_NEARER;
			Vec3 at = mark.add(Math.cos(a) * from, 6.0, Math.sin(a) * from);
			if (!near(level, at, HIDE) && level.isPositionEntityTicking(BlockPos.containing(at))) {
				Ship ship = put(level, realm, at, Direction.getApproximateNearest(-Math.cos(a), 0.0, -Math.sin(a)));
				if (ship != null) {
					return ship;
				}
			}
		}
		// (no land made far enough off to hide her: straight down out of the sky)
		double high = Math.min(level.getMaxY() - TALL - 1, mark.y + HIGH);
		return high - mark.y < HIGH_LEAST ? null : put(level, realm, new Vec3(mark.x, high, mark.z), Direction.NORTH);
	}

	private static @Nullable Ship put(ServerLevel level, int realm, Vec3 at, Direction bow) {
		Crew crew = new Crew(Crew.Side.MERCHANT, -1, "", BlockPos.containing(at));
		crew.flag = FLAG;
		Ship ship = SolmereShips.put(level, BLOCKS, Direction.NORTH, BlockPos.containing(at), bow, crew);
		if (ship == null) {
			return null;
		}
		// (what is in her chests is anyone's who can get at it)
		crew.hold = Crew.NO_HOLD;
		ship.setAttached(REALM, realm);
		return ship;
	}

	/** She hangs at {@code mark}, or makes for it. */
	static void hangs(Ship ship, Vec3 mark) {
		MARKS.put(ship, mark);
		LEAVING.remove(ship);
	}

	/** Whether she has come over where she hangs, down to it or nearly. */
	static boolean there(Ship ship) {
		Vec3 mark = MARKS.get(ship);
		return mark != null && SkyShips.flat(ship, mark) <= ADRIFT && Math.abs(ship.aloft() - mark.y) < THERE;
	}

	/** Whether she is near enough where she hangs to have her people aboard (further off, they might be left behind asleep in the chunks). */
	static boolean close(Ship ship) {
		Vec3 mark = MARKS.get(ship);
		return mark != null && SkyShips.flat(ship, mark) <= EASE;
	}

	/** She goes: off over the land, and gone once nobody is near. With a player aboard she waits. */
	static void leaves(ServerLevel level, Ship ship) {
		long now = level.getGameTime();
		if (boarded(level, ship)) {
			LEAVING.put(ship, now);
			return;
		}
		long since = LEAVING.computeIfAbsent(ship, s -> now);
		if (!near(level, ship.position(), GONE) || now - since > LEAVES) {
			Navies.stow(ship);
		}
	}

	/** Whether a player is on her or in her. */
	static boolean boarded(ServerLevel level, Ship ship) {
		return level.players().stream().anyMatch(p -> aboard(ship, p));
	}

	/** Whether {@code e} is on her decks or in her hold (not only on her ladders, or under her). */
	static boolean aboard(Ship ship, LivingEntity e) {
		return !e.isSpectator() && ship.getBoundingBox().contains(e.position()) && e.getY() > ship.getBoundingBox().minY + 7.0;
	}

	/** {@code hand} goes over her rail, on whichever side is nearer: her hull and her bag are in the way of anyone flying off her deck. */
	static void overboard(Ship ship, LivingEntity hand) {
		Vec3 seat = hand.getAttachedOrElse(Ship.SEAT, Vec3.ZERO);
		hand.stopRiding();
		Vec3 at = beside(ship, seat);
		if (at != null) {
			hand.snapTo(at.x, at.y, at.z, hand.getYRot(), 0.0F);
		}
	}

	/** The air just off her nearer rail from {@code seat}, by which they come and go; null before her hull is known. */
	static @Nullable Vec3 beside(Ship ship, Vec3 seat) {
		Hull h = ship.hull();
		return h == null ? null : ship.toWorld(seat.x < 0.0 ? h.minX - RAIL : h.maxX + 1.0 + RAIL, seat.y, seat.z);
	}

	/** Whether {@code hand} is nearer her port side: the side they leave her by (kept from then on, or one amidships would turn back and forth). */
	static boolean toPort(Ship ship, LivingEntity hand) {
		Hull h = ship.hull();
		return h != null && ship.toLocal(hand.position()).x < (h.minX + h.maxX + 1.0) / 2.0;
	}

	/** Where {@code hand}, close by her side or over her, makes for first on the way down: out from her on the side {@code port} says, and under her keel. Null once clear of her. */
	static @Nullable Vec3 clearOf(Ship ship, LivingEntity hand, boolean port) {
		Hull h = ship.hull();
		if (h == null) {
			return null;
		}
		Vec3 at = ship.toLocal(hand.position());
		double near = CLEAR - 2.0;
		if (at.y < h.minY - 2.0 || at.x < h.minX - near || at.x > h.maxX + 1.0 + near || at.z < h.minZ - near || at.z > h.maxZ + 1.0 + near) {
			return null;
		}
		return ship.toWorld(port ? h.minX - CLEAR : h.maxX + 1.0 + CLEAR, h.minY - UNDER, at.z);
	}

	/** Where {@code hand} makes for first on the way back up to {@code seat}, being under her: out from her on the side they come aboard by. Null once out from under her. */
	static @Nullable Vec3 outFromUnder(Ship ship, LivingEntity hand, Vec3 seat) {
		Hull h = ship.hull();
		if (h == null) {
			return null;
		}
		Vec3 at = ship.toLocal(hand.position());
		if (at.y >= h.minY || at.x < h.minX - RAIL || at.x > h.maxX + 1.0 + RAIL || at.z < h.minZ - RAIL || at.z > h.maxZ + 1.0 + RAIL) {
			return null;
		}
		return ship.toWorld(seat.x < 0.0 ? h.minX - CLEAR : h.maxX + 1.0 + CLEAR, h.minY - UNDER, at.z);
	}

	static boolean near(ServerLevel level, Vec3 at, double range) {
		return level.players().stream().anyMatch(p -> !p.isSpectator() && Math.hypot(p.getX() - at.x, p.getZ() - at.z) <= range);
	}

	/** The place aboard of the {@code i}th of her people: the first at her wheel, the rest spread about her deck; null if she has none. */
	static @Nullable Vec3 seat(Ship ship, int i) {
		Fleet.Stations stations = Fleet.stations(ship);
		if (i == 0 && stations.helm() != null) {
			return stations.helm();
		}
		List<Vec3> deck = stations.deck();
		return deck.isEmpty() ? stations.helm() : deck.get(Math.floorMod(i * 7919, deck.size()));
	}

	// ---- flying her ------------------------------------------------------------------------------------------------------

	/** Her helm this tick ({@link Corsairs#helm}). */
	static @Nullable Input helm(ServerLevel level, Ship ship, Crew crew) {
		smoke(level, ship);
		escorted(level, ship);
		crew.shore = null;
		Vec3 mark = MARKS.get(ship);
		if (LEAVING.containsKey(ship)) {
			boolean waits = boarded(level, ship);
			crew.steady = waits;
			return waits || mark == null ? lies(ship, ship.getYRot(), Double.NaN) : SkyShips.fly(level, ship, ship.getYRot(), CRUISE, mark.y + CLIMB);
		}
		if (mark == null) {
			crew.steady = true;
			return lies(ship, ship.getYRot(), Double.NaN);
		}
		double off = SkyShips.flat(ship, mark);
		if (off <= THERE) {
			ARRIVED.add(ship);
		} else if (off > ADRIFT) {
			ARRIVED.remove(ship);
		}
		crew.steady = ARRIVED.contains(ship);
		if (crew.steady) {
			return lies(ship, ship.getYRot(), mark.y);
		}
		float yaw = Fleet.bearing(ship, mark.x, mark.z);
		boolean turning = Math.abs(Mth.wrapDegrees(yaw - ship.getYRot())) > 50.0F;
		return SkyShips.fly(level, ship, yaw, turning || off < EASE ? CREEP : CRUISE, mark.y);
	}

	/** Every stitch off her, her head kept to {@code yaw} and her ladders' foot at {@code height}: she stays just where she is. */
	private static Input lies(Ship ship, float yaw, double height) {
		Input in = SolmereShips.hold(ship, yaw, height);
		return new Input(false, ship.sailsSet() > 0.0, in.left(), in.right(), in.jump(), false, in.sprint());
	}

	/** Coal smoke from her four funnels, and the crackle of her boiler. */
	private static void smoke(ServerLevel level, Ship ship) {
		Hull h = ship.hull();
		if (h == null || h.helm < 0 || ship.tickCount % 3 != 0) {
			return;
		}
		Ship.Piece wheel = h.pieces.get(h.helm);
		int one = ship.tickCount / 3 % FUNNELS.size();
		Vec3 funnel = FUNNELS.get(one);
		Vec3 at = ship.toWorld(wheel.x() + funnel.x, wheel.y() + funnel.y, wheel.z() + funnel.z);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y, at.z, 1, 0.1, 0.1, 0.1, 0.01);
		if (ship.tickCount % 60 == 0) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.NEUTRAL, 2.0F, 0.5F);
		}
	}
}
