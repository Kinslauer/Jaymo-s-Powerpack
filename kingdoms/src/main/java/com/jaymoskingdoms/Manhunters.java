package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Warrant-hunters and border mancatchers:
 * <ul>
 * <li><b>Roving bounty hunters:</b> when a player carries a serious price on their head in a nearby strict realm, an
 * armed MCA warrant-hunter pair tracks their road, hails them with a chance to surrender or buy a day's silence, and
 * shoulder-carries a downed fugitive back toward the realm's cells rather than leaving them dead in the dirt.</li>
 * <li><b>Opportunist mancatchers:</b> along barbarian, orc, goblin and pirate camp borders, two-hand catcher columns
 * seek out downed survivors lying beyond camp pickets, staunch bleeding cuts, rope or shoulder-carry them overland
 * toward camp, and offer a mid-march ransom, blade-slip or ally-ambush rescue window.</li>
 * </ul>
 */
final class Manhunters {
	public static final String BOUNTY_TAG = "jaymoskingdoms.warrant_hunter";
	public static final String CATCHER_TAG = "jaymoskingdoms.mancatcher";

	static final int SCAN_TICKS = 80, STEP_TICKS = 10;
	static final int MIN_BOUNTY_PRICE = 14;
	static final double REALM_HUNT_RANGE = 420.0, SPAWN_MIN = 30.0, SPAWN_MAX = 44.0;
	static final double HAIL_AT = Menus.REACH - 1.0, DELIVER_AT = 18.0;
	static final double CAMP_BORDER_MIN = 22.0, CAMP_BORDER_MAX = 230.0;
	static final long HUNT_COOLDOWN = 24000L * 2, BOUGHT_OFF_TICKS = 24000L * 4;
	static final long CATCHER_COOLDOWN = 20L * 60 * 8;
	static final long MAX_EXPEDITION_TICKS = 20L * 60 * 6;
	/** Struck, they fight on this long after the last blow either way (ticks) before going back to their prize. */
	static final long FRAY_TICKS = 20L * 12;
	/** A quarry further off than this has got away (blocks). */
	static final double LOSE_RANGE = 64.0;
	static final int MARCH_RANSOM_COINS = 6;
	static final int LINES = 3;

	/** On a player: no warrant-hunters come for them before this (game time): they were paid to lose the trail. Saved. */
	static final AttachmentType<Long> BOUGHT_OFF = AttachmentRegistry.create(JaymosKingdoms.id("hunters_bought_off"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** A pair with a prize to carry, and whoever they've had to put it down to fight. */
	private static final class Fray {
		@Nullable LivingEntity foe;
		long until;

		void start(LivingEntity foe, long now) {
			this.foe = foe;
			this.until = now + FRAY_TICKS;
		}
	}

	private enum Phase {
		APPROACH, HAILED, FIGHT, CARRYING, DONE
	}

	private static final class BountyHunt {
		final UUID quarry;
		final int courtId;
		final int price;
		final Mob lead;
		final @Nullable Mob partner;
		final long startedAt;
		final Fray fray = new Fray();
		Phase phase = Phase.APPROACH;
		long hailedAt;

		BountyHunt(UUID quarry, int courtId, int price, Mob lead, @Nullable Mob partner, long startedAt) {
			this.quarry = quarry;
			this.courtId = courtId;
			this.price = price;
			this.lead = lead;
			this.partner = partner;
			this.startedAt = startedAt;
		}
	}

	private static final class CatchMarch {
		final int campId;
		final Mob lead;
		final @Nullable Mob partner;
		final LivingEntity prize;
		final long startedAt;
		final Fray fray = new Fray();
		boolean carrying;
		boolean offeredBargain;
		long bargainAt;

		CatchMarch(int campId, Mob lead, @Nullable Mob partner, LivingEntity prize, long startedAt) {
			this.campId = campId;
			this.lead = lead;
			this.partner = partner;
			this.prize = prize;
			this.startedAt = startedAt;
		}
	}

	private static final Map<UUID, BountyHunt> HUNTS = new HashMap<>();
	private static final Map<UUID, Long> NEXT_HUNT = new HashMap<>();
	private static final List<CatchMarch> MARCHES = new ArrayList<>();
	private static final Map<UUID, Long> NEXT_CATCH = new HashMap<>();

	private Manhunters() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Manhunters::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			BountyHunt hunt = HUNTS.remove(handler.player.getUUID());
			if (hunt != null) {
				cleanupHunt(hunt);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HUNTS.clear();
			NEXT_HUNT.clear();
			MARCHES.clear();
			NEXT_CATCH.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (tick % 1200 == 0) {
			NEXT_CATCH.values().removeIf(until -> until <= now);
			NEXT_HUNT.values().removeIf(until -> until <= now);
		}
		if (tick % STEP_TICKS == 3) {
			if (!HUNTS.isEmpty()) {
				stepHunts(server, level, now);
			}
			if (!MARCHES.isEmpty()) {
				stepMarches(server, level, now);
			}
		}
		if (tick % SCAN_TICKS != 19) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isCreative() || player.isSpectator() || Busts.jailed(player)) {
				continue;
			}
			if (!Downed.isDowned(player) && !HUNTS.containsKey(player.getUUID())) {
				tryStartBountyHunt(server, level, player, now);
			}
			tryStartMancatchers(server, level, player, now);
		}
	}

	// ---- 4. Roving bounty hunters tracking & carrying in wanted players --------------------------------------------

	private static void tryStartBountyHunt(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		if (now < NEXT_HUNT.getOrDefault(player.getUUID(), 0L) || now < player.getAttachedOrElse(BOUGHT_OFF, 0L) || Menus.asking(player)) {
			return;
		}
		Bounties.Bounty bounty = Bounties.anyOn(server, player);
		if (bounty == null || bounty.price() < MIN_BOUNTY_PRICE || player.blockPosition().distSqr(bounty.last()) > 64.0 * 64.0) {
			return;
		}
		Faction court = Factions.get(server, bounty.court());
		if (court == null || court.fallen() || !regionalLawHunts(server, court)) {
			return;
		}
		if (player.distanceToSqr(Vec3.atCenterOf(court.seat())) > REALM_HUNT_RANGE * REALM_HUNT_RANGE
			|| player.distanceToSqr(Vec3.atCenterOf(court.seat())) < 36.0 * 36.0) {
			return;
		}
		BlockPos spawn = findApproachSpot(level, player.blockPosition(), bounty.last(), level.getRandom());
		if (spawn == null) {
			return;
		}
		String pair = FrontierCast.newSide();
		Mob lead = spawnHunter(level, spawn, BOUNTY_TAG, pair, true);
		if (lead == null) {
			return;
		}
		BlockPos side = Construction.standable(level, spawn.offset(2, 0, 1), 2);
		Mob partner = side != null ? spawnHunter(level, side, BOUNTY_TAG, pair, false) : null;
		HUNTS.put(player.getUUID(), new BountyHunt(player.getUUID(), court.id(), bounty.price(), lead, partner, now));
		NEXT_HUNT.put(player.getUUID(), now + HUNT_COOLDOWN);
	}

	private static boolean regionalLawHunts(MinecraftServer server, Faction court) {
		if (Purists.is(court)) {
			return true;
		}
		Tempers.Temper t = Tempers.of(court);
		if (t == Tempers.Temper.TYRANT || t == Tempers.Temper.PARANOID || t == Tempers.Temper.WARLORD) {
			return true;
		}
		GreatWars.Creed c = GreatWars.creed(server, court);
		return c == GreatWars.Creed.CROWN || c == GreatWars.Creed.COIN || c == GreatWars.Creed.FAITH || c == GreatWars.Creed.CONQUEST;
	}

	private static void stepHunts(MinecraftServer server, ServerLevel level, long now) {
		for (Iterator<BountyHunt> it = HUNTS.values().iterator(); it.hasNext();) {
			BountyHunt h = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(h.quarry);
			Faction court = Factions.get(server, h.courtId);
			if (player == null || player.level() != level || !player.isAlive() || court == null || court.fallen()
				|| Bounties.on(server, player, h.courtId) == null || !h.lead.isAlive() || Downed.isDowned(h.lead) || now - h.startedAt > MAX_EXPEDITION_TICKS) {
				cleanupHunt(h);
				it.remove();
				continue;
			}
			switch (h.phase) {
				case APPROACH -> {
					if (FrontierCast.struckBy(h.lead, player, 100) || FrontierCast.struckBy(h.partner, player, 100)) {
						startHunterFight(h, player);
						continue;
					}
					double d = h.lead.distanceTo(player);
					if (d > LOSE_RANGE) {
						cleanupHunt(h);
						it.remove();
						continue;
					}
					if (d > HAIL_AT) {
						h.lead.getNavigation().moveTo(player, 1.15);
						if (h.partner != null && h.partner.isAlive()) {
							h.partner.getNavigation().moveTo(player, 1.12);
						}
					} else if (!Menus.asking(player)) {
						hailBountyQuarry(server, level, player, court, h, now);
					}
				}
				case HAILED -> {
					h.lead.getLookControl().setLookAt(player, 30.0F, 30.0F);
					if (FrontierCast.struckBy(h.lead, player, 100) || FrontierCast.struckBy(h.partner, player, 100)
						|| now - h.hailedAt > 20L * 16 || !Menus.askedBy(player, h.lead) && now - h.hailedAt > 40L) {
						startHunterFight(h, player);
					}
				}
				case FIGHT -> {
					if (Downed.isDowned(player)) {
						if (fray(h.fray, h.lead, h.partner, player, now)) {
							// (a friend of theirs is still at it: nobody's lifted till that's settled)
							continue;
						}
						// Warrant-hunters want the fugitive alive: stop swinging, bind wounds, hoist onto shoulder.
						FrontierCast.letGo(h.lead);
						FrontierCast.letGo(h.partner);
						player.addTag(Downed.BANDAGED_TAG);
						if (h.lead.distanceToSqr(player) > 4.0) {
							h.lead.getNavigation().moveTo(player, 1.1);
						} else if (PowersCompat.npcLift(h.lead, player)) {
							h.phase = Phase.CARRYING;
							Speech.sayTo(level, h.lead, player,
								Component.translatable("manhunt.jaymoskingdoms.bounty.lifted." + level.getRandom().nextInt(LINES), court.name()),
								Speech.YELLOW);
						} else if (PowersCompat.isCarried(player)) {
							h.phase = Phase.DONE;
						}
					} else {
						if (h.lead.distanceTo(player) > LOSE_RANGE) {
							cleanupHunt(h);
							it.remove();
							continue;
						}
						FrontierCast.engage(h.lead, player);
						FrontierCast.engage(h.partner, player);
					}
				}
				case CARRYING -> {
					if (!Downed.isDowned(player) || !PowersCompat.isCarried(player)) {
						// Dropped because an ally hit the carrier or the player slipped free!
						PowersCompat.npcLetGo(h.lead);
						h.phase = Phase.FIGHT;
						continue;
					}
					if (fray(h.fray, h.lead, h.partner, player, now)) {
						PowersCompat.npcLetGo(h.lead);
						player.sendOverlayMessage(Component.translatable("manhunt.jaymoskingdoms.dropped").withStyle(ChatFormatting.GREEN));
						h.phase = Phase.FIGHT;
						continue;
					}
					FrontierCast.letGo(h.lead);
					marchToward(h.lead, court.seat(), 1.05);
					if (h.partner != null && h.partner.isAlive()) {
						h.partner.getNavigation().moveTo(h.lead, 1.05);
					}
					boolean nearSeat = h.lead.distanceToSqr(Vec3.atCenterOf(court.seat())) <= DELIVER_AT * DELIVER_AT;
					if (nearSeat) {
						PowersCompat.npcLetGo(h.lead);
						deliverToCells(server, level, player, court, h);
					}
				}
				case DONE -> {
					cleanupHunt(h);
					it.remove();
				}
			}
		}
	}

	private static void hailBountyQuarry(MinecraftServer server, ServerLevel level, ServerPlayer player, Faction court,
		BountyHunt h, long now) {
		h.phase = Phase.HAILED;
		h.hailedAt = now;
		h.lead.getNavigation().stop();
		long hushPrice = Money.worth(Math.max(5, h.price / 2));
		RandomSource random = level.getRandom();
		Component words = Component.translatable("manhunt.jaymoskingdoms.bounty.open." + random.nextInt(LINES), court.name());
		Menus.ask(player, h.lead, words, List.of(
			Menus.Choice.of(Component.translatable("manhunt.jaymoskingdoms.bounty.opt.yield"), p -> {
				Speech.sayTo(level, h.lead, p,
					Component.translatable("manhunt.jaymoskingdoms.bounty.yielded." + random.nextInt(LINES)), Speech.WHITE);
				deliverToCells(server, level, p, court, h);
			}),
			Menus.Choice.of(Component.translatable("manhunt.jaymoskingdoms.bounty.opt.bribe", Money.text(court, hushPrice)),
				Money.canPay(player, court, hushPrice), p -> {
					if (Money.charge(p, court, hushPrice)) {
						p.setAttached(BOUGHT_OFF, level.getGameTime() + BOUGHT_OFF_TICKS);
						Speech.sayTo(level, h.lead, p,
							Component.translatable("manhunt.jaymoskingdoms.bounty.bought." + random.nextInt(LINES)), Speech.YELLOW);
						h.phase = Phase.DONE;
					}
				}),
			Menus.Choice.of(Component.translatable("manhunt.jaymoskingdoms.bounty.opt.fight"), p -> startHunterFight(h, p))
		));
	}

	private static void startHunterFight(BountyHunt h, ServerPlayer player) {
		h.phase = Phase.FIGHT;
		if (h.lead.level() instanceof ServerLevel level) {
			Speech.say(level, h.lead,
				Component.translatable("manhunt.jaymoskingdoms.bounty.attack." + level.getRandom().nextInt(LINES)), Speech.RED, 18.0);
		}
		FrontierCast.engage(h.lead, player);
		FrontierCast.engage(h.partner, player);
	}

	/**
	 * A pair and whoever has come at them over {@code prize}: true while they're busy with that. It goes on till the other
	 * is down or gone, or no blow has fallen either way for {@link #FRAY_TICKS}.
	 */
	private static boolean fray(Fray fray, Mob lead, @Nullable Mob partner, LivingEntity prize, long now) {
		LivingEntity by = striker(lead, prize);
		if (by == null && partner != null && partner.isAlive()) {
			by = striker(partner, prize);
		}
		if (by != null) {
			fray.start(by, now);
		}
		if (fray.foe == null) {
			return false;
		}
		LivingEntity foe = fray.foe;
		if (FrontierCast.struckMob(foe, lead, 40) || partner != null && FrontierCast.struckMob(foe, partner, 40)) {
			fray.until = now + FRAY_TICKS;
		}
		if (now > fray.until || FrontierCast.over(lead, foe) || Downed.isDowned(foe)) {
			fray.foe = null;
			FrontierCast.letGo(lead);
			FrontierCast.letGo(partner);
			return false;
		}
		FrontierCast.engage(lead, foe);
		FrontierCast.engage(partner, foe);
		return true;
	}

	/** Whoever struck {@code mob} in the last two seconds, other than {@code prize}, if they're worth turning on. */
	private static @Nullable LivingEntity striker(Mob mob, LivingEntity prize) {
		LivingEntity by = mob.getLastHurtByMob();
		return by != null && by != prize && FrontierCast.struckBy(mob, by, 40) && !Downed.isDowned(by) && !FrontierCast.over(mob, by)
			&& !Comrades.side(by).equals(Comrades.side(mob)) ? by : null;
	}

	private static void deliverToCells(MinecraftServer server, ServerLevel level, ServerPlayer player, Faction court, BountyHunt h) {
		h.phase = Phase.DONE;
		if (!Bounties.broughtIn(level, player, court.id(), h.lead)) {
			return;
		}
		Busts.lockUp(level, player, court, level.getGameTime() + 24000L, Component.translatable("manhunt.jaymoskingdoms.bounty.charge"));
	}

	// ---- 5. Opportunist mancatchers & live road-capture marches ----------------------------------------------------

	private static void tryStartMancatchers(MinecraftServer server, ServerLevel level, ServerPlayer viewer, long now) {
		if (MARCHES.size() >= 3) {
			return;
		}
		Faction camp = nearestActiveCamp(server, viewer.blockPosition());
		if (camp == null) {
			return;
		}
		// Keep out of guarded town centres.
		Faction town = Factions.around(server, level, viewer.blockPosition(), Villages.VILLAGE_RADIUS);
		if (town != null && !town.fallen() && town.type() != FactionType.BARBARIAN) {
			return;
		}
		LivingEntity fallen = findDownedPrize(level, viewer, camp, now);
		if (fallen == null) {
			return;
		}
		BlockPos spawn = findApproachSpot(level, fallen.blockPosition(), camp.seat(), level.getRandom());
		if (spawn == null) {
			return;
		}
		String pair = FrontierCast.newSide();
		Mob lead = spawnHunter(level, spawn, CATCHER_TAG, pair, true);
		if (lead == null) {
			return;
		}
		BlockPos side = Construction.standable(level, spawn.offset(-2, 0, 1), 2);
		Mob partner = side != null ? spawnHunter(level, side, CATCHER_TAG, pair, false) : null;
		NEXT_CATCH.put(fallen.getUUID(), now + CATCHER_COOLDOWN);
		MARCHES.add(new CatchMarch(camp.id(), lead, partner, fallen, now));
	}

	private static @Nullable Faction nearestActiveCamp(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestD = CAMP_BORDER_MAX * CAMP_BORDER_MAX;
		for (Faction c : Factions.all(server, FactionType.BARBARIAN)) {
			if (c.fallen() || c.seat() == null || !(Camps.BARBARIAN.equals(Camps.kind(server, c.id()))
				|| Camps.orc(server, c.id()) || Camps.pirate(server, c.id()))) {
				continue;
			}
			double d = c.seat().distSqr(at);
			if (d >= CAMP_BORDER_MIN * CAMP_BORDER_MIN && d <= bestD) {
				bestD = d;
				best = c;
			}
		}
		return best;
	}

	private static @Nullable LivingEntity findDownedPrize(ServerLevel level, ServerPlayer viewer, Faction camp, long now) {
		if (!HUNTS.containsKey(viewer.getUUID()) && Downed.isDowned(viewer) && !PowersCompat.isCarried(viewer) && !StoryHard.shackled(viewer)
			&& now >= NEXT_CATCH.getOrDefault(viewer.getUUID(), 0L)
			&& MARCHES.stream().noneMatch(m -> m.prize == viewer)) {
			// Leave immediate camp melee to TakenAlive (16 blocks); catchers claim unattended road aftermath.
			boolean campBy = !level.getEntitiesOfClass(Mob.class, viewer.getBoundingBox().inflate(TakenAlive.NEAR), TakenAlive::taker).isEmpty();
			if (!campBy) {
				return viewer;
			}
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, viewer.getBoundingBox().inflate(28.0),
			v -> v.isAlive() && !v.isBaby() && Downed.isDowned(v) && !PowersCompat.isCarried(v) && !Captives.bound(v))) {
			if (now >= NEXT_CATCH.getOrDefault(v.getUUID(), 0L) && MARCHES.stream().noneMatch(m -> m.prize == v)) {
				return v;
			}
		}
		return null;
	}

	private static void stepMarches(MinecraftServer server, ServerLevel level, long now) {
		for (Iterator<CatchMarch> it = MARCHES.iterator(); it.hasNext();) {
			CatchMarch m = it.next();
			Faction camp = Factions.get(server, m.campId);
			if (camp == null || camp.fallen() || camp.seat() == null || !m.prize.isAlive()
				|| !m.lead.isAlive() || Downed.isDowned(m.lead) || now - m.startedAt > MAX_EXPEDITION_TICKS) {
				if (m.prize instanceof Villager v && !campValid(camp)) {
					Shackles.unchain(v);
				}
				cleanupMarch(m);
				it.remove();
				continue;
			}
			// If an ally or rescuer attacks the catcher column, drop the captive and fight back!
			if (fray(m.fray, m.lead, m.partner, m.prize, now)) {
				if (m.carrying) {
					PowersCompat.npcLetGo(m.lead);
					m.carrying = false;
					if (m.prize instanceof ServerPlayer sp) {
						sp.sendOverlayMessage(Component.translatable("manhunt.jaymoskingdoms.dropped").withStyle(ChatFormatting.GREEN));
					}
				}
				continue;
			}
			if (!m.carrying) {
				if (!Downed.isDowned(m.prize) || PowersCompat.isCarried(m.prize)) {
					// Prize stood back up before they reached them; catchers move off.
					cleanupMarch(m);
					it.remove();
					continue;
				}
				if (m.lead.distanceToSqr(m.prize) > 4.0) {
					m.lead.getNavigation().moveTo(m.prize, 1.12);
					if (m.partner != null && m.partner.isAlive()) {
						m.partner.getNavigation().moveTo(m.prize, 1.08);
					}
					continue;
				}
				// Staunch bleeding so the captive survives the march, then hoist onto shoulder!
				m.prize.addTag(Downed.BANDAGED_TAG);
				m.lead.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, m.prize.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.HOSTILE, 0.85F, 0.75F);
				Speech.say(level, m.lead,
					Component.translatable("manhunt.jaymoskingdoms.catcher.claim." + level.getRandom().nextInt(LINES)), Speech.YELLOW, 18.0);
				if (PowersCompat.npcLift(m.lead, m.prize)) {
					m.carrying = true;
					m.bargainAt = now + 20L * 8;
				} else {
					cleanupMarch(m);
					it.remove();
				}
				continue;
			}
			if (!PowersCompat.isCarried(m.prize) || !Downed.isDowned(m.prize)) {
				PowersCompat.npcLetGo(m.lead);
				cleanupMarch(m);
				it.remove();
				continue;
			}
			FrontierCast.letGo(m.lead);
			marchToward(m.lead, camp.seat(), 1.02);
			if (m.partner != null && m.partner.isAlive()) {
				m.partner.getNavigation().moveTo(m.lead, 1.02);
			}
			if (!m.offeredBargain && now >= m.bargainAt) {
				ServerPlayer negotiator = m.prize instanceof ServerPlayer sp ? sp
					: level.getNearestPlayer(m.lead.getX(), m.lead.getY(), m.lead.getZ(), Menus.REACH - 1.0, false) instanceof ServerPlayer near ? near : null;
				if (negotiator != null && !Menus.asking(negotiator)) {
					offerMarchBargain(level, camp, m, negotiator);
				}
			}
			if (m.lead.distanceToSqr(Vec3.atCenterOf(camp.seat())) <= DELIVER_AT * DELIVER_AT) {
				PowersCompat.npcLetGo(m.lead);
				finishCampCapture(level, camp, m);
				cleanupMarch(m);
				it.remove();
			}
		}
	}

	private static boolean campValid(@Nullable Faction camp) {
		return camp != null && !camp.fallen();
	}

	private static void offerMarchBargain(ServerLevel level, Faction camp, CatchMarch m, ServerPlayer negotiator) {
		m.offeredBargain = true;
		long ransom = Money.worth(MARCH_RANSOM_COINS);
		boolean self = negotiator == m.prize;
		boolean hasBlade = carriesHiddenCutter(negotiator);
		RandomSource random = level.getRandom();
		Component words = Component.translatable(
			"manhunt.jaymoskingdoms.catcher." + (self ? "march_self" : "march_ally") + "." + random.nextInt(LINES),
			Money.text(negotiator, ransom));
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("manhunt.jaymoskingdoms.catcher.opt.ransom", Money.text(negotiator, ransom)),
			Money.canPay(negotiator, ransom), p -> {
				if (m.carrying && MARCHES.contains(m) && Money.charge(p, ransom)) {
					PowersCompat.npcLetGo(m.lead);
					m.prize.addTag("jaymospowers_revive");
					Speech.sayTo(level, m.lead, p,
						Component.translatable("manhunt.jaymoskingdoms.catcher.released." + random.nextInt(LINES)), Speech.YELLOW);
					cleanupMarch(m);
					MARCHES.remove(m);
				}
			}));
		if (self && hasBlade) {
			choices.add(Menus.Choice.of(Component.translatable("manhunt.jaymoskingdoms.catcher.opt.cut_free"), p -> {
				if (!m.carrying || !MARCHES.contains(m) || !carriesHiddenCutter(p)) return;
				if (level.getRandom().nextFloat() < 0.65F) {
					PowersCompat.npcLetGo(m.lead);
					p.addTag("jaymospowers_revive");
					m.carrying = false;
					level.playSound(null, p.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.8F, 1.2F);
					Speech.say(level, m.lead,
						Component.translatable("manhunt.jaymoskingdoms.catcher.slipped." + random.nextInt(LINES)), Speech.RED, 18.0);
					cleanupMarch(m);
					MARCHES.remove(m);
				} else {
					Speech.sayTo(level, m.lead, p,
						Component.translatable("manhunt.jaymoskingdoms.catcher.caught_cut." + random.nextInt(LINES)), Speech.RED);
				}
			}));
		}
		choices.add(Menus.Choice.of(Component.translatable(self ? "manhunt.jaymoskingdoms.catcher.opt.endure" : "manhunt.jaymoskingdoms.catcher.opt.ambush"), p -> {
			if (!self && MARCHES.contains(m)) {
				// they leave the prize lying till this is settled (fray)
				PowersCompat.npcLetGo(m.lead);
				m.carrying = false;
				m.fray.start(p, level.getGameTime());
				FrontierCast.engage(m.lead, p);
				FrontierCast.engage(m.partner, p);
			}
		}));
		Menus.ask(negotiator, m.lead, words, choices);
	}

	private static boolean carriesHiddenCutter(ServerPlayer player) {
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (!s.isEmpty() && (s.is(Items.SHEARS) || s.is(Items.FLINT) || s.is(ItemTags.SWORDS))) {
				return true;
			}
		}
		return false;
	}

	private static void finishCampCapture(ServerLevel level, Faction camp, CatchMarch m) {
		if (m.prize instanceof ServerPlayer player) {
			var at = Captors.take(player, m.lead);
			if (at != null) {
				ServerLevel dest = level.getServer().getLevel(at.dimension());
				if (dest != null) {
					Vec3 spot = Vec3.atBottomCenterOf(at.pos());
					player.teleportTo(dest, spot.x, spot.y, spot.z, java.util.Set.of(), player.getYRot(), 0.0F, true);
					CaptiveCare.tendTaken(player, "captured");
				}
			}
		} else if (m.prize instanceof Villager v) {
			Faction home = Captives.nearestSettlement(level.getServer(), v.blockPosition());
			Vec3 spot = Vec3.atBottomCenterOf(camp.seat());
			v.teleportTo(level, spot.x, spot.y + 1.0, spot.z, java.util.Set.of(), v.getYRot(), 0.0F, true);
			v.addTag("jaymospowers_revive");
			if (home != null) {
				Captives.hold(level, v, home);
				Captives.chainHere(level, v);
			}
		}
	}

	// ---- shared helpers --------------------------------------------------------------------------------------------

	private static @Nullable BlockPos findApproachSpot(ServerLevel level, BlockPos near, BlockPos fromSeat, RandomSource random) {
		Vec3 dir = Vec3.atCenterOf(fromSeat).subtract(Vec3.atCenterOf(near)).multiply(1.0, 0.0, 1.0);
		dir = dir.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : dir.normalize();
		for (int attempt = 0; attempt < 6; attempt++) {
			double dist = SPAWN_MIN + random.nextDouble() * (SPAWN_MAX - SPAWN_MIN);
			double angle = Math.atan2(dir.z, dir.x) + (random.nextDouble() - 0.5) * 1.1;
			int x = near.getX() + (int)Math.round(Math.cos(angle) * dist);
			int z = near.getZ() + (int)Math.round(Math.sin(angle) * dist);
			BlockPos col = new BlockPos(x, near.getY(), z);
			if (!level.isPositionEntityTicking(col)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col);
			BlockPos stand = Construction.standable(level, top, 3);
			if (stand != null) {
				return stand;
			}
		}
		return null;
	}

	private static @Nullable Mob spawnHunter(ServerLevel level, BlockPos at, String tag, String side, boolean leader) {
		VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value();
		Villager made = McaCompat.visitor(level, Vec3.atBottomCenterOf(at), job, false);
		if (!(made instanceof VillagerEntityMCA v)) {
			return null;
		}
		FrontierCast.ready(v, side, MAX_EXPEDITION_TICKS + 20L * 60, true);
		v.addTag(tag);
		v.addTag("jaymospowers_downable");
		AttributeInstance hp = v.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) {
			hp.setBaseValue(leader ? 34.0 : 28.0);
			v.setHealth(v.getMaxHealth());
		}
		AttributeInstance dmg = v.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null) {
			dmg.setBaseValue(leader ? 5.5 : 4.5);
		}
		FrontierCast.arm(v, EquipmentSlot.MAINHAND, new ItemStack(leader ? Items.IRON_SWORD : Items.IRON_AXE));
		FrontierCast.arm(v, EquipmentSlot.CHEST, new ItemStack(tag.equals(BOUNTY_TAG) ? Items.CHAINMAIL_CHESTPLATE : Items.LEATHER_CHESTPLATE));
		FrontierCast.arm(v, EquipmentSlot.LEGS, new ItemStack(Items.LEATHER_LEGGINGS));
		FrontierCast.arm(v, EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
		if (tag.equals(CATCHER_TAG)) {
			FrontierCast.arm(v, EquipmentSlot.HEAD, new ItemStack(Bandits.BANDANA != null ? Bandits.BANDANA : Items.LEATHER_HELMET));
		}
		return v;
	}

	static void marchToward(Mob carrier, BlockPos goal, double speed) {
		Vec3 from = carrier.position();
		Vec3 to = Vec3.atBottomCenterOf(goal);
		Vec3 step = to.subtract(from);
		if (step.lengthSqr() > 20.0 * 20.0) {
			step = step.normalize().scale(18.0);
			BlockPos hop = BlockPos.containing(from.add(step));
			if (carrier.level().isLoaded(hop)) {
				hop = carrier.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hop);
				carrier.getNavigation().moveTo(hop.getX() + 0.5, hop.getY(), hop.getZ() + 0.5, speed);
			}
			return;
		}
		carrier.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, speed);
	}

	private static void cleanupHunt(BountyHunt h) {
		FrontierCast.leave(h.lead);
		FrontierCast.leave(h.partner);
	}

	private static void cleanupMarch(CatchMarch m) {
		FrontierCast.leave(m.lead);
		FrontierCast.leave(m.partner);
	}
}
