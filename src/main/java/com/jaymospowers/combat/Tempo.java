package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The push and pull of a fight (Andy, 2026-12-01, after Mordhau's swing rhythm: "the fighting should follow a very specific
 * format involving advantage disadvantage, and block/ parry trades", but none of its advanced manipulation; "too much am i
 * swinging into enemies that absorb all the damage when they should have ample time to return blows during my swing and
 * recovery"). The design is the Claude Doc "Mordhau-style combat flow".
 * <p>
 * Combo Clash's light blow used to stun for 14 ticks and the next blow land 7 ticks later: every string a true combo. Now
 * ({@code compat.Fighting}, its string):
 * <ul>
 * <li><b>Committed.</b> From a swing's start to its blow, the guard key raises nothing ({@link #guardLocked}).</li>
 * <li><b>Recovery.</b> After a blow that met someone, the next is {@link #RECOVERY_HIT} ticks off and the guard is back
 * {@link #GUARD_BACK} ticks in (a dodge still cancels it: Andy's rule of 2026-11-29). After a miss it's
 * {@link #RECOVERY_MISS}, with no guard and no dodge ({@link #dodgeLocked}): a whiff is what gets punished. A heavy's is
 * {@link #HEAVY_RECOVERY_HIT} or {@link #HEAVY_RECOVERY_MISS}.</li>
 * <li><b>The flinch.</b> A blow that lands on a player stops them attacking and guarding for {@link #HIT_STOP} ticks
 * (Andy's KingdomCome: Combat - Continue pick a4, 2026-12-18: "a clean hit stops the one hit from attacking or blocking for
 * 0.6 s ... for players and NPCs alike"), and dodging for {@link #FLINCH_GUARD}: the dodge is still there for the next. A blow landing on them mid wind-up spoils that swing (a mob's too, {@code Fighting#struck}); in
 * its release it's a trade, both land.</li>
 * <li><b>The riposte.</b> A parry ({@link Guard#PARRIED}, or bare hands' parry) makes the parrier's next blow a
 * riposte ({@link #riposteReady}): it winds up in {@link #RIPOSTE_WINDUP} ticks and nothing spoils it, but it can be
 * parried back, and that parry readies the parrier's own riposte ({@link RiposteChains}). A plain block is
 * neutral.</li>
 * </ul>
 * Mobs answer inside the string: one struck while its poise holds ({@link ClashPoise}) and not already winding up swings
 * back at once ({@link #answer}, no more often than every {@link #ANSWER_GAP} ticks); the blow that breaks its poise
 * flinches it {@link #MOB_FLINCH} ticks and spoils its wind-up ({@link #spoil}); and one within a block of its reach when
 * a swing misses punishes it with a quick {@link #PUNISH_WINDUP}-tick blow ({@link #punish}). Kingdoms' fighters, whose
 * swings are their own, are asked through {@code com.jaymoskingdoms.MobCombat} (reached by reflection).
 */
public final class Tempo {
	/** A light blow's recovery (ticks from its blow to the next swing's start): after meeting someone, after a miss. */
	public static final int RECOVERY_HIT = 6, RECOVERY_MISS = 12;
	/** A heavy (held) blow's. */
	public static final int HEAVY_RECOVERY_HIT = 10, HEAVY_RECOVERY_MISS = 16;
	/** After a blow that met someone, the guard is back this many ticks into the recovery. */
	public static final int GUARD_BACK = 3;
	/** A light blow landing on a player: no attack for this long, no guard or dodge for this long (ticks). */
	public static final int FLINCH_ATTACK = 8, FLINCH_GUARD = 3;
	/** A blow landing clean on anyone: no attack and no guard for this long (ticks; Andy's KingdomCome pick a4). */
	public static final int HIT_STOP = 12;
	/**
	 * A riposte's wind-up (ticks), and the parry's own windows for it are {@link Guard}'s riposte windows. Andy's riposte
	 * chains pick r2 (2026-12-17): 0.4 s, with its tell like any blow, still quicker than a plain swing, and readable, so it
	 * can be parried back ({@link RiposteChains}).
	 */
	public static final int RIPOSTE_WINDUP = 8;
	/** The blow that breaks a mob's poise flinches it this long (ticks): the hit stop, as for players (Andy's KingdomCome pick a4). */
	public static final int MOB_FLINCH = HIT_STOP;
	/** A mob punishing a miss winds up this long (ticks), from up to this far past its reach (blocks). */
	public static final int PUNISH_WINDUP = 6;
	public static final double PUNISH_SLACK = 1.0;
	/** A mob answers a blow no sooner than this after it last answered (ticks). */
	public static final int ANSWER_GAP = 20;
	/**
	 * The feint (Andy, 2026-12-01: "feints added so pvp can still be high level"): the guard key pressed while winding up
	 * draws the swing back unthrown, for this many feathers (half-feathers), and the guard comes up at once; the next swing
	 * can start this many ticks later. Not in the blow's last {@link #FEINT_LATE} ticks.
	 */
	public static final int FEINT_COST = 2, FEINT_RECOVERY = 4, FEINT_LATE = 1;
	/**
	 * Shaky block (Andy, 2026-12-08, after Deepwoken's): the guard key pressed within {@link #SHAKY_WINDOW} ticks of a
	 * blow landing on you is a panic, not a parry: the arms come up shaking over the head and no guard or block comes up
	 * for {@link #SHAKY_TICKS} ticks ({@link #shake}), until the key is let go and pressed again after it. A weapon that
	 * swings faster than a sword shortens it, by up to {@link #SHAKY_FAST_CUT} ({@link #shakyTicks}). Andy (2026-12-14):
	 * "defense needs to be more responsive". In a crowd nearly every press came just after a blow, so the guard hardly
	 * came up at all: now a panic press raises the guard at once, as a plain block with no parry window ({@code Guard#rush}).
	 */
	public static final int SHAKY_WINDOW = 8, SHAKY_TICKS = 14;
	public static final float SHAKY_FAST_CUT = 0.2F;
	/** A sword's attack speed, which a weapon has to beat to shorten the shaky block. */
	static final double SHAKY_BASE_SPEED = 1.6;

	/** Client to server: the guard key went down mid wind-up (a feint, {@code Fighting#feint}). */
	public record Feint() implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Feint> TYPE = new Type<>(JaymosPowers.id("feint"));
		public static final StreamCodec<ByteBuf, Feint> CODEC = StreamCodec.unit(new Feint());

		@Override
		public Type<Feint> type() {
			return TYPE;
		}
	}

	/** Client to server: the guard key went down just after a blow landed (a shaky block, {@link #shake}). */
	public record Shaky() implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Shaky> TYPE = new Type<>(JaymosPowers.id("shaky_block"));
		public static final StreamCodec<ByteBuf, Shaky> CODEC = StreamCodec.unit(new Shaky());

		@Override
		public Type<Shaky> type() {
			return TYPE;
		}
	}

	/** When a melee blow last landed on a player (game time); told only to them, so their client knows a press is a panic. */
	public static final AttachmentType<Long> STRUCK = AttachmentRegistry.create(JaymosPowers.id("struck_at"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** Until when (game time) a player is in a shaky block; told to everyone, who see the arms shake. */
	public static final AttachmentType<Long> SHAKY = AttachmentRegistry.create(JaymosPowers.id("shaky_block"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Until when (game time) a player's guard key raises nothing, and their dodge doesn't go. */
	public record Commit(long guardUntil, long dodgeUntil) {
		static final StreamCodec<ByteBuf, Commit> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Commit::guardUntil,
			ByteBufCodecs.VAR_LONG, Commit::dodgeUntil, Commit::new);
	}

	/** On a player committed to a swing or flinching; told only to them (their client holds the guard and dodge back). */
	public static final AttachmentType<Commit> COMMIT = AttachmentRegistry.create(JaymosPowers.id("swing_commit"),
		builder -> builder.syncWith(Commit.CODEC, AttachmentSyncPredicate.targetOnly()));

	/**
	 * Until when (game time) a player's next blow is a riposte; told only to them, so their client can draw a move it starts
	 * out of the parry (the special cancel) as far along as the server has it ({@link #riposteWaiting}).
	 */
	public static final AttachmentType<Long> RIPOSTE = AttachmentRegistry.create(JaymosPowers.id("riposte_until"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** Server: when each mob last answered a blow (game time). */
	private static final Map<Mob, Long> ANSWERED = new WeakHashMap<>();

	private static @Nullable MethodHandle kingdomsAnswer, kingdomsSpoil, kingdomsBlow;

	private Tempo() {
	}

	public static void init() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Feint.TYPE, Feint.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Feint.TYPE,
			(payload, ctx) -> com.jaymospowers.combat.Fighting.feint(ctx.player()));
		Guard.PARRIED.register((player, attacker, perfect) ->
			riposteReady(player, perfect ? Guard.PERFECT_RIPOSTE_TICKS : Guard.PARRY_RIPOSTE_TICKS));
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Shaky.TYPE, Shaky.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Shaky.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			// (the server's own word on when the blow landed, with a couple of ticks' slack for the trip)
			if (panicking(player, SHAKY_WINDOW + 2)) {
				// (Andy, 2026-12-14: "defense needs to be more responsive") the panic no longer holds the guard back: it
				// comes up and blocks, it just can't parry ({@link #shake} is the old shaky block, kept for its pose)
				player.removeAttached(STRUCK);
				Guard.rush(player, SHAKY_WINDOW);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity attacker
				&& source.getDirectEntity() == attacker && attacker != player) {
				// a melee blow landed: a guard tried in the next moment is a shaky one
				player.setAttached(STRUCK, player.level().getGameTime());
			}
			if (!blocked && entity instanceof ServerPlayer player && source.getEntity() instanceof Mob mob && source.getDirectEntity() == mob
				&& !StanceAbility.unshaken(player)) {
				// a mob's blow landed on a player (not a shot): it flinches them, and spoils a swing they were winding up
				com.jaymospowers.combat.Fighting.struck(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> ANSWERED.clear());
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> combat = Class.forName("com.jaymoskingdoms.MobCombat");
				MethodHandles.Lookup lookup = MethodHandles.publicLookup();
				kingdomsAnswer = lookup.findStatic(combat, "answer", MethodType.methodType(boolean.class, Mob.class, LivingEntity.class, boolean.class));
				kingdomsSpoil = lookup.findStatic(combat, "spoil", MethodType.methodType(boolean.class, Mob.class));
				kingdomsBlow = lookup.findStatic(combat, "blowWithin", MethodType.methodType(boolean.class, Mob.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't reach Jaymo's Kingdoms' fighters (an older Kingdoms?); they keep their own pace", e);
			}
		}
	}

	// ---- the player's commitment (both sides) ----

	/** Whether {@code player}'s guard key raises nothing just now: mid-swing, flinching, or recovering from a miss. */
	public static boolean guardLocked(Player player) {
		Commit commit = player.getAttached(COMMIT);
		return commit != null && player.level().getGameTime() < commit.guardUntil();
	}

	/** Whether {@code player} can't dodge just now: flinching, or recovering from a miss. */
	public static boolean dodgeLocked(Player player) {
		Commit commit = player.getAttached(COMMIT);
		return commit != null && player.level().getGameTime() < commit.dodgeUntil();
	}

	/** Server: no guard for {@code ticks} from now; {@code exactly}, that and no longer, else at least that. */
	public static void lockGuard(ServerPlayer player, int ticks, boolean exactly) {
		Commit commit = player.getAttached(COMMIT);
		long until = player.level().getGameTime() + ticks;
		set(player, commit == null || exactly ? until : Math.max(commit.guardUntil(), until), commit == null ? 0L : commit.dodgeUntil());
	}

	/**
	 * Either side: whether a press of the guard key by {@code player} now is a panic, a blow having landed on them within
	 * {@code window} ticks, and no shaky block already holding them.
	 */
	public static boolean panicking(Player player, int window) {
		Long struck = player.getAttached(STRUCK);
		long now = player.level().getGameTime();
		return struck != null && now - struck >= 0 && now - struck <= window && !shaky(player);
	}

	/** Either side: whether {@code player} is in a shaky block just now. */
	public static boolean shaky(Player player) {
		Long until = player.getAttached(SHAKY);
		return until != null && player.level().getGameTime() < until;
	}

	/** How long a shaky block holds {@code player}: {@link #SHAKY_TICKS}, less for a weapon quicker than a sword. */
	public static int shakyTicks(Player player) {
		double speed = player.getAttributes().hasAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED)
			? player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED) : SHAKY_BASE_SPEED;
		float cut = (float)net.minecraft.util.Mth.clamp(speed / SHAKY_BASE_SPEED - 1.0, 0.0, SHAKY_FAST_CUT);
		return Math.max(1, Math.round(SHAKY_TICKS * (1.0F - cut)));
	}

	/** Server: {@code player} panicked into a shaky block: no guard and no block for {@link #shakyTicks}, and it shows. */
	public static void shake(ServerPlayer player) {
		int ticks = shakyTicks(player);
		lockGuard(player, ticks, false);
		player.setAttached(SHAKY, player.level().getGameTime() + ticks);
		player.removeAttached(STRUCK);
		if (Guard.raised(player)) {
			player.stopUsingItem();
		}
	}

	/** Server: no dodge for {@code ticks} from now (at least). */
	public static void lockDodge(ServerPlayer player, int ticks) {
		Commit commit = player.getAttached(COMMIT);
		long until = player.level().getGameTime() + ticks;
		set(player, commit == null ? 0L : commit.guardUntil(), commit == null ? until : Math.max(commit.dodgeUntil(), until));
	}

	/** Server: guard and dodge are both free at once (a vent broke the flinch, {@link Vent}). */
	public static void free(ServerPlayer player) {
		set(player, 0L, 0L);
	}

	/** Server: the guard is free at once (a dodge cut the swing short). */
	public static void freeGuard(ServerPlayer player) {
		Commit commit = player.getAttached(COMMIT);
		if (commit != null) {
			set(player, 0L, commit.dodgeUntil());
		}
	}

	/**
	 * Server: {@code target} is dazed for {@code ticks} (Kingdoms' Bell Ringer, a blunt blow to the head): it can't start a
	 * swing. A player's string waits it out and a swing they were winding up is lost (a plain swing out of the
	 * combat stance is weakened for as long), and their view sways; a mob's wind-up is spoiled and its mind stops, as
	 * Darktide's stun does.
	 */
	public static void daze(LivingEntity target, int ticks) {
		if (ticks <= 0 || !target.isAlive()) {
			return;
		}
		if (target instanceof ServerPlayer player) {
			com.jaymospowers.combat.Fighting.daze(player, ticks);
			player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, ticks, 2, false, false));
			// (the sway eases in and out, so it runs a second past the daze)
			player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NAUSEA, ticks + 20, 0, false, false));
		} else if (target instanceof Mob mob) {
			spoil(mob);
			com.jaymospowers.power.darktide.DarktideStatus.stun(mob, ticks);
		}
	}

	private static void set(ServerPlayer player, long guardUntil, long dodgeUntil) {
		long now = player.level().getGameTime();
		Commit commit = player.getAttached(COMMIT);
		if (guardUntil <= now && dodgeUntil <= now) {
			if (commit != null) {
				player.removeAttached(COMMIT);
			}
		} else if (commit == null || commit.guardUntil() != guardUntil || commit.dodgeUntil() != dodgeUntil) {
			// (told only when it changes: a swing's lock is asked for again every tick)
			player.setAttached(COMMIT, new Commit(guardUntil, dodgeUntil));
		}
	}

	// ---- the riposte ----

	/** Server: {@code player} parried; their next blow within {@code ticks} is a riposte. */
	public static void riposteReady(ServerPlayer player, int ticks) {
		player.setAttached(RIPOSTE, player.level().getGameTime() + ticks);
		// (the parry was the guard's: it's up, nothing holds it)
		freeGuard(player);
	}

	/**
	 * The special cancel (Andy, 2026-12-01: "ripostes should also extend to skills, using an ability or grab right after a
	 * parry reduces it's windup. like a fighting game special cancel"): the share of its wind-up a move {@code player}
	 * starts now keeps, {@link #SPECIAL_SHARE} if a parry's riposte is still waiting (it's spent on this move), else 1. A move
	 * with a wind-up asks it as it starts and shortens its wind-up by it. Server side.
	 */
	public static float specialCancel(ServerPlayer player) {
		return takeRiposte(player) ? SPECIAL_SHARE : 1.0F;
	}

	/**
	 * Server: how many ticks of a {@code windup}-tick move's wind-up {@code player} skips, starting it now: half of it if a
	 * parry's riposte is waiting (spent on this move), else none. A move starts its clock this far back.
	 */
	public static int skip(ServerPlayer player, int windup) {
		return Math.round(windup * (1.0F - specialCancel(player)));
	}

	/** A move started out of a parry keeps this share of its wind-up ({@link #specialCancel}). */
	public static final float SPECIAL_SHARE = 0.5F;

	/** Server: whether the blow {@code player} is starting now is a riposte (asked once a blow: it's spent). */
	public static boolean takeRiposte(ServerPlayer player) {
		Long until = player.removeAttached(RIPOSTE);
		return until != null && player.level().getGameTime() <= until;
	}

	/** Either side: whether {@code player}'s next blow (or move, {@link #specialCancel}) would be a riposte. Doesn't spend it. */
	public static boolean riposteWaiting(Player player) {
		Long until = player.getAttached(RIPOSTE);
		return until != null && player.level().getGameTime() <= until;
	}

	/** Either side: the ticks of a {@code windup}-tick move's wind-up that a special cancel skips (0 with no riposte waiting). */
	public static int skipped(Player player, int windup) {
		return riposteWaiting(player) ? Math.round(windup * (1.0F - SPECIAL_SHARE)) : 0;
	}

	// ---- mobs ----

	/**
	 * {@code mob} took a blow of {@code attacker}'s and its poise held: if it isn't already swinging, it swings back now
	 * (its usual wind-up and tell), no more often than every {@link #ANSWER_GAP} ticks.
	 */
	public static void answer(Mob mob, LivingEntity attacker) {
		if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive() || mob.getTarget() != attacker || AttackTells.windingUp(mob)) {
			return;
		}
		long now = level.getGameTime();
		Long last = ANSWERED.get(mob);
		if (last != null && now - last < ANSWER_GAP) {
			return;
		}
		if (kingdoms(mob, attacker, false)) {
			ANSWERED.put(mob, now);
			return;
		}
		if (melee(mob) && AttackTells.closeEnough(mob, attacker)) {
			ANSWERED.put(mob, now);
			AttackTells.windUp(mob, level, attacker);
		}
	}

	/**
	 * {@code player}'s swing met nobody: every mob after them within a block of its reach, not already swinging, punishes it
	 * with a quick white blow ({@link #PUNISH_WINDUP} ticks), landing inside the miss's recovery.
	 */
	public static void punish(ServerPlayer player) {
		ServerLevel level = player.level();
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(6.0),
			m -> m.isAlive() && m.getTarget() == player && !AttackTells.windingUp(m))) {
			if (kingdoms(mob, player, true)) {
				continue;
			}
			if (melee(mob) && AttackTells.withinReach(mob, player, PUNISH_SLACK)) {
				ANSWERED.put(mob, level.getGameTime());
				AttackTells.windUp(mob, level, player, PUNISH_WINDUP);
			}
		}
	}

	/** {@code mob}'s poise broke: the blow it was winding up is spoiled (ours, or a Kingdoms fighter's swing). */
	public static void spoil(Mob mob) {
		AttackTells.spoil(mob);
		MethodHandle spoil = kingdomsSpoil;
		if (spoil != null) {
			try {
				if ((boolean)spoil.invokeExact(mob)) {
					// (its star rides the mob: it goes with the swing)
					AttackTells.cancel(mob);
				}
			} catch (Throwable e) {
				JaymosPowers.LOGGER.warn("Couldn't spoil a Kingdoms fighter's swing", e);
				kingdomsSpoil = null;
			}
		}
	}

	/** Whether {@code mob} is a Kingdoms fighter winding up a swing just now (its blow still to land). */
	public static boolean kingdomsWindingUp(Mob mob) {
		MethodHandle blow = kingdomsBlow;
		if (blow == null) {
			return false;
		}
		try {
			return (boolean)blow.invokeExact(mob, Integer.MAX_VALUE / 2);
		} catch (Throwable e) {
			JaymosPowers.LOGGER.warn("Couldn't ask a Kingdoms fighter about its swing", e);
			kingdomsBlow = null;
			return false;
		}
	}

	/** Whether Kingdoms' fighters took {@code mob}'s answer ({@code quick}: punishing a miss) as one of their own swings. */
	private static boolean kingdoms(Mob mob, LivingEntity target, boolean quick) {
		MethodHandle answer = kingdomsAnswer;
		if (answer == null) {
			return false;
		}
		try {
			return (boolean)answer.invokeExact(mob, target, quick);
		} catch (Throwable e) {
			JaymosPowers.LOGGER.warn("Couldn't have a Kingdoms fighter answer", e);
			kingdomsAnswer = null;
			return false;
		}
	}

	/** Whether {@code mob} fights hand to hand through vanilla's melee goal (whose blows {@link AttackTells} winds up). */
	private static boolean melee(Mob mob) {
		for (net.minecraft.world.entity.ai.goal.WrappedGoal goal : ((com.jaymospowers.mixin.MobGoalsAccessor)mob).jaymospowers$goals().getAvailableGoals()) {
			if (goal.getGoal() instanceof MeleeAttackGoal) {
				return true;
			}
		}
		return false;
	}
}
