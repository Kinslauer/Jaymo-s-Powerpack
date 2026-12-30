package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.WebShooterLooks.Shape;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;

/**
 * The web shooters' other shapes as boxes on the right arm, in pixels about its middle (the palm is +x, the back of the
 * wrist, where the cartridge sits, -x; mirrored for the left). Each box is either dyed cloth-and-plate or bare steel, and
 * has its net on {@code textures/entity/web_shooter_looks.png}. tools/gen_web_shooters.py paints that sheet from the
 * {@code box(...)} lines here, so run it after changing one.
 */
final class WebShooterShapes {
	static final int SHEET = 64;
	private static final Map<Shape, List<Box>> BOXES = new EnumMap<>(Shape.class);
	/** Each shape's parts: right dyed, right steel, left dyed, left steel. */
	private static final Map<Shape, ModelPart[]> PARTS = new EnumMap<>(Shape.class);

	private record Box(boolean dyed, int u, int v, float x, float y, float z, int w, int h, int d, float grow) {
	}

	static {
		// a long plated sleeve, a steel rim at each end, a raised plate on the back
		box(Shape.BRACER, true, 0, 0, -2.5F, 3.0F, -2.5F, 5, 6, 5, 0.05F);
		box(Shape.BRACER, false, 20, 0, -2.5F, 2.5F, -2.5F, 5, 1, 5, 0.25F);
		box(Shape.BRACER, false, 20, 0, -2.5F, 8.5F, -2.5F, 5, 1, 5, 0.25F);
		box(Shape.BRACER, true, 48, 0, -3.4F, 3.5F, -1.5F, 1, 3, 3, 0.0F);
		box(Shape.BRACER, false, 40, 0, 2.0F, 6.0F, -1.0F, 2, 2, 2, 0.0F);
		// one thin band, a flat pad under the palm and a slit of a nozzle
		box(Shape.SLIM, true, 0, 11, -2.5F, 7.5F, -2.5F, 5, 1, 5, 0.0F);
		box(Shape.SLIM, false, 20, 11, 2.0F, 6.5F, -1.5F, 1, 2, 3, 0.0F);
		box(Shape.SLIM, false, 28, 11, 2.3F, 8.4F, -1.0F, 1, 1, 2, 0.0F);
		// a band and a housing with two barrels along the palm
		box(Shape.TWIN, true, 0, 17, -2.5F, 6.5F, -2.5F, 5, 2, 5, 0.0F);
		box(Shape.TWIN, true, 20, 17, 2.0F, 6.5F, -2.0F, 1, 2, 4, 0.15F);
		box(Shape.TWIN, false, 30, 17, 2.4F, 6.0F, -1.75F, 1, 4, 1, 0.0F);
		box(Shape.TWIN, false, 30, 17, 2.4F, 6.0F, 0.75F, 1, 4, 1, 0.0F);
		// a band up the forearm with a round dial on its back, a strap at the wrist under the cartridge
		box(Shape.DIAL, true, 0, 24, -2.5F, 3.5F, -2.5F, 5, 2, 5, 0.0F);
		box(Shape.DIAL, false, 20, 24, -3.2F, 2.5F, -2.0F, 1, 4, 4, 0.0F);
		box(Shape.DIAL, true, 30, 24, -3.6F, 3.5F, -1.0F, 1, 2, 2, 0.0F);
		box(Shape.DIAL, false, 20, 0, -2.5F, 7.5F, -2.5F, 5, 1, 5, 0.0F);
		box(Shape.DIAL, false, 40, 0, 2.0F, 7.0F, -1.0F, 2, 2, 2, 0.0F);
	}

	private WebShooterShapes() {
	}

	private static void box(Shape shape, boolean dyed, int u, int v, float x, float y, float z, int w, int h, int d, float grow) {
		BOXES.computeIfAbsent(shape, s -> new ArrayList<>()).add(new Box(dyed, u, v, x, y, z, w, h, d, grow));
	}

	/** The dyed or the steel boxes of {@code shape} on one arm (not for the plain cuff, which has its own model). */
	static ModelPart part(Shape shape, boolean right, boolean dyed) {
		return PARTS.computeIfAbsent(shape, WebShooterShapes::bake)[(right ? 0 : 2) + (dyed ? 0 : 1)];
	}

	private static ModelPart[] bake(Shape shape) {
		MeshDefinition mesh = new MeshDefinition();
		for (int i = 0; i < 4; i++) {
			boolean right = i < 2, dyed = i % 2 == 0;
			CubeListBuilder cubes = CubeListBuilder.create().mirror(!right);
			for (Box b : BOXES.getOrDefault(shape, List.of())) {
				if (b.dyed() == dyed) {
					cubes.texOffs(b.u(), b.v()).addBox(right ? b.x() : -b.x() - b.w(), b.y(), b.z(), b.w(), b.h(), b.d(), new CubeDeformation(b.grow()));
				}
			}
			mesh.getRoot().addOrReplaceChild(Integer.toString(i), cubes, PartPose.ZERO);
		}
		ModelPart root = LayerDefinition.create(mesh, SHEET, SHEET).bakeRoot();
		return new ModelPart[] {root.getChild("0"), root.getChild("1"), root.getChild("2"), root.getChild("3")};
	}
}
