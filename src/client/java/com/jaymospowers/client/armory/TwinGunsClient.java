package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.FlintlockString;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.armory.TwinGuns;
import com.jaymospowers.power.arsenal.ArsenalFlintlock;
import java.lang.reflect.Method;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A pistol in each hand, on your side ({@link TwinGuns}): your shots take turns, right hand then left. TaCZ's shot is let
 * through for the main hand's ({@code client/mixin/tacz/TaczTwinShootMixin}); on the off hand's turn it's asked of the
 * server instead, with the off gun's own shot sound here and its own rate of fire (TaCZ's main-hand cooldown doesn't hold
 * it back). An empty one's turn goes to the other.
 * <p>
 * R reloads both ({@code client/mixin/tacz/TaczTwinReloadMixin}): the main hand's the usual way, then the two trade hands
 * and the other is reloaded the usual way too; with the main one already full, R goes straight to the other. The Void
 * Flintlock loads itself, so it's never traded in for that, nor are the flintlocks, which load themselves in the off hand
 * ({@code armory/DualFlintlocks}).
 * <p>
 * In first person TaCZ draws the main hand's pistol, and {@link TwinGunsView} the other.
 */
public final class TwinGunsClient {
	/** The off hand fires next (after a main-hand shot). */
	private static boolean offNext;
	/** When (ms) the off hand's pistol can fire again. */
	private static long offReady;
	/** R was pressed with both pistols short: once the main one's reloaded, the other is. */
	private static boolean chain;
	/** Ticks left to reload the pistol that's just come into the main hand (after a trade of hands). */
	private static int pending;

	private static boolean looked;
	private static @Nullable Method clientIndex, display, playShootSound, rpm, igunOf, fireMode, operatorOf, reloadState, stateType,
		isReloading, drawCoolDown, clientOperatorOf, clientReload;
	private static @Nullable Class<?> shootResult;

	private TwinGunsClient() {
	}

	public static void init() {
		if (!TaczGuns.LOADED) {
			return;
		}
		look();
		TwinGuns.clientIndex = id -> {
			try {
				return clientIndex == null ? Optional.empty() : (Optional<?>) clientIndex.invoke(null, id);
			} catch (ReflectiveOperationException | RuntimeException e) {
				return Optional.empty();
			}
		};
		ClientTickEvents.END_CLIENT_TICK.register(TwinGunsClient::tick);
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
			clientIndex = api.getMethod("getClientGunIndex", Identifier.class);
			display = api.getMethod("getGunDisplay", ItemStack.class);
			Class<?> gunData = Class.forName("com.tacz.guns.resource.pojo.data.gun.GunData");
			Class<?> displayInstance = Class.forName("com.tacz.guns.client.resource.GunDisplayInstance");
			playShootSound = Class.forName("com.tacz.guns.client.sound.SoundPlayManager").getMethod("playShootSound", LivingEntity.class, displayInstance, gunData);
			Class<?> mode = Class.forName("com.tacz.guns.api.item.gun.FireMode");
			rpm = gunData.getMethod("getRoundsPerMinute", mode);
			Class<?> igun = Class.forName("com.tacz.guns.api.item.IGun");
			igunOf = igun.getMethod("getIGunOrNull", ItemStack.class);
			fireMode = igun.getMethod("getFireMode", ItemStack.class);
			Class<?> operator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
			operatorOf = operator.getMethod("fromLivingEntity", LivingEntity.class);
			reloadState = operator.getMethod("getSynReloadState");
			drawCoolDown = operator.getMethod("getSynDrawCoolDown");
			stateType = Class.forName("com.tacz.guns.api.entity.ReloadState").getMethod("getStateType");
			isReloading = Class.forName("com.tacz.guns.api.entity.ReloadState$StateType").getMethod("isReloading");
			Class<?> clientOperator = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
			clientOperatorOf = clientOperator.getMethod("fromLocalPlayer", LocalPlayer.class);
			clientReload = clientOperator.getMethod("reload");
			shootResult = Class.forName("com.tacz.guns.api.entity.ShootResult");
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't reach TaCZ for pistols in both hands (client): {}", e.toString());
		}
	}

	/** TaCZ's ShootResult called {@code name}, or null. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static @Nullable Object result(String name) {
		try {
			return shootResult == null ? null : Enum.valueOf((Class) shootResult, name);
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** Whether TaCZ has {@code player} reloading or drawing now. */
	private static boolean busy(LocalPlayer player) {
		try {
			Object operator = operatorOf.invoke(null, player);
			Object type = stateType.invoke(reloadState.invoke(operator));
			return Boolean.TRUE.equals(isReloading.invoke(type)) || (long) drawCoolDown.invoke(operator) > 0L;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static boolean loaded(ItemStack gun) {
		return TaczGuns.ammo(gun) > 0;
	}

	/**
	 * TaCZ's shot asked for on your side: null to let TaCZ fire the main hand's, else the result of the off hand's turn
	 * (asked of the server here).
	 */
	public static @Nullable Object shooting(LocalPlayer player) {
		if (!TwinGuns.brace(player) || player.getAttached(FlintlockString.STRING) != null) {
			// (the four-pistol string brings the off hand's over itself)
			return null;
		}
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		// a jammed gun doesn't take its turn (the other fires) until R clears it
		if (!loaded(off) || com.jaymospowers.armory.OverhaulJams.jammed(off) || !offNext && loaded(main) && !com.jaymospowers.armory.OverhaulJams.jammed(main)
			|| busy(player)) {
			return null;
		}
		long now = System.currentTimeMillis();
		if (now < offReady) {
			return result("COOL_DOWN");
		}
		ClientPlayNetworking.send(new TwinGuns.Shot());
		offReady = now + interval(off);
		offNext = false;
		sound(player, off);
		TwinGunsView.fired();
		return result("SUCCESS");
	}

	/** TaCZ's shot on your side came back {@code result}: after a main-hand shot it's the off hand's turn. */
	public static void shot(LocalPlayer player, @Nullable Object result) {
		if (result != null && "SUCCESS".equals(String.valueOf(result)) && TwinGuns.brace(player)) {
			offNext = true;
		}
	}

	/** The off gun's time between shots (ms), from its rounds a minute. */
	private static long interval(ItemStack gun) {
		try {
			Object data = gunData(gun);
			Object mode = fireMode.invoke(igunOf.invoke(null, gun), gun);
			int perMinute = data == null ? 0 : (int) rpm.invoke(data, mode);
			return perMinute <= 0 ? 300L : 60_000L / perMinute;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 300L;
		}
	}

	private static @Nullable Object gunData(ItemStack gun) {
		try {
			Identifier id = Identifier.tryParse(TaczGuns.gunId(gun));
			Optional<?> index = id == null ? Optional.empty() : (Optional<?>) clientIndex.invoke(null, id);
			return index.isEmpty() ? null : index.get().getClass().getMethod("getGunData").invoke(index.get());
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** The off gun's own shot, heard by you (others hear it from the server's shot). */
	private static void sound(LocalPlayer player, ItemStack gun) {
		try {
			Optional<?> shown = (Optional<?>) display.invoke(null, gun);
			Object data = gunData(gun);
			if (shown.isPresent() && data != null) {
				playShootSound.invoke(null, player, shown.get(), data);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// a silent shot
		}
	}

	/** One that loads itself in the off hand, so it isn't traded in to reload. */
	private static boolean loadsItself(ItemStack gun) {
		return ArsenalFlintlock.isTacz(gun) || FlintlockString.isPistol(gun);
	}

	/** R pressed with TaCZ's reload: true when it's taken here instead (the off hand's pistol traded in to be reloaded). */
	public static boolean reloading(LocalPlayer player) {
		if (!TwinGuns.brace(player)) {
			chain = false;
			return false;
		}
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		if (com.jaymospowers.armory.OverhaulJams.jammed(main)) {
			// R clears the main pistol's jam first (the Overhaul port's own reload hook)
			chain = false;
			return false;
		}
		// a jammed off pistol is traded into the main hand, where R clears it
		boolean offShort = !TwinGuns.full(off) && !loadsItself(off) || com.jaymospowers.armory.OverhaulJams.jammed(off);
		if (!TwinGuns.full(main)) {
			chain = offShort;
			return false;
		}
		if (offShort && pending == 0) {
			ClientPlayNetworking.send(new TwinGuns.Swap());
			pending = 40;
			return true;
		}
		return false;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || !TwinGuns.brace(player)) {
			chain = false;
			pending = 0;
			offNext = false;
			TwinGunsView.putAway();
			return;
		}
		if (chain && !busy(player) && TwinGuns.full(player.getMainHandItem())) {
			chain = false;
			if (!TwinGuns.full(player.getOffhandItem()) && pending == 0) {
				ClientPlayNetworking.send(new TwinGuns.Swap());
				pending = 40;
			}
		}
		if (pending > 0) {
			pending--;
			// the traded one is in the main hand once the server's said so, and TaCZ has drawn it
			if (!TwinGuns.full(player.getMainHandItem()) && !busy(player)) {
				pending = 0;
				try {
					clientReload.invoke(clientOperatorOf.invoke(null, player));
				} catch (ReflectiveOperationException | RuntimeException e) {
					// R again does it
				}
			}
		}
	}
}
