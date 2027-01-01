package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.fight.combat.Struggles;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.HudBars;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.fight.combat.LendAHand;
import com.jaymoskingdoms.Parties;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.Temperaments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The lasso, a rope for anyone, beside the bolas: leather and string at the crafting grid. Andy: "the lasso should animate an
 * overhead rampup for speed before you can throw, then you are tethered to the target if you connect, dragging them to you if
 * you back up, and winding the lasso if you move forward, like red dead redemption 2. when you get to the target you can
 * hogtie them if they are humanoid, and pick them up if you are strong enough. otherwise you grab and drag it. they can
 * struggle out at any time. by spamming shift (controllably) made harder by if you hit them, bare fist, dealing no damage
 * just stalling the breakout."
 * <ul>
 * <li><b>The throw.</b> Hold use: the loop is whirled over your head, faster and wider the longer you hold
 * ({@link #SPIN_FULL}); let go once it has come up to speed ({@link #SPIN_MIN}) and the loop ({@link Loop}) flies where you
 * look, faster and flatter for a longer spin. Let go sooner and it only flops. It settles round the first living thing it
 * meets; the rope runs out at {@link #ROPE_LENGTH}.</li>
 * <li><b>The tether.</b> Caught, it is on the rope at the length paid out. Walk toward it and the rope is wound in (it never
 * pays out again); back away, or let it run, and the taut rope drags it after you. Something much bigger than a person drags
 * back ({@link #HEAVY_SHARE}). Using the lasso with it farther than reach hauls it a step closer; sneak and use lets go.</li>
 * <li><b>At reach</b> ({@link #TIE_REACH}): a humanoid is hogtied by holding use ({@link #TIE_TICKS}). Hogtied ({@link Tie}),
 * it lies on its side, wrists and ankles roped behind it, and can't walk, strike or use anything. The rope stays on it, and
 * walking off drags it along the ground; let the rope go and it stays tied. A tied body is lifted like someone downed (Powers'
 * Carry: sneak and hold use on it), if you're strong enough: its armour against your brawn, a piece coming off when it's too
 * heavy. Anything else is grabbed with a tap of use: pinned on a short rope ({@link #GRAB_GAP}) and dragged after you.</li>
 * <li><b>Breaking out.</b> Anything held, grabbed or tied can struggle out at any time. A mob works at it all along, a stronger
 * one sooner; a great one (a boss, or {@value #GREAT_HEALTH} health and more) shrugs the loop off. A player mashes sneak, each
 * press counting once in {@link #PRESS_GAP} ticks however fast it's mashed, {@link #PLAYER_HOLD_PRESSES} on the rope and
 * {@link #PLAYER_TIE_PRESSES} tied. A bare-fisted punch on anyone roped deals no damage: it knocks their struggle back
 * ({@link #STALL_SHARE}) and stalls it for {@link #STALL_TICKS}.</li>
 * <li><b>On horseback.</b> A tied body carried in your arms is heaved over a horse's back as the downed are (Powers' Sling),
 * and stays there until it works free. Riding that horse, the strike-captive key ({@link StrikeCaptive}) hits it, as in RDR2
 * (Andy: "add a button for the rider to hit the captive and reset their struggle progress"): no damage, but the struggle
 * starts over and is stalled a moment; once in {@link #STRIKE_GAP} ticks.</li>
 * <li><b>Boarding by hook</b> (the medieval picks' vp-boarding). Thrown up at an airship, the loop catches on the first of her
 * that it meets, her rail or her side, and holds there, going with her. You hang on the rope below her; hold jump to climb
 * it hand over hand, and at the top you're over her rail onto her deck, where her crew come for you ({@code Corsairs}).
 * Sneak, or sneak and use, lets go (mind the fall).</li>
 * </ul>
 * Fighting players must be allowed on the server, and party members are never roped. The rope is drawn by every client from
 * the synced {@link #HOLDER} attachment on the held one ({@code LassoRope}), the spin from the holder's use of the lasso, and the
 * hogtie from {@link #TIED} ({@code LassoPose}). Andy: "it shouldnt detach and should drop if you swap off it in your hotbar. so
 * keep it offhand to lead captives." The rope never snaps: strained past its length by something it can't hold
 * ({@link #STRAIN_OVER}), it drags you after it instead. It lets go when the lasso leaves your hands (a swap off it on the
 * hotbar, or dropping it), so a lasso in the off hand leads a captive with the other hand free; otherwise only when you let
 * go (sneak and use), either of you dies, is downed, or is gone (another world, a teleport past {@link #LOST_AT} rope
 * lengths), it struggles out, or someone lifts it in their arms. Nothing here is saved: a rope or a hogtie ends with the
 * server.
 */
public final class Lasso {
	// ---- tuning ----
	/** The spin: ticks of use before a throw can go, and before the loop is at full speed. */
	public static final int SPIN_MIN = 10, SPIN_FULL = 36;
	/** The loop's speed (blocks per tick) after the shortest and the fullest spin, its fall, and the most ticks it flies. */
	static final double LOOP_SPEED_MIN = 0.85, LOOP_SPEED_MAX = 1.7, LOOP_GRAVITY = 0.03;
	static final int LOOP_FLIGHT = 30, THROW_COOLDOWN = 20;
	/** How much rope there is (blocks): the loop goes no farther, and a held one is never let further out. */
	static final double ROPE_LENGTH = 20.0;
	/** Catches farther than this (blocks) get an immediate yank inward (no damage) and shorter initial slack, like a ranged lead. */
	static final double PULL_IN_DIST = 9.0, PULL_IN_STEP = 3.0, PULL_IN_YANK = 0.55;
	/** Reeling a missed loop back to the thrower: speed (blocks/tick), catch radius, and max ticks before discarding. */
	static final double REEL_SPEED = 2.0, REEL_CATCH = 1.2;
	static final int REEL_MAX_TICKS = 12;
	/** The rope winds in no shorter than this (blocks); past its length it pulls this hard per block over (and the most). */
	static final double ROPE_LEAST = 1.5, PULL_PER_BLOCK = 0.3, PULL_MOST = 0.5;
	/** Hooked on an airship: hanging this far past the rope's length (blocks), you've let go. */
	static final double SNAP_OVER = 6.0;
	/** Strained this far past its length (blocks) by something it can't hold, the rope drags the holder too: this hard per block over. */
	static final double STRAIN_OVER = 3.0, STRAIN_PER_BLOCK = 0.15;
	/** Farther apart than this many rope lengths (a teleport, not a strain), the rope is lost. */
	static final double LOST_AT = 2.0;
	/** Something bigger than the holder (its standing volume over theirs) pulls the holder too, eased by brawn. */
	static final double HEAVY_SHARE = 0.3, HEAVY_MOST = 0.6, HEAVY_BRAWN_RELIEF = 0.12, PERSON_VOLUME = 0.6 * 0.6 * 1.8;
	/** How close you must be to hogtie or grab (blocks), how long use is held to hogtie (ticks), and the haul a press gives (blocks). */
	static final double TIE_REACH = 3.0, HAUL_STEP = 0.9;
	static final int TIE_TICKS = 30;
	/** A grabbed one is kept on this much rope (blocks); a tied one is dragged on this much. */
	static final double GRAB_GAP = 1.6, TIED_GAP = 2.0;
	/** Dragging something larger than the holder slows them by size ratio, eased by brawn (0 when no bigger). */
	static final double DRAG_WEIGHT = 0.2;
	static final double DRAG_FREE_RATIO = 1.1, DRAG_RATIO_STEP = 1.5, DRAG_WEIGHT_PER_LEVEL = 0.15,
		DRAG_BRAWN_RELIEF = 0.15, DRAG_WEIGHT_MAX = 0.75, MIN_BODY_VOLUME = 0.05;
	static final int MIGHT_PER_BRAWN = 3;
	static final float SCALE_PER_BRAWN = 0.5F;
	/** A mob's breakout (ticks) at 30 health: on the rope, grabbed, tied; scaled by 30 over its health between these shares. */
	static final int HOLD_BREAK = 300, GRAB_BREAK = 500, TIE_BREAK = 900;
	static final double BREAK_HEALTH = 30.0, BREAK_MIN = 0.25, BREAK_MAX = 1.5;
	/** A player's breakout: sneak presses on the rope, and tied; a press counts once in this many ticks at most. */
	static final int PLAYER_HOLD_PRESSES = 8, PLAYER_TIE_PRESSES = 20, PRESS_GAP = 4;
	/** A bare-fisted punch on someone roped: their struggle knocked back this share of the whole, and stalled this long (ticks). */
	static final double STALL_SHARE = 0.2;
	static final int STALL_TICKS = 30;
	/** A rider strikes the captive slung over their horse no more often than this (ticks). */
	static final int STRIKE_GAP = 20;
	/** A captor's knots: struggle this long and they still hold (only a blade or a pair of hands frees them). */
	static final double FAST_KNOTS = 1.0E12;
	/** A mob this strong shrugs the loop off. */
	static final float GREAT_HEALTH = 100.0F;
	/** How long a pinned mob's slowness is topped up for (ticks). */
	static final int BOUND_SLOW_TICKS = 12;
	/** Hooked on an airship: climbing speed up the rope (blocks a tick), how hard the taut rope holds you, and how near the top you're over her rail. */
	static final double CLIMB_SPEED = 0.22, HANG_PULL = 0.35, OVER_RAIL = 1.6;

	/** On a held one: the entity id of whoever holds the rope. Synced to everyone (they draw the rope), not saved. */
	public static final AttachmentType<Integer> HOLDER = AttachmentRegistry.create(JaymosKingdoms.id("lasso_holder"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On a holder: the entity id of what's on their rope. Synced to everyone (a held rope isn't spun), not saved. */
	public static final AttachmentType<Integer> HOLDING = AttachmentRegistry.create(JaymosKingdoms.id("lasso_holding"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On a hogtied one: how far their struggle has got (0-100; -1 while they're downed). Synced to everyone (the tied pose, and its squirming), not saved. */
	public static final AttachmentType<Integer> TIED = AttachmentRegistry.create(JaymosKingdoms.id("lasso_tied"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** The modifiers a pinned or tied body (no walking, no jumping) and a dragging holder carry. */
	static final Identifier PINNED = JaymosKingdoms.id("lasso_pinned"), DRAGGING = JaymosKingdoms.id("lasso_dragging");

	/** Runs ahead of the other use-on-entity listeners. */
	public static final Identifier EARLY = JaymosKingdoms.id("lasso_early");

	/** Client to server: the rider's strike-captive key was pressed. */
	public record StrikeCaptive() implements CustomPacketPayload {
		public static final Type<StrikeCaptive> TYPE = new Type<>(JaymosKingdoms.id("lasso_strike_captive"));
		public static final StreamCodec<RegistryFriendlyByteBuf, StrikeCaptive> CODEC = StreamCodec.unit(new StrikeCaptive());

		@Override
		public Type<StrikeCaptive> type() {
			return TYPE;
		}
	}

	/** Rider → when they last struck their slung captive (game time). */
	private static final Map<UUID, Long> STRUCK = new HashMap<>();

	public static EntityType<Loop> TYPE;
	public static Item ITEM;

	/** A struggle against a rope: how much is left of it, of how much, and the heaves and punches that work on it. */
	private static class Struggle {
		final MinecraftServer server;
		double left, total;
		long stalledUntil, lastStall, lastPress = -PRESS_GAP;
		/** Heaves the roped player's client sent since the last tick ({@link Struggles}: jump, sneak, a walk key, a swing at nothing). */
		int heaves;

		Struggle(MinecraftServer server, double total) {
			this.server = server;
			this.left = total;
			this.total = total;
		}

		void restart(double total) {
			this.left = total;
			this.total = total;
		}

		double share() {
			return Mth.clamp(1.0 - this.left / this.total, 0.0, 1.0);
		}
	}

	/** What a rope has hold of: the length paid out, and whether it's only round them, grabbed short, or on a tied body. */
	private static final class Hold extends Struggle {
		static final int TETHER = 0, GRAB = 1, TIED = 2;
		final UUID holder, held;
		double length;
		int mode = TETHER;
		/** When use began to be held near them to tie them (game time), or -1. */
		long tying = -1;

		Hold(MinecraftServer server, UUID holder, UUID held, double total, double length) {
			super(server, total);
			this.holder = holder;
			this.held = held;
			this.length = length;
		}
	}

	/** A hogtie on someone: it lasts until they struggle out of it, whoever holds the rope (if anyone). */
	private static final class Tie extends Struggle {
		final UUID tied;
		int shown = -1;

		Tie(MinecraftServer server, UUID tied, double total) {
			super(server, total);
			this.tied = tied;
		}
	}

	private static final Map<UUID, Hold> BY_HOLDER = new HashMap<>();
	private static final Map<UUID, Hold> BY_HELD = new HashMap<>();
	private static final Map<UUID, Tie> TIES = new HashMap<>();
	/** Thrower → their loop hooked on an airship. */
	private static final Map<UUID, Loop> HOOKS = new HashMap<>();

	private Lasso() {
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("lasso_loop"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Loop>of(Loop::new, MobCategory.MISC)
			.noLootTable()
			.sized(0.3F, 0.3F)
			.clientTrackingRange(8)
			.updateInterval(1)
			.build(key));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("lasso"));
		// (whirling it, or tying someone, you walk at a fair pace, though you can't run)
		ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new LassoItem(new Item.Properties().setId(itemKey).stacksTo(8)
			.component(DataComponents.USE_EFFECTS, new UseEffects(false, true, 0.6F))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.insertAfter(Items.WIND_CHARGE, ITEM));
		ServerTickEvents.END_SERVER_TICK.register(Lasso::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> releaseAll());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BY_HOLDER.clear();
			BY_HELD.clear();
			TIES.clear();
			HOOKS.clear();
			STRUCK.clear();
		});
		PayloadTypeRegistry.serverboundPlay().register(StrikeCaptive.TYPE, StrikeCaptive.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(StrikeCaptive.TYPE, (payload, context) -> context.server().execute(() -> strikeSlung(context.player())));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Hold hold = BY_HOLDER.get(handler.getPlayer().getUUID());
			if (hold != null) {
				release(hold, null);
			}
			Tie tie = TIES.get(handler.getPlayer().getUUID());
			if (tie != null) {
				untie(tie);
			}
			STRUCK.remove(handler.getPlayer().getUUID());
		});
		// a bare-fisted punch on anyone roped: no damage, their struggle knocked back; and the tied strike at nothing
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hogtied(player)) {
				return InteractionResult.FAIL;
			}
			if (level.isClientSide()) {
				return InteractionResult.PASS;
			}
			return entity instanceof LivingEntity target && player.getMainHandItem().isEmpty() && punch((ServerLevel)level, player, target)
				? InteractionResult.FAIL : InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> hogtied(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		// a roped or tied player heaves against it
		Struggles.add((player, now) -> {
			Tie tie = TIES.get(player.getUUID());
			Struggle struggle = tie != null ? tie : BY_HELD.get(player.getUUID());
			if (struggle == null) {
				return false;
			}
			struggle.heaves++;
			return true;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> hogtied(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> hogtied(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		// use on the one on your rope works the rope, before anything else they'd do with a click (a villager's talk)
		UseEntityCallback.EVENT.addPhaseOrdering(EARLY, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(EARLY, Lasso::useOnHeld);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> hogtied(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		// lifted in someone's arms: the rope comes off (the hogtie stays)
		PowersCompat.listen("com.jaymospowers.core.Carry", "PICKED_UP_LISTENERS", (ServerPlayer carrier, Entity body) -> drop(body, false));
		// a tied body is lifted as someone downed is, and a tied player can't jump out of the arms (Powers' Carry)
		PowersCompat.boundCheck(Lasso::hogtied);
		// (the tying's hold is the lasso's alone: no drag bar under it)
		PowersCompat.claimUse((player, entity) -> claims(player, InteractionHand.MAIN_HAND, entity));
	}

	// ---- the loop ---------------------------------------------------------------------------------------------------------

	/** The loop of rope in flight: it settles on the first living thing it meets, and reels back to the thrower on a miss. */
	public static final class Loop extends Projectile implements ItemSupplier {
		private int flight;
		/** Missed or shrugged off: zipping back toward the thrower so the rope visibly snaps home. */
		private boolean reeling;
		private int reelTicks;
		/** Hooked on a ship: which, where on her (her frame), and how much rope is out below it. */
		private @Nullable UUID hooked;
		private Vec3 anchor = Vec3.ZERO;
		private double rope;

		public Loop(EntityType<? extends Loop> type, Level level) {
			super(type, level);
			this.noPhysics = true;
			this.setNoGravity(true);
		}

		@Override
		protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
		}

		@Override
		public ItemStack getItem() {
			return new ItemStack(ITEM);
		}

		private void startReel(ServerLevel level, @Nullable Entity owner) {
			if (owner == null || !owner.isAlive() || owner.level() != level) {
				this.discard();
				return;
			}
			this.reeling = true;
			this.reelTicks = 0;
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.7F, 1.1F);
		}

		@Override
		public void tick() {
			super.tick();
			if (!(this.level() instanceof ServerLevel level)) {
				return;
			}
			Vec3 pos = this.position();
			Entity owner = this.getOwner();
			if (this.hooked != null) {
				this.hang(level, owner);
				return;
			}
			if (this.reeling) {
				if (owner == null || !owner.isAlive() || owner.level() != level || ++this.reelTicks > REEL_MAX_TICKS) {
					this.discard();
					return;
				}
				Vec3 hand = owner.getEyePosition().subtract(0.0, 0.3, 0.0);
				Vec3 back = hand.subtract(pos);
				double dist = back.length();
				if (dist <= REEL_CATCH) {
					this.discard();
					return;
				}
				Vec3 step = back.scale(Math.min(REEL_SPEED, dist) / dist);
				this.setPos(pos.add(step));
				this.setDeltaMovement(step);
				return;
			}
			if (++this.flight > LOOP_FLIGHT || !level.getFluidState(BlockPos.containing(pos)).isEmpty()
				|| owner == null || owner.level() != level || owner.distanceToSqr(pos) > ROPE_LENGTH * ROPE_LENGTH) {
				// (fallen short, in water, or the rope has run out: reel back cleanly)
				this.startReel(level, owner);
				return;
			}
			Vec3 move = this.getDeltaMovement().add(0.0, -LOOP_GRAVITY, 0.0);
			Vec3 next = pos.add(move);
			EntityHitResult struck = ProjectileUtil.getEntityHitResult(level, this, pos, next, new AABB(pos, next).inflate(0.5),
				e -> e != owner && e instanceof LivingEntity && e.isAlive() && !e.isSpectator(), 0.3F);
			HitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
			if (struck != null && struck.getEntity() instanceof LivingEntity target && owner instanceof ServerPlayer thrower) {
				if (catchOn(level, thrower, target)) {
					this.discard();
				} else {
					this.startReel(level, owner);
				}
				return;
			}
			if (owner instanceof ServerPlayer thrower && this.hook(level, thrower, next)) {
				return;
			}
			if (hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK) {
				this.startReel(level, owner);
				return;
			}
			this.setPos(next);
			this.setDeltaMovement(move);
			Fx.burst(level, next.x, next.y, next.z, 0xC4A56A, 0.5F, 1, 0.0, 0.0, 0.0);
		}

		/** The loop meets a flying ship at {@code at}: it catches on the part of her there. True if it caught. */
		private boolean hook(ServerLevel level, ServerPlayer thrower, Vec3 at) {
			for (com.jaymoskingdoms.sailing.Ship ship : com.jaymoskingdoms.sailing.Ships.in(level)) {
				com.jaymoskingdoms.sailing.Hull h = ship.hull();
				if (h == null || !ship.flying() || ship.isRemoved() || !ship.getBoundingBox().inflate(0.5).contains(at)) {
					continue;
				}
				Vec3 l = ship.toLocal(at);
				if (h.at(Mth.floor(l.x + 0.5), Mth.floor(l.y), Mth.floor(l.z + 0.5)) < 0) {
					continue;
				}
				Loop old = HOOKS.put(thrower.getUUID(), this);
				if (old != null && old != this) {
					old.discard();
				}
				this.hooked = ship.getUUID();
				this.anchor = l;
				this.rope = thrower.position().distanceTo(at);
				this.setDeltaMovement(Vec3.ZERO);
				this.setPos(at);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.8F);
				return true;
			}
			return false;
		}

		/** Hooked: the loop goes with her, and {@code owner} hangs on the rope below, climbing it while they hold jump. */
		private void hang(ServerLevel level, @Nullable Entity owner) {
			com.jaymoskingdoms.sailing.Ship ship = null;
			for (com.jaymoskingdoms.sailing.Ship s : com.jaymoskingdoms.sailing.Ships.in(level)) {
				if (s.getUUID().equals(this.hooked)) {
					ship = s;
				}
			}
			if (ship == null || ship.isRemoved() || !ship.flying() || !(owner instanceof ServerPlayer climber) || !climber.isAlive() || climber.level() != level
				|| climber.isSpectator() || climber.isPassenger() || climber.distanceTo(this) > ROPE_LENGTH + SNAP_OVER) {
				// (the rope snaps, or she's gone: they fall from where they hang, no further)
				if (owner instanceof LivingEntity fell) {
					fell.resetFallDistance();
				}
				if (ship != null && owner != null && owner.distanceTo(this) > ROPE_LENGTH + SNAP_OVER) {
					level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 0.9F);
				}
				this.letGo();
				return;
			}
			Vec3 top = ship.toWorld(this.anchor.x, this.anchor.y, this.anchor.z);
			this.setPos(top);
			this.setDeltaMovement(Vec3.ZERO);
			Input input = climber.getLastClientInput();
			if (input.shift()) {
				this.letGo();
				return;
			}
			Vec3 to = top.subtract(climber.position());
			double d = to.length();
			if (d < OVER_RAIL) {
				// over her rail and onto her deck
				Vec3 deck = this.deck(ship);
				if (deck == null) {
					// (nowhere to stand inboard of the hook: they hang on at the top of the rope)
					climber.setDeltaMovement(ship.drift());
					climber.syncVelocity = true;
					climber.resetFallDistance();
					return;
				}
				climber.teleportTo(level, deck.x, deck.y, deck.z, java.util.Set.of(), climber.getYRot(), climber.getXRot(), false);
				climber.resetFallDistance();
				level.playSound(null, deck.x, deck.y, deck.z, SoundEvents.LADDER_STEP, SoundSource.PLAYERS, 1.0F, 0.9F);
				this.letGo();
				return;
			}
			Vec3 way = to.scale(1.0 / Math.max(1.0E-4, d));
			Vec3 drift = ship.drift();
			if (input.jump()) {
				// hand over hand up the rope (it's wound in as they go)
				climber.setDeltaMovement(way.scale(CLIMB_SPEED).add(drift));
				this.rope = Math.min(this.rope, d);
				if (climber.tickCount % 6 == 0) {
					level.playSound(null, climber.getX(), climber.getY(), climber.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.5F, 0.8F);
				}
			} else if (d > this.rope) {
				// the rope's taut: they swing on it, borne along with her
				climber.setDeltaMovement(climber.getDeltaMovement().add(way.scale(Math.min(PULL_MOST, (d - this.rope) * HANG_PULL))).add(drift.scale(0.2)));
			}
			climber.syncVelocity = true;
			climber.resetFallDistance();
		}

		/** Inboard of where she's hooked: the deck nearest, as a place to stand (world), or null if there's none. */
		private @Nullable Vec3 deck(com.jaymoskingdoms.sailing.Ship ship) {
			com.jaymoskingdoms.sailing.Hull h = ship.hull();
			if (h == null) {
				return null;
			}
			double cx = (h.minX + h.maxX) * 0.5 - this.anchor.x, cz = (h.minZ + h.maxZ) * 0.5 - this.anchor.z;
			double len = Math.max(1.0E-4, Math.sqrt(cx * cx + cz * cz));
			for (double in = 1.0; in <= 3.0; in += 1.0) {
				int x = Mth.floor(this.anchor.x + cx / len * in + 0.5), z = Mth.floor(this.anchor.z + cz / len * in + 0.5);
				for (int y = Mth.floor(this.anchor.y) + 1; y > h.minY; y--) {
					if (h.at(x, y - 1, z) >= 0 && h.at(x, y, z) < 0 && h.at(x, y + 1, z) < 0) {
						return ship.toWorld(x, y, z);
					}
				}
			}
			return null;
		}

		private void letGo() {
			this.discard();
		}

		/** Gone (let go, or unloaded with its chunk): it's no longer anyone's hook. */
		@Override
		public void onRemoval(Entity.RemovalReason reason) {
			super.onRemoval(reason);
			HOOKS.values().removeIf(loop -> loop == this);
		}

		@Override
		public boolean isPickable() {
			return false;
		}

		@Override
		public boolean shouldRenderAtSqrDistance(double distance) {
			return distance < 96.0 * 96.0;
		}
	}

	/** The lasso: hold use to whirl it and let go to throw; with something on the rope, use hauls, ties or grabs; sneak lets go. */
	static final class LassoItem extends Item {
		LassoItem(Properties properties) {
			super(properties);
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity entity) {
			return 72000;
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.NONE;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			boolean holding = player.getAttached(HOLDING) != null;
			if (player.isShiftKeyDown() && HOOKS.containsKey(player.getUUID())) {
				// (hooked on an airship: let go of the rope)
				if (!level.isClientSide()) {
					HOOKS.get(player.getUUID()).letGo();
				}
				return InteractionResult.SUCCESS;
			}
			if (holding && player.isShiftKeyDown()) {
				if (level instanceof ServerLevel && player instanceof ServerPlayer holder) {
					Hold hold = BY_HOLDER.get(holder.getUUID());
					if (hold != null && holder.level().getEntity(hold.held) instanceof LivingEntity held) {
						release(hold, Component.translatable("message.jaymoskingdoms.lasso.let_go", held.getDisplayName()));
					} else if (hold != null) {
						release(hold, null);
					}
				}
				return InteractionResult.SUCCESS;
			}
			player.startUsingItem(hand);
			if (level instanceof ServerLevel server && player instanceof ServerPlayer holder) {
				Hold hold = BY_HOLDER.get(holder.getUUID());
				if (hold != null) {
					work(server, holder, hold);
				}
			}
			return InteractionResult.CONSUME;
		}

		@Override
		public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int ticksRemaining) {
			if (!(level instanceof ServerLevel server) || !(entity instanceof ServerPlayer player)) {
				return;
			}
			Hold hold = BY_HOLDER.get(player.getUUID());
			if (hold != null) {
				tying(server, player, hold);
				return;
			}
			// the whirl's whoosh, once a turn, the turns coming quicker as it speeds up
			int spun = this.getUseDuration(stack, entity) - ticksRemaining;
			int turn = Math.max(3, Math.round(Mth.lerp(Math.min(1.0F, spun / (float)SPIN_FULL), 9.0F, 4.0F)));
			if (spun % turn == 0) {
				float speed = Math.min(1.0F, spun / (float)SPIN_FULL);
				server.playSound(null, player.getX(), player.getEyeY() + 0.5, player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS,
					0.12F + 0.2F * speed, 0.6F + 0.7F * speed);
			}
		}

		@Override
		public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int ticksRemaining) {
			if (!(level instanceof ServerLevel server) || !(entity instanceof ServerPlayer thrower)) {
				return true;
			}
			Hold hold = BY_HOLDER.get(thrower.getUUID());
			if (hold != null) {
				// (let go of use before the knots were done)
				hold.tying = -1;
				return true;
			}
			int spun = this.getUseDuration(stack, entity) - ticksRemaining;
			if (spun < SPIN_MIN) {
				// not up to speed: the loop only flops
				server.playSound(null, thrower.getX(), thrower.getY(), thrower.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.3F);
				return true;
			}
			double speed = Mth.lerp(Math.min(1.0, (spun - SPIN_MIN) / (double)(SPIN_FULL - SPIN_MIN)), LOOP_SPEED_MIN, LOOP_SPEED_MAX);
			launchLoop(server, thrower, stack, speed);
			return true;
		}
	}

	/** Spawns the thrown loop from {@code thrower} at {@code speed} (blocks/tick). */
	private static void launchLoop(ServerLevel server, ServerPlayer thrower, ItemStack stack, double speed) {
		Loop loop = new Loop(TYPE, server);
		loop.setOwner(thrower);
		// (from where it was whirling, over the head)
		loop.setPos(thrower.getX(), thrower.getEyeY() + 0.4, thrower.getZ());
		loop.setDeltaMovement(thrower.getLookAngle().scale(speed).add(thrower.getDeltaMovement().multiply(1.0, 0.0, 1.0)));
		server.addFreshEntity(loop);
		server.playSound(null, thrower.getX(), thrower.getY(), thrower.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.8F, 0.5F);
		thrower.getCooldowns().addCooldown(stack, THROW_COOLDOWN);
	}

	/**
	 * Optional hold-Q toss (from Hold Drop to Throw KKP): launches the lasso loop at {@code power} (0-1) without dropping
	 * the item, matching KKP's ranged lead feel. Returns true if the drop-throw was handled here.
	 */
	public static boolean tossFromDrop(ServerPlayer thrower, float power) {
		ItemStack held = thrower.getMainHandItem();
		if (!held.is(ITEM) || !thrower.isAlive() || thrower.isSpectator() || hogtied(thrower) || Downed.isDowned(thrower)) {
			return false;
		}
		if (BY_HOLDER.containsKey(thrower.getUUID()) || HOOKS.containsKey(thrower.getUUID()) || thrower.getCooldowns().isOnCooldown(held)) {
			// already active or cooling down: consume the throw so holding Q doesn't drop the lasso
			return true;
		}
		if (thrower.level() instanceof ServerLevel server) {
			double speed = Mth.lerp(Mth.clamp(power, 0.0F, 1.0F), LOOP_SPEED_MIN, LOOP_SPEED_MAX);
			launchLoop(server, thrower, held, speed);
		}
		return true;
	}

	// ---- catching ---------------------------------------------------------------------------------------------------------

	/** Whether the rope may take hold of {@code target} for {@code thrower}; says why not otherwise. */
	private static boolean mayHold(ServerLevel level, ServerPlayer thrower, LivingEntity target) {
		if (BY_HELD.containsKey(target.getUUID()) || BY_HOLDER.containsKey(thrower.getUUID()) || Captives.bound(target)) {
			return false;
		}
		if (target instanceof ServerPlayer other) {
			return level.isPvpAllowed() && !other.isCreative() && !other.isSpectator() && !Parties.allied(thrower, other);
		}
		return !(target instanceof Player);
	}

	/** Whether {@code entity} is held fast on a rope: hogtied, or grabbed (a Blood Sorcerer's rite may take such a captive). */
	public static boolean wrapped(Entity entity) {
		if (hogtied(entity)) {
			return true;
		}
		Hold hold = BY_HELD.get(entity.getUUID());
		return hold != null && hold.mode == Hold.GRAB;
	}

	/** Whether {@code entity} is hogtied (either side: the synced {@link #TIED}). */
	public static boolean hogtied(Entity entity) {
		return entity.getAttached(TIED) != null;
	}

	/** Whether {@code entity} is pinned by a rope (hogtied or grabbed) and can't strike at anyone (server). */
	public static boolean pinned(Entity entity) {
		return !entity.level().isClientSide() && wrapped(entity);
	}

	/**
	 * (Captures) {@code body} is tied hand and foot with no rope on them: a captive found so, or one a quest sets out.
	 * {@code fast}: a captor's knots, which they can't work out of by themselves (only cutting or untying frees them).
	 */
	public static void bind(ServerLevel level, LivingEntity body, boolean fast) {
		if (hogtied(body) || !body.isAlive()) {
			return;
		}
		hogtie(level, body);
		Tie tie = TIES.get(body.getUUID());
		if (fast && tie != null) {
			tie.restart(FAST_KNOTS);
		}
	}

	/** (Captures) The hogtie on {@code body} comes off: cut or untied by someone. Any rope on them stays, only round them now. */
	public static void free(LivingEntity body) {
		Tie tie = TIES.get(body.getUUID());
		if (tie != null) {
			untie(tie);
		}
	}

	/** (Captures) {@code body} gives up struggling against its hogtie: it lies quiet now, the knots as fast as a captor's. */
	public static void fasten(LivingEntity body) {
		Tie tie = TIES.get(body.getUUID());
		if (tie != null) {
			tie.restart(FAST_KNOTS);
		}
	}

	/** (Captures) The knots on {@code body} pulled tight again: their struggle so far is undone. */
	public static void tighten(LivingEntity body) {
		Tie tie = TIES.get(body.getUUID());
		if (tie != null) {
			tie.left = tie.total;
		}
	}

	/** (CaptiveLeads) Whoever is on {@code holder}'s rope, or null. */
	public static @Nullable LivingEntity heldBy(ServerPlayer holder) {
		Hold hold = BY_HOLDER.get(holder.getUUID());
		return hold != null && holder.level().getEntity(hold.held) instanceof LivingEntity held ? held : null;
	}

	/** (CaptiveLeads) The rope comes off {@code entity}; any hogtie on them stays. */
	public static void letGo(Entity entity) {
		drop(entity, false);
	}

	/** (CaptiveLeads) {@code holder} takes {@code body} on a rope again, as a throw that caught would. */
	public static void takeUp(ServerLevel level, ServerPlayer holder, LivingEntity body) {
		if (!BY_HOLDER.containsKey(holder.getUUID()) && !BY_HELD.containsKey(body.getUUID())) {
			catchOn(level, holder, body);
		}
	}

	/** (Captures) Whose rope {@code entity} is on, or null. */
	public static @Nullable UUID holderOf(Entity entity) {
		Hold hold = BY_HELD.get(entity.getUUID());
		return hold == null ? null : hold.holder;
	}

	/** (Captures) How much harder (over 1) or easier a mob finds working out of a hogtie: its temper, its will. */
	public static java.util.function.ToDoubleFunction<LivingEntity> toughness = body -> 1.0;

	/** Takes the rope (and any hogtie) off {@code entity} without a word (it is going elsewhere). */
	public static void drop(Entity entity) {
		drop(entity, true);
	}

	private static void drop(Entity entity, boolean andTie) {
		Hold hold = BY_HELD.get(entity.getUUID());
		if (hold != null) {
			release(hold, null);
		}
		Tie tie = TIES.get(entity.getUUID());
		if (andTie && tie != null) {
			untie(tie);
		}
	}

	private static boolean great(LivingEntity target) {
		return BossBars.boss(target) || target.getMaxHealth() >= GREAT_HEALTH;
	}

	/** Built like a person, to be hogtied: a player, the folk, illagers and the like, the walking dead, anything Powers trips as a person. */
	static boolean humanoid(LivingEntity entity) {
		return entity instanceof Player || Temperaments.humanoid(entity) || entity instanceof Zombie || entity instanceof AbstractSkeleton
			|| PowersCompat.trippable(entity);
	}

	private static boolean catchOn(ServerLevel level, ServerPlayer thrower, LivingEntity target) {
		if (!mayHold(level, thrower, target)) {
			if (BY_HOLDER.containsKey(thrower.getUUID())) {
				thrower.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.already_holding").withStyle(ChatFormatting.GRAY));
			} else {
				thrower.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.cant_hold", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
			}
			return false;
		}
		if (great(target)) {
			Fx.ring(level, target.position().add(0.0, 0.1, 0.0), 1.2F, 0xC4A56A);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
			thrower.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.shrugged", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		double dist = thrower.distanceTo(target);
		double length = Mth.clamp(dist, ROPE_LEAST, ROPE_LENGTH);
		if (dist > PULL_IN_DIST) {
			// Distant catch: tug them closer right away (no damage) and take in initial slack, like a ranged lead
			Vec3 flat = thrower.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
			if (flat.lengthSqr() > 1.0E-6) {
				double back = heavyBack(thrower, target);
				double scale = 1.0 - back;
				Vec3 yank = flat.normalize().scale(PULL_IN_YANK * scale);
				target.setDeltaMovement(target.getDeltaMovement().add(yank.x, 0.22 * scale, yank.z));
				target.syncVelocity = true;
			}
			length = Math.max(PULL_IN_DIST, length - PULL_IN_STEP);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.9F, 0.85F);
		}
		Hold hold = new Hold(level.getServer(), thrower.getUUID(), target.getUUID(), breakTotal(target, Hold.TETHER), length);
		hold.mode = hogtied(target) ? Hold.TIED : Hold.TETHER;
		BY_HOLDER.put(thrower.getUUID(), hold);
		BY_HELD.put(target.getUUID(), hold);
		target.setAttached(HOLDER, thrower.getId());
		thrower.setAttached(HOLDING, target.getId());
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 1.0F);
		Fx.ring(level, target.position().add(0.0, 0.1, 0.0), 1.0F, 0xC4A56A);
		thrower.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.held", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
		if (target instanceof ServerPlayer other) {
			other.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.roped").withStyle(ChatFormatting.RED));
		}
		return true;
	}

	/** How much struggle it takes {@code target} to get out of a rope of {@code mode}: ticks for a mob (stronger ones sooner), presses for a player. */
	private static double breakTotal(LivingEntity target, int mode) {
		if (target instanceof Player) {
			return mode == Hold.TIED ? PLAYER_TIE_PRESSES : PLAYER_HOLD_PRESSES;
		}
		double factor = Mth.clamp(BREAK_HEALTH / Math.max(1.0F, target.getMaxHealth()), BREAK_MIN, BREAK_MAX);
		return (mode == Hold.TIED ? TIE_BREAK : mode == Hold.GRAB ? GRAB_BREAK : HOLD_BREAK) * factor;
	}

	// ---- working the rope ----------------------------------------------------------------------------------------------

	/**
	 * Use (not sneaking) on the one on your own rope with the lasso in hand: the lasso's use, as if at the air (hauled, tied,
	 * grabbed), not whatever a click on them does otherwise. Sneak and use on them is left to the rest (lifting a tied body).
	 * Andy (2026-11-20): "there needs to be a context menu on right click ... I had way too many prompts come up": once they're
	 * hogtied and at your side, a click on them is the body menu's (Powers' {@code BodyMenu}: untie, lift, pockets), not a spin.
	 */
	private static InteractionResult useOnHeld(Player player, Level level, InteractionHand hand, Entity entity, @Nullable EntityHitResult hit) {
		if (!claims(player, hand, entity) || player.isUsingItem()) {
			return InteractionResult.PASS;
		}
		// (the lasso may be in the other hand: kept in the off hand, it leads with the main hand free)
		player.startUsingItem(lassoHand(player));
		if (level instanceof ServerLevel server && player instanceof ServerPlayer holder) {
			Hold hold = BY_HOLDER.get(holder.getUUID());
			if (hold != null) {
				work(server, holder, hold);
			}
		}
		return InteractionResult.SUCCESS;
	}

	/**
	 * Whether {@code player}'s use on {@code entity} is the lasso's: their own rope's, lasso in either hand, standing, and not on
	 * someone already hogtied at their side. Both sides alike (the rope and the hogtie are synced). Powers' downed drag and
	 * revive and its body menu leave such a use alone ({@code Downed.CLAIMED_USES}), so the tying's bar is the only one.
	 */
	public static boolean claims(Player player, InteractionHand hand, Entity entity) {
		Integer holding = player.getAttached(HOLDING);
		return holding != null && holding == entity.getId() && !player.isShiftKeyDown() && lassoHand(player) != null
			&& !(entity instanceof LivingEntity body && hogtied(body) && player.distanceTo(body) <= TIE_REACH);
	}

	/** Using the lasso with someone on it: far, a haul; near, a humanoid's hogtie begins (use held) and anything else is grabbed. */
	private static void work(ServerLevel level, ServerPlayer holder, Hold hold) {
		if (!(level.getEntity(hold.held) instanceof LivingEntity held)) {
			release(hold, null);
			return;
		}
		double dist = holder.distanceTo(held);
		if (dist > TIE_REACH) {
			Vec3 to = holder.position().subtract(held.position()).multiply(1.0, 0.0, 1.0);
			if (to.lengthSqr() > 1.0E-6) {
				Vec3 step = to.normalize().scale(HAUL_STEP * 0.5);
				held.setDeltaMovement(held.getDeltaMovement().add(step.x, hold.mode == Hold.TIED ? 0.05 : 0.15, step.z));
				held.syncVelocity = true;
			}
			hold.length = Math.max(ROPE_LEAST, Math.min(hold.length, dist - HAUL_STEP));
			level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.6F, 1.3F);
			return;
		}
		if (hold.mode != Hold.TETHER) {
			return;
		}
		if (humanoid(held)) {
			// the knots: use held a moment at their side (tying)
			hold.tying = level.getGameTime();
			level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
			return;
		}
		// anything else is grabbed: pinned on a short rope and dragged
		hold.mode = Hold.GRAB;
		hold.length = Math.min(hold.length, GRAB_GAP);
		hold.restart(breakTotal(held, Hold.GRAB));
		level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.7F);
		Fx.blast(level, held.position().add(0.0, held.getBbHeight() * 0.5, 0.0), 0.8F, 0xC4A56A);
		holder.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.grabbed", held.getDisplayName()).withStyle(ChatFormatting.GOLD));
		if (held instanceof Mob mob) {
			mob.setTarget(null);
		}
	}

	/** Use held at a humanoid's side: the knots are tied a little more, and done, they're hogtied. */
	private static void tying(ServerLevel level, ServerPlayer holder, Hold hold) {
		if (hold.tying < 0 || hold.mode != Hold.TETHER) {
			return;
		}
		if (!(level.getEntity(hold.held) instanceof LivingEntity held) || holder.distanceTo(held) > TIE_REACH + 0.5) {
			hold.tying = -1;
			return;
		}
		long tied = level.getGameTime() - hold.tying;
		if (tied < TIE_TICKS) {
			if (tied % 6 == 0) {
				level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.5F, 1.4F + level.getRandom().nextFloat() * 0.3F);
			}
			HudBars.hold(holder, "lasso_tie", tied / (float)TIE_TICKS, HudBars.GREY, Component.translatable("bar.jaymoskingdoms.tying", held.getDisplayName()), true);
			return;
		}
		hold.tying = -1;
		holder.stopUsingItem();
		hogtie(level, held);
		// (tied hand and foot by you: they hold it against you)
		com.jaymoskingdoms.Foes.wronged(held, holder, com.jaymoskingdoms.Foes.HOGTIED);
		hold.mode = Hold.TIED;
		hold.length = Math.min(hold.length, TIED_GAP);
		holder.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.hogtied", held.getDisplayName()).withStyle(ChatFormatting.GOLD));
	}

	/** {@code body} is tied hand and foot: it lies on its side and can't walk, strike or use anything until it struggles free. */
	private static void hogtie(ServerLevel level, LivingEntity body) {
		Tie tie = new Tie(level.getServer(), body.getUUID(), breakTotal(body, Hold.TIED) * (body instanceof Player ? 1.0 : toughness.applyAsDouble(body)));
		TIES.put(body.getUUID(), tie);
		body.setAttached(TIED, 0);
		pin(body, true);
		if (body instanceof Player player) {
			player.stopUsingItem();
		}
		if (body instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.you_hogtied").withStyle(ChatFormatting.RED));
		}
		if (body instanceof Mob mob) {
			mob.setTarget(null);
			mob.getNavigation().stop();
		}
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.6F);
		Fx.blast(level, body.position().add(0.0, body.getBbHeight() * 0.3, 0.0), 0.8F, 0xC4A56A);
	}

	/** The hogtie comes off. */
	private static void untie(Tie tie) {
		TIES.remove(tie.tied, tie);
		for (ServerLevel level : tie.server.getAllLevels()) {
			if (level.getEntity(tie.tied) instanceof LivingEntity body) {
				body.removeAttached(TIED);
				pin(body, false);
				// (out of the arms of whoever had them)
				PowersCompat.dropFromArms(body);
			}
		}
		Hold hold = BY_HELD.get(tie.tied);
		if (hold != null && hold.mode == Hold.TIED) {
			// (still on the rope, but only round them now)
			hold.mode = Hold.TETHER;
		}
	}

	/** No walking or jumping for a pinned body (or that again). */
	private static void pin(LivingEntity body, boolean on) {
		AttributeInstance speed = body.getAttribute(Attributes.MOVEMENT_SPEED), jump = body.getAttribute(Attributes.JUMP_STRENGTH);
		for (AttributeInstance attribute : new AttributeInstance[] {speed, jump}) {
			if (attribute == null) {
				continue;
			}
			if (on) {
				if (!attribute.hasModifier(PINNED)) {
					attribute.addOrUpdateTransientModifier(new AttributeModifier(PINNED, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				}
			} else {
				attribute.removeModifier(PINNED);
			}
		}
	}

	/** Standing hitbox volume (cubic blocks), floored at {@link #MIN_BODY_VOLUME}. */
	private static double standingVolume(LivingEntity entity) {
		EntityDimensions standing = entity.getDimensions(Pose.STANDING);
		return Math.max(MIN_BODY_VOLUME, standing.width() * standing.width() * standing.height());
	}

	/** Hauling brawn for {@code holder}: Kitchen's {@code Hauling.brawn}, or Kingdoms Might/Packhorse/LendAHand + Strength + scale. */
	private static int dragBrawn(ServerPlayer holder) {
		int brawn = KitchenCompat.brawn(holder);
		if (brawn >= 0) {
			return brawn;
		}
		brawn = Stats.value(holder, Stats.Stat.MIGHT) / MIGHT_PER_BRAWN
			+ (Skills.rank(holder, Skills.Perk.PACKHORSE.key()) > 0 ? 1 : 0)
			+ LendAHand.brawn(holder);
		MobEffectInstance strength = holder.getEffect(MobEffects.STRENGTH);
		if (strength != null) {
			brawn += strength.getAmplifier() + 1;
		}
		brawn += Math.max(0, (int) ((holder.getScale() - 1.0F) / SCALE_PER_BRAWN));
		return brawn;
	}

	/** Share of pull reflected back onto {@code holder} when {@code held} is larger than them, eased by brawn. */
	private static double heavyBack(ServerPlayer holder, LivingEntity held) {
		double ratio = standingVolume(held) / standingVolume(holder);
		if (ratio <= 1.0) {
			return 0.0;
		}
		double raw = Math.min(HEAVY_MOST, (ratio - 1.0) * HEAVY_SHARE);
		return Math.max(0.0, raw - dragBrawn(holder) * HEAVY_BRAWN_RELIEF);
	}

	/** Movement speed penalty (share of speed, 0 to {@link #DRAG_WEIGHT_MAX}) for {@code holder} dragging {@code held}. */
	static double dragSlowness(ServerPlayer holder, LivingEntity held) {
		double ratio = standingVolume(held) / standingVolume(holder);
		if (ratio <= DRAG_FREE_RATIO) {
			return 0.0;
		}
		int levels = 1 + (int) Math.floor(Math.log(ratio / DRAG_FREE_RATIO) / Math.log(DRAG_RATIO_STEP));
		double penalty = levels * DRAG_WEIGHT_PER_LEVEL - dragBrawn(holder) * DRAG_BRAWN_RELIEF;
		return Math.clamp(penalty, 0.0, DRAG_WEIGHT_MAX);
	}

	/** Clears the dragging movement penalty on {@code holder}. */
	private static void weigh(ServerPlayer holder, boolean on) {
		if (!on) {
			weigh(holder, 0.0);
		}
	}

	/** Applies a dragging movement penalty (share of speed) to {@code holder}, or clears it when {@code penalty <= 0}. */
	private static void weigh(ServerPlayer holder, double penalty) {
		AttributeInstance speed = holder.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (penalty <= 0.0) {
			speed.removeModifier(DRAGGING);
			return;
		}
		AttributeModifier current = speed.getModifier(DRAGGING);
		if (current != null && Math.abs(current.amount() + penalty) < 1.0E-4) {
			return;
		}
		speed.addOrUpdateTransientModifier(new AttributeModifier(DRAGGING, -penalty, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	/**
	 * A bare-fisted punch from {@code by} on {@code target}: if it's roped (held, grabbed or tied), no damage, and its struggle is
	 * knocked back and stalled. True if it was.
	 */
	private static boolean punch(ServerLevel level, Player by, LivingEntity target) {
		Tie tie = TIES.get(target.getUUID());
		Hold hold = BY_HELD.get(target.getUUID());
		Struggle struggle = tie != null ? tie : hold;
		if (struggle == null || by == target) {
			return false;
		}
		long now = level.getGameTime();
		if (now - struggle.lastStall >= 10) {
			struggle.left = Math.min(struggle.total, struggle.left + struggle.total * STALL_SHARE);
			struggle.lastStall = now;
		}
		struggle.stalledUntil = now + STALL_TICKS;
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.9F, 0.8F);
		Fx.burst(level, target.getX(), target.getY(0.6), target.getZ(), 0xC4A56A, 0.5F, 2, 0.2, 0.2, 0.2);
		if (target instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.stalled").withStyle(ChatFormatting.RED));
		}
		return true;
	}

	/**
	 * The rider strikes the hogtied one slung across their horse's back (Powers' Sling): no damage, but their struggle against
	 * the knots starts over, and is stalled for {@link #STALL_TICKS}.
	 */
	private static void strikeSlung(ServerPlayer rider) {
		if (!(rider.level() instanceof ServerLevel level) || !rider.isAlive() || rider.isSpectator() || hogtied(rider) || Downed.isDowned(rider)
			|| !(rider.getVehicle() instanceof AbstractHorse horse)) {
			return;
		}
		LivingEntity body = PowersCompat.slungOn(horse);
		Tie tie = body != null ? TIES.get(body.getUUID()) : null;
		long now = level.getGameTime();
		Long last = STRUCK.get(rider.getUUID());
		if (tie == null || body == rider || last != null && now - last < STRIKE_GAP) {
			return;
		}
		STRUCK.put(rider.getUUID(), now);
		tie.left = tie.total;
		tie.lastStall = now;
		tie.stalledUntil = now + STALL_TICKS;
		rider.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, 0.8F);
		Fx.burst(level, body.getX(), body.getY(0.6), body.getZ(), 0xC4A56A, 0.5F, 2, 0.2, 0.2, 0.2);
		if (body instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.stalled").withStyle(ChatFormatting.RED));
		}
	}

	/** The rope comes off: {@code why} is said to the holder. A hogtie stays on. */
	private static void release(Hold hold, @Nullable Component why) {
		BY_HOLDER.remove(hold.holder, hold);
		BY_HELD.remove(hold.held, hold);
		MinecraftServer server = hold.server;
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(hold.held) instanceof LivingEntity held) {
				held.removeAttached(HOLDER);
				if (hold.mode == Hold.GRAB) {
					pin(held, false);
				}
			}
		}
		ServerPlayer holder = server.getPlayerList().getPlayer(hold.holder);
		if (holder != null) {
			holder.removeAttached(HOLDING);
			weigh(holder, false);
			if (why != null) {
				holder.sendOverlayMessage(why.copy().withStyle(ChatFormatting.GRAY));
			}
		}
	}

	private static void releaseAll() {
		for (Hold hold : new ArrayList<>(BY_HOLDER.values())) {
			release(hold, null);
		}
		for (Tie tie : new ArrayList<>(TIES.values())) {
			untie(tie);
		}
	}

	/** The hand {@code player} holds a lasso in (the main hand first), or null: the rope is held only while one is. */
	public static @Nullable InteractionHand lassoHand(Player player) {
		return player.getMainHandItem().is(ITEM) ? InteractionHand.MAIN_HAND : player.getOffhandItem().is(ITEM) ? InteractionHand.OFF_HAND : null;
	}

	/**
	 * One tick of a struggle: a mob works at it all along; a player's heaves count (jump, sneak, a walk key or a swing at
	 * nothing, {@link Struggles}), one in {@link #PRESS_GAP} ticks at most. Nothing counts while a punch has it stalled. True when they're out.
	 */
	private static boolean struggle(Struggle struggle, LivingEntity body, ServerLevel level) {
		long now = level.getGameTime();
		boolean stalled = now < struggle.stalledUntil;
		if (body instanceof ServerPlayer player) {
			Struggles.listen(player);
			boolean heaved = struggle.heaves > 0;
			struggle.heaves = 0;
			if (heaved && !stalled && now - struggle.lastPress >= PRESS_GAP) {
				struggle.left -= 1.0;
				struggle.lastPress = now;
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.4F, 0.7F
					+ level.getRandom().nextFloat() * 0.3F);
			}
			if (now % 5 == 0 || struggle.lastPress == now) {
				HudBars.hold(player, "lasso_struggle", (float) struggle.share(), stalled ? HudBars.RED : HudBars.GREY,
					Component.translatable(stalled ? "bar.jaymoskingdoms.dazed" : "bar.jaymoskingdoms.struggle"), true);
			}
		} else if (!stalled) {
			struggle.left -= 1.0;
		}
		if (body.tickCount % 20 == 0 && struggle.share() > 0.7) {
			Fx.burst(level, body.getX(), body.getY(0.5), body.getZ(), 0xC4A56A, 0.6F, 3, 0.3, 0.3, 0.3);
			level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.3F, 1.6F);
		}
		return struggle.left <= 0.0;
	}

	/** A body that can't move or strike: its way and its aim forgotten each tick. */
	private static void hush(LivingEntity body) {
		if (body instanceof Mob mob) {
			mob.setTarget(null);
			mob.getNavigation().stop();
			mob.setAggressive(false);
			body.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BOUND_SLOW_TICKS, 5, false, false));
		}
		if (body.isUsingItem()) {
			body.stopUsingItem();
		}
	}

	private static void tick(MinecraftServer server) {
		if (!TIES.isEmpty()) {
			ties(server);
		}
		if (BY_HOLDER.isEmpty()) {
			return;
		}
		for (Hold hold : new ArrayList<>(BY_HOLDER.values())) {
			ServerPlayer holder = server.getPlayerList().getPlayer(hold.holder);
			if (holder == null || !holder.isAlive() || !(holder.level() instanceof ServerLevel level) || Downed.isDowned(holder)) {
				release(hold, null);
				continue;
			}
			if (!(level.getEntity(hold.held) instanceof LivingEntity held) || !held.isAlive() || held.level() != level) {
				release(hold, Component.translatable("message.jaymoskingdoms.lasso.lost"));
				continue;
			}
			double dist = holder.distanceTo(held);
			if (dist > ROPE_LENGTH * LOST_AT) {
				release(hold, Component.translatable("message.jaymoskingdoms.lasso.lost"));
				continue;
			}
			if (lassoHand(holder) == null) {
				// (swapped off it on the hotbar, or dropped it: the rope drops with it)
				level.playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.LEAD_UNTIED, SoundSource.PLAYERS, 0.8F, 0.9F);
				release(hold, Component.translatable("message.jaymoskingdoms.lasso.dropped", held.getDisplayName()));
				continue;
			}
			boolean dragging = hold.mode != Hold.TETHER || dist > hold.length;
			weigh(holder, dragging && !PowersCompat.carried(held) ? dragSlowness(holder, held) : 0.0);
			if (PowersCompat.carried(held)) {
				// (in someone's arms: the rope is slack)
				hold.length = Math.max(ROPE_LEAST, Math.min(ROPE_LENGTH, dist));
				continue;
			}
			// walking in winds the rope up; it never pays out again
			if (dist < hold.length) {
				hold.length = Math.max(hold.mode == Hold.TETHER ? ROPE_LEAST : Math.min(ROPE_LEAST, hold.length), dist);
			}
			if (hold.mode == Hold.GRAB) {
				hush(held);
				pin(held, true);
			}
			// past its length it's taut: whatever's on it is dragged after you (and something big drags back)
			double over = dist - hold.length;
			Vec3 to = holder.position().subtract(held.position());
			Vec3 flat = to.multiply(1.0, 0.0, 1.0);
			if (over > 0.0 && flat.lengthSqr() > 1.0E-6) {
				double pull = Math.min(PULL_MOST, over * PULL_PER_BLOCK);
				double back = hold.mode == Hold.TETHER ? heavyBack(holder, held) : 0.0;
				Vec3 step = flat.normalize().scale(pull);
				// (a body dragged lying stays down on the ground; one on its feet is hauled up a step when it must climb)
				double lift = hold.mode != Hold.TIED && to.y > 0.5 && held.onGround() ? 0.2 : 0.0;
				held.setDeltaMovement(held.getDeltaMovement().add(step.x * (1.0 - back), lift, step.z * (1.0 - back)));
				held.syncVelocity = true;
				// strained past what it gives (something running off, knocked away, too big): it drags you after it, it never snaps
				double strain = over > STRAIN_OVER ? Math.min(PULL_MOST, (over - STRAIN_OVER) * STRAIN_PER_BLOCK) : 0.0;
				if (back > 0.0 || strain > 0.0) {
					Vec3 drag = flat.normalize().scale(strain).add(step.scale(back));
					holder.setDeltaMovement(holder.getDeltaMovement().subtract(drag.x, 0.0, drag.z));
					holder.syncVelocity = true;
				}
				if (hold.mode == Hold.TIED && held.tickCount % 8 == 0 && held.onGround()) {
					level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.GRAVEL_STEP, SoundSource.PLAYERS, 0.4F, 0.6F);
				}
			}
			if (hold.mode == Hold.TIED) {
				// (the tie's own struggle is ticked with the tie)
				continue;
			}
			if (struggle(hold, held, level)) {
				level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 0.9F);
				Fx.blast(level, held.position().add(0.0, held.getBbHeight() * 0.5, 0.0), 0.8F, 0xC4A56A);
				release(hold, Component.translatable("message.jaymoskingdoms.lasso.broke_out", held.getDisplayName()));
			}
		}
	}

	/** Each hogtie: the tied lie still (or are dragged), and struggle; out of it, they're free. */
	private static void ties(MinecraftServer server) {
		for (Tie tie : new ArrayList<>(TIES.values())) {
			LivingEntity body = null;
			ServerLevel at = null;
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(tie.tied) instanceof LivingEntity found) {
					body = found;
					at = level;
					break;
				}
			}
			if (body == null || !body.isAlive() || body instanceof Player player && (player.isCreative() || player.isSpectator())) {
				TIES.remove(tie.tied, tie);
				if (body != null) {
					body.removeAttached(TIED);
					pin(body, false);
				}
				continue;
			}
			hush(body);
			pin(body, true);
			if (!PowersCompat.carried(body) && !BY_HELD.containsKey(tie.tied)) {
				// (no rope on them: they lie where they are)
				Vec3 v = body.getDeltaMovement();
				body.setDeltaMovement(v.x * 0.2, v.y, v.z * 0.2);
			}
			boolean out = struggle(tie, body, at);
			// (down, they lie as the downed do: -1 shows no hogtie pose, though the knots stay on)
			int shown = Downed.isDowned(body) ? -1 : (int)Math.round(tie.share() * 100.0);
			if (shown != tie.shown && (Math.abs(shown - tie.shown) >= 5 || shown < 0 || tie.shown < 0 || body.tickCount % 10 == 0)) {
				tie.shown = shown;
				body.setAttached(TIED, shown);
			}
			if (out) {
				at.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 0.9F);
				Fx.blast(at, body.position().add(0.0, body.getBbHeight() * 0.3, 0.0), 0.8F, 0xC4A56A);
				Hold hold = BY_HELD.get(tie.tied);
				untie(tie);
				if (hold != null) {
					// (out of the knots, and out of the rope with them)
					release(hold, Component.translatable("message.jaymoskingdoms.lasso.broke_out", body.getDisplayName()));
				}
				if (body instanceof ServerPlayer player) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lasso.free").withStyle(ChatFormatting.GREEN));
				}
			}
		}
	}
}
