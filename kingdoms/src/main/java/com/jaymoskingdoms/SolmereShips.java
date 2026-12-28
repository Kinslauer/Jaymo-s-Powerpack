package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.HelmBlock;
import com.jaymoskingdoms.sailing.SeaRoutes;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ships of Solmere (Andy's picks, 2026-12-23: the planet's people sail them): the homeland's own three, two small ones and
 * the great white-sailed one, cut out of its map ({@code tools/castle_downloads/cut_ships.py}), sailing the sea round its
 * cities (Andy's picks, 2026-12-27: on the water, not in the air) with crews of Solmeri.
 * <ul>
 * <li><b>Their round</b> ({@link Route}): the harbour, the great castle, the river's mouth below the white city, the round town,
 * and back south well out to sea, {@link #STAY} at each. The white city's own lake and the desert town's are closed to the sea:
 * the river's mouth and the harbour are the nearest she can come to them. She stops over her berth, turns along it and lies
 * there.</li>
 * <li><b>Riding</b>: anyone may step or climb aboard ({@code a ladder down each side}) and stay; the captain keeps the
 * wheel. Whoever has crossed the Solmeri is fought by her crew as by anyone there.</li>
 * <li><b>Where they are</b> goes by the clock ({@link #due}): a ship is only in the world with a player about, put out on open
 * water out of sight where she would be by now, and gone again once nobody is near.</li>
 * <li><b>A captain killed</b> leaves her adrift; another crew takes her place on the round after {@link #MANNED_AGAIN}, as for
 * each hand lost.</li>
 * </ul>
 * Powers has the people ({@code Solmeri}); it and MCA missing, no ship sails.
 */
public final class SolmereShips {
	// ---- tuning ----
	/** {@link Crew#flag}. */
	static final String FLAG = "solmere";
	/** How long she lies at each berth (ticks), and how long before she leaves her bell is heard. */
	static final int STAY = 20 * 60 * 3, BELL = 200;
	/** Put out no nearer any player than this and only with one within reach; gone once none is this near. */
	static final double HIDE = 96.0, REACH = 224.0, GONE = 256.0;
	/** One not seen under way for this long (left asleep in an unloaded chunk) is stale: the clock has moved on without her. */
	static final long STALE = 1200L;
	/** A ship whose captain was killed, and a hand killed, are replaced after this long (ticks). */
	static final long MANNED_AGAIN = 24000L * 3;
	/** Her cloth under way, coming up to a berth, and turning in place; how near she begins to ease. */
	static final double CRUISE = 1.0, EASY = 0.35, CREEP = 0.1, EASE = 70.0;
	/** Her people push her along with their ki when the wind won't: at least this way under full cloth (blocks a tick), and the most that adds. */
	static final double KI_WAY = 0.4, KI_MOST = 0.4;
	/** Easing or turning, the share of the way she has too much of that they hold her back by. */
	static final double HELD = 0.85;
	/** A turn of more than this (degrees) is come up to slowly; with her head this far off where she's going she turns where she lies first. */
	static final double SHARP = 30.0, ABOUT = 25.0;
	/** She gives way to a bigger one of theirs under way this near, ahead of her. */
	static final double GIVE_WAY = 80.0;
	/** Making no way for this long (ticks), she looks for a way round what stops her, for this long. */
	static final int HELD_UP = 200, ROUND_IT = 600;
	/** Hauled in over her berth this fast (blocks a tick). */
	static final double WARP = 0.04;
	/** A turning point is rounded this near; a berth is reached this near, or this near once she's been about it a while. */
	static final double ROUNDED = 16.0, BERTHED = 3.0, NEAR_ENOUGH = 8.0;
	static final int LONG_ABOUT = 1200;
	/** For the clock: about how fast she goes (blocks a tick), and how long coming into a berth and out of it takes. */
	static final double PACE = 0.35;
	static final int IN_AND_OUT = 600;
	/** A hand off her this near their post takes it again. */
	static final double AT_POST = 4.0;
	/** Hands are looked for at their posts this far from her at most. */
	static final double RECALL = 160.0;

	/** A place on a round: a berth ({@code yaw}: how she lies there), or a turning point. */
	record Point(int x, int z, float yaw) {
		boolean berth() {
			return !Float.isNaN(this.yaw);
		}
	}

	private static Point berth(int x, int z, float yaw) {
		return new Point(x, z, yaw);
	}

	private static Point by(int x, int z) {
		return new Point(x, z, Float.NaN);
	}

	/**
	 * The rounds, read off the map: every berth with water enough for her to turn right round in, every leg with sea room on
	 * both sides of her for all of her from her keel to her mastheads. Northward along the shore, back south by a
	 * way of its own further out.
	 */
	enum Route {
		SMALL(List.of(berth(-600, 284, 90.0F), by(-652, 280), by(-700, 208), by(-700, 180), by(-676, -72), by(-592, -176), by(-556, -200),
			by(-396, -204), berth(-356, -182, 120.0F), by(-352, -304), by(-264, -404), berth(-212, -391, 105.0F),
			berth(-172, -512, 15.0F), by(-124, -572), by(-140, -596), by(-164, -616), by(-192, -612), by(-568, -296),
			by(-740, -112), by(-740, 120), by(-688, 252), by(-640, 272))),
		GREAT(List.of(berth(-764, 212, 0.0F), by(-788, 72), by(-828, 20), by(-848, -28), by(-824, -72), by(-580, -348), by(-512, -328),
			berth(-410, -260, 125.0F), by(-324, -420), berth(-308, -439, 30.0F), by(-324, -492), by(-316, -560),
			berth(-262, -612, 45.0F), by(-316, -560), by(-416, -436), by(-592, -340), by(-848, -36), by(-828, 20), by(-784, 80)));

		final List<Point> points;

		Route(List<Point> points) {
			this.points = points;
		}

		Point at(int i) {
			return this.points.get(Math.floorMod(i, this.points.size()));
		}

		private double leg(int to) {
			Point a = this.at(to - 1), b = this.at(to);
			return Math.hypot(b.x() - a.x(), b.z() - a.z()) / PACE;
		}

		private double round() {
			double all = 0.0;
			for (int i = 0; i < this.points.size(); i++) {
				all += this.leg(i) + (this.at(i).berth() ? STAY + IN_AND_OUT : 0);
			}
			return all;
		}
	}

	/**
	 * One of the three: her blocks, how her bow lies in them, her keel's height lying on the water, her round and how far round
	 * it she sets out, her hands besides the captain.
	 */
	record Kind(Identifier blocks, Direction bow, double keel, Route route, double start, int hands) {
	}

	static final List<Kind> KINDS = List.of(
		new Kind(JaymosKingdoms.id("download/solmere_ships/great"), Direction.NORTH, 55.0, Route.GREAT, 0.0, 9),
		new Kind(JaymosKingdoms.id("download/solmere_ships/swift"), Direction.WEST, 60.0, Route.SMALL, 0.25, 4),
		new Kind(JaymosKingdoms.id("download/solmere_ships/light"), Direction.WEST, 61.0, Route.SMALL, 0.75, 3));

	/** What she's at: under way to a point, turning along a berth, lying there. */
	static final int GO = 0, TURN = 1, LIE = 3;

	/** On a ship: which of {@link #KINDS} she is, the point she's bound for or at, what she's at and since when, and when she was last under a captain. */
	record Voyage(int kind, int point, int phase, long since, long seen) {
		static final Codec<Voyage> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("kind").forGetter(Voyage::kind),
			Codec.INT.fieldOf("point").forGetter(Voyage::point),
			Codec.INT.fieldOf("phase").forGetter(Voyage::phase),
			Codec.LONG.fieldOf("since").forGetter(Voyage::since),
			Codec.LONG.fieldOf("seen").forGetter(Voyage::seen)).apply(i, Voyage::new));

		Voyage to(int phase, long now) {
			return new Voyage(this.kind, this.point, phase, now, now);
		}

		Voyage on(long now) {
			return new Voyage(this.kind, this.point + 1, GO, now, now);
		}

		Kind ship() {
			return KINDS.get(Math.floorMod(this.kind, KINDS.size()));
		}
	}

	/** On one of a crew: their ship, their place aboard her (in her frame), and which of {@link #KINDS} she is. */
	record Post(UUID ship, Vec3 seat, int kind, boolean captain) {
		static final Codec<Post> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("ship").forGetter(Post::ship),
			Vec3.CODEC.fieldOf("seat").forGetter(Post::seat),
			Codec.INT.fieldOf("kind").forGetter(Post::kind),
			Codec.BOOL.fieldOf("captain").forGetter(Post::captain)).apply(i, Post::new));
	}

	static final AttachmentType<Voyage> VOYAGE = AttachmentRegistry.create(JaymosKingdoms.id("solmere_voyage"), builder -> builder.persistent(Voyage.CODEC));
	static final AttachmentType<Post> POST = AttachmentRegistry.create(JaymosKingdoms.id("solmere_post"), builder -> builder.persistent(Post.CODEC));
	/** On Solmere: when a captain (key {@code <kind>}) or a hand ({@code <kind>/<n>}) of a ship was killed. */
	static final AttachmentType<Map<String, Long>> DEAD = AttachmentRegistry.create(JaymosKingdoms.id("solmere_crews_dead"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	static final ResourceKey<Level> SOLMERE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "solmere"));

	private static @Nullable Method homeland, hand;

	static {
		if (McaCompat.LOADED && FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> folk = Class.forName("com.jaymospowers.power.zfighter.solmere.Solmeri", false, SolmereShips.class.getClassLoader());
				homeland = folk.getMethod("homeland", ServerLevel.class);
				hand = folk.getMethod("hand", ServerLevel.class, Vec3.class, float.class, boolean.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				homeland = null;
				hand = null;
			}
		}
	}

	private SolmereShips() {
	}

	static void register() {
		Crew.LIFTED.add(FLAG);
		JaymosKingdoms.LOGGER.debug("Solmere's ships: {} {} {}", VOYAGE, POST, DEAD);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = server.getLevel(SOLMERE);
			if (level != null && server.getTickCount() % 20 == 13) {
				tick(level);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Post post = entity.getAttached(POST);
			if (post != null && entity.level() instanceof ServerLevel level) {
				died(level, post);
			}
		});
	}

	/** Whether {@code crew} sails one of the Solmeri's ships. */
	static boolean is(Crew crew) {
		return FLAG.equals(crew.flag);
	}

	// ---- in and out of the world ------------------------------------------------------------------------------------------

	private static void tick(ServerLevel level) {
		long now = level.getGameTime();
		boolean[] out = new boolean[KINDS.size()];
		for (Ship ship : List.copyOf(Ships.in(level))) {
			Voyage v = ship.getAttached(VOYAGE);
			if (v == null || ship.isRemoved() || ship.crew == null || !is(ship.crew)) {
				continue;
			}
			int k = Math.floorMod(v.kind(), KINDS.size());
			boolean adrift = !manned(level, ship);
			// (one still up in the air, from when they flew, is put away the same)
			boolean stale = now - v.seen() > STALE && !adrift || ship.flying();
			if (!near(level, ship.position(), GONE) || (out[k] || stale) && !near(level, ship.position(), HIDE)) {
				stow(level, ship);
			} else {
				out[k] = true;
			}
		}
		if (level.players().isEmpty() || !homeland(level)) {
			return;
		}
		for (int k = 0; k < out.length; k++) {
			if (!out[k] && !dead(level, Integer.toString(k), now)) {
				Due due = due(k, now);
				if (!near(level, due.at(), HIDE) && near(level, due.at(), REACH) && level.isPositionEntityTicking(BlockPos.containing(due.at()))) {
					launch(level, k, due.at(), due.point(), due.phase());
				}
			}
		}
	}

	private static boolean near(ServerLevel level, Vec3 at, double range) {
		return level.players().stream().anyMatch(p -> !p.isSpectator() && Math.hypot(p.getX() - at.x, p.getZ() - at.z) <= range);
	}

	private static boolean homeland(ServerLevel level) {
		if (homeland == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(homeland.invoke(null, level));
		} catch (ReflectiveOperationException | RuntimeException e) {
			homeland = null;
			return false;
		}
	}

	/** Where a ship is by the clock: at which spot (her keel's height), bound for or at which point. */
	record Due(Vec3 at, int point, int phase) {
	}

	static Due due(int kind, long now) {
		Kind k = KINDS.get(kind);
		Route route = k.route();
		double t = (now + k.start() * route.round()) % route.round();
		for (int i = 1; ; i++) {
			Point to = route.at(i), from = route.at(i - 1);
			double leg = route.leg(i);
			if (t < leg) {
				double s = t / leg;
				return new Due(new Vec3(from.x() + (to.x() - from.x()) * s, k.keel(), from.z() + (to.z() - from.z()) * s), i % route.points.size(), GO);
			}
			t -= leg;
			if (to.berth()) {
				if (t < STAY + IN_AND_OUT) {
					return new Due(new Vec3(to.x(), k.keel(), to.z()), i % route.points.size(), TURN);
				}
				t -= STAY + IN_AND_OUT;
			}
		}
	}

	/** {@code kind}'s ship laid on open water (or in the sky, where {@code at} is) with her keel at {@code at}, cast off and manned; null (nothing left behind) if she couldn't be. */
	static @Nullable Ship launch(ServerLevel level, int kind, Vec3 at, int point, int phase) {
		Kind k = KINDS.get(kind);
		Point to = k.route().at(point);
		// her bow the way she's going
		Direction bow = phase == GO ? Direction.getApproximateNearest(to.x() + 0.5 - at.x, 0.0, to.z() + 0.5 - at.z) : Direction.fromYRot(to.yaw());
		if (bow.getAxis() == Direction.Axis.Y) {
			bow = Direction.NORTH;
		}
		Crew crew = new Crew(Crew.Side.MERCHANT, -1, "", BlockPos.containing(at));
		crew.flag = FLAG;
		Ship ship = put(level, k.blocks(), k.bow(), BlockPos.containing(at), bow, crew);
		if (ship == null) {
			return null;
		}
		// (nothing of hers is kept from anyone: her chests are bare)
		crew.hold = Crew.NO_HOLD;
		long now = level.getGameTime();
		ship.setAttached(VOYAGE, new Voyage(kind, point, phase, now, now));
		if (!man(level, ship, crew, kind, now)) {
			stow(level, ship);
			return null;
		}
		return ship;
	}

	/**
	 * The ship {@code blocks}, whose bow lies {@code ahead} in them, laid in the open sky or on open water with the bottom of
	 * them at {@code keel} and her bow {@code bow}, and cast off; null (nothing left behind) if there's no room or she wouldn't go.
	 */
	static @Nullable Ship put(ServerLevel level, Identifier blocks, Direction ahead, BlockPos keel, Direction bow, Crew crew) {
		Optional<StructureTemplate> found = level.getServer().getStructureTemplateManager().get(blocks);
		if (found.isEmpty() || found.get().getSize().getX() == 0) {
			JaymosKingdoms.LOGGER.warn("Solmere's ships: no ship {}", blocks);
			return null;
		}
		StructureTemplate template = found.get();
		Rotation turn = Rotation.NONE;
		for (Rotation r : Rotation.values()) {
			if (r.rotate(ahead) == bow) {
				turn = r;
			}
		}
		StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(turn).setIgnoreEntities(true).setKnownShape(true);
		// (just as she was cut: her ladders and torches hang where they hung)
		BoundingBox lies = template.getBoundingBox(settings, BlockPos.ZERO);
		BlockPos origin = keel.offset(-(lies.minX() + lies.maxX()) / 2, -lies.minY(), -(lies.minZ() + lies.maxZ()) / 2);
		BoundingBox box = template.getBoundingBox(settings, origin);
		BlockPos lo = new BlockPos(box.minX(), box.minY(), box.minZ()), hi = new BlockPos(box.maxX(), box.maxY(), box.maxZ());
		if (!Loaded.made(level, lo, hi) || box.maxY() >= level.getMaxY()) {
			return null;
		}
		LongOpenHashSet wet = new LongOpenHashSet();
		int sea = Integer.MIN_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			BlockState state = level.getBlockState(p);
			if (state.getFluidState().is(FluidTags.WATER) && state.getCollisionShape(level, p).isEmpty()) {
				wet.add(p.asLong());
				sea = Math.max(sea, p.getY());
			} else if (!state.isAir()) {
				return null;
			}
		}
		template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		BlockPos helm = null;
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			if (level.getBlockState(p).getBlock() instanceof HelmBlock) {
				helm = p.immutable();
				break;
			}
		}
		boolean afloat = !wet.isEmpty();
		if (helm != null && afloat) {
			// (she lies as deep as she was moored in the map)
			Ship.laidOn(level, helm, sea + 0.9F - lo.getY());
		}
		Ship ship = helm == null ? null : Fleet.castOff(level, helm, crew);
		if (ship != null && ship.flying() == afloat) {
			ship.discard();
			ship = null;
		}
		// whatever wasn't joined to her (or all of her, if she wouldn't go) is taken out of the sky again, and the sea closes over it
		int left = 0;
		BlockState water = Blocks.WATER.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			BlockState state = level.getBlockState(p), was = wet.contains(p.asLong()) ? water : air;
			if (state != was) {
				if (!state.isAir() && !state.is(Blocks.WATER)) {
					left++;
				}
				level.removeBlockEntity(p);
				level.setBlock(p, was, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
		if (ship == null || left > 0) {
			JaymosKingdoms.LOGGER.warn("Solmere's ships: {} {}, {} blocks not hers", blocks, ship == null ? "wouldn't go" : "sailed", left);
		}
		return ship;
	}

	/** Her crew at their posts: a captain at the wheel and her hands about her deck, short of those killed lately. False with no captain. */
	private static boolean man(ServerLevel level, Ship ship, Crew crew, int kind, long now) {
		Fleet.Stations stations = Fleet.stations(ship);
		if (stations.helm() == null) {
			return false;
		}
		LivingEntity captain = hand(level, ship, stations.helm(), kind, true);
		if (captain == null) {
			return false;
		}
		crew.captain = captain.getUUID();
		List<Vec3> deck = new ArrayList<>(stations.deck());
		java.util.Collections.shuffle(deck, new java.util.Random(level.getRandom().nextLong()));
		for (int i = 0, put = 0; i < KINDS.get(kind).hands() && put < deck.size(); i++) {
			if (!dead(level, kind + "/" + i, now)) {
				hand(level, ship, deck.get(put++), kind, false);
			}
		}
		return true;
	}

	private static @Nullable LivingEntity hand(ServerLevel level, Ship ship, Vec3 seat, int kind, boolean captain) {
		if (hand == null) {
			return null;
		}
		try {
			if (!(hand.invoke(null, level, ship.toWorld(seat.x, seat.y, seat.z), ship.getYRot(), captain) instanceof LivingEntity made)) {
				return null;
			}
			made.setAttached(POST, new Post(ship.getUUID(), seat, kind, captain));
			if (!ship.takeAboard(made, seat)) {
				made.discard();
				return null;
			}
			return made;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Solmere's ships: no crew", e);
			hand = null;
			return null;
		}
	}

	/** She and her crew are out of the world, whoever of them is off her too. */
	static void stow(ServerLevel level, Ship ship) {
		for (LivingEntity e : crew(level, ship)) {
			e.discard();
		}
		Navies.stow(ship);
	}

	private static List<LivingEntity> crew(ServerLevel level, Ship ship) {
		return level.getEntitiesOfClass(LivingEntity.class, ship.getBoundingBox().inflate(RECALL),
			e -> e.getAttached(POST) instanceof Post post && post.ship().equals(ship.getUUID()));
	}

	/** Whether her captain lives, aboard or off her fighting. */
	private static boolean manned(ServerLevel level, Ship ship) {
		return ship.crew != null && ship.crew.captain != null && level.getEntity(ship.crew.captain) instanceof LivingEntity captain && captain.isAlive();
	}

	// ---- her dead ----------------------------------------------------------------------------------------------------------

	private static void died(ServerLevel level, Post post) {
		long now = level.getGameTime();
		Map<String, Long> dead = new HashMap<>(level.getAttachedOrElse(DEAD, Map.of()));
		dead.values().removeIf(at -> now - at >= MANNED_AGAIN);
		if (post.captain()) {
			dead.put(Integer.toString(post.kind()), now);
		} else {
			for (int i = 0; i < KINDS.get(Math.floorMod(post.kind(), KINDS.size())).hands(); i++) {
				if (dead.putIfAbsent(post.kind() + "/" + i, now) == null) {
					break;
				}
			}
		}
		level.setAttached(DEAD, Map.copyOf(dead));
	}

	private static boolean dead(ServerLevel level, String who, long now) {
		Long at = level.getAttachedOrElse(DEAD, Map.<String, Long>of()).get(who);
		return at != null && now - at < MANNED_AGAIN;
	}

	/** She goes down: another is long in coming. */
	static void lost(ServerLevel level, Ship ship) {
		Voyage v = ship.getAttached(VOYAGE);
		if (v != null) {
			Map<String, Long> dead = new HashMap<>(level.getAttachedOrElse(DEAD, Map.of()));
			dead.put(Integer.toString(v.kind()), level.getGameTime());
			level.setAttached(DEAD, Map.copyOf(dead));
		}
	}

	/**
	 * Called by Powers (reflection), of one of a crew who is off their ship with nobody left to fight: where their post is now, to
	 * fly back to; null once they've taken it again, or if she's gone.
	 */
	public static @Nullable Vec3 post(LivingEntity e) {
		Post post = e.getAttached(POST);
		if (post == null || !(e.level() instanceof ServerLevel level) || !(level.getEntity(post.ship()) instanceof Ship ship) || ship.isRemoved()
			|| ship.crew == null || ship.foundering()) {
			return null;
		}
		Vec3 at = ship.toWorld(post.seat().x, post.seat().y, post.seat().z);
		if (at.distanceTo(e.position()) > AT_POST) {
			return at;
		}
		return ship.takeAboard(e, post.seat()) ? null : at;
	}

	// ---- sailing her -------------------------------------------------------------------------------------------------------

	/** Her helm this tick ({@link Corsairs#helm}); null with her captain dead: she drifts. */
	static @Nullable Input helm(ServerLevel level, Ship ship, Crew crew) {
		crew.shore = null;
		crew.steady = false;
		Voyage v = ship.getAttached(VOYAGE);
		if (v == null || !manned(level, ship)) {
			return null;
		}
		long now = level.getGameTime();
		if (!crew.captained(ship) || ship.flying()) {
			// (her captain is off fighting, or she hangs in the air with nowhere to sail: she waits where she is)
			crew.steady = true;
			return hold(ship, ship.getYRot(), Double.NaN);
		}
		Route route = v.ship().route();
		Point to = route.at(v.point());
		Vec3 mark = new Vec3(to.x() + 0.5, 0.0, to.z() + 0.5);
		double off = SkyShips.flat(ship, mark);
		long at = now - v.since();
		Voyage next = v;
		Input input;
		switch (v.phase()) {
			case GO -> {
				if (now - v.seen() > STALE) {
					// (come back to by someone after a while asleep: she only now goes on)
					crew.stuck = 0;
				}
				Float round = crew.stuck > HELD_UP ? SeaRoutes.steer(level, ship, crew, BlockPos.containing(mark.x, ship.getY(), mark.z)) : null;
				float yaw = round != null ? round : Fleet.bearing(ship, mark.x, mark.z);
				double away = Math.abs(Mth.wrapDegrees(yaw - ship.getYRot()));
				boolean yields = yields(level, ship, v);
				// (coming up to a berth, or to a turn too sharp to take under full cloth, she eases)
				Point after = route.at(v.point() + 1);
				boolean slow = to.berth() || Math.abs(Mth.wrapDegrees(Fleet.bearing(ship, after.x() + 0.5, after.z() + 0.5) - yaw)) > SHARP;
				double cloth = yields || away > ABOUT ? 0.0 : !slow || off > EASE ? CRUISE : off > 24.0 || !to.berth() ? EASY : CREEP;
				push(ship, yaw, cloth, slow && off < EASE || away > ABOUT);
				input = Fleet.steer(ship, yaw, cloth, false, false);
				crew.stuck = crew.stuck > HELD_UP + ROUND_IT ? 0 : crew.stuck > HELD_UP || !yields && ship.drift().horizontalDistance() < 0.01 ? crew.stuck + 1 : 0;
				if (!to.berth()) {
					next = off < ROUNDED ? v.on(now) : v;
				} else if (off < BERTHED || off < NEAR_ENOUGH && at > LONG_ABOUT) {
					next = v.to(TURN, now);
				}
			}
			case TURN -> {
				float yaw = along(ship, to.yaw());
				warp(ship, mark);
				input = hold(ship, yaw, Double.NaN);
				if (Math.abs(Mth.wrapDegrees(yaw - ship.getYRot())) <= 5.0F && off < BERTHED || at > LONG_ABOUT) {
					next = v.to(LIE, now);
					bell(level, ship);
				}
			}
			default -> {
				warp(ship, mark);
				input = hold(ship, along(ship, to.yaw()), Double.NaN);
				if (at == STAY - BELL) {
					bell(level, ship);
				}
				if (at >= STAY) {
					next = v.on(now);
				}
			}
		}
		if (next == v && now - v.seen() >= 100) {
			next = new Voyage(v.kind(), v.point(), v.phase(), v.since(), now);
		}
		if (next != v) {
			ship.setAttached(VOYAGE, next);
		}
		return input;
	}

	/** Her people's ki at her stern: what way the wind doesn't give her under {@code cloth}, the way her head points; or {@code held}, taking the way off her that's over it. */
	private static void push(Ship ship, float yaw, double cloth, boolean held) {
		float off = Mth.wrapDegrees(yaw - ship.getYRot()), heading = ship.getYRot() * Mth.DEG_TO_RAD;
		double over = KI_WAY * cloth - Math.max(0.0, ship.way());
		double push = over >= 0.0 ? Math.min(over, KI_MOST) * Math.max(0.0, Mth.cos(off * Mth.DEG_TO_RAD)) : held ? over * HELD : 0.0;
		if (push != 0.0) {
			ship.tow(new Vec3(-Mth.sin(heading) * push, 0.0, Mth.cos(heading) * push));
		}
	}

	/** At her berth she's hauled in over it, a little at a time, and held there. */
	private static void warp(Ship ship, Vec3 mark) {
		Vec3 in = new Vec3(mark.x - ship.getX(), 0.0, mark.z - ship.getZ());
		double far = in.length();
		if (far > 0.05) {
			ship.tow(in.scale(Math.min(WARP, far) / far));
		}
	}

	/** Whether a bigger one of theirs under way is close ahead of her: she lets her go by (the bigger never waits, so neither waits on the other). */
	private static boolean yields(ServerLevel level, Ship ship, Voyage v) {
		float heading = ship.getYRot() * Mth.DEG_TO_RAD;
		for (Ship other : Ships.in(level)) {
			Voyage o = other == ship || other.isRemoved() || other.flying() ? null : other.getAttached(VOYAGE);
			if (o != null && o.phase() == GO && o.kind() < v.kind() && other.distanceTo(ship) < GIVE_WAY
				&& (other.getX() - ship.getX()) * -Mth.sin(heading) + (other.getZ() - ship.getZ()) * Mth.cos(heading) > 0.0) {
				return true;
			}
		}
		return false;
	}

	/** {@code yaw} or the other way about, whichever is less of a turn: her berth is as long either way. */
	private static float along(Ship ship, float yaw) {
		return Math.abs(Mth.wrapDegrees(yaw - ship.getYRot())) <= 90.0F ? yaw : yaw + 180.0F;
	}

	/** Sails struck, her head brought to {@code yaw}, her keel to {@code height} (NaN: kept where it is). */
	static Input hold(Ship ship, float yaw, double height) {
		Input rudder = Fleet.steer(ship, yaw, 0.0, false, false);
		boolean up = !Double.isNaN(height) && (!ship.flying() && height > ship.getY() || ship.aloft() < height - 0.15);
		boolean down = !Double.isNaN(height) && ship.aloft() > height + 0.15;
		return new Input(false, rudder.backward(), rudder.left(), rudder.right(), up, false, down);
	}

	private static void bell(ServerLevel level, Ship ship) {
		level.playSound(null, ship.getX(), ship.getY() + 6.0, ship.getZ(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2.5F, 0.8F);
	}
}
