package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.spared.SparedArms;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/** Draws the dead inventor's arms ({@link SparedArms}) on the back of whoever they've got. */
final class SparedArmsRenderer extends MobRenderer<SparedArms, SparedArmsRenderer.State, SparedArmsModel> {
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/spared_arms.png");
	/** What each was last seen doing, and since when: {what, age}. */
	private final Map<SparedArms, float[]> seen = new WeakHashMap<>();

	static final class State extends LivingEntityRenderState {
		int doing;
		/** Its age when it began that. */
		float since;
	}

	SparedArmsRenderer(EntityRendererProvider.Context context) {
		super(context, new SparedArmsModel(SparedArmsModel.createBodyLayer().bakeRoot()), 0.7F);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(SparedArms arms, State state, float partialTicks) {
		super.extractRenderState(arms, state, partialTicks);
		float[] was = this.seen.computeIfAbsent(arms, a -> new float[] {SparedArms.IDLE, 0.0F});
		if (was[0] != arms.doing()) {
			was[0] = arms.doing();
			was[1] = state.ageInTicks;
		}
		state.doing = arms.doing();
		state.since = was[1];
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}
}
