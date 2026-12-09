package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.equestrian.Pegasus;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Function;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The pegasus in Mythos &amp; Mortals' skin. Its tack is drawn as Mythos draws it, the same model again in a skin of its own:
 * the saddle when it wears one, the golden bridle once it is tamed, and horse armour (iron, gold, diamond or netherite;
 * any other barding shows as iron).
 */
public class PegasusRenderer extends CreatureRenderer<Pegasus, PegasusModel> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("pegasus"), "main");
	private static final Identifier SKIN = skin("pegasus");
	private static final Identifier SADDLE = skin("pegasus_saddle"), BRIDLE = skin("pegasus_bridle");
	private static final Identifier IRON = skin("pegasus_armour_iron"), GOLD = skin("pegasus_armour_gold"),
		DIAMOND = skin("pegasus_armour_diamond"), NETHERITE = skin("pegasus_armour_netherite");

	public PegasusRenderer(EntityRendererProvider.Context context) {
		super(context, new PegasusModel(context.bakeLayer(LAYER)), 0.75F);
		this.addLayer(new Tack(this, e -> e.isTamed() ? BRIDLE : null));
		this.addLayer(new Tack(this, e -> e.isSaddled() ? SADDLE : null));
		this.addLayer(new Tack(this, PegasusRenderer::armour));
	}

	private static Identifier skin(String name) {
		return JaymosKingdoms.id("textures/entity/mythos/" + name + ".png");
	}

	private static @Nullable Identifier armour(Pegasus pegasus) {
		ItemStack body = pegasus.getItemBySlot(EquipmentSlot.BODY);
		if (body.isEmpty()) {
			return null;
		}
		return body.is(Items.NETHERITE_HORSE_ARMOR) ? NETHERITE : body.is(Items.DIAMOND_HORSE_ARMOR) ? DIAMOND
			: body.is(Items.GOLDEN_HORSE_ARMOR) ? GOLD : IRON;
	}

	@Override
	protected Identifier texture(Pegasus entity) {
		return SKIN;
	}

	/** Its own death plays instead of the vanilla topple. */
	public float getFlipDegrees() {
		return 0.0F;
	}

	/** One piece of tack: the model again, in that piece's skin (nothing when it has none). */
	private static final class Tack extends RenderLayer<CreatureRenderState<Pegasus>, PegasusModel> {
		private final Function<Pegasus, @Nullable Identifier> skin;

		Tack(RenderLayerParent<CreatureRenderState<Pegasus>, PegasusModel> parent, Function<Pegasus, @Nullable Identifier> skin) {
			super(parent);
			this.skin = skin;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, CreatureRenderState<Pegasus> state, float yRot, float xRot) {
			Pegasus pegasus = state.entity;
			Identifier texture = pegasus == null || state.isInvisible ? null : this.skin.apply(pegasus);
			if (texture == null) {
				return;
			}
			collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.entityCutout(texture), light,
				OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		}
	}
}
