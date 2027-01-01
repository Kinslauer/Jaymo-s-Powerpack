package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.player.gear.Crude;
import com.jaymoskingdoms.player.gear.GearDemands;
import com.jaymoskingdoms.Harness;
import com.jaymoskingdoms.player.gear.Relics;
import com.jaymoskingdoms.SteelRealms;
import com.jaymoskingdoms.forms.Schools;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-16): "All npcs should fight with the entire catalogue of weaponry, related by job for example armored guards
 * will use maces and flails more often, but never a relic weapon or whip." His picks (db picks/andy, rows w1-w12, j1-j14):
 * <ul>
 * <li>Every armed person (guards, a realm's folk, camps, orcs, goblins, pirates, illagers, assassins, adventurers, risers) is armed
 * from here; monsters keep their own gear (w1). Melee and thrown weapons both (w2, {@link #thrown}).</li>
 * <li>Never what the game marks a relic (Powers' Arsenal relics, Kingdoms' quest relics) and never a whip (w3, w4); named finds and
 * boss spoils may go to leaders and masters ({@link #namedFind}), who tell how they came by it (SmallTalk "blade_tale").</li>
 * <li>No gold or diamond, nothing Tinkering-built; netherite only for the Nether's peoples (w5): it is never asked for here but by them.</li>
 * <li>About 7 in 10 carry one of their job's favourites ({@link Job}), the rest anything in the catalogue ({@link #OFF_JOB}), which
 * they may talk about (w7, SmallTalk "odd_arm").</li>
 * <li>Armour leans the pick (w8): plate to the blunt (flanged mace, flail, warhammer, bec de corbin, mace), mail to sword, spear, axe
 * and halberd, leather to spear, dagger, hatchet and machete.</li>
 * <li>Pairs (w9): raiders with twin raiding axes, pirates with a saber and a knife, assassins with two daggers ({@link #PAIR_TAG}).</li>
 * <li>Sidearms from the short weapons (w10, {@link #sidearm}).</li>
 * </ul>
 * The pick is fixed by who they are (their id), so the daily look-over or a redress gives the same weapon unless their metal changed.
 */
public final class Arsenal {
	/** Of every hundred, this many carry one of their job's favourites; the rest anything (w7). */
	static final int ON_JOB_PERCENT = 70;
	/** A favourite that suits their armour counts this many times over (w8). */
	static final int LEAN_WEIGHT = 3;
	/** (j14) A school land's guard: their school's family counts this many times over their rank's. */
	static final int SCHOOL_WEIGHT = 2;
	/** Of every hundred raiders with a raiding axe, and pirates with a saber and a free hand, this many carry a pair (w9). */
	static final int PAIR_PERCENT = 40;
	/** Of every hundred leaders or masters, this many carry a named find (w3). */
	static final int NAMED_FIND_PERCENT = 20;
	/** Carried by one armed off their job's favourites (w7): they may say so. */
	public static final String OFF_JOB = "jaymoskingdoms.off_job";
	/** Given a pair of blades here (w9): {@link DualBlades} fights them hand after hand. */
	public static final String PAIR_TAG = "jaymoskingdoms.pair";

	/** What a weapon is made of, worst to best. */
	public enum Metal {
		WOOD, FLINT, STONE, COPPER, BRONZE, IRON, STEEL, NETHERITE
	}

	/** What armour a fighter wears, as it leans their weapon (w8). */
	public enum Lean {
		NONE, LEATHER, MAIL, PLATE
	}

	private static final int L_LEATHER = 1, L_MAIL = 2, L_PLATE = 4;

	/** The catalogue: each weapon family and the metals it comes in (by item id; one not in this game is passed over). */
	public enum Arm {
		SWORD(L_MAIL, vanilla("sword", Metal.WOOD, Metal.STONE, Metal.COPPER, Metal.IRON, Metal.NETHERITE)),
		AXE(L_MAIL, vanilla("axe", Metal.WOOD, Metal.STONE, Metal.COPPER, Metal.IRON, Metal.NETHERITE)),
		SPEAR(L_MAIL | L_LEATHER, vanilla("spear", Metal.WOOD, Metal.STONE, Metal.COPPER, Metal.IRON, Metal.NETHERITE)),
		MACE(L_PLATE, one(Metal.IRON, "minecraft:mace")),
		TRIDENT(0, one(Metal.IRON, "minecraft:trident")),
		LONGSWORD(L_MAIL, armory("longsword", true)),
		CLAYMORE(0, armory("claymore", true)),
		BROADSWORD(L_MAIL, armory("broadsword", false)),
		SABER(0, armory("saber", false)),
		MACHETE(L_LEATHER, armory("machete", false)),
		NINJATO(0, armory("ninjato", false)),
		CLEAVER(0, armory("cleaver", false)),
		RAPIER(0, armory("rapier", false)),
		DAGGER(L_LEATHER, armory("dagger", false)),
		HATCHET(L_LEATHER, armory("hatchet", false)),
		SKEWER(0, armory("skewer", false)),
		GLAIVE(0, armory("glaive", false)),
		WAR_SCYTHE(0, armory("war_scythe", false)),
		WAR_AXE(L_MAIL, armory("war_axe", false)),
		FLANGED_MACE(L_PLATE, armory("flanged_mace", false)),
		CUDGEL(0, ids(Metal.WOOD, "jaymospowers:wooden_cudgel", Metal.STONE, "jaymospowers:stone_cudgel")),
		QUARTERSTAFF(0, ids(Metal.WOOD, "jaymospowers:wooden_quarterstaff", Metal.IRON, "jaymospowers:iron_quarterstaff")),
		TWINBLADE(0, one(Metal.IRON, "jaymospowers:twinblade")),
		FORGE_HAMMER(0, ids(Metal.COPPER, "jaymospowers:copper_forge_hammer", Metal.IRON, "jaymospowers:iron_forge_hammer",
			Metal.STEEL, "jaymospowers:steel_forge_hammer", Metal.NETHERITE, "jaymospowers:netherite_forge_hammer")),
		BEC_DE_CORBIN(L_PLATE, one(Metal.IRON, "jaymospowers:bec_de_corbin")),
		BEARDED_AXE(L_MAIL, one(Metal.IRON, "jaymospowers:bearded_axe")),
		LEGION_SWORD(0, ids(Metal.BRONZE, "jaymospowers:bronze_legion_sword", Metal.IRON, "jaymospowers:legion_sword")),
		LEAF_SPEAR(L_LEATHER, ids(Metal.BRONZE, "jaymospowers:bronze_leaf_spear", Metal.IRON, "jaymospowers:leaf_spear")),
		BROAD_SABRE(0, one(Metal.IRON, "jaymospowers:broad_sabre")),
		SICKLE(0, ids(Metal.FLINT, "rogues:flint_sickle", Metal.IRON, "rogues:iron_sickle")),
		PITCHFORK(0, one(Metal.IRON, "jaymospowers:pitchfork")),
		HARPOON(0, one(Metal.IRON, "jaymospowers:harpoon")),
		HUNTSMANS_SPEAR(L_LEATHER, one(Metal.IRON, "jaymospowers:huntsmans_spear")),
		/** A miner's pick, swung as a war pick (the pack has no war pick of its own outside Tinkering). */
		WAR_PICK(0, vanilla("pickaxe", Metal.WOOD, Metal.STONE, Metal.COPPER, Metal.IRON, Metal.NETHERITE)),
		KNIFE(L_LEATHER, ids(Metal.FLINT, "jaymoskitchen:flint_knife", Metal.COPPER, "jaymoskitchen:copper_knife",
			Metal.IRON, "jaymoskitchen:iron_knife", Metal.NETHERITE, "jaymoskitchen:netherite_knife", Metal.STONE, "weaponmod:knife.stone",
			Metal.WOOD, "weaponmod:knife.wood")),
		KNUCKLES(0, ids(Metal.WOOD, "jaymoskingdoms:wooden_knuckles", Metal.STONE, "jaymoskingdoms:stone_knuckles",
			Metal.IRON, "jaymoskingdoms:iron_knuckles", Metal.STEEL, "jaymoskingdoms:steel_knuckles")),
		RAIDING_AXE(0, ids(Metal.FLINT, "jaymoskingdoms:flint_raiding_axe", Metal.STONE, "jaymoskingdoms:stone_raiding_axe",
			Metal.IRON, "jaymoskingdoms:iron_raiding_axe", Metal.STEEL, "jaymoskingdoms:steel_raiding_axe")),
		HALBERD(L_MAIL, balkon("halberd")),
		WARHAMMER(L_PLATE, balkon("warhammer")),
		BATTLEAXE(0, balkon("battleaxe")),
		KATANA(0, balkon("katana")),
		FLAIL(L_PLATE, balkon("flail")),
		/** Knight Armor and Weapons' (where it's in): forged, never found. */
		SPIKED_MACE(L_PLATE, one(Metal.IRON, "knightarmorweapons:knight_spiked_mace")),
		WAR_SICKLE(0, one(Metal.IRON, "knightarmorweapons:knight_war_sickle"));

		/**
		 * Item id → the family it belongs to (built once, from the catalogue). It lives here, not in Arsenal: each weapon's ids are
		 * built by Arsenal's helpers, so whichever of the two classes loads first starts the other, and a table of Arsenal's that
		 * walked {@link #values()} met an unfinished Arm when Job (a guard being dressed) loaded it first: the 2026-12-16 crash.
		 */
		private static final Map<String, Arm> FAMILY_OF = new HashMap<>();

		static {
			for (Arm arm : values()) {
				for (String id : arm.ids.values()) {
					FAMILY_OF.put(id, arm);
				}
			}
		}

		final int leans;
		final Map<Metal, String> ids;

		Arm(int leans, Map<Metal, String> ids) {
			this.leans = leans;
			this.ids = ids;
		}

		boolean suits(Lean lean) {
			return switch (lean) {
				case PLATE -> (this.leans & L_PLATE) != 0;
				case MAIL -> (this.leans & L_MAIL) != 0;
				case LEATHER -> (this.leans & L_LEATHER) != 0;
				case NONE -> false;
			};
		}
	}

	/** Who carries what (Andy's lists j1-j14, as listed); empty favourites: anything. */
	public enum Job {
		MILITIA(Arm.SPEAR, Arm.WAR_SCYTHE, Arm.PITCHFORK, Arm.HATCHET, Arm.CUDGEL),
		SOLDIER(Arm.SWORD, Arm.SPEAR, Arm.AXE, Arm.BROADSWORD),
		KNIGHT(Arm.FLANGED_MACE, Arm.FLAIL, Arm.WARHAMMER, Arm.BEC_DE_CORBIN, Arm.LONGSWORD, Arm.SPIKED_MACE),
		VETERAN(Arm.LONGSWORD, Arm.CLAYMORE, Arm.HALBERD, Arm.WAR_AXE, Arm.FLAIL, Arm.GLAIVE),
		/** An archer's, gunner's or ranger's blade up close (j2). */
		SHOOTER(Arm.DAGGER, Arm.KNIFE, Arm.HATCHET, Arm.MACHETE, Arm.SABER),
		HUNTER(Arm.HUNTSMANS_SPEAR, Arm.HATCHET, Arm.MACHETE, Arm.KNIFE, Arm.SICKLE),
		BUTCHER(Arm.CLEAVER, Arm.KNIFE),
		SMITH(Arm.FORGE_HAMMER, Arm.WARHAMMER),
		FARMER(Arm.PITCHFORK, Arm.WAR_SCYTHE, Arm.SICKLE),
		WOODSMAN(Arm.HATCHET, Arm.AXE, Arm.WAR_AXE),
		MINER(Arm.WAR_PICK, Arm.FORGE_HAMMER),
		FISHER(Arm.HARPOON, Arm.TRIDENT),
		TOWNSFOLK(Arm.CUDGEL, Arm.KNIFE),
		CLERIC(Arm.FLANGED_MACE, Arm.MACE, Arm.QUARTERSTAFF),
		/** Monks, priors and recluses: and bare fists ({@link #FISTS_PERCENT} of them box). */
		MONK(Arm.QUARTERSTAFF, Arm.TWINBLADE, Arm.KNUCKLES),
		RULER(Arm.RAPIER, Arm.LONGSWORD, Arm.SABER, Arm.BROADSWORD),
		PIRATE(Arm.SABER, Arm.MACHETE, Arm.CLEAVER, Arm.KNIFE, Arm.HATCHET),
		BARBARIAN(Arm.WAR_AXE, Arm.RAIDING_AXE, Arm.CLEAVER, Arm.CLAYMORE, Arm.BATTLEAXE, Arm.CUDGEL, Arm.BEARDED_AXE),
		ORC(Arm.CLEAVER, Arm.WAR_AXE, Arm.FLANGED_MACE, Arm.WARHAMMER),
		GOBLIN(Arm.KNIFE, Arm.HATCHET, Arm.CUDGEL, Arm.SICKLE, Arm.SKEWER),
		VINDICATOR(Arm.AXE, Arm.SWORD, Arm.GLAIVE, Arm.HALBERD, Arm.WAR_SCYTHE),
		ASSASSIN(Arm.DAGGER, Arm.KNIFE, Arm.NINJATO, Arm.RAPIER, Arm.SICKLE),
		BRUTE(Arm.WARHAMMER, Arm.CLAYMORE, Arm.RAIDING_AXE),
		WARRIOR(Arm.SWORD, Arm.BROADSWORD, Arm.HALBERD),
		THIEF(Arm.DAGGER),
		RANGER(Arm.HATCHET, Arm.MACHETE),
		ADVENTURER(),
		BRONZE(Arm.LEAF_SPEAR, Arm.LEGION_SWORD, Arm.CLAYMORE, Arm.LONGSWORD);

		final List<Arm> favourites;

		Job(Arm... favourites) {
			this.favourites = List.of(favourites);
		}
	}

	/** Of every hundred monks, this many fight with bare fists (j5): their boxing is their weapon. */
	static final int FISTS_PERCENT = 25;

	/** The metals walked down from the one asked for, best first. */
	private static final Metal[] DOWN = {Metal.NETHERITE, Metal.STEEL, Metal.IRON, Metal.BRONZE, Metal.COPPER, Metal.STONE, Metal.FLINT, Metal.WOOD};

	/** (w3) The named finds and boss spoils a leader or master may carry, each with its tale. */
	static final List<String> NAMED_FINDS = List.of("jaymoskingdoms:ravenmaw", "jaymoskingdoms:hearthsplitter", "jaymoskingdoms:icewake",
		"jaymoskingdoms:devil_splitter", "jaymoskingdoms:thirst_for_blood", "jaymospowers:warchief_cleaver", "jaymospowers:ogre_kings_maul");

	/** (w3, w4) Never carried: Powers' Arsenal relics (by id; the rest carry its relic mark) and its whips. */
	static final Set<String> BARRED = Set.of("jaymospowers:soul_saber", "jaymospowers:grand_shield", "jaymospowers:voidreaver",
		"jaymospowers:echo_cleaver", "jaymospowers:tidebreaker", "jaymospowers:sunfang", "jaymospowers:long_vigil", "jaymospowers:rimeclaw",
		"jaymospowers:leather_whip", "jaymospowers:hellfire_chains");
	private static final Identifier ARSENAL_RELIC = Identifier.fromNamespaceAndPath("jaymospowers", "arsenal_relic");

	private Arsenal() {
	}

	// ---- the catalogue -------------------------------------------------------------------------------------------------

	/** {@code arm} in {@code metal}, or the best it comes in below that; a steel blade forged from its iron where it has no steel of its own. */
	public static ItemStack stack(Arm arm, Metal metal) {
		boolean started = false;
		for (Metal m : DOWN) {
			if (m == metal) {
				started = true;
			}
			if (!started) {
				continue;
			}
			ItemStack stack = item(arm.ids.get(m));
			if (!stack.isEmpty()) {
				return stack;
			}
			if (m == Metal.STEEL) {
				ItemStack iron = item(arm.ids.get(Metal.IRON));
				if (!iron.isEmpty()) {
					return SteelRealms.blade(iron);
				}
			}
		}
		return ItemStack.EMPTY;
	}

	/** Whether {@code arm} comes in {@code metal} itself (not only in a lesser one). */
	public static boolean comesIn(Arm arm, Metal metal) {
		return !item(arm.ids.get(metal)).isEmpty() || metal == Metal.STEEL && !item(arm.ids.get(Metal.IRON)).isEmpty();
	}

	/** The family {@code stack} belongs to, or null if it isn't one of the catalogue's. */
	public static @Nullable Arm armOf(ItemStack stack) {
		return stack.isEmpty() ? null : Arm.FAMILY_OF.get(BuiltInRegistries.ITEM.getKey(game(stack)).toString());
	}

	/** {@code stack}'s item, or for a Tinkers tool that's a stone or wooden one now, the game's one it stands for ({@link Crude}). */
	private static Item game(ItemStack stack) {
		Item crude = Crude.vanilla(stack);
		return crude != null ? crude : stack.getItem();
	}

	/** The metal of a catalogue weapon (steel by its mark), or null. */
	public static @Nullable Metal metalOf(ItemStack stack) {
		Arm arm = armOf(stack);
		if (arm == null) {
			return null;
		}
		if (SteelRealms.steelBlade(stack)) {
			return Metal.STEEL;
		}
		String id = BuiltInRegistries.ITEM.getKey(game(stack)).toString();
		for (Map.Entry<Metal, String> e : arm.ids.entrySet()) {
			if (e.getValue().equals(id)) {
				return e.getKey();
			}
		}
		return null;
	}

	/** Balkon's flail (by id: no compile dependency on WeaponMod). */
	public static boolean flail(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.getNamespace().equals("weaponmod") && id.getPath().startsWith("flail");
	}

	/** (w3, w4) A relic (Powers' Arsenal, Kingdoms' quest relics) or a whip: never an NPC's to carry. */
	public static boolean barred(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (BARRED.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()) || Relics.passive(stack) != null) {
			return true;
		}
		var relic = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(ARSENAL_RELIC);
		return relic.isPresent() && stack.has(relic.get());
	}

	/** (w3) One of the named finds or boss spoils ({@link #NAMED_FINDS}). */
	public static boolean namedFind(ItemStack stack) {
		return !stack.isEmpty() && NAMED_FINDS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
	}

	// ---- picking ---------------------------------------------------------------------------------------------------------

	/** What {@code mob} wears, as it leans its weapon: plate, mail, leather (the heaviest piece it has on, armour or harness). */
	public static Lean lean(LivingEntity mob) {
		Lean best = Lean.NONE;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			best = heavier(best, lean(mob.getItemBySlot(slot)));
		}
		for (Harness.Slot slot : Harness.Slot.values()) {
			best = heavier(best, lean(Harness.get(mob, slot)));
		}
		return best;
	}

	/** One piece's lean. */
	public static Lean lean(ItemStack piece) {
		if (piece.isEmpty()) {
			return Lean.NONE;
		}
		String path = BuiltInRegistries.ITEM.getKey(piece.getItem()).getPath().toLowerCase(Locale.ROOT);
		if (path.contains("chainmail") || path.contains("mail") || path.contains("scale") || path.contains("lamellar")
			|| path.contains("brigandine") || path.contains("hauberk")) {
			return Lean.MAIL;
		}
		if (path.contains("leather") || path.contains("hide") || path.contains("fur") || path.contains("jack") || path.contains("gambeson")
			|| path.contains("aketon") || path.contains("quilted")) {
			return Lean.LEATHER;
		}
		if (path.contains("plate") || path.startsWith("iron_") || path.startsWith("netherite_") || path.startsWith("diamond_")
			|| path.startsWith("steel_") || path.startsWith("copper_") || path.contains("knight") || path.contains("templar")
			|| path.contains("cuirass") || path.contains("greave")) {
			return piece.has(DataComponents.EQUIPPABLE) || Harness.slotOf(piece) != null ? Lean.PLATE : Lean.NONE;
		}
		return Lean.NONE;
	}

	private static Lean heavier(Lean a, Lean b) {
		return b.ordinal() > a.ordinal() ? b : a;
	}

	/** {@code mob}'s pick for {@code job}, its armour {@code lean}ing it: fixed by its id; off its job's favourites now and then (w7). */
	public static Arm pick(LivingEntity mob, Job job, Lean lean, Metal metal) {
		return pick(mob, job, lean, metal, null);
	}

	/** As {@link #pick}, a school land's guard leaning to {@code school}'s family first (j14). */
	public static Arm pick(LivingEntity mob, Job job, Lean lean, Metal metal, Schools.@Nullable School school) {
		// (weapon requirements, r-npc) only what it can wield, by its rolled attributes; anything if nothing fits
		Arm fit = pick(mob, job, lean, metal, school, true);
		return fit != null ? fit : java.util.Objects.requireNonNull(pick(mob, job, lean, metal, school, false));
	}

	/** Whether {@code job} arms {@code mob} as an archer (its attributes rolled toward Agility). */
	static boolean archer(Job job) {
		return job == Job.SHOOTER || job == Job.HUNTER || job == Job.RANGER;
	}

	/** {@code arm}, as it can be had in {@code metal}, is something {@code mob} can wield ({@link GearDemands#npcCan}). */
	private static boolean wieldable(LivingEntity mob, Job job, Arm arm, Metal metal) {
		return GearDemands.npcCan(mob, stack(arm, metal), archer(job));
	}

	private static @Nullable Arm pick(LivingEntity mob, Job job, Lean lean, Metal metal, Schools.@Nullable School school, boolean fit) {
		long h = hash(mob, job.ordinal());
		boolean onJob = job.favourites.isEmpty() ? false : Math.floorMod(h, 100L) < ON_JOB_PERCENT;
		List<Arm> pool = new ArrayList<>();
		if (onJob) {
			if (school != null) {
				for (Arm arm : schoolArms(school)) {
					if (comesDownTo(arm, metal) && (!fit || wieldable(mob, job, arm, metal))) {
						for (int i = 0; i < SCHOOL_WEIGHT * LEAN_WEIGHT; i++) {
							pool.add(arm);
						}
					}
				}
			}
			for (Arm arm : job.favourites) {
				if (comesDownTo(arm, metal) && (!fit || wieldable(mob, job, arm, metal))) {
					int weight = arm.suits(lean) ? LEAN_WEIGHT : 1;
					for (int i = 0; i < weight; i++) {
						pool.add(arm);
					}
				}
			}
		}
		if (pool.isEmpty()) {
			for (Arm arm : Arm.values()) {
				if (arm != Arm.TRIDENT && arm != Arm.MACE && (job.favourites.isEmpty() || !job.favourites.contains(arm)) && comesDownTo(arm, metal) && (!fit || wieldable(mob, job, arm, metal))) {
					int weight = arm.suits(lean) ? LEAN_WEIGHT : 1;
					for (int i = 0; i < weight; i++) {
						pool.add(arm);
					}
				}
			}
		}
		if (pool.isEmpty()) {
			return fit ? null : Arm.SWORD;
		}
		long g = h * 0x9E3779B97F4A7C15L;
		return pool.get((int) Math.floorMod(g ^ g >>> 31, (long) pool.size()));
	}

	/** Whether {@code arm} can be had in {@code metal} or anything below it. */
	private static boolean comesDownTo(Arm arm, Metal metal) {
		return !stack(arm, metal).isEmpty();
	}

	/** (j14) A school's own family of weapons. */
	static List<Arm> schoolArms(Schools.School school) {
		return switch (school) {
			case BLADE -> List.of(Arm.LONGSWORD, Arm.KATANA, Arm.SABER, Arm.NINJATO);
			case SPEAR -> List.of(Arm.SPEAR, Arm.LEAF_SPEAR, Arm.HALBERD, Arm.GLAIVE);
			case FIST -> List.of(Arm.KNUCKLES);
			case KNIFE -> List.of(Arm.DAGGER, Arm.KNIFE);
			case CLAW -> List.of(Arm.SICKLE, Arm.WAR_SICKLE);
			case BLUNT -> List.of(Arm.FLANGED_MACE, Arm.WARHAMMER, Arm.BEC_DE_CORBIN, Arm.SPIKED_MACE);
			case AXE -> List.of(Arm.WAR_AXE, Arm.AXE, Arm.BATTLEAXE, Arm.BEARDED_AXE);
		};
	}

	/** Whether {@code arm} is off {@code job}'s favourites. */
	public static boolean offJob(Job job, Arm arm) {
		return !job.favourites.isEmpty() && !job.favourites.contains(arm);
	}

	/**
	 * Arms {@code mob} for {@code job} in {@code metal} (or the best below it): the weapon in its main hand, a shield it can't hold
	 * with a two-handed weapon put by, its off-job mark (w7) and a pair where its job carries one (w9). Returns the weapon.
	 */
	public static ItemStack give(Mob mob, Job job, Metal metal) {
		if (job == Job.MONK && Math.floorMod(hash(mob, 977), 100L) < FISTS_PERCENT) {
			// (j5) a monk who boxes: bare fists
			mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			mob.removeTag(OFF_JOB);
			return ItemStack.EMPTY;
		}
		Arm arm = pick(mob, job, lean(mob), metal);
		ItemStack weapon = stack(arm, metal);
		if (weapon.isEmpty()) {
			return mob.getMainHandItem();
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, weapon.copy());
		if (offJob(job, arm)) {
			mob.addTag(OFF_JOB);
		} else {
			mob.removeTag(OFF_JOB);
		}
		if (Blows.twoHanded(weapon) && mob.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) {
			// (a claymore, a halberd: both hands on it; the shield goes on the back where it can)
			ItemStack shield = mob.getOffhandItem();
			mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			if (mob.getItemBySlot(EquipmentSlot.BODY).isEmpty() && !(mob instanceof Villager)) {
				mob.setItemSlot(EquipmentSlot.BODY, shield);
				mob.setDropChance(EquipmentSlot.BODY, 0.0F);
			}
		}
		pair(mob, job, arm, metal);
		return weapon;
	}

	/**
	 * {@code mob}'s weapon for {@code job} in {@code metal}, not put in hand (for one that arms from its own pack, an MCA villager):
	 * its off-job mark (w7) set. Empty if nothing in the catalogue can be had.
	 */
	public static ItemStack choose(Mob mob, Job job, Metal metal) {
		Arm arm = pick(mob, job, lean(mob), metal);
		ItemStack weapon = stack(arm, metal);
		if (!weapon.isEmpty()) {
			if (offJob(job, arm)) {
				mob.addTag(OFF_JOB);
			} else {
				mob.removeTag(OFF_JOB);
			}
		}
		return weapon;
	}

	/** (w9) A raider's twin raiding axes, a pirate's saber and knife, an assassin's two daggers: when the off hand is free. */
	static void pair(Mob mob, Job job, Arm arm, Metal metal) {
		if (!mob.getOffhandItem().isEmpty() || Blows.twoHanded(mob.getMainHandItem())) {
			return;
		}
		Arm off = switch (job) {
			case BARBARIAN, BRUTE -> arm == Arm.RAIDING_AXE ? Arm.RAIDING_AXE : null;
			case PIRATE -> arm == Arm.SABER ? Arm.KNIFE : null;
			case ASSASSIN, THIEF -> arm == Arm.DAGGER || arm == Arm.KNIFE ? arm : null;
			default -> null;
		};
		if (off == null || Math.floorMod(hash(mob, 31), 100L) >= PAIR_PERCENT) {
			return;
		}
		ItemStack second = stack(off, metal);
		if (!second.isEmpty()) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, second);
			mob.setDropChance(EquipmentSlot.OFFHAND, mob.getDropChances().byEquipment(EquipmentSlot.MAINHAND));
			mob.addTag(PAIR_TAG);
		}
	}

	/** Whether {@code mob} was given a pair here (w9). */
	static boolean paired(Mob mob) {
		return mob.entityTags().contains(PAIR_TAG);
	}

	/** Whether {@code mob} carries a weapon off its job's favourites (w7) still: the one it was armed with in hand. */
	public static boolean offJob(LivingEntity mob) {
		return mob.entityTags().contains(OFF_JOB) && armOf(mob.getMainHandItem()) != null;
	}

	/**
	 * (w3) A leader or master: now and then (fixed by who they are) a named find or boss spoil in hand instead, which they'll tell
	 * of. True if they were given one.
	 */
	public static boolean giveNamedFind(Mob mob) {
		ItemStack find = namedFindFor(mob);
		if (find.isEmpty()) {
			return false;
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, find);
		// (it is theirs: it doesn't come off them for the asking)
		mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		mob.removeTag(OFF_JOB);
		return true;
	}

	/** (w3) The named find a leader or master carries ({@link #NAMED_FIND_PERCENT} of them, fixed by who they are), or empty. */
	public static ItemStack namedFindFor(LivingEntity mob) {
		if (Math.floorMod(hash(mob, 4099), 100L) >= NAMED_FIND_PERCENT) {
			return ItemStack.EMPTY;
		}
		List<ItemStack> finds = new ArrayList<>();
		for (String id : NAMED_FINDS) {
			ItemStack find = item(id);
			if (!find.isEmpty()) {
				finds.add(find);
			}
		}
		return finds.isEmpty() ? ItemStack.EMPTY : finds.get((int) Math.floorMod(hash(mob, 8191), (long) finds.size()));
	}

	/** (j14) A school master's own weapon of its family in steel, fixed by who they are; empty for the fist school. */
	public static ItemStack schoolWeapon(LivingEntity mob, Schools.School school) {
		List<Arm> arms = schoolArms(school);
		for (int i = 0; i < arms.size(); i++) {
			ItemStack stack = stack(arms.get((int) Math.floorMod(hash(mob, 211) + i, (long) arms.size())), Metal.STEEL);
			if (!stack.isEmpty() && armOf(stack) != Arm.KNUCKLES) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	/** (w10) A shooter's sidearm: one of the short weapons, fixed by who they are, in {@code metal} or below. */
	public static ItemStack sidearm(LivingEntity mob, Metal metal) {
		Arm[] short_ = {Arm.DAGGER, Arm.KNIFE, Arm.HATCHET, Arm.MACHETE, Arm.SABER, Arm.CUDGEL};
		long h = hash(mob, 1543);
		ItemStack any = ItemStack.EMPTY;
		for (int i = 0; i < short_.length; i++) {
			Arm arm = short_[(int) Math.floorMod(h + i, (long) short_.length)];
			ItemStack stack = stack(arm, metal);
			// (weapon requirements, r-npc) one it can wield first
			if (!stack.isEmpty() && GearDemands.npcCan(mob, stack, true)) {
				return stack;
			}
			if (any.isEmpty()) {
				any = stack;
			}
		}
		return any;
	}

	/** Whether {@code weapon} takes both hands (no shield with it). */
	public static boolean twoHanded(ItemStack weapon) {
		return Blows.twoHanded(weapon);
	}

	/** Whether {@code stack} is one of the short weapons {@link #sidearm} gives. */
	static boolean sidearm(ItemStack stack) {
		Arm arm = armOf(stack);
		return arm == Arm.DAGGER || arm == Arm.KNIFE || arm == Arm.HATCHET || arm == Arm.MACHETE || arm == Arm.SABER || arm == Arm.CUDGEL;
	}

	/** (j4) A villager's trade, as it arms them when they fight. */
	public static Job trade(Villager v) {
		String job = v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		return switch (job) {
			case "butcher" -> Job.BUTCHER;
			case "weaponsmith", "toolsmith", "armorer", "blacksmith" -> Job.SMITH;
			case "farmer", "shepherd" -> Job.FARMER;
			case "fisherman" -> Job.FISHER;
			case "cleric" -> Job.CLERIC;
			case "leatherworker", "fletcher" -> Job.HUNTER;
			case "mason" -> Job.MINER;
			case "guard" -> Job.SOLDIER;
			case "archer" -> Job.SHOOTER;
			default -> job.contains("miner") ? Job.MINER : job.contains("wood") || job.contains("lumber") ? Job.WOODSMAN
				: job.contains("hunt") ? Job.HUNTER : job.contains("priest") || job.contains("monk") ? Job.MONK : Job.TOWNSFOLK;
		};
	}

	/** A camp's metal: about two in five stone (or flint where the family is), the rest iron; fixed by who they are. */
	public static Metal campMetal(LivingEntity mob) {
		return Math.floorMod(hash(mob, 53), 5L) < 2 ? Metal.STONE : Metal.IRON;
	}

	/** A goblin's metal: wood, flint or stone mostly, iron now and then (one in six). */
	public static Metal goblinMetal(LivingEntity mob) {
		long roll = Math.floorMod(hash(mob, 59), 6L);
		return roll == 0 ? Metal.IRON : roll < 3 ? Metal.STONE : roll < 5 ? Metal.FLINT : Metal.WOOD;
	}

	// ---- thrown weapons (w2) ---------------------------------------------------------------------------------------------

	/** What {@code mob} throws as its {@code job} would: javelins for the line, throwing axes for raiders, sticks for the poor, harpoons at sea. */
	public static ItemStack thrown(LivingEntity mob, Job job, boolean poor) {
		List<String> ids = switch (job) {
			case BARBARIAN, BRUTE, ORC, VINDICATOR -> List.of("knightarmorweapons:knight_throwing_axe", "jaymospowers:iron_hatchet");
			case GOBLIN, MILITIA, TOWNSFOLK, FARMER -> List.of("jaymospowers:throwing_stick");
			case FISHER, PIRATE -> List.of("jaymospowers:harpoon", "weaponmod:javelin");
			case HUNTER, RANGER -> List.of("jaymospowers:primitive_spear", "weaponmod:javelin");
			case ASSASSIN, THIEF -> List.of("jaymospowers:kunai", "jaymospowers:throwing_stick");
			case KNIGHT, VETERAN -> List.of("jaymospowers:war_dart", "weaponmod:javelin");
			default -> List.of("weaponmod:javelin");
		};
		if (poor) {
			ids = List.of("jaymospowers:throwing_stick");
		}
		long h = hash(mob, 2711);
		// (weapon requirements, r-npc) the first of them it can wield, then the first there is at all
		for (int i = 0; i < ids.size(); i++) {
			ItemStack stack = item(ids.get(i));
			if (!stack.isEmpty() && GearDemands.npcCan(mob, stack, archer(job))) {
				return stack;
			}
		}
		ItemStack javelin = item("weaponmod:javelin");
		if (!poor && !javelin.isEmpty() && GearDemands.npcCan(mob, javelin, archer(job))) {
			return javelin;
		}
		for (int i = 0; i < ids.size(); i++) {
			// (the first is theirs; the rest only if it isn't in the game)
			ItemStack stack = item(ids.get(i));
			if (!stack.isEmpty()) {
				return stack;
			}
		}
		return Math.floorMod(h, 2L) == 0 ? item("weaponmod:javelin") : item("jaymospowers:throwing_stick");
	}

	/** Whether {@code stack} is one of the thrown weapons {@link #thrown} hands out (picked up again as javelins are). */
	public static boolean thrownWeapon(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		return id.equals("knightarmorweapons:knight_throwing_axe") || id.equals("jaymospowers:throwing_stick") || id.equals("jaymospowers:harpoon")
			|| id.equals("jaymospowers:primitive_spear") || id.equals("jaymospowers:kunai") || id.equals("jaymospowers:war_dart");
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------------

	public static ItemStack item(@Nullable String id) {
		if (id == null) {
			return ItemStack.EMPTY;
		}
		Identifier key = Identifier.tryParse(id);
		if (key == null) {
			return ItemStack.EMPTY;
		}
		Item item = BuiltInRegistries.ITEM.getOptional(key).orElse(null);
		// (a stone or wooden one is Jaymo's Powers' Tinkers one, Crude)
		return item == null ? ItemStack.EMPTY : Crude.stack(item);
	}

	/** A number fixed by who {@code mob} is and {@code salt}. */
	public static long hash(LivingEntity mob, int salt) {
		long h = mob.getUUID().getMostSignificantBits() * 0xBF58476D1CE4E5B9L ^ mob.getUUID().getLeastSignificantBits() * 0x94D049BB133111EBL;
		h ^= salt * 0x9E3779B97F4A7C15L;
		h ^= h >>> 31;
		h *= 0xD6E8FEB86659FD93L;
		return h ^ h >>> 32;
	}

	private static Map<Metal, String> vanilla(String kind, Metal... metals) {
		Map<Metal, String> ids = new EnumMap<>(Metal.class);
		for (Metal m : metals) {
			String prefix = switch (m) {
				case WOOD -> "wooden";
				case STONE -> "stone";
				case COPPER -> "copper";
				case IRON -> "iron";
				case NETHERITE -> "netherite";
				default -> null;
			};
			if (prefix != null) {
				ids.put(m, "minecraft:" + prefix + "_" + kind);
			}
		}
		return ids;
	}

	/** One of Powers' Armory weapons: wooden, stone, iron and netherite (never gold or diamond); copper, bronze and steel where it's forged so. */
	private static Map<Metal, String> armory(String kind, boolean metalBlades) {
		Map<Metal, String> ids = new EnumMap<>(Metal.class);
		ids.put(Metal.WOOD, "jaymospowers:wooden_" + kind);
		ids.put(Metal.STONE, "jaymospowers:stone_" + kind);
		ids.put(Metal.IRON, "jaymospowers:iron_" + kind);
		ids.put(Metal.NETHERITE, "jaymospowers:netherite_" + kind);
		if (metalBlades) {
			ids.put(Metal.COPPER, "jaymospowers:copper_" + kind);
			ids.put(Metal.BRONZE, "jaymospowers:bronze_" + kind);
			ids.put(Metal.STEEL, "jaymospowers:steel_" + kind);
		}
		return ids;
	}

	/** One of Balkon's weapons (WeaponMod): wood, stone, copper, iron, netherite. */
	private static Map<Metal, String> balkon(String kind) {
		Map<Metal, String> ids = new EnumMap<>(Metal.class);
		ids.put(Metal.WOOD, "weaponmod:" + kind + ".wood");
		ids.put(Metal.STONE, "weaponmod:" + kind + ".stone");
		ids.put(Metal.COPPER, "weaponmod:" + kind + ".copper");
		ids.put(Metal.IRON, "weaponmod:" + kind + ".iron");
		ids.put(Metal.NETHERITE, "weaponmod:" + kind + ".netherite");
		return ids;
	}

	private static Map<Metal, String> one(Metal metal, String id) {
		Map<Metal, String> ids = new EnumMap<>(Metal.class);
		ids.put(metal, id);
		return ids;
	}

	private static Map<Metal, String> ids(Object... pairs) {
		Map<Metal, String> ids = new EnumMap<>(Metal.class);
		for (int i = 0; i + 1 < pairs.length; i += 2) {
			ids.put((Metal) pairs[i], (String) pairs[i + 1]);
		}
		return ids;
	}
}
