package com.jaymoskingdoms;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.jaymoskingdoms.blossomland.ShoreThings;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

/** The shore's baskets, fishing net and boiling pot ({@link ShoreThings}). */
public final class ShoreThingsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static JsonObject json(final String path) {
		final InputStream in = ShoreThingsTests.class.getResourceAsStream("/assets/jaymoskingdoms/" + path);
		if (in == null) {
			throw new IllegalStateException("no " + path);
		}
		return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
	}

	/** A model's extent, clipped to its block, as {x0, y0, z0, x1, y1, z1} in sixteenths. */
	private static double[] extent(final String model) {
		final JsonObject m = json("models/" + model.substring(model.indexOf(':') + 1) + ".json");
		final double[] e = {16, 16, 16, 0, 0, 0};
		for (final JsonElement el : m.getAsJsonArray("elements")) {
			final JsonArray from = el.getAsJsonObject().getAsJsonArray("from"), to = el.getAsJsonObject().getAsJsonArray("to");
			for (int i = 0; i < 3; i++) {
				e[i] = Math.min(e[i], Math.max(0, from.get(i).getAsDouble()));
				e[i + 3] = Math.max(e[i + 3], Math.min(16, to.get(i).getAsDouble()));
			}
		}
		return e;
	}

	/** Turned about y as the blockstate turns it (a quarter at a time: x, z to 16 - z, x). */
	private static double[] turn(final double[] e, final int y) {
		double[] b = e;
		for (int i = 0; i < Math.floorMod(y, 360) / 90; i++) {
			b = new double[] {16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]};
		}
		return b;
	}

	private static boolean fits(final BlockState state, final String key) {
		if (key.isEmpty()) {
			return true;
		}
		for (final String pair : key.split(",")) {
			final String[] kv = pair.split("=");
			final Property<?> p = state.getBlock().getStateDefinition().getProperty(kv[0]);
			if (p == null || !name(state, p).equals(kv[1])) {
				return false;
			}
		}
		return true;
	}

	private static <T extends Comparable<T>> String name(final BlockState state, final Property<T> p) {
		return p.getName(state.getValue(p));
	}

	@GameTest
	public void eachHasItsNameRecipeLootAndTool(final GameTestHelper helper) {
		for (final Map.Entry<String, Block> e : Map.of("basket", ShoreThings.BASKET, "fishing_net", ShoreThings.FISHING_NET, "boiling_pot", ShoreThings.BOILING_POT)
			.entrySet()) {
			final Block b = e.getValue();
			check(helper, b != null && b.getLootTable().isPresent(), "%s drops something", e.getKey());
			check(helper, helper.getLevel().getServer().getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, JaymosKingdoms.id("shore/" + e.getKey())))
				.isPresent(), "%s can be made", e.getKey());
			check(helper, b.defaultBlockState().is(BlockTags.MINEABLE_WITH_AXE) || b.defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE), "%s has a tool",
				e.getKey());
		}
		helper.succeed();
	}

	@GameTest
	public void everyOneStandsWhereItsModelIsDrawn(final GameTestHelper helper) {
		final StringBuilder wrong = new StringBuilder();
		for (final Map.Entry<String, Block> e : Map.of("basket", ShoreThings.BASKET, "fishing_net", ShoreThings.FISHING_NET, "boiling_pot", ShoreThings.BOILING_POT)
			.entrySet()) {
			final JsonObject variants = json("blockstates/" + e.getKey() + ".json").getAsJsonObject("variants");
			for (final BlockState s : e.getValue().getStateDefinition().getPossibleStates()) {
				final String key = variants.keySet().stream().filter(k -> fits(s, k)).findFirst().orElse(null);
				if (key == null) {
					wrong.append(s).append(" has no model; ");
					continue;
				}
				final JsonObject v = variants.getAsJsonObject(key);
				final double[] drawn = turn(extent(v.get("model").getAsString()), v.has("y") ? v.get("y").getAsInt() : 0);
				final AABB box = s.getShape(helper.getLevel(), BlockPos.ZERO, CollisionContext.empty()).bounds();
				final double[] ours = {box.minX * 16, box.minY * 16, box.minZ * 16, box.maxX * 16, box.maxY * 16, box.maxZ * 16};
				for (int i = 0; i < 6; i++) {
					if (Math.abs(drawn[i] - ours[i]) > 1.0) {
						wrong.append(String.format("%s: drawn %s, stands %s; ", s, java.util.Arrays.toString(drawn), java.util.Arrays.toString(ours)));
						break;
					}
				}
			}
		}
		check(helper, wrong.isEmpty(), "%s", wrong);
		helper.succeed();
	}

	@GameTest
	public void basketsStackToFourAndDropAsMany(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
		level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(at, ShoreThings.BASKET.defaultBlockState().setValue(ShoreThings.Basket.COUNT, 3));
		final List<ItemStack> drops = Block.getDrops(level.getBlockState(at), level, at, null);
		check(helper, drops.size() == 1 && drops.get(0).is(ShoreThings.BASKET.asItem()) && drops.get(0).getCount() == 3, "three baskets back, not %s", drops);
		level.setBlockAndUpdate(at.below(), Blocks.AIR.defaultBlockState());
		check(helper, level.getBlockState(at).isAir(), "a basket with nothing under it falls");
		helper.succeed();
	}

	@GameTest
	public void aNetHangsTwoHighAndGoesWhole(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
		level.setBlockAndUpdate(at, ShoreThings.FISHING_NET.defaultBlockState().setValue(ShoreThings.FishingNet.FACING, Direction.EAST));
		final BlockState top = level.getBlockState(at.above());
		check(helper, top.is(ShoreThings.FISHING_NET) && top.getValue(ShoreThings.FishingNet.UPPER) && top.getValue(ShoreThings.FishingNet.FACING) == Direction.EAST,
			"its top half hangs above, not %s", top);
		// (broken by someone: with no one near, a block drops nothing, UnwatchedDropsMixin)
		level.destroyBlock(at.above(), true, FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "netter")));
		check(helper, level.getBlockState(at).isAir(), "breaking its top takes its foot");
		helper.succeedWhen(() -> {
			final List<ItemEntity> dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3));
			final int nets = dropped.stream().filter(i -> i.getItem().is(ShoreThings.FISHING_NET.asItem())).mapToInt(i -> i.getItem().getCount()).sum();
			if (nets != 1) {
				throw helper.assertionException("one net back, not %s", nets);
			}
		});
	}

	/**
	 * (It isn't lit here: a burning pot lights the tests beside it, which measure their own light. It cooks as a smoker does
	 * because it is one, with the smoker's ticker.)
	 */
	@GameTest
	public void aHungPotIsASmokerAndFallsWithItsBeam(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
		level.setBlockAndUpdate(at.above(), Blocks.OAK_PLANKS.defaultBlockState());
		final BlockState hung = ShoreThings.BOILING_POT.defaultBlockState().setValue(ShoreThings.BoilingPot.HANGING, true);
		check(helper, hung.canSurvive(level, at) && !ShoreThings.BOILING_POT.defaultBlockState().canSurvive(level, at), "hangs from the beam, can't stand on air");
		level.setBlockAndUpdate(at, hung);
		check(helper, level.getBlockEntity(at) instanceof SmokerBlockEntity, "a smoker underneath");
		final SmokerBlockEntity pot = (SmokerBlockEntity)level.getBlockEntity(at);
		check(helper, hung.getTicker(level, BlockEntityTypes.SMOKER) != null, "it cooks as a smoker");
		check(helper, pot.getDisplayName().getContents() instanceof TranslatableContents t && t.getKey().equals("container.jaymoskingdoms.boiling_pot"),
			"opens as Boiling Pot, not %s", pot.getDisplayName());
		level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
		check(helper, level.getBlockState(at).isAir(), "the pot falls with its beam");
		helper.succeed();
	}

	@GameTest
	public void theFisheryHangsANetAndKeepsBasketsAndAPot(final GameTestHelper helper) {
		boolean net = false, basket = false, pot = false;
		for (long seed = 1; seed <= 40; seed++) {
			for (final Blueprint.Placement p : JobHalls.fishery(Buildings.Kit.wild(Palette.PLAINS, seed)).blocks()) {
				net |= p.state().is(ShoreThings.FISHING_NET);
				basket |= p.state().is(ShoreThings.BASKET);
				pot |= p.state().is(ShoreThings.BOILING_POT);
			}
		}
		check(helper, net && basket && pot, "net %s, basket %s, pot %s", net, basket, pot);
		helper.succeed();
	}
}
