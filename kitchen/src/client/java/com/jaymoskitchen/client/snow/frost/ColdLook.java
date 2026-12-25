package com.jaymoskitchen.client.snow.frost;

import com.jaymoskitchen.snow.SnowHooks;
import net.minecraft.world.entity.LivingEntity;

/**
 * How much ice and how much snow is drawn on a body (0 to 1 each). Snow thrown at someone, and powder snow, draw both, the
 * snow over the ice; Cryo's Frostbite ({@link SnowHooks#ICE}) draws ice alone.
 */
public record ColdLook(float ice, float snow) {
	public static ColdLook of(LivingEntity body, FrostClient.Shown shown) {
		float ladder = shown == null ? 0.0F : Math.min(1.0F, shown.body() / 6.0F);
		float bitten = body.getAttachedOrElse(SnowHooks.ICE, 0) / (float) SnowHooks.MOST_ICE;
		float frozen = body.getPercentFrozen();
		return bitten > 0.0F ? new ColdLook(Math.max(bitten, Math.max(ladder, frozen)), ladder)
			: new ColdLook(Math.max(ladder, frozen), Math.max(ladder, frozen));
	}

	/** The colder of the two. */
	public float most() {
		return Math.max(this.ice, this.snow);
	}
}
