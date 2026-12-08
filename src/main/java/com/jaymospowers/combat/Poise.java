package com.jaymospowers.combat;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Fiery Combat by fieryabyss: armour-backed poise, ported with permission (licenses/fiery-combat).
 * One hidden meter now answers ordinary melee, Combo Clash and a parry; a break uses our existing stagger and stun. */
public final class Poise {
	public static final float BASE = 10.0F, PER_ARMOUR = 0.75F;
	/** The default regeneration rate is two a second, scaled up as the bar gets lower. */
	public static final float REGEN_PER_TICK = 0.1F, REGEN_FLOOR = 0.02F;
	public static final int REGEN_DELAY = 40, STUN_TICKS = 20, PARRY_MULTIPLIER = 2;

	private static final class Bar {
		float left;
		long last;
		long brokeAt = Long.MIN_VALUE;
		java.util.UUID lastBy;

		Bar(float left) {
			this.left = left;
		}
	}

	private static final Map<LivingEntity, Bar> BARS = new WeakHashMap<>();

	private Poise() {
	}

	public static float maximum(LivingEntity body) {
		return BASE + (float) body.getAttributeValue(Attributes.ARMOR) * PER_ARMOUR;
	}

	public static float remaining(LivingEntity body) {
		Bar bar = BARS.get(body);
		return bar == null ? maximum(body) : bar.left;
	}

	/** Whether the latest blow broke this body's poise on this tick. */
	public static boolean brokeNow(LivingEntity body) {
		Bar bar = BARS.get(body);
		return bar != null && bar.brokeAt == body.level().getGameTime();
	}

	/** Whether this attacker already spent poise on this body this tick (Combo Clash asks before AFTER_DAMAGE). */
	public static boolean handledNow(LivingEntity target, LivingEntity attacker) {
		Bar bar = BARS.get(target);
		return bar != null && bar.last == target.level().getGameTime() && attacker.getUUID().equals(bar.lastBy);
	}

	/** Whether this blow would leave poise standing, without spending it (Combo Clash asks before its flinch). */
	public static boolean wouldAbsorb(LivingEntity target, LivingEntity attacker) {
		return remaining(target) > impact(attacker);
	}

	/** Weapon impact: Fiery's two for a sword or fists, three for a rapier/longsword, six for a great weapon, eight for a mace. */
	public static float impact(LivingEntity attacker) {
		ItemStack held = attacker.getMainHandItem();
		WeaponKind kind = held.isEmpty() && attacker instanceof Player ? WeaponKind.FIST : WeaponKind.of(held);
		if (kind == null) {
			return 2.0F;
		}
		String path = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		if (path.contains("longsword") || path.contains("bastardsword")) {
			return 3.0F;
		}
		return switch (kind) {
			case RAPIER -> 3.0F;
			case GREATSWORD, POLEARM -> 6.0F;
			case MACE, HAMMER, POLEHAMMER -> 8.0F;
			default -> 2.0F;
		};
	}

	/** A direct blow or guarded blow lands. True when it breaks poise and opens the body to a counter. */
	public static boolean hit(LivingEntity target, LivingEntity attacker, boolean parry) {
		if (!(target.level() instanceof ServerLevel level) || !target.isAlive()) {
			return false;
		}
		long now = level.getGameTime();
		float max = maximum(target);
		Bar bar = BARS.computeIfAbsent(target, body -> new Bar(max));
		bar.left = Math.min(bar.left, max);
		bar.last = now;
		bar.lastBy = attacker.getUUID();
		// Andy's existing exceptions stay: skeletons and baby zombies have no poise to absorb a blow.
		float taken = target instanceof Mob && ClashPoise.of(target, attacker) <= 0 ? max : impact(attacker) * (parry ? PARRY_MULTIPLIER : 1.0F);
		bar.left = Math.max(0.0F, bar.left - taken);
		if (bar.left > 0.0F) {
			return false;
		}
		// A break fills the meter afresh, as the old hit-count poise did; brokeNow tells this blow's flinch apart.
		bar.left = max;
		bar.brokeAt = now;
		Stagger.stagger(level, target, attacker, attacker.position(), 1.0F, 0);
		FieryCombat.stun(target, STUN_TICKS);
		return true;
	}

	/** Called for every living body on the server; no HUD or other readout uses this. */
	static void tick(LivingEntity body) {
		Bar bar = BARS.get(body);
		if (bar == null) {
			return;
		}
		if (!body.isAlive() || body.isRemoved()) {
			BARS.remove(body);
			return;
		}
		float max = maximum(body);
		long now = body.level().getGameTime();
		if (now - bar.last < REGEN_DELAY) {
			return;
		}
		if (bar.left < max) {
			float rate = Math.max(REGEN_FLOOR, REGEN_PER_TICK * (1.0F - bar.left / max));
			bar.left = Math.min(max, bar.left + rate);
		} else {
			BARS.remove(body);
		}
	}
}
