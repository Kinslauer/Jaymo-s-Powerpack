package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import org.jspecify.annotations.Nullable;

/** The fishers roofed the watch's sleeping berths after a storm washed the blades away.
 * The smith keeps the loan rack above the tide now, under the lamp. */
final class ShorePost {
	private static final AttachmentType<Map<String, BlockPos>> POSTS = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_posts"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	private ShorePost() {}

	/** Register the saved level data before any world is read. */
	static void register() {}

	static @Nullable BlockPos at(ServerLevel level, Faction f) {
		BlockPos p = level.getAttachedOrElse(POSTS, Map.of()).get(Integer.toString(f.id()));
		return p != null && level.isPositionEntityTicking(p) && level.getBlockState(p).is(Blocks.SPRUCE_PLANKS) ? p : null;
	}

	static void establish(ServerLevel level, Faction f, BlockPos beach) {
		String key = Integer.toString(f.id());
		var posts = level.getAttachedOrElse(POSTS, Map.of());
		if (posts.containsKey(key)) {
			return;
		}
		for (int i = 0; i < 24; i++) {
			BlockPos p = beach.offset(level.getRandom().nextInt(19) - 9, 0, level.getRandom().nextInt(19) - 9);
			Faction land = Factions.at(level.getServer(), level, p);
			if ((land != null && land.id() != f.id()) || !clear(level, p)) {
				continue;
			}
			boolean dark = (f.id() & 1) == 0;
			for (int x = -2; x <= 2; x++) {
				for (int z = -1; z <= 2; z++) {
					BlockPos floor = p.offset(x, 0, z);
					level.setBlockAndUpdate(floor, (x == 0 || (x + z) % 3 != 0 ? Blocks.SPRUCE_PLANKS : Blocks.OAK_PLANKS).defaultBlockState());
					if (z == 2) {
						continue;
					}
					if (Math.abs(x) == 2 && z != 0) {
						for (int h = 1; h <= 3; h++) {
							level.setBlockAndUpdate(floor.above(h), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
						}
					}
					level.setBlockAndUpdate(floor.above(4), (dark ? Blocks.DARK_OAK_SLAB : Blocks.SPRUCE_SLAB).defaultBlockState());
				}
			}
			for (int x : new int[]{-1, 1}) {
				level.setBlockAndUpdate(p.offset(x, 1, -1), Blocks.HAY_BLOCK.defaultBlockState());
			}
			level.setBlockAndUpdate(p.offset(0, 1, -1), Blocks.BARREL.defaultBlockState());
			level.setBlockAndUpdate(p.offset(0, 2, -1), Blocks.SPRUCE_SHELF.defaultBlockState().setValue(ShelfBlock.FACING, Direction.SOUTH));
			level.setBlockAndUpdate(p.offset(0, 3, -1), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
			var next = new HashMap<>(posts);
			next.put(key, p);
			level.setAttached(POSTS, Map.copyOf(next));
			return;
		}
	}

	// Never clear terrain, water or an existing building. Leave the apron open to the beach.
	private static boolean clear(ServerLevel level, BlockPos p) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -1; z <= 2; z++) {
				BlockPos q = p.offset(x, 0, z);
				if (!level.isPositionEntityTicking(q) || !level.getBlockState(q.below()).is(Blocks.SAND)) {
					return false;
				}
				for (int y = 0; y <= 4; y++) {
					if (!level.getBlockState(q.above(y)).isAir()) {
						return false;
					}
				}
			}
		}
		return level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
			new net.minecraft.world.phys.AABB(p).inflate(2, 0, 2).expandTowards(0, 4, 0)).isEmpty();
	}

	static ItemStack issue(ServerLevel level, Faction town) {
		BlockPos p = at(level, town);
		if (p != null && level.getBlockEntity(p.offset(0, 2, -1)) instanceof ShelfBlockEntity rack) {
			for (int i = 0; i < rack.getItems().size(); i++) {
				ItemStack item = rack.getItems().get(i);
				if (item.is(ItemTags.SWORDS) || item.is(ItemTags.AXES)) {
					ItemStack taken = rack.removeItem(i, 1);
					rack.setChanged();
					return taken;
				}
			}
		}
		return ItemStack.EMPTY;
	}
}
