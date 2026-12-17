package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.gritshell.OldTurtle;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;

/** The old turtle, in the Gritshell mod's old turtle skin. */
public class OldTurtleRenderer extends CreatureRenderer<OldTurtle, OldTurtleModel> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("old_turtle"), "main");
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/gritshell/old_turtle.png");

	public OldTurtleRenderer(EntityRendererProvider.Context context) {
		super(context, new OldTurtleModel(context.bakeLayer(LAYER)), 1.5F);
	}

	@Override
	protected Identifier texture(OldTurtle entity) {
		return SKIN;
	}
}
