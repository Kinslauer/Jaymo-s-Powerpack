package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

/**
 * (0.7.106) A Deepborn's sense ({@link Heritage}): sneaking, they feel the creatures round them through stone and walls,
 * outlined on their own screen alone (client mixin {@code MinecraftGlowMixin}); nobody else sees a thing.
 */
public final class DeepSense {
	/** How far a sneaking Deepborn senses (blocks). */
	static final double RANGE = 16.0;

	private DeepSense() {
	}

	/** Whether {@code entity} shows outlined to the player at this screen: a sneaking Deepborn's sense, or an awakened Blood elf's scent. */
	public static boolean senses(Entity entity) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || entity == player || !(entity instanceof LivingEntity living) || entity instanceof ArmorStand || !entity.isAlive()
			|| player.isSpectator()) {
			return false;
		}
		gates(player);
		if (deepGate && entity.distanceToSqr(player) < RANGE * RANGE) {
			return true;
		}
		return scentGate && bloodScent(player, living);
	}

	/**
	 * Whether the player's own side of each sense is open (sneaking as a Deepborn; an awakened Blood elf with Bloodscent),
	 * worked out once a tick rather than once for every creature on every frame: the game asks this of every entity it
	 * draws. (2026-12-14, from Andy's spark profile.)
	 */
	private static boolean deepGate, scentGate;
	private static LocalPlayer gatePlayer;
	private static int gateTick = Integer.MIN_VALUE;

	private static void gates(LocalPlayer player) {
		if (player == gatePlayer && player.tickCount == gateTick) {
			return;
		}
		gatePlayer = player;
		gateTick = player.tickCount;
		deepGate = player.isShiftKeyDown() && Heritage.is(player, Heritage.Kind.DEEPBORN);
		com.jaymoskingdoms.HeritageKits.Kit kit = com.jaymoskingdoms.HeritageKits.kit(player);
		scentGate = kit != null && kit.gift() == com.jaymoskingdoms.HeritageKits.Perk.BLOODSCENT && com.jaymoskingdoms.player.skills.TreeLocks.awakened(player);
	}

	/** How far an awakened Blood elf smells the wounded (blocks). */
	static final double SCENT_RANGE = 32.0;

	/**
	 * (Blood Awakening) The Blood elf's Bloodscent reaches out: once awakened, every creature under half its health within
	 * {@link #SCENT_RANGE} shows outlined through walls on their screen alone.
	 */
	private static boolean bloodScent(LocalPlayer player, LivingEntity living) {
		// (the player's side of it, Bloodscent awakened, is checked once a tick: gates)
		return living.distanceToSqr(player) < SCENT_RANGE * SCENT_RANGE && living.getHealth() < living.getMaxHealth() * 0.5F;
	}
}
