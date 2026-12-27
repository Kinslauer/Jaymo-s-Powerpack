package com.jaymoskingdoms.client.creatures;

import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.layer.builtin.BlockAndItemGeoLayer;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.geckolib.constant.dataticket.DataTicket;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.blossomland.PyreKeeper;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import java.util.List;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The pyre keeper, drawn by GeckoLib from theblackchimera's oni ({@code kingdoms/art/pyre_keeper-CREDITS.md}): its great sword is
 * the pack's own steel odachi laid in its hand, and the embers in its mask burn in the dark.
 */
public final class PyreKeeperRenderer extends InhabitantRenderer<PyreKeeper> {
	static final float SCALE = 1.33F, SHADOW = 0.7F;
	static final String HAND = "weapon";

	PyreKeeperRenderer(EntityRendererProvider.Context context) {
		super(context, "pyre_keeper", PyreKeeperRenderer.SCALE, SHADOW, "head");
		this.withRenderLayer(new Sword(context, this));
		this.withRenderLayer(new TextureLayerGeoLayer<>(this, JaymosKingdoms.id("textures/entity/pyre_keeper_glow.png"), RenderTypes::eyes));
	}

	/** The odachi in its hand: always the same one, and only for show (it can't be knocked away or dropped). */
	private static final class Sword extends BlockAndItemGeoLayer<PyreKeeper, Void, LivingEntityRenderState> {
		/** Made the first time it's drawn: renderers are built before items have their components, and a stack made then throws. */
		private @Nullable ItemStack odachi;

		Sword(EntityRendererProvider.Context context, GeoRenderer<PyreKeeper, Void, LivingEntityRenderState> renderer) {
			super(context, renderer);
		}

		private ItemStack odachi() {
			if (this.odachi == null) {
				this.odachi = BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id("steel_odachi")).map(ItemStack::new).orElse(ItemStack.EMPTY);
			}
			return this.odachi;
		}

		@Override
		protected List<RenderData> getRelevantBones(PyreKeeper keeper, Void related, LivingEntityRenderState state, float partialTick) {
			ItemStackRenderState item = new ItemStackRenderState();
			this.itemModelResolver.updateForLiving(item, this.odachi(), ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, keeper);
			return List.of(RenderData.item(HAND, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, item));
		}

		@Override
		public void addRenderData(PyreKeeper keeper, Void related, LivingEntityRenderState state, float partialTick) {
			state.addGeckolibData(CONTENTS, getRelevantBones(keeper, related, state, partialTick));
		}
	}
}
