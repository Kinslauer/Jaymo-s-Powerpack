package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Armory;
import com.jaymospowers.boxing.BoxingGear;
import com.jaymospowers.core.TwoHanded;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Being armed: what both sides agree a held weapon is, for the body's side of swordplay (the client's {@code ArmedPose}
 * and {@code ParryPose}, the mid-air flip in {@link com.jaymospowers.stamina.Dodge}).
 * <p>
 * Andy picked these from Star Wars: Galaxy in a Cube (All Rights Reserved, 1.20.1 only), which changes the whole body
 * the moment a blade is in the hand. Nothing of it is copied: the idea is its, the poses, names and code are ours.
 * <ul>
 * <li>{@link #kind}: a weapon in the hand is a one-handed blade, a two-handed one, or a polearm. Tools you dig with
 * (picks, shovels, hoes) and gear worn on the fists aren't weapons here.</li>
 * <li>{@link #MET}: the last blow a body's weapon guard met, and on which line (high, low, hanging, across), for everyone to
 * see the guard move to it. Set from {@link ClashFx#met}, so players' guards, parries and fighters' parries all show.
 * Since Andy's pick p2 (2026-12-22) the line and the turn are read off the blow's swing path ({@link SwingPaths}), so a
 * blocked slant looks blocked.</li>
 * </ul>
 */
public final class Armed {
	// ===== the knobs ================================================================================================
	/** A blow from above this share of the defender's height is met high; from below this share, low. */
	static final double HIGH_ABOVE = 1.15, LOW_BELOW = 0.5;
	/** Words in an item's id that make it a polearm. */
	static final Set<String> POLE_WORDS = Set.of("spear", "halberd", "glaive", "twinblade", "pike", "lance", "staff", "quarterstaff", "javelin",
		"trident", "naginata", "scythe", "poleaxe", "partisan", "bardiche", "corbin", "polehammer", "pitchfork");
	// ================================================================================================================

	/**
	 * Whether {@code body} stands in the drawn, crouched sword stance (a weapon in the main hand, sneaking): the stance
	 * villagers and guards read as a threat. Kingdoms asks this by name ({@code PowersCompat.threatening}); the same
	 * answer on both sides.
	 */
	public static boolean threatening(LivingEntity body) {
		return body.isShiftKeyDown() && kind(body.getMainHandItem()) != null;
	}

	/** How a weapon is carried. */
	public enum Kind {
		ONE_HAND, TWO_HAND, POLE
	}

	/** The lines a guard meets a blow on; {@link #ACROSS}: the plain guard across the body, turned to the blade. */
	public static final int HIGH = 0, LOW = 1, HANGING = 2, ACROSS = 3;

	/**
	 * The last blow met: when (game time), on which line, whether it was parried (not only blocked), and where the blade came
	 * in on the defender's own clock (degrees: 0 above, 90 their right, 180 below, 270 their left; NaN: straight in, or
	 * not known), so the guard turns to it (Andy's pick p2, 2026-12-22).
	 */
	public record Met(long time, int line, boolean parried, float angle) {
		public static final StreamCodec<ByteBuf, Met> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Met::time,
			ByteBufCodecs.VAR_INT, Met::line,
			ByteBufCodecs.BOOL, Met::parried,
			ByteBufCodecs.FLOAT, Met::angle,
			Met::new);
	}

	/** On a body whose weapon guard has met a blow; synced to everyone. Not saved. */
	public static final AttachmentType<Met> MET = AttachmentRegistry.create(JaymosPowers.id("guard_met"),
		builder -> builder.syncWith(Met.CODEC, AttachmentSyncPredicate.all()));

	/** The special cuts a body can be drawn making ({@code ArmedPose}): the Wheel Cut, the Figure Eight, a hurled blade, both blades together, the Mill Charge. */
	public static final int CUT_WHEEL = 0, CUT_EIGHT = 1, CUT_HURL = 2, CUT_BOTH = 3, CUT_MILL = 4;

	/** A special cut under way: when it began (game time), which, and how long its pose lasts (ticks). */
	public record Cut(long start, int kind, int ticks) {
		public static final StreamCodec<ByteBuf, Cut> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Cut::start,
			ByteBufCodecs.VAR_INT, Cut::kind,
			ByteBufCodecs.VAR_INT, Cut::ticks,
			Cut::new);
	}

	/** On a body making a special cut; synced to everyone. Not saved. */
	public static final AttachmentType<Cut> CUT = AttachmentRegistry.create(JaymosPowers.id("special_cut"),
		builder -> builder.syncWith(Cut.CODEC, AttachmentSyncPredicate.all()));

	/**
	 * {@code body} is drawn making the special cut {@code kind} for {@code ticks}, as if it had begun {@code skip} ticks
	 * ago (a cut whose wind-up was skipped goes straight to its blow). Kingdoms' blade forms call this by name.
	 */
	public static void cut(LivingEntity body, int kind, int ticks, int skip) {
		body.setAttached(CUT, new Cut(body.level().getGameTime() - skip, kind, ticks));
	}

	/** {@code body}'s special cut is over (stopped short, or interrupted). */
	public static void endCut(LivingEntity body) {
		if (body.getAttached(CUT) != null) {
			body.removeAttached(CUT);
		}
	}

	private static final boolean BETTER_COMBAT = FabricLoader.getInstance().isModLoaded("bettercombat");

	private Armed() {
	}

	/** Whether {@code body} has a one-handed weapon in each hand, neither a flail (the same answer on both sides; {@link DualWield}). */
	public static boolean dual(LivingEntity body) {
		return DualWield.pair(body);
	}

	/** How {@code stack} is carried as a weapon, or null if it isn't one. The same answer on both sides. */
	public static @Nullable Kind kind(ItemStack stack) {
		if (stack.isEmpty() || !stack.has(DataComponents.WEAPON) || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
			return null;
		}
		if (Armory.FANG_GAUNTLETS != null && stack.is(Armory.FANG_GAUNTLETS) || BoxingGear.wornIndex(stack) >= 0) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
		for (String word : path.split("[_./]")) {
			if (POLE_WORDS.contains(word)) {
				return Kind.POLE;
			}
		}
		return BETTER_COMBAT && TwoHanded.is(stack) ? Kind.TWO_HAND : Kind.ONE_HAND;
	}

	/**
	 * {@code defender}'s guard, held in {@code guard}, met a blow from {@code attacker} (null: an arrow) come from
	 * {@code from}. Only a weapon's guard takes a line; a shield is simply held.
	 */
	static void met(LivingEntity defender, ItemStack guard, @Nullable LivingEntity attacker, @Nullable Vec3 from, boolean parried) {
		if (!guard.has(DataComponents.WEAPON)) {
			return;
		}
		long now = defender.level().getGameTime();
		if (attacker != null) {
			// (Andy's pick p2, 2026-12-22) the guard goes to where the blade really came in: its swing's path (SwingPaths),
			// seen from the front, so their right is the defender's left
			SwingPaths.Path path = SwingPaths.current(attacker, GuardStances.against(defender, attacker));
			if (path.thrust()) {
				defender.setAttached(MET, new Met(now, ACROSS, parried, Float.NaN));
				return;
			}
			float angle = (360.0F - path.from()) % 360.0F;
			int line;
			if (path.line() == GuardStances.HIGH) {
				line = HIGH;
			} else if (path.line() == GuardStances.LOW) {
				line = LOW;
			} else {
				// a cut at the middle: on the weapon hand's side the guard turns across to it, on the other it hangs over to it
				boolean toRight = angle > 0.0F && angle < 180.0F;
				line = toRight == (defender.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) ? ACROSS : HANGING;
			}
			defender.setAttached(MET, new Met(now, line, parried, angle));
			return;
		}
		// (an arrow: judge by where it came from)
		double y = from != null ? from.y : defender.getEyeY();
		double rel = y - defender.getY();
		double height = defender.getBbHeight();
		Met last = defender.getAttached(MET);
		int line = rel > height * HIGH_ABOVE ? HIGH : rel < height * LOW_BELOW ? LOW : last != null && last.line() == HIGH ? HANGING : HIGH;
		defender.setAttached(MET, new Met(now, line, parried, Float.NaN));
	}
}
