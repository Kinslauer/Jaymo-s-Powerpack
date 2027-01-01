package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterRogue;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Coming down on a falling world (Andy's pick: "fly down onto it and break its heart"). Fly into it in deep space and you're in
 * its air, over a broken city. Its people's soldiers, or its tyrant's army, are in the streets, and its {@link #CHAMPIONS} hold
 * the ground round the square: on a living world three people with powers of their own, who let you come and talk until
 * somebody strikes them ({@link Parley}), on a dead one three tyrants. While one of them
 * lives the {@link HeartBlock heart} over the square is sealed. Once they're down it can be broken, and the world with it, or
 * stilled, which takes {@link #STILL} ticks at its side with everyone left coming for you, and sends the world back whole.
 * <p>
 * It is one dimension, kept for all of them: each incursion comes down on fresh ground of it ({@link #APART} chunks along), a
 * living world on one side and a dead one on the other. Two that fall at once have a stretch of it each, and which of them
 * somebody is on goes by where they stand ({@link #at}). Nobody sleeps there, and when it's over everyone on it is out in the
 * dark again.
 */
public final class Landing {
	// ---- tuning ----
	/** How far one incursion's ground is from the next (chunks). */
	static final int APART = 256;
	/** The height of its streets. */
	static final int FLOOR = 61;
	/** You come into its air this far from its square, this high over the streets (blocks). */
	private static final double IN_FAR = 118.0;
	private static final int IN_HIGH = 74;
	/** How many champions, where they stand (chunks from the square), and how near you come before they show themselves (blocks). */
	static final int CHAMPIONS = 3;
	private static final int[][] STANDS = {{3, 1}, {-2, 3}, {-1, -3}};
	/** On a stripped world the three raider captains hold their camp just north of the square. */
	private static final int[][] CAMP_STANDS = {{0, -1}, {-1, -1}, {1, -1}};
	private static final double SHOWS = 44.0;
	private static final int SPOTTED_LINES = 3;
	/** How long the heart takes to still (ticks), and how near you must stay (blocks). */
	static final int STILL = 600;
	private static final double STILL_NEAR = 6.0;
	/** Soldiers: how often more come (ticks), how many round each of you at most, and from how near and far (blocks). */
	private static final int SOLDIERS_EVERY = 100, SOLDIERS_MOST = 7;
	private static final double SOLDIERS_NEAR = 14.0, SOLDIERS_FAR = 26.0;
	/** What it counts for toward the prize ({@link Falls.Fall#deeds}): a champion beaten, the heart, and being there as it's broken. */
	static final float HEART_DEED = 0.4F;
	private static final float CHAMPION_DEED = 0.15F, THERE_DEED = 0.1F;
	/** How often it's looked over (ticks). */
	private static final int EVERY = 5;
	/** The powers its champions may have. */
	private static final String[] GIFTS = {"wind", "cryo", "gravity", "resonance", "smoke", "darktide"};
	private static final int NAMES = 6;

	public static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("falling_world"));
	/** On everyone who fights for it, and on its champions, which one (its number after). */
	public static final String TAG = "jaymospowers_falling_world";
	private static final String CHAMPION = TAG + "_champion_";

	/**
	 * The ground this incursion comes down on: which stretch of the dimension, whether its heart stands yet, which champions
	 * have shown themselves and which have fallen (a bit each).
	 */
	record Site(int stretch, boolean heart, int shown, int fallen) {
		static final Site FIRST = new Site(0, false, 0, 0);
		static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("stretch", 0).forGetter(Site::stretch),
			Codec.BOOL.optionalFieldOf("heart", false).forGetter(Site::heart),
			Codec.INT.optionalFieldOf("shown", 0).forGetter(Site::shown),
			Codec.INT.optionalFieldOf("fallen", 0).forGetter(Site::fallen)).apply(i, Site::new));

		/** Nobody holds the heart any more. */
		Site opened() {
			return new Site(this.stretch, this.heart, (1 << CHAMPIONS) - 1, (1 << CHAMPIONS) - 1);
		}

		/** Whether every champion is down and the heart open. */
		boolean open() {
			return this.fallen == (1 << CHAMPIONS) - 1;
		}
	}

	/** The last ground given out, so the next is further along. (A save from when only one could fall has all of that one's here.) */
	public static final AttachmentType<Site> SITE = AttachmentRegistry.create(JaymosPowers.id("falling_world_site"), b -> b.persistent(Site.CODEC));

	static Block HEART;

	/** Somebody stilling a heart, and for how long they have (ticks). */
	private record Stilling(UUID by, int ticks) {
	}

	/** Whoever is stilling each heart, by the world it's falling on. */
	private static final Map<Integer, Stilling> STILLING = new HashMap<>();
	/** Where each hung, by its stretch (the Wroth's own world: {@link #OWN}), for whoever is still on it when it's over. */
	private static final Map<Integer, Vec3> BESIDE = new HashMap<>();
	private static final int OWN = -1;

	private Landing() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("falling_heart"));
		HEART = Registry.register(BuiltInRegistries.BLOCK, key, new HeartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(30.0F, 60.0F)
			.lightLevel(s -> s.getValue(HeartBlock.SEALED) ? 6 : 15).noLootTable().sound(SoundType.SCULK_SHRIEKER).setId(key)));
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosPowers.id("falling_world"), FallingWorldFeature.CODEC);
		Parley.init();
		Charge.init();
		Survivor.init();
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> fell(entity, source.getEntity()));
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (state.is(HEART) && player instanceof ServerPlayer breaker) {
				MinecraftServer server = breaker.level().getServer();
				int world = at(breaker.level(), Vec3.atCenterOf(pos)).target();
				Blows.remember(server, world, breaker, HEART_DEED);
				Aftermath.breaks(server, world, breaker.getUUID(), 1.0F);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STILLING.clear();
			BESIDE.clear();
		});
	}

	// ---------------------------------------------------------------- where things are

	/** The ground of the one falling on {@code world}. */
	static Site site(MinecraftServer server, int world) {
		Falls.Fall fall = Falls.on(server, world);
		return fall == null ? Site.FIRST : fall.site();
	}

	private static void set(MinecraftServer server, int world, Site site) {
		Falls.change(server, world, f -> f.with(site));
	}

	/** Fresh ground, for one that's just begun. */
	static Site fresh(MinecraftServer server) {
		Site next = new Site(server.overworld().getAttachedOrElse(SITE, Site.FIRST).stretch() + 1, false, 0, 0);
		server.overworld().setAttached(SITE, next);
		return next;
	}

	/** Which stretch of the dimension {@code at} is on. */
	static int stretch(ServerLevel level, Vec3 at) {
		return level.dimension() == Wroth.LEVEL ? OWN : Math.round(Mth.floor(at.x / 16.0) / (float) APART);
	}

	/** The one that's falling with {@code at} in {@code level} on it, or {@link Incursion.State#QUIET}: that ground's own is over, or was never one. */
	public static Incursion.State at(ServerLevel level, Vec3 at) {
		if (on(level)) {
			int stretch = stretch(level, at);
			for (Falls.Fall fall : Falls.all(level.getServer())) {
				if (stretch == (fall.state().what() == Incursion.Kind.WROTH ? OWN : fall.site().stretch())) {
					return fall.state();
				}
			}
		}
		return Incursion.State.QUIET;
	}

	/** Everyone who's on {@code state}'s world. */
	public static List<ServerPlayer> there(ServerLevel level, Incursion.State state) {
		return level.players().stream().filter(p -> state.on() && at(level, p.position()).target() == state.target()).toList();
	}

	/** The middle of its city (chunk x, z). */
	static int[] city(Site site, Incursion.Kind kind) {
		int z = kind == Incursion.Kind.DEAD ? APART : kind == Incursion.Kind.STRIPPED ? -APART : 0;
		return new int[] {site.stretch() * APART, z};
	}

	/** {@code state}'s world, to stand on: the Wroth's own if it's that one, else {@link #WORLD}. */
	public static @Nullable ServerLevel level(MinecraftServer server, Incursion.State state) {
		return server.getLevel(state.what() == Incursion.Kind.WROTH ? Wroth.LEVEL : WORLD);
	}

	/** Whether {@code level} is one that falls. */
	public static boolean on(Level level) {
		return level.dimension() == WORLD || level.dimension() == Wroth.LEVEL;
	}

	/** The height of its streets. */
	private static int floor(MinecraftServer server, Incursion.State state) {
		return state.what() == Incursion.Kind.WROTH ? Wroth.ground(server) : FLOOR;
	}

	/** Where the heart stands, of the city round the chunk ({@code cityX}, {@code cityZ}). */
	static BlockPos heart(int cityX, int cityZ) {
		return new BlockPos(cityX * 16 + 10, FLOOR + 4, cityZ * 16 + 10);
	}

	static BlockPos heart(MinecraftServer server, Incursion.State state) {
		if (state.what() == Incursion.Kind.WROTH) {
			return Wroth.middle(server).atY(floor(server, state) + 4);
		}
		int[] city = city(site(server, state.target()), state.what());
		return heart(city[0], city[1]);
	}

	/** Where you come into {@code state}'s air from space, by the way you were heading: in the top of the Wroth's sky, which is as deep as ours. */
	public static Vec3 arrival(MinecraftServer server, Incursion.State state, Vec3 heading) {
		Vec3 low = over(server, state, heading);
		ServerLevel wroth = state.what() == Incursion.Kind.WROTH ? Wroth.level(server) : null;
		return wroth == null ? low : new Vec3(low.x, SpaceFlight.exitY(wroth) - SpaceFlight.HOME_BELOW_GATE, low.z);
	}

	/** In its air not far over its streets, by the way you were heading. */
	private static Vec3 over(MinecraftServer server, Incursion.State state, Vec3 heading) {
		Vec3 heart = Vec3.atCenterOf(heart(server, state));
		Vec3 flat = new Vec3(heading.x, 0.0, heading.z);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize();
		return new Vec3(heart.x - flat.x * IN_FAR, floor(server, state) + IN_HIGH, heart.z - flat.z * IN_FAR);
	}

	/** Flat open ground near its city for a ship to be set down on, by the way in. */
	public static @Nullable BlockPos ground(MinecraftServer server, ServerLevel level, Incursion.State state) {
		Vec3 heart = Vec3.atCenterOf(heart(server, state));
		RandomSource random = level.getRandom();
		for (int i = 0; i < 40; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = 50.0 + random.nextDouble() * 60.0;
			int x = Mth.floor(heart.x + Math.cos(a) * r), z = Mth.floor(heart.z + Math.sin(a) * r);
			level.getChunk(x >> 4, z >> 4);
			BlockPos spot = com.jaymospowers.power.zfighter.ZFighterSpace.surface(level, x, z);
			if (spot != null) {
				return spot;
			}
		}
		return null;
	}

	/** {@code player} flies out of its air by themselves: no lift is waiting on them any more. */
	public static void left(ServerPlayer player) {
		player.removeAttached(Lifts.WAY);
	}

	/** Where you come out into deep space, up out of the air over {@code from} in {@code level}. */
	public static Vec3 out(ServerLevel level, Vec3 from) {
		Vec3 now = Incursion.beside(at(level, from));
		return now != null ? now : BESIDE.getOrDefault(stretch(level, from), SpaceFlight.homeExit(0.0, 0.0));
	}

	/** Puts {@code player} in {@code state}'s air (operators' {@code /incursion land} too). False if it isn't falling. */
	static boolean drop(ServerPlayer player, Incursion.State state) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = level(server, state);
		if (level == null || !state.on()) {
			return false;
		}
		Vec3 at = over(server, state, player.getLookAngle());
		player.stopRiding();
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
		player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0, false, false, true));
		return true;
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerLevel level : new ServerLevel[] {server.getLevel(WORLD), Wroth.level(server)}) {
			if (level != null && !level.players().isEmpty()) {
				clear(server, level);
			}
		}
		for (Falls.Fall fall : Falls.all(server)) {
			ServerLevel level = level(server, fall.state());
			if (level != null) {
				tick(server, level, fall.state(), fall.site());
			}
		}
	}

	/** One of them, with whoever is on it. */
	private static void tick(MinecraftServer server, ServerLevel level, Incursion.State state, Site site) {
		Vec3 beside = Incursion.beside(state);
		if (beside != null) {
			BESIDE.put(state.what() == Incursion.Kind.WROTH ? OWN : site.stretch(), beside);
		}
		List<ServerPlayer> there = there(level, state);
		if (there.isEmpty()) {
			STILLING.remove(state.target());
			return;
		}
		if (!heart(server, level, state)) {
			return;
		}
		there.forEach(player -> SkyWatch.walks(player, state.what()));
		champions(server, level, state, there);
		Falls.Fall now = Falls.on(server, state.target());
		if (now != null) {
			Parley.step(level, now, there);
		}
		if (server.getTickCount() % SOLDIERS_EVERY == 0) {
			for (ServerPlayer player : there) {
				soldiers(level, player, state);
			}
		}
		still(server, level, state);
	}

	private static boolean stays(ServerPlayer player) {
		return player.level().dimension() == Wroth.LEVEL && Wroth.stays(player);
	}

	/** Any that's over: whoever was on it is out in the dark where it hung, and its fighters are gone. */
	private static void clear(MinecraftServer server, ServerLevel level) {
		List<ServerPlayer> left = level.players().stream().filter(p -> !at(level, p.position()).on()).toList();
		if (left.stream().allMatch(Landing::stays)) {
			return;
		}
		List<Entity> fighters = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (entity.entityTags().contains(TAG) && !at(level, entity.position()).on()) {
				fighters.add(entity);
			}
		}
		fighters.forEach(Entity::discard);
		for (ServerPlayer player : left) {
			Vec3 at = out(level, player.position());
			if (!stays(player)) {
				Wroth.forgetBed(player);
			}
			// (whoever's from the Wroth stays there; whoever came by the Patrol's lift is taken back by it)
			if (!stays(player) && !Lifts.back(player) && !com.jaymospowers.power.zfighter.ZFighterPodTrip.thrownOff(player)) {
				LostWorlds.adrift(server, player, at);
			}
		}
	}

	/** Stands the heart up, seals or opens it, and sees to it being broken. False once it is. */
	private static boolean heart(MinecraftServer server, ServerLevel level, Incursion.State state) {
		BlockPos at = heart(server, state);
		if (!level.isLoaded(at)) {
			return true;
		}
		Site site = site(server, state.target());
		BlockState now = level.getBlockState(at);
		if (site.heart() && site.open() && !now.is(HEART)) {
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 4, 2.0, 2.0, 2.0, 0.0);
			// (whoever stood on it as it went had a hand in it, blast or pick)
			there(level, state).forEach(player -> {
				Blows.remember(server, state.target(), player, THERE_DEED);
				FarwatchJoining.heart(player, state.target());
			});
			Endings.broken(server, state);
			return false;
		}
		BlockState wanted = HEART.defaultBlockState().setValue(HeartBlock.SEALED, !site.open());
		if (!now.is(HEART)) {
			// what it stands on: a stump of black rock with arms reaching up round it
			int floor = floor(server, state);
			for (int y = floor + 1; y < at.getY(); y++) {
				for (int x = -1; x <= 1; x++) {
					for (int z = -1; z <= 1; z++) {
						boolean corner = x != 0 && z != 0;
						if (!corner || y < floor + 3) {
							level.setBlockAndUpdate(new BlockPos(at.getX() + x, y, at.getZ() + z), (corner ? Blocks.BASALT : Blocks.BLACKSTONE).defaultBlockState());
						}
					}
				}
			}
			for (int[] arm : new int[][] {{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
				for (int y = floor + 1; y <= at.getY() + 1; y++) {
					level.setBlockAndUpdate(new BlockPos(at.getX() + arm[0], y, at.getZ() + arm[1]), Blocks.BLACKSTONE_WALL.defaultBlockState());
				}
			}
		}
		if (now != wanted) {
			level.setBlockAndUpdate(at, wanted);
		}
		if (!site.heart()) {
			set(server, state.target(), new Site(site.stretch(), true, site.shown(), site.fallen()));
		}
		return true;
	}

	// ---------------------------------------------------------------- who holds it

	/** Whether {@code entity} is one of those who hold the heart. */
	public static boolean champion(Entity entity) {
		return entity.entityTags().stream().anyMatch(tag -> tag.startsWith(CHAMPION));
	}

	/** Whether {@code entity} is champion {@code index}. */
	static boolean champion(Entity entity, int index) {
		return entity.entityTags().contains(CHAMPION + index);
	}

	/** Whether {@code entity} fights for a falling world, and isn't one who'd sooner talk ({@link Parley}). */
	public static boolean foe(Entity entity) {
		return entity.entityTags().contains(TAG) && !entity.entityTags().contains(Ferry.TAG) && !Parley.holds(entity);
	}

	private static void champions(MinecraftServer server, ServerLevel level, Incursion.State state, List<ServerPlayer> there) {
		Site site = site(server, state.target());
		BlockPos heart = heart(server, state);
		int[] city = {heart.getX() >> 4, heart.getZ() >> 4};
		int floor = floor(server, state);
		int[][] stands = state.what() == Incursion.Kind.STRIPPED ? CAMP_STANDS : STANDS;
		for (int i = 0; i < CHAMPIONS; i++) {
			int bit = 1 << i;
			if ((site.fallen() & bit) != 0 || Charge.away(state.target(), i)) {
				continue;
			}
			// (the crossing at the corner of that chunk)
			int x = (city[0] + stands[i][0]) * 16 + 2, z = (city[1] + stands[i][1]) * 16 + 2;
			ServerPlayer near = null;
			for (ServerPlayer player : there) {
				if (!player.isSpectator() && Math.hypot(player.getX() - x, player.getZ() - z) < SHOWS && Math.abs(player.getY() - floor) < SHOWS) {
					near = player;
				}
			}
			if (near == null || !level.isLoaded(new BlockPos(x, floor, z))) {
				continue;
			}
			if ((site.shown() & bit) != 0 && champion(level, near, i) instanceof PathfinderMob mob) {
				Parley.about(Falls.on(server, state.target()), i, mob);
				continue;
			}
			boolean first = site.shown() == 0;
			show(level, state, i, x, z, first);
			site = new Site(site.stretch(), site.heart(), site.shown() | bit, site.fallen());
			set(server, state.target(), site);
		}
	}

	/** Champion {@code index}, if they're anywhere near. */
	private static @Nullable Entity champion(ServerLevel level, ServerPlayer near, int index) {
		List<PathfinderMob> found = level.getEntitiesOfClass(PathfinderMob.class, near.getBoundingBox().inflate(160.0), e -> e.isAlive() && champion(e, index));
		return found.isEmpty() ? null : found.getFirst();
	}

	private static void show(ServerLevel level, Incursion.State state, int index, int x, int z, boolean first) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		PathfinderMob mob = champion(level, state, index, new Vec3(x + 0.5, y, z + 0.5));
		if (mob == null) {
			return;
		}
		if (first && LastIncursion.active(level.getServer(), state.target())) {
			Component line = Component.translatable("talk.jaymospowers.incursion.last.champion");
			ZFighterKingdoms.say(mob, line, 0xFFFFD8A8, 64.0);
			for (ServerPlayer player : there(level, state)) {
				player.sendOverlayMessage(line);
			}
		}
		if (Parley.quiet(level.getServer(), state.target())) {
			// (they walk out to meet you)
			level.sendParticles(ParticleTypes.CLOUD, x + 0.5, y + 1.0, z + 0.5, 16, 0.4, 0.8, 0.4, 0.02);
			return;
		}
		if (state.what() == Incursion.Kind.STRIPPED && first) {
			Component bark = Component.translatable("talk.jaymospowers.incursion.stripped.spotted." + level.getRandom().nextInt(SPOTTED_LINES));
			com.jaymospowers.power.zfighter.ZFighterKingdoms.say(mob, bark, 0xFFE6C8A0, 48.0);
			there(level, state).forEach(p -> p.sendOverlayMessage(bark));
		}
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, x + 0.5, y + 1.0, z + 0.5, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, x, y, z, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 4.0F, 0.7F);
	}

	private static int name(Falls.Fall fall, int index) {
		return Math.floorMod(fall.site().stretch() * CHAMPIONS + index, NAMES);
	}

	/** What champion {@code index} of {@code fall} is called, if they're nobody's other. */
	static Component called(Falls.Fall fall, int index) {
		return Component.translatable("entity.jaymospowers.falling_world." + switch (fall.state().what()) {
			case WROTH -> "wroth.";
			case LIVING -> "champion.";
			case DEAD -> "tyrant.";
			case STRIPPED -> "raider.";
		} + name(fall, index));
	}

	/** The power champion {@code index} of {@code fall} has. */
	static String gift(Falls.Fall fall, int index) {
		return GIFTS[Math.floorMod(name(fall, index) + index, GIFTS.length)];
	}

	/** Champion {@code index} of the one falling on {@code world} is dead, wherever it was. */
	static void fallen(MinecraftServer server, int world, int index) {
		Falls.change(server, world, f -> f.with(new Site(f.site().stretch(), f.site().heart(), f.site().shown(), f.site().fallen() | 1 << index)));
	}

	/** Champion {@code index} of {@code state}'s world, stood at {@code at}: a person on a living one ({@link Parley#person}), else a fighter. */
	static @Nullable PathfinderMob champion(ServerLevel level, Incursion.State state, int index, Vec3 at) {
		Falls.Fall fall = Falls.on(level.getServer(), state.target());
		if (fall == null) {
			return null;
		}
		Component called = called(fall, index);
		PathfinderMob person = state.what() == Incursion.Kind.LIVING ? Parley.person(level, fall, index, at, called) : null;
		PathfinderMob champion = person != null ? person : ZFighterRogue.foe(level, at, called);
		if (champion == null) {
			return null;
		}
		champion.addTag(TAG);
		champion.addTag(CHAMPION + index);
		Parley.mark(champion, fall);
		if (state.what() != Incursion.Kind.DEAD) {
			Gifted.give(champion, gift(fall, index), Gifted.BOLD, true, true);
		}
		if (LastIncursion.active(level.getServer(), state.target())) {
			AttributeInstance maxHealth = champion.getAttribute(Attributes.MAX_HEALTH);
			if (maxHealth != null) {
				maxHealth.setBaseValue(maxHealth.getBaseValue() * LastIncursion.CHAMPION_HEALTH);
				champion.setHealth(champion.getMaxHealth());
			}
		}
		if (person == null) {
			level.addFreshEntity(champion);
		}
		Parley.about(fall, index, champion);
		return champion;
	}

	/** A few more of its soldiers for {@code player}, out of the streets round them. Silent on a stripped world until their camp is found. */
	private static void soldiers(ServerLevel level, ServerPlayer player, Incursion.State state) {
		if (player.isSpectator() || player.isCreative() || Parley.quiet(level.getServer(), state.target()) || player.getY() > floor(level.getServer(), state) + 40) {
			return;
		}
		if (state.what() == Incursion.Kind.STRIPPED && site(level.getServer(), state.target()).shown() == 0) {
			return;
		}
		int here = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SOLDIERS_FAR * 2.0), e -> e.isAlive() && e.entityTags().contains(TAG)).size();
		int most = SOLDIERS_MOST + (LastIncursion.active(level.getServer(), state.target()) ? 3 : 0);
		RandomSource random = level.getRandom();
		for (int i = 0; i < 2 && here + i < most; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), SOLDIERS_NEAR, SOLDIERS_FAR);
			int x = Mth.floor(player.getX() + Math.cos(a) * r), z = Mth.floor(player.getZ() + Math.sin(a) * r);
			if (!level.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			// (on a level with you, in the street or up on the same roof)
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - player.getY()) > 12.0) {
				continue;
			}
			Mob soldier = soldier(level, state.what(), x + 0.5, y, z + 0.5);
			if (soldier != null) {
				soldier.addTag(TAG);
				soldier.setTarget(player);
				level.addFreshEntity(soldier);
			}
		}
	}

	/** One of a falling world's soldiers, armed, not yet put into {@code level}: a living world's people, a dead one's army, or a stripped world's raiders. */
	static @Nullable Mob soldier(ServerLevel level, Incursion.Kind kind, double x, double y, double z) {
		RandomSource random = level.getRandom();
		boolean far = random.nextInt(3) == 0;
		EntityType<? extends Mob> type = switch (kind) {
			case DEAD -> far ? EntityTypes.STRAY : EntityTypes.WITHER_SKELETON;
			case LIVING, WROTH, STRIPPED -> far ? EntityTypes.PILLAGER : EntityTypes.VINDICATOR;
		};
		Mob soldier = type.create(level, EntitySpawnReason.EVENT);
		if (soldier == null) {
			return null;
		}
		soldier.snapTo(x, y, z, random.nextFloat() * 360.0F, 0.0F);
		ItemStack weapon = switch (kind) {
			case DEAD -> new ItemStack(far ? Items.BOW : Items.STONE_SWORD);
			case LIVING, WROTH, STRIPPED -> new ItemStack(far ? Items.CROSSBOW : Items.IRON_AXE);
		};
		hand(soldier, EquipmentSlot.MAINHAND, weapon);
		hand(soldier, EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		if (kind == Incursion.Kind.STRIPPED) {
			hand(soldier, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		}
		soldier.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		return soldier;
	}

	private static void hand(Mob soldier, EquipmentSlot slot, ItemStack stack) {
		soldier.setItemSlot(slot, stack);
		soldier.setDropChance(slot, 0.0F);
	}

	private static void fell(LivingEntity dead, @Nullable Entity by) {
		if (!champion(dead) || !(dead.level() instanceof ServerLevel level)) {
			return;
		}
		MinecraftServer server = level.getServer();
		Incursion.State state = at(level, dead.position());
		if (!state.on()) {
			return;
		}
		if (by instanceof ServerPlayer player) {
			// (killed at one blow)
			Parley.struck(dead, player);
		}
		Site site = site(server, state.target());
		for (int i = 0; i < CHAMPIONS; i++) {
			if (dead.entityTags().contains(CHAMPION + i)) {
				set(server, state.target(), new Site(site.stretch(), site.heart(), site.shown(), site.fallen() | 1 << i));
				Blows.remember(server, state.target(), by instanceof ServerPlayer player ? player : null, CHAMPION_DEED);
			}
		}
		if (site(server, state.target()).open()) {
			for (ServerPlayer player : there(level, state)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_open"));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 4.0F, 0.6F);
			}
		}
	}

	// ---------------------------------------------------------------- stilling it

	/** {@code player} lays a hand on the heart. */
	static void touched(ServerPlayer player, boolean sealed) {
		int world = at(player.level(), player.position()).target();
		if (sealed) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_sealed"));
		} else if (world != Incursion.NONE && !STILLING.containsKey(world)) {
			STILLING.put(world, new Stilling(player.getUUID(), 0));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_stilling"));
		}
	}

	private static void still(MinecraftServer server, ServerLevel level, Incursion.State state) {
		Stilling stilling = STILLING.get(state.target());
		if (stilling == null) {
			return;
		}
		Vec3 heart = Vec3.atCenterOf(heart(server, state));
		ServerPlayer player = server.getPlayerList().getPlayer(stilling.by());
		if (player == null || !player.isAlive() || player.level() != level || player.position().distanceTo(heart) > STILL_NEAR + 2.0) {
			if (player != null) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_left"));
			}
			STILLING.remove(state.target());
			return;
		}
		int stilled = stilling.ticks() + EVERY;
		STILLING.put(state.target(), new Stilling(stilling.by(), stilled));
		if (stilled % 20 == 0) {
			// it beats slower and slower
			level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 3.0F, Mth.lerp(stilled / (float) STILL, 1.4F, 0.5F));
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, true, false, heart.x, heart.y, heart.z, 12, 0.8, 0.8, 0.8, 0.02);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_still", stilled * 100 / STILL));
		}
		if (stilled % 60 == 0) {
			soldiers(level, player, state);
		}
		if (stilled >= STILL) {
			STILLING.remove(state.target());
			Blows.remember(server, state.target(), player, HEART_DEED);
			FarwatchJoining.heart(player, state.target());
			Endings.pushedAway(server, state);
		}
	}
}
