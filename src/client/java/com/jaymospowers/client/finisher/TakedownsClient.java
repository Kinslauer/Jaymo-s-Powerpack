package com.jaymospowers.client.finisher;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.WheelRepeat;
import com.jaymospowers.combat.Takedowns;
import com.jaymospowers.core.finisher.Finishers;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Takedowns window (Dege, 2026-12-13: "Stealth kills and non lethal takedowns should be its own window in the utility
 * wheel called takedowns, and you can go left or right for lethal or non, only when in range"; picks page "Rebind and
 * takedowns windows"). Opened from the ] wheel's Utility slice while someone takeable is in reach, or by its own key
 * (unbound at first). Turn your view left for Lethal (red: the stealth kill with what's in hand, or the execution on one
 * down) or right for Non-lethal (blue: the choke-out, Quiet Word's hold, or your power's takedown further off). The server
 * decides what it is ({@link Finishers.Takedown}). Shift + held attack stays the shortcut it always was.
 */
public final class TakedownsClient {
	public static final String KEY_NAME = "key.jaymospowers.takedowns";
	/** The ] wheel slot's name, whose tap repeats the last side picked ({@link WheelRepeat}). */
	public static final String WHEEL_ID = "takedowns";
	/** How long the window waits for a turn before it closes by itself (ticks). */
	static final int OPEN_TICKS = 120;
	/** Its slider: this many marks a side. */
	static final int MARKS = 6;
	static final int LETHAL = 0xFFE04848, QUIET = 0xFF4A9CE8, OFF = 0xFF6A6A6A, GOLD = 0xFFE8C060;

	private static @Nullable KeyMapping key;
	/** The one the window is open on (entity id, -1 closed), which way you faced when it opened, and when (client ticks). */
	private static int target = -1;
	private static float yaw;
	private static int openedAt, ticks;
	/** Whether each side has a takedown just now (worked out each tick while open). */
	private static boolean lethal, quiet;
	/** Opened from the ] wheel: the side picked is what a tap of ] repeats. */
	private static boolean fromWheel;
	/** {@link #candidate}, worked out once a tick. */
	private static int cachedTick = Integer.MIN_VALUE;
	private static @Nullable LivingEntity cached;

	private TakedownsClient() {
	}

	public static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping(KEY_NAME, InputConstants.UNKNOWN.getValue(), JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(TakedownsClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("takedowns_window"), TakedownsClient::draw);
		// (Andy, 2026-12-16) while the hint names ], a press of it, tap or hold, opens the window (or closes it, as its own
		// key does); not from the wheel, so the wheel's last pick and a tap of ] afterwards stay as they were
		com.jaymospowers.client.WheelPrompts.register(minecraft -> {
			if (key != null && !key.isUnbound()) {
				return false;
			}
			if (showing()) {
				close();
				return true;
			}
			return open(minecraft, false);
		});
	}

	/** Whether there is someone to take down just now (the ] wheel's slot, the hint line). */
	public static boolean available(Minecraft minecraft) {
		return candidate(minecraft) != null;
	}

	/** The key the hint names for the window: its own once bound, else ] (the wheel's Utility slice has it). */
	public static String keyName() {
		return key != null && !key.isUnbound() ? KEY_NAME : "key.jaymospowers.sit";
	}

	/** Whether the window is up. */
	public static boolean showing() {
		return target >= 0;
	}

	/**
	 * Who the window would open on: the one in your sights within reach with a close takedown either way, else (your power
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

	/** Opens the window on whoever {@link #candidate} finds; false if nobody. */
	public static boolean open(Minecraft minecraft, boolean wheel) {
		LivingEntity body = candidate(minecraft);
		LocalPlayer player = minecraft.player;
		if (body == null || player == null) {
			return false;
		}
		target = body.getId();
		yaw = player.getYRot();
		openedAt = ticks;
		fromWheel = wheel;
		sides(player, body);
		return true;
	}

	/** A tap of ] after a pick from the wheel: the same side again on whoever is there now, or the window if it can't go. */
	static void again(boolean lethalSide) {
		Minecraft minecraft = Minecraft.getInstance();
		LivingEntity body = candidate(minecraft);
		if (body == null || minecraft.player == null) {
			return;
		}
		sides(minecraft.player, body);
		if (lethalSide ? lethal : quiet) {
			ClientPlayNetworking.send(new Finishers.Takedown(body.getId(), lethalSide));
		} else {
			open(minecraft, true);
		}
	}

	private static void sides(LocalPlayer player, LivingEntity body) {
		lethal = Finishers.lethalTakedown(player, body);
		quiet = Finishers.quietTakedown(player, body) || Takedowns.powerTakedown(player) && body.distanceTo(player) <= Takedowns.ASK_RANGE;
	}

	private static void close() {
		target = -1;
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		boolean pressed = false;
		while (key != null && key.consumeClick()) {
			pressed = true;
		}
		if (pressed && player != null && minecraft.gui.screen() == null) {
			if (showing()) {
				close();
			} else {
				open(minecraft, false);
			}
		}
		if (!showing()) {
			return;
		}
		Entity entity = player == null || minecraft.level == null ? null : minecraft.level.getEntity(target);
		if (player == null || !(entity instanceof LivingEntity body) || !body.isAlive() || minecraft.gui.screen() != null
			|| ticks - openedAt > OPEN_TICKS || Finishers.busy(player)) {
			close();
			return;
		}
		sides(player, body);
		if (!lethal && !quiet) {
			close();
			return;
		}
		float turned = Mth.wrapDegrees(player.getYRot() - yaw);
		boolean left = turned <= -Finishers.CHOOSE_DEGREES && lethal;
		boolean right = turned >= Finishers.CHOOSE_DEGREES && quiet;
		if (left || right) {
			ClientPlayNetworking.send(new Finishers.Takedown(body.getId(), left));
			if (fromWheel) {
				boolean side = left;
				WheelRepeat.remember(WHEEL_ID, () -> again(side));
			}
			close();
		}
	}

	/** The window: Lethal on the left in red, Non-lethal on the right in blue, a slider between showing how far you've turned. */
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (!showing() || player == null) {
			return;
		}
		Font font = minecraft.font;
		int cx = graphics.guiWidth() / 2, y = graphics.guiHeight() / 2 + 18;
		String title = Component.translatable("hud.jaymospowers.takedowns.title").getString();
		graphics.text(font, title, cx - font.width(title) / 2, y, GOLD, true);
		float turned = Mth.wrapDegrees(player.getYRot() - yaw);
		int at = Mth.clamp(Math.round(turned / Finishers.CHOOSE_DEGREES * MARKS), -MARKS, MARKS);
		StringBuilder slider = new StringBuilder();
		for (int i = -MARKS; i <= MARKS; i++) {
			slider.append(i == at ? '◆' : '─');
		}
		String bar = slider.toString();
		int row = y + 12, barW = font.width(bar);
		graphics.text(font, bar, cx - barW / 2, row, 0xFFFFFFFF, true);
		String left = "◀ " + Component.translatable("hud.jaymospowers.takedowns.lethal").getString();
		String right = Component.translatable("hud.jaymospowers.takedowns.non_lethal").getString() + " ▶";
		graphics.text(font, left, cx - barW / 2 - 6 - font.width(left), row, lethal ? LETHAL : OFF, true);
		graphics.text(font, right, cx + barW / 2 + 6, row, quiet ? QUIET : OFF, true);
		String hint = Component.translatable("hud.jaymospowers.takedowns.turn").getString();
		graphics.text(font, hint, cx - font.width(hint) / 2, row + 12, 0xFFB0B0B0, true);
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
