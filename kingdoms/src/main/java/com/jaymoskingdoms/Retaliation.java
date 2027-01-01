package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.undead.Unlit;
import com.jaymoskingdoms.night.vampires.VampirePlayers;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.player.faith.CordonMen;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;
import com.jaymoskingdoms.money.Coinage;
import com.jaymoskingdoms.money.Money;

/**
 * (0.7.121) Villagers fight back, our own take on the idea of the Villager Retaliation mod (which is all rights reserved:
 * nothing of its code is used). Strike a grown villager or one of a settlement's civilians and they square up and hit
 * back with their fists; whoever of their people sees it ({@link Theft#witnesses}) joins in, up to {@link #ASSIST_MOST}.
 * Seen, it's an assault, a light crime ({@link Theft.Crime#ASSAULT}). A brawler who gets badly hurt runs off; the rest
 * leave you be once you've stopped hitting them for {@link #COOL_TICKS}, or once you're down.
 * <p>
 * Someone who fears you (reputation at or under {@link #FEARED}, or an outlaw there) runs instead of fighting, and so do
 * those who see it. Coins (or a purse) in hand, use a brawler to pay them off ({@link #price}): that one stops, and paying the
 * one you first struck ends the whole fight. It doesn't make them forget it ({@link Recollections}), and those who
 * think you no better than an enemy ({@link Reputation#HOSTILE} or worse) won't take your coin.
 */
public final class Retaliation {
	/** At or under this reputation they're afraid of you: they run rather than fight. */
	static final int FEARED = -600;
	/**
	 * Andy (2026-12-02): "if hostile they should stay hostile, until defeated, disarmed or if they are unable to get to you".
	 * A scrap they started ({@link #pickFight}, {@link #provoked}) doesn't cool off with time: it ends once none of them has
	 * been able to get at you (within twice their reach) for this long.
	 */
	static final long UNREACHED_TICKS = 20L * 15;
	/** Most of the onlookers who join in. */
	static final int ASSIST_MOST = 5;
	/** How long their anger lasts after your last blow on one of them. */
	static final long COOL_TICKS = 20L * 30;
	/**
	 * They give up on you this far off (Andy's busy-fighting pick f1, 2026-12-08: "more than 16 blocks off, or out of sight for
	 * 10 s, and go back to their day"; was 32), or once they've lost sight of you this long (ticks).
	 */
	static final double GIVE_UP = 16.0;
	static final long UNSEEN_TICKS = 20L * 10;
	/** A punch: its reach, damage, how often one brawler may throw one, and how often the crowd may land one. */
	static final double REACH = 2.0;
	static final float DAMAGE = 1.0F;
	static final int PUNCH_TICKS = 25, CROWD_TICKS = 10;
	/** Walking at you: a villager's speed (brain), a civilian's (navigation). */
	static final float VILLAGER_SPEED = 0.75F;
	static final double FOLK_SPEED = 1.15;
	/** A brawler under this share of their health runs off. */
	static final float FLEE_SHARE = 0.3F;
	/** (0.7.498) Paying one off: emeralds' worth in coin to start with, more for each blow you've landed in the fight, and never more than this. */
	static final int PRICE_BASE = 3, PRICE_PER_BLOW = 3, PRICE_MOST = 32;
	/** Lines for squaring up, running, being paid off and refusing the coin. */
	static final int LINES = 3;
	static final int EVERY = 5;
	static final double SPEECH_RANGE = 16.0;

	/** The people after one player: whom they first struck, when they last struck one of them, and how often. */
	private static final class Brawl {
		final @Nullable Faction faction;
		final UUID first;
		long lastBlow;
		int blows;
		long nextPunch;
		/** (gb-customs) a northern duel: one on one, and no crime. */
		boolean duel;
		boolean settled;
		/** (Hails) they threw the first punch over words: one on one, and no crime of the player's. */
		boolean provoked;
		/** They started it (a hothead's scrap, a fight picked over words): it lasts till they're beaten or can't get at you. */
		boolean theirs;
		/** When one of them was last close enough to hit you (or set on you with their own arms). */
		long lastContact;
		/** Brawler → when they may next punch. */
		final Map<UUID, Long> brawlers = new HashMap<>();
		/** Brawler → when they last had sight of you (busy-fighting pick f1). */
		final Map<UUID, Long> seen = new HashMap<>();

		Brawl(@Nullable Faction faction, UUID first, long now) {
			this.faction = faction;
			this.first = first;
			this.lastBlow = now;
			this.lastContact = now;
		}
	}

	/** Player → the brawl they started. */
	private static final Map<UUID, Brawl> BRAWLS = new HashMap<>();

	/**
	 * (hit-back pick a5) An assault on the record: by whom, on whom, in which realm, when. Looked at again for
	 * {@link #RECHECK_TICKS}: if the one struck turns out to have been fair game, it's undone ({@link #undo}).
	 */
	private record Assault(UUID player, UUID victim, Component name, int realm, long at) {
	}

	/** How long (ticks) an assault may still be undone; how often the record is looked at. */
	static final long RECHECK_TICKS = 20L * 60 * 10;
	static final int RECHECK_EVERY = 20;
	/** Blows back that were no assault are logged once per pair this often (ticks). */
	static final long LOG_GAP = 20L * 10;

	private static final List<Assault> ASSAULTS = new ArrayList<>();
	/** "player|victim" → when a blow between them was last logged as no assault. */
	private static final Map<String, Long> LOGGED = new HashMap<>();

	private Retaliation() {
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)
				|| !(entity instanceof LivingEntity who) || !Coinage.isMoney(player.getItemInHand(hand))) {
				return InteractionResult.PASS;
			}
			return payOff(sp, level, who) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(Retaliation::tick);
		ServerTickEvents.END_SERVER_TICK.register(Retaliation::recheck);
		ServerLivingEntityEvents.AFTER_DEATH.register(Retaliation::died);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BRAWLS.clear();
			ASSAULTS.clear();
			LOGGED.clear();
		});
	}

	/** {@code who} is in a brawl with someone just now (they leave chores, fires and tending to others). */
	public static boolean brawling(LivingEntity who) {
		for (Brawl b : BRAWLS.values()) {
			if (b.brawlers.containsKey(who.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** (busy-fighting picks s1, f2) The player {@code who} is brawling with just now, or null. */
	static @Nullable ServerPlayer foe(LivingEntity who) {
		if (!(who.level() instanceof ServerLevel level)) {
			return null;
		}
		for (Map.Entry<UUID, Brawl> e : BRAWLS.entrySet()) {
			if (e.getValue().brawlers.containsKey(who.getUUID())) {
				return level.getServer().getPlayerList().getPlayer(e.getKey());
			}
		}
		return null;
	}

	/**
	 * (busy-fighting picks s2) {@code player} talked {@code who} out of the fight (a stand-down they backed off from, an
	 * apology they took): they leave it, and if they were the one first struck, or the last one in it, the whole fight ends.
	 * False if they weren't in a fight with {@code player}.
	 */
	public static boolean letGo(ServerPlayer player, ServerLevel level, LivingEntity who) {
		Brawl brawl = BRAWLS.get(player.getUUID());
		if (brawl == null || !brawl.brawlers.containsKey(who.getUUID())) {
			return false;
		}
		if (who.getUUID().equals(brawl.first) || brawl.brawlers.size() <= 1) {
			end(level, player, brawl, "message.jaymoskingdoms.retaliation.talked_down");
		} else {
			brawl.brawlers.remove(who.getUUID());
			brawl.seen.remove(who.getUUID());
			calm(level, who.getUUID());
		}
		return true;
	}

	/** (HolsterCalm) Whether the scrap {@code player} is in was started by them (a hothead's, one picked over words). */
	static boolean theirs(ServerPlayer player) {
		Brawl brawl = BRAWLS.get(player.getUUID());
		return brawl != null && brawl.theirs;
	}

	/** (busy-fighting picks s2) The hail wheel's Make an offer to one brawling with {@code player}: as coins in hand on them. */
	static boolean offered(ServerPlayer player, ServerLevel level, LivingEntity who) {
		return payOff(player, level, who);
	}

	/** {@code who} is in a brawl with {@code player} just now ({@link Engaged}). */
	public static boolean brawlingWith(LivingEntity who, ServerPlayer player) {
		Brawl b = BRAWLS.get(player.getUUID());
		return b != null && b.brawlers.containsKey(who.getUUID());
	}

	/**
	 * One who'd stand up for themselves: a grown villager, or a settlement's civilian (guards fight anyway; rulers don't brawl).
	 * Never one of the Cordon or the Unlit, who fight with their own weapons ({@link CordonMen#struck}, {@link Unlit#struck}).
	 */
	private static boolean fighter(LivingEntity e) {
		if (!e.isAlive() || e.isBaby() || e.isSleeping() || Downed.isDowned(e) || Thralls.isThrall(e) || e.hasAttached(Captives.CAPTIVE)
			|| CordonMen.rank(e) != null || Unlit.rank(e) != null) {
			return false;
		}
		if (e instanceof Villager) {
			return true;
		}
		return e instanceof Folk folk && !folk.combatant() && !folk.leader() && !Orcs.isOrc(folk);
	}

	private static @Nullable Faction factionOf(ServerLevel level, LivingEntity e) {
		if (e instanceof Folk folk) {
			Faction f = Factions.get(level.getServer(), folk.factionId());
			return f == null || f.fallen() || f.type() == FactionType.BARBARIAN ? null : f;
		}
		return Theft.lawAt(level, e.blockPosition());
	}

	/** (From {@link Theft}) {@code player} struck {@code victim} (not one of a crowd after an arsonist). */
	static void struck(ServerPlayer player, ServerLevel level, LivingEntity victim) {
		if (player.isCreative() || player.isSpectator() || level != Factions.level(level.getServer())) {
			return;
		}
		long now = level.getGameTime();
		Brawl brawl = BRAWLS.get(player.getUUID());
		if (brawl != null && brawl.brawlers.containsKey(victim.getUUID())) {
			// already at it: it only keeps them angry, and raises the price of peace
			brawl.lastBlow = now;
			brawl.blows++;
			return;
		}
		if (victim instanceof Mob m && CordonMen.rank(m) != null) {
			// (Andy 2026-12-12) one of the Cordon struck comes at you with its own weapon, never a villager's fists
			CordonMen.struck(player, m);
			return;
		}
		if (victim instanceof Mob m && Unlit.rank(m) != null) {
			// one of the Unlit struck goes for you with its own weapon too
			Unlit.struck(player, m);
			return;
		}
		if (victim instanceof Mob m && FrontierCast.is(m) && Downed.isGuard(m)) {
			// a frontier encounter's fighter struck answers with its own weapon (FrontierCast#step)
			return;
		}
		if (!fighter(victim) || Theft.rioting(victim)) {
			return;
		}
		String fair = SelfDefence.why(victim, player);
		if (fair != null) {
			// (Andy 2026-12-02, Grigory) they're already at you with their own arms: hitting back is no new scrap, and they don't
			// stop to square up and shout "you want a fight?" at the one they came at. (Andy's hit-back picks a1-a2, 2026-12-19)
			// nor is it ever an assault, or anyone else's fight, when they hurt you first, are set on you by any of our fights
			// (a Hollow, a vampire, a caster), or are fair game (an outlaw, a vampire shown, a werewolf turned): SelfDefence
			String key = player.getUUID() + "|" + victim.getUUID();
			Long last = LOGGED.get(key);
			if (last == null || now - last > LOG_GAP) {
				LOGGED.put(key, now);
				LOGGED.values().removeIf(t -> now - t > LOG_GAP * 6);
				JaymosKingdoms.LOGGER.info("[brawl] {} struck {}: no assault, {}", player.getScoreboardName(), victim.getName().getString(), fair);
			}
			return;
		}
		if (brawl == null && TemperamentWays.answersShove(player, victim)) {
			// (temperament picks) a hothead shoved you a moment ago: hitting back is their scrap, not your assault
			return;
		}
		if (Crooks.fairGame(victim, player)) {
			// (0.7.126) a known criminal, or the crook who robbed you: nobody takes their side, and it's no assault
			return;
		}
		Faction f = factionOf(level, victim);
		if (f != null && Wars.enemy(player, f)) {
			// (an enemy soldier: they run, as from any raider)
			return;
		}
		List<LivingEntity> seen = f == null ? List.of() : Theft.crimeWitnesses(level, f, player);
		if (!HavenGrowth.sworn(victim) && (f != null && (Reputation.get(player, f.id()) <= FEARED || Theft.outlaw(player, f.id())) && !Temperaments.bold(victim)
			|| Temperaments.runs(victim))) {
			// they know what you are: they run; ((0.7.186) the brave and the hotheaded stand anyway, and the timid always run)
			say(level, victim, "flee");
			return;
		}
		// (gb-customs) in the north an armed townsman struck takes it as a challenge: a duel, nobody else's business, and no crime
		boolean duel = brawl == null && Customs.duelAccepted(level, f, victim);
		if (!duel && brawl == null && victim instanceof Villager v && !Temperaments.fearless(v) && !BlastFright.standsGround(v)) {
			// Andy (2026-11-24): only guards and the brave fight; anyone else struck runs, and it's still an assault
			say(level, victim, "flee");
			Frights.scare(level, v, player.position());
			if (f != null && !Theft.exempt(player, f)) {
				List<LivingEntity> all = new ArrayList<>(seen);
				if (!all.contains(victim)) {
					all.addFirst(victim);
				}
				Theft.commit(player, level, f, Theft.Crime.ASSAULT, null, false, all);
				HeldBack.assaulted(player, f, now);
				assault(player, victim, f, now, all.size(), "struck one who ran");
			}
			return;
		}
		if (brawl == null) {
			brawl = new Brawl(f, victim.getUUID(), now);
			BRAWLS.put(player.getUUID(), brawl);
			if (!duel) {
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.retaliation.start").withStyle(ChatFormatting.RED));
			}
		}
		brawl.lastBlow = now;
		brawl.blows++;
		brawl.brawlers.put(victim.getUUID(), now + PUNCH_TICKS / 2);
		if (victim instanceof Mob mob) {
			mob.setAggressive(true);
		}
		if (duel) {
			brawl.duel = true;
			Customs.duelTaken(level, victim);
			return;
		}
		say(level, victim, "square");
		List<String> joiners = new ArrayList<>();
		int joined = 0;
		for (LivingEntity w : seen) {
			if (joined >= ASSIST_MOST) {
				break;
			}
			if (w != victim && fighter(w) && !Theft.rioting(w) && !brawl.brawlers.containsKey(w.getUUID()) && !Downed.helping(w)
				&& !Temperaments.keepsOut(w)) {
				brawl.brawlers.put(w.getUUID(), now + PUNCH_TICKS);
				if (w instanceof Mob mob) {
					mob.setAggressive(true);
				}
				joined++;
				joiners.add(CharacterNames.nameOf(w).getString());
			}
		}
		// (hit-back pick a6) who struck whom first, and who joined
		JaymosKingdoms.LOGGER.info("[brawl] {} struck {} ({}); joined: {}", player.getScoreboardName(), victim.getName().getString(),
			victim.getUUID().equals(brawl.first) ? "first struck" : "in the brawl", joiners.isEmpty() ? "nobody" : String.join(", ", joiners));
		if (f != null && !Theft.exempt(player, f)) {
			// the one struck saw it, whichever way they faced
			List<LivingEntity> all = new ArrayList<>(seen);
			if (!all.contains(victim)) {
				all.addFirst(victim);
			}
			Theft.commit(player, level, f, Theft.Crime.ASSAULT, null, false, all);
			// (0.7.570) downed in the fight, they're taken in for it, not cut down
			HeldBack.assaulted(player, f, now);
			assault(player, victim, f, now, all.size(), victim.getUUID().equals(brawl.first) ? "struck first" : "struck in the brawl");
		} else {
			JaymosKingdoms.LOGGER.info("[brawl] {} struck {}: no assault, {}", player.getScoreboardName(), victim.getName().getString(),
				f == null ? "no realm's law here" : "exempt from " + f.name());
		}
	}

	/** (hit-back pick a6) An assault on the record, logged with why it counted, and kept to look at again ({@link #recheck}). */
	private static void assault(ServerPlayer player, LivingEntity victim, Faction f, long now, int witnesses, String how) {
		ASSAULTS.add(new Assault(player.getUUID(), victim.getUUID(), CharacterNames.nameOf(victim).copy(), f.id(), now));
		JaymosKingdoms.LOGGER.info("[brawl] {} assaulted {} in {}: {}, seen by {}, none of hurt-them-first, set-on-them or fair game", player.getScoreboardName(),
			victim.getName().getString(), f.name(), how, witnesses);
	}

	/**
	 * (temperament picks) A hothead throws the first punch at {@code player} (a stare held too long, a shove answered, a hand
	 * caught in their pocket): a scrap one on one, of their making, so no assault of yours. False if it can't start.
	 */
	static boolean pickFight(ServerPlayer player, ServerLevel level, LivingEntity hothead) {
		if (player.isCreative() || player.isSpectator() || BRAWLS.containsKey(player.getUUID()) || !fighter(hothead)) {
			return false;
		}
		long now = level.getGameTime();
		Brawl brawl = new Brawl(factionOf(level, hothead), hothead.getUUID(), now);
		brawl.duel = true;
		brawl.theirs = true;
		brawl.blows = 1;
		brawl.brawlers.put(hothead.getUUID(), now + PUNCH_TICKS / 2);
		if (hothead instanceof Mob mob) {
			mob.setAggressive(true);
		}
		BRAWLS.put(player.getUUID(), brawl);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.retaliation.start").withStyle(ChatFormatting.RED));
		say(level, hothead, "square");
		return true;
	}

	/**
	 * (Hails) Words, not a blow: {@code who}, antagonized past bearing, throws the first punch at {@code player}. One on one,
	 * nobody else's business, and no crime of the player's (they started it); the player's blows back only keep them at it.
	 * False if they're no brawler (a guard, a ruler, a child, someone down).
	 */
	static boolean provoked(ServerPlayer player, ServerLevel level, LivingEntity who) {
		if (player.isCreative() || player.isSpectator() || level != Factions.level(level.getServer()) || !fighter(who) || Theft.rioting(who)) {
			return false;
		}
		long now = level.getGameTime();
		Brawl brawl = BRAWLS.get(player.getUUID());
		if (brawl == null) {
			brawl = new Brawl(factionOf(level, who), who.getUUID(), now);
			brawl.provoked = true;
			brawl.theirs = true;
			BRAWLS.put(player.getUUID(), brawl);
		}
		brawl.lastBlow = now;
		// swinging at once
		brawl.brawlers.put(who.getUUID(), now);
		if (who instanceof Mob mob) {
			mob.setAggressive(true);
		}
		return true;
	}

	/**
	 * (Hails) {@code player} talked {@code who} down: a fight picked over words ({@link #provoked}), with no more than one blow
	 * of the player's in it, is over. False if there was no such fight.
	 */
	static boolean talkedDown(ServerPlayer player, ServerLevel level, LivingEntity who) {
		Brawl brawl = BRAWLS.get(player.getUUID());
		if (brawl == null || !brawl.provoked || brawl.blows > 1 || !brawl.brawlers.containsKey(who.getUUID())) {
			return false;
		}
		end(level, player, brawl, null);
		return true;
	}

	/** What it costs {@code player} to buy their way out of this fight. */
	private static int price(Brawl brawl) {
		return Math.min(PRICE_MOST, PRICE_BASE + PRICE_PER_BLOW * Math.max(0, brawl.blows - 1));
	}

	/** {@code player}, coins or a purse in hand, used {@code who}: if they're after them, they try to pay them off. */
	private static boolean payOff(ServerPlayer player, ServerLevel level, LivingEntity who) {
		Brawl brawl = BRAWLS.get(player.getUUID());
		if (brawl == null || !brawl.brawlers.containsKey(who.getUUID())) {
			return false;
		}
		// ((0.7.186) the greedy take anyone's coin; the proud no one's)
		Boolean takes = Temperaments.takesBribe(who);
		if (takes == Boolean.FALSE || takes == null && brawl.faction != null
			&& (Reputation.get(player, brawl.faction.id()) <= Reputation.HOSTILE || Theft.outlaw(player, brawl.faction.id()))) {
			say(level, who, "refuse");
			return true;
		}
		int price = price(brawl);
		// (0.7.498) the payoff comes from everything carried, change given back, so a purse in hand pays as well as a coin
		if (!Money.charge(player, Money.worth(price))) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.retaliation.price", Money.text(player, Money.worth(price))).withStyle(ChatFormatting.GRAY));
			return true;
		}
		level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		say(level, who, "paid");
		if (Recollections.rememberer(who)) {
			Recollections.remember(who, player, Recollections.Kind.PAID_OFF, Component.empty());
		}
		if (who.getUUID().equals(brawl.first)) {
			end(level, player, brawl, "message.jaymoskingdoms.retaliation.paid_all");
		} else {
			brawl.brawlers.remove(who.getUUID());
			calm(level, who.getUUID());
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.retaliation.paid", Money.text(player, Money.worth(price))).withStyle(ChatFormatting.GRAY));
		}
		return true;
	}

	private static void say(ServerLevel level, LivingEntity who, String what) {
		Speech.say(level, who, Component.translatable("message.jaymoskingdoms.retaliation." + what + "." + level.getRandom().nextInt(LINES)),
			what.equals("paid") ? Speech.WHITE : what.equals("flee") ? Speech.YELLOW : Speech.RED, SPEECH_RANGE);
	}

	/** {@code id} lets the fight go: back to their day. */
	private static void calm(ServerLevel level, UUID id) {
		if (level.getEntity(id) instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
			if (Comrades.target(v) == null && !Theft.rioting(v)) {
				v.setAggressive(false);
			}
		} else if (level.getEntity(id) instanceof Mob mob) {
			mob.getNavigation().stop();
			if (Comrades.target(mob) == null && !Theft.rioting(mob)) {
				mob.setAggressive(false);
			}
		}
	}

	/** A fair bout may finish inside the punch callback. Let the tick release its own iterators. */
	static void settleBout(ServerPlayer player, UUID opponent) {
		Brawl brawl = BRAWLS.get(player.getUUID());
		if (brawl != null && brawl.duel && brawl.first.equals(opponent)) {
			brawl.settled = true;
		}
	}

	private static void end(ServerLevel level, @Nullable ServerPlayer player, Brawl brawl, @Nullable String message) {
		for (UUID id : brawl.brawlers.keySet()) {
			calm(level, id);
		}
		brawl.brawlers.clear();
		if (player != null) {
			BRAWLS.remove(player.getUUID());
			if (message != null) {
				player.sendSystemMessage(Component.translatable(message).withStyle(ChatFormatting.GRAY));
			}
		}
	}

	/** The brawlers close on whoever started it and hit them; the hurt run, and the rest cool off in time. */
	private static void tick(MinecraftServer server) {
		if (BRAWLS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Brawl>> it = BRAWLS.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Brawl brawl = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			boolean over = brawl.settled || player == null || !player.isAlive() || player.isCreative() || player.isSpectator() || player.level() != level;
			boolean cooled = brawl.theirs ? now - brawl.lastContact > UNREACHED_TICKS : now - brawl.lastBlow > COOL_TICKS;
			if (!over && (Downed.isDowned(player) || cooled)) {
				// down, or long enough since the last blow (one they started: since they could last get at you): they leave you be
				for (UUID id : brawl.brawlers.keySet()) {
					calm(level, id);
				}
				player.sendSystemMessage(Component.translatable(Downed.isDowned(player) ? "message.jaymoskingdoms.retaliation.downed"
					: "message.jaymoskingdoms.retaliation.cooled").withStyle(ChatFormatting.GRAY));
				over = true;
			}
			if (over) {
				for (UUID id : brawl.brawlers.keySet()) {
					calm(level, id);
				}
				it.remove();
				continue;
			}
			for (Iterator<Map.Entry<UUID, Long>> b = brawl.brawlers.entrySet().iterator(); b.hasNext();) {
				var be = b.next();
				if (!(level.getEntity(be.getKey()) instanceof Mob mob) || !fighter(mob) || mob.distanceTo(player) > GIVE_UP) {
					b.remove();
					brawl.seen.remove(be.getKey());
					calm(level, be.getKey());
					continue;
				}
				// (busy-fighting pick f1) out of sight of you for UNSEEN_TICKS: they let it go
				if (mob.hasLineOfSight(player)) {
					brawl.seen.put(mob.getUUID(), now);
				} else if (now - brawl.seen.computeIfAbsent(mob.getUUID(), k -> now) > UNSEEN_TICKS) {
					b.remove();
					brawl.seen.remove(be.getKey());
					calm(level, be.getKey());
					continue;
				}
				if (!TavernLife.brawlingBarehanded(player, mob) && !HavenGrowth.sworn(mob) && mob.getHealth() < mob.getMaxHealth() * Temperaments.fleeShare(mob, FLEE_SHARE)) {
					// ((0.7.490) a haven's sworn fights on)
					// badly hurt: they run (and vanilla's panic takes them)
					b.remove();
					calm(level, be.getKey());
					if (brawl.duel && mob.getUUID().equals(brawl.first)) {
						// (gb-customs) beaten fair in a northern duel
						Customs.yielded(player, level, brawl.faction, mob);
					} else {
						say(level, mob, "flee");
					}
					continue;
				}
				if (Comrades.target(mob) == player) {
					// (Andy 2026-12-02) set on you with their own arms (a weapon, a guard's training): that fight goes on as it is, and
					// no fists or walking orders of ours pull them off it
					brawl.lastContact = now;
					continue;
				}
				mob.setAggressive(true);
				if (mob.distanceTo(player) <= REACH * 2.0) {
					brawl.lastContact = now;
				}
				if (mob instanceof Villager v) {
					// standing their ground: no panicking from the blows they've taken
					v.getBrain().eraseMemory(MemoryModuleType.HURT_BY);
					v.getBrain().eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
				}
				mob.getLookControl().setLookAt(player);
				if (mob.distanceTo(player) <= REACH) {
					if (now >= be.getValue() && now >= brawl.nextPunch && mob.hasLineOfSight(player)) {
						be.setValue(now + PUNCH_TICKS);
						brawl.nextPunch = now + CROWD_TICKS;
						mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						player.hurtServer(level, level.damageSources().mobAttack(mob), DAMAGE);
					}
				} else if (mob instanceof Villager v) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(player, true), VILLAGER_SPEED, 1);
				} else {
					mob.getNavigation().moveTo(player, FOLK_SPEED);
				}
			}
			if (brawl.brawlers.isEmpty()) {
				it.remove();
			}
		}
	}

	// ---- wrong brawls undone (hit-back pick a5) ---------------------------------------------------------------------------

	/** The assaults on the record are looked at again: one on someone who has turned out to be fair game is undone. */
	private static void recheck(MinecraftServer server) {
		if (ASSAULTS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % RECHECK_EVERY != 0) {
			return;
		}
		for (Iterator<Assault> it = ASSAULTS.iterator(); it.hasNext();) {
			Assault a = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(a.player());
			if (player == null || now - a.at() > RECHECK_TICKS) {
				it.remove();
				continue;
			}
			if (!(level.getEntity(a.victim()) instanceof LivingEntity victim) || !victim.isAlive()) {
				continue;
			}
			String fair = SelfDefence.fairGame(victim, player);
			if (fair != null) {
				it.remove();
				undo(level, player, a, fair);
			}
		}
	}

	/** One struck has died: shown at the last for what they were (a vampire slain, a Hollow), the assault on them is undone. */
	private static void died(LivingEntity dead, net.minecraft.world.damagesource.DamageSource source) {
		if (ASSAULTS.isEmpty() || !(dead.level() instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return;
		}
		for (Iterator<Assault> it = ASSAULTS.iterator(); it.hasNext();) {
			Assault a = it.next();
			ServerPlayer player = a.victim().equals(dead.getUUID()) ? level.getServer().getPlayerList().getPlayer(a.player()) : null;
			if (player == null) {
				continue;
			}
			String fair = SelfDefence.fairGame(dead, player);
			if (fair == null && Vampires.isVampire(dead) && !VampirePlayers.dhampir(dead)) {
				// (a vampire slain is known for one: Vampires names it to the realm)
				fair = "a vampire slain";
			}
			it.remove();
			if (fair != null) {
				undo(level, player, a, fair);
			}
		}
	}

	/**
	 * {@code player}'s assault {@code a} was on one who had it coming: the brawl over it ends, it comes off their charge sheet,
	 * and nobody holds them for it ({@link HeldBack#pardon}, {@link Hearings#pardon}).
	 */
	private static void undo(ServerLevel level, ServerPlayer player, Assault a, String fair) {
		Brawl brawl = BRAWLS.get(player.getUUID());
		if (brawl != null && brawl.first.equals(a.victim())) {
			end(level, player, brawl, null);
		}
		Faction f = Factions.get(level.getServer(), a.realm());
		if (f != null) {
			HeldBack.pardon(player, f.id());
			Hearings.pardon(level, player, f, Theft.Crime.ASSAULT.cry);
		}
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.retaliation.cleared", a.name()).withStyle(ChatFormatting.GRAY));
		JaymosKingdoms.LOGGER.info("[brawl] {}'s assault on {} undone: {}", player.getScoreboardName(), a.name().getString(), fair);
	}
}
