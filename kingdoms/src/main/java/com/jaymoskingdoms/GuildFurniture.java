package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Taverns &amp; Adventurers pick g10 (2026-12-18), the guild's furniture, part one: our own pieces, named and
 * drawn for us, each made at a crafting table and working in a guild tavern the player holds ({@link HouseOrders#guild}).
 * <ul>
 * <li><b>The guild bell</b>: rung, it calls everyone of the house's company in to their seats ({@link Adventurers#toTable}),
 * the supper bell's own sound ({@link TavernSounds#bell}).</li>
 * <li><b>The ledger stand</b>: the guild's ledger, written fresh each time you take a copy (a copy you had before is
 * torn out): its name and renown ({@link TavernGuild}), its roll of members (class, level, the ways they've taken),
 * its chronicle of trips ({@link TavernTrips}) and its memorial of the fallen.</li>
 * <li><b>The war table</b>: a map of the land round the house, marked with the place the talk is of (a red cross), the
 * camps within reach (red marks), and where parties are out now (white points). A copy you had before is torn up.</li>
 * </ul>
 * Supply crates, banded spoils barrels and the gold hoard are part two.
 */
final class GuildFurniture {
	static Block BELL, LEDGER, WAR_TABLE;
	static Item BELL_ITEM, LEDGER_ITEM, WAR_TABLE_ITEM;
	/** On a ledger or a war map taken from the furniture: which it is, so an old copy can be torn up for the new. */
	static final String COPY = "guild_copy";
	/** Lines on each page of the ledger's roll and chronicle. */
	static final int ROLL_PAGE = 6, CHRONICLE_PAGE = 4;

	private GuildFurniture() {
	}

	static void register() {
		BELL = block("guild_bell", SoundType.METAL, MapColor.GOLD, Kind.BELL);
		LEDGER = block("ledger_stand", SoundType.WOOD, MapColor.WOOD, Kind.LEDGER);
		WAR_TABLE = block("war_table", SoundType.WOOD, MapColor.WOOD, Kind.WAR_TABLE);
		BELL_ITEM = item("guild_bell", BELL);
		LEDGER_ITEM = item("ledger_stand", LEDGER);
		WAR_TABLE_ITEM = item("war_table", WAR_TABLE);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(BELL_ITEM);
			output.accept(LEDGER_ITEM);
			output.accept(WAR_TABLE_ITEM);
		});
	}

	private static Block block(String name, SoundType sound, MapColor colour, Kind kind) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, new Piece(BlockBehaviour.Properties.of().setId(key).mapColor(colour).strength(2.0F)
			.sound(sound).noOcclusion(), kind));
	}

	private static Item item(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	enum Kind {
		BELL, LEDGER, WAR_TABLE
	}

	/** One of the pieces: set down facing whoever set it. */
	static final class Piece extends Block {
		static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
		private final Kind kind;
		private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

		Piece(BlockBehaviour.Properties properties, Kind kind) {
			super(properties);
			this.kind = kind;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				this.shapes.put(d, switch (kind) {
					// (a post and its arm, the bell hung from it; drawn facing north)
					case BELL -> Shapes.or(turned(d, 6, 0, 10, 10, 16, 14), turned(d, 5, 3, 2, 11, 11, 8));
					// (a foot, a post and the sloped desk)
					case LEDGER -> Shapes.or(turned(d, 3, 0, 3, 13, 2, 13), turned(d, 6, 2, 6, 10, 12, 10), turned(d, 1, 12, 2, 15, 15, 14));
					// (a table top on four legs)
					case WAR_TABLE -> Shapes.or(Block.box(0, 12, 0, 16, 15, 16), Block.box(1, 0, 1, 4, 12, 4), Block.box(12, 0, 1, 15, 12, 4),
						Block.box(1, 0, 12, 4, 12, 15), Block.box(12, 0, 12, 15, 12, 15));
				});
			}
			this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
		}

		private static VoxelShape turned(Direction d, double x0, double y0, double z0, double x1, double y1, double z1) {
			return switch (d) {
				case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
				case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
				case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
				default -> Block.box(x0, y0, z0, x1, y1, z1);
			};
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING);
		}

		@Override
		public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
			return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return this.shapes.get(state.getValue(FACING));
		}

		@Override
		protected BlockState rotate(BlockState state, Rotation rotation) {
			return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
		}

		@Override
		protected BlockState mirror(BlockState state, Mirror mirror) {
			return state.rotate(mirror.getRotation(state.getValue(FACING)));
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.SUCCESS;
			}
			switch (this.kind) {
				case BELL -> ring(server, sp, pos);
				case LEDGER -> ledger(server, sp, pos);
				case WAR_TABLE -> warMap(server, sp, pos);
			}
			return InteractionResult.SUCCESS;
		}
	}

	/** {@code player}'s guild tavern {@code pos} stands in; null if it's in none of theirs. */
	private static HouseOrders.@Nullable Order guildOf(ServerLevel level, ServerPlayer player, BlockPos pos) {
		return HouseOrders.guildAt(level.getServer(), player.getUUID(), pos);
	}

	// ---- the bell -----------------------------------------------------------------------------------------------------

	private static void ring(ServerLevel level, ServerPlayer player, BlockPos pos) {
		TavernSounds.bell(level, player);
		long now = level.getGameTime();
		for (BoundingBox house : Taverns.houses(level)) {
			if (house.inflatedBy(2).isInside(pos)) {
				for (Villager v : level.getEntitiesOfClass(Villager.class, AABB.of(house).inflate(16.0), Adventurers::is)) {
					Adventurers.toTable(v, now);
				}
			}
		}
	}

	// ---- copies, torn up for new --------------------------------------------------------------------------------------

	private static void mark(ItemStack stack, String what) {
		CompoundTag tag = new CompoundTag();
		tag.putString(COPY, what);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
	}

	/** Old copies of {@code what} in {@code player}'s pack are torn up. */
	private static void tearUp(ServerPlayer player, String what) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			CustomData data = inv.getItem(i).get(DataComponents.CUSTOM_DATA);
			if (data != null && what.equals(data.copyTag().getString(COPY).orElse(null))) {
				inv.setItem(i, ItemStack.EMPTY);
			}
		}
	}

	/** {@code stack} into {@code player}'s hand if it's free (opened there for a book), else their pack. */
	private static boolean hand(ServerPlayer player, ItemStack stack) {
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, stack);
			return true;
		}
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		return false;
	}

	// ---- the ledger ---------------------------------------------------------------------------------------------------

	private static void ledger(ServerLevel level, ServerPlayer player, BlockPos pos) {
		HouseOrders.Order o = guildOf(level, player, pos);
		if (o == null) {
			player.sendOverlayMessage(Component.translatable("guild.jaymoskingdoms.not_yours"));
			return;
		}
		MinecraftServer server = level.getServer();
		List<Filterable<Component>> pages = new ArrayList<>();
		MutableComponent first = Component.translatable("guild.jaymoskingdoms.ledger.head").withStyle(ChatFormatting.BOLD);
		first.append("\n\n").append(Component.translatable("guild.jaymoskingdoms.ledger.name", TavernGuild.title(server, o.id),
			TavernGuild.renown(server, o.id)).withStyle(style -> style.withBold(false)));
		first.append("\n\n").append(Component.translatable("guild.jaymoskingdoms.ledger.places", TavernMembers.members(server, o), TavernMembers.places(o),
			GuildTaverns.tierOf(o.variant)).withStyle(style -> style.withBold(false)));
		Faction f = Factions.get(server, o.faction);
		if (f != null) {
			first.append("\n\n").append(Component.translatable("guild.jaymoskingdoms.ledger.colours", GuildTaverns.houseOf(level, f, o.variant).title())
				.withStyle(style -> style.withBold(false)));
		}
		pages.add(Filterable.passThrough(first));
		// what each of the guild's houses makes of the reader
		// (and first, the reader's own rank: GuildRank)
		List<Component> standing = new ArrayList<>(List.of(GuildRank.line(player)));
		standing.addAll(GuildHouses.lines(player));
		paged(pages, "guild.jaymoskingdoms.ledger.houses", standing, ROLL_PAGE);
		// the roll
		List<Component> roll = new ArrayList<>();
		java.util.Set<UUID> away = TavernTrips.awayFrom(server, o.id);
		for (UUID id : TavernMembers.rollOf(server, o.id)) {
			roll.add(TavernMembers.line(server, id, away));
		}
		paged(pages, "guild.jaymoskingdoms.ledger.roll", roll, ROLL_PAGE);
		// the chronicle, newest first
		List<Component> chronicle = new ArrayList<>(TavernTrips.chronicle(server, o.id)).reversed();
		paged(pages, "guild.jaymoskingdoms.ledger.chronicle", chronicle, CHRONICLE_PAGE);
		// the memorial
		List<Component> fallen = new ArrayList<>();
		for (String name : TavernTrips.fallen(server, o.id)) {
			fallen.add(Component.literal(name));
		}
		paged(pages, "guild.jaymoskingdoms.ledger.memorial", fallen, ROLL_PAGE * 2);
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(
			Component.translatable("guild.jaymoskingdoms.ledger.title").getString()), CharacterNames.plainName(player), 0, pages, true));
		mark(book, "ledger");
		tearUp(player, "ledger");
		level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0F, 1.0F);
		if (hand(player, book)) {
			player.containerMenu.broadcastChanges();
			player.openItemGui(player.getMainHandItem(), InteractionHand.MAIN_HAND);
		}
	}

	/** {@code lines} on pages headed {@code head}, {@code per} to a page; one page saying there's nothing, if there's nothing. */
	private static void paged(List<Filterable<Component>> pages, String head, List<Component> lines, int per) {
		if (lines.isEmpty()) {
			pages.add(Filterable.passThrough(Component.translatable(head).withStyle(ChatFormatting.BOLD).append("\n\n")
				.append(Component.translatable(head + ".none").withStyle(style -> style.withBold(false)))));
			return;
		}
		for (int i = 0; i < lines.size(); i += per) {
			MutableComponent page = Component.translatable(head).withStyle(ChatFormatting.BOLD);
			for (Component line : lines.subList(i, Math.min(lines.size(), i + per))) {
				page.append("\n").append(line.copy().withStyle(style -> style.withBold(false)));
			}
			pages.add(Filterable.passThrough(page));
		}
	}

	// ---- the war table ------------------------------------------------------------------------------------------------

	private static void warMap(ServerLevel level, ServerPlayer player, BlockPos pos) {
		HouseOrders.Order o = guildOf(level, player, pos);
		if (o == null) {
			player.sendOverlayMessage(Component.translatable("guild.jaymoskingdoms.not_yours"));
			return;
		}
		BlockPos home = BoundingBox.fromCorners(o.min, o.max).getCenter();
		ItemStack map = MapItem.create(level, home.getX(), home.getZ(), (byte)2, true, true);
		int n = 0;
		for (TavernTrips.Dest d : TavernTrips.places(level, home)) {
			MapItemSavedData.addTargetDecoration(map, d.at(), "place" + n++, d.kind() == TavernTrips.Kind.RUMOUR ? MapDecorationTypes.RED_X
				: MapDecorationTypes.RED_MARKER);
		}
		for (BlockPos out : TavernTrips.outTo(level, o.id)) {
			MapItemSavedData.addTargetDecoration(map, out, "party" + n++, MapDecorationTypes.TARGET_POINT);
		}
		map.set(DataComponents.CUSTOM_NAME, Component.translatable("guild.jaymoskingdoms.war_map").withStyle(style -> style.withItalic(false)));
		map.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("guild.jaymoskingdoms.war_map.lore")
			.withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)))));
		mark(map, "war_map");
		tearUp(player, "war_map");
		hand(player, map);
		level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 1.0F, 1.0F);
	}
}
