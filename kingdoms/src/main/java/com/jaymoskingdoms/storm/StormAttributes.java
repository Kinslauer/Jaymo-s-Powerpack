package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/**
 * The shock chance, {@code jaymoskingdoms:shock_chance}, laid out like Spell Power's critical chance: base 100, a value of
 * 108 is an 8% chance. Every player carries it ({@code mixin.PlayerShockChanceMixin}); gear that raises it multiplies the
 * base, so 0.02 reads "+2%". Ported from Stormcaller's StormcallerAttributes (MIT, Drehverschluss).
 * <p>
 * Kept apart from {@link StormShock}: the player's attributes are built early, and loading this class then registers the
 * attribute and nothing else.
 */
public final class StormAttributes {
	public static final Holder<Attribute> SHOCK_CHANCE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, JaymosKingdoms.id("shock_chance"),
		new RangedAttribute("attribute.name.jaymoskingdoms.shock_chance", 100.0, 100.0, 1000.0).setSyncable(true));

	private StormAttributes() {
	}

	/** {@code entity}'s shock chance as a share (0.08 is 8%); 0 for whatever doesn't carry it. */
	public static double shockChance(LivingEntity entity) {
		AttributeInstance instance = entity.getAttribute(SHOCK_CHANCE);
		return instance == null ? 0.0 : Math.max(0.0, instance.getValue() / 100.0 - 1.0);
	}
}
