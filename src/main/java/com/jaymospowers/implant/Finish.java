package com.jaymospowers.implant;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Dege's pick (2026-12-13, "tint: yes"): a part's finish (the mod's recolouring). Brass, copper that greens with age,
 * blackened iron, or gilt. Copper is set fresh and ages a stage every {@link #AGE_DAYS} game days ({@link #aged}); a
 * refinish starts it again. The tint is drawn over the part's pale texture, on the body and on the item.
 */
public enum Finish {
	BRASS(0xD9A93A, true),
	COPPER(0xE07A4A, true),
	EXPOSED(0xB98A68, false),
	WEATHERED(0x6FA584, false),
	VERDIGRIS(0x4FB79A, false),
	BLACK_IRON(0x45454D, true),
	GILT(0xFFD455, true);

	/** Game days a copper finish takes to go a stage greener. */
	public static final int AGE_DAYS = 5;

	/** Its tint (RGB). */
	public final int colour;
	/** Whether it can be picked when refinishing (the aged coppers only come with time). */
	public final boolean pickable;

	Finish(int colour, boolean pickable) {
		this.colour = colour;
		this.pickable = pickable;
	}

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public Component label() {
		return Component.translatable("implant.jaymospowers.finish." + key());
	}

	/** What a Tinkerer uses up to refinish a part this way (a paid fitter asks coin instead). */
	public Item material() {
		return switch (this) {
			case BRASS -> Items.GOLD_NUGGET;
			case BLACK_IRON -> Items.COAL;
			case GILT -> Items.GOLD_INGOT;
			default -> Items.COPPER_INGOT;
		};
	}

	/** How copper set on {@code since} (game day) looks on {@code today}: greener every {@link #AGE_DAYS}; any other finish is itself. */
	public Finish aged(long since, long today) {
		if (this != COPPER || since < 0) {
			return this;
		}
		int stage = (int)Math.min(3, Math.max(0, (today - since) / AGE_DAYS));
		return values()[COPPER.ordinal() + stage];
	}

	public static Finish byIndex(int index) {
		return index >= 0 && index < values().length ? values()[index] : BRASS;
	}

	public static @Nullable Finish byKey(String key) {
		for (Finish finish : values()) {
			if (finish.key().equals(key)) {
				return finish;
			}
		}
		return null;
	}
}
