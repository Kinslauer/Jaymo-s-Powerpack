package com.jaymoskingdoms.client.astronomy;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedBlockGeoModel;
import com.geckolib.renderer.GeoBlockRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.astronomy.TelescopeBlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Draws a telescope on its stand, its mount turned and its tube tilted to where it was last pointed. */
public final class TelescopeRenderer extends GeoBlockRenderer<TelescopeBlockEntity, BlockEntityRenderState> {
	private static final DataTicket<Float> YAW = DataTicket.create("jaymoskingdoms_telescope_yaw", Float.class);
	private static final DataTicket<Float> PITCH = DataTicket.create("jaymoskingdoms_telescope_pitch", Float.class);
	/** As it's modelled: pointed north, and this far up (degrees). */
	private static final float NORTH = 180.0F, MODELLED = 22.5F;
	/** No steeper than this either way (degrees): the tube would go through its legs. */
	private static final float DOWN = -20.0F, UP = 80.0F;

	public TelescopeRenderer(BlockEntityRendererProvider.Context context) {
		super(context, new DefaultedBlockGeoModel<>(JaymosKingdoms.id("telescope")));
	}

	@Override
	public int getViewDistance() {
		return 48;
	}

	@Override
	public boolean shouldRender(TelescopeBlockEntity telescope, Vec3 camera) {
		return !TelescopeClient.through(telescope.getBlockPos()) && super.shouldRender(telescope, camera);
	}

	@Override
	public void addRenderData(TelescopeBlockEntity telescope, Void related, BlockEntityRenderState state, float partialTick) {
		state.addGeckolibData(YAW, telescope.yaw());
		state.addGeckolibData(PITCH, telescope.pitch());
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<BlockEntityRenderState> info, BoneSnapshots snapshots) {
		float yaw = info.renderState().getOrDefaultGeckolibData(YAW, NORTH), pitch = info.renderState().getOrDefaultGeckolibData(PITCH, -MODELLED);
		snapshots.ifPresent("azimuth", bone -> bone.setRotY(-Mth.wrapDegrees(yaw - NORTH) * Mth.DEG_TO_RAD));
		snapshots.ifPresent("elevation", bone -> bone.setRotX((Mth.clamp(-pitch, DOWN, UP) - MODELLED) * Mth.DEG_TO_RAD));
	}
}
