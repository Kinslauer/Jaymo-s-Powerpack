package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Our flintlocks on TaCZ (the gunpack is {@link TaczGuns#PACK}): the musket, the blunderbuss and the flintlock pistol, with
 * musket balls and shot.
 * Andy's picks: everyone uses the new guns, players and NPCs, and WeaponMod's are replaced:
 * <ul>
 * <li>they're in the Combat tab (and so JEI) as ours, though TaCZ's own items stay hidden ({@link TaczGuns#hidden});
 * WeaponMod's musket, blunderbuss and shot are in no tab (nor JEI, {@code client/jei/TaczHiddenJei});</li>
 * <li>a WeaponMod musket, blunderbuss or bag of shot that's still somewhere becomes ours (a loaded gun stays loaded, a
 * name stays): crafted, in a player's inventory, ender chest or any container a player opens, worn or held by any mob
 * when it loads or comes near a player, and lying on the ground. WeaponMod's flintlock pistol is replaced the same way,
 * but for now only where players have it (crafted, carried, stored, on the ground): NPCs keep WeaponMod's pistols until
 * they learn ours (Andy, 2026-12-08: players first). WeaponMod's bullets stay (a bullet crafts into a musket ball and
 * back), but ours load them as musket balls: wherever TaCZ looks through you for rounds (to reload, to say whether you
 * have any, and on the HUD), a bullet you carry counts as a musket ball ({@link #asTaczAmmo}, the TaCZ ammo mixins).
 * Andy, 2026-12-15: every musket ball, ours and WeaponMod's, stacks to 16 and loads from anywhere on you;</li>
 * <li>a pistol fired from a player's hand goes on to the next loaded one they carry ({@link FlintlockString});</li>
 * <li>a shot from one is a black-powder shot as before: {@link GunBlast}'s fire and smoke from the muzzle (on top of the
 * gun's own flash, hammer, spark and pan flash, in its animations).</li>
 * </ul>
 * WeaponMod's bayonet muskets (one for each of its seven blade metals) become our bayonet muskets of the same metal
 * ({@link #bayonetMetal}), and Kingdoms' musketoon becomes our TaCZ musketoon (its cannonball is still Kingdoms' own,
 * fired by Kingdoms on the gun's shot), the same way and in the same places as the musket. Without TaCZ, nothing here
 * runs and WeaponMod's guns are left alone.
 */
public final class TaczFlintlocks {
	static final String WEAPONMOD = "weaponmod";
	/** Our flintlock pistol's gun name ({@code jaymospowers:flintlock_pistol}). */
	public static final String PISTOL = "flintlock_pistol";
	/** Our musketoon's gun name; Kingdoms' musketoon item, which it replaces. */
	public static final String MUSKETOON = "musketoon";
	static final String KINGDOMS_MUSKETOON = "jaymoskingdoms:musketoon";
	/** Our bayonet muskets' gun names, before the metal ({@code jaymospowers:musket_bayonet_iron}). */
	public static final String BAYONET = "musket_bayonet_";
	/** WeaponMod's bayonet metals, each a bayonet musket of ours. */
	public static final java.util.List<String> METALS = java.util.List.of("wood", "stone", "copper", "iron", "gold", "diamond", "netherite");
	static final boolean LOADED = TaczGuns.LOADED && FabricLoader.getInstance().isModLoaded(WEAPONMOD);

	/** How often (ticks) players' inventories, open containers and nearby mobs are looked over. */
	static final int SWEEP_TICKS = 40;
	/** How far (blocks) from a player mobs are looked over. */
	static final double SWEEP_RANGE = 48.0;
	/** How many musket balls stack, ours and WeaponMod's bullets alike. */
	public static final int BULLET_STACK = 16;

	private TaczFlintlocks() {
	}

	public static void init() {
		// (its recipe's data stands only with TaCZ and WeaponMod in, but its type is always known)
		FixBayonetRecipe.register();
		if (FabricLoader.getInstance().isModLoaded(WEAPONMOD)) {
			// WeaponMod's Musket Round stacks as our musket balls do (Andy: every musket ball stacks to 16)
			DefaultItemComponentEvents.MODIFY.register(context -> context.modify(
				item -> BuiltInRegistries.ITEM.getKey(item).equals(Identifier.fromNamespaceAndPath(WEAPONMOD, "bullet")),
				(builder, lookup, item) -> builder.set(DataComponents.MAX_STACK_SIZE, BULLET_STACK)));
		}
		if (!TaczGuns.LOADED) {
			return;
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			java.util.List<ItemStack> stacks = new java.util.ArrayList<>(java.util.List.of(TaczGuns.flintlock("musket", 0),
				TaczGuns.flintlock("blunderbuss", 0), TaczGuns.flintlock(PISTOL, 0)));
			for (String metal : METALS) {
				stacks.add(TaczGuns.flintlock(BAYONET + metal, 0));
			}
			stacks.add(TaczGuns.flintlock(MUSKETOON, 0));
			stacks.add(TaczGuns.flintlockAmmo("musket_ball", 1));
			stacks.add(TaczGuns.flintlockAmmo("shot", 1));
			stacks.add(TaczGuns.flintlockAmmo("cannonball", 1));
			for (ItemStack stack : stacks) {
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
				replaceHeld(living, living instanceof Player);
			} else if (entity instanceof ItemEntity item) {
				ItemStack instead = replacement(item.getItem());
				if (instead != null) {
					item.setItem(instead);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(TaczFlintlocks::sweep);
	}

	/** The metal of our bayonet musket {@code stack} ({@code iron}), or null if it isn't one. */
	public static @Nullable String bayonetMetal(ItemStack stack) {
		String name = TaczGuns.flintlockName(stack);
		return name.startsWith(BAYONET) ? name.substring(BAYONET.length()) : null;
	}

	/** Our musketoon. */
	public static boolean isMusketoon(ItemStack stack) {
		return MUSKETOON.equals(TaczGuns.flintlockName(stack));
	}

	/** Whether {@code stack} is WeaponMod's musket, blunderbuss, flintlock pistol, bayonet musket or shot, or Kingdoms' musketoon, which ours replace. */
	public static boolean replaced(ItemStack stack) {
		return LOADED && !stack.isEmpty() && kind(stack) != null;
	}

	/**
	 * What WeaponMod's {@code stack} (or Kingdoms' musketoon) becomes: {@code musket}, {@code blunderbuss}, {@link #PISTOL},
	 * a {@link #BAYONET} musket of its metal, {@link #MUSKETOON} or {@code shot}; else null.
	 */
	private static @Nullable String kind(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (KINGDOMS_MUSKETOON.equals(id.toString())) {
			return MUSKETOON;
		}
		if (!WEAPONMOD.equals(id.getNamespace())) {
			return null;
		}
		String path = id.getPath();
		if (path.startsWith("musketbayonet.") && METALS.contains(path.substring("musketbayonet.".length()))) {
			return BAYONET + path.substring("musketbayonet.".length());
		}
		return switch (path) {
			case "musket", "blunderbuss", "shot" -> path;
			case "flintlock" -> PISTOL;
			default -> null;
		};
	}

	/** Whether WeaponMod's (or Kingdoms') gun {@code stack} is loaded: Kingdoms' musketoon holds its ball as a charge. */
	private static boolean oldLoaded(ItemStack stack, String kind) {
		if (MUSKETOON.equals(kind)) {
			return !stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, net.minecraft.world.item.component.ChargedProjectiles.EMPTY).isEmpty();
		}
		return Boolean.TRUE.equals(DualFlintlocks.loaded(stack));
	}

	/**
	 * What WeaponMod's {@code stack} becomes: our gun (loaded if it was), or as many of our shot; its name kept. Null if
	 * it isn't one we replace.
	 */
	public static @Nullable ItemStack replacement(ItemStack stack) {
		if (!LOADED || stack.isEmpty()) {
			return null;
		}
		ItemStack resized = resized(stack);
		if (resized != null) {
			return resized;
		}
		String kind = kind(stack);
		if (kind == null) {
			return null;
		}
		ItemStack out = kind.equals("shot") ? TaczGuns.flintlockAmmo("shot", stack.getCount())
			: TaczGuns.flintlock(kind, oldLoaded(stack, kind) ? 1 : 0);
		if (out.isEmpty()) {
			return null;
		}
		if (stack.has(DataComponents.CUSTOM_NAME)) {
			out.set(DataComponents.CUSTOM_NAME, stack.get(DataComponents.CUSTOM_NAME));
		}
		return out;
	}

	/**
	 * Loose TaCZ rounds {@code stack} with their proper stack size ({@link TaczGuns#ammoStack}), if they lack it: our
	 * flintlock ammo crafted before musket balls stacked, or made where TaCZ's index said otherwise, and TaCZ's own rounds
	 * the future handed out before they stacked. Null if it's right, or isn't ours,
	 * or holds more than the size (a stack can't be bigger than its size, so that waits for {@link #splitOverstacked}).
	 */
	static @Nullable ItemStack resized(ItemStack stack) {
		// (Andy, 2026-12-18) TaCZ's own rounds made by us too: the future's dropped and given ones sat one to a slot
		String ammo = TaczGuns.looseAmmoId(stack);
		int size = ammo.isEmpty() ? 0 : TaczGuns.ammoStack(ammo);
		if (size <= 0 || stack.getCount() > size || stack.getMaxStackSize() == size) {
			return null;
		}
		ItemStack out = stack.copy();
		out.set(DataComponents.MAX_STACK_SIZE, size);
		return out;
	}

	/**
	 * Our ammo or WeaponMod's bullets in {@code player}'s inventory holding more than their stack size (a 32 from before
	 * musket balls stacked to 16) split, the rest handed back (dropped if there's no room).
	 */
	static void splitOverstacked(ServerPlayer player) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			int size = TaczGuns.flintlockAmmoStack(TaczGuns.flintlockAmmoName(stack));
			// (a bullet's size is its item's own, so it gets none of its own)
			boolean ours = size > 0;
			if (!ours && isBullet(stack)) {
				size = BULLET_STACK;
			}
			if (size <= 0 || stack.getCount() <= size) {
				continue;
			}
			ItemStack rest = stack.split(stack.getCount() - size);
			if (ours) {
				stack.set(DataComponents.MAX_STACK_SIZE, size);
				rest.set(DataComponents.MAX_STACK_SIZE, size);
			}
			inventory.setItem(i, stack);
			while (!rest.isEmpty()) {
				inventory.placeItemBackInInventory(rest.split(size), net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
	}

	/**
	 * Loose TaCZ rounds in {@code inventory} gathered into as few stacks as they fit: rounds mended to stack
	 * ({@link #resized}) still lie one to a slot until they're put together.
	 */
	static void mergeLoose(Container inventory) {
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack into = inventory.getItem(i);
			if (TaczGuns.looseAmmoId(into).isEmpty() || into.getCount() >= into.getMaxStackSize()) {
				continue;
			}
			for (int j = i + 1; j < inventory.getContainerSize() && into.getCount() < into.getMaxStackSize(); j++) {
				ItemStack from = inventory.getItem(j);
				if (!from.isEmpty() && ItemStack.isSameItemSameComponents(into, from)) {
					int n = Math.min(from.getCount(), into.getMaxStackSize() - into.getCount());
					into.grow(n);
					from.shrink(n);
					inventory.setItem(j, from.isEmpty() ? ItemStack.EMPTY : from);
				}
			}
			inventory.setItem(i, into);
		}
	}

	private static net.minecraft.world.item.@Nullable Item bullet;

	/** WeaponMod's bullet, the Musket Round. */
	static boolean isBullet(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (bullet == null) {
			bullet = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(WEAPONMOD, "bullet"));
		}
		return bullet != net.minecraft.world.item.Items.AIR && stack.is(bullet);
	}

	/**
	 * What TaCZ should see for {@code stack} when it looks through someone for rounds: WeaponMod's bullet as as many of our
	 * musket balls (only the count is taken from it: what's taken out is the bullet itself), anything else as it is.
	 */
	public static ItemStack asTaczAmmo(ItemStack stack) {
		if (!LOADED || !isBullet(stack)) {
			return stack;
		}
		ItemStack ball = TaczGuns.flintlockAmmo("musket_ball", stack.getCount());
		return ball.isEmpty() ? stack : ball;
	}

	/** Swaps any replaced gun or shot {@code living} wears or holds; the flintlock pistol only when {@code pistols} (a player). */
	static void replaceHeld(LivingEntity living, boolean pistols) {
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack held = living.getItemBySlot(slot);
			if (!pistols && PISTOL.equals(kind(held))) {
				continue;
			}
			ItemStack instead = replacement(held);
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
			splitOverstacked(player);
			mergeLoose(player.getInventory());
			replaceHeld(player, true);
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
				replaceHeld(living, living instanceof Player);
			}
		}
	}

	/** Our flintlock {@code stack} is, as one of {@link GunBlast}'s guns, or null. */
	public static GunBlast.@Nullable Gun gun(ItemStack stack) {
		String name = TaczGuns.flintlockName(stack);
		if (name.startsWith(BAYONET)) {
			return GunBlast.Gun.MUSKET;
		}
		return switch (name) {
			case "musket" -> GunBlast.Gun.MUSKET;
			case "blunderbuss" -> GunBlast.Gun.BLUNDERBUSS;
			case PISTOL -> GunBlast.Gun.FLINTLOCK;
			case MUSKETOON -> GunBlast.Gun.MUSKETOON;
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
							if (gun == GunBlast.Gun.FLINTLOCK && who instanceof ServerPlayer player) {
								FlintlockString.fired(player);
							}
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
