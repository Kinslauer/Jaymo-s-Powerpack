package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.HelmBlock;
import com.jaymoskingdoms.sailing.Sailing;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.ShipCannonBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * The airship village's ships (Integrated Villages) and the illagers' balloon, fitted out to fly: where each one's wheel
 * stands on her open deck, where her guns and her bomb hatch go, and which end is her bow. Used by the Cloud Sea's fleets
 * ({@link SkyFleets}), the sky pirates (the fletcher's ship with guns, {@link SkyPirates}), the realms' patrols (the
 * cartographer's, {@link AirPatrols}) and the steam towns' own airship (the leatherworker's, {@link SteamAirships}), as Andy
 * picked. All are too heavy for their cloth by our figures, so they fly only borne up ({@link Crew#LIFTED}, or
 * {@link Fleet#castOffBorne}); shoot a third of the bag away and they come down ({@link Ship}).
 * <p>Every place below is in her template's own frame, where her bow points south (+z). Without Integrated Villages in the
 * game the village's five aren't there ({@link #there}), and whoever wanted one falls back on a small ship of ours.
 */
final class VillageShips {
	/** What is done to her once she is laid, besides her wheel, guns and hatch. */
	private interface Fitting {
		void fit(Laid ship);
	}

	/**
	 * One of the ships: her template, her wheel (who holds it stands just aft of it), her guns (the low-x ones fire that way,
	 * the rest the other), her hatch (null: none), what else is changed about her.
	 */
	record Plan(Identifier id, @Nullable BlockPos helm, List<BlockPos> guns, @Nullable BlockPos hatch, @Nullable Fitting fitting) {
	}

	static final Plan FARMHOUSE = new Plan(iv("farmhouse"), new BlockPos(6, 10, 18), List.of(), null, null);
	static final Plan FLETCHER = new Plan(iv("fletcher"), new BlockPos(6, 9, 13),
		List.of(new BlockPos(2, 9, 11), new BlockPos(2, 9, 14), new BlockPos(10, 9, 11), new BlockPos(10, 9, 14)), new BlockPos(6, 8, 15), null);
	static final Plan CARTOGRAPHER = new Plan(iv("cartographer"), new BlockPos(16, 12, 26), List.of(new BlockPos(8, 12, 33), new BlockPos(24, 12, 33)),
		null, null);
	static final Plan LEATHERWORKER = new Plan(iv("leatherworker"), new BlockPos(13, 12, 18), List.of(), null, null);
	static final Plan LIBRARY = new Plan(iv("library"), new BlockPos(15, 14, 33), List.of(), null, null);
	static final Plan BALLOON = new Plan(JaymosKingdoms.id("illager_sites/illager_balloon"), new BlockPos(6, 7, 7), List.of(), new BlockPos(6, 6, 5),
		VillageShips::widerCar);
	/** A steam town's own airship: the leatherworker's, her side open for a gangway, her stores left empty ({@link #GANGWAY}). */
	static final Plan STEAMER = new Plan(LEATHERWORKER.id(), LEATHERWORKER.helm(), List.of(), null, VillageShips::openSide);
	/** The steamer's blocks lie between these; a gangway to her comes up to (x, its floor's y, z and z + 1), a block short of her side. */
	static final BlockPos STEAMER_LOW = new BlockPos(0, 4, 2), STEAMER_HIGH = new BlockPos(26, 30, 44), GANGWAY = new BlockPos(21, 11, 17);

	private VillageShips() {
	}

	static Identifier iv(String ship) {
		return Identifier.fromNamespaceAndPath("integrated_villages", "airship_village/ship/airship_village_" + ship);
	}

	/** A ship laid as blocks: where, and how her template's frame turned to lie so. */
	record Laid(ServerLevel level, StructurePlaceSettings settings, BlockPos origin, BoundingBox box) {
		BlockPos at(BlockPos local) {
			return StructureTemplate.calculateRelativePosition(this.settings, local).offset(this.origin);
		}

		void set(int x, int y, int z, BlockState state) {
			BlockPos at = this.at(new BlockPos(x, y, z));
			this.level.removeBlockEntity(at);
			this.level.setBlock(at, state.rotate(this.settings.getRotation()), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
		}

		/** The block at {@code from} (and what it holds: a banner's marks) moved to {@code to}. */
		void move(BlockPos from, BlockPos to) {
			BlockPos a = this.at(from), b = this.at(to);
			BlockState state = this.level.getBlockState(a);
			BlockEntity be = this.level.getBlockEntity(a);
			CompoundTag tag = be == null ? null : be.saveWithFullMetadata(this.level.registryAccess());
			this.level.setBlock(b, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			if (tag != null) {
				BlockEntity moved = BlockEntity.loadStatic(b, state, tag, this.level.registryAccess());
				if (moved != null) {
					this.level.setBlockEntity(moved);
				}
			}
			this.level.removeBlockEntity(a);
			this.level.setBlock(a, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
		}
	}

	/** Whether {@code plan}'s ship is in the game. */
	static boolean there(ServerLevel level, Plan plan) {
		return template(level, plan.id()) != null;
	}

	private static @Nullable StructureTemplate template(ServerLevel level, Identifier id) {
		Optional<StructureTemplate> found = level.getServer().getStructureTemplateManager().get(id);
		return found.isEmpty() || found.get().getSize().getX() == 0 ? null : found.get();
	}

	/** The turn that takes a template's bow (south) to {@code bow}. */
	static Rotation turn(Direction bow) {
		for (Rotation r : Rotation.values()) {
			if (r.rotate(Direction.SOUTH) == bow) {
				return r;
			}
		}
		return Rotation.NONE;
	}

	static StructurePlaceSettings settings(Rotation turn) {
		// (some were saved with structure blocks in them, which nothing can lift off the ground)
		return new StructurePlaceSettings().setRotation(turn).setIgnoreEntities(true).addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
			.addProcessor(JigsawReplacementProcessor.INSTANCE);
	}

	/** The ship {@code id}'s size laid with her bow toward {@code bow}, or null if there's no such ship. */
	static @Nullable Vec3i size(ServerLevel level, Identifier id, Direction bow) {
		StructureTemplate template = template(level, id);
		return template == null ? null : template.getSize(turn(bow));
	}

	/**
	 * The ship {@code id} laid as blocks with her keel at {@code keel}'s height, her middle there and her bow toward
	 * {@code bow}, in open sky with no player within {@code hide}. Null (nothing laid) if there's no such ship or no room.
	 */
	static @Nullable Laid lay(ServerLevel level, Identifier id, BlockPos keel, Direction bow, double hide) {
		StructureTemplate template = template(level, id);
		if (template == null) {
			return null;
		}
		StructurePlaceSettings settings = settings(turn(bow));
		// (turned, a template lies on another side of its origin: set by its box's own middle)
		BoundingBox about = template.getBoundingBox(settings, BlockPos.ZERO);
		BlockPos origin = keel.offset(-Math.floorDiv(about.minX() + about.maxX(), 2), -about.minY(), -Math.floorDiv(about.minZ() + about.maxZ(), 2));
		BoundingBox box = template.getBoundingBox(settings, origin);
		BlockPos lo = new BlockPos(box.minX(), box.minY(), box.minZ()), hi = new BlockPos(box.maxX(), box.maxY(), box.maxZ());
		if (!Loaded.made(level, lo, hi) || Raids.playerNear(level, keel, hide) || box.maxY() >= level.getMaxY()) {
			return null;
		}
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			if (!level.getBlockState(p).isAir()) {
				return null;
			}
		}
		template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS);
		return new Laid(level, settings, origin, box);
	}

	/** {@code plan}'s ship laid with her template's corner at {@code origin}, turned {@code turn}, over whatever is there, and fitted out. False: no such ship. */
	static boolean layAt(ServerLevel level, Plan plan, BlockPos origin, Rotation turn, @Nullable DyeColor bag) {
		StructureTemplate template = template(level, plan.id());
		if (template == null) {
			return false;
		}
		StructurePlaceSettings settings = settings(turn);
		template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS);
		fit(new Laid(level, settings, origin, template.getBoundingBox(settings, origin)), plan, bag, false);
		return true;
	}

	/** Her bag dyed {@code bag} (null: as she is), her wheel set, her guns and hatch too if she's {@code armed}, and whatever else her plan changes. */
	private static void fit(Laid ship, Plan plan, @Nullable DyeColor bag, boolean armed) {
		ServerLevel level = ship.level();
		if (bag != null && bag != DyeColor.WHITE) {
			BlockState cloth = Blocks.WOOL.pick(bag).defaultBlockState();
			Block white = Blocks.WOOL.pick(DyeColor.WHITE);
			for (BlockPos p : box(ship.box())) {
				if (level.getBlockState(p).is(white)) {
					level.setBlock(p, cloth, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
		if (plan.fitting() != null) {
			plan.fitting().fit(ship);
		}
		if (plan.helm() != null) {
			ship.set(plan.helm().getX(), plan.helm().getY(), plan.helm().getZ(), Sailing.HELM.defaultBlockState().setValue(HelmBlock.FACING, Direction.SOUTH));
		}
		if (armed) {
			for (BlockPos gun : plan.guns()) {
				Direction out = gun.getX() < plan.helm().getX() ? Direction.WEST : Direction.EAST;
				ship.set(gun.getX(), gun.getY(), gun.getZ(), Sailing.CANNON.defaultBlockState().setValue(ShipCannonBlock.FACING, out));
			}
			if (plan.hatch() != null) {
				ship.set(plan.hatch().getX(), plan.hatch().getY(), plan.hatch().getZ(),
					Sailing.BOMB_HATCH.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP));
			}
		}
	}

	/**
	 * {@code plan}'s ship put out in the sky with {@code crew} (nobody aboard yet): laid as {@link #lay} has it, fitted out and
	 * cast off at once. Null (nothing left behind) if she couldn't be. Her crew's flag must be one of {@link Crew#LIFTED}.
	 */
	static @Nullable Ship launch(ServerLevel level, Plan plan, BlockPos keel, Direction bow, @Nullable DyeColor bag, boolean armed, Crew crew, double hide) {
		Laid laid = lay(level, plan.id(), keel, bow, hide);
		if (laid == null || plan.helm() == null) {
			return null;
		}
		fit(laid, plan, bag, armed);
		Ship ship = Fleet.castOff(level, laid.at(plan.helm()), crew);
		if (ship != null && !ship.flying()) {
			ship.discard();
			ship = null;
		}
		if (ship == null) {
			JaymosKingdoms.LOGGER.warn("Village ships: {} wouldn't cast off at {}", plan.id(), keel);
		}
		// whatever of her wasn't joined to her (or all of her, if she couldn't fly) is taken out of the sky again
		for (BlockPos p : box(laid.box())) {
			if (!level.getBlockState(p).isAir()) {
				level.removeBlockEntity(p);
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
		return ship;
	}

	private static Iterable<BlockPos> box(BoundingBox box) {
		return BlockPos.betweenClosed(new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.maxX(), box.maxY(), box.maxZ()));
	}

	/**
	 * The illagers' balloon has a car one step across, with no room in it for a wheel and anyone but the hand that holds it:
	 * it is given a floor and a rail a block farther out all round, its corner posts kept, its banners hung on the new edge.
	 */
	private static void widerCar(Laid ship) {
		BlockState air = Blocks.AIR.defaultBlockState(), rail = Blocks.SPRUCE_FENCE.defaultBlockState(), floor = Blocks.SPRUCE_PLANKS.defaultBlockState();
		ship.move(new BlockPos(6, 6, 4), new BlockPos(6, 6, 3));
		ship.move(new BlockPos(6, 6, 8), new BlockPos(6, 6, 9));
		ship.move(new BlockPos(8, 6, 6), new BlockPos(9, 6, 6));
		List<BlockPos> rails = new ArrayList<>();
		for (int x = 4; x <= 8; x++) {
			for (int z = 4; z <= 8; z++) {
				boolean edge = x == 4 || x == 8 || z == 4 || z == 8, post = x != 6 && z != 6;
				if (edge) {
					ship.set(x, 6, z, floor);
				}
				ship.set(x, 7, z, edge || post ? rail : air);
				if (edge || post) {
					rails.add(ship.at(new BlockPos(x, 7, z)));
				}
			}
		}
		join(ship.level(), rails);
	}

	/** Each of {@code at} joined to its neighbours (a rail's arms), and never waterlogged. */
	static void join(ServerLevel level, List<BlockPos> at) {
		for (BlockPos p : at) {
			BlockState state = level.getBlockState(p);
			BlockState next = Block.updateFromNeighbourShapes(state, level, p);
			if (next.hasProperty(BlockStateProperties.WATERLOGGED)) {
				next = next.setValue(BlockStateProperties.WATERLOGGED, false);
			}
			if (next != state) {
				level.setBlock(p, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	/** Two steps of her side opened at the deck, with a sill, for whoever comes aboard over a gangway; and nothing in her chests to carry off. */
	private static void openSide(Laid ship) {
		BlockState air = Blocks.AIR.defaultBlockState();
		for (int z = GANGWAY.getZ(); z <= GANGWAY.getZ() + 1; z++) {
			ship.set(18, 12, z, air);
			ship.set(19, 12, z, air);
			ship.set(19, 11, z, Blocks.JUNGLE_PLANKS.defaultBlockState());
		}
		for (BlockPos p : box(ship.box())) {
			if (ship.level().getBlockState(p).hasBlockEntity() && ship.level().getBlockEntity(p) instanceof RandomizableContainerBlockEntity chest) {
				chest.setLootTable(null);
			}
		}
	}
}
