package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Gravitas;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Valor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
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
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.411) The coat's raised plates (Andy: "a growing scale system ... modeled off the player like bio built"): small
 * boxes laid on the arms the way BioForms lays its steel plates, posed with the arm as it's drawn. They cover the arm as far
 * as the rank's coat does (the hand first, the shoulder last; a pauldron at Unbroken), and when the coat goes up they grow
 * in one after another from the hand ({@link #GROW_TICKS}).
 * <ul>
 * <li>Scale: rows of small overlapping scales, their lower edges lifted, staggered;</li>
 * <li>Iron: bands of plate round the forearm, with a rivet on each;</li>
 * <li>Stone: rough lumps of rock here and there;</li>
 * <li>Ash: thin flakes curling off;</li>
 * <li>Lacquer: overlapping shell segments, like a beetle's;</li>
 * <li>Concrete: thick rough-cast sheets stacked up the arm; going up, each one pillars up out of the ground (a tall column
 * shooting up from under the feet, shortening into its sheet as it slams home), several rising at once, the hand's first;</li>
 * <li>Haze has none: it's a shimmer, not a shell.</li>
 * </ul>
 * The Solmeri's {@link Gravitas} has three sets of its own, in one gold: bands, scales and long plates ({@link #solmeri(int, boolean)}); a lodestone's are banded dark red.
 * Under King's coating the plates glint in the soul colour. Textures from {@code tools/gen_valor_coats.py}.
 */
public final class ValorPlates {
	/** How long the plates take to grow in, all of them (ticks). */
	static final float GROW_TICKS = 16.0F;
	/** How far off the arm the plates sit: bare (over the sleeves), over armour (pixels). */
	public static final float OUT_BARE = 0.3F, OUT_ARMOURED = 1.05F;
	/** Rows of the arm a rank's coat covers, up from the hand (as gen_valor_coats.py's COVER). */
	static final int[] COVER = {3, 6, 8, 12, 12};
	/** The right arm (classic): its centre across, its top and bottom (pixels); a slim arm is this much as wide, its centre. */
	static final float CENTRE = -1.0F, TOP = -2.0F, HAND = 10.0F, SLIM = 0.75F, SLIM_CENTRE = -0.5F;

	/** Concrete's pillars: how far below its place a slab starts (pixels, the shoulder's height off the ground), how much longer it is as it rises, how much its rises overlap. */
	static final float PILLAR_DROP = 24.0F, PILLAR_STRETCH = 3.0F, PILLAR_OVERLAP = 0.5F;
	/** Concrete's slabs: vanilla's own light grey concrete (no new art), the King's glint on Stone's cracks. */
	static final Identifier CONCRETE_TEXTURE = Identifier.withDefaultNamespace("textures/block/light_gray_concrete.png");

	/** The Solmeri's long plates: each row's top and length (the arm's own pixels; the last only shows over the shoulder). */
	static final float[] LONG_TOPS = {7.2F, 3.6F, 0.2F, -2.6F}, LONG_LENGTHS = {2.6F, 4.4F, 4.4F, 4.0F};

	/** The plate box's size (pixels): across and down, and its thickness. */
	static final float BOX_W = 8.0F, BOX_T = 2.0F;

	/** Faces of the arm: front, outer, back (the inner one is against the body). */
	enum Face {
		FRONT(Mth.PI), OUTER(-Mth.HALF_PI), BACK(0.0F);

		/** Its turn about the arm's length, from facing back (+z). */
		final float yRot;

		Face(float yRot) {
			this.yRot = yRot;
		}
	}

	/** One plate: its face, how far across it (from the middle), the top edge's height, its size, how far its lower edge lifts. */
	record Plate(Face face, float u, float y, float w, float h, float t, float tilt) {
	}

	/** A look's plates, from the hand up, and its box. */
	record Set(List<Plate> plates, ModelPart box, Identifier texture, Identifier glow) {
	}

	private static final Map<Integer, Set> SETS = new HashMap<>(), SOLMERI = new HashMap<>();
	/** When each one's coat went up (their tickCount), while it stays up. */
	private static final Map<Integer, Integer> SINCE = new HashMap<>(), WHOLE = new HashMap<>();

	private static @Nullable MethodHandle armBends;
	private static boolean lookedForBends;

	private ValorPlates() {
	}

	/** How far {@code entity}'s plates have grown in (0-1); forgets them once the coat is down. */
	static float grow(LivingEntity entity, boolean up) {
		return grow(SINCE, entity, up);
	}

	/** How far the Solmeri's gold has spread over {@code entity}'s whole body (0-1). */
	static float whole(LivingEntity entity, boolean golden) {
		return grow(WHOLE, entity, golden);
	}

	private static float grow(Map<Integer, Integer> began, LivingEntity entity, boolean up) {
		if (!up) {
			began.remove(entity.getId());
			return 0.0F;
		}
		int since = began.computeIfAbsent(entity.getId(), id -> entity.tickCount);
		if (since > entity.tickCount) {
			// (the id taken by someone else since)
			began.put(entity.getId(), entity.tickCount);
			since = entity.tickCount;
		}
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		return Mth.clamp((entity.tickCount - since + partial) / GROW_TICKS, 0.0F, 1.0F);
	}

	/**
	 * The plates on one arm ({@code arm} posed as it's drawn now, {@code right} which), {@code out} off it; {@code glow} the
	 * King's glint's colour (0: none). {@code bends}: how the arms are folded ({@link #bends}), or null for a straight one.
	 */
	static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, boolean right, boolean slim, ValorLook.Coat coat,
		float out, int glow, float @Nullable [] bends) {
		Set set = coat.gravitas() ? solmeri(coat.shape(), coat.lode()) : set(coat.look());
		if (set == null || coat.grow() <= 0.0F) {
			return;
		}
		float covered = HAND - COVER[Mth.clamp(coat.rank(), 0, COVER.length - 1)];
		List<Plate> plates = set.plates();
		int shown = 0;
		for (Plate p : plates) {
			if (p.y() >= covered - 0.01F || p.y() < TOP && coat.rank() >= Valor.UNBROKEN) {
				shown++;
			}
		}
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		// the left arm is the right one mirrored (worked out here: a mirrored pose would turn the boxes inside out)
		float side = right ? 1.0F : -1.0F;
		if (slim) {
			poseStack.translate(side * SLIM_CENTRE / 16.0F, 0.0F, 0.0F);
			poseStack.scale(SLIM, 1.0F, 1.0F);
			poseStack.translate(-side * CENTRE / 16.0F, 0.0F, 0.0F);
		}
		boolean concrete = !coat.gravitas() && coat.look() == Valor.Look.CONCRETE.ordinal();
		int i = 0;
		for (Plate p : plates) {
			boolean pauldron = p.y() < TOP;
			if (pauldron ? coat.rank() < Valor.UNBROKEN : p.y() < covered - 0.01F) {
				continue;
			}
			// one after another from the hand (concrete's overlapping, several pillars rising at once)
			float s = concrete ? Mth.clamp(coat.grow() * (shown * PILLAR_OVERLAP + 1.0F) - i * PILLAR_OVERLAP, 0.0F, 1.0F)
				: Mth.clamp(coat.grow() * shown - i, 0.0F, 1.0F);
			i++;
			if (s <= 0.0F) {
				continue;
			}
			float rise = 0.0F, stretch = 1.0F;
			if (concrete) {
				// a pillar up out of the ground: below its place by the rest of the way, long, full width from the start
				float left = 1.0F - s;
				float e = 1.0F - left * left * left;
				rise = (PILLAR_DROP - p.y()) * (1.0F - e);
				stretch = 1.0F + PILLAR_STRETCH * (1.0F - e);
				s = 1.0F;
			}
			float x, z;
			switch (p.face()) {
				case FRONT -> {
					x = CENTRE + p.u();
					z = -2.0F - out;
				}
				case BACK -> {
					x = CENTRE - p.u();
					z = 2.0F + out;
				}
				default -> {
					x = CENTRE - 2.0F - out;
					z = p.u();
				}
			}
			poseStack.pushPose();
			int of = right ? 0 : 3;
			if (bends != null && bends[of] != 0.0F && p.y() + p.h() * 0.5F > bends[of + 1]) {
				// past the elbow: swung with the forearm, about the same line KneeBend folds the arm on
				poseStack.translate(side * CENTRE / 16.0F, bends[of + 1] / 16.0F, 0.0F);
				poseStack.rotate((bends[of + 2] != 0.0F ? Axis.ZP : Axis.XP).rotation(bends[of]));
				poseStack.translate(-side * CENTRE / 16.0F, -bends[of + 1] / 16.0F, 0.0F);
			}
			poseStack.translate(side * x / 16.0F, (p.y() + rise) / 16.0F, z / 16.0F);
			poseStack.rotate(Axis.YP, p.face() == Face.OUTER ? side * p.face().yRot : p.face().yRot);
			poseStack.rotate(Axis.XP, p.tilt());
			poseStack.scale(p.w() / BOX_W * s, p.h() / BOX_W * s * stretch, p.t() / BOX_T * s);
			collector.order(1).submitModelPart(set.box(), poseStack, RenderTypes.entityCutout(set.texture()), light, OverlayTexture.NO_OVERLAY, null, -1);
			if (glow != 0) {
				collector.order(2).submitModelPart(set.box(), poseStack, RenderTypes.eyes(set.glow()), light, OverlayTexture.NO_OVERLAY, null, glow);
			}
			poseStack.popPose();
		}
		poseStack.popPose();
	}

	/** How Jaymo's Powers folds {@code model}'s arms as {@code state} has them ({@code LimbBends.arms}), or null without it. */
	static float @Nullable [] bends(HumanoidModel<?> model, Object state) {
		if (!lookedForBends) {
			lookedForBends = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					armBends = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.LimbBends"), "arms",
						MethodType.methodType(float[].class, HumanoidModel.class, Object.class));
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' LimbBends (older Powers?)", e);
				}
			}
		}
		if (armBends == null) {
			return null;
		}
		try {
			return (float[]) armBends.invoke(model, state);
		} catch (Throwable e) {
			armBends = null;
			JaymosKingdoms.LOGGER.warn("Couldn't bend the plates with the arms", e);
			return null;
		}
	}

	/** {@code look}'s plates (null for Haze), made once. */
	private static Set set(int look) {
		Valor.Look kind = Valor.Look.values()[Mth.clamp(look, 0, Valor.Look.values().length - 1)];
		if (kind == Valor.Look.HAZE) {
			return null;
		}
		return SETS.computeIfAbsent(kind.ordinal(), k -> new Set(plates(kind), box(),
			kind == Valor.Look.CONCRETE ? CONCRETE_TEXTURE : JaymosKingdoms.id("textures/entity/valor/plate_" + kind.key() + ".png"),
			JaymosKingdoms.id("textures/entity/valor/plate_" + kind.artKey() + "_glow.png")));
	}

	/** The Solmeri's plates of one shape ({@link Gravitas.Shape}), made once; a lodestone's with dark red bands through the gold. */
	private static Set solmeri(int shape, boolean lode) {
		Gravitas.Shape kind = Gravitas.Shape.values()[Mth.clamp(shape, 0, Gravitas.Shape.values().length - 1)];
		return SOLMERI.computeIfAbsent(kind.ordinal() * 2 + (lode ? 1 : 0), k -> new Set(plates(kind), box(),
			JaymosKingdoms.id("textures/entity/valor/plate_solmeri_" + kind.key() + (lode ? "_lode" : "") + ".png"),
			JaymosKingdoms.id("textures/entity/valor/plate_solmeri_" + kind.key() + "_glow.png")));
	}

	/** Where the Solmeri's plates of one shape go, the hand's first ({@code tools/valor_check.py} draws them so too). */
	static List<Plate> plates(Gravitas.Shape shape) {
		List<Plate> out = new ArrayList<>();
		switch (shape) {
			case BANDS -> {
				for (float y = HAND - 1.4F; y >= TOP; y -= 2.6F) {
					for (Face f : Face.values()) {
						out.add(new Plate(f, 0.0F, y, 4.4F, 1.3F, 0.45F, 0.04F));
					}
				}
			}
			case SCALES -> scales(out);
			case LONG -> {
				// (their tops, from the hand's: each row's points lie over the next one's tops)
				for (int row = 0; row < LONG_TOPS.length; row++) {
					for (Face f : Face.values()) {
						for (float u = -1.0F; u <= 1.0F; u += 2.0F) {
							out.add(new Plate(f, u, LONG_TOPS[row], 2.1F, LONG_LENGTHS[row], 0.45F, 0.08F));
						}
					}
				}
			}
		}
		shoulder(out);
		return out;
	}

	/** The plate box: {@link #BOX_W} across and down, {@link #BOX_T} out from its top edge's middle (each plate is this, scaled), so its faces show the texture's 8x8 pattern. */
	private static ModelPart box() {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("plate", CubeListBuilder.create().texOffs(0, 0).addBox(-BOX_W / 2.0F, 0.0F, 0.0F, BOX_W, BOX_W, BOX_T), PartPose.ZERO);
		return LayerDefinition.create(mesh, 32, 16).bakeRoot();
	}

	/** Where a look's plates go, the hand's first. */
	static List<Plate> plates(Valor.Look look) {
		List<Plate> out = new ArrayList<>();
		Random r = new Random(41L + look.ordinal());
		switch (look) {
			case SCALE -> {
				scales(out);
			}
			case IRON -> {
				for (float y = HAND - 1.4F; y >= TOP; y -= 2.6F) {
					for (Face f : Face.values()) {
						out.add(new Plate(f, 0.0F, y, 4.4F, 1.3F, 0.45F, 0.04F));
						out.add(new Plate(f, 0.0F, y + 0.35F, 0.7F, 0.7F, 0.8F, 0.0F));
					}
				}
			}
			case STONE -> {
				for (float y = HAND - 1.8F; y >= TOP; y -= 1.7F) {
					int n = 1 + r.nextInt(2);
					for (int k = 0; k < n; k++) {
						Face f = Face.values()[r.nextInt(Face.values().length)];
						float size = 1.4F + r.nextFloat() * 0.8F;
						out.add(new Plate(f, (r.nextFloat() - 0.5F) * 2.4F, y, size, size * (0.8F + r.nextFloat() * 0.3F), 0.7F + r.nextFloat() * 0.5F,
							(r.nextFloat() - 0.3F) * 0.3F));
					}
				}
			}
			case ASH -> {
				for (float y = HAND - 1.2F; y >= TOP; y -= 1.9F) {
					Face f = Face.values()[r.nextInt(Face.values().length)];
					out.add(new Plate(f, (r.nextFloat() - 0.5F) * 2.6F, y, 1.2F + r.nextFloat() * 0.6F, 0.9F, 0.2F, 0.6F + r.nextFloat() * 0.3F));
				}
			}
			case LACQUER -> {
				for (float y = HAND - 2.4F; y >= TOP - 0.4F; y -= 1.9F) {
					for (Face f : Face.values()) {
						out.add(new Plate(f, 0.0F, y, 4.5F, 2.4F, 0.5F, 0.22F));
					}
				}
			}
			case CONCRETE -> {
				// thick sheets, a little off true each (poured, not forged), each overlapping the one below
				for (float y = HAND - 2.8F; y >= TOP - 0.4F; y -= 2.4F) {
					for (Face f : Face.values()) {
						out.add(new Plate(f, (r.nextFloat() - 0.5F) * 0.5F, y, 4.6F + r.nextFloat() * 0.5F, 2.8F + r.nextFloat() * 0.4F,
							0.9F + r.nextFloat() * 0.3F, 0.08F + r.nextFloat() * 0.1F));
					}
				}
			}
			default -> {
				return out;
			}
		}
		shoulder(out);
		return out;
	}

	/** Rows of three scales a face, staggered, each overlapping the one below. */
	private static void scales(List<Plate> out) {
		int row = 0;
		for (float y = HAND - 1.6F; y >= TOP - 0.2F; y -= 1.1F, row++) {
			float off = row % 2 == 0 ? 0.0F : 0.65F;
			for (Face f : Face.values()) {
				for (float u = -1.3F + off; u <= 1.35F; u += 1.3F) {
					out.add(new Plate(f, u, y, 1.6F, 1.6F, 0.35F, 0.45F));
				}
			}
		}
	}

	/** Unbroken: a pauldron over the shoulder's outer face, in two tiers. */
	private static void shoulder(List<Plate> out) {
		out.add(new Plate(Face.OUTER, 0.0F, TOP - 0.6F, 4.8F, 2.6F, 0.6F, 0.7F));
		out.add(new Plate(Face.OUTER, 0.0F, TOP - 1.6F, 4.2F, 2.0F, 0.6F, 0.9F));
	}
}
