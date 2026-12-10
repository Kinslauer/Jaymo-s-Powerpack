package com.jaymospowers.power.chrono;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where echoes come from and go: one is owed for every level-up and turns up 5-25 minutes later; a shattered one comes
 * back 1-10 minutes later; both count down only while the owner is online and in survival. Echoes appear 16-28 blocks
 * away, out of sight if possible, follow their owner through dimension changes when close, and fade if the owner loses
 * Chrono. A shattered echo of an offline owner waits in the overworld's attachment until they're back.
 *
 * <p>(0.21.58) One echo per Chrono, for real: Andy, "Whenver chrono uses his cheat death, an echo respawns, and the same
 * echos will appear in the nether, meaning he can spawn up to 30 down there waiting to kill him." Only loaded echoes were
 * counted, so one left behind in chunks that had unloaded (a rewind throws you minutes back, often far away or into
 * another dimension) didn't count, and the next timer brought another; the Nether's blink-return and the portal follow
 * didn't check at all. Now the player's memory names their one echo ({@code ChronoMemory.echo}), loaded or not: no other
 * comes while it exists, only it follows them out of the future, and any other echo of theirs fades as soon as it's
 * loaded (the old piles too). It's cleared when that echo really ends (killed, shattered, blinked out, faded).
 */
public final class ChronoEchoes {
	// ---- tuning (ticks / blocks) ----
	/** After each level-up, an echo turns up this much later (5-25 minutes of survival play). */
	static final int ECHO_DELAY_MIN = 5 * 1200;
	static final int ECHO_DELAY_MAX = 25 * 1200;
	/** A shattered echo comes back this much later (1-10 minutes). */
	static final int RETURN_DELAY_MIN = 1200;
	static final int RETURN_DELAY_MAX = 10 * 1200;
	static final int SPAWN_MIN_DISTANCE = 16;
	static final int SPAWN_MAX_DISTANCE = 28;
	static final int SPAWN_ATTEMPTS = 32;
	/** How far up/down from the owner's height a spawn spot is searched for. */
	static final int SPAWN_VERTICAL_RANGE = 10;
	/** No spot found: try again this much later. */
	static final int SPAWN_RETRY = 200;
	/** Spots in front of the owner with a dot product above this (about 70 degrees each side) count as "in view". */
	static final double VIEW_DOT = 0.35;
	/** Echoes within this range of their owner follow them through a dimension change... */
	static final double FOLLOW_RANGE = 24.0;
	/** ...and turn up this far from them on the other side. */
	static final int FOLLOW_MIN_DISTANCE = 5;
	static final int FOLLOW_MAX_DISTANCE = 9;
	/** How often an online owner picks up echoes that shattered while they were away. */
	static final int ORPHAN_CHECK_INTERVAL = 100;
	/** (0.21.58) Echoes that follow their owner out of a dimension into anywhere but the future (one echo per Chrono). */
	static final int MAX_FOLLOWERS_HOME = 1;

	public static EntityType<ChronoEcho> ECHO;

	/** A shattered echo whose owner was offline, waiting (in the overworld's data) for them to come back. */
	record Orphan(UUID owner, long bond, int ticks) {
		static final Codec<Orphan> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("owner").forGetter(Orphan::owner),
				Codec.LONG.fieldOf("bond").forGetter(Orphan::bond),
				Codec.INT.fieldOf("ticks").forGetter(Orphan::ticks))
			.apply(i, Orphan::new));
	}

	static final AttachmentType<List<Orphan>> ORPHANS = AttachmentRegistry.create(JaymosPowers.id("chrono_orphans"),
		builder -> builder.persistent(Orphan.CODEC.listOf()));

	/** (0.21.58) An owner's echo that ended while they were offline: it's no longer theirs when they're back. */
	record Ended(UUID owner, UUID echo) {
		static final Codec<Ended> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("owner").forGetter(Ended::owner),
				UUIDUtil.CODEC.fieldOf("echo").forGetter(Ended::echo))
			.apply(i, Ended::new));
	}

	static final AttachmentType<List<Ended>> ENDED = AttachmentRegistry.create(JaymosPowers.id("chrono_echoes_ended"),
		builder -> builder.persistent(Ended.CODEC.listOf()));

	/**
	 * Each Chrono's broken echoes, kept in the overworld (Andy, 2026-12-03, for the Tinkerer's road visits: "the shatter and
	 * fade, not kill"; and only shatters "from a fight where the echo was hunting its owner"): by owner, how many of their
	 * echoes shattered while hunting them, or faded. A Chrono with {@code TinkererVisits.ECHOES} of them brings the Tinkerer.
	 */
	static final AttachmentType<Map<UUID, Integer>> BROKEN = AttachmentRegistry.create(JaymosPowers.id("chrono_echoes_broken"),
		builder -> builder.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT)));

	/** A Nether echo that blinked out mid-fight: its health, its bond, and the ticks (in the Nether) until it's back. */
	record NetherReturn(float health, long bond, int ticks) {
		static final Codec<NetherReturn> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.FLOAT.fieldOf("health").forGetter(NetherReturn::health),
				Codec.LONG.fieldOf("bond").forGetter(NetherReturn::bond),
				Codec.INT.fieldOf("ticks").forGetter(NetherReturn::ticks))
			.apply(i, NetherReturn::new));
	}

	/** On a Chrono player whose Nether echo blinked out: it comes back to finish the fight while they're in the Nether. */
	static final AttachmentType<NetherReturn> NETHER_RETURN = AttachmentRegistry.create(JaymosPowers.id("chrono_nether_return"),
		builder -> builder.persistent(NetherReturn.CODEC));
	/** A blinked-out Nether echo is back after this long in the Nether (ticks: 20 s to 2 min), this close. */
	static final int NETHER_RETURN_MIN = 400, NETHER_RETURN_MAX = 2400;
	static final int NETHER_SPAWN_MIN = 8, NETHER_SPAWN_MAX = 16;

	private ChronoEchoes() {
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("chrono_echo"));
		ECHO = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<ChronoEcho>of(ChronoEcho::new, MobCategory.MISC)
				.sized(0.6F, 1.8F)
				.eyeHeight(1.62F)
				.clientTrackingRange(8)
				.noLootTable()
				.build(key));
		FabricDefaultAttributeRegistry.register(ECHO, ChronoEcho.createAttributes());
	}

	// ---------------------------------------------------------------- timers

	/** A level-up: an echo is owed, unless one is already out there (or on its way): one echo per Chrono. */
	static void owe(ServerPlayer player) {
		ChronoMemory memory = ChronoMemory.of(player);
		if (hasEcho(player, memory)) {
			return;
		}
		memory.echoesDue.add(between(player.getRandom(), ECHO_DELAY_MIN, ECHO_DELAY_MAX));
	}

	/** How many of the player's echoes are about in {@code level} now. */
	public static int loadedIn(ServerPlayer player, ServerLevel level) {
		return level.getEntities(ECHO, e -> e.isAlive() && e.isEchoOf(player)).size();
	}

	/**
	 * (0.10.111) One more of the player's echoes, near them now: in the future the one-per-Chrono rule doesn't hold (up
	 * to {@code Future.ECHOES} stalk you at once), and those close behind you when you leave follow you home like any
	 * echo. Returns whether it came.
	 */
	public static boolean spawnFutureEcho(ServerPlayer player) {
		ChronoMemory memory = ChronoMemory.of(player);
		return spawnAt(player, memory, findSpot(player, SPAWN_MIN_DISTANCE, SPAWN_MAX_DISTANCE, true), false) != null;
	}

	/** Whether the player's one echo exists: owed, on its way back, blinked out of a Nether fight, out there (loaded or not). */
	static boolean hasEcho(ServerPlayer player, ChronoMemory memory) {
		return !memory.echoesDue.isEmpty() || !memory.returnsDue.isEmpty() || player.getAttached(NETHER_RETURN) != null
			|| outThere(player, memory);
	}

	/** (0.21.58) Whether the player's one echo is out there: the one their memory names (loaded or not), or any loaded. */
	private static boolean outThere(ServerPlayer player, ChronoMemory memory) {
		return memory.echo != null || loadedEcho(player);
	}

	/**
	 * (0.21.58) Every second from a loaded echo whose owner is online: whether it may stay. In the future any number may;
	 * elsewhere only the one their memory names (an echo turning up while none is named becomes it). Any other is a
	 * leftover (left behind in unloaded ground, an older save's pile) and fades.
	 */
	static boolean claims(ChronoEcho echo, ServerLevel level, ChronoMemory memory) {
		if (level.dimension() == com.jaymospowers.power.chrono.future.Future.FUTURE) {
			return true;
		}
		if (memory.echo == null) {
			memory.echo = echo.getUUID();
			return true;
		}
		return memory.echo.equals(echo.getUUID());
	}

	/**
	 * (0.21.58) An echo really ended (killed, shattered, blinked out, faded, discarded; not unloaded or moved): if it was
	 * its owner's one echo, it's theirs no longer. With them offline, noted in the overworld till they're back.
	 */
	static void ended(MinecraftServer server, @Nullable UUID owner, UUID echo) {
		if (owner == null) {
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player != null) {
			ChronoMemory memory = ChronoMemory.peek(player);
			if (memory != null && echo.equals(memory.echo)) {
				memory.echo = null;
			}
			return;
		}
		ServerLevel overworld = server.overworld();
		List<Ended> ended = new ArrayList<>(overworld.getAttachedOrElse(ENDED, List.of()));
		ended.add(new Ended(owner, echo));
		overworld.setAttached(ENDED, ended);
	}

	/** One of {@code owner}'s echoes broke ({@link #BROKEN}): it shattered while hunting them, or faded. */
	static void broke(MinecraftServer server, @Nullable UUID owner) {
		if (owner == null) {
			return;
		}
		ServerLevel overworld = server.overworld();
		Map<UUID, Integer> broken = new HashMap<>(overworld.getAttachedOrElse(BROKEN, Map.of()));
		broken.merge(owner, 1, Integer::sum);
		overworld.setAttached(BROKEN, broken);
	}

	/** How many of {@code owner}'s echoes have broken ({@link #BROKEN}). */
	public static int broken(MinecraftServer server, UUID owner) {
		return server.overworld().getAttachedOrElse(BROKEN, Map.<UUID, Integer>of()).getOrDefault(owner, 0);
	}

	/** The most echoes any one Chrono of this world has broken ({@link #BROKEN}), online or not. */
	public static int mostBroken(MinecraftServer server) {
		int most = 0;
		for (int n : server.overworld().getAttachedOrElse(BROKEN, Map.<UUID, Integer>of()).values()) {
			most = Math.max(most, n);
		}
		return most;
	}

	private static boolean loadedEcho(ServerPlayer player) {
		for (ServerLevel level : player.level().getServer().getAllLevels()) {
			if (!level.getEntities(ECHO, e -> e.isAlive() && e.isEchoOf(player)).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** Every tick for a Chrono player: count the timers down (survival only) and pick up orphans. */
	static void tick(ServerPlayer player, ChronoMemory memory) {
		if (player.tickCount % ORPHAN_CHECK_INTERVAL == 0) {
			adoptOrphans(player, memory);
		}
		if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
			return;
		}
		// one echo per Chrono: older saves may still owe several; only the first is kept
		while (memory.echoesDue.size() + memory.returnsDue.size() > 1 && !memory.echoesDue.isEmpty()) {
			memory.echoesDue.remove(memory.echoesDue.size() - 1);
		}
		countDown(player, memory, memory.echoesDue);
		countDown(player, memory, memory.returnsDue);
		netherReturn(player, memory);
	}

	/** A blinked-out Nether echo counts down while its owner is in the Nether, then appears around them, as hurt as it left. */
	private static void netherReturn(ServerPlayer player, ChronoMemory memory) {
		NetherReturn pending = player.getAttached(NETHER_RETURN);
		if (pending == null || !Stacked.in(player, Level.NETHER)) {
			return;
		}
		if (pending.bond() != memory.bond || outThere(player, memory)) {
			// a new bond: that echo is gone; (0.21.58) or another is already out there: one echo per Chrono
			player.removeAttached(NETHER_RETURN);
			return;
		}
		if (pending.ticks() > 1) {
			player.setAttached(NETHER_RETURN, new NetherReturn(pending.health(), pending.bond(), pending.ticks() - 1));
			return;
		}
		ChronoEcho echo = spawnAt(player, memory, findSpot(player, NETHER_SPAWN_MIN, NETHER_SPAWN_MAX, false), true);
		if (echo == null) {
			player.setAttached(NETHER_RETURN, new NetherReturn(pending.health(), pending.bond(), SPAWN_RETRY));
			return;
		}
		player.removeAttached(NETHER_RETURN);
		echo.returnWithHealth(pending.health());
		echo.setTarget(player);
	}

	private static void countDown(ServerPlayer player, ChronoMemory memory, List<Integer> timers) {
		for (int i = 0; i < timers.size(); i++) {
			int left = timers.get(i) - 1;
			if (left > 0) {
				timers.set(i, left);
			} else if (outThere(player, memory) || spawn(player, memory) != null) {
				// (one echo per Chrono: with one already out there, this one is dropped)
				timers.remove(i--);
			} else {
				timers.set(i, SPAWN_RETRY);
			}
		}
	}

	private static int between(RandomSource random, int min, int max) {
		return min + random.nextInt(max - min + 1);
	}

	/** An echo was hurt outside the Nether: it will be back, near its owner, wherever they are by then. */
	static void queueReturn(MinecraftServer server, @Nullable UUID owner, long bond) {
		if (owner == null) {
			return; // a summoned echo with no owner just breaks
		}
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		int ticks = between(RandomSource.create(), RETURN_DELAY_MIN, RETURN_DELAY_MAX);
		if (player != null) {
			ChronoMemory memory = ChronoMemory.peek(player);
			if (Powers.has(player, ChronoPower.INSTANCE) && memory != null && memory.bond == bond) {
				memory.returnsDue.add(ticks);
			}
			return;
		}
		ServerLevel overworld = server.overworld();
		List<Orphan> orphans = new ArrayList<>(overworld.getAttachedOrElse(ORPHANS, List.of()));
		orphans.add(new Orphan(owner, bond, ticks));
		overworld.setAttached(ORPHANS, orphans);
	}

	private static void adoptOrphans(ServerPlayer player, ChronoMemory memory) {
		ServerLevel overworld = player.level().getServer().overworld();
		List<Ended> ended = overworld.getAttached(ENDED);
		if (ended != null && ended.stream().anyMatch(e -> e.owner().equals(player.getUUID()))) {
			List<Ended> others = new ArrayList<>();
			for (Ended e : ended) {
				if (!e.owner().equals(player.getUUID())) {
					others.add(e);
				} else if (e.echo().equals(memory.echo)) {
					memory.echo = null;
				}
			}
			if (others.isEmpty()) {
				overworld.removeAttached(ENDED);
			} else {
				overworld.setAttached(ENDED, others);
			}
		}
		List<Orphan> orphans = overworld.getAttached(ORPHANS);
		if (orphans == null || orphans.stream().noneMatch(o -> o.owner().equals(player.getUUID()))) {
			return;
		}
		List<Orphan> rest = new ArrayList<>();
		for (Orphan orphan : orphans) {
			if (!orphan.owner().equals(player.getUUID())) {
				rest.add(orphan);
			} else if (orphan.bond() == memory.bond) {
				memory.returnsDue.add(orphan.ticks());
			}
		}
		if (rest.isEmpty()) {
			overworld.removeAttached(ORPHANS);
		} else {
			overworld.setAttached(ORPHANS, rest);
		}
	}

	// ---------------------------------------------------------------- spawning

	/** Spawns the player's echo near them, now (their one echo from now on). Returns null if there was nowhere to put it. */
	static @Nullable ChronoEcho spawn(ServerPlayer player, ChronoMemory memory) {
		return spawnAt(player, memory, findSpot(player, SPAWN_MIN_DISTANCE, SPAWN_MAX_DISTANCE, true), true);
	}

	/** {@code theirs}: it becomes the player's one echo (not for the future's extra stalkers). */
	private static @Nullable ChronoEcho spawnAt(ServerPlayer player, ChronoMemory memory, @Nullable BlockPos spot, boolean theirs) {
		ServerLevel level = player.level();
		if (spot == null) {
			return null;
		}
		ChronoEcho echo = ECHO.create(level, EntitySpawnReason.EVENT);
		if (echo == null) {
			return null;
		}
		Vec3 at = Vec3.atBottomCenterOf(spot);
		float yaw = (float) Math.toDegrees(Math.atan2(-(player.getX() - at.x), player.getZ() - at.z));
		echo.snapTo(at, yaw, 0.0F);
		echo.setYHeadRot(yaw);
		echo.bindTo(player, memory);
		if (!level.addFreshEntity(echo)) {
			return null;
		}
		if (theirs) {
			memory.echo = echo.getUUID(); // (any other of theirs left about fades when next loaded)
		}
		arriveFx(level, at);
		com.jaymospowers.power.nanite.seed.SeedServer.echoPour(echo);
		return echo;
	}

	/** A spot the echo fits on, {@code min}-{@code max} blocks from the player; out of their sight if {@code hide} can manage it. */
	static @Nullable BlockPos findSpot(ServerPlayer player, int min, int max, boolean hide) {
		ServerLevel level = player.level();
		RandomSource random = player.getRandom();
		BlockPos fallback = null;
		for (int attempt = 0; attempt < SPAWN_ATTEMPTS; attempt++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = min + random.nextDouble() * (max - min);
			int x = (int) Math.floor(player.getX() + Math.cos(angle) * distance);
			int z = (int) Math.floor(player.getZ() + Math.sin(angle) * distance);
			BlockPos ground = findGround(level, x, player.getBlockY(), z, SPAWN_VERTICAL_RANGE, ECHO);
			if (ground == null) {
				continue;
			}
			if (!hide || !inSight(player, ground)) {
				return ground;
			}
			if (fallback == null) {
				fallback = ground;
			}
		}
		return fallback;
	}

	/** Standing room for {@code type} at column x/z, searched outwards from height {@code y}. Null if there's none (or it isn't loaded). */
	static @Nullable BlockPos findGround(Level level, int x, int y, int z, int range, EntityType<?> type) {
		for (int k = 0; k <= range * 2; k++) {
			int dy = (k % 2 == 0) ? k / 2 : -(k + 1) / 2;
			BlockPos pos = new BlockPos(x, y + dy, z);
			if (!com.jaymospowers.core.Loaded.made(level, pos)) {
				return null;
			}
			BlockPos below = pos.below();
			BlockState floor = level.getBlockState(below);
			BlockState feet = level.getBlockState(pos);
			if (!floor.isFaceSturdy(level, below, Direction.UP) || !level.getFluidState(pos).isEmpty()
				|| !level.getFluidState(pos.above()).isEmpty() || feet.getBlock() instanceof BaseFireBlock) {
				continue;
			}
			if (level.noCollision(type.getDimensions().makeBoundingBox(x + 0.5, y + dy, z + 0.5))) {
				return pos;
			}
		}
		return null;
	}

	/** Roughly: would the player see something standing at {@code pos}? (in front of them, nothing in the way) */
	static boolean inSight(ServerPlayer player, BlockPos pos) {
		Vec3 eye = player.getEyePosition();
		Vec3 target = new Vec3(pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5);
		Vec3 to = target.subtract(eye).normalize();
		if (player.getLookAngle().dot(to) < VIEW_DOT) {
			return false;
		}
		return player.level().clip(new ClipContext(eye, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType()
			== HitResult.Type.MISS;
	}

	// ---------------------------------------------------------------- following and fading

	/**
	 * The player just changed dimension: echoes that were close behind them come along. (0.21.58) Into the future, all of
	 * them; anywhere else, only their one echo (or, with none named, the nearest, which becomes it): the future's extra
	 * stalkers stay there, and no pile follows anyone into the Nether.
	 */
	static void follow(ServerPlayer player, ServerLevel from, Vec3 fromPos) {
		List<ChronoEcho> close = new ArrayList<>(from.getEntities(ECHO,
			e -> e.isAlive() && e.isEchoOf(player) && e.position().distanceToSqr(fromPos) < FOLLOW_RANGE * FOLLOW_RANGE));
		if (player.level().dimension() != com.jaymospowers.power.chrono.future.Future.FUTURE) {
			ChronoMemory memory = ChronoMemory.of(player);
			close.sort(java.util.Comparator.comparingDouble(e -> e.position().distanceToSqr(fromPos)));
			if (memory.echo != null) {
				close.removeIf(e -> !e.getUUID().equals(memory.echo));
			} else if (!close.isEmpty()) {
				memory.echo = close.get(0).getUUID(); // (a cross-dimension move keeps its UUID)
			}
			while (close.size() > MAX_FOLLOWERS_HOME) {
				close.remove(close.size() - 1);
			}
		}
		for (ChronoEcho echo : close) {
			BlockPos spot = findSpot(player, FOLLOW_MIN_DISTANCE, FOLLOW_MAX_DISTANCE, false);
			Vec3 at = spot != null ? Vec3.atBottomCenterOf(spot) : player.position();
			fadeFx(from, echo);
			Entity moved = echo.teleport(new TeleportTransition(player.level(), at, Vec3.ZERO, echo.getYRot(), 0.0F, TeleportTransition.DO_NOTHING));
			if (moved != null) {
				arriveFx(player.level(), at);
				com.jaymospowers.power.nanite.seed.SeedServer.echoPour(moved);
			}
		}
	}

	/** The player lost Chrono: every loaded echo of theirs fades now (unloaded ones fade when next seen by the bond check). */
	static void fadeAll(ServerPlayer player) {
		for (ServerLevel level : player.level().getServer().getAllLevels()) {
			for (ChronoEcho echo : new ArrayList<>(level.getEntities(ECHO, e -> e.isEchoOf(player)))) {
				echo.fade(level);
			}
		}
	}

	/** Killed in the Nether: time collapses on it, for good. */
	static void collapse(ServerLevel level, ChronoEcho echo) {
		double x = echo.getX();
		double y = echo.getY() + 1.0;
		double z = echo.getZ();
		ChronoFx.particles(level, echo.ownerPlayer(), MagicFx.VOID, x, y, z, 80, 0.5, 0.9, 0.5, 0.3);
		ChronoFx.particles(level, echo.ownerPlayer(), ChronoEcho.SHARD, x, y, z, 60, 0.6, 1.0, 0.6, 0.0);
		ChronoFx.particles(level, echo.ownerPlayer(), ParticleTypes.SCULK_SOUL, x, y, z, 10, 0.4, 0.6, 0.4, 0.05);
		// a ring of light rushing inwards: the moment folding shut
		for (int i = 0; i < 32; i++) {
			double a = i / 32.0 * Math.PI * 2.0;
			double dx = Math.cos(a);
			double dz = Math.sin(a);
			ChronoFx.particles(level, echo.ownerPlayer(), MagicFx.LIGHT, x + dx * 3.0, y, z + dz * 3.0, 0, -dx, 0.0, -dz, 0.25);
		}
		level.playSound(null, x, y, z, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.5F, 0.5F);
		level.playSound(null, x, y, z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.2F, 0.5F);
		level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1.5F, 0.5F);
		level.playSound(null, x, y, z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.HOSTILE, 1.0F, 0.6F);
		level.playSound(null, x, y, z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.2F, 0.5F);
		UUID owner = echo.owner();
		ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
		if (player != null) {
			// (0.10.111) your echo ended for good: the way to the future opens for you
			com.jaymospowers.power.chrono.future.Future.echoSlain(player);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.chrono_echo_collapsed")
				.withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
			if (Stacked.in(echo, net.minecraft.world.level.Level.NETHER) && com.jaymospowers.core.Powers.has(player, ChronoPower.INSTANCE)
				&& com.jaymospowers.core.Fate.canCorrupt(player)) {
				unravel(level, echo, player);
			}
			if (player.level() != level || player.distanceToSqr(echo) > 32.0 * 32.0) {
				soundFor(player, SoundEvents.BELL_RESONATE, 0.5F, 0.5F);
			}
		}
	}

	/**
	 * Corruption: an echo destroyed for good in the Nether tears a hole in its owner's timeline. The moment rings out
	 * across the dimension, the owner's sky flickers (blindness, then darkness) and their power is corrupted.
	 */
	private static void unravel(ServerLevel level, ChronoEcho echo, ServerPlayer player) {
		double x = echo.getX();
		double y = echo.getY() + 1.0;
		double z = echo.getZ();
		ChronoFx.particles(level, player, ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 120, 1.2, 1.6, 1.2, 0.2);
		ChronoFx.particles(level, player, ParticleTypes.SONIC_BOOM, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
		ChronoFx.particles(level, player, MagicFx.VOID, player.getX(), player.getY() + 1.0, player.getZ(), 120, 0.6, 1.2, 0.6, 0.6);
		level.playSound(null, x, y, z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2.0F, 0.5F);
		level.playSound(null, x, y, z, SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 1.5F, 0.6F);
		com.jaymospowers.core.Shakes.around(level, new net.minecraft.world.phys.Vec3(x, y, z), 24.0, 1.8F);
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 30, 0), player);
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 140, 0), player);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.chrono_echo_unravelled").withStyle(ChatFormatting.DARK_PURPLE));
		com.jaymospowers.core.Fate.corrupt(player);
	}

	private static net.minecraft.world.entity.player.@Nullable Player owner(Entity echo) {
		return echo instanceof ChronoEcho chronoEcho ? chronoEcho.ownerPlayer() : null;
	}

	static void shatterFx(ServerLevel level, Entity echo) {
		double x = echo.getX();
		double y = echo.getY() + 1.0;
		double z = echo.getZ();
		ChronoFx.particles(level, owner(echo), ChronoEcho.SHARD, x, y, z, 40, 0.4, 0.8, 0.4, 0.0);
		ChronoFx.particles(level, owner(echo), ChronoEcho.SHARD_GREY, x, y, z, 20, 0.5, 0.9, 0.5, 0.0);
		ChronoFx.particles(level, owner(echo), MagicFx.CRACKLE, x, y, z, 16, 0.4, 0.7, 0.4, 0.15);
		ChronoFx.particles(level, owner(echo), MagicFx.LIGHT, x, y, z, 8, 0.3, 0.6, 0.3, 0.12);
		level.playSound(null, x, y, z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.0F, 1.4F);
		level.playSound(null, x, y, z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 1.0F, 0.6F);
		level.playSound(null, x, y, z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 0.8F, 0.6F);
	}

	static void fadeFx(ServerLevel level, Entity echo) {
		double x = echo.getX();
		double y = echo.getY() + 1.0;
		double z = echo.getZ();
		ChronoFx.particles(level, owner(echo), ChronoEcho.SHARD_GREY, x, y, z, 24, 0.35, 0.8, 0.35, 0.0);
		ChronoFx.particles(level, owner(echo), MagicFx.VOID, x, y, z, 12, 0.3, 0.6, 0.3, 0.05);
		level.playSound(null, x, y, z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 0.5F, 1.6F);
	}

	static void arriveFx(ServerLevel level, Vec3 at) {
		ChronoFx.particles(level, ChronoFx.PLAIN, MagicFx.VOID, at.x, at.y + 1.0, at.z, 30, 0.3, 0.8, 0.3, 0.1);
		ChronoFx.particles(level, ChronoFx.PLAIN, ChronoEcho.SHARD, at.x, at.y + 1.0, at.z, 16, 0.3, 0.8, 0.3, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 0.6F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.COMPARATOR_CLICK, SoundSource.HOSTILE, 0.5F, 0.7F);
	}

	/** A sound only {@code player} hears, at their position. */
	static void soundFor(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), SoundSource.HOSTILE,
			player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
	}
}
