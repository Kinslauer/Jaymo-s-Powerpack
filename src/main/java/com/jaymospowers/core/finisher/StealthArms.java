package com.jaymospowers.core.finisher;

import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * Which family of weapon a stealth kill is made with ({@link Finishers#stealthKind}), and so how loud it is: a dagger or
 * a bowstring kills with no sound anyone hears, a sword or a club a few blocks off, a greatsword, a great axe or a heavy
 * hammer can't be used quietly at all (Dege, picks page "Stealth kills for every weapon"). The noise is Kingdoms' to make
 * ({@link #NOISE_SHARE}): heard like any other noise there, a faint one turning heads, a clear one bringing them to look.
 * Without Kingdoms, nobody hears anything.
 */
public final class StealthArms {
	/** The object share Kingdoms puts its noise maker in: {@code BiConsumer<Entity, Double>}, the killer and how far it carries. */
	public static final String NOISE_SHARE = "jaymoskingdoms:stealth_noise";

	/** How far a stealth kill is heard (blocks, before walls and cover). */
	public enum Loudness {
		SILENT(0.0), QUIET(4.0), LOUD(12.0);

		public final double reach;

		Loudness(double reach) {
			this.reach = reach;
		}
	}

	/** The families of weapon, each with its own stealth kill and loudness. */
	public enum Family {
		HANDS(Loudness.SILENT),
		DAGGER(Loudness.SILENT),
		SWORD(Loudness.QUIET),
		GREATSWORD(Loudness.LOUD),
		/** The one-handed axes: hatchet, hand axe, tomahawk, cleaver, the plain axes. */
		HATCHET(Loudness.QUIET),
		/** War, bearded, broad, raiding and Minotaur axes. */
		GREAT_AXE(Loudness.LOUD),
		/** Clubs, cudgels, maces, pickaxes and the lighter hammers. */
		CLUB(Loudness.QUIET),
		/** Mauls, sledgehammers, warhammers, the Ogre King's maul, the Anvil Father's hammer. */
		HAMMER(Loudness.LOUD),
		SPEAR(Loudness.QUIET),
		POLEARM(Loudness.QUIET),
		STAFF(Loudness.QUIET),
		BOW(Loudness.SILENT),
		CROSSBOW(Loudness.QUIET),
		GUN(Loudness.QUIET),
		/** Flails, chains and whips. */
		LASH(Loudness.QUIET),
		CLAW(Loudness.QUIET),
		/** Knuckles, cestus and gauntlets. */
		KNUCKLE(Loudness.QUIET),
		/** Anything else with durability: shovels, hoes, shears and the like. */
		TOOL(Loudness.QUIET),
		ROCK(Loudness.QUIET);

		public final Loudness loudness;

		Family(Loudness loudness) {
			this.loudness = loudness;
		}
	}

	/** Name words of the two-handed axes (the rest are hatchets) and of the heavy hammers (the rest are clubs). */
	private static final String[] GREAT_AXE_WORDS = {"war_axe", "bearded_axe", "broad_axe", "raiding_axe", "minotaur_axe", "battleaxe",
		"battle_axe", "greataxe", "great_axe", "double_axe", "dane_axe"};
	private static final String[] HAMMER_WORDS = {"maul", "sledge", "warhammer", "war_hammer", "greathammer", "great_hammer",
		"anvil_fathers_hammer"};
	private static final String[] CLAW_WORDS = {"claw", "talon"};
	private static final String[] KNUCKLE_WORDS = {"knuckle", "cestus", "gauntlet"};

	private StealthArms() {
	}

	/** The family of what {@code player} kills with: spring blades out of an empty hand's arm are a dagger's ({@code implant.SpringBlades}). */
	public static Family family(net.minecraft.world.entity.player.Player player) {
		return com.jaymospowers.implant.SpringBlades.out(player) ? Family.DAGGER : family(player.getMainHandItem());
	}

	/** The family {@code stack} belongs to (an empty hand's are the hands). */
	public static Family family(ItemStack stack) {
		if (stack.isEmpty()) {
			return Family.HANDS;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
		return switch (Finishers.kind(stack)) {
			case DAGGER -> Family.DAGGER;
			case SWORD -> Family.SWORD;
			case GREATSWORD -> Family.GREATSWORD;
			case AXE -> any(path, GREAT_AXE_WORDS) ? Family.GREAT_AXE : Family.HATCHET;
			case BLUNT -> any(path, HAMMER_WORDS) ? Family.HAMMER : Family.CLUB;
			case SPEAR -> Family.SPEAR;
			case POLEARM -> Family.POLEARM;
			case STAFF -> Family.STAFF;
			case BOW -> Family.BOW;
			case CROSSBOW -> Family.CROSSBOW;
			case GUN -> Family.GUN;
			case FLAIL, WHIP -> Family.LASH;
			case ROCK -> Family.ROCK;
			default -> any(path, CLAW_WORDS) ? Family.CLAW : any(path, KNUCKLE_WORDS) ? Family.KNUCKLE : Family.TOOL;
		};
	}

	/**
	 * The noise of {@code killer}'s stealth kill made with {@code family}: handed to Kingdoms if it's here. Silent ones make
	 * none.
	 */
	static void noise(Entity killer, Family family) {
		double reach = family.loudness.reach;
		if (reach <= 0) {
			return;
		}
		Object share = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(NOISE_SHARE);
		if (share instanceof java.util.function.BiConsumer<?, ?> noise) {
			@SuppressWarnings("unchecked")
			java.util.function.BiConsumer<Entity, Double> maker = (java.util.function.BiConsumer<Entity, Double>) noise;
			maker.accept(killer, reach);
		}
	}

	private static boolean any(String path, String[] words) {
		for (String word : words) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}
}
