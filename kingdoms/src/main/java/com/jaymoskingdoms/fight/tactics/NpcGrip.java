package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.BetterCombatBridge;
import com.jaymoskingdoms.player.gear.GearDemands;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.fight.combat.Opportunity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/**
 * (FightSkill) A master's grip. Andy's pick (2026-12-12): "A master can take a one-hander in both hands for heavier
 * blows, or swing a great weapon one-handed." Powers' grip switch ({@code Grip}) is a player's, from the ] wheel; a
 * master NPC makes the same choice as it fights, every {@link #RETHINK_MIN} to {@link #RETHINK_MAX} ticks, and the
 * choice is told to everyone through Powers' own {@code Grip#SWAPPED}, so its stance and its bind technique follow the
 * grip as a player's do. Its blows then take the grip's pace and weight ({@link #TWO_PACE}, {@link #ONE_PACE}; Powers'
 * numbers). Anyone else, or a master out of a fight, holds each weapon in its own grip. A katana is the exception: its
 * grip is its stance, so a master in a fight holds it in one hand (Iai) and everyone else in both (Kendo).
 */
final class NpcGrip {
	/** Powers' {@code Grip}: two hands on a one-hander, one hand on a great weapon (times its swing and its blow). */
	static final float TWO_PACE = 1.25F, TWO_DAMAGE = 1.25F, ONE_PACE = 0.85F, ONE_DAMAGE = 0.85F;
	/** How long a master keeps a grip before it thinks again (ticks), and the chance it takes the other grip then. */
	static final int RETHINK_MIN = 160, RETHINK_MAX = 320;
	static final float OTHER_CHANCE = 0.5F;
	/** Weapons too light to take in both hands (Powers' {@code Grip#canTwoHand}: daggers, claws, fists). */
	private static final String[] LIGHT = {"dagger", "knife", "dirk", "sai", "tanto", "claw"};
	/** Words in an item's id that make it a polearm (Powers' {@code Armed#POLE_WORDS}, less a mage's plain staff). */
	private static final String[] POLE = {"spear", "halberd", "glaive", "twinblade", "pike", "lance", "quarterstaff", "javelin", "trident",
		"naginata", "scythe", "poleaxe", "partisan", "bardiche", "corbin", "polehammer", "pitchfork", "harpoon"};

	private NpcGrip() {
	}

	/** (FightStances, every AI step of a person in a fight) a master thinks about its grip; anyone else lets it go. */
	static void aiStep(Mob mob, boolean fighting) {
		if (!PowersCompat.gripAvailable()) {
			return;
		}
		ItemStack main = mob.getMainHandItem();
		if ("katana".equals(BetterCombatBridge.category(main))) {
			// (Kinslauer's pick, 2026-12-12) a katana's grip is its stance: a master swordsman in a fight draws from the
			// scabbard (Iai, one hand); anyone else fights Kendo (both hands)
			boolean bothOwn = Blows.twoHanded(main);
			boolean iai = fighting && FightSkill.atLeast(mob, FightSkill.MASTER);
			PowersCompat.gripSwapped(mob, iai ? bothOwn : !bothOwn && mob.getOffhandItem().isEmpty());
			return;
		}
		if (!fighting || !FightSkill.atLeast(mob, FightSkill.MASTER) || !switchable(mob)) {
			PowersCompat.gripSwapped(mob, false);
			return;
		}
		long now = mob.level().getGameTime();
		int span = RETHINK_MAX - RETHINK_MIN;
		// the same master thinks at the same times: no state to keep
		if (Math.floorMod(now + mob.getId() * 37L, RETHINK_MIN + Math.floorMod(mob.getId(), span + 1)) >= FightStances.STEP) {
			return;
		}
		PowersCompat.gripSwapped(mob, mob.getRandom().nextFloat() < OTHER_CHANCE);
	}

	/**
	 * A weapon it could hold the other way: a one-hander with the off hand empty, or a great weapon. Never a polearm: an
	 * NPC fights one in both hands, its swings with it (Andy, 2026-12-17: "every polearm swing by an NPC uses both hands").
	 */
	private static boolean switchable(Mob mob) {
		ItemStack main = mob.getMainHandItem();
		if (!Blows.weapon(main) || light(main) || polearm(main)) {
			return false;
		}
		// (weapon requirements, r-one) a great weapon in one hand asks twice its Might
		return Blows.twoHanded(main) ? GearDemands.canOneHand(mob, main) : mob.getOffhandItem().isEmpty();
	}

	/** A weapon on a long shaft (Powers' {@code Armed#POLE_WORDS}, and Kingdoms' polearms tag). */
	static boolean polearm(ItemStack held) {
		if (held.is(Opportunity.POLEARMS)) {
			return true;
		}
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		for (String name : POLE) {
			if (path.contains(name)) {
				return true;
			}
		}
		return false;
	}

	private static boolean light(ItemStack held) {
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		for (String name : LIGHT) {
			if (path.contains(name)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code mob}'s one-hander is in both hands just now. */
	static boolean twoHanded(LivingEntity mob) {
		return PowersCompat.gripSwapped(mob) && !Blows.twoHanded(mob.getMainHandItem()) && mob.getOffhandItem().isEmpty();
	}

	/** Whether {@code mob}'s great weapon is in one hand just now. */
	static boolean oneHanded(LivingEntity mob) {
		return PowersCompat.gripSwapped(mob) && Blows.twoHanded(mob.getMainHandItem());
	}
}
