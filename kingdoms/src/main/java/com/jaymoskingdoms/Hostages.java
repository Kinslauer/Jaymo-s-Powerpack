package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.forms.Forms;
import com.jaymoskingdoms.forms.SchooledGuards;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick C4 (q55, 2026-12-03): taking a hostage. Sneak up behind someone (a person: {@link Temperaments#humanoid}) with
 * a blade in hand (a sword's or a knife's family, {@link Forms.Family}) and hold use on them ({@value #GRAB_TICKS} ticks): you
 * grab them, blade at their throat, and walk with them held before you ({@link #SLOW}, slowed). Their side stops:
 * <ul>
 * <li>Everyone of their side near ({@value #SIDE_RANGE} blocks: their band or camp, or their town's and realm's guards and
 * folk, {@link #ofSide}) holds their ground and lets go of you, weighed by temper: the dutiful and everyone else hold; the
 * ruthless (the hotheaded and the spiteful, as the guards who'd execute you) charge anyway, and say so.</li>
 * <li>Hail one of them (the hail wheel): <b>Back off</b>, and those who hold walk back out to {@value #BACK_OFF} blocks and
 * stay there while you hold them; <b>Let me go</b>, and they give their word no one follows if you let them go
 * unharmed.</li>
 * <li>Use on them again (a fresh press) and you let them go: the fight with their side is called off and stays off a while
 * ({@value #TRUCE_TICKS} ticks; with their word given, {@value #PASS_TICKS}).</li>
 * <li>Strike them and you kill them there (an execution: final, and murder's blood, {@link Justice}): their whole side
 * comes for you.</li>
 * <li>A real blow on you ({@value #SHAKEN} or more) and they tear free: no calm. So does losing the blade, going down, or
 * being pulled apart.</li>
 * </ul>
 * Nothing is saved: a hold ends when the server stops or you leave.
 */
public final class Hostages {
	/** Ticks of use held on them before you have them (use repeats every 4 ticks while held). */
	static final int GRAB_TICKS = 10;
	/** A gap this long (ticks) between uses means the key was let go: a fresh press. */
	static final int PRESS_GAP = 7;
	/** How near (blocks, flat) you must be, and how far behind them (the cosine of their back's facing to you: about 115 degrees wide). */
	static final double REACH = 2.4, BEHIND = -0.42;
	/** How far before you they're held (blocks); further apart than this and the hold breaks. */
	static final double HELD_AT = 0.7, TORN = 3.0;
	/** Slowness while you hold someone (amplifier). */
	static final int SLOW = 1;
	/** Who of their side stops (blocks from you), and how far back "Back off" sends them. */
	static final double SIDE_RANGE = 32.0, BACK_OFF = 14.0;
	/** A blow this hard (health) on you and they tear free. */
	static final float SHAKEN = 3.0F;
	/** How long their side leaves you be after you let them go (ticks), and with their word given. */
	static final int TRUCE_TICKS = 1200, PASS_TICKS = 2400;
	/** How far a truce holds (blocks from you). */
	static final double TRUCE_RANGE = 48.0;
	static final int LINES = 3;

	/** Who holds whom. */
	private static final class Hold {
		final Mob hostage;
		final String side;
		final @Nullable Faction realm;
		final long since;
		boolean backOff, pass, kill;
		final Set<UUID> spoke = new HashSet<>();

		Hold(Mob hostage, String side, @Nullable Faction realm, long since) {
			this.hostage = hostage;
			this.side = side;
			this.realm = realm;
			this.since = since;
		}
	}

	/** A use held on someone, before the grab. */
	private record Reach(int id, long first, long last) {
	}

	/** Their side leaves this player be until then. */
	private record Truce(String side, int realm, long until) {
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	private static final Map<UUID, Reach> REACHING = new HashMap<>();
	private static final Map<UUID, Long> LAST_USE = new HashMap<>();
	private static final Map<UUID, Truce> TRUCES = new HashMap<>();

	private Hostages() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HOLDS.clear();
			REACHING.clear();
			LAST_USE.clear();
			TRUCES.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			// (on the server thread: a leave's handlers may run on the network's)
			UUID id = handler.getPlayer().getUUID();
			server.execute(() -> {
				HOLDS.remove(id);
				REACHING.remove(id);
				LAST_USE.remove(id);
			});
		});
		// (ahead of the talk a sneak-use opens: from behind, with a blade, it's a grab)
		Identifier first = JaymosKingdoms.id("hostage_grab");
		UseEntityCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(first, (player, world, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			if (!(player instanceof ServerPlayer sp)) {
				// (the client: the same reading, so the blade isn't raised in a guard instead)
				return canGrab(player, entity) ? InteractionResult.CONSUME : InteractionResult.PASS;
			}
			return use(sp, entity);
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (HOLDS.isEmpty() || !(source.getEntity() instanceof ServerPlayer by)) {
				return true;
			}
			Hold h = HOLDS.get(by.getUUID());
			if (h != null && h.hostage == entity) {
				// (a blow on the one you hold: the throat is cut, next tick, out of this blow)
				h.kill = true;
				return false;
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (!HOLDS.isEmpty() && entity instanceof ServerPlayer player && taken >= SHAKEN) {
				Hold h = HOLDS.get(player.getUUID());
				if (h != null && !h.kill) {
					end(player, h, false);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Hostages::tick);
	}

	// ---- the grab ---------------------------------------------------------------------------------------------------

	/** A blade in {@code player}'s main hand: a sword's or a knife's. */
	static boolean blade(Player player) {
		ItemStack main = player.getMainHandItem();
		return Forms.Family.BLADE.holds(main) || Forms.Family.KNIFE.holds(main);
	}

	/** Whether {@code player} is set to grab {@code e}: sneaking, a blade in hand, behind a grown person, near. Either side. */
	public static boolean canGrab(Player player, Entity e) {
		if (!player.isShiftKeyDown() || !blade(player) || !(e instanceof Mob mob) || !Temperaments.humanoid(mob) || mob.isBaby()
			|| !mob.isAlive() || player.isPassenger() || mob.isPassenger()) {
			return false;
		}
		Vec3 to = new Vec3(player.getX() - mob.getX(), 0.0, player.getZ() - mob.getZ());
		double d = to.length();
		if (d > REACH || d < 1.0E-3) {
			return false;
		}
		float yaw = mob.yBodyRot * ((float)Math.PI / 180.0F);
		Vec3 facing = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
		return facing.dot(to.scale(1.0 / d)) <= BEHIND;
	}

	private static InteractionResult use(ServerPlayer player, Entity entity) {
		long now = player.level().getGameTime();
		Long before = LAST_USE.put(player.getUUID(), now);
		boolean fresh = before == null || now - before > PRESS_GAP;
		Hold h = HOLDS.get(player.getUUID());
		if (h != null) {
			if (entity != h.hostage) {
				return InteractionResult.PASS;
			}
			// (the hold was the key held down; a fresh press on them lets them go)
			if (fresh) {
				end(player, h, true);
			}
			return InteractionResult.CONSUME;
		}
		if (!canGrab(player, entity) || !(entity instanceof Mob mob) || Downed.isDowned(mob) || taken(mob)
			|| PowersCompat.isCarried(mob)) {
			REACHING.remove(player.getUUID());
			return InteractionResult.PASS;
		}
		Reach r = REACHING.get(player.getUUID());
		if (r == null || r.id() != mob.getId() || fresh) {
			r = new Reach(mob.getId(), now, now);
		}
		REACHING.put(player.getUUID(), new Reach(r.id(), r.first(), now));
		if (now - r.first() >= GRAB_TICKS) {
			REACHING.remove(player.getUUID());
			grab(player, mob, now);
		}
		return InteractionResult.CONSUME;
	}

	/** Whether someone holds {@code mob} already. */
	static boolean taken(Mob mob) {
		for (Hold h : HOLDS.values()) {
			if (h.hostage == mob) {
				return true;
			}
		}
		return false;
	}

	private static void grab(ServerPlayer player, Mob mob, long now) {
		ServerLevel level = player.level();
		Hold h = new Hold(mob, Comrades.side(mob), SchooledGuards.realmOf(level, mob), now);
		HOLDS.put(player.getUUID(), h);
		Comrades.stand(mob);
		mob.getNavigation().stop();
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 1.4F);
		say(level, mob, "grabbed", Speech.RED);
		// (the first of their side to see it shouts; the rest stop)
		side(level, player, h, now);
	}

	// ---- holding ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!TRUCES.isEmpty() && server.getTickCount() % 10 == 0) {
			truces(server);
		}
		if (HOLDS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Hold> e : new ArrayList<>(HOLDS.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Hold h = e.getValue();
			if (player == null) {
				HOLDS.remove(e.getKey());
				continue;
			}
			Mob mob = h.hostage;
			ServerLevel level = player.level();
			if (h.kill) {
				kill(level, player, h);
				continue;
			}
			if (!mob.isAlive() || mob.isRemoved() || mob.level() != level || !player.isAlive() || Downed.isDowned(player)
				|| Downed.isDowned(mob) || !blade(player) || player.distanceTo(mob) > TORN || player.isSpectator()) {
				// (dropped the blade, pulled apart, gone down: they're free, and nothing's settled)
				end(player, h, false);
				continue;
			}
			held(player, mob);
			long now = level.getGameTime();
			if (now % 5 == 0) {
				side(level, player, h, now);
				player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, SLOW, false, false, true));
			}
			if (now % 100 == 50) {
				say(level, mob, "held", Speech.WHITE);
			}
		}
	}

	/** {@code mob} is kept before {@code player}, facing as they face, doing nothing. */
	private static void held(ServerPlayer player, Mob mob) {
		float yaw = player.getYRot();
		Vec3 look = new Vec3(-Math.sin(yaw * Math.PI / 180.0), 0.0, Math.cos(yaw * Math.PI / 180.0));
		Vec3 want = player.position().add(look.scale(HELD_AT));
		Vec3 step = want.subtract(mob.position());
		if (step.lengthSqr() > 0.8 * 0.8) {
			step = step.normalize().scale(0.8);
		}
		mob.getNavigation().stop();
		if (mob instanceof Villager v && v.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		Comrades.stand(mob);
		mob.setDeltaMovement(Vec3.ZERO);
		mob.move(MoverType.SELF, new Vec3(step.x, Math.min(0.0, step.y) - 0.04, step.z));
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.needsSync = true;
	}

	/** Whether {@code m} is of the hostage's side: their band or camp, or their town's and realm's people and guards. */
	static boolean ofSide(ServerLevel level, Mob m, Hold h) {
		if (m == h.hostage || !m.isAlive()) {
			return false;
		}
		String s = Comrades.side(m);
		if (s.equals(h.side)) {
			return !s.startsWith("t:") || Temperaments.humanoid(m);
		}
		if (h.realm == null) {
			return false;
		}
		String realm = "f:" + h.realm.id();
		boolean theirs = h.side.equals("town") || h.side.equals(realm);
		boolean mine = s.equals("town") || s.equals(realm);
		if (!theirs || !mine) {
			return false;
		}
		Faction f = SchooledGuards.realmOf(level, m);
		return f != null && f.id() == h.realm.id();
	}

	/** The ruthless don't stop for a hostage: the hotheaded and the spiteful (as the guards who'd execute you). */
	static boolean ruthless(Mob m) {
		Temperament t = Temperaments.of(m);
		return t == Temperament.HOTHEADED || t == Temperament.SPITEFUL;
	}

	/** Their side, near: the most hold their ground and let go of you (or walk back, told to); the ruthless come on. */
	private static void side(ServerLevel level, ServerPlayer player, Hold h, long now) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SIDE_RANGE), m -> ofSide(level, m, h))) {
			if (Downed.isDowned(m) || m.isNoAi()) {
				continue;
			}
			boolean seen = m.hasLineOfSight(player) || m.hasLineOfSight(h.hostage);
			if (ruthless(m)) {
				if (seen && Comrades.target(m) != player) {
					Comrades.aim(m, player);
				}
				if (seen && h.spoke.add(m.getUUID())) {
					say(level, m, "ruthless", Speech.RED);
				}
				continue;
			}
			if (Comrades.target(m) == player || Comrades.target(m) == h.hostage) {
				Comrades.stand(m);
			}
			double d = m.distanceTo(player);
			if (h.backOff && d < BACK_OFF) {
				// (told to back off: out to where you told them)
				Vec3 away = m.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
				Vec3 to = player.position().add(away.scale(BACK_OFF + 2.0));
				m.getNavigation().moveTo(to.x, m.getY(), to.z, 1.0);
			} else if (d < BACK_OFF) {
				m.getNavigation().stop();
			}
			m.getLookControl().setLookAt(player);
			if (seen && h.spoke.isEmpty() && h.spoke.add(m.getUUID())) {
				// (one of them speaks for the rest)
				say(level, m, "easy", Speech.GOLD);
			}
		}
	}

	// ---- words --------------------------------------------------------------------------------------------------------

	/** Whether {@code player} holds a hostage of {@code mob}'s side: the hail wheel offers Back off and Let me go. */
	public static boolean facing(ServerPlayer player, Mob mob) {
		Hold h = HOLDS.get(player.getUUID());
		return h != null && ofSide(player.level(), mob, h);
	}

	/** {@code player} tells {@code mob}, of their side, to back off ({@code pass} false) or to let them go. */
	public static void demand(ServerLevel level, ServerPlayer player, Mob mob, boolean pass) {
		Hold h = HOLDS.get(player.getUUID());
		if (h == null || !ofSide(level, mob, h)) {
			return;
		}
		mob.getLookControl().setLookAt(player);
		if (ruthless(mob)) {
			say(level, mob, "defiant", Speech.RED);
			return;
		}
		if (pass) {
			h.pass = true;
			say(level, mob, "pass", Speech.GOLD);
		} else {
			h.backOff = true;
			say(level, mob, "back", Speech.GOLD);
		}
		side(level, player, h, level.getGameTime());
	}

	private static void say(ServerLevel level, Mob who, String what, int color) {
		Speech.say(level, who, Component.translatable("speech.jaymoskingdoms.hostage." + what + "." + level.getRandom().nextInt(LINES)), color, 16.0);
	}

	// ---- the end of it ------------------------------------------------------------------------------------------------

	/** The hold ends: let go ({@code calm}: their side leaves you be a while) or torn free. */
	private static void end(ServerPlayer player, Hold h, boolean calm) {
		HOLDS.remove(player.getUUID());
		ServerLevel level = player.level();
		Mob mob = h.hostage;
		player.removeEffect(MobEffects.SLOWNESS);
		if (!mob.isAlive()) {
			return;
		}
		// (a shove off the blade, out of your hands)
		Vec3 push = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (push.lengthSqr() > 1.0E-4) {
			push = push.normalize().scale(0.45);
			mob.push(push.x, 0.1, push.z);
			mob.needsSync = true;
		}
		if (!calm) {
			say(level, mob, "free", Speech.RED);
			return;
		}
		say(level, mob, "let_go", Speech.WHITE);
		long until = level.getGameTime() + (h.pass ? PASS_TICKS : TRUCE_TICKS);
		TRUCES.put(player.getUUID(), new Truce(h.side, h.realm == null ? -1 : h.realm.id(), until));
		Comrades.stand(mob);
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SIDE_RANGE), m -> ofSide(level, m, h))) {
			if (!ruthless(m) && (Comrades.target(m) == player)) {
				Comrades.stand(m);
			}
		}
	}

	/** The throat cut: final (an execution, murder's blood), and their whole side comes for you. */
	private static void kill(ServerLevel level, ServerPlayer player, Hold h) {
		HOLDS.remove(player.getUUID());
		player.removeEffect(MobEffects.SLOWNESS);
		Mob mob = h.hostage;
		if (!mob.isAlive()) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		PowersCompat.executeByPlayer(level, mob, player);
		TRUCES.remove(player.getUUID());
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SIDE_RANGE), m -> ofSide(level, m, h))) {
			if (!Downed.isDowned(m) && !m.isNoAi() && Temperaments.humanoid(m) && !m.isBaby()) {
				Comrades.aim(m, player);
			}
		}
	}

	/** Truces kept: any of that side set on you near you lets go, until it runs out. */
	private static void truces(MinecraftServer server) {
		for (Map.Entry<UUID, Truce> e : new ArrayList<>(TRUCES.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Truce t = e.getValue();
			if (player == null || player.level().getGameTime() > t.until()) {
				TRUCES.remove(e.getKey());
				continue;
			}
			ServerLevel level = player.level();
			List<Mob> near = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(TRUCE_RANGE), m -> Comrades.target(m) == player);
			for (Mob m : near) {
				String s = Comrades.side(m);
				boolean of = s.equals(t.side());
				if (!of && t.realm() >= 0 && (s.equals("town") || s.equals("f:" + t.realm())) && (t.side().equals("town") || t.side().equals("f:" + t.realm()))) {
					Faction f = SchooledGuards.realmOf(level, m);
					of = f != null && f.id() == t.realm();
				}
				if (of && !ruthless(m)) {
					Comrades.stand(m);
				}
			}
		}
	}

	/** Whether {@code player} holds anyone (for the client's look, the tests). */
	public static boolean holding(Player player) {
		return HOLDS.containsKey(player.getUUID());
	}
}
