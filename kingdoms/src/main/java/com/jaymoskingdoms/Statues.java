package com.jaymoskingdoms;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Statues (after Andy's Legacy of Iberia pick m1, "a sculptor in bigger towns carves statues you can place"): five
 * figures in stone, each a block ({@link Statue}) set on its own plinth: a saint at prayer, a knight on his sword, a
 * couchant lion, an urn, and a bust of the realm's ruler, crowned. Each one a sculptor carves ({@link Sculptors}) is one of
 * a kind, a work of art like a painting ({@link Artworks.Work}: its maker, grade, day and realm), priced as one, offered
 * to nobles and fenced like one ({@link ArtDealing}), and taken from a court or a yard as one is lifted off a wall
 * ({@link PaintingTheft#takenStatue}). A noble who buys one stands it in their seat ({@link #standBought}); a castle or a
 * lord's hall has one or two of years gone by standing indoors the first time a player comes near ({@link HungWorks}).
 *
 * <p>The models are cubes in vanilla's own stone (plain stone, smooth stone, calcite), so there is no new art; the item
 * shows the stone of its grade too (the grade's name in its custom model data, {@link #stack}).
 */
public final class Statues {
	/** The figures: their ids, whether they stand taller than a block, how often a sculptor carves each, their outline. */
	public enum Kind {
		SAINT("saint_statue", true, 3), KNIGHT("knight_statue", true, 3), LION("lion_statue", false, 2), URN("stone_urn", false, 2),
		BUST("ruler_bust", true, 2);

		final String id;
		final boolean tall;
		final int weight;

		Kind(String id, boolean tall, int weight) {
			this.id = id;
			this.tall = tall;
			this.weight = weight;
		}

		boolean tall() {
			return this.tall;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** The outline: the plinth and the figure on it, round all facings alike. */
		VoxelShape shape() {
			return switch (this) {
				case SAINT, KNIGHT -> Shapes.or(Block.box(1.0, 0.0, 1.0, 15.0, 5.0, 15.0), Block.box(3.5, 5.0, 3.5, 12.5, 28.0, 12.5));
				case LION -> Shapes.or(Block.box(1.0, 0.0, 1.0, 15.0, 3.0, 15.0), Block.box(4.0, 3.0, 1.5, 12.0, 13.0, 15.0));
				case URN -> Shapes.or(Block.box(3.0, 0.0, 3.0, 13.0, 2.0, 13.0), Block.box(2.5, 2.0, 2.5, 13.5, 17.5, 13.5));
				case BUST -> Shapes.or(Block.box(3.0, 0.0, 3.0, 13.0, 15.0, 13.0), Block.box(3.5, 15.0, 4.5, 12.5, 29.0, 11.5));
			};
		}
	}

	/** Tries at finding free floor against a wall for one statue. */
	static final int TRIES = 120;
	/** A court's old statues (once per place, with its old works): a castle this many, a lord's hall one by this chance. */
	static final int CASTLE_OLD = 2;
	static final float HALL_OLD = 0.5F;
	/** A court's old statues are good ones: fine, or now and then a masterwork (this share). */
	static final float OLD_MASTER = 0.25F;

	static final Map<Kind, Statue> BLOCKS = new EnumMap<>(Kind.class);
	public static BlockEntityType<Statue.Entity> ENTITY;

	private Statues() {
	}

	static void register() {
		for (Kind kind : Kind.values()) {
			ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(kind.id));
			Statue block = Registry.register(BuiltInRegistries.BLOCK, key, new Statue(kind, BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
				.strength(3.0F, 6.0F).sound(SoundType.STONE).noOcclusion().setId(key)));
			BLOCKS.put(kind, block);
			ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(kind.id));
			Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).stacksTo(1).useBlockDescriptionPrefix()));
		}
		ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("statue"),
			new BlockEntityType<>(Statue.Entity::new, Set.<Block>copyOf(BLOCKS.values())));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			for (Statue block : BLOCKS.values()) {
				output.accept(block);
			}
		});
	}

	// ---- the items ----------------------------------------------------------------------------------------------------

	/** {@code stack} is a statue (a work of art if it carries one). */
	public static boolean isStatue(ItemStack stack) {
		return stack.getItem() instanceof BlockItem b && b.getBlock() instanceof Statue;
	}

	/** A statue's grade, by name ("a rough carving", "a fine carving", "a masterwork"). */
	public static Component gradeName(Artworks.Work work) {
		return Component.translatable("art.jaymoskingdoms.statue_grade." + work.gradeOf().key());
	}

	/** A figure a sculptor might carve next, by its weight. */
	static Kind roll(RandomSource random) {
		int total = 0;
		for (Kind k : Kind.values()) {
			total += k.weight;
		}
		int r = random.nextInt(total);
		for (Kind k : Kind.values()) {
			r -= k.weight;
			if (r < 0) {
				return k;
			}
		}
		return Kind.URN;
	}

	/** A grade by Andy's painting chances: 60% a rough carving, 30% fine, 10% a masterwork. */
	static Artworks.Grade rollGrade(RandomSource random) {
		float r = random.nextFloat();
		return r < Artworks.SKETCH_CHANCE ? Artworks.Grade.SKETCH : r < Artworks.SKETCH_CHANCE + Artworks.FINE_CHANCE ? Artworks.Grade.FINE
			: Artworks.Grade.MASTER;
	}

	/**
	 * The item for a statue of {@code kind} that is {@code work}, carved in {@code realm} (null: nowhere known): it shows its
	 * grade's stone, names the realm it was carved in, and a bust names the ruler it is of.
	 */
	static ItemStack stack(ServerLevel level, Kind kind, Artworks.Work work, @Nullable Faction realm) {
		ItemStack stack = new ItemStack(BLOCKS.get(kind));
		stack.set(Artworks.WORK, work);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(work.gradeOf().key()), List.of()));
		if (realm != null) {
			if (kind == Kind.BUST) {
				stack.set(DataComponents.ITEM_NAME, bustName(level, realm));
			}
			stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("tooltip.jaymoskingdoms.statue.realm", realm.name())
				.withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GRAY)))));
		}
		return stack;
	}

	/** "Bust of (the ruler)": the one on {@code f}'s throne by name, else the realm's ruler unnamed. */
	static Component bustName(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		String name = null;
		PathfinderMob ruler = Rulers.of(Factions.level(server), f);
		if (ruler != null) {
			name = ruler.getName().getString();
		} else if (f.leader().isPresent()) {
			ServerPlayer p = server.getPlayerList().getPlayer(f.leader().get());
			if (p != null) {
				name = Post.nameOf(p).getString();
			}
		}
		return name == null || name.isBlank() ? Component.translatable("block.jaymoskingdoms.ruler_bust.of_realm", f.name())
			: Component.translatable("block.jaymoskingdoms.ruler_bust.of", name);
	}

	/** What a statue is, said to the one who used it: its name, grade and maker. */
	static void plaque(ServerPlayer player, ItemStack stack) {
		Artworks.Work work = Artworks.work(stack);
		if (work == null) {
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.statue.plaque", stack.getHoverName(), gradeName(work),
			Artworks.painterName(work)).withStyle(work.gradeOf() == Artworks.Grade.MASTER ? ChatFormatting.GOLD : ChatFormatting.GRAY));
	}

	// ---- standing them ------------------------------------------------------------------------------------------------

	/**
	 * Stands {@code stack} in the box {@code min}..{@code max}: on free, firm floor with room over it, its back to a wall and
	 * clear floor before it, out of doorways and a step from any other statue; indoors only if {@code indoors}. It belongs to
	 * {@code realm} and is for sale if {@code forSale}. Where it stands, or null if no spot was found in {@link #TRIES}.
	 */
	static @Nullable BlockPos standIn(ServerLevel level, BlockPos min, BlockPos max, ItemStack stack, int realm, boolean forSale, boolean indoors) {
		if (!(stack.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof Statue block)) {
			return null;
		}
		RandomSource random = level.getRandom();
		int sx = max.getX() - min.getX() + 1, sy = max.getY() - min.getY() + 1, sz = max.getZ() - min.getZ() + 1;
		Artworks.Work work = Artworks.work(stack);
		for (int t = 0; t < TRIES; t++) {
			BlockPos pos = new BlockPos(min.getX() + random.nextInt(sx), min.getY() + random.nextInt(sy), min.getZ() + random.nextInt(sz));
			if (!Loaded.made(level, pos.offset(-2, 0, -2), pos.offset(2, 0, 2)) || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()
				|| !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP) || indoors && level.canSeeSky(pos) || crowded(level, pos)) {
				continue;
			}
			int turn = random.nextInt(4);
			for (int i = 0; i < 4; i++) {
				Direction back = Direction.from2DDataValue((turn + i) % 4);
				BlockPos front = pos.relative(back.getOpposite());
				if (!level.getBlockState(pos.relative(back)).isSolidRender() || !level.getBlockState(front).isAir() || !level.getBlockState(front.above()).isAir()) {
					continue;
				}
				BlockState state = block.defaultBlockState().setValue(Statue.FACING, back.getOpposite())
					.setValue(Statue.GRADE, work == null ? 1 : work.gradeOf().ordinal());
				if (!level.setBlock(pos, state, Block.UPDATE_ALL)) {
					break;
				}
				if (level.getBlockEntity(pos) instanceof Statue.Entity e) {
					e.set(stack.copyWithCount(1), realm, forSale, null);
				}
				return pos;
			}
		}
		return null;
	}

	/** A doorway or another statue right beside {@code pos} (it would stand in the way). */
	private static boolean crowded(ServerLevel level, BlockPos pos) {
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 1, 1))) {
			BlockState s = level.getBlockState(p);
			if (s.is(BlockTags.DOORS) || s.is(BlockTags.FENCE_GATES) || s.getBlock() instanceof Statue) {
				return true;
			}
		}
		return false;
	}

	/** A statue a noble of {@code f} bought ({@link ArtDealing}) is stood indoors round its seat (true if it found a place). */
	static boolean standBought(ServerLevel level, Faction f, ItemStack stack) {
		return standIn(level, HungWorks.seatMin(f), HungWorks.seatMax(f), stack, f.id(), false, true) != null;
	}

	/**
	 * A court's statues of years gone by, stood the first time a player comes near ({@link HungWorks}): a castle
	 * {@link #CASTLE_OLD}, a lord's hall one by {@link #HALL_OLD}. Fine or better, by a sculptor long gone.
	 */
	static void standOld(ServerLevel level, Faction f, boolean castle, net.minecraft.world.entity.Entity near) {
		RandomSource random = level.getRandom();
		int n = castle ? CASTLE_OLD : random.nextFloat() < HALL_OLD ? 1 : 0;
		for (int i = 0; i < n; i++) {
			long day = Math.max(0L, level.getGameTime() / 24000L - (HungWorks.AGE_MIN + random.nextInt(HungWorks.AGE_MAX - HungWorks.AGE_MIN + 1)));
			Artworks.Grade grade = random.nextFloat() < OLD_MASTER ? Artworks.Grade.MASTER : Artworks.Grade.FINE;
			Artworks.Work work = new Artworks.Work(UUID.randomUUID(), McaCompat.citizenName(near, random.nextBoolean()), grade.ordinal(), day, f.id(), false);
			standIn(level, HungWorks.seatMin(f), HungWorks.seatMax(f), stack(level, roll(random), work, f), f.id(), false, true);
		}
	}

	// ---- taking them ----------------------------------------------------------------------------------------------------

	/**
	 * {@code player} is breaking the statue {@code e} at {@code pos}: if it is a realm's (stood in its court or a sculptor's
	 * yard by the realm, not set down by a player) and they aren't one who may take the realm's things, it is theft, as
	 * bad as the work is good, and what drops carries the realm's stolen mark.
	 */
	static void breaking(ServerLevel level, ServerPlayer player, BlockPos pos, Statue.Entity e) {
		Faction f = owner(level, pos, e, player);
		if (f == null) {
			return;
		}
		ItemStack stack = e.stack().isEmpty() ? new ItemStack(level.getBlockState(pos).getBlock()) : e.stack().copy();
		PaintingTheft.takenStatue(level, player, f, pos, stack, stack.getHoverName());
		e.setStack(stack);
	}

	/** The realm {@code e} belongs to, if {@code player} taking it would be theft; null otherwise. */
	static @Nullable Faction owner(ServerLevel level, BlockPos pos, Statue.Entity e, ServerPlayer player) {
		if (player.isCreative() || player.isSpectator() || e.placedBy() != null || e.realm() < 0) {
			return null;
		}
		Faction f = Factions.get(level.getServer(), e.realm());
		if (f == null || f.fallen()) {
			f = Theft.lawAt(level, pos);
		}
		return f == null || Theft.exempt(player, f) ? null : f;
	}
}
