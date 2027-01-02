package com.jaymoskitchen.client.mixin;

import com.geckolib.renderer.GeoArmorRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.client.ragdoll.WornBulk;
import java.util.List;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** GeckoLib's armour isn't drawn as a model of the game's: its bones are told to {@link WornBulk} by the limb each is on. */
@Mixin(value = GeoArmorRenderer.class, remap = false)
abstract class GeoWornBulkMixin {
	@Shadow
	public abstract List<GeoArmorRenderer.ArmorSegment> getSegmentsForSlot(HumanoidRenderState state, EquipmentSlot slot);

	@Shadow
	public abstract String getBoneNameForSegment(HumanoidRenderState state, GeoArmorRenderer.ArmorSegment segment);

	@Inject(method = "submitRenderTasks", at = @At("HEAD"), require = 0)
	private void jaymoskitchen$worn(RenderPassInfo<?> pass, OrderedSubmitNodeCollector collector, RenderType type, CallbackInfo ci) {
		if (!WornBulk.asks() || type == null || !((Object) pass.renderState() instanceof HumanoidRenderState state)) {
			return;
		}
		EquipmentSlot slot = state.getGeckolibData(GeoArmorRenderer.CURRENT_SLOT);
		if (slot == null || pass.model().isMissingno()) {
			return;
		}
		for (GeoArmorRenderer.ArmorSegment segment : getSegmentsForSlot(state, slot)) {
			WornBulk.geo(pass.model(), getBoneNameForSegment(state, segment), switch (segment) {
				case HEAD -> 0;
				case RIGHT_ARM -> 1;
				case LEFT_ARM -> 2;
				case RIGHT_LEG, RIGHT_FOOT -> 3;
				case LEFT_LEG, LEFT_FOOT -> 4;
				case CHEST -> 5;
			});
		}
	}
}
