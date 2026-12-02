package com.jaymoskingdoms.client.bosses;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.empire.Empire;
import com.jaymoskingdoms.empire.SentinelConstruct;
import com.jaymoskingdoms.empire.ThroneColossus;
import com.jaymoskingdoms.stars.AstralSeraph;
import com.jaymoskingdoms.stars.NebulaLeviathan;
import com.jaymoskingdoms.stars.Stars;
import com.jaymoskingdoms.stars.SunHerald;
import com.jaymoskingdoms.stars.VoidSovereign;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.VexRenderer;
import net.minecraft.client.renderer.entity.state.VexRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

/**
 * The client's side of the Lost Ender Empire and the great foes above and beyond (ported from Celestial Ascent by lonitys,
 * GNU GPL v3): the six bosses' renderers ({@link StagedBossRenderer}) and the void wraith's (the vex's body in its own
 * spectral skin).
 */
public final class SkyBossesClient {
	static final float SCALE = 1.0F;

	private SkyBossesClient() {
	}

	public static void register() {
		EntityRenderers.register(Empire.SENTINEL, context -> new StagedBossRenderer<SentinelConstruct>(context, "sentinel_construct", SCALE, 1.0F));
		EntityRenderers.register(Empire.THRONE_COLOSSUS, context -> new StagedBossRenderer<ThroneColossus>(context, "throne_colossus", SCALE, 1.8F));
		EntityRenderers.register(Stars.SERAPH, context -> new StagedBossRenderer<AstralSeraph>(context, "astral_seraph", SCALE, 1.2F));
		EntityRenderers.register(Stars.LEVIATHAN, Leviathan::new);
		EntityRenderers.register(Stars.HERALD, context -> new StagedBossRenderer<SunHerald>(context, "sun_herald", SCALE, 1.2F));
		EntityRenderers.register(Stars.VOID_SOVEREIGN, context -> new StagedBossRenderer<VoidSovereign>(context, "void_sovereign", SCALE, 1.8F));
		EntityRenderers.register(Stars.VOID_WRAITH, Wraith::new);
	}

	/** The Nebula Leviathan: its serpent body trails far beyond its box, so it is drawn while any of it is on screen. */
	static final class Leviathan extends StagedBossRenderer<NebulaLeviathan> {
		Leviathan(EntityRendererProvider.Context context) {
			super(context, "nebula_leviathan", SkyBossesClient.SCALE, 1.4F);
		}

		@Override
		protected AABB getBoundingBoxForCulling(NebulaLeviathan boss, float partialTicks) {
			return boss.getBoundingBox().inflate(8, 4, 8);
		}
	}

	/** A void wraith: the vex's body in its own spectral skin. */
	static final class Wraith extends VexRenderer {
		private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/void_wraith.png");

		Wraith(EntityRendererProvider.Context context) {
			super(context);
		}

		@Override
		public Identifier getTextureLocation(VexRenderState state) {
			return TEXTURE;
		}
	}
}
