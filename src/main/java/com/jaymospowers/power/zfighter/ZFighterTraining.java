package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Rested;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Training, our own take on a ki-fighter's growth: <b>Training Points</b> (TP) come from fighting (every hit, every
 * kill, more for bigger foes), from time spent with the power, from the road (walking) and from shadowboxing (the
 * Meditate key; under heavy gravity, many times over). They buy:
 * <ul>
 * <li>five <b>stats</b> ({@link #STRENGTH} fists, {@link #TOUGHNESS} less damage taken, {@link #VITALITY} health,
 * {@link #KI_POWER} ki techniques, {@link #ENERGY} more ki), each up to {@link #STAT_CAP}; every level bought makes the
 * next one dearer; each also trains itself through its own kind of training ({@link ZFighterGrowth});</li>
 * <li>the <b>forms</b> past Super: Super 2 and Super 3, each needing TP, a quarter of the form below mastered, and
 * hardship lived through;</li>
 * <li>the tiers of <b>Limit Break</b>, the form that stacks on top of the others and burns your health.</li>
 * </ul>
 * All of it waits for the night's sleep ({@link Rested}).
 * <b>Mastery</b> is per form (0-100%), earned only while in it: every blow landed (four times as much for a heavy one)
 * and time spent in it. A quarter opens the next form; half lets you go into it for free; and it lifts the form's
 * power while easing its drain. Saved, kept through death, synced to the owner (the training screen, the HUD).
 */
public final class ZFighterTraining {
	public static final int STRENGTH = 0;
	public static final int TOUGHNESS = 1;
	public static final int VITALITY = 2;
	public static final int KI_POWER = 3;
	public static final int ENERGY = 4;
	/** (0.19.x) Blows that strike hard: rushes, grab slams and the hold combo's finisher. Strength stays for plain blows. */
	public static final int STRIKE = 5;
	public static final int STATS = 6;
	public static final int STAT_CAP = 50;
	public static final String[] STAT_KEYS = {"strength", "toughness", "vitality", "ki_power", "energy", "strike"};
	/**
	 * A stat level costs this, plus {@link #STAT_COST_STEP} for every level already bought (any stat; levels his own
	 * training raised, {@link ZFighterGrowth}, don't count).
	 */
	public static final int STAT_BASE_COST = 30;
	public static final int STAT_COST_STEP = 15;
	/**
	 * What one level gives: fist damage, share of damage taken away, max health, ki technique power, max ki. At 50: +3.35
	 * fists, -10% damage taken, +6.7 health, +25% ki techniques, +50 ki (a third of what they were before the training slowdown).
	 */
	public static final double STRENGTH_PER_LEVEL = 0.067;
	public static final float TOUGHNESS_PER_LEVEL = 0.002F;
	public static final double VITALITY_PER_LEVEL = 0.134;
	public static final float KI_POWER_PER_LEVEL = 0.005F;
	public static final int ENERGY_PER_LEVEL = 1;
	/** What the Strike stat adds per level to rushes, grab slams and hold-combo finishers (in place of Strength). */
	public static final double STRIKE_PER_LEVEL = 0.067;

	/** Forms: 1 Super (the breakthrough), 2 Super 2, 3 Super 3. Index 0 is base. */
	public static final int FORMS = 3;
	/** TP and hardship to buy Super 2 and Super 3 (index by form); each also needs {@link #NEXT_FORM_MASTERY} of the one below. */
	// (0.13.29) Andy: "super 2 and 3 dont seem to be possible to acquire": brought down with the slower TP of 0.13.19
	// (0.13.33) Andy: Super 2 at 5000, Super 3 at 15000
	public static final int[] FORM_TP = {0, 0, 5000, 15000};
	public static final int[] FORM_HARDSHIP = {0, 0, 80, 150};
	/** Mastery, in hundredths of a percent (10000 = 100%). */
	public static final int MASTERY_MAX = 10000;
	public static final int NEXT_FORM_MASTERY = 2500;
	public static final int FREE_ENTRY_MASTERY = 5000;
	/** Mastery per blow landed in a form (0.12%); a heavy blow (a fifth of the target's health or more) counts four times. */
	public static final int MASTERY_PER_HIT = 12;
	/** Mastery for every {@link #TP_PASSIVE_TICKS} ticks (20 s) spent in a form (0.02%). */
	public static final int MASTERY_PER_TIME = 2;

	// ---- techniques: G (quick) and V (charged) each hold one; the Spirit Bomb is C in Super 3 ----
	public static final int KI_BLAST = 0;
	public static final int KI_DISC = 1;
	public static final int HOMING_VOLLEY = 2;
	public static final int SOLAR_FLASH = 3;
	public static final int KI_BARRIER = 4;
	public static final int KI_WAVE = 5;
	public static final int KI_BOMB = 6;
	public static final int SPIRIT_BOMB = 7;
	/** (0.17.45) The rush attacks and the ki weapon, all on G ({@link ZFighterRush}, {@link ZFighterKiWeapon}). */
	public static final int DRAGON_RUSH = 8;
	public static final int PACK_FANG = 9;
	public static final int HAMMERLOCK = 10;
	public static final int SKYWARD_CHASE = 11;
	public static final int KI_WEAPON = 12;
	/** (0.17.45) Instant Teleport: a late technique on B in place of Flash Step ({@link ZFighterTeleport}). */
	public static final int TELEPORT = 13;
	/** (0.17.46) The round-2 patch-2 techniques ({@link ZFighterArts}): the drill beam, triangle cannon and nova sphere go on V, the rest on G. */
	public static final int DRILL_BEAM = 14;
	public static final int RING_OF_ORBS = 15;
	public static final int TRIANGLE_CANNON = 16;
	public static final int RISING_DOME = 17;
	public static final int KI_RAIN = 18;
	public static final int NOVA_SPHERE = 19;
	public static final int RAGE_SCREAM = 20;
	public static final int AFTERIMAGE = 21;
	/** (0.17.56) Sonic Sway, a quick technique on G ({@link ZFighterSonicSway}). */
	public static final int SONIC_SWAY = 22;
	/** (0.18.94) Self-destruct, charged on V; only android, Bio-built and Rubber-folk bodies ({@link ZFighterSelfDestruct}). */
		public static final int SELF_DESTRUCT = 23;
		/** Eye Beams (sneak+V hold), Aerial Charge (G, in flight), Thunderclap (G) and Great Breath (sneak+V hold). */
		public static final int EYE_BEAMS = 24, AERIAL_CHARGE = 25, THUNDERCLAP = 26, GREAT_BREATH = 27;
		/** (0.19.XX) Ki Shell: passive ki damage reduction when not guarding ({@link ZFighterKiShell}). */
		public static final int KI_SHELL = 28;
		/** (0.19.XX) Twin Discs: two discs at once ({@link ZFighterTwinDiscs}). */
		public static final int TWIN_DISCS = 29;
		/** (0.19.XX) Ring Beam: spinning ring that cuts along a line ({@link ZFighterRingBeam}). */
		public static final int RING_BEAM = 30;
		/** (0.19.XX) Sword Technique: blade flurry ending in ki burst ({@link ZFighterSwordTechnique}). */
		public static final int SWORD_TECHNIQUE = 31;
		/** (0.19.XX) Purging Beam: anti-corruption/dark damage, breaks possession ({@link ZFighterPurgingBeam}). */
		public static final int PURGING_BEAM = 32;
		/** (0.19.XX) Sticky Bind: rubber wad that sticks a foe ({@link ZFighterStickyBind}). */
		public static final int STICKY_BIND = 33;
		/** (0.19.XX) Rift Fist: punch into a rift to hit from behind ({@link ZFighterRiftMoves}). */
		public static final int RIFT_FIST = 34;
		/** (0.19.XX) Rift Step: step through a rift over a short gap ({@link ZFighterRiftMoves}). */
		public static final int RIFT_STEP = 35;
		/** (0.19.XX) Ki-Drinking Barrier: android's G; absorbs ki blasts to fill ki ({@link ZFighterKiDrinkingBarrier}). */
		public static final int KI_DRINKING_BARRIER = 36;
		public static final int TECHNIQUES = 37;
	public static final String[] TECHNIQUE_KEYS = {"ki_blast", "ki_disc", "homing_volley", "solar_flash", "ki_barrier", "ki_wave", "ki_bomb",
			"spirit_bomb", "dragon_rush", "pack_fang", "hammerlock_pummel", "skyward_chase", "ki_weapon", "instant_teleport",
			"drill_beam", "ring_of_orbs", "triangle_cannon", "rising_dome", "ki_rain", "nova_sphere", "rage_scream", "afterimage", "sonic_sway", "self_destruct",
			"eye_beams", "aerial_charge", "thunderclap", "great_breath", "ki_shell", "twin_discs", "ring_beam", "sword_technique", "purging_beam", "sticky_bind", "rift_fist", "rift_step", "ki_drinking_barrier"};
	/** Known from the start: Ki Blast and Ki Wave. */
	public static final int STARTER_TECHNIQUES = 1 << KI_BLAST | 1 << KI_WAVE;
	/** TP to learn each (index by technique). */
		public static final int[] TECHNIQUE_TP = {0, 800, 1200, 600, 1500, 0, 2000, 20000, 2500, 1800, 2000, 3000, 2200, 10000,
			2400, 2200, 2600, 2000, 1800, 3500, 1500, 1600, 1400, 3000, 2600, 2200, 1800, 2400,
			2200, 2800, 3000, 2500, 3200, 2000, 2600, 2800, 2400};
	/** The Spirit Bomb also needs Super 3 a quarter mastered. */
	public static final int SPIRIT_BOMB_MASTERY = 2500;

	/** Limit Break's tiers: TP each (index by tier, 1-6; 4-6 hold only in base or Super). */
	public static final int[] LIMIT_TP = {0, 1000, 3000, 8000, 15000, 25000, 40000};

	// ---- earning TP (a quarter of what it was before the training slowdown) ----
	public static final float TP_PER_HIT = 0.5F;
	/** A kill: this, plus {@link #TP_KILL_HEALTH} of the victim's max health. */
	public static final float TP_PER_KILL = 0.5F;
	public static final float TP_KILL_HEALTH = 0.0625F;
	/** 1 TP every this many ticks with the power, and every this many blocks walked. */
	public static final int TP_PASSIVE_TICKS = 400;
	public static final double TP_TRAVEL_BLOCKS = 80.0;
	/**
	 * Shadowboxing (his meditation, the Meditate key; see {@link com.jaymospowers.core.Meditate}): once settled, every
	 * second this much TP, this much ki, form mastery while in a form, and a little hunger. Under heavy gravity (an
	 * Immense Field, Gravity's weight) it's how he trains: the TP and mastery count {@link #SHADOWBOX_HEAVY} times over
	 * (on top of heavy gravity's own {@link #HEAVY_GRAVITY_RATE}).
	 */
	public static final float SHADOWBOX_TP = 0.25F;
	public static final float SHADOWBOX_KI = 2.0F;
	public static final int SHADOWBOX_MASTERY = 2;
	public static final float SHADOWBOX_HEAVY = 3.0F;
	public static final float SHADOWBOX_EXHAUSTION = 0.2F;
	/** Hungry, a fighter trains at half the rate. */
	public static final float HUNGRY_TP = 0.5F;
	/** Z Fighters within this many blocks get {@link #SHARE_TP} of the TP he earns (training together). */
	public static final double SHARE_RANGE = 32.0;
	public static final float SHARE_TP = 0.25F;

	public record Data(int tp, List<Integer> stats, int form, List<Integer> mastery, int limit, int techniques, int quick, int charged) {
		public static final Data NONE = new Data(0, List.of(0, 0, 0, 0, 0), 0, List.of(0, 0, 0), 0, STARTER_TECHNIQUES, KI_BLAST, KI_WAVE);
		public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("tp", 0).forGetter(Data::tp),
				Codec.INT.listOf().optionalFieldOf("stats", NONE.stats).forGetter(Data::stats),
				Codec.INT.optionalFieldOf("form", 0).forGetter(Data::form),
				Codec.INT.listOf().optionalFieldOf("mastery", NONE.mastery).forGetter(Data::mastery),
				Codec.INT.optionalFieldOf("limit", 0).forGetter(Data::limit),
				Codec.INT.optionalFieldOf("techniques", STARTER_TECHNIQUES).forGetter(Data::techniques),
				Codec.INT.optionalFieldOf("quick", KI_BLAST).forGetter(Data::quick),
				Codec.INT.optionalFieldOf("charged", KI_WAVE).forGetter(Data::charged))
			.apply(i, Data::new));
		public static final StreamCodec<ByteBuf, Data> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Data::tp,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Data::stats,
			ByteBufCodecs.VAR_INT, Data::form,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Data::mastery,
			ByteBufCodecs.VAR_INT, Data::limit,
			ByteBufCodecs.VAR_INT, Data::techniques,
			ByteBufCodecs.VAR_INT, Data::quick,
			ByteBufCodecs.VAR_INT, Data::charged,
			Data::new);

		public int stat(int index) {
			return index >= 0 && index < stats.size() ? stats.get(index) : 0;
		}

		/** Mastery of {@code form} (1-3), 0-{@link #MASTERY_MAX}. */
		public int mastery(int form) {
			return form >= 1 && form <= mastery.size() ? mastery.get(form - 1) : 0;
		}

		public int totalLevels() {
			int total = 0;
			for (int level : stats) {
				total += level;
			}
			return total;
		}

		Data withTp(int value) {
			return new Data(value, stats, form, mastery, limit, techniques, quick, charged);
		}

		Data withStat(int index, int level) {
			List<Integer> next = new ArrayList<>(stats);
			while (next.size() < STATS) {
				next.add(0);
			}
			next.set(index, level);
			return new Data(tp, List.copyOf(next), form, mastery, limit, techniques, quick, charged);
		}

		Data withForm(int value) {
			return new Data(tp, stats, value, mastery, limit, techniques, quick, charged);
		}

		Data withMastery(int form, int value) {
			List<Integer> next = new ArrayList<>(mastery);
			while (next.size() < FORMS) {
				next.add(0);
			}
			next.set(form - 1, value);
			return new Data(tp, stats, this.form, List.copyOf(next), limit, techniques, quick, charged);
		}

		Data withLimit(int value) {
			return new Data(tp, stats, form, mastery, value, techniques, quick, charged);
		}

		/** Whether technique {@code index} ({@link #KI_BLAST} etc.) has been learned. */
		public boolean knows(int index) {
			// (0.18.94) only the learned ones' bits: a made technique (100 up) is the creator's
			return index >= 0 && index < 32 && (techniques & 1 << index) != 0;
		}

		Data withTechnique(int index) {
			return new Data(tp, stats, form, mastery, limit, techniques | 1 << index, quick, charged);
		}

		Data withQuick(int index) {
			return new Data(tp, stats, form, mastery, limit, techniques, index, charged);
		}

		Data withCharged(int index) {
			return new Data(tp, stats, form, mastery, limit, techniques, quick, index);
		}

		/** Learned and put on its key at once (G or V; the Spirit Bomb has C to itself, Instant Teleport goes on B). */
		Data withLearned(int index) {
			Data learned = withTechnique(index);
			return index == SPIRIT_BOMB || index == TELEPORT ? learned : ZFighterTraining.charged(index) ? learned.withCharged(index) : learned.withQuick(index);
		}
	}

	public static final AttachmentType<Data> DATA = AttachmentRegistry.create(JaymosPowers.id("zfighter_training"),
		builder -> builder.persistent(Data.CODEC).copyOnDeath().syncWith(Data.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	private ZFighterTraining() {
	}

	public static Data of(Player player) {
		Data data = player.getAttached(DATA);
		return data == null ? Data.NONE : data;
	}

	/**
	 * Everything a Z Fighter grows into, for a tester's unlock (core/TestUnlocks, Andy 2026-12-17): every form at full
	 * mastery, the god form his and mastered, Ki Sense learned. Quiet: no fanfare. Nothing for anyone else.
	 */
	public static void unlockAll(ServerPlayer player) {
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			return;
		}
		Data data = of(player);
		for (int form = 1; form <= FORMS; form++) {
			data = data.withMastery(form, MASTERY_MAX);
		}
		player.setAttached(DATA, data);
		player.setAttached(ZFighterGod.UNLOCKED, true);
		player.setAttached(ZFighterGod.MASTERY, MASTERY_MAX);
		player.setAttached(ZFighterKiSense.LEARNED, true);
	}

	/** The cost of the next level of any stat: by the levels bought (the ones his training raised are free of it). */
	public static int statCost(Player player) {
		return STAT_BASE_COST + STAT_COST_STEP * bought(player);
	}

	/** Stat levels bought with TP (all of them, less the ones {@link ZFighterGrowth} raised). */
	public static int bought(Player player) {
		return Math.max(0, of(player).totalLevels() - ZFighterGrowth.of(player).totalTrained());
	}

	/**
	 * The highest form he can take: 0 before the breakthrough, then the highest bought (Super comes with the breakthrough,
	 * which ascends the power).
	 */
	public static int formsOpen(Player player) {
		if (!ZFighterLineage.hasFormLadder(player)) {
			return 0;
		}
		return Fate.isAscended(player) ? Mth.clamp(Math.max(1, of(player).form()), 1, FORMS) : 0;
	}

	/** Whether {@code form} (2-3) can be bought now; if not, why (a lang key), or null when it can. */
	public static String formBlocker(Player player, int form) {
		if (!ZFighterLineage.hasFormLadder(player)) {
			return "screen.jaymospowers.zfighter.locked";
		}
		Data data = of(player);
		if (form < 2 || form > FORMS || form != formsOpen(player) + 1) {
			return form <= formsOpen(player) ? "screen.jaymospowers.zfighter.owned" : "screen.jaymospowers.zfighter.locked";
		}
		if (data.mastery(form - 1) < NEXT_FORM_MASTERY) {
			return "screen.jaymospowers.zfighter.need_mastery";
		}
		if (ZFighterPower.hardship(player) < FORM_HARDSHIP[form]) {
			return "screen.jaymospowers.zfighter.need_hardship";
		}
		if (data.tp() < FORM_TP[form]) {
			return "screen.jaymospowers.zfighter.need_tp";
		}
		return null;
	}

	// ---------------------------------------------------------------- server: earning

	static void earn(ServerPlayer player, float amount) {
		// (0.13.29) creative earns too: purchases cost TP there since 0.13.21
		if (amount <= 0.0F) {
			return;
		}
		if (player.getFoodData().getFoodLevel() <= ZFighterPower.HUNGRY_FOOD) {
			amount *= HUNGRY_TP;
		}
		amount *= rate(player);
		add(player, amount);
		// training together: friends who are Z Fighters nearby learn from watching
		for (ServerPlayer friend : player.level().players()) {
			if (friend != player && friend.isAlive() && friend.distanceToSqr(player) <= SHARE_RANGE * SHARE_RANGE
				&& Powers.has(friend, ZFighterPower.INSTANCE)) {
				add(friend, amount * SHARE_TP);
			}
		}
	}

	/** A gift of TP (the Keeper, a wish): straight in, no rate. */
	public static void grant(ServerPlayer player, int amount) {
		Data data = of(player);
		player.setAttached(DATA, data.withTp(data.tp() + amount));
	}

	/** TP and form mastery wait for the night's sleep under these ({@link Rested}), a day's worth at the most. */
	private static final String WAITS_TP = "zfighter_tp", WAITS_FORM = "zfighter_form";
	private static final float TP_A_DAY = 3000.0F, FORM_A_DAY = 2500.0F;

	static void init() {
		Rested.kind(WAITS_TP, TP_A_DAY, false, (player, due) -> {
			if (Powers.has(player, ZFighterPower.INSTANCE)) {
				paid(player, due.getValue());
			}
		});
		Rested.kind(WAITS_FORM, FORM_A_DAY, true, (player, due) -> {
			if (Powers.has(player, ZFighterPower.INSTANCE)) {
				mastered(player, Integer.parseInt(due.getKey()), Math.round(due.getValue()));
			}
		});
	}

	private static void add(ServerPlayer player, float amount) {
		Rested.bank(player, WAITS_TP, amount);
	}

	private static void paid(ServerPlayer player, float amount) {
		ZFighterPower.Live live = ZFighterPower.live(player);
		live.tpFraction += amount;
		int whole = (int)live.tpFraction;
		if (whole > 0) {
			live.tpFraction -= whole;
			Data data = of(player);
			player.setAttached(DATA, data.withTp(data.tp() + whole));
		}
	}

	/** In a Gravity user's Immense Field, or under Gravity's weight (a Well's pull, Crush's pin), he trains this much faster. */
	public static final float HEAVY_GRAVITY_RATE = 2.0F;

	/** How fast he trains right now: Training Weights worn, times heavy gravity. */
	static float rate(ServerPlayer player) {
		return ZFighterItems.weightRate(player) * (heavyGravity(player) ? HEAVY_GRAVITY_RATE : 1.0F) * ZFighterLineage.trainingFactor(player)
			* (player.level().dimension() == ZFighterSites.TIME_CHAMBER ? ZFighterSites.CHAMBER_TRAINING : 1.0F)
			* ZFighterAfterlife.trainingBonus(player) * ZFighterSpace.trainingRate(player);
	}

	/** Under heavy gravity: someone's Immense Field, or Gravity's weight on him. */
	public static boolean heavyGravity(ServerPlayer player) {
		return com.jaymospowers.power.gravity.GravityTrainingField.inField(player)
			|| player.getAttached(com.jaymospowers.power.gravity.GravityPower.KNEEL) != null
			// (0.17.60) a Gravity Machine's room, five times heavy or more
			|| ZFighterGravityMachine.heavy(player);
	}

	/** Mastery for the form he's in: his after the night's sleep. */
	static void master(ServerPlayer player, int form, int amount) {
		// a legendary line's forms count as Super's 1-3
		int kept = form == ZFighterForms.GOD ? form : ZFighterLegendary.chain(form);
		boolean open = kept == ZFighterForms.GOD ? ZFighterGod.mastery(player) < MASTERY_MAX : kept >= 1 && kept <= FORMS && of(player).mastery(kept) < MASTERY_MAX;
		if (open && amount > 0) {
			Rested.bank(player, WAITS_FORM + "/" + kept, amount * rate(player));
		}
	}

	private static void mastered(ServerPlayer player, int form, int amount) {
		// (0.17.50) the god form keeps its own mastery
		if (form == ZFighterForms.GOD) {
			ZFighterGod.master(player, amount);
			return;
		}
		if (form < 1 || form > FORMS || amount <= 0) {
			return;
		}
		Data data = of(player);
		int before = data.mastery(form);
		int after = Math.min(MASTERY_MAX, before + amount);
		if (after == before) {
			return;
		}
		player.setAttached(DATA, data.withMastery(form, after));
		for (int threshold : new int[] {NEXT_FORM_MASTERY, FREE_ENTRY_MASTERY, MASTERY_MAX}) {
			if (before < threshold && after >= threshold) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_mastery_" + threshold / 100,
					Component.translatable(ZFighterLineage.formKey(player, form))).withStyle(ChatFormatting.GOLD));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7F, 1.4F);
			}
		}
	}

	/** Every tick: time with the power, the road walked, meditation, time spent in a form. */
	static void tick(ServerPlayer player, ZFighterPower.Live live) {
		long now = player.level().getGameTime();
		if (now % TP_PASSIVE_TICKS == 0) {
			earn(player, 1.0F);
			if (live.form > 0) {
				master(player, live.form, MASTERY_PER_TIME);
			}
		}
		if (live.lastX != null && player.onGround() && player.getVehicle() == null && !live.flying) {
			double dx = player.getX() - live.lastX;
			double dz = player.getZ() - live.lastZ;
			double step = Math.sqrt(dx * dx + dz * dz);
			if (step < 1.0) {
				live.walked += step;
			}
			if (live.walked >= TP_TRAVEL_BLOCKS) {
				live.walked -= TP_TRAVEL_BLOCKS;
				earn(player, 1.0F);
			}
		}
		live.lastX = player.getX();
		live.lastZ = player.getZ();
		// shadowboxing: his meditation (the Meditate key, standing still), and how he trains under heavy gravity
		boolean boxing = com.jaymospowers.core.Meditate.shadowboxing(player) && !live.charging && live.waveFrom < 0 && live.barrageFrom < 0;
		live.meditating = boxing ? live.meditating + 1 : 0;
		if (live.meditating > 0 && live.meditating % 20 == 0) {
			com.jaymospowers.core.trials.PowerTrials.count(player, "zfighter.shadowbox", 1);
			float heavy = heavyGravity(player) ? SHADOWBOX_HEAVY : 1.0F;
			earn(player, SHADOWBOX_TP * heavy);
			live.ki += SHADOWBOX_KI;
			if (live.form > 0) {
				master(player, live.form, Math.round(SHADOWBOX_MASTERY * heavy));
			}
			player.causeFoodExhaustion(SHADOWBOX_EXHAUSTION * heavy);
		}
	}

	/** A blow he landed (fist, ki): TP, and mastery of the form he's in. */
	static void landed(ServerPlayer player, ZFighterPower.Live live, float damage, float targetMaxHealth) {
		if (damage < 1.0F) {
			return;
		}
		earn(player, TP_PER_HIT);
		if (live.form > 0) {
			// a blow under heavy gravity counts as a heavy one
			boolean heavy = damage >= targetMaxHealth * 0.2F || heavyGravity(player);
			master(player, live.form, heavy ? MASTERY_PER_HIT * 4 : MASTERY_PER_HIT);
		}
	}

	static void killed(ServerPlayer player, float victimMaxHealth) {
		earn(player, TP_PER_KILL + victimMaxHealth * TP_KILL_HEALTH);
	}

	// ---------------------------------------------------------------- server: spending (from the training screen)
	// Everything with a TP price checks and spends it, creative too (creative earns none: /powerdebug zfighter tp <n>).

	static void buyStat(ServerPlayer player, int index) {
		Data data = of(player);
		if (index < 0 || index >= STATS || data.stat(index) >= STAT_CAP) {
			return;
		}
		int cost = statCost(player);
		if (data.tp() < cost) {
			return;
		}
		player.setAttached(DATA, data.withStat(index, data.stat(index) + 1).withTp(data.tp() - cost));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.6F);
		ZFighterPower.refresh(player, ZFighterPower.live(player));
	}

	/** Creative skips a form's mastery and hardship, never its TP. */
	static void buyForm(ServerPlayer player, int form) {
		if (!ZFighterLineage.hasFormLadder(player)) {
			return;
		}
		Data data = of(player);
		boolean creativeSkip = player.isCreative() && form == formsOpen(player) + 1 && form <= FORMS && Fate.isAscended(player);
		if (formBlocker(player, form) != null && !creativeSkip || form < 2 || form > FORMS || data.tp() < FORM_TP[form]) {
			return;
		}
		player.setAttached(DATA, data.withForm(form).withTp(data.tp() - FORM_TP[form]));
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_form_learned",
			Component.translatable(ZFighterLineage.formKey(player, form))).withStyle(ChatFormatting.GOLD));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F,
			1.2F);
	}

	static void buyLimit(ServerPlayer player) {
		Data data = of(player);
		int tier = data.limit() + 1;
		if (tier >= LIMIT_TP.length) {
			return;
		}
		int cost = limitCost(player, tier);
		if (data.tp() < cost) {
			return;
		}
		player.setAttached(DATA, data.withLimit(tier).withTp(data.tp() - cost));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	/** What Limit Break tier {@code tier} costs him (Earthlings pay half). */
	public static int limitCost(Player player, int tier) {
		return Math.round(LIMIT_TP[tier] * ZFighterLineage.limitFactor(player));
	}

	/** Whether technique {@code index} can be learned now; if not, why (a lang key), or null when it can. */
	public static String techniqueBlocker(Player player, int index) {
		Data data = of(player);
		if (index < 0 || index >= TECHNIQUES || data.knows(index)) {
			return "screen.jaymospowers.zfighter.owned";
		}
		if (index == SPIRIT_BOMB && (formsOpen(player) < FORMS || data.mastery(FORMS) < SPIRIT_BOMB_MASTERY)) {
			return "screen.jaymospowers.zfighter.need_super3";
		}
		if (index == SELF_DESTRUCT && !ZFighterSelfDestruct.fit(player)) {
			return "screen.jaymospowers.zfighter.need_self_destruct_body";
		}
		if (index == TELEPORT && formsOpen(player) < 2) {
			return "screen.jaymospowers.zfighter_senses.need_super2";
		}
		if (data.tp() < techniqueCost(player, index)) {
			return "screen.jaymospowers.zfighter.need_tp";
		}
		return null;
	}

	static void buyTechnique(ServerPlayer player, int index) {
		if (techniqueBlocker(player, index) != null) {
			return;
		}
		Data data = of(player);
		learn(player, data.withTp(data.tp() - techniqueCost(player, index)), index);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_technique_learned",
			Component.translatable(ZFighterLineage.techniqueKey(player, index))).withStyle(ChatFormatting.GOLD));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F,
			1.4F);
	}

	/**
	 * Learns technique {@code index} (on top of {@code data}) and puts it on its key at once, saying so (a learned
	 * technique used to sit unused until "Use" was pressed on the Techniques page, so G kept firing a Ki Blast and
	 * sneak+V a Ki Wave (and, before V unlocked, sneak+V said it was locked)).
	 */
	static void learn(ServerPlayer player, Data data, int index) {
		player.setAttached(DATA, data.withLearned(index));
		ZFighterSlots.add(player, index);
		if (index == TELEPORT) {
			ZFighterTeleport.setOnB(player, true);
		}
		if (index != SPIRIT_BOMB && index != TELEPORT) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_technique_on_key",
				Component.translatable(ZFighterLineage.techniqueKey(player, index)),
				Component.keybind(charged(index) ? "key.jaymospowers.ability_3" : "key.jaymospowers.ability_2")).withStyle(ChatFormatting.GRAY));
		}
	}

	/** (0.18.94) Whether {@code player} has technique {@code index}: learned, or made ({@link ZFighterCreator}). Both sides. */
	public static boolean owns(Player player, int index) {
		return ZFighterCreator.custom(index) ? ZFighterCreator.made(player, index) != null : of(player).knows(index);
	}

	/**
	 * (Abilities in strings, the Within) Puts learned technique {@code index} on its key for a string's place that throws it,
	 * without the click: what was there is handed back to put back after ({@link #giveBack}), or null if it isn't learned.
	 */
	public static @org.jspecify.annotations.Nullable Data lend(ServerPlayer player, int index) {
		Data data = of(player);
		if (index < 0 || index >= TECHNIQUES || index == SPIRIT_BOMB || index == TELEPORT || !data.knows(index)) {
			return null;
		}
		player.setAttached(DATA, charged(index) ? data.withCharged(index) : data.withQuick(index));
		return data;
	}

	/** Puts back what was on the keys before {@link #lend}, keeping anything learned since. */
	public static void giveBack(ServerPlayer player, Data was) {
		Data now = of(player);
		player.setAttached(DATA, now.withQuick(was.quick()).withCharged(was.charged()));
	}

	/** Puts a learned technique on its key: G for the quick ones, V for the charged ones. */
	static void equipTechnique(ServerPlayer player, int index) {
		if (index == TELEPORT) {
			ZFighterTeleport.toggle(player);
			return;
		}
		Data data = of(player);
		if (ZFighterCreator.custom(index) ? !owns(player, index) : index < 0 || index >= TECHNIQUES || index == SPIRIT_BOMB || !data.knows(index)) {
			return;
		}
		player.setAttached(DATA, charged(index) ? data.withCharged(index) : data.withQuick(index));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5F, 1.2F);
	}

	/** What technique {@code index} costs him in TP: its price, halved for a Frost-born's Nova Sphere. */
	public static int techniqueCost(Player player, int index) {
		return index == NOVA_SPHERE && ZFighterLineage.of(player) == ZFighterLineage.FROST ? TECHNIQUE_TP[index] / 2 : TECHNIQUE_TP[index];
	}

	/** Whether technique {@code index} goes on V (held and let go) rather than G. */
	public static boolean charged(int index) {
		return index == KI_WAVE || index == KI_BOMB || ZFighterArts.charged(index);
	}

	// ---------------------------------------------------------------- what the stats and mastery give

	/** 0-1 mastery of the form he's in (0 in base). */
	static float mastery(Player player, int form) {
		if (form == ZFighterForms.GOD) {
			return ZFighterGod.mastery(player) / (float)MASTERY_MAX;
		}
		form = ZFighterLegendary.chain(form);
		return form <= 0 ? 0.0F : of(player).mastery(form) / (float)MASTERY_MAX;
	}

	static float toughness(Player player) {
		return of(player).stat(TOUGHNESS) * TOUGHNESS_PER_LEVEL;
	}

// ---------------------------------------------------------------- critical blows

/** A Z Fighter's bought critical-blow training: a chance to strike much harder, and how much harder. Not synced (server-side only). */
public record CritData(int chance, int damage) {
    public static final CritData NONE = new CritData(0, 0);
    public static final Codec<CritData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("chance", 0).forGetter(CritData::chance),
            Codec.INT.optionalFieldOf("damage", 0).forGetter(CritData::damage))
            .apply(i, CritData::new));
}

public static final AttachmentType<CritData> CRIT = AttachmentRegistry.create(JaymosPowers.id("zfighter_crit"),
        builder -> builder.persistent(CritData.CODEC));

public static CritData crit(Player player) {
    CritData data = player.getAttached(CRIT);
    return data == null ? CritData.NONE : data;
}

/** Crit chance per level (2% a level, up to {@link #CRIT_CHANCE_MAX}). */
public static final int CRIT_CHANCE_MAX = 10;
public static final int CRIT_CHANCE_COST = 800;
public static final int CRIT_CHANCE_STEP = 400;
public static float critChanceRate(Player player) {
    return 0.02F * crit(player).chance();
}
/** Crit damage multiplier: 1.5x at level 1, +0.5 per level (up to {@link #CRIT_DAMAGE_MAX}). */
public static final int CRIT_DAMAGE_MAX = 6;
public static final int CRIT_DAMAGE_COST = 800;
public static final int CRIT_DAMAGE_STEP = 400;
public static float critDamageMult(Player player) {
    return 1.5F + 0.5F * crit(player).damage();
}

static void buyCritChance(ServerPlayer player) {
    CritData data = crit(player);
    if (data.chance() >= CRIT_CHANCE_MAX) {
        return;
    }
    int cost = CRIT_CHANCE_COST + CRIT_CHANCE_STEP * data.chance();
    ZFighterTraining.Data training = of(player);
    if (training.tp() < cost) {
        return;
    }
    player.setAttached(DATA, training.withTp(training.tp() - cost));
    player.setAttached(CRIT, new CritData(data.chance() + 1, data.damage()));
    player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.6F);
}

static void buyCritDamage(ServerPlayer player) {
    CritData data = crit(player);
    if (data.damage() >= CRIT_DAMAGE_MAX) {
        return;
    }
    int cost = CRIT_DAMAGE_COST + CRIT_DAMAGE_STEP * data.damage();
    ZFighterTraining.Data training = of(player);
    if (training.tp() < cost) {
        return;
    }
    player.setAttached(DATA, training.withTp(training.tp() - cost));
    player.setAttached(CRIT, new CritData(data.chance(), data.damage() + 1));
    player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.6F);
}

/** The Strike stat's damage bonus for {@code player}, used in place of Strength for rushes, grab slams and finishers. */
public static double strikeBonus(Player player) {
    return STRIKE_PER_LEVEL * of(player).stat(STRIKE);
}

/**
 * Fists for a rush, grab slam or finisher: the attack damage with Strength swapped for the Strike stat, so plain
 * blows keep Strength while strikes use their own stat.
 */
public static double strikeFists(ServerPlayer player) {
    ZFighterTraining.Data data = of(player);
    return player.getAttributeValue(Attributes.ATTACK_DAMAGE)
            - STRENGTH_PER_LEVEL * data.stat(STRENGTH)
            + STRIKE_PER_LEVEL * data.stat(STRIKE);
}
}
