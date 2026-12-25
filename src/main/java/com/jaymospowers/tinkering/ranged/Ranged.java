package com.jaymospowers.tinkering.ranged;

import com.jaymostinkering.api.TinkerShots;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.modifiers.hook.build.ConditionalStatModifierHook;
import slimeknights.tconstruct.library.tools.helper.ModifierUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.tools.TinkerTools;

/** Tinkers' thrown tools and launchers, as our own throws ({@code ThrownWeapon}) and guns ({@code TaczRepeaters}) use them. */
public final class Ranged {
	/** What something thrown that isn't a tool does when it hits. */
	static final float FALLBACK_DAMAGE = 2.0F;

	private Ranged() {
	}

	/** Whether {@code stack} is a tinkered tool made to be thrown: a javelin, a throwing axe or a shuriken. */
	public static boolean throwable(ItemStack stack) {
		return stack.is(TinkerTools.javelin.get()) || spins(stack);
	}

	/** Whether a thrown tinkered tool tumbles end over end (throwing axes and shuriken; a javelin flies point first). */
	public static boolean spins(ItemStack stack) {
		return stack.is(TinkerTags.Items.THROWN_AMMO);
	}

	/** What a tinkered tool does when one of our own throws lands it: its projectile damage, or a javelin's its attack damage. */
	public static float thrownDamage(ItemStack stack) {
		if (!com.jaymospowers.tinkering.ToolStats.tool(stack)) {
			return FALLBACK_DAMAGE;
		}
		ToolStack tool = ToolStack.from(stack);
		return tool.getStats().get(spins(stack) ? ToolStats.PROJECTILE_DAMAGE : ToolStats.ATTACK_DAMAGE);
	}

	/**
	 * Looses {@code arrow} from {@code shooter} the way it looks, turned {@code angle} degrees, with the tinkered
	 * {@code launcher}'s speed, spread, damage and modifiers.
	 */
	public static void loose(ItemStack launcher, LivingEntity shooter, ItemStack ammo, AbstractArrow arrow, float angle, float speed, boolean primary) {
		ToolStack tool = ToolStack.from(launcher);
		TinkerShots.damage(tool, shooter, arrow);
		arrow.shootFromRotation(shooter, shooter.getXRot(), shooter.getYRot() + angle, 0.0F,
			speed * ConditionalStatModifierHook.getModifiedStat(tool, shooter, ToolStats.VELOCITY), ModifierUtil.getInaccuracy(tool, shooter));
		TinkerShots.modifiers(tool, shooter, ammo, arrow, primary);
	}
}
