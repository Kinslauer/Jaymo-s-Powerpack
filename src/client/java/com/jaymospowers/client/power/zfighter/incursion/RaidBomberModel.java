package com.jaymospowers.client.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.resources.Identifier;

/**
 * A falling world's bomber and its bombs ({@code textures/entity/raid_bomber.png}, 256x128), our own: a slab of a hull with a
 * tail fin, a wing each side with an engine under it ({@code body}), its cockpit and exhausts drawn full bright
 * ({@code lit}), and one bomb ({@code bomb}). Pixels, y down, its underside at y 0, +z its front. tools/gen_raid_bomber.py
 * writes the cube table below and paints the sheet, so change the shape there.
 */
final class RaidBomberModel {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/raid_bomber.png");

	/** {part, u, v, x, y, z, w, h, d}. */
	private static final Object[][] CUBES = {
		// cubes:start
		{"body", 0, 0, -7F, -16F, -30F, 14F, 10F, 60F},
		{"body", 148, 34, -5F, -15F, 30F, 10F, 8F, 8F},
		{"body", 0, 70, 7F, -13F, -10F, 40F, 3F, 18F},
		{"body", 0, 70, -47F, -13F, -10F, 40F, 3F, 18F},
		{"body", 148, 0, 18F, -12F, -14F, 10F, 10F, 24F},
		{"body", 148, 0, -28F, -12F, -14F, 10F, 10F, 24F},
		{"body", 184, 34, -1.5F, -30F, -30F, 3F, 14F, 14F},
		{"body", 116, 70, -4F, -6F, -14F, 8F, 2F, 28F},
		{"lit", 0, 92, -5F, -18F, 20F, 10F, 2F, 1F},
		{"lit", 24, 92, 19F, -11F, -15F, 8F, 8F, 1F},
		{"lit", 24, 92, -27F, -11F, -15F, 8F, 8F, 1F},
		{"bomb", 60, 92, -3F, -13F, -3F, 6F, 12F, 6F},
		{"bomb", 100, 104, -5F, -16F, -1F, 10F, 4F, 2F},
		{"bomb", 128, 104, -1F, -16F, -5F, 2F, 4F, 10F},
		// cubes:end
	};

	private static Map<String, ModelPart> parts;

	private RaidBomberModel() {
	}

	static ModelPart part(String name) {
		if (parts == null) {
			build();
		}
		return parts.get(name);
	}

	private static void build() {
		Map<String, CubeListBuilder> builders = new HashMap<>();
		for (Object[] c : CUBES) {
			builders.computeIfAbsent((String)c[0], k -> CubeListBuilder.create()).texOffs((Integer)c[1], (Integer)c[2])
				.addBox((Float)c[3], (Float)c[4], (Float)c[5], (Float)c[6], (Float)c[7], (Float)c[8]);
		}
		MeshDefinition mesh = new MeshDefinition();
		builders.forEach((name, cubes) -> mesh.getRoot().addOrReplaceChild(name, cubes, PartPose.ZERO));
		ModelPart root = LayerDefinition.create(mesh, 256, 128).bakeRoot();
		Map<String, ModelPart> baked = new HashMap<>();
		builders.keySet().forEach(name -> baked.put(name, root.getChild(name)));
		parts = baked;
	}
}
