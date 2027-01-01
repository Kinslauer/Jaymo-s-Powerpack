package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.BioBuilt;
import com.jaymoskingdoms.EarthlingSurge;
import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.night.vampires.NightbornBlood;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.79) Every heritage's own look, the way the Emberborn's ({@link EmberLook}) was done: marks on the hands and
 * forearms lit like skin, more drawn emissive over them so they glow in the dark, eyes that glow (found on each skin,
 * {@link VampireLooks#glowingEyes}), and now and then a particle off a hand. Andy picked them from mockups
 * (art-overhaul/lineages/); textures from {@code tools/gen_heritage_looks.py}. Heartlander and Warrior-born stay as
 * they are, and the Emberborn keep {@link EmberLook}.
 * <ul>
 * <li><b>Stoneborn:</b> stone over the hands, amethyst glowing in its cracks; violet eyes that glow by day only;
 * amethyst glints.</li>
 * <li><b>Tideborn:</b> (0.7.80: the glow, eyes and fin edges lit under water, or at night while still wet; drips only while
 * wet) fishmen: gills on the cheeks and the sides of the head, fins (model parts) on the head and the
 * forearms in one of three sets (by UUID: crest and cheek gills; ear fins; crest, ear fins and long arm fins), sea-green
 * scales and rows of deep-sea lights on the forearms; cyan eyes; bubbles under water, drips on land.</li>
 * <li><b>Sylvan:</b> (0.7.80: sneaking dims the glow and stops the fireflies; a Thief's, or one with a Stealth perk, goes
 * out) a thick glowing vine winding round each arm, its own way on each player (by UUID, four); pale
 * green eyes; fireflies.</li>
 * <li><b>Verdant:</b> only the pink forearm patches, glowing in the dark (the green skin and antennae are
 * {@link VerdantLook}'s).</li>
 * <li><b>Frostborn:</b> the Verdant's pink patches too, and rime on the fingers; ice-white eyes; snowflakes.</li>
 * <li><b>Nightborn:</b> shadow soaking the hands with stars in it; moon-silver eyes that glow by day only; dark wisps
 * at night only. (0.7.88) A Nightborn vampire's ({@link NightbornBlood#starlit}): the shadow deep red, the eyes red-silver
 * at night (moon-silver by day, as ever; its own red eyes give way to them), and blood mist for the wisps.</li>
 * <li><b>Earthling:</b> training wraps round the fists, and (0.7.184: a Z Fighter's only) a ki glow over them only while
 * near death has made it flare ({@code EarthlingSurge}); no eye glow, no particles.</li>
 * <li><b>Stormborn:</b> (0.7.106) forked lightning-scar lines up the forearms, pale blue, dim until a thunderstorm makes
 * them flicker bright; sparks then. Plain eyes.</li>
 * <li><b>Dawnborn:</b> (0.7.106) a gold sun-ring on the back of each hand; warm gold eyes that glow by day only.</li>
 * <li><b>Endborn:</b> (0.7.106) purple specks scattered up the forearms; purple eyes; portal motes drift off the hands at
 * night, out of the rain.</li>
 * <li><b>Dragonblood:</b> (0.7.106) dark scale patches on the forearms and one cheek, glowing ember-orange in the dark
 * only; amber eyes that glow at night only.</li>
 * <li><b>Deepborn:</b> (0.7.106) teal sculk veins up the forearms pulsing slowly; pale eyes; now and then a sculk pop in
 * dark places.</li>
 * <li><b>Divine-born:</b> (0.7.262, textures from {@code kingdoms/tools/gen_race_looks.py}) a faint gold glow in fine
 * filigree up the forearms and on the brow, warm white eyes, a halo (a flat gold ring, a model part) floating over the head
 * (0.7.320: the Starlit and the Seraphic wear it larger, floating round the neck, pale blue and white),
 * and motes of light drifting off the skin.</li>
 * <li><b>Bio-built:</b> (0.7.313: a player is drawn as their form's own body instead, {@link BioForms}; villagers keep these) (0.7.262) steel-green seams and plating that grow with each form ({@link BioBuilt#form}: three drawings,
 * the second plated to the elbow, the third to the shoulder and the cheeks), amber nodes that glow; amber eyes. A variant's
 * own marks get the form's plates laid over them ({@code biobuilt_plates_*}).</li>
 * <li><b>Rubber-folk:</b> (0.7.262) glossy highlights on the forearms and knuckles over the pink skin (the pink is MCA's skin
 * tint, {@code HeritageVariants#skin}); no glow, no eyes, no particles.</li>
 * <li><b>Beastfolk, Hollow:</b> (0.7.490, textures from {@code tools/gen_heritage_looks.py}) tawny fur painted on the skin (its ears and tail are
 * real model parts, {@link BeastParts}), eyes that catch the night; a drained grey-blue pallor with sunken eyes and a cold pale glow in the veins. Every
 * variant of theirs, like the Sylvan's new fae and elves, draws its own marks over these ({@link VariantLooks}).</li>
 * </ul>
 * Particles: not round your own first-person camera, not on the invisible or spectators.
 * <p>(0.7.545) Andy: "remove glowing eyes from all heritages/ races considered humans": a human blood
 * ({@link #human}) keeps its marks, but its eyes never light.
 */
public final class HeritageLooks extends RenderLayer<AvatarRenderState, PlayerModel> {
	/**
	 * (0.7.490) How a heritage's marks are drawn: cutout, but a Wraith's mist is blended (its skin is painted half-clear), so
	 * it shows as a haze over the body rather than solid patches. The body under it stays as it is. (0.7.490) The Sprite's and
	 * the Faerie's gossamer wings are model parts now ({@link BeastParts}, blended there), no longer painted on the skin.
	 */
	static RenderType marksType(Identifier skin, VariantLooks.@Nullable Style style) {
		return style != null && TRANSLUCENT_MARKS.contains(style.variant()) ? RenderTypes.entityTranslucent(skin) : RenderTypes.entityCutout(skin);
	}

	/** (0.7.490) The variants whose marks are painted half-clear (the Wraith's mist): drawn blended. */
	private static final java.util.Set<HeritageVariants.Variant> TRANSLUCENT_MARKS = java.util.EnumSet.of(HeritageVariants.Variant.WRAITH);

	/**
	 * How a heritage's eyes glow. (0.7.106) {@code NIGHT}: in the dark of night only. The last three never glow but are
	 * painted (Andy's picks, 2026-12-11): {@code TINT} the iris in the eye colour, unlit (most Sylvan); {@code DEAD} pale and
	 * filmy (the Hollow, the Zombie); {@code SOCKET} dark sockets, with a faint pinprick of light at night (the Skeleton).
	 */
	enum Eyes { ALWAYS, DAY, NIGHT, STORM, NEVER, TINT, DEAD, SOCKET }

	/** The eyes {@code kind} in variant {@code style} has (null: none). */
	static @Nullable Eyes eyesOf(@Nullable Kind kind, VariantLooks.@Nullable Style style) {
		return style != null && style.eyes() != null ? style.eyes() : kind != null ? kind.eyes : null;
	}

	/** How eyes that don't glow are painted over MCA's (null: they aren't). */
	static McaEyes.@Nullable Paint stillPaint(@Nullable Eyes eyes) {
		return eyes == null ? null : switch (eyes) {
			case TINT -> McaEyes.Paint.IRIS;
			case DEAD -> McaEyes.Paint.DEAD;
			case SOCKET -> McaEyes.Paint.SOCKET;
			default -> null;
		};
	}

	/** How lit eyes are painted: the iris, or a socket's pinprick. */
	static McaEyes.Paint litPaint(@Nullable Eyes eyes) {
		return eyes == Eyes.SOCKET ? McaEyes.Paint.PINPRICK : McaEyes.Paint.IRIS;
	}

	/** Painted (unlit) eyes found on a player's own skin, by paint and colour (when MCA doesn't draw them). */
	private static final Map<String, Map<Identifier, Identifier>> STILL_BY_SKIN = new HashMap<>();

	/**
	 * Eyes that don't glow, painted over {@code state}'s face in {@code color}: MCA's eyes when MCA draws them ({@link McaEyes}),
	 * else the eyes found on the player's own skin in the paint's colour.
	 */
	static Identifier stillEyes(AvatarRenderState state, PlayerModel parent, int color, McaEyes.Paint paint, Identifier stock) {
		int flat = switch (paint) {
			case DEAD -> McaEyes.paint(0xFF9C9C9C, color, McaEyes.Paint.DEAD);
			case SOCKET -> McaEyes.SOCKET_DARK;
			default -> color | 0xFF000000;
		};
		return VampireLooks.faceEyes(state, parent, color, paint, () -> VampireLooks.glowingEyes(state.skin.body().texturePath(), flat, stock,
			"still_eyes/" + paint.name().toLowerCase(java.util.Locale.ROOT) + "_" + Integer.toHexString(flat) + "/",
			STILL_BY_SKIN.computeIfAbsent(paint + "#" + flat, k -> new HashMap<>())));
	}

	/** One heritage's look: its texture name, how many drawings to pick from (by UUID), eyes, and particle rate (0: none). */
	enum Kind {
		STONEBORN(Heritage.Kind.STONEBORN, "stoneborn", 1, 0xFFD6AAFF, Eyes.DAY, 24),
		TIDEBORN(Heritage.Kind.TIDEBORN, "tideborn", 3, 0xFF6EFAEB, Eyes.ALWAYS, 14),
		SYLVAN(Heritage.Kind.SYLVAN, "sylvan", 4, 0xFFD6F596, Eyes.TINT, 30),
		VERDANT(Heritage.Kind.VERDANT, "verdant", 1, 0, Eyes.NEVER, 0),
		FROSTBORN(Heritage.Kind.FROSTBORN, "frostborn", 1, 0xFFC8ECFF, Eyes.ALWAYS, 16),
		NIGHTBORN(Heritage.Kind.NIGHTBORN, "nightborn", 1, 0xFFECEEFF, Eyes.DAY, 12),
		EARTHLING(Heritage.Kind.EARTHLING, "earthling", 1, 0, Eyes.NEVER, 0),
		STORMBORN(Heritage.Kind.STORMBORN, "stormborn", 1, 0xFFC4E4FF, Eyes.STORM, 20),
		DAWNBORN(Heritage.Kind.DAWNBORN, "dawnborn", 1, 0xFFFFD27A, Eyes.DAY, 0),
		ENDBORN(Heritage.Kind.ENDBORN, "endborn", 1, 0xFFD69CFF, Eyes.ALWAYS, 10),
		DRAGONBLOOD(Heritage.Kind.DRAGONBLOOD, "dragonblood", 1, 0xFFFFB040, Eyes.NIGHT, 0),
		DEEPBORN(Heritage.Kind.DEEPBORN, "deepborn", 1, 0xFFB8F4EC, Eyes.ALWAYS, 40),
		// (0.7.262) the Bio-built have three drawings: their forms
		DIVINE(Heritage.Kind.DIVINE, "divine", 1, 0xFFFFF4D0, Eyes.ALWAYS, 30),
		BIOBUILT(Heritage.Kind.BIOBUILT, "biobuilt", 3, 0xFFFFB454, Eyes.ALWAYS, 0),
		RUBBERFOLK(Heritage.Kind.RUBBERFOLK, "rubberfolk", 1, 0, Eyes.NEVER, 0),
		// (0.7.490) the beastfolk's fur, ears and tail (their variants add the rest) and the Hollow's drained pallor and cold eyes
		BEASTFOLK(Heritage.Kind.BEASTFOLK, "beastfolk", 1, 0xFFFFD27A, Eyes.NIGHT, 0),
		HOLLOW(Heritage.Kind.HOLLOW, "hollow", 1, 0xFFBEEBDC, Eyes.DEAD, 0),
		// (Andy's nanite pick B6) the Swarm pass for human: no marks, no eyes; only a faint amethyst seam light under the skin
		// while their nanites are at work ({@link #mood}, textures from {@code kingdoms/tools/gen_swarm_look.py})
		SWARM(Heritage.Kind.SWARM, "swarm", 1, 0, Eyes.NEVER, 0);

		final Heritage.Kind heritage;
		final Identifier[] skin, glow;
		/** The eyes' colour (opaque ARGB), and the stock eyes texture. */
		final int eyeColor;
		final @Nullable Identifier stockEyes;
		final Eyes eyes;
		/** One particle in this many ticks (0: none). */
		final int particleEvery;
		final Map<Identifier, Identifier> eyesBySkin = new HashMap<>();

		Kind(Heritage.Kind heritage, String name, int drawings, int eyeColor, Eyes eyes, int particleEvery) {
			this.heritage = heritage;
			this.skin = new Identifier[drawings];
			this.glow = new Identifier[drawings];
			for (int i = 0; i < drawings; i++) {
				String file = drawings == 1 ? name : name + "_" + i;
				this.skin[i] = JaymosKingdoms.id("textures/entity/heritage/" + file + "_skin.png");
				this.glow[i] = JaymosKingdoms.id("textures/entity/heritage/" + file + "_glow.png");
			}
			this.eyeColor = eyeColor;
			this.stockEyes = eyes == Eyes.NEVER ? null : JaymosKingdoms.id("textures/entity/heritage/" + name + "_eyes.png");
			this.eyes = eyes;
			this.particleEvery = particleEvery;
		}

		static @Nullable Kind of(Heritage.@Nullable Kind heritage) {
			for (Kind kind : values()) {
				if (kind.heritage == heritage) {
					return kind;
				}
			}
			return null;
		}

		static @Nullable Kind of(Player player) {
			for (Kind kind : values()) {
				if (Heritage.is(player, kind.heritage)) {
					return kind;
				}
			}
			return null;
		}
	}

	/**
	 * On a player's render state: their heritage's look, which drawing, whether their eyes glow now, and the glow's tint
	 * (opaque ARGB, -1 full; 0 none: a dry Tideborn, a Sylvan who sneaks unseen). (0.7.214) {@code style}: their heritage
	 * variant's look ({@link VariantLooks}), drawn instead of the first's marks; then {@code kind} is null for a Heartlander,
	 * a Warrior-born or an Emberborn, who have no first look here.
	 */
	record Look(@Nullable Kind kind, int variant, boolean eyesLit, int glow, boolean blood, VariantLooks.@Nullable Style style) {
	}

	/** (0.7.88) A Nightborn vampire's look: its marks, its red-silver eyes at night, its blood mist. */
	private static final Identifier BLOOD_SKIN = JaymosKingdoms.id("textures/entity/heritage/nightborn_blood_skin.png");
	private static final Identifier BLOOD_GLOW = JaymosKingdoms.id("textures/entity/heritage/nightborn_blood_glow.png");
	private static final Identifier BLOOD_EYES = JaymosKingdoms.id("textures/entity/heritage/nightborn_blood_eyes.png");
	static final int BLOOD_EYE_COLOR = 0xFFFFB8C0;
	private static final Map<Identifier, Identifier> BLOOD_EYES_BY_SKIN = new HashMap<>();
	/** (0.7.646) Blood mist is Powers' blood fleck (Andy: "no redstone textures"), dust only without Powers. */
	static final int BLOOD_MIST = 0x7A0A12;

	/** (0.7.80) A sneaking Sylvan's glow, dimmed to this (opaque ARGB tint; out entirely for a Thief or with a Stealth perk). */
	static final int SYLVAN_SNEAK_GLOW = 0xFF4A4A4A;
	/**
	 * (0.7.106) A Stormborn's scars: dim like this out of a storm; in one, bright with a flicker one tick in
	 * {@code STORM_FLICKER} (in threes), dimmer to this between. A Deepborn's veins pulse from {@code DEEP_PULSE_LOW} of
	 * full and back, over {@code DEEP_PULSE_TICKS}.
	 */
	static final int STORM_CALM_GLOW = 0xFF505A64, STORM_GLOW = 0xFFB4B4B4, STORM_FLICKER = 11, DEEP_PULSE_TICKS = 60;
	static final float DEEP_PULSE_LOW = 0.35F;
	/** The Swarm's seam light: how long one slow breath of it takes (ticks), and how dim to how bright (0 to 1). */
	static final int SWARM_PULSE_TICKS = 60;
	static final float SWARM_LOW = 0.35F, SWARM_HIGH = 0.7F;

	public static final RenderStateDataKey<Look> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:heritage_look");

	// ---- Tideborn fins: flat boxes (no width), textured both sides (tools/gen_heritage_looks.py lays fins.png out)
	private static final Identifier FINS = JaymosKingdoms.id("textures/entity/heritage/fins.png");
	private static final Identifier FINS_GLOW = JaymosKingdoms.id("textures/entity/heritage/fins_glow.png");
	/** How far the ear fins and the arm fins flare out from straight back (radians). */
	static final float EAR_FLARE = 0.6F, ARM_FLARE = 0.5F;
	/** The fin sets, by drawing: a crest, ear fins, long arm fins (every set has arm fins). */
	static final boolean[] CREST = {true, false, true}, EARS = {false, true, true}, LONG_ARMS = {false, false, true};
	private static final ModelPart[] HEAD_FINS = new ModelPart[3];
	private static ModelPart rightArmFin, leftArmFin, rightArmFinLong, leftArmFinLong, rightWeb, leftWeb;
	/**
	 * (0.7.443, Havens patch 7b: "more monstrous non-humans") A Tideborn's fins this much bigger than they were, and webbing
	 * along the outer edge of each hand (arm space: the hand y 9-12).
	 */
	static final float FIN_SCALE = 1.45F, WEB_TOP = 8.5F;
	static final int WEB_HEIGHT = 4;
	/** (0.7.443) The cracks over a Stoneborn's face, neck and chest (its stones are {@link StoneLook}'s). */
	static final Identifier STONE_CRACKS = JaymosKingdoms.id("textures/entity/heritage/stoneborn_cracks.png");

	/** (0.7.262) A Divine-born's drifting light. */
	private static final ParticleOptions LIGHT_MOTE = Fx.wisp(0xFFE9A0, 0.6F);

	/** Stoneborn glints (amethyst). */
	private static final ParticleOptions AMETHYST = Fx.wisp(0xB17BEB, 0.6F);

	private HeritageLooks(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new HeritageLooks(avatar));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(HeritageLooks::tick);
	}

	/** From the living renderer's extractRenderState: a player's heritage look on their render state. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Kind kind = entity instanceof Player player ? Kind.of(player) : null;
		VariantLooks.Style style = entity instanceof Player ? VariantLooks.of(entity) : null;
		if (kind == null && style == null) {
			state.setData(KEY, null);
			return;
		}
		if (kind == null) {
			// (0.7.214) a Heartlander's, a Warrior-born's or an Emberborn's variant: its own marks and eyes, lit in full
			// ((0.7.545) Andy: no glowing eyes on any blood counted human, the Heartlander's variants included)
			boolean variantLit = style.eyes() != null && eyesLit(style.eyes(), entity) && !human(Heritage.of((Player)entity));
			state.setData(KEY, new Look(null, 0, variantLit, -1, false, style));
			return;
		}
		boolean blood = kind == Kind.NIGHTBORN && NightbornBlood.starlit(entity);
		// ((0.7.545) Andy: "remove glowing eyes from all heritages/ races considered humans" (#human); a Nightborn
		// vampire's red-silver eyes at night are the vampire's, so they stay)
		boolean lit = blood || eyesLit(kind, entity, style) && !human(kind.heritage);
		int glow = mood(kind, entity);
		int flags = entity.getAttachedOrElse(Heritage.LOOK, 0);
		if (kind == Kind.TIDEBORN) {
			// (0.7.80) a Tideborn glows under water, and at night while still wet; dry, not at all
			boolean on = entity.isUnderWater() || (flags & Heritage.LOOK_WET) != 0 && entity.level().isDarkOutside();
			glow = on ? -1 : 0;
			lit &= on;
		} else if (kind == Kind.SYLVAN && entity.isCrouching()) {
			// sneaking, a Sylvan's glow dims; a thief's goes out
			glow = (flags & Heritage.LOOK_UNSEEN) != 0 ? 0 : SYLVAN_SNEAK_GLOW;
			lit &= glow != 0;
		} else if (kind == Kind.EARTHLING) {
			// (0.7.184) only a Z Fighter's fists light up; any other Earthling just has the wraps
			glow = EarthlingSurge.surging(entity) && EarthlingSurge.shows(entity) ? -1 : 0;
		}
		// (0.7.262) a Bio-built's drawing is its form
		int drawing = kind == Kind.BIOBUILT ? BioBuilt.form(entity) : variant(entity.getUUID(), kind == Kind.TIDEBORN ? CREST.length : kind.skin.length);
		state.setData(KEY, new Look(kind, drawing, lit, glow, blood, style));
	}

	/**
	 * (0.7.184) For Jaymo's Powers' gi (Andy: "Can you add the wraps to the gi?"), read by reflection, so it takes the
	 * render state as an Object and never changes its signature: 0 when the player being drawn isn't an Earthling, 1 for
	 * the wraps alone, 2 with a Z Fighter's ki glow over them. Powers draws them on the gi itself, in its pose, since under
	 * a costume this layer draws no marks.
	 */
	public static int earthlingWraps(Object state) {
		Look look = state instanceof AvatarRenderState avatar ? avatar.getData(KEY) : null;
		if (look == null || look.kind() != Kind.EARTHLING) {
			return 0;
		}
		return look.glow() != 0 ? 2 : 1;
	}

	/** (0.7.545) The bloods that are human ({@link Faiths#human}: Heartlander, Nightborn, Earthling, Stormborn, Dawnborn): their eyes never glow. */
	static boolean human(Heritage.@Nullable Kind kind) {
		return kind != null && Faiths.human(kind);
	}

	/** Whether {@code kind}'s eyes glow on {@code entity} now (a player's or a villager's). */
	static boolean eyesLit(Kind kind, LivingEntity entity) {
		return eyesLit(kind.eyes, entity);
	}

	/** (0.7.214) The same, in variant {@code style} (its own eyes, if it has them). */
	static boolean eyesLit(Kind kind, LivingEntity entity, VariantLooks.@Nullable Style style) {
		return eyesLit(style != null && style.eyes() != null ? style.eyes() : kind.eyes, entity);
	}

	/** Whether eyes that glow {@code eyes} glow on {@code entity} now. */
	static boolean eyesLit(Eyes eyes, LivingEntity entity) {
		return switch (eyes) {
			case ALWAYS -> true;
			case DAY -> entity.level().isBrightOutside();
			case NIGHT -> entity.level().isDarkOutside();
			case STORM -> entity.level().isThundering();
			case NEVER, TINT, DEAD -> false;
			// a socket's pinprick
			case SOCKET -> entity.level().isDarkOutside();
		};
	}

	/**
	 * (0.7.106) The glow's tint that changes with the weather and the hour (players and villagers alike): a Stormborn's
	 * scars flicker in a thunderstorm and sit dim out of one, a Dragonblood's scales glow at night only, a Deepborn's veins
	 * pulse. -1 (full) for the rest.
	 */
	static int mood(Kind kind, LivingEntity entity) {
		return switch (kind) {
			case STORMBORN -> {
				if (!entity.level().isThundering()) {
					yield STORM_CALM_GLOW;
				}
				int t = (entity.tickCount + (entity.getId() * 7)) / 3;
				yield t % STORM_FLICKER == 0 ? -1 : STORM_GLOW;
			}
			case DRAGONBLOOD -> entity.level().isDarkOutside() ? -1 : 0;
			case SWARM -> {
				// faint, breathing slowly, and only while a nanite power is in use (Jaymo's Powers)
				if (!(entity instanceof Player player) || !PowersCover.nanitesAtWork(player)) {
					yield 0;
				}
				float wave = 0.5F + 0.5F * Mth.sin((entity.tickCount + entity.getId() * 11) * Mth.TWO_PI / SWARM_PULSE_TICKS);
				int g = Math.round(255 * (SWARM_LOW + (SWARM_HIGH - SWARM_LOW) * wave));
				yield 0xFF000000 | g << 16 | g << 8 | g;
			}
			case DEEPBORN -> {
				float wave = 0.5F + 0.5F * Mth.sin((entity.tickCount + entity.getId() * 13) * Mth.TWO_PI / DEEP_PULSE_TICKS);
				int g = Math.round(255 * (DEEP_PULSE_LOW + (1.0F - DEEP_PULSE_LOW) * wave));
				yield 0xFF000000 | g << 16 | g << 8 | g;
			}
			default -> -1;
		};
	}

	static int variant(UUID id, int drawings) {
		return Math.floorMod(Long.hashCode(id.getMostSignificantBits() * 17L + id.getLeastSignificantBits()), drawings);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		// the head and arms as they'll be drawn, so the fins, halo and a Bio-built's form stay on them: gone from a body that
		// lost them, at rest on a severed head (LostParts; MCA's body copies its pose and what shows from this model)
		try (LostParts.Held held = LostParts.settle(this.getParentModel(), state)) {
			this.draw(poseStack, collector, lightCoords, state);
		}
	}

	private void draw(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state) {
		Look look = state.getData(KEY);
		if (look == null || state.isInvisible || PowersCover.face(state)) {
			// (0.7.81) a mask or the symbiote's suit over it all (a costume always covers the body too)
			return;
		}
		// under a hood, a helmet or a mask no head fins (HairCover), under a costume's sleeves no arm fins
		headFinsCovered = HairCover.covered(state);
		armFinsCovered = PowersCover.body(state);
		PlayerModel model = this.getParentModel();
		// (0.7.219) a player MCA draws: on MCA's skin body, in the pose MCA gives its skin (McaLookModels)
		PlayerModel marks = model, glowing = model;
		if (McaCompat.LOADED) {
			PlayerModel mcaMarks = McaLookModels.playerMarks(model), mcaGlow = McaLookModels.playerGlow(model);
			if (mcaMarks != null && mcaGlow != null) {
				marks = mcaMarks;
				glowing = mcaGlow;
			}
		}
		Kind kind = look.kind();
		if (kind == Kind.BIOBUILT && BioForms.submit(poseStack, collector, lightCoords, state, marks, glowing, headFinsCovered, armFinsCovered)) {
			// (0.7.313) a Bio-built player is their form's body, not marks
			return;
		}
		VariantLooks.Style style = look.style();
		// (0.7.184) under a costume no marks or glow either (Andy: the Earthling's ki glow "costume clipping is back"):
		// they're drawn on the plain body's pose, the costume on MCA's, so where the cut leaves skin bare (the gi's
		// forearms) the marks slid out through its sleeves in motion
		Identifier skin = look.blood() ? BLOOD_SKIN : style != null ? style.skin() : kind.skin[look.variant()];
		Identifier glow = look.blood() ? BLOOD_GLOW : style != null ? style.glow() : kind.glow[look.variant()];
		if (!armFinsCovered) {
			collector.order(1).submitModel(marks, state, poseStack, marksType(skin, look.blood() ? null : style), lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
				state.outlineColor);
		}
		if (look.glow() != 0 && !armFinsCovered) {
			collector.order(2).submitModel(glowing, state, poseStack, RenderTypes.eyes(glow), lightCoords, OverlayTexture.NO_OVERLAY, look.glow(), null,
				state.outlineColor);
		}
		Eyes eyeKind = look.blood() ? null : eyesOf(kind, style);
		McaEyes.Paint still = stillPaint(eyeKind);
		int stillColor = style != null && style.stockEyes() != null ? style.eyeColor() : kind != null ? kind.eyeColor : 0;
		Identifier stillStock = style != null && style.stockEyes() != null ? style.stockEyes() : kind != null ? kind.stockEyes : null;
		if (still != null && stillColor != 0 && stillStock != null) {
			// (2026-12-11) eyes that don't glow, painted: a Sylvan's coloured iris, the Hollow's dead film, a Skeleton's sockets
			collector.order(1).submitModel(glowing, state, poseStack, RenderTypes.entityCutout(stillEyes(state, model, stillColor, still, stillStock)), lightCoords,
				OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		}
		if (look.eyesLit() && !look.blood() && style != null && style.stockEyes() != null) {
			// (0.7.214) a variant's own eyes
			Identifier eyes = VampireLooks.faceEyes(state, model, style.eyeColor(), litPaint(style.eyes()), () -> VampireLooks.glowingEyes(state.skin.body().texturePath(),
				style.eyeColor(), style.stockEyes(), style.eyesPrefix(), style.eyesBySkin()));
			collector.order(2).submitModel(glowing, state, poseStack, RenderTypes.eyes(eyes), lightCoords, OverlayTexture.NO_OVERLAY, look.glow(), null,
				state.outlineColor);
		} else if (look.eyesLit() && kind != null && kind.stockEyes != null) {
			Integer vampire = state.getData(VampireLooks.LOOK);
			boolean redSilver = look.blood() && vampire != null && vampire == 2;
			// (0.7.609) on a player MCA draws, MCA's own eyes lit (VampireLooks#faceEyes)
			Identifier eyes = VampireLooks.faceEyes(state, model, redSilver ? BLOOD_EYE_COLOR : kind.eyeColor, redSilver ? McaEyes.Paint.IRIS : litPaint(kind.eyes), () -> redSilver
				? VampireLooks.glowingEyes(state.skin.body().texturePath(), BLOOD_EYE_COLOR, BLOOD_EYES, "nightborn_blood_eyes/", BLOOD_EYES_BY_SKIN)
				: VampireLooks.glowingEyes(state.skin.body().texturePath(), kind.eyeColor, kind.stockEyes,
					kind.name().toLowerCase(java.util.Locale.ROOT) + "_eyes/", kind.eyesBySkin));
			collector.order(2).submitModel(glowing, state, poseStack, RenderTypes.eyes(eyes), lightCoords, OverlayTexture.NO_OVERLAY, look.glow(), null,
				state.outlineColor);
		}
		if (kind == Kind.BIOBUILT && style != null && look.variant() > 0 && !armFinsCovered) {
			// (0.7.262) a variant's marks wear their form's plates over them
			collector.order(1).submitModel(marks, state, poseStack, RenderTypes.entityCutout(PLATES_SKIN[look.variant() - 1]), lightCoords,
				OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			if (look.glow() != 0) {
				collector.order(2).submitModel(glowing, state, poseStack, RenderTypes.eyes(PLATES_GLOW[look.variant() - 1]), lightCoords,
					OverlayTexture.NO_OVERLAY, look.glow(), null, state.outlineColor);
			}
		}
		if (kind == Kind.DIVINE && style != null && (style.variant() == HeritageVariants.Variant.STARLIT || style.variant() == HeritageVariants.Variant.SERAPHIC)) {
			// (0.7.320, Andy) the Starlit and the Seraphic wear it larger, floating round the neck, blue or white
			if (marks.body.visible) {
				neckHalo(poseStack, collector, marks, state.ageInTicks,
					style.variant() == HeritageVariants.Variant.STARLIT ? STARLIT_HALO : SERAPHIC_HALO);
			}
		} else if (kind == Kind.DIVINE && !headFinsCovered && marks.head.visible) {
			halo(poseStack, collector, marks, state.ageInTicks);
		}
		if (kind == Kind.TIDEBORN) {
			finTextures(style);
			// (0.7.486) a sea-blooded look keeps only the fins its own parts leave room for (SeaParts)
			SeaParts.Fins keep = SeaParts.fins(style);
			fins(poseStack, collector, lightCoords, marks, look.variant(), look.glow() != 0, headFinsCovered || !keep.head, armFinsCovered || !keep.arms);
		}
		if (kind == Kind.STONEBORN) {
			// (0.7.443) cracks over the face and chest; the stones themselves are StoneLook's (they took the old brow's place)
			collector.order(1).submitModel(marks, state, poseStack, RenderTypes.entityCutout(STONE_CRACKS), lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
				state.outlineColor);
		}
	}

	/** (0.7.262) The Bio-built's plates laid over a variant's own marks, by form (the second, the third). */
	private static final Identifier[] PLATES_SKIN = {JaymosKingdoms.id("textures/entity/heritage/biobuilt_plates_1_skin.png"),
		JaymosKingdoms.id("textures/entity/heritage/biobuilt_plates_2_skin.png")};
	private static final Identifier[] PLATES_GLOW = {JaymosKingdoms.id("textures/entity/heritage/biobuilt_plates_1_glow.png"),
		JaymosKingdoms.id("textures/entity/heritage/biobuilt_plates_2_glow.png")};

	// ---- (0.7.262) the Divine-born's halo: a flat gold ring of four thin bars, a model part, lit like the glow
	private static final Identifier HALO = JaymosKingdoms.id("textures/entity/heritage/halo.png");
	/** How far above the top of the head it floats (model pixels), how far it bobs, and how fast (radians a tick). */
	static final float HALO_RISE = 4.0F, HALO_BOB = 0.5F, HALO_SPEED = 0.08F;
	private static ModelPart halo;

	/** The halo, made the first time it's drawn (head space: the top of the head at y -8). */
	private static ModelPart halo() {
		if (halo == null) {
			MeshDefinition mesh = new MeshDefinition();
			mesh.getRoot().addOrReplaceChild("ring", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-5.0F, 0.0F, -5.0F, 10.0F, 0.0F, 1.0F)
				.texOffs(0, 2).addBox(-5.0F, 0.0F, 4.0F, 10.0F, 0.0F, 1.0F)
				.texOffs(0, 4).addBox(-5.0F, 0.0F, -4.0F, 1.0F, 0.0F, 8.0F)
				.texOffs(0, 14).addBox(4.0F, 0.0F, -4.0F, 1.0F, 0.0F, 8.0F), PartPose.ZERO);
			halo = LayerDefinition.create(mesh, 32, 32).bakeRoot();
		}
		return halo;
	}

	static void halo(PoseStack poseStack, SubmitNodeCollector collector, net.minecraft.client.model.HumanoidModel<?> model, float age) {
		poseStack.pushPose();
		model.head.translateAndRotate(poseStack);
		poseStack.translate(0.0F, (-8.0F - HALO_RISE + Mth.sin(age * HALO_SPEED) * HALO_BOB) / 16.0F, 0.0F);
		collector.order(2).submitModelPart(halo(), poseStack, RenderTypes.eyes(HALO), 0xF000F0,
			OverlayTexture.NO_OVERLAY, null, -1);
		poseStack.popPose();
	}

	/**
	 * (0.7.320, Andy, after the angels of the old shows) The neck halo: a ring floating round the neck, this much larger than
	 * the head's, its middle this high over the shoulders (model pixels), tipped back by this much (degrees: high behind the
	 * head, low over the chest), bobbing this much; pale blue for the Starlit, white for the Seraphic.
	 */
	static final float NECK_HALO_SCALE = 1.4F, NECK_HALO_RISE = 1.5F, NECK_HALO_TILT = 20.0F, NECK_HALO_BOB = 0.6F;
	static final int STARLIT_HALO = 0xFF8ED6FF, SERAPHIC_HALO = 0xFFFFFFFF;
	private static final Identifier HALO_WHITE = JaymosKingdoms.id("textures/entity/heritage/halo_white.png");

	/** (0.7.320) The halo floating round the neck (body space: the top of the body at y 0). */
	static void neckHalo(PoseStack poseStack, SubmitNodeCollector collector, net.minecraft.client.model.HumanoidModel<?> model, float age,
		int color) {
		poseStack.pushPose();
		model.body.translateAndRotate(poseStack);
		poseStack.translate(0.0F, (-NECK_HALO_RISE + Mth.sin(age * HALO_SPEED) * NECK_HALO_BOB) / 16.0F, 0.0F);
		poseStack.rotateDegrees(com.mojang.math.Axis.XP, NECK_HALO_TILT);
		poseStack.scale(NECK_HALO_SCALE, 1.0F, NECK_HALO_SCALE);
		collector.order(2).submitModelPart(halo(), poseStack, RenderTypes.eyes(HALO_WHITE), 0xF000F0,
			OverlayTexture.NO_OVERLAY, null, color);
		poseStack.popPose();
	}

	/** (0.7.214) The fins' textures for the Tideborn being drawn: a variant's own, or the first look's. */
	private static Identifier finsNow = FINS, finsGlowNow = FINS_GLOW;

	static void finTextures(VariantLooks.@Nullable Style style) {
		finsNow = style != null && style.fins() != null ? style.fins() : FINS;
		finsGlowNow = style != null && style.finsGlow() != null ? style.finsGlow() : FINS_GLOW;
	}

	/** (0.7.81) What Jaymo's Powers covers on the player being drawn (set in submit, read by fins). */
	private static boolean headFinsCovered, armFinsCovered;

	/** A Tideborn's fins: on the head (crest, ear fins) and the backs of the forearms. */
	static void fins(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, net.minecraft.client.model.HumanoidModel<?> model, int set,
		boolean glow, boolean headCovered, boolean armsCovered) {
		headFinsCovered = headCovered;
		armFinsCovered = armsCovered;
		fins(poseStack, collector, lightCoords, model, set, glow);
	}

	private static void fins(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, net.minecraft.client.model.HumanoidModel<?> model, int set, boolean glow) {
		if (model.head.visible && !headFinsCovered) {
			poseStack.pushPose();
			model.head.translateAndRotate(poseStack);
			fin(poseStack, collector, lightCoords, glow, headFins(set));
			poseStack.popPose();
		}
		bakeArmFins();
		if (model.rightArm.visible && !armFinsCovered) {
			poseStack.pushPose();
			model.rightArm.translateAndRotate(poseStack);
			fin(poseStack, collector, lightCoords, glow, LONG_ARMS[set] ? rightArmFinLong : rightArmFin);
			fin(poseStack, collector, lightCoords, glow, rightWeb);
			poseStack.popPose();
		}
		if (model.leftArm.visible && !armFinsCovered) {
			poseStack.pushPose();
			model.leftArm.translateAndRotate(poseStack);
			fin(poseStack, collector, lightCoords, glow, LONG_ARMS[set] ? leftArmFinLong : leftArmFin);
			fin(poseStack, collector, lightCoords, glow, leftWeb);
			poseStack.popPose();
		}
	}

	private static void fin(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, boolean glow, ModelPart part) {
		collector.order(1).submitModelPart(part, poseStack, RenderTypes.entityCutout(finsNow), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
		if (glow) {
			collector.order(2).submitModelPart(part, poseStack, RenderTypes.eyes(finsGlowNow), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
		}
	}

	/** Fin set {@code set}'s head fins, made the first time they're drawn (head space: the top of the head at y -8). */
	private static ModelPart headFins(int set) {
		if (HEAD_FINS[set] == null) {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			if (CREST[set]) { // down the middle of the head, front to back
				root.addOrReplaceChild("crest", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -4.0F, -3.0F, 0.0F, 4.0F, 6.0F),
					PartPose.offset(0.0F, -8.0F, 0.0F));
			}
			if (EARS[set]) { // from the sides of the head behind the eyes, swept back and out
				for (int side = -1; side <= 1; side += 2) {
					root.addOrReplaceChild(side < 0 ? "right_ear" : "left_ear",
						CubeListBuilder.create().texOffs(0, 12).addBox(0.0F, 0.0F, 0.0F, 0.0F, 5.0F, 4.0F),
						PartPose.offsetAndRotation(side * 4.0F, -6.0F, -1.0F, 0.0F, side * EAR_FLARE, 0.0F));
				}
			}
			HEAD_FINS[set] = bigger(LayerDefinition.create(mesh, 32, 32).bakeRoot());
		}
		return HEAD_FINS[set];
	}

	/** The arm fins (arm space: the shoulder pivot; the forearm is y 3-10, its back z 2). */
	private static void bakeArmFins() {
		if (rightArmFin != null) {
			return;
		}
		rightArmFin = armFin(-1, 16, 12, 6, 3.0F);
		leftArmFin = armFin(1, 16, 12, 6, 3.0F);
		rightArmFinLong = armFin(-1, 24, 0, 8, 1.0F);
		leftArmFinLong = armFin(1, 24, 0, 8, 1.0F);
		rightWeb = web(-1);
		leftWeb = web(1);
	}

	private static ModelPart armFin(int side, int u, int v, int height, float top) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("fin", CubeListBuilder.create().texOffs(u, v).addBox(0.0F, 0.0F, 0.0F, 0.0F, height, 3.0F),
			PartPose.offsetAndRotation(side * 1.0F, top, 2.0F, 0.0F, side * ARM_FLARE, 0.0F));
		return bigger(LayerDefinition.create(mesh, 32, 32).bakeRoot());
	}

	/** (0.7.443) Webbing down the outer edge of a hand, from the fin sheet. */
	private static ModelPart web(int side) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("web", CubeListBuilder.create().texOffs(16, 12).addBox(0.0F, 0.0F, -1.5F, 0.0F, WEB_HEIGHT, 3.0F),
			PartPose.offsetAndRotation(side * 3.2F, WEB_TOP, 0.0F, 0.0F, 0.0F, side * 0.2F));
		return LayerDefinition.create(mesh, 32, 32).bakeRoot();
	}

	/** (0.7.443) Every fin of {@code root} drawn {@link #FIN_SCALE} bigger, each about its own root. */
	private static ModelPart bigger(ModelPart root) {
		root.getAllParts().forEach(p -> {
			if (p != root) {
				p.xScale = FIN_SCALE;
				p.yScale = FIN_SCALE;
				p.zScale = FIN_SCALE;
			}
		});
		return root;
	}

	/** Every client tick: now and then a particle off a hand (whatever each heritage has). */
	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		for (AbstractClientPlayer player : level.players()) {
			Kind kind = Kind.of(player);
			RandomSource random = player.getRandom();
			VariantLooks.Style style = VariantLooks.of(player);
			if (style != null) {
				// (0.7.214) a variant's own particle instead
				if (!player.isInvisible() && !player.isSpectator() && !(player == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson())
					&& VariantLooks.particleNow(style, player, random)) {
					VariantLooks.particle(level, player, style, random);
				}
				continue;
			}
			if (kind == null || kind.particleEvery == 0 || random.nextInt(kind.particleEvery) != 0 || player.isInvisible() || player.isSpectator()
				|| player == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson()) {
				continue;
			}
			particle(level, player, kind, random, (player.getAttachedOrElse(Heritage.LOOK, 0) & Heritage.LOOK_WET) != 0);
		}
	}

	/** One of {@code kind}'s particles off {@code player}'s hand (a villager's too, {@link VillagerLooks}); {@code wet}: a Tideborn still wet. */
	static void particle(ClientLevel level, LivingEntity player, Kind kind, RandomSource random, boolean wet) {
		{
			// a hand hangs at the side, a little below the waist
			float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
			double side = (random.nextBoolean() ? 1.0 : -1.0) * player.getBbWidth() * 0.6;
			double x = player.getX() - Mth.cos(yaw) * side, z = player.getZ() - Mth.sin(yaw) * side;
			double y = player.getY() + player.getBbHeight() * 0.4;
			switch (kind) {
				case STONEBORN -> level.addParticle(AMETHYST, x, y, z, 0.0, 0.01, 0.0);
				case TIDEBORN -> {
					// bubbles under water; on land, drips only while still wet (0.7.80)
					boolean under = player.isUnderWater();
					if (under || wet) {
						ParticleOptions drop = under ? ParticleTypes.BUBBLE : ParticleTypes.DRIPPING_WATER;
						level.addParticle(drop, x, y, z, 0.0, under ? 0.08 : 0.0, 0.0);
					}
				}
				case SYLVAN -> {
					if (!player.isCrouching()) {
						level.addParticle(ParticleTypes.FIREFLY, player.getX() + (random.nextDouble() - 0.5) * 2.0,
					player.getY() + random.nextDouble() * 2.0, player.getZ() + (random.nextDouble() - 0.5) * 2.0, 0.0, 0.0, 0.0);
					}
				}
				case FROSTBORN -> level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, 0.0, -0.02, 0.0);
				case STORMBORN -> {
					if (level.isThundering()) {
						level.addParticle(Fx.CRACKLE, x, y, z, 0.0, 0.05, 0.0);
					}
				}
				case ENDBORN -> {
					if (level.isDarkOutside() && !player.isInWaterOrRain()) {
						level.addParticle(Fx.VOID, x, y, z, (random.nextDouble() - 0.5) * 0.5, -random.nextDouble() * 0.3, (random.nextDouble() - 0.5) * 0.5);
					}
				}
				case DEEPBORN -> {
					if (level.getMaxLocalRawBrightness(player.blockPosition()) <= 7) {
						level.addParticle(ParticleTypes.SCULK_CHARGE_POP, x, y, z, 0.0, 0.02, 0.0);
					}
				}
				case DIVINE -> level.addParticle(LIGHT_MOTE, player.getX() + (random.nextDouble() - 0.5) * 1.0, player.getY() + random.nextDouble() * player.getBbHeight(),
					player.getZ() + (random.nextDouble() - 0.5) * 1.0, 0.0, 0.02, 0.0);
				case NIGHTBORN -> {
					if (level.isDarkOutside()) {
						// (0.7.88) a Nightborn vampire's wisps are blood mist
						level.addParticle(NightbornBlood.starlit(player) ? com.jaymoskingdoms.PowersCompat.blood(BLOOD_MIST, 0.9F) : ParticleTypes.SMOKE, x, y, z, 0.0, 0.02, 0.0);
					}
				}
				default -> {
				}
			}
		}
	}
}
