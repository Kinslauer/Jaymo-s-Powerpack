package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Crude;
import com.jaymoskingdoms.player.gear.WeaponNeeds;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Kingdoms' ties to Jaymo's Tinkering (Tinkers' Construct, ported): the town smelteries stand and work, and tools are read right. */
public final class TinkeringTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Item item(final String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
	}

	/** Puts up a town smeltery with its front row's left end at {@code at}; its controller's place. */
	private static BlockPos raise(final GameTestHelper helper, final BlockPos at, final TownSmelteries.Size size, final int layout, final boolean old) {
		final ServerLevel level = helper.getLevel();
		final Blueprint plan = TownSmelteries.annex(size, Palette.PLAINS, false, layout, old, 77L + layout);
		final CampBuildings.Placer placer = new CampBuildings.Placer(at, Direction.NORTH, plan.width());
		CampBuildings.place(level, plan, placer);
		final BoundingBox box = BoundingBox.fromCorners(placer.at(0, 0, 0), placer.at(plan.width() - 1, plan.height(), plan.depth() - 1));
		TownSmelteries.settle(level, box);
		final BlockState controller = JobHalls.byId(TownSmelteries.CONTROLLER);
		for (final BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (level.getBlockState(p).is(controller.getBlock())) {
				return p.immutable();
			}
		}
		throw helper.assertionException("no controller in a %s smeltery", size);
	}

	/** Every size, set out each of its four ways, new and cracked, stands whole and takes its smith's lava. */
	@GameTest(maxTicks = 100)
	public void townSmelteriesStand(final GameTestHelper helper) {
		check(helper, TownSmelteries.available(), "the smeltery should be in the game");
		final BlockPos corner = helper.absolutePos(new BlockPos(7, 1, 0));
		final List<BlockPos> controllers = new ArrayList<>();
		final List<String> names = new ArrayList<>();
		for (final TownSmelteries.Size size : TownSmelteries.Size.values()) {
			for (int layout = 0; layout < 4; layout++) {
				controllers.add(raise(helper, corner.above(10 * controllers.size()), size, layout, layout % 2 == 1));
				names.add(size + " set out way " + layout);
			}
		}
		helper.runAfterDelay(60, () -> {
			for (int i = 0; i < controllers.size(); i++) {
				check(helper, TownSmelteries.Reach.formed(helper.getLevel(), controllers.get(i)), "a %s smeltery doesn't stand", names.get(i));
				check(helper, TownSmelteries.Reach.light(helper.getLevel(), controllers.get(i)), "a %s smeltery takes no lava", names.get(i));
				check(helper, TownSmelteries.Reach.fuel(helper.getLevel(), controllers.get(i)) == 1000, "a %s smeltery holds no lava", names.get(i));
			}
			helper.succeed();
		});
	}

	/** A smith's round: iron set in, melted, fined into steel, and poured into ingots on the table. (In a batch of its own: it stands out past
	 * its plot, in reach of the next one's people and blocks.) */
	@GameTest(maxTicks = 1200, environment = "jaymoskingdoms-test:smeltery")
	public void smithMeltsAndPoursSteel(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos controller = raise(helper, helper.absolutePos(new BlockPos(7, 1, 0)), TownSmelteries.Size.VILLAGE, 0, false);
		final BlockPos[] faucet = {null};
		for (final BlockPos p : BlockPos.betweenClosed(controller.offset(-4, -1, -4), controller.offset(4, 3, 4))) {
			if (level.getBlockState(p).is(JobHalls.byId(TownSmelteries.FAUCET).getBlock())) {
				faucet[0] = p.immutable();
			}
		}
		check(helper, faucet[0] != null, "no faucet");
		final BlockPos table = faucet[0].below();
		final int[] stage = {0};
		helper.onEachTick(() -> {
			// (just short of the time limit, which would only say that it ran out)
			check(helper, helper.getTick() < 1190 || stage[0] > 2, "stuck at step %s of 2: stands %s, %s mB of lava, melting %s, %s mB in the pool, pouring %s, table filling %s, "
				+ "rain %s, thunder %s, awake %s, faucet %s, table %s", stage[0], TownSmelteries.Reach.formed(level, controller), TownSmelteries.Reach.fuel(level, controller),
				TownSmelteries.Reach.melting(level, controller), TownSmelteries.Reach.pooled(level, controller), TownSmelteries.Reach.pouring(level, faucet[0]),
				TownSmelteries.Reach.filling(level, table), level.isRainingAt(controller.above(3)), level.isThundering(), level.isPositionEntityTicking(controller),
				level.getBlockState(faucet[0]), level.getBlockState(table));
			switch (stage[0]) {
				case 0 -> {
					if (TownSmelteries.Reach.formed(level, controller)) {
						check(helper, TownSmelteries.Reach.light(level, controller), "no lava went in");
						check(helper, TownSmelteries.Reach.insert(level, controller, new ItemStack(Items.IRON_INGOT)), "the iron didn't go in");
						stage[0]++;
					}
				}
				case 1 -> {
					if (!TownSmelteries.Reach.melting(level, controller)) {
						// (on to the next first: a check that fails is run again the next tick, and would tell of that instead)
						stage[0]++;
						check(helper, TownSmelteries.Reach.pooled(level, controller) == 90, "%s mB of iron", TownSmelteries.Reach.pooled(level, controller));
						check(helper, TownSmelteries.Reach.fine(level, controller, SmelteryWork.STEEL), "the iron wasn't fined");
						check(helper, TownSmelteries.Reach.pours(level, controller), "steel should pour");
						check(helper, TownSmelteries.Reach.pour(level, faucet[0]), "the faucet didn't open");
					}
				}
				case 2 -> {
					final ItemStack made = TownSmelteries.Reach.take(level, table);
					if (!made.isEmpty()) {
						check(helper, made.is(SteelRealms.ingot()), "poured %s", made);
						helper.succeed();
						stage[0]++;
					}
				}
				default -> {
				}
			}
		});
	}

	/** Tools and parts are read by what they're made of. */
	@GameTest
	public void toolsAreReadByMaterial(final GameTestHelper helper) {
		final ItemStack steel = PowersCompat.tinkerSword("steel", "wood"), silver = PowersCompat.tinkerSword("silver", "wood"),
			stars = PowersCompat.tinkerShuriken("iron", 4);
		check(helper, steel != null && steel.is(item("tconstruct:sword")), "no steel sword: %s", steel);
		check(helper, "steel".equals(Tinkered.head(steel)), "a steel sword's head reads as %s", Tinkered.head(steel));
		check(helper, Tinkered.materials(steel).contains("wood"), "its wood reads as %s", Tinkered.materials(steel));
		check(helper, WeaponNeeds.metal(steel) == WeaponNeeds.Metal.STEEL, "a steel sword asks as %s", WeaponNeeds.metal(steel));
		check(helper, WeaponNeeds.kind(steel) == WeaponNeeds.Kind.SWORD, "a tinkered sword is a %s", WeaponNeeds.kind(steel));
		check(helper, silver != null && "silver".equals(Tinkered.head(silver)), "a silver sword: %s", silver);
		check(helper, stars != null && stars.is(item("tconstruct:shuriken")), "no shuriken: %s", stars);
		check(helper, Tinkered.head(new ItemStack(Items.IRON_SWORD)) == null, "an iron sword isn't tinkered");
		final Map<Item, String> crude = Map.of(Items.STONE_AXE, "hand_axe", Items.STONE_PICKAXE, "pickaxe", Items.STONE_SWORD, "sword");
		crude.forEach((plain, made) -> {
			final ItemStack tool = Crude.stack(plain, null);
			check(helper, tool.is(item("tconstruct:" + made)), "a stone %s is made as %s", made, tool);
		});
		helper.succeed();
	}
}
