package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.HitStop;
import com.jaymoskitchen.pw.core.fx.MagicFx;
import com.jaymoskitchen.pw.core.wounds.BodyPlan;
import com.jaymoskitchen.pw.core.wounds.Downed;
import com.jaymoskitchen.pw.core.wounds.Tripped;
import com.jaymoskitchen.pw.core.wounds.Wounds;
import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import com.jaymoskitchen.pw.stamina.Feathers;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * The bash and the kick, for every weapon and for bare hands. Andy (2026-12-02): "I'd also like a chargeable bash on F + M1
 * for every weapon not just the shield. a quick tap should just be a light interrupting shove and it becomes a push with
 * fists, F + M2 should throw a kick if that bind is free. if either of them interrupt an attack the enemy is stunned and if
 * you manage to get a charged push or bash off during their startup they get knocked down. kicks cant be charged."
 * <ul>
 * <li><b>Tap</b> attack with the guard key (F) held: the light shove ({@link Shove}: a pommel strike with a weapon, a
 * two-handed push bare-handed, a shoulder shove with anything else).</li>
 * <li><b>Hold</b> it, not sneaking, and let go: the grab ({@link Seize}; Andy, 2026-12-08).</li>
 * <li><b>Sneak + hold</b> it past {@link #CHARGE_MIN} ticks: the guard comes down and the charge builds (full at {@link #CHARGE_FULL});
 * let go and you step in and bash (a push, bare-handed), harder and further the fuller it was. A charge is a wind-up like
 * any other: a blow that lands on you while you hold it spoils it, and so does someone else's shove.</li>
 * <li><b>F + right click</b>: a front kick ({@link #kick}). Never charged. It knocks a raised guard aside (a shield, a
 * weapon's guard, Combo Clash's block), so it's the answer to someone hiding behind one; your own guard is held back for
 * {@link #KICK_RECOVERY} ticks after it.</li>
 * <li><b>Interrupts</b> ({@link #interrupt}). Any of them landing on someone mid attack (winding up a blow, drawing a bow, or
 * in the swing itself) spoils that attack and stuns them ({@link #INTERRUPT_STUN}); a charged bash or push landing during
 * the wind-up (their startup) knocks them down instead ({@link #KNOCKDOWN}: flat on their back if built like a person,
 * {@link Tripped#knockDown}, sprawled otherwise, {@link Pounce#sprawl}). Bosses and anything that can't be staggered are
 * only stunned.</li>
 * <li><b>NPCs use them too</b> ({@link #npcTick}), on players and on each other. A fighter built like a person (not the
 * mindless dead) close to its foe when that foe starts a blow may shove it aside or kick; one facing a foe who holds a heavy
 * (or a charged bash) may charge a bash of its own to knock them down; and one facing a foe who has hidden behind their
 * guard for a while kicks it aside. Its kick shows a yellow tell (dodge it, it can't be blocked), its charged bash a white
 * one just before it goes.</li>
 * </ul>
 * A raised shield keeps its own clicks ({@link ShieldBang}: a tap bashes, a hold throws it), and the powers that own the
 * guard key ({@code GuardKeyClient#powerOwns}) keep F and its clicks. The client reads the keys
 * ({@code client/combat/BashClient}); the server times the charge itself.
 */
public final class Bash {
	// ===== the knobs ================================================================================================
	/** Attack held this long with F (ticks) charges a bash rather than shoving; it's full at the second, and goes by itself at the third. */
	public static final int CHARGE_MIN = 6, CHARGE_FULL = 24, CHARGE_MOST = 100;
	/** Feathers a charged bash costs, and ticks before the next. */
	public static final int FEATHERS = 3, COOLDOWN = 24;
	/** How far in front (blocks) and how wide round the front (degrees each side) a bash reaches. */
	public static final double REACH = 2.8, ANGLE = 50.0;
	/** The bash's push back (blocks a tick) at its least and at full charge, its lift, and your step in at least and at full. */
	public static final double SHOVE_LEAST = 0.55, SHOVE_FULL = 0.85, LIFT = 0.18, STEP_LEAST = 0.3, STEP_FULL = 0.55;
	/** Its damage at least and at full charge (a bare-handed push does {@link #PUSH_SHARE} of it), and how long a guard it knocks aside stays down (seconds). */
	public static final float DAMAGE_LEAST = 2.0F, DAMAGE_FULL = 4.5F, PUSH_SHARE = 0.5F, GUARD_BREAK = 2.0F;
	/** A bash on someone not attacking staggers them about this hard (a full blow is 1). */
	public static final float STAGGER = 0.8F;

	/** The kick: feathers, the wait before the next, and how long your own guard is held back after it (ticks). */
	public static final int KICK_FEATHERS = 2, KICK_COOLDOWN = 20, KICK_RECOVERY = 8;
	/** Its reach (blocks), how wide round the front (degrees each side), its push back and lift (blocks a tick). */
	public static final double KICK_REACH = 2.6, KICK_ANGLE = 45.0, KICK_SHOVE = 0.7, KICK_LIFT = 0.15;
	/** Its damage, and how long a guard it kicks aside stays down (seconds). */
	public static final float KICK_DAMAGE = 2.0F, KICK_GUARD_BREAK = 2.5F;
	/** One whose guard was kicked aside is checked this long (ticks). */
	public static final int KICK_CHECK = 10;

	/** An attack caught: stunned this long (ticks); a wind-up caught by a charged bash or push: down this long. */
	public static final int INTERRUPT_STUN = 20, KNOCKDOWN = 40;
	/** The ring an interrupt throws: its colour and size. */
	public static final int INTERRUPT_COLOR = 0xF2E6C8;
	public static final float INTERRUPT_SIZE = 1.3F;

	/** NPCs: how close (blocks) to their player they must be, and the chances per chance they get (a player's blow, a held heavy, a turtle). */
	public static final double NPC_REACH = 3.0;
	public static final float NPC_SHOVE_CHANCE = 0.12F, NPC_KICK_CHANCE = 0.08F, NPC_BASH_CHANCE = 0.35F, NPC_TURTLE_KICK_CHANCE = 0.3F;
	/** NPCs: ticks after a move before the next, after a roll that came to nothing before the next roll. */
	public static final int NPC_GAP = 60, NPC_REROLL = 12;
	/** NPCs: a kick's wind-up (ticks, under its yellow tell), a charged bash's least and most, and how long before it goes its white tell shows. */
	public static final int NPC_KICK_WINDUP = 6, NPC_BASH_LEAST = 10, NPC_BASH_MOST = 16, NPC_BASH_TELL = 5;
	/** NPCs: anyone holding their guard up this long (ticks) is hiding behind it. */
	public static final int TURTLE_TICKS = 25;
	/** NPCs: how often (ticks) fighters facing other NPCs look for a chance (each facing a player looks every tick). */
	public static final int NPC_SCAN = 4;
	// ================================================================================================================

	/** What a body is doing, for its pose ({@code client/combat/BashPose}). */
	public static final int CHARGE = 0, CHARGE_FISTS = 1, BASH = 2, PUSH = 3, SHOVE = 4, SHOVE_HANDS = 5, KICK = 6;
	/** How long a strike's pose lasts (ticks), and a kick's. */
	public static final int STRIKE_TICKS = 7, KICK_TICKS = 10;

	/** How far into someone's attack a blow caught them: not at all, in the swing, in its wind-up (their startup). */
	public static final int NONE = 0, SWING = 1, STARTUP = 2;

	/** A move under way on a body: when it began (game time) and what it is. Synced for the pose, not saved. */
	public record Move(long start, int kind) {
		public static final StreamCodec<ByteBuf, Move> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Move::start, ByteBufCodecs.VAR_INT, Move::kind, Move::new);

		/** Whether this is a charge being held. */
		public boolean charging() {
			return kind == CHARGE || kind == CHARGE_FISTS;
		}

		/** How long it lasts (ticks; a charge lasts till it's let go). */
		public int ticks() {
			return kind == KICK ? KICK_TICKS : charging() ? CHARGE_MOST : STRIKE_TICKS;
		}
	}

	public static final AttachmentType<Move> MOVE = AttachmentRegistry.create(JaymosPowers.id("bash_move"),
		builder -> builder.syncWith(Move.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Client → server: a quick tap of attack with F held (the shove). */
	public record Tap() implements CustomPacketPayload {
		public static final Tap INSTANCE = new Tap();
		public static final Type<Tap> TYPE = new Type<>(JaymosPowers.id("bash_tap"));
		public static final StreamCodec<ByteBuf, Tap> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Tap> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: attack held with F long enough to charge ({@link #START}), let go to bash ({@link #RELEASE}), or the
	 * hold given up without a blow ({@link #DROP}: a screen opened).
	 */
	public record Charge(int what) implements CustomPacketPayload {
		public static final int START = 0, RELEASE = 1, DROP = 2;
		public static final Type<Charge> TYPE = new Type<>(JaymosPowers.id("bash_charge"));
		public static final StreamCodec<ByteBuf, Charge> CODEC = ByteBufCodecs.VAR_INT.map(Charge::new, Charge::what);

		@Override
		public Type<Charge> type() {
			return TYPE;
		}
	}

	/** Client → server: right click with F held (the kick). */
	public record Kick() implements CustomPacketPayload {
		public static final Kick INSTANCE = new Kick();
		public static final Type<Kick> TYPE = new Type<>(JaymosPowers.id("bash_kick"));
		public static final StreamCodec<ByteBuf, Kick> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Kick> type() {
			return TYPE;
		}
	}

	/** Who is charging a bash, since when (game time). */
	private static final Map<LivingEntity, Long> CHARGING = new WeakHashMap<>();
	/** When each may bash, and kick, again (game time). */
	private static final Map<LivingEntity, Long> NEXT = new WeakHashMap<>(), NEXT_KICK = new WeakHashMap<>();
	/** Bodies with a move's pose on them, to take it off when it's over. */
	private static final Map<LivingEntity, Boolean> POSED = new WeakHashMap<>();

	/** An NPC's move under way: at whom, when it goes (game time), and whether it's a kick (else a charged bash). */
	private record NpcMove(LivingEntity target, long at, boolean kick) {
	}

	private static final Map<Mob, NpcMove> NPC_MOVES = new WeakHashMap<>();
	/** When each NPC may next try a move (game time). */
	private static final Map<Mob, Long> NPC_NEXT = new WeakHashMap<>();
	/** Since when each fighter has held its guard up (game time). */
	private static final Map<LivingEntity, Long> GUARD_SINCE = new WeakHashMap<>();
	/** Every mob loaded, so the look for NPCs at each other skips the rest (items, corpses, arrows...) rather than walking every entity. */
	private static final Set<Mob> MOBS = Collections.newSetFromMap(new WeakHashMap<>());

	private Bash() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Tap.TYPE, Tap.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Charge.TYPE, Charge.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Kick.TYPE, Kick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Tap.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			// (a tap is the shove, or the grab on a foe who is down or getting up: Seize.grabDown; held and let go is the
			// grab: Seize.Ready)
			// at a live fish the tap grabs it by the tail (Kitchen's fishing, Vanilla+ 2026-12-10), or (Andy, 2026-12-13) a small
			// wild animal; with either hung from the hand, attack is TailHold's (a click shakes it, a hold kills it)
			if (com.jaymoskitchen.pw.core.TailHold.hanging(player) != null) {
				return;
			}
			if (!CHARGING.containsKey(player) && (com.jaymoskitchen.pw.core.Carry.grabFish(player) || com.jaymoskitchen.pw.core.Carry.grabByTail(player))) {
				return;
			}
			// (Hellish Quart picks) further out than a shove reaches, an armed tap at an armed foe beats their blade aside
			if (!CHARGING.containsKey(player) && !Seize.grabDown(player) && !Beat.tap(player)) {
				Shove.shove(player);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Charge.TYPE, (payload, context) -> charge(context.player(), payload.what()));
		ServerPlayNetworking.registerGlobalReceiver(Kick.TYPE, (payload, context) -> playerKick(context.player()));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				MOBS.add(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> MOBS.remove(entity));
		ServerTickEvents.END_SERVER_TICK.register(Bash::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && source.getEntity() instanceof LivingEntity && CHARGING.containsKey(entity)) {
				// struck in its wind-up: the charge is lost
				cancelCharge(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			CHARGING.clear();
			NEXT.clear();
			NEXT_KICK.clear();
			POSED.clear();
			NPC_MOVES.clear();
			NPC_NEXT.clear();
			GUARD_SINCE.clear();
			MOBS.clear();
		});
	}

	// ---- what's going on ---------------------------------------------------------------------------------------------

	/** Whether {@code body} is charging a bash just now (server). */
	public static boolean charging(LivingEntity body) {
		return CHARGING.containsKey(body);
	}

	/** Whether {@code body} is drawing a bow or crossbow, or readying a spear or trident: a ranged attack's wind-up. */
	public static boolean drawing(LivingEntity body) {
		if (!body.isUsingItem()) {
			return false;
		}
		ItemUseAnimation use = body.getUseItem().getUseAnimation();
		return use == ItemUseAnimation.BOW || use == ItemUseAnimation.CROSSBOW || use == ItemUseAnimation.SPEAR || use == ItemUseAnimation.TRIDENT;
	}

	/**
	 * Whether {@code body} is in the startup of an attack (server): winding up a blow (ours, Combo Clash's string's, a held
	 * heavy, a Kingdoms fighter's swing, a leap's crouch), drawing a bow, or charging a bash.
	 */
	public static boolean startup(LivingEntity body) {
		if (charging(body) || drawing(body)) {
			return true;
		}
		if (body instanceof ServerPlayer player) {
			return CombatMode.windingUp(player);
		}
		return body instanceof Mob mob && (AttackTells.windingUp(mob) || Pounce.winding(mob) || Tempo.kingdomsWindingUp(mob)
			|| NPC_MOVES.containsKey(mob));
	}

	/** How far into an attack {@code body} is just now ({@link #NONE}, {@link #SWING} or {@link #STARTUP}). Server. */
	public static int attack(LivingEntity body) {
		if (startup(body)) {
			return STARTUP;
		}
		if (body instanceof ServerPlayer player) {
			return CombatMode.swinging(player) ? SWING : NONE;
		}
		return body instanceof Mob mob && Pounce.flying(mob) ? SWING : NONE;
	}

	// ---- the player's keys ---------------------------------------------------------------------------------------------

	private static void charge(ServerPlayer player, int what) {
		long now = player.level().getGameTime();
		if (what == Charge.DROP) {
			cancelCharge(player);
			return;
		}
		if (what == Charge.START) {
			Long next = NEXT.get(player);
			if (!Shove.ready(player) || ShieldBang.ready(player) || next != null && now < next - 2 || !Feathers.canSpend(player, FEATHERS)
				|| CHARGING.containsKey(player)) {
				return;
			}
			if (Guard.raised(player)) {
				// the guard comes down for the wind-up
				player.stopUsingItem();
			}
			// (the client sends this once it has been held CHARGE_MIN ticks)
			CHARGING.put(player, now);
			pose(player, Shove.push(player) ? CHARGE_FISTS : CHARGE);
			return;
		}
		Long began = CHARGING.remove(player);
		if (began == null) {
			return;
		}
		if (!Shove.ready(player) || !Feathers.spend(player, FEATHERS)) {
			unpose(player);
			return;
		}
		bash(player, share(now - began));
	}

	/** How full a charge held {@code held} ticks past its start is (0-1). */
	private static float share(long held) {
		return Mth.clamp(held / (float) (CHARGE_FULL - CHARGE_MIN), 0.0F, 1.0F);
	}

	private static void playerKick(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long next = NEXT_KICK.get(player);
		if (player.isSpectator() || CHARGING.containsKey(player) || next != null && now < next - 2 || !Feathers.spend(player, KICK_FEATHERS)) {
			return;
		}
		if (Guard.raised(player)) {
			player.stopUsingItem();
		}
		// (the client keeps the guard down for KICK_RECOVERY ticks: BashClient)
		kick(player);
	}

	// ---- the moves -------------------------------------------------------------------------------------------------------

	/** {@code user} bashes (a push, bare-handed), {@code share} of a full charge, its feathers paid. */
	public static void bash(LivingEntity user, float share) {
		if (!(user.level() instanceof ServerLevel level)) {
			return;
		}
		NEXT.put(user, level.getGameTime() + COOLDOWN);
		boolean push = Shove.push(user);
		pose(user, push ? PUSH : BASH);
		user.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 look = Vec3.directionFromRotation(0.0F, user.getYRot());
		if (user.onGround() && !user.isPassenger()) {
			double step = Mth.lerp(share, STEP_LEAST, STEP_FULL);
			user.setDeltaMovement(look.x * step, user.getDeltaMovement().y, look.z * step);
			user.syncVelocity = true;
		}
		float damage = Mth.lerp(share, DAMAGE_LEAST, DAMAGE_FULL) * (push ? PUSH_SHARE : 1.0F);
		double force = Mth.lerp(share, SHOVE_LEAST, SHOVE_FULL);
		List<LivingEntity> near = inFront(user, REACH, ANGLE);
		for (LivingEntity target : near) {
			// (asked before the blow: the blow itself may spoil a wind-up)
			int caught = attack(target);
			breakGuard(level, target, GUARD_BREAK);
			staggersOnly(target);
			target.hurtServer(level, source(user), damage);
			if (!target.isAlive()) {
				continue;
			}
			boolean interrupted = interrupt(user, target, caught, true);
			if (!interrupted && !Stagger.stagger(level, target, user, user.position(), STAGGER, 0)) {
				DarktideStatus.stun(target, Shove.CHECK * 2);
			}
			Vec3 away = away(user, target, look);
			target.push(away.x * force, LIFT, away.z * force);
			offBalance(target, away, force, LIFT, interrupted ? INTERRUPT_STUN : Shove.CHECK * 2);
			WallBang.knocked(target, user);
			target.needsSync = true;
			if (user instanceof Player) {
				HitStop.hit(user, target, Shove.HOLD + 1);
			}
			Vec3 at = target.getBoundingBox().getCenter().subtract(away.scale(target.getBbWidth() * 0.5));
			if (push) {
				MagicFx.ring(level, at, Shove.RING_SIZE, Shove.RING_COLOR);
			} else {
				ClashFx.clang(level, at, look, user.getMainHandItem(), target.getMainHandItem());
			}
		}
		level.playSound(null, user.getX(), user.getEyeY(), user.getZ(), near.isEmpty() ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_STRONG,
			user.getSoundSource(), 1.0F, push ? 0.8F : 0.7F);
		if (!near.isEmpty()) {
			level.playSound(null, user.getX(), user.getEyeY(), user.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, user.getSoundSource(), 1.0F, 0.75F);
		}
	}

	/** {@code user} kicks (a player's feathers paid): never charged; it knocks a raised guard aside. */
	public static void kick(LivingEntity user) {
		if (!(user.level() instanceof ServerLevel level)) {
			return;
		}
		NEXT_KICK.put(user, level.getGameTime() + KICK_COOLDOWN);
		pose(user, KICK);
		Vec3 look = Vec3.directionFromRotation(0.0F, user.getYRot());
		List<LivingEntity> near = inFront(user, KICK_REACH, KICK_ANGLE);
		for (LivingEntity target : near) {
			boolean grounded = isGrounded(target);
			int caught = attack(target);
			boolean guarded = breakGuard(level, target, KICK_GUARD_BREAK);
			if (!grounded) {
				staggersOnly(target);
			}
			target.hurtServer(level, source(user), KICK_DAMAGE);
			if (!target.isAlive()) {
				continue;
			}
			Vec3 away = away(user, target, look);
			if (grounded) {
				// kicking a downed, ragdolled, tripped or rising enemy knocks them back down onto the ground
				GroundFight.onKicked(user, target);
				boolean ragdolled = target instanceof Mob mob
					&& com.jaymoskitchen.pw.power.web.KitchenCompat.knockBackLimp(mob, away.x * KICK_SHOVE, KICK_LIFT, away.z * KICK_SHOVE);
				if (!ragdolled && !Downed.isDowned(target)) {
					knockDown(target, KNOCKDOWN);
				}
				target.push(away.x * KICK_SHOVE, KICK_LIFT, away.z * KICK_SHOVE);
				WallBang.knocked(target, user);
				target.needsSync = true;
			} else {
				boolean interrupted = interrupt(user, target, caught, false);
				if (!interrupted) {
					DarktideStatus.stun(target, guarded ? KICK_CHECK : Shove.CHECK);
					if (guarded && target instanceof ServerPlayer player) {
						Tempo.lockGuard(player, KICK_CHECK, false);
					}
				}
				target.push(away.x * KICK_SHOVE, KICK_LIFT, away.z * KICK_SHOVE);
				offBalance(target, away, KICK_SHOVE, KICK_LIFT, interrupted ? INTERRUPT_STUN : guarded ? KICK_CHECK : 0);
				WallBang.knocked(target, user);
				target.needsSync = true;
			}
			if (user instanceof Player) {
				HitStop.hit(user, target, Shove.HOLD);
			}
			MagicFx.ring(level, target.getBoundingBox().getCenter(), Shove.RING_SIZE, Shove.RING_COLOR);
		}
		level.playSound(null, user.getX(), user.getY() + 0.5, user.getZ(), near.isEmpty() ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_KNOCKBACK,
			user.getSoundSource(), 1.0F, 0.6F);
		if (!near.isEmpty()) {
			level.playSound(null, user.getX(), user.getY() + 0.5, user.getZ(), SoundEvents.PLAYER_SMALL_FALL, user.getSoundSource(), 1.0F, 0.6F);
		}
	}

	/**
	 * {@code by}'s shove, bash or kick met {@code target}, {@code caught} that far into an attack ({@link #attack}, asked
	 * before the blow): the attack is spoiled, and {@code target} is stunned, or knocked down if {@code charged} caught its
	 * startup. False if it wasn't attacking.
	 */
	public static boolean interrupt(LivingEntity by, LivingEntity target, int caught, boolean charged) {
		if (caught == NONE || !(target.level() instanceof ServerLevel level) || !target.isAlive()) {
			return false;
		}
		spoil(target);
		boolean down = charged && caught == STARTUP && knockDown(target, KNOCKDOWN);
		if (!down) {
			stun(level, by, target, INTERRUPT_STUN);
		}
		Vec3 at = target.getBoundingBox().getCenter();
		MagicFx.ring(level, at, INTERRUPT_SIZE, INTERRUPT_COLOR);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, by.getSoundSource(), 1.0F, down ? 0.6F : 0.85F);
		return true;
	}

	/**
	 * The shove, bash or kick about to hurt {@code target} only staggers it: the floor for big hits
	 * ({@link com.jaymoskitchen.ragdoll.HeavyHits}) counts a blow by its share of the body's health, so a light shove laid
	 * anyone frail on their back. What is meant to floor ({@link #interrupt}, a wall, a kick at one down) still does.
	 */
	static void staggersOnly(LivingEntity target) {
		if (target instanceof Mob mob) {
			com.jaymoskitchen.ragdoll.MobRagdolls.heavyBlow(mob);
		}
	}

	/** {@code target}, shoved {@code away} at this speed, catches its balance where it's seen, and reels on for {@code reel} ticks. */
	static void offBalance(LivingEntity target, Vec3 away, double force, double lift, int reel) {
		if (com.jaymoskitchen.ragdoll.BalanceShoves.shove(target, away.x * force, lift, away.z * force, 0.6, 0.5F, reel)) {
			Stagger.told(target);
		}
	}

	/** Whatever {@code target} was winding up or swinging is lost. */
	private static void spoil(LivingEntity target) {
		cancelCharge(target);
		if (drawing(target)) {
			target.stopUsingItem();
		}
		if (target instanceof Mob mob) {
			NPC_MOVES.remove(mob);
			Tempo.spoil(mob);
		}
	}

	/** {@code target} is stunned {@code ticks}: it reels (where it can), a player's string and guard are held back, a mob's mind stops. */
	private static void stun(ServerLevel level, LivingEntity by, LivingEntity target, int ticks) {
		Stagger.stagger(level, target, by, by.position(), 1.0F, 0);
		if (target instanceof ServerPlayer player) {
			CombatMode.stun(player, ticks);
			Tempo.lockGuard(player, ticks / 2, false);
		} else {
			DarktideStatus.stun(target, ticks);
		}
	}

	/**
	 * {@code target} is knocked down for {@code ticks}: flat on its back if it's a player or built like a person, sprawled
	 * if it's another mob. False (stun it instead) for a boss, anything immovable, ridden, downed or already down.
	 */
	public static boolean knockDown(LivingEntity target, int ticks) {
		if (!Stagger.staggerable(target)) {
			return false;
		}
		if (Tripped.knockDown(target, ticks)) {
			if (target instanceof ServerPlayer player) {
				CombatMode.stun(player, ticks);
			}
			return true;
		}
		if (target instanceof Mob mob && Wounds.plan(mob) != BodyPlan.HUMANOID) {
			Pounce.sprawl(mob, ticks);
			return true;
		}
		return false;
	}

	/** Knocks aside a guard {@code target} has up (a shield, a weapon's guard, Combo Clash's block) for {@code seconds}. True if one was up. */
	public static boolean breakGuard(ServerLevel level, LivingEntity target, float seconds) {
		boolean was = false;
		if (target.isUsingItem() && target.getUseItem().has(DataComponents.BLOCKS_ATTACKS)) {
			ItemStack guard = target.getUseItem();
			BlocksAttacks blocks = guard.get(DataComponents.BLOCKS_ATTACKS);
			if (blocks != null) {
				blocks.disable(level, target, seconds, guard);
			}
			target.stopUsingItem();
			was = true;
		}
		if (target instanceof ServerPlayer player && CombatMode.breakBlock(player)) {
			was = true;
		}
		return was;
	}

	// ---- who is struck ------------------------------------------------------------------------------------------------------

	private static boolean isGrounded(LivingEntity entity) {
		return Downed.isDowned(entity) || Tripped.tripped(entity)
			|| com.jaymoskitchen.pw.power.web.KitchenCompat.isLimp(entity)
			|| com.jaymoskitchen.pw.power.web.KitchenCompat.isRising(entity);
	}

	/**
	 * Who a move of {@code user}'s strikes: anyone in front within {@code reach} and {@code angle} degrees each side, in
	 * sight; never an ally, your own pets or what you ride. An NPC strikes only the one it's fighting.
	 */
	public static List<LivingEntity> inFront(LivingEntity user, double reach, double angle) {
		Vec3 eye = user.getEyePosition();
		Vec3 waist = user.position().add(0.0, user.getBbHeight() * 0.5, 0.0);
		Vec3 look = Vec3.directionFromRotation(0.0F, user.getYRot());
		LivingEntity foe = user instanceof Mob mob ? mob.getTarget() : null;
		return user.level().getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(reach), e -> {
			if (e == user || !e.isAlive() || e.isSpectator() || user.isAlliedTo(e) || e.getRootVehicle() == user.getRootVehicle()
				|| e instanceof TamableAnimal pet && user instanceof Player player && pet.isOwnedBy(player)
				|| user instanceof Mob && e != foe) {
				return false;
			}
			Vec3 to = e.getBoundingBox().getCenter().subtract(user.position());
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			Vec3 origin = isGrounded(e) ? waist : eye;
			return Math.sqrt(e.getBoundingBox().distanceToSqr(origin)) <= reach && flat.lengthSqr() >= 1.0E-4
				&& flat.normalize().dot(look) >= Math.cos(Math.toRadians(angle)) && user.hasLineOfSight(e);
		});
	}

	/** The blow's damage source: a player's attack, or a mob's. */
	public static DamageSource source(LivingEntity user) {
		return user instanceof Player player ? user.damageSources().playerAttack(player) : user.damageSources().mobAttack(user);
	}

	private static Vec3 away(LivingEntity user, LivingEntity target, Vec3 look) {
		Vec3 away = target.position().subtract(user.position()).multiply(1.0, 0.0, 1.0);
		return away.lengthSqr() < 1.0E-4 ? look : away.normalize();
	}

	// ---- poses ------------------------------------------------------------------------------------------------------

	/** {@code body} starts a move's pose ({@link #CHARGE} ... {@link #KICK}). */
	public static void pose(LivingEntity body, int kind) {
		body.setAttached(MOVE, new Move(body.level().getGameTime(), kind));
		POSED.put(body, Boolean.TRUE);
		if (body instanceof net.minecraft.server.level.ServerPlayer player) {
			// a kick, shove or bash is a swing: no wind comes back in a fight while it's thrown (a held charge, while held)
			com.jaymoskitchen.pw.stamina.Feathers.act(player, kind == KICK ? KICK_TICKS : STRIKE_TICKS);
		}
	}

	private static void unpose(LivingEntity body) {
		if (body.getAttached(MOVE) != null) {
			body.removeAttached(MOVE);
		}
	}

	/** {@code body}'s charge is lost (struck, interrupted, or it can't go on). */
	public static void cancelCharge(LivingEntity body) {
		if (CHARGING.remove(body) != null) {
			unpose(body);
		}
		if (body instanceof Mob mob && NPC_MOVES.remove(mob) != null) {
			unpose(mob);
		}
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (LivingEntity body : new ArrayList<>(POSED.keySet())) {
			Move move = body.getAttached(MOVE);
			long now = body.level().getGameTime();
			if (move == null || body.isRemoved() || !body.isAlive()) {
				POSED.remove(body);
				CHARGING.remove(body);
				continue;
			}
			if (move.charging() ? !CHARGING.containsKey(body) : now - move.start() >= move.ticks()) {
				POSED.remove(body);
				unpose(body);
			}
		}
		for (Map.Entry<LivingEntity, Long> entry : new ArrayList<>(CHARGING.entrySet())) {
			LivingEntity body = entry.getKey();
			if (!body.isAlive() || Downed.isDowned(body) || Tripped.tripped(body) || body instanceof Player player && !Shove.ready(player)) {
				cancelCharge(body);
			} else if (body instanceof ServerPlayer player && body.level().getGameTime() - entry.getValue() >= CHARGE_MOST - CHARGE_MIN) {
				// held as long as it goes: it goes by itself
				CHARGING.remove(player);
				if (Feathers.spend(player, FEATHERS)) {
					bash(player, 1.0F);
				} else {
					unpose(player);
				}
			}
		}
		npcTick(server);
	}

	/**
	 * NPCs' shoves, kicks and charged bashes, at players and at each other. A fighter close to its foe gets a chance at one
	 * whenever the foe starts a blow (or draws a bow), holds a heavy or a charge, or hides behind their guard; a roll that
	 * comes to nothing waits {@link #NPC_REROLL} ticks, a move {@link #NPC_GAP}. Fighters at a player look every tick, the
	 * rest every {@link #NPC_SCAN}.
	 */
	private static void npcTick(MinecraftServer server) {
		for (Map.Entry<Mob, NpcMove> entry : new ArrayList<>(NPC_MOVES.entrySet())) {
			npcMove(entry.getKey(), entry.getValue());
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator() || player.isCreative()) {
				GUARD_SINCE.remove(player);
				continue;
			}
			ServerLevel level = player.level();
			for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(NPC_REACH + 1.0), m -> fighter(m, player))) {
				respond(level, mob, player);
			}
		}
		if (server.getTickCount() % NPC_SCAN != 0) {
			return;
		}
		// NPCs at each other (Andy, 2026-12-02: "why not each other?"): every fighter whose foe isn't a player, a few times a second
		// (gathered first: a move that kills can bring a mob into the world mid-walk)
		List<Mob> near = new ArrayList<>();
		for (Mob mob : MOBS) {
			if (mob.getTarget() instanceof LivingEntity foe && !(foe instanceof Player) && foe.level() == mob.level()
				&& mob.distanceToSqr(foe) <= NPC_REACH * NPC_REACH) {
				near.add(mob);
			}
		}
		for (Mob mob : near) {
			if (mob.level() instanceof ServerLevel level && mob.getTarget() instanceof LivingEntity foe && !(foe instanceof Player)
				&& foe.level() == level && mob.distanceToSqr(foe) <= NPC_REACH * NPC_REACH && fighter(mob, foe)) {
				respond(level, mob, foe);
			}
		}
	}

	/** Whether {@code foe} has its guard up just now: a raised shield or weapon, or Combo Clash's block. Its start is kept for the turtle. */
	private static boolean guarding(LivingEntity foe, long now) {
		boolean up = foe instanceof Player player ? Guard.raised(player) || foe instanceof ServerPlayer server && CombatMode.blocking(server)
			: foe.isUsingItem() && foe.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
		if (!up) {
			GUARD_SINCE.remove(foe);
		} else {
			GUARD_SINCE.putIfAbsent(foe, now);
		}
		return up;
	}

	/**
	 * {@code mob}, a fighter close to {@code foe} (a player, or another NPC), gets its chance at a move: a shove or kick at a
	 * blow {@code foe} starts, a charged bash at a heavy or a charge it holds, a kick at a guard it hides behind.
	 */
	private static void respond(ServerLevel level, Mob mob, LivingEntity foe) {
		long now = level.getGameTime();
		Long next = NPC_NEXT.get(mob);
		boolean up = guarding(foe, now);
		if (next != null && now < next || mob.distanceTo(foe) > NPC_REACH) {
			return;
		}
		int attack = attack(foe);
		Long since = up ? GUARD_SINCE.get(foe) : null;
		boolean turtle = since != null && now - since >= TURTLE_TICKS;
		if (attack == NONE && !turtle || !mob.hasLineOfSight(foe)) {
			return;
		}
		boolean held = attack == STARTUP && (charging(foe) || foe instanceof ServerPlayer player && CombatMode.held(player));
		float roll = mob.getRandom().nextFloat();
		if (attack == NONE) {
			// a turtle: kick the guard aside
			if (roll < NPC_TURTLE_KICK_CHANCE) {
				startKick(level, mob, foe);
			} else {
				NPC_NEXT.put(mob, now + NPC_REROLL);
			}
			return;
		}
		float bash = held ? NPC_BASH_CHANCE : 0.0F;
		if (roll < bash) {
			startBash(level, mob, foe);
		} else if (roll < bash + NPC_SHOVE_CHANCE) {
			face(mob, foe);
			NPC_NEXT.put(mob, now + NPC_GAP);
			Shove.strike(mob);
		} else if (roll < bash + NPC_SHOVE_CHANCE + NPC_KICK_CHANCE) {
			startKick(level, mob, foe);
		} else {
			NPC_NEXT.put(mob, now + NPC_REROLL);
		}
	}

	/** Whether {@code mob} fights {@code foe} hand to hand and could shove, bash or kick: built like a person, not the mindless dead, free to act. */
	private static boolean fighter(Mob mob, LivingEntity foe) {
		return mob.isAlive() && mob.getTarget() == foe && !mob.isNoAi() && Wounds.plan(mob) == BodyPlan.HUMANOID
			&& !mob.getType().builtInRegistryHolder().is(EntityTypeTags.UNDEAD) && !mob.isPassenger() && !DarktideStatus.stunned(mob) && !Downed.isDowned(mob)
			&& !Tripped.tripped(mob) && !Pounce.sprawled(mob) && !AttackTells.windingUp(mob) && !NPC_MOVES.containsKey(mob)
			&& !drawing(mob) && !Stagger.reeling(mob);
	}

	/** {@code mob} turns on {@code target} and kicks (a downed one getting up and kicking as it rises: {@code DownedFight}). */
	public static void npcKick(ServerLevel level, Mob mob, LivingEntity target) {
		mob.setTarget(target);
		startKick(level, mob, target);
	}

	private static void startKick(ServerLevel level, Mob mob, LivingEntity target) {
		long now = level.getGameTime();
		NPC_NEXT.put(mob, now + NPC_GAP);
		NPC_MOVES.put(mob, new NpcMove(target, now + NPC_KICK_WINDUP, true));
		AttackTells.tellYellow(level, mob, NPC_KICK_WINDUP);
	}

	private static void startBash(ServerLevel level, Mob mob, LivingEntity target) {
		long now = level.getGameTime();
		int windup = NPC_BASH_LEAST + mob.getRandom().nextInt(NPC_BASH_MOST - NPC_BASH_LEAST + 1);
		NPC_NEXT.put(mob, now + NPC_GAP);
		NPC_MOVES.put(mob, new NpcMove(target, now + windup, false));
		CHARGING.put(mob, now);
		pose(mob, Shove.push(mob) ? CHARGE_FISTS : CHARGE);
	}

	/** An NPC's kick or charged bash winding up: held still and facing its foe, then thrown. */
	private static void npcMove(Mob mob, NpcMove move) {
		LivingEntity target = move.target();
		if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive() || !target.isAlive() || mob.getTarget() != target
			|| DarktideStatus.stunned(mob) || Downed.isDowned(mob) || Tripped.tripped(mob) || target.level() != mob.level()) {
			cancelCharge(mob);
			return;
		}
		long now = level.getGameTime();
		mob.getNavigation().stop();
		face(mob, target);
		if (!move.kick() && now == move.at() - NPC_BASH_TELL) {
			// its white tell, just before it goes
			AttackTells.tell(level, mob, false, NPC_BASH_TELL);
		}
		if (now < move.at()) {
			return;
		}
		NPC_MOVES.remove(mob);
		if (move.kick()) {
			kick(mob);
		} else {
			Long began = CHARGING.remove(mob);
			bash(mob, share(began == null ? 0L : now - began));
		}
	}

	/** {@code mob} turns square to {@code target}. */
	private static void face(Mob mob, LivingEntity target) {
		double dx = target.getX() - mob.getX(), dz = target.getZ() - mob.getZ();
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
	}
}
