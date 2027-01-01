package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.LendAHand;
import com.jaymoskingdoms.fight.combat.Struggles;
import com.jaymoskingdoms.fight.stealth.BodyThuds;
import com.jaymoskingdoms.night.undead.PallidHollows;
import com.jaymoskingdoms.player.faith.Blessings;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.skills.FeatsTrade;
import com.jaymoskingdoms.player.skills.Litany;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.world.hunters.HunterBow;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.23) Jaymo's Kitchen (optional), for {@link Undertakers}: its corpses, reached by reflection so Kingdoms needs no
 * Kitchen jar to build or run. Without Kitchen 0.4.28 or later ({@code CorpseEntity.carryBy} and {@code throwAt}) every
 * call fails soft: nothing is a corpse.
 */
public final class KitchenCompat {
	public static final String MOD = "jaymoskitchen";
	private static final @Nullable Class<?> CORPSE;
	private static final @Nullable Method HOSTILE, CARRIER, CARRY_BY, THROW_AT;
	/** (0.5.37) For necromancers: what a corpse was, and whether it's a player's. */
	private static final @Nullable Method SOURCE_TYPE, PLAYER_CORPSE;
	/** (0.5.51) For gossip: Kitchen's {@code Butchers.gossip(ServerPlayer, Entity)}, word of a good or bad butcher. */
	private static final @Nullable Method BUTCHER_GOSSIP;
	/** (0.5.48) For golems: whether fire takes a corpse (a heavy iron one it doesn't, and can't be lifted). */
	private static final @Nullable Method BURNS;
	/**
	 * (0.7.132) For {@link Bearers} and {@link Looters} (Kitchen 0.5.9): a robber's take ({@code robBy}), whether a body has
	 * anything on it worth taking, its saved data (who it was), and who a player is carrying.
	 */
	private static final @Nullable Method ROB_BY, HAS_VALUABLES, LOOK_TAG, CARRIED_BY, SINCE_DEATH;
	/** (0.7.123) Kitchen's seasons: {@code Seasons.seasonName(Level)}, {@code dayOfYear(Level)}, {@code temperate(float)}. */
	private static final @Nullable Method SEASON_NAME, DAY_OF_YEAR, TEMPERATE;
	/** For the Unburied coming apart: Kitchen's {@code CorpseEntity.spill(Vec3)}, a body let fall turning over as it drops. */
	private static final @Nullable Method SPILL;
	/** For the flies: Kitchen's {@code CorpseEntity.decayTicks()}, how long a body has lain rotting (saved with it). */
	private static final @Nullable Method DECAY_TICKS;

	/**
	 * (Andy's stealth pick s4) Jaymo's Kitchen's corpses landing thud for those near ({@link BodyThuds}): sets Kitchen's
	 * {@code CorpseEntity.landed} listener. Without a Kitchen that has it, nothing.
	 */
	@SuppressWarnings("unchecked")
	static void hearLandings() {
		if (CORPSE == null) {
			return;
		}
		try {
			java.lang.reflect.Field field = CORPSE.getField("landed");
			java.util.function.BiConsumer<Entity, double[]> hear = (body, d) -> BodyThuds.landed(body, d[0], d.length > 1 && d[1] > 0.0);
			field.set(null, hear);
		} catch (ReflectiveOperationException | ClassCastException e) {
			JaymosKingdoms.LOGGER.info("Jaymo's Kitchen's corpses don't tell of landing (older Kitchen?): no thuds from them");
		}
	}

	static {
		Class<?> corpse = null;
		Method hostile = null, carrier = null, carryBy = null, throwAt = null;
		if (FabricLoader.getInstance().isModLoaded(MOD)) {
			try {
				corpse = Class.forName("com.jaymoskitchen.corpse.CorpseEntity");
				hostile = corpse.getMethod("isHostile");
				carrier = corpse.getMethod("carrier");
				carryBy = corpse.getMethod("carryBy", Entity.class);
				throwAt = corpse.getMethod("throwAt", Vec3.class);
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for guards to clear corpses (needs 0.4.28): {}", e.toString());
				corpse = null;
			}
		}
		CORPSE = corpse;
		HOSTILE = hostile;
		CARRIER = carrier;
		CARRY_BY = carryBy;
		THROW_AT = throwAt;
		Method sourceType = null, playerCorpse = null;
		if (corpse != null) {
			try {
				sourceType = corpse.getMethod("sourceType");
				playerCorpse = corpse.getMethod("isPlayerCorpse");
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for necromancers to raise corpses: {}", e.toString());
			}
		}
		SOURCE_TYPE = sourceType;
		PLAYER_CORPSE = playerCorpse;
		Method butcherGossip = null;
		if (corpse != null) {
			try {
				butcherGossip = Class.forName("com.jaymoskitchen.corpse.Butchers")
					.getMethod("gossip", net.minecraft.server.level.ServerPlayer.class, Entity.class);
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for gossip about butchers: {}", e.toString());
			}
		}
		BUTCHER_GOSSIP = butcherGossip;
		Method burns = null;
		if (corpse != null) {
			try {
				burns = corpse.getMethod("burns");
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for iron golems to burn corpses: {}", e.toString());
			}
		}
		BURNS = burns;
		Method robBy = null, hasValuables = null, lookTag = null, carriedBy = null, sinceDeath = null;
		if (corpse != null) {
			try {
				robBy = corpse.getMethod("robBy", Entity.class);
				hasValuables = corpse.getMethod("hasValuables");
				lookTag = corpse.getMethod("lookTag");
				carriedBy = corpse.getMethod("carriedBy", net.minecraft.world.entity.player.Player.class);
				sinceDeath = corpse.getMethod("sinceDeath");
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for the dead to be buried or robbed (needs 0.5.9): {}", e.toString());
				robBy = null;
			}
		}
		ROB_BY = robBy;
		HAS_VALUABLES = robBy == null ? null : hasValuables;
		LOOK_TAG = robBy == null ? null : lookTag;
		CARRIED_BY = robBy == null ? null : carriedBy;
		SINCE_DEATH = robBy == null ? null : sinceDeath;
		Method seasonName = null, dayOfYear = null, temperate = null;
		if (FabricLoader.getInstance().isModLoaded(MOD)) {
			try {
				Class<?> seasons = Class.forName("com.jaymoskitchen.season.Seasons");
				seasonName = seasons.getMethod("seasonName", net.minecraft.world.level.Level.class);
				dayOfYear = seasons.getMethod("dayOfYear", net.minecraft.world.level.Level.class);
				temperate = seasons.getMethod("temperate", float.class);
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for seasons (needs 0.5.6): {}", e.toString());
				seasonName = null;
			}
		}
		SEASON_NAME = seasonName;
		Method spill = null;
		if (corpse != null) {
			try {
				spill = corpse.getMethod("spill", Vec3.class);
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for the Unburied's dead to tumble out of it: {}", e.toString());
			}
		}
		SPILL = spill;
		Method decayTicks = null;
		if (corpse != null) {
			try {
				decayTicks = corpse.getMethod("decayTicks");
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old to tell how long a body has rotted; flies go by its death instead: {}", e.toString());
			}
		}
		DECAY_TICKS = decayTicks;
		DAY_OF_YEAR = dayOfYear;
		TEMPERATE = temperate;
	}

	/**
	 * (0.7.353) Andy: "obviously the stronger characters can lift with less encumberment". Kitchen 0.5.36's
	 * {@code Hauling.addBrawn}: every {@link #MIGHT_PER_BRAWN} Might is a point of brawn, and Packhorse one more, each a
	 * level off the Slowness of hauling a body (Might 10 + Packhorse lifts a cow). Without that Kitchen, nothing.
	 */
	/**
	 * Writing in blood (Kitchen's {@code BloodWriting}): villagers who see it are afraid, and guards treat it as a small
	 * crime of the forbidden arts ({@link Theft#bloodWriting}).
	 */
	static void registerBloodWriting() {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, net.minecraft.core.BlockPos> seen = Theft::bloodWriting;
			Class.forName("com.jaymoskitchen.blood.BloodWriting").getMethod("setOnWrite", java.util.function.BiConsumer.class).invoke(null, seen);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for writing in blood to be noticed: {}", e.toString());
		}
	}

	static void registerBrawn() {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			java.util.function.ToIntFunction<net.minecraft.world.entity.player.Player> brawn = player ->
				Stats.value(player, Stats.Stat.MIGHT) / MIGHT_PER_BRAWN + (Skills.rank(player, Skills.Perk.PACKHORSE) > 0 ? 1 : 0)
					+ LendAHand.brawn(player);
			Class.forName("com.jaymoskitchen.corpse.Hauling").getMethod("addBrawn", java.util.function.ToIntFunction.class).invoke(null, brawn);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for strength to ease hauling (needs 0.5.36): {}", e.toString());
		}
	}

	/**
	 * (Andy's leather pick b9) Kitchen's town butcher dresses a body you bring for a fee: {@code Butchers.setLiking}, so the
	 * better they like you (MCA hearts) the less they ask, and the less they like you the more. Without that Kitchen, nothing.
	 */
	static void registerButcherLiking() {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			java.util.function.ToIntBiFunction<net.minecraft.world.entity.npc.villager.Villager, net.minecraft.world.entity.player.Player> liking =
				(villager, player) -> player instanceof net.minecraft.server.level.ServerPlayer sp && McaCompat.isMca(villager)
					? McaCompat.heartsOf(villager, sp) : 0;
			Class.forName("com.jaymoskitchen.corpse.Butchers").getMethod("setLiking", java.util.function.ToIntBiFunction.class).invoke(null, liking);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for butchers' fees to follow liking: {}", e.toString());
		}
	}

	/**
	 * The Chef feat ({@link FeatsTrade}): Kitchen's {@code Stomach.addMealBoost}, so a Chef's meals give more health and mend them faster.
	 * Without that Kitchen, nothing.
	 */
	public static void registerChef() {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			java.util.function.ToDoubleFunction<net.minecraft.world.entity.player.Player> boost = FeatsTrade::meals;
			Class.forName("com.jaymoskitchen.stomach.Stomach").getMethod("addMealBoost", java.util.function.ToDoubleFunction.class).invoke(null, boost);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for a Chef's meals to heal more (needs addMealBoost): {}", e.toString());
		}
	}

	/**
	 * Andy (2026-12-16): "you should be able to put items back into corpse inventories". Kitchen's {@code CorpseHarness.setFits}:
	 * a body's harness takes a piece back only in its own place ({@link Harness#slotOf}; a body's places are in
	 * {@link Harness.Slot} order). Without that Kitchen, nothing.
	 */
	static void registerCorpseHarness() {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			java.util.function.BiPredicate<Integer, net.minecraft.world.item.ItemStack> fits = (place, stack) -> {
				Harness.Slot slot = Harness.slotOf(stack);
				return slot != null && slot.ordinal() == place;
			};
			Class.forName("com.jaymoskitchen.corpse.CorpseHarness").getMethod("setFits", java.util.function.BiPredicate.class).invoke(null, fits);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for harness to go back on bodies (needs CorpseHarness.setFits): {}", e.toString());
		}
	}

	/** (0.7.353) Might points to a point of hauling brawn. */
	static final int MIGHT_PER_BRAWN = 3;

	private static @Nullable Method brawn;
	private static boolean brawnLooked;

	/**
	 * Kitchen's {@code Hauling.brawn(Player)}: how strong {@code player} is (the Strength effect, size, Might, Packhorse,
	 * Z Fighters and whatever else adds to it), or -1 without Kitchen.
	 */
	public static int brawn(net.minecraft.world.entity.player.Player player) {
		if (!brawnLooked) {
			brawnLooked = true;
			if (FabricLoader.getInstance().isModLoaded(MOD)) {
				try {
					brawn = Class.forName("com.jaymoskitchen.corpse.Hauling").getMethod("brawn", net.minecraft.world.entity.player.Player.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for strong characters to shove fallen trees: {}", e.toString());
				}
			}
		}
		if (brawn == null) {
			return -1;
		}
		try {
			return (int)brawn.invoke(null, player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1;
		}
	}

	private static @Nullable Method spendWind;
	private static boolean windLooked;

	/**
	 * Kitchen's {@code Stamina.spend}: {@code cost} of {@code player}'s wind (a second's sprint is 1) spent on hard work.
	 * False, and nothing spent, if they're winded; true without Kitchen (there's no wind to run out of).
	 */
	public static boolean spendWind(net.minecraft.server.level.ServerPlayer player, float cost) {
		if (!windLooked) {
			windLooked = true;
			if (FabricLoader.getInstance().isModLoaded(MOD)) {
				try {
					spendWind = Class.forName("com.jaymoskitchen.climate.Stamina").getMethod("spend", net.minecraft.server.level.ServerPlayer.class,
						float.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for carrying logs to wind you: {}", e.toString());
				}
			}
		}
		if (spendWind == null) {
			return true;
		}
		try {
			return (boolean)spendWind.invoke(null, player, cost);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return true;
		}
	}

	/**
	 * (0.7.123) Kitchen's seasons ({@code com.jaymoskitchen.season.Seasons}): "spring", "summer", "autumn" or "winter", or
	 * null without Kitchen 0.5.6.
	 */
	public static @Nullable String season(net.minecraft.world.level.Level level) {
		return invoke(SEASON_NAME, level) instanceof String name ? name : null;
	}

	/** (0.7.123) The day of Kitchen's year (from 0; a season is 21 days), or -1 without seasons. */
	public static int dayOfYear(net.minecraft.world.level.Level level) {
		return invoke(DAY_OF_YEAR, level) instanceof Integer day ? day : -1;
	}

	/** (0.7.123) Whether a land this warm at its base has seasons (plains, forests, swamps); false without seasons. */
	public static boolean temperate(float baseTemperature) {
		return Boolean.TRUE.equals(invoke(TEMPERATE, baseTemperature));
	}

	/**
	 * (0.7.262) Jaymo's Kitchen's desserts, for the Rubber-folk's sweet tooth ({@link RubberFolk}): its tarts, pies, cakes,
	 * cobbler, brownies, brittle, jam and hot chocolate. Matched by name, so it needs no Kitchen class; false without Kitchen.
	 */
	static boolean sweet(net.minecraft.world.item.ItemStack stack) {
		if (stack.isEmpty() || !FabricLoader.getInstance().isModLoaded(MOD)) {
			return false;
		}
		net.minecraft.resources.Identifier id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
		return MOD.equals(id.getNamespace()) && SWEETS.contains(id.getPath());
	}

	/** (0.7.262) Kitchen's sweet things, by item id. */
	private static final java.util.Set<String> SWEETS = java.util.Set.of("apple_tart", "white_apple_tart", "strawberry_tart", "lemon_tart", "sweet_berry_pie",
		"peach_cobbler", "carrot_cake", "brownie", "peanut_brittle", "berry_jam", "hot_chocolate", "fruit_salad", "sky_fruit_salad", "lemonade");

	private static @Nullable Object invoke(@Nullable Method method, Object arg) {
		if (method == null) {
			return null;
		}
		try {
			return method.invoke(null, arg);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen seasons call failed: {}", e.toString());
			return null;
		}
	}

	/** Kitchen's freshness clock: {@code Freshness.today(Level)} and {@code left(ItemStack, long)}, looked up the first time. */
	private static @Nullable Method FRESH_TODAY, FRESH_LEFT;
	private static boolean freshLooked;

	/**
	 * How fresh Kitchen's freshness clock says {@code stack} still is, 1 (just made) to 0 (about to turn), or -1 if it
	 * isn't dated (not perishable, never carried, or no Kitchen).
	 */
	static float freshness(net.minecraft.world.level.Level level, net.minecraft.world.item.ItemStack stack) {
		if (!freshLooked) {
			freshLooked = true;
			if (FabricLoader.getInstance().isModLoaded(MOD)) {
				try {
					Class<?> fresh = Class.forName("com.jaymoskitchen.fresh.Freshness");
					FRESH_TODAY = fresh.getMethod("today", net.minecraft.world.level.Level.class);
					FRESH_LEFT = fresh.getMethod("left", net.minecraft.world.item.ItemStack.class, long.class);
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.debug("Kitchen freshness not found: {}", e.toString());
				}
			}
		}
		if (FRESH_TODAY == null || FRESH_LEFT == null) {
			return -1.0F;
		}
		try {
			return (Float)FRESH_LEFT.invoke(null, stack, (Long)FRESH_TODAY.invoke(null, level));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1.0F;
		}
	}

	private KitchenCompat() {
	}

	/** (0.5.52) Tells Kitchen who's experienced with butchering: anyone with a rank of Forager, the first Survival perk. */
	public static void skills() {
		if (CORPSE == null) {
			return;
		}
		try {
			Class.forName("com.jaymoskitchen.corpse.Butchers").getMethod("setExperienced", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) player -> Skills.rank(player, Skills.Perk.FORAGER) > 0);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old to know who's experienced with butchering (needs 0.4.32): {}", e.toString());
		}
		// (0.7.509) the Green Huntsman: Clean Cuts gives a hung carcass more, and finishing one is his kind of deed (Kitchen's Hanging hooks)
		try {
			Class<?> hanging = Class.forName("com.jaymoskitchen.corpse.Hanging");
			hanging.getMethod("addExtraCuts", java.util.function.ToIntFunction.class)
				.invoke(null, (java.util.function.ToIntFunction<net.minecraft.world.entity.player.Player>) player ->
					Patrons.blessed(player, Patron.GREEN_HUNTSMAN, 2) ? Blessings.CLEAN_CUTS_EXTRA : 0);
			// (class trees) Field Dressing: a Ranger's own kill gives one more round
			hanging.getMethod("addExtraCuts", java.util.function.ToIntFunction.class)
				.invoke(null, (java.util.function.ToIntFunction<net.minecraft.world.entity.player.Player>) RogueExtras::dressing);
			hanging.getMethod("addOnDone", java.util.function.BiConsumer.class)
				.invoke(null, (java.util.function.BiConsumer<net.minecraft.world.entity.player.Player, net.minecraft.world.entity.Entity>) (player, carcass) ->
					Patrons.deed(player, Patron.GREEN_HUNTSMAN, Patrons.DEED_SMALL, "carcass"));
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for the Green Huntsman's meat hook blessings (needs 0.5.57): {}", e.toString());
		}
		// Butcher's Hand: without a rank Kitchen's meat hook can't be worked; it skins faster for more, and at the last saves what a rough death spoiled
		try {
			Class.forName("com.jaymoskitchen.corpse.Hanging").getMethod("setButcherSkill", java.util.function.ToIntFunction.class)
				.invoke(null, (java.util.function.ToIntFunction<net.minecraft.world.entity.player.Player>) player ->
					Skills.rank(player, Skills.Perk.BUTCHERS_HAND));
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for Butcher's Hand (needs clean kills and skinning pulls): {}", e.toString());
		}
		HunterBow.kitchenHooks();
		// a desert robe and headscarf together keep the sun off like shade
		ClimateWear.kitchenHooks();
		// a butcher's work on the town's carcasses (on the meat hook) goes into their town's stores
		try {
			Class.forName("com.jaymoskitchen.corpse.Butchers").getMethod("setStock", java.util.function.BiFunction.class)
				.invoke(null, (java.util.function.BiFunction<net.minecraft.world.entity.npc.villager.Villager, net.minecraft.world.item.ItemStack,
					net.minecraft.world.item.ItemStack>) (butcher, stack) -> {
					if (!(butcher.level() instanceof net.minecraft.server.level.ServerLevel level)) {
						return stack;
					}
					Faction f = Factions.around(level.getServer(), level, butcher.blockPosition(), Economy.POPULATION_RANGE);
					return f == null || f.fallen() ? stack : Storage.put(level, f, stack);
				});
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for butchers to work the town's carcasses: {}", e.toString());
		}
		// (0.7.123) winter's cold doesn't touch a Frostborn
		if (SEASON_NAME != null) {
			try {
				Class.forName("com.jaymoskitchen.season.WinterCold").getMethod("setColdProof", java.util.function.Predicate.class)
					.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) player -> Heritage.is(player, Heritage.Kind.FROSTBORN));
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for Frostborn to shrug off winter: {}", e.toString());
			}
		}
		// (0.7.200) Kitchen's body heat: an Emberborn shrugs off the heat, and blizzards and sandstorms reach the body;
		// (0.7.500, Andy: "the reptile beastfolk should be cold blooded, therefore not overheating in the sun") so does anyone
		// cold-blooded (the Serpen): they bask, the sun and heat never build to overheating; the cold slowing them stays their flaw
		try {
			Class<?> bodyHeat = Class.forName("com.jaymoskitchen.climate.BodyHeat");
			bodyHeat.getMethod("setHeatProof", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) player -> Heritage.is(player, Heritage.Kind.EMBERBORN)
					|| HeritageKits.coldBlooded(player));
			bodyHeat.getMethod("addWeather", java.util.function.ToDoubleFunction.class)
				.invoke(null, (java.util.function.ToDoubleFunction<net.minecraft.server.level.ServerPlayer>) com.jaymoskingdoms.disasters.Calamities::bodyHeat);
			bodyHeat.getMethod("addWeather", java.util.function.ToDoubleFunction.class)
				.invoke(null, (java.util.function.ToDoubleFunction<net.minecraft.server.level.ServerPlayer>) com.jaymoskingdoms.disasters.Downpours::bodyHeat);
			// a warmed or chilled dish keeps the body so for a while, and a dome of force keeps the weather off it
			bodyHeat.getMethod("addWeather", java.util.function.ToDoubleFunction.class)
				.invoke(null, (java.util.function.ToDoubleFunction<net.minecraft.server.level.ServerPlayer>) Cantrips::bodyHeat);
			// the Frost Titan's breath and Absolute Zero chill the body
			bodyHeat.getMethod("addWeather", java.util.function.ToDoubleFunction.class)
				.invoke(null, (java.util.function.ToDoubleFunction<net.minecraft.server.level.ServerPlayer>) com.jaymoskingdoms.titans.FrostTitan::bodyHeat);
			bodyHeat.getMethod("addTemperate", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) CampSpells::domed);
			// (Andy 2026-12-16) held high over the world while the character is made: the thin air's cold never reaches the
			// body, so it doesn't shiver (and the story's figure, which is that body, doesn't either)
			bodyHeat.getMethod("addTemperate", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) player ->
					player instanceof net.minecraft.server.level.ServerPlayer held && StoryStasis.holding(held));
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for body heat (needs 0.5.25): {}", e.toString());
		}
		// furs, cloaks and hoods worn in the harness keep the cold off, turbans keep the sun off
		try {
			Class<?> bodyHeat = Class.forName("com.jaymoskitchen.climate.BodyHeat");
			java.lang.reflect.Method addWorn = bodyHeat.getMethod("addWorn", boolean.class, java.util.function.ToDoubleFunction.class);
			addWorn.invoke(null, true, (java.util.function.ToDoubleFunction<net.minecraft.world.entity.player.Player>) HarnessWarmth::warm);
			addWorn.invoke(null, false, (java.util.function.ToDoubleFunction<net.minecraft.world.entity.player.Player>) HarnessWarmth::cool);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for harness warmth: {}", e.toString());
		}
		// (Andy's armour-warmth picks) which part of the body each harness place covers and its layer, for steel's bite in the
		// cold and the air trapped between layers; plate lined with fur or quilting doesn't bite
		try {
			Class<?> kinds = Class.forName("com.jaymoskitchen.climate.ArmourKinds");
			kinds.getMethod("addLayers", java.util.function.Function.class)
				.invoke(null, (java.util.function.Function<net.minecraft.world.entity.player.Player, java.util.List<Object[]>>) HarnessWarmth::layers);
			kinds.getMethod("addKindOf", java.util.function.Function.class)
				.invoke(null, (java.util.function.Function<net.minecraft.world.item.ItemStack, String>) HarnessWarmth::kindOf);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for what armour is made of: {}", e.toString());
		}
		// a rickshaw's hood and a carriage's roof keep the sun off the rider; a wind dragon is no warm-blooded mount
		try {
			Class<?> bodyHeat = Class.forName("com.jaymoskitchen.climate.BodyHeat");
			bodyHeat.getMethod("addShade", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) WagonShade::canopy);
			bodyHeat.getMethod("addColdMount", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<Entity>) WagonShade::coldMount);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for shade under a canopy or warm mounts: {}", e.toString());
		}
		// snow play: a player swallowed by a snowball or frozen in ice fights out by the struggle bar, and a hand-sized ball
		// thrown at townsfolk is only a splat
		try {
			Class<?> snow = Class.forName("com.jaymoskitchen.snow.SnowHooks");
			java.lang.reflect.Method heave = snow.getMethod("heave", net.minecraft.server.level.ServerPlayer.class);
			snow.getMethod("setStruggle", java.util.function.BiConsumer.class)
				.invoke(null, (java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, int[]>) (player, at) -> {
					Struggles.Kind kind = at[0] == 0 ? Struggles.Kind.SWALLOWED : Struggles.Kind.HELD;
					if (at[2] <= 0) {
						Struggles.hide(player, kind);
					} else {
						Struggles.show(player, kind, at[1], at[2]);
					}
				});
			Struggles.add((player, now) -> {
				try {
					return (boolean) heave.invoke(null, player);
				} catch (ReflectiveOperationException e) {
					return false;
				}
			});
			snow.getMethod("setPlay", java.util.function.BiPredicate.class)
				.invoke(null, (java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.LivingEntity>) Splatted::soft);
			// a giant ball coming down a snowy slope brings the slope with it, and companions by its thrower help them lift
			snow.getMethod("setAvalanche", java.util.function.BiPredicate.class)
				.invoke(null, (java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, net.minecraft.world.phys.Vec3>) com.jaymoskingdoms.disasters.Avalanches::loose);
			// and Cryokinesis brings one down by itself, past its own side
			java.lang.reflect.Method spares = snow.getMethod("spares", net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.entity.LivingEntity.class);
			snow.getMethod("setSlope", java.util.function.Predicate.class).invoke(null, (java.util.function.Predicate<Object[]>) asked -> {
				var by = (net.minecraft.server.level.ServerPlayer) asked[0];
				return com.jaymoskingdoms.disasters.Avalanches.loosen(by, (boolean) asked[1], (int) asked[2], body -> {
					try {
						return (boolean) spares.invoke(null, by, body);
					} catch (ReflectiveOperationException e) {
						return false;
					}
				});
			});
			snow.getMethod("setHelpers", java.util.function.ToIntFunction.class)
				.invoke(null, (java.util.function.ToIntFunction<net.minecraft.world.entity.player.Player>) Followers::lifters);
			// townsfolk's snowball fights, their children's snowmen and angels, the Midwinter games
			SnowBridge.init(snow);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for snow play: {}", e.toString());
		}
		// two sharing a bed keep each other warm (SharedBeds)
		try {
			Class.forName("com.jaymoskitchen.climate.BodyHeat").getMethod("addHuddled", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) SharedBeds::huddled);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for warm shared beds: {}", e.toString());
		}
		// (0.7.477) an Emberborn drinks fire and lava, and water only hisses on their tongue
		try {
			Class.forName("com.jaymoskitchen.climate.Thirst").getMethod("setFireDrinker", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) player -> Heritage.is(player, Heritage.Kind.EMBERBORN));
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for Emberborn to drink fire (needs 0.5.48): {}", e.toString());
		}
		// (0.7.637, Andy: "the rotten meat eating skill should let you drink water from wherever too") Iron Stomach takes
		// dirty water as well as rotten flesh: a river, swamp or puddle never turns the stomach
		try {
			Class.forName("com.jaymoskitchen.climate.Thirst").getMethod("setIronGut", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) player -> Skills.of(player).rank(Skills.Perk.IRON_STOMACH) > 0);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for Iron Stomach to drink dirty water (needs 0.5.80): {}", e.toString());
		}
		// a Pallid never thirsts (PallidHollows)
		try {
			Class.forName("com.jaymoskitchen.climate.Thirst").getMethod("setUnthirsting", java.util.function.Predicate.class)
				.invoke(null, (java.util.function.Predicate<net.minecraft.world.entity.player.Player>) p -> PallidHollows.is(p) || Swarms.is(p));
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for the Pallid's thirst to stay off: {}", e.toString());
		}
	}

	/**
	 * (0.7.594) {@code player} drinks {@code water} of clean water (Kitchen's {@code Thirst.drink}); false without Kitchen,
	 * or for one who drinks fire, not water (an Emberborn).
	 */
	public static boolean drink(net.minecraft.server.level.ServerPlayer player, int water) {
		try {
			Class<?> thirst = Class.forName("com.jaymoskitchen.climate.Thirst");
			if ((boolean)thirst.getMethod("fireDrinker", net.minecraft.world.entity.player.Player.class).invoke(null, player)) {
				return false;
			}
			thirst.getMethod("drink", net.minecraft.server.level.ServerPlayer.class, int.class, boolean.class, float.class)
				.invoke(null, player, water, true, 0.0F);
			return true;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return false;
		}
	}

	/** {@code player}'s water (Kitchen's thirst, of 20); a full 20 without Kitchen. */
	static int water(net.minecraft.world.entity.player.Player player) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return 20;
		}
		try {
			return (int) Class.forName("com.jaymoskitchen.climate.Thirst").getMethod("water", net.minecraft.world.entity.player.Player.class)
				.invoke(null, player);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return 20;
		}
	}

	/** Whether {@code player} drinks fire, not water (Kitchen's Emberborn hook); false without Kitchen. */
	static boolean fireDrinker(net.minecraft.world.entity.player.Player player) {
		try {
			return (boolean) Class.forName("com.jaymoskitchen.climate.Thirst").getMethod("fireDrinker", net.minecraft.world.entity.player.Player.class)
				.invoke(null, player);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return false;
		}
	}

	/** Whether {@code stack} is one of Kitchen's waterskins (any tier, full or empty). */
	static boolean waterskin(net.minecraft.world.item.ItemStack stack) {
		return !stack.isEmpty() && stack.getItem().getClass().getName().equals("com.jaymoskitchen.climate.WaterskinItem");
	}

	/** The sips left in a Kitchen waterskin (the first part of its {@code jaymoskitchen:waterskin_water}); 0 if none or not one. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	static int waterskinSips(net.minecraft.world.item.ItemStack stack) {
		if (!waterskin(stack)) {
			return 0;
		}
		try {
			net.minecraft.core.component.DataComponentType type = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE
				.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, "waterskin_water"));
			Object water = type == null ? null : stack.get(type);
			if (water == null) {
				return 0;
			}
			Object sips = water.getClass().getRecordComponents()[0].getAccessor().invoke(water);
			return sips instanceof Integer n ? n : 0;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	/** Whether {@code stack} is one of Kitchen's bowls of water, boiled or not. */
	static boolean waterBowl(net.minecraft.world.item.ItemStack stack) {
		net.minecraft.resources.Identifier id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.getNamespace().equals(MOD) && (id.getPath().equals("water_bowl") || id.getPath().equals("clean_water_bowl"));
	}

	/** Whether {@code stack} is a bottle of Kitchen's clean (boiled) water. */
	static boolean cleanWater(net.minecraft.world.item.ItemStack stack) {
		return !stack.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())
			.equals(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, "clean_water"));
	}

	/**
	 * A villager's own leather waterskin, filled with clean water (Kitchen's {@code WaterskinItem.Water(sips, clean)});
	 * empty without Kitchen.
	 */
	static net.minecraft.world.item.ItemStack filledWaterskin() {
		return filledWaterskin("waterskin_leather");
	}

	/** The same for any of Kitchen's water carriers, by id ({@code waterskin_iron}, {@code clay_jug}, {@code bladder_flask}...). */
	@SuppressWarnings({"unchecked", "rawtypes"})
	static net.minecraft.world.item.ItemStack filledWaterskin(String kind) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
		try {
			net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM
				.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, kind));
			net.minecraft.core.component.DataComponentType type = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE
				.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, "waterskin_water"));
			if (item == null || type == null || item == net.minecraft.world.item.Items.AIR) {
				return net.minecraft.world.item.ItemStack.EMPTY;
			}
			net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item);
			int sips = (int) item.getClass().getMethod("maxSips").invoke(item);
			Object water = Class.forName("com.jaymoskitchen.climate.WaterskinItem$Water").getConstructor(int.class, boolean.class).newInstance(sips, true);
			stack.set(type, water);
			return stack;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen's waterskin couldn't be made: {}", e.toString());
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** (0.7.312) Any Kitchen corpse. */
	public static boolean isCorpse(Entity entity) {
		return CORPSE != null && CORPSE.isInstance(entity);
	}

	/** (0.7.312) Kitchen's {@code Corpses.leavesCorpse(LivingEntity)} and {@code spawnCorpse(LivingEntity, List)}, for a Rubber-folk's swallow. */
	private static @Nullable Method leavesCorpse, spawnCorpse;
	private static boolean lookedForSpawn;

	/**
	 * (0.7.312) Lays down the body {@code mob} would leave if it died now (nothing it carried in it), and returns it; null
	 * if it would leave none, or without Kitchen.
	 */
	public static @Nullable Entity corpseOf(net.minecraft.world.entity.LivingEntity mob) {
		if (!lookedForSpawn) {
			lookedForSpawn = true;
			if (CORPSE != null) {
				try {
					Class<?> corpses = Class.forName("com.jaymoskitchen.corpse.Corpses");
					leavesCorpse = corpses.getMethod("leavesCorpse", net.minecraft.world.entity.LivingEntity.class);
					spawnCorpse = corpses.getMethod("spawnCorpse", net.minecraft.world.entity.LivingEntity.class, java.util.List.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for a Rubber-folk's swallow to leave a body: {}", e.toString());
				}
			}
		}
		if (leavesCorpse == null || spawnCorpse == null || !(mob.level() instanceof net.minecraft.server.level.ServerLevel level)) {
			return null;
		}
		try {
			if (!Boolean.TRUE.equals(leavesCorpse.invoke(null, mob))) {
				return null;
			}
			java.util.Set<java.util.UUID> before = new java.util.HashSet<>();
			net.minecraft.world.phys.AABB around = mob.getBoundingBox().inflate(1.5);
			for (Entity e : level.getEntities((Entity)null, around, KitchenCompat::isCorpse)) {
				before.add(e.getUUID());
			}
			spawnCorpse.invoke(null, mob, java.util.List.of());
			for (Entity e : level.getEntities((Entity)null, around, KitchenCompat::isCorpse)) {
				if (!before.contains(e.getUUID())) {
					return e;
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen couldn't lay down a swallowed body", e);
		}
		return null;
	}

	/** Kitchen's rice plant (it stands in one block of water over mud or dirt), or null without Kitchen. */
	static net.minecraft.world.level.block.@Nullable Block riceCrop() {
		net.minecraft.world.level.block.Block rice = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(
			net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "rice"));
		return rice == net.minecraft.world.level.block.Blocks.AIR ? null : rice;
	}

	/** (Village mods patch 5) Kitchen's dish {@code id} (a {@code Dish}'s id), or null without Kitchen or without that dish. */
	static net.minecraft.world.item.@Nullable Item dish(String id) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return null;
		}
		return net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(
			net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, id)).orElse(null);
	}

	/** Kitchen's fish barrel for a fishery or a market stall, or a plain barrel without Kitchen. */
	static net.minecraft.world.level.block.state.BlockState fishBarrel() {
		net.minecraft.world.level.block.Block barrel = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(
			net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "fish_barrel"));
		return (barrel == net.minecraft.world.level.block.Blocks.AIR ? net.minecraft.world.level.block.Blocks.BARREL : barrel).defaultBlockState();
	}

	/** One of Kitchen's blocks by id, or null without Kitchen or without that block. */
	static net.minecraft.world.level.block.@Nullable Block block(String path) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return null;
		}
		return net.minecraft.core.registries.BuiltInRegistries.BLOCK
			.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, path)).orElse(null);
	}

	/** Kitchen's iron wok (Wok & Bowl), or null without Kitchen. */
	static net.minecraft.world.level.block.state.@Nullable BlockState wok() {
		net.minecraft.world.level.block.Block wok = block("wok");
		return wok == null ? null : wok.defaultBlockState();
	}

	/** Kitchen's bamboo steamer stacked {@code baskets} high (1 to 3), or null without Kitchen. */
	static net.minecraft.world.level.block.state.@Nullable BlockState steamer(int baskets) {
		net.minecraft.world.level.block.Block steamer = block("bamboo_steamer");
		if (steamer == null) {
			return null;
		}
		net.minecraft.world.level.block.state.BlockState st = steamer.defaultBlockState();
		for (net.minecraft.world.level.block.state.properties.Property<?> p : st.getProperties()) {
			if (p.getName().equals("baskets") && p instanceof net.minecraft.world.level.block.state.properties.IntegerProperty ints) {
				return st.setValue(ints, Math.clamp(baskets, 1, 3));
			}
		}
		return st;
	}

	/** Kitchen's floor cushion in {@code color}, or null without Kitchen. */
	static net.minecraft.world.level.block.state.@Nullable BlockState cushion(net.minecraft.world.item.DyeColor color) {
		net.minecraft.world.level.block.Block cushion = block(color.getName() + "_floor_cushion");
		return cushion == null ? null : cushion.defaultBlockState();
	}

	/** Kitchen's sticky rice plant (it stands in water like rice), or null without Kitchen. */
	static net.minecraft.world.level.block.@Nullable Block stickyRiceCrop() {
		return block("sticky_rice_crop");
	}

	/** Kitchen's year is 84 days (21 to a season, 7 to each early, mid and late part); late autumn is days 56 to 62, late winter 77 to 83. */
	private static final int LATE_AUTUMN_FIRST = 56, LATE_AUTUMN_LAST = 62, LATE_WINTER_FIRST = 77;

	/** Late autumn, the harvest in; false without Kitchen's seasons. The wicked harvest's altar answers only then. */
	public static boolean lateAutumn(net.minecraft.world.level.Level level) {
		int day = dayOfYear(level);
		return day >= LATE_AUTUMN_FIRST && day <= LATE_AUTUMN_LAST;
	}

	/** Late winter, days 77 to 83, when the stags shed their antlers; false without Kitchen's seasons. */
	public static boolean lateWinter(net.minecraft.world.level.Level level) {
		return dayOfYear(level) >= LATE_WINTER_FIRST;
	}

	private static @Nullable Method crowGuard;
	private static boolean crowGuardLooked;

	/**
	 * Whether one of Kitchen's scarecrows (a carved pumpkin on its head) stands within 16 blocks of {@code crop} and so
	 * keeps crows off it ({@code Scarecrows.guardedFromCrows}); false without Kitchen.
	 */
	public static boolean guardedFromCrows(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos crop) {
		if (!crowGuardLooked) {
			crowGuardLooked = true;
			if (FabricLoader.getInstance().isModLoaded(MOD)) {
				try {
					crowGuard = Class.forName("com.jaymoskitchen.farmwater.Scarecrows").getMethod("guardedFromCrows",
						net.minecraft.world.level.Level.class, net.minecraft.core.BlockPos.class);
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for scarecrows to keep crows off: {}", e.toString());
				}
			}
		}
		if (crowGuard == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(crowGuard.invoke(null, level, crop));
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen scarecrow call failed: {}", e.toString());
			return false;
		}
	}

	/** One of Kitchen's items by id (its rotten pumpkin, the Spark of the Harvest), or null without Kitchen or without that item. */
	public static net.minecraft.world.item.@Nullable Item item(String path) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return null;
		}
		return net.minecraft.core.registries.BuiltInRegistries.ITEM
			.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, path)).orElse(null);
	}

	/** Kitchen is here, and new enough. */
	public static boolean loaded() {
		return CORPSE != null;
	}

	/** Kitchen's corpses exist in this game (the hunger curse feeds on them, and on fresh kills without them). */
	public static boolean corpsesExist() {
		return CORPSE != null;
	}

	/** The free corpse (never a player's) nearest {@code at} within {@code range} blocks, or null; always null without Kitchen. */
	public static @Nullable Entity freeCorpseNear(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, double range) {
		if (CORPSE == null) {
			return null;
		}
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		for (Entity e : level.getEntities((Entity)null, new net.minecraft.world.phys.AABB(at, at).inflate(range), KitchenCompat::isFreeCorpse)) {
			double d = e.position().distanceToSqr(at);
			if (d < bestD && !isPlayerCorpse(e)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	/**
	 * Andy: "if they wear it, they have to cut it". The head of player {@code owner}'s body, lying within {@code range} of
	 * {@code at}, is cut off and taken (the body is drawn without it, and what it wore on it falls off; nothing is left
	 * lying). False if there's no such body with its head still on, or without Kitchen.
	 */
	static boolean cutHead(net.minecraft.server.level.ServerLevel level, Vec3 at, double range, String owner) {
		if (CORPSE == null) {
			return false;
		}
		for (Entity e : level.getEntities((Entity)null, new net.minecraft.world.phys.AABB(at, at).inflate(range),
			e -> CORPSE.isInstance(e) && !e.isRemoved() && owner.equals(corpseOwner(e)))) {
			try {
				int missing = (int)CORPSE.getMethod("missing").invoke(e);
				if ((missing & 1) == 0) {
					// (bit 1: the head)
					CORPSE.getMethod("setMissing", int.class).invoke(e, missing | 1);
					return true;
				}
			} catch (ReflectiveOperationException | RuntimeException ex) {
				JaymosKingdoms.LOGGER.debug("Kitchen cutHead failed: {}", ex.toString());
				return false;
			}
		}
		return false;
	}

	/** Whether {@code corpse} still has its head on (Kitchen's {@code CorpseEntity.missing()}, bit 1); false for anything else. */
	public static boolean headOn(Entity corpse) {
		if (CORPSE == null || !CORPSE.isInstance(corpse)) {
			return false;
		}
		try {
			return ((int)CORPSE.getMethod("missing").invoke(corpse) & 1) == 0;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * The unburied dead within {@code range} of {@code at}: free corpses of people and monsters (not animals, never a
	 * player's). Empty without Kitchen.
	 */
	public static java.util.List<Entity> fallenNear(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, double range) {
		if (CORPSE == null) {
			return java.util.List.of();
		}
		return level.getEntities((Entity)null, new net.minecraft.world.phys.AABB(at, at).inflate(range), e -> {
			// (class trees) a body the rites were read over never rises
			if (!isFreeCorpse(e) || isPlayerCorpse(e) || e.entityTags().contains(Litany.RITES_TAG)) {
				return false;
			}
			net.minecraft.world.entity.EntityType<?> was = sourceType(e);
			return was != null && (was.getCategory() == net.minecraft.world.entity.MobCategory.MONSTER || was.getCategory() == net.minecraft.world.entity.MobCategory.MISC);
		});
	}

	/** How much of a whole body is lost with its head, and with each arm or leg; the least that's left of one. */
	static final float HEAD_SHARE = 0.2F, LIMB_SHARE = 0.15F, LEAST_WHOLE = 0.2F;
	private static @Nullable Method missingParts;
	private static boolean lookedForMissing;

	/**
	 * Andy: "headless bodies with no limbs or legs still count, it just requires more if the body isnt complete." How
	 * much of a whole body this corpse still is: 1 with everything on, less a share for its head and each arm and leg
	 * lost before it died (Kitchen's {@code CorpseEntity.missing()}), at least {@link #LEAST_WHOLE}.
	 */
	public static float wholeness(Entity corpse) {
		if (!lookedForMissing) {
			lookedForMissing = true;
			if (CORPSE != null) {
				try {
					missingParts = CORPSE.getMethod("missing");
				} catch (ReflectiveOperationException e) {
					missingParts = null;
				}
			}
		}
		if (!(call(missingParts, corpse) instanceof Integer mask)) {
			return 1.0F;
		}
		float whole = 1.0F - ((mask & 1) != 0 ? HEAD_SHARE : 0.0F) - Integer.bitCount(mask & 30) * LIMB_SHARE;
		return Math.max(LEAST_WHOLE, whole);
	}

	/** Kitchen's {@code CorpseEntity.ragdollRig()}, and its {@code RagdollRig}'s {@code shape} and standing {@code height}. */
	private static @Nullable Method ragdollRig;
	private static java.lang.reflect.@Nullable Field rigShape, rigHeight;
	private static boolean lookedForRig;
	/** A grown man's height (blocks): a body this tall is one man's worth of the dead. */
	static final float MAN_HEIGHT = 1.8F;
	/** The most one body counts for, however big it was (a giant's). */
	static final float MOST_MEN = 4.0F;
	/** What is never taken into the Unburied, though Kitchen lays it out like a person (creepers, golems, the creaking). */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> NOT_UNBURIED = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.ENTITY_TYPE, JaymosKingdoms.id("not_unburied"));

	/**
	 * Andy: "the unburied should only be made from humanoids", one "made from maggots ... barely had enough mass to
	 * conglomerate into a human size". How many grown men's worth of the dead {@code corpse} is: 0 unless it was built like
	 * a person (Kitchen lays it out as a humanoid: people, zombies, skeletons, illagers, piglins and the like, not bugs, beasts
	 * or spiders, nor {@link #NOT_UNBURIED}); else its bulk against a man's (its standing height over {@link #MAN_HEIGHT},
	 * cubed: a child or a baby zombie an eighth, a goblin a third or so), times as much of it as is left
	 * ({@link #wholeness}), at most {@link #MOST_MEN}.
	 */
	public static float men(Entity corpse) {
		if (!lookedForRig) {
			lookedForRig = true;
			if (CORPSE != null) {
				try {
					ragdollRig = CORPSE.getMethod("ragdollRig");
					Class<?> rig = ragdollRig.getReturnType();
					rigShape = rig.getField("shape");
					rigHeight = rig.getField("height");
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old to tell what the dead were built like: {}", e.toString());
					ragdollRig = null;
				}
			}
		}
		net.minecraft.world.entity.EntityType<?> was = sourceType(corpse);
		if (was == null || was.builtInRegistryHolder().is(NOT_UNBURIED) || ragdollRig == null || rigShape == null || rigHeight == null) {
			return 0.0F;
		}
		Object rig = call(ragdollRig, corpse);
		if (rig == null) {
			return 0.0F;
		}
		try {
			if (!(rigShape.get(rig) instanceof Enum<?> shape) || !"HUMANOID".equals(shape.name())) {
				return 0.0F;
			}
			float tall = rigHeight.getFloat(rig) / MAN_HEIGHT;
			return Math.min(MOST_MEN, tall * tall * tall) * wholeness(corpse);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0.0F;
		}
	}

	/** Kitchen's {@code CorpseEntity.jolt(boolean)}. */
	private static @Nullable Method joltBody;
	private static boolean lookedForJolt;

	/** The body {@code corpse} jolts where it lies (hard: as an axe blow does), drawn and in its ragdoll. */
	public static void jolt(Entity corpse, boolean hard) {
		if (!lookedForJolt) {
			lookedForJolt = true;
			if (CORPSE != null) {
				try {
					joltBody = CORPSE.getMethod("jolt", boolean.class);
				} catch (ReflectiveOperationException e) {
					joltBody = null;
				}
			}
		}
		call(joltBody, corpse, hard);
	}

	/** Whether the body {@code corpse} still wears any armour (helmet, chest, legs or boots). */
	public static boolean armoured(Entity corpse) {
		net.minecraft.nbt.CompoundTag look = lookTag(corpse);
		if (look == null) {
			return false;
		}
		net.minecraft.nbt.CompoundTag gear = look.getCompoundOrEmpty("equipment");
		return gear.contains("head") || gear.contains("chest") || gear.contains("legs") || gear.contains("feet");
	}

	/** (0.7.132) Kitchen is new enough for {@link Bearers} and {@link Looters} (0.5.9). */
	static boolean burials() {
		return ROB_BY != null;
	}

	/** (0.7.132) Any Kitchen corpse, lying free: nobody carrying it, not in a cart or on a horse. */
	public static boolean isFreeCorpse(Entity entity) {
		return CORPSE != null && CORPSE.isInstance(entity) && !entity.isRemoved() && !entity.isPassenger() && call(CARRIER, entity) == null;
	}

	/** (0.7.132) A player's body (never buried, burned or robbed: their things stay theirs). */
	private static @Nullable Method keepWith;
	private static boolean keepWithLooked;

	/**
	 * Kitchen's {@code PlayerCorpses.keepWith}: a player who just died keeps {@code stack} on their body, worn on
	 * {@code parts} (shed with any of them it lacks). False (drop it yourself) without Kitchen or a body to hold it.
	 */
	public static boolean keepOnBody(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack stack, int parts) {
		if (!keepWithLooked) {
			keepWithLooked = true;
			if (CORPSE != null) {
				try {
					keepWith = Class.forName("com.jaymoskitchen.corpse.PlayerCorpses").getMethod("keepWith",
						net.minecraft.server.level.ServerPlayer.class, net.minecraft.world.item.ItemStack.class, int.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					keepWith = null;
				}
			}
		}
		if (keepWith == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(keepWith.invoke(null, player, stack, parts));
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen keepWith failed: {}", e.toString());
			return false;
		}
	}

	public static boolean isPlayerCorpse(Entity corpse) {
		return Boolean.TRUE.equals(call(PLAYER_CORPSE, corpse));
	}

	/** A player's body gets up now as the zombie wearing their face, with what was left on it (the body is gone); null if it can't. */
	public static net.minecraft.world.entity.@Nullable Mob riseNow(Entity corpse, net.minecraft.server.level.ServerLevel level) {
		if (CORPSE == null || !CORPSE.isInstance(corpse)) {
			return null;
		}
		try {
			return CORPSE.getMethod("riseNow", net.minecraft.server.level.ServerLevel.class).invoke(corpse, level) instanceof net.minecraft.world.entity.Mob m ? m : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen riseNow failed: {}", e.toString());
			return null;
		}
	}

	/** Kitchen's {@code CorpseEntity.twitch()}: the body twitches where it lies, a limb jerking. Nothing without Kitchen. */
	public static void twitch(Entity corpse) {
		if (CORPSE == null || !CORPSE.isInstance(corpse)) {
			return;
		}
		try {
			CORPSE.getMethod("twitch").invoke(corpse);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen twitch failed: {}", e.toString());
		}
	}

	/** A body the Reaper can raise: any a necromancer can ({@link #isRaisableCorpse}), and a player's too. */
	public static boolean isReapableCorpse(Entity entity) {
		return isRaisableCorpse(entity) || CORPSE != null && CORPSE.isInstance(entity) && !entity.isRemoved() && !entity.isPassenger()
			&& call(CARRIER, entity) == null && isPlayerCorpse(entity) && !BodyKeeping.isPreserved(entity)
			&& !entity.entityTags().contains(Litany.RITES_TAG);
	}

	/** (0.7.132) Something on the body worth a robber's while (unsearched pockets, or gear still on it). */
	static boolean hasValuables(Entity corpse) {
		return Boolean.TRUE.equals(call(HAS_VALUABLES, corpse));
	}

	/** A player's corpse's owner (their UUID as text), or null (not a corpse, or Kitchen too old). */
	public static @Nullable String corpseOwner(Entity corpse) {
		if (CORPSE == null || !CORPSE.isInstance(corpse)) {
			return null;
		}
		try {
			return CORPSE.getMethod("ownerId").invoke(corpse) instanceof String s ? s : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** {@link Mourning}: a companion takes up a player's body to bury it, and what it carried with it (to lay in the grave). */
	static java.util.List<net.minecraft.world.item.ItemStack> robCorpse(Entity corpse, Entity by) {
		return robBy(corpse, by);
	}

	/** (0.7.132) {@code robber} strips the body of what it carries and wears; what was taken (empty if nothing). */
	@SuppressWarnings("unchecked")
	static java.util.List<net.minecraft.world.item.ItemStack> robBy(Entity corpse, Entity robber) {
		return call(ROB_BY, corpse, robber) instanceof java.util.List<?> list ? (java.util.List<net.minecraft.world.item.ItemStack>)list : java.util.List.of();
	}

	/** Kitchen's {@code CorpseEntity.takeWhere}, looked up the first time a guard looks a body over (null with an older Kitchen). */
	private static @Nullable Method takeWhere;
	private static boolean takeWhereLooked;

	/**
	 * (Andy's guard-search picks b1, b2) A guard looks {@code corpse} over: everything in its pockets {@code test} likes is
	 * taken out and given back (empty if nothing, someone has its loot screen open, or Kitchen is too old).
	 */
	@SuppressWarnings("unchecked")
	static java.util.List<net.minecraft.world.item.ItemStack> takeWhere(Entity corpse, java.util.function.Predicate<net.minecraft.world.item.ItemStack> test) {
		if (!takeWhereLooked) {
			takeWhereLooked = true;
			if (CORPSE != null) {
				try {
					takeWhere = CORPSE.getMethod("takeWhere", java.util.function.Predicate.class);
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for guards to look bodies over for stolen goods: {}", e.toString());
				}
			}
		}
		return call(takeWhere, corpse, test) instanceof java.util.List<?> list ? (java.util.List<net.minecraft.world.item.ItemStack>)list : java.util.List.of();
	}

	private static @Nullable Method takeFromPlayerBody, playerBodyHas, ownerName;
	private static boolean playerBodyLooked;

	private static void lookForPlayerBody() {
		if (playerBodyLooked) {
			return;
		}
		playerBodyLooked = true;
		if (CORPSE != null) {
			try {
				takeFromPlayerBody = CORPSE.getMethod("takeFromPlayerBody", java.util.function.ToIntFunction.class, int.class);
				playerBodyHas = CORPSE.getMethod("playerBodyHas", java.util.function.ToIntFunction.class);
				ownerName = CORPSE.getMethod("ownerName");
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for looters to rob a player's body: {}", e.toString());
				takeFromPlayerBody = playerBodyHas = ownerName = null;
			}
		}
	}

	/** {@link TakenGear}: up to {@code most} of the best things ({@code worth}) off a player's body, taken (empty if none, or Kitchen too old). */
	@SuppressWarnings("unchecked")
	static java.util.List<net.minecraft.world.item.ItemStack> takeFromPlayerBody(Entity corpse, java.util.function.ToIntFunction<net.minecraft.world.item.ItemStack> worth,
		int most) {
		lookForPlayerBody();
		return call(takeFromPlayerBody, corpse, worth, most) instanceof java.util.List<?> list ? (java.util.List<net.minecraft.world.item.ItemStack>)list
			: java.util.List.of();
	}

	/** Whether a player's body still has something on it {@code worth} rates above nothing. */
	static boolean playerBodyHas(Entity corpse, java.util.function.ToIntFunction<net.minecraft.world.item.ItemStack> worth) {
		lookForPlayerBody();
		return Boolean.TRUE.equals(call(playerBodyHas, corpse, worth));
	}

	/** The name of the player whose body this is ("" if not a player's, or Kitchen too old). */
	static String corpseOwnerName(Entity corpse) {
		lookForPlayerBody();
		return call(ownerName, corpse) instanceof String s ? s : "";
	}

	/** (0.7.132) The dead mob's saved data (a fresh copy), or null. */
	public static net.minecraft.nbt.@Nullable CompoundTag lookTag(Entity corpse) {
		return call(LOOK_TAG, corpse) instanceof net.minecraft.nbt.CompoundTag tag ? tag : null;
	}

	/** (0.7.132) Ticks since it died (very large for a body that was lying there before a reload). */
	public static long sinceDeath(Entity corpse) {
		return call(SINCE_DEATH, corpse) instanceof Long ticks ? ticks : Long.MAX_VALUE;
	}

	/**
	 * Ticks the body has lain decaying (Kitchen's rot clock: kept with the body over a reload, and still while it is kept
	 * fresh, hung or frozen). A Kitchen too old for it: {@link #sinceDeath}.
	 */
	public static long decayTicks(Entity corpse) {
		return call(DECAY_TICKS, corpse) instanceof Integer ticks ? ticks : sinceDeath(corpse);
	}

	/** (0.7.132) The body {@code player} is carrying in their arms, if any. */
	public static @Nullable Entity carriedBy(net.minecraft.world.entity.player.Player player) {
		if (CARRIED_BY == null) {
			return null;
		}
		try {
			return CARRIED_BY.invoke(null, player) instanceof Entity e ? e : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen carriedBy failed: {}", e.toString());
			return null;
		}
	}

	/**
	 * Andy (2026-12-09, a body's search takes time and makes noise): gives Kitchen's {@code CorpseSearch} how much a player's
	 * skill takes off the time and the noise ({@code pace}), and what to tell of each rummage ({@code rummage}: {player,
	 * body, reach in blocks}). Nothing without Kitchen, or one from before the timed search.
	 */
	static void searchHooks(java.util.function.ToDoubleFunction<net.minecraft.world.entity.player.Player> pace,
		java.util.function.Consumer<Object[]> rummage) {
		if (CORPSE == null) {
			return;
		}
		try {
			Class<?> search = Class.forName("com.jaymoskitchen.corpse.CorpseSearch", true, CORPSE.getClassLoader());
			search.getMethod("setPace", java.util.function.ToDoubleFunction.class).invoke(null, pace);
			search.getMethod("setOnRummage", java.util.function.Consumer.class).invoke(null, rummage);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen's body search won't hear Stealth or the rummaging: {}", e.toString());
		}
	}

	/** (0.7.132) Tells Kitchen to call {@code hook} whenever a player takes something off a body by hand ({@link Looters#playerRobbed}). */
	static void onRobbed(java.util.function.BiConsumer<net.minecraft.world.entity.player.Player, Entity> hook) {
		if (ROB_BY == null) {
			return;
		}
		try {
			CORPSE.getMethod("setOnRobbed", java.util.function.BiConsumer.class).invoke(null, hook);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen won't say when a body is robbed: {}", e.toString());
		}
	}

	/** A Kitchen corpse of a monster (a zombie, a skeleton, a spider...), lying free: nobody carrying it, not in a cart. */
	static boolean isFreeMonsterCorpse(Entity entity) {
		return CORPSE != null && CORPSE.isInstance(entity) && !entity.isRemoved() && !entity.isPassenger()
			&& Boolean.TRUE.equals(call(HOSTILE, entity)) && call(CARRIER, entity) == null;
	}

	/**
	 * (0.5.48) A corpse an iron golem may take to the fire: lying free, not a player's (their things stay safe), and one
	 * fire takes (not a heavy iron golem's, which can't be lifted either).
	 */
	static boolean isBurnableCorpse(Entity entity) {
		return CORPSE != null && BURNS != null && PLAYER_CORPSE != null && CORPSE.isInstance(entity) && !entity.isRemoved()
			&& !entity.isPassenger() && call(CARRIER, entity) == null && !Boolean.TRUE.equals(call(PLAYER_CORPSE, entity))
			&& Boolean.TRUE.equals(call(BURNS, entity));
	}

	/** (0.5.48) A monster's corpse. */
	static boolean isHostile(Entity corpse) {
		return Boolean.TRUE.equals(call(HOSTILE, corpse));
	}

	/** A corpse a necromancer can raise: lying free, not a player's (their things stay safe), and not kept fresh by a rite or a wrap. */
	public static boolean isRaisableCorpse(Entity entity) {
		return CORPSE != null && SOURCE_TYPE != null && CORPSE.isInstance(entity) && !entity.isRemoved() && !entity.isPassenger()
			&& call(CARRIER, entity) == null && !Boolean.TRUE.equals(call(PLAYER_CORPSE, entity))
			// (class trees) nothing raises a body the rites were read over
			&& !BodyKeeping.isPreserved(entity) && !entity.entityTags().contains(Litany.RITES_TAG);
	}

	/** (0.5.37) What the corpse was in life, or null. */
	public static net.minecraft.world.entity.@Nullable EntityType<?> sourceType(Entity corpse) {
		return call(SOURCE_TYPE, corpse) instanceof net.minecraft.world.entity.EntityType<?> type ? type : null;
	}

	/** Kitchen's {@code CorpseEntity.spitWholeable}, {@code dressedWhole} and {@code dressForSpit}, looked up the first time. */
	private static @Nullable Method SPIT_WHOLEABLE, DRESSED_WHOLE, DRESS_FOR_SPIT;
	private static boolean spitLooked;

	private static boolean spitMethods() {
		if (!spitLooked) {
			spitLooked = true;
			if (CORPSE != null) {
				try {
					SPIT_WHOLEABLE = CORPSE.getMethod("spitWholeable");
					DRESSED_WHOLE = CORPSE.getMethod("dressedWhole");
					DRESS_FOR_SPIT = CORPSE.getMethod("dressForSpit");
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for camp cooks to roast a whole beast: {}", e.toString());
					SPIT_WHOLEABLE = null;
				}
			}
		}
		return SPIT_WHOLEABLE != null && DRESSED_WHOLE != null && DRESS_FOR_SPIT != null;
	}

	/**
	 * A beast's body near {@code at} (within {@code range} blocks) that could go on the great spit whole, lying loose and
	 * not carried: the nearest, or null (always without a Kitchen that has the great spit).
	 */
	static @Nullable Entity spitCarcassNear(net.minecraft.server.level.ServerLevel level, Vec3 at, double range) {
		if (!spitMethods()) {
			return null;
		}
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		for (Entity e : level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(at, at).inflate(range, 6.0, range),
			e -> CORPSE.isInstance(e) && carrier(e) == null && Boolean.TRUE.equals(call(SPIT_WHOLEABLE, e)))) {
			double d = e.position().distanceToSqr(at);
			if (d < bestD) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	/** Skinned and gutted, ready for the great spit. */
	static boolean dressedWhole(Entity corpse) {
		return spitMethods() && Boolean.TRUE.equals(call(DRESSED_WHOLE, corpse));
	}

	/** Skinned and gutted where it lies (its skin and offal drop beside it). False if it can't go on the spit whole. */
	static boolean dressForSpit(Entity corpse) {
		return spitMethods() && Boolean.TRUE.equals(call(DRESS_FOR_SPIT, corpse));
	}

	private static @Nullable Method HANG_ON;
	private static boolean hangLooked;

	/** {@code corpse} hung on the meat hook at {@code hook} (Kitchen's {@code CorpseEntity.hangOn}); false without it. */
	static boolean hangOn(Entity corpse, net.minecraft.core.BlockPos hook) {
		if (!hangLooked) {
			hangLooked = true;
			if (CORPSE != null) {
				try {
					HANG_ON = CORPSE.getMethod("hangOn", net.minecraft.core.BlockPos.class);
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old to hang a beast on a hook: {}", e.toString());
				}
			}
		}
		if (HANG_ON == null) {
			return false;
		}
		call(HANG_ON, corpse, hook);
		return true;
	}

	private static @Nullable Method BUTCHER_HERE;
	private static boolean butcherLooked;

	/**
	 * Kitchen's {@code CorpseEntity.butcherWhereLies}: a beast's body cut up where it lies (a town hunter's kill), gone,
	 * and its cuts returned. Empty if it can't be (not a beast fit to butcher, or a Kitchen too old for it).
	 */
	@SuppressWarnings("unchecked")
	static java.util.List<net.minecraft.world.item.ItemStack> butcherWhereLies(Entity corpse) {
		if (!butcherLooked) {
			butcherLooked = true;
			if (CORPSE != null) {
				try {
					BUTCHER_HERE = CORPSE.getMethod("butcherWhereLies");
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for town hunters to cut up their kills: {}", e.toString());
				}
			}
		}
		return call(BUTCHER_HERE, corpse) instanceof java.util.List<?> list ? (java.util.List<net.minecraft.world.item.ItemStack>) list
			: java.util.List.of();
	}

	/** Kitchen's {@code CorpseEntity.dragger()} and {@code butcherStage()}: who drags a body, and how far its butchering has got. */
	private static @Nullable Method draggerOf, butcherStageOf;
	private static boolean draggerLooked;

	private static void lookForDragger() {
		if (!draggerLooked) {
			draggerLooked = true;
			if (CORPSE != null) {
				try {
					draggerOf = CORPSE.getMethod("dragger");
					butcherStageOf = CORPSE.getMethod("butcherStage");
				} catch (ReflectiveOperationException e) {
					draggerOf = null;
					butcherStageOf = null;
				}
			}
		}
	}

	/** (Deep beasts' feeding, 2026-12-11) Who's dragging this corpse, if anyone. */
	public static @Nullable Entity dragger(Entity corpse) {
		lookForDragger();
		return call(draggerOf, corpse) instanceof Entity e ? e : null;
	}

	/** (Deep beasts' feeding, 2026-12-11) A whole body: nothing lost, not skinned, gutted or cut up yet. */
	public static boolean wholeBody(Entity corpse) {
		lookForDragger();
		return CORPSE != null && CORPSE.isInstance(corpse) && wholeness(corpse) >= 0.999F
			&& !(call(butcherStageOf, corpse) instanceof Integer stage && stage != 0);
	}

	/** Who's carrying this corpse, if anyone. */
	public static @Nullable Entity carrier(Entity corpse) {
		return call(CARRIER, corpse) instanceof Entity e ? e : null;
	}

	/** {@code by} takes the corpse up in its arms; false if it couldn't (someone has it, it was just let go...). */
	public static boolean carry(Entity corpse, Entity by) {
		return Boolean.TRUE.equals(call(CARRY_BY, corpse, by));
	}

	/** Whoever is carrying the corpse throws it at {@code at}. */
	public static void throwAt(Entity corpse, Vec3 at) {
		call(THROW_AT, corpse, at);
	}

	/**
	 * A body let fall from up off the ground with {@code velocity} (the Unburied coming apart): turning over as it drops
	 * when Kitchen can, else just thrown that way.
	 */
	/** Whether Kitchen is there to leave bodies at all. */
	public static boolean makesCorpses() {
		return CORPSE != null;
	}

	/**
	 * The body {@code mob} (never in the world) would leave lying where it is: Kitchen's {@code Corpses.spawnCorpse},
	 * and the corpse it put there. Null without Kitchen, or if none appeared.
	 */
	public static @Nullable Entity bodyOf(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.LivingEntity mob) {
		if (CORPSE == null) {
			return null;
		}
		try {
			java.util.Set<Entity> before = new java.util.HashSet<>(level.getEntities((Entity)null, mob.getBoundingBox().inflate(2.0), CORPSE::isInstance));
			Class.forName("com.jaymoskitchen.corpse.Corpses").getMethod("spawnCorpse", net.minecraft.world.entity.LivingEntity.class, java.util.List.class)
				.invoke(null, mob, java.util.List.of());
			for (Entity e : level.getEntities((Entity)null, mob.getBoundingBox().inflate(2.0), CORPSE::isInstance)) {
				if (!before.contains(e)) {
					return e;
				}
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Kitchen could not leave a body for {}: {}", mob.getType(), e.toString());
		}
		return null;
	}

	public static void spill(Entity corpse, Vec3 velocity) {
		if (SPILL == null) {
			corpse.setDeltaMovement(velocity);
			return;
		}
		call(SPILL, corpse, velocity);
	}

	/**
	 * (0.5.51) Something {@code speaker} has heard about a butcher (their own village's, or a far-off master or botcher), for
	 * {@code listener}, who knows that butcher's skill from then on. Null without Kitchen 0.4.32, or with nothing to tell.
	 */
	static net.minecraft.network.chat.@Nullable Component butcherGossip(net.minecraft.server.level.ServerPlayer listener, Entity speaker) {
		if (BUTCHER_GOSSIP == null) {
			return null;
		}
		try {
			return BUTCHER_GOSSIP.invoke(null, listener, speaker) instanceof net.minecraft.network.chat.Component line ? line : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen butcher gossip failed: {}", e.toString());
			return null;
		}
	}

	// ---- butchers at the meat hook for the town ---------------------------------------------------------------------

	private static @Nullable Method butchering, wantsCarcass;
	private static boolean lookedForHookWork;

	private static void hookWork() {
		if (lookedForHookWork) {
			return;
		}
		lookedForHookWork = true;
		if (CORPSE == null) {
			return;
		}
		try {
			Class<?> butchers = Class.forName("com.jaymoskitchen.corpse.Butchers");
			butchering = butchers.getMethod("butchering", Entity.class);
			wantsCarcass = butchers.getMethod("wantsCarcass", net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class);
		} catch (ReflectiveOperationException e) {
			butchering = null;
			wantsCarcass = null;
		}
	}

	/** {@code villager} is a butcher at work on a job of Kitchen's (a customer's body, or the town's carcass on the hook). */
	static boolean butchering(Entity villager) {
		hookWork();
		if (butchering == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(butchering.invoke(null, villager));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** A carcass left at {@code at} now would be fetched by a butcher with a free meat hook and worked for the town. */
	static boolean wantsCarcass(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at) {
		hookWork();
		if (wantsCarcass == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(wantsCarcass.invoke(null, level, at));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	// ---- (0.7.481) Kitchen 0.5.51's butchery: blood grates and bottled blood --------------------------------------------

	private static @Nullable Method drawGrates, addOnDrink, addOnDrinkBottle, filledBottle, bottleDonor, bottleDonorId, bottleTaste, bottleGreat;
	private static boolean lookedForButchery;

	private static void butchery() {
		if (lookedForButchery) {
			return;
		}
		lookedForButchery = true;
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			Class<?> butchery = Class.forName("com.jaymoskitchen.butchery.Butchery");
			drawGrates = butchery.getMethod("drawGrates", net.minecraft.server.level.ServerLevel.class, Vec3.class, int.class, int.class,
				java.util.function.Consumer.class);
			addOnDrink = butchery.getMethod("addOnDrink", java.util.function.Predicate.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Kitchen has no blood grates (older Kitchen?)", e);
			return;
		}
		// a bottle that remembers whose blood it is (an older Kitchen has none: its bottles stay plain)
		try {
			Class<?> butchery = Class.forName("com.jaymoskitchen.butchery.Butchery");
			Class<?> bottle = Class.forName("com.jaymoskitchen.butchery.BloodBottleItem");
			Class<?> stack = net.minecraft.world.item.ItemStack.class;
			addOnDrinkBottle = butchery.getMethod("addOnDrinkBottle", java.util.function.BiPredicate.class);
			filledBottle = butchery.getMethod("filledBottle", String.class, java.util.UUID.class, String.class, boolean.class);
			bottleDonor = bottle.getMethod("donor", stack);
			bottleDonorId = bottle.getMethod("donorId", stack);
			bottleTaste = bottle.getMethod("taste", stack);
			bottleGreat = bottle.getMethod("great", stack);
		} catch (ReflectiveOperationException | LinkageError e) {
			addOnDrinkBottle = null;
			filledBottle = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Kitchen's bottles don't remember their donors (older Kitchen?)", e);
		}
	}

	/** What a bottle of Kitchen's blood remembers: whose it is (name, who), its taste key ("" for none) and whether they were great. */
	record BottleBlood(String donor, java.util.@Nullable UUID id, String taste, boolean great) {
	}

	/**
	 * A bottle of {@code name}'s blood (Kitchen's blood bottle, filled from someone), or an empty stack when Kitchen is missing or
	 * too old to have one.
	 */
	public static net.minecraft.world.item.ItemStack filledBottle(String name, java.util.@Nullable UUID id, String taste, boolean great) {
		butchery();
		if (filledBottle == null) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
		try {
			return (net.minecraft.world.item.ItemStack)filledBottle.invoke(null, name, id, taste, great);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** What {@code stack} (a bottle of Kitchen's blood) remembers of its donor, or null for a bottle from a grate or anything else. */
	static @Nullable BottleBlood bottleBlood(net.minecraft.world.item.ItemStack stack) {
		butchery();
		if (bottleDonor == null || bottleDonorId == null || bottleTaste == null || bottleGreat == null || stack.isEmpty()) {
			return null;
		}
		try {
			String donor = (String)bottleDonor.invoke(null, stack);
			if (donor.isEmpty()) {
				return null;
			}
			return new BottleBlood(donor, (java.util.UUID)bottleDonorId.invoke(null, stack), (String)bottleTaste.invoke(null, stack),
				(boolean)bottleGreat.invoke(null, stack));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * Whoever {@code hook} says has a use for a bottle of Kitchen's blood drinks it without retching; the hook is given the
	 * bottle, so it can read whose blood it is. False (and nothing hooked) with a Kitchen that doesn't pass the bottle on.
	 */
	static boolean onBloodBottleDrunk(java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, net.minecraft.world.item.ItemStack> hook) {
		butchery();
		if (addOnDrinkBottle == null) {
			return false;
		}
		try {
			addOnDrinkBottle.invoke(null, hook);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hook Kitchen's bottled blood: {}", e.toString());
			return false;
		}
	}

	/** One more reason the winter cold can't touch someone (Kitchen's {@code WinterCold.addColdProof}); nothing without a Kitchen that has it. */
	public static void addColdProof(java.util.function.Predicate<net.minecraft.world.entity.player.Player> proof) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			Class.forName("com.jaymoskitchen.season.WinterCold").getMethod("addColdProof", java.util.function.Predicate.class).invoke(null, proof);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Kitchen is too old for a Frostborn's blood to turn the cold: {}", e.toString());
		}
	}

	/** Whether Kitchen is in (for a vampire's bottles to be filled). */
	public static boolean hasBottles() {
		butchery();
		return filledBottle != null;
	}

	/**
	 * (0.7.481) Blood magic draws from the blood caught in Kitchen's blood grates: up to {@code most} levels from those within
	 * {@code range} of {@code at}, the nearest first; {@code drawn} hears where each is. How many levels (0 without Kitchen).
	 */
	static int drawGrates(net.minecraft.server.level.ServerLevel level, Vec3 at, int range, int most,
		java.util.function.@Nullable Consumer<Vec3> drawn) {
		butchery();
		if (drawGrates == null) {
			return 0;
		}
		try {
			return (int) drawGrates.invoke(null, level, at, range, most, drawn);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	/** (0.7.481) Whoever {@code hook} says has a use for a bottle of Kitchen's blood drinks it without retching. */
	static void onBloodDrunk(java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> hook) {
		butchery();
		if (addOnDrink == null) {
			return;
		}
		try {
			addOnDrink.invoke(null, hook);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hook Kitchen's bottled blood: {}", e.toString());
		}
	}

	private static net.fabricmc.fabric.api.attachment.v1.@Nullable AttachmentType<Integer> drunkPoints;

	/** Whether {@code player} is at least {@code from} drunk points drunk (Kitchen's {@code Drunk.POINTS}); never without that Kitchen. */
	@SuppressWarnings("unchecked")
	public static boolean drunk(net.minecraft.server.level.ServerPlayer player, int from) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return false;
		}
		try {
			if (drunkPoints == null) {
				drunkPoints = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<Integer>)Class.forName("com.jaymoskitchen.brewing.Drunk").getField("POINTS").get(null);
			}
			return player.getAttachedOrElse(drunkPoints, 0) >= from;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** Kitchen's drunkenness ({@code Drunk.drink}): {@code points} more for {@code player}; false without that Kitchen. */
	static boolean getDrunk(net.minecraft.server.level.ServerPlayer player, int points) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return false;
		}
		try {
			Class.forName("com.jaymoskitchen.brewing.Drunk").getMethod("drink", net.minecraft.server.level.ServerPlayer.class, int.class).invoke(null, player, points);
			return true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Kitchen's drink failed: {}", e.toString());
			return false;
		}
	}

	/**
	 * (Carry your water) Takes a sip out of a Kitchen waterskin: its water is the data component
	 * {@code jaymoskitchen:waterskin_water}, a record whose first part is the sips left. False if {@code stack} has none.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	static boolean sipWaterskin(net.minecraft.world.item.ItemStack stack) {
		if (stack.isEmpty() || !FabricLoader.getInstance().isModLoaded(MOD)) {
			return false;
		}
		try {
			net.minecraft.core.component.DataComponentType type = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE
				.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD, "waterskin_water"));
			Object water = type == null ? null : stack.get(type);
			if (water == null) {
				return false;
			}
			java.lang.reflect.RecordComponent[] parts = water.getClass().getRecordComponents();
			Object[] args = new Object[parts.length];
			Class<?>[] types = new Class<?>[parts.length];
			for (int i = 0; i < parts.length; i++) {
				types[i] = parts[i].getType();
				args[i] = parts[i].getAccessor().invoke(water);
			}
			if (!(args[0] instanceof Integer sips) || sips <= 0) {
				return false;
			}
			args[0] = sips - 1;
			stack.set(type, water.getClass().getDeclaredConstructor(types).newInstance(args));
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen's waterskin sip failed: {}", e.toString());
			return false;
		}
	}

	/** Kitchen's {@code Scarecrows.guarded(Level, BlockPos)}, looked up the first time (null: no Kitchen, or too old). */
	private static @Nullable Method GUARDED;
	private static boolean guardedLooked;

	/** For {@link ShyDeer}: whether one of Kitchen's scarecrows (with its pumpkin) watches over {@code pos}. False without Kitchen. */
	public static boolean scarecrowed(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
		if (!guardedLooked) {
			guardedLooked = true;
			if (FabricLoader.getInstance().isModLoaded(MOD)) {
				try {
					GUARDED = Class.forName("com.jaymoskitchen.farmwater.Scarecrows")
						.getMethod("guarded", net.minecraft.world.level.Level.class, net.minecraft.core.BlockPos.class);
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for its scarecrows to keep deer off: {}", e.toString());
				}
			}
		}
		if (GUARDED == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(GUARDED.invoke(null, level, pos));
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen's scarecrow check failed: {}", e.toString());
			return false;
		}
	}

	private static @Nullable Object call(@Nullable Method method, Entity corpse, Object... args) {
		if (method == null) {
			return null;
		}
		try {
			return method.invoke(corpse, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen corpse call {} failed: {}", method.getName(), e.toString());
			return null;
		}
	}

	/**
	 * A final Reincarnate makes a brand-new character: Kitchen's first-wake grace from the cold and heat
	 * ({@code BodyHeat.newCharacter}) is theirs again. Nothing without Kitchen, or a Kitchen too old for it.
	 */
	static void newCharacter(net.minecraft.server.level.ServerPlayer player) {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			Class.forName("com.jaymoskitchen.climate.BodyHeat").getMethod("newCharacter", net.minecraft.server.level.ServerPlayer.class)
				.invoke(null, player);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for a new character's first-wake grace: {}", e.toString());
		}
	}

	/** Kitchen's body heat ({@code BodyHeat.body(Player)}) and where it turns freezing and overheating, looked up the first time. */
	private static boolean heatLooked;
	private static @Nullable Method BODY_HEAT;
	private static float freezing = -60.0F, overheating = 60.0F;

	private static void lookForHeat() {
		if (heatLooked) {
			return;
		}
		heatLooked = true;
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		try {
			Class<?> bodyHeat = Class.forName("com.jaymoskitchen.climate.BodyHeat");
			BODY_HEAT = bodyHeat.getMethod("body", net.minecraft.world.entity.player.Player.class);
			freezing = bodyHeat.getField("FREEZING").getFloat(null);
			overheating = bodyHeat.getField("OVERHEATING").getFloat(null);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for villagers to notice your body heat: {}", e.toString());
		}
	}

	/** {@code player}'s body heat (-100 frozen to 100 baking), or NaN without Kitchen's body heat. */
	static float bodyHeat(net.minecraft.world.entity.player.Player player) {
		lookForHeat();
		if (BODY_HEAT == null) {
			return Float.NaN;
		}
		try {
			return (Float)BODY_HEAT.invoke(null, player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Float.NaN;
		}
	}

	/** Body heat at or below this is freezing (Kitchen's {@code BodyHeat.FREEZING}); at or above {@link #overheating()}, overheating. */
	static float freezing() {
		lookForHeat();
		return freezing;
	}

	static float overheating() {
		lookForHeat();
		return overheating;
	}

	/** Kitchen's {@code Gib} entity and its {@code hard()} / {@code piece()} methods, for sharks smelling viscera in water. */
	private static @Nullable Class<?> gibClass;
	private static @Nullable Method gibHard, gibPiece;
	private static boolean lookedForGib;

	private static void lookForGib() {
		if (lookedForGib) {
			return;
		}
		lookedForGib = true;
		try {
			gibClass = Class.forName("com.jaymoskitchen.corpse.Gib");
			gibHard = gibClass.getMethod("hard");
			gibPiece = gibClass.getMethod("piece");
		} catch (ReflectiveOperationException | LinkageError e) {
			gibClass = null;
		}
	}

	/** Whether {@code entity} is a soft flesh or viscera chunk ({@code Gib}: chunk, organ, guts or brain, not bone, ice, candy or cloth). */
	public static boolean edibleGib(Entity entity) {
		lookForGib();
		if (gibClass == null || gibHard == null || gibPiece == null || !gibClass.isInstance(entity)) {
			return false;
		}
		try {
			if ((boolean) gibHard.invoke(entity)) {
				return false;
			}
			// Gib.TATTERS = 6 (cloth scraps)
			return (int) gibPiece.invoke(entity) != 6;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}
}
