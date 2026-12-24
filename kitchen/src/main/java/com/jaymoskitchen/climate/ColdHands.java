package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * What freezing does to a body beyond the shiver (Andy's Cold Sweat picks, 2026-12-24; Cold Sweat's freezing effects, by
 * Mikul, written afresh on our body heat). From {@link BodyHeat#FREEZING} down, by how deep the cold goes
 * ({@link #depth}: {@link #START} at freezing, 1 at the coldest):
 * <ul>
 * <li>Cold hands: you mine up to {@link #MINING} and swing up to {@link #SWING} slower.</li>
 * <li>Weak footing: blows knock you back up to {@link #KNOCKBACK} further ({@code ColdKnockbackMixin}).</li>
 * <li>Iced hearts: up to {@link #ICED_HEARTS} of your health bar is drawn as ice ({@code FrozenHeartsMixin} on the
 * client), and your meals heal you up to {@link #HEALING} slower ({@link com.jaymoskitchen.stomach.Stomach}).</li>
 * </ul>
 * Each second, from {@link BodyHeat#second}; out of the cold the modifiers come off at once.
 */
public final class ColdHands {
	/** How deep the cold is just at freezing, as a share (so it is felt at once), rising to 1 at the coldest. */
	static final float START = 0.4F;
	/** At the deepest cold: mining and swing speed lost, extra knockback taken, healing lost, share of the hearts iced. */
	static final float MINING = 0.4F, SWING = 0.2F, KNOCKBACK = 0.5F, HEALING = 0.7F;
	public static final float ICED_HEARTS = 0.5F;
	static final Identifier MINING_ID = JaymosKitchen.id("cold_hands_mining"), SWING_ID = JaymosKitchen.id("cold_hands_swing");

	private ColdHands() {
	}

	/** How deep in the cold a body heat of {@code body} is: 0 above freezing, {@link #START} at it, 1 at the coldest. */
	public static float depth(float body) {
		if (body > BodyHeat.FREEZING) {
			return 0.0F;
		}
		return START + (1.0F - START) * Mth.clamp((BodyHeat.FREEZING - body) / (BodyHeat.FREEZING - BodyHeat.MIN), 0.0F, 1.0F);
	}

	static void second(ServerPlayer player, float body) {
		float depth = depth(body);
		slow(player, Attributes.BLOCK_BREAK_SPEED, MINING_ID, depth * MINING);
		slow(player, Attributes.ATTACK_SPEED, SWING_ID, depth * SWING);
	}

	private static void slow(ServerPlayer player, Holder<Attribute> attribute, Identifier id, float share) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (share > 0.0F) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, -share, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (instance.hasModifier(id)) {
			instance.removeModifier(id);
		}
	}

	/** How much further a blow throws {@code entity}: 1 unless a player freezing. */
	public static double knockback(LivingEntity entity) {
		if (!(entity instanceof Player player) || player.level().isClientSide()) {
			return 1.0;
		}
		return 1.0 + depth(BodyHeat.body(player)) * KNOCKBACK;
	}

	/** What share of your meals' healing reaches {@code player}: 1 unless freezing. */
	public static float healing(Player player) {
		return 1.0F - depth(BodyHeat.body(player)) * HEALING;
	}
}
