package com.jaymospowers.client.blood;

import com.jaymospowers.armory.Splats;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The mark a thrown soft thing leaves where it splats on a block ({@link Splats}: slime, honey, ink, soft food, clay,
 * mud), on any face: top, side or underneath. It's no blood (nothing smells it, rain doesn't carry it, the blood settings
 * don't hide it; at most {@link #MOST} lie at once); it only borrows blood's flat-on-the-block drawing ({@link BloodDecals}) and its splat pictures, tinted.
 * It fades over a minute or two ({@link #LIFE}, {@link #LIFE_SPREAD}), the last {@link #FADE} of it fading, and rain on
 * it washes it off sooner ({@link #RAIN_WASH}). Glow ink glows.
 */
public final class SplatMark extends Particle implements BloodDecals.Decal {
	/** How long it lies (ticks), give or take; the fade at its end; how soon rain washes it off once it's rained on. */
	static final int LIFE = 1200, LIFE_SPREAD = 1200, FADE = 200, RAIN_WASH = 300;
	/** Its strength, and how far off the face it's drawn (against flicker). */
	static final float ALPHA = 0.8F, LIFT = 0.012F;
	/** At most this many lie at once (half that in low-end mode), the oldest going first. */
	static final int MOST = 64;
	/** The marks lying now, oldest first, for {@link #MOST}. */
	private static final java.util.ArrayDeque<SplatMark> LYING = new java.util.ArrayDeque<>();
	/** Glow ink's colour: drawn at full light. */
	static final int GLOW = 0x40E0C8;

	private final Direction face;
	private final float size;
	private final int color;
	private final TextureAtlasSprite sprite;
	private final float turn;
	private int washFrom = -1;

	private SplatMark(ClientLevel level, double x, double y, double z, Direction face, float size, int color, TextureAtlasSprite sprite) {
		// its light comes from just off the face
		super(level, x + face.getStepX() * 0.1, y + face.getStepY() * 0.1, z + face.getStepZ() * 0.1);
		this.face = face;
		this.size = size;
		this.color = color;
		this.sprite = sprite;
		this.turn = this.random.nextFloat() * Mth.TWO_PI;
		this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD + 1);
		this.gravity = 0.0F;
		this.hasPhysics = false;
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
	}

	/** From the client's start-up: the marks the server sends. */
	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Splats.Mark.TYPE, (mark, context) -> add(mark));
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> LYING.clear());
	}

	private static void add(Splats.Mark mark) {
		Minecraft minecraft = Minecraft.getInstance();
		SpriteSet sprites = BloodClient.puddleSprites();
		if (minecraft.level == null || sprites == null) {
			return;
		}
		Direction face = Direction.from3DDataValue(mark.face());
		LYING.removeIf(m -> !m.isAlive());
		int most = com.jaymospowers.client.LowEndMode.on() ? MOST / 2 : MOST;
		while (LYING.size() >= most) {
			LYING.pollFirst().remove();
		}
		SplatMark made = new SplatMark(minecraft.level, mark.x(), mark.y(), mark.z(), face, mark.size(), mark.color(),
			sprites.get(minecraft.level.getRandom()));
		minecraft.particleEngine.add(made);
		LYING.addLast(made);
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}
		// the block it lies on gone: so is it
		if (this.age % BloodPuddle.RAIN_CHECK == 0) {
			BlockPos host = BlockPos.containing(this.x - this.face.getStepX() * 0.15, this.y - this.face.getStepY() * 0.15,
				this.z - this.face.getStepZ() * 0.15);
			if (this.level.hasChunkAt(host) && this.level.getBlockState(host).getCollisionShape(this.level, host).isEmpty()) {
				this.remove();
				return;
			}
			if (this.washFrom < 0 && this.lifetime - this.age > RAIN_WASH && this.face != Direction.DOWN
				&& (BloodPuddle.rainedOn(this.level, this.x, this.y + 0.5, this.z) || BloodPuddle.underWater(this.level, this.x, this.y, this.z))) {
				this.lifetime = this.age + RAIN_WASH;
				this.washFrom = this.age;
			}
		}
	}

	@Override
	public ParticleRenderType getGroup() {
		return BloodDecals.TYPE;
	}

	@Override
	public boolean visible(Frustum frustum) {
		return frustum.pointInFrustum(this.x, this.y, this.z);
	}

	@Override
	public void emit(BloodDecals.State decals, Camera camera, float partialTick) {
		float age = this.age + partialTick;
		int fadeFrom = this.washFrom >= 0 ? this.washFrom : this.lifetime - FADE;
		float alpha = ALPHA;
		if (age > fadeFrom) {
			alpha *= 1.0F - Mth.clamp((age - fadeFrom) / Math.max(1, this.lifetime - fadeFrom), 0.0F, 1.0F);
		}
		if (alpha <= 0.01F) {
			return;
		}
		int light = this.color == GLOW ? 0xF000F0 : this.getLightCoords(partialTick);
		int argb = ARGB.color(Math.round(alpha * 255.0F), this.color);
		// it splashes out to full size in its first ticks
		double h = this.size * 0.5 * Mth.clamp(age / 2.0F, 0.6F, 1.0F);
		// two directions across the face, turned by its own turn
		Vec3 a, b;
		if (this.face.getAxis() == Direction.Axis.Y) {
			a = new Vec3(1.0, 0.0, 0.0);
			b = new Vec3(0.0, 0.0, this.face == Direction.UP ? -1.0 : 1.0);
		} else {
			Direction side = this.face.getCounterClockWise();
			a = new Vec3(side.getStepX(), 0.0, side.getStepZ());
			b = new Vec3(0.0, 1.0, 0.0);
		}
		float cos = Mth.cos(this.turn), sin = Mth.sin(this.turn);
		Vec3 u = a.scale(cos).add(b.scale(sin)), v = b.scale(cos).subtract(a.scale(sin));
		Vec3 centre = new Vec3(this.x - this.face.getStepX() * (0.1 - LIFT), this.y - this.face.getStepY() * (0.1 - LIFT),
			this.z - this.face.getStepZ() * (0.1 - LIFT));
		Vec3 cam = camera.position();
		float u0 = this.sprite.getU0(), u1 = this.sprite.getU1(), v0 = this.sprite.getV0(), v1 = this.sprite.getV1();
		// corners: wound so the face shows from outside
		Vec3 c0 = centre.add(u.scale(-h)).add(v.scale(h)), c1 = centre.add(u.scale(-h)).add(v.scale(-h));
		Vec3 c2 = centre.add(u.scale(h)).add(v.scale(-h)), c3 = centre.add(u.scale(h)).add(v.scale(h));
		this.vertex(decals, c0, cam, u0, v0, argb, light);
		this.vertex(decals, c1, cam, u0, v1, argb, light);
		this.vertex(decals, c2, cam, u1, v1, argb, light);
		this.vertex(decals, c3, cam, u1, v0, argb, light);
	}

	private void vertex(BloodDecals.State decals, Vec3 at, Vec3 cam, float u, float v, int argb, int light) {
		decals.add(BloodDecals.DECAL_LAYER, (float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z), u, v, argb, light);
	}
}
