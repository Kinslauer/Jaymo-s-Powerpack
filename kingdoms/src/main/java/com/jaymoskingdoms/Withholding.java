package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.night.undead.HollowCaptains;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17): "There should be more to the interaction when they dont give you a name, right now it shows the same
 * confront or intro options". Once someone has kept their name from you ({@link Introductions#refusal}, a Confront they stood
 * on, or, with no tongue between you, a hand they left hanging), their wheel stops offering the introductions again (Andy's
 * refusal picks n1, n2) and offers what fits a no instead, each spoken in words of your own ({@code client/TalkFirst}):
 * <ul>
 * <li><b>Let it be</b> ({@link Way#LET_BE}, c1): they ease. A heart once a day, and they remember you didn't push
 * ({@link Recollections.Kind#RESPECTED}), so the next time a wary one needs a little less of you ({@link #RESPECTED_SHARE}
 * on {@link Introductions#wary}'s hearts). The talk carries on, without names.</li>
 * <li><b>What do I call you?</b> ({@link Way#CALL}, c2): a stand-in, by their trade or their manner ("The Smith", "Red"), and
 * for an outlaw "Nobody". It's what their tag and the talk box show you until you learn the real one
 * ({@link Introductions#whatTo}).</li>
 * <li><b>What would it take?</b> ({@link Way#TAKE}, c3): the real reason they're wary, and the way round it: what you did to
 * them (an apology, {@link Way#SORRY}, or the thing they want most, {@link OwnWants}); your blood (so many more hearts); a
 * spiteful neighbour's tales (take it up with the teller); your name in their town (do the town some good). Once it's done
 * they give their name, with a line that says why ({@link #earned}).</li>
 * <li><b>Here's my name anyway</b> ({@link Way#MINE}, c4): they learn yours and warm a little; the cheerful, kindhearted and
 * devout give theirs back, the rest nod.</li>
 * <li><b>Ask &lt;a friend&gt; about me</b> ({@link Way#VOUCH}, c5): when someone you know who's close to them stands near. The
 * friend looks over and speaks for you, and the name comes; a friend who doesn't like you makes it worse.</li>
 * <li><b>Make it worth your while</b> ({@link Way#COIN}, c6): a greedy one or a crook takes a coin for a name (an outlaw's may
 * be a false one); anyone else is offended.</li>
 * <li><b>Press them</b> ({@link Way#PRESS}, c7): the Confront ({@link IntroTones}); pushed a second time the same day, they've
 * had enough, as before.</li>
 * <li>An outlaw (w1) has their own: <b>I'll not tell the guards</b> ({@link Way#PROMISE}, a {@link Promises.Kind#KEEP_QUIET}
 * promise they watch; keep it and they give you a name), <b>What did you do?</b> ({@link Way#DEED}), and Press them, which
 * threatens to turn them in.</li>
 * <li>With no shared tongue (w2): gestures only, a bow and a step back ({@link Way#BOW}), or something offered (MCA's Gift).</li>
 * </ul>
 * What's between you and each of them is kept on the player ({@link #MARKS}: saved, synced to them alone, so their wheel
 * and their tags can show it).
 */
public final class Withholding {
	/** The MCA {@code main} answers the refused wheel sends ({@code PREFIX + way}). */
	public static final String PREFIX = "jaymoskingdoms_withheld_";
	/** A no holds the wheel for this long (ticks: a day). */
	public static final long DAY = 24000L;
	/** What a wary one wants of you, once you let them be (c1). */
	static final float RESPECTED_SHARE = 0.75F;
	/** Hearts won: letting them be, giving your name (once a day each). */
	static final int EASE_HEARTS = 1, MINE_HEARTS = 1;
	/** Hearts lost: a friend who won't speak for you, coin offered to one who isn't for sale, a threat. */
	static final int WORSE_HEARTS = 3, OFFENDED_HEARTS = 3, THREAT_HEARTS = 4;
	/** How near a friend has to stand to speak for you (blocks). */
	static final double VOUCH_RANGE = 12.0;
	/** A friend who'll speak for you likes you this well (MCA hearts); below {@link RefusalHints#DISLIKE_HEARTS} they speak against you. */
	static final int VOUCH_HEARTS = 10;
	/** What a name costs (emeralds' worth), and the chance an outlaw's is made up. */
	static final long COIN = 1L;
	static final float FALSE_NAME_CHANCE = 0.5F;
	/** How long a promise to keep quiet runs (days). */
	static final int QUIET_DAYS = 2;
	/** How near the law has to hurt one you promised to keep quiet about, with you by, to count against you (blocks). */
	static final double BETRAYAL_RANGE = 32.0;
	/** Ways each line is said. */
	static final int LINES = 2, SAID = 3;
	/** Marks kept at most. */
	static final int KEPT = 64;

	/** What you can do once they've kept their name. */
	public enum Way {
		LET_BE, CALL, TAKE, SORRY, MINE, VOUCH, COIN, PRESS, PROMISE, DEED, BOW;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		public String answer() {
			return PREFIX + key();
		}

		static @Nullable Way of(String answer) {
			if (!answer.startsWith(PREFIX)) {
				return null;
			}
			String key = answer.substring(PREFIX.length());
			for (Way w : values()) {
				if (w.key().equals(key)) {
					return w;
				}
			}
			return null;
		}
	}

	/** Bits of {@link Mark#flags}. */
	public static final int OUTLAW = 1, NO_TONGUE = 1 << 1, TOLD = 1 << 2, MINE = 1 << 3, PROMISED = 1 << 4, OWED = 1 << 5,
		FALSE = 1 << 6, DEED = 1 << 7, PRESSED = 1 << 8, PURSE = 1 << 9;

	/**
	 * Between a player and one who kept their name: when they last said no (game time, -1 for none), when you last let it be,
	 * the stand-in you were given ({@code "trade.smith"}, or {@code "=Name"} for a made-up name), why they're wary (as told),
	 * {@link #OUTLAW} and the rest, and the friend near who could speak for you (their id, and their name as you know it).
	 */
	public record Mark(long refused, long eased, String call, String reason, int flags, String voucher, String voucherName) {
		static final Mark NONE = new Mark(-1L, -1L, "", "", 0, "", "");
		public static final Codec<Mark> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("refused", -1L).forGetter(Mark::refused),
				Codec.LONG.optionalFieldOf("eased", -1L).forGetter(Mark::eased),
				Codec.STRING.optionalFieldOf("call", "").forGetter(Mark::call),
				Codec.STRING.optionalFieldOf("reason", "").forGetter(Mark::reason),
				Codec.INT.optionalFieldOf("flags", 0).forGetter(Mark::flags),
				Codec.STRING.optionalFieldOf("voucher", "").forGetter(Mark::voucher),
				Codec.STRING.optionalFieldOf("voucher_name", "").forGetter(Mark::voucherName))
			.apply(i, Mark::new));

		public boolean has(int flag) {
			return (flags & flag) != 0;
		}

		Mark with(int flag, boolean on) {
			return new Mark(refused, eased, call, reason, on ? flags | flag : flags & ~flag, voucher, voucherName);
		}

		Mark refusedAt(long at) {
			return new Mark(at, eased, call, reason, flags, voucher, voucherName);
		}

		Mark easedAt(long at) {
			return new Mark(refused, at, call, reason, flags, voucher, voucherName);
		}

		Mark called(String call) {
			return new Mark(refused, eased, call, reason, flags, voucher, voucherName);
		}

		Mark because(String reason) {
			return new Mark(refused, eased, call, reason, flags, voucher, voucherName);
		}

		Mark vouchedBy(String voucher, String voucherName) {
			return new Mark(refused, eased, call, reason, flags, voucher, voucherName);
		}
	}

	/** On a player: what's between them and each who kept a name from them. Saved, kept through death, synced to them alone. */
	static final AttachmentType<Map<UUID, Mark>> MARKS = AttachmentRegistry.create(JaymosKingdoms.id("withheld_names"),
		b -> b.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Mark.CODEC)).copyOnDeath()
			.syncWith(ByteBufCodecs.fromCodec(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Mark.CODEC)), AttachmentSyncPredicate.targetOnly()));

	/** The trades that give a stand-in of their own ({@code standin.jaymoskingdoms.trade.*}), by profession path. */
	static final Map<String, String> TRADES = Map.ofEntries(Map.entry("armorer", "smith"), Map.entry("weaponsmith", "smith"),
		Map.entry("toolsmith", "smith"), Map.entry("farmer", "farmer"), Map.entry("fisherman", "fisher"), Map.entry("butcher", "butcher"),
		Map.entry("cleric", "priest"), Map.entry("librarian", "scribe"), Map.entry("cartographer", "mapmaker"),
		Map.entry("fletcher", "fletcher"), Map.entry("leatherworker", "tanner"), Map.entry("mason", "mason"),
		Map.entry("shepherd", "shepherd"), Map.entry("guard", "guard"), Map.entry("archer", "archer"));
	/** Names an outlaw makes up for coin. */
	static final List<String> FALSE_NAMES = List.of("Tom", "Wil", "Bess", "Garret", "Nell", "Jory", "Hob", "Mags", "Ned", "Rook");

	/** "villager/player/what" → the day it last won hearts (letting them be, your name given). */
	private static final Map<String, Long> WARMED = new HashMap<>();

	private Withholding() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("withheld names attachment: {}", MARKS);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WARMED.clear());
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && !world.isClientSide() && player instanceof ServerPlayer sp && entity instanceof Villager v
				&& v.isAlive()) {
				approached(sp, v);
			}
			return InteractionResult.PASS;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity instanceof Villager v && Outlaws.is(v)) {
				watched(v, source.getEntity());
			}
		});
	}

	// ---- reading (both sides) ------------------------------------------------------------------------------------------------

	/** What's between {@code viewer} and {@code e} (null: nothing kept). */
	public static @Nullable Mark mark(@Nullable Player viewer, Entity e) {
		if (viewer == null) {
			return null;
		}
		Map<UUID, Mark> all = viewer.getAttached(MARKS);
		return all == null ? null : all.get(e.getUUID());
	}

	/** {@code e} kept their name from {@code viewer} today, and {@code viewer} still doesn't know it: their wheel is the refused one. */
	public static boolean refused(@Nullable Player viewer, Entity e) {
		Mark m = mark(viewer, e);
		return m != null && m.refused() >= 0L && viewer.level().getGameTime() - m.refused() < DAY && !Introductions.knows(viewer, e);
	}

	/** {@code viewer} let {@code e} be today: the talk carries on without names. */
	public static boolean eased(@Nullable Player viewer, Entity e) {
		Mark m = mark(viewer, e);
		return m != null && m.eased() >= 0L && viewer.level().getGameTime() - m.eased() < DAY && !Introductions.knows(viewer, e);
	}

	/** (c2) What {@code e} told {@code viewer} to call them, while {@code viewer} doesn't know their name (null: nothing). */
	public static @Nullable Component standIn(@Nullable Player viewer, Entity e) {
		Mark m = mark(viewer, e);
		if (m == null || m.call().isEmpty() || Introductions.knows(viewer, e)) {
			return null;
		}
		return m.call().startsWith("=") ? Component.literal(m.call().substring(1)) : Component.translatable("standin.jaymoskingdoms." + m.call());
	}

	/** (c4) {@code player} gave {@code who} their name anyway: {@code who} uses it ({@link Recollections#nameTo}). */
	static boolean gaveName(Player player, Entity who) {
		Mark m = mark(player, who);
		return m != null && m.has(MINE);
	}

	// ---- writing ---------------------------------------------------------------------------------------------------------------

	private static Mark get(ServerPlayer player, Entity e) {
		Mark m = mark(player, e);
		return m == null ? Mark.NONE : m;
	}

	private static void put(ServerPlayer player, Entity e, Mark m) {
		Map<UUID, Mark> all = new HashMap<>(player.getAttachedOrElse(MARKS, Map.of()));
		all.put(e.getUUID(), m);
		if (all.size() > KEPT) {
			// (the longest since anyone said no, with nothing else kept of them, go first)
			long now = player.level().getGameTime();
			all.entrySet().removeIf(x -> x.getValue() != m && x.getValue().call().isEmpty() && (x.getValue().flags() & (MINE | PROMISED | OWED)) == 0
				&& now - x.getValue().refused() > 3L * DAY);
			while (all.size() > KEPT) {
				UUID oldest = null;
				long at = Long.MAX_VALUE;
				for (Map.Entry<UUID, Mark> x : all.entrySet()) {
					if (!x.getKey().equals(e.getUUID()) && x.getValue().refused() < at) {
						at = x.getValue().refused();
						oldest = x.getKey();
					}
				}
				if (oldest == null) {
					break;
				}
				all.remove(oldest);
			}
		}
		player.setAttached(MARKS, Map.copyOf(all));
	}

	/**
	 * {@code villager} kept their name from {@code player} just now: their wheel turns to the refused one for the day. A new
	 * day's no forgets yesterday's push ({@link #PRESSED}).
	 */
	static void saidNo(ServerPlayer player, Villager villager) {
		if (Introductions.knows(player, villager)) {
			return;
		}
		long now = player.level().getGameTime();
		Mark m = get(player, villager);
		if (m.refused() < 0L || now - m.refused() >= DAY) {
			m = m.with(PRESSED, false);
		}
		m = m.refusedAt(now).with(OUTLAW, Outlaws.is(villager)).with(NO_TONGUE, !Languages.understands(player, villager));
		put(player, villager, fresh(player, villager, m));
	}

	/** {@code m} with what can change while you stand there: the friend near who might speak for you, and whether you carry coin. */
	private static Mark fresh(ServerPlayer player, Villager villager, Mark m) {
		Villager friend = friend(player, villager);
		m = friend == null ? m.vouchedBy("", "") : m.vouchedBy(friend.getUUID().toString(), friend.getName().getString());
		return m.with(PURSE, Money.count(player) >= Money.worth(COIN));
	}

	/** The friend of {@code villager}'s, near, whom {@code player} knows by name and is best liked by (null: none). */
	private static @Nullable Villager friend(ServerPlayer player, Villager villager) {
		if (!(villager.level() instanceof ServerLevel level)) {
			return null;
		}
		Villager best = null;
		int bestHearts = Integer.MIN_VALUE;
		for (Villager f : level.getEntitiesOfClass(Villager.class, villager.getBoundingBox().inflate(VOUCH_RANGE),
			f -> f != villager && f.isAlive() && !f.isBaby() && Introductions.knows(player, f) && close(villager, f))) {
			int hearts = McaCompat.heartsOf(f, player);
			if (hearts > bestHearts) {
				best = f;
				bestHearts = hearts;
			}
		}
		return best;
	}

	/** {@code a} and {@code b} are close: kin, or neighbours who like each other. */
	private static boolean close(Villager a, Villager b) {
		return McaCompat.kin(a, b) != McaCompat.STRANGERS || Neighbours.regard(a, b) >= Neighbours.LIKE;
	}

	// ---- a hand on them -----------------------------------------------------------------------------------------------------

	/**
	 * {@code player} went up to {@code villager} (their menu opening): a name owed for a promise kept, or earned by doing what it
	 * took, is given now; a no that no longer stands is let go (the introductions come back); and the friend near is looked
	 * for again.
	 */
	static void approached(ServerPlayer player, Villager villager) {
		Mark m = mark(player, villager);
		if (m == null || Introductions.knows(player, villager) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (m.has(OWED)) {
			give(player, villager, Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.withheld.owed." + villager.getRandom().nextInt(LINES),
				name(villager)), m.with(OWED, false));
			return;
		}
		boolean stands = m.has(OUTLAW) || stands(player, villager);
		if (m.has(TOLD) && !stands) {
			give(player, villager, earned(villager, m.reason()), m.with(TOLD, false));
			return;
		}
		if (refused(player, villager) && !stands && !m.has(NO_TONGUE)) {
			put(player, villager, m.refusedAt(-1L));
			return;
		}
		if (refused(player, villager)) {
			put(player, villager, fresh(player, villager, m));
		}
	}

	/**
	 * Whether what kept {@code villager}'s name from {@code player} still stands: a grudge, their wariness, or a wrong not yet
	 * said sorry for (a Confront over nothing they stood on).
	 */
	private static boolean stands(ServerPlayer player, Villager villager) {
		return Recollections.refuses(villager, player) || Introductions.wary(player, villager) || SharedHistory.canApologise(player, villager);
	}

	/** {@code villager} gives {@code player} their name with {@code line} (over their head: the menu is only opening). */
	private static void give(ServerPlayer player, Villager villager, Component line, Mark m) {
		put(player, villager, m.refusedAt(-1L));
		Introductions.learn(player, villager);
		villager.getLookControl().setLookAt(player);
		Speech.tell(player.level(), villager, player, line, Speech.GOLD);
	}

	/** Their line for giving their name once what it took is done ({@code reason}: why they were wary). */
	private static Component earned(Villager villager, String reason) {
		String why = switch (reason) {
			case "grudge", "blood", "tales", "repute" -> reason;
			default -> "hearts";
		};
		return Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.withheld.earned." + why + "." + villager.getRandom().nextInt(LINES),
			name(villager));
	}

	private static Component name(Villager villager) {
		return Component.literal(villager.getName().getString());
	}

	/** (MCA) {@code player} gave {@code who} {@code gift}, and it was liked: the thing they want most makes a wrong right (c3). */
	static void gifted(LivingEntity who, ServerPlayer player, ItemStack gift) {
		if (!(who instanceof Villager v) || Introductions.knows(player, v) || ZFighterFolk.is(v)) {
			return;
		}
		Mark m = mark(player, v);
		if (m == null || !m.has(TOLD) || !"grudge".equals(m.reason()) || !gift.is(OwnWants.of(v).item())) {
			return;
		}
		SharedHistory.madeRight(player, v);
		give(player, v, earned(v, "grudge"), m.with(TOLD, false));
	}

	/** (Promises) A promise to keep quiet about {@code outlaw} was kept: their name now, if you're by, or when you're next by them. */
	static void keptQuiet(ServerPlayer player, LivingEntity outlaw, boolean near) {
		if (!(outlaw instanceof Villager v) || Introductions.knows(player, v)) {
			return;
		}
		Mark m = get(player, v).with(PROMISED, false);
		if (near) {
			give(player, v, Dialects.trShared(v, "dialogue.chat.jaymoskingdoms.withheld.owed." + v.getRandom().nextInt(LINES), name(v)), m);
		} else {
			put(player, v, m.with(OWED, true));
		}
	}

	/**
	 * An outlaw was hurt ({@code by}: who did it): a promise to keep quiet about them is broken if it was the one who promised,
	 * or the law with them by ({@link Looters#guard}).
	 */
	private static void watched(Villager outlaw, @Nullable Entity by) {
		if (!(outlaw.level() instanceof ServerLevel level)) {
			return;
		}
		if (by instanceof ServerPlayer p) {
			if (Promises.keepsQuiet(p, outlaw.getUUID())) {
				Promises.betrayed(p, outlaw);
			}
			return;
		}
		if (!(by instanceof LivingEntity law) || !Looters.guard(law)) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (p.distanceTo(outlaw) <= BETRAYAL_RANGE && Promises.keepsQuiet(p, outlaw.getUUID())) {
				Promises.betrayed(p, outlaw);
			}
		}
	}

	// ---- the refused wheel's answers ----------------------------------------------------------------------------------------------

	/** Whether {@code answer} is one of the refused wheel's ({@link Way}). */
	public static boolean is(@Nullable String answer) {
		return answer != null && Way.of(answer) != null;
	}

	/**
	 * What came of a pick: their line ({@code null}: nothing more to show, the talk ended or they speak over someone's head),
	 * and whether the talk carries on as an ordinary one now (MCA's menu, its answers; {@link Way#LET_BE}).
	 */
	public record Said(@Nullable Component line, boolean carryOn) {
		static Said of(@Nullable Component line) {
			return new Said(line, false);
		}
	}

	/** {@code player} picked {@code answer} on {@code villager}'s refused wheel: what comes of it. */
	public static Said pick(ServerPlayer player, Villager villager, String answer) {
		Way way = Way.of(answer);
		if (way == null || Introductions.knows(player, villager)) {
			return Said.of(null);
		}
		// (any word said to them answers a remark of theirs that stood open)
		Mentions.answered(player, villager);
		villager.getLookControl().setLookAt(player);
		Mark m = get(player, villager);
		if (way != Way.BOW && !Languages.understands(player, villager)) {
			// (no words between you: only the bow, and something offered, are understood)
			Languages.shrug(player, villager);
			return Said.of(null);
		}
		return switch (way) {
			case LET_BE -> letBe(player, villager, m);
			case CALL -> call(player, villager, m);
			case TAKE -> take(player, villager, m);
			case SORRY -> sorry(player, villager, m);
			case MINE -> mine(player, villager, m);
			case VOUCH -> vouch(player, villager, m);
			case COIN -> coin(player, villager, m);
			case PRESS -> press(player, villager, m);
			case PROMISE -> promise(player, villager, m);
			case DEED -> deed(player, villager, m);
			case BOW -> bow(player, villager, m);
		};
	}

	/** "soft" for a gentle, timid or young one, else "hard" ({@link Replies#tone}). */
	private static String mood(ServerPlayer player, Villager villager) {
		String tone = Replies.tone(player, villager);
		return tone.equals("gentle") || tone.equals("timid") || tone.equals("child") ? "soft" : "hard";
	}

	private static Component line(Villager villager, String key, Object... args) {
		return Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.withheld." + key + "." + villager.getRandom().nextInt(LINES), args);
	}

	/** Once a day for each pair and {@code what}: true the first time today. */
	private static boolean firstToday(ServerPlayer player, Villager villager, String what) {
		long today = Deeds.today(player.level().getServer());
		Long last = WARMED.put(villager.getUUID() + "/" + player.getUUID() + "/" + what, today);
		return last == null || last != today;
	}

	/** (c1) Let it be: they ease, remember you didn't push, and the talk carries on without names. */
	private static Said letBe(ServerPlayer player, Villager villager, Mark m) {
		if (firstToday(player, villager, "eased") && !Recollections.refuses(villager, player)) {
			McaCompat.hearts(villager, player, EASE_HEARTS);
			Recollections.remember(villager, player, Recollections.Kind.RESPECTED, Component.empty());
		}
		put(player, villager, m.easedAt(player.level().getGameTime()));
		String set = m.has(OUTLAW) ? "let_be.outlaw" : "let_be." + mood(player, villager);
		return new Said(line(villager, set), !Recollections.refuses(villager, player));
	}

	/** (c2) What do I call you?: a stand-in, by trade or manner; an outlaw's "Nobody". */
	private static Said call(ServerPlayer player, Villager villager, Mark m) {
		if (!m.call().isEmpty()) {
			return Said.of(line(villager, "call.again", standIn(player, villager)));
		}
		String call;
		String set;
		if (m.has(OUTLAW)) {
			call = villager.getRandom().nextBoolean() ? "outlaw.nobody" : "outlaw.no_one";
			set = "call.outlaw";
		} else {
			String trade = villager.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
			String byTrade = TRADES.get(trade);
			if (byTrade != null) {
				call = "trade." + byTrade;
				set = "call.trade." + mood(player, villager);
			} else {
				call = "nick." + nick(villager);
				set = "call.nick." + mood(player, villager);
			}
		}
		put(player, villager, m.called(call));
		return Said.of(line(villager, set, Component.translatable("standin.jaymoskingdoms." + call)));
	}

	/** A stand-in by {@code villager}'s manner (their temperament). */
	private static String nick(Villager villager) {
		Temperaments.Temperament t = Temperaments.of(villager);
		if (t == null) {
			return "friend";
		}
		return switch (t) {
			case KINDHEARTED -> "friend";
			case CHEERFUL -> "sunny";
			case DEVOUT -> "pilgrim";
			case BRAVE -> "bold";
			case DUTIFUL -> "steady";
			case GREEDY -> "coin";
			case TIMID -> "mouse";
			case SPITEFUL -> "nettle";
			case SUSPICIOUS -> "shadow";
			case PROUD -> McaCompat.female(villager) ? "mistress" : "master";
			case HOTHEADED -> "red";
			case GLOOMY -> "grey";
		};
	}

	/** Why {@code villager} is wary of {@code player}, as {@link Introductions#wary} and {@link Recollections#refuses} weigh it. */
	static String reason(ServerPlayer player, Villager villager) {
		if (Recollections.refuses(villager, player) || Recollections.leaning(villager, player) <= Recollections.COLD
			|| !Introductions.wary(player, villager) && SharedHistory.canApologise(player, villager)) {
			return "grudge";
		}
		Faction f = Approaches.home(player.level(), villager);
		if (Introductions.heartsForBlood(player, villager) > McaCompat.heartsOf(villager, player) && !Introductions.overlooksBlood(player, villager, f)) {
			return "blood";
		}
		if (TemperamentWays.teller(player, villager, f) != null) {
			return "tales";
		}
		if (f != null && Reputation.get(player, f.id()) < Reputation.WELCOME) {
			return "repute";
		}
		return "hearts";
	}

	/** (c3) What would it take?: the real reason, and the way round it; their name at once if nothing stands between you now. */
	private static Said take(ServerPlayer player, Villager villager, Mark m) {
		if (!stands(player, villager)) {
			give(player, villager, earned(villager, m.reason()), m.with(TOLD, false));
			return Said.of(null);
		}
		String reason = reason(player, villager);
		put(player, villager, m.because(reason).with(TOLD, true));
		String mood = mood(player, villager);
		Faction f = Approaches.home(player.level(), villager);
		return switch (reason) {
			case "grudge" -> Said.of(line(villager, "take.grudge." + mood, new ItemStack(OwnWants.of(villager).item()).getHoverName()));
			case "blood" -> {
				int more = Math.max(1, Introductions.heartsForBlood(player, villager) - McaCompat.heartsOf(villager, player));
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.withheld.hearts", more).withStyle(ChatFormatting.GRAY), true);
				yield Said.of(line(villager, "take.blood." + mood));
			}
			case "tales" -> {
				UUID teller = TemperamentWays.teller(player, villager, f);
				Entity who = teller == null ? null : player.level().getEntity(teller);
				Component named = who != null ? Introductions.called(player, who) : Component.translatable("dialogue.chat.jaymoskingdoms.withheld.someone");
				yield Said.of(line(villager, "take.tales." + mood, named));
			}
			case "repute" -> Said.of(line(villager, "take.repute." + mood, f == null ? Component.translatable("refusal.jaymoskingdoms.here")
				: Component.literal(f.name())));
			default -> Said.of(line(villager, "take.hearts." + mood));
		};
	}

	/** (c3) I'm sorry: an apology for the wrong they hold; taken, and their name with it. */
	private static Said sorry(ServerPlayer player, Villager villager, Mark m) {
		int before = Recollections.leaning(villager, player);
		Component said = SharedHistory.apologise(player, villager);
		if (Recollections.leaning(villager, player) > before) {
			// (taken: the wrong's let go, and with it what kept the name)
			put(player, villager, m.with(TOLD, false).refusedAt(-1L));
			Introductions.learn(player, villager);
			return Said.of(Component.empty().append(said).append(" ").append(earned(villager, "grudge")));
		}
		return Said.of(said);
	}

	/** (c4) Here's my name anyway: they learn it and warm a little; the open-hearted give theirs back. */
	private static Said mine(ServerPlayer player, Villager villager, Mark m) {
		put(player, villager, m.with(MINE, true));
		Component yours = Recollections.knownAs(player, villager);
		if (firstToday(player, villager, "mine") && !Recollections.refuses(villager, player)) {
			McaCompat.hearts(villager, player, MINE_HEARTS);
		}
		if (m.has(OUTLAW)) {
			return Said.of(line(villager, "mine.outlaw", yours));
		}
		Temperaments.Temperament t = Temperaments.of(villager);
		if (t == Temperaments.Temperament.CHEERFUL || t == Temperaments.Temperament.KINDHEARTED || t == Temperaments.Temperament.DEVOUT) {
			put(player, villager, m.with(MINE, true).refusedAt(-1L));
			Introductions.learn(player, villager);
			return Said.of(line(villager, "mine.back." + t.key(), yours, name(villager)));
		}
		return Said.of(line(villager, "mine.nod." + mood(player, villager), yours));
	}

	/** (c5) Ask a friend about me: the friend speaks for you, or shrugs, or against you. */
	private static Said vouch(ServerPlayer player, Villager villager, Mark m) {
		Villager friend = friend(player, villager);
		if (friend == null) {
			put(player, villager, fresh(player, villager, m));
			return Said.of(line(villager, "vouch.none"));
		}
		ServerLevel level = player.level();
		villager.getLookControl().setLookAt(friend);
		friend.getLookControl().setLookAt(villager);
		Component friendName = name(friend);
		Component you = Recollections.nameTo(player, friend);
		int hearts = McaCompat.heartsOf(friend, player);
		if (hearts < RefusalHints.DISLIKE_HEARTS || Recollections.leaning(friend, player) <= Recollections.COLD || Recollections.refuses(friend, player)) {
			Speech.say(level, friend, line(friend, "vouch.friend.no", you), Speech.WHITE, VOUCH_RANGE);
			McaCompat.hearts(villager, player, -WORSE_HEARTS);
			return Said.of(line(villager, "vouch.worse", friendName));
		}
		if (hearts < VOUCH_HEARTS) {
			Speech.say(level, friend, line(friend, "vouch.friend.shrug", you), Speech.WHITE, VOUCH_RANGE);
			return Said.of(line(villager, "vouch.shrug", friendName));
		}
		Speech.say(level, friend, line(friend, "vouch.friend.yes", you), Speech.WHITE, VOUCH_RANGE);
		put(player, villager, m.refusedAt(-1L).with(TOLD, false));
		Introductions.learn(player, villager);
		return Said.of(line(villager, "vouch.given." + mood(player, villager), friendName, name(villager)));
	}

	/** (c6) Make it worth your while: a greedy one or a crook sells a name (an outlaw's may be false); anyone else is offended. */
	private static Said coin(ServerPlayer player, Villager villager, Mark m) {
		boolean sells = Temperaments.is(villager, Temperaments.Temperament.GREEDY) || Outlaws.is(villager) || Crooks.isCriminal(villager);
		if (!sells) {
			McaCompat.hearts(villager, player, -OFFENDED_HEARTS);
			Recollections.remember(villager, player, Recollections.Kind.RUDE, Component.empty());
			// (Andy's picks c1, c2, 2026-12-17) offended: the talk's over, they walk off with their back to you, and the next
			// thing they say to you is about the coin, not their name
			AfterTalks.offended(player, villager, AfterTalks.Subject.BRIBE, line(villager, "coin.offended." + mood(player, villager)));
			return Said.of(null);
		}
		if (!Money.charge(player, Money.worth(COIN))) {
			put(player, villager, m.with(PURSE, false));
			return Said.of(line(villager, "coin.broke"));
		}
		villager.level().playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.NEUTRAL, 0.6F, 1.4F);
		String set = Temperaments.is(villager, Temperaments.Temperament.GREEDY) && !m.has(OUTLAW) ? "coin.greedy" : "coin.crook";
		if (m.has(OUTLAW) && villager.getRandom().nextFloat() < FALSE_NAME_CHANCE) {
			// (a name for coin from one the law wants: maybe not theirs at all, and said just the same)
			String made = FALSE_NAMES.get(villager.getRandom().nextInt(FALSE_NAMES.size()));
			put(player, villager, m.called("=" + made).with(FALSE, true).with(PURSE, Money.count(player) >= Money.worth(COIN)));
			return Said.of(line(villager, set, Component.literal(made)));
		}
		put(player, villager, m.refusedAt(-1L).with(PURSE, Money.count(player) >= Money.worth(COIN)));
		Introductions.learn(player, villager);
		return Said.of(line(villager, set, name(villager)));
	}

	/** (c7) Press them: the Confront; a second push the same day and they've had enough. An outlaw is threatened with the law. */
	private static Said press(ServerPlayer player, Villager villager, Mark m) {
		if (m.has(PRESSED)) {
			return Said.of(Introductions.pushedAgain(player, villager));
		}
		put(player, villager, m.with(PRESSED, true));
		if (!m.has(OUTLAW)) {
			// (Andy's pick c4, 2026-12-17: every spoke's answer about the same thing) pressed for their name, they answer about
			// their name: given up under it, or held on to. (It was the stranger's Confront, "I haven't said a word to you",
			// answering "Come on. It's only a name.")
			Recollections.remember(villager, player, Recollections.Kind.RUDE, Component.empty());
			String mood = mood(player, villager);
			if (IntroTones.yields(player, villager)) {
				put(player, villager, get(player, villager).refusedAt(-1L));
				Introductions.learn(player, villager);
				return Said.of(line(villager, "press.yield." + mood, name(villager)));
			}
			return Said.of(line(villager, "press.hold." + mood));
		}
		McaCompat.hearts(villager, player, -THREAT_HEARTS);
		Recollections.remember(villager, player, Recollections.Kind.THREATENED, Component.empty());
		if (Promises.keepsQuiet(player, villager.getUUID())) {
			// (a threat to turn them in is the promise broken)
			Promises.betrayed(player, villager);
		}
		if (IntroTones.yields(player, villager)) {
			put(player, villager, get(player, villager).refusedAt(-1L));
			Introductions.learn(player, villager);
			return Said.of(line(villager, "press.outlaw.yield", name(villager)));
		}
		ServerLevel level = player.level();
		McaCompat.endTalk(player, villager);
		level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 0.8F);
		// (the talk has closed: their answer goes over their head)
		Speech.sayTo(level, villager, player, line(villager, "press.outlaw.dare"), Speech.RED);
		return Said.of(null);
	}

	/** (w1) I'll not tell the guards: a promise they watch; kept, they give you a name. */
	private static Said promise(ServerPlayer player, Villager villager, Mark m) {
		if (Promises.keepsQuiet(player, villager.getUUID())) {
			return Said.of(line(villager, "promise.again"));
		}
		net.minecraft.server.MinecraftServer server = player.level().getServer();
		if (server == null || !Promises.make(player, villager, Promises.Kind.KEEP_QUIET,
			new Promises.Terms("", 0, null, Promises.dueIn(server, QUIET_DAYS), villager.blockPosition()))) {
			return Said.of(line(villager, "promise.full"));
		}
		put(player, villager, m.with(PROMISED, true));
		return Said.of(line(villager, "promise.made"));
	}

	/** (w1) What did you do?: what the law wants them for, by what they are. */
	private static Said deed(ServerPlayer player, Villager villager, Mark m) {
		if (m.has(DEED)) {
			return Said.of(line(villager, "deed.again"));
		}
		put(player, villager, m.with(DEED, true));
		return Said.of(line(villager, "deed." + outlawKind(villager)));
	}

	/** What kind of outlaw {@code e} is, for {@link #deed}. */
	static String outlawKind(Entity e) {
		if (e instanceof Worker w) {
			if (w.role() == Looters.LOOTER) {
				return "looter";
			}
			if (w.role() == Assassins.ASSASSIN) {
				return "assassin";
			}
			if (w.role() == HollowCaptains.ROLE) {
				return "risen";
			}
		}
		return Barbarians.isCampVillager(e) ? "camp" : "bandit";
	}

	/** (w2) The bow and a step back: no words, a nod back, and they ease as for Let it be; the talk ends. */
	private static Said bow(ServerPlayer player, Villager villager, Mark m) {
		if (firstToday(player, villager, "eased") && !Recollections.refuses(villager, player)) {
			McaCompat.hearts(villager, player, EASE_HEARTS);
			Recollections.remember(villager, player, Recollections.Kind.RESPECTED, Component.empty());
		}
		put(player, villager, m.easedAt(player.level().getGameTime()));
		McaCompat.endTalk(player, villager);
		Handshakes.bowParting(player, villager);
		Speech.sayPlainly(player.level(), villager, player, Component.translatable("dialogue.chat.jaymoskingdoms.withheld.bowed." + villager.getRandom().nextInt(LINES)),
			Speech.WHITE);
		return Said.of(null);
	}
}
