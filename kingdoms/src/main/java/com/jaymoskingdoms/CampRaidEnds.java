package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Yielding;
import com.jaymoskingdoms.player.skills.BruteSkills;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's camp raid picks (2026-12-25), the camp's side of the fight and what comes of winning it ({@link CampRaids} drives
 * the raid; this is what it calls):
 * <ul>
 * <li><b>c2 Captives rise</b> ({@link #rise}): when the fight starts, those held there who trust the leader as much as
 * they'd need to make a scene ({@link PrisonTalk#plotting}) are off their chains. The bold among them (brave, hotheaded,
 * proud) pick up what they can and fight beside the raid ({@link CallToArms#raise}); the rest run for it, following the
 * leader home as any freed captive does. The others stay down and wait to be freed.</li>
 * <li><b>c3 The chief kneels</b> ({@link #mayKneel}): the chief fights; once most of the band is down he may kneel (by his
 * temper's calm, {@link HolsterCalm#calming}). The camp breaks round him, and the leader chooses, talking to him
 * ({@link #CHIEF_KIND}): the realm's cells for a hearing (the raid's captain walks him back to the gate, and he's held there,
 * {@link Hearings#holdCrook}), execute him ({@link BruteSkills#execute}, so his Captured Plans are drawn as when any chief
 * falls), or let him go (he walks off, and is gone once nobody sees him). No word in {@link #KNEEL_WAIT}: the captain takes
 * him to the cells. A captain who falls frees his toll ground as he always did ({@link CaptainGround}).</li>
 * <li><b>a1 Won</b> ({@link #won}): every captive freed (they follow the leader home, with their families' thanks, as any
 * rescue); the camp's stores split, half carried back by the raid to the realm's stores at its gate and a quarter to the
 * leader; the chest key and whatever the chief wears handed to the leader if he's taken alive (fallen, it's on his body as
 * always); and the camp cleared ({@link Camps#clearCamp}: its people scatter, the rest of its stores to the leader's own
 * realm, its tents rot), so a new one has to rise elsewhere.</li>
 * </ul>
 */
final class CampRaidEnds {
	static final String CHIEF_KIND = "camp_raid_chief";
	static final String CHIEF_KEY = "talk_thread.jaymoskingdoms.camp_raid_chief.";
	static final String KEY = CampRaids.KEY;
	/** The chief kneels at most once a raid, and only with this share of the band he started with still standing, or fewer. */
	static final float KNEEL_SHARE = 0.5F;
	/** On top of his temper's calm, his odds of kneeling, and the most they get. */
	static final float KNEEL_EXTRA = 0.35F, KNEEL_MOST = 0.9F;
	/** How long the leader has to say (ticks) before the captain takes him to the cells; how far a let-go chief is gone. */
	static final long KNEEL_WAIT = 2400L;
	static final double GONE_RANGE = 48.0;
	/** The realm's half and the leader's quarter of the camp's stores. */
	static final int REALM_PART = 2, LEADER_PART = 4;
	/** The crime he's heard for, and how bad it is. */
	static final String CRIME = "kidnap";
	/** (a2) Standing won with the realm; standing at least, as a sworn member (at least the next rank's); days the town talks. */
	static final int REP_WON = 100, RANK_STANDING = 50, TALK_DAYS = 3;
	static final int NOTORIETY = 3;
	static final int LINES = 3;

	/** A chief on his knees: who he knelt to, the raid's realm and captain, when. */
	private record Kneel(UUID leader, int realm, @Nullable UUID captain, BlockPos gate, long since) {
	}

	/** Kneeling chiefs; chiefs let go (walking off till unseen); chiefs being walked to the cells (by their raid's captain). */
	private static final Map<Mob, Kneel> KNEELING = new HashMap<>();
	private static final Map<Mob, BlockPos> LET_GO = new HashMap<>();
	private static final Map<Mob, Kneel> LED = new HashMap<>();

	private CampRaidEnds() {
	}

	static void register() {
		TalkThreads.script(CHIEF_KIND, new ChiefScript());
		ServerTickEvents.END_SERVER_TICK.register(CampRaidEnds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KNEELING.clear();
			LET_GO.clear();
			LED.clear();
		});
	}

	/** {@code mob} is a chief on his knees, or being led off: the raid leaves him be. */
	static boolean spared(LivingEntity mob) {
		return mob instanceof Mob m && (KNEELING.containsKey(m) || LED.containsKey(m) || LET_GO.containsKey(m));
	}

	// ---- c2: the captives rise --------------------------------------------------------------------------------------

	/** (c2) The fight's started: those who trust {@code leader} enough are off their chains, to fight or run. */
	static void rise(ServerLevel level, CampRaids.Raid r, @Nullable ServerPlayer leader, List<Villager> captives) {
		if (leader == null) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction realm = Factions.get(server, r.realm);
		for (Villager v : captives) {
			Temperaments.Temperament t = Temperaments.of(v);
			if (PrisonTalk.trust(v, leader, 0) < PrisonTalk.plotting(t).stir()) {
				continue;
			}
			Captives.Captive c = v.getAttached(Captives.CAPTIVE);
			Faction home = c == null ? null : Factions.get(server, c.home());
			Captives.free(level, leader, v);
			boolean bold = t == Temperaments.Temperament.BRAVE || t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.PROUD;
			Faction town = home != null && !home.fallen() ? home : realm;
			if (bold && town != null && realm != null && CallToArms.raise(level, v, leader, town, realm, r.center)) {
				r.called.add(v.getUUID());
				Speech.say(level, v, Component.translatable(KEY + "rise.fight." + v.getRandom().nextInt(LINES)), Speech.RED, CampRaids.CAMP_REACH);
			} else {
				Speech.say(level, v, Component.translatable(KEY + "rise.run." + v.getRandom().nextInt(LINES)), Speech.YELLOW, CampRaids.CAMP_REACH);
			}
		}
	}

	// ---- c3: the chief kneels ---------------------------------------------------------------------------------------

	/**
	 * (c3) Most of the band down ({@code up} of the {@code start} the fight began with still standing): the chief may kneel,
	 * once. Whether he did.
	 */
	static boolean mayKneel(ServerLevel level, CampRaids.Raid r, @Nullable ServerPlayer leader, int up, int start) {
		if (r.kneelRolled || leader == null || start < 2 || up > Math.max(1, (int)(start * KNEEL_SHARE))) {
			return false;
		}
		Faction camp = Factions.get(level.getServer(), r.camp);
		Mob chief = camp == null ? null : CampLoot.chief(level, camp);
		if (chief == null || Downed.isDowned(chief) || Captives.bound(chief) || Vec3.atCenterOf(r.center).distanceTo(chief.position()) > CampRaids.CAMP_REACH) {
			return false;
		}
		r.kneelRolled = true;
		float chance = Math.min(KNEEL_MOST, HolsterCalm.calming(Temperaments.of(chief)) + KNEEL_EXTRA);
		if (level.getRandom().nextFloat() >= chance) {
			return false;
		}
		KNEELING.put(chief, new Kneel(leader.getUUID(), r.realm, r.captain, r.gate, level.getGameTime()));
		r.kneeler = chief.getUUID();
		hold(chief, leader);
		Speech.say(level, chief, Dialects.trShared(chief, KEY + "kneel." + level.getRandom().nextInt(LINES)), Speech.YELLOW, CampRaids.CAMP_REACH);
		if (r.captain != null && level.getEntity(r.captain) instanceof Mob captain) {
			Speech.urgent(level, captain, Component.translatable(KEY + "kneel.yours." + level.getRandom().nextInt(LINES)), Speech.GOLD,
				CampRaids.CAMP_REACH * 2, CutTalks.Cause.ALARM);
		}
		TalkThreads.Thread t = TalkThreads.start(CHIEF_KIND, chief, leader, CampRaids.PLAN_WEIGHT);
		if (t != null) {
			t.data.put("line", chief.getRandom().nextInt(LINES));
		}
		// (his gear: the chest key, and what he wears, a good part of it taken off those he held)
		give(level, leader, CampLoot.liftKey(chief));
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack worn = chief.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				chief.setItemSlot(slot, ItemStack.EMPTY);
				give(level, leader, worn);
			}
		}
		JaymosKingdoms.LOGGER.info("The chief of camp {} kneels to {}", r.camp, leader.getScoreboardName());
		return true;
	}

	/** On his knees: still, not fighting, looking at the one he knelt to. */
	private static void hold(Mob chief, @Nullable LivingEntity to) {
		chief.setTarget(null);
		chief.setAggressive(false);
		chief.stopUsingItem();
		chief.getNavigation().stop();
		chief.setDeltaMovement(0.0, Math.min(0.0, chief.getDeltaMovement().y), 0.0);
		if (chief.getPose() != Pose.CROUCHING) {
			chief.setPose(Pose.CROUCHING);
		}
		if (to != null) {
			chief.getLookControl().setLookAt(to);
		}
	}

	private static void getUp(Mob chief) {
		if (chief.getPose() == Pose.CROUCHING) {
			chief.setPose(Pose.STANDING);
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0 || KNEELING.isEmpty() && LET_GO.isEmpty() && LED.isEmpty()) {
			return;
		}
		long now = Factions.level(server).getGameTime();
		for (Map.Entry<Mob, Kneel> e : List.copyOf(KNEELING.entrySet())) {
			Mob chief = e.getKey();
			Kneel k = e.getValue();
			if (!chief.isAlive() || chief.isRemoved() || !(chief.level() instanceof ServerLevel level)) {
				KNEELING.remove(chief);
				continue;
			}
			ServerPlayer leader = server.getPlayerList().getPlayer(k.leader());
			hold(chief, leader);
			if (now - k.since() > KNEEL_WAIT) {
				// (no word: the captain takes him to the cells)
				cells(level, chief, k);
			}
		}
		for (Map.Entry<Mob, BlockPos> e : List.copyOf(LET_GO.entrySet())) {
			Mob chief = e.getKey();
			if (!chief.isAlive() || chief.isRemoved()) {
				LET_GO.remove(chief);
				continue;
			}
			if (chief instanceof PathfinderMob p && (p.getNavigation().isDone() || p.tickCount % 40 == 0)) {
				Vec3 away = chief.position().subtract(Vec3.atCenterOf(e.getValue())).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
				Vec3 to = chief.position().add(away.scale(16.0));
				p.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
			}
			if (chief.level().getNearestPlayer(chief.getX(), chief.getY(), chief.getZ(), GONE_RANGE, false) == null) {
				LET_GO.remove(chief);
				McaCompat.vanish(chief);
			}
		}
		for (Map.Entry<Mob, Kneel> e : List.copyOf(LED.entrySet())) {
			Mob chief = e.getKey();
			Kneel k = e.getValue();
			if (!chief.isAlive() || chief.isRemoved() || !(chief.level() instanceof ServerLevel level) || !(chief instanceof PathfinderMob p)) {
				LED.remove(chief);
				continue;
			}
			chief.setTarget(null);
			chief.setAggressive(false);
			Mob captain = k.captain() != null && level.getEntity(k.captain()) instanceof Mob c && c.isAlive() ? c : null;
			boolean there = Vec3.atCenterOf(k.gate()).distanceTo(chief.position()) < CampRaids.GATHERED * 2;
			boolean unseen = level.getNearestPlayer(chief.getX(), chief.getY(), chief.getZ(), GONE_RANGE, false) == null;
			if (captain == null || there || unseen || now - k.since() > KNEEL_WAIT + CampRaids.HOME_TICKS) {
				LED.remove(chief);
				lockUp(level, p, k);
				continue;
			}
			if (p.getNavigation().isDone() || p.tickCount % 40 == 0) {
				// (at the captain's heels, back to the gate)
				p.getNavigation().moveTo(captain, chief.distanceTo(captain) > 4.0 ? 1.0 : 0.6);
			}
		}
	}

	/** (c3, the cells) The captain walks him back to the gate (with none about, he's held at once). */
	private static void cells(ServerLevel level, Mob chief, Kneel k) {
		KNEELING.remove(chief);
		getUp(chief);
		if (!(chief instanceof PathfinderMob p)) {
			return;
		}
		if (k.captain() != null && level.getEntity(k.captain()) instanceof Mob captain && captain.isAlive()) {
			LED.put(chief, new Kneel(k.leader(), k.realm(), k.captain(), k.gate(), level.getGameTime()));
			Speech.say(level, captain, Component.translatable(KEY + "cells.walk." + level.getRandom().nextInt(LINES)), Speech.GOLD, CampRaids.CAMP_REACH);
		} else {
			lockUp(level, p, k);
		}
	}

	private static void lockUp(ServerLevel level, PathfinderMob chief, Kneel k) {
		Faction realm = Factions.get(level.getServer(), k.realm());
		if (realm == null || realm.fallen()) {
			McaCompat.vanish(chief);
			return;
		}
		Hearings.holdCrook(level, chief, realm, CRIME, NOTORIETY, k.leader(), null);
		JaymosKingdoms.LOGGER.info("A camp's chief is held in {}'s cells for a hearing", realm.name());
	}

	/** (c3, execute) By the leader's own hand: as any chief falls, his plans are drawn ({@link Camps#chiefSlain}). */
	private static void execute(ServerPlayer leader, Mob chief) {
		KNEELING.remove(chief);
		getUp(chief);
		BruteSkills.execute(leader.level(), leader, chief);
	}

	/** (c3, let him go) Up, and off away from his old camp till nobody sees him. */
	private static void letGo(ServerPlayer leader, Mob chief, BlockPos camp) {
		KNEELING.remove(chief);
		getUp(chief);
		LET_GO.put(chief, camp);
		Karma.light(leader, Yielding.SPARED_LIGHT, "spared");
	}

	/** The leader's talk with the chief on his knees. */
	private static final class ChiefScript implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			if (!(t.who instanceof Mob chief) || !KNEELING.containsKey(chief) || !"start".equals(t.step)) {
				return null;
			}
			int n = t.<Integer>get("line") == null ? 0 : t.<Integer>get("line");
			BlockPos camp = chief.blockPosition();
			return TalkThreads.Step.of(Dialects.trShared(chief, CHIEF_KEY + "start." + n, Recollections.nameTo(player, chief)),
				TalkThreads.Answer.of(CHIEF_KEY + "a.cells", x -> {
					Kneel k = KNEELING.get(chief);
					x.end(Dialects.trShared(chief, CHIEF_KEY + "cells." + n));
					if (k != null) {
						cells(player.level(), chief, k);
					}
				}),
				TalkThreads.Answer.of(CHIEF_KEY + "a.execute", x -> {
					x.end(Dialects.trShared(chief, CHIEF_KEY + "execute." + n));
					if (KNEELING.containsKey(chief)) {
						execute(player, chief);
					}
				}),
				TalkThreads.Answer.of(CHIEF_KEY + "a.let_go", x -> {
					x.end(Dialects.trShared(chief, CHIEF_KEY + "let_go." + n));
					if (KNEELING.containsKey(chief)) {
						letGo(player, chief, camp);
					}
				}));
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}
	}

	// ---- a1: won ----------------------------------------------------------------------------------------------------

	/**
	 * (a1) The camp's stores split: half taken up by the raid to carry back to the realm ({@code r.haul}), a quarter to the
	 * leader; the rest is left for {@link Camps#clearCamp}. Done before the camp is cleared (and before a fallen chief's camp
	 * is, {@link Camps#chiefSlain}).
	 */
	static void split(ServerLevel level, CampRaids.Raid r, @Nullable ServerPlayer leader) {
		if (r.split) {
			return;
		}
		r.split = true;
		Faction camp = Factions.get(level.getServer(), r.camp);
		if (camp == null || camp.fallen() || !Storage.loaded(level, camp)) {
			return;
		}
		for (ItemStack stack : Storage.contents(level, camp)) {
			int n = stack.getCount();
			int realm = n / REALM_PART, yours = leader == null ? 0 : n / LEADER_PART;
			if (realm > 0) {
				ItemStack got = Storage.take(level, camp, x -> ItemStack.isSameItemSameComponents(x, stack), realm);
				if (!got.isEmpty()) {
					r.haul.add(got);
				}
			}
			if (yours > 0) {
				give(level, leader, Storage.take(level, camp, x -> ItemStack.isSameItemSameComponents(x, stack), yours));
			}
		}
	}

	/** (a1) Won: the stores split, and the camp cleared round whoever's at it (its chief, kneeling or not, else the leader or captain). */
	static void won(ServerLevel level, CampRaids.Raid r, @Nullable ServerPlayer leader, @Nullable LivingEntity at) {
		split(level, r, leader);
		Faction camp = Factions.get(level.getServer(), r.camp);
		if (camp == null || camp.fallen()) {
			return;
		}
		Mob chief = CampLoot.chief(level, camp);
		LivingEntity round = chief != null ? chief : leader != null ? leader : at;
		if (round != null) {
			Camps.clearCamp(level, round, camp.id(), leader);
		}
	}

	/**
	 * (a2) Won with {@code leader} at its head: a big rise in standing with the realm (on top of every town's thanks for a
	 * camp cleared, {@link Camps#clearCamp}), a step up its ranks if they're sworn to it, and the town talks of it for days.
	 * The families of those freed thank them as any rescue's do when they're brought home ({@link Captives}).
	 */
	static void thanks(ServerLevel level, CampRaids.Raid r, ServerPlayer leader) {
		MinecraftServer server = level.getServer();
		Faction realm = Factions.get(server, r.realm);
		Faction camp = Factions.get(server, r.camp);
		if (realm == null || realm.fallen()) {
			return;
		}
		Reputation.change(leader, realm, REP_WON);
		Faction.Member m = realm.member(leader.getUUID());
		if (m != null) {
			Rank now = Rank.forStanding(m.standing());
			int next = now.ordinal() + 1 < Rank.values().length ? Rank.values()[now.ordinal() + 1].standing : m.standing();
			KingdomEvents.standing(server, leader, realm, Math.max(m.standing() + RANK_STANDING, next));
		}
		talk(server, realm, leader, camp, "won");
	}

	/** (a2, a3) The town talks of it, a new pair of lines each of the next few days. */
	static void talk(MinecraftServer server, Faction realm, @Nullable ServerPlayer leader, @Nullable Faction camp, String how) {
		Component who = leader == null ? Component.translatable("message.jaymoskingdoms.someone") : CharacterNames.nameOf(leader);
		String place = camp == null ? "" : camp.name();
		for (int day = 0; day < TALK_DAYS; day++) {
			String key = "talk.jaymoskingdoms.camp_raid." + how + "." + day;
			Overheard.gossip(server, realm.id(), List.of(Component.translatable(key, who, place), Component.translatable(key + ".reply", who, place)), day);
		}
	}

	/** (a1) The raid's back at its gate: the realm's half of the camp's stores into its stores (what won't go in, left at the gate). */
	static void deliver(ServerLevel level, CampRaids.Raid r) {
		if (r.haul.isEmpty()) {
			return;
		}
		Faction realm = Factions.get(level.getServer(), r.realm);
		for (ItemStack stack : List.copyOf(r.haul)) {
			ItemStack left = realm != null && !realm.fallen() && Storage.loaded(level, realm) ? Storage.put(level, realm, stack) : stack;
			if (!left.isEmpty()) {
				Vec3 at = Vec3.atCenterOf(r.gate);
				net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y + 0.5, at.z, left);
				level.addFreshEntity(drop);
			}
		}
		r.haul.clear();
		level.playSound(null, r.gate, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 1.0F, 0.8F);
	}

	private static void give(ServerLevel level, @Nullable ServerPlayer player, ItemStack stack) {
		if (player == null || stack.isEmpty()) {
			return;
		}
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}
}
