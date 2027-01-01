package com.jaymoskingdoms.fight.combat;

import com.jaymoskingdoms.Barbarians;
import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.CharacterNames;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.Currencies;
import com.jaymoskingdoms.Currency;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Goblins;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Hearings;
import com.jaymoskingdoms.HolsterCalm;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.Looters;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.fight.tactics.NpcDodge;
import com.jaymoskingdoms.NpcPockets;
import com.jaymoskingdoms.Orcs;
import com.jaymoskingdoms.Pirates;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Retaliation;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.StoryScenes;
import com.jaymoskingdoms.TakenGear;
import com.jaymoskingdoms.TaleCast;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.player.training.TrainingPartners;
import com.jaymoskingdoms.ValorFolk;
import com.jaymoskingdoms.Weighs;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.forms.GuardDrills;
import com.jaymoskingdoms.forms.KneelCall;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.money.PurseContents;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.item.ItemStack;

/**
 * Andy's Kingdom Come pick m5 (2026-12-17): <b>yielding in a real fight</b>. "Kneeling already calls off a spar." His
 * answer: "kneel to yield; guards fine or arrest, bandits take your purse or gear, cruel camps and monsters refuse, not to
 * the same foe twice in a row; beaten NPCs yield to you (spare, rob or kill)".
 * <ul>
 * <li><b>You yield</b> ({@link #giveUp}): kneel (crouched and still a second, {@link KneelCall}) while people are fighting you,
 * and you give yourself up to the nearest. A guard takes you in if you're wanted in their realm ({@link Hearings#takeIn},
 * as yielding has always done), or else fines you {@link #FINE} emeralds' worth. Bandits, looters and pirates take your
 * purse (up to {@link #ROB_MILLI}), or the best {@link #ROB_GEAR} things you carry if your purse is empty, and keep them
 * ({@link TakenGear}). Orcs, goblins, illagers, the barbarian camps and monsters won't take it. Anyone else lets the fight
 * go. Whoever takes it, the rest of their side near you stands down too. You can't yield to the same foe twice in a row.</li>
 * <li><b>They yield</b> ({@link #beaten}): one of the people fighting you, beaten under {@link #BEATEN} of their health,
 * may yield (by their nature) instead of fighting on to the ground. They kneel and beg. Spare them or rob them on the
 * hail wheel, or strike them down: a blow on one who has yielded is a cruelty that weighs on you. Left alone for
 * {@link #KNEELS} ticks, or once you go, they're spared.</li>
 * </ul>
 * Training (partners, drills, Valor spars, honour duels) has its own kneel and its own ends, and is left to them.
 */
public final class Yielding {
	// ===== the knobs ================================================================================================
	/** Foes this close (blocks) are who you yield to; their side this close stands down with them. */
	static final double FOE_RANGE = 12.0, SIDE_RANGE = 16.0;
	/** A guard's fine, in emeralds' worth. */
	static final int FINE = 3;
	/** What bandits take from your purse at most (thousandths of an emerald), and how many things if it's empty. */
	static final long ROB_MILLI = 20_000L;
	static final int ROB_GEAR = 2;
	/** One of the people fighting you yields under this share of their health. */
	static final float BEATEN = 0.25F;
	/** How long (ticks) one who yielded kneels before they get up spared, and how far you go to leave them. */
	static final int KNEELS = 600;
	static final double LEFT = 20.0;
	/** Their yield odds: on top of their nature's calming chance ({@link HolsterCalm#calming}), and the most. */
	static final float YIELD_EXTRA = 0.15F, YIELD_MOST = 0.9F;
	/** Karma: striking one who yielded, and sparing one. */
	public static final float STRUCK_MALICE = 6.0F, SPARED_LIGHT = 2.0F;
	/** How far your yielding is heard. */
	static final double HEARD = 16.0;
	/** Lines each (lang {@code yield.jaymoskingdoms.<key>.N}). */
	static final int LINES = 3;
	// ================================================================================================================

	/** Player → the foe they last yielded to. */
	private static final Map<UUID, UUID> LAST = new HashMap<>();
	/** Players whose kneel has been answered (cleared when they stand). */
	private static final Set<UUID> KNELT = new HashSet<>();
	/** One who has yielded to a player, and until when they kneel. */
	private record Begging(UUID player, long until) {
	}

	private static final Map<Mob, Begging> BEGGING = new IdentityHashMap<>();
	/** The people who've had their chance to yield this fight (cleared once they're well again). */
	private static final Set<UUID> ROLLED = new HashSet<>();

	private Yielding() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Yielding::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F) {
				beaten(entity, source);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Yielding::allowDamage);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			KNELT.remove(handler.getPlayer().getUUID());
			LAST.remove(handler.getPlayer().getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LAST.clear();
			KNELT.clear();
			BEGGING.clear();
			ROLLED.clear();
			STAGED.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!KneelCall.held(player)) {
					KNELT.remove(player.getUUID());
				} else if (KNELT.add(player.getUUID())) {
					giveUp(player);
				}
			}
			if (server.getTickCount() % 200 == 0) {
				ROLLED.removeIf(id -> {
					for (ServerLevel level : server.getAllLevels()) {
						if (level.getEntity(id) instanceof LivingEntity e && e.isAlive()) {
							return e.getHealth() > e.getMaxHealth() * BEATEN * 2.0F;
						}
					}
					return true;
				});
			}
		}
		if (!BEGGING.isEmpty()) {
			for (Map.Entry<Mob, Begging> e : new ArrayList<>(BEGGING.entrySet())) {
				kneel(server, e.getKey(), e.getValue());
			}
		}
	}

	// ---- you yield -------------------------------------------------------------------------------------------------

	/** {@code player} has knelt: if people are fighting them (not in training), they yield to the nearest. */
	private static void giveUp(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || Downed.isDowned(player) || TrainingPartners.busy(player.getUUID())
			|| GuardDrills.busy(player.getUUID()) || Duels.busy(player.getUUID())) {
			return;
		}
		List<Mob> foes = foes(level, player);
		if (foes.isEmpty()) {
			return;
		}
		Mob foe = foes.getFirst();
		Speech.say(level, player, Component.translatable("yield.jaymoskingdoms.you." + level.getRandom().nextInt(LINES)), Speech.WHITE, HEARD);
		if (foe.getUUID().equals(LAST.get(player.getUUID()))) {
			// (not to the same foe twice in a row)
			say(level, player, foe, "again", Speech.RED);
			return;
		}
		if (refuses(foe)) {
			if (Temperaments.humanoid(foe)) {
				say(level, player, foe, "refuse", Speech.RED);
			} else {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.yield.no_mercy").withStyle(ChatFormatting.RED));
			}
			return;
		}
		LAST.put(player.getUUID(), foe.getUUID());
		if (Downed.isGuard(foe)) {
			Faction f = Theft.lawAt(level, foe.blockPosition());
			if (f != null && Theft.wanted(player, f.id()) && foe instanceof PathfinderMob guard) {
				// (wanted here: taken in, as one who yielded)
				say(level, player, foe, "guard_take", Speech.YELLOW);
				standDown(level, player, foe, foes);
				Hearings.takeIn(level, player, f, guard, null, true);
				return;
			}
			int fined = Currencies.fine(level.getServer(), player, f, FINE);
			Speech.tell(level, foe, player, Component.translatable("yield.jaymoskingdoms.guard_fine." + level.getRandom().nextInt(LINES),
				Money.text(f, fined * 1000L)), Speech.YELLOW);
			standDown(level, player, foe, foes);
			return;
		}
		if (bandit(foe)) {
			long taken = Money.chargeUpTo(player, null, ROB_MILLI);
			if (taken > 0L) {
				NpcPockets.receive(level, foe, PurseContents.contentsOf(Currency.SILVER, taken));
				say(level, player, foe, "bandit_purse", Speech.YELLOW);
			} else {
				List<ItemStack> gear = TakenGear.takeFrom(player, ROB_GEAR);
				TakenGear.keep(level, foe, gear, player.getUUID(), CharacterNames.nameOf(player).getString());
				say(level, player, foe, gear.isEmpty() ? "bandit_nothing" : "bandit_gear", Speech.YELLOW);
			}
			standDown(level, player, foe, foes);
			return;
		}
		say(level, player, foe, "accept", Speech.WHITE);
		standDown(level, player, foe, foes);
	}

	/** The people (and things) fighting {@code player} near them, nearest first. */
	private static List<Mob> foes(ServerLevel level, ServerPlayer player) {
		List<Mob> foes = new ArrayList<>(level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FOE_RANGE), m -> m.isAlive()
			&& !Downed.isDowned(m) && !BEGGING.containsKey(m)
			&& (m.getTarget() == player || Comrades.target(m) == player || Retaliation.brawlingWith(m, player))));
		foes.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(player)));
		return foes;
	}

	/** Whether {@code foe} won't take a surrender: a monster, an orc, a goblin, an illager or a barbarian camp's. */
	static boolean refuses(Mob foe) {
		if (!Temperaments.humanoid(foe) || foe instanceof AbstractIllager || Orcs.isOrc(foe) || Goblins.isGoblin(foe)) {
			return true;
		}
		if (foe instanceof Enemy && !(foe instanceof Worker)) {
			return true;
		}
		return Barbarians.isCampVillager(foe) && !bandit(foe);
	}

	/** Bandits, looters and pirates: they take what you have. */
	static boolean bandit(Mob foe) {
		return NpcDodge.bandit(foe) || Looters.is(foe) || Pirates.isPirate(foe);
	}

	/** {@code foe} took {@code player}'s yield: they and their side near {@code player} let the fight go. */
	private static void standDown(ServerLevel level, ServerPlayer player, Mob foe, List<Mob> foes) {
		for (Mob m : foes) {
			if (m != foe && (m.distanceTo(player) > SIDE_RANGE || !sameSide(m, foe))) {
				continue;
			}
			Retaliation.letGo(player, level, m);
			if (!Downed.isGuard(m)) {
				Hails.parleyTaken(m, player);
			}
			Hails.settle(m, player);
			PowersCompat.calmedBy(m, player);
			m.setTarget(null);
			m.setAggressive(false);
		}
	}

	private static boolean sameSide(Mob a, Mob b) {
		if (Downed.isGuard(a) && Downed.isGuard(b)) {
			return true;
		}
		if (a instanceof Worker wa && b instanceof Worker wb && wa.factionId() >= 0) {
			return wa.factionId() == wb.factionId();
		}
		return bandit(a) && bandit(b);
	}

	// ---- they yield ------------------------------------------------------------------------------------------------

	/** {@code entity} was hurt by {@code source}: one of the people a player beats may yield to them. */
	private static void beaten(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof Mob mob) || !(source.getEntity() instanceof ServerPlayer player) || !(mob.level() instanceof ServerLevel level)
			|| !mob.isAlive() || Downed.isDowned(mob) || mob.getHealth() > mob.getMaxHealth() * BEATEN || BEGGING.containsKey(mob)
			|| !ROLLED.add(mob.getUUID()) || !mayYield(mob, player)) {
			return;
		}
		float chance = Math.min(YIELD_MOST, HolsterCalm.calming(Temperaments.of(mob)) + YIELD_EXTRA);
		if (level.getRandom().nextFloat() >= chance) {
			return;
		}
		STAGED.remove(mob.getUUID());
		BEGGING.put(mob, new Begging(player.getUUID(), level.getGameTime() + KNEELS));
		Retaliation.letGo(player, level, mob);
		mob.setTarget(null);
		mob.setAggressive(false);
		mob.stopUsingItem();
		mob.getNavigation().stop();
		mob.setPose(Pose.CROUCHING);
		say(level, player, mob, "npc.beg", Speech.YELLOW);
	}

	/** Whether {@code mob} is one who might yield to {@code player}: one of the people, not the law, not in training or a tale. */
	private static boolean mayYield(Mob mob, ServerPlayer player) {
		return Temperaments.humanoid(mob) && !mob.isBaby() && !refuses(mob) && !Downed.isGuard(mob) && !Captives.bound(mob)
			&& !TrainingPartners.training(mob, player) && !TrainingPartners.busy(mob.getUUID()) && !GuardDrills.busy(mob.getUUID())
			&& !Duels.busy(mob.getUUID()) && !ValorFolk.sparring(mob, player) && !TaleCast.yielded(mob) && !mob.hasAttached(TaleCast.CAST);
	}

	/** The kneeling whose moment has been staged for whoever beat them ({@link #stage}). */
	private static final Set<UUID> STAGED = new HashSet<>();
	/** How long they kneel before the talk opens on them (ticks), and nobody else after you this near while it does. */
	private static final int STAGE_AFTER = 24;
	private static final double STAGE_CLEAR = 16.0;

	/**
	 * (Andy's pick, 2026-12-27: sparing and finishing staged, in place of the quick wheel) The camera comes in on the one who
	 * yielded and they ask it of you: let them go, turn out their pockets, or finish it. Only once nobody else is fighting
	 * you; walk off, or shut it, and they kneel on till the time runs out, the hails as they were.
	 */
	private static void stage(ServerLevel level, ServerPlayer player, Mob mob, Begging b) {
		if (level.getGameTime() < b.until() - KNEELS + STAGE_AFTER || STAGED.contains(mob.getUUID()) || player.distanceTo(mob) > Menus.REACH
			|| Menus.asking(player) || StoryScenes.playing(player) || Downed.isDowned(player)
			|| !level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(STAGE_CLEAR), m -> m != mob && m.isAlive() && m.getTarget() == player).isEmpty()) {
			return;
		}
		STAGED.add(mob.getUUID());
		Menus.askNow(player, mob, Component.translatable("yield.jaymoskingdoms.stage.ask." + level.getRandom().nextInt(LINES)), List.of(), List.of(
			Menus.Choice.of(Weighs.kind(Component.translatable("yield.jaymoskingdoms.stage.spare")), p -> hailed(level, p, mob, Hails.Act.YIELD_SPARE)),
			Menus.Choice.of(Component.translatable("yield.jaymoskingdoms.stage.rob"), p -> hailed(level, p, mob, Hails.Act.YIELD_ROB)),
			Menus.Choice.of(Weighs.cruel(Component.translatable("yield.jaymoskingdoms.stage.finish")), p -> finish(level, p, mob))));
	}

	/** The end of one who had yielded, by {@code player}'s own hand. */
	private static void finish(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!begs(player, mob) || !mob.isAlive()) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		mob.setInvulnerableTime(0);
		mob.hurtServer(level, level.damageSources().playerAttack(player), mob.getMaxHealth() * 20.0F);
	}

	/** One who yielded, kneeling: held there till spared (by you, the time running out, or your going). */
	private static void kneel(MinecraftServer server, Mob mob, Begging b) {
		ServerPlayer player = server.getPlayerList().getPlayer(b.player());
		if (!mob.isAlive() || Downed.isDowned(mob) || !(mob.level() instanceof ServerLevel level)) {
			BEGGING.remove(mob);
			return;
		}
		if (player == null || player.level() != level || player.distanceTo(mob) > LEFT || level.getGameTime() > b.until()) {
			BEGGING.remove(mob);
			getUp(mob);
			if (player != null && player.level() == level) {
				Hails.settle(mob, player);
				PowersCompat.calmedBy(mob, player);
			}
			return;
		}
		if (mob.getTarget() != null) {
			mob.setTarget(null);
		}
		mob.setAggressive(false);
		mob.getNavigation().stop();
		mob.setDeltaMovement(0.0, Math.min(0.0, mob.getDeltaMovement().y), 0.0);
		if (mob.getPose() != Pose.CROUCHING) {
			mob.setPose(Pose.CROUCHING);
		}
		mob.getLookControl().setLookAt(player);
		stage(level, player, mob, b);
	}

	private static void getUp(Mob mob) {
		if (mob.getPose() == Pose.CROUCHING) {
			mob.setPose(Pose.STANDING);
		}
	}

	/** A blow on one who has yielded, by the one they yielded to: the end of their begging, and a cruelty. */
	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (BEGGING.isEmpty() || !(victim instanceof Mob mob)) {
			return true;
		}
		Begging b = BEGGING.get(mob);
		if (b != null && source.getEntity() instanceof ServerPlayer player && player.getUUID().equals(b.player())) {
			BEGGING.remove(mob);
			getUp(mob);
			Karma.malice(player, STRUCK_MALICE, "struck_yielded");
		}
		return true;
	}

	/** Whether {@code who} has yielded to {@code player} and kneels just now. */
	static boolean begs(ServerPlayer player, LivingEntity who) {
		Begging b = who instanceof Mob mob ? BEGGING.get(mob) : null;
		return b != null && b.player().equals(player.getUUID());
	}

	/** The hail acts for one who has yielded to {@code player}: spare them, or rob them. */
	public static long offered(ServerPlayer player, LivingEntity who) {
		return begs(player, who) ? Hails.Act.YIELD_SPARE.hiBit() | Hails.Act.YIELD_ROB.hiBit() : 0L;
	}

	/** {@code mob} hears {@code act} from {@code player}; false if it isn't one of these. */
	public static boolean hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		if (act != Hails.Act.YIELD_SPARE && act != Hails.Act.YIELD_ROB) {
			return false;
		}
		if (!begs(player, mob)) {
			return true;
		}
		BEGGING.remove(mob);
		getUp(mob);
		if (act == Hails.Act.YIELD_ROB) {
			PurseContents coins = NpcPockets.take(level, mob, Long.MAX_VALUE);
			if (!coins.isEmpty()) {
				for (Map.Entry<Currency, Integer> e : coins.held().entrySet()) {
					Currencies.give(player, e.getKey(), e.getValue());
				}
				say(level, player, mob, "npc.robbed", Speech.YELLOW);
			} else if (!mob.getMainHandItem().isEmpty()) {
				ItemStack weapon = mob.getMainHandItem().copy();
				mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				if (!player.getInventory().add(weapon)) {
					player.drop(weapon, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				say(level, player, mob, "npc.weapon", Speech.YELLOW);
			} else {
				say(level, player, mob, "npc.nothing", Speech.YELLOW);
			}
		} else {
			Karma.light(player, SPARED_LIGHT, "spared");
			say(level, player, mob, "npc.spared", Speech.WHITE);
		}
		Hails.settle(mob, player);
		PowersCompat.calmedBy(mob, player);
		return true;
	}

	private static void say(ServerLevel level, ServerPlayer player, Mob who, String key, int color) {
		Speech.tell(level, who, player, Component.translatable("yield.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES)), color);
	}
}
