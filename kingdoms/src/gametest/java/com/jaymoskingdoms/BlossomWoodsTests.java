package com.jaymoskingdoms;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.blossomland.BlossomWoods;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

/** Paper walls, sliding doors and tansu in every wood ({@link BlossomWoods}). */
public final class BlossomWoodsTests {
	private static final String[] WOODS = {"oak", "birch", "mangrove", "bamboo", "cherry", "black_pine", "keyaki", "kiso", "red_maple", "dark_cedar", "weeping_willow"};
	private static final String[] OWN = {"black_pine", "keyaki", "kiso", "red_maple", "dark_cedar", "weeping_willow"};

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Block block(final GameTestHelper helper, final String id) {
		final Block b = BuiltInRegistries.BLOCK.getOptional(JaymosKingdoms.id(id)).orElse(null);
		check(helper, b != null, "%s is a block", id);
		return b;
	}

	private static boolean made(final MinecraftServer server, final String id) {
		return server.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, JaymosKingdoms.id("woods/" + id))).isPresent();
	}

	@GameTest
	public void everyWoodHasItsWallsDoorAndTansuAndTheNewOnesTheirPlanks(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		int n = 0;
		for (final String wood : WOODS) {
			for (final String id : new String[] {wood + "_shoji", wood + "_checkered_shoji", wood + "_paly_shoji", wood + "_sliding_door", wood + "_tansu"}) {
				final Block b = block(helper, id);
				check(helper, b.defaultBlockState().is(BlockTags.MINEABLE_WITH_AXE), "%s comes off with an axe", id);
				check(helper, b.getLootTable().isPresent(), "%s drops something", id);
				check(helper, made(server, id), "%s has a recipe", id);
				n++;
			}
			check(helper, block(helper, wood + "_sliding_door").defaultBlockState().is(BlockTags.WOODEN_DOORS), "%s's door is a wooden door", wood);
			check(helper, block(helper, wood + "_tansu").defaultBlockState().is(BlossomWoods.TANSU), "%s's tansu is a tansu", wood);
		}
		final StringBuilder missing = new StringBuilder();
		for (final String wood : OWN) {
			check(helper, block(helper, wood + "_planks").asItem().getDefaultInstance().is(ItemTags.PLANKS), "%s planks are planks", wood);
			check(helper, block(helper, wood + "_stairs").asItem().getDefaultInstance().is(ItemTags.WOODEN_STAIRS), "%s stairs are wooden", wood);
			check(helper, block(helper, wood + "_slab").asItem().getDefaultInstance().is(ItemTags.WOODEN_SLABS), "%s slabs are wooden", wood);
			for (final String id : new String[] {wood + "_planks", wood + "_stairs", wood + "_slab"}) {
				if (!made(server, id)) {
					missing.append(id).append(' ');
				}
				n++;
			}
		}
		check(helper, missing.isEmpty(), "no recipe for %s (planks made in the grid are dropped: Powers' Uncraftable.STAINED lets these through)", missing);
		check(helper, n == 73, "73 blocks, not %s", n);
		helper.succeed();
	}

	@GameTest
	public void aTansuOpensUnderItsOwnName(final GameTestHelper helper) {
		final BlockPos at = new BlockPos(1, 1, 1);
		helper.setBlock(at, block(helper, "red_maple_tansu"));
		final BarrelBlockEntity chest = (BarrelBlockEntity)helper.getBlockEntity(at, BarrelBlockEntity.class);
		check(helper, chest.getDisplayName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
			&& t.getKey().equals("container.jaymoskingdoms.tansu"), "it says Tansu, not %s", chest.getDisplayName().getString());
		helper.succeed();
	}

	// ---- the door's shape against its drawn panel ----------------------------------------------------------------------

	private static JsonObject json(final String path) {
		final InputStream in = BlossomWoodsTests.class.getResourceAsStream("/assets/jaymoskingdoms/" + path);
		if (in == null) {
			throw new IllegalStateException("no " + path);
		}
		return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
	}

	/** The model's boxes inside its own block (in sixteenths), its parents' if it has none. */
	private static List<double[]> boxes(final String model) {
		JsonObject m = json("models/" + model.substring(model.indexOf(':') + 1) + ".json");
		while (!m.has("elements")) {
			final String parent = m.get("parent").getAsString();
			m = json("models/" + parent.substring(parent.indexOf(':') + 1) + ".json");
		}
		final List<double[]> out = new ArrayList<>();
		for (final JsonElement e : m.getAsJsonArray("elements")) {
			final JsonArray from = e.getAsJsonObject().getAsJsonArray("from"), to = e.getAsJsonObject().getAsJsonArray("to");
			final double x0 = Math.max(0, from.get(0).getAsDouble()), z0 = Math.max(0, from.get(2).getAsDouble());
			final double x1 = Math.min(16, to.get(0).getAsDouble()), z1 = Math.min(16, to.get(2).getAsDouble());
			if (x1 > x0 && z1 > z0) {
				out.add(new double[] {x0, z0, x1, z1});
			}
		}
		return out;
	}

	/** {@code box} turned {@code y} degrees as a blockstate turns a model (seen from above, clockwise). */
	private static double[] turn(final double[] box, final int y) {
		double[] b = box;
		for (int i = 0; i < Math.floorMod(y, 360) / 90; i++) {
			b = new double[] {16 - b[3], b[0], 16 - b[1], b[2]};
		}
		return b;
	}

	@GameTest
	public void aSlidingDoorStandsWhereItsPanelIsDrawn(final GameTestHelper helper) {
		final Block door = block(helper, "keyaki_sliding_door");
		final JsonObject variants = json("blockstates/keyaki_sliding_door.json").getAsJsonObject("variants");
		final StringBuilder wrong = new StringBuilder();
		for (final Direction facing : Direction.Plane.HORIZONTAL) {
			for (final DoorHingeSide hinge : DoorHingeSide.values()) {
				for (final boolean open : new boolean[] {false, true}) {
					final BlockState s = door.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HINGE, hinge).setValue(DoorBlock.OPEN, open)
						.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
					final String key = "facing=" + facing.getSerializedName() + ",half=lower,hinge=" + hinge.getSerializedName() + ",open=" + open;
					final JsonObject v = variants.getAsJsonObject(key);
					final int y = v.has("y") ? v.get("y").getAsInt() : 0;
					double x0 = 16, z0 = 16, x1 = 0, z1 = 0;
					for (final double[] b : boxes(v.get("model").getAsString())) {
						final double[] t = turn(b, y);
						x0 = Math.min(x0, t[0]);
						z0 = Math.min(z0, t[1]);
						x1 = Math.max(x1, t[2]);
						z1 = Math.max(z1, t[3]);
					}
					final AABB ours = s.getShape(helper.getLevel(), BlockPos.ZERO, CollisionContext.empty()).bounds();
					final double ox0 = ours.minX * 16, oz0 = ours.minZ * 16, ox1 = ours.maxX * 16, oz1 = ours.maxZ * 16;
					// (the same side of the block, in both directions: centres within a couple of sixteenths)
					final boolean near = Math.abs((x0 + x1) / 2 - (ox0 + ox1) / 2) <= 2.5 && Math.abs((z0 + z1) / 2 - (oz0 + oz1) / 2) <= 2.5;
					if (!near) {
						wrong.append(String.format("%s: drawn %.1f,%.1f-%.1f,%.1f, stands %.1f,%.1f-%.1f,%.1f; ", key, x0, z0, x1, z1, ox0, oz0, ox1, oz1));
					}
				}
			}
		}
		check(helper, wrong.isEmpty(), "%s", wrong);
		check(helper, Shapes.block() != null, "");
		helper.succeed();
	}
}
