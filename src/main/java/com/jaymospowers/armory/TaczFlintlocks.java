package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Our flintlocks on TaCZ (the gunpack is {@link TaczGuns#PACK}): the musket and the blunderbuss, with musket balls and shot.
 * Andy's picks: everyone uses the new guns, players and NPCs, and WeaponMod's are replaced:
 * <ul>
 * <li>they're in the Combat tab (and so JEI) as ours, though TaCZ's own items stay hidden ({@link TaczGuns#hidden});
 * WeaponMod's musket, blunderbuss and shot are in no tab (nor JEI, {@code client/jei/TaczHiddenJei});</li>
 * <li>a WeaponMod musket, blunderbuss or bag of shot that's still somewhere becomes ours (a loaded gun stays loaded, a
 * name stays): crafted, in a player's inventory, ender chest or any container a player opens, worn or held by any mob
 * when it loads or comes near a player, and lying on the ground. WeaponMod's bullets stay (its flintlock pistol fires
 * them; a bullet crafts into a musket ball and back);</li>
 * <li>a shot from one is a black-powder shot as before: {@link GunBlast}'s fire and smoke from the muzzle (on top of the
 * gun's own flash, hammer, spark and pan flash, in its animations).</li>
 * </ul>
 * WeaponMod's bayonet muskets stay as they are for now. Without TaCZ, nothing here runs and WeaponMod's guns are left
 * alone.
 */
public final class TaczFlintlocks {
	static final String WEAPONMOD = "weaponmod";
	static final boolean LOADED = TaczGuns.LOADED && FabricLoader.getInstance().isModLoaded(WEAPONMOD);

	/** How often (ticks) players' inventories, open containers and nearby mobs are looked over. */
	static final int SWEEP_TICKS = 40;
	/** How far (blocks) from a player mobs are looked over. */
	static final double SWEEP_RANGE = 48.0;

	private TaczFlintlocks() {
	}

	public static void init() {
		if (!TaczGuns.LOADED) {
			return;
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			for (ItemStack stack : new ItemStack[] {TaczGuns.flintlock("musket", 0), TaczGuns.flintlock("blunderbuss", 0),
				TaczGuns.flintlockAmmo("musket_ball", 1), TaczGuns.flintlockAmmo("shot", 1)}) {
				if (!stack.isEmpty()) {
					output.accept(stack);
				}
			}
		});
		hookShots();
		if (!LOADED) {
			return;
		}
		CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
			output.getDisplayStacks().removeIf(TaczFlintlocks::replaced);
			output.getSearchTabStacks().removeIf(TaczFlintlocks::replaced);
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity living) {
				replaceHeld(living);
			} else if (entity instanceof ItemEntity item) {
				ItemStack instead = replacement(item.getItem());
				if (instead != null) {
					item.setItem(instead);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(TaczFlintlocks::sweep);
	}

	/** Whether {@code stack} is WeaponMod's musket, blunderbuss or shot, which ours replace. */
	public static boolean replaced(ItemStack stack) {
		return LOADED && !stack.isEmpty() && kind(stack) != null;
	}

	/** {@code musket}, {@code blunderbuss} or {@code shot} for WeaponMod's own, else null. */
	private static @Nullable String kind(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (!WEAPONMOD.equals(id.getNamespace())) {
			return null;
		}
		return switch (id.getPath()) {
			case "musket", "blunderbuss", "shot" -> id.getPath();
			default -> null;
		};
	}

	/**
	 * What WeaponMod's {@code stack} becomes: our gun (loaded if it was), or as many of our shot; its name kept. Null if
	 * it isn't one we replace.
	 */
	public static @Nullable ItemStack replacement(ItemStack stack) {
		if (!LOADED || stack.isEmpty()) {
			return null;
		}
		String kind = kind(stack);
		if (kind == null) {
			return null;
		}
		ItemStack out = kind.equals("shot") ? TaczGuns.flintlockAmmo("shot", stack.getCount())
			: TaczGuns.flintlock(kind, Boolean.TRUE.equals(DualFlintlocks.loaded(stack)) ? 1 : 0);
		if (out.isEmpty()) {
			return null;
		}
		if (stack.has(DataComponents.CUSTOM_NAME)) {
			out.set(DataComponents.CUSTOM_NAME, stack.get(DataComponents.CUSTOM_NAME));
		}
		return out;
	}

	/** Swaps any replaced gun or shot {@code living} wears or holds. */
	static void replaceHeld(LivingEntity living) {
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack instead = replacement(living.getItemBySlot(slot));
			if (instead != null) {
				living.setItemSlot(slot, instead);
			}
		}
	}

	/** Swaps any replaced gun or shot in {@code container}. */
	static void replaceIn(Container container) {
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack instead = replacement(container.getItem(i));
			if (instead != null) {
				container.setItem(i, instead);
			}
		}
	}

	private static void sweep(MinecraftServer server) {
		if (server.getTickCount() % SWEEP_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			replaceIn(player.getInventory());
			replaceHeld(player);
			replaceIn(player.getEnderChestInventory());
			// whatever container the player has open (a chest, a barrel, a villager's or a horse's inventory)
			if (player.containerMenu != player.inventoryMenu) {
				for (Slot slot : player.containerMenu.slots) {
					ItemStack instead = replacement(slot.getItem());
					if (instead != null) {
						slot.set(instead);
					}
				}
			}
			ItemStack carried = replacement(player.containerMenu.getCarried());
			if (carried != null) {
				player.containerMenu.setCarried(carried);
			}
			for (LivingEntity living : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SWEEP_RANGE),
				living -> living != player)) {
				replaceHeld(living);
			}
		}
	}

	/** Our flintlock {@code stack} is, as one of {@link GunBlast}'s guns, or null. */
	public static GunBlast.@Nullable Gun gun(ItemStack stack) {
		return switch (TaczGuns.flintlockName(stack)) {
			case "musket" -> GunBlast.Gun.MUSKET;
			case "blunderbuss" -> GunBlast.Gun.BLUNDERBUSS;
			default -> null;
		};
	}

	/** Every TaCZ shot from one of ours (on the server): {@link GunBlast}'s fire and smoke, through TaCZ's GunFireEvent. */
	private static void hookShots() {
		try {
			Class<?> event = Class.forName("com.tacz.guns.api.event.common.GunFireEvent");
			Class<?> callback = Class.forName("com.tacz.guns.api.event.common.GunFireEvent$Callback");
			Method shooter = event.getMethod("getShooter"), stack = event.getMethod("getGunItemStack"), side = event.getMethod("getLogicalSide");
			Object listener = Proxy.newProxyInstance(TaczFlintlocks.class.getClassLoader(), new Class<?>[] {callback}, (proxy, method, args) -> {
				if (method.getDeclaringClass() == Object.class) {
					return switch (method.getName()) {
						case "hashCode" -> System.identityHashCode(proxy);
						case "equals" -> proxy == args[0];
						default -> "TaczFlintlocks";
					};
				}
				try {
					Object fired = args[0];
					if ("SERVER".equals(String.valueOf(side.invoke(fired))) && shooter.invoke(fired) instanceof LivingEntity who
						&& who.level() instanceof ServerLevel && stack.invoke(fired) instanceof ItemStack held) {
						GunBlast.Gun gun = gun(held);
						if (gun != null) {
							// TaCZ fires only what's in the main hand
							GunBlast.fired(who, InteractionHand.MAIN_HAND, gun);
						}
					}
				} catch (ReflectiveOperationException | RuntimeException e) {
					// never get in the way of the shot itself
				}
				return null;
			});
			@SuppressWarnings("unchecked")
			Event<Object> hook = (Event<Object>) event.getField("CALLBACK").get(null);
			hook.register(listener);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't hook TaCZ's gun fire for our flintlocks' blast: {}", e.toString());
		}
	}
}
