package com.jaymospowers.stamina;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * (0.15.5) Feathers: the pack's stamina, our own after the ideas of Elenai's Feathers and Darkona's Feathers of
 * Fatigue (both Forge/NeoForge only and GPL / NC-SA, so nothing of theirs is copied; see {@code docs/dodge.md}). A row
 * of feathers above the hunger bar, two to an icon, that dodges ({@link Dodge}) and powers spend.
 * <ul>
 * <li><b>One bar</b> (Andy, 2026-11-30: "having two stamina systems doesnt make sense"): sprinting spends it too, in place
 * of Jaymo's Kitchen's own wind ({@link #breathe}), down to {@link #SPRINT_FLOOR}, so a run never leaves you unable to
 * dodge. Armour no longer shrinks it (it still tires you, {@link Exertion}).</li>
 * <li><b>Held back</b>: hunger, heat, drowned lungs and (Andy's Kingdom Come pick m6) wounds each keep part of it from
 * you, and the bar shows which ({@link #HUNGER}, {@link #HEAT}, {@link #WATER}, {@link #WOUNDS}).</li>
 * <li><b>Endurance</b> (Jaymo's Kingdoms' attribute) makes it longer, up to {@link #ENDURANCE_MAX} more.</li>
 * <li><b>Regeneration</b>: one feather every {@link #REGEN_TICKS}, times {@link #CALM_REGEN} (Andy, 2026-12-04: "increase the
 * stamina regen across the board outside of combat"), after a pause ({@link #REGEN_DELAY}, times {@link #CALM_PAUSE}) that grows
 * with each spend in a row ({@link #REGEN_DELAY_STEP}, at most {@link #REGEN_DELAY_MAX}). In a fight ({@code core.ArmourWear#inCombat})
 * it keeps coming back just the same (Andy, 2026-12-08: "stamina (wind) should ... [keep refilling] even during combat as long
 * as you are not actively casting or swinging. this way players dont run out of stamina every fight"), with the same pauses,
 * and Endurance makes it faster still (Jaymo's Kingdoms' {@code Stats.fightRegen}: half as fast again at 100; "in combat regen
 * speed is scaled with endurance stat"). Only while you're <b>acting</b> in a fight ({@link #acting}) does it stop: a swing
 * from its start until {@link #ACT_AFTER} after it (Better Combat's, a blow of the string, a fist, a kick, shove or bash, a heavy
 * or a bash held charged the whole time it's held), a power's key held or pressed, a spell being cast or channelled. A guard
 * held, a power left running and blows taken don't stop it. Cold (snowy ground, freezing) halves it; hunger doesn't slow it
 * (Andy, 2026-12-15: "the held-back part is enough"). A long enough sleep refills everything.</li>
 * <li><b>Strain</b>: with no feathers left you can still spend {@link #STRAIN_MAX} more, as red feathers; they're paid
 * back first, at half speed (twice as fast standing still or crouching). Anything left to spend lets one more move
 * through, but a move that runs past the strain leaves you <b>exhausted</b>: nothing more until the row is
 * {@link #RECOVER_SHARE} full again.</li>
 * <li><b>Heat</b>: in the Nether (without Fire Resistance) {@link #NETHER_PENALTY} feathers are held back.</li>
 * <li><b>Bonus</b>: powers can add golden feathers on top ({@link #addBonus}); they're spent first and regrow last.</li>
 * <li><b>Wear and tear</b> ({@link #drain}): what tires a body a little at a time (fighting and running in armour,
 * {@link Exertion}) comes off the same way a spend does, in parts of a feather and without the pause a spend brings.
 * Run dry by either road and the grip goes too ({@link #spent}): the next blow taken knocks the weapon from the hand.</li>
 * </ul>
 * The server keeps the numbers and syncs them to the owner only ({@link #STATE}, packed by {@link #pack}); both sides
 * read them through {@link #canSpend} and friends.
 */
public final class Feathers {
	// ===== the knobs ================================================================================================
	/**
	 * How many times today's wind a body holds (Andy, 2026-12-17: "triple the amount of wind players can draw from. it runs out
	 * too quickly"). Costs stay as they were, so each move takes a third as much of the bar; the refill, what holds part of it back,
	 * the golden bonus and the strain all grew with it so each keeps its share and empty to full takes as long as before. Endurance
	 * still adds only {@link #ENDURANCE_MAX} (his pick).
	 */
	public static final int SCALE = 3;
	/** A full row (points; 60, three times the old ten icons of two). */
	public static final int MAX = 20 * SCALE;
	/** The most Endurance adds to a full row (not scaled: Andy's pick). */
	public static final int ENDURANCE_MAX = 10;
	/** Sprinting: spent a tick (a full row lasts a minute), and where it stops (or this share of what you can hold, if less). */
	static final float SPRINT_COST = 0.05F, SPRINT_FLOOR_SHARE = 0.3F;
	static final int SPRINT_FLOOR = 6 * SCALE;
	/** Stopped by the floor, you sprint again once this much over it; and no regrowth for this long after a sprint (ticks). */
	static final int SPRINT_AGAIN = 2 * SCALE, SPRINT_DELAY = 20;
	/** Adrenaline burns the row: a full one lasts about 30 seconds standing (spent a tick). */
	static final float BURN = MAX / 600.0F;
	/** Run dry, you're slowed this long (ticks). */
	static final int WINDED_TICKS = 60;
	/**
	 * Hunger holds back nothing until the food bar is under {@link #HUNGER_FROM} (half full), then a share that grows to
	 * {@link #HUNGER_MOST} of the row at empty (Andy, 2026-12-15: at 3 drumsticks it held back 70%; now 30%).
	 */
	static final float HUNGER_MOST = 0.75F;
	static final int HUNGER_FROM = 10;
	/** A ki ward held by someone with no ki: concentration for this long (ticks), spending this a tick with no regrowth. */
	static final int CONCENTRATE_TICKS = 60;
	static final float CONCENTRATE_COST = 0.025F;
	/** What holds part of the row back, for {@link #addPenalty} and the HUD. */
	public static final int HEAT = 0, WATER = 1, HUNGER = 2, WOUNDS = 3;
	/** Ticks per point regrown at the old size (it regrows {@link #SCALE} times as fast now), and the pause after a spend before regrowth starts (ticks). */
	public static final int REGEN_TICKS = 10;
	public static final int REGEN_DELAY = 20, REGEN_DELAY_STEP = 10, REGEN_DELAY_MAX = 60;
	/**
	 * However short the pause works out, regrowth starts no sooner than this after the last spend (ticks; Andy's
	 * KingdomCome: Combat - Continue pick a2, 2026-12-18: "Feathers start coming back 2 s after you last spent any").
	 */
	public static final int SPENT_REGEN_DELAY = 40;
	/** Regrowth is this many times {@link #REGEN_TICKS}' pace, and every pause before it this share as long, in a fight or out of one. */
	public static final float CALM_REGEN = 1.5F, CALM_PAUSE = 0.5F;
	/** Acting in a fight (a swing, a cast) holds regrowth back until this long (ticks) after it ends. */
	public static final int ACT_AFTER = 10;
	/** A blow landed with no swing clock of its own (a plain vanilla swing): held back this long (ticks) from it. */
	public static final int BLOW_TICKS = 6;
	/** Whether you're in a fight is looked at again this often (ticks). */
	static final int FIGHT_LOOK = 10;
	/** A spend this soon (ticks) after the last counts as "in a row" and lengthens the pause. */
	public static final int STREAK_TICKS = 40;
	/** Cold slows regrowth to this share. */
	public static final float COLD_REGEN = 0.5F;
	/** Strain: red feathers you may go into once the row is empty; repaid at this share of the regrowth speed (doubled at rest). */
	public static final int STRAIN_MAX = 6 * SCALE;
	public static final float STRAIN_REGEN = 0.5F, REST_STRAIN_REGEN = 2.0F;
	/** Exhausted: no spending until the row is this full again (share of the row you can hold). */
	public static final float RECOVER_SHARE = 0.3F;
	/** In the Nether: feathers held back (Fire Resistance stops it). */
	public static final int NETHER_PENALTY = 4 * SCALE;
	/** The most golden bonus anyone has. Powers give theirs at the old size ({@link #addBonus}); it is {@link #SCALE}d here. */
	public static final int BONUS_MAX = 20 * SCALE;
	// ================================================================================================================

	/**
	 * The owner's feathers, for their HUD and their own client's checks: {@link #pack}ed into one long (feathers, cap,
	 * bonus, bonus cap, strain, a whole row, the flags and what's held back). Missing: no numbers yet (spending is allowed).
	 */
	public static final AttachmentType<Long> STATE = AttachmentRegistry.create(JaymosPowers.id("feathers"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** (Andy's Kingdom Come pick m6) What wounds hold back of the owner's row (half-feathers), for their HUD: the long above is full. */
	public static final AttachmentType<Integer> WOUNDS_HELD = AttachmentRegistry.create(JaymosPowers.id("feathers_wounds"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** A power's golden feathers: how many it gives this player right now (0 for none). */
	private static final List<ToIntFunction<ServerPlayer>> BONUSES = new ArrayList<>();
	/** (0.20.26) What holds feathers back for good (half-feathers): drowned lungs ({@code Scars}). */
	private static final List<ToIntFunction<ServerPlayer>> PENALTIES = new ArrayList<>();
	/** What each of {@link #PENALTIES} is, for the HUD ({@link #HEAT}, {@link #WATER}, {@link #HUNGER}). */
	private static final List<Integer> CAUSES = new ArrayList<>();

	/** Server: a player's feathers. */
	private static final class State {
		int feathers = MAX, bonus, strain;
		boolean exhausted;
		/** Regrowth paused until this game time; the last spend's time and how many in a row. */
		long pausedUntil, lastSpend = Long.MIN_VALUE / 2;
		int streak;
		/** Part of a feather regrown so far; below zero, part of one worn away ({@link #drain}). */
		float growth;
		/** The last cap and bonus cap worked out (for clamping between ticks). */
		int cap = MAX, bonusCap, max = MAX;
		/** Held back, by what does it. */
		int heat, water, hunger, wounds;
		/** Sprinted down to the floor: no sprinting till there's a little more. */
		boolean shortOfBreath;
		/** Already slowed and told for running dry this time. */
		boolean winded;
		/** The last tick Kitchen kept the breath ({@link #breathe}), the last tick it was spent sprinting, and concentrating until. */
		long breathAt = Long.MIN_VALUE / 2, sprintAt = Long.MIN_VALUE / 2, concentrateUntil = Long.MIN_VALUE / 2;
		boolean cold;
		/** Exhausted, and the weapon not yet knocked from the hand for it ({@link #spent}). */
		boolean loose;
		/** In a fight when last looked at ({@link #FIGHT_LOOK}), and when that was. */
		boolean fighting;
		long fightAt = Long.MIN_VALUE / 2;
		/** Swinging or casting: no regrowth in a fight until this game time ({@link #act}). */
		long actingUntil = Long.MIN_VALUE / 2;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private Feathers() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Feathers::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
	}

	/** Holds back {@code penalty} of each player's row; {@code cause} is how the bar shows it. */
	public static void addPenalty(int cause, ToIntFunction<ServerPlayer> penalty) {
		PENALTIES.add(penalty);
		CAUSES.add(cause);
	}

	/** Gives players golden wind on top of their row: {@code bonus} says how many points at the old size (it is {@link #SCALE}d) for each player. */
	public static void addBonus(ToIntFunction<ServerPlayer> bonus) {
		BONUSES.add(bonus);
	}

	// ---- reading (both sides) ---------------------------------------------------------------------------------------

	/**
	 * Feathers, cap, bonus, bonus cap, strain and a whole row in one long (7 bits each, up to 127); above them the flags (3 bits)
	 * and what heat (6 bits), drowned lungs (6) and hunger (7) hold back.
	 */
	static long pack(State s) {
		return seven(s.feathers) | seven(s.cap) << 7 | seven(s.bonus) << 14 | seven(s.bonusCap) << 21
			| seven(s.strain) << 28 | seven(s.max) << 35 | (s.exhausted ? 1L << 42 : 0L) | (s.cold ? 1L << 43 : 0L)
			| (s.shortOfBreath ? 1L << 44 : 0L) | (long)Math.clamp(s.heat, 0, 63) << 45 | (long)Math.clamp(s.water, 0, 63) << 51
			| (long)Math.clamp(s.hunger, 0, 127) << 57;
	}

	private static long seven(int value) {
		return Math.clamp(value, 0, 127);
	}

	private static int field(long packed, int index) {
		return (int)(packed >> (index * 7) & 0x7F);
	}

	/** The synced numbers of {@code player} (on a client only its own player has them): see {@link View}. */
	public static View view(Player player) {
		Long packed = player.getAttached(STATE);
		if (packed == null) {
			return new View(MAX, MAX, 0, 0, 0, MAX, false, false, false, 0, 0, 0, 0);
		}
		long p = packed;
		return new View(field(p, 0), field(p, 1), field(p, 2), field(p, 3), field(p, 4), field(p, 5), (p & 1L << 42) != 0, (p & 1L << 43) != 0,
			(p & 1L << 44) != 0, (int)(p >>> 45 & 63), (int)(p >>> 51 & 63), (int)(p >>> 57 & 127), player.getAttachedOrElse(WOUNDS_HELD, 0));
	}

	/**
	 * A player's feathers: {@code feathers} of {@code cap} in the row (the rest of {@code max} is held back, by
	 * {@code heat}, {@code water}, {@code hunger} and {@code wounds}), {@code bonus} golden of {@code bonusCap}, {@code strain} red.
	 */
	public record View(int feathers, int cap, int bonus, int bonusCap, int strain, int max, boolean exhausted, boolean cold,
		boolean shortOfBreath, int heat, int water, int hunger, int wounds) {
		/** How much can still be spent, strain included. */
		public int spendable() {
			return exhausted ? 0 : bonus + feathers + Math.max(0, STRAIN_MAX - strain);
		}
	}

	/** Whether {@code player} can spend {@code cost} (half-feathers) now: not exhausted, with anything left counting strain. */
	public static boolean canSpend(Player player, int cost) {
		if (player.isCreative() || player.isSpectator() || cost <= 0) {
			return true;
		}
		return view(player).spendable() > 0;
	}

	// ---- spending (server) ------------------------------------------------------------------------------------------

	private static State state(ServerPlayer player) {
		return STATES.computeIfAbsent(player.getUUID(), id -> new State());
	}

	/** Spends {@code cost} (golden first, then the row, then strain; past the strain, exhausted); false (nothing spent) if it can't. */
	public static boolean spend(ServerPlayer player, int cost) {
		cost = com.jaymospowers.combat.strings.AbilityLinks.cost(player, cost); // a linked ability costs less
		if (player.isCreative() || player.isSpectator() || cost <= 0) {
			return true;
		}
		State s = state(player);
		if (s.exhausted || s.bonus + s.feathers + Math.max(0, STRAIN_MAX - s.strain) <= 0) {
			return false;
		}
		take(s, cost);
		long now = player.level().getGameTime();
		s.streak = now - s.lastSpend <= STREAK_TICKS ? s.streak + 1 : 0;
		s.lastSpend = now;
		s.pausedUntil = now + Math.max(SPENT_REGEN_DELAY, pause(s, Math.min(REGEN_DELAY_MAX, REGEN_DELAY + s.streak * REGEN_DELAY_STEP)));
		s.growth = 0.0F;
		sync(player, s);
		return true;
	}

	// ---- breath (Jaymo's Kitchen's sprint stamina, by reflection) ----------------------------------------------------

	/** Whether {@code player} has run dry. Both sides. */
	public static boolean exhausted(Player player) {
		return view(player).exhausted();
	}

	/** Whether {@code player} may not sprint: run dry, or down to what's kept for a dodge. Both sides. */
	public static boolean outOfBreath(Player player) {
		View v = view(player);
		return v.exhausted() || v.shortOfBreath();
	}

	/** Every tick while Kitchen's stamina rule is on: {@code sprinting} (and tiring of it), and whether adrenaline burns. */
	public static void breathe(ServerPlayer player, boolean sprinting, boolean burning) {
		State s = state(player);
		long now = player.level().getGameTime();
		s.breathAt = now;
		if (s.exhausted || !sprinting && !burning) {
			return;
		}
		s.pausedUntil = Math.max(s.pausedUntil, now + pause(s, SPRINT_DELAY));
		float cost = burning ? BURN : 0.0F;
		if (sprinting) {
			if (!burning && s.bonus + s.feathers <= sprintFloor(s)) {
				s.shortOfBreath = true;
				player.setSprinting(false);
				sync(player, s);
				return;
			}
			s.sprintAt = now;
			cost += SPRINT_COST;
		}
		drain(player, cost);
		if (burning && s.bonus + s.feathers <= 0 && !s.exhausted) {
			// (the rush ends with the row: no red strain on adrenaline)
			s.strain = STRAIN_MAX;
			s.exhausted = true;
			s.loose = true;
			sync(player, s);
		}
	}

	/** A pause of {@code ticks} before regrowth: {@link #CALM_PAUSE} as long, in a fight or out of one. */
	private static int pause(State s, int ticks) {
		return Math.round(ticks * CALM_PAUSE);
	}

	/**
	 * {@code player} is acting for the next {@code ticks} (a swing, a cast thrown): in a fight their row doesn't regrow until
	 * {@link #ACT_AFTER} after that. Server side; Jaymo's Kingdoms calls it by reflection for its spells.
	 */
	public static void act(ServerPlayer player, int ticks) {
		if (player.level().isClientSide()) {
			return;
		}
		State s = state(player);
		s.actingUntil = Math.max(s.actingUntil, player.level().getGameTime() + Math.max(0, ticks) + ACT_AFTER);
	}

	/**
	 * Whether {@code player} is swinging or casting just now, by what's under way: a blow's own clock ({@code combat.Grounded}:
	 * Better Combat's swings, the string's blows), a string's heavy held or a bash held charged, a power's key held down or
	 * its ultimate held charged, a Spell Engine spell cast or channelled.
	 */
	private static boolean acting(ServerPlayer player) {
		return com.jaymospowers.combat.Grounded.underway(player)
			|| com.jaymospowers.combat.Fighting.windingUp(player)
			|| com.jaymospowers.combat.Bash.charging(player)
			|| com.jaymospowers.core.Powers.of(player) != null && com.jaymospowers.core.PowerInput.anyDown(player)
			|| com.jaymospowers.core.UltimateHold.charging(player)
			|| com.jaymospowers.compat.SpellEngineCompat.casting(player);
	}

	private static int sprintFloor(State s) {
		return Math.min(SPRINT_FLOOR, (int)Math.ceil(s.cap * SPRINT_FLOOR_SHARE));
	}

	/** Whether {@code player} is spending the row on a sprint right now ({@link Exertion}: the regrowth is paused for it). */
	static boolean sprintSpending(ServerPlayer player) {
		State s = STATES.get(player.getUUID());
		return s != null && player.level().getGameTime() - s.sprintAt <= 2L;
	}

	/** Adrenaline: the whole row back at once, and the strain and exhaustion gone. */
	public static void fill(ServerPlayer player) {
		State s = state(player);
		s.strain = 0;
		s.feathers = s.cap;
		s.exhausted = s.loose = s.shortOfBreath = false;
		s.growth = 0.0F;
		sync(player, s);
	}

	/** A ki ward held by one with no ki of their own: the concentration drains the row slowly. False if they're spent. */
	public static boolean concentrate(ServerPlayer player) {
		if (!canSpendNow(player)) {
			return false;
		}
		state(player).concentrateUntil = player.level().getGameTime() + CONCENTRATE_TICKS;
		return true;
	}

	private static boolean canSpendNow(ServerPlayer player) {
		State s = state(player);
		return player.isCreative() || !s.exhausted && s.bonus + s.feathers + Math.max(0, STRAIN_MAX - s.strain) > 0;
	}

	// ---- Endurance (com.jaymoskingdoms.Stats, by reflection) ---------------------------------------------------------

	private static final java.lang.reflect.@org.jspecify.annotations.Nullable Method ENDURANCE = stats("stamina"), FIGHT_REGEN = stats("fightRegen");

	private static java.lang.reflect.@org.jspecify.annotations.Nullable Method stats(String name) {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			return null;
		}
		try {
			return Class.forName("com.jaymoskingdoms.Stats").getMethod(name, Player.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** How much faster {@code player}'s row regrows in a fight than out of one, for their Endurance (a share; 0 without Kingdoms). */
	private static float fightRegen(ServerPlayer player) {
		if (FIGHT_REGEN == null) {
			return 0.0F;
		}
		try {
			return Math.max(0.0F, (Float)FIGHT_REGEN.invoke(null, player));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0.0F;
		}
	}

	/** A whole row for {@code player}: {@link #MAX}, and what their Endurance adds. */
	private static int whole(ServerPlayer player) {
		if (ENDURANCE == null) {
			return MAX;
		}
		try {
			return MAX + Math.clamp((Integer)ENDURANCE.invoke(null, player), 0, ENDURANCE_MAX);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return MAX;
		}
	}

	/** Takes {@code cost} from {@code s}: golden first, then the row, then strain; past the strain, exhausted (and the grip loose). */
	private static void take(State s, int cost) {
		int left = cost;
		int fromBonus = Math.min(left, s.bonus);
		s.bonus -= fromBonus;
		left -= fromBonus;
		int fromRow = Math.min(left, s.feathers);
		s.feathers -= fromRow;
		left -= fromRow;
		s.strain += left;
		if (s.strain >= STRAIN_MAX) {
			s.strain = STRAIN_MAX;
			s.exhausted = true;
			s.loose = true;
		}
	}

	/**
	 * Wears {@code amount} (half-feathers, any part of one) off {@code player}'s row. It is set against the regrowth, so
	 * the row only moves by what is left between them; each whole one lost comes off as a spend's would (golden, the row,
	 * strain, then exhausted), but with no pause in the regrowth and no say in whether it may: tiring isn't a move.
	 * Nothing more wears off the exhausted.
	 */
	public static void drain(ServerPlayer player, float amount) {
		if (player.isCreative() || player.isSpectator() || amount <= 0.0F) {
			return;
		}
		State s = state(player);
		if (s.exhausted) {
			return;
		}
		s.growth -= amount;
		if (s.growth > -1.0F) {
			return;
		}
		int whole = (int)-s.growth;
		s.growth += whole;
		take(s, whole);
		sync(player, s);
	}

	/**
	 * Whether {@code player} has run dry and still has a grip to lose: exhausted, and nothing knocked from their hand for
	 * it yet ({@link #gripLost}). True once for each time they run dry.
	 */
	public static boolean spent(ServerPlayer player) {
		State s = STATES.get(player.getUUID());
		return s != null && s.exhausted && s.loose && !player.isCreative() && !player.isSpectator();
	}

	/** The game time {@code player} last spent feathers on a move (a dodge, a vault, a wall jump), or long ago. */
	public static long lastSpend(ServerPlayer player) {
		State s = STATES.get(player.getUUID());
		return s != null ? s.lastSpend : Long.MIN_VALUE / 2;
	}

	/** {@code player}'s weapon has been knocked away for running dry: not again until they have recovered and run dry anew. */
	public static void gripLost(ServerPlayer player) {
		state(player).loose = false;
	}

	/** Gives {@code amount} back (a landed move refunding its cost): strain first, then the row, then golden. */
	public static void refund(ServerPlayer player, int amount) {
		State s = state(player);
		grow(s, amount);
		sync(player, s);
	}

	private static void grow(State s, int amount) {
		for (int i = 0; i < amount; i++) {
			if (s.strain > 0) {
				s.strain--;
			} else if (s.feathers < s.cap) {
				s.feathers++;
			} else if (s.bonus < s.bonusCap) {
				s.bonus++;
			} else {
				break;
			}
		}
		if (s.exhausted && s.strain == 0 && s.feathers >= Math.ceil(s.cap * RECOVER_SHARE)) {
			s.exhausted = false;
			s.loose = false;
		}
	}

	// ---- the tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive()) {
				STATES.remove(player.getUUID());
				continue;
			}
			State s = state(player);
			long before = pack(s);
			int woundsBefore = s.wounds;
			update(player, s);
			if (pack(s) != before || s.wounds != woundsBefore || player.getAttached(STATE) == null || server.getTickCount() % 100 == 0) {
				sync(player, s);
			}
		}
	}

	private static void update(ServerPlayer player, State s) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		s.max = whole(player);
		int heat = Stacked.in(player, Level.NETHER) && !player.hasEffect(MobEffects.FIRE_RESISTANCE) ? NETHER_PENALTY : 0;
		int water = 0, hunger = now - s.breathAt <= 2L ? hungerHeld(s.max, player.getFoodData().getFoodLevel()) : 0, wounds = 0;
		for (int i = 0; i < PENALTIES.size(); i++) {
			int held = Math.max(0, PENALTIES.get(i).applyAsInt(player));
			switch (CAUSES.get(i)) {
				case HEAT -> heat += held;
				case HUNGER -> hunger += held;
				case WOUNDS -> wounds += held;
				default -> water += held;
			}
		}
		// (never more held back than there is, so the bar's parts add up)
		s.heat = Math.min(heat, s.max);
		s.water = Math.min(water, s.max - s.heat);
		s.hunger = Math.min(hunger, s.max - s.heat - s.water);
		s.wounds = Math.min(wounds, s.max - s.heat - s.water - s.hunger);
		s.cap = s.max - s.heat - s.water - s.hunger - s.wounds;
		if (s.shortOfBreath && (now - s.breathAt > 2L || s.bonus + s.feathers >= Math.min(s.cap, sprintFloor(s) + SPRINT_AGAIN) && s.cap > 0)) {
			s.shortOfBreath = false;
		}
		if (s.exhausted && !s.winded) {
			winded(player);
		}
		s.winded = s.exhausted;
		int bonusCap = 0;
		for (ToIntFunction<ServerPlayer> bonus : BONUSES) {
			bonusCap += Math.max(0, bonus.applyAsInt(player)) * SCALE;
		}
		s.bonusCap = Math.min(BONUS_MAX, bonusCap);
		s.feathers = Math.min(s.feathers, s.cap);
		s.bonus = Math.min(s.bonus, s.bonusCap);

		// (on Kingdoms' floor away from a fire, no good sleep: Andy, "refill fully" by a fire)
		if (player.isSleeping() && player.isSleepingLongEnough() && com.jaymospowers.core.NightRest.strength(player) > 0.0F) {
			// a good sleep puts everything back
			s.strain = 0;
			s.feathers = s.cap;
			s.bonus = s.bonusCap;
			s.exhausted = false;
			s.loose = false;
			return;
		}
		if (now - s.fightAt >= FIGHT_LOOK || now < s.fightAt) {
			s.fighting = com.jaymospowers.core.ArmourWear.inCombat(player);
			s.fightAt = now;
		}
		if (s.fighting && acting(player)) {
			s.actingUntil = Math.max(s.actingUntil, now + ACT_AFTER);
		}
		BlockPos feet = player.blockPosition();
		s.cold = !com.jaymospowers.power.chrono.future.FutureWakeups.coldProof(player) && (player.getTicksFrozen() > 0
			|| level.getBiome(feet).value().getPrecipitationAt(feet, level.getSeaLevel()) == Biome.Precipitation.SNOW);
		if (now < s.concentrateUntil) {
			drain(player, CONCENTRATE_COST);
			return;
		}
		if (now < s.pausedUntil) {
			return;
		}
		if (s.fighting && now < s.actingUntil) {
			// swinging or casting: it waits till they stop
			return;
		}
		float rate = (float)SCALE / REGEN_TICKS * CALM_REGEN * (s.fighting ? 1.0F + fightRegen(player) : 1.0F);
		if (s.cold) {
			rate *= COLD_REGEN;
		}
		if (s.strain > 0) {
			boolean resting = player.isCrouching() || player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4;
			rate *= STRAIN_REGEN * (resting ? REST_STRAIN_REGEN : 1.0F);
		}
		// (a fighting style's trade: combat/BladeStyle)
		rate *= com.jaymospowers.combat.BladeStyle.regen(player);
		// (outnumbered three to one with Against the Odds: combat/AgainstTheOdds)
		rate *= com.jaymospowers.combat.AgainstTheOdds.regen(player);
		s.growth += rate;
		if (s.growth >= 1.0F) {
			int whole = (int)s.growth;
			s.growth -= whole;
			grow(s, whole);
		}
	}

	/** How much of a row of {@code max} hunger holds back at {@code food} (0-20). */
	static int hungerHeld(int max, int food) {
		if (food >= HUNGER_FROM) {
			return 0;
		}
		return Math.round(max * HUNGER_MOST * (HUNGER_FROM - Math.max(0, food)) / HUNGER_FROM);
	}

	/** Run dry: slowed, the sprint stopped, a gasp. */
	private static void winded(ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		player.setSprinting(false);
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.SLOWNESS, WINDED_TICKS, 0, false, false, true));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_BREATH,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 0.9F);
		player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.stamina.winded")
			.withStyle(net.minecraft.ChatFormatting.GRAY));
	}

	private static void sync(ServerPlayer player, State s) {
		player.setAttached(STATE, pack(s));
		if (player.getAttachedOrElse(WOUNDS_HELD, 0) != s.wounds) {
			player.setAttached(WOUNDS_HELD, s.wounds);
		}
	}
}
