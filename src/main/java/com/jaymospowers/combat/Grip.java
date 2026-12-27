package com.jaymospowers.combat;

import com.jaymospowers.fight.School;
import com.jaymospowers.fight.Style;
import com.jaymospowers.gear.WeaponKind;
import net.minecraft.world.entity.LivingEntity;

/** How a fighter's weapon is gripped, for Kingdoms (its {@code PowersCompat} looks this up by name for what a weapon asks of them). */
public final class Grip {
	private Grip() {
	}

	/** Whether {@code body} has its weapon in both hands just now: a great weapon or a polearm in its own grip, or a one-hander so gripped. */
	public static boolean twoHanded(LivingEntity body) {
		Style style = Style.of(body.getMainHandItem());
		if (style != null) {
			return style != Style.FIST && School.grip(body, style).both();
		}
		WeaponKind.Carry carry = WeaponKind.carry(body.getMainHandItem());
		return carry == WeaponKind.Carry.TWO_HAND || carry == WeaponKind.Carry.POLE;
	}
}
