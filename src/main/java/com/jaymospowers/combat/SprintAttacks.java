package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.BetterCombatWeapons;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.jaymospowers.stamina.Feathers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sprint attacks (Andy, 2026-12-17, his card pick "New sprint clips per weapon" and the sprint picks page). A click in
 * combat mode while sprinting on the ground opens the string with a running blow of its own: blow 1, the later clicks
 * going on by key or in order, the finisher still the fourth. Its motion is a clip for what's in hand
 * ({@code player_animations/sprint_<name>.json}, {@code tools/sprint_clips.py}), chosen as the launcher's is
 * ({@link Launchers}): a fighting style first (Boxing and bare fists by the guard line: high the superman punch, middle the
 * flying knee, low the shoulder charge; the katana forms; Sword Technique; the bayonet), then a power bare-handed (its
 * element bursts on the foe as the launcher's does), then the weapon's kind (a katana its running side cut, a ninjato two
 * quick slashes, one claw a one-handed rake). The Great Ape has none: his blows stay his own.
 * <ul>
 * <li>Its wind-up is the blow's usual one; it lands {@link #HARDER} as hard, staggers what it lands on, and costs
 * {@link #WIND} half-feathers of Wind.</li>
 * <li>The run carries you through it ({@link #CARRY_TICKS} ticks at your running speed, stopping short of the foe ahead),
 * then the sprint stops: start it again to run on (the client holds the sprint off till then, {@code FightingClient}).</li>
 * <li>The dash attack (a click just after a forward dash) stays as it was: a dash beats a sprint.</li>
 * <li>NPCs running at you throw their weapon's (Kingdoms' {@code MobCombat}, through {@link #npcClip} and
 * {@link #npcLanded}).</li>
 * </ul>
 */
public final class SprintAttacks {
	// ===== the knobs ================================================================================================
	/** How much harder a sprint attack lands than the blow it stands for (Andy's t5: "a quarter harder"). */
	public static final float HARDER = 1.25F;
	/** The Wind it costs (half-feathers; a plain blow costs none): "a little more Wind". */
	public static final float WIND = 2.0F;
	/** Where every sprint clip lands its blow: tick 8 of 20 ({@code tools/sprint_clips.py}). */
	public static final float PEAK = 0.4F;
	/** How long the run carries you through it (ticks): the client's sprint stops as it ends. */
	public static final int CARRY_TICKS = 6;
	/** The carry's speed (blocks a tick): your own running speed, kept within these. */
	static final double LEAST_SPEED = 0.25, MOST_SPEED = 0.45;
	/** How far short of the foe ahead the carry stops (blocks, past its half width), and the cone it's looked for in. */
	static final double STOP_SHORT = 1.1, CONE = 0.82, SEEK_PAST = 2.5;
	/** The ninjato's second slash: this many ticks after the first, for this share of it. */
	static final int SECOND_TICKS = 4;
	static final float SECOND_SHARE = 0.5F;
	/** How hard its stagger is (a flinch's strength; 1 a full one, {@link Stagger#stagger}). */
	static final float STAGGER = 1.0F;
	// ================================================================================================================

	/** Whether the blow being started now is a sprint attack ({@code StringEngine.start} sets it, {@code Fighting#ownSwing} asks). */
	private static boolean starting;

	private record Carry(Vec3 dir, double speed, int left) {
	}

	/** A ninjato's second slash, to come: on whom, by whom, when (game time) and how hard. */
	private record Slash(UUID by, LivingEntity target, long at, float damage) {
	}

	private static final Map<UUID, Carry> CARRIES = new HashMap<>();
	private static final List<Slash> SLASHES = new ArrayList<>();

	private SprintAttacks() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SprintAttacks::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CARRIES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CARRIES.clear();
			SLASHES.clear();
			starting = false;
		});
	}

	// ---- whether, and which ---------------------------------------------------------------------------------------------

	/**
	 * Whether a click of {@code player}'s now throws a sprint attack (Andy's t1: sprinting, on the ground, in combat mode,
	 * with any weapon or bare hands): not swimming or riding, not just out of a forward dash (that's the dash attack), and
	 * there's a clip for what's in hand and Better Combat to draw it.
	 */
	public static boolean may(ServerPlayer player) {
		return player.isSprinting() && player.onGround() && !player.isInWater() && !player.isPassenger() && !player.isSpectator()
			&& !player.isShiftKeyDown() && !Fighting.dashedForward(player) && BetterCombatWeapons.LOADED && clip(player) != null;
	}

	/** {@code StringEngine.start}: whether the blow it's starting is a sprint attack (true only for that blow). */
	public static void starting(boolean sprint) {
		starting = sprint;
	}

	/** Whether the blow being started now is a sprint attack. */
	public static boolean starting() {
		return starting;
	}

	/** {@code player}'s sprint clip just now (its name, no namespace), or null for none (the Great Ape, or no weapon kind). */
	public static @Nullable String clip(ServerPlayer player) {
		if (ZFighterLineage.ape(player)) {
			return null;
		}
		ItemStack held = player.getMainHandItem();
		if (com.jaymospowers.boxing.Boxing.boxing(player)) {
			return fist(GuardStances.stance(player));
		}
		if (KatanaForms.ready(player)) {
			return "sprint_katana";
		}
		if (com.jaymospowers.power.zfighter.ZFighterSwordTechnique.clashes(player)) {
			return "sprint_sword_technique";
		}
		if (com.jaymospowers.armory.TaczGuns.LOADED && com.jaymospowers.armory.BayonetClash.empty(held)
			&& com.jaymospowers.core.LockOn.target(player) != null) {
			return "sprint_bayonet";
		}
		if (BowSet.carries(player)) {
			// (Andy's bow picks s3) the bow's sliding shot, thrown by BowSet (no clip of this name)
			return "sprint_bow";
		}
		if (held.isEmpty()) {
			Power power = Launchers.power(player);
			return power != null ? "sprint_" + power.id().getPath() : fist(GuardStances.stance(player));
		}
		return clip(held, player.getOffhandItem());
	}

	/**
	 * The sprint clip for {@code held} (with {@code off} in the other hand), or null: a bare hand's superman punch, else the
	 * weapon's kind, a katana's and a ninjato's their own and one claw alone a one-handed rake (Andy's k2 and k4 notes).
	 */
	public static @Nullable String clip(ItemStack held, ItemStack off) {
		if (held.isEmpty()) {
			return fist(GuardStances.HIGH);
		}
		WeaponKind kind = WeaponKind.of(held);
		if (kind == null) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		if (path.contains("ninjato")) {
			return "sprint_ninjato";
		}
		if (path.contains("katana") || KatanaForms.isKatana(held)) {
			return "sprint_katana";
		}
		if (kind == WeaponKind.CLAW && WeaponKind.of(off) != WeaponKind.CLAW) {
			return "sprint_claw_one";
		}
		return "sprint_" + kind.name().toLowerCase(Locale.ROOT);
	}

	/** A bare fist's sprint clip by guard line (Andy's o2 note, "fists get one per stance"). */
	static String fist(int line) {
		return line == GuardStances.HIGH ? "sprint_fist" : line == GuardStances.LOW ? "sprint_fist_shoulder" : "sprint_fist_knee";
	}

	// ---- the blow -----------------------------------------------------------------------------------------------------

	/**
	 * Plays {@code player}'s sprint attack, its blow landing in {@code impact} ticks ({@code Fighting#ownSwing}, in place of
	 * the string's own motion). True if it was played.
	 */
	public static boolean play(ServerPlayer player, int impact) {
		String clip = clip(player);
		if (clip == null) {
			return false;
		}
		// (Andy's Spirit of Fight picks a6 and q4) a hammer or an axe swinging its set: their running blow (the hammer's
		// shoulder ram, the axe's round swing), unless A or D is held, which throws ours
		com.jaymospowers.combat.HammerSet.Swing theirs = com.jaymospowers.combat.HammerSet.sprint(player);
		if (theirs != null && !player.getLastClientInput().left() && !player.getLastClientInput().right()
			&& BetterCombatClash.setBlow(player, theirs, Math.max(1, impact))) {
			return true;
		}
		// (Andy's bow picks s3) a bow's sliding shot (a jab with no arrow to hand)
		com.jaymospowers.combat.HammerSet.Swing bow = BowSet.sprint(player);
		if (bow != null) {
			BowSet.throwSwing(player, bow, Math.max(1, impact), false);
			return true;
		}
		boolean bare = player.getMainHandItem().isEmpty();
		return BetterCombatClash.launcher(player, JaymosPowers.MOD_ID + ":" + clip, Math.max(1, impact), PEAK, bare ? Launchers.BARE_REACH : -1.0);
	}

	/** {@code player}'s sprint attack has started ({@code Fighting#ownSwing}): its Wind, and the run carrying them through. */
	public static void started(ServerPlayer player) {
		Feathers.drain(player, WIND);
		Vec3 motion = player.getDeltaMovement();
		Vec3 flat = new Vec3(motion.x, 0.0, motion.z);
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot()).normalize();
		Vec3 dir = flat.lengthSqr() > 1.0E-4 && flat.normalize().dot(facing) > 0.0 ? flat.normalize() : facing;
		double speed = Math.clamp(flat.length(), LEAST_SPEED, MOST_SPEED);
		double go = speed * CARRY_TICKS;
		LivingEntity foe = foe(player, dir, go + SEEK_PAST);
		if (foe != null) {
			double to = Math.hypot(foe.getX() - player.getX(), foe.getZ() - player.getZ());
			go = Math.max(0.0, Math.min(go, to - STOP_SHORT - foe.getBbWidth() * 0.5));
		}
		CARRIES.put(player.getUUID(), new Carry(dir, go / CARRY_TICKS, CARRY_TICKS));
		push(player, dir.scale(go / CARRY_TICKS));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS,
			0.5F, 0.8F + player.getRandom().nextFloat() * 0.2F);
	}

	/**
	 * {@code player}'s sprint attack landed on {@code target} for {@code damage} ({@code Fighting#landed}): it staggers, a
	 * power's element bursts on it, and a ninjato's second slash follows.
	 */
	public static void landed(ServerPlayer player, LivingEntity target, float damage) {
		ServerLevel level = player.level();
		Stagger.stagger(level, target, player, player.position(), STAGGER, 0);
		Launchers.landed(player, target);
		if ("sprint_ninjato".equals(clip(player))) {
			SLASHES.add(new Slash(player.getUUID(), target, level.getGameTime() + SECOND_TICKS, damage * SECOND_SHARE));
		}
	}

	// ---- NPCs (Kingdoms' MobCombat) -----------------------------------------------------------------------------------

	/**
	 * The sprint clip {@code mob} throws running in at its foe (Andy's o3), with its namespace, or null for none. Bare-handed,
	 * a person throws the fist one of its guard line ({@link GuardStances#NPC_LINE}), or one of the three if it holds none.
	 */
	public static @Nullable String npcClip(LivingEntity mob) {
		ItemStack held = mob.getMainHandItem();
		int line = GuardStances.holdsLine(mob) ? GuardStances.stance(mob) : switch (mob.getRandom().nextInt(3)) {
			case 0 -> GuardStances.HIGH;
			case 1 -> GuardStances.LOW;
			default -> GuardStances.MID;
		};
		// (Andy's a6) a hammer or axe fighter runs in with that set's running blow
		com.jaymospowers.combat.HammerSet.Swing theirs = com.jaymospowers.combat.HammerSet.sprint(mob);
		if (theirs != null) {
			return theirs.clip();
		}
		String clip = held.isEmpty() ? fist(line) : clip(held, mob.getOffhandItem());
		return clip == null ? null : JaymosPowers.MOD_ID + ":" + clip;
	}

	/** {@code mob}'s sprint attack landed on {@code victim}: it staggers, as a player's does. */
	public static void npcLanded(LivingEntity mob, LivingEntity victim) {
		if (mob.level() instanceof ServerLevel level) {
			Stagger.stagger(level, victim, mob, mob.position(), STAGGER, 0);
		}
	}

	/** Whether {@code mob} is running just now (as its run is drawn, {@code ArmedPose}): its sprint attack is thrown then. */
	public static boolean npcRunning(Mob mob) {
		return mob.onGround() && !mob.isInWater() && (mob.isSprinting() || mob.walkAnimation.speed() >= 0.95F);
	}

	// ---- carrying ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!CARRIES.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Carry>> it = CARRIES.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Carry> entry = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				Carry carry = entry.getValue();
				if (player == null || !player.isAlive()) {
					it.remove();
					continue;
				}
				if (carry.left() > 1) {
					entry.setValue(new Carry(carry.dir(), carry.speed(), carry.left() - 1));
					push(player, carry.dir().scale(carry.speed()));
					continue;
				}
				it.remove();
				// (Andy's t4: the run carries through, then the sprint stops; a little of it is kept, as a dash's is)
				push(player, carry.dir().scale(carry.speed() * 0.25));
				player.setSprinting(false);
			}
		}
		if (!SLASHES.isEmpty()) {
			long now = server.overworld().getGameTime();
			for (Iterator<Slash> it = SLASHES.iterator(); it.hasNext();) {
				Slash slash = it.next();
				if (now < slash.at()) {
					continue;
				}
				it.remove();
				ServerPlayer player = server.getPlayerList().getPlayer(slash.by());
				LivingEntity target = slash.target();
				if (player == null || !player.isAlive() || !target.isAlive() || target.level() != player.level()
					|| player.distanceToSqr(target) > 16.0) {
					continue;
				}
				ServerLevel level = player.level();
				// (its own cut: the first one's few ticks of grace don't swallow it)
				target.setInvulnerableTime(0);
				target.hurtServer(level, player.damageSources().playerAttack(player), slash.damage());
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.5F);
			}
		}
	}

	private static void push(ServerPlayer player, Vec3 along) {
		Vec3 motion = new Vec3(along.x, Math.min(0.0, player.getDeltaMovement().y), along.z);
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	/** The nearest foe ahead of {@code player} along {@code dir}, within {@code reach}, or null. */
	private static @Nullable LivingEntity foe(ServerPlayer player, Vec3 dir, double reach) {
		AABB box = player.getBoundingBox().inflate(reach, 1.0, reach);
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive() && e.isAttackable()
			&& !e.isSpectator() && !player.isAlliedTo(e))) {
			Vec3 to = new Vec3(e.getX() - player.getX(), 0.0, e.getZ() - player.getZ());
			double distance = to.length();
			if (distance < 1.0E-3 || distance > reach || to.scale(1.0 / distance).dot(dir) < CONE) {
				continue;
			}
			if (distance < bestDistance) {
				bestDistance = distance;
				best = e;
			}
		}
		return best;
	}
}
