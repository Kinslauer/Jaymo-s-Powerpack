package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.primal.EagleMind;
import com.jaymoskingdoms.primal.PrimalEagles;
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
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hunter and hunted (Andy's nature picks, 2026-11-26; {@link Nature}).
 * <ul>
 * <li><b>Birds over a kill</b>: a body lying out (Jaymo's Kitchen's) draws the carrion birds to circle over it
 * ({@link #CIRCLE_HIGH} up and higher) for as long as it lies there: they wheel round it on the wing, never hanging in one
 * spot or landing beside it. Andy's picks (2026-12-18, "more attracted to body gatherings"): bodies within
 * {@link #GATHER} of each other are one gathering, and it draws from {@link #CIRCLE_DRAW} for one body and
 * {@link #DRAW_PER_BODY} further for each more, up to {@link #DRAW_MOST}; a bird weighs the gatherings in its reach by
 * their size over their distance, so a heap a little further off wins over a lone body near it. Crows come by day in
 * dry weather only.</li>
 * <li><b>Birds come from beyond sight</b> (same picks: "instead of spawning atop bodies"): where too few carrion birds
 * live near a gathering for its size (1 or 2 for one body, one more for each more, up to {@link #ARRIVALS_MOST}), by day
 * the rest come in from out of view, at least {@link #ARRIVE_FAR} off at treetop height, on the wing: a carrion bird
 * that lives in that land if one does (a vulture, an eagle), else a crow. None is ever made at or over a body. A dead
 * carrion bird calls in no more of them, and none come to land that has {@link #LAND_MOST} about already.
 * Hungry hunters within {@link #CIRCLE_SEEN} see the circling and come over.</li>
 * <li><b>Carrion birds scatter</b> (Andy, 2026-12-01: "scatter when near any humanoids or hostile mobs, for pure self
 * preservation"): a person or a monster within {@link #SCATTER_NEAR} that the bird can see puts it to flight, up and away
 * from them, wherever it is. Once clear it goes back to its ring, high enough to be out of reach of anyone at the body.</li>
 * <li><b>The bigger one takes the kill</b>: two hunters at one body, the smaller is driven off and goes hungry.</li>
 * <li><b>Foxes pounce for mice</b> and crickets ({@code nature/fox_prey}), and <b>owls scavenge at dusk</b>: they never
 * kill (Andy, 2026-12-07), only come down to a body lying out from dusk to dawn.</li>
 * <li><b>Small prey freeze, then bolt</b>: a rabbit or a mouse with a hunter (or a player who isn't sneaking) within
 * {@link #FREEZE_SEEN} goes still, and when it comes within {@link #BOLT_NEAR} it breaks away in sharp turns.</li>
 * <li><b>Pens raided at night</b>: on dark nights a hungry wolf, coyote or bear goes for livestock that isn't lit
 * ({@link #PEN_LIGHT}) or watched by a dog ({@link #DOG_WATCH}); a dog near goes for the raider.</li>
 * </ul>
 */
final class HuntWays {
	static final int STEP_EVERY = 20;
	static final double CIRCLE_DRAW = 64.0, CIRCLE_SEEN = 48.0, CIRCLE_HIGH = 12.0, CIRCLE_RADIUS = 6.0;
	/** Bodies this near each other (blocks) are one gathering; each more body draws birds this much further, up to this far. */
	static final double GATHER = 12.0, DRAW_PER_BODY = 32.0, DRAW_MOST = 192.0;
	/** A bird weighs a gathering as its bodies over (its distance + this): a near lone body doesn't beat a heap just past it. */
	static final double WEIGH_EASE = 16.0;
	/** Bodies lying out this near a player (blocks) are found, and carrion birds this near one are steered. */
	static final double BODY_LOOK = 128.0, BIRD_LOOK = 160.0;
	/** Birds come in from at least this far off (to this much further), out of every player's view, this high over the treetops. */
	static final double ARRIVE_FAR = 64.0, ARRIVE_SPREAD = 16.0;
	static final int ARRIVE_RISE_MIN = 4, ARRIVE_RISE_SPREAD = 5;
	/** The most birds a gathering has come in to it, and the tries at a hidden spot for each. */
	static final int ARRIVALS_MOST = 8, ARRIVE_TRIES = 16;
	/** With this many carrion birds within {@link #DRAW_MOST} of a gathering no more come in: the land's own kinds stay once they've come. */
	static final int LAND_MOST = 16;
	/** Out of a player's view: behind them (further round than this from where they look, radians) or behind the land. */
	static final double VIEW_HALF_ANGLE = Math.toRadians(70.0);
	/** How far ahead round the ring (radians) a circling bird is sent each time, so it never reaches its point and hangs there. */
	static final double CIRCLE_LEAD = 1.2;
	/** Birds are steered this often (ticks): a scattering bird reacts within half a second, a circling one turns smoothly. */
	static final int BIRD_EVERY = 10;
	/** A person or a monster this near (blocks) puts a carrion bird to flight; it makes for a spot this far off and this far up. */
	static final double SCATTER_NEAR = 12.0, SCATTER_FAR = 16.0, SCATTER_RISE = 8.0;
	static final long KILL_KEPT = 20L * 60 * 4;
	static final double KILL_NEAR = 5.0;
	static final double FOX_LOOK = 10.0, OWL_LOOK = 16.0, STRIKE_REACH = 1.6;
	static final double FREEZE_SEEN = 10.0, BOLT_NEAR = 4.0, BOLT_PACE = 1.8;
	static final double PEN_LOOK = 32.0, DOG_WATCH = 16.0;
	static final int PEN_LIGHT = 8;

	private static final Identifier CORPSE = Identifier.fromNamespaceAndPath("jaymoskitchen", "corpse");
	private static final TagKey<EntityType<?>> LIVESTOCK = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("herds_together"));

	/** Bodies the birds have found: when. */
	private static final Map<Entity, Long> FOUND = new WeakHashMap<>();
	/** Bodies that have called the birds in ({@link #arrivals}): once each. */
	private static final Map<Entity, Boolean> CALLED = new WeakHashMap<>();
	/** Small prey bolting: which way it's turning. */
	private static final Map<Mob, Integer> ZIG = new WeakHashMap<>();

	private HuntWays() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HuntWays::tick);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % BIRD_EVERY == 0) {
			birds();
		}
		if (t % STEP_EVERY != 0) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.level() instanceof ServerLevel level) {
				kills(level, p);
			}
		}
		for (Mob prey : Nature.of(Nature.SMALL_PREY)) {
			if (prey instanceof PathfinderMob pm && Nature.wild(prey) && prey.level() instanceof ServerLevel level) {
				freeze(level, pm);
			}
		}
		if (t % 40 == 0) {
			for (Mob fox : Nature.of(Nature.FOX_PREY).isEmpty() ? List.<Mob>of() : foxes(server)) {
				if (fox instanceof Fox f && Nature.free(f) && !f.isSleeping() && f.level() instanceof ServerLevel level) {
					LivingEntity mouse = nearest(level, f, Nature.FOX_PREY, FOX_LOOK);
					if (mouse != null) {
						f.setTarget(mouse);
					}
				}
			}
			for (Mob owl : Nature.of(Nature.OWLS)) {
				if (Nature.free(owl) && owl.level() instanceof ServerLevel level && dusk(level)) {
					owl(level, owl);
				}
			}
		}
		if (t % 200 == 0) {
			for (Mob r : Nature.of(Nature.PEN_RAIDERS)) {
				if (Nature.free(r) && !FedPredators.fed(r) && r.level() instanceof ServerLevel level && level.isDarkOutside()) {
					raid(level, r);
				}
			}
		}
	}

	private static List<Mob> foxes(MinecraftServer server) {
		List<Mob> all = new java.util.ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			all.addAll(p.level().getEntitiesOfClass(Fox.class, p.getBoundingBox().inflate(Nature.NEAR)));
		}
		return all;
	}

	private static boolean dusk(ServerLevel level) {
		long day = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return day >= 12000L || day < 500L;
	}

	// ---- bodies: the birds, the hunters, the bigger one ------------------------------------------------------------

	private static @Nullable EntityType<?> corpse() {
		return BuiltInRegistries.ENTITY_TYPE.getOptional(CORPSE).orElse(null);
	}

	/** A body lying out under the open sky, near {@code p}. */
	private static List<? extends Entity> bodies(ServerLevel level, ServerPlayer p, EntityType<?> corpse) {
		return level.getEntities(corpse, p.getBoundingBox().inflate(BODY_LOOK), e -> e.isAlive() && level.canSeeSky(e.blockPosition().above()));
	}

	private static void kills(ServerLevel level, ServerPlayer p) {
		EntityType<?> corpse = corpse();
		if (corpse == null) {
			return;
		}
		long now = level.getGameTime();
		for (Entity body : bodies(level, p, corpse)) {
			Long found = FOUND.get(body);
			if (found == null) {
				FOUND.put(body, now);
				found = now;
			}
			if (!CALLED.containsKey(body) && com.jaymoskingdoms.world.animals.FieldCrows.daylight(level)) {
				// (once a body, the first daylight it lies in: one found at night calls them at dawn)
				CALLED.put(body, Boolean.TRUE);
				arrivals(level, body);
			}
			if (now - found > KILL_KEPT) {
				continue;
			}
			for (Mob h : level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(CIRCLE_SEEN),
				m -> (Nature.is(m, Nature.HERD_HUNTERS) || Nature.is(m, Nature.BEARS)) && Nature.free(m) && !FedPredators.fed(m))) {
				if (h.distanceToSqr(body) > KILL_NEAR * KILL_NEAR) {
					Nature.go(h, body.position(), 1.0);
				}
			}
			bigger(level, body);
		}
	}

	// ---- carrion birds: scattering, and circling a body ------------------------------------------------------------

	/**
	 * Every carrion bird near a player: one with a person or a monster near scatters; else it circles the gathering of
	 * bodies that weighs most with it ({@link #pick}). A crow circles only by day in dry weather.
	 */
	private static void birds() {
		Map<ServerLevel, List<Gathering>> gatherings = new java.util.HashMap<>();
		for (Mob bird : Nature.of(Nature.CARRION_BIRDS, BIRD_LOOK)) {
			if (!(bird.level() instanceof ServerLevel level) || !Nature.free(bird) || ownCourse(bird)) {
				continue;
			}
			LivingEntity threat = threat(level, bird);
			if (threat != null) {
				scatter(bird, threat);
				continue;
			}
			if (bird instanceof com.jaymoskingdoms.world.animals.Crow crow && (crow.tempted() || !com.jaymoskingdoms.world.animals.FieldCrows.daylight(level))) {
				continue;
			}
			Gathering g = pick(bird, gatherings.computeIfAbsent(level, HuntWays::gatherings));
			if (g != null) {
				if (bird instanceof com.jaymoskingdoms.world.animals.Crow crow) {
					crow.drawn();
				}
				circle(bird, g.centre());
			}
		}
	}

	/** Bodies lying together (within {@link #GATHER} of one): how many, and the middle of them. */
	record Gathering(int bodies, Vec3 centre) {
		/** How far it draws carrion birds: {@link #CIRCLE_DRAW} for one body, {@link #DRAW_PER_BODY} more for each more. */
		double reach() {
			return Math.min(DRAW_MOST, CIRCLE_DRAW + DRAW_PER_BODY * (this.bodies - 1));
		}
	}

	/** The bodies found lying out under the open sky in {@code level} ({@link #kills}). */
	private static List<Entity> lyingOut(ServerLevel level) {
		List<Entity> out = new java.util.ArrayList<>();
		for (Entity e : FOUND.keySet()) {
			if (e.isAlive() && e.level() == level && level.canSeeSky(e.blockPosition().above())) {
				out.add(e);
			}
		}
		return out;
	}

	/** The gathering around {@code body}: every body found within {@link #GATHER} of it. */
	private static Gathering around(Entity body, List<Entity> all) {
		int n = 0;
		Vec3 sum = Vec3.ZERO;
		for (Entity e : all) {
			if (e.distanceToSqr(body) <= GATHER * GATHER) {
				n++;
				sum = sum.add(e.position());
			}
		}
		return n == 0 ? new Gathering(1, body.position()) : new Gathering(n, sum.scale(1.0 / n));
	}

	/** One gathering round each body found in {@code level} (a heap counted from each of its bodies; the bird takes the best). */
	private static List<Gathering> gatherings(ServerLevel level) {
		List<Entity> all = lyingOut(level);
		List<Gathering> out = new java.util.ArrayList<>(all.size());
		for (Entity body : all) {
			out.add(around(body, all));
		}
		return out;
	}

	/** The gathering in its reach that weighs most with {@code bird}: its bodies over its distance ({@link #WEIGH_EASE}). Null if none. */
	private static @Nullable Gathering pick(Mob bird, List<Gathering> all) {
		Gathering best = null;
		double weight = 0.0;
		for (Gathering g : all) {
			double d = Math.sqrt(bird.distanceToSqr(g.centre()));
			if (d > g.reach()) {
				continue;
			}
			double w = g.bodies() / (d + WEIGH_EASE);
			if (w > weight) {
				weight = w;
				best = g;
			}
		}
		return best;
	}

	/**
	 * A crow minding its own tree, or flying off for good: the hunt leaves it be (its own goals fly it from strangers). An
	 * eagle likewise while it has its nest, a quarry or an owner to see to.
	 */
	private static boolean ownCourse(Mob bird) {
		EagleMind eagle = PrimalEagles.mind(bird);
		if (eagle != null) {
			return eagle.busy();
		}
		return bird instanceof com.jaymoskingdoms.world.animals.Crow crow && crow.ownCourse();
	}

	/**
	 * The nearest person or monster the bird can see within {@link #SCATTER_NEAR}, or null. People are players (not a
	 * crow's friend, nor one holding out food to it) and the humanoids ({@link Temperaments#humanoid}); someone downed,
	 * lying still, is no threat.
	 */
	private static @Nullable LivingEntity threat(ServerLevel level, Mob bird) {
		LivingEntity threat = null;
		double best = SCATTER_NEAR * SCATTER_NEAR;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, bird.getBoundingBox().inflate(SCATTER_NEAR),
			e -> e != bird && e.isAlive() && !e.isInvisible() && frightens(bird, e))) {
			double d = e.distanceToSqr(bird);
			if (d < best && bird.hasLineOfSight(e)) {
				best = d;
				threat = e;
			}
		}
		return threat;
	}

	private static boolean frightens(Mob bird, LivingEntity e) {
		if (Downed.isDowned(e) || Nature.is(e, Nature.CARRION_BIRDS)) {
			return false;
		}
		if (e instanceof Player p) {
			// (Andy's pick A1: the carrion birds don't scatter from one whose light is at its second stage)
			return !p.isSpectator() && !com.jaymoskingdoms.KarmaMarks.calms(p, 2) && !(bird instanceof com.jaymoskingdoms.world.animals.Crow crow && !crow.shuns(p));
		}
		return e instanceof Enemy || Temperaments.humanoid(e);
	}

	/** Up and away from {@code threat}, beating hard. */
	private static void scatter(Mob bird, LivingEntity threat) {
		Vec3 dir = bird.position().subtract(threat.position()).multiply(1.0, 0.0, 1.0);
		if (dir.lengthSqr() < 1.0E-4) {
			double a = bird.getRandom().nextDouble() * Math.PI * 2.0;
			dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
		}
		Vec3 to = bird.position().add(dir.normalize().scale(SCATTER_FAR)).add(0.0, SCATTER_RISE, 0.0);
		fly(bird, new Vec3(to.x, Math.min(to.y, bird.level().getMaxY() - 2.0), to.z), 1.5);
	}

	/**
	 * Round {@code body} on the wing: each bird keeps its own ring ({@link #CIRCLE_RADIUS} to 2 blocks wider,
	 * {@link #CIRCLE_HIGH} up to 4.5 higher, so the flock doesn't fly as one) and is sent {@link #CIRCLE_LEAD} ahead of where
	 * it is round it, all the same way round.
	 */
	private static void circle(Mob bird, Vec3 over) {
		int id = bird.getId();
		double r = CIRCLE_RADIUS + Math.floorMod(id, 3);
		double h = CIRCLE_HIGH + Math.floorMod(id, 4) * 1.5;
		double a = Math.atan2(bird.getZ() - over.z, bird.getX() - over.x) + CIRCLE_LEAD;
		fly(bird, over.add(Math.cos(a) * r, h, Math.sin(a) * r), 1.1);
	}

	/** By the air's paths, or straight there if it has none (a bird sitting on the ground). */
	private static void fly(Mob bird, Vec3 to, double pace) {
		EagleMind eagle = PrimalEagles.mind(bird);
		if (eagle != null) {
			eagle.send(to);
			return;
		}
		if (!bird.getNavigation().moveTo(to.x, to.y, to.z, pace)) {
			bird.getMoveControl().setWantedPosition(to.x, to.y, to.z, pace);
		}
	}

	/**
	 * {@code body} has just been found lying out: if its gathering has fewer carrion birds about than its size calls for
	 * (1 or 2 for one body, one more for each more, up to {@link #ARRIVALS_MOST}), by day in dry weather the rest fly in from
	 * out of every player's view ({@link #arriveSpot}). Never at or over the body. A carrion bird's own body calls none in
	 * and isn't counted: each bird struck down there would bring the next ones, without end.
	 */
	private static void arrivals(ServerLevel level, Entity body) {
		if (birdsBody(body)) {
			return;
		}
		List<Entity> lying = lyingOut(level);
		lying.removeIf(HuntWays::birdsBody);
		Gathering g = around(body, lying);
		double reach = g.reach();
		int about = 0, land = 0;
		for (Mob bird : Nature.of(Nature.CARRION_BIRDS, BIRD_LOOK)) {
			if (bird.level() != level || !bird.isAlive()) {
				continue;
			}
			double d = bird.distanceToSqr(g.centre());
			if (d <= DRAW_MOST * DRAW_MOST) {
				land++;
			}
			if (!ownCourse(bird) && d <= reach * reach) {
				about++;
			}
		}
		for (int i = coming(g.bodies() + level.getRandom().nextInt(2), about, land); i > 0; i--) {
			Vec3 at = arriveSpot(level, g.centre());
			if (at == null) {
				return;
			}
			Mob bird = arrival(level, BlockPos.containing(at));
			if (bird == null) {
				return;
			}
			bird.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(Math.atan2(g.centre().z - at.z, g.centre().x - at.x)) - 90.0F, 0.0F);
			bird.finalizeSpawn(level, level.getCurrentDifficultyAt(bird.blockPosition()), EntitySpawnReason.EVENT, null);
			// (on the wing from the first tick, headed in: not dropped to flutter down)
			Vec3 in = g.centre().subtract(at).multiply(1.0, 0.0, 1.0).normalize().scale(0.4);
			bird.setDeltaMovement(in.x, 0.05, in.z);
			level.addFreshEntity(bird);
			circle(bird, g.centre());
		}
	}

	/** How many birds fly in to a gathering that calls for {@code want}, with {@code about} in its reach and {@code land} in the land round it. */
	static int coming(int want, int about, int land) {
		return Math.max(0, Math.min(Math.min(ARRIVALS_MOST, want) - about, LAND_MOST - land));
	}

	/** {@code corpse} is a dead carrion bird. */
	static boolean birdsBody(Entity corpse) {
		EntityType<?> was = KitchenCompat.sourceType(corpse);
		return was != null && was.builtInRegistryHolder().is(Nature.CARRION_BIRDS);
	}

	/**
	 * A spot {@link #ARRIVE_FAR} to {@link #ARRIVE_SPREAD} further from {@code from}, a few blocks over the treetops, in
	 * land that's loaded, and that no player near can see: behind them or behind the land. Null if none turned up.
	 */
	private static @Nullable Vec3 arriveSpot(ServerLevel level, Vec3 from) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < ARRIVE_TRIES; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double d = ARRIVE_FAR + random.nextDouble() * ARRIVE_SPREAD;
			int x = Mth.floor(from.x + Math.cos(a) * d), z = Mth.floor(from.z + Math.sin(a) * d);
			if (!com.jaymoskingdoms.Loaded.made(level, x, z)) {
				continue;
			}
			double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + ARRIVE_RISE_MIN + random.nextInt(ARRIVE_RISE_SPREAD);
			Vec3 at = new Vec3(x + 0.5, Math.min(y, level.getMaxY() - 2.0), z + 0.5);
			if (unseen(level, at)) {
				return at;
			}
		}
		return null;
	}

	/** No player within {@link #BIRD_LOOK} could see {@code at}: it's behind them, or the land is in the way. */
	private static boolean unseen(ServerLevel level, Vec3 at) {
		double cos = Math.cos(VIEW_HALF_ANGLE);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || p.position().distanceToSqr(at) > BIRD_LOOK * BIRD_LOOK) {
				continue;
			}
			Vec3 eye = p.getEyePosition();
			Vec3 to = at.subtract(eye);
			if (to.lengthSqr() < 1.0E-4) {
				return false;
			}
			if (p.getLookAngle().dot(to.normalize()) < cos) {
				continue;
			}
			if (level.clip(new ClipContext(eye, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The bird that comes in at {@code at}: a carrion bird that lives in that land if one does (its biome spawns one: a
	 * vulture, an eagle), else a crow. A crow that comes in so isn't a wild one: it goes again once the bodies are gone;
	 * another kind stays in the land it lives in, as its own kind does.
	 */
	private static @Nullable Mob arrival(ServerLevel level, BlockPos at) {
		List<EntityType<?>> native_ = new java.util.ArrayList<>();
		var generator = level.getChunkSource().getGenerator();
		for (net.minecraft.world.entity.MobCategory category : net.minecraft.world.entity.MobCategory.values()) {
			for (var spawn : generator.getMobsAt(level, level.structureManager(), category, at).unwrap()) {
				EntityType<?> type = spawn.value().type();
				if (type.builtInRegistryHolder().is(Nature.CARRION_BIRDS) && !native_.contains(type)) {
					native_.add(type);
				}
			}
		}
		EntityType<?> type = native_.isEmpty() ? com.jaymoskingdoms.world.animals.Crow.TYPE : native_.get(level.getRandom().nextInt(native_.size()));
		if (type == null) {
			return null;
		}
		return type.create(level, EntitySpawnReason.EVENT) instanceof Mob mob ? mob : null;
	}

	/** Two hunters at one body: the smaller is driven off and goes hungry. */
	private static void bigger(ServerLevel level, Entity body) {
		List<Mob> at = level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(KILL_NEAR),
			m -> (Nature.is(m, Nature.HERD_HUNTERS) || Nature.is(m, Nature.BEARS)) && m.isAlive() && Nature.wild(m) && !m.isBaby());
		if (at.size() < 2) {
			return;
		}
		Mob big = at.get(0);
		for (Mob m : at) {
			if (DeathRoll.bulk(m) > DeathRoll.bulk(big)) {
				big = m;
			}
		}
		for (Mob m : at) {
			if (m.getType() != big.getType() && m instanceof PathfinderMob pm) {
				Vec3 to = Nature.away(pm, big.position(), 16);
				if (to != null) {
					Nature.go(pm, to, 1.4);
				}
				FedPredators.starve(m);
			}
		}
		big.getLookControl().setLookAt(body);
	}

	// ---- small prey, foxes and owls ---------------------------------------------------------------------------------

	private static LivingEntity nearest(ServerLevel level, Mob by, TagKey<EntityType<?>> kind, double look) {
		LivingEntity best = null;
		double bestD = look * look;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, by.getBoundingBox().inflate(look), e -> e.isAlive() && Nature.is(e, kind))) {
			double d = e.distanceToSqr(by);
			if (d < bestD && by.hasLineOfSight(e)) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/**
	 * An owl at dusk goes down to the nearest body lying out, never to anything living (Andy, 2026-12-07: "they should
	 * never, only ever scavenge the already dead"): it eats there as Kitchen's scavengers do.
	 */
	private static void owl(ServerLevel level, Mob owl) {
		if (owl.getTarget() != null) {
			owl.setTarget(null);
		}
		Entity body = null;
		double best = OWL_LOOK * OWL_LOOK;
		for (Entity e : FOUND.keySet()) {
			if (e.isAlive() && e.level() == level) {
				double d = e.distanceToSqr(owl);
				if (d < best) {
					best = d;
					body = e;
				}
			}
		}
		if (body != null && owl.distanceTo(body) > STRIKE_REACH) {
			Nature.go(owl, body.position(), 1.3);
		}
	}

	/** A small beast with a hunter near goes still; too near, it breaks away in sharp turns. */
	private static void freeze(ServerLevel level, PathfinderMob prey) {
		Entity threat = null;
		double best = FREEZE_SEEN * FREEZE_SEEN;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, prey.getBoundingBox().inflate(FREEZE_SEEN), e -> e.isAlive() && e != prey)) {
			boolean hunter = e instanceof Player p ? !p.isShiftKeyDown() && !p.isCreative() && !p.isSpectator()
				: e instanceof Mob m && (Nature.is(m, Nature.HERD_HUNTERS) || m instanceof Fox) && Nature.wild(m);
			double d = e.distanceToSqr(prey);
			if (hunter && d < best) {
				best = d;
				threat = e;
			}
		}
		if (threat == null) {
			ZIG.remove(prey);
			return;
		}
		if (best > BOLT_NEAR * BOLT_NEAR && !ZIG.containsKey(prey)) {
			prey.getNavigation().stop();
			prey.setDeltaMovement(0.0, prey.getDeltaMovement().y, 0.0);
			return;
		}
		int side = -ZIG.getOrDefault(prey, 1);
		ZIG.put(prey, side);
		Vec3 off = prey.position().subtract(threat.position()).multiply(1.0, 0.0, 1.0);
		off = off.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
		Vec3 sideways = new Vec3(-off.z, 0.0, off.x).scale(side * 3.0);
		Nature.go(prey, prey.position().add(off.scale(6.0)).add(sideways), BOLT_PACE);
	}

	// ---- pens at night ----------------------------------------------------------------------------------------------

	private static void raid(ServerLevel level, Mob r) {
		Mob best = null;
		double bestD = PEN_LOOK * PEN_LOOK;
		for (Mob stock : level.getEntitiesOfClass(Mob.class, r.getBoundingBox().inflate(PEN_LOOK), m -> m.isAlive() && Nature.is(m, LIVESTOCK))) {
			double d = stock.distanceToSqr(r);
			if (d >= bestD) {
				continue;
			}
			BlockPos at = stock.blockPosition();
			if (level.getBrightness(LightLayer.BLOCK, at) >= PEN_LIGHT) {
				continue;
			}
			bestD = d;
			best = stock;
		}
		if (best == null) {
			return;
		}
		List<Wolf> dogs = level.getEntitiesOfClass(Wolf.class, best.getBoundingBox().inflate(DOG_WATCH), w -> w.isAlive() && w.isTame() && !w.isOrderedToSit());
		if (!dogs.isEmpty()) {
			for (Wolf dog : dogs) {
				if (dog.getTarget() == null) {
					dog.setTarget(r);
					dog.playAmbientSound();
				}
			}
			return;
		}
		r.setTarget(best);
	}
}
