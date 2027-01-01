package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.Grapples;
import com.jaymoskingdoms.fight.tactics.NpcStamina;
import com.jaymoskingdoms.fight.tactics.Scavengers;
import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.forms.GuardDrills;
import com.jaymoskingdoms.night.undead.Unlit;
import com.jaymoskingdoms.player.faith.CordonMen;
import com.jaymoskingdoms.spirits.SpiritBarrage;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-19): "if a villager is busy period theyll give you a message instead of the chat openining, the openining
 * means they are stopping to speak with you". Right click on an MCA villager who is in the middle of something they
 * can't put down gets a line in a bubble saying so, and their talk menu stays shut ({@code McaTalkHoldMixin}). When the
 * menu does open, they have stopped for you ({@link Conversations}).
 *
 * <p>Busy is what can't wait: a fight (a foe, a duel, a drill, a barrage), a talk with someone else, a downed body they're
 * tending, the dead they're carrying or burying, a prisoner they're hauling, unmasking or pinning, loot they're after.
 * Everyday work (their routines, hunting, a job) is something they stop for, so it doesn't count.
 *
 * <p>Andy (2026-11-25): "asking them multiple times will force them to address you with a line about why they are ignoring
 * you, and you lose hearts". Asked {@link #ASKS_TO_SNAP} times within {@link #ASK_WINDOW} while still busy, they turn to you
 * and tell you plainly why you're being ignored, and it costs {@link #SNAP_HEARTS} hearts with them. Then the count starts
 * again. Clicks inside {@link #GAP} of the last ask are one ask, so a double click doesn't count twice.
 *
 * <p>Andy (2026-12-01): "they should actually move their hand or glare at you or pickup speed, some kind of indicator, as of
 * right now they ignore you, and players will spam the interaction". Every refused click (one every {@link #REACT_GAP})
 * also gets something you can see and hear ({@link #react}): they shake their head, wave you off with a hand and give a
 * short grunt, and turn a glance on you unless their eyes are on a foe; one running for their life picks up speed.
 *
 * <p>Andy's busy-fighting picks (2026-12-08, after a villager walked at him saying "busy (fighting)" and nobody could tell
 * with whom): s1, the foe is named, in the bubble and by the crosshair ({@link #fight}, {@link #foeName}: a name if you've
 * met, else "that guard", "that farmer", "a zombie"); s2, when the foe is you, a line aimed at you; s3, a hail gets the same
 * one line ({@link #hailed}); f1, a foe dead or down is no fight; f2, every turning-away over a fight is written to the
 * server log with the foe and why ({@link #logFight}).
 */
public final class TalkBusy {
	/** One busy line to a player every this many ticks; clicks between get nothing. */
	static final int GAP = 40;
	/** How many variants each line has. */
	static final int LINES = 2;
	/** Asks while they're busy before they snap at you, the time those asks must fall within, and the hearts it costs. */
	static final int ASKS_TO_SNAP = 3, ASK_WINDOW = 600, SNAP_HEARTS = 3;
	/** How many variants each snapped line has. */
	static final int SNAP_LINES = 2;
	/** A refused click gets a gesture at most this often (ticks), and the head shake lasts this long. */
	static final int REACT_GAP = 10, SHAKE_TICKS = 40;

	/**
	 * What keeps them, in the order it is checked. {@link #DANGER}: running for their life; {@link #WARY}: danger about,
	 * but standing (hiding where they are, or keeping an eye on it): Andy (2026-12-04), "Run, Joel!" from a Queen who wasn't
	 * running herself.
	 */
	enum Why {
		FIGHT, DANGER, WARY, TALK, TEND, DEAD, PRISONER, LOOT,
		/**
		 * Late for work or bed and on the way there ({@link NpcStamina#late}). Andy (2026-12-15, the NPC pace picks, s2): "they
		 * should say they're late if asked, and keep moving".
		 */
		LATE,
		/**
		 * Hiding from danger, standing still where they hid. Andy's pick c5 (2026-12-19): non-fighters don't stand watching for
		 * danger, they hide ({@link Panics}).
		 */
		HIDING,
		/**
		 * Off to the town's fire, or at it ({@link FireAlarm}). Andy (2026-12-23, b1): those with the fire alarm were told of
		 * as "hiding" as they ran to it, and anyone near danger who wasn't hiding as well; the one now says the fire, the
		 * other {@link #WARY}.
		 */
		FIRE;

		String key() {
			return "talk_busy.jaymoskingdoms." + name().toLowerCase(java.util.Locale.ROOT);
		}

		String snapKey() {
			return "talk_busy.jaymoskingdoms.snap." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** player → the game time of the last busy line they got. */
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** "villager/player" → their asks while the villager was busy: how many, and when the first and the last were. */
	private static final Map<String, Asks> ASKS = new HashMap<>();
	/** villager → the game time of their last gesture at a refused click. */
	private static final Map<UUID, Long> REACTED = new HashMap<>();

	private static final class Asks {
		int count;
		long first = -1L, last = -1L;
	}

	private TalkBusy() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST.clear();
			ASKS.clear();
			REACTED.clear();
		});
	}

	/** What keeps {@code mob} from talking to {@code player} just now, or null if they'll stop for them. */
	static @Nullable Why why(PathfinderMob mob, ServerPlayer player) {
		if (fighting(mob) || Duels.busy(mob.getUUID()) || GuardDrills.busy(mob.getUUID()) || SpiritBarrage.busy(mob)) {
			return Why.FIGHT;
		}
		Why danger = danger(mob, player);
		if (danger != null) {
			return danger;
		}
		if (Conversations.talkingWithOther(mob, player) || McaCompat.busy(mob) && !McaCompat.interactingWith(mob, player)) {
			return Why.TALK;
		}
		if (FieldMedics.busy(mob) || Downed.helping(mob)) {
			return Why.TEND;
		}
		if (Bearers.busy(mob) || Undertakers.burying(mob) || Gravediggers.busy(mob) || RoyalRemains.busy(mob)) {
			return Why.DEAD;
		}
		if (Arrests.busy(mob) || Unmasking.busy(mob) || Grapples.busy(mob)) {
			return Why.PRISONER;
		}
		if (Looters.busy(mob) || Scavengers.busy(mob)) {
			return Why.LOOT;
		}
		if (mob instanceof Villager v && NpcStamina.late(v) && !McaCompat.family(v, player)) {
			return Why.LATE;
		}
		return null;
	}

	/**
	 * (Andy, 2026-12-01: "these NPCS need to act primarily out of self preservation") {@code mob} is running for its life,
	 * or there's danger near it ({@link Emergencies}): no stopping to talk. Their own family, a villager following the
	 * player and a guard still stop for them.
	 */
	private static @Nullable Why danger(PathfinderMob mob, ServerPlayer player) {
		if (!(mob instanceof Villager v) || Downed.isGuard(v) || McaCompat.isGuard(v)) {
			return null;
		}
		if (RescueTalk.thanking(v, player)) {
			// (Andy's pick f2, 2026-12-17) thanking the one who got them up: only a fight or real danger in sight keeps them
			// from it, not their own fright or watching for danger
			return null;
		}
		if (Frights.scared(v.getUUID()) || McaCompat.panicking(v) || Panics.hiding(v)) {
			return running(v) ? Why.DANGER : Why.HIDING;
		}
		if (McaCompat.family(v, player) || player.getUUID().equals(McaCompat.following(v))) {
			return null;
		}
		if (FireAlarm.alarmed(v)) {
			// (b1) off to the fire, not hiding; a child sent clear of it is running
			return v.isBaby() ? Why.DANGER : Why.FIRE;
		}
		// (b1) danger about but not hiding from it: watching for it, not "hiding" in plain sight
		return Emergencies.in(v) ? Why.WARY : null;
	}

	/** {@code v} is on its way somewhere (a path it's walking), not standing still. */
	private static boolean running(Villager v) {
		return !v.getNavigation().isDone();
	}

	/** (busy-fighting picks) Whom {@code foe} they're fighting (null where it's no one in particular), and what makes it a fight. */
	record Fight(@Nullable LivingEntity foe, String why) {
	}

	/** (busy-fighting picks s1, f1, f2) What fight {@code mob} is in just now, or null. A foe dead or down is no fight. */
	static @Nullable Fight fight(PathfinderMob mob) {
		LivingEntity target = Comrades.target(mob);
		if (target != null && !Downed.isDowned(target)) {
			return new Fight(target, "set on them");
		}
		LivingEntity scrap = Retaliation.foe(mob);
		if (scrap != null) {
			return new Fight(scrap, "a scrap");
		}
		if (GuardCries.crying(mob)) {
			return new Fight(null, "a guard's call");
		}
		if (Duels.busy(mob.getUUID())) {
			return new Fight(null, "a duel");
		}
		if (GuardDrills.busy(mob.getUUID())) {
			return new Fight(null, "a drill");
		}
		if (SpiritBarrage.busy(mob)) {
			return new Fight(null, "a spirit barrage");
		}
		return null;
	}

	/** One of a settlement's people (a villager, or its folk who aren't raiders): one who'd speak to you in a fight. */
	static boolean person(net.minecraft.world.entity.Mob mob) {
		return mob instanceof Villager || mob instanceof Folk folk && !Barbarians.isRaider(folk);
	}

	/**
	 * (busy-fighting pick s1) What {@code asker} hears {@code foe} called: a name once they've met (a player's, or one of the
	 * people's), else "a stranger", "that guard", "that farmer"; a beast or a monster "a zombie". Built here in English and
	 * lower case, so it reads in a sentence.
	 */
	static Component foeName(ServerPlayer asker, LivingEntity foe) {
		if (foe instanceof net.minecraft.world.entity.player.Player other) {
			return Introductions.knows(asker, other) ? other.getDisplayName() : Introductions.stranger();
		}
		if (foe instanceof net.minecraft.world.entity.Mob m && person(m)) {
			if (Introductions.knows(asker, foe)) {
				return foe.getDisplayName();
			}
			return Component.literal("that " + role(m));
		}
		String kind = foe.getType().getDescription().getString().toLowerCase(java.util.Locale.ROOT);
		return Component.literal((kind.matches("^[aeiou].*") ? "an " : "a ") + kind);
	}

	/** What one of the people is, in a word: "cultist" (the Cordon), "guard", "soldier", their trade, else what they are ("villager", "orc"). */
	private static String role(net.minecraft.world.entity.Mob m) {
		if (CordonMen.rank(m) != null || Unlit.rank(m) != null) {
			return "cultist";
		}
		if (Downed.isGuard(m) || m instanceof PathfinderMob pm && McaCompat.isGuard(pm)) {
			return "guard";
		}
		if (m instanceof Folk folk && folk.combatant()) {
			return "soldier";
		}
		if (m instanceof Villager v && Greenskins.of(v) == null) {
			String job = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
			if (!job.equals("none") && !job.equals("nitwit") && !job.isEmpty()) {
				return job.replace('_', ' ');
			}
		}
		return Introductions.what(m).getString().toLowerCase(java.util.Locale.ROOT);
	}

	/** (busy-fighting pick f2) A turning-away over a fight, written to the server log with whom and why. */
	static void logFight(PathfinderMob mob, ServerPlayer player, @Nullable Fight fight) {
		String foe = fight == null || fight.foe() == null ? "no one in particular" : fight.foe() == player ? "the asker"
			: fight.foe().getName().getString() + " (" + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(fight.foe().getType()) + ")";
		JaymosKingdoms.LOGGER.info("[busy fighting] {} at {} turned {} away: fighting {}, {}{}", mob.getName().getString(), mob.blockPosition().toShortString(),
			player.getName().getString(), foe, fight == null ? "fighting them" : fight.why(), CrimeWord.running(mob) ? ", and on the way to tell the guard"
			: CrimeWord.holding(mob) ? ", and to tell the guard once it's over" : "");
	}

	/** {@code player} has a weapon in their main hand (a melee one, as {@link Blows#weapon} counts, or a bow or crossbow): no talking then. */
	public static boolean armed(net.minecraft.world.entity.player.Player player) {
		net.minecraft.world.item.ItemStack held = player.getMainHandItem();
		return Blows.weapon(held) || held.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
	}

	/** Whether {@code mob} is busy with something that can't wait (as {@link #why} has it, with anyone at all). */
	static boolean occupied(PathfinderMob mob) {
		return McaCompat.busy(mob) || busyElse(mob);
	}

	/**
	 * Whether {@code mob} is busy with something that can't wait, for {@code player}: {@link #occupied}, less an MCA talk with
	 * {@code player} themselves. Andy (2026-12-12): Antagonize and Mock on the talk wheel did nothing to the villager he was
	 * talking to, as their talk with him counted as keeping them busy (and {@link #why} has no reason for that, so not even
	 * the busy line came).
	 */
	static boolean occupied(PathfinderMob mob, ServerPlayer player) {
		return McaCompat.busy(mob) && !McaCompat.interactingWith(mob, player) || busyElse(mob);
	}

	/**
	 * Whether a hail to {@code mob} from {@code player} gets only the busy line ({@link #hailed}): they're {@link #occupied},
	 * and there's a reason for it to give. Occupied with no reason to tell ({@link #why} has none), they answer as ever: turned
	 * away, they said nothing at all.
	 */
	static boolean turnsAway(PathfinderMob mob, ServerPlayer player) {
		return occupied(mob, player) && why(mob, player) != null;
	}

	/** {@link #occupied} but for an MCA talk. */
	private static boolean busyElse(PathfinderMob mob) {
		return fighting(mob) || Duels.busy(mob.getUUID()) || GuardDrills.busy(mob.getUUID()) || SpiritBarrage.busy(mob)
			|| FieldMedics.busy(mob) || Downed.helping(mob) || Bearers.busy(mob) || Undertakers.busy(mob) || Gravediggers.busy(mob)
			|| RoyalRemains.busy(mob) || Arrests.busy(mob) || Unmasking.busy(mob) || Grapples.busy(mob) || Looters.busy(mob)
			|| Scavengers.busy(mob);
	}

	/**
	 * {@code mob} is in a fight: set on someone (a goal's target, or the brain's attack target, which is what MCA's guards and
	 * villagers use: Andy, 2026-12-02, "Yulya should not have stopped to chat, when she needed more blades"), in a scrap
	 * ({@link Retaliation}), or a guard who has just cried out against a foe ({@link GuardCries#crying}).
	 */
	static boolean fighting(PathfinderMob mob) {
		LivingEntity target = Comrades.target(mob);
		// (busy-fighting pick f1) a foe down is no fight
		return target != null && !Downed.isDowned(target) || Retaliation.brawling(mob) || GuardCries.crying(mob);
	}

	/**
	 * Right click on {@code entity} to talk: if they're busy, they say so (now and then: not on every click) and true is
	 * returned, so the talk menu doesn't open.
	 */
	public static boolean refuse(ServerPlayer player, Entity entity) {
		if (!(entity instanceof PathfinderMob mob) || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		if (Engaged.with(mob, player)) {
			// (Andy 2026-12-02) fighting you: no menu, and the fight goes on; (busy-fighting pick s2) one of the people says so
			// to your face, now and then
			if (person(mob)) {
				long now = level.getGameTime();
				Long last = LAST.get(player.getUUID());
				if (last == null || now - last >= GAP || now < last) {
					LAST.put(player.getUUID(), now);
					tell(level, mob, player, Why.FIGHT, Component.translatable("talk_busy.jaymoskingdoms.fight.you." + level.getRandom().nextInt(LINES),
						player.getDisplayName()));
					logFight(mob, player, new Fight(player, "fighting the asker"));
				}
			}
			return true;
		}
		Why why = why(mob, player);
		if (why == null) {
			return false;
		}
		long now = level.getGameTime();
		react(level, mob, player, why, now);
		if (asked(mob, player, now)) {
			// asked once too often: they turn to you and say why you're being ignored, and you've lost some of their good will
			LAST.put(player.getUUID(), now);
			mob.getLookControl().setLookAt(player);
			McaCompat.hearts(mob, player, -SNAP_HEARTS);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 0.85F);
			tell(level, mob, player, why, Component.translatable(why.snapKey() + "." + level.getRandom().nextInt(SNAP_LINES), player.getDisplayName()));
			return true;
		}
		Long last = LAST.get(player.getUUID());
		if (last == null || now - last >= GAP || now < last) {
			LAST.put(player.getUUID(), now);
			tell(level, mob, player, why, line(level, mob, player, why));
		}
		return true;
	}

	/** The one line {@code mob} gives {@code player} for being busy ({@code why}); a fight's names the foe (pick s1). */
	private static Component line(ServerLevel level, PathfinderMob mob, ServerPlayer player, Why why) {
		int n = level.getRandom().nextInt(LINES);
		if (why != Why.FIGHT) {
			return Component.translatable(why.key() + "." + n, player.getDisplayName());
		}
		Fight fight = fight(mob);
		logFight(mob, player, fight);
		if (fight != null && fight.foe() == player) {
			return Component.translatable("talk_busy.jaymoskingdoms.fight.you." + n, player.getDisplayName());
		}
		if (fight != null && fight.foe() != null) {
			return Component.translatable("talk_busy.jaymoskingdoms.fight.named." + n, player.getDisplayName(), foeName(player, fight.foe()));
		}
		return Component.translatable(why.key() + "." + n, player.getDisplayName());
	}

	/**
	 * (busy-fighting pick s3) A hail to {@code mob} while they're busy: the one line a right click gets (no counting towards a
	 * snap, no hearts lost), now and then. False if they aren't busy with anything that keeps them from {@code player}.
	 */
	static boolean hailed(ServerLevel level, ServerPlayer player, PathfinderMob mob) {
		Why why = why(mob, player);
		if (why == null) {
			return false;
		}
		long now = level.getGameTime();
		react(level, mob, player, why, now);
		Long last = LAST.get(player.getUUID());
		if (last == null || now - last >= GAP || now < last) {
			LAST.put(player.getUUID(), now);
			tell(level, mob, player, why, line(level, mob, player, why));
		}
		return true;
	}

	/**
	 * Something to see on every refused click, so it never looks like they ignored you: a shake of the head (a villager's),
	 * a hand waving you off and a short grunt; a glance at you unless they're fighting (their eyes stay on the foe); and
	 * one running for their life ({@link Why#DANGER}) sprints off faster ({@link Emergencies#hurry}).
	 */
	private static void react(ServerLevel level, PathfinderMob mob, ServerPlayer player, Why why, long now) {
		Long last = REACTED.get(mob.getUUID());
		if (last != null && now >= last && now - last < REACT_GAP) {
			return;
		}
		REACTED.put(mob.getUUID(), now);
		if (REACTED.size() > 256) {
			REACTED.values().removeIf(t -> now - t > GAP);
		}
		if (mob instanceof Villager v) {
			v.setUnhappyCounter(SHAKE_TICKS);
		}
		mob.swing(net.minecraft.world.InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (why != Why.FIGHT) {
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		if (why == Why.DANGER && mob instanceof Villager v) {
			Emergencies.hurry(v);
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), why == Why.DANGER ? SoundEvents.VILLAGER_HURT : SoundEvents.VILLAGER_NO,
			SoundSource.NEUTRAL, 0.45F, why == Why.DANGER ? 1.3F : 1.1F);
	}

	/**
	 * {@code mob} tells {@code player} why they're busy; (refusal hints) one who doesn't share their tongue is shown it
	 * instead ({@code talk_busy.jaymoskingdoms.gesture.<why>}), since words they don't know are no reason.
	 */
	private static void tell(ServerLevel level, PathfinderMob mob, ServerPlayer player, Why why, Component words) {
		if (Languages.understands(player, mob)) {
			Speech.tell(level, mob, player, words, Speech.WHITE);
		} else {
			Speech.sayPlainly(level, mob, player, Component.translatable("talk_busy.jaymoskingdoms.gesture." + why.name().toLowerCase(java.util.Locale.ROOT)), Speech.WHITE);
		}
	}

	/**
	 * {@code player} asked busy {@code mob} again at {@code now}: counted (clicks within {@link #GAP} of the last ask are the
	 * same ask; asks spread wider than {@link #ASK_WINDOW} start over). True on the ask that makes {@link #ASKS_TO_SNAP},
	 * and the count starts again.
	 */
	private static boolean asked(PathfinderMob mob, ServerPlayer player, long now) {
		Asks a = ASKS.computeIfAbsent(mob.getUUID() + "/" + player.getUUID(), k -> new Asks());
		if (a.last >= 0 && now >= a.last && now - a.last < GAP) {
			return false;
		}
		if (a.first < 0 || now < a.first || now - a.first > ASK_WINDOW) {
			a.count = 0;
			a.first = now;
		}
		a.last = now;
		a.count++;
		if (a.count >= ASKS_TO_SNAP) {
			a.count = 0;
			a.first = -1L;
			return true;
		}
		return false;
	}
}
