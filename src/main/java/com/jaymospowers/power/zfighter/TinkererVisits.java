package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Armory;
import com.jaymospowers.armory.ArmoryEntities;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.chrono.ChronoEchoes;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Mad Tinkerer on the roads (Andy, 2026-12-03; docs/TinkererVisits-Plan.md, step 1 and 2). "There should also be a
 * chance the tinkerer spawns in the same way [as the road traders], doing any of his various activities", "only if you
 * have a chrono in the game who has defeated two or more echos. the tinkere will slowly and vaguely explain what the chrono
 * is seeing."
 * <ul>
 * <li><b>When</b> ({@link #open}): the world's own tier is Wildlands or past it (Kingdoms' {@code WorldTiers.floor}), and
 * some Chrono of this world has broken {@link #ECHOES} or more echoes ({@link ChronoEchoes#mostBroken}: shattered in a fight
 * where the echo hunted its owner, or faded). Then he comes "for everyone", at random every {@link #MIN_DAYS}-{@link #MAX_DAYS}
 * days ("it should be rare"), to the player who has gone longest without meeting him ({@link Road#met}).</li>
 * <li><b>What he's at</b> ({@link Activity}): he rides in on a hoverboard, glides down on a bomb glider, is camped at a
 * bench he set down by the road, or is following some animal about with a notebook. Once there he stands and works, and
 * turns to whoever comes near. After {@link #STAYS} he is gone once nobody is near, and takes his bench with him.</li>
 * <li><b>Talking to him</b> ({@code ZFighterAndroid.talkMenu}): why he's out here (the first time) or "spreading the love"
 * (any time after), one riddle a meeting about what the Chrono is seeing ({@link #HINTS}, in order, building up), and his
 * bench wares for anyone (Kingdoms' {@code tinker.TinkererWares}); his gadgets stay a Tinkerer's only.</li>
 * <li>Killed, he is as ever ({@link TinkererEchoes}): an echo steps out where he fell and carries on with the visit.</li>
 * </ul>
 * {@code /tinkerer visit} (game masters) sends him to you now, whatever the gate says.
 */
public final class TinkererVisits {
	// ================================================================================================================
	// Tuning
	/** Echoes a Chrono must have broken, and the world tier (Kingdoms' {@code WorldTiers.Tier} ordinal: Wildlands) the world must be at. */
	public static final int ECHOES = 2, WILDLANDS = 2;
	/** A day (ticks), and the days between two visits (least, most). */
	static final long DAY = 24000L;
	static final int MIN_DAYS = 10, MAX_DAYS = 15;
	/** How often the road is looked at (ticks). */
	static final int CHECK_EVERY = 200;
	/** Where he turns up: this far from his guest (blocks, least and most). */
	static final double SPAWN_MIN = 20.0, SPAWN_MAX = 32.0;
	/** How long he stays once there (ticks), and how far nobody may be for him to go. */
	static final long STAYS = 6000L;
	static final double GONE_RANGE = 32.0;
	/** A ride in: the board from this far off at this pace (blocks a tick); the glider from this far off and this high, at this pace. */
	static final double BOARD_FROM = 40.0, BOARD_PACE = 0.45, GLIDE_FROM = 48.0, GLIDE_HIGH = 20.0, GLIDE_PACE = 0.55;
	/** A ride gives up after this long (ticks) and he is set down where he is. */
	static final int RIDE_MOST = 400;
	/** Someone this near is talked to: he stops and turns to them. */
	static final double FACE_NEAR = 5.0;
	/** Studying a beast: how far round he looks for one, how near he goes, how long he watches one (ticks). */
	static final double BEAST_RANGE = 24.0, BEAST_NEAR = 4.0;
	static final int BEAST_WATCH = 300;
	/** His riddles about what the Chrono is seeing ({@code talk.jaymospowers.tinkerer.road.hint.N}). */
	public static final int HINTS = 8;
	/** His tower (Kingdoms' {@code TinkererTower}): looked at this often (ticks); a copy of him is there by day while someone is this near (blocks). */
	static final int TOWER_EVERY = 100;
	static final double TOWER_NEAR = 64.0;
	/** A tower copy's time is pushed on this far each look by day (ticks), so by night he is gone soon after. */
	static final long TOWER_SHIFT = 1200L;
	// ================================================================================================================

	/** On him while he's on the road (with {@code ZFighterAndroid.TAG}); Kingdoms' step leaves him to us. */
	public static final String ROAD_TAG = "jaymospowers_tinkerer_road";
	/** On the copy of him kept at his tower. */
	public static final String TOWER_TAG = "jaymospowers_tinkerer_tower";

	enum Activity {
		/** Rides in on a hoverboard (the courier board he designed), steps off, and stays by it. */
		HOVERBOARD,
		/** Glides down from the sky on a bomb glider. */
		GLIDER,
		/** Camped at a bench he set down, at work. */
		CAMP,
		/** Following an animal about with a notebook. */
		BEAST,
		/** Watching his android test-unit mech fire at straw dummies ({@link TinkererScenes}). */
		MECH,
		/** Patching a salvaged pod that came down hard; he flies off in it. */
		POD,
		/** Flying in overhead in a full Rig, and off again. */
		RIG,
		/** Digging for scrap with an Octo Core's arms. */
		OCTO
	}

	/** A visit, on him: what he's at, where, for whom, when he goes, the blocks he set down, his ride, and how far along (0 riding in, 1 there). */
	record Visit(int activity, BlockPos anchor, UUID guest, long leaveAt, List<BlockPos> placed, Optional<UUID> ride, int phase, long phaseAt,
		List<UUID> hinted) {
		static final Codec<Visit> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("activity").forGetter(Visit::activity),
				BlockPos.CODEC.fieldOf("anchor").forGetter(Visit::anchor),
				UUIDUtil.CODEC.fieldOf("guest").forGetter(Visit::guest),
				Codec.LONG.fieldOf("leave_at").forGetter(Visit::leaveAt),
				BlockPos.CODEC.listOf().optionalFieldOf("placed", List.of()).forGetter(Visit::placed),
				UUIDUtil.CODEC.optionalFieldOf("ride").forGetter(Visit::ride),
				Codec.INT.optionalFieldOf("phase", 1).forGetter(Visit::phase),
				Codec.LONG.optionalFieldOf("phase_at", 0L).forGetter(Visit::phaseAt),
				UUIDUtil.CODEC.listOf().optionalFieldOf("hinted", List.of()).forGetter(Visit::hinted))
			.apply(i, Visit::new));

		Activity kind() {
			Activity[] all = Activity.values();
			return all[Math.floorMod(this.activity, all.length)];
		}

		Visit there(long now) {
			return new Visit(this.activity, this.anchor, this.guest, this.leaveAt, this.placed, Optional.empty(), 1, now, this.hinted);
		}

		Visit leaving(long now) {
			return new Visit(this.activity, this.anchor, this.guest, this.leaveAt, this.placed, Optional.empty(), 2, now, this.hinted);
		}

		Visit placing(List<BlockPos> placed) {
			return new Visit(this.activity, this.anchor, this.guest, this.leaveAt, placed, this.ride, this.phase, this.phaseAt, this.hinted);
		}

		Visit hinting(UUID who) {
			List<UUID> all = new ArrayList<>(this.hinted);
			all.add(who);
			return new Visit(this.activity, this.anchor, this.guest, this.leaveAt, this.placed, this.ride, this.phase, this.phaseAt, List.copyOf(all));
		}
	}

	public static final AttachmentType<Visit> VISIT = AttachmentRegistry.create(JaymosPowers.id("tinkerer_visit"),
		builder -> builder.persistent(Visit.CODEC));

	/** The road, kept in the overworld: when he comes next (0: not yet set), when each player last met him, and how many riddles each has heard. */
	record Road(long next, Map<UUID, Long> met, Map<UUID, Integer> heard) {
		static final Codec<Road> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("next", 0L).forGetter(Road::next),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("met", Map.of()).forGetter(Road::met),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT).optionalFieldOf("heard", Map.of()).forGetter(Road::heard))
			.apply(i, Road::new));

		static final Road NONE = new Road(0L, Map.of(), Map.of());
	}

	public static final AttachmentType<Road> ROAD = AttachmentRegistry.create(JaymosPowers.id("tinkerer_road"),
		builder -> builder.persistent(Road.CODEC));

	/** Him on the road, as loaded (driven every tick). */
	private static final List<Mob> ON_ROAD = new ArrayList<>();

	/** A visit whose Tinkerer just died: his echo, stepping out near there, takes it up. */
	private record Orphan(ResourceKey<Level> dimension, Vec3 at, Visit visit, long until) {
	}

	private static final List<Orphan> ORPHANS = new ArrayList<>();

	private TinkererVisits() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TinkererVisits::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob m && entity.entityTags().contains(ROAD_TAG) && !ON_ROAD.contains(m)) {
				ON_ROAD.add(m);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> ON_ROAD.remove(entity));
		ServerLivingEntityEvents.AFTER_DEATH.register(TinkererVisits::died);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ON_ROAD.clear();
			ORPHANS.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		var visit = Commands.literal("visit").executes(c -> {
			ServerPlayer player = c.getSource().getPlayerOrException();
			return send(player) ? 1 : 0;
		});
		for (Activity kind : Activity.values()) {
			// (/tinkerer visit <activity>: him at that one)
			visit.then(Commands.literal(kind.name().toLowerCase(java.util.Locale.ROOT)).executes(c -> send(c.getSource().getPlayerOrException(), kind) ? 1 : 0));
		}
		dispatcher.register(Commands.literal("tinkerer")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(visit)
			.then(Commands.literal("tower").executes(c -> {
				// (builds the tower now if it isn't up, and takes you to its bench room)
				ServerPlayer player = c.getSource().getPlayerOrException();
				MinecraftServer server = c.getSource().getServer();
				if (!(KingdomsCompat.call("TinkererTower", "wake", new Class<?>[] {MinecraftServer.class}, null, server) instanceof BlockPos wake)) {
					c.getSource().sendFailure(Component.literal("No tower: Moog's Voyager Structures or Jaymo's Kingdoms is missing, or no site was found."));
					return 0;
				}
				player.teleportTo(server.overworld(), wake.getX() + 0.5, wake.getY(), wake.getZ() + 0.5, java.util.Set.of(), player.getYRot(), 0.0F, true);
				return 1;
			}))
			.then(Commands.literal("lab").executes(c -> {
				// (takes you to his lab's bench once it's cut; else sets the cutting going)
				if (!TinkererLabs.visit(c.getSource().getPlayerOrException())) {
					c.getSource().sendFailure(Component.literal(TinkererLabs.possible() ? "The lab isn't cut yet: it's being looked for now. Try again shortly."
						: "No lab: Alex's Caves or Jaymo's Kingdoms is missing."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("workshop").executes(c -> {
				// (takes you to his ruined workshop in the future: raised as you come, if it isn't yet)
				ServerPlayer player = c.getSource().getPlayerOrException();
				net.minecraft.server.level.ServerLevel future = c.getSource().getServer().getLevel(com.jaymospowers.power.chrono.future.Future.FUTURE);
				BlockPos at = future == null ? null : com.jaymospowers.power.chrono.future.TinkererWorkshop.where(future);
				if (at == null) {
					c.getSource().sendFailure(Component.literal(future == null ? "No future: it hasn't been built yet." : "No workshop: no building in the city would do."));
					return 0;
				}
				future.getChunk(at.getX() >> 4, at.getZ() >> 4);
				int y = at.getY() > 0 ? at.getY() + 1 : future.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
				player.teleportTo(future, at.getX() + 0.5, y, at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), 0.0F, true);
				return 1;
			}))
			.then(Commands.literal("status").executes(c -> {
				MinecraftServer server = c.getSource().getServer();
				Road road = road(server);
				long now = server.overworld().getGameTime();
				c.getSource().sendSuccess(() -> Component.literal("Tinkerer road: open " + open(server) + ", most echoes broken "
					+ ChronoEchoes.mostBroken(server) + ", world tier " + floor(server) + ", next visit in "
					+ (road.next() == 0L ? "(not set)" : Math.max(0L, road.next() - now) / 1200L + " min")), false);
				return 1;
			})));
	}

	// ---- the road ----------------------------------------------------------------------------------------------------

	private static Road road(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(ROAD, Road.NONE);
	}

	private static void setRoad(MinecraftServer server, Road road) {
		server.overworld().setAttached(ROAD, road);
	}

	/** The world's own tier (Kingdoms' {@code WorldTiers.floor}), or -1 without Kingdoms. */
	private static int floor(MinecraftServer server) {
		Object f = KingdomsCompat.call("WorldTiers", "floor", new Class<?>[] {MinecraftServer.class}, -1, server);
		return f instanceof Integer n ? n : -1;
	}

	/** Whether he takes to the roads: the world at Wildlands (where there are tiers) and a Chrono with {@link #ECHOES} broken. */
	static boolean open(MinecraftServer server) {
		int floor = floor(server);
		return (floor < 0 || floor >= WILDLANDS) && ChronoEchoes.mostBroken(server) >= ECHOES;
	}

	private static long nextAfter(long now, RandomSource random) {
		return now + (MIN_DAYS + random.nextInt(MAX_DAYS - MIN_DAYS + 1)) * DAY;
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % CHECK_EVERY == 0) {
			check(server, now);
		}
		if (now % TOWER_EVERY == 0) {
			keepTower(server, now);
		}
		ORPHANS.removeIf(o -> {
			if (now <= o.until()) {
				return false;
			}
			// (no echo took the visit up: what he set down is taken up all the same)
			ServerLevel there = server.getLevel(o.dimension());
			if (there != null) {
				clear(there, o.visit());
			}
			return true;
		});
		if (now % 10 == 0) {
			// (an echo steps out with the dead one's tags put on after he was added, so the load event missed him: find him here)
			for (Orphan o : List.copyOf(ORPHANS)) {
				ServerLevel level = server.getLevel(o.dimension());
				if (level != null) {
					for (Mob m : level.getEntitiesOfClass(Mob.class, net.minecraft.world.phys.AABB.ofSize(o.at(), 12.0, 12.0, 12.0),
						e -> e.entityTags().contains(ROAD_TAG) && e.isAlive() && !ON_ROAD.contains(e))) {
						ON_ROAD.add(m);
					}
				}
			}
		}
		// a copy: step() can discard him (the unload event then takes him off ON_ROAD) or bring another one on
		for (Mob npc : List.copyOf(ON_ROAD)) {
			if (!npc.isAlive() || !(npc.level() instanceof ServerLevel level)) {
				ON_ROAD.remove(npc);
				continue;
			}
			step(level, npc, now);
			if (npc.isRemoved()) {
				ON_ROAD.remove(npc);
			}
		}
	}

	/** Once the gate opens the clock starts; when it runs out he goes to whoever has waited longest. */
	private static void check(MinecraftServer server, long now) {
		if (!open(server)) {
			return;
		}
		Road road = road(server);
		if (road.next() == 0L) {
			setRoad(server, new Road(nextAfter(now, server.overworld().getRandom()), road.met(), road.heard()));
			return;
		}
		if (now < road.next()) {
			return;
		}
		ServerPlayer guest = null;
		long longest = Long.MAX_VALUE;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!p.isAlive() || p.isSpectator() || p.isCreative() || p.level().dimension() != Level.OVERWORLD) {
				continue;
			}
			long met = road.met().getOrDefault(p.getUUID(), 0L);
			if (met < longest) {
				longest = met;
				guest = p;
			}
		}
		if (guest != null && send(guest)) {
			setRoad(server, new Road(nextAfter(now, server.overworld().getRandom()), road(server).met(), road(server).heard()));
		}
	}

	/** Whether {@code player} has ever met him on the road. */
	static boolean metOnRoad(ServerPlayer player) {
		return road(player.level().getServer()).met().containsKey(player.getUUID());
	}

	/** {@code player} met him now (a visit sent to them, or a talk). */
	static void met(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Road road = road(server);
		Map<UUID, Long> met = new HashMap<>(road.met());
		met.put(player.getUUID(), server.overworld().getGameTime());
		setRoad(server, new Road(road.next(), met, road.heard()));
	}

	/** He sets out for {@code guest} at one of his activities. False if no spot was found. */
	static boolean send(ServerPlayer guest) {
		return send(guest, null);
	}

	/** As {@link #send(ServerPlayer)}, at {@code only} if given. */
	static boolean send(ServerPlayer guest, @Nullable Activity only) {
		ServerLevel level = guest.level();
		RandomSource random = level.getRandom();
		for (int attempt = 0; attempt < 10; attempt++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = SPAWN_MIN + random.nextDouble() * (SPAWN_MAX - SPAWN_MIN);
			BlockPos anchor = ground(level, guest.getX() + Math.cos(angle) * distance, guest.getZ() + Math.sin(angle) * distance);
			if (anchor == null) {
				continue;
			}
			Activity kind = only != null ? only : Activity.values()[random.nextInt(Activity.values().length)];
			Vec3 from = Vec3.atBottomCenterOf(anchor);
			Vec3 away = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
			if (kind == Activity.HOVERBOARD) {
				BlockPos start = ground(level, from.x + away.x * BOARD_FROM, from.z + away.z * BOARD_FROM);
				if (start == null) {
					kind = Activity.CAMP;
				} else {
					from = Vec3.atBottomCenterOf(start).add(0.0, 1.0, 0.0);
				}
			} else if (kind == Activity.GLIDER || kind == Activity.RIG) {
				from = from.add(away.x * GLIDE_FROM, GLIDE_HIGH, away.z * GLIDE_FROM);
			}
			float yaw = (float)(Math.toDegrees(Math.atan2(-(anchor.getX() + 0.5 - from.x), anchor.getZ() + 0.5 - from.z)));
			Entity made = ZFighterAndroid.tinkerer(level, from, yaw);
			if (!(made instanceof Mob npc)) {
				return false;
			}
			long now = level.getGameTime();
			long leaveAt = now + STAYS;
			npc.addTag(ROAD_TAG);
			// (ZFighterAndroid sends any Tinkerer away once his time is out: his is well after the visit's, which ends it itself)
			npc.addTag(ZFighterAndroid.UNTIL_TAG + (leaveAt + DAY));
			List<BlockPos> placed = kind == Activity.CAMP ? camp(level, anchor, guest) : TinkererScenes.setUp(level, kind, anchor, guest, npc);
			Optional<UUID> ride = Optional.empty();
			int phase = 1;
			if (kind == Activity.RIG) {
				// (no board: he flies in on the Rig's own jets)
				phase = 0;
				npc.setNoGravity(true);
			}
			if (kind == Activity.HOVERBOARD || kind == Activity.GLIDER) {
				Entity board = kind == Activity.HOVERBOARD ? ArmoryEntities.HOVERBOARD.create(level, EntitySpawnReason.EVENT)
					: ArmoryEntities.BOMB_GLIDER.create(level, EntitySpawnReason.EVENT);
				if (board != null) {
					board.snapTo(from.x, from.y, from.z, yaw, 0.0F);
					level.addFreshEntity(board);
					ride = Optional.of(board.getUUID());
					phase = 0;
					npc.setNoGravity(true);
				}
			}
			npc.setAttached(VISIT, new Visit(kind.ordinal(), anchor, guest.getUUID(), leaveAt, placed, ride, phase, now, List.of()));
			if (!ON_ROAD.contains(npc)) {
				ON_ROAD.add(npc);
			}
			met(guest);
			// (he points the way to his tower: it's put up now, if it isn't, so it's there by the time he's asked)
			KingdomsCompat.call("TinkererTower", "want", new Class<?>[] {MinecraftServer.class}, null, guest.level().getServer());
			TinkererLabs.want(guest.level().getServer());
			JaymosPowers.LOGGER.info("The Tinkerer is on the road ({}) near {} at {}", kind, guest.getName().getString(), anchor.toShortString());
			return true;
		}
		return false;
	}

	/** Dry, open ground at the top of (x, z), loaded; null if there's none. */
	private static @Nullable BlockPos ground(ServerLevel level, double x, double z) {
		BlockPos column = BlockPos.containing(x, 0.0, z);
		if (!com.jaymospowers.core.Loaded.made(level, column.getX(), column.getZ())) {
			return null;
		}
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
		if (!level.getFluidState(at.below()).isEmpty() || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
			return null;
		}
		return at;
	}

	/** His camp: a Future Workbench and a lit campfire beside {@code at}, on open ground only. What was set down, to take up again. */
	private static List<BlockPos> camp(ServerLevel level, BlockPos at, Player facing) {
		List<BlockPos> placed = new ArrayList<>();
		Vec3 toward = facing.position().subtract(Vec3.atBottomCenterOf(at)).multiply(1.0, 0.0, 1.0);
		net.minecraft.core.Direction dir = toward.lengthSqr() < 1.0E-4 ? net.minecraft.core.Direction.NORTH
			: net.minecraft.core.Direction.getApproximateNearest(toward.x, 0.0, toward.z);
		BlockPos bench = at.relative(dir.getOpposite());
		BlockPos fire = at.relative(dir.getClockWise(), 2);
		if (free(level, bench)) {
			level.setBlockAndUpdate(bench, Armory.FUTURE_WORKBENCH.defaultBlockState());
			placed.add(bench);
		}
		if (free(level, fire)) {
			level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
			placed.add(fire);
		}
		return placed;
	}

	private static boolean free(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).canBeReplaced() && level.getFluidState(pos).isEmpty()
			&& level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP);
	}

	// ---- on the road -------------------------------------------------------------------------------------------------

	private static void step(ServerLevel level, Mob npc, long now) {
		Visit v = npc.getAttached(VISIT);
		if (v == null) {
			v = adopt(level, npc, now);
		}
		if (v.phase() == 0) {
			ride(level, npc, v, now);
			return;
		}
		if (v.phase() == 2) {
			// (flying off by Rig, or into his pod: seen going)
			if (TinkererScenes.depart(level, npc, v, now)) {
				leave(level, npc, v);
			}
			return;
		}
		if (v.kind() == Activity.MECH) {
			TinkererScenes.guard(level, npc, v);
		}
		boolean flies = v.kind() == Activity.RIG || v.kind() == Activity.POD;
		if (flies && now >= v.leaveAt() && level.getNearestPlayer(npc, FACE_NEAR) == null) {
			npc.setAttached(VISIT, v.leaving(now));
			return;
		}
		if (!flies && now >= v.leaveAt() && level.getNearestPlayer(npc, GONE_RANGE) == null) {
			leave(level, npc, v);
			return;
		}
		Player near = level.getNearestPlayer(npc, FACE_NEAR);
		if (near != null && !near.isSpectator()) {
			// (someone come to see him: he stops and turns to them)
			npc.getNavigation().stop();
			npc.getLookControl().setLookAt(near, 30.0F, 30.0F);
			return;
		}
		switch (v.kind()) {
			case CAMP -> work(level, npc, v, now);
			case BEAST -> study(level, npc, v, now);
			case MECH -> TinkererScenes.field(level, npc, v, now);
			case POD -> TinkererScenes.patch(level, npc, v, now);
			case OCTO -> {
				List<BlockPos> dug = TinkererScenes.dig(level, npc, v, now);
				if (dug != null) {
					npc.setAttached(VISIT, v.placing(dug));
				}
			}
			default -> {
				// (off his board or glider: he tinkers with it where he stands)
				if (npc.getNavigation().isDone() && npc.distanceToSqr(Vec3.atBottomCenterOf(v.anchor())) > 4.0) {
					npc.getNavigation().moveTo(v.anchor().getX() + 0.5, v.anchor().getY(), v.anchor().getZ() + 0.5, 0.5);
				} else if (now % 60 == 0) {
					npc.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				}
			}
		}
	}

	/** A road Tinkerer with no visit on him (an echo stepped out where he fell): the dead one's visit, if it was near, else a short stay where he is. */
	private static Visit adopt(ServerLevel level, Mob npc, long now) {
		for (Iterator<Orphan> it = ORPHANS.iterator(); it.hasNext();) {
			Orphan o = it.next();
			if (o.dimension() == level.dimension() && o.at().distanceTo(npc.position()) < 6.0) {
				it.remove();
				Visit v = o.visit().phase() == 0 ? o.visit().there(now) : o.visit();
				npc.setAttached(VISIT, v);
				return v;
			}
		}
		Visit v = new Visit(Activity.CAMP.ordinal(), npc.blockPosition(), npc.getUUID(), now + STAYS / 3, List.of(), Optional.empty(), 1, now, List.of());
		npc.setAttached(VISIT, v);
		return v;
	}

	/** Riding in: board or glider and him with it, straight to the spot; there, he steps off and it's folded away. */
	private static void ride(ServerLevel level, Mob npc, Visit v, long now) {
		if (v.kind() == Activity.RIG) {
			fly(level, npc, v, now);
			return;
		}
		Entity board = v.ride().map(level::getEntity).orElse(null);
		Vec3 to = Vec3.atBottomCenterOf(v.anchor());
		if (board == null || !board.isAlive() || now - v.phaseAt() > RIDE_MOST) {
			arrive(level, npc, v, board, now);
			return;
		}
		boolean glider = v.kind() == Activity.GLIDER;
		Vec3 at = board.position();
		Vec3 flat = new Vec3(to.x - at.x, 0.0, to.z - at.z);
		double left = flat.length();
		double pace = glider ? GLIDE_PACE : BOARD_PACE;
		if (left <= pace * 2.0) {
			arrive(level, npc, v, board, now);
			return;
		}
		Vec3 dir = flat.scale(1.0 / left);
		double nx = at.x + dir.x * pace, nz = at.z + dir.z * pace;
		double ny;
		if (glider) {
			// (down a straight slope to the spot, a little above it at the end)
			double over = at.y - (to.y + 0.5);
			ny = at.y - Math.max(0.0, over) * pace / Math.max(pace, left);
		} else {
			BlockPos under = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(nx, 0.0, nz));
			ny = at.y + Math.clamp(under.getY() + 1.0 - at.y, -0.3, 0.3);
		}
		float yaw = (float)Math.toDegrees(Math.atan2(-dir.x, dir.z));
		board.snapTo(nx, ny, nz, yaw, 0.0F);
		board.setDeltaMovement(nx - at.x, ny - at.y, nz - at.z);
		npc.snapTo(nx, ny + (glider ? 0.4 : 0.15), nz, yaw, 0.0F);
		npc.setYHeadRot(yaw);
		npc.setDeltaMovement(Vec3.ZERO);
		npc.getNavigation().stop();
		if (now % 10 == 0) {
			level.sendParticles(glider ? ParticleTypes.SMOKE : MagicFx.CRACKLE, nx, ny + 0.1, nz, 3, 0.2, 0.05, 0.2, 0.01);
		}
	}

	/** Flying in by Rig: down a slope to the spot on his jets, and set down on his feet. */
	private static void fly(ServerLevel level, Mob npc, Visit v, long now) {
		Vec3 to = Vec3.atBottomCenterOf(v.anchor());
		Vec3 at = npc.position();
		Vec3 flat = new Vec3(to.x - at.x, 0.0, to.z - at.z);
		double left = flat.length();
		if (left <= GLIDE_PACE * 2.0 || now - v.phaseAt() > RIDE_MOST) {
			npc.snapTo(to.x, to.y, to.z, npc.getYRot(), 0.0F);
			level.sendParticles(ParticleTypes.CLOUD, to.x, to.y + 0.1, to.z, 12, 0.6, 0.05, 0.6, 0.05);
			arrive(level, npc, v, null, now);
			return;
		}
		Vec3 dir = flat.scale(1.0 / left);
		double over = at.y - to.y;
		double ny = at.y - Math.max(0.0, over) * GLIDE_PACE / Math.max(GLIDE_PACE, left);
		float yaw = (float)Math.toDegrees(Math.atan2(-dir.x, dir.z));
		npc.snapTo(at.x + dir.x * GLIDE_PACE, ny, at.z + dir.z * GLIDE_PACE, yaw, 0.0F);
		npc.setYHeadRot(yaw);
		npc.setDeltaMovement(Vec3.ZERO);
		npc.getNavigation().stop();
		TinkererScenes.jets(level, npc);
	}

	/** Off his ride: it folds up (into his coat) and he's on his feet. */
	private static void arrive(ServerLevel level, Mob npc, Visit v, @Nullable Entity board, long now) {
		if (board != null && board.isAlive()) {
			level.playSound(null, board.getX(), board.getY(), board.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 0.8F, 1.3F);
			board.discard();
		}
		npc.setNoGravity(false);
		npc.setAttached(VISIT, v.there(now));
	}

	/** At his bench: hands busy, sparks now and then. */
	private static void work(ServerLevel level, Mob npc, Visit v, long now) {
		BlockPos bench = v.placed().isEmpty() ? v.anchor() : v.placed().getFirst();
		Vec3 stand = Vec3.atBottomCenterOf(v.anchor());
		if (npc.distanceToSqr(stand) > 2.0) {
			if (npc.getNavigation().isDone() || now % 40 == 0) {
				npc.getNavigation().moveTo(stand.x, stand.y, stand.z, 0.5);
			}
			return;
		}
		npc.getNavigation().stop();
		npc.getLookControl().setLookAt(Vec3.atCenterOf(bench));
		if (now % 40 == 0) {
			npc.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, bench, now % 120 == 0 ? SoundEvents.SMITHING_TABLE_USE : SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.5F, 1.4F);
			level.sendParticles(MagicFx.CRACKLE, bench.getX() + 0.5, bench.getY() + 1.05, bench.getZ() + 0.5, 4, 0.2, 0.05, 0.2, 0.1);
		}
	}

	/** After some animal with his notebook: up near it, watching it, then on to another. */
	private static void study(ServerLevel level, Mob npc, Visit v, long now) {
		if (!npc.getMainHandItem().is(Items.WRITABLE_BOOK)) {
			npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WRITABLE_BOOK));
		}
		if (now % 20 != 0) {
			return;
		}
		long slot = (now - v.phaseAt()) / BEAST_WATCH;
		List<Animal> beasts = level.getEntitiesOfClass(Animal.class, new net.minecraft.world.phys.AABB(v.anchor()).inflate(BEAST_RANGE), Animal::isAlive);
		if (beasts.isEmpty()) {
			if (npc.getNavigation().isDone()) {
				RandomSource random = level.getRandom();
				npc.getNavigation().moveTo(v.anchor().getX() + random.nextInt(9) - 4, v.anchor().getY(), v.anchor().getZ() + random.nextInt(9) - 4, 0.45);
			}
			return;
		}
		beasts.sort(java.util.Comparator.comparingInt(Entity::getId));
		Animal beast = beasts.get((int)(slot % beasts.size()));
		if (npc.distanceTo(beast) > BEAST_NEAR) {
			npc.getNavigation().moveTo(beast, 0.5);
		} else {
			npc.getNavigation().stop();
			npc.getLookControl().setLookAt(beast, 30.0F, 30.0F);
			if (now % 60 == 0) {
				npc.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.7F, 1.0F);
			}
		}
	}

	/** Gone: his bench and fire taken up, his ride folded, him off down the road unseen. */
	private static void leave(ServerLevel level, Mob npc, Visit v) {
		clear(level, v);
		level.sendParticles(ParticleTypes.POOF, npc.getX(), npc.getY() + 1.0, npc.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
		npc.discard();
	}

	private static void clear(ServerLevel level, Visit v) {
		for (BlockPos pos : v.placed()) {
			BlockState state = level.getBlockState(pos);
			if (state.is(Armory.FUTURE_WORKBENCH) || state.is(Blocks.CAMPFIRE)) {
				level.removeBlock(pos, false);
			}
		}
		v.ride().map(level::getEntity).ifPresent(Entity::discard);
		TinkererScenes.clear(level, v);
	}

	/** Killed on the road: his ride is folded, and his visit waits for the echo that steps out where he fell ({@link TinkererEchoes}). */
	private static void died(LivingEntity entity, DamageSource source) {
		if (!entity.entityTags().contains(ROAD_TAG) || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		Visit v = entity.getAttached(VISIT);
		if (v == null) {
			return;
		}
		v.ride().map(level::getEntity).ifPresent(Entity::discard);
		ORPHANS.add(new Orphan(level.dimension(), entity.position(), v.there(level.getGameTime()), level.getGameTime() + 400L));
	}

	// ---- his tower -----------------------------------------------------------------------------------------------------

	/** His tower's post (Kingdoms' {@code TinkererTower.post}), once it stands; null before, or without Kingdoms. */
	static @Nullable BlockPos towerPost(MinecraftServer server) {
		return KingdomsCompat.call("TinkererTower", "post", new Class<?>[] {MinecraftServer.class}, null, server) instanceof BlockPos p ? p : null;
	}

	/**
	 * A copy of him at his tower's bench by day (Andy: he "always has a copy" at the lab; at the tower, in working hours), while
	 * someone is near enough to meet him. By night his time isn't pushed on, so {@code ZFighterAndroid} sends him off soon after dusk.
	 */
	private static void keepTower(MinecraftServer server, long now) {
		BlockPos post = towerPost(server);
		ServerLevel level = server.overworld();
		if (post == null || !com.jaymospowers.core.Loaded.made(level, post)) {
			return;
		}
		boolean day = !level.isDarkOutside();
		List<Mob> there = level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(post).inflate(24.0),
			e -> e.isAlive() && e.entityTags().contains(TOWER_TAG));
		if (day) {
			for (Mob m : there) {
				for (String tag : List.copyOf(m.entityTags())) {
					if (tag.startsWith(ZFighterAndroid.UNTIL_TAG)) {
						m.removeTag(tag);
					}
				}
				m.addTag(ZFighterAndroid.UNTIL_TAG + (now + TOWER_SHIFT));
			}
		}
		if (!day || !there.isEmpty() || level.getNearestPlayer(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, TOWER_NEAR, false) == null) {
			return;
		}
		Entity made = ZFighterAndroid.tinkerer(level, Vec3.atBottomCenterOf(post), level.getRandom().nextFloat() * 360.0F);
		if (made != null) {
			made.addTag(TOWER_TAG);
			made.addTag(ZFighterAndroid.UNTIL_TAG + (now + TOWER_SHIFT));
		}
	}

	/** Whether {@code npc} is the copy of him kept at his tower. */
	public static boolean atTower(Entity npc) {
		return npc.entityTags().contains(TOWER_TAG);
	}

	/** A chart to his tower for {@code player} (Kingdoms' {@code TinkererTower.chart}), in hand or at their feet; false if it isn't up yet. */
	static boolean chart(ServerPlayer player) {
		if (!(KingdomsCompat.call("TinkererTower", "chart", new Class<?>[] {ServerPlayer.class}, ItemStack.EMPTY, player) instanceof ItemStack map)
			|| map.isEmpty()) {
			return false;
		}
		player.getInventory().placeItemBackInInventory(map, net.minecraft.util.Prediction.SERVER_ONLY);
		return true;
	}

	// ---- talk --------------------------------------------------------------------------------------------------------

	/** Whether {@code npc} is the Tinkerer on the road. */
	public static boolean onRoad(Entity npc) {
		return npc.entityTags().contains(ROAD_TAG);
	}

	/**
	 * Why he's out here, as {@code player} hears it: the first time, the why of it ("someone in this world has started
	 * breaking their echoes"); after, "spreading the love". Their meeting is counted.
	 */
	static Component why(ServerPlayer player) {
		Road road = road(player.level().getServer());
		boolean before = road.heard().containsKey(player.getUUID()) || road.met().containsKey(player.getUUID())
			&& road.met().get(player.getUUID()) < player.level().getGameTime() - STAYS;
		met(player);
		return Component.translatable(before ? "talk.jaymospowers.tinkerer.road.turn" : "talk.jaymospowers.tinkerer.road.why");
	}

	/**
	 * His riddle for {@code player} this meeting: the next of {@link #HINTS} (one a meeting, in order), the same one again if
	 * asked twice, and once they're all heard one of them at random.
	 */
	static Component hint(ServerPlayer player, Mob npc) {
		MinecraftServer server = player.level().getServer();
		Road road = road(server);
		Visit v = npc.getAttached(VISIT);
		int heard = road.heard().getOrDefault(player.getUUID(), 0);
		boolean already = v != null && v.hinted().contains(player.getUUID());
		int n;
		if (already) {
			n = Math.max(1, heard);
		} else {
			heard++;
			Map<UUID, Integer> all = new HashMap<>(road.heard());
			all.put(player.getUUID(), heard);
			setRoad(server, new Road(road.next(), road.met(), all));
			if (v != null) {
				npc.setAttached(VISIT, v.hinting(player.getUUID()));
			}
			n = heard;
		}
		if (n > HINTS) {
			n = 1 + Math.floorMod(player.getUUID().hashCode() + (int)(player.level().getGameTime() / DAY), HINTS);
		}
		return Component.translatable("talk.jaymospowers.tinkerer.road.hint." + n);
	}

	/** His bench wares (Kingdoms' {@code tinker.TinkererWares}), for anyone; false without Kingdoms. */
	static boolean wares(ServerPlayer player, LivingEntity npc) {
		Object opened = KingdomsCompat.call("tinker.TinkererWares", "open", new Class<?>[] {ServerPlayer.class, LivingEntity.class}, false, player, npc);
		return opened instanceof Boolean b && b;
	}
}
