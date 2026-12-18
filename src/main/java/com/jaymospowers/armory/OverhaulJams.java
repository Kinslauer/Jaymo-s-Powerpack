package com.jaymospowers.armory;

import java.lang.reflect.Method;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/**
 * The TaCZ Overhaul port's gun jams ({@code vn.taczdof.limb.Jams}), reached by reflection so Powers runs without the port
 * (Andy's gun jam picks, 2026-12-18). A modern gun jams as it wears, twice as often wet; R clears it in the kind's time.
 * NPC gunners' shots are ours (FutureGuns), so they wear and jam their guns through here.
 */
public final class OverhaulJams {
	/** On a TaCZ gun's custom data: its jam (0 none; 1 misfire, 2 failure to eject, 3 feed jam). */
	public static final String KEY = "TaCZOverhaulJam173";

	private static @Nullable Method npcShot, beginClear, clear;
	private static boolean looked;

	private OverhaulJams() {
	}

	/** The kind of jam {@code gun} has (0 none), read off the gun; either side. */
	public static int kind(ItemStack gun) {
		CustomData data = gun.isEmpty() ? null : gun.get(DataComponents.CUSTOM_DATA);
		return data == null ? 0 : data.copyTag().getIntOr(KEY, 0);
	}

	public static boolean jammed(ItemStack gun) {
		return kind(gun) != 0;
	}

	private static boolean look() {
		if (!looked) {
			looked = true;
			try {
				Class<?> jams = Class.forName("vn.taczdof.limb.Jams");
				npcShot = jams.getMethod("npcShot", LivingEntity.class, ItemStack.class);
				beginClear = jams.getMethod("beginNpcClear", LivingEntity.class, ItemStack.class);
				clear = jams.getMethod("clear", LivingEntity.class, ItemStack.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				npcShot = beginClear = clear = null;
			}
		}
		return npcShot != null;
	}

	/** An NPC's shot from {@code gun}: it wears, and may jam. Answers the kind of jam it took (0 none, or no port). */
	public static int npcShot(LivingEntity shooter, ItemStack gun) {
		if (!look()) {
			return 0;
		}
		try {
			return (int) npcShot.invoke(null, shooter, gun);
		} catch (ReflectiveOperationException | RuntimeException e) {
			npcShot = null;
			return 0;
		}
	}

	/**
	 * {@code who} starts clearing {@code gun}'s jam: those nearby see the clear move and hear it, and the "Jammed!" call goes up.
	 * Answers how long it takes (ticks; 0 if it isn't jammed or there's no port); {@link #clear} when that's up.
	 */
	public static int beginClear(LivingEntity who, ItemStack gun) {
		if (!look() || !jammed(gun)) {
			return 0;
		}
		try {
			return (int) beginClear.invoke(null, who, gun);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	/** {@code gun}'s jam cleared by {@code by} (the rack of the action). */
	public static void clear(LivingEntity by, ItemStack gun) {
		if (!look()) {
			CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putInt(KEY, 0));
			return;
		}
		try {
			clear.invoke(null, by, gun);
		} catch (ReflectiveOperationException | RuntimeException e) {
			CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putInt(KEY, 0));
		}
	}
}
