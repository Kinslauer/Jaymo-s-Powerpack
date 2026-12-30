package com.jaymospowers.test;

import com.jaymospowers.tinkering.CrudeTools;
import com.jaymospowers.tinkering.PartType;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ToolType;
import com.jaymospowers.tinkering.Trait;
import com.jaymospowers.tinkering.WeaponPartItem;
import com.jaymospowers.tinkering.WeaponParts;
import com.jaymospowers.tinkering.smeltery.Melting;
import com.jaymospowers.tinkering.smeltery.Molten;
import com.jaymospowers.tinkering.smithing.Grade;
import com.jaymospowers.tinkering.smithing.Grades;
import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import slimeknights.tconstruct.library.recipe.partbuilder.ItemPartRecipe;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.FaucetBlock;
import slimeknights.tconstruct.smeltery.block.component.SearedTankBlock.TankType;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.FaucetBlockEntity;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.tables.block.entity.table.TinkerStationBlockEntity;

/**
 * Powers' own tinkering on Jaymo's Tinkering (tinkering/): our metals make tools, the forge's grades and hones change them,
 * weapon heads are shaped, cast and hafted at Tinkers' tables, everything metal melts, and crude tools are lashed.
 */
public final class TinkeringTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ItemStack tool(final ToolType type, final TinkerMaterial... materials) {
		return ToolStats.build(type, List.of(materials));
	}

	private static List<TinkerMaterial> ofAll(final TinkerMaterial material, final ToolType type) {
		return new ArrayList<>(Collections.nCopies(type.stats().size(), material));
	}

	private static Item item(final String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
	}

	/** What the station (its middle slot, then the rest) says these make. */
	private static ItemStack station(final GameTestHelper helper, final Block table, final ItemStack... laid) {
		final BlockPos pos = new BlockPos(3, 2, 3);
		helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR);
		helper.setBlock(pos, table);
		final TinkerStationBlockEntity station = helper.getBlockEntity(pos, TinkerStationBlockEntity.class);
		for (int i = 0; i < laid.length; i++) {
			station.setItem(i, laid[i]);
		}
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
		return station.calcResult(player);
	}

	/** Every material of ours is known, makes each head, handle and binding, and gives its trait to a pickaxe of it. */
	@GameTest
	public void ourMetalsMakeTools(final GameTestHelper helper) {
		final String[] ours = {"silver_steel", "star_metal", "bog_iron", "glimmer", "null_iron", "pale_alloy", "rust_iron", "ice_iron", "cinder_bronze",
			"void_shard", "amber_bronze", "ember_dragon_bone", "rime_dragon_bone", "venom_dragon_bone", "storm_dragon_bone", "deep_tooth", "duskiron", "tidesteel",
			"twinsilver", "stormglass", "marrowsteel", "gearbrass", "mendsteel"};
		for (final String id : ours) {
			final TinkerMaterial material = TinkerMaterial.byId(id);
			check(helper, material != null && material.variant.toString().startsWith("jaymospowers:"), "%s is a material of ours", id);
			for (final PartType part : List.of(PartType.PICK_HEAD, PartType.TOOL_HANDLE, PartType.TOOL_BINDING, PartType.CROSSGUARD)) {
				check(helper, material.makes(part), "%s makes a %s", id, part.id);
			}
			final ItemStack pickaxe = tool(ToolType.PICKAXE, material, material, material);
			check(helper, pickaxe.getMaxDamage() > 100, "a %s pickaxe has durability, not %s", id, pickaxe.getMaxDamage());
			check(helper, ToolStats.head(pickaxe) == material, "its head is %s, not %s", id, ToolStats.head(pickaxe));
		}
		check(helper, Trait.STARLIT.level(tool(ToolType.SWORD, TinkerMaterial.STAR_METAL, TinkerMaterial.WOOD, TinkerMaterial.WOOD)) > 0, "star metal is Starlit");
		for (final ToolType type : List.of(ToolType.HELMET, ToolType.CHESTPLATE, ToolType.LEGGINGS, ToolType.BOOTS)) {
			final ItemStack piece = ToolStats.build(type, ofAll(TinkerMaterial.SILVER_STEEL, type));
			check(helper, piece.getMaxDamage() > 100, "a silver steel %s has durability, not %s", type.id, piece.getMaxDamage());
		}
		helper.succeed();
	}

	/** A grade changes a tool's numbers, a worse one gives them back, and each hone wears a little off for good. */
	@GameTest
	public void gradesAndHonesChangeTools(final GameTestHelper helper) {
		final ItemStack sword = tool(ToolType.SWORD, TinkerMaterial.IRON, TinkerMaterial.WOOD, TinkerMaterial.WOOD);
		final int plain = sword.getMaxDamage();
		for (final Grade grade : Grade.values()) {
			Grades.set(sword, grade);
			check(helper, Math.abs(sword.getMaxDamage() - plain * grade.durability) <= 1.5F, "%s iron: %s of %s, not times %s", grade.id, sword.getMaxDamage(),
				plain, grade.durability);
			check(helper, ToolStats.level(sword, ToolStats.modifier("grade_" + grade.id)) == 1, "it carries its grade %s", grade.id);
		}
		Grades.set(sword, null);
		check(helper, sword.getMaxDamage() == plain, "ungraded again: %s of %s", sword.getMaxDamage(), plain);
		sword.set(com.jaymospowers.tinkering.smithing.Finishing.HONED, 5);
		Grades.bake(sword);
		check(helper, Math.abs(sword.getMaxDamage() - plain * 0.9F) <= 1.5F, "honed five times: %s of %s", sword.getMaxDamage(), plain);
		helper.succeed();
	}

	/** The pike and the box crossbow go together from their parts. */
	@GameTest
	public void pikeAndBoxCrossbowGoTogether(final GameTestHelper helper) {
		final TinkerMaterial iron = TinkerMaterial.IRON, wood = TinkerMaterial.WOOD;
		final ItemStack pike = station(helper, TinkerTables.tinkerStation.get(), ItemStack.EMPTY, PartType.SMALL_BLADE.of(iron, 1), PartType.TOUGH_HANDLE.of(wood, 1),
			PartType.TOUGH_HANDLE.of(wood, 1));
		check(helper, ToolType.of(pike) == ToolType.PIKE && pike.getMaxDamage() > 100, "a pike, not %s", pike);
		final ItemStack box = station(helper, TinkerTables.tinkersAnvil.get(), ItemStack.EMPTY, PartType.BOW_LIMB.of(iron, 1), PartType.BOW_GRIP.of(iron, 1),
			PartType.BOWSTRING.of(TinkerMaterial.STRING, 1), PartType.LARGE_PLATE.of(iron, 1));
		check(helper, ToolType.of(box) == ToolType.BOX_CROSSBOW && box.getMaxDamage() > 100, "a box crossbow, not %s", box);
		helper.succeed();
	}

	/** A weapon head and its haft make the weapon, with the head's grade; a head with too much to hold wants the anvil. */
	@GameTest
	public void headsAreHafted(final GameTestHelper helper) {
		final WeaponParts.Kind claymore = WeaponParts.KINDS.get("claymore_blade");
		final ItemStack blade = WeaponPartItem.of(claymore, WeaponParts.Metal.IRON, 1);
		Grades.set(blade, Grade.EXPERT);
		final ItemStack guard = PartType.CROSSGUARD.of(TinkerMaterial.IRON, 1), handle = PartType.TOUGH_HANDLE.of(TinkerMaterial.WOOD, 1);
		final ItemStack made = station(helper, TinkerTables.tinkerStation.get(), blade, handle, guard);
		check(helper, made.is(item("jaymospowers:iron_claymore")), "an iron claymore, not %s", made);
		check(helper, Grades.of(made) == Grade.EXPERT, "with the blade's grade, not %s", Grades.of(made));
		check(helper, station(helper, TinkerTables.tinkerStation.get(), blade, handle).isEmpty(), "nothing without its crossguard");
		helper.succeed();
	}

	/** Every weapon head we say can be shaped has a stone one at the Part Builder, and none is there that can't. */
	@GameTest
	public void headsAreShapedFromStone(final GameTestHelper helper) {
		final List<String> shaped = new ArrayList<>(WeaponParts.shaped().stream().map(WeaponParts.Kind::part).toList()), built = new ArrayList<>();
		for (final var holder : helper.getLevel().getServer().getRecipeManager().getRecipes()) {
			if (holder.value() instanceof ItemPartRecipe recipe) {
				final ItemStack out = recipe.getResultItem(helper.getLevel().registryAccess());
				if (out.getItem() instanceof WeaponPartItem part) {
					built.add(part.kind.part());
					check(helper, WeaponPartItem.metal(out) == WeaponParts.Metal.STONE, "%s is of stone", out);
					check(helper, recipe.getCost() == part.kind.stoneCost(), "%s costs %s, not %s", part.kind.part(), part.kind.stoneCost(), recipe.getCost());
				}
			}
		}
		Collections.sort(shaped);
		Collections.sort(built);
		check(helper, shaped.equals(built), "shaped %s, but the Part Builder has %s", shaped, built);
		helper.succeed();
	}

	/** Gold over a blade leaves its cast; iron in the cast makes the blade and keeps the cast. */
	@GameTest(maxTicks = 900)
	public void bladesAreCast(final GameTestHelper helper) {
		final BlockPos[] tables = {new BlockPos(2, 2, 1), new BlockPos(5, 2, 1)};
		final WeaponParts.Kind dagger = WeaponParts.KINDS.get("dagger_blade");
		final ItemStack[] on = {WeaponPartItem.of(dagger, WeaponParts.Metal.STONE, 1), WeaponParts.cast(dagger)};
		final Molten[] poured = {Molten.GOLD, Molten.IRON};
		for (final BlockPos table : tables) {
			helper.setBlock(table.above().south(), TinkerSmeltery.searedTank.get(TankType.FUEL_TANK));
			helper.setBlock(table.above(), TinkerSmeltery.searedFaucet.get().defaultBlockState().setValue(FaucetBlock.FACING, Direction.NORTH));
			helper.setBlock(table, TinkerSmeltery.searedTable.get());
		}
		helper.runAfterDelay(2, () -> {
			for (int i = 0; i < 2; i++) {
				final IFluidHandler tank = Capabilities.FluidHandler.BLOCK.getCapability(helper.getLevel(), helper.absolutePos(tables[i].above().south()), null);
				tank.fill(new FluidStack(poured[i].fluid(), 1000), IFluidHandler.FluidAction.EXECUTE);
				helper.getBlockEntity(tables[i], CastingBlockEntity.class).setItem(CastingBlockEntity.INPUT, on[i]);
				helper.getBlockEntity(tables[i].above(), FaucetBlockEntity.class).activate();
			}
			helper.succeedWhen(() -> {
				final CastingBlockEntity casting = helper.getBlockEntity(tables[0], CastingBlockEntity.class), pouring = helper.getBlockEntity(tables[1], CastingBlockEntity.class);
				final ItemStack cast = casting.getItem(CastingBlockEntity.INPUT).isEmpty() ? casting.getItem(CastingBlockEntity.OUTPUT) : casting.getItem(CastingBlockEntity.INPUT);
				check(helper, cast.is(Tinkering.WEAPON_CASTING) && WeaponParts.ofCast(cast) == dagger, "a dagger blade's cast, not %s", cast);
				final ItemStack head = pouring.getItem(CastingBlockEntity.OUTPUT);
				check(helper, head.getItem() instanceof WeaponPartItem part && part.kind == dagger && WeaponPartItem.metal(head) == WeaponParts.Metal.IRON,
					"an iron dagger blade, not %s", head);
				check(helper, pouring.getItem(CastingBlockEntity.INPUT).is(Tinkering.WEAPON_CASTING), "the cast is kept");
			});
		});
	}

	/** Metal things melt to what they were made of, ours and the game's; netherite, flintlocks and their rounds don't. */
	@GameTest
	public void metalMelts(final GameTestHelper helper) {
		melts(helper, new ItemStack(item("jaymospowers:iron_claymore")), Molten.IRON, WeaponParts.KINDS.get("claymore_blade").mb());
		melts(helper, WeaponPartItem.of(WeaponParts.KINDS.get("dagger_blade"), WeaponParts.Metal.IRON, 1), Molten.IRON, WeaponParts.KINDS.get("dagger_blade").mb());
		melts(helper, new ItemStack(item("jaymospowers:silver_steel_ingot")), Molten.of(BuiltInRegistries.FLUID.getValue(Identifier.parse("jaymospowers:molten_silver_steel"))),
			Molten.INGOT);
		check(helper, Melting.of(new ItemStack(Items.NETHERITE_INGOT)).isEmpty(), "netherite doesn't melt by our rules");
		check(helper, Melting.of(new ItemStack(Items.STICK)).isEmpty(), "a stick doesn't melt");
		for (Item kept : List.of(Items.NETHERITE_INGOT, Items.NETHERITE_BLOCK, Items.NETHERITE_SWORD, Items.NETHERITE_CHESTPLATE, item("jaymospowers:sealing_sword"))) {
			check(helper, Melting.all(new ItemStack(kept)).isEmpty(), "%s doesn't melt by Tinkers' rules either", kept);
		}
		for (Item metal : List.of(Items.IRON_INGOT, Items.COPPER_SWORD, Items.COPPER_BOOTS, Items.COPPER_HORSE_ARMOR, Items.NETHERITE_SCRAP)) {
			check(helper, !Melting.all(new ItemStack(metal)).isEmpty(), "%s melts", metal);
		}
		helper.succeed();
	}

	private static void melts(final GameTestHelper helper, final ItemStack stack, final Molten into, final int amount) {
		final List<FluidStack> liquids = Melting.of(stack);
		check(helper, into != null && liquids.size() == 1 && liquids.getFirst().getFluid() == into.fluid() && liquids.getFirst().getAmount() == amount,
			"%s melts into %s mB of %s, not %s", stack, amount, into, liquids.stream().map(f -> f.getAmount() + " " + BuiltInRegistries.FLUID.getKey(f.getFluid())).toList());
	}

	/** A crude stone tool is a Tinkers' tool tied with what its maker had, and says so. */
	@GameTest
	public void crudeToolsAreLashed(final GameTestHelper helper) {
		final Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 3));
		for (final Item item : List.of(Items.STONE_PICKAXE, Items.STONE_AXE, Items.STONE_SWORD, Items.WOODEN_SHOVEL)) {
			final ItemStack made = CrudeTools.make(item, husk);
			check(helper, ToolStats.tool(made) && !ToolStats.materials(made).isEmpty() && made.getMaxDamage() > 1, "%s becomes a Tinkers' tool, not %s", item, made);
		}
		helper.succeed();
	}

	/** A dragon's bone keeps its breath, and null iron takes a boon off. */
	@GameTest
	@SuppressWarnings("removal")
	public void traitsBite(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final TinkerMaterial wood = TinkerMaterial.WOOD;
		final Mob cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 2, 3));
		strike(helper, player, cow, tool(ToolType.SWORD, TinkerMaterial.EMBER_DRAGON_BONE, wood, wood));
		check(helper, cow.isOnFire(), "ember marrow sets it alight");
		final Mob second = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 2, 3));
		second.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.STRENGTH, 2000));
		strike(helper, player, second, tool(ToolType.SWORD, TinkerMaterial.byId("null_iron"), wood, wood));
		check(helper, !second.hasEffect(MobEffects.STRENGTH), "nulling takes its strength");
		final Mob third = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 2, 3));
		strike(helper, player, third, tool(ToolType.SWORD, TinkerMaterial.byId("venom_dragon_bone"), wood, wood));
		check(helper, third.hasEffect(MobEffects.POISON), "venom marrow poisons it");
		helper.succeed();
	}

	/** Tinkers' rod casts as the other rods do: use draws it back, and letting go after a full charge throws far. */
	@GameTest(maxTicks = 100)
	@SuppressWarnings("removal")
	public void rodCastsOnRelease(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final TinkerMaterial flint = TinkerMaterial.byId("flint");
		final ItemStack rod = tool(ToolType.FISHING_ROD, TinkerMaterial.WOOD, TinkerMaterial.byId("string"), flint);
		check(helper, com.jaymospowers.fishing.Tackle.rodOf(rod) == com.jaymospowers.fishing.Tackle.Rod.VANILLA, "a wooden limb fishes as a plain rod");
		check(helper, com.jaymospowers.fishing.Tackle.rodOf(tool(ToolType.FISHING_ROD, TinkerMaterial.IRON, TinkerMaterial.STRING, flint))
			== com.jaymospowers.fishing.Tackle.Rod.SEA, "an iron limb makes a sea rod");
		for (final TinkerMaterial limb : com.jaymospowers.fishing.LavaFishing.HEAT_PROOF_LIMBS) {
			for (final TinkerMaterial hook : com.jaymospowers.fishing.LavaFishing.HEAT_PROOF_HOOKS) {
				final ItemStack made = tool(ToolType.FISHING_ROD, limb, TinkerMaterial.STRING, hook);
				check(helper, com.jaymospowers.fishing.LavaFishing.heatProof(made), "a rod of %s and %s fishes lava, not %s", limb, hook, ToolStats.materials(made));
			}
		}
		double[] thrown = new double[2];
		for (int i = 0; i < 2; i++) {
			player.setItemInHand(InteractionHand.MAIN_HAND, rod.copy());
			final ItemStack held = player.getMainHandItem();
			held.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
			check(helper, player.isUsingItem() && player.fishing == null, "using it draws it back, with no hook out yet");
			held.releaseUsing(helper.getLevel(), player, player.getUseItemRemainingTicks() - i * com.jaymospowers.fishing.FishCast.CHARGE_TICKS);
			player.stopUsingItem();
			check(helper, player.fishing instanceof slimeknights.tconstruct.tools.entity.CombatFishingHook, "letting go throws Tinkers' hook");
			thrown[i] = player.fishing.getDeltaMovement().length();
			held.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
			check(helper, player.fishing == null && !player.isUsingItem(), "using it again brings the hook in");
		}
		check(helper, thrown[1] > thrown[0] * 1.8, "a full charge throws farther than a tap (%s, %s)", thrown[1], thrown[0]);
		helper.succeed();
	}

	private static void strike(final GameTestHelper helper, final ServerPlayer player, final Mob mob, final ItemStack with) {
		player.setItemInHand(InteractionHand.MAIN_HAND, with);
		mob.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1.0F);
	}
}
