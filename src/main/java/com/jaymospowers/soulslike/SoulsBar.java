package com.jaymospowers.soulslike;

import com.jaymospowers.tinkering.smithing.Grades;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The Soulslike weapons' keys (their keybind ability and switch-weapon keys), on Jaymo's Kingdoms' skill bar, whose keys
 * the player binds as they like: with such a weapon in the main hand, its ability ({@code souls_ability}) and, for a trick
 * weapon, the switch to its other form ({@code souls_switch}). Read through {@code combat.Takedowns#moves} and cast through
 * {@code Takedowns#cast}; each has its spell in Kingdoms ({@code jaymoskingdoms:move_souls_*}).
 */
public final class SoulsBar {
	public static final String ABILITY = "souls_ability", SWITCH = "souls_switch";
	/** The pause after a switch before the other form may be used (ticks), as the old mod's. */
	static final int SWITCH_COOLDOWN = 10;

	private SoulsBar() {
	}

	/** The moves the held weapon puts on the bar (either side). */
	public static List<String> moves(Player player) {
		if (!(player.getMainHandItem().getItem() instanceof SoulsWeapon weapon)) {
			return List.of();
		}
		List<String> out = new ArrayList<>(2);
		if (weapon.hasAbility()) {
			out.add(ABILITY);
		}
		if (weapon.trick(player.getMainHandItem()) != null) {
			out.add(SWITCH);
		}
		return out;
	}

	public static boolean owns(String move) {
		return ABILITY.equals(move) || SWITCH.equals(move);
	}

	/** {@code move} cast from the bar; whether it went. */
	public static boolean cast(ServerPlayer player, String move) {
		ItemStack stack = player.getMainHandItem();
		if (!(stack.getItem() instanceof SoulsWeapon weapon)) {
			return false;
		}
		if (ABILITY.equals(move)) {
			return weapon.ability(player, stack);
		}
		Item other = weapon.trick(stack);
		if (!SWITCH.equals(move) || other == null) {
			return false;
		}
		ItemStack switched = stack.transmuteCopy(other, stack.getCount());
		if (other instanceof SoulsWeapon form && form.switchesBack() && !weapon.switchesBack()) {
			switched.set(SoulsWeapon.TRICK_FROM, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
		} else {
			switched.remove(SoulsWeapon.TRICK_FROM);
		}
		Grades.bake(switched);
		player.setItemInHand(InteractionHand.MAIN_HAND, switched);
		player.getCooldowns().addCooldown(switched, SWITCH_COOLDOWN);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS,
			0.8F, 1.2F);
		return true;
	}
}
