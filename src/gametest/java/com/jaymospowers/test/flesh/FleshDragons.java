package com.jaymospowers.test.flesh;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only: Kingdoms' dragons, told to do things by the same methods their own minds and riders use, and what they show of it
 * where they're drawn. A case starts with one at rest ("perched": a wild one, calm, on its feet with its wings folded; or
 * "Tame" in its nbt), and "act": "dragon" with "do": takeoff, land, sweep, claw, stun, sit, face, own.
 */
final class FleshDragons {
	private static final String DRAGON = "com.jaymoskingdoms.dragons.WindDragon";

	private FleshDragons() {
	}

	static boolean is(final Object it) {
		for (Class<?> type = it == null ? null : it.getClass(); type != null; type = type.getSuperclass()) {
			if (type.getName().equals(DRAGON)) {
				return true;
			}
		}
		return false;
	}

	// ---- server thread

	/** A wild one settled where it stands, as if it had just perched: it goes for nobody, lays no nest and stays till it's told. */
	static void perch(final LivingEntity dragon) {
		Mods.on(dragon, "calmUntil", Long.MAX_VALUE);
		Mods.on(dragon, "setFlying", false);
		dragon.setDeltaMovement(Vec3.ZERO);
		Mods.set(dragon, "nested", true);
		Mods.set(dragon, "home", dragon.position());
		Mods.set(dragon, "wild", Mods.constant(DRAGON + "$Wild", "PERCHED"));
		Mods.set(dragon, "wildTicks", 0);
		Mods.set(dragon, "wildFor", Integer.MAX_VALUE);
	}

	static void act(final JsonObject move, final ServerPlayer me, final LivingEntity dragon, final Vec3 stand) {
		final String what = FleshShots.text(move, "do", "");
		switch (what) {
			// (its rest is over: its own mind takes off and circles)
			case "takeoff" -> Mods.set(dragon, "wildFor", 0);
			case "land" -> {
				if (!Boolean.TRUE.equals(Mods.on(dragon, "comeDownOn", BlockPos.containing(stand.x, stand.y - 0.5, stand.z)))) {
					throw new IllegalStateException("It won't come down");
				}
			}
			case "sweep" -> Mods.on(dragon, "swept");
			case "claw" -> Mods.on(dragon, "bitten", me);
			case "stun" -> Mods.on(dragon, "crash", me.level());
			case "sit" -> Mods.on(dragon, "setDragonFlag", 4, true);
			// (whoever it then turns to, a tick at a time, stands this way round it)
			case "face" -> {
				final double angle = Math.toRadians(FleshShots.number(move, "from", 180));
				FleshShots.place(me, new Vec3(dragon.getX() - Math.sin(angle) * 20.0, stand.y, dragon.getZ() + Math.cos(angle) * 20.0), 0.0F);
			}
			case "own" -> {
				Mods.on(dragon, "setTamed", true);
				Mods.on(dragon, "setOwner", me);
				dragon.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
				me.setYRot(dragon.getYRot());
				me.setXRot(0.0F);
				if (!me.startRiding(dragon)) {
					throw new IllegalStateException("Nobody gets on it");
				}
			}
			default -> throw new IllegalStateException("No such thing for a dragon: " + what);
		}
	}

	/** A tick of turning to face the player, as it does every tick of a fight on the ground. */
	static void face(final LivingEntity dragon, final ServerPlayer me) {
		Mods.on(dragon, "lookAt", me);
	}

	// ---- drawing thread

	/** No stretch of its wings by chance while it's filmed, nor one left from before: old and new would differ by it. */
	static void still(final Entity dragon) {
		Mods.set(dragon, "stretchIn", Integer.MAX_VALUE);
		Mods.set(dragon, "flareLeft", 0);
		Mods.set(dragon, "roarLeft", 0);
	}

	/** What it shows: what it's doing, then each controller's clip ("!": one the server set off). */
	static String shows(final Minecraft client, final Entity dragon) {
		final StringBuilder said = new StringBuilder();
		said.append(shown(dragon, "flyAnim") > 0.5F ? "FLYING " : "").append(shown(dragon, "glideAnim") > 0.5F && shown(dragon, "flyAnim") > 0.5F ? "GLIDING " : "")
			.append(shown(dragon, "landAnim") > 0.0F ? "LANDING " : "").append(shown(dragon, "wingsAnim") > 0.0F ? "WINGS " : "")
			.append(shown(dragon, "crashAnim") > 0.5F ? "STUNNED " : "").append(shown(dragon, "sitAnim") > 0.5F ? "SITTING " : "");
		if (said.isEmpty() && shown(dragon, "flyAnim") + shown(dragon, "crashAnim") + shown(dragon, "sitAnim") == 0.0F) {
			said.append("RESTING ");
		}
		said.append("ACTION=").append(Mods.get(dragon, "actionSeen"));
		if (dragon instanceof GeoAnimatable) {
			for (Map.Entry<String, AnimationController<?>> each : new TreeMap<>(FleshProof.controllers(client, dragon.getId())).entrySet()) {
				final RawAnimation clip = each.getValue().getCurrentRawAnimation();
				if (clip != null && each.getValue().isAnimatingBones()) {
					said.append(' ').append(each.getKey()).append(each.getValue().isPlayingTriggeredAnimation() ? "!" : ":").append(clip.getAnimationStages().getFirst().animationName());
				}
			}
		}
		return said.toString();
	}

	private static float shown(final Entity dragon, final String field) {
		return (Float) Mods.get(dragon, field);
	}
}
