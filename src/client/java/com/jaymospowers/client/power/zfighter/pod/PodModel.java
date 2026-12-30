package com.jaymospowers.client.power.zfighter.pod;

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
 * (0.18.49, Andy) The space pod's model ({@code textures/entity/space_pod.png}, 256x128), our own, one {@link ModelPart} for
 * each piece that can come off, so {@link PodRenderer} draws only the slots that are filled. Andy (2026-11-29): it is the
 * ship its icon shows ({@code docs/Space-Pod-Model-Spec.md}), lying flat, nose forward: a keel (belly, landing skids, the
 * struts out to the engine pods, the seat and the panel), three fins (the right and left engine pods, each white with a
 * yellow band, and the tail fin), the stern thruster bell, the brass core with its red band, four white hull plates (the
 * nose, the right side with the hatch, the stern and deck, the left side), a stepped glass canopy over the cockpit and the
 * mast with its beacon lamp. A damaged plate also draws its gash ({@code gash_*}), a damaged canopy only its lower step
 * ({@code canopy_low}), a damaged fin is bent by the renderer.
 * Pixels, model space (y down, the pod's feet at y 0, +z its front, +x its right). tools/gen_pod.py writes the cube
 * table below and paints the sheet, so change the shape there.
 */
final class PodModel {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/space_pod.png");

	/** {part, u, v, x, y, z, w, h, d}. */
	private static final Object[][] CUBES = {
		// cubes:start
		{"keel", 152, 0, -8F, -5F, -18F, 16F, 2F, 36F},
		{"keel", 64, 50, -8F, -1F, -14F, 2F, 1F, 28F},
		{"keel", 64, 50, 6F, -1F, -14F, 2F, 1F, 28F},
		{"keel", 182, 117, -8F, -3F, 8F, 2F, 2F, 2F},
		{"keel", 182, 117, 6F, -3F, 8F, 2F, 2F, 2F},
		{"keel", 182, 117, -8F, -3F, -12F, 2F, 2F, 2F},
		{"keel", 182, 117, 6F, -3F, -12F, 2F, 2F, 2F},
		{"keel", 230, 83, 10F, -11F, -6F, 2F, 3F, 10F},
		{"keel", 230, 83, -12F, -11F, -6F, 2F, 3F, 10F},
		{"keel", 0, 104, -4F, -10F, 2F, 8F, 5F, 8F},
		{"keel", 94, 104, -4F, -18F, 0F, 8F, 8F, 2F},
		{"keel", 68, 117, -6F, -14F, 15F, 12F, 4F, 2F},
		{"fin_r", 0, 50, 12F, -13F, -12F, 6F, 7F, 26F},
		{"fin_r", 32, 104, 11.5F, -13.5F, -2F, 7F, 8F, 4F},
		{"fin_r", 202, 104, 12.5F, -12.5F, 14F, 5F, 6F, 2F},
		{"fin_r", 202, 104, 12.5F, -12.5F, -14F, 5F, 6F, 2F},
		{"fin_l", 0, 50, -18F, -13F, -12F, 6F, 7F, 26F},
		{"fin_l", 32, 104, -18.5F, -13.5F, -2F, 7F, 8F, 4F},
		{"fin_l", 202, 104, -17.5F, -12.5F, 14F, 5F, 6F, 2F},
		{"fin_l", 202, 104, -17.5F, -12.5F, -14F, 5F, 6F, 2F},
		{"fin_b", 52, 83, -1F, -29F, -20F, 2F, 10F, 8F},
		{"fin_b", 114, 104, -2F, -19F, -20F, 4F, 1F, 9F},
		{"bell", 54, 104, -5F, -16F, -22F, 10F, 10F, 2F},
		{"bell", 216, 104, -3F, -14F, -24F, 6F, 6F, 2F},
		{"tank", 124, 50, -7F, -16F, -17F, 14F, 11F, 16F},
		{"plate_f", 136, 83, -8F, -16F, 18F, 16F, 11F, 4F},
		{"plate_f", 140, 104, -5F, -14F, 22F, 10F, 7F, 3F},
		{"plate_r", 0, 0, 8F, -18F, -18F, 2F, 14F, 36F},
		{"plate_b", 176, 83, -8F, -18F, -20F, 16F, 13F, 2F},
		{"plate_b", 72, 83, -8F, -18F, -18F, 16F, 2F, 16F},
		{"plate_l", 76, 0, -10F, -18F, -18F, 2F, 14F, 36F},
		{"gash_f", 96, 117, -3F, -13F, 21.5F, 6F, 5F, 1F},
		{"gash_b", 24, 117, 1F, -14F, -20.5F, 5F, 6F, 1F},
		{"gash_r", 212, 83, 9.5F, -13F, -4F, 1F, 6F, 8F},
		{"gash_l", 212, 83, -10.5F, -15F, 2F, 1F, 6F, 8F},
		{"canopy_low", 184, 50, -8F, -24F, -2F, 16F, 6F, 20F},
		{"canopy", 184, 50, -8F, -24F, -2F, 16F, 6F, 20F},
		{"canopy", 0, 83, -6F, -31F, 0F, 12F, 7F, 14F},
		{"mast", 166, 104, 4F, -26F, -15F, 2F, 8F, 2F},
		{"mast", 142, 117, 3F, -27F, -16F, 4F, 1F, 4F},
		{"mast_lit", 190, 117, 4F, -29F, -15F, 2F, 2F, 2F},
		{"grade_1", 198, 117, -8.5F, -1.5F, 4F, 3F, 2F, 2F},
		{"grade_1", 198, 117, 5.5F, -1.5F, 4F, 3F, 2F, 2F},
		{"grade_2", 198, 117, -8.5F, -1.5F, 0F, 3F, 2F, 2F},
		{"grade_2", 198, 117, 5.5F, -1.5F, 0F, 3F, 2F, 2F},
		{"grade_3", 198, 117, -8.5F, -1.5F, -4F, 3F, 2F, 2F},
		{"grade_3", 198, 117, 5.5F, -1.5F, -4F, 3F, 2F, 2F},
		{"mod_hold", 232, 104, -3F, -4F, -2F, 6F, 4F, 4F},
		{"mod_seat", 174, 104, -2F, -5F, -2F, 4F, 5F, 4F},
		{"mod_extra_tank", 78, 104, -2F, -8F, -2F, 4F, 8F, 4F},
		{"mod_kick_stage", 36, 117, -2F, -3F, -2F, 4F, 3F, 4F},
		{"mod_kick_stage", 182, 117, -1F, -5F, -1F, 2F, 2F, 2F},
		{"mod_scanner", 110, 117, -1F, -4F, -1F, 2F, 4F, 2F},
		{"mod_scanner", 158, 117, -2F, -5F, -2F, 4F, 1F, 4F},
		{"mod_ki_cannon", 0, 117, -2F, -4F, -2F, 4F, 4F, 4F},
		{"mod_ki_cannon", 174, 117, -1F, -7F, -1F, 2F, 3F, 2F},
		{"mod_shield", 190, 104, -2F, -7F, -1F, 4F, 7F, 2F},
		{"mod_shield", 208, 117, -1F, -8F, -1F, 2F, 1F, 2F},
		{"mod_mining_beam", 52, 117, -2F, -3F, -2F, 4F, 3F, 4F},
		{"mod_mining_beam", 118, 117, -1F, -7F, -1F, 2F, 4F, 2F},
		{"mod_tow_line", 16, 117, -1F, -6F, -1F, 2F, 6F, 2F},
		{"mod_tow_line", 126, 117, -2F, -8F, -2F, 4F, 2F, 4F},
		{"mod_waydial_drive", 110, 117, -1F, -4F, -1F, 2F, 4F, 2F},
		{"mod_waydial_drive", 36, 117, -2F, -7F, -2F, 4F, 3F, 4F},
		{"mod_waydial_drive", 158, 117, -2F, -8F, -2F, 4F, 1F, 4F},
		// cubes:end
	};

	private static Map<String, ModelPart> parts;

	private PodModel() {
	}

	/** All of it, as the other ships are given ({@link ShipModels#of}). */
	static ShipModels.Ship whole() {
		if (parts == null) {
			build();
		}
		return new ShipModels.Ship(TEXTURE, parts);
	}

	/** The piece called {@code name} ({@code keel}, {@code fin_r}, {@code plate_f}, {@code gash_f}...). */
	static ModelPart part(String name) {
		if (parts == null) {
			build();
		}
		return parts.get(name);
	}

	private static void build() {
		Map<String, CubeListBuilder> builders = new HashMap<>();
		for (Object[] c : CUBES) {
			CubeListBuilder cubes = builders.computeIfAbsent((String)c[0], k -> CubeListBuilder.create());
			cubes.texOffs((Integer)c[1], (Integer)c[2]).addBox((Float)c[3], (Float)c[4], (Float)c[5], (Float)c[6], (Float)c[7], (Float)c[8]);
		}
		MeshDefinition mesh = new MeshDefinition();
		for (Map.Entry<String, CubeListBuilder> entry : builders.entrySet()) {
			mesh.getRoot().addOrReplaceChild(entry.getKey(), entry.getValue(), PartPose.ZERO);
		}
		ModelPart root = LayerDefinition.create(mesh, 256, 128).bakeRoot();
		Map<String, ModelPart> baked = new HashMap<>();
		for (String name : builders.keySet()) {
			baked.put(name, root.getChild(name));
		}
		parts = baked;
	}
}
