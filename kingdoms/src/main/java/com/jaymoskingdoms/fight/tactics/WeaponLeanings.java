package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.fight.combat.DamageKinds;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.jspecify.annotations.Nullable;

/**
 * Fighters who know what they're up against (Andy's pick w4, after Resistance &amp; Weakness, ideas only): a guard, a camp's
 * or a ship's fighter, a fighting folk, or a villager following a player (a companion) in a hand-to-hand fight changes to
 * the weapon they carry that goes best against this foe's body ({@link DamageKinds#weaponTakes}: a mace for a skeleton,
 * an axe for a creeping tree, an edge for the rotting dead), from the off hand, the belt ({@link Sidearms}) or an MCA
 * villager's pack, the way {@link WeaponSense} changes a shooter's bow for a blade, so nothing is copied or lost. Only
 * when it is plainly better ({@link #BETTER} of the blow's worth, the weapon's damage times what the body takes of it) and
 * because of the foe's body, not merely a heavier weapon; at most once in {@link #GAP} ticks. MCA's own re-arming leaves
 * the weapon be till the fight is over ({@link #keeps}).
 */
public final class WeaponLeanings {
	/** A weapon this many times the worth of the one in hand is worth changing to. */
	static final double BETTER = 1.15;
	/** Looked at every this many ticks; after a change, not again for {@link #GAP}. */
	static final int EVERY = 40, GAP = 100;
	/** Only with the foe this near (blocks): a fight hand to hand. */
	static final double NEAR = 8.0;

	private static final class State {
		long next;
		@Nullable ItemStack held;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private WeaponLeanings() {
	}

	/** From {@link WeaponSense#step}, every tick for every fighter and villager there, with its foe (null: no fight). */
	static void step(ServerLevel level, Mob mob, @Nullable LivingEntity foe) {
		if (foe == null || !foe.isAlive() || Downed.isDowned(foe) || !fighter(mob)) {
			STATES.remove(mob);
			return;
		}
		if ((mob.tickCount + mob.getId()) % EVERY != 0 || WeaponSense.swapping(mob) || mob.distanceTo(foe) > NEAR
			// (a lists bout's fighter keeps the discipline's weapon: forms.Bouts)
			|| com.jaymoskingdoms.forms.Bouts.lentTo(mob)) {
			return;
		}
		long now = level.getGameTime();
		State s = STATES.computeIfAbsent(mob, m -> new State());
		if (now < s.next) {
			return;
		}
		ItemStack main = mob.getMainHandItem();
		if (!main.isEmpty() && !melee(main)) {
			// (a bow or a gun in hand: WeaponSense's to change)
			return;
		}
		double here = worth(foe, main);
		float hereTakes = DamageKinds.weaponTakes(foe, main);
		int best = WeaponSense.NONE;
		double most = here * BETTER;
		int size = mob instanceof Villager v ? v.getInventory().getContainerSize() : 0;
		for (int at = WeaponSense.BELT; at < size; at++) {
			if (at == WeaponSense.NONE || at == WeaponSense.BELT && !Sidearms.ready(mob)) {
				continue;
			}
			ItemStack stack = WeaponSense.at(mob, at);
			if (stack.isEmpty() || !melee(stack) || DamageKinds.weaponTakes(foe, stack) <= hereTakes) {
				continue;
			}
			double worth = worth(foe, stack);
			if (worth > most) {
				most = worth;
				best = at;
			}
		}
		if (best != WeaponSense.NONE && WeaponSense.exchange(level, mob, best, now)) {
			s.next = now + GAP;
			s.held = mob instanceof Villager ? mob.getMainHandItem() : null;
		}
	}

	/** Who this is for: {@link WeaponSense}'s fighters, and a grown villager following a player. */
	private static boolean fighter(Mob mob) {
		if (WeaponSense.applies(mob)) {
			return true;
		}
		return mob instanceof Villager v && !v.isBaby() && v.isAlive() && !Downed.isDowned(v) && McaCompat.following(v) != null;
	}

	/** A hand weapon (not a bow or a gun): one Powers knows how it strikes, or a sword, axe, spear, mace or trident. */
	private static boolean melee(ItemStack stack) {
		if (stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem) {
			return false;
		}
		return Rearm.isMelee(stack) || PowersCompat.blowNames(stack).length > 0;
	}

	/** What a blow of {@code weapon} (empty: a fist) is worth on {@code foe}: its damage times what the body takes of it. */
	private static double worth(LivingEntity foe, ItemStack weapon) {
		double hits = 1.0 + (weapon.isEmpty() ? 0.0 : weapon.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
			.compute(Attributes.ATTACK_DAMAGE, 0.0, EquipmentSlot.MAINHAND));
		return hits * DamageKinds.weaponTakes(foe, weapon);
	}

	/** ({@link WeaponSense#keeps}) MCA's re-arming leaves {@code villager}'s main hand be: it holds the weapon picked for this foe. */
	static boolean keeps(Mob villager, EquipmentSlot slot) {
		State s = STATES.get(villager);
		return slot == EquipmentSlot.MAINHAND && s != null && s.held != null && villager.getMainHandItem() == s.held;
	}
}
