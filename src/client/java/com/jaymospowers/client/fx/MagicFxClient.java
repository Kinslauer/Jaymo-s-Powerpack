package com.jaymospowers.client.fx;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.fx.effekseer.SpectacleClient;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * {@link MagicFx} on this side: the one drawing of each type of effect.
 * <ul>
 * <li>Beam, blast, ring and orb are all the beacon beam's texture, scrolling: a tube, a swelling shell, a running band
 * and a ball. The sigil is our own circle of marks, turning on the ground.</li>
 * <li>The wave is a wall of streaked water with a pale crest that curls over and breaks; the stroke is one brush mark
 * turned to face whoever looks at it; the pool is a flat sheet with ripples running out over it. Each has its own
 * texture ({@code textures/fx/wave.png}, {@code stroke.png}, {@code pool.png} and {@code ripple.png}).</li>
 * <li>{@link Mote}, {@link Miasma}, {@link Spark} and {@link Rune} are the particles: a glint of light, a puff of murk,
 * a crackle and a written mark.</li>
 * </ul>
 * {@link #beam}, {@link #blast}, {@link #ring}, {@link #orb} and {@link #sigil} make the same shapes with no packet, for
 * what plays on the client alone (a film, a look drawn from synced state).
 */
public final class MagicFxClient {
	/** A beam: its core's share of the width, its glow's alpha, how fast the texture runs, and its sides. */
	static final float BEAM_CORE = 0.45F, BEAM_SCROLL = 0.6F;
	static final int BEAM_GLOW_ALPHA = 0x70, BEAM_SIDES = 8;
	/** The share of a beam's life it swells in over, and the size of the glow at each end (times its radius). */
	static final float BEAM_SWELL = 0.15F, BEAM_END = 2.4F;
	/** A blast: its shell's and inner glow's alpha at the start, and the heart's share of the radius and of the life. */
	static final int BLAST_SHELL_ALPHA = 0xA8, BLAST_INNER_ALPHA = 0x60;
	static final float BLAST_HEART = 0.4F, BLAST_HEART_LIFE = 0.45F;
	/** Motes a blast throws per block of radius, and how fast they leave (blocks/tick per block of radius). */
	static final float BLAST_MOTES_PER_BLOCK = 5.0F, BLAST_MOTE_SPEED = 0.07F;
	/** A ring: the band's share of the radius, its wall's height (share of the radius, and at least), and its segments. */
	static final float RING_BAND = 0.3F, RING_WALL = 0.1F, RING_WALL_MIN = 0.25F;
	static final int RING_SEGMENTS = 40, RING_ALPHA = 0xC0;
	/** An orb: how much it breathes, its heart's share, and how fast its light streams. */
	static final float ORB_PULSE = 0.05F, ORB_HEART = 0.55F, ORB_FLOW = 0.03F;
	/** A sigil: how far off the ground it lies, its turn per tick (radians), the ticks it fades in and out over. */
	static final float SIGIL_LIFT = 0.03F, SIGIL_SPIN = 0.02F, SIGIL_FADE = 6.0F;
	static final int SIGIL_ALPHA = 0xD0;
	static final Identifier SIGIL_TEXTURE = JaymosPowers.id("textures/fx/sigil.png");
	/**
	 * A wave: its height as a share of its width (and the least and most, blocks), the shares of its life it rises and
	 * breaks over, the faces across it, how fast the water runs up it, and the alpha of the marked ground behind it.
	 */
	static final float WAVE_HEIGHT = 0.5F, WAVE_HEIGHT_MIN = 1.0F, WAVE_HEIGHT_MAX = 4.0F, WAVE_RISE = 0.15F, WAVE_BREAK = 0.22F, WAVE_FLOW = 0.035F;
	static final int WAVE_FACES = 14, WAVE_TRAIL_ALPHA = 0x78, WAVE_FOAM = 3;
	/** The wave's outline from its back foot over the crest and the curling lip to its front foot: forward, up (in heights), alpha, foam 0-1. */
	static final float[][] WAVE_OUTLINE = {
		{-1.6F, 0.0F, 0x00, 0.0F}, {-0.7F, 0.5F, 0xB0, 0.0F}, {-0.1F, 0.95F, 0xE0, 0.5F}, {0.3F, 1.0F, 0xF0, 1.0F}, {0.55F, 0.8F, 0xE0, 1.0F},
		{0.3F, 0.4F, 0xE8, 0.0F}, {0.2F, 0.0F, 0xA0, 0.0F}};
	/** A stroke: the share of its life it is painted in over and holds before it fades, its pieces, its body's and wet edge's alpha. */
	static final float STROKE_PAINT = 0.25F, STROKE_HOLD = 0.4F, STROKE_EDGE = 0.3F;
	static final int STROKE_PIECES = 14, STROKE_ALPHA = 0xF0, STROKE_EDGE_ALPHA = 0x90;
	/** A pool: its alpha, the ticks it closes over, how fast it turns, and its ripples (how many, how fast, their alpha). */
	static final int POOL_ALPHA = 0xE0, POOL_CLOSE = 10, POOL_RIPPLES = 2, POOL_RIPPLE_ALPHA = 0x58;
	static final float POOL_TURN = 0.004F, POOL_RIPPLE_SPEED = 0.012F;
	static final Identifier WAVE_TEXTURE = JaymosPowers.id("textures/fx/wave.png");
	static final Identifier STROKE_TEXTURE = JaymosPowers.id("textures/fx/stroke.png");
	static final Identifier POOL_TEXTURE = JaymosPowers.id("textures/fx/pool.png");
	static final Identifier RIPPLE_TEXTURE = JaymosPowers.id("textures/fx/ripple.png");
	/**
	 * A bolt: a new path every {@code BOLT_REFORK} ticks; a step of the channel is about {@code BOLT_STEP} blocks and
	 * wanders {@code BOLT_JAG} of a step sideways; the core's share of its width; forks off the channel (fewest, most), how
	 * far one runs (share of the bolt), and how thin; the flash (share of its life) when it first strikes, and how wide.
	 */
	static final int BOLT_REFORK = 2, BOLT_FORKS_MIN = 2, BOLT_FORKS_MAX = 5;
	static final float BOLT_STEP = 0.55F, BOLT_JAG = 0.75F, BOLT_CORE = 0.3F, BOLT_FORK_REACH = 0.32F, BOLT_FORK_WIDTH = 0.5F;
	static final float BOLT_FLASH = 0.18F, BOLT_FLASH_WIDTH = 2.2F;
	static final int BOLT_GLOW_ALPHA = 0x90;
	/** A scorch: lifted this far off its face; the glow's share of its life and of its size; how much of its life it takes to fade. */
	static final float SCORCH_LIFT = 0.012F, SCORCH_GLOW_LIFE = 0.35F, SCORCH_GLOW_SIZE = 0.75F, SCORCH_FADE = 0.3F;
	static final int SCORCH_ALPHA = 0xE6;
	static final Identifier SCORCH_TEXTURE = JaymosPowers.id("textures/fx/scorch.png");
	/** 3D model shapes ported from Avatar Addon (GPL-3.0): small shard, boulder chunk, and 5-tier tornado funnel. */
	static final Identifier SHARD_TEXTURE = JaymosPowers.id("textures/fx/shard.png");
	static final Identifier BOULDER_TEXTURE = JaymosPowers.id("textures/fx/boulder.png");
	static final Identifier TORNADO_TEXTURE = JaymosPowers.id("textures/fx/tornado.png");
	/** Spheres are this many faces round and down (a blast's shell is thin and brief, so fewer). */
	static final int LON = 16, LAT = 10;
	/** The most shapes alive at once: past it the oldest go. */
	static final int MAX_SHAPES = 512;

	private static final class Live {
		final MagicFx.Shape shape;
		int age;

		Live(MagicFx.Shape shape) {
			this.shape = shape;
		}
	}

	private static final List<Live> SHAPES = new ArrayList<>();
	/** Jaymo's Kingdoms' {@code LoreFilmClient.locked}, looked up once (null: Kingdoms isn't here). */
	private static @Nullable MethodHandle film;
	private static boolean filmLooked;

	private MagicFxClient() {
	}

	public static void init() {
		ParticleProviderRegistry.getInstance().register(MagicFx.MOTE, sprites -> (options, level, x, y, z, xd, yd, zd, random) ->
			new Mote(level, x, y, z, xd, yd, zd, options.color(), options.size(), sprites));
		ParticleProviderRegistry.getInstance().register(MagicFx.MIASMA, sprites -> (options, level, x, y, z, xd, yd, zd, random) ->
			new Miasma(level, x, y, z, xd, yd, zd, options.color(), options.size(), sprites));
		ParticleProviderRegistry.getInstance().register(MagicFx.SPARK, sprites -> (options, level, x, y, z, xd, yd, zd, random) ->
			new Spark(level, x, y, z, xd, yd, zd, options.color(), options.size(), sprites));
		ParticleProviderRegistry.getInstance().register(MagicFx.RUNE, sprites -> (options, level, x, y, z, xd, yd, zd, random) ->
			new Rune(level, x, y, z, xd, yd, zd, options.color(), options.size(), sprites));
		ClientPlayNetworking.registerGlobalReceiver(MagicFx.Shape.TYPE, (shape, context) -> {
			if (!filmHasScreen()) {
				add(shape);
			}
		});
		SpectacleClient.init(MagicFxClient::add);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level == null) {
				SHAPES.clear();
				return;
			}
			if (minecraft.isPaused()) {
				return;
			}
			for (Iterator<Live> it = SHAPES.iterator(); it.hasNext(); ) {
				Live live = it.next();
				if (++live.age > live.shape.ticks()) {
					it.remove();
				} else if (live.shape.kind() == MagicFx.WAVE) {
					foam(minecraft.level, live);
				}
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(MagicFxClient::render);
		SpiritPlayerPass.init();
		CrystalPieces.register();
	}

	/** A beam from {@code from} to {@code to}, made here (no packet): see {@link MagicFx#beam}. */
	public static void beam(Vec3 from, Vec3 to, float radius, int color, int ticks) {
		Vec3 d = to.subtract(from);
		add(new MagicFx.Shape(MagicFx.BEAM, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/** A blast at {@code at}, made here: see {@link MagicFx#blast}. */
	public static void blast(Vec3 at, float radius, int color) {
		add(new MagicFx.Shape(MagicFx.BLAST, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, MagicFx.BLAST_TICKS));
	}

	/** A shockwave on the ground at {@code at}, made here: see {@link MagicFx#ring}. */
	public static void ring(Vec3 at, float radius, int color) {
		add(new MagicFx.Shape(MagicFx.RING, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, MagicFx.RING_TICKS));
	}

	/** An orb at {@code at} for {@code ticks}, made here: see {@link MagicFx#orb}. */
	public static void orb(Vec3 at, float radius, int color, int ticks) {
		add(new MagicFx.Shape(MagicFx.ORB, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/**
	 * Whether a film of Jaymo's Kingdoms has this screen (never without Kingdoms). While one plays, the people and
	 * creatures of the place are not drawn, so neither is an effect the world sends: the ring where a hidden lookout
	 * rings the alarm bell would hang in the shot over nobody. What a film draws itself is made on this game
	 * ({@link #shape}) and goes on.
	 */
	public static boolean filmHasScreen() {
		if (!filmLooked) {
			filmLooked = true;
			try {
				film = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms.client.films.LoreFilmClient"), "locked",
					MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError absent) {
				film = null;
			}
		}
		try {
			return film != null && (boolean)film.invokeExact();
		} catch (Throwable broken) {
			film = null;
			return false;
		}
	}

	/** A sigil on the ground at {@code at} for {@code ticks}, made here: see {@link MagicFx#sigil}. */
	public static void sigil(Vec3 at, float radius, int color, int ticks) {
		add(new MagicFx.Shape(MagicFx.SIGIL, at.x, at.y, at.z, 0.0F, 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/** Any shape by its number, made here: see {@link MagicFx#shape}. */
	public static void shape(int kind, Vec3 at, Vec3 d, float size, int color, int ticks) {
		add(new MagicFx.Shape(kind, at.x, at.y, at.z, (float)d.x, (float)d.y, (float)d.z, size, color & 0xFFFFFF, Math.max(1, ticks)));
	}

	/** A pool on the ground at {@code at} for {@code ticks}, made here: see {@link MagicFx#pool}. */
	public static void pool(Vec3 at, float radius, int color, int ticks) {
		add(new MagicFx.Shape(MagicFx.POOL, at.x, at.y, at.z, MagicFx.POOL_OPEN_TICKS, 0.0F, 0.0F, radius, color & 0xFFFFFF, Math.max(2, ticks)));
	}

	/** A straight brush stroke from {@code from} to {@code to}, made here: see {@link MagicFx#stroke}. */
	public static void stroke(Vec3 from, Vec3 to, float width, int color, int ticks) {
		Vec3 d = to.subtract(from);
		add(new MagicFx.Shape(MagicFx.STROKE, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z, width, color & 0xFFFFFF, Math.max(2, ticks)));
	}

	/** A bolt from {@code from} to {@code to}, made here: see {@link MagicFx#bolt}. */
	public static void bolt(Vec3 from, Vec3 to, float width, int color, int ticks) {
		Vec3 d = to.subtract(from);
		add(new MagicFx.Shape(MagicFx.BOLT, from.x, from.y, from.z, (float)d.x, (float)d.y, (float)d.z, width, color & 0xFFFFFF, Math.max(2, ticks),
			RandomSource.create().nextInt(1 << 20), 0.0F, 0.0F));
	}

	/** A scorch at {@code at} on the face {@code normal} points out of, made here: see {@link MagicFx#scorch}. */
	public static void scorch(Vec3 at, Vec3 normal, float radius, int color, int cool, int ticks) {
		Vec3 n = normal.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 1.0, 0.0) : normal.normalize();
		add(new MagicFx.Shape(MagicFx.SCORCH, at.x, at.y, at.z, (float)n.x, (float)n.y, (float)n.z, radius, color & 0xFFFFFF, Math.max(2, ticks),
			cool & 0xFFFFFF, RandomSource.create().nextFloat() * Mth.TWO_PI, 0.0F));
	}

	/** How high a wave {@code width} across stands at its full height. */
	static float waveHeight(float width) {
		return Mth.clamp(width * WAVE_HEIGHT, WAVE_HEIGHT_MIN, WAVE_HEIGHT_MAX);
	}

	/** The spray a wave throws off its crest each tick, and the murk in its trough. */
	private static void foam(ClientLevel level, Live live) {
		MagicFx.Shape s = live.shape;
		float life = live.age / (float)s.ticks();
		Vec3 roll = new Vec3(s.dx(), 0.0, s.dz());
		if (roll.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 dir = roll.normalize();
		Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
		Vec3 crest = new Vec3(s.x(), s.y(), s.z()).add(roll.scale(life));
		float height = waveHeight(s.size()) * Math.min(1.0F, life / WAVE_RISE);
		RandomSource random = level.getRandom();
		int pale = mix(s.color(), 0xFFFFFF, 0.8F);
		for (int i = 0; i < WAVE_FOAM; i++) {
			double t = random.nextDouble() * 2.0 - 1.0;
			double k = Math.sqrt(Math.max(0.0, 1.0 - t * t * t * t));
			Vec3 p = crest.add(side.scale(t * s.size() * 0.5)).add(dir.scale(0.4 * height * k)).add(0.0, height * k * 0.95, 0.0);
			level.addParticle(MagicFx.mote(pale, 1.1F), p.x, p.y, p.z, dir.x * 0.12, 0.03 + random.nextDouble() * 0.05, dir.z * 0.12);
		}
		double t = random.nextDouble() * 2.0 - 1.0;
		Vec3 p = crest.add(side.scale(t * s.size() * 0.5)).add(dir.scale(0.4 * height));
		level.addParticle(MagicFx.miasma(s.color(), 2.0F), p.x, p.y + 0.2, p.z, 0.0, 0.01, 0.0);
	}

	private static void add(MagicFx.Shape shape) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		if (SHAPES.size() >= MAX_SHAPES) {
			SHAPES.remove(0);
		}
		SHAPES.add(new Live(shape));
		if (shape.kind() == MagicFx.BLAST) {
			// motes thrown out of it, so the burst leaves something in the air as the shell thins
			RandomSource random = minecraft.level.getRandom();
			int motes = Mth.clamp(Math.round(shape.size() * BLAST_MOTES_PER_BLOCK), 4, MagicFx.BLAST_MOTES);
			for (int i = 0; i < motes; i++) {
				Vec3 way = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
				if (way.lengthSqr() < 1.0E-6) {
					continue;
				}
				way = way.normalize().scale(shape.size() * BLAST_MOTE_SPEED * (0.5 + random.nextDouble()));
				minecraft.level.addParticle(MagicFx.wisp(shape.color(), 1.0F + shape.size() * 0.15F), shape.x(), shape.y(), shape.z(), way.x, way.y, way.z);
			}
		}
	}

	private static void render(LevelRenderContext context) {
		if (SHAPES.isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float time = minecraft.level == null ? 0.0F : (minecraft.level.getGameTime() % 4000L) + partial;
		SubmitNodeCollector collector = context.submitNodeCollector();
		PoseStack poseStack = context.poseStack();
		for (Live live : SHAPES) {
			MagicFx.Shape s = live.shape;
			float life = Mth.clamp((live.age + partial) / s.ticks(), 0.0F, 1.0F);
			Vec3 at = new Vec3(s.x(), s.y(), s.z()).subtract(camera);
			switch (s.kind()) {
				case MagicFx.BEAM -> drawBeam(collector, poseStack, at, at.add(s.dx(), s.dy(), s.dz()), s.size(), s.color(), time, life);
				case MagicFx.BLAST -> drawBlast(collector, poseStack, at, s.size(), s.color(), time, life);
				case MagicFx.RING -> drawRing(collector, poseStack, at, new Vec3(s.dx(), s.dy(), s.dz()), s.size(), s.color(), time, life);
				case MagicFx.ORB -> drawOrb(collector, poseStack, at, s.size(), s.color(), time, fade(live.age + partial, s.ticks(), 3.0F));
				case MagicFx.SIGIL -> drawSigil(collector, poseStack, at, new Vec3(s.dx(), s.dy(), s.dz()), s.size(), s.color(), time,
					fade(live.age + partial, s.ticks(), SIGIL_FADE));
				case MagicFx.WAVE -> drawWave(collector, poseStack, at, new Vec3(s.dx(), 0.0, s.dz()), s.size(), s.color(), time, life);
				case MagicFx.STROKE -> drawStroke(collector, poseStack, at, at.add(s.dx(), s.dy(), s.dz()), new Vec3(s.bx(), s.by(), s.bz()), s.size(),
					s.color(), life);
				case MagicFx.BOLT -> drawBolt(collector, poseStack, at, at.add(s.dx(), s.dy(), s.dz()), s.size(), s.color(), (int)s.bx(),
					live.age / BOLT_REFORK, life);
				case MagicFx.SCORCH -> drawScorch(collector, poseStack, at, new Vec3(s.dx(), s.dy(), s.dz()), s.size(), s.color(), (int)s.bx(), s.by(),
					life);
				case MagicFx.POOL -> {
					float age = live.age + partial;
					float open = Mth.clamp(age / Math.max(1.0F, s.dx()), 0.0F, 1.0F);
					float close = Mth.clamp((s.ticks() - age) / Math.min(POOL_CLOSE, s.ticks() * 0.4F), 0.0F, 1.0F);
					drawPool(collector, poseStack, at, s.size() * (0.25F + 0.75F * (1.0F - (1.0F - open) * (1.0F - open))), s.color(), time,
						Math.min(open * 2.0F, close));
				}
				case MagicFx.SHARD -> drawShard(collector, poseStack, at, new Vec3(s.dx(), s.dy(), s.dz()), s.size(), s.color(),
					s.bx(), s.by(), s.bz(), life, live.age + partial);
				case MagicFx.BOULDER -> drawBoulder(collector, poseStack, at, new Vec3(s.dx(), s.dy(), s.dz()), s.size(), s.color(),
					s.bx(), s.by(), s.bz(), life, live.age + partial);
				case MagicFx.TORNADO -> drawTornado(collector, poseStack, at, s.size(), s.dy(), s.color(), time,
					fade(live.age + partial, s.ticks(), 6.0F));
				default -> {
				}
			}
		}
	}

	/**
	 * One wave, camera-relative, risen at {@code from} and rolling {@code roll} over its life: a wall of water
	 * {@code width} across, tallest in the middle and lagging at its ends, pale at the crest, whose lip reaches forward
	 * and drops as it breaks. The ground it has crossed stays marked behind it.
	 */
	public static void drawWave(SubmitNodeCollector collector, PoseStack poseStack, Vec3 from, Vec3 roll, float width, int color, float time, float life) {
		if (roll.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 dir = roll.normalize();
		Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
		Vec3 center = from.add(roll.scale(life));
		float breaking = life > 1.0F - WAVE_BREAK ? (life - (1.0F - WAVE_BREAK)) / WAVE_BREAK : 0.0F;
		float rise = Math.min(1.0F, life / WAVE_RISE);
		float height = waveHeight(width) * rise * (1.0F - 0.75F * breaking);
		float solid = 1.0F - breaking * breaking;
		if (height <= 0.02F || solid <= 0.01F) {
			return;
		}
		int body = color & 0xFFFFFF;
		int foam = mix(color, 0xFFFFFF, 0.8F);
		int n = WAVE_OUTLINE.length;
		float[] fwd = new float[n];
		float[] up = new float[n];
		int[] tint = new int[n];
		for (int i = 0; i < n; i++) {
			float[] o = WAVE_OUTLINE[i];
			// the lip (the foam) reaches further forward as it breaks
			fwd[i] = o[0] + o[3] * breaking * 1.1F;
			up[i] = o[1];
			tint[i] = (int)(o[2] * solid) << 24 | mix(body, foam, o[3]);
		}
		float flow = time * WAVE_FLOW;
		float half = width * 0.5F;
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(WAVE_TEXTURE, true), (pose, buffer) -> {
			for (int j = 0; j < WAVE_FACES; j++) {
				float t0 = j * 2.0F / WAVE_FACES - 1.0F;
				float t1 = (j + 1) * 2.0F / WAVE_FACES - 1.0F;
				float k0 = Mth.sqrt(Math.max(0.0F, 1.0F - t0 * t0 * t0 * t0));
				float k1 = Mth.sqrt(Math.max(0.0F, 1.0F - t1 * t1 * t1 * t1));
				Vec3 c0 = center.add(side.scale(t0 * half)).add(dir.scale(-0.35 * height * t0 * t0));
				Vec3 c1 = center.add(side.scale(t1 * half)).add(dir.scale(-0.35 * height * t1 * t1));
				float u0 = t0 * half * 0.25F;
				float u1 = t1 * half * 0.25F;
				for (int i = 0; i + 1 < n; i++) {
					Vec3 a0 = c0.add(dir.scale(fwd[i] * height * k0)).add(0.0, up[i] * height * k0 + 0.02, 0.0);
					Vec3 b0 = c0.add(dir.scale(fwd[i + 1] * height * k0)).add(0.0, up[i + 1] * height * k0 + 0.02, 0.0);
					Vec3 a1 = c1.add(dir.scale(fwd[i] * height * k1)).add(0.0, up[i] * height * k1 + 0.02, 0.0);
					Vec3 b1 = c1.add(dir.scale(fwd[i + 1] * height * k1)).add(0.0, up[i + 1] * height * k1 + 0.02, 0.0);
					float v0 = i * 0.5F - flow;
					float v1 = (i + 1) * 0.5F - flow;
					quad(buffer, pose, a0, tint[i], u0, v0, b0, tint[i + 1], u0, v1, b1, tint[i + 1], u1, v1, a1, tint[i], u1, v0);
				}
			}
			// the marked ground behind it: clear where it rose, heaviest at its heel
			Vec3 heel = center.add(dir.scale(-1.5 * height));
			if (heel.subtract(from).dot(dir) > 0.1) {
				int near = (int)(WAVE_TRAIL_ALPHA * solid) << 24 | body;
				Vec3 w = side.scale(half * 0.85);
				Vec3 lift = new Vec3(0.0, 0.03, 0.0);
				float len = (float)heel.distanceTo(from) * 0.25F;
				quad(buffer, pose, from.subtract(w).add(lift), body, -1.0F, 0.0F, heel.subtract(w).add(lift), near, -1.0F, len, heel.add(w).add(lift), near,
					1.0F, len, from.add(w).add(lift), body, 1.0F, 0.0F);
			}
		});
	}

	/**
	 * One brush stroke from {@code a} to {@code b}, camera-relative, its middle bent {@code bend} off the straight line:
	 * a ribbon turned to face the eye, painted in from {@code a} over the first of its life, held, then fading. A thin
	 * wet edge rides along one side of it.
	 */
	public static void drawStroke(SubmitNodeCollector collector, PoseStack poseStack, Vec3 a, Vec3 b, Vec3 bend, float width, int color, float life) {
		float paint = Math.min(1.0F, life / STROKE_PAINT);
		float fade = life < STROKE_HOLD ? 1.0F : 1.0F - (life - STROKE_HOLD) / (1.0F - STROKE_HOLD);
		if (fade <= 0.01F || width <= 0.004F || a.distanceToSqr(b) < 1.0E-6) {
			return;
		}
		boolean dark = MagicFx.dark(color);
		int body = (int)(STROKE_ALPHA * fade) << 24 | (dark ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.35F));
		int edge = (int)(STROKE_EDGE_ALPHA * fade) << 24 | mix(color, 0xFFFFFF, dark ? 0.75F : 0.9F);
		// a curve through a, the bent middle and b
		Vec3 control = a.add(b).scale(0.5).add(bend.scale(2.0));
		Vec3[] points = new Vec3[STROKE_PIECES + 1];
		Vec3[] sides = new Vec3[STROKE_PIECES + 1];
		Vec3 last = new Vec3(0.0, 1.0, 0.0);
		for (int i = 0; i <= STROKE_PIECES; i++) {
			double t = i / (double)STROKE_PIECES * paint;
			double s = 1.0 - t;
			points[i] = a.scale(s * s).add(control.scale(2.0 * s * t)).add(b.scale(t * t));
			Vec3 tangent = control.subtract(a).scale(2.0 * s).add(b.subtract(control).scale(2.0 * t));
			Vec3 across = tangent.cross(points[i]);
			if (across.lengthSqr() > 1.0E-8) {
				last = across.normalize();
			}
			sides[i] = last.scale(width * 0.5);
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(STROKE_TEXTURE, true), (pose, buffer) -> {
			for (int i = 0; i < STROKE_PIECES; i++) {
				float u0 = i / (float)STROKE_PIECES * paint;
				float u1 = (i + 1) / (float)STROKE_PIECES * paint;
				quad(buffer, pose, points[i].subtract(sides[i]), body, u0, 0.0F, points[i].add(sides[i]), body, u0, 1.0F, points[i + 1].add(sides[i + 1]),
					body, u1, 1.0F, points[i + 1].subtract(sides[i + 1]), body, u1, 0.0F);
				// the wet edge: a thin pale run just inside one side, drawn a hair nearer the eye
				Vec3 n0 = points[i].scale(-0.004);
				Vec3 n1 = points[i + 1].scale(-0.004);
				Vec3 e0 = points[i].add(sides[i].scale(0.45)).add(n0);
				Vec3 e1 = points[i + 1].add(sides[i + 1].scale(0.45)).add(n1);
				Vec3 w0 = sides[i].scale(STROKE_EDGE);
				Vec3 w1 = sides[i + 1].scale(STROKE_EDGE);
				quad(buffer, pose, e0.subtract(w0), edge, u0, 0.55F, e0.add(w0), edge, u0, 0.85F, e1.add(w1), edge, u1, 0.85F, e1.subtract(w1), edge, u1,
					0.55F);
			}
		});
	}

	/**
	 * One pool lying flat at {@code at}, camera-relative: a sheet of the colour, turning slowly, with pale ripples
	 * running out over it. {@code fade} 0-1 how solid. Public so a pool that follows something can be drawn every frame.
	 */
	public static void drawPool(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, float radius, int color, float time, float fade) {
		float f = Mth.clamp(fade, 0.0F, 1.0F);
		if (radius <= 0.02F || f <= 0.01F) {
			return;
		}
		Vec3 c = at.add(0.0, SIGIL_LIFT, 0.0);
		int sheet = (int)(POOL_ALPHA * f) << 24 | (color & 0xFFFFFF);
		int pale = mix(color, 0xFFFFFF, MagicFx.dark(color) ? 0.55F : 0.8F);
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(POOL_TEXTURE, true), (pose, buffer) -> flat(buffer, pose, c, radius, time * POOL_TURN, sheet));
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(RIPPLE_TEXTURE, true), (pose, buffer) -> {
			for (int k = 0; k < POOL_RIPPLES; k++) {
				float phase = Mth.frac(time * POOL_RIPPLE_SPEED + k / (float)POOL_RIPPLES);
				int tint = (int)(POOL_RIPPLE_ALPHA * f * (1.0F - phase)) << 24 | pale;
				flat(buffer, pose, c.add(0.0, 0.006 * (k + 1), 0.0), radius * (0.2F + 0.8F * phase), k * 1.3F - time * POOL_TURN, tint);
			}
		});
	}

	/** 0-1: in over the first {@code ramp} ticks, out over the last. */
	private static float fade(float age, int ticks, float ramp) {
		float r = Math.min(ramp, ticks * 0.5F);
		if (r <= 0.0F) {
			return 1.0F;
		}
		return Mth.clamp(Math.min(age / r, (ticks - age) / r), 0.0F, 1.0F);
	}

	/**
	 * One beam, camera-relative, {@code life} 0-1 through its time: it swells in, then thins away. Public so a held
	 * beam can be drawn by its owner every frame ({@code life} {@link #BEAM_SWELL}: full width).
	 */
	public static void drawBeam(SubmitNodeCollector collector, PoseStack poseStack, Vec3 a, Vec3 b, float radius, int color, float time, float life) {
		float width = life < BEAM_SWELL ? life / BEAM_SWELL : 1.0F - (life - BEAM_SWELL) / (1.0F - BEAM_SWELL) * 0.85F;
		float r = radius * width;
		if (r <= 0.004F) {
			return;
		}
		boolean dark = MagicFx.dark(color);
		// light has a white-hot core; murk has a core of its own colour, deeper
		int core = 0xFF000000 | (dark ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.55F));
		int glow = BEAM_GLOW_ALPHA << 24 | (dark ? mix(color, 0x000000, 0.3F) : color);
		float v0 = -time * BEAM_SCROLL;
		float v1 = v0 + (float)a.distanceTo(b) * 0.5F;
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false),
			(pose, buffer) -> tube(buffer, pose, a, b, r * BEAM_CORE, core, v0, v1));
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true),
			(pose, buffer) -> tube(buffer, pose, a, b, r, glow, v0 * 0.7F, v1 * 0.7F));
		float fade = 1.0F - life;
		drawOrb(collector, poseStack, a, r * BEAM_END, color, time, fade);
		drawOrb(collector, poseStack, b, r * BEAM_END * 1.2F, color, time + 20.0F, fade);
	}

	/**
	 * One bolt, camera-relative: a jagged channel from {@code a} to {@code b} with forks running off it, a white-hot
	 * core in a glow {@code width} across. The path is grown from {@code seed} and {@code phase} (it jumps to a new one
	 * each phase); it flashes wide as it strikes, then thins, and near its end it flickers out.
	 */
	public static void drawBolt(SubmitNodeCollector collector, PoseStack poseStack, Vec3 a, Vec3 b, float width, int color, int seed, int phase,
		float life) {
		double length = a.distanceTo(b);
		if (length < 1.0E-3 || width <= 0.004F) {
			return;
		}
		RandomSource random = RandomSource.create(seed * 31L + phase * 7919L);
		// past half its life it flickers: some paths are dark
		if (life > 0.5F && random.nextInt(3) == 0) {
			return;
		}
		float flash = life < BOLT_FLASH ? 1.0F + (BOLT_FLASH_WIDTH - 1.0F) * (1.0F - life / BOLT_FLASH) : 1.0F;
		float w = width * (1.0F - life * 0.6F);
		boolean dark = MagicFx.dark(color);
		int core = 0xFF000000 | (dark ? mix(color, 0x000000, 0.3F) : mix(color, 0xFFFFFF, 0.8F));
		int glow = (int)(BOLT_GLOW_ALPHA * (1.0F - life * 0.7F)) << 24 | (color & 0xFFFFFF);
		List<Vec3> main = new ArrayList<>();
		boltPath(main, a, b, random, 1.0F);
		List<List<Vec3>> forks = new ArrayList<>();
		int count = BOLT_FORKS_MIN + random.nextInt(BOLT_FORKS_MAX - BOLT_FORKS_MIN + 1);
		for (int i = 0; i < count && main.size() > 3; i++) {
			int at = 1 + random.nextInt(Math.max(1, main.size() * 3 / 4));
			Vec3 start = main.get(Math.min(at, main.size() - 2));
			Vec3 on = b.subtract(start);
			if (on.lengthSqr() < 1.0E-4) {
				continue;
			}
			Vec3 kick = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
			Vec3 way = on.normalize().add(kick.scale(0.9)).normalize();
			List<Vec3> fork = new ArrayList<>();
			boltPath(fork, start, start.add(way.scale(length * BOLT_FORK_REACH * (0.4 + random.nextDouble() * 0.6))), random, 1.3F);
			forks.add(fork);
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false), (pose, buffer) -> {
			chain(buffer, pose, main, w * BOLT_CORE, core);
			for (List<Vec3> fork : forks) {
				chain(buffer, pose, fork, w * BOLT_CORE * BOLT_FORK_WIDTH, core);
			}
		});
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true), (pose, buffer) -> {
			chain(buffer, pose, main, w * flash, glow);
			for (List<Vec3> fork : forks) {
				chain(buffer, pose, fork, w * flash * BOLT_FORK_WIDTH, glow);
			}
		});
	}

	/** A jagged path from {@code a} to {@code b}: steps of about {@link #BOLT_STEP}, each wandering sideways, pinned at both ends. */
	private static void boltPath(List<Vec3> out, Vec3 a, Vec3 b, RandomSource random, float jag) {
		Vec3 d = b.subtract(a);
		double length = d.length();
		int steps = Math.max(2, Mth.ceil(length / BOLT_STEP));
		Vec3 dir = d.scale(1.0 / length);
		Vec3 u = (Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)) : dir.cross(new Vec3(1.0, 0.0, 0.0))).normalize();
		Vec3 v = dir.cross(u).normalize();
		double step = length / steps;
		double ou = 0.0, ov = 0.0;
		out.add(a);
		for (int i = 1; i < steps; i++) {
			double t = i / (double)steps;
			ou += random.nextGaussian() * step * BOLT_JAG * jag;
			ov += random.nextGaussian() * step * BOLT_JAG * jag;
			// pulled back toward the line so it reaches its end, the pull strongest near the ends
			double pin = Math.sin(Math.PI * t);
			out.add(a.add(d.scale(t)).add(u.scale(ou * pin)).add(v.scale(ov * pin)));
			ou *= 0.85;
			ov *= 0.85;
		}
		out.add(b);
	}

	/** Tubes along a path, each one link of it. */
	private static void chain(VertexConsumer buffer, PoseStack.Pose pose, List<Vec3> path, float radius, int color) {
		if (radius <= 0.002F) {
			return;
		}
		for (int i = 0; i + 1 < path.size(); i++) {
			tube(buffer, pose, path.get(i), path.get(i + 1), radius, color, 0.0F, 0.1F);
		}
	}

	/**
	 * One scorch, camera-relative: the ragged mark lying across the face {@code normal} points out of, {@code radius}
	 * to the middle of its sides, turned {@code angle}. It glows {@code color} at first and cools to {@code cool},
	 * then fades over the last of its life.
	 */
	public static void drawScorch(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, Vec3 normal, float radius, int color, int cool,
		float angle, float life) {
		if (radius <= 0.01F) {
			return;
		}
		Vec3 n = normal.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 1.0, 0.0) : normal.normalize();
		Vec3 u = (Math.abs(n.y) < 0.95 ? n.cross(new Vec3(0.0, 1.0, 0.0)) : new Vec3(1.0, 0.0, 0.0)).normalize();
		Vec3 w = u.cross(n).normalize();
		Vec3 c = at.add(n.scale(SCORCH_LIFT));
		float open = Math.min(1.0F, life * 12.0F);
		float fade = life > 1.0F - SCORCH_FADE ? (1.0F - life) / SCORCH_FADE : 1.0F;
		float heat = Mth.clamp(1.0F - life / SCORCH_GLOW_LIFE, 0.0F, 1.0F);
		// the mark, its colour going from the glow to the cool as the heat leaves it
		int mark = (int)(SCORCH_ALPHA * fade * open) << 24 | mix(cool, color, heat * heat);
		float r = radius * (0.6F + 0.4F * open);
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(SCORCH_TEXTURE, true), (pose, buffer) -> flat(buffer, pose, c, u, w, r, angle, mark));
		if (heat > 0.01F) {
			// and the heat itself, bright at the heart while it lasts
			int glow = (int)(0xFF * heat) << 24 | (MagicFx.dark(color) ? color : mix(color, 0xFFFFFF, 0.5F * heat));
			Vec3 hot = c.add(n.scale(0.004));
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(SCORCH_TEXTURE, true),
				(pose, buffer) -> flat(buffer, pose, hot, u, w, r * SCORCH_GLOW_SIZE * (0.7F + 0.3F * heat), -angle * 0.7F, glow));
		}
	}

	/** One blast: the shell runs out to {@code radius} fast and slows, thinning as it goes; the heart flares and is gone. */
	public static void drawBlast(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, float radius, int color, float time, float life) {
		float out = 1.0F - (1.0F - life) * (1.0F - life) * (1.0F - life);
		float r = radius * out;
		float thin = (1.0F - life) * (1.0F - life);
		boolean dark = MagicFx.dark(color);
		int shell = (int)(BLAST_SHELL_ALPHA * thin) << 24 | (dark ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.25F));
		int inner = (int)(BLAST_INNER_ALPHA * thin) << 24 | (color & 0xFFFFFF);
		float flow = time * ORB_FLOW;
		if (r > 0.02F && thin > 0.01F) {
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true),
				(pose, buffer) -> sphere(buffer, pose, at, r * 0.82F, inner, -flow, flow));
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true),
				(pose, buffer) -> sphere(buffer, pose, at, r, shell, flow, -flow * 0.7F));
		}
		if (life < BLAST_HEART_LIFE) {
			float h = radius * BLAST_HEART * (1.0F - life / BLAST_HEART_LIFE);
			int heart = 0xFF000000 | (dark ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.8F));
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false),
				(pose, buffer) -> sphere(buffer, pose, at, h, heart, flow * 1.7F, flow * 1.5F));
		}
	}

	/**
	 * One shockwave across the plane facing {@code normal} (zero: flat): a band of light running out, clear behind and
	 * bright at its front, with a low wall of light standing on the front so it shows from the side.
	 */
	public static void drawRing(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, Vec3 normal, float radius, int color, float time, float life) {
		float out = 1.0F - (1.0F - life) * (1.0F - life);
		float r1 = radius * out;
		float r0 = Math.max(0.0F, r1 - radius * RING_BAND);
		float thin = 1.0F - life;
		if (r1 <= 0.02F || thin <= 0.01F) {
			return;
		}
		Vec3 n = normal.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 1.0, 0.0) : normal.normalize();
		Vec3 u = (Math.abs(n.y) < 0.95 ? n.cross(new Vec3(0.0, 1.0, 0.0)) : n.cross(new Vec3(1.0, 0.0, 0.0))).normalize();
		Vec3 w = n.cross(u).normalize();
		int rgb = MagicFx.dark(color) ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.3F);
		int front = (int)(RING_ALPHA * thin) << 24 | rgb;
		int back = rgb;
		float wall = Math.max(RING_WALL_MIN, radius * RING_WALL) * (0.4F + 0.6F * thin);
		float v0 = -time * BEAM_SCROLL * 0.5F;
		Vec3 lift = n.scale(0.04);
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true), (pose, buffer) -> {
			for (int k = 0; k < RING_SEGMENTS; k++) {
				double t0 = k * Mth.TWO_PI / RING_SEGMENTS;
				double t1 = (k + 1) * Mth.TWO_PI / RING_SEGMENTS;
				Vec3 d0 = u.scale(Math.cos(t0)).add(w.scale(Math.sin(t0)));
				Vec3 d1 = u.scale(Math.cos(t1)).add(w.scale(Math.sin(t1)));
				float u0 = k / (float)RING_SEGMENTS * 4.0F;
				float u1 = (k + 1) / (float)RING_SEGMENTS * 4.0F;
				Vec3 i0 = at.add(d0.scale(r0)).add(lift);
				Vec3 i1 = at.add(d1.scale(r0)).add(lift);
				Vec3 o0 = at.add(d0.scale(r1)).add(lift);
				Vec3 o1 = at.add(d1.scale(r1)).add(lift);
				// the band on the ground, clear at its back edge
				quad(buffer, pose, i0, back, u0, v0, o0, front, u0, v0 + 1.0F, o1, front, u1, v0 + 1.0F, i1, back, u1, v0);
				// the wall on its front, clear at the top
				Vec3 h0 = o0.add(n.scale(wall));
				Vec3 h1 = o1.add(n.scale(wall));
				quad(buffer, pose, o0, front, u0, v0, h0, back, u0, v0 + 0.5F, h1, back, u1, v0 + 0.5F, o1, front, u1, v0);
			}
		});
	}

	/** One orb: a white-hot heart in a ball of the colour, see-through at the rim. {@code fade} 0-1 how solid. */
	public static void drawOrb(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, float radius, int color, float time, float fade) {
		float f = Mth.clamp(fade, 0.0F, 1.0F);
		if (radius <= 0.01F || f <= 0.01F) {
			return;
		}
		boolean dark = MagicFx.dark(color);
		float r = radius * (1.0F + ORB_PULSE * Mth.sin(time * 0.4F));
		int heart = 0xFF000000 | (dark ? mix(color, 0x000000, 0.4F) : mix(color, 0xFFFFFF, 0.75F));
		int glow = (int)(0xB0 * f) << 24 | (color & 0xFFFFFF);
		int rim = (int)(0x70 * f) << 24 | (dark ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.3F));
		float spin = time * ORB_FLOW;
		float heartR = r * ORB_HEART * f;
		if (heartR > 0.005F) {
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false),
				(pose, buffer) -> sphere(buffer, pose, at, heartR, heart, spin * 1.7F, spin * 1.5F));
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true),
			(pose, buffer) -> sphere(buffer, pose, at, r * 0.85F, glow, -spin, spin));
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true),
			(pose, buffer) -> sphere(buffer, pose, at, r, rim, spin, -spin * 0.7F));
	}

	/** One sigil: the circle of marks flat on the ground, turning, and a smaller one inside it turning the other way. */
	public static void drawSigil(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, float radius, int color, float time, float fade) {
		drawSigil(collector, poseStack, at, Vec3.ZERO, radius, color, time, fade);
	}

	/** One sigil facing {@code normal} (zero: flat on the ground, lifted a hair off it): stood in the air it shows from both sides. */
	public static void drawSigil(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, Vec3 normal, float radius, int color, float time, float fade) {
		if (radius <= 0.02F || fade <= 0.01F) {
			return;
		}
		int rgb = MagicFx.dark(color) ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.25F);
		int tint = (int)(SIGIL_ALPHA * fade) << 24 | rgb;
		boolean ground = normal.lengthSqr() < 1.0E-6;
		Vec3 n = ground ? new Vec3(0.0, 1.0, 0.0) : normal.normalize();
		Vec3 u = (Math.abs(n.y) < 0.95 ? n.cross(new Vec3(0.0, 1.0, 0.0)) : new Vec3(1.0, 0.0, 0.0)).normalize();
		Vec3 w = u.cross(n).normalize();
		Vec3 c = ground ? at.add(0.0, SIGIL_LIFT, 0.0) : at;
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(SIGIL_TEXTURE, true), (pose, buffer) -> {
			flat(buffer, pose, c, u, w, radius, time * SIGIL_SPIN, tint);
			flat(buffer, pose, c.add(n.scale(0.01)), u, w, radius * 0.55F, -time * SIGIL_SPIN * 1.6F, tint);
			if (!ground) {
				// (its back, for whoever stands behind it)
				flat(buffer, pose, c, w, u, radius, -time * SIGIL_SPIN, tint);
				flat(buffer, pose, c.subtract(n.scale(0.01)), w, u, radius * 0.55F, time * SIGIL_SPIN * 1.6F, tint);
			}
		});
	}

	/** The whole texture on a square lying flat, {@code radius} to each side's middle, turned {@code angle}. */
	private static void flat(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, float radius, float angle, int color) {
		flat(buffer, pose, c, new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), radius, angle, color);
	}

	/** The whole texture on a square in the plane of {@code u} and {@code w}, {@code radius} to each side's middle, turned {@code angle}. */
	private static void flat(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, Vec3 u, Vec3 w, float radius, float angle, int color) {
		float cos = Mth.cos(angle) * radius;
		float sin = Mth.sin(angle) * radius;
		// the corners: (-1,-1), (-1,1), (1,1), (1,-1), turned
		Vec3 p0 = c.add(u.scale(-cos + sin)).add(w.scale(-sin - cos));
		Vec3 p1 = c.add(u.scale(-cos - sin)).add(w.scale(-sin + cos));
		Vec3 p2 = c.add(u.scale(cos - sin)).add(w.scale(sin + cos));
		Vec3 p3 = c.add(u.scale(cos + sin)).add(w.scale(sin - cos));
		quad(buffer, pose, p0, color, 0.0F, 0.0F, p1, color, 0.0F, 1.0F, p2, color, 1.0F, 1.0F, p3, color, 1.0F, 0.0F);
	}

	/** A round tube from {@code a} to {@code b}, the texture running along it; both sides drawn. */
	public static void tube(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, float radius, int color, float v0, float v1) {
		Vec3 dir = b.subtract(a);
		if (dir.lengthSqr() < 1.0E-6) {
			return;
		}
		dir = dir.normalize();
		Vec3 u = (Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)) : dir.cross(new Vec3(1.0, 0.0, 0.0))).normalize();
		Vec3 w = dir.cross(u).normalize();
		for (int k = 0; k < BEAM_SIDES; k++) {
			double t0 = k * Mth.TWO_PI / BEAM_SIDES;
			double t1 = (k + 1) * Mth.TWO_PI / BEAM_SIDES;
			Vec3 n0 = u.scale(Math.cos(t0)).add(w.scale(Math.sin(t0))).scale(radius);
			Vec3 n1 = u.scale(Math.cos(t1)).add(w.scale(Math.sin(t1))).scale(radius);
			float u0 = k / (float)BEAM_SIDES;
			float u1 = (k + 1) / (float)BEAM_SIDES;
			quad(buffer, pose, a.add(n0), color, u0, v0, b.add(n0), color, u0, v1, b.add(n1), color, u1, v1, a.add(n1), color, u1, v0);
		}
	}

	/** A ball, the texture wrapped round it and turning; both sides drawn. */
	public static void sphere(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, float radius, int color, float uShift, float vShift) {
		for (int i = 0; i < LAT; i++) {
			float t0 = Mth.PI * i / LAT;
			float t1 = Mth.PI * (i + 1) / LAT;
			for (int j = 0; j < LON; j++) {
				float p0 = Mth.TWO_PI * j / LON;
				float p1 = Mth.TWO_PI * (j + 1) / LON;
				float u0 = j / (float)LON * 2.0F + uShift;
				float u1 = (j + 1) / (float)LON * 2.0F + uShift;
				float v0 = i / (float)LAT + vShift;
				float v1 = (i + 1) / (float)LAT + vShift;
				quad(buffer, pose, point(c, radius, t0, p0), color, u0, v0, point(c, radius, t1, p0), color, u0, v1, point(c, radius, t1, p1), color, u1,
					v1, point(c, radius, t0, p1), color, u1, v0);
			}
		}
	}

	private static Vec3 point(Vec3 c, float radius, float theta, float phi) {
		float s = Mth.sin(theta);
		return c.add(radius * s * Mth.cos(phi), radius * Mth.cos(theta), radius * s * Mth.sin(phi));
	}

	/**
	 * A 3D tumbling shard ({@code dirt_block_small.geo.json}: 4×4×4 cube, 0.25 blocks at scale 1.0) flying from
	 * {@code from} along {@code travel} over its lifetime, spinning on all axes and fading in the final fifth.
	 */
	public static void drawShard(SubmitNodeCollector collector, PoseStack poseStack, Vec3 from, Vec3 travel, float scale, int color,
		float sx, float sy, float sz, float life, float age) {
		float alpha = life > 0.8F ? (1.0F - life) / 0.2F : 1.0F;
		if (alpha <= 0.02F) {
			return;
		}
		Vec3 pos = from.add(travel.scale(life));
		float half = 0.125F * scale * (0.85F + 0.15F * alpha);
		poseStack.pushPose();
		poseStack.translate(pos.x, pos.y, pos.z);
		poseStack.rotateDegrees(com.mojang.math.Axis.XP, age * sx);
		poseStack.rotateDegrees(com.mojang.math.Axis.YP, age * sy);
		poseStack.rotateDegrees(com.mojang.math.Axis.ZP, age * sz);
		int a = Math.round(alpha * 240.0F) << 24;
		int rgb = color & 0xFFFFFF;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(SHARD_TEXTURE),
			(pose, buffer) -> drawTexturedCube(buffer, pose, half, half, half, a, rgb));
		poseStack.popPose();
	}

	/**
	 * A 3D tumbling boulder chunk ({@code dirt_block.geo.json}: 16×16×16 cube, 1.0 block at scale 1.0) flying from
	 * {@code from} along {@code travel} over its lifetime, with directional face shading.
	 */
	public static void drawBoulder(SubmitNodeCollector collector, PoseStack poseStack, Vec3 from, Vec3 travel, float scale, int color,
		float sx, float sy, float sz, float life, float age) {
		float alpha = life > 0.85F ? (1.0F - life) / 0.15F : 1.0F;
		if (alpha <= 0.02F) {
			return;
		}
		Vec3 pos = from.add(travel.scale(life));
		float half = 0.5F * scale;
		poseStack.pushPose();
		poseStack.translate(pos.x, pos.y, pos.z);
		poseStack.rotateDegrees(com.mojang.math.Axis.XP, age * sx);
		poseStack.rotateDegrees(com.mojang.math.Axis.YP, age * sy);
		poseStack.rotateDegrees(com.mojang.math.Axis.ZP, age * sz);
		int a = Math.round(alpha * 255.0F) << 24;
		int rgb = color & 0xFFFFFF;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(BOULDER_TEXTURE),
			(pose, buffer) -> drawTexturedCube(buffer, pose, half, half, half, a, rgb));
		poseStack.popPose();
	}

	/**
	 * 5-tier rotating 3D tornado funnel ported from Avatar Addon's {@code tornado.geo.json} and {@code tornado.json}:
	 * five stacked boxes widening upward ({@code windpart_1}..{@code windpart_5}), alternating 45° offsets, wobbling
	 * laterally and spinning rapidly about the vertical axis.
	 */
	public static void drawTornado(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, float radius, float height,
		int color, float time, float fade) {
		float f = Mth.clamp(fade, 0.0F, 1.0F);
		if (f <= 0.02F || radius <= 0.05F || height <= 0.1F) {
			return;
		}
		// tornado.geo.json tiers: {yStart, width, boxHeight, rotOffsetDeg, spinMult, wobbleRadius} in 1/16 block units
		// Base model spans y=0..18 (1.125 blocks) and width 4..16 (0.25..1.0 blocks); scaled to (radius, height)
		float sx = radius / 0.5F;
		float sy = height / 1.125F;
		float[][] tiers = {
			{0.0F, 4.0F, 2.0F, 0.0F, 28.0F, 0.02F},
			{3.0F, 6.0F, 2.0F, -45.0F, -32.0F, 0.06F},
			{6.6F, 10.0F, 2.0F, 0.0F, 36.0F, 0.10F},
			{10.0F, 12.0F, 2.0F, -45.0F, -30.0F, 0.14F},
			{13.0F, 14.0F, 2.0F, 0.0F, 26.0F, 0.18F},
			{16.0F, 16.0F, 2.0F, -45.0F, -24.0F, 0.22F}
		};
		int alpha = Math.round(f * 185.0F) << 24;
		int rgb = MagicFx.dark(color) ? color & 0xFFFFFF : mix(color, 0xFFFFFF, 0.25F);
		for (int i = 0; i < tiers.length; i++) {
			float[] tier = tiers[i];
			float y = (tier[0] / 16.0F) * sy;
			float hw = (tier[1] / 32.0F) * sx;
			float hh = (tier[2] / 32.0F) * sy;
			float wobbleAngle = time * 0.28F + i * 1.1F;
			float wx = Mth.cos(wobbleAngle) * tier[5] * sx;
			float wz = Mth.sin(wobbleAngle) * tier[5] * sx;
			float spin = tier[3] + time * tier[4];
			float tiltX = Mth.sin(time * 0.2F + i) * 6.0F;
			float tiltZ = Mth.cos(time * 0.2F + i) * 6.0F;
			poseStack.pushPose();
			poseStack.translate(at.x + wx, at.y + y + hh, at.z + wz);
			poseStack.rotateDegrees(com.mojang.math.Axis.XP, tiltX);
			poseStack.rotateDegrees(com.mojang.math.Axis.ZP, tiltZ);
			poseStack.rotateDegrees(com.mojang.math.Axis.YP, spin);
			int tierColor = i == tiers.length - 1 ? mix(rgb, 0xFFFFFF, 0.2F) : rgb;
			collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(TORNADO_TEXTURE),
				(pose, buffer) -> drawTexturedCube(buffer, pose, hw, hh, hw, alpha, tierColor));
			poseStack.popPose();
		}
	}

	private static void drawTexturedCube(VertexConsumer buffer, PoseStack.Pose pose, float hx, float hy, float hz, int alphaMask, int rgb) {
		int top = alphaMask | shade(rgb, 1.0F);
		int side = alphaMask | shade(rgb, 0.85F);
		int front = alphaMask | shade(rgb, 0.92F);
		int bottom = alphaMask | shade(rgb, 0.70F);
		Vec3 nnn = new Vec3(-hx, -hy, -hz), pnn = new Vec3(hx, -hy, -hz), ppn = new Vec3(hx, hy, -hz), npn = new Vec3(-hx, hy, -hz);
		Vec3 nnp = new Vec3(-hx, -hy, hz), pnp = new Vec3(hx, -hy, hz), ppp = new Vec3(hx, hy, hz), npp = new Vec3(-hx, hy, hz);
		// +Y top, -Y bottom, +Z south, -Z north, +X east, -X west
		quad(buffer, pose, npn, top, 0.0F, 0.0F, npp, top, 0.0F, 1.0F, ppp, top, 1.0F, 1.0F, ppn, top, 1.0F, 0.0F);
		quad(buffer, pose, nnn, bottom, 0.0F, 0.0F, pnn, bottom, 1.0F, 0.0F, pnp, bottom, 1.0F, 1.0F, nnp, bottom, 0.0F, 1.0F);
		quad(buffer, pose, nnp, front, 0.0F, 1.0F, pnp, front, 1.0F, 1.0F, ppp, front, 1.0F, 0.0F, npp, front, 0.0F, 0.0F);
		quad(buffer, pose, pnn, front, 0.0F, 1.0F, nnn, front, 1.0F, 1.0F, npn, front, 1.0F, 0.0F, ppn, front, 0.0F, 0.0F);
		quad(buffer, pose, pnp, side, 0.0F, 1.0F, pnn, side, 1.0F, 1.0F, ppn, side, 1.0F, 0.0F, ppp, side, 0.0F, 0.0F);
		quad(buffer, pose, nnn, side, 0.0F, 1.0F, nnp, side, 1.0F, 1.0F, npp, side, 1.0F, 0.0F, npn, side, 0.0F, 0.0F);
	}

	private static int shade(int rgb, float k) {
		int r = Mth.clamp(Math.round(((rgb >> 16) & 0xFF) * k), 0, 255);
		int g = Mth.clamp(Math.round(((rgb >> 8) & 0xFF) * k), 0, 255);
		int b = Mth.clamp(Math.round((rgb & 0xFF) * k), 0, 255);
		return r << 16 | g << 8 | b;
	}

	/** Four corners, each with its own colour, drawn both ways round so it shows from either side. */
	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ca, float ua, float va, Vec3 b, int cb, float ub, float vb, Vec3 c,
		int cc, float uc, float vc, Vec3 d, int cd, float ud, float vd) {
		vertex(buffer, pose, a, ca, ua, va);
		vertex(buffer, pose, b, cb, ub, vb);
		vertex(buffer, pose, c, cc, uc, vc);
		vertex(buffer, pose, d, cd, ud, vd);
		vertex(buffer, pose, d, cd, ud, vd);
		vertex(buffer, pose, c, cc, uc, vc);
		vertex(buffer, pose, b, cb, ub, vb);
		vertex(buffer, pose, a, ca, ua, va);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, int color, float u, float v) {
		buffer.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	static int mix(int a, int b, float t) {
		int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF));
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return r << 16 | g << 8 | bl;
	}

	/**
	 * A mote: loose power in the air. A small glint, full bright, a little whiter than its colour. It keeps the speed
	 * it was thrown with for a moment, slows, lifts a touch, twinkles and shrinks away.
	 */
	static final class Mote extends SingleQuadParticle {
		/** Half a quad for size 1 (a redstone dust's own size), its life in ticks (between these) and its lift a tick. */
		static final float SIZE = 0.1F, LIFT = 0.0015F, WHITEN = 0.3F;
		static final int LIFE_MIN = 10, LIFE_MAX = 24;
		/** How far the twinkle swings its size, and how fast. */
		static final float TWINKLE = 0.22F, TWINKLE_SPEED = 0.9F;

		private final SpriteSet sprites;
		private final float fullSize, phase;

		Mote(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, int color, float size, SpriteSet sprites) {
			super(level, x, y, z, sprites.first());
			this.sprites = sprites;
			this.xd = xd;
			this.yd = yd;
			this.zd = zd;
			this.gravity = 0.0F;
			this.friction = 0.9F;
			this.hasPhysics = false;
			this.fullSize = SIZE * size * (0.75F + this.random.nextFloat() * 0.5F);
			this.quadSize = this.fullSize;
			this.lifetime = Math.round((LIFE_MIN + this.random.nextInt(LIFE_MAX - LIFE_MIN + 1)) * Mth.clamp(size, 1.0F, 2.0F));
			this.phase = this.random.nextFloat() * Mth.TWO_PI;
			int c = mix(color, 0xFFFFFF, WHITEN);
			this.setColor((c >> 16 & 0xFF) / 255.0F, (c >> 8 & 0xFF) / 255.0F, (c & 0xFF) / 255.0F);
			this.alpha = 1.0F;
			this.setSpriteFromAge(sprites);
		}

		@Override
		public void tick() {
			super.tick();
			this.yd += LIFT;
			this.setSpriteFromAge(this.sprites);
			float t = this.age / (float)this.lifetime;
			this.alpha = t < 0.7F ? 1.0F : Mth.clamp(1.0F - (t - 0.7F) / 0.3F, 0.0F, 1.0F);
		}

		@Override
		public float getQuadSize(float partial) {
			float age = this.age + partial;
			float t = Mth.clamp(age / this.lifetime, 0.0F, 1.0F);
			// in fast, then slowly down to a third
			float grow = Mth.clamp(age / 2.0F, 0.3F, 1.0F);
			return this.fullSize * grow * (1.0F - 0.65F * t) * (1.0F + TWINKLE * Mth.sin(this.phase + age * TWINKLE_SPEED));
		}

		@Override
		protected int getLightCoords(float partial) {
			return 0xF000F0;
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}

	/**
	 * A puff of miasma: dark or heavy power. A soft cloud lit by the world, turning slowly, swelling as it thins.
	 */
	static final class Miasma extends SingleQuadParticle {
		/** Half a quad for size 1, how much it swells over its life, its life in ticks (between these), its alpha. */
		static final float SIZE = 0.2F, SWELL = 0.7F, ALPHA = 0.7F, LIFT = 0.0008F, TURN = 0.03F;
		static final int LIFE_MIN = 22, LIFE_MAX = 40;

		private final SpriteSet sprites;
		private final float fullSize, spin;

		Miasma(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, int color, float size, SpriteSet sprites) {
			super(level, x, y, z, sprites.first());
			this.sprites = sprites;
			this.xd = xd;
			this.yd = yd;
			this.zd = zd;
			this.gravity = 0.0F;
			this.friction = 0.88F;
			this.hasPhysics = false;
			this.fullSize = SIZE * size * (0.8F + this.random.nextFloat() * 0.4F);
			this.quadSize = this.fullSize;
			this.lifetime = LIFE_MIN + this.random.nextInt(LIFE_MAX - LIFE_MIN + 1);
			this.roll = this.random.nextFloat() * Mth.TWO_PI;
			this.oRoll = this.roll;
			this.spin = (this.random.nextFloat() - 0.5F) * 2.0F * TURN;
			float shade = 0.85F + this.random.nextFloat() * 0.15F;
			this.setColor((color >> 16 & 0xFF) / 255.0F * shade, (color >> 8 & 0xFF) / 255.0F * shade, (color & 0xFF) / 255.0F * shade);
			this.alpha = ALPHA;
			this.setSpriteFromAge(sprites);
		}

		@Override
		public void tick() {
			super.tick();
			this.yd += LIFT;
			this.oRoll = this.roll;
			this.roll += this.spin;
			this.setSpriteFromAge(this.sprites);
			float t = this.age / (float)this.lifetime;
			this.alpha = ALPHA * (t < 0.15F ? t / 0.15F : 1.0F - (t - 0.15F) / 0.85F);
		}

		@Override
		public float getQuadSize(float partial) {
			float t = Mth.clamp((this.age + partial) / this.lifetime, 0.0F, 1.0F);
			return this.fullSize * (1.0F + SWELL * t);
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}

	/**
	 * A spark: power crackling. A jagged fleck, full bright and near white, that jumps to a new shape and angle every
	 * tick, darts a short way and is gone.
	 */
	static final class Spark extends SingleQuadParticle {
		/** Half a quad for size 1, its life in ticks (between these), how much of the speed it was sent with it keeps. */
		static final float SIZE = 0.12F, WHITEN = 0.5F;
		static final int LIFE_MIN = 4, LIFE_MAX = 9;
		static final double SPEED = 0.5;

		private final SpriteSet sprites;

		Spark(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, int color, float size, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.sprites = sprites;
			this.xd = xd * SPEED;
			this.yd = yd * SPEED;
			this.zd = zd * SPEED;
			this.gravity = 0.0F;
			this.friction = 0.8F;
			this.hasPhysics = false;
			this.quadSize = SIZE * size * (0.7F + this.random.nextFloat() * 0.7F);
			this.lifetime = LIFE_MIN + this.random.nextInt(LIFE_MAX - LIFE_MIN + 1);
			this.roll = this.random.nextFloat() * Mth.TWO_PI;
			this.oRoll = this.roll;
			int c = mix(color, 0xFFFFFF, WHITEN);
			this.setColor((c >> 16 & 0xFF) / 255.0F, (c >> 8 & 0xFF) / 255.0F, (c & 0xFF) / 255.0F);
			this.alpha = 1.0F;
		}

		@Override
		public void tick() {
			super.tick();
			// a new fork at a new angle each tick: it never turns smoothly
			this.setSprite(this.sprites.get(this.random));
			this.roll = this.random.nextFloat() * Mth.TWO_PI;
			this.oRoll = this.roll;
			this.alpha = this.age >= this.lifetime - 2 ? 0.55F : 1.0F;
		}

		@Override
		protected int getLightCoords(float partial) {
			return 0xF000F0;
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}

	/**
	 * A rune: a working being written. One of our marks, full bright. Sent with a direction it starts that far from the
	 * point and is drawn in to it along a falling curve (the enchanting table's letters' own path); sent with none it
	 * hangs, drifts up a little and fades.
	 */
	static final class Rune extends SingleQuadParticle {
		/** Half a quad for size 1, its life in ticks (between these), and how far a still one drifts up a tick. */
		static final float SIZE = 0.09F, WHITEN = 0.2F;
		static final int LIFE_MIN = 22, LIFE_MAX = 34;
		static final double DRIFT = 0.006;

		private final double toX, toY, toZ, fromX, fromY, fromZ;
		private final boolean drawn;
		private final float fullSize;

		Rune(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, int color, float size, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.toX = x;
			this.toY = y;
			this.toZ = z;
			this.fromX = xd;
			this.fromY = yd;
			this.fromZ = zd;
			this.drawn = xd * xd + yd * yd + zd * zd > 1.0E-4;
			this.xd = 0.0;
			this.yd = 0.0;
			this.zd = 0.0;
			this.gravity = 0.0F;
			this.hasPhysics = false;
			this.fullSize = SIZE * size * (0.8F + this.random.nextFloat() * 0.4F);
			this.quadSize = this.fullSize;
			this.lifetime = LIFE_MIN + this.random.nextInt(LIFE_MAX - LIFE_MIN + 1);
			int c = mix(color, 0xFFFFFF, WHITEN);
			this.setColor((c >> 16 & 0xFF) / 255.0F, (c >> 8 & 0xFF) / 255.0F, (c & 0xFF) / 255.0F);
			this.alpha = 1.0F;
			if (this.drawn) {
				this.setPos(x + xd, y + yd, z + zd);
				this.xo = this.x;
				this.yo = this.y;
				this.zo = this.z;
			}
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
			float t = this.age / (float)this.lifetime;
			if (this.drawn) {
				// out at the start, in at the end, dipping on the way
				float left = 1.0F - t;
				float fall = left * left;
				this.setPos(this.toX + this.fromX * left, this.toY + this.fromY * left - (1.0F - fall) * left * 0.6F, this.toZ + this.fromZ * left);
			} else {
				this.setPos(this.x, this.y + DRIFT, this.z);
			}
			this.alpha = t < 0.15F ? t / 0.15F : t > 0.75F ? Mth.clamp((1.0F - t) / 0.25F, 0.0F, 1.0F) : 1.0F;
		}

		@Override
		public float getQuadSize(float partial) {
			return this.fullSize;
		}

		@Override
		protected int getLightCoords(float partial) {
			return 0xF000F0;
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}
}
