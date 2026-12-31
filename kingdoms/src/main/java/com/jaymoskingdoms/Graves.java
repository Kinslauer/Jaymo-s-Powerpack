package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Burying the dead (the death and land picks, E4 and E5). Use a shovel on a dead player's body and it is lowered into the
 * ground under a {@link GraveBlock} (the Kitchen's {@code Burial} saves the whole body, so nothing is lost and nothing rots in
 * the ground). Dig the mound out, or lose the block any way at all, and the body lies there again. A buried body is a body for
 * the rite of a new blood ({@link Rebirths}) just the same: the rite digs it up itself. Burial is what the player in Limbo
 * watches their friends do.
 */
public final class Graves {
	// ---- tuning ----
	/** How many uses a burial takes off a shovel. */
	static final int SHOVEL_WEAR = 6;
	/** Graves are looked at this often (ticks): a mound that is gone brings its body up. */
	static final int WATCH_EVERY = 100;

	public static Block GRAVE;
	public static Item GRAVE_ITEM;

	/** One body in the ground: where, whose, when (game day), and the body saved as data. */
	record Grave(long pos, String owner, long day, CompoundTag body) {
		static final Codec<Grave> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("pos").forGetter(Grave::pos),
			Codec.STRING.fieldOf("owner").forGetter(Grave::owner),
			Codec.LONG.fieldOf("day").forGetter(Grave::day),
			CompoundTag.CODEC.fieldOf("body").forGetter(Grave::body)).apply(i, Grave::new));
	}

	private static final AttachmentType<List<Grave>> BURIED = AttachmentRegistry.create(JaymosKingdoms.id("buried_graves"),
		b -> b.persistent(Grave.CODEC.listOf()));

	private Graves() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("grave_mound"));
		GRAVE = Registry.register(BuiltInRegistries.BLOCK, key, new GraveBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).strength(0.6F)
			.sound(SoundType.GRAVEL).noOcclusion().setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("grave_mound"));
		GRAVE_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(GRAVE, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.accept(GRAVE_ITEM));
		DeathCompat.addResting((level, owner) -> {
			BlockPos grave = graveOf(level, owner, Vec3.ZERO, 1.0e8);
			return grave == null ? null : Vec3.atCenterOf(grave);
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(level instanceof ServerLevel server) || !player.getItemInHand(hand).is(ItemTags.SHOVELS) || !DeadBodies.isBody(entity)) {
				return InteractionResult.PASS;
			}
			// any body lying in a hole is covered over; a dead player's is also laid in the ground where it lies
			List<BlockPos> hole = hole(server, entity);
			if (hole == null && !DeadBodies.isPlayerBody(entity)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.grave.no_hole"));
				return InteractionResult.SUCCESS;
			}
			if (hole != null ? fill(server, entity, hole) : bury(server, entity)) {
				player.getItemInHand(hand).hurtAndBreak(SHOVEL_WEAR, player, hand == net.minecraft.world.InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
			} else {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.grave.no_ground"));
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(Graves::watch);
	}

	private static List<Grave> all(ServerLevel level) {
		return level.getAttachedOrElse(BURIED, List.<Grave>of());
	}

	/** A hole is at least this many blocks deep (the body's block and the ones above it, each walled in) and at most this many are filled. */
	static final int HOLE_MIN = 2, HOLE_MAX = 6;
	/** A block of a hole has this many of its four sides walled in by something solid. */
	static final int WALLS_MIN = 3;

	/** A block a hole is open at: air, or something that gives way, with no water or lava in it. */
	static boolean open(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return (state.isAir() || state.canBeReplaced()) && state.getFluidState().isEmpty() && level.getBlockEntity(pos) == null;
	}

	/** Whether at least {@link #WALLS_MIN} of the four sides of {@code pos} are solid: it is in the ground, not on it. */
	static boolean walled(ServerLevel level, BlockPos pos) {
		int walls = 0;
		for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			BlockPos next = pos.relative(side);
			if (level.getBlockState(next).isFaceSturdy(level, next, side.getOpposite())) {
				walls++;
			}
		}
		return walls >= WALLS_MIN;
	}

	/**
	 * The hole {@code body} lies in, from the block it lies in upward, or null if it isn't in one. A hole is a run of open
	 * blocks starting at the body's own, each walled in on at least {@link #WALLS_MIN} sides, with solid ground under the
	 * first. It has to be at least {@link #HOLE_MIN} blocks deep (the body's block and the one above it); where the walls stop
	 * (the open air over the hole) the run ends.
	 */
	static @Nullable List<BlockPos> hole(ServerLevel level, Entity body) {
		BlockPos first = BlockPos.containing(body.getX(), body.getY() + 0.1, body.getZ());
		if (!level.getBlockState(first.below()).isFaceSturdy(level, first.below(), net.minecraft.core.Direction.UP)) {
			return null;
		}
		List<BlockPos> column = new ArrayList<>();
		for (BlockPos at = first; column.size() < HOLE_MAX && open(level, at) && walled(level, at); at = at.above()) {
			column.add(at);
		}
		return column.size() >= HOLE_MIN ? column : null;
	}

	/**
	 * The dirt put back in a hole {@code body} lies in: every dug-out block of it but the top one is filled with the soil
	 * round it (dirt where that isn't soil), the top one is the mound, and the body is laid under it ({@link #lay}).
	 */
	static boolean fill(ServerLevel level, Entity body, List<BlockPos> column) {
		BlockPos top = column.get(column.size() - 1);
		BlockState soil = soilAround(level, column.get(0));
		if (!lay(level, body, top)) {
			return false;
		}
		for (BlockPos pos : column) {
			if (!pos.equals(top)) {
				level.setBlockAndUpdate(pos, soil);
			}
		}
		level.playSound(null, top, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		return true;
	}

	/** The soil that walls {@code pos}: the first dirt-like block beside it, else plain dirt. */
	static BlockState soilAround(ServerLevel level, BlockPos pos) {
		for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			BlockState state = level.getBlockState(pos.relative(side));
			if (state.is(net.minecraft.tags.BlockTags.DIRT) && !state.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)) {
				return state;
			}
		}
		return net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
	}

	/**
	 * Puts a mound at {@code mound} and records {@code body}, saved whole (the Kitchen's {@code Burial}), under it. False if the
	 * body couldn't be saved.
	 */
	public static boolean lay(ServerLevel level, Entity body, BlockPos mound) {
		String owner = DeadBodies.owner(body).map(UUID::toString).orElse("");
		CompoundTag saved = DeadBodies.lower(body);
		if (saved == null) {
			return false;
		}
		List<Grave> graves = new ArrayList<>(all(level));
		graves.add(new Grave(mound.asLong(), owner, level.getGameTime() / 24000L, saved));
		level.setAttached(BURIED, graves);
		level.setBlockAndUpdate(mound, GRAVE.defaultBlockState());
		level.playSound(null, mound, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.ASH, mound.getX() + 0.5, mound.getY() + 0.3, mound.getZ() + 0.5, 14, 0.4, 0.1, 0.4, 0.01);
		return true;
	}

	/** (spirit-stands r9) {@code body} was laid in a pit: if it is one, it is filled over the body. Whether it was. */
	public static boolean layIn(ServerLevel level, Entity body) {
		List<BlockPos> column = hole(level, body);
		return column != null && fill(level, body, column);
	}

	/** Lays {@code body} in the ground under a mound: false if there is no ground or no room for the mound. */
	static boolean bury(ServerLevel level, Entity body) {
		BlockPos at = BlockPos.containing(body.position());
		for (int i = 0; i < 3 && !level.getBlockState(at).isAir() && !level.getBlockState(at).canBeReplaced(); i++) {
			at = at.above();
		}
		BlockState ground = level.getBlockState(at.below());
		if ((!level.getBlockState(at).isAir() && !level.getBlockState(at).canBeReplaced()) || ground.isAir() || !ground.isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)
			|| level.getBlockEntity(at) != null) {
			return false;
		}
		return lay(level, body, at);
	}

	/** The mound at {@code pos} is gone (dug, blown, burnt): its body lies there again. */
	static void opened(ServerLevel level, BlockPos pos) {
		Entity body = exhume(level, pos);
		if (body != null) {
			level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
		}
	}

	/** Takes the grave at {@code pos} out of the ground: the body lies there again, the entry is gone. Null if there was none. */
	public static @Nullable Entity exhume(ServerLevel level, BlockPos pos) {
		List<Grave> graves = new ArrayList<>(all(level));
		for (Grave g : graves) {
			if (g.pos == pos.asLong()) {
				Entity body = DeadBodies.raise(level, g.body, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
				if (body == null) {
					// (the body couldn't be raised: its record stays, so it isn't lost)
					return null;
				}
				graves.remove(g);
				level.setAttached(BURIED, graves);
				if (level.getBlockState(pos).is(GRAVE)) {
					level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
				}
				return body;
			}
		}
		return null;
	}

	/** A grave of {@code owner} within {@code range} of {@code at}, as the place of its mound; null if there is none. */
	static @Nullable BlockPos graveOf(ServerLevel level, UUID owner, Vec3 at, double range) {
		for (Grave g : all(level)) {
			BlockPos pos = BlockPos.of(g.pos);
			if (g.owner.equals(owner.toString()) && Vec3.atCenterOf(pos).distanceToSqr(at) <= range * range) {
				return pos;
			}
		}
		return null;
	}

	/**
	 * (the Unlit's processions, {@link UnlitProcessions}) The mounds within {@code range} of {@code at} laid on day {@code since}
	 * or after, nearest first.
	 */
	public static List<BlockPos> fresh(ServerLevel level, Vec3 at, double range, long since) {
		List<BlockPos> out = new ArrayList<>();
		for (Grave g : all(level)) {
			BlockPos pos = BlockPos.of(g.pos);
			if (g.day >= since && Vec3.atCenterOf(pos).distanceToSqr(at) <= range * range) {
				out.add(pos);
			}
		}
		out.sort(java.util.Comparator.comparingDouble(p -> Vec3.atCenterOf(p).distanceToSqr(at)));
		return out;
	}

	/** Every so often: a mound that is gone (replaced, not broken) brings its body up. */
	private static void watch(MinecraftServer server) {
		if (server.getTickCount() % WATCH_EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			for (Grave g : List.copyOf(all(level))) {
				BlockPos pos = BlockPos.of(g.pos);
				if (com.jaymoskingdoms.Loaded.made(level, pos) && !level.getBlockState(pos).is(GRAVE)) {
					opened(level, pos);
				}
			}
		}
	}
}
