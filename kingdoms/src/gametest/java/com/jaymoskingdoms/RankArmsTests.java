package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.fight.tactics.Blows;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The guards' new weapons and shields ({@link RankArms}), with the pack's Epic Knights loaded. */
public final class RankArmsTests {
	private static final int[] RANKS = {GuardKit.MIL, GuardKit.SOL, GuardKit.KN, GuardKit.VET, GuardKit.LEAD};

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static String path(final ItemStack stack) {
		return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static GuardKit.Ctx ctx(final ServerLevel level, final Faction f, final int who, final Climate land, final int kind, final String people, final long mob) {
		return new GuardKit.Ctx(level, f, who, land, kind, false, false, GreatWars.Creed.CROWN, false, 0xB02E26, 5L << 13, 0, null, "", 0, false, mob, false, people, false);
	}

	private static Faction faction(final GameTestHelper helper, final int id, final FactionType type) {
		return Faction.create(id, type, "Arms", DyeColor.RED, helper.absolutePos(new BlockPos(2, 1, 2)), List.of());
	}

	/** Every arm comes in iron and steel, is a blade the kit can hand out, and Powers knows a pole arm for one. */
	@GameTest
	public void everyArmIsThere(final GameTestHelper helper) throws ReflectiveOperationException {
		final var kinds = Class.forName("com.jaymospowers.gear.WeaponKind").getMethod("of", ItemStack.class);
		final List<RankArms.Arm> arms = new ArrayList<>(List.of(RankArms.STYLET, RankArms.WARHAMMER, RankArms.GREAT_AXE, RankArms.SCIMITAR, RankArms.DAO, RankArms.JIAN, RankArms.DADAO));
		Stream.of(RankArms.MILITIA, RankArms.SOLDIERS, RankArms.KNIGHTS, RankArms.VETERANS, RankArms.CAPTAINS).forEach(arms::addAll);
		final Map<String, String> want = Map.of("guisarme", "POLEARM", "ranseur", "POLEARM", "concavehalberd", "POLEARM", "lochaberaxe", "POLEARM", "lucernhammer", "POLEHAMMER",
			"flamebladedsword", "GREATSWORD", "zweihander", "GREATSWORD", "scimitar", "SWORD", "heavywarhammer", "HAMMER");
		for (final RankArms.Arm arm : arms) {
			for (final String metal : List.of("iron", "steel")) {
				final ItemStack stack = arm.in(metal);
				check(helper, !stack.isEmpty(), "no %s %s", metal, arm.name());
				check(helper, stack.has(DataComponents.WEAPON), "%s is no weapon", stack);
				final Object kind = kinds.invoke(null, stack);
				check(helper, kind != null, "Powers doesn't know what a %s is", arm.name());
				check(helper, !want.containsKey(arm.name()) || want.get(arm.name()).equals(kind.toString()), "a %s is a %s", arm.name(), kind);
			}
		}
		check(helper, Blows.twoHanded(RankArms.GREAT_AXE.in("iron")) && !Blows.twoHanded(RankArms.SCIMITAR.in("iron")), "which take two hands");
		for (final String shield : List.of("iron_buckler", "wood_roundshield", "iron_kiteshield", "iron_heatershield", "wood_pavese")) {
			check(helper, KnightsCompat.stack(shield).has(DataComponents.BLOCKS_ATTACKS), "%s is no shield", shield);
		}
		check(helper, KnightsCompat.stack("longbow").getItem() instanceof BowItem && EasternArms.stack("saracen_bow").getItem() instanceof BowItem, "the bows are bows");
		helper.succeed();
	}

	/** Each rank and land has its own arms, beside the ones it had, and each people its own. */
	@GameTest
	public void whoCarriesWhat(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = faction(helper, 90_300, FactionType.KINGDOM);
		final Villager man = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
		for (final int who : RANKS) {
			final Set<String> seen = new HashSet<>();
			int old = 0;
			for (int n = 0; n < 200; n++) {
				final GuardKit.Ctx c = ctx(level, f, who, Climate.PLAINS, GuardKit.KINGDOM, "", n * 7919L);
				final RankArms.Arm arm = RankArms.of(c);
				if (arm == null) {
					old++;
				} else {
					seen.add(arm.name());
					// (a levyman with a scythe keeps it)
					check(helper, GuardKit.levyScythe(c) || GuardKit.weapons(c, man, new ItemStack(Items.IRON_SWORD), Arsenal.Lean.MAIL).stream().anyMatch(o -> path(o.stack()).equals("iron_" + arm.name())),
						"the kit doesn't offer a %s", arm.name());
				}
			}
			final List<RankArms.Arm> from = who == GuardKit.MIL ? RankArms.MILITIA : who == GuardKit.SOL ? RankArms.SOLDIERS : who == GuardKit.KN ? RankArms.KNIGHTS
				: who == GuardKit.VET ? RankArms.VETERANS : RankArms.CAPTAINS;
			check(helper, seen.size() == from.size(), "rank %s carries only %s", who, seen);
			check(helper, old > 60 && old < 140, "%s of 200 of rank %s keep their old arms", old, who);
		}
		final Map<Climate, String> lands = Map.of(Climate.DESERT, "scimitar", Climate.BADLANDS, "scimitar", Climate.SAVANNA, "dao", Climate.JUNGLE, "jian");
		lands.forEach((land, want) -> {
			int n = 0;
			for (int mob = 0; mob < 100; mob++) {
				final RankArms.Arm arm = RankArms.of(ctx(level, f, GuardKit.SOL, land, GuardKit.KINGDOM, "", mob * 7919L));
				n += arm != null && arm.name().equals(want) ? 1 : 0;
			}
			check(helper, n > 25 && n < 75, "%s of 100 soldiers in %s carry a %s", n, land, want);
		});
		check(helper, RankArms.of(ctx(level, f, GuardKit.SOL, Climate.PLAINS, GuardKit.HAVEN, "stoneborn", 3L)) == RankArms.WARHAMMER
			&& RankArms.of(ctx(level, f, GuardKit.MIL, Climate.PLAINS, GuardKit.HAVEN, "warriorborn", 3L)) == RankArms.GREAT_AXE, "the peoples' own arms");
		for (final int who : RANKS) {
			check(helper, path(GuardKit.weapons(ctx(level, f, who, Climate.PLAINS, GuardKit.HAVEN, "stoneborn", 3L), man, new ItemStack(Items.IRON_SWORD), Arsenal.Lean.MAIL)
				.getFirst().stack()).equals("iron_heavywarhammer"), "a stoneborn's kit begins with a war hammer, rank %s", who);
		}
		man.discard();
		helper.succeed();
	}

	/** Shields in the realm's arms; the dry lands' bow; a pavese on a crossbowman's back, once. */
	@GameTest
	public void shieldsAndBows(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Set<String> kingdom = new HashSet<>();
		final Faction f = Faction.create(Factions.nextId(server), FactionType.KINGDOM, "Paveses", DyeColor.RED, helper.absolutePos(new BlockPos(2, 1, 2)), List.of());
		Factions.put(server, f);
		for (int mob = 0; mob < 1000; mob += 50) {
			final ItemStack shield = RankArms.shield(ctx(level, f, GuardKit.SOL, Climate.PLAINS, GuardKit.KINGDOM, "", mob), new ItemStack(Items.IRON_SWORD));
			check(helper, shield.has(DataComponents.BASE_COLOR), "%s without the realm's arms", shield);
			kingdom.add(path(shield));
		}
		check(helper, kingdom.equals(Set.of("iron_buckler", "iron_heatershield")), "a kingdom's swordsmen carry %s", kingdom);
		check(helper, path(RankArms.shield(ctx(level, f, GuardKit.SOL, Climate.PLAINS, GuardKit.FIEF, "", 3L), new ItemStack(Items.IRON_SPEAR))).equals("iron_kiteshield"), "a fiefdom's kite");
		final Villager man = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
		man.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		RankArms.take(level, man, f);
		check(helper, path(man.getItemBySlot(EquipmentSlot.BODY)).equals("wood_pavese") && man.getMainHandItem().is(Items.CROSSBOW), "a crossbowman's back: %s", man.getItemBySlot(EquipmentSlot.BODY));
		// (under fire it comes to his hand; no second one is slung behind it)
		man.setItemSlot(EquipmentSlot.OFFHAND, man.getItemBySlot(EquipmentSlot.BODY));
		man.setItemSlot(EquipmentSlot.BODY, ItemStack.EMPTY);
		RankArms.take(level, man, f);
		check(helper, man.getItemBySlot(EquipmentSlot.BODY).isEmpty(), "a second pavese on his back");
		final Climate land = Climate.at(level, f.seat());
		// (now and then the realm founded for the test is a Sylvan one, who draw the long bow whatever the land)
		final boolean sylvan = Havens.of(server, f).equals("sylvan");
		final boolean dry = land == Climate.DESERT || land == Climate.BADLANDS || land == Climate.SAVANNA;
		check(helper, path(RankArms.bow(level, f, new ItemStack(Items.BOW))).equals(sylvan ? path(KnightsCompat.stack("longbow")) : dry ? "saracen_bow" : "bow"), "the bow of %s", land);
		check(helper, RankArms.bow(level, f, new ItemStack(Items.CROSSBOW)).is(Items.CROSSBOW), "a crossbow stays one");
		Leftovers.clear(helper);
		helper.succeed();
	}
}
