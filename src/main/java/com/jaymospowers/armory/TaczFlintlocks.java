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
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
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
 * fired by Kingdoms on the gun's shot), the same way and in the same places as the musket. Kingdoms' handgonne and
 * arquebus (its EarlyGuns) become ours too, keeping their forging grade and Kingdoms' marks ({@link #replacement}); they
 * load from loose gunpowder and any nugget or musket round ({@link #asTaczAmmo(ItemStack, ItemStack)}, {@link #hasPowder},
 * {@link #takePowder}), and their shot, blast and all, is Kingdoms' ({@link #early}). Without TaCZ, nothing here
 * runs and WeaponMod's guns are left alone.
 */
public final class TaczFlintlocks {
	static final String WEAPONMOD = "weaponmod";
	/** Our flintlock pistol's gun name ({@code jaymospowers:flintlock_pistol}). */
	public static final String PISTOL = "flintlock_pistol";
	/** Our musketoon's gun name; Kingdoms' musketoon item, which it replaces. */
	public static final String MUSKETOON = "musketoon";
	static final String KINGDOMS_MUSKETOON = "jaymoskingdoms:musketoon";
	/**
	 * Kingdoms' guns before the flintlock (its EarlyGuns), ours on TaCZ since Andy, 2026-12-18 ("make all the medieval
	 * weapons into tacz? so that it is consistent"): Kingdoms' item ids, and the gun names they become.
	 */
	public static final String HANDGONNE = "handgonne", ARQUEBUS = "arquebus";
	static final String KINGDOMS_HANDGONNE = "jaymoskingdoms:handgonne", KINGDOMS_ARQUEBUS = "jaymoskingdoms:arquebus";
	/** What the early guns are loaded with beside a pinch of gunpowder: Kingdoms' gun shot (an iron nugget, a musket round). */
	public static final TagKey<Item> EARLY_SHOT = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymoskingdoms", "gun_shot"));
	/** Every nugget, by the common tag (mods' own nuggets are caught by their name too, {@link #nugget}). */
	static final TagKey<Item> NUGGETS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "nuggets"));
	/** The blunderbuss's gun name: it loads its shot, or any nugget with a pinch of gunpowder ({@link #asTaczAmmo}). */
	public static final String BLUNDERBUSS = "blunderbuss";
	/**
	 * Who TaCZ is looking through for rounds right now, for the gun it is loading (set by the TaCZ ammo mixins around the
	 * calls that look, whose slot-by-slot lambdas don't know the shooter): a blunderbuss counts a nugget only while they've
	 * gunpowder to go with it.
	 */
	private static final ThreadLocal<@Nullable Loader> LOADER = new ThreadLocal<>();

	private record Loader(ItemStack gun, LivingEntity who) {
	}
	/** The early guns' TaCZ ammo, which their shot and powder stand for ({@link #asTaczAmmo}); nobody carries it. */
	static final String LOOSE_BALL = "loose_ball";
	/**
	 * Kingdoms' fire cannon (the Flame Avatars' gun), ours on TaCZ since the same day: Kingdoms' item id, the gun name,
	 * its TaCZ ammo (which a blaze rod or blaze powder stands for, {@link #asTaczAmmo}; nobody carries it), and the mark
	 * on the gun of which went in ({@link #CHARGE_KEY}: {@code rod}, a lance of fire, or {@code powder}, a blast), which
	 * Kingdoms' FireCannon fires.
	 */
	public static final String FIRE_CANNON = "fire_cannon";
	static final String KINGDOMS_FIRE_CANNON = "jaymoskingdoms:fire_cannon", BLAZE_CHARGE = "blaze_charge";
	public static final String CHARGE_KEY = "JaymoFireCharge";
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
			stacks.add(TaczGuns.flintlock(HANDGONNE, 0));
			stacks.add(TaczGuns.flintlock(FIRE_CANNON, 0));
			stacks.add(TaczGuns.flintlock(ARQUEBUS, 0));
			stacks.add(TaczGuns.flintlock(TaczRepeaters.CYCLEBOW, 0));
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
		return LOADED && !stack.isEmpty() && (kind(stack) != null || Cyclebow.CYCLEBOW != null && stack.is(Cyclebow.CYCLEBOW)
			|| stack.getItem() instanceof com.jaymospowers.tinkering.ranged.BoxCrossbowItem);
	}

	/**
	 * What WeaponMod's {@code stack} (or Kingdoms' musketoon) becomes: {@code musket}, {@code blunderbuss}, {@link #PISTOL},
	 * a {@link #BAYONET} musket of its metal, {@link #MUSKETOON} or {@code shot}; else null.
	 */
	private static @Nullable String kind(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		switch (id.toString()) {
			case KINGDOMS_MUSKETOON:
				return MUSKETOON;
			case KINGDOMS_HANDGONNE:
				return HANDGONNE;
			case KINGDOMS_ARQUEBUS:
				return ARQUEBUS;
			case KINGDOMS_FIRE_CANNON:
				return FIRE_CANNON;
			default:
				break;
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

	/** Whether WeaponMod's (or Kingdoms') gun {@code stack} is loaded: Kingdoms' musketoon and early guns hold their ball as a charge. */
	private static boolean oldLoaded(ItemStack stack, String kind) {
		if (MUSKETOON.equals(kind) || HANDGONNE.equals(kind) || ARQUEBUS.equals(kind) || FIRE_CANNON.equals(kind)) {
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
		// the repeaters: the cyclebow, and a forged box crossbow (riding in the TaCZ one, TaczRepeaters)
		ItemStack repeater = TaczRepeaters.replacement(stack);
		if (repeater != null) {
			return repeater;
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
		if (FIRE_CANNON.equals(kind) && oldLoaded(stack, kind)) {
			// (what it was loaded with goes with it: powder is a blast, a rod a lance)
			boolean powder = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, net.minecraft.world.item.component.ChargedProjectiles.EMPTY)
				.contains(net.minecraft.world.item.Items.BLAZE_POWDER);
			net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, out, tag -> tag.putString(CHARGE_KEY, powder ? "powder" : "rod"));
		}
		if (HANDGONNE.equals(kind) || ARQUEBUS.equals(kind)) {
			// (an early gun off the Tinker Station keeps its barrel's forging grade, which its ball's blow goes by, and whatever
			// Kingdoms marked on it, a Gunsmith's barrel: EarlyGuns, Workshop)
			if (stack.has(com.jaymospowers.tinkering.smithing.Smithing.GRADE)) {
				out.set(com.jaymospowers.tinkering.smithing.Smithing.GRADE, stack.get(com.jaymospowers.tinkering.smithing.Smithing.GRADE));
			}
			net.minecraft.world.item.component.CustomData old = stack.get(DataComponents.CUSTOM_DATA);
			if (old != null) {
				net.minecraft.nbt.CompoundTag marks = old.copyTag();
				net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, out, tag -> {
					for (String key : marks.keySet()) {
						if (!tag.contains(key)) {
							tag.put(key, marks.get(key));
						}
					}
				});
			}
		}
		return out;
	}

	/** A pinch of gunpowder out of {@code who}'s pack for an early gun's load (none from anyone in creative). */
	public static void takePowder(@Nullable LivingEntity who) {
		if (!(who instanceof Player player) || player.hasInfiniteMaterials()) {
			return;
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.is(net.minecraft.world.item.Items.GUNPOWDER)) {
				stack.shrink(1);
				inventory.setChanged();
				return;
			}
		}
	}

	/** Our fire cannon (Kingdoms' on TaCZ): loaded with blaze, its lance or blast fired by Kingdoms. */
	public static boolean fireCannon(ItemStack gun) {
		return FIRE_CANNON.equals(TaczGuns.flintlockName(gun));
	}

	/** How many blaze rods and how much blaze powder {@code who} carries (to tell which a reload took). */
	public static int[] blaze(@Nullable LivingEntity who) {
		int[] out = new int[2];
		if (who instanceof Player player) {
			var inventory = player.getInventory();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack stack = inventory.getItem(i);
				if (stack.is(net.minecraft.world.item.Items.BLAZE_ROD)) {
					out[0] += stack.getCount();
				} else if (stack.is(net.minecraft.world.item.Items.BLAZE_POWDER)) {
					out[1] += stack.getCount();
				}
			}
		}
		return out;
	}

	/**
	 * A reload of the fire cannon {@code gun} took its round: what {@code who} carried before ({@link #blaze}) against now
	 * says which went in, marked on the gun ({@link #CHARGE_KEY}; a rod when nothing was taken, in creative).
	 */
	public static void noteCharge(ItemStack gun, @Nullable LivingEntity who, int[] before) {
		int[] now = blaze(who);
		String charge = now[1] < before[1] && now[0] >= before[0] ? "powder" : "rod";
		net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putString(CHARGE_KEY, charge));
	}

	/** Our handgonne or arquebus (Kingdoms' early guns on TaCZ): loaded with loose powder and shot, fired by Kingdoms. */
	public static boolean early(ItemStack gun) {
		String name = TaczGuns.flintlockName(gun);
		return HANDGONNE.equals(name) || ARQUEBUS.equals(name);
	}

	/**
	 * Whether {@code stack} is a ball for a gun loaded with loose powder: any nugget (Andy, 2026-12-19: "it should take any
	 * nugget, same with the blunderbuss"), by the common tag or by name, or Kingdoms' gun shot (a musket round).
	 */
	public static boolean isBall(ItemStack stack) {
		return !stack.isEmpty() && (stack.is(EARLY_SHOT) || isBullet(stack) || nugget(stack));
	}

	/** Whether {@code stack} is a nugget of anything: in the common tag, or named one (mods' own nuggets aren't all tagged). */
	public static boolean nugget(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(NUGGETS)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.endsWith("_nugget") || path.equals("nugget");
	}

	/** The blunderbuss, which loads its shot, or a nugget and a pinch of gunpowder. */
	public static boolean blunderbuss(ItemStack gun) {
		return BLUNDERBUSS.equals(TaczGuns.flintlockName(gun));
	}

	/** Whether a reload of {@code gun} may take a nugget and a pinch of gunpowder: the early guns and the blunderbuss. */
	public static boolean loosePowder(ItemStack gun) {
		return early(gun) || blunderbuss(gun);
	}

	/** {@code who} is having their rounds looked through for {@code gun} ({@link #LOADER}); null when it's over. */
	public static void loading(@Nullable ItemStack gun, @Nullable LivingEntity who) {
		if (gun == null || who == null) {
			LOADER.remove();
		} else {
			LOADER.set(new Loader(gun, who));
		}
	}

	/** Who TaCZ is looking through for {@code gun}'s rounds, if a TaCZ ammo mixin said ({@link #loading}). */
	static @Nullable LivingEntity loader(ItemStack gun) {
		Loader now = LOADER.get();
		return now != null && now.gun() == gun ? now.who() : null;
	}

	/** How many nuggets ({@link #nugget}) {@code who} carries: to tell whether a blunderbuss's reload took one. */
	public static int nuggets(@Nullable LivingEntity who) {
		int n = 0;
		if (who instanceof Player player) {
			var inventory = player.getInventory();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack stack = inventory.getItem(i);
				if (nugget(stack)) {
					n += stack.getCount();
				}
			}
		}
		return n;
	}

	/** Whether {@code who} has a pinch of gunpowder on them for an early gun's load (anyone in creative has). */
	public static boolean hasPowder(LivingEntity who) {
		if (!(who instanceof Player player)) {
			return true;
		}
		if (player.hasInfiniteMaterials()) {
			return true;
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).is(net.minecraft.world.item.Items.GUNPOWDER)) {
				return true;
			}
		}
		return false;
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

	/**
	 * What TaCZ should see for {@code stack} when it looks for rounds for {@code gun}: for our handgonne and arquebus, any
	 * nugget or musket round ({@link #isBall}) as as many loose balls, the powder they need looked for apart
	 * ({@link #hasPowder}, the TaCZ ammo mixins); for the blunderbuss, any nugget as its shot while whoever is being looked
	 * through ({@link #loader}) has gunpowder; for any other gun, {@link #asTaczAmmo(ItemStack)}.
	 */
	public static ItemStack asTaczAmmo(ItemStack stack, @Nullable ItemStack gun) {
		return asTaczAmmo(stack, gun, gun == null ? null : loader(gun));
	}

	/** {@link #asTaczAmmo(ItemStack, ItemStack)} for {@code who}'s rounds (null: whoever it is, as if they had powder). */
	public static ItemStack asTaczAmmo(ItemStack stack, @Nullable ItemStack gun, @Nullable LivingEntity who) {
		if (gun != null && TaczGuns.LOADED && nugget(stack) && blunderbuss(gun) && (who == null || hasPowder(who))) {
			// (Andy, 2026-12-19: the blunderbuss takes any nugget too, a pinch of powder behind it)
			ItemStack shot = TaczGuns.flintlockAmmo("shot", stack.getCount());
			return shot.isEmpty() ? stack : shot;
		}
		if (gun != null && TaczGuns.LOADED && TaczRepeaters.repeater(gun)) {
			// a repeater's rounds: any bolt, and (asked only whether there are any) a cyclebow's full cartridge
			return TaczRepeaters.asAmmo(stack, gun, false);
		}
		if (gun != null && TaczGuns.LOADED && fireCannon(gun)) {
			// the fire cannon's rounds: a blaze rod or blaze powder
			if (!stack.is(net.minecraft.world.item.Items.BLAZE_ROD) && !stack.is(net.minecraft.world.item.Items.BLAZE_POWDER)) {
				return stack;
			}
			ItemStack charge = TaczGuns.modernAmmo(JaymosPowers.MOD_ID + ":" + BLAZE_CHARGE, stack.getCount());
			return charge.isEmpty() ? stack : charge;
		}
		if (gun == null || !TaczGuns.LOADED || !early(gun)) {
			return asTaczAmmo(stack);
		}
		if (!isBall(stack)) {
			return stack;
		}
		ItemStack ball = TaczGuns.modernAmmo(JaymosPowers.MOD_ID + ":" + LOOSE_BALL, stack.getCount());
		return ball.isEmpty() ? stack : ball;
	}

	/** {@link #asTaczAmmo(ItemStack, ItemStack)} for TaCZ taking the rounds out: a cartridge is never taken that way. */
	public static ItemStack asTaczAmmoTaken(ItemStack stack, @Nullable ItemStack gun) {
		if (gun != null && TaczGuns.LOADED && TaczRepeaters.repeater(gun)) {
			return TaczRepeaters.asAmmo(stack, gun, true);
		}
		return asTaczAmmo(stack, gun);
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
			// (at a tinker table a box crossbow stays the forged one, to be mended or modified: TaczRepeaters)
			if (TaczRepeaters.atTable(player)) {
				continue;
			}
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
			case HANDGONNE -> GunBlast.Gun.HANDGONNE;
			case ARQUEBUS -> GunBlast.Gun.ARQUEBUS;
			case FIRE_CANNON -> GunBlast.Gun.FIRE_CANNON;
			default -> null;
		};
	}

	/** Every TaCZ shot from one of ours (on the server): {@link GunBlast}'s fire and smoke, through TaCZ's GunFireEvent. */
	private static void hookShots() {
		try {
			Class<?> event = Class.forName("com.tacz.guns.api.event.common.GunFireEvent");
			Class<?> callback = Class.forName("com.tacz.guns.api.event.common.GunFireEvent$Callback");
			Method shooter = event.getMethod("getShooter"), stack = event.getMethod("getGunItemStack"), side = event.getMethod("getLogicalSide");
			Method cancel = event.getMethod("setCanceled", boolean.class);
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
						if (TaczRepeaters.repeater(held)) {
							// the repeaters: the bolt that went in flies (a box crossbow worn through doesn't shoot)
							if (TaczRepeaters.broken(held)) {
								cancel.invoke(fired, true);
							} else {
								TaczRepeaters.fired(who, held);
							}
							return null;
						}
						if (com.jaymospowers.power.arsenal.ArsenalFlintlock.isTacz(held) && who instanceof ServerPlayer player) {
							// the Void Armory's flintlock: the power's own shot (its blast and the void's sparks with it)
							com.jaymospowers.power.arsenal.ArsenalFlintlock.taczFired(player);
							return null;
						}
						GunBlast.Gun gun = gun(held);
						// (the early guns' blast goes with their ball, which Kingdoms fires: the handgonne's half a second on, and
						// not at all if the match fizzles in the wet)
						if (gun != null && !early(held)) {
							// out of the hand it was fired from (the off hand's pistol of a brace: TwinGuns)
							GunBlast.fired(who, TwinGuns.shotHand(), gun);
							if (gun == GunBlast.Gun.FLINTLOCK && who instanceof ServerPlayer player && TwinGuns.shotHand() == InteractionHand.MAIN_HAND) {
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
