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

	/**
	 * A reload's share of its usual speed (Andy, 2026-12-31): lying down with a long gun loaded with a ramrod, it's "hand over hand
	 * passed so you can reach the ramrod, tip it over and reload all while prone. taking the most time, so you should probably stand
	 * to reload"; with a pistol in each hand, "the other hand should sheathe the weapon, and then be used on the ramrod and frizzen,
	 * same for the other pistol, so reloads take longer". The drills' lengths follow these ({@code tools/gen_tacz_flintlocks.py}:
	 * PRONE_PACE, TWIN_PACE).
	 */
	public static final float PRONE = 0.42F, TWIN = 0.72F;
	/** Our long guns loaded with a ramrod, and how long that takes standing (seconds, as in their gunpack data). */
	private static final java.util.Map<String, Float> RAMROD = java.util.Map.of("musket", 3.2F, "blunderbuss", 3.0F, "musketoon", 7.0F,
		"handgonne", 6.0F, "arquebus", 4.0F);
	/** The share each shooter's reload under way goes at, set as it began: getting up half way changes nothing. */
	private static final java.util.Map<LivingEntity, Float> STANCE = new java.util.WeakHashMap<>();

	private static float standing(ItemStack gun) {
		String name = TaczGuns.LOADED ? TaczGuns.flintlockName(gun) : null;
		return name == null ? 0.0F : RAMROD.getOrDefault(name.startsWith("musket_bayonet") ? "musket" : name, 0.0F);
	}

	/** Whether {@code who} lies down with one of our ramrod-loaded long guns in the main hand. */
	public static boolean ramrodLyingDown(LivingEntity who) {
		return who instanceof net.minecraft.world.entity.player.Player && who.isVisuallySwimming() && !who.isInWater() && standing(who.getMainHandItem()) > 0.0F;
	}

	/** How long (seconds) {@code who}, lying down with a ramrod-loaded long gun, takes to reload it. */
	public static float lyingSeconds(LivingEntity who) {
		ItemStack gun = who.getMainHandItem();
		return standing(gun) / (PRONE * pace(gun));
	}

	/** The share of its usual speed a reload {@code who} begins now goes at. */
	public static float stance(LivingEntity who) {
		return !(who instanceof net.minecraft.world.entity.player.Player) ? 1.0F
			: TwinGuns.brace(who.getMainHandItem(), who.getOffhandItem()) ? TWIN : ramrodLyingDown(who) ? PRONE : 1.0F;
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
		if (broken || pace == 1.0F && !STANCE.containsKey(shooter) && stance(shooter) == 1.0F) {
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
				STANCE.remove(shooter);
				return;
			}
			pace *= STANCE.computeIfAbsent(shooter, TaczReloadPace::stance);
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
