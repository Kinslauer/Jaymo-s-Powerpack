package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.DownedLie;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.gravity.GravityWeight;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.wind.WindFlight;
import com.jaymospowers.power.wind.WindPower;
import com.jaymospowers.power.zfighter.ZFighterImpact;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Carrying (anyone, any power): sneak + right-click a player or a small animal ({@link #CARRYABLE}, or any baby
 * animal) to pick it up. One at a time, and not with a Kitchen corpse in your arms. While carrying, right-click drops
 * it and sneak + right-click throws it a short way ahead (the same controls as Kitchen's corpses). A carried player
 * gets free with one jump unless they can't act ({@link #canStruggle}); an animal stays until let go.
 * <p>
 * There's no vanilla riding: every tick the carried body is put at the carrier's feet (the server moves animals; a
 * carried player's own client moves them, and every client draws the body in the hold, see {@code CarryPose}). Each
 * pickup rolls a hold ({@link #FIREMAN}, {@link #BRIDAL}; in Wind flight also {@link #SHOULDER}, {@link #BACK}).
 * <p>
 * A Gravity user ({@link GravityWeight}) carries any mob but a boss, with no slowdown; one too big for the arms goes up
 * {@link #OVERHEAD}. A carried mob's AI is on hold ({@code GravityCarriedMobMixin}).
 * <p>
 * A Wind user can also pick up a villager ({@link #VILLAGERS}: vanilla, MCA, Kingdoms folk) while off the ground, in
 * flight or mid-jump, and fly off with them like anything else they carry ({@link #windCarries}). On the ground, sneak +
 * right-click on a villager stays what it was (trades, quests, pickpocketing).
 * <p>
 * A web slinger carries anyone person-sized ({@link #webCarries}: villagers, illagers, witches, piglins, zombies, skeletons, and
 * players as ever) held at the side ({@link #SHOULDER}) through every swing, leap and landing, and takes a villager with a
 * click as it sweeps by in the air ({@link #webSnatches}). Right-click puts them down, sneak + right-click throws them, as ever.
 * <p>
 * Single blocks can be carried too, held in front in both arms ({@link #BLOCK}, see {@link CarryBlock}).
 * <p>
 * So can a severed head or limb ({@link SeveredPart}), dangling from one hand ({@link #PART}): a right-click on it takes
 * it at once ({@link #takesParts}), through grass and the like too, the same controls to drop or throw it.
 * <p>
 * (0.14.1) And anyone downed ({@link Downed}), whatever they are. A downed player can't pick anything up, nor struggle free.
 * <p>
 * (0.17.7) Andy: "Picking players and mobs up is too sensitive, and players should not be able to pick up horses and
 * cows". A pick-up is a deliberate lift now: sneak + <i>hold</i> right-click for {@link #LIFT_TICKS} (a bar fills); let go
 * sooner, or look away, and nothing happens. Only a severed part and a Wind user's grab in the air stay a click. Holding
 * plain right-click on someone downed is the revive ({@link Downed}), and holding left-click executes them
 * ({@code Finishers}), so none of the three can be mistaken for another. Nobody lifts a big animal or anything bigger than a
 * person by hand ({@link #tooBig}): a downed horse or cow stays where it lies (Gravity still can). (Andy, 2026-11-20) Someone
 * downed is taken hold of with a plain hold of use instead ({@link #liftDowned}, from {@link Downed}): dragged, then lifted
 * from the drag with sneak + right-click. Sneak + a hold on them is the revive.
 * <p>
 * (0.19.55) Andy: "the user dragging a player grabs them by the shoulder, while the legs ragdoll and drag along" (Death
 * Engine's drag as the idea, rebuilt). Held use on someone downed ({@link #draggable}) now takes them by the
 * shoulder and drags them along the ground behind you ({@link #DRAG}), whatever armour they wear; their body follows your
 * hand on its own path ({@link #dragStep}), and they smear their blood along it ({@code BloodSmears}). (Andy, 2026-12-04)
 * Taking hold is right-click held {@link #DRAG_HOLD_TICKS}; dragging, right-click heaves them a little way ahead by their
 * weight ({@link #heave}), sneak + right-click hoists them up into your arms in one click (a carry's hold, if their armour
 * isn't too heavy: otherwise a piece comes off first, as a lift's would), and left click lets go where they lie.
 * <p>
 * Andy (2026-11-27, a freed prisoner set down by a stray click and then dragged downhill till he died): "you should be able
 * to carry prisoners and anyone willing, and you shouldnt be able to drop them". Anyone willing ({@link #WILLING_CHECKS}:
 * Kingdoms' freed captives and followers) is lifted as a player is. A person in your arms ({@link #keptSafe}) is set down
 * only with a held right-click on the ground ({@link #SET_DOWN_TICKS}), comes along when you're moved some other way
 * ({@link #bringAlong}), is laid down gently when you can't hold them any more, and takes no harm from the ground while
 * carried, dragged, slung or settling ({@link #sheltered}); a downed mob's bleeding out holds while it's held ({@code Downed}).
 */
public final class Carry {
	/** The holds: over one shoulder, across both arms, held up by the shoulder at your side, slung over your back. */
	public static final int FIREMAN = 0, BRIDAL = 1, SHOULDER = 2, BACK = 3;
	/** Gravity only: a big mob held up above the head, weightless. Never rolled; kept through take-off and landing. */
	public static final int OVERHEAD = 4;
	/** A block ({@link CarryBlock}) held in both arms in front. Never rolled, and kept through take-off and landing. */
	public static final int BLOCK = 5;
	/** A severed head or limb ({@link SeveredPart}) dangling from the right hand. Never rolled, kept in flight. */
	public static final int PART = 6;
	/** (0.19.55) Someone downed, taken by the shoulder and dragged along the ground behind. Never rolled. */
	public static final int DRAG = 7;
	/**
	 * (0.19.55) The drag: the grip (the dragged one's shoulders) this far to the carrier's right and behind their feet
	 * (blocks), held on this much slack; their hips trail the shoulders this far behind along the path. The carrier walks
	 * this much slower (share of their speed).
	 */
	public static final double DRAG_GRIP_SIDE = 0.3, DRAG_GRIP_BACK = 0.55, DRAG_SLACK = 0.12, DRAG_BODY = 0.8;
	static final double DRAG_WEIGHT = 0.3;
	/** Dragged body volume over dragger volume at or below which dragging adds no movement penalty. */
	public static final double DRAG_FREE_RATIO = 1.1;
	/** Each multiple of this over {@link #DRAG_FREE_RATIO} adds {@link #DRAG_WEIGHT_PER_LEVEL}, eased by brawn. */
	public static final double DRAG_RATIO_STEP = 1.5, DRAG_WEIGHT_PER_LEVEL = 0.15, DRAG_BRAWN_RELIEF = 0.15, DRAG_WEIGHT_MAX = 0.75;
	static final double MIN_BODY_VOLUME = 0.05;
	static final float DRAG_SCALE_PER_BRAWN = 0.5F;
	static final int DRAG_WEIGHT_REFRESH_TICKS = 20;
	/** (0.15.114) A severed part lying in a body is found this far past reach (blocks), its box grown this much to aim at. */
	static final double PART_REACH_SLACK = 0.5, PART_PICK_INFLATE = 0.22;
	/** On foot only the first two are rolled; in flight any of the four. */
	public static final int FOOT_HOLDS = 2, FLIGHT_HOLDS = 4;
	/** Weight: the carrier walks this much slower (share of their speed) with a person, or with a small animal. */
	static final double PLAYER_WEIGHT = 0.15, ANIMAL_WEIGHT = 0.05, BLOCK_WEIGHT = 0.12;
	/** A Wind user flying with someone: top speed × {@code FLIGHT_SPEED}, flight hunger × {@code FLIGHT_HUNGER}. */
	public static final double FLIGHT_SPEED = 0.8;
	public static final float FLIGHT_HUNGER = 1.3F;
	/** Further apart than this (blocks, plus {@code LEASH_PER_SPEED} per block/tick the carrier moves) and it ends. */
	static final double LEASH = 4.0, LEASH_PER_SPEED = 6.0;
	/** The carrier moving this far in one tick has been teleported: the carry ends. */
	static final double TELEPORT_JUMP = 8.0;
	/** A thrown body ragdolls this long (ticks). */
	public static final int THROWN_TICKS = 20;
	/** After any release, a player's movement isn't checked for this long (ticks), so they aren't kicked for it. */
	static final int RELEASE_GRACE_TICKS = 40;
	/** (0.17.7) How long sneak + use is held on someone to lift them (ticks), and the gap between use's repeats (every 4 ticks) that still counts as held. */
	public static final int LIFT_TICKS = 12, LIFT_GRACE = 8;
	/**
	 * Andy (2026-12-04): "a [right] click hold for .8s starts the drag, the bar should reflect that much quicker speed". How
	 * long (ticks) right-click is held, standing, on someone downed to take them by the shoulder ({@code Downed}): the bar
	 * fills evenly from the press and is full the moment they're taken hold of.
	 */
	public static final int DRAG_HOLD_TICKS = 16;
	/**
	 * Andy (2026-11-20): "throwing needs to be more deliberate, i revived then instantly tossed her, no struggle to pickup at
	 * all". Lifting a person (anyone but a small animal, a part or a block) off their feet takes this long a hold instead of
	 * {@link #LIFT_TICKS} (ticks).
	 */
	public static final int PERSON_LIFT_TICKS = 40;
	/**
	 * And a throw is a wind-up: sneak + right-click <i>held</i> this long (ticks), and only once they've been in your arms
	 * {@link #THROW_READY} (the wind-up's bar starts from then). Heaving someone dragged up into your arms is the same held
	 * sneak + right-click, for {@link #HOIST_TICKS}. Let go sooner and nothing happens. Use repeats every 4 ticks while
	 * held; a gap past {@link #WIND_UP_GRACE} is a let-go.
	 */
	public static final int THROW_TICKS = 20, THROW_READY = 20, HOIST_TICKS = 30, WIND_UP_GRACE = 8;
	/**
	 * Andy (2026-12-01: "i need to condense some actions"): a throw from your hands is one input everywhere, sneak + right
	 * click held and let go (the grapple's, Kitchen's corpses'). Held less than this (ticks) it's no throw; from there to
	 * {@link #THROW_TICKS} it goes from this share of a full throw's speed to all of it.
	 */
	public static final int THROW_MIN_TICKS = 5;
	static final double THROW_MIN_SHARE = 0.45;
	/**
	 * Andy (2026-11-27, a freed prisoner set down by a stray click, then dragged downhill till he died): "you should be able
	 * to carry prisoners and anyone willing, and you shouldnt be able to drop them". A person in your arms ({@link #keptSafe})
	 * is set down with plain right-click <i>held</i> this long (ticks), never with a click, and only with your feet on the
	 * ground (or in water): laid down in front of you, not dropped.
	 */
	public static final int SET_DOWN_TICKS = 20;
	/**
	 * A person set down, slung off or let go never takes harm from the fall that follows or from the ground they come to
	 * rest in, till they've lain on the ground this long (ticks), or at most {@link #SETTLE_MOST} after.
	 */
	static final int SETTLE_TICKS = 4, SETTLE_MOST = 600;
	/** A dragged body is raised this much at a time (blocks), up to {@link #DRAG_CLIMB}, to lie on the ground it's pulled over rather than in it. */
	static final double DRAG_CLIMB_STEP = 0.25, DRAG_CLIMB = 1.5;
	/** (0.17.7) How far past reach they may slip while the lift fills (blocks). */
	static final double LIFT_SLACK = 0.5;
	/**
	 * (0.17.18) Andy: "you can lift players from way too far away. make it within 1 block". The most open air between your
	 * body and theirs (hitbox to hitbox, blocks) for a lift to start; it may grow by {@link #LIFT_SLACK} while the bar fills.
	 */
	static final double LIFT_GAP = 1.0;
	/** (0.17.7) Anything wider or taller than this standing (blocks) is too big to lift by hand: a person fits, a horse or an ogre doesn't. */
	static final float MAX_LIFT_WIDTH = 1.0F, MAX_LIFT_HEIGHT = 2.2F;
	/**
	 * (0.18.84) Armour + toughness points a body may wear and still be lifted by anyone (leather 7, gold 11, chain 12; iron
	 * 15, diamond 28, netherite 32), and how many more each point of brawn lifts.
	 */
	public static final int FREE_ARMOUR = 12, ARMOUR_PER_BRAWN = 6;
	/** After being let go, how long before the same one can be picked up again (ticks). */
	static final int REGRAB_TICKS = 20;
	/** The same for a severed part: long enough that the click that dropped it doesn't take it again, and a held one never does. */
	static final int PART_REGRAB_TICKS = 6;
	/** A severed part is clicked through what can't be bumped into, and this far into what can (blocks). */
	static final double PART_THROUGH = 0.15;
	/** Let go: a drop carries on with the carrier's momentum, nudged ahead (b/t); a throw, see {@link #THROW_SPEED}. */
	static final double DROP_AHEAD = 0.12, DROP_UP = 0.08;
	/** (0.19.62) How far a carried head reaches a wall to be mounted on it, and how far out from the face it hangs. */
	static final double TROPHY_REACH = 3.0, TROPHY_OFF_WALL = 0.18;
	/** Jaymo's Kitchen's head mount (a plaque for a trophy head), by name so Kitchen isn't needed. */
	private static final net.minecraft.resources.Identifier HEAD_MOUNT = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "head_mount");
	/** One jump frees a carried player: they spring off up and back (b/t). */
	static final double ESCAPE_UP = 0.42, ESCAPE_BACK = 0.3;
	/** A struggle that can't work (stunned, say) can't be retried for this long (ticks). */
	static final int STRUGGLE_COOLDOWN = 10;
	/** Below this jump strength (webbed down, say) you can't jump free. */
	static final double MIN_JUMP = 0.05;
	/**
	 * Where a body is let go, per hold, from the carrier's feet: {right, up, ahead} (blocks). If there's no room
	 * there, it's let go at the carrier's feet instead.
	 */
	private static final double[][] RELEASE_AT = {
		{0.35, 0.5, 0.25},
		{0.0, 0.4, 0.7},
		{0.8, -0.2, 0.0},
		{0.0, 0.3, -0.6},
		{0.0, 1.4, 0.7},
		{0.0, 0.6, 1.25},
		{0.36, 0.5, 0.3},
		{0.0, 0.0, 0.0},
	};
	/** Overhead, it's let go this much further ahead per block of its width, so it clears you. */
	static final double OVERHEAD_RELEASE_PER_WIDTH = 0.5;
	/**
	 * (0.20.103) Andy: "throwing held items and mobs should follow the cursor, if you look high the trajectory is higher,
	 * and smaller things can be flung further w/ higher strength stat". A throw goes along your look (up, level or down) at
	 * {@link #THROW_SPEED} (overhead {@link #HEAVE_SPEED}), with {@link #THROW_LIFT} up so a level throw still arcs; times
	 * its weight's scale ({@link ThrowWeight#throwScale}: a person 1, a cricket or mouse about 3, a cow about half; the
	 * lift by its square root) and how strong you are ({@link #BRAWN_THROW} more per point of brawn, Kitchen's
	 * {@code Hauling}: Strength, size, Might, Packhorse; up to {@link #BRAWN_THROW_MAX} points).
	 */
	static final double THROW_SPEED = 0.55, HEAVE_SPEED = 0.42, THROW_LIFT = 0.14;
	/** Someone with the Solmeri's Gravitas throws this much harder. */
	static final double STRONG_THROW = 1.8;
	public static final double BRAWN_THROW = 0.2;
	public static final int BRAWN_THROW_MAX = 5;
	/**
	 * A thrown player goes limp in Kitchen's ragdoll at once; Kitchen's limp start adds this share of the speed they
	 * already have along the ground (its {@code KNOCK_CARRY}), so the knock sends only the rest.
	 */
	static final double LIMP_CARRY_SHARE = 0.7;
	static final Identifier WEIGHT_ID = JaymosPowers.id("carry_weight");

	/** Small animals anyone can pick up (wolves, cats, chickens...). Babies of any animal count too. */
	public static final TagKey<EntityType<?>> CARRYABLE = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("carryable"));
	/** People a Wind user can carry off (any {@link AbstractVillager} counts too, so MCA's villagers do). */
	public static final TagKey<EntityType<?>> VILLAGERS = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("villagers"));
	/** Wind's villager grab runs before other mods' sneak-use on villagers (quests, pickpockets), but only in the air. */
	private static final Identifier WIND_GRAB_PHASE = JaymosPowers.id("wind_grab");

	/** On a carrier: who they're carrying (entity id) and how. */
	public record Carrying(int target, int hold) {
		public static final StreamCodec<ByteBuf, Carrying> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Carrying::target,
			ByteBufCodecs.VAR_INT, Carrying::hold,
			Carrying::new);
	}

	/** On a carrier (synced to everyone, who draw the hold). Never saved: a relog ends it. */
	public static final AttachmentType<Carrying> CARRYING = AttachmentRegistry.create(JaymosPowers.id("carry_carrying"),
		builder -> builder.syncWith(Carrying.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** On the one being carried: the carrier's entity id (synced to everyone). */
	public static final AttachmentType<Integer> CARRIED_BY = AttachmentRegistry.create(JaymosPowers.id("carry_carried_by"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On a thrown body: when it was thrown (game time); it ragdolls for {@link #THROWN_TICKS}. Synced to everyone. */
	public static final AttachmentType<Long> THROWN = AttachmentRegistry.create(JaymosPowers.id("carry_thrown"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Client → server: the carrier lets go (right-click), or throws ({@code toss}: sneak + right-click). */
	public record Release(boolean toss) implements CustomPacketPayload {
		public static final Type<Release> TYPE = new Type<>(JaymosPowers.id("carry_release"));
		public static final StreamCodec<ByteBuf, Release> CODEC = ByteBufCodecs.BOOL.map(Release::new, Release::toss);

		@Override
		public Type<Release> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: the sneak + right-click held while carrying was let go. A throw goes now, harder the longer it was
	 * held ({@link #THROW_MIN_TICKS} at the least, full at {@link #THROW_TICKS}).
	 */
	public record LetGo() implements CustomPacketPayload {
		public static final Type<LetGo> TYPE = new Type<>(JaymosPowers.id("carry_let_go"));
		public static final StreamCodec<ByteBuf, LetGo> CODEC = StreamCodec.unit(new LetGo());

		@Override
		public Type<LetGo> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server (Andy, 2026-12-04): dragging someone, a tap of left click lets go of them where they lie, now that
	 * right-click heaves them ({@link #letGoDrag}).
	 */
	public record DropDrag() implements CustomPacketPayload {
		public static final Type<DropDrag> TYPE = new Type<>(JaymosPowers.id("carry_drop_drag"));
		public static final StreamCodec<ByteBuf, DropDrag> CODEC = StreamCodec.unit(new DropDrag());

		@Override
		public Type<DropDrag> type() {
			return TYPE;
		}
	}
	/**
	 * Client → server (Andy, 2026-12-18: "carried whole bodies should get the shift right click menu"; his picks): Shift +
	 * right-click with someone in your arms or dragged behind you opens the body menu on them ({@link BodyMenu#openHeld}).
	 */
	public record OpenMenu() implements CustomPacketPayload {
		public static final Type<OpenMenu> TYPE = new Type<>(JaymosPowers.id("carry_open_menu"));
		public static final StreamCodec<ByteBuf, OpenMenu> CODEC = StreamCodec.unit(new OpenMenu());

		@Override
		public Type<OpenMenu> type() {
			return TYPE;
		}
	}


	/** Client → server: a carried player jumps to get free. */
	public record Struggle() implements CustomPacketPayload {
		public static final Type<Struggle> TYPE = new Type<>(JaymosPowers.id("carry_struggle"));
		public static final StreamCodec<ByteBuf, Struggle> CODEC = StreamCodec.unit(new Struggle());

		@Override
		public Type<Struggle> type() {
			return TYPE;
		}
	}

	/**
	 * Server → client: you're now carried by this entity (or -1: you're free). Sent ahead of the release's teleport, so
	 * the client stops holding itself to the carrier before it's put down.
	 */
	public record Self(int carrier) implements CustomPacketPayload {
		public static final Type<Self> TYPE = new Type<>(JaymosPowers.id("carry_self"));
		public static final StreamCodec<ByteBuf, Self> CODEC = ByteBufCodecs.VAR_INT.map(Self::new, Self::carrier);

		@Override
		public Type<Self> type() {
			return TYPE;
		}
	}

	private enum Let {
		/** Set down where it is, no push (the carrier is gone, or they came apart). */
		SET_DOWN,
		/** (0.13.11) A carried block put into the spot the carrier is looking at ({@link Entry#placeAt}). */
		PLACE,
		/** (Andy, 2026-11-27) A person laid down in front of the carrier, gently: no push, no fall's harm ({@link #SETTLING}). */
		LAY,
		DROP,
		THROW,
		ESCAPE,
		/** (Andy, 2026-12-04) Heaved a little way ahead out of a drag ({@link #heave}): no fall's harm, as a person set down. */
		HEAVE
	}

	private static final class Entry {
		final UUID carrier;
		/** (Not final: someone carried is brought along into another world as a new entity, {@link #bringAlong}.) */
		Entity carried;
		int hold;
		boolean flying;
		Vec3 lastCarrierPos;
		/** Only a Gravity user could pick this up: if they stop being one, it's dropped. */
		final boolean gravityOnly;
		/** (0.13.11) Where a carried block is being put ({@link Let#PLACE}). */
		net.minecraft.core.@Nullable BlockPos placeAt;
		/** Where someone downed is being set to sit against a wall ({@link Let#PLACE}, {@link DownedLie#propSpot}). */
		@Nullable Vec3 propAt;
		/** (Andy's picks, 2026-12-18) Where a tap of right-click lays them down: on the block looked at ({@link Let#LAY}), or null for in front. */
		@Nullable Vec3 layAt;
		/** Only a Wind user could pick this up (a villager): if they stop being one, it's dropped. */
		final boolean windOnly;
		/** Only a web slinger could pick this up (a villager, a zombie...): if they stop being one, it's dropped. */
		boolean webOnly;
		/** (0.19.55) Dragging: where the dragged one's shoulders and hips are on the ground (null until the first step). */
		@Nullable Vec3 dragShoulders, dragHips;
		/** Not a player but a mob dragging someone ({@link #npcDrag}); null for a player's carry. */
		@Nullable Mob npc;
		/** When it was taken up or taken hold of (game time): no throw before {@link #THROW_READY} after. */
		long since;
		/** A throw's strength, from how long it was wound up (a share of a full throw's speed). */
		double throwShare = 1.0;
		/** A heave out of a drag ({@link Let#HEAVE}): the speed it goes with (b/t). */
		Vec3 heaveSpeed = Vec3.ZERO;
		/** (Andy 2026-12-16) A child snatched with the F grab ({@link #snatch}): over the shoulder, never thrown, dropped when you're hit. */
		boolean snatched;
		/** Only Grab and Carry could pick this up ({@link #takeUpGripped}): if the carrier can't any more, it's dropped. */
		boolean gripOnly;

		Entry(UUID carrier, Entity carried, int hold, boolean flying, Vec3 at, boolean gravityOnly, boolean windOnly) {
			this.carrier = carrier;
			this.carried = carried;
			this.hold = hold;
			this.flying = flying;
			this.lastCarrierPos = at;
			this.gravityOnly = gravityOnly;
			this.windOnly = windOnly;
		}
	}

	/** Carrier → what they carry. */
	private static final Map<UUID, Entry> CARRIES = new HashMap<>();
	/** Carrier → their throw's (or heave's) wind-up: {when it began, when use last came} (game time). Not saved. */
	private static final Map<UUID, long[]> WIND_UPS = new HashMap<>();
	/** Released players → until when their movement isn't checked (game time). */
	private static final Map<UUID, Long> GRACE = new HashMap<>();
	/** Let go → not before this game time can it be picked up again. Also a failed struggle's cooldown. */
	private static final Map<UUID, Long> REGRAB = new HashMap<>();
	/** Player → when their use last came on a bare-bone limb (game time): one bone a press ({@link SeveredPart#takeBone}). */
	private static final Map<UUID, Long> BONE_PRESSES = new HashMap<>();
	/** When each player last pulled a spine off a head ({@link SeveredPart#pullSpine}): the same hold of right-click takes no more. */
	private static final Map<UUID, Long> SPINE_PULLS = new HashMap<>();
	private static final Map<UUID, Long> STRUGGLE_READY = new HashMap<>();
	/** Who last struggled free of a mob's shoulder, and when ({@link #struggledFreeAt}). */
	private static final Map<UUID, Long> STRUGGLED_FREE = new HashMap<>();

	/**
	 * (0.18.45) Told of every person a player lifts, sets down (dropped, placed or slipped), or throws. Jaymo's Kingdoms adds
	 * one each (by reflection) so a villager carried out of a fight speaks of it and remembers it.
	 */
	public static final List<BiConsumer<ServerPlayer, Entity>> PICKED_UP_LISTENERS = new ArrayList<>(), SET_DOWN_LISTENERS = new ArrayList<>(),
		THROWN_LISTENERS = new ArrayList<>();

	/**
	 * Andy: "when you get to the target you can hogtie them if they are humanoid, and pick them up if you are strong enough".
	 * Asked of every body: whether it is tied hand and foot (Jaymo's Kingdoms' lasso adds one, by reflection). A bound body is
	 * lifted as someone downed is (armour and brawn decide if you're strong enough, {@link #overloaded}), and a bound player
	 * can't jump out of your arms: they fight the ropes instead.
	 */
	public static final List<java.util.function.Predicate<Entity>> BOUND_CHECKS = new ArrayList<>();
	/** (Andy 2026-12-16) Told of every child snatched with the F grab ({@link #snatch}): Kingdoms' cry and crime. */
	public static final List<BiConsumer<ServerPlayer, Entity>> SNATCHED_LISTENERS = new ArrayList<>();

	/**
	 * Andy (2026-11-29, a hogtied player lifted): "you should be able to cut them out, it should activate as soon as you lift
	 * them". Asked first of each beat of plain right-click held while carrying someone in your arms (not dragging): one that
	 * takes it (Jaymo's Kingdoms' lasso cuts a tied body free with a blade, by reflection) does its beat and says true, and
	 * the hold is not a setting down or a drop.
	 */
	public static final List<java.util.function.BiPredicate<ServerPlayer, Entity>> HELD_USES = new ArrayList<>();

	/**
	 * Andy (2026-12-13): "Can you add dragging netted or hogtied standing enemy mobs and players?" Asked of every body:
	 * whether it's caught in a net just now (Jaymo's Kingdoms adds its own nets, by reflection; Rogues' spell net,
	 * {@code rogues:net_trap}, is looked for here). Someone netted on their feet is dragged with a tap of use, as someone
	 * hogtied is ({@link #heldFast}).
	 */
	public static final List<java.util.function.Predicate<Entity>> NETTED_CHECKS = new ArrayList<>();
	/** Rogues' spell net (Warlord and Ranger's Throw Net). */
	private static final Identifier NET_TRAP = Identifier.fromNamespaceAndPath("rogues", "net_trap");
	private static @Nullable Holder<MobEffect> netTrap;
	private static boolean lookedForNetTrap;

	/** Whether {@code entity} is caught in a net just now ({@link #NETTED_CHECKS}, or Rogues' spell net). */
	public static boolean netted(Entity entity) {
		if (!(entity instanceof LivingEntity living)) {
			return false;
		}
		if (!lookedForNetTrap) {
			lookedForNetTrap = true;
			netTrap = BuiltInRegistries.MOB_EFFECT.get(NET_TRAP).map(h -> (Holder<MobEffect>) h).orElse(null);
		}
		if (netTrap != null && living.hasEffect(netTrap)) {
			return true;
		}
		for (java.util.function.Predicate<Entity> check : NETTED_CHECKS) {
			if (check.test(entity)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Andy (2026-12-13): "dragging netted or hogtied standing enemy mobs and players". Held fast on their feet: hogtied
	 * ({@link #bound}) or netted ({@link #netted}), and not downed. A tap of use takes them by the shoulder and drags them
	 * ({@link #dragHeldFast}), and the drag lets go once they're free.
	 */
	public static boolean heldFast(Entity entity) {
		return entity instanceof LivingEntity && !Downed.isDowned(entity) && (bound(entity) || netted(entity));
	}

	/** Whether {@code entity} is tied hand and foot ({@link #BOUND_CHECKS}). */
	public static boolean bound(Entity entity) {
		for (java.util.function.Predicate<Entity> check : BOUND_CHECKS) {
			if (check.test(entity)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Andy (2026-11-27): "you should be able to carry prisoners and anyone willing". Asked of every person standing on
	 * their own feet that a player would lift: whether they're willing to be carried by that player. Jaymo's Kingdoms adds
	 * one (by reflection): a captive they freed, and anyone who follows them. A willing one is lifted as a player is (sneak
	 * + right-click held) and held as anyone carried; it doesn't struggle.
	 */
	public static final List<java.util.function.BiPredicate<Player, Entity>> WILLING_CHECKS = new ArrayList<>();

	/** Whether {@code entity}, on their own feet, is willing to be carried by {@code player} ({@link #WILLING_CHECKS}). */
	public static boolean willing(Player player, Entity entity) {
		if (!(entity instanceof LivingEntity) || entity instanceof Player || entity instanceof Animal || entity instanceof SeveredPart
			|| !entity.isAlive() || tooBig(entity)) {
			return false;
		}
		for (java.util.function.BiPredicate<Player, Entity> check : WILLING_CHECKS) {
			try {
				if (check.test(player, entity)) {
					return true;
				}
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("A willing-to-be-carried check failed for {}", entity, e);
			}
		}
		return false;
	}

	/**
	 * Someone no carry may drop by accident (Andy, 2026-11-27): a person, a player or a villager, or anyone downed or
	 * hogtied, but not an animal, a block or a severed part. They're only ever set down on purpose ({@link #SET_DOWN_TICKS}),
	 * brought along when their carrier is moved some other way, laid down gently if their carrier can't hold them any more,
	 * and held clear of harm from the ground while they're carried, dragged or settling ({@link #sheltered}).
	 */
	public static boolean keptSafe(@Nullable Entity entity) {
		if (!(entity instanceof LivingEntity) || entity instanceof SeveredPart || CarryBlock.is(entity)) {
			return false;
		}
		return person(entity) || bound(entity) || Downed.isDowned(entity) && !(entity instanceof Animal);
	}

	/** People just set down or let go, by id → {since (game time), ticks lain on the ground}: still settling ({@link #SETTLE_TICKS}). */
	private static final Map<UUID, long[]> SETTLING = new HashMap<>();
	/** Carriers → when their hold to set someone down began, and when use last came (game time). */
	private static final Map<UUID, long[]> SETTING_DOWN = new HashMap<>();

	/** (0.17.7) A lift being held: on whom, since when, and when use last came. */
	private static final class Lift {
		final Entity target;
		final long start;
		long last;

		Lift(Entity target, long start) {
			this.target = target;
			this.start = start;
			this.last = start;
		}
	}

	/** (Andy's picks, 2026-12-13) The bar a lift fills. */
	static final String LIFT_BAR = "jaymospowers:lift";

	/** Player → the lift they're holding. Not saved. */
	private static final Map<UUID, Lift> LIFTING = new HashMap<>();

	/** (0.21.39) A lift's job in {@link HoldProgress}: whom. */
	private static String liftJob(Entity target) {
		return "lift:" + target.getUUID();
	}

	private Carry() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Release.TYPE, Release.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Struggle.TYPE, Struggle.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Self.TYPE, Self.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LetGo.TYPE, LetGo.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Release.TYPE, (payload, ctx) -> release(ctx.player(), payload.toss()));
		ServerPlayNetworking.registerGlobalReceiver(LetGo.TYPE, (payload, ctx) -> letGoThrow(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(DropDrag.TYPE, DropDrag.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(DropDrag.TYPE, (payload, ctx) -> letGoDrag(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(OpenMenu.TYPE, OpenMenu.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(OpenMenu.TYPE, (payload, ctx) -> BodyMenu.openHeld(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(Struggle.TYPE, (payload, ctx) -> struggle(ctx.player()));
		UseEntityCallback.EVENT.register(Carry::onUseEntity);
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
			SPINE_PULLS.remove(handler.player.getUUID()));
		UseEntityCallback.EVENT.addPhaseOrdering(WIND_GRAB_PHASE, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(WIND_GRAB_PHASE, (player, level, hand, target, hit) ->
			snatches(player, target) || player.isShiftKeyDown() && willing(player, target) ? onUseEntity(player, level, hand, target, hit) : InteractionResult.PASS);
		// (Andy, 2026-11-27) nobody carried is hurt by the ground they're held against, dragged over, or set down on
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(sheltered(entity) && groundHarm(source)));
		// a carried player's hands are held: no attacking, using, building or breaking
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> isCarried(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> isCarried(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> isCarried(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register(Carry::onUseBlock);
		UseItemCallback.EVENT.register((player, level, hand) -> isCarried(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> !isCarried(player));
		// (Andy 2026-12-16) hit while carrying off a child: they wriggle free
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer carrier && taken > 0.0F && !blocked) {
				snatchHit(carrier);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Carry::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> clear());
		CarryBlock.init();
		CarryOnCompat.init();
	}

	// ---- queries (both sides, from the synced attachments)

	/** Someone is carrying this entity. */
	public static boolean isCarried(Entity entity) {
		return entity.getAttached(CARRIED_BY) != null;
	}

	/** This player is carrying someone (or something). */
	public static boolean isCarrying(Entity entity) {
		return entity.getAttached(CARRYING) != null;
	}

	/** Whoever is carrying this entity, if anyone (either side). */
	public static @Nullable Player carrierOf(Entity entity) {
		Integer id = entity.getAttached(CARRIED_BY);
		return id != null && entity.level().getEntity(id) instanceof Player player ? player : null;
	}

	/**
	 * Whoever is carrying or dragging this entity, a player or (Jaymo's Kingdoms' field medics, {@link #npcDrag}) anyone
	 * else, either side.
	 */
	public static @Nullable LivingEntity holderOf(Entity entity) {
		Integer id = entity.getAttached(CARRIED_BY);
		return id != null && entity.level().getEntity(id) instanceof LivingEntity holder ? holder : null;
	}

	/** (0.19.55) This entity is being dragged along the ground by the shoulder ({@link #DRAG}), either side. */
	public static boolean isDragged(Entity entity) {
		LivingEntity carrier = holderOf(entity);
		Carrying hold = carrier == null ? null : carrier.getAttached(CARRYING);
		return hold != null && hold.hold() == DRAG && hold.target() == entity.getId();
	}

	/**
	 * (0.19.55) Whether this is taken by the shoulder and dragged rather than lifted: someone downed (a player, a villager,
	 * any humanoid), not an animal, and no bigger than a person.
	 */
	public static boolean draggable(Entity entity) {
		return dragShaped(entity) && Downed.isDowned(entity);
	}

	/** A body that can be taken by the shoulder at all: alive (not a part), not an animal, and no bigger than a person. */
	private static boolean dragShaped(Entity entity) {
		return entity instanceof LivingEntity && !(entity instanceof SeveredPart) && !(entity instanceof Animal) && !tooBig(entity);
	}

	/**
	 * (0.19.55) One step of a drag, the same on the server and on every client: the grip is beside and behind the carrier
	 * ({@code at}, facing {@code yaw}); the shoulders ({@code shoulders}) are pulled after it once the slack is taken up,
	 * and the hips ({@code hips}) trail the shoulders along the way they've come, like a trailer. Null ones start lying
	 * straight out behind. Returns {shoulders, hips} (on the carrier's level, height and all).
	 */
	public static Vec3[] dragStep(Vec3 at, float yaw, @Nullable Vec3 shoulders, @Nullable Vec3 hips) {
		float r = yaw * Mth.DEG_TO_RAD;
		double aheadX = -Mth.sin(r), aheadZ = Mth.cos(r);
		double rightX = -Mth.cos(r), rightZ = -Mth.sin(r);
		Vec3 grip = new Vec3(at.x + rightX * DRAG_GRIP_SIDE - aheadX * DRAG_GRIP_BACK, at.y, at.z + rightZ * DRAG_GRIP_SIDE - aheadZ * DRAG_GRIP_BACK);
		Vec3 s = shoulders == null ? grip : new Vec3(shoulders.x, at.y, shoulders.z);
		double dx = s.x - grip.x, dz = s.z - grip.z;
		double d = Math.sqrt(dx * dx + dz * dz);
		if (d > DRAG_SLACK) {
			s = new Vec3(grip.x + dx / d * DRAG_SLACK, at.y, grip.z + dz / d * DRAG_SLACK);
		}
		Vec3 h = hips == null ? new Vec3(s.x - aheadX * DRAG_BODY, at.y, s.z - aheadZ * DRAG_BODY) : hips;
		double hx = h.x - s.x, hz = h.z - s.z;
		double hd = Math.sqrt(hx * hx + hz * hz);
		if (hd < 1.0E-4) {
			hx = -aheadX;
			hz = -aheadZ;
			hd = 1.0;
		}
		h = new Vec3(s.x + hx / hd * DRAG_BODY, at.y, s.z + hz / hd * DRAG_BODY);
		return new Vec3[] {s, h};
	}

	/** (0.19.55) The way a dragged body lies (its yaw: feet toward {@code hips}, head toward its shoulders and the carrier). */
	public static float dragYaw(Vec3 shoulders, Vec3 hips) {
		return (float) (Mth.atan2(-(hips.x - shoulders.x), hips.z - shoulders.z) * Mth.RAD_TO_DEG);
	}

	/** The two are carrier and carried (either way round): they don't shove each other apart. */
	public static boolean linked(Entity a, Entity b) {
		if (com.jaymospowers.power.darktide.DarktideUnder.linked(a, b)) {
			return true;
		}
		Integer byA = a.getAttached(CARRIED_BY);
		if (byA != null && byA == b.getId()) {
			return true;
		}
		Integer byB = b.getAttached(CARRIED_BY);
		return byB != null && byB == a.getId();
	}

	/** Mid-throw: still ragdolling from being thrown. */
	public static boolean isThrown(Entity entity) {
		Long thrown = entity.getAttached(THROWN);
		return thrown != null && entity.level().getGameTime() - thrown < THROWN_TICKS;
	}

	/**
	 * Whether this could be picked up at all: a player, a small animal in the tag, a baby animal, or someone downed. (0.17.7)
	 * Never a grown animal out of the tag, downed or not (a horse, a cow), nor anything else {@link #tooBig}.
	 */
	public static boolean canBeCarried(Entity entity) {
		if (!entity.isAlive() || entity.isSpectator()) {
			return false;
		}
		if (entity instanceof Player || entity instanceof SeveredPart) {
			return true;
		}
		if (!(entity instanceof LivingEntity) || tooBig(entity)) {
			return false;
		}
		if (entity.getType().builtInRegistryHolder().is(CARRYABLE) || entity instanceof Animal animal && animal.isBaby()
			// ((0.21.7) Andy: "you can pick up live animals, but not all of them like it": any small one, CarryTemper)
			|| CarryTemper.liftable(entity) || com.jaymospowers.fishing.LiveFish.liftable(entity)) {
			return true;
		}
		return Downed.isDowned(entity) && !(entity instanceof Animal) || bound(entity);
	}

	/** (0.17.7) Too big for anyone's arms: wider or taller standing than {@link #MAX_LIFT_WIDTH} by {@link #MAX_LIFT_HEIGHT}. */
	public static boolean tooBig(Entity entity) {
		var size = entity.getType().getDimensions();
		return size.width() > MAX_LIFT_WIDTH || size.height() > MAX_LIFT_HEIGHT;
	}

	/**
	 * Whether this player could pick this up: what anyone can ({@link #canBeCarried}), or for a Gravity user any mob
	 * but a boss ({@link GravityWeight#liftable}), with an empty hand (so sneak-feeding, shearing and the like still
	 * work on them).
	 */
	public static boolean canBeCarriedBy(Player player, Entity entity) {
		if (com.jaymospowers.power.xenoform.forms.Slipfin.slippery(entity)) {
			// (0.18.96) Slipfin slides out of any grip
			return false;
		}
		return canBeCarried(entity) || GravityWeight.lightens(player) && player.getMainHandItem().isEmpty() && GravityWeight.liftable(entity)
			|| windCarries(player, entity) || webCarries(player, entity) || willing(player, entity);
	}

	/** A villager: vanilla's, a wandering trader, MCA's, or a Kingdoms settlement's folk. Carried as a person. */
	public static boolean isVillager(Entity entity) {
		return entity instanceof AbstractVillager || entity.getType().builtInRegistryHolder().is(VILLAGERS);
	}

	/** Whether this is carried in a person's holds (limp limbs), rather than cradled like an animal. */
	public static boolean person(@Nullable Entity entity) {
		return entity instanceof Player || entity != null && isVillager(entity);
	}

	/**
	 * Whether a Wind user can pick this villager up: off the ground (flying, or mid-jump), and the villager standing
	 * (not asleep in bed, or lying downed).
	 */
	public static boolean windCarries(Player player, Entity entity) {
		return Powers.of(player) == WindPower.INSTANCE && (!player.onGround() || flying(player))
			&& isVillager(entity) && entity.isAlive() && entity instanceof LivingEntity living && !living.isSleeping()
			&& living.getPose() == Pose.STANDING;
	}

	/**
	 * A web slinger carries anyone a person's size: a villager (vanilla, MCA, Kingdoms folk), an illager, a witch, a piglin,
	 * a zombie or a skeleton. Players are carried by anyone already. The grown villagers stay a trade or a quest on the
	 * ground (see {@link #webSnatches}).
	 */
	public static boolean webCarries(Player player, Entity entity) {
		return Powers.of(player) == WebPower.INSTANCE && entity instanceof Mob mob && mob.isAlive() && !mob.isSleeping() && !tooBig(mob)
			&& (isVillager(mob) || mob instanceof net.minecraft.world.entity.monster.illager.AbstractIllager
				|| mob instanceof net.minecraft.world.entity.monster.Witch || mob instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin
				|| mob instanceof net.minecraft.world.entity.monster.zombie.Zombie || mob instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton);
	}

	/**
	 * A web slinger off the ground (mid-swing, mid-leap) takes a villager with a click as it sweeps by, the way a Wind user
	 * does ({@link #windCarries}); on the ground sneak + use on a villager stays what it was.
	 */
	public static boolean webSnatches(Player player, Entity entity) {
		return !player.onGround() && isVillager(entity) && webCarries(player, entity) && entity instanceof LivingEntity living
			&& living.getPose() == Pose.STANDING;
	}

	/** Taken with a click rather than a hold: a Wind user's villager, or a web slinger's. */
	static boolean snatches(Player player, Entity entity) {
		return windCarries(player, entity) || webSnatches(player, entity);
	}

	/** Whether this carrier is up in Wind flight (it changes which holds can be rolled). */
	public static boolean flying(Player player) {
		Integer state = player.getAttached(WindPower.FLIGHT);
		WindFlight flight = state == null ? null : WindFlight.byId(state);
		return flight != null && flight.flying();
	}

	/**
	 * Server: whether a carried player can act enough to jump free. Not while stunned or ragdolled: Gravity's held
	 * stun, held up by Lift, on the end of a web, still flying from a throw, webbed down (no jump), asleep.
	 */
	public static boolean canStruggle(ServerPlayer player) {
		// (0.15.8) lying limp from a crash is as helpless as being stunned
		if (!player.isAlive() || player.isSleeping() || Downed.isDowned(player) || KitchenCompat.isLimp(player) || bound(player)) {
			return false;
		}
		long now = player.level().getGameTime();
		GravityPower.Held held = player.getAttached(GravityPower.HELD);
		if (held != null && now < held.stunUntil()) {
			return false;
		}
		if (player.getAttached(GravityPower.LIFTED) != null || player.getAttached(WebPower.HELD) != null
			|| player.getAttached(WebPower.HITCH) != null || isThrown(player)) {
			return false;
		}
		AttributeInstance jump = player.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null && jump.getValue() < MIN_JUMP) {
			return false;
		}
		// Time Flow's hit-stun
		return !com.jaymospowers.power.chrono.ChronoFlow.stunned(player);
	}

	/** Server: a carried (or just released) player moves however the carry puts them, without being kicked for it. */
	public static boolean relaxesMovement(ServerPlayer player) {
		if (isCarried(player) || com.jaymospowers.power.darktide.DarktideUnder.held(player)) {
			return true;
		}
		Long until = GRACE.get(player.getUUID());
		return until != null && player.level().getGameTime() < until;
	}

	// ---- picking up

	private static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand, Entity target, @Nullable EntityHitResult hit) {
		if (isCarried(player) || Downed.isDowned(player)) {
			return InteractionResult.FAIL;
		}
		Carrying already = player.getAttached(CARRYING);
		if (already != null && already.target() == target.getId()) {
			// (the same click seen twice)
			return InteractionResult.SUCCESS;
		}
		if (Downed.handOn(player, target)) {
			// (Andy, 2026-11-20: "i revived then instantly tossed her") the hold that brought them round (or took hold of
			// them) is spent: let go of right-click before it lifts anyone
			return InteractionResult.SUCCESS;
		}
		if (hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown() && Perch.rides(target) && !isCarrying(player)
			&& !KitchenCompat.isCarryingCorpse(player) && Perch.tryPerch(player, target)) {
			// a parrot, a cat, a cricket... climbs onto you instead of into your arms (Perch)
			return InteractionResult.SUCCESS;
		}
		if (!(target instanceof SeveredPart) && (player.isShiftKeyDown() || player.getMainHandItem().isEmpty())) {
			// (0.15.114) Andy: "heads from decaptiations should be grabable like they are otherwise": a head that came to
			// rest in (or in front of) a body, its corpse or a finisher's, is what's taken, not the body
			SeveredPart part = partInView(player, target, hit);
			if (part != null) {
				target = part;
			}
		}
		if (hand == InteractionHand.MAIN_HAND && com.jaymospowers.fishing.LiveFish.isFish(target) && player.getMainHandItem().isEmpty()
			&& !player.isSpectator()) {
			// (Andy, 2026-12-19: "you should be able to grab live fish right out of the water, with the interact key or right
			// click") a bare hand's right-click on a live fish takes it by the tail, as F + a tap does ({@link #grabFish}); with
			// a bucket, a net or a rod in hand the click is theirs (below)
			if (player instanceof ServerPlayer carrier) {
				return grabFish(carrier, target) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			}
			return com.jaymospowers.fishing.LiveFish.liftable(target) && !isCarrying(player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		// a severed part is taken with a plain right-click too, unless what is in hand has a held use of its own
		boolean grab = player.isShiftKeyDown() || target instanceof SeveredPart && takesParts(player);
		if (hand != InteractionHand.MAIN_HAND || !grab || player.isSpectator() || !canBeCarriedBy(player, target)) {
			return InteractionResult.PASS;
		}
		if (isCarrying(player) || KitchenCompat.isCarryingCorpse(player) || player.isPassenger() || player.isSleeping()) {
			return InteractionResult.PASS;
		}
		if (isCarried(target) || isCarrying(target) || target.isPassenger() || target.isVehicle()) {
			return InteractionResult.PASS;
		}
		if (target instanceof SeveredPart head && (head.hasSpine() || SPINE_PULLS.containsKey(player.getUUID()))
			&& spinePress(player, level, head)) {
			// Andy (2026-12-21: "right clicking the spine should give you a bone, and remove it so you can use it as a trophy")
			// a head torn off with its spine: the first right-click (or Shift + right-click) pulls the spine off for a bone, and
			// the next does what a right-click on a head always does
			return InteractionResult.SUCCESS;
		}
		if (target instanceof SeveredPart bone && bone.boneLimb() && !player.isShiftKeyDown()) {
			// Andy (2026-12-18: "right clicking a skeleton limb should give you a single bone"; his picks) a click on a
			// bare-bone arm or leg takes one bone off it, one a press however long it's held; it crumbles after its last.
			// Shift + right-click still takes the whole limb (below)
			if (level instanceof ServerLevel server && player instanceof ServerPlayer taker) {
				long now = server.getGameTime();
				Long last = BONE_PRESSES.put(taker.getUUID(), now);
				if (last == null || now - last > SeveredPart.BONE_PRESS_GAP || now < last) {
					bone.takeBone(taker);
				}
			}
			return InteractionResult.SUCCESS;
		}
		if (com.jaymospowers.fishing.LiveFish.isFish(target)) {
			// a live fish is grabbed by the tail with a bare hand (above) or F + a tap of attack ({@link #grabFish}); anything
			// else in hand (a bucket, a net, a rod) has the click
			return InteractionResult.PASS;
		}
		if (!(target instanceof SeveredPart) && !snatches(player, target) && liftGap(player, target) > reachOf(target)) {
			// (0.17.18) too far off to lift: step in close first
			return InteractionResult.PASS;
		}
		if (target instanceof LivingEntity body && Downed.isDowned(body) && !snatches(player, target)) {
			// (Andy, 2026-11-20) someone downed is taken hold of by a plain hold of use ({@link #liftDowned}, from Downed);
			// sneak + a hold on them is the revive, not a lift
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server && player instanceof ServerPlayer carrier) {
			Long ready = REGRAB.get(target.getUUID());
			if (ready != null && server.getGameTime() < ready) {
				if (target instanceof SeveredPart) {
					// still the hold that let it go: let go of right-click first
					REGRAB.put(target.getUUID(), server.getGameTime() + PART_REGRAB_TICKS);
				}
				return InteractionResult.FAIL;
			}
			if (bound(target) && !TreeLocks.check(carrier, TreeLocks.HAUL_BOUND)) {
				// (Andy's skill-tree locks) lifting someone hogtied is learned: Haul the Bound (the downed, the living and the
				// small stay free to carry)
				return InteractionResult.FAIL;
			}
			if (target instanceof SeveredPart part && (!player.isShiftKeyDown() || part.boneLimb()) || snatches(player, target)) {
				// a head or a limb taken with a plain right-click is light (a bare-bone limb with Shift + right-click: a plain one
				// takes a bone off it), and a Wind user or a web slinger snatches someone up
				// on the fly; (Andy's picks, 2026-12-13: "Shift + hold right-click lifts anything liftable with a short bar")
				// everything else, animals, parts and the tail grab included, is the hold below
				pickUp(carrier, target);
			} else {
				// (0.17.7) everyone and everything else is lifted with a hold (see lifts)
				long now = server.getGameTime();
				Lift lift = LIFTING.get(carrier.getUUID());
				if (lift != null && lift.target == target) {
					lift.last = now;
				} else {
					// (0.21.39) let go before: the bar carries on where it stopped
					lift = new Lift(target, now - HoldProgress.get(carrier.getUUID(), liftJob(target)));
					lift.last = now;
					LIFTING.put(carrier.getUUID(), lift);
				}
			}
		}
		return InteractionResult.SUCCESS;
	}

	/**
	 * A right-click on {@code head}: if it still has its spine, the spine is pulled off (one a press, however long it's held),
	 * and the same hold that pulled it takes nothing more; true then. False when it's a press like any other.
	 */
	private static boolean spinePress(Player player, Level level, SeveredPart head) {
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer taker)) {
			// (the server decides: on the client a head with its spine takes the click)
			return head.hasSpine();
		}
		long now = server.getGameTime();
		Long last = SPINE_PULLS.get(taker.getUUID());
		boolean held = last != null && now - last <= SeveredPart.BONE_PRESS_GAP && now >= last;
		if (held) {
			// still the hold that pulled it
			SPINE_PULLS.put(taker.getUUID(), now);
			return true;
		}
		SPINE_PULLS.remove(taker.getUUID());
		if (!head.hasSpine()) {
			return false;
		}
		head.pullSpine(taker);
		SPINE_PULLS.put(taker.getUUID(), now);
		return true;
	}

	/** (0.17.7) Each player's sneak + use held on someone: the bar fills, and full, they're picked up. */
	private static void lifts(MinecraftServer server) {
		if (LIFTING.isEmpty()) {
			return;
		}
		for (var it = LIFTING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Lift lift = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Entity target = lift.target;
			if (player == null || !player.isAlive() || target.isRemoved() || !target.isAlive() || target.level() != player.level()) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			if (now - lift.last > LIFT_GRACE || !player.isShiftKeyDown()
				|| !(target instanceof SeveredPart) && liftGap(player, target) > reachOf(target) + LIFT_SLACK) {
				// let go too soon, stood up, or they slipped away: (0.21.39) the bar stays where it got to, for the next hold
				it.remove();
				if (target instanceof SeveredPart head && lift.last - lift.start <= STOW_TAP_TICKS && stow(player, head)) {
					// (Andy, 2026-12-16) a sneak tap on a head, not a hold: into the pack, as a head item
					continue;
				}
				HoldProgress.set(player.getUUID(), liftJob(target), (int) Math.min(liftTicks(target) - 1, lift.last - lift.start));
				continue;
			}
			long held = now - lift.start;
			if (held >= liftTicks(target)) {
				it.remove();
				HoldProgress.forget(player.getUUID(), liftJob(target));
				lift(player, target);
				continue;
			}
			// (Andy's picks, 2026-12-13) a short bar fills while the lift is held (people keep their longer hold)
			HudBar.hold(player, LIFT_BAR, held / (float) liftTicks(target), HudBar.GOLD, null, true);
		}
	}

	/** (Andy, 2026-12-16) A sneak + right-click on a lying head held no longer than this (ticks) is a tap: it goes into the pack. */
	static final int STOW_TAP_TICKS = 3;

	/**
	 * (Andy, 2026-12-16: "decapitated heads should be inventory items like player and mob heads are in vanilla") {@code head}
	 * tucked into {@code player}'s pack as a head item ({@link SeveredPart#asItem}); false if it can't be (a limb, a beast's,
	 * one nailed up).
	 */
	static boolean stow(ServerPlayer player, SeveredPart head) {
		if (!(player.level() instanceof ServerLevel level) || isCarried(head) || head.isRemoved()) {
			return false;
		}
		net.minecraft.world.item.ItemStack item = head.asItem(level);
		if (item == null) {
			return false;
		}
		if (!player.getInventory().add(item)) {
			player.drop(item, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, head.getX(), head.getY(), head.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 0.8F);
		head.discard();
		return true;
	}

	/**
	 * (Andy, 2026-11-20: "no struggle to pickup at all") How long a lift of {@code target} is held: {@link #PERSON_LIFT_TICKS}
	 * for a person (a player, or any living thing but an animal), {@link #LIFT_TICKS} for a small animal.
	 */
	static int liftTicks(Entity target) {
		if (com.jaymospowers.fishing.LiveFish.isFish(target)) {
			return com.jaymospowers.fishing.LiveFish.GRAB_TICKS;
		}
		return target instanceof Player || target instanceof LivingEntity && !(target instanceof Animal) && !(target instanceof SeveredPart)
			? PERSON_LIFT_TICKS : LIFT_TICKS;
	}

	/** The most open air between you and {@code target} for a lift to start: a fish is grabbed from the bank. */
	private static double reachOf(Entity target) {
		return com.jaymospowers.fishing.LiveFish.isFish(target) ? com.jaymospowers.fishing.LiveFish.GRAB_GAP : LIFT_GAP;
	}

	/** Whether {@code player} has their arms free to take something up. */
	public static boolean armsFree(ServerPlayer player) {
		return !isCarrying(player) && !isCarried(player) && !Downed.isDowned(player) && !KitchenCompat.isCarryingCorpse(player)
			&& !CarryOnCompat.isCarrying(player) && !player.isPassenger() && !player.isSleeping() && !player.isSpectator();
	}

	/**
	 * F + a tap of attack on a live fish (Andy, 2026-12-09: "the grab input should change from right click to F+M1 tap so it
	 * stays consistent"), and (Andy, 2026-12-19: "with the interact key or right click") a bare hand's right-click at the
	 * water with no fish under the crosshair ({@link com.jaymospowers.fishing.LiveFish.Grab}): with a bare hand and free arms,
	 * the fish {@code player} aims at, or the nearest one in front within a grab, is taken by the tail ({@link #PART}'s hand).
	 * False if there's none to take, so the tap shoves instead.
	 */
	public static boolean grabFish(ServerPlayer player) {
		Entity fish = player.getMainHandItem().isEmpty() ? com.jaymospowers.fishing.LiveFish.inReach(player) : null;
		return fish != null && grabFish(player, fish);
	}

	/**
	 * {@code fish} taken by the tail in {@code player}'s bare right hand (a right-click on it, the interact key, or F + a tap):
	 * false if it isn't a live fish one can hold, it's out of a grab's reach, or {@code player}'s hand or arms aren't free.
	 */
	public static boolean grabFish(ServerPlayer player, Entity fish) {
		if (!player.getMainHandItem().isEmpty() || !armsFree(player) || !com.jaymospowers.fishing.LiveFish.liftable(fish)) {
			return false;
		}
		if (!canBeCarriedBy(player, fish) || isCarried(fish) || isCarrying(fish) || fish.isPassenger() || fish.isVehicle()
			|| liftGap(player, fish) > reachOf(fish)) {
			return false;
		}
		Long ready = REGRAB.get(fish.getUUID());
		if (ready != null && player.level().getGameTime() < ready) {
			return false;
		}
		pickUp(player, fish);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	/**
	 * (Andy, 2026-12-13: "You should be able to grab foxes racoons or any animal carrying something by the tail or hang them
	 * upside down") F + a tap of attack at a small wild animal ({@link TailHold#takes}) with a bare hand and free arms: the one
	 * aimed at, or the nearest in front within a grab, is taken by the tail and hung upside down from the right hand. False
	 * if there's none to take, so the tap shoves instead.
	 */
	public static boolean grabByTail(ServerPlayer player) {
		if (!player.getMainHandItem().isEmpty() || !armsFree(player)) {
			return false;
		}
		Entity animal = TailHold.inReach(player);
		if (animal == null || !canBeCarriedBy(player, animal) || isCarried(animal) || isCarrying(animal) || animal.isPassenger()
			|| animal.isVehicle() || liftGap(player, animal) > TailHold.GRAB_GAP) {
			return false;
		}
		Long ready = REGRAB.get(animal.getUUID());
		if (ready != null && player.level().getGameTime() < ready) {
			return false;
		}
		pickUp(player, animal, true);
		TailHold.hang(animal);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	/** {@code player} takes up {@code target}, which is theirs to take (a fish held up out of the pack), if their arms are free. */
	public static void takeUp(ServerPlayer player, Entity target) {
		if (armsFree(player)) {
			pickUp(player, target);
		}
	}

	/**
	 * Taken up with Grab and Carry ({@code mortal.gravitas.GravitasActs}): whoever it is, a villager on their feet or a bear, is held
	 * for as long as the carrier can still Grab and Carry ({@link #GRIP_LASTS}). Without this, anyone only a Gravity user may lift was
	 * let go the very next tick (Andy, 2026-12-30: "is the solmeri grab at level 1 unable to carry npcs?"). A big one goes overhead,
	 * as in a Gravity user's hands.
	 */
	public static void takeUpGripped(ServerPlayer player, Entity target) {
		if (armsFree(player)) {
			pickUp(player, target, false, false, true);
		}
	}

	/** Whether a carrier can still Grab and Carry, so what they took up with it stays in their arms; set by {@code GravitasKit}. */
	public static java.util.function.Predicate<ServerPlayer> GRIP_LASTS = player -> false;

	/** What {@code player} has in their arms (or drags), if anything. */
	public static @Nullable Entity inArms(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		return entry == null ? null : entry.carried;
	}

	/** {@code player} puts down what they carry where they stand, no push. */
	public static void putBack(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		if (entry != null) {
			end(player, entry, Let.SET_DOWN);
		}
	}

	/** The lift done: {@code player} takes {@code target} up, if both are still free to. */
	private static boolean lift(ServerPlayer player, Entity target) {
		if (bound(target) && !TreeLocks.has(player, TreeLocks.HAUL_BOUND)) {
			return false;
		}
		if (isCarrying(player) || isCarried(player) || Downed.isDowned(player) || KitchenCompat.isCarryingCorpse(player)
			|| isCarried(target) || isCarrying(target) || target.isPassenger() || target.isVehicle() || !canBeCarriedBy(player, target)) {
			return false;
		}
		// (0.19.55) someone downed is taken by the shoulder and dragged, armour and all; (0.18.84) anyone else too
		// heavy in their armour has a piece come off instead, and the next lift tries again
		if (draggable(target) && !GravityWeight.lightens(player) && !flying(player)) {
			drag(player, target);
		} else if (overloaded(player, target) > 0) {
			shed(player, (LivingEntity) target);
		} else if (!(target instanceof SeveredPart) && TailHold.takes(target)) {
			// (Andy, 2026-12-13) a small wild animal is taken up by the tail, as F + a tap does (grabByTail)
			pickUp(player, target, true);
			TailHold.hang(target);
		} else {
			pickUp(player, target);
		}
		return true;
	}

	/**
	 * Andy (2026-11-20): "right click hold should always be drag ... you should also be able to drag people out of the
	 * water by holding right click". A hold of use standing over a downed body ({@link Downed}'s revive watch tells it, after
	 * {@link #LIFT_TICKS}) takes them by the shoulder and drags them (or, if they can't be dragged, takes them up as a lift
	 * would). One lying in the water is reached from anywhere within arm's reach, so they can be hauled out from the bank.
	 * True if they were taken.
	 */
	public static boolean liftDowned(ServerPlayer player, LivingEntity body) {
		if (heldFast(body)) {
			// (Andy, 2026-12-13) hogtied or netted on their feet: dragged as well, never lifted from here
			return dragHeldFast(player, body);
		}
		if (player.isSpectator()
			|| liftGap(player, body) > LIFT_GAP + LIFT_SLACK && !(body.isInWater() && player.isWithinEntityInteractionRange(body, 0.0))) {
			return false;
		}
		Long ready = REGRAB.get(body.getUUID());
		if (ready != null && player.level().getGameTime() < ready) {
			return false;
		}
		return lift(player, body);
	}

	/**
	 * Whether the body menu offers {@code player} to drag {@code body} ({@link BodyMenu}): someone downed, or held fast on
	 * their feet (hogtied or netted, {@link #heldFast}), by the shoulder.
	 */
	public static boolean offersDrag(ServerPlayer player, LivingEntity body) {
		return (draggable(body) || heldFast(body) && dragShaped(body)) && armsFree(player, body) && !GravityWeight.lightens(player)
			&& !flying(player);
	}

	/**
	 * (Andy, 2026-12-13) A tap of use on someone held fast on their feet (hogtied or netted, {@link #heldFast}): taken by the
	 * shoulder and dragged, as someone downed is. No skill is asked: lifting someone hogtied is Haul the Bound's, dragging
	 * isn't. True if they were taken.
	 */
	public static boolean dragHeldFast(ServerPlayer player, LivingEntity body) {
		if (player.isSpectator() || Downed.isDowned(player) || !heldFast(body) || !offersDrag(player, body)
			|| liftGap(player, body) > LIFT_GAP + LIFT_SLACK) {
			return false;
		}
		Long ready = REGRAB.get(body.getUUID());
		if (ready != null && player.level().getGameTime() < ready) {
			return false;
		}
		drag(player, body);
		return true;
	}

	/** Whether the body menu offers {@code player} to lift {@code body} up into their arms: someone downed, hogtied or out cold. */
	public static boolean offersLift(ServerPlayer player, LivingEntity body) {
		return canBeCarriedBy(player, body) && armsFree(player, body);
	}

	private static boolean armsFree(ServerPlayer player, LivingEntity body) {
		return !isCarrying(player) && !isCarried(player) && !KitchenCompat.isCarryingCorpse(player) && !player.isPassenger()
			&& !isCarried(body) && !isCarrying(body) && !body.isPassenger() && !body.isVehicle();
	}

	/**
	 * Lift chosen from the body menu ({@link BodyMenu}): {@code body} up into {@code player}'s arms at once (the menu is the
	 * deliberate part, so no hold), or, too heavy in their armour, a piece pulled off first. Dragging is {@link #liftDowned}.
	 */
	public static boolean liftChosen(ServerPlayer player, LivingEntity body) {
		if (player.isSpectator() || !offersLift(player, body)) {
			return false;
		}
		if (liftGap(player, body) > LIFT_GAP + LIFT_SLACK) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.cant_take_hold", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		Long ready = REGRAB.get(body.getUUID());
		if (ready != null && player.level().getGameTime() < ready) {
			return false;
		}
		if (bound(body) && !TreeLocks.check(player, TreeLocks.HAUL_BOUND)) {
			// (Andy's skill-tree locks) lifting someone hogtied is learned: Haul the Bound
			return false;
		}
		if (overloaded(player, body) > 0) {
			shed(player, body);
		} else {
			pickUp(player, body);
		}
		return true;
	}

	/**
	 * (0.18.84) Andy: "you can then lift and carry them if you are strong enough. you may have to remove armor." How much
	 * more armour {@code target} wears than {@code carrier} can lift (armour + toughness points, {@link #armourWeight}): 0
	 * or less and they can. Anyone lifts {@link #FREE_ARMOUR} (a body in leather, chain or gold); each point of brawn
	 * (Kitchen's {@code Hauling}: Strength, size, Might, Packhorse, a Z Fighter's) lifts {@link #ARMOUR_PER_BRAWN} more.
	 * A Gravity user feels no weight, and a Wind user's snatch in the air, a block or a severed part are never too heavy.
	 */
	public static int overloaded(Player carrier, Entity target) {
		if (!(target instanceof LivingEntity body) || target instanceof SeveredPart || CarryBlock.is(target) || GravityWeight.lightens(carrier)
			|| snatches(carrier, target)) {
			return 0;
		}
		return armourWeight(body) - FREE_ARMOUR - ARMOUR_PER_BRAWN * KitchenCompat.brawn(carrier);
	}

	/** (0.18.84) The weight of what {@code body} wears: each armour piece's armour and toughness points. */
	public static int armourWeight(LivingEntity body) {
		int weight = 0;
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			if (slot.isArmor()) {
				weight += pieceWeight(body.getItemBySlot(slot), slot);
			}
		}
		return weight;
	}

	/** (0.18.84) One armour piece's weight, worn in {@code slot}: its armour and toughness points. */
	static int pieceWeight(ItemStack stack, EquipmentSlot slot) {
		if (stack.isEmpty()) {
			return 0;
		}
		double[] points = {0.0};
		stack.forEachModifier(slot, (attribute, modifier) -> {
			if ((attribute.is(Attributes.ARMOR) || attribute.is(Attributes.ARMOR_TOUGHNESS))
				&& modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				points[0] += modifier.amount();
			}
		});
		return (int) Math.round(points[0]);
	}

	/**
	 * (0.18.84) Too heavy to lift: {@code carrier} pulls the heaviest piece of armour off the body instead, and it drops
	 * beside them (a downed body, or one tied hand and foot ({@link #bound}); someone standing free is just too heavy). Lift again for the next piece, or the body.
	 */
	static void shed(ServerPlayer carrier, LivingEntity body) {
		EquipmentSlot heaviest = null;
		int most = 0;
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			int weight = slot.isArmor() ? pieceWeight(body.getItemBySlot(slot), slot) : 0;
			if (weight > most) {
				most = weight;
				heaviest = slot;
			}
		}
		if (heaviest == null || !Downed.isDowned(body) && !bound(body)) {
			carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.too_heavy", body.getDisplayName()).withStyle(ChatFormatting.RED));
			return;
		}
		ItemStack piece = body.getItemBySlot(heaviest);
		body.setItemSlot(heaviest, ItemStack.EMPTY);
		ServerLevel level = carrier.level();
		ItemEntity item = new ItemEntity(level, body.getX(), body.getY() + 0.3, body.getZ(), piece);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
		carrier.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		int still = overloaded(carrier, body);
		carrier.sendOverlayMessage(Component.translatable(still > 0 ? "message.jaymospowers.carry.shed_more" : "message.jaymospowers.carry.shed",
			piece.getHoverName(), body.getDisplayName()).withStyle(ChatFormatting.GRAY));
	}

	/** (0.17.18) The open air between two hitboxes (blocks): 0 when they touch or overlap. */
	static double liftGap(Entity a, Entity b) {
		AABB x = a.getBoundingBox(), y = b.getBoundingBox();
		double dx = Math.max(0.0, Math.max(x.minX - y.maxX, y.minX - x.maxX));
		double dy = Math.max(0.0, Math.max(x.minY - y.maxY, y.minY - x.maxY));
		double dz = Math.max(0.0, Math.max(x.minZ - y.maxZ, y.minZ - x.maxZ));
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/**
	 * (0.15.114) A severed part in line with {@code player}'s look and within reach, lying inside {@code clicked}'s box or
	 * nearer than where the click met it; null if none.
	 */
	static @Nullable SeveredPart partInView(Player player, Entity clicked, @Nullable EntityHitResult hit) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(player.entityInteractionRange() + PART_REACH_SLACK));
		double clickedAt = hit != null ? hit.getLocation().distanceToSqr(eye) : clicked.distanceToSqr(eye);
		AABB body = clicked.getBoundingBox().inflate(PART_REACH_SLACK);
		SeveredPart best = null;
		double bestAt = Double.MAX_VALUE;
		for (SeveredPart part : player.level().getEntitiesOfClass(SeveredPart.class, new AABB(eye, end).inflate(1.0), p -> !isCarried(p))) {
			var at = part.getBoundingBox().inflate(PART_PICK_INFLATE).clip(eye, end);
			if (at.isEmpty()) {
				continue;
			}
			double d = at.get().distanceToSqr(eye);
			if (d < bestAt && (d <= clickedAt || body.intersects(part.getBoundingBox()))) {
				best = part;
				bestAt = d;
			}
		}
		return best;
	}

	/**
	 * Andy: "picking up limbs should be an instand right click, like placing rocks". Whether a plain right-click takes a
	 * severed part: with anything in hand, or nothing, but not what is itself used by holding it (a shield, a bow, food).
	 */
	static boolean takesParts(Player player) {
		return player.getMainHandItem().getUseDuration(player) <= 0;
	}

	/**
	 * An empty-handed right-click that met a block: a severed part on the way there, behind grass or the like (what can't be
	 * bumped into; not a button or a lever) or lying against the block, is taken instead.
	 */
	private static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty() || player.isSpectator() || isCarrying(player)
			|| level.getBlockState(hit.getBlockPos()).isSignalSource()) {
			return InteractionResult.PASS;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(player.entityInteractionRange()));
		Vec3 wall = level.clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getLocation();
		SeveredPart best = null;
		double bestAt = wall.distanceTo(eye) + PART_THROUGH;
		for (SeveredPart part : level.getEntitiesOfClass(SeveredPart.class, new AABB(eye, end).inflate(1.0), p -> !isCarried(p))) {
			AABB box = part.getBoundingBox().inflate(part.getPickRadius());
			var at = box.contains(eye) ? java.util.Optional.of(eye) : box.clip(eye, end);
			if (at.isPresent() && at.get().distanceTo(eye) <= bestAt) {
				best = part;
				bestAt = at.get().distanceTo(eye);
			}
		}
		return best == null ? InteractionResult.PASS : onUseEntity(player, level, hand, best, null);
	}

	/** (0.19.55) Takes {@code target} (someone downed, or held fast) by the shoulder, to drag along the ground behind {@code carrier}. */
	static void drag(ServerPlayer carrier, Entity target) {
		Entry entry = new Entry(carrier.getUUID(), target, DRAG, false, carrier.position(), false, false);
		entry.since = carrier.level().getGameTime();
		Vec3[] lay = dragStep(carrier.position(), carrier.getYRot(), null, null);
		entry.dragShoulders = lay[0];
		entry.dragHips = lay[1];
		CARRIES.put(carrier.getUUID(), entry);
		carrier.setAttached(CARRYING, new Carrying(target.getId(), DRAG));
		target.setAttached(CARRIED_BY, carrier.getId());
		target.removeAttached(THROWN);
		target.stopRiding();
		target.resetFallDistance();
		if (target instanceof ServerPlayer player) {
			player.stopUsingItem();
			ServerPlayNetworking.send(player, new Self(carrier.getId()));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.dragged", carrier.getDisplayName()).withStyle(ChatFormatting.GRAY));
		} else if (target instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
		carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.dragging", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
		updateDragWeight(carrier, target);
		ServerLevel level = carrier.level();
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
		for (BiConsumer<ServerPlayer, Entity> listener : PICKED_UP_LISTENERS) {
			listener.accept(carrier, target);
		}
	}

	/** Standing hitbox volume (cubic blocks), floored at {@link #MIN_BODY_VOLUME}. */
	private static double standingVolume(Entity entity) {
		EntityDimensions standing = entity.getDimensions(Pose.STANDING);
		return Math.max(MIN_BODY_VOLUME, standing.width() * standing.width() * standing.height());
	}

	/** Hauling brawn for {@code dragger}: Kitchen's {@code Hauling.brawn} (Strength, size, Might, Packhorse, Z Fighter), or Strength + scale. */
	private static int dragBrawn(LivingEntity dragger) {
		int fallback = 0;
		MobEffectInstance strength = dragger.getEffect(MobEffects.STRENGTH);
		if (strength != null) {
			fallback += strength.getAmplifier() + 1;
		}
		fallback += Math.max(0, (int) ((dragger.getScale() - 1.0F) / DRAG_SCALE_PER_BRAWN));
		if (dragger instanceof Player player) {
			return Math.max(KitchenCompat.brawn(player), fallback);
		}
		return fallback;
	}

	/**
	 * Movement speed penalty (share of speed, 0 to {@link #DRAG_WEIGHT_MAX}) for {@code dragger} dragging {@code target}:
	 * zero when the dragged body is no bigger than the dragger ({@link #DRAG_FREE_RATIO}), rising with the size ratio and
	 * reduced by the dragger's brawn.
	 */
	public static double dragWeight(LivingEntity dragger, Entity target) {
		if (dragger instanceof Player player && (GravityWeight.lightens(player) || SolmereArms.strong(player))) {
			return 0.0;
		}
		double ratio = standingVolume(target) / standingVolume(dragger);
		if (ratio <= DRAG_FREE_RATIO) {
			return 0.0;
		}
		int levels = 1 + (int) Math.floor(Math.log(ratio / DRAG_FREE_RATIO) / Math.log(DRAG_RATIO_STEP));
		double penalty = levels * DRAG_WEIGHT_PER_LEVEL - dragBrawn(dragger) * DRAG_BRAWN_RELIEF;
		return Math.clamp(penalty, 0.0, DRAG_WEIGHT_MAX);
	}

	/** Applies or clears the drag movement penalty on {@code dragger} for {@code target}. */
	private static void updateDragWeight(LivingEntity dragger, Entity target) {
		AttributeInstance speed = dragger.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		double penalty = dragWeight(dragger, target);
		if (penalty <= 0.0) {
			speed.removeModifier(WEIGHT_ID);
			return;
		}
		AttributeModifier current = speed.getModifier(WEIGHT_ID);
		if (current != null && Math.abs(current.amount() + penalty) < 1.0E-4) {
			return;
		}
		speed.addOrUpdateTransientModifier(new AttributeModifier(WEIGHT_ID, -penalty, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	/**
	 * (0.19.55) Dragging someone, sneak + right-click: up into your arms (too heavy in their armour, a piece comes off
	 * instead and you keep dragging).
	 */
	private static void hoist(ServerPlayer carrier, Entry entry) {
		Entity body = entry.carried;
		if (overloaded(carrier, body) > 0 && body instanceof LivingEntity living) {
			shed(carrier, living);
			return;
		}
		CARRIES.remove(entry.carrier);
		carrier.removeAttached(CARRYING);
		body.removeAttached(CARRIED_BY);
		pickUp(carrier, body);
	}

	/**
	 * Andy (2026-12-04): "when dragging right click heaves them a bit infront of you, scaling with weight". Dragging someone,
	 * a right-click lets go of them with a heave: they land about {@link #heaveReach} ahead along your look (a little higher
	 * the more you look up), further the lighter they are and the stronger you are, no more than {@link #HEAVE_ARMOURED} in
	 * armour too heavy for you to lift, half as far in water. It costs stamina, more the heavier they are ({@link #heaveCost});
	 * out of it, it only goes half as far. Andy (2026-12-04 picks) it's charged: right-click held, the longer the further,
	 * {@code charge} of the full reach ({@link #heaveCharge}); and the one heaved lands as anyone thrown does, fall and all.
	 */
	private static void heave(ServerPlayer carrier, Entry entry, double charge) {
		Entity body = entry.carried;
		double share = heaveShare(body);
		double reach = heaveReach(share, KitchenCompat.brawn(carrier)) * charge;
		if (body instanceof LivingEntity living && overloaded(carrier, living) > 0) {
			reach = Math.min(reach, HEAVE_ARMOURED);
		}
		if (carrier.isInWater() || body.isInWater()) {
			reach *= HEAVE_WATER;
		}
		if (!com.jaymospowers.stamina.Feathers.spend(carrier, Math.max(HEAVE_COST_LEAST, (int) Math.round(heaveCost(share) * charge)))) {
			reach *= HEAVE_WINDED;
			carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.heave_winded").withStyle(ChatFormatting.GRAY));
		}
		Vec3 look = carrier.getViewVector(1.0F);
		Vec3 ahead = new Vec3(look.x, 0.0, look.z);
		if (ahead.lengthSqr() < 1.0E-4) {
			float yaw = carrier.getYRot() * Mth.DEG_TO_RAD;
			ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		}
		// from where they lie (behind you) to the spot ahead of you: in the air about HEAVE_FLIGHT ticks' worth of the speed
		Vec3 off = carrier.position().add(ahead.normalize().scale(reach)).subtract(body.position()).multiply(1.0, 0.0, 1.0);
		entry.heaveSpeed = new Vec3(off.x / HEAVE_FLIGHT, HEAVE_LIFT + Math.max(0.0, look.y) * HEAVE_LOOK_LIFT, off.z / HEAVE_FLIGHT);
		end(carrier, entry, Let.HEAVE);
	}

	/**
	 * A heave out of a drag: how far ahead of you a person lands (blocks), the nearest and the furthest anything does, how
	 * steeply that goes with their bulk (a chicken about 4 times a person, a bear about 0.4: the same as Kitchen's corpses);
	 * brawn's share a point and at most; the most for someone in armour too heavy for you to lift; and what water and
	 * running out of stamina leave of it. The lift (b/t), and how much more for looking straight up; the ticks it's in the
	 * air; how far it's raised off the ground first (blocks).
	 */
	static final double HEAVE_REACH = 2.5, HEAVE_LEAST = 0.5, HEAVE_MOST = 4.0, HEAVE_CURVE = 0.6, HEAVE_BRAWN = 0.1, HEAVE_BRAWN_MOST = 0.5,
		HEAVE_ARMOURED = 1.0, HEAVE_WATER = 0.5, HEAVE_WINDED = 0.5, HEAVE_LIFT = 0.3, HEAVE_LOOK_LIFT = 0.25, HEAVE_FLIGHT = 6.0,
		HEAVE_RAISE = 0.1, HEAVE_PERSON_BULK = 0.6 * 0.6 * 1.8;
	/** Stamina (half-feathers) a heave of a person costs (two seconds' sprint), the least and the most any heave does. */
	static final int HEAVE_COST = 2, HEAVE_COST_LEAST = 1, HEAVE_COST_MOST = 4;

	/** How light {@code body} is against a person, by its standing size (a child's or a big man's, as it is). */
	static double heaveShare(Entity body) {
		var size = body.getDimensions(net.minecraft.world.entity.Pose.STANDING);
		double bulk = Math.max(1.0E-3, (double) size.width() * size.width() * size.height());
		return Math.pow(HEAVE_PERSON_BULK / bulk, HEAVE_CURVE);
	}

	/** How far ahead someone {@code share} as light as a person lands, heaved by someone of {@code brawn}. */
	static double heaveReach(double share, int brawn) {
		double reach = Math.clamp(HEAVE_REACH * share, HEAVE_LEAST, HEAVE_MOST);
		return reach * (1.0 + Math.min(HEAVE_BRAWN_MOST, HEAVE_BRAWN * Math.max(0, brawn)));
	}

	/** The stamina a heave of someone {@code share} as light as a person costs. */
	static int heaveCost(double share) {
		return Math.clamp(Math.round(HEAVE_COST / share), HEAVE_COST_LEAST, HEAVE_COST_MOST);
	}

	/**
	 * (Andy, 2026-12-04) Dragging someone, a press of left click lets go of them where they lie ({@link DropDrag}); beside a
	 * wall they're propped up against it.
	 */
	static void letGoDrag(ServerPlayer carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		if (entry == null || entry.hold != DRAG) {
			return;
		}
		end(carrier, entry, Let.SET_DOWN);
		if (entry.carried instanceof LivingEntity body) {
			// (Andy, 2026-11-15) let go beside a wall, they're propped up against it
			DownedLie.prop(body, true);
		}
	}

	/**
	 * A severed part that came away in {@code carrier}'s hand (a rotten limb off a corpse they tried to lift): held at
	 * once, if their arms are free; otherwise it lies where it fell.
	 */
	public static void takePart(ServerPlayer carrier, SeveredPart part) {
		if (!isCarrying(carrier) && !isCarried(carrier) && !Downed.isDowned(carrier) && !KitchenCompat.isCarryingCorpse(carrier) && !carrier.isPassenger()) {
			pickUp(carrier, part);
		}
	}

	static void pickUp(ServerPlayer carrier, Entity target) {
		pickUp(carrier, target, false);
	}

	/**
	 * {@code byTail}: (Andy, 2026-12-13) a small animal taken by the tail (or the hind legs), hung upside down from the right
	 * hand as a fish is ({@link #PART}'s hand, {@link TailHold}).
	 */
	static void pickUp(ServerPlayer carrier, Entity target, boolean byTail) {
		pickUp(carrier, target, byTail, false);
	}

	/**
	 * (Andy 2026-12-16: "you should be able to grab children too, and the animation should be different and how you see enemy
	 * kingdoms or illagers kidnap children") A child villager taken with the F grab ({@code Seize}): slung over your shoulder
	 * ({@link #FIREMAN}), kicking and beating at your back ({@code CarryPose}). Only carried: no throw; set down with a held
	 * right-click on the ground as any person is; a blow that lands on you makes you let go ({@link #snatchHit}), and the
	 * child gets away. Kingdoms hears of it through {@link #SNATCHED_LISTENERS} (the cry, the crime). False if it can't be.
	 */
	public static boolean snatch(ServerPlayer carrier, LivingEntity child) {
		if (!child.isAlive() || !child.isBaby() || !isVillager(child) || isCarried(child) || isCarrying(carrier) || isCarried(carrier)
			|| child.isPassenger() || child.isVehicle() || tooBig(child)) {
			return false;
		}
		pickUp(carrier, child, false, true);
		for (BiConsumer<ServerPlayer, Entity> listener : SNATCHED_LISTENERS) {
			try {
				listener.accept(carrier, child);
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("A snatched listener failed for {}", child, e);
			}
		}
		return true;
	}

	/** Whether {@code entity} is a child snatched with the F grab and carried off now ({@link #snatch}). */
	public static boolean snatched(Entity entity) {
		Player carrier = carrierOf(entity);
		Entry entry = carrier == null ? null : CARRIES.get(carrier.getUUID());
		return entry != null && entry.snatched && entry.carried == entity;
	}

	/** (Andy 2026-12-16, "only if you're hit") A blow lands on {@code carrier}: a child they snatched wriggles free and runs. */
	private static void snatchHit(ServerPlayer carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		if (entry != null && entry.snatched) {
			end(carrier, entry, Let.ESCAPE);
		}
	}

	private static void pickUp(ServerPlayer carrier, Entity target, boolean byTail, boolean snatched) {
		pickUp(carrier, target, byTail, snatched, false);
	}

	private static void pickUp(ServerPlayer carrier, Entity target, boolean byTail, boolean snatched, boolean gripped) {
		boolean flying = flying(carrier);
		boolean light = GravityWeight.lightens(carrier);
		boolean block = CarryBlock.is(target);
		boolean part = target instanceof SeveredPart;
		boolean overhead = (light || gripped) && !block && !part && !com.jaymospowers.fishing.LiveFish.isFish(target)
			&& (light ? GravityWeight.overhead(target) : GravityWeight.outsizesAPerson(target));
		// a web slinger holds whoever it is at its side the whole way, swinging or not (see webHold)
		// (Andy, 2026-12-09: "it was floating instead of sitting in my hand flopping from the tail") a fish hangs by its tail
		// from the right hand, as a head or a limb does
		int hold = snatched ? FIREMAN : part || byTail ? PART : block ? BLOCK : com.jaymospowers.fishing.LiveFish.isFish(target) ? PART : overhead ? OVERHEAD : Powers.of(carrier) == WebPower.INSTANCE ? SHOULDER
			: carrier.getRandom().nextInt(flying ? FLIGHT_HOLDS : FOOT_HOLDS);
		boolean outside = !snatched && !block && !canBeCarried(target) && !willing(carrier, target);
		Entry entry = new Entry(carrier.getUUID(), target, hold, flying, carrier.position(), outside && !gripped && !windCarries(carrier, target) && !webCarries(carrier, target),
			outside && !gripped && windCarries(carrier, target));
		entry.webOnly = outside && !gripped && !windCarries(carrier, target) && webCarries(carrier, target);
		entry.gripOnly = outside && gripped;
		entry.since = carrier.level().getGameTime();
		entry.snatched = snatched;
		CARRIES.put(carrier.getUUID(), entry);
		carrier.setAttached(CARRYING, new Carrying(target.getId(), hold));
		target.setAttached(CARRIED_BY, carrier.getId());
		target.removeAttached(THROWN);
		target.stopRiding();
		com.jaymospowers.wreaths.WreathDeeds.caught(carrier, target, target.fallDistance);
		target.resetFallDistance();
		if (target instanceof ServerPlayer player) {
			player.stopUsingItem();
			ServerPlayNetworking.send(player, new Self(carrier.getId()));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.carried", carrier.getDisplayName()).withStyle(ChatFormatting.GRAY));
		} else if (target instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
		carrier.sendOverlayMessage(Component.translatable(part ? "message.jaymospowers.carry.part" : block ? (CarryBlock.holdsContents(target) ? "message.jaymospowers.carry.container" : "message.jaymospowers.carry.block")
			: byTail ? "message.jaymospowers.carry.by_tail" : overhead ? "message.jaymospowers.carry.lifting" : keptSafe(target) ? "message.jaymospowers.carry.carrying_person"
			: com.jaymospowers.fishing.LiveFish.isFish(target) ? "message.jaymospowers.carry.carrying_fish" : "message.jaymospowers.carry.carrying")
			.withStyle(ChatFormatting.GRAY));
		AttributeInstance speed = carrier.getAttribute(Attributes.MOVEMENT_SPEED);
		// a Gravity user feels no weight at all, and a head or a limb weighs nothing much
		if (speed != null && !light && !part && !SolmereArms.strong(carrier)) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(WEIGHT_ID, -(person(target) ? PLAYER_WEIGHT : block ? BLOCK_WEIGHT : ANIMAL_WEIGHT),
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		ServerLevel level = carrier.level();
		level.playSound(null, carrier.getX(), carrier.getY(), carrier.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
		level.playSound(null, carrier.getX(), carrier.getY(), carrier.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.5F, 0.6F);
		if (overhead) {
			// hauled up, and its weight drops away
			level.playSound(null, carrier.getX(), carrier.getY(), carrier.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.6F, 0.6F);
			level.playSound(null, carrier.getX(), carrier.getY() + 2.0, carrier.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.35F, 1.6F);
		}
		if (!block && !part) {
			for (BiConsumer<ServerPlayer, Entity> listener : PICKED_UP_LISTENERS) {
				listener.accept(carrier, target);
			}
		}
	}

	// ---- letting go

	private static void release(ServerPlayer carrier, boolean toss) {
		Entry entry = CARRIES.get(carrier.getUUID());
		if (entry == null) {
			return;
		}
		if (toss && entry.snatched) {
			// (Andy 2026-12-16) a snatched child is only carried: never thrown
			return;
		}
		if (entry.hold == PART && entry.carried instanceof SeveredPart part) {
			// Andy (2026-12-18: "thrown with rmb or hold and placed with shift right click"; his picks) a head, a limb in the
			// hand: right-click winds up a throw that goes when it's let go, a tap a short toss (letGoThrow), and Shift +
			// right-click sets it down on the block looked at. No plain drop
			if (toss) {
				windPart(carrier);
			} else {
				placePart(carrier, entry, part);
			}
			return;
		}
		if (toss && inArms(entry)) {
			// Andy (2026-12-18: "right click tap set down, right click hold throw"; his picks) someone in your arms: right-click
			// held winds up, and what it does is told when it's let go (letGoThrow): a tap sets them down, a hold throws.
			// (Andy, 2026-11-29) a hold someone else takes comes first: cutting a tied body free in your arms
			for (java.util.function.BiPredicate<ServerPlayer, Entity> use : HELD_USES) {
				try {
					if (use.test(carrier, entry.carried)) {
						HELD_USED.add(carrier.getUUID());
						return;
					}
				} catch (RuntimeException e) {
					JaymosPowers.LOGGER.warn("A carry's held use failed for {}", entry.carried, e);
				}
			}
			windPart(carrier);
			return;
		}
		if (toss && entry.hold != DRAG) {
			// (Andy, 2026-11-20) a throw is held for, not clicked; it goes when it's let go (letGoThrow)
			woundUp(carrier, entry);
			return;
		}
		if (entry.hold == DRAG) {
			// Andy (2026-12-04): "when dragging right click heaves them a bit infront of you, scaling with weight, shift right
			// click is the transition into the arms". One click each, no wind-up (a left click lets go: DropDrag)
			if (toss) {
				hoist(carrier, entry);
			} else {
				// (Andy's pick) right-click held charges the heave; it goes when it's let go (letGoThrow)
				chargeHeave(carrier, entry);
			}
			return;
		}
		if (!toss) {
			// (Andy, 2026-11-29) a hold someone else takes: cutting a tied body free in your arms
			for (java.util.function.BiPredicate<ServerPlayer, Entity> use : HELD_USES) {
				try {
					if (use.test(carrier, entry.carried)) {
						SETTING_DOWN.remove(carrier.getUUID());
						return;
					}
				} catch (RuntimeException e) {
					JaymosPowers.LOGGER.warn("A carry's held use failed for {}", entry.carried, e);
				}
			}
		}
		if (!toss && keptSafe(entry.carried) && !settingDown(carrier, entry)) {
			// (Andy, 2026-11-27: "you shouldnt be able to drop them") a person is set down with a held right-click, feet on the ground
			return;
		}
		if (!toss && CarryBlock.is(entry.carried)) {
			// (0.18.49) a space pod part looked at a pod goes onto the pod (the display is gone then, so nothing is put in the world)
			switch (com.jaymospowers.power.zfighter.pod.PodParts.tryAttach(carrier, entry.carried)) {
				case DONE -> {
					end(carrier, entry, Let.SET_DOWN);
					return;
				}
				case REFUSED -> {
					return;
				}
				default -> {
				}
			}
			// (0.13.11) a block goes straight into the free spot looked at; with no room there, it stays in your arms
			net.minecraft.core.BlockPos spot = CarryBlock.placeSpot(carrier, entry.carried);
			if (spot == null) {
				carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.no_room").withStyle(net.minecraft.ChatFormatting.GRAY));
				return;
			}
			entry.placeAt = spot;
			end(carrier, entry, Let.PLACE);
			return;
		}
		if (!toss && entry.carried instanceof LivingEntity body) {
			// (Andy, 2026-11-15: "other players should be able to place them on the wall") someone downed, set down looking
			// at a wall, is sat against it
			Vec3 spot = DownedLie.propSpot(carrier, body);
			if (spot != null) {
				entry.propAt = spot;
				end(carrier, entry, Let.PLACE);
				DownedLie.prop(body, false);
				return;
			}
		}
		// a chest is only ever set down, never thrown; a person is laid down, never dropped
		end(carrier, entry, toss && !CarryBlock.holdsContents(entry.carried) ? Let.THROW : keptSafe(entry.carried) ? Let.LAY : Let.DROP);
	}

	/**
	 * (Andy, 2026-11-27) One more beat of plain right-click held while carrying a person ({@link #keptSafe}): true once it's
	 * been held {@link #SET_DOWN_TICKS} with the carrier's feet on the ground. In the air (flying, in Vapour Form, mid-jump)
	 * they're kept hold of, and told so. Until then a bar fills.
	 */
	private static boolean settingDown(ServerPlayer carrier, Entry entry) {
		long now = carrier.level().getGameTime();
		if (!carrier.onGround() && !carrier.isInWater() && !carrier.isPassenger()) {
			SETTING_DOWN.remove(carrier.getUUID());
			carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.land_first", entry.carried.getDisplayName())
				.withStyle(ChatFormatting.GRAY));
			return false;
		}
		long[] hold = SETTING_DOWN.get(carrier.getUUID());
		if (hold == null || now - hold[1] > WIND_UP_GRACE) {
			hold = new long[] {now, now};
			SETTING_DOWN.put(carrier.getUUID(), hold);
		}
		hold[1] = now;
		long held = now - hold[0];
		if (held >= SET_DOWN_TICKS) {
			SETTING_DOWN.remove(carrier.getUUID());
			return true;
		}
		// (Andy, 2026-12-08: "no more progress bars": the body shows it, no bar)
		return false;
	}

	/** Whether {@code entity} is held clear of harm from the ground: carried, dragged or slung, or still settling after ({@link #keptSafe} only). */
	public static boolean sheltered(Entity entity) {
		return isCarried(entity) && keptSafe(entity) || SETTLING.containsKey(entity.getUUID());
	}

	/** Harm a body takes from the ground and the world around it: a fall, being pressed into a block or a crowd, hitting a wall flying. */
	static boolean groundHarm(net.minecraft.world.damagesource.DamageSource source) {
		return source.is(net.minecraft.world.damagesource.DamageTypes.FALL) || source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)
			|| source.is(net.minecraft.world.damagesource.DamageTypes.CRAMMING) || source.is(net.minecraft.world.damagesource.DamageTypes.FLY_INTO_WALL);
	}

	/**
	 * (Andy, 2026-11-27) The carrier was moved some other way than walking (teleported, through a portal, a sudden lurch past
	 * the leash): whoever they carry comes along to their feet, into the other world too. False if they couldn't be.
	 */
	private static boolean bringAlong(ServerPlayer carrier, Entry entry) {
		Entity carried = entry.carried;
		ServerLevel to = carrier.level();
		Vec3 at = carrier.position();
		if (carried instanceof ServerPlayer player) {
			player.teleportTo(to, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), false);
			GRACE.put(player.getUUID(), to.getGameTime() + RELEASE_GRACE_TICKS);
			return player.level() == to;
		}
		if (carried.level() == to) {
			carried.setPos(at.x, at.y, at.z);
			carried.setDeltaMovement(Vec3.ZERO);
			carried.resetFallDistance();
			return true;
		}
		Entity moved = carried.teleport(new net.minecraft.world.level.portal.TeleportTransition(to, at, Vec3.ZERO, carried.getYRot(), 0.0F,
			net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
		if (moved == null || moved.level() != to) {
			return false;
		}
		if (moved != carried) {
			entry.carried = moved;
			moved.setAttached(CARRIED_BY, carrier.getId());
			carrier.setAttached(CARRYING, new Carrying(moved.getId(), entry.hold));
		}
		moved.resetFallDistance();
		return true;
	}

	/** (Andy, 2026-11-27) The carrier can't hold them any more (gone, downed, their power gone): a person is laid down, anything else dropped. */
	private static Let letFall(Entry entry) {
		return keptSafe(entry.carried) ? Let.LAY : Let.DROP;
	}

	/**
	 * (Andy, 2026-11-20: "throwing needs to be more deliberate") One more beat of sneak + right-click held while carrying
	 * (the client sends one every 4 ticks of the hold): true once the wind-up is full, {@link #THROW_TICKS} for a throw or
	 * {@link #HOIST_TICKS} to heave someone dragged up into the arms; a throw's wind-up only counts from {@link #THROW_READY}
	 * after they were taken up. Until then a bar fills.
	 */
	/** The sneak + right-click held while carrying was let go: thrown now, by how long it was held. */
	private static void letGoThrow(ServerPlayer carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		long[] wind = WIND_UPS.remove(carrier.getUUID());
		if (HELD_USED.remove(carrier.getUUID())) {
			// the hold went to something else (a tied body cut free in your arms)
			return;
		}
		if (entry == null || wind == null) {
			return;
		}
		long now = carrier.level().getGameTime();
		long held = wind[1] - wind[0] + (now - wind[1] <= WIND_UP_GRACE ? now - wind[1] : 0L);
		if (entry.hold == PART && entry.carried instanceof SeveredPart) {
			// (Andy's picks, 2026-12-18) a tap tosses it a short way, a hold throws it harder, full at THROW_TICKS
			if (now - wind[1] <= WIND_UP_GRACE) {
				entry.throwShare = Mth.clampedMap(held, 0L, THROW_TICKS, PART_TAP_SHARE, 1.0);
				end(carrier, entry, Let.THROW);
			}
			return;
		}
		if (entry.hold == DRAG) {
			// a heave's charge let go: it goes now, as far as it was charged; (Andy's picks, 2026-12-18: "tap lets go, hold
			// heaves") a tap lets go of them where they lie
			if (now - wind[1] <= WIND_UP_GRACE) {
				if (held < TAP_TICKS) {
					letGoDrag(carrier);
				} else {
					heave(carrier, entry, heaveCharge(held));
				}
			}
			return;
		}
		if (inArms(entry)) {
			// Andy's picks (2026-12-18: "Hold winds up, let go throws: harder the longer, full at 1 s. Let go before a quarter
			// second and it's a tap (set down). For a person, the hold must pass half a second before it's a throw")
			if (now - wind[1] > WIND_UP_GRACE) {
				return;
			}
			int tap = keptSafe(entry.carried) ? PERSON_TAP_TICKS : TAP_TICKS;
			if (held < tap || entry.snatched || CarryBlock.holdsContents(entry.carried)) {
				setDown(carrier, entry);
				return;
			}
			entry.throwShare = Mth.clampedMap(held, tap, THROW_TICKS, THROW_MIN_SHARE, 1.0);
			end(carrier, entry, Let.THROW);
			return;
		}
		if (now - entry.since < THROW_READY || held < THROW_MIN_TICKS) {
			return;
		}
		entry.throwShare = Mth.clampedMap(held, THROW_MIN_TICKS, THROW_TICKS, THROW_MIN_SHARE, 1.0);
		end(carrier, entry, CarryBlock.holdsContents(entry.carried) ? Let.DROP : Let.THROW);
	}

	/**
	 * Andy (2026-12-04 picks: "Held, it charges: the longer you hold, the further they go, up to their weight's reach").
	 * Dragging someone, right-click held winds up a heave: each repeat of the hold comes here and fills the bar, full at
	 * {@link #HEAVE_CHARGE_TICKS}; it goes when the hold is let go ({@link #letGoThrow}).
	 */
	private static void chargeHeave(ServerPlayer carrier, Entry entry) {
		long now = carrier.level().getGameTime();
		long[] wind = WIND_UPS.get(carrier.getUUID());
		if (wind == null || now - wind[1] > WIND_UP_GRACE) {
			wind = new long[] {now, now};
			WIND_UPS.put(carrier.getUUID(), wind);
		}
		wind[1] = now;
		// (Andy, 2026-12-08: "no more progress bars": the body shows it, no bar)
	}

	/** How much of its full reach a heave charged for {@code held} ticks goes: {@link #HEAVE_TAP_SHARE} for a tap, all of it at {@link #HEAVE_CHARGE_TICKS}. */
	static double heaveCharge(long held) {
		return Mth.clampedMap(held, 0.0, HEAVE_CHARGE_TICKS, HEAVE_TAP_SHARE, 1.0);
	}

	/** A heave's charge: full after this long held (ticks), and what a tap of it still does. */
	static final int HEAVE_CHARGE_TICKS = 16;
	static final double HEAVE_TAP_SHARE = 0.25;

	private static boolean woundUp(ServerPlayer carrier, Entry entry) {
		long now = carrier.level().getGameTime();
		boolean heave = entry.hold == DRAG;
		long[] wind = WIND_UPS.get(carrier.getUUID());
		if (wind == null || now - wind[1] > WIND_UP_GRACE || !heave && now - entry.since < THROW_READY) {
			// a fresh hold (or still too soon after the lift: it starts counting once they're settled in your arms)
			wind = new long[] {now, now};
			WIND_UPS.put(carrier.getUUID(), wind);
		}
		wind[1] = now;
		int need = heave ? HOIST_TICKS : THROW_TICKS;
		long held = now - wind[0];
		if (heave && held >= need) {
			WIND_UPS.remove(carrier.getUUID());
			return true;
		}
		// (Andy, 2026-12-08: "no more progress bars": the body shows it, no bar)
		return false;
	}

	/**
	 * (Andy's picks, 2026-12-18) Right-click let go sooner than this (ticks) with a body in your arms is a tap: it sets them
	 * down; a person ({@link #keptSafe}) takes {@link #PERSON_TAP_TICKS}, so a slow tap never throws them. Dragging, a tap lets go.
	 */
	public static final int TAP_TICKS = 5, PERSON_TAP_TICKS = 10;
	/** Carriers whose right-click hold went to a held use ({@link #HELD_USES}): its let-go does nothing. */
	private static final Set<UUID> HELD_USED = new java.util.HashSet<>();

	/**
	 * Whether {@code entry} is a body held in the arms (Andy's picks, 2026-12-18: tap sets down, hold throws, Shift + right
	 * click opens the menu): anyone or anything carried, not a head or a limb in the hand, a block, a fish or a tail grab,
	 * nor someone dragged.
	 */
	private static boolean inArms(Entry entry) {
		return entry.hold != DRAG && entry.hold != PART && entry.hold != BLOCK && !CarryBlock.is(entry.carried)
			&& !com.jaymospowers.fishing.LiveFish.isFish(entry.carried);
	}

	/** Whether {@code player} holds someone in their arms ({@link #inArms}), both for the client's clicks and the menu. */
	public static boolean holdsInArms(Player player) {
		Carrying carrying = player.getAttached(CARRYING);
		if (carrying == null || carrying.hold() == DRAG || carrying.hold() == PART || carrying.hold() == BLOCK) {
			return false;
		}
		Entity held = player.level().getEntity(carrying.target());
		return held != null && !CarryBlock.is(held) && !com.jaymospowers.fishing.LiveFish.isFish(held);
	}

	/** What {@code player} holds in their arms or drags (by {@link Carry}), for the body menu ({@link BodyMenu#openHeld}); null for none. */
	public static @Nullable Entity heldBy(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		return entry != null && (inArms(entry) || entry.hold == DRAG) ? entry.carried : null;
	}

	/** Whether {@code player} holds {@code body} in their arms (not dragged). */
	public static boolean inArmsOf(ServerPlayer player, Entity body) {
		Entry entry = CARRIES.get(player.getUUID());
		return entry != null && entry.carried == body && inArms(entry);
	}

	/** Whether {@code player} drags {@code body}. */
	public static boolean dragging(ServerPlayer player, Entity body) {
		Entry entry = CARRIES.get(player.getUUID());
		return entry != null && entry.carried == body && entry.hold == DRAG;
	}

	/**
	 * Andy's picks (2026-12-18: "Set down on the block you look at if it's in reach, otherwise laid down in front of you.
	 * Laid down gently, never dropped from your arms. In the air you're told to land first"). Someone downed set down at a
	 * wall still sits against it. True if they were set down.
	 */
	static boolean setDown(ServerPlayer carrier, Entry entry) {
		if (!carrier.onGround() && !carrier.isInWater() && !carrier.isPassenger()) {
			carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.land_first", entry.carried.getDisplayName())
				.withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (entry.carried instanceof LivingEntity body) {
			Vec3 spot = DownedLie.propSpot(carrier, body);
			if (spot != null) {
				entry.propAt = spot;
				end(carrier, entry, Let.PLACE);
				DownedLie.prop(body, false);
				return true;
			}
		}
		Vec3 eye = carrier.getEyePosition();
		net.minecraft.world.phys.BlockHitResult hit = carrier.level().clip(new net.minecraft.world.level.ClipContext(eye,
			eye.add(carrier.getViewVector(1.0F).scale(carrier.blockInteractionRange())), net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, carrier));
		entry.layAt = null;
		if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			net.minecraft.core.Direction face = hit.getDirection();
			Vec3 at = hit.getLocation();
			Vec3 spot = face == net.minecraft.core.Direction.UP ? at.add(0.0, 0.05, 0.0)
				: face == net.minecraft.core.Direction.DOWN ? null
				: at.add(face.getStepX() * (entry.carried.getBbWidth() / 2.0 + 0.1), 0.0, face.getStepZ() * (entry.carried.getBbWidth() / 2.0 + 0.1));
			if (spot != null && carrier.level().noCollision(entry.carried, entry.carried.getBoundingBox().move(spot.subtract(entry.carried.position())))) {
				entry.layAt = spot;
			}
		}
		end(carrier, entry, Let.LAY);
		return true;
	}

	/** (Andy's picks, 2026-12-18) The body menu's Set down on someone in {@code player}'s arms ({@link #setDown}). */
	public static boolean setDownChosen(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		return entry != null && inArms(entry) && setDown(player, entry);
	}

	/** (Andy's picks, 2026-12-18) The body menu's Throw: someone in your arms thrown as far as a full wind-up throws them. */
	public static boolean throwChosen(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		if (entry == null || !inArms(entry) || entry.snatched || CarryBlock.holdsContents(entry.carried)) {
			return false;
		}
		entry.throwShare = 1.0;
		end(player, entry, Let.THROW);
		return true;
	}

	/** Whether the body menu offers Throw on what {@code player} holds in their arms. */
	public static boolean offersThrow(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		return entry != null && inArms(entry) && !entry.snatched && !CarryBlock.holdsContents(entry.carried);
	}

	/** Whether the body menu offers Drag instead on what {@code player} holds in their arms: someone downed or held fast. */
	public static boolean offersDragInstead(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		return entry != null && inArms(entry) && entry.carried instanceof LivingEntity body && !entry.snatched
			&& (draggable(body) || heldFast(body) && dragShaped(body)) && !GravityWeight.lightens(player) && !flying(player);
	}

	/** (Andy's picks, 2026-12-18) The body menu's Drag instead: lowered from your arms and taken by the shoulder. */
	public static boolean dragInsteadChosen(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		if (entry == null || !offersDragInstead(player)) {
			return false;
		}
		Entity body = entry.carried;
		end(player, entry, Let.SET_DOWN);
		REGRAB.remove(body.getUUID());
		drag(player, body);
		return true;
	}

	/** (Andy's picks, 2026-12-18) The body menu's Lift on someone {@code player} drags: up into the arms (as the old Shift + right-click did). */
	public static boolean liftFromDragChosen(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		if (entry == null || entry.hold != DRAG) {
			return false;
		}
		hoist(player, entry);
		return true;
	}

	/** The body menu's Throw on someone {@code player} drags: heaved as far as a full charge goes. */
	public static boolean heaveChosen(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		if (entry == null || entry.hold != DRAG) {
			return false;
		}
		heave(player, entry, 1.0);
		return true;
	}

	/** The body menu's Let go on someone {@code player} drags: left where they lie. */
	public static boolean letGoChosen(ServerPlayer player) {
		Entry entry = CARRIES.get(player.getUUID());
		if (entry == null || entry.hold != DRAG) {
			return false;
		}
		letGoDrag(player);
		return true;
	}

	/**
	 * The body menu's own rows on someone in {@code player}'s arms or dragged (revive, untie...) set them down (or let go)
	 * first (Andy's picks, 2026-12-18). False if they couldn't be (in the air): the row isn't begun.
	 */
	public static boolean putDownFor(ServerPlayer player, Entity body) {
		Entry entry = CARRIES.get(player.getUUID());
		if (entry == null || entry.carried != body) {
			return true;
		}
		if (entry.hold == DRAG) {
			letGoDrag(player);
			return true;
		}
		return inArms(entry) && setDown(player, entry);
	}

	/** (Andy's picks, 2026-12-18) A tap of right-click with a head or a limb in hand throws it this share of a full throw. */
	static final double PART_TAP_SHARE = 0.5;

	/** One more beat of right-click held with a head or a limb in hand: its throw's wind-up, let go in {@link #letGoThrow}. */
	private static void windPart(ServerPlayer carrier) {
		long now = carrier.level().getGameTime();
		long[] wind = WIND_UPS.get(carrier.getUUID());
		if (wind == null || now - wind[1] > WIND_UP_GRACE) {
			wind = new long[] {now, now};
			WIND_UPS.put(carrier.getUUID(), wind);
		}
		wind[1] = now;
	}

	/**
	 * Andy's picks (2026-12-18: "Set down on the block you look at (within reach), upright and facing you. On the air,
	 * nothing happens. A head on a head mount on a wall mounts as it does now"). Shift + right-click with a head or a limb in
	 * hand: a head looked at a wall goes up on it ({@link #mountHead}); otherwise it's stood on the block looked at, turned
	 * to face {@code carrier} (just off a side or under a ceiling it drops to the ground there, still upright). At the air, or
	 * past reach, it stays in hand.
	 */
	private static void placePart(ServerPlayer carrier, Entry entry, SeveredPart part) {
		if (mountHead(carrier, entry, part)) {
			return;
		}
		Vec3 eye = carrier.getEyePosition();
		net.minecraft.world.phys.BlockHitResult hit = carrier.level().clip(new net.minecraft.world.level.ClipContext(eye,
			eye.add(carrier.getViewVector(1.0F).scale(carrier.blockInteractionRange())), net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, carrier));
		if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return;
		}
		net.minecraft.core.Direction face = hit.getDirection();
		Vec3 at = hit.getLocation();
		double width = part.getBbWidth() / 2.0 + 0.02;
		Vec3 spot = switch (face) {
			case UP -> at.add(0.0, 0.01, 0.0);
			case DOWN -> at.add(0.0, -part.getBbHeight() - 0.02, 0.0);
			default -> at.add(face.getStepX() * width, -part.getBbHeight() / 2.0, face.getStepZ() * width);
		};
		if (!carrier.level().noBlockCollision(part, part.getBoundingBox().move(spot.subtract(part.position())).deflate(1.0E-3))) {
			carrier.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.no_room").withStyle(ChatFormatting.GRAY));
			return;
		}
		end(carrier, entry, Let.SET_DOWN);
		part.standAt(spot, carrier.getYRot() + 180.0F);
		ServerLevel level = carrier.level();
		level.playSound(null, spot.x, spot.y, spot.z, part.bareBone() ? SoundEvents.BONE_BLOCK_PLACE : SoundEvents.ARMOR_EQUIP_LEATHER.value(),
			SoundSource.PLAYERS, 0.7F, 0.9F);
		carrier.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
	}

	/**
	 * (0.19.62) A head set down looking at a wall goes up on it as a trophy; (Andy's Butchery picks) on Jaymo's Kitchen's
	 * head mount, square in the middle of the plaque. False if it isn't a head or there's no wall in reach.
	 */
	private static boolean mountHead(ServerPlayer carrier, Entry entry, SeveredPart head) {
		if (head.part() != Dismember.HEAD) {
			return false;
		}
		net.minecraft.world.phys.BlockHitResult wall = carrier.level().clip(new net.minecraft.world.level.ClipContext(carrier.getEyePosition(),
			carrier.getEyePosition().add(carrier.getViewVector(1.0F).scale(TROPHY_REACH)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, carrier));
		if (wall.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || !wall.getDirection().getAxis().isHorizontal()) {
			return false;
		}
		Vec3 out = Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i());
		Vec3 at = wall.getLocation();
		if (HEAD_MOUNT.equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(carrier.level().getBlockState(wall.getBlockPos()).getBlock()))) {
			Vec3 middle = Vec3.atCenterOf(wall.getBlockPos());
			at = new Vec3(out.x != 0.0 ? at.x : middle.x, middle.y, out.z != 0.0 ? at.z : middle.z);
		}
		end(carrier, entry, Let.SET_DOWN);
		head.mountOn(at.add(out.scale(TROPHY_OFF_WALL)), (float) Math.toDegrees(Math.atan2(-out.x, out.z)));
		carrier.level().playSound(null, head.getX(), head.getY(), head.getZ(), SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 0.8F, 0.8F);
		return true;
	}

	private static void struggle(ServerPlayer player) {
		Entry entry = null;
		for (Entry e : CARRIES.values()) {
			if (e.carried == player) {
				entry = e;
				break;
			}
		}
		if (player.hasAttached(com.jaymospowers.core.wounds.Downed.KNOCKED)) {
			// (out cold: nothing to struggle with, and nothing said; sneak spammed is the hidden way round, CarriedOut)
			return;
		}
		if (entry == null) {
			if (com.jaymospowers.core.wounds.WakeUp.carried(player)) {
				// (carried in over a shoulder, WakeUp: struggled free once the eyes are open)
				com.jaymospowers.core.wounds.WakeUp.struggle(player);
				return;
			}
			// out of step: tell the client it's free
			ServerPlayNetworking.send(player, new Self(-1));
			return;
		}
		if (entry.npc != null && (com.jaymospowers.core.wounds.Downed.isDowned(player) || entry.snatched)) {
			// (Andy's picks, 2026-12-17) a captor's shoulder, awake: enough struggling close together and he drops them; (Andy's
			// carry pick c6) a guard's the same, and so is one who carries them off up on their feet (npcSnatch)
			if (com.jaymospowers.core.wounds.CarriedOut.struggled(player)) {
				STRUGGLED_FREE.put(player.getUUID(), player.level().getGameTime());
				endNpc(entry);
			}
			return;
		}
		long now = player.level().getGameTime();
		if (now < STRUGGLE_READY.getOrDefault(player.getUUID(), 0L)) {
			return;
		}
		if (!canStruggle(player)) {
			STRUGGLE_READY.put(player.getUUID(), now + STRUGGLE_COOLDOWN);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.carry.cant_struggle").withStyle(ChatFormatting.GRAY));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 0.5F);
			return;
		}
		if (entry.npc != null) {
			endNpc(entry);
			return;
		}
		end(player.level().getServer().getPlayerList().getPlayer(entry.carrier), entry, Let.ESCAPE);
	}

	/** The player {@code carrier} has in their arms, if it's a player. */
	public static @Nullable ServerPlayer carriedPlayer(ServerPlayer carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		return entry != null && entry.carried instanceof ServerPlayer player ? player : null;
	}

	/** Whoever (or whatever) this carrier holds in their arms, if anyone (not one they drag). For {@link Sling}. */
	static @Nullable Entity held(ServerPlayer carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		return entry == null || entry.npc != null || entry.hold == DRAG ? null : entry.carried;
	}

	/**
	 * The carry ends with the body handed on ({@link Sling} slings it over a horse): no put-down, no push, it stays where it is
	 * and the caller says where it goes next. The carrier is free of the weight.
	 */
	static void handOver(ServerPlayer carrier) {
		Entry entry = CARRIES.remove(carrier.getUUID());
		if (entry == null) {
			return;
		}
		carrier.removeAttached(CARRYING);
		AttributeInstance speed = carrier.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(WEIGHT_ID);
		}
		entry.carried.removeAttached(CARRIED_BY);
	}

	/** A player the server moved itself ({@link Sling} sets them down) isn't checked for moving too fast until {@code now} plus a moment. */
	static void grace(ServerPlayer player, long now) {
		GRACE.put(player.getUUID(), now + RELEASE_GRACE_TICKS);
	}

	/** The carrier loses their grip: whatever they hold drops with their momentum, as if let go. */
	public static void slip(ServerPlayer carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		if (entry != null) {
			end(carrier, entry, letFall(entry));
		}
	}

	/** Ends a carry: forgets it, lifts the weight, and puts the body down the way it was let go. */
	/** (0.20.103) A throw's own speed (b/t): along {@code thrower}'s look, a little up, by its lightness and their brawn. */
	static Vec3 fling(Player thrower, Entity thrown, double speed) {
		int brawn = Math.min(BRAWN_THROW_MAX, KitchenCompat.brawn(thrower));
		// how heavy it is: a person goes a few blocks, a cricket far
		double scale = ThrowWeight.throwScale(thrown);
		// (on the heavy ground of the joined land it goes less far by as much as it's heavier)
		double fast = speed * scale * (1.0 + BRAWN_THROW * brawn) / Math.sqrt(com.jaymospowers.power.zfighter.pangaea.PangaeaRules.weight(thrower));
		if (SolmereArms.strong(thrower)) {
			fast *= STRONG_THROW;
		} else if (com.jaymospowers.power.zfighter.solmere.SolmereCameDown.taught(thrower)) {
			fast *= com.jaymospowers.power.zfighter.solmere.SolmereCameDown.THROW;
		}
		return thrower.getViewVector(1.0F).scale(fast).add(0.0, THROW_LIFT * Math.sqrt(scale), 0.0);
	}

	private static void end(@Nullable ServerPlayer carrier, Entry entry, Let how) {
		CARRIES.remove(entry.carrier);
		Entity carried = entry.carried;
		if (carrier != null) {
			carrier.removeAttached(CARRYING);
			AttributeInstance speed = carrier.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.removeModifier(WEIGHT_ID);
			}
		}
		carried.removeAttached(CARRIED_BY);
		if (carried.isRemoved() || !carried.isAlive() || !(carried.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		REGRAB.put(carried.getUUID(), now + (carried instanceof SeveredPart ? PART_REGRAB_TICKS : REGRAB_TICKS));
		if (carrier != null) {
			SETTING_DOWN.remove(carrier.getUUID());
		}
		if (how != Let.THROW && how != Let.HEAVE && how != Let.ESCAPE && keptSafe(carried)) {
			// (Andy, 2026-11-27) set down, let go or slipped: no fall or wall hurts them till they've lain on the ground a moment
			SETTLING.put(carried.getUUID(), new long[] {now, 0L});
		}
		Vec3 at = carried.position();
		Vec3 velocity = Vec3.ZERO;
		// ((0.19.55) a dragged body is let go where it lies)
		if (carrier != null && carrier.level() == level && how != Let.SET_DOWN && entry.hold != DRAG) {
			float yaw = carrier.getYRot() * Mth.DEG_TO_RAD;
			Vec3 ahead = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
			Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
			Vec3 momentum = carrier.position().subtract(entry.lastCarrierPos);
			if (momentum.lengthSqr() > TELEPORT_JUMP * TELEPORT_JUMP) {
				momentum = Vec3.ZERO;
			}
			double[] offset = RELEASE_AT[Math.clamp(entry.hold, 0, RELEASE_AT.length - 1)];
			double forward = offset[2] + (entry.hold == OVERHEAD ? carried.getBbWidth() * OVERHEAD_RELEASE_PER_WIDTH : 0.0);
			at = carrier.position().add(right.scale(offset[0])).add(0.0, offset[1], 0.0).add(ahead.scale(forward));
			AABB box = carried.getBoundingBox().move(at.subtract(carried.position()));
			if (!level.noCollision(carried, box)) {
				at = carrier.position();
			}
			velocity = switch (how) {
				case DROP -> momentum.add(ahead.scale(DROP_AHEAD)).add(0.0, DROP_UP, 0.0);
				// (0.20.103) along the look, further the lighter it is and the stronger you are
				case THROW -> momentum.multiply(1.0, 0.0, 1.0).add(fling(carrier, carried,
					(entry.hold == OVERHEAD ? HEAVE_SPEED : THROW_SPEED) * entry.throwShare));
				case ESCAPE -> momentum.multiply(1.0, 0.0, 1.0).add(ahead.scale(-ESCAPE_BACK)).add(0.0, ESCAPE_UP, 0.0);
				default -> Vec3.ZERO;
			};
			if (how == Let.ESCAPE) {
				at = carrier.position().add(ahead.scale(-0.4)).add(0.0, 0.2, 0.0);
				if (!level.noCollision(carried, carried.getBoundingBox().move(at.subtract(carried.position())))) {
					at = carrier.position();
				}
			}
		}
		if (how == Let.HEAVE) {
			// (Andy, 2026-12-04) heaved from where they lay, a hair off the ground so they don't catch on it
			velocity = entry.heaveSpeed;
			Vec3 up = at.add(0.0, HEAVE_RAISE, 0.0);
			if (level.noCollision(carried, carried.getBoundingBox().move(up.subtract(carried.position())))) {
				at = up;
			}
			carried.setAttached(THROWN, now);
		}
		if (how == Let.LAY && entry.layAt != null) {
			// (Andy's picks, 2026-12-18) on the block looked at, set down by a tap
			at = entry.layAt;
			velocity = Vec3.ZERO;
		}
		if (how == Let.PLACE && entry.propAt != null) {
			// sat against the wall it was set down at (DownedLie#propSpot)
			at = entry.propAt;
		}
		if (how == Let.THROW) {
			carried.setAttached(THROWN, now);
			if (carried instanceof SeveredPart part && carrier != null) {
				// (Andy: "thrown limbs should deal damage") it strikes what it flies into
				part.hurled(carrier);
			}
		}
		carried.resetFallDistance();
		if (CarryBlock.is(carried)) {
			// it goes back into the world: into the spot looked at, or as a falling block ahead of the carrier
			at = how == Let.PLACE && entry.placeAt != null && carrier != null
				? CarryBlock.place(level, carried, carrier, entry.placeAt)
				: CarryBlock.land(level, carried, carrier != null && carrier.level() == level && how != Let.SET_DOWN ? carrier : null, velocity);
		} else if (carried instanceof ServerPlayer player) {
			GRACE.put(player.getUUID(), now + RELEASE_GRACE_TICKS);
			ServerPlayNetworking.send(player, new Self(-1));
			player.connection.teleport(new PositionMoveRotation(at, velocity, player.getYRot(), player.getXRot()), Set.of());
			if (how == Let.THROW) {
				// limp from the moment they leave your hands: Kitchen's ragdoll flies, tumbles and lands, and they get up
				// as after any knock (the client carries on with the speed it was just given, so send the rest)
				KitchenCompat.knockLimp(player, velocity.x * (1.0 - LIMP_CARRY_SHARE), velocity.y, velocity.z * (1.0 - LIMP_CARRY_SHARE));
			}
		} else {
			carried.setPos(at.x, at.y, at.z);
			carried.setDeltaMovement(velocity);
			carried.syncVelocity = true;
			if (com.jaymospowers.fishing.LiveFish.isFish(carried)) {
				com.jaymospowers.fishing.LiveFish.letGo(carrier, carried, how == Let.THROW, how == Let.DROP);
			}
		}
		if (how == Let.THROW && entry.hold == OVERHEAD) {
			// a heave: a heavy grunt of a swing, and the weight coming back as it leaves your hands
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9F, 0.55F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.PLAYERS, 0.5F, 0.7F);
		}
		if (carrier != null && how != Let.ESCAPE && !CarryBlock.is(carried) && !(carried instanceof SeveredPart)) {
			// (0.18.45) Kingdoms hears of it: a villager set down where it's safe, or flung
			// (a heave lands them as a throw does, Andy's pick: so it's heard of as one)
			for (BiConsumer<ServerPlayer, Entity> listener : how == Let.THROW || how == Let.HEAVE ? THROWN_LISTENERS : SET_DOWN_LISTENERS) {
				listener.accept(carrier, carried);
			}
			if (how == Let.THROW || how == Let.HEAVE) {
				ZFighterImpact.thrown(carried, carrier);
			}
		}
		switch (how) {
			case THROW -> level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 0.8F);
			case DROP -> level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, 1.0F);
			case LAY -> level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 0.8F);
			case HEAVE -> {
				level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.7F, 0.7F);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, 0.8F);
			}
			case ESCAPE -> level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.6F, 1.2F);
			default -> {
			}
		}
	}

	// ---- every tick

	private static void tick(MinecraftServer server) {
		lifts(server);
		if (!CARRIES.isEmpty()) {
			for (Entry entry : List.copyOf(CARRIES.values())) {
				tickCarry(server, entry);
			}
		}
		if (!SETTLING.isEmpty()) {
			settle(server);
		}
		if (!SETTING_DOWN.isEmpty()) {
			long now = server.overworld().getGameTime();
			SETTING_DOWN.values().removeIf(hold -> now - hold[1] > WIND_UP_GRACE);
		}
		if (!GRACE.isEmpty() || !REGRAB.isEmpty() || !STRUGGLE_READY.isEmpty()) {
			long now = server.overworld().getGameTime();
			GRACE.values().removeIf(until -> until < now);
			REGRAB.values().removeIf(until -> until < now);
			STRUGGLE_READY.values().removeIf(until -> until < now);
		}
	}

	/**
	 * (Andy, 2026-11-27) Those set down or let go: settled once they've lain on the ground {@link #SETTLE_TICKS} (any fall
	 * that ended there was spared them), or after {@link #SETTLE_MOST} at the longest.
	 */
	private static void settle(MinecraftServer server) {
		for (var it = SETTLING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Entity body = null;
			for (ServerLevel level : server.getAllLevels()) {
				body = level.getEntity(e.getKey());
				if (body != null) {
					break;
				}
			}
			long[] settling = e.getValue();
			if (body == null || !body.isAlive() || isCarried(body) || body.level().getGameTime() - settling[0] > SETTLE_MOST) {
				it.remove();
				continue;
			}
			if (body.onGround() || body.isInWater()) {
				if (++settling[1] >= SETTLE_TICKS) {
					it.remove();
				}
			} else {
				settling[1] = 0L;
			}
		}
	}

	/**
	 * Where a dragged body lies at {@code at} without being in the ground: raised a little at a time, up to
	 * {@link #DRAG_CLIMB}, till its box is clear of blocks (as it was, if nothing nearby is).
	 */
	static Vec3 clearOfGround(Entity body, Vec3 at) {
		AABB box = body.getBoundingBox().move(at.subtract(body.position()));
		for (double up = 0.0; up <= DRAG_CLIMB; up += DRAG_CLIMB_STEP) {
			if (body.level().noCollision(body, box.move(0.0, up, 0.0))) {
				return at.add(0.0, up, 0.0);
			}
		}
		return at;
	}

	private static void tickCarry(MinecraftServer server, Entry entry) {
		if (entry.npc != null) {
			tickNpc(entry, entry.npc);
			return;
		}
		ServerPlayer carrier = server.getPlayerList().getPlayer(entry.carrier);
		Entity carried = entry.carried;
		if (carrier == null || carried.isRemoved() || !carried.isAlive()) {
			end(carrier, entry, Let.SET_DOWN);
			return;
		}
		boolean safe = keptSafe(carried);
		if (!carrier.isAlive() || carrier.isSpectator() || carrier.isSleeping() || carrier.isPassenger() && !(safe && entry.hold != DRAG)
			|| entry.gravityOnly && !GravityWeight.lightens(carrier) || entry.windOnly && Powers.of(carrier) != WindPower.INSTANCE
			|| entry.webOnly && Powers.of(carrier) != WebPower.INSTANCE || entry.gripOnly && !GRIP_LASTS.test(carrier)) {
			// ((Andy, 2026-11-27) a person in your arms stays there when you mount up; dragged, they're let go where they lie)
			end(carrier, entry, entry.hold == DRAG ? Let.SET_DOWN : letFall(entry));
			return;
		}
		Vec3 here = carrier.position();
		double moved = here.distanceTo(entry.lastCarrierPos);
		boolean apart = carried.level() != carrier.level() || moved > TELEPORT_JUMP || carried.position().distanceTo(here) > LEASH + moved * LEASH_PER_SPEED;
		if (apart && safe && bringAlong(carrier, entry)) {
			// (Andy, 2026-11-27: "you shouldnt be able to drop them") moved by a teleport, a portal or a lurch: they come too
			carried = entry.carried;
			if (entry.hold == DRAG) {
				entry.dragShoulders = null;
				entry.dragHips = null;
			}
			apart = false;
		}
		if (apart || carried.isPassenger() || carried instanceof Player p && (p.isSleeping() || p.isSpectator())) {
			// teleported, changed dimension, or came apart some other way
			end(carrier, entry, Let.SET_DOWN);
			return;
		}
		entry.lastCarrierPos = here;
		carried.resetFallDistance();
		if (entry.hold == DRAG) {
			if (carrier.tickCount % DRAG_WEIGHT_REFRESH_TICKS == 0) {
				updateDragWeight(carrier, carried);
			}
			// (0.19.55) along the ground behind the hand: the server lays a mob there (a player's own client moves them, the same way)
			Vec3[] lay = dragStep(here, carrier.getYRot(), entry.dragShoulders, entry.dragHips);
			entry.dragShoulders = lay[0];
			entry.dragHips = lay[1];
			if (!(carried instanceof Player)) {
				// (Andy, 2026-11-27) pulled over the ground, not through it: dragged down a hillside, the body lay in the slope behind
				Vec3 clear = clearOfGround(carried, lay[0]);
				carried.setPos(clear.x, clear.y, clear.z);
				carried.setDeltaMovement(Vec3.ZERO);
				float yaw = dragYaw(lay[0], lay[1]);
				carried.setYRot(yaw);
				if (carried instanceof LivingEntity living) {
					living.yBodyRot = yaw;
				}
				if (carried instanceof Mob mob) {
					mob.getNavigation().stop();
				}
			}
			if (!Downed.isDowned(carried) && !heldFast(carried)) {
				// they're up again, or (Andy, 2026-12-13) out of the ropes or the net: let go
				end(carrier, entry, Let.SET_DOWN);
			} else if (flying(carrier)) {
				// (Andy, 2026-11-27) taken off into the air: up into your arms with you, not left behind (too heavy in their
				// armour for that, they're let go where they lie, still on the ground)
				if (overloaded(carrier, carried) > 0) {
					end(carrier, entry, Let.SET_DOWN);
				} else {
					CARRIES.remove(entry.carrier);
					carrier.removeAttached(CARRYING);
					carried.removeAttached(CARRIED_BY);
					pickUp(carrier, carried);
				}
			}
			return;
		}
		// (0.21.7) a wild animal that won't stand being held bites, scratches or squirms its way free
		// (hung by the tail it can't reach you to bite or scratch: TailHold)
		if (!TailHold.hung(carried) && CarryTemper.tick(carrier, carried)) {
			end(carrier, entry, Let.DROP);
			return;
		}
		if (!(carried instanceof Player) && !(carried instanceof SeveredPart)) {
			// (a severed part holds itself in the hand, see SeveredPart#tick) the server holds animals at the carrier's feet (each client draws them in the hold)
			carried.setPos(here.x, here.y, here.z);
			carried.setDeltaMovement(Vec3.ZERO);
			carried.setYRot(carrier.getYRot());
			if (carried instanceof LivingEntity living) {
				living.yBodyRot = carrier.yBodyRot;
			}
			if (carried instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
		// a live fish is kept breathing a while, always held up the one way
		if (com.jaymospowers.fishing.LiveFish.isFish(carried)) {
			if (com.jaymospowers.fishing.LiveFish.held(carrier, carried)) {
				end(carrier, entry, Let.SET_DOWN);
			}
			return;
		}
		// take off and every hold is open (a new roll); land with a flight-only hold and it shifts to one for walking
		boolean flying = flying(carrier);
		if (flying != entry.flying && entry.hold != OVERHEAD && entry.hold != BLOCK && entry.hold != PART && !webHold(carrier, entry)) {
			entry.flying = flying;
			if (flying) {
				entry.hold = carrier.getRandom().nextInt(FLIGHT_HOLDS);
			} else if (entry.hold >= FOOT_HOLDS) {
				entry.hold = carrier.getRandom().nextInt(FOOT_HOLDS);
			}
			carrier.setAttached(CARRYING, new Carrying(carried.getId(), entry.hold));
			carrier.level().playSound(null, here.x, here.y, here.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.1F);
		}
	}

	/** A web slinger's carry keeps its one hold (at the side) through every leap, swing and landing. */
	private static boolean webHold(ServerPlayer carrier, Entry entry) {
		return entry.hold == SHOULDER && Powers.of(carrier) == WebPower.INSTANCE;
	}

	// ---- mobs dragging the downed (Jaymo's Kingdoms, by reflection)

	/** Mobs drag a body this much slower than they walk (share of their speed). */
	static final double NPC_DRAG_WEIGHT = 0.35;

	/**
	 * {@code carrier} (a mob: a companion, a raider) takes {@code body} (someone downed: a player or a mob) by the shoulder
	 * and drags it along the ground behind it, as a player's drag ({@link #DRAG}): every client draws it the same way, and a
	 * dragged player's own client moves them. The caller walks the mob; {@link #npcLetGo} lets go where the body lies. False
	 * if either is taken already, or the body can't be dragged.
	 */
	public static boolean npcDrag(Mob carrier, LivingEntity body) {
		return npcTake(carrier, body, DRAG, false);
	}

	/** Mobs carrying a body over the shoulder walk this much slower (share of their speed). */
	static final double NPC_LIFT_WEIGHT = 0.15;

	/**
	 * {@code carrier} heaves {@code body} (someone downed, no bigger than a person) over its shoulder ({@link #FIREMAN}) and
	 * carries it, faster than a drag: every client draws the hold as a player's. As {@link #npcDrag} otherwise; {@link #npcLetGo}
	 * sets them down.
	 */
	public static boolean npcLift(Mob carrier, LivingEntity body) {
		return !tooBig(body) && npcTake(carrier, body, FIREMAN, false);
	}

	/**
	 * (Andy's carry pick c4, 2026-12-19) {@code carrier} (a raider) snatches {@code body}, awake, and carries it off over its
	 * shoulder ({@link #FIREMAN}), kicking and beating at its back as a child snatched with the F grab does ({@code CarryPose}).
	 * Not let go for being awake; {@link #npcLetGo} sets them down. False if either is taken already or it's too big.
	 */
	public static boolean npcSnatch(Mob carrier, LivingEntity body) {
		return body.isAlive() && dragShaped(body) && npcTake(carrier, body, FIREMAN, true);
	}

	/** Limp: downed, or knocked out cold from standing ({@code Downed#KNOCKED}). Both sides (both are synced). */
	public static boolean limp(Entity body) {
		return Downed.isDowned(body) || body.hasAttached(Downed.KNOCKED);
	}

	/**
	 * (Andy's carry pick c6) When {@code body} last struggled free of a mob's shoulder (game time), or -1. A struggle off a
	 * guard's shoulder is defiance (Kingdoms' {@code Hearings}); one that ends for any other reason (coming round) isn't.
	 */
	public static long struggledFreeAt(Entity body) {
		return STRUGGLED_FREE.getOrDefault(body.getUUID(), -1L);
	}

	private static boolean npcTake(Mob carrier, LivingEntity body, int hold, boolean snatched) {
		if (!(carrier.level() instanceof ServerLevel level) || body.level() != level || !dragShaped(body) || !snatched && !limp(body) || isCarried(body) || isCarrying(body)
			|| isCarried(carrier) || isCarrying(carrier) || body.isPassenger() || body.isVehicle() || CARRIES.containsKey(carrier.getUUID())) {
			return false;
		}
		Entry entry = new Entry(carrier.getUUID(), body, hold, false, carrier.position(), false, false);
		entry.npc = carrier;
		entry.snatched = snatched;
		Vec3[] lay = dragStep(carrier.position(), carrier.getYRot(), null, null);
		entry.dragShoulders = lay[0];
		entry.dragHips = lay[1];
		CARRIES.put(carrier.getUUID(), entry);
		carrier.setAttached(CARRYING, new Carrying(body.getId(), hold));
		body.setAttached(CARRIED_BY, carrier.getId());
		body.removeAttached(THROWN);
		body.resetFallDistance();
		if (body instanceof ServerPlayer player) {
			player.stopUsingItem();
			ServerPlayNetworking.send(player, new Self(carrier.getId()));
			player.sendOverlayMessage(Component.translatable(hold == DRAG ? "message.jaymospowers.carry.dragged" : "message.jaymospowers.carry.lifted",
				carrier.getDisplayName()).withStyle(ChatFormatting.GRAY));
		} else if (body instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
		if (hold == DRAG) {
			updateDragWeight(carrier, body);
		} else {
			AttributeInstance speed = carrier.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(WEIGHT_ID, -NPC_LIFT_WEIGHT,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 0.7F);
		return true;
	}

	/** {@code carrier} lets go of whoever it is dragging, where they lie. False if it wasn't dragging anyone. */
	public static boolean npcLetGo(Mob carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		if (entry == null || entry.npc == null) {
			return false;
		}
		endNpc(entry);
		return true;
	}

	/** Whom {@code carrier} (a mob) is dragging, or null. */
	public static @Nullable Entity npcDragging(Mob carrier) {
		Entry entry = CARRIES.get(carrier.getUUID());
		return entry == null || entry.npc == null ? null : entry.carried;
	}

	private static void tickNpc(Entry entry, Mob carrier) {
		Entity carried = entry.carried;
		Vec3 here = carrier.position();
		double moved = here.distanceTo(entry.lastCarrierPos);
		if (carrier.isRemoved() || !carrier.isAlive() || Downed.isDowned(carrier) || carrier.isPassenger() || carried.isRemoved() || !carried.isAlive()
			|| carried.level() != carrier.level() || moved > TELEPORT_JUMP || carried.position().distanceTo(here) > LEASH + moved * LEASH_PER_SPEED
			|| carried.isPassenger() || !entry.snatched && !limp(carried) || carried instanceof Player p && (p.isSleeping() || p.isSpectator())) {
			endNpc(entry);
			return;
		}
		entry.lastCarrierPos = here;
		carried.resetFallDistance();
		if (entry.hold != DRAG) {
			// over the shoulder: the server holds a mob at the carrier's feet, each client draws it in the hold
			if (!(carried instanceof Player)) {
				carried.setPos(here.x, here.y, here.z);
				carried.setDeltaMovement(Vec3.ZERO);
				carried.setYRot(carrier.getYRot());
				if (carried instanceof LivingEntity living) {
					living.yBodyRot = carrier.yBodyRot;
				}
				if (carried instanceof Mob mob) {
					mob.getNavigation().stop();
				}
			}
			return;
		}
		if (carrier.tickCount % DRAG_WEIGHT_REFRESH_TICKS == 0) {
			updateDragWeight(carrier, carried);
		}
		Vec3[] lay = dragStep(here, carrier.getYRot(), entry.dragShoulders, entry.dragHips);
		entry.dragShoulders = lay[0];
		entry.dragHips = lay[1];
		if (!(carried instanceof Player)) {
			carried.setPos(lay[0].x, lay[0].y, lay[0].z);
			carried.setDeltaMovement(Vec3.ZERO);
			float yaw = dragYaw(lay[0], lay[1]);
			carried.setYRot(yaw);
			if (carried instanceof LivingEntity living) {
				living.yBodyRot = yaw;
			}
			if (carried instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
	}

	/** A mob's drag ends: the weight comes off, and the body is let go where it lies. */
	private static void endNpc(Entry entry) {
		CARRIES.remove(entry.carrier);
		Entity carried = entry.carried;
		Mob carrier = entry.npc;
		if (carrier != null) {
			carrier.removeAttached(CARRYING);
			AttributeInstance speed = carrier.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.removeModifier(WEIGHT_ID);
			}
		}
		carried.removeAttached(CARRIED_BY);
		if (carried.isRemoved() || !carried.isAlive() || !(carried.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		REGRAB.put(carried.getUUID(), now + (carried instanceof SeveredPart ? PART_REGRAB_TICKS : REGRAB_TICKS));
		carried.resetFallDistance();
		if (carried instanceof ServerPlayer player) {
			GRACE.put(player.getUUID(), now + RELEASE_GRACE_TICKS);
			ServerPlayNetworking.send(player, new Self(-1));
		} else {
			carried.setDeltaMovement(Vec3.ZERO);
		}
		level.playSound(null, carried.getX(), carried.getY(), carried.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
	}

	/** Server stopping: forget everything. */
	private static void clear() {
		for (Entry entry : new ArrayList<>(CARRIES.values())) {
			entry.carried.removeAttached(CARRIED_BY);
			if (entry.npc != null) {
				entry.npc.removeAttached(CARRYING);
			}
		}
		CARRIES.clear();
		LIFTING.clear();
		WIND_UPS.clear();
		GRACE.clear();
		REGRAB.clear();
		STRUGGLE_READY.clear();
		STRUGGLED_FREE.clear();
	}
}
