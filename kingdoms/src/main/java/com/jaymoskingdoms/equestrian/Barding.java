package com.jaymoskingdoms.equestrian;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Hunter's Road, patch 8, "E5": the two barding sets of the hunt. They work on the body slot of any horse, ours or Icy's
 * Better Horses' (which is in whole and owns ordinary horses: nothing here asks whether Kingdoms' own horse rules
 * {@link Equestrian#covered cover} the horse, it reads the slot).
 * <ul>
 * <li><b>Snow barding</b>: the horse is {@link #SNOW_SPEED} faster in snow (standing in or on snow, snow layers, a snow block or
 * powder snow) and walks on powder snow ({@code PowderSnowMixin}).</li>
 * <li><b>Knight's barding</b>: an arrow that strikes the horse does {@link #ARROW_TAKEN} of its damage, a blast
 * {@link #BLAST_TAKEN} ({@code HorseBardingMixin}).</li>
 * </ul>
 */
public final class Barding {
	// ---- tuning ----
	/** The share of walking speed a snow-barded horse gains in snow (multiplied). */
	public static final double SNOW_SPEED = 0.25;
	/** The share of damage a knight-barded horse takes from an arrow, and from a blast. */
	public static final float ARROW_TAKEN = 0.5F, BLAST_TAKEN = 0.5F;
	/** How often (ticks) a barded horse's footing is checked. */
	public static final int CHECK_TICKS = 10;
	private static final Identifier SNOW_ID = JaymosKingdoms.id("snow_barding_speed");

	private Barding() {
	}

	private static boolean wears(Entity e, Item barding) {
		return barding != null && e instanceof AbstractHorse horse && horse.getItemBySlot(EquipmentSlot.BODY).is(barding);
	}

	/** Whether {@code e} is a horse in snow barding (it walks on powder snow). */
	public static boolean snowShod(Entity e) {
		return wears(e, Tackroom.SNOW_BARDING);
	}

	private static boolean snowy(BlockState state) {
		return state.is(BlockTags.SNOW);
	}

	/** Called every {@link #CHECK_TICKS} on a horse (server): the speed of snow barding goes on in snow and off out of it. */
	public static void tick(AbstractHorse horse) {
		AttributeInstance speed = horse.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		boolean in = false;
		if (snowShod(horse)) {
			BlockPos feet = horse.blockPosition();
			in = snowy(horse.level().getBlockState(feet)) || snowy(horse.level().getBlockState(feet.below()));
		}
		boolean has = speed.hasModifier(SNOW_ID);
		if (in && !has) {
			speed.addTransientModifier(new AttributeModifier(SNOW_ID, SNOW_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (!in && has) {
			speed.removeModifier(SNOW_ID);
		}
	}

	/** What a blow of {@code amount} on {@code horse} becomes: a knight-barded horse takes less from an arrow or a blast. */
	public static float incoming(AbstractHorse horse, DamageSource source, float amount) {
		if (!wears(horse, Tackroom.KNIGHT_BARDING)) {
			return amount;
		}
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			return amount * BLAST_TAKEN;
		}
		return source.getDirectEntity() instanceof AbstractArrow ? amount * ARROW_TAKEN : amount;
	}
}
