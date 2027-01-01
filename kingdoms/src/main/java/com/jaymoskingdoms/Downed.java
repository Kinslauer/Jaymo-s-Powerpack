package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.BeltPouch;
import com.jaymoskingdoms.fight.tactics.DualBlades;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.Sidearms;
import com.jaymoskingdoms.forms.FriendlyBouts;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.player.gear.WornGear;
import com.jaymoskingdoms.player.training.TrainingPartners;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.73) Guards aren't killed where they stand: the blow that would kill one of a realm's guards or archers puts them
 * down instead; a player can take the weapons out of their hands (right-click), but nothing else. (0.7.84) Andy:
 * "villagers should try to help others that are downed, and they can all be downed now, unless decapitated": every
 * villager and the settlements' own folk (not their rulers) go down, and the folk about look after their own: a grown
 * villager near a downed one, not afraid or fighting, comes over, kneels and tends them, and after {@link #TEND_TICKS} at
 * their side has them back on their feet (a player's hit while they tend starts it over).
 * <p>
 * (0.7.98) Andy (2026-10-19): "remove our downed system for a universal one". The downed state itself (going down, the
 * AI hold, bleeding out, wounds, the food revive, carrying, the pose) has moved into Jaymo's Powers' Wounds
 * ({@code core/wounds/Downed}), for players and tamed animals too. Kingdoms never compiles against Powers: it reads the
 * state from the scoreboard tag {@link #DOWNED_TAG}, marks which of its folk may go down with {@link #DOWNABLE_TAG} (when
 * they're hurt), and asks for a tended one to get up with {@link #REVIVE_TAG}. What stays here is what only Kingdoms
 * knows: who its folk are, the tending, disarming a downed guard, and (in {@code Rearm}, {@code Pickpocket},
 * {@code ShutIn}, {@code Routines}, {@code Workers}) its folk leaving the downed alone. Without Powers, its folk simply
 * die.
 * <p>
 * (0.7.102) Andy (2026-10-20): "I dont want any modern medicine". The tending is a bandaging now: when it's done the body
 * is tagged {@link #BANDAGED_TAG} as well, and Powers stops its bleeding and gives it a bandage's heal.
 * <p>
 * (0.7.453) Andy (2026-10-31): "mounted guards should dismount to revive, right now they just walk into you perpetually".
 * A rider may come to help: he rides over, gets down {@link #DISMOUNT_REACH} off, tends them on foot while his horse
 * waits, and climbs back up when he's done (or called away). The horse he left is kept for him meanwhile: no other
 * rider takes it and a lent one doesn't vanish ({@link #waiting}).
 * <p>
 * Tiv (2026-11-08): "When players are downed they should not still be attacked by villagers, guards, or those that have
 * them captive ... death is real and close." Those who'd leave a body on the ground ({@link #holdsFire}) don't take a
 * downed player for a target, and a blow of theirs already on its way doesn't land; whatever hunts the downed is as
 * deadly as ever.
 */
public final class Downed {
	/** (0.7.84) Help: how far a villager comes to tend a downed one, how often one is looked for, how close is at their side, how long tending takes (ticks). */
	static final double HELP_RANGE = 24.0, TEND_REACH = 1.8;
	static final int HELP_LOOK_TICKS = 20, TEND_TICKS = 200;
	static final float HELP_SPEED = 0.8F;
	/** (0.7.453) A mounted helper gets down this near the downed one (blocks), and climbs back on a horse no farther off than this. */
	static final double DISMOUNT_REACH = 4.0, REMOUNT_REACH = 10.0;
	/** (0.7.181) A downed player is tended where their reputation is above this. */
	static final int HELP_PLAYER_REP = 0;
	/** (0.7.98) How far round each player the downed are looked for, to be tended (blocks). */
	static final double LOOK_AROUND = 64.0;

	/** (0.7.98) Jaymo's Powers' scoreboard tags: on the downed; on what may go down; on a tended one to get up. */
	public static final String DOWNED_TAG = "jaymospowers_downed", DOWNABLE_TAG = "jaymospowers_downable", REVIVE_TAG = "jaymospowers_revive";
	/**
	 * (0.7.102) Jaymo's Powers' tag on a body a villager has bandaged: Powers takes it off, stops that body's bleeding and
	 * gives it a linen bandage's heal (Wounds phase 4).
	 */
	public static final String BANDAGED_TAG = "jaymospowers_bandaged";
	/** Powers' mark on one whose death is being let come (given up, bled out, an execution: its {@code Downed.FINISHING_TAG}). */
	public static final String FINISHING_TAG = "jaymospowers.finishing";
	/**
	 * On one whose weapons a player took ({@link #disarm}): from then on they hold only what they own (an MCA villager's
	 * pack), so nothing hands them a fresh blade or shield out of thin air for the next tap to take again.
	 */
	public static final String DISARMED_TAG = "jaymoskingdoms.disarmed";
	/** Our hurt listener runs before everyone else's (Powers' takes a player's blow on the downed, and stops it there). */
	private static final Identifier EARLY = JaymosKingdoms.id("downed_early");

	/** (0.7.84) Who's tending each downed one, and how long they've been at it (ticks). Not saved. */
	private static final class Tending {
		final Villager helper;
		int ticks;
		/** (0.7.453) The horse they got down from to tend them, waiting to be ridden again. */
		@Nullable AbstractHorse horse;
		/** What they're doing about danger round the body first, if any ({@link Rescue}): carrying them off, or fighting. */
		Rescue.@Nullable Job job;
		/** Ticks at their side, for looking round for danger; whether they've fed a starving player yet. */
		int watch;
		boolean fed;
		/** Andy's pick: one who knows and likes the player hurries to them. */
		boolean friend;

		Tending(Villager helper) {
			this.helper = helper;
		}
	}

	private static final Map<LivingEntity, Tending> TENDED = new WeakHashMap<>();
	/** The villagers tending someone just now. */
	private static final Map<Villager, LivingEntity> HELPING = new WeakHashMap<>();
	/** (0.7.453) Horses waiting while their riders tend someone downed. */
	private static final Map<AbstractHorse, Villager> WAITING = new WeakHashMap<>();
	/**
	 * "player/helper" → the game tick till which the downed player has told that helper to leave them be ("I can manage",
	 * "Leave me": Andy's picks b2, f4, {@link BubbleTalk}). Not saved.
	 */
	private static final Map<String, Long> DECLINED = new HashMap<>();
	/** The downed whose hands a player emptied: kept empty till they come to. Not saved. */
	private static final Map<Mob, Boolean> EMPTIED = new WeakHashMap<>();

	private Downed() {
	}

	static void register() {
		// (0.7.459) righteous guards arrest the downed rather than execute them (Powers' MobExecutions)
		PowersCompat.spareRighteousGuards();
		PowersCompat.guardsFinishMonsters();
		// (0.7.623) Powers' Yank and stuns knock an armoured ogre's shield off
		PowersCompat.ogreShields();
		// (0.7.543) and an executioner left with no one under it says so
		PowersCompat.tellPerplexed();
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(EARLY, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(EARLY, (entity, source, amount) -> {
			if (!(entity.level() instanceof ServerLevel)) {
				return true;
			}
			if (isDowned(entity)) {
				// (Andy, 2026-12-17: "i did give up 3 times and nothing happened") not a death they let come: giving up and
				// bleeding out on the brink are dealt as a last blow from whoever felled them, and a captor who felled them
				// held it back every time, so the bar filled and emptied with them still lying there (Powers' finishing tag)
				if (source.getEntity() instanceof Mob mob && !entity.entityTags().contains(FINISHING_TAG) && holdsFire(mob, entity)) {
					// (Tiv: they leave a downed player lying there) a swing or an arrow already on its way lands for nothing,
					// here, before Powers' three-heart blow could finish them; and it lets go of them
					letGo(mob, entity);
					return false;
				}
				Tending tending = TENDED.get(entity);
				if (tending != null && source.getEntity() instanceof Player) {
					// (a player's blow: whoever was tending them starts over)
					tending.ticks = 0;
				}
				return true;
			}
			// (0.7.98) which of ours go down, should this blow kill: Powers reads the mark
			boolean mark = downable(entity);
			if (mark != entity.entityTags().contains(DOWNABLE_TAG)) {
				if (mark) {
					entity.addTag(DOWNABLE_TAG);
				} else {
					entity.removeTag(DOWNABLE_TAG);
				}
			}
			return true;
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			// (sneak + use held on the downed is Powers' revive, a plain hold its drag; both only watch the click)
			if (!(entity instanceof Mob body) || !isDowned(body) || player.isSpectator() || player.isShiftKeyDown() || !disarmable(body)) {
				return InteractionResult.PASS;
			}
			if (!world.isClientSide() && !ours(body) && !armed(body) || PowersCompat.bodyMenu()) {
				// (with Powers, its catch-all swallows the click once its body menu has seen it)
				return InteractionResult.PASS;
			}
			// (swallowed here, so a downed villager's screen doesn't open, and neither hand gets at their pockets)
			return InteractionResult.SUCCESS;
		});
		// Andy (2026-11-20): "there needs to be a context menu on right click for lifting, pickpocketing, reviving, untying".
		// The weapons come out from Powers' body menu (a tap of use on them), so a hold still drags the body
		PowersCompat.bodyOption("disarm", 60, (player, entity) -> entity instanceof Mob body && isDowned(body) && disarmable(body)
			&& (ours(body) || armed(body)), (player, entity) -> {
				disarm(player, (Mob) entity);
				return false;
			});
		// Andy (2026-11-25): "the downed loot screen should have a harness section". Their harness comes off on a screen of its
		// own for someone still alive and down (DownedHarnessMenu); once they are dead it is on the body's loot screen (Kitchen's).
		PowersCompat.bodyOption("harness", 65, (player, entity) -> entity instanceof Mob body && isDowned(body) && disarmable(body)
			&& Harness.worn(body).stream().anyMatch(piece -> !piece.isEmpty()), (player, entity) -> {
				DownedHarnessMenu.open(player, (Mob) entity);
				return false;
			});
		ServerTickEvents.END_SERVER_TICK.register(Downed::tick);
	}

	/** One of a realm's guards or archers: its folk, a villager in its service, or a villager in that job. */
	public static boolean isGuard(LivingEntity entity) {
		if (entity instanceof Worker w && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER)) {
			return true;
		}
		if (entity instanceof Villager v && !v.isBaby()) {
			String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
			return job.equals("guard") || job.equals("archer");
		}
		return false;
	}

	/**
	 * (0.7.84) Whether the blow that would kill {@code entity} downs it instead: any villager, (0.7.132) any of Kingdoms'
	 * folk. (0.7.98) Marked for Powers with {@link #DOWNABLE_TAG}; Powers itself downs every humanoid.
	 */
	public static boolean downable(LivingEntity entity) {
		// (0.7.132) Andy: "ALL HUMANOIDS go down, if they werent decapitated or otherwise prevented from the downstate":
		// rulers, orcs, raiders, barbarians and looters too (Powers downs every humanoid; the mark is for its other checks)
		return isGuard(entity) || entity instanceof Villager || entity instanceof Folk;
	}

	/** (0.7.132) Someone villagers would tend: a villager, or a settlement's own folk (not a ruler, orc, raider or barbarian). */
	private static boolean kin(LivingEntity body) {
		if (campMember(body)) {
			// (0.7.184) a camp's own are tended by the camp's own villagers (see sameSide)
			return true;
		}
		if (body instanceof Villager || isGuard(body)) {
			return true;
		}
		if (body instanceof Folk folk && !Orcs.isOrc(folk) && body.level() instanceof ServerLevel level) {
			Folk.Role role = Folk.role(folk.role());
			if (role != null && role.leader() || Assault.attacker(folk)) {
				return false;
			}
			Faction f = Factions.get(level.getServer(), folk.factionId());
			return f != null && f.type() != FactionType.BARBARIAN;
		}
		return false;
	}

	/**
	 * (0.7.184) A barbarian camp's or pirate cove's own: its MCA villagers, and its raiders and crews as folk (not a chief,
	 * a captain, an orc or a goblin).
	 */
	private static boolean campMember(LivingEntity body) {
		if (Barbarians.isCampVillager(body)) {
			return true;
		}
		return body instanceof Folk folk && (folk.role() == Folk.BARBARIAN || Pirates.isPirate(folk.role()) && folk.role() != Pirates.CAPTAIN);
	}

	/**
	 * (0.7.184) Who tends whom: a realm's villagers their own side, a camp's villagers only their own camp's; neither
	 * crosses over.
	 */
	private static boolean sameSide(Villager helper, LivingEntity body) {
		boolean campHelper = Barbarians.isCampVillager(helper);
		if (campHelper != campMember(body)) {
			return false;
		}
		if (!campHelper) {
			return true;
		}
		int camp = body instanceof Worker w ? w.factionId() : -2;
		return helper instanceof Worker hw && hw.factionId() == camp;
	}

	/**
	 * (0.7.181) Andy (2026-10-24): "guards and villagers should help players up as long as they are above 0 rep": a
	 * downed player whose reputation with the settlement they lie in (its land, or a seat within a village's reach) is
	 * above {@link #HELP_PLAYER_REP}. (0.7.186) That's now the dutiful villager's way: whether each one comes is their
	 * temperament's to say ({@link Temperaments#helpsPlayer}): the kindhearted help anyone, in the wild too; the
	 * spiteful only a friend.
	 */
	private static boolean helpable(ServerPlayer player) {
		return !player.isCreative() && !player.isSpectator();
	}

	/** (0.7.98) Ours to disarm: a villager or one of our folk (not a downed player or someone's dog). Server side. */
	private static boolean ours(LivingEntity body) {
		// (and a downed illager: IllagerTalk counts it disarmed once its hands are empty)
		return body instanceof Villager || body.entityTags().contains(DOWNABLE_TAG) || IllagerTongue.speaker(body);
	}

	/**
	 * Andy (2026-11-19): "you should be able to take their bows". Anyone downed can have their weapons taken, not only our
	 * own folk ({@link #ours}): a bandit, a skeleton, a pillager, a zombie with a blade, anything that goes down with
	 * something in its hands or arrows at its back. Not one that belongs to someone (a tamed animal).
	 */
	private static boolean disarmable(Mob body) {
		return ours(body) || !(body instanceof net.minecraft.world.entity.OwnableEntity owned && owned.getOwner() != null);
	}

	/**
	 * Whether {@code body} still has anything to take: something in either hand, a shield or blade on its back
	 * ({@link DualBlades#backGear}), or arrows ({@link MobAmmo#quiver}).
	 */
	private static boolean armed(Mob body) {
		return !body.getMainHandItem().isEmpty() || !body.getOffhandItem().isEmpty() || DualBlades.backGear(body.getItemBySlot(EquipmentSlot.BODY))
			|| MobAmmo.quiver(body) > 0 || !NpcPockets.has(body) && !Sidearms.belt(body).isEmpty() || Holsters.has(body);
	}

	/** Someone of the settlement is tending {@code body} just now ({@link FieldMedics} leaves them to it). */
	public static boolean tended(LivingEntity body) {
		return TENDED.containsKey(body);
	}

	/** Who is tending {@code body} just now, or null. */
	static @Nullable Villager tender(LivingEntity body) {
		Tending tending = TENDED.get(body);
		return tending == null ? null : tending.helper;
	}

	/**
	 * (Andy's picks b2, f4) The downed {@code player} calls "Help me" to {@code v}: they come, if they're free to and their
	 * nature has them help ({@link Temperaments#helpsPlayer}), and no one else is at it already. True when {@code v} is
	 * tending them now (or was already).
	 */
	static boolean summon(ServerLevel level, ServerPlayer player, Villager v) {
		DECLINED.remove(declineKey(player, v));
		Tending tending = TENDED.get(player);
		if (tending != null) {
			return tending.helper == v;
		}
		if (!isDowned(player) || !helpable(player) || !canHelp(v, player) || HELPING.containsKey(v) || FieldMedics.claimed(player)
			|| PowersCompat.isCarried(player) || player.entityTags().contains(REVIVE_TAG)
			|| !Temperaments.helpsPlayer(level, v, player, Temperaments.placeOf(level.getServer(), level, player))) {
			return false;
		}
		tendBy(level, player, v, player);
		return true;
	}

	/**
	 * (Andy's picks b2, f4) The downed {@code player} told {@code who} to leave them be, for {@code ticks}: if {@code who} was
	 * tending them they step back, and they don't come again till then (others still may).
	 */
	static void decline(ServerPlayer player, LivingEntity who, long ticks) {
		if (DECLINED.size() > 4096) {
			long now = player.level().getGameTime();
			DECLINED.values().removeIf(until -> until <= now);
		}
		DECLINED.put(declineKey(player, who), player.level().getGameTime() + ticks);
		Tending tending = TENDED.get(player);
		if (tending != null && tending.helper == who) {
			untend(player);
		}
	}

	/** {@code body} (a player) told {@code v} to leave them be, and that holds still. */
	private static boolean declined(LivingEntity body, LivingEntity v) {
		Long until = DECLINED.isEmpty() ? null : DECLINED.get(declineKey(body, v));
		return until != null && until > body.level().getGameTime();
	}

	private static String declineKey(LivingEntity body, LivingEntity v) {
		return body.getUUID() + "/" + v.getUUID();
	}

	/** (Andy's pick b2, "Watch out") whoever tends {@code body} looks round for danger at once. */
	static void lookRound(LivingEntity body) {
		Tending tending = TENDED.get(body);
		if (tending != null) {
			tending.watch = 0;
		}
	}

	/** (0.7.84) {@code v} is tending someone downed just now. */
	public static boolean helping(LivingEntity v) {
		return v instanceof Villager villager && HELPING.containsKey(villager);
	}

	/**
	 * Tiv (2026-11-08): whether {@code attacker} leaves the downed player {@code body} lying there rather than finish them,
	 * in a war, in the wild or at sea as much as at home:
	 * <ul>
	 * <li>their captors, while they're held in a camp's shackle ({@link #heldCaptive}), even after they've acted up (but not
	 * once they've done it too often: {@link CaptiveConduct#doomed});</li>
	 * <li>a settlement's people ({@link HeldBack#townsperson}): every grown villager (MCA's guards and rulers too), the
	 * realms' guards and archers, the sworn, and the settled factions' folk;</li>
	 * <li>iron golems, and clockwork golems but a dungeon's rogue one;</li>
	 * <li>(Andy, 2026-11-19) a barbarian camp's people, who take a downed player alive to their camp ({@link TakenAlive}).</li>
	 * </ul>
	 * Not those who hunt: monsters, illagers, a camp's other people (pirates, greenskins, ogres), outlaws (looters,
	 * assassins, the masked: {@link Outlaws#is}) and a vampire at night. They don't take a downed player for a target
	 * ({@code ThrallTargetMixin}, {@code McaGuardFoesMixin}) and their blows don't land ({@link #register}). Powers'
	 * execution is still for a hothead alone, by the town's law ({@link HeldBack#spares}). Server side.
	 */
	public static boolean holdsFire(LivingEntity attacker, LivingEntity body) {
		if (!(attacker instanceof Mob mob) || !(body instanceof ServerPlayer player) || !isDowned(player)) {
			return false;
		}
		if (heldCaptive(mob, player) || TakenAlive.spares(mob, player)) {
			return true;
		}
		if (AwakenedStrangers.finishing(mob, player)) {
			// (a spiteful awakened stranger who beat them, finishing it)
			return false;
		}
		if (mob instanceof IronGolem) {
			return !(mob instanceof ClockworkGolem clockwork && clockwork.rogue());
		}
		if (!HeldBack.townsperson(mob) || Outlaws.is(mob) || Captors.sentient(mob)) {
			return false;
		}
		return !(Vampires.isVampire(mob) && Vampires.night(mob.level().getOverworldClockTime()));
	}

	/**
	 * {@code mob} is one of the captors of {@code body}, a player held in a camp's shackle: anyone who takes captives, or
	 * that camp's own people ({@link CaptiveConduct#captor}). They took them alive and keep them so; one who slipped
	 * their chains is hunted as before. Powers' executions ask it too ({@link PowersCompat#spareRighteousGuards}).
	 */
	static boolean heldCaptive(Mob mob, LivingEntity body) {
		// (Andy, 2026-11-14) all but one who broke their rules once too often: that one they finish (CaptiveConduct#doomed)
		return body instanceof ServerPlayer player && StoryHard.shackled(player) && !CaptiveConduct.doomed(player)
			&& CaptiveConduct.captor(mob, StoryHard.shackleCamp(player));
	}

	/** {@code mob} lets go of downed {@code body}: no longer its target. */
	public static void letGo(Mob mob, LivingEntity body) {
		if (mob.getTarget() == body) {
			mob.setTarget(null);
		}
		// (as Rulers.target: a brain without the memory throws on getMemory)
		if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
			&& mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == body) {
			mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
	}

	/** (0.7.98) Down, by Jaymo's Powers' tag. Server side only (scoreboard tags aren't sent to the clients). */
	public static boolean isDowned(Entity entity) {
		return entity.entityTags().contains(DOWNED_TAG);
	}

	/**
	 * (0.7.98) The tending, every tick: whoever is at it carries on; and every {@link #HELP_LOOK_TICKS}, the downed near
	 * any player (where the world is awake) are looked over for someone to come and tend them.
	 */
	private static void tick(MinecraftServer server) {
		if (!EMPTIED.isEmpty()) {
			for (Mob body : new ArrayList<>(EMPTIED.keySet())) {
				if (!body.isAlive() || body.isRemoved() || !isDowned(body)) {
					EMPTIED.remove(body);
					continue;
				}
				// (whatever put something back in a downed one's hands made it from nothing: it goes, so it can't be taken twice)
				body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				body.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			}
		}
		if (!TENDED.isEmpty()) {
			for (Map.Entry<LivingEntity, Tending> e : new ArrayList<>(TENDED.entrySet())) {
				LivingEntity body = e.getKey();
				if (!(body.level() instanceof ServerLevel level) || !body.isAlive() || body.isRemoved() || !isDowned(body)) {
					untend(body);
					continue;
				}
				if (tend(level, body, e.getValue())) {
					// (Powers gets them up on their next tick; (0.7.102) and sees to the bandaging: their bleeding stops)
					body.addTag(REVIVE_TAG);
					body.addTag(BANDAGED_TAG);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, body.getX(), body.getY() + 0.8, body.getZ(), 10, 0.4, 0.4, 0.4, 0.0);
				}
			}
		}
		if (server.getTickCount() % HELP_LOOK_TICKS != 0) {
			return;
		}
		List<Mob> seen = new ArrayList<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			if (player.isAlive() && isDowned(player) && !TENDED.containsKey(player)) {
				// (0.7.181) a downed player: (0.7.186) whoever's nature has them come over
				findHelper(level, player);
				Temperaments.jeer(level, player);
			}
			for (Mob body : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LOOK_AROUND),
				m -> m.isAlive() && isDowned(m) && !TENDED.containsKey(m))) {
				if (!seen.contains(body)) {
					seen.add(body);
					findHelper(level, body);
				}
			}
		}
	}

	/**
	 * (0.7.84) Someone comes to tend a downed {@code body}: the nearest grown villager free to (not downed, afraid,
	 * fighting, asleep or tending another) walks over.
	 */
	private static void findHelper(ServerLevel level, LivingEntity body) {
		// (0.7.132) only their own are tended: villagers and a settlement's folk, not a looter, a raider or a downed monster;
		// (0.7.181) and players the settlement thinks well of; (0.7.186) or, either way, whomever a helper's temperament
		// has them tend (Temperaments)
		// (Andy, 2026-11-12) nor one someone is carrying: whoever carries them is seeing to them
		if (body.isPassenger() || body.isOnFire() || PowersCompat.isCarried(body) || body.entityTags().contains(REVIVE_TAG) || body instanceof ServerPlayer p && !helpable(p)
			|| FieldMedics.claimed(body) || Swoons.fresh(body)) {
			// (Andy's pick r6: one who's just swooned in front of a player is the player's to see to first, for a little)
			return;
		}
		ServerPlayer player = body instanceof ServerPlayer p ? p : null;
		if (player != null && Unmasking.awaits(player)) {
			// (0.7.473) masked in town: nobody decides anything till the guards have seen who it is
			return;
		}
		Faction place = player == null ? null : Temperaments.placeOf(level.getServer(), level, player);
		boolean kin = player == null && !Looters.is(body) && kin(body);
		if (player == null && !kin && !Temperaments.humanoid(body)) {
			// (a downed animal or monster: nobody's)
			return;
		}
		Villager helper = null;
		double best = Double.MAX_VALUE;
		double reach = HELP_RANGE * Temperaments.RANGE_KIND / 100.0;
		// (Andy, 2026-12-09, his downed-rescue pick) one who ran from them for danger comes back first, once it's clear
		// (Andy's pick r1, 2026-12-18) and never one of the side that downed a player while that fight is on (DownedFoes)
		if (Rescue.runner(level, body) instanceof Villager back && canHelp(back, body) && !HELPING.containsKey(back) && !declined(body, back)
			&& (player != null ? !DownedFoes.keepsAway(level, back, player) && Temperaments.helpsPlayer(level, back, player, place)
				: Temperaments.tendsMob(level, back, body, kin))) {
			helper = back;
			best = -Double.MAX_VALUE;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, body.getBoundingBox().inflate(reach), v -> canHelp(v, body) && !HELPING.containsKey(v)
			&& Rescue.mayReturn(level, v, body) && !declined(body, v))) {
			double d = v.distanceToSqr(body);
			double range = Temperaments.helpRange(v);
			// (temperament picks) the kindhearted and the brave come first; (Andy, 2026-12-09) and before any of them,
			// someone who knows and likes the player
			double rank = player != null ? TemperamentWays.helperRank(v, d) - (friend(v, player) ? 1.0E7 : 0.0) : d;
			if (rank < best && d <= range * range
				&& (player != null ? !DownedFoes.keepsAway(level, v, player) && Temperaments.helpsPlayer(level, v, player, place)
					: Temperaments.tendsMob(level, v, body, kin))) {
				best = rank;
				helper = v;
			}
		}
		if (helper == null) {
			return;
		}
		tendBy(level, body, helper, player);
	}

	/** {@code helper} comes to tend {@code body} ({@code player}: the same, if it's a player). */
	private static void tendBy(ServerLevel level, LivingEntity body, Villager helper, @Nullable ServerPlayer player) {
		Tending tending = new Tending(helper);
		tending.friend = player != null && friend(helper, player);
		TENDED.put(body, tending);
		HELPING.put(helper, body);
		Rescue.seenTo(body);
		level.playSound(null, helper.getX(), helper.getY(), helper.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 1.0F, 1.2F);
		if (player != null && DownedFoes.foe(helper, player)) {
			// (Andy's pick r2) a kindhearted foe, come back once it's calm: it costs them, and their side says so
			DownedFoes.comesAnyway(level, helper, player);
		} else if (player != null) {
			Temperaments.comes(level, helper, player);
		}
	}

	/** (0.7.84) The helper walks over, kneels and sees to them. True once they've been at it long enough to get them up. */
	private static boolean tend(ServerLevel level, LivingEntity body, Tending tending) {
		Villager helper = tending.helper;
		// (carried off by their own helper, Rescue, they're still being seen to; and a helper fighting or carrying is busy with them)
		boolean ours = PowersCompat.npcDragging(helper) == body;
		boolean still = tending.job != null ? helper.isAlive() && !helper.isRemoved() && !isDowned(helper) && helper.level() == body.level() && !helper.isSleeping()
			: canHelp(helper, body);
		if (body.isPassenger() || body.isOnFire() || PowersCompat.isCarried(body) && !ours || !still) {
			untend(body);
			return false;
		}
		AbstractHorse ridden = Cavalry.horse(helper);
		boolean gotDown = ridden != null && helper.distanceToSqr(body) <= DISMOUNT_REACH * DISMOUNT_REACH;
		if (gotDown) {
			// (0.7.453) a rider gets down to see to them; his horse waits
			helper.stopRiding();
			ridden.getNavigation().stop();
			tending.horse = ridden;
			WAITING.put(ridden, helper);
			helper.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		if (tending.horse != null && tending.horse.isAlive() && !tending.horse.isVehicle()) {
			tending.horse.getNavigation().stop();
		}
		if (tending.job != null) {
			// (Andy, 2026-12-09) danger first: carrying them off, or fighting over them (Rescue)
			helper.setShiftKeyDown(false);
			HandProps.drop(helper);
			Rescue.Step step = Rescue.step(level, helper, body, tending.job);
			if (step == Rescue.Step.LEAVE) {
				untend(body);
				if (tending.job.act == Rescue.Act.RUN) {
					Rescue.call(level, helper, body);
				}
				return false;
			}
			if (step == Rescue.Step.BUSY) {
				return false;
			}
			// safe now: back to their side, and start the tending afresh
			tending.job = null;
			tending.ticks = 0;
			tending.watch = 0;
			Rescue.halt(helper);
		}
		if (helper.distanceToSqr(body) > TEND_REACH * TEND_REACH) {
			helper.setShiftKeyDown(false);
			HandProps.drop(helper);
			if (body.tickCount % 10 == 0 || gotDown) {
				// (Andy's pick) a friend hurries
				if (tending.friend) {
					Emergencies.hurry(helper);
				}
				BehaviorUtils.setWalkAndLookTargetMemories(helper, body.blockPosition(), tending.friend ? HELP_SPEED + 0.1F : HELP_SPEED, 1);
			}
			return false;
		}
		// at their side: (Andy, 2026-12-09) "anyone willing to revive you should pick you up and take you to a safe place";
		// looked for on arrival and every second while they kneel
		if (tending.watch++ % 20 == 0) {
			Rescue.Job job = Rescue.begin(level, helper, body);
			if (job != null) {
				helper.setShiftKeyDown(false);
				if (job.act == Rescue.Act.RUN) {
					untend(body);
					Rescue.call(level, helper, body);
				} else {
					tending.job = job;
				}
				return false;
			}
		}
		if (!tending.fed && body instanceof ServerPlayer starving) {
			// (his pick) a rescuer who finds them starving feeds them first
			tending.fed = true;
			Rescue.feed(level, helper, starving);
		}
		// at their side: kneeling, hands busy
		helper.getNavigation().stop();
		helper.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		helper.getLookControl().setLookAt(body.getX(), body.getY() + 0.2, body.getZ());
		helper.setShiftKeyDown(true);
		// (Andy's pick r4, 2026-12-18) working with a bandage in hand (a camp's folk a rag)
		HandProps.hold(helper, Barbarians.isCampVillager(helper) ? HandProps.RAG : HandProps.LINEN);
		if (++tending.ticks % 25 == 0) {
			helper.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.sendParticles(ParticleTypes.HEART, body.getX(), body.getY() + 0.6, body.getZ(), 1, 0.3, 0.1, 0.3, 0.0);
		}
		if (tending.ticks >= Temperaments.tendTicks(helper)) {
			untend(body);
			if (body instanceof ServerPlayer player) {
				// (Andy, 2026-11-17: "a quadruple amputee, laying right in front of a prosthetic that i have no way to attach")
				// the limbs they carry, or that lie by them, are strapped on before they're got up
				PowersCompat.fitProsthetics(player, helper);
				Temperaments.gotUp(level, helper, player);
				// (0.7.254) they stay a moment, to be thanked ({@link SharedHistory})
				SharedHistory.revived(helper, player);
			}
			return true;
		}
		return false;
	}

	/** Andy's pick (2026-12-09): {@code v} knows {@code player} (they've been introduced) and likes them. */
	static boolean friend(LivingEntity v, ServerPlayer player) {
		return Introductions.knows(player, v) && Recollections.rememberer(v) && Recollections.leaning(v, player) > 0;
	}

	private static boolean canHelp(Villager v, LivingEntity body) {
		// ((0.7.453) a rider may come too: he gets down at their side)
		// (a vampire at night never tends the downed: Morven knelt by the one he'd fed on, got them up and fed again)
		// (one in a bout has no target, but is fighting all the same: called to someone downed, they stopped striking)
		// (nor one of the Bellwardens, who've come to put them there, nor anybody in their cells)
		return v.isAlive() && v != body && !v.isBaby() && !ShellHunters.theirs(v) && !bout(v) && sameSide(v, body) && !FieldMedics.busy(v)
			&& !(Vampires.isVampire(v) && Vampires.night(v.level().getOverworldClockTime())) && !VampireAlarm.defending(v) && !isDowned(v) && !v.isSleeping() && (!v.isPassenger() || Cavalry.mounted(v)) && !v.isNoAi() && v.getTarget() == null
			&& (!Frights.afraid(v.getUUID()) || Temperaments.fearless(v)) && !McaCompat.panicking(v) && v.level() == body.level()
			&& v.distanceToSqr(body) < Temperaments.helpRange(v) * Temperaments.helpRange(v) * 1.5;
	}

	/** Whether {@code v} is in a bout nobody means harm in: a duel, a drill, a lesson or a spar. */
	private static boolean bout(Villager v) {
		return FriendlyBouts.in(v.getUUID()) || TrainingPartners.busy(v.getUUID()) || ValorFolk.sparring(v);
	}

	private static void untend(LivingEntity body) {
		Tending tending = TENDED.remove(body);
		if (tending != null) {
			Villager helper = tending.helper;
			HELPING.remove(helper);
			HandProps.drop(helper);
			if (PowersCompat.npcDragging(helper) == body) {
				PowersCompat.npcLetGo(helper);
			}
			helper.setShiftKeyDown(false);
			// (0.7.453) no longer bound for them (a rider left steering into them forever, before)
			helper.getBrain().getMemory(MemoryModuleType.WALK_TARGET).ifPresent(walk -> {
				if (walk.getTarget().currentBlockPosition().closerThan(body.blockPosition(), 2.0)) {
					helper.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
					helper.getNavigation().stop();
				}
			});
			remount(helper, tending.horse);
		}
	}

	/** (0.7.453) A rider who got down to tend someone climbs back on his horse, if it's still there and free. */
	private static void remount(Villager helper, @Nullable AbstractHorse horse) {
		if (horse == null) {
			return;
		}
		WAITING.remove(horse);
		if (helper.isAlive() && !isDowned(helper) && !helper.isSleeping() && !helper.isPassenger() && horse.isAlive() && !horse.isRemoved()
			&& !horse.isVehicle() && horse.level() == helper.level() && helper.distanceToSqr(horse) <= REMOUNT_REACH * REMOUNT_REACH) {
			helper.getNavigation().stop();
			helper.startRiding(horse);
		}
	}

	/** (0.7.453) {@code horse} waits for its rider, who got down to tend someone downed: keep it for him. */
	static boolean waiting(Entity horse) {
		return horse instanceof AbstractHorse h && WAITING.containsKey(h);
	}

	/**
	 * {@code player} takes the weapons out of a downed one's hands and off its back (a shield or a stowed blade,
	 * {@link DualBlades#backGear}), the ones it put by ({@link Holsters}), and the arrows it carries (Andy, 2026-11-19: "you should be able to take their bows"), and a
	 * folk's belt pouch ({@link BeltPouch}); nothing else.
	 */
	private static void disarm(Player player, Mob body) {
		boolean took = false;
		// (counted before the hands are emptied: a bow in hand means a quiver at their back)
		int arrows = MobAmmo.emptyQuiver(body);
		if (IllagerTongue.speaker(body) && !body.getMainHandItem().isEmpty()) {
			body.addTag(IllagerTalk.ARMED_TAG);
		}
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.BODY}) {
			ItemStack held = body.getItemBySlot(slot);
			if (held.isEmpty() || slot == EquipmentSlot.BODY && !DualBlades.backGear(held)) {
				continue;
			}
			if (!WornGear.pickedUp(body, slot)) {
				WornGear.wear(held, body.getRandom());
			}
			body.setItemSlot(slot, ItemStack.EMPTY);
			// (MCA arms a villager with the very stack in their pack: taken from the hand, it leaves the pack too)
			unpack(body, held);
			if (!player.getInventory().add(held) && !held.isEmpty()) {
				player.drop(held, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			took = true;
		}
		// (a body with no pockets to search gives up its belt weapon here instead)
		if (!NpcPockets.has(body)) {
			ItemStack belted = Sidearms.take(body);
			if (!belted.isEmpty()) {
				if (!player.getInventory().add(belted) && !belted.isEmpty()) {
					player.drop(belted, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				took = true;
			}
		}
		// (and the weapons it put by off duty or stowed at sea, hung on its body: Holsters)
		for (ItemStack putBy : Holsters.take(body)) {
			if (!player.getInventory().add(putBy) && !putBy.isEmpty()) {
				player.drop(putBy, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			took = true;
		}
		for (ItemStack pouched : BeltPouch.take(body)) {
			if (!player.getInventory().add(pouched) && !pouched.isEmpty()) {
				player.drop(pouched, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			took = true;
		}
		for (int left = arrows; left > 0;) {
			ItemStack quiver = new ItemStack(net.minecraft.world.item.Items.ARROW, Math.min(left, 64));
			left -= quiver.getCount();
			if (!player.getInventory().add(quiver) && !quiver.isEmpty()) {
				player.drop(quiver, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			took = true;
		}
		if (took) {
			body.addTag(DISARMED_TAG);
			EMPTIED.put(body, Boolean.TRUE);
			body.level().playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.8F, 1.1F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.downed.disarmed", Introductions.called(player, body)).withStyle(ChatFormatting.GRAY));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.downed.nothing").withStyle(ChatFormatting.GRAY));
		}
	}

	/** {@code stack}, taken from {@code body}'s hand, out of their pack as well if it's the same stack (an MCA villager's). */
	private static void unpack(Mob body, ItemStack stack) {
		if (!(body instanceof VillagerEntityMCA v)) {
			return;
		}
		SimpleContainer pack = v.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			if (pack.getItem(i) == stack) {
				pack.setItem(i, ItemStack.EMPTY);
			}
		}
	}

	/**
	 * From {@code McaEquipmentMixin}: what a villager a player disarmed ({@link #DISARMED_TAG}) takes up in {@code slot}
	 * hand when MCA arms them with {@code stack}: only what is in their pack. MCA otherwise hands a guard a new shield
	 * (and a sword, if their pack has none) whenever a hand is empty, and the disarmed would be armed again at once.
	 * Anyone else's {@code stack}, and any armour, is returned unchanged.
	 */
	public static ItemStack owned(LivingEntity villager, EquipmentSlot slot, ItemStack stack) {
		if (stack.isEmpty() || slot.getType() != EquipmentSlot.Type.HAND || !villager.entityTags().contains(DISARMED_TAG)
			|| !(villager instanceof VillagerEntityMCA v)) {
			return stack;
		}
		SimpleContainer pack = v.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			if (ItemStack.isSameItemSameComponents(pack.getItem(i), stack)) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}
}
