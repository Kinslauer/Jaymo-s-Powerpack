package com.jaymoskitchen.pw.baubles;

import java.util.List;
import net.minecraft.world.item.Item;

/** Stand-in for Powers' bauble item: a plain item in Kitchen ({@link Baubles#wears}). */
public class BaubleItem extends Item {
	public BaubleItem(Properties properties, Baubles.Kind kind, List<?> bonuses) {
		super(properties);
	}
}
