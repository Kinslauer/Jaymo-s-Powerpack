package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ToolMaterial;

/**
 * Andy's Kingdom Come pick m4 (2026-12-17): <b>wasters</b>, practice weapons: the wooden {@link #WASTER}, the
 * {@link #PRACTICE_STAFF} with its padded ends, and the {@link #BLUNTED_SWORD}, steel with its edge and point taken off.
 * Powers' {@code combat.Wasters} gives them their rules through the {@code jaymospowers:wasters} tag ({@link #TAG}): their
 * blows take posture and feathers and bruise, never cut, bleed or take a limb, and never the last of anyone's health. A
 * training partner hands you one and takes one up themselves ({@code TrainingPartners}, "Spar with wasters"), and a spar
 * fought with them needs no health floor.
 */
public final class Wasters {
	/** Powers' practice-weapon tag (its rules); ours are in it. */
	public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymospowers", "wasters"));
	/** A waster's damage and speed (the sword's way of counting: added to the hand's). */
	static final float WASTER_DAMAGE = 2.0F, STAFF_DAMAGE = 2.0F, BLUNTED_DAMAGE = 3.0F;
	static final float SPEED = -2.4F, STAFF_SPEED = -2.8F;

	public static Item WASTER, PRACTICE_STAFF, BLUNTED_SWORD;

	private Wasters() {
	}

	public static void register() {
		WASTER = item("waster", p -> new Item(p.sword(ToolMaterial.WOOD, WASTER_DAMAGE, SPEED)));
		PRACTICE_STAFF = item("practice_staff", p -> new Item(p.sword(ToolMaterial.WOOD, STAFF_DAMAGE, STAFF_SPEED)));
		BLUNTED_SWORD = item("blunted_sword", p -> new Item(p.sword(ToolMaterial.IRON, BLUNTED_DAMAGE, SPEED)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.accept(WASTER);
			output.accept(PRACTICE_STAFF);
			output.accept(BLUNTED_SWORD);
		});
	}

	private static Item item(String name, java.util.function.Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key)));
	}

	public static boolean is(ItemStack stack) {
		return !stack.isEmpty() && stack.is(TAG);
	}

	/** Whether {@code source} is a blow struck with a waster. */
	public static boolean blow(DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) {
			return false;
		}
		ItemStack weapon = source.getWeaponItem();
		return is(weapon != null && !weapon.isEmpty() ? weapon : attacker.getMainHandItem());
	}

	/**
	 * The waster to fight {@code player} with, by what they hold: a practice staff for a pole, a blunted sword from a
	 * veteran or master ({@code seasoned}), else the wooden waster.
	 */
	public static ItemStack forHeld(Player player, boolean seasoned) {
		ItemStack held = player.getMainHandItem();
		String path = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		if (held.is(PRACTICE_STAFF) || !is(held) && (path.contains("staff") || path.contains("spear") || path.contains("pike")
			|| path.contains("halberd") || path.contains("glaive") || path.contains("polearm") || path.contains("lance"))) {
			return new ItemStack(PRACTICE_STAFF);
		}
		if (held.is(BLUNTED_SWORD) || held.is(WASTER)) {
			return new ItemStack(held.getItem());
		}
		return new ItemStack(seasoned ? BLUNTED_SWORD : WASTER);
	}

	/** Whether {@code player} carries a waster anywhere. */
	public static boolean carries(Player player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (is(player.getInventory().getItem(i))) {
				return true;
			}
		}
		return false;
	}
}
