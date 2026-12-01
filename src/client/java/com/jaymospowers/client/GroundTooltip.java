package com.jaymospowers.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Interactic Renewed writes the whole tooltip of an item on the ground under the crosshair, and the pack's are long.
 * There it's the name and at most {@link #LINES} lines of what follows, stopping at the first blank line (where the
 * attack and armour numbers and other sections begin). Inventory tooltips are untouched. Interactic asks its
 * "full tooltip" option right before it builds one ({@code InteracticConfigMixin}); the next tooltip built
 * ({@code GroundTooltipItemStackMixin}) is that one.
 */
public final class GroundTooltip {
	/** The most lines shown under the name. */
	public static final int LINES = 2;

	private static boolean next;

	private GroundTooltip() {
	}

	/** The next tooltip built is an item's on the ground. */
	public static void expect() {
		next = Minecraft.getInstance().isSameThread();
	}

	/** {@code lines} cut short if they're for an item on the ground, else as they are. */
	public static List<Component> shorten(List<Component> lines) {
		if (!next || !Minecraft.getInstance().isSameThread()) {
			return lines;
		}
		next = false;
		List<Component> shown = new ArrayList<>(LINES + 1);
		for (Component line : lines) {
			if (shown.size() > LINES || line.getString().isBlank()) {
				break;
			}
			shown.add(line);
		}
		return shown;
	}
}
