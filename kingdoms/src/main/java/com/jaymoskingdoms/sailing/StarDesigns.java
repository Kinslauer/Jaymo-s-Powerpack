package com.jaymoskingdoms.sailing;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Tinkerer's star ships, drawn whole ({@code tools/gen_star_ships.py}). Andy's pick, the Wayfarer: "Build your own hull round a
 * star engine, or raise this one ready-made". Her plans ({@link PlansItem}), used on a star engine standing on open ground, take what
 * she's built of from your pack and the chests near, and she goes up block by block, keel first. The first engine and the plans are
 * in the wreck of one of them out in deep space ({@link #wreck}, called from Jaymo's Powers).
 */
public final class StarDesigns {
	// ---- tuning ----
	/** Blocks set a tick as she goes up (she's some 1,200), and how far round the engine chests are looked in. */
	static final int A_TICK = 3, CHESTS = 7;
	/** How far ahead of the engine her stern is laid (blocks), so nobody is walled into her. */
	static final int AHEAD = 3;
	/** The most blocks in her way that are pointed out. */
	private static final int POINTED = 60;

	/** One thing she's built of: how many, what counts, and what it's called in the plans. */
	record Need(int count, Predicate<ItemStack> is, String key) {
	}

	static final List<Need> WAYFARER_NEEDS = List.of(
		new Need(192, s -> s.is(Items.COPPER_INGOT), "copper"),
		new Need(96, s -> s.is(Items.IRON_INGOT), "iron"),
		new Need(128, s -> s.is(ItemTags.PLANKS), "planks"),
		new Need(48, s -> s.is(Items.GLASS), "glass"));

	/** One block of a design: across, up from her keel, along her (bow +z). */
	record Cell(BlockPos at, BlockState state) {
	}

	private static final java.util.Map<String, List<Cell>> DRAWN = new java.util.HashMap<>();

	/** One of them going up. */
	private static final class Rising {
		final ServerLevel level;
		final List<Cell> cells;
		final BlockPos keel;
		final Direction bow;
		final java.util.UUID by;
		int next;

		Rising(ServerLevel level, List<Cell> cells, BlockPos keel, Direction bow, java.util.UUID by) {
			this.level = level;
			this.cells = cells;
			this.keel = keel;
			this.bow = bow;
			this.by = by;
		}
	}

	private static final List<Rising> RISING = new ArrayList<>();

	private StarDesigns() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!RISING.isEmpty()) {
				RISING.removeIf(r -> raise(r, A_TICK));
			}
		});
		// (a world closed with one half up is saved with her whole: she's paid for)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			RISING.forEach(r -> raise(r, Integer.MAX_VALUE));
			RISING.clear();
		});
	}

	// ---------------------------------------------------------------- the design

	/** Her blocks, keel first. */
	static List<Cell> wayfarer() {
		return design("wayfarer");
	}

	private static List<Cell> design(String name) {
		return DRAWN.computeIfAbsent(name, StarDesigns::read);
	}

	/** Design {@code name} ready made, hanging at {@code at} (her keel) with her bow toward {@code yaw}; called from Jaymo's Powers. Null without one. */
	public static @Nullable Ship launch(ServerLevel level, String name, Vec3 at, float yaw) {
		List<Ship.Piece> pieces = new ArrayList<>();
		for (Cell c : design(name)) {
			pieces.add(new Ship.Piece(Block.getId(c.state()), c.at().getX(), c.at().getY(), c.at().getZ()));
		}
		return pieces.isEmpty() ? null : Ship.drawn(level, pieces, at, yaw);
	}

	private static List<Cell> read(String name) {
		List<Cell> cells = new ArrayList<>();
		try (InputStream in = StarDesigns.class.getResourceAsStream("/data/jaymoskingdoms/star_ships/" + name + ".json")) {
			if (in == null) {
				return List.of();
			}
			JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			List<BlockState> palette = new ArrayList<>();
			for (var said : json.getAsJsonArray("palette")) {
				palette.add(state(said.getAsString()));
			}
			JsonArray runs = json.getAsJsonArray("runs");
			for (int i = 0; i + 4 < runs.size(); i += 5) {
				int x = runs.get(i).getAsInt(), y = runs.get(i + 1).getAsInt(), z = runs.get(i + 2).getAsInt(), n = runs.get(i + 3).getAsInt();
				BlockState state = palette.get(runs.get(i + 4).getAsInt());
				for (int k = 0; k < n && !state.isAir(); k++) {
					cells.add(new Cell(new BlockPos(x + k, y, z), state));
				}
			}
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Star ship {} can't be read", name, e);
		}
		cells.sort(Comparator.comparingInt((Cell c) -> c.at().getY()).thenComparingInt(c -> c.at().getZ()).thenComparingInt(c -> Math.abs(c.at().getX())));
		return List.copyOf(cells);
	}

	private static BlockState state(String said) {
		try {
			return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, said, false).blockState();
		} catch (CommandSyntaxException e) {
			JaymosKingdoms.LOGGER.warn("There is no block {}", said);
			return Blocks.AIR.defaultBlockState();
		}
	}

	// ---------------------------------------------------------------- raising one

	/** {@code player} uses the plans on the star engine at {@code engine}: she goes up ahead of them, or they're told what's wanting. */
	static void raise(ServerLevel level, BlockPos engine, ServerPlayer player) {
		List<Cell> cells = wayfarer();
		if (cells.isEmpty()) {
			return;
		}
		Direction bow = player.getDirection();
		Rotation turn = ShipKits.turn(bow);
		int stern = cells.stream().mapToInt(c -> c.at().getZ()).min().orElse(0);
		BlockPos keel = engine.relative(bow, AHEAD - stern);
		List<BlockPos> blocked = new ArrayList<>();
		for (Cell c : cells) {
			BlockPos at = keel.offset(c.at().rotate(turn));
			if (at.getY() >= level.getMaxY()) {
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.too_high"));
				return;
			}
			if (!com.jaymoskingdoms.Loaded.made(level, at)) {
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.no_room"));
				return;
			}
			BlockState there = level.getBlockState(at);
			if (!there.isAir() && !there.canBeReplaced()) {
				blocked.add(at);
			}
		}
		if (!blocked.isEmpty()) {
			for (int i = 0; i < Math.min(POINTED, blocked.size()); i++) {
				BlockPos at = blocked.get(i * blocked.size() / Math.min(POINTED, blocked.size()));
				level.sendParticles(player, ParticleTypes.FLAME, true, true, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 6, 0.4, 0.4, 0.4, 0.0);
			}
			player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.no_room"));
			return;
		}
		if (!player.getAbilities().instabuild) {
			List<Container> from = stores(level, engine, player);
			for (Need need : WAYFARER_NEEDS) {
				int have = have(from, need);
				if (have < need.count()) {
					player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.wants", need.count() - have, Component.translatable("ship.jaymoskingdoms.star.need." + need.key()))
						.withStyle(ChatFormatting.GOLD));
					return;
				}
			}
			for (Need need : WAYFARER_NEEDS) {
				take(from, need);
			}
		}
		int fuel = level.getBlockState(engine).getValue(StarEngineBlock.FUEL);
		boolean dial = level.getBlockState(engine).getValue(StarEngineBlock.DIAL);
		level.setBlockAndUpdate(engine, Blocks.AIR.defaultBlockState());
		// (its own fire goes into her engine)
		List<Cell> hers = new ArrayList<>(cells.size());
		for (Cell c : cells) {
			hers.add(c.state().getBlock() instanceof StarEngineBlock ? new Cell(c.at(), c.state().setValue(StarEngineBlock.FUEL, fuel).setValue(StarEngineBlock.DIAL, dial)) : c);
		}
		RISING.add(new Rising(level, hers, keel, bow, player.getUUID()));
		level.playSound(null, engine, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.6F, 0.7F);
		player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.rising").withStyle(ChatFormatting.GOLD));
	}

	/** {@code count} more blocks of {@code r}; true when she's done. */
	private static boolean raise(Rising r, int count) {
		Rotation turn = ShipKits.turn(r.bow);
		for (int n = 0; n < count && r.next < r.cells.size(); n++, r.next++) {
			Cell c = r.cells.get(r.next);
			BlockPos at = r.keel.offset(c.at().rotate(turn));
			r.level.setBlock(at, c.state().rotate(turn), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			if (r.next % 12 == 0) {
				r.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 8, 0.5, 0.5, 0.5, 0.1);
				r.level.playSound(null, at, c.state().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.7F, 0.8F + 0.5F * r.next / r.cells.size());
			}
		}
		if (r.next < r.cells.size()) {
			return false;
		}
		BlockPos lo = null, hi = null, helm = null;
		for (Cell c : r.cells) {
			BlockPos at = r.keel.offset(c.at().rotate(turn));
			lo = lo == null ? at : new BlockPos(Math.min(lo.getX(), at.getX()), Math.min(lo.getY(), at.getY()), Math.min(lo.getZ(), at.getZ()));
			hi = hi == null ? at : new BlockPos(Math.max(hi.getX(), at.getX()), Math.max(hi.getY(), at.getY()), Math.max(hi.getZ(), at.getZ()));
			helm = c.state().getBlock() instanceof HelmBlock ? at : helm;
		}
		if (helm != null) {
			// (the ground she stands on isn't hers)
			Ship.boundTo(r.level, helm, new BoundingBox(lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()));
			r.level.playSound(null, helm, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 1.0F, 0.7F);
		}
		ServerPlayer by = r.level.getServer().getPlayerList().getPlayer(r.by);
		if (by != null) {
			by.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.raised").withStyle(ChatFormatting.GOLD));
		}
		return true;
	}

	/** The player's pack and every chest and barrel near {@code engine}. */
	private static List<Container> stores(ServerLevel level, BlockPos engine, ServerPlayer player) {
		List<Container> from = new ArrayList<>();
		from.add(player.getInventory());
		for (BlockPos at : BlockPos.betweenClosed(engine.offset(-CHESTS, -2, -CHESTS), engine.offset(CHESTS, 3, CHESTS))) {
			if (level.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity box && box.getLootTable() == null) {
				from.add(box);
			}
		}
		return from;
	}

	private static int have(List<Container> from, Need need) {
		int n = 0;
		for (Container box : from) {
			for (int i = 0; i < box.getContainerSize(); i++) {
				ItemStack stack = box.getItem(i);
				n += need.is().test(stack) ? stack.getCount() : 0;
			}
		}
		return n;
	}

	private static void take(List<Container> from, Need need) {
		int left = need.count();
		for (Container box : from) {
			for (int i = 0; i < box.getContainerSize() && left > 0; i++) {
				ItemStack stack = box.getItem(i);
				if (need.is().test(stack)) {
					int n = Math.min(left, stack.getCount());
					left -= n;
					box.removeItem(i, n);
				}
			}
			box.setChanged();
		}
	}

	// ---------------------------------------------------------------- the wreck of one

	/** Bites out of the wreck, in her frame: where, and how wide. */
	private static final double[][] BITES = {{0.0, 7.0, 9.0, 3.4}, {4.5, 3.0, 8.5, 2.4}, {-7.0, 2.0, -11.0, 3.0}, {3.0, 9.0, -10.0, 2.7}, {-3.5, 4.0, -1.0, 2.2}, {-1.0, 1.0, 11.0, 2.4}, {2.0, 0.0, -5.0, 2.0}};
	/** Forward of here (z) her bow has broken off, and lies so far off. */
	private static final int BROKEN = 11;
	private static final BlockPos BOW_LIES = new BlockPos(3, -2, 5);

	/**
	 * The first of them, long lost: her deck's middle at {@code centre}, holed and broken, with her engine still in her and her plans in
	 * the galley chest. Called from Jaymo's Powers, which keeps her out in deep space.
	 */
	public static void wreck(ServerLevel level, BlockPos centre) {
		BlockPos keel = centre.below(4);
		for (Cell c : wayfarer()) {
			BlockPos p = c.at();
			Block block = c.state().getBlock();
			if (block instanceof HelmBlock || block instanceof StarGunBlock) {
				continue;
			}
			boolean engine = block instanceof StarEngineBlock;
			boolean gone = false;
			for (double[] b : BITES) {
				double dx = p.getX() - b[0], dy = p.getY() - b[1], dz = p.getZ() - b[2];
				// (ragged at its edge)
				double ragged = (Math.floorMod(p.getX() * 7 + p.getY() * 13 + p.getZ() * 5, 10) - 5) * 0.12;
				gone |= dx * dx + dy * dy + dz * dz < (b[3] + ragged) * (b[3] + ragged);
			}
			if (gone && !engine && p.getZ() < BROKEN) {
				continue;
			}
			BlockPos at = keel.offset(p);
			if (p.getZ() >= BROKEN) {
				if (Math.floorMod(p.getX() * 3 + p.getY() * 5 + p.getZ() * 11, 4) == 0) {
					continue;
				}
				at = at.offset(BOW_LIES);
			}
			BlockState state = block instanceof EscapeHatchBlock ? c.state().setValue(EscapeHatchBlock.SPENT, true) : c.state();
			if (block instanceof net.minecraft.world.level.block.RotatedPillarBlock && c.state().getLightEmission() > 0 && Math.floorMod(p.getZ(), 2) == 1) {
				// (half her lights are out)
				state = Blocks.OAK_PLANKS.defaultBlockState();
			}
			level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		BlockPos chest = keel.offset(2, 5, -7);
		if (level.getBlockEntity(chest) instanceof Container box) {
			box.setItem(4, new ItemStack(Sailing.WAYFARER_PLANS));
			box.setItem(11, new ItemStack(Sailing.STAR_BELL_ITEM, 2));
			box.setItem(15, new ItemStack(Items.BLAZE_POWDER, 6));
			box.setItem(20, new ItemStack(Items.COPPER_INGOT, 24));
			box.setChanged();
		}
	}

	/** Her plans. */
	public static final class PlansItem extends Item {
		public PlansItem(Item.Properties properties) {
			super(properties);
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("ship.jaymoskingdoms.star.plans_use").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("ship.jaymoskingdoms.star.plans_room").withStyle(ChatFormatting.GRAY));
			for (Need need : WAYFARER_NEEDS) {
				builder.accept(Component.translatable("ship.jaymoskingdoms.kit_needs", need.count(), Component.translatable("ship.jaymoskingdoms.star.need." + need.key())).withStyle(ChatFormatting.DARK_GRAY));
			}
		}
	}
}
