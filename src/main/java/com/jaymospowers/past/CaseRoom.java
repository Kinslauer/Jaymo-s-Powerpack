package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * The room off the Farwatch's Long Hall where they and their Patrol keep their cases ({@link Cases}): a board across its end wall, and a desk with their name over it
 * for each player who's one of them, set the first time they come. What was left in the rock they had before the hold is by the desks in crates.
 */
public final class CaseRoom {
	/** One case on the board: what it's called, and what's known of it. */
	public record Entry(Component title, Component text) {
		static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(ComponentSerialization.STREAM_CODEC, Entry::title,
			ComponentSerialization.STREAM_CODEC, Entry::text, Entry::new);
	}

	/** One of the Patrol's own standing: their rank, their arrests and closed cases together, and how many the next rank takes (0: there's none). */
	public record Service(int rank, int arrests, int next) {
		static final StreamCodec<RegistryFriendlyByteBuf, Service> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Service::rank, ByteBufCodecs.VAR_INT, Service::arrests,
			ByteBufCodecs.VAR_INT, Service::next, Service::new);
	}

	/**
	 * Server to player: the board, the case they're on, how many they've closed, and how many the next promotion takes (0: there's none); whether they're
	 * one of the Farwatch, what they are in the Patrol, and whether a gate can be stood up to the case they're on.
	 */
	public record Board(int closed, int rank, int next, Optional<Entry> on, List<Entry> board, boolean joined, Optional<Service> patrol, boolean way) implements CustomPacketPayload {
		public static final Type<Board> TYPE = new Type<>(JaymosPowers.id("case_board"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Board> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Board::closed, ByteBufCodecs.VAR_INT, Board::rank,
			ByteBufCodecs.VAR_INT, Board::next, ByteBufCodecs.optional(Entry.CODEC), Board::on, Entry.CODEC.apply(ByteBufCodecs.list(8)), Board::board,
			ByteBufCodecs.BOOL, Board::joined, ByteBufCodecs.optional(Service.CODEC), Board::patrol, ByteBufCodecs.BOOL, Board::way, Board::new);

		@Override
		public Type<Board> type() {
			return TYPE;
		}
	}

	/** Player to server: the one they take off the board, -1 to put back the one they're on, or {@link #WAY} for a gate to it. */
	public record Take(int index) implements CustomPacketPayload {
		public static final Type<Take> TYPE = new Type<>(JaymosPowers.id("case_take"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Take> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Take::index, Take::new);

		@Override
		public Type<Take> type() {
			return TYPE;
		}
	}

	/** Asks for a gate to the case they're on ({@link Take}). */
	public static final int WAY = -2;
	/** On the hold: whose the desks are, in order. */
	public static final AttachmentType<List<UUID>> DESKS = AttachmentRegistry.create(JaymosPowers.id("farwatch_desks"), b -> b.persistent(UUIDUtil.CODEC.listOf()));
	/** On the hold: what was in the old rock's chests, till it's in crates here. */
	public static final AttachmentType<List<ItemStack>> LEFT = AttachmentRegistry.create(JaymosPowers.id("farwatch_left"), b -> b.persistent(ItemStack.CODEC.listOf()));
	private static final int PLACES = 4;
	/** How many crates there's room for, and how many things go in one. */
	private static final int CRATES = 16, HOLDS = 27;

	public static Block BOARD;

	private CaseRoom() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("case_board"));
		BOARD = Registry.register(BuiltInRegistries.BLOCK, key, new CaseBoardBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(1.5F)
			.sound(SoundType.WOOD).ignitedByLava().setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosPowers.id("case_board"));
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(BOARD, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		PayloadTypeRegistry.clientboundPlay().register(Board.TYPE, Board.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Take.TYPE, Take.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Take.TYPE, (payload, context) -> {
			if (payload.index() == WAY) {
				Cases.way(context.player());
				return;
			}
			Cases.take(context.player(), payload.index());
			open(context.player());
		});
	}

	/** {@code player} looks at the board. */
	public static void open(ServerPlayer player) {
		if (!Cases.may(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.case." + (ZFighterPatrol.member(player) ? "shut" : "theirs")).withStyle(ChatFormatting.GRAY));
			return;
		}
		Cases.board(player).thenAccept(desk -> {
			if (player.isRemoved() || !ServerPlayNetworking.canSend(player, Board.TYPE)) {
				return;
			}
			int rank = Cases.rank(desk.closed());
			ServerPlayNetworking.send(player, new Board(desk.closed(), rank, rank + 1 < Cases.RANKS.length ? Cases.RANKS[rank + 1] : 0,
				desk.on().map(CaseRoom::entry), desk.board().stream().map(CaseRoom::entry).toList(),
				FarwatchJoining.joined(player), service(player), desk.on().filter(one -> Cases.hasWay(player, one)).isPresent()));
		});
	}

	private static Optional<Service> service(ServerPlayer player) {
		int rank = ZFighterPatrol.standing(player);
		return rank < 0 ? Optional.empty() : Optional.of(new Service(rank, ZFighterPatrol.arrests(player), ZFighterPatrol.nextRank(player)));
	}

	private static Entry entry(Cases.Case one) {
		return new Entry(Cases.title(one), Cases.text(one));
	}

	// ---------------------------------------------------------------- the room

	/** The room's floor by its door, in the hold. */
	static BlockPos floor() {
		return FarwatchHold.pos(HoldPlan.CASES_WEST, 0, HoldPlan.CASES_Z);
	}

	/** With somebody in the hold (now and then): there's a desk for each of them, and the crates. */
	public static void tick(ServerLevel hold) {
		BlockPos floor = floor();
		List<UUID> desks = hold.getAttachedOrElse(DESKS, List.of());
		List<ItemStack> left = hold.getAttachedOrElse(LEFT, List.of());
		if (!Loaded.made(hold, floor, floor.offset(HoldPlan.CASES_EAST - HoldPlan.CASES_WEST, 0, HoldPlan.CASES_WIDE)) || !Loaded.made(hold, floor.offset(0, 0, -HoldPlan.CASES_WIDE))) {
			return;
		}
		if (!left.isEmpty()) {
			hold.setAttached(LEFT, crates(hold, floor, left));
		}
		for (ServerPlayer player : hold.players()) {
			if (desks.size() < PLACES && FarwatchJoining.joined(player) && !desks.contains(player.getUUID())) {
				desk(hold, floor, desks.size(), player);
				desks = new ArrayList<>(desks);
				desks.add(player.getUUID());
				hold.setAttached(DESKS, List.copyOf(desks));
			}
		}
	}

	/** {@code left} goes into crates either side of the door, by {@code floor}; what there's no room for. */
	static List<ItemStack> crates(ServerLevel level, BlockPos floor, List<ItemStack> left) {
		int next = 0;
		for (int i = 0; i < CRATES && next < left.size(); i++) {
			BlockPos at = floor.offset(1, 1 + i % 2, (i / 2 % 2 == 0 ? 1 : -1) * (3 + i / 4));
			if (!level.getBlockState(at).isAir()) {
				continue;
			}
			set(level, at, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.EAST));
			if (level.getBlockEntity(at) instanceof Container crate) {
				for (int slot = 0; slot < HOLDS && next < left.size(); slot++) {
					crate.setItem(slot, left.get(next++).copy());
				}
			}
		}
		return List.copyOf(left.subList(next, left.size()));
	}

	/** {@code player}'s desk is the {@code index}th: two along each side wall of the room whose door is by {@code floor}. */
	static void desk(ServerLevel level, BlockPos floor, int index, ServerPlayer player) {
		Direction out = index % 2 == 0 ? Direction.SOUTH : Direction.NORTH;
		int side = index % 2 == 0 ? 1 : -1;
		BlockPos at = floor.offset(5 + index / 2 * 6, 1, side * (HoldPlan.CASES_WIDE - 1));
		set(level, at, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, out.getOpposite()));
		set(level, at.east(), Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
		set(level, at.east().above(), Blocks.LANTERN.defaultBlockState());
		set(level, at.relative(out.getOpposite()), Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, out.getOpposite()));
		set(level, at.above(), Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, out.getOpposite()));
		if (level.getBlockEntity(at.above()) instanceof SignBlockEntity sign) {
			List<Component> lines = List.of(Component.empty(), Component.literal(player.getGameProfile().name()), Component.empty(), Component.empty());
			sign.setText(new SignText(lines, lines, DyeColor.WHITE, true), SignTextSlot.FRONT);
			sign.setWaxed(true);
			sign.setChanged();
		}
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}
}
