package com.jaymospowers.client.finisher;

import com.jaymospowers.combat.Takedowns;
import com.jaymospowers.core.finisher.Finishers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Kill and spare on two clicks (Andy, 2026-12-17: "The takedown menu needs an overhaul, its too hectic to turn the screen
 * during a fight, kill should be accessed through shift left click and non lethal through shift right click. when they are
 * posture broken or otherwise when the takedown prompt shows up"). It replaces the Takedowns window (Dege, 2026-12-13),
 * where you turned your view left or right to pick.
 * <p>
 * While someone takeable is in reach ({@link #candidate}) the hint box says so in red and blue ({@code hud.ContextHints}):
 * <ul>
 * <li>Shift + left click is the kill ("Kill"): the execution on one down or posture broken, the stealth kill on one who never
 * saw you. That goes through the execution's own hold ({@link FinisherClient}), which no longer stops to ask question or
 * kill.</li>
 * <li>Shift + right click is the spare ("Spare", {@link Finishers.Takedown} not lethal): one down held for questioning
 * (a questioning perk) or put out cold, one posture broken swept to the ground and the same, Quiet Word's choke hold or the
 * choke-out on one who never saw you, or your power's takedown (Chrono, Web) on your lock-on foe further off. On someone
 * lying downed, where Shift + right click searches pockets (a tap) and revives (a hold), it goes on the let-go of a tap
 * ({@link #TAP_TICKS}); held longer, it's the revive's as before. Anyone else, it goes on the press.</li>
 * </ul>
 * The server decides what it is. While the right click is the spare's, until it's let go, it uses nothing else
 * ({@link #ownsUse}, from {@code HeldInputMixin}).
 */
public final class TakedownsClient {
	/** On someone lying downed: a right click let go within this many ticks was a tap, the spare's; held past it, the revive's. */
	static final int TAP_TICKS = 6;

	/** The spare's right click: on whom (entity id, -1 none), when it went down (client ticks), and whether it's still the spare's. */
	private static int tapOn = -1, tapAt;
	/** The right click is the spare's till it's let go (it went, or a tap is pending). */
	private static boolean owned;
	private static int ticks;
	/** {@link #candidate}, worked out once a tick. */
	private static int cachedTick = Integer.MIN_VALUE;
	private static @Nullable LivingEntity cached;

	private TakedownsClient() {
	}

	public static void register() {
		// ahead of the game's own keys, so the click it takes uses nothing
		ClientTickEvents.START_CLIENT_TICK.register(TakedownsClient::tick);
	}

	/** Whether there is someone to take down just now (the hint lines). */
	public static boolean available(Minecraft minecraft) {
		return candidate(minecraft) != null;
	}

	/** Whether Shift + left click kills the one in your sights just now (the hint's red line). */
	public static boolean killOffered(Minecraft minecraft) {
		LivingEntity body = candidate(minecraft);
		return body != null && minecraft.player != null && minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() == body
			&& Finishers.lethalTakedown(minecraft.player, body);
	}

	/** Whether Shift + right click spares someone just now (the hint's blue line). */
	public static boolean spareOffered(Minecraft minecraft) {
		LivingEntity body = candidate(minecraft);
		return body != null && minecraft.player != null && quiet(minecraft.player, body);
	}

	/** Whether the right click is the spare's just now: it uses nothing else till it's let go. */
	public static boolean ownsUse() {
		return owned;
	}

	/**
	 * Who a takedown would go to: the one in your sights within reach with a close takedown either way, else (your power
	 * has one) your lock-on foe or the one in your sights up to {@link Takedowns#ASK_RANGE} blocks off. Null: nobody.
	 */
	public static @Nullable LivingEntity candidate(Minecraft minecraft) {
		if (ticks == cachedTick) {
			return cached;
		}
		cachedTick = ticks;
		cached = find(minecraft);
		return cached;
	}

	private static @Nullable LivingEntity find(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || player.isSpectator() || !player.isAlive() || Finishers.busy(player)) {
			return null;
		}
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body
			&& (Finishers.lethalTakedown(player, body) || Finishers.quietTakedown(player, body))) {
			return body;
		}
		if (!Takedowns.powerTakedown(player)) {
			return null;
		}
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked != null && locked.isAlive() && locked.distanceTo(player) <= Takedowns.ASK_RANGE) {
			return locked;
		}
		return lookedAt(player, Takedowns.ASK_RANGE);
	}

	/** Whether {@code body} has a spare from {@code player}: a close one, or the power's takedown in range. */
	private static boolean quiet(LocalPlayer player, LivingEntity body) {
		return Finishers.quietTakedown(player, body) || Takedowns.powerTakedown(player) && body.distanceTo(player) <= Takedowns.ASK_RANGE;
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyUse.isDown();
		if (player == null || minecraft.level == null || minecraft.gui.screen() != null) {
			tapOn = -1;
			owned = owned && down;
			return;
		}
		if (tapOn >= 0) {
			// a right click on someone lying downed, waiting to be told a tap (the spare) from a hold (the revive)
			if (!down) {
				Entity entity = minecraft.level.getEntity(tapOn);
				if (ticks - tapAt <= TAP_TICKS && entity instanceof LivingEntity body && body.isAlive() && quiet(player, body)) {
					ClientPlayNetworking.send(new Finishers.Takedown(tapOn, false));
				}
				tapOn = -1;
			} else if (ticks - tapAt > TAP_TICKS) {
				// held: the revive's (or whatever Shift + held right click does there), as before
				tapOn = -1;
				owned = false;
				return;
			}
		}
		if (!down) {
			owned = false;
		}
		if (owned || !player.isShiftKeyDown() || Finishers.busy(player) || com.jaymospowers.client.combat.BashClient.ownsUse(minecraft)
			|| com.jaymospowers.client.implant.ArmToolsClient.ownsUse(minecraft)) {
			return;
		}
		LivingEntity body = candidate(minecraft);
		if (body == null || !quiet(player, body) || !minecraft.options.keyUse.consumeClick()) {
			return;
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// (the rest of this tick's presses are the same click's)
		}
		owned = true;
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() == body && com.jaymospowers.core.BodyMenu.body(body)) {
			// lying downed: a tap spares, a hold revives
			tapOn = body.getId();
			tapAt = ticks;
			return;
		}
		ClientPlayNetworking.send(new Finishers.Takedown(body.getId(), false));
	}

	private static @Nullable LivingEntity lookedAt(LocalPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(range));
		net.minecraft.world.phys.BlockHitResult block = player.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end,
			player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(),
			eye.distanceToSqr(end));
		return hit == null ? null : (LivingEntity) hit.getEntity();
	}
}
