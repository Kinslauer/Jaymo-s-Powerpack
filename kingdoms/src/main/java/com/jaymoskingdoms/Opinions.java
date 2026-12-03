package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Two more opinions of you (Andy's pick E3, 2026-12-03, after Fable II's three scales: love to hate, funny to frightening,
 * attractive to ugly). MCA's hearts stay the love; beside them every villager and guard ({@link Recollections#rememberer})
 * holds, for each player (as they know them: a masked stranger is someone else, {@link Recollections#key}), how
 * <b>frightening</b> (up to {@link #MOST}) or <b>funny</b> (down to -{@link #MOST}) they find you, and how
 * <b>attractive</b> or <b>ugly</b>. Never shown: you read it from how they act.
 * <ul>
 * <li>Frightening: threats ({@link Recollections.Kind#THREATENED}), being seen to kill ({@link #seenKill}: people most,
 * monsters a little), a kinsman killed, being struck; and the blood on you that shows ({@link KarmaMarks}). Scary
 * expressions and clothes come with the social wave (picks E1, E2, E4).</li>
 * <li>Funny: a joke that lands (MCA's joke, the hail wheel's joke and tease, {@link #laughed}). Funny expressions and comic
 * clothes come with the social wave.</li>
 * <li>Attractive or ugly: how pure your life keeps your face ({@link Purity}); your looks (pick E4) come with the social wave.</li>
 * </ul>
 * All of it drifts back toward nothing, a point every {@link #DRIFT_DAYS} days. What it changes:
 * <ul>
 * <li>Frightening ({@link #FRIGHT_AT}): children hide from you and grown folk step out of your way ({@link KarmaMarks}),
 * guards are wary (a step more tension on the hail wheel, {@link #wary}), and a trader's price comes down for you
 * ({@link #prices}, a haggle that goes your way).</li>
 * <li>Funny: children trail after you ({@link KarmaMarks}), and a tavern's drinkers stand you a round ({@link #rounds}).</li>
 * <li>Attractive: courting goes faster (more hearts from a flirt, a kiss or a hug, {@link #courting}) and shopkeepers are
 * kinder ({@link #prices}); ugly, courting goes slower.</li>
 * </ul>
 */
public final class Opinions {
	// ---- tuning ----------------------------------------------------------------------------------------------------
	/** The ends of each scale. */
	public static final int MOST = 100;
	/** Days for each to drift one point back toward nothing. */
	static final int DRIFT_DAYS = 1;
	/** Each stage of blood that shows on you adds this much fright; each stage of a coarse face takes this much allure. */
	static final int BLOOD_FRIGHT = 15, COARSE_UGLY = 15;
	/** Fright for a killing seen: a person, a monster. Anyone of a settlement within {@link #SEEN_RANGE} who could see it. */
	static final int KILL_SEEN = 10, MONSTER_SEEN = 2;
	static final double SEEN_RANGE = 24.0;
	/** Fright for a threat, a kinsman killed, a blow, a life cut short before them; funny for a joke that lands. */
	static final int THREAT = 10, KIN_KILLED = 20, STRUCK = 3, CUT_DOWN = 12, JOKE = 3;
	/** Where it starts to show in what they do (either way). */
	public static final int FRIGHT_AT = 40, FUNNY_AT = -40, ATTRACTIVE_AT = 40, UGLY_AT = -40;
	/** Prices: at most this share off for fright, and for allure (each scaled by how far past its mark). */
	static final float FRIGHT_OFF = 0.1F, ALLURE_OFF = 0.1F;
	/** Courting: hearts more (or fewer) per this many gained, at least one. */
	static final int COURT_PER = 3;
	/** A drinker stands a funny player a round: this near, once a day each, this many of Kitchen's drunk points. */
	static final double ROUND_RANGE = 6.0;
	static final int ROUND_POINTS = 2, ROUND_EVERY = 100;
	/** People a villager keeps opinions of. */
	static final int KEPT = 16;

	/** One person's view of one player: fright (frightening +, funny -), allure (attractive +, ugly -), and the day drift was last settled. */
	record View(int fright, int allure, long settled) {
		static final View NONE = new View(0, 0, 0L);
		static final Codec<View> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("fright", 0).forGetter(View::fright),
			Codec.INT.optionalFieldOf("allure", 0).forGetter(View::allure),
			Codec.LONG.optionalFieldOf("settled", 0L).forGetter(View::settled)).apply(i, View::new));
	}

	/** On a villager or folk: the id they know a player by → their view. Saved. */
	static final AttachmentType<Map<String, View>> OPINIONS = AttachmentRegistry.create(JaymosKingdoms.id("opinions"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, View.CODEC)));

	/** Drinker → the day they last stood someone a round. Not kept. */
	private static final Map<UUID, Long> ROUNDS = new HashMap<>();

	private Opinions() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("opinions attachment: {}", OPINIONS);
		ServerLivingEntityEvents.AFTER_DEATH.register(Opinions::seenKill);
		ServerTickEvents.END_SERVER_TICK.register(Opinions::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ROUNDS.clear());
	}

	// ---- reading -----------------------------------------------------------------------------------------------------

	private static long today(LivingEntity who) {
		return Deeds.today(who.level().getServer());
	}

	private static View view(LivingEntity who, UUID id) {
		View v = who.getAttachedOrElse(OPINIONS, Map.<String, View>of()).get(id.toString());
		return v == null ? View.NONE : drifted(v, today(who));
	}

	private static View drifted(View v, long today) {
		int steps = (int)Math.min(Math.max(0L, (today - v.settled) / DRIFT_DAYS), 400L);
		return new View(toward(v.fright, steps), toward(v.allure, steps), v.settled + (long)steps * DRIFT_DAYS);
	}

	private static int toward(int value, int steps) {
		return value > 0 ? Math.max(0, value - steps) : Math.min(0, value + steps);
	}

	private static int clamp(int v) {
		return Math.clamp(v, -MOST, MOST);
	}

	/** How frightening (+) or funny (-) {@code who} finds {@code p}: what they've seen, and the blood on them that shows. */
	public static int fright(LivingEntity who, ServerPlayer p) {
		return clamp(view(who, Recollections.key(p, who)).fright + KarmaMarks.seenBlood(p) * BLOOD_FRIGHT);
	}

	/** How attractive (+) or ugly (-) {@code who} finds {@code p}: what they've seen, and how coarse their life has made their face. */
	public static int allure(LivingEntity who, ServerPlayer p) {
		return clamp(view(who, Recollections.key(p, who)).allure - KarmaMarks.seenCoarse(p) * COARSE_UGLY);
	}

	/** {@code who} finds {@code p} frightening. */
	static boolean frightened(LivingEntity who, ServerPlayer p) {
		return Recollections.rememberer(who) && fright(who, p) >= FRIGHT_AT;
	}

	/** {@code who} finds {@code p} funny. */
	static boolean amused(LivingEntity who, ServerPlayer p) {
		return Recollections.rememberer(who) && fright(who, p) <= FUNNY_AT;
	}

	/** (Hails) A guard who finds {@code p} frightening is wary of them: a step more tension. */
	static float wary(LivingEntity who, ServerPlayer p) {
		return Downed.isGuard(who) && frightened(who, p) ? 1.0F : 0.0F;
	}

	// ---- moving ------------------------------------------------------------------------------------------------------

	/** {@code who}'s view of {@code p} moves by these. */
	static void move(LivingEntity who, ServerPlayer p, int fright, int allure) {
		if (Recollections.rememberer(who)) {
			move(who, Recollections.key(p, who), fright, allure);
		}
	}

	private static void move(LivingEntity who, UUID id, int fright, int allure) {
		if (fright == 0 && allure == 0) {
			return;
		}
		long today = today(who);
		Map<String, View> all = new HashMap<>(who.getAttachedOrElse(OPINIONS, Map.<String, View>of()));
		View was = view(who, id);
		all.put(id.toString(), new View(clamp(was.fright + fright), clamp(was.allure + allure), was.settled == 0L ? today : was.settled));
		while (all.size() > KEPT) {
			// (the mildest view goes first)
			all.entrySet().stream().min((a, b) -> Integer.compare(Math.abs(a.getValue().fright) + Math.abs(a.getValue().allure),
				Math.abs(b.getValue().fright) + Math.abs(b.getValue().allure))).ifPresent(e -> all.remove(e.getKey()));
		}
		who.setAttached(OPINIONS, Map.copyOf(all));
	}

	/** (Recollections) {@code who} just remembered {@code kind} of the player known as {@code id} (hearsay: by half). */
	static void deed(LivingEntity who, UUID id, Recollections.Kind kind, boolean hearsay) {
		int fright = switch (kind) {
			case THREATENED -> THREAT;
			case KILLED_KIN -> KIN_KILLED;
			case STRUCK -> STRUCK;
			case CUT_DOWN -> CUT_DOWN;
			default -> 0;
		};
		move(who, id, hearsay ? fright / 2 : fright, 0);
	}

	/** {@code p}'s joke (or tease) landed with {@code who}: they find them a little funnier. */
	static void laughed(LivingEntity who, ServerPlayer p) {
		move(who, p, -JOKE, 0);
	}

	/** Someone was killed: everyone of a settlement near who could see it finds the killer more frightening. */
	private static void seenKill(LivingEntity victim, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer killer) || killer == victim || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		boolean person = victim instanceof Player || Temperaments.humanoid(victim);
		int fright = person ? KILL_SEEN : victim instanceof Enemy ? MONSTER_SEEN : 0;
		if (fright == 0) {
			return;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, killer.getBoundingBox().inflate(SEEN_RANGE),
			e -> e != victim && e.isAlive() && !e.isSleeping() && Recollections.rememberer(e) && e.hasLineOfSight(killer))) {
			move(e, killer, fright, 0);
		}
	}

	// ---- what it changes -----------------------------------------------------------------------------------------------

	/** (VillagerPriceMixin) A frightened trader haggles your way, and one who finds you attractive is kinder: up to a tenth off each. */
	public static void prices(Villager villager, Player player) {
		if (!(villager.level() instanceof ServerLevel) || !(player instanceof ServerPlayer p)) {
			return;
		}
		float off = 0.0F;
		int fright = fright(villager, p), allure = allure(villager, p);
		if (fright >= FRIGHT_AT) {
			off += FRIGHT_OFF * (fright - FRIGHT_AT + 1) / (MOST - FRIGHT_AT + 1);
		}
		if (allure >= ATTRACTIVE_AT) {
			off += ALLURE_OFF * (allure - ATTRACTIVE_AT + 1) / (MOST - ATTRACTIVE_AT + 1);
		}
		if (off <= 0.0F) {
			return;
		}
		for (MerchantOffer offer : villager.getOffers()) {
			int cost = offer.getBaseCostA().getCount();
			int by = Math.round(cost * off);
			if (by > 0 && cost > 1) {
				offer.addToSpecialPriceDiff(-Math.min(by, cost - 1));
			}
		}
	}

	/**
	 * (McaDialogueMixin) {@code p}'s {@code act} with {@code who} gained them {@code gained} hearts: a flirt, a kiss or a hug
	 * lands better with one who finds them attractive and worse with one who finds them ugly. The hearts more (or, as a
	 * negative, fewer; never more than were gained).
	 */
	public static int courting(LivingEntity who, ServerPlayer p, String act, int gained) {
		if (gained <= 0 || !act.equals("flirt") && !act.equals("kiss") && !act.equals("hug")) {
			return 0;
		}
		int allure = allure(who, p);
		int by = Math.max(1, gained / COURT_PER);
		return allure >= ATTRACTIVE_AT ? by : allure <= UGLY_AT ? -Math.min(by, gained) : 0;
	}

	/** A tavern's drinkers who find a player funny stand them a round, once a day each. */
	private static void tick(MinecraftServer server) {
		long tick = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((tick + player.getId()) % ROUND_EVERY == 0L && player.isAlive() && !player.isSpectator()) {
				rounds(player.level(), player);
			}
		}
	}

	private static void rounds(ServerLevel level, ServerPlayer player) {
		if (!Remedies.tavernAt(level, player.position())) {
			return;
		}
		long today = today(player);
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(ROUND_RANGE),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && Remedies.inTavern(level, v) && v.hasLineOfSight(player))) {
			if (Long.valueOf(today).equals(ROUNDS.get(v.getUUID())) || !amused(v, player)) {
				continue;
			}
			ROUNDS.put(v.getUUID(), today);
			Speech.tell(level, v, player, Component.translatable("talk.jaymoskingdoms.opinions.round." + level.getRandom().nextInt(4)), Speech.WHITE);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.8F, 0.9F);
			KitchenCompat.getDrunk(player, ROUND_POINTS);
			return;
		}
	}
}
