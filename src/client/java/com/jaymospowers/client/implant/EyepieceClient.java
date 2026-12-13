package com.jaymospowers.client.implant;

import com.jaymospowers.implant.ImplantMoves;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;

/**
 * The brass eyepiece's lens, down ({@link ImplantMoves#LENS}), on your own screen: the Shift + Alt zoom goes to
 * {@link #ZOOM} times ({@code SneakZoom}), and foes near you are outlined, red for monsters and amber for anyone else
 * who is fighting ({@code DarkSightGlowMixin}, {@code mixin.EyepieceOutlineMixin}).
 */
public final class EyepieceClient {
	/** How far the zoom goes with the lens down. */
	public static final float ZOOM = 7.0F;
	/** How far foes are marked (blocks). */
	static final double MARK_REACH = 32.0;
	static final int MONSTER = 0xE0473A, FIGHTING = 0xF2A33A;

	private EyepieceClient() {
	}

	/** Whether your own lens is down. */
	public static boolean lensDown() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && ImplantMoves.lensDown(player);
	}

	/** The outline colour {@code entity} is marked with on your screen, or 0 for none. */
	public static int mark(Entity entity) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || entity == player || !(entity instanceof LivingEntity living) || !living.isAlive() || !ImplantMoves.lensDown(player)
			|| entity.distanceToSqr(player) > MARK_REACH * MARK_REACH) {
			return 0;
		}
		if (entity instanceof Enemy) {
			return MONSTER;
		}
		return entity instanceof Mob && Boolean.TRUE.equals(entity.getAttached(com.jaymospowers.combat.CombatStance.MODE)) ? FIGHTING : 0;
	}
}
