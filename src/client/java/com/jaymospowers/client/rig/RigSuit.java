package com.jaymospowers.client.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.EmfCompat;
import com.jaymospowers.rig.Rig;
import org.jspecify.annotations.Nullable;
import com.jaymospowers.rig.RigUnibeam;
import com.jaymospowers.rig.RigMoves;
import com.jaymospowers.rig.RigCall;
import com.jaymospowers.rig.RigFinish;
import com.jaymospowers.rig.RigFrame;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

/**
 * (0.11.104) The worn Rig, drawn as a layered model of its own over the player (Andy: "it clips a bit currently with fresh
 * anims, and it should materialize on the user, peice by peice, one large component unfolding and mechanically
 * interlocking onto the user. also make a more layered rig, add depth and detail"):
 * <ul>
 * <li><b>Layers.</b> An under-suit with glowing seams, main plates over it, raised trim on their edges, vents, the spine
 * unit on the back, pistons at the elbows and knees, a lit chest core and visor ({@link RigSuitMesh} and its textures,
 * {@code tools/gen_rig.py}), with a glow pass over the lit pixels. The vanilla armour layers stay for armour stands and
 * mobs; on players the Rig's pieces are taken off the render state ({@link #extract}, after hidden armour and costumes
 * have had their say) and drawn here instead.</li>
 * <li><b>On the body, whatever moves it.</b> Like the costume: each frame the model re-runs the wearer's model and copies
 * its head, body and limbs, and when Entity Model Features (Fresh Animations) has animated the body, the pose it gave it
 * ({@link #keep}); our own poses are laid on it like on any player model.</li>
 * <li><b>Assembly.</b> Each piece builds itself on when it's put on (by hand or by a suit call), plate by plate, each
 * plate swinging or sliding in from where it was folded and locking with an overshoot and a clunk (and a sound): the
 * Core's spine unit lands on the back and unfolds its wings, the under-suit spreads from it, the chest's halves swing
 * round from the back and meet, the reactor slots in, then the abdomen, shoulders and upper arms; the Arms close the hip
 * harness and fit the thighs, gauntlets and joints; the Thrusters raise the shins and clamp the boots; the Helm comes
 * last, its faceplate swinging down. Taken off (or parked), it all comes apart the same way, backwards and quicker.
 * Players already wearing it when they come into view are shown whole.</li>
 * </ul>
 */
public final class RigSuit {
	/** Coming off plays the build backwards this much faster. */
	static final float REVERSE_SPEED = 1.6F;
	/** How far a plate overshoots its lock before settling back (the back-out easing's strength). */
	static final float OVERSHOOT = 1.9F;
	/** The clunk as a plate locks: how long (ticks), how much it swells, and how far it's driven home (pixels). */
	static final float CLUNK_TICKS = 3.0F, CLUNK_SCALE = 0.05F, CLUNK_DROP = 0.3F;
	/** Heavy plates (the spine unit, the reactor, the faceplate...) clunk this much harder. */
	static final float HEAVY_CLUNK = 1.8F;
	/** The arm plates are narrowed this much over a slim arm. */
	static final float SLIM_ARM = 0.8F;
	/** A poured plate's size as it leaves the chest (it grows to full on its way to its place). */
	static final float POUR_SPECK = 0.12F;
	/** The suit's lights come up as the reactor locks in: from this tick of the Core's build, over this long. */
	static final float BOOT_AT = 20.0F, BOOT_TICKS = 10.0F;
	/** Lock sounds: volumes, and how many a player's suit may make in one tick; heard within this range (blocks). */
	static final float LOCK_VOLUME = 0.35F, HEAVY_VOLUME = 0.3F, UNLOCK_VOLUME = 0.2F;
	static final int SOUNDS_PER_TICK = 2;
	static final double SOUND_RANGE = 32.0;
	/** A backpack hangs this much further off the back over the spine unit (pixels; the armour's own gap included). */
	public static final float BACKPACK_CLEARANCE = 2.2F;

	/** Per piece (Rig.Piece's ordinal): how far into its build it is (ticks), or -1 when it isn't drawn. Null: no Rig. */
	static final RenderStateDataKey<float[]> AGES = RenderStateDataKey.create(() -> "jaymospowers:rig_suit");
	/** The body's pose as EMF animated it (root, head, body, arms, legs), for the suit drawn over it. */
	static final RenderStateDataKey<PartPose[]> BODY = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_body");
	/** The model the player renderer drew this player with (MCA swaps it per player). */
	static final RenderStateDataKey<PlayerModel> PARENT = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_parent");
	/** (0.11.107) How far the shoulder launcher's pods are raised (0-1; firing, {@link RigPose#pods}). */
	static final RenderStateDataKey<Float> POD = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_pod");
	/** The pods: how far they rise (pixels) and tip back (radians) when raised. */
	static final float POD_RISE = 1.4F, POD_TIP = 0.5F;
	/** (0.11.110) How far the faceplate is raised (0-1; RigHelm#FACE_UP), and how far it swings up (radians), per tick. */
	static final RenderStateDataKey<Float> FACE = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_face");
	static final float FACE_LIFT = 1.45F, FACE_EASE = 0.25F;
	/** (0.12.2) Each piece's dye from the Rig Forge (rgb), or -1 for bare metal; null when none is dyed. */
	static final RenderStateDataKey<int[]> COLORS = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_colors");
	/**
	 * A move's light on the suit: {the piece that charges ({@link Rig.Piece} ordinal), how bright its lights burn over
	 * their own (0-1), the white flash as it lets go (0-1), 1 if the flash takes the whole suit}; null with no move on.
	 */
	static final RenderStateDataKey<float[]> CHARGE = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_charge");
	/** The flash as a shot leaves: ticks it lasts, and how bright the palm blast's and the punch's are beside the Unibeam's full one. */
	static final float FLASH_TICKS = 2.0F, PALM_FLASH = 0.55F;
	/** First person: a build age at which every plate is on and settled, how far a firing gauntlet kicks back (model units) and how long the kick takes (ticks). */
	static final float HAND_AGE = 10000.0F, HAND_KICK = 0.12F, HAND_KICK_TICKS = 5.0F;
	/** The glow pass's colour (its lights coming up). */
	static final RenderStateDataKey<Integer> GLOW = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_glow");

	/** The frame this suit was built as ({@link RigFrame} ordinal), its trim paint (rgb, -1 for none), and whether its plates are flying in (a suit call). */
	static final RenderStateDataKey<Integer> FRAME = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_frame");
	static final RenderStateDataKey<Integer> TRIM = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_trim");
	/** The second colour (the under-suit and the second plates) and the lights' colour (rgb), when the Forge has set them; null keeps the frame's own. */
	static final RenderStateDataKey<Integer> UNDER = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_under");
	static final RenderStateDataKey<Integer> LIGHTS = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_lights");
	static final RenderStateDataKey<Integer> FINISH = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_finish");
	static final RenderStateDataKey<Boolean> FLY = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_fly");
	/** Which suit-up the plates fly in as ({@link com.jaymospowers.rig.RigSuitUp}'s styles; 0 for the plain call). */
	static final RenderStateDataKey<Integer> STYLE = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_style");
	/**
	 * The pieces the nanite suit pours (by Rig.Piece's ordinal, one bit each) and the armour slots they stand in for
	 * (SuitRules' bits), so the suit's flat nanite armour leaves those slots to the plates.
	 */
	public static final RenderStateDataKey<int[]> POURED = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_poured");
	/** The suit's look (Looks, packed), when every plate shown is the nanite suit's: its chest light, eyes and pattern are painted on ({@link RigNanoSheets}). */
	private static final RenderStateDataKey<Integer> NANO_LOOK = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_nano_look");

	/**
	 * (Andy 2026-12-10, "the nanite suit clips with the bandages when you crouch and move") The armour slots (SuitRules'
	 * bits) the Rig's plates are drawn over this frame, worn or poured by the nanite suit: its pieces leave the render
	 * state's equipment ({@link #extract}), so what hides under armour asks here too ({@code DressingsLayer}).
	 */
	public static int drawnSlots(net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState state) {
		float[] ages = state.getData(AGES);
		if (ages == null) {
			return 0;
		}
		int slots = 0;
		for (int i = 0; i < ages.length && i < PIECES.length; i++) {
			if (ages[i] >= 0.0F) {
				slots |= com.jaymospowers.power.nanite.form.SuitRules.bit(PIECES[i].slot);
			}
		}
		return slots;
	}

	/** The armour slots (SuitRules' bits) drawn as poured plates this frame. */
	public static int pouredSlots(net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState state) {
		int[] poured = state.getData(POURED);
		return poured == null ? 0 : poured[1];
	}
	/**
	 * The Octo Core hidden with the inventory's eye button: its plates come off as they do when it's taken off, but its
	 * reactor stays on the chest, lit, and the arms are mounted on it (Andy: "the reactor core stays visible drawn and the
	 * arms should extend from that too").
	 */
	static final RenderStateDataKey<Boolean> REACTOR = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_reactor");
	/** The reactor is on over a chestplate (RigOctoClient.overArmour): it stands out over the chestplate's front. */
	static final RenderStateDataKey<Boolean> OVER = RenderStateDataKey.create(() -> "jaymospowers:rig_suit_over");
	/** How far it stands out then (pixels; armour is 1 out). */
	static final float REACTOR_OVER = 1.0F;
	/** The reactor's plate (RigSuitMesh.PLATES). */
	private static final int REACTOR_PLATE = plate("core");

	private static int plate(String name) {
		for (int i = 0; i < RigSuitMesh.PLATES.length; i++) {
			if (RigSuitMesh.PLATES[i][1].equals(name)) {
				return i;
			}
		}
		return -1;
	}
	/** A called suit: how far (pixels) each plate starts from its place, how high above, and how much it tumbles on the way. */
	static final float FLY_SPREAD = 110.0F, FLY_HEIGHT = 70.0F, FLY_TUMBLE = 4.0F;
	/** The shortest a plate's flight takes (ticks). */
	static final float MIN_FLIGHT = 6.0F;
	/** The wrap ({@link com.jaymospowers.rig.RigSuitUp#WRAP}): its style, and the share of a plate's flight spent closing on the body before it swings shut. */
	static final int WRAP = com.jaymospowers.rig.RigSuitUp.WRAP;
	static final float WRAP_APPROACH = 0.6F, WRAP_FADE = 0.12F;
	/** The suit-down ({@link com.jaymospowers.rig.RigSuitUp#DOWN}): the wrap backwards. */
	static final int DOWN = com.jaymospowers.rig.RigSuitUp.DOWN;

	/** The suit texture and its glow pass for each frame ({@link RigFrame} order), and the trim plates alone. */
	static final Identifier[] TEXTURES = {JaymosPowers.id("textures/entity/rig/suit.png"), JaymosPowers.id("textures/entity/rig/suit_scrap.png"),
		JaymosPowers.id("textures/entity/rig/suit_shade.png"), JaymosPowers.id("textures/entity/rig/suit_siege.png"),
		JaymosPowers.id("textures/entity/rig/suit_hail.png"), JaymosPowers.id("textures/entity/rig/suit_tinker.png"),
		JaymosPowers.id("textures/entity/rig/suit_woven.png")};
	static final Identifier[] GLOW_TEXTURES = {JaymosPowers.id("textures/entity/rig/suit_glow.png"), JaymosPowers.id("textures/entity/rig/suit_glow_scrap.png"),
		JaymosPowers.id("textures/entity/rig/suit_glow_shade.png"), JaymosPowers.id("textures/entity/rig/suit_glow_siege.png"),
		JaymosPowers.id("textures/entity/rig/suit_glow_hail.png"), JaymosPowers.id("textures/entity/rig/suit_glow_tinker.png"),
		JaymosPowers.id("textures/entity/rig/suit_glow_woven.png")};
	/** A finish's painted layer ({@link RigFinish}'s order; none for the first), and which of them are drawn lit. */
	static final Identifier[] FINISH_TEXTURES = {null, JaymosPowers.id("textures/entity/rig/finish_deepwalker.png"),
		JaymosPowers.id("textures/entity/rig/finish_skybreaker.png"), JaymosPowers.id("textures/entity/rig/finish_last_stand.png"),
		JaymosPowers.id("textures/entity/rig/finish_gatekeeper.png")};
	static final boolean[] FINISH_LIT = {false, true, false, false, false};
	/** The Gatekeeper's finish covers the whole suit, so it has its own lights, in greys for the lights' colour to tint (white, unless the Forge gave it others). */
	static final Identifier KEEPER_LIGHTS = JaymosPowers.id("textures/entity/rig/finish_gatekeeper_lights.png");
	/** The order its lights are drawn in: over the finish, which is over the second colour. */
	private static final int LIGHTS_OVER = 3;
	static final Identifier TRIM_TEXTURE = JaymosPowers.id("textures/entity/rig/suit_trim.png");
	/**
	 * The paintable sheets ({@code tools/gen_rig_paint.py}): each frame's plates in light greys for a plates paint to tint
	 * (so a paint shows as itself, not darkened by the gunmetal), the second colour's pixels alone (the under-suit and the second
	 * plates), and every light in white.
	 */
	static final Identifier[] PAINT_TEXTURES = {JaymosPowers.id("textures/entity/rig/suit_paint.png"), JaymosPowers.id("textures/entity/rig/suit_paint_scrap.png"),
		JaymosPowers.id("textures/entity/rig/suit_paint_shade.png"), JaymosPowers.id("textures/entity/rig/suit_paint_siege.png"),
		JaymosPowers.id("textures/entity/rig/suit_paint_hail.png"), JaymosPowers.id("textures/entity/rig/suit_paint_tinker.png"),
		JaymosPowers.id("textures/entity/rig/suit_paint_woven.png")};
	static final Identifier UNDER_TEXTURE = JaymosPowers.id("textures/entity/rig/suit_under.png");
	static final Identifier LIGHTS_TEXTURE = JaymosPowers.id("textures/entity/rig/suit_lights.png");
	static final Identifier TEXTURE = TEXTURES[0];
	static final Identifier GLOW_TEXTURE = GLOW_TEXTURES[0];
	/** Narrower than this (pixels), an arm is a slim one. */
	private static final float SLIM_BELOW = 3.5F;
	private static final RandomSource ANY = RandomSource.create();
	private static final Rig.Piece[] PIECES = Rig.Piece.values();

	/** Every player's pieces, by entity id. */
	private static final Map<Integer, Track> TRACKS = new HashMap<>();

	private RigSuit() {
	}

	static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new Layer(avatar));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(RigSuit::tick);
	}

	/** One player's pieces: whether each is worn, and how far its build had got when that last changed. */
	private static final class Track {
		final boolean[] worn = new boolean[PIECES.length];
		final float[] base = new float[PIECES.length];
		final double[] mark = new double[PIECES.length];
		/** Whether each worn piece was drawn last frame (not hidden, nor under a costume or a form). */
		final boolean[] shown = new boolean[PIECES.length];
		/** Each piece's build at the last sound check. */
		final float[] heard = new float[PIECES.length];
		/**
		 * Whether each piece is (or, coming off, was) the nanite suit's, poured out of the body rather than a Rig item's
		 * (Andy's nanite pick D1): it builds the same plates, flowing out from the chest, in the suit's own colours.
		 */
		final boolean[] nano = new boolean[PIECES.length];

		/** How far into its build a piece is at {@code time} (game ticks): growing while worn, shrinking once it's off. */
		float age(int piece, double time) {
			float dt = (float)(time - this.mark[piece]);
			return this.worn[piece] ? Math.min(this.base[piece] + dt, done(piece)) : this.base[piece] - dt * REVERSE_SPEED;
		}
	}

	/** A piece's build is over (its last plate locked and settled). */
	private static float done(int piece) {
		return RigSuitMesh.SPAN[piece] + CLUNK_TICKS;
	}

	/** The player's track, brought up to date with what they wear now. */
	private static Track track(Player player, long now) {
		Track track = TRACKS.get(player.getId());
		if (track == null) {
			// first seen: as it is, nothing building
			track = new Track();
			for (int i = 0; i < PIECES.length; i++) {
				track.worn[i] = on(player, PIECES[i]);
				track.nano[i] = track.worn[i] && poured(player, PIECES[i]);
				track.base[i] = track.worn[i] ? done(i) : -1.0F;
				track.mark[i] = now;
				track.heard[i] = track.base[i];
				track.shown[i] = true;
			}
			TRACKS.put(player.getId(), track);
			return track;
		}
		for (int i = 0; i < PIECES.length; i++) {
			boolean worn = on(player, PIECES[i]);
			if (worn) {
				// (kept as it was while it comes off, so it pours back in, in its own colours)
				track.nano[i] = poured(player, PIECES[i]);
			}
			if (worn != track.worn[i]) {
				// turn round from wherever it had got to
				track.base[i] = Mth.clamp(track.age(i, now), 0.0F, done(i));
				track.mark[i] = now;
				track.worn[i] = worn;
			}
		}
		return track;
	}

	/**
	 * Whether a piece is on the body: worn and not hidden with the inventory's eye button. Hiding one takes its plates off
	 * as taking it off does, running its build backwards with every hiss (Andy: "retract like the suit removal animation
	 * when players choose to hide it"); showing it again builds it back on.
	 */
	private static boolean on(Player player, Rig.Piece piece) {
		return Rig.wears(player, piece) && !com.jaymospowers.core.HiddenArmor.hidden(player, piece.slot) || poured(player, piece);
	}

	/**
	 * The nanite suit is up and builds this piece's slot (left empty of real armour, see SuitRules.built): its plates pour
	 * out of the body as the Rig's layered plates (Andy's nanite pick D1), drawn here in place of the suit's flat armour
	 * (NaniteArmor skips what {@link #POURED} names). Wild nanites never pour them: they dress a host in their own black,
	 * veined suit (WildSuitLook), and these would cover it.
	 */
	private static boolean poured(Player player, Rig.Piece piece) {
		if (Rig.wears(player, piece) || !com.jaymospowers.power.nanite.form.NanoAttachments.get(player).suited()
			|| com.jaymospowers.power.nanite.wild.WildNanites.wild(player)
			// (one of the suit's flat styles picked: NaniteArmor draws those)
			|| com.jaymospowers.power.nanite.form.Looks.style(com.jaymospowers.power.nanite.form.Looks.of(player)) != com.jaymospowers.power.nanite.form.Looks.LAYERED) {
			return false;
		}
		return (com.jaymospowers.power.nanite.form.SuitRules.built(player) & com.jaymospowers.power.nanite.form.SuitRules.bit(piece.slot)) != 0;
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			TRACKS.clear();
			FACES.clear();
			RigNanoSheets.clear();
			return;
		}
		long now = level.getGameTime();
		Set<Integer> seen = new HashSet<>();
		for (AbstractClientPlayer player : level.players()) {
			seen.add(player.getId());
			sounds(minecraft, level, player, track(player, now), now);
		}
		TRACKS.keySet().retainAll(seen);
		FACES.keySet().retainAll(seen);
	}

	/** A clunk as each plate locks on (a hiss as it lets go), for players near enough to hear it. */
	private static void sounds(Minecraft minecraft, ClientLevel level, AbstractClientPlayer player, Track track, long now) {
		LocalPlayer me = minecraft.player;
		boolean near = me != null && me.distanceToSqr(player) < SOUND_RANGE * SOUND_RANGE;
		int played = 0;
		for (int piece = 0; piece < PIECES.length; piece++) {
			float age = track.age(piece, now);
			float was = track.heard[piece];
			track.heard[piece] = age;
			if (!near || age == was || !track.shown[piece] || player.isInvisible()) {
				continue;
			}
			for (int i = 0; i < RigSuitMesh.PLATES.length && played < SOUNDS_PER_TICK; i++) {
				if (RigSuitMesh.PIECE[i] != piece) {
					continue;
				}
				float lock = RigSuitMesh.TIME[i][0] + RigSuitMesh.TIME[i][1];
				boolean locked = was < lock && age >= lock;
				boolean released = was >= lock && age < lock;
				if (!locked && !released) {
					continue;
				}
				double y = player.getY() + switch (RigSuitMesh.PLATES[i][0]) {
					case "head" -> 1.7;
					case "right_leg", "left_leg" -> 0.4;
					default -> 1.1;
				};
				float pitch = 1.2F + level.getRandom().nextFloat() * 0.3F;
				if (locked && track.nano[piece]) {
					// a poured plate settles with a soft crystal tick, no piston
					level.playLocalSound(player.getX(), y, player.getZ(), SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, LOCK_VOLUME * 0.6F, pitch, false);
				} else if (track.nano[piece]) {
					level.playLocalSound(player.getX(), y, player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, UNLOCK_VOLUME, pitch, false);
				} else if (locked) {
					level.playLocalSound(player.getX(), y, player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, LOCK_VOLUME, pitch, false);
					if (RigSuitMesh.HEAVY[i]) {
						level.playLocalSound(player.getX(), y, player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, HEAVY_VOLUME, pitch + 0.3F, false);
					}
				} else {
					level.playLocalSound(player.getX(), y, player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, UNLOCK_VOLUME, pitch + 0.6F, false);
				}
				played++;
			}
		}
	}

	/**
	 * From the avatar renderer's extractRenderState, after hidden armour, costumes and forms have taken what they hide off
	 * the state: the Rig's pieces still on it come off it (the vanilla armour layer would draw them) and onto the suit.
	 */
	/** The Forge screen's preview: while {@code run} extracts the local player's render state, they wear the whole suit in this frame and paint (-1: bare). */
	static void withPreview(RigFrame frame, int plates, int trim, int under, int lights, int finish, Runnable run) {
		previewFinish = finish;
		previewFrame = frame;
		previewPlates = plates;
		previewTrim = trim;
		previewUnder = under;
		previewLights = lights;
		try {
			run.run();
		} finally {
			previewFrame = null;
		}
	}

	private static @org.jspecify.annotations.Nullable RigFrame previewFrame;
	private static int previewPlates, previewTrim, previewUnder, previewLights, previewFinish;
	/** A piece this old (ticks) is fully on. */
	private static final float PREVIEW_AGE = 10000.0F;

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		state.setData(AGES, null);
		state.setData(FRAME, null);
		state.setData(TRIM, null);
		state.setData(UNDER, null);
		state.setData(LIGHTS, null);
		state.setData(FINISH, null);
		state.setData(FLY, null);
		state.setData(STYLE, null);
		state.setData(REACTOR, null);
		state.setData(OVER, null);
		state.setData(BODY, null);
		state.setData(PARENT, null);
		state.setData(RigBackClient.BACK, null);
		state.setData(RigOctoClient.ARMS, null);
		state.setData(POURED, null);
		state.setData(NANO_LOOK, null);
		if (!(entity instanceof Player player)) {
			return;
		}
		long now = player.level().getGameTime();
		Track track = track(player, now);
		double time = now + partialTicks;
		float[] ages = null;
		int[] colors = null;
		RigFrame frame = null;
		int trim = -1, under = -1, lights = -1, finish = RigFinish.NONE;
		int poured = 0, slots = 0;
		for (int i = 0; i < PIECES.length; i++) {
			Rig.Piece piece = PIECES[i];
			boolean onState = piece.item() != null && equipment(state, piece).is(piece.item());
			// hidden with the eye button (it's left the state's equipment): its paint still colours the plates coming off
			boolean hiddenWorn = !onState && piece.item() != null && Rig.wears(player, piece)
				&& com.jaymospowers.core.HiddenArmor.hidden(player, piece.slot);
			if (onState || hiddenWorn) {
				ItemStack stack = onState ? equipment(state, piece) : player.getItemBySlot(piece.slot);
				if (frame == null || piece == Rig.Piece.CORE) {
					frame = RigFrame.of(stack);
				}
				if (finish == RigFinish.NONE || piece == Rig.Piece.CORE) {
					finish = Math.max(finish, RigFinish.of(stack));
				}
				Integer painted = stack.get(Rig.TRIM);
				if (painted != null && (trim < 0 || piece == Rig.Piece.CORE)) {
					trim = painted & 0xFFFFFF;
				}
				Integer weave = stack.get(Rig.UNDER);
				if (weave != null && (under < 0 || piece == Rig.Piece.CORE)) {
					under = weave & 0xFFFFFF;
				}
				Integer lit = stack.get(Rig.LIGHTS);
				if (lit != null && (lights < 0 || piece == Rig.Piece.CORE)) {
					lights = lit & 0xFFFFFF;
				}
				DyedItemColor dye = stack.get(DataComponents.DYED_COLOR);
				if (dye != null) {
					if (colors == null) {
						colors = new int[] {-1, -1, -1, -1};
					}
					colors[i] = dye.rgb() & 0xFFFFFF;
				}
				// (a hidden piece's is already gone)
				if (onState) switch (piece) {
					case HELM -> {
						state.headEquipment = ItemStack.EMPTY;
						state.headItem.clear();
					}
					case CORE -> state.chestEquipment = ItemStack.EMPTY;
					case ARMS -> state.legsEquipment = ItemStack.EMPTY;
					case THRUSTERS -> state.feetEquipment = ItemStack.EMPTY;
				}
			}
			// the nanite suit's piece (D1): painted in the suit's colours, the plates as its plates and its light as the lights
			boolean pouredOn = !onState && !hiddenWorn && track.worn[i] && track.nano[i];
			if (track.nano[i] && (pouredOn || !track.worn[i])) {
				int packed = com.jaymospowers.power.nanite.form.SuitColors.of(player);
				if (colors == null) {
					colors = new int[] {-1, -1, -1, -1};
				}
				colors[i] = com.jaymospowers.power.nanite.form.SuitColors.plateTint(com.jaymospowers.power.nanite.form.SuitColors.plates(packed));
				if (lights < 0) {
					lights = com.jaymospowers.power.nanite.form.SuitColors.lightColor(com.jaymospowers.power.nanite.form.SuitColors.lights(packed));
				}
			}
			float age = -1.0F;
			if (track.worn[i]) {
				track.shown[i] = onState || pouredOn;
				if (onState || pouredOn) {
					age = track.age(i, time);
				}
			} else if (track.shown[i] && !state.isInvisible) {
				// coming apart: only what was showing while it was worn
				float left = track.age(i, time);
				age = left > 0.0F ? left : -1.0F;
			}
			if (age >= 0.0F) {
				if (ages == null) {
					ages = new float[] {-1.0F, -1.0F, -1.0F, -1.0F};
				}
				ages[i] = age;
				if (track.nano[i]) {
					poured |= 1 << i;
					slots |= com.jaymospowers.power.nanite.form.SuitRules.bit(piece.slot);
				}
			}
		}
		if (previewFrame != null && player == net.minecraft.client.Minecraft.getInstance().player) {
			ages = new float[] {PREVIEW_AGE, PREVIEW_AGE, PREVIEW_AGE, PREVIEW_AGE};
			frame = previewFrame;
			trim = previewTrim;
			under = previewUnder;
			lights = previewLights;
			finish = previewFinish;
			colors = previewPlates < 0 ? null : new int[] {previewPlates, previewPlates, previewPlates, previewPlates};
			state.headEquipment = ItemStack.EMPTY;
			state.headItem.clear();
			state.chestEquipment = ItemStack.EMPTY;
			state.legsEquipment = ItemStack.EMPTY;
			state.feetEquipment = ItemStack.EMPTY;
		}
		boolean preview = previewFrame != null && player == net.minecraft.client.Minecraft.getInstance().player;
		// the Gatekeeper's finish: white lights, unless the Forge gave it others (a strapped or implanted Core's too)
		int keeper = preview ? -1 : RigFinish.lights(player);
		if (lights < 0) {
			lights = finish == RigFinish.GATEKEEPER && keeper < 0 ? RigFinish.KEEPER_LIGHTS : keeper;
		}
		state.setData(RigBackClient.LIT, finish == RigFinish.GATEKEEPER || keeper >= 0 ? lights : null);
		// an Octo Core under a chestplate (strapped on in the back slot, or a chestplate built into it): the reactor shows on
		// the front, over the chestplate; built in, the chestplate is drawn in the Core's plates' place
		boolean through = !preview && !state.isInvisible && RigOctoClient.throughChest(player);
		ItemStack built = through ? com.jaymospowers.rig.RigOctoPlate.plate(Rig.core(player)) : ItemStack.EMPTY;
		if (!built.isEmpty() && !com.jaymospowers.core.HiddenArmor.hidden(player, net.minecraft.world.entity.EquipmentSlot.CHEST)) {
			state.chestEquipment = built;
			if (ages != null) {
				ages[Rig.Piece.CORE.ordinal()] = -1.0F;
			}
		}
		boolean reactor = !preview && !state.isInvisible && (RigOctoClient.onReactor(player) || through);
		if (reactor && ages == null) {
			// every plate off, the reactor (and the arms on it) still drawn
			ages = new float[] {-1.0F, -1.0F, -1.0F, -1.0F};
		}
		if (preview) {
			poured = 0;
			slots = 0;
		}
		state.setData(AGES, ages);
		state.setData(POURED, ages == null || poured == 0 ? null : new int[] {poured, slots});
		state.setData(NANO_LOOK, ages == null || poured == 0 || frame != null || preview ? null : com.jaymospowers.power.nanite.form.Looks.of(player));
		state.setData(REACTOR, reactor ? Boolean.TRUE : null);
		state.setData(OVER, reactor && RigOctoClient.overArmour(player) ? Boolean.TRUE : null);
		state.setData(FRAME, ages == null || frame == null ? null : frame.ordinal());
		state.setData(TRIM, ages == null || trim < 0 ? null : trim);
		state.setData(UNDER, ages == null || under < 0 ? null : under);
		state.setData(LIGHTS, ages == null || lights < 0 ? null : lights);
		state.setData(FINISH, ages == null || finish == RigFinish.NONE ? null : finish);
		state.setData(FLY, ages == null || !player.getAttachedOrElse(RigCall.FLYING_IN, false) ? null : Boolean.TRUE);
		state.setData(STYLE, ages == null ? null : player.getAttachedOrElse(com.jaymospowers.rig.RigSuitUp.STYLE, 0));
		state.setData(COLORS, ages == null ? null : colors);
		state.setData(POD, ages == null ? null : RigPose.pods(player, partialTicks));
		state.setData(FACE, ages == null ? null : face(player, (float)time));
		state.setData(GLOW, ages == null ? null : woven(frame, player, RigOctoClient.powerLight(player, (float)time, glow(reactor ? HAND_AGE : ages[Rig.Piece.CORE.ordinal()], (float)time))));
		state.setData(CHARGE, ages == null ? null : charge(player, (float)time));
		if (ages != null) {
			// the Gatekeeper's cowl and cloak, in his finish (RigKeeperCloak)
			RigKeeperCloak.extract(player, state);
			// the back rig's vanes, legs and pincers (RigBackClient)
			RigBackClient.extract(player, state, partialTicks);
			// the Octo Core's four arms (RigOctoClient)
			RigOctoClient.extract(player, state, partialTicks);
		} else {
			// no Rig shown: the nanites' six arms may be out (Andy's nanite pick Q6, NanoArms), else nothing
			RigOctoClient.extract(player, state, partialTicks);
		}
	}

	private static ItemStack equipment(AvatarRenderState state, Rig.Piece piece) {
		return switch (piece) {
			case HELM -> state.headEquipment;
			case CORE -> state.chestEquipment;
			case ARMS -> state.legsEquipment;
			case THRUSTERS -> state.feetEquipment;
		};
	}

	/** Per player: {how far the faceplate is up, the time it was last stepped}. */
	private static final Map<Integer, float[]> FACES = new HashMap<>();

	/** The faceplate's lift, easing toward up or down. */
	private static float face(Player player, float now) {
		boolean up = com.jaymospowers.rig.RigHelm.faceUp(player);
		float[] track = FACES.get(player.getId());
		if (track == null) {
			if (!up) {
				return 0.0F;
			}
			// first seen up: already up
			track = new float[] {1.0F, now};
			FACES.put(player.getId(), track);
		}
		float dt = Mth.clamp(now - track[1], 0.0F, 5.0F);
		track[1] = now;
		track[0] = Mth.clamp(track[0] + (up ? FACE_EASE : -FACE_EASE) * dt, 0.0F, 1.0F);
		if (!up && track[0] <= 0.0F) {
			FACES.remove(player.getId());
		}
		float x = track[0];
		return x * x * (3.0F - 2.0F * x);
	}

	/** The light a move puts on the suit (see {@link #CHARGE}): the limb that charges brightens through the wind-up and flashes as it lets go. */
	private static float @Nullable [] charge(Player player, float time) {
		RigMoves.Move move = RigMoves.get(player);
		if (move == null) {
			return null;
		}
		float t = time - move.start();
		return switch (move.kind()) {
			case RigMoves.PALM -> light(Rig.Piece.ARMS, t, RigMoves.PALM_FIRE, RigMoves.PALM_FIRE, PALM_FLASH, false);
			case RigMoves.PUNCH -> light(Rig.Piece.ARMS, t, 0.0F, 0.0F, PALM_FLASH, false);
			case RigMoves.DASH -> light(Rig.Piece.THRUSTERS, t, RigMoves.DASH_FIRE, RigMoves.DASH_TICKS - 4.0F, PALM_FLASH, false);
			case RigMoves.TAKEOFF -> light(Rig.Piece.THRUSTERS, t, RigMoves.TAKEOFF_CROUCH, RigMoves.TAKEOFF_CROUCH, PALM_FLASH, false);
			case RigMoves.UNIBEAM -> light(Rig.Piece.CORE, t, RigUnibeam.CHARGE_TICKS, RigUnibeam.CHARGE_TICKS + RigUnibeam.BEAM_TICKS, 1.0F, true);
			default -> null;
		};
	}

	/** Brightening up to {@code fire}, burning (flickering) until {@code end}, with a flash of {@code flash} at {@code fire}. */
	private static float[] light(Rig.Piece piece, float t, float fire, float end, float flash, boolean whole) {
		float burn = t < fire ? Mth.clamp(t / Math.max(fire, 1.0F), 0.0F, 1.0F) : t < end ? 0.8F + 0.2F * Mth.sin(t * 2.3F) : Mth.clamp(1.0F - (t - end) / 3.0F, 0.0F, 1.0F);
		float flashed = t >= fire && t < fire + FLASH_TICKS ? flash * (1.0F - (t - fire) / FLASH_TICKS) : 0.0F;
		return new float[] {piece.ordinal(), burn * burn, flashed, whole ? 1.0F : 0.0F};
	}

	static int grey(float share) {
		int v = Mth.clamp(Math.round(share * 255.0F), 0, 255);
		return 0xFF000000 | v << 16 | v << 8 | v;
	}

	/** The glow pass's colour: full, but flickering up as the Core's reactor locks in (and down as it comes off). */
	private static int glow(float coreAge, float time) {
		if (coreAge < 0.0F || coreAge >= BOOT_AT + BOOT_TICKS) {
			return 0xFFFFFFFF;
		}
		float b = Mth.clamp((coreAge - BOOT_AT) / BOOT_TICKS, 0.0F, 1.0F);
		if (b > 0.0F && b < 1.0F && Mth.sin(time * 2.3F) < -0.3F) {
			b *= 0.4F;
		}
		int v = Math.round(Mth.lerp(b, 0.15F, 1.0F) * 255.0F);
		return 0xFF000000 | v << 16 | v << 8 | v;
	}

	/**
	 * Just before the render layers (LivingEntityRenderer.submit): keeps the body's pose if Entity Model Features has
	 * just animated it (Fresh Animations), so the suit sits on the body as it really is posed.
	 */
	public static void keep(EntityRenderState state, Model<?> body) {
		if (state.getData(AGES) == null || !(body instanceof PlayerModel player) || !EmfCompat.bodyAnimated(state, body)) {
			return;
		}
		ModelPart[] parts = parts(player);
		PartPose[] pose = new PartPose[parts.length];
		for (int i = 0; i < parts.length; i++) {
			pose[i] = parts[i].storePose();
		}
		state.setData(BODY, pose);
	}

	/** How much further a backpack must hang off this player's back, clear of the spine unit (0: no spine unit there). */
	public static float backpackClearance(AvatarRenderState state) {
		float[] ages = state.getData(AGES);
		return ages != null && ages[Rig.Piece.CORE.ordinal()] > RigSuitMesh.TIME[0][0] ? BACKPACK_CLEARANCE : 0.0F;
	}

	static ModelPart[] parts(PlayerModel model) {
		return new ModelPart[] {model.root(), model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
	}

	private static boolean slimArm(ModelPart arm, boolean fallback) {
		if (arm.isEmpty()) {
			return fallback;
		}
		ModelPart.Cube cube = arm.getRandomCube(ANY);
		return cube.maxX - cube.minX < SLIM_BELOW;
	}

	/**
	 * Where each plate is scattered to before a call brings it in, per suit-up style (0 the plain call, then slam, step,
	 * flight, fall): {x, y, z (pixels), xRot, yRot}. The plain call spreads them round the wearer and above; the slam drops
	 * them from straight overhead; the step opens them out to the sides, like a shell standing open; the flight streams them
	 * in from behind; the fall spreads them far above and about.
	 */
	private static final float[][][] SCATTER = new float[5][64][];

	static {
		for (int i = 0; i < 64; i++) {
			double angle = i * 2.399963;
			double radius = FLY_SPREAD * (0.45 + 0.55 * ((i * 37) % 11) / 10.0);
			float high = -FLY_HEIGHT * (0.3F + ((i * 17) % 7) / 7.0F);
			float tx = FLY_TUMBLE * Mth.sin(i * 1.7F), ty = FLY_TUMBLE * Mth.cos(i * 2.3F);
			float cx = (float)Math.cos(angle), sz = (float)Math.sin(angle);
			SCATTER[0][i] = new float[] {(float)(cx * radius), high, (float)(sz * radius), tx, ty};
			SCATTER[1][i] = new float[] {cx * 12.0F, high * 1.6F, sz * 12.0F, tx * 0.3F, ty * 0.3F};
			SCATTER[2][i] = new float[] {(cx >= 0.0F ? 1.0F : -1.0F) * (50.0F + 40.0F * Math.abs(cx)), -6.0F + 14.0F * sz, sz * 24.0F, tx * 0.5F, ty * 2.0F};
			SCATTER[3][i] = new float[] {cx * 18.0F, -10.0F + sz * 14.0F, 120.0F + 70.0F * Math.abs(sz), tx, ty * 0.5F};
			SCATTER[4][i] = new float[] {(float)(cx * radius * 1.4), high * 2.2F, (float)(sz * radius * 1.4), tx * 3.0F, ty * 3.0F};
		}
	}

	/** 0 → 1, passing 1 and settling back to it. */
	private static float backOut(float p) {
		float q = p - 1.0F;
		return 1.0F + (OVERSHOOT + 1.0F) * q * q * q + OVERSHOOT * q * q;
	}

	/** A paint as a tint over a paintable (light grey) sheet: itself, opaque. -1 (bare metal) stays white. */
	static int tint(int rgb) {
		return rgb < 0 ? 0xFFFFFFFF : 0xFF000000 | rgb & 0xFFFFFF;
	}

	/** The plates' sheet for a frame: its own gunmetal bare, its paintable greys under a paint. */
	static Identifier plates(int frame, int rgb) {
		return rgb < 0 ? TEXTURES[frame] : PAINT_TEXTURES[frame];
	}

	/** The Woven frame's seams: dim when its weave is empty, full when it is full ({@link com.jaymospowers.rig.RigWoven}). */
	static final float WOVEN_DIM = 0.3F;

	private static int woven(@Nullable RigFrame frame, net.minecraft.world.entity.player.Player player, int glow) {
		if (frame != RigFrame.WOVEN) {
			return glow;
		}
		return lit(glow, grey(WOVEN_DIM + (1.0F - WOVEN_DIM) * com.jaymospowers.rig.RigWoven.share(player)));
	}

	/** The lights' colour times how far they are up ({@code glow}, a grey). */
	static int lit(int rgb, int glow) {
		int v = glow & 0xFF;
		return 0xFF000000 | (rgb >> 16 & 0xFF) * v / 255 << 16 | (rgb >> 8 & 0xFF) * v / 255 << 8 | (rgb & 0xFF) * v / 255;
	}

	// ---- first person ---------------------------------------------------------------------------------------------------

	private static Suit wideHand, slimHand;
	private static final float[] BUILT = {HAND_AGE, HAND_AGE, HAND_AGE, HAND_AGE};

	/** First person, before the game draws your arm: a firing gauntlet kicks back toward you (from the avatar renderer's renderHand). */
	public static void kickHand(PoseStack poseStack) {
		LocalPlayer player = Minecraft.getInstance().player;
		RigMoves.Move move = player == null ? null : RigMoves.get(player);
		if (move == null || !Rig.wears(player, Rig.Piece.ARMS)) {
			return;
		}
		float t = player.level().getGameTime() - move.start() + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float fire = move.kind() == RigMoves.PALM ? RigMoves.PALM_FIRE : move.kind() == RigMoves.PUNCH ? 0.0F : -1.0F;
		if (fire < 0.0F || t < fire) {
			return;
		}
		float kick = RigBeats.at(t - fire, 0.0F, 0.0F, RigBeats.LINEAR, 1.0F, 1.0F, RigBeats.OUT, HAND_KICK_TICKS, 0.0F, RigBeats.SINE);
		poseStack.translate(0.0F, -HAND_KICK * 0.3F * kick, HAND_KICK * kick);
	}

	/** First person, after the game draws your arm: the Arms' plates over it, lit, and brighter while a shot charges. */
	public static void renderHand(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !Rig.wears(player, Rig.Piece.ARMS)) {
			return;
		}
		if (wideHand == null) {
			// these never re-run a wearer's animation (only the arm's own pose is copied below)
			wideHand = new Suit(false, () -> source, Rig.Piece.ARMS.ordinal());
			slimHand = new Suit(true, () -> source, Rig.Piece.ARMS.ordinal());
		}
		// (your arm as it's drawn: MCA's villager arm, when it draws your hand, is wide whatever your skin)
		Suit suit = com.jaymospowers.client.BodyFit.slimHand(player, arm, arm == source.rightArm) ? slimHand : wideHand;
		boolean right = arm == source.rightArm;
		ModelPart sleeve = suit.hand(arm, right);
		ItemStack stack = player.getItemBySlot(Rig.Piece.ARMS.slot);
		int frame = Mth.clamp(RigFrame.of(stack).ordinal(), 0, TEXTURES.length - 1);
		DyedItemColor dye = stack.get(DataComponents.DYED_COLOR);
		int paint = dye == null ? -1 : dye.rgb() & 0xFFFFFF;
		collector.submitModelPart(sleeve, poseStack, RenderTypes.entityCutout(plates(frame, paint)), light, OverlayTexture.NO_OVERLAY, null, tint(paint));
		Integer under = stack.get(Rig.UNDER);
		if (under != null) {
			collector.order(1).submitModelPart(sleeve, poseStack, RenderTypes.entityCutout(UNDER_TEXTURE), light, OverlayTexture.NO_OVERLAY, null,
				tint(under & 0xFFFFFF));
		}
		Integer lights = stack.get(Rig.LIGHTS);
		int finish = RigFinish.of(stack);
		boolean keeper = finish == RigFinish.GATEKEEPER;
		Identifier glowSheet = keeper ? KEEPER_LIGHTS : lights == null ? GLOW_TEXTURES[frame] : LIGHTS_TEXTURE;
		int glowFull = woven(RigFrame.of(stack), player, lights == null ? 0xFFFFFFFF : tint(lights & 0xFFFFFF));
		// (his covers the whole arm, so it goes over the second colour, and the lights over it)
		var over = keeper ? collector.order(LIGHTS_OVER) : collector;
		if (finish != RigFinish.NONE) {
			(keeper ? collector.order(2) : collector).submitModelPart(sleeve, poseStack, FINISH_LIT[finish] ? RenderTypes.eyes(FINISH_TEXTURES[finish])
				: RenderTypes.entityCutout(FINISH_TEXTURES[finish]), light, OverlayTexture.NO_OVERLAY, null, 0xFFFFFFFF);
		}
		over.submitModelPart(sleeve, poseStack, RenderTypes.eyes(glowSheet), light, OverlayTexture.NO_OVERLAY, null, glowFull);
		float time = player.level().getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float[] charge = charge(player, time);
		if (charge != null && (int)charge[0] == Rig.Piece.ARMS.ordinal()) {
			if (charge[1] > 0.02F) {
				over.submitModelPart(sleeve, poseStack, RenderTypes.eyes(glowSheet), light, OverlayTexture.NO_OVERLAY, null,
					lit(glowFull, grey(charge[1])));
			}
			if (charge[2] > 0.02F) {
				over.submitModelPart(sleeve, poseStack, RenderTypes.eyes(TEXTURES[frame]), light, OverlayTexture.NO_OVERLAY, null, grey(charge[2]));
			}
		}
	}

	/** Draws the Rig over a player: the plates, then their lights. */
	static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		private final Suit wide, slim;
		/** (0.12.2) One piece's plates only, for a suit dyed piece by piece. */
		private final Suit[] wideParts = new Suit[PIECES.length], slimParts = new Suit[PIECES.length];

		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
			this.wide = new Suit(false, this::getParentModel, -1);
			this.slim = new Suit(true, this::getParentModel, -1);
			for (int i = 0; i < PIECES.length; i++) {
				this.wideParts[i] = new Suit(false, this::getParentModel, i);
				this.slimParts[i] = new Suit(true, this::getParentModel, i);
			}
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
			if (state.getData(AGES) == null) {
				// no Rig shown: the nanites' six arms, if they're out
				RigOctoClient.submit(poseStack, collector, lightCoords, state, getParentModel());
				return;
			}
			PlayerModel parent = getParentModel();
			state.setData(PARENT, parent);
			boolean slimArms = slimArm(parent.rightArm, state.skin.model() == PlayerModelType.SLIM);
			Suit suit = slimArms ? this.slim : this.wide;
			int[] colors = state.getData(COLORS);
			Integer frameIndex = state.getData(FRAME);
			int frame = frameIndex == null ? 0 : Mth.clamp(frameIndex, 0, TEXTURES.length - 1);
			// the nanite suit's own chest light, eyes and pattern, if they picked any
			Integer look = state.getData(NANO_LOOK);
			RigNanoSheets.Sheets nano = look == null ? null : RigNanoSheets.of(look);
			if (colors == null || same(colors)) {
				int paint = colors == null ? -1 : colors[0];
				renderColoredCutoutModel(suit, nano != null && paint >= 0 ? nano.plates() : plates(frame, paint), poseStack, collector, lightCoords, state, tint(paint), 1);
			} else {
				// dyed piece by piece: each piece's plates in its own colour
				Suit[] parts = slimArms ? this.slimParts : this.wideParts;
				for (int i = 0; i < parts.length; i++) {
					renderColoredCutoutModel(parts[i], nano != null && colors[i] >= 0 ? nano.plates() : plates(frame, colors[i]), poseStack, collector, lightCoords, state, tint(colors[i]), 1);
				}
			}
			Integer under = state.getData(UNDER);
			if (under != null) {
				// the second colour: the under-suit and the second plates, over the plates
				collector.order(1).submitModel(suit, state, poseStack, RenderTypes.entityCutout(UNDER_TEXTURE), lightCoords, OverlayTexture.NO_OVERLAY,
					tint(under), null, 0);
			}
			Integer finish = state.getData(FINISH);
			if (finish != null) {
				// the finish: its paint over the plates (lit for the ones that shine)
				collector.order(2).submitModel(suit, state, poseStack, FINISH_LIT[finish] ? RenderTypes.eyes(FINISH_TEXTURES[finish])
					: RenderTypes.entityCutout(FINISH_TEXTURES[finish]), lightCoords, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, null, 0);
			}
			Integer glow = state.getData(GLOW);
			Integer lights = state.getData(LIGHTS);
			// (the Gatekeeper's finish covers the whole suit: his own lights, and all of them over it)
			boolean keeper = finish != null && finish == RigFinish.GATEKEEPER;
			int over = keeper ? LIGHTS_OVER : 1;
			// the lights: the frame's own glow, or every light in the colour the Forge gave them
			Identifier glowSheet = keeper ? KEEPER_LIGHTS : lights == null ? GLOW_TEXTURES[frame] : nano != null ? nano.lights() : LIGHTS_TEXTURE;
			int glowFull = lights == null ? 0xFFFFFFFF : tint(lights);
			collector.order(over).submitModel(suit, state, poseStack, RenderTypes.eyes(glowSheet), lightCoords, OverlayTexture.NO_OVERLAY,
				glow == null ? glowFull : lit(glowFull, glow), null, 0);
			float[] charge = state.getData(CHARGE);
			if (charge != null) {
				// the piece that charges burns brighter over its own lights, and its plates flash white as the shot leaves
				Suit piece = (slimArms ? this.slimParts : this.wideParts)[Mth.clamp((int)charge[0], 0, PIECES.length - 1)];
				if (charge[1] > 0.02F) {
					collector.order(over).submitModel(piece, state, poseStack, RenderTypes.eyes(glowSheet), lightCoords, OverlayTexture.NO_OVERLAY,
						lit(glowFull, grey(charge[1])), null, 0);
				}
				if (charge[2] > 0.02F) {
					collector.order(over).submitModel(charge[3] > 0.5F ? suit : piece, state, poseStack, RenderTypes.eyes(TEXTURES[frame]), lightCoords,
						OverlayTexture.NO_OVERLAY, grey(charge[2]), null, 0);
				}
			}
			Integer trim = state.getData(TRIM);
			if (trim != null) {
				// the trim, painted: its plates alone, in the trim colour, lit
				collector.order(over).submitModel(suit, state, poseStack, RenderTypes.eyes(TRIM_TEXTURE), lightCoords, OverlayTexture.NO_OVERLAY,
					0xFF000000 | trim, null, 0);
			}
			RigKeeperCloak.submit(poseStack, collector, lightCoords, state);
			RigBackClient.submit(poseStack, collector, lightCoords, state, parent);
			RigOctoClient.submit(poseStack, collector, lightCoords, state, parent);
		}

		private static boolean same(int[] colors) {
			for (int c : colors) {
				if (c != colors[0]) {
					return false;
				}
			}
			return true;
		}
	}

	/** The suit's model: the player's bones, posed like the wearer's, with every plate a part on them. */
	static final class Suit extends PlayerModel {
		private final Supplier<PlayerModel> wearer;
		private final boolean slim;
		private final ModelPart[] plates;
		private final boolean[] arm;
		/** (0.11.107) Which plates are the launcher's pods. */
		private final boolean[] pod;
		/** (0.11.110) Which plate is the faceplate. */
		private final boolean[] face;
		/** (0.12.2) The one piece (Rig.Piece's ordinal) this draws, or -1 for the whole suit. */
		private final int only;
		/** The suit-up the plates fly in as this frame (see {@link #STYLE}). */
		private int style;
		/** The pieces poured by the nanite suit this frame (see {@link #POURED}). */
		private int pour;
		/** The wrap's start for each plate, by its bone ({@link #wrapFrom}). */
		private final float[][] wrapFrom;
		/** Where each poured plate starts, on its bone: the middle of the chest ({@link #pourFrom}). */
		private final float[][] pourStart;

		Suit(boolean slim, Supplier<PlayerModel> wearer, int only) {
			super(RigSuitMesh.create(slim).bakeRoot(), slim);
			this.wearer = wearer;
			this.slim = slim;
			this.only = only;
			this.plates = new ModelPart[RigSuitMesh.PLATES.length];
			this.arm = new boolean[this.plates.length];
			this.pod = new boolean[this.plates.length];
			this.face = new boolean[this.plates.length];
			for (int i = 0; i < this.plates.length; i++) {
				this.pod[i] = RigSuitMesh.PLATES[i][1].startsWith("pod_");
				this.face[i] = RigSuitMesh.PLATES[i][1].equals("helm_face");
				this.plates[i] = root().getChild(RigSuitMesh.PLATES[i][0]).getChild(RigSuitMesh.PLATES[i][1]);
				this.arm[i] = RigSuitMesh.PLATES[i][0].endsWith("_arm");
			}
			this.wrapFrom = new float[this.plates.length][];
			this.pourStart = new float[this.plates.length][];
			for (int i = 0; i < this.plates.length; i++) {
				this.pourStart[i] = pourFrom(RigSuitMesh.PLATES[i][0]);
			}
			for (int i = 0; i < this.plates.length; i++) {
				this.wrapFrom[i] = wrapFrom(i);
			}
			hideSkinLayers();
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			resetPose();
			// the model this player was drawn with, animated for them; then the body as Fresh Animations moved it
			PlayerModel kept = state.getData(PARENT);
			PlayerModel parent = kept != null ? kept : this.wearer.get();
			parent.setupAnim(state);
			ModelPart[] from = parts(parent);
			ModelPart[] to = parts(this);
			for (int i = 0; i < to.length; i++) {
				to[i].loadPose(from[i].storePose());
				to[i].xScale = from[i].xScale;
				to[i].yScale = from[i].yScale;
				to[i].zScale = from[i].zScale;
				to[i].visible = from[i].visible;
			}
			PartPose[] body = state.getData(BODY);
			if (body != null) {
				for (int i = 0; i < to.length; i++) {
					to[i].loadPose(body[i]);
				}
			}
			hideSkinLayers();
			this.style = state.getData(STYLE) == null ? 0 : Math.min(DOWN, Math.max(0, state.getData(STYLE)));
			int[] poured = state.getData(POURED);
			this.pour = poured == null ? 0 : poured[0];
			assemble(state.getData(AGES), Boolean.TRUE.equals(state.getData(FLY)), Boolean.TRUE.equals(state.getData(REACTOR)));
			if (Boolean.TRUE.equals(state.getData(OVER))) {
				this.plates[REACTOR_PLATE].z -= REACTOR_OVER;
			}
			Float face = state.getData(FACE);
			if (face != null && face > 0.0F) {
				// (0.11.110) the faceplate swung up off the face
				for (int i = 0; i < this.plates.length; i++) {
					if (this.face[i]) {
						this.plates[i].xRot -= FACE_LIFT * face;
					}
				}
			}
			Float pod = state.getData(POD);
			if (pod != null && pod > 0.0F) {
				for (int i = 0; i < this.plates.length; i++) {
					if (this.pod[i] && this.plates[i].visible) {
						this.plates[i].y -= POD_RISE * pod;
						this.plates[i].xRot += POD_TIP * pod;
					}
				}
			}
		}

		/** One arm for the first-person view: posed like {@code arm}, its Arms plates on and the launcher's pod left off. */
		ModelPart hand(ModelPart arm, boolean right) {
			resetPose();
			ModelPart bone = right ? this.rightArm : this.leftArm;
			bone.loadPose(arm.storePose());
			bone.visible = true;
			hideSkinLayers();
			this.pour = 0;
			assemble(BUILT, false, false);
			for (int i = 0; i < this.plates.length; i++) {
				if (this.pod[i]) {
					this.plates[i].visible = false;
				}
			}
			return bone;
		}

		/**
		 * Each plate as far as its piece's build has brought it: hidden, swinging in, locking, or on. With {@code reactor}
		 * (see {@link #REACTOR}), the Core's reactor plate stays on, whatever the rest are doing.
		 */
		private void assemble(float[] ages, boolean fly, boolean reactor) {
			for (int i = 0; i < this.plates.length; i++) {
				ModelPart part = this.plates[i];
				float age = ages == null || this.only >= 0 && RigSuitMesh.PIECE[i] != this.only ? -1.0F : ages[RigSuitMesh.PIECE[i]];
				if (reactor && i == REACTOR_PLATE && (this.only < 0 || this.only == RigSuitMesh.PIECE[i])) {
					age = HAND_AGE;
				}
				float[] time = RigSuitMesh.TIME[i];
				float p = age < 0.0F ? -1.0F : (age - time[0]) / time[1];
				if ((this.pour & 1 << RigSuitMesh.PIECE[i]) != 0) {
					if (p > 0.0F && p < 1.0F) {
						pour(part, i, p);
						continue;
					}
				} else if (this.style == DOWN && age > 0.0F && age < time[0] + time[1]) {
					// the suit-down: the build running backwards, each plate swinging open and flying off as the wrap's came in
					wrap(part, i, age / Math.max(MIN_FLIGHT, time[0] + time[1]));
					continue;
				}
				if (fly && this.style == WRAP && age > 0.0F && age < time[0] + time[1]) {
					wrap(part, i, age / Math.max(MIN_FLIGHT, time[0] + time[1]));
					continue;
				}
				if (fly && age > 0.0F && age < time[0] + time[1]) {
					// a called suit: the plate flies in from where it was scattered, locking on at its time
					float q = age / Math.max(MIN_FLIGHT, time[0] + time[1]);
					float qq = Math.min(1.0F, q);
					// the slam's plates accelerate onto the body and hit; the rest settle in with a little overshoot
					float k = this.style == 1 ? 1.0F - qq * qq * qq : 1.0F - backOut(qq);
					float[] from = SCATTER[this.style][i % 64];
					part.x += from[0] * k;
					part.y += from[1] * k;
					part.z += from[2] * k;
					part.xRot += from[3] * k;
					part.yRot += from[4] * k;
					part.visible = true;
					part.xScale = this.slim && this.arm[i] ? SLIM_ARM : 1.0F;
					part.yScale = 1.0F;
					part.zScale = 1.0F;
					continue;
				}
				if (p <= 0.0F) {
					part.visible = false;
					continue;
				}
				float[] came = RigSuitMesh.CAME[i];
				float scale = 1.0F;
				if (p < 1.0F) {
					// on its way in (or out): what's left of the way, overshooting the lock a little before it settles
					float e = backOut(p);
					float k = 1.0F - e;
					part.x += came[0] * k;
					part.y += came[1] * k;
					part.z += came[2] * k;
					part.xRot += came[3] * k;
					part.yRot += came[4] * k;
					part.zRot += came[5] * k;
					scale = came[6] + (1.0F - came[6]) * e;
				} else {
					float since = age - time[0] - time[1];
					if (since < CLUNK_TICKS) {
						// the clunk: it swells and is driven home, then sits
						float c = 1.0F - since / CLUNK_TICKS;
						float hard = RigSuitMesh.HEAVY[i] ? HEAVY_CLUNK : 1.0F;
						scale = 1.0F + CLUNK_SCALE * hard * c * c;
						part.y += CLUNK_DROP * hard * c * Mth.sin(since / CLUNK_TICKS * Mth.PI);
					}
				}
				part.visible = scale > 0.02F;
				part.xScale = Math.max(0.0F, scale) * (this.slim && this.arm[i] ? SLIM_ARM : 1.0F);
				part.yScale = Math.max(0.0F, scale);
				part.zScale = Math.max(0.0F, scale);
			}
		}

		/**
		 * A poured plate on its way ({@code p} 0-1): it gathers out of the chest as a speck of nanites and flows to its place,
		 * growing as it goes, then locks with the usual clunk. Taken off, the same runs backwards, back into the chest.
		 */
		private void pour(ModelPart part, int i, float p) {
			float[] from = this.pourStart[i];
			float e = backOut(p);
			float k = 1.0F - e;
			part.x += (from[0] - part.x) * k;
			part.y += (from[1] - part.y) * k;
			part.z += (from[2] - part.z) * k;
			float[] came = RigSuitMesh.CAME[i];
			part.xRot += came[3] * k * 0.5F;
			part.yRot += came[4] * k * 0.5F;
			part.zRot += came[5] * k * 0.5F;
			float size = Mth.clamp(POUR_SPECK + (1.0F - POUR_SPECK) * e, 0.0F, 1.2F);
			part.visible = true;
			part.xScale = size * (this.slim && this.arm[i] ? SLIM_ARM : 1.0F);
			part.yScale = size;
			part.zScale = size;
		}

		/**
		 * A wrap's plate on its way ({@code q} 0-1 of its flight): first it closes on the body from its bone's side, held open
		 * as it was folded ({@link RigSuitMesh#CAME}); then it swings and slides shut onto its place, overshooting a little,
		 * and the usual clunk follows once it's home.
		 */
		private void wrap(ModelPart part, int i, float q) {
			float[] from = this.wrapFrom[i];
			float[] came = RigSuitMesh.CAME[i];
			float approach = Mth.clamp(q / WRAP_APPROACH, 0.0F, 1.0F);
			float a = 1.0F - (1.0F - approach) * (1.0F - approach);
			float fold = q <= WRAP_APPROACH ? 1.0F : 1.0F - backOut((q - WRAP_APPROACH) / (1.0F - WRAP_APPROACH));
			float k = 1.0F - a;
			part.x += from[0] * k + came[0] * fold;
			part.y += from[1] * k + came[1] * fold;
			part.z += from[2] * k + came[2] * fold;
			part.xRot += from[3] * k + came[3] * fold;
			part.yRot += from[4] * k + came[4] * fold;
			part.zRot += came[5] * fold;
			// it comes out of (or goes into) the air over the first stretch
			float size = Mth.clamp(q / WRAP_FADE, 0.0F, 1.0F);
			part.visible = size > 0.02F;
			part.xScale = size * (this.slim && this.arm[i] ? SLIM_ARM : 1.0F);
			part.yScale = size;
			part.zScale = size;
		}

		/**
		 * Where a wrap's plate comes from, by its bone ({x, y, z (pixels, on the bone), xRot, yRot}): the arms' slide up the
		 * outstretched arm from past the hand, the body's come in from the front (the spine unit and its wings from behind),
		 * the legs' from below and in front, the helm's fold over from behind the head, the faceplate drops from above.
		 */
		private static float[] wrapFrom(int i) {
			String bone = RigSuitMesh.PLATES[i][0], name = RigSuitMesh.PLATES[i][1];
			float j = (i * 7) % 5;
			if (bone.endsWith("_arm")) {
				return new float[] {0.0F, 22.0F + j * 3.0F, -4.0F - j, 0.5F, 0.0F};
			}
			if (bone.endsWith("_leg")) {
				return new float[] {0.0F, 14.0F + j * 2.0F, -14.0F - j * 2.0F, -0.6F, 0.0F};
			}
			if (bone.equals("head")) {
				return name.equals("helm_face") ? new float[] {0.0F, -16.0F, -3.0F, -1.8F, 0.0F}
					: new float[] {0.0F, -8.0F - j, 14.0F + j, -1.4F, 0.0F};
			}
			boolean back = name.equals("spine") || name.startsWith("wing_");
			float across = (j - 2.0F) * 3.0F;
			return back ? new float[] {across, -4.0F, 32.0F + j * 3.0F, 0.6F, 0.0F} : new float[] {across, -2.0F + j, -30.0F - j * 4.0F, -0.5F, 0.0F};
		}

		/**
		 * The middle of the chest, front of the ribs, as a point on a bone (pixels, the bone's pivot at the vanilla model's
		 * place): where the nanite suit's plates pour out from.
		 */
		private static float[] pourFrom(String bone) {
			float x = 0.0F, y = 5.0F, z = -2.0F;
			return switch (bone) {
				case "right_arm" -> new float[] {x + 5.0F, y - 2.0F, z};
				case "left_arm" -> new float[] {x - 5.0F, y - 2.0F, z};
				case "right_leg" -> new float[] {x + 1.9F, y - 12.0F, z};
				case "left_leg" -> new float[] {x - 1.9F, y - 12.0F, z};
				default -> new float[] {x, y, z};
			};
		}

		/** The skin's outer layers have no part in the suit. */
		private void hideSkinLayers() {
			this.hat.visible = false;
			this.jacket.visible = false;
			this.leftSleeve.visible = false;
			this.rightSleeve.visible = false;
			this.leftPants.visible = false;
			this.rightPants.visible = false;
		}
	}
}
