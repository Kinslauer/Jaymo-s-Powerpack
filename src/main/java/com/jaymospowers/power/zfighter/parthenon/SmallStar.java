package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.smeltery.Molten;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * What's left when the {@link Parthenon}'s heart stops: the one small part it all grew from (Andy's pick: "sleeps in your chest; leave it among
 * scrap on purpose and it grows again, small, on your own land"), and some of the metal it mends with.
 * <p>
 * The part does nothing carried or in a chest. Set down with {@link #WAKES} blocks of {@link #SCRAP} by it, it wakes: every {@link #EVERY} ticks it
 * takes one block of scrap and puts a little more hull round itself, up to a lump {@link #FULL} blocks of scrap big. It only ever takes scrap,
 * and only ever builds where there's nothing. Past {@link #SOLDIERS} it sends soldiers out by night. Full grown, it makes mendsteel of what it's
 * fed. Dig in to the part and take it, and its soldiers drop and it's quiet again.
 */
public final class SmallStar {
	// ---- tuning ----
	/** How many blocks of scrap it takes to grow all it will, to wake it, and to have it make soldiers (one more for each this many again). */
	public static final int FULL = 24, WAKES = 4, SOLDIERS = 8;
	/** How often it does something (ticks). */
	static final int EVERY = 1200;
	/** How far from its hull it reaches for scrap (blocks), how big the hull is to start and what each block of scrap adds, and how thick it is. */
	private static final int REACHES = 3;
	private static final double SMALL = 1.7, ADDS = 0.18, THICK = 1.4;
	/** How near somebody has to be for it to send soldiers (blocks). */
	private static final double NEAR = 48.0;
	/** Ingots of mendsteel for each player there when the heart stops, and more for every world it has had. */
	private static final int LEAVES = 6, MORE = 2;

	/** What it counts as scrap: loose blocks of metal, never anything a build is likely made of. */
	static final TagKey<Block> SCRAP = TagKey.create(Registries.BLOCK, JaymosPowers.id("star_part_scrap"));
	/** On the soldiers of a small one. */
	private static final String SMALL_TAG = JaymosPowers.id("small_star_soldier").toString();

	public static Block PART;

	private SmallStar() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("star_part"));
		PART = Registry.register(BuiltInRegistries.BLOCK, key, new Part(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(6.0F, 1200.0F)
			.sound(SoundType.COPPER).lightLevel(s -> s.getValue(Part.GROWN) > 0 ? 12 : 4).pushReaction(PushReaction.IMMOVEABLE).noOcclusion().setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosPowers.id("star_part"));
		Item made = Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(PART, new Item.Properties().setId(item).useBlockDescriptionPrefix().stacksTo(1)
			.rarity(Rarity.EPIC).fireResistant().component(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("tooltip.jaymospowers.star_part.mends").withStyle(ChatFormatting.GRAY),
				Component.translatable("tooltip.jaymospowers.star_part.sleeps").withStyle(ChatFormatting.GRAY))))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(made));
	}

	/** The heart at {@code centre} has stopped: whoever's nearest it has the part, and everybody there has some of its metal. */
	static void left(ServerLevel level, Vec3 centre, int visits) {
		ServerPlayer nearest = null;
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			player.getInventory().placeItemBackInInventory(new ItemStack(Tinkering.ingot(Molten.MENDSTEEL), LEAVES + MORE * visits), Prediction.SERVER_ONLY);
			if (nearest == null || player.distanceToSqr(centre) < nearest.distanceToSqr(centre)) {
				nearest = player;
			}
		}
		if (nearest != null) {
			nearest.getInventory().placeItemBackInInventory(new ItemStack(PART), Prediction.SERVER_ONLY);
		}
	}

	// ---------------------------------------------------------------- growing

	/** How far out its hull goes with {@code grown} blocks of scrap in it. */
	static double radius(int grown) {
		return grown <= 0 ? 0.0 : SMALL + ADDS * grown;
	}

	/** The nearest scrap it can reach, or null: none, or not yet enough to wake it. */
	static @Nullable BlockPos scrap(ServerLevel level, BlockPos pos, int grown) {
		int reach = REACHES + (int) Math.ceil(radius(grown)), found = 0;
		BlockPos best = null;
		if (!Loaded.made(level, pos.offset(-reach, 0, -reach), pos.offset(reach, 0, reach))) {
			return null;
		}
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-reach, -reach, -reach), pos.offset(reach, reach, reach))) {
			if (level.getBlockState(at).is(SCRAP)) {
				found++;
				best = best == null || at.distSqr(pos) < best.distSqr(pos) ? at.immutable() : best;
			}
		}
		return grown > 0 || found >= WAKES ? best : null;
	}

	/** One turn of it at {@code pos}: a block of scrap taken and used, and maybe a soldier sent out. */
	static void turn(ServerLevel level, BlockPos pos, BlockState state) {
		int grown = state.getValue(Part.GROWN);
		BlockPos scrap = scrap(level, pos, grown);
		if (scrap != null) {
			level.levelEvent(2001, scrap, Block.getId(level.getBlockState(scrap)));
			level.setBlockAndUpdate(scrap, Blocks.AIR.defaultBlockState());
			level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.2F, 0.6F);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, scrap.getX() + 0.5, scrap.getY() + 0.5, scrap.getZ() + 0.5, 12, 0.4, 0.4, 0.4, 0.1);
			if (grown < FULL) {
				grown++;
				level.setBlockAndUpdate(pos, state.setValue(Part.GROWN, grown));
				lay(level, pos, grown);
			} else {
				Block.popResource(level, pos.above((int) Math.ceil(radius(grown)) + 1), new ItemStack(Tinkering.ingot(Molten.MENDSTEEL)));
			}
		}
		if (grown >= SOLDIERS && level.isDarkOutside() && level.getDifficulty() != Difficulty.PEACEFUL
			&& level.getNearestPlayer(pos.getX(), pos.getY(), pos.getZ(), NEAR, false) != null && soldiers(level, pos).size() < grown / SOLDIERS) {
			int off = (int) Math.ceil(radius(grown)) + 2;
			LampSoldier soldier = Roots.spawn(level, Roots.spot(level, pos, off, off + 6), pos);
			if (soldier != null) {
				// (its own, and none of a hold's)
				soldier.removeTag(Roots.GUARD);
				soldier.addTag(SMALL_TAG);
			}
		}
	}

	private static List<LampSoldier> soldiers(ServerLevel level, BlockPos pos) {
		return level.getEntitiesOfClass(LampSoldier.class, new AABB(pos).inflate(NEAR), e -> e.isAlive() && e.entityTags().contains(SMALL_TAG));
	}

	/** The hull round {@code pos} as it is with {@code grown} in it: a lumpy shell, put only where there's nothing, and hollowed out as it gets bigger. */
	static void lay(ServerLevel level, BlockPos pos, int grown) {
		double radius = radius(grown);
		int out = (int) Math.ceil(radius) + 1;
		if (!Loaded.made(level, pos.offset(-out, 0, -out), pos.offset(out, 0, out))) {
			return;
		}
		List<LivingEntity> about = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(out));
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-out, -out, -out), pos.offset(out, out, out))) {
			if (at.equals(pos) || level.isOutsideBuildHeight(at)) {
				continue;
			}
			BlockState there = level.getBlockState(at);
			// (lumps two blocks across, so it looks heaped up and not turned on a lathe)
			int lump = Math.floorMod(at.getX() / 2 * 73856093 ^ at.getY() / 2 * 19349663 ^ at.getZ() / 2 * 83492791, 100);
			double off = Math.sqrt(at.distSqr(pos)) + lump * 0.009 - 0.45;
			if (off <= radius && off > radius - THICK) {
				AABB box = new AABB(at);
				if (there.canBeReplaced() && about.stream().noneMatch(e -> e.getBoundingBox().intersects(box))) {
					level.setBlock(at, lump < 9 ? Hull.WELD.defaultBlockState() : Hull.PLATE.defaultBlockState(), Block.UPDATE_ALL);
				}
			} else if (off <= radius - THICK && (there.is(Hull.PLATE) || there.is(Hull.WELD))) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
	}

	/** An operator's: the part set down nearest {@code from} grows to {@code size}. */
	static boolean grow(ServerLevel level, BlockPos from, int size) {
		BlockPos at = null;
		for (BlockPos near : BlockPos.betweenClosed(from.offset(-10, -10, -10), from.offset(10, 10, 10))) {
			if (level.getBlockState(near).is(PART) && (at == null || near.distSqr(from) < at.distSqr(from))) {
				at = near.immutable();
			}
		}
		if (at == null) {
			return false;
		}
		level.setBlockAndUpdate(at, level.getBlockState(at).setValue(Part.GROWN, size));
		for (int i = 1; i <= size; i++) {
			lay(level, at, i);
		}
		return true;
	}

	/** The part, set down. */
	static final class Part extends Block {
		static final IntegerProperty GROWN = IntegerProperty.create("grown", 0, FULL);
		private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 9.0, 13.0);

		Part(Properties properties) {
			super(properties);
			this.registerDefaultState(this.defaultBlockState().setValue(GROWN, 0));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(GROWN);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
			super.onPlace(state, level, pos, old, movedByPiston);
			if (!old.is(this)) {
				level.scheduleTick(pos, this, EVERY);
			}
		}

		@Override
		protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			turn(level, pos, state);
			level.scheduleTick(pos, this, EVERY);
		}

		/** Taken out: whatever it was running drops. */
		@Override
		protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
			super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
			if (!level.getBlockState(pos).is(this)) {
				soldiers(level, pos).forEach(s -> s.drop(level));
			}
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			if (state.getValue(GROWN) > 0 || random.nextInt(6) == 0) {
				level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.3 + random.nextDouble() * 0.4, pos.getY() + 0.6, pos.getZ() + 0.3 + random.nextDouble() * 0.4,
					0.0, 0.05, 0.0);
			}
		}
	}
}
