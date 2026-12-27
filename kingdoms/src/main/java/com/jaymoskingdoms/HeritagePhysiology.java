package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Shared everyday physiology for every heritage: how each blood eats, sleeps, moves and meets the world outside combat,
 * plus an Origins-style impact rating shown during character creation. Complements {@link Heritage}, {@link HeritageKits}
 * and {@link BloodTraits} without repeating their passives.
 */
public final class HeritagePhysiology {
	/** Extra reach for Endborn (blocks): block interaction and entity interaction. */
	static final double ENDBORN_BLOCK_REACH = 1.0, ENDBORN_ENTITY_REACH = 0.75;
	/** How far a Feline Beastfolk keeps creepers at bay (blocks), and how fast they shy back. */
	static final double FELINE_CREEPER_RANGE = 8.0, FELINE_SHY_SPEED = 0.22;
	/** The time of day (ticks) after which waking isn't waking to a morning. */
	static final long DAY_ENDS = 12000L;
	/** Minimum altitude for an Avian Beastfolk's high-roost morning tailwind. */
	static final int AVIAN_ROOST_Y = 86;
	/** Duration (ticks) of the Avian morning tailwind, Elven trance mend, and Sylvan meat queasiness. */
	static final int AVIAN_TAILWIND_TICKS = 1200, ELVEN_REST_TICKS = 120, QUEASY_TICKS = 80;
	/** Food a Verdant takes from a bottle of water, and from a sip of a waterskin or a bowl. */
	static final int VERDANT_BOTTLE = 2, VERDANT_SIP = 1;
	/** How long (ticks) before a Nightborn's rest by day mends them again: lying down and getting up over and over isn't a cure. */
	static final long DAY_REST_GAP = 12000L;
	/** Undead stillness: insomnia ticks shaved every 40 ticks for Hollow players. */
	static final int HOLLOW_REST_EVERY = 40, HOLLOW_REST_BACK = 10;
	/** Overhead canopy scan height for Sylvan woodland rest, and water search radius for Tideborn rest. */
	static final int CANOPY_SCAN = 8, WATER_REST_RADIUS = 4, UNDERGROUND_Y = 60;

	/** How far a heritage departs from ordinary human survival, shown as dots on the creation screens. */
	public enum Impact {
		NONE(0, "\u25CB\u25CB\u25CB", 0xFF8A9A8A),
		LOW(1, "\u25CF\u25CB\u25CB", 0xFF6BBF3A),
		MEDIUM(2, "\u25CF\u25CF\u25CB", 0xFFE8B848),
		HIGH(3, "\u25CF\u25CF\u25CF", 0xFFE06048);

		public final int level;
		public final String dots;
		public final int color;

		Impact(int level, String dots, int color) {
			this.level = level;
			this.dots = dots;
			this.color = color;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		public Component label() {
			return Component.translatable("heritage.jaymoskingdoms.impact." + key());
		}
	}

	/** Nightborn → when a rest by day last mended them (game time). */
	private static final Map<UUID, Long> DAY_RESTED = new HashMap<>();

	private HeritagePhysiology() {
	}

	static void register() {
		EntitySleepEvents.STOP_SLEEPING.register(HeritagePhysiology::woke);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DAY_RESTED.clear());
	}

	/** Survival impact rating for {@code kind}. */
	public static Impact impact(Heritage.Kind kind) {
		return switch (kind) {
			case HEARTLANDER -> Impact.NONE;
			case EARTHLING, ELVEN, DAWNBORN, WARRIORBORN -> Impact.LOW;
			case SYLVAN, STONEBORN, FROSTBORN, NIGHTBORN, RUBBERFOLK, STORMBORN, DRAGONBLOOD, DEEPBORN, BEASTFOLK, SOLMERI, HORNKIN, ILLAGER -> Impact.MEDIUM;
			case TIDEBORN, EMBERBORN, VERDANT, ENDBORN, HOLLOW, DIVINE, BIOBUILT, SWARM -> Impact.HIGH;
			default -> Impact.MEDIUM;
		};
	}

	/** Everyday physiology lines shown on the heritage card for {@code kind} and {@code variant}. */
	public static List<Component> card(Heritage.Kind kind, HeritageVariants.@Nullable Variant variant) {
		List<Component> out = new ArrayList<>();
		switch (kind) {
			case SYLVAN -> {
				out.add(line("diet.plant"));
				out.add(line("rest.canopy"));
			}
			case ELVEN -> out.add(line("rest.elven"));
			case STONEBORN -> {
				out.add(line("diet.hearty"));
				out.add(line("rest.underground"));
			}
			case DEEPBORN -> out.add(line("rest.underground"));
			case TIDEBORN -> {
				out.add(line("diet.seafood"));
				out.add(line("rest.water"));
			}
			case EMBERBORN -> {
				out.add(line("diet.hot"));
				out.add(line("rest.ember"));
			}
			case FROSTBORN -> out.add(line("rest.snow"));
			case NIGHTBORN -> out.add(line("rest.nocturnal"));
			case VERDANT -> out.add(line("diet.water"));
			case ENDBORN -> out.add(line("reach.endborn"));
			case HOLLOW -> {
				out.add(line("diet.hollow"));
				out.add(line("rest.hollow"));
			}
			case BEASTFOLK -> {
				if (variant == HeritageVariants.Variant.AVIAN) {
					out.add(line("diet.plant"));
					out.add(line("rest.avian"));
				} else if (variant == HeritageVariants.Variant.FELINE) {
					out.add(line("diet.carnivore"));
					out.add(line("world.feline"));
				} else if (variant == HeritageVariants.Variant.ARACHNID || variant == HeritageVariants.Variant.CANINE
					|| variant == HeritageVariants.Variant.SERPEN || variant == HeritageVariants.Variant.SCALEBOUND) {
					out.add(line("diet.carnivore"));
				}
			}
			default -> {
			}
		}
		return out;
	}

	private static Component line(String key) {
		return Component.translatable("heritage.jaymoskingdoms.phys." + key);
	}

	// ---- attributes and periodic world presence ------------------------------------------------------------------------

	/** Applies or removes physiology attribute modifiers when a player's heritage changes or refreshes. */
	static void attributes(ServerPlayer player) {
		Heritage.Kind kind = Heritage.of(player);
		boolean endborn = kind == Heritage.Kind.ENDBORN;
		Skills.modifier(player, Attributes.BLOCK_INTERACTION_RANGE, "heritage_phys_reach", endborn ? ENDBORN_BLOCK_REACH : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.ENTITY_INTERACTION_RANGE, "heritage_phys_reach", endborn ? ENDBORN_ENTITY_REACH : 0.0, AttributeModifier.Operation.ADD_VALUE);
	}

	/** Called every 20 ticks from {@link Heritage#tick}. */
	static void tick(ServerPlayer player, int tickCount) {
		if (!player.isAlive()) {
			return;
		}
		Heritage.Kind kind = Heritage.of(player);
		if (kind == null) {
			return;
		}
		if (kind == Heritage.Kind.HOLLOW && tickCount % HOLLOW_REST_EVERY == 0) {
			var stat = Stats.CUSTOM.get(Stats.TIME_SINCE_REST);
			int since = player.getStats().getValue(stat);
			if (since > 0) {
				player.getStats().setValue(player, stat, Math.max(0, since - HOLLOW_REST_BACK));
			}
		}
		if (kind == Heritage.Kind.BEASTFOLK && HeritageVariants.of(player) == HeritageVariants.Variant.FELINE) {
			repelCreepers(player);
		}
	}

	/** Creepers within range lose interest in a Feline Beastfolk and shy away. */
	private static void repelCreepers(ServerPlayer player) {
		ServerLevel level = player.level();
		AABB box = player.getBoundingBox().inflate(FELINE_CREEPER_RANGE);
		for (Creeper creeper : level.getEntitiesOfClass(Creeper.class, box, Creeper::isAlive)) {
			if (creeper.getTarget() == player) {
				creeper.setTarget(null);
			}
			if (creeper.getSwellDir() > 0 && creeper.distanceToSqr(player) <= FELINE_CREEPER_RANGE * FELINE_CREEPER_RANGE) {
				creeper.setSwellDir(-1);
			}
			Vec3 away = creeper.position().subtract(player.position());
			double horizontal = Math.hypot(away.x, away.z);
			if (horizontal > 0.05) {
				creeper.setDeltaMovement(creeper.getDeltaMovement().add(away.x / horizontal * FELINE_SHY_SPEED, 0.0, away.z / horizontal * FELINE_SHY_SPEED));
			}
		}
	}

	// ---- diet and nourishment ------------------------------------------------------------------------------------------

	/** Called after a player consumes a food item ({@code CommandmentFoodMixin}). */
	public static void ate(LivingEntity eater, ItemStack stack) {
		if (!(eater instanceof ServerPlayer player)) {
			return;
		}
		Heritage.Kind kind = Heritage.of(player);
		if (kind == null) {
			return;
		}
		HeritageVariants.Variant variant = HeritageVariants.of(player);
		FoodData food = player.getFoodData();
		boolean meat = stack.is(ItemTags.MEAT) || stack.is(ConventionalItemTags.RAW_MEAT_FOODS) || stack.is(ConventionalItemTags.COOKED_MEAT_FOODS);
		boolean fish = stack.is(ItemTags.FISHES) || stack.is(ConventionalItemTags.RAW_FISH_FOODS) || stack.is(ConventionalItemTags.COOKED_FISH_FOODS)
			|| stack.is(Items.DRIED_KELP);

		if (kind == Heritage.Kind.SYLVAN || kind == Heritage.Kind.BEASTFOLK && variant == HeritageVariants.Variant.AVIAN) {
			if (meat) {
				player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, QUEASY_TICKS, 0, true, false));
			} else if (plantFood(stack)) {
				food.eat(0, 1.5F);
			}
		} else if (kind == Heritage.Kind.BEASTFOLK && carnivore(variant)) {
			if (meat || fish) {
				food.eat(2, 2.0F);
			}
		} else if (kind == Heritage.Kind.EMBERBORN) {
			if (hotMeal(stack)) {
				food.eat(1, 2.0F);
				if (player.getTicksFrozen() > 0) {
					player.setTicksFrozen(0);
				}
			}
		} else if (kind == Heritage.Kind.TIDEBORN) {
			if (fish) {
				food.eat(2, 2.0F);
				player.setAttached(Heritage.WET, Heritage.TIDE_WET_TICKS);
			}
		} else if (kind == Heritage.Kind.HOLLOW) {
			if (stack.is(Items.ROTTEN_FLESH) || rawMeat(stack)) {
				player.removeEffect(MobEffects.HUNGER);
				player.heal(1.0F);
			}
		} else if (kind == Heritage.Kind.STONEBORN) {
			if (heartyMeal(stack)) {
				food.eat(0, 1.5F);
			}
		}
	}

	/** Called when a player finishes using a consumable item, the stack still whole ({@code MutationEatMixin}): water feeds a Verdant. */
	public static void drank(ServerPlayer player, ItemStack stack) {
		if (Heritage.of(player) != Heritage.Kind.VERDANT) {
			return;
		}
		if (PackWater.bottled(stack)) {
			player.getFoodData().eat(VERDANT_BOTTLE, 2.0F);
		} else if (KitchenCompat.waterskinSips(stack) > 0 || KitchenCompat.waterBowl(stack)) {
			player.getFoodData().eat(VERDANT_SIP, 1.0F);
		}
	}

	static boolean carnivore(HeritageVariants.@Nullable Variant variant) {
		return variant == HeritageVariants.Variant.ARACHNID || variant == HeritageVariants.Variant.CANINE
			|| variant == HeritageVariants.Variant.FELINE || variant == HeritageVariants.Variant.SERPEN
			|| variant == HeritageVariants.Variant.SCALEBOUND;
	}

	static boolean plantFood(ItemStack stack) {
		Item item = stack.getItem();
		return stack.is(ConventionalItemTags.FRUIT_FOODS) || stack.is(ConventionalItemTags.VEGETABLE_FOODS)
			|| stack.is(ConventionalItemTags.BERRY_FOODS) || stack.is(ConventionalItemTags.BREAD_FOODS)
			|| item == Items.APPLE || item == Items.GOLDEN_APPLE || item == Items.ENCHANTED_GOLDEN_APPLE
			|| item == Items.BREAD || item == Items.CARROT || item == Items.GOLDEN_CARROT
			|| item == Items.POTATO || item == Items.BAKED_POTATO || item == Items.BEETROOT
			|| item == Items.BEETROOT_SOUP || item == Items.MELON_SLICE || item == Items.SWEET_BERRIES
			|| item == Items.GLOW_BERRIES || item == Items.DRIED_KELP || item == Items.PUMPKIN_PIE
			|| item == Items.COOKIE || item == Items.MUSHROOM_STEW || item == Items.SUSPICIOUS_STEW;
	}

	static boolean hotMeal(ItemStack stack) {
		Item item = stack.getItem();
		return stack.is(ConventionalItemTags.COOKED_MEAT_FOODS) || stack.is(ConventionalItemTags.COOKED_FISH_FOODS)
			|| stack.is(ConventionalItemTags.SOUP_FOODS) || item == Items.COOKED_BEEF || item == Items.COOKED_PORKCHOP || item == Items.COOKED_MUTTON
			|| item == Items.COOKED_CHICKEN || item == Items.COOKED_RABBIT || item == Items.COOKED_COD
			|| item == Items.COOKED_SALMON || item == Items.BAKED_POTATO || item == Items.MUSHROOM_STEW
			|| item == Items.RABBIT_STEW || item == Items.BEETROOT_SOUP || item == Items.SUSPICIOUS_STEW;
	}

	static boolean heartyMeal(ItemStack stack) {
		return hotMeal(stack) || stack.is(Items.BREAD) || stack.is(Items.PUMPKIN_PIE);
	}

	static boolean rawMeat(ItemStack stack) {
		Item item = stack.getItem();
		return stack.is(ConventionalItemTags.RAW_MEAT_FOODS) || stack.is(ConventionalItemTags.RAW_FISH_FOODS) || item == Items.BEEF || item == Items.PORKCHOP || item == Items.MUTTON
			|| item == Items.CHICKEN || item == Items.RABBIT || item == Items.COD || item == Items.SALMON;
	}

	// ---- sleep and rest habits -----------------------------------------------------------------------------------------

	/**
	 * Whether {@code player}'s heritage is naturally at home where they lie on the floor, letting them sleep without a
	 * campfire and never wake {@link FloorSleep#GROGGY}.
	 */
	public static boolean naturalRest(Player player) {
		Heritage.Kind kind = Heritage.of(player);
		if (kind == null) {
			return false;
		}
		Level level = player.level();
		BlockPos pos = player.blockPosition();
		return switch (kind) {
			case HOLLOW -> true;
			case SYLVAN -> underCanopy(level, pos);
			case FROSTBORN -> onSnowOrIce(level, pos);
			case STONEBORN, DEEPBORN -> !level.canSeeSky(pos) && pos.getY() < UNDERGROUND_Y;
			case EMBERBORN -> nearLavaOrMagma(level, pos);
			case TIDEBORN -> nearWater(level, pos);
			default -> false;
		};
	}

	private static boolean underCanopy(Level level, BlockPos pos) {
		for (int dy = 1; dy <= CANOPY_SCAN; dy++) {
			if (level.getBlockState(pos.above(dy)).is(BlockTags.LEAVES)) {
				return true;
			}
		}
		return false;
	}

	private static boolean onSnowOrIce(Level level, BlockPos pos) {
		BlockState at = level.getBlockState(pos);
		BlockState below = level.getBlockState(pos.below());
		return at.is(BlockTags.SNOW) || below.is(BlockTags.SNOW) || below.is(BlockTags.ICE);
	}

	private static boolean nearLavaOrMagma(Level level, BlockPos pos) {
		int r = FloorSleep.FIRE_RANGE;
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-r, -2, -r), pos.offset(r, 2, r))) {
			BlockState state = level.getBlockState(at);
			if (state.is(Blocks.MAGMA_BLOCK) || state.getFluidState().is(FluidTags.LAVA)) {
				return true;
			}
		}
		return false;
	}

	private static boolean nearWater(Level level, BlockPos pos) {
		int r = WATER_REST_RADIUS;
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-r, -2, -r), pos.offset(r, 1, r))) {
			if (level.getFluidState(at).is(FluidTags.WATER)) {
				return true;
			}
		}
		return false;
	}

	/** Morning and rest bonuses granted when a player rises from sleep or daytime rest. */
	private static void woke(LivingEntity entity, BlockPos pos) {
		if (!(entity instanceof ServerPlayer player)) {
			return;
		}
		Heritage.Kind kind = Heritage.of(player);
		if (kind == null) {
			return;
		}
		ServerLevel level = player.level();
		// (by the clock: the level's own brightness is still the night's when a whole night's sleep wakes everyone)
		boolean day = Royals.timeOfDay(level) < DAY_ENDS;
		boolean rested = player.isSleepingLongEnough();
		boolean restedDay = rested && BedRest.resting(player) && day;
		boolean sleptNight = rested && !BedRest.resting(player) && day;
		long now = level.getGameTime();

		if (kind == Heritage.Kind.NIGHTBORN && restedDay && now - DAY_RESTED.getOrDefault(player.getUUID(), now - DAY_REST_GAP) >= DAY_REST_GAP) {
			DAY_RESTED.put(player.getUUID(), now);
			player.removeEffect(FloorSleep.GROGGY);
			player.heal(2.0F);
		}
		if (!sleptNight) {
			return;
		}
		if (kind == Heritage.Kind.ELVEN) {
			player.removeEffect(FloorSleep.GROGGY);
			player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, ELVEN_REST_TICKS, 0, true, false));
		} else if (kind == Heritage.Kind.BEASTFOLK && HeritageVariants.of(player) == HeritageVariants.Variant.AVIAN && pos.getY() >= AVIAN_ROOST_Y) {
			player.addEffect(new MobEffectInstance(MobEffects.SPEED, AVIAN_TAILWIND_TICKS, 0, true, false));
		}
	}
}
