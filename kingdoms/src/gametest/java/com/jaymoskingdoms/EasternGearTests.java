package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.WeaponNeeds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** theblackchimera's eastern gear: its recipes load, Powers' anvil forges it, Powers knows its arms, and the right lands wear it. */
public final class EasternGearTests {
	private static final String[] METALS = {"iron", "golden", "steel"};
	/** What Powers' WeaponKind makes of each arm by its name. */
	private static final Map<String, String> KINDS = new TreeMap<>(Map.ofEntries(Map.entry("katana", "SWORD"), Map.entry("tachi", "SWORD"),
		Map.entry("odachi", "GREATSWORD"), Map.entry("wakizashi", "SWORD"), Map.entry("ninjato", "SWORD"), Map.entry("naginata", "POLEARM"),
		Map.entry("yari", "SPEAR"), Map.entry("jian", "SWORD"), Map.entry("dao", "SWORD"), Map.entry("dadao", "SWORD"), Map.entry("sai", "SWORD"),
		Map.entry("scimitar", "SWORD"), Map.entry("arming_sword", "SWORD"), Map.entry("bardiche", "POLEARM"), Map.entry("scythe", "POLEARM")));

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ItemStack stack(final GameTestHelper helper, final String name) {
		final Item item = BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id(name)).orElse(null);
		check(helper, item != null, "no item %s", name);
		return new ItemStack(item);
	}

	/** Powers' fight core has a yari thrust as a spear and an odachi swung as a great sword, both in two hands and as long as they are drawn. */
	@GameTest
	public void longArmsFightAsWhatTheyAre(final GameTestHelper helper) throws ReflectiveOperationException {
		final Class<?> style = Class.forName("com.jaymospowers.fight.Style"), core = Class.forName("com.jaymospowers.fight.ArmedHumanoids");
		for (final String metal : new String[] {"wooden", "stone", "iron", "golden", "steel", "diamond", "netherite"}) {
			for (final Map.Entry<String, String> arm : Map.of("yari", "SPEAR", "odachi", "GREATSWORD").entrySet()) {
				final ItemStack held = stack(helper, metal + "_" + arm.getKey());
				final Object of = style.getMethod("of", ItemStack.class).invoke(null, held);
				check(helper, of != null && arm.getValue().equals(of.toString()), "%s fights as a %s", held, of);
				check(helper, (boolean)core.getMethod("weaponTwoHanded", ItemStack.class).invoke(null, held), "%s takes two hands", held);
				final float length = (float)style.getMethod("drawnLength", ItemStack.class).invoke(of, held);
				check(helper, Math.abs(length - (arm.getKey().equals("yari") ? 1.55F : 1.8F)) < 0.01F, "%s is %s long", held, length);
			}
		}
		check(helper, WeaponNeeds.kind(stack(helper, "steel_odachi")) == WeaponNeeds.Kind.KATANA, "an odachi asks what a katana does");
		check(helper, WeaponNeeds.kind(stack(helper, "steel_yari")) == WeaponNeeds.Kind.SPEAR, "a yari asks what a spear does");
		helper.succeed();
	}

	/** How far past the hand each arm is drawn (blocks), as tools/weapon_lengths.py measured it. */
	private static final Map<String, Float> LENGTHS = Map.ofEntries(Map.entry("katana", 1.43F), Map.entry("tachi", 1.82F), Map.entry("odachi", 1.8F),
		Map.entry("wakizashi", 1.02F), Map.entry("ninjato", 1.52F), Map.entry("naginata", 1.85F), Map.entry("yari", 1.55F), Map.entry("jian", 1.56F),
		Map.entry("dao", 1.47F), Map.entry("dadao", 1.66F), Map.entry("sai", 0.79F), Map.entry("scimitar", 1.73F), Map.entry("arming_sword", 1.31F),
		Map.entry("bardiche", 1.21F), Map.entry("scythe", 1.37F));

	/** Every arm of the set, in every metal, cuts as far as it is drawn in a player's hand. */
	@GameTest
	public void everyArmReachesAsFarAsItLooks(final GameTestHelper helper) throws ReflectiveOperationException {
		final Class<?> style = Class.forName("com.jaymospowers.fight.Style");
		check(helper, LENGTHS.keySet().equals(KINDS.keySet()), "a length for each arm");
		for (final String metal : new String[] {"wooden", "stone", "iron", "golden", "steel", "diamond", "netherite"}) {
			for (final Map.Entry<String, Float> arm : LENGTHS.entrySet()) {
				final ItemStack held = stack(helper, metal + "_" + arm.getKey());
				final Object of = style.getMethod("of", ItemStack.class).invoke(null, held);
				check(helper, of != null, "the core knows %s", held);
				final float length = (float)style.getMethod("drawnLength", ItemStack.class).invoke(of, held);
				check(helper, Math.abs(length - arm.getValue()) < 0.01F, "%s is %s long, not %s", held, length, arm.getValue());
			}
		}
		helper.succeed();
	}

	/** Every recipe file of the set is a recipe in the game (a bad one is only logged, and left out). */
	@GameTest
	public void recipesLoad(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Set<Identifier> loaded = new HashSet<>();
		server.getRecipeManager().getRecipes().forEach(r -> loaded.add(r.id().identifier()));
		int files = 0;
		for (final Identifier file : server.getResourceManager().listResources("recipe/epic_knights", id -> id.getPath().endsWith(".json")).keySet()) {
			final String path = file.getPath();
			final Identifier id = file.withPath(path.substring("recipe/".length(), path.length() - ".json".length()));
			check(helper, loaded.contains(id), "the recipe %s didn't load", id);
			files++;
		}
		check(helper, files > 50, "only %s recipe files", files);
		helper.succeed();
	}

	/** Powers' smithing anvil forges every metal arm, and the armour in the metal its equipment asset names. */
	@GameTest
	public void anvilForgesThem(final GameTestHelper helper) throws ReflectiveOperationException {
		final Class<?> forging = Class.forName("com.jaymospowers.tinkering.smithing.HeraldryForging");
		final Map<String, String> forged = new HashMap<>();
		for (final Object option : (List<?>) forging.getMethod("options").invoke(null)) {
			final ItemStack result = (ItemStack) option.getClass().getMethod("result").invoke(option);
			forged.put(BuiltInRegistries.ITEM.getKey(result.getItem()).toString(), (String) option.getClass().getMethod("id").invoke(option));
		}
		final List<String> missing = new ArrayList<>();
		for (final String metal : METALS) {
			for (final String arm : KINDS.keySet()) {
				if (!("knights_arm/" + arm).equals(shape(forged.get("jaymoskingdoms:" + metal + "_" + arm)))) {
					missing.add(metal + "_" + arm);
				}
			}
		}
		for (final String name : new String[] {"iron_katana_blade", "iron_bo_staff"}) {
			if (!forged.containsKey("jaymoskingdoms:" + name)) {
				missing.add(name);
			}
		}
		for (final Item item : BuiltInRegistries.ITEM) {
			final var worn = item.components().get(DataComponents.EQUIPPABLE);
			final String asset = worn == null || worn.assetId().isEmpty() ? "" : worn.assetId().get().identifier().toString();
			final String name = BuiltInRegistries.ITEM.getKey(item).toString();
			if (asset.matches("jaymoskingdoms:(blossom_steel|knights_steel|knights_iron)") && !forged.containsKey(name)) {
				missing.add(name);
			}
		}
		check(helper, missing.isEmpty(), "the anvil doesn't forge %s", missing);
		check(helper, !forged.containsKey("jaymoskingdoms:diamond_katana"), "the anvil forges a diamond katana");
		helper.succeed();
	}

	private static String shape(final String id) {
		return id == null ? null : id.substring(0, id.lastIndexOf('/'));
	}

	/** Which kind of weapon Powers takes each arm for. */
	@GameTest
	public void powersKnowsTheArms(final GameTestHelper helper) throws ReflectiveOperationException {
		final var of = Class.forName("com.jaymospowers.gear.WeaponKind").getMethod("of", ItemStack.class);
		final List<String> wrong = new ArrayList<>();
		for (final Map.Entry<String, String> arm : KINDS.entrySet()) {
			for (final String tier : new String[] {"wooden", "stone", "iron", "golden", "steel", "diamond", "netherite"}) {
				final Object kind = of.invoke(null, stack(helper, tier + "_" + arm.getKey()));
				if (!arm.getValue().equals(String.valueOf(kind))) {
					wrong.add(tier + "_" + arm.getKey() + " is " + kind);
				}
			}
		}
		for (final String staff : new String[] {"bo_staff", "iron_bo_staff"}) {
			final Object kind = of.invoke(null, stack(helper, staff));
			if (!"STAFF".equals(String.valueOf(kind))) {
				wrong.add(staff + " is " + kind);
			}
		}
		check(helper, wrong.isEmpty(), "%s", wrong);
		helper.succeed();
	}

	/** Every piece a land's guards can be handed is there, whatever the man and the realm's colour. */
	@GameTest
	public void landsWearThem(final GameTestHelper helper) {
		for (final Climate land : new Climate[] {Climate.CHERRY, Climate.SAVANNA, Climate.DESERT, Climate.BADLANDS}) {
			for (int rank = 0; rank < 4; rank++) {
				for (final DyeColor color : DyeColor.values()) {
					for (long man = 0; man < 12; man++) {
						final ItemStack chest = EasternWear.piece(land, 1, rank == 0, rank >= 2, rank == 3, color.getTextureDiffuseColor() & 0xFFFFFF, man);
						final ItemStack helm = EasternWear.piece(land, 0, rank == 0, rank >= 2, rank == 3, color.getTextureDiffuseColor() & 0xFFFFFF, man);
						final ItemStack legs = EasternWear.piece(land, 2, rank == 0, rank >= 2, rank == 3, color.getTextureDiffuseColor() & 0xFFFFFF, man);
						final boolean cherry = land == Climate.CHERRY;
						check(helper, !chest.isEmpty() || rank == 0 && !cherry && land != Climate.SAVANNA, "no coat for rank %s of %s", rank, land);
						check(helper, !helm.isEmpty() || rank == 0 && !cherry, "no helm for rank %s of %s", rank, land);
						check(helper, !legs.isEmpty() || !cherry && (rank == 0 || land != Climate.SAVANNA), "no leggings for rank %s of %s", rank, land);
					}
				}
			}
		}
		check(helper, EasternWear.piece(Climate.PLAINS, 1, false, true, false, 0, 1).isEmpty(), "the plains wear eastern armour");
		check(helper, "red".equals(EasternWear.lacquer(0xB02E26)) && "white".equals(EasternWear.lacquer(0xF0F0F0)), "the lacquers are mixed up");
		int wearing = 0;
		for (int man = 0; man < 1000; man++) {
			wearing += EasternWear.wears(man) ? 1 : 0;
		}
		check(helper, wearing > 400 && wearing < 600, "%s of 1000 men wear them, not half", wearing);
		helper.succeed();
	}
}
