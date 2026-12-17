package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.Loaded;
import com.jaymoskitchen.butchery.BloodGrateBlock;
import com.jaymoskitchen.butchery.Butchery;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.farm.ManurePileBlock;
import com.jaymoskitchen.season.Season;
import com.jaymoskitchen.season.Seasons;
import com.jaymoskitchen.season.Tropics;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How likely a drink of untreated water is to give you a parasite (Andy's water picks, 2026-12-04: "it seems every stream
 * has parasites. that should be reduced"). Before this every water in the world was the same; now the water itself sets
 * the chance, by its {@link Kind}:
 * <ul>
 * <li>{@link Kind#MOUNTAIN}: running water high up (above {@link #HIGH}) or in snowy, frozen or stony land
 * ({@link #CLEAR_LANDS});</li>
 * <li>{@link Kind#RUNNING}: other running water, and rivers ({@link #riverAt}, as finite water reads them);</li>
 * <li>{@link Kind#SEA}: the sea and its beaches;</li>
 * <li>{@link Kind#LAKE} and {@link Kind#POND}: still water, a lake when {@link #LAKE_BLOCKS} or more water blocks lie
 * within {@link #LAKE_REACH} of where you drink;</li>
 * <li>{@link Kind#SWAMP}: swamps, mangroves and bogs ({@link #FOUL_LANDS});</li>
 * <li>{@link Kind#FOUL}: any water within {@link #FILTH_REACH} of filth ({@link #filthy}): a body that has rotted
 * {@link #ROTTEN_TICKS} (the clock the flies wait on), droppings that aren't dry, offal, a blood grate with blood in it.</li>
 * </ul>
 * Water you carry (a bottle, a bowl, a waterskin) remembers the chance of the water it came from ({@link #CHANCE});
 * topping a skin up mixes to the worse. When you drink it the chance is halved in winter (not in the Tropics, which have
 * none), halved while wild garlic is in you ({@link #guard}), and scaled by whatever other mods say ({@link #setScale}:
 * Kingdoms' world tiers). Sips in a row of the same water are one drink and roll once ({@link Thirst#drinkWater}).
 * <p>
 * <p>
 * Andy's thirst picks (2026-12-08: "parasites a rare debuff"): every one of those chances is cut to a quarter when it is
 * rolled ({@link #RARITY}), so a pond gives one in 20 drinks, not one in 5. The kinds keep their own numbers (they still
 * say how foul the water is, for the signs, the warnings and {@link ThirstEffect}).
 * <p>
 * Water you can see shows what it is ({@code WaterSigns} on the client): scum ({@link #SCUM}) on foul water, and midges
 * ({@link #MIDGE}) over it out of winter; a glint ({@link #GLINT}) on clear running water. No words anywhere.
 */
public final class WaterQuality {
	/** The kinds of water, each with how foul it is: its chance a drink gives a parasite, before {@link #RARITY}. */
	public enum Kind {
		MOUNTAIN(0.02F), RUNNING(0.06F), SEA(0.08F), LAKE(0.10F), POND(0.20F), SWAMP(0.35F), FOUL(0.35F);

		public final float chance;

		Kind(float chance) {
			this.chance = chance;
		}

		/** Bad enough to show scum and draw a warning: a pond or worse. */
		public boolean foul() {
			return chance >= FOUL_FROM;
		}

		/** Clear enough to glint: running water. */
		public boolean clear() {
			return chance <= CLEAR_TO;
		}
	}

	// ---- tuning ----
	/** Every chance of a parasite is this share of its water's own (a quarter: parasites are rare). */
	public static final float RARITY = 0.25F;
	/** Chances at and above this are foul (scum, warnings); at and below this, clear (a glint). */
	public static final float FOUL_FROM = 0.20F, CLEAR_TO = 0.06F;
	/** Carried dirty water with no source on it (a press's leaf water, a cask's spill, an old bottle): a pond's chance. */
	public static final float UNKNOWN = Kind.POND.chance;
	/** Running water above this height is mountain water. */
	static final int HIGH = 100;
	/** A lake: this many water blocks within this many blocks across, and this many up and down. */
	static final int LAKE_BLOCKS = 100, LAKE_REACH = 8, LAKE_DEPTH = 3;
	/** Filth fouls water this near (blocks across), and this far up or down. */
	static final int FILTH_REACH = 16, FILTH_DEPTH = 4;
	/** A body fouls water once it has lain rotting this long (ticks): the same 3 minutes the flies wait for. */
	public static final int ROTTEN_TICKS = 3600;
	/** Winter water, and water drunk with garlic in you, is this much as likely to give a parasite. */
	static final float WINTER = 0.5F, GARLIC = 0.5F;
	/** How long a clove of wild garlic guards you (ticks): 5 minutes. */
	public static final int GARLIC_TICKS = 20 * 60 * 5;
	/** How long a filth or lake reading of a patch of water is kept before it's looked at again (ticks). */
	static final int KEEP = 100;
	/** A patch, for the readings kept: this many blocks a side (as a shift). */
	static final int PATCH_SHIFT = 3;

	/** Swamps, mangroves and bogs: foul water. */
	public static final TagKey<Biome> FOUL_LANDS = TagKey.create(Registries.BIOME, JaymosKitchen.id("foul_water"));
	/** Snowy, frozen and stony land: its running water is mountain water. */
	public static final TagKey<Biome> CLEAR_LANDS = TagKey.create(Registries.BIOME, JaymosKitchen.id("clear_water"));
	/** The sea and its beaches. */
	public static final TagKey<Biome> SEA_LANDS = TagKey.create(Registries.BIOME, JaymosKitchen.id("sea_water"));

	/** The chance a carried drink of dirty water gives a parasite: that of the water it was drawn from. */
	public static DataComponentType<Float> CHANCE;

	public static SimpleParticleType SCUM, MIDGE, GLINT;

	/** Readings kept per patch: filth, and how much water lies round it. Each side keeps its own. */
	private static final Map<Long, Reading> SERVER_READINGS = new HashMap<>(), CLIENT_READINGS = new HashMap<>();
	/** Garlic in a player, till this game time. */
	private static final Map<UUID, Long> GARLIC_TILL = new HashMap<>();
	/** A glass bottle just used at water: the chance to stamp on the bottle it becomes, and the slots that already held unstamped water. */
	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	private static final List<ToDoubleFunction<Player>> SCALES = new ArrayList<>();

	private record Reading(long at, boolean filthy, int water) {
	}

	private record Pending(long at, float chance, List<Integer> had, BlockPos water, boolean ground) {
	}

	private WaterQuality() {
	}

	static void register() {
		CHANCE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("water_chance"),
			DataComponentType.<Float>builder().persistent(Codec.FLOAT).networkSynchronized(ByteBufCodecs.FLOAT).build());
		SCUM = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKitchen.id("water_scum"), FabricParticleTypes.simple());
		MIDGE = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKitchen.id("midge"), FabricParticleTypes.simple());
		GLINT = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKitchen.id("water_glint"), FabricParticleTypes.simple());
		// a glass bottle used at water: vanilla (and Thirsty Bottles) fill it; the bottle it becomes is stamped at the tick's end
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() || player.isSpectator() || !player.getItemInHand(hand).is(Items.GLASS_BOTTLE)) {
				return InteractionResult.PASS;
			}
			BlockPos water = waterLookedAt(player, ClipContext.Fluid.SOURCE_ONLY);
			if (water != null) {
				PENDING.put(player.getUUID(), new Pending(level.getGameTime(), chanceAt(level, water), unstampedSlots(player), water,
					WaterSources.clean(level, water)));
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(WaterQuality::stampBottles);
	}

	// ---- reading water ----

	/** The kind of water at {@code pos} (a water block). Both sides; on the client, bodies count by how long ago they died. */
	public static Kind kind(Level level, BlockPos pos) {
		Reading reading = reading(level, pos);
		if (reading.filthy()) {
			return Kind.FOUL;
		}
		// (a town's well: clean, or fouled by filth thrown down it; Kingdoms says which)
		Boolean said = WaterSources.said(level, pos);
		if (said != null) {
			return said ? Kind.MOUNTAIN : Kind.FOUL;
		}
		// (a spring's own pool, over its rock: clean, both sides, so no scum shows on it)
		if (Springs.SPRING_ROCK != null && level.getBlockState(pos.below()).is(Springs.SPRING_ROCK)) {
			return Kind.MOUNTAIN;
		}
		Holder<Biome> biome = level.getBiome(pos);
		if (biome.is(FOUL_LANDS)) {
			return Kind.SWAMP;
		}
		if (biome.is(SEA_LANDS)) {
			return Kind.SEA;
		}
		FluidState fluid = level.getFluidState(pos);
		if (!fluid.isSource() || riverAt(level, pos)) {
			return pos.getY() > HIGH || biome.is(CLEAR_LANDS) ? Kind.MOUNTAIN : Kind.RUNNING;
		}
		return reading.water() >= LAKE_BLOCKS ? Kind.LAKE : Kind.POND;
	}

	/** The chance a drink of the water at {@code pos} gives a parasite, before the drinker's own (see {@link #chanceFor}). */
	public static float chanceAt(Level level, BlockPos pos) {
		return kind(level, pos).chance;
	}

	/** For other mods (by reflection): the chance of the water at {@code pos}, or -1 if there's no water there. */
	public static float baseChance(Level level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.WATER) ? chanceAt(level, pos) : -1.0F;
	}

	/** Whether a river runs at {@code pos}, or within finite water's bank of it. */
	static boolean riverAt(Level level, BlockPos pos) {
		if (level.getBiome(pos).is(net.minecraft.tags.BiomeTags.IS_RIVER)) {
			return true;
		}
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (level.getBiome(pos.relative(side, FiniteWater.BANK)).is(net.minecraft.tags.BiomeTags.IS_RIVER)) {
				return true;
			}
		}
		return false;
	}

	/** The kept reading of {@code pos}'s patch, taken again once it's {@link #KEEP} old. */
	private static Reading reading(Level level, BlockPos pos) {
		Map<Long, Reading> readings = level.isClientSide() ? CLIENT_READINGS : SERVER_READINGS;
		long now = level.getGameTime();
		long key = BlockPos.asLong(pos.getX() >> PATCH_SHIFT, pos.getY() >> PATCH_SHIFT, pos.getZ() >> PATCH_SHIFT)
			^ (long)level.dimension().identifier().hashCode() << 52;
		Reading kept = readings.get(key);
		if (kept != null && now - kept.at() >= 0 && now - kept.at() < KEEP) {
			return kept;
		}
		if (readings.size() > 4096) {
			readings.clear();
		}
		Reading fresh = new Reading(now, filthy(level, pos), waterAround(level, pos));
		readings.put(key, fresh);
		return fresh;
	}

	/** How many water blocks lie round {@code pos} (stopping once it's a lake). */
	private static int waterAround(Level level, BlockPos pos) {
		int count = 0;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = -LAKE_DEPTH; y <= LAKE_DEPTH; y++) {
			for (int x = -LAKE_REACH; x <= LAKE_REACH; x++) {
				for (int z = -LAKE_REACH; z <= LAKE_REACH; z++) {
					at.set(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
					if (Loaded.made(level, at) && level.getFluidState(at).is(FluidTags.WATER) && ++count >= LAKE_BLOCKS) {
						return count;
					}
				}
			}
		}
		return count;
	}

	/** Whether filth lies near {@code pos}: a rotten body, droppings not yet dry, offal, a blood grate with blood in it. */
	static boolean filthy(Level level, BlockPos pos) {
		AABB box = new AABB(pos).inflate(FILTH_REACH, FILTH_DEPTH, FILTH_REACH);
		boolean client = level.isClientSide();
		if (!level.getEntitiesOfClass(CorpseEntity.class, box,
			body -> body.isAlive() && (client ? body.sinceDeath() >= ROTTEN_TICKS && body.sinceDeath() != Long.MAX_VALUE
				: body.decayTicks() >= ROTTEN_TICKS)).isEmpty()) {
			return true;
		}
		if (!level.getEntitiesOfClass(ItemEntity.class, box, item -> item.getItem().is(Butchery.OFFAL)).isEmpty()) {
			return true;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = -FILTH_DEPTH; y <= FILTH_DEPTH; y++) {
			for (int x = -FILTH_REACH; x <= FILTH_REACH; x++) {
				for (int z = -FILTH_REACH; z <= FILTH_REACH; z++) {
					at.set(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
					if (!Loaded.made(level, at)) {
						continue;
					}
					BlockState state = level.getBlockState(at);
					if (state.getBlock() instanceof ManurePileBlock && state.getValue(ManurePileBlock.AGE) < 2
						|| state.is(Butchery.OFFAL_PILE)
						|| state.getBlock() instanceof BloodGrateBlock && state.getValue(BloodGrateBlock.LEVEL) > 0) {
						return true;
					}
				}
			}
		}
		return false;
	}

	// ---- the drinker ----

	/** The chance {@code player} catches a parasite from a drink of water whose own chance is {@code base}. */
	static float chanceFor(ServerPlayer player, float base) {
		float chance = base * RARITY;
		Level level = player.level();
		if (Seasons.of(level) == Season.WINTER && !Tropics.at(level, player.blockPosition())) {
			chance *= WINTER;
		}
		if (guarded(player)) {
			chance *= GARLIC;
		}
		for (ToDoubleFunction<Player> scale : SCALES) {
			chance *= (float)scale.applyAsDouble(player);
		}
		return Math.clamp(chance, 0.0F, 1.0F);
	}

	/** For other mods (by reflection): {@code scale} multiplies every drinker's chance (Kingdoms: the world tier). */
	public static void setScale(ToDoubleFunction<Player> scale) {
		SCALES.add(scale);
	}

	/** For other mods (by reflection): wild garlic eaten, guarding {@code player} for {@code ticks}. */
	public static void guard(Player player, int ticks) {
		GARLIC_TILL.put(player.getUUID(), player.level().getGameTime() + ticks);
	}

	static boolean guarded(Player player) {
		Long till = GARLIC_TILL.get(player.getUUID());
		return till != null && player.level().getGameTime() < till;
	}

	static void forget(UUID id) {
		GARLIC_TILL.remove(id);
		PENDING.remove(id);
	}

	// ---- carried water ----

	/** The chance stamped on a carried drink of dirty water, or {@link #UNKNOWN}. */
	public static float carried(ItemStack stack) {
		Float chance = stack.get(CHANCE);
		return chance == null ? UNKNOWN : chance;
	}

	/** Stamps {@code stack} with the chance of the water it was just filled from. */
	public static void stamp(ItemStack stack, float chance) {
		stack.set(CHANCE, chance);
	}

	/** The water block {@code player} looks at in reach (sources only, or any water), or null. */
	public static @Nullable BlockPos waterLookedAt(Player player, ClipContext.Fluid fluids) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(player.blockInteractionRange()));
		BlockHitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, fluids, player));
		if (hit.getType() != HitResult.Type.BLOCK || !player.level().getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) {
			return null;
		}
		return hit.getBlockPos();
	}

	private static boolean unstampedWater(ItemStack stack) {
		if (!stack.is(Items.POTION) || stack.has(CHANCE)) {
			return false;
		}
		PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
		return contents != null && contents.is(Potions.WATER);
	}

	private static List<Integer> unstampedSlots(Player player) {
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (unstampedWater(player.getInventory().getItem(i))) {
				slots.add(i);
			}
		}
		return slots;
	}

	/** The bottles filled at water this tick take its chance; bottles of water that were already there are left alone. */
	private static void stampBottles(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Pending> entry : PENDING.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Pending pending = entry.getValue();
			if (player == null || player.level().getGameTime() - pending.at() > 1) {
				continue;
			}
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				ItemStack stack = player.getInventory().getItem(i);
				if (unstampedWater(stack) && !pending.had().contains(i)) {
					if (pending.ground()) {
						// clean groundwater: the bottle is Clean Water
						player.getInventory().setItem(i, new ItemStack(Climate.CLEAN_WATER, stack.getCount()));
					} else {
						stamp(stack, pending.chance());
					}
				}
			}
			if (pending.ground() && !player.level().getFluidState(pending.water()).is(FluidTags.WATER)) {
				// the bottle took the source: groundwater seeps back in time
				WaterSources.drawn(player.level(), pending.water());
			}
		}
		PENDING.clear();
	}
}
