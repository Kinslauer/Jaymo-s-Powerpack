package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.client.ragdoll.ClientRagdolls;
import com.jaymoskitchen.client.ragdoll.RagdollPose;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Wear;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.client.renderer.entity.EndermiteRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.SilverfishRenderer;
import net.minecraft.client.renderer.entity.SpiderRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws a corpse as the mob it was: the mob is rebuilt from the corpse's saved look and drawn by its own
 * renderer, posed at the very end of its death animation (keeled over), without the red damage flash.
 */
public class CorpseRenderer extends EntityRenderer<CorpseEntity, CorpseRenderer.State> {
	public static class State extends EntityRenderState {
		AnimalFrame frame, inside;
		/** A butchered animal's bare frame lying free: posed on its ragdoll (null: laid on its side where the corpse is). */
		@Nullable RagdollPose framePose;
		float frameYaw, frameScale;
		int frameTint, frameScraps;
		@Nullable EntityRenderState body;
		@Nullable EntityRenderer<?, ?> bodyRenderer;
		/** Being carried: drawn lying on its back across the carrier's arms instead of fallen over. */
		boolean carried;
		/** (0.5.50) Small enough to be carried in one hand: hanging from it by the neck instead of across the arms. */
		boolean inHand;
		/** (0.5.50) How high the hand is above the carrier's feet (blocks). */
		float handDrop;
		/** The carrier's facing, and the body's size, for the carry pose. */
		float carryYaw;
		float bodyHeight;
		/** (0.5.50) The body's standing width (about its length, for an animal), for hanging it from a hand. */
		float bodyWidth;
		boolean tall;
		/** A player's corpse: drawn here as a player model in their skin. */
		boolean player;
		/** A humanoid mob lying sprawled flat (see Ragdoll), rather than keeled over. */
		boolean sprawled;
		/** Falling from someone's arms: how far it has turned over, end over end and side to side (degrees). */
		boolean tumbling;
		float tumblePitch;
		float tumbleRoll;
		float yaw;
		boolean faceUp;
		/** How far the fire has shrunk it: 0 whole, 1 a small ashen body. */
		float burnShrink;
		/** A heavy (iron) corpse falling apart: 0 whole, 1 gone. It shakes, slumps and sinks as it goes. */
		float crumble;
		/** How far it has sunk into the ground (blocks), and whether a falling block flattened it. */
		float sink;
		boolean crushed;
		float age;
		final AvatarRenderState avatar = new AvatarRenderState();
		/** A dead player's armour, drawn on the body so it lies and swings with it: feet, legs, chest, head. */
		final ItemStack[] worn = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
		/** (0.4.39) Ragdoll physics (see Flop): drawn tipped to the ground, bounced up, and still swinging into place. */
		float anchorX, anchorY, anchorZ;
		final Quaternionf tilt = new Quaternionf();
		final Quaternionf turn = new Quaternionf();
		final Vector3f move = new Vector3f();
		final float[] lift = new float[1];
		/** A body sprawled flat (see Ragdoll), whose limbs lie on the ground. */
		boolean ragdolled;
		/** How far the body's own renderer turns it over as it dies (spiders roll right onto their backs). */
		float flip;
		/** (0.5.1) Drawn by physics: where the ragdoll's points put the body this frame (null when carried, slung, in a cart). */
		@Nullable RagdollPose pose;
		/** (0.5.23) Nailed to a wall by an arrow: drawn upright facing out from it ({@link #yaw}), slumped forward. */
		boolean pinned;
	}

	/** A body flattened by a falling block is drawn this much wider and thinner. */
	private static final float CRUSH_WIDE = 1.35F, CRUSH_THIN = 0.25F;
	/**
	 * Andy (2026-12-01): "I also didnt want burnt out corpses to shrink, just reduce in size, like get flatter not smaller":
	 * a fully burned body keeps this share of its height off the ground, and all of its length and width.
	 */
	private static final float ASHEN_THIN = 0.35F;

	private static void flatten(State state, PoseStack poseStack) {
		if (state.burnShrink > 0.0F) {
			poseStack.scale(1.0F, 1.0F + (ASHEN_THIN - 1.0F) * state.burnShrink, 1.0F);
		}
	}

	/** How the body has weathered ({@link Wear}) and where lava scorched it, as Dressed paints it; with streamer safe on, no rotten patches or bare bone. */
	private static int paint(CorpseEntity corpse) {
		int wear = corpse.wear() & Wear.PAINT_MASK;
		if (StreamerSafe.on()) {
			wear = Wear.with(Wear.with(wear, Wear.DARK, 0), Wear.BARE, 0);
		}
		// and the parts lava scorched (in its dressed number), on a player's body too
		int scorched = corpse.dressed() & com.jaymoskitchen.corpse.Scorch.MASK << com.jaymoskitchen.corpse.Scorch.SHIFT;
		return wear << Dressed.WEAR_SHIFT | scorched | scraps(corpse) | (corpse.eatenInto() ? Dressed.EATEN : 0);
	}

	/**
	 * The scraps of flesh on bones left lying ({@link Wear#SCRAPS}); none with Blood Off or streamer safe on (Andy's pick,
	 * 2026-12-17: "the skeleton still shows, but the bloody stage is drawn clean"). As {@link Dressed} takes them: the level, and
	 * {@link Dressed#DRY_SCRAPS} for flesh that dried there. Dried hide isn't blood, so Blood Off leaves it.
	 */
	static int scraps(CorpseEntity corpse) {
		int wear = corpse.wear();
		boolean dry = Wear.flag(wear, Wear.DRY_BIT);
		int level = Math.min(Wear.get(wear, Wear.SCRAPS), Dressed.SCRAPS_MASK);
		if (level == 0 || !Wear.flag(wear, Wear.FRAME_BIT) || StreamerSafe.on() || GibRenderer.bloodOff() && !dry) {
			return 0;
		}
		return level << Dressed.SCRAPS_SHIFT | (dry ? Dressed.DRY_SCRAPS : 0);
	}

	/** The model a body's own renderer draws it with; null for one not built of the game's model parts. */
	private static net.minecraft.client.model.@Nullable Model<?> model(EntityRenderer<?, ?> renderer) {
		return renderer instanceof LivingEntityRenderer<?, ?, ?> living ? living.getModel() : null;
	}

	/** (0.5.23) How far a pinned body slumps forward off its wall (degrees). */
	private static final float PIN_SLUMP = 8.0F;
	/** (0.5.50) Where a body held in one hand is held: its neck (see CorpseEntity#NECK_FRONT). */
	private static final float NECK_FRONT = CorpseEntity.NECK_FRONT, NECK_UP = CorpseEntity.NECK_UP;

	/**
	 * (0.4.42) A dead player's body: the player model, but baked from layers of its own. Entity Model Features finds
	 * models by layer, so Fresh Animations: Player Extension's animations ran on the vanilla player layers as the body was
	 * drawn, after its ragdoll pose (see Ragdoll, Flop), and stood its limbs back up. These layers have none.
	 */
	public static final ModelLayerLocation PLAYER_BODY = new ModelLayerLocation(JaymosKitchen.id("player_corpse"), "main");
	public static final ModelLayerLocation PLAYER_BODY_SLIM = new ModelLayerLocation(JaymosKitchen.id("player_corpse"), "slim");

	private final PlayerModel wide;
	private final PlayerModel slim;
	/**
	 * A dead player's armour, on Kitchen's own layers (as the body is), so animation packs that move a standing player's
	 * armour (Fresh Animations) leave it lying with the body.
	 */
	public static final ArmorModelSet<ModelLayerLocation> PLAYER_ARMOUR = new ArmorModelSet<>(
		new ModelLayerLocation(JaymosKitchen.id("player_corpse"), "helmet"), new ModelLayerLocation(JaymosKitchen.id("player_corpse"), "chestplate"),
		new ModelLayerLocation(JaymosKitchen.id("player_corpse"), "leggings"), new ModelLayerLocation(JaymosKitchen.id("player_corpse"), "boots"));
	/** Drawn chest first, then legs, feet and head, as the game draws a player's armour. */
	private static final EquipmentSlot[] ARMOUR_ORDER = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};
	private final ArmorModelSet<HumanoidModel<AvatarRenderState>> armour;
	private final EquipmentLayerRenderer equipment;

	public CorpseRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.wide = new PlayerModel(context.bakeLayer(PLAYER_BODY), false);
		this.slim = new PlayerModel(context.bakeLayer(PLAYER_BODY_SLIM), true);
		this.armour = ArmorModelSet.bake(PLAYER_ARMOUR, context.getModelSet(), HumanoidModel::new);
		this.equipment = context.getEquipmentRenderer();
	}

	/** A player's armour pieces, as the game builds them, for {@link #PLAYER_ARMOUR}. */
	public static ArmorModelSet<LayerDefinition> playerArmour() {
		return HumanoidModel.createArmorMeshSet(new CubeDeformation(0.5F), new CubeDeformation(1.0F)).map(mesh -> LayerDefinition.create(mesh, 64, 32));
	}

	/** The player model, as vanilla builds it (LayerDefinitions), for {@link #PLAYER_BODY}. */
	public static LayerDefinition playerBody(boolean slim) {
		return LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64);
	}

	@Override
	protected boolean shouldShowName(CorpseEntity corpse, double distanceToCameraSq) {
		// the body (a player's skin, say) is enough to tell who it was
		return false;
	}

	/**
	 * (0.4.45) Falling, the body turns over well outside the corpse's small box, so it isn't cut off at the screen's
	 * edge by that box (see CorpseEntity#shouldRenderAtSqrDistance for distance).
	 */
	@Override
	protected boolean affectedByCulling(CorpseEntity corpse) {
		ClientRagdolls.Track track = ClientRagdolls.get(corpse.getId());
		if (track != null && corpse.carrier() == null) {
			// (0.5.1) a ragdoll, moving or sprawled at rest, reaches well outside the corpse's small box
			return false;
		}
		return !(corpse.isTumbling() || corpse.falling()) && super.affectedByCulling(corpse);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(CorpseEntity corpse, State state, float partialTicks) {
		super.extractRenderState(corpse, state, partialTicks);
		// the corpse's own spot: the body is drawn placed from here (see place), and swings about it (see Flop)
		double baseX = state.x, baseY = state.y, baseZ = state.z;
		state.ragdolled = false;
		state.flip = 90.0F;
		// it burns from the inside (see CorpseEntity#smoulder), not in a sheet of fire
		state.displayFireAnimation = false;
		state.body = null;
		state.bodyRenderer = null;
		state.player = false;
		AnimalFrame.extract(corpse, state, partialTicks);
		if (state.frame != null) {
			return;
		}
		// (only as it lies: one hung, pinned upright, held or dragged would be squashed along its length). A person's body
		// isn't flattened: its flesh burns off its bones instead (FleshBurn), and the bones keep their shape
		state.burnShrink = com.jaymoskitchen.corpse.FleshBurn.person(corpse) || corpse.carrier() != null || corpse.dragger() != null || corpse.pinned() >= 0 || corpse.onHook() || corpse.isPassenger()
			|| corpse.slungOn() != null || corpse.isTumbling() || Wear.flag(corpse.wear(), Wear.STRUNG_BIT) ? 0.0F : corpse.burnShrink();
		state.crumble = corpse.crumble(partialTicks);
		state.sink = Wear.sunk(corpse.wear()) * Wear.SINK_BLOCKS;
		state.crushed = Wear.crushed(corpse.wear());
		state.age = corpse.tickCount + partialTicks;
		float yaw = corpse.getYRot();
		Entity carrier = corpse.carrier();
		state.pose = null;
		state.pinned = carrier == null && corpse.pinned() >= 0;
		if (state.pinned) {
			extractPinned(corpse, state, corpse.pinned(), partialTicks);
			return;
		}
		if (carrier == null && !corpse.isPassenger() && corpse.slungOn() == null) {
			ClientRagdolls.Track track = ClientRagdolls.get(corpse.getId());
			if (track != null) {
				extractPhysical(corpse, state, track, partialTicks);
				return;
			}
		} else {
			// (0.5.53) held, slung or in a cart: its old points are no good any more. Let go of, it's drawn falling from
			// the pose it was held in until its new points come (never from where it lay before it was picked up)
			ClientRagdolls.forget(corpse.getId());
		}
		// dropped and still falling: drawn limp as if carried, turning over as it goes, until it lands
		boolean tumbling = carrier == null && corpse.isTumbling() && !corpse.isPassenger();
		state.carried = carrier != null || tumbling;
		state.inHand = carrier != null && corpse.oneHanded();
		state.tumbling = tumbling;
		state.tumblePitch = tumbling ? corpse.tumblePitch(partialTicks) : 0.0F;
		state.tumbleRoll = tumbling ? corpse.tumbleRoll(partialTicks) : 0.0F;
		if (tumbling) {
			// a carried body faces across the carrier (yaw + 90): the same, from the way it was held
			yaw = corpse.getYRot() - 90.0F;
			state.carryYaw = yaw;
		}
		if (carrier != null) {
			// carried: drawn from the carrier's smooth (per-frame) position and facing, not the per-tick one
			yaw = carrier.getYRot(partialTicks);
			double cx = Mth.lerp(partialTicks, carrier.xo, carrier.getX()), cy = Mth.lerp(partialTicks, carrier.yo, carrier.getY()),
				cz = Mth.lerp(partialTicks, carrier.zo, carrier.getZ());
			Vec3 at = state.inHand ? CorpseEntity.handPosition(carrier, yaw, cx, cy, cz)
				: CorpseEntity.carryPosition(carrier, yaw, cx, cy, cz, corpse.getBbWidth());
			state.handDrop = (float) (at.y - cy);
			state.x = at.x;
			state.y = at.y;
			state.z = at.z;
			state.carryYaw = yaw;
		}
		Entity horse = carrier == null ? corpse.slungOn() : null;
		if (horse != null) {
			// (0.4.49) slung over a horse: limp across its back as if carried, swinging with its stride, turned with it
			state.carried = true;
			state.tumbling = false;
			yaw = horse instanceof net.minecraft.world.entity.LivingEntity living
				? Mth.rotLerp(partialTicks, living.yBodyRotO, living.yBodyRot) : horse.getYRot(partialTicks);
			state.carryYaw = yaw;
		}
		// (0.4.44) a dead player is drawn as the villager MCA draws them as (their genes, hair and clothes), lying like any
		// other villager's body; without one, in their player skin
		Entity look = corpse.isPlayerCorpse() && !CorpseDressing.plain(corpse) ? McaLooks.of(corpse.owner()) : null;
		if (corpse.isPlayerCorpse() && look == null) {
			extractPlayer(corpse, state, carrier, yaw, partialTicks);
			state.avatar.setData(Severed.KEY, Severed.of(corpse.missing(), Wear.hidden(corpse.wear())));
			Dressed.mark(state.avatar, paint(corpse));
			Swell.mark(corpse, state.avatar, state.avatar.skin.model() == PlayerModelType.SLIM ? slim : wide);
			physics(corpse, state, state.avatar, baseX, baseY, baseZ, partialTicks);
			return;
		}
		Entity body = look != null ? look : corpse.clientBody(yaw);
		if (body == null) {
			return;
		}
		if (look != null) {
			corpse.placeBody(look, yaw);
		}
		state.bodyHeight = body.getBbHeight();
		state.bodyWidth = body.getBbWidth();
		EntityRenderer<? super Entity, ?> renderer = this.entityRenderDispatcher.getRenderer(body);
		Object kindOfRenderer = renderer;
		if (state.carried) {
			state.bodyHeight = body.getBbHeight();
			// four-legged animals go belly down across the arms, whatever their size; humanoids (and other tall bodies)
			// on their backs
			boolean fourLegged = kindOfRenderer instanceof LivingEntityRenderer<?, ?, ?> living
				&& living.getModel().root().hasChild("right_front_leg");
			boolean humanoid = kindOfRenderer instanceof LivingEntityRenderer<?, ?, ?> living
				&& living.getModel().root().hasChild("right_arm");
			state.tall = !fourLegged && !chainBody(corpse) && (humanoid || body.getBbHeight() > body.getBbWidth() * 1.1F);
			// tall bodies face away before being laid back; long bodies lie across the arms; (0.5.50) one held in the
			// hand faces the way the carrier does, then hangs head up
			corpse.placeBody(body, state.tall || state.inHand ? yaw : yaw + 90.0F);
		}
		if (!state.carried && (kindOfRenderer instanceof SpiderRenderer<?> || kindOfRenderer instanceof SilverfishRenderer
			|| kindOfRenderer instanceof EndermiteRenderer)) {
			// these die flipping onto their backs, pivoting at the feet, which buries the body: lift it out
			state.y += body.getBbHeight();
			state.flip = 180.0F;
		} else if (!state.carried) {
			// the rest keel over sideways from the feet (toward yaw's (cos, sin)): shift back so the body's middle,
			// not its feet, sits over the corpse (the middle of the butcher block)
			float half = body.getBbHeight() / 2.0F;
			float radians = yaw * Mth.DEG_TO_RAD;
			state.x -= Mth.cos(radians) * half;
			state.z -= Mth.sin(radians) * half;
		}
		EntityRenderState bodyState = lookState(corpse, body, look, renderer, partialTicks);
		state.sprawled = false;
		if (bodyState instanceof LivingEntityRenderState living) {
			living.hasRedOverlay = false;
			// fallen over on the ground; carried, it's posed by hand instead (see submit)
			living.deathTime = state.carried ? 0.0F : Math.max(living.deathTime, 20.0F);
			if (!state.carried && kindOfRenderer instanceof LivingEntityRenderer<?, ?, ?> livingRenderer
				&& livingRenderer.getModel() instanceof HumanoidModel<?>) {
				// humanoids (zombies, piglins, skeletons...) sprawl flat like a player's body, not keeled over
				Ragdoll ragdoll = Ragdoll.of(corpse.poseSeed());
				living.setData(Ragdoll.KEY, ragdoll);
				state.ragdolled = true;
				living.deathTime = 0.0F;
				living.walkAnimationPos = 0.0F;
				living.walkAnimationSpeed = 0.0F;
				state.sprawled = true;
				state.faceUp = ragdoll.faceUp();
				state.bodyHeight = body.getBbHeight();
				state.yaw = yaw;
				// undo the keel-over offset: it lies centred on the corpse
				float half = body.getBbHeight() / 2.0F;
				float radians = yaw * Mth.DEG_TO_RAD;
				state.x += Mth.cos(radians) * half;
				state.z += Mth.sin(radians) * half;
			}
			if (!state.carried && body instanceof net.minecraft.world.entity.animal.fish.AbstractFish) {
				// a fish already flops onto its side out of water (its renderer does it); the death roll on top of that
				// would sink it into the ground
				living.deathTime = 0.0F;
				living.walkAnimationSpeed = 0.0F;
				living.ageInTicks = corpse.poseSeed() % 100;
				unshift(state, body, yaw);
			} else if (!state.carried && body instanceof net.minecraft.world.entity.animal.squid.Squid) {
				// a squid slumps flat on its side, tentacles splayed along the ground, rather than keeling over from its
				// tentacle tips (which buries it)
				living.deathTime = 0.0F;
				state.sprawled = true;
				state.faceUp = (corpse.poseSeed() & 1) == 0;
				state.bodyHeight = body.getBbHeight();
				state.yaw = yaw;
				unshift(state, body, yaw);
			}
			if (state.carried) {
				// limp: limbs hanging free, swinging with the carrier's movement (see Limp)
				living.setData(Limp.KEY, new Limp(corpse.swingBack(partialTicks), corpse.swingLeft(partialTicks)));
				living.walkAnimationPos = 0.0F;
				living.walkAnimationSpeed = 0.0F;
				living.xRot = 0.0F;
				living.yRot = 0.0F;
			}
		}
		bodyState.displayFireAnimation = false;
		if (look != null) {
			// MCA's villager for the player isn't in the world: lit where the corpse lies, not where it was made
			bodyState.lightCoords = state.lightCoords;
		}
		// no name over a body (a zombie player's, say)
		bodyState.nameTag = null;
		bodyState.setData(Severed.KEY, Severed.of(corpse.missing(), Wear.hidden(corpse.wear())));
		com.jaymoskitchen.client.gore.torn.TornBodies.corpse(corpse, bodyState);
		CorpseDressing.body(corpse, bodyState);
		ClosedEyes.mark(bodyState);
		Dressed.mark(bodyState, corpse.dressed() | paint(corpse));
		Swell.mark(corpse, bodyState, model(renderer));
		bodyState.setData(com.jaymoskitchen.client.archery.StuckArrowsLayer.KEY, arrows(corpse));
		state.body = bodyState;
		state.bodyRenderer = renderer;
		physics(corpse, state, bodyState, baseX, baseY, baseZ, partialTicks);
	}

	/** (0.5.23) A body nailed to a wall: standing as it hangs there, facing out at {@code yaw}, no physics. */
	private void extractPinned(CorpseEntity corpse, State state, float yaw, float partialTicks) {
		state.carried = false;
		state.inHand = false;
		state.tumbling = false;
		state.sprawled = false;
		state.ragdolled = false;
		state.tall = true;
		state.player = false;
		state.body = null;
		state.bodyRenderer = null;
		state.yaw = yaw;
		state.anchorX = state.anchorY = state.anchorZ = 0.0F;
		state.tilt.identity();
		state.turn.identity();
		state.move.set(0.0F, 0.0F, 0.0F);
		state.lift[0] = 0.0F;
		Entity look = corpse.isPlayerCorpse() && !CorpseDressing.plain(corpse) ? McaLooks.of(corpse.owner()) : null;
		if (corpse.isPlayerCorpse() && look == null) {
			extractPlayer(corpse, state, null, yaw, partialTicks);
			AvatarRenderState avatar = state.avatar;
			avatar.setData(Ragdoll.KEY, null);
			avatar.setData(Limp.KEY, null);
			avatar.setData(Flop.KEY, null);
			avatar.setData(RagdollPose.KEY, null);
			avatar.setData(Pinned.KEY, Pinned.HANGING);
			avatar.setData(Severed.KEY, Severed.of(corpse.missing(), Wear.hidden(corpse.wear())));
			Dressed.mark(avatar, paint(corpse));
			Swell.mark(corpse, avatar, avatar.skin.model() == PlayerModelType.SLIM ? slim : wide);
			return;
		}
		Entity body = look != null ? look : corpse.clientBody(yaw);
		if (body == null) {
			return;
		}
		if (look != null) {
			corpse.placeBody(look, yaw);
		}
		state.bodyHeight = body.getBbHeight();
		EntityRenderer<? super Entity, ?> renderer = this.entityRenderDispatcher.getRenderer(body);
		EntityRenderState bodyState = lookState(corpse, body, look, renderer, partialTicks);
		if (bodyState instanceof LivingEntityRenderState living) {
			living.hasRedOverlay = false;
			living.deathTime = 0.0F;
			living.walkAnimationPos = 0.0F;
			living.walkAnimationSpeed = 0.0F;
			living.xRot = 0.0F;
			living.yRot = 0.0F;
		}
		bodyState.displayFireAnimation = false;
		if (look != null) {
			bodyState.lightCoords = state.lightCoords;
		}
		bodyState.nameTag = null;
		bodyState.setData(Severed.KEY, Severed.of(corpse.missing(), Wear.hidden(corpse.wear())));
		com.jaymoskitchen.client.gore.torn.TornBodies.corpse(corpse, bodyState);
		CorpseDressing.body(corpse, bodyState);
		bodyState.setData(Pinned.KEY, Pinned.HANGING);
		ClosedEyes.mark(bodyState);
		Dressed.mark(bodyState, corpse.dressed() | paint(corpse));
		Swell.mark(corpse, bodyState, model(renderer));
		bodyState.setData(com.jaymoskitchen.client.archery.StuckArrowsLayer.KEY, arrows(corpse));
		state.body = bodyState;
		state.bodyRenderer = renderer;
	}

	/**
	 * (0.5.37) {@code body}'s render state; a dead player's look ({@code look}, MCA's villager for them) wears the tags
	 * they died with while it's taken ({@link CorpseEntity#lookTags}: a Bio-built's form, so whoever draws that look draws
	 * the form they died in, Andy: "it should always look the way it did when the player died"), and then sheds them,
	 * since MCA draws the living player from the same villager.
	 */
	private static EntityRenderState lookState(CorpseEntity corpse, Entity body, @Nullable Entity look, EntityRenderer<? super Entity, ?> renderer,
		float partialTicks) {
		List<String> tags = look != null && body == look ? corpse.lookTags() : List.of();
		List<String> added = new ArrayList<>();
		for (String tag : tags) {
			if (body.addTag(tag)) {
				added.add(tag);
			}
		}
		try {
			EntityRenderState made = renderer.createRenderState(body, partialTicks);
			if (made instanceof com.geckolib.renderer.base.GeoRenderState geo) {
				// (Andy 2026-11-30: "the new mobs drop with a red tint") GeckoLib keeps the red of the dying in its own data,
				// not in hasRedOverlay
				geo.addGeckolibData(com.geckolib.constant.DataTickets.PACKED_OVERLAY, OverlayTexture.NO_OVERLAY);
			}
			return made;
		} finally {
			for (String tag : added) {
				body.removeTag(tag);
			}
		}
	}

	/**
	 * (0.5.1) A body lying free: drawn where its ragdoll's points are this frame. The model is drawn standing at the
	 * corpse's own spot, then moved onto the ragdoll by {@link RagdollPose#body}; the limbs follow the physics.
	 */
	private void extractPhysical(CorpseEntity corpse, State state, ClientRagdolls.Track track, float partialTicks) {
		state.carried = false;
		state.inHand = false;
		state.tumbling = false;
		state.sprawled = false;
		state.ragdolled = false;
		state.tall = false;
		state.player = false;
		state.body = null;
		state.bodyRenderer = null;
		state.anchorX = state.anchorY = state.anchorZ = 0.0F;
		state.tilt.identity();
		state.turn.identity();
		state.move.set(0.0F, 0.0F, 0.0F);
		state.lift[0] = 0.0F;
		// (0.5.16) a dead animal settles onto its side, not propped belly down on its legs
		RagdollPose pose = RagdollPose.of(track.rig, track.drawn(partialTicks), state.x, state.y, state.z,
			track.side(partialTicks), track.sideUp(), false, com.jaymoskitchen.corpse.Corpses.isBird(corpse.sourceType()),
			track.spin(partialTicks), track.loose(partialTicks), track.slope(partialTicks)).bend(track.drawnBends(partialTicks));
		state.pose = pose;
		Entity look = corpse.isPlayerCorpse() && !CorpseDressing.plain(corpse) ? McaLooks.of(corpse.owner()) : null;
		if (corpse.isPlayerCorpse() && look == null) {
			extractPlayer(corpse, state, null, 0.0F, partialTicks);
			AvatarRenderState avatar = state.avatar;
			avatar.setData(Ragdoll.KEY, null);
			avatar.setData(Flop.KEY, null);
			pose.sized(track.pixel(null), track.settles(partialTicks)).steadied(track, partialTicks);
			avatar.setData(RagdollPose.KEY, pose);
			avatar.setData(Severed.KEY, Severed.of(corpse.missing(), Wear.hidden(corpse.wear())));
			Dressed.mark(avatar, paint(corpse));
			Swell.mark(corpse, avatar, avatar.skin.model() == PlayerModelType.SLIM ? slim : wide);
			return;
		}
		Entity body = look != null ? look : corpse.clientBody(0.0F);
		if (body == null) {
			return;
		}
		if (look != null) {
			corpse.placeBody(look, 0.0F);
		}
		EntityRenderer<? super Entity, ?> renderer = this.entityRenderDispatcher.getRenderer(body);
		if (renderer instanceof LivingEntityRenderer<?, ?, ?> living && living.getModel().root().hasChild("right_middle_front_leg")) {
			// (0.5.19) a dead spider rolls onto its back, legs curled up
			pose = RagdollPose.of(track.rig, track.points(partialTicks), state.x, state.y, state.z, track.side(partialTicks),
				track.sideUp(), true);
			state.pose = pose;
		}
		if (body instanceof LivingEntity living) {
			pose.sized(track.pixel(living), track.settles(partialTicks)).steadied(track, partialTicks);
		}
		EntityRenderState bodyState = lookState(corpse, body, look, renderer, partialTicks);
		if (bodyState instanceof LivingEntityRenderState living) {
			// standing, facing front, nothing flinching: the physics does all the posing
			living.hasRedOverlay = false;
			living.deathTime = 0.0F;
			living.bodyRot = 0.0F;
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			living.walkAnimationPos = 0.0F;
			living.walkAnimationSpeed = 0.0F;
		}
		bodyState.displayFireAnimation = false;
		if (look != null) {
			bodyState.lightCoords = state.lightCoords;
		}
		bodyState.nameTag = null;
		bodyState.setData(Severed.KEY, Severed.of(corpse.missing(), Wear.hidden(corpse.wear())));
		com.jaymoskitchen.client.gore.torn.TornBodies.corpse(corpse, bodyState);
		CorpseDressing.body(corpse, bodyState);
		ClosedEyes.mark(bodyState);
		int dressing = corpse.dressed() | paint(corpse);
		if ((dressing & CorpseEntity.DRESSED_GUTTED) != 0 && !StreamerSafe.on() && body instanceof LivingEntity mob
				&& renderer instanceof LivingEntityRenderer<?, ?, ?>) {
			AnimalFrame.inside(state, mob);
			dressing |= Dressed.OPEN_RIBS;
		}
		Dressed.mark(bodyState, dressing);
		Swell.mark(corpse, bodyState, model(renderer));
		bodyState.setData(com.jaymoskitchen.client.archery.StuckArrowsLayer.KEY, arrows(corpse));
		// (0.5.40) whatever the ragdoll doesn't drive (a vulture's wings and neck, a modded mob's legs) hangs loose
		pose.loosen(com.jaymoskitchen.client.ragdoll.LooseParts.motion(corpse), state.age, !corpse.isTumbling(),
			bodyState instanceof LivingEntityRenderState living ? living.scale : 1.0F);
		bodyState.setData(RagdollPose.KEY, pose);
		state.body = bodyState;
		state.bodyRenderer = renderer;
	}

	/**
	 * (0.4.39) Runs the body's ragdoll physics (see Flop) and hands this frame's result to the drawing: where the body
	 * is placed now (relative to the corpse's spot) is what it swings from the next time it changes pose.
	 */
	private void physics(CorpseEntity corpse, State state, EntityRenderState bodyState, double baseX, double baseY, double baseZ,
		float partialTicks) {
		Flop flop = Flop.of(corpse);
		Flop.Layout layout = state.tumbling ? Flop.Layout.TUMBLING : state.carried ? Flop.Layout.CARRIED : Flop.Layout.LYING;
		boolean onGround = !state.carried && (state.player || state.ragdolled);
		flop.update(corpse, layout, onGround, state.faceUp, state.bodyHeight);
		state.anchorX = (float) (baseX - state.x);
		state.anchorY = (float) (baseY - state.y);
		state.anchorZ = (float) (baseZ - state.z);
		Matrix4f placement = placement(state);
		if (layout == Flop.Layout.LYING) {
			// just died: it falls from where the dying mob was last drawn, keeled over on its side at the corpse's spot
			flop.fallFrom(new Matrix4f().rotateY((180.0F - corpse.getYRot()) * Mth.DEG_TO_RAD).rotateZ(state.flip * Mth.DEG_TO_RAD));
		}
		flop.placed(placement, baseX, baseY, baseZ, partialTicks, state.tilt, state.move, state.turn, state.lift);
		bodyState.setData(Flop.KEY, new Flop.Frame(flop, partialTicks));
		// (0.5.40) and whatever its limp pose doesn't hang (a vulture's wings and neck, a modded mob's legs) hangs loose,
		// placed as the body's own renderer would stand it (it turns it half round itself)
		bodyState.setData(com.jaymoskitchen.client.ragdoll.LooseParts.KEY, new com.jaymoskitchen.client.ragdoll.LooseParts.Frame(
			com.jaymoskitchen.client.ragdoll.LooseParts.motion(corpse), new Matrix4f(placement).rotateY(-Mth.PI), state.age,
			layout == Flop.Layout.LYING, bodyState instanceof LivingEntityRenderState living ? living.scale : 1.0F,
			// (0.5.50) a snake off the ground lies draped over the arms (or the horse, or nothing as it falls)
			state.carried && chainBody(corpse) ? new com.jaymoskitchen.client.ragdoll.LooseParts.Drape(state.carryYaw,
				corpse.swingBack(partialTicks), corpse.swingLeft(partialTicks), state.inHand ? state.handDrop : 0.0F,
				-state.anchorX, -state.anchorY, -state.anchorZ) : null));
	}

	/** (0.5.50) A body with a chain ragdoll (a snake): long and bendy, see {@code RagdollShapes.CHAIN}. */
	private static boolean chainBody(CorpseEntity corpse) {
		net.minecraft.world.entity.EntityType<?> type = corpse.isPlayerCorpse() ? null : corpse.sourceType();
		return type != null && type.builtInRegistryHolder().is(com.jaymoskitchen.ragdoll.RagdollShapes.CHAIN);
	}

	/** Where the body is placed (its feet, facing as drawn), relative to the corpse's own spot. */
	private static Matrix4f placement(State state) {
		PoseStack poseStack = new PoseStack();
		poseStack.translate(-state.anchorX, -state.anchorY, -state.anchorZ);
		flatten(state, poseStack);
		place(state, poseStack);
		Matrix4f placement = new Matrix4f(poseStack.last().pose());
		if (!state.player && state.body instanceof LivingEntityRenderState living) {
			// the body's own renderer then turns it to face its way, and over as it dies
			placement.rotateY((180.0F - living.bodyRot) * Mth.DEG_TO_RAD);
			if (living.deathTime > 0.0F) {
				float fall = Math.min(1.0F, Mth.sqrt((living.deathTime - 1.0F) / 20.0F * 1.6F));
				placement.rotateZ(fall * state.flip * Mth.DEG_TO_RAD);
			}
		}
		return placement;
	}

	/** Undoes the keel-over offset: the body lies centred on the corpse. */
	private static void unshift(State state, Entity body, float yaw) {
		float half = body.getBbHeight() / 2.0F;
		float radians = yaw * Mth.DEG_TO_RAD;
		state.x += Mth.cos(radians) * half;
		state.z += Mth.sin(radians) * half;
	}

	/** A dead player: their skin, sprawled where they fell (see {@link Ragdoll}), or hanging limp when carried. */
	private static void extractPlayer(CorpseEntity corpse, State state, @Nullable Entity carrier, float yaw, float partialTicks) {
		state.player = true;
		state.yaw = yaw;
		state.bodyHeight = 1.8F;
		state.tall = true;
		AvatarRenderState avatar = state.avatar;
		avatar.skin = Skins.of(corpse.owner());
		avatar.showCape = false;
		avatar.lightCoords = state.lightCoords;
		avatar.outlineColor = state.outlineColor;
		avatar.walkAnimationPos = 0.0F;
		avatar.walkAnimationSpeed = 0.0F;
		avatar.yRot = 0.0F;
		avatar.xRot = 0.0F;
		avatar.setData(Ragdoll.KEY, null);
		avatar.setData(Limp.KEY, null);
		avatar.setData(Pinned.KEY, null);
		avatar.nameTag = null;
		// (Vanilla+) the armour they died in, lying and swinging with the body
		ItemStack[] worn = corpse.wornArmour();
		System.arraycopy(worn, 0, state.worn, 0, state.worn.length);
		if (state.carried) {
			avatar.setData(Limp.KEY, new Limp(corpse.swingBack(partialTicks), corpse.swingLeft(partialTicks)));
		} else {
			Ragdoll ragdoll = Ragdoll.of(corpse.poseSeed());
			avatar.setData(Ragdoll.KEY, ragdoll);
			state.faceUp = ragdoll.faceUp();
		}
		// its lost limbs drawn as torn stumps (before another mod's dressing, which may say what the body is made of)
		com.jaymoskitchen.client.gore.torn.TornBodies.corpse(corpse, avatar);
		// (0.5.46) whatever another mod dresses the body in (Jaymo's Powers: the costume they died in)
		CorpseDressing.extract(corpse, avatar);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.frame != null) {
			state.frame.submit(state, poseStack, collector);
			return;
		}
		if (state.body == null && !state.player) {
			return;
		}
		poseStack.pushPose();
		// ragdoll physics (see Flop), about the corpse's own spot: bounced up, tipped to lie along the ground under it,
		// and swinging from where it was drawn before into where it's placed now
		poseStack.translate(state.anchorX, state.anchorY + state.lift[0], state.anchorZ);
		poseStack.rotate(state.tilt);
		poseStack.translate(state.move.x(), state.move.y(), state.move.z());
		poseStack.rotate(state.turn);
		poseStack.translate(-state.anchorX, -state.anchorY, -state.anchorZ);
		if (state.crumble > 0.0F && !state.player) {
			// falling apart: shuddering harder as it goes, slumping flatter and sinking into the ground
			float c = state.crumble;
			float shake = 0.04F * c;
			poseStack.translate(Mth.sin(state.age * 2.7F) * shake, -0.35F * c * c, Mth.cos(state.age * 3.1F) * shake);
			poseStack.scale(1.0F + 0.15F * c, 1.0F - 0.6F * c * c, 1.0F + 0.15F * c);
		}
		if (state.sink > 0.0F) {
			// rotting, it settles slowly into the ground
			poseStack.translate(0.0F, -state.sink, 0.0F);
		}
		if (state.crushed) {
			// flattened: wide and thin, about where it lies
			poseStack.scale(CRUSH_WIDE, CRUSH_THIN, CRUSH_WIDE);
		}
		flatten(state, poseStack);
		if (state.pose != null) {
			// (0.5.1) onto the ragdoll, its limbs out of the ground and of each other first
			if (state.player) {
				state.pose.settle((state.avatar.skin.model() == PlayerModelType.SLIM ? slim : wide).root());
			} else if (state.bodyRenderer instanceof LivingEntityRenderer<?, ?, ?> living && !(state.body instanceof LivingEntityRenderState small && small.isBaby)) {
				// (a young one's model is only put in as its renderer draws it)
				state.pose.settle(living.getModel().root());
			}
			poseStack.mulPose(state.pose.body);
		} else {
			place(state, poseStack);
		}
		if (state.player) {
			if (state.pose != null) {
				// as the player renderer turns a standing model (bodyRot 0)
				poseStack.rotate(Axis.YP.rotationDegrees(180.0F));
			}
			// as players are drawn
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			poseStack.translate(0.0F, -1.501F, 0.0F);
			PlayerModel model = state.avatar.skin.model() == PlayerModelType.SLIM ? slim : wide;
			collector.submitModel(model, state.avatar, poseStack, Dressed.texture(model, state.avatar, state.avatar.skin.body().texturePath()), state.lightCoords,
				OverlayTexture.NO_OVERLAY, state.outlineColor);
			// its lost limbs' torn ends' insides (the body's own drawing above drew their skin: TornDraw)
			com.jaymoskitchen.client.gore.torn.TornDraw.submitGore(model, state.avatar, poseStack, collector, state.lightCoords, state.outlineColor);
			submitArmour(state, poseStack, collector);
			CorpseDressing.submit(state.avatar, model, poseStack, collector, state.lightCoords);
		} else if (state.bodyRenderer != null) {
			submitBody(state.bodyRenderer, state.body, poseStack, collector, camera);
			if (state.inside != null) {
				state.inside.submitInside(state, poseStack, collector);
			}
		}
		poseStack.popPose();
	}

	/**
	 * A dead player's armour, on the same pose as the body: every pose set on the body (ragdoll, limp, carried, lost parts)
	 * is set on whatever model is drawn with its state, so the pieces go where the limbs go.
	 */
	private void submitArmour(State state, PoseStack poseStack, SubmitNodeCollector collector) {
		for (EquipmentSlot slot : ARMOUR_ORDER) {
			ItemStack stack = state.worn[slot.getIndex()];
			Equippable equippable = stack.isEmpty() ? null : stack.get(DataComponents.EQUIPPABLE);
			if (equippable == null || equippable.slot() != slot || equippable.assetId().isEmpty()) {
				continue;
			}
			EquipmentClientInfo.LayerType type =
				slot == EquipmentSlot.LEGS ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS : EquipmentClientInfo.LayerType.HUMANOID;
			this.equipment.renderLayers(type, equippable.assetId().get(), this.armour.get(slot), state.avatar, stack, poseStack, collector,
				state.lightCoords, null, state.outlineColor, 1);
		}
	}

	/**
	 * Places the body (drawn from its feet, as its renderer draws it) as it lies: fallen over, sprawled flat, across
	 * someone's arms, or turning over as it falls from them.
	 */
	private static void place(State state, PoseStack poseStack) {
		if (state.pinned) {
			// upright against the wall, slumped a little forward about its own left-right axis (pivoting at the feet)
			float yaw = state.yaw * Mth.DEG_TO_RAD;
			poseStack.rotate(new Quaternionf().rotationAxis(-PIN_SLUMP * Mth.DEG_TO_RAD, -Mth.cos(yaw), 0.0F, -Mth.sin(yaw)));
			if (state.player) {
				poseStack.rotate(Axis.YP.rotationDegrees(180.0F - state.yaw));
			}
			return;
		}
		if (state.tumbling) {
			// falling: it turns over about its middle, end over end and side to side, as fast as it's spinning
			float yaw = state.carryYaw * Mth.DEG_TO_RAD;
			poseStack.translate(0.0F, 0.3F, 0.0F);
			// end over end about the body's own crosswise axis, then rolling about its length
			poseStack.rotate(new Quaternionf().rotationAxis(state.tumblePitch * Mth.DEG_TO_RAD, Mth.cos(yaw), 0.0F, Mth.sin(yaw)));
			poseStack.rotate(new Quaternionf().rotationAxis(state.tumbleRoll * Mth.DEG_TO_RAD, -Mth.sin(yaw), 0.0F, Mth.cos(yaw)));
			poseStack.translate(0.0F, -0.3F, 0.0F);
		}
		if (state.player) {
			if (state.carried) {
				layAcrossArms(state, poseStack);
				poseStack.rotate(Axis.YP.rotationDegrees(180.0F - state.yaw));
			} else {
				// flat on the ground, face up or down, its middle over the corpse
				poseStack.translate(0.0F, 2.0F / 16.0F, 0.0F);
				poseStack.rotate(Axis.YP.rotationDegrees(180.0F - state.yaw));
				poseStack.rotate(Axis.XP.rotationDegrees(state.faceUp ? 90.0F : -90.0F));
				poseStack.translate(0.0F, -0.9F, 0.0F);
			}
		} else if (state.inHand) {
			hangFromHand(state, poseStack);
		} else if (state.carried) {
			layAcrossArms(state, poseStack);
		} else if (state.sprawled) {
			// tipped flat about its side-to-side axis, face up or down, its middle over the corpse
			float radians = state.yaw * Mth.DEG_TO_RAD;
			poseStack.translate(0.0F, 2.0F / 16.0F, 0.0F);
			poseStack.rotate(new Quaternionf().rotationAxis(state.faceUp ? -Mth.HALF_PI : Mth.HALF_PI, Mth.cos(radians), 0.0F,
				Mth.sin(radians)));
			poseStack.translate(0.0F, -state.bodyHeight / 2.0F, 0.0F);
		}
	}

	/**
	 * Carried: on its back across the arms. Rotations are in world space about the carry point (the body's own
	 * renderer then applies its facing). A tall body faces away from the carrier, is tipped back so its face
	 * points up (head toward the carrier), then swung round so it lies across the arms, and centred. A long body
	 * already lies across the arms (it faces sideways): it's just let down so its belly rests on them.
	 */
	/**
	 * (0.5.50) Held by the neck in one hand: the body (standing, facing the carrier's way) turned head up about its neck,
	 * the neck at the hand (the corpse's spot), the rest hanging below it. Its swing comes from Flop, as any carried
	 * body's.
	 */
	private static void hangFromHand(State state, PoseStack poseStack) {
		float yaw = state.carryYaw * Mth.DEG_TO_RAD;
		Vector3f front = new Vector3f(-Mth.sin(yaw), 0.0F, Mth.cos(yaw));
		float length = Math.max(state.bodyWidth, 0.2F), h = state.bodyHeight;
		// the neck, standing: up near the top of the body, toward its front
		Vector3f neck = new Vector3f(front).mul(length * NECK_FRONT).add(0.0F, h * NECK_UP, 0.0F);
		Quaternionf up = new Quaternionf().rotationTo(front, new Vector3f(0.0F, 1.0F, 0.0F));
		Vector3f moved = up.transform(new Vector3f(neck));
		poseStack.translate(-moved.x, -moved.y, -moved.z);
		poseStack.rotate(up);
	}

	private static void layAcrossArms(State state, PoseStack poseStack) {
		float yaw = state.carryYaw * Mth.DEG_TO_RAD;
		// the carrier's right, as a direction in the world
		float rightX = -Mth.cos(yaw);
		float rightZ = -Mth.sin(yaw);
		float h = state.bodyHeight;
		if (state.tall) {
			poseStack.translate(-rightX * h / 2.0F, 0.0F, -rightZ * h / 2.0F);
			poseStack.rotate(new Quaternionf().rotationY(Mth.HALF_PI));
			poseStack.rotate(new Quaternionf().rotationAxis(-Mth.HALF_PI, -rightX, 0.0F, -rightZ));
		} else {
			// belly down across the arms, its legs dangling below them
			poseStack.translate(0.0F, -h * 0.55F, 0.0F);
		}
	}

	@SuppressWarnings("unchecked")
	private static <S extends EntityRenderState> void submitBody(EntityRenderer<?, S> renderer, EntityRenderState state,
		PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		renderer.submit((S) state, poseStack, collector, camera);
	}

	/** (0.5.23) How many arrows to draw in the body and where (null for none). */
	private static int @Nullable [] arrows(CorpseEntity corpse) {
		int total = com.jaymoskitchen.archery.StuckArrows.total(corpse.arrows());
		return total > 0 ? new int[] {total, corpse.getId()} : null;
	}
}
