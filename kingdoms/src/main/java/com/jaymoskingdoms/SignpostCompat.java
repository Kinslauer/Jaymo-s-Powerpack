package com.jaymoskingdoms;

import gollorum.signpost.PlayerHandle;
import gollorum.signpost.blockpartdata.Overlay;
import gollorum.signpost.blockpartdata.types.LargeSignBlockPart;
import gollorum.signpost.blockpartdata.types.PostBlockPart;
import gollorum.signpost.blockpartdata.types.SignBlockPart;
import gollorum.signpost.blockpartdata.types.SmallShortSignBlockPart;
import gollorum.signpost.blockpartdata.types.SmallWideSignBlockPart;
import gollorum.signpost.minecraft.block.PostBlock;
import gollorum.signpost.minecraft.block.tiles.PostTile;
import gollorum.signpost.minecraft.data.ModelTypeRegistry;
import gollorum.signpost.minecraft.data.PostData;
import gollorum.signpost.utils.AngleProvider;
import gollorum.signpost.utils.BlockPartInstance;
import gollorum.signpost.utils.NameProvider;
import gollorum.signpost.utils.math.Angle;
import gollorum.signpost.utils.math.geometry.Vector3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Optional integration with Gollorum's Signpost mod: places per-realm signpost variations for road milestones
 * ({@link Roads}), construction sites ({@link Construction}) and wayside inns ({@link WaysideInns}), and lets
 * {@link Milestones} read and interact with them alongside vanilla signs.
 *
 * <p>All Signpost classes live inside {@link Impl} so nothing is class-loaded when Signpost is absent.
 */
final class SignpostCompat {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("signpost");

	private SignpostCompat() {
	}

	static boolean loaded() {
		return LOADED;
	}

	static boolean isSignpost(BlockState state) {
		return LOADED && Impl.isSignpost(state);
	}

	static boolean isSignpost(Level level, BlockPos pos) {
		return LOADED && Impl.isSignpost(level, pos);
	}

	/** Reads the visible text from a Signpost block's sign boards (for {@link Milestones}), or null if none. */
	static @Nullable String text(ServerLevel level, BlockPos pos) {
		return LOADED ? Impl.text(level, pos) : null;
	}

	/**
	 * Places a two-block-tall realm-styled road milestone: a post at {@code base} and a post with two directional
	 * wide signs at {@code top} — the upper pointing toward {@code there} with distance, the lower pointing back
	 * toward {@code here}.
	 */
	static boolean placeRoadMilestone(ServerLevel level, BlockPos base, BlockPos top, Faction here, Faction there, BlockPos towardPos, int blocks) {
		return LOADED && Impl.placeRoadMilestone(level, base, top, here, there, towardPos, blocks);
	}

	/**
	 * Places a realm-styled large signpost at a construction site, facing {@code facing}. Uses two blocks
	 * ({@code pos} and {@code pos.above()}) when the block above is clear, else one block at {@code pos}.
	 * Returns all placed positions so {@link Construction} can pull them as stakes when the build finishes.
	 */
	static List<BlockPos> placeBuildSign(ServerLevel level, BlockPos pos, Direction facing, Faction faction, String[] lines) {
		return LOADED ? Impl.placeBuildSign(level, pos, facing, faction, lines) : List.of();
	}

	/** Places a biome-styled large signpost for a wayside inn, facing {@code facing}. */
	static boolean placeInnSign(ServerLevel level, BlockPos pos, Direction facing, int seed, String[] lines) {
		return LOADED && Impl.placeInnSign(level, pos, facing, seed, lines);
	}

	private static final class Impl {
		private static final int DARK_INK = 0x1A1410;
		private static final int LIGHT_INK = 0xF2E8D5;

		private record Style(String modelType, @Nullable Overlay overlay, int ink) {
		}

		// Per-climate pools of Signpost model types so every realm matches its land while neighbouring realms
		// in the same climate still carry their own distinct variation.
		private static final Style[] PLAINS = {
			new Style("oak", null, DARK_INK),
			new Style("stone", null, DARK_INK),
			new Style("birch", null, DARK_INK),
			new Style("andesite", null, DARK_INK),
			new Style("iron", null, DARK_INK)
		};
		private static final Style[] TAIGA = {
			new Style("spruce", null, LIGHT_INK),
			new Style("darkoak", null, LIGHT_INK),
			new Style("tuff", null, LIGHT_INK),
			new Style("deepslate", null, LIGHT_INK),
			new Style("stone", null, DARK_INK)
		};
		private static final Style[] SNOWY = {
			new Style("spruce", Overlay.Snow, LIGHT_INK),
			new Style("diorite", Overlay.Snow, DARK_INK),
			new Style("pale_oak", Overlay.Snow, DARK_INK),
			new Style("deepslate", Overlay.Snow, LIGHT_INK)
		};
		private static final Style[] SAVANNA = {
			new Style("acacia", null, DARK_INK),
			new Style("granite", null, DARK_INK),
			new Style("sandstone", null, DARK_INK),
			new Style("bamboo", null, DARK_INK)
		};
		private static final Style[] DESERT = {
			new Style("sandstone", null, DARK_INK),
			new Style("red_sandstone", null, DARK_INK),
			new Style("jungle", null, DARK_INK),
			new Style("acacia", null, DARK_INK)
		};
		private static final Style[] BADLANDS = {
			new Style("red_sandstone", null, DARK_INK),
			new Style("darkoak", null, LIGHT_INK),
			new Style("acacia", null, DARK_INK),
			new Style("granite", null, DARK_INK)
		};
		private static final Style[] JUNGLE = {
			new Style("jungle", Overlay.Vine, DARK_INK),
			new Style("bamboo", null, DARK_INK),
			new Style("mangrove", Overlay.Vine, LIGHT_INK),
			new Style("stone", Overlay.Vine, DARK_INK)
		};
		private static final Style[] SWAMP = {
			new Style("mangrove", Overlay.Vine, LIGHT_INK),
			new Style("darkoak", Overlay.Vine, LIGHT_INK),
			new Style("tuff", Overlay.Vine, LIGHT_INK),
			new Style("spruce", Overlay.Vine, LIGHT_INK)
		};
		private static final Style[] CHERRY = {
			new Style("cherry", null, DARK_INK),
			new Style("bamboo", null, DARK_INK),
			new Style("pale_oak", null, DARK_INK),
			new Style("diorite", null, DARK_INK)
		};

		private static Style[] pool(Climate climate) {
			return switch (climate) {
				case TAIGA -> TAIGA;
				case SNOWY -> SNOWY;
				case SAVANNA -> SAVANNA;
				case DESERT -> DESERT;
				case BADLANDS -> BADLANDS;
				case JUNGLE -> JUNGLE;
				case SWAMP -> SWAMP;
				case CHERRY -> CHERRY;
				default -> PLAINS;
			};
		}

		private static Style styleFor(ServerLevel level, Faction faction) {
			Style[] choices = pool(Climate.at(level, faction.seat()));
			return choices[Math.floorMod(faction.id(), choices.length)];
		}

		private static Style styleAt(ServerLevel level, BlockPos pos, int seed) {
			Style[] choices = pool(Climate.at(level, pos));
			return choices[Math.floorMod(seed, choices.length)];
		}

		static boolean isSignpost(BlockState state) {
			return state.getBlock() instanceof PostBlock;
		}

		static boolean isSignpost(Level level, BlockPos pos) {
			return level.getBlockEntity(pos) instanceof PostTile;
		}

		static @Nullable String text(ServerLevel level, BlockPos pos) {
			if (!(level.getBlockEntity(pos) instanceof PostTile tile)) {
				return null;
			}
			StringBuilder out = new StringBuilder();
			for (BlockPartInstance inst : tile.getParts()) {
				if (inst.blockPart() instanceof SmallWideSignBlockPart wide) {
					appendLine(out, wide.getText().get());
				} else if (inst.blockPart() instanceof SmallShortSignBlockPart shrt) {
					appendLine(out, shrt.getText().get());
				} else if (inst.blockPart() instanceof LargeSignBlockPart large) {
					for (NameProvider line : large.getText()) {
						appendLine(out, line.get());
					}
				}
			}
			return out.isEmpty() ? null : out.toString();
		}

		private static void appendLine(StringBuilder out, @Nullable String s) {
			if (s == null) {
				return;
			}
			String trimmed = s.strip();
			if (!trimmed.isEmpty()) {
				if (!out.isEmpty()) {
					out.append(' ');
				}
				out.append(trimmed);
			}
		}

		private static @Nullable PostTile placePost(ServerLevel level, BlockPos pos, Direction facing, Style style) {
			ResourceKey<PostBlock.ModelType> key = PostBlock.modelTypeKey(style.modelType());
			PostBlock.ModelType model = ModelTypeRegistry.getOrFallbackModelType(level.registryAccess(), key, () -> PostBlock.MaterialType.Wood);
			BlockState state = model.materialType().getBlock().defaultBlockState().setValue(PostBlock.Facing, facing);
			level.setBlock(pos, state, Block.UPDATE_ALL);
			if (!(level.getBlockEntity(pos) instanceof PostTile tile)) {
				return null;
			}
			tile.readData(new PostData(Optional.of(key), Map.of()), level.registryAccess(), key);
			tile.addPart(new BlockPartInstance(new PostBlockPart(model.postTexture()), Vector3.ZERO), ItemStack.EMPTY, PlayerHandle.Invalid, false);
			return tile;
		}

		private static void sync(ServerLevel level, BlockPos pos, PostTile tile) {
			tile.setChanged();
			BlockState state = level.getBlockState(pos);
			level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
		}

		private static Angle angleFacing(Direction facing) {
			Direction right = facing.getCounterClockWise();
			return Angle.between(right.getStepX(), right.getStepZ(), 1.0F, 0.0F);
		}

		private static NameProvider[] fourLines(String[] lines) {
			NameProvider[] out = new NameProvider[4];
			for (int i = 0; i < 4; i++) {
				String s = i < lines.length && lines[i] != null ? lines[i] : "";
				out[i] = new NameProvider.Literal(s);
			}
			return out;
		}

		static boolean placeRoadMilestone(ServerLevel level, BlockPos base, BlockPos top, Faction here, Faction there, BlockPos towardPos, int blocks) {
			Style style = styleFor(level, here);
			Direction facing = Direction.getApproximateNearest(towardPos.getX() - top.getX(), 0, towardPos.getZ() - top.getZ());
			if (facing.getAxis() == Direction.Axis.Y) {
				facing = Direction.NORTH;
			}
			PostTile lower = placePost(level, base, facing, style);
			PostTile upper = placePost(level, top, facing, style);
			if (lower == null || upper == null) {
				return false;
			}
			ResourceKey<PostBlock.ModelType> key = upper.modelTypeKey();
			PostBlock.ModelType model = upper.modelType();
			Optional<Overlay> overlay = Optional.ofNullable(style.overlay());

			Angle toThere = SignBlockPart.pointingAt(top, towardPos);
			String thereLabel = there.name() + " (" + blocks + "m)";
			SmallWideSignBlockPart outSign = new SmallWideSignBlockPart(
				new AngleProvider.Literal(toThere),
				new NameProvider.Literal(thereLabel),
				false,
				model.mainTexture(),
				model.secondaryTexture(),
				overlay,
				style.ink(),
				Optional.empty(),
				Optional.empty(),
				key,
				true,
				false);
			upper.addPart(new BlockPartInstance(outSign, new Vector3(0.0F, 0.75F, 0.0F)), ItemStack.EMPTY, PlayerHandle.Invalid, false);

			Angle toHere = SignBlockPart.pointingAt(top, here.seat());
			SmallWideSignBlockPart backSign = new SmallWideSignBlockPart(
				new AngleProvider.Literal(toHere),
				new NameProvider.Literal(here.name()),
				false,
				model.mainTexture(),
				model.secondaryTexture(),
				overlay,
				style.ink(),
				Optional.empty(),
				Optional.empty(),
				key,
				true,
				false);
			upper.addPart(new BlockPartInstance(backSign, new Vector3(0.0F, 0.25F, 0.0F)), ItemStack.EMPTY, PlayerHandle.Invalid, false);

			sync(level, base, lower);
			sync(level, top, upper);
			return true;
		}

		static List<BlockPos> placeBuildSign(ServerLevel level, BlockPos pos, Direction facing, Faction faction, String[] lines) {
			if (facing.getAxis() == Direction.Axis.Y) {
				facing = Direction.NORTH;
			}
			Style style = styleFor(level, faction);
			List<BlockPos> placed = new ArrayList<>(2);
			BlockPos above = pos.above();
			BlockState aboveState = level.getBlockState(above);
			boolean tall = (aboveState.isAir() || aboveState.canBeReplaced()) && aboveState.getFluidState().isEmpty();

			BlockPos signPos = tall ? above : pos;
			if (tall) {
				PostTile lower = placePost(level, pos, facing, style);
				if (lower == null) {
					return List.of();
				}
				sync(level, pos, lower);
				placed.add(pos);
			}
			PostTile tile = placePost(level, signPos, facing, style);
			if (tile == null) {
				return placed;
			}
			ResourceKey<PostBlock.ModelType> key = tile.modelTypeKey();
			PostBlock.ModelType model = tile.modelType();
			LargeSignBlockPart board = new LargeSignBlockPart(
				new AngleProvider.Literal(angleFacing(facing)),
				fourLines(lines),
				false,
				model.mainTexture(),
				model.secondaryTexture(),
				Optional.ofNullable(style.overlay()),
				style.ink(),
				Optional.empty(),
				Optional.empty(),
				key,
				true,
				false);
			tile.addPart(new BlockPartInstance(board, new Vector3(0.0F, 0.5F, 0.0F)), ItemStack.EMPTY, PlayerHandle.Invalid, false);
			sync(level, signPos, tile);
			placed.add(signPos);
			return placed;
		}

		static boolean placeInnSign(ServerLevel level, BlockPos pos, Direction facing, int seed, String[] lines) {
			if (facing.getAxis() == Direction.Axis.Y) {
				facing = Direction.NORTH;
			}
			Style style = styleAt(level, pos, seed);
			PostTile tile = placePost(level, pos, facing, style);
			if (tile == null) {
				return false;
			}
			ResourceKey<PostBlock.ModelType> key = tile.modelTypeKey();
			PostBlock.ModelType model = tile.modelType();
			LargeSignBlockPart board = new LargeSignBlockPart(
				new AngleProvider.Literal(angleFacing(facing)),
				fourLines(lines),
				false,
				model.mainTexture(),
				model.secondaryTexture(),
				Optional.ofNullable(style.overlay()),
				style.ink(),
				Optional.empty(),
				Optional.empty(),
				key,
				true,
				false);
			tile.addPart(new BlockPartInstance(board, new Vector3(0.0F, 0.5F, 0.0F)), ItemStack.EMPTY, PlayerHandle.Invalid, false);
			sync(level, pos, tile);
			return true;
		}
	}
}
