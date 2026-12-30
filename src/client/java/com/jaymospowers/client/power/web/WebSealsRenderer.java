package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.WebSeals;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The web over a door, a chest, a lever or a hung item ({@link WebSeals}): the webbing a wrapped-up body wears
 * ({@link WebbedLook}), drawn over the block's own box, or as a splat on the wall behind an item. From {@link WebLineRenderer}.
 */
final class WebSealsRenderer {
	/** Further off than this (blocks) it isn't drawn. */
	private static final double FAR = 64.0;
	/** How far off the block the web lies, and off a small thing like a button (blocks): that much more shows past its edges. */
	private static final double OFF = 0.012, OFF_SMALL = 0.12;
	/** Half a hung item's splat (blocks). */
	private static final double SPLAT = 0.42;
	private static final int PALE = 0xF2FFFFFF, DARK = 0xF22A2A30;

	private WebSealsRenderer() {
	}

	static void render(LevelRenderContext context, ClientLevel level, Vec3 camera) {
		List<WebSeals.Mark> marks = level.getAttached(WebSeals.MARKS);
		if (marks == null || marks.isEmpty()) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(WebbedLook.SKINS[2]), (pose, buffer) -> {
			for (WebSeals.Mark mark : marks) {
				if (mark.at().distanceToSqr(camera) > FAR * FAR) {
					continue;
				}
				int color = mark.dark() ? DARK : PALE;
				if (mark.item()) {
					splat(pose, buffer, level, mark, camera, color);
					continue;
				}
				BlockPos pos = mark.pos();
				BlockState state = level.getBlockState(pos);
				box(pose, buffer, level, pos, state, camera, color);
				BlockPos other = WebSeals.other(state, pos);
				if (other != null) {
					box(pose, buffer, level, other, level.getBlockState(other), camera, color);
				}
			}
		});
	}

	private static void box(PoseStack.Pose pose, VertexConsumer buffer, ClientLevel level, BlockPos pos, BlockState state, Vec3 camera, int color) {
		VoxelShape shape = state.getShape(level, pos);
		if (shape.isEmpty()) {
			return;
		}
		AABB bounds = shape.bounds();
		boolean small = Math.max(bounds.getXsize(), Math.max(bounds.getYsize(), bounds.getZsize())) < 0.7;
		AABB box = bounds.inflate(small ? OFF_SMALL : OFF).move(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
		int light = LightCoordsUtil.getLightCoords(level, pos);
		for (Direction side : Direction.values()) {
			face(pose, buffer, box, side, light, color);
		}
	}

	/** One side of {@code box}, its web a block to a sheet. */
	private static void face(PoseStack.Pose pose, VertexConsumer buffer, AABB box, Direction side, int light, int color) {
		Vec3 out = side.getUnitVec3();
		Vec3 across = side.getAxis() == Direction.Axis.Y ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-out.z, 0.0, out.x);
		Vec3 up = side.getAxis() == Direction.Axis.Y ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0);
		Vec3 half = new Vec3(box.getXsize(), box.getYsize(), box.getZsize()).scale(0.5);
		double deep = Math.abs(out.dot(half)), wide = Math.abs(across.x * half.x) + Math.abs(across.z * half.z), tall = Math.abs(up.y * half.y) + Math.abs(up.z * half.z);
		quad(pose, buffer, box.getCenter().add(out.scale(deep)), across.scale(wide), up.scale(tall), out, (float)(wide * 2.0), (float)(tall * 2.0), light, color);
	}

	private static void splat(PoseStack.Pose pose, VertexConsumer buffer, ClientLevel level, WebSeals.Mark mark, Vec3 camera, int color) {
		Direction side = Direction.from3DDataValue(mark.face());
		Vec3 out = side.getUnitVec3();
		Vec3 across = side.getAxis() == Direction.Axis.Y ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-out.z, 0.0, out.x);
		Vec3 up = side.getAxis() == Direction.Axis.Y ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0);
		Vec3 at = mark.at().subtract(camera);
		int light = LightCoordsUtil.getLightCoords(level, mark.pos());
		// one sheet on the wall behind it, one over the front of it
		quad(pose, buffer, at.subtract(out.scale(0.14)), across.scale(SPLAT), up.scale(SPLAT), out, 0.9F, 0.9F, light, color);
		quad(pose, buffer, at.add(out.scale(0.12)), across.scale(SPLAT * 0.7), up.scale(SPLAT * 0.7), out, 0.6F, 0.6F, light, color);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer buffer, Vec3 at, Vec3 across, Vec3 up, Vec3 out, float u, float v, int light, int color) {
		corner(pose, buffer, at.subtract(across).subtract(up), out, 0.0F, v, light, color);
		corner(pose, buffer, at.add(across).subtract(up), out, u, v, light, color);
		corner(pose, buffer, at.add(across).add(up), out, u, 0.0F, light, color);
		corner(pose, buffer, at.subtract(across).add(up), out, 0.0F, 0.0F, light, color);
	}

	private static void corner(PoseStack.Pose pose, VertexConsumer buffer, Vec3 at, Vec3 out, float u, float v, int light, int color) {
		buffer.addVertex(pose, (float)at.x, (float)at.y, (float)at.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
			.setNormal(pose, (float)out.x, (float)out.y, (float)out.z);
	}
}
