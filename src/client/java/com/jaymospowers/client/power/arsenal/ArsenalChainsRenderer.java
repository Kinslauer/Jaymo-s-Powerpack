package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.armory.ChainStrips;
import com.jaymospowers.power.arsenal.ArsenalChains;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Draws Rift Chains for everyone in view: three small rifts around the bound creature with chains shooting out of them
 * onto it; once it's yanked, the rifts close and one chain runs from the caster's hand to it.
 */
final class ArsenalChainsRenderer {
	private static final Identifier CHAIN_TEXTURE = Identifier.withDefaultNamespace("textures/block/iron_chain.png");
	/** One run of the iron chain texture over this length (its strips 3 px of 16 of that wide): links a little bigger than a chain block's. */
	private static final double TILE = 1.1;
	private static final double RIFT_RADIUS = 0.42;
	private static final float RIFT_OPEN = 3.0F, RIFT_CLOSE = 5.0F;

	private ArsenalChainsRenderer() {
	}

	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (Entity entity : level.entitiesForRendering()) {
			if (entity instanceof Player owner) {
				ArsenalChains.Anchor anchor = owner.getAttached(ArsenalChains.ANCHOR);
				if (anchor != null && owner.position().distanceToSqr(camera) <= 64.0 * 64.0) {
					Vec3 to = anchor.pos();
					Vec3 hand = ArsenalArmPose.handPos(owner, partialTick);
					float t = level.getGameTime() - anchor.start() + partialTick;
					float open = Mth.clamp(t / RIFT_OPEN, 0.0F, 1.0F);
					chain(context, hand, to, camera);
					Vec3 normal = hand.subtract(to);
					if (normal.lengthSqr() > 1.0E-4) {
						normal = normal.normalize();
						Vec3 right = normal.cross(new Vec3(0.0, 1.0, 0.0));
						right = right.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
						Vec3 up = right.cross(normal).normalize();
						RiftPortals.disc(context.submitNodeCollector(), context.poseStack(), to.subtract(camera), right, up, normal,
							RIFT_RADIUS * open, RIFT_RADIUS * open, t * 0.15, false);
					}
				}
			}
			ArsenalChains.Chained chained = entity.getAttached(ArsenalChains.CHAINED);
			if (chained == null || entity.position().distanceToSqr(camera) > 64.0 * 64.0) {
				continue;
			}
			float t = level.getGameTime() - chained.start() + partialTick;
			Vec3 body = entity.getPosition(partialTick).add(0.0, entity.getBbHeight() * 0.55, 0.0);
			float open;
			if (chained.yank() == 0L) {
				open = Mth.clamp(t / RIFT_OPEN, 0.0F, 1.0F);
				float reach = Mth.clamp(t / ArsenalChains.SHOOT, 0.0F, 1.0F);
				for (int i = 0; i < 3; i++) {
					Vec3 rift = chained.rift(i, entity.getBbHeight());
					chain(context, rift, rift.lerp(body, reach), camera);
				}
			} else {
				float since = level.getGameTime() - chained.yank() + partialTick;
				open = 1.0F - Mth.clamp(since / RIFT_CLOSE, 0.0F, 1.0F);
				if (level.getEntity(chained.owner()) instanceof Player owner) {
					chain(context, ArsenalArmPose.handPos(owner, partialTick), body, camera);
				}
			}
			if (open > 0.01F) {
				for (int i = 0; i < 3; i++) {
					Vec3 rift = chained.rift(i, entity.getBbHeight());
					Vec3 normal = body.subtract(rift).normalize();
					Vec3 right = normal.cross(new Vec3(0.0, 1.0, 0.0));
					right = right.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
					Vec3 up = right.cross(normal).normalize();
					RiftPortals.disc(context.submitNodeCollector(), context.poseStack(), rift.subtract(camera), right, up, normal,
						RIFT_RADIUS * open, RIFT_RADIUS * open, t * 0.15 + i, false);
				}
			}
		}
	}

	/**
	 * A chain from {@code from} to {@code to}, drawn taut (the rifts shoot it, the yank pulls it) as two crossed strips of
	 * the iron chain ({@link ChainStrips}, after Connectible Chains), glowing: one piece of geometry for the whole chain
	 * instead of an item sprite every third of a block.
	 */
	private static void chain(LevelRenderContext context, Vec3 from, Vec3 to, Vec3 camera) {
		if (to.distanceToSqr(from) < 0.05 * 0.05) {
			return;
		}
		Vec3[] line = {from.subtract(camera), to.subtract(camera)};
		int[] light = {RiftPortals.FULL_BRIGHT, RiftPortals.FULL_BRIGHT};
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(CHAIN_TEXTURE),
			(pose, buffer) -> ChainStrips.draw(buffer, pose, line, light, TILE));
	}
}
