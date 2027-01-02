package com.jaymospowers.client.fight;

import com.jaymospowers.armory.NpcHolster;
import com.jaymospowers.fight.Shields;
import com.jaymospowers.fight.Style;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What the things in hands are ({@link Style#of}, {@link Shields#isShield}, {@link NpcHolster#holsters}), for what asks it of every body in every frame: those read it from an
 * item's name, its tags and its components each time. Each stack is asked about once a tick, so whatever changes the answer (its
 * components, an op's word, a reload) shows on the next. The render thread's own.
 */
public final class HeldKinds {
	/** A bit each for what's been asked, for a shield and for a weapon put away when it's calm; above them the style, counted from 1. */
	private static final int STYLED = 1, ASKED = 2, SHIELD = 4, HOLSTERS_ASKED = 8, HOLSTERS = 16, STYLE = 5;
	private static final Style[] STYLES = Style.values();
	private static final Reference2IntOpenHashMap<ItemStack> KNOWN = new Reference2IntOpenHashMap<>();

	private HeldKinds() {
	}

	static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(client -> KNOWN.clear());
	}

	/** {@link Style#of}. */
	static @Nullable Style style(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		int known = KNOWN.getInt(stack);
		if ((known & STYLED) == 0) {
			Style style = Style.of(stack);
			known |= STYLED | (style == null ? 0 : style.ordinal() + 1) << STYLE;
			KNOWN.put(stack, known);
		}
		int style = known >> STYLE;
		return style == 0 ? null : STYLES[style - 1];
	}

	/** {@link com.jaymospowers.fight.Swing#fights}. */
	static boolean fights(ItemStack stack) {
		return style(stack) != null;
	}

	/** {@link Shields#isShield}. */
	static boolean shield(@Nullable ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		int known = KNOWN.getInt(stack);
		if ((known & ASKED) == 0) {
			known |= Shields.isShield(stack) ? ASKED | SHIELD : ASKED;
			KNOWN.put(stack, known);
		}
		return (known & SHIELD) != 0;
	}

	/** {@link NpcHolster#holsters} of what {@code mob} has in a hand. */
	public static boolean holsters(LivingEntity mob, ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		int known = KNOWN.getInt(stack);
		if ((known & HOLSTERS_ASKED) == 0) {
			known |= NpcHolster.holsters(mob, stack) ? HOLSTERS_ASKED | HOLSTERS : HOLSTERS_ASKED;
			KNOWN.put(stack, known);
		}
		return (known & HOLSTERS) != 0;
	}
}
