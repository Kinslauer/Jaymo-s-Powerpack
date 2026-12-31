package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A sapling that grows into a house (Andy's pick, 2026-12-30): a gift from the people you've got away from the Reef King ({@link Taken}),
 * for the third of them and for every tenth after. Planted in open ground, it lights up once it's dark, and by morning it's a hollow oak
 * with a door, a bed, a loft and a lamp, the door on the side it was planted from. Nothing already built is touched: with no room it
 * waits, and says so.
 */
public final class HollowSapling extends VegetationBlock {
	// ---- tuning ----
	/** The gift: the first of them you free this many, then every this many more. */
	private static final int FIRST = 3, EACH = 10;
	/** How wide the trunk is (half, in blocks) at the foot and at the top, how high it goes, where the loft is, and the crown's size. */
	private static final double FOOT = 4.7, TOP = 3.6, CROWN_WIDE = 8.4, CROWN_HIGH = 5.2;
	private static final int HIGH = 12, LOFT = 5, CROWN = 14;
	/** How often it looks at the sky (ticks). */
	private static final int LOOKS = 60;
	private static final int GREEN = 0x9BE08A;

	/** It has seen the night, and only waits for morning. */
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	/** The side the door will be on. */
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 13.0, 13.0);

	/** On a player: how many they've had back from him, for the gift. */
	private static final AttachmentType<Integer> SAVED = AttachmentRegistry.create(JaymosPowers.id("hollow_sapling_saved"), b -> b.persistent(Codec.INT).copyOnDeath());

	public static Block BLOCK;
	public static Item ITEM;

	private HollowSapling(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(LIT, false).setValue(FACING, Direction.SOUTH));
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("hollow_sapling"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new HollowSapling(BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).noCollision().instabreak()
			.sound(SoundType.GRASS).pushReaction(PushReaction.POPPED).lightLevel(state -> state.getValue(LIT) ? 9 : 0).setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosPowers.id("hollow_sapling"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(BLOCK, new Item.Properties().setId(item).stacksTo(16).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.accept(new ItemStack(ITEM)));
		Taken.FREED.add((mob, by) -> {
			if (by != null && mob.level() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD && ShellNights.takeable(mob)) {
				thanks(level, mob, by);
			}
		});
	}

	/** Somebody {@code by} got back has something for them. */
	private static void thanks(ServerLevel level, Mob mob, ServerPlayer by) {
		int saved = by.getAttachedOrElse(SAVED, 0) + 1;
		by.setAttached(SAVED, saved);
		if (due(saved)) {
			mob.spawnAtLocation(level, new ItemStack(ITEM));
			level.sendParticles(MagicFx.wisp(GREEN, 1.0F), mob.getX(), mob.getY() + 1.0, mob.getZ(), 14, 0.4, 0.5, 0.4, 0.02);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}
	}

	/** Called by Kingdoms (reflection): {@code by} got {@code mob} ashore off a ship of his ({@code ShellWreck}). */
	public static void saved(Mob mob, ServerPlayer by) {
		if (mob.level() instanceof ServerLevel level) {
			thanks(level, mob, by);
		}
	}

	static boolean due(int saved) {
		return saved == FIRST || saved > FIRST && (saved - FIRST) % EACH == 0;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIT, FACING);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.SUBSTRATE_OVERWORLD);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
		super.setPlacedBy(level, pos, state, by, stack);
		if (level instanceof ServerLevel server) {
			server.scheduleTick(pos, this, LOOKS);
			if (by instanceof ServerPlayer player && !room(server, pos)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.hollow_sapling.room").withStyle(ChatFormatting.GRAY));
			}
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.scheduleTick(pos, this, LOOKS);
		boolean day = day(level);
		if (!state.getValue(LIT)) {
			if (!day) {
				level.setBlock(pos, state.setValue(LIT, true), Block.UPDATE_ALL);
				level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.2F);
			}
			return;
		}
		level.sendParticles(MagicFx.wisp(GREEN, 0.8F), pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 3, 0.25, 0.25, 0.25, 0.01);
		if (day && room(level, pos)) {
			grow(level, pos, state.getValue(FACING));
		}
	}

	/** By the clock, not the sky: under his black it's day all the same. */
	private static boolean day(ServerLevel level) {
		long hour = Math.floorMod(level.getOverworldClockTime(), 24_000L);
		return hour < 12_500L || hour > 23_400L;
	}

	// ---- the house ---------------------------------------------------------------------------------------------------

	private static double wide(int y) {
		return FOOT + (TOP - FOOT) * Math.min(1.0, y / (double) HIGH) + (y <= 0 ? 0.6 : 0.0);
	}

	/** Whether nothing anybody put there is in the way of the trunk (plants, snow and leaves give way). */
	static boolean room(ServerLevel level, BlockPos pos) {
		int r = (int) Math.ceil(FOOT);
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-r, 0, -r), pos.offset(r, HIGH, r))) {
			int dx = at.getX() - pos.getX(), dy = at.getY() - pos.getY(), dz = at.getZ() - pos.getZ();
			// (rising ground may lean against its foot)
			if (dx * dx + dz * dz <= wide(dy) * wide(dy) && !gives(level, at) && !(dy <= 1 && level.getBlockState(at).is(BlockTags.DIRT))) {
				return false;
			}
		}
		return true;
	}

	private static boolean gives(LevelReader level, BlockPos at) {
		BlockState state = level.getBlockState(at);
		return state.isAir() || state.is(BLOCK) || state.is(BlockTags.LEAVES) || state.canBeReplaced() && state.getFluidState().isEmpty() || state.is(BlockTags.REPLACEABLE_BY_TREES);
	}

	/** Up it goes round {@code pos}, its door toward {@code door}. */
	static void grow(ServerLevel level, BlockPos pos, Direction door) {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		RandomSource random = level.getRandom();
		BlockState bark = Blocks.OAK_WOOD.defaultBlockState(), moss = Blocks.MOSS_BLOCK.defaultBlockState(), air = Blocks.AIR.defaultBlockState(), planks = Blocks.OAK_PLANKS.defaultBlockState();
		int r = (int) Math.ceil(FOOT) + 1;
		for (int dy = -1; dy <= HIGH; dy++) {
			double out = wide(dy), in = out - 1.15;
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					double d = Math.sqrt(dx * dx + dz * dz);
					BlockPos at = pos.offset(dx, dy, dz);
					if (d > out) {
						continue;
					}
					if (dy == -1) {
						// (its floor, and roots that reach down till they find the ground)
						level.setBlock(at, d <= in ? planks : bark, flags);
						for (BlockPos down = at.below(); d > in && at.getY() - down.getY() < 5 && gives(level, down); down = down.below()) {
							level.setBlock(down, bark, flags);
						}
					} else if (d > in) {
						level.setBlock(at, random.nextInt(9) == 0 ? moss : bark, flags);
					} else if (dy == HIGH) {
						level.setBlock(at, bark, flags);
					} else if (dy == LOFT) {
						level.setBlock(at, planks, flags);
					} else {
						level.setBlock(at, air, flags);
					}
				}
			}
		}
		crown(level, pos, random, flags);
		furnish(level, pos, door);
		// whoever slept beside it is inside now, and stands on the floor
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(FOOT, 2.0, FOOT))) {
			if (body.position().subtract(Vec3.atBottomCenterOf(pos)).multiply(1.0, 0.0, 1.0).length() > FOOT - 2.0) {
				Vec3 way = Vec3.atBottomCenterOf(pos.relative(door, 7));
				body.teleportTo(way.x, Math.max(way.y, body.getY()), way.z);
			}
		}
		Vec3 middle = Vec3.atBottomCenterOf(pos);
		MagicFx.ring(level, middle.add(0.0, 0.3, 0.0), 10.0F, GREEN);
		MagicFx.blast(level, middle.add(0.0, CROWN, 0.0), 8.0F, GREEN);
		level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.CREAKING_SPAWN, SoundSource.BLOCKS, 2.0F, 0.6F);
		level.playSound(null, middle.x, middle.y + 6.0, middle.z, SoundEvents.AZALEA_LEAVES_PLACE, SoundSource.BLOCKS, 2.0F, 0.6F);
	}

	private static void crown(ServerLevel level, BlockPos pos, RandomSource random, int flags) {
		BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		int w = (int) Math.ceil(CROWN_WIDE), h = (int) Math.ceil(CROWN_HIGH);
		for (int dy = -h; dy <= h; dy++) {
			for (int dx = -w; dx <= w; dx++) {
				for (int dz = -w; dz <= w; dz++) {
					double d = (dx * dx + dz * dz) / (CROWN_WIDE * CROWN_WIDE) + dy * dy / (CROWN_HIGH * CROWN_HIGH);
					if (d > 1.0 || d > 0.72 && random.nextInt(3) == 0) {
						continue;
					}
					BlockPos at = pos.offset(dx, CROWN + dy, dz);
					if (level.getBlockState(at).isAir()) {
						level.setBlock(at, leaves, flags);
					}
				}
			}
		}
		// boughs under the leaves, with a lamp hung from each
		for (Direction way : Direction.Plane.HORIZONTAL) {
			for (int i = 3; i <= 6; i++) {
				level.setBlock(pos.relative(way, i).above(HIGH - 2 + i / 3), Blocks.OAK_WOOD.defaultBlockState(), flags);
			}
			BlockPos lamp = pos.relative(way, 6).above(HIGH - 1);
			if (level.getBlockState(lamp).isAir() || level.getBlockState(lamp).is(BlockTags.LEAVES)) {
				level.setBlock(lamp, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), flags);
			}
		}
	}

	private static void furnish(ServerLevel level, BlockPos pos, Direction door) {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		// the way in: straight through the bark, with the door on its inner side
		int wall = (int) Math.floor(wide(0));
		for (int i = wall - 1; i <= wall + 1; i++) {
			for (int up = 0; up <= 1; up++) {
				level.setBlock(pos.relative(door, i).above(up), Blocks.AIR.defaultBlockState(), flags);
			}
		}
		BlockPos sill = pos.relative(door, wall);
		for (Direction side : new Direction[] {door.getClockWise(), door.getCounterClockWise()}) {
			level.setBlock(sill.relative(side), Blocks.OAK_WOOD.defaultBlockState(), flags);
			level.setBlock(sill.relative(side).above(), Blocks.OAK_WOOD.defaultBlockState(), flags);
		}
		level.setBlock(sill.above(2), Blocks.OAK_WOOD.defaultBlockState(), flags);
		level.setBlock(sill.below(), Blocks.OAK_WOOD.defaultBlockState(), flags);
		BlockState doors = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, door.getOpposite());
		level.setBlock(sill, doors.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), flags);
		level.setBlock(sill.above(), doors.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), flags);
		// the ladder on the back wall, up through the loft
		Direction back = door.getOpposite();
		int far = 0;
		while (far < 6 && level.getBlockState(pos.relative(back, far + 1).above(LOFT + 1)).isAir()) {
			far++;
		}
		for (int up = 0; up <= LOFT; up++) {
			BlockPos rung = pos.relative(back, far).above(up);
			level.setBlock(rung.relative(back), Blocks.OAK_WOOD.defaultBlockState(), flags);
			level.setBlock(rung, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, door), flags);
		}
		// windows either side, a lamp, a barrel, and a bed in the loft
		for (Direction side : new Direction[] {door.getClockWise(), door.getCounterClockWise()}) {
			for (int up : new int[] {2, LOFT + 2}) {
				int w = 0;
				while (w < 6 && level.getBlockState(pos.relative(side, w).above(up)).isAir()) {
					w++;
				}
				for (int i = w; i <= w + 1; i++) {
					if (level.getBlockState(pos.relative(side, i).above(up)).is(Blocks.OAK_WOOD) || level.getBlockState(pos.relative(side, i).above(up)).is(Blocks.MOSS_BLOCK)) {
						level.setBlock(pos.relative(side, i).above(up), (i == w ? Blocks.GLASS : Blocks.AIR).defaultBlockState(), flags);
					}
				}
			}
		}
		level.setBlock(pos.above(LOFT - 1), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), flags);
		level.setBlock(pos.above(HIGH - 1), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), flags);
		level.setBlock(pos.relative(door.getClockWise(), 2).relative(back), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(pos.relative(door.getCounterClockWise(), 2).relative(back), Blocks.CRAFTING_TABLE.defaultBlockState(), flags);
		BlockPos foot = pos.above(LOFT + 1).relative(door.getClockWise());
		BlockState bed = Blocks.BED.pick(net.minecraft.world.item.DyeColor.GREEN).defaultBlockState().setValue(BedBlock.FACING, door);
		level.setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), flags);
		level.setBlock(foot.relative(door), bed.setValue(BedBlock.PART, BedPart.HEAD), flags);
	}
}
