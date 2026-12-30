package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;

/**
 * The rooms at the top of the keep (Andy's pick, 2026-12-30: "a room each for you two (name on the door, bed, desk, wall for trophies)"): the first four who come to the
 * hold have one each. Its owner's name goes up by the door and empty frames on the wall by the bed, once; after that it's theirs to do as they like with.
 */
final class HoldRooms {
	static final int MANY = 4;

	/** Whose a room is, and whether it's been made ready for them. */
	record Owner(UUID id, String name, boolean ready) {
		static final Codec<Owner> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Owner::id),
			Codec.STRING.fieldOf("name").forGetter(Owner::name),
			Codec.BOOL.optionalFieldOf("ready", false).forGetter(Owner::ready)).apply(i, Owner::new));
	}

	/** On the hold: whose each room is, in the plan's order. */
	static final AttachmentType<List<Owner>> OWNERS = AttachmentRegistry.create(JaymosPowers.id("farwatch_rooms"), b -> b.persistent(Owner.CODEC.listOf()));

	private HoldRooms() {
	}

	/** Which room is {@code player}'s, or -1. */
	static int of(ServerLevel hold, ServerPlayer player) {
		List<Owner> owners = hold.getAttachedOrElse(OWNERS, List.of());
		for (int i = 0; i < owners.size(); i++) {
			if (owners.get(i).id.equals(player.getUUID())) {
				return i;
			}
		}
		return -1;
	}

	/** Where {@code player}'s room is: the first, for somebody with none. */
	static HoldPlan.Spot spot(ServerPlayer player) {
		return HoldPlan.own(Math.max(0, of(player.level(), player)));
	}

	static void tick(ServerLevel hold) {
		for (ServerPlayer player : hold.players()) {
			List<Owner> owners = hold.getAttachedOrElse(OWNERS, List.of());
			if (!player.isSpectator() && owners.size() < MANY && of(hold, player) < 0) {
				List<Owner> more = new ArrayList<>(owners);
				more.add(new Owner(player.getUUID(), player.getGameProfile().name(), false));
				hold.setAttached(OWNERS, List.copyOf(more));
			}
		}
		List<Owner> owners = hold.getAttachedOrElse(OWNERS, List.of());
		for (int i = 0; i < owners.size(); i++) {
			Owner one = owners.get(i);
			if (!one.ready && Loaded.made(hold, -24, -24, 24, 24) && hold.isPositionEntityTicking(sign(i))) {
				ready(hold, i, one.name);
				List<Owner> now = new ArrayList<>(owners);
				now.set(i, new Owner(one.id, one.name, true));
				hold.setAttached(OWNERS, List.copyOf(now));
				return;
			}
		}
	}

	private static int east(int i) {
		return HoldPlan.own(i).x() > 0.0 ? 1 : -1;
	}

	private static int south(int i) {
		return HoldPlan.own(i).z() > 0.0 ? 1 : -1;
	}

	/** Where the name goes: on the wall beside the way in to the {@code i}th room, on the stair's side. */
	static BlockPos sign(int i) {
		return FarwatchHold.pos(east(i) * 10, HoldPlan.KEEP_ROOMS + 2, south(i) * 2);
	}

	/** Where the frames go: two rows on the wall over the bed. */
	static List<BlockPos> frames(int i) {
		List<BlockPos> all = new ArrayList<>();
		for (int up = 3; up <= 4; up++) {
			for (int z = 10; z <= 12; z++) {
				all.add(FarwatchHold.pos(east(i) * 7, HoldPlan.KEEP_ROOMS + up, south(i) * z));
			}
		}
		return all;
	}

	/** The {@code i}th room is {@code name}'s. */
	static void ready(ServerLevel hold, int i, String name) {
		BlockPos at = sign(i);
		if (hold.getBlockState(at).isAir()) {
			hold.setBlockAndUpdate(at, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, south(i) > 0 ? Direction.NORTH : Direction.SOUTH));
			if (hold.getBlockEntity(at) instanceof SignBlockEntity sign) {
				List<Component> lines = List.of(Component.empty(), Component.literal(name), Component.empty(), Component.empty());
				sign.setText(new SignText(lines, lines, DyeColor.WHITE, true), SignTextSlot.FRONT);
				sign.setWaxed(true);
				sign.setChanged();
			}
		}
		for (BlockPos pos : frames(i)) {
			ItemFrame frame = new ItemFrame(hold, pos, east(i) > 0 ? Direction.EAST : Direction.WEST);
			if (hold.getBlockState(pos).isAir() && frame.survives()) {
				hold.addFreshEntity(frame);
			}
		}
	}
}
