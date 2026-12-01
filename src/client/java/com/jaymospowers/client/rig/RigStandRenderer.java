package com.jaymospowers.client.rig;

import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigStandBlock;
import com.jaymospowers.rig.RigStandEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Rig stand's suit (RigStandBlock): drawn as an unseen armour stand, never added to the world, wearing the racked
 * pieces, so the suit stands on the plate in its own plate and paint, facing the way the stand does.
 */
public class RigStandRenderer implements BlockEntityRenderer<RigStandEntity, RigStandRenderer.State> {
	/** How high the suit's feet stand over the block's base (the plate's top, blocks). */
	static final double FEET = 3.0 / 16.0;
	/** An id for each stand-in of its own (one never added to the world has none; other mods' render hooks ask for it). */
	private static final int FIRST_ID = -7000;
	private static final Map<RigStandEntity, ArmorStand> PROXIES = new WeakHashMap<>();
	private static int nextId = FIRST_ID;

	public static class State extends BlockEntityRenderState {
		@Nullable EntityRenderState suit;
	}

	public RigStandRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(RigStandEntity stand, State state, float partialTicks, Vec3 camera,
		ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(stand, state, partialTicks, camera, breakProgress);
		state.suit = null;
		Minecraft minecraft = Minecraft.getInstance();
		if (stand.isEmpty() || minecraft.level == null) {
			return;
		}
		ArmorStand proxy = PROXIES.get(stand);
		if (proxy == null || proxy.level() != minecraft.level) {
			proxy = new ArmorStand(minecraft.level, 0.0, 0.0, 0.0);
			proxy.setId(nextId--);
			proxy.setInvisible(true);
			proxy.setNoBasePlate(true);
			proxy.setShowArms(true);
			PROXIES.put(stand, proxy);
		}
		BlockState block = stand.getBlockState();
		float yaw = block.hasProperty(RigStandBlock.FACING) ? block.getValue(RigStandBlock.FACING).toYRot() : Direction.SOUTH.toYRot();
		Vec3 at = Vec3.atBottomCenterOf(stand.getBlockPos()).add(0.0, FEET, 0.0);
		proxy.setPos(at.x, at.y, at.z);
		proxy.xo = at.x;
		proxy.yo = at.y;
		proxy.zo = at.z;
		proxy.setYRot(yaw);
		proxy.yRotO = yaw;
		proxy.setYBodyRot(yaw);
		proxy.yBodyRotO = yaw;
		proxy.setYHeadRot(yaw);
		proxy.yHeadRotO = yaw;
		for (Rig.Piece piece : Rig.Piece.values()) {
			ItemStack racked = stand.get(piece);
			if (!ItemStack.matches(proxy.getItemBySlot(piece.slot), racked)) {
				proxy.setItemSlot(piece.slot, racked.copy());
			}
		}
		EntityRenderState suit = minecraft.getEntityRenderDispatcher().extractEntity(proxy, partialTicks);
		suit.lightCoords = state.lightCoords;
		suit.outlineColor = 0;
		suit.nameTag = null;
		suit.scoreText = null;
		suit.shadowPieces.clear();
		state.suit = suit;
	}

	/** The suit stands two blocks tall, above the block it is set on. */
	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.suit == null) {
			return;
		}
		EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
		dispatcher.submit(state.suit, camera, 0.5, FEET, 0.5, poseStack, collector);
	}
}
