package com.jaymospowers.client.rig;

import com.jaymospowers.rig.RigOctoShapes;
import com.jaymospowers.rig.RigOctoWork;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Arm Build on the wearer's own client ({@link RigOctoWork}, {@link RigOctoShapes}): with a shape picked and the arms out,
 * right click on a block marks the shape's first point (the block you click if it's free, else the space by the face
 * you click), sparks trace the shape from there to where you aim, and a second right click sends it to be built. Aimed
 * at open air, the second point hangs as far out as the first. Sneak + right click lets the first point go. Right
 * clicks at blocks go to the arms while a shape is picked, so nothing is placed or opened by hand meanwhile.
 */
public final class RigOctoBuildClient {
	/** How often the sparks are redrawn (ticks). */
	static final int SPARK_EVERY = 3;

	private static @Nullable BlockPos first;
	private static int shapeWas;
	/** Set once a right click is taken: the button must come up before the next counts (held, it repeats). */
	private static boolean waitRelease;

	private RigOctoBuildClient() {
	}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!level.isClientSide() || player != Minecraft.getInstance().player || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			int shape = RigOctoWork.shape(player);
			if (!RigOctoShapes.is(shape)) {
				return InteractionResult.PASS;
			}
			if (hand == InteractionHand.MAIN_HAND) {
				click((LocalPlayer)player, shape, hit);
			}
			return InteractionResult.FAIL;
		});
		ClientTickEvents.END_CLIENT_TICK.register(RigOctoBuildClient::tick);
	}

	private static void click(LocalPlayer player, int shape, BlockHitResult hit) {
		if (waitRelease) {
			return;
		}
		waitRelease = true;
		if (player.isShiftKeyDown()) {
			if (first != null) {
				first = null;
				player.playSound(SoundEvents.PISTON_CONTRACT, 0.4F, 0.7F);
			}
			return;
		}
		BlockPos at = spot(player, hit);
		if (first == null) {
			first = at;
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
			player.playSound(SoundEvents.PISTON_EXTEND, 0.4F, 1.6F);
			return;
		}
		ClientPlayNetworking.send(new RigOctoWork.Build(shape, first, at));
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
		first = null;
	}

	/** Where a click at {@code hit} puts a point: the block itself if a block could go there (grass, snow), else by its face. */
	private static BlockPos spot(LocalPlayer player, BlockHitResult hit) {
		BlockPos pos = hit.getBlockPos();
		return player.level().getBlockState(pos).canBeReplaced() ? pos : pos.relative(hit.getDirection());
	}

	/** Where the second point would go now: the spot you aim at, or, at open air, as far out along your look as the first. */
	private static @Nullable BlockPos aimed(LocalPlayer player) {
		HitResult hit = player.pick(RigOctoWork.buildReach(player), 1.0F, false);
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			return spot(player, block);
		}
		if (first == null) {
			return null;
		}
		Vec3 eye = player.getEyePosition();
		double out = Math.min(RigOctoWork.buildReach(player), Math.max(1.5, Math.sqrt(eye.distanceToSqr(Vec3.atCenterOf(first)))));
		return BlockPos.containing(eye.add(player.getViewVector(1.0F).scale(out)));
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (waitRelease && !minecraft.options.keyUse.isDown()) {
			waitRelease = false;
		}
		int shape = player == null ? 0 : RigOctoWork.shape(player);
		if (shape != shapeWas) {
			// a new shape, or Arm Build put away (or the arms in): start over
			shapeWas = shape;
			first = null;
		}
		if (player == null || !RigOctoShapes.is(shape) || minecraft.level == null || minecraft.gui.screen() != null
			|| minecraft.level.getGameTime() % SPARK_EVERY != 0) {
			return;
		}
		BlockPos at = aimed(player);
		if (at == null) {
			return;
		}
		ClientLevel level = minecraft.level;
		if (first == null) {
			// where the first point would go
			spark(level, at);
			return;
		}
		for (BlockPos pos : RigOctoShapes.blocks(shape, first, at)) {
			if (level.getBlockState(pos).canBeReplaced()) {
				spark(level, pos);
			}
		}
		if (level.getGameTime() % (SPARK_EVERY * 4) == 0) {
			// the first point, held
			level.addParticle(ParticleTypes.END_ROD, first.getX() + 0.5, first.getY() + 0.5, first.getZ() + 0.5, 0.0, 0.0, 0.0);
		}
	}

	private static void spark(ClientLevel level, BlockPos pos) {
		level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0.0, 0.0, 0.0);
	}
}
