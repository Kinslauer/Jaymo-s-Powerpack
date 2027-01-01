package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.Parleys;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.RealmFaiths;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.Presence;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Frontier road, gate and patrol confrontations:
 * <ul>
 * <li><b>Highway shakedowns and starving stragglers:</b> road bandits and hungry camp patrols who outnumber a lone
 * traveller step out to hail them before swinging, demanding coin or rations; a fierce-looking traveller can bluff them
 * down, pay for safe passage, or draw steel.</li>
 * <li><b>Gatehouse checkpoints:</b> guards at strict realm gates and havens halt outsiders arriving masked, bare-bladed,
 * carrying contraband or stolen goods, or hauling a body over a shoulder, with pass and corrupt-bribe options.</li>
 * <li><b>Purist and zealot road patrols:</b> roving patrols in Purist and Faith-creed lands stop non-human bloods,
 * open sorcerers, and bearers of metal or Rig limbs unless a pass or local human companion vouches for them.</li>
 * </ul>
 */
public final class RoadParleys {
	/** Server tick pacing and scan ranges (blocks). */
	static final int SCAN_TICKS = 30, STEP_TICKS = 10;
	static final double HIGHWAY_RANGE = 18.0, HIGHWAY_HALT_AT = Menus.REACH - 1.0;
	static final double GATE_OUTER = 44.0, GATE_INNER = 24.0, GATE_GUARD_REACH = 22.0;
	static final double PATROL_MIN = 38.0, PATROL_MAX = 148.0, PATROL_GUARD_REACH = 18.0;
	/** Cooldowns (ticks) so encounters feel grounded and never nag on every step. */
	static final long SHAKEDOWN_GAP = 20L * 60 * 6, SAFE_PASS_TICKS = 20L * 60 * 12;
	static final long GATE_GAP = 20L * 60 * 5, GATE_CLEARED_TICKS = 24000L;
	static final long PATROL_GAP = 20L * 60 * 7;
	/** How long an unanswered road or gate hail waits before the speaker takes silence as defiance (ticks). */
	static final long HAIL_WAIT_TICKS = 20L * 18;
	/** Prices and thresholds: highway toll, starving ration count, gate bribe, Purist road levy. */
	static final int HIGHWAY_TOLL_BASE = 3, HIGHWAY_TOLL_SPREAD = 4, RATION_NEED = 2;
	static final int GATE_BRIBE = 4, PURIST_LEVY = 3;
	static final double SHOVE_FORCE = 1.25;
	static final int SHOVE_SLOW_TICKS = 60;
	static final double VOUCH_RANGE = 10.0, SPEECH_RANGE = 18.0;
	static final int LINES = 3;

	private enum Kind {
		SHAKEDOWN, STARVING, GATE, PATROL
	}

	private static final class HoldUp {
		final Kind kind;
		final UUID player;
		final Mob leader;
		final List<Mob> band;
		final int factionId;
		final String flag;
		final long askedAt;
		boolean resolved;

		HoldUp(Kind kind, UUID player, Mob leader, List<Mob> band, int factionId, String flag, long askedAt) {
			this.kind = kind;
			this.player = player;
			this.leader = leader;
			this.band = band;
			this.factionId = factionId;
			this.flag = flag;
			this.askedAt = askedAt;
		}
	}

	private static final Map<UUID, HoldUp> ACTIVE = new HashMap<>();
	private static final Map<UUID, Long> NEXT_HIGHWAY = new HashMap<>();
	private static final Map<UUID, Map<UUID, Long>> SAFE_PASS = new HashMap<>();
	private static final Map<String, Long> GATE_CLEARED = new HashMap<>();
	private static final Map<String, Long> PATROL_SEEN = new HashMap<>();

	private RoadParleys() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RoadParleys::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			ACTIVE.remove(id);
			NEXT_HIGHWAY.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACTIVE.clear();
			NEXT_HIGHWAY.clear();
			SAFE_PASS.clear();
			GATE_CLEARED.clear();
			PATROL_SEEN.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (tick % STEP_TICKS == 0 && !ACTIVE.isEmpty()) {
			stepActive(server, level, now);
		}
		if (tick % SCAN_TICKS != 7) {
			return;
		}
		if (tick % (SCAN_TICKS * 200) == 7) {
			SAFE_PASS.values().removeIf(pass -> {
				pass.values().removeIf(until -> now >= until);
				return pass.isEmpty();
			});
			GATE_CLEARED.values().removeIf(until -> now >= until);
			PATROL_SEEN.values().removeIf(until -> now >= until);
		}
		for (ServerPlayer player : level.players()) {
			if (!eligiblePlayer(player) || ACTIVE.containsKey(player.getUUID()) || Menus.asking(player) || Approaches.engaged(player.getUUID())) {
				continue;
			}
			if (tryGateCheck(server, level, player, now)) {
				continue;
			}
			if (tryPuristPatrol(server, level, player, now)) {
				continue;
			}
			tryHighwayShakedown(server, level, player, now);
		}
	}

	private static boolean eligiblePlayer(ServerPlayer player) {
		return player.isAlive() && !player.isCreative() && !player.isSpectator()
			&& !Downed.isDowned(player) && !PowersCompat.outOfPlay(player) && !Busts.jailed(player)
			&& player.tickCount - player.getLastHurtByMobTimestamp() > 120;
	}

	private static void stepActive(MinecraftServer server, ServerLevel level, long now) {
		for (Iterator<HoldUp> it = ACTIVE.values().iterator(); it.hasNext();) {
			HoldUp h = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(h.player);
			if (h.resolved || player == null || player.level() != level || !player.isAlive() || !h.leader.isAlive() || Downed.isDowned(h.leader)) {
				it.remove();
				continue;
			}
			// If either side struck the other during the parley, the parley breaks into open combat immediately.
			if (h.leader.getLastHurtByMob() == player && h.leader.tickCount - h.leader.getLastHurtByMobTimestamp() < 40) {
				h.resolved = true;
				escalate(server, level, player, h, now);
				it.remove();
				continue;
			}
			if (h.kind == Kind.SHAKEDOWN || h.kind == Kind.STARVING) {
				for (Mob m : h.band) {
					if (m.isAlive() && m.getTarget() == player) {
						m.setTarget(null);
					}
				}
			}
			if (h.leader.distanceToSqr(player) > 25.0 && h.leader.distanceToSqr(player) < 400.0) {
				h.leader.getNavigation().moveTo(player, 1.05);
			} else {
				h.leader.getNavigation().stop();
			}
			h.leader.getLookControl().setLookAt(player, 30.0F, 30.0F);
			boolean lapsed = now - h.askedAt > HAIL_WAIT_TICKS || !Menus.askedBy(player, h.leader) && now - h.askedAt > 40L;
			boolean pushedPast = h.kind == Kind.GATE && gateMovingIn(server, player, h.factionId)
				|| h.leader.distanceToSqr(player) > 22.0 * 22.0;
			if (lapsed || pushedPast) {
				h.resolved = true;
				escalate(server, level, player, h, now);
				it.remove();
			}
		}
	}

	private static boolean gateMovingIn(MinecraftServer server, ServerPlayer player, int factionId) {
		Faction f = Factions.get(server, factionId);
		return f != null && player.distanceToSqr(Vec3.atCenterOf(f.seat())) < (GATE_INNER - 4.0) * (GATE_INNER - 4.0);
	}

	// ---- 1. Road bandit shakedowns & starving-raider demands --------------------------------------------------------

	private static boolean tryHighwayShakedown(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		if (now < NEXT_HIGHWAY.getOrDefault(player.getUUID(), 0L)) {
			return false;
		}
		// Keep out of peaceful realm towns; this belongs on outlaw roads and camp borders.
		Faction town = Factions.around(server, level, player.blockPosition(), Villages.VILLAGE_RADIUS);
		if (town != null && !town.fallen() && town.type() != FactionType.BARBARIAN) {
			return false;
		}
		AABB box = player.getBoundingBox().inflate(HIGHWAY_RANGE);
		List<Mob> outlaws = level.getEntitiesOfClass(Mob.class, box, m -> highwayChallenger(server, m, player, now));
		if (outlaws.size() < 2) {
			return false;
		}
		outlaws.sort(Comparator.comparingDouble(m -> m.distanceToSqr(player)));
		Mob leader = outlaws.getFirst();
		if (leader.distanceTo(player) > HIGHWAY_HALT_AT) {
			leader.getNavigation().moveTo(player, 1.1);
			return false;
		}
		int campId = campIdOf(leader);
		Faction camp = campId >= 0 ? Factions.get(server, campId) : null;
		boolean starving = camp != null && !Bandits.wears(leader)
			&& (Storage.loaded(level, camp) && Storage.food(level, camp) < 4 || level.getRandom().nextFloat() < 0.35F);
		Kind kind = starving ? Kind.STARVING : Kind.SHAKEDOWN;
		for (Mob m : outlaws) {
			m.setTarget(null);
			m.getNavigation().stop();
			m.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		HoldUp hold = new HoldUp(kind, player.getUUID(), leader, List.copyOf(outlaws), campId, "", now);
		ACTIVE.put(player.getUUID(), hold);
		NEXT_HIGHWAY.put(player.getUUID(), now + SHAKEDOWN_GAP);

		RandomSource random = level.getRandom();
		int idx = random.nextInt(LINES);
		if (starving) {
			boolean hasFood = countEdible(player) >= RATION_NEED;
			Component words = Component.translatable("parley.jaymoskingdoms.starving.open." + idx);
			Menus.ask(player, leader, words, List.of(
				Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.starving.opt.feed", RATION_NEED), hasFood, p -> {
					hold.resolved = true;
					ACTIVE.remove(p.getUUID());
					if (takeEdible(p, RATION_NEED)) {
						Speech.sayTo(level, leader, p, Component.translatable("parley.jaymoskingdoms.starving.fed." + random.nextInt(LINES)), Speech.YELLOW);
						standDownBand(p, hold.band);
					}
				}),
				Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.highway.opt.bluff"), p -> resolveBluff(server, level, p, hold)),
				Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.highway.opt.fight"), p -> {
					hold.resolved = true;
					ACTIVE.remove(p.getUUID());
					escalate(server, level, p, hold, level.getGameTime());
				})
			));
		} else {
			int coins = HIGHWAY_TOLL_BASE + random.nextInt(HIGHWAY_TOLL_SPREAD);
			long toll = Money.worth(coins);
			Component words = Component.translatable("parley.jaymoskingdoms.highway.open." + idx, Money.text(player, toll));
			Menus.ask(player, leader, words, List.of(
				Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.highway.opt.pay", Money.text(player, toll)), Money.canPay(player, toll), p -> {
					hold.resolved = true;
					ACTIVE.remove(p.getUUID());
					if (Money.charge(p, toll)) {
						level.playSound(null, leader.blockPosition(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.NEUTRAL, 0.7F, 1.2F);
						Speech.sayTo(level, leader, p, Component.translatable("parley.jaymoskingdoms.highway.paid." + random.nextInt(LINES)), Speech.YELLOW);
						standDownBand(p, hold.band);
					}
				}),
				Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.highway.opt.bluff"), p -> resolveBluff(server, level, p, hold)),
				Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.highway.opt.fight"), p -> {
					hold.resolved = true;
					ACTIVE.remove(p.getUUID());
					escalate(server, level, p, hold, level.getGameTime());
				})
			));
		}
		return true;
	}

	private static boolean highwayChallenger(MinecraftServer server, Mob m, ServerPlayer player, long now) {
		if (!m.isAlive() || Parleys.spares(m, player) || m.isNoAi() || Downed.isDowned(m) || Captives.bound(m)) {
			return false;
		}
		if (m.getLastHurtByMob() == player && m.tickCount - m.getLastHurtByMobTimestamp() < 120) {
			return false;
		}
		if (Highwaymen.is(m)) {
			// (Mohknee's road bandits, when they're met walking and not lying in wait)
			return Highwaymen.stops(m, player);
		}
		if (Bandits.wears(m)) {
			return !Bandits.wears(player);
		}
		int cid = campIdOf(m);
		if (cid < 0) {
			return false;
		}
		Faction camp = Factions.get(server, cid);
		return camp != null && !camp.fallen() && camp.type() == FactionType.BARBARIAN
			&& Reputation.get(player, cid) < 50 && !Bandits.wears(player);
	}

	private static int campIdOf(Mob m) {
		if (m instanceof Folk f) {
			return f.factionId();
		}
		if (m instanceof Worker w) {
			return w.factionId();
		}
		return -1;
	}

	private static void resolveBluff(MinecraftServer server, ServerLevel level, ServerPlayer player, HoldUp hold) {
		hold.resolved = true;
		ACTIVE.remove(player.getUUID());
		double menace = player.getArmorValue() * 0.035
			+ player.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.06
			+ Math.min(0.35, PowersCompat.powerLevel(player) * 0.004)
			+ Presence.talk(player);
		int allies = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(14.0),
			v -> v.isAlive() && Company.ownedBy(v, player)).size();
		menace += allies * 0.14 - Math.max(0, hold.band.size() - 2) * 0.08;
		if (level.getRandom().nextDouble() < Math.max(0.12, Math.min(0.88, menace))) {
			AttributePractice.talked(player);
			Speech.sayTo(level, hold.leader, player,
				Component.translatable("parley.jaymoskingdoms.highway.backed_down." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			standDownBand(player, hold.band);
		} else {
			escalate(server, level, player, hold, level.getGameTime());
		}
	}

	public static boolean hearing(ServerPlayer player, LivingEntity attacker) {
		HoldUp h = ACTIVE.get(player.getUUID());
		if (h != null && !h.resolved && h.band.contains(attacker)) {
			return true;
		}
		Map<UUID, Long> pass = SAFE_PASS.get(player.getUUID());
		if (pass == null) return false;
		if (attacker.getLastHurtByMob() == player && attacker.tickCount - attacker.getLastHurtByMobTimestamp() < 40) {
			pass.remove(attacker.getUUID());
			return false;
		}
		return pass.getOrDefault(attacker.getUUID(), 0L) > player.level().getGameTime();
	}

	private static void standDownBand(ServerPlayer player, List<Mob> band) {
		for (Mob m : band) {
			if (m.isAlive()) {
				SAFE_PASS.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(m.getUUID(), player.level().getGameTime() + SAFE_PASS_TICKS);
				m.setTarget(null);
				m.setAggressive(false);
			}
		}
	}

	private static int countEdible(ServerPlayer player) {
		int total = 0;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (!s.isEmpty() && s.has(DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(s.getItem())) {
				total += s.getCount();
			}
		}
		return total;
	}

	private static boolean takeEdible(ServerPlayer player, int need) {
		if (countEdible(player) < need) {
			return false;
		}
		int left = need;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (left <= 0) {
				break;
			}
			if (!s.isEmpty() && s.has(DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(s.getItem())) {
				int take = Math.min(left, s.getCount());
				s.shrink(take);
				left -= take;
			}
		}
		return true;
	}

	// ---- 2. Gatehouse checkpoints, contraband pat-downs & corrupt bribes -------------------------------------------

	private static boolean tryGateCheck(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		Faction f = Factions.around(server, level, player.blockPosition(), GATE_OUTER);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN || f.member(player.getUUID()) != null) {
			return false;
		}
		double dSqr = player.distanceToSqr(Vec3.atCenterOf(f.seat()));
		if (dSqr < GATE_INNER * GATE_INNER || dSqr > GATE_OUTER * GATE_OUTER) {
			return false;
		}
		String gateKey = f.id() + "|" + player.getUUID();
		if (now < GATE_CLEARED.getOrDefault(gateKey, 0L) || ForgedPapers.passed(player, f)) {
			return false;
		}
		if (!strictGateRealm(server, f)) {
			return false;
		}
		String flag = gateRedFlag(level, player, f);
		if (flag == null) {
			return false;
		}
		PathfinderMob guard = nearestGuard(level, player, f, GATE_GUARD_REACH);
		if (guard == null || Liars.bribed(guard, player)) {
			return false;
		}
		if (guard.distanceTo(player) > Menus.REACH - 1.0) {
			guard.getNavigation().moveTo(player, 1.1);
			return false;
		}
		HoldUp hold = new HoldUp(Kind.GATE, player.getUUID(), guard, List.of(guard), f.id(), flag, now);
		ACTIVE.put(player.getUUID(), hold);
		GATE_CLEARED.put(gateKey, now + GATE_GAP);
		guard.getNavigation().moveTo(player, 1.1);
		guard.getLookControl().setLookAt(player, 30.0F, 30.0F);

		RandomSource random = level.getRandom();
		long bribe = Money.worth(GATE_BRIBE);
		boolean corruptible = corruptibleGuard(server, f, guard);
		boolean hasPass = ForgedPapers.holds(player, ForgedPapers.PASS);
		Component words = Component.translatable("parley.jaymoskingdoms.gate." + flag + "." + random.nextInt(LINES));
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.gate.opt.comply." + flag), p -> resolveGateComply(server, level, p, guard, f, hold)));
		if (hasPass) {
			choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.gate.opt.pass"), p -> {
				hold.resolved = true;
				ACTIVE.remove(p.getUUID());
				if (ForgedPapers.atGate(level, p, guard, f)) {
					GATE_CLEARED.put(gateKey, level.getGameTime() + GATE_CLEARED_TICKS);
				}
			}));
		}
		choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.gate.opt.bribe", Money.text(f, bribe)),
			Money.canPay(player, f, bribe), p -> resolveGateBribe(level, p, guard, f, hold, bribe, corruptible, gateKey)));
		choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.gate.opt.refuse"), p -> {
			hold.resolved = true;
			ACTIVE.remove(p.getUUID());
			escalate(server, level, p, hold, level.getGameTime());
		}));
		Menus.ask(player, guard, words, choices);
		return true;
	}

	private static boolean strictGateRealm(MinecraftServer server, Faction f) {
		if (Havens.is(server, f) || Purists.is(f)) {
			return true;
		}
		Tempers.Temper t = Tempers.of(f);
		if (t == Tempers.Temper.TYRANT || t == Tempers.Temper.PARANOID) {
			return true;
		}
		GreatWars.Creed creed = GreatWars.creed(server, f);
		return creed == GreatWars.Creed.FAITH || creed == GreatWars.Creed.COIN || creed == GreatWars.Creed.CROWN;
	}

	private static @Nullable String gateRedFlag(ServerLevel level, ServerPlayer player, Faction f) {
		if (PowersCompat.carrying(player)) {
			return "body";
		}
		if (Identities.masked(player) || Bandits.wears(player)) {
			return "mask";
		}
		if (hasContraband(player) || StolenGoods.carries(player, f.id())) {
			return "pack";
		}
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty() && main.has(DataComponents.WEAPON) && !PowersCompat.sheathed(player)
			&& Reputation.get(player, f.id()) < Approaches.KNOWN_REP) {
			return "steel";
		}
		return null;
	}

	private static boolean hasContraband(ServerPlayer player) {
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (!s.isEmpty() && Underworld.contraband(s)) {
				return true;
			}
		}
		return false;
	}

	private static int seizeContraband(ServerPlayer player) {
		int taken = 0;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (!s.isEmpty() && Underworld.contraband(s)) {
				taken += s.getCount();
				s.setCount(0);
			}
		}
		return taken;
	}

	private static boolean corruptibleGuard(MinecraftServer server, Faction f, PathfinderMob guard) {
		if (Liars.honest(guard)) {
			return false;
		}
		Tempers.Temper t = Tempers.of(f);
		if (t == Tempers.Temper.NOBLE) {
			return false;
		}
		GreatWars.Creed creed = GreatWars.creed(server, f);
		return creed == GreatWars.Creed.COIN || t == Tempers.Temper.TYRANT || t == Tempers.Temper.REVELER
			|| (guard.getUUID().getLeastSignificantBits() & 3L) == 0L;
	}

	private static void resolveGateComply(MinecraftServer server, ServerLevel level, ServerPlayer player, PathfinderMob guard,
		Faction f, HoldUp hold) {
		hold.resolved = true;
		ACTIVE.remove(player.getUUID());
		String gateKey = f.id() + "|" + player.getUUID();
		RandomSource random = level.getRandom();
		switch (hold.flag) {
			case "body" -> {
				LivingEntity carried = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(2.5),
					e -> e != player && PowersCompat.isCarried(e)).stream().findFirst().orElse(null);
				if (carried != null && Bounties.wanted(server, carried)) {
					GATE_CLEARED.put(gateKey, level.getGameTime() + GATE_CLEARED_TICKS);
					Speech.sayTo(level, guard, player,
						Component.translatable("parley.jaymoskingdoms.gate.bounty_pass." + random.nextInt(LINES)), Speech.YELLOW);
				} else {
					shoveBack(level, player, guard, f);
					Speech.sayTo(level, guard, player,
						Component.translatable("parley.jaymoskingdoms.gate.body_barred." + random.nextInt(LINES)), Speech.RED);
				}
			}
			case "mask" -> {
				ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
				if (!head.isEmpty() && (Bandits.wears(player) || Identities.masked(player))) {
					ItemStack removed = head.copy();
					player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
					if (!player.getInventory().add(removed)) {
						player.drop(removed, false, net.minecraft.util.Prediction.SERVER_ONLY);
					}
				}
				Identities.lifted(level, player, f);
				GATE_CLEARED.put(gateKey, level.getGameTime() + GATE_CLEARED_TICKS);
				Speech.sayTo(level, guard, player,
					Component.translatable("parley.jaymoskingdoms.gate.clean." + random.nextInt(LINES)), Speech.WHITE);
			}
			case "steel" -> {
				int free = player.getInventory().getFreeSlot();
				if (free >= 0) {
					ItemStack weapon = player.getMainHandItem().copy();
					player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					player.getInventory().setItem(free, weapon);
				}
				GATE_CLEARED.put(gateKey, level.getGameTime() + GATE_CLEARED_TICKS);
				Speech.sayTo(level, guard, player,
					Component.translatable("parley.jaymoskingdoms.gate.clean." + random.nextInt(LINES)), Speech.WHITE);
			}
			default -> {
				int contra = seizeContraband(player);
				int stolen = StolenGoods.confiscate(level, player, f);
				if (contra > 0 || stolen > 0) {
					Reputation.change(player, f, -8);
					Busts.charge(player, f, contra > 0 ? "contraband" : "theft");
					Speech.sayTo(level, guard, player,
						Component.translatable("parley.jaymoskingdoms.gate.seized." + random.nextInt(LINES)), Speech.RED);
				} else {
					GATE_CLEARED.put(gateKey, level.getGameTime() + GATE_CLEARED_TICKS);
					Speech.sayTo(level, guard, player,
						Component.translatable("parley.jaymoskingdoms.gate.clean." + random.nextInt(LINES)), Speech.WHITE);
				}
			}
		}
	}

	private static void resolveGateBribe(ServerLevel level, ServerPlayer player, PathfinderMob guard, Faction f,
		HoldUp hold, long bribe, boolean corruptible, String gateKey) {
		hold.resolved = true;
		ACTIVE.remove(player.getUUID());
		RandomSource random = level.getRandom();
		if (corruptible && Money.charge(player, f, bribe)) {
			GATE_CLEARED.put(gateKey, level.getGameTime() + GATE_CLEARED_TICKS);
			Speech.sayTo(level, guard, player,
				Component.translatable("parley.jaymoskingdoms.gate.bribed." + random.nextInt(LINES)), Speech.YELLOW);
		} else {
			Reputation.change(player, f, -6);
			shoveBack(level, player, guard, f);
			Speech.sayTo(level, guard, player,
				Component.translatable("parley.jaymoskingdoms.gate.bribe_refused." + random.nextInt(LINES)), Speech.RED);
		}
	}

	// ---- 3. Purist & zealot patrol confrontations on the road ------------------------------------------------------

	private static boolean tryPuristPatrol(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		Faction f = Factions.realmNear(server, player.blockPosition(), PATROL_MAX);
		if (f == null || f.fallen() || f.member(player.getUUID()) != null) {
			return false;
		}
		boolean purist = Purists.is(f);
		boolean zealot = GreatWars.creed(server, f) == GreatWars.Creed.FAITH;
		if (!purist && !zealot) {
			return false;
		}
		double dSqr = player.distanceToSqr(Vec3.atCenterOf(f.seat()));
		if (dSqr < PATROL_MIN * PATROL_MIN || dSqr > PATROL_MAX * PATROL_MAX) {
			return false;
		}
		String patKey = f.id() + "|" + player.getUUID();
		if (now < PATROL_SEEN.getOrDefault(patKey, 0L) || ForgedPapers.passed(player, f)
			|| Reputation.get(player, f.id()) >= Approaches.KNOWN_REP * 2) {
			return false;
		}
		String reason = patrolOffence(server, f, player, purist, zealot);
		if (reason == null) {
			return false;
		}
		PathfinderMob patrol = nearestGuard(level, player, f, PATROL_GUARD_REACH);
		if (patrol == null) {
			return false;
		}
		if (patrol.distanceTo(player) > Menus.REACH - 1.0) {
			patrol.getNavigation().moveTo(player, 1.1);
			return false;
		}
		HoldUp hold = new HoldUp(Kind.PATROL, player.getUUID(), patrol, List.of(patrol), f.id(), reason, now);
		ACTIVE.put(player.getUUID(), hold);
		PATROL_SEEN.put(patKey, now + PATROL_GAP);
		patrol.getNavigation().moveTo(player, 1.05);
		patrol.getLookControl().setLookAt(player, 30.0F, 30.0F);

		LivingEntity voucher = localVoucher(level, player, f, purist);
		boolean hasPass = ForgedPapers.holds(player, ForgedPapers.PASS) || ForgedPapers.holds(player, ForgedPapers.SEAL);
		long levy = Money.worth(PURIST_LEVY);
		RandomSource random = level.getRandom();
		Component words = Component.translatable("parley.jaymoskingdoms.patrol." + reason + "." + random.nextInt(LINES), f.name());
		List<Menus.Choice> choices = new ArrayList<>();
		if (voucher != null) {
			choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.patrol.opt.vouch", Introductions.called(player, voucher)), p -> {
				hold.resolved = true;
				ACTIVE.remove(p.getUUID());
				PATROL_SEEN.put(patKey, level.getGameTime() + GATE_CLEARED_TICKS);
				Speech.say(level, voucher, Component.translatable("parley.jaymoskingdoms.patrol.vouched_by." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
				Speech.sayTo(level, patrol, p, Component.translatable("parley.jaymoskingdoms.patrol.cleared." + random.nextInt(LINES)), Speech.WHITE);
			}));
		}
		if (hasPass) {
			choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.gate.opt.pass"), p -> {
				hold.resolved = true;
				ACTIVE.remove(p.getUUID());
				if (ForgedPapers.holds(p, ForgedPapers.SEAL)) {
					ForgedPapers.seal(level, p, patrol, f);
				} else if (ForgedPapers.atGate(level, p, patrol, f)) {
					PATROL_SEEN.put(patKey, level.getGameTime() + GATE_CLEARED_TICKS);
				}
			}));
		}
		if (zealot) {
			choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.patrol.opt.creed"), p -> {
				hold.resolved = true;
				ACTIVE.remove(p.getUUID());
				PATROL_SEEN.put(patKey, level.getGameTime() + GATE_CLEARED_TICKS);
				Speech.sayTo(level, patrol, p, Component.translatable("parley.jaymoskingdoms.patrol.creed_ok." + random.nextInt(LINES)), Speech.YELLOW);
			}));
		} else {
			choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.patrol.opt.levy", Money.text(f, levy)),
				Money.canPay(player, f, levy), p -> {
					hold.resolved = true;
					ACTIVE.remove(p.getUUID());
					if (Money.charge(p, f, levy)) {
						PATROL_SEEN.put(patKey, level.getGameTime() + GATE_CLEARED_TICKS);
						Factions.update(server, f.id(), cur -> cur.withTreasury(cur.treasury() + PURIST_LEVY));
						Speech.sayTo(level, patrol, p, Component.translatable("parley.jaymoskingdoms.patrol.cleared." + random.nextInt(LINES)), Speech.YELLOW);
					}
				}));
		}
		choices.add(Menus.Choice.of(Component.translatable("parley.jaymoskingdoms.patrol.opt.defy"), p -> {
			hold.resolved = true;
			ACTIVE.remove(p.getUUID());
			escalate(server, level, p, hold, level.getGameTime());
		}));
		Menus.ask(player, patrol, words, choices);
		return true;
	}

	private static @Nullable String patrolOffence(MinecraftServer server, Faction f, ServerPlayer player, boolean purist, boolean zealot) {
		if (!Identities.masked(player) && (PowersCompat.rigLimbs(player) > 0 || PowersCompat.rigWorn(player) > 0 || PowersCompat.ironLimbs(player) > 0)) {
			return "limbs";
		}
		if (purist && !Identities.masked(player) && Purists.outsider(f, player)) {
			return "blood";
		}
		if (zealot && openCasterGear(player) && RealmFaiths.patron(server, f) == Patron.TRUTH) {
			return "sorcery";
		}
		if (zealot && !Identities.masked(player) && Prejudice.degree(player) > 0) {
			return "blood";
		}
		return null;
	}

	private static boolean openCasterGear(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		ItemStack off = player.getOffhandItem();
		return casterItem(main) || casterItem(off);
	}

	private static boolean casterItem(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		return stack.is(Arcana.BONE_STAFF) || stack.is(Arcana.TOTEM_STAFF) || stack.is(Arcana.WIZARD_STAFF)
			|| stack.getItem() instanceof Arcana.Scroll;
	}

	private static @Nullable LivingEntity localVoucher(ServerLevel level, ServerPlayer player, Faction f, boolean purist) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(VOUCH_RANGE),
			v -> v.isAlive() && !v.isBaby() && Company.ownedBy(v, player))) {
			if (purist ? Purists.kin(f, v) : Faiths.human(VillagerHeritage.of(v))) {
				return v;
			}
		}
		for (ServerPlayer other : level.getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox().inflate(VOUCH_RANGE),
			p -> p != player && p.isAlive() && !p.isSpectator())) {
			if (purist ? Purists.kin(f, other) : Prejudice.degree(other) == 0) {
				return other;
			}
		}
		return null;
	}

	private static @Nullable PathfinderMob nearestGuard(ServerLevel level, ServerPlayer player, Faction f, double reach) {
		Worker w = Workers.near(level, player.getBoundingBox().inflate(reach),
				x -> x.isAlive() && x.factionId() == f.id() && x.role() == Folk.GUARD
					&& !Downed.isDowned(x.mob()) && !x.mob().isSleeping() && Approaches.free(x.mob()))
			.stream().min(Comparator.comparingDouble(x -> x.mob().distanceToSqr(player))).orElse(null);
		return w == null ? null : w.mob();
	}

	private static void escalate(MinecraftServer server, ServerLevel level, ServerPlayer player, HoldUp hold, long now) {
		RandomSource random = level.getRandom();
		if (hold.kind == Kind.SHAKEDOWN || hold.kind == Kind.STARVING) {
			Speech.say(level, hold.leader,
				Component.translatable("parley.jaymoskingdoms.highway.attack." + random.nextInt(LINES)), Speech.RED, SPEECH_RANGE);
			for (Mob m : hold.band) {
				if (m.isAlive() && !Downed.isDowned(m)) {
					m.setAggressive(true);
					Comrades.aim(m, player);
				}
			}
			return;
		}
		Faction f = Factions.get(server, hold.factionId);
		if (f == null || !(hold.leader instanceof PathfinderMob guard)) {
			return;
		}
		if (hold.kind == Kind.GATE) {
			shoveBack(level, player, guard, f);
			Reputation.change(player, f, -5);
			Speech.sayTo(level, guard, player,
				Component.translatable("parley.jaymoskingdoms.gate.shove." + random.nextInt(LINES)), Speech.RED);
		} else {
			Reputation.change(player, f, -8);
			// (wanted first: a charge only stands against someone the realm is after)
			Theft.arrest(player, level, f, Approaches.ARREST_TICKS);
			Busts.charge(player, f, "defiance");
			Rulers.charge(guard, player);
			Speech.sayTo(level, guard, player,
				Component.translatable("parley.jaymoskingdoms.patrol.arrest." + random.nextInt(LINES)), Speech.RED);
		}
	}

	private static void shoveBack(ServerLevel level, ServerPlayer player, PathfinderMob guard, Faction f) {
		Vec3 out = player.position().subtract(Vec3.atCenterOf(f.seat())).multiply(1.0, 0.0, 1.0);
		out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
		guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.push(out.x * SHOVE_FORCE, 0.28, out.z * SHOVE_FORCE);
		player.needsSync = true;
		player.syncVelocity = true;
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SHOVE_SLOW_TICKS, 1), guard);
		level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.8F, 0.9F);
	}
}
