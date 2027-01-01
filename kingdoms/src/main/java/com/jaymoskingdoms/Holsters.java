package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Rearm;
import com.jaymoskingdoms.fight.tactics.Sidearms;
import java.util.ArrayList;
import java.util.List;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;

/**
 * Andy (2026-12-01): "Can we also model weapons holstered on the npcs? they will dequip their armor, but the weapons
 * disappear when there is no real place to hide them realistically."
 * <p>MCA puts a guard's or archer's armour by when it goes off duty (it keeps it in its pack) and empties its hands. A blade
 * or bow that came from the pack stays there, and the pack's weapons are already hung on the body ({@link Sidearms#show}).
 * One that didn't (a guard's paid-for kit blade, {@link GuardKit#weapon}; a sword or shield MCA made for the hand) was
 * simply gone. Now it is put by ({@link #PUT_BY}, saved on the villager): hung on the body like the belt's sidearm (a blade at
 * the hip, a bow across the back, a shield on the back, by Jaymo's Powers' body homes), drawn again, the same stack with its
 * wear, when MCA arms that hand with the same kind of item, taken by a player who disarms the body when it's downed
 * ({@link Downed}), and dropped with the body's gear when it dies ({@link NpcPockets#died}).
 * <p>A crew's weapons stowed at sea ({@link Crewmen#STOWED}) are carried the same way: shown on the body, taken off a
 * downed sailor, dropped when one dies.
 */
public final class Holsters {
	/** An MCA villager's weapons and shield put by off duty, oldest first. Saved; absent when none. */
	static final AttachmentType<List<ItemStack>> PUT_BY = AttachmentRegistry.create(JaymosKingdoms.id("put_by_weapons"),
		builder -> builder.persistent(ItemStack.OPTIONAL_CODEC.listOf()));
	/** How many are carried put by at most; past it the oldest goes into the pack (or at their feet, if the pack is full). */
	static final int MAX_PUT_BY = 4;

	private Holsters() {
	}

	static void register() {
		// (the attachment registers as the class loads, before any world is read)
	}

	/** A weapon or a shield: what is put by rather than lost when a hand is emptied. */
	static boolean holdable(ItemStack stack) {
		return !stack.isEmpty() && (Rearm.isWeapon(stack) || stack.getItem() instanceof ShieldItem);
	}

	/**
	 * From {@code McaEquipmentMixin}, as MCA is about to put {@code next} in {@code villager}'s {@code slot} hand: what it holds
	 * now is put by, not lost, if it's a weapon or shield that isn't its pack's own stack; and the stack to set in its place,
	 * which is a put-by one of the same item instead of the new one MCA made (so the same blade comes back to hand). A hand
	 * already holding the same item as {@code next} keeps its own stack. Armour and anyone downed or dead pass unchanged.
	 */
	public static ItemStack change(VillagerEntityMCA villager, EquipmentSlot slot, ItemStack next) {
		if (slot.getType() != EquipmentSlot.Type.HAND || !villager.isAlive() || Downed.isDowned(villager)
			|| !(villager.level() instanceof ServerLevel level)) {
			return next;
		}
		ItemStack held = villager.getItemBySlot(slot);
		if (held == next) {
			return next;
		}
		if (holdable(held) && !next.isEmpty() && ItemStack.isSameItem(held, next) && !Sidearms.packed(villager, next)) {
			// (MCA dressing it again with a new one of what it already holds: it keeps its own)
			return held;
		}
		ItemStack result = next;
		List<ItemStack> putBy = new ArrayList<>(putBy(villager));
		if (holdable(next) && !Sidearms.packed(villager, next)) {
			for (int i = 0; i < putBy.size(); i++) {
				if (ItemStack.isSameItem(putBy.get(i), next)) {
					result = putBy.remove(i);
					break;
				}
			}
		}
		if (holdable(held) && !Sidearms.packed(villager, held)) {
			putBy.add(held);
			while (putBy.size() > MAX_PUT_BY) {
				ItemStack oldest = putBy.remove(0);
				ItemStack left = villager.getInventory().addItem(oldest);
				if (!left.isEmpty()) {
					villager.spawnAtLocation(level, left);
				}
			}
		}
		set(villager, putBy);
		return result;
	}

	/** What {@code mob} has put by (off duty, or a crew's stowed at sea), oldest first; never its hands' stacks. */
	public static List<ItemStack> carried(LivingEntity mob) {
		List<ItemStack> carried = new ArrayList<>();
		ItemStack main = mob.getMainHandItem(), off = mob.getOffhandItem();
		for (ItemStack stack : putBy(mob)) {
			if (holdable(stack) && stack != main && stack != off) {
				carried.add(stack);
			}
		}
		List<ItemStack> stowed = mob.getAttached(Crewmen.STOWED);
		if (stowed != null) {
			for (ItemStack stack : stowed) {
				if (holdable(stack)) {
					carried.add(stack);
				}
			}
		}
		return carried;
	}

	/** Whether {@code mob} has anything put by or stowed to take. */
	static boolean has(LivingEntity mob) {
		return !carried(mob).isEmpty();
	}

	/**
	 * Everything {@code mob} has put by or stowed, taken off it (a player disarming it downed, or its body's drops as it dies);
	 * a crew's stowed hands that held nothing worth keeping go with them.
	 */
	static List<ItemStack> take(LivingEntity mob) {
		List<ItemStack> taken = new ArrayList<>();
		for (ItemStack stack : putBy(mob)) {
			if (!stack.isEmpty()) {
				taken.add(stack);
			}
		}
		mob.removeAttached(PUT_BY);
		List<ItemStack> stowed = mob.getAttached(Crewmen.STOWED);
		if (stowed != null) {
			for (ItemStack stack : stowed) {
				if (!stack.isEmpty()) {
					taken.add(stack.copy());
				}
			}
			mob.removeAttached(Crewmen.STOWED);
		}
		return taken;
	}

	/**
	 * Jaymo's Powers' NPCs holster their weapons while calm and draw them when roused ({@code NpcHolster}). A folk who isn't
	 * a fighter (a woodcutter) works with its axe: tagged so it keeps it in hand. Tools are never holstered anyway.
	 */
	static final String WORKING_TAG = "jaymospowers.working_hands";

	/** From {@link Sidearms}' look at the NPCs near players: whether {@code mob}'s axe is a working tool. */
	public static void working(LivingEntity mob) {
		boolean working = mob instanceof Folk folk && !folk.combatant();
		if (working != mob.entityTags().contains(WORKING_TAG)) {
			if (working) {
				mob.addTag(WORKING_TAG);
			} else {
				mob.removeTag(WORKING_TAG);
			}
		}
	}

	private static List<ItemStack> putBy(LivingEntity mob) {
		List<ItemStack> putBy = mob.getAttached(PUT_BY);
		return putBy == null ? List.of() : putBy;
	}

	private static void set(LivingEntity mob, List<ItemStack> putBy) {
		if (putBy.isEmpty()) {
			if (mob.hasAttached(PUT_BY)) {
				mob.removeAttached(PUT_BY);
			}
		} else {
			mob.setAttached(PUT_BY, List.copyOf(putBy));
		}
	}
}
