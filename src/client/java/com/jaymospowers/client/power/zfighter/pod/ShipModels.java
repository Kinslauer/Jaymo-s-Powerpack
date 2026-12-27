package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The models of the ships that aren't the pod: the Dart and the Mule, in pieces for the same slots as the pod's ({@link PodModel}),
 * and the raiders' hunter and the Patrol's cutter, whole. All ours; tools/gen_ships.py writes the cube tables below and paints
 * each one's skin ({@code textures/entity/ship_<name>.png}), so change the shapes there. Pixels, model space (y down, the ship's
 * feet at y 0, +z its front, +x its right).
 */
final class ShipModels {
	/** One ship's skin and its pieces by name. */
	record Ship(Identifier texture, Map<String, ModelPart> parts) {
		/** The piece called {@code name}, or null when this ship has none. */
		@Nullable ModelPart part(String name) {
			return this.parts.get(name);
		}
	}

	private static final int SHEET = 256;
	private static final Map<String, Ship> SHIPS = new HashMap<>();

	private ShipModels() {
	}

	static Ship of(String name) {
		if (SHIPS.isEmpty()) {
			build();
		}
		return SHIPS.get(name);
	}

	/** Each row: {part, u, v, x, y, z, w, h, d} and, for a box swept back or tilted, {its pivot x, y, z and its turns about x, y, z} (the box then from the pivot). */
	private static void ship(String name, int high, Object[][] rows) {
		MeshDefinition mesh = new MeshDefinition();
		Map<String, CubeListBuilder> flat = new HashMap<>();
		for (Object[] row : rows) {
			CubeListBuilder cubes = flat.computeIfAbsent((String) row[0], k -> CubeListBuilder.create());
			if (row.length == 9) {
				box(cubes, row);
			}
		}
		for (Map.Entry<String, CubeListBuilder> entry : flat.entrySet()) {
			PartDefinition part = mesh.getRoot().addOrReplaceChild(entry.getKey(), entry.getValue(), PartPose.ZERO);
			int turned = 0;
			for (Object[] row : rows) {
				if (row.length > 9 && row[0].equals(entry.getKey())) {
					part.addOrReplaceChild("turned" + turned++, box(CubeListBuilder.create(), row),
						PartPose.offsetAndRotation((Float) row[9], (Float) row[10], (Float) row[11], (Float) row[12], (Float) row[13], (Float) row[14]));
				}
			}
		}
		ModelPart root = LayerDefinition.create(mesh, SHEET, high).bakeRoot();
		Map<String, ModelPart> parts = new HashMap<>();
		for (String part : flat.keySet()) {
			parts.put(part, root.getChild(part));
		}
		SHIPS.put(name, new Ship(JaymosPowers.id("textures/entity/ship_" + name + ".png"), parts));
	}

	private static CubeListBuilder box(CubeListBuilder cubes, Object[] c) {
		return cubes.texOffs((Integer) c[1], (Integer) c[2]).addBox((Float) c[3], (Float) c[4], (Float) c[5], (Float) c[6], (Float) c[7], (Float) c[8]);
	}

	private static void build() {
		// ships:start
		ship("dart", 128, new Object[][] {
			{"keel", 90, 0, -5F, -17F, -22F, 10F, 11F, 34F},
			{"keel", 58, 95, -3F, -17F, 12F, 6F, 3F, 6F},
			{"keel", 238, 76, -3.5F, -24F, -6F, 7F, 9F, 2F},
			{"keel", 20, 95, 4F, -7F, -14F, 2F, 7F, 3F},
			{"keel", 20, 95, -6F, -7F, -14F, 2F, 7F, 3F},
			{"keel", 20, 95, 6F, -7F, 18F, 2F, 7F, 3F},
			{"keel", 20, 95, -8F, -7F, 18F, 2F, 7F, 3F},
			{"keel", 0, 0, 5F, -15F, -8F, 5F, 7F, 40F},
			{"keel", 0, 0, -10F, -15F, -8F, 5F, 7F, 40F},
			{"tank", 0, 76, -7F, -19F, -28F, 14F, 12F, 7F},
			{"bell", 212, 76, -5F, -17F, -31F, 10F, 8F, 3F},
			{"bell", 98, 95, -4F, -16F, -32F, 8F, 6F, 1F},
			{"plate_f", 82, 95, 6F, -13F, 32F, 3F, 4F, 5F},
			{"plate_f", 82, 95, -9F, -13F, 32F, 3F, 4F, 5F},
			{"plate_f", 0, 95, 6.5F, -12F, 37F, 2F, 2F, 8F},
			{"plate_f", 0, 95, -8.5F, -12F, 37F, 2F, 2F, 8F},
			{"plate_f", 30, 95, -5F, -14F, 12F, 10F, 5F, 4F},
			{"plate_r", 178, 0, 5.5F, -16F, -8F, 4F, 1F, 34F},
			{"plate_l", 178, 0, -9.5F, -16F, -8F, 4F, 1F, 34F},
			{"plate_b", 172, 47, -6F, -14F, -22F, 12F, 3F, 16F},
			{"plate_b", 44, 47, -3F, -22F, -22F, 6F, 5F, 18F},
			{"fin_r", 80, 76, 0F, -2F, -13F, 30F, 2F, 13F, 9F, -11F, -11F, -0.0838F, -0.3916F, 0.2166F},
			{"fin_l", 80, 76, -30F, -2F, -13F, 30F, 2F, 13F, -9F, -11F, -11F, -0.0838F, 0.3916F, -0.2166F},
			{"fin_r", 116, 95, 0F, -2F, -3F, 28F, 2F, 3F, 10F, -11.5F, -10F, -0.0838F, -0.3916F, 0.2166F},
			{"fin_l", 116, 95, -28F, -2F, -3F, 28F, 2F, 3F, -10F, -11.5F, -10F, -0.0838F, 0.3916F, -0.2166F},
			{"fin_r", 0, 47, 35F, -9F, -8F, 2F, 9F, 20F},
			{"fin_l", 0, 47, -37F, -9F, -8F, 2F, 9F, 20F},
			{"fin_b", 144, 47, -1F, -30F, -26F, 2F, 9F, 12F},
			{"mast", 166, 76, -1F, -31F, -28F, 2F, 3F, 12F},
			{"mast_lit", 214, 95, -1F, -32F, -24F, 2F, 1F, 2F},
			{"canopy_low", 92, 47, -4F, -21F, -5F, 8F, 4F, 18F},
			{"canopy", 92, 47, -4F, -21F, -5F, 8F, 4F, 18F},
			{"canopy", 42, 76, -3.5F, -25F, -4F, 7F, 4F, 12F},
			{"gash_f", 192, 95, -3F, -13F, 15.5F, 5F, 3F, 1F},
			{"gash_b", 204, 95, -2F, -21F, -22.5F, 4F, 3F, 1F},
			{"gash_r", 194, 76, 9.5F, -13F, 2F, 1F, 4F, 8F},
			{"gash_l", 194, 76, -10.5F, -14F, 8F, 1F, 4F, 8F},
			{"grade_1", 178, 95, 3.5F, -3F, -14.5F, 3F, 1F, 4F},
			{"grade_1", 178, 95, -6.5F, -3F, -14.5F, 3F, 1F, 4F},
			{"grade_2", 178, 95, 3.5F, -5F, -14.5F, 3F, 1F, 4F},
			{"grade_2", 178, 95, -6.5F, -5F, -14.5F, 3F, 1F, 4F},
			{"grade_3", 178, 95, 5.5F, -3F, 17.5F, 3F, 1F, 4F},
			{"grade_3", 178, 95, -8.5F, -3F, 17.5F, 3F, 1F, 4F},
		});
		ship("mule", 256, new Object[][] {
			{"keel", 0, 0, -5F, -17F, -42F, 10F, 8F, 78F},
			{"keel", 0, 186, -11F, -11F, 30F, 22F, 3F, 18F},
			{"keel", 152, 207, 8F, -9F, 34F, 3F, 9F, 4F},
			{"keel", 152, 207, -11F, -9F, 34F, 3F, 9F, 4F},
			{"keel", 224, 207, 10F, -8F, -30F, 3F, 8F, 4F},
			{"keel", 224, 207, -13F, -8F, -30F, 3F, 8F, 4F},
			{"keel", 36, 223, 2F, -13F, 43F, 7F, 2F, 7F},
			{"keel", 36, 223, -9F, -13F, 43F, 7F, 2F, 7F},
			{"keel", 36, 223, 2F, -13F, 33F, 7F, 2F, 7F},
			{"keel", 36, 223, -9F, -13F, 33F, 7F, 2F, 7F},
			{"tank", 84, 86, -6F, -9F, -16F, 12F, 6F, 30F},
			{"tank", 166, 207, -6.5F, -9.5F, -4F, 13F, 7F, 5F},
			{"plate_r", 90, 163, 5F, -14F, 6F, 18F, 3F, 20F},
			{"plate_l", 90, 163, -23F, -14F, 6F, 18F, 3F, 20F},
			{"plate_r", 90, 163, 5F, -14F, -17F, 18F, 3F, 20F},
			{"plate_l", 90, 163, -23F, -14F, -17F, 18F, 3F, 20F},
			{"plate_r", 200, 129, 22F, -15F, 4F, 1F, 5F, 22F},
			{"plate_l", 200, 129, -23F, -15F, 4F, 1F, 5F, 22F},
			{"plate_f", 116, 186, -13F, -21F, 50F, 26F, 14F, 4F},
			{"plate_f", 90, 223, -13.5F, -13F, 50.5F, 27F, 3F, 4F},
			{"plate_f", 0, 223, -7F, -12F, 54F, 14F, 6F, 4F},
			{"plate_f", 72, 129, 11F, -21F, 30F, 2F, 14F, 20F},
			{"plate_f", 72, 129, -13F, -21F, 30F, 2F, 14F, 20F},
			{"plate_f", 80, 186, 11.5F, -13F, 32F, 2F, 3F, 16F},
			{"plate_f", 80, 186, -13.5F, -13F, 32F, 2F, 3F, 16F},
			{"plate_f", 226, 223, 9F, -18F, 54F, 3F, 3F, 1F},
			{"plate_f", 226, 223, -12F, -18F, 54F, 3F, 3F, 1F},
			{"plate_b", 0, 207, -13F, -21F, 28F, 26F, 14F, 2F},
			{"plate_b", 92, 207, -9F, -30F, 30F, 18F, 2F, 12F},
			{"canopy_low", 0, 163, -12F, -23F, 30F, 24F, 2F, 21F},
			{"canopy", 116, 129, -11F, -28F, 30F, 22F, 7F, 20F},
			{"fin_b", 78, 207, -2F, -29F, -20F, 4F, 12F, 3F},
			{"fin_b", 152, 223, -3F, -31F, -21F, 6F, 2F, 5F},
			{"mast", 82, 223, 6F, -36F, 34F, 2F, 6F, 2F},
			{"mast", 210, 223, 5F, -37F, 33F, 4F, 1F, 4F},
			{"mast_lit", 234, 223, 6F, -39F, 34F, 2F, 2F, 2F},
			{"fin_r", 0, 86, 7F, -23F, -50F, 16F, 17F, 26F},
			{"fin_l", 0, 86, -23F, -23F, -50F, 16F, 17F, 26F},
			{"fin_r", 166, 163, 6.5F, -23.5F, -38F, 17F, 18F, 5F},
			{"fin_l", 166, 163, -23.5F, -23.5F, -38F, 17F, 18F, 5F},
			{"fin_r", 176, 186, 9F, -21F, -25F, 12F, 13F, 5F},
			{"fin_l", 176, 186, -21F, -21F, -25F, 12F, 13F, 5F},
			{"bell", 210, 186, 9F, -21F, -54F, 12F, 13F, 4F},
			{"bell", 210, 186, -21F, -21F, -54F, 12F, 13F, 4F},
			{"bell", 202, 207, 10F, -20F, -55F, 10F, 11F, 1F},
			{"bell", 202, 207, -20F, -20F, -55F, 10F, 11F, 1F},
			{"crate_0", 168, 86, 6F, -28F, 6F, 16F, 14F, 20F},
			{"crate_1", 0, 129, -22F, -28F, 6F, 16F, 14F, 20F},
			{"crate_2", 0, 129, 6F, -28F, -17F, 16F, 14F, 20F},
			{"crate_3", 168, 86, -22F, -28F, -17F, 16F, 14F, 20F},
			{"gash_f", 174, 223, -9F, -17F, 53.6F, 8F, 6F, 1F},
			{"gash_b", 64, 223, 2F, -17F, 27.5F, 8F, 7F, 1F},
			{"gash_r", 56, 207, 22.6F, -15F, 8F, 1F, 5F, 10F},
			{"gash_l", 56, 207, -23.6F, -15F, 12F, 1F, 5F, 10F},
			{"grade_1", 192, 223, 7.5F, -3F, 33.5F, 4F, 1F, 5F},
			{"grade_1", 192, 223, -11.5F, -3F, 33.5F, 4F, 1F, 5F},
			{"grade_2", 192, 223, 7.5F, -5F, 33.5F, 4F, 1F, 5F},
			{"grade_2", 192, 223, -11.5F, -5F, 33.5F, 4F, 1F, 5F},
			{"grade_3", 192, 223, 7.5F, -7F, 33.5F, 4F, 1F, 5F},
			{"grade_3", 192, 223, -11.5F, -7F, 33.5F, 4F, 1F, 5F},
		});
		ship("raider", 128, new Object[][] {
			{"hull", 0, 0, -7F, -20F, -24F, 14F, 12F, 36F},
			{"hull", 160, 0, -5F, -25F, -20F, 10F, 5F, 24F},
			{"hull", 212, 48, -5F, -18F, 12F, 10F, 8F, 12F},
			{"hull", 42, 74, -4F, -23F, 2F, 8F, 6F, 12F},
			{"hull", 94, 48, -9F, -21F, -30F, 18F, 15F, 7F},
			{"glow", 178, 74, -6F, -18F, -32F, 12F, 9F, 2F},
			{"hull", 0, 48, -1.5F, -37F, -22F, 3F, 12F, 14F},
			{"hull", 0, 74, -9.5F, -21.5F, -26F, 19F, 16F, 2F},
			{"hull", 34, 48, 7F, -16F, -20F, 14F, 6F, 16F},
			{"hull", 34, 48, -21F, -16F, -20F, 14F, 6F, 16F},
			{"hull", 100, 0, 19F, -18F, -22F, 6F, 10F, 24F},
			{"hull", 100, 0, -25F, -18F, -22F, 6F, 10F, 24F},
			{"hull", 144, 48, 20F, -16F, 2F, 5F, 7F, 14F},
			{"hull", 144, 48, -25F, -16F, 2F, 5F, 7F, 14F},
			{"hull", 82, 74, 17F, -15F, 14F, 5F, 6F, 12F},
			{"hull", 82, 74, -22F, -15F, 14F, 5F, 6F, 12F},
			{"hull", 116, 74, 13F, -14F, 24F, 5F, 4F, 10F},
			{"hull", 116, 74, -18F, -14F, 24F, 5F, 4F, 10F},
			{"hull", 206, 74, 10F, -13F, 32F, 4F, 2F, 7F},
			{"hull", 206, 74, -14F, -13F, 32F, 4F, 2F, 7F},
			{"hull", 182, 48, 22F, -27F, -18F, 3F, 9F, 12F},
			{"hull", 182, 48, -25F, -27F, -18F, 3F, 9F, 12F},
			{"hull", 164, 74, 6F, -8F, -10F, 3F, 8F, 4F},
			{"hull", 164, 74, -9F, -8F, -10F, 3F, 8F, 4F},
			{"hull", 146, 74, 18.5F, -18.5F, 0F, 7F, 11F, 2F},
			{"hull", 146, 74, -25.5F, -18.5F, 0F, 7F, 11F, 2F},
		});
		ship("cutter", 256, new Object[][] {
			{"hull", 0, 0, -8F, -19F, -28F, 16F, 12F, 56F},
			{"hull", 0, 68, -8.5F, -14F, -26F, 17F, 4F, 50F},
			{"hull", 0, 150, -6F, -17F, 28F, 12F, 8F, 8F},
			{"hull", 54, 122, -6F, -26F, 4F, 12F, 7F, 18F},
			{"hull", 134, 68, -6F, -25F, -22F, 12F, 6F, 24F},
			{"hull", 140, 150, -10F, -28F, -10F, 20F, 3F, 5F},
			{"siren_l", 214, 150, -10F, -31F, -9.5F, 8F, 3F, 4F},
			{"siren_r", 190, 150, 2F, -31F, -9.5F, 8F, 3F, 4F},
			{"hull", 186, 122, -9F, -20F, -32F, 18F, 14F, 5F},
			{"glow", 114, 150, -6F, -17F, -33F, 12F, 8F, 1F},
			{"hull", 40, 150, -8.5F, -19.5F, -20F, 17F, 13F, 2F},
			{"hull", 114, 122, 0F, -3F, -16F, 20F, 3F, 16F, 8F, -9F, -6F, -0F, -0F, -0.18F},
			{"hull", 114, 122, -20F, -3F, -16F, 20F, 3F, 16F, -8F, -9F, -6F, -0F, -0F, 0.18F},
			{"hull", 206, 68, 27F, -19F, -25F, 3F, 8F, 22F},
			{"hull", 206, 68, -30F, -19F, -25F, 3F, 8F, 22F},
			{"hull", 0, 122, 9F, -10F, 2F, 5F, 6F, 22F},
			{"hull", 0, 122, -14F, -10F, 2F, 5F, 6F, 22F},
			{"hull", 78, 150, 10F, -8F, 24F, 3F, 3F, 8F},
			{"hull", 78, 150, -13F, -8F, 24F, 3F, 3F, 8F},
			{"hull", 100, 150, 5F, -7F, -12F, 3F, 7F, 4F},
			{"hull", 100, 150, -8F, -7F, -12F, 3F, 7F, 4F},
			{"hull", 100, 150, 5F, -7F, 14F, 3F, 7F, 4F},
			{"hull", 100, 150, -8F, -7F, 14F, 3F, 7F, 4F},
		});
		ship("drop", 256, new Object[][] {
			{"hull", 0, 96, -14F, -9F, -14F, 28F, 3F, 28F},
			{"hull", 174, 127, -9F, -6F, -9F, 18F, 3F, 18F},
			{"hull", 40, 153, 4F, -6F, 4F, 8F, 4F, 8F},
			{"hull", 40, 153, 4F, -6F, -12F, 8F, 4F, 8F},
			{"hull", 40, 153, -12F, -6F, -12F, 8F, 4F, 8F},
			{"hull", 40, 153, -12F, -6F, 4F, 8F, 4F, 8F},
			{"hull", 126, 153, 5F, -2F, 5F, 6F, 2F, 6F},
			{"hull", 126, 153, 5F, -2F, -11F, 6F, 2F, 6F},
			{"hull", 126, 153, -11F, -2F, -11F, 6F, 2F, 6F},
			{"hull", 126, 153, -11F, -2F, 5F, 6F, 2F, 6F},
			{"glow", 46, 167, 6F, -0.5F, 6F, 4F, 1F, 4F},
			{"glow", 46, 167, 6F, -0.5F, -10F, 4F, 1F, 4F},
			{"glow", 46, 167, -10F, -0.5F, -10F, 4F, 1F, 4F},
			{"glow", 46, 167, -10F, -0.5F, 6F, 4F, 1F, 4F},
			{"hull", 72, 153, 12F, -7F, 12F, 5F, 7F, 5F},
			{"hull", 72, 153, 12F, -7F, -17F, 5F, 7F, 5F},
			{"hull", 72, 153, -17F, -7F, -17F, 5F, 7F, 5F},
			{"hull", 72, 153, -17F, -7F, 12F, 5F, 7F, 5F},
			{"hull", 120, 0, 11F, -48F, 11F, 4F, 40F, 4F},
			{"hull", 120, 0, 11F, -48F, -15F, 4F, 40F, 4F},
			{"hull", 120, 0, -15F, -48F, -15F, 4F, 40F, 4F},
			{"hull", 120, 0, -15F, -48F, 11F, 4F, 40F, 4F},
			{"hull", 170, 153, 10.5F, -12F, 10.5F, 5F, 3F, 5F},
			{"hull", 170, 153, 10.5F, -12F, -15.5F, 5F, 3F, 5F},
			{"hull", 170, 153, -15.5F, -12F, -15.5F, 5F, 3F, 5F},
			{"hull", 170, 153, -15.5F, -12F, 10.5F, 5F, 3F, 5F},
			{"hull", 150, 153, 10.5F, -46F, 10.5F, 5F, 3F, 5F},
			{"hull", 150, 153, 10.5F, -46F, -15.5F, 5F, 3F, 5F},
			{"hull", 150, 153, -15.5F, -46F, -15.5F, 5F, 3F, 5F},
			{"hull", 150, 153, -15.5F, -46F, 10.5F, 5F, 3F, 5F},
			{"hull", 230, 96, 14F, -52F, 14F, 3F, 26F, 3F},
			{"hull", 230, 96, 14F, -52F, -17F, 3F, 26F, 3F},
			{"hull", 230, 96, -17F, -52F, -17F, 3F, 26F, 3F},
			{"hull", 230, 96, -17F, -52F, 14F, 3F, 26F, 3F},
			{"hull", 202, 153, 13.8F, -49F, 13.8F, 3.5F, 2F, 3.5F},
			{"hull", 202, 153, 13.8F, -49F, -17.3F, 3.5F, 2F, 3.5F},
			{"hull", 202, 153, -17.3F, -49F, -17.3F, 3.5F, 2F, 3.5F},
			{"hull", 202, 153, -17.3F, -49F, 13.8F, 3.5F, 2F, 3.5F},
			{"hull", 88, 0, -4F, -48F, -4F, 8F, 39F, 8F},
			{"hull", 152, 127, -4.5F, -34F, 4F, 9F, 20F, 2F},
			{"hull", 208, 96, 4F, -34F, -4.5F, 2F, 20F, 9F},
			{"hull", 152, 127, -4.5F, -34F, -6F, 9F, 20F, 2F},
			{"hull", 208, 96, -6F, -34F, -4.5F, 2F, 20F, 9F},
			{"hull", 246, 127, -3F, -30F, 5.6F, 1F, 14F, 1F},
			{"hull", 246, 127, 5.6F, -30F, 2F, 1F, 14F, 1F},
			{"hull", 246, 127, 2F, -30F, -6.6F, 1F, 14F, 1F},
			{"hull", 246, 127, -6.6F, -30F, -3F, 1F, 14F, 1F},
			{"hull", 246, 127, 2F, -30F, 5.6F, 1F, 14F, 1F},
			{"hull", 246, 127, 5.6F, -30F, -3F, 1F, 14F, 1F},
			{"hull", 246, 127, -3F, -30F, -6.6F, 1F, 14F, 1F},
			{"hull", 246, 127, -6.6F, -30F, 2F, 1F, 14F, 1F},
			{"glow", 86, 167, -2F, -40F, 3.6F, 4F, 2F, 1F},
			{"glow", 218, 153, 3.6F, -40F, -2F, 1F, 2F, 4F},
			{"glow", 86, 167, -2F, -40F, -4.6F, 4F, 2F, 1F},
			{"glow", 218, 153, -4.6F, -40F, -2F, 1F, 2F, 4F},
			{"hull", 0, 62, -15F, -52F, -15F, 30F, 4F, 30F},
			{"hull", 112, 96, -12F, -57F, -12F, 24F, 5F, 24F},
			{"hull", 80, 127, -9F, -62F, -9F, 18F, 5F, 18F},
			{"hull", 0, 153, -5F, -66F, -5F, 10F, 4F, 10F},
			{"glow", 62, 167, -1.5F, -68F, -1.5F, 3F, 2F, 3F},
			{"door_f", 136, 0, -11F, -48F, 12F, 22F, 40F, 3F},
			{"door_f", 0, 167, -11F, -17F, 14.6F, 22F, 4F, 1F},
			{"door_f", 92, 153, -8F, -43F, 14.6F, 16F, 9F, 1F},
			{"door_f", 74, 167, -7.5F, -39.5F, 15.2F, 5F, 3F, 1F},
			{"door_f", 74, 167, 2.5F, -39.5F, 15.2F, 5F, 3F, 1F},
			{"door_f", 120, 62, -9F, -44F, 11.4F, 18F, 32F, 1F},
			{"door_r", 0, 0, 12F, -48F, -11F, 3F, 40F, 22F},
			{"door_r", 0, 127, 14.6F, -17F, -11F, 1F, 4F, 22F},
			{"door_r", 46, 127, 14.6F, -43F, -8F, 1F, 9F, 16F},
			{"door_r", 190, 153, 15.2F, -39.5F, 2.5F, 1F, 3F, 5F},
			{"door_r", 190, 153, 15.2F, -39.5F, -7.5F, 1F, 3F, 5F},
			{"door_r", 50, 0, 11.4F, -44F, -9F, 1F, 32F, 18F},
			{"door_b", 136, 0, -11F, -48F, -15F, 22F, 40F, 3F},
			{"door_b", 0, 167, -11F, -17F, -15.6F, 22F, 4F, 1F},
			{"door_b", 92, 153, -8F, -43F, -15.6F, 16F, 9F, 1F},
			{"door_b", 74, 167, 2.5F, -39.5F, -16.2F, 5F, 3F, 1F},
			{"door_b", 74, 167, -7.5F, -39.5F, -16.2F, 5F, 3F, 1F},
			{"door_b", 120, 62, -9F, -44F, -12.4F, 18F, 32F, 1F},
			{"door_l", 0, 0, -15F, -48F, -11F, 3F, 40F, 22F},
			{"door_l", 0, 127, -15.6F, -17F, -11F, 1F, 4F, 22F},
			{"door_l", 46, 127, -15.6F, -43F, -8F, 1F, 9F, 16F},
			{"door_l", 190, 153, -16.2F, -39.5F, -7.5F, 1F, 3F, 5F},
			{"door_l", 190, 153, -16.2F, -39.5F, 2.5F, 1F, 3F, 5F},
			{"door_l", 50, 0, -12.4F, -44F, -9F, 1F, 32F, 18F},
		});
		ship("lander", 512, new Object[][] {
			{"hull", 0, 176, -22F, -9F, -22F, 44F, 3F, 44F},
			{"hull", 120, 262, -15F, -6F, -15F, 30F, 3F, 30F},
			{"hull", 168, 299, 8F, -6F, 8F, 11F, 4F, 11F},
			{"hull", 168, 299, 8F, -6F, -19F, 11F, 4F, 11F},
			{"hull", 168, 299, -19F, -6F, -19F, 11F, 4F, 11F},
			{"hull", 168, 299, -19F, -6F, 8F, 11F, 4F, 11F},
			{"hull", 58, 331, 9.5F, -2F, 9.5F, 8F, 2F, 8F},
			{"hull", 58, 331, 9.5F, -2F, -17.5F, 8F, 2F, 8F},
			{"hull", 58, 331, -17.5F, -2F, -17.5F, 8F, 2F, 8F},
			{"hull", 58, 331, -17.5F, -2F, 9.5F, 8F, 2F, 8F},
			{"glow", 144, 331, 10.5F, -0.5F, 10.5F, 6F, 1F, 6F},
			{"glow", 144, 331, 10.5F, -0.5F, -16.5F, 6F, 1F, 6F},
			{"glow", 144, 331, -16.5F, -0.5F, -16.5F, 6F, 1F, 6F},
			{"glow", 144, 331, -16.5F, -0.5F, 10.5F, 6F, 1F, 6F},
			{"hull", 212, 299, 20F, -8F, 20F, 5F, 8F, 5F},
			{"hull", 212, 299, 20F, -8F, -25F, 5F, 8F, 5F},
			{"hull", 212, 299, -25F, -8F, -25F, 5F, 8F, 5F},
			{"hull", 212, 299, -25F, -8F, 20F, 5F, 8F, 5F},
			{"hull", 88, 127, 17F, -50F, 17F, 6F, 42F, 6F},
			{"hull", 88, 127, 17F, -50F, -23F, 6F, 42F, 6F},
			{"hull", 88, 127, -23F, -50F, -23F, 6F, 42F, 6F},
			{"hull", 88, 127, -23F, -50F, 17F, 6F, 42F, 6F},
			{"hull", 90, 331, 16.5F, -12F, 16.5F, 7F, 3F, 7F},
			{"hull", 90, 331, 16.5F, -12F, -23.5F, 7F, 3F, 7F},
			{"hull", 90, 331, -23.5F, -12F, -23.5F, 7F, 3F, 7F},
			{"hull", 90, 331, -23.5F, -12F, 16.5F, 7F, 3F, 7F},
			{"hull", 136, 299, 22F, -42F, 22F, 4F, 16F, 4F},
			{"hull", 136, 299, 22F, -42F, -26F, 4F, 16F, 4F},
			{"hull", 136, 299, -26F, -42F, -26F, 4F, 16F, 4F},
			{"hull", 136, 299, -26F, -42F, 22F, 4F, 16F, 4F},
			{"hull", 152, 299, 23F, -54F, 23F, 4F, 12F, 4F},
			{"hull", 152, 299, 23F, -54F, -27F, 4F, 12F, 4F},
			{"hull", 152, 299, -27F, -54F, -27F, 4F, 12F, 4F},
			{"hull", 152, 299, -27F, -54F, 23F, 4F, 12F, 4F},
			{"hull", 232, 299, 22F, -62F, 22F, 3F, 8F, 3F},
			{"hull", 232, 299, 22F, -62F, -25F, 3F, 8F, 3F},
			{"hull", 232, 299, -25F, -62F, -25F, 3F, 8F, 3F},
			{"hull", 232, 299, -25F, -62F, 22F, 3F, 8F, 3F},
			{"hull", 168, 331, 21.5F, -32F, 21.5F, 5F, 2F, 5F},
			{"hull", 168, 331, 21.5F, -32F, -26.5F, 5F, 2F, 5F},
			{"hull", 168, 331, -26.5F, -32F, -26.5F, 5F, 2F, 5F},
			{"hull", 168, 331, -26.5F, -32F, 21.5F, 5F, 2F, 5F},
			{"hull", 136, 0, -6F, -50F, -6F, 12F, 41F, 12F},
			{"hull", 112, 299, -12F, -35F, 6F, 10F, 22F, 2F},
			{"hull", 0, 299, 6F, -35F, 2F, 2F, 22F, 10F},
			{"hull", 112, 299, 2F, -35F, -8F, 10F, 22F, 2F},
			{"hull", 0, 299, -8F, -35F, -12F, 2F, 22F, 10F},
			{"hull", 112, 299, 2F, -35F, 6F, 10F, 22F, 2F},
			{"hull", 0, 299, 6F, -35F, -12F, 2F, 22F, 10F},
			{"hull", 112, 299, -12F, -35F, -8F, 10F, 22F, 2F},
			{"hull", 0, 299, -8F, -35F, 2F, 2F, 22F, 10F},
			{"glow", 82, 341, -3F, -42F, 5.6F, 6F, 2F, 1F},
			{"glow", 118, 331, 5.6F, -42F, -3F, 1F, 2F, 6F},
			{"glow", 82, 341, -3F, -42F, -6.6F, 6F, 2F, 1F},
			{"glow", 118, 331, -6.6F, -42F, -3F, 1F, 2F, 6F},
			{"hull", 0, 76, -23F, -55F, -23F, 46F, 5F, 46F},
			{"hull", 0, 223, -17F, -60F, -17F, 34F, 5F, 34F},
			{"hull", 24, 299, -11F, -64F, -11F, 22F, 4F, 22F},
			{"hull", 0, 127, -2F, -69F, -20F, 4F, 9F, 40F},
			{"door_f", 176, 176, -17F, -50F, 20F, 34F, 42F, 3F},
			{"door_f", 0, 341, -17F, -17F, 22.6F, 34F, 4F, 1F},
			{"door_f", 0, 331, -14F, -45F, 22.6F, 28F, 9F, 1F},
			{"door_f", 70, 341, -11F, -41.5F, 23.2F, 5F, 3F, 1F},
			{"door_f", 70, 341, 6F, -41.5F, 23.2F, 5F, 3F, 1F},
			{"door_f", 58, 262, -15F, -46F, 19.4F, 30F, 34F, 1F},
			{"door_r", 0, 0, 20F, -50F, -17F, 3F, 42F, 34F},
			{"door_r", 136, 223, 22.6F, -17F, -17F, 1F, 4F, 34F},
			{"door_r", 0, 262, 22.6F, -45F, -14F, 1F, 9F, 28F},
			{"door_r", 132, 331, 23.2F, -41.5F, 6F, 1F, 3F, 5F},
			{"door_r", 132, 331, 23.2F, -41.5F, -11F, 1F, 3F, 5F},
			{"door_r", 74, 0, 19.4F, -46F, -15F, 1F, 34F, 30F},
			{"door_b", 176, 176, -17F, -50F, -23F, 34F, 42F, 3F},
			{"door_b", 0, 341, -17F, -17F, -23.6F, 34F, 4F, 1F},
			{"door_b", 0, 331, -14F, -45F, -23.6F, 28F, 9F, 1F},
			{"door_b", 70, 341, 6F, -41.5F, -24.2F, 5F, 3F, 1F},
			{"door_b", 70, 341, -11F, -41.5F, -24.2F, 5F, 3F, 1F},
			{"door_b", 58, 262, -15F, -46F, -20.4F, 30F, 34F, 1F},
			{"door_l", 0, 0, -23F, -50F, -17F, 3F, 42F, 34F},
			{"door_l", 136, 223, -23.6F, -17F, -17F, 1F, 4F, 34F},
			{"door_l", 0, 262, -23.6F, -45F, -14F, 1F, 9F, 28F},
			{"door_l", 132, 331, -24.2F, -41.5F, -11F, 1F, 3F, 5F},
			{"door_l", 132, 331, -24.2F, -41.5F, 6F, 1F, 3F, 5F},
			{"door_l", 74, 0, -20.4F, -46F, -15F, 1F, 34F, 30F},
		});
		// ships:end
	}
}
