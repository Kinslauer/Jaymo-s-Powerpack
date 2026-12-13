package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The suit's heads-up display, drawn over your view while you're suited up: corner brackets like the edge
 * of a visor, a compass along the top, your height and speed on the left, what you're looking at on the
 * right, and warnings in the middle ("PULL UP" when you're gliding into the ground, low health). It boots
 * up when the helmet seals ("NANOSUIT ONLINE").
 */
public final class SuitHud {
	private SuitHud() {
	}

	private static final int OWN = 0xD27FFF;
	/** The display's color this frame: nanite cyan, or the suit's own lights (see SuitColors), made light enough to read. */
	private static int CYAN = OWN;
	private static final int AMBER = 0xFFC040;
	private static final int RED = 0xFF4040;
	private static final String[] POINTS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

	private static Vec3 lastPos = Vec3.ZERO;
	private static long lastNanos;
	private static double speed;

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_hud"), SuitHud::draw);
	}

	private static void draw(final GuiGraphicsExtractor graphics, final DeltaTracker delta) {
		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer player = minecraft.player;
		if (player == null || !NanoSettings.enabled) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		// the helmet's display: only while the helmet is called on (and from when it was)
		final SuitLook.Pose pose = SuitLook.update(player).piece(com.jaymospowers.power.nanite.form.SuitRules.bit(net.minecraft.world.entity.EquipmentSlot.HEAD));
		if (!state.suited() || !pose.on()) {
			return;
		}
		// boots up once the helmet has sealed
		final float shown = smooth((pose.seconds() - 0.85F) / 0.5F);
		if (shown <= 0.0F) {
			return;
		}
		CYAN = hudColor(com.jaymospowers.power.nanite.form.SuitColors.of(player));
		final Font font = minecraft.font;
		final int w = graphics.guiWidth();
		final int h = graphics.guiHeight();
		final int line = alpha(CYAN, 0.75F * shown);
		final int text = alpha(CYAN, 0.95F * shown);
		final int dim = alpha(CYAN, 0.55F * shown);

		// the visor's edge: corner brackets and a faint tint along the top and bottom
		graphics.fillGradient(0, 0, w, 18, alpha(CYAN, 0.10F * shown), alpha(CYAN, 0.0F));
		graphics.fillGradient(0, h - 18, w, h, alpha(CYAN, 0.0F), alpha(CYAN, 0.10F * shown));
		final int m = 8;
		final int arm = 16;
		graphics.horizontalLine(m, m + arm, m, line);
		graphics.verticalLine(m, m, m + arm, line);
		graphics.horizontalLine(w - m - arm, w - m, m, line);
		graphics.verticalLine(w - m, m, m + arm, line);
		graphics.horizontalLine(m, m + arm, h - m, line);
		graphics.verticalLine(m, h - m - arm, h - m, line);
		graphics.horizontalLine(w - m - arm, w - m, h - m, line);
		graphics.verticalLine(w - m, h - m - arm, h - m, line);

		// the compass along the top: which way you're facing (0 = north)
		final float heading = Mth.wrapDegrees(player.getYRot(delta.getGameTimeDeltaPartialTick(false)) + 180.0F + 360.0F) % 360.0F;
		final float headingPositive = heading < 0.0F ? heading + 360.0F : heading;
		final int cx = w / 2;
		final int top = 6;
		final int half = 70;
		graphics.horizontalLine(cx - half, cx + half, top + 9, dim);
		for (int deg = 0; deg < 360; deg += 15) {
			float d = deg - headingPositive;
			d = (d + 540.0F) % 360.0F - 180.0F;
			final int x = cx + Math.round(d * 1.4F);
			if (Math.abs(x - cx) > half) {
				continue;
			}
			final boolean point = deg % 45 == 0;
			graphics.verticalLine(x, top + (point ? 5 : 7), top + 9, point ? line : dim);
			if (point) {
				final String label = POINTS[deg / 45];
				graphics.text(font, label, x - font.width(label) / 2, top - 4, deg % 90 == 0 ? text : dim, false);
			}
		}
		graphics.verticalLine(cx, top + 9, top + 14, text);
		final String degrees = Math.round(headingPositive) % 360 + "°";
		graphics.text(font, degrees, cx - font.width(degrees) / 2, top + 15, text, false);

		// height and speed on the left
		final long now = System.nanoTime();
		final Vec3 pos = player.position();
		if (lastNanos != 0L) {
			final double dt = Math.max(1.0E-3, (now - lastNanos) / 1.0E9);
			final double moved = Math.sqrt(Math.pow(pos.x - lastPos.x, 2) + Math.pow(pos.y - lastPos.y, 2) + Math.pow(pos.z - lastPos.z, 2));
			speed += (Math.min(moved / dt, 200.0) - speed) * Math.min(1.0, dt * 4.0);
		}
		lastPos = pos;
		lastNanos = now;
		final int left = 14;
		final int mid = h / 2 - 16;
		graphics.text(font, "ALT " + Mth.floor(pos.y), left, mid, text, false);
		graphics.text(font, String.format("SPD %.1f", speed), left, mid + 11, text, false);
		graphics.text(font, "ARM " + player.getArmorValue(), left, mid + 22, dim, false);
		if (state.form() == NanoForm.THRUST) {
			// the thrust gauge: how hard the jets are pushing (the boosters fill the last third)
			final float power = com.jaymospowers.power.nanite.form.ThrustRules.power(speed / 20.0) / 2.0F;
			final int bar = 44;
			graphics.text(font, "THR", left, mid + 33, text, false);
			final int bx = left + font.width("THR ") + 1;
			graphics.fill(bx, mid + 34, bx + bar, mid + 40, alpha(CYAN, 0.18F * shown));
			graphics.fill(bx, mid + 34, bx + Math.max(2, Math.round(bar * Mth.clamp(0.08F + power * 0.92F, 0.0F, 1.0F))), mid + 40,
				alpha(power > 0.55F ? AMBER : CYAN, 0.85F * shown));
		}

		// what you're looking at, on the right
		final String[] target = target(minecraft, player, delta.getGameTimeDeltaPartialTick(false));
		if (target != null) {
			for (int i = 0; i < target.length; i++) {
				graphics.text(font, target[i], w - 14 - font.width(target[i]), mid + i * 11, i == 0 ? text : dim, false);
			}
		}

		// warnings, below the crosshair
		final boolean flash = (now / 250_000_000L) % 2 == 0;
		String warning = null;
		int color = RED;
		if (diving(minecraft, player, state)) {
			warning = com.jaymospowers.power.nanite.Txt.s("hud.pull_up", "PULL UP");
		} else if (player.getHealth() <= 6.0F) {
			warning = com.jaymospowers.power.nanite.Txt.s("hud.low_health", "LOW HEALTH");
			color = AMBER;
		}
		if (warning != null && flash) {
			graphics.text(font, warning, cx - font.width(warning) / 2, h / 2 + 14, alpha(color, shown), true);
		}
		// booting up
		final float boot = pose.seconds() - 0.85F;
		if (boot < 1.6F) {
			final String online = com.jaymospowers.power.nanite.Txt.s("hud.online", "NANOSUIT ONLINE");
			final float a = smooth(boot / 0.2F) * (1.0F - smooth((boot - 1.1F) / 0.5F));
			graphics.text(font, online, cx - font.width(online) / 2, h / 2 - 30, alpha(CYAN, a), false);
		}
	}

	/** A line or two about what you're looking at: a creature's name, health and distance, or a block's name and distance. */
	private static String[] target(final Minecraft minecraft, final LocalPlayer player, final float partialTicks) {
		final HitResult hit = minecraft.hitResult;
		if (hit instanceof EntityHitResult entityHit) {
			final Entity entity = entityHit.getEntity();
			final double distance = player.getEyePosition(partialTicks).distanceTo(entity.position());
			if (entity instanceof LivingEntity living) {
				return new String[] {living.getName().getString(), String.format("%.0f/%.0f HP  %.1fm", living.getHealth(), living.getMaxHealth(), distance)};
			}
			return new String[] {entity.getName().getString(), String.format("%.1fm", distance)};
		}
		final Vec3 eye = player.getEyePosition(partialTicks);
		final BlockHitResult block = player.level().clip(new ClipContext(eye, eye.add(player.getViewVector(partialTicks).scale(64.0)),
			ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		if (block.getType() == HitResult.Type.BLOCK) {
			final String name = player.level().getBlockState(block.getBlockPos()).getBlock().getName().getString();
			return new String[] {name, String.format("%.1fm", eye.distanceTo(block.getLocation()))};
		}
		return null;
	}

	/** Gliding fast toward the ground with little time left to pull up. */
	private static boolean diving(final Minecraft minecraft, final LocalPlayer player, final NanoState state) {
		if (!player.isFallFlying() && state.form() != NanoForm.GLIDER && state.form() != NanoForm.THRUST) {
			return false;
		}
		final Vec3 velocity = player.getDeltaMovement().scale(20.0);
		final double speedNow = velocity.length();
		if (speedNow < 8.0 || velocity.y > -2.0) {
			return false;
		}
		final Vec3 from = player.position();
		final BlockHitResult hit = player.level().clip(new ClipContext(from, from.add(velocity.scale(1.2)),
			ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
		return hit.getType() == HitResult.Type.BLOCK;
	}

	private static int alpha(final int rgb, final float a) {
		return (Math.max(4, Math.round(Mth.clamp(a, 0.0F, 1.0F) * 255.0F)) << 24) | rgb;
	}

	private static float smooth(final float x) {
		if (x <= 0.0F) {
			return 0.0F;
		}
		if (x >= 1.0F) {
			return 1.0F;
		}
		return x * x * (3.0F - 2.0F * x);
	}

	/** The suit's lights as the display's color: a dye's light lifted toward white so it reads; too dark to read (black), cyan. */
	private static int hudColor(final int colors) {
		final int index = com.jaymospowers.power.nanite.form.SuitColors.lights(colors);
		if (index == 0) {
			return OWN;
		}
		final int rgb = com.jaymospowers.power.nanite.form.SuitColors.lightColor(index);
		final int r = (rgb >> 16) & 0xFF;
		final int g = (rgb >> 8) & 0xFF;
		final int b = rgb & 0xFF;
		if (Math.max(r, Math.max(g, b)) < 60) {
			return OWN;
		}
		return (r + (255 - r) * 35 / 100) << 16 | (g + (255 - g) * 35 / 100) << 8 | (b + (255 - b) * 35 / 100);
	}
}
