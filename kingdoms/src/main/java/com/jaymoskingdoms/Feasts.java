package com.jaymoskingdoms;

import java.time.LocalDate;
import java.time.Month;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/**
 * Feasts (Wayfarers part 5, Andy's picks c1-c6 of 2026-12-08; lore "The four feasts"). The year has four feasts, one in the
 * middle of each season ({@link #FEAST_DAY}, the 11th of its 21 days): Spring Sowing, Midsummer, the Wicked Harvest and
 * Midwinter. Three days of the real world are kept too, under their own names, for the whole of that real day: Halloween
 * (31 October), Christmas (25 December) and New Year (1 January). Everyone keeps them: realms at peace hold a festival
 * day ({@link Festivals}), and wayfarers gather at their host's Home landmark ({@link WayfarerFeasts}).
 * <p>
 * Each feast has its customs ({@link #flourish}) and one worn piece ({@link Feast#piece}): a flower crown, a ribboned straw
 * hat, a carved-gourd mask, a fur-trimmed hood and scarf. Folk keeping the feast wear it (lent for the day: taken off again
 * once it's over, {@link #lend}), and the wayfarers give the player one.
 */
public final class Feasts {
	/** The day of each 21-day season the feast falls on (0-based: the 11th day), and the year's length in days. */
	static final int FEAST_DAY = 10, SEASON_DAYS = Festivals.SEASON_DAYS, YEAR_DAYS = SEASON_DAYS * 4;
	/** Midsummer's dancing runs late: till this time of day (the others end at {@link Festivals#TILL}). */
	static final long MIDSUMMER_TILL = 18000L;
	/** How often lent pieces are looked at, to take them back once a feast is over (ticks). */
	static final int TAKE_BACK_EVERY = 100;
	/** The custom-data flag on a piece lent for the day. */
	static final String LENT = "jaymoskingdoms_feast_lent";

	public enum Feast {
		SOWING, MIDSUMMER, WICKED_HARVEST, MIDWINTER, HALLOWEEN, CHRISTMAS, NEW_YEAR;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** A real-world day (kept for the whole of that day), not one of the game year's. */
		boolean real() {
			return ordinal() >= HALLOWEEN.ordinal();
		}

		/** The piece worn for it. */
		Item piece() {
			return switch (this) {
				case SOWING -> FLOWER_CROWN;
				case MIDSUMMER -> STRAW_HAT;
				case WICKED_HARVEST, HALLOWEEN -> GOURD_MASK;
				case MIDWINTER, CHRISTMAS, NEW_YEAR -> FUR_HOOD;
			};
		}

		/** A feast of giving: each wayfarer brings their host a small gift (Midwinter; Christmas). */
		boolean giving() {
			return this == MIDWINTER || this == CHRISTMAS;
		}
	}

	static Item FLOWER_CROWN, STRAW_HAT, GOURD_MASK, FUR_HOOD;

	/** Folk wearing a lent piece just now. */
	private static final Set<UUID> WEARING = new HashSet<>();

	private Feasts() {
	}

	static void register() {
		FLOWER_CROWN = item("flower_crown");
		STRAW_HAT = item("ribboned_straw_hat");
		GOURD_MASK = item("gourd_mask");
		FUR_HOOD = item("feast_hood");
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.insertAfter(Items.LEATHER_HELMET, FLOWER_CROWN);
			output.insertAfter(FLOWER_CROWN, STRAW_HAT);
			output.insertAfter(STRAW_HAT, GOURD_MASK);
			output.insertAfter(GOURD_MASK, FUR_HOOD);
		});
		ServerTickEvents.END_SERVER_TICK.register(Feasts::tick);
		// (one who walked off with a lent piece, and comes back after the feast, gives it back)
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof LivingEntity living && lent(living.getItemBySlot(EquipmentSlot.HEAD)) && world instanceof ServerLevel level) {
				if (keeping(level)) {
					WEARING.add(living.getUUID());
				} else {
					living.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WEARING.clear());
	}

	private static Item item(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		Equippable worn = Equippable.builder(EquipmentSlot.HEAD).setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER)
			.setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(name))).build();
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1).component(DataComponents.EQUIPPABLE, worn)));
	}

	// ---- when ---------------------------------------------------------------------------------------------------------

	/** The day of the game year (0..83): Kitchen's seasons' when it's in, else counted from the world's first day. */
	static int dayOfYear(ServerLevel level) {
		int ofYear = KitchenCompat.dayOfYear(level);
		return ofYear >= 0 ? ofYear : (int)Math.floorMod(Festivals.day(level), (long)YEAR_DAYS);
	}

	/** The feast kept today, or null: a real-world one first (by the server's date), then the game year's. */
	static @Nullable Feast today(ServerLevel level) {
		LocalDate date = LocalDate.now();
		if (date.getMonth() == Month.OCTOBER && date.getDayOfMonth() == 31) {
			return Feast.HALLOWEEN;
		}
		if (date.getMonth() == Month.DECEMBER && date.getDayOfMonth() == 25) {
			return Feast.CHRISTMAS;
		}
		if (date.getMonth() == Month.JANUARY && date.getDayOfMonth() == 1) {
			return Feast.NEW_YEAR;
		}
		int ofYear = dayOfYear(level);
		if (ofYear % SEASON_DAYS != FEAST_DAY) {
			return null;
		}
		// (Kitchen's seasons run spring, summer, autumn, winter)
		return switch (ofYear / SEASON_DAYS) {
			case 0 -> Feast.SOWING;
			case 1 -> Feast.MIDSUMMER;
			case 2 -> Feast.WICKED_HARVEST;
			default -> Feast.MIDWINTER;
		};
	}

	/**
	 * Which day of keeping {@code feast} this is, so each is given for once: a real-world feast's date (the whole real day is one
	 * feast however many game days pass in it), else the game day.
	 */
	static long stamp(ServerLevel level, Feast feast) {
		return feast.real() ? -LocalDate.now().toEpochDay() - 1 : Festivals.day(level);
	}

	/** When the day's keeping ends (time of day): Midsummer dances till late. */
	static long till(ServerLevel level) {
		return today(level) == Feast.MIDSUMMER ? MIDSUMMER_TILL : Festivals.TILL;
	}

	/** A feast is being kept just now (its day, within its hours). */
	static boolean keeping(ServerLevel level) {
		long t = Royals.timeOfDay(level);
		return today(level) != null && t >= Festivals.FROM && t < till(level);
	}

	// ---- the pieces ---------------------------------------------------------------------------------------------------

	/** The piece of {@code feast}, the player's own to keep. */
	static ItemStack piece(Feast feast) {
		return new ItemStack(feast.piece());
	}

	static boolean lent(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().contains(LENT);
	}

	/** {@code who} puts on {@code feast}'s piece for the day, if their head is bare; it's taken back once the feast is over. */
	static void lend(LivingEntity who, Feast feast) {
		if (!who.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
			return;
		}
		ItemStack piece = piece(feast);
		CustomData.update(DataComponents.CUSTOM_DATA, piece, tag -> tag.putBoolean(LENT, true));
		who.setItemSlot(EquipmentSlot.HEAD, piece);
		if (who instanceof net.minecraft.world.entity.Mob mob) {
			mob.setDropChance(EquipmentSlot.HEAD, 0.0F);
		}
		WEARING.add(who.getUUID());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % TAKE_BACK_EVERY != 0 || WEARING.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (keeping(level)) {
			return;
		}
		for (UUID id : WEARING) {
			Entity e = level.getEntity(id);
			if (e instanceof LivingEntity living && lent(living.getItemBySlot(EquipmentSlot.HEAD))) {
				living.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			}
		}
		WEARING.clear();
	}

	// ---- the customs --------------------------------------------------------------------------------------------------

	/**
	 * One of {@code feast}'s customs by {@code who}, at {@code at} (Andy's c3): seed thrown and blossom for the Sowing; at
	 * Midsummer a bonfire from dusk; gourds lit and spooky smoke at the Harvest and Halloween; lantern light and snow at
	 * Midwinter and Christmas; a toast and a rocket at New Year.
	 */
	static void flourish(ServerLevel level, LivingEntity who, BlockPos at, Feast feast, RandomSource random) {
		long t = Royals.timeOfDay(level);
		switch (feast) {
			case SOWING -> {
				who.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.WHEAT_SEEDS), who.getX(), who.getEyeY(), who.getZ(), 8,
					0.6, 0.2, 0.6, 0.15);
				level.sendParticles(ParticleTypes.CHERRY_LEAVES, who.getX(), who.getY() + 2.4, who.getZ(), 4, 0.8, 0.3, 0.8, 0.0);
			}
			case MIDSUMMER -> {
				if (t >= Festivals.DUSK - 1000L) {
					bonfire(level, at, random);
				} else {
					level.sendParticles(ParticleTypes.NOTE, who.getX(), who.getY() + 2.2, who.getZ(), 1, 0.3, 0.0, 0.3, random.nextInt(24) / 24.0);
				}
			}
			case WICKED_HARVEST, HALLOWEEN -> {
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.CARVED_PUMPKIN), who.getX(), who.getEyeY(), who.getZ(), 3,
					0.3, 0.1, 0.3, 0.05);
				level.sendParticles(random.nextBoolean() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.SMOKE, who.getX(), who.getY() + 0.3,
					who.getZ(), 3, 0.5, 0.1, 0.5, 0.01);
				if (random.nextInt(6) == 0) {
					level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.PUMPKIN_CARVE, SoundSource.NEUTRAL, 0.5F, 0.8F);
				}
			}
			case MIDWINTER, CHRISTMAS -> {
				level.sendParticles(ParticleTypes.SNOWFLAKE, who.getX(), who.getY() + 2.6, who.getZ(), 5, 1.0, 0.3, 1.0, 0.0);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.SPRUCE_LEAVES), who.getX(), who.getEyeY(), who.getZ(), 2,
					0.3, 0.1, 0.3, 0.02);
				if (t >= Festivals.DUSK - 1000L) {
					level.sendParticles(ParticleTypes.FLAME, who.getX(), who.getEyeY() + 0.3, who.getZ(), 1, 0.05, 0.0, 0.05, 0.0);
				}
			}
			case NEW_YEAR -> {
				who.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, who.getX(), who.getEyeY() + 0.4, who.getZ(), 3, 0.2, 0.1, 0.2, 0.0);
				if (t >= Festivals.DUSK && random.nextInt(12) == 0) {
					rocket(level, at, random);
				}
			}
		}
	}

	/** Midsummer's bonfire at {@code at}: flames and smoke, and its crackle. */
	static void bonfire(ServerLevel level, BlockPos at, RandomSource random) {
		level.sendParticles(ParticleTypes.FLAME, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 12, 0.5, 0.5, 0.5, 0.02);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.01);
		if (random.nextInt(3) == 0) {
			level.playSound(null, at, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 1.0F, 1.0F);
		}
	}

	private static void rocket(ServerLevel level, BlockPos at, RandomSource random) {
		BlockPos from = Construction.standable(level, at.offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 4);
		ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
		net.minecraft.world.item.DyeColor a = net.minecraft.world.item.DyeColor.values()[random.nextInt(16)];
		rocket.set(DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(1 + random.nextInt(2), java.util.List.of(
			new net.minecraft.world.item.component.FireworkExplosion(net.minecraft.world.item.component.FireworkExplosion.Shape.LARGE_BALL,
				it.unimi.dsi.fastutil.ints.IntList.of(a.getFireworkColor()), it.unimi.dsi.fastutil.ints.IntList.of(), true, true))));
		level.addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(level, from.getX() + 0.5, from.getY() + 0.5,
			from.getZ() + 0.5, rocket));
	}
}
