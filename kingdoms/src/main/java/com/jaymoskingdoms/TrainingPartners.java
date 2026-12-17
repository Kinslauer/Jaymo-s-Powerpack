package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.forms.GuardDrills;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's Within picks, 2026-12-14) <b>Training partners</b>: a realm's guard, or a monastery's monk, prior or recluse, will
 * train with you when asked by hail (the Training topic, {@link Hails.Topic#TRAIN}). Three ways, changed by hail at any time:
 * <ul>
 * <li><b>Spar</b> ({@link Hails.Act#TRAIN_SPAR}): they fight you with their own blows ({@link MobCombat}: their weapon's
 * moves, tells, wind-ups and reds, as in any fight, at a real fight's pace with no rest between blows: Andy, 2026-12-17),
 * light at first; "Harder" and "Go easier" change how hard (how much a blow takes).</li>
 * <li><b>Repeat an attack</b> ({@link Hails.Act#TRAIN_REPEAT}): the same blow on the same line, never red and never a
 * feint (Powers' {@code GuardStances.hold}), at a real fight's pace and lightly, for you to practise stopping it.</li>
 * <li><b>Just block</b> ({@link Hails.Act#TRAIN_BLOCK}): they stand with their guard up and throw nothing; your blows land
 * soft on their guard, for practising strings.</li>
 * </ul>
 * "That's enough" ({@link Hails.Act#TRAIN_STOP}) ends it, and so does kneeling (crouched and still a second, {@code forms.KneelCall}). Nobody is hurt past {@link #FLOOR} of their health: a blow that
 * would take you there ends the session ("you're spent"), one that would take them there ends it too ("you've the better
 * of me"). Blows between you are no crime ({@link GuardDrills#sparring}), and keep them busy ({@link GuardDrills#busy}).
 * With Jaymo's Powers, every blow they throw is told back to you as you met it (Powers' {@code StopTiming}), and the Within's
 * dummies can fight like them after ({@link #fighterKind}).
 */
public final class TrainingPartners {
	// ---- tuning ----
	/** How far a partner may be when asked (blocks), and how far apart the two of you may get before it's called off. */
	static final double TALK_RANGE = 8.0, LEAVE = 16.0;
	/** Within this (blocks, between you) they throw; further, they close in at this speed. */
	static final double REACH = 2.6, CLOSE_SPEED = 1.0;
	/** Light, steady, hard. */
	static final int LIGHT = 0, STEADY = 1, HARD = 2;
	/** The share of a spar's blow that's taken, by how hard. Every way they fight goes at a real fight's pace, with no rest. */
	static final float[] SPAR_SHARE = {0.25F, 0.5F, 1.0F};
	/** The share of a repeated attack's blow that's taken. */
	static final float REPEAT_SHARE = 0.25F;
	/** Just blocking: the share of your blow that comes through their guard. */
	static final float BLOCK_SHARE = 0.1F;
	/** Nobody is taken under this share of their health. */
	static final float FLOOR = 0.3F;
	/** The first blow waits this long after they agree (ticks): long enough to see them ready. */
	static final int FIRST_BLOW = 10;
	/** Each blow is told back (Powers) for this long after it's thrown (ticks). */
	static final int WATCH = 100;
	/** After a session, blows between the two of you land on nothing for this long (ticks). */
	static final int GRACE = 60;
	/** How many lines each thing they say has. */
	static final int LINES = 3;

	enum Mode {
		SPAR, REPEAT, BLOCK
	}

	private static final class Session {
		final Mob partner;
		Mode mode;
		int intensity = LIGHT;
		/** The line a repeated attack comes on (Powers' GuardStances: -1 low, 0 middle, 1 high). */
		int line;
		long nextBlow;
		/** Set from the hurt chain, acted on in the tick: you're spent, or they've had enough. */
		boolean spent, yielded;

		Session(Mob partner, Mode mode) {
			this.partner = partner;
			this.mode = mode;
		}
	}

	/** By player. */
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	/** A session just over: the player, their partner, and when the grace ends. */
	private record Ended(UUID partner, long until) {
	}

	private static final Map<UUID, Ended> ENDED = new HashMap<>();

	private static @Nullable MethodHandle hold, release, watch, unwatch, spar;
	private static boolean looked;

	private TrainingPartners() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TrainingPartners::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Session s = SESSIONS.remove(handler.getPlayer().getUUID());
			if (s != null) {
				standDown(handler.getPlayer(), s);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SESSIONS.clear();
			ENDED.clear();
		});
		// a blow still falling as the session ended lands on nothing
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> source.getEntity() == null || !justEnded(entity, source.getEntity()));
	}

	// ---- Jaymo's Powers ----------------------------------------------------------------------------------------------

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		try {
			Class<?> stances = Class.forName("com.jaymospowers.combat.GuardStances");
			hold = lookup.findStatic(stances, "hold", MethodType.methodType(void.class, Mob.class, int.class));
			release = lookup.findStatic(stances, "release", MethodType.methodType(void.class, Mob.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' guard lines for training partners", e);
		}
		try {
			Class<?> stance = Class.forName("com.jaymospowers.combat.CombatStance");
			spar = lookup.findStatic(stance, "spar", MethodType.methodType(void.class, net.minecraft.world.entity.player.Player.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' combat mode for training partners", e);
		}
		try {
			Class<?> timing = Class.forName("com.jaymospowers.core.within.StopTiming");
			watch = lookup.findStatic(timing, "watch", MethodType.methodType(void.class, ServerPlayer.class, LivingEntity.class, int.class));
			unwatch = lookup.findStatic(timing, "unwatch", MethodType.methodType(void.class, ServerPlayer.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' stop timing for training partners", e);
		}
	}

	private static void hold(Mob mob, int line) {
		look();
		if (hold != null) {
			try {
				hold.invoke(mob, line);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("A training partner's line wasn't held", e);
			}
		}
	}

	private static void release(Mob mob) {
		look();
		if (release != null) {
			try {
				release.invoke(mob);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("A training partner's line wasn't let go", e);
			}
		}
	}

	/**
	 * (Andy, 2026-12-15: he sparred out of combat mode without knowing, F swapping hands) Powers' combat mode is on for
	 * {@code player} while they train with {@code mob}, and as they had it after ({@code null}).
	 */
	private static void combatMode(ServerPlayer player, @Nullable Mob mob) {
		look();
		if (spar != null) {
			try {
				spar.invoke((net.minecraft.world.entity.player.Player)player, (LivingEntity)mob);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("A training partner's combat mode wasn't set", e);
			}
		}
	}

	private static void watch(ServerPlayer player, Mob mob) {
		look();
		if (watch != null) {
			try {
				watch.invoke(player, (LivingEntity)mob, WATCH);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("A training partner's blow wasn't watched", e);
			}
		}
	}

	private static void unwatch(ServerPlayer player, Mob mob) {
		look();
		if (unwatch != null) {
			try {
				unwatch.invoke(player, (LivingEntity)mob);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("A training partner's blows weren't let go", e);
			}
		}
	}

	// ---- who -------------------------------------------------------------------------------------------------------

	/**
	 * (For Jaymo's Powers' {@code SeenFighting}, by reflection) the kind of fighter {@code e} is, as the Within's dummies
	 * name it: {@code "guard"} (a guard or an archer), {@code "monk"} (a monastery's monk, prior or recluse),
	 * {@code "barbarian"} (a barbarian or their chief); empty for anyone else.
	 */
	public static String fighterKind(Entity e) {
		if (!(e instanceof LivingEntity who)) {
			return "";
		}
		if (Downed.isGuard(who)) {
			return "guard";
		}
		if (monk(who)) {
			return "monk";
		}
		if (who instanceof Worker w && (w.role() == Folk.BARBARIAN || w.role() == Folk.CHIEF)) {
			return "barbarian";
		}
		return "";
	}

	private static boolean monk(LivingEntity who) {
		if (who instanceof Worker w) {
			int role = w.role();
			return role == IllagerSites.MONK || role == IllagerSites.PRIOR || role == IllagerSites.RECLUSE;
		}
		return false;
	}

	/** Whether {@code who} will train with someone who asks: a grown guard or monk, up and about. */
	static boolean partner(LivingEntity who) {
		return who instanceof Mob && who.isAlive() && !who.isBaby() && !Downed.isDowned(who) && (Downed.isGuard(who) || monk(who));
	}

	/** Whether {@code id} (a player, or a partner) is training just now. */
	public static boolean busy(UUID id) {
		if (SESSIONS.isEmpty()) {
			return false;
		}
		if (SESSIONS.containsKey(id)) {
			return true;
		}
		for (Session s : SESSIONS.values()) {
			if (s.partner.getUUID().equals(id)) {
				return true;
			}
		}
		return false;
	}

	/** Whether a blow between {@code a} and {@code b} is training (no crime): a session, or one just over. */
	public static boolean training(Entity a, Entity b) {
		return sessionOf(a, b) != null || justEnded(a, b);
	}

	/** Whether {@code mob} is repeating one attack for someone ({@link MobCombat}: the same move, never red). */
	public static boolean repeating(Mob mob) {
		if (SESSIONS.isEmpty()) {
			return false;
		}
		for (Session s : SESSIONS.values()) {
			if (s.partner == mob) {
				return s.mode == Mode.REPEAT;
			}
		}
		return false;
	}

	private static @Nullable Session sessionOf(Entity a, Entity b) {
		if (SESSIONS.isEmpty()) {
			return null;
		}
		Session s = SESSIONS.get(a.getUUID());
		if (s != null && s.partner == b) {
			return s;
		}
		s = SESSIONS.get(b.getUUID());
		return s != null && s.partner == a ? s : null;
	}

	private static boolean justEnded(Entity a, Entity b) {
		if (ENDED.isEmpty()) {
			return false;
		}
		Ended e = ENDED.get(a.getUUID());
		UUID other = b.getUUID();
		if (e == null) {
			e = ENDED.get(b.getUUID());
			other = a.getUUID();
		}
		return e != null && e.partner.equals(other) && a.level().getGameTime() < e.until;
	}

	// ---- hails -----------------------------------------------------------------------------------------------------

	/** The training acts ({@link Hails.Act#hiBit}s) {@code player} can say to {@code who} just now. */
	static long offered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Mob mob)) {
			return 0L;
		}
		Session mine = SESSIONS.get(player.getUUID());
		if (mine != null) {
			if (mine.partner != mob) {
				return 0L;
			}
			long acts = Hails.Act.TRAIN_STOP.hiBit();
			acts |= mine.mode != Mode.SPAR ? Hails.Act.TRAIN_SPAR.hiBit() : 0L;
			acts |= mine.mode != Mode.REPEAT ? Hails.Act.TRAIN_REPEAT.hiBit() : 0L;
			acts |= mine.mode != Mode.BLOCK ? Hails.Act.TRAIN_BLOCK.hiBit() : 0L;
			if (mine.mode == Mode.SPAR) {
				acts |= mine.intensity < HARD ? Hails.Act.TRAIN_HARDER.hiBit() : 0L;
				acts |= mine.intensity > LIGHT ? Hails.Act.TRAIN_LIGHTER.hiBit() : 0L;
			}
			return acts;
		}
		if (!partner(mob) || Hails.foe(mob, player) || occupied(player, mob)) {
			return 0L;
		}
		return Hails.Act.TRAIN_SPAR.hiBit() | Hails.Act.TRAIN_REPEAT.hiBit() | Hails.Act.TRAIN_BLOCK.hiBit();
	}

	/** Whether {@code mob} or {@code player} is caught up in something else: a drill, a duel, a fight, someone else's training. */
	private static boolean occupied(ServerPlayer player, Mob mob) {
		return busy(mob.getUUID()) || GuardDrills.busy(mob.getUUID()) || GuardDrills.busy(player.getUUID()) || Duels.busy(mob.getUUID())
			|| Duels.busy(player.getUUID()) || mob.getTarget() != null && mob.getTarget() != player;
	}

	/** {@code mob} answers training act {@code act} from {@code player}; false if {@code act} isn't one. */
	static boolean hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		if (act.topic != Hails.Topic.TRAIN) {
			return false;
		}
		Session s = SESSIONS.get(player.getUUID());
		if (s != null && s.partner != mob) {
			return true;
		}
		if (s == null) {
			if (act == Hails.Act.TRAIN_STOP || act == Hails.Act.TRAIN_HARDER || act == Hails.Act.TRAIN_LIGHTER) {
				return true;
			}
			if (mob.distanceTo(player) > TALK_RANGE || !partner(mob) || Hails.foe(mob, player)) {
				return true;
			}
			if (occupied(player, mob)) {
				say(level, mob, player, "busy");
				return true;
			}
			s = new Session(mob, Mode.SPAR);
			s.nextBlow = level.getGameTime() + FIRST_BLOW;
			ENDED.remove(player.getUUID());
			SESSIONS.put(player.getUUID(), s);
			combatMode(player, mob);
		}
		switch (act) {
			case TRAIN_SPAR -> into(level, player, s, Mode.SPAR);
			case TRAIN_REPEAT -> into(level, player, s, Mode.REPEAT);
			case TRAIN_BLOCK -> into(level, player, s, Mode.BLOCK);
			case TRAIN_HARDER -> {
				if (s.mode == Mode.SPAR && s.intensity < HARD) {
					s.intensity++;
					say(level, mob, player, "harder." + s.intensity);
				}
			}
			case TRAIN_LIGHTER -> {
				if (s.mode == Mode.SPAR && s.intensity > LIGHT) {
					s.intensity--;
					say(level, mob, player, "lighter." + s.intensity);
				}
			}
			case TRAIN_STOP -> end(level, player, s, "stop");
			default -> {
			}
		}
		return true;
	}

	/** The session goes over to {@code mode} (or starts in it), and they say so. */
	private static void into(ServerLevel level, ServerPlayer player, Session s, Mode mode) {
		Mob mob = s.partner;
		if (s.mode == Mode.REPEAT) {
			release(mob);
		}
		if (s.mode == Mode.BLOCK) {
			PowersCompat.fieryGuarding(mob, false);
		}
		s.mode = mode;
		s.nextBlow = Math.max(s.nextBlow, level.getGameTime() + FIRST_BLOW / 2);
		switch (mode) {
			case SPAR -> {
				s.intensity = LIGHT;
				say(level, mob, player, "spar");
			}
			case REPEAT -> {
				s.line = mob.getRandom().nextInt(3) - 1;
				hold(mob, s.line);
				Speech.tell(level, mob, player, Component.translatable("training.jaymoskingdoms.repeat." + mob.getRandom().nextInt(LINES),
					Component.translatable("training.jaymoskingdoms.line." + (s.line > 0 ? "high" : s.line < 0 ? "low" : "middle"))), Speech.GOLD);
			}
			case BLOCK -> {
				mob.setAggressive(false);
				MobCombat.checkBlow(mob);
				PowersCompat.fieryGuarding(mob, true);
				say(level, mob, player, "block");
			}
		}
	}

	/** The session is over: they stand down and say {@code line}. */
	private static void end(ServerLevel level, ServerPlayer player, Session s, String line) {
		SESSIONS.remove(player.getUUID());
		ENDED.put(player.getUUID(), new Ended(s.partner.getUUID(), level.getGameTime() + GRACE));
		standDown(player, s);
		if (s.partner.isAlive()) {
			say(level, s.partner, player, line);
		}
	}

	private static void standDown(ServerPlayer player, Session s) {
		Mob mob = s.partner;
		combatMode(player, null);
		release(mob);
		unwatch(player, mob);
		PowersCompat.fieryGuarding(mob, false);
		MobCombat.checkBlow(mob);
		if (mob.getTarget() == player) {
			mob.setTarget(null);
		}
		mob.setAggressive(false);
		mob.getNavigation().stop();
	}

	private static void say(ServerLevel level, Mob mob, ServerPlayer player, String key) {
		Speech.tell(level, mob, player, Component.translatable("training.jaymoskingdoms." + key + "." + mob.getRandom().nextInt(LINES)), Speech.GOLD);
	}

	// ---- every tick ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!ENDED.isEmpty()) {
			long now = server.overworld().getGameTime();
			ENDED.values().removeIf(e -> now >= e.until);
		}
		if (SESSIONS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Session> e : new ArrayList<>(SESSIONS.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Session s = e.getValue();
			Mob mob = s.partner;
			if (player == null) {
				SESSIONS.remove(e.getKey());
				continue;
			}
			ServerLevel level = player.level();
			if (mob.isRemoved() || !mob.isAlive() || mob.level() != level || Downed.isDowned(mob) || !player.isAlive()
				|| Downed.isDowned(player) || mob.distanceTo(player) > LEAVE) {
				end(level, player, s, "called_off");
				continue;
			}
			if (s.spent) {
				end(level, player, s, "spent");
				continue;
			}
			if (s.yielded) {
				end(level, player, s, "yield");
				continue;
			}
			if (com.jaymoskingdoms.forms.KneelCall.held(player)) {
				// (Andy, 2026-12-17: "call off spars ... by crouching and kneeling") as "That's enough" does
				end(level, player, s, "stop");
				continue;
			}
			step(level, player, s);
		}
	}

	private static void step(ServerLevel level, ServerPlayer player, Session s) {
		Mob mob = s.partner;
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (level.getGameTime() % 20L == 0L) {
			// (Andy's Kingdom Come pick t1) kept watching the whole session, so they coach your blows too, even just blocking
			watch(player, mob);
		}
		boolean swinging = MobCombat.swinging(mob);
		if (mob.distanceTo(player) > REACH) {
			if (!swinging) {
				mob.getNavigation().moveTo(player, CLOSE_SPEED);
			}
			return;
		}
		mob.getNavigation().stop();
		if (s.mode == Mode.BLOCK) {
			mob.setAggressive(false);
			return;
		}
		mob.setAggressive(true);
		long now = level.getGameTime();
		if (swinging || now < s.nextBlow) {
			return;
		}
		watch(player, mob);
		blow(level, mob, player);
		if (MobCombat.swinging(mob)) {
			s.nextBlow = now + MobCombat.swingTicks(mob);
		}
	}

	/** {@code mob} throws one of its own blows at {@code player}: its weapon's move, else a plain blow (as any fight has it). */
	private static void blow(ServerLevel level, Mob mob, ServerPlayer player) {
		if (MobCombat.ENABLED) {
			if (MobCombat.handles(mob)) {
				MobCombat.attackTick(mob, player);
			}
			if (!MobCombat.swinging(mob)) {
				MobCombat.plainBlow(mob, player);
			}
			return;
		}
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		mob.doHurtTarget(level, player);
	}

	// ---- damage --------------------------------------------------------------------------------------------------------

	/**
	 * Last of the hurt chain ({@code LivingEntityHurtMixin}): a partner's blow on you lands at the session's share; your blow
	 * on one just blocking mostly meets their guard; and nobody is taken under {@link #FLOOR} (the blow that would ends it).
	 */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (SESSIONS.isEmpty() || amount <= 0.0F || source.getEntity() == null) {
			return amount;
		}
		Session s = sessionOf(target, source.getEntity());
		if (s == null) {
			return amount;
		}
		if (target == s.partner) {
			if (s.mode == Mode.BLOCK && target.level() instanceof ServerLevel level) {
				PowersCompat.reflexBlock(s.partner, false);
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.NEUTRAL, 0.7F, 1.1F);
				amount *= BLOCK_SHARE;
			}
		} else {
			amount *= s.mode == Mode.REPEAT ? REPEAT_SHARE : SPAR_SHARE[s.intensity];
		}
		float floor = target.getMaxHealth() * FLOOR;
		if (target.getHealth() - amount > floor) {
			return amount;
		}
		if (target == s.partner) {
			s.yielded = true;
		} else {
			s.spent = true;
		}
		return Math.max(0.0F, target.getHealth() - floor);
	}
}
