package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.compat.BetterCombatClash;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The weapon rack in each realm of the Within (Andy's picks for the editor, 2026-12-14: "a weapon rack stands in the realm
 * instead of a menu"). It stands west of the realm's floor, facing it: {@link #SECTIONS} sections of dark oak, each a post,
 * two rails and two pegs ({@code within_rack}, a baked block model of vanilla's dark oak, so it costs nothing to draw once
 * meshed). On the pegs hang the kinds of weapon whose strings you can set, one item each, and at the first peg a pair of
 * leather wraps for your bare hands, always (Andy's picks, 2026-12-15: "wraps always hang"): with no bare-handed string
 * learnt yet they open on the boxing styles to look at ({@link #viewHands}), each set once it's learnt.
 * <p>
 * <b>Using it</b>: right click the peg a weapon hangs from and the string editor opens on that weapon's string
 * ({@link WithinEditor#open}). The rack shows what its realm's owner can use as they come in, and what whoever last used
 * it can use after that (so a sparring guest who uses it sees their own).
 * <p>
 * <b>The hung weapons</b> are item displays (no ticking, a handful at most, only in the realm), spawned afresh each time
 * the rack is filled. Those saved with the world are thrown away as they load ({@link #LIVE}) and the rack is filled again
 * when someone comes in, so none are left behind or doubled. The rack itself can't be broken.
 */
public final class WithinRack {
	/** Sections of the rack, along z from the rack's middle, and pegs on each. */
	public static final int SECTIONS = 5, PEGS = 2, SLOTS = SECTIONS * PEGS;
	/** A slot that opens your bare-handed strings. */
	public static final String HANDS = "#hands";
	/** Tag on every hung weapon. */
	static final String TAG = "jaymospowers_within_rack";
	/** How far a hung weapon stands out from the rack's back (blocks, toward its front) and its height and size. */
	static final float HANG_OUT = 0.78F, HANG_UP = 0.5F, HANG_SIZE = 0.8F;

	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** The last section, which has a post at its far end too. */
	public static final BooleanProperty END = BooleanProperty.create("end");

	public static Block RACK;

	/** The hung weapons spawned this session (any other that loads is an old one: thrown away). */
	private static final Set<UUID> LIVE = new HashSet<>();
	/** Each realm's hung weapons, and the kinds on its pegs by slot (null: an empty peg). */
	private static final Map<Integer, List<UUID>> HUNG = new HashMap<>();
	private static final Map<Integer, List<@Nullable String>> SHOWN = new HashMap<>();

	private WithinRack() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("within_rack"));
		RACK = Registry.register(BuiltInRegistries.BLOCK, key, new Rack(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN)
			.strength(-1.0F, 3600000.0F).noLootTable().noOcclusion().sound(SoundType.WOOD).pushReaction(PushReaction.IMMOVEABLE).setId(key)));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Display.ItemDisplay && entity.entityTags().contains(TAG) && !LIVE.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIVE.clear();
			HUNG.clear();
			SHOWN.clear();
		});
	}

	// ---- the block ------------------------------------------------------------------------------------------------------

	/** One section of the rack: a post, two rails and two pegs; facing where its pegs point. */
	static final class Rack extends Block {
		/** Its shape by where its pegs point (the realms' racks face east; the others are for one placed otherwise). */
		private static final VoxelShape NORTH = Block.box(0, 0, 3, 16, 15, 11), SOUTH = Block.box(0, 0, 5, 16, 15, 13),
			EAST = Block.box(5, 0, 0, 13, 15, 16), WEST = Block.box(3, 0, 0, 11, 15, 16);

		Rack(BlockBehaviour.Properties properties) {
			super(properties);
			registerDefaultState(stateDefinition.any().setValue(FACING, Direction.EAST).setValue(END, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, END);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return switch (state.getValue(FACING)) {
				case EAST -> EAST;
				case SOUTH -> SOUTH;
				case WEST -> WEST;
				default -> NORTH;
			};
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (player instanceof ServerPlayer server) {
				used(server, (ServerLevel)level, pos, hit);
			}
			return InteractionResult.SUCCESS;
		}
	}

	/** The rack's state for the section {@code dz} from its middle (the realms' racks face east, the last has its far post). */
	static BlockState section(int dz) {
		return RACK.defaultBlockState().setValue(FACING, Direction.EAST).setValue(END, dz == SECTIONS / 2);
	}

	/** Builds the rack of realm {@code realm}: its sections, from z -2 to 2 about {@link Within#rack}. */
	static void build(ServerLevel within, int realm) {
		BlockPos middle = Within.rack(realm);
		for (int dz = -SECTIONS / 2; dz <= SECTIONS / 2; dz++) {
			BlockPos at = middle.offset(0, 0, dz);
			// (the plain placeholder rack stood here: its posts, rail and shelf go)
			within.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			within.setBlock(at.above(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			within.setBlock(at, section(dz), Block.UPDATE_CLIENTS);
		}
	}

	/** Whether realm {@code realm}'s rack stands (its middle section). */
	static boolean built(ServerLevel within, int realm) {
		return within.getBlockState(Within.rack(realm)).is(RACK);
	}

	// ---- what hangs on it -----------------------------------------------------------------------------------------------

	/**
	 * The strings {@code player} can set on the rack, a slot each, at most {@link #SLOTS}: their bare hands ({@link #HANDS})
	 * first, always (Andy's picks, 2026-12-15), then every kind of weapon held this life, and the one in hand, by name
	 * (Andy, 2026-12-15: no Weapon Forms needed to edit in the Within).
	 */
	public static List<String> kinds(Player player) {
		List<String> out = new ArrayList<>();
		out.add(HANDS);
		List<String> weapons = new ArrayList<>();
		for (String kind : player.getAttachedOrElse(StringPicks.HELD, Map.of()).keySet()) {
			if (!BetterCombatClash.attacks(sample(player, kind)).isEmpty()) {
				weapons.add(kind);
			}
		}
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty() && !BetterCombatClash.attacks(main).isEmpty() && !weapons.contains(StringPicks.kind(main))) {
			weapons.add(StringPicks.kind(main));
		}
		weapons.sort(Comparator.comparing(kind -> sample(player, kind).getHoverName().getString().toLowerCase(Locale.ROOT)));
		out.addAll(weapons);
		return out.size() > SLOTS ? List.copyOf(out.subList(0, SLOTS)) : out;
	}

	/** {@code player}'s bare-handed strings: each boxing style they know (learnt, or every one in creative), a Z Fighter's hands, a tailed fighter's. */
	public static List<String> handKinds(Player player) {
		List<String> out = new ArrayList<>();
		for (com.jaymospowers.boxing.Boxing.Style style : com.jaymospowers.boxing.Boxing.Style.values()) {
			if (com.jaymospowers.boxing.Boxing.known(player, style)) {
				out.add(StringPicks.fistKind(style));
			}
		}
		if (com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE)) {
			out.add(StringPicks.ZFIGHTER);
		}
		if (com.jaymospowers.combat.tail.TailFighters.has(player)) {
			out.add(StringPicks.TAIL);
		}
		return out;
	}

	/**
	 * The bare-handed strings the editor shows {@code player}: every boxing style's, learnt or not (an unlearnt one only to
	 * look at: Andy's picks, 2026-12-15, "look only until learnt"), then a Z Fighter's hands and a tailed fighter's. Either side.
	 */
	public static List<String> viewHands(Player player) {
		List<String> out = new ArrayList<>();
		for (com.jaymospowers.boxing.Boxing.Style style : com.jaymospowers.boxing.Boxing.Style.values()) {
			out.add(StringPicks.fistKind(style));
		}
		for (String kind : handKinds(player)) {
			if (!out.contains(kind)) {
				out.add(kind);
			}
		}
		return out;
	}

	/** An item of the weapon kind {@code kind} to show and read attacks from: the one in hand if it's of the kind, else one held this life. */
	public static ItemStack sample(Player player, String kind) {
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty() && StringPicks.kind(main).equals(kind)) {
			return main.copyWithCount(1);
		}
		return StringPicks.sample(player, kind);
	}

	/** The item hung for slot {@code kind}. */
	static ItemStack shown(Player player, String kind) {
		return kind.equals(HANDS) ? new ItemStack(Items.LEATHER) : sample(player, kind);
	}

	/** Hangs {@code player}'s strings on realm {@code realm}'s rack, taking down what hung there before. */
	public static void fill(ServerLevel within, int realm, ServerPlayer player) {
		if (!built(within, realm)) {
			return;
		}
		empty(within, realm);
		List<String> kinds = kinds(player);
		List<@Nullable String> shown = new ArrayList<>();
		List<UUID> hung = new ArrayList<>();
		for (int slot = 0; slot < SLOTS; slot++) {
			String kind = slot < kinds.size() ? kinds.get(slot) : null;
			shown.add(kind);
			if (kind == null) {
				continue;
			}
			ItemStack stack = shown(player, kind);
			if (stack.isEmpty()) {
				continue;
			}
			Display.ItemDisplay display = hang(within, realm, slot, stack);
			if (display != null) {
				hung.add(display.getUUID());
			}
		}
		SHOWN.put(realm, shown);
		HUNG.put(realm, hung);
	}

	/** Takes down what hangs on realm {@code realm}'s rack (and any old one left about it). */
	static void empty(ServerLevel within, int realm) {
		List<UUID> hung = HUNG.remove(realm);
		if (hung != null) {
			for (UUID id : hung) {
				LIVE.remove(id);
				Entity entity = within.getEntity(id);
				if (entity != null) {
					entity.discard();
				}
			}
		}
		BlockPos middle = Within.rack(realm);
		AABB around = new AABB(middle).inflate(2.0, 2.0, SECTIONS / 2.0 + 1.0);
		for (Display.ItemDisplay old : within.getEntitiesOfClass(Display.ItemDisplay.class, around, d -> d.entityTags().contains(TAG))) {
			LIVE.remove(old.getUUID());
			old.discard();
		}
		SHOWN.remove(realm);
	}

	/** Where slot {@code slot}'s peg is: its section's block and which peg (0 the north one, 1 the south). */
	static BlockPos sectionOf(int realm, int slot) {
		return Within.rack(realm).offset(0, 0, slot / PEGS - SECTIONS / 2);
	}

	/** Hangs {@code stack} on slot {@code slot}'s peg: upright, flat against the rack's front. */
	private static Display.@Nullable ItemDisplay hang(ServerLevel within, int realm, int slot, ItemStack stack) {
		BlockPos section = sectionOf(realm, slot);
		// the pegs sit at about 0.28 and 0.72 along the section (north to south)
		double z = section.getZ() + (slot % PEGS == 0 ? 0.28 : 0.72);
		double x = section.getX() + HANG_OUT, y = section.getY() + HANG_UP;
		Display.ItemDisplay display = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, within);
		display.setItemStack(stack.copyWithCount(1));
		display.setItemTransform(ItemDisplayContext.FIXED);
		// turned flat to the rack's face (it runs north to south), and the blade stood upright (an item's picture lies corner to corner)
		Quaternionf turn = new Quaternionf().rotateY((float)(Math.PI / 2.0)).rotateZ((float)(Math.PI / 4.0));
		display.setTransformation(new Transformation(new Vector3f(), turn, new Vector3f(HANG_SIZE), null));
		display.snapTo(x, y, z, 0.0F, 0.0F);
		display.addTag(TAG);
		LIVE.add(display.getUUID());
		if (!within.addFreshEntity(display)) {
			LIVE.remove(display.getUUID());
			return null;
		}
		return display;
	}

	// ---- using it -------------------------------------------------------------------------------------------------------

	/** {@code player} used the rack at {@code pos}: the string on the peg nearest the click opens in the editor. */
	static void used(ServerPlayer player, ServerLevel level, BlockPos pos, BlockHitResult hit) {
		if (!Within.inside(player)) {
			return;
		}
		int realm = Within.realmAt(pos);
		int section = pos.getZ() - Within.rack(realm).getZ() + SECTIONS / 2;
		if (section < 0 || section >= SECTIONS || pos.getX() != Within.rack(realm).getX()) {
			return;
		}
		double along = hit.getLocation().z - pos.getZ();
		int slot = section * PEGS + (along < 0.5 ? 0 : 1);
		List<@Nullable String> shown = SHOWN.get(realm);
		List<String> mine = kinds(player);
		String kind = shown != null && slot < shown.size() ? shown.get(slot) : null;
		if (shown == null || !mine.equals(shown.stream().filter(java.util.Objects::nonNull).toList())) {
			// what hangs isn't what this player can use (a guest, or something new learnt): their own go up first
			fill(level, realm, player);
			kind = slot < mine.size() ? mine.get(slot) : null;
		}
		level.playSound(null, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.6F, 1.1F);
		if (mine.isEmpty()) {
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.within.rack_empty")
				.withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		// an empty peg opens the editor on its first string (the stance ability and the rest are on it too)
		String open = kind != null ? kind : mine.isEmpty() ? "" : mine.get(0);
		WithinEditor.open(player, HANDS.equals(open) ? hands(player) : open);
	}

	/**
	 * The bare-handed string the wraps open on: the one {@code player} fights with bare hands just now, else their first
	 * learnt, else the first boxing style's, to look at. Either side.
	 */
	public static String hands(Player player) {
		List<String> hands = handKinds(player);
		if (hands.isEmpty()) {
			return viewHands(player).get(0);
		}
		String active = StringPicks.activeKind(player);
		return hands.contains(active) ? active : hands.get(0);
	}
}
