package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.BetterCombatClash;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Learning moves by seeing them and by stopping them (Andy's picks for the Within, 2026-12-14: "learn a move by seeing it
 * land and by stopping it, stopping worth more", "about six good stops"). One ledger for every move a Reason fighter can
 * learn this way, kept as points toward each move ({@link #PROGRESS}):
 * <ul>
 * <li>seeing it land on someone, near enough and in sight, or being the one it lands on: {@link #SEEN};</li>
 * <li>blocking it on a raised guard or shield ({@link IncomingBlows#blocked}): {@link #GUARDED};</li>
 * <li>stopping it outright: a parry of any kind ({@link Guard#PARRIED}), a dodge it misses
 * ({@code stamina.Dodge#onEvade}), or a stance ability ({@link #stopped}, for whoever builds one): {@link #STOPPED};</li>
 * <li>a string of your own school's weapon finished on a foe ({@link #ownSchool}): {@link #USED} toward the next move of
 * that weapon's you haven't learnt.</li>
 * </ul>
 * {@link #TO_LEARN} points learn it. Each blow counts once for each person (a stop that follows a sighting of the same
 * blow tops it up to the stop's worth). Progress counts at once and is kept through death; Reincarnate wipes it with every
 * other pack attachment ({@code Mortality.wipe}), so a new life learns again.
 * <p>
 * <b>What a move is</b> ({@link #SWING}, {@link #FORM}, {@link #BOX}): a weapon swing is its animation's id, the clip a
 * body plays for it ("swing:jaymospowers:fiery_sword_attack_1"), so the same cut seen from an NPC or a player, with any
 * weapon, is the same move. A weapon's own Better Combat attacks (the ones its default string throws) are known from the
 * start; the swings added after them for string picks (Fiery Combat's and the Hellish Quart cuts,
 * {@code compat.BetterCombatClash}) are learnt here, and go in a string only once learnt ({@link StringPicks#open}: Andy's
 * pick m3, 2026-12-16, walking back part of his 2026-12-15 ruling now that every fighter throws them; Kingdoms' fighters
 * tell each one as they start it, {@link #thrown}). A Kingdoms
 * weapon form ("form:cleave") and a boxing style ("box:bastion") learnt by watching (Kingdoms' {@code Watching}) come
 * through here too, taught by whoever registered a {@link #teacher} for them.
 * <p>
 * <b>How a blow is known.</b> The one throwing it says what it is as it starts ({@link #swung} for a player's string
 * blow, {@link #thrown} for anyone else's), and that stays theirs until a short while after its blow is due. A blow that
 * lands, is blocked, parried or dodged in that time is that move. A move nobody has to learn (a weapon's own swings)
 * is told as none.
 * <p>
 * <b>What the client hears</b> ({@link Progress}): only the person whose progress changed, only when it changes, one short
 * packet (the move's key, the points, whether it's learnt now, and where in its clip the blow falls, for the HUD's
 * silhouette). What's learnt ({@link #LEARNT}) is synced to its owner alone, for the string picks screen.
 */
public final class Learning {
	/** Points toward a move: seen landing, blocked, stopped (parry, dodge, stance ability), used (your own school's), and to learn it. */
	public static final int SEEN = 1, GUARDED = 1, STOPPED = 2, USED = 1, TO_LEARN = 6;
	/** How near (blocks) someone must be to see a move land, and how far off the line of their look (the cosine: about 70 degrees). */
	public static final double RANGE = 16.0, SIGHT = 0.35;
	/** How long (ticks) after its blow is due a thrown move is still that move. */
	static final int GRACE = 10;
	/** How often (ticks) thrown moves past their time are forgotten. */
	static final int PRUNE_EVERY = 40;
	/** The kinds of move: a swing (its animation's id follows), a Kingdoms weapon form (its id), a boxing style (its id). */
	public static final String SWING = "swing:", FORM = "form:", BOX = "box:";
	/** {@link Progress#peak} when where the blow falls in the clip isn't known. */
	public static final int NO_PEAK = -1;

	/** Points toward each move not learnt yet, by key. Saved, kept through death; not synced (the client hears {@link Progress}). */
	public static final AttachmentType<Map<String, Integer>> PROGRESS = AttachmentRegistry.create(JaymosPowers.id("moves_learning"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** The swings learnt ({@link #SWING} keys). Saved, kept through death; the owner's client sees it. */
	public static final AttachmentType<List<String>> LEARNT = AttachmentRegistry.create(JaymosPowers.id("moves_learnt"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	/**
	 * Server to the one learning: {@code points} of {@link #TO_LEARN} toward the move {@code key}, {@code learnt} now; its
	 * blow falls {@code peak} ticks into its clip ({@link #NO_PEAK}: not known).
	 */
	public record Progress(String key, int points, boolean learnt, int peak) implements CustomPacketPayload {
		public static final Type<Progress> TYPE = new Type<>(JaymosPowers.id("move_learning"));
		public static final StreamCodec<ByteBuf, Progress> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Progress::key,
			ByteBufCodecs.VAR_INT, Progress::points, ByteBufCodecs.BOOL, Progress::learnt, ByteBufCodecs.VAR_INT, Progress::peak, Progress::new);

		@Override
		public Type<Progress> type() {
			return TYPE;
		}
	}

	/**
	 * Who teaches the moves of one kind that aren't swings: {@code teach} gives the move (true when it's theirs now, or was
	 * already; false when they can't learn it yet, and the points wait full), {@code knows} whether they have it already.
	 */
	private record Teacher(BiPredicate<ServerPlayer, String> teach, BiPredicate<ServerPlayer, String> knows) {
	}

	private static final Map<String, Teacher> TEACHERS = new ConcurrentHashMap<>();

	/**
	 * Whether a weapon is of a school {@code player} has joined, for learning that school's moves by using them. Kingdoms
	 * sets it (its fighting schools, {@code forms.Schools}); without Kingdoms there are no schools.
	 */
	public static BiPredicate<Player, ItemStack> ownSchool = (player, stack) -> false;

	/**
	 * A move under way: what it is ({@code key}, null for one nobody has to learn), whether it's a string's finisher, until
	 * when it counts (game time), and what each person has had from it (points, by UUID; the thrower's own for using it).
	 */
	private record Thrown(@Nullable String key, boolean finisher, long until, Map<UUID, Integer> credited) {
	}

	private static final Map<UUID, Thrown> THROWN = new HashMap<>();
	/** Where each swing's blow falls in its clip (ticks), as its thrower last swung it: for the HUD's silhouette. */
	private static final Map<String, Integer> PEAKS = new ConcurrentHashMap<>();

	private Learning() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Progress.TYPE, Progress.CODEC);
		// a blow that lands: everyone who sees it is a sighting closer, and the thrower's finisher counts toward their school's moves
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (blocked || damageTaken <= 0.0F || !(source.getEntity() instanceof LivingEntity doer) || source.getDirectEntity() != doer) {
				return;
			}
			Thrown thrown = fresh(doer);
			if (thrown == null) {
				return;
			}
			if (thrown.key() != null && thrown.key().startsWith(SWING)) {
				seen(doer, entity, thrown.key(), thrown);
			}
			if (doer instanceof ServerPlayer player && thrown.finisher()) {
				used(player, entity, thrown);
			}
		});
		// stopping it: any parry, and a dodge it misses
		Guard.PARRIED.register((player, attacker, perfect) -> stopped(player, attacker));
		com.jaymospowers.stamina.Dodge.onEvade((player, source) -> stopped(player, source.getEntity()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PRUNE_EVERY == 0 && !THROWN.isEmpty()) {
				long now = server.overworld().getGameTime();
				THROWN.values().removeIf(thrown -> thrown.until() < now);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> THROWN.clear());
	}

	/**
	 * Registers who teaches the moves whose keys start with {@code prefix} ({@link #FORM}, {@link #BOX}): Kingdoms calls it
	 * for its weapon forms and Powers' boxing styles. Swings need no teacher.
	 */
	public static void teacher(String prefix, BiPredicate<ServerPlayer, String> teach, BiPredicate<ServerPlayer, String> knows) {
		TEACHERS.put(prefix, new Teacher(teach, knows));
	}

	// ---- what's thrown --------------------------------------------------------------------------------------------------

	/**
	 * {@code player} throws a blow of their string ({@code compat.BetterCombatClash}): {@code animation} for a swing they
	 * had to learn (null for one of the weapon's own), the string's finisher or not, its blow due in {@code impact} ticks,
	 * {@code peak} ticks into its clip.
	 */
	public static void swung(ServerPlayer player, @Nullable String animation, boolean finisher, int impact, int peak) {
		String key = animation == null ? null : SWING + animation;
		if (key != null && peak > 0) {
			PEAKS.put(key, peak);
		}
		THROWN.put(player.getUUID(), new Thrown(key, finisher, player.level().getGameTime() + Math.max(0, impact) + GRACE, new HashMap<>()));
	}

	/** {@code by} starts the move {@code key} (Kingdoms' weapon forms), its blow due in {@code ticks}. */
	public static void thrown(LivingEntity by, String key, int ticks) {
		THROWN.put(by.getUUID(), new Thrown(key, false, by.level().getGameTime() + Math.max(0, ticks) + GRACE, new HashMap<>()));
	}

	private static @Nullable Thrown fresh(@Nullable Entity by) {
		if (by == null) {
			return null;
		}
		Thrown thrown = THROWN.get(by.getUUID());
		return thrown != null && thrown.until() >= by.level().getGameTime() ? thrown : null;
	}

	// ---- seeing it, stopping it, using it ---------------------------------------------------------------------------------

	/**
	 * {@code doer}'s move {@code key} landed (on {@code on}, if one): everyone who saw it is a sighting closer. Public for
	 * Kingdoms ({@code Watching}: a form or a boxing style seen to land), which tells it as it lands.
	 */
	public static void landed(LivingEntity doer, @Nullable LivingEntity on, String key) {
		Thrown thrown = fresh(doer);
		if (thrown == null || !key.equals(thrown.key())) {
			// (told only as it lands: this blow is the move from now, so its other targets count it once)
			thrown = new Thrown(key, false, doer.level().getGameTime() + GRACE, new HashMap<>());
			THROWN.put(doer.getUUID(), thrown);
		}
		seen(doer, on, key, thrown);
	}

	private static void seen(LivingEntity doer, @Nullable LivingEntity on, String key, Thrown thrown) {
		if (!(doer.level() instanceof ServerLevel level)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player != doer && sees(player, doer, on) && !knows(player, key)) {
				give(player, key, SEEN, thrown);
			}
		}
	}

	/** Whether {@code player} saw {@code doer}'s move land: on their feet, near enough, and in sight, or the one it landed on. */
	static boolean sees(ServerPlayer player, LivingEntity doer, @Nullable LivingEntity on) {
		if (!player.isAlive() || player.isSpectator() || com.jaymospowers.core.wounds.Downed.isDowned(player)
			|| player.distanceToSqr(doer) > RANGE * RANGE) {
			return false;
		}
		if (player == on) {
			return true;
		}
		Vec3 to = doer.getEyePosition().subtract(player.getEyePosition());
		if (to.lengthSqr() < 1.0E-4) {
			return true;
		}
		return player.getViewVector(1.0F).dot(to.normalize()) >= SIGHT && player.hasLineOfSight(doer);
	}

	/** {@code attacker}'s blow met {@code defender}'s raised guard or shield and was blocked. */
	public static void guarded(LivingEntity defender, @Nullable Entity attacker) {
		SeenFighting.stopped(defender, attacker);
		com.jaymospowers.core.within.StopTiming.blocked(defender, attacker);
		credit(defender, attacker, GUARDED);
	}

	/**
	 * {@code defender} stopped {@code attacker}'s blow outright: a parry, a dodge it missed, or a stance ability (for the
	 * stance abilities on F + M1 to call as one stops a blow).
	 */
	public static void stopped(LivingEntity defender, @Nullable Entity attacker) {
		SeenFighting.stopped(defender, attacker);
		credit(defender, attacker, STOPPED);
	}

	private static void credit(LivingEntity defender, @Nullable Entity attacker, int points) {
		if (!(defender instanceof ServerPlayer player) || attacker == player) {
			return;
		}
		Thrown thrown = fresh(attacker);
		if (thrown != null && thrown.key() != null && !knows(player, thrown.key())) {
			give(player, thrown.key(), points, thrown);
		}
	}

	/**
	 * {@code player}'s finisher landed on {@code victim}: if it's a foe (one fighting them, or a player) and the weapon is
	 * of a school they joined, a use toward the first of its moves they haven't learnt.
	 */
	private static void used(ServerPlayer player, LivingEntity victim, Thrown thrown) {
		if (thrown.credited().containsKey(player.getUUID()) || !(victim instanceof Player || victim instanceof Mob mob && mob.getTarget() == player)) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty() || !ownSchool.test(player, held)) {
			return;
		}
		thrown.credited().put(player.getUUID(), USED);
		List<String> attacks = BetterCombatClash.attacks(held);
		for (int i = BetterCombatClash.own(held); i < attacks.size(); i++) {
			String key = SWING + attacks.get(i);
			if (!knows(player, key)) {
				add(player, key, USED);
				return;
			}
		}
	}

	/**
	 * (Andy's Kingdom Come pick t3, for Kingdoms' lesson ladder) a step of a lesson done: a point toward the first move of
	 * the weapon in {@code player}'s hand they haven't learnt. Nothing for an empty hand or a weapon with nothing left to learn.
	 */
	public static void lessonStep(ServerPlayer player) {
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty()) {
			return;
		}
		List<String> attacks = BetterCombatClash.attacks(held);
		for (int i = BetterCombatClash.own(held); i < attacks.size(); i++) {
			String key = SWING + attacks.get(i);
			if (!knows(player, key)) {
				add(player, key, USED);
				return;
			}
		}
	}

	/** {@code points} toward {@code key} from {@code thrown}: what this blow already gave them comes off (once a blow each). */
	private static void give(ServerPlayer player, String key, int points, Thrown thrown) {
		int had = thrown.credited().getOrDefault(player.getUUID(), 0);
		if (had >= points) {
			return;
		}
		thrown.credited().put(player.getUUID(), points);
		add(player, key, points - had);
	}

	private static void add(ServerPlayer player, String key, int points) {
		Map<String, Integer> progress = new HashMap<>(player.getAttachedOrElse(PROGRESS, Map.of()));
		int now = Math.min(TO_LEARN, progress.getOrDefault(key, 0) + points);
		boolean learnt = now >= TO_LEARN && teach(player, key);
		if (learnt) {
			progress.remove(key);
		} else {
			// (full but not to be learnt yet: it waits full, and comes with the next one once it can)
			progress.put(key, now);
		}
		player.setAttached(PROGRESS, Map.copyOf(progress));
		if (learnt && key.startsWith(SWING)) {
			// (a form or a boxing style is told by its own teacher, with its own sound)
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), com.jaymospowers.core.RetroSounds.MOVE_LEARNT, SoundSource.PLAYERS, 0.5F, 1.0F);
		}
		if (ServerPlayNetworking.canSend(player, Progress.TYPE)) {
			ServerPlayNetworking.send(player, new Progress(key, now, learnt, PEAKS.getOrDefault(key, NO_PEAK)));
		}
	}

	private static boolean teach(ServerPlayer player, String key) {
		if (key.startsWith(SWING)) {
			List<String> learnt = new ArrayList<>(player.getAttachedOrElse(LEARNT, List.of()));
			if (!learnt.contains(key)) {
				learnt.add(key);
				player.setAttached(LEARNT, List.copyOf(learnt));
			}
			return true;
		}
		Teacher teacher = teacherOf(key);
		return teacher != null && teacher.teach().test(player, key.substring(key.indexOf(':') + 1));
	}

	private static @Nullable Teacher teacherOf(String key) {
		int colon = key.indexOf(':');
		return colon < 0 ? null : TEACHERS.get(key.substring(0, colon + 1));
	}

	// ---- what's known -----------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code player} knows the move {@code key}. A swing: either side, from {@link #LEARNT}. A form or a boxing style:
	 * the server only, from its teacher (false on the client).
	 */
	public static boolean knows(Player player, String key) {
		if (key.startsWith(SWING)) {
			return player.getAttachedOrElse(LEARNT, List.of()).contains(key);
		}
		Teacher teacher = teacherOf(key);
		return teacher != null && player instanceof ServerPlayer server && teacher.knows().test(server, key.substring(key.indexOf(':') + 1));
	}

	/** Points {@code player} has toward {@code key} (server; for tests and menus). */
	public static int progress(Player player, String key) {
		return player.getAttachedOrElse(PROGRESS, Map.of()).getOrDefault(key, 0);
	}
}
