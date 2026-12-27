package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterRogue;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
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
 * the ground round the square: on a living world three with powers of their own, on a dead one three tyrants. While one of them
 * lives the {@link HeartBlock heart} over the square is sealed. Once they're down it can be broken, and the world with it, or
 * stilled, which takes {@link #STILL} ticks at its side with everyone left coming for you, and sends the world back whole.
 * <p>
 * It is one dimension, kept for all of them: each incursion comes down on fresh ground of it ({@link #APART} chunks along), a
 * living world on one side and a dead one on the other. Nobody sleeps there, and when it's over everyone on it is out in the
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
	private static final double SHOWS = 44.0;
	/** How long the heart takes to still (ticks), and how near you must stay (blocks). */
	static final int STILL = 600;
	private static final double STILL_NEAR = 6.0;
	/** Soldiers: how often more come (ticks), how many round each of you at most, and from how near and far (blocks). */
	private static final int SOLDIERS_EVERY = 100, SOLDIERS_MOST = 7;
	private static final double SOLDIERS_NEAR = 14.0, SOLDIERS_FAR = 26.0;
	/** What it counts for toward the prize ({@link Blows#DEEDS}): a champion beaten, the heart, and being there as it's broken. */
	private static final float CHAMPION_DEED = 0.15F, HEART_DEED = 0.4F, THERE_DEED = 0.1F;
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

		/** Whether every champion is down and the heart open. */
		boolean open() {
			return this.fallen == (1 << CHAMPIONS) - 1;
		}
	}

	public static final AttachmentType<Site> SITE = AttachmentRegistry.create(JaymosPowers.id("falling_world_site"), b -> b.persistent(Site.CODEC));

	static Block HEART;

	/** Who is stilling the heart, and for how long they have (ticks). */
	private static @Nullable UUID stiller;
	private static int stilled;
	/** Where the last one hung, for whoever is still on it when it's over. */
	private static @Nullable Vec3 beside;

	private Landing() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("falling_heart"));
		HEART = Registry.register(BuiltInRegistries.BLOCK, key, new HeartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(30.0F, 60.0F)
			.lightLevel(s -> s.getValue(HeartBlock.SEALED) ? 6 : 15).noLootTable().sound(SoundType.SCULK_SHRIEKER).setId(key)));
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosPowers.id("falling_world"), FallingWorldFeature.CODEC);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> fell(entity, source.getEntity()));
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (state.is(HEART) && player instanceof ServerPlayer breaker) {
				Blows.remember(breaker.level().getServer(), breaker, HEART_DEED);
				Aftermath.breaks(breaker.level().getServer(), breaker.getUUID(), 1.0F);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			stiller = null;
			stilled = 0;
			beside = null;
		});
	}

	// ---------------------------------------------------------------- where things are

	static Site site(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(SITE, Site.FIRST);
	}

	private static void set(MinecraftServer server, Site site) {
		server.overworld().setAttached(SITE, site);
	}

	/** Fresh ground, for one that's just begun. */
	static void fresh(MinecraftServer server) {
		set(server, new Site(site(server).stretch() + 1, false, 0, 0));
		stiller = null;
		stilled = 0;
	}

	/** The middle of its city (chunk x, z). */
	static int[] city(Site site, Incursion.Kind kind) {
		return new int[] {site.stretch() * APART, kind == Incursion.Kind.DEAD ? APART : 0};
	}

	/** The world that's falling, to stand on: the Wroth's own if it's that one, else {@link #WORLD}. */
	public static @Nullable ServerLevel level(MinecraftServer server) {
		return server.getLevel(Incursion.state(server).what() == Incursion.Kind.WROTH ? Wroth.LEVEL : WORLD);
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

	private static BlockPos heart(MinecraftServer server, Incursion.State state) {
		if (state.what() == Incursion.Kind.WROTH) {
			return Wroth.middle(server).atY(floor(server, state) + 4);
		}
		int[] city = city(site(server), state.what());
		return heart(city[0], city[1]);
	}

	/** Where you come into its air from space, by the way you were heading: in the top of the Wroth's sky, which is as deep as ours. */
	public static Vec3 arrival(MinecraftServer server, Vec3 heading) {
		Vec3 low = over(server, heading);
		ServerLevel wroth = Incursion.state(server).what() == Incursion.Kind.WROTH ? Wroth.level(server) : null;
		return wroth == null ? low : new Vec3(low.x, SpaceFlight.exitY(wroth) - SpaceFlight.HOME_BELOW_GATE, low.z);
	}

	/** In its air not far over its streets, by the way you were heading. */
	private static Vec3 over(MinecraftServer server, Vec3 heading) {
		Incursion.State state = Incursion.state(server);
		Vec3 heart = Vec3.atCenterOf(heart(server, state));
		Vec3 flat = new Vec3(heading.x, 0.0, heading.z);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize();
		return new Vec3(heart.x - flat.x * IN_FAR, floor(server, state) + IN_HIGH, heart.z - flat.z * IN_FAR);
	}

	/** Flat open ground near its city for a ship to be set down on, by the way in. */
	public static @Nullable BlockPos ground(MinecraftServer server, ServerLevel level) {
		Vec3 heart = Vec3.atCenterOf(heart(server, Incursion.state(server)));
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

	/** Where you come out into deep space, up out of its air. */
	public static Vec3 out(MinecraftServer server) {
		Vec3 now = Incursion.beside(Incursion.state(server));
		return now != null ? now : beside != null ? beside : SpaceFlight.homeExit(0.0, 0.0);
	}

	/** Puts {@code player} in its air (operators' {@code /incursion land}). False if nothing's falling. */
	static boolean drop(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = level(server);
		if (level == null || !Incursion.state(server).on()) {
			return false;
		}
		Vec3 at = over(server, player.getLookAngle());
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
		Incursion.State state = Incursion.state(server);
		ServerLevel level = state.on() ? level(server) : null;
		for (ServerLevel other : new ServerLevel[] {server.getLevel(WORLD), Wroth.level(server)}) {
			if (other != null && other != level) {
				clear(server, other);
			}
		}
		if (level == null) {
			return;
		}
		beside = Incursion.beside(state);
		if (level.players().isEmpty()) {
			stiller = null;
			stilled = 0;
			return;
		}
		if (!heart(server, level, state)) {
			return;
		}
		champions(server, level, state);
		if (server.getTickCount() % SOLDIERS_EVERY == 0) {
			for (ServerPlayer player : List.copyOf(level.players())) {
				soldiers(level, player, state.what());
			}
		}
		still(server, level, state);
	}

	private static boolean stays(ServerPlayer player) {
		return player.level().dimension() == Wroth.LEVEL && Wroth.stays(player);
	}

	/** It's over: whoever was on it is out in the dark where it hung, and its fighters are gone. */
	private static void clear(MinecraftServer server, ServerLevel level) {
		if (level.players().stream().allMatch(Landing::stays)) {
			return;
		}
		List<Entity> fighters = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (entity.entityTags().contains(TAG)) {
				fighters.add(entity);
			}
		}
		fighters.forEach(Entity::discard);
		Vec3 at = out(server);
		for (ServerPlayer player : List.copyOf(level.players())) {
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
		Site site = site(server);
		BlockState now = level.getBlockState(at);
		if (site.heart() && site.open() && !now.is(HEART)) {
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 4, 2.0, 2.0, 2.0, 0.0);
			// (whoever stood on it as it went had a hand in it, blast or pick)
			level.players().forEach(player -> {
				Blows.remember(server, player, THERE_DEED);
				FarwatchJoining.heart(player);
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
			set(server, new Site(site.stretch(), true, site.shown(), site.fallen()));
		}
		return true;
	}

	// ---------------------------------------------------------------- who holds it

	/** Whether {@code entity} is one of those who hold the heart. */
	public static boolean champion(Entity entity) {
		return entity.entityTags().stream().anyMatch(tag -> tag.startsWith(CHAMPION));
	}

	private static void champions(MinecraftServer server, ServerLevel level, Incursion.State state) {
		Site site = site(server);
		BlockPos heart = heart(server, state);
		int[] city = {heart.getX() >> 4, heart.getZ() >> 4};
		int floor = floor(server, state);
		for (int i = 0; i < CHAMPIONS; i++) {
			int bit = 1 << i;
			if ((site.fallen() & bit) != 0) {
				continue;
			}
			// (the crossing at the corner of that chunk)
			int x = (city[0] + STANDS[i][0]) * 16 + 2, z = (city[1] + STANDS[i][1]) * 16 + 2;
			ServerPlayer near = null;
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator() && Math.hypot(player.getX() - x, player.getZ() - z) < SHOWS && Math.abs(player.getY() - floor) < SHOWS) {
					near = player;
				}
			}
			if (near == null || !level.isLoaded(new BlockPos(x, floor, z))) {
				continue;
			}
			if ((site.shown() & bit) != 0 && champion(level, near, i) != null) {
				continue;
			}
			show(level, state, i, x, z);
			site = new Site(site.stretch(), site.heart(), site.shown() | bit, site.fallen());
			set(server, site);
		}
	}

	/** Champion {@code index}, if they're anywhere near. */
	private static @Nullable Entity champion(ServerLevel level, ServerPlayer near, int index) {
		List<ZFighterRogue> found = level.getEntitiesOfClass(ZFighterRogue.class, near.getBoundingBox().inflate(160.0), e -> e.isAlive() && e.entityTags().contains(CHAMPION + index));
		return found.isEmpty() ? null : found.getFirst();
	}

	private static void show(ServerLevel level, Incursion.State state, int index, int x, int z) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		boolean living = state.what() != Incursion.Kind.DEAD;
		int name = Math.floorMod(site(level.getServer()).stretch() * CHAMPIONS + index, NAMES);
		ZFighterRogue champion = ZFighterRogue.foe(level, new Vec3(x + 0.5, y, z + 0.5),
			Component.translatable("entity.jaymospowers.falling_world." + (state.what() == Incursion.Kind.WROTH ? "wroth." : living ? "champion." : "tyrant.") + name));
		if (champion == null) {
			return;
		}
		champion.addTag(TAG);
		champion.addTag(CHAMPION + index);
		if (living) {
			Gifted.give(champion, GIFTS[Math.floorMod(name + index, GIFTS.length)], Gifted.BOLD, true, true);
		}
		level.addFreshEntity(champion);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, x + 0.5, y + 1.0, z + 0.5, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, x, y, z, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 4.0F, 0.7F);
	}

	/** A few more of its soldiers for {@code player}, out of the streets round them. */
	private static void soldiers(ServerLevel level, ServerPlayer player, Incursion.Kind kind) {
		if (player.isSpectator() || player.isCreative() || player.getY() > floor(level.getServer(), Incursion.state(level.getServer())) + 40) {
			return;
		}
		int here = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SOLDIERS_FAR * 2.0), e -> e.isAlive() && e.entityTags().contains(TAG)).size();
		RandomSource random = level.getRandom();
		for (int i = 0; i < 2 && here + i < SOLDIERS_MOST; i++) {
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
			Mob soldier = soldier(level, kind, x + 0.5, y, z + 0.5);
			if (soldier != null) {
				soldier.addTag(TAG);
				soldier.setTarget(player);
				level.addFreshEntity(soldier);
			}
		}
	}

	/** One of a falling world's soldiers, armed, not yet put into {@code level}: a living world's people, or a dead one's. */
	static @Nullable Mob soldier(ServerLevel level, Incursion.Kind kind, double x, double y, double z) {
		RandomSource random = level.getRandom();
		boolean far = random.nextInt(3) == 0, living = kind != Incursion.Kind.DEAD;
		EntityType<? extends Mob> type = living ? far ? EntityTypes.PILLAGER : EntityTypes.VINDICATOR : far ? EntityTypes.STRAY : EntityTypes.WITHER_SKELETON;
		Mob soldier = type.create(level, EntitySpawnReason.EVENT);
		if (soldier == null) {
			return null;
		}
		soldier.snapTo(x, y, z, random.nextFloat() * 360.0F, 0.0F);
		hand(soldier, EquipmentSlot.MAINHAND, new ItemStack(living ? far ? Items.CROSSBOW : Items.IRON_AXE : far ? Items.BOW : Items.STONE_SWORD));
		hand(soldier, EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		soldier.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		return soldier;
	}

	private static void hand(Mob soldier, EquipmentSlot slot, ItemStack stack) {
		soldier.setItemSlot(slot, stack);
		soldier.setDropChance(slot, 0.0F);
	}

	private static void fell(LivingEntity dead, @Nullable Entity by) {
		if (!(dead instanceof ZFighterRogue) || !dead.entityTags().contains(TAG) || !(dead.level() instanceof ServerLevel level)) {
			return;
		}
		MinecraftServer server = level.getServer();
		Site site = site(server);
		for (int i = 0; i < CHAMPIONS; i++) {
			if (dead.entityTags().contains(CHAMPION + i)) {
				set(server, new Site(site.stretch(), site.heart(), site.shown(), site.fallen() | 1 << i));
				Blows.remember(server, by instanceof ServerPlayer player ? player : null, CHAMPION_DEED);
			}
		}
		if (site(server).open()) {
			for (ServerPlayer player : level.players()) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_open"));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 4.0F, 0.6F);
			}
		}
	}

	// ---------------------------------------------------------------- stilling it

	/** {@code player} lays a hand on the heart. */
	static void touched(ServerPlayer player, boolean sealed) {
		if (sealed) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_sealed"));
		} else if (stiller == null) {
			stiller = player.getUUID();
			stilled = 0;
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_stilling"));
		}
	}

	private static void still(MinecraftServer server, ServerLevel level, Incursion.State state) {
		if (stiller == null) {
			return;
		}
		Vec3 heart = Vec3.atCenterOf(heart(server, state));
		ServerPlayer player = server.getPlayerList().getPlayer(stiller);
		if (player == null || !player.isAlive() || player.level() != level || player.position().distanceTo(heart) > STILL_NEAR + 2.0) {
			if (player != null) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_left"));
			}
			stiller = null;
			stilled = 0;
			return;
		}
		stilled += EVERY;
		if (stilled % 20 == 0) {
			// it beats slower and slower
			level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 3.0F, Mth.lerp(stilled / (float) STILL, 1.4F, 0.5F));
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, true, false, heart.x, heart.y, heart.z, 12, 0.8, 0.8, 0.8, 0.02);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.heart_still", stilled * 100 / STILL));
		}
		if (stilled % 60 == 0) {
			soldiers(level, player, state.what());
		}
		if (stilled >= STILL) {
			stiller = null;
			stilled = 0;
			Blows.remember(server, player, HEART_DEED);
			FarwatchJoining.heart(player);
			Endings.pushedAway(server, state);
		}
	}
}
