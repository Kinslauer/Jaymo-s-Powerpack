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
			biomeKey = null; // (so the helmet coming on shows where you are)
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
		// in the sky view the text gets a dark edge, and the compass a soft dark band, to read against a bright sky
		final float sky = SkyView.shown();
		final boolean edge = sky > 0.3F;
		if (sky > 0.01F) {
			for (int k = 0; k < 8; k++) {
				graphics.fill(cx - half - 4 - k * 2, top - 6, cx + half + 5 + k * 2, top + 24 - k, alpha(0x081420, 0.022F * sky * shown));
			}
		}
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
				graphics.text(font, label, x - font.width(label) / 2, top - 4, deg % 90 == 0 ? text : dim, edge);
			}
		}
		graphics.verticalLine(cx, top + 9, top + 14, text);
		final String degrees = Math.round(headingPositive) % 360 + "°";
		graphics.text(font, degrees, cx - font.width(degrees) / 2, top + 15, text, edge);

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
		graphics.text(font, "ALT " + Mth.floor(pos.y), left, mid, text, edge);
		// in the sky view: GND, your height over the ground under you
		final int more = sky > 0.01F ? 11 : 0;
		if (more > 0) {
			graphics.text(font, "GND " + SkyView.ground(), left, mid + 11, alpha(CYAN, 0.95F * shown * sky), edge);
		}
		graphics.text(font, String.format("SPD %.1f", speed), left, mid + 11 + more, text, edge);
		graphics.text(font, "ARM " + player.getArmorValue(), left, mid + 22 + more, dim, edge);
		int next = mid + 33 + more;
		// the time of day, where there is one (a 24-hour clock, the day starting at 6:00 like the game's)
		final String clock = clock(minecraft);
		if (clock != null) {
			graphics.text(font, "TIME " + clock, left, next, dim, edge);
			next += 11;
		}
		if (state.form() == NanoForm.THRUST) {
			// the thrust gauge: how hard the jets are pushing (the boosters fill the last third)
			final float power = com.jaymospowers.power.nanite.form.ThrustRules.power(speed / 20.0) / 2.0F;
			final int bar = 44;
			graphics.text(font, "THR", left, next, text, edge);
			final int bx = left + font.width("THR ") + 1;
			graphics.fill(bx, next + 1, bx + bar, next + 7, alpha(CYAN, 0.18F * shown));
			graphics.fill(bx, next + 1, bx + Math.max(2, Math.round(bar * Mth.clamp(0.08F + power * 0.92F, 0.0F, 1.0F))), next + 7,
				alpha(power > 0.55F ? AMBER : CYAN, 0.85F * shown));
		}
		// the name of a biome you've just come into, under the compass for a few seconds
		final float biome = biomeShown(minecraft, player);
		if (biome > 0.02F && biomeName != null) {
			graphics.text(font, biomeName, cx - font.width(biomeName) / 2, top + 27, alpha(CYAN, 0.95F * shown * biome), edge);
		}

		// what you're looking at, on the right
		final String[] target = target(minecraft, player, delta.getGameTimeDeltaPartialTick(false));
		if (target != null) {
			for (int i = 0; i < target.length; i++) {
				graphics.text(font, target[i], w - 14 - font.width(target[i]), mid + i * 11, i == 0 ? text : dim, edge);
			}
		}

		// the sky view: what's below, out in the open
		SkyView.draw(graphics, delta.getGameTimeDeltaPartialTick(false), cx, top, headingPositive, CYAN, shown);
		VisorZoom.draw(graphics, CYAN, shown);
		ThreatArrows.draw(graphics, delta.getGameTimeDeltaPartialTick(false), shown);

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

	/** Is this player's visor up: suited, with the suit's helmet called on (what the zoom's steps and the rangefinder go by)? */
	public static boolean visor(final net.minecraft.world.entity.player.@org.jspecify.annotations.Nullable Player player) {
		return player != null && NanoSettings.enabled && !player.isSpectator() && NanoAttachments.get(player).suited()
			&& (NanoAttachments.suitPieces(player)
				& com.jaymospowers.power.nanite.form.SuitRules.bit(net.minecraft.world.entity.EquipmentSlot.HEAD)) != 0;
	}

	/** What the visor calls something: its name, or the moss a sleeping Lurker passes for. */
	static String name(final Entity entity) {
		return com.jaymospowers.power.nanite.nest.Lurker.disguised(entity) ? com.jaymospowers.power.nanite.nest.NestBlocks.BLOOM_MOSS.getName().getString()
			: com.jaymospowers.core.Names.of(entity).getString();
	}

	/** The biome you're in (its name), when you came into it (System.nanoTime), and the one before (to notice a change). */
	private static net.minecraft.resources.@org.jspecify.annotations.Nullable ResourceKey<net.minecraft.world.level.biome.Biome> biomeKey;
	private static @org.jspecify.annotations.Nullable String biomeName;
	private static long biomeSince;
	/** How long a biome's name shows, and how long it takes to come and go (seconds). */
	private static final float BIOME_TIME = 4.0F;
	private static final float BIOME_FADE = 0.5F;

	/** "14:20", or null where there's no day (the Nether, the End) or with the clock switched off. */
	public static @org.jspecify.annotations.Nullable String clock(final Minecraft minecraft) {
		if (!NanoSettings.visorClock || minecraft.level == null || !minecraft.level.dimensionType().hasSkyLight()) {
			return null;
		}
		final long ofDay = Math.floorMod(minecraft.level.getOverworldClockTime(), 24000L);
		final int hour = (int) ((ofDay / 1000L + 6L) % 24L);
		final int minute = (int) (ofDay % 1000L * 60L / 1000L);
		return String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute);
	}

	/** How far the biome's name shows now (0 to 1): coming in when you come into a new biome (and when the suit comes on). */
	static float biomeShown(final Minecraft minecraft, final LocalPlayer player) {
		if (!NanoSettings.visorClock || minecraft.level == null) {
			biomeKey = null;
			return 0.0F;
		}
		final var holder = minecraft.level.getBiome(player.blockPosition());
		final var key = holder.unwrapKey().orElse(null);
		if (key == null) {
			return 0.0F;
		}
		final long now = System.nanoTime();
		if (!key.equals(biomeKey)) {
			biomeKey = key;
			biomeName = net.minecraft.network.chat.Component.translatable(net.minecraft.util.Util.makeDescriptionId("biome", key.identifier())).getString()
				.toUpperCase(java.util.Locale.ROOT);
			biomeSince = now;
		}
		final float t = (now - biomeSince) / 1.0E9F;
		if (t >= BIOME_TIME) {
			return 0.0F;
		}
		return smooth(t / BIOME_FADE) * (1.0F - smooth((t - (BIOME_TIME - BIOME_FADE)) / BIOME_FADE));
	}

	/** The biome's name as the visor shows it right now, or null (for tests). */
	public static @org.jspecify.annotations.Nullable String biomeName() {
		return biomeName;
	}

	/** Forgets the biome, so the next one shows its name (the suit coming on, or another world). */
	public static void forgetBiome() {
		biomeKey = null;
	}

	/** A line or two about what you're looking at: a creature's name, health and distance, or a block's name and distance. */
	private static String[] target(final Minecraft minecraft, final LocalPlayer player, final float partialTicks) {
		final HitResult hit = minecraft.hitResult;
		if (hit instanceof EntityHitResult entityHit) {
			final Entity entity = entityHit.getEntity();
			final double distance = player.getEyePosition(partialTicks).distanceTo(entity.position());
			if (entity instanceof LivingEntity living && !com.jaymospowers.power.nanite.nest.Lurker.disguised(entity)) {
				return new String[] {com.jaymospowers.core.Names.of(living).getString(), String.format("%.0f/%.0f HP  %.1fm", living.getHealth(), living.getMaxHealth(), distance)};
			}
			return new String[] {name(entity), String.format("%.1fm", distance)};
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

	/** This player's suit lights as a screen color (see hudColor). */
	public static int lightColor(final net.minecraft.world.entity.player.Player player) {
		return hudColor(com.jaymospowers.power.nanite.form.SuitColors.of(player));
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
