package com.jaymospowers.client.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.wet.ArmourGrimeTextures;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.XRayHits;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The x-ray of a blunt blow ({@link XRayHits}), drawn: for a moment the struck part of a body built like a person goes
 * dark under its skin and its bone shows through, lit white, as in an x-ray: a limb's long bone with its knobbed ends,
 * the skull with its sockets and jaw, or the ribs, spine and hips. A break is cracked clean through in red, a dent shows a
 * star of small cracks where it landed, and a critical hit flashes the whole bone bright. Painted into the body's own
 * skin layout ({@code WoundBlood.face}'s rectangles, base and outer layer both), so it sits on the model wherever the part
 * is, posed or ragdolled; anything not drawn with a person's model is left as it is.
 */
public final class XRayLayer {
	/** How long it shows (milliseconds), and how much of that it stays at full strength before fading. */
	static final long LIFE_MS = 700L;
	static final float HOLD = 0.3F;
	/** The dark under the skin (RGB) and how dark it gets at full strength (0 to 1). */
	static final int DARK = 0x0B1824;
	static final float DARK_ALPHA = 0.6F;
	/** Bone, its glow over the dark, and the red of a crack. */
	static final int BONE = 0xFFF2F6FF, CRACK = 0xFFFF3A28;

	record Shot(int part, int kind, int seed, long at) {
	}

	/** On a render state: what to draw and how strongly (0 to 1). */
	record Shown(int part, int kind, int seed, float strength) {
	}

	static final RenderStateDataKey<Shown> KEY = RenderStateDataKey.create(() -> "jaymospowers:xray");
	private static final Map<Integer, Shot> SHOTS = new HashMap<>();
	private static final Map<String, Identifier[]> MADE = new HashMap<>();
	private static final Map<Identifier, int[]> SIZES = new HashMap<>();
	private static int made;

	private XRayLayer() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> helper.register((RenderLayer) new Layer(renderer)));
		ClientPlayNetworking.registerGlobalReceiver(XRayHits.Hit.TYPE, (payload, context) ->
			SHOTS.put(payload.entity(), new Shot(payload.part(), payload.kind(), payload.seed(), net.minecraft.util.Util.getMillis())));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			MADE.clear();
			SHOTS.clear();
		});
	}

	/** From every living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (SHOTS.isEmpty()) {
			state.setData(KEY, null);
			return;
		}
		Shot shot = SHOTS.get(entity.getId());
		long age = shot == null ? LIFE_MS : net.minecraft.util.Util.getMillis() - shot.at();
		if (age >= LIFE_MS) {
			if (shot != null) {
				SHOTS.remove(entity.getId());
			}
			state.setData(KEY, null);
			return;
		}
		float t = age / (float) LIFE_MS;
		float strength = t < HOLD ? 1.0F : 1.0F - (t - HOLD) / (1.0F - HOLD);
		state.setData(KEY, new Shown(shot.part(), shot.kind(), shot.seed(), Mth.clamp(strength, 0.0F, 1.0F)));
	}

	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		private final LivingEntityRenderer<?, S, M> renderer;

		Layer(LivingEntityRenderer<?, S, M> renderer) {
			super(renderer);
			this.renderer = renderer;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Shown shown = state.getData(KEY);
			if (shown == null || state.isInvisible || !(this.getParentModel() instanceof HumanoidModel)) {
				return;
			}
			Identifier skin;
			try {
				skin = this.renderer.getTextureLocation(state);
			} catch (RuntimeException e) {
				return;
			}
			Identifier[] pictures = skin == null ? null : pictures(skin, shown);
			if (pictures == null) {
				return;
			}
			int dark = Mth.clamp(Math.round(255 * DARK_ALPHA * shown.strength()), 0, 255) << 24 | DARK;
			collector.order(3).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucent(pictures[0]), lightCoords,
				OverlayTexture.NO_OVERLAY, dark, null, state.outlineColor);
			// the bone glows: white, faded by multiplying it down (the glow adds light)
			float lit = shown.strength() * (shown.kind() == XRayHits.CRIT ? 1.0F : 0.85F);
			int grey = Mth.clamp(Math.round(255 * lit), 0, 255);
			collector.order(4).submitModel(this.getParentModel(), state, poseStack, RenderTypes.eyes(pictures[1]), lightCoords,
				OverlayTexture.NO_OVERLAY, 0xFF000000 | grey << 16 | grey << 8 | grey, null, state.outlineColor);
		}
	}

	/** The dark and the bone pictures for {@code shown} on a body drawn from {@code skin}, made once; null if it can't be read. */
	private static Identifier @Nullable [] pictures(Identifier skin, Shown shown) {
		int[] size = SIZES.get(skin);
		if (size == null) {
			NativeImage base = ArmourGrimeTextures.copy(skin);
			size = base == null ? new int[] {0, 0} : new int[] {base.getWidth(), base.getHeight()};
			if (base != null) {
				base.close();
			}
			SIZES.put(skin, size);
		}
		int w = size[0], h = size[1];
		if (w < 64 || w != h && w != h * 2) {
			return null;
		}
		String key = w + "x" + h + "|" + shown.part() + "|" + shown.kind() + "|" + (shown.seed() & 0x7);
		Identifier[] done = MADE.get(key);
		if (done != null) {
			return done;
		}
		if (MADE.size() > 64) {
			Minecraft minecraft = Minecraft.getInstance();
			for (Identifier[] ids : MADE.values()) {
				minecraft.getTextureManager().release(ids[0]);
				minecraft.getTextureManager().release(ids[1]);
			}
			MADE.clear();
		}
		NativeImage dark = new NativeImage(w, h, true), bone = new NativeImage(w, h, true);
		new Painter(dark, bone, w / 64, w == h * 2).paint(shown.part(), shown.kind(), new Random(shown.seed() & 0x7));
		Identifier[] ids = {JaymosPowers.id("xray/" + made++), JaymosPowers.id("xray/" + made++)};
		Minecraft.getInstance().getTextureManager().register(ids[0], new DynamicTexture(ids[0]::toString, dark));
		Minecraft.getInstance().getTextureManager().register(ids[1], new DynamicTexture(ids[1]::toString, bone));
		MADE.put(key, ids);
		return ids;
	}

	/** Paints one part's dark and bones, face by face, in the 64-wide layout scaled by {@code unit}. */
	static final class Painter {
		private final NativeImage dark, bone;
		private final int unit;
		private final boolean old;

		Painter(NativeImage dark, NativeImage bone, int unit, boolean old) {
			this.dark = dark;
			this.bone = bone;
			this.unit = Math.max(1, unit);
			this.old = old;
		}

		void paint(int part, int kind, Random random) {
			String what = part == Dismember.HEAD ? "head" : (part & Dismember.ARMS) != 0 ? "arm" : (part & Dismember.LEGS) != 0 ? "leg" : "body";
			// x, y, wide, deep, tall of the part's box in the skin, and where its outer layer sits (the old layout has none)
			int[] box = switch (part) {
				case Dismember.HEAD -> new int[] {0, 0, 8, 8, 8, 32, 0};
				case Dismember.RIGHT_ARM -> new int[] {40, 16, 4, 4, 12, 0, 16};
				case Dismember.LEFT_ARM -> this.old ? new int[] {40, 16, 4, 4, 12, 0, 16} : new int[] {32, 48, 4, 4, 12, 16, 0};
				case Dismember.RIGHT_LEG -> new int[] {0, 16, 4, 4, 12, 0, 16};
				case Dismember.LEFT_LEG -> this.old ? new int[] {0, 16, 4, 4, 12, 0, 16} : new int[] {16, 48, 4, 4, 12, -16, 0};
				default -> new int[] {16, 16, 8, 4, 12, 0, 16};
			};
			// the crack's row (a share down the part) and the dent's place, the same for every face
			float crackAt = 0.3F + random.nextFloat() * 0.4F;
			float dentX = 0.3F + random.nextFloat() * 0.4F, dentY = 0.25F + random.nextFloat() * 0.5F;
			// the base layer, and (on the newer layout) the outer layer over it, so clothes on the skin don't hide it
			for (int layer = 0; layer < (this.old ? 1 : 2); layer++) {
				int ox = layer == 0 ? 0 : box[5], oy = layer == 0 ? 0 : box[6];
				for (int side = 0; side < 4; side++) {
					int[] r = face(box, side);
					r[0] += ox;
					r[1] += oy;
					this.fill(r);
					this.bones(what, side, r);
					if (kind == XRayHits.BREAK) {
						this.crack(r, crackAt, random.nextLong());
					} else if (kind == XRayHits.DENT) {
						this.star(r, dentX, dentY);
					}
				}
			}
		}

		/** One face of a part's box: 0 front, 1 its right, 2 back, 3 its left. */
		private static int[] face(int[] box, int side) {
			int x = box[0], y = box[1], wide = box[2], deep = box[3], tall = box[4];
			int top = y + deep;
			return switch (side) {
				case 1 -> new int[] {x, top, deep, tall};
				case 2 -> new int[] {x + deep + wide + deep, top, wide, tall};
				case 3 -> new int[] {x + deep + wide, top, deep, tall};
				default -> new int[] {x + deep, top, wide, tall};
			};
		}

		private void fill(int[] r) {
			for (int y = 0; y < r[3]; y++) {
				for (int x = 0; x < r[2]; x++) {
					this.set(this.dark, r, x, y, 0xFFFFFFFF);
				}
			}
		}

		/** The bones seen through face {@code side} of the part {@code what}, in face pixels. */
		private void bones(String what, int side, int[] r) {
			int fw = r[2], fh = r[3];
			switch (what) {
				case "head" -> {
					if (side == 0) {
						// the skull from the front: brow and cheeks, two sockets, the nose, the jaw and its teeth
						this.rect(r, 1, 0, 6, 6);
						this.clear(r, 2, 3, 2, 2);
						this.clear(r, 5, 3, 2, 2);
						this.clear(r, 4, 5, 1, 1);
						this.rect(r, 2, 6, 4, 2);
						this.clear(r, 3, 6, 1, 1);
						this.clear(r, 5, 6, 1, 1);
					} else if (side == 2) {
						this.rect(r, 1, 0, 6, 7);
					} else {
						// the side: the round of the skull and the jaw below it, toward the face
						this.rect(r, 1, 0, 6, 6);
						this.rect(r, side == 1 ? 1 : 3, 6, 4, 2);
						this.clear(r, side == 1 ? 1 : 5, 3, 2, 1);
					}
				}
				case "body" -> {
					if (side == 0 || side == 2) {
						// spine, ribs (shorter lower down), and the hips
						this.rect(r, 3, 0, 2, fh);
						for (int k = 0; k < 4; k++) {
							int in = k == 3 ? 2 : 1;
							this.rect(r, in, 1 + k * 2, fw - in * 2, 1);
						}
						if (side == 2) {
							// the shoulder blades
							this.rect(r, 1, 1, 2, 3);
							this.rect(r, 5, 1, 2, 3);
						}
						this.rect(r, 1, 9, fw - 2, 2);
						this.clear(r, 3, 10, 2, 1);
					} else {
						for (int k = 0; k < 4; k++) {
							this.rect(r, 0, 1 + k * 2, fw, 1);
						}
						this.rect(r, 1, 9, 2, 2);
					}
				}
				default -> {
					// a long bone: the shaft down the middle, a knob at each end
					int mid = fw / 2 - 1;
					this.rect(r, mid, 1, 2, fh - 2);
					this.rect(r, 0, 0, fw, 1);
					this.rect(r, 0, fh - 1, fw, 1);
					if (what.equals("leg")) {
						// the knee
						this.rect(r, 0, fh / 2, fw, 1);
					} else {
						// the elbow
						this.rect(r, mid - 1 < 0 ? 0 : mid - 1, fh / 2 - 1, Math.min(fw, 4), 1);
					}
				}
			}
		}

		/** A break: a jagged line through the bone at {@code at} down the face, red, with the bone gone either side of it. */
		private void crack(int[] r, float at, long seed) {
			Random random = new Random(seed);
			int row = Mth.clamp(Math.round(r[3] * at), 1, r[3] - 2);
			for (int x = 0; x < r[2]; x++) {
				int y = row + (random.nextInt(3) - 1);
				if (this.isBone(r, x, y)) {
					this.set(this.bone, r, x, y, CRACK);
				}
				if (random.nextBoolean() && this.isBone(r, x, y + 1)) {
					this.set(this.bone, r, x, y + 1, CRACK);
				}
			}
		}

		/** A dent: three short cracks out from one spot. */
		private void star(int[] r, float ax, float ay) {
			int cx = Math.round((r[2] - 1) * ax), cy = Math.round((r[3] - 1) * ay);
			int[][] arms = {{-1, -1}, {1, 0}, {-1, 1}};
			this.set(this.bone, r, cx, cy, CRACK);
			for (int[] a : arms) {
				for (int k = 1; k <= 2; k++) {
					int x = cx + a[0] * k, y = cy + a[1] * k;
					if (this.isBone(r, x, y)) {
						this.set(this.bone, r, x, y, CRACK);
					}
				}
			}
		}

		private void rect(int[] r, int x0, int y0, int w, int h) {
			for (int y = y0; y < y0 + h; y++) {
				for (int x = x0; x < x0 + w; x++) {
					if (x >= 0 && y >= 0 && x < r[2] && y < r[3]) {
						this.set(this.bone, r, x, y, BONE);
					}
				}
			}
		}

		private void clear(int[] r, int x0, int y0, int w, int h) {
			for (int y = y0; y < y0 + h; y++) {
				for (int x = x0; x < x0 + w; x++) {
					if (x >= 0 && y >= 0 && x < r[2] && y < r[3]) {
						this.set(this.bone, r, x, y, 0);
					}
				}
			}
		}

		private boolean isBone(int[] r, int x, int y) {
			if (x < 0 || y < 0 || x >= r[2] || y >= r[3]) {
				return false;
			}
			int px = (r[0] + x) * this.unit, py = (r[1] + y) * this.unit;
			return px < this.bone.getWidth() && py < this.bone.getHeight() && (this.bone.getPixel(px, py) >>> 24) != 0;
		}

		/** Sets face pixel ({@code x}, {@code y}) of {@code r}, a skin pixel's whole square of picture pixels (ARGB). */
		private void set(NativeImage image, int[] r, int x, int y, int argb) {
			if (x < 0 || y < 0 || x >= r[2] || y >= r[3]) {
				return;
			}
			int px = (r[0] + x) * this.unit, py = (r[1] + y) * this.unit;
			for (int j = 0; j < this.unit; j++) {
				for (int i = 0; i < this.unit; i++) {
					if (px + i >= 0 && py + j >= 0 && px + i < image.getWidth() && py + j < image.getHeight()) {
						image.setPixel(px + i, py + j, argb);
					}
				}
			}
		}
	}
}
