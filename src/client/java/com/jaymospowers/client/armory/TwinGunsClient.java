package com.jaymospowers.client.armory;

import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.client.fight.GuardKeyClient;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.GunBlast;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.armory.TwinGuns;
import com.jaymospowers.power.arsenal.ArsenalFlintlock;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A pistol in each hand, on your side ({@link TwinGuns}): left click (TaCZ's shoot key) is the left one's trigger and right
 * click (its aim key) the right one's (Andy, 2026-12-31), read in place of TaCZ's own triggers
 * ({@code client/mixin/tacz/TaczTwinTriggersMixin}, {@link #triggers}). The main hand's shot is TaCZ's; the off hand's is asked
 * of the server, with the off gun's own shot sound here and its own rate of fire (TaCZ's main-hand cooldown doesn't hold it
 * back). Sneaking is the pair's aim, and there's no other ({@code client/mixin/tacz/TaczTwinAimMixin}): no zoom, and the
 * crosshair stays. Shots the server makes with either hand by itself (Honeycomb, Twosome Time) kick the gun in that hand too
 * ({@link #hear}).
 * <p>
 * R reloads both ({@code client/mixin/tacz/TaczTwinReloadMixin}): the main hand's the usual way, then the two trade hands
 * and the other is reloaded the usual way too; with the main one already full, R goes straight to the other. The Void
 * Flintlock loads itself, so it's never traded in for that, nor are the flintlocks, which load themselves in the off hand
 * ({@code armory/DualFlintlocks}).
 * <p>
 * In first person TaCZ draws the main hand's pistol, and {@link TwinGunsView} the other.
 */
public final class TwinGunsClient {
	/** A tap still fires its gun this many ticks on, if it couldn't at once (just drawn, or coming out of a sprint). */
	private static final int KEPT_TICKS = 6;
	/** Each button (0 the right hand's, 1 the left's): down last tick, its press spent on a shot, a tap kept this long, dry-fired. */
	private static final boolean[] DOWN = new boolean[2], SPENT = new boolean[2], DRY = new boolean[2];
	private static final int[] KEPT = new int[2];
	/** There was a brace last tick; the aim call being made now is ours. */
	private static boolean braced, aimingOurs;
	/** When (ms) the off hand's pistol can fire again. */
	private static long offReady;
	/** R was pressed with both pistols short: once the main one's reloaded, the other is. */
	private static boolean chain;
	/** Ticks left to reload the pistol that's just come into the main hand (after a trade of hands). */
	private static int pending;

	/** TaCZ's shoot and aim keys: the left and the right hand's triggers. */
	private static @Nullable KeyMapping shootKey, aimKey;
	/** Your own shots with each hand (0 main, 1 off) not yet heard back from the server, and when (ms) the last was. */
	private static final int[] MINE = new int[2];
	private static final long[] MINE_AT = new long[2];
	private static final long HEARD_WITHIN = 1000L;
	/** The last shots seen of each player with a brace. */
	private static final Map<Player, GunBlast.Shot> SEEN = new WeakHashMap<>();

	private static boolean looked;
	private static @Nullable Method clientIndex, display, playShootSound, rpm, igunOf, fireMode, operatorOf, reloadState, stateType,
		isReloading, drawCoolDown, sprintTime, clientOperatorOf, clientReload, clientShoot, clientAim, clientIsAim, dryFire, resetDryFire;
	private static @Nullable Field stopSprint;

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
			clientShoot = clientOperator.getMethod("shoot");
			clientAim = clientOperator.getMethod("aim", boolean.class);
			clientIsAim = clientOperator.getMethod("isAim");
			sprintTime = operator.getMethod("getSynSprintTime");
			Class<?> sounds = Class.forName("com.tacz.guns.client.sound.SoundPlayManager");
			dryFire = sounds.getMethod("playDryFireSound", LivingEntity.class, displayInstance);
			resetDryFire = sounds.getMethod("resetDryFireSound");
			stopSprint = Class.forName("com.tacz.guns.client.gameplay.LocalPlayerSprint").getField("stopSprint");
			shootKey = (KeyMapping) Class.forName("com.tacz.guns.client.input.ShootKey").getField("SHOOT_KEY").get(null);
			aimKey = (KeyMapping) Class.forName("com.tacz.guns.client.input.AimKey").getField("AIM_KEY").get(null);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't reach TaCZ for pistols in both hands (client): {}", e.toString());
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

	/** Whether TaCZ still has {@code player} coming out of a sprint, when it won't let a gun fire. */
	private static boolean sprinting(LocalPlayer player) {
		try {
			return (float) sprintTime.invoke(operatorOf.invoke(null, player)) > 0.0F;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static boolean loaded(ItemStack gun) {
		return TaczGuns.ammo(gun) > 0;
	}

	/** Whether the two buttons are yours to fire with now. */
	private static boolean free(Minecraft minecraft, LocalPlayer player) {
		return minecraft.gui.screen() == null && player.isAlive() && !player.isSpectator();
	}

	/**
	 * TaCZ's trigger, once a tick: with a pistol in each hand both buttons are read here instead, and sneaking for the aim. True when
	 * it was taken.
	 */
	public static boolean triggers(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean brace = player != null && shootKey != null && aimKey != null && clientShoot != null && TwinGuns.brace(player);
		if (!brace) {
			if (braced) {
				braced = false;
				aim(player, false);
			}
			return false;
		}
		KeyMapping[] keys = {aimKey, shootKey};
		if (!braced) {
			// (a button already down, or clicked before, isn't this pair's)
			braced = true;
			for (int i = 0; i < 2; i++) {
				while (keys[i].consumeClick()) {
					// dropped
				}
				DOWN[i] = SPENT[i] = keys[i].isDown();
				KEPT[i] = 0;
			}
		}
		aim(player, player.isShiftKeyDown());
		// (traded to be loaded, each button would fire the other hand's)
		boolean free = free(minecraft, player) && pending == 0 && !TwinGuns.traded(player), firing = false;
		for (int i = 0; i < 2; i++) {
			boolean down = keys[i].isDown(), pressed = down && !DOWN[i];
			while (keys[i].consumeClick()) {
				pressed |= !DOWN[i] || !down;
			}
			DOWN[i] = down;
			if (!free) {
				KEPT[i] = 0;
				SPENT[i] = down;
				continue;
			}
			if (pressed) {
				SPENT[i] = DRY[i] = false;
				KEPT[i] = KEPT_TICKS;
				if (i == 1 && GuardKeyClient.down() && !ArsenalLeaning.ownsGuardKey(player)) {
					// the guard key and left click: the other pistol goes off with this one (no hand is free for the grab)
					SPENT[0] = DRY[0] = false;
					KEPT[0] = KEPT_TICKS + 1;
				}
			}
			boolean off = i == 1;
			ItemStack gun = off ? player.getOffhandItem() : player.getMainHandItem();
			boolean wanted = KEPT[i] > 0 || down && (!SPENT[i] || automatic(gun));
			KEPT[i] = Math.max(0, KEPT[i] - 1);
			firing |= wanted;
			if (!wanted) {
				continue;
			}
			if (!loaded(gun)) {
				if (!DRY[i]) {
					DRY[i] = true;
					dry(player, gun);
				}
			} else if (off ? !TwinGunsView.sheathed() && !com.jaymospowers.armory.OverhaulJams.jammed(gun) && !busy(player) && !sprinting(player) && left(player, gun) : right(player)) {
				SPENT[i] = true;
				KEPT[i] = 0;
			}
		}
		if (stopSprint != null) {
			try {
				stopSprint.setBoolean(null, firing);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// the shot waits for you to stop
			}
		}
		return true;
	}

	/** The four-pistol string brought the next one out, or turned you on the next foe: a button still held fires on. */
	static void drawn() {
		SPENT[0] = SPENT[1] = false;
		offReady = 0L;
	}

	/** Whether TaCZ's aim asked for on your side is let through: with a pistol in each hand only sneaking aims. */
	public static boolean aims(LocalPlayer player) {
		return aimingOurs || shootKey == null || aimKey == null || !TwinGuns.brace(player);
	}

	/** Whether you hold a pistol in each hand: no zoom, and the crosshair stays, as neither is looked down. */
	public static boolean unsighted() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && TwinGuns.brace(player);
	}

	private static void aim(@Nullable LocalPlayer player, boolean want) {
		if (player == null || clientOperatorOf == null || clientAim == null || clientIsAim == null) {
			return;
		}
		try {
			Object operator = clientOperatorOf.invoke(null, player);
			if ((boolean) clientIsAim.invoke(operator) != want) {
				aimingOurs = true;
				clientAim.invoke(operator, want);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// from the hip
		} finally {
			aimingOurs = false;
		}
	}

	/** TaCZ's own shot, from the main hand; true once it went off. */
	private static boolean right(LocalPlayer player) {
		try {
			return "SUCCESS".equals(String.valueOf(clientShoot.invoke(clientOperatorOf.invoke(null, player))));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Whether {@code gun} fires on while its button is held. */
	private static boolean automatic(ItemStack gun) {
		try {
			return "AUTO".equals(String.valueOf(fireMode.invoke(igunOf.invoke(null, gun), gun)));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** An empty one's click. */
	private static void dry(LocalPlayer player, ItemStack gun) {
		try {
			Optional<?> shown = (Optional<?>) display.invoke(null, gun);
			if (shown.isPresent() && dryFire != null && resetDryFire != null) {
				resetDryFire.invoke(null);
				dryFire.invoke(null, player, shown.get());
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// silent
		}
	}

	/** Fires the left hand's pistol, if it's ready again. */
	private static boolean left(LocalPlayer player, ItemStack off) {
		long now = System.currentTimeMillis();
		if (now < offReady) {
			return false;
		}
		ClientPlayNetworking.send(new TwinGuns.Shot());
		offReady = now + interval(off);
		sound(player, off);
		TwinGunsView.fired(player, off);
		return true;
	}

	/** Your own shot with one hand, already seen on your side: the server's word of it is let by. */
	static void mine(boolean off) {
		MINE[off ? 1 : 0]++;
		MINE_AT[off ? 1 : 0] = System.currentTimeMillis();
	}

	/** Whether {@code who}'s shots are told hand by hand ({@link #hear}). */
	static boolean told(LivingEntity who) {
		return who instanceof Player && TwinGuns.brace(who) && GunBlast.Gun.of(who.getMainHandItem()) != null && GunBlast.Gun.of(who.getOffhandItem()) != null;
	}

	/** Each tick: which hand of whose brace fired, from the server's marks ({@link GunBlast#SHOT}). */
	private static void hear(LocalPlayer you) {
		for (Player who : you.level().players()) {
			GunBlast.Shot now = who.getAttached(GunBlast.SHOT);
			if (now == null) {
				continue;
			}
			GunBlast.Shot was = SEEN.put(who, now);
			if (was == null || was.equals(now) || !told(who)) {
				continue;
			}
			for (int i = 0; i < 2; i++) {
				if (now.time(i == 0) <= was.time(i == 0)) {
					continue;
				}
				if (who == you && MINE[i] > 0 && System.currentTimeMillis() - MINE_AT[i] < HEARD_WITHIN) {
					MINE[i]--;
					continue;
				}
				TaczOneHand.fired(who, i == 1);
				if (who == you) {
					MINE[i] = 0;
					TwinGunsView.firedForYou(i == 1 ? you.getOffhandItem() : you.getMainHandItem(), i == 1);
				}
			}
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
		return ArsenalFlintlock.isTacz(gun);
	}

	/** R pressed with TaCZ's reload: true when it's taken here instead (the off hand's pistol traded in to be reloaded). */
	public static boolean reloading(LocalPlayer player) {
		if (!TwinGuns.brace(player)) {
			chain = false;
			return false;
		}
		if (pending > 0 || TwinGuns.traded(player)) {
			// the left one's turn already: only our own asking gets through, and a jam's clearing
			return pending > 0;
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
		if (offShort) {
			trade(player);
			return true;
		}
		return false;
	}

	/**
	 * After the trade, the left one comes up and the right one goes to the belt for this long before it's loaded: TaCZ starts a gun's
	 * animations over as it changes hands, and a reload begun before then isn't seen. Loaded, they're traded back after this long (ticks).
	 */
	private static final int SETTLE = 8, REST = 3;
	private static int settled, rest;
	private static @Nullable Method canReload, needCheckAmmo;

	/** The left hand's is to be loaded: the two trade hands on the server, and are drawn mirrored until they're traded back ({@link TwinGuns#traded}). */
	private static void trade(LocalPlayer player) {
		if (!com.jaymospowers.armory.OverhaulJams.jammed(player.getOffhandItem()) && !canLoad(player, player.getOffhandItem())) {
			return;
		}
		ClientPlayNetworking.send(new TwinGuns.Swap());
		pending = 40;
		settled = 0;
	}

	/** Whether TaCZ finds anything on you to load {@code gun} with. */
	private static boolean canLoad(LocalPlayer player, ItemStack gun) {
		try {
			if (canReload == null || needCheckAmmo == null) {
				canReload = Class.forName("com.tacz.guns.api.item.gun.AbstractGunItem").getMethod("canReload", LivingEntity.class, ItemStack.class);
				needCheckAmmo = Class.forName("com.tacz.guns.api.entity.IGunOperator").getMethod("needCheckAmmo");
			}
			return !Boolean.TRUE.equals(needCheckAmmo.invoke(operatorOf.invoke(null, player))) || Boolean.TRUE.equals(canReload.invoke(gun.getItem(), player, gun));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return true;
		}
	}

	/** With nothing to load it with, TaCZ begins no reload: after this long (ticks) without one the left pistol comes back up. */
	private static final int NO_RELOAD = 15;
	private static int idle;

	/** Whether one hand is at work on the other's pistol, its own in the belt. */
	static boolean handsFull(LocalPlayer player) {
		return chain || pending > 0 || TaczOneHand.reloading(player);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player != null && !minecraft.isPaused()) {
			TwinGunsView.tick(player, TwinGuns.brace(player));
			hear(player);
		}
		if (player == null || !TwinGuns.brace(player)) {
			chain = false;
			pending = 0;
			TwinGunsView.putAway();
			return;
		}
		idle = chain && !busy(player) && !TaczOneHand.reloading(player) ? idle + 1 : 0;
		if (idle > NO_RELOAD) {
			chain = false;
		}
		if (chain && !busy(player) && TwinGuns.full(player.getMainHandItem())) {
			chain = false;
			if (!TwinGuns.full(player.getOffhandItem()) && pending == 0) {
				trade(player);
			}
		}
		boolean traded = TwinGuns.traded(player);
		rest = !traded || pending > 0 || busy(player) || TaczOneHand.reloading(player) ? Math.min(rest, 0) : rest + 1;
		if (rest > REST) {
			// the left one's loaded (or you stopped): each goes back to its own hand
			rest = -20;
			ClientPlayNetworking.send(new TwinGuns.Swap());
		}
		if (pending > 0) {
			pending--;
			// the traded one is in the main hand once the server's said so, and TaCZ has drawn it
			if (traded && ++settled >= SETTLE && !busy(player)) {
				pending = 0;
				rest = 0;
				try {
					clientReload.invoke(clientOperatorOf.invoke(null, player));
				} catch (ReflectiveOperationException | RuntimeException e) {
					// R again does it
				}
			}
		}
	}
}
