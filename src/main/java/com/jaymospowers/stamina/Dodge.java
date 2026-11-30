package com.jaymospowers.stamina;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Armed;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.ArmourEase;
import com.jaymospowers.core.ArmourKind;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Ledge;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.tinkering.smithing.LightArmour;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

/**
 * (0.15.5) The dodge, replacing Combat Roll: our own after Elenai Dodge 2's ideas (see {@code docs/dodge.md}). Left
 * Alt, or Sneak tapped twice, hops you {@link #SPEED} along the way you're holding (back if you hold nothing), on the
 * ground only, for {@link #COST} of your {@link Feathers}. For the first {@link #EVADE_TICKS} of it a melee blow or a
 * projectile misses you. Hunger: {@link #EXHAUSTION}.
 * <p>Movement is the client's: it hops at once and tells the server ({@link Start}); the server checks the rules
 * ({@link #canDodge}, the cooldown, the feathers), spends, opens the evasion window, plays the whoosh for everyone and
 * tells the powers ({@link #onDodge}: Darktide's evasions, the Corrupted blink).
 * <p>(0.15.74) The roll: {@link #ROLLING} is synced to everyone so they see the body tumble the way you went
 * ({@code DodgeRollPose}); your own client draws it at once. While it rolls the body is a block high at most
 * ({@link #rollingLow}), so a roll goes under a low gap.
 */
public final class Dodge {
	// ===== the knobs ================================================================================================
	/** Feathers a dodge costs (half-feathers: 6 is three icons). */
	public static final int COST = 6;
	/** The hop: speed along the ground and up (blocks/tick). */
	public static final double SPEED = 0.85, UP = 0.2;
	/** Ticks between dodges. */
	public static final int COOLDOWN = 10;
	/** Ticks from the start in which a blow or projectile misses. */
	public static final int EVADE_TICKS = 5;
	/** A hop is backward when it points more than 120 degrees from where the dodger faces (cosine of that angle). */
	public static final double BACKWARD_COS = -0.5;
	/** A full mailed-leather set's backward evade knocks an arrow aside at this share of its speed, then rests this long (ticks), less each Projectile Protection level worn by this much, and never less than the minimum. */
	static final double KNOCK_SPEED = 0.4;
	static final int KNOCK_REST = 20 * 15, KNOCK_PROTECTION = 10, KNOCK_REST_MIN = 20 * 5;
	/** Hunger (exhaustion; 4 is a hunger point) per dodge. */
	public static final float EXHAUSTION = 0.4F;
	/** The server lets a dodge through this many ticks early (client and server clocks differ a little). */
	static final int COOLDOWN_SLACK = 3;
	/** How long the drawn roll takes (ticks): one full tumble. */
	public static final int ROLL_TICKS = 5;
	/**
	 * Andy: "holding the button should make you cover a bit more ground, then gradually transition to prone". The Dodge
	 * key held into a roll ({@link #ROLL_HOLD_TICKS}, {@link #LANDING_HOLD_TICKS}) makes it the long roll: the tumble lasts
	 * {@link #LONG_ROLL_TICKS} in all, carried along the ground at {@link #LONG_SPEED_START} easing to {@link #LONG_SPEED_END}
	 * (blocks/tick), and if the key is still held as it ends you crouch, then go on down into prone ({@code DodgeClient}).
	 */
	public static final int LONG_ROLL_TICKS = 9;
	public static final double LONG_SPEED_START = 0.24, LONG_SPEED_END = 0.08;
	/**
	 * Andy (2026-11-25): "extend the required hold time for alt to go prone ... maybe make it more akin to arc raiders,
	 * where they tap for a dodge and hold for a roll". The three lengths of one press of the Dodge key, counted from the
	 * press (ticks; 20 a second):
	 * <ul>
	 * <li>let go before {@link #ROLL_HOLD_TICKS}: a tap, the upright dodge (the dash);</li>
	 * <li>still held at {@link #ROLL_HOLD_TICKS}: the dash goes on into the long roll, and let go any time after that you
	 * come up on your feet;</li>
	 * <li>still held as the roll ends you go straight on into prone, sliding onto the belly along the roll's way
	 * ({@link #PRONE_SLIDE_SPEED}; Andy, 2026-11-28, MGSV's prone, his pick "A"). It used to come up into a crouch and go
	 * down only at a 26-tick hold; with no room to lie down there, you stand.</li>
	 * </ul>
	 * A landing roll is a roll from the start: held {@link #LANDING_HOLD_TICKS} into it, it goes long, then the same
	 * crouch and prone (counted from the press in the air).
	 */
	public static final int ROLL_HOLD_TICKS = 5, LANDING_HOLD_TICKS = 3;
	/**
	 * (Andy, 2026-11-28, MGSV's prone) A long roll held all the way through goes straight on into prone as it ends: the
	 * push along the roll's way it slides onto the belly with (blocks/tick), left to the ground's friction.
	 */
	public static final double PRONE_SLIDE_SPEED = 0.2;
	/**
	 * Andy (2026-11-23): "pressing the alt key and a direction should make you do a short dash, saving the hold for our
	 * current combat roll, and releasing it before the end to stay on your feet, holding longer retains the prone", so a
	 * heavy (red-glint) blow can be slipped and answered on your feet. A tap on the ground is the dash: a skim along the
	 * ground at {@link #DASH_SPEED} with {@link #DASH_UP} lift, upright, with the dodge's evasion window and cost. Still
	 * held {@link #ROLL_HOLD_TICKS} into it, the dash goes on into the long roll ({@link #LONG_ROLL_TICKS}).
	 */
	public static final double DASH_SPEED = 0.7, DASH_UP = 0.08;
	/** How long a dash counts as one (ticks): the server turns it into a roll only this soon after it began. */
	public static final int DASH_TICKS = 10;
	/** The flip: feathers it costs, the push along the way you hold and up (blocks/tick), how much of your own speed is kept, and how long the turn takes (ticks). */
	public static final int FLIP_COST = 4;
	public static final double FLIP_SPEED = 0.42, FLIP_UP = 0.3, FLIP_KEEP = 0.6;
	public static final int FLIP_TICKS = 10;
	/** The powers whose holders get the flip's lift ({@link #flipLift}): they fly, or are stronger, or bend their own weight. */
	public static final java.util.Set<String> LIFT_POWERS = java.util.Set.of("web", "gravity", "darktide", "wind", "zfighter", "smoke");
	// ================================================================================================================

	/** Client → server: a dodge started along {@code (x, z)} (a unit vector on the ground): the upright dash, or a roll (a landing roll). */
	public record Start(float x, float z, boolean dash) implements CustomPacketPayload {
		public static final Type<Start> TYPE = new Type<>(JaymosPowers.id("dodge"));
		public static final StreamCodec<ByteBuf, Start> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Start::x, ByteBufCodecs.FLOAT, Start::z,
			ByteBufCodecs.BOOL, Start::dash, Start::new);

		@Override
		public Type<Start> type() {
			return TYPE;
		}
	}

	/** Client → server: a flip started in the air along {@code (x, z)} (a unit vector on the ground). */
	public record Flip(float x, float z) implements CustomPacketPayload {
		public static final Type<Flip> TYPE = new Type<>(JaymosPowers.id("dodge_flip"));
		public static final StreamCodec<ByteBuf, Flip> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Flip::x, ByteBufCodecs.FLOAT, Flip::z, Flip::new);

		@Override
		public Type<Flip> type() {
			return TYPE;
		}
	}

	/** Client → server: the Dodge key is still held {@link #ROLL_HOLD_TICKS} in: a dash goes on into the long roll ({@link #LANDING_HOLD_TICKS}: a landing roll goes long). */
	public record Extend() implements CustomPacketPayload {
		public static final Type<Extend> TYPE = new Type<>(JaymosPowers.id("dodge_extend"));
		public static final StreamCodec<ByteBuf, Extend> CODEC = StreamCodec.unit(new Extend());

		@Override
		public Type<Extend> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: in Combo Clash's combat mode, its dash (on the same key) held {@link #CLASH_ROLL_HOLD_TICKS}: our
	 * long roll takes over from it along {@code (x, z)} (a unit vector on the ground), as a held dash of ours goes on into one.
	 */
	public record ClashRoll(float x, float z) implements CustomPacketPayload {
		public static final Type<ClashRoll> TYPE = new Type<>(JaymosPowers.id("dodge_clash_roll"));
		public static final StreamCodec<ByteBuf, ClashRoll> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, ClashRoll::x, ByteBufCodecs.FLOAT, ClashRoll::z, ClashRoll::new);

		@Override
		public Type<ClashRoll> type() {
			return TYPE;
		}
	}

	/**
	 * Andy (2026-11-28): "the dash i want should be quick and short, and holding the button should extend it into the long
	 * roll, good for covering distance and escaping aoe attacks or groups". Combo Clash's dash (cut to 3 ticks,
	 * {@code ComboClashCompat}) held this long goes on into our long roll, just as it ends.
	 */
	public static final int CLASH_ROLL_HOLD_TICKS = 3;

	/**
	 * A dodge's roll: when it started, which way it went (a unit vector on the ground), whether it's the flip in the air,
	 * whether the key was held into it so it's the long roll ({@link #LONG_ROLL_TICKS}), whether it's the upright dash
	 * (no tumble, the body stays standing: nothing drawn, not low), and whether it's a long roll a held dash went on
	 * into ({@code fromDash}: long from its first tick, and drawn coming out of the dash's stance, {@code DodgeRollPose}).
	 */
	public record Rolling(long start, float x, float z, boolean flip, boolean extended, boolean dash, boolean fromDash) {
		public static final StreamCodec<ByteBuf, Rolling> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Rolling::start,
			ByteBufCodecs.FLOAT, Rolling::x,
			ByteBufCodecs.FLOAT, Rolling::z,
			ByteBufCodecs.BOOL, Rolling::flip,
			ByteBufCodecs.BOOL, Rolling::extended,
			ByteBufCodecs.BOOL, Rolling::dash,
			ByteBufCodecs.BOOL, Rolling::fromDash,
			Rolling::new);

		public Rolling(long start, float x, float z, boolean flip) {
			this(start, x, z, flip, false, false, false);
		}

		/** How long this one's turn takes (ticks). */
		public int ticks() {
			return this.dash ? DASH_TICKS : this.flip ? FLIP_TICKS : this.extended ? LONG_ROLL_TICKS : ROLL_TICKS;
		}
	}

	/**
	 * How far through its one tumble a ground roll is drawn (0 to 1), {@code elapsed} ticks in. A roll a held dash went on
	 * into ({@code fromDash}) is long from its first tick, so it turns evenly over {@link #LONG_ROLL_TICKS}. A landing roll
	 * made long goes as a short one does for its first {@link #LANDING_HOLD_TICKS} (it's only known to be long then), then
	 * turns slower to end at {@link #LONG_ROLL_TICKS}, so nothing jumps when it becomes long.
	 */
	public static float rollShare(float elapsed, boolean extended, boolean fromDash) {
		if (extended && fromDash) {
			return elapsed / LONG_ROLL_TICKS;
		}
		if (extended && elapsed > LANDING_HOLD_TICKS) {
			elapsed = LANDING_HOLD_TICKS + (elapsed - LANDING_HOLD_TICKS) * (ROLL_TICKS - LANDING_HOLD_TICKS) / (float)(LONG_ROLL_TICKS - LANDING_HOLD_TICKS);
		}
		return elapsed / ROLL_TICKS;
	}

	/** (0.15.74) On a player who's dodging (or last did): synced to everyone, who draw the roll. */
	public static final AttachmentType<Rolling> ROLLING = AttachmentRegistry.create(JaymosPowers.id("dodge_roll"),
		builder -> builder.syncWith(Rolling.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/**
	 * Rubber-folk and Verdants (Kingdoms' heritage tags) do not tumble: their dodge is a long lean away, the body drawn
	 * out thin ({@code DodgeRollPose}). Seen by all, set by the server every {@link #STRETCHY_EVERY} ticks; not saved.
	 */
	public static final AttachmentType<Boolean> STRETCHY = AttachmentRegistry.create(JaymosPowers.id("dodge_stretchy"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	static final int STRETCHY_EVERY = 40;
	private static final List<String> STRETCHY_TAGS = List.of("jaymoskingdoms_heritage_rubberfolk", "jaymoskingdoms_heritage_verdant");

	/**
	 * Client only: the local player's entity id and the game time their own roll began, so the low body shows the moment
	 * they hop (before the server's copy comes back).
	 */
	public static volatile int localRollId = -1;
	public static volatile long localRollStart = Long.MIN_VALUE / 2;
	/** Client only: how long the local player's own roll keeps the low body ({@link #ROLL_TICKS}, or the long roll's). */
	public static volatile int localRollTicks = ROLL_TICKS;

	/**
	 * Whether {@code player} is in a dodge's roll on the ground (not the flip in the air), rolled up small: for those
	 * {@link #ROLL_TICKS} ticks (a long roll's {@link #LONG_ROLL_TICKS}) the body is the crawl's low one ({@code CrawlPlayerMixin}), so a roll goes under a gap a block
	 * and a half high. Standing up afterwards is vanilla's: a crouch or crawl is kept until there's room. Either side.
	 */
	public static boolean rollingLow(Player player) {
		long now = player.level().getGameTime();
		if (player.level().isClientSide() && player.getId() == localRollId && now - localRollStart < localRollTicks) {
			return true;
		}
		Rolling rolling = player.getAttached(ROLLING);
		return rolling != null && !rolling.flip() && !rolling.dash() && now - rolling.start() < rolling.ticks();
	}

	/** Told of every dodge the server lets through. */
	@FunctionalInterface
	public interface Listener {
		void dodged(ServerPlayer player, Vec3 direction);
	}

	/** Server: whether each player's last dodge hopped backward (from the Start payload's direction against where they faced). */
	private static final Map<UUID, Boolean> BACKWARD = new HashMap<>();
	/** Server: game time each player's mailed backstep may knock an arrow aside again. */
	private static final Map<UUID, Long> KNOCK_READY = new HashMap<>();
	private static final List<Listener> LISTENERS = new ArrayList<>();
	/** Server: game time of each player's last dodge. */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Dodge() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Start.TYPE, Start.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Start.TYPE, (payload, ctx) -> start(ctx.player(), payload));
		PayloadTypeRegistry.serverboundPlay().register(Flip.TYPE, Flip.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Flip.TYPE, (payload, ctx) -> flip(ctx.player(), payload));
		PayloadTypeRegistry.serverboundPlay().register(Extend.TYPE, Extend.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Extend.TYPE, (payload, ctx) -> extend(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(ClashRoll.TYPE, ClashRoll.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ClashRoll.TYPE, (payload, ctx) -> clashRoll(ctx.player(), payload));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && evades(player, source)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LAST.remove(handler.player.getUUID());
			BACKWARD.remove(handler.player.getUUID());
			KNOCK_READY.remove(handler.player.getUUID());
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % STRETCHY_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				boolean stretchy = false;
				for (String tag : STRETCHY_TAGS) {
					stretchy |= player.entityTags().contains(tag);
				}
				if (stretchy != Boolean.TRUE.equals(player.getAttached(STRETCHY))) {
					if (stretchy) {
						player.setAttached(STRETCHY, true);
					} else {
						player.removeAttached(STRETCHY);
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LAST.clear();
			BACKWARD.clear();
			KNOCK_READY.clear();
		});
	}

	/** Tells {@code listener} of every dodge from now on. */
	public static void onDodge(Listener listener) {
		LISTENERS.add(listener);
	}

	/**
	 * Whether {@code player} may dodge now (both sides): on their own feet on the ground, in none of the powers' own
	 * moves, and not on a broken leg out of a splint (Wounds' {@link Breaks#legsUsable}, synced). Never lying prone
	 * ({@link Crawl#crawling}; Andy, 2026-11-28: "you shouldnt be able to dash while prone").
	 */
	public static boolean canDodge(Player player) {
		return player.onGround() && Ledge.canHang(player) && !Ledge.onLedge(player) && !player.isUsingItem() && Breaks.legsUsable(player)
			&& !Crawl.crawling(player);
	}

	/**
	 * Andy: "its tied to weapon forms but activated by dodging in midair, after a jump". Whether {@code player} may turn
	 * the flip now (both sides): in the air on their own legs, a weapon in hand ({@link Armed#kind}), and Weapon Forms
	 * learnt ({@link KingdomsCompat#knowsForms}). That it follows a jump is the client's to know ({@code DodgeClient}).
	 */
	public static boolean canFlip(Player player) {
		return !player.onGround() && !player.isInWater() && !player.isFallFlying() && !player.getAbilities().flying && !player.isPassenger()
			&& !player.isUsingItem() && Ledge.canHang(player) && !Ledge.onLedge(player) && Breaks.legsUsable(player)
			&& Armed.kind(player.getMainHandItem()) != null && KingdomsCompat.knowsForms(player);
	}

	/**
	 * Andy: the flip "gives a lift if you have a flight ability. or increased strength / weight manipulation (web gravity,
	 * darktide, wind, zfighter, smoke, etc)". The lift {@code player}'s flip gets (both sides): {@link #FLIP_UP} for a
	 * {@link #LIFT_POWERS} holder, anyone who may fly, anyone under Strength and anyone with brawn (Might, size); none
	 * for the rest, whose flip only carries the jump they made.
	 */
	public static double flipLift(Player player) {
		net.minecraft.resources.Identifier power = player.getAttached(com.jaymospowers.core.Powers.POWER);
		boolean lifted = power != null && LIFT_POWERS.contains(power.getPath()) || player.getAbilities().mayfly
			|| player.hasEffect(net.minecraft.world.effect.MobEffects.STRENGTH) || com.jaymospowers.power.web.KitchenCompat.brawn(player) > 0;
		return lifted ? FLIP_UP : 0.0;
	}

	private static void flip(ServerPlayer player, Flip flip) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		// (the client checked it was in the air as it turned; by now the server may already have it landed)
		if (last != null && now - last < COOLDOWN - COOLDOWN_SLACK || !(player.onGround() || canFlip(player))
			|| Armed.kind(player.getMainHandItem()) == null || !KingdomsCompat.knowsForms(player)) {
			return;
		}
		if (!Feathers.spend(player, FLIP_COST)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		BACKWARD.put(player.getUUID(), false);
		player.causeFoodExhaustion(EXHAUSTION);
		Vec3 dir = new Vec3(flip.x(), 0.0, flip.z());
		dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : dir.normalize();
		player.setAttached(ROLLING, new Rolling(now, (float)dir.x, (float)dir.z, true));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.5F, 1.1F);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, dir);
		}
	}

	/**
	 * The key held into a dash: it goes on into the long roll from now, the way the dash went (everyone sees the tumble,
	 * the body goes low). Held into a landing roll still under way: it goes long, and the low body lasts as long.
	 */
	private static void extend(ServerPlayer player) {
		Rolling rolling = player.getAttached(ROLLING);
		long now = player.level().getGameTime();
		if (rolling == null || rolling.flip() || rolling.extended()) {
			return;
		}
		if (rolling.dash()) {
			if (now - rolling.start() < DASH_TICKS) {
				player.setAttached(ROLLING, new Rolling(now, rolling.x(), rolling.z(), false, true, false, true));
			}
			return;
		}
		if (now - rolling.start() < LONG_ROLL_TICKS) {
			player.setAttached(ROLLING, new Rolling(rolling.start(), rolling.x(), rolling.z(), false, true, false, false));
		}
	}

	/**
	 * Combo Clash's dash held into our long roll ({@link ClashRoll}): a dodge like our own (its cost, its evasion window,
	 * its cooldown), long from its first tick and drawn coming out of a dash's stance, so everyone sees the tumble and
	 * the body goes low.
	 */
	private static void clashRoll(ServerPlayer player, ClashRoll roll) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (!player.onGround() || player.isInWater() || !(Ledge.canHang(player) && !Ledge.onLedge(player) && Breaks.legsUsable(player))
			|| Crawl.crawling(player)) {
			return;
		}
		Vec3 dir = new Vec3(roll.x(), 0.0, roll.z());
		dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : dir.normalize();
		if (!Feathers.canSpend(player, COST) || !dodgeBy(player, dir)) {
			return;
		}
		// (its dash motion eases out under the roll coming on, rather than both setting the body)
		com.jaymospowers.compat.ComboClashCompat.endDash(player);
		Feathers.spend(player, COST);
		BACKWARD.put(player.getUUID(), dir.dot(Vec3.directionFromRotation(0.0F, player.getYRot())) < BACKWARD_COS);
		player.setAttached(ROLLING, new Rolling(now, (float)dir.x, (float)dir.z, false, true, false, true));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	private static void start(ServerPlayer player, Start start) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		// the client checked the ground as it hopped; by now the server may already have it in the air
		if (last != null && now - last < COOLDOWN - COOLDOWN_SLACK || !(Ledge.canHang(player) && !Ledge.onLedge(player) && Breaks.legsUsable(player))
			|| Crawl.crawling(player)) {
			// (never from prone: no dash while lying down)
			return;
		}
		if (!Feathers.spend(player, COST)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		player.causeFoodExhaustion(EXHAUSTION);
		Vec3 dir = new Vec3(start.x(), 0.0, start.z());
		dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()).reverse() : dir.normalize();
		BACKWARD.put(player.getUUID(), dir.dot(Vec3.directionFromRotation(0.0F, player.getYRot())) < BACKWARD_COS);
		player.setAttached(ROLLING, new Rolling(now, (float)dir.x, (float)dir.z, false, false, start.dash(), false));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.7F, 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.6F, 0.8F);
		level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.1, player.getZ(), 4, 0.25, 0.02, 0.25, 0.02);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, dir);
		}
	}

	/**
	 * A move that is a dodge by another body (Acrobatics' standing backflip): off cooldown, it starts the dodge's evasion
	 * window and cooldown and tells the listeners, as {@link #start} does, but leaves the roll's pose and costs to the caller.
	 * False (and nothing done) while a dodge is cooling down.
	 */
	public static boolean dodgeBy(ServerPlayer player, Vec3 direction) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < COOLDOWN - COOLDOWN_SLACK) {
			return false;
		}
		LAST.put(player.getUUID(), now);
		player.causeFoodExhaustion(EXHAUSTION);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, direction);
		}
		return true;
	}

	/**
	 * A move chained onto a backward dash (the backflip: Jump pressed this soon after it): no later than {@code window}
	 * ticks (plus the clocks' slack) after a dash that went backward, it opens the evasion window and the cooldown afresh
	 * from now and tells the listeners, as {@link #dodgeBy} does, though the dash is still cooling down. False (and nothing
	 * done) otherwise.
	 */
	public static boolean chainOnBackDash(ServerPlayer player, Vec3 direction, int window) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (com.jaymospowers.compat.ComboClashCompat.backDashed(player, window + COOLDOWN_SLACK)) {
			// Combo Clash's dash, the one Alt throws in its combat mode: that dash ends here
			com.jaymospowers.compat.ComboClashCompat.endDash(player);
			LAST.put(player.getUUID(), now);
			BACKWARD.put(player.getUUID(), true);
			player.causeFoodExhaustion(EXHAUSTION);
			for (Listener listener : LISTENERS) {
				listener.dodged(player, direction);
			}
			return true;
		}
		Rolling rolling = player.getAttached(ROLLING);
		if (last == null || now - last > window + COOLDOWN_SLACK || !Boolean.TRUE.equals(BACKWARD.get(player.getUUID()))
			|| rolling == null || !rolling.dash()) {
			return false;
		}
		LAST.put(player.getUUID(), now);
		// (the dash is over: the backflip draws now)
		player.removeAttached(ROLLING);
		for (Listener listener : LISTENERS) {
			listener.dodged(player, direction);
		}
		return true;
	}

	/** Whether {@code player} is in a dodge's first ticks. */
	public static boolean evading(ServerPlayer player) {
		Long last = LAST.get(player.getUUID());
		return last != null && player.level().getGameTime() - last <= EVADE_TICKS;
	}

	/** A melee blow from something living, or a projectile, landing in the evasion window misses. */
	private static boolean evades(ServerPlayer player, DamageSource source) {
		if (!evading(player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		if (!(source.getDirectEntity() instanceof Projectile) && !(source.getDirectEntity() instanceof LivingEntity)) {
			return false;
		}
		boolean backward = Boolean.TRUE.equals(BACKWARD.get(player.getUUID()));
		if (backward && !ArmourEase.light(player)) {
			// a backward slip needs light feet: any plate and the blow lands
			return false;
		}
		ServerLevel level = player.level();
		if (backward && source.is(DamageTypes.ARROW) && source.getDirectEntity() instanceof AbstractArrow arrow && ready(player) && ArmourEase.fullSet(player, LightArmour.MAILED, ArmourKind.MAIL)) {
			arrow.setDeltaMovement(arrow.getDeltaMovement().scale(-KNOCK_SPEED));
			KNOCK_READY.put(player.getUUID(), level.getGameTime() + rest(player));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F, 1.6F);
		return true;
	}

	private static boolean ready(ServerPlayer player) {
		Long at = KNOCK_READY.get(player.getUUID());
		return at == null || player.level().getGameTime() >= at;
	}

	/** Ticks a mailed backstep's knock-aside rests: {@link #KNOCK_REST}, less {@link #KNOCK_PROTECTION} per Projectile Protection level on the four worn pieces, at least {@link #KNOCK_REST_MIN}. */
	private static int rest(ServerPlayer player) {
		int levels = 0;
		var enchantments = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.PROJECTILE_PROTECTION);
		if (enchantments.isPresent()) {
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				levels += player.getItemBySlot(slot).getEnchantments().getLevel(enchantments.get());
			}
		}
		return Math.max(KNOCK_REST_MIN, KNOCK_REST - KNOCK_PROTECTION * levels);
	}
}
