package com.jaymospowers.client.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.wet.ArmourGrimeTextures;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.client.blood.BloodSettings;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.core.wounds.CutDepth;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.Scars;
import com.jaymospowers.core.wounds.WoundMarks;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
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
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The marks wounds leave ({@link WoundMarks}), drawn into the skin: a cut (a dark line with raw edges), claws (three of
 * them side by side), a puncture (a dark hole with a run of blood under it), a bruise (a purple patch that yellows as it
 * heals), a blast (specks and soot), a scorch (a charred patch with a singed rim: fire, lightning and ki). An open cut on a
 * body that isn't shaped like a person (the dressings layer only draws on those) is painted the same way, as a gash. On a humanoid skin (players, villagers, zombies and the rest of the humanoid layout)
 * each lies on its own part and side; on anything else it lies somewhere on the skin, the same place every time. They fade
 * as they age, in a few steps, so each body's painted picture changes seldom.
 * <p>
 * Only the mark's pixels are painted (the rest of the picture is clear), so the blood coat ({@code BloodCoatLayer}) and the
 * skin show through everywhere else; each mark pixel is the skin's own pixel with the mark mixed in.
 * <p>A cut seared by silver ({@link com.jaymospowers.core.damage.SilverSear}) or a hot blade ({@link com.jaymospowers.core.damage.FireSear}) is painted charred, with a burnt rim and nothing
 * showing under it, and while it is fresh its line glows: a second picture of only that cut's line, drawn lit (the eyes
 * render type, so it adds light and shows in the dark), white-hot at first, cooling through orange to a dull red ember,
 * flickering as it goes, until only the char is left ({@link com.jaymospowers.core.damage.SilverSear#GLOW_TICKS}).
 */
public final class WoundMarksLayer {

	static final RenderStateDataKey<Marked> KEY = RenderStateDataKey.create(() -> "jaymospowers:wound_marks");
	/** How many fade steps a mark goes through. */
	static final int STAGES = 4;
	/** At most this many painted pictures are kept; past it they're all thrown away and painted again as needed. */
	static final int MOST_KEPT = 300;
	/** The colours of a fresh bruise and an old one, and a blast's soot. */
	static final int BRUISE_FRESH = 0x4A2C5E, BRUISE_OLD = 0x8C8A3C, SOOT = 0x2A2522;
	/** A scorch: the char at its middle, the singed rim round it, and the pink it heals to. */
	/** A bloodless body's cuts and rakes: chipped bone, cracked stone or bark, not blood. */
	static final int CHIPPED = 0x2B2724;
	static final int SCORCH_CORE = 0x1C1714, SCORCH_RIM = 0x6B3A22, SCORCH_OLD = 0xA8665A;
	/** A healed stump's scar, and the seam it closed along. */
	static final int SCAR = 0xD19A8C, SEAM = 0x8E5A50;
	/**
	 * A bound stump's binding ({@code Bleeding.bindStumps}): clean linen, or a rag, with the darker line where each turn
	 * of it overlaps the last.
	 */
	static final int LINEN = 0xE4DCC6, LINEN_TURN = 0xB8AE96, RAG = 0x9A8A6C, RAG_TURN = 0x6E6150;
	/** How far up a stump's sides its binding goes (rows of the limb's 12, from the end). */
	static final int BINDING_ROWS = 6;
	/** What a deep cut shows under it: bone, the shade of its hollows, and the gut with its coils. */
	static final int BONE = 0xE6DFC8, BONE_SHADE = 0xB5AB8E, GUT = 0xB86A72, GUT_DARK = 0x7E3F4A;
	/** On a body, a deep cut below this share of the way down shows the gut instead of the ribs. */
	static final float GUT_BELOW = 0.6F;
	/** A deep cut shows what is under it only while its mark is at least this fresh (stage of {@link #STAGES}). */
	static final int INSIDES_STAGE = 3;
	/** Lasting scars: a burn's shine, frostbitten grey and dead black-blue, a lightning fern, hollows, an empty socket. */
	static final int BURN_SHINE = 0xE2A79C, FROST_GREY = 0x6E7480, FROST_DEAD = 0x2E3440, FERN = 0xB0574C, HOLLOW = 0x4A342E, SOCKET = 0x1E1412;
	/** A rope's or a shackle's mark: the raw line it wore, the scab along it, and the sore skin either side. */
	static final int CHAFE_RAW = 0x9C3B34, CHAFE_SCAB = 0x5C2420, CHAFE_SORE = 0xC47A6C;
	/** A seared cut: the char along its middle and the burnt rim either side. */
	static final int SEAR_CHAR = 0x1A1210, SEAR_RIM = 0x7A3818;
	/** A seared cut's glow as it cools: white-hot, orange, ember red (then nothing), and where along its cooling each is reached. */
	static final int GLOW_WHITE = 0xFFF0C8, GLOW_ORANGE = 0xFF7A1E, GLOW_EMBER = 0x7A1606;
	static final float GLOW_ORANGE_AT = 0.25F, GLOW_EMBER_AT = 0.65F;
	/** The glow's flicker: how deep (share of its brightness) and how fast (radians a second). */
	static final float FLICKER_DEPTH = 0.18F, FLICKER_SPEED = 11.0F;

	/** What a body's marks look like this frame: the marks, their stages, and the body's blood colour. */
	record Marked(List<WoundMarks.Mark> marks, int[] stages, int blood, int stubs, int raw, int gashes, int seed, int scars, int bound, int rags,
		float[] heat) {
		String key() {
			StringBuilder b = new StringBuilder();
			b.append('c').append(this.scars).append('s').append(this.stubs).append('b').append(this.bound).append('t').append(this.rags)
				.append('r').append(this.raw).append('g').append(this.gashes).append('x').append(this.seed).append('|');
			for (int i = 0; i < this.marks.size(); i++) {
				b.append(Long.toHexString(this.marks.get(i).shape())).append(':').append(this.stages[i]).append(',');
			}
			return b.append(Integer.toHexString(this.blood)).toString();
		}
	}

	private static final Map<String, Identifier> MADE = new HashMap<>();
	private static final Set<Identifier> UNREADABLE = new HashSet<>();
	private static int made;

	private WoundMarksLayer() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> helper.register((RenderLayer) new Layer(renderer)));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> MADE.clear());
	}

	/** From every living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, marked(entity));
	}

	/** What {@code entity}'s marks look like now, or null for nothing to draw (and always when blood is off or streamer safe is on). */
	static @Nullable Marked marked(LivingEntity entity) {
		if (BloodSettings.streamerSafe() || BloodSettings.off()) {
			return null;
		}
		List<WoundMarks.Mark> marks = WoundMarks.marks(entity);
		// the lost arms and legs drawn as stumps (Dismembered), and which of them still bleed
		int stubs = Dismember.missing(entity) & ~Dismember.HEAD & ~com.jaymospowers.core.Prosthetics.fitted(entity);
		// an open cut on a body the dressings layer can't draw on (anything not built like a person) is painted into its skin
		// like the other marks: the bleeding parts that nothing is wrapped over (a person's are drawn by the dressings layer)
		int wrapped = Bleeding.wrapped(entity);
		int gashes = Bleeding.bleeding(entity) & ~(wrapped | wrapped >>> Bleeding.RAG_SHIFT) & (1 << Bleeding.RAG_SHIFT) - 1;
		// (Andy, 2026-11-12: "can we make them visible?") a player's lasting scars ({@link Scars}), painted for good
		int scars = entity instanceof Player player ? scars(player) : 0;
		if (marks.isEmpty() && stubs == 0 && gashes == 0 && scars == 0) {
			return null;
		}
		int raw = 0, bound = 0, rags = 0;
		int bleeding = Bleeding.bleeding(entity);
		for (int part : Dismember.PARTS) {
			BodyPart lost = (stubs & part) != 0 ? Breaks.part(part) : null;
			if (lost != null && (bleeding & 1 << lost.ordinal()) != 0) {
				raw |= part;
			}
		}
		// (Andy, 2026-11-19) a stump someone bound: its binding shows on the end (the server keeps a gone part's wrap only then)
		for (BodyPart part : BodyPart.values()) {
			int limb = Breaks.limb(part);
			if ((stubs & limb) != 0 && limb != Dismember.HEAD && (wrapped & 1 << part.ordinal()) != 0) {
				bound |= limb;
				if ((wrapped >>> Bleeding.RAG_SHIFT & 1 << part.ordinal()) != 0) {
					rags |= limb;
				}
			}
		}
		long now = entity.level().getGameTime();
		int[] stages = new int[marks.size()];
		for (int i = 0; i < stages.length; i++) {
			// stage STAGES is fresh, 1 nearly gone
			stages[i] = Mth.clamp(STAGES - (int) (marks.get(i).age(now) * STAGES), 1, STAGES);
		}
		// how hot each seared cut still is (1 just made, 0 gone cold; 0 for every other mark)
		float[] heat = new float[marks.size()];
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
		for (int i = 0; i < heat.length; i++) {
			WoundMarks.Mark mark = marks.get(i);
			if (mark.isSeared()) {
				heat[i] = Mth.clamp(1.0F - (now - mark.laid() + partial) / com.jaymospowers.core.damage.SilverSear.GLOW_TICKS, 0.0F, 1.0F);
			}
		}
		int blood = BladeBlood.color(entity);
		return new Marked(marks, stages, blood == BladeBlood.NO_BLOOD ? CHIPPED : blood, stubs, raw, gashes, entity.getId() * 31, scars,
			bound, rags, heat);
	}

	/**
	 * Your own arm in first person ({@code arm} of {@code player}'s model): the picture of marks to draw over it, or null
	 * when there is nothing to show on it.
	 */
	public static @Nullable Identifier handOverlay(net.minecraft.client.player.LocalPlayer player) {
		Marked marked = marked(player);
		if (marked == null) {
			return null;
		}
		Identifier skin;
		try {
			skin = player.getSkin().body().texturePath();
		} catch (RuntimeException e) {
			return null;
		}
		return skin == null ? null : paint(skin, marked, true);
	}

	/** The scars that show, as bits by {@link Scars.Kind#ordinal()} (weak lungs are inside, and don't). */
	static int scars(Player player) {
		int bits = 0;
		for (String key : Scars.of(player)) {
			for (Scars.Kind kind : Scars.Kind.values()) {
				if (kind.key().equals(key) && kind != Scars.Kind.WEAK_LUNGS) {
					bits |= 1 << kind.ordinal();
				}
			}
		}
		return bits;
	}

	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		private final LivingEntityRenderer<?, S, M> renderer;

		Layer(LivingEntityRenderer<?, S, M> renderer) {
			super(renderer);
			this.renderer = renderer;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Marked marked = state.getData(KEY);
			if (marked == null || state.isInvisible) {
				return;
			}
			boolean person = this.getParentModel() instanceof HumanoidModel;
			if (person && marked.marks().isEmpty() && marked.stubs() == 0 && marked.scars() == 0) {
				// (a person's open cut is the dressings layer's)
				return;
			}
			Identifier skin;
			try {
				skin = this.renderer.getTextureLocation(state);
			} catch (RuntimeException e) {
				return;
			}
			Identifier painted = skin == null ? null : paint(skin, marked, person);
			if (painted != null) {
				renderColoredCutoutModel(this.getParentModel(), painted, poseStack, collector, lightCoords, state, -1, 1);
			}
			// each seared cut still hot: its line drawn lit over the char, in the colour of its heat
			for (int i = 0; skin != null && painted != null && i < marked.heat().length; i++) {
				float heat = marked.heat()[i];
				if (heat <= 0.0F) {
					continue;
				}
				Identifier glow = glow(skin, marked.marks().get(i), person);
				if (glow != null) {
					collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.eyes(glow), lightCoords, OverlayTexture.NO_OVERLAY,
						glowColour(heat, marked.marks().get(i).seed()), null, state.outlineColor);
				}
			}
		}
	}

	/** A seared cut's glow at {@code heat} (1 just made, 0 cold): white-hot to orange to ember to nothing, flickering. */
	static int glowColour(float heat, int seed) {
		float cooled = 1.0F - heat;
		int rgb;
		if (cooled < GLOW_ORANGE_AT) {
			rgb = lerp(cooled / GLOW_ORANGE_AT, GLOW_WHITE, GLOW_ORANGE);
		} else if (cooled < GLOW_EMBER_AT) {
			rgb = lerp((cooled - GLOW_ORANGE_AT) / (GLOW_EMBER_AT - GLOW_ORANGE_AT), GLOW_ORANGE, GLOW_EMBER);
		} else {
			rgb = lerp((cooled - GLOW_EMBER_AT) / (1.0F - GLOW_EMBER_AT), GLOW_EMBER, 0x000000);
		}
		float seconds = (net.minecraft.util.Util.getMillis() % 100000L) / 1000.0F;
		float flicker = 1.0F - FLICKER_DEPTH * (0.5F + 0.5F * Mth.sin(seconds * FLICKER_SPEED + seed)) * (0.6F + 0.4F * Mth.sin(seconds * 3.7F + seed * 0.37F));
		return 0xFF000000 | scale(rgb, flicker);
	}

	/** The picture of a seared cut's line alone (white where it glows, clear elsewhere), painted once per skin and cut. */
	private static @Nullable Identifier glow(Identifier skin, WoundMarks.Mark mark, boolean humanoid) {
		if (UNREADABLE.contains(skin)) {
			return null;
		}
		String key = skin + "|" + humanoid + "|glow|" + Long.toHexString(mark.shape());
		Identifier done = MADE.get(key);
		if (done != null) {
			return done;
		}
		NativeImage base = ArmourGrimeTextures.copy(skin);
		if (base == null) {
			UNREADABLE.add(skin);
			return null;
		}
		forgetIfFull();
		int w = base.getWidth(), h = base.getHeight();
		NativeImage out = new NativeImage(w, h, true);
		try (base) {
			Painter painter = new Painter(base, out, humanoid && (w == h || w == h * 2) && w >= 64);
			painter.glow = true;
			painter.mark(mark, 1.0F, 0xFFFFFF);
		}
		Identifier id = JaymosPowers.id("wound_marks/" + made++);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, out));
		MADE.put(key, id);
		return id;
	}

	/** Past {@link #MOST_KEPT} painted pictures, they're all thrown away (and painted again as needed). */
	private static void forgetIfFull() {
		if (MADE.size() >= MOST_KEPT) {
			Minecraft minecraft = Minecraft.getInstance();
			for (Identifier id : MADE.values()) {
				minecraft.getTextureManager().release(id);
			}
			MADE.clear();
		}
	}

	private static @Nullable Identifier paint(Identifier skin, Marked marked, boolean humanoid) {
		if (UNREADABLE.contains(skin)) {
			return null;
		}
		String key = skin + "|" + humanoid + "|" + (humanoid ? marked.key().replaceFirst("g\\d+x-?\\d+", "") : marked.key());
		Identifier done = MADE.get(key);
		if (done != null) {
			return done;
		}
		NativeImage base = ArmourGrimeTextures.copy(skin);
		if (base == null) {
			UNREADABLE.add(skin);
			return null;
		}
		forgetIfFull();
		int w = base.getWidth(), h = base.getHeight();
		NativeImage out = new NativeImage(w, h, true);
		try (base) {
			boolean layout = humanoid && (w == h || w == h * 2) && w >= 64;
			// (stumps are only drawn on the humanoid layout; elsewhere there is nothing to paint for them)
			Painter painter = new Painter(base, out, layout);
			for (int i = 0; i < marked.marks().size(); i++) {
				painter.mark(marked.marks().get(i), marked.stages()[i] / (float) STAGES, marked.blood());
			}
			if (!humanoid) {
				// each open cut: a fresh gash, somewhere on the skin that is the same every time for this body and part
				BodyPart[] parts = BodyPart.values();
				for (int i = 0; i < parts.length; i++) {
					if ((marked.gashes() & 1 << i) != 0) {
						int seed = (marked.seed() * 17 + i * 40503) & 0xFFFF;
						painter.mark(WoundMarks.Mark.of(parts[i], WoundMarks.Kind.CUT, WoundMarks.FRONT, 128, 128, (seed >> 3) & 0xFF, seed, 0L)
							.with(CutDepth.NORMAL, false, 0.0F), 1.0F, marked.blood());
					}
				}
			}
			if (layout && marked.scars() != 0) {
				painter.scars(marked.scars());
			}
			if (layout) {
				for (int part : Dismember.PARTS) {
					if ((marked.stubs() & part) != 0) {
						painter.stump(part, (marked.raw() & part) != 0, marked.blood());
						if ((marked.bound() & part) != 0) {
							painter.binding(part, (marked.rags() & part) != 0);
						}
					}
				}
			}
		}
		Identifier id = JaymosPowers.id("wound_marks/" + made++);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, out));
		MADE.put(key, id);
		return id;
	}

	/** Paints marks from a skin ({@code base}) onto a clear picture ({@code out}) the same size. */
	static final class Painter {
		private final NativeImage base, out;
		private final int w, h;
		/** One skin pixel per this many picture pixels across (a 64-wide skin is 1). */
		private final int unit;
		private final boolean layout;
		/** Whether the skin is the old 64 by 32 layout (no separate left limbs). */
		private final boolean old;
		/** Painting a seared cut's glow: each pixel is a grey of how strongly it glows, not the skin mixed with a colour. */
		boolean glow;

		Painter(NativeImage base, NativeImage out, boolean layout) {
			this.base = base;
			this.out = out;
			this.w = base.getWidth();
			this.h = base.getHeight();
			this.unit = Math.max(1, this.w / 64);
			this.layout = layout;
			this.old = this.w == this.h * 2;
		}

		void mark(WoundMarks.Mark mark, float strength, int blood) {
			int[] rect = this.layout ? rect(mark.part(), mark.side()) : null;
			double cx, cy, size;
			if (rect != null) {
				cx = (rect[0] + rect[2] * mark.across()) * this.unit;
				cy = (rect[1] + rect[3] * mark.down()) * this.unit;
				size = Math.min(rect[2], rect[3]) * this.unit;
			} else {
				int[] at = somewhere(mark.seed());
				if (at == null) {
					return;
				}
				cx = at[0];
				cy = at[1];
				size = 6.0 * this.unit;
			}
			java.util.Random random = new java.util.Random(mark.seed());
			int core = scale(blood, 0.45F), raw = scale(blood, 0.85F);
			switch (mark.kind()) {
				case CUT -> {
					int depth = mark.depth();
					double length = Math.max(3.0, size * 0.75);
					// (seared by silver: charred along its middle with a burnt rim, and closed, so nothing shows under it)
					boolean seared = mark.isSeared();
					this.cut(cx, cy, mark.angle(), length, seared ? SEAR_CHAR : core, seared ? SEAR_RIM : raw, strength, rect, depth);
					if (!seared && depth == CutDepth.DEEP && blood != CHIPPED && strength >= INSIDES_STAGE / (float) STAGES) {
						this.insides(cx, cy, mark.angle(), mark.part(), mark.down(), strength, rect);
					}
				}
				case HOLE -> this.hole(cx, cy, mark.exit(), size, core, raw, strength, random, rect);
				case CLAW -> {
					double nx = -Math.sin(mark.angle()) * 1.6 * this.unit, ny = Math.cos(mark.angle()) * 1.6 * this.unit;
					for (int k = -1; k <= 1; k++) {
						this.cut(cx + nx * k, cy + ny * k, mark.angle(), Math.max(2.5, size * 0.55), core, raw, strength * 0.9F, rect, CutDepth.NORMAL);
					}
				}
				case STAB -> {
					this.blot(cx, cy, 0.6 * this.unit, scale(blood, 0.25F), strength, rect);
					this.ring(cx, cy, 1.4 * this.unit, raw, strength * 0.6F, rect);
					for (int k = 1; k <= 2 + random.nextInt(2); k++) {
						this.dot(cx, cy + k * this.unit, raw, strength * (0.7F - k * 0.15F), rect);
					}
				}
				case BRUISE -> {
					int colour = lerp(1.0F - strength, BRUISE_FRESH, BRUISE_OLD);
					this.patch(cx, cy, Math.max(1.5 * this.unit, size * 0.35), colour, 0.5F * (0.4F + 0.6F * strength), random, rect);
				}
				case SCORCH -> {
					// a charred patch with a singed rim, cracked in places; it lightens as it heals
					double r = Math.max(2.0 * this.unit, size * 0.4);
					this.patch(cx, cy, r + this.unit, lerp(1.0F - strength, SCORCH_RIM, SCORCH_OLD), 0.35F * strength, random, rect);
					this.patch(cx, cy, r, lerp(1.0F - strength, SCORCH_CORE, SCORCH_OLD), 0.8F * (0.4F + 0.6F * strength), random, rect);
					for (int k = 0; k < 3; k++) {
						double a = random.nextDouble() * Math.PI * 2.0;
						this.dot(cx + Math.cos(a) * r * 0.5, cy + Math.sin(a) * r * 0.5, SCORCH_CORE, strength, rect);
					}
				}
				case BLAST -> {
					this.patch(cx, cy, Math.max(2.0 * this.unit, size * 0.45), SOOT, 0.3F * strength, random, rect);
					int specks = 4 + random.nextInt(3);
					double r = Math.max(2.0 * this.unit, size * 0.4);
					for (int k = 0; k < specks; k++) {
						double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * r;
						this.dot(cx + Math.cos(a) * d, cy + Math.sin(a) * d, core, strength, rect);
					}
				}
			}
		}

		/**
		 * The lasting scars ({@link Scars}), each in the same place every time so they read as one person's: burns as shiny,
		 * puckered pink patches down the right arm, across the left cheek and over a flank; frostbite as dead grey-blue
		 * finger ends and toes; lightning as the branching fern it leaves, from the right shoulder down the arm and over the
		 * chest; wasting as hollowed eyes and ribs showing; crushed ribs as an old yellowed dent on the left side; a lost eye
		 * (carved out, or one struck out) as a dark scarred socket with a seam across it; a rope's or shackle's marks as a raw
		 * ring round both wrists or the right ankle.
		 */
		void scars(int bits) {
			java.util.Random random = new java.util.Random(0x5CA25L);
			if ((bits & 1 << Scars.Kind.BURNS.ordinal()) != 0) {
				int[] arm = rect(BodyPart.RIGHT_ARM, WoundMarks.FRONT), armSide = rect(BodyPart.RIGHT_ARM, WoundMarks.RIGHT);
				int[] face = rect(BodyPart.HEAD, WoundMarks.FRONT), flank = rect(BodyPart.BODY, WoundMarks.FRONT);
				this.burn(arm, 0.5, 0.35, 0.45, random);
				this.burn(armSide, 0.5, 0.55, 0.4, random);
				this.burn(face, 0.78, 0.72, 0.22, random);
				this.burn(flank, 0.22, 0.6, 0.28, random);
			}
			if ((bits & 1 << Scars.Kind.FROSTBITE.ordinal()) != 0) {
				for (BodyPart limb : new BodyPart[] {BodyPart.RIGHT_ARM, BodyPart.LEFT_ARM, BodyPart.RIGHT_FOOT, BodyPart.LEFT_FOOT}) {
					for (int side : new int[] {WoundMarks.FRONT, WoundMarks.LEFT, WoundMarks.RIGHT, WoundMarks.BACK}) {
						int[] r = rect(limb, side);
						if (r == null) {
							continue;
						}
						int rows = limb.name().endsWith("FOOT") ? 1 : 2;
						for (int py = (r[1] + r[3] - rows) * this.unit; py < (r[1] + r[3]) * this.unit; py++) {
							for (int px = r[0] * this.unit; px < (r[0] + r[2]) * this.unit; px++) {
								this.dot(px, py, py >= (r[1] + r[3] - 1) * this.unit ? FROST_DEAD : FROST_GREY, 0.55F, r);
							}
						}
					}
				}
			}
			if ((bits & 1 << Scars.Kind.LIGHTNING.ordinal()) != 0) {
				int[] arm = rect(BodyPart.RIGHT_ARM, WoundMarks.FRONT), chest = rect(BodyPart.BODY, WoundMarks.FRONT);
				if (arm != null) {
					this.fern((arm[0] + arm[2] * 0.5) * this.unit, arm[1] * this.unit, Math.PI / 2.0, arm[3] * 0.85 * this.unit, 3, random, arm);
				}
				if (chest != null) {
					this.fern(chest[0] * this.unit, (chest[1] + 1) * this.unit, Math.PI / 5.0, chest[2] * 0.8 * this.unit, 3, random, chest);
				}
			}
			if ((bits & 1 << Scars.Kind.WASTING.ordinal()) != 0) {
				int[] face = rect(BodyPart.HEAD, WoundMarks.FRONT), chest = rect(BodyPart.BODY, WoundMarks.FRONT);
				if (face != null) {
					// the hollows under the eyes and in the cheeks
					for (int x : new int[] {1, 2, 5, 6}) {
						this.dot((face[0] + x) * this.unit, (face[1] + 5) * this.unit, HOLLOW, 0.4F, face);
					}
					this.dot((face[0] + 1) * this.unit, (face[1] + 6) * this.unit, HOLLOW, 0.3F, face);
					this.dot((face[0] + 6) * this.unit, (face[1] + 6) * this.unit, HOLLOW, 0.3F, face);
				}
				if (chest != null) {
					// the ribs showing through
					for (int row = 3; row <= 7; row += 2) {
						for (int x = 1; x < chest[2] - 1; x++) {
							if (x != chest[2] / 2 && x != chest[2] / 2 - 1) {
								this.dot((chest[0] + x) * this.unit, (chest[1] + row) * this.unit, HOLLOW, 0.3F, chest);
							}
						}
					}
				}
			}
			if ((bits & 1 << Scars.Kind.CRUSHED.ordinal()) != 0) {
				int[] side = rect(BodyPart.BODY, WoundMarks.FRONT);
				if (side != null) {
					this.patch((side[0] + side[2] * 0.82) * this.unit, (side[1] + side[3] * 0.5) * this.unit, 2.2 * this.unit, BRUISE_OLD, 0.35F, random, side);
					for (int k = 0; k < 3; k++) {
						this.dot((side[0] + side[2] * 0.82) * this.unit, (side[1] + side[3] * 0.4 + k) * this.unit, SEAM, 0.3F, side);
					}
				}
			}
			if ((bits & 1 << Scars.Kind.ROPED_WRISTS.ordinal()) != 0) {
				this.chafe(BodyPart.RIGHT_ARM, 8, random);
				this.chafe(BodyPart.LEFT_ARM, 8, random);
			}
			if ((bits & 1 << Scars.Kind.SHACKLED_ANKLE.ordinal()) != 0) {
				this.chafe(BodyPart.RIGHT_LEG, 9, random);
			}
			boolean carved = (bits & 1 << Scars.Kind.CARVED_EYES.ordinal()) != 0;
			if (carved || (bits & 1 << Scars.Kind.RIGHT_EYE.ordinal()) != 0) {
				this.socket(1);
			}
			if (carved || (bits & 1 << Scars.Kind.LEFT_EYE.ordinal()) != 0) {
				this.socket(5);
			}
		}

		/** What a rope or a shackle wore round {@code limb}, {@code row} rows down it: a raw, scabbed line with sore skin either side. */
		private void chafe(BodyPart limb, int row, java.util.Random random) {
			for (int side : new int[] {WoundMarks.FRONT, WoundMarks.LEFT, WoundMarks.RIGHT, WoundMarks.BACK}) {
				int[] r = rect(limb, side);
				if (r == null) {
					continue;
				}
				int top = (r[1] + row) * this.unit;
				for (int px = r[0] * this.unit; px < (r[0] + r[2]) * this.unit; px++) {
					for (int py = top; py < top + this.unit; py++) {
						this.dot(px, py, random.nextInt(3) == 0 ? CHAFE_SCAB : CHAFE_RAW, 0.6F, r);
						if (random.nextInt(4) != 0) {
							this.dot(px, py - this.unit, CHAFE_SORE, 0.3F, r);
						}
						if (random.nextInt(4) != 0) {
							this.dot(px, py + this.unit, CHAFE_SORE, 0.3F, r);
						}
					}
				}
			}
		}

		/** One burn: a puckered patch, shiny pink at its middle and darker at its ragged rim. */
		private void burn(int @Nullable [] r, double across, double down, double share, java.util.Random random) {
			if (r == null) {
				return;
			}
			double cx = (r[0] + r[2] * across) * this.unit, cy = (r[1] + r[3] * down) * this.unit;
			double radius = Math.max(1.5, Math.min(r[2], r[3]) * share) * this.unit;
			this.patch(cx, cy, radius + this.unit * 0.8, SCORCH_OLD, 0.45F, random, r);
			this.patch(cx, cy, radius, BURN_SHINE, 0.55F, random, r);
			for (int k = 0; k < 3; k++) {
				double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * radius * 0.7;
				this.dot(cx + Math.cos(a) * d, cy + Math.sin(a) * d, SEAM, 0.35F, r);
			}
		}

		/** A lightning fern: a line that forks as it goes, each fork thinner and shorter. */
		private void fern(double x, double y, double angle, double length, int depth, java.util.Random random, int @Nullable [] r) {
			if (depth <= 0 || length < this.unit) {
				return;
			}
			int steps = (int) Math.ceil(length);
			double px = x, py = y;
			for (int i = 0; i < steps; i++) {
				angle += (random.nextDouble() - 0.5) * 0.5;
				px += Math.cos(angle);
				py += Math.sin(angle);
				this.dot(px, py, FERN, 0.25F + 0.15F * depth, r);
				if (i > 1 && random.nextFloat() < 0.18F) {
					this.fern(px, py, angle + (random.nextBoolean() ? 0.8 : -0.8), length * 0.45, depth - 1, random, r);
				}
			}
		}

		/** A lost eye: a dark socket on the face (x from the face's left edge, 64ths), with a scar's seam over it. */
		private void socket(int x) {
			int[] face = rect(BodyPart.HEAD, WoundMarks.FRONT);
			if (face == null) {
				return;
			}
			for (int dx = 0; dx < 2; dx++) {
				this.dot((face[0] + x + dx) * this.unit, (face[1] + 4) * this.unit, SOCKET, 0.85F, face);
				this.dot((face[0] + x + dx) * this.unit, (face[1] + 3) * this.unit, SEAM, 0.5F, face);
			}
			this.dot((face[0] + x + (x < 4 ? -1 : 2)) * this.unit, (face[1] + 5) * this.unit, SEAM, 0.45F, face);
		}

		/**
		 * A lost limb's stump end ({@code part}, a {@link Dismember} bit): the limb's bottom face (what a shortened limb
		 * shows at its end) and the last row of each side. Raw while it bleeds; capped once it has closed: the skin drawn
		 * in over it, pink and puckered to a seam.
		 */
		void stump(int part, boolean raw, int blood) {
			int x, y;
			switch (part) {
				case Dismember.RIGHT_ARM -> {
					x = 40; y = 16;
				}
				case Dismember.LEFT_ARM -> {
					x = this.old ? 40 : 32; y = this.old ? 16 : 48;
				}
				case Dismember.RIGHT_LEG -> {
					x = 0; y = 16;
				}
				case Dismember.LEFT_LEG -> {
					x = this.old ? 0 : 16; y = this.old ? 16 : 48;
				}
				default -> {
					return;
				}
			}
			// a limb box is 4 by 4 by 12: its bottom face lies right of its top face, at the top of its strip
			int[] end = {x + 8, y, 4, 4};
			double cx = (end[0] + 2) * this.unit, cy = (end[1] + 2) * this.unit;
			for (int py = end[1] * this.unit; py < (end[1] + end[3]) * this.unit; py++) {
				for (int px = end[0] * this.unit; px < (end[0] + end[2]) * this.unit; px++) {
					double d = Math.hypot(px + 0.5 - cx, py + 0.5 - cy) / (2.0 * this.unit);
					if (raw) {
						this.dot(px, py, d < 0.55 ? scale(blood, 0.5F) : scale(blood, 0.9F), 0.9F, end);
					} else {
						// healed over: scar pink, a darker seam across the middle
						boolean seam = Math.abs(py + 0.5 - cy) < 0.5 * this.unit && d < 0.8;
						this.dot(px, py, seam ? SEAM : SCAR, seam ? 0.55F : 0.4F, end);
					}
				}
			}
			// the last row of each side, where the stump ends
			int[] rim = {x, y + 4 + 11, 16, 1};
			for (int py = rim[1] * this.unit; py < (rim[1] + rim[3]) * this.unit; py++) {
				for (int px = rim[0] * this.unit; px < (rim[0] + rim[2]) * this.unit; px++) {
					this.dot(px, py, raw ? scale(blood, 0.8F) : SCAR, raw ? 0.7F : 0.35F, rim);
				}
			}
		}

		/**
		 * A bound stump ({@code part}, a {@link Dismember} bit): its end and the last {@link #BINDING_ROWS} rows of each side
		 * wrapped in linen or a {@code rag}, a darker line at every other row where the turns overlap.
		 */
		void binding(int part, boolean rag) {
			int x, y;
			switch (part) {
				case Dismember.RIGHT_ARM -> {
					x = 40; y = 16;
				}
				case Dismember.LEFT_ARM -> {
					x = this.old ? 40 : 32; y = this.old ? 16 : 48;
				}
				case Dismember.RIGHT_LEG -> {
					x = 0; y = 16;
				}
				case Dismember.LEFT_LEG -> {
					x = this.old ? 0 : 16; y = this.old ? 16 : 48;
				}
				default -> {
					return;
				}
			}
			int cloth = rag ? RAG : LINEN, turn = rag ? RAG_TURN : LINEN_TURN;
			int[] end = {x + 8, y, 4, 4};
			for (int py = end[1] * this.unit; py < (end[1] + end[3]) * this.unit; py++) {
				for (int px = end[0] * this.unit; px < (end[0] + end[2]) * this.unit; px++) {
					this.dot(px, py, cloth, 0.95F, end);
				}
			}
			int[] sides = {x, y + 4 + 12 - BINDING_ROWS, 16, BINDING_ROWS};
			for (int py = sides[1] * this.unit; py < (sides[1] + sides[3]) * this.unit; py++) {
				boolean overlap = (py / this.unit - sides[1]) % 2 == 1 && py % this.unit == this.unit - 1;
				for (int px = sides[0] * this.unit; px < (sides[0] + sides[2]) * this.unit; px++) {
					this.dot(px, py, overlap ? turn : cloth, 0.95F, sides);
				}
			}
		}

		/**
		 * The rectangle (64ths: x, y, width, height) of {@code side} of {@code part} on a humanoid skin, or null for a part
		 * the layout doesn't have. A box's sides lie along its strip in the order right, front, left, back.
		 */
		@Nullable int[] rect(BodyPart part, int side) {
			int x, y, wide, deep, tall;
			switch (part) {
				case HEAD -> {
					x = 0; y = 0; wide = 8; deep = 8; tall = 8;
				}
				case BODY -> {
					x = 16; y = 16; wide = 8; deep = 4; tall = 12;
				}
				case RIGHT_ARM -> {
					x = 40; y = 16; wide = 4; deep = 4; tall = 12;
				}
				case LEFT_ARM -> {
					x = this.old ? 40 : 32; y = this.old ? 16 : 48; wide = 4; deep = 4; tall = 12;
				}
				case RIGHT_LEG, RIGHT_FOOT -> {
					x = 0; y = 16; wide = 4; deep = 4; tall = 12;
				}
				case LEFT_LEG, LEFT_FOOT -> {
					x = this.old ? 0 : 16; y = this.old ? 16 : 48; wide = 4; deep = 4; tall = 12;
				}
				default -> {
					return null;
				}
			}
			int top = y + deep;
			int[] r = switch (side) {
				case WoundMarks.RIGHT -> new int[] {x, top, deep, tall};
				case WoundMarks.LEFT -> new int[] {x + deep + wide, top, deep, tall};
				case WoundMarks.BACK -> new int[] {x + deep + wide + deep, top, wide, tall};
				default -> new int[] {x + deep, top, wide, tall};
			};
			if (part == BodyPart.LEFT_FOOT || part == BodyPart.RIGHT_FOOT) {
				// the foot is the bottom of the leg
				r[1] += tall * 2 / 3;
				r[3] = tall - tall * 2 / 3;
			}
			return r;
		}

		/** A skin pixel picked by {@code seed} that the skin has (not a clear one), or null if none turned up. */
		int @Nullable [] somewhere(int seed) {
			java.util.Random random = new java.util.Random(seed * 31L + 7L);
			for (int tries = 0; tries < 60; tries++) {
				int x = random.nextInt(this.w), y = random.nextInt(this.h);
				if ((this.base.getPixel(x, y) >>> 24) > 0) {
					return new int[] {x, y};
				}
			}
			return null;
		}

		private void cut(double cx, double cy, float angle, double length, int core, int raw, float strength, int @Nullable [] rect, int depth) {
			double dx = Math.cos(angle), dy = Math.sin(angle);
			double nx = -dy, ny = dx;
			// a deeper cut opens wider: its raw edges lie further out and its dark middle is thicker
			double spread = this.unit * CutDepth.WIDTH[depth];
			int steps = (int) Math.ceil(length * 2.0);
			for (int i = 0; i <= steps; i++) {
				double t = i / (double) steps - 0.5;
				double px = cx + dx * length * t, py = cy + dy * length * t;
				// thinner at the ends
				float taper = 1.0F - (float) Math.abs(t) * 1.2F;
				if (taper <= 0.0F) {
					continue;
				}
				this.dot(px, py, core, strength * (0.6F + 0.4F * taper), rect);
				float edge = depth == CutDepth.SHALLOW ? 0.3F : 0.45F;
				this.dot(px + nx * spread, py + ny * spread, raw, strength * edge * taper, rect);
				this.dot(px - nx * spread, py - ny * spread, raw, strength * edge * taper, rect);
				if (depth == CutDepth.DEEP) {
					this.dot(px + nx * spread * 0.5, py + ny * spread * 0.5, core, strength * 0.6F * taper, rect);
					this.dot(px - nx * spread * 0.5, py - ny * spread * 0.5, core, strength * 0.6F * taper, rect);
				}
			}
		}

		/**
		 * A bullet's hole: in, a small dark pit with a thin ring round it; out, a bigger, ragged one with torn lips running
		 * from it in every direction.
		 */
		private void hole(double cx, double cy, boolean exit, double size, int core, int raw, float strength, java.util.Random random, int @Nullable [] rect) {
			if (!exit) {
				this.blot(cx, cy, 0.6 * this.unit, scale(core, 0.5F), strength, rect);
				this.ring(cx, cy, 1.3 * this.unit, raw, strength * 0.55F, rect);
				return;
			}
			double r = Math.max(1.4 * this.unit, size * 0.25);
			this.patch(cx, cy, r + this.unit, raw, strength * 0.5F, random, rect);
			this.blot(cx, cy, r * 0.6, scale(core, 0.6F), strength, rect);
			int tears = 4 + random.nextInt(3);
			for (int k = 0; k < tears; k++) {
				double a = random.nextDouble() * Math.PI * 2.0, reach = r * (0.9 + random.nextDouble() * 0.9);
				for (double d = r * 0.5; d <= reach; d += 0.5) {
					this.dot(cx + Math.cos(a) * d, cy + Math.sin(a) * d, d < r ? core : raw, strength * (0.8F - 0.3F * (float) (d / reach)), rect);
				}
			}
		}

		/**
		 * What lies under a deep cut at its middle ({@code cx}, {@code cy}), by the part: the ribs across the chest, the
		 * skull in the head, the bone along a limb, the coils of the gut low on the body.
		 */
		private void insides(double cx, double cy, float angle, BodyPart part, float down, float strength, int @Nullable [] rect) {
			double dx = Math.cos(angle), dy = Math.sin(angle);
			double nx = -dy, ny = dx;
			float s = Math.min(1.0F, strength + 0.2F);
			switch (part) {
				case HEAD -> {
					this.patch(cx, cy, 1.8 * this.unit, BONE, 0.85F * s, new java.util.Random(Double.doubleToLongBits(cx + cy)), rect);
					for (double d = -1.4; d <= 1.4; d += 0.5) {
						this.dot(cx + dx * d * this.unit, cy + dy * d * this.unit, BONE_SHADE, 0.7F * s, rect);
					}
				}
				case BODY -> {
					if (down > GUT_BELOW) {
						this.patch(cx, cy, 1.7 * this.unit, GUT, 0.85F * s, new java.util.Random(Double.doubleToLongBits(cx - cy)), rect);
						for (double d = -1.2; d <= 1.2; d += 0.5) {
							this.dot(cx + nx * d * this.unit + dx * 0.4 * this.unit, cy + ny * d * this.unit + dy * 0.4 * this.unit, GUT_DARK, 0.7F * s, rect);
						}
					} else {
						// ribs: pale bars across the gap, one every two pixels along the cut
						for (int k = -1; k <= 1; k++) {
							double bx = cx + dx * k * 2.0 * this.unit, by = cy + dy * k * 2.0 * this.unit;
							for (double d = -1.0; d <= 1.0; d += 0.5) {
								this.dot(bx + nx * d * this.unit, by + ny * d * this.unit, k == 0 ? BONE : BONE_SHADE, 0.85F * s, rect);
							}
						}
					}
				}
				default -> {
					// a limb's bone runs along the limb (down the picture), a pale bar with a shaded edge
					for (double d = -1.8; d <= 1.8; d += 0.5) {
						this.dot(cx, cy + d * this.unit, BONE, 0.9F * s, rect);
						this.dot(cx + this.unit * 0.8, cy + d * this.unit, BONE_SHADE, 0.7F * s, rect);
					}
				}
			}
		}

		private void blot(double cx, double cy, double r, int colour, float strength, int @Nullable [] rect) {
			int reach = (int) Math.ceil(r);
			for (int y = -reach; y <= reach; y++) {
				for (int x = -reach; x <= reach; x++) {
					if (x * x + y * y <= r * r + 0.5) {
						this.dot(cx + x, cy + y, colour, strength, rect);
					}
				}
			}
		}

		private void ring(double cx, double cy, double r, int colour, float strength, int @Nullable [] rect) {
			int reach = (int) Math.ceil(r);
			for (int y = -reach; y <= reach; y++) {
				for (int x = -reach; x <= reach; x++) {
					double d = Math.sqrt(x * x + y * y);
					if (d > r - 1.0 && d <= r) {
						this.dot(cx + x, cy + y, colour, strength, rect);
					}
				}
			}
		}

		/** A soft, ragged patch: strongest in the middle, uneven at its edge. */
		private void patch(double cx, double cy, double r, int colour, float strength, java.util.Random random, int @Nullable [] rect) {
			int reach = (int) Math.ceil(r);
			for (int y = -reach; y <= reach; y++) {
				for (int x = -reach; x <= reach; x++) {
					double d = Math.sqrt(x * x + y * y) / r;
					double edge = 0.75 + random.nextDouble() * 0.35;
					if (d <= edge) {
						this.dot(cx + x, cy + y, colour, strength * (float) (1.0 - 0.6 * d), rect);
					}
				}
			}
		}

		/** One picture pixel at ({@code x}, {@code y}): the skin's own pixel with {@code colour} mixed in. */
		private void dot(double x, double y, int colour, float strength, int @Nullable [] rect) {
			int px = (int) Math.floor(x), py = (int) Math.floor(y);
			if (px < 0 || py < 0 || px >= this.w || py >= this.h || strength < 0.12F) {
				return;
			}
			if (rect != null && (px < rect[0] * this.unit || py < rect[1] * this.unit || px >= (rect[0] + rect[2]) * this.unit
				|| py >= (rect[1] + rect[3]) * this.unit)) {
				return;
			}
			int argb = this.base.getPixel(px, py);
			if ((argb >>> 24) == 0) {
				return;
			}
			int was = this.out.getPixel(px, py);
			if (this.glow) {
				int v = Math.max(was & 0xFF, Mth.clamp(Math.round(255.0F * Math.min(1.0F, strength)), 0, 255));
				this.out.setPixel(px, py, 0xFF000000 | v << 16 | v << 8 | v);
				return;
			}
			// a pixel already marked mixes on from that
			int from = (was >>> 24) != 0 ? was : argb;
			float k = Math.min(1.0F, strength);
			int r = mix(from >> 16 & 0xFF, colour >> 16 & 0xFF, k), g = mix(from >> 8 & 0xFF, colour >> 8 & 0xFF, k), b = mix(from & 0xFF, colour & 0xFF, k);
			this.out.setPixel(px, py, 0xFF000000 | r << 16 | g << 8 | b);
		}
	}

	private static int mix(int from, int to, float t) {
		return Mth.clamp(Math.round(from + (to - from) * t), 0, 255);
	}

	private static int lerp(float t, int from, int to) {
		return mix(from >> 16 & 0xFF, to >> 16 & 0xFF, t) << 16 | mix(from >> 8 & 0xFF, to >> 8 & 0xFF, t) << 8 | mix(from & 0xFF, to & 0xFF, t);
	}

	private static int scale(int rgb, float k) {
		return Mth.clamp(Math.round((rgb >> 16 & 0xFF) * k), 0, 255) << 16 | Mth.clamp(Math.round((rgb >> 8 & 0xFF) * k), 0, 255) << 8
			| Mth.clamp(Math.round((rgb & 0xFF) * k), 0, 255);
	}
}
