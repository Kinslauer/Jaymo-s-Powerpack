package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Surroundings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The scanner's dev view ({@link Surroundings.View}), drawn on the screen of an operator spectator (or anyone in a dev game)
 * and nobody else's: each villager's sweep round it, its rays out to where each stopped (grey, still being cast pale blue),
 * a cross on everything it saw coloured by kind with its score over it (green worth going to, red to keep clear of, grey
 * nothing; the best few larger and bright), and over its head what it means to do and how far along its sweep is. In the top
 * left corner: what the scanner cost the server in the last second (rays a tick against the budget, time a tick on average
 * and at worst, sweeps finished, turns that waited on the budget, villagers mid-sweep).
 */
public final class ScanViewClient {
	/** A view stays this long (ticks) after the last one came. */
	static final int STALE_TICKS = 4 * 5;
	/** A cross's size (the best few's), the lines' width, the words' scale and how far over a thing its score floats (blocks). */
	static final double CROSS = 0.2, TOP_CROSS = 0.35, LINE_WIDTH = 1.5, LABEL_RISE = 0.45, HEAD_RISE = 0.9;
	static final float TEXT_SCALE = 0.02F;
	static final int RAY = 0x60B0B0B0, RAY_NEW = 0x9080C0FF, GOOD = 0xFF60FF60, BAD = 0xFFFF5050, NOTHING = 0xFF9A9A9A, WORDS = 0xFFFFFFFF;
	/** Each kind's colour (Surroundings.Kind order). */
	static final int[] KIND = {0xFFFFB040, 0xFFE0E060, 0xFF4080FF, 0xFFC080FF, 0xFFA07040, 0xFFC0A060, 0xFF60E0E0, 0xFFFF90C0, 0xFFFFFFFF,
		0xFFFF6020, 0xFFFF2020};

	private static Surroundings.@Nullable View view;
	private static long viewAt;

	private ScanViewClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Surroundings.View.TYPE, (payload, context) -> context.client().execute(() -> {
			ClientLevel level = context.client().level;
			view = level == null || payload.npcs().isEmpty() && payload.rays() == 0 && payload.sweeps() == 0 && payload.nanos() == 0L ? null : payload;
			viewAt = level == null ? 0L : level.getGameTime();
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> view = null);
		LevelRenderEvents.COLLECT_SUBMITS.register(ScanViewClient::render);
		HudElementRegistry.addLast(JaymosKingdoms.id("scan_view"), (HudElement) ScanViewClient::hud);
	}

	private static Surroundings.@Nullable View shown() {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		Surroundings.View shown = view;
		if (shown == null || level == null || minecraft.player == null || !minecraft.player.isSpectator() || level.getGameTime() - viewAt > STALE_TICKS) {
			return null;
		}
		return shown;
	}

	private static void render(LevelRenderContext context) {
		Surroundings.View shown = shown();
		if (shown == null || shown.npcs().isEmpty()) {
			return;
		}
		CameraRenderState camera = context.levelState().cameraRenderState;
		Vec3 cam = camera.pos;
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
			for (Surroundings.Npc npc : shown.npcs()) {
				Vec3 eye = new Vec3(npc.x(), npc.y(), npc.z()).subtract(cam);
				for (int i = 0; i < npc.lengths().length && i < Surroundings.RAYS.length; i++) {
					float length = npc.lengths()[i];
					if (length > 0F) {
						line(buffer, pose, eye, eye.add(Surroundings.RAYS[i].scale(length)), npc.done() ? RAY : RAY_NEW);
					}
				}
				for (Surroundings.Hit hit : npc.hits()) {
					Vec3 at = new Vec3(hit.x(), hit.y(), hit.z()).subtract(cam);
					int colour = hit.kind() >= 0 && hit.kind() < KIND.length ? KIND[hit.kind()] : WORDS;
					cross(buffer, pose, at, hit.top() ? TOP_CROSS : CROSS, hit.top() ? colour : colour & 0x90FFFFFF);
					if (hit.top()) {
						line(buffer, pose, eye, at, colour & 0x80FFFFFF);
					}
				}
			}
		});
		for (Surroundings.Npc npc : shown.npcs()) {
			for (Surroundings.Hit hit : npc.hits()) {
				String kind = hit.kind() >= 0 && hit.kind() < Surroundings.Kind.values().length ? Surroundings.Kind.values()[hit.kind()].key() : "?";
				int colour = hit.score() > 0.05F ? GOOD : hit.score() < -0.05F ? BAD : NOTHING;
				label(context, camera, new Vec3(hit.x(), hit.y() + LABEL_RISE, hit.z()).subtract(cam),
					List.of(Component.literal(kind + " " + String.format(Locale.ROOT, "%+.1f", hit.score()))), colour, hit.top() ? 1.3F : 1.0F);
			}
			List<Component> lines = new ArrayList<>();
			lines.add(Component.literal(npc.pick().isEmpty() ? (npc.done() ? "nothing worth doing" : "looking about") : "-> " + npc.pick()));
			lines.add(Component.literal((npc.done() ? "swept " : "sweeping ") + npc.cast() + "/" + Surroundings.RAYS.length + " rays, " + npc.hits().size() + " seen"));
			label(context, camera, new Vec3(npc.x(), npc.y() + HEAD_RISE, npc.z()).subtract(cam), lines, WORDS, 1.0F);
		}
	}

	/** The cost in the top left corner. */
	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Surroundings.View shown = shown();
		Minecraft minecraft = Minecraft.getInstance();
		if (shown == null) {
			return;
		}
		Font font = minecraft.font;
		int ticks = Math.max(1, shown.ticks());
		String[] lines = {
			"NPC scanner (last second)",
			String.format(Locale.ROOT, "rays %.1f/tick of %d budget", shown.rays() / (float) ticks, shown.budget()),
			String.format(Locale.ROOT, "time %.1f us/tick avg, %.1f us worst", shown.nanos() / 1000.0 / ticks, shown.worst() / 1000.0),
			String.format(Locale.ROOT, "sweeps %d, waited %d, mid-sweep %d", shown.sweeps(), shown.waited(), shown.scanning())
		};
		int x = 4, y = 4, width = 0;
		for (String line : lines) {
			width = Math.max(width, font.width(line));
		}
		graphics.fill(x - 2, y - 2, x + width + 2, y + lines.length * (font.lineHeight + 1) + 1, HudStyle.PLATE_SOFT);
		for (int i = 0; i < lines.length; i++) {
			graphics.text(font, lines[i], x, y + i * (font.lineHeight + 1), i == 0 ? 0xFFFFE040 : WORDS);
		}
	}

	private static void cross(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, double size, int colour) {
		line(buffer, pose, c.add(size, 0.0, 0.0), c.add(-size, 0.0, 0.0), colour);
		line(buffer, pose, c.add(0.0, size, 0.0), c.add(0.0, -size, 0.0), colour);
		line(buffer, pose, c.add(0.0, 0.0, size), c.add(0.0, 0.0, -size), colour);
	}

	private static void line(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, int colour) {
		Vec3 d = to.subtract(from);
		double length = d.length();
		if (length < 1.0E-4) {
			return;
		}
		float nx = (float) (d.x / length), ny = (float) (d.y / length), nz = (float) (d.z / length);
		buffer.addVertex(pose, (float) from.x, (float) from.y, (float) from.z).setColor(colour).setNormal(pose, nx, ny, nz).setLineWidth((float) LINE_WIDTH);
		buffer.addVertex(pose, (float) to.x, (float) to.y, (float) to.z).setColor(colour).setNormal(pose, nx, ny, nz).setLineWidth((float) LINE_WIDTH);
	}

	/** Words facing the camera at {@code at} (camera-relative), the last line just over it. */
	private static void label(LevelRenderContext context, CameraRenderState camera, Vec3 at, List<Component> lines, int colour, float scale) {
		Font font = Minecraft.getInstance().font;
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.translate(at.x, at.y, at.z);
		poseStack.rotate(camera.orientation);
		poseStack.scale(TEXT_SCALE * scale, -TEXT_SCALE * scale, TEXT_SCALE * scale);
		int step = font.lineHeight + 1, n = lines.size();
		for (int i = 0; i < n; i++) {
			FormattedCharSequence words = lines.get(i).getVisualOrderText();
			float x = -font.width(words) / 2.0F, y = (i - (n - 1)) * step;
			context.submitNodeCollector().submitText(poseStack, x, y, words, false, Font.DisplayMode.SEE_THROUGH, 0xF000F0, colour, 0x80000000, 0);
		}
		poseStack.popPose();
	}
}
