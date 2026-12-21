package com.jaymoskingdoms.geese;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.OutOfView;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The geese's year (Andy's migration picks, 2026-12-21, every row his first pick): in the lands with seasons they gather
 * in autumn and leave south in Vs before winter, winter in the hot lands, and come back in Vs in early spring. Everything
 * runs near players only, in the overworld, by Kitchen's calendar (a season is 21 days, early, mid and late 7 each); with
 * no seasons nothing here runs. No chat text: you see it and hear it.
 * <ul>
 * <li><b>Mid autumn, the gathering</b> (days 7 to 13 of autumn): flocks of 7 to 15 fly in from out of everyone's sight and
 * come down on a lake, a river or a field near a player in a land with seasons, until about {@link #GATHER_MOST} are
 * about. On the ground they're ordinary geese, calling to each other.</li>
 * <li><b>Late autumn, leaving</b> (the last 7 days of autumn): now and then the geese on the ground near a player lift
 * together and fly off south in a V, and Vs come over from the north, high, on their way through: a flock or two a day
 * near you, at most {@link #MOST_FLOCKS} near anyone. They honk as they go, so you hear them before you see them. Once a
 * goose of a flock is out of everyone's sight and far off it's gone. The summer birds near you (Nature's
 * {@code nature/summer_birds} that are birds to Kitchen: ducks, hummingbirds, toucans) go then too: one that flies flies
 * off south, one that can't walks off, and each is gone once out of sight, instead of being taken away unseen on load.</li>
 * <li><b>The V</b>: a leader and two trailing arms behind it ({@link #BACK} back and {@link #SIDE} out per place),
 * gently rising and falling; every {@link #SWAP_TICKS} or so the leader drops to the back of an arm and the next takes
 * the point. A goose brought down drops out, the rest call out and close up behind.</li>
 * <li><b>Winter, in the hot lands</b>: flocks of geese (and ducks, where Naturalist is there) winter on the rivers and
 * lakes of the lands that are always summer (savanna, jungle, desert oases): near a player there, small groups come in
 * on the water out of sight. In early spring they lift and fly off north; any left there later has gone north (let go
 * on load).</li>
 * <li><b>Early spring, back</b> (the first 7 days of spring): Vs come up from the south out of sight and come down on
 * lakes and fields near players in the lands with seasons (in place of the small spring duck flock).</li>
 * </ul>
 * Cost: a plan near each player every {@link #PLAN_EVERY} ticks (a box search of the geese near them), and while a flock
 * flies a few vector sums a goose a tick, with a sight check now and then for those flying off.
 */
public final class Migration {
	/** Kitchen's calendar: days in a season and in each of its parts; autumn starts on day 42, winter on 63. */
	static final int SEASON = 21, PART = 7, AUTUMN = 42, WINTER = 63;
	/** How often (ticks) each player's land is looked at. */
	static final int PLAN_EVERY = 400;
	/** Odds a look brings: a gathering flock in mid autumn, a lift of the geese about or a V passing over in late autumn, a V back in early spring, a wintering group in the hot lands. */
	static final float GATHER_ODDS = 0.05F, LIFT_ODDS = 0.04F, PASS_ODDS = 0.025F, RETURN_ODDS = 0.03F, WINTER_ODDS = 0.03F;
	/** Each summer bird near a player in late autumn: the odds a look sends it off. */
	static final float DEPART_ODDS = 0.05F;
	/** A flock's size, and the most geese a gathering brings near a player; the most flocks near anyone. */
	static final int FLOCK_LEAST = 7, FLOCK_MOST = 15, GATHER_MOST = 15, MOST_FLOCKS = 3, WINTER_MOST = 10;
	/** How far round a player (blocks) the geese and summer birds are looked for, and flocks counted. */
	static final double NEAR = 96.0, BIRDS_NEAR = 48.0;
	/** Where a V comes in from: this far from the player (to this much further), this high over the land (to this much higher). */
	static final double COME_FAR = 64.0, COME_SPREAD = 24.0;
	static final int COME_RISE = 28, COME_RISE_SPREAD = 12;
	/** A V's cruising height over the land, and how far round a straight south (or north) it may head (radians). */
	static final double CRUISE_HIGH = 30.0, HEADING_SPREAD = Math.toRadians(25.0);
	/** The V: a place's distance back and out from the one ahead of it (blocks), and how far ahead of its place a goose aims. */
	static final double BACK = 1.6, SIDE = 1.5, AIM = 3.0;
	/** How long the leader leads (ticks, and up to this much more). */
	static final int SWAP_TICKS = 600, SWAP_SPREAD = 300;
	/** An arriving V comes down once its leader is this near its spot (blocks), spread this far round it. */
	static final double DOWN_NEAR = 24.0, DOWN_SPREAD = 4.0;
	/** A goose flying off (or a summer bird leaving) is let go once this far from everyone and out of sight, or this far whatever. */
	static final double GONE_UNSEEN = 80.0, GONE_ANYWAY = 128.0;
	/** The longest a flock flies (ticks) before what's left of it is let go out of sight, or comes down where it is. */
	static final int LONGEST = 20 * 60 * 4;

	/** Summer birds that are birds to Kitchen (not its insects). */
	static final TagKey<EntityType<?>> SUMMER_BIRDS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("nature/summer_birds"));
	static final TagKey<EntityType<?>> KITCHEN_BIRDS = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("jaymoskitchen", "birds"));
	private static final Identifier DUCK = Identifier.fromNamespaceAndPath("naturalist", "duck");

	enum Mode {
		/** Flying off for good: south in autumn, north from the hot lands in spring. */
		LEAVING,
		/** Coming down near a player. */
		ARRIVING
	}

	static final class Flock {
		final ServerLevel level;
		final List<WildGoose> birds;
		final Mode mode;
		Vec3 heading;
		final @Nullable Vec3 down;
		double cruise;
		int age, swapAt;

		Flock(ServerLevel level, List<WildGoose> birds, Mode mode, Vec3 heading, @Nullable Vec3 down, double cruise) {
			this.level = level;
			this.birds = birds;
			this.mode = mode;
			this.heading = heading;
			this.down = down;
			this.cruise = cruise;
			this.swapAt = SWAP_TICKS + level.getRandom().nextInt(SWAP_SPREAD);
		}
	}

	private static final List<Flock> FLOCKS = new ArrayList<>();
	/** Summer birds on their way: where each makes for. */
	private static final Map<Mob, Vec3> DEPARTING = new WeakHashMap<>();

	private Migration() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Migration::tick);
	}

	/** Kitchen's day of the year (0 to 83), or -1 with no seasons. */
	static int day(ServerLevel level) {
		int d = KitchenCompat.dayOfYear(level);
		return d < 0 ? -1 : Math.floorMod(d, SEASON * 4);
	}

	static boolean midAutumn(int day) {
		return day >= AUTUMN + PART && day < AUTUMN + 2 * PART;
	}

	static boolean lateAutumn(int day) {
		return day >= AUTUMN + 2 * PART && day < WINTER;
	}

	static boolean winter(int day) {
		return day >= WINTER;
	}

	static boolean earlySpring(int day) {
		return day >= 0 && day < PART;
	}

	/** A land with seasons at {@code pos}. */
	static boolean seasonal(ServerLevel level, BlockPos pos) {
		return KitchenCompat.temperate(level.getBiome(pos).value().getBaseTemperature());
	}

	/** A land that's always summer at {@code pos} (warmer than the lands with seasons). */
	static boolean hot(ServerLevel level, BlockPos pos) {
		float t = level.getBiome(pos).value().getBaseTemperature();
		return t > 0.9F && !KitchenCompat.temperate(t);
	}

	/** A wild goose loaded in a hot land out of winter and early spring has gone north. */
	static boolean goneNorth(ServerLevel level, BlockPos pos) {
		int d = day(level);
		return d >= 0 && !winter(d) && !earlySpring(d) && hot(level, pos);
	}

	// ---- the step ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		int t = server.getTickCount();
		if (!FLOCKS.isEmpty()) {
			fly(t);
		}
		if (!DEPARTING.isEmpty()) {
			depart(level, t);
		}
		if (t % PLAN_EVERY != 0) {
			return;
		}
		int d = day(level);
		if (d < 0) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.isAlive()) {
				continue;
			}
			try {
				plan(level, p, d);
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.debug("migration failed near {}", p.getName().getString(), e);
			}
		}
	}

	private static void plan(ServerLevel level, ServerPlayer p, int d) {
		RandomSource random = level.getRandom();
		BlockPos at = p.blockPosition();
		boolean seasonal = seasonal(level, at);
		if (flocksNear(p) >= MOST_FLOCKS) {
			return;
		}
		if (seasonal && midAutumn(d) && random.nextFloat() < GATHER_ODDS && geeseNear(level, p) < GATHER_MOST) {
			arrive(level, p, south(random).scale(-1.0));
		} else if (seasonal && lateAutumn(d)) {
			if (random.nextFloat() < LIFT_ODDS) {
				lift(level, p, south(random));
			} else if (random.nextFloat() < PASS_ODDS) {
				pass(level, p, south(random));
			}
			summerBirds(level, p, random);
		} else if (seasonal && earlySpring(d) && random.nextFloat() < RETURN_ODDS) {
			arrive(level, p, south(random));
		} else if (hot(level, at) && winter(d) && random.nextFloat() < WINTER_ODDS && geeseNear(level, p) < WINTER_MOST) {
			wintering(level, p, random);
		} else if (hot(level, at) && earlySpring(d) && random.nextFloat() < LIFT_ODDS) {
			lift(level, p, south(random).scale(-1.0));
		}
	}

	/** South, give or take {@link #HEADING_SPREAD} (the game's south is +z). */
	static Vec3 south(RandomSource random) {
		double a = (random.nextDouble() * 2.0 - 1.0) * HEADING_SPREAD;
		return new Vec3(Math.sin(a), 0.0, Math.cos(a));
	}

	private static int flocksNear(ServerPlayer p) {
		int n = 0;
		for (Flock f : FLOCKS) {
			if (f.level == p.level() && !f.birds.isEmpty() && f.birds.get(0).distanceToSqr(p) < NEAR * NEAR * 2.0) {
				n++;
			}
		}
		return n;
	}

	private static int geeseNear(ServerLevel level, ServerPlayer p) {
		return level.getEntitiesOfClass(WildGoose.class, p.getBoundingBox().inflate(NEAR), WildGoose::isAlive).size();
	}

	private static boolean free(Mob m) {
		return m.isAlive() && !m.isPersistenceRequired() && !m.hasCustomName() && !m.isLeashed() && !m.isPassenger() && !m.isVehicle()
			&& !(m instanceof TamableAnimal t && t.isTame()) && !m.isNoAi();
	}

	// ---- flocks coming in -------------------------------------------------------------------------------------------

	/** A V comes in from out of sight, from {@code from} of {@code p} (a direction), and comes down near them. */
	private static void arrive(ServerLevel level, ServerPlayer p, Vec3 from) {
		Vec3 down = landing(level, p);
		if (down == null) {
			return;
		}
		Vec3 start = comeFrom(level, p.position(), from);
		if (start == null) {
			return;
		}
		List<WildGoose> birds = spawnV(level, start, down.subtract(start).multiply(1.0, 0.0, 1.0).normalize(), false);
		if (!birds.isEmpty()) {
			FLOCKS.add(new Flock(level, birds, Mode.ARRIVING, down.subtract(start).multiply(1.0, 0.0, 1.0).normalize(), down, start.y));
		}
	}

	/** A V comes over from out of sight on its way {@code heading}, passing near {@code p}, and flies on out of sight. */
	private static void pass(ServerLevel level, ServerPlayer p, Vec3 heading) {
		Vec3 start = comeFrom(level, p.position(), heading.scale(-1.0));
		if (start == null) {
			return;
		}
		// (headed past the player, a little to one side, and on)
		Vec3 by = p.position().add(new Vec3(-heading.z, 0.0, heading.x).scale((level.getRandom().nextDouble() - 0.5) * 40.0));
		Vec3 way = by.subtract(start).multiply(1.0, 0.0, 1.0).normalize();
		List<WildGoose> birds = spawnV(level, start, way, true);
		if (!birds.isEmpty()) {
			FLOCKS.add(new Flock(level, birds, Mode.LEAVING, way, null, start.y));
		}
	}

	/** The geese on the ground near {@code p} lift together and fly off {@code heading}. */
	private static void lift(ServerLevel level, ServerPlayer p, Vec3 heading) {
		List<WildGoose> about = level.getEntitiesOfClass(WildGoose.class, p.getBoundingBox().inflate(BIRDS_NEAR), g -> free(g) && !g.flying() && !g.leaving());
		if (about.isEmpty()) {
			return;
		}
		WildGoose first = about.get(level.getRandom().nextInt(about.size()));
		List<WildGoose> birds = new ArrayList<>();
		for (WildGoose g : level.getEntitiesOfClass(WildGoose.class, first.getBoundingBox().inflate(16.0), g -> free(g) && !g.flying() && !g.leaving())) {
			if (birds.size() < FLOCK_MOST) {
				birds.add(g);
			}
		}
		for (WildGoose g : birds) {
			g.leave();
			g.flyTo(g.position().add(heading.scale(4.0)).add(0.0, 6.0, 0.0), 1.0);
			g.honk(2.0F);
		}
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(first.getX()), Mth.floor(first.getZ()));
		FLOCKS.add(new Flock(level, birds, Mode.LEAVING, heading, null, ground + CRUISE_HIGH));
	}

	/** Winter in the hot lands: a small group of geese (and ducks, where there are any) on the water near {@code p}, out of sight. */
	private static void wintering(ServerLevel level, ServerPlayer p, RandomSource random) {
		Vec3 at = null;
		for (int i = 0; i < 6 && at == null; i++) {
			Vec3 spot = OutOfView.ground(level, p.position(), 32.0, 32.0, 8);
			if (spot != null && level.getFluidState(BlockPos.containing(spot).below()).is(net.minecraft.tags.FluidTags.WATER)) {
				at = spot;
			}
		}
		if (at == null) {
			return;
		}
		EntityType<?> duck = BuiltInRegistries.ENTITY_TYPE.getOptional(DUCK).orElse(null);
		int n = 6 + random.nextInt(7);
		for (int i = 0; i < n; i++) {
			int x = Mth.floor(at.x + random.nextGaussian() * 3.0), z = Mth.floor(at.z + random.nextGaussian() * 3.0);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			Vec3 spot = new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
			if (!OutOfView.unseen(level, spot)) {
				continue;
			}
			Entity bird = (duck != null && random.nextInt(3) == 0 ? duck : Geese.WILD_GOOSE).create(level, EntitySpawnReason.EVENT);
			if (bird != null) {
				bird.snapTo(spot.x, spot.y, spot.z, random.nextFloat() * 360.0F, 0.0F);
				level.addFreshEntity(bird);
			}
		}
	}

	/** Where a V comes in from: out of everyone's sight, {@code from} of {@code centre}, high over the land, in ticking land. */
	private static @Nullable Vec3 comeFrom(ServerLevel level, Vec3 centre, Vec3 from) {
		RandomSource random = level.getRandom();
		double base = Math.atan2(from.z, from.x);
		for (int far = 0; far < 3; far++) {
			for (int i = 0; i < 10; i++) {
				double a = base + (random.nextDouble() * 2.0 - 1.0) * Math.toRadians(40.0);
				double d = COME_FAR - far * 16.0 + random.nextDouble() * COME_SPREAD;
				int x = Mth.floor(centre.x + Math.cos(a) * d), z = Mth.floor(centre.z + Math.sin(a) * d);
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
				if (!level.isPositionEntityTicking(new BlockPos(x, ground, z))) {
					continue;
				}
				Vec3 at = new Vec3(x + 0.5, Math.min(ground + COME_RISE + random.nextInt(COME_RISE_SPREAD), level.getMaxY() - 4.0), z + 0.5);
				if (OutOfView.unseen(level, at)) {
					return at;
				}
			}
		}
		return null;
	}

	/** Water, or else open grassy ground, 20 to 48 blocks from {@code p}, open to the sky: where a V comes down; null if none. */
	private static @Nullable Vec3 landing(ServerLevel level, ServerPlayer p) {
		RandomSource random = level.getRandom();
		Vec3 grass = null;
		for (int i = 0; i < 24; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = 20.0 + random.nextDouble() * 28.0;
			int x = Mth.floor(p.getX() + Math.cos(a) * d), z = Mth.floor(p.getZ() + Math.sin(a) * d);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos below = new BlockPos(x, y - 1, z);
			if (!level.canSeeSky(below.above()) || !seasonal(level, below)) {
				continue;
			}
			if (level.getFluidState(below).is(net.minecraft.tags.FluidTags.WATER)) {
				return new Vec3(x + 0.5, y, z + 0.5);
			}
			if (grass == null && level.getBlockState(below).is(BlockTags.DIRT)) {
				grass = new Vec3(x + 0.5, y, z + 0.5);
			}
		}
		return grass;
	}

	/** 7 to 15 new geese in a V at {@code start}, headed {@code heading}, flying from the first tick. */
	private static List<WildGoose> spawnV(ServerLevel level, Vec3 start, Vec3 heading, boolean leaving) {
		RandomSource random = level.getRandom();
		int n = FLOCK_LEAST + random.nextInt(FLOCK_MOST - FLOCK_LEAST + 1);
		List<WildGoose> birds = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			Vec3 at = slot(start, heading, i, 0);
			WildGoose g = Geese.WILD_GOOSE.create(level, EntitySpawnReason.EVENT);
			if (g == null) {
				break;
			}
			g.snapTo(at.x, at.y, at.z, (float) (Mth.atan2(heading.z, heading.x) * Mth.RAD_TO_DEG) - 90.0F, 0.0F);
			if (leaving) {
				g.leave();
			}
			if (!level.addFreshEntity(g)) {
				continue;
			}
			g.flyTo(at.add(heading.scale(8.0)), 1.0);
			g.setDeltaMovement(heading.scale(0.3));
			birds.add(g);
		}
		return birds;
	}

	/** The {@code i}th place of a V led from {@code lead} headed {@code heading}: back and out along one arm or the other, rising and falling a little. */
	static Vec3 slot(Vec3 lead, Vec3 heading, int i, int age) {
		if (i == 0) {
			return lead;
		}
		int rank = (i + 1) / 2;
		double side = (i % 2 == 1 ? -1.0 : 1.0) * rank * SIDE;
		Vec3 out = new Vec3(-heading.z, 0.0, heading.x);
		return lead.subtract(heading.scale(rank * BACK)).add(out.scale(side)).add(0.0, Math.sin(age * 0.05 + i) * 0.35, 0.0);
	}

	// ---- flying -----------------------------------------------------------------------------------------------------

	private static void fly(int t) {
		Iterator<Flock> it = FLOCKS.iterator();
		while (it.hasNext()) {
			Flock f = it.next();
			f.age++;
			// one brought down drops out; the rest call out and close up
			int before = f.birds.size();
			f.birds.removeIf(g -> !g.isAlive() || g.isRemoved() || g.level() != f.level);
			if (f.birds.size() < before) {
				for (WildGoose g : f.birds) {
					if (g.getRandom().nextInt(2) == 0) {
						g.honk(2.0F);
					}
				}
			}
			if (f.birds.isEmpty()) {
				it.remove();
				continue;
			}
			if (f.age >= f.swapAt && f.birds.size() > 2) {
				// the leader drops to the back of an arm
				f.birds.add(f.birds.remove(0));
				f.swapAt = f.age + SWAP_TICKS + f.level.getRandom().nextInt(SWAP_SPREAD);
			}
			WildGoose lead = f.birds.get(0);
			Vec3 leadAt = lead.position();
			if (f.mode == Mode.ARRIVING && f.down != null) {
				Vec3 to = f.down.subtract(leadAt).multiply(1.0, 0.0, 1.0);
				if (to.lengthSqr() > 1.0E-4) {
					f.heading = to.normalize();
				}
				if (to.length() < DOWN_NEAR || f.age > LONGEST) {
					RandomSource random = f.level.getRandom();
					for (WildGoose g : f.birds) {
						Vec3 spot = f.down.add((random.nextDouble() - 0.5) * 2.0 * DOWN_SPREAD, 0.0, (random.nextDouble() - 0.5) * 2.0 * DOWN_SPREAD);
						int x = Mth.floor(spot.x), z = Mth.floor(spot.z);
						if (Loaded.made(f.level, x, z)) {
							spot = new Vec3(spot.x, f.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), spot.z);
						}
						g.settleAt(spot);
					}
					it.remove();
					continue;
				}
			}
			if (f.age % 20 == 0) {
				// keep the cruise over the land below
				int ground = f.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(leadAt.x), Mth.floor(leadAt.z));
				f.cruise = Math.max(f.cruise, ground + CRUISE_HIGH * 0.6);
			}
			lead.flyTo(new Vec3(leadAt.x, f.cruise, leadAt.z).add(f.heading.scale(12.0)), 0.9);
			for (int i = 1; i < f.birds.size(); i++) {
				WildGoose g = f.birds.get(i);
				Vec3 place = slot(new Vec3(leadAt.x, Math.max(leadAt.y, f.cruise - 2.0), leadAt.z), f.heading, i, f.age);
				// (behind its place it hurries, ahead of it it eases)
				double behind = place.subtract(g.position()).dot(f.heading);
				g.flyTo(place.add(f.heading.scale(AIM)), Mth.clamp(1.0 + behind * 0.08, 0.85, 1.3));
			}
			if (f.level.getRandom().nextInt(30) == 0) {
				f.birds.get(f.level.getRandom().nextInt(f.birds.size())).honk(2.0F);
			}
			if (f.mode == Mode.LEAVING && (t + f.birds.size()) % 20 == 0) {
				f.birds.removeIf(g -> {
					if (gone(f.level, g.position(), f.age > LONGEST)) {
						g.discard();
						return true;
					}
					return false;
				});
			}
		}
	}

	/** Far enough off and out of everyone's sight to be let go (or far off whatever, or in land no longer ticking). */
	static boolean gone(ServerLevel level, Vec3 at, boolean late) {
		double nearest = Double.MAX_VALUE;
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator()) {
				nearest = Math.min(nearest, p.position().distanceTo(at));
			}
		}
		if (nearest > GONE_ANYWAY || !level.isPositionEntityTicking(BlockPos.containing(at))) {
			return true;
		}
		return (nearest > GONE_UNSEEN || late) && OutOfView.unseen(level, at);
	}

	// ---- the summer birds -------------------------------------------------------------------------------------------

	/** Late autumn: the summer birds near {@code p} go, now and then one at a time: flyers fly off south, the rest walk off. */
	private static void summerBirds(ServerLevel level, ServerPlayer p, RandomSource random) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(BIRDS_NEAR), Migration::summerBird)) {
			if (DEPARTING.containsKey(m) || !free(m) || random.nextFloat() >= DEPART_ODDS) {
				continue;
			}
			Vec3 way = south(random);
			boolean flies = m.getMoveControl() instanceof FlyingMoveControl || m.getNavigation() instanceof FlyingPathNavigation;
			DEPARTING.put(m, m.position().add(way.scale(160.0)).add(0.0, flies ? 30.0 : 0.0, 0.0));
		}
	}

	private static boolean summerBird(Mob m) {
		var type = m.getType().builtInRegistryHolder();
		return type.is(SUMMER_BIRDS) && type.is(KITCHEN_BIRDS) && !(m instanceof WildGoose);
	}

	private static void depart(ServerLevel level, int t) {
		Iterator<Map.Entry<Mob, Vec3>> it = DEPARTING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Mob, Vec3> e = it.next();
			Mob m = e.getKey();
			if (!m.isAlive() || m.level() != level || !free(m)) {
				it.remove();
				continue;
			}
			Vec3 to = e.getValue();
			boolean flies = m.getMoveControl() instanceof FlyingMoveControl || m.getNavigation() instanceof FlyingPathNavigation;
			if ((t + m.getId()) % 10 == 0) {
				if (flies) {
					m.getNavigation().stop();
					m.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.4);
				} else {
					m.getNavigation().moveTo(to.x, m.getY(), to.z, 1.2);
				}
			}
			if ((t + m.getId()) % 20 == 0 && gone(level, m.position(), false)) {
				it.remove();
				m.discard();
			}
		}
	}
}
