package com.jaymospowers.armory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/**
 * A TaCZ reload hurried along. Kingdoms works out how many times as fast a body reloads the gun in hand (a Marksman's
 * practice, the Ranger's harness, Speed Load's all-at-once; slower for someone short of what the gun asks) and writes it on the gun ({@link #KEY}) as the reload starts. TaCZ times a reload from the moment it began, so
 * on the server the start is moved a little every tick ({@code TaczReloadPaceMixin}) and the rounds go in that much sooner
 * (or later); on the shooter's screen the gun's animations run that much faster (or slower) while the reload lasts
 * ({@code TaczReloadAnimPaceMixin}), so the hands keep up with the gun. Nothing of TaCZ is compiled against.
 */
public final class TaczReloadPace {
	/** On a TaCZ gun's custom data: how many times as fast its reload goes (none: as TaCZ has it). */
	public static final String KEY = "JaymoReloadPace";
	/**
	 * On a TaCZ gun's custom data, for a second after a Gunslinger draws it: what the time it takes to come up to the eye is
	 * multiplied by (Kingdoms writes it and takes it off again; {@code TaczAimHasteMixin} and its client twin read it).
	 */
	public static final String AIM_KEY = "JaymoAimHaste";
	/** A tick, in the milliseconds TaCZ times a reload by. */
	private static final long TICK_MS = 50L;

	private static @Nullable Field data, stateType, stamp;
	private static @Nullable Method reloading;
	private static boolean looked, broken;

	private TaczReloadPace() {
	}

	/** How many times as fast a reload of {@code gun} goes (1: as TaCZ has it). */
	public static float pace(ItemStack gun) {
		if (!TaczGuns.LOADED || gun.isEmpty() || !"tacz".equals(BuiltInRegistries.ITEM.getKey(gun.getItem()).getNamespace())) {
			return 1.0F;
		}
		CustomData custom = gun.get(DataComponents.CUSTOM_DATA);
		if (custom == null) {
			return 1.0F;
		}
		// (Kingdoms' pace for the body reloading it, times the gun's own: a repeater's, TaczRepeaters)
		net.minecraft.nbt.CompoundTag tag = custom.copyTag();
		return Math.max(0.25F, tag.getFloatOr(KEY, 1.0F) * tag.getFloatOr(TaczRepeaters.PACE_KEY, 1.0F));
	}

	/** The time {@code gun} takes to come up to the eye ({@code time}, as its gunpack has it), as its holder brings it up now. */
	public static float aimTime(ItemStack gun, float time) {
		if (!TaczGuns.LOADED || gun.isEmpty() || !"tacz".equals(BuiltInRegistries.ITEM.getKey(gun.getItem()).getNamespace())) {
			return time;
		}
		CustomData custom = gun.get(DataComponents.CUSTOM_DATA);
		float haste = custom == null ? 1.0F : custom.copyTag().getFloatOr(AIM_KEY, 1.0F);
		return haste > 0.0F && haste < 1.0F ? time * haste : time;
	}

	/**
	 * From {@code TaczReloadPaceMixin}, every tick TaCZ looks over {@code shooter}'s reload ({@code reload} is its
	 * LivingEntityReload): while one is under way with a hurried (or slowed) gun in hand, its start is moved by the time
	 * gained (or lost).
	 */
	public static void hurry(Object reload, LivingEntity shooter) {
		float pace = pace(shooter.getMainHandItem());
		if (pace == 1.0F || broken) {
			return;
		}
		try {
			if (!looked) {
				looked = true;
				data = reload.getClass().getDeclaredField("data");
				data.setAccessible(true);
				Class<?> holder = data.getType();
				stateType = holder.getField("reloadStateType");
				stamp = holder.getField("reloadTimestamp");
				reloading = stateType.getType().getMethod("isReloading");
			}
			if (data == null || stateType == null || stamp == null || reloading == null) {
				return;
			}
			Object held = data.get(reload);
			Object state = held == null ? null : stateType.get(held);
			if (state == null || !Boolean.TRUE.equals(reloading.invoke(state))) {
				return;
			}
			long at = stamp.getLong(held);
			if (at > 0L) {
				stamp.setLong(held, at - Math.round(TICK_MS * (pace - 1.0F)));
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			broken = true;
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't hurry a TaCZ reload: {}", e.toString());
		}
	}
}
