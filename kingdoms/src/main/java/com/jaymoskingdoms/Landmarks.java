package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Landmarks (Andy's Traveller NPC picks, docs/TravellerNPCs-Plan.md, patch 1). A signpost a player puts down in a place of
 * theirs and names: what it's called ("The Crooked Mug") and what kind of place it is ({@link Kind}: a home, a tavern, a
 * library...). Right click opens its screen (the client's {@code LandmarkScreen}; no commands); only whoever put it down
 * can rename it, anyone can read it. The wayfarers ({@link Wayfarers}) come to a player's Home landmark, and those who
 * stay spend their free hours at the player's other landmarks and talk about them by name.
 * <p>
 * Every landmark is kept on its level ({@link #MARKS}), so it is known with its chunk unloaded. Breaking the post forgets
 * it.
 */
public final class Landmarks {
	// ===== the knobs ================================================================================================
	/** The longest name a landmark takes. */
	public static final int NAME_MAX = 32;
	/** How near the post a player must stand to rename it (blocks). */
	static final double EDIT_REACH = 8.0;
	// ================================================================================================================

	/** The kinds of place, in the screen's order. */
	public enum Kind {
		HOME, SQUARE, TAVERN, LIBRARY, GARDEN, TRAINING_YARD, WORKSHOP, SHRINE, MUSIC_HALL, LOOKOUT, GRAVEYARD;

		public String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		public static Kind of(String key) {
			for (Kind t : values()) {
				if (t.key().equals(key)) {
					return t;
				}
			}
			return SQUARE;
		}
	}

	/** One landmark: where its post stands, its name ("" for none given yet), its kind and who put it down ("" for no one). */
	public record Mark(BlockPos pos, String name, String type, String owner) {
		static final Codec<Mark> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("pos").forGetter(Mark::pos),
				Codec.STRING.optionalFieldOf("name", "").forGetter(Mark::name),
				Codec.STRING.optionalFieldOf("type", "square").forGetter(Mark::type),
				Codec.STRING.optionalFieldOf("owner", "").forGetter(Mark::owner))
			.apply(i, Mark::new));

		public Kind kind() {
			return Kind.of(this.type);
		}

		boolean ownedBy(UUID player) {
			return this.owner.equals(player.toString());
		}

		/** What it's called when spoken of: its own name, else the kind's ("the tavern"). */
		public Component called() {
			return this.name.isBlank() ? Component.translatable("landmark.jaymoskingdoms.called." + this.type) : Component.literal(this.name);
		}
	}

	/** Each level's landmarks, by their post's position ({@link BlockPos#asLong}, as text). */
	static final AttachmentType<Map<String, Mark>> MARKS = AttachmentRegistry.create(JaymosKingdoms.id("landmarks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Mark.CODEC)));

	public static Block POST;
	public static Item POST_ITEM;

	private Landmarks() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("landmark"));
		POST = Registry.register(BuiltInRegistries.BLOCK, key, new Post(BlockBehaviour.Properties.of().setId(key)
			.mapColor(MapColor.WOOD).sound(SoundType.WOOD).strength(1.0F).noOcclusion()));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("landmark"));
		POST_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(POST, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(POST_ITEM));
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Save.TYPE, Save.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Save.TYPE, (payload, context) -> save(context.player(), payload));
	}

	// ---- what's known ----------------------------------------------------------------------------------------------

	private static Map<String, Mark> marks(ServerLevel level) {
		Map<String, Mark> m = level.getAttached(MARKS);
		return m == null ? Map.of() : m;
	}

	/** The landmark whose post is at {@code pos}, or null. */
	public static @Nullable Mark at(ServerLevel level, BlockPos pos) {
		return marks(level).get(Long.toString(pos.asLong()));
	}

	/** Every landmark on {@code level}. */
	public static List<Mark> all(ServerLevel level) {
		return new ArrayList<>(marks(level).values());
	}

	/** {@code player}'s landmarks within {@code range} of {@code near} (of any kind if {@code type} is null). */
	public static List<Mark> owned(ServerLevel level, UUID player, BlockPos near, double range, @Nullable Kind type) {
		List<Mark> out = new ArrayList<>();
		for (Mark m : marks(level).values()) {
			if (m.ownedBy(player) && (type == null || m.kind() == type) && m.pos().closerThan(near, range)) {
				out.add(m);
			}
		}
		return out;
	}

	/** {@code player}'s Home landmarks anywhere on {@code level}. */
	public static List<Mark> homes(ServerLevel level, UUID player) {
		List<Mark> out = new ArrayList<>();
		for (Mark m : marks(level).values()) {
			if (m.ownedBy(player) && m.kind() == Kind.HOME) {
				out.add(m);
			}
		}
		return out;
	}

	private static void put(ServerLevel level, Mark mark) {
		Map<String, Mark> m = new HashMap<>(marks(level));
		m.put(Long.toString(mark.pos().asLong()), mark);
		level.setAttached(MARKS, Map.copyOf(m));
	}

	private static void forget(ServerLevel level, BlockPos pos) {
		Map<String, Mark> m = marks(level);
		String k = Long.toString(pos.asLong());
		if (m.containsKey(k)) {
			Map<String, Mark> left = new HashMap<>(m);
			left.remove(k);
			level.setAttached(MARKS, Map.copyOf(left));
		}
	}

	// ---- the screen ------------------------------------------------------------------------------------------------

	/** Server to client: the landmark at {@code pos} is {@code name}, of kind {@code kind}; {@code mine}: this player may rename it. */
	public record Open(BlockPos pos, String name, String kind, boolean mine) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("landmark_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.pos);
			buf.writeUtf(p.name, NAME_MAX * 4);
			buf.writeUtf(p.kind, 32);
			buf.writeBoolean(p.mine);
		}, buf -> new Open(buf.readBlockPos(), buf.readUtf(NAME_MAX * 4), buf.readUtf(32), buf.readBoolean()));

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Client to server: name the landmark at {@code pos} {@code name}, of kind {@code kind}. */
	public record Save(BlockPos pos, String name, String kind) implements CustomPacketPayload {
		public static final Type<Save> TYPE = new Type<>(JaymosKingdoms.id("landmark_save"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.pos);
			buf.writeUtf(p.name, NAME_MAX * 4);
			buf.writeUtf(p.kind, 32);
		}, buf -> new Save(buf.readBlockPos(), buf.readUtf(NAME_MAX * 4), buf.readUtf(32)));

		@Override
		public Type<Save> type() {
			return TYPE;
		}
	}

	private static void open(ServerPlayer player, ServerLevel level, BlockPos pos) {
		Mark m = at(level, pos);
		if (m == null) {
			// (a post from before landmarks were kept, or one put down by no one: whoever opens it first has it)
			m = new Mark(pos, "", Kind.SQUARE.key(), player.getUUID().toString());
			put(level, m);
		}
		boolean mine = m.owner().isEmpty() || m.ownedBy(player.getUUID());
		ServerPlayNetworking.send(player, new Open(pos, m.name(), m.type(), mine));
	}

	private static void save(ServerPlayer player, Save s) {
		if (!(player.level() instanceof ServerLevel level) || !level.getBlockState(s.pos()).is(POST)
			|| player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(s.pos())) > EDIT_REACH * EDIT_REACH) {
			return;
		}
		Mark was = at(level, s.pos());
		if (was != null && !was.owner().isEmpty() && !was.ownedBy(player.getUUID())) {
			return;
		}
		String name = clean(s.name());
		Kind type = Kind.of(s.kind());
		put(level, new Mark(s.pos(), name, type.key(), player.getUUID().toString()));
		level.playSound(null, s.pos(), SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.8F, 1.0F);
	}

	/** A name as given, kept to printable letters and trimmed to {@link #NAME_MAX}. */
	static String clean(String name) {
		StringBuilder b = new StringBuilder();
		name.codePoints().filter(c -> !Character.isISOControl(c) && c != '§').forEach(b::appendCodePoint);
		String out = b.toString().strip();
		return out.length() > NAME_MAX ? out.substring(0, NAME_MAX).strip() : out;
	}

	// ---- the post --------------------------------------------------------------------------------------------------

	static final class Post extends Block {
		static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
		private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0);

		Post(BlockBehaviour.Properties properties) {
			super(properties);
			registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING);
		}

		@Override
		public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
			// its board faces whoever puts it down
			return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
			super.setPlacedBy(level, pos, state, placer, stack);
			if (level instanceof ServerLevel server && placer instanceof ServerPlayer player) {
				// a new post is the one who put it down's, and asks its name straight away
				put(server, new Mark(pos, "", Kind.SQUARE.key(), player.getUUID().toString()));
				open(player, server, pos);
			}
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				open(sp, server, pos);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
			forget(level, pos);
			super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
		}
	}
}
