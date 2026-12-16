package com.jaymospowers.combat.strings;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.moves.MoveData;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.BetterCombatWeapons;
import com.jaymospowers.compat.ComboClashCompat;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Reason's own string engine (the Within, docs/Within-Strings-Plan.md; Andy's picks, 2026-12-14: "Reason's strings move
 * off Combo Clash onto our own engine"). A click in combat mode ({@link Blow}, sent by {@code client.compat.ComboClashClient}
 * where Combo Clash's client used to send its own) is the string's next blow, round and round, four places as before (a Z
 * Fighter's mode adds light blows before the fourth, {@link ComboClashCompat#comboIndex}). The engine decides the blow:
 * its place, the move it is (the Footings stance's, below), how long it winds up and recovers (from the move's speed),
 * who it lands on and when ({@link #land}), and what its move does to the body (ducking, hopping, sidestep). Reason's move
 * sets still draw and shape each blow ({@code compat.ClashMoveSet}, asked in order by {@link ComboClashCompat#ownSwing}),
 * and the landing goes through {@code ComboClashCompat}'s hooks, so the poise, the flinch, the heavy's throw, the
 * launcher, the Killing Cleave and the move's own effects ({@code combat.moves.MoveEffects}) land as they did.
 *
 * <p><b>What still goes through Combo Clash.</b> It is still installed, and the engine keeps each blow in Combo Clash's
 * state (the blow under way, when it lands and when the next may go) as Combo Clash's own string did
 * ({@link ComboClashCompat#engineBlow}): the held heavy, the feint, the riposte, the dash and dodge cancels, the flinch
 * and the recovery all read and change that state, and keep working unchanged. Combo Clash starts no blow of a player's
 * string (its M1 hook says no) and its own landing of one stands aside ({@code CombatManagerMixin}). Its combat mode
 * switch, block and perfect block, its dash in the air, its evasive, its stun and its hit feel are still its own, and a
 * blow none of our sets throws still plays its motion ({@link ComboClashCompat#clashMotion}).
 *
 * <p><b>Timing from the move data.</b> A blow's wind-up comes from the {@code speed} of the move it will be
 * ({@link #predict}: quick, medium or heavy, {@link #IMPACT}) and the weapon's attack speed ({@link #pace}); a riposte or
 * the other grip still quickens or slows it ({@link ComboClashCompat#swingRate}). After a blow that met someone, the
 * wait before the next goes by the speed of the move it turned out to be ({@link #RECOVERY}); a miss and a heavy keep
 * their own recoveries ({@code combat.Tempo}).
 *
 * <p><b>Properties that move the body.</b> A {@code ducking} move lets high blows pass over in its active frames, a
 * {@code hopping} one low blows under ({@link #evades}), and a {@code sidestep} one steps off the line as it starts.
 *
 * <p><b>The Footings stance</b> ({@link Footings}). In it the move each blow throws is the next of the footing stood in,
 * the last of a footing's moves is that footing's finisher, and the blow leaves the fighter in the footing its move ends
 * in. A short step between footings holds the next blow back for {@link Footings#STEP_TICKS}.
 *
 * <p><b>Cancels and links, for abilities.</b> Abilities aren't worked into strings yet. For that step the engine says
 * where in a blow a player is ({@link #window}), whether a link may go ({@link #linkable}), lets a move cut the blow where
 * that's allowed and keep the string's place ({@link #cancelInto}), and tells listeners as each blow starts and comes
 * through ({@link #onBlow}).
 */
public final class StringEngine {
	/** A string is still going this long after its last blow (ticks): past it the next blow is the first again. */
	public static final int STRING_TICKS = 26;
	/** The places of the string before it goes round: three blows and the finisher. */
	public static final int PLACES = 4;
	/** A click this many ticks or less before the next blow may go waits for it and goes then. */
	static final int BUFFER = 5;
	/** No target sent with a blow. */
	public static final int NO_TARGET = -1;
	/** Ticks from a blow's start to its landing, by its move's speed (quick, medium, heavy), at {@link #PACE_SPEED}. */
	static final int[] IMPACT = {4, 5, 8};
	/** Ticks from a blow that met someone to the next one's start, by the speed of the move it was, at {@link #PACE_SPEED}. */
	static final int[] RECOVERY = {4, 6, 9};
	/** The attack speed {@link #IMPACT} and {@link #RECOVERY} are for (a sword's); a weapon goes quicker or slower within these bounds. */
	static final float PACE_SPEED = 1.6F, PACE_MIN = 0.75F, PACE_MAX = 1.35F;
	/** The string's reach beyond the weapon's own (blocks), and how far off the look a foe can be and still be struck. */
	static final double REACH_SLACK = 0.5, CONE_COS = 0.55;
	/** The most bodies one blow lands on. */
	static final int MOST_STRUCK = 4;
	/** A light blow's stagger, and a heavy's (ticks, through the poise and the flinch: {@link ComboClashCompat#stunTicks}). */
	static final int LIGHT_STUN = com.jaymospowers.combat.Tempo.MOB_FLINCH, HEAVY_STUN = 14;
	/** A blow's hit stop as every client feels it (ticks): a plain one's, a heavy's. */
	static final int LIGHT_STOP = ComboClashCompat.LIGHT_STOP, HEAVY_STOP = 4;
	/** A blow's push on what it lands on (blocks a tick along): only a nudge, so the next blow still reaches. */
	static final double NUDGE = ComboClashCompat.FINISHER_ALONG;
	/** How far a sidestep move steps off the line (blocks a tick, along the ground); a step between footings, half that. */
	static final double SIDESTEP = 0.45;
	/** A move's active frames: from this many ticks before it lands until this many after. */
	static final int ACTIVE_BEFORE = 3, ACTIVE_AFTER = 2;

	/** Client to server: the attack key in combat mode, the next blow: at {@code target} (an entity id, or {@link #NO_TARGET}), Jump held or not. */
	public record Blow(int target, boolean jump) implements CustomPacketPayload {
		public static final Type<Blow> TYPE = new Type<>(JaymosPowers.id("string_blow"));
		public static final StreamCodec<ByteBuf, Blow> CODEC = StreamCodec.composite(ByteBufCodecs.INT, Blow::target, ByteBufCodecs.BOOL,
			Blow::jump, Blow::new);

		@Override
		public Type<Blow> type() {
			return TYPE;
		}
	}

	/** Where in a blow a player is ({@link #window}): an ability may cut or follow a blow by these. */
	public enum Window {
		/** No blow under way, and the last one's recovery is over. */
		NONE,
		/** The blow is on its way in (or a heavy is held wound up): a cancel takes it back unthrown. */
		WIND_UP,
		/** The blow is coming out: nothing cuts it. */
		ACTIVE,
		/** After the blow, before the next may start: a cancel or a link goes from here. */
		RECOVERY
	}

	/** Told as a blow of a player's string starts and as it comes through ({@link #onBlow}). */
	public interface Listener {
		/** {@code player}'s blow started; {@code move} the move it is (null where the move data doesn't know it); {@code fourth}, a finisher. */
		default void started(ServerPlayer player, MoveData.@Nullable Move move, boolean fourth) {
		}

		/** {@code player}'s blow came through: {@code struck} how many it landed on (0, a miss). */
		default void landed(ServerPlayer player, MoveData.@Nullable Move move, int struck) {
		}
	}

	/** Each player's string. Times are on Combo Clash's clock ({@link ComboClashCompat#clashNow}) unless said otherwise. */
	private static final class State {
		/** The string's place of the last blow (-1: none yet). */
		int index = -1;
		/** When the blow under way started ({@link Long#MIN_VALUE}: none), and whether it has come through (or was cut). */
		long start = Long.MIN_VALUE;
		boolean landed = true;
		/** When it came through. */
		long landedAt = Long.MIN_VALUE;
		/** Its variant as the move sets are told it, and its target as clicked. */
		int variant;
		int target = NO_TARGET;
		/** How many the last blow landed on. */
		int struck;
		/** How much quicker than {@link #PACE_SPEED} the weapon went as the blow started. */
		float pace = 1.0F;
		/** The move under way, as the move data knows it (null: unknown). */
		MoveData.@Nullable Move move;
		/** A click waiting for its turn: its target, Jump, and when it was made (game time; -1: none). */
		int buffered = NO_TARGET;
		boolean bufferedJump;
		long bufferedAt = -1L;
		/** A click too early even to wait, with the key still held: it goes as the blow before is done, if still held. */
		boolean early;
		int earlyTarget = NO_TARGET;
		boolean earlyJump;
		/** Until when (game time) a step between footings holds the next blow back. */
		long steppedUntil;
		/** Each footing's next move in the Footings stance (by {@link Footings.Footing#ordinal}). */
		final int[] footingPlace = new int[Footings.Footing.values().length];
		/** The pick the Footings stance put in for the blow being started ({@link StringPicks#DEFAULT}: none), and whether it's its footing's last. */
		int footingPick = StringPicks.DEFAULT;
		boolean footingLast;

		/** Nothing under way, waiting or kept: the tick passes it by. */
		boolean idle() {
			return this.landed && this.start == Long.MIN_VALUE && this.index < 0 && this.bufferedAt < 0L && !this.early;
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
	private static boolean running;

	private StringEngine() {
	}

	/** The phase of the server's end of tick the engine's blows land in: after {@link ComboClashCompat#EARLY}, before Combo Clash's. */
	static final net.minecraft.resources.Identifier LANDING = JaymosPowers.id("string_landing");

	/**
	 * Whether the engine runs Reason's strings: Combo Clash, whose combat mode it goes by, is installed and its state can be
	 * reached ({@link ComboClashCompat#engineReady}; if that's lost, Combo Clash's own strings take over again).
	 */
	public static boolean on() {
		return running && ComboClashCompat.engineReady();
	}

	/** From {@code ComboClashCompat.init}, once Combo Clash's state can be reached: the engine takes Reason's strings. */
	public static void init() {
		if (running) {
			return;
		}
		running = true;
		PayloadTypeRegistry.serverboundPlay().register(Blow.TYPE, Blow.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Blow.TYPE, (payload, ctx) -> clicked(ctx.player(), payload.target(), payload.jump()));
		// After ComboClashCompat's early phase (which holds a heavy wound up before this looks at its landing) and before
		// Combo Clash's own end of tick, in the default phase. Andy (2026-12-15, combat mode on): "I CANT ATTACK ANYONE?".
		// On the tick a blow lands Combo Clash's tickAction puts the action back to NONE; run after it, this read every blow
		// as cut short (blowStart no longer its start) and none ever landed.
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(ComboClashCompat.EARLY, LANDING);
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(LANDING, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ServerTickEvents.END_SERVER_TICK.register(LANDING, server -> {
			if (STATES.isEmpty()) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(StringEngine::allowDamage);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				STATES.remove(player.getUUID());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
	}

	private static State state(ServerPlayer player) {
		return STATES.computeIfAbsent(player.getUUID(), id -> new State());
	}

	/** Tells {@code listener} as blows start and come through, for abilities worked into strings. */
	public static void onBlow(Listener listener) {
		LISTENERS.add(listener);
	}

	// ---- the string -------------------------------------------------------------------------------------------------

	/** The attack key in combat mode: the next blow now, or as soon as it may go. */
	private static void clicked(ServerPlayer player, int target, boolean jump) {
		if (!on() || !mayStrike(player)) {
			return;
		}
		State state = state(player);
		long wait = waitFor(player, state);
		if (wait <= 0L) {
			start(player, state, target, jump);
			return;
		}
		if (wait <= BUFFER) {
			state.buffered = target;
			state.bufferedJump = jump;
			state.bufferedAt = player.level().getGameTime();
		} else {
			state.early = true;
			state.earlyTarget = target;
			state.earlyJump = jump;
		}
	}

	/** Whether {@code player} may start a blow of the string just now (what Combo Clash's M1 hook was asked for its string). */
	private static boolean mayStrike(ServerPlayer player) {
		return player.isAlive() && com.jaymospowers.combat.CombatStance.on(player) && !player.isSpectator() && !ComboClashCompat.cantFight(player)
			&& !com.jaymospowers.power.chrono.ChronoFlow.stunned(player) && !ComboClashCompat.clashStunned(player)
			&& !com.jaymospowers.core.finisher.Finishers.busy(player);
	}

	/** Ticks until {@code player}'s next blow may start (0 or less: now). */
	private static long waitFor(ServerPlayer player, State state) {
		long now = ComboClashCompat.clashNow(player);
		long wait = Math.max(ComboClashCompat.blowReady(player) - now, state.steppedUntil - player.level().getGameTime());
		if (!state.landed && ComboClashCompat.blowStart(player) == state.start) {
			// (a blow still on its way in: at least until it lands, and a tick more)
			int impact = ComboClashCompat.blowImpact(player);
			wait = Math.max(wait, state.start + Math.max(impact, 0) - now + 1L);
		}
		return wait;
	}

	private static void start(ServerPlayer player, State state, int target, boolean jump) {
		state.buffered = NO_TARGET;
		state.bufferedAt = -1L;
		state.early = false;
		long now = ComboClashCompat.clashNow(player);
		boolean going = state.index >= 0 && now - ComboClashCompat.lastBlow(player) <= STRING_TICKS;
		if (!going) {
			stringOver(state);
		}
		int place = going ? (state.index + 1) % PLACES : 0;
		// (a Z Fighter's mode holds the fourth back for its extra light blows: the place it gives is the one kept)
		ComboClashCompat.starting(player);
		place = ComboClashCompat.comboIndex(place);
		// (the Footings stance: the move is the next of the footing stood in, if it has any; its last is the finisher)
		state.footingPick = StringPicks.DEFAULT;
		state.footingLast = false;
		if (Footings.uses(player)) {
			footingPick(player, state);
		}
		boolean fourth = state.footingPick != StringPicks.DEFAULT ? state.footingLast : place == PLACES - 1;
		int variant = ComboClashCompat.variant(fourth ? jump ? ComboClashCompat.UPPERCUT : ComboClashCompat.FOURTH : place);
		MoveData.Move predicted = predict(player, ComboClashCompat.blowNumber(player), fourth);
		int speed = speed(predicted);
		float pace = pace(player);
		int impact = Math.max(1, Math.round(IMPACT[speed] / pace));
		int recovery = Math.max(1, Math.round(RECOVERY[speed] / pace));
		long started = ComboClashCompat.engineBlow(player, variant, impact, recovery);
		if (started == Long.MIN_VALUE) {
			state.footingPick = StringPicks.DEFAULT;
			return;
		}
		state.index = place;
		state.start = started;
		state.landed = false;
		state.landedAt = Long.MIN_VALUE;
		state.variant = variant;
		state.target = target;
		state.struck = 0;
		state.pace = pace;
		try {
			// (a riposte is quicker, the other grip slower or quicker: they set the landing themselves, and the rate the motion plays at)
			float rate = ComboClashCompat.swingRate(player, (float) IMPACT[1] / impact);
			boolean ours = ComboClashCompat.ownSwing(player, rate);
			ComboClashCompat.clashMotion(player, ours, variant, rate);
			// (the whoosh waits for the swing to go: a key still down then holds the blow wound up, and it's heard on the let-go)
			float pitch = 1.3F + player.getRandom().nextFloat() * 0.2F;
			if (!ComboClashCompat.swingSound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.35F, pitch)) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS,
					0.35F, pitch);
			}
		} finally {
			state.footingPick = StringPicks.DEFAULT;
		}
		MoveData.Thrown thrown = MoveData.current(player);
		state.move = thrown != null ? thrown.move : predicted;
		if (state.move != null && state.move.has("sidestep")) {
			sidestep(player);
		}
		for (Listener listener : LISTENERS) {
			listener.started(player, state.move, fourth);
		}
	}

	/** How much quicker than {@link #PACE_SPEED} {@code player}'s weapon goes (within {@link #PACE_MIN} and {@link #PACE_MAX}). */
	private static float pace(ServerPlayer player) {
		return Mth.clamp((float) player.getAttributeValue(Attributes.ATTACK_SPEED) / PACE_SPEED, PACE_MIN, PACE_MAX);
	}

	private static void tick(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.idle()) {
			return;
		}
		long now = ComboClashCompat.clashNow(player);
		if (!state.landed) {
			if (ComboClashCompat.blowStart(player) != state.start) {
				// cut short before it landed (a dodge, a dash, a feint, a flinch, a daze, a move): the string keeps its place
				state.landed = true;
				state.start = Long.MIN_VALUE;
			} else if (!com.jaymospowers.combat.CombatStance.on(player) || ComboClashCompat.cantFight(player)
				|| com.jaymospowers.core.finisher.Finishers.busy(player)) {
				// (out of combat mode, out of the fight, or into an execution: the blow under way goes)
				ComboClashCompat.daze(player, 0);
				ComboClashCompat.blowOver(player, state.start);
				state.landed = true;
				state.start = Long.MIN_VALUE;
			} else {
				int impact = ComboClashCompat.blowImpact(player);
				if (impact >= 0 && now - state.start >= impact) {
					land(player, state, now);
				}
			}
		}
		if (state.landed && state.start != Long.MIN_VALUE && now >= ComboClashCompat.blowReady(player)) {
			// its recovery is over: Combo Clash's state lets go of it
			ComboClashCompat.blowOver(player, state.start);
			state.start = Long.MIN_VALUE;
		}
		if (state.landed && state.index >= 0 && now - ComboClashCompat.lastBlow(player) > STRING_TICKS) {
			stringOver(state);
		}
		long time = player.level().getGameTime();
		if (state.bufferedAt >= 0L) {
			if (time - state.bufferedAt > BUFFER + 1) {
				state.bufferedAt = -1L;
			} else if (waitFor(player, state) <= 0L && mayStrike(player)) {
				start(player, state, state.buffered, state.bufferedJump);
				return;
			}
		}
		if (state.early) {
			if (!ComboClashCompat.attackDown(player)) {
				// let go before its turn: it was only an early click
				state.early = false;
			} else if (waitFor(player, state) <= 0L && mayStrike(player)) {
				start(player, state, state.earlyTarget, state.earlyJump);
			}
		}
	}

	/** The string is over (a pause, or the launcher): the next blow is the first, and each footing's moves start from their first again. */
	private static void stringOver(State state) {
		state.index = -1;
		Arrays.fill(state.footingPlace, 0);
	}

	// ---- the blow landing -------------------------------------------------------------------------------------------

	/** The blow comes through: on everyone it takes in, in front within reach, the one locked onto or aimed at first. */
	private static void land(ServerPlayer player, State state, long now) {
		state.landed = true;
		state.landedAt = now;
		int struck = 0;
		ComboClashCompat.beforeHit(player);
		try {
			ServerLevel level = player.level();
			for (LivingEntity target : targets(player, state.target)) {
				if (strike(level, player, state, target)) {
					struck++;
				}
			}
		} finally {
			// (the recovery before the next blow, combat.Tempo: a quick one after a hit, a long one after a miss)
			ComboClashCompat.afterHit(player);
		}
		state.struck = struck;
		// (the Footings stance: the blow leaves you in the footing its move ends in)
		if (Footings.uses(player) && state.move != null) {
			Footings.set(player, Footings.current(player).after(state.move.footing()));
		}
		if (struck > 0 && !ComboClashCompat.held(player)) {
			// (after a blow that met someone the wait goes by the move it turned out to be; a heavy keeps its own)
			ComboClashCompat.readyAt(player, now + Math.max(1, Math.round(RECOVERY[speed(state.move)] / state.pace)));
		}
		for (Listener listener : LISTENERS) {
			listener.landed(player, state.move, struck);
		}
	}

	/** {@code player}'s blow on {@code target}: true if it landed on it (or met Combo Clash's block). */
	private static boolean strike(ServerLevel level, ServerPlayer player, State state, LivingEntity target) {
		boolean heavy = ComboClashCompat.held(player);
		ItemStack weapon = player.getMainHandItem();
		DamageSource source = player.damageSources().playerAttack(player);
		float base = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		base = EnchantmentHelper.modifyDamage(level, weapon, target, source, Math.max(0.0F, base));
		float damage = ComboClashCompat.blowDamage(player, target, state.variant, base);
		ComboClashCompat.hittingOurs(player, target, damage);
		try {
			if (target instanceof ServerPlayer defender && ComboClashCompat.blocking(defender)) {
				// (Combo Clash's block, which bare hands and the weapons our guard can't raise still hold up, meets the blow; a
				// heavy or a lunge has already let it down, ComboClashCompat#beforeHit)
				boolean parry = ComboClashCompat.parryWindow(defender);
				ComboClashCompat.clashFeel(parry ? "PARRY" : "BLOCK", parry ? defender : player, parry ? player : defender, LIGHT_STOP);
				level.playSound(null, defender.getX(), defender.getY(), defender.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS,
					0.7F, parry ? 1.4F : 1.0F);
				if (parry) {
					ComboClashCompat.daze(player, com.jaymospowers.combat.Tempo.FLINCH_ATTACK);
				}
				return true;
			}
			Vec3 moving = target.getDeltaMovement();
			target.setInvulnerableTime(0);
			if (!target.hurtServer(level, source, damage)) {
				return false;
			}
			player.setLastHurtMob(target);
			EnchantmentHelper.doPostAttackEffectsWithItemSource(level, target, source, weapon);
			if (!weapon.isEmpty() && weapon.isDamageableItem()) {
				weapon.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
			}
			if (target instanceof ServerPlayer victim) {
				// (Combo Clash's blows filled the evasive meter: so do ours)
				ComboClashCompat.fillEvasive(victim);
			}
			// the flinch, through the poise (a mob's poise takes the first few; a player winding up a riposte trades)
			int stun = ComboClashCompat.stunTicks(target, heavy ? HEAVY_STUN : LIGHT_STUN);
			if (stun > 0) {
				ComboClashCompat.clashStun(target, stun);
			}
			ComboClashCompat.clashFeel(heavy ? "HEAVY" : "LIGHT", player, target, heavy ? HEAVY_STOP : LIGHT_STOP);
			sound(level, target, heavy, damage);
			// (only a nudge: the string's next blow still reaches; the heavy's and the sets' throws are landedOn's)
			Vec3 away = new Vec3(target.getX() - player.getX(), 0.0, target.getZ() - player.getZ());
			away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();
			Vec3 nudge = ComboClashCompat.steady(target) ? Vec3.ZERO : away.scale(NUDGE);
			target.setDeltaMovement(moving.x * 0.5 + nudge.x, Math.min(target.getDeltaMovement().y, Math.max(moving.y, 0.0)), moving.z * 0.5 + nudge.z);
			target.syncVelocity = true;
			ComboClashCompat.landedOn(player, target, state.variant, damage);
			return true;
		} finally {
			ComboClashCompat.hitDone();
		}
	}

	/** How it sounds as it lands: quieter and higher the less it does ({@link ComboClashCompat#HIT_VOLUME}), a heavy's thud whole. */
	private static void sound(ServerLevel level, LivingEntity target, boolean heavy, float damage) {
		float weight = heavy ? 1.0F : Mth.clamp(damage / ComboClashCompat.HIT_FULL_DAMAGE, ComboClashCompat.HIT_LEAST, 1.0F);
		level.playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
			heavy ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS,
			ComboClashCompat.HIT_VOLUME * weight, 1.0F + ComboClashCompat.HIT_LIGHT_PITCH * (1.0F - weight));
	}

	/**
	 * Who {@code player}'s blow takes in: the one locked onto, then the one aimed at, if in reach; then the rest in front
	 * within reach, most in front first, at most {@link #MOST_STRUCK}. A bystander the swing passes over
	 * ({@code combat.StrayBlows}) and, locked on, anyone but the locked foe ({@code combat.LockedSwings}) are left out.
	 */
	private static List<LivingEntity> targets(ServerPlayer player, int aimed) {
		ItemStack held = player.getMainHandItem();
		double reach = Math.max(player.entityInteractionRange(), BetterCombatWeapons.LOADED && !held.isEmpty()
			? BetterCombatWeapons.reach(player, held) : 0.0) + REACH_SLACK;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		List<LivingEntity> out = new ArrayList<>();
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked != null && fits(player, locked, eye, look, reach)) {
			out.add(locked);
		}
		if (aimed != NO_TARGET && player.level().getEntity(aimed) instanceof LivingEntity living && !out.contains(living)
			&& fits(player, living, eye, look, reach) && com.jaymospowers.combat.LockedSwings.strikes(player, living)) {
			out.add(living);
		}
		List<LivingEntity> near = new ArrayList<>(player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach),
			e -> !out.contains(e) && fits(player, e, eye, look, reach) && com.jaymospowers.combat.LockedSwings.strikes(player, e)
				&& !com.jaymospowers.combat.StrayBlows.spared(player, e)));
		near.sort((a, b) -> Double.compare(facing(b, eye, look), facing(a, eye, look)));
		for (LivingEntity e : near) {
			if (out.size() >= MOST_STRUCK) {
				break;
			}
			out.add(e);
		}
		return out;
	}

	/** How straight in front of {@code eye}'s {@code look} {@code e} stands (1 dead ahead). */
	private static double facing(LivingEntity e, Vec3 eye, Vec3 look) {
		Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
		return to.lengthSqr() < 1.0E-6 ? 1.0 : to.normalize().dot(look);
	}

	private static boolean fits(ServerPlayer player, LivingEntity target, Vec3 eye, Vec3 look, double reach) {
		if (target == player || !target.isAlive() || target.isSpectator() || !target.isPickable() || target.isPassengerOfSameVehicle(player)
			|| target instanceof net.minecraft.world.entity.decoration.ArmorStand && target.isInvisible()) {
			return false;
		}
		AABB box = target.getBoundingBox();
		Vec3 nearest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
		if (nearest.distanceToSqr(eye) > reach * reach) {
			return false;
		}
		Vec3 to = box.getCenter().subtract(eye);
		if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(look) < CONE_COS && !box.inflate(0.3).contains(eye.add(look.scale(Math.min(reach, to.length()))))) {
			return false;
		}
		return player.hasLineOfSight(target);
	}

	// ---- timing from the move data ----------------------------------------------------------------------------------

	/** A move's speed as a place in {@link #IMPACT} and {@link #RECOVERY}: quick 0, medium 1 (and unknown), heavy 2. */
	static int speed(MoveData.@Nullable Move move) {
		return move == null ? 1 : move.quick() ? 0 : move.heavy() ? 2 : 1;
	}

	/**
	 * The move {@code player}'s {@code blow}th blow (from 1) will be, before its set throws it, where that can be told
	 * ahead: the pick for its place (the Footings stance's, else the string's) of a weapon Better Combat knows, a Z
	 * Fighter's picked move, a boxing style's picked punch. Null otherwise (the weapon's own string, a set's own choice):
	 * that blow then winds up at medium pace, and its recovery still goes by the move it turned out to be.
	 */
	static MoveData.@Nullable Move predict(ServerPlayer player, int blow, boolean fourth) {
		try {
			ItemStack held = player.getMainHandItem();
			if (!held.isEmpty()) {
				List<String> attacks = BetterCombatClash.attacks(held);
				int own = BetterCombatClash.own(held);
				if (own <= 0) {
					return null;
				}
				String group = MoveData.betterCombat(attacks.subList(0, own));
				Integer picked = group == null ? null : StringPicks.picked(player, held, blow, fourth, attacks.size());
				return group != null && picked != null && picked < own ? MoveData.move(group, picked) : null;
			}
			String kind = StringPicks.activeKind(player);
			if (kind.equals(StringPicks.ZFIGHTER)) {
				Integer move = StringPicks.zPicked(player, blow, fourth, com.jaymospowers.power.zfighter.ZFighterCombo.pickableMoves(player));
				return move == null ? null : MoveData.move("zfighter_bare", move);
			}
			com.jaymospowers.boxing.Boxing.Style style = com.jaymospowers.boxing.Boxing.style(player);
			if (style != null && kind.equals(StringPicks.fistKind(style))) {
				com.jaymospowers.boxing.Boxing.Punch punch = StringPicks.fistPicked(player, style, blow, fourth);
				MoveData.Group group = MoveData.group("boxing_" + style.id);
				return punch == null || group == null ? null : group.move(group.index("Boxing.Punch." + punch.name()));
			}
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't tell which move a blow will be; it goes at medium pace", e);
		}
		return null;
	}

	// ---- the Footings stance ----------------------------------------------------------------------------------------

	/** Puts the pick of the footing {@code player} stands in for this blow in {@code state}, moving that footing on to its next. */
	private static void footingPick(ServerPlayer player, State state) {
		Footings.Footing footing = Footings.current(player);
		List<Integer> moves = Footings.moves(player, StringPicks.activeKind(player), footing);
		if (moves.isEmpty()) {
			return;
		}
		int at = Math.floorMod(state.footingPlace[footing.ordinal()], moves.size());
		state.footingPlace[footing.ordinal()] = at + 1;
		state.footingPick = moves.get(at);
		state.footingLast = at == moves.size() - 1;
	}

	/**
	 * The pick the Footings stance puts in for the blow {@code player} is starting just now, or null: none (not in the
	 * stance, or the footing stood in has no moves). {@link StringPicks} asks this before the string's own picks.
	 */
	public static @Nullable Integer footingPick(Player player) {
		if (!(player instanceof ServerPlayer server)) {
			return null;
		}
		State state = STATES.get(server.getUUID());
		return state == null || state.footingPick == StringPicks.DEFAULT ? null : state.footingPick;
	}

	/** Whether {@code player} is in a blow of the string (till it lands) or a step just now ({@link Footings#step}). */
	public static boolean busy(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state != null && (!state.landed && ComboClashCompat.blowStart(player) == state.start
			|| player.level().getGameTime() < state.steppedUntil);
	}

	/** {@code player} stepped to another footing ({@link Footings#step}): no blow starts for {@code ticks}, and the step is taken. */
	static void stepped(ServerPlayer player, int ticks) {
		State state = state(player);
		state.steppedUntil = player.level().getGameTime() + ticks;
		// (a short step the way the new lead foot goes)
		Footings.Footing footing = Footings.current(player);
		Vec3 side = Vec3.directionFromRotation(0.0F, player.getYRot() + (footing.leftLead ? -90.0F : 90.0F));
		player.push(side.x * SIDESTEP * 0.5, 0.0, side.z * SIDESTEP * 0.5);
		player.syncVelocity = true;
	}

	// ---- properties that move the body ------------------------------------------------------------------------------

	/** A sidestep move steps off the line as it starts: to the side of the lead foot in the Footings stance, else to the right. */
	private static void sidestep(ServerPlayer player) {
		boolean left = Footings.uses(player) && Footings.current(player).leftLead;
		Vec3 side = Vec3.directionFromRotation(0.0F, player.getYRot() + (left ? -90.0F : 90.0F));
		player.push(side.x * SIDESTEP, 0.0, side.z * SIDESTEP);
		player.syncVelocity = true;
	}

	/**
	 * Whether {@code player}'s blow lets {@code source} pass: a ducking move under a high blow, a hopping one over a low
	 * blow, in its active frames ({@link #ACTIVE_BEFORE} ticks before it lands until {@link #ACTIVE_AFTER} after).
	 */
	public static boolean evades(ServerPlayer player, DamageSource source) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.move == null || state.start == Long.MIN_VALUE) {
			return false;
		}
		boolean ducking = state.move.has("ducking"), hopping = state.move.has("hopping");
		if (!ducking && !hopping) {
			return false;
		}
		long now = ComboClashCompat.clashNow(player);
		if (state.landed) {
			if (state.landedAt == Long.MIN_VALUE || now - state.landedAt > ACTIVE_AFTER) {
				return false;
			}
		} else if (ComboClashCompat.blowStart(player) != state.start || now < state.start + ComboClashCompat.blowImpact(player) - ACTIVE_BEFORE) {
			return false;
		}
		int line = com.jaymospowers.combat.GuardStances.line(player, source);
		return ducking && line == com.jaymospowers.combat.GuardStances.HIGH || hopping && line == com.jaymospowers.combat.GuardStances.LOW;
	}

	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer player) || STATES.isEmpty() || !(source.getEntity() instanceof LivingEntity attacker)
			|| source.getDirectEntity() != attacker || attacker == player || !evades(player, source)) {
			return true;
		}
		// (it passes over or under: a whiff, heard)
		player.level().playSound(null, player.getX(), player.getY() + 0.5, player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, attacker.getSoundSource(),
			0.8F, 0.8F);
		return false;
	}

	// ---- cancels and links ------------------------------------------------------------------------------------------

	/** Where in a blow {@code player} is just now. */
	public static Window window(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.start == Long.MIN_VALUE) {
			return Window.NONE;
		}
		long now = ComboClashCompat.clashNow(player);
		if (!state.landed) {
			if (ComboClashCompat.blowStart(player) != state.start) {
				return Window.NONE;
			}
			return ComboClashCompat.heavyUnderWay(player) || now < state.start + ComboClashCompat.blowImpact(player) - ACTIVE_BEFORE
				? Window.WIND_UP : Window.ACTIVE;
		}
		return now < ComboClashCompat.blowReady(player) ? Window.RECOVERY : Window.NONE;
	}

	/** Whether a link may go from {@code player}'s blow just now: in its recovery, after a blow that landed on someone. */
	public static boolean linkable(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state != null && state.struck > 0 && window(player) == Window.RECOVERY;
	}

	/**
	 * A move cuts {@code player}'s blow to go itself (an ability worked into the string): in its wind-up or its recovery, not
	 * as it comes out. A blow on its way in is drawn back (nothing of it lands), the wait before the next blow is gone, and
	 * the string keeps its place, so the next click throws its next blow. True if the move may go now (also with no blow
	 * under way); false, and nothing done, while the blow is coming out.
	 */
	public static boolean cancelInto(ServerPlayer player) {
		Window window = window(player);
		if (window == Window.ACTIVE) {
			return false;
		}
		State state = STATES.get(player.getUUID());
		if (window == Window.WIND_UP) {
			ComboClashCompat.daze(player, 0);
		}
		if (state != null && window != Window.NONE) {
			ComboClashCompat.blowOver(player, state.start);
			ComboClashCompat.readyAt(player, ComboClashCompat.clashNow(player));
			state.landed = true;
			state.start = Long.MIN_VALUE;
		}
		return true;
	}
}
