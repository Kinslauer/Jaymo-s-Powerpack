package com.jaymospowers.power.chrono;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Wounds;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Chronokinesis: golden clockwork time magic. Everything is decided here, on the server.
 * <ul>
 * <li>R, Rewind: snap back to where you were 3 s ago (health restored if it was higher, fire put out). (0.15.83) It works
 * downed too: back to the 3 s before you went down, on your feet with the health you had then.</li>
 * <li>G, Stasis Field: stop time for mobs and projectiles in a 6-block bubble for 4 s. Since 0.10.96 it also resets every
 * other cooldown you have running (never its own).</li>
 * <li>V, Overclock: 6 s as a speedster: Speed V, Haste II and faster attacks, everyone near you slowed hard. Since
 * 0.10.28 the Flash's speed too ({@link ChronoSpeed}): a far faster sprint, running up walls and across water, and V
 * again to phase through a wall. Since 0.11.40 it's a toggle at max rank (all four abilities unlocked): V switches it on with no time
 * limit, V again (away from a wall) switches it off, and only then does its cooldown start.</li>
 * <li>B, Time Bloom: 5 s of fast-forward for crops, saplings, furnaces, smokers and ovens within 5 blocks, and for
 * your own wounds and those of every creature within {@code BLOOM_HEAL_RADIUS} (they mend {@code BLOOM_HEAL} every
 * {@code BLOOM_HEAL_EVERY} ticks meanwhile).</li>
 * <li>Sneak+R pointing at somebody: they go back three seconds instead ({@link ChronoTakeBack}).</li>
 * <li>Sneak+R, Put it back as it was (all four abilities unlocked): mark a space, then turn it back ({@link ChronoMend}).</li>
 * <li>Sneak+B, Fast Forward (0.10.111): 3 s of rewind and spilling motes, then you and everything inside them leap to the ruined future and back
 * ({@link com.jaymospowers.power.chrono.future.Future}).</li>
 * </ul>
 * The HUD is fed by {@link ChronoSync}.
 *
 * <p>0.2.0: <b>echoes</b>, Chrono's curse (one turns up after every level-up; see {@link ChronoEchoes} and
 * {@link ChronoEcho}), and <b>ascension</b>: enough time spent in Stasis or rewound, a night's sleep, and the Stopped
 * Clock appears in your hands ({@link StoppedClockItem}). Ascended (Timeless), cooldowns recover faster and C is
 * {@link ChronoPunch}. Chrono has no corruption meter: the echoes are its corruption. Timeless and corrupted both, Z
 * enters {@link ChronoFlow}, free-flowing combat.
 */
public final class ChronoPower implements Power {
	public static final ChronoPower INSTANCE = new ChronoPower();
	public static final Identifier ID = JaymosPowers.id("chrono");

	// ---- tuning (ticks) ----
	public static final int REWIND_TICKS = 60;
	/** Rewind needs at least this much history (0.5 s), so it can't be spammed right after a teleport or respawn. */
	static final int REWIND_MIN_HISTORY = 10;
	static final int REWIND_COOLDOWN = 300;
	/** (0.15.83) A Rewind out of the downed state leaves you with at least this share of your most health. */
	static final float REWIND_UP_HEALTH = Downed.RECOVER_HEALTH;
	static final int STASIS_COOLDOWN = 600;
	static final int OVERCLOCK_TICKS = 120;
	static final int OVERCLOCK_COOLDOWN = 500;
	/** Held (max rank) Overclock tops itself back up to {@code OVERCLOCK_TICKS} once it runs down to this. */
	static final int OVERCLOCK_HELD_REFRESH = 40;
	/** Attack speed while overclocked: x1.6 of the total (a sword goes from 1.6 to ~2.56 swings a second). */
	static final double OVERCLOCK_ATTACK_SPEED = 0.6;
	static final int BLOOM_COOLDOWN = 800;
	/** Time Bloom mends you too: this much health every this many ticks while it runs (5 hearts over its 5 s). */
	static final float BLOOM_HEAL = 1.0F;
	static final int BLOOM_HEAL_EVERY = 10;
	/** Since 0.11.25 the mending reaches every living thing this close to you as well (friend or foe alike). */
	static final double BLOOM_HEAL_RADIUS = 5.0;
	/**
	 * Andy (2026-11-17): "overclock should give a haste effect as well as increased healing". Overclocked, your body's
	 * time runs fast too: Regeneration at this amplifier (1 = Regeneration II) beside the Haste II. Downed (where nothing
	 * heals), your most hurt part mends {@code OVERCLOCK_DOWNED_MEND} every {@code OVERCLOCK_DOWNED_EVERY} ticks instead.
	 */
	static final int OVERCLOCK_REGEN_AMPLIFIER = 1;
	static final int OVERCLOCK_HASTE_AMPLIFIER = 1;
	static final float OVERCLOCK_DOWNED_MEND = 1.0F;
	static final int OVERCLOCK_DOWNED_EVERY = 25;
	/**
	 * Andy (2026-11-17): "R will revert time so if they do it soon enough they will be back standing with the health they
	 * lost". Downed, Rewind still reaches back only {@code REWIND_TICKS}: within that of going down it takes you to a moment
	 * before the fall (the sooner, the further before it, so the more of the lost health comes back); later than that the
	 * fall is out of its reach.
	 */
	static final int REWIND_DOWNED_REACH = REWIND_TICKS;
	/** Overclock makes you a speedster: Speed amplifier (4 = Speed V). */
	static final int OVERCLOCK_SPEED_AMPLIFIER = 4;
	/** Overclock's drag on everyone around you: radius, Slowness amplifier (3 = Slowness IV), refreshed this often. */
	static final double OVERCLOCK_DRAG_RADIUS = 8.0;
	static final int OVERCLOCK_DRAG_AMPLIFIER = 3;
	static final int OVERCLOCK_DRAG_EVERY = 10;
	/** The starter, Nudge: reach, how long Slowness I / Speed I lasts, and the cooldown. */
	static final double NUDGE_RANGE = 16.0;
	static final int NUDGE_TICKS = 80;
	static final int NUDGE_COOLDOWN = 300;

	// ---- 0.2.0 tuning ----
	/** Time in Stasis or rewound (ticks) before the Stopped Clock can come: 10 minutes. */
	public static final int ASCEND_STOPPED_TICKS = 10 * 1200;
	/** Timeless: cooldowns recover this many times as fast (1.25 = 25% faster). Chrono Punch keeps its own. */
	static final double TIMELESS_COOLDOWN_RATE = 1.25;
	/** How often the held item is noted, and how often (and how far apart) walked positions are. */
	static final int HELD_SAMPLE_INTERVAL = 20;
	static final int PATH_SAMPLE_INTERVAL = 40;
	static final double PATH_MIN_STEP = 3.0;

	static final int REWIND = 0;
	static final int STASIS = 1;
	static final int OVERCLOCK = 2;
	static final int BLOOM = 3;
	private static final int[] COOLDOWNS = {REWIND_COOLDOWN, STASIS_COOLDOWN, OVERCLOCK_COOLDOWN, BLOOM_COOLDOWN};

	static final Identifier OVERCLOCK_MODIFIER = JaymosPowers.id("chrono_overclock");
	/** Resend the HUD state this often while anything is counting, to correct drift. */
	private static final int SYNC_INTERVAL = 20;

	private static final Map<UUID, ChronoState> STATES = new HashMap<>();

	private ChronoPower() {
	}

	/** Called once from {@link JaymosPowers#onInitialize()}: register the power and everything it needs. */
	public static void init() {
		Powers.register(INSTANCE);
		PayloadTypeRegistry.clientboundPlay().register(ChronoSync.TYPE, ChronoSync.CODEC);
		StasisField.registerLocks();
		ChronoCalculation.init();
		ChronoDecoys.init();
		ChronoSkipBehind.init();
		StasisBank.init();
		ChronoDashFlurry.init();
		ChronoSpeed.register();
		ChronoEchoes.init();
		ChronoDirectives.init();
		StoppedClockItem.init();
		// the speedsters' prism (the lightning's colour) and energy bar
		SpeedPrism.init();
		// (0.20.50) cheating death: R on a black screen instead of dying
		ChronoCheatDeath.init();
		// touch the attachment types so they register at startup
		JaymosPowers.LOGGER.debug("chrono attachments: {} {}", ChronoMemory.MEMORY, ChronoEchoes.ORPHANS);
		ServerTickEvents.END_SERVER_TICK.register(ChronoPunch::tick);
		// held attack while overclocked: the flurry
		ChronoFlurry.register();
		// the wormhole (run into it: the future, a marked place, a dragged foe), time skip and blur steps
		ChronoWormhole.register();
		ChronoSkip.register();
		ChronoFlicker.register();
		ChronoFlow.init();
		ChronoWindDay.init();
		// (0.21.23, Rivals patch 9) takedowns, the shadow-strike blink
		ChronoTakedowns.init();
		// Time Stop (sneak + C, Timeless): the whole server's tick freeze
		ChronoTimeStop.init();
		com.jaymospowers.power.chrono.future.Future.init();
		ChronoRoad.init();
		// Sneak + R: mark a space and later put it back as it was
		ChronoMend.init();
		ChronoTakeBack.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> ChronoDebugCommand.register(dispatcher));
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer && Powers.has(serverPlayer, INSTANCE)) {
				ChronoMemory.count(ChronoMemory.of(serverPlayer).mined, BuiltInRegistries.BLOCK.getKey(state.getBlock()));
			}
		});
		// (0.15.83) Andy: "chrono should not take fall damage when using overclock" (since 0.15.97 Velox's Velocity too)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer player && source.is(DamageTypeTags.IS_FALL) && ChronoSpeed.overclocked(player)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ChronoState state = STATES.get(handler.player.getUUID());
			ChronoFlurry.stop(handler.player);
			ChronoBlitz.forget(handler.player);
			ChronoSkip.forget(handler.player);
			ChronoFlicker.forget(handler.player);
			if (state != null) {
				stopAll(handler.player, state);
				state.clearHistory();
				state.synced = false;
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ChronoState state : STATES.values()) {
				if (state.stasis != null) {
					state.stasis.end();
					state.stasis = null;
				}
			}
			StasisField.releaseAll();
			ChronoPunch.clear();
			ChronoFlurry.clear();
			ChronoFlow.clear();
			STATES.clear();
		});
	}

	@Override
	public Identifier id() {
		return ID;
	}

	/** Rewind first; Stasis Field, which stops other players too, comes last. */
	@Override
	public PowerKey[] unlockOrder() {
		return new PowerKey[] {PowerKey.ABILITY_1, PowerKey.ABILITY_3, PowerKey.ABILITY_4, PowerKey.ABILITY_2};
	}

	@Override
	public int color() {
		return 0xF2C14E;
	}

	@Override
	public ItemStack icon() {
		return new ItemStack(Items.CLOCK);
	}

	private static ChronoState state(ServerPlayer player) {
		return STATES.computeIfAbsent(player.getUUID(), uuid -> new ChronoState());
	}

	private static int now(ServerPlayer player) {
		return player.level().getServer().getTickCount();
	}

	@Override
	public void onGained(ServerPlayer player) {
		ChronoState state = state(player);
		state.clearHistory();
		state.synced = false;
		ChronoWindDay.gained(player);
	}

	/**
	 * (0.15.83) Andy: "chrono should be able to use R when downed, this will revert him as it should". Andy (2026-11-17):
	 * "chronos should be able to use their abilities while downed". Every ability key stays live while down and awake (not
	 * passed out or knocked out), once it's unlocked: Rewind (back up, if soon enough), Stasis, Overclock (a quicker crawl
	 * and quicker mending) and Time Bloom (mending and a quicker rise). Sneak is the rise down there, so the sneak forms
	 * (Fast Forward, Calculation's dodge, the decoys) wait till you're up.
	 */
	@Override
	public boolean usableDowned(Player player, PowerKey key) {
		return key.ordinal() <= BLOOM && Downed.awake(player) && !com.jaymospowers.core.Mastery.starterOnly(player)
			&& com.jaymospowers.core.Mastery.isUnlocked(player, key);
	}

	/** (0.17.72) A starter who has killed an echo in the future can sneak+B home ({@code Future.wakesEarly}). */
	@Override
	public boolean usableEarly(Player player, PowerKey key) {
		return key == PowerKey.ABILITY_4 && player.isShiftKeyDown() && com.jaymospowers.power.chrono.future.Future.wakesEarly(player);
	}

	/**
	 * (0.15.31) Downed: the flow ends, and a phase through a wall. Andy (2026-11-17): Chrono's abilities work down there,
	 * so a Stasis, Overclock or Time Bloom running as you fall runs on.
	 */
	@Override
	public void onDowned(ServerPlayer player) {
		ChronoPhase.release(player);
		ChronoFlurry.stop(player);
		ChronoFlow.stop(player);
	}

	@Override
	public void onLost(ServerPlayer player) {
		ChronoState state = STATES.get(player.getUUID());
		if (state != null) {
			if (state.overclockLeft > 0) {
				removeOverclockEffect(player, MobEffects.SPEED, OVERCLOCK_SPEED_AMPLIFIER, state.overclockLeft);
				removeOverclockEffect(player, MobEffects.HASTE, OVERCLOCK_HASTE_AMPLIFIER, state.overclockLeft);
				removeOverclockEffect(player, MobEffects.REGENERATION, OVERCLOCK_REGEN_AMPLIFIER, state.overclockLeft);
			}
			stopAll(player, state);
			STATES.remove(player.getUUID());
		}
		ChronoFlow.stop(player);
		// the echoes go with the power, and so does everything time remembered
		ChronoEchoes.fadeAll(player);
		ChronoMemory.forget(player);
		ChronoDirectives.forget(player);
		ChronoCheatDeath.forget(player);
		ChronoCalculation.forget(player);
		ChronoDecoys.forget(player);
		ChronoSkipBehind.forget(player);
		ChronoDashFlurry.forget(player);
		ChronoSkip.forget(player);
		ChronoWormhole.forget(player);
		// clear the HUD state on the client
		if (ServerPlayNetworking.canSend(player, ChronoSync.TYPE)) {
			int[] zero = new int[ChronoSync.ABILITIES];
			ServerPlayNetworking.send(player, new ChronoSync(zero, zero, zero, zero, 0, 0));
		}
	}

	/** Every level-up (mastery 2-4, ascension 5) owes the world an echo. */
	@Override
	public void onLevelUp(ServerPlayer player, int level) {
		ChronoEchoes.owe(player);
	}

	/** Time Flow: in and out (Timeless). */
	@Override
	public void onMode(ServerPlayer player, boolean down) {
		if (down) {
			ChronoFlow.toggle(player);
		}
		// (Wind the day) Z kept held as the flow takes you winds the day
		ChronoWindDay.mode(player, down);
	}

	/** Chrono Punch; sneaking, Time Stop ({@link ChronoTimeStop}, its own cooldown). */
	@Override
	public void onUltimate(ServerPlayer player, boolean down) {
		if (!down) {
			return;
		}
		if (player.isShiftKeyDown()) {
			ChronoTimeStop.start(player);
			return;
		}
		ChronoState state = state(player);
		int now = now(player);
		if (state.ultimateLeft(now) > 0) {
			return; // the client shows "not ready" itself
		}
		if (ChronoPunch.punch(player)) {
			state.ultimateReadyAt = now + ChronoPunch.COOLDOWN;
			state.ultimateTotal = ChronoPunch.COOLDOWN;
			state.synced = false;
			sync(player, state, now);
		}
	}

	/** Ends everything running (stasis, bloom, overclock, trail). Cooldowns are kept. */
	private static void stopAll(ServerPlayer player, ChronoState state) {
		if (state.stasis != null) {
			state.stasis.end();
			state.stasis = null;
		}
		state.bloom = null;
		state.trail = null;
		state.overclockLeft = 0;
		state.overclockHeld = false;
		setOverclockModifier(player, false);
		ChronoSpeed.clear(player);
		state.synced = false;
	}

	@Override
	public void tick(ServerPlayer player) {
		ChronoState state = state(player);
		ServerLevel level = player.level();
		int now = now(player);
		ChronoMemory memory = ChronoMemory.of(player);

		// echoes close behind follow through dimension changes
		if (state.lastLevel != null && state.lastLevel != level && state.lastPos != null) {
			ChronoEchoes.follow(player, state.lastLevel, state.lastPos);
		}
		state.lastLevel = level;
		state.lastPos = player.position();
		ChronoEchoes.tick(player, memory);

		if (!player.isAlive() || player.isSpectator()) {
			if (state.stasis != null || state.bloom != null || state.overclockLeft > 0) {
				stopAll(player, state);
			}
			state.clearHistory();
			sync(player, state, now);
			return;
		}

		// (0.15.83) down, time holds on to the moments before the fall (a Rewind takes you back to them, and up); up again
		// by any other means, those moments are stale
		boolean downed = Downed.isDowned(player);
		if (downed && !state.downed) {
			state.downedAt = level.getGameTime();
		}
		if (!downed) {
			if (state.downed) {
				state.clearHistory();
			}
			state.record(player.position(), player.getYRot(), player.getXRot(), player.getHealth(), level.dimension());
		}
		state.downed = downed;
		if (!com.jaymospowers.core.Mastery.starterOnly(player)) {
			ChronoTakeBack.watch(player, level);
		}
		remember(player, memory, level);
		sleep(player, state, memory, level);

		if (state.trail != null && !state.trail.tick()) {
			state.trail = null;
		}
		if (state.stasis != null && memory.stoppedTime < Integer.MAX_VALUE) {
			memory.stoppedTime++;
		}
		if (state.stasis != null && (state.stasis.level != level || !state.stasis.tick())) {
			if (state.stasis.ticksLeft > 0) {
				state.stasis.end(); // left the dimension
			}
			state.stasis = null;
			state.synced = false;
		}
		if (state.bloom != null && (state.bloom.level != level || !state.bloom.tick())) {
			state.bloom = null;
			state.synced = false;
		}
		if (state.bloom != null && com.jaymospowers.core.Fractures.startMend(player, com.jaymospowers.core.Fractures.BLOOM_MEND)) {
			// broken bones start running forward to knitted
			ChronoFx.particles(level, player, ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.3, 0.5, 0.3, 0.0);
		}
		if (state.bloom != null && downed) {
			// (Andy, 2026-11-17) down, your wounds run forward to where you can rise, and the rise itself goes quicker
			boolean mend = player.tickCount % BLOOM_HEAL_EVERY == 0;
			Downed.timeMend(player, mend ? BLOOM_HEAL : 0.0F, true);
			if (mend) {
				ChronoFx.particles(level, player, ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 0.4, player.getZ(), 3, 0.4, 0.2, 0.4, 0.0);
			}
		}
		if (state.overclockLeft > 0 && downed && player.tickCount % OVERCLOCK_DOWNED_EVERY == 0) {
			// overclocked on the ground: Regeneration can't reach the downed, so the mending runs this way
			Downed.timeMend(player, OVERCLOCK_DOWNED_MEND, false);
		}
		if (state.bloom != null && player.tickCount % BLOOM_HEAL_EVERY == 0) {
			// your own wounds run forward too, to healed (downed, above)
			if (!downed && player.getHealth() < player.getMaxHealth()) {
				player.heal(BLOOM_HEAL);
				ChronoFx.particles(level, player, ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.0, player.getZ(), 3, 0.3, 0.5, 0.3, 0.0);
			}
			bloomHealNearby(player, level);
		}
		ChronoFlow.tickPlayer(player);
		ChronoWindDay.tick(player);
		if (state.overclockHeld && state.overclockLeft <= OVERCLOCK_HELD_REFRESH) {
			if (overclockToggles(player)) {
				// switched on for good: keep it running until V switches it off
				overclockEffects(player);
				state.overclockLeft = OVERCLOCK_TICKS;
			} else {
				state.overclockHeld = false; // no longer max rank: it runs out like anyone's
			}
		}
		if (state.overclockLeft > 0) {
			state.overclockLeft--;
			overclockFx(player, level, state.overclockLeft);
			if (state.overclockLeft % OVERCLOCK_DRAG_EVERY == 0) {
				overclockDrag(player, level);
			}
			if (state.overclockLeft == 0) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6F, 1.7F);
				state.synced = false;
			}
		}
		setOverclockModifier(player, state.overclockLeft > 0);
		ChronoSpeed.tick(player, level, state.overclockLeft > 0);
		sync(player, state, now);
	}

	/**
	 * The oldest sample of the history held at the fall that a Rewind still reaches for a downed {@code player} (age 0 is
	 * the last moment standing), or -1 when they've lain longer than {@link #REWIND_DOWNED_REACH}.
	 */
	private static int rewindDownedReach(ServerPlayer player) {
		ChronoState state = STATES.get(player.getUUID());
		// (timed from the fall itself: the downed clock is held and restarted by rests and waking)
		long lain = state == null || !state.downed ? 0L : player.level().getGameTime() - state.downedAt;
		return lain > REWIND_DOWNED_REACH ? -1 : (int) (REWIND_DOWNED_REACH - lain);
	}

	/** Whether a downed {@code player}'s Rewind can still reach back before the fall (server side). */
	static boolean rewindReachesFall(ServerPlayer player) {
		ChronoState state = STATES.get(player.getUUID());
		return state != null && state.size() > 0 && rewindDownedReach(player) >= 0;
	}

	/** (0.20.92) Whether Rewind is off its cooldown for {@code player} (server side). */
	static boolean rewindReady(ServerPlayer player) {
		ChronoState state = STATES.get(player.getUUID());
		return state == null || state.cooldownLeft(REWIND, now(player)) <= 0;
	}

	/** Whether Overclock is running for {@code player} (server side). */
	public static boolean overclocked(ServerPlayer player) {
		ChronoState state = STATES.get(player.getUUID());
		return state != null && state.overclockLeft > 0;
	}

	@Override
	public void onKey(ServerPlayer player, PowerKey key, boolean down) {
		if (!down) {
			if (key.ordinal() == OVERCLOCK) {
				// V let go: a held phase ends
				ChronoPhase.release(player);
			}
			return;
		}
		ChronoState state = state(player);
		int ability = key.ordinal();
		int now = now(player);
		// (Andy, 2026-11-17) downed, sneak is the rise: the sneak forms wait till you're up
		boolean sneaking = player.isShiftKeyDown() && !Downed.isDowned(player);
		if (ability == BLOOM && sneaking
			&& (!com.jaymospowers.core.Mastery.starterOnly(player) || com.jaymospowers.power.chrono.future.Future.wakesEarly(player))) {
			// sneak+B, Fast Forward: a leap into the ruined future (or back), with its own recharge
			com.jaymospowers.power.chrono.future.Future.leap(player);
			return;
		}
		if (ability == REWIND && sneaking && !com.jaymospowers.core.Mastery.starterOnly(player)) {
			// sneak+R pointing at somebody: they go back three seconds, on Rewind's own recharge
			net.minecraft.world.entity.LivingEntity other = ChronoTakeBack.aimed(player);
			if (other != null) {
				if (state.cooldownLeft(REWIND, now) <= 0 && ChronoTakeBack.take(player, other)) {
					int cooldown = cooldown(player, REWIND);
					state.readyAt[REWIND] = now + cooldown;
					state.cooldownTotal[REWIND] = cooldown;
					state.synced = false;
					sync(player, state, now);
				}
				return;
			}
		}
		if (ability == REWIND && sneaking && ChronoMend.able(player)) {
			// sneak+R, Put it back as it was: mark a space, then turn it back (its own recharge)
			ChronoMend.key(player);
			return;
		}
		if (ability == STASIS && sneaking && !com.jaymospowers.core.Mastery.starterOnly(player) && ChronoCalculation.spend(player)) {
			// sneak+G with Calculation's bar charged: it is spent on dodging instead of casting Stasis
			return;
		}
		if (ability == OVERCLOCK && !sneaking && !Downed.isDowned(player) && !com.jaymospowers.core.Mastery.starterOnly(player)
			&& ChronoSkipBehind.key(player)) {
			// (power parity 5) Back+V locked on: the skipped second, behind the foe (its own recharge)
			return;
		}
		if (ability == OVERCLOCK && state.overclockLeft > 0 && sneaking && !com.jaymospowers.core.Mastery.starterOnly(player)) {
			// sneak+V while overclocked: afterimage decoys (their own recharge)
			ChronoDecoys.cast(player);
			return;
		}
		if (ability == OVERCLOCK && state.overclockLeft > 0) {
			// V again mid-Overclock: hold it at a wall to phase through
			if (ChronoPhase.start(player)) {
				return;
			} else if (state.overclockHeld) {
				// max-rank toggle: no wall to phase through, so V switches Overclock off and the cooldown starts now
				overclockOff(player, state);
				int cooldown = cooldown(player, OVERCLOCK);
				state.readyAt[OVERCLOCK] = now + cooldown;
				state.cooldownTotal[OVERCLOCK] = cooldown;
				sync(player, state, now);
			}
			return;
		}
		if (ability == REWIND && Downed.isDowned(player) && ChronoCheatDeath.has(player) && ChronoCheatDeath.downedOpen(player)) {
			// down where Rewind can't answer (lain too long, an execution coming, on its cooldown): R is cheating death's,
			// which the client sends on its own, so Rewind stays out of its way
			return;
		}
		if (state.cooldownLeft(ability, now) > 0) {
			return; // the client plays the "not ready" feedback itself
		}
		if (com.jaymospowers.core.Mastery.starterOnly(player)) {
			// a fresh awakening can only nudge time a little
			if (ability == REWIND && nudge(player)) {
				state.readyAt[ability] = now + NUDGE_COOLDOWN;
				state.cooldownTotal[ability] = NUDGE_COOLDOWN;
				state.synced = false;
				sync(player, state, now);
			}
			return;
		}
		boolean used = switch (ability) {
			case REWIND -> rewind(player, state);
			case STASIS -> stasis(player, state);
			case OVERCLOCK -> overclock(player, state);
			case BLOOM -> bloom(player, state);
			default -> false;
		};
		if (used) {
			if (ability == STASIS) {
				resetCooldowns(player, state);
			}
			if (ability == OVERCLOCK && state.overclockHeld) {
				// a toggle: its cooldown starts when it's switched off
				state.synced = false;
				sync(player, state, now);
				return;
			}
			int cooldown = cooldown(player, ability);
			state.readyAt[ability] = now + cooldown;
			state.cooldownTotal[ability] = cooldown;
			state.synced = false;
			sync(player, state, now);
		}
	}

	/** The starter, on R: time nudged slightly. */
	@Override
	public PowerKey starterKey() {
		return PowerKey.ABILITY_1;
	}

	/**
	 * The starter, Nudge: you're sped up slightly; sneaking, the creature under the crosshair (within
	 * {@code NUDGE_RANGE}) is slowed slightly instead (with nothing there, you're sped up after all).
	 */
	private static boolean nudge(ServerPlayer player) {
		ServerLevel level = player.level();
		net.minecraft.world.entity.LivingEntity target = player.isShiftKeyDown() ? lookedAt(player, NUDGE_RANGE) : null;
		if (target != null) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, NUDGE_TICKS, 0), player);
			ChronoFx.particles(level, player, MagicFx.GLYPH, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 20, 0.3, 0.4, 0.3, 0.4);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.4F, 0.6F);
		} else {
			player.addEffect(new MobEffectInstance(MobEffects.SPEED, NUDGE_TICKS, 0), player);
			ChronoFx.particles(level, player, MagicFx.GLYPH, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.3, 0.5, 0.3, 0.4);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.4F, 1.6F);
		}
		return true;
	}

	static net.minecraft.world.entity.@org.jspecify.annotations.Nullable LivingEntity lookedAt(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(range));
		net.minecraft.world.phys.BlockHitResult block = level(player).clip(new net.minecraft.world.level.ClipContext(eye, end,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			end = block.getLocation();
		}
		net.minecraft.world.phys.EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end,
			player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0), e -> e instanceof net.minecraft.world.entity.LivingEntity
				&& e.isAlive() && !e.isSpectator(), eye.distanceToSqr(end));
		return hit == null ? null : (net.minecraft.world.entity.LivingEntity)hit.getEntity();
	}

	private static ServerLevel level(ServerPlayer player) {
		return player.level();
	}

	/**
	 * (0.10.96) Stasis Field also winds back every cooldown you have running: Rewind, Overclock, Time Bloom, Chrono
	 * Punch, Overclock's phase, and the items in your inventory (ender pearls, shields, wind charges...). Stasis's own
	 * cooldown starts fresh right after, so G can't be chained into itself.
	 */
	private static void resetCooldowns(ServerPlayer player, ChronoState state) {
		java.util.Arrays.fill(state.readyAt, 0);
		state.ultimateReadyAt = 0;
		state.phaseReadyAt = 0;
		ChronoPhase.resetCooldown(player);
		net.minecraft.world.item.ItemCooldowns items = player.getCooldowns();
		java.util.Set<Identifier> groups = new java.util.HashSet<>();
		for (net.minecraft.world.item.ItemStack stack : player.getInventory()) {
			if (!stack.isEmpty() && items.isOnCooldown(stack)) {
				groups.add(items.getCooldownGroup(stack));
			}
		}
		groups.forEach(items::removeCooldown);
	}

	/**
	 * Power parity 5 (Andy's pick, 2026-12-09): each Flourish tier takes a tenth off the Rewind and Stasis Field
	 * cooldowns (half off at tier 5), on top of the Timeless's quicker clock.
	 */
	public static final float FLOURISH_PER_TIER = 0.10F;

	/** The Flourish meter's payout for Chronokinesis (either side: the meter is synced to its owner): 1 + a tenth a tier. */
	public static float flourishScale(net.minecraft.world.entity.player.Player player) {
		return 1.0F + FLOURISH_PER_TIER * 0;
	}

	/** An ability's cooldown: shorter for the Timeless (ascended), and Rewind's and Stasis's shorter with the Flourish meter. */
	private static int cooldown(ServerPlayer player, int ability) {
		double base = Fate.isAscended(player) ? COOLDOWNS[ability] / TIMELESS_COOLDOWN_RATE : COOLDOWNS[ability];
		if (ability == REWIND || ability == STASIS) {
			base *= 2.0F - flourishScale(player);
		}
		return (int)Math.round(base);
	}

	// ---------------------------------------------------------------- habits and the clock

	/** Notes what the player holds and where they walk (for their echoes). */
	private static void remember(ServerPlayer player, ChronoMemory memory, ServerLevel level) {
		if (player.tickCount % HELD_SAMPLE_INTERVAL == 0) {
			ItemStack held = player.getMainHandItem();
			if (!held.isEmpty()) {
				ChronoMemory.count(memory.held, BuiltInRegistries.ITEM.getKey(held.getItem()));
			}
		}
		if (player.tickCount % PATH_SAMPLE_INTERVAL == 0 && player.onGround() && !player.getAbilities().flying && !player.isPassenger()) {
			ChronoMemory.PathPoint last = memory.lastPathPoint();
			if (last == null || last.dimension() != level.dimension()
				|| last.pos().distToCenterSqr(player.position()) > PATH_MIN_STEP * PATH_MIN_STEP) {
				memory.addPathPoint(player.blockPosition(), level.dimension());
			}
		}
	}

	/** Sleeping through to morning, having spent long enough outside time: they wake holding the Stopped Clock. */
	private static void sleep(ServerPlayer player, ChronoState state, ChronoMemory memory, ServerLevel level) {
		if (player.isSleeping()) {
			if (player.isSleepingLongEnough()) {
				state.restedFully = true;
			}
			return;
		}
		if (!state.restedFully) {
			return;
		}
		state.restedFully = false;
		if (!level.isBrightOutside() || memory.stoppedTime < ASCEND_STOPPED_TICKS || !Fate.canAscend(player)
			|| player.getInventory().contains(stack -> stack.is(StoppedClockItem.STOPPED_CLOCK))) {
			return;
		}
		ItemStack clock = new ItemStack(StoppedClockItem.STOPPED_CLOCK);
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, clock);
		} else if (!player.getInventory().add(clock)) {
			player.drop(clock, false, Prediction.SERVER_ONLY);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.chrono_clock_woke").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
		ChronoEchoes.soundFor(player, SoundEvents.COMPARATOR_CLICK, 0.8F, 0.5F);
	}

	// ---------------------------------------------------------------- Rewind

	private static boolean rewind(ServerPlayer player, ChronoState state) {
		ServerLevel level = player.level();
		if (state.size() < REWIND_MIN_HISTORY) {
			return fail(player, "message.jaymospowers.chrono_rewind_short");
		}
		if (state.spansOtherDimension(level.dimension())) {
			return fail(player, "message.jaymospowers.chrono_rewind_tangled");
		}
		// the oldest recorded spot you'd fit into again (blocks may have been placed there since); downed, standing up
		boolean downed = Downed.isDowned(player);
		int oldest = state.size() - 1;
		int newest = REWIND_MIN_HISTORY - 1;
		if (downed) {
			// (Andy, 2026-11-17) "if they do it soon enough": the history held still at the fall, and Rewind reaches only
			// REWIND_DOWNED_REACH back from now, so the longer you've lain, the less of it is in reach
			int reach = rewindDownedReach(player);
			if (reach < 0) {
				return fail(player, "message.jaymospowers.chrono_rewind_too_late");
			}
			oldest = Math.min(oldest, reach);
			newest = 0;
		}
		int chosen = -1;
		Vec3 here = player.position();
		for (int age = oldest; age >= newest; age--) {
			AABB box = downed ? player.getDimensions(Pose.STANDING).makeBoundingBox(state.pos(age))
				: player.getBoundingBox().move(state.pos(age).subtract(here));
			if (level.noCollision(player, box)) {
				chosen = age;
				break;
			}
		}
		if (chosen < 0) {
			return fail(player, "message.jaymospowers.chrono_rewind_blocked");
		}
		Vec3 target = state.pos(chosen);
		float pastHealth = state.health(chosen);
		var path = state.path(chosen);

		level.playSound(null, here.x, here.y, here.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.5F);
		ChronoFx.particles(level, player, MagicFx.CRACKLE, here.x, here.y + 1.0, here.z, 16, 0.3, 0.6, 0.3, 0.05);

		if (downed) {
			// (0.15.83) back to before the fall: up off the ground (out of any arms that carried you), and not battered
			Downed.undo(level, player);
		}
		if (player.isPassenger()) {
			player.stopRiding();
		}
		player.teleportTo(level, target.x, target.y, target.z, Set.of(), state.yRot(chosen), state.xRot(chosen), false);
		player.resetFallDistance();
		player.extinguishFire();
		if (downed) {
			// the health you had then (never so little you'd drop straight back down)
			player.setHealth(Math.min(player.getMaxHealth(), Math.max(pastHealth, player.getMaxHealth() * REWIND_UP_HEALTH)));
			Wounds.reconcile(player);
			ChronoFx.particles(level, player, ParticleTypes.HAPPY_VILLAGER, target.x, target.y + 1.0, target.z, 6, 0.3, 0.5, 0.3, 0.0);
		} else if (pastHealth > player.getHealth()) {
			player.setHealth(Math.min(pastHealth, player.getMaxHealth()));
			ChronoFx.particles(level, player, ParticleTypes.HAPPY_VILLAGER, target.x, target.y + 1.0, target.z, 6, 0.3, 0.5, 0.3, 0.0);
		}
		level.playSound(null, target.x, target.y, target.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8F, 1.4F);

		ChronoMemory.of(player).stoppedTime += chosen; // time undone counts as time outside time
		com.jaymospowers.core.trials.PowerTrials.count(player, "chrono.rewind", Math.max(1, chosen / 20));
		state.clearHistory(); // the jump itself shouldn't be part of the next rewind
		state.trail = new RewindTrail(level, path, ChronoFx.style(player));
		return true;
	}

	static boolean fail(ServerPlayer player, String key) {
		player.sendOverlayMessage(Component.translatable(key).withStyle(ChatFormatting.GOLD));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 0.6F, 0.6F);
		return false;
	}

	// ---------------------------------------------------------------- Stasis

	/** (0.11.40) Time Flow's time stop (after a Space counter): a Stasis Field where you stand, no cooldown of its own. */
	static void flowTimeStop(ServerPlayer player, int scale) {
		stasis(player, state(player), StasisField.duration(player) * scale);
		state(player).synced = false;
	}

	private static boolean stasis(ServerPlayer player, ChronoState state) {
		return stasis(player, state, StasisField.duration(player));
	}

	private static boolean stasis(ServerPlayer player, ChronoState state, int duration) {
		if (state.stasis != null) {
			state.stasis.end();
		}
		state.stasis = new StasisField(player.level(), player.position(), player.getUUID(), duration, ChronoFx.style(player));
		state.stasis.start();
		return true;
	}

	// ---------------------------------------------------------------- Overclock

	private static boolean overclock(ServerPlayer player, ChronoState state) {
		overclockEffects(player);
		state.overclockLeft = OVERCLOCK_TICKS;
		// (0.11.40) at max rank V is a toggle: on until V switches it off
		state.overclockHeld = overclockToggles(player);
		setOverclockModifier(player, true);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 2.0F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.8F);
		ChronoFx.particles(level, player, MagicFx.EMBER, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.7, 0.4, 0.6);
		return true;
	}

	private static void overclockEffects(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, OVERCLOCK_TICKS, OVERCLOCK_SPEED_AMPLIFIER, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.HASTE, OVERCLOCK_TICKS, OVERCLOCK_HASTE_AMPLIFIER, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, OVERCLOCK_TICKS, OVERCLOCK_REGEN_AMPLIFIER, false, false, true));
	}

	/** Max rank, all four abilities unlocked: Overclock is a toggle instead of 6 s. */
	private static boolean overclockToggles(ServerPlayer player) {
		return com.jaymospowers.core.Mastery.unlocked(player) >= com.jaymospowers.core.Mastery.ALL;
	}

	/** Switches a held (max rank) Overclock off: our effects go, the speed ends. */
	private static void overclockOff(ServerPlayer player, ChronoState state) {
		removeOverclockEffect(player, MobEffects.SPEED, OVERCLOCK_SPEED_AMPLIFIER, state.overclockLeft);
		removeOverclockEffect(player, MobEffects.HASTE, OVERCLOCK_HASTE_AMPLIFIER, state.overclockLeft);
		removeOverclockEffect(player, MobEffects.REGENERATION, OVERCLOCK_REGEN_AMPLIFIER, state.overclockLeft);
		state.overclockLeft = 0;
		state.overclockHeld = false;
		setOverclockModifier(player, false);
		ChronoSpeed.clear(player);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6F, 1.7F);
		state.synced = false;
	}

	/**
	 * While overclocked, time around you drags: every creature and player close by is slowed, so your own speed stands
	 * out all the more. Refreshed as you move, so it follows you.
	 */
	/** Time Bloom's mending for everything living around you: players, villagers, animals and monsters alike. */
	private static void bloomHealNearby(ServerPlayer player, ServerLevel level) {
		// a symbiote mid-takeover feels the bloom (WebSymbioteStrains: purifying)
		com.jaymospowers.power.web.WebSymbioteStrains.purifyAround(player, AbilityPower.size(player, BLOOM_HEAL_RADIUS), com.jaymospowers.power.web.WebSymbioteStrains.Half.TIME);
		AABB area = player.getBoundingBox().inflate(AbilityPower.size(player, BLOOM_HEAL_RADIUS));
		for (net.minecraft.world.entity.LivingEntity living : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, area,
			e -> e != player && e.isAlive() && !e.isSpectator() && e.getHealth() < e.getMaxHealth()
				&& e.distanceToSqr(player) <= AbilityPower.size(player, BLOOM_HEAL_RADIUS) * AbilityPower.size(player, BLOOM_HEAL_RADIUS)
				&& !(e instanceof net.minecraft.world.entity.decoration.ArmorStand))) {
			living.heal(BLOOM_HEAL);
			com.jaymospowers.core.trials.PowerTrials.count(player, "chrono.bloom_heal", 1);
			ChronoFx.particles(level, player, ParticleTypes.HAPPY_VILLAGER, living.getX(), living.getY() + living.getBbHeight() * 0.6, living.getZ(), 3, 0.3, 0.4, 0.3, 0.0);
		}
	}

	private static void overclockDrag(ServerPlayer player, ServerLevel level) {
		AABB area = player.getBoundingBox().inflate(AbilityPower.size(player, OVERCLOCK_DRAG_RADIUS));
		for (net.minecraft.world.entity.LivingEntity living : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, area,
			e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= AbilityPower.size(player, OVERCLOCK_DRAG_RADIUS) * AbilityPower.size(player, OVERCLOCK_DRAG_RADIUS)
				&& !(e instanceof net.minecraft.world.entity.decoration.ArmorStand))) {
			living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, OVERCLOCK_DRAG_EVERY + 10, OVERCLOCK_DRAG_AMPLIFIER, false, false, true), player);
			if (level.getRandom().nextInt(3) == 0) {
				ChronoFx.particles(level, player, MagicFx.GLYPH, living.getX(), living.getY() + living.getBbHeight() * 0.6, living.getZ(), 3, 0.3, 0.3, 0.3, 0.2);
			}
		}
	}

	private static void setOverclockModifier(ServerPlayer player, boolean on) {
		AttributeInstance attackSpeed = player.getAttribute(Attributes.ATTACK_SPEED);
		if (attackSpeed == null || attackSpeed.hasModifier(OVERCLOCK_MODIFIER) == on) {
			return;
		}
		if (on) {
			// transient: never saved, so a crash or relog can't leave it behind
			attackSpeed.addTransientModifier(new AttributeModifier(OVERCLOCK_MODIFIER, OVERCLOCK_ATTACK_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			attackSpeed.removeModifier(OVERCLOCK_MODIFIER);
		}
	}

	/** On losing the power mid-Overclock: take back our effects (only if they still look like ours). */
	private static void removeOverclockEffect(ServerPlayer player, Holder<MobEffect> effect, int amplifier, int left) {
		MobEffectInstance instance = player.getEffect(effect);
		if (instance != null && instance.getAmplifier() == amplifier && instance.getDuration() <= left + 1) {
			player.removeEffect(effect);
		}
	}

	private static void overclockFx(ServerPlayer player, ServerLevel level, int left) {
		if (left % 2 != 0) {
			return;
		}
		double a = left * 0.55;
		double r = 0.55;
		ChronoFx.particles(level, player, MagicFx.EMBER, player.getX() + Math.cos(a) * r, player.getY() + 0.3 + (left % 10) * 0.15,
			player.getZ() + Math.sin(a) * r, 1, 0.0, 0.0, 0.0, 0.0);
		if (left % 6 == 0) {
			ChronoFx.particles(level, player, MagicFx.CRACKLE, player.getX(), player.getY() + 0.2, player.getZ(), 2, 0.25, 0.1, 0.25, 0.02);
		}
		if (left % 20 == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 0.35F, 2.0F);
		}
	}

	// ---------------------------------------------------------------- Time Bloom

	private static boolean bloom(ServerPlayer player, ChronoState state) {
		state.bloom = new TimeBloom(player.level(), player.blockPosition(), ChronoFx.style(player), player);
		state.bloom.start();
		return true;
	}

	// ---------------------------------------------------------------- HUD sync

	private static void sync(ServerPlayer player, ChronoState state, int now) {
		boolean due = !state.synced || (now - state.lastSync >= SYNC_INTERVAL && state.anythingTicking(now));
		if (!due || !ServerPlayNetworking.canSend(player, ChronoSync.TYPE)) {
			return;
		}
		int[] cooldownLeft = new int[ChronoSync.ABILITIES];
		int[] activeLeft = new int[ChronoSync.ABILITIES];
		int[] activeTotal = new int[ChronoSync.ABILITIES];
		for (int i = 0; i < ChronoSync.ABILITIES; i++) {
			cooldownLeft[i] = state.cooldownLeft(i, now);
		}
		if (state.stasis != null) {
			activeLeft[STASIS] = state.stasis.ticksLeft;
			activeTotal[STASIS] = state.stasis.duration;
		}
		if (state.overclockLeft > 0) {
			// held: kept short of full so the client's countdown between syncs never reaches the fade in or out
			activeLeft[OVERCLOCK] = state.overclockHeld ? OVERCLOCK_TICKS - SYNC_INTERVAL : state.overclockLeft;
			activeTotal[OVERCLOCK] = OVERCLOCK_TICKS;
		}
		if (state.bloom != null) {
			activeLeft[BLOOM] = state.bloom.ticksLeft;
			activeTotal[BLOOM] = TimeBloom.DURATION;
		}
		ServerPlayNetworking.send(player, new ChronoSync(cooldownLeft, state.cooldownTotal.clone(), activeLeft, activeTotal,
			state.ultimateLeft(now), state.ultimateTotal));
		state.synced = true;
		state.lastSync = now;
	}

	/** (Andy's pick D4, draining) every cooldown it has running ends now. */
	@Override
	public void refresh(ServerPlayer player) {
		resetCooldowns(player, state(player));
	}
}
