package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Fallen;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): the one of the Divine-born who fell in the fight in the sky ({@link Fallen#FELL}) carries a scar on the
 * face, "varied every time, no two the same". Each one's scar is rolled from its UUID, so it is the same every time it is
 * seen and on every client: where it sits (across an eye, down a cheek, over the brow, along the jaw, slashed right across
 * the face, or at the temple), which side, how long, at what slant, how jagged (one to three kinked strokes), how thick,
 * and now and then a second claw line beside it, a small second nick, or black stitches across it.
 * <p>
 * No new art (Andy: the face parts' way, "for now"): every stroke is a thin raised box cut from texels Powers' healed-wound
 * texture already has ({@code cut_cauterized.png}): its rust-brown run for the scar, its black for the stitches. Drawn by
 * {@link VillagerLooks} on the villager's head (MCA's skin body where MCA draws it), only with Powers loaded (the texture is
 * Powers'). {@code tools/fallen_scar_preview.py} draws a sheet of rolled scars and checks every face lands on those texels.
 */
public final class FallenScar {
	static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("jaymospowers", "textures/entity/wounds/cut_cauterized.png");
	/** Where the boxes' texels are on {@link #TEXTURE}: the scar's rust brown at row 18 (x 1 to 3), the stitches' black at row 3 (x 3 to 5). */
	static final int SCAR_U = 1, SCAR_V = 18, STITCH_U = 3, STITCH_V = 3;
	/** A stroke's box before it is stretched: 1 pixel long, {@link #BAND} high, standing {@link #DEPTH} off the skin (stitches a little more). */
	static final float BAND = 0.5F, DEPTH = 0.25F, STITCH_DEPTH = 0.3F;
	/** How far the face reaches (head pixels): x -4 to 4, y -8 (the crown) to 0 (the chin); a scar's line keeps this far inside (its own thickness is under that). */
	static final float EDGE = 0.4F;
	/** Mixed into the UUID, so the scar's roll isn't the same as any other roll on the UUID. */
	static final long SALT = 0x5CA7F411E7L;

	/** Where a scar sits, and how often each is rolled. */
	enum Place {
		EYE(3), CHEEK(3), BROW(2), JAW(1), ACROSS(2), TEMPLE(1);

		final int weight;

		Place(int weight) {
			this.weight = weight;
		}
	}

	/**
	 * One stroke: from (x, y) on its face of the head (head pixels; the side faces' x runs front to back), turned {@code angle}
	 * degrees, {@code length} long and {@code thick} high; {@code yaw} 0 on the face, 90 or -90 on a side.
	 */
	record Stroke(float x, float y, float angle, float length, float thick, int yaw, boolean stitch) {
	}

	record Scar(List<Stroke> strokes) {
	}

	private static final Map<UUID, Scar> ROLLED = new HashMap<>();
	private static @Nullable ModelPart scarPart, stitchPart;

	private FallenScar() {
	}

	/** {@code entity}'s scar, or null: not one of the Divine-born who fell in the fight (or Powers, whose texture it is, isn't here). */
	static @Nullable Scar of(Entity entity) {
		if (!Fallen.FELL.equals(Fallen.why(entity)) || !FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		return ROLLED.computeIfAbsent(entity.getUUID(), FallenScar::roll);
	}

	/** On the head of {@code model} (posed as drawn). */
	static void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, HumanoidModel<?> model, Scar scar) {
		if (scarPart == null) {
			scarPart = bake(SCAR_U, SCAR_V, DEPTH);
			stitchPart = bake(STITCH_U, STITCH_V, STITCH_DEPTH);
		}
		poseStack.pushPose();
		model.head.translateAndRotate(poseStack);
		for (Stroke s : scar.strokes()) {
			poseStack.pushPose();
			if (s.yaw() != 0) {
				poseStack.rotate(new Quaternionf().rotationY(s.yaw() * Mth.DEG_TO_RAD));
			}
			poseStack.translate(s.x() / 16.0F, s.y() / 16.0F, -4.0F / 16.0F);
			poseStack.rotate(new Quaternionf().rotationZ(s.angle() * Mth.DEG_TO_RAD));
			poseStack.scale(s.length(), s.thick() / BAND, 1.0F);
			collector.order(1).submitModelPart(s.stitch() ? stitchPart : scarPart, poseStack, RenderTypes.entityCutout(TEXTURE), lightCoords,
				OverlayTexture.NO_OVERLAY, null, -1);
			poseStack.popPose();
		}
		poseStack.popPose();
	}

	/** A stroke's box: x 0 to 1 (stretched to its length), centred on its line, out from the skin (z 0) by {@code depth}. */
	private static ModelPart bake(int u, int v, float depth) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("stroke", CubeListBuilder.create().texOffs(u, v).addBox(0.0F, -BAND / 2.0F, -depth, 1.0F, BAND, depth),
			PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64).bakeRoot();
	}

	// ---- the roll

	static Scar roll(UUID id) {
		Random r = new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits() ^ SALT);
		List<Stroke> strokes = new ArrayList<>();
		int side = r.nextBoolean() ? 1 : -1;
		Place place = pick(r);
		float thick = 0.35F + r.nextFloat() * 0.3F;
		List<Stroke> main = line(r, place, side, thick);
		strokes.addAll(main);
		Stroke first = main.get(0), last = main.get(main.size() - 1);
		float angle = (float) Math.toDegrees(Math.atan2(end(last)[1] - first.y(), end(last)[0] - first.x()));
		float length = (float) Math.hypot(end(last)[0] - first.x(), end(last)[1] - first.y());
		int yaw = first.yaw();
		if (r.nextFloat() < 0.25F) {
			// a second claw line beside it, shorter
			float off = (1.0F + r.nextFloat() * 0.4F) * (r.nextBoolean() ? 1 : -1);
			float share = 0.6F + r.nextFloat() * 0.3F;
			float nx = -Mth.sin(angle * Mth.DEG_TO_RAD) * off, ny = Mth.cos(angle * Mth.DEG_TO_RAD) * off;
			float along = (1.0F - share) * length * r.nextFloat();
			strokes.add(new Stroke(first.x() + nx + Mth.cos(angle * Mth.DEG_TO_RAD) * along, first.y() + ny + Mth.sin(angle * Mth.DEG_TO_RAD) * along,
				angle + (r.nextFloat() - 0.5F) * 10.0F, length * share, thick * 0.85F, yaw, false));
		}
		if (r.nextFloat() < 0.3F) {
			// sewn shut once: two to four black stitches across it (fewer on a short one, about one to each 1.5 pixels)
			int n = Math.min(2 + r.nextInt(3), Math.max(1, (int) (length / 1.5F)));
			float span = 1.0F + r.nextFloat() * 0.4F;
			for (int i = 0; i < n; i++) {
				float t = (i + 1.0F) / (n + 1.0F) * length;
				float cx = first.x() + Mth.cos(angle * Mth.DEG_TO_RAD) * t, cy = first.y() + Mth.sin(angle * Mth.DEG_TO_RAD) * t;
				float across = angle + 90.0F + (r.nextFloat() - 0.5F) * 20.0F;
				strokes.add(new Stroke(cx - Mth.cos(across * Mth.DEG_TO_RAD) * span / 2.0F, cy - Mth.sin(across * Mth.DEG_TO_RAD) * span / 2.0F, across,
					span, 0.3F, yaw, true));
			}
		}
		List<Stroke> fitted = fit(strokes);
		if (r.nextFloat() < 0.2F) {
			// a small second nick somewhere else on the face
			Place other = pick(r);
			List<Stroke> nick = line(r, other == Place.TEMPLE || other == Place.ACROSS ? Place.CHEEK : other, r.nextBoolean() ? side : -side,
				0.3F + r.nextFloat() * 0.15F);
			Stroke n = nick.get(0);
			fitted = new ArrayList<>(fitted);
			fitted.addAll(fit(List.of(new Stroke(n.x(), n.y(), n.angle(), 1.2F + r.nextFloat() * 0.8F, n.thick(), n.yaw(), false))));
		}
		return new Scar(List.copyOf(fitted));
	}

	private static Place pick(Random r) {
		int total = 0;
		for (Place p : Place.values()) {
			total += p.weight;
		}
		int roll = r.nextInt(total);
		for (Place p : Place.values()) {
			roll -= p.weight;
			if (roll < 0) {
				return p;
			}
		}
		return Place.CHEEK;
	}

	/** The scar's line: its middle, length and slant by where it sits, cut into one to three kinked strokes. */
	private static List<Stroke> line(Random r, Place place, int side, float thick) {
		float cx, cy, length, angle;
		int yaw = 0;
		switch (place) {
			case EYE -> {
				// brow to cheek through the eye (the eyes at y -5 to -4, x 1 to 3 each side)
				cx = side * (1.4F + r.nextFloat() * 1.2F);
				cy = -4.5F + (r.nextFloat() - 0.5F) * 0.8F;
				length = 4.5F + r.nextFloat() * 2.0F;
				angle = 90.0F + (r.nextFloat() - 0.5F) * 50.0F;
			}
			case CHEEK -> {
				cx = side * (2.0F + r.nextFloat() * 1.2F);
				cy = -2.2F + (r.nextFloat() - 0.5F) * 1.2F;
				length = 2.5F + r.nextFloat() * 1.5F;
				angle = (r.nextFloat() - 0.5F) * 100.0F;
			}
			case BROW -> {
				cx = side * (0.8F + r.nextFloat() * 2.0F);
				cy = -6.4F + (r.nextFloat() - 0.5F) * 0.8F;
				length = 2.0F + r.nextFloat() * 1.8F;
				angle = (r.nextFloat() - 0.5F) * 60.0F;
			}
			case JAW -> {
				cx = side * r.nextFloat() * 2.5F;
				cy = -0.9F + (r.nextFloat() - 0.5F) * 0.4F;
				length = 2.0F + r.nextFloat() * 1.5F;
				angle = (r.nextFloat() - 0.5F) * 40.0F;
			}
			case ACROSS -> {
				// slashed right across the face, brow to the other cheek
				cx = side * r.nextFloat() * 0.8F;
				cy = -4.0F + (r.nextFloat() - 0.5F) * 1.0F;
				length = 6.0F + r.nextFloat() * 2.5F;
				angle = side * (35.0F + r.nextFloat() * 25.0F);
			}
			default -> {
				// at the temple, on the side of the head
				yaw = side * 90;
				cx = (r.nextFloat() - 0.5F) * 2.0F;
				cy = -5.0F + (r.nextFloat() - 0.5F) * 2.0F;
				length = 2.5F + r.nextFloat() * 1.5F;
				angle = 90.0F + (r.nextFloat() - 0.5F) * 60.0F;
			}
		}
		int pieces = 1 + r.nextInt(3);
		float[] shares = new float[pieces];
		float sum = 0.0F;
		for (int i = 0; i < pieces; i++) {
			shares[i] = 0.6F + r.nextFloat();
			sum += shares[i];
		}
		float x = cx - Mth.cos(angle * Mth.DEG_TO_RAD) * length / 2.0F, y = cy - Mth.sin(angle * Mth.DEG_TO_RAD) * length / 2.0F;
		List<Stroke> strokes = new ArrayList<>();
		for (int i = 0; i < pieces; i++) {
			float a = pieces == 1 ? angle : angle + (r.nextFloat() - 0.5F) * 24.0F;
			float l = length * shares[i] / sum;
			// tapering a little toward the ends
			float t = thick * (pieces == 1 || i == pieces / 2 ? 1.0F : 0.8F);
			Stroke s = new Stroke(x, y, a, l, t, yaw, false);
			strokes.add(s);
			float[] e = end(s);
			x = e[0];
			y = e[1];
		}
		return strokes;
	}

	static float[] end(Stroke s) {
		return new float[] {s.x() + Mth.cos(s.angle() * Mth.DEG_TO_RAD) * s.length(), s.y() + Mth.sin(s.angle() * Mth.DEG_TO_RAD) * s.length()};
	}

	/** Shrunk toward its middle until every stroke keeps on its face of the head ({@link #EDGE} inside). */
	static List<Stroke> fit(List<Stroke> strokes) {
		float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
		for (Stroke s : strokes) {
			float[] e = end(s);
			minX = Math.min(minX, Math.min(s.x(), e[0]));
			maxX = Math.max(maxX, Math.max(s.x(), e[0]));
			minY = Math.min(minY, Math.min(s.y(), e[1]));
			maxY = Math.max(maxY, Math.max(s.y(), e[1]));
		}
		float lo = -4.0F + EDGE, hi = 4.0F - EDGE, top = -8.0F + EDGE, bottom = -EDGE;
		float cx = Mth.clamp((minX + maxX) / 2.0F, lo + 0.5F, hi - 0.5F), cy = Mth.clamp((minY + maxY) / 2.0F, top + 0.5F, bottom - 0.5F);
		float mx = (minX + maxX) / 2.0F, my = (minY + maxY) / 2.0F, halfW = (maxX - minX) / 2.0F, halfH = (maxY - minY) / 2.0F;
		float k = Math.min(Math.min(1.0F, reach(halfW, cx - lo)), Math.min(reach(halfW, hi - cx), Math.min(reach(halfH, cy - top), reach(halfH, bottom - cy))));
		List<Stroke> out = new ArrayList<>(strokes.size());
		for (Stroke s : strokes) {
			out.add(new Stroke(cx + (s.x() - mx) * k, cy + (s.y() - my) * k, s.angle(), s.length() * k, s.thick(), s.yaw(), s.stitch()));
		}
		return out;
	}

	/** How much a half-width {@code half} has to shrink to fit in {@code room}. */
	private static float reach(float half, float room) {
		return half <= room ? 1.0F : room / half;
	}
}
