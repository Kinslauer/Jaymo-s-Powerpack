package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A tale's book is found where someone left it (Andy's beat sheet, 2026-12-02, a book or diary found):
 * <ul>
 * <li>"The body is staged: clutching the book, sat against a tree, a last line scratched on the wall above." A creature a
 * tale writes its book on (the drowned, a witch, a risen villager) carries it in its off hand, to be seen, and drops it.
 * Where a ruin's chest holds one, its writer's bones lie beside it (against a tree's trunk, if there's one by), and the
 * book's last line is scratched on a board on the wall above.</li>
 * <li>"Reading the last page triggers a short shot of where it points (the fork, the ford) as if remembered": once the
 * book has started its tale, turning to its last page and closing it, the view swings that way a moment ({@link Shot},
 * the client's {@code TaleBookShot}).</li>
 * </ul>
 */
public final class TaleBooks {
	/** On a creature once it's been looked over for a book to carry (so it's rolled once). */
	static final String ROLLED = "jaymoskingdoms.tale_book_rolled";
	/** How far round a ruin's chest a tree trunk may stand for the bones to sit against, and the wall for the line (blocks). */
	static final int TREE_NEAR = 5, WALL_NEAR = 3;
	/** The scratched line: at most this many rows of this many letters (a sign's). */
	static final int ROWS = 4, ROW_LETTERS = 15;

	/** Where a book that started a tale points: the client turns there, as if remembering, after its last page. */
	public record Shot(double x, double y, double z) implements CustomPacketPayload {
		public static final Type<Shot> TYPE = new Type<>(JaymosKingdoms.id("tale_book_shot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
			},
			buf -> new Shot(buf.readDouble(), buf.readDouble(), buf.readDouble()));

		@Override
		public Type<Shot> type() {
			return TYPE;
		}
	}

	private TaleBooks() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Shot.TYPE, Shot.CODEC);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && level == Factions.level(level.getServer())) {
				clutch(level, mob);
			}
		});
	}

	/** A creature a tale's book may be found on is rolled for one, once; one that gets it holds it, and drops it. */
	private static void clutch(ServerLevel level, Mob mob) {
		if (mob.entityTags().contains(ROLLED) || mob.isBaby()) {
			return;
		}
		mob.addTag(ROLLED);
		if (!mob.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
			return;
		}
		ItemStack book = Tales.bookFor("", mob, level.getRandom());
		if (!book.isEmpty()) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, book);
			mob.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
		}
	}

	/** {@code player} began the tale in a book: where it points, for the client's look that way after the last page. */
	static void pointed(ServerPlayer player, BlockPos at) {
		if (ServerPlayNetworking.canSend(player, Shot.TYPE)) {
			ServerPlayNetworking.send(player, new Shot(at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5));
		}
	}

	/** A ruin's chest at {@code chest} gave up {@code book}: its writer's bones beside it, its last line on the wall above. */
	static void staged(ServerLevel level, BlockPos chest, ItemStack book) {
		level.getServer().execute(() -> {
			if (!Loaded.made(level, chest.offset(-TREE_NEAR - 1, 0, -TREE_NEAR - 1), chest.offset(TREE_NEAR + 1, 0, TREE_NEAR + 1))) {
				return;
			}
			bones(level, chest);
			scratched(level, chest, lastLine(book));
		});
	}

	/** A skull on the floor by the chest, or at the foot of a tree's trunk near it, facing out. */
	private static void bones(ServerLevel level, BlockPos chest) {
		BlockPos at = null;
		for (BlockPos p : BlockPos.betweenClosed(chest.offset(-TREE_NEAR, -1, -TREE_NEAR), chest.offset(TREE_NEAR, 2, TREE_NEAR))) {
			if (level.getBlockState(p).is(BlockTags.LOGS)) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos foot = p.relative(d);
					if (level.getBlockState(foot).isAir() && level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) {
						at = foot.immutable();
						break;
					}
				}
				if (at != null) {
					break;
				}
			}
		}
		if (at == null) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos side = chest.relative(d);
				if (level.getBlockState(side).isAir() && level.getBlockState(side.below()).isFaceSturdy(level, side.below(), Direction.UP)) {
					at = side;
					break;
				}
			}
		}
		if (at != null) {
			int facing = level.getRandom().nextInt(16);
			level.setBlockAndUpdate(at, Blocks.SKELETON_SKULL.defaultBlockState().setValue(SkullBlock.ROTATION, facing));
		}
	}

	/** The book's last line, scratched on a board on the wall above the chest (only on bare wall, by air). */
	private static void scratched(ServerLevel level, BlockPos chest, String line) {
		if (line.isEmpty()) {
			return;
		}
		for (int up = 1; up <= WALL_NEAR; up++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos at = chest.above(up);
				BlockPos wall = at.relative(d.getOpposite());
				if (!level.getBlockState(at).isAir() || !level.getBlockState(wall).isFaceSturdy(level, wall, d)) {
					continue;
				}
				BlockState sign = Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, d);
				level.setBlockAndUpdate(at, sign);
				if (level.getBlockEntity(at) instanceof SignBlockEntity be) {
					List<Component> rows = rows(line);
					be.setText(new SignText(rows, rows, DyeColor.GRAY, false), SignTextSlot.FRONT);
					be.setWaxed(true);
				}
				return;
			}
		}
	}

	/** The last sentence of {@code book}'s last page. */
	static String lastLine(ItemStack book) {
		WrittenBookContent content = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
		if (content == null || content.pages().isEmpty()) {
			return "";
		}
		String page = content.pages().getLast().raw().getString().trim();
		String[] sentences = page.split("(?<=[.!?])\\s+");
		return sentences[sentences.length - 1].trim();
	}

	/** {@code line} broken into a sign's rows (cut short with "..." if it won't fit). */
	private static List<Component> rows(String line) {
		List<Component> out = new ArrayList<>();
		StringBuilder row = new StringBuilder();
		for (String word : line.split("\\s+")) {
			if (row.length() > 0 && row.length() + 1 + word.length() > ROW_LETTERS) {
				out.add(Component.literal(row.toString()));
				row.setLength(0);
				if (out.size() == ROWS) {
					break;
				}
			}
			if (row.length() > 0) {
				row.append(' ');
			}
			row.append(word.length() > ROW_LETTERS ? word.substring(0, ROW_LETTERS) : word);
		}
		if (out.size() < ROWS && row.length() > 0) {
			out.add(Component.literal(row.toString()));
		} else if (out.size() == ROWS && row.length() > 0) {
			String last = out.getLast().getString();
			out.set(ROWS - 1, Component.literal((last.length() > ROW_LETTERS - 3 ? last.substring(0, ROW_LETTERS - 3) : last) + "..."));
		}
		while (out.size() < ROWS) {
			out.add(Component.empty());
		}
		return out;
	}
}
