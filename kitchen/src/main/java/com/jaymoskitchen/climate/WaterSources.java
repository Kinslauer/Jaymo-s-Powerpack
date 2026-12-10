package com.jaymoskitchen.climate;

import com.jaymoskitchen.BlockSfx;
import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.delight.CookwareBlock;
import com.jaymoskitchen.tanning.Hides;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * More ways to get water (Andy's water picks, 2026-12-04, built after the thirst picks of 2026-12-08), beside the rivers,
 * the rain barrel and the water barrel:
 * <ul>
 * <li><b>Snow</b>: a bottle, bowl or waterskin used on snow fills with cold snowmelt, which is clean; each fill takes a
 * layer of the snow (a snow block turns into layers, {@link #fillFromSnow}). Snow or ice dropped into a cauldron over heat
 * melts into a level of water there, which bottles draw clean as from any boiled cauldron ({@link #melt}).</li>
 * <li><b>Rain</b>: out in the rain, hold use with an empty bottle or bowl, or a waterskin that isn't full, pointed up,
 * and it fills slowly with clean rain, about a bottle every {@link #RAIN_FILL_TICKS} ticks; rain through soot fills it
 * dirty ({@link #catchRain}).</li>
 * <li><b>Groundwater</b>: water at least {@link #GROUND_DEPTH} blocks under the surface with rock over it (no open sky)
 * is clean, however it got there ({@link #groundwater}): bottles, bowls, skins and sips of it are clean. A groundwater
 * source taken up comes back by itself after {@link #REFILL_TICKS} ({@link #drawn}): a dug well refills slowly.</li>
 * <li><b>Plants</b>: a work blade on vines, bamboo or a big dripleaf gives a clean sip, once a plant a day
 * ({@link #cutForWater}).</li>
 * <li><b>Sea salt</b>: sea water boiled in a cooking pot over heat boils away to a piece of salt and no water
 * ({@link #boilSeaWater}).</li>
 * </ul>
 * The bark rain catcher, dew cloth and sun still are blocks of their own ({@link BarkCatcherBlock}, {@link DewClothBlock},
 * {@link SunStillBlock}); the bladder flask and clay jug are carriers like a waterskin ({@link WaterskinItem.Tier}).
 */
public final class WaterSources {
	/** Groundwater: this many blocks below the surface at least. */
	static final int GROUND_DEPTH = 8;
	/** A groundwater source taken up comes back after this long (ticks): an in-game hour. */
	static final int REFILL_TICKS = 1000;
	/** How often the refills are looked at (ticks). */
	static final int REFILL_CHECK = 100;
	/** Rain caught in a bottle, bowl or skin held up: ticks of holding for a bottle (or a sip of a skin). */
	static final int RAIN_FILL_TICKS = 200;
	/** Holding up for rain: a gap longer than this (ticks) between uses starts it again. */
	static final int RAIN_GAP = 10;
	/** Water from a cut vine, bamboo or dripleaf (a sip). */
	static final int PLANT_SIP = 1;

	/** A groundwater source to come back: where, and when (game time). */
	record Refill(long pos, long at) {
		static final Codec<Refill> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("pos").forGetter(Refill::pos),
			Codec.LONG.fieldOf("at").forGetter(Refill::at)
		).apply(i, Refill::new));
	}

	/** The groundwater sources each level waits to refill. */
	static final AttachmentType<List<Refill>> REFILLS = AttachmentRegistry.create(JaymosKitchen.id("groundwater_refills"),
		builder -> builder.persistent(Refill.CODEC.listOf()));

	/** Rain being caught: ticks held so far and the last game time it was held. */
	private record Catching(int ticks, long last) {
	}

	private static final Map<UUID, Catching> CATCHING = new HashMap<>();
	/** Plants cut for water: the day each was last cut, by level and position. */
	private static final Map<Level, Map<Long, Long>> CUT = new java.util.WeakHashMap<>();

	private WaterSources() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			ItemStack held = player.getMainHandItem();
			BlockPos pos = hit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			if (takesWater(held) && (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK))) {
				if (player instanceof ServerPlayer server) {
					fillFromSnow(server, pos, state);
				}
				return InteractionResult.SUCCESS;
			}
			if (melts(held) && (state.is(Blocks.CAULDRON) || state.is(Blocks.WATER_CAULDRON)
				&& state.getValue(LayeredCauldronBlock.LEVEL) < LayeredCauldronBlock.MAX_FILL_LEVEL) && CookwareBlock.hot(level.getBlockState(pos.below()))) {
				if (player instanceof ServerPlayer server) {
					melt(server, pos, state);
				}
				return InteractionResult.SUCCESS;
			}
			if (held.is(Hides.WORK_BLADES) && (state.is(Blocks.VINE) || state.is(Blocks.BAMBOO) || state.is(Blocks.BIG_DRIPLEAF))) {
				if (player instanceof ServerPlayer server) {
					return cutForWater(server, pos) ? InteractionResult.SUCCESS : InteractionResult.PASS;
				}
				return InteractionResult.PASS;
			}
			return InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack held = player.getItemInHand(hand);
			if (player.isSpectator() || !catchesRain(held) || !Thirst.inRainLookingUp(player)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				catchRain(server, hand);
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(WaterSources::refill);
	}

	// ---- groundwater ----

	/** Whether the water at {@code pos} is clean groundwater: deep enough, and roofed over with something solid. */
	public static boolean groundwater(Level level, BlockPos pos) {
		if (!level.getFluidState(pos).is(FluidTags.WATER) || level.dimensionType().hasCeiling()) {
			return false;
		}
		int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
		if (pos.getY() > surface - GROUND_DEPTH) {
			return false;
		}
		// a roof of rock (or anything solid): water open to the sky, or under more water, isn't groundwater
		BlockPos.MutableBlockPos at = pos.mutable();
		for (int y = pos.getY() + 1; y < surface; y++) {
			at.setY(y);
			BlockState state = level.getBlockState(at);
			if (!state.isAir() && state.getFluidState().isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** Water at {@code pos} that's clean as it is: groundwater, a spring's ({@link Springs}), or one another mod says is clean ({@link #SAYS}). */
	public static boolean clean(Level level, BlockPos pos) {
		return groundwater(level, pos) || Springs.near(level, pos) || Boolean.TRUE.equals(said(level, pos));
	}

	/**
	 * Other mods' word on the water at a spot, server side only (Kingdoms: a town's well is clean, unless filth has fouled
	 * it): {@code TRUE} clean, {@code FALSE} fouled, {@code null} nothing to say. Reached by reflection, so plain Java types.
	 */
	public static final List<BiFunction<Level, BlockPos, Boolean>> SAYS = new CopyOnWriteArrayList<>();

	/** What {@link #SAYS} has to say of the water at {@code pos} (the first word), or null. */
	static @Nullable Boolean said(Level level, BlockPos pos) {
		if (level.isClientSide() || SAYS.isEmpty()) {
			return null;
		}
		for (BiFunction<Level, BlockPos, Boolean> say : SAYS) {
			try {
				Boolean word = say.apply(level, pos);
				if (word != null) {
					return word;
				}
			} catch (RuntimeException e) {
				JaymosKitchen.LOGGER.warn("A water hook failed at {}: {}", pos, e.toString());
			}
		}
		return null;
	}

	/** A groundwater source at {@code pos} was just taken up: it comes back after {@link #REFILL_TICKS}. */
	static void drawn(ServerLevel level, BlockPos pos) {
		List<Refill> refills = new ArrayList<>(level.getAttachedOrElse(REFILLS, List.of()));
		long key = pos.asLong();
		if (refills.stream().anyMatch(r -> r.pos() == key)) {
			return;
		}
		refills.add(new Refill(key, level.getGameTime() + REFILL_TICKS));
		level.setAttached(REFILLS, refills);
	}

	private static void refill(MinecraftServer server) {
		if (server.getTickCount() % REFILL_CHECK != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			List<Refill> refills = level.getAttached(REFILLS);
			if (refills == null || refills.isEmpty()) {
				continue;
			}
			List<Refill> left = new ArrayList<>();
			long now = level.getGameTime();
			for (Refill refill : refills) {
				BlockPos pos = BlockPos.of(refill.pos());
				if (refill.at() > now || !level.isLoaded(pos)) {
					left.add(refill);
					continue;
				}
				BlockState state = level.getBlockState(pos);
				if (state.isAir()) {
					// seeped back up from the rock
					level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
			if (left.isEmpty()) {
				level.removeAttached(REFILLS);
			} else if (left.size() != refills.size()) {
				level.setAttached(REFILLS, left);
			}
		}
	}

	// ---- clean water given ----

	/** A glass bottle, an empty bowl, or a waterskin that isn't full of clean water: what clean water can go into. */
	public static boolean takesWater(ItemStack held) {
		if (held.is(Items.GLASS_BOTTLE) || held.is(Items.BOWL)) {
			return true;
		}
		if (held.getItem() instanceof WaterskinItem skin) {
			WaterskinItem.Water water = WaterskinItem.water(held);
			return water.sips() < skin.maxSips() || !water.clean();
		}
		return false;
	}

	/**
	 * Clean water given to {@code held} (a glass bottle, bowl or waterskin): a bottle of Clean Water, a bowl of clean water,
	 * or the skin filled with it (one level of a basin fills a whole skin, as at the rain barrel). Returns whether it took any.
	 */
	public static boolean giveClean(Player player, InteractionHand hand, ItemStack held) {
		if (held.is(Items.GLASS_BOTTLE)) {
			player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Climate.CLEAN_WATER)));
			return true;
		}
		if (held.is(Items.BOWL)) {
			player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(WaterBowls.CLEAN_WATER_BOWL)));
			return true;
		}
		if (held.getItem() instanceof WaterskinItem skin) {
			WaterskinItem.Water water = WaterskinItem.water(held);
			if (water.sips() >= skin.maxSips() && water.clean()) {
				return false;
			}
			held.set(Climate.WATERSKIN_WATER, new WaterskinItem.Water(skin.maxSips(), true));
			return true;
		}
		return false;
	}

	// ---- snow ----

	/** Snowmelt: clean and cold; a layer of the snow goes with it. */
	private static void fillFromSnow(ServerPlayer player, BlockPos pos, BlockState state) {
		ItemStack held = player.getMainHandItem();
		if (!giveClean(player, InteractionHand.MAIN_HAND, held)) {
			return;
		}
		ItemStack now = player.getMainHandItem();
		if (now.getItem() instanceof WaterskinItem) {
			// snowmelt comes away cold
			WaterskinItem.Water water = WaterskinItem.water(now);
			now.set(Climate.WATERSKIN_WATER, new WaterskinItem.Water(water.sips(), true, -1, player.level().getGameTime() + Warmth.SKIN_KEEPS));
		}
		ServerLevel level = player.level();
		if (state.is(Blocks.SNOW_BLOCK)) {
			level.setBlock(pos, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, SnowLayerBlock.MAX_HEIGHT - 1), Block.UPDATE_ALL);
		} else {
			int layers = state.getValue(SnowLayerBlock.LAYERS);
			level.setBlock(pos, layers <= 1 ? Blocks.AIR.defaultBlockState() : state.setValue(SnowLayerBlock.LAYERS, layers - 1), Block.UPDATE_ALL);
		}
		level.playSound(null, pos, BlockSfx.breakOf(SoundEvents.SNOW), SoundSource.BLOCKS, 0.8F, 1.2F);
		level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.6F, 1.3F);
		level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
	}

	/** Snow or ice that melts into a level of water in a cauldron over heat. */
	static boolean melts(ItemStack held) {
		return held.is(Items.SNOW_BLOCK) || held.is(Items.SNOW) || held.is(Items.ICE) || held.is(Items.PACKED_ICE) || held.is(Items.BLUE_ICE);
	}

	private static void melt(ServerPlayer player, BlockPos pos, BlockState state) {
		ServerLevel level = player.level();
		BlockState filled = state.is(Blocks.CAULDRON) ? Blocks.WATER_CAULDRON.defaultBlockState()
			: state.setValue(LayeredCauldronBlock.LEVEL, state.getValue(LayeredCauldronBlock.LEVEL) + 1);
		level.setBlock(pos, filled, Block.UPDATE_ALL);
		player.getMainHandItem().consume(1, player);
		level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.6F);
		level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 4, 0.15, 0.1, 0.15, 0.02);
	}

	// ---- rain ----

	/** An empty bottle or bowl, or a waterskin that isn't full: what can be held up to the rain. */
	static boolean catchesRain(ItemStack held) {
		if (held.is(Items.GLASS_BOTTLE) || held.is(Items.BOWL)) {
			return true;
		}
		return held.getItem() instanceof WaterskinItem skin && WaterskinItem.water(held).sips() < skin.maxSips();
	}

	/** Held up in the rain (the use repeats while it's held): it fills once it's been held long enough. */
	private static void catchRain(ServerPlayer player, InteractionHand hand) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Catching was = CATCHING.get(player.getUUID());
		int ticks = was != null && now - was.last() <= RAIN_GAP ? was.ticks() + (int)Math.max(0L, now - was.last()) : 0;
		if (level.getRandom().nextInt(3) == 0) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.PLAYERS,
				0.4F, 0.9F + level.getRandom().nextFloat() * 0.3F);
		}
		if (ticks < RAIN_FILL_TICKS) {
			CATCHING.put(player.getUUID(), new Catching(ticks, now));
			return;
		}
		CATCHING.remove(player.getUUID());
		ItemStack held = player.getItemInHand(hand);
		boolean sooty = Soot.dirtyRain(player);
		if (held.getItem() instanceof WaterskinItem) {
			// a sip's worth at a time; rain through soot makes the whole skin dirty
			WaterskinItem.Water water = WaterskinItem.water(held);
			boolean clean = !sooty && (water.sips() == 0 || water.clean());
			held.set(Climate.WATERSKIN_WATER, new WaterskinItem.Water(water.sips() + 1, clean));
			if (!clean) {
				WaterQuality.stamp(held, Math.max(WaterQuality.Kind.POND.chance, water.sips() > 0 ? WaterQuality.carried(held) : 0.0F));
			}
		} else if (sooty) {
			ItemStack dirty = held.is(Items.BOWL) ? new ItemStack(WaterBowls.WATER_BOWL) : PotionContents.createItemStack(Items.POTION, Potions.WATER);
			WaterQuality.stamp(dirty, WaterQuality.Kind.POND.chance);
			player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, dirty));
		} else {
			giveClean(player, hand, held);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.8F, 1.2F);
	}

	// ---- plants ----

	/** A vine, bamboo or dripleaf cut for a clean sip, once a plant a day. */
	private static boolean cutForWater(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		long day = level.getOverworldClockTime() / 24000L;
		Map<Long, Long> cut = CUT.computeIfAbsent(level, l -> new HashMap<>());
		Long last = cut.get(pos.asLong());
		if (last != null && last == day) {
			return false;
		}
		cut.put(pos.asLong(), day);
		Thirst.drink(player, PLANT_SIP, true, 0.0F);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, pos, SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.5F, 1.1F);
		level.playSound(null, pos, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.4F, 1.4F);
		level.sendParticles(ParticleTypes.DRIPPING_WATER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 5, 0.2, 0.2, 0.2, 0.0);
		return true;
	}

	// ---- sea salt ----

	/** Sea water held: a bottle, bowl or waterskin of it. */
	static boolean seaWater(ItemStack held) {
		boolean water = held.is(WaterBowls.WATER_BOWL) || held.getItem() instanceof WaterskinItem && WaterskinItem.water(held).sips() > 0
			&& !WaterskinItem.water(held).clean() || Thirst.bottledWater(held) && held.is(Items.POTION);
		return water && WaterQuality.carried(held) == WaterQuality.Kind.SEA.chance;
	}

	/** Sea water boiled away in a cooking pot over heat: a piece of salt, and no water. */
	static void boilSeaWater(ServerPlayer player, BlockPos pos) {
		ItemStack held = player.getMainHandItem();
		if (held.getItem() instanceof WaterskinItem) {
			held.set(Climate.WATERSKIN_WATER, WaterskinItem.Water.EMPTY);
			held.remove(WaterQuality.CHANCE);
		} else {
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemUtils.createFilledResult(held, player,
				new ItemStack(held.is(WaterBowls.WATER_BOWL) ? Items.BOWL : Items.GLASS_BOTTLE)));
		}
		ItemStack salt = new ItemStack(Hides.SALT);
		if (!player.getInventory().add(salt)) {
			player.drop(salt, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		ServerLevel level = player.level();
		level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.8F, 1.0F);
		level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.4F);
		level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 8, 0.15, 0.1, 0.15, 0.02);
	}
}
