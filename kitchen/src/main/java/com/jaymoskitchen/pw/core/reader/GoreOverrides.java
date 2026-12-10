package com.jaymoskitchen.pw.core.reader;

import com.jaymoskitchen.pw.combat.WeaponKind;
import java.util.Optional;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/** Stand-in for Powers' GoreOverrides in Kitchen's port: Vanilla+ has none of it. */
public final class GoreOverrides {
	private GoreOverrides() {}

	public static @Nullable Optional<WeaponKind> weapon(Item item) { return null; }
}
