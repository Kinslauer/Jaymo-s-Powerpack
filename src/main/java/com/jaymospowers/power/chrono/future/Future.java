package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.Guttering;
import com.jaymospowers.past.PastVisits;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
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
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Chronokinesis's leap into the future: a lifetime on, the world is a ruined city overrun by feral dead
 * ({@code jaymospowers:future}, Mosslorn, built from a downloaded city map; see {@link LosPerrito}).
 * <ul>
 * <li>Sneak+B (Fast Forward), for any Chrono user past the starter who has killed their echo for good (in the Nether,
 * since 0.10.111; {@link #ECHO_SLAIN}): a 3 s wind-up of rewind and spilling motes ({@link FutureWindUp}), then you
 * and every living thing inside the motes leap to the future. Sneak+B there brings you (and everything in your motes)
 * back to where you left. {@code /future go} still takes players within {@link #COMPANION_RADIUS} at once.</li>
 * <li>There's no other way home: only a Chrono's leap back, or dying (you wake at your own spawn as usual). Anyone
 * who goes forward without a Chrono stays until they die. A life story's "lost in time" newcomer ({@link #strand}) is
 * the exception: they stay until they leave by their own leap, and dying only wakes them in the future again
 * ({@link #STRANDED}).</li>
 * <li>The first leap on a server fetches the city ({@link LosPerrito}); until it's in place, the leap only says the
 * future is forming ({@code /future status} shows how far along it is).</li>
 * <li>A Chrono in the future is stalked by up to {@link #ECHOES} of their echoes at once, each armed with a modern gun;
 * there they can be killed. Those close behind you when you leave come home with you. TaCZ's modern guns are only
 * found in the future (in no creative tab or JEI), but one you bring back is yours.</li>
 * </ul>
 * It is always night there (the {@code jaymospowers:future_night} timeline). Arrival square: {@link FutureStart}.
 * Ruins: {@link FutureRuins}. The city beyond the island: {@link FutureCities}. The dead: {@link FutureFerals}. Androids and mechs: {@link FutureMachines}. Guns: {@link FutureGuns}.
 */
public final class Future {
	public static final ResourceKey<Level> FUTURE = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("future"));
	/** Who comes along: every player this close to the one leaping. */
	static final double COMPANION_RADIUS = 4.0;
	/** Fast Forward's own recharge (a minute; it doesn't touch Time Bloom's). */
	static final int LEAP_COOLDOWN = 1200;
	/** In the future, a Chrono with room for another echo has one turn up this long after (30-90 s of survival play); checked this often. */
	static final int ECHO_DUE_MIN = 600, ECHO_DUE_MAX = 1800, ECHO_CHECK = 100;
	/** At most this many of one Chrono's echoes stalk them in the future at once (one, anywhere else). */
	static final int ECHOES = 4;

	/** Where to send someone when they come back. */
	public record Return(ResourceKey<Level> dimension, Vec3 pos, float yaw, float pitch) {
		public static final Codec<Return> CODEC = RecordCodecBuilder.create(i -> i.group(
			ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Return::dimension),
			Vec3.CODEC.fieldOf("pos").forGetter(Return::pos),
			Codec.FLOAT.fieldOf("yaw").forGetter(Return::yaw),
			Codec.FLOAT.fieldOf("pitch").forGetter(Return::pitch)
		).apply(i, Return::new));
	}

	/** Where the player left from. */
	public static final AttachmentType<Return> RETURN = AttachmentRegistry.create(JaymosPowers.id("future_return"),
		builder -> builder.persistent(Return.CODEC).copyOnDeath());
	/**
	 * Has this player ended their echo for good (killed it in the Nether or the future)? Fast Forward needs it. Synced so
	 * a starter's client lets sneak+B through in the future ({@link #wakesEarly}).
	 */
	public static final AttachmentType<Boolean> ECHO_SLAIN = AttachmentRegistry.create(JaymosPowers.id("future_echo_slain"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath()
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.targetOnly()));
	/** Has this player been told whose city this is? */
	public static final AttachmentType<Boolean> CREDITED = AttachmentRegistry.create(JaymosPowers.id("future_credited"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/** On an item frame in the future: its map art has been moved to the city's map ids (or it came empty). */
	public static final AttachmentType<Boolean> FRAME_FIXED = AttachmentRegistry.create(JaymosPowers.id("future_frame"),
		builder -> builder.persistent(Codec.BOOL));

	/**
	 * (0.17.8) A life story's "lost in time" newcomer waiting for the future to finish forming (Andy: "Always wait for the
	 * future if you get this start"): where they're held, unhurt and still, until it's in place and they're sent.
	 */
	public static final AttachmentType<net.minecraft.core.BlockPos> WAITING = AttachmentRegistry.create(JaymosPowers.id("future_waiting"),
		builder -> builder.persistent(net.minecraft.core.BlockPos.CODEC).copyOnDeath());
	/**
	 * (0.17.192) Andy: "The chrono start should also respawn in the future until they escape, no more death to leave." A
	 * "lost in time" newcomer ({@link #strand}) is stranded until they leave by their own leap ({@link #goBack}): until then
	 * dying wakes them in the future again ({@link #respawned}), never at their overworld spawn. Kept through death.
	 */
	public static final AttachmentType<Boolean> STRANDED = AttachmentRegistry.create(JaymosPowers.id("future_stranded"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/** How often a waiting newcomer is checked on and told how far along the future is (ticks). */
	static final int WAIT_CHECK = 20;
	/**
	 * (Tiv: every player's start their own) A lost-in-time newcomer whose arrival square is someone else's start lands on a
	 * street round it: looked for this many blocks further out each ring, out to this far, at this many points a ring, no more
	 * than this many blocks above or below the square.
	 */
	static final int ARRIVAL_FREE_STEP = 16, ARRIVAL_FREE_MAX = 96, ARRIVAL_FREE_POINTS = 12, ARRIVAL_FREE_RISE = 4;
	/** (Tiv) A waiting newcomer's check of which arrival spots are free (Kingdoms'), till they're sent. Not saved: a restart sends them to the square. */
	private static final Map<UUID, java.util.function.BiPredicate<ServerLevel, net.minecraft.core.BlockPos>> STORY_FREE = new HashMap<>();

	private static final Map<UUID, Long> READY_AT = new HashMap<>();
	/** When each Chrono in the future (with room for one) has their next echo turn up. */
	private static final Map<UUID, Long> ECHO_DUE = new HashMap<>();

	private Future() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(LosPerrito::swapIfAsked);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			LosPerrito.load(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LosPerrito.stop();
			READY_AT.clear();
			ECHO_DUE.clear();
			FutureWindUp.clear();
			STORY_FREE.clear();
			FutureRuins.clear();
		});
		ServerChunkEvents.CHUNK_LOAD.register(FutureRuins::onLoad);
		ServerEntityEvents.ENTITY_LOAD.register(Future::onEntityLoad);
		ServerPlayerEvents.AFTER_RESPAWN.register(Future::respawned);
		ServerTickEvents.END_SERVER_TICK.register(FutureRuins::tick);
		ServerTickEvents.END_SERVER_TICK.register(FutureFerals::tick);
		ServerTickEvents.END_SERVER_TICK.register(Future::echoes);
		ServerTickEvents.END_SERVER_TICK.register(FutureWindUp::tick);
		ServerTickEvents.END_SERVER_TICK.register(Future::waiting);
		ServerTickEvents.END_SERVER_TICK.register(FutureStart::tick);
		FutureWindUp.init();
		FutureGuns.init();
		FutureItems.init();
		FutureFlashlights.init();
		FutureMachines.init();
		FutureOmens.init();
		FutureRigs.init();
		MawHoldouts.init();
		FutureCars.init();
		FutureOmenPilots.init();
		FutureTroopers.init();
		FutureSurvivors.init();
		FutureRoofs.init();
		FutureStreets.init();
		FutureRaids.init();
		FutureCampLife.init();
		FutureWakeups.init();
		FutureAndroids.init();
		TinkererWorkshop.init();
		FutureSurvivorMachines.init();
		StrikeTeams.init();
		FutureCities.init();
		FutureStrand.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
	}

	// ---------------------------------------------------------------- the leap

	/** Sneak+B: wind up a leap into the future, or back from it, for everyone inside the motes; again while winding, let it go. */
	public static void leap(ServerPlayer player) {
		// winding up already: Sneak+B again lets it go, with no recharge spent
		if (FutureWindUp.winding(player)) {
			FutureWindUp.cancel(player);
			return;
		}
		// (not from inside a wormhole's film: that trip lands by itself)
		if (!com.jaymospowers.power.chrono.ChronoWormhole.inTrip(player) && allowed(player)) {
			// 3 s of rewind and spilling motes, then everyone inside them leaps ({@link FutureWindUp})
			FutureWindUp.start(player);
		}
	}

	/** Starts {@code leader}'s leap recharge from {@code now}. */
	static void recharge(ServerPlayer leader, long now) {
		READY_AT.put(leader.getUUID(), now + LEAP_COOLDOWN);
	}

	/**
	 * Whether {@code player} could leap at all, with nothing said and nothing started: in the future (where a leap brings
	 * you home), or with their echo slain. The wormhole only tears open for someone who can ({@code ChronoWormhole}).
	 */
	public static boolean mayLeap(ServerPlayer player) {
		return player.level().dimension() == FUTURE || Boolean.TRUE.equals(player.getAttached(ECHO_SLAIN)) && !PastVisits.in(player) && !Guttering.in(player);
	}

	/**
	 * The wormhole's way into {@link #leap}: the same rules (recharge, echo slain, the city in place), told to the player
	 * as they are for Sneak+B. True if the leap would go now; nothing has moved yet.
	 */
	public static boolean allowed(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		long now = server.getTickCount();
		long ready = READY_AT.getOrDefault(player.getUUID(), 0L);
		if (now < ready) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.recharging", (ready - now + 19) / 20)
				.withStyle(ChatFormatting.GOLD));
			return false;
		}
		if (player.level().dimension() != FUTURE && !Boolean.TRUE.equals(player.getAttached(ECHO_SLAIN))) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.echo_first").withStyle(ChatFormatting.GOLD));
			return false;
		}
		return player.level().dimension() == FUTURE || ready(player);
	}

	/**
	 * The wormhole's arrival: {@code going} (the runner and those who ran in close behind) leap together, forward into the
	 * future or, from it, home, and the runner's recharge starts. Call {@link #allowed} first.
	 */
	public static void go(ServerPlayer leader, List<ServerPlayer> going) {
		long now = leader.level().getServer().getTickCount();
		ServerLevel origin = leader.level();
		if (origin.dimension() == FUTURE) {
			for (ServerPlayer other : going) {
				goBack(other);
			}
		} else {
			for (int i = 0; i < going.size(); i++) {
				goForward(going.get(i), i, going.size());
			}
		}
		if (leader.level() != origin) {
			com.jaymospowers.power.zfighter.incursion.Footprint.leave(leader, com.jaymospowers.power.zfighter.incursion.Footprint.Kind.WORMHOLE);
		}
		READY_AT.put(leader.getUUID(), now + LEAP_COOLDOWN);
	}

	/** Shows {@code player}, on their way through the wormhole, where {@link #go} is about to put them. */
	public static void glimpse(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (player.level().dimension() != FUTURE) {
			ServerLevel future = server.getLevel(FUTURE);
			if (future != null) {
				com.jaymospowers.power.chrono.ChronoGlimpse.show(player, future, new Vec3(LosPerrito.spawnX() + 0.5, 0.0, LosPerrito.spawnZ() + 0.5), true, 180.0F);
			}
			return;
		}
		Return back = player.getAttached(RETURN);
		ServerLevel to = back != null ? server.getLevel(back.dimension()) : null;
		if (to == null || to.dimension() == FUTURE) {
			ServerLevel home = server.overworld();
			com.jaymospowers.power.chrono.ChronoGlimpse.show(player, home, Vec3.atBottomCenterOf(home.getRespawnData().pos()), false, player.getYRot());
		} else {
			com.jaymospowers.power.chrono.ChronoGlimpse.show(player, to, back.pos(), false, back.yaw());
		}
	}

	/**
	 * (0.17.8) Jaymo's Kingdoms (a life story's "lost in time" start, by reflection): {@code player} wakes alone in the
	 * future's arrival square, with no way home but a Chrono's leap back. Dying doesn't take them out: they wake in the
	 * future again ({@link #STRANDED}, {@link #respawned}) until they leave by their own leap. If the future isn't in place yet, its download is started and they wait for it where they stand,
	 * unhurt and held still ({@link #WAITING}), and go the moment it's ready. Always true: they're sent, or on their way.
	 */
	public static boolean strand(ServerPlayer player) {
		return strand(player, (level, at) -> true);
	}

	/**
	 * The same, (Tiv) arriving where {@code free} says nobody else's start was: the square, else a street round it
	 * ({@link #freeArrival}). Asked when they're sent, so a wait for the future sees the starts made meanwhile.
	 */
	public static boolean strand(ServerPlayer player, java.util.function.BiPredicate<ServerLevel, net.minecraft.core.BlockPos> free) {
		player.setAttached(STRANDED, true);
		if (sendable(player.level().getServer())) {
			goForward(player, 0, 1, free);
			return true;
		}
		STORY_FREE.put(player.getUUID(), free);
		player.setAttached(WAITING, player.blockPosition());
		player.setPermanentlyInvulnerable(true);
		return true;
	}

	/**
	 * A stranded player's death ({@link #STRANDED}): they wake in the future again, at the arrival square, unless a bed or
	 * anchor they set there already put them back in it. If the future isn't in place (a world that lost it), they wait for it
	 * as a newcomer does. Anyone else's death is as usual.
	 */
	private static void respawned(ServerPlayer oldPlayer, ServerPlayer player, boolean alive) {
		if (alive || !Boolean.TRUE.equals(player.getAttached(STRANDED)) || player.level().dimension() == FUTURE) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		if (!sendable(server)) {
			player.setAttached(WAITING, player.blockPosition());
			player.setPermanentlyInvulnerable(true);
			return;
		}
		ServerLevel future = server.getLevel(FUTURE);
		if (future.players().isEmpty()) {
			FutureStart.restore(future);
		}
		Vec3 at = arrival(future, 0, 1);
		burst(player.level(), player.position());
		player.teleportTo(future, at.x, at.y, at.z, Set.of(), 180.0F, 0.0F, true);
		burst(future, player.position());
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.woke_again").withStyle(ChatFormatting.GOLD));
	}

	/**
	 * (Tiv) The arrival square if {@code free} says it's nobody else's start, else the nearest street round it that is (rings
	 * {@link #ARRIVAL_FREE_STEP} apart, near the square's height, room to stand); the square with none.
	 */
	private static Vec3 freeArrival(ServerLevel future, java.util.function.BiPredicate<ServerLevel, net.minecraft.core.BlockPos> free) {
		Vec3 square = arrival(future, 0, 1);
		if (free.test(future, net.minecraft.core.BlockPos.containing(square))) {
			return square;
		}
		for (int r = ARRIVAL_FREE_STEP; r <= ARRIVAL_FREE_MAX; r += ARRIVAL_FREE_STEP) {
			for (int k = 0; k < ARRIVAL_FREE_POINTS; k++) {
				double angle = Math.PI * 2.0 * k / ARRIVAL_FREE_POINTS;
				int x = LosPerrito.spawnX() + (int) Math.round(Math.cos(angle) * r), z = LosPerrito.spawnZ() + (int) Math.round(Math.sin(angle) * r);
				if (!free.test(future, new net.minecraft.core.BlockPos(x, 0, z))) {
					continue;
				}
				if (!com.jaymospowers.core.Loaded.made(future, x, z)) {
					continue;
				}
				int y = future.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				net.minecraft.core.BlockPos feet = new net.minecraft.core.BlockPos(x, y, z);
				if (Math.abs(y - square.y) <= ARRIVAL_FREE_RISE && future.getBlockState(feet.below()).isFaceSturdy(future, feet.below(), net.minecraft.core.Direction.UP)
					&& future.getBlockState(feet.below()).getFluidState().isEmpty() && future.getBlockState(feet).isAir() && future.getBlockState(feet.above()).isAir()) {
					return new Vec3(x + 0.5, y, z + 0.5);
				}
			}
		}
		return square;
	}

	/** Where the {@code index}th of {@code of} newcomers stands in the arrival square. */
	private static Vec3 arrival(ServerLevel future, int index, int of) {
		double angle = of <= 1 ? 0.0 : Math.PI * 2.0 * index / of;
		double radius = of <= 1 ? 0.0 : 1.5;
		int x = LosPerrito.spawnX() + (int) Math.round(Math.cos(angle) * radius);
		int z = LosPerrito.spawnZ() + (int) Math.round(Math.sin(angle) * radius);
		future.getChunk(x >> 4, z >> 4);
		int y = future.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		return new Vec3(x + 0.5, y, z + 0.5);
	}

	/** Whether the future is in place to be sent to (if not and nothing's fetching it, the fetch is started). */
	private static boolean sendable(MinecraftServer server) {
		LosPerrito.Stage stage = LosPerrito.stage();
		if (stage == LosPerrito.Stage.READY && server.getLevel(FUTURE) != null) {
			return true;
		}
		if (stage == LosPerrito.Stage.IDLE || stage == LosPerrito.Stage.FAILED) {
			LosPerrito.begin(server);
		}
		return false;
	}

	/** Lost-in-time newcomers waiting on the future: held where they stand, told how far along it is, sent once it's there. */
	private static void waiting(MinecraftServer server) {
		if (server.getTickCount() % WAIT_CHECK != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			net.minecraft.core.BlockPos hold = player.getAttached(WAITING);
			if (hold == null) {
				continue;
			}
			if (sendable(server)) {
				player.removeAttached(WAITING);
				player.setPermanentlyInvulnerable(false);
				goForward(player, 0, 1, STORY_FREE.remove(player.getUUID()));
				continue;
			}
			// the city couldn't be fetched and won't be tried again by itself: they're let go, and told
			if (LosPerrito.gaveUp()) {
				player.removeAttached(WAITING);
				player.setPermanentlyInvulnerable(false);
				STORY_FREE.remove(player.getUUID());
				player.sendSystemMessage(Component.translatable("message.jaymospowers.future.failed").withStyle(ChatFormatting.RED));
				continue;
			}
			if (player.blockPosition().distManhattan(hold) > 1) {
				player.teleportTo(player.level(), hold.getX() + 0.5, hold.getY(), hold.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
			}
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.waiting", LosPerrito.percent()).withStyle(ChatFormatting.GOLD));
		}
	}

	/** From {@code ChronoEchoes.collapse}: the player's echo died for good. */
	public static void echoSlain(ServerPlayer player) {
		if (!Boolean.TRUE.equals(player.getAttached(ECHO_SLAIN))) {
			player.setAttached(ECHO_SLAIN, true);
			if (com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.chrono.ChronoPower.INSTANCE)) {
				boolean woken = com.jaymospowers.core.Mastery.starterOnly(player) && player.level().dimension() == FUTURE;
				player.sendSystemMessage(Component.translatable(woken ? "message.jaymospowers.future.woken" : "message.jaymospowers.future.unlocked")
					.withStyle(ChatFormatting.GOLD));
			}
		}
	}

	/**
	 * (0.17.72) Andy: "killing an echo wakes him up". A starter Chrono stranded in the future (the life story's lost in
	 * time start) can't use sneak+B till his next ability unlocks, unless he has killed one of his echoes: then sneak+B
	 * takes him home. Only from the future; leaping forward still waits for the unlock.
	 */
	public static boolean wakesEarly(net.minecraft.world.entity.player.Player player) {
		return player.level().dimension() == FUTURE && Boolean.TRUE.equals(player.getAttached(ECHO_SLAIN));
	}

	/**
	 * Every few seconds: a Chrono in the future is stalked by their echoes, armed, up to {@link #ECHOES} at once; while
	 * there are fewer, another turns up {@link #ECHO_DUE_MIN}-{@link #ECHO_DUE_MAX} ticks after the last check found room.
	 */
	static void echoes(MinecraftServer server) {
		ServerLevel future = server.getLevel(FUTURE);
		if (future == null || server.getTickCount() % ECHO_CHECK != 0) {
			return;
		}
		long now = server.getTickCount();
		for (ServerPlayer player : future.players()) {
			if (!com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.chrono.ChronoPower.INSTANCE)
				|| !player.isAlive() || player.isCreative() || player.isSpectator()
				|| com.jaymospowers.power.chrono.ChronoEchoes.loadedIn(player, future) >= ECHOES) {
				ECHO_DUE.remove(player.getUUID());
				continue;
			}
			Long due = ECHO_DUE.get(player.getUUID());
			if (due == null) {
				ECHO_DUE.put(player.getUUID(), now + ECHO_DUE_MIN + player.getRandom().nextInt(ECHO_DUE_MAX - ECHO_DUE_MIN + 1));
			} else if (now >= due && com.jaymospowers.power.chrono.ChronoEchoes.spawnFutureEcho(player)) {
				ECHO_DUE.remove(player.getUUID());
			}
		}
	}

	/** Is the city in place? If not, start it coming; all anyone is told is that the future is forming. */
	static boolean ready(ServerPlayer player) {
		switch (LosPerrito.stage()) {
			case READY -> {
				return player.level().getServer().getLevel(FUTURE) != null;
			}
			case IDLE, FAILED -> {
				LosPerrito.begin(player.level().getServer());
				forming(player);
			}
			case DOWNLOADING, UNPACKING -> forming(player);
		}
		return false;
	}

	private static void forming(ServerPlayer player) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.forming").withStyle(ChatFormatting.GOLD));
	}

	private static List<ServerPlayer> companions(ServerPlayer player) {
		List<ServerPlayer> list = new ArrayList<>();
		list.add(player);
		for (ServerPlayer other : player.level().getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox().inflate(COMPANION_RADIUS))) {
			if (other != player && other.isAlive() && !other.isSpectator() && !com.jaymospowers.power.chrono.ChronoWormhole.inTrip(other)) {
				list.add(other);
			}
		}
		return list;
	}

	/** Whether the city's in place for {@code player} to go to; if it isn't, they're told how far along it is. */
	public static boolean stands(ServerPlayer player) {
		return ready(player);
	}

	/** {@code player} goes through a gate to the city ({@code past.PastVisits}), or, there, through one back to where they came from. */
	public static void through(ServerPlayer player) {
		if (player.level().dimension() == FUTURE) {
			goBack(player);
		} else {
			goForward(player, 0, 1);
		}
	}

	static void goForward(ServerPlayer player, int index, int of) {
		goForward(player, index, of, null);
	}

	/** The same; {@code free}: (Tiv, a lost-in-time newcomer's) which arrival spots are nobody else's start (null: the square as usual). */
	private static void goForward(ServerPlayer player, int index, int of,
		java.util.function.@Nullable BiPredicate<ServerLevel, net.minecraft.core.BlockPos> free) {
		MinecraftServer server = player.level().getServer();
		ServerLevel future = server.getLevel(FUTURE);
		if (future == null) {
			return;
		}
		ServerLevel from = player.level();
		if (player.isPassenger()) {
			player.stopRiding();
		}
		player.setAttached(RETURN, new Return(from.dimension(), player.position(), player.getYRot(), player.getXRot()));
		if (future.players().isEmpty()) {
			FutureStart.restore(future);
		}
		burst(from, player.position());
		Vec3 at = free == null ? arrival(future, index, of) : freeArrival(future, free);
		player.teleportTo(future, at.x, at.y, at.z, Set.of(), 180.0F, 0.0F, true);
		burst(future, player.position());
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.arrived").withStyle(ChatFormatting.GOLD));
		if (!Boolean.TRUE.equals(player.getAttached(CREDITED))) {
			player.setAttached(CREDITED, true);
			LosPerrito.CityMap city = LosPerrito.map();
			player.sendSystemMessage(Component.translatable(city.creditKey())
				.withStyle(style -> style.withColor(ChatFormatting.GRAY).withClickEvent(new ClickEvent.OpenUrl(java.net.URI.create(city.creditUrl())))));
		}
	}

	/** Back to where they left from (or the world spawn if that's gone). */
	static void goBack(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Return back = player.getAttached(RETURN);
		ServerLevel to = back != null ? server.getLevel(back.dimension()) : null;
		Vec3 at;
		float yaw = player.getYRot();
		float pitch = player.getXRot();
		if (to == null || to.dimension() == FUTURE) {
			to = server.overworld();
			at = Vec3.atBottomCenterOf(to.getRespawnData().pos());
		} else {
			at = back.pos();
			yaw = back.yaw();
			pitch = back.pitch();
		}
		if (player.isPassenger()) {
			player.stopRiding();
		}
		burst(player.level(), player.position());
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), yaw, pitch, true);
		player.removeAttached(RETURN);
		player.removeAttached(STRANDED);
		burst(to, at);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.future.returned").withStyle(ChatFormatting.GOLD));
	}

	static void burst(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1.0, at.z, 40, 0.4, 0.9, 0.4, 0.05);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1.0, at.z, 30, 0.3, 0.8, 0.3, 0.06);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_TELEPORT, SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	// ---------------------------------------------------------------- the city's map art

	/** The city's billboards and posters are maps; their ids are moved up past the world's own (see {@link LosPerrito}). */
	private static void onEntityLoad(Entity entity, ServerLevel level) {
		if (level.dimension() == FUTURE && unwanted(entity)) {
			// only the dead walk the future: no spiders, zombified villagers, camels, or husks but the hordes' own
			entity.discard();
			return;
		}
		if (level.dimension() != FUTURE || !(entity instanceof ItemFrame frame) || Boolean.TRUE.equals(frame.getAttached(FRAME_FIXED))) {
			return;
		}
		frame.setAttached(FRAME_FIXED, true);
		ItemStack held = frame.getItem();
		MapId id = held.get(DataComponents.MAP_ID);
		if (id != null && LosPerrito.mapOffset() > 0) {
			ItemStack moved = held.copy();
			moved.set(DataComponents.MAP_ID, new MapId(id.id() + LosPerrito.mapOffset()));
			frame.setItem(moved, false);
		}
	}

	/**
	 * What never turns up in the future: spiders and cave spiders (any mod's spider too, Stormie's Spiders' kinds among
	 * them), husks other than the hordes' own ({@link FutureFerals}), zombified villagers, and camels (the husks' camels
	 * included).
	 */
	static boolean unwanted(Entity entity) {
		String path = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
		// (the survivors' Butterfingers walkers, the Spider Quads, are machines, not spiders)
		boolean machine = com.jaymospowers.compat.ButterfingersFuture.NAMESPACE.equals(
			net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace());
		return entity instanceof net.minecraft.world.entity.monster.spider.Spider || path.contains("spider") && !machine
			|| entity instanceof net.minecraft.world.entity.monster.zombie.Husk && !entity.entityTags().contains(FutureFerals.TAG)
			|| entity instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager
			|| entity instanceof net.minecraft.world.entity.animal.camel.Camel || path.contains("camel");
	}

	// ---------------------------------------------------------------- testing

	/**
	 * {@code /future go} (you and those near you, Chrono or not), {@code /future back}, {@code /future fetch} (start
	 * fetching the city now; works from the console), {@code /future status}, {@code /future start save [radius]} and
	 * {@code /future start clear} ({@link FutureStart}) (gamemasters only).
	 */
	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("future")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("go").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (player.level().dimension() == FUTURE || !ready(player)) {
					return 0;
				}
				List<ServerPlayer> going = companions(player);
				for (int i = 0; i < going.size(); i++) {
					goForward(going.get(i), i, going.size());
				}
				return going.size();
			}))
			.then(Commands.literal("back").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (player.level().dimension() != FUTURE) {
					return 0;
				}
				goBack(player);
				return 1;
			}))
			.then(Commands.literal("fetch").executes(c -> {
				// from the console too: get the city in place before anyone leaps
				LosPerrito.begin(c.getSource().getServer(), true);
				c.getSource().sendSuccess(() -> Component.literal(LosPerrito.map().name() + ": " + LosPerrito.stage()), false);
				return 1;
			}))
			.then(Commands.literal("swap").executes(c -> {
				// an old world's future, built from an earlier map, is rebuilt from the newest at the next start
				try {
					boolean asked = LosPerrito.requestSwap(c.getSource().getServer());
					c.getSource().sendSuccess(() -> Component.literal(asked
						? "The future will be rebuilt from " + LosPerrito.NEWEST.name() + " at the next server start. Everything built or left there goes."
						: "The future is already built from " + LosPerrito.NEWEST.name() + "."), true);
					return asked ? 1 : 0;
				} catch (java.io.IOException e) {
					c.getSource().sendFailure(Component.literal("Couldn't ask for it: " + e.getMessage()));
					return 0;
				}
			}))
			.then(Commands.literal("start")
				.then(Commands.literal("save")
					.executes(c -> saveStart(c.getSource(), FutureStart.RADIUS))
					.then(Commands.argument("radius", IntegerArgumentType.integer(FutureStart.MIN_RADIUS, FutureStart.MAX_RADIUS))
						.executes(c -> saveStart(c.getSource(), IntegerArgumentType.getInteger(c, "radius")))))
				.then(Commands.literal("clear").executes(c -> {
					ServerLevel future = c.getSource().getServer().getLevel(FUTURE);
					try {
						boolean had = future != null && FutureStart.clear(future);
						c.getSource().sendSuccess(() -> Component.literal(had ? "Forgot the saved arrival square." : "No arrival square was saved."), true);
						return had ? 1 : 0;
					} catch (java.io.IOException e) {
						c.getSource().sendFailure(Component.literal("Couldn't delete it: " + e.getMessage()));
						return 0;
					}
				})))
			.then(Commands.literal("status").executes(c -> {
				String failure = LosPerrito.failure();
				c.getSource().sendSuccess(() -> Component.literal(LosPerrito.map().name() + ": " + LosPerrito.stage() + " " + LosPerrito.percent() + "%"
					+ (failure.isEmpty() ? "" : " (" + failure + ")") + ", map offset " + LosPerrito.mapOffset()), false);
				return 1;
			})));
	}

	private static int saveStart(CommandSourceStack source, int radius) {
		ServerLevel future = source.getServer().getLevel(FUTURE);
		if (future == null || LosPerrito.stage() != LosPerrito.Stage.READY) {
			source.sendFailure(Component.literal("The future isn't in place yet."));
			return 0;
		}
		try {
			int blocks = FutureStart.save(future, radius);
			source.sendSuccess(() -> Component.literal("Saved the arrival square (" + (radius * 2 + 1) + " blocks across, " + blocks
				+ " blocks). It's put back like this whenever someone leaps into an empty future."), true);
			return 1;
		} catch (java.io.IOException e) {
			source.sendFailure(Component.literal("Couldn't save it: " + e.getMessage()));
			return 0;
		}
	}
}
