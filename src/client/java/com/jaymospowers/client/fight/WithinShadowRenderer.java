package com.jaymospowers.client.fight;

import com.jaymospowers.fight.Swing;
import com.jaymospowers.fight.Style;
import com.jaymospowers.fight.anim.BodyClips;
import java.util.WeakHashMap;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.within.WithinShadow;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

public class WithinShadowRenderer extends HumanoidMobRenderer<WithinShadow, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {
	private record Stroke(Swing.Phase phase, int start) {
	}

	private static final WeakHashMap<WithinShadow, Stroke> STROKES = new WeakHashMap<>();

	static void phase(WithinShadow shadow, Swing.Phase phase) {
		if (phase.state() == 0) {
			STROKES.remove(shadow);
		} else {
			STROKES.put(shadow, new Stroke(phase, shadow.tickCount - phase.elapsed()));
		}
	}

	@Override
	public void extractRenderState(WithinShadow entity, HumanoidRenderState state, float partial) {
		super.extractRenderState(entity, state, partial);
		state.setData(SwingPose.KEY, null);
		Stroke stroke = STROKES.get(entity);
		if (stroke == null) {
			return;
		}
		Style style = Style.values()[stroke.phase.style()];
		var move = style.move(stroke.phase.move());
		if (move == null) {
			return;
		}
		var clip = style.clips.get(stroke.phase.state() == 1 ? move.clip() : move.recoveryClip());
		if (clip != null) {
			float[] pose = new float[BodyClips.CHANNELS];
			clip.sample(entity.tickCount + partial - stroke.start, pose);
			boolean great = style == Style.GREATSWORD;
			SwingPose.Posed posed = new SwingPose.Posed(pose, state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1,
				false, state.yRot, state.xRot, style.grip, false, great);
			if (great) {
				net.minecraft.client.Minecraft.getInstance().getItemModelResolver().updateForLiving(posed.blade, entity.getMainHandItem(),
					net.minecraft.world.item.ItemDisplayContext.NONE, entity);
			}
			state.setData(SwingPose.KEY, posed);
		}
	}

	static final Identifier SKIN = JaymosPowers.id("textures/entity/within_shadow.png");

	public WithinShadowRenderer(EntityRendererProvider.Context context) {
		super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
		this.addLayer(new HumanoidArmorLayer<>(this, ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), HumanoidModel::new),
			context.getEquipmentRenderer()));
	}

	@Override
	public HumanoidRenderState createRenderState() {
		return new HumanoidRenderState();
	}

	@Override
	public Identifier getTextureLocation(HumanoidRenderState state) {
		return SKIN;
	}
}
