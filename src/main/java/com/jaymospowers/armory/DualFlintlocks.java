package com.jaymospowers.armory;

import com.jaymospowers.power.arsenal.ArsenalFlintlock;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (Motion patch 4) Two of WeaponMod's flintlock pistols at once (Andy: "make flintlock work similarly ... and dual
 * wielding"). With one in each hand, use goes to whichever hand's turn it is, so they fire one after the other and
 * each reloads on its own:
 * <pre>
 *   main  off     use goes to
 *   ready ready   main (fires)
 *   empty ready   off  (fires)
 *   ready empty   main (fires)
 *   empty empty   main (reloads)
 * </pre>
 * (Hunter's Road, patch 8, "T-E5") One fires while the other reloads: a pistol that is empty while its pair is loaded reloads
 * itself, {@link #RELOAD_TICKS} ticks after the pair last fired (or was last loaded), as long as you keep the other in hand
 * and have ammo ({@link #tick}). The Void Armory's pair ({@code power/arsenal/ArsenalFlintlock}) does the same: the spent one
 * of a pair is loaded again while you fire the other. One flintlock alone, or with anything else in the other hand,
 * works as WeaponMod made it. The pistols' state is WeaponMod's own (read by reflection, so
 * nothing here needs WeaponMod to load). The first-person hands rise one at a time ({@code client/armory/MusketSights}).
 */
public final class DualFlintlocks {
	private static final String FLINTLOCK = "weaponmod:flintlock";
	/** Ticks an empty pistol takes to load itself while its pair is in hand and loaded. */
	public static final int RELOAD_TICKS = 50;
	/**
	 * The Void Armory's pair on TaCZ, which fires only the main hand: this many ticks after the main hand's is fired, the
	 * loaded one in the off hand comes over to fire next (the spent one goes to the off hand and loads itself there).
	 */
	static final int VOID_SWAP_TICKS = 4;
	private static final Map<Player, Integer> SWAP_WAIT = new WeakHashMap<>();
	private static boolean looked;
	private static @Nullable Method isReloaded, setState;
	private static @Nullable Object reloadedState;
	/** Ticks each player's empty pistol (main hand, off hand) has waited while its pair was loaded. */
	private static final Map<Player, int[]> WAITED = new WeakHashMap<>();

	private DualFlintlocks() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
	}

	/** One tick of the pair: an empty pistol waits and then loads itself while the other is loaded. */
	private static void tick(ServerPlayer player) {
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		boolean weaponMod = isFlintlock(main) && isFlintlock(off);
		boolean void_ = ArsenalFlintlock.isFlintlock(main) && ArsenalFlintlock.isFlintlock(off);
		if (!player.isAlive() || player.isSpectator() || !weaponMod && !void_) {
			WAITED.remove(player);
			return;
		}
		boolean mainLoaded = weaponMod ? Boolean.TRUE.equals(loaded(main)) : !ArsenalFlintlock.spent(main);
		boolean offLoaded = weaponMod ? Boolean.TRUE.equals(loaded(off)) : !ArsenalFlintlock.spent(off);
		if (void_ && ArsenalFlintlock.isTacz(main) && !mainLoaded && offLoaded) {
			// TaCZ fires only the main hand: the loaded one comes over from the off hand
			int wait = SWAP_WAIT.merge(player, 1, Integer::sum);
			if (wait >= VOID_SWAP_TICKS) {
				SWAP_WAIT.remove(player);
				player.setItemInHand(InteractionHand.MAIN_HAND, off);
				player.setItemInHand(InteractionHand.OFF_HAND, main);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.5F);
			}
			return;
		}
		SWAP_WAIT.remove(player);
		int[] waited = WAITED.computeIfAbsent(player, p -> new int[2]);
		for (int hand = 0; hand < 2; hand++) {
			boolean mine = hand == 0 ? mainLoaded : offLoaded, pair = hand == 0 ? offLoaded : mainLoaded;
			InteractionHand which = hand == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
			if (mine || !pair || player.isUsingItem() && player.getUsedItemHand() == which) {
				waited[hand] = 0;
				continue;
			}
			if (++waited[hand] < RELOAD_TICKS) {
				continue;
			}
			waited[hand] = 0;
			ItemStack gun = hand == 0 ? main : off;
			if (weaponMod ? reload(gun) : voidReload(gun)) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
			}
		}
	}

	/** The Void Armory's spent flintlock, loaded again. */
	private static boolean voidReload(ItemStack gun) {
		ArsenalFlintlock.setSpent(gun, false);
		return true;
	}

	/** WeaponMod's own state for {@code stack}: reloaded (false if it can't be set). */
	private static boolean reload(ItemStack stack) {
		loaded(stack);
		if (setState == null) {
			try {
				Class<?> state = Class.forName("ckathode.weaponmod.ReloadHelper$ReloadState");
				reloadedState = state.getField("STATE_RELOADED").get(null);
				setState = Class.forName("ckathode.weaponmod.item.RangedComponent").getMethod("setReloadState", ItemStack.class, state);
			} catch (ReflectiveOperationException | LinkageError e) {
				return false;
			}
		}
		try {
			setState.invoke(null, stack, reloadedState);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	public static boolean isFlintlock(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(FLINTLOCK);
	}

	/** Whether a use of the main hand should step aside for the off hand's flintlock. */
	public static boolean offHandsTurn(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) {
			return false;
		}
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		if (!isFlintlock(main) || !isFlintlock(off)) {
			return false;
		}
		Boolean mainLoaded = loaded(main), offLoaded = loaded(off);
		// only when the main one is empty and the off one is loaded: a loaded main fires first, and an empty off loads itself
		return mainLoaded != null && offLoaded != null && !mainLoaded && offLoaded;
	}

	/** WeaponMod's own "reloaded" for this gun, or null if it can't be read. */
	static @Nullable Boolean loaded(ItemStack stack) {
		if (!looked) {
			looked = true;
			try {
				isReloaded = Class.forName("ckathode.weaponmod.item.RangedComponent").getMethod("isReloaded", ItemStack.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				isReloaded = null;
			}
		}
		if (isReloaded == null) {
			return null;
		}
		try {
			return (Boolean)isReloaded.invoke(null, stack);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}
}
