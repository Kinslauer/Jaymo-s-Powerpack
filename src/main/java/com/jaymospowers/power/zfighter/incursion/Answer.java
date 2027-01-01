package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.core.gifted.GiftedAI;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farwatch.FarwatchMeetings;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.solmere.SolmereCampaign;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the empowered do about a falling world by themselves (Andy's pick: "they answer it without being asked").
 * <ul>
 * <li><b>They go up.</b> As it closes in (sooner if the Patrol was written to, {@link SkyWatch#call}), a Patrol pod comes down for one of the gifted folk near you every so often, those who
 * fight with ki first, {@link #MOST_UP} at most and never more than half of those about. They say their piece, get in and go.</li>
 * <li><b>They're seen up there.</b> Whoever is out in deep space near it finds their pods off its face, firing on it.</li>
 * <li><b>The rest hold the ground.</b> When a party lands ({@link Raids}) the gifted near turn on it, and now and then a
 * patrolman comes down after them.</li>
 * <li><b>With nobody else to stop it</b> they win about one time in four ({@link #chance}): better the more went up, the more was
 * done to it by you, and with the Solmeri behind you.</li>
 * <li><b>Not all come back.</b> Afterwards the pods bring them home. Some are brought home dead.</li>
 * </ul>
 */
public final class Answer {
	// ---- tuning ----
	/** One goes up this often (ticks), of those this near a player (blocks), and this many at most. */
	private static final int GOES_EVERY = 1200, MOST_UP = 4;
	private static final double WITHIN = 80.0;
	/** Whether they win it: with none up, more for each who went, for the Solmeri, and for all a player did; never more than this. */
	static final float LEAST = 0.15F, EACH_UP = 0.06F, SOLMERI = 0.2F, DONE = 0.5F, MOST = 0.9F;
	/** Whether one of them doesn't come back: if they had help, if they had none, and if they lost. */
	private static final float FALLS_HELPED = 0.1F, FALLS_ALONE = 0.3F, FALLS_LOST = 0.5F;
	/** Their pods in deep space: seen from this far off its face, this far off it themselves, and how often they fire (ticks). */
	private static final double SEEN = 420.0, OFF = 26.0;
	private static final int FIRES_EVERY = 40, LEAST_PODS = 2;
	/** What one of their shots pushes ({@link Blows#PUSH}). */
	private static final float SHOT = 1.0F;
	/** The gifted this near a landing party turn on it, and how often a patrolman comes after one. */
	private static final double TURN_OUT = 64.0;
	private static final float PATROL = 0.5F;
	/** They come home once a player is this near it (blocks). */
	private static final double HOME_NEAR = 96.0;
	private static final int LINES = 6, WORD_COLOR = 0xFFFFFFFF;

	/** On their pods in deep space. */
	private static final String POD = "jaymospowers_incursion_defender";

	/** One who went up: who, all of them, where from, what became of them, and which one they went up to (the world it's falling on). */
	record Up(UUID id, CompoundTag body, ResourceKey<Level> level, BlockPos home, boolean fell, int world) {
		static final Codec<Up> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Up::id),
			CompoundTag.CODEC.fieldOf("body").forGetter(Up::body),
			Level.RESOURCE_KEY_CODEC.fieldOf("level").forGetter(Up::level),
			BlockPos.CODEC.fieldOf("home").forGetter(Up::home),
			Codec.BOOL.optionalFieldOf("fell", false).forGetter(Up::fell),
			// (an older save's went up to the only one there was)
			Codec.INT.optionalFieldOf("world", Incursion.NONE).forGetter(Up::world)).apply(i, Up::new));

		/** Whether it's the one falling on {@code world} they went up to. */
		boolean at(int world) {
			return this.world == world || this.world == Incursion.NONE;
		}
	}

	/** Everyone who's up there, or not yet brought home. */
	public static final AttachmentType<List<Up>> UP = AttachmentRegistry.create(JaymosPowers.id("incursion_gone_up"), b -> b.persistent(Up.CODEC.listOf()));

	/** Being fetched, or brought home, just now. */
	private static final Set<UUID> BUSY = new HashSet<>();
	/** Their pods in deep space, by the world the one they're at is falling on. */
	private static final Map<Integer, List<PodEntity>> PODS = new HashMap<>();
	private static final List<Entity> STALE = new ArrayList<>();

	private Answer() {
	}

	static void init() {
		SkyWatch.init();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// a pod left over from before a restart, or a body whose owner is up there (the world was saved in between)
			if (entity instanceof PodEntity && entity.entityTags().contains(POD) && PODS.values().stream().noneMatch(pods -> pods.contains(entity))
				|| entity instanceof PathfinderMob && !BUSY.contains(entity.getUUID()) && up(level.getServer()).stream().anyMatch(u -> u.id().equals(entity.getUUID()))) {
				STALE.add(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BUSY.clear();
			PODS.clear();
			STALE.clear();
		});
	}

	static List<Up> up(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(UP, List.of());
	}

	/** How many went up to the one falling on {@code world}. */
	private static int up(MinecraftServer server, int world) {
		return (int) up(server).stream().filter(u -> u.at(world)).count();
	}

	private static void set(MinecraftServer server, List<Up> up) {
		server.overworld().setAttached(UP, List.copyOf(up));
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server) {
		List.copyOf(STALE).forEach(Entity::discard);
		STALE.clear();
		int now = server.getTickCount();
		if (now % 20 != 0) {
			return;
		}
		PODS.entrySet().removeIf(pods -> {
			boolean over = !Incursion.state(server, pods.getKey()).on();
			if (over) {
				pods.getValue().forEach(Entity::discard);
			}
			return over;
		});
		if (now % 40 == 0) {
			home(server);
		}
		if (now % 100 == 0) {
			SkyWatch.answer(server);
		}
		for (Incursion.State state : Incursion.all(server)) {
			if (now % GOES_EVERY == 0 && SkyWatch.coming(server, state)) {
				goesUp(server, state.target());
			}
			if (state.closing()) {
				pods(server, state);
			}
		}
	}

	// ---------------------------------------------------------------- going up

	/** A pod comes for the next of them, up to the one falling on {@code world}. */
	private static void goesUp(MinecraftServer server, int world) {
		if (up(server).size() + BUSY.size() >= MOST_UP) {
			return;
		}
		ServerLevel level = server.overworld();
		List<PathfinderMob> about = GiftedAI.loaded(level).stream().filter(mob -> mob.isAlive() && level.getNearestPlayer(mob, WITHIN) != null).toList();
		List<PathfinderMob> may = about.stream().filter(mob -> !BUSY.contains(mob.getUUID()) && mayGo(mob)).toList();
		if (may.isEmpty() || (up(server).size() + BUSY.size()) * 2 >= about.size() + up(server).size()) {
			return;
		}
		PathfinderMob goes = may.stream().filter(mob -> "zfighter".equals(plain(Gifted.power(mob)))).findAny().orElse(may.get(level.getRandom().nextInt(may.size())));
		if (lift(goes, () -> mayGo(goes) && Incursion.state(server, world).on(), () -> take(server, level, goes, world))) {
			ZFighterKingdoms.say(goes, Component.translatable("talk.jaymospowers.incursion.going." + level.getRandom().nextInt(LINES)), WORD_COLOR, 24.0);
		}
	}

	/**
	 * A Patrol pod comes down for {@code goes} and takes them up: {@code taken} is called as it lifts off, if they're still
	 * there and {@code still} holds. False if there's nowhere near for it to land, or one's coming for them already.
	 */
	public static boolean lift(PathfinderMob goes, BooleanSupplier still, Runnable taken) {
		if (!(goes.level() instanceof ServerLevel level) || BUSY.contains(goes.getUUID())) {
			return false;
		}
		BlockPos ground = null;
		for (int i = 0; i < 12 && ground == null; i++) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = 4.0 + level.getRandom().nextDouble() * 6.0;
			ground = ZFighterSpace.surface(level, Mth.floor(goes.getX() + Math.cos(a) * r), Mth.floor(goes.getZ() + Math.sin(a) * r));
			if (ground != null && (!level.canSeeSky(ground) || Math.abs(ground.getY() - goes.getY()) > 6.0)) {
				ground = null;
			}
		}
		if (ground == null) {
			return false;
		}
		UUID id = goes.getUUID();
		BUSY.add(id);
		ZFighterPatrol.dropPod(level, ground, pod -> {
			BUSY.remove(id);
			// (they may have died, been carried off or gone home while it came down)
			if (goes.isAlive() && !goes.isRemoved() && goes.level() == level && goes.distanceTo(pod) < 24.0 && still.getAsBoolean()) {
				taken.run();
			}
			ZFighterPatrol.liftOff(level, pod);
		});
		return true;
	}

	private static @Nullable String plain(@Nullable String power) {
		return power == null ? null : power.substring(power.indexOf(':') + 1);
	}

	/** Whether {@code mob} is free to: a grown soul of the towns who isn't a ruler, anyone's companion, held or in a tale. */
	public static boolean mayGo(PathfinderMob mob) {
		return !mob.isBaby() && !mob.isPassenger() && !mob.isVehicle() && !mob.isSleeping() && !ZFighterPatrol.patrol(mob)
			&& KingdomsCompat.call("StarMuster", "mayGo", new Class<?>[] {PathfinderMob.class}, false, mob) instanceof Boolean may && may;
	}

	private static void take(MinecraftServer server, ServerLevel level, PathfinderMob mob, int world) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (!mob.saveAsPassenger(out)) {
			return;
		}
		List<Up> up = new ArrayList<>(up(server));
		up.add(new Up(mob.getUUID(), out.buildResult(), level.dimension(), mob.blockPosition(), false, world));
		set(server, up);
		mob.discard();
	}

	// ---------------------------------------------------------------- up there

	private static void pods(MinecraftServer server, Incursion.State state) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		Vec3 centre = Incursion.centre(state), target = SpaceFlight.centre(state.target());
		if (space == null || centre == null || target == null) {
			return;
		}
		List<PodEntity> pods = PODS.computeIfAbsent(state.target(), w -> new ArrayList<>());
		pods.removeIf(Entity::isRemoved);
		boolean seen = false;
		for (ServerPlayer player : space.players()) {
			seen |= player.position().distanceTo(centre) < state.radius() + SEEN;
		}
		if (!seen) {
			pods.forEach(Entity::discard);
			pods.clear();
			return;
		}
		int many = Math.max(LEAST_PODS, up(server, state.target()));
		// between it and the world behind them, side by side
		Vec3 way = target.subtract(centre).normalize(), side = way.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		for (int i = 0; i < many; i++) {
			double turn = (i - (many - 1) / 2.0) * 0.35;
			Vec3 at = centre.add(way.scale(Math.cos(turn)).add(side.scale(Math.sin(turn))).scale(state.radius() + OFF));
			if (!space.isLoaded(BlockPos.containing(at))) {
				continue;
			}
			if (i >= pods.size()) {
				PodEntity pod = ZFighterPatrol.guardPod(space, at);
				pod.addTag(POD);
				pods.add(pod);
			}
			PodEntity pod = pods.get(i);
			pod.setPos(at);
			pod.setYRot((float)Math.toDegrees(Math.atan2(way.x, -way.z)));
			if (server.getTickCount() % FIRES_EVERY == 0) {
				Vec3 face = centre.add(at.subtract(centre).normalize().scale(state.radius())), step = face.subtract(at);
				for (int n = 1; n <= 24; n++) {
					Vec3 p = at.add(step.scale(n / 24.0)).add(0.0, 0.8 * (1.0 - n / 24.0), 0.0);
					space.sendParticles(ParticleTypes.END_ROD, true, false, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.0);
				}
				space.sendParticles(ParticleTypes.EXPLOSION, true, false, face.x, face.y, face.z, 2, 1.0, 1.0, 1.0, 0.0);
				Blows.push(server, state.target(), null, SHOT);
				if (!Incursion.state(server, state.target()).on()) {
					return;
				}
			}
		}
	}

	// ---------------------------------------------------------------- how it goes without you

	/** Whether they stop it, with nothing else between it and the world under it. */
	static boolean holds(MinecraftServer server, Incursion.State state) {
		UUID throne = SolmereCampaign.holder(server);
		boolean solmeri = throne != null || state.target() == ZFighterSpace.SOLMERE;
		return server.overworld().getRandom().nextFloat() < Math.min(MOST, chance(up(server, state.target()), solmeri, Math.max(state.pushed(), state.cracked())) + FarwatchMeetings.chance(server, state.target()));
	}

	static float chance(int up, boolean solmeri, float done) {
		return Math.min(MOST, LEAST + EACH_UP * up + (solmeri ? SOLMERI : 0.0F) + DONE * done);
	}

	/** The one that was falling on {@code world} is over, lost or won, {@code helped} by a player or not: who of them comes back. */
	static void over(MinecraftServer server, int world, boolean lost, boolean helped, boolean whole) {
		FarwatchMeetings.over(server, world, lost, helped, whole);
		RandomSource random = server.overworld().getRandom();
		float falls = lost ? FALLS_LOST : helped ? FALLS_HELPED : FALLS_ALONE;
		set(server, up(server).stream().map(u -> u.at(world) ? new Up(u.id(), u.body(), u.level(), u.home(), u.fell() || random.nextFloat() < falls, world) : u).toList());
	}

	/** Brings home whoever's home somebody is near, once what they went up to is over. */
	private static void home(MinecraftServer server) {
		for (Up up : up(server)) {
			ServerLevel level = server.getLevel(up.level());
			boolean still = up.world() == Incursion.NONE ? Incursion.falling(server) : Incursion.state(server, up.world()).on();
			if (still || level == null || BUSY.contains(up.id()) || !level.isLoaded(up.home())
				|| level.getNearestPlayer(up.home().getX(), up.home().getY(), up.home().getZ(), HOME_NEAR, false) == null) {
				continue;
			}
			RandomSource random = level.getRandom();
			BlockPos ground = ZFighterSpace.surface(level, up.home().getX() + random.nextInt(17) - 8, up.home().getZ() + random.nextInt(17) - 8);
			if (ground == null) {
				continue;
			}
			BUSY.add(up.id());
			ZFighterPatrol.dropPod(level, ground, pod -> {
				Vec3 beside = ZFighterPatrol.beside(level, pod, 0, 1);
				Entity body = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), up.body()), level, EntitySpawnReason.LOAD, e -> {
					e.snapTo(beside.x, beside.y, beside.z, e.getYRot(), e.getXRot());
					return e;
				});
				List<Up> left = new ArrayList<>(up(server));
				left.removeIf(u -> u.id().equals(up.id()));
				set(server, left);
				if (body instanceof LivingEntity living && level.tryAddFreshEntityWithPassengers(body)) {
					if (up.fell()) {
						// brought home, to be found and buried like anyone
						living.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
					} else {
						ZFighterKingdoms.say(living, Component.translatable("talk.jaymospowers.incursion.back." + random.nextInt(LINES)), WORD_COLOR, 24.0);
					}
				}
				BUSY.remove(up.id());
				ZFighterPatrol.liftOff(level, pod);
			});
			return;
		}
	}

	// ---------------------------------------------------------------- the ground

	/** A party of {@code raiders} is down at {@code at}: those of the gifted who stayed turn on them. */
	static void turnOut(ServerLevel level, Vec3 at, List<Mob> raiders) {
		if (raiders.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		for (PathfinderMob mob : GiftedAI.loaded(level)) {
			if (!mob.isBaby() && mob.isAlive() && !mob.isSleeping() && mob.position().distanceTo(at) < TURN_OUT && !mob.entityTags().contains(Landing.TAG)) {
				Mob raider = raiders.get(random.nextInt(raiders.size()));
				mob.setTarget(raider);
				mob.setLastHurtByMob(raider);
			}
		}
		if (random.nextFloat() < PATROL) {
			ZFighterPatrol.answer(level, BlockPos.containing(at), raiders.getFirst().getUUID());
		}
	}
}
