package com.jaymospowers.armory;

import com.jaymospowers.alchemy.oil.OilKind;
import com.jaymospowers.alchemy.oil.Oils;
import java.util.function.Predicate;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The crossbow's bolts (Hunter's Road, patch 8, "E2" and "T-C4"). Andy: "remap the functionality onto our heavy crossbow."
 * The five kinds of the Conjunction of the Spheres' crossbow ammunition (after its {@code BoltItem} and bolt projectiles,
 * MIT, by Tenebris Mors; its names, art and sounds are not used) load into the heavy crossbow and the plain one, never a bow
 * ({@link com.jaymospowers.mixin.CrossbowBoltsMixin}), and each flies as its own projectile ({@link BoltProjectile}) that is picked
 * up like an arrow:
 * <ul>
 * <li><b>Bolt</b>: plain, a little harder than an arrow.</li>
 * <li><b>Blunt</b>: a stone knob that shoves its target back, and chips bone off a skeleton.</li>
 * <li><b>Piercing</b>: goes through {@link #PIERCING_BODIES} bodies, and as many more as the crossbow's Piercing level.</li>
 * <li><b>Exploding</b>: a small blast where it lands, and the bolt is spent.</li>
 * <li><b>Broadhead</b>: opens a bleeding cut (the bloodless, skeletons among them, don't bleed).</li>
 * </ul>
 * Each has an oiled twin: a stack of bolts dipped in a placed oil pot ({@link #dip}) carries that oil into the first wound it makes,
 * the way an oiled blade does ({@link BoltProjectile}). Made at the Fletching Station (the fletching table) and sold by fletchers.
 */
public final class Bolts {
	// ---- tuning ----
	/** Each kind's base damage (a plain arrow's is 2; the speed of the shot multiplies it). */
	static final double PLAIN_DAMAGE = 2.6, BLUNT_DAMAGE = 2.8, PIERCING_DAMAGE = 2.4, EXPLODING_DAMAGE = 2.0, BROADHEAD_DAMAGE = 2.5;
	/** A piercing bolt's extra bodies (the crossbow's Piercing adds its own). */
	public static final int PIERCING_BODIES = 2;
	/** A blunt bolt: how hard it shoves (a blow's worth of speed), and the harm it adds to bone. */
	static final double BLUNT_SHOVE = 0.9;
	static final float BLUNT_BONE_EXTRA = 3.0F;
	/** An exploding bolt's blast radius. */
	static final float BLAST_POWER = 1.3F;
	/** Bolts one measure of a pot's oil coats. */
	public static final int BOLTS_PER_MEASURE = 8;

	/** The five kinds, with the id of the plain bolt of each (the oiled one adds {@code _oiled}). */
	public enum Kind {
		PLAIN("bolt", PLAIN_DAMAGE), BLUNT("blunt_bolt", BLUNT_DAMAGE), PIERCING("piercing_bolt", PIERCING_DAMAGE),
		EXPLODING("exploding_bolt", EXPLODING_DAMAGE), BROADHEAD("broadhead_bolt", BROADHEAD_DAMAGE);

		public final String id;
		public final double damage;
		public Item plain, oiled;

		Kind(String id, double damage) {
			this.id = id;
			this.damage = damage;
		}

		/** The bolt of this kind, with or without oil on it. */
		public Item item(boolean oil) {
			return oil ? this.oiled : this.plain;
		}
	}

	/** Whether a stack is a bolt of any kind, oiled or not. */
	public static final Predicate<ItemStack> IS_BOLT = stack -> stack.getItem() instanceof BoltItem;

	private Bolts() {
	}

	static void init() {
		for (Kind kind : Kind.values()) {
			kind.plain = Armory.item(kind.id, p -> new BoltItem(p, kind, false), p -> p);
			kind.oiled = Armory.item(kind.id + "_oiled", p -> new BoltItem(p, kind, true), p -> p);
		}
	}

	/** What kind of bolt {@code stack} is, or null. */
	public static @Nullable Kind kind(ItemStack stack) {
		return stack.getItem() instanceof BoltItem bolt ? bolt.kind : null;
	}

	/**
	 * Dips up to {@link #BOLTS_PER_MEASURE} plain bolts of {@code stack} in an oil of {@code oil} at {@code tier} (the grade the pot
	 * holds): they leave the stack and come back as oiled bolts of the same kind, each carrying the oil for one wound. Returns the
	 * oiled bolts, or an empty stack if {@code stack} is not a plain bolt or the oil does not go on a blade (a blade oil or an
	 * effect oil, which a bolt's wound takes the same way).
	 */
	public static ItemStack dip(ItemStack stack, OilKind oil, int tier) {
		if (!(stack.getItem() instanceof BoltItem bolt) || bolt.oiled || !oil.forBlades() || stack.isEmpty()) {
			return ItemStack.EMPTY;
		}
		int n = Math.min(stack.getCount(), BOLTS_PER_MEASURE);
		ItemStack out = new ItemStack(bolt.kind.oiled, n);
		out.set(Oils.OILED, new Oils.Oiled(oil.id, Math.max(1, Math.min(3, tier)), 1));
		stack.shrink(n);
		return out;
	}

	/** The plain bolt of an oiled one: what is left when its oil is spent. */
	static ItemStack dried(ItemStack stack) {
		Kind kind = kind(stack);
		return kind == null ? stack : new ItemStack(kind.plain, stack.getCount());
	}
}
