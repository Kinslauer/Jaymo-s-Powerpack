package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.storage.TagValueInput;
import org.jspecify.annotations.Nullable;

/**
 * (Mythos k7, C5) The olive and the Pillared folk's jars where their heirs live, all from Jaymo's Kitchen (found by id;
 * without Kitchen none of it happens). The plains and warm realms' towns get an olive grove out round them, and their
 * farmers and masons sell olives, oil, saplings, sealed jars of oil and marble; the Pillared ruins keep amphorae
 * ({@code oldage/OldRuins}) and build in Kitchen's marble ({@code oldage/People}). Kitchen's wine boldness keeps off
 * {@link Fear}, and its olive oil burns in a {@link Lanterns} lantern.
 */
public final class OliveLands {
	static final String KITCHEN = "jaymoskitchen";
	static final Identifier BOLDNESS = Identifier.fromNamespaceAndPath(KITCHEN, "boldness");
	static final Identifier OLIVE_OIL = Identifier.fromNamespaceAndPath(KITCHEN, "olive_oil");
	static final ResourceKey<Feature> OLIVE_TREE = ResourceKey.create(Registries.FEATURE, Identifier.fromNamespaceAndPath(KITCHEN, "olive_tree"));
	/** A town's grove: how many trees, how far from the town's middle it stands, and how far its trees spread from its heart. */
	static final int GROVE_TREES = 6, GROVE_TRIES = 30, GROVE_NEAR = 36, GROVE_FAR = 60, GROVE_SPREAD = 7;
	/** A sealed jar's servings (of {@code AmphoraEntity.SERVINGS}, 4). */
	static final int JAR_FULL = 4;
	/** Prices (emeralds): olives, oil, a sapling, a sealed jar of oil; marble, its bricks, pillar and smooth, gold-veined. */
	static final int OLIVES_PRICE = 1, OIL_PRICE = 2, SAPLING_PRICE = 3, JAR_PRICE = 8, MARBLE_PRICE = 1, GOLD_MARBLE_PRICE = 4;
	static final int OLIVES_SOLD = 6, MARBLE_SOLD = 8, GOLD_MARBLE_SOLD = 2;
	static final int USES = 6, XP = 5;
	static final float PRICE_MULT = 0.05F;

	private static @Nullable Holder<MobEffect> boldness;

	private OliveLands() {
	}

	/** Whether {@code who} is bold with wine (Kitchen's boldness): nothing frightens them while it lasts. */
	public static boolean bold(LivingEntity who) {
		if (boldness == null) {
			boldness = BuiltInRegistries.MOB_EFFECT.get(BOLDNESS).map(h -> (Holder<MobEffect>) h).orElse(null);
		}
		return boldness != null && who.hasEffect(boldness);
	}

	/** Whether {@code stack} is Kitchen's olive oil. */
	public static boolean oil(ItemStack stack) {
		return !stack.isEmpty() && OLIVE_OIL.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	static Item item(String path) {
		return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(KITCHEN, path));
	}

	static Block block(String path) {
		return BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath(KITCHEN, path));
	}

	/**
	 * Sets Kitchen's amphora at {@code at} holding {@code count} of Kitchen's {@code item} (none: empty), sealed or not.
	 * Returns false without Kitchen.
	 */
	public static boolean amphora(LevelAccessor level, BlockPos at, @Nullable String item, int count, boolean sealed) {
		Block jar = block("amphora");
		if (jar == Blocks.AIR) {
			return false;
		}
		BlockState state = jar.defaultBlockState();
		boolean full = item != null && count > 0 && item(item) != Items.AIR;
		if (full && sealed && jar.getStateDefinition().getProperty("sealed") instanceof BooleanProperty p) {
			state = state.setValue(p, true);
		}
		level.setBlock(at, state, Block.UPDATE_CLIENTS);
		BlockEntity be = level.getBlockEntity(at);
		if (be != null && full) {
			CompoundTag held = new CompoundTag();
			held.putString("id", KITCHEN + ":" + item);
			held.putInt("count", count);
			CompoundTag tag = new CompoundTag();
			tag.put("Held", held);
			tag.putBoolean("Sealed", sealed);
			be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
			be.setChanged();
		}
		return true;
	}

	/** Kitchen's olive leaves at {@code distance} from their trunk (wild, so they bear), or null without Kitchen. */
	public static @Nullable BlockState leaves(int distance) {
		Block leaves = block("olive_leaves");
		if (leaves == Blocks.AIR) {
			return null;
		}
		BlockState state = leaves.defaultBlockState();
		state = with(state, "distance", Math.max(1, Math.min(6, distance)));
		return state.getBlock().getStateDefinition().getProperty("persistent") instanceof BooleanProperty p ? state.setValue(p, false) : state;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static BlockState with(BlockState state, String name, int value) {
		Property<?> p = state.getBlock().getStateDefinition().getProperty(name);
		return p != null && p.getValueClass() == Integer.class ? state.setValue((Property) p, value) : state;
	}

	/** Kitchen's olive log, or null without Kitchen. */
	public static @Nullable BlockState log() {
		Block log = block("olive_log");
		return log == Blocks.AIR ? null : log.defaultBlockState();
	}

	/** Whether the land round {@code at} is the plains or a warm realm's (savanna, desert or badlands): olive country. */
	static boolean oliveCountry(ServerLevel level, BlockPos at) {
		Climate land = Climate.at(level, at);
		return land == Climate.PLAINS || land == Climate.SAVANNA || land.arid();
	}

	/**
	 * (from {@link TownFitting}, once, when a town is first fitted) A plains or warm realm's town gets an olive grove out
	 * past its houses: a handful of trees close together on open ground. Sand under one is turned to coarse dirt.
	 */
	static void grove(ServerLevel level, BlockPos middle) {
		if (!oliveCountry(level, middle)) {
			return;
		}
		var tree = level.registryAccess().lookupOrThrow(Registries.FEATURE).get(OLIVE_TREE);
		if (tree.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		double angle = random.nextDouble() * Math.PI * 2.0;
		int r = GROVE_NEAR + random.nextInt(GROVE_FAR - GROVE_NEAR + 1);
		int hx = middle.getX() + (int) Math.round(Math.cos(angle) * r), hz = middle.getZ() + (int) Math.round(Math.sin(angle) * r);
		int planted = 0;
		for (int tries = 0; tries < GROVE_TRIES && planted < GROVE_TREES; tries++) {
			int x = hx + random.nextInt(GROVE_SPREAD * 2 + 1) - GROVE_SPREAD, z = hz + random.nextInt(GROVE_SPREAD * 2 + 1) - GROVE_SPREAD;
			// (the whole tree's reach, forked trunk and crown, made and loaded: placing it reads and sets blocks round the
			// trunk, and land still being made there waits on the server thread)
			if (!Loaded.made(level, x - 8, z - 8, x + 8, z + 8)) {
				continue;
			}
			BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			BlockState ground = level.getBlockState(at.below());
			if (!level.getBlockState(at).canBeReplaced() || !level.getFluidState(at).isEmpty()) {
				continue;
			}
			if (ground.is(BlockTags.SAND)) {
				level.setBlock(at.below(), Blocks.COARSE_DIRT.defaultBlockState(), Block.UPDATE_ALL);
			} else if (!ground.is(BlockTags.DIRT)) {
				continue;
			}
			if (tree.get().value().place(level, level.getChunkSource().getGenerator(), random, at)) {
				planted++;
			}
		}
		if (planted > 0) {
			JaymosKingdoms.LOGGER.info("Planted {} olive trees by the town at {}", planted, middle);
		}
	}

	/**
	 * (from {@code VillagerPriceMixin}, when a player opens a trade) In a plains or warm realm's town, farmers lay out
	 * olives, oil, a sapling and a sealed jar of oil, and masons the marble.
	 */
	public static void offers(Villager v, Player player) {
		if (!(v.level() instanceof ServerLevel level) || v.isBaby() || item("olive") == Items.AIR) {
			return;
		}
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		boolean farmer = job.equals("farmer"), mason = job.equals("mason");
		if (!farmer && !mason) {
			return;
		}
		Faction f = Quests.settlement(level, v);
		if (!oliveCountry(level, f != null ? f.seat() : v.blockPosition())) {
			return;
		}
		MerchantOffers offers = v.getOffers();
		if (farmer) {
			offer(offers, new ItemStack(item("olive"), OLIVES_SOLD), OLIVES_PRICE);
			offer(offers, new ItemStack(item("olive_oil")), OIL_PRICE);
			offer(offers, new ItemStack(item("olive_sapling")), SAPLING_PRICE);
			offer(offers, sealedJar(level), JAR_PRICE);
		} else {
			offer(offers, new ItemStack(item("marble"), MARBLE_SOLD), MARBLE_PRICE);
			offer(offers, new ItemStack(item("marble_bricks"), MARBLE_SOLD), MARBLE_PRICE);
			offer(offers, new ItemStack(item("marble_pillar"), MARBLE_SOLD), MARBLE_PRICE);
			offer(offers, new ItemStack(item("smooth_marble"), MARBLE_SOLD), MARBLE_PRICE);
			offer(offers, new ItemStack(item("gold_veined_marble"), GOLD_MARBLE_SOLD), GOLD_MARBLE_PRICE);
		}
	}

	/** Kitchen's amphora, sealed, with a full jar's servings of olive oil in it (empty without Kitchen). */
	static ItemStack sealedJar(ServerLevel level) {
		CompoundTag held = new CompoundTag();
		held.putString("id", OLIVE_OIL.toString());
		held.putInt("count", JAR_FULL);
		CompoundTag contents = new CompoundTag();
		contents.put("held", held);
		contents.putBoolean("sealed", true);
		CompoundTag components = new CompoundTag();
		components.put(KITCHEN + ":amphora_contents", contents);
		CompoundTag tag = new CompoundTag();
		tag.putString("id", KITCHEN + ":amphora");
		tag.putInt("count", 1);
		tag.put("components", components);
		return ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(ItemStack.EMPTY);
	}

	private static void offer(MerchantOffers offers, ItemStack stack, int price) {
		Item item = stack.getItem();
		if (!stack.isEmpty() && offers.stream().noneMatch(o -> o.getResult().is(item))) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, price), stack, USES, XP, PRICE_MULT));
		}
	}
}
