package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.fight.tactics.Comrades;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Leaning round a corner (Andy's Ragdolls and Cover picks; the idea is Leaning Or Not's, nothing of it copied). Sneaking, the
 * lean keys (Q left, E right by default) take the body and the view out sideways, the hips shifting over a bent leg: the eye moves out
 * {@link #REACH} blocks, the feet stay where they are, and what you shoot leaves from where the eye is now.
 * <p>
 * The state is one synced attachment, {@link #DIR} (-1 left, 0 upright, 1 right), set by the client's packet and dropped by
 * the server the moment the player stops sneaking, mounts, swims, falls, is downed or crawls. Everyone sees it: the other
 * players draw the lean (client/LeanClient). Cover reads it: a leaning body is aimed at where it has leaned out to, so a
 * wall hides the covered side and only the leaned-out part can be hit ({@link Cover}).
 * <p>
 * NPC shooters lean too (Andy: "do MCA and humanoids like illagers do it too?" "yes"): {@link RangedTactics} takes cover at a
 * wall's corner ({@link Cover#corner}) and, when it comes out to shoot, leans out past it ({@link #lean}) rather than
 * stepping round; while it leans its eye is out there for its line of sight ({@code mixin.fifth.LeanSightMixin}) and its
 * shots, and everyone sees the pose. It straightens up when it moves off, loses its foe or goes down.
 * <p>
 * Leaning is for shooting too (Andy, 2026-12-18: "when readying a bow or ranged weapon, pressing q or e should only lean, not drop
 * weapon or inventory like when crouching. the lean is for ranged combat too"): with a ranged weapon {@link #readied} (a bow or
 * crossbow, a gun, a javelin or spear held back to throw) a player leans standing up, feet planted, without the sneak. The client
 * decides when the keys are the lean's (drawn or aimed, and held on after the shot: client/LeanClient); here a lean is allowed
 * while such a weapon is in hand, and a standing lean slows the walk to a sneak's pace ({@link #STANDING_PACE}).
 * <p>
 * Shots: every projectile a leaning player or NPC looses (arrows, bolts, EarlyGuns' balls, WeaponMod's and TaCZ's bullets, which
 * are all projectile entities with their owner set) is moved out to the leaned eye as it enters the world, unless a block
 * stands in the way.
 */
public final class Lean {
	/**
	 * The eye's sideways move at a full lean (blocks): the hips slid out and the body above them tilted (client/LeanClient).
	 * Andy: "crouching giving you the deepest lean out": from Powers' low crouch it reaches further.
	 */
	public static final double REACH = 0.5, CROUCH_REACH = 0.7;
	/** The tilt of the body above the hips (sneaking, crouching) and the roll of the view at a full lean (degrees); the legs carry the rest. */
	public static final float TILT = 12.0F, CROUCH_TILT = 18.0F, ROLL = 7.0F;
	/** A shot is only moved if it starts this close to the eye (blocks, squared), so a loaded-from-disk arrow is left alone. */
	static final double NEAR_EYE_SQR = 2.25;
	/** A moved shot stops this short of a wall (blocks). */
	static final double WALL_GAP = 0.15;

	/** A player leaning standing up walks at a sneak's pace: this much is taken off their speed (as the sneak's 0.3 leaves). */
	static final double STANDING_PACE = -0.7;
	private static final Identifier STANDING_SLOW = JaymosKingdoms.id("lean_standing");
	/** TaCZ's gun items ({@code com.tacz.guns.api.item.IGun}), null without TaCZ. */
	private static final Class<?> TACZ_GUN = taczGun();

	/** -1 leaning left, 1 leaning right, absent upright. Not saved. */
	public static final AttachmentType<Integer> DIR = AttachmentRegistry.create(JaymosKingdoms.id("lean"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** NPCs leaning just now, and where each stood when it leaned. */
	private static final Map<Mob, Vec3> LEANING = new WeakHashMap<>();
	/** An NPC straightens up once it has moved this far from where it leaned (blocks). */
	static final double NPC_STRAY = 0.6;

	/** Player to server: the lean they want (-1, 0, 1). */
	public record Want(int dir) implements CustomPacketPayload {
		public static final Type<Want> TYPE = new Type<>(JaymosKingdoms.id("lean"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Want> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeByte(p.dir), buf -> new Want(buf.readByte()));

		@Override
		public Type<Want> type() {
			return TYPE;
		}
	}

	private Lean() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Want.TYPE, Want.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Want.TYPE, (payload, context) -> set(context.player(), payload.dir()));
		ServerTickEvents.END_SERVER_TICK.register(Lean::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Projectile shot && shot.tickCount == 0 && shot.getOwner() instanceof LivingEntity owner && dir(owner) != 0) {
				leave(shot, owner);
			}
		});
	}

	/** Which way {@code entity} leans: -1, 0 or 1. */
	public static int dir(Entity entity) {
		return entity.getAttachedOrElse(DIR, 0);
	}

	/** An NPC shooter leans out {@code dir} (-1 left, 1 right) from where it stands, or straightens up (0). */
	public static void lean(Mob mob, int dir) {
		int want = Integer.signum(dir);
		if (want == 0) {
			LEANING.remove(mob);
			if (mob.hasAttached(DIR)) {
				mob.removeAttached(DIR);
			}
		} else {
			LEANING.put(mob, mob.position());
			if (dir(mob) != want) {
				mob.setAttached(DIR, want);
			}
		}
	}

	/**
	 * Whether {@code player} may lean just now: sneaking, or with a ranged weapon in hand ({@link #readied}), on their feet and
	 * nothing else going on with the body.
	 */
	public static boolean can(Player player) {
		return (player.isShiftKeyDown() || readied(player)) && player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSwimming()
			&& !player.isFallFlying() && !player.isSleeping() && !player.getAbilities().flying && !Downed.isDowned(player);
	}

	/** Whether {@code player} holds a ranged weapon in either hand, drawn or not ({@link #ranged}). */
	public static boolean readied(Player player) {
		return ranged(player.getItemInHand(InteractionHand.MAIN_HAND)) || ranged(player.getItemInHand(InteractionHand.OFF_HAND));
	}

	/**
	 * Whether {@code stack} is a ranged weapon a lean goes with: drawn like a bow or a crossbow, held back to throw like a trident
	 * or a javelin, held out like a spear, or a gun (every TaCZ gun, ours on TaCZ included; the musket draws like a bow).
	 */
	public static boolean ranged(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.getItem() instanceof CrossbowItem || TACZ_GUN != null && TACZ_GUN.isInstance(stack.getItem())) {
			return true;
		}
		ItemUseAnimation use = stack.getUseAnimation();
		return use == ItemUseAnimation.BOW || use == ItemUseAnimation.CROSSBOW || use == ItemUseAnimation.TRIDENT
			|| use == ItemUseAnimation.SPEAR;
	}

	private static Class<?> taczGun() {
		try {
			return Class.forName("com.tacz.guns.api.item.IGun");
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
	}

	/**
	 * How far {@code entity}'s eye (and the upper body, by {@code height}, a share of 0 to 1 of the way up) lies out to the side
	 * of where it stands: along the player's right, zero when upright. The one place the geometry is worked out.
	 */
	public static Vec3 shift(Entity entity, double height) {
		int dir = dir(entity);
		return dir == 0 ? Vec3.ZERO : offset(entity.getYRot(), dir * height * reach(entity));
	}

	/** How far out {@code entity}'s eye goes at a full lean (blocks): further from the low crouch. */
	public static double reach(Entity entity) {
		return entity instanceof Player player && PowersCompat.lowStance(player) ? CROUCH_REACH : REACH;
	}

	/** The move out to the right of someone facing {@code yawDegrees}, {@code signedBlocks} out (- to the left). */
	public static Vec3 offset(double yawDegrees, double signedBlocks) {
		double yaw = Math.toRadians(yawDegrees);
		return new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw)).scale(signedBlocks);
	}

	private static void set(ServerPlayer player, int dir) {
		int want = Integer.signum(dir);
		if (want != 0 && !can(player)) {
			want = 0;
		}
		if (want == 0) {
			if (player.hasAttached(DIR)) {
				player.removeAttached(DIR);
			}
		} else if (dir(player) != want) {
			player.setAttached(DIR, want);
		}
	}

	/**
	 * A player who can no longer lean stands up straight; so does an NPC that moved off, lost its foe or went down. A player
	 * leaning standing up walks at a sneak's pace and doesn't sprint.
	 */
	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.hasAttached(DIR) && !can(player)) {
				player.removeAttached(DIR);
			}
			boolean standing = player.hasAttached(DIR) && !player.isShiftKeyDown();
			AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				if (standing && !speed.hasModifier(STANDING_SLOW)) {
					speed.addTransientModifier(new AttributeModifier(STANDING_SLOW, STANDING_PACE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				} else if (!standing && speed.hasModifier(STANDING_SLOW)) {
					speed.removeModifier(STANDING_SLOW);
				}
			}
			if (standing && player.isSprinting()) {
				player.setSprinting(false);
			}
		}
		if (LEANING.isEmpty()) {
			return;
		}
		for (Map.Entry<Mob, Vec3> e : Map.copyOf(LEANING).entrySet()) {
			Mob mob = e.getKey();
			// (its foe: its goals' target, or an MCA villager's brain's)
			if (mob.isRemoved() || !mob.isAlive() || mob.isPassenger() || Comrades.target(mob) == null || Downed.isDowned(mob)
				|| mob.position().distanceToSqr(e.getValue()) > NPC_STRAY * NPC_STRAY) {
				lean(mob, 0);
			}
		}
	}

	/** Moves a shot just loosed out to the leaned eye, stopping short of any block between. */
	private static void leave(Projectile shot, LivingEntity owner) {
		if (shot.position().distanceToSqr(owner.getEyePosition()) > NEAR_EYE_SQR) {
			return;
		}
		Vec3 from = shot.position();
		Vec3 out = shift(owner, 1.0);
		Vec3 to = from.add(out);
		var hit = shot.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
		if (hit.getType() == HitResult.Type.BLOCK) {
			to = hit.getLocation().subtract(out.normalize().scale(WALL_GAP));
		}
		shot.setPos(to);
	}
}
