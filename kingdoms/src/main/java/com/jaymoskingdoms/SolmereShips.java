package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.HelmBlock;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
 * the great white-sailed one, cut out of its map ({@code tools/castle_downloads/cut_ships.py}), flying round its cities with
 * crews of Solmeri.
 * <ul>
 * <li><b>Their round</b> ({@link Route}): the round town, the great castle, the desert town, the white city, the harbour, and
 * round again, {@link #STAY} at each. A ship crosses over the roofs, stops over her berth, turns along it and comes straight
 * down: onto the water, or where there's none wide enough for the great ship, low over open ground.</li>
 * <li><b>Riding</b>: anyone may step or climb aboard ({@code a ladder down each side}) and stay; the captain keeps the
 * wheel. Whoever has crossed the Solmeri is fought by her crew as by anyone there.</li>
 * <li><b>Where they are</b> goes by the clock ({@link #due}): a ship is only in the world with a player about, put out in open
 * sky out of sight where she would be by now, and gone again once nobody is near.</li>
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
	/** One not seen flying for this long (left asleep in an unloaded chunk) is stale: the clock has moved on without her. */
	static final long STALE = 1200L;
	/** A ship whose captain was killed, and a hand killed, are replaced after this long (ticks). */
	static final long MANNED_AGAIN = 24000L * 3;
	/** Her cloth under way, coming up to a berth, and turning in place; how near she begins to ease. */
	static final double CRUISE = 0.6, EASY = 0.15, CREEP = 0.05, EASE = 70.0;
	/** A turning point is rounded this near; a berth is reached this near, or this near once she's been about it a while. */
	static final double ROUNDED = 16.0, BERTHED = 3.0, NEAR_ENOUGH = 8.0;
	static final int LONG_ABOUT = 1200, SETTLING = 1600;
	/** For the clock: about how fast she goes (blocks a tick), and how long coming down and going up take. */
	static final double PACE = 0.4;
	static final int DOWN_AND_UP = 1200;
	/** A hand off her this near their post takes it again. */
	static final double AT_POST = 4.0;
	/** Hands are looked for at their posts this far from her at most. */
	static final double RECALL = 160.0;

	/** A place on a round: a berth ({@code yaw}: how she lies there; {@code low}: her keel's height there, NaN on the water), or a turning point. */
	record Point(int x, int z, float yaw, double low) {
		boolean berth() {
			return !Float.isNaN(this.yaw);
		}
	}

	private static Point berth(int x, int z, float yaw, double low) {
		return new Point(x, z, yaw, low);
	}

	private static Point by(int x, int z) {
		return new Point(x, z, Float.NaN, 0.0);
	}

	/** A berth on the water: her keel as deep in it as she was moored in the map ({@link Kind#keel}). */
	private static final double AFLOAT = Double.NaN;

	/**
	 * The rounds, read off the map: every berth clear water (or open ground, {@code low} over the tallest thing on it) for her
	 * whole length as she lies, every leg clear of the roofs and spires at her cruising height.
	 */
	enum Route {
		SMALL(112.0, List.of(berth(-178, -448, 0.0F, AFLOAT), berth(-324, -216, 75.0F, AFLOAT), by(-592, -176), by(-624, -128), by(-608, 208),
			berth(-490, 374, 120.0F, AFLOAT), berth(-566, 478, 60.0F, AFLOAT), by(-512, 384), by(-512, 336), by(-608, 208), by(-624, -144),
			by(-560, -208), by(-48, -256), berth(-32, -258, 0.0F, AFLOAT), by(-48, -288))),
		GREAT(124.0, List.of(berth(-148, -562, 150.0F, AFLOAT), berth(-358, -226, 90.0F, AFLOAT), by(-608, -192), by(-656, -112), by(-656, 288),
			by(-464, 304), berth(-408, 360, 0.0F, 75.0), by(-464, 304), berth(-656, 288, 90.0F, AFLOAT), by(-656, -112), by(-608, -192), by(-576, -224),
			berth(-62, -258, 60.0F, 66.0)));

		/** Her keel's height between cities. */
		final double cruise;
		final List<Point> points;

		Route(double cruise, List<Point> points) {
			this.cruise = cruise;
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
				all += this.leg(i) + (this.at(i).berth() ? STAY + DOWN_AND_UP : 0);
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

	/** What she's at: under way to a point, turning over a berth, coming down, lying there, going up. */
	static final int GO = 0, TURN = 1, DOWN = 2, LIE = 3, UP = 4;

	/** On a ship: which of {@link #KINDS} she is, the point she's bound for or at, what she's at and since when, and when she last flew. */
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
			boolean stale = now - v.seen() > STALE && !adrift;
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

	/** Where a ship is by the clock: over which spot (at her cruising height), bound for or over which point. */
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
				return new Due(new Vec3(from.x() + (to.x() - from.x()) * s, route.cruise, from.z() + (to.z() - from.z()) * s), i % route.points.size(), GO);
			}
			t -= leg;
			if (to.berth()) {
				if (t < STAY + DOWN_AND_UP) {
					return new Due(new Vec3(to.x(), route.cruise, to.z()), i % route.points.size(), TURN);
				}
				t -= STAY + DOWN_AND_UP;
			}
		}
	}

	/** {@code kind}'s ship laid in the open sky with her keel at {@code at}, cast off and manned; null (nothing left behind) if she couldn't be. */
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
	 * The ship {@code blocks}, whose bow lies {@code ahead} in them, laid in the open sky with the bottom of them at {@code keel}
	 * and her bow {@code bow}, and cast off; null (nothing left behind) if there's no room or she wouldn't go.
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
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			if (!level.getBlockState(p).isAir()) {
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
		Ship ship = helm == null ? null : Fleet.castOff(level, helm, crew);
		if (ship != null && !ship.flying()) {
			ship.discard();
			ship = null;
		}
		// whatever wasn't joined to her (or all of her, if she wouldn't go) is taken out of the sky again
		int left = 0;
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			BlockState state = level.getBlockState(p);
			if (!state.isAir()) {
				left++;
				level.removeBlockEntity(p);
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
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
		if (!crew.captained(ship)) {
			// (her captain is off fighting: she waits where she is)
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
				float yaw = Fleet.bearing(ship, mark.x, mark.z);
				double away = Math.abs(Mth.wrapDegrees(yaw - ship.getYRot()));
				double cloth = away > 50.0 ? CREEP : !to.berth() || off > EASE ? CRUISE : off > 24.0 ? EASY : CREEP;
				input = SkyShips.fly(level, ship, yaw, cloth, route.cruise);
				if (!to.berth()) {
					next = off < ROUNDED ? v.on(now) : v;
				} else if (off < BERTHED || off < NEAR_ENOUGH && at > LONG_ABOUT) {
					next = v.to(TURN, now);
				}
			}
			case TURN -> {
				crew.steady = true;
				float yaw = along(ship, to.yaw());
				input = hold(ship, yaw, route.cruise);
				if (Math.abs(Mth.wrapDegrees(yaw - ship.getYRot())) <= 5.0F && ship.drift().horizontalDistance() < 0.02 || at > LONG_ABOUT) {
					next = v.to(DOWN, now);
				}
			}
			case DOWN -> {
				crew.steady = true;
				double low = Double.isNaN(to.low()) ? v.ship().keel() : to.low();
				input = hold(ship, along(ship, to.yaw()), low);
				if (!ship.flying() || ship.getY() <= low + 0.5 || at > 40 && Math.abs(ship.drift().y) < 0.005) {
					next = v.to(LIE, now);
					bell(level, ship);
				}
			}
			case LIE -> {
				crew.steady = true;
				input = hold(ship, along(ship, to.yaw()), Double.NaN);
				if (at == STAY - BELL) {
					bell(level, ship);
				}
				if (at >= STAY) {
					next = v.to(UP, now);
				}
			}
			default -> {
				crew.steady = true;
				input = hold(ship, ship.getYRot(), route.cruise);
				if (ship.getY() >= route.cruise - 1.0 || at > SETTLING) {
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
