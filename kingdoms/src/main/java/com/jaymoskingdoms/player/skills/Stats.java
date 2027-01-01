package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Fanfare;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.LifeStory;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.WarriorZenkai;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.fight.combat.ShadowDrain;
import com.jaymoskingdoms.fight.combat.Toughness;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.gear.WeaponNeeds;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.57) Attributes, PlayerEx's idea remade inside the skill tree (Andy: "i want to see how the attributes integrate").
 * Your character level is every pillar's level added up ({@link Skills}); each level of it earns
 * {@link #POINTS_PER_LEVEL} attribute points, spent on the K screen's Attributes tab. Six attributes, each to {@link #MAX}:
 *
 * <ul>
 * <li><b>Might:</b> every blow hits harder.</li>
 * <li><b>Agility:</b> quicker on your feet.</li>
 * <li><b>Finesse:</b> quicker swings, and (Powers' lock-on) head shots that miss and glance less.</li>
 * <li><b>Endurance:</b> hunger drains slower, and you carry more before your pack weighs you down (Jaymo's Powers'
 * pack weight asks {@link #carryKg} by reflection). A longer stamina bar, too ({@link #stamina}).</li>
 * <li><b>Grit:</b> armour, a firmer stance, and toughness ({@link Toughness}): every point is one, so blows land lighter.</li>
 * <li><b>Wits:</b> every pillar learns faster, and a little luck.</li>
 * <li><b>Presence</b>: how you carry yourself among people. It sways persuading, lying, threatening and haggling
 * ({@link Presence#talk}), how fast strangers warm to you ({@link Presence#warmed}) and how far your orders carry to
 * companions ({@link Presence#reach}). Everyone starts with {@link #BASE_PRESENCE} free points, so a character made
 * before it existed has a fair bearing; a Warlord and a Sorcerer start with {@link #STEP} more.</li>
 * <li><b>Arcana</b> (0.7.212): more mana, and it comes back faster. Only for the attuned ({@link Mana}): the row shows
 * once you are, and only they can raise it.</li>
 * </ul>
 *
 * <p>Health is none of them: hearts are Hearty Meals' to give. Your heritage ({@link Heritage}) and your class
 * ({@link Classes}, its {@link #favoured} attribute) each give a point or two free. The points live in the skill
 * tree's ranks (keys {@code stat_<name>}), so a respec (court wizard, bottle o' enchanting) gives them back with the perks.
 *
 * <p>(0.7.540, Andy: "character level points should scale way further, making stats go from 0/100 ... giving users a
 * reason to world tier up") Every attribute now runs 0 to {@link #MAX} (100). One old point is {@link #STEP} new ones:
 * each level earns {@link #POINTS_PER_LEVEL}, a heritage, class or story point gives {@link #STEP}, and every effect per
 * point is a tenth of the old one, times {@link #TOP_SHARE} so a full 100 is half again what the old 10 gave. How high an
 * attribute may go is your world tier's ({@link WorldTiers}): {@link #TIER_CAP}, the highest tier you have opened (or are
 * in). Each opened tier also adds {@link #TIER_POINTS}. Saved points from before are scaled by {@link #migrate} once.
 *
 * <p>Tiv: "they should build might for everyone ... its only good if you keep at it". Might can also be trained: Jaymo's
 * Powers hands over Might for shadowboxing in its training weights ({@link #trainMight}, by reflection), a little every
 * second, kept in {@link #TRAINED_MIGHT}. Each whole point counts on top of the rest, up to the tier's cap like any
 * other; it was never spent, so a respec leaves it.
 */
public final class Stats {
	/** (0.7.540) New points per old point: what a heritage, class or story point is worth now, and what old saves are scaled by. */
	public static final int STEP = 10;
	/** What a heritage's gift or a story answer's point is worth (a class's is still {@link #STEP}). */
	public static final int GIFT_STEP = 5;
	/** (0.7.540) Attribute points per character level (all three pillars at their top: 75 levels, 375 points). */
	public static final int POINTS_PER_LEVEL = 5;
	/** An attribute's highest value, free points from heritage and class included. */
	public static final int MAX = 100;
	/**
	 * (0.7.540) Per world tier, Hearth to Legend: how high an attribute may go. Hearth's 40 is about where a dedicated
	 * player's best attribute sat before; each tier after opens room for 15 to 20 more.
	 */
	public static final int[] TIER_CAP = {40, 55, 70, 85, 100};
	/** (0.7.540) Per world tier: the attribute points it adds once opened (in all, not each). */
	public static final int[] TIER_POINTS = {0, 10, 25, 45, 70};
	/** (0.7.540) What a full 100 gives against the old full 10. */
	static final double TOP_SHARE = 1.5;
	/** Might: attack damage per point (a share; 100: +37.5%). */
	public static final double MIGHT = 0.025 / STEP * TOP_SHARE;
	/** Agility: movement speed per point (a share; 100: +15%). */
	static final double AGILITY = 0.01 / STEP * TOP_SHARE;
	/** Finesse: attack speed per point (a share; 100: +37.5%). */
	static final double FINESSE = 0.025 / STEP * TOP_SHARE;
	/** Endurance: this share off hunger's drain per point (100: 37.5% less). */
	static final float ENDURANCE = (float)(0.025 / STEP * TOP_SHARE);
	/** Endurance: kilograms more borne freely per point (100: +50 kg on Powers' 60 kg base). */
	public static final float ENDURANCE_CARRY_KG = 0.5F;
	/** Endurance: this many points for each point of stamina (100: 10 on top of everyone's 20). */
	public static final int STAMINA_EVERY = 10;
	/**
	 * Endurance: stamina regrows this share faster per point in a fight (100: half again as fast, the speed it regrows at out of a
	 * fight). Jaymo's Powers' stamina bar and {@link NpcStamina} both use it.
	 */
	public static final float ENDURANCE_FIGHT_REGEN = 0.005F;
	/** Endurance: this many points for each half-heart (1 health point) added to legs and feet (100: +2.5 hearts). */
	public static final int ENDURANCE_LEG_HALF_HEART_EVERY = 20;
	/** Grit: armour points, and knockback resistance, per point (100: +7.5 armour, +30%). */
	static final double GRIT_ARMOR = 0.5 / STEP * TOP_SHARE, GRIT_KNOCKBACK = 0.02 / STEP * TOP_SHARE;
	/** Grit: this many points for each half-heart (1 health point) added to every body part (100: +5 hearts per part). */
	public static final int GRIT_LIMB_HALF_HEART_EVERY = 10;
	/** Wits: this share more skill experience, and this much luck, per point (100: +45%, +1.5 luck). */
	static final float WITS_XP = (float)(0.03 / STEP * TOP_SHARE);
	static final double WITS_LUCK = 0.1 / STEP * TOP_SHARE;
	/** (0.7.540) The rank key that marks a player's points as already on the 0-100 scale. */
	static final String SCALED_KEY = "stat_scale";
	/** Points a shift-click puts in at once. */
	public static final int SHIFT_STEP = 5;
	/** What taking every spent point back costs (emeralds' worth, paid in the coin of the land): the Redistribute button on the Attributes tab. */
	public static final int REDISTRIBUTE_FEE = 120;
	/** Presence: the free points everyone starts with (it is the one attribute no heritage or story gives). */
	public static final int BASE_PRESENCE = STEP;
	/**
	 * (Awakening pick) Ability Power, for those with a Jaymo's Powers power: per point, this share more harm from their
	 * power's own moves, this share more reach where a move picks its target by aim, and this share longer on what a move
	 * lays on others (100: +30%, +20%, +25%). Powers reads it by reflection ({@link #abilityShare}).
	 */
	public static final double ABILITY_DAMAGE = 0.003, ABILITY_REACH = 0.002, ABILITY_LENGTH = 0.0025;
	/** The sparks' colour when a trained point of Might lands. */
	static final int MIGHT_COLOR = 0xC0503A;

	/**
	 * Might trained in Jaymo's Powers' training weights ({@link #trainMight}): the whole points count, the fraction is the
	 * next one on its way. Saved, kept through death, synced to its player (the K screen shows it).
	 */
	public static final AttachmentType<Double> TRAINED_MIGHT = AttachmentRegistry.create(JaymosKingdoms.id("trained_might"),
		builder -> builder.persistent(Codec.DOUBLE).copyOnDeath().syncWith(ByteBufCodecs.DOUBLE, AttachmentSyncPredicate.targetOnly()));

	public enum Stat {
		// (Awakening pick) Ability Power last, so no ordinal moves
		MIGHT, AGILITY, FINESSE, ENDURANCE, GRIT, WITS, ARCANA, PRESENCE, POWER;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** Its key in the skill tree's ranks. */
		public String rankKey() {
			return "stat_" + key();
		}
	}

	/** Player → server: put {@code count} points (at most {@link #SHIFT_STEP}) into {@code stat} (its ordinal). */
	public record Raise(int stat, int count) implements CustomPacketPayload {
		public static final Type<Raise> TYPE = new Type<>(JaymosKingdoms.id("stat_raise"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Raise> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.stat);
				buf.writeVarInt(p.count);
			}, buf -> new Raise(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Raise> type() {
			return TYPE;
		}
	}

	/** Player → server: take every point spent on attributes back, for {@link #REDISTRIBUTE_FEE}. */
	public record Redistribute() implements CustomPacketPayload {
		public static final Type<Redistribute> TYPE = new Type<>(JaymosKingdoms.id("stat_redistribute"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Redistribute> CODEC = StreamCodec.unit(new Redistribute());

		@Override
		public Type<Redistribute> type() {
			return TYPE;
		}
	}

	private Stats() {
	}

	/** Might from the weights waits for the night's sleep ({@link Slept}), this much a day at the most. */
	private static final String WAITS_WEIGHTS = "weights";
	static final float WEIGHTS_A_DAY = 4.0F;

	static void register() {
		Slept.kind(WAITS_WEIGHTS, WEIGHTS_A_DAY, false, (player, due) -> mightTrained(player, due.getValue()));
		PayloadTypeRegistry.serverboundPlay().register(Raise.TYPE, Raise.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Raise.TYPE, (payload, context) -> raise(context.player(), payload.stat(), payload.count()));
		PayloadTypeRegistry.serverboundPlay().register(Redistribute.TYPE, Redistribute.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Redistribute.TYPE, (payload, context) -> redistribute(context.player()));
	}

	// ---- reading -----------------------------------------------------------------------------------------------

	/** Your character level: every pillar's level added up (the Scholar's study aside: {@link Skills.Pillar#web()}). */
	public static int characterLevel(Skills.Progress p) {
		int n = 0;
		for (Skills.Pillar pillar : Skills.Pillar.values()) {
			if (pillar.web()) {
				n += p.level(pillar);
			}
		}
		return n;
	}

	/** Points spent on {@code stat}. */
	public static int spent(Skills.Progress p, Stat stat) {
		return p.ranks().getOrDefault(stat.rankKey(), 0);
	}

	/** Points spent on every attribute. */
	public static int spent(Skills.Progress p) {
		int n = 0;
		for (Stat stat : Stat.values()) {
			n += spent(p, stat);
		}
		return n;
	}

	/**
	 * Every attribute point earned: from your character level, your heritage's free ones, a Warrior-born's from the brink,
	 * (0.7.216) a foundling's, and (0.7.540) the world tiers you've opened.
	 */
	public static int earned(Player player, Skills.Progress p) {
		Heritage.Kind kind = Heritage.of(player);
		int free = WarriorZenkai.points(player) + LifeStory.freePoints(player);
		return characterLevel(p) * POINTS_PER_LEVEL + free * STEP + (kind == null ? 0 : kind.freePoints) * GIFT_STEP + SkillRenown.statPoints(p) + TIER_POINTS[tier(player)];
	}

	/** (0.7.540) The world tier that sets {@code player}'s caps (its ordinal): the highest they've opened, or the one they're in if higher. */
	public static int tier(Player player) {
		int t = Math.max(WorldTiers.of(player).ordinal(), WorldTiers.progress(player).open());
		return Math.clamp(t, 0, TIER_CAP.length - 1);
	}

	/** (0.7.540) How high any attribute of {@code player}'s may go now. */
	public static int cap(Player player) {
		return TIER_CAP[tier(player)];
	}

	/** Points left to spend. */
	public static int points(Player player, Skills.Progress p) {
		return earned(player, p) - spent(p);
	}

	/** The attribute {@code cls} gives a point in free. */
	public static Stat favoured(Classes.PlayerClass cls) {
		return switch (cls) {
			case THIEF, MARKSMAN -> Stat.FINESSE;
			case WARLORD -> Stat.MIGHT;
			case MAGE, SORCERER -> Stat.WITS;
			case RIDER, MONK -> Stat.AGILITY;
			case RANGER -> Stat.AGILITY;
			case HUNTER -> Stat.FINESSE;
			case CLERIC, DRUID, WARLOCK -> Stat.ARCANA;
			case PALADIN -> Stat.GRIT;
			case TINKERER, ARTIFICER -> Stat.WITS;
			case BRUTE -> Stat.GRIT;
		};
	}

	/**
	 * Free points in {@code stat} from {@code player}'s class: {@link #STEP} in its {@link #favoured} attribute, and (Andy's pick
	 * s1, 2026-12-17, Elden Ring's way: "every class starts able to wield its own kit on the first day without spending a
	 * point") as much Might, Finesse and Agility as its own starting weapons ask, where that's more ({@link #kitNeed}).
	 */
	public static int fromClass(Player player, Stat stat) {
		Classes.PlayerClass cls = Classes.classOf(player);
		int n = cls != null && favoured(cls) == stat ? STEP : 0;
		if (cls != null) {
			n = Math.max(n, kitNeed(cls, stat));
		}
		if (stat == Stat.PRESENCE) {
			// everyone's bearing, and a leader's or a spellsinger's on top
			n += BASE_PRESENCE + (cls == Classes.PlayerClass.WARLORD || cls == Classes.PlayerClass.SORCERER ? STEP : 0);
		}
		return n;
	}

	/** Each class's starting weapons' needs (Might, Finesse, Agility), worked out once (again after a data reload). */
	private static final Map<Classes.PlayerClass, int[]> KIT_NEEDS = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * The most any of {@code cls}'s starting weapons ({@link Classes#gear}, every option's) asks in {@code stat} (Might,
	 * Finesse or Agility; 0 for any other), as {@link WeaponNeeds} has it.
	 */
	public static int kitNeed(Classes.PlayerClass cls, Stat stat) {
		int i = switch (stat) {
			case MIGHT -> 0;
			case FINESSE -> 1;
			case AGILITY -> 2;
			default -> -1;
		};
		if (i < 0) {
			return 0;
		}
		return KIT_NEEDS.computeIfAbsent(cls, Stats::kitNeeds)[i];
	}

	private static int[] kitNeeds(Classes.PlayerClass cls) {
		int[] most = new int[3];
		for (String option : cls.options.isEmpty() ? List.of("") : cls.options) {
			for (ItemStack stack : Classes.gear(cls, option)) {
				WeaponNeeds.Kind kind = WeaponNeeds.kind(stack);
				if (kind == null) {
					continue;
				}
				int[] need = WeaponNeeds.needs(stack, kind);
				for (int k = 0; k < 3; k++) {
					most[k] = Math.max(most[k], need[k]);
				}
			}
		}
		return most;
	}

	/** After a data reload (weapon kinds read Better Combat's data): the kits' needs are worked out again. */
	public static void forgetKitNeeds() {
		KIT_NEEDS.clear();
	}

	/** Free points in {@code stat} from {@code player}'s heritage. */
	public static int fromHeritage(Player player, Stat stat) {
		Heritage.Kind kind = Heritage.of(player);
		return kind == null ? 0 : kind.bonus(stat) * GIFT_STEP;
	}

	/** (0.7.216) Free points in {@code stat} from {@code player}'s life story ({@link LifeStory}). */
	public static int fromStory(Player player, Stat stat) {
		return LifeStory.points(player, stat) * GIFT_STEP;
	}

	/** Might trained in the weights so far, the fraction included (0 for none). */
	public static double trained(Player player) {
		return player.getAttachedOrElse(TRAINED_MIGHT, 0.0);
	}

	/** Free points in {@code stat} from training in the weights: whole points of Might ({@link #trainMight}), none in anything else. */
	public static int fromTraining(Player player, Stat stat) {
		return stat == Stat.MIGHT ? (int)Math.floor(trained(player)) : 0;
	}

	/** Free points in {@code stat} from practice ({@link AttributePractice}). */
	public static int fromPractice(Player player, Stat stat) {
		return AttributePractice.points(player, stat);
	}

	/** {@code stat}'s points before the cap: spent, heritage, class, (0.7.216) story, training and practice. */
	public static int total(Player player, Skills.Progress p, Stat stat) {
		return spent(p, stat) + fromHeritage(player, stat) + fromClass(player, stat) + fromStory(player, stat) + fromTraining(player, stat) + fromPractice(player, stat);
	}

	/** {@code stat}'s value for {@code player}: {@link #total}, at most (0.7.540) their tier's {@link #cap}. */
	public static int value(Player player, Skills.Progress p, Stat stat) {
		int v = Math.min(cap(player), total(player, p, stat));
		// what a shadow has drained of Might (ShadowDrain)
		return stat == Stat.MIGHT ? ShadowDrain.apply(player, v) : v;
	}

	public static int value(Player player, Stat stat) {
		return value(player, Skills.of(player), stat);
	}

	/** Why another point can't go into {@code stat} (a translation key), or null if it can. */
	public static @Nullable String blocked(Player player, Skills.Progress p, Stat stat) {
		if (stat == Stat.ARCANA && !Mana.hasMana(player)) {
			return "gui.jaymoskingdoms.stats.blocked.unattuned";
		}
		if (stat == Stat.POWER && PowersCompat.power(player) == null) {
			return "gui.jaymoskingdoms.stats.blocked.powerless";
		}
		if (total(player, p, stat) >= cap(player)) {
			return cap(player) >= MAX ? "gui.jaymoskingdoms.stats.blocked.max" : "gui.jaymoskingdoms.stats.blocked.tier";
		}
		if (points(player, p) <= 0) {
			return "gui.jaymoskingdoms.stats.blocked.points";
		}
		return null;
	}

	/**
	 * (0.7.212) Whether {@code stat}'s row shows for {@code player}: all of them, Arcana only once they have mana, (Awakening
	 * pick) Ability Power only with a Jaymo's Powers power (or points already in it).
	 */
	public static boolean shown(Player player, Stat stat) {
		if (stat == Stat.POWER) {
			return PowersCompat.power(player) != null || spent(Skills.of(player), Stat.POWER) > 0;
		}
		return stat != Stat.ARCANA || Mana.hasMana(player);
	}

	/**
	 * (Awakening pick) What {@code player}'s Ability Power gives as a share: {@code "damage"}, {@code "reach"} or
	 * {@code "length"} (0 for anything else). Jaymo's Powers calls this by reflection; either side.
	 */
	public static double abilityShare(Player player, String what) {
		int v = value(player, Stat.POWER);
		return switch (what) {
			case "damage" -> ABILITY_DAMAGE * v;
			case "reach" -> ABILITY_REACH * v;
			case "length" -> ABILITY_LENGTH * v;
			default -> 0.0;
		};
	}

	/** What {@code value} points of {@code stat} do (the K screen's line for it). */
	public static Component now(Stat stat, int value) {
		return switch (stat) {
			case MIGHT -> Component.translatable("stat.jaymoskingdoms.might.now", pct(MIGHT * value));
			case AGILITY -> Component.translatable("stat.jaymoskingdoms.agility.now", pct(AGILITY * value));
			case FINESSE -> Component.translatable("stat.jaymoskingdoms.finesse.now", pct(FINESSE * value));
			case ENDURANCE -> Component.translatable("stat.jaymoskingdoms.endurance.now", pct(ENDURANCE * value), num(ENDURANCE_CARRY_KG * value),
				value / STAMINA_EVERY, pct(fightRegen(value)), num(value / ENDURANCE_LEG_HALF_HEART_EVERY * 0.5));
			case GRIT -> Component.translatable("stat.jaymoskingdoms.grit.now", num(GRIT_ARMOR * value), pct(Toughness.shrug(Toughness.BASE + value)),
				pct(GRIT_KNOCKBACK * value), num(value / GRIT_LIMB_HALF_HEART_EVERY * 0.5));
			case WITS -> Component.translatable("stat.jaymoskingdoms.wits.now", pct(WITS_XP * value), num(WITS_LUCK * value));
			case ARCANA -> Component.translatable("stat.jaymoskingdoms.arcana.now", num(Mana.NATURAL_PER_POINT * value), num(Mana.FOUND_PER_POINT * value),
				num(Mana.REGEN_PER_POINT * value));
			case PRESENCE -> Component.translatable("stat.jaymoskingdoms.presence.now", pct(Presence.TALK_PER_POINT * value),
				pct(Presence.WARM_PER_POINT * value), pct(Presence.ORDERS_PER_POINT * value));
			case POWER -> Component.translatable("stat.jaymoskingdoms.power.now", pct(ABILITY_DAMAGE * value), pct(ABILITY_REACH * value),
				pct(ABILITY_LENGTH * value));
		};
	}

	private static String pct(double share) {
		return num(share * 100.0);
	}

	private static String num(double n) {
		double r = Math.round(n * 10.0) / 10.0;
		return r == Math.rint(r) ? Long.toString(Math.round(r)) : Double.toString(r);
	}

	// ---- effects -----------------------------------------------------------------------------------------------

	/**
	 * Agility's share for {@code player} (100 points: 0.15), the same one it puts on walking speed: climbing, swimming,
	 * ledge shimmies and climb-overs go this much faster too ({@code AgilityTravelMixin}; Jaymo's Powers asks by reflection
	 * for its own climbs). Either side: the points are synced to their own player.
	 */
	public static double agility(Player player) {
		return AGILITY * value(player, Stat.AGILITY);
	}

	/**
	 * What {@code player}'s Endurance adds to what they carry without slowing (kilograms; 100 points: 50). Jaymo's Powers'
	 * pack weight ({@code core.PackWeight}) calls this by reflection; either side.
	 */
	public static float carryKg(Player player) {
		return ENDURANCE_CARRY_KG * value(player, Stat.ENDURANCE);
	}

	/** What {@code player}'s Endurance adds to their stamina bar. Jaymo's Powers ({@code stamina.Feathers}) asks by reflection; either side. */
	public static int stamina(Player player) {
		return value(player, Stat.ENDURANCE) / STAMINA_EVERY;
	}

	/**
	 * How much faster stamina regrows in a fight for {@code endurance} points (a share: 100 points is 0.5, half again as fast). Jaymo's
	 * Powers ({@code stamina.Feathers}) asks for a player's by reflection ({@link #fightRegen(Player)}).
	 */
	public static float fightRegen(int endurance) {
		return ENDURANCE_FIGHT_REGEN * Math.clamp(endurance, 0, MAX);
	}

	/** {@link #fightRegen(int)} for {@code player}'s Endurance; either side. */
	public static float fightRegen(Player player) {
		return fightRegen(value(player, Stat.ENDURANCE));
	}

	/**
	 * Extra health points (half-hearts) {@code player}'s Grit adds to every body part (100 points: 10 = 5 hearts).
	 * Jaymo's Powers ({@code core.wounds.LimbHearts}) reads this by reflection; either side.
	 */
	public static float limbHeartPoints(Player player) {
		return value(player, Stat.GRIT) / GRIT_LIMB_HALF_HEART_EVERY;
	}

	/**
	 * Extra health points (half-hearts) {@code player}'s Endurance adds to legs and feet (100 points: 5 = 2.5 hearts).
	 * Jaymo's Powers ({@code core.wounds.LimbHearts}) reads this by reflection; either side.
	 */
	public static float legHeartPoints(Player player) {
		return value(player, Stat.ENDURANCE) / ENDURANCE_LEG_HALF_HEART_EVERY;
	}

	/** The factor on {@code player}'s hunger drain (Endurance). */
	static float exhaustion(ServerPlayer player) {
		return 1.0F - ENDURANCE * value(player, Stat.ENDURANCE);
	}

	/** The factor on skill experience {@code player} earns (Wits). */
	static float xpFactor(ServerPlayer player) {
		return 1.0F + WITS_XP * value(player, Stat.WITS) + AttributePractice.witsXp(player);
	}

	/**
	 * (Andy's weapon requirements, 2026-12-17, q-might) Might's flat damage share: only with nothing in hand that asks for
	 * attributes (bare fists, a tool). A weapon's blow grows by its own grades instead ({@link GearDemands}).
	 */
	static double mightShare(ServerPlayer player, Skills.Progress p) {
		return WeaponNeeds.kind(player.getMainHandItem()) != null ? 0.0 : MIGHT * value(player, p, Stat.MIGHT);
	}

	/** Brings Might's flat share up to date with what {@code player} holds (every few ticks: {@link GearDemands}). */
	public static void mightNow(ServerPlayer player) {
		net.minecraft.world.entity.ai.attributes.AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage == null) {
			return;
		}
		double share = mightShare(player, Skills.of(player));
		AttributeModifier had = damage.getModifier(JaymosKingdoms.id("stat_might"));
		if (had == null ? share == 0.0 : Math.abs(had.amount() - share) < 1.0E-6) {
			return;
		}
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "stat_might", share, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	/** Puts every attribute on {@code player} as it stands now. */
	public static void attributes(ServerPlayer player) {
		Skills.Progress p = Skills.of(player);
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "stat_might", mightShare(player, p), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		Skills.modifier(player, Attributes.MOVEMENT_SPEED, "stat_agility", AGILITY * value(player, p, Stat.AGILITY), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.ATTACK_SPEED, "stat_finesse", FINESSE * value(player, p, Stat.FINESSE), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		int grit = value(player, p, Stat.GRIT);
		Skills.modifier(player, Attributes.ARMOR, "stat_grit", GRIT_ARMOR * grit, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.KNOCKBACK_RESISTANCE, "stat_grit", GRIT_KNOCKBACK * grit, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.LUCK, "stat_wits", WITS_LUCK * value(player, p, Stat.WITS), AttributeModifier.Operation.ADD_VALUE);
		AttributePractice.passives(player);
	}

	/**
	 * {@code points} of Might trained (a fraction of one, mostly): called every second of shadowboxing in training weights by
	 * Jaymo's Powers ({@code core.Training}, by reflection), which sets the pace. Nothing once Might is at the world tier's
	 * cap. It comes with the next night's sleep.
	 */
	public static void trainMight(ServerPlayer player, double points) {
		if (points <= 0.0 || total(player, Skills.of(player), Stat.MIGHT) >= cap(player)) {
			return;
		}
		Slept.bank(player, WAITS_WEIGHTS, "might", (float)points);
	}

	/** Slept on: {@code points} of Might from the weights. A whole point landing goes on at once, with the small fanfare. */
	private static void mightTrained(ServerPlayer player, double points) {
		double before = trained(player), after = before + points;
		player.setAttached(TRAINED_MIGHT, after);
		if ((int)Math.floor(after) > (int)Math.floor(before)) {
			attributes(player);
			Fanfare.fanfare(player, Component.translatable("message.jaymoskingdoms.stats.trained_might"),
				Component.translatable("message.jaymoskingdoms.stats.trained_might.value", value(player, Stat.MIGHT), MAX), null, MIGHT_COLOR, Fanfare.MINOR);
		}
	}

	/** If {@code player} has spent more points than they've earned (their heritage changed), the points come back. */
	public static void settle(ServerPlayer player) {
		Skills.Progress p = Skills.of(player);
		if (points(player, p) >= 0) {
			return;
		}
		Map<String, Integer> ranks = new HashMap<>(p.ranks());
		for (Stat stat : Stat.values()) {
			ranks.remove(stat.rankKey());
		}
		player.setAttached(Skills.PROGRESS, new Skills.Progress(p.xp(), Map.copyOf(ranks)));
	}

	/**
	 * (0.7.540) Scales {@code player}'s spent points from the old 0-10 to the 0-100 scale, once: a save without the
	 * {@link #SCALED_KEY} mark has each {@code stat_} rank times {@link #STEP}. Every raise sets the mark, so new points are
	 * never scaled; a respec drops the mark with the points, which is harmless (nothing is left to scale).
	 */
	static void migrate(ServerPlayer player) {
		Skills.Progress p = Skills.of(player);
		if (p.ranks().containsKey(SCALED_KEY) || spent(p) == 0) {
			return;
		}
		Map<String, Integer> ranks = new HashMap<>(p.ranks());
		for (Stat stat : Stat.values()) {
			ranks.computeIfPresent(stat.rankKey(), (k, v) -> v * STEP);
		}
		ranks.put(SCALED_KEY, 1);
		player.setAttached(Skills.PROGRESS, new Skills.Progress(p.xp(), Map.copyOf(ranks)));
	}

	private static void raise(ServerPlayer player, int ordinal, int count) {
		Stat[] all = Stat.values();
		if (ordinal < 0 || ordinal >= all.length) {
			return;
		}
		Stat stat = all[ordinal];
		migrate(player);
		Skills.Progress p = Skills.of(player);
		if (blocked(player, p, stat) != null) {
			return;
		}
		// as many as asked (a shift-click: up to SHIFT_STEP), no more than the cap and the points left allow
		int n = Math.min(Math.clamp(count, 1, SHIFT_STEP), Math.min(cap(player) - total(player, p, stat), points(player, p)));
		Map<String, Integer> ranks = new HashMap<>(p.ranks());
		ranks.merge(stat.rankKey(), n, Integer::sum);
		ranks.put(SCALED_KEY, 1);
		player.setAttached(Skills.PROGRESS, new Skills.Progress(p.xp(), Map.copyOf(ranks)));
		attributes(player);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.5F, 1.1F);
	}

	/**
	 * Takes every point {@code player} spent on attributes back for {@link #REDISTRIBUTE_FEE}, to spend again (perks stay as they
	 * are). Nothing happens if nothing is spent or the fee can't be paid; heritage, class, story and trained points aren't spent
	 * points, so they stay.
	 */
	private static void redistribute(ServerPlayer player) {
		migrate(player);
		Skills.Progress p = Skills.of(player);
		if (spent(p) == 0) {
			return;
		}
		long fee = Money.worth(REDISTRIBUTE_FEE);
		if (!Money.canPay(player, fee)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stats.redistribute.poor", Money.text(player, fee)));
			return;
		}
		Money.charge(player, fee);
		Map<String, Integer> ranks = new HashMap<>(p.ranks());
		for (Stat stat : Stat.values()) {
			ranks.remove(stat.rankKey());
		}
		player.setAttached(Skills.PROGRESS, new Skills.Progress(p.xp(), Map.copyOf(ranks)));
		attributes(player);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.5F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stats.redistribute.done", points(player, Skills.of(player))));
	}
}
