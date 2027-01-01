package com.jaymoskingdoms.client.wings;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.jaymoskingdoms.client.dragons.GrownWings;
import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.jaymoskingdoms.client.dragons.GrownWings.Mesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;

/**
 * One kind of smaller creature's wings, ready to hang on any number of them. Shut, they only rise and fall with a breath, so
 * those few poses are worked out once and shared by every one of them in sight. So are the steps of a beat too quick to follow
 * ({@link #quick}); any other pair is worked out as it moves.
 */
public final class HeldWings {
	/** A pair of wings that can be held any way. */
	public interface Shape {
		/** One wing in the bone it hangs on; {@code side} 1 or -1, {@code up} whether that bone's y points up; plainer unless {@code fine}. */
		Mesh held(Hold hold, int side, boolean up, boolean fine);
	}

	/** {@code step}: how far its back has risen, shut, or its place in a quick beat; {@code power} under 0 when they're shut. */
	private record Key(Shape shape, int side, boolean up, boolean fine, int step, float power) {
	}

	/** Within this many blocks they're drawn in full, unless {@link #from} says otherwise. */
	private static final double NEAR = 14.0;
	/** The same for a big animal's. */
	public static final double NEAR_BIG = 24.0;
	/** How many steps a breath rises (and falls) in, and the room the shared ones may take altogether (bytes). */
	private static final int BREATHS = 4, ROOM = 12 << 20;
	private static final Cache<Key, Mesh> SHARED = CacheBuilder.newBuilder().maximumWeight(ROOM).weigher((Key k, Mesh m) -> m.size())
		.expireAfterAccess(30, TimeUnit.SECONDS).build();

	private final Shape shape;
	private int steps;
	private double near = NEAR;

	public HeldWings(Shape shape) {
		this.shape = shape;
	}

	/** The skin wings of {@code assets/jaymoskingdoms/wings/<name>.json}. */
	public static HeldWings skin(String name) {
		return new HeldWings(GrownWings.load(name)::held);
	}

	/** They're drawn in full within {@code blocks}. */
	public HeldWings from(double blocks) {
		this.near = blocks;
		return this;
	}

	/** Its beat is so quick that {@code steps} of it do for every one of them: many fly at once. */
	public HeldWings quick(int steps) {
		this.steps = steps;
		return this;
	}

	private Mesh mesh(Hold hold, int side, boolean up, boolean fine) {
		boolean shut = hold.open() <= 0.0;
		if (!shut && (this.steps == 0 || hold.open() < 1.0 || hold.arm() != null || hold.pitch() != 0.0)) {
			return this.shape.held(hold, side, up, fine);
		}
		int step = shut ? (int) Math.round(hold.breath() * BREATHS) : Math.floorMod((int) Math.floor(hold.phase() / Mth.TWO_PI * this.steps), this.steps);
		Key key = new Key(this.shape, side, up, fine, step, shut ? -1.0F : (float) hold.power());
		Mesh kept = SHARED.getIfPresent(key);
		if (kept == null) {
			kept = this.shape.held(shut ? WingMoves.shut(step / (double) BREATHS)
				: new Hold(1.0, hold.power(), step * (double) Mth.TWO_PI / this.steps, 0.0, 0.0, null, hold.lift()), side, up, fine);
			SHARED.put(key, kept);
		}
		return kept;
	}

	/** A pair of them, held one way, to draw in as many skins as wanted. */
	public Pair pair(Hold hold, boolean up, double distanceSquared) {
		boolean fine = distanceSquared < this.near * this.near;
		return new Pair(mesh(hold, 1, up, fine), mesh(hold, -1, up, fine));
	}

	public record Pair(Mesh left, Mesh right) {
		public Pair {
			Objects.requireNonNull(left);
			Objects.requireNonNull(right);
		}

		/** Drawn in the space of the bone they hang on, which {@code pose} is at. */
		public void draw(PoseStack pose, OrderedSubmitNodeCollector collector, RenderType skin, int light, int overlay, int colour) {
			collector.submitCustomGeometry(pose, skin, (at, buffer) -> draw(at, buffer, light, overlay, colour));
		}

		/** The same, each wing {@code out} pixels further out to its side (over barding, say). */
		public void draw(PoseStack pose, OrderedSubmitNodeCollector collector, RenderType skin, int light, int overlay, int colour, float out) {
			if (out == 0.0F) {
				draw(pose, collector, skin, light, overlay, colour);
				return;
			}
			for (int side = 1; side >= -1; side -= 2) {
				Mesh wing = side > 0 ? this.left : this.right;
				pose.pushPose();
				pose.translate(side * out / 16.0F, 0.0F, 0.0F);
				collector.submitCustomGeometry(pose, skin, (at, buffer) -> wing.draw(at, buffer, light, overlay, colour));
				pose.popPose();
			}
		}

		/** What glows on them, in a skin that's drawn from the front only. */
		public void glow(PoseStack pose, OrderedSubmitNodeCollector collector, RenderType skin, int light, int colour) {
			collector.submitCustomGeometry(pose, skin, (at, buffer) -> glow(at, buffer, light, colour));
		}

		public void glow(PoseStack.Pose at, VertexConsumer buffer, int light, int colour) {
			this.left.glow(at, buffer, light, colour);
			this.right.glow(at, buffer, light, colour);
		}

		public void draw(PoseStack.Pose at, VertexConsumer buffer, int light, int overlay, int colour) {
			this.left.draw(at, buffer, light, overlay, colour);
			this.right.draw(at, buffer, light, overlay, colour);
		}
	}

	/** How far its back has risen with its breath (-1 to 1). */
	public static double breath(float age, int id) {
		return Math.sin((age + id * 7) / 60.0 * Mth.TWO_PI);
	}
}
