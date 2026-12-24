package com.jaymoskingdoms.client.reaped;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.reaped.Reaped;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Predicate;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.IllagerRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.illager.SpellcasterIllager;

/**
 * The reaped ({@link Reaped}) as they're seen: each on {@link ReapedModel} in its own skin. Andy's Immersive Pillagers
 * pick (2026-12-24, "Give the Reaper's host his looks and voices"): the skins and the model are Conczin's undead illagers'
 * (Immersive Pillagers, GPL-3.0, with his permission), shown as he shows them: the pillager always has its crossbow in
 * hand, the vindicator draws its axe only when it fights, the evoker holds what it has only while it casts.
 */
public final class ReapedClient {
	private ReapedClient() {
	}

	public static void register() {
		EntityRenderers.register(Reaped.pillager(), context -> new Renderer<>(context, "reaped_pillager", state -> true));
		EntityRenderers.register(Reaped.vindicator(), context -> new Renderer<>(context, "reaped_vindicator", state -> state.isAggressive));
		EntityRenderers.register(Reaped.evoker(), context -> new Renderer<>(context, "reaped_evoker", state -> state.casting));
	}

	/** A reaped's render state: vanilla's illager's, and whether it is casting. */
	static final class State extends IllagerRenderState {
		boolean casting;
	}

	private static final class Renderer<T extends AbstractIllager> extends IllagerRenderer<T, State> {
		private final Identifier texture;

		Renderer(EntityRendererProvider.Context context, String name, Predicate<State> armed) {
			super(context, new ReapedModel(ReapedModel.reapedLayer().bakeRoot()), 0.5F);
			this.texture = JaymosKingdoms.id("textures/entity/reaped/" + name + ".png");
			this.addLayer(new ItemInHandLayer<>(this) {
				@Override
				public void submit(PoseStack pose, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
					if (armed.test(state)) {
						super.submit(pose, collector, light, state, yRot, xRot);
					}
				}
			});
		}

		@Override
		public Identifier getTextureLocation(State state) {
			return this.texture;
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		public void extractRenderState(T entity, State state, float partialTicks) {
			super.extractRenderState(entity, state, partialTicks);
			state.casting = entity instanceof SpellcasterIllager caster && caster.isCastingSpell();
		}
	}
}
