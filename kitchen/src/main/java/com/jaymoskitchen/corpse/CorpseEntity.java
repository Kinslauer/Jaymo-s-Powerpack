package com.jaymoskitchen.corpse;

import com.jaymoskitchen.HudBars;
import com.jaymoskitchen.Loaded;
import com.jaymoskitchen.compat.RagdollifiedCompat;
import com.jaymoskitchen.horse.CartEntity;
import com.jaymoskitchen.ragdoll.KeelOver;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollNet;
import com.jaymoskitchen.ragdoll.RagdollShapes;
import com.jaymoskitchen.ragdoll.RagdollSnapshot;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A dead mob's body. It looks like the mob, fallen over (clients rebuild the mob from its saved data, see
 * {@code CorpseRenderer}), and holds the loot the mob would have dropped. How it's disposed of depends on its
 * {@link CorpseKind}.
 */
public class CorpseEntity extends Entity {
	/** How the corpse looks: the dead mob's saved data as SNBT, with its type id. */
	private static final EntityDataAccessor<String> LOOK = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.STRING);
	/** Entity id of the player carrying this corpse in front of them, or -1. Never saved: a reload drops it. */
	/** (0.5.31) Entity id of the player dragging this (big) carcass along the ground behind them, or -1. Never saved. */
	private static final EntityDataAccessor<Integer> DRAGGER = SynchedEntityData.defineId(CorpseEntity.class,
		net.minecraft.network.syncher.EntityDataSerializers.INT);
	/** How far out in front its dragger holds it (blocks from the shoulder; 0: trailing), so every side draws it there. */
	private static final EntityDataAccessor<Float> HOLD_OUT = SynchedEntityData.defineId(CorpseEntity.class,
		net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
	/** The point of its ragdoll the dragger has hold of ({@link #nearestGrip}), or -1 (the legs, {@link #defaultGrip}). Never saved. */
	private static final EntityDataAccessor<Integer> GRIP = SynchedEntityData.defineId(CorpseEntity.class,
		net.minecraft.network.syncher.EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> CARRIER = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/** A player's corpse: whose it is (UUID as text, and name), so clients can draw them. */
	private static final EntityDataAccessor<String> OWNER = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.STRING);
	/** How the body lies (clients sprawl it from this); rolled again each time it's set down. */
	/** Dropped from someone's arms and not landed yet: it tumbles limp through the air (see CorpseRenderer). */
	private static final EntityDataAccessor<Boolean> TUMBLING = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.BOOLEAN);
	/** Just died and still keeling over (see KeelOver): clients leave its drawn pose to the points until it's down. */
	private static final EntityDataAccessor<Boolean> KEELING = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.BOOLEAN);
	/** Hung on a meat hook ({@link #hook}): clients draw it as its points hang, never eased onto its side as if lying still. */
	private static final EntityDataAccessor<Boolean> HOOKED = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.BOOLEAN);
	/** (0.5.23) Nailed to a wall by an arrow: the way it faces out from the wall (degrees, 0-359), or -1 when it isn't. */
	private static final EntityDataAccessor<Integer> PINNED = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/** (0.5.23) The arrows still in the body (see StuckArrows): how many, and how many could come out whole, packed. */
	private static final EntityDataAccessor<Integer> ARROWS = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/**
	 * Ragdollified (see RagdollifiedCompat): the entity id of the dying body its ragdoll is playing out, or -1. The corpse
	 * isn't drawn while that ragdoll is, and takes its place where it came to rest.
	 */
	private static final EntityDataAccessor<Integer> ORIGIN = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/** (0.5.23) How often (ticks) a pinned body checks the wall behind it is still there. */
	private static final int PIN_CHECK_TICKS = 20;
	private static final EntityDataAccessor<Integer> POSE = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/**
	 * (Andy 2026-12-01) How many times it's been rolled over from the body menu: a body drawn lying on its side (an animal)
	 * turns over onto its other side as everyone draws it ({@link #rollSide}, RagdollRig#tie).
	 */
	private static final EntityDataAccessor<Integer> ROLLS = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	private static final EntityDataAccessor<String> OWNER_NAME = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.STRING);
	/** How an animal's body was killed ({@link CleanKill}, "clean" for a clean kill; empty for any other body), for its name. */
	private static final EntityDataAccessor<String> KILL = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.STRING);
	/**
	 * (0.5.37, Andy: a player's corpse "should always look the way it did when the player died") The dead player's own
	 * tags that carry their look ({@link #LOOK_TAG_PREFIXES}: Kingdoms' heritage and Bio-built form), space-separated, so
	 * the body keeps them whatever the player becomes after. Kitchen only carries them; the client puts them on the body
	 * as it's drawn ({@link #lookTags}), for whoever draws the look to read.
	 */
	private static final EntityDataAccessor<String> LOOK_TAGS = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.STRING);
	/** Which of a dead player's tags are kept for their look. */
	static final String[] LOOK_TAG_PREFIXES = {"jaymoskingdoms_heritage_", "jaymoskingdoms_bio_", Corpses.CLEAN_TAG};
	/**
	 * Andy (2026-11-25): "if it cannot be opened or has nothing left the context hint for that button should disappear".
	 * What a tap (once the arrows are out) does to it now, so the hint by the crosshair only offers what will happen:
	 * {@link #TAP_NOTHING}, {@link #TAP_LOOT} (the loot screen, or a fish's or a machine's loot) or {@link #TAP_BONE}
	 * (a picked-clean skeleton gives up a bone). Kept by the server every {@link #TAP_CHECK_TICKS}.
	 */
	private static final EntityDataAccessor<Integer> TAP = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	public static final int TAP_NOTHING = 0, TAP_LOOT = 1, TAP_BONE = 2;
	/** On a dead zombie's bones: they get up as a skeleton at {@link #riseAt} ({@link #bonesRise}). */
	static final String BONES_RISE_TAG = "jaymoskitchen.bones_rise";
	private static final int TAP_CHECK_TICKS = 5;
	/**
	 * What it still wears of the Frostborn's work or a smith's limbs ({@link CorpseFitted}: its bits), worked out by the
	 * server from its look and kept here, so the loot screen has the same slots on both sides when it opens.
	 */
	private static final EntityDataAccessor<Integer> FITTED = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/** The look {@link #fittedPieces} was read from (reading it rebuilds the body, so it's done once per look). */
	private @Nullable String fittedLook;
	private ItemStack[] fittedPieces = new ItemStack[0];
	/** The look {@link #gearCached} was read from (reading it parses the look, so it's done once per look). */
	private @Nullable String gearLook;
	private boolean gearCached;
	/** A heavy corpse (an iron golem) falling apart once it's been looted (see {@link #crumble}). */
	private static final EntityDataAccessor<Boolean> CRUMBLING = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.BOOLEAN);

	/** (0.4.37) Parts the body lost before it died (see {@link Corpses#missingParts}): not drawn. */
	private static final EntityDataAccessor<Integer> MISSING = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/** How far it's been dressed on the hook, for clients to draw ({@link #DRESSED_SKINNED}, {@link #DRESSED_GUTTED}). */
	private static final EntityDataAccessor<Integer> DRESSED = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	public static final int DRESSED_SKINNED = 1, DRESSED_GUTTED = 2;
	/** Where the belly cut's strokes so far (0 to {@link Gutting#CUT_STROKES}) sit in the dressed number (three bits). */
	public static final int DRESSED_CUT_SHIFT = 2, DRESSED_CUT_MASK = 7;
	/** (0.4.39) The game time it died (0 once reloaded): clients let a fresh body fall into place (see Flop). */
	/** How the body has weathered, painted by clients (see {@link Wear}): charred, rotting, greyed, sunk, frozen, fading, squashed. */
	private static final EntityDataAccessor<Integer> WEAR = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/** How far it has rotted (percent), and {@link #NO_SWELL} if its belly can't swell: {@link #rotShare}, {@link #swell}. */
	private static final EntityDataAccessor<Integer> ROT = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	private static final int NO_SWELL = 128;
	/** Beside it: something has eaten it to the bone somewhere, so bone shows there however the rest dries. */
	private static final int EATEN = 256;
	/** How much of the way to where its swelling should be a body goes each tick on the client, so one cut open goes down, not flat at once. */
	private static final float SWELL_EASE = 0.12F;
	private float swellNow = -1.0F;
	private int swellAt;
	/** How far the fire has flattened the body, 0-100; synced because burnTicks itself is server-side. */
	private static final EntityDataAccessor<Integer> BURN_SHRINK = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	/** The parts whose flesh the fire has burned off a person's body ({@link FleshBurn}), synced for the renderer. */
	private static final EntityDataAccessor<Integer> BURNED_OFF = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	private static final EntityDataAccessor<Long> BORN = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.LONG);
	/**
	 * (0.4.48) Slung over a horse's back ({@link #slingOnto}): the horse's id (-1 for none), which place on its back
	 * (0 just behind the saddle, 1 further back), and when it was thrown up there (game time, for the arc).
	 */
	/**
	 * A dead player's armour as it's drawn on their body (feet, legs, chest, head: {@link #wornArmour}), copied from what
	 * the body carries ({@link #hotbar}) for clients to draw. Andy (Vanilla+, 2026-12-12): "player corpses dont animate the
	 * armor they are wearing". Only the look: the pieces themselves stay in the body's slots.
	 */
	private static final EntityDataAccessor<ItemStack> WORN_FEET = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.ITEM_STACK);
	private static final EntityDataAccessor<ItemStack> WORN_LEGS = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.ITEM_STACK);
	private static final EntityDataAccessor<ItemStack> WORN_CHEST = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.ITEM_STACK);
	private static final EntityDataAccessor<ItemStack> WORN_HEAD = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.ITEM_STACK);
	private static final EntityDataAccessor<Integer> SLUNG = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SLUNG_SLOT = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.INT);
	private static final EntityDataAccessor<Long> SLUNG_AT = SynchedEntityData.defineId(CorpseEntity.class,
		EntityDataSerializers.LONG);
	/**
	 * (0.4.48) Slinging a body over a horse: up to a sheep's size ({@code SLING_WIDTH} by {@code SLING_HEIGHT},
	 * standing), or (0.4.49) a person's (a player, a villager, a zombie: no wider than {@code PERSON_WIDTH}, no taller
	 * than {@code PERSON_HEIGHT}); never a cow or anything bigger. (0.4.49) One to a horse ({@code SLUNG_MAX}).
	 * Over the back it hangs limp as a carried body does, its limbs swinging with the horse's stride. It's thrown up in an arc {@code SLING_ARC} high over
	 * {@code SLING_TICKS}, and lies across the back {@code SLUNG_BACK} behind the middle (the next {@code SLUNG_SPACING}
	 * further back), {@code SLUNG_HEIGHT} of the horse's height up.
	 */
	public static final float SLING_WIDTH = 0.95F, SLING_HEIGHT = 1.35F, PERSON_WIDTH = 0.7F, PERSON_HEIGHT = 2.0F;
	public static final int SLUNG_MAX = 1, SLING_TICKS = 10;
	static final double SLING_ARC = 0.9, SLUNG_BACK = 0.35, SLUNG_SPACING = 0.4, SLUNG_HEIGHT = 0.8;
	/** Where the arc started (each side notes it as it sees the throw), and the horse to find again after a reload. */
	private @Nullable Vec3 slingFrom;
	private java.util.@Nullable UUID slungHorse;

	/**
	 * Animals at most this big (wide and tall, after baby scaling) are small: (0.5.50) carried in one hand by the neck
	 * (a chicken, a rabbit, a snake); bigger ones in both arms. Andy: "You should carry small mobs like that with one
	 * hand, so the snake and chicken would be from the neck". (They used to go in a bag in your pocket.)
	 */
	private static final float POCKET_WIDTH = 0.6F, POCKET_HEIGHT = 0.8F;
	/** (0.5.50) Held in one hand: the hand this far in front of the carrier, to their right, and up (blocks, at 1.95 tall). */
	private static final double HAND_FORWARD = 0.3, HAND_RIGHT = 0.36, HAND_HEIGHT = 0.75;
	/**
	 * (0.5.50) Where a body held in one hand is held: its neck, this share of its length forward and its height up (the
	 * client draws it hanging from there; (0.5.53) let go of, its physics starts the same way).
	 */
	public static final float NECK_FRONT = 0.45F, NECK_UP = 0.75F;
	/** Where a carried corpse sits: this far in front of the carrier, at this height (across the arms). */
	private static final double CARRY_FORWARD = 0.55, CARRY_HEIGHT = 0.9;
	/** (0.4.31) The size of carrier the carry spot is set for (a villager); bigger ones hold it further out and higher. */
	private static final double CARRIER_HALF_WIDTH = 0.3, CARRIER_HEIGHT = 1.95;
	/** Further than this from its carrier (teleported, fell, ...) and it's dropped. */
	private static final double CARRY_LEASH_SQ = 4.0 * 4.0;

	/**
	 * A zombie or skeleton left this long (5 minutes) gets back up. (Andy, 2026-12-09) A player's body no longer does by
	 * itself: only one that died infected gets up, when Kingdoms raises it ({@link Corpses#INFECTED_TAG}, {@link #riseNow}).
	 */
	private static final int REANIMATE_TICKS = 6000;
	/**
	 * Remains (bones left by the rot, an eater or the butcher, {@link Wear#FRAME_BIT}) lie a full in-game day if nobody picks
	 * them clean or knocks them apart, then crumble (Andy's pick, 2026-12-17).
	 */
	private static final int REMAINS_TICKS = 24000;
	/**
	 * A zombie that lay a long while gets up weaker: at its most rotted (or eaten) its health is this share lower and its
	 * pace this share slower. Bared this far ({@link Wear#BARE}), it's bones, and they get up as a skeleton.
	 */
	private static final float ROTTED_HEALTH_LOSS = 0.5F, ROTTED_SPEED_LOSS = 0.3F;
	private static final int BONES_AT_BARE = 3;
	/** The soonest a dead zombie's bones get up as a skeleton, once they're bones (ticks). */
	private static final int BONES_RISE_MIN = 600;
	/** A blow on remains at least this hard grinds the bone it breaks to bone meal (Andy, 2026-12-17). */
	private static final float BONE_MEAL_DAMAGE = 7.0F;
	/** Everything else rots away (to rotten flesh) after 10 minutes. */
	private static final int ROT_TICKS = 12000;
	/**
	 * (Andy, 2026-12-09) Players' bodies and bodies that died infected ({@link Corpses#INFECTED_TAG}) rot this many times
	 * slower than anyone else's (30 minutes): time enough to reach your own body, and for a blighted one to lie till its night.
	 */
	static final int SLOW_ROT = 3;
	/**
	 * Hostile mobs take twice as long to rot (zombies and skeletons get up first); now and then their loot survives.
	 * (0.4.48) Spiders and creepers rot as quickly as anything else ({@code ROT_TICKS}), a creeper into gunpowder
	 * ({@code CREEPER_POWDER_MIN} to {@code CREEPER_POWDER_MAX}) instead of flesh.
	 */
	private static final int HOSTILE_ROT_TICKS = 24000;
	private static final float HOSTILE_LOOT_CHANCE = 0.1F;
	private static final int CREEPER_POWDER_MIN = 1, CREEPER_POWDER_MAX = 2;
	/** Ticks of burning to reduce a corpse to ash. */
	private static final int BURN_TICKS = 300;
	/** A burning ghast corpse wails (its hurt sound) every this many ticks, this loud (1 is normal). */
	private static final int GHAST_WAIL_EVERY = 25;
	private static final float GHAST_WAIL_VOLUME = 4.0F;
	/** A long burn takes this many more ticks to become a small, fully ashen body. */
	private static final int ASH_TICKS = 120;
	/**
	 * A skeleton's body holds together until this many blows land on it, or until nothing is left on it (Andy, 2026-12-12:
	 * "skeletons shouldnt collapse the way they do now as corpses until you hit them a few times or after a search"; it
	 * used to come apart 3.5 s after it died). A crushing blow or a big blast still breaks it at once.
	 */
	static final int HITS_APART = 3;
	/** In lava it goes much faster: this many ticks and it's gone. */
	private static final int LAVA_BURN_TICKS = 30;
	/** Bodies at least this big standing (the smaller of width and height; a ghast is 4) lie as big as they are. */
	private static final float HUGE = 1.9F;
	/** A body this long or tall standing (a giant) is huge too, however narrow: no one's arms take it, nor drag it. */
	private static final float HUGE_LONG = 3.2F;
	/** A body that isn't an animal's is too big to lift past this size standing (a big man in armour still fits). */
	private static final float BIG_WIDTH = 1.0F, BIG_HEIGHT = 2.4F;
	/** The parts a body can lose, as {@link #missing()} bits (the same bits Jaymo's Powers' Dismember uses). */
	public static final int PART_HEAD = 1, PART_RIGHT_ARM = 2, PART_LEFT_ARM = 4, PART_RIGHT_LEG = 8, PART_LEFT_LEG = 16;
	public static final int LIMBS = PART_RIGHT_ARM | PART_LEFT_ARM | PART_RIGHT_LEG | PART_LEFT_LEG, ALL_PARTS = LIMBS | PART_HEAD;
	/**
	 * Jaymo's Powers' split head to toe: the right or left half of the head and trunk is gone (with that side's arm and leg,
	 * which have their own bits). Powers draws the half that's left; nothing here takes or puts back a half.
	 */
	public static final int PART_RIGHT_SIDE = 64, PART_LEFT_SIDE = 128;
	/**
	 * Jaymo's Powers' cut from shoulder to hip: the wedge of trunk above the slant is gone (with the head and that side's arm,
	 * which have their own bits). Powers draws the piece that's left.
	 */
	public static final int PART_RIGHT_DIAGONAL = 256, PART_LEFT_DIAGONAL = 512;
	/**
	 * Andy (2026-12-07): "they should have an option for removal along side arms legs and head in the corpse search screen".
	 * Not a part the body loses but Jaymo's Powers' Reactor Implant set in its chest, cut out with a blade as a part is. Never
	 * in {@link #missing()}: Powers keeps whether one is still in ({@link #reactorIn}).
	 */
	public static final int PART_REACTOR = 1024;
	/**
	 * Not a part it lost but a blaze's or a breeze's rods, fallen free as it died ({@link RodFall}): only ever drawn without
	 * them (from {@link Wear#hidden}), never in {@link #missing()}.
	 */
	public static final int PART_RODS = 2048;
	/** Powers' shares: whether a body still has a Reactor Implant in it, and the cutting of it out. */
	static final String SHARE_REACTOR_IN = "jaymospowers:reactor_in", SHARE_REACTOR_OUT = "jaymospowers:reactor_out";
	/** {@link #nextPart}: not a part but the belly, torn open and its guts pulled out (the body is gutted, nothing is missing). */
	static final int GUTS = 32;
	/**
	 * Struck where it lies, the chance a part is knocked off it for each point of the blow's damage: bare bones, rotten
	 * flesh, and a fresh body under a blade (nothing else cuts one up); never more than {@link #APART_MOST} a blow.
	 */
	private static final net.minecraft.tags.TagKey<EntityType<?>> DISMEMBERABLE = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.ENTITY_TYPE, net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "dismemberable"));
	private static final float APART_BONE = 0.03F, APART_BONE_MIN_DAMAGE = 4.0F, APART_BONE_MOST = 0.45F;
	private static final float APART_ROTTEN = 0.08F, APART_FRESH = 0.035F, APART_MOST = 0.9F;
	/** Clicks needed to work one bone loose from a skeleton corpse. */
	private static final int BONE_PULL_CLICKS = 3;
	/** A burning creeper corpse explodes after this many ticks alight. */
	private static final int CREEPER_FUSE = 160;
	/** A looted heavy corpse falls apart over this many ticks, then it's gone (iron doesn't rot or burn). */
	private static final int CRUMBLE_TICKS = 50;
	/** Axe chops on the butcher block to break an animal down. */
	private static final int CHOPS = 3;
	/**
	 * (0.5.31) Andy: "Picking players and mobs up is too sensitive". Sneak + use with an empty hand is held this long to lift
	 * a body into your arms (ticks); use repeats every {@link #USE_REPEAT} while held, and a gap up to {@link #HOLD_GRACE}
	 * still counts as the same hold.
	 */
	public static final int LIFT_TICKS = 12, USE_REPEAT = 4, HOLD_GRACE = 8;
	/** A plain press of an empty hand let go within this many ticks is a tap: the search. */
	public static final int TAP_TICKS = 4;
	/**
	 * Andy (2026-12-04): "a [right] click hold for .8s starts the drag, the bar should reflect that much quicker speed". An
	 * empty hand's right-click is held on a body this long (ticks) to take hold of it ({@link #takeHoldTick}), the bar filling
	 * evenly from the press and full the moment it's taken hold of.
	 */
	public static final int DRAG_HOLD_TICKS = 16;
	/**
	 * (0.5.31) Andy: "for those larger animals that can't be picked up, they are butchered instead with a knife on the spot,
	 * and the meat/ hide etc, slowly gathered". A big carcass ({@link #tooBigToLift}) is cut up where it lies with a
	 * butchering tool: use held, one piece off it every {@code CUT_TICKS} of work, meat first, then hide and the rest, and
	 * up to {@code CARCASS_BONES} bones once it's bare. All of its loot, but none of the butcher block's extras.
	 */
	public static final int CUT_TICKS = 30, CARCASS_BONES = 2;
	/** Extra bones (at most) a giant or sea beast leaves when it is cut to the bone. */
	public static final int GIANT_BONES = 6;
	/**
	 * (0.5.31) Andy: "Add dragging". A big carcass is lifted no higher than its legs: held use on it drags it along the
	 * ground behind you. You're slowed while you haul it, less the stronger you are ({@link Hauling}). A right-click
	 * anywhere lets go; one on a butcher block within {@code DRAG_TO_TABLE} of the carcass heaves it up onto the table.
	 * Further off than {@code DRAG_LEASH} (caught on something) and it slips from your hands.
	 * (0.5.39) Andy: "dragging anything should ragdoll the target, and tether either one hand for smaller targets, or two
	 * hands for large animals like cows or bears". It stays a ragdoll the whole way: its hind legs (a person's ankles) are
	 * in your hands ({@link #dragHands}), an arm's length ({@code DRAG_ARM}) from your shoulders, and the rest of it drags
	 * and bumps along behind over the ground and whatever's in the way. Any animal too big for a pocket can be dragged.
	 * (0.5.45) Andy: "the drag needs to tether the hand to one part of the mob's body, and keep those two together ... the
	 * mob should move from that single point instead of jumping every movement". One point is held ({@link #gripPoint}),
	 * by one hand or by both together, and each client works the dragged body out itself from the hand it sees
	 * ({@code DragSim}), so the leg never lags behind the hand by the server's round trip.
	 */
	public static final double DRAG_TO_TABLE = 3.0, DRAG_LEASH = 4.5;
	/**
	 * (0.5.39) Your shoulders' height and spread, and your arm's reach to the grip (blocks, at normal size); (0.5.45) as the
	 * player model has them (arm pivots 22 pixels up and 5 out, the hand 10 pixels down the arm), so the leg sits in the
	 * drawn hand.
	 */
	public static final double DRAG_SHOULDER = 1.375, DRAG_SHOULDER_SPREAD = 0.3125, DRAG_ARM = 0.625;
	/** (0.5.39) Wider than this standing (a bear, a horse), a cow-sized carcass, or an animal taller than this (a llama): both hands. */
	public static final float TWO_HANDED_WIDTH = 0.9F, TWO_HANDED_HEIGHT = 1.6F;
	/** (0.5.31) Every this many ticks of hauling, a scrape in the dirt; (0.5.39) only while it moves this fast (blocks a tick). */
	private static final int DRAG_SCRAPE_EVERY = 8;
	/**
	 * Choosing where to take hold: a part you can't get a clear reach to (a wall, a block, the ground between your eye and
	 * it) counts as this much further away (blocks).
	 */
	private static final double GRIP_BLOCKED = 2.0;
	private static final double DRAG_SCRAPE_SPEED = 0.05;

	private CorpseKind kind = CorpseKind.OTHER;
	private List<ItemStack> loot = new ArrayList<>();
	private int bones;
	private int boneTugs;
	private boolean searched;
	/** Its gear has had its wear put on already ({@link #wornGear}), so it isn't worn again. */
	private boolean gearWorn;
	/** Server: the loot screen open on it (shared by everyone looking), or null. Never saved. */
	private @Nullable CorpseLoot looting;
	private int chops;
	/** (0.5.31) A lift being held on it: by whom, since when, and when use last came (game time). Never saved. */
	private java.util.@Nullable UUID liftBy;
	private long liftStart, liftLast;
	/**
	 * Andy (2026-11-20): "right click hold should always be drag, tap can loot". A plain press of an empty hand on it: by
	 * whom, since when, and when use last came (game time). Let go within {@link #TAP_TICKS} it's a tap ({@link #tapped});
	 * held on, it's taken hold of ({@link #takeHold}). Never saved.
	 */
	private java.util.@Nullable UUID pressBy;
	private long pressStart, pressLast;
	/** That press has taken hold of it already, or can't: nothing more till it's let go. */
	private boolean pressOver;
	/** (0.5.31) A big carcass being cut up where it lies: by whom, when use last came, and how far into the next piece (ticks). */
	private java.util.@Nullable UUID cutBy;
	private long cutLast;
	private int cutWork;
	private int burnTicks;
	/** Tied up on a fence post by a lead ({@link Strung}), and the side of the post it hangs on (radians). */
	private @Nullable BlockPos strung;
	private double hangSide;
	/** It fell into lava: it burns away at once, with no bone stage. */
	private boolean lavaBurn;
	/** It has come apart into loose bones already (a skeleton, {@link #collapse}). */
	private boolean collapsed;
	/** Blows that have landed on a skeleton's body ({@link #HITS_APART}). */
	private int knocks;
	/**
	 * Andy's pick (2026-12-17): when a zombie's body gets up (its age, ticks): a random time from {@link #REANIMATE_TICKS}
	 * to {@link #HOSTILE_ROT_TICKS}, set the first time it's asked ({@link #riseAt}). On a dead zombie's bones
	 * ({@link #bonesRise}), when they get up as a skeleton. 0 when not yet set, or for a body that doesn't get up this way.
	 */
	private int riseAt;
	/**
	 * (0.5.51) Hung on a meat hook ({@link Hanging}): the hook (null: not hung), how far the butchering has got
	 * ({@link Hanging#FRESH} on), the bleeding's length and ticks left, the blood put somewhere so far (grate levels),
	 * and how much is still to pool on the ground.
	 */
	private @Nullable BlockPos hook;
	private int butcherStage, bleedTotal, bleedLeft, bloodPoured, spilt;
	/** Knife strokes into taking its skin off ({@link Hanging#SKIN_STROKES}). */
	private int skinStrokes;
	/** Its guts are out (the step after skinning, {@link Hanging}). */
	private boolean gutted;
	/** Gutting by hand ({@link Gutting}): strokes made, work done toward the next, who is at it and when they last were. */
	private int gutStrokes, gutWork;
	private java.util.@Nullable UUID gutBy;
	private long gutLast;
	/** What it gives has been worked out from what's left of it ({@link Yield}), so it isn't done twice. */
	private boolean yielded;
	/** How it died, if that cost it hide or meat ({@link CleanKill}), and whether whoever's working it has been told. */
	private String death = CleanKill.CLEAN;
	private boolean deathTold;
	/** What dying that way cost it, for a practised butcher to save ({@link Hanging#SKILL_SAVES}). */
	private List<ItemStack> spoiled = new ArrayList<>();
	private int age;
	/** Ticks since it started falling apart (both sides count; see {@link #CRUMBLING}). */
	private int crumbleTicks;
	/**
	 * A player's corpse: everything they carried when they died, slot for slot as their inventory had it (the hotbar,
	 * the main inventory, then feet, legs, chest, head and off hand: {@link #INVENTORY_SLOTS}), then what other mods
	 * handed over to stay on the body ({@link #EXTRA_SLOTS}: Kingdoms' harness and hidden blades, Powers' baubles and web
	 * shooters, see {@link PlayerCorpses#keepWith}),
	 * and the hotbar slot they had selected. Still called the hotbar, as it once was only that (Jaymo's Powers reads it by
	 * that name).
	 */
	private final List<ItemStack> hotbar = new ArrayList<>(java.util.Collections.nCopies(PLAYER_SLOTS, ItemStack.EMPTY));
	/** A player's inventory slots that stay on their body: the 36 of the inventory, the four of armour and the off hand. */
	public static final int INVENTORY_SLOTS = 41, EXTRA_SLOTS = 24, PLAYER_SLOTS = INVENTORY_SLOTS + EXTRA_SLOTS;
	/** Where a player's armour sits among {@link #INVENTORY_SLOTS}: feet first, then legs, chest and head. */
	private static final int ARMOUR_SLOT = 36;
	/** For each handed-over piece ({@link #EXTRA_SLOTS}), the parts it's worn on ({@code PART_} bits; 0: the torso). */
	private final int[] extraParts = new int[EXTRA_SLOTS];
	/** Client: the hanging limbs' swing (see {@link #swingLimbs}). */
	private float swingBack, swingBackO, swingBackVel, swingLeft, swingLeftO, swingLeftVel;
	private double lastVx, lastVz;
	/** Client: a falling body's turning over (radians) and how fast it's turning, and how far the air drags its limbs. */
	private boolean tumbling;
	private float tumblePitch, tumblePitchO, tumbleRoll, tumbleRollO, spinPitch, spinRoll, fallTrail;
	/** Client: a jolt from a blow or rummaging, dying away. */
	private static final int JOLT_TICKS = 10;
	private float joltTicks, joltTicksO, joltStrength, joltSide = 1.0F;
	private static final float SWING_STIFFNESS = 0.2F, SWING_DAMPING = 0.86F, SWING_SHOVE = 14.0F;
	/** How far behind the limbs trail per block a tick of speed (a sprint is about 0.28), and each step's jolt. */
	private static final float SWING_TRAIL = 3.2F, SWING_STEP = 0.09F;
	private int selected;
	/** (0.4.35) Who killed it (a UUID, or empty), and whether a player had a hand in it: scavengers leave players' kills alone. */
	private String killer = "";
	private boolean killedByPlayer;
	/** (0.4.35) Bites a scavenger has taken out of it so far (see {@link Scavengers}). */
	private int bites;

	/** Client side: the mob rebuilt from {@link #LOOK}, for drawing. */
	private @Nullable Entity body;

	public CorpseEntity(EntityType<? extends CorpseEntity> type, Level level) {
		super(type, level);
		// a body makes no noise of its own (catching, burning, going out, splashing): only what this class plays
		setSilent(true);
	}

	void setUp(String look, CorpseKind kind, List<ItemStack> loot, int bones) {
		this.entityData.set(POSE, random.nextInt());
		this.entityData.set(LOOK, look);
		this.kind = kind;
		this.loot = new ArrayList<>(loot);
		this.bones = bones;
		refreshDimensions();
	}

	/** A dead player's body, with everything they carried (see {@link #hotbar}) and, for the handed-over pieces, the parts they're worn on. */
	void setUpPlayer(java.util.UUID owner, String name, List<ItemStack> hotbar, int selected, List<Integer> parts) {
		for (int i = 0; i < EXTRA_SLOTS; i++) {
			this.extraParts[i] = i < parts.size() ? parts.get(i) : 0;
		}
		this.entityData.set(POSE, random.nextInt());
		this.entityData.set(LOOK, "{id:\"minecraft:player\"}");
		this.entityData.set(OWNER, owner.toString());
		this.entityData.set(OWNER_NAME, name);
		this.entityData.set(LOOK_TAGS, "");
		this.kind = CorpseKind.PLAYER;
		for (int i = 0; i < this.hotbar.size(); i++) {
			this.hotbar.set(i, i < hotbar.size() ? hotbar.get(i).copy() : ItemStack.EMPTY);
		}
		this.selected = selected;
		syncWornArmour();
		refreshDimensions();
	}

	/** Server: a dead player's armour slots (feet, legs, chest, head, after the 36 of the inventory) told to clients. */
	private void syncWornArmour() {
		EntityDataAccessor<?>[] worn = {WORN_FEET, WORN_LEGS, WORN_CHEST, WORN_HEAD};
		for (int i = 0; i < worn.length; i++) {
			@SuppressWarnings("unchecked")
			EntityDataAccessor<ItemStack> slot = (EntityDataAccessor<ItemStack>) worn[i];
			ItemStack now = isPlayerCorpse() ? this.hotbar.get(ARMOUR_SLOT + i) : ItemStack.EMPTY;
			if (!ItemStack.isSameItemSameComponents(now, this.entityData.get(slot))) {
				this.entityData.set(slot, now.copyWithCount(1));
			}
		}
	}

	/**
	 * Others hear a body land (Jaymo's Kingdoms' body thuds, its stealth pick s4): told the body and {fall in blocks, 1 if it
	 * wears armour}. Null: nobody listens. Set by reflection, so this mod needs nothing of theirs.
	 */
	public static java.util.function.@Nullable BiConsumer<Entity, double[]> landed;
	/** Server: the highest it's been since it last left the ground loose (NaN: on the ground, held, or not falling free). */
	private double fallTop = Double.NaN;

	/** Server, each tick: loose and falling, the height it fell from; landed, those who listen are told ({@link #landed}). */
	private void hearLanding() {
		if (carrier() != null || isPassenger() || isNoGravity() || isInWater() || this.entityData.get(DRAGGER) >= 0) {
			fallTop = Double.NaN;
			return;
		}
		if (!onGround()) {
			fallTop = Double.isNaN(fallTop) ? getY() : Math.max(fallTop, getY());
			return;
		}
		if (!Double.isNaN(fallTop)) {
			double fall = fallTop - getY();
			fallTop = Double.NaN;
			java.util.function.BiConsumer<Entity, double[]> hear = landed;
			if (hear != null && fall > 0.0) {
				boolean armoured = false;
				for (ItemStack worn : wornArmour()) {
					armoured |= !worn.isEmpty();
				}
				hear.accept(this, new double[] {fall, armoured ? 1.0 : 0.0});
			}
		}
	}

	/** Client: the armour a dead player's body is drawn wearing, as {@link #syncWornArmour} sent it: feet, legs, chest, head. */
	public ItemStack[] wornArmour() {
		return new ItemStack[] {this.entityData.get(WORN_FEET), this.entityData.get(WORN_LEGS), this.entityData.get(WORN_CHEST),
			this.entityData.get(WORN_HEAD)};
	}

	/** (0.5.1) Server: its physics body (null while carried, slung or in a cart: those draw it limp instead). */
	private @Nullable CorpseRagdoll ragdoll;

	/** Asleep and pushed by no current, its body reads the water round it again only this often (ticks). */
	private static final int STILL_FLUID_EVERY = 20;
	/** Ticks since the water round it was last read while its body slept. */
	private int stillFluidFor;
	/** The last reading of the water round it pushed it (a current: it's read every tick then, as always). */
	private boolean fluidPushed;

	/**
	 * (Andy's lag pick, 2026-12-18: "let still corpses sleep") The game reads the water round every entity each tick,
	 * and in water that read asks Dynamic Waters for the flow: 10.5 s of the Deck's 15-minute profile went to corpses
	 * alone. A body asleep where no current pushes it reads it again only every {@link #STILL_FLUID_EVERY} ticks; still,
	 * nothing changes between them, and a body that wakes, or one in a current, reads it every tick as before.
	 */
	@Override
	protected boolean updateFluidInteraction() {
		if (ragdoll != null && !fluidPushed && ragdoll.body.asleep() && !level().isClientSide()) {
			if (++stillFluidFor < STILL_FLUID_EVERY) {
				return isInWater() || isInLava();
			}
		}
		stillFluidFor = 0;
		Vec3 before = getDeltaMovement();
		boolean in = super.updateFluidInteraction();
		fluidPushed = !getDeltaMovement().equals(before);
		return in;
	}

	/**
	 * A blast's knockback: a body lying loose is thrown part by part by BlastThrows instead (nearer parts harder, walls
	 * sheltering), so the game's own push on the whole entity is left out.
	 */
	@Override
	public void pushFromExplosion(Vec3 push) {
		if (physicsBody() == null) {
			super.pushFromExplosion(push);
		}
	}

	/** Server: its physics body as it lies now, or null (carried, slung, in a cart, or not yet built). */
	public com.jaymoskitchen.ragdoll.@Nullable RagdollBody physicsBody() {
		CorpseRagdoll doll = this.ragdoll;
		return doll == null ? null : doll.body;
	}
	/** (0.5.1) Its rig, saved with it: shape id (-1 until known), and the standing size it was built for. */
	private int rigShape = -1;
	/** The measured body its rig was built from (MeasuredRig), or null for a guessed shape. */
	@Nullable
	private String rigMeasure;
	private float rigWidth, rigHeight;
	private @Nullable RagdollRig rigCache;
	/** (0.5.1) Points loaded from a save (relative to where it was), put back on the first tick. */
	private float @Nullable [] savedPoints;
	/** Saved sitting against a wall, the wall's face (see {@link CorpseRagdoll#prop}); null once the body is made. */
	private @Nullable Direction savedPropped;

	/** A slim-skinned player's body (or their zombie's): it sounds higher. */
	private boolean slim;

	void setSlim(boolean slim) {
		this.slim = slim;
	}

	boolean slim() {
		// a zombie player's body keeps the zombie's saved voice in its look
		return slim || look().contains("Slim:1b");
	}

	/** The pitch its groans are raised by. */
	private float voice() {
		return slim() ? PlayerCorpses.SLIM_PITCH : 1.0F;
	}

	public boolean isPlayerCorpse() {
		return kind == CorpseKind.PLAYER || "{id:\"minecraft:player\"}".equals(look());
	}

	/** In open daylight where monsters burn (as a zombie or skeleton would, alive). */
	private boolean inSunlight(ServerLevel level) {
		return level.environmentAttributes().getValue(EnvironmentAttributes.MONSTERS_BURN, position())
			&& getLightLevelDependentMagicValue() > 0.5F && !isInWaterOrRain()
			&& level.canSeeSky(BlockPos.containing(getX(), getY() + getBbHeight(), getZ()));
	}

	/** What a body can be wearing or holding, in the order it's taken off. */
	private static final String[] GEAR = {"head", "chest", "legs", "feet", "body", "mainhand", "offhand"};

	/**
	 * Takes one piece of armour (or a held item) off the body and hands it over; it's gone from the body too, since
	 * clients draw the body from its look. Its gear has seen hard use: nearly always badly worn, now and then a good
	 * piece (see {@link #wear}). False
	 * if it has nothing on.
	 */
	private boolean takeGear(ServerLevel level, Player player) {
		ItemStack stack = takeGearPiece();
		if (stack.isEmpty()) {
			return false;
		}
		if (!player.getInventory().add(stack)) {
			spawnAtLocation(level, stack, 0.3F);
		}
		rummaged();
		play(level, SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.9F);
		robbed(player);
		return true;
	}

	/**
	 * (0.5.9) Takes the next piece of gear off the body (worn as {@link #takeGear} says) and returns it, or an empty stack
	 * if it has nothing on.
	 */
	private ItemStack takeGearPiece() {
		CompoundTag tag = parse(look());
		if (tag == null) {
			return ItemStack.EMPTY;
		}
		CompoundTag gear = tag.getCompoundOrEmpty("equipment");
		for (String slot : GEAR) {
			if (!gear.contains(slot)) {
				continue;
			}
			ItemStack stack = ItemStack.CODEC.parse(registryAccess().createSerializationContext(NbtOps.INSTANCE), gear.get(slot))
				.result().orElse(ItemStack.EMPTY);
			gear.remove(slot);
			if (!stack.isEmpty() && stack.isDamageableItem() && !preserved(tag, slot) && !gearWorn) {
				wear(stack, kind == CorpseKind.SKELETON && slot.equals("mainhand"));
			}
			if (gear.isEmpty()) {
				tag.remove("equipment");
			} else {
				tag.put("equipment", gear);
			}
			this.entityData.set(LOOK, tag.toString());
			if (stack.isEmpty()) {
				continue;
			}
			return stack;
		}
		return ItemStack.EMPTY;
	}

	/** (0.5.9) Called when a player takes something off a body (searching it, or a piece of its gear); see {@link #setOnRobbed}. */
	private static java.util.function.@Nullable BiConsumer<Player, Entity> onRobbed;

	/**
	 * (0.5.9) Jaymo's Kingdoms: told whenever a player takes something off a body by hand (its pockets searched, or a piece
	 * of what it wears or holds), so robbing the dead can be a crime. Not for fish, butchering, or a player's own hotbar back.
	 */
	public static void setOnRobbed(java.util.function.BiConsumer<Player, Entity> hook) {
		onRobbed = hook;
	}

	void robbed(Player player) {
		if (onRobbed != null) {
			try {
				onRobbed.accept(player, this);
			} catch (RuntimeException e) {
				com.jaymoskitchen.JaymosKitchen.LOGGER.warn("A corpse-robbing hook failed: {}", e.toString());
			}
		}
	}

	/**
	 * (0.5.9) Robbed by something that isn't a player (Jaymo's Kingdoms: a looter come for the battlefield's dead): its
	 * pockets and everything it wears or holds, worn as {@link #takeGear} would leave them. Nothing from an animal, a fish,
	 * a player's body (their things stay theirs) or an iron one. Returns what was taken (empty if nothing).
	 */
	public List<ItemStack> robBy(Entity robber) {
		List<ItemStack> taken = new ArrayList<>();
		if (!(level() instanceof ServerLevel level) || isRemoved() || !robbable() || looting != null) {
			return taken;
		}
		if (!searched) {
			for (ItemStack stack : loot) {
				if (!stack.isEmpty()) {
					taken.add(stack.copy());
				}
			}
			loot.clear();
			searched = true;
		}
		for (ItemStack piece = takeGearPiece(); !piece.isEmpty(); piece = takeGearPiece()) {
			taken.add(piece);
		}
		if (!taken.isEmpty()) {
			rummaged();
			play(level, SoundEvents.BUNDLE_DROP_CONTENTS, 0.8F);
		}
		return taken;
	}

	/**
	 * Jaymo's Kingdoms' guards looking a body over for stolen goods (Andy, 2026-12-16: "finding it on a dead enemy or npc
	 * absolves you"): takes out of its pockets everything {@code test} likes, any body at all, and gives it back (empty if
	 * nothing, or while someone has its loot screen open).
	 */
	public List<ItemStack> takeWhere(java.util.function.Predicate<ItemStack> test) {
		if (!(level() instanceof ServerLevel level) || isRemoved() || looting != null) {
			return new ArrayList<>();
		}
		List<ItemStack> taken = takeLoot(test);
		if (!taken.isEmpty()) {
			rummaged();
			play(level, SoundEvents.BUNDLE_REMOVE_ONE, 0.7F);
		}
		return taken;
	}

	/**
	 * Jaymo's Kingdoms' looters and muggers at a player's body (Andy, 2026-12-17: "you should be able to run into them later
	 * with pieces of your gear they stole"): up to {@code most} of the things on it {@code worth} rates above nothing, the
	 * best first, taken off it (worn armour drawn off it too) and given back. Empty if it isn't a player's body, nothing on
	 * it is worth anything, or someone has its loot screen open.
	 */
	public List<ItemStack> takeFromPlayerBody(java.util.function.ToIntFunction<ItemStack> worth, int most) {
		List<ItemStack> taken = new ArrayList<>();
		if (!(level() instanceof ServerLevel level) || isRemoved() || !isPlayerCorpse() || looting != null || most <= 0) {
			return taken;
		}
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < this.hotbar.size(); i++) {
			if (!this.hotbar.get(i).isEmpty() && worth.applyAsInt(this.hotbar.get(i)) > 0) {
				slots.add(i);
			}
		}
		slots.sort((a, b) -> Integer.compare(worth.applyAsInt(this.hotbar.get(b)), worth.applyAsInt(this.hotbar.get(a))));
		for (int i = 0; i < slots.size() && taken.size() < most; i++) {
			int slot = slots.get(i);
			taken.add(this.hotbar.get(slot).copy());
			this.hotbar.set(slot, ItemStack.EMPTY);
		}
		if (!taken.isEmpty()) {
			syncWornArmour();
			rummaged();
			play(level, SoundEvents.BUNDLE_DROP_CONTENTS, 0.8F);
		}
		return taken;
	}

	/** Whether a player's body still has anything on it {@code worth} rates above nothing (see {@link #takeFromPlayerBody}). */
	public boolean playerBodyHas(java.util.function.ToIntFunction<ItemStack> worth) {
		if (!isPlayerCorpse()) {
			return false;
		}
		for (ItemStack stack : this.hotbar) {
			if (!stack.isEmpty() && worth.applyAsInt(stack) > 0) {
				return true;
			}
		}
		return false;
	}

	/** (0.5.9) A body that can be robbed at all: not an animal's, a fish's, a player's or a machine's. */
	private boolean robbable() {
		return kind != CorpseKind.ANIMAL && kind != CorpseKind.FISH && kind != CorpseKind.PLAYER && !isPlayerCorpse() && !isMachine() && !isFish();
	}

	/** (0.5.9) The look {@link #hasValuables} last answered for, and its answer. */
	private @Nullable String valuablesLook;
	private boolean lookHasGear;

	/** (0.5.9) Something on it worth a robber's while: unsearched pockets with something in them, or gear still on it. */
	public boolean hasValuables() {
		if (!robbable()) {
			return false;
		}
		if (!searched && !loot.isEmpty()) {
			return true;
		}
		String look = look();
		if (!look.equals(valuablesLook)) {
			CompoundTag tag = parse(look);
			lookHasGear = tag != null && !tag.getCompoundOrEmpty("equipment").isEmpty();
			valuablesLook = look;
		}
		return lookHasGear;
	}

	/** (0.5.9) The dead mob's saved data (its UUID, its name, a Kingdoms folk's realm and role), or null. A fresh copy. */
	public @Nullable CompoundTag lookTag() {
		return parse(look());
	}

	/**
	 * Wears a piece of the body's gear. Andy: "pickups in general should have low durability", so most of it comes off
	 * with {@link #WORN_MIN}-{@link #WORN_MAX} of its durability left and only {@link #GOOD_CHANCE} of the time is it a good
	 * piece ({@link #GOOD_MIN}-{@link #GOOD_MAX}); a skeleton's weapon never has more than half. Jaymo's Kingdoms wears
	 * a disarmed mob's weapons by the same numbers ({@code WornGear}). Never repairs what was already more worn.
	 */
	private void wear(ItemStack stack, boolean skeletonWeapon) {
		if (takenFromAPlayer(stack)) {
			// (a player's own gear, worn by whoever robbed them: it comes back as it went)
			return;
		}
		int max = stack.getMaxDamage();
		float left = random.nextFloat() < GOOD_CHANCE ? GOOD_MIN + random.nextFloat() * (GOOD_MAX - GOOD_MIN)
			: WORN_MIN + random.nextFloat() * (WORN_MAX - WORN_MIN);
		int remaining = Math.max(1, Math.round(max * left));
		if (skeletonWeapon) {
			remaining = Math.min(remaining, Math.max(1, (max - 1) / 2));
		}
		stack.setDamageValue(Math.max(stack.getDamageValue(), max - remaining));
	}

	/** Jaymo's Kingdoms' mark on a thing robbed off a player ({@code jaymoskingdoms:taken}), looked up once; null without Kingdoms. */
	private static net.minecraft.core.component.@Nullable DataComponentType<?> takenMark;
	private static boolean takenMarkLooked;

	private static boolean takenFromAPlayer(ItemStack stack) {
		if (!takenMarkLooked) {
			takenMarkLooked = true;
			takenMark = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.fromNamespaceAndPath("jaymoskingdoms", "taken"));
		}
		return takenMark != null && stack.has(takenMark);
	}

	/** How often a piece of a body's gear comes off in good shape, and how much durability is left either way (see {@link #wear}). */
	private static final float GOOD_CHANCE = 0.02F, WORN_MIN = 0.01F, WORN_MAX = 0.08F, GOOD_MIN = 0.45F, GOOD_MAX = 0.75F;

	/** (0.5.79) The armour slots a body's gear is kept under, boots first (the way {@link #reworkArmour} hands them over). */
	private static final String[] ARMOUR = {"feet", "legs", "chest", "head"};

	/**
	 * (0.5.79) Andy: "i'd like players to pull dirty beaten armor off enemies". For other mods (Jaymo's Powers' blood and
	 * dirt, by reflection or directly): {@code each} is handed every piece of armour the body still wears (with its slot,
	 * 0 boots, 1 leggings, 2 chestplate, 3 helmet) to change in place, as a body dragged through blood, mud or water marks
	 * or washes it; what it changes is kept on the body, and is what comes off it. False if it wears none.
	 */
	public boolean reworkArmour(java.util.function.ObjIntConsumer<ItemStack> each) {
		if (!(level() instanceof ServerLevel)) {
			return false;
		}
		CompoundTag tag = parse(look());
		if (tag == null) {
			return false;
		}
		CompoundTag gear = tag.getCompoundOrEmpty("equipment");
		if (gear.isEmpty()) {
			return false;
		}
		var ops = registryAccess().createSerializationContext(NbtOps.INSTANCE);
		boolean any = false, changed = false;
		for (int i = 0; i < ARMOUR.length; i++) {
			String slot = ARMOUR[i];
			if (!gear.contains(slot)) {
				continue;
			}
			ItemStack stack = ItemStack.CODEC.parse(ops, gear.get(slot)).result().orElse(ItemStack.EMPTY);
			if (stack.isEmpty()) {
				continue;
			}
			any = true;
			ItemStack before = stack.copy();
			each.accept(stack, i);
			if (!ItemStack.matches(before, stack)) {
				net.minecraft.nbt.Tag saved = ItemStack.CODEC.encodeStart(ops, stack).result().orElse(null);
				if (saved != null) {
					gear.put(slot, saved);
					changed = true;
				}
			}
		}
		if (changed) {
			tag.put("equipment", gear);
			this.entityData.set(LOOK, tag.toString());
		}
		return any;
	}

	/** Whether the mob's gear in that slot was something it picked up (vanilla keeps those as they were). */
	private static boolean preserved(CompoundTag look, String slot) {
		return look.getCompoundOrEmpty("drop_chances").getFloatOr(slot, 0.0F) > 1.0F;
	}

	// ---- (0.5.1) ragdoll ---------------------------------------------------------------------------------------------

	/** Server: sends its body's points to one player who just came into range. */
	void sendRagdollTo(net.minecraft.server.level.ServerPlayer player) {
		if (ragdoll != null && carrier() == null) {
			RagdollNet.sendTo(player, this, RagdollSnapshot.of(ragdoll.body));
		}
	}

	/** The rig of its body: the dead mob's real standing size (so babies and scaled mobs fit), a player's 0.6 by 1.8. */
	/** Built like a person (its rig is a humanoid's). */
	boolean humanoid() {
		return rig().shape == RagdollRig.Shape.HUMANOID;
	}

	private RagdollRig rig() {
		if (rigCache == null) {
			if (rigShape < 0 || rigWidth <= 0.0F || rigHeight <= 0.0F) {
				EntityType<?> type = isPlayerCorpse() ? EntityTypes.PLAYER : sourceType();
				float width = 0.6F, height = 1.8F;
				if (type != null && type != EntityTypes.PLAYER) {
					// the mob as it was (a baby, a scaled one), else its type's size
					EntityDimensions standing = rebuild() instanceof LivingEntity mob ? mob.getDimensions(Pose.STANDING)
						: type.getDimensions();
					width = standing.width();
					height = standing.height();
				}
				rigCache = type == null ? RagdollRig.of(RagdollRig.Shape.BOX, 0.5F, 0.4F) : RagdollShapes.rig(type, width, height);
				rigShape = rigCache.shape.ordinal();
				rigWidth = rigCache.width;
				rigHeight = rigCache.height;
				rigMeasure = rigCache.measure;
			} else {
				rigCache = RagdollRig.of(RagdollRig.Shape.byId(rigShape), rigWidth, rigHeight, rigMeasure);
			}
		}
		return rigCache;
	}

	/** Server: starts the body from one already made (a dying mob's, a limp player's). The corpse moves to it. */
	void startRagdoll(RagdollBody body) {
		startRagdoll(body, null);
	}

	/** Server: as above, the body first keeling over as {@code keel} has it (a mob dying on its feet), then falling free. */
	void startRagdoll(RagdollBody body, @Nullable KeelOver keel) {
		this.rigCache = body.rig;
		this.rigShape = body.rig.shape.ordinal();
		this.rigWidth = body.rig.width;
		this.rigHeight = body.rig.height;
		this.rigMeasure = body.rig.measure;
		// just dead: once down, its limbs twitch a few times (Ragdoll Deaths' twitches, Andy's pick), not a reloaded one's
		body.setDead(true, getUUID().getLeastSignificantBits() ^ level().getGameTime());
		this.ragdoll = new CorpseRagdoll(this, body, keel);
	}

	/**
	 * Server: an animal's bones left where its body was (butchered to the bone, eaten bare, rotted away): they lie as the
	 * body lay, from its own points ({@code was}, moving as they moved), or, with none to go by (it hung on a hook), laid
	 * out where they are and let go limp ({@link RagdollBody#slump}). Bare bones don't twitch.
	 */
	void layBones(@Nullable RagdollBody was) {
		RagdollBody body;
		if (was != null && was.rig.shape == rig().shape && was.sane()) {
			body = was.copy();
			this.rigCache = body.rig;
			this.rigShape = body.rig.shape.ordinal();
			this.rigWidth = body.rig.width;
			this.rigHeight = body.rig.height;
			this.rigMeasure = body.rig.measure;
		} else {
			body = lyingBody().slump(poseSeed());
		}
		this.ragdoll = new CorpseRagdoll(this, body);
	}

	/** Still keeling over after dying (synced): its sway and tip are in its points, so nothing eases it onto its side yet. */
	public boolean keeling() {
		return this.entityData.get(KEELING);
	}

	void setKeeling(boolean keeling) {
		if (keeling() != keeling) {
			this.entityData.set(KEELING, keeling);
		}
	}

	/** A body lying where the corpse is, its limbs splayed (face up or down, and how, from its pose seed). */
	RagdollBody lyingBody() {
		boolean faceUp = new java.util.Random(poseSeed()).nextBoolean();
		return RagdollBody.lying(rig(), getX(), getY(), getZ(), getYRot(), faceUp, poseSeed());
	}

	/**
	 * Server: let go of, or set down: the body lies where the corpse is, moving at {@code velocity}. {@code rest}: it
	 * isn't moving at all (set down on a butcher block).
	 */
	private void lieDown(Vec3 velocity, boolean rest) {
		if (!(level() instanceof ServerLevel)) {
			return;
		}
		RagdollBody made = lyingBody();
		if (rest) {
			made.stop();
		} else {
			made.setSpeed(velocity.x, velocity.y, velocity.z);
		}
		this.ragdoll = new CorpseRagdoll(this, made);
		if (rest) {
			// (0.5.24) set down on a butcher table: it stays on it however it flops
			ragdoll.pinOnTable(this);
		}
	}

	/**
	 * (0.5.53) Server: let go of while held (dropped, thrown, or its carrier gone): its physics starts from the pose it
	 * was drawn held in, where it was held, moving at {@code velocity}, and falls however it falls from there. It used to
	 * start sprawled flat (see {@link #lyingBody}), so it snapped into that pose in mid-air. {@code oneHand}: it was
	 * hanging from one hand by the neck, not lying across the arms. Its facing while held is the carrier's plus 90.
	 */
	private void fallFromHold(Vec3 velocity, boolean oneHand) {
		if (!(level() instanceof ServerLevel)) {
			return;
		}
		RagdollBody made = RagdollBody.held(rig(), getX(), getY(), getZ(), getYRot() - 90.0F, oneHand, NECK_FRONT, NECK_UP);
		made.setSpeed(velocity.x, velocity.y, velocity.z);
		this.ragdoll = new CorpseRagdoll(this, made);
		// at once, so watchers never draw the points it had before it was picked up
		ragdoll.send(this);
	}

	/** Free on the server: the body is stepped (made first if there isn't one: loaded, or let go of some other way). */
	private void tickRagdoll(ServerLevel level) {
		ensureRagdoll();
		ragdoll.tick(this, level);
	}

	/** Server: a body for it, if it hasn't one yet (its saved points, or lying where it is). */
	private void ensureRagdoll() {
		if (ragdoll == null) {
			RagdollBody saved = null;
			if (savedPoints != null) {
				saved = new RagdollBody(rig());
				if (!saved.restore(savedPoints, getX(), getY(), getZ())) {
					saved = null;
				}
				savedPoints = null;
			}
			Direction propped = savedPropped;
			savedPropped = null;
			if (saved != null) {
				ragdoll = new CorpseRagdoll(this, saved);
				if (propped != null) {
					// it was sitting against a wall: still there, not sliding off it now gravity's back
					ragdoll.prop(propped);
				}
			} else {
				lieDown(getDeltaMovement(), false);
			}
		}
	}

	void setTumbling(boolean tumbling) {
		this.entityData.set(TUMBLING, tumbling);
	}

	/** Entity events: the body jolts, hard (an axe blow) or lightly (rummaged through); or jerks with a bite torn out of it. */
	private static final byte JOLT_HARD = 70, JOLT_LIGHT = 71, JOLT_TUG = 72, JOLT_TWITCH = 73;
	/** How hard an arrow pulled out twitches the body as drawn (an axe blow's 1, rummaging's 0.3). */
	private static final float TWITCH_DRAWN = 0.2F;
	/** A bite's tug (blocks a tick at the part bitten, toward the eater), a part tearing off's, and how much of it lifts. */
	private static final double TUG = 0.09, TUG_HARD = 0.16, TUG_LIFT = 0.45;
	/** How hard a bite's tug flops the body as drawn (an axe blow's 1). */
	private static final float TUG_DRAWN = 0.6F;

	/** Server: the body jolts with the blow (an axe) or the rummaging (looting it). */
	public void jolt(boolean hard) {
		level().broadcastEntityEvent(this, hard ? JOLT_HARD : JOLT_LIGHT);
		if (ragdoll != null && !level().isClientSide()) {
			// (0.5.1) the body moves too
			ragdoll.jolt(hard, random);
		}
	}

	/**
	 * Server (Andy, 2026-12-09: "they also shift too much when you pull an arrow, they should just shift and twitch in
	 * place"): an arrow pulled out of it. It twitches where it lies, a limb jerking, never shoved along as a jolt would.
	 */
	public void twitch() {
		if (ragdoll != null && !level().isClientSide() && ragdoll.rummagedSitting()) {
			// sat against a wall: it stays sat (CorpseRagdoll#rummagedSitting)
			return;
		}
		level().broadcastEntityEvent(this, JOLT_TWITCH);
		if (ragdoll != null && !level().isClientSide()) {
			ragdoll.twitch(random);
		}
	}

	/**
	 * Server: the body is gone through (its loot screen opened, something taken off it, its pockets emptied): a light
	 * jolt, as {@link #jolt} gives, unless it sits against a wall. Andy (2026-12-12: "looting seated corpses like this
	 * shouldnt make the body jump like it did, they should stay on the wall and only move slightly as you first inspect"):
	 * that jolt knocked it off the wall, so a sat body stays sat, stirred a little the first time only
	 * (CorpseRagdoll#rummagedSitting).
	 */
	void rummaged() {
		if (ragdoll != null && !level().isClientSide() && ragdoll.rummagedSitting()) {
			return;
		}
		jolt(false);
	}

	/**
	 * Server: a bite torn out of it at {@code at} by jaws that came in along {@code in} (flat, unit length): as they rip back
	 * the body jerks after them, the part bitten pulled up toward the eater; harder when a part comes away
	 * ({@code partOff}).
	 */
	public void tug(Vec3 at, Vec3 in, boolean partOff) {
		level().broadcastEntityEvent(this, partOff ? JOLT_HARD : JOLT_TUG);
		if (ragdoll != null && !level().isClientSide()) {
			ragdoll.smack(at, new Vec3(-in.x, TUG_LIFT, -in.z), partOff ? TUG_HARD : TUG);
		}
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == JOLT_HARD || id == JOLT_LIGHT || id == JOLT_TUG || id == JOLT_TWITCH) {
			joltTicks = joltTicksO = JOLT_TICKS;
			joltStrength = id == JOLT_HARD ? 1.0F : id == JOLT_TUG ? TUG_DRAWN : id == JOLT_TWITCH ? TWITCH_DRAWN : 0.3F;
			joltSide = random.nextBoolean() ? 1.0F : -1.0F;
		} else {
			super.handleEntityEvent(id);
		}
	}

	/** Client: how hard it's jolting this frame (0 when still), and the way the jolt rocks it (+1 or -1). */
	public float jolt(float partialTicks) {
		return Mth.lerp(partialTicks, joltTicksO, joltTicks) / JOLT_TICKS * joltStrength;
	}

	/** Client: ticks since the jolt. */
	public float joltTime(float partialTicks) {
		return JOLT_TICKS - Mth.lerp(partialTicks, joltTicksO, joltTicks);
	}

	/** Client: which way the jolt flops it first (+1 or -1). */
	public float joltSide() {
		return joltSide;
	}

	/** The seed for how the body sprawls where it lies. */
	public int poseSeed() {
		return this.entityData.get(POSE);
	}

	/**
	 * Client: a dropped or thrown body falls like a ragdoll. It starts turning over (the way it was let go), the spin
	 * builds the longer and faster it falls (uneven drag on a limp body), and its limbs are dragged up behind it by the
	 * air as it picks up speed, flailing. Nothing holds it level: a long fall turns it over and over.
	 */
	private void tumble() {
		tumblePitchO = tumblePitch;
		tumbleRollO = tumbleRoll;
		swingBackO = swingBack;
		swingLeftO = swingLeft;
		if (!tumbling) {
			tumbling = true;
			tumblePitch = tumblePitchO = tumbleRoll = tumbleRollO = 0.0F;
			java.util.Random seeded = new java.util.Random(poseSeed());
			spinPitch = (0.05F + seeded.nextFloat() * 0.08F) * (seeded.nextBoolean() ? 1.0F : -1.0F);
			spinRoll = (seeded.nextFloat() - 0.5F) * 0.12F;
			fallTrail = 0.0F;
		}
		float falling = (float) Math.max(0.0, yo - getY());
		// falling faster spins it up; the air slows it a little
		spinPitch = (spinPitch + Math.signum(spinPitch) * falling * 0.035F) * 0.985F;
		spinRoll = (spinRoll + Math.signum(spinRoll) * falling * 0.015F) * 0.985F;
		tumblePitch += Mth.clamp(spinPitch, -0.6F, 0.6F);
		tumbleRoll += Mth.clamp(spinRoll, -0.4F, 0.4F);
		// limbs: dragged up behind the fall as it speeds up, flailing as they go
		fallTrail += (Mth.clamp(falling * 5.0F, 0.0F, 2.6F) - fallTrail) * 0.3F;
		swingLeft = fallTrail + Mth.sin(tickCount * 1.3F) * (0.25F + fallTrail * 0.15F);
		swingBack = Mth.sin(tickCount * 0.9F + 0.7F) * (0.45F + fallTrail * 0.2F);
	}

	/** Client: how far a falling body has turned over, end over end and side to side (degrees). */
	public float tumblePitch(float partialTicks) {
		return Mth.lerp(partialTicks, tumblePitchO, tumblePitch) * Mth.RAD_TO_DEG;
	}

	public float tumbleRoll(float partialTicks) {
		return Mth.lerp(partialTicks, tumbleRollO, tumbleRoll) * Mth.RAD_TO_DEG;
	}

	/** Client: how far the hanging limbs have swung, toward the carrier's back and to their left (radians). */
	public float swingBack(float partialTicks) {
		return Mth.lerp(partialTicks, swingBackO, swingBack);
	}

	public float swingLeft(float partialTicks) {
		return Mth.lerp(partialTicks, swingLeftO, swingLeft);
	}

	/**
	 * Client: the limbs of a carried body swing like pendulums. When the body speeds up, slows or swings round as its
	 * carrier turns, they lag behind and swing back, settling under gravity; each step jogs them a little.
	 */
	private void swingLimbs(Entity carrier) {
		swingBackO = swingBack;
		swingLeftO = swingLeft;
		double vx = getX() - xo, vz = getZ() - zo;
		double ax = vx - lastVx, az = vz - lastVz;
		lastVx = vx;
		lastVz = vz;
		float yaw = carrier.getYRot() * Mth.DEG_TO_RAD;
		double forwardX = -Mth.sin(yaw), forwardZ = Mth.cos(yaw);
		double rightX = -Mth.cos(yaw), rightZ = -Mth.sin(yaw);
		float ahead = (float) (ax * forwardX + az * forwardZ);
		float right = (float) (ax * rightX + az * rightZ);
		float speedAhead = (float) (vx * forwardX + vz * forwardZ);
		float speedRight = (float) (vx * rightX + vz * rightZ);
		float stepBack = 0.0F, stepSide = 0.0F;
		if (carrier instanceof LivingEntity walker) {
			// every footfall jolts them (twice a stride), harder the faster the carrier goes
			float phase = walker.walkAnimation.position() * 0.6662F;
			float stride = Math.min(1.2F, walker.walkAnimation.speed());
			stepBack = Mth.sin(phase * 2.0F) * SWING_STEP * stride;
			stepSide = Mth.sin(phase) * SWING_STEP * 0.7F * stride;
		}
		// a damped pendulum: gravity pulls it back to hanging down, the air pushes it out behind as fast as the body
		// moves (most at a sprint), and every change of pace or direction shoves it the other way
		float trailBack = Mth.clamp(speedAhead * SWING_TRAIL, -1.0F, 1.0F);
		float trailLeft = Mth.clamp(speedRight * SWING_TRAIL, -1.0F, 1.0F);
		swingBackVel += -SWING_STIFFNESS * (swingBack - trailBack) + ahead * SWING_SHOVE + stepBack;
		swingLeftVel += -SWING_STIFFNESS * (swingLeft - trailLeft) + right * SWING_SHOVE + stepSide;
		swingBackVel *= SWING_DAMPING;
		swingLeftVel *= SWING_DAMPING;
		swingBack = Mth.clamp(swingBack + swingBackVel, -1.4F, 1.4F);
		swingLeft = Mth.clamp(swingLeft + swingLeftVel, -1.4F, 1.4F);
	}

	/** Everything a dead player carried, taken off the body for them to have again (a rebirth); the body keeps none. */
	public List<ItemStack> takeHotbar() {
		List<ItemStack> taken = new ArrayList<>();
		for (int i = 0; i < this.hotbar.size(); i++) {
			if (!this.hotbar.get(i).isEmpty()) {
				taken.add(this.hotbar.get(i));
				this.hotbar.set(i, ItemStack.EMPTY);
			}
		}
		return taken;
	}

	public String ownerId() {
		return this.entityData.get(OWNER);
	}

	public Optional<java.util.UUID> owner() {
		try {
			return Optional.of(java.util.UUID.fromString(ownerId()));
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	public String ownerName() {
		return this.entityData.get(OWNER_NAME);
	}

	/** (0.5.37) Keeps {@code player}'s look-bearing tags on their body, as they were at death. */
	void keepLookTags(net.minecraft.world.entity.player.Player player) {
		StringBuilder kept = new StringBuilder();
		for (String tag : player.entityTags()) {
			for (String prefix : LOOK_TAG_PREFIXES) {
				if (tag.startsWith(prefix) && tag.indexOf(' ') < 0) {
					kept.append(kept.isEmpty() ? "" : " ").append(tag);
					break;
				}
			}
		}
		this.entityData.set(LOOK_TAGS, kept.toString());
	}

	/** (0.5.37) The dead player's look-bearing tags, as they were at death (none for any other body). */
	public List<String> lookTags() {
		String tags = this.entityData.get(LOOK_TAGS);
		return tags.isEmpty() ? List.of() : List.of(tags.split(" "));
	}

	public String look() {
		return this.entityData.get(LOOK);
	}

	/** Client: which parts a blade took off the body before it died ({@link Corpses#CLEAN_TAG}), read once; -1 until then. */
	private int cleanCuts = -1;

	/**
	 * Client side: the parts (bits as {@link #missing}) a blade took off this body before it died, so their stumps are drawn
	 * cut clean; the rest were torn off. From a player's kept tags ({@link #lookTags}), or the tags in a mob's look.
	 */
	public int cleanCuts() {
		if (this.cleanCuts < 0) {
			java.util.Collection<String> tags;
			if (isPlayerCorpse()) {
				tags = lookTags();
			} else {
				Entity body = clientBody();
				tags = body == null ? List.of() : body.entityTags();
			}
			int clean = 0;
			for (int i = 0; i < Corpses.PARTS.length; i++) {
				if (tags.contains(Corpses.CLEAN_TAG + Corpses.PARTS[i])) {
					clean |= 1 << i;
				}
			}
			this.cleanCuts = clean;
		}
		return this.cleanCuts;
	}

	/** (0.5.5) Who this was when alive (the dead mob's own id, from its look), so its grave can be found. */
	public Optional<java.util.UUID> deadId() {
		CompoundTag tag = parse(look());
		return tag == null ? Optional.empty() : tag.read("UUID", net.minecraft.core.UUIDUtil.CODEC);
	}

	/** (0.5.5) A villager's body (vanilla's, MCA's, a wandering trader). */
	public boolean isVillager() {
		EntityType<?> type = sourceType();
		return type != null && type.builtInRegistryHolder().is(Corpses.VILLAGERS);
	}

	/** How the body has weathered ({@link Wear}). */
	public int wear() {
		return this.entityData.get(WEAR);
	}

	/**
	 * Jaymo's Powers (its {@code CorpseArteries}): the body bled out through its stumps goes pale, its grey wash
	 * ({@link Wear#GREY}) at least {@code level} (0 to {@link Wear#LEVELS}). Like rot's grey, it never comes back.
	 */
	public void pale(int level) {
		int wear = wear();
		int now = Wear.with(wear, Wear.GREY, Math.max(Math.min(level, Wear.LEVELS), Wear.get(wear, Wear.GREY)));
		if (now != wear) {
			setWear(now);
		}
	}

	void setWear(int wear) {
		if (wear != this.entityData.get(WEAR)) {
			this.entityData.set(WEAR, wear);
		}
	}

	/** How far it has rotted, 0 (fresh) to 1 (bones). Synced for the renderer. */
	public float rotShare() {
		return (this.entityData.get(ROT) & NO_SWELL - 1) / 100.0F;
	}

	/** Whether bone shows on it because something ate it there, not because it rotted. */
	public boolean eatenInto() {
		return (this.entityData.get(ROT) & EATEN) != 0;
	}

	/** Client: how swollen it's drawn now, 0 to 1 ({@link Wear#swelling}), easing down once something lets the gas out. */
	public float swell() {
		float want = (this.entityData.get(ROT) & NO_SWELL) != 0 ? 0.0F : Wear.swelling(rotShare());
		if (swellNow < 0.0F) {
			swellNow = want;
		} else if (tickCount != swellAt) {
			swellNow += (want - swellNow) * Math.min(1.0F, SWELL_EASE * Math.max(1, tickCount - swellAt));
		}
		swellAt = tickCount;
		return swellNow;
	}

	/** Server ({@link Decay}): it has rotted this far. Its belly bursts, heard close by, as it passes {@link Wear#BURST_AT}. */
	void setRot(float share, boolean swells) {
		int now = Mth.clamp(Math.round(share * 100.0F), 0, 100) | (swells ? 0 : NO_SWELL);
		int all = this.entityData.get(ROT), was = all & ~EATEN;
		if (now == was) {
			return;
		}
		this.entityData.set(ROT, now | all & EATEN);
		int burst = Math.round(Wear.BURST_AT * 100.0F);
		if (swells && was < burst && was >= Math.round(Wear.SWELL_FROM * 100.0F) && now >= burst && level() instanceof ServerLevel level) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 0.5F, 0.55F);
		}
	}

	int age() {
		return age;
	}

	/**
	 * Ticks it has lain decaying: its rot clock, which is saved with it and stands still while it is kept fresh (a rite, a
	 * wrap), hung up or frozen. Kingdoms' flies wait on this ({@code SmallLife}), not on {@link #sinceDeath}, which forgets
	 * a body's death on a reload.
	 */
	public int decayTicks() {
		return age;
	}

	int burnTicks() {
		return burnTicks;
	}

	/** How far the fire has flattened it, 0 (whole) to 1 (fully ashen). Synced for the renderer. */
	public float burnShrink() {
		return this.entityData.get(BURN_SHRINK) / 100.0F;
	}

	void setBurnShrink(float shrink) {
		int value = Mth.clamp(Math.round(shrink * 100.0F), 0, 100);
		if (value > this.entityData.get(BURN_SHRINK)) {
			// putting the flames out doesn't restore flesh already burned away
			this.entityData.set(BURN_SHRINK, value);
		}
	}

	/**
	 * The parts a person's body has had its flesh burned off ({@link FleshBurn}): the bits of {@link #missing()}, and
	 * {@link FleshBurn#TRUNK}. Only bare charred bone is left of them.
	 */
	public int burnedOff() {
		return this.entityData.get(BURNED_OFF);
	}

	void setBurnedOff(int parts) {
		this.entityData.set(BURNED_OFF, parts);
	}

	/** Ticks of burning before only a small, ashen body is left. */
	int burnEnd() {
		return lavaBurn ? BURN_TICKS : BURN_TICKS + ASH_TICKS;
	}

	/** How long (ticks) it has before it rots away, or gets up if it's one that does; 0 if it never does. */
	int rotLimit() {
		if (isMachine()) {
			return 0;
		}
		if (rises()) {
			// a zombie rots on its full clock until it gets up (riseAt): how far it got decides how it gets up
			return kind == CorpseKind.ZOMBIE ? HOSTILE_ROT_TICKS : REANIMATE_TICKS;
		}
		return rotTicks();
	}

	/**
	 * When it gets up (its age, ticks): a skeleton's body at {@link #REANIMATE_TICKS}; a zombie's at a random time from
	 * then until its rot would be done (Andy's pick, 2026-12-17: "Random rise, 5 to 20 min"), set once and kept.
	 */
	int riseAt() {
		if (kind != CorpseKind.ZOMBIE) {
			return REANIMATE_TICKS;
		}
		if (riseAt <= 0) {
			riseAt = REANIMATE_TICKS + random.nextInt(HOSTILE_ROT_TICKS - REANIMATE_TICKS + 1);
		}
		return riseAt;
	}

	/**
	 * These bones are what's left of the dead zombie {@code body} (eaten bare, or rotted down): they get up as a skeleton
	 * when it would have got up, or soon if that time has passed (Andy, 2026-12-17).
	 */
	void bonesRise(CorpseEntity body) {
		if (body.rises() || body.kind == CorpseKind.ZOMBIE && !body.ashen()) {
			this.riseAt = Math.max(BONES_RISE_MIN, body.riseAt() - body.age);
			addTag(BONES_RISE_TAG);
		}
	}


	/** How long (ticks) a body that doesn't get up by itself lies before it rots away. */
	private int rotTicks() {
		if (kind == CorpseKind.PLAYER || infected()) {
			return ROT_TICKS * SLOW_ROT;
		}
		return isHostile() && !rotsQuickly() ? HOSTILE_ROT_TICKS : ROT_TICKS;
	}

	/** Whether it died infected (marked by another mod, {@link Corpses#INFECTED_TAG}). */
	public boolean infected() {
		return entityTags().contains(Corpses.INFECTED_TAG);
	}

	/** Locks (1) or loosens (0) the joints of its ragdoll. */
	void stiffen(float stiffness) {
		if (ragdoll != null && ragdoll.body.stiffness() != stiffness) {
			ragdoll.body.setStiffness(stiffness);
		}
	}

	/** The parts the body lost (bits: head 1, right arm 2, left arm 4, right leg 8, left leg 16). */
	public int missing() {
		return this.entityData.get(MISSING);
	}

	public void setMissing(int missing) {
		this.entityData.set(MISSING, missing);
		if (level() instanceof ServerLevel level) {
			// what a player's body wore on a part it's lost comes off with it, however the part went
			tearOff(level);
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(LOOK, "");
		builder.define(CARRIER, -1);
		builder.define(DRAGGER, -1);
		builder.define(HOLD_OUT, 0.0F);
		builder.define(GRIP, -1);
		builder.define(OWNER, "");
		builder.define(POSE, 0);
		builder.define(TUMBLING, false);
		builder.define(KEELING, false);
		builder.define(HOOKED, false);
		builder.define(OWNER_NAME, "");
		builder.define(LOOK_TAGS, "");
		builder.define(CRUMBLING, false);
		builder.define(TAP, TAP_LOOT);
		builder.define(FITTED, 0);
		builder.define(MISSING, 0);
		builder.define(DRESSED, 0);
		builder.define(BORN, 0L);
		builder.define(WEAR, 0);
		builder.define(ROT, NO_SWELL);
		builder.define(BURN_SHRINK, 0);
		builder.define(BURNED_OFF, 0);
		builder.define(SLUNG, -1);
		builder.define(SLUNG_SLOT, 0);
		builder.define(SLUNG_AT, 0L);
		builder.define(PINNED, -1);
		builder.define(ARROWS, 0);
		builder.define(ORIGIN, -1);
		builder.define(KILL, "");
		builder.define(ROLLS, 0);
		builder.define(WORN_FEET, ItemStack.EMPTY);
		builder.define(WORN_LEGS, ItemStack.EMPTY);
		builder.define(WORN_CHEST, ItemStack.EMPTY);
		builder.define(WORN_HEAD, ItemStack.EMPTY);
	}

	/** Times it's been rolled over from the body menu (see {@link #ROLLS}). */
	public int rolls() {
		return this.entityData.get(ROLLS);
	}

	/** (0.5.23) The arrows still in the body, packed as {@link com.jaymoskitchen.archery.StuckArrows} packs them. */
	public int arrows() {
		return this.entityData.get(ARROWS);
	}

	public void setArrows(int packed) {
		this.entityData.set(ARROWS, packed);
	}

	/** (0.5.23) The arrows in the body that will come out whole, as the items they come back as. */
	private List<ItemStack> arrowItems = new ArrayList<>();

	public void setArrowItems(List<ItemStack> items) {
		this.arrowItems = new ArrayList<>(items);
	}

	/**
	 * (0.5.23) An empty hand pulls an arrow out: whole if it was rolled to come out whole when it went in (see
	 * {@link com.jaymoskitchen.archery.StuckArrows}), as the arrow it was, or snapped.
	 */
	private InteractionResult pullArrow(ServerLevel level, Player player) {
		int packed = arrows();
		int total = com.jaymoskitchen.archery.StuckArrows.total(packed), whole = com.jaymoskitchen.archery.StuckArrows.salvageable(packed);
		boolean pickable = random.nextInt(total) < whole;
		setArrows(com.jaymoskitchen.archery.StuckArrows.pack(total - 1, whole - (pickable ? 1 : 0)));
		twitch();
		if (pickable) {
			ItemStack arrow = arrowItems.isEmpty() ? new ItemStack(Items.ARROW) : arrowItems.remove(arrowItems.size() - 1);
			if (!player.getInventory().add(arrow)) {
				player.drop(arrow, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			play(level, SoundEvents.ARROW_HIT_PLAYER, 1.2F);
		} else {
			play(level, SoundEvents.WOOD_BREAK, 1.4F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.arrow_snapped"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * Andy (2026-12-09: "there should also be a number of arrows displayed in the corpse inventory, and you can pull them
	 * from there. same chance for them to break that they carry"): the loot screen's arrow button pulls one out, as a tap
	 * used to ({@link #pullArrow}: whole or snapped, as it was rolled when it went in). False if there's none left.
	 */
	public boolean pullArrowFromScreen(Player player) {
		if (!(level() instanceof ServerLevel level) || isRemoved() || arrowsIn() <= 0 || !player.isWithinEntityInteractionRange(this, 1.0)) {
			return false;
		}
		pullArrow(level, player);
		return true;
	}

	/**
	 * (0.5.23) Jaymo's Kingdoms: an Archer's killing shot nailed this body to the wall behind it, facing out at {@code yaw}.
	 * It hangs there upright, limp, until it's taken down (picked up) or the wall goes.
	 */
	public void pin(float yaw) {
		this.entityData.set(PINNED, Math.floorMod(Math.round(yaw), 360));
		this.ragdoll = null;
		setNoGravity(true);
		setDeltaMovement(Vec3.ZERO);
		setYRot(yaw);
	}

	// ---- (0.5.51) hung on a meat hook (Hanging) -----------------------------------------------------------------------

	public @Nullable BlockPos hook() {
		return hook;
	}

	/** Hung on a meat hook (either side; {@link #hook} itself is the server's). */
	public boolean onHook() {
		return this.entityData.get(HOOKED);
	}

	private void setHook(@Nullable BlockPos at) {
		this.hook = at;
		this.entityData.set(HOOKED, at != null);
	}

	/** Hung on the hook at {@code at} by its hind legs: out of anyone's arms or hands, a ragdoll held at the hook. */
	public void hangOn(BlockPos at) {
		if (carrier() != null) {
			setCarrier(null);
		}
		if (this.entityData.get(DRAGGER) >= 0) {
			this.entityData.set(DRAGGER, -1);
		}
		unpin();
		setHook(at.immutable());
		this.ragdoll = null;
		grabCooldown = GRAB_COOLDOWN;
		Vec3 hold = Hanging.holdPoint(at);
		setPos(hold.x, hold.y - Math.max(0.5, getBbHeight()), hold.z);
		setDeltaMovement(Vec3.ZERO);
	}

	/** The fence post it's tied up on ({@link Strung}), or null. */
	public @Nullable BlockPos strung() {
		return strung;
	}

	double hangSide() {
		return hangSide;
	}

	/** Tied up on the fence post at {@code post}: out of anyone's hands, a ragdoll held there. */
	void stringUp(BlockPos post) {
		if (carrier() != null) {
			setCarrier(null);
		}
		if (this.entityData.get(DRAGGER) >= 0) {
			this.entityData.set(DRAGGER, -1);
		}
		unpin();
		this.strung = post.immutable();
		this.hangSide = Strung.sideOf(post, this);
		this.entityData.set(HOOKED, true);
		setWear(Wear.withFlag(wear(), Wear.STRUNG_BIT, true));
		grabCooldown = GRAB_COOLDOWN;
		ensureRagdoll();
		if (ragdoll != null) {
			ragdoll.body.wake();
		}
	}

	/** Taken down: it falls as it hung. */
	void unstring() {
		if (strung != null) {
			this.strung = null;
			this.entityData.set(HOOKED, hook != null);
			setWear(Wear.withFlag(wear(), Wear.STRUNG_BIT, false));
			if (ragdoll != null) {
				ragdoll.body.release();
				ragdoll.body.wake();
			}
		}
	}

	/** Off the hook (taken down, or the hook's gone): it falls as it hung. */
	public void unhook() {
		if (hook != null) {
			setHook(null);
			if (ragdoll != null) {
				ragdoll.body.release();
				ragdoll.body.wake();
			}
		}
	}

	/**
	 * Can go on the great spit whole once it's dressed ({@link com.jaymoskitchen.cooking.spit.GreatSpitBlock}): an animal's
	 * body a hook would take, lying loose (not hung, carried by someone else or dragged), with no cut made in it yet.
	 */
	public boolean spitWholeable() {
		return Hanging.hangable(this) && butcherStage != Hanging.BLEEDING && butcherStage <= Hanging.SKINNED && hook == null;
	}

	/**
	 * Cut up where it lies by someone who isn't a player (Jaymo's Kingdoms: a town's hunter, after working at it a while):
	 * the body is gone, and everything a butcher block would get out of it ({@link #butcheredDrops}) is returned for them
	 * to carry home. Empty, and the body left be, if it isn't a beast fit to butcher ({@link #isButcherable}).
	 */
	public List<ItemStack> butcherWhereLies() {
		if (!(level() instanceof ServerLevel level) || isRemoved() || !isButcherable() || carrier() != null) {
			return List.of();
		}
		List<ItemStack> cuts = butcheredDrops();
		play(level, SoundEvents.SLIME_SQUISH, 0.7F);
		CharredBones.butchered(level, this);
		return cuts;
	}

	/** Skinned and gutted, and nothing cut off it yet: ready to go on the great spit whole. */
	public boolean dressedWhole() {
		return Hanging.hangable(this) && butcherStage == Hanging.SKINNED && gutted;
	}

	/**
	 * Skinned and gutted where it lies by someone who isn't a player (Jaymo's Kingdoms: a camp's cook readying a beast for
	 * the great spit, after working at it a while): its skin and offal drop beside it. False if it can't go on the spit
	 * whole ({@link #spitWholeable}).
	 */
	public boolean dressForSpit() {
		if (!(level() instanceof ServerLevel level) || !spitWholeable()) {
			return false;
		}
		for (ItemStack skin : takeLoot(stack -> stack.is(com.jaymoskitchen.butchery.Butchery.SKINS))) {
			spawnAtLocation(level, skin, 0.3F);
		}
		if (!gutted) {
			spawnAtLocation(level, new ItemStack(com.jaymoskitchen.butchery.Butchery.OFFAL, oneHanded() ? 1 : 2), 0.3F);
			for (net.minecraft.world.item.Item organ : Gutting.organs(this)) {
				spawnAtLocation(level, new ItemStack(organ), 0.3F);
			}
		}
		butcherStage = Hanging.SKINNED;
		addDressed(DRESSED_SKINNED);
		setGutted();
		play(level, SoundEvents.SLIME_SQUISH, 0.7F);
		return true;
	}

	public int butcherStage() {
		return butcherStage;
	}

	void setButcherStage(int stage) {
		this.butcherStage = stage;
	}

	boolean gutted() {
		return gutted;
	}

	void setGutted() {
		this.gutted = true;
		addDressed(DRESSED_GUTTED);
	}

	public int dressed() {
		return this.entityData.get(DRESSED);
	}

	void addDressed(int how) {
		this.entityData.set(DRESSED, dressed() | how);
	}

	int gutStrokes() {
		return gutStrokes;
	}

	/** One more stroke of the gutting made; how many that makes. */
	int addGutStroke() {
		return ++gutStrokes;
	}

	/** Use held at it by {@code player} at game time {@code now}: the work done toward the next stroke, a repeat's worth more. */
	int addGutWork(Player player, long now) {
		boolean same = player.getUUID().equals(gutBy) && now - gutLast <= HOLD_GRACE;
		gutWork = (same ? gutWork : 0) + (same ? (int) Math.min(now - gutLast, USE_REPEAT) : USE_REPEAT);
		gutBy = player.getUUID();
		gutLast = now;
		return gutWork;
	}

	void resetGutWork() {
		gutWork = 0;
	}

	/** The belly cut is {@code strokes} strokes long on the body clients draw. */
	void setCut(int strokes) {
		int now = dressed() & ~(DRESSED_CUT_MASK << DRESSED_CUT_SHIFT);
		this.entityData.set(DRESSED, now | (Math.min(DRESSED_CUT_MASK, strokes) << DRESSED_CUT_SHIFT));
	}

	/**
	 * A scavenger has eaten this share (0 to 1) of it: the flesh falls away in patches down to bare bone, as it does when
	 * rot bares it ({@link Wear#BARE}). Never less than it was.
	 */
	void eaten(float share) {
		int level = Math.min(Wear.LEVELS, (int) (share * (Wear.LEVELS + 1)));
		if (level > Wear.get(wear(), Wear.BARE)) {
			setWear(Wear.with(wear(), Wear.BARE, level));
			this.entityData.set(ROT, this.entityData.get(ROT) | EATEN);
		}
	}

	/** What it gives is worked out from what's left of it, the first time it's worked on ({@link Yield}). */
	void settleYield() {
		if (yielded || !(level() instanceof ServerLevel level)) {
			return;
		}
		yielded = true;
		Yield.settle(this, level, loot);
	}

	/** One more knife stroke at its skin; how many that makes. */
	int addSkinStroke() {
		return ++skinStrokes;
	}

	void setDeath(String death, List<ItemStack> spoiled) {
		this.death = death;
		this.spoiled = new ArrayList<>(spoiled);
		syncKill();
	}

	/** Tells clients how the body was killed (an animal's only), for its name. */
	private void syncKill() {
		this.entityData.set(KILL, kind != CorpseKind.ANIMAL ? "" : death.isEmpty() ? "clean" : death);
	}

	void startBleeding(int ticks) {
		this.butcherStage = Hanging.BLEEDING;
		this.bleedTotal = ticks;
		this.bleedLeft = ticks;
		this.bloodPoured = 0;
	}

	int bleedTotal() {
		return bleedTotal;
	}

	int bleedLeft() {
		return bleedLeft;
	}

	void setBleedLeft(int left) {
		this.bleedLeft = left;
	}

	int bloodPoured() {
		return bloodPoured;
	}

	void setBloodPoured(int poured) {
		this.bloodPoured = poured;
	}

	int spilt() {
		return spilt;
	}

	void addSpilt(int by) {
		this.spilt = Math.max(0, spilt + by);
	}

	void addLoot(List<ItemStack> more) {
		for (ItemStack stack : more) {
			if (!stack.isEmpty()) {
				loot.add(stack.copy());
			}
		}
	}

	List<ItemStack> lootView() {
		return java.util.Collections.unmodifiableList(loot);
	}

	/** Takes one of the first thing in its loot {@code test} likes (empty if nothing is). */
	ItemStack takeOne(java.util.function.Predicate<ItemStack> test) {
		for (int i = 0; i < loot.size(); i++) {
			ItemStack stack = loot.get(i);
			if (!stack.isEmpty() && test.test(stack)) {
				ItemStack one = stack.split(1);
				if (stack.isEmpty()) {
					loot.remove(i);
				}
				return one;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Takes out of its loot everything {@code test} likes. */
	List<ItemStack> takeLoot(java.util.function.Predicate<ItemStack> test) {
		List<ItemStack> taken = new ArrayList<>();
		loot.removeIf(stack -> {
			if (!stack.isEmpty() && test.test(stack)) {
				taken.add(stack);
				return true;
			}
			return stack.isEmpty();
		});
		return taken;
	}

	RagdollRig.Shape rigShape() {
		return rig().shape;
	}

	/** Where its head is now (its ragdoll's head or snout; else its middle). */
	Vec3 headPoint() {
		if (ragdoll != null) {
			RagdollBody body = ragdoll.body;
			int head = switch (body.rig.shape) {
				case QUADRUPED -> RagdollRig.SNOUT;
				case HUMANOID -> RagdollRig.HEAD;
				default -> -1;
			};
			if (head >= 0) {
				return new Vec3(body.x[head], body.y[head], body.z[head]);
			}
		}
		return position().add(0.0, getBbHeight() * 0.5, 0.0);
	}

	/**
	 * (0.5.70) Where a carcass bled where it lies bleeds from: just past its head or snout, out from its middle, so the
	 * drops fall and pool beside the body (off the edge of a table if the head hangs over it). It used to bleed from inside
	 * its middle, so every drop and stain was hidden under the body and it never looked like it was draining.
	 */
	Vec3 throatPoint() {
		if (ragdoll != null) {
			RagdollBody body = ragdoll.body;
			int head = switch (body.rig.shape) {
				case QUADRUPED -> RagdollRig.SNOUT;
				case HUMANOID -> RagdollRig.HEAD;
				default -> -1;
			};
			if (head >= 0) {
				double[] m = body.middle();
				double dx = body.x[head] - m[0], dz = body.z[head] - m[2];
				double len = Math.sqrt(dx * dx + dz * dz);
				double out = body.rig.radius[head] + THROAT_OUT;
				if (len > 1.0E-3) {
					dx = dx / len * out;
					dz = dz / len * out;
				} else {
					dx = dz = 0.0;
				}
				return new Vec3(body.x[head] + dx, body.y[head], body.z[head] + dz);
			}
		}
		// no head to bleed from (a box, a snake): from its side, facing its way
		float yaw = getYRot() * Mth.DEG_TO_RAD;
		double out = getBbWidth() * 0.5 + THROAT_OUT;
		return position().add(-Mth.sin(yaw) * out, 0.3, Mth.cos(yaw) * out);
	}

	/** (0.5.70) How far past the head's edge the blood comes out (blocks). */
	private static final double THROAT_OUT = 0.08;

	CorpseKind kind() {
		return kind;
	}

	/** (0.5.23) The way a pinned body faces out from its wall (degrees), or -1 if it isn't pinned. */
	public int pinned() {
		return this.entityData.get(PINNED);
	}

	private void unpin() {
		if (pinned() >= 0) {
			this.entityData.set(PINNED, -1);
			setNoGravity(false);
		}
	}

	/** (0.5.23) Whether the wall a pinned body hangs on is still behind it. */
	private boolean wallBehind(ServerLevel level) {
		float radians = pinned() * net.minecraft.util.Mth.DEG_TO_RAD;
		// facing out (-sin, cos): the wall is the other way, just past the body's half-width
		double reach = getBbWidth() * 0.5 + 0.3;
		BlockPos wall = BlockPos.containing(getX() + net.minecraft.util.Mth.sin(radians) * reach, getY() + 1.0,
			getZ() - net.minecraft.util.Mth.cos(radians) * reach);
		return !level.getBlockState(wall).getCollisionShape(level, wall).isEmpty();
	}

	/** (0.4.39) Server: it has just died, this tick (see {@link #sinceDeath}). */
	/** Server: waits for Ragdollified's ragdoll of {@code dying} (see {@link #origin}); only while that mod is loaded. */
	public void setOrigin(net.minecraft.world.entity.Entity dying) {
		if (RagdollifiedCompat.loaded()) {
			this.entityData.set(ORIGIN, dying.getId());
		}
	}

	/** The entity id of the dying body Ragdollified is still playing out for this corpse, or -1. */
	public int origin() {
		return this.entityData.get(ORIGIN);
	}

	/** Client: whether this corpse is left undrawn right now (Ragdollified's ragdoll is playing its fall). Set by the client. */
	public static java.util.function.Predicate<CorpseEntity> hiddenByRagdoll = corpse -> false;
	/** Client: the corpses still waiting for a ragdoll to come to rest (see {@link #origin}). */
	public static final java.util.Set<CorpseEntity> WAITING = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

	/**
	 * Server: Ragdollified's ragdoll came to rest here, along {@code yaw} (the way its head points): the corpse lies down
	 * in its place and is drawn again. Not moved while it is held, hung or dragged.
	 */
	public void settleAt(double x, double y, double z, float yaw, @Nullable RagdollSnapshot pose) {
		if (!(level() instanceof ServerLevel) || origin() < 0) {
			return;
		}
		this.entityData.set(ORIGIN, -1);
		if (carrier() != null || dragger() != null || isPassenger() || ragdoll == null || ragdoll.body.pinned()) {
			return;
		}
		snapTo(x, y, z, yaw, 0.0F);
		setKeeling(false);
		// the pose the ragdoll lay in (already checked against this corpse's rig), else our own fallen pose
		RagdollBody lain = pose == null ? null : pose.body();
		if (lain != null) {
			lain.stop();
			snapTo(pose.x(), lain.bottom(), pose.z(), yaw, 0.0F);
		}
		this.ragdoll = new CorpseRagdoll(this, lain != null ? lain : lyingBody());
		this.ragdoll.send(this);
	}

	/** The rig of its body (shape and standing size). */
	public RagdollRig ragdollRig() {
		return rig();
	}

	public void markJustDied() {
		this.entityData.set(BORN, level().getGameTime());
	}

	/** (0.4.39) Ticks since it died, or a very large number for a body that has been lying a while (or was reloaded). */
	public long sinceDeath() {
		long born = this.entityData.get(BORN);
		return born == 0L ? Long.MAX_VALUE : level().getGameTime() - born;
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (LOOK.equals(accessor)) {
			this.body = null;
			this.typeKnown = false;
			refreshDimensions();
		}
		if (SLUNG.equals(accessor)) {
			// (the arc starts from wherever it is as the throw is seen)
			this.slingFrom = this.entityData.get(SLUNG) >= 0 ? position() : null;
		}
	}

	static @Nullable CompoundTag parse(String look) {
		if (look.isEmpty()) {
			return null;
		}
		try {
			return TagParser.parseCompoundFully(look);
		} catch (Exception e) {
			return null;
		}
	}

	static Optional<EntityType<?>> typeOf(@Nullable CompoundTag tag) {
		if (tag == null) {
			return Optional.empty();
		}
		Identifier id = Identifier.tryParse(tag.getStringOr("id", ""));
		return id == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(id);
	}

	/** Rebuilds the dead mob from its look (not added to the world). */
	private @Nullable Entity rebuild() {
		if (isPlayerCorpse()) {
			// players can't be rebuilt from saved data: CorpseRenderer draws them itself
			return null;
		}
		CompoundTag tag = parse(look());
		Optional<EntityType<?>> type = typeOf(tag);
		if (type.isEmpty()) {
			return null;
		}
		Entity entity = type.get().create(level(), EntitySpawnReason.LOAD);
		if (entity != null) {
			ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING, level().registryAccess(), tag);
			try {
				entity.load(input);
			} catch (RuntimeException e) {
				// another mod's own saved part that won't load here (Re:Animal's wolf ball-play is never made on the
				// client, so reading it threw, and Andy's game crashed drawing a wolf's corpse, 2026-11-14 3:35 AM):
				// the body keeps what was read before it
				com.jaymoskitchen.JaymosKitchen.LOGGER.warn("A {} corpse's body only partly loaded: {}", type.get(), e.toString());
			}
			// (0.4.50) the game reads attributes only on the server; the client's body needs its size (scale) too
			if (level().isClientSide() && entity instanceof LivingEntity living) {
				input.read("attributes", AttributeInstance.Packed.LIST_CODEC).ifPresent(living.getAttributes()::apply);
			}
		}
		return entity;
	}

	/** Client side: the body to draw, posed where this corpse is. */
	public @Nullable Entity clientBody() {
		return clientBody(getYRot());
	}

	/** Client side: the body to draw, posed where this corpse is, facing {@code yaw}. */
	public @Nullable Entity clientBody(float yaw) {
		if (this.body == null) {
			this.body = rebuild();
			if (this.body != null) {
				// never added to the world, so it has no id; renderers need one (negative: can't clash with real ones)
				this.body.setId(-1000 - getId());
			}
		}
		Entity entity = this.body;
		if (entity != null) {
			placeBody(entity, yaw);
		}
		return entity;
	}

	/**
	 * Client side: puts a body to draw where this corpse is, facing {@code yaw}, fully keeled over. (0.4.44) Also used
	 * for a body this corpse doesn't own (a dead player's villager look, from MCA).
	 */
	public void placeBody(Entity entity, float yaw) {
		entity.setPos(getX(), getY(), getZ());
		entity.xo = this.xo;
		entity.yo = this.yo;
		entity.zo = this.zo;
		entity.xOld = this.xOld;
		entity.yOld = this.yOld;
		entity.zOld = this.zOld;
		entity.setYRot(yaw);
		entity.yRotO = yaw;
		entity.setXRot(0.0F);
		entity.xRotO = 0.0F;
		if (entity instanceof LivingEntity living) {
			living.setYBodyRot(yaw);
			living.yBodyRotO = yaw;
			living.setYHeadRot(yaw);
			living.yHeadRotO = yaw;
			// fully keeled over, as at the end of the death animation
			living.deathTime = 20;
			living.hurtTime = 0;
		}
	}

	/** Client: flames licking up out of the body and embers drifting off it, instead of a sheet of fire. */
	private void smoulder() {
		double w = getBbWidth() * 0.35;
		double h = getBbHeight();
		double x = getX() + (random.nextDouble() * 2.0 - 1.0) * w;
		double z = getZ() + (random.nextDouble() * 2.0 - 1.0) * w;
		double y = getY() + h * (0.2 + random.nextDouble() * 0.5);
		level().addParticle(ParticleTypes.SMALL_FLAME, x, y, z, 0.0, 0.02, 0.0);
		level().addParticle(ParticleTypes.SMALL_FLAME,
			getX() + (random.nextDouble() * 2.0 - 1.0) * w, y, getZ() + (random.nextDouble() * 2.0 - 1.0) * w, 0.0, 0.02, 0.0);
		if (random.nextInt(3) == 0) {
			// now and then a real tongue of flame
			level().addParticle(ParticleTypes.FLAME, x, y + h * 0.2, z, 0.0, 0.03, 0.0);
		}
		if (random.nextInt(2) == 0) {
			level().addParticle(ParticleTypes.LAVA, x, y, z, 0.0, 0.0, 0.0);
		}
		if (random.nextInt(2) == 0) {
			level().addParticle(random.nextInt(4) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
				x, getY() + h, z, 0.0, 0.05, 0.0);
		}
	}

	/** Lying down: about as long as the mob was tall, and low. */
	@Override
	public EntityDimensions getDimensions(Pose pose) {
		EntityType<?> source = sourceType();
		if (source == null) {
			return super.getDimensions(pose);
		}
		EntityDimensions standing = source.getDimensions();
		float size = Math.min(standing.width(), standing.height());
		if (size >= HUGE) {
			// something huge (a ghast) lies as big as it is, so you can get hold of it
			return EntityDimensions.fixed(size * 0.85F, size * 0.7F);
		}
		// narrow, so it never catches on the edge of a neighbouring block and hangs over the air: it drops to the ground
		float width = Mth.clamp(Math.min(standing.width(), standing.height()) * 0.9F, 0.4F, 0.9F);
		float height = Mth.clamp(Math.min(standing.width(), standing.height()) * 0.6F, 0.2F, 1.0F);
		return EntityDimensions.fixed(width, height);
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide()) {
			hearLanding();
		}
		if (origin() >= 0) {
			if (level().isClientSide()) {
				WAITING.add(this);
			} else if (tickCount > RagdollifiedCompat.WAIT_TICKS) {
				// no client reported the ragdoll at rest: drawn again where it is
				this.entityData.set(ORIGIN, -1);
			}
		}
		if (this.entityData.get(CRUMBLING)) {
			tickCrumbling();
			if (isRemoved()) {
				return;
			}
		}
		if (level().isClientSide() && isOnFire()) {
			smoulder();
		}
		if (level().isClientSide()) {
			joltTicksO = joltTicks;
			joltTicks = Math.max(0.0F, joltTicks - 1.0F);
		}
		Entity carrier = carrier();
		if (level().isClientSide()) {
			if (carrier != null) {
				swingLimbs(carrier);
			} else if (isTumbling() && !isPassenger()) {
				tumble();
			} else {
				swingBack = swingBackO = swingLeft = swingLeftO = swingBackVel = swingLeftVel = 0.0F;
				tumbling = false;
			}
		}
		if (carrier != null) {
			this.ragdoll = null;
			// held across the carrier's arms, in front of them
			Vec3 at = oneHanded() ? handPosition(carrier, carrier.getYRot(), carrier.getX(), carrier.getY(), carrier.getZ())
				: carryPosition(carrier, carrier.getYRot(), carrier.getX(), carrier.getY(), carrier.getZ(), getBbWidth());
			setPos(at.x, at.y, at.z);
			setYRot(carrier.getYRot() + 90.0F);
			setDeltaMovement(Vec3.ZERO);
			if (level() instanceof ServerLevel level) {
				if (!carrier.isAlive() || carrier.level() != level() || carrier.isSpectator()
					|| carrier.distanceToSqr(this) > CARRY_LEASH_SQ) {
					boolean oneHand = oneHanded();
					setCarrier(null);
					fallFromHold(Vec3.ZERO, oneHand);
				} else if (carrier instanceof Player player && tickCount % 20 == 0) {
					// heavy: slows whoever is carrying it, (0.5.36) less the stronger they are
					Hauling.encumber(player, isBigCarcass() ? Hauling.CARRY_BIG_SLOWNESS : Hauling.CARRY_SLOWNESS);
				}
				serverTick(level);
			}
			return;
		}
		if (this.entityData.get(CARRIER) >= 0 && !level().isClientSide()) {
			// the carrier is gone from this level (logged out, changed dimension, unloaded): it drops
			boolean oneHand = oneHanded();
			setCarrier(null);
			fallFromHold(getDeltaMovement(), oneHand);
		}
		if (this.entityData.get(DRAGGER) >= 0) {
			// (0.5.31) hauled along the ground, (0.5.39) a ragdoll held by the legs
			if (level() instanceof ServerLevel level) {
				Entity dragger = dragger();
				if (dragger == null) {
					stopDrag();
				} else {
					tickDrag(level, dragger);
				}
				serverTick(level);
			}
			return;
		}
		if (grabCooldown > 0 && !level().isClientSide()) {
			grabCooldown--;
		}
		if (tickSlung()) {
			this.ragdoll = null;
			return;
		}
		if (isPassenger()) {
			this.ragdoll = null;
			// lying in a cart: the cart moves it
			if (level() instanceof ServerLevel level) {
				serverTick(level);
			}
			return;
		}
		if (isTumbling() && !level().isClientSide() && landInCart()) {
			return;
		}
		if (hook != null && level() instanceof ServerLevel hookLevel) {
			// (0.5.51) on a meat hook: a ragdoll held there by its hind legs, bleeding if it's being bled
			ensureRagdoll();
			Hanging.tick(this, hookLevel, ragdoll.body);
			if (ragdoll != null) {
				ragdoll.tick(this, hookLevel);
			}
			serverTick(hookLevel);
			return;
		}
		if (strung != null && level() instanceof ServerLevel strungLevel) {
			// tied up on a fence post: a ragdoll held there by its wrists (or neck), swaying
			ensureRagdoll();
			Strung.tick(this, strungLevel, ragdoll.body);
			if (ragdoll != null) {
				ragdoll.tick(this, strungLevel);
			}
			serverTick(strungLevel);
			return;
		}
		if (butcherStage == Hanging.BLEEDING && level() instanceof ServerLevel groundLevel) {
			// (0.5.51) bled where it lies
			Hanging.tickGround(this, groundLevel);
		}
		if (pinned() >= 0) {
			// (0.5.23) nailed to a wall: hangs where it is until the wall goes
			this.ragdoll = null;
			setDeltaMovement(Vec3.ZERO);
			if (level() instanceof ServerLevel level) {
				if (tickCount % PIN_CHECK_TICKS == 0 && !wallBehind(level)) {
					unpin();
				}
				serverTick(level);
			}
			return;
		}
		// (0.5.1) free: the body is a ragdoll, simulated here; the corpse is wherever its middle is (see CorpseRagdoll)
		if (level() instanceof ServerLevel here) {
			tickRagdoll(here);
		}

		if (level() instanceof ServerLevel level) {
			serverTick(level);
		}
	}

	/*
	 * A burning body no longer sets anything around it alight (Andy, 2026-11-27: "bodies that catch fire should no longer
	 * spread the flame. it gets far too rampant far too quickly and often burns loot"). It burns away on its own; fire
	 * from anything else spreads as before.
	 */
	/** After a body is patted out (a right click), how long before the daylight can set it alight again (ticks; 10 s). */
	private static final int PAT_GRACE = 200;
	private int patGrace;

	/** How often a corpse looks for a flame it's lying in or on (lava, fire, a lit campfire). */
	private static final int FLAME_CHECK_TICKS = 10;

	/**
	 * (0.5.77) A small animal's body (one you carry in one hand: a crab, a chicken, a rabbit...) laid on a lit campfire
	 * roasts whole: after {@link #ROAST_TICKS} on the fire, out comes its loot cooked as the campfire would cook it
	 * (raw crab meat comes out cooked crab meat). Whatever won't cook (feathers, a shell) drops as it is. Lit with flint
	 * and steel instead, or dropped in open fire or lava, it still burns away as before.
	 */
	private static final int ROAST_TICKS = 600;
	private int roastTicks;

	/** (0.5.77) Roasts whole on a campfire (see {@link #ROAST_TICKS}). */
	private boolean roasts() {
		return kind == CorpseKind.ANIMAL && burns() && carrier() == null && dragger() == null && fitsInPocket();
	}

	/** (0.5.77) Lying on (or in) a lit campfire. */
	private boolean onLitCampfire(ServerLevel level) {
		net.minecraft.world.phys.AABB box = getBoundingBox().inflate(0.0, 0.1, 0.0).move(0.0, -0.1, 0.0);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
			if (state.is(net.minecraft.tags.BlockTags.CAMPFIRES) && state.getValueOrElse(net.minecraft.world.level.block.CampfireBlock.LIT, false)) {
				return true;
			}
		}
		return false;
	}

	/** (0.5.77) One flame check's worth of roasting; true once it's done and the body is gone. */
	private boolean roast(ServerLevel level) {
		roastTicks += FLAME_CHECK_TICKS;
		level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.3, getZ(), 3, 0.15, 0.05, 0.15, 0.01);
		com.jaymoskitchen.sound.KitchenSounds.roast(level, this);
		if (roastTicks < ROAST_TICKS) {
			return false;
		}
		List<ItemStack> cooked = new ArrayList<>();
		for (ItemStack stack : loot) {
			if (stack.isEmpty()) {
				continue;
			}
			ItemStack one = stack.copyWithCount(1);
			cooked.add(level.recipeAccess().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CAMPFIRE_COOKING,
					new net.minecraft.world.item.crafting.SingleRecipeInput(one), level)
				.map(recipe -> recipe.value().assemble(new net.minecraft.world.item.crafting.SingleRecipeInput(one)))
				.filter(result -> !result.isEmpty())
				.map(result -> result.copyWithCount(Math.min(result.getMaxStackSize(), result.getCount() * stack.getCount())))
				.orElse(stack.copy()));
		}
		loot = cooked;
		dropLoot(level);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.3, getZ(), 8, 0.2, 0.1, 0.2, 0.02);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.5F, 1.6F);
		discard();
		return true;
	}

	/**
	 * In lava as a whole: a body lying loose only once its trunk is under ({@link Scorch}: a limb in it is scorched, the rest
	 * left as it was); one carried or slung, or not yet laid out as a body, whenever any of it is.
	 */
	private boolean bodyInLava() {
		if (!isInLava()) {
			return false;
		}
		com.jaymoskitchen.ragdoll.RagdollBody body = physicsBody();
		return body == null || (Scorch.under(level(), body) & Scorch.TRUNK) != 0;
	}

	/** Lava sets it alight only once it's in it as a whole (see {@link #bodyInLava}). */
	@Override
	public void lavaIgnite() {
		if (bodyInLava()) {
			super.lavaIgnite();
		}
	}

	@Override
	public void lavaHurt() {
		if (bodyInLava()) {
			super.lavaHurt();
		}
	}

	/** In or on lava, fire, or a lit campfire. */
	private boolean touchesFlame(ServerLevel level) {
		net.minecraft.world.phys.AABB box = getBoundingBox().inflate(0.0, 0.1, 0.0).move(0.0, -0.1, 0.0);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
			if (state.is(net.minecraft.tags.BlockTags.FIRE) || state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) && bodyInLava()
				|| state.is(net.minecraft.tags.BlockTags.CAMPFIRES) && state.getValueOrElse(net.minecraft.world.level.block.CampfireBlock.LIT, false)) {
				return true;
			}
		}
		return false;
	}

	/** The longest a body's ash runs (blocks). */
	private static final int ASH_LONGEST = 12;
	/** How often an ashen body listens for moving creatures and gusts, and how close a moving creature must come. */
	private static final int ASH_CHECK_TICKS = 4;
	private static final double ASH_MOVE_REACH = 0.65, ASH_MOVE_MIN = 1.0E-4;
	/** A gust at least this strong in the shared balloon-wind field scatters it; piles drift up to this far downwind. */
	private static final float ASH_GUST = 1.15F;
	private static final double ASH_SCATTER = 1.1;
	/** The share of a body's ash its flesh leaves, when its bones are still to burn (they leave the rest). */
	private static final float FLESH_ASH = 0.5F;

	/** A fully burned body keeps its place until something moving touches it or an open-air gust catches it. */
	private void tickAshen(ServerLevel level) {
		if ((tickCount + getId()) % ASH_CHECK_TICKS != 0) {
			return;
		}
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(ASH_MOVE_REACH, 0.5, ASH_MOVE_REACH),
			living -> living.isAlive() && !living.isSpectator())) {
			// actual travel catches server-controlled players too; known movement also catches a ridden mount's rider
			Vec3 moved = living.position().subtract(living.oldPosition());
			if (moved.horizontalDistanceSqr() <= ASH_MOVE_MIN) {
				moved = living.getKnownMovement();
			}
			if (moved.horizontalDistanceSqr() > ASH_MOVE_MIN) {
				scatterAshes(level, moved);
				return;
			}
		}
		Vec3 gust = ashGust(level);
		if (gust != null) {
			scatterAshes(level, gust);
		}
	}

	/** The same moving gust patches the balloons and airships feel, read by {@link AshPileBlock#wind}. */
	private @Nullable Vec3 ashGust(ServerLevel level) {
		if (!level.canSeeSky(blockPosition().above())) {
			return null;
		}
		Vec3 wind = AshPileBlock.wind(level, getX(), getY(), getZ());
		return wind.length() >= ASH_GUST ? wind : null;
	}

	/** A direct shove counts too, including gust abilities that push entities rather than using the weather field. */
	@Override
	public void push(double x, double y, double z) {
		if (ashen() && x * x + y * y + z * z > ASH_MOVE_MIN && level() instanceof ServerLevel level) {
			scatterAshes(level, new Vec3(x, 0.0, z));
			return;
		}
		super.push(x, y, z);
	}

	/** Break the ashen body into its separate mounds, then remove only the body; the mounds stay to be gathered. */
	private void scatterAshes(ServerLevel level, Vec3 movement) {
		if (isRemoved()) {
			return;
		}
		leaveAshPile(level, movement, 1.0F);
		// its charred skeleton stays where the ashes were (Dege, 2026-12-13)
		CharredBones.leave(level, this, false);
		level.sendParticles(ParticleTypes.ASH, getX(), getY() + 0.2, getZ(), 24, 0.5, 0.15, 0.5, 0.03);
		level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 0.2, getZ(), 18, 0.5, 0.15, 0.5, 0.025);
		play(level, SoundEvents.SAND_BREAK, 1.3F);
		discard();
	}

	/**
	 * Andy (2026-12-31): "flesh should still burn first, then bone, leaving ash". The fire has had the flesh: its ash falls and the
	 * bare charred bones lie in it, still burning ({@link CharredBones#burn}).
	 */
	private void bareBones(ServerLevel level) {
		if (CharredBones.leave(level, this, true) == null) {
			scatterAshes(level, Vec3.ZERO);
			return;
		}
		leaveAshPile(level, Vec3.ZERO, FLESH_ASH);
		discard();
	}

	/** The fire has had the bones too: their ash falls on the flesh's, and anything they held is left lying. */
	void bonesToAsh(ServerLevel level) {
		for (ItemStack piece = takeGearPiece(); !piece.isEmpty(); piece = takeGearPiece()) {
			spawnAtLocation(level, piece, 0.3F);
		}
		dropLoot(level);
		leaveAshPile(level, Vec3.ZERO, 1.0F - FLESH_ASH);
		level.sendParticles(ParticleTypes.ASH, getX(), getY() + 0.2, getZ(), 24, 0.5, 0.15, 0.5, 0.03);
		level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 0.2, getZ(), 18, 0.5, 0.15, 0.5, 0.025);
		play(level, SoundEvents.SAND_BREAK, 1.3F);
		discard();
	}

	/**
	 * Ash from a disturbed body keeps the creature's rough outline, deepest over the trunk and thinner at the ends, but every
	 * mound varies in depth and the disturbing motion spreads them a little. Each cell is a 1-8 layer pile, on top
	 * of any ash there ({@link AshPileBlock#pile}); {@code share} of all its ash falls now. Lava burns leave nothing: the body falls into the lava.
	 */
	private void leaveAshPile(ServerLevel level, Vec3 movement, float share) {
		if (isInLava()) {
			return;
		}
		EntityType<?> type = sourceType();
		float width = type == null ? 0.6F : type.getDimensions().width();
		float height = type == null ? 1.8F : type.getDimensions().height();
		boolean huge = width >= HUGE || height >= HUGE_LONG;
		boolean big = width >= BIG_WIDTH || height >= BIG_HEIGHT;
		int deepest = huge ? 8 : big ? 6 : width < 0.5F && height < 0.9F ? 2 : 4;
		// lying down, its longest side runs along the ground the way it faced
		int length = Mth.clamp(Math.round(Math.max(width, height)), 1, ASH_LONGEST);
		int breadth = Mth.clamp(Math.round(Math.min(width, height)), 1, ASH_LONGEST);
		float yaw = getYRot() * Mth.DEG_TO_RAD;
		double ax = -Mth.sin(yaw), az = Mth.cos(yaw);
		double dx = movement.x, dz = movement.z;
		double motion = Math.sqrt(dx * dx + dz * dz);
		if (motion <= 0.001) {
			double angle = random.nextDouble() * Mth.TWO_PI;
			dx = Math.cos(angle);
			dz = Math.sin(angle);
		} else {
			dx /= motion;
			dz /= motion;
		}
		java.util.Set<BlockPos> done = new java.util.HashSet<>();
		for (int s = 0; s < length; s++) {
			// fullest at the middle of the body, thinner at the head and the feet
			double along = s - (length - 1) / 2.0;
			float f = length == 1 ? 1.0F : 1.0F - 0.5F * (float) Math.abs(along / ((length - 1) / 2.0));
			for (int b = 0; b < breadth; b++) {
				double across = b - (breadth - 1) / 2.0;
				float g = breadth == 1 ? 1.0F : 1.0F - 0.3F * (float) Math.abs(across / ((breadth - 1) / 2.0));
				double drift = random.nextDouble() * ASH_SCATTER;
				double sideways = (random.nextDouble() - 0.5) * 0.45;
				BlockPos spot = BlockPos.containing(getX() + ax * along - az * across + dx * drift - dz * sideways,
					getY() + 0.1, getZ() + az * along + ax * across + dz * drift + dx * sideways);
				if (done.add(spot)) {
					int layers = Math.max(1, Math.round(deepest * share * f * g * (0.55F + random.nextFloat() * 0.9F)));
					ash(level, spot, layers);
				}
			}
		}
	}

	/** One cell of a body's ash at {@code spot}, or the nearest ground to it: a body can lie a little in the floor, or over a step. */
	private static void ash(ServerLevel level, BlockPos spot, int layers) {
		for (BlockPos at : new BlockPos[] {spot, spot.below(), spot.above(), spot.below(2)}) {
			if (AshPileBlock.fits(level, at)) {
				AshPileBlock.pile(level, at, Mth.clamp(layers, 1, AshPileBlock.MOST));
				return;
			}
		}
	}

	private void serverTick(ServerLevel level) {
		if (ashen()) {
			// no rotting, reanimating or burning again: only a disturbance turns this body into piles
			tickAshen(level);
			return;
		}
		tickPress(level);
		if (tickCount % TAP_CHECK_TICKS == 0) {
			fittedPieces();
			syncTap();
			syncWornArmour();
		}
		age++;
		if (Keeping.kept(this, level)) {
			// kept fresh (a priest's rite, a salt-and-herb wrap): its clock stands still, so it neither rots nor gets up
			age--;
		} else if (strung != null || Wear.frozen(wear())) {
			// hung up, or frozen solid: it keeps, it doesn't rot
			age--;
		}
		if (Wear.fading(wear())) {
			Passing.fade(this, level);
			return;
		}
		Decay.tick(this);
		if (tickCount % 3 == 0) {
			checkCrush(level);
		}
		if (!isOnFire() && tickCount % FLAME_CHECK_TICKS == 0 && roasts() && onLitCampfire(level)) {
			// (0.5.77) a small animal laid on a campfire roasts instead of burning away
			if (roast(level)) {
				return;
			}
		} else if (burns() && !isOnFire() && tickCount % FLAME_CHECK_TICKS == 0 && touchesFlame(level)) {
			igniteForSeconds(8.0F);
		}
		if (patGrace > 0) {
			patGrace--;
		}
		if (kind == CorpseKind.ZOMBIE && carrier() == null && tickCount % 20 == 0 && patGrace <= 0 && inSunlight(level)) {
			// left out in the daylight, the undead burn as they would alive
			igniteForSeconds(8.0F);
		}
		if (burns() && isOnFire() && (isInWater() || isUnderWater())) {
			// dunked: the flames go out for good (until something lights it again)
			clearFire();
			burnTicks = 0;
			play(level, SoundEvents.FIRE_EXTINGUISH, 0.8F);
		}
		if (burnTicks > 0 && burns() && getRemainingFireTicks() < 10 && !isInWaterOrRain()) {
			// once a body catches, it keeps burning until it's gone (only water or rain puts it out). Topped up before
			// it can go out, or it would fizz out and catch again every second
			setRemainingFireTicks(40);
		}
		if (burns() && !ashen() && tickCount % Scorch.CHECK_TICKS == 0 && physicsBody() != null) {
			// a hand or a foot in lava comes out burnt, and only that (only the trunk going in burns it all away)
			Scorch.tick(this, level, physicsBody());
		}
		if (burns() && burnTicks < BURN_TICKS - LAVA_BURN_TICKS && bodyInLava()) {
			// lava makes short work of it
			burnTicks = BURN_TICKS - LAVA_BURN_TICKS;
			lavaBurn = true;
			play(level, SoundEvents.LAVA_EXTINGUISH, 0.8F);
		}
		if (isOnFire() && burns()) {
			burnTicks++;
			FleshBurn.tick(this, level, burnTicks / (float) burnEnd());
			if (isCreeper()) {
				if (burnTicks == 1 || burnTicks == CREEPER_FUSE - 30) {
					// hisses when it catches, and again just before it goes
					play(level, SoundEvents.CREEPER_PRIMED, burnTicks == 1 ? 0.8F : 1.2F);
				}
				if (burnTicks >= CREEPER_FUSE) {
					// the fire reaches whatever made it a creeper
					discard();
					level.explode(this, getX(), getY() + 0.3, getZ(), isChargedCreeper() ? 6.0F : 3.0F,
						Level.ExplosionInteraction.MOB);
					return;
				}
			}
			if (random.nextInt(3) == 0) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.3, getZ(), 1, 0.3, 0.1, 0.3, 0.01);
			}
			if (burnTicks % GHAST_WAIL_EVERY == 1 && sourceType() == net.minecraft.world.entity.EntityTypes.GHAST) {
				// a burning ghast still screams, louder than it ever did alive
				level.playSound(null, getX(), getY(), getZ(), SoundEvents.GHAST_HURT, SoundSource.HOSTILE, GHAST_WAIL_VOLUME,
					0.8F + random.nextFloat() * 0.4F);
			}
			if (burnTicks >= burnEnd()) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.2, getZ(), 20, 0.4, 0.2, 0.4, 0.02);
				level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 0.2, getZ(), 30, 0.4, 0.2, 0.4, 0.02);
				play(level, SoundEvents.FIRE_EXTINGUISH, 1.0F);
				// whatever wasn't searched off it burns too; a skeleton's bones don't
				if (kind == CorpseKind.SKELETON && bones > 0) {
					spawnAtLocation(level, new ItemStack(Items.BONE, bones), 0.2F);
				}
				// what a mob wore and held doesn't burn with it: it lies in the ash, unless the body went into lava
				if (!lavaBurn && !isInLava() && !isPlayerCorpse()) {
					for (ItemStack piece = takeGearPiece(); !piece.isEmpty(); piece = takeGearPiece()) {
						spawnAtLocation(level, piece, 0.3F);
					}
				}
				// a player's things don't burn with them: left lying beside the body for good (as when the body's eaten)
				for (ItemStack stack : takeHotbar()) {
					net.minecraft.world.entity.item.ItemEntity dropped = spawnAtLocation(level, stack, 0.3F);
					if (dropped != null) {
						dropped.setUnlimitedLifetime();
					}
				}
				if (!isInLava() && (FleshBurn.person(this) || kind != CorpseKind.SKELETON && CharredBones.hasSkeleton(sourceType()))) {
					// the flesh is gone: the bones burn next
					clearFire();
					bareBones(level);
					return;
				}
				// burn out, not up: the smaller ashen body stays until wind, movement or a blow scatters it
				burnTicks = burnEnd();
				clearFire();
				setBurnShrink(1.0F);
				this.entityData.set(TAP, TAP_NOTHING);
				if (isInLava()) {
					discard();
				}
				return;
			}
		}
		if ((rises() || kind == CorpseKind.PLAYER) && Corpses.inNoCorpseZone(this)) {
			// (0.5.61) a body carried into (or left in) the Other World before this: it fades, it never gets up
			level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.3, getZ(), 6, 0.3, 0.2, 0.3, 0.01);
			dropLoot(level);
			for (int i = 0; i < hotbar.size(); i++) {
				if (!hotbar.get(i).isEmpty()) {
					spawnAtLocation(level, hotbar.get(i).copy(), 0.3F);
					hotbar.set(i, ItemStack.EMPTY);
				}
			}
			discard();
			return;
		} else if (Wear.flag(wear(), Wear.FRAME_BIT) || CharredBones.is(this)) {
			tickRemains(level);
		} else if (rises()) {
			int rise = riseAt();
			if (age > rise - 200 && random.nextInt(40) == 0) {
				// twitching (rattling): it's about to get up
				play(level, kind == CorpseKind.SKELETON ? SoundEvents.SKELETON_AMBIENT : SoundEvents.ZOMBIE_AMBIENT, 0.6F * voice());
				level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.3, getZ(), 2, 0.3, 0.1, 0.3, 0.01);
			}
			if (age >= rise) {
				reanimate(level);
			}
		} else if (isMachine()) {
			// (0.5.42) iron (and any machine) doesn't rot: left long enough, it falls apart where it lies (its loot with it)
			if (age >= ROT_TICKS) {
				startCrumbling(level);
			}
		} else if (age >= rotTicks()) {
			level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.2, getZ(), 15, 0.4, 0.1, 0.4, 0.01);
			play(level, SoundEvents.SLIME_SQUISH, 0.8F);
			if (kind != CorpseKind.PLAYER && !isCreeper() && CharredBones.hasSkeleton(sourceType())) {
				if (isHostile() && random.nextFloat() >= HOSTILE_LOOT_CHANCE) {
					// a monster's pockets rot with it, now and then something survives (its gear stays on its bones)
					loot.clear();
				}
				CharredBones.rotted(level, this);
				// Andy (2026-12-17, the Flesh and Bone video): the flesh is gone, the bones stay, with what it wore and
				// carried still on them
				discard();
				return;
			}
			if (kind == CorpseKind.PLAYER) {
				// (Andy, 2026-12-09) rotted away: what they carried is left lying where they lay, for good, as when a body
				// burns
				for (ItemStack stack : takeHotbar()) {
					net.minecraft.world.entity.item.ItemEntity dropped = spawnAtLocation(level, stack, 0.3F);
					if (dropped != null) {
						dropped.setUnlimitedLifetime();
					}
				}
				if (CharredBones.rotted(level, this) == null) {
					spawnAtLocation(level, new ItemStack(Items.BONE, 2 + random.nextInt(3)), 0.2F);
				}
			} else if (isCreeper()) {
				// (0.4.48) what made it a creeper is all that's left of it
				spawnAtLocation(level, new ItemStack(Items.GUNPOWDER, CREEPER_POWDER_MIN + random.nextInt(CREEPER_POWDER_MAX - CREEPER_POWDER_MIN + 1)), 0.2F);
			} else if (isHostile() && random.nextFloat() < HOSTILE_LOOT_CHANCE) {
				// once in a while what it had survives the rot (its meat doesn't)
				rotFlesh();
				dropLoot(level);
			} else {
				spawnAtLocation(level, new ItemStack(Items.ROTTEN_FLESH, 1 + random.nextInt(2)), 0.2F);
			}
			discard();
		}
	}

	/**
	 * Whether it gets back up by itself if left (a zombie, a skeleton with its bones still in it). (Andy, 2026-12-09: "dead
	 * players and npcs should still reanimate after dying, but only if they were infected already") A player's body no
	 * longer does: it rots, slowly; one that died infected is raised by Kingdoms the next night ({@link #riseNow}).
	 */
	public boolean rises() {
		// (a skeleton that has come apart stays down: Andy's pick, 2026-12-12)
		return !ashen() && !Wear.flag(wear(), Wear.FRAME_BIT) && !CharredBones.is(this) && (kind == CorpseKind.ZOMBIE || kind == CorpseKind.SKELETON && !collapsed);
	}

	/**
	 * A player's body is made to get up now (Kingdoms' Reaper raises it): the zombie wearing their face, with what was
	 * left on the body, as if it had lain too long. The body is gone. Null for any other body, or a headless one.
	 */
	public @Nullable Mob riseNow(ServerLevel level) {
		if (kind != CorpseKind.PLAYER || isRemoved() || (missing() & 1) != 0) {
			return null;
		}
		Mob zombie = PlayerCorpses.reanimate(this, level, hotbar, selected);
		level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.5, getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		discard();
		return zombie;
	}

	/** On a zombie that got up after its body had rotted or been eaten to the bone somewhere (read by Jaymo's Kingdoms). */
	private static final String BARED_TAG = "jaymoskitchen.bared";

	/** An unburned zombie or skeleton gets back up, empty-handed (its gear was left in the corpse); a player, as a zombie. */
	private void reanimate(ServerLevel level) {
		if (kind == CorpseKind.PLAYER) {
			PlayerCorpses.reanimate(this, level, hotbar, selected);
			level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.5, getZ(), 10, 0.3, 0.4, 0.3, 0.02);
			discard();
			return;
		}
		if (kind == CorpseKind.ZOMBIE && Wear.get(wear(), Wear.BARE) >= BONES_AT_BARE) {
			// Andy (2026-12-17): rotted or eaten down to the bone, a zombie gets up as a skeleton
			riseAsSkeleton(level);
			return;
		}
		Entity risen = rebuild();
		if (risen instanceof LivingEntity living) {
			// (0.5.54) it gets up as itself: the same id it had alive, so a texture pack that picks each zombie's look from
			// its id (Excalibur's people) gives it back the face it died with; a fresh one only if that id is taken
			if (level.getEntity(living.getUUID()) != null) {
				living.setUUID(java.util.UUID.randomUUID());
			}
			living.snapTo(getX(), getY(), getZ(), getYRot(), 0.0F);
			living.setHealth(living.getMaxHealth());
			living.deathTime = 0;
			living.hurtTime = 0;
			living.clearFire();
			if (living instanceof Mob mob) {
				for (EquipmentSlot slot : EquipmentSlot.values()) {
					mob.setItemSlot(slot, ItemStack.EMPTY);
				}
			}
			if (kind == CorpseKind.ZOMBIE) {
				weaken(living, rotted());
				if (Wear.get(wear(), Wear.BARE) > 0) {
					// (Kingdoms' RisenBodies: down to the bone somewhere, it gets up as a Starveling)
					living.addTag(BARED_TAG);
				}
			}
			level.addFreshEntity(living);
			// (0.5.84) it rises from where it lay, not standing at once
			Reanimation.start(level, living);
			play(level, kind == CorpseKind.SKELETON ? SoundEvents.SKELETON_AMBIENT : SoundEvents.ZOMBIE_INFECT, voice());
			level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.5, getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		}
		discard();
	}

	/**
	 * How far gone it is, 0 (fresh) to 1 (bones): its rot ({@link #age} of {@link #HOSTILE_ROT_TICKS}) or what's been eaten
	 * off it (bared, {@link Wear#BARE}), whichever is further.
	 */
	private float rotted() {
		float rot = Math.min(1.0F, age / (float) HOSTILE_ROT_TICKS);
		return Math.max(rot, Wear.get(wear(), Wear.BARE) / (float) Wear.LEVELS);
	}

	/**
	 * Andy (2026-12-17): a zombie that lay rotting a while, or was half eaten, "can come back as a weaker zombie": less
	 * health and a slower pace, by how far gone it was ({@code rotted}, 0 to 1).
	 */
	private static void weaken(LivingEntity zombie, float rotted) {
		if (rotted <= 0.0F) {
			return;
		}
		AttributeInstance health = zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(Math.max(1.0, health.getBaseValue() * (1.0F - ROTTED_HEALTH_LOSS * rotted)));
		}
		AttributeInstance speed = zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.setBaseValue(speed.getBaseValue() * (1.0F - ROTTED_SPEED_LOSS * rotted));
		}
		zombie.setHealth(zombie.getMaxHealth());
	}

	/**
	 * A dead zombie's bones get up as a skeleton, as tall as the body was, from where they lie; empty-handed (it fights with its
	 * fists till it finds a weapon: {@link RisenBones}), what was on the body left lying. The body (or the bones) is gone.
	 */
	private void riseAsSkeleton(ServerLevel level) {
		net.minecraft.world.entity.monster.skeleton.Skeleton skeleton = EntityTypes.SKELETON.create(level, EntitySpawnReason.TRIGGERED);
		if (skeleton != null) {
			EntityType<?> type = sourceType();
			float height = type == null || type == EntityTypes.SKELETON ? CharredBones.SKELETON_HEIGHT * CharredBones.lookScale(look())
				: type.getDimensions().height() * CharredBones.lookScale(look());
			float scale = Mth.clamp(height / CharredBones.SKELETON_HEIGHT, 0.3F, 3.0F);
			AttributeInstance size = skeleton.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
			if (size != null && Math.abs(scale - 1.0F) > 0.01F) {
				size.setBaseValue(scale);
			}
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				skeleton.setItemSlot(slot, ItemStack.EMPTY);
			}
			// Andy (2026-12-23): no bow, it fights with its fists until it finds a weapon (RisenBones)
			skeleton.addTag(RisenBones.TAG);
			skeleton.snapTo(getX(), getY(), getZ(), getYRot(), 0.0F);
			level.addFreshEntity(skeleton);
			Reanimation.start(level, skeleton);
			play(level, SoundEvents.SKELETON_AMBIENT, 1.0F);
			level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.5, getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		}
		// what it wore and carried stays where it lay
		for (ItemStack piece = takeGearPiece(); !piece.isEmpty(); piece = takeGearPiece()) {
			spawnAtLocation(level, piece, 0.3F);
		}
		dropLoot(level);
		discard();
	}

	/**
	 * Remains ({@link Wear#FRAME_BIT}, or charred bones) as they lie: a dead zombie's bones get up as a skeleton
	 * ({@link #BONES_RISE_TAG}); otherwise, left a full day ({@link #REMAINS_TICKS}) without being picked clean or knocked
	 * apart, they crumble, and what was on them is left lying. Their scraps of flesh bleach away meanwhile ({@code Decay}).
	 */
	private void tickRemains(ServerLevel level) {
		if (CharredBones.alight(this)) {
			CharredBones.burn(level, this, age);
			return;
		}
		if (entityTags().contains(BONES_RISE_TAG) && riseAt > 0) {
			if (age > riseAt - 200 && random.nextInt(40) == 0) {
				play(level, SoundEvents.SKELETON_AMBIENT, 0.6F * voice());
				level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.3, getZ(), 2, 0.3, 0.1, 0.3, 0.01);
			}
			if (age >= riseAt) {
				riseAsSkeleton(level);
			}
			return;
		}
		if (age < REMAINS_TICKS) {
			return;
		}
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
			net.minecraft.world.level.block.Blocks.BONE_BLOCK.defaultBlockState()), getX(), getY() + 0.2, getZ(), 20, 0.4, 0.1, 0.4, 0.05);
		play(level, SoundEvents.BONE_BLOCK_BREAK, 0.8F);
		for (ItemStack piece = takeGearPiece(); !piece.isEmpty(); piece = takeGearPiece()) {
			spawnAtLocation(level, piece, 0.3F);
		}
		dropLoot(level);
		discard();
	}

	/**
	 * Andy (2026-12-17): "attacking them breaks the bones and strong enough hits make bonemeal". A blow on remains breaks one
	 * of the bones still in them (one less to pick), and one at least {@link #BONE_MEAL_DAMAGE} hard grinds it to bone meal.
	 * The last one broken, they're gone. An animal's frame also comes apart after {@link #HITS_APART} blows, as a
	 * person's skeleton does. True if they're gone.
	 */
	private boolean breakBones(ServerLevel level, DamageSource source, float damage) {
		removeTag(CharredBones.WHOLE_TAG);
		if (damage < 1.0F) {
			return false;
		}
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
			net.minecraft.world.level.block.Blocks.BONE_BLOCK.defaultBlockState()), getX(), getY() + 0.2, getZ(), 8, 0.2, 0.1, 0.2, 0.06);
		play(level, SoundEvents.BONE_BLOCK_BREAK, 0.8F);
		if (bones > 0) {
			bones--;
			if (damage >= BONE_MEAL_DAMAGE) {
				spawnAtLocation(level, new ItemStack(Items.BONE_MEAL, 1 + random.nextInt(2)), 0.2F);
			}
		}
		if (rig().shape != RagdollRig.Shape.HUMANOID && ++knocks >= HITS_APART || bones <= 0) {
			// an animal's frame breaks up: its ribcage and spine thrown out, what's left of its bones and anything on it dropped
			Entity from = source.getEntity();
			Vec3 away = from == null ? Vec3.ZERO : position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize();
			if (rig().shape == RagdollRig.Shape.HUMANOID) {
				comeApart(level, away, 0.6);
				return true;
			}
			Gibs.boneScatter(this, level, away, 0.6);
			if (bones > 0) {
				spawnAtLocation(level, new ItemStack(Items.BONE, bones), 0.2F);
			}
			for (ItemStack piece = takeGearPiece(); !piece.isEmpty(); piece = takeGearPiece()) {
				spawnAtLocation(level, piece, 0.3F);
			}
			dropLoot(level);
			discard();
			return true;
		}
		return false;
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (ashen()) {
			if (level() instanceof ServerLevel level) {
				scatterAshes(level, player.getKnownMovement());
			}
			return InteractionResult.SUCCESS;
		}
		if (Wear.flag(wear(), Wear.FRAME_BIT) && !CharredBones.is(this) && player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()
				&& level() instanceof ServerLevel level && CharredBones.takeWhole(level, this, player)) {
			// an animal's frame no one has picked at: sneak and it's taken whole, for the bone stand (a plain tap picks a bone)
			return InteractionResult.SUCCESS;
		}
		if (CharredBones.is(this)) {
			// charred bones: a piece of charcoal, a bone or a pinch of ash picked out of them
			if (level() instanceof ServerLevel level) {
				CharredBones.pick(level, this, player);
			}
			return InteractionResult.SUCCESS;
		}
		if (isOnFire() && burns()) {
			// Andy: "a right click should put the fire out": patted out, and given a while before the sun can catch it
			// again, time enough to drag it into the shade. Put out like a dunked one: its burn starts over if it catches
			if (level() instanceof ServerLevel level) {
				patOut(level);
			}
			return InteractionResult.SUCCESS;
		}
		if (grabCooldown > 0) {
			// just let go of (thrown, dropped, tipped out): not caught again in the same click. Andy (2026-12-11: "it should work
			// with a tap on any corpse"): a plain tap of an empty hand still loots it, the hold just takes nothing
			if (player.getItemInHand(hand).isEmpty() && !player.isShiftKeyDown() && hook() == null && !handSized()
				&& level() instanceof ServerLevel level) {
				press(level, player);
				pressOver = true;
			}
			return InteractionResult.PASS;
		}
		if (isTumbling() || falling()) {
			// (0.4.36) caught as it falls: an empty hand takes it into your arms (an iron golem is too heavy to catch)
			if (!player.getItemInHand(hand).isEmpty()) {
				return InteractionResult.PASS;
			}
			if (!(level() instanceof ServerLevel level)) {
				return InteractionResult.SUCCESS;
			}
			if (handSized()) {
				// (a tiny one is caught in the hand and pocketed)
				return isHeavy() ? InteractionResult.PASS : pickUp(level, player);
			}
			// Andy (2026-12-11): "right click tap looting didnt seem to work until the mob was on the ground, it should work
			// with a tap on any corpse". In the air too, a tap is the loot (tickPress) and a hold is the catch, taken into
			// your arms as soon as it's plainly a hold (takeHoldTick); sneak + a hold lifts it as it does one lying down
			if (player.isShiftKeyDown()) {
				return isHeavy() || tooBigToLift() ? InteractionResult.PASS : lift(level, player);
			}
			return press(level, player);
		}
		if (!(level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack held = player.getItemInHand(hand);
		if (Wear.fading(wear())) {
			return InteractionResult.PASS;
		}
		InteractionResult tied = Strung.use(this, level, player, held);
		if (tied != null) {
			return tied;
		}
		if (dragger() != null) {
			// (0.5.31) being dragged: let go of first
			return InteractionResult.SUCCESS_SERVER;
		}
		// a scalpel on a body that died poisoned takes its part (carved, never dropped)
		InteractionResult carved = PoisonedParts.use(this, level, player, held);
		if (carved != null) {
			return carved;
		}
		// Andy (2026-11-27): something this small is picked up like any other item, sneaking or not, tapped or held
		if (held.isEmpty() && hook() == null && handSized()) {
			return pickUp(level, player);
		}
		// Andy (2026-11-20): "right click hold should always be drag, tap can loot". A plain empty hand on a body lying
		// loose: held, it's taken hold of (dragged, or a small one taken up by the neck) at DRAG_HOLD_TICKS; a tap is the
		// search, the arrows or the loot, worked out once the press is let go (tickPress). Sneak + a hold still lifts it into
		// your arms (below)
		if (held.isEmpty() && !player.isShiftKeyDown() && hook() == null && bareRibcage() && !isHeavy() && touchGap(player) <= LIFT_GAP) {
			// (Andy's picks, 2026-12-18) a bare ribcage is up in one hand at once, like a head or a limb
			carry(level, player);
			return InteractionResult.SUCCESS_SERVER;
		}
		if (held.isEmpty() && !player.isShiftKeyDown() && hook() == null) {
			return press(level, player);
		}
		// a person's body on a meat hook: a blade bleeds it into the grate under it (Hanging#bleedPerson)
		InteractionResult bled = Hanging.bleedPerson(this, level, player, held);
		if (bled != null) {
			return bled;
		}
		// a blade or an axe held on a person's body cuts off the part picked in its loot screen, or one with gear bolted to it
		InteractionResult apart = cutApart(level, player, held);
		if (apart != null) {
			return apart;
		}
		// a fish is looted in one go, whatever's in your hand: out comes its loot and the body's gone
		if (isFish()) {
			return lootFish(level);
		}
		// anything that burns can be set alight
		if (burns() && (held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE))) {
			igniteForSeconds(8.0F);
			if (held.is(Items.FLINT_AND_STEEL)) {
				held.hurtAndBreak(1, player, hand);
				play(level, SoundEvents.FLINTANDSTEEL_USE, 1.0F);
			} else {
				held.consume(1, player);
				play(level, SoundEvents.FIRECHARGE_USE, 1.0F);
			}
			return InteractionResult.SUCCESS_SERVER;
		}

		// solid iron (an iron golem): too heavy to lift by hand, and nothing to butcher. Only a power moves it
		// (Jaymo's Powers' Gravity, through takeBy); it can still be searched
		if (isHeavy() && (held.isEmpty() && player.isShiftKeyDown() || held.is(Corpses.BUTCHERING_TOOLS))) {
			player.sendOverlayMessage(Component.translatable(held.isEmpty()
				? "message.jaymoskitchen.corpse.too_heavy" : "message.jaymoskitchen.corpse.no_butchering"));
			return InteractionResult.SUCCESS_SERVER;
		}
		// (0.5.42) a lighter machine (a copper golem, an android) can be carried, but there's nothing in it to butcher
		if (isMachine() && held.is(Corpses.BUTCHERING_TOOLS)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.no_butchering"));
			return InteractionResult.SUCCESS_SERVER;
		}
		// sneak with an empty hand: carry any corpse in your arms (a skeleton, a spider, a chicken...), (0.5.31) lifted with a hold
		if (player.isShiftKeyDown() && held.isEmpty()) {
			return lift(level, player);
		}
		// (0.5.42) a machine (a copper golem, a drone, an android) is looted where it lies and comes apart, like an iron
		// golem: never pocketed, never treated as an animal's carcass
		if (isMachine()) {
			// (one wearing gear bolted on, an android in its Rig plate, opens the loot screen, to cut it off)
			if (wearsAttached() && openLoot(level, player)) {
				return InteractionResult.SUCCESS_SERVER;
			}
			return search(level, player);
		}

		switch (kind) {
			case ANIMAL -> {
				return interactAnimal(level, player, held);
			}
			case PLAYER -> {
				lootPlayer(level, player);
				return InteractionResult.SUCCESS_SERVER;
			}
			case SKELETON -> {
				// its gear comes off first (on the loot screen, as with an empty hand), then its bones
				if (!openLoot(level, player)) {
					pullBone(level, player);
				}
				return InteractionResult.SUCCESS_SERVER;
			}
			default -> {
				// (Chest Cavity's organ sets) a blade held on a spider, a creeper or a ghast guts it, a stroke at a time
				InteractionResult gutting = Gutting.use(this, level, player, held);
				if (gutting != null) {
					return gutting;
				}
				// (the loot screen, as with an empty hand: it used to spill everything on the ground)
				return openLoot(level, player) ? InteractionResult.SUCCESS_SERVER : search(level, player);
			}
		}
	}

	/**
	 * Andy (2026-11-20): a plain press of an empty hand: a tap so far, told once it's let go, or, held on, taken hold of
	 * (timed each tick from the press, {@link #tickPress}).
	 */
	private InteractionResult press(ServerLevel level, Player player) {
		long now = level.getGameTime();
		if (!player.getUUID().equals(pressBy) || now - pressLast > HOLD_GRACE) {
			pressBy = player.getUUID();
			pressStart = now;
			pressOver = false;
		}
		pressLast = now;
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * Andy (2026-12-04): "a [right] click hold for .8s starts the drag, the bar should reflect that much quicker speed". One
	 * tick of an empty hand's right-click held on this body by {@code player}, {@code held} ticks since the press ({@link #tickPress}):
	 * the bar fills from the press, and at {@link #DRAG_HOLD_TICKS} anything small enough (whatever it was, never a
	 * player's) is taken up in one hand by the neck and anything else by the nearest part to drag ({@link #nearestGrip}).
	 * Solid iron (an iron golem) won't budge. False once it's over (taken hold of, or it can't be).
	 */
	private boolean takeHoldTick(Player player, long held) {
		if (!(level() instanceof ServerLevel level) || carrier() != null || dragger() != null
			|| carriedBy(player) != null || draggedBy(player) != null || !player.getMainHandItem().isEmpty()) {
			return false;
		}
		if ((isTumbling() || falling()) && !isHeavy() && !tooBigToLift()) {
			// (0.4.36) caught as it falls, from as far as the crosshair takes it (CATCH_RADIUS): into your arms once it's
			// plainly a hold, not a tap (Andy, 2026-12-11: a tap loots it, in the air or not)
			if (held < TAP_TICKS) {
				return true;
			}
			carry(level, player);
			return false;
		}
		if (isHeavy() || touchGap(player) > LIFT_GAP) {
			// (said once it's plainly a hold: a quick press is the tap's, from as far as you reach)
			if (held < TAP_TICKS) {
				return true;
			}
			player.sendOverlayMessage(Component.translatable(isHeavy() ? "message.jaymoskitchen.corpse.too_heavy" : "message.jaymoskitchen.corpse.too_far"));
			return false;
		}
		boolean pocket = kind != CorpseKind.PLAYER && oneHanded();
		// (Andy, 2026-12-10: the load bars come off the lifting actions, as in Jaymo's Powers' own lifts: no bar while you take hold)
		if (held < DRAG_HOLD_TICKS) {
			return true;
		}
		if (!menuPresent) {
			// Vanilla+ (Andy, 2026-12-12): "a right click hold lifts into the hands"; a tap drags (tapTake)
			takeUp(level, player, true);
		} else if (pocket) {
			carry(level, player);
		} else {
			drag(level, player);
		}
		return false;
	}

	/**
	 * Taken hold of by {@code player}, with nothing in the way: anything small enough (whatever it was, never a player's) up in
	 * one hand by the neck; otherwise lifted into the arms ({@code lift}) or dragged by the nearest part. One too big for them
	 * to lift is dragged instead, and they're told; rotten through or bare bone, a lifted limb comes away.
	 */
	private void takeUp(ServerLevel level, Player player, boolean lift) {
		if (kind != CorpseKind.PLAYER && oneHanded()) {
			carry(level, player);
			return;
		}
		if (!lift) {
			drag(level, player);
			return;
		}
		if (comesApart() && losePart(level, LIMBS, player, true)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.came_away"));
			return;
		}
		if (!liftableBy(player)) {
			drag(level, player);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.too_big_lift"));
			return;
		}
		carry(level, player);
	}

	/** Its flames patted out, and a while before the sun can catch it again. */
	private void patOut(ServerLevel level) {
		clearFire();
		burnTicks = 0;
		patGrace = PAT_GRACE;
		play(level, SoundEvents.FIRE_EXTINGUISH, 0.6F);
		level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.3, getZ(), 12, 0.3, 0.1, 0.3, 0.02);
	}

	/**
	 * Andy (2026-12-13, his interact key pick: "the key searches a corpse"): what the interact key ({@code interact.Interact})
	 * does to it now, as the word in its prompt ({@code interact.jaymoskitchen.<word>}), or null for nothing. Both sides.
	 */
	public @Nullable String keyLabel(Player player) {
		if (isRemoved() || ashen() || Wear.fading(wear()) || carrier() != null || dragger() != null || hook() != null) {
			return null;
		}
		if (isOnFire() && burns()) {
			return "pat_out";
		}
		if (handSized()) {
			return isHeavy() ? null : "pick_up";
		}
		if (com.jaymoskitchen.archery.StuckArrows.total(arrows()) > 0) {
			return "pull_arrow";
		}
		if (isFish()) {
			return "search";
		}
		return switch (tapDoes()) {
			case TAP_LOOT -> "search";
			case TAP_BONE -> "take_bone";
			default -> null;
		};
	}

	/** Server: the interact key pressed on it ({@link #keyLabel} says what it does). */
	public void keyUse(Player player) {
		if (!(level() instanceof ServerLevel level) || keyLabel(player) == null || !player.isAlive() || player.isSpectator()
			|| !player.isWithinEntityInteractionRange(this, 1.0)) {
			return;
		}
		if (player.getUUID().equals(pressBy)) {
			pressBy = null;
		}
		if (isOnFire() && burns()) {
			patOut(level);
			return;
		}
		if (handSized()) {
			pickUp(level, player);
			return;
		}
		tapped(level, player);
	}

	/**
	 * Vanilla+ (no body menu; Andy, 2026-12-12: "a single tap right click should drag whatever corpse"). A right-click of an
	 * empty hand on it let go before it became a hold (from the client's {@code LootGesture}, the moment it's let go, or
	 * {@link #tickPress} after): it's taken hold of at once, dragged (a small one up by the neck). The press is spent.
	 */
	public void tapTake(Player player) {
		if (!(level() instanceof ServerLevel level) || isRemoved() || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (player.getUUID().equals(pressBy)) {
			pressBy = null;
		}
		if (grabCooldown > 0 || !player.getMainHandItem().isEmpty() || carrier() != null || dragger() != null || hook() != null
			|| isPassenger() || carriedBy(player) != null || draggedBy(player) != null || Wear.fading(wear()) || ashen()
			|| isOnFire() && burns() || !player.isWithinEntityInteractionRange(this, 1.0)) {
			return;
		}
		if (isHeavy()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.too_heavy"));
			return;
		}
		if (touchGap(player) > LIFT_GAP) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.too_far"));
			return;
		}
		if (isTumbling() || falling()) {
			// caught as it falls: into the arms if it can be lifted, as the hold does
			if (!tooBigToLift()) {
				carry(level, player);
			}
			return;
		}
		takeUp(level, player, false);
	}

	/**
	 * Vanilla+: the second tap of a double tap, on the body the first tap took hold of (Andy, 2026-12-01: "double tap right
	 * click should get you to the loot menu"): it's let go where it is and its loot screen opens. A carcass has none, so it
	 * stays in hand.
	 */
	public void doubleTapped(Player player) {
		// (a hand-sized one, a bird or fish held by the neck, has nothing to search: it stays in hand)
		if (!(level() instanceof ServerLevel) || kind == CorpseKind.ANIMAL || handSized()) {
			return;
		}
		if (draggedBy(player) == this) {
			stopDrag();
		} else if (carriedBy(player) == this) {
			drop(player);
		}
		lootGesture(player);
	}

	/**
	 * Server: {@code player}, dragging this, sets it down on the spot they point at ({@code at}, within reach; Vanilla+ sneak +
	 * right-click, Andy 2026-12-12): swung over and laid there. One too heavy for them to lift stays in their hand, and
	 * they're told.
	 */
	public void setDownFromDrag(Player player, Vec3 at) {
		if (this.entityData.get(DRAGGER) != player.getId()) {
			return;
		}
		if (!liftableBy(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.too_heavy_set_down"));
			return;
		}
		swingTo(player, at);
	}

	/** Server, each tick: a plain press let go, if it was a tap, is the search ({@link #tapped}). */
	private void tickPress(ServerLevel level) {
		if (pressBy == null) {
			return;
		}
		long now = level.getGameTime();
		if (now - pressLast <= HOLD_GRACE) {
			// still held (a repeat came within the last beat of the use key's own): the bar fills from the press, and it's
			// taken hold of once it's full. A press let go doesn't run on to it in the grace after
			if (!pressOver && now - pressLast <= USE_REPEAT + 1) {
				Player holder = level.getPlayerByUUID(pressBy);
				if (holder == null || !holder.isAlive() || holder.isSpectator() || holder.isShiftKeyDown() || hook() != null
					|| !holder.isWithinEntityInteractionRange(this, 1.0) || !takeHoldTick(holder, now - pressStart)) {
					pressOver = true;
				}
			}
			return;
		}
		java.util.UUID by = pressBy;
		// any press let go before it was a hold takes hold of it, if the client's word didn't already (tapTake). Andy
		// (2026-12-13, his interact key pick): "right click tap was a drag" with Jaymo's Powers too; the search went to the
		// interact key (keyUse), and the body menu opens on a tap of the body you're dragging
		boolean take = !pressOver;
		pressBy = null;
		Player player = take ? level.getPlayerByUUID(by) : null;
		if (player == null || !player.isAlive() || player.isSpectator() || !player.getMainHandItem().isEmpty() || carrier() != null || dragger() != null
			|| hook() != null || !player.isWithinEntityInteractionRange(this, 1.0)) {
			return;
		}
		tapTake(player);
	}

	/**
	 * Whether a plain tap on a body opens a menu of what can be done to it (Jaymo's Powers' body menu, Andy 2026-12-01: "make
	 * it consistent and also the interact window with all the options"), so the tap itself does nothing here.
	 */
	public static java.util.function.Predicate<Player> tapMenu = player -> false;
	/** Set (both sides) when that menu is there: a tap on the body you're dragging opens it too (lift, throw, let go). */
	public static boolean menuPresent;

	/**
	 * Andy (2026-12-01): "add an option to the window for rolling the body, so you can identify people on a battlefield". The
	 * body menu's "roll over" row turns a body lying loose over onto its other side, rolled toward whoever turns it: a turn
	 * of {@link #ROLL_STEP} radians a tick about its length (hips to shoulders) for {@link #ROLL_TICKS} ticks, kept on the
	 * ground it lay on, then let fall and settle as it lands.
	 */
	public static final int ROLL_TICKS = 8;
	static final double ROLL_STEP = Math.PI / ROLL_TICKS;
	/** A roll under way: ticks of it done, and which way it turns (1 or -1). */
	private int rollDone = -1, rollWay;

	/** Whether the menu offers to roll it over: lying loose on the ground (not sat against a wall, keeling over or tied down). */
	public boolean rollable() {
		return lyingLoose() && !keeling() && (ragdoll == null || ragdoll.propped() == null && !ragdoll.body.pinned());
	}

	/** One tick of rolling it over for {@code player} ({@link #ROLL_TICKS}): true while the roll goes on. */
	public boolean rollStep(net.minecraft.server.level.ServerPlayer player) {
		if (!(level() instanceof ServerLevel level) || !rollable()) {
			rollDone = -1;
			return false;
		}
		ensureRagdoll();
		RagdollBody body = ragdoll.body;
		if (drawnOnSide()) {
			return rollSide(level, body);
		}
		// its length: from the middle of the hips (the torso's far corners) to the middle of the shoulders (the near ones)
		double hx = (body.x[RagdollRig.BOTTOM_RIGHT] + body.x[RagdollRig.BOTTOM_LEFT]) * 0.5, hy = (body.y[RagdollRig.BOTTOM_RIGHT] + body.y[RagdollRig.BOTTOM_LEFT]) * 0.5,
			hz = (body.z[RagdollRig.BOTTOM_RIGHT] + body.z[RagdollRig.BOTTOM_LEFT]) * 0.5;
		double sx = (body.x[RagdollRig.TOP_RIGHT] + body.x[RagdollRig.TOP_LEFT]) * 0.5, sy = (body.y[RagdollRig.TOP_RIGHT] + body.y[RagdollRig.TOP_LEFT]) * 0.5,
			sz = (body.z[RagdollRig.TOP_RIGHT] + body.z[RagdollRig.TOP_LEFT]) * 0.5;
		double ax = sx - hx, ay = sy - hy, az = sz - hz;
		double len = Math.sqrt(ax * ax + ay * ay + az * az);
		if (len < 1.0E-4) {
			rollDone = -1;
			return false;
		}
		ax /= len;
		ay /= len;
		az /= len;
		double cx = (hx + sx) * 0.5, cy = (hy + sy) * 0.5, cz = (hz + sz) * 0.5;
		if (rollDone < 0) {
			// the side further from them comes up and over toward them
			int far = player.distanceToSqr(body.x[RagdollRig.TOP_RIGHT], body.y[RagdollRig.TOP_RIGHT], body.z[RagdollRig.TOP_RIGHT])
				> player.distanceToSqr(body.x[RagdollRig.TOP_LEFT], body.y[RagdollRig.TOP_LEFT], body.z[RagdollRig.TOP_LEFT])
				? RagdollRig.TOP_RIGHT : RagdollRig.TOP_LEFT;
			double fx = body.x[far] - cx, fy = body.y[far] - cy, fz = body.z[far] - cz;
			// the far side's way under the turn (axis cross offset): up, for the roll to go toward them
			double up = az * fx - ax * fz;
			rollWay = up >= 0.0 ? 1 : -1;
			rollDone = 0;
			play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.7F);
		}
		double ground = body.bottom();
		double angle = rollWay * ROLL_STEP;
		double sin = Math.sin(angle), cos = Math.cos(angle);
		for (int i = 0; i < body.rig.count; i++) {
			double vx = body.x[i] - cx, vy = body.y[i] - cy, vz = body.z[i] - cz;
			// Rodrigues: v cos + (a x v) sin + a (a . v)(1 - cos)
			double dot = ax * vx + ay * vy + az * vz;
			double kx = ay * vz - az * vy, ky = az * vx - ax * vz, kz = ax * vy - ay * vx;
			body.x[i] = body.px[i] = cx + vx * cos + kx * sin + ax * dot * (1.0 - cos);
			body.y[i] = body.py[i] = cy + vy * cos + ky * sin + ay * dot * (1.0 - cos);
			body.z[i] = body.pz[i] = cz + vz * cos + kz * sin + az * dot * (1.0 - cos);
		}
		// kept on the ground it lay on, not swung down into it or up off it
		body.translate(0.0, ground - body.bottom(), 0.0);
		body.wake();
		if (++rollDone < ROLL_TICKS) {
			return true;
		}
		// over: it flops down onto its other side
		rollDone = -1;
		body.translate(0.0, 0.05, 0.0);
		jolt(false);
		play(level, SoundEvents.PLAYER_SMALL_FALL, 0.8F);
		return false;
	}

	/**
	 * Whether it's drawn lying on its side whatever its physics does (see the client's RagdollPose): four-legged bodies and
	 * birds. Its physics often lies on its back or sits up on its rump under that, so turning the physics about its own
	 * length rolled a sheep end over end onto its head (Andy 2026-12-01: "sheep bodies should roll on the opposite axis,
	 * like the raptor did"). These roll as drawn instead ({@link #rollSide}).
	 */
	private boolean drawnOnSide() {
		RagdollRig.Shape shape = rig().shape;
		return shape == RagdollRig.Shape.QUADRUPED || shape == RagdollRig.Shape.BOX && Corpses.isBird(sourceType());
	}

	/** The side a body drawn on its side lies with up now (1 its right, -1 its left), as everyone draws it (RagdollRig#sideUp). */
	private int sideUp(RagdollBody body) {
		int n = body.rig.count;
		float[] x = new float[n], y = new float[n], z = new float[n], frame = new float[9];
		for (int i = 0; i < n; i++) {
			x[i] = (float) body.x[i];
			y[i] = (float) body.y[i];
			z[i] = (float) body.z[i];
		}
		RagdollRig.frame(x, y, z, frame);
		return RagdollRig.sideUp(frame, RagdollRig.tie(getId(), rolls()));
	}

	/** The side up before the roll under way ({@link #rollSide}). */
	private int rollFrom;

	/**
	 * One tick of rolling over a body drawn on its side ({@link #drawnOnSide}): everyone draws it turning over its back about
	 * its length onto its other side (the client's ClientRagdolls, told by {@link #ROLLS}) for {@link #ROLL_TICKS} ticks;
	 * then its physics is laid down on that side along the way it lay, still, so it stays there until something moves it.
	 */
	private boolean rollSide(ServerLevel level, RagdollBody body) {
		if (rollDone < 0) {
			rollFrom = sideUp(body);
			rollDone = 0;
			this.entityData.set(ROLLS, rolls() + 1);
			play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.7F);
		}
		if (++rollDone < ROLL_TICKS) {
			return true;
		}
		rollDone = -1;
		int n = body.rig.count;
		float[] x = new float[n], y = new float[n], z = new float[n], frame = new float[9];
		for (int i = 0; i < n; i++) {
			x[i] = (float) body.x[i];
			y[i] = (float) body.y[i];
			z[i] = (float) body.z[i];
		}
		RagdollRig.frame(x, y, z, frame);
		// the way it lies along the ground, as it's drawn: where its head points, or its belly if it sits bolt upright
		float lx = frame[3], lz = frame[5];
		if (lx * lx + lz * lz < 0.04F) {
			lx = frame[6];
			lz = frame[8];
		}
		float yaw = lx * lx + lz * lz < 1.0E-6F ? getYRot() : (float) Math.toDegrees(Math.atan2(-lx, lz));
		double mx = 0.0, mz = 0.0;
		for (int i = 0; i < 4; i++) {
			mx += body.x[i] * 0.25;
			mz += body.z[i] * 0.25;
		}
		RagdollBody laid = RagdollBody.lying(body.rig, mx, body.bottom(), mz, yaw, true, poseSeed(), rollFrom < 0);
		// its torso's middle where it was
		double nx = 0.0, nz = 0.0;
		for (int i = 0; i < 4; i++) {
			nx += laid.x[i] * 0.25;
			nz += laid.z[i] * 0.25;
		}
		laid.translate(mx - nx, 0.0, mz - nz);
		for (int i = 0; i < n; i++) {
			body.x[i] = body.px[i] = laid.x[i];
			body.y[i] = body.py[i] = laid.y[i];
			body.z[i] = body.pz[i] = laid.z[i];
		}
		body.settle();
		ragdoll.send(this);
		play(level, SoundEvents.PLAYER_SMALL_FALL, 0.8F);
		return false;
	}

	/** The menu's "pull an arrow" row (a body with no loot screen: an animal's carcass, a fish, a machine) and its bone row. */
	public void menuTap(Player player) {
		if (level() instanceof ServerLevel level && carrier() == null && dragger() == null && player.isWithinEntityInteractionRange(this, 1.0)) {
			tapped(level, player);
		}
	}

	/**
	 * Andy (2026-12-09): "shift right click tap should now always open the corpse inventory, it should also always be number 1
	 * in this menu". Whether this body has a loot screen to open whatever is left on it, arrows in it or not: anything but an
	 * animal's carcass, a fish (looted in one go) or a machine (stripped where it lies). Server (its kind isn't synced).
	 */
	public boolean hasInventory() {
		return kind != CorpseKind.ANIMAL && !isFish() && !isMachine();
	}

	/**
	 * Andy's pick (2026-12-09): each player searches a body for themselves, and closing the screen keeps how far they got:
	 * player → how many of its searched slots they've turned up ({@link CorpseLootMenu}). Kept while the body is loaded.
	 */
	private final java.util.Map<java.util.UUID, Integer> searchedBy = new java.util.HashMap<>();

	/** How many of this body's searched slots {@code player} has turned up so far. */
	int searchedBy(Player player) {
		return searchedBy.getOrDefault(player.getUUID(), 0);
	}

	void setSearchedBy(Player player, int found) {
		searchedBy.merge(player.getUUID(), found, Math::max);
	}

	/** Server, once {@link CorpseSearch}'s bar is full: the loot screen, its pockets still to be searched. */
	void openSearch(net.minecraft.server.level.ServerPlayer player, boolean sneaking) {
		if (level() instanceof ServerLevel level && !isRemoved() && lootable()) {
			openLoot(level, player, true, sneaking);
		}
	}

	/** The menu's "take a bone" row: a bare skeleton gives up a bone, a tug at a time (arrows in it come out from the loot screen). */
	public void takeBone(Player player) {
		if (level() instanceof ServerLevel level && kind == CorpseKind.SKELETON && carrier() == null && dragger() == null
			&& player.isWithinEntityInteractionRange(this, 1.0)) {
			pullBone(level, player);
		}
	}

	/**
	 * Andy (2026-12-09): the sneak tap, the loot gesture and the menu's first row: its loot screen, even with arrows still in it
	 * (pulled from the screen now) or nothing left on it. A body with no screen ({@link #hasInventory}) does what a tap did:
	 * an arrow first, then what's on it.
	 */
	public void openInventory(Player player) {
		if (!(level() instanceof ServerLevel level) || carrier() != null || dragger() != null || !player.isWithinEntityInteractionRange(this, 1.0)) {
			return;
		}
		if (hasInventory()) {
			if (!isPlayerCorpse() && player instanceof net.minecraft.server.level.ServerPlayer server) {
				// (Andy, 2026-12-09: "search should take some time": a short bar first, then the search: CorpseSearch)
				if (!CorpseSearch.opening(player, this)) {
					CorpseSearch.begin(server, this);
				}
			} else {
				// (a player's body shows everything at once, so their things are got back fast: Andy's pick)
				openLoot(level, player, true);
			}
		} else if (com.jaymoskitchen.archery.StuckArrows.total(arrows()) > 0) {
			pullArrow(level, player);
		} else if (kind != CorpseKind.ANIMAL || isFish()) {
			syncTap();
			if (tapDoes() == TAP_LOOT) {
				lootNow(level, player);
			}
		}
	}

	/** Arrows still stuck in it (the menu's "pull out an arrow" row). */
	public int arrowsIn() {
		return com.jaymoskitchen.archery.StuckArrows.total(arrows());
	}

	/** Lying loose for the menu's rows: not held, dragged, hung, burning, falling, fading or ash. */
	public boolean lyingLoose() {
		return lootable() && !isTumbling() && !falling();
	}

	/**
	 * Andy (2026-12-11): "right click tap looting didnt seem to work until the mob was on the ground, it should work with a tap
	 * on any corpse". What it has on it can be gone through ({@link #lyingLoose}, falling or not): still keeling over as it
	 * dies, tumbling, thrown, or sat against a wall. Not held, dragged, hung, in a cart, burning, fading or ash.
	 */
	public boolean lootable() {
		return !isRemoved() && carrier() == null && dragger() == null && hook() == null && !isPassenger()
			&& !(isOnFire() && burns()) && !ashen() && !Wear.fading(wear());
	}

	/** Whether {@code player} can take it up in their arms (not too big for them, not solid iron). */
	public boolean liftableBy(Player player) {
		return !isHeavy() && !(tooBigToLift() && !(Hauling.canLiftBig(player) && !isHuge()));
	}

	/**
	 * One tick of the menu's "drag" ({@code lift} false) or "lift" row, as a hold of use would: the bar fills, then it's taken
	 * hold of. True while it goes on.
	 */
	public boolean menuTakeHold(Player player, boolean lift) {
		if (!(level() instanceof ServerLevel level) || carriedBy(player) == this || draggedBy(player) == this) {
			return false;
		}
		if (isHeavy()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.too_heavy"));
			return false;
		}
		if (touchGap(player) > LIFT_GAP) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.too_far"));
			return false;
		}
		if (!lift && kind != CorpseKind.PLAYER && fitsInPocket()) {
			carry(level, player);
			return false;
		}
		grab(level, player, !lift);
		return carrier() == null && dragger() == null;
	}

	/**
	 * Server: {@code player}, dragging this, takes it up into their arms (sneak + use while dragging, as with someone downed:
	 * Andy, 2026-12-01, "make it consistent"). Too big for them, it's still dragged and they're told.
	 */
	public void liftFromDrag(Player player) {
		if (this.entityData.get(DRAGGER) != player.getId() || !(level() instanceof ServerLevel level)) {
			return;
		}
		if (!liftableBy(player)) {
			player.sendOverlayMessage(Component.translatable(isHeavy() ? "message.jaymoskitchen.corpse.too_heavy" : "message.jaymoskitchen.corpse.too_big_lift"));
			return;
		}
		this.entityData.set(DRAGGER, -1);
		carry(level, player);
	}

	/**
	 * Andy (2026-11-20): "tap can loot". A tap of an empty hand: (0.5.23) arrows still in it come out first, one a tap; a
	 * fish's loot comes out and the body's gone; a machine is stripped; a player's body gives back what they carried; a
	 * skeleton's gear comes off, then its bones; anything else is searched. An animal's carcass has nothing to take by hand:
	 * where it is in its bleeding, or how to move it.
	 */
	private void tapped(ServerLevel level, Player player) {
		if (com.jaymoskitchen.archery.StuckArrows.total(arrows()) > 0) {
			pullArrow(level, player);
			return;
		}
		lootNow(level, player);
	}

	/**
	 * Andy (2026-12-01): "double tap right click should get you to the loot menu or shift right click. there needs to be consistency". From the
	 * client ({@code LootGesture}): use double tapped on it, or tapped sneaking, whatever is in hand and however many arrows
	 * are still in it: what's on it. The press that came with it is spent, so it pulls no arrow and takes no hold.
	 */
	public void lootGesture(Player player) {
		if (!(level() instanceof ServerLevel level) || isRemoved() || !player.isAlive() || player.isSpectator() || Wear.fading(wear()) || ashen()
			|| isOnFire() && burns() || carrier() != null || dragger() != null || kind == CorpseKind.ANIMAL
			|| handSized() || carriedBy(player) != null || draggedBy(player) != null || player.containerMenu instanceof CorpseLootMenu
			|| !player.isWithinEntityInteractionRange(this, 1.0)) {
			return;
		}
		if (player.getUUID().equals(pressBy)) {
			pressBy = null;
		}
		if (player.getUUID().equals(liftBy)) {
			liftBy = null;
		}
		// (Andy, 2026-12-09: the loot screen whatever is on it, as the sneak tap)
		openInventory(player);
	}

	/**
	 * Andy (2026-12-09): "shift right click tap should now always open the corpse inventory" (it pulled arrows and bones first,
	 * 2026-12-04). Sneak and a tap of use on a body (from the client's {@code LootGesture}): its loot screen
	 * ({@link #openInventory}), the arrows in it pulled from there; a skeleton's bones come from the body menu. The press that
	 * came with it is spent, so it takes no hold.
	 */
	public void sneakTap(Player player) {
		if (!(level() instanceof ServerLevel level) || isRemoved() || !player.isAlive() || player.isSpectator() || Wear.fading(wear()) || ashen()
			|| isOnFire() && burns() || carrier() != null || dragger() != null || handSized()
			|| carriedBy(player) != null || draggedBy(player) != null || player.containerMenu instanceof CorpseLootMenu
			|| !player.isWithinEntityInteractionRange(this, 1.0)) {
			return;
		}
		if (player.getUUID().equals(pressBy)) {
			pressBy = null;
		}
		if (player.getUUID().equals(liftBy)) {
			liftBy = null;
		}
		openInventory(player);
	}

	/** What's on it, arrows or no: {@link #tapped}'s answer once they're out. */
	private void lootNow(ServerLevel level, Player player) {
		if (isFish()) {
			lootFish(level);
			return;
		}
		if (isMachine()) {
			if (!wearsAttached() || !openLoot(level, player)) {
				search(level, player);
			}
			return;
		}
		switch (kind) {
			case ANIMAL -> {
				if (Hanging.use(this, level, player, ItemStack.EMPTY) == null) {
					player.sendOverlayMessage(Component.translatable(tooBigToLift() ? "message.jaymoskitchen.corpse.too_big" : "message.jaymoskitchen.corpse.lift_hint"));
				}
			}
			case PLAYER -> lootPlayer(level, player);
			case SKELETON -> {
				if (!openLoot(level, player)) {
					pullBone(level, player);
				}
			}
			default -> {
				if (!openLoot(level, player)) {
					search(level, player);
				}
			}
		}
	}

	// ---- the loot screen ---------------------------------------------------------------------------------------------

	/**
	 * Andy (2026-11-20): "there should be a screen that opens like a chest when you loot enemies, after tapping to remove
	 * arrows, a window showing their corpse in the inventory slot, and all their gear should open. this way you dont always
	 * need to take everything." A tap (once the arrows are out) opens {@link CorpseLootMenu}: the body drawn in the middle,
	 * what it wears and holds beside it, its pockets on the right; take only what you want, the rest stays on it. Everyone
	 * looking shares one {@link CorpseLoot}. False (nothing opened) if it has nothing left on it.
	 */
	private boolean openLoot(ServerLevel level, Player player) {
		return openLoot(level, player, false);
	}

	/** {@link #openLoot}, opened anyway with nothing on it when {@code always} (Andy, 2026-12-09: "always open the corpse inventory"). */
	private boolean openLoot(ServerLevel level, Player player, boolean always) {
		return openLoot(level, player, always, false);
	}

	/** {@link #openLoot}, the search begun as if started sneaking or not ({@link CorpseSearch}). */
	private boolean openLoot(ServerLevel level, Player player, boolean always, boolean sneaking) {
		if (!(player instanceof net.minecraft.server.level.ServerPlayer server)) {
			return false;
		}
		loot.removeIf(ItemStack::isEmpty);
		// (what it wears of the Frostborn's work counts too, read now if the body is fresh)
		fittedPieces();
		if (looting == null && nothingOn()) {
			searched = true;
			syncTap();
			if (!always) {
				return false;
			}
		}
		if (looting == null) {
			// (the harness is worn first: wornGear marks the gear as worn, and the harness is worn by the same mark)
			ItemStack[] harness = wornHarness();
			ItemStack[] fitted = fittedPieces();
			int[] bits = fittedBits();
			ItemStack[] pieces = new ItemStack[bits.length];
			for (int i = 0; i < bits.length; i++) {
				int at = java.util.Arrays.stream(CorpseFitted.BITS).boxed().toList().indexOf(bits[i]);
				pieces[i] = at >= 0 && at < fitted.length ? fitted[at].copy() : ItemStack.EMPTY;
			}
			looting = new CorpseLoot(this, wornGear(), harness, pieces, bits);
		}
		CorpseLoot shared = looting;
		server.openMenu(new net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider<Integer>() {
			@Override
			public Integer getScreenOpeningData(net.minecraft.server.level.ServerPlayer p) {
				return getId();
			}

			@Override
			public Component getDisplayName() {
				return CorpseEntity.this.getDisplayName();
			}

			@Override
			public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inventory, Player p) {
				CorpseLootMenu menu = new CorpseLootMenu(id, inventory, shared);
				menu.beginSearch(p, searchedBy(p), sneaking);
				return menu;
			}
		});
		rummaged();
		play(level, SoundEvents.BUNDLE_DROP_CONTENTS, 1.0F);
		return true;
	}

	/**
	 * Andy: "when players are killed, they should keep the loot on their corpse like npcs do, now accessed with a right
	 * click". A player's body opens the loot screen on everything they carried, for anyone; with nothing left on it, a
	 * reminder that it gets up unless it's burned.
	 */
	private void lootPlayer(ServerLevel level, Player player) {
		if (!openLoot(level, player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.burn_zombie"));
		}
	}

	/** Nothing left on it for the loot screen: no pockets, no gear, nothing a player carried. */
	private boolean nothingOn() {
		return loot.stream().allMatch(ItemStack::isEmpty) && hotbar.stream().allMatch(ItemStack::isEmpty) && !hasGearCached();
	}

	/** {@link #hasGear}, read again only when the look has changed. */
	private boolean hasGearCached() {
		String look = look();
		if (!look.equals(gearLook)) {
			gearLook = look;
			gearCached = hasGear();
		}
		return gearCached;
	}

	/** Server: what a tap would do now ({@link #TAP}), as {@link #tapped} decides it. */
	private void syncTap() {
		int now;
		if (isFish()) {
			now = TAP_LOOT;
		} else if (isMachine()) {
			now = this.entityData.get(CRUMBLING) ? TAP_NOTHING : TAP_LOOT;
		} else if (kind == CorpseKind.ANIMAL) {
			now = TAP_NOTHING;
		} else if (looting != null || !nothingOn()) {
			now = TAP_LOOT;
		} else {
			now = kind == CorpseKind.SKELETON ? TAP_BONE : TAP_NOTHING;
		}
		this.entityData.set(TAP, now);
	}

	/** Client: what a tap (once the arrows are out) does to it now: {@link #TAP_NOTHING}, {@link #TAP_LOOT} or {@link #TAP_BONE}. */
	public int tapDoes() {
		return this.entityData.get(TAP);
	}

	/** Whether it still wears or holds anything. */
	private boolean hasGear() {
		CompoundTag tag = parse(look());
		return tag != null && (!tag.getCompoundOrEmpty("equipment").isEmpty() || !isPlayerCorpse() && CorpseHarness.present(tag))
			|| fittedCount() > 0;
	}

	/**
	 * Server: what it still wears of the Frostborn's work or a smith's limbs, in {@link CorpseFitted#BITS} order (empty
	 * where nothing), read from the body rebuilt from its look (once a look), and told to the clients ({@link #FITTED}).
	 */
	ItemStack[] fittedPieces() {
		String look = look();
		if (!look.equals(fittedLook)) {
			fittedLook = look;
			fittedPieces = isPlayerCorpse() || level().isClientSide() ? new ItemStack[0] : CorpseFitted.on(rebuild());
			if (!level().isClientSide()) {
				this.entityData.set(FITTED, CorpseFitted.mask(fittedPieces));
			}
		}
		return fittedPieces;
	}

	/** How many pieces of the Frostborn's work or a smith's limbs it still wears (both sides: the loot screen's slots for them). */
	public int fittedCount() {
		return Integer.bitCount(this.entityData.get(FITTED));
	}

	/** The pieces it still wears, as {@link #fittedCount} counts them: their bits, in {@link CorpseFitted#BITS} order. */
	int[] fittedBits() {
		int mask = this.entityData.get(FITTED);
		return java.util.Arrays.stream(CorpseFitted.BITS).filter(bit -> (mask & bit) != 0).toArray();
	}

	/** Server: the piece {@code bit} was taken off it on the loot screen: it's drawn without it from now on. */
	void takeFitted(int bit) {
		CompoundTag tag = parse(look());
		if (tag == null) {
			return;
		}
		CorpseFitted.take(tag, bit);
		String look = tag.toString();
		if (!look.equals(look())) {
			this.entityData.set(LOOK, look);
		}
		this.entityData.set(FITTED, this.entityData.get(FITTED) & ~bit);
		fittedLook = look;
		fittedPieces = fittedPieces.clone();
		for (int i = 0; i < CorpseFitted.BITS.length && i < fittedPieces.length; i++) {
			if (CorpseFitted.BITS[i] == bit) {
				fittedPieces[i] = ItemStack.EMPTY;
			}
		}
	}

	/**
	 * What it wears and holds, slot by slot in {@link #GEAR} order (empty where nothing), worn the way {@link #takeGear}
	 * wears it. The wear is put on once, the first time it's looked at, and kept on the body, so looking again (or taking
	 * it off some other way later) doesn't wear it a second time.
	 */
	ItemStack[] wornGear() {
		ItemStack[] out = new ItemStack[GEAR.length];
		java.util.Arrays.fill(out, ItemStack.EMPTY);
		CompoundTag tag = parse(look());
		if (tag == null) {
			return out;
		}
		CompoundTag gear = tag.getCompoundOrEmpty("equipment");
		var ops = registryAccess().createSerializationContext(NbtOps.INSTANCE);
		for (int i = 0; i < GEAR.length; i++) {
			String slot = GEAR[i];
			if (!gear.contains(slot)) {
				continue;
			}
			ItemStack stack = ItemStack.CODEC.parse(ops, gear.get(slot)).result().orElse(ItemStack.EMPTY);
			if (!stack.isEmpty() && stack.isDamageableItem() && !preserved(tag, slot) && !gearWorn) {
				wear(stack, kind == CorpseKind.SKELETON && slot.equals("mainhand"));
			}
			out[i] = stack;
		}
		if (!gearWorn) {
			gearWorn = true;
			putGear(out);
		}
		return out;
	}

	/** Puts {@code gear} (in {@link #GEAR} order) back on it as what it wears and holds, so it's drawn wearing just that. */
	void putGear(ItemStack[] gear) {
		CompoundTag tag = parse(look());
		if (tag == null) {
			return;
		}
		var ops = registryAccess().createSerializationContext(NbtOps.INSTANCE);
		CompoundTag equipment = new CompoundTag();
		for (int i = 0; i < GEAR.length && i < gear.length; i++) {
			if (gear[i].isEmpty()) {
				continue;
			}
			net.minecraft.nbt.Tag saved = ItemStack.CODEC.encodeStart(ops, gear[i]).result().orElse(null);
			if (saved != null) {
				equipment.put(GEAR[i], saved);
			}
		}
		if (equipment.isEmpty()) {
			tag.remove("equipment");
		} else {
			tag.put("equipment", equipment);
		}
		String look = tag.toString();
		if (!look.equals(look())) {
			this.entityData.set(LOOK, look);
		}
	}

	/**
	 * What a mob's body wears of the harness (Jaymo's Kingdoms; see {@link CorpseHarness}), by place, read out of its look and
	 * worn the way its gear is: put on once, the first time it's looked at (before {@link #wornGear} marks the gear worn), and
	 * kept on the body. A player's body keeps its harness in its own slots, so none here. Empty if it wears none.
	 */
	ItemStack[] wornHarness() {
		CompoundTag tag = isPlayerCorpse() ? null : parse(look());
		if (tag == null) {
			return new ItemStack[0];
		}
		ItemStack[] harness = CorpseHarness.read(tag, registryAccess().createSerializationContext(NbtOps.INSTANCE));
		if (!gearWorn) {
			boolean worn = false;
			for (ItemStack piece : harness) {
				if (!piece.isEmpty() && piece.isDamageableItem()) {
					wear(piece, false);
					worn = true;
				}
			}
			if (worn) {
				putHarness(harness);
			}
		}
		return harness;
	}

	/** Puts {@code harness} (by place, as {@link #wornHarness} gave it) back on it as what it wears, so it's drawn wearing just that. */
	void putHarness(ItemStack[] harness) {
		CompoundTag tag = parse(look());
		if (tag == null) {
			return;
		}
		CorpseHarness.write(tag, harness, registryAccess().createSerializationContext(NbtOps.INSTANCE));
		String look = tag.toString();
		if (!look.equals(look())) {
			this.entityData.set(LOOK, look);
		}
	}

	/** How many places of harness the loot screen shows for this body (0 for a player's, or a body with none on it). */
	public int harnessPlaces() {
		CompoundTag tag = isPlayerCorpse() ? null : parse(look());
		return tag == null ? 0 : CorpseHarness.places(tag);
	}

	/** Its pockets, as they are (the loot screen reads and takes from this list itself). */
	List<ItemStack> pockets() {
		return loot;
	}

	/** A player took something off it in the loot screen. */
	void lootTaken(Player player, boolean gear) {
		if (level() instanceof ServerLevel level) {
			rummaged();
			play(level, gear ? SoundEvents.ARMOR_EQUIP_GENERIC.value() : SoundEvents.BUNDLE_REMOVE_ONE, 0.9F);
		}
		if (!isPlayerCorpse()) {
			// (taking a player's things off their body isn't robbing the dead, as it never was)
			robbed(player);
		}
	}

	/** A player put something on it in the loot screen: heard as going in a pocket or on the body (never robbing it). */
	void lootGiven(boolean gear) {
		if (level() instanceof ServerLevel level) {
			rummaged();
			play(level, gear ? SoundEvents.ARMOR_EQUIP_GENERIC.value() : SoundEvents.BUNDLE_INSERT, 0.9F);
		}
		syncTap();
	}

	/** The last one looking has closed the loot screen: what's left stays on it. */
	void lootClosed(CorpseLoot closed) {
		if (looting == closed) {
			looting = null;
		}
		loot.removeIf(ItemStack::isEmpty);
		if (loot.isEmpty()) {
			searched = true;
		}
		if (kind == CorpseKind.SKELETON && !collapsed && looting == null && carrier() == null && comesApart() && nothingOn()
			&& level() instanceof ServerLevel level) {
			// stripped bare and the screen shut: its bones come apart
			collapse(level);
		}
		syncTap();
	}

	private InteractionResult interactAnimal(ServerLevel level, Player player, ItemStack held) {
		if (!com.jaymoskitchen.butchery.Butchery.on()) {
			return chopForDrops(level, player, held);
		}
		// (0.5.51) on a meat hook, or started on (bled, or being bled): its next step
		if (!death.isEmpty() && (held.is(Corpses.BUTCHERING_TOOLS) || held.is(Corpses.CRACKING_ROCKS)
			|| held.is(com.jaymoskitchen.butchery.Butchery.CLEAVERS) || held.is(com.jaymoskitchen.butchery.Butchery.SKINNING_KNIVES))) {
			if (!spoiled.isEmpty() && !death.equals(CleanKill.BURNT) && Hanging.skill(player) >= Hanging.SKILL_SAVES) {
				// a practised butcher trims round the damage: nothing's lost
				addLoot(spoiled);
				spoiled = new ArrayList<>();
				death = CleanKill.CLEAN;
				syncKill();
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.death.saved"));
				return InteractionResult.SUCCESS_SERVER;
			}
			if (!deathTold && reads(player)) {
				// looked over before the first cut: what dying that way did to it
				deathTold = true;
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.death." + death));
				return InteractionResult.SUCCESS_SERVER;
			}
		}
		// a sword or a dagger held on it guts it, a stroke at a time
		InteractionResult gutting = Gutting.use(this, level, player, held);
		if (gutting != null) {
			return gutting;
		}
		InteractionResult step = Hanging.use(this, level, player, held);
		if (step != null) {
			return step;
		}
		// (0.5.77) a small one (a crab, a chicken, a rabbit) is cracked open with a loose rock, no tools needed
		if (held.is(Corpses.CRACKING_ROCKS) && fitsInPocket()) {
			return crack(level, player);
		}
		// (0.5.31) too big to carry anywhere: cut up where it lies, a piece at a time
		if (held.is(Corpses.BUTCHERING_TOOLS) && tooBigToLift() && !onButcherBlock()) {
			return cutUp(level, player, held);
		}
		// an axe (or a primitive or bone knife) butchers it anywhere; on a butcher block it's done properly and pays better
		if (held.is(Corpses.BUTCHERING_TOOLS)) {
			held.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
			chops++;
			jolt(true);
			play(level, SoundEvents.AXE_STRIP.value(), 0.8F + chops * 0.1F);
			level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 0.3, getZ(), 8, 0.3, 0.1, 0.3, 0.1);
			if (chops >= CHOPS) {
				boolean onBlock = onButcherBlock();
				butcher(level, onBlock);
				if (!onBlock) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.rough_job"));
				}
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		if (!held.isEmpty()) {
			player.sendOverlayMessage(Component.translatable(onButcherBlock()
				? "message.jaymoskitchen.corpse.need_axe" : tooBigToLift() ? "message.jaymoskitchen.corpse.too_big" : "message.jaymoskitchen.corpse.carry"));
			return InteractionResult.SUCCESS_SERVER;
		}
		// (0.5.39) too big for one hand: an empty hand held on it takes it by the legs and drags it
		return fitsInPocket() ? carry(level, player) : grab(level, player, true);
	}

	/**
	 * Vanilla+ (no butchering, {@link com.jaymoskitchen.butchery.Butchery#on}). Andy (2026-12-23): "using an axe on a
	 * corpse should now give its regular drops". An axe (or a knife) chopped into an animal's body {@link #CHOPS} times,
	 * anywhere and whatever its size, drops what the animal dropped when it died, all of it (no rough job, no butcher
	 * block, nothing lost to how it died or what ate at it), and the body's gone. Anything else held says so; an empty
	 * hand carries a small one and drags a big one, as before.
	 */
	private InteractionResult chopForDrops(ServerLevel level, Player player, ItemStack held) {
		if (held.is(Corpses.BUTCHERING_TOOLS)) {
			held.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
			chops++;
			jolt(true);
			play(level, SoundEvents.AXE_STRIP.value(), 0.8F + chops * 0.1F);
			level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 0.3, getZ(), 8, 0.3, 0.1, 0.3, 0.1);
			if (chops >= CHOPS && !isMachine()) {
				dropLoot(level);
				level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 0.3, getZ(), 20, 0.4, 0.2, 0.4, 0.2);
				play(level, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F);
				discard();
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		if (!held.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.chop_for_drops"));
			return InteractionResult.SUCCESS_SERVER;
		}
		return fitsInPocket() ? carry(level, player) : grab(level, player, true);
	}

	/**
	 * (0.5.77) A loose rock on a small animal's body: {@link #CHOPS} blows crack it open where it lies, always a rough job
	 * (see {@link #butcher}), however good the spot. The rock isn't used up.
	 */
	private InteractionResult crack(ServerLevel level, Player player) {
		chops++;
		jolt(true);
		play(level, SoundEvents.STONE_HIT, 0.7F + chops * 0.1F);
		level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 0.2, getZ(), 6, 0.2, 0.1, 0.2, 0.1);
		if (chops >= CHOPS) {
			butcher(level, false);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.cracked"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * (0.5.31) Sneak + use with an empty hand, held: the bar fills, and full, it's in your arms. (0.5.83) Let go sooner, the
	 * bar stays where it got to and your next hold carries on (Andy: "every meter should work this way"); someone else's
	 * hold starts it again. A big carcass can't be lifted at all.
	 */
	private InteractionResult lift(ServerLevel level, Player player) {
		return grab(level, player, false);
	}

	/** (0.5.39) The held take: lifted into the arms, or with {@code dragOnly} (or too big to lift) taken by the legs to drag. */
	private InteractionResult grab(ServerLevel level, Player player, boolean dragOnly) {
		if (dragger() != null) {
			// (someone's already hauling it)
			return InteractionResult.SUCCESS_SERVER;
		}
		if (touchGap(player) > LIFT_GAP) {
			// Andy (2026-11-12): "you shouldnt be able to grab them unless you are able to touch it": the lift people have
			// (said once it's a hold: a tap of sneak + use is the loot gesture, done from as far as you reach)
			long at = level.getGameTime();
			if (!player.getUUID().equals(liftBy) || at - liftLast > HOLD_GRACE) {
				liftBy = player.getUUID();
				liftStart = at;
			}
			liftLast = at;
			if (dragOnly || at - liftStart >= TAP_TICKS) {
				liftBy = null;
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.too_far"));
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		long now = level.getGameTime();
		if (!player.getUUID().equals(liftBy)) {
			liftBy = player.getUUID();
			liftStart = now;
		} else if (now - liftLast > HOLD_GRACE) {
			// (0.5.83) let go before: the bar carries on from where it got to
			liftStart = now - Math.max(0L, liftLast - liftStart);
		}
		liftLast = now;
		long held = now - liftStart;
		// (0.5.36) the strong lift what everyone else has to drag
		boolean drags = dragOnly || tooBigToLift() && !(Hauling.canLiftBig(player) && !isHuge());
		if (held >= LIFT_TICKS) {
			liftBy = null;
			if (!dragOnly && comesApart() && losePart(level, LIMBS, player, true)) {
				// rotten through, or bare bone: the limb you took hold of comes away and the rest stays lying
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.came_away"));
				return InteractionResult.SUCCESS_SERVER;
			}
			return drags ? drag(level, player) : carry(level, player);
		}
		// (no load bar while taking hold: Andy, 2026-12-10, as in Jaymo's Powers' lifts)
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * How far apart (blocks of open air between the two boxes) a body may be and still be taken hold of: the 1 block
	 * Jaymo's Powers lets players lift people and mobs from ({@code Carry.LIFT_GAP}).
	 */
	public static final double LIFT_GAP = 1.0;

	/** The open air between {@code who}'s box and this body's (0 when they touch). */
	private double touchGap(Entity who) {
		net.minecraft.world.phys.AABB a = who.getBoundingBox(), b = this.getBoundingBox();
		double dx = Math.max(0.0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
		double dy = Math.max(0.0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
		double dz = Math.max(0.0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/**
	 * (0.5.31) Taken hold of and dragged behind {@code player} (one thing at a time, in the arms or behind): by whichever
	 * part is nearest to hand ({@link #nearestGrip}).
	 */
	private InteractionResult drag(ServerLevel level, Player player) {
		if (carriedBy(player) != null || draggedBy(player) != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.one_at_a_time"));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (isPassenger()) {
			stopRiding();
		}
		if (this.entityData.get(SLUNG) >= 0) {
			unsling(false);
		}
		this.entityData.set(TUMBLING, false);
		// (0.5.51) pulled down off a meat hook
		unhook();
		ensureRagdoll();
		this.entityData.set(GRIP, nearestGrip(player));
		this.entityData.set(DRAGGER, player.getId());
		play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6F);
		// (Vanilla+, Andy 2026-12-12: "the possible actions should show like they do in reason") the client's CarryCard lists
		// them in the top right instead of one long line over the hotbar
		if (menuPresent) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.dragging"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	/** (0.5.31) Whoever is dragging it, if anyone (either side). */
	public @Nullable Entity dragger() {
		int id = this.entityData.get(DRAGGER);
		return id < 0 ? null : level().getEntity(id);
	}

	/** (0.5.31) The carcass this player is dragging, if any (either side). */
	public static @Nullable CorpseEntity draggedBy(Player player) {
		for (CorpseEntity corpse : player.level().getEntitiesOfClass(CorpseEntity.class,
			player.getBoundingBox().inflate(DRAG_LEASH + 2.0), corpse -> corpse.entityData.get(DRAGGER) == player.getId())) {
			return corpse;
		}
		return null;
	}

	/** (0.5.31) Server: let go of; it lies where it was dragged. */
	public void stopDrag() {
		if (this.entityData.get(DRAGGER) < 0) {
			return;
		}
		this.entityData.set(DRAGGER, -1);
		this.entityData.set(HOLD_OUT, 0.0F);
		grabCooldown = GRAB_COOLDOWN;
		if (ragdoll != null) {
			// (0.5.39) dropped from your hands: it falls and slides as it was going
			ragdoll.body.release();
			ragdoll.body.wake();
		} else {
			lieDown(Vec3.ZERO, onButcherBlock());
		}
		if (level() instanceof ServerLevel level) {
			play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.5F);
		}
	}

	/**
	 * Server: {@code player}, dragging this, heaves it away along their look (Andy, 2026-12-01: "I'd also like a way to throw
	 * bodies from a drag"). It goes as a body thrown from the arms does ({@link #toss}: further the smaller it is and the more
	 * brawn you have), a little short of that ({@link #HEAVE_FROM_DRAG}) since it's swung from one end, not held.
	 */
	public void heaveFromDrag(Player player) {
		if (this.entityData.get(DRAGGER) != player.getId()) {
			return;
		}
		float[] size = standingSize();
		double light = tossLightness(size[0], size[1]);
		double fast = HEAVE_FROM_DRAG * TOSS_SPEED * light * (1.0 + TOSS_BRAWN * Math.min(TOSS_BRAWN_MAX, Hauling.brawn(player)));
		Vec3 look = player.getViewVector(1.0F);
		flingFromDrag(player.getDeltaMovement().multiply(1.0, 0.0, 1.0).add(look.scale(fast)).add(0.0, TOSS_LIFT * Math.sqrt(light), 0.0));
		if (level() instanceof ServerLevel level) {
			play(level, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F);
		}
	}

	/**
	 * Server: {@code player}, dragging this, heaves it a little way ahead and lets go (Andy, 2026-12-04: "when dragging right
	 * click heaves them a bit infront of you, scaling with weight"). It lands about {@link #heaveReach} ahead along their
	 * look, a little higher the more they look up: further the lighter it is and the stronger they are, half as far in
	 * water. It costs wind, more the heavier it is ({@link #heaveCost}); out of wind it only goes half as far.
	 */
	private void heaveAhead(Player player, double charge) {
		if (this.entityData.get(DRAGGER) != player.getId() || !(level() instanceof ServerLevel level)) {
			return;
		}
		float[] size = standingSize();
		double share = heaveShare(size[0], size[1]);
		double reach = heaveReach(share, Hauling.brawn(player)) * charge;
		if (isInWater() || player.isInWater()) {
			reach *= HEAVE_WATER;
		}
		if (player instanceof net.minecraft.server.level.ServerPlayer server && !com.jaymoskitchen.climate.Stamina.spend(server, (float) (heaveCost(share) * charge))) {
			reach *= HEAVE_WINDED;
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.heave_winded"));
		}
		Vec3 look = player.getViewVector(1.0F);
		Vec3 ahead = new Vec3(look.x, 0.0, look.z);
		if (ahead.lengthSqr() < 1.0E-4) {
			float yaw = player.getYRot() * Mth.DEG_TO_RAD;
			ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		}
		ahead = ahead.normalize();
		// from where it lies to the spot ahead of the one heaving, lobbed as a set-down is, a little higher looking up
		Vec3 to = player.position().add(ahead.scale(reach));
		Vec3 off = to.subtract(position()).multiply(1.0, 0.0, 1.0);
		flingFromDrag(new Vec3(off.x / SET_DOWN_FLIGHT, SET_DOWN_LIFT + Math.max(0.0, look.y) * HEAVE_LOOK_LIFT, off.z / SET_DOWN_FLIGHT));
		play(level, SoundEvents.PLAYER_ATTACK_WEAK, 0.7F);
		play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6F);
	}

	/**
	 * A right-click heave from a drag: how far ahead of you it lands (blocks) for a person, the nearest and the furthest
	 * anything goes, how steeply that goes with its bulk; brawn's share a point and at most; and what water and running out of
	 * wind leave of it. How much higher it goes for looking straight up.
	 */
	static final double HEAVE_REACH = 2.5, HEAVE_LEAST = 0.5, HEAVE_MOST = 4.0, HEAVE_CURVE = 0.6, HEAVE_BRAWN = 0.1, HEAVE_BRAWN_MOST = 0.5,
		HEAVE_WATER = 0.5, HEAVE_WINDED = 0.5, HEAVE_LOOK_LIFT = 0.25;
	/** Wind a heave of a person costs (a sprint spends 1 a second), the least and the most any heave does. */
	static final float HEAVE_COST = 2.0F, HEAVE_COST_LEAST = 0.5F, HEAVE_COST_MOST = 4.0F;

	/** How light a body of this standing size is against a person, for a heave: about 4 times for a chicken, 0.4 for a bear. */
	static double heaveShare(double width, double height) {
		double bulk = Math.max(1.0E-3, width * width * height);
		return Math.pow(PERSON_BULK / bulk, HEAVE_CURVE);
	}

	/** How far ahead a body {@code share} as light as a person lands, heaved by someone of {@code brawn}. */
	static double heaveReach(double share, int brawn) {
		double reach = Math.clamp(HEAVE_REACH * share, HEAVE_LEAST, HEAVE_MOST);
		return reach * (1.0 + Math.min(HEAVE_BRAWN_MOST, HEAVE_BRAWN * Math.max(0, brawn)));
	}

	/**
	 * Andy (2026-12-04 picks: "Held, it charges: the longer you hold, the further they go, up to their weight's reach").
	 * Dragging this, right-click held ({@code down}, and each repeat) charges a heave, the bar full at
	 * {@link #HEAVE_CHARGE_TICKS}; let go, it goes, {@link #HEAVE_TAP_SHARE} of the way for a tap ({@link #heaveAhead}).
	 */
	public void heaveHold(Player player, boolean down) {
		long now = player.level().getGameTime();
		long[] hold = HEAVE_HOLDS.get(player.getUUID());
		if (down) {
			if (hold == null || now - hold[1] > TOSS_GRACE) {
				hold = new long[] {now, now};
				HEAVE_HOLDS.put(player.getUUID(), hold);
			}
			hold[1] = now;
			if (player instanceof net.minecraft.server.level.ServerPlayer server && (!menuPresent || now - hold[0] >= TOSS_MIN_TICKS)) {
				HudBars.hold(server, "corpse_heave", (float) heaveCharge(now - hold[0]), HudBars.GREY,
					Component.translatable("bar.jaymoskitchen.corpse_heave"), true);
			}
			return;
		}
		HEAVE_HOLDS.remove(player.getUUID());
		if (hold != null && now - hold[1] <= TOSS_GRACE) {
			if (menuPresent && now - hold[0] < TOSS_MIN_TICKS) {
				// (Andy's picks, 2026-12-18: "tap lets go, hold heaves") with Jaymo's Powers a tap lets go of it where it lies
				stopDrag();
				return;
			}
			heaveAhead(player, heaveCharge(now - hold[0]));
		}
	}

	/** A heave's charge: full after this long held (ticks), and what a tap of it still does. */
	static final int HEAVE_CHARGE_TICKS = 16;
	static final double HEAVE_TAP_SHARE = 0.25;
	private static final java.util.Map<java.util.UUID, long[]> HEAVE_HOLDS = new java.util.HashMap<>();

	/** How much of its full reach a heave charged for {@code held} ticks goes. */
	static double heaveCharge(long held) {
		return Mth.clampedMap(held, 0.0, HEAVE_CHARGE_TICKS, HEAVE_TAP_SHARE, 1.0);
	}

	/** The wind a heave of a body {@code share} as light as a person costs. */
	static float heaveCost(double share) {
		return (float) Math.clamp(HEAVE_COST / share, HEAVE_COST_LEAST, HEAVE_COST_MOST);
	}

	/**
	 * Server: {@code player}, dragging this, swings it over to {@code at} (the block they're pointing at, within reach) and
	 * lets go, so it lands about there (Andy, 2026-12-01: "or at least dropping them where your cursor is").
	 */
	public void swingTo(Player player, Vec3 at) {
		if (this.entityData.get(DRAGGER) != player.getId()) {
			return;
		}
		flingFromDrag(setDownSpeed(at));
		if (level() instanceof ServerLevel level) {
			play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6F);
		}
	}

	/**
	 * Server: {@code player}, carrying this, sets it down at {@code at} (the block they're pointing at, within reach): a short
	 * lob from the arms that comes down about there, not dropped at their feet.
	 */
	public void setDownAt(Player player, Vec3 at) {
		if (carrier() != player) {
			return;
		}
		boolean oneHand = oneHanded();
		letGo(player);
		Vec3 speed = setDownSpeed(at);
		setDeltaMovement(speed);
		fallFromHold(speed, oneHand);
	}

	/** A speed (blocks a tick) that lobs the body from where it is now to come down about at {@code at}. */
	private Vec3 setDownSpeed(Vec3 at) {
		Vec3 off = at.subtract(position()).multiply(1.0, 0.0, 1.0);
		// up at SET_DOWN_LIFT against gravity's 0.04 it's in the air ~10 ticks; with air drag that's about SET_DOWN_FLIGHT
		// ticks' worth of its starting speed across
		return new Vec3(off.x / SET_DOWN_FLIGHT, SET_DOWN_LIFT, off.z / SET_DOWN_FLIGHT);
	}

	/** Let go of from a drag with {@code speed}: its body flies on from the pose it was dragged in, tumbling. */
	private void flingFromDrag(Vec3 speed) {
		this.entityData.set(DRAGGER, -1);
		grabCooldown = GRAB_COOLDOWN;
		setOnGround(false);
		this.entityData.set(TUMBLING, true);
		setDeltaMovement(speed);
		if (ragdoll != null) {
			ragdoll.body.release();
			ragdoll.body.setSpeed(speed.x, speed.y, speed.z);
		} else {
			lieDown(speed, false);
		}
	}

	/** How far a body heaved from a drag goes against one thrown from the arms; the set-down lob's lift and its flight (ticks). */
	static final double HEAVE_FROM_DRAG = 0.8, SET_DOWN_LIFT = 0.2, SET_DOWN_FLIGHT = 7.0;

	/**
	 * (0.5.31) Server, each tick it's dragged. (0.5.39) Its legs are put in your hands and the body is stepped: the rest
	 * of it hangs from them and drags over the ground and whatever's in the way.
	 */
	private void tickDrag(ServerLevel level, Entity dragger) {
		if (!(dragger instanceof Player player) || !player.isAlive() || player.level() != level || player.isSpectator() || player.isPassenger()
			|| distanceToSqr(player) > DRAG_LEASH * DRAG_LEASH || carriedBy(player) != null) {
			stopDrag();
			return;
		}
		ensureRagdoll();
		RagdollBody body = ragdoll.body;
		int point = gripPoint(body.rig);
		Vec3 hand = holdHand(player, body, point);
		// (no faster than an arm swings it: RagdollBody#HAND_SPEED)
		body.swing(0, point, hand.x, hand.y, hand.z);
		ragdoll.tick(this, level);
		if (tickCount % 20 == 0) {
			// hauling slows you when the body is larger than you, eased by your brawn
			Hauling.encumberDrag(player, body.rig.width, body.rig.height);
		}
		double[] speed = ragdoll.body.speed();
		if (ragdoll.body.grounded() && speed[0] * speed[0] + speed[2] * speed[2] > DRAG_SCRAPE_SPEED * DRAG_SCRAPE_SPEED
			&& tickCount % DRAG_SCRAPE_EVERY == 0) {
			net.minecraft.world.level.block.state.BlockState ground = level.getBlockState(blockPosition().below());
			if (!ground.isAir()) {
				level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ground), getX(), getY() + 0.05, getZ(),
					4, getBbWidth() * 0.3, 0.02, getBbWidth() * 0.3, 0.05);
				level.playSound(null, getX(), getY(), getZ(), ground.getSoundType().getStepSound(), SoundSource.NEUTRAL, 0.4F, 0.6F);
			}
		}
	}

	/**
	 * Andy's pick from Ragdoll Deaths (2026-12-10): while dragging, the scroll wheel pushes the body out in front of you
	 * (from a block to your reach) and brings it back; scrolled all the way in, it trails at your side as ever. How far
	 * out it's held (blocks from the shoulder; 0: trailing). Not saved.
	 */
	/** Held out in front: the nearest and furthest (blocks from the shoulder), and each scroll step. */
	static final double HOLD_NEAREST = 1.0, HOLD_FURTHEST = 3.0, HOLD_STEP = 0.5;
	/** Held out in front, the hand is this far below the shoulder (blocks): a body held out, not lifted overhead. */
	static final double HOLD_DROP = 0.4;

	/** Server: the dragger scrolled {@code steps} further out (negative: nearer). */
	public void scrollHold(int steps) {
		if (steps == 0) {
			return;
		}
		double now = this.entityData.get(HOLD_OUT);
		double next = now <= 0.0 ? (steps > 0 ? HOLD_NEAREST + HOLD_STEP * (steps - 1) : 0.0) : now + HOLD_STEP * steps;
		this.entityData.set(HOLD_OUT, (float) (next < HOLD_NEAREST ? 0.0 : Math.min(HOLD_FURTHEST, next)));
	}

	/** Where {@code player}'s hand holds point {@code point} of the body while dragging it (either side). */
	public Vec3 holdHand(Player player, RagdollBody body, int point) {
		float out = this.entityData.get(HOLD_OUT);
		return out > 0.0F ? heldOut(player, out) : dragHand(player, dragHands(), new Vec3(body.x[point], body.y[point], body.z[point]));
	}

	/** Where the hand holds the body out in front: along the flat look, short of any block in the way. */
	private Vec3 heldOut(Player player, double out) {
		Vec3 shoulder = dragShoulder(player, 0);
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		Vec3 want = shoulder.add(ahead.scale(out * player.getScale())).add(0.0, -HOLD_DROP * player.getScale(), 0.0);
		net.minecraft.world.phys.HitResult wall = level().clip(new net.minecraft.world.level.ClipContext(shoulder, want,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (wall.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			Vec3 hit = wall.getLocation();
			want = hit.subtract(ahead.scale(0.3));
		}
		return want;
	}

	/** (0.5.39) How many hands it's dragged by: both for a big animal (a cow, a bear, a horse, a llama), else one. */
	public int dragHands() {
		if (isBigCarcass()) {
			return 2;
		}
		EntityType<?> type = isPlayerCorpse() ? EntityTypes.PLAYER : sourceType();
		if (type == null) {
			return 1;
		}
		EntityDimensions size = type.getDimensions();
		return size.width() > TWO_HANDED_WIDTH || kind == CorpseKind.ANIMAL && size.height() > TWO_HANDED_HEIGHT ? 2 : 1;
	}

	/**
	 * (0.5.39) The point of {@code rig} it's held by when no other was chosen, (0.5.45) whatever the hands: a hind leg, an
	 * ankle, a corner.
	 */
	public static int defaultGrip(RagdollRig rig) {
		return switch (rig.shape) {
			case QUADRUPED -> RagdollRig.BR_FOOT;
			case HUMANOID -> RagdollRig.R_FOOT;
			case BOX -> RagdollRig.BOTTOM_RIGHT;
			// (0.5.47) a snake by the tip of its tail, hanging
			case CHAIN -> rig.tailTip();
		};
	}

	/** The one point of {@code rig} this body is held by while it's dragged (either side): the one taken hold of. */
	public int gripPoint(RagdollRig rig) {
		int grip = this.entityData.get(GRIP);
		return grip >= 0 && grip < rig.count ? grip : defaultGrip(rig);
	}

	/**
	 * The points of {@code rig} a body can be taken hold of by to drag, the parts it still has ({@code missing} bits): a
	 * person by an ankle, a wrist, a shoulder or the head (the hair); an animal by a leg or the scruff; a snake by the tail
	 * or the head; anything else by a corner.
	 */
	static int[] gripPoints(RagdollRig rig, int missing) {
		it.unimi.dsi.fastutil.ints.IntArrayList points = new it.unimi.dsi.fastutil.ints.IntArrayList();
		switch (rig.shape) {
			case HUMANOID -> {
				if ((missing & PART_RIGHT_LEG) == 0) {
					points.add(RagdollRig.R_FOOT);
				}
				if ((missing & PART_LEFT_LEG) == 0) {
					points.add(RagdollRig.L_FOOT);
				}
				if ((missing & PART_RIGHT_ARM) == 0) {
					points.add(RagdollRig.R_HAND);
				}
				if ((missing & PART_LEFT_ARM) == 0) {
					points.add(RagdollRig.L_HAND);
				}
				if ((missing & (PART_RIGHT_SIDE | PART_RIGHT_DIAGONAL)) == 0) {
					points.add(RagdollRig.R_SHOULDER);
				}
				if ((missing & (PART_LEFT_SIDE | PART_LEFT_DIAGONAL)) == 0) {
					points.add(RagdollRig.L_SHOULDER);
				}
				if ((missing & PART_HEAD) == 0) {
					points.add(RagdollRig.HEAD);
				}
			}
			case QUADRUPED -> {
				points.add(RagdollRig.BR_FOOT);
				points.add(RagdollRig.BL_FOOT);
				points.add(RagdollRig.FR_FOOT);
				points.add(RagdollRig.FL_FOOT);
				if ((missing & PART_HEAD) == 0) {
					points.add(RagdollRig.SNOUT);
				}
			}
			case BOX -> {
				for (int corner = 0; corner < RagdollRig.BOX_MIDDLE; corner++) {
					points.add(corner);
				}
			}
			case CHAIN -> {
				points.add(rig.tailTip());
				if ((missing & PART_HEAD) == 0) {
					points.add(RagdollRig.TOP_RIGHT);
				}
			}
		}
		if (points.isEmpty()) {
			// (nothing left to hold but the trunk)
			points.add(RagdollRig.TOP_RIGHT);
		}
		return points.toIntArray();
	}

	/**
	 * Andy (2026-12-01): "I'd also like a drag that attaches from wherever is closest? not just the legs, especially if it
	 * would be harder to reach the legs than say the shoulders, or the top of the head (hair)". Server: the part of this
	 * body ({@link #gripPoints}) nearest the hand {@code player} drags with, one they can't reach clearly past a block
	 * counting {@link #GRIP_BLOCKED} further off. Needs the ragdoll ({@link #ensureRagdoll}).
	 */
	int nearestGrip(Player player) {
		RagdollBody body = ragdoll.body;
		RagdollRig rig = body.rig;
		Vec3 shoulder = dragShoulder(player, dragHands() > 1 ? 0 : 1);
		Vec3 eye = player.getEyePosition();
		int best = -1;
		double bestAt = Double.MAX_VALUE;
		for (int point : gripPoints(rig, missing())) {
			Vec3 at = new Vec3(body.x[point], body.y[point], body.z[point]);
			double score = at.distanceTo(shoulder);
			net.minecraft.world.phys.BlockHitResult hit = level().clip(new net.minecraft.world.level.ClipContext(eye, at,
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
			if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getLocation().distanceTo(at) > rig.radius[point] + 0.05) {
				// something in the way of the reach
				score += GRIP_BLOCKED;
			}
			if (score < bestAt) {
				best = point;
				bestAt = score;
			}
		}
		return best;
	}

	/** The lang key naming the part {@code point} of {@code rig} is ("Taking hold of the head"). */
	static String gripName(RagdollRig rig, int point) {
		String part = switch (rig.shape) {
			case HUMANOID -> switch (point) {
				case RagdollRig.HEAD -> "head";
				case RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER -> "shoulder";
				case RagdollRig.R_HAND, RagdollRig.L_HAND -> "arm";
				case RagdollRig.R_FOOT, RagdollRig.L_FOOT -> "leg";
				default -> "body";
			};
			case QUADRUPED -> point == RagdollRig.SNOUT ? "scruff" : "leg";
			case CHAIN -> point == rig.tailTip() ? "tail" : "head";
			case BOX -> "body";
		};
		return "grip.jaymoskitchen." + part;
	}

	/**
	 * (0.5.39) Where {@code player}'s hand is, holding what's now at {@code at}: reaching toward it from the right shoulder
	 * ({@code hands} 1), or (0.5.45) both hands together from the middle of the chest, an arm's length at most (nearer, the
	 * hand stays where the leg is).
	 */
	public static Vec3 dragHand(Player player, int hands, Vec3 at) {
		Vec3 shoulder = dragShoulder(player, hands > 1 ? 0 : 1);
		Vec3 reach = at.subtract(shoulder);
		double len = reach.length();
		// both hands meet in front of the chest: an arm from either shoulder reaches that far from the middle
		double arm = (hands > 1 ? Math.sqrt(DRAG_ARM * DRAG_ARM - DRAG_SHOULDER_SPREAD * DRAG_SHOULDER_SPREAD) : DRAG_ARM) * player.getScale();
		if (len < 1.0E-4) {
			// (right on the shoulder) down and behind
			float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
			return shoulder.add(new Vec3(Mth.sin(yaw), -1.0, -Mth.cos(yaw)).normalize().scale(arm));
		}
		return len <= arm ? at : shoulder.add(reach.scale(arm / len));
	}

	/** (0.5.39) {@code player}'s shoulder on {@code side} (1 right, -1 left, 0 between them), turned with their body. */
	public static Vec3 dragShoulder(Player player, int side) {
		float scale = player.getScale();
		float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
		double out = side * DRAG_SHOULDER_SPREAD * scale;
		return new Vec3(player.getX() - Mth.cos(yaw) * out, player.getY() + DRAG_SHOULDER * scale, player.getZ() - Mth.sin(yaw) * out);
	}

	/**
	 * (0.5.31) Server: {@code player}, dragging this, right-clicked a block: onto a butcher table near enough (a big carcass
	 * needs a 2x2), else it's let go.
	 */
	public void dragOnto(Player player, BlockPos clicked, Vec3 hit) {
		// heaved up onto a meat hook you're standing near. A click on or right by a hook never lets go: it
		// hangs, or says why it won't
		BlockPos hook = Hanging.hookAt(level(), clicked, hit);
		if (hook != null) {
			if (player.position().distanceTo(Vec3.atCenterOf(hook)) > Hanging.DRAG_TO_HOOK + player.getBbHeight()) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.closer"));
			} else {
				Hanging.hang(this, player, hook);
			}
			return;
		}
		// a dressed carcass dragged up onto the great spit near enough
		if (com.jaymoskitchen.cooking.spit.GreatSpitBlock.is(level().getBlockState(clicked))
			&& position().distanceTo(Vec3.atCenterOf(clicked)) <= com.jaymoskitchen.cooking.spit.GreatSpitBlock.DRAG_ONTO + getBbHeight()) {
			if (com.jaymoskitchen.cooking.spit.GreatSpitBlock.skewer(this, player, clicked)) {
				return;
			}
		}
		if (Corpses.isButcherBlock(level().getBlockState(clicked)) && position().distanceTo(Vec3.atCenterOf(clicked)) <= DRAG_TO_TABLE) {
			Vec3 at = tableSpot(level(), clicked, hit, isBigCarcass());
			if (at == null) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.big_table"));
				return;
			}
			this.entityData.set(DRAGGER, -1);
			grabCooldown = GRAB_COOLDOWN;
			putDown(at, player.getYRot() + 90.0F);
			return;
		}
		stopDrag();
	}

	/**
	 * (0.5.31) A big carcass cut up where it lies ({@link #CUT_TICKS}): every use while it's held adds the time since the
	 * last (a click adds one repeat's worth), and each full piece of work takes one piece off it.
	 */
	private InteractionResult cutUp(ServerLevel level, Player player, ItemStack tool) {
		settleYield();
		long now = level.getGameTime();
		boolean same = player.getUUID().equals(cutBy) && now - cutLast <= HOLD_GRACE;
		cutWork += same ? (int) Math.min(now - cutLast, USE_REPEAT) : USE_REPEAT;
		cutBy = player.getUUID();
		cutLast = now;
		// the blade at work: a soft saw now and then
		if (cutWork % (USE_REPEAT * 2) == 0) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.AXE_STRIP.value(), SoundSource.NEUTRAL, 0.35F, 1.3F + random.nextFloat() * 0.3F);
		}
		if (cutWork < CUT_TICKS) {
			butchering(player, cutWork);
			return InteractionResult.SUCCESS_SERVER;
		}
		cutWork = 0;
		tool.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		jolt(true);
		play(level, SoundEvents.AXE_STRIP.value(), 0.7F + random.nextFloat() * 0.2F);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.NEUTRAL, 0.6F, 0.7F);
		com.jaymoskitchen.KitchenBlood.send(level, this, getX(), getY() + 0.3, getZ(), 10, 0.3, 0.1, 0.3, 0.1);
		ItemStack piece = nextPiece();
		if (!piece.isEmpty()) {
			if (butcherStage < Hanging.DRAINED || entityTags().contains(com.jaymoskitchen.rats.Rats.GNAWED_TAG)) {
				// (0.5.51) cut up unbled (or rats got at it): spoils in a few days
				com.jaymoskitchen.butchery.Spoilage.mark(piece);
			}
			spawnAtLocation(level, piece, 0.4F);
		}
		if (piecesLeft() > 0) {
			butchering(player, 0);
			return InteractionResult.SUCCESS_SERVER;
		}
		// bare: a few bones, and the frame is left lying (CharredBones#butchered)
		spawnAtLocation(level, new ItemStack(Items.BONE, 1 + random.nextInt(CARCASS_BONES)), 0.3F);
		EntityType<?> source = sourceType();
		if (source != null && source.builtInRegistryHolder().is(Corpses.GIANT_CARCASSES)) {
			spawnAtLocation(level, new ItemStack(Items.BONE, 2 + random.nextInt(GIANT_BONES)), 0.3F);
		}
		level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 0.3, getZ(), 20, 0.4, 0.2, 0.4, 0.2);
		play(level, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.cut_up"));
		CharredBones.butchered(level, this);
		return InteractionResult.SUCCESS_SERVER;
	}

	/** (0.5.31) One piece off the loot: meat first, then whatever else it has (hide, wool, feathers...). Empty when it's bare. */
	ItemStack nextPiece() {
		loot.removeIf(ItemStack::isEmpty);
		if (loot.isEmpty()) {
			return ItemStack.EMPTY;
		}
		ItemStack from = loot.get(0);
		for (ItemStack stack : loot) {
			if (stack.has(DataComponents.FOOD)) {
				from = stack;
				break;
			}
		}
		ItemStack piece = from.split(1);
		loot.removeIf(ItemStack::isEmpty);
		return piece;
	}

	/** (0.5.31) How many pieces are still on it. */
	int piecesLeft() {
		int left = 0;
		for (ItemStack stack : loot) {
			left += stack.getCount();
		}
		return left;
	}

	/** The butchering bar, and how many pieces are left. */
	private void butchering(Player player, long work) {
		if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
			HudBars.hold(sp, "butcher", work / (float) CUT_TICKS, HudBars.RED, Component.translatable("bar.jaymoskitchen.butchering", piecesLeft()), true);
		}
	}

	/**
	 * (0.5.31) Too big for anyone's arms: a cow-sized carcass ({@link #isBigCarcass}), or any animal bigger than a sheep
	 * standing (a horse, a llama, a camel, a bear). Only a power lifts one ({@link #takeBy}); otherwise it's cut up where it lies.
	 */
	public boolean tooBigToLift() {
		if (isBigCarcass()) {
			return true;
		}
		EntityType<?> type = sourceType();
		if (type == null || kind == CorpseKind.PLAYER) {
			return false;
		}
		var size = type.getDimensions();
		if (kind != CorpseKind.ANIMAL) {
			// Andy: "i also should not be able to lift something that large": a monster's body past a big man's size
			return size.width() > BIG_WIDTH || size.height() > BIG_HEIGHT;
		}
		return size.width() > SLING_WIDTH || size.height() > SLING_HEIGHT;
	}

	/** (0.5.36) Something huge (a ghast): lies as big as it is, and no one's arms take it, however strong. */
	private boolean isHuge() {
		EntityType<?> type = sourceType();
		return type != null && (Math.min(type.getDimensions().width(), type.getDimensions().height()) >= HUGE
			|| Math.max(type.getDimensions().width(), type.getDimensions().height()) >= HUGE_LONG);
	}

	/**
	 * Taken by something other than a click (Jaymo's Powers: Gravity draws a corpse in to you): carried, (0.5.50) a
	 * small one in one hand.
	 */
	public void takeBy(Player player) {
		if (!(level() instanceof ServerLevel level) || isRemoved()) {
			return;
		}
		// (a power lifts anything, a big carcass too)
		carry(level, player);
	}

	/**
	 * (0.4.28) Taken up in the arms of something that isn't a player (Jaymo's Kingdoms: a guard carrying a monster's body
	 * to the fire). False if it's heavy (iron), already carried, in a cart, or just let go of.
	 */
	public boolean carryBy(Entity carrier) {
		if (!(level() instanceof ServerLevel level) || isRemoved() || isHeavy() || carrier() != null || isPassenger() || grabCooldown > 0) {
			return false;
		}
		setCarrier(carrier);
		this.entityData.set(TUMBLING, false);
		play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8F);
		return true;
	}

	/**
	 * (0.4.28) Server: whoever carries it throws it at {@code target} (a fire or a lava pool a few blocks off), tumbling.
	 * Nothing happens if it isn't being carried.
	 */
	public void throwAt(Vec3 target) {
		Entity carrier = carrier();
		if (carrier == null) {
			return;
		}
		boolean oneHand = oneHanded();
		setCarrier(null);
		grabCooldown = GRAB_COOLDOWN;
		setOnGround(false);
		this.entityData.set(POSE, random.nextInt());
		this.entityData.set(TUMBLING, true);
		Vec3 off = target.subtract(position()).multiply(1.0, 0.0, 1.0);
		// a lob that comes down about where it was aimed: up at 0.3 against gravity's 0.04 it's in the air ~16 ticks, and
		// air drag (0.91 a tick) leaves about 9 ticks' worth of its starting speed
		double flight = 9.0;
		setDeltaMovement(off.x / flight, 0.3, off.z / flight);
		fallFromHold(getDeltaMovement(), oneHand);
		if (level() instanceof ServerLevel level) {
			play(level, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F);
		}
	}

	/**
	 * Let fall from whatever held it up off the ground (Kingdoms' Unburied coming apart at daybreak, the dead it was made
	 * of dropping out of it): it turns over as it falls, as a body let go of from someone's arms does, and lands as one.
	 */
	public void spill(Vec3 velocity) {
		setOnGround(false);
		this.entityData.set(POSE, random.nextInt());
		this.entityData.set(TUMBLING, true);
		setDeltaMovement(velocity);
		fallFromHold(velocity, false);
	}

	/** Carried in your arms, in front of you (one at a time). */
	private InteractionResult carry(ServerLevel level, Player player) {
		if (carriedBy(player) != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.one_at_a_time"));
			return InteractionResult.SUCCESS_SERVER;
		}
		setCarrier(player);
		this.entityData.set(TUMBLING, false);
		if (bareRibcage()) {
			// (Andy's picks, 2026-12-18) up by the spine in one hand, held like a head or a limb
			play(level, SoundEvents.SKELETON_STEP, 0.8F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.ribcage"));
			return InteractionResult.SUCCESS_SERVER;
		}
		play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8F);
		if (menuPresent) {
			// (Andy's picks, 2026-12-18) the controls, once (Vanilla+ has its CarryCard)
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.carrying_controls"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	/** Chopped up on the butcher block: out comes the loot, plus a bit extra for doing it properly. */
	/**
	 * Chopped up. On a butcher block: everything it would have dropped. On the ground: a rough job, about half the usual, but
	 * always at least one of its food drops.
	 * The extras (more meat, {@link ButcheringBonus}) come only off a meat hook ({@link Hanging}) or from a village butcher;
	 * a block gets only their hides, at half the chance ({@link ButcheringBonus#tableHides}).
	 */
	private void butcher(ServerLevel level, boolean onBlock) {
		if (isMachine()) {
			return;
		}
		settleYield();
		// (0.5.51) never bled: its raw meat spoils in a few days (Spoilage)
		boolean unbled = butcherStage < Hanging.DRAINED || entityTags().contains(com.jaymoskitchen.rats.Rats.GNAWED_TAG);
		// on a block it's all there, and no more: the extras ({@link #blockExtras}) are the hook's now (Hanging), and a village butcher's
		if (!onBlock) {
			List<ItemStack> rough = new ArrayList<>();
			for (ItemStack stack : loot) {
				int count = stack.getCount() / 2;
				if (count == 0 && random.nextBoolean()) {
					count = 1;
				}
				if (count > 0) {
					rough.add(stack.copyWithCount(count));
				}
			}
			if (rough.stream().noneMatch(stack -> stack.has(DataComponents.FOOD))) {
				// Andy (2026-12-11): "a ground butcher should always give at least one of the animal's food drops. the other
				// methods still give more". A rough job never comes away without its meal: one of the first food it drops
				loot.stream().filter(stack -> stack.has(DataComponents.FOOD)).findFirst()
					.ifPresent(food -> rough.add(food.copyWithCount(1)));
			}
			loot = rough;
		}
		if (onBlock && butcherStage <= Hanging.SKINNED) {
			// (leather picks) the table's half-chance share of the hook's hides, unless a cut on the hook gave them already
			loot = new ArrayList<>(loot);
			loot.addAll(ButcheringBonus.tableHides(sourceType(), random));
		}
		if (unbled) {
			com.jaymoskitchen.butchery.Spoilage.mark(loot);
		}
		dropLoot(level);
		level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 0.3, getZ(), 20, 0.4, 0.2, 0.4, 0.2);
		play(level, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F);
		CharredBones.butchered(level, this);
	}

	/** What butchering on a block adds to the loot: a little extra meat, and the block-only extras ({@link ButcheringBonus}). */
	List<ItemStack> blockExtras() {
		List<ItemStack> extras = new ArrayList<>();
		for (ItemStack stack : loot) {
			if (stack.has(DataComponents.FOOD)) {
				extras.add(stack.copyWithCount(1 + random.nextInt(2)));
				break;
			}
		}
		extras.addAll(ButcheringBonus.roll(sourceType(), random));
		return extras;
	}

	/** (0.4.32) Everything a proper job on a butcher block gets out of it (its loot and the extras), without dropping any of it. */
	public List<ItemStack> butcheredDrops() {
		settleYield();
		List<ItemStack> drops = new ArrayList<>();
		for (ItemStack stack : loot) {
			drops.add(stack.copy());
		}
		drops.addAll(blockExtras());
		return drops;
	}

	/** (0.4.32) A passive animal's body, the only kind a butcher villager will take: no monsters, nothing heavy. */
	public boolean isButcherable() {
		return kind == CorpseKind.ANIMAL && !isHostile() && !isMachine();
	}

	/** Whether a player made this kill (a villager butcher leaves a player's kill for them). */
	public boolean killedByPlayer() {
		return killedByPlayer;
	}

	/** (0.4.35) Records who killed it, for {@link Scavengers}. */
	void setKiller(@Nullable Entity killer, boolean byPlayer) {
		this.killer = killer == null ? "" : killer.getStringUUID();
		this.killedByPlayer = byPlayer;
	}

	/** (0.4.35) Whether {@code mob} made this kill itself. */
	public boolean killedBy(Entity mob) {
		return !killer.isEmpty() && killer.equals(mob.getStringUUID());
	}

	/**
	 * (0.4.35) Whether a scavenger may eat this body, lying still on the ground. Andy: "everything should be able to be
	 * eaten": anyone's body (a player's too), monsters', the rotten risen dead's (not to a zombie), whoever killed it. Only
	 * what has no flesh is left (bones, iron), and anything burning, carried or carted.
	 */
	public boolean isCarrionFor(Entity mob) {
		if (!isFleshForDevourer()) {
			return false;
		}
		return !(kind == CorpseKind.ZOMBIE && mob instanceof net.minecraft.world.entity.monster.zombie.Zombie);
	}

	/**
	 * Whether a werewolf (or any scavenger) may eat this body (Andy: "werewolves can also eat the corpses and parts",
	 * then "everything should be able to be eaten"): any body with flesh on it, lying still on the ground, whoever it
	 * was and whoever killed it. Not a skeleton's bones, not iron, and nothing burning, carried or carted.
	 */
	public boolean isFleshForDevourer() {
		return !(isRemoved() || kind == CorpseKind.SKELETON || isMachine() || isOnFire() || carrier() != null || isPassenger()
			|| isTumbling() || isNoGravity() || this.entityData.get(CRUMBLING));
	}

	/** A scavenger's bite: the body jerks hard, torn at ({@code jerks}: not by something tiny). Returns the bites taken so far. */
	int bite(boolean jerks) {
		if (jerks) {
			jolt(true);
		}
		return ++bites;
	}

	/**
	 * Andy (2026-11-23): "all scavengers and body eaters should go limb at a time, giving players more time to recover
	 * their party members", and (2026-11-25) zombies "should also prioritize brains, then guts/entrails", they "focus on
	 * the head and body, then move on", while deer and the other scavengers "will moreso go for limbs and then body and
	 * move, most leaving the head alone". The part {@code eater} tears off next, as a {@code PART_} bit: for a monster
	 * ({@link #brainsFirst}) the head, then the belly ({@link #GUTS}, if it isn't gutted yet), then the limbs; for anyone
	 * else an arm or a leg (any), then the belly, then the head. Past the belly only a horde or a blood moon goes on
	 * ({@link #pickedOver}). 0 once only the trunk is left, or for a body not built with limbs (a fish, a critter, a slime,
	 * a snake), which is torn open whole. A body that's {@link #gutsFirst} loses its guts before anything else.
	 */
	int nextPart(net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity eater) {
		RagdollRig.Shape shape = rig().shape;
		if (gutsFirst() && !gutted) {
			return GUTS;
		}
		if (isFish() || shape != RagdollRig.Shape.HUMANOID && shape != RagdollRig.Shape.QUADRUPED) {
			return 0;
		}
		int first = brainsFirst(eater) ? PART_HEAD : LIMBS, then = brainsFirst(eater) ? LIMBS : PART_HEAD;
		int left = first & ~missing();
		if (left == 0) {
			if (!gutted) {
				return GUTS;
			}
			left = then & ~missing();
		}
		if (left == 0) {
			return 0;
		}
		int part = Integer.lowestOneBit(left);
		for (int skip = random.nextInt(Integer.bitCount(left)); skip > 0; skip--) {
			left &= ~part;
			part = Integer.lowestOneBit(left);
		}
		return part;
	}

	/**
	 * Andy (2026-12-01): "the larger dinos should get their insides eaten instead of the limbs, as they are much smaller
	 * and less of a target for the hungry". A body of a kind in {@link Corpses#GUTS_FIRST} is torn open at the belly
	 * first by every eater, and once gutted it's picked over ({@link #pickedOver}); only a horde or a blood moon goes on
	 * to the rest.
	 */
	boolean gutsFirst() {
		EntityType<?> type = sourceType();
		return type != null && type.builtInRegistryHolder().is(Corpses.GUTS_FIRST);
	}

	/** Whether {@code eater} goes for the head first: a monster (a zombie, an ogre), after the brains. */
	static boolean brainsFirst(net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity eater) {
		return eater instanceof net.minecraft.world.entity.monster.Enemy;
	}

	/**
	 * {@code part} torn off and eaten by a scavenger (no severed part is left lying: it's in the eater's mouth): no longer
	 * drawn on the body, an arm lets go of what it held, and the bites start over for the next part.
	 */
	/**
	 * Picked over, for {@code eater}: a body built with limbs whose first parts ({@link #nextPart}: the head for a monster,
	 * the limbs for anyone else) and guts are eaten. Most eaters leave it there; only a horde or a blood moon goes on to
	 * the rest and the trunk ({@link Scavengers}).
	 */
	boolean pickedOver(net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity eater) {
		if (gutsFirst()) {
			return !isFish() && gutted;
		}
		RagdollRig.Shape shape = rig().shape;
		int first = brainsFirst(eater) ? PART_HEAD : LIMBS;
		return !isFish() && (shape == RagdollRig.Shape.HUMANOID || shape == RagdollRig.Shape.QUADRUPED)
			&& (missing() & first) == first && gutted;
	}

	/** Bites taken toward the part being torn at now. */
	int biteCount() {
		return bites;
	}

	void eatPart(ServerLevel level, int part) {
		if (part == GUTS) {
			// (the guts it didn't finish fall out first, while there's anything soft left to throw)
			Gibs.gutsPulled(this, level);
			setGutted();
			bites = 0;
			return;
		}
		setMissing(missing() | part);
		dropHeld(level, part, partPosition(part));
		dropWorn(level, part, partPosition(part));
		bites = 0;
	}

	/**
	 * (0.4.35) Torn open at last: what it carried spills on the ground (the meat for the scavengers, leather and the
	 * like for whoever comes by), with the bones the eater left ({@link Gibs#bonesLeft}), what it wore and held, and the
	 * body is gone. Returns the dropped meat.
	 */
	List<net.minecraft.world.entity.item.ItemEntity> tearApart(ServerLevel level) {
		List<net.minecraft.world.entity.item.ItemEntity> meat = new ArrayList<>();
		List<ItemStack> spill = new ArrayList<>(loot);
		loot.clear();
		if (spill.stream().noneMatch(stack -> stack.has(DataComponents.FOOD))) {
			// nothing that was meat to a person: the flesh itself, then
			spill.add(new ItemStack(Items.ROTTEN_FLESH, 1 + random.nextInt(2)));
		}
		// Andy (2026-12-17, the Flesh and Bone video): picked to the bone, its skeleton stays where it was eaten, the bones in it
		boolean skeleton = CharredBones.eatenBare(level, this) != null;
		// (Andy: "that npc died and there was one intestine and no bones") the bones the eater couldn't crack, as many as a
		// body this size has to leave
		int boneCount = skeleton ? 0 : Gibs.bonesLeft(this, random);
		if (boneCount > 0) {
			spill.add(new ItemStack(Items.BONE, boneCount));
		}
		// what it wore and held, and a player's hotbar, are left lying where it was eaten (a player's for good, never
		// despawning, so nothing of theirs is lost to it)
		List<ItemStack> kept = new ArrayList<>();
		for (ItemStack piece = takeGearPiece(); !piece.isEmpty(); piece = takeGearPiece()) {
			kept.add(piece);
		}
		boolean player = isPlayerCorpse() || kind == CorpseKind.PLAYER;
		if (player) {
			kept.addAll(takeHotbar());
		}
		for (ItemStack stack : spill) {
			net.minecraft.world.entity.item.ItemEntity dropped = spawnAtLocation(level, stack.copy(), 0.3F);
			if (dropped != null && player) {
				dropped.setUnlimitedLifetime();
			}
			if (dropped != null && stack.has(DataComponents.FOOD)) {
				meat.add(dropped);
			}
		}
		for (ItemStack stack : kept) {
			net.minecraft.world.entity.item.ItemEntity dropped = spawnAtLocation(level, stack, 0.3F);
			if (dropped != null && player) {
				dropped.setUnlimitedLifetime();
			}
		}
		// what the eater leaves of it: bones (if no skeleton is left), a gut pile, the tatters of its clothes
		Gibs.eaten(this, level, skeleton);
		discard();
		return meat;
	}

	/** (0.4.32) Passed straight from whoever holds it into {@code carrier}'s arms (a butcher villager taking it from a player). */
	void handTo(Entity carrier) {
		setCarrier(carrier);
		this.entityData.set(TUMBLING, false);
		grabCooldown = 0;
	}

	/** Whether it lies on a butcher block (worked there a step at a time: {@link Hanging#use}). */
	boolean onTable() {
		return onButcherBlock();
	}

	private boolean onButcherBlock() {
		// (0.5.24) pinned to a table it's on one, even with its legs hanging over the edge
		if (ragdoll != null && ragdoll.body.pinned()) {
			return true;
		}
		BlockPos below = BlockPos.containing(getX(), getY() - 0.2, getZ());
		return Corpses.isButcherBlock(level().getBlockState(below));
	}

	private void pullBone(ServerLevel level, @Nullable Player player) {
		removeTag(CharredBones.WHOLE_TAG);
		if (bones > 0) {
			boneTugs++;
			jolt(false);
			if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
				com.jaymoskitchen.HudBars.marks(sp, "corpse_bone", Math.min(boneTugs, BONE_PULL_CLICKS), BONE_PULL_CLICKS,
					com.jaymoskitchen.HudBars.GREY, null);
			}
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
				net.minecraft.world.level.block.Blocks.BONE_BLOCK.defaultBlockState()), getX(), getY() + 0.2, getZ(), 4, 0.2, 0.1, 0.2, 0.04);
			if (boneTugs < BONE_PULL_CLICKS) {
				play(level, SoundEvents.SKELETON_STEP, 0.85F + 0.15F * boneTugs);
				return;
			}
			boneTugs = 0;
			bones--;
			spawnAtLocation(level, new ItemStack(Items.BONE), 0.3F);
			play(level, SoundEvents.SKELETON_HURT, 1.2F);
		}
		if (bones <= 0) {
			// nothing left holding it together
			dropLoot(level);
			level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.2, getZ(), 10, 0.3, 0.1, 0.3, 0.02);
			play(level, SoundEvents.SKELETON_DEATH, 0.9F);
			discard();
		}
	}

	private InteractionResult search(ServerLevel level, Player player) {
		if (isMachine()) {
			// stripped of what's worth taking, the iron (or copper, or plating) gives way: it falls apart, then it's gone
			dropLoot(level);
			searched = true;
			play(level, SoundEvents.BUNDLE_DROP_CONTENTS, 1.0F);
			startCrumbling(level);
			return InteractionResult.SUCCESS_SERVER;
		}
		if (searched || loot.isEmpty()) {
			searched = true;
			// searched: what it's wearing and holding comes off next, a piece at a time
			if (takeGear(level, player)) {
				return InteractionResult.SUCCESS_SERVER;
			}
			player.sendOverlayMessage(Component.translatable(kind == CorpseKind.ZOMBIE || kind == CorpseKind.SKELETON ? "message.jaymoskitchen.corpse.burn_zombie"
				: isHostile() ? "message.jaymoskitchen.corpse.burn_hostile" : "message.jaymoskitchen.corpse.searched"));
			return InteractionResult.SUCCESS_SERVER;
		}
		dropLoot(level);
		searched = true;
		rummaged();
		play(level, SoundEvents.BUNDLE_DROP_CONTENTS, 1.0F);
		robbed(player);
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * Andy (2026-11-27): a {@link #handSized} body taken up in an empty hand, into the pack like any other item (dropped at
	 * your feet if there's no room). Arrows still in it come out first, one a click, as from any body. A fish or a critter
	 * with something in it gives that (a cod gives its raw cod); an animal's carcass, or anything with nothing in it, goes in
	 * whole as its corpse item ({@link CorpseItem}: "Fly Corpse"), to be put down again, cracked open, roasted or butchered.
	 */
	private InteractionResult pickUp(ServerLevel level, Player player) {
		if (com.jaymoskitchen.archery.StuckArrows.total(arrows()) > 0) {
			return pullArrow(level, player);
		}
		List<ItemStack> taken = new ArrayList<>();
		if (kind != CorpseKind.ANIMAL && !loot.isEmpty()) {
			for (ItemStack stack : loot) {
				if (!stack.isEmpty()) {
					taken.add(stack.copy());
				}
			}
			loot.clear();
		} else {
			taken.add(CorpseItem.of(this));
		}
		for (ItemStack stack : taken) {
			player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F,
			(random.nextFloat() - random.nextFloat()) * 1.4F + 2.0F);
		discard();
		return InteractionResult.SUCCESS_SERVER;
	}

	/** (0.4.29) A fish corpse: its loot drops and it's gone, in one click. */
	private InteractionResult lootFish(ServerLevel level) {
		dropLoot(level);
		EntityType<?> type = sourceType();
		if (type != null && !type.builtInRegistryHolder().is(Corpses.FISH_CORPSES) && Corpses.isSmallCritter(type)
			&& !isInWater()) {
			// (0.5.66) a critter on dry land: a little puff, not a splash
			level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.15, getZ(), 4, 0.1, 0.05, 0.1, 0.01);
		} else {
			level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.2, getZ(), 12, 0.25, 0.1, 0.25, 0.05);
		}
		play(level, SoundEvents.BUNDLE_DROP_CONTENTS, 1.0F);
		discard();
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * A fish or a small critter (see {@link CorpseKind#FISH}). Fish corpses left from before 0.4.29 were saved as
	 * {@link CorpseKind#OTHER}, so those count by their type too.
	 */
	public boolean isFish() {
		if (kind == CorpseKind.FISH) {
			return true;
		}
		// (0.5.66) and small critters left from before as an animal's or a thing's body
		EntityType<?> type = kind == CorpseKind.OTHER || kind == CorpseKind.ANIMAL ? sourceType() : null;
		return type != null && (type.builtInRegistryHolder().is(Corpses.FISH_CORPSES) || Corpses.isSmallCritter(type));
	}

	/** Whether it died poisoned and no scalpel has taken its part yet ({@link PoisonedParts}). */
	boolean poisonedBody() {
		return look().contains(PoisonedParts.POISONED_KEY);
	}

	/** A scalpel has taken its part: it is no longer a poisoned body. */
	void partTaken() {
		CompoundTag tag = parse(look());
		if (tag != null) {
			tag.remove(PoisonedParts.POISONED_KEY);
			this.entityData.set(LOOK, tag.toString());
		}
	}

	/** Whether the mob was full grown (not a baby); true if it can't be told. A young monster has no organ worth carving. */
	boolean grown() {
		return !(rebuild() instanceof LivingEntity mob) || !mob.isBaby();
	}

	/** (0.5.20) How big the mob was against its kind (a scaled one's scale), 1 if it can't be told. */
	float bodyScale() {
		return rebuild() instanceof LivingEntity mob ? mob.getScale() : 1.0F;
	}

	/**
	 * It has rotted away: the meat and fish in its loot (its own, as a duck's raw duck, or carried) are rotten flesh now.
	 * Andy (2026-12-17): "rotted to bone corpses should have rotted meat on their corpses. not the fresh duck i found on a
	 * skeleton". The rest (feathers, hides, bones, gear) keeps.
	 */
	void rotFlesh() {
		for (int i = 0; i < loot.size(); i++) {
			ItemStack stack = loot.get(i);
			if (!stack.isEmpty() && !stack.is(Items.ROTTEN_FLESH) && com.jaymoskitchen.fresh.Freshness.flesh(stack)) {
				loot.set(i, new ItemStack(Items.ROTTEN_FLESH, stack.getCount()));
			}
		}
	}

	/** (0.5.20) Its loot, taken out of it (for a body that's gone some other way: see SpiderCrush#crushCorpse). */
	List<ItemStack> takeLoot() {
		List<ItemStack> taken = new ArrayList<>(loot);
		loot.clear();
		// a player's body blown apart: everything they carried goes with the rest
		taken.addAll(takeHotbar());
		return taken;
	}

	/** A player's body: what it carries, slot for slot as their inventory had it (the loot screen reads and takes from this list itself). */
	List<ItemStack> inventory() {
		return hotbar;
	}

	/** A player's body: the hotbar slot they had picked when they died. */
	int selectedSlot() {
		return selected;
	}

	private void dropLoot(ServerLevel level) {
		for (ItemStack stack : loot) {
			spawnAtLocation(level, stack.copy(), 0.3F);
		}
		loot.clear();
	}

	private void play(ServerLevel level, SoundEvent sound, float pitch) {
		level.playSound(null, getX(), getY(), getZ(), sound, SoundSource.NEUTRAL, 1.0F, pitch);
	}

	/** What the carried-corpse item needs to put this corpse back down later. */
	CorpseData toData() {
		List<ItemStackTemplate> templates = new ArrayList<>();
		for (ItemStack stack : loot) {
			if (!stack.isEmpty()) {
				templates.add(ItemStackTemplate.fromNonEmptyStack(stack));
			}
		}
		return new CorpseData(look(), templates);
	}

	/** Fully burned, but still here: an ashen body rather than a live corpse that can rot, rise or catch again. */
	public boolean ashen() {
		return kind.burns() && !isMachine() && burnTicks >= burnEnd();
	}

	/** Whether fire takes it: everything but a machine (an iron golem, a robot) or a body already burned out. */
	public boolean burns() {
		return kind.burns() && !isMachine() && !Wear.frozen(wear()) && !ashen() && !CharredBones.is(this);
	}

	/** Client: how far it has fallen apart, 0 (whole) to 1 (gone). */
	public float crumble(float partialTicks) {
		return this.entityData.get(CRUMBLING) ? Math.min(1.0F, (crumbleTicks + partialTicks) / CRUMBLE_TICKS) : 0.0F;
	}

	/** Starts a heavy corpse falling apart (once). */
	private void startCrumbling(ServerLevel level) {
		if (!this.entityData.get(CRUMBLING)) {
			this.entityData.set(CRUMBLING, true);
			crumbleTicks = 0;
			jolt(true);
			play(level, SoundEvents.IRON_GOLEM_DAMAGE, 0.7F);
		}
	}

	/** Falling apart: plates of iron crack off with a clank, and at the end the last of it collapses and is gone. */
	private void tickCrumbling() {
		crumbleTicks++;
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		net.minecraft.core.particles.BlockParticleOption iron = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
			debris());
		float w = getBbWidth() / 2.0F;
		if (crumbleTicks % 8 == 1) {
			jolt(crumbleTicks > CRUMBLE_TICKS / 2);
			level.sendParticles(iron, getX(), getY() + 0.3, getZ(), 10, w, 0.2, w, 0.15);
			level.playSound(null, getX(), getY(), getZ(), random.nextBoolean() ? SoundEvents.CHAIN_BREAK : SoundEvents.IRON_GOLEM_DAMAGE,
				SoundSource.NEUTRAL, 0.8F, 0.6F + random.nextFloat() * 0.3F);
		}
		if (crumbleTicks >= CRUMBLE_TICKS) {
			level.sendParticles(iron, getX(), getY() + 0.3, getZ(), 50, w, 0.3, w, 0.2);
			level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.2, getZ(), 12, w, 0.1, w, 0.02);
			play(level, SoundEvents.IRON_GOLEM_DEATH, 0.8F);
			play(level, SoundEvents.ANVIL_LAND, 0.5F);
			discard();
		}
	}

	/** Too heavy to lift by hand and can't be butchered (an iron golem): see {@link Corpses#HEAVY_CORPSES}. */
	public boolean isHeavy() {
		EntityType<?> type = sourceType();
		return type != null && type.builtInRegistryHolder().is(Corpses.HEAVY_CORPSES);
	}

	/**
	 * (0.5.42) Built, not born (an iron or copper golem, an android, a mech, a sentry): looted once it comes apart, and it
	 * never rots, burns, bleeds or gets butchered. See {@link Corpses#MACHINE_CORPSES}; every heavy corpse is one too.
	 */
	public boolean isMachine() {
		return Corpses.isMachine(sourceType());
	}

	/**
	 * (0.5.42) What a machine comes apart into, for the pieces flying off it: iron by default, copper for copper and
	 * clockwork builds, redstone, sculk, tuff or stone for the golems made of those. Picked by its id, so other mods'
	 * golems need no code here.
	 */
	private net.minecraft.world.level.block.state.BlockState debris() {
		return debris(sourceType());
	}

	static net.minecraft.world.level.block.state.BlockState debris(@Nullable EntityType<?> type) {
		String id = type == null ? "" : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
		net.minecraft.world.level.block.Block block = net.minecraft.world.level.block.Blocks.IRON_BLOCK;
		if (id.contains("copper") || id.contains("clockwork")) {
			block = net.minecraft.world.level.block.Blocks.RAW_COPPER_BLOCK;
		} else if (id.contains("redstone")) {
			block = net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK;
		} else if (id.contains("skulk") || id.contains("sculk")) {
			block = net.minecraft.world.level.block.Blocks.SCULK;
		} else if (id.contains("tuff")) {
			block = net.minecraft.world.level.block.Blocks.TUFF;
		} else if (id.contains("sentry") || id.equals("slider")) {
			block = net.minecraft.world.level.block.Blocks.STONE_BRICKS;
		}
		return block.defaultBlockState();
	}

	/** A cow-sized carcass: needs a 2x2 butcher table, and is slower to carry. */
	public boolean isBigCarcass() {
		EntityType<?> type = sourceType();
		return type != null && type.builtInRegistryHolder().is(Corpses.BIG_CARCASSES);
	}

	/**
	 * Where a corpse goes when set down on the butcher block at {@code clicked}: the middle of that block, or for a
	 * big carcass the middle of a 2x2 of butcher blocks including it (the one nearest {@code hit}), or null if
	 * there isn't one.
	 */
	public static @Nullable Vec3 tableSpot(Level level, BlockPos clicked, Vec3 hit, boolean big) {
		if (!big) {
			return new Vec3(clicked.getX() + 0.5, clicked.getY() + 1.0, clicked.getZ() + 0.5);
		}
		Vec3 best = null;
		for (int dx = -1; dx <= 0; dx++) {
			for (int dz = -1; dz <= 0; dz++) {
				BlockPos corner = clicked.offset(dx, 0, dz);
				if (Corpses.isButcherBlock(level.getBlockState(corner))
					&& Corpses.isButcherBlock(level.getBlockState(corner.east()))
					&& Corpses.isButcherBlock(level.getBlockState(corner.south()))
					&& Corpses.isButcherBlock(level.getBlockState(corner.east().south()))) {
					Vec3 spot = new Vec3(corner.getX() + 1.0, clicked.getY() + 1.0, corner.getZ() + 1.0);
					if (best == null || spot.distanceToSqr(hit) < best.distanceToSqr(hit)) {
						best = spot;
					}
				}
			}
		}
		return best;
	}

	/** How far below a body flung into a wall (blocks, from its underside) the floor may be for it to slide down and sit. */
	private static final double SLUMP_DROP = 3.0;

	/** A wall a body was flung into: its face (pointing out of it), where that face is along it, and the floor at its foot. */
	record SlumpWall(Direction face, double wall, double floorY) {
	}

	/**
	 * The wall {@code body} just struck, losing {@code (lx, lz)} of its speed against it, if it's one to slide down and
	 * sit against: a solid face where it struck that goes on down to a floor no more than {@link #SLUMP_DROP} below it.
	 */
	@Nullable SlumpWall slumpWall(RagdollBody body, double lx, double lz) {
		Direction toward = Math.abs(lx) >= Math.abs(lz) ? (lx > 0.0 ? Direction.EAST : Direction.WEST)
			: (lz > 0.0 ? Direction.SOUTH : Direction.NORTH);
		Direction face = toward.getOpposite();
		boolean alongX = toward.getAxis() == Direction.Axis.X;
		double[] box = body.bounds();
		double[] m = body.middle();
		double edge = switch (toward) {
			case EAST -> box[3];
			case WEST -> box[0];
			case SOUTH -> box[5];
			default -> box[2];
		};
		Level level = level();
		// the block it struck, just past its edge at its middle's height
		BlockPos struck = BlockPos.containing(alongX ? edge + toward.getStepX() * 0.1 : m[0], m[1],
			alongX ? m[2] : edge + toward.getStepZ() * 0.1);
		if (!level.getBlockState(struck).isFaceSturdy(level, struck, face)) {
			return null;
		}
		// the floor in front of the wall: the first block down from its middle
		double floorY = Double.NaN;
		int lowest = Mth.floor(box[1] - SLUMP_DROP);
		for (BlockPos.MutableBlockPos pos = struck.relative(face).mutable(); pos.getY() >= lowest; pos.move(Direction.DOWN)) {
			net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (!shape.isEmpty()) {
				floorY = pos.getY() + shape.max(Direction.Axis.Y);
				break;
			}
		}
		if (Double.isNaN(floorY) || floorY > m[1]) {
			return null;
		}
		// the wall goes down to it, behind where the body will sit
		BlockPos behind = new BlockPos(struck.getX(), Mth.floor(floorY + 0.5), struck.getZ());
		if (!level.getBlockState(behind).isFaceSturdy(level, behind, face)) {
			return null;
		}
		double coord = alongX ? struck.getX() : struck.getZ();
		double plane = toward.getAxisDirection() == Direction.AxisDirection.POSITIVE ? coord : coord + 1.0;
		// where the face is along its own way out (n . p for any point p on it)
		return new SlumpWall(face, plane * (face.getStepX() + face.getStepZ()), floorY);
	}

	/**
	 * Server: a body that died sat against the wall facing {@code face} (downed there: see {@link Corpses#PROPPED_TAG})
	 * starts sat against it, as one that slid down it ends up, if the wall's still there at its back. A body that isn't
	 * built like a person, or has no wall there, lies as it was made.
	 */
	void sitAgainst(Direction face) {
		if (ragdoll == null || !com.jaymoskitchen.ragdoll.WallSlump.fits(ragdoll.body.rig)) {
			return;
		}
		Direction toward = face.getOpposite();
		boolean alongX = toward.getAxis() == Direction.Axis.X;
		// the wall: the first block that way from its feet (a downed body lies within a block of it)
		BlockPos feet = BlockPos.containing(getX(), getY() + 0.3, getZ());
		Level level = level();
		for (int i = 1; i <= 2; i++) {
			BlockPos wall = feet.relative(toward, i);
			if (!level.getBlockState(wall).isFaceSturdy(level, wall, face)) {
				continue;
			}
			double coord = alongX ? wall.getX() : wall.getZ();
			double plane = toward.getAxisDirection() == Direction.AxisDirection.POSITIVE ? coord : coord + 1.0;
			com.jaymoskitchen.ragdoll.WallSlump slump = new com.jaymoskitchen.ragdoll.WallSlump(ragdoll.body, face.getStepX(),
				face.getStepZ(), plane * (face.getStepX() + face.getStepZ()), getY(), random.nextLong());
			slump.sit(ragdoll.body);
			ragdoll.prop(face);
			ragdoll.send(this);
			return;
		}
	}

	/**
	 * Whether a body sitting against the wall facing {@code face} still has the wall at its back (where it leans on it
	 * most) and the floor under its hips.
	 */
	boolean stillPropped(RagdollBody body, Direction face) {
		int nx = face.getStepX(), nz = face.getStepZ();
		int back = 0;
		for (int i = 1; i < body.rig.count; i++) {
			if (body.x[i] * nx + body.z[i] * nz < body.x[back] * nx + body.z[back] * nz) {
				back = i;
			}
		}
		double reach = body.rig.radius[back] + 0.3;
		BlockPos behind = BlockPos.containing(body.x[back] - nx * reach, body.y[back], body.z[back] - nz * reach);
		double hx = (body.x[RagdollRig.R_HIP] + body.x[RagdollRig.L_HIP]) * 0.5;
		double hy = (body.y[RagdollRig.R_HIP] + body.y[RagdollRig.L_HIP]) * 0.5 - body.rig.radius[RagdollRig.R_HIP] - 0.1;
		double hz = (body.z[RagdollRig.R_HIP] + body.z[RagdollRig.L_HIP]) * 0.5;
		BlockPos under = BlockPos.containing(hx, hy, hz);
		Level level = level();
		return level.getBlockState(behind).isFaceSturdy(level, behind, face)
			&& !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
	}

	/** (0.5.24) A butcher table is at most this many blocks across, each way (a long counter pins a body to part of it). */
	private static final int TABLE_MAX = 3;

	/**
	 * (0.5.24) The top of the butcher table a body's torso lies on, as min x, min z, max x, max z (the butcher blocks
	 * around the one under it, up to {@link #TABLE_MAX} each way), or null if it isn't lying on one.
	 */
	@Nullable double[] tableUnder(RagdollBody body) {
		double[] m = body.middle();
		BlockPos under = BlockPos.containing(m[0], m[1] - body.rig.radius[0] - 0.2, m[2]);
		Level level = level();
		if (!Corpses.isButcherBlock(level.getBlockState(under))) {
			return null;
		}
		int minX = under.getX(), maxX = minX, minZ = under.getZ(), maxZ = minZ;
		// grow it a block at a time, each side once while the whole new edge is butcher blocks
		boolean grew = true;
		while (grew) {
			grew = false;
			if (maxX - minX + 1 < TABLE_MAX && row(level, minX - 1, minZ, maxZ, under.getY(), true)) {
				minX--;
				grew = true;
			}
			if (maxX - minX + 1 < TABLE_MAX && row(level, maxX + 1, minZ, maxZ, under.getY(), true)) {
				maxX++;
				grew = true;
			}
			if (maxZ - minZ + 1 < TABLE_MAX && row(level, minZ - 1, minX, maxX, under.getY(), false)) {
				minZ--;
				grew = true;
			}
			if (maxZ - minZ + 1 < TABLE_MAX && row(level, maxZ + 1, minX, maxX, under.getY(), false)) {
				maxZ++;
				grew = true;
			}
		}
		return new double[] {minX, minZ, maxX + 1.0, maxZ + 1.0};
	}

	/** Every block along one edge (at x = {@code at} from z {@code from} to {@code to}, or the same along z) is a butcher block. */
	private static boolean row(Level level, int at, int from, int to, int y, boolean alongZ) {
		for (int i = from; i <= to; i++) {
			if (!Corpses.isButcherBlock(level.getBlockState(alongZ ? new BlockPos(at, y, i) : new BlockPos(i, y, at)))) {
				return false;
			}
		}
		return true;
	}

	/** A hostile mob's corpse (what Jaymo's Kingdoms' guards burn). */
	public boolean isHostile() {
		EntityType<?> type = sourceType();
		return type != null && type.getCategory() == MobCategory.MONSTER;
	}

	private boolean isCreeper() {
		return sourceType() == EntityTypes.CREEPER;
	}

	/** (0.4.48) A hostile body that rots as fast as any other: a spider, a cave spider, a creeper. */
	private boolean rotsQuickly() {
		EntityType<?> type = sourceType();
		return type == EntityTypes.SPIDER || type == EntityTypes.CAVE_SPIDER || type == EntityTypes.CREEPER;
	}

	private boolean isChargedCreeper() {
		CompoundTag tag = parse(look());
		return tag != null && tag.getBooleanOr("powered", false);
	}

	/**
	 * What kind of mob the look is, worked out once per look: parsing the look (the mob's whole saved data, gear and
	 * all) is far too slow to do every tick, and the tick asks (is it a creeper? hostile?) every tick. No initial values:
	 * the look is set while the entity is still being built, before field initialisers would run.
	 */
	private @Nullable EntityType<?> sourceTypeCache;
	private boolean typeKnown;

	/** The type of mob this was, for naming the corpse and the carried corpse. */
	public @Nullable EntityType<?> sourceType() {
		// (a client may ask before the look has come over: not known yet, so not kept)
		if (!typeKnown && !look().isEmpty()) {
			sourceTypeCache = typeOf(parse(look())).orElse(null);
			typeKnown = true;
		}
		return sourceTypeCache;
	}

	/**
	 * Who can tell whose a body is and how it was killed (its pelt): everyone, unless another mod says otherwise (Jaymo's
	 * Kingdoms: Read the Ground). Plain Java and Minecraft types, so it can be set by reflection.
	 */
	private static java.util.function.Predicate<Player> reader = p -> true;
	/** Client: the player looking (set by the Kitchen's client), so a body is named only to a reader. */
	public static java.util.function.Supplier<@Nullable Player> viewer = () -> null;

	public static void setReader(java.util.function.Predicate<Player> test) {
		reader = test;
	}

	/** Whether {@code player} can tell whose a body is and how it was killed (no one in particular: yes). */
	public static boolean reads(@Nullable Player player) {
		return player == null || reader.test(player);
	}

	/**
	 * Named for whose body it is, to a reader ({@link #reads}) only: a player's by their name, a mob's by its kind ("Deer
	 * Corpse"), an animal's with what its killing left of the pelt ("Deer Corpse, torn hide"), so Jade says it too. To
	 * anyone else it is just a corpse.
	 */
	@Override
	protected Component getTypeName() {
		if (level().isClientSide() && !reads(viewer.get())) {
			return super.getTypeName();
		}
		Component name;
		EntityType<?> type = sourceType();
		if (isPlayerCorpse() && !ownerName().isEmpty()) {
			name = Component.translatable("entity.jaymoskitchen.corpse.of_player", ownerName());
		} else if (type != null) {
			name = Component.translatable("entity.jaymoskitchen.corpse.of", type.getDescription());
		} else {
			return super.getTypeName();
		}
		String kill = this.entityData.get(KILL);
		return kill.isEmpty() ? name : Component.translatable("entity.jaymoskitchen.corpse.with_kill", name,
			Component.translatable("entity.jaymoskitchen.corpse.kill." + kill));
	}

	/** Puts a carried animal corpse back into the world. */
	public void restore(CorpseData data) {
		List<ItemStack> stacks = new ArrayList<>();
		for (ItemStackTemplate template : data.loot()) {
			stacks.add(template.create());
		}
		// a bagged corpse comes back as what it was (a bagged zombie still gets up one day)
		CorpseKind restored = CorpseKind.ANIMAL;
		if (rebuildFrom(data.look()) instanceof LivingEntity body) {
			restored = CorpseKind.of(body);
		}
		setUp(data.look(), restored, stacks, 0);
		// a blaze's or a breeze's rods fell from it when it died: it comes back without them
		EntityType<?> type = sourceType();
		if (type != null && RodFall.falls(type)) {
			setWear(Wear.withFlag(wear(), Wear.RODS_GONE_BIT, true));
		}
	}

	private @Nullable Entity rebuildFrom(String look) {
		CompoundTag tag = parse(look);
		Optional<EntityType<?>> type = typeOf(tag);
		if (type.isEmpty()) {
			return null;
		}
		Entity entity = type.get().create(level(), EntitySpawnReason.LOAD);
		if (entity != null) {
			try {
				entity.load(TagValueInput.create(ProblemReporter.DISCARDING, level().registryAccess(), tag));
			} catch (RuntimeException e) {
				// another mod's own saved part that won't load here (see rebuild()): it keeps what was read before it
				com.jaymoskitchen.JaymosKitchen.LOGGER.warn("A {} corpse only partly loaded: {}", type.get(), e.toString());
			}
		}
		return entity;
	}

	@Override
	public boolean fireImmune() {
		return !burns() || super.fireImmune();
	}

	/**
	 * (0.5.72) Client: the box the drawn body fills (min x y z, max x y z, in the world), or null if it isn't drawn as a
	 * ragdoll. Set by the client from the ragdoll it draws.
	 */
	public static java.util.function.Function<CorpseEntity, double @Nullable []> drawnBounds = corpse -> null;
	/** A drawn body further than this (blocks) from the entity is stale (just moved) and left out. */
	private static final double DRAWN_REACH = 3.0;
	/**
	 * Whether this corpse has its entity id yet. A corpse sent to a joining client is placed (which makes its box) before
	 * its id is set, inside the constructor and again in recreateFromPacket, and drawnBounds looks the ragdoll up by id:
	 * getId() then threw and the client disconnected ("Network Protocol Error") on joining near a corpse (Kitchen 0.5.75).
	 */
	private boolean hasId;

	@Override
	public void setId(int id) {
		super.setId(id);
		hasId = true;
	}

	/**
	 * (0.5.72) Andy: "some corpses dont seem to have hitboxes, so they cannot be interacted with, like this skeleton".
	 * The box is small and low under the torso so the body drops to the ground (see {@link #getDimensions}), while the
	 * ragdoll lies two blocks long: aiming at a skeleton's skull, legs or arms, or at a body that had slid off the box,
	 * hit the ground behind it. On the client the box also takes in the whole drawn body, so the crosshair finds any
	 * part of it. The server keeps the small one, so physics and collisions are as they were.
	 */
	@Override
	protected AABB makeBoundingBox(Vec3 pos) {
		AABB own = super.makeBoundingBox(pos);
		if (!hasId || !level().isClientSide() || this.entityData.get(CARRIER) >= 0) {
			return own;
		}
		double[] b = drawnBounds.apply(this);
		if (b == null) {
			return own;
		}
		AABB drawn = new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
		if (drawn.getCenter().distanceToSqr(own.getCenter()) > DRAWN_REACH * DRAWN_REACH) {
			return own;
		}
		return own.minmax(drawn);
	}

	/** (0.5.72) Client: the box follows the drawn body as it moves or settles, even while the entity stands still. */
	public void refreshDrawnBox() {
		setBoundingBox(makeBoundingBox(position()));
	}

	@Override
	public boolean isPickable() {
		// a carried corpse is see-through to the crosshair, so you can aim at where to put it down
		return !isRemoved() && carrier() == null;
	}

	/**
	 * Small animals (a chicken, a rabbit, a snake, any baby): (0.5.50) carried in one hand. Never a player's or a
	 * machine's body. Worked out once (it rebuilds the mob), on either side.
	 */
	private boolean fitsInPocket() {
		if (smallCache == null) {
			Entity body = level().isClientSide() ? clientBody() : rebuild();
			if (body == null) {
				return false;
			}
			smallCache = kind != CorpseKind.PLAYER && !isPlayerCorpse() && !isMachine()
				&& body.getBbWidth() <= POCKET_WIDTH && body.getBbHeight() <= POCKET_HEIGHT;
		}
		return smallCache;
	}

	/** (0.5.50) Carried in one hand, by the neck (see {@link #fitsInPocket}); a bare ribcage by its spine ({@link #bareRibcage}). */
	public boolean oneHanded() {
		return fitsInPocket() || bareRibcage();
	}

	/**
	 * Andy (2026-12-18: "the torso and head should work as is but stay solid in hand"; his picks: "A bare ribcage (no skull,
	 * no limbs left) is taken in one hand like a part: right-click picks it up at once, held by the spine"). A skeleton's
	 * body, or one rotted to the bone, with its skull and all four limbs gone. Only with Jaymo's Powers (its held parts'
	 * controls: {@link #menuPresent}). Both sides.
	 */
	public boolean bareRibcage() {
		if (!menuPresent || isPlayerCorpse() || (missing() & ALL_PARTS) != ALL_PARTS || !comesApart()) {
			return false;
		}
		return kind == CorpseKind.SKELETON || Wear.get(wear(), Wear.BARE) >= BONES_AT_BARE;
	}

	/**
	 * Andy (2026-11-27, of a dead fly): "Things this small should be picked up as items, there shouldnt be a lift prompt
	 * for something so light you could grab in hand like any other item". A fish, or a body under {@link #HAND_SIZE} both
	 * ways (a fly, a cricket, a mouse, a mole), goes straight into your pack on a click of an empty hand
	 * ({@link #pickUp}): no hold, no drag, no lift. A rabbit, a frog, a snake or a bird ({@link Corpses#BIRDS}, a chick
	 * too) is still taken by the neck. Never a player's body, a machine, or a zombie's or skeleton's (those get up again).
	 * Worked out once, on either side.
	 */
	public boolean handSized() {
		if (handCache == null) {
			if (kind == CorpseKind.PLAYER || kind == CorpseKind.ZOMBIE || kind == CorpseKind.SKELETON || isPlayerCorpse() || isMachine()
				|| Corpses.isBird(sourceType())) {
				handCache = false;
			} else if (isFish()) {
				handCache = true;
			} else {
				Entity body = level().isClientSide() ? clientBody() : rebuild();
				if (body == null) {
					return false;
				}
				handCache = body.getBbWidth() <= HAND_SIZE && body.getBbHeight() < HAND_SIZE;
			}
		}
		return handCache;
	}

	/**
	 * A body narrower than this or as narrow, and shorter, is {@link #handSized}: the critters' line (Corpses'
	 * {@code SMALL_CRITTER_SIZE}), so a maggot (0.5 long) and a mole count and a rabbit (0.5 tall) doesn't.
	 */
	private static final float HAND_SIZE = Corpses.SMALL_CRITTER_SIZE;

	private @Nullable Boolean handCache;

	private @Nullable Boolean smallCache;

	public @Nullable Entity carrier() {
		int id = this.entityData.get(CARRIER);
		return id < 0 ? null : level().getEntity(id);
	}

	private void setCarrier(@Nullable Entity carrier) {
		if (carrier != null && isPassenger()) {
			// lifted out of a cart
			stopRiding();
		}
		if (carrier != null && this.entityData.get(SLUNG) >= 0) {
			// (0.4.48) lifted off a horse's back
			unsling(false);
		}
		this.entityData.set(CARRIER, carrier == null ? -1 : carrier.getId());
		if (carrier != null) {
			// (0.5.51) taken down off a meat hook
			setHook(null);
			this.ragdoll = null;
			// (0.5.23) pulled down off the wall
			this.entityData.set(PINNED, -1);
		}
		setNoGravity(carrier != null);
		this.noPhysics = carrier != null;
	}

	// ---- (0.4.48) slung over a horse --------------------------------------------------------------------------------

	/** The horse it's slung over, if any (either side). */
	public @Nullable Entity slungOn() {
		int id = this.entityData.get(SLUNG);
		return id < 0 ? null : level().getEntity(id);
	}

	/** Small enough to sling over a horse: up to a sheep's size, or a person's; never a cow, nor anything too heavy to lift. */
	public boolean slingable() {
		if (isHeavy()) {
			return false;
		}
		if (isPlayerCorpse()) {
			return true;
		}
		EntityType<?> type = sourceType();
		if (type == null) {
			return false;
		}
		EntityDimensions standing = type.getDimensions();
		return standing.width() <= SLING_WIDTH && standing.height() <= SLING_HEIGHT
			|| standing.width() <= PERSON_WIDTH && standing.height() <= PERSON_HEIGHT;
	}

	/** (0.4.49) The place on the horse's back it lies in. */
	public int slungSlot() {
		return this.entityData.get(SLUNG_SLOT);
	}

	/**
	 * Server: {@code player} throws the body they're carrying up over {@code horse}'s back (a free place on it), where it
	 * stays as the horse goes. False (with word why) if it's too big or the horse is loaded already.
	 */
	public boolean slingOnto(Player player, net.minecraft.world.entity.animal.equine.AbstractHorse horse) {
		if (!(level() instanceof ServerLevel level) || carrier() != player || !horse.isAlive()) {
			return false;
		}
		if (!slingable()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.sling_too_big"));
			return false;
		}
		boolean[] taken = new boolean[SLUNG_MAX];
		for (CorpseEntity other : level.getEntitiesOfClass(CorpseEntity.class, horse.getBoundingBox().inflate(3.0),
			c -> c != this && c.entityData.get(SLUNG) == horse.getId())) {
			int slot = other.entityData.get(SLUNG_SLOT);
			if (slot >= 0 && slot < SLUNG_MAX) {
				taken[slot] = true;
			}
		}
		int slot = -1;
		for (int i = 0; i < SLUNG_MAX; i++) {
			if (!taken[i]) {
				slot = i;
				break;
			}
		}
		if (slot < 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.sling_full"));
			return false;
		}
		setCarrier(null);
		this.entityData.set(TUMBLING, false);
		this.entityData.set(POSE, random.nextInt());
		this.entityData.set(SLUNG_SLOT, slot);
		this.entityData.set(SLUNG_AT, level.getGameTime());
		this.entityData.set(SLUNG, horse.getId());
		this.slungHorse = horse.getUUID();
		this.slingFrom = position();
		this.ragdoll = null;
		setNoGravity(true);
		this.noPhysics = true;
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		play(level, SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F);
		play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.7F);
		return true;
	}

	/** Off the horse's back: lifted off (into someone's arms), or sliding off as it falls (the horse gone or dead). */
	private void unsling(boolean fall) {
		this.entityData.set(SLUNG, -1);
		this.slungHorse = null;
		this.slingFrom = null;
		setNoGravity(false);
		this.noPhysics = false;
		if (fall) {
			grabCooldown = GRAB_COOLDOWN;
			setOnGround(false);
			this.entityData.set(TUMBLING, true);
			setDeltaMovement(0.0, 0.1, 0.0);
			// (0.5.53) it slides off as it lay across the horse's back (drawn as across someone's arms, facing the same)
			fallFromHold(getDeltaMovement(), false);
		}
	}

	/** Where a body lies across {@code horse}'s back in place {@code slot}: behind the saddle, across it. */
	public static Vec3 slungPosition(Entity horse, int slot) {
		float yaw = (horse instanceof LivingEntity living ? living.yBodyRot : horse.getYRot()) * Mth.DEG_TO_RAD;
		double back = SLUNG_BACK + slot * SLUNG_SPACING;
		return new Vec3(horse.getX() + Mth.sin(yaw) * back, horse.getY() + horse.getBbHeight() * SLUNG_HEIGHT, horse.getZ() - Mth.cos(yaw) * back);
	}

	/**
	 * Each tick while slung: thrown up in an arc onto the back, then carried there as the horse goes (both sides, so it
	 * moves smoothly). Slides off if the horse dies or goes. True if it's slung (the rest of the tick is skipped).
	 */
	private boolean tickSlung() {
		if (this.entityData.get(SLUNG) < 0) {
			if (this.slungHorse != null && level() instanceof ServerLevel level) {
				// after a reload: find the horse again (ids change), or slide off once it's clearly not coming
				Entity horse = level.getEntity(this.slungHorse);
				if (horse instanceof net.minecraft.world.entity.animal.equine.AbstractHorse && horse.isAlive()) {
					this.entityData.set(SLUNG_AT, 0L);
					this.entityData.set(SLUNG, horse.getId());
					setNoGravity(true);
					this.noPhysics = true;
				} else if (tickCount > 100) {
					unsling(true);
				} else {
					setDeltaMovement(Vec3.ZERO);
					return true;
				}
			} else {
				return false;
			}
		}
		Entity horse = slungOn();
		if (horse == null || !horse.isAlive() || horse.level() != level()) {
			if (level() instanceof ServerLevel) {
				unsling(true);
				return false;
			}
			// (the client waits for the server's word)
			return true;
		}
		Vec3 rest = slungPosition(horse, this.entityData.get(SLUNG_SLOT));
		float t = Mth.clamp((level().getGameTime() - this.entityData.get(SLUNG_AT)) / (float)SLING_TICKS, 0.0F, 1.0F);
		Vec3 at = rest;
		if (t < 1.0F && this.slingFrom != null) {
			float eased = t * t * (3.0F - 2.0F * t);
			at = this.slingFrom.lerp(rest, eased).add(0.0, SLING_ARC * Mth.sin(t * Mth.PI), 0.0);
		}
		setPos(at.x, at.y, at.z);
		setYRot((horse instanceof LivingEntity living ? living.yBodyRot : horse.getYRot()) + 90.0F);
		setDeltaMovement(Vec3.ZERO);
		if (level().isClientSide()) {
			// (0.4.49) limp over the back: its limbs swing with the horse's stride, as a carried body's do
			swingLimbs(horse);
		}
		if (level() instanceof ServerLevel level) {
			serverTick(level);
		}
		return true;
	}

	/** Where a carried corpse sits for a carrier at the given position and facing. */
	public static Vec3 carryPosition(Entity carrier, float yaw, double x, double y, double z) {
		return carryPosition(carrier, yaw, x, y, z, 0.0F);
	}

	/**
	 * The same, for a corpse this wide: a big one is held further out (and lower), in front of you, not around you.
	 * (0.4.31) A carrier bigger than a person (an iron golem) holds it out past its own bulk, up at its own arms.
	 */
	public static Vec3 carryPosition(Entity carrier, float yaw, double x, double y, double z, float width) {
		float radians = yaw * Mth.DEG_TO_RAD;
		double forward = CARRY_FORWARD + Math.max(0.0, width * 0.5 - 0.45) + Math.max(0.0, carrier.getBbWidth() * 0.5 - CARRIER_HALF_WIDTH);
		double height = (width > 1.0F ? 0.3 : CARRY_HEIGHT) * Math.max(1.0, carrier.getBbHeight() / CARRIER_HEIGHT);
		return new Vec3(x - Mth.sin(radians) * forward, y + height, z + Mth.cos(radians) * forward);
	}

	/**
	 * (0.5.50) Where a small body is held in one hand, by the neck: the carrier's right hand, a little in front of them,
	 * at about hip height (scaled up for a bigger carrier).
	 */
	public static Vec3 handPosition(Entity carrier, float yaw, double x, double y, double z) {
		float radians = yaw * Mth.DEG_TO_RAD;
		double size = Math.max(1.0, carrier.getBbHeight() / CARRIER_HEIGHT);
		double forward = HAND_FORWARD * size, right = HAND_RIGHT * size;
		// forward is (-sin, cos), the right (-cos, -sin)
		return new Vec3(x - Mth.sin(radians) * forward - Mth.cos(radians) * right, y + HAND_HEIGHT * size,
			z + Mth.cos(radians) * forward - Mth.sin(radians) * right);
	}

	/** The corpse this player is carrying, if any (either side). */
	public static @Nullable CorpseEntity carriedBy(Player player) {
		for (CorpseEntity corpse : player.level().getEntitiesOfClass(CorpseEntity.class,
			player.getBoundingBox().inflate(4.0), corpse -> corpse.entityData.get(CARRIER) == player.getId())) {
			return corpse;
		}
		return null;
	}

	/** Whether it's falling from someone's arms, not landed yet. */
	public boolean isTumbling() {
		return this.entityData.get(TUMBLING);
	}

	/** Server: the carrier lets go. It drops from where it was held, carried on by their momentum, tumbling limp. */
	public void drop(Player player) {
		boolean oneHand = oneHanded();
		letGo(player);
		fallFromHold(getDeltaMovement(), oneHand);
	}

	/** Lets go of the body (see {@link #drop}), without making its physics body yet: toss sets its speed first. */
	private void letGo(Player player) {
		setCarrier(null);
		grabCooldown = GRAB_COOLDOWN;
		setOnGround(false);
		// it lands differently each time
		this.entityData.set(POSE, random.nextInt());
		this.entityData.set(TUMBLING, true);
		Vec3 ahead = player.getViewVector(1.0F).multiply(1.0, 0.0, 1.0).normalize().scale(0.12);
		setDeltaMovement(player.getDeltaMovement().multiply(1.0, 0.0, 1.0).add(ahead.x, 0.08, ahead.z));
		if (level() instanceof ServerLevel level) {
			play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6F);
		}
	}

	/**
	 * (0.4.36) A body in the air is easy to catch: the crosshair takes it from up to this far off it (blocks), as if it
	 * were pulled toward your grab.
	 */
	private static final float CATCH_RADIUS = 2.0F;

	@Override
	public float getPickRadius() {
		return falling() ? CATCH_RADIUS : super.getPickRadius();
	}

	/**
	 * (0.4.45) A body in the air is drawn however far it has fallen from you: the usual cut-off (64 times its small box,
	 * about 50 blocks) made a long fall vanish part way down.
	 */
	@Override
	public boolean shouldRenderAtSqrDistance(double distanceSq) {
		if (origin() >= 0 && hiddenByRagdoll.test(this)) {
			return false;
		}
		return isTumbling() || falling() || super.shouldRenderAtSqrDistance(distanceSq);
	}

	/**
	 * In the air on its own: dropped, thrown, or falling off something (not held, not in a cart, not lying down).
	 * A body floating in water isn't falling -- it's buoyant -- so it can be dragged onto dry ground.
	 */
	public boolean falling() {
		return !onGround() && !isInWater() && carrier() == null && !isPassenger() && !isNoGravity()
			&& this.entityData.get(SLUNG) < 0;
	}

	/** Ticks after being let go before it can be grabbed again. */
	private static final int GRAB_COOLDOWN = 20;
	private int grabCooldown;

	/**
	 * Server: tipped out of a cart. Put down clear of it on the side it tips to ({@code away}, a unit vector), and
	 * flung on outward, tumbling, so it doesn't land under the cart.
	 */
	public void tipOut(CartEntity cart, Vec3 away) {
		stopRiding();
		grabCooldown = GRAB_COOLDOWN;
		setOnGround(false);
		this.entityData.set(POSE, random.nextInt());
		this.entityData.set(TUMBLING, true);
		double out = cart.getBbWidth() * 0.5 + 0.6 + random.nextDouble() * 0.3;
		setPos(cart.getX() + away.x * out, cart.getY() + 0.7, cart.getZ() + away.z * out);
		setDeltaMovement(away.x * (0.14 + random.nextDouble() * 0.06), 0.12, away.z * (0.14 + random.nextDouble() * 0.06));
		lieDown(getDeltaMovement(), false);
	}

	/**
	 * Server: thrown a short way ahead of the carrier, tumbling; it lands on the ground or in a cart it hits. (0.5.76) Andy:
	 * "throwing held items and mobs should follow the cursor, if you look high the trajectory is higher, and smaller things
	 * can be flung further w/ higher strength stat". It goes along your look ({@link #TOSS_SPEED}, {@link #TOSS_LIFT} up so
	 * a level throw still arcs), further the smaller the body was ({@link #tossLightness}) and the more brawn you have
	 * ({@link Hauling#brawn}: {@link #TOSS_BRAWN} more a point, up to {@link #TOSS_BRAWN_MAX}).
	 */
	public void toss(Player player) {
		toss(player, 1.0);
	}

	/** As {@link #toss(Player)}, at {@code share} of a full throw's speed (a shorter hold). */
	public void toss(Player player, double share) {
		boolean oneHand = oneHanded();
		float[] size = standingSize();
		letGo(player);
		double light = tossLightness(size[0], size[1]);
		double fast = share * TOSS_SPEED * light * (1.0 + TOSS_BRAWN * Math.min(TOSS_BRAWN_MAX, Hauling.brawn(player)));
		Vec3 look = player.getViewVector(1.0F);
		setDeltaMovement(player.getDeltaMovement().multiply(1.0, 0.0, 1.0).add(look.scale(fast)).add(0.0, TOSS_LIFT * Math.sqrt(light), 0.0));
		fallFromHold(getDeltaMovement(), oneHand);
		if (level() instanceof ServerLevel level) {
			play(level, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F);
		}
	}

	/**
	 * A throw from the arms is held for and goes when it's let go, as every throw from your hands across the mods (Andy,
	 * 2026-12-01: "i need to condense some actions"): sneak + right-click held under {@link #TOSS_MIN_TICKS} throws
	 * nothing; from there to {@link #TOSS_FULL_TICKS} it goes from {@link #TOSS_MIN_SHARE} of a full throw to all of it.
	 * A gap in use's repeats past {@link #TOSS_GRACE} starts a fresh hold.
	 */
	static final int TOSS_MIN_TICKS = 5, TOSS_FULL_TICKS = 20, TOSS_GRACE = 8;
	static final double TOSS_MIN_SHARE = 0.45;
	/** Carrier -> their throw's hold: {when it began, when use last came} (game time). Not saved. */
	private static final java.util.Map<java.util.UUID, long[]> TOSS_HOLDS = new java.util.HashMap<>();

	/** Server: the carrier's sneak + right-click is held ({@code down}) or let go: a bar while held, the throw on letting go. */
	public void tossHold(Player player, boolean down) {
		long now = player.level().getGameTime();
		long[] hold = TOSS_HOLDS.get(player.getUUID());
		if (down) {
			if (hold == null || now - hold[1] > TOSS_GRACE) {
				hold = new long[] {now, now};
				TOSS_HOLDS.put(player.getUUID(), hold);
			}
			hold[1] = now;
			// (a plain tap is a setting down, Andy's picks: no bar till it's plainly a throw)
			if (player instanceof net.minecraft.server.level.ServerPlayer server && (player.isShiftKeyDown() || now - hold[0] >= TOSS_MIN_TICKS)) {
				com.jaymoskitchen.HudBars.hold(server, "corpse_toss", (now - hold[0]) / (float) TOSS_FULL_TICKS, com.jaymoskitchen.HudBars.GREY,
					Component.translatable("bar.jaymoskitchen.corpse_toss"), true);
			}
			return;
		}
		TOSS_HOLDS.remove(player.getUUID());
		if (hold == null || now - hold[1] > TOSS_GRACE) {
			return;
		}
		long held = now - hold[0];
		if (bareRibcage()) {
			// (Andy's picks, 2026-12-18) held like a part: a tap tosses it a short way, a hold throws it harder
			toss(player, Mth.clampedMap(held, 0L, TOSS_FULL_TICKS, RIBCAGE_TAP_SHARE, 1.0));
			return;
		}
		if (!player.isShiftKeyDown() && held < TOSS_MIN_TICKS) {
			// Andy (2026-12-18: "right click tap set down, right click hold throw"; his picks) a tap of plain right-click
			setDownTap(player);
			return;
		}
		if (held < TOSS_MIN_TICKS) {
			return;
		}
		toss(player, Mth.clampedMap(held, TOSS_MIN_TICKS, TOSS_FULL_TICKS, TOSS_MIN_SHARE, 1.0));
	}

	/**
	 * Andy's picks (2026-12-18: "Set down on the block you look at if it's in reach, otherwise laid down in front of you.
	 * Laid down gently, never dropped from your arms. In the air you're told to land first"). {@code player}, carrying this,
	 * taps right-click: set down on the block they look at (in reach), else a step in front of them. In the saddle, slung
	 * over the horse's back as before.
	 */
	public void setDownTap(Player player) {
		if (carrier() != player) {
			return;
		}
		if (player.getVehicle() instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse) {
			slingOnto(player, horse);
			return;
		}
		if (!player.onGround() && !player.isInWater() && !player.isPassenger()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.land_first"));
			return;
		}
		Vec3 at = lookedSpot(player);
		if (at == null) {
			Vec3 look = player.getViewVector(1.0F);
			Vec3 ahead = new Vec3(look.x, 0.0, look.z);
			if (ahead.lengthSqr() < 1.0E-4) {
				float yaw = player.getYRot() * Mth.DEG_TO_RAD;
				ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
			}
			at = player.position().add(ahead.normalize().scale(SET_DOWN_AHEAD));
		}
		setDownAt(player, at);
	}

	/** Laid down in front of you (blocks), set down with a tap while looking at nothing in reach. */
	static final double SET_DOWN_AHEAD = 1.0;

	/**
	 * Where a body set down on the block {@code player} looks at (in reach) lands: on its top where they look, or just off a
	 * side (it drops to the ground there). Null for nothing in reach, or the underside of a block.
	 */
	public static @Nullable Vec3 lookedSpot(Player player) {
		Vec3 eye = player.getEyePosition();
		net.minecraft.world.phys.BlockHitResult hit = player.level().clip(new net.minecraft.world.level.ClipContext(eye,
			eye.add(player.getViewVector(1.0F).scale(player.blockInteractionRange())), net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || hit.getDirection() == net.minecraft.core.Direction.DOWN) {
			return null;
		}
		net.minecraft.core.Direction face = hit.getDirection();
		return hit.getLocation().add(face.getStepX() * 0.35, face == net.minecraft.core.Direction.UP ? 0.05 : 0.0, face.getStepZ() * 0.35);
	}

	/** (Andy's picks, 2026-12-18) The body menu's Search on a body in your arms: set down in front of you, and searched. */
	public void searchFromArms(Player player) {
		if (carrier() != player) {
			return;
		}
		Vec3 look = player.getViewVector(1.0F);
		Vec3 ahead = new Vec3(look.x, 0.0, look.z);
		if (ahead.lengthSqr() < 1.0E-4) {
			float yaw = player.getYRot() * Mth.DEG_TO_RAD;
			ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		}
		setDownAt(player, player.position().add(ahead.normalize().scale(SET_DOWN_AHEAD)));
		lootGesture(player);
	}

	/** (Andy's picks, 2026-12-18) The body menu's Drag instead on a body in your arms: lowered and taken by the nearest part to drag. */
	public void dragInstead(Player player) {
		if (carrier() != player || !(level() instanceof ServerLevel level)) {
			return;
		}
		setCarrier(null);
		this.entityData.set(TUMBLING, false);
		drag(level, player);
	}

	/** (Andy's picks, 2026-12-18) A tap of right-click with a bare ribcage in hand throws it this share of a full throw. */
	static final double RIBCAGE_TAP_SHARE = 0.5;

	/** (0.5.76) A tossed body's speed along the look (b/t) and its lift; brawn's share; a person's bulk (w x w x h). */
	static final double TOSS_SPEED = 0.5, TOSS_LIFT = 0.14, TOSS_BRAWN = 0.2, PERSON_BULK = 0.6 * 0.6 * 1.8;
	static final int TOSS_BRAWN_MAX = 5;
	/**
	 * How much further the smallest body flies than a person's, how much shorter the biggest, and how steeply that goes
	 * with its weight (its bulk): the same curve as Jaymo's Powers' live throws ({@code ThrowWeight}), so a person goes a
	 * few blocks and a cow barely leaves your hands. The lift goes by the square root.
	 */
	static final double TOSS_LIGHTEST = 3.2, TOSS_HEAVIEST = 0.3, TOSS_CURVE = 0.3;

	/** How far a body of this standing size flies against a person's ({@link #TOSS_HEAVIEST} to {@link #TOSS_LIGHTEST}). */
	static double tossLightness(double width, double height) {
		double bulk = Math.max(1.0E-3, width * width * height);
		return Math.clamp(Math.pow(PERSON_BULK / bulk, TOSS_CURVE), TOSS_HEAVIEST, TOSS_LIGHTEST);
	}

	/** (0.5.76) The dead one's standing size {width, height}: its rig's, else its type's, else a person's. */
	private float[] standingSize() {
		if (rigWidth > 0.0F && rigHeight > 0.0F) {
			return new float[] {rigWidth, rigHeight};
		}
		EntityType<?> type = isPlayerCorpse() ? null : sourceType();
		if (type == null) {
			return new float[] {0.6F, 1.8F};
		}
		EntityDimensions standing = type.getDimensions();
		return new float[] {standing.width(), standing.height()};
	}

	/**
	 * Room it takes in a cart: 3 for anything cow-sized or bigger (standing a block and a fifth tall or wide: cows,
	 * sheep, people, zombies), 1 for small ones (chickens, fish, pigs, rabbits); 0 if it won't fit in a cart at all.
	 */
	public int cartRoom() {
		if (isPlayerCorpse()) {
			return 3;
		}
		EntityType<?> type = sourceType();
		if (type == null) {
			return 0;
		}
		EntityDimensions standing = type.getDimensions();
		if (Math.max(standing.width(), standing.height()) > 2.2F) {
			return 0;
		}
		return standing.height() >= 1.2F || standing.width() >= 1.2F ? 3 : 1;
	}

	/** Server: a thrown (or dropped) body that hits an animal or supply cart lands in it, if there's room. */
	private boolean landInCart() {
		for (CartEntity cart : level().getEntitiesOfClass(CartEntity.class, getBoundingBox().inflate(0.25))) {
			if (cart.takesCorpse(this) && startRiding(cart)) {
				this.entityData.set(TUMBLING, false);
				setDeltaMovement(Vec3.ZERO);
				if (level() instanceof ServerLevel level) {
					play(level, SoundEvents.WOOD_FALL, 0.8F);
				}
				return true;
			}
		}
		return false;
	}

	/** Sets a carried corpse down at {@code at} (on top of a butcher block, or on the ground). */
	public void putDown(Vec3 at, float yaw) {
		setCarrier(null);
		this.entityData.set(TUMBLING, false);
		// set down off a ledge (or against the side of a block), it drops to the ground
		setOnGround(false);
		// it lands differently each time
		this.entityData.set(POSE, random.nextInt());
		snapTo(at.x, at.y, at.z, yaw, 0.0F);
		setDeltaMovement(Vec3.ZERO);
		// (0.5.1) lies there; on a butcher block it rests at once
		lieDown(Vec3.ZERO, onButcherBlock());
		if (level() instanceof ServerLevel level) {
			play(level, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.7F);
		}
	}

	/** (0.5.1) A blow knocks the body this hard: a base plus a share of the damage, at most the cap (blocks a tick). */
	private static final double SMACK_BASE = 0.18, SMACK_PER_DAMAGE = 0.04, SMACK_MAX = 0.7;
	/** (0.5.1) A blast of at least this much damage shreds the body; a weaker one only flings it. */
	private static final float SHRED_DAMAGE = Gibs.SHRED_DAMAGE;

	/** A falling block or anvil bears down on it from above (the box above a lying body this high, blocks). */
	private static final double CRUSH_REACH = 0.6;
	/** A falling block must be coming down at least this fast (blocks a tick) to crush a body. */
	private static final double CRUSH_SPEED = 0.15;

	/** How tall the mob it was stood (blocks). */
	float bodyHeight() {
		EntityType<?> type = sourceType();
		return type == null ? getBbHeight() : type.getHeight();
	}

	/** Ice, all of it: shatters into shards, its loot spilling out, and is gone. */
	private void shatter(ServerLevel level) {
		EntityType<?> type = sourceType();
		Gibs.shatter(level, position().add(0.0, 0.2, 0.0), type == null ? getBbWidth() : type.getWidth(), bodyHeight());
		dropLoot(level);
		discard();
	}

	/** A falling block coming down on a body lying here flattens it. */
	private void checkCrush(ServerLevel level) {
		if (Wear.crushed(wear()) || isMachine() || isFish() || isPassenger() || carrier() != null) {
			return;
		}
		for (net.minecraft.world.entity.item.FallingBlockEntity falling : level.getEntitiesOfClass(
			net.minecraft.world.entity.item.FallingBlockEntity.class, getBoundingBox().expandTowards(0.0, CRUSH_REACH, 0.0))) {
			if (falling.getDeltaMovement().y < -CRUSH_SPEED) {
				crush(level);
				return;
			}
		}
	}

	/** Flattened, wide and thin, and what was in it sprayed out flat. */
	void crush(ServerLevel level) {
		if (Wear.crushed(wear())) {
			return;
		}
		if (kind == CorpseKind.SKELETON) {
			// bare bones under a falling block: it comes apart
			comeApart(level, Vec3.ZERO, 0.6);
			return;
		}
		setWear(Wear.withFlag(wear(), Wear.CRUSHED_BIT, true));
		Gibs.crushed(this, level);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (isRemoved() || carrier() != null || Wear.fading(wear())) {
			return false;
		}
		if (ashen()) {
			Entity sourceEntity = source.getEntity();
			scatterAshes(level, sourceEntity == null ? Vec3.ZERO : position().subtract(sourceEntity.position()));
			return true;
		}
		if (Wear.frozen(wear())) {
			// an ice statue: any blow shatters it (fire and the cold only touch it)
			if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) || source.is(net.minecraft.tags.DamageTypeTags.IS_FREEZING)) {
				return false;
			}
			shatter(level);
			return true;
		}
		if (kind == CorpseKind.SKELETON && !isPassenger() && rig().shape == RagdollRig.Shape.HUMANOID
			&& (source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) ? damage >= APART_BLAST : crushingBlow(source, damage))) {
			// Andy's pick from Ragdoll Deaths (2026-12-10): bare bones come apart under a crushing blow or a blast (a gentle
			// death leaves them whole, to rise again)
			Vec3 from = source.getSourcePosition();
			Vec3 away = from == null ? Vec3.ZERO : position().subtract(from).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize();
			comeApart(level, away, Math.min(1.6, 0.6 + damage / 20.0));
			return true;
		}
		if (Wear.flag(wear(), Wear.FRAME_BIT) && !CharredBones.is(this) && !source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
				&& breakBones(level, source, damage)) {
			return true;
		}
		if (kind == CorpseKind.SKELETON && !collapsed && comesApart() && ++knocks >= HITS_APART) {
			// any blow counts, a player's or a mob's, an arrow or a small blast
			collapse(level);
		}
		if (!source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
			// (0.5.1) a blow or an arrow: it takes no harm, but the body is knocked about
			smack(source, damage);
			// (0.5.17) and bleeds (Jaymo's Powers' blood), see addOnHit
			hit(source, damage);
			knockApart(level, source, damage);
			// (0.5.20) a dead spider is still smashed to legs by a crushing blow
			return SpiderCrush.crushCorpse(this, level, source);
		}
		if (isCreeper()) {
			// the blast sets off whatever made it a creeper
			discard();
			level.explode(this, getX(), getY() + 0.3, getZ(), isChargedCreeper() ? 6.0F : 3.0F, Level.ExplosionInteraction.MOB);
			return true;
		}
		if (damage < SHRED_DAMAGE) {
			// (0.5.1) a weak blast: not enough to shred it; the knockback it gave has already flung the body
			return false;
		}
		level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.3, getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.3, getZ(), 12, 0.4, 0.2, 0.4, 0.05);
		if (kind == CorpseKind.SKELETON) {
			// bare bones: they scatter
			play(level, SoundEvents.SKELETON_HURT, 0.6F);
			if (bones > 0) {
				spawnAtLocation(level, new ItemStack(Items.BONE, bones), 0.2F);
			}
			dropLoot(level);
			discard();
			return true;
		}
		spawnAtLocation(level, new ItemStack(Items.ROTTEN_FLESH, 1 + random.nextInt(2)), 0.2F);
		// (0.5.21) blown apart: chunks of it fly, its blood bursts, its loot drops loose
		return Gibs.blowApartCorpse(this, level, source, damage);
	}

	// ---- coming apart ---------------------------------------------------------------------------------------------------

	/**
	 * Told of each part that comes off a body lying dead: the corpse, and {the part (an Integer, one of the
	 * {@code PART_} bits), where it was (a Vec3), who took or struck it off (an Entity, or null), whether it came away in
	 * their hand (a Boolean), and how the body looks now, its {@link #dressed()} and its {@link #wear()} (Integers), so the
	 * part is drawn rotted, charred or skinned as the body is}. Jaymo's Powers makes it a severed part to carry, kick or throw; without a hook a skeleton's
	 * is a loose bone and a zombie's a scrap of rotten flesh. Plain Java types, so it can be set by reflection from a mod
	 * built against an older Kitchen.
	 */
	/**
	 * Jaymo's Powers: gear that is part of the body it's on (a Rig bolted onto a trooper or an android), told by the kind of
	 * creature and the piece: -1 when it isn't, 0 when it's on the torso (it never comes off), else the {@code PART_} bits it
	 * comes off with (the first of them to go). Such gear can't be taken off a body: the part under it is cut off and the
	 * piece falls with it ({@link #cutOff}). Plain Java types, so it can be set by reflection.
	 */
	private static java.util.function.@Nullable BiFunction<EntityType<?>, ItemStack, Integer> attachedGear;

	public static void setAttachedGear(java.util.function.BiFunction<EntityType<?>, ItemStack, Integer> hook) {
		attachedGear = hook;
	}

	/** What {@code stack}, worn by this body, is attached to (see {@link #setAttachedGear}): -1 when it can be taken off. */
	public int attachedParts(ItemStack stack) {
		java.util.function.BiFunction<EntityType<?>, ItemStack, Integer> hook = attachedGear;
		EntityType<?> type = sourceType();
		if (hook == null || stack.isEmpty() || type == null || isPlayerCorpse()) {
			return -1;
		}
		try {
			Integer parts = hook.apply(type, stack);
			return parts == null ? -1 : parts;
		} catch (RuntimeException | LinkageError e) {
			return -1;
		}
	}

	/** Whether anything it wears is attached to it (see {@link #setAttachedGear}). */
	boolean wearsAttached() {
		CompoundTag tag = parse(look());
		if (tag == null) {
			return false;
		}
		for (int i = 0; i < 4; i++) {
			if (attachedParts(gearIn(tag, GEAR[i])) >= 0) {
				return true;
			}
		}
		return false;
	}

	/** What's worn or held in {@code slot} of {@code tag} (its look), as it is (no wear put on). */
	private ItemStack gearIn(CompoundTag tag, String slot) {
		CompoundTag gear = tag.getCompoundOrEmpty("equipment");
		if (!gear.contains(slot)) {
			return ItemStack.EMPTY;
		}
		return ItemStack.CODEC.parse(registryAccess().createSerializationContext(NbtOps.INSTANCE), gear.get(slot)).result().orElse(ItemStack.EMPTY);
	}

	/**
	 * Andy: "there should be a way to dismember them from the inventory screen so you can take the limb if it doesnt drop".
	 * Whether a part can be cut off this body from its loot screen: a person's body (or one built like a person) lying
	 * dead, not a player's.
	 */
	public boolean canCutOff() {
		EntityType<?> type = sourceType();
		return !isPlayerCorpse() && kind != CorpseKind.PLAYER && rig().shape == RagdollRig.Shape.HUMANOID
			&& (comesApart() || type != null && type.builtInRegistryHolder().is(DISMEMBERABLE));
	}

	/** What cuts a part off a body: a blade or an axe (what butchers an animal, or any sword). */
	public static boolean cuts(ItemStack held) {
		return held.is(Corpses.BUTCHERING_TOOLS) || held.is(net.minecraft.tags.ItemTags.SWORDS);
	}

	/** The part picked in the loot screen to cut off next, and by whom ({@link #cutTarget}). */
	private int cutPart;
	private java.util.@Nullable UUID cutPartBy;

	/**
	 * From the loot screen: {@code part} is the one {@code player} cuts off next, holding use on the body with a blade or an
	 * axe ({@link #cutApart}). False if it can't be.
	 */
	boolean pickCut(int part, Player player) {
		if (part == PART_REACTOR) {
			if (!reactorIn()) {
				return false;
			}
			cutPart = part;
			cutPartBy = player.getUUID();
			cutWork = 0;
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.cut_hint",
				Component.translatable("message.jaymoskitchen.corpse.part.reactor")));
			return true;
		}
		if (!canCutOff() || Integer.bitCount(part) != 1 || (part & ALL_PARTS) == 0 || (missing() & part) != 0) {
			return false;
		}
		cutPart = part;
		cutPartBy = player.getUUID();
		cutWork = 0;
		player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.cut_hint",
			Component.translatable("message.jaymoskitchen.corpse.part." + partKey(part))));
		return true;
	}

	/** The part {@code player} is cutting off: the one they picked, else the first one with a piece bolted to it; 0 for none. */
	private int cutTarget(Player player) {
		if (cutPart != 0 && player.getUUID().equals(cutPartBy) && (missing() & cutPart) == 0) {
			return cutPart;
		}
		CompoundTag tag = parse(look());
		if (tag == null) {
			return 0;
		}
		int bolted = 0;
		for (int i = 0; i < 4; i++) {
			int on = attachedParts(gearIn(tag, GEAR[i]));
			if (on > 0) {
				bolted |= on;
			}
		}
		for (int part : new int[] {PART_RIGHT_ARM, PART_LEFT_ARM, PART_RIGHT_LEG, PART_LEFT_LEG, PART_HEAD}) {
			if ((bolted & part) != 0 && (missing() & part) == 0) {
				return part;
			}
		}
		return 0;
	}

	/** Whether Jaymo's Powers' Reactor Implant is still in this body (server; false without Powers). */
	@SuppressWarnings("unchecked")
	public boolean reactorIn() {
		Object in = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(SHARE_REACTOR_IN);
		return in instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Entity>) p).test(this);
	}

	/** The Reactor Implant cut out of this body by {@code player} (Powers says what came out: empty if someone already had it). */
	@SuppressWarnings("unchecked")
	private void cutReactor(ServerLevel level, Player player) {
		Object out = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(SHARE_REACTOR_OUT);
		ItemStack taken = out instanceof java.util.function.BiFunction<?, ?, ?> f
			? ((java.util.function.BiFunction<Entity, Player, ItemStack>) f).apply(this, player) : ItemStack.EMPTY;
		if (taken.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.reactor_empty"));
			return;
		}
		if (!player.getInventory().add(taken)) {
			player.drop(taken, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	private static String partKey(int part) {
		return switch (part) {
			case PART_REACTOR -> "reactor";
			case PART_HEAD -> "head";
			case PART_RIGHT_ARM -> "right_arm";
			case PART_LEFT_ARM -> "left_arm";
			case PART_RIGHT_LEG -> "right_leg";
			default -> "left_leg";
		};
	}

	/**
	 * Andy: "it needs a blade, or an axe to butcher the same way we do animals, but only for gear not meat". A person's
	 * body is cut apart the way a big carcass is cut up ({@link #cutUp}): use held with a blade or an axe fills the bar
	 * over {@link #CUT_TICKS}, and the part comes off (a severed part with Jaymo's Powers) with what was worn on it. No meat
	 * comes of it. Null when there's nothing to cut here (no part picked, nothing bolted on), so the use does what it did.
	 */
	private @Nullable InteractionResult cutApart(ServerLevel level, Player player, ItemStack tool) {
		// (the Reactor Implant picked in the search screen: any body that has one, a player's too)
		boolean reactor = cutPart == PART_REACTOR && player.getUUID().equals(cutPartBy) && reactorIn();
		if (!reactor && !canCutOff() || !cuts(tool)) {
			return null;
		}
		int part = reactor ? PART_REACTOR : cutTarget(player);
		if (part == 0) {
			return null;
		}
		long now = level.getGameTime();
		boolean same = player.getUUID().equals(cutBy) && now - cutLast <= HOLD_GRACE;
		cutWork += same ? (int) Math.min(now - cutLast, USE_REPEAT) : USE_REPEAT;
		cutBy = player.getUUID();
		cutLast = now;
		if (cutWork % (USE_REPEAT * 2) == 0) {
			level.playSound(null, getX(), getY(), getZ(), isMachine() ? SoundEvents.CHAIN_HIT : SoundEvents.AXE_STRIP.value(), SoundSource.NEUTRAL,
				0.4F, 1.2F + random.nextFloat() * 0.3F);
		}
		Component name = Component.translatable("message.jaymoskitchen.corpse.part." + partKey(part));
		if (cutWork < CUT_TICKS) {
			if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
				HudBars.hold(sp, "butcher", cutWork / (float) CUT_TICKS, HudBars.RED, Component.translatable("bar.jaymoskitchen.cutting_off", name), true);
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		cutWork = 0;
		if (part == cutPart) {
			cutPart = 0;
			cutPartBy = null;
		}
		tool.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		if (part == PART_REACTOR) {
			cutReactor(level, player);
		} else {
			shed(level, part, player, false);
		}
		jolt(true);
		play(level, isMachine() ? SoundEvents.IRON_GOLEM_DAMAGE : SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F);
		if (looting != null) {
			looting.reload();
		}
		syncTap();
		return InteractionResult.SUCCESS_SERVER;
	}

	private static java.util.function.@Nullable BiConsumer<Entity, Object[]> onPart;

	public static void setOnPart(java.util.function.BiConsumer<Entity, Object[]> hook) {
		onPart = hook;
	}

	/**
	 * Andy: "same with zombies, they are decaying and dead": the long dead (a zombie's body, a skeleton's), built like a
	 * person. Lifted, it doesn't come up whole: a limb comes away. Struck, it comes apart easily. So do the other long
	 * dead a data pack names ({@link Corpses#COMES_APART}).
	 */
	public boolean comesApart() {
		if (isPlayerCorpse() || rig().shape != RagdollRig.Shape.HUMANOID) {
			return false;
		}
		if (kind == CorpseKind.ZOMBIE || kind == CorpseKind.SKELETON) {
			return true;
		}
		EntityType<?> type = sourceType();
		return type != null && type.builtInRegistryHolder().is(Corpses.COMES_APART);
	}

	/** Where {@code part} is on the body as it lies. */
	private Vec3 partPosition(int part) {
		RagdollBody body = ragdoll == null ? null : ragdoll.body;
		if (body == null || body.rig.shape != RagdollRig.Shape.HUMANOID) {
			return position().add(0.0, 0.2, 0.0);
		}
		int point = switch (part) {
			case PART_HEAD -> RagdollRig.HEAD;
			case PART_RIGHT_ARM -> RagdollRig.R_HAND;
			case PART_LEFT_ARM -> RagdollRig.L_HAND;
			case PART_RIGHT_LEG -> RagdollRig.R_FOOT;
			default -> RagdollRig.L_FOOT;
		};
		return new Vec3(body.x[point], body.y[point], body.z[point]);
	}

	/** A blast at least this hard (damage) takes a skeleton apart; a blunt blow at least this hard does too. */
	static final float APART_BLAST = 3.0F, APART_CRUSHING = 8.0F;

	/** A crushing blow: a mace's smash, or a hard enough blow with a blunt weapon (a mace, a hammer, a club...). */
	static boolean crushingBlow(DamageSource source, float damage) {
		if (source.is(net.minecraft.world.damagesource.DamageTypes.MACE_SMASH)) {
			return true;
		}
		ItemStack weapon = source.getWeaponItem();
		return damage >= APART_CRUSHING && weapon != null && com.jaymoskitchen.pw.core.Fractures.blunt(weapon);
	}

	/**
	 * A skeleton comes apart (Ragdoll Deaths' skeleton breaking, Frostfleee, MIT): its skull and each limb it still has
	 * come off as loose parts you can pick up, its ribcage and spine are thrown out with them along {@code away}, its bones
	 * and what it carried drop, and the body is gone.
	 */
	void comeApart(ServerLevel level, Vec3 away, double speed) {
		while (losePart(level, ALL_PARTS, null, false)) {
			// (each limb and the skull, one by one)
		}
		Gibs.boneScatter(this, level, away, speed);
		if (bones > 0) {
			spawnAtLocation(level, new ItemStack(Items.BONE, bones), 0.2F);
		}
		dropLoot(level);
		discard();
	}

	/**
	 * One of the parts in {@code among} it still has comes off (picked at random). False when it has none of them left
	 * (or isn't a body with such parts).
	 */
	public boolean losePart(ServerLevel level, int among, @Nullable Entity by, boolean toHand) {
		if (rig().shape != RagdollRig.Shape.HUMANOID) {
			return false;
		}
		int left = among & ALL_PARTS & ~missing();
		if (left == 0) {
			return false;
		}
		int skip = random.nextInt(Integer.bitCount(left));
		int part = Integer.lowestOneBit(left);
		for (; skip > 0; skip--) {
			left &= ~part;
			part = Integer.lowestOneBit(left);
		}
		shed(level, part, by, toHand);
		jolt(true);
		play(level, kind == CorpseKind.SKELETON ? SoundEvents.SKELETON_HURT : SoundEvents.ZOMBIE_HURT, 0.6F);
		return true;
	}

	/** {@code part} is off it: no longer drawn on the body, and lying loose (or in {@code by}'s hand). */
	private void shed(ServerLevel level, int part, @Nullable Entity by, boolean toHand) {
		Vec3 at = partPosition(part);
		setMissing(missing() | part);
		dropHeld(level, part, at);
		dropWorn(level, part, at);
		java.util.function.BiConsumer<Entity, Object[]> hook = onPart;
		if (hook != null) {
			try {
				hook.accept(this, new Object[] {part, at, by, toHand, dressed(), wear()});
				return;
			} catch (RuntimeException | LinkageError e) {
				com.jaymoskitchen.JaymosKitchen.LOGGER.warn("A corpse-part hook failed: {}", e.toString());
			}
		}
		ItemStack scrap = kind == CorpseKind.SKELETON ? new ItemStack(Items.BONE) : kind == CorpseKind.ZOMBIE ? new ItemStack(Items.ROTTEN_FLESH) : ItemStack.EMPTY;
		if (!scrap.isEmpty()) {
			level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y + 0.1, at.z, scrap));
		}
	}

	/**
	 * An arm come off lets go of what its hand held (the main hand is the right, unless the mob was left-handed): it falls
	 * loose at the hand, worn as gear taken off a body is, rather than hanging in the air where the hand was.
	 */
	/**
	 * Andy: "as long as the torso is there, the loot should be as well, the leggings and arm harness armor should be
	 * ripped off as limbs go". What a player's body wore on a part it no longer has comes off and falls there: the helmet
	 * with the head, the boots with a leg and the leggings with both (as Jaymo's Powers takes them off the living), and
	 * each handed-over piece (Kingdoms' arm, leg and head harness, a ring or bracelet...) with the part it's worn on. The
	 * rest stays on the torso.
	 */
	void tearOff(ServerLevel level) {
		if (!isPlayerCorpse()) {
			return;
		}
		int missing = missing();
		if ((missing & PART_HEAD) != 0) {
			tearOff(level, 39, PART_HEAD);
		}
		int legs = missing & (PART_RIGHT_LEG | PART_LEFT_LEG);
		if (legs != 0) {
			tearOff(level, 36, Integer.lowestOneBit(legs));
		}
		if (legs == (PART_RIGHT_LEG | PART_LEFT_LEG)) {
			tearOff(level, 37, PART_LEFT_LEG);
		}
		for (int i = 0; i < EXTRA_SLOTS; i++) {
			int lost = extraParts[i] & missing;
			if (lost != 0) {
				tearOff(level, INVENTORY_SLOTS + i, Integer.lowestOneBit(lost));
			}
		}
	}

	/** The thing in a player's body's {@code slot} ({@link #hotbar}) falls where {@code part} was. */
	private void tearOff(ServerLevel level, int slot, int part) {
		ItemStack stack = hotbar.get(slot);
		if (stack.isEmpty()) {
			return;
		}
		hotbar.set(slot, ItemStack.EMPTY);
		Vec3 at = partPosition(part);
		level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y + 0.1, at.z, stack));
	}

	private void dropHeld(ServerLevel level, int part, Vec3 at) {
		if (part != PART_RIGHT_ARM && part != PART_LEFT_ARM) {
			return;
		}
		CompoundTag tag = parse(look());
		if (tag == null) {
			return;
		}
		String slot = (part == PART_RIGHT_ARM) != tag.getBooleanOr("LeftHanded", false) ? "mainhand" : "offhand";
		dropGear(level, tag, slot, at);
	}

	/**
	 * What a (mob's) body wore on a part it has lost falls where the part was, whole: the helmet with the head, the boots with
	 * the first leg and the leggings with the second. It is never lost with the part (only lava takes it).
	 */
	private void dropWorn(ServerLevel level, int part, Vec3 at) {
		if (isPlayerCorpse()) {
			return;
		}
		CompoundTag tag = parse(look());
		if (tag == null) {
			return;
		}
		// gear attached to the body (see setAttachedGear) comes away with the part it's on, and only that part
		boolean[] attached = new boolean[4];
		for (int i = 0; i < 4; i++) {
			int on = attachedParts(gearIn(tag, GEAR[i]));
			attached[i] = on >= 0;
			if (on > 0 && (on & part) != 0) {
				dropGear(level, tag, GEAR[i], at);
				tag = parse(look());
				if (tag == null) {
					return;
				}
			}
		}
		if (part == PART_HEAD) {
			if (!attached[0]) {
				dropGear(level, tag, "head", at);
			}
		} else if (part == PART_RIGHT_LEG || part == PART_LEFT_LEG) {
			if (!attached[3]) {
				dropGear(level, tag, "feet", at);
				tag = parse(look());
			}
			if (tag != null && !attached[2] && (missing() & (PART_RIGHT_LEG | PART_LEFT_LEG)) == (PART_RIGHT_LEG | PART_LEFT_LEG)) {
				dropGear(level, tag, "legs", at);
			}
		}
	}

	/** What's worn or held in {@code slot} of {@code tag} (its look) comes off the body and falls at {@code at}. */
	private void dropGear(ServerLevel level, CompoundTag tag, String slot, Vec3 at) {
		CompoundTag gear = tag.getCompoundOrEmpty("equipment");
		if (!gear.contains(slot)) {
			return;
		}
		ItemStack stack = ItemStack.CODEC.parse(registryAccess().createSerializationContext(NbtOps.INSTANCE), gear.get(slot))
			.result().orElse(ItemStack.EMPTY);
		if (!stack.isEmpty() && stack.isDamageableItem() && !preserved(tag, slot) && !gearWorn) {
			wear(stack, kind == CorpseKind.SKELETON && slot.equals("mainhand"));
		}
		gear.remove(slot);
		if (gear.isEmpty()) {
			tag.remove("equipment");
		} else {
			tag.put("equipment", gear);
		}
		this.entityData.set(LOOK, tag.toString());
		if (!stack.isEmpty()) {
			net.minecraft.world.entity.item.ItemEntity dropped = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y + 0.1, at.z, stack);
			level.addFreshEntity(dropped);
		}
	}

	/**
	 * Andy: "skeletons should actually always fall to pieces on death, retaining maybe the central torso and legs if not
	 * otherwise knocked off". A skeleton's body as it drops: the skull and both arms come loose; the ribs and legs stay
	 * together. Called before the body is in the world.
	 */
	/** A skeleton's bones come apart where it lies: what's left of its limbs and skull come loose, and loose bones scatter. */
	private void collapse(ServerLevel level) {
		collapsed = true;
		boolean came = false;
		for (int part : new int[] {PART_RIGHT_LEG, PART_LEFT_LEG, PART_RIGHT_ARM, PART_LEFT_ARM, PART_HEAD}) {
			if ((missing() & part) == 0) {
				shed(level, part, null, false);
				came = true;
			}
		}
		if (came) {
			play(level, SoundEvents.SKELETON_HURT, 0.6F);
			Gibs.looseBones(level, position().add(0.0, 0.2, 0.0), getBbWidth());
		}
	}

	/**
	 * Andy: "hits to these corpses on the ground should further dismember". A blow on a body lying dead may knock a part
	 * off it: easily off bare bones, readily off the rotten, and off a fresh body only under a blade. Never a player's.
	 */
	private void knockApart(ServerLevel level, DamageSource source, float damage) {
		if (damage < 1.0F || kind == CorpseKind.PLAYER || kind == CorpseKind.FISH || isPlayerCorpse() || isMachine() || isPassenger()
			|| rig().shape != RagdollRig.Shape.HUMANOID) {
			return;
		}
		float chance;
		if (comesApart()) {
			if (kind == CorpseKind.SKELETON) {
				// bones take harder blows and more hits to crack loose
				if (damage < APART_BONE_MIN_DAMAGE) {
					return;
				}
				chance = Math.min(APART_BONE_MOST, APART_BONE * (damage - APART_BONE_MIN_DAMAGE + 1.0F));
			} else {
				chance = Math.min(APART_MOST, APART_ROTTEN * damage);
			}
		} else {
			EntityType<?> type = sourceType();
			ItemStack weapon = source.getWeaponItem();
			// only what Jaymo's Powers says can lose parts alive (its tag, by name: nothing without that mod)
			if (type == null || !type.builtInRegistryHolder().is(DISMEMBERABLE) || weapon == null || !(weapon.is(net.minecraft.tags.ItemTags.SWORDS) || weapon.is(net.minecraft.tags.ItemTags.AXES))) {
				return;
			}
			chance = Math.min(APART_MOST, APART_FRESH * damage);
		}
		if (random.nextFloat() < chance) {
			losePart(level, ALL_PARTS, source.getEntity(), false);
		}
	}

	/** (0.5.17) Told of each blow or arrow that lands on a fleshy body; see {@link #addOnHit}. */
	private static final List<java.util.function.BiConsumer<Entity, java.util.Map.Entry<DamageSource, Float>>> ON_HIT = new ArrayList<>();

	/**
	 * (0.5.17) Jaymo's Powers: told of every blow or arrow that lands on a body that still has flesh on it (not a
	 * skeleton's, an iron one or one on fire), with the blow and its damage, so hitting the dead splatters their blood.
	 * Plain Java types, so it can be reached by reflection from a mod built against an older Kitchen.
	 */
	public static void addOnHit(java.util.function.BiConsumer<Entity, java.util.Map.Entry<DamageSource, Float>> hook) {
		ON_HIT.add(hook);
	}

	private void hit(DamageSource source, float damage) {
		if (ON_HIT.isEmpty() || damage <= 0.0F || kind == CorpseKind.SKELETON || isMachine() || isOnFire()) {
			return;
		}
		java.util.Map.Entry<DamageSource, Float> blow = java.util.Map.entry(source, damage);
		for (var hook : ON_HIT) {
			try {
				hook.accept(this, blow);
			} catch (RuntimeException e) {
				com.jaymoskitchen.JaymosKitchen.LOGGER.warn("A corpse-hit hook failed: {}", e.toString());
			}
		}
	}

	/** (0.5.1) Knocks the body from a melee blow or a projectile: at the part nearest the attacker, along their look or the arrow's flight. */
	private void smack(DamageSource source, float damage) {
		if (ragdoll == null || isPassenger()) {
			return;
		}
		Entity direct = source.getDirectEntity();
		Entity attacker = source.getEntity();
		Entity from = direct != null ? direct : attacker;
		if (from == null) {
			return;
		}
		Vec3 at = direct != null && direct != attacker ? direct.position() : from.getEyePosition();
		Vec3 push = direct instanceof net.minecraft.world.entity.projectile.Projectile && direct != attacker
			? direct.getDeltaMovement() : from.getViewVector(1.0F);
		ragdoll.smack(at, push, Math.min(SMACK_MAX, SMACK_BASE + damage * SMACK_PER_DAMAGE));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.entityData.set(LOOK, input.getStringOr("Look", ""));
		this.kind = CorpseKind.byName(input.getStringOr("Kind", CorpseKind.OTHER.name()));
		if (this.kind == CorpseKind.FISH && Corpses.isBird(sourceType())) {
			// a small bird's body saved while it still counted as a critter
			this.kind = CorpseKind.ANIMAL;
		}
		this.loot = new ArrayList<>(input.read("Loot", ItemStack.CODEC.listOf()).orElse(List.of()));
		this.bones = input.getIntOr("Bones", 0);
		this.boneTugs = input.getIntOr("BoneTugs", 0);
		this.searched = input.getBooleanOr("Searched", false);
		this.gearWorn = input.getBooleanOr("GearWorn", false);
		this.chops = input.getIntOr("Chops", 0);
		this.burnTicks = input.getIntOr("Burned", 0);
		this.entityData.set(BURNED_OFF, input.getIntOr("BurnedOff", 0));
		this.age = input.getIntOr("Age", 0);
		this.entityData.set(OWNER, input.getStringOr("Owner", ""));
		this.entityData.set(OWNER_NAME, input.getStringOr("OwnerName", ""));
		this.entityData.set(LOOK_TAGS, input.getStringOr("LookTags", ""));
		this.slim = input.getBooleanOr("Slim", false);
		List<ItemStack> savedHotbar = input.read("Hotbar", ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
		for (int i = 0; i < this.hotbar.size(); i++) {
			this.hotbar.set(i, i < savedHotbar.size() ? savedHotbar.get(i) : ItemStack.EMPTY);
		}
		this.selected = input.getIntOr("Selected", 0);
		int[] savedParts = input.getIntArray("ExtraParts").orElse(new int[0]);
		for (int i = 0; i < EXTRA_SLOTS; i++) {
			this.extraParts[i] = i < savedParts.length ? savedParts[i] : 0;
		}
		this.killer = input.getStringOr("Killer", "");
		this.killedByPlayer = input.getBooleanOr("KilledByPlayer", false);
		this.bites = input.getIntOr("Bites", 0);
		this.entityData.set(MISSING, input.getIntOr("Missing", 0));
		// (0.5.1) its ragdoll: the rig it was built for and where its points lay (saves without them lie down from the pose seed)
		this.entityData.set(ROLLS, input.getIntOr("Rolls", 0));
		this.rigShape = input.getIntOr("RigShape", -1);
		this.rigWidth = input.getFloatOr("RigW", 0.0F);
		this.rigHeight = input.getFloatOr("RigH", 0.0F);
		this.rigMeasure = input.getString("RigMeasure").orElse(null);
		this.rigCache = null;
		List<Float> points = input.read("Points", Codec.FLOAT.listOf()).orElse(List.of());
		int propped = input.getIntOr("Propped", -1);
		this.savedPropped = propped >= 0 ? Direction.from2DDataValue(propped) : null;
		if (!points.isEmpty()) {
			this.savedPoints = new float[points.size()];
			for (int i = 0; i < savedPoints.length; i++) {
				this.savedPoints[i] = points.get(i);
			}
		}
		// whatever held it up (a gravity power) is gone after a reload
		setNoGravity(false);
		// (0.4.48) slung over a horse: found again by the horse's id once it's about (tickSlung)
		this.slungHorse = input.getString("SlungOn").map(s -> {
			try {
				return java.util.UUID.fromString(s);
			} catch (IllegalArgumentException e) {
				return null;
			}
		}).orElse(null);
		if (this.slungHorse != null) {
			setNoGravity(true);
		}
		this.entityData.set(PINNED, input.getIntOr("Pinned", -1));
		setHook(input.getLong("Hook").map(BlockPos::of).orElse(null));
		this.entityData.set(WEAR, input.getIntOr("Wear", 0));
		this.entityData.set(ROT, input.getIntOr("Rot", NO_SWELL));
		this.collapsed = input.getBooleanOr("Collapsed", false);
		this.knocks = input.getIntOr("Knocks", 0);
		this.riseAt = input.getIntOr("RiseAt", 0);
		this.lavaBurn = input.getBooleanOr("LavaBurn", false);
		setBurnShrink(ashen() ? 1.0F : Decay.shrink(Mth.clamp(burnTicks / (float) burnEnd(), 0.0F, 1.0F)));
		this.strung = input.getLong("Strung").map(BlockPos::of).orElse(null);
		this.hangSide = input.getDoubleOr("StrungSide", 0.0);
		if (strung != null) {
			this.entityData.set(HOOKED, true);
		}
		this.butcherStage = input.getIntOr("ButcherStage", 0);
		this.bleedTotal = input.getIntOr("BleedTotal", 0);
		this.bleedLeft = input.getIntOr("BleedLeft", 0);
		this.bloodPoured = input.getIntOr("BloodPoured", 0);
		this.spilt = input.getIntOr("Spilt", 0);
		this.skinStrokes = input.getIntOr("SkinStrokes", 0);
		this.gutted = input.getBooleanOr("Gutted", false);
		this.gutStrokes = input.getIntOr("GutStrokes", 0);
		this.yielded = input.getBooleanOr("Yielded", false);
		this.entityData.set(DRESSED, input.getIntOr("Dressed", 0));
		this.death = input.getStringOr("Death", CleanKill.CLEAN);
		syncKill();
		this.spoiled = new ArrayList<>(input.read("Spoiled", ItemStack.CODEC.listOf()).orElse(List.of()));
		this.entityData.set(ARROWS, input.getIntOr("Arrows", 0));
		this.arrowItems = new ArrayList<>(input.read("ArrowItems", ItemStack.CODEC.listOf()).orElse(List.of()));
		if (pinned() >= 0) {
			setNoGravity(true);
		}
		refreshDimensions();
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putString("Look", look());
		output.putString("Kind", kind.name());
		// (a stack taken out in the loot screen leaves an empty one in the list until it's closed: never saved)
		output.store("Loot", ItemStack.CODEC.listOf(), loot.stream().filter(stack -> !stack.isEmpty()).toList());
		output.putInt("Bones", bones);
		if (boneTugs > 0) {
			output.putInt("BoneTugs", boneTugs);
		}
		output.putBoolean("Searched", searched);
		output.putBoolean("GearWorn", gearWorn);
		output.putInt("Chops", chops);
		output.putInt("Burned", burnTicks);
		output.putInt("BurnedOff", burnedOff());
		output.putInt("Age", age);
		output.putString("Owner", ownerId());
		output.putString("OwnerName", ownerName());
		output.putString("LookTags", this.entityData.get(LOOK_TAGS));
		output.store("Hotbar", ItemStack.OPTIONAL_CODEC.listOf(), hotbar);
		output.putInt("Selected", selected);
		output.putIntArray("ExtraParts", extraParts);
		output.putString("Killer", killer);
		output.putBoolean("KilledByPlayer", killedByPlayer);
		if (!death.isEmpty()) {
			output.putString("Death", death);
			output.store("Spoiled", ItemStack.CODEC.listOf(), spoiled);
		}
		output.putInt("Bites", bites);
		output.putBoolean("Slim", slim);
		output.putInt("Missing", missing());
		if (rolls() != 0) {
			output.putInt("Rolls", rolls());
		}
		if (rigShape >= 0) {
			output.putInt("RigShape", rigShape);
			output.putFloat("RigW", rigWidth);
			output.putFloat("RigH", rigHeight);
			if (rigMeasure != null) {
				output.putString("RigMeasure", rigMeasure);
			}
		}
		if (ragdoll != null) {
			float[] relative = ragdoll.body.relative(getX(), getY(), getZ());
			List<Float> points = new ArrayList<>(relative.length);
			for (float value : relative) {
				points.add(value);
			}
			output.store("Points", Codec.FLOAT.listOf(), points);
			Direction propped = ragdoll.propped();
			if (propped != null) {
				output.putInt("Propped", propped.get2DDataValue());
			}
		}
		if (this.slungHorse != null) {
			output.putString("SlungOn", this.slungHorse.toString());
		}
		if (pinned() >= 0) {
			output.putInt("Pinned", pinned());
		}
		if (hook != null) {
			output.putLong("Hook", hook.asLong());
		}
		output.putInt("Wear", wear());
		output.putInt("Rot", this.entityData.get(ROT));
		output.putBoolean("Collapsed", collapsed);
		output.putInt("Knocks", knocks);
		if (riseAt > 0) {
			output.putInt("RiseAt", riseAt);
		}
		output.putBoolean("LavaBurn", lavaBurn);
		if (strung != null) {
			output.putLong("Strung", strung.asLong());
			output.putDouble("StrungSide", hangSide);
		}
		if (butcherStage != 0 || gutStrokes != 0 || yielded || dressed() != 0) {
			output.putInt("GutStrokes", gutStrokes);
			output.putBoolean("Yielded", yielded);
			output.putInt("ButcherStage", butcherStage);
			output.putInt("BleedTotal", bleedTotal);
			output.putInt("BleedLeft", bleedLeft);
			output.putInt("BloodPoured", bloodPoured);
			output.putInt("Spilt", spilt);
			output.putInt("SkinStrokes", skinStrokes);
			output.putBoolean("Gutted", gutted);
			output.putInt("Dressed", dressed());
		}
		if (arrows() != 0) {
			output.putInt("Arrows", arrows());
		}
		if (!arrowItems.isEmpty()) {
			output.store("ArrowItems", ItemStack.CODEC.listOf(), arrowItems);
		}
	}
}
