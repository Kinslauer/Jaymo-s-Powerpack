package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.world.hunters.HunterAdrenaline;
import com.jaymoskingdoms.world.hunters.HunterLink;
import com.jaymoskingdoms.fight.tactics.NpcDodge;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Rangers;
import com.jaymoskingdoms.forms.FormBlows.Met;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * The Hunter's cuts (RPG classes, patch 1, row W3; the ideas after the Witcher add-on, nothing of it copied): three
 * Ranger skills on the Spell Engine skill bar, the way the weapon forms are ({@link FormSkills}: spell
 * {@code jaymoskingdoms:hunt_<cut>}), each a perk on the Hunter's tree, and only with a sword in hand
 * ({@link Forms.Family#BLADE}). The battle trance ({@link HunterAdrenaline#TRANCE}) sits on the bar beside them.
 * <ul>
 * <li><b>Lunge</b> ({@link #LUNGE}): {@link #LUNGE_CUTS} short cuts, {@link #LUNGE_EVERY} ticks apart, each carrying the
 * Hunter a little forward ({@link #LUNGE_PUSH}) into whatever is in front.</li>
 * <li><b>Overhead</b> ({@link #OVERHEAD}): the first press raises the blade and charges it (the Hunter slowed) under a
 * yellow tell: Jaymo's Powers' gold star and ping ({@code AttackTells.yellow}), the cue of a blow coming to a player in
 * front, and a dodger ({@link NpcDodge}) that sees it may roll. The second press, or a full {@link #CHARGE_MOST}, brings it
 * down on the foe ahead: harm and reach grow with the charge, a raised guard or shield is knocked aside and stays down
 * ({@link FormBlows#guardDown}), and only a parry or a dodge beats it (the yellow tier). One that falls by itself at full charge starts no wait on the bar, so
 * the next waits {@link #SELF_WAIT} here instead.</li>
 * <li><b>Spin</b> ({@link #SPIN}): a full turn that hits everything round the Hunter and throws it back a little.</li>
 * </ul>
 * A cut can't be made too hungry ({@link #MIN_FOOD}), downed or held. It gives no cooldown when it can't go, so the bar's
 * wait starts only when it does.
 */
public final class HunterCuts {
	public static final String LUNGE = "hunter_lunge", OVERHEAD = "hunter_overhead", SPIN = "hunter_spin";
	/** The bar's spells, in bar order: the tree perk behind each, and its spell name ({@code hunt_<name>}). */
	public static final List<String> PERKS = List.of(LUNGE, OVERHEAD, SPIN, HunterAdrenaline.TRANCE);
	public static final List<String> NAMES = List.of("lunge", "overhead", "spin", "trance");
	/** A cut won't go below this much food (creative aside). */
	static final int MIN_FOOD = 4;
	/** The food exhaustion a cut costs (four is a point of hunger). */
	static final float WIND = 1.0F;
	/** Lunge: the cuts, the ticks between them, their reach (blocks) and cone (cosine), what each deals (times your attack), the push forward. */
	static final int LUNGE_CUTS = 3, LUNGE_EVERY = 4;
	static final double LUNGE_REACH = 2.8, LUNGE_FACING = 0.5, LUNGE_PUSH = 0.45;
	static final float LUNGE_DAMAGE = 0.6F;
	/** Overhead: the longest charge (ticks), and the least before a press brings it down. */
	static final int CHARGE_MOST = 40, CHARGE_LEAST = 6;
	/** Overhead: what it deals (times your attack) and its reach (blocks), barely charged and fully charged; the cone (cosine). */
	static final float OVERHEAD_LEAST = 1.0F, OVERHEAD_MOST = 2.6F;
	static final double REACH_LEAST = 2.6, REACH_MOST = 4.0, OVERHEAD_FACING = 0.6;
	/** Overhead: how long a knocked-aside guard stays down (ticks), and the slowness while charging. */
	static final int GUARD_DOWN = 40, CHARGE_SLOW = 2;
	/**
	 * Overhead: an overhead that came down by itself at full charge started no wait on the bar (only a press does), so a new
	 * charge waits this long (ticks: the bar's eight seconds) after it.
	 */
	static final int SELF_WAIT = 160;
	/** Spin: how far round it reaches (blocks), what it deals (times your attack), the throw back. */
	static final double SPIN_REACH = 3.0, SPIN_SHOVE = 0.4;
	static final float SPIN_DAMAGE = 0.9F;
	/** The cuts' trail colour: steel-pale. */
	static final int COLOUR = 0xDDE6EE;

	/** A lunge under way: the cuts left, when the next falls. */
	private static final class Lunge {
		int left = LUNGE_CUTS;
		long next;
	}

	private static final Map<UUID, Lunge> LUNGES = new HashMap<>();
	/** An overhead being charged: from when (game time). */
	private static final Map<UUID, Long> CHARGING = new HashMap<>();
	/** Until when a new overhead waits, after one that fell by itself (game time). */
	private static final Map<UUID, Long> RESTING = new HashMap<>();

	private HunterCuts() {
	}

	/** From {@code HunterWays.register}. */
	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HunterCuts::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LUNGES.remove(handler.player.getUUID());
			CHARGING.remove(handler.player.getUUID());
			RESTING.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LUNGES.clear();
			CHARGING.clear();
			RESTING.clear();
		});
	}

	/** The Hunter's bar spells {@code player} has now (spell names): the learned ones, with a sword in hand. */
	public static List<String> bar(Player player) {
		List<String> out = new ArrayList<>();
		if (!Rangers.hunter(player) || !Forms.Family.BLADE.holds(player.getMainHandItem())) {
			return out;
		}
		for (int i = 0; i < PERKS.size(); i++) {
			if (player.isCreative() || ClassTrees.has(player, PERKS.get(i)) > 0) {
				out.add(NAMES.get(i));
			}
		}
		return out;
	}

	/** The bar's spell {@code name} was cast: true when it went (the bar's wait starts). */
	public static boolean cast(ServerPlayer player, String name) {
		int i = NAMES.indexOf(name);
		if (i < 0 || !(player.level() instanceof ServerLevel level) || !player.isAlive() || Downed.isDowned(player) || HeldFast.locked(player)
			|| !bar(player).contains(name)) {
			return false;
		}
		if (i == 3) {
			return HunterAdrenaline.trance(player, level);
		}
		if (i == 1 && CHARGING.containsKey(player.getUUID())) {
			// the second press brings the overhead down
			return release(level, player);
		}
		if (!player.isCreative() && player.getFoodData().getFoodLevel() < MIN_FOOD || LUNGES.containsKey(player.getUUID())) {
			return false;
		}
		Long rest = RESTING.get(player.getUUID());
		if (i == 1 && rest != null && rest > level.getGameTime()) {
			return false;
		}
		player.causeFoodExhaustion(WIND);
		return switch (i) {
			case 0 -> lunge(player, level);
			case 1 -> charge(player, level);
			default -> spin(player, level);
		};
	}

	// ---- the lunge ----

	private static boolean lunge(ServerPlayer player, ServerLevel level) {
		Lunge lunge = new Lunge();
		lunge.next = level.getGameTime();
		LUNGES.put(player.getUUID(), lunge);
		cut(level, player, lunge);
		return true;
	}

	/** One of the lunge's cuts: a step forward, and whatever is in front cut. */
	private static void cut(ServerLevel level, ServerPlayer player, Lunge lunge) {
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		look = look.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : look.normalize();
		if (player.onGround()) {
			player.setDeltaMovement(player.getDeltaMovement().add(look.scale(LUNGE_PUSH)));
			player.needsSync = true;
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 eye = player.getEyePosition();
		Vec3 side = new Vec3(-look.z, 0.0, look.x).scale(lunge.left % 2 == 0 ? 0.8 : -0.8);
		Trails.blade(level, eye.add(look.scale(1.2)).add(side).add(0.0, 0.3, 0.0), eye.add(look.scale(1.8)).subtract(side).add(0.0, -0.4, 0.0));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.4F + 0.1F * lunge.left);
		for (LivingEntity foe : Forms.targets(level, player, player.getBoundingBox().inflate(LUNGE_REACH))) {
			Vec3 to = foe.getBoundingBox().getCenter().subtract(eye);
			double d = to.length();
			if (d > 1.0E-3 && d <= LUNGE_REACH + foe.getBbWidth() / 2.0 && to.scale(1.0 / d).dot(player.getLookAngle()) > LUNGE_FACING) {
				CombatArts.strike(level, player, foe, Forms.damage(player, LUNGE_DAMAGE, 1));
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, foe.getX(), foe.getY(0.5), foe.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
		lunge.left--;
		lunge.next = level.getGameTime() + LUNGE_EVERY;
	}

	// ---- the overhead ----

	private static boolean charge(ServerPlayer player, ServerLevel level) {
		long now = level.getGameTime();
		CHARGING.put(player.getUUID(), now);
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CHARGE_MOST + 5, CHARGE_SLOW, false, false, false));
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, 0.6, 0.0);
		if (!HunterLink.yellowTell(level, at, CHARGE_MOST)) {
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.05);
		}
		// whoever is in front sees it coming: a player is cued, a dodger may roll
		Vec3 look = player.getLookAngle();
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(REACH_MOST + 1.0), e -> e != player && e.isAlive())) {
			Vec3 to = other.getBoundingBox().getCenter().subtract(player.getEyePosition());
			double d = to.length();
			if (d > 1.0E-3 && d <= REACH_MOST + 1.0 && to.scale(1.0 / d).dot(look) > OVERHEAD_FACING) {
				if (other instanceof Player) {
					PowersCompat.tellIncoming(player, other, CHARGE_MOST, false);
				} else if (other instanceof Mob) {
					NpcDodge.incoming(other, player, CHARGE_MOST);
				}
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.6F, 0.7F);
		// (no wait on the bar yet: the second press, or the full charge, brings it down)
		return false;
	}

	/** The overhead comes down: the harm and reach by how long it was charged. */
	private static boolean release(ServerLevel level, ServerPlayer player) {
		Long from = CHARGING.remove(player.getUUID());
		if (from == null) {
			return false;
		}
		MobEffectInstance slow = player.getEffect(MobEffects.SLOWNESS);
		if (slow != null && slow.getAmplifier() == CHARGE_SLOW && !slow.isVisible() && slow.getDuration() <= CHARGE_MOST + 5) {
			// (only the charge's own: a foe's slowness stays)
			player.removeEffect(MobEffects.SLOWNESS);
		}
		float charge = Math.clamp((level.getGameTime() - from - CHARGE_LEAST) / (float) (CHARGE_MOST - CHARGE_LEAST), 0.0F, 1.0F);
		double reach = REACH_LEAST + (REACH_MOST - REACH_LEAST) * charge;
		float multiple = OVERHEAD_LEAST + (OVERHEAD_MOST - OVERHEAD_LEAST) * charge;
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		Trails.blade(level, eye.add(0.0, 1.0, 0.0).add(look.scale(0.6)), eye.add(look.scale(reach)).add(0.0, -1.2, 0.0));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.8F);
		LivingEntity foe = FormBlows.ahead(level, player, reach, OVERHEAD_FACING);
		if (foe == null || foe instanceof Mob mob && NpcDodge.dodged(mob, player)) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 0.7F);
			return true;
		}
		// what it guards with is looked at before the blow: Powers knocks a raised guard aside as the yellow blow lands
		ItemStack guard = foe.isBlocking() ? foe.getItemBlockingWith() : null;
		Met met = FormBlows.strike(level, player, foe, Forms.damage(player, multiple, 1), true);
		if (met == Met.PARRIED) {
			return true;
		}
		if (guard != null && !guard.isEmpty() && foe.isAlive()) {
			FormBlows.guardDown(level, foe, guard, GUARD_DOWN);
			PowersCompat.guardMet(level, foe, guard, player, 12, 1.1F, 6);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 1.0F, 0.9F);
		}
		Fx.blast(level, foe.getEyePosition().add(0.0, -0.4, 0.0), 0.5F + 0.5F * charge, COLOUR);
		PowersCompat.shake(player, 0.3F + 0.4F * charge);
		return true;
	}

	// ---- the spin ----

	private static boolean spin(ServerPlayer player, ServerLevel level) {
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 centre = player.position().add(0.0, 1.0, 0.0);
		Vec3 before = null;
		for (int i = 0; i <= 16; i++) {
			double a = i / 16.0 * Math.PI * 2.0;
			Vec3 at = centre.add(Math.cos(a) * SPIN_REACH * 0.8, 0.0, Math.sin(a) * SPIN_REACH * 0.8);
			if (before != null) {
				Trails.blade(level, before, at);
			}
			before = at;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.9F);
		for (LivingEntity foe : Forms.targets(level, player, player.getBoundingBox().inflate(SPIN_REACH, 0.8, SPIN_REACH))) {
			Vec3 out = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (out.length() > SPIN_REACH + foe.getBbWidth() / 2.0) {
				continue;
			}
			CombatArts.strike(level, player, foe, Forms.damage(player, SPIN_DAMAGE, 1));
			if (foe.isAlive() && out.lengthSqr() > 1.0E-4) {
				Vec3 push = out.normalize().scale(SPIN_SHOVE);
				foe.push(push.x, 0.1, push.z);
				foe.needsSync = true;
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, foe.getX(), foe.getY(0.5), foe.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		}
		return true;
	}

	// ---- the tick ----

	private static void tick(MinecraftServer server) {
		if (!LUNGES.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Lunge>> it = LUNGES.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<UUID, Lunge> e = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				Lunge lunge = e.getValue();
				if (player == null || !player.isAlive() || lunge.left <= 0 || !Forms.Family.BLADE.holds(player.getMainHandItem())) {
					it.remove();
				} else if (player.level().getGameTime() >= lunge.next) {
					cut(player.level(), player, lunge);
				}
			}
		}
		if (!CHARGING.isEmpty()) {
			for (UUID id : List.copyOf(CHARGING.keySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null || !player.isAlive() || Downed.isDowned(player) || !Forms.Family.BLADE.holds(player.getMainHandItem())) {
					CHARGING.remove(id);
					continue;
				}
				ServerLevel level = player.level();
				long held = level.getGameTime() - CHARGING.get(id);
				if (held >= CHARGE_MOST) {
					release(level, player);
					RESTING.put(id, level.getGameTime() + SELF_WAIT);
				} else if (held % 5 == 0) {
					Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.5)).add(0.0, 0.7, 0.0);
					level.sendParticles(Fx.mote(COLOUR, 0.3F + 0.6F * held / CHARGE_MOST), at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.0);
				}
			}
		}
	}

	/** Whether {@code player} is charging an overhead now (server). */
	public static boolean charging(Player player) {
		return CHARGING.containsKey(player.getUUID());
	}
}
