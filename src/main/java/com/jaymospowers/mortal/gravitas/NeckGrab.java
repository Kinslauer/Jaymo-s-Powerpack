package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.brawl.SoftBreak;
import com.jaymospowers.core.brawl.Spectacle;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.fight.FightMode;
import com.jaymospowers.fight.GrabPick;
import com.jaymospowers.fight.Seize;
import com.jaymospowers.fight.VioletBlow;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.gravity.GravityWeight;
import com.jaymospowers.power.zfighter.ZFighterSenses;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Solmeri's one-handed grab by the neck (Andy's picks, 2026-12-26): Grab and Carry's key on somebody they are fighting takes them
 * by the throat and holds them out at arm's length, feet off the ground. Carrying in both arms stays for friends and the downed
 * ({@link #foe} says which it is). While they hang there:
 * <ul>
 * <li><b>attack</b> punches them with the other hand;</li>
 * <li><b>the key again</b> throws them where you look, through walls as any throw of yours;</li>
 * <li><b>flying low</b> with them drags them along the ground;</li>
 * <li><b>diving</b> with them puts them underneath, and landing drives them in.</li>
 * </ul>
 * It doesn't last: a player tears loose after {@link #HOLDS_PLAYER} ticks, sooner by hitting back hard ({@link #BREAKS}) with help from a
 * friend, anyone else after {@link #HOLDS}. As practised as Grab and Carry.
 */
public final class NeckGrab {
	/** Who hangs from this one's hand (entity id), for everyone: clients keep the body in the hand by it. */
	public static final AttachmentType<Integer> HELD = AttachmentRegistry.create(JaymosPowers.id("gravitas_neck"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** The longest it lasts (ticks): anyone, and a player; a blow this hard on the one holding ends it. */
	static final int HOLDS = 200, HOLDS_PLAYER = 80;
	static final float BREAKS = 6.0F;
	/** Fully practised the hold lasts this much longer. */
	static final float PRACTISED = 1.5F;
	/** The tallest and widest it can take: a throat and a hand's reach round it. */
	static final double TALL = 3.2, LOW = 0.9, BROAD = 1.6;
	/** A punch: its harm (times {@link GravitasActs#BASE}) and the ticks to it and between two. */
	static final float PUNCH = 0.6F;
	static final int PUNCH_LANDS = 4, PUNCH_EVERY = 11;
	/** The drag: harm each time and how often (ticks), how low and fast it needs. */
	static final float DRAG = 0.18F;
	static final int DRAG_EVERY = 5;
	static final double DRAG_LOW = 2.2, DRAG_FAST = 0.28;
	/** The dive: how fast down makes one, and driving them in: least and most harm, by the speed. */
	static final double DIVE = 0.45, DIVE_FULL = 1.3;
	static final float DRIVE = 1.4F, DRIVE_FULL = 3.2F;
	/** The throw at full strength (blocks a tick), and its harm. */
	static final double THROW = 2.3;
	static final float THROWN = 0.8F;

	private static final class Hold {
		final LivingEntity body;
		final long since;
		long punched = Long.MIN_VALUE / 2;
		boolean lands;
		Vec3 last;
		/** How the holder moves (blocks a tick), read off where they are: a player's motion lives on their own client. */
		Vec3 moving = Vec3.ZERO;
		double fastest;

		Hold(LivingEntity body, long since, Vec3 at) {
			this.body = body;
			this.since = since;
			this.last = at;
		}
	}

	private static final Map<ServerPlayer, Hold> HOLDS_NOW = new IdentityHashMap<>();
	/** When each one's follow-through after a throw is over (game time). */
	private static final Map<ServerPlayer, Long> AFTER = new IdentityHashMap<>();

	private NeckGrab() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			drop(handler.player);
			AFTER.remove(handler.player);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HOLDS_NOW.clear();
			AFTER.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && !HOLDS_NOW.isEmpty() && !blocked && taken >= BREAKS && HOLDS_NOW.containsKey(player)) {
				drop(player);
			}
		});
	}

	static boolean holding(LivingEntity user) {
		return user instanceof ServerPlayer player && !HOLDS_NOW.isEmpty() && HOLDS_NOW.containsKey(player);
	}

	/**
	 * Whether {@code target} is one to take by the neck rather than up in the arms: somebody {@code player} is fighting (hostile by
	 * nature, after them, hurt by them or hurting them lately, or another player with combat mode on as well), awake, on their feet and
	 * with a neck in reach.
	 */
	static boolean foe(ServerPlayer player, LivingEntity target) {
		if (Downed.isDowned(target) || Carry.limp(target) || Tripped.tripped(target) || target.isSleeping() || target.isAlliedTo(player)
			|| target instanceof OwnableEntity pet && pet.getOwner() == player) {
			return false;
		}
		if (target.getBbHeight() > TALL || target.getBbHeight() < LOW || target.getBbWidth() > BROAD || !(target instanceof Player) && BodyPlan.of(target) != BodyPlan.HUMANOID) {
			return false;
		}
		// (Andy, 2026-12-30) only somebody truly in a fight with them: combat mode by itself made every villager a foe, so F + left
		// click (combat mode only) could never take anyone up in the arms
		return target instanceof Enemy || target instanceof Mob mob && mob.getTarget() == player || player.getLastHurtByMob() == target
			|| player.getLastHurtMob() == target && player.tickCount - player.getLastHurtMobTimestamp() < FOUGHT
			|| target instanceof Player other && FightMode.on(player) && FightMode.on(other);
	}

	/** How long after {@code player} last struck somebody that one still counts as fought (ticks). */
	static final int FOUGHT = 200;

	/** {@code player} takes {@code target} by the throat; false if they can't. */
	static boolean take(ServerPlayer player, LivingEntity target) {
		if (!GravityWeight.liftable(target) || Carry.isCarried(target) || held(target) || Seize.held(target) || target.isPassenger() || target.isVehicle()) {
			return false;
		}
		HOLDS_NOW.put(player, new Hold(target, player.level().getGameTime(), player.position()));
		player.setAttached(HELD, target.getId());
		Hands.set(player, Hands.NECK);
		Hands.set(target, Hands.CHOKED);
		sound(player, target.position(), SoundEvents.PLAYER_ATTACK_STRONG, 1.0F, 0.5F);
		sound(player, target.position(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.6F);
		return true;
	}

	/** Whether somebody has {@code target} by the neck. */
	public static boolean held(LivingEntity target) {
		for (Hold hold : HOLDS_NOW.values()) {
			if (hold.body == target) {
				return true;
			}
		}
		return false;
	}

	/** Attack pressed with somebody by the throat: the other hand. True if there was somebody. */
	static boolean punch(ServerPlayer player) {
		Hold hold = HOLDS_NOW.get(player);
		if (hold == null) {
			return false;
		}
		long now = player.level().getGameTime();
		if (now - hold.punched >= PUNCH_EVERY && !diving(hold)) {
			hold.punched = now;
			hold.lands = true;
			Hands.set(player, Hands.NECK_PUNCH);
		}
		return true;
	}

	/** The key again: thrown where {@code player} looks. */
	static boolean hurl(ServerPlayer player, float strength) {
		Hold hold = HOLDS_NOW.get(player);
		if (hold == null) {
			return false;
		}
		drop(player);
		Vec3 look = player.getLookAngle();
		double grown = GravitasActs.reach(strength);
		Hands.set(player, Hands.NECK_THROW);
		AFTER.put(player, player.level().getGameTime() + 9);
		if (player.level() instanceof ServerLevel level) {
			AirFx.ring(level, hold.body.getBoundingBox().getCenter(), look, 1.6F);
			Shakes.around(level, player.position(), 8.0, 0.35F);
		}
		sound(player, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.6F);
		ChargedPunch.send(player, hold.body, look.scale(THROW * grown).add(0.0, 0.2, 0.0), GravitasActs.BASE * THROWN * strength);
		GravitasActs.practised(player, GravitasMove.GRAB, true);
		return true;
	}

	/** Let go of, wherever they are. */
	static void drop(ServerPlayer player) {
		Hold hold = HOLDS_NOW.remove(player);
		if (hold != null) {
			player.removeAttached(HELD);
			Hands.clear(player);
			Hands.clear(hold.body);
			hold.body.resetFallDistance();
		}
	}

	// ---- every tick --------------------------------------------------------------------------------------------------

	private static void tick() {
		if (!AFTER.isEmpty()) {
			AFTER.entrySet().removeIf(after -> {
				if (after.getKey().level().getGameTime() < after.getValue() && !after.getKey().isRemoved()) {
					return false;
				}
				if (Hands.at(after.getKey(), Hands.NECK_THROW)) {
					Hands.clear(after.getKey());
				}
				return true;
			});
		}
		if (HOLDS_NOW.isEmpty()) {
			return;
		}
		for (Map.Entry<ServerPlayer, Hold> entry : new ArrayList<>(HOLDS_NOW.entrySet())) {
			if (!hold(entry.getKey(), entry.getValue())) {
				drop(entry.getKey());
			}
		}
	}

	private static boolean hold(ServerPlayer player, Hold hold) {
		LivingEntity body = hold.body;
		if (!(player.level() instanceof ServerLevel level) || player.isRemoved() || !player.isAlive() || player.isSpectator() || player.isPassenger() || Downed.isDowned(player)
			|| VioletBlow.reeling(player) || !GravitasKit.has(player) && GrabPick.of(player) != GrabPick.CARRY || SolmereArms.failing(player) || body.isRemoved() || !body.isAlive() || body.level() != level
			|| Downed.isDowned(body) || Carry.isCarried(body) || body.distanceToSqr(player) > 36.0) {
			return false;
		}
		long now = level.getGameTime();
		if (now - hold.since > (body instanceof Player ? HOLDS_PLAYER : HOLDS) * (GravitasKit.perfected(player, GravitasMove.GRAB) ? PRACTISED : 1.0F)) {
			// (they tear loose)
			sound(player, body.position(), SoundEvents.PLAYER_ATTACK_WEAK, 1.0F, 0.7F);
			return false;
		}
		Vec3 moved = player.position().subtract(hold.last);
		hold.last = player.position();
		hold.moving = moved.lengthSqr() > 25.0 ? Vec3.ZERO : hold.moving.lerp(moved, 0.6);
		float strength = GravitasKit.grabStrength(player);
		boolean diving = diving(hold) && !player.onGround();
		if (diving) {
			hold.fastest = Math.max(hold.fastest, -hold.moving.y);
		} else if (hold.fastest > 0.0 && (player.onGround() || !level.noCollision(body, body.getBoundingBox().move(0.0, -0.8, 0.0)))) {
			drive(level, player, hold, strength);
			return true;
		} else {
			hold.fastest = 0.0;
		}
		boolean low = !diving && GravitasActs.flying(player) && hold.moving.horizontalDistance() > DRAG_FAST
			&& !level.noCollision(player, player.getBoundingBox().move(0.0, -DRAG_LOW, 0.0));
		boolean punching = now - hold.punched < PUNCH_EVERY - 2;
		int doing = diving ? Hands.NECK_DIVE : low ? Hands.NECK_DRAG : punching ? Hands.NECK_PUNCH : Hands.NECK;
		if (!Hands.at(player, doing)) {
			Hands.set(player, doing);
		}
		carry(level, player, body, doing);
		if (hold.lands && now - hold.punched >= PUNCH_LANDS) {
			hold.lands = false;
			land(level, player, body, strength);
		}
		if (low && now % DRAG_EVERY == 0) {
			drag(level, player, body, strength);
		}
		return true;
	}

	private static boolean diving(Hold hold) {
		return hold.moving.y < -DIVE;
	}

	/** Puts {@code body} in {@code player}'s hand: a mob at once; a player is drawn there, since their own client moves them. */
	private static void carry(ServerLevel level, ServerPlayer player, LivingEntity body, int doing) {
		Vec3 at = place(player, body, doing);
		if (body instanceof Player) {
			body.setDeltaMovement(at.subtract(body.position()).scale(0.6).add(player.getDeltaMovement().scale(0.4)));
			body.syncVelocity = true;
		} else {
			body.setPos(at.x, at.y, at.z);
			body.setDeltaMovement(Vec3.ZERO);
			float yaw = player.getYRot() + 180.0F;
			body.setYRot(yaw);
			body.setYHeadRot(yaw);
			body.yBodyRot = yaw;
		}
		body.needsSync = true;
		body.resetFallDistance();
		DarktideStatus.stun(body, 4);
		if (body instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		if (body.tickCount % 20 == 0) {
			sound(player, body.position(), SoundEvents.PLAYER_BREATH, 0.5F, 0.6F);
		}
	}

	/**
	 * Where {@code body}'s feet go so its throat is in {@code holder}'s hand, by what the hand is doing. Both sides ask it: the server to
	 * put it there, every client to keep it there between the server's words.
	 */
	public static Vec3 place(LivingEntity holder, Entity body, int doing) {
		Vec3 ahead = Vec3.directionFromRotation(0.0F, holder.getYRot()), right = new Vec3(-ahead.z, 0.0, ahead.x);
		double tall = holder.getBbHeight(), neck = body.getBbHeight() * 0.8, size = tall / 1.8;
		Vec3 at = switch (doing) {
			case Hands.NECK_DIVE -> ahead.scale(0.75 * size).add(0.0, tall * 0.25 - neck, 0.0);
			case Hands.NECK_DRAG -> ahead.scale(0.85 * size).add(0.0, tall * 0.3 - neck, 0.0);
			default -> ahead.scale(0.95 * size).add(0.0, Math.max(0.05, tall * 0.95 - neck), 0.0);
		};
		at = holder.position().add(at).add(right.scale(0.2 * size));
		// (never into the ground: dragged, they go along the top of it)
		AABB box = body.getDimensions(body.getPose()).makeBoundingBox(at).deflate(0.05);
		for (int i = 0; i < 12 && !holder.level().noBlockCollision(body, box); i++) {
			at = at.add(0.0, 0.2, 0.0);
			box = box.move(0.0, 0.2, 0.0);
		}
		return at;
	}

	private static void land(ServerLevel level, ServerPlayer player, LivingEntity body, float strength) {
		player.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		body.damageCooldownTime = 0;
		VioletBlow.strike(level, player, body, GravitasActs.BASE * PUNCH * strength, true);
		body.setDeltaMovement(Vec3.ZERO);
		Vec3 at = body.position().add(0.0, body.getBbHeight() * 0.75, 0.0);
		AirFx.ring(level, at, player.getLookAngle(), 0.9F);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.25);
		sound(player, at, SoundEvents.PLAYER_ATTACK_STRONG, 1.0F, 0.75F);
		Shakes.around(level, at, 6.0, 0.25F);
		GravitasActs.practised(player, GravitasMove.GRAB, true);
	}

	/** Along the ground, which breaks up under them. */
	private static void drag(ServerLevel level, ServerPlayer player, LivingEntity body, float strength) {
		body.damageCooldownTime = 0;
		VioletBlow.strike(level, player, body, GravitasActs.BASE * DRAG * strength, true);
		body.setDeltaMovement(Vec3.ZERO);
		SoftBreak.plow(level, body.getBoundingBox().inflate(0.1, 0.0, 0.1).move(0.0, -0.3, 0.0), player);
		BlockState ground = Spectacle.ground(level, body.position());
		if (ground != null) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), true, false, body.getX(), body.getY() + 0.2, body.getZ(), 16, 0.35, 0.15, 0.35, 0.2);
			Spectacle.cracks(level, body.position(), ground, 0.25F);
			sound(player, body.position(), ground.getSoundType().getBreakSound(), 1.0F, 0.6F);
		}
		Shakes.around(level, body.position(), 8.0, 0.2F);
	}

	/** Down with them underneath: driven in, harder the faster it was. */
	private static void drive(ServerLevel level, ServerPlayer player, Hold hold, float strength) {
		LivingEntity body = hold.body;
		float fast = (float)Math.min(1.0, (hold.fastest - DIVE) / (DIVE_FULL - DIVE));
		drop(player);
		boolean blood = HeavyBlood.is(player);
		if (blood) {
			player.resetFallDistance();
		}
		body.damageCooldownTime = 0;
		VioletBlow.strike(level, player, body, GravitasActs.BASE * (DRIVE + (DRIVE_FULL - DRIVE) * fast) * strength, true);
		Vec3 at = body.position();
		if (blood) {
			GravitasActs.breakBox(level, player, body.getBoundingBox().inflate(0.6 + fast, 0.0, 0.6 + fast).move(0.0, -1.0, 0.0), strength);
		}
		Spectacle.impact(level, at, 0.5F + 0.5F * fast);
		AirFx.shockwave(level, at, 3.0F + 3.0F * fast);
		if (fast > 0.6F) {
			ZFighterSenses.impactFrame(level, at);
		}
		ChargedPunch.send(player, body, new Vec3(0.0, 0.55, 0.0).add(GravitasActs.forward(player).scale(0.3)), 0.0F);
		Tripped.knockDown(body, 40);
		GravitasActs.practised(player, GravitasMove.GRAB, true);
	}

	private static void sound(ServerPlayer player, Vec3 at, SoundEvent sound, float volume, float pitch) {
		player.level().playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	/** Who hangs from {@code holder}'s hand, as either side knows it, or null. */
	public static @Nullable Entity body(LivingEntity holder) {
		Integer id = holder.getAttached(HELD);
		return id == null ? null : holder.level().getEntity(id);
	}
}
