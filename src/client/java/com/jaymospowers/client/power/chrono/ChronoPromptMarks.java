package com.jaymospowers.client.power.chrono;

import com.jaymospowers.client.combat.GuardKeyClient;
import com.jaymospowers.client.combat.IncomingBlowsClient;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Time Flow's counter marks (docs/Crowd-Fights-Plan.md, step 1; Andy: "especially Chrono's Time Flow, with button
 * indicators (prompts) over attackers"). Over every attacker whose blow time is holding on you ({@link ChronoFlow#MARKS}):
 * a diamond with your guard key in it, its edge running out from the top down both sides as the moment to answer does, and
 * gold in its last stretch. Only you see them. One press of the key answers them all. The edge is out a little early by your
 * own ping, as the incoming-blow cue is, since your press reaches the server that much later.
 */
final class ChronoPromptMarks {
	/** Pale, and the gold of the last {@link #LAST_TICKS}; the spent edge's alpha, the key's backing. */
	private static final int PALE = 0xFFF4FF, GOLD = 0xFFC940, SPENT_ALPHA = 70, BACK = 0x90000000;
	private static final float LAST_TICKS = 4.0F;
	/** How far over the head it sits, its half height, its least half width, and the room beside the key's name (blocks). */
	private static final double LIFT = 0.5, HALF_HEIGHT = 0.28, HALF_WIDTH = 0.28, ROOM = 0.2;
	/** The key's name: blocks a pixel. */
	private static final float TEXT = 0.02F;
	/** It pops in over this long (ticks). */
	private static final float POP = 3.0F;
	/** In first person it's kept no higher over your eyes than this slope, so a foe close in or huge still has it in view. */
	private static final double FIRST_PERSON_SLOPE = 0.45;

	private ChronoPromptMarks() {
	}

	/** Level render: the mark over each attacker held off you. */
	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		List<ChronoFlow.Mark> marks = player == null ? null : player.getAttached(ChronoFlow.MARKS);
		KeyMapping key = GuardKeyClient.key();
		if (marks == null || key == null) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float now = player.level().getGameTime() + partialTick;
		int ping = IncomingBlowsClient.pingTicks(minecraft, player);
		Font font = minecraft.font;
		FormattedCharSequence name = key.getTranslatedKeyMessage().getVisualOrderText();
		for (ChronoFlow.Mark mark : marks) {
			float left = mark.due() - ping - now;
			if (left > 0.0F && player.level().getEntity(mark.attacker()) instanceof LivingEntity attacker && !attacker.isInvisibleTo(player)) {
				draw(context, minecraft, attacker, font, name, left, ChronoFlow.PARRY_WINDOW - ping, partialTick);
			}
		}
	}

	private static void draw(LevelRenderContext context, Minecraft minecraft, LivingEntity attacker, Font font, FormattedCharSequence name, float left,
		float whole, float partialTick) {
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Vec3 c = attacker.getPosition(partialTick).add(0.0, attacker.getBbHeight() + LIFT, 0.0).subtract(camera);
		double flat = c.horizontalDistance();
		if (flat < 1.0E-3) {
			return;
		}
		if (minecraft.options.getCameraType().isFirstPerson() && c.y > flat * FIRST_PERSON_SLOPE) {
			// lowered into view, and brought to the near side of the body it would be inside
			double near = Math.max(0.5, (flat - attacker.getBbWidth() * 0.75) / flat);
			c = new Vec3(c.x * near, flat * near * FIRST_PERSON_SLOPE, c.z * near);
		}
		float pop = Mth.clamp((whole - left) / POP, 0.0F, 1.0F);
		double grow = 0.6 + 0.4 * pop;
		Vec3 right = new Vec3(-c.z, 0.0, c.x).normalize();
		Vec3 w = right.scale(Math.max(HALF_WIDTH, font.width(name) * TEXT * 0.5 + ROOM) * grow);
		Vec3 h = new Vec3(0.0, HALF_HEIGHT * grow, 0.0);
		Vec3 top = c.add(h), bottom = c.subtract(h), one = c.add(w), other = c.subtract(w);
		float share = Mth.clamp(left / Math.max(1.0F, whole), 0.0F, 1.0F);
		int bright = ARGB.color(255, left <= LAST_TICKS ? GOLD : PALE), spent = ARGB.color(SPENT_ALPHA, PALE);
		float line = minecraft.gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth * 2.5F;
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
			// what's left is the lower part of the edge: it runs out from the top, down both sides
			side(buffer, pose, top, one, bottom, 1.0F - share, bright, spent, line);
			side(buffer, pose, top, other, bottom, 1.0F - share, bright, spent, line);
		});
		poseStack.pushPose();
		poseStack.translate(c.x, c.y, c.z);
		poseStack.rotate(context.levelState().cameraRenderState.orientation);
		float size = TEXT * (float)grow;
		poseStack.scale(size, -size, size);
		context.submitNodeCollector().submitText(poseStack, -font.width(name) / 2.0F, -font.lineHeight / 2.0F + 0.5F, name, false,
			Font.DisplayMode.NORMAL, 0xF000F0, bright, BACK, 0);
		poseStack.popPose();
	}

	/** One side of the edge, from {@code top} by {@code corner} to {@code bottom}: spent for {@code gone} of its way, bright after. */
	private static void side(VertexConsumer buffer, PoseStack.Pose pose, Vec3 top, Vec3 corner, Vec3 bottom, float gone, int bright, int spent, float line) {
		leg(buffer, pose, top, corner, Mth.clamp(gone * 2.0F, 0.0F, 1.0F), bright, spent, line);
		leg(buffer, pose, corner, bottom, Mth.clamp(gone * 2.0F - 1.0F, 0.0F, 1.0F), bright, spent, line);
	}

	private static void leg(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, float gone, int bright, int spent, float line) {
		Vec3 at = from.lerp(to, gone);
		Vec3 n = to.subtract(from).normalize();
		if (gone > 0.0F) {
			vertex(buffer, pose, from, n, spent, line);
			vertex(buffer, pose, at, n, spent, line);
		}
		if (gone < 1.0F) {
			vertex(buffer, pose, at, n, bright, line);
			vertex(buffer, pose, to, n, bright, line);
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Vec3 n, int color, float line) {
		buffer.addVertex(pose, (float)at.x, (float)at.y, (float)at.z).setColor(color).setNormal(pose, (float)n.x, (float)n.y, (float)n.z).setLineWidth(line);
	}
}
