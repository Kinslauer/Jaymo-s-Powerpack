package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.PowersCompat;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.ChatFormatting;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How a spirit stands with its keeper in a fight. Andy (2026-12-08): "The reaper, thellasy and ambrose should fight like the
 * stands do in this mod", picks b1 to b10 of the spirit-stands list: the shared rules for every spirit.
 * <ul>
 * <li><b>Stepping out</b> (b1): in a fight the figure steps a pace ahead and to the keeper's right ({@link #STEP_AHEAD},
 * {@link #STEP_RIGHT}) and its blows come from there; out of a fight it goes back to their back. The client draws it from
 * the {@link #FIGHT} bit; while the spirit guard is up it stands square in front instead.</li>
 * <li><b>Stances</b> (b2, b3): {@link #COMMAND} (only your keys, and an empty left hand is its jab), {@link #GUARD} (from bond
 * {@link #GUARD_BOND}: it goes after hostiles near you and hits back at what strikes you from behind; its arts cost
 * {@link #GUARD_COST} times as much and its strikes wait {@link #GUARD_SLOW} times as long) and {@link #READY} (half out: no
 * strikes, turns a blow from the front or sides every {@link #READY_BLOCK_GAP} ticks and bats a shot away every
 * {@link #READY_BAT_GAP}, no drain out of a fight, and guarding in it refills mana). Changed with sneak and hold of the spirit
 * key (b4) or on the ] wheel.</li>
 * <li><b>The spirit guard</b> (b6, Andy: "it guards whatever you hold, weapon or not"): F held with the spirit out, it takes
 * the blows: front none, sides half ({@link #dealt}), back all; {@link #GUARD_BLOCK_COST} mana a block; after
 * {@link #GUARD_BLOWS} blows (a heavy one counts {@link #HEAVY_COUNT}) it breaks, and for {@link #BROKEN_TICKS} there's no
 * guard, parry or shield (Powers' guard key asks {@link #takesGuard}).</li>
 * <li><b>Mana as its energy</b> (b7): calling it takes {@link #SUMMON_SHARE} of the bar and needs {@link #SUMMON_NEED}; it
 * drains {@link #FIGHT_DRAIN} times as fast in a fight; landed blows give {@link #REFUND} back ({@link SpiritFoes#strike});
 * at empty it vanishes and can't be called for {@link #RECALL_LOCK} ticks.</li>
 * <li><b>What can strike a spirit</b> (b8): only another spirit, the Grue, the Reaper, a spell, or a Valor-coated fist or
 * blade ({@link #strikesSpirit}). Those pass every guard and turn of the spirit and land on its keeper, and never twice for
 * one blow ({@link #once}). A coated swing at a stepped-out figure lands on its keeper ({@link #strikeFigure}).</li>
 * <li><b>Bond gates</b> (g2): under {@link #HALF_BOND} it only comes half out (ready stance and the guard, no strikes); from
 * there to {@link #FREE_BOND} it fades {@link #EMERGING_FADE} ticks out of a fight; from {@link #FREE_BOND} no limit.</li>
 * </ul>
 */
public final class SpiritStance {
	/** The stances (the low bits of {@link #STANCE}); the work stance (w1-w3): it does chores, not fights ({@link SpiritWork}). */
	public static final int COMMAND = 0, GUARD = 1, READY = 2, WORK = 3;
	/** How many stances can be picked now. */
	public static final int STANCES = 4;
	/** Bits beside the stance: stepped out for a fight, the spirit guard up, the guard broken. */
	static final int KIND_MASK = 7, FIGHT = 8, GUARDING = 16, BROKEN = 32;

	/** Its stance and how it stands now; saved, kept through death, synced to everyone (they draw it). */
	public static final AttachmentType<Integer> STANCE = AttachmentRegistry.create(JaymosKingdoms.id("spirit_stance"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/**
	 * (spirit-stands a1) Whom Ambrose's guard stands over instead of his keeper: the friend's entity id, or absent. Not saved;
	 * synced to everyone (they draw him standing at that friend).
	 */
	public static final AttachmentType<Integer> GUARDED = AttachmentRegistry.create(JaymosKingdoms.id("spirit_guarded"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** a1: how far off a friend he can be sent to guard (blocks), and how far above or below. */
	static final double FRIEND_REACH = 12.0, FRIEND_RISE = 3.0;

	/** Where the stepped-out figure stands from its keeper's feet (blocks ahead, blocks to the right); and guarding, ahead. */
	public static final double STEP_AHEAD = 0.9, STEP_RIGHT = 0.7, GUARD_AHEAD = 0.75;
	/** Ticks after the fight ends that it stays stepped out; how often the fight is looked for (ticks). */
	static final int FIGHT_LINGER = 60, FIGHT_CHECK = 5;

	/** Bond under which it only comes half out; for the guard stance; from which it holds its shape out of a fight. */
	public static final int HALF_BOND = 10, GUARD_BOND = 20, FREE_BOND = 25;
	/** Ticks out of a fight a spirit between {@link #HALF_BOND} and {@link #FREE_BOND} holds its shape. */
	static final int EMERGING_FADE = 240;

	/** Guard stance: its arts' price, its strikes' wait; how near a hostile it goes after (blocks); its blow back's rest. */
	static final float GUARD_COST = 1.25F, GUARD_SLOW = 1.5F;
	static final double GUARD_RANGE = 5.0, RIPOSTE_RANGE = 7.0;
	static final int RIPOSTE_GAP = 30;

	/** Ready stance: ticks between turned blows and between batted shots; mana a second back while guarding in it. */
	static final int READY_BLOCK_GAP = 100, READY_BAT_GAP = 40;
	static final float READY_REFILL = 1.0F;

	/** The front (cosine of 60 degrees) and the back (of 120); a side blow takes this share. */
	static final double FRONT_COS = 0.5, BACK_COS = -0.5;
	static final float SIDE_SHARE = 0.5F;
	/** a1: Ambrose, the best guard of them: side blows land for a quarter, and his guard holds this many blows. */
	static final float AMBROSE_SIDE_SHARE = 0.25F;
	static final int AMBROSE_GUARD_BLOWS = 12;

	/** The spirit guard: mana a block; blows before it breaks; a heavy blow's hurt and its count; the break (ticks). */
	static final float GUARD_BLOCK_COST = 2.0F, HEAVY = 8.0F;
	static final int GUARD_BLOWS = 8, HEAVY_COUNT = 2, BROKEN_TICKS = 60;
	/** A blow off the count each this many ticks the guard is down. */
	static final int GUARD_MEND_TICKS = 40;

	/** Mana: the share of the bar a summons takes and the share it needs; the drain in a fight; a landed blow's mana back. */
	static final float SUMMON_SHARE = 0.10F, SUMMON_NEED = 0.25F, FIGHT_DRAIN = 2.0F, REFUND = 1.0F;
	/** Ticks a spirit that ran dry can't be called. */
	static final int RECALL_LOCK = 200;

	/** How far a coated swing reaches a figure (blocks). */
	static final double FIGURE_REACH = 4.0;

	/** What is kept for each keeper while they play. */
	static final class Keep {
		long lastFight = Long.MIN_VALUE / 2, calm, guardStart, readyBlock, readyBat, riposte, guardAuto, turn, brokenUntil, recallAt, mendAt;
		boolean guardWas;
		int blows;
		/** The last blow that struck the spirit: who, and when ({@link #once}). */
		@Nullable UUID lastBy;
		long lastAt = -1L;
	}

	private static final Map<UUID, Keep> KEEP = new HashMap<>();
	/** A side blow the guard half took, by who was struck: the tick, and the share let through ({@link #dealt}). */
	private record Half(long tick, float share) {
	}

	private static final Map<UUID, Half> HALF = new HashMap<>();
	/** a1: the friend each Ambrose guards, by the friend: their keeper. */
	private static final Map<UUID, UUID> GUARDS = new HashMap<>();

	private SpiritStance() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("spirit stance attachment: {}", STANCE);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && player.isAlive() && taken > 0.0F) {
				riposte(player, source);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KEEP.clear();
			HALF.clear();
			GUARDS.clear();
		});
	}

	static void forget(UUID id) {
		KEEP.remove(id);
		HALF.remove(id);
		GUARDS.values().removeIf(id::equals);
	}

	static Keep keep(ServerPlayer player) {
		return KEEP.computeIfAbsent(player.getUUID(), id -> new Keep());
	}

	// ---- reading it (both sides) ------------------------------------------------------------------------------------

	private static int bits(Entity e) {
		Integer v = e.getAttached(STANCE);
		return v == null ? 0 : v;
	}

	/** The stance {@code e} picked ({@link #COMMAND} if none). */
	public static int stance(Entity e) {
		return Math.clamp(bits(e) & KIND_MASK, 0, STANCES - 1);
	}

	/** The stance it holds now: half out under {@link #HALF_BOND}; no guard stance under {@link #GUARD_BOND}. */
	public static int effective(Entity e, SpiritState state) {
		if (state.bond() < HALF_BOND && !Grue.born(state)) {
			return READY;
		}
		int s = stance(e);
		return s == GUARD && state.bond() < GUARD_BOND ? COMMAND : s;
	}

	/** The stance {@code e}'s spirit holds now (or their Reaper's, from its Reach), or -1 with none out. */
	public static int effective(Entity e) {
		SpiritState state = Spirits.state(e);
		if (state == null) {
			return ReaperStand.out(e) ? stance(e) : -1;
		}
		return !state.out() ? -1 : effective(e, state);
	}

	/** Whether {@code e} has something to fight with at their side: a spirit out, or a Reaper grown to its Reach. */
	public static boolean fights(Entity e) {
		return Spirits.out(e) || ReaperStand.out(e);
	}

	/** Whether {@code e}'s spirit (or Reaper) is out and stepped out for a fight. */
	public static boolean stepped(Entity e) {
		return (bits(e) & FIGHT) != 0 && fights(e);
	}

	/** Whether {@code e}'s spirit guard (or the Reaper's) is up. */
	public static boolean guarding(Entity e) {
		return (bits(e) & GUARDING) != 0 && fights(e);
	}

	/** Whether {@code e}'s spirit guard is broken (no guard, parry or shield). */
	public static boolean broken(Entity e) {
		return (bits(e) & BROKEN) != 0;
	}

	/** Whether its strikes are open (not in the ready stance, nor half out). */
	public static boolean mayStrike(Entity e, SpiritState state) {
		int s = effective(e, state);
		return s != READY && s != WORK;
	}

	/**
	 * Asked by Jaymo's Powers' guard key (both sides) with F held: true when F is the spirit's guard (a spirit out), or the guard
	 * is broken, so nothing in the hands comes up.
	 */
	public static boolean takesGuard(Player player) {
		return fights(player) || broken(player);
	}

	/** Asked by Jaymo's Powers' dodge (both sides): whether the spirit (or the Reaper, from its Reach) carries its keeper's dash and leap. */
	public static boolean carries(Player player) {
		return fights(player);
	}

	/**
	 * Jaymo's Powers' dodge (b9): the spirit pulled {@code player} through a dash in place of the roll, or ({@code leap}) threw
	 * them into a leap off a sprinting jump. Its arms show it, and a breath of its mana.
	 */
	public static void carried(ServerPlayer player, boolean leap) {
		SpiritState state = Spirits.state(player);
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (state == null && ReaperStand.out(player)) {
			ReaperStand.carried(level, player, leap);
		} else if (state == null || !state.out()) {
			return;
		} else {
			Spirits.show(player, leap ? Poses.THROW : Poses.PULL);
			Mana.sendSeen(level, Mana.MOTE, player.getX(), player.getY() + 0.6, player.getZ(), 14, 0.4, 0.3, 0.4, 0.06);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS,
			leap ? 0.7F : 0.45F, leap ? 1.1F : 1.5F);
	}

	/** Whether {@code stance} can be picked by {@code e} now (the ] wheel offers these). */
	public static boolean offered(Player player, int stance) {
		SpiritState state = Spirits.state(player);
		if (state == null) {
			// (r7) the Reaper, from its Reach, takes every stance
			return ReaperStand.out(player) && stance >= 0 && stance < STANCES;
		}
		if (com.jaymoskingdoms.spirits.Grue.born(state)) {
			return false;
		}
		return switch (stance) {
			case COMMAND -> state.bond() >= HALF_BOND;
			case GUARD -> state.bond() >= GUARD_BOND;
			case READY -> true;
			case WORK -> state.bond() >= HALF_BOND;
			default -> false;
		};
	}

	/** Whether {@code stance} is the one {@code player} picked (the wheel marks it). */
	public static boolean picked(Player player, int stance) {
		return (Spirits.state(player) != null || ReaperStand.out(player)) && stance(player) == stance;
	}

	/** Where {@code e}'s stepped-out figure stands (its feet). */
	public static Vec3 figureAt(LivingEntity e) {
		double[] step = figureStep(e);
		float yaw = e.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
		double fx = -net.minecraft.util.Mth.sin(yaw), fz = net.minecraft.util.Mth.cos(yaw);
		double rx = -net.minecraft.util.Mth.cos(yaw), rz = -net.minecraft.util.Mth.sin(yaw);
		return e.position().add(fx * step[0] + rx * step[1], 0.0, fz * step[0] + rz * step[1]);
	}

	/**
	 * Where {@code e}'s figure stands out from it when stepped out or guarding, as blocks ahead of its body and to its right
	 * (both sides work it out alike; the client eases the arms there): square in front on guard, or (a1) in front of the friend
	 * Ambrose guards; (t1) Thessaly stands off to one side, up to {@link ThessalyStand#STAND_OFF}; the rest a pace ahead and right.
	 */
	public static double[] figureStep(LivingEntity e) {
		boolean guard = guarding(e);
		if (guard) {
			LivingEntity friend = guardedFriend(e);
			if (friend == null) {
				return new double[] {GUARD_AHEAD, 0.0};
			}
			float yaw = e.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
			double fx = -net.minecraft.util.Mth.sin(yaw), fz = net.minecraft.util.Mth.cos(yaw);
			double rx = -net.minecraft.util.Mth.cos(yaw), rz = -net.minecraft.util.Mth.sin(yaw);
			Vec3 at = friend.position().add(Vec3.directionFromRotation(0.0F, friend.getYRot()).scale(GUARD_AHEAD)).subtract(e.position());
			return new double[] {at.x * fx + at.z * fz, at.x * rx + at.z * rz};
		}
		SpiritState state = Spirits.state(e);
		if (state != null && state.kind() == Spirits.THESSALY) {
			return new double[] {ThessalyStand.STAND_AHEAD, ThessalyStand.standOff(e)};
		}
		return new double[] {STEP_AHEAD, STEP_RIGHT};
	}

	/** a1: the friend {@code e}'s Ambrose stands guard over now, or null (both sides). */
	public static @Nullable LivingEntity guardedFriend(Entity e) {
		Integer id = e.getAttached(GUARDED);
		return id != null && e.level().getEntity(id) instanceof LivingEntity friend && friend.isAlive() ? friend : null;
	}

	/** The stepped-out figure's box, or null when it isn't stepped out. */
	public static @Nullable AABB figureBox(LivingEntity e) {
		if (!stepped(e) && !guarding(e)) {
			return null;
		}
		Vec3 at = figureAt(e);
		return new AABB(at.x - 0.3, at.y, at.z - 0.3, at.x + 0.3, at.y + 1.8 * e.getScale(), at.z + 0.3);
	}

	// ---- changing it ------------------------------------------------------------------------------------------------

	private static void setBits(ServerPlayer player, int bits) {
		if (bits(player) != bits) {
			player.setAttached(STANCE, bits);
		}
	}

	/** Sneak and hold of the spirit key: the next stance it may take, with a soft chime (no words). */
	static void cycle(ServerPlayer player, @Nullable SpiritState state) {
		int now = state == null ? stance(player) : effective(player, state);
		for (int i = 1; i <= STANCES; i++) {
			int next = (now + i) % STANCES;
			if (offered(player, next)) {
				pick(player, next);
				return;
			}
		}
		pick(player, now);
	}

	/** The ] wheel's pick: {@code stance}, if it may take it. */
	static void pick(ServerPlayer player, int stance) {
		if (stance < 0 || stance >= STANCES || !offered(player, stance)) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.6F, 0.6F);
			return;
		}
		setBits(player, (bits(player) & ~KIND_MASK) | stance);
		float pitch = stance == GUARD ? 0.75F : stance == READY ? 1.35F : stance == WORK ? 1.15F : 1.0F;
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, pitch);
		if (fights(player) && player.level() instanceof ServerLevel level) {
			SpiritState state = Spirits.state(player);
			int color = state == null ? com.jaymoskingdoms.night.undead.Reaper.RED : Spirits.of(state.kind()).color() & 0xFFFFFF;
			Fx.ring(level, player.position().add(0.0, 0.1, 0.0), 0.9F, color);
		}
	}

	// ---- mana (b7) --------------------------------------------------------------------------------------------------

	/** Whether {@code player} may call their spirit now; a word if not. */
	static boolean maySummon(ServerPlayer player) {
		Keep keep = keep(player);
		if (player.level().getGameTime() < keep.recallAt) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spirit.spent").withStyle(ChatFormatting.BLUE));
			return false;
		}
		if (!player.isCreative() && Mana.current(player) < Mana.max(player) * SUMMON_NEED) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spirit.summon_mana").withStyle(ChatFormatting.BLUE));
			return false;
		}
		return true;
	}

	/** What calling it costs {@code player}. */
	static float summonCost(ServerPlayer player) {
		return Math.max(1.0F, Mana.max(player) * SUMMON_SHARE);
	}

	/** It was called: the fight clock starts afresh. */
	static void summoned(ServerPlayer player) {
		Keep keep = keep(player);
		keep.calm = player.level().getGameTime();
		keep.blows = 0;
	}

	/** f6: a road keeper cut {@code player}'s spirit away: it can't be called for {@code ticks}. */
	public static void lockRecall(ServerPlayer player, int ticks) {
		Keep keep = keep(player);
		keep.recallAt = Math.max(keep.recallAt, player.level().getGameTime() + ticks);
	}

	/** It ran dry and vanished: it can't be called again for {@link #RECALL_LOCK}. */
	static void ranDry(ServerPlayer player) {
		keep(player).recallAt = player.level().getGameTime() + RECALL_LOCK;
	}

	/** The mana its being out takes this second. */
	static float drain(ServerPlayer player, SpiritState state) {
		boolean fight = stepped(player);
		int stance = effective(player, state);
		if (stance == WORK && !fight) {
			// (w2) work out of a fight costs nothing
			return 0.0F;
		}
		if (stance == READY && (!fight || guarding(player))) {
			// (out of a fight it costs nothing half out; guarding in it, the mana comes back instead: tick)
			return 0.0F;
		}
		return Spirits.DRAIN_PER_SECOND * (fight ? FIGHT_DRAIN : 1.0F) * SpiritGrowth.drainTimes(player);
	}

	/** Mana poured back into {@code player}, never past their most (so it never strains). */
	static void refill(ServerPlayer player, float amount) {
		float room = Mana.max(player) - Mana.current(player);
		if (room > 0.0F && amount > 0.0F) {
			Mana.give(player, Math.min(room, amount));
		}
	}

	/** The price of an art cast in this stance (the guard stance's arts cost more). */
	static float costTimes(ServerPlayer player) {
		return effective(player) == GUARD ? GUARD_COST : 1.0F;
	}

	/** The wait after {@code move} in this stance (the guard stance's strikes are slower). */
	static float cooldownTimes(ServerPlayer player, Move move) {
		return effective(player) == GUARD && move.intent() == Mana.HARM ? GUARD_SLOW : 1.0F;
	}

	// ---- every tick -------------------------------------------------------------------------------------------------

	/** Every tick while it's out (after the drain): the fight, the guard key, the bits the client draws. False if it faded. */
	static boolean tick(ServerPlayer player, SpiritState state, long now) {
		Keep keep = stand(player, now);
		boolean fight = now - keep.lastFight < FIGHT_LINGER;
		boolean held = keep.guardWas;
		if (held && now % 12L == 0L) {
			Ambrose.holdPose(player, Poses.WARD, now);
		}
		if (state.bond() >= HALF_BOND && state.bond() < FREE_BOND && !Grue.taken(player) && !Grue.born(state)) {
			// (g2) not yet bonded: out of a fight it can't hold its shape long
			if (fight || held) {
				keep.calm = now;
			} else if (now - keep.calm >= EMERGING_FADE) {
				Spirits.putAway(player, null);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 0.5F);
				return false;
			}
		}
		if (held && effective(player, state) == READY && now % 20L == 0L) {
			refill(player, READY_REFILL);
		}
		return true;
	}

	/**
	 * Every tick for a spirit out, or a Reaper from its Reach ({@link ReaperStand#tick}): the fight looked for, the guard key
	 * read, its mending, and the bits the client draws from. Its keep.
	 */
	static Keep stand(ServerPlayer player, long now) {
		Keep keep = keep(player);
		if ((now + player.getId()) % FIGHT_CHECK == 0L && PowersCompat.inCombat(player)) {
			keep.lastFight = now;
		}
		boolean fight = now - keep.lastFight < FIGHT_LINGER;
		boolean broken = now < keep.brokenUntil;
		boolean held = PowersCompat.guardKeyHeld(player) && !broken;
		if (held && !keep.guardWas) {
			keep.guardStart = now;
			// (a1) Ambrose goes to guard the friend you look at, instead of you
			guardFriend(player, pickFriend(player));
		} else if (!held && keep.guardWas) {
			guardFriend(player, null);
		}
		keep.guardWas = held;
		if (!held && keep.blows > 0 && now - keep.mendAt >= GUARD_MEND_TICKS) {
			keep.blows--;
			keep.mendAt = now;
		}
		int bits = (bits(player) & KIND_MASK) | (fight ? FIGHT : 0) | (held ? GUARDING : 0) | (broken ? BROKEN : 0);
		setBits(player, bits);
		if (broken && player.isBlocking()) {
			// (Guard Broken: no shield either)
			player.stopUsingItem();
		}
		return keep;
	}

	/** a1: the friend {@code player} looks at, near enough for Ambrose to stand over, if their spirit is Ambrose. */
	private static @Nullable LivingEntity pickFriend(ServerPlayer player) {
		SpiritState state = Spirits.state(player);
		if (state == null || !state.out() || state.kind() != Spirits.AMBROSE) {
			return null;
		}
		LivingEntity e = com.jaymoskingdoms.Arcana.sighted(player);
		if (e == null || e == player || !AmbroseArts.friend(player, e) || e.distanceTo(player) > FRIEND_REACH
			|| Math.abs(e.getY() - player.getY()) > FRIEND_RISE) {
			return null;
		}
		return e;
	}

	/** a1: Ambrose stands over {@code friend} now (null: over his keeper again). */
	private static void guardFriend(ServerPlayer player, @Nullable LivingEntity friend) {
		GUARDS.values().removeIf(player.getUUID()::equals);
		if (friend == null) {
			if (player.getAttached(GUARDED) != null) {
				player.removeAttached(GUARDED);
			}
			return;
		}
		GUARDS.put(friend.getUUID(), player.getUUID());
		player.setAttached(GUARDED, friend.getId());
		if (player.level() instanceof ServerLevel level) {
			Fx.ring(level, friend.position().add(0.0, 0.1, 0.0), 0.9F, Spirits.of(Spirits.AMBROSE).color() & 0xFFFFFF);
			level.playSound(null, friend.getX(), friend.getY(), friend.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 0.9F);
		}
	}

	/** The Reaper's guard stance, from its Reach, each think ({@link ReaperStand#tick}): the nearest hostile it may go after, if its blow is due. */
	static @Nullable LivingEntity guardFoe(ServerPlayer player, long now, int gap) {
		Keep keep = keep(player);
		if (now < keep.guardAuto || SpiritBarrage.busy(player) || SpiritClash.inClash(player)) {
			return null;
		}
		LivingEntity foe = null;
		double best = GUARD_RANGE * GUARD_RANGE;
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(GUARD_RANGE),
			m -> m.isAlive() && (m instanceof Enemy || m.getTarget() == player) && SpiritFoes.foe(player, m, false))) {
			double d = mob.distanceToSqr(player);
			if (d < best) {
				best = d;
				foe = mob;
			}
		}
		if (foe != null) {
			keep.guardAuto = now + gap;
		}
		return foe;
	}

	/** It went away: the transient bits off (the stance is kept). */
	static void putAway(ServerPlayer player) {
		setBits(player, bits(player) & KIND_MASK & ~(FIGHT | GUARDING));
		guardFriend(player, null);
		Keep keep = KEEP.get(player.getUUID());
		if (keep != null) {
			keep.guardWas = false;
		}
	}

	/** Every {@link Spirits#THINK_EVERY} ticks while it's out: the guard stance goes after hostiles near. */
	static void think(ServerPlayer player, SpiritState state, long now) {
		if (effective(player, state) != GUARD || SpiritBarrage.busy(player) || SpiritClash.inClash(player)) {
			return;
		}
		if (state.kind() == Spirits.AMBROSE) {
			// (a2) he doesn't hunt: he shoves back what closes in
			AmbroseStand.think(player, state, keep(player), now);
			return;
		}
		Keep keep = keep(player);
		int kind = Math.clamp(state.kind(), 0, SpiritPunch.COOLDOWN.length - 1);
		if (now < keep.guardAuto) {
			return;
		}
		LivingEntity foe = null;
		double best = GUARD_RANGE * GUARD_RANGE;
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(GUARD_RANGE),
			m -> m.isAlive() && (m instanceof Enemy || m.getTarget() == player) && SpiritFoes.foe(player, m, false))) {
			double d = mob.distanceToSqr(player);
			if (d < best) {
				best = d;
				foe = mob;
			}
		}
		if (foe == null || !payAuto(player, SpiritPunch.COST * GUARD_COST)) {
			return;
		}
		keep.guardAuto = now + (long)(SpiritPunch.COOLDOWN[kind] * GUARD_SLOW);
		SpiritPunch.strikeAt(player, state, foe, 1.0F);
	}

	/** Pays for a blow the stance throws on its own: never below {@link Spirits#ACT_FLOOR}. */
	static boolean payAuto(ServerPlayer player, float cost) {
		return Mana.canPay(player, cost + Spirits.ACT_FLOOR) && Mana.pay(player, cost, Mana.HARM);
	}

	/** In the guard stance it hits back at whatever struck you from behind (a short rest between). */
	private static void riposte(ServerPlayer player, DamageSource source) {
		SpiritState state = Spirits.state(player);
		boolean reaper = state == null && ReaperStand.out(player);
		if (!reaper && (state == null || !state.out() || state.kind() == Spirits.AMBROSE) || effective(player) != GUARD || !(source.getEntity() instanceof LivingEntity by)
			|| by == player || by.distanceTo(player) > RIPOSTE_RANGE || !SpiritFoes.foe(player, by, true) || SpiritBarrage.busy(player)) {
			return;
		}
		Vec3 from = by.position();
		if (facing(player, from) > BACK_COS) {
			return;
		}
		Keep keep = keep(player);
		long now = player.level().getGameTime();
		if (now < keep.riposte || !payAuto(player, SpiritPunch.COST * GUARD_COST)) {
			return;
		}
		keep.riposte = now + RIPOSTE_GAP;
		if (reaper) {
			ReaperStand.cut(player, by, 1.0F);
		} else {
			SpiritPunch.strikeAt(player, state, by, 1.0F);
		}
	}

	/** The cosine between where {@code player} faces (flat) and the way to {@code from}: 1 ahead, -1 behind. */
	static double facing(LivingEntity player, Vec3 from) {
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 to = new Vec3(from.x - player.getX(), 0.0, from.z - player.getZ());
		if (to.lengthSqr() < 1.0E-4) {
			return 1.0;
		}
		return to.normalize().dot(look);
	}

	// ---- blows on the keeper (b3, b6, b8, p2, p4, p6) ---------------------------------------------------------------

	/**
	 * b8: whether {@code source} is one that can strike a spirit: another spirit's or any spell (magic), the Grue's, the
	 * Reaper's, or a Valor-coated fist or blade. These pass every guard and turn the spirit has.
	 */
	public static boolean strikesSpirit(DamageSource source) {
		if (com.jaymoskingdoms.Valor.pierces(source) || source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
			return true;
		}
		Entity by = source.getEntity();
		return by != null && (Grue.taken(by) || by instanceof Player p && com.jaymoskingdoms.night.undead.Reaper.has(p));
	}

	/** b8: a blow that struck the spirit lands on its keeper once: false for a second from the same hand in the same tick. */
	static boolean once(ServerPlayer player, DamageSource source) {
		Entity by = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
		if (by == null) {
			return true;
		}
		Keep keep = keep(player);
		long now = player.level().getGameTime();
		if (by.getUUID().equals(keep.lastBy) && keep.lastAt == now) {
			return false;
		}
		keep.lastBy = by.getUUID();
		keep.lastAt = now;
		if (stepped(player) && player.level() instanceof ServerLevel level) {
			// (it was the figure that took it: a flicker where it stands)
			Vec3 at = figureAt(player).add(0.0, 1.0, 0.0);
			level.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 8, 0.25, 0.4, 0.25, 0.1);
		}
		return true;
	}

	/**
	 * A blow is about to land on {@code player} with their spirit out (and it isn't one that strikes spirits): the spirit's
	 * parry as the guard comes up (Grimsby), its guard, the ready stance's turns, and the last-ditch turn-aside. True cancels it.
	 */
	static boolean defend(ServerPlayer player, @Nullable SpiritState state, DamageSource source, float amount) {
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_FALL)
			|| !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Vec3 from = source.getSourcePosition();
		Entity direct = source.getDirectEntity();
		boolean shot = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		boolean melee = !shot && direct instanceof LivingEntity && direct == source.getEntity();
		if (from == null || !shot && !melee) {
			return false;
		}
		Keep keep = keep(player);
		long now = level.getGameTime();
		double cos = facing(player, from);
		if (keep.guardWas && now >= keep.brokenUntil && guardedFriend(player) == null) {
			// p6: Grimsby's parry as the guard comes up turns blows and shots
			if (state != null && SpiritInstincts.parryOpen(player, state, now - keep.guardStart) && cos > BACK_COS) {
				turned(level, player, state, direct, Spirits.FLASH_PARRY, SoundEvents.TRIDENT_HIT);
				SpiritGrowth.deed(player, SpiritGrowth.GUARD, 1);
				if (melee) {
					// (with him out F is his, so his parry opens the parry strike where your own weapon's would)
					SpiritParryStrike.parried(player, (LivingEntity)direct);
				}
				return true;
			}
			int took = block(level, player, state, keep, player, cos, shot, direct, amount, now);
			if (took != 0) {
				return took == 1;
			}
		}
		// (a2) Ambrose in the guard stance: a blow from behind is caught by an aegis, not answered
		if (state != null && state.kind() == Spirits.AMBROSE && effective(player, state) == GUARD && cos <= BACK_COS && now >= keep.riposte
			&& payAuto(player, SpiritPunch.COST * GUARD_COST)) {
			keep.riposte = now + RIPOSTE_GAP;
			turned(level, player, state, direct, Spirits.FLASH_WARD, SoundEvents.SHIELD_BLOCK.value());
			Spirits.show(player, Poses.AEGIS);
			SpiritGrowth.nature(player, Spirits.AMBROSE, SpiritGrowth.GUARD, 1);
			return true;
		}
		int stance = state == null ? effective(player) : effective(player, state);
		if (stance == READY && !keep.guardWas) {
			if (shot && now >= keep.readyBat) {
				keep.readyBat = now + READY_BAT_GAP;
				turned(level, player, state, direct, Spirits.FLASH_WARD, SoundEvents.PLAYER_ATTACK_WEAK);
				SpiritGrowth.deed(player, SpiritGrowth.GUARD, 1);
				return true;
			}
			if (melee && cos > BACK_COS && now >= keep.readyBlock) {
				keep.readyBlock = now + READY_BLOCK_GAP;
				turned(level, player, state, null, Spirits.FLASH_WARD, SoundEvents.SHIELD_BLOCK.value());
				SpiritGrowth.deed(player, SpiritGrowth.GUARD, 1);
				return true;
			}
		}
		// p2: the last-ditch turn-aside, every spirit
		if (melee && source.getEntity() instanceof Mob mob && now >= keep.turn && SpiritInstincts.lastDitch(player, mob)) {
			keep.turn = now + SpiritInstincts.turnRest(state);
			turned(level, player, state, null, Spirits.FLASH_PARRY, SoundEvents.TRIDENT_HIT);
			SpiritGrowth.deed(player, SpiritGrowth.GUARD, 1);
			return true;
		}
		return false;
	}

	/**
	 * The spirit guard takes a blow on {@code victim} (its keeper, or the friend Ambrose stands over): {@code cos} is where the
	 * blow came from against where {@code victim} faces. 1 when it was stopped whole, 2 when a side blow goes through at its
	 * share ({@link #dealt}), 0 when the guard didn't take it (from behind, or no mana for it).
	 */
	private static int block(ServerLevel level, ServerPlayer player, @Nullable SpiritState state, Keep keep, LivingEntity victim, double cos,
		boolean shot, @Nullable Entity direct, float amount, long now) {
		if (cos <= BACK_COS || !Mana.canPay(player, GUARD_BLOCK_COST)) {
			return 0;
		}
		Mana.pay(player, GUARD_BLOCK_COST, Mana.WARD);
		SpiritGrowth.deed(player, SpiritGrowth.GUARD, 1);
		// p4: Ambrose's desperate guard feeds you
		if (state != null) {
			SpiritInstincts.guardFed(player, state);
		}
		keep.blows += amount >= HEAVY ? HEAVY_COUNT : 1;
		keep.mendAt = now;
		if (state == null) {
			// (r8) the Reaper's wings close in front of you, or before them, its scythe's shaft
			ReaperStand.guarded(level, player);
		} else {
			Spirits.show(player, Poses.WARD);
		}
		if (keep.blows >= SpiritGrowth.guardBlows(player)) {
			guardBreak(level, player, keep, now);
		}
		if (cos >= FRONT_COS) {
			level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.8F, 1.4F);
			if (shot && direct != null) {
				direct.discard();
			}
			return 1;
		}
		// (a side blow: a share gets through, taken off in dealt; a1: Ambrose lets through only a quarter)
		HALF.put(victim.getUUID(), new Half(now, state != null && state.kind() == Spirits.AMBROSE ? AMBROSE_SIDE_SHARE : SIDE_SHARE));
		return 2;
	}

	/**
	 * a1: a blow is about to land on {@code friend}, whom a keeper's Ambrose stands guard over: his guard takes it by the
	 * guard's rules, from where the friend faces. True cancels it.
	 */
	static boolean defendFriend(LivingEntity friend, DamageSource source, float amount) {
		UUID keeperId = GUARDS.get(friend.getUUID());
		if (keeperId == null || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_FALL)
			|| strikesSpirit(source) || !(friend.level() instanceof ServerLevel level)) {
			return false;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(keeperId);
		SpiritState state = player == null ? null : Spirits.state(player);
		if (player == null || state == null || !state.out() || !guarding(player) || guardedFriend(player) != friend) {
			GUARDS.remove(friend.getUUID());
			return false;
		}
		Vec3 from = source.getSourcePosition();
		Entity direct = source.getDirectEntity();
		boolean shot = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		boolean melee = !shot && direct instanceof LivingEntity && direct == source.getEntity();
		Keep keep = keep(player);
		long now = level.getGameTime();
		if (from == null || !shot && !melee || !keep.guardWas || now < keep.brokenUntil) {
			return false;
		}
		return block(level, player, state, keep, friend, facing(friend, from), shot, direct, amount, now) == 1;
	}

	/** A blow or shot the spirit turned: the flash, the arms, the sound, the shot knocked away. */
	private static void turned(ServerLevel level, ServerPlayer player, @Nullable SpiritState state, @Nullable Entity shot, int flash,
		net.minecraft.sounds.SoundEvent sound) {
		player.setAttached(Spirits.FLASH, level.getGameTime() * 8L + flash);
		if (state == null) {
			ReaperStand.guarded(level, player);
		} else {
			Spirits.show(player, shot != null ? Poses.CATCH : Poses.PARRY);
		}
		Vec3 at = stepped(player) ? figureAt(player).add(0.0, 1.2, 0.0) : player.position().add(0.0, 1.2, 0.0);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.2);
		Mana.sendSeen(level, Mana.MOTE, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 0.9F, 1.3F);
		if (shot != null && shot.isAlive()) {
			// batted away, not caught
			Vec3 away = shot.getDeltaMovement().scale(-0.25).add(0.0, 0.2, 0.0);
			shot.setDeltaMovement(away);
			shot.syncVelocity = true;
			if (shot instanceof Projectile p) {
				p.setOwner(player);
			}
		}
	}

	private static void guardBreak(ServerLevel level, ServerPlayer player, Keep keep, long now) {
		keep.blows = 0;
		keep.brokenUntil = now + BROKEN_TICKS;
		keep.guardWas = false;
		player.stopUsingItem();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.8F, 0.7F);
		Vec3 at = player.position().add(0.0, 1.0, 0.0);
		Mana.sendSeen(level, Mana.MOTE, at.x, at.y, at.z, 24, 0.5, 0.6, 0.5, 0.15);
		PowersCompat.shake(player, 0.4F);
	}

	/**
	 * From the hurt that lands (PlayerBlockingMixin for players, SpiritWardMixin for the rest, after the blow was let through): a
	 * side blow the spirit guard took a share of is let through at that share ({@link #SIDE_SHARE}, Ambrose's
	 * {@link #AMBROSE_SIDE_SHARE}); and (a4) inside Ambrose's Hearthlight his wards soak more.
	 */
	public static float dealt(LivingEntity self, DamageSource source, float amount) {
		if (self.level().isClientSide()) {
			return amount;
		}
		Half half = HALF.isEmpty() ? null : HALF.remove(self.getUUID());
		if (half != null && half.tick() == self.level().getGameTime()) {
			amount *= half.share();
		}
		// (f1) Grimsby's cloak shed lets more through; (f3) the Quiet One has learned this kind of foe
		amount *= GrimsbyDuel.hurtTimes(self) * QuietLearning.hurtTimes(self, source);
		return AmbroseArts.lit(self, amount);
	}

	/** a1: whether {@code e} stands under a keeper's Ambrose guard now (his wards are on them, for a4). */
	static boolean underGuard(LivingEntity e) {
		if (e instanceof ServerPlayer p && guarding(p) && guardedFriend(p) == null) {
			SpiritState state = Spirits.state(p);
			return state != null && state.kind() == Spirits.AMBROSE;
		}
		return GUARDS.containsKey(e.getUUID());
	}

	// ---- a coated swing at a figure (b8) ----------------------------------------------------------------------------

	/**
	 * {@code player} swung at nothing and the client saw their aim cross {@code keeper}'s stepped-out figure: with Valor's
	 * coating on their fist or blade, it lands on the keeper (what it takes, they take).
	 */
	static void strikeFigure(ServerPlayer player, int keeperId) {
		if (!(player.level().getEntity(keeperId) instanceof LivingEntity keeper) || keeper == player || !com.jaymoskingdoms.Valor.armed(player)) {
			return;
		}
		AABB box = figureBox(keeper);
		if (box == null || box.distanceToSqr(player.getEyePosition()) > FIGURE_REACH * FIGURE_REACH) {
			return;
		}
		player.attack(keeper);
	}
}
