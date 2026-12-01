package com.jaymospowers.power.web;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.PowerInput;
import com.jaymospowers.core.wounds.Disarms;
import com.jaymospowers.core.wounds.DroppedArms;
import com.jaymospowers.core.wounds.Treatment;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * V on organic web (Andy, 2026-12-01: "rework how V works without webshooters"; his picks from the pick list): with no
 * shooter web to fire and no suit ({@link WebPower#organicV}), V is the body's own web, laid out as the shooter V is.
 * <ul>
 * <li><b>Tap: Web Snatch.</b> A strand pulls the weapon (or shield, bow) out of the hand of whatever is under the
 * crosshair: into your empty main hand, else it flies to land at your feet. A player keeps hold more often
 * ({@link Disarms#PLAYER_SCALE}). Only a real held weapon ({@link DroppedArms#weapon}), never anything else they carry.</li>
 * <li><b>Hold, let go: Web Snare.</b> The charge spins a net between the palms; let go and it's thrown in a short cone
 * ({@link #SNARE_RANGE}): everything it catches gets a layer of web ({@link Webbed}), and fliers are dragged down. Past
 * {@link WebStrength#PIN_CHARGE} it pins them to the ground under them. It starts half spun straight out of a parry,
 * as the Web Shot does ({@code Tempo.specialCancel}).</li>
 * <li><b>Sneak + hold: Web Dressing.</b> Held {@link #DRESS_TICKS} on yourself or someone hurt or downed within
 * {@link #DRESS_REACH}: web packed into the worst cut stops its bleeding and heals it like a clean rag, and the worst
 * break gets a web splint ({@link Treatment#webDress}).</li>
 * <li><b>Weblines</b> are V's on organic web too (aimed at a block with nothing living near the crosshair): hold on one
 * block, let go on another; Sneak as you let go for a shock tripwire. B keeps only its moves on creatures.</li>
 * </ul>
 * The body spins all of it, so each costs some hunger (food exhaustion) and none works on an empty stomach. Snatch and
 * Snare share V's cooldown with the Web Shot; the Dressing has its own.
 */
public final class WebOrganic {
	/** Web Snatch: how far it reaches (blocks), and V's wait after one (ticks). */
	public static final double SNATCH_RANGE = 16.0;
	public static final int SNATCH_COOLDOWN = 40;
	/** Web Snare: how far the net flies (blocks), the cone's half-width as a cosine, and how many it can catch. */
	public static final double SNARE_RANGE = 8.0, SNARE_CONE = 0.8;
	public static final int SNARE_MAX = 6;
	/** How long a caught one is held in the web, and V's wait after, at no charge and at a full one (ticks). */
	public static final int SNARE_TICKS_MIN = 60, SNARE_TICKS_MAX = 120, SNARE_COOLDOWN_MIN = 40, SNARE_COOLDOWN_MAX = 120;
	/** How far below a snared flier the ground may be for the net to pin it there (blocks). */
	public static final double SNARE_GROUND = 8.0;
	/** Web Dressing: how long it's held (ticks), how far it reaches (blocks), and its own wait after (ticks). */
	public static final int DRESS_TICKS = 60, DRESS_COOLDOWN = 400;
	public static final double DRESS_REACH = 4.0;
	/** Food exhaustion each costs (4 is one hunger point): a snatch, a snare (plus more for its charge), a dressing. */
	public static final float SNATCH_HUNGER = 0.5F, SNARE_HUNGER = 1.0F, SNARE_HUNGER_CHARGED = 3.0F, DRESS_HUNGER = 4.0F;

	private static final int SNARE = 0, DRESS = 1;

	/** A V press being held: what it will be, when it went down, when its charge counts from, and whom a dressing is for. */
	private record Press(int kind, long down, long chargeFrom, int targetId) {
	}

	private static final Map<UUID, Press> PRESSES = new HashMap<>();
	/** When each player's next Web Dressing may start. */
	private static final Map<UUID, Long> DRESS_READY = new HashMap<>();

	private WebOrganic() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PRESSES.clear();
			DRESS_READY.clear();
		});
	}

	/** V down on organic web. */
	static void press(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		PRESSES.remove(player.getUUID());
		boolean moves = Mastery.isUnlocked(player, PowerKey.ABILITY_3);
		if (moves && player.isShiftKeyDown()) {
			startDressing(player, now);
			return;
		}
		Entity aimed = moves ? WebLead.aim(player, SNATCH_RANGE) : null;
		if (aimed == null && Mastery.unlocked(player) >= WebPower.WEBLINE_LEVEL && aimsAtBlock(player)) {
			WebPower.startWeblineOnV(player);
			return;
		}
		if (!moves) {
			return;
		}
		if (now < WebPower.cooldowns(player).shot() || hungry(player)) {
			WebPower.fwip(player);
			return;
		}
		// straight out of a parry the net starts half spun, as the Web Shot does
		long from = now - Math.round(WebPower.SHOT_CHARGE_TICKS * (1.0F - com.jaymospowers.combat.Tempo.specialCancel(player)));
		PRESSES.put(player.getUUID(), new Press(SNARE, now, from, -1));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), SoundSource.PLAYERS, 0.4F, 1.7F);
	}

	/**
	 * V up. Returns whether organic web had V (then the Web Shot isn't fired): a webline finished, a snatch or a snare
	 * thrown, a dressing let go of early, or nothing at all on organic web.
	 */
	static boolean release(ServerPlayer player) {
		if (WebPower.finishWeblineOnV(player)) {
			return true;
		}
		Press press = PRESSES.remove(player.getUUID());
		if (press == null) {
			return WebPower.organicV(player);
		}
		if (press.kind() == DRESS) {
			// let go before it was done: nothing packed
			return true;
		}
		long now = player.level().getGameTime();
		if (now - press.down() < WebPower.SHOT_TAP_TICKS) {
			snatch(player, now);
		} else {
			snare(player, now, Math.min(1.0F, (now - press.chargeFrom()) / (float)WebPower.SHOT_CHARGE_TICKS));
		}
		return true;
	}

	/** Whether V is aimed at a block a webline could start on (with nothing living near the crosshair: that's checked first). */
	private static boolean aimsAtBlock(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = WebAnchors.clip(player, eye, eye.add(player.getViewVector(1.0F).scale(WebBridges.REACH * WebSymbiote.reachScale(player))));
		return hit.getType() == HitResult.Type.BLOCK;
	}

	/** Too hungry to spin web (creative never is). */
	private static boolean hungry(Player player) {
		return !player.isCreative() && player.getFoodData().getFoodLevel() <= 0;
	}

	// ---- Web Snatch ---------------------------------------------------------------------------------------------------

	private static void snatch(ServerPlayer player, long now) {
		ServerLevel level = player.level();
		if (now < WebPower.cooldowns(player).shot() || hungry(player)) {
			WebPower.fwip(player);
			return;
		}
		Entity aimed = WebLead.aim(player, SNATCH_RANGE);
		InteractionHand hand = aimed instanceof LivingEntity living ? armedHand(living) : null;
		if (hand == null) {
			WebPower.fwip(player);
			return;
		}
		LivingEntity target = (LivingEntity)aimed;
		WebPower.shotCooldown(player, now + SNATCH_COOLDOWN);
		player.causeFoodExhaustion(SNATCH_HUNGER);
		com.jaymospowers.combat.HitStreak.kept(player);
		Vec3 grip = target.getEyePosition().add(0.0, -target.getBbHeight() * 0.3, 0.0);
		WebPower.showLine(player, new WebLine(WebLine.YANK, grip, target.getId()), 6);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.9F, 1.7F);
		if (target instanceof Player && level.getRandom().nextFloat() >= Disarms.PLAYER_SCALE) {
			// a player keeps hold of it: the strand tugs and slips off
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.8F, 1.4F);
			return;
		}
		ItemStack taken = target.getItemInHand(hand);
		target.setItemInHand(hand, ItemStack.EMPTY);
		if (player.getMainHandItem().isEmpty()) {
			// straight into your empty hand
			player.setItemInHand(InteractionHand.MAIN_HAND, taken);
		} else {
			// it flies back to land at your feet
			ItemEntity item = new ItemEntity(level, grip.x, grip.y, grip.z, taken);
			item.setPickUpDelay(10);
			level.addFreshEntity(item);
			WebPower.pullIn(item, player);
		}
		level.sendParticles(ParticleTypes.ITEM_COBWEB, grip.x, grip.y, grip.z, 8, 0.15, 0.15, 0.15, 0.02);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8F, 1.3F);
	}

	/** The hand {@code body} holds a weapon in (the main hand first), or null if neither. */
	private static @Nullable InteractionHand armedHand(LivingEntity body) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (DroppedArms.weapon(body.getItemInHand(hand))) {
				return hand;
			}
		}
		return null;
	}

	// ---- Web Snare ----------------------------------------------------------------------------------------------------

	private static void snare(ServerPlayer player, long now, float charge) {
		ServerLevel level = player.level();
		if (now < WebPower.cooldowns(player).shot() || hungry(player)) {
			WebPower.fwip(player);
			return;
		}
		WebPower.shotCooldown(player, now + Mth.lerpInt(charge, SNARE_COOLDOWN_MIN, SNARE_COOLDOWN_MAX));
		player.causeFoodExhaustion(SNARE_HUNGER + SNARE_HUNGER_CHARGED * charge);
		com.jaymospowers.combat.HitStreak.kept(player);
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		// the net opening as it goes
		for (int i = 0; i < 14; i++) {
			double along = 1.5 + level.getRandom().nextDouble() * (SNARE_RANGE - 1.5);
			double spread = along * 0.6;
			Vec3 p = eye.add(look.scale(along)).add((level.getRandom().nextDouble() - 0.5) * spread, (level.getRandom().nextDouble() - 0.5) * spread * 0.6,
				(level.getRandom().nextDouble() - 0.5) * spread);
			level.sendParticles(ParticleTypes.ITEM_COBWEB, p.x, p.y, p.z, 1, 0.1, 0.1, 0.1, 0.0);
		}
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.8F, 0.6F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1.0F, 1.1F);
		List<LivingEntity> caught = caught(player, eye, look);
		if (caught.isEmpty()) {
			return;
		}
		int ticks = Mth.lerpInt(charge, SNARE_TICKS_MIN, SNARE_TICKS_MAX);
		boolean pin = charge >= WebStrength.PIN_CHARGE;
		WebPower.showLine(player, new WebLine(WebLine.YANK, caught.get(0).getBoundingBox().getCenter(), caught.get(0).getId()), 5);
		for (LivingEntity target : caught) {
			WebTraps.ensnare(level, target, 0, ticks);
			if (pin) {
				Vec3 ground = ground(level, target);
				if (ground != null) {
					WebStrength.pinAt(level, target, ground, ticks, false);
				}
			} else if (!target.onGround()) {
				// a flier is dragged down out of the air
				Vec3 motion = target.getDeltaMovement();
				target.setDeltaMovement(motion.x * 0.3, Math.min(motion.y, -0.8), motion.z * 0.3);
				target.syncVelocity = true;
			}
		}
	}

	/** What the net catches: in front of {@code eye} within the cone, in sight, nearest first, at most {@link #SNARE_MAX}. */
	private static List<LivingEntity> caught(ServerPlayer player, Vec3 eye, Vec3 look) {
		AABB area = player.getBoundingBox().expandTowards(look.scale(SNARE_RANGE)).inflate(SNARE_RANGE * 0.6);
		List<LivingEntity> found = new ArrayList<>();
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, area, e -> nets(player, e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double distance = to.length();
			if (distance > SNARE_RANGE + e.getBbWidth() * 0.5 || distance > 1.0E-3 && to.dot(look) / distance < SNARE_CONE && distance > 1.5) {
				continue;
			}
			if (player.hasLineOfSight(e)) {
				found.add(e);
			}
		}
		found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		return found.size() > SNARE_MAX ? found.subList(0, SNARE_MAX) : found;
	}

	/** Whether the net takes {@code e}: whatever is a fight for you (as Web Blossom webs), and wild animals; never a pet or a villager you aren't fighting. */
	private static boolean nets(ServerPlayer player, LivingEntity e) {
		if (WebBlossom.fight(player, e)) {
			return true;
		}
		return e instanceof Animal && !(e instanceof TamableAnimal pet && pet.isTame()) && e.isAlive() && e != player.getVehicle();
	}

	/** The ground under {@code target} within {@link #SNARE_GROUND}, to pin it to: its own feet if it's standing. */
	private static @Nullable Vec3 ground(ServerLevel level, LivingEntity target) {
		if (target.onGround()) {
			return target.position();
		}
		Vec3 from = target.position();
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(0.0, -SNARE_GROUND, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, target));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
	}

	// ---- Web Dressing -------------------------------------------------------------------------------------------------

	private static void startDressing(ServerPlayer player, long now) {
		LivingEntity body = dressee(player);
		if (now < DRESS_READY.getOrDefault(player.getUUID(), 0L) || hungry(player) || body == null || !Treatment.webDressable(body)) {
			WebPower.fwip(player);
			return;
		}
		PRESSES.put(player.getUUID(), new Press(DRESS, now, now, body.getId()));
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.COBWEB_PLACE, SoundSource.PLAYERS, 0.6F, 1.5F);
	}

	/** Whom a dressing is for: someone living under the crosshair within reach, else yourself. */
	private static LivingEntity dressee(ServerPlayer player) {
		Entity aimed = WebPower.entityInSight(player, DRESS_REACH);
		return aimed instanceof LivingEntity living && living.isAlive() ? living : player;
	}

	/** Every tick, per web slinger: a dressing being held goes on, and is done after {@link #DRESS_TICKS}. */
	static void tick(ServerPlayer player) {
		Press press = PRESSES.get(player.getUUID());
		if (press == null || press.kind() != DRESS) {
			return;
		}
		ServerLevel level = player.level();
		Entity entity = level.getEntity(press.targetId());
		if (!player.isAlive() || !player.isShiftKeyDown() || !PowerInput.isDown(player, PowerKey.ABILITY_3)
			|| !(entity instanceof LivingEntity body) || !body.isAlive() || body.distanceTo(player) > DRESS_REACH + 1.0) {
			PRESSES.remove(player.getUUID());
			return;
		}
		long held = level.getGameTime() - press.down();
		if (held % 5 == 0) {
			level.sendParticles(ParticleTypes.ITEM_COBWEB, body.getX(), body.getY() + body.getBbHeight() * 0.5, body.getZ(), 3,
				body.getBbWidth() * 0.4, body.getBbHeight() * 0.3, body.getBbWidth() * 0.4, 0.01);
		}
		if (held % 15 == 0) {
			level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.5F, 1.4F);
		}
		if (held < DRESS_TICKS) {
			return;
		}
		PRESSES.remove(player.getUUID());
		if (Treatment.webDress(body) > 0) {
			player.causeFoodExhaustion(DRESS_HUNGER);
			DRESS_READY.put(player.getUUID(), level.getGameTime() + DRESS_COOLDOWN);
			level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
		}
	}

	static void forget(ServerPlayer player) {
		PRESSES.remove(player.getUUID());
		DRESS_READY.remove(player.getUUID());
	}
}
