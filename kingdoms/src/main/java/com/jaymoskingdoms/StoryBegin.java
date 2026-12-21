package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): "I'd also like a button that says 'Begin Journey' before you leave the starting story screen. that way
 * players who step away for it to load dont come back dead." And, of a start whose place is far off: keep them on the
 * loading screen as long as it takes, and "after 2m of wait, a 'skip load' button should appear asking if they want to skip
 * the wait and wild spawn instead".
 * <p>
 * Once a life story has put a player at their start ({@link LifeStory}), they stay behind the loading screen, held where
 * they woke and unharmed, until they press Begin Journey; what the start lays on them (half-frozen, poisoned, the slow fall
 * from the sky, the arrival's grace) is put aside and laid on only then, so none of it runs out while they're away. While a
 * start waits for its land, the screen offers to skip the wait ({@link Wait}): at once when nowhere could be found for it at
 * all, else after {@link #SKIP_AFTER_MS}.
 */
public final class StoryBegin {
	/** The loading screen's line once the land is ready and the Begin Journey button is up. */
	public static final String READY = "gui.jaymoskingdoms.story.hold.ready";
	/** How long a start's wait runs before the skip load button comes up (ms; real time, as the server runs slow while land is made). */
	public static final long SKIP_AFTER_MS = 120_000L;
	/** A skip asked for this much sooner than that is still taken (the client's clock and the server's start a moment apart). */
	static final long SKIP_SLACK_MS = 10_000L;
	/** How far a held player may drift from where they woke before they're put back (blocks). */
	static final double DRIFT = 1.0;
	/** Time of day past which a newcomer waking alone advances the Overworld clock to morning daylight (ticks). */
	static final long WAKE_DUSK = 11000L, WAKE_MORNING = 1000L;
	/**
	 * Andy's survival picks (2026-12-21, "The escape is always at night"): the time of day an escaped captive waking alone is
	 * moved to (ticks), and the times of day counted as night already (from, to).
	 */
	static final long WAKE_NIGHT = 14000L, NIGHT_FROM = 13000L, NIGHT_TO = 23000L;

	/**
	 * Server → player: the start being waited on may be skipped ({@code skippable}, offered once it's waited
	 * {@link #SKIP_AFTER_MS}).
	 */
	public record Wait(boolean skippable) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Wait> TYPE = new CustomPacketPayload.Type<>(JaymosKingdoms.id("story_wait"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Wait> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Wait::skippable,
			Wait::new);

		@Override
		public CustomPacketPayload.Type<Wait> type() {
			return TYPE;
		}
	}

	/** Player → server: skip the wait, and set out in the wild instead. */
	public record Skip(boolean yes) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Skip> TYPE = new CustomPacketPayload.Type<>(JaymosKingdoms.id("story_skip_load"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Skip> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Skip::yes, Skip::new);

		@Override
		public CustomPacketPayload.Type<Skip> type() {
			return TYPE;
		}
	}

	/** Player → server: Begin Journey. */
	public record Begin(boolean yes) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Begin> TYPE = new CustomPacketPayload.Type<>(JaymosKingdoms.id("story_begin"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Begin> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Begin::yes, Begin::new);

		@Override
		public CustomPacketPayload.Type<Begin> type() {
			return TYPE;
		}
	}

	/** What a start laid on a player as it put them down, set aside till they begin. */
	private static final class Pin {
		final List<MobEffectInstance> effects = new ArrayList<>();
		final List<Runnable> later = new ArrayList<>();
		int frozen;
		@Nullable ResourceKey<Level> dimension;
		@Nullable Vec3 spot;
		boolean mayfly, flying, abilityInvulnerable, invulnerable;
		/** Held still where they woke ({@code spot}): off for a start that moves them itself after it's done. */
		boolean still;
	}

	/** The effects a player had before their start was tried, to tell what it laid on them. */
	private static final Map<UUID, Map<Holder<MobEffect>, MobEffectInstance>> BEFORE = new HashMap<>();
	/** Runs held for Begin Journey while a start is being tried (before it's known whether it lands). */
	private static final Map<UUID, List<Runnable>> TRYING = new HashMap<>();
	private static final Map<UUID, Pin> PINNED = new HashMap<>();
	/** Whether the Overworld clock is paused by us while every online player is still in creation, loading, or Begin Journey. */
	private static boolean clockHeld;
	/** Those whose start wakes them at night ({@link #wakeAtNight}), till they begin. Not kept. */
	private static final java.util.Set<UUID> NIGHT_WAKE = new java.util.HashSet<>();

	private StoryBegin() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Wait.TYPE, Wait.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Skip.TYPE, Skip.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Begin.TYPE, Begin.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Skip.TYPE, (payload, context) -> {
			if (payload.yes()) {
				LifeStory.skipLoad(context.player());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Begin.TYPE, (payload, context) -> {
			if (payload.yes()) {
				begin(context.player(), true);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(StoryBegin::tick);
		// gone while held: let go as if they'd begun, so nothing the start laid on them is lost
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			begin(handler.player, false);
			BEFORE.remove(handler.player.getUUID());
			TRYING.remove(handler.player.getUUID());
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> PINNED.remove(newPlayer.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			releaseClock(server);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				begin(player, false);
			}
			PINNED.clear();
			BEFORE.clear();
			TRYING.clear();
		});
	}

	/** Whether {@code player} waits on Begin Journey. */
	public static boolean waiting(ServerPlayer player) {
		return PINNED.containsKey(player.getUUID());
	}

	/** Tells {@code player}'s loading screen their start's wait may be skipped (once it's waited {@link #SKIP_AFTER_MS}). */
	static void offerSkip(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Wait.TYPE)) {
			ServerPlayNetworking.send(player, new Wait(true));
		}
	}

	/** Tells {@code player}'s loading screen nothing may be skipped now (they've landed). */
	static void noSkip(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Wait.TYPE)) {
			ServerPlayNetworking.send(player, new Wait(false));
		}
	}

	/** Before a start is tried: what {@code player} carries now, so what the start lays on them can be told apart. */
	static void trying(ServerPlayer player) {
		Map<Holder<MobEffect>, MobEffectInstance> had = new HashMap<>();
		for (MobEffectInstance effect : player.getActiveEffects()) {
			had.put(effect.getEffect(), new MobEffectInstance(effect));
		}
		BEFORE.put(player.getUUID(), had);
		TRYING.put(player.getUUID(), new ArrayList<>());
	}

	/**
	 * {@code run} once {@code player} begins their journey (at once if their start isn't waiting on it). Powers calls it (by
	 * reflection) for a start's opening scene, so it plays in front of the player and not behind the loading screen.
	 */
	public static void later(ServerPlayer player, Runnable run) {
		List<Runnable> held = TRYING.get(player.getUUID());
		if (held != null) {
			held.add(run);
			return;
		}
		Pin pin = PINNED.get(player.getUUID());
		if (pin != null) {
			pin.later.add(run);
		} else {
			run.run();
		}
	}

	/** The start wasn't put down this try (it waits for land, or is skipped): nothing set aside. */
	static void untried(ServerPlayer player) {
		BEFORE.remove(player.getUUID());
		List<Runnable> held = TRYING.remove(player.getUUID());
		if (held != null) {
			held.forEach(Runnable::run);
		}
	}

	/**
	 * The start put {@code player} down: what it laid on them is set aside, and they're held behind the loading screen
	 * where they woke ({@code still}; not for a start that moves them on itself) until they press Begin Journey.
	 */
	static void landed(ServerPlayer player, boolean still) {
		UUID id = player.getUUID();
		Map<Holder<MobEffect>, MobEffectInstance> had = BEFORE.remove(id);
		Pin pin = new Pin();
		List<Runnable> held = TRYING.remove(id);
		if (held != null) {
			pin.later.addAll(held);
		}
		for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
			MobEffectInstance before = had == null ? null : had.get(effect.getEffect());
			if (before != null && before.getDuration() >= effect.getDuration() && before.getAmplifier() == effect.getAmplifier()) {
				continue;
			}
			pin.effects.add(new MobEffectInstance(effect));
			player.removeEffect(effect.getEffect());
			if (before != null) {
				player.addEffect(new MobEffectInstance(before));
			}
		}
		pin.frozen = player.getTicksFrozen();
		player.setTicksFrozen(0);
		pin.still = still;
		if (still) {
			Abilities abilities = player.getAbilities();
			pin.dimension = player.level().dimension();
			pin.spot = player.position();
			pin.mayfly = abilities.mayfly;
			pin.flying = abilities.flying;
			pin.abilityInvulnerable = abilities.invulnerable;
			pin.invulnerable = player.isPermanentlyInvulnerable();
			// flying, so their own client doesn't let them fall (a sky-fall start hangs where it'll drift down from)
			abilities.mayfly = true;
			abilities.flying = true;
			abilities.invulnerable = true;
			player.setPermanentlyInvulnerable(true);
			player.onUpdateAbilities();
		}
		PINNED.put(id, pin);
		noSkip(player);
	}

	/** Begin Journey: {@code player} is let go where they woke, with all their start laid on them now. */
	static void begin(ServerPlayer player, boolean wake) {
		Pin pin = PINNED.remove(player.getUUID());
		if (pin == null) {
			return;
		}
		if (wake) {
			if (NIGHT_WAKE.remove(player.getUUID())) {
				ensureNight(player);
			} else {
				ensureDaylight(player);
			}
		}
		if (pin.still) {
			Abilities abilities = player.getAbilities();
			abilities.mayfly = pin.mayfly;
			abilities.flying = pin.flying;
			abilities.invulnerable = pin.abilityInvulnerable;
			player.setPermanentlyInvulnerable(pin.invulnerable);
			player.onUpdateAbilities();
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
		}
		for (MobEffectInstance effect : pin.effects) {
			player.addEffect(new MobEffectInstance(effect));
		}
		if (pin.frozen > 0) {
			player.setTicksFrozen(pin.frozen);
		}
		pin.later.forEach(Runnable::run);
	}

	/**
	 * Pauses the Overworld clock while every online player is still in character creation, start loading, or Begin Journey,
	 * so a slow start search never lets day turn to night behind the loading screen.
	 */
	private static void holdClock(MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		boolean allWaiting = !players.isEmpty() && !Timelapse.running();
		if (allWaiting) {
			for (ServerPlayer p : players) {
				if (!StoryStasis.owed(p) && !waiting(p)) {
					allWaiting = false;
					break;
				}
			}
		}
		ServerLevel overworld = server.overworld();
		if (allWaiting && overworld.getGameRules().get(GameRules.ADVANCE_TIME)) {
			if (!clockHeld) {
				overworld.dimensionType().defaultClock().ifPresent(clock -> {
					if (!server.clockManager().getInstance(clock).isPaused()) {
						server.clockManager().setPaused(clock, true);
						clockHeld = true;
					}
				});
			}
		} else {
			releaseClock(server);
		}
	}

	/** Unpauses the Overworld clock if we paused it. */
	private static void releaseClock(MinecraftServer server) {
		if (!clockHeld) {
			return;
		}
		clockHeld = false;
		server.overworld().dimensionType().defaultClock().ifPresent(clock -> server.clockManager().setPaused(clock, false));
	}

	/** {@code player}'s start (the escaped captive's) wakes them at night: Begin Journey moves the clock on to dark, if it can ({@link #ensureNight}). */
	static void wakeAtNight(ServerPlayer player) {
		NIGHT_WAKE.add(player.getUUID());
	}

	/**
	 * When {@code player} begins their journey and nobody else is out in the world, unpauses the clock and, by day, moves it on
	 * to the coming night ({@link #WAKE_NIGHT}). With someone else out in the world the clock is theirs too, and is left be.
	 */
	private static void ensureNight(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		releaseClock(server);
		if (Timelapse.running() || !alone(player)) {
			return;
		}
		ServerLevel overworld = server.overworld();
		if (!overworld.getGameRules().get(GameRules.ADVANCE_TIME)) {
			return;
		}
		long clock = overworld.getOverworldClockTime();
		long tod = Math.floorMod(clock, 24000L);
		if (tod < NIGHT_FROM || tod >= NIGHT_TO) {
			long to = clock + Math.floorMod(WAKE_NIGHT - tod, 24000L);
			overworld.dimensionType().defaultClock().ifPresent(c -> server.clockManager().setTotalTicks(c, to));
		}
	}

	/** Whether nobody but {@code player} is out in the world (everyone else is still in creation, loading or Begin Journey). */
	private static boolean alone(ServerPlayer player) {
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			if (other != player && !StoryStasis.owed(other) && !waiting(other) && !StoryGround.unseen(other)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * When {@code player} begins their journey and nobody else is out in the world, unpauses the clock and advances dusk or
	 * night to morning daylight so a newcomer never wakes into the dark.
	 */
	private static void ensureDaylight(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		releaseClock(server);
		if (Timelapse.running()) {
			return;
		}
		ServerLevel overworld = server.overworld();
		if (!overworld.getGameRules().get(GameRules.ADVANCE_TIME)) {
			return;
		}
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			if (other != player && !StoryStasis.owed(other) && !waiting(other) && !StoryGround.unseen(other)) {
				return;
			}
		}
		long clock = overworld.getOverworldClockTime();
		long tod = Math.floorMod(clock, 24000L);
		if (tod >= WAKE_DUSK) {
			long to = clock + (24000L - tod) + WAKE_MORNING;
			overworld.dimensionType().defaultClock().ifPresent(c -> server.clockManager().setTotalTicks(c, to));
		}
	}

	private static void tick(MinecraftServer server) {
		holdClock(server);
		if (PINNED.isEmpty()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Pin pin = PINNED.get(player.getUUID());
			if (pin == null || !pin.still || pin.spot == null) {
				continue;
			}
			// still where they woke, still and unharmed (StoryStasis's way)
			if (player.level().dimension() != pin.dimension || player.position().distanceToSqr(pin.spot) > DRIFT * DRIFT) {
				if (player.level().dimension() == pin.dimension) {
					player.teleportTo(player.level(), pin.spot.x, pin.spot.y, pin.spot.z, Set.<Relative>of(), player.getYRot(), player.getXRot(), false);
				} else {
					// (taken to another world meanwhile: held there instead)
					pin.dimension = player.level().dimension();
					pin.spot = player.position();
				}
			}
			if (!player.getAbilities().flying || !player.getAbilities().invulnerable) {
				player.getAbilities().flying = true;
				player.getAbilities().invulnerable = true;
				player.onUpdateAbilities();
			}
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
			player.clearFire();
			player.setAirSupply(player.getMaxAirSupply());
		}
	}
}
