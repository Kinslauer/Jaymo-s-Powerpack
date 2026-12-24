package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.FilmCity;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.films.LoreFilmClient.Actor;
import com.jaymoskingdoms.client.films.LoreFilmClient.Film;
import com.jaymoskingdoms.films.LoreFilms;
import com.mojang.math.Transformation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The teaser's city, staged in a real capital: a farmer looks up from his row as the gate goes up, and the camera goes
 * in under it, over the market and into the hall where the king hears his people; the square by night, a bonfire
 * and rockets over the castle; one street through the four seasons; the king alone, and what sits under his face; the
 * true king chained under his own keep; and the realm's dragon asleep on the keep in the snow, its tamer walking up.
 *
 * <p>The film is told only where the capital's places are ({@link FilmCity#site}): the bell, the throne, the keep's
 * door, the gate in the wall. Everything else each of its {@link Scene}s measures from the blocks themselves, on this
 * game: which way the throne faces and how long and wide its hall is, where the square lies open, which street runs
 * straight. Each is framed from its own place ({@link Place}) in the drawn film's timings, and its camera is lifted over
 * whatever real roof or tree stands in its way ({@link #lift}).
 *
 * <p>A capital is wider than the land a game is sent round its player, so the film has its viewer's body (unseen while
 * it plays) stood wherever its camera is going ({@link #carry}), and a scene is measured only once its land has come: a
 * cut waits under its own veil for that if it must ({@link #waits}). Nothing here is taped, and everything it adds (its
 * cast, a block changed) is on this screen only.
 */
final class TeaserCity implements LoreFilmClient.Script {
	/**
	 * The film's beats (ticks): the cut hidden in the gate's dark, the one hidden in the sky where the castle stands off
	 * from its town ({@link #farCastle}), the one at the castle door, then each shot's first
	 * tick: the festival, the four seasons, the king alone, the vault under the keep, the dragon; and the end.
	 */
	static final int GATE_CUT = 107, SKY_CUT = 170, DOOR_CUT = 224, FEST = 352, STREET = 484, CROWN_A = 614, CROWN_B = 680, ROOST = 780, END = LoreFilms.TEASER_CITY_TICKS;
	/** The hours this game's clocks read: a low sun in the east or in the west, the festival's night, the street's day. */
	static final long MORNING = 1200L, EVENING = 10900L, NIGHT = 16000L, DAY = 4500L;
	/** What is drawn of the cast is two ticks behind the film's clock (set at a tick's end, moved there over the next): the camera keeps to that. */
	static final double BEHIND = 2.0;
	/** A walker steps over anything lower than this in the block ahead (a carpet, a slab's lower half). */
	static final double STEP = 0.55;
	/** The camera keeps this far (blocks, every way) from anything solid, and is lifted clear by this much over what it must cross. */
	static final double BODY = 0.45, OVER = 0.6;
	/** A lift over a roof begins this many ticks before the roof and ends as long after. */
	static final int LIFT_AHEAD = 12;
	/** The veils a cut hides under. */
	static final int WHITE = 0xFFF6DC, DARK = 0x05060C;
	/**
	 * A campfire's smoke: how far to either side of the camera's way and how far under it a lit one is looked for (blocks;
	 * the smoke stands some twenty blocks over its fire), and every how many ticks of that way.
	 */
	static final int SMOKE_ASIDE = 5, SMOKE_UNDER = 20, SMOKE_EVERY = 4;
	/**
	 * The columns (x and z, packed) of the cooking fires a scene has put out on this screen ({@link Scene#clearSmoke}). The
	 * smoke already in the air over such a fire goes out with it ({@code FilmQuenchedSmokeMixin}): a puff lives up to six
	 * seconds, long enough to hang in front of a lens that comes by early in the shot.
	 */
	private static final java.util.Set<Long> QUENCHED = new java.util.HashSet<>();

	/** Whether the campfire in the column at {@code x}, {@code z} is one that a scene of the film now playing has put out. */
	static boolean quenched(int x, int z) {
		return !QUENCHED.isEmpty() && QUENCHED.contains(column(x, z));
	}

	private static long column(int x, int z) {
		return (long)x << 32 | z & 0xFFFFFFFFL;
	}

	/** A place the film fits itself to: a point of the world, the way that is ahead there (its right hand is the film's right), heights counted from the point's own. */
	static final class Place {
		final double x, y, z, fx, fz;

		Place(double x, double y, double z, double fx, double fz) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.fx = fx;
			this.fz = fz;
		}

		Vec3 at(double f, double s, double up) {
			return new Vec3(this.x + this.fx * f - this.fz * s, this.y + up, this.z + this.fz * f + this.fx * s);
		}

		/** The way someone faces to look along this place's {@code (df, ds)} (degrees). */
		float yaw(double df, double ds) {
			return (float)Math.toDegrees(Math.atan2(-(this.fx * df - this.fz * ds), this.fz * df + this.fx * ds));
		}
	}

	/** One unbroken stretch of the camera's way, from a cut to the next: its keys (where the eye is, what it looks at, the lens it was framed for), then the path through them. */
	final class Flight {
		final int from, to;
		private final List<double[]> keys = new ArrayList<>();
		private @Nullable FilmCamera cam;

		private Flight(int from, int to) {
			this.from = from;
			this.to = to;
		}

		/** At the film's {@code tick} the eye is at {@code eye}, looking at {@code look}, framed for {@code lens} degrees; moved in toward it by {@code most} blocks at the most. */
		Flight key(double tick, Vec3 eye, Vec3 look, double lens, double most) {
			Vec3 o = TeaserCity.this.f.origin;
			this.keys.add(new double[] {tick - this.from, eye.x - o.x, eye.y - o.y, eye.z - o.z, look.x - o.x, look.y - o.y, look.z - o.z, lens, most});
			return this;
		}

		Flight key(double tick, Vec3 eye, Vec3 look, double lens) {
			return this.key(tick, eye, look, lens, FilmCamera.DOLLY_MOST);
		}

		/** The path through the keys, as they are. */
		Flight fly() {
			this.cam = FilmCamera.through(this.keys.toArray(double[][]::new), this.to - this.from + 1);
			return this;
		}

		/** The path through the keys, lifted over whatever of the town stands in its way before the film's tick {@code until} (past that it is going where it means to: up to a door). */
		Flight flyOver(int until) {
			this.fly();
			TeaserCity.this.lift(this.cam.path, until - this.from);
			return this;
		}

		/** The camera as its keys have it at the film's tick {@code at}: {eye x, y, z, what it looks at x, y, z, the lens, the most it may be moved in}, from the film's origin. */
		double[] shot(double at) {
			return this.cam.at(Mth.clamp(at - this.from, 0.0, this.to - this.from));
		}
	}

	/**
	 * A shot, or a leg of one, at one place of the capital. It knows roughly where it is from the site's numbers alone
	 * ({@link #needs}); once that land is on this game it measures its place and lays its camera's way ({@link #fit}); at
	 * its first tick its cast comes on ({@link #enter}), and at its last goes ({@link #leave}).
	 */
	abstract static class Scene {
		final TeaserCity city;
		final Film f;
		final int from, to;
		/** The veil it comes in under and how long that takes to lift (ticks), and the veil the shot before goes out under, and how long that takes to come down. */
		int veilIn = DARK, veilOut = DARK;
		float lifts = 8.0F, falls = 6.0F;
		final List<Flight> flights = new ArrayList<>();
		final List<Actor> cast = new ArrayList<>();
		final List<CityFolk.Folk> folk = new ArrayList<>();
		final List<Entity> props = new ArrayList<>();
		/** The blocks it put on this screen for its own time only (a fire), and what stood there. */
		private final Map<BlockPos, BlockState> lent = new LinkedHashMap<>();
		/** The columns of the cooking fires it put out ({@link #clearSmoke}). */
		private final List<Long> quenched = new ArrayList<>();
		boolean fitted, entered, left;

		Scene(TeaserCity city, int from, int to) {
			this.city = city;
			this.f = city.f;
			this.from = from;
			this.to = to;
		}

		/** The points whose land must be on this game before it can be measured (the viewer is carried to the middle of them). */
		abstract List<Vec3> needs();

		/** Measures its place and lays its camera's way. */
		abstract void fit();

		/** Its cast and whatever else it puts there. */
		void enter() {
		}

		void tick(int t) {
		}

		/** Its cast and what it put there taken away again (the blocks it changed are put back when the film ends). */
		void leave() {
			for (Actor a : this.cast) {
				this.f.level.removeEntity(a.e.getId(), Entity.RemovalReason.DISCARDED);
				this.f.actors.remove(a);
				this.f.byEntity.remove(a.e);
			}
			for (Entity prop : this.props) {
				this.f.level.removeEntity(prop.getId(), Entity.RemovalReason.DISCARDED);
				this.f.props.remove(prop);
			}
			this.cast.clear();
			this.folk.clear();
			this.props.clear();
			for (Map.Entry<BlockPos, BlockState> was : this.lent.entrySet()) {
				LoreFilmClient.put(this.f, was.getKey(), was.getValue());
			}
			this.lent.clear();
			QUENCHED.removeAll(this.quenched);
			this.quenched.clear();
		}

		/**
		 * The town's own cooking fires under the camera's way (a town sets one out by its bell) are out on this screen for
		 * this scene's time: a campfire's smoke stands tall over it, and a lens that rides through it sees nothing else.
		 * The smoke such a fire already has in the air goes with it ({@link TeaserCity#quenched}). Looked for once, before
		 * the scene's own cast and fires come on, so a fire the scene itself lights is left burning.
		 */
		void clearSmoke() {
			Vec3 o = this.f.origin;
			for (Flight flight : this.flights) {
				for (int t = Math.max(flight.from, this.from); t <= Math.min(flight.to, this.to); t += SMOKE_EVERY) {
					double[] shot = flight.shot(t);
					int ex = Mth.floor(o.x + shot[0]), ey = Mth.floor(o.y + shot[1]), ez = Mth.floor(o.z + shot[2]);
					for (int x = ex - SMOKE_ASIDE; x <= ex + SMOKE_ASIDE; x++) {
						for (int z = ez - SMOKE_ASIDE; z <= ez + SMOKE_ASIDE; z++) {
							for (int y = ey - SMOKE_UNDER; y <= ey; y++) {
								BlockState state = this.city.state(x, y, z);
								if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
									this.lend(x, y, z, state.setValue(CampfireBlock.LIT, false));
									long column = column(x, z);
									this.quenched.add(column);
									QUENCHED.add(column);
								}
							}
						}
					}
				}
			}
		}

		/** A block on this screen for this scene's time only: what stood there is back when the scene goes. */
		void lend(int x, int y, int z, BlockState state) {
			BlockPos pos = new BlockPos(x, y, z);
			this.lent.putIfAbsent(pos, this.f.level.getBlockState(pos));
			LoreFilmClient.put(this.f, pos, state);
		}

		/** Takes back a block it lent before the scene is over. */
		void unlend(BlockPos pos) {
			BlockState was = this.lent.remove(pos);
			if (was != null) {
				LoreFilmClient.put(this.f, pos, was);
			}
		}

		/** One more of its people (null: the game couldn't make them). */
		CityFolk.@Nullable Folk add(CityFolk.@Nullable Folk p) {
			if (p != null) {
				this.folk.add(p);
			}
			return p;
		}

		/** Everyone it has walks a tick. */
		void walk() {
			for (CityFolk.Folk p : this.folk) {
				CityFolk.step(this.city, p);
			}
		}

		void act(CityFolk.@Nullable Folk p, String move) {
			if (p != null) {
				LoreFilmClient.act(this.f, p.a, move);
			}
		}

		void rest(CityFolk.@Nullable Folk p) {
			if (p != null) {
				LoreFilmClient.rest(this.f, p.a);
			}
		}

		/** As many as {@code n} on a game with room for them, half that in low-end mode. */
		static int many(int n) {
			return LoreFilmClient.lowEnd() ? (n + 1) / 2 : n;
		}

		/** A block shown at {@code x, y, z} (its corner there) that is no block of the world: something the film moves. */
		Display.BlockDisplay block(BlockState state, double x, double y, double z) {
			Display.BlockDisplay e = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, this.f.level);
			e.setBlockState(state);
			e.setViewRange(6.0F);
			e.setId(LoreFilmClient.propId());
			e.snapTo(x, y, z, 0.0F, 0.0F);
			this.f.level.addEntity(e);
			this.f.props.add(e);
			this.props.add(e);
			return e;
		}

		/** The blue lion's banner on its staff, stood at {@code feet}, {@code tall} high, its cloth facing {@code yaw}. */
		Display.ItemDisplay standard(Vec3 feet, float yaw, float tall) {
			Display.ItemDisplay e = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, this.f.level);
			float size = tall / TeaserField.BANNER_TALL;
			e.setItemStack(this.city.lion());
			e.setItemTransform(ItemDisplayContext.NONE);
			e.setTransformation(new Transformation(new Vector3f(0.0F, tall * 0.5F, 0.0F), null, new Vector3f(size), null));
			e.setViewRange(6.0F);
			e.setId(LoreFilmClient.propId());
			e.snapTo(feet.x, feet.y, feet.z, yaw, 0.0F);
			this.f.level.addEntity(e);
			this.f.props.add(e);
			this.props.add(e);
			return e;
		}

		/** The hour this game's clocks read while it plays. */
		long hour() {
			return DAY;
		}

		Flight flight(int from, int to) {
			Flight flight = this.city.new Flight(from, to);
			this.flights.add(flight);
			return flight;
		}

		/** The middle of what it needs. */
		Vec3 middle() {
			double x = 0.0, y = 0.0, z = 0.0;
			List<Vec3> needs = this.needs();
			for (Vec3 p : needs) {
				x += p.x / needs.size();
				y += p.y / needs.size();
				z += p.z / needs.size();
			}
			return new Vec3(x, y, z);
		}
	}

	final Film f;
	final BlockPos bell, throne, door, hallMid, cellar;
	/** The gate's inner face on its passage's floor, and the way it faces out ({@link FilmCity#NO_WALL}: no wall rings the city). */
	final BlockPos gate;
	final int gateOut;
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private final List<Scene> scenes = new ArrayList<>();
	/** The hall, read by the first scene set in it. */
	final CityHall hall;
	/** The film's clock as the camera last had it, and the last tick it played. */
	private double now;
	private int last = -1;
	/** Cut short (the film's clock leapt on to its end): nothing more is staged, and the screen is white until it is over. */
	private boolean skipped;

	TeaserCity(Film f, int[] site) {
		QUENCHED.clear();
		this.f = f;
		this.bell = at(site, FilmCity.BELL);
		this.throne = at(site, FilmCity.THRONE);
		this.door = at(site, FilmCity.DOOR);
		this.hallMid = at(site, FilmCity.HALL);
		this.cellar = at(site, FilmCity.CELLAR);
		this.gate = at(site, FilmCity.GATE);
		this.gateOut = site[FilmCity.GATE_OUT];
		this.hall = new CityHall(this);
	}

	private static BlockPos at(int[] site, int i) {
		return new BlockPos(site[i], site[i + 1], site[i + 2]);
	}

	boolean walled() {
		return this.gateOut != FilmCity.NO_WALL;
	}

	/** A castle this far from its town's bell (blocks) is no walk up the street from the square: the film goes up into the morning sky over the square and comes down before the castle. */
	static final double FAR_CASTLE = 64.0;

	boolean farCastle() {
		return Math.hypot(this.door.getX() - this.bell.getX(), this.door.getZ() - this.bell.getZ()) > FAR_CASTLE;
	}

	private @Nullable Place porch;
	/** The castle's door is looked for this far in from the place before the castle that the realm keeps, this far to either side of it, and this far under and over it. */
	static final int DOOR_IN = 40, DOOR_ASIDE = 12, DOOR_UNDER = 4, DOOR_OVER = 14;

	/**
	 * The keep's door, facing in (read from the land, so only once the door's land is here). The realm keeps only a
	 * place to stand before its castle, so the way in is looked for from there on toward the hall: the first doorway or
	 * gateway in a wall (a floor, walls either side, a lintel, and a way on under a roof), the widest and nearest of
	 * them. A door, a gate or bars shut in it are opened on this screen. Where none is found it is that place before
	 * the castle, facing the hall.
	 */
	Place porch() {
		if (this.porch != null) {
			return this.porch;
		}
		double dx = this.door.getX() + 0.5, dz = this.door.getZ() + 0.5;
		Direction inward = Direction.getApproximateNearest(this.hallMid.getX() - this.door.getX(), 0, this.hallMid.getZ() - this.door.getZ());
		if (inward.getAxis() == Direction.Axis.Y) {
			inward = Direction.getApproximateNearest(this.door.getX() - this.bell.getX(), 0, this.door.getZ() - this.bell.getZ());
		}
		int ix = inward.getStepX(), iz = inward.getStepZ(), base = cell(this.footingNear(dx, dz, this.door.getY()));
		double best = Double.MAX_VALUE;
		int[] found = null;
		for (int f = 0; f <= DOOR_IN; f++) {
			for (int aside = -DOOR_ASIDE; aside <= DOOR_ASIDE; aside++) {
				for (int y = base - DOOR_UNDER; y <= base + DOOR_OVER; y++) {
					if (!this.doorway(this.door.getX() + ix * f - iz * aside, y, this.door.getZ() + iz * f + ix * aside, ix, iz)) {
						continue;
					}
					// (as wide as it is: the cells of the same doorway to either hand)
					int left = 0, right = 0;
					while (left < 4 && this.doorway(this.door.getX() + ix * f - iz * (aside - left - 1), y, this.door.getZ() + iz * f + ix * (aside - left - 1), ix, iz)) {
						left++;
					}
					while (right < 4 && this.doorway(this.door.getX() + ix * f - iz * (aside + right + 1), y, this.door.getZ() + iz * f + ix * (aside + right + 1), ix, iz)) {
						right++;
					}
					double score = f + 0.7 * Math.abs(aside) + 0.5 * Math.abs(y - base) - 4.0 * Math.min(3, left + right) + 0.6 * Math.abs(left - right);
					if (score < best) {
						best = score;
						found = new int[] {f, aside, y};
					}
				}
			}
		}
		if (found == null) {
			JaymosKingdoms.LOGGER.info("lore film teaser_city: no doorway found in the castle's front, the place before it stands in");
			return this.porch = new Place(dx, this.footingNear(dx, dz, this.door.getY()), dz, ix, iz);
		}
		int x = this.door.getX() + ix * found[0] - iz * found[1], y = found[2], z = this.door.getZ() + iz * found[0] + ix * found[1];
		JaymosKingdoms.LOGGER.info("lore film teaser_city: the castle's door at {} {} {}, {} in from the place before it", x, y, z, found[0]);
		// whatever is shut in it stands open on this screen
		for (int f = -1; f <= 4; f++) {
			for (int aside = -3; aside <= 3; aside++) {
				for (int up = 0; up < 5; up++) {
					int px = x + ix * f - iz * aside, pz = z + iz * f + ix * aside;
					if (shuts(this.state(px, y + up, pz))) {
						this.put(px, y + up, pz, Blocks.AIR.defaultBlockState());
					}
				}
			}
		}
		return this.porch = new Place(x + 0.5, y, z + 0.5, ix, iz);
	}

	/** A door, a gate or bars: what a way in is shut with, and the film opens on its screen. */
	static boolean shuts(BlockState state) {
		return state.getBlock() instanceof IronBarsBlock || state.is(BlockTags.DOORS) || state.is(BlockTags.FENCE_GATES);
	}

	private boolean through(int x, int y, int z) {
		return this.top(x, y, z) <= 0.0 || shuts(this.state(x, y, z));
	}

	/** Whether the cell {@code x, y, z} is the outer face of a doorway that leads on the way {@code ix, iz}: see {@link #porch}. */
	private boolean doorway(int x, int y, int z, int ix, int iz) {
		if (!this.through(x, y, z) || !this.through(x, y + 1, z) || this.through(x, y - 1, z)) {
			return false;
		}
		// a lintel over it, and none over the step before it (the outermost of an arch's cells, not one deep in it)
		boolean lintel = false, before = false;
		for (int up = 2; up <= 7; up++) {
			lintel |= !this.through(x, y + up, z);
			before |= !this.through(x - ix, y + up, z - iz);
		}
		if (!lintel || before && this.through(x - ix, y, z - iz) && this.through(x - ix, y + 1, z - iz)) {
			return false;
		}
		// a wall to either hand
		for (int side = -1; side <= 1; side += 2) {
			boolean wall = false;
			for (int k = 1; k <= 4; k++) {
				wall |= !this.through(x - iz * k * side, y + 1, z + ix * k * side);
			}
			if (!wall) {
				return false;
			}
		}
		// and a way on, on a floor (level, or a step up or down), under a roof
		for (int step = -1; step <= 1; step++) {
			if (this.through(x + ix, y + step, z + iz) && this.through(x + ix, y + step + 1, z + iz) && !this.through(x + ix, y + step - 1, z + iz)
				&& this.through(x + ix * 2, y + step, z + iz * 2) && this.through(x + ix * 2, y + step + 1, z + iz * 2) && this.roofed(x + ix, y + step, z + iz, 8)) {
				return true;
			}
		}
		return false;
	}

	static Vec3 middle(BlockPos pos) {
		return new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
	}

	/** The square by its bell, facing the keep's door: heights from where someone stands by the bell. */
	Place square() {
		double bx = this.bell.getX() + 0.5, bz = this.bell.getZ() + 0.5, by = this.footingNear(bx, bz, this.bell.getY());
		double wx = this.door.getX() + 0.5 - bx, wz = this.door.getZ() + 0.5 - bz, way = Math.max(1.0E-3, Math.hypot(wx, wz));
		return new Place(bx, by, bz, wx / way, wz / way);
	}

	// ---- reading the town ---------------------------------------------------------------------------------------------------

	/** How far up into the block {@code x, y, z} what stands in it reaches: 0 for air and for whatever is walked through, 1 for a whole block. */
	double top(int x, int y, int z) {
		BlockState state = this.f.level.getBlockState(this.pos.set(x, y, z));
		if (state.isAir()) {
			return 0.0;
		}
		VoxelShape shape = state.getCollisionShape(this.f.level, this.pos);
		return shape.isEmpty() ? 0.0 : shape.max(Direction.Axis.Y);
	}

	BlockState state(int x, int y, int z) {
		return this.f.level.getBlockState(this.pos.set(x, y, z));
	}

	private boolean wet(int x, int y, int z) {
		return !this.f.level.getFluidState(this.pos.set(x, y, z)).isEmpty();
	}

	/**
	 * Where a walker's feet are in the column {@code x, z}: the nearest place to the height {@code from}, no more than
	 * {@code reach} blocks over or under it, with something to stand on, room for their head and no water. NaN where
	 * there is none.
	 */
	double footing(int x, int z, int from, int reach) {
		for (int i = 0; i <= reach * 2; i++) {
			int y = from + ((i & 1) == 0 ? -(i / 2) : (i + 1) / 2);
			double own = this.top(x, y, z);
			if (own > STEP || this.wet(x, y, z)) {
				continue;
			}
			double under = own > 0.0 ? 1.0 : this.top(x, y - 1, z);
			if (under < STEP || this.top(x, y + 1, z) > 0.0) {
				continue;
			}
			return own > 0.0 ? y + own : y - 1 + under;
		}
		return Double.NaN;
	}

	double footing(double x, double z, double from, int reach) {
		return this.footing(Mth.floor(x), Mth.floor(z), cell(from), reach);
	}

	/** The block a walker whose feet are at {@code feet} stands in. */
	static int cell(double feet) {
		return Mth.floor(feet + 0.45);
	}

	/** The land's height in the column {@code x, z}, under any tree: the top of the highest thing there that isn't a tree's. */
	double land(double x, double z) {
		int ix = Mth.floor(x), iz = Mth.floor(z), y = this.f.level.getHeight(Heightmap.Types.WORLD_SURFACE, ix, iz);
		for (int i = 0; i < 48 && y > this.f.level.getMinY(); i++) {
			BlockState state = this.f.level.getBlockState(this.pos.set(ix, --y, iz));
			if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) {
				continue;
			}
			VoxelShape shape = state.getCollisionShape(this.f.level, this.pos);
			if (!shape.isEmpty()) {
				return y + shape.max(Direction.Axis.Y);
			}
			if (!state.getFluidState().isEmpty()) {
				return y + 1.0;
			}
		}
		return this.f.origin.y;
	}

	/** Whether anything is overhead of a walker standing in the block {@code x, y, z}, within {@code high} blocks. */
	boolean roofed(int x, int y, int z, int high) {
		for (int i = 2; i <= high; i++) {
			if (this.top(x, y + i, z) > 0.0) {
				return true;
			}
		}
		return false;
	}

	/** A walker's feet in the column at {@code x, z} near the height {@code y}; beside it if that column is taken (a bell, a post); the land's height if there is nowhere to stand. */
	double footingNear(double x, double z, double y) {
		double feet = this.footing(x, z, y, 6);
		if (Double.isNaN(feet)) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				feet = this.footing(x + d.getStepX(), z + d.getStepZ(), y, 6);
				if (!Double.isNaN(feet)) {
					return feet;
				}
			}
			return this.land(x, z);
		}
		return feet;
	}

	/** Somewhere to stand by {@code about}: in its column, or in the nearest column round it (no more than {@code far} blocks off) with standing room no more than {@code reach} over or under the height {@code y}. Null where there is none. */
	@Nullable Vec3 standing(Vec3 about, double y, int reach, int far) {
		for (int ring = 0; ring <= far; ring++) {
			Vec3 best = null;
			double least = Double.MAX_VALUE;
			for (int dx = -ring; dx <= ring; dx++) {
				for (int dz = -ring; dz <= ring; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
						continue;
					}
					double x = Mth.floor(about.x) + dx + 0.5, z = Mth.floor(about.z) + dz + 0.5, feet = this.footing(x, z, y, reach);
					if (!Double.isNaN(feet) && Math.abs(feet - y) < least) {
						least = Math.abs(feet - y);
						best = new Vec3(x, feet, z);
					}
				}
			}
			if (best != null) {
				return best;
			}
		}
		return null;
	}

	/** A point {@code f} ahead and {@code s} to the right of {@code place}, {@code up} over the land there or over the place's own height, whichever is higher. */
	Vec3 over(Place place, double f, double s, double up) {
		Vec3 p = place.at(f, s, 0.0);
		return new Vec3(p.x, Math.max(place.y, this.land(p.x, p.z)) + up, p.z);
	}

	/** A point of a walk: {@code d} on from {@code place}, {@code s} aside, {@code up} over where a walker's feet are there. */
	Vec3 along(Place place, double d, double s, double up) {
		Vec3 p = place.at(d, s, 0.0);
		double feet = this.footing(p.x, p.z, place.y, 8);
		return new Vec3(p.x, (Double.isNaN(feet) ? this.land(p.x, p.z) : feet) + up, p.z);
	}

	/** How far someone can walk from {@code x, z} (their feet at {@code feet}) the way {@code ax, az} with a clear block either side, up or down no more than a step at a time (at most {@code most}). */
	double run(double x, double z, double feet, double ax, double az, double most) {
		double y = feet;
		for (double d = 1.0; d <= most; d += 1.0) {
			double here = Double.NaN;
			for (int side = -1; side <= 1; side++) {
				double px = x + ax * d - az * side, pz = z + az * d + ax * side, there = this.footing(px, pz, y, 1);
				if (Double.isNaN(there) || Math.abs(there - y) > 1.05) {
					return d - 1.0;
				}
				here = side == 0 ? there : here;
			}
			y = here;
		}
		return most;
	}

	/** Whether the camera fits at {@code x, y, z}: nothing solid within {@link #BODY} of it. */
	private boolean fits(double x, double y, double z) {
		for (int ix = Mth.floor(x - BODY); ix <= Mth.floor(x + BODY); ix++) {
			for (int iz = Mth.floor(z - BODY); iz <= Mth.floor(z + BODY); iz++) {
				for (int iy = Mth.floor(y - BODY); iy <= Mth.floor(y + BODY); iy++) {
					if (this.top(ix, iy, iz) > 0.0) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** How far the camera must go up from {@code x, y, z} to be clear of what stands there (0 where it fits as it is, and where nothing within 28 blocks over it is clear). */
	private double clearance(double x, double y, double z) {
		if (this.fits(x, y, z)) {
			return 0.0;
		}
		for (double up = 0.5; up <= 28.0; up += 0.5) {
			if (this.fits(x, y + up, z)) {
				return up + OVER;
			}
		}
		return 0.0;
	}

	/**
	 * Lifts a camera's path over the town: wherever the eye (as framed, or as far in toward what it looks at as a wide
	 * game takes it) would be inside something before its tick {@code until}, it goes over it, the rise begun early and
	 * ended late, and what it looks at rises a part of the way with it.
	 */
	private void lift(double[][] path, int until) {
		Vec3 o = this.f.origin;
		int n = path.length;
		double[] up = new double[n], wide = new double[n];
		for (int t = 0; t < Math.min(n, until); t++) {
			double[] p = path[t];
			double dx = p[3] - p[0], dy = p[4] - p[1], dz = p[5] - p[2], far = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double in = far < 1.0E-6 ? 0.0 : Math.min(p[7], far * 0.6);
			for (int i = 0; i <= 2; i++) {
				double k = far < 1.0E-6 ? 0.0 : in * i / 2.0 / far;
				up[t] = Math.max(up[t], this.clearance(o.x + p[0] + dx * k, o.y + p[1] + dy * k, o.z + p[2] + dz * k));
			}
		}
		for (int t = 0; t < n; t++) {
			for (int i = -LIFT_AHEAD; i <= LIFT_AHEAD; i++) {
				wide[t] = Math.max(wide[t], up[Mth.clamp(t + i, 0, n - 1)]);
			}
		}
		double sigma = LIFT_AHEAD / 2.5;
		for (int t = 0; t < n; t++) {
			double sum = 0.0, weights = 0.0;
			for (int i = -LIFT_AHEAD; i <= LIFT_AHEAD; i++) {
				double w = Math.exp(-0.5 * (i / sigma) * (i / sigma));
				sum += wide[Mth.clamp(t + i, 0, n - 1)] * w;
				weights += w;
			}
			double by = Math.max(up[t], sum / weights);
			path[t][1] += by;
			path[t][4] += by * 0.6;
		}
	}

	// ---- the way in ---------------------------------------------------------------------------------------------------------

	/** The way out of each side of a wall ({@link FilmCity#site}'s count: east, south, west, north). */
	static final int[] DX = {1, 0, -1, 0}, DZ = {0, 1, 0, -1};
	/** A gatehouse, out from its inner face: its portcullis hangs this far out, and its passage is this long. */
	static final int PORTCULLIS = 8, PASSAGE = 10;
	private @Nullable Place wayIn;

	/**
	 * The way into the city: under the gate's portcullis, on its passage's floor, facing in. Where no wall rings it, the
	 * road's place at the town's edge on the line that runs on past the bell to the keep (read from the land, so only once
	 * the bell's land is here).
	 */
	Place wayIn() {
		if (this.wayIn != null) {
			return this.wayIn;
		}
		if (this.walled()) {
			int k = Mth.clamp(this.gateOut, 0, 3);
			return this.wayIn = new Place(this.gate.getX() + DX[k] * PORTCULLIS + 0.5, this.gate.getY() + 1.0, this.gate.getZ() + DZ[k] * PORTCULLIS + 0.5, -DX[k], -DZ[k]);
		}
		Place q = this.square();
		int out = 16;
		for (int streak = 0; out < 72 && streak < 10; out++) {
			double here = this.land(q.x - q.fx * out, q.z - q.fz * out), next = this.land(q.x - q.fx * (out + 1), q.z - q.fz * (out + 1));
			streak = Math.abs(next - here) <= 1.01 ? streak + 1 : 0;
		}
		double ex = q.x - q.fx * (out - 6), ez = q.z - q.fz * (out - 6);
		return this.wayIn = new Place(ex, this.land(ex, ez), ez, q.fx, q.fz);
	}

	/** Roughly where the way in is, from the site's numbers alone. */
	Vec3 wayInAbout() {
		if (this.walled()) {
			return this.wayIn().at(0.0, 0.0, 0.0);
		}
		Vec3 b = middle(this.bell), d = middle(this.door);
		double far = Math.max(1.0E-3, Math.hypot(d.x - b.x, d.z - b.z));
		return new Vec3(b.x - (d.x - b.x) / far * 40.0, b.y, b.z - (d.z - b.z) / far * 40.0);
	}

	private @Nullable ItemStack lion;

	/** The realm's banner as the film has it: the blue lion's, gold on blue with a gold border. */
	ItemStack lion() {
		if (this.lion == null) {
			ItemStack banner = new ItemStack(Items.BANNER.pick(DyeColor.BLUE));
			Registry<BannerPattern> patterns = this.f.level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
			BannerPatternLayers.Builder layers = new BannerPatternLayers.Builder();
			patterns.get(ResourceKey.create(Registries.BANNER_PATTERN, Identifier.fromNamespaceAndPath(JaymosKingdoms.MOD_ID, "lion"))).ifPresent(pattern -> layers.add(pattern, DyeColor.YELLOW));
			patterns.get(BannerPatterns.BORDER).ifPresent(pattern -> layers.add(pattern, DyeColor.YELLOW));
			banner.set(DataComponents.BANNER_PATTERNS, layers.build());
			this.lion = banner;
		}
		return this.lion.copy();
	}

	/** A block changed on this screen only (put back when the film ends). */
	void put(int x, int y, int z, BlockState state) {
		LoreFilmClient.put(this.f, new BlockPos(x, y, z), state);
	}

	// ---- staging ------------------------------------------------------------------------------------------------------------

	/** The scenes are made (none measured yet: the land of most of them isn't here). */
	void stage() {
		this.scenes.add(new CityDawn.Outside(this));
		this.scenes.add(new CityDawn.Market(this));
		if (this.farCastle()) {
			this.scenes.add(new CityDawn.Approach(this));
		}
		this.scenes.add(new CityDawn.Court(this));
		this.scenes.add(new CityFest(this));
		this.scenes.add(new CitySeasons(this));
		this.scenes.add(new CityCrown.Alone(this));
		this.scenes.add(new CityCrown.Vault(this));
		this.scenes.add(new CityRoost(this));
	}

	private Scene sceneAt(double t) {
		Scene found = this.scenes.get(0);
		for (Scene scene : this.scenes) {
			if (t >= scene.from) {
				found = scene;
			}
		}
		return found;
	}

	private boolean has(double x, double z) {
		return this.f.level.getChunkSource().hasChunk(Mth.floor(x) >> 4, Mth.floor(z) >> 4);
	}

	/** How far from where its player stands this game is sent land (blocks, less a chunk). */
	private double sent() {
		return Math.max(2, Minecraft.getInstance().options.getEffectiveRenderDistance() - 1) * 16.0;
	}

	/** Whether the land a scene is measured from is on this game (as much of it as a game can have at once round the scene's middle). */
	private boolean here(Scene scene) {
		Vec3 middle = scene.middle();
		double sent = this.sent();
		for (Vec3 p : scene.needs()) {
			if (Math.hypot(p.x - middle.x, p.z - middle.z) < sent && !this.has(p.x, p.z)) {
				return false;
			}
		}
		return true;
	}

	private void fit(Scene scene) {
		long began = System.nanoTime();
		scene.fit();
		scene.fitted = true;
		JaymosKingdoms.LOGGER.info("lore film teaser_city: {} fitted at tick {} in {} ms", scene.getClass().getSimpleName(), this.f.tick, (System.nanoTime() - began) / 1_000_000L);
	}

	// ---- carried about the capital ---------------------------------------------------------------------------------------

	/**
	 * The film asks for its viewer to be stood where its camera is, and, from {@link #CARRY_LEAD} ticks before a cut, more
	 * and more of the way toward the place it cuts to (as far as leaves the camera's own land on this game): so the next
	 * place is on its way before the cut. It asks every {@link #CARRY_EVERY} ticks if that has moved {@link #CARRY_STEP}
	 * blocks, and at least every {@link #CARRY_ALIVE} milliseconds, which also tells the server the film still plays
	 * ({@code LoreFilms.Stand}).
	 */
	static final int CARRY_EVERY = 10, CARRY_LEAD = 80, CARRY_STEP = 12;
	/** It asks at least this often by the wall's clock (milliseconds), however slowly this game's own ticks come: the server sends a viewer it hasn't heard from home. */
	static final long CARRY_ALIVE = 3000L;
	/** At a cut the film's clock stands under the cut's veil for land that is late, this long at the most (ticks). */
	static final int HOLD_MOST = 200;
	/** The land a shot shows round its camera (blocks): the viewer is never stood so far off that this is dropped. */
	static final double SHOWN = 56.0;
	private @Nullable BlockPos asked;
	private int clock, waited;
	private long askedAt;

	/** Where the viewer should be stood at the film's tick {@code t}. */
	private Vec3 wanted(int t) {
		Scene scene = this.sceneAt(t);
		Flight flight = this.flightAt(scene, t);
		if (flight == null) {
			// (waiting to be measured: at the middle of it)
			return scene.middle();
		}
		double[] shot = flight.shot(t - BEHIND);
		Vec3 here = new Vec3(this.f.origin.x + shot[0], this.f.origin.y + shot[1], this.f.origin.z + shot[2]);
		int i = this.scenes.indexOf(scene);
		if (i + 1 < this.scenes.size() && t + CARRY_LEAD >= this.scenes.get(i + 1).from) {
			Scene next = this.scenes.get(i + 1);
			Vec3 there = next.middle();
			double far = Math.hypot(there.x - here.x, there.z - here.z), reach = Math.min(far, Math.max(0.0, this.sent() - SHOWN));
			double k = far < 1.0E-3 ? 0.0 : reach / far * Mth.clamp((t + CARRY_LEAD - next.from) / (CARRY_LEAD - 20.0), 0.0, 1.0);
			return new Vec3(here.x + (there.x - here.x) * k, here.y, here.z + (there.z - here.z) * k);
		}
		return here;
	}

	private void carry(int t) {
		this.clock++;
		Minecraft minecraft = Minecraft.getInstance();
		long clock = Util.getMillis();
		boolean due = clock - this.askedAt >= CARRY_ALIVE;
		if (this.clock % CARRY_EVERY != 1 && !due || minecraft.player == null || this.skipped) {
			return;
		}
		Vec3 want = this.wanted(t), me = minecraft.player.position();
		double x = want.x, z = want.z, far = Math.hypot(x - me.x, z - me.z);
		// no further than this game has land for: the nearest to there it has, a chunk in from the edge
		double reach = far;
		while (reach > 0.0 && !this.has(me.x + (x - me.x) / far * reach, me.z + (z - me.z) / far * reach)) {
			reach -= 8.0;
		}
		if (reach < far) {
			reach = Math.max(0.0, reach - 16.0);
			x = me.x + (x - me.x) / far * reach;
			z = me.z + (z - me.z) / far * reach;
		}
		BlockPos at = new BlockPos(Mth.floor(x), this.f.level.getHeight(Heightmap.Types.WORLD_SURFACE, Mth.floor(x), Mth.floor(z)), Mth.floor(z));
		if (this.asked == null || due || Math.hypot(at.getX() - this.asked.getX(), at.getZ() - this.asked.getZ()) >= CARRY_STEP) {
			this.asked = at;
			this.askedAt = clock;
			ClientPlayNetworking.send(new LoreFilms.Stand(at, false));
		}
	}

	/** Before its first tick, and under the veil of every cut, the film measures the place it is about to show, and waits for its land if that is late. */
	@Override
	public boolean waits(int t) {
		this.carry(t);
		if (this.skipped || t > this.last + 1 && this.last >= 0) {
			return false;
		}
		for (Scene scene : this.scenes) {
			if (scene.from != t || scene.fitted) {
				continue;
			}
			if (this.here(scene) || ++this.waited > HOLD_MOST) {
				this.fit(scene);
				break;
			}
			return true;
		}
		this.waited = 0;
		return false;
	}

	// ---- the film, tick by tick -------------------------------------------------------------------------------------------

	@Override
	public void tick(int t) {
		if (t > this.last + 1 && this.last >= 0) {
			this.skipped = true;
		}
		this.last = t;
		for (Scene scene : this.scenes) {
			if ((t >= scene.to || this.skipped) && scene.entered && !scene.left) {
				scene.leave();
				scene.left = true;
			}
		}
		if (this.skipped) {
			return;
		}
		for (Scene scene : this.scenes) {
			if (t < scene.from || t >= scene.to) {
				continue;
			}
			if (!scene.fitted) {
				this.fit(scene);
			}
			if (!scene.entered) {
				scene.clearSmoke();
				scene.enter();
				scene.entered = true;
			}
			scene.tick(t);
		}
	}

	/** The film is over, or cut short: its viewer goes back to where they stood. */
	@Override
	public void end() {
		QUENCHED.clear();
		if (Minecraft.getInstance().getConnection() != null) {
			ClientPlayNetworking.send(new LoreFilms.Stand(BlockPos.ZERO, true));
		}
		if (this.yearShown) {
			// today's colours again, everywhere this screen can see
			year(-1);
			this.yearShown = false;
			Vec3 eye = this.f.eye != null ? this.f.eye : middle(this.bell);
			this.redraw(eye.x, eye.z, Minecraft.getInstance().options.getEffectiveRenderDistance(), this.f.level.getMinY(), this.f.level.getMaxY());
		}
	}

	/** Whether this film has the year's colours in its own hands just now ({@link #year}). */
	boolean yearShown;
	private static @Nullable Method showYear;
	private static boolean yearSought;

	/**
	 * Shows a part of the game's year on this screen (season * 3 + part, 0 early spring to 11 late winter), or today's
	 * again at -1: Kitchen's seasonal colours of leaf and grass, reached as Kingdoms reaches the rest of Kitchen, by name.
	 * What is already drawn keeps its colours until {@link #redraw} has it drawn again. Without Kitchen nothing happens.
	 */
	static void year(int part) {
		if (!yearSought) {
			yearSought = true;
			try {
				showYear = Class.forName("com.jaymoskitchen.client.season.SeasonTints").getMethod("show", int.class);
			} catch (ReflectiveOperationException | LinkageError none) {
				showYear = null;
			}
		}
		if (showYear != null) {
			try {
				showYear.invoke(null, part);
			} catch (ReflectiveOperationException failed) {
				showYear = null;
			}
		}
	}

	/** Has every chunk within {@code chunks} of {@code x, z}, between the heights {@code low} and {@code high}, drawn again (what is on screen stays until each is ready). */
	void redraw(double x, double z, int chunks, int low, int high) {
		int cx = Mth.floor(x) >> 4, cz = Mth.floor(z) >> 4;
		for (int dx = -chunks; dx <= chunks; dx++) {
			for (int dz = -chunks; dz <= chunks; dz++) {
				for (int y = Math.max(low, this.f.level.getMinY()) >> 4; y <= Math.min(high, this.f.level.getMaxY()) >> 4; y++) {
					Minecraft.getInstance().levelExtractor.setSectionDirty(cx + dx, y, cz + dz);
				}
			}
		}
	}

	@Override
	public long hour() {
		return this.sceneAt(this.now).hour();
	}

	@Override
	public boolean keeps(Identifier id) {
		return false;
	}

	@Override
	public boolean alone() {
		return true;
	}

	// ---- the camera -----------------------------------------------------------------------------------------------------------

	private @Nullable Flight flightAt(Scene scene, double at) {
		Flight found = null;
		for (Flight flight : scene.flights) {
			if (flight.cam != null && (found == null || at >= flight.from)) {
				found = flight;
			}
		}
		return found;
	}

	@Override
	public double[] view(Minecraft minecraft, float t) {
		double at = this.f.tick + (this.f.held ? 0.0 : minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true)) - BEHIND;
		this.now = at;
		Scene scene = this.sceneAt(at);
		Flight flight = this.flightAt(scene, at);
		if (flight == null) {
			// (under its veil, waiting to be measured)
			Vec3 middle = scene.middle();
			return new double[] {middle.x, middle.y + 30.0, middle.z, 0.0, 90.0};
		}
		double[] shot = flight.shot(at), eye = FilmCamera.eye(shot, minecraft.options.fov().get());
		Vec3 o = this.f.origin, pos = new Vec3(o.x + eye[0], o.y + eye[1], o.z + eye[2]);
		this.f.eye = pos;
		Vec3 dir = new Vec3(o.x + shot[3] - pos.x, o.y + shot[4] - pos.y, o.z + shot[5] - pos.z);
		dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z)), pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	// ---- the screen -----------------------------------------------------------------------------------------------------------

	/** How much of a cut's veil there is at {@code at}: whole from {@link #BEHIND} ticks ahead of the cut until it, none {@code falls} ticks before that or {@code lifts} ticks past it. */
	private static float veil(float at, float cut, float falls, float lifts) {
		float whole = cut - (float)BEHIND;
		return Mth.clamp(at < whole ? 1.0F - (whole - at) / Math.max(falls, 0.01F) : at <= cut ? 1.0F : 1.0F - (at - cut) / Math.max(lifts, 0.01F), 0.0F, 1.0F);
	}

	/** The veils the cuts hide under: each scene's coming down over the one before it, and lifting off its own first frames; and the white the film ends in. */
	@Override
	public void screen(GuiGraphicsExtractor graphics, float t, int width, int height, int bar) {
		if (this.skipped) {
			graphics.fill(0, 0, width, height, ARGB.color(255, WHITE));
			return;
		}
		float at = this.f.tick + (this.f.held ? 0.0F : Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true)) - (float)BEHIND;
		for (Scene scene : this.scenes) {
			float out = at <= scene.from ? veil(at, scene.from, scene.falls, 1.0F) : 0.0F, in = at > scene.from ? veil(at, scene.from, 1.0F, scene.lifts) : 0.0F;
			if (out > 0.004F) {
				graphics.fill(0, 0, width, height, ARGB.color(Math.round(out * 255.0F), scene.veilOut));
			}
			if (in > 0.004F) {
				graphics.fill(0, 0, width, height, ARGB.color(Math.round(in * 255.0F), scene.veilIn));
			}
		}
		float last = veil(at, END, 5.0F, 1.0F);
		if (last > 0.004F) {
			graphics.fill(0, 0, width, height, ARGB.color(Math.round(last * 255.0F), WHITE));
		}
	}
}
