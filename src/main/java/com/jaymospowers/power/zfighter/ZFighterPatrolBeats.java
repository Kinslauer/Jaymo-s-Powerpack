package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.eden.Eden;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Farwatch's Patrol as scenes (Z Fighter beat sheet GP1, GP2, GP4 to GP7; Andy's answers q12 to q14 and q17 to q21). The warrant
 * cases (GP3 and the playing of parts) are {@link PatrolCases}.
 * <ul>
 * <li><b>GP1, the pursuit.</b> Every patrolman's pod now comes in at a slant, a streak of fire across the sky that is seen from far
 * off ({@link ZFighterPatrol}). One on a raider band's tail asks the nearest fighter on the hails bubble to lend a hand. Once the
 * band is beaten, everyone who fought it is paid the bounty; he walks to the nearest of them, sits down beside them, hands them a
 * drink (a real mushroom ale, to drink or keep) and tells one of his travel stories in bubbles. If the band was already beaten when
 * his pod was due, he comes down anyway, annoyed and grateful at once, and pays half.</li>
 * <li><b>GP2, the offer.</b> A recruiter who reaches you puts a scouter on: the view drops low to look up at you while your power
 * level shows over your head, he whistles, and makes the offer in a private word. You swear by answering "I swear it" on the bubble,
 * and the license is pinned on you in a short low shot. Swearing in from his talk menu goes the same way.</li>
 * <li><b>GP4, the partner.</b> Each partner is by the book or loose, and talks like it on the road and in fights. Argue on his word
 * ("My way" or "Your way") and it sets how he fights for the day: by the book he goes for whoever is on you and leaves a beaten foe's
 * last blow to you; loose he charges whatever is near and hits harder, and leaves your back open.</li>
 * <li><b>GP5, the crook.</b> When an officer's Patrol warrant is written their partner leaves them, and that old partner is the one
 * sent half the time. Whoever comes first asks them to come in quietly in a private word; refuse (or hit him) and he holds back to
 * half his blows until he's below half his health, then doesn't.</li>
 * <li><b>GP6, relief.</b> The healer's patient lies in a bed by the cleric (a free bed near, or a straw bed put down) and gets up once
 * the leaves are given. One run in three a lone bandit on your road asks for the bundle on the hails bubble; it's a lure, and
 * refusing brings his band out.</li>
 * <li><b>GP7, the skip writ.</b> The Commander grumbles on landing and asks why you couldn't handle it; once the captains are down he
 * stays a moment to tell you something about that world's boss, and the boss takes a little more from you in that fight.</li>
 * </ul>
 */
public final class ZFighterPatrolBeats {
	// ---- tuning ----
	/** Who a pursuing patrolman asks to help: the nearest fighter this near him (blocks). Who counts as having fought the band
	 * (blocks from him once it's beaten), and how far a late arrival looks for them. */
	static final double HELP_ASK = 48.0, HELPED_NEAR = 96.0, LATE_NEAR = 128.0;
	/** The drink: how near he walks to you, how long he takes at most, the beats of it, and how long he stays after (ticks). */
	static final double DRINK_CLOSE = 2.5, DRINK_LOST = 24.0;
	static final int DRINK_WALK = 300, DRINK_HAND = 60, DRINK_STORY = 160, DRINK_END = 60, DRINK_STAY = 1800, AFTER_DRINK = 300;
	/** The recruiter's reading: the beats of it (ticks), the shot's length and how far the number is seen. */
	static final int READ_ON = 20, READ_WHISTLE = 80, READ_WORD = 120, READ_LINE_GAP = 60, READ_SHOT = 70, PIN_SHOT = 50;
	static final double READ_SEEN = 16.0;
	/** A partner's day of fighting your way; how much harder he hits loose; where by the book he leaves the finish to you. */
	static final long DAY = 24000L;
	static final float LOOSE_HITS = 1.3F, FINISH_LEFT = 0.25F;
	/** A partner's talk: on the road at most every (and a random extra), in a fight at most every (ticks); how near you he talks. */
	static final int ROAD_GAP = 1600, ROAD_EXTRA = 1200, FIGHT_TALK_GAP = 400;
	static final double TALK_NEAR = 10.0;
	/** The crook's patrolman: how near he walks to ask, how long he waits for the answer (ticks), when he stops holding back. */
	static final double WORD_CLOSE = 4.0;
	static final int WORD_WAIT = 600;
	static final float HOLD_BACK = 0.5F, HOLD_UNTIL = 0.5F;
	/** Relief: how near a cleric the patient is laid down, how far a free bed is looked for, the lure's odds and timing. */
	static final double PATIENT_NEAR = 20.0, PATIENT_LOST = 64.0;
	static final int BED_SEARCH = 8, LURE_ONE_IN = 3, LURE_AFTER = 1200, LURE_ANY_ROAD = 3600, LURE_ASK_WAIT = 600;
	static final double LURE_AHEAD = 16.0, LURE_CLOSE = 4.0, LURE_LOST = 64.0, TOWN_NEAR = 40.0;
	static final int BAND_MIN = 2, BAND_MAX = 3;
	/** The Commander's word: how long he stays after the captains (ticks); how much more the boss takes from you then. */
	static final int WRIT_STAY = 110;
	static final float BRIEFED = 1.15F;
	/** How many ways each line is said. */
	static final int LINES = 3, ROAD_LINES = 5;

	public static final String BANDIT_TAG = "jaymospowers.patrol_bandit";
	public static final String PATIENT_TAG = "jaymospowers.patrol_patient";
	static final String READ_TAG = "jaymospowers.patrol_read", WORDED_TAG = "jaymospowers.patrol_worded", REFUSED_TAG = "jaymospowers.patrol_refused",
		UNLEASHED_TAG = "jaymospowers.patrol_unleashed", ASKED_TAG = "jaymospowers.patrol_asked_letgo";
	static final int WAY_BOOK = 1, WAY_LOOSE = 2;

	/** What the Patrol remembers of an officer: the day's way with their partner, an old partner, a framed man let go, briefings. */
	public static final AttachmentType<CompoundTag> NOTES = AttachmentRegistry.create(JaymosPowers.id("patrol_beats"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());

	private static final SoundEvent WHISTLE = SoundEvent.createVariableRangeEvent(JaymosPowers.id("emote.whistle"));

	/** The players who fought each raider band (or said they'd help), by band. */
	private static final Map<UUID, Set<UUID>> BAND_FOES = new HashMap<>();
	/** Bands beaten before the patrolman on their tail came down. */
	private static final Set<UUID> LATE = new HashSet<>();

	/** A patrolman's drink with a fighter. */
	private static final class Drink {
		final PathfinderMob man;
		final UUID player;
		int stage;
		long next;
		final long start;

		Drink(PathfinderMob man, UUID player, long start) {
			this.man = man;
			this.player = player;
			this.start = start;
		}
	}

	private static final List<Drink> DRINKS = new ArrayList<>();
	/** When each partner (or patrolman) last talked, by his id. */
	private static final Map<UUID, Long> TALKED = new HashMap<>(), FIGHT_TALKED = new HashMap<>();
	/** When a crook's patrolman put his question, by his id. */
	private static final Map<UUID, Long> WORDED = new HashMap<>();

	/** A patient laid down for an officer's relief run. */
	private static final class Patient {
		final UUID player;
		final LivingEntity patient;
		final BlockPos head;
		final @Nullable BlockPos placedFoot;
		boolean groaned, up;

		Patient(UUID player, LivingEntity patient, BlockPos head, @Nullable BlockPos placedFoot) {
			this.player = player;
			this.patient = patient;
			this.head = head;
			this.placedFoot = placedFoot;
		}
	}

	private static final List<Patient> PATIENTS = new ArrayList<>();

	/** A bandit's lure on an officer's road, and his band once it comes out. */
	private static final class Lure {
		final UUID player;
		final ZFighterRogue bandit;
		final List<ZFighterRogue> band = new ArrayList<>();
		final long start;
		long asked;
		int stage;

		Lure(UUID player, ZFighterRogue bandit, long start) {
			this.player = player;
			this.bandit = bandit;
			this.start = start;
		}
	}

	private static final List<Lure> LURES = new ArrayList<>();

	private ZFighterPatrolBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterPatrolBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BAND_FOES.clear();
			LATE.clear();
			DRINKS.clear();
			TALKED.clear();
			FIGHT_TALKED.clear();
			WORDED.clear();
			PATIENTS.clear();
			LURES.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> hurt(entity, source, damageTaken));
		ServerLivingEntityEvents.AFTER_DEATH.register(ZFighterPatrolBeats::died);
		// a patient or a bandit left from before a restart goes
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(PATIENT_TAG) && !patient(entity) || entity.entityTags().contains(BANDIT_TAG) && !lured(entity)) {
				entity.discard();
			}
		});
	}

	// ---------------------------------------------------------------- notes

	private static CompoundTag notes(ServerPlayer player) {
		return player.getAttachedOrElse(NOTES, new CompoundTag()).copy();
	}

	private static void save(ServerPlayer player, CompoundTag notes) {
		player.setAttached(NOTES, notes);
	}

	private static String key(String base, int lines, Entity who) {
		return base + "." + who.getRandom().nextInt(lines);
	}

	// ---------------------------------------------------------------- GP1, the pursuit

	/** A patrolman has stepped out of his pod ({@link ZFighterPatrol}): one on a band's tail asks the nearest fighter for a hand. */
	static void landed(ServerLevel level, LivingEntity man, ZFighterPatrol.Cause cause, UUID target) {
		if (cause == ZFighterPatrol.Cause.CALLED) {
			ZFighterKingdoms.say(man, Component.translatable(key("patrol.jaymospowers.called", LINES, man)), 0xFFFFFFFF, 32.0);
			return;
		}
		if (cause != ZFighterPatrol.Cause.PURSUIT || LATE.contains(target) || ZFighterRaiders.raiders(target).isEmpty()) {
			return;
		}
		Player near = level.getNearestPlayer(man.getX(), man.getY(), man.getZ(), HELP_ASK, p -> !p.isSpectator());
		if (!(near instanceof ServerPlayer player)) {
			return;
		}
		ZFighterNpcs.ask(player, man, Component.translatable(key("patrol.jaymospowers.pursuit.help", LINES, man)), List.of(
			ZFighterNpcs.Option.of("patrol.jaymospowers.pursuit.opt.with_you", true, () -> {
				BAND_FOES.computeIfAbsent(target, k -> new HashSet<>()).add(player.getUUID());
				ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.pursuit.with_you", LINES, man)));
			}),
			ZFighterNpcs.Option.of("patrol.jaymospowers.pursuit.opt.yours", true,
				() -> ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.pursuit.yours", LINES, man))))));
	}

	/** A pursuit's pod is due but the band is already beaten: true (he comes down anyway) if someone near beat it. */
	static boolean lateFor(ServerLevel level, UUID band, BlockPos where) {
		Set<UUID> foes = BAND_FOES.get(band);
		if (foes == null) {
			return false;
		}
		for (UUID id : foes) {
			if (level.getPlayerByUUID(id) instanceof ServerPlayer p && p.isAlive() && p.blockPosition().closerThan(where, LATE_NEAR)) {
				LATE.add(band);
				return true;
			}
		}
		BAND_FOES.remove(band);
		return false;
	}

	/** The band {@code man} chased is beaten: everyone who fought it is paid (half if he came late), and the nearest gets a drink. */
	static void bandDown(ServerLevel level, PathfinderMob man, ZFighterPatrol.Visit visit, UUID band) {
		Set<UUID> foes = BAND_FOES.remove(band);
		boolean late = LATE.remove(band);
		if (foes == null) {
			return;
		}
		ServerPlayer nearest = null;
		for (UUID id : foes) {
			if (!(level.getPlayerByUUID(id) instanceof ServerPlayer p) || !p.isAlive() || p.distanceTo(man) > HELPED_NEAR) {
				continue;
			}
			int rank = ZFighterPatrol.member(p) ? ZFighterPatrol.rank(p, p.getAttached(ZFighterPatrol.MEMBER).arrests()) : 0;
			int pay = late ? Math.max(1, ZFighterPatrol.bounty(rank) / 2) : ZFighterPatrol.bounty(rank);
			ZFighterSagas.paySilver(p, pay);
			p.sendOverlayMessage(Component.translatable("message.jaymospowers.patrol.pursuit_paid", KingdomsMoney.text(p, KingdomsMoney.worth(pay)))
				.withStyle(ChatFormatting.AQUA));
			if (nearest == null || p.distanceTo(man) < nearest.distanceTo(man)) {
				nearest = p;
			}
		}
		if (nearest == null) {
			return;
		}
		long now = level.getGameTime();
		ZFighterTales.tell(nearest, man, Component.translatable(key(late ? "patrol.jaymospowers.pursuit.late" : "patrol.jaymospowers.pursuit.thanks", LINES, man)));
		man.setAttached(ZFighterPatrol.VISIT, new ZFighterPatrol.Visit(visit.pod(), Math.max(visit.leave(), now + DRINK_STAY), visit.cause(), visit.target()));
		Drink drink = new Drink(man, nearest.getUUID(), now);
		drink.next = now + 40;
		DRINKS.add(drink);
	}

	/** One beat of a drink: he walks over, sits, hands it over, tells a story, toasts and gets up. True while it goes on. */
	private static boolean drink(ServerLevel level, PathfinderMob man, long now) {
		Drink d = null;
		for (Drink x : DRINKS) {
			if (x.man == man) {
				d = x;
			}
		}
		if (d == null) {
			return false;
		}
		ServerPlayer player = level.getPlayerByUUID(d.player) instanceof ServerPlayer p && p.isAlive() ? p : null;
		if (player == null || player.distanceTo(man) > DRINK_LOST && d.stage > 0) {
			endDrink(level, man, d, now);
			return false;
		}
		man.getLookControl().setLookAt(player, 30.0F, 30.0F);
		man.setTarget(null);
		switch (d.stage) {
			case 0 -> {
				if (man.distanceTo(player) > DRINK_CLOSE && now - d.start < DRINK_WALK) {
					man.getNavigation().moveTo(player, 0.8);
					return true;
				}
				man.getNavigation().stop();
				if (now < d.next) {
					return true;
				}
				KingdomsCompat.call("GroundSeats", "sitDown", new Class<?>[] {Mob.class, Vec3.class}, false, man, player.position());
				man.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				ZFighterSagas.give(player, ale());
				ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.pursuit.drink", LINES, man)));
				d.stage = 1;
				d.next = now + DRINK_HAND;
			}
			case 1 -> {
				if (now >= d.next) {
					ZFighterTales.tell(player, man, ZFighterPatrol.story(man));
					d.stage = 2;
					d.next = now + DRINK_STORY;
				}
			}
			case 2 -> {
				if (now >= d.next) {
					ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.pursuit.cheers", LINES, man)));
					d.stage = 3;
					d.next = now + DRINK_END;
				}
			}
			default -> {
				if (now >= d.next) {
					endDrink(level, man, d, now);
				}
			}
		}
		return true;
	}

	private static void endDrink(ServerLevel level, PathfinderMob man, Drink d, long now) {
		DRINKS.remove(d);
		KingdomsCompat.call("GroundSeats", "standUp", new Class<?>[] {Mob.class}, null, man);
		ZFighterPatrol.Visit visit = man.getAttached(ZFighterPatrol.VISIT);
		if (visit != null) {
			man.setAttached(ZFighterPatrol.VISIT, visit.leaving(now + AFTER_DRINK));
		}
	}

	/** The drink he hands over: a mushroom ale where Kingdoms brews it, else a bottle of water. */
	private static ItemStack ale() {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", "mushroom_ale")).map(ItemStack::new)
			.orElseGet(() -> PotionContents.createItemStack(Items.POTION, Potions.WATER));
	}

	// ---------------------------------------------------------------- every patrolman, every think

	/**
	 * (From {@link ZFighterPatrol}'s every half second) A patrolman's scenes: the drink he is sharing (true: that's all he does now),
	 * and the question he has for an officer who let a framed man go.
	 */
	static boolean think(ServerLevel level, PathfinderMob man, ZFighterPatrol.Visit visit, long now) {
		if (!DRINKS.isEmpty() && drink(level, man, now)) {
			return true;
		}
		if (visit.cause() != ZFighterPatrol.Cause.PARTNER && visit.cause() != ZFighterPatrol.Cause.ARREST && !man.entityTags().contains(ASKED_TAG)) {
			Player near = level.getNearestPlayer(man.getX(), man.getY(), man.getZ(), 12.0, p -> p instanceof ServerPlayer sp && notes(sp).getIntOr("let_go", 0) > 0);
			if (near instanceof ServerPlayer player && man.getTarget() == null) {
				man.addTag(ASKED_TAG);
				askLetGo(player, man);
			}
		}
		return false;
	}

	/** Talking to a patrolman: if he has a question about a framed man you let go, it comes first. True if he asked it. */
	static boolean asksFirst(ServerPlayer player, LivingEntity man) {
		if (notes(player).getIntOr("let_go", 0) <= 0) {
			return false;
		}
		askLetGo(player, man);
		return true;
	}

	/** A framed man walked free from {@code player}'s warrant on far world {@code dest}: the next patrolman asks about it. */
	static void letGo(ServerPlayer player, int dest) {
		CompoundTag notes = notes(player);
		notes.putInt("let_go", dest + 1);
		save(player, notes);
	}

	private static void askLetGo(ServerPlayer player, LivingEntity man) {
		int dest = notes(player).getIntOr("let_go", 0) - 1;
		if (dest < 0 || dest >= ZFighterSpace.DESTS.length) {
			return;
		}
		Runnable answered = () -> {
			CompoundTag notes = notes(player);
			notes.remove("let_go");
			save(player, notes);
		};
		ZFighterNpcs.ask(player, man, Component.translatable("patrol.jaymospowers.letgo.ask", Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[dest].key())),
			List.of(ZFighterNpcs.Option.of("patrol.jaymospowers.letgo.opt.truth", true, () -> {
				answered.run();
				ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.letgo.truth", LINES, man)));
			}), ZFighterNpcs.Option.of("patrol.jaymospowers.letgo.opt.lie", true, () -> {
				answered.run();
				ZFighterBlessing.deed(player, "lie");
				ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.letgo.lie", LINES, man)));
			})));
	}

	// ---------------------------------------------------------------- GP2, the offer

	/** A recruiter has reached the fighter he came for: the scouter, the number, the whistle, the private word. Once. */
	static void recruitNear(ServerLevel level, PathfinderMob man, ServerPlayer player) {
		if (man.entityTags().contains(READ_TAG) || ZFighterPatrol.member(player)) {
			return;
		}
		man.addTag(READ_TAG);
		man.getNavigation().stop();
		man.setItemSlot(EquipmentSlot.HEAD, ZFighterScouter.SCOUTER == null ? ItemStack.EMPTY : new ItemStack(ZFighterScouter.SCOUTER));
		level.playSound(null, man.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 1.0F, 1.2F);
		ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.recruit.still", LINES, man)));
		ZFighterSagaBeats.later(READ_ON, () -> {
			if (!man.isAlive() || player.isRemoved()) {
				return;
			}
			// the view drops low beside him, looking up at you, while the number shows over your head
			Vec3 side = man.position().add(player.position().subtract(man.position()).multiply(0.35, 0.0, 0.35)).add(0.0, 0.25, 0.0);
			ZFighterScenes.low(player, side, player, READ_SHOT);
			for (int i = 0; i < 3; i++) {
				int beep = i;
				ZFighterSagaBeats.later(i * 6, () -> level.playSound(null, man.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.NEUTRAL, 0.7F,
					1.4F + beep * 0.2F));
			}
			Component reading = Component.translatable("patrol.jaymospowers.recruit.reading", ZFighterScouter.powerLevel(player));
			if (!ZFighterKingdoms.say(player, reading, ZFighterPatrol.PATROL_KI_COLOR, READ_SEEN)) {
				player.sendOverlayMessage(reading.copy().withStyle(ChatFormatting.GOLD));
			}
		});
		ZFighterSagaBeats.later(READ_WHISTLE, () -> {
			if (!man.isAlive() || player.isRemoved()) {
				return;
			}
			level.playSound(null, man.getX(), man.getY(), man.getZ(), WHISTLE, SoundSource.NEUTRAL, 1.0F, 1.0F);
			ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.recruit.whistle", LINES, man)));
			man.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		});
		for (int i = 0; i < 2; i++) {
			int line = i;
			ZFighterSagaBeats.later(READ_WORD + i * READ_LINE_GAP, () -> {
				if (man.isAlive() && !player.isRemoved()) {
					ZFighterTales.tell(player, man, Component.translatable("patrol.jaymospowers.recruit.word." + line));
				}
			});
		}
		ZFighterSagaBeats.later(READ_WORD + 2 * READ_LINE_GAP, () -> {
			if (!man.isAlive() || player.isRemoved() || ZFighterPatrol.member(player)) {
				return;
			}
			ZFighterNpcs.ask(player, man, Component.translatable("patrol.jaymospowers.recruit.offer"), List.of(
				ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.swear", true, () -> sworn(player, man)),
				ZFighterNpcs.Option.of("talk.jaymospowers.patrol.opt.later", true, () -> {
					ZFighterPatrol.answered(man, player);
					ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.recruit.later", LINES, man)));
				})));
		});
	}

	/** "I swear it": the oath said, and the license pinned on in a low shot. Joins {@code player} to the Patrol. */
	static void sworn(ServerPlayer player, LivingEntity man) {
		if (ZFighterPatrol.member(player)) {
			return;
		}
		ServerLevel level = player.level();
		ZFighterKingdoms.say(player, Component.translatable("patrol.jaymospowers.oath.words"), 0xFFFFFF, READ_SEEN);
		ZFighterSagaBeats.later(50, () -> {
			if (player.isRemoved() || ZFighterPatrol.member(player)) {
				return;
			}
			Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
			look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
			ZFighterScenes.low(player, player.position().add(look.scale(1.4)).add(0.0, 0.3, 0.0), player, PIN_SHOT);
			ZFighterPatrol.join(player);
			if (man.isAlive()) {
				man.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				ZFighterPatrol.answered(man, player);
			}
			level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.PLAYERS, 1.0F, 1.1F);
		});
		ZFighterSagaBeats.later(50 + PIN_SHOT, () -> {
			if (man.isAlive() && !player.isRemoved()) {
				ZFighterTales.tell(player, man, Component.translatable("talk.jaymospowers.patrol.sworn"));
			}
		});
	}

	// ---------------------------------------------------------------- GP4, the partner

	/** {@code officer}'s partner, about in their world, or null. */
	static @Nullable LivingEntity partnerOf(ServerPlayer officer) {
		PatrolLaw.Partner p = officer.getAttached(PatrolLaw.PARTNER);
		return p != null && officer.level().getEntity(p.entity()) instanceof LivingEntity man && man.isAlive() ? man : null;
	}

	/** Whether partner {@code name} is by the book (else loose): his own nature. */
	static boolean byTheBook(int name) {
		return name % 2 == 0;
	}

	/** How {@code officer}'s partner fights today: {@link #WAY_BOOK} or {@link #WAY_LOOSE}. */
	static int way(ServerPlayer officer) {
		PatrolLaw.Partner p = officer.getAttached(PatrolLaw.PARTNER);
		CompoundTag notes = notes(officer);
		long day = officer.level().getGameTime() / DAY;
		if (notes.getLongOr("way_day", -1L) == day && notes.getIntOr("way", 0) > 0) {
			return notes.getIntOr("way", WAY_BOOK);
		}
		return p == null || byTheBook(p.name()) ? WAY_BOOK : WAY_LOOSE;
	}

	private static String nature(ServerPlayer officer) {
		PatrolLaw.Partner p = officer.getAttached(PatrolLaw.PARTNER);
		return p == null || byTheBook(p.name()) ? "book" : "loose";
	}

	/** A word with your partner (his talk menu, or a word on the hails wheel): argue how he fights, or play your parts on a case. */
	static void partnerWord(ServerPlayer player, LivingEntity man, @Nullable Runnable back) {
		String nature = nature(player);
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of("patrol.jaymospowers.partner.opt.argue", true, () -> argue(player, man, nature)));
		if (PatrolCases.bustAhead(player)) {
			options.add(ZFighterNpcs.Option.of("patrol.jaymospowers.partner.opt.you_talk", true, () -> {
				PatrolCases.roles(player, PatrolCases.PARTNER_TALKS);
				ZFighterTales.tell(player, man, Component.translatable("patrol.jaymospowers.partner." + nature + ".front"));
			}));
			options.add(ZFighterNpcs.Option.of("patrol.jaymospowers.partner.opt.i_talk", true, () -> {
				PatrolCases.roles(player, PatrolCases.YOU_TALK);
				ZFighterTales.tell(player, man, Component.translatable("patrol.jaymospowers.partner." + nature + ".back"));
			}));
		}
		if (back != null) {
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back));
		}
		ZFighterNpcs.ask(player, man, partnerGreets(player, man), options);
	}

	/** What {@code officer}'s partner says as they turn to him, by his nature. */
	static Component partnerGreets(ServerPlayer officer, LivingEntity man) {
		return Component.translatable(key("patrol.jaymospowers.partner." + nature(officer) + ".word", LINES, man));
	}

	/** The argument: "My way" turns him against his nature for the day, "Your way" lets him be. */
	private static void argue(ServerPlayer player, LivingEntity man, String nature) {
		boolean book = "book".equals(nature);
		ZFighterNpcs.ask(player, man, Component.translatable(key("patrol.jaymospowers.partner." + nature + ".argue", LINES, man)), List.of(
			ZFighterNpcs.Option.of("patrol.jaymospowers.partner.opt.my_way", true, () -> {
				setWay(player, book ? WAY_LOOSE : WAY_BOOK);
				ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.partner." + nature + ".gives", LINES, man)));
			}),
			ZFighterNpcs.Option.of("patrol.jaymospowers.partner.opt.your_way", true, () -> {
				setWay(player, book ? WAY_BOOK : WAY_LOOSE);
				ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.partner." + nature + ".pleased", LINES, man)));
			})));
	}

	private static void setWay(ServerPlayer player, int way) {
		CompoundTag notes = notes(player);
		notes.putInt("way", way);
		notes.putLong("way_day", player.level().getGameTime() / DAY);
		save(player, notes);
	}

	/** Who {@code officer}'s partner goes for: by the book whoever is on them first; loose whatever is nearest him first. Or null. */
	static @Nullable LivingEntity partnerFoe(ServerLevel level, PathfinderMob man, ServerPlayer officer) {
		LivingEntity on = valid(level, man, officer, officer.getLastHurtByMob());
		LivingEntity hit = valid(level, man, officer, officer.getLastHurtMob());
		if (way(officer) == WAY_LOOSE) {
			LivingEntity near = valid(level, man, officer, ZFighterPatrol.foe(level, man, ZFighterPatrol.FIGHT_RANGE));
			return near != null ? near : hit != null ? hit : on;
		}
		return on != null ? on : hit;
	}

	/** {@code foe}, if it's one a patrolman with {@code officer} should go for; or null. */
	static @Nullable LivingEntity valid(ServerLevel level, PathfinderMob man, ServerPlayer officer, @Nullable LivingEntity foe) {
		return foe != null && foe.isAlive() && foe != man && foe != officer && foe.level() == level && !(foe instanceof ServerPlayer)
			&& man.distanceTo(foe) < ZFighterPatrol.FIGHT_RANGE && !foe.entityTags().contains(ZFighterPatrol.TAG)
			&& !(foe instanceof ZFighterRogue rogue && PatrolCases.holds(rogue, man)) ? foe : null;
	}

	/** By the book, he leaves a beaten foe's last blow to you: true while {@code foe} is that low. */
	static boolean leavesFinish(ServerPlayer officer, LivingEntity foe) {
		return way(officer) == WAY_BOOK && foe.getHealth() <= foe.getMaxHealth() * FINISH_LEFT;
	}

	/** How much harder he hits today. */
	static float partnerHits(ServerPlayer officer) {
		return way(officer) == WAY_LOOSE ? LOOSE_HITS : 1.0F;
	}

	/** On the road, now and then, he says something like himself. */
	static void roadTalk(ServerPlayer officer, LivingEntity man) {
		long now = man.level().getGameTime();
		Long next = TALKED.get(man.getUUID());
		if (next == null) {
			TALKED.put(man.getUUID(), now + ROAD_GAP + man.getRandom().nextInt(ROAD_EXTRA));
			return;
		}
		if (now < next || man.distanceTo(officer) > TALK_NEAR) {
			return;
		}
		TALKED.put(man.getUUID(), now + ROAD_GAP + man.getRandom().nextInt(ROAD_EXTRA));
		ZFighterTales.tell(officer, man, Component.translatable(key("patrol.jaymospowers.partner." + nature(officer) + ".road", ROAD_LINES, man)));
	}

	/** In a fight, a word now and then. */
	static void fightTalk(ServerPlayer officer, LivingEntity man) {
		long now = man.level().getGameTime();
		Long next = FIGHT_TALKED.get(man.getUUID());
		if (next != null && now < next) {
			return;
		}
		FIGHT_TALKED.put(man.getUUID(), now + FIGHT_TALK_GAP);
		if (man.getRandom().nextInt(3) == 0 && man.distanceTo(officer) <= TALK_NEAR * 2.0) {
			ZFighterTales.tell(officer, man, Component.translatable(key("patrol.jaymospowers.partner." + nature(officer) + ".fight", LINES, man)));
		}
	}

	// ---------------------------------------------------------------- GP5, the crook

	/** {@code player}'s Patrol warrant is written: their partner leaves them (and is remembered as the old partner). */
	static void partnerQuits(ServerPlayer player) {
		PatrolLaw.Partner p = player.getAttached(PatrolLaw.PARTNER);
		if (p == null) {
			return;
		}
		CompoundTag notes = notes(player);
		notes.putInt("old_partner", p.name() + 1);
		save(player, notes);
		player.removeAttached(PatrolLaw.PARTNER);
		if (player.level().getEntity(p.entity()) instanceof LivingEntity man && man.isAlive()) {
			String nature = byTheBook(p.name()) ? "book" : "loose";
			ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.partner." + nature + ".quits", LINES, man)));
			// he walks off to a pod of his own and goes
			man.setAttached(ZFighterPatrol.VISIT, new ZFighterPatrol.Visit(man.blockPosition(), player.level().getGameTime() + 100, ZFighterPatrol.Cause.SHOWDOWN,
				Optional.empty()));
		}
	}

	/** The name of the patrolman sent for crooked officer {@code player}: half the time their old partner. */
	static int arrestName(ServerPlayer player) {
		CompoundTag notes = notes(player);
		int old = notes.getIntOr("old_partner", 0);
		boolean sent = old > 0 && player.getRandom().nextBoolean();
		notes.putBoolean("sent_old", sent);
		save(player, notes);
		return sent ? old - 1 : player.getRandom().nextInt(ZFighterPatrol.NAMES);
	}

	/**
	 * The crook's patrolman first walks up and asks them to come in quietly, in a private word. True while that is going on (he
	 * doesn't fight); false once they've refused, hit him, or let the time run out.
	 */
	static boolean arrestWord(ServerLevel level, PathfinderMob man, ServerPlayer crook) {
		if (man.entityTags().contains(REFUSED_TAG)) {
			return false;
		}
		long now = level.getGameTime();
		man.setTarget(null);
		man.getLookControl().setLookAt(crook, 30.0F, 30.0F);
		if (!man.entityTags().contains(WORDED_TAG)) {
			if (man.distanceTo(crook) > WORD_CLOSE) {
				man.getNavigation().moveTo(crook, 1.0);
				return true;
			}
			man.getNavigation().stop();
			man.addTag(WORDED_TAG);
			WORDED.put(man.getUUID(), now);
			boolean old = notes(crook).getBooleanOr("sent_old", false);
			String base = old ? "patrol.jaymospowers.arrest.old" : "patrol.jaymospowers.arrest";
			ZFighterTales.tell(crook, man, Component.translatable(key(base + ".word", LINES, man)));
			ZFighterSagaBeats.later(60, () -> {
				if (!man.isAlive() || crook.isRemoved() || man.entityTags().contains(REFUSED_TAG) || PatrolLaw.warrant(crook).crimes() <= 0) {
					return;
				}
				ZFighterNpcs.ask(crook, man, Component.translatable(base + ".ask"), List.of(
					ZFighterNpcs.Option.of("patrol.jaymospowers.arrest.opt.quietly", true, () -> {
						if (man.isAlive() && PatrolLaw.warrant(crook).crimes() > 0) {
							PatrolLaw.served(crook, man, true);
						}
					}),
					ZFighterNpcs.Option.of("patrol.jaymospowers.arrest.opt.refuse", true, () -> refused(crook, man, base))));
			});
			return true;
		}
		Long asked = WORDED.get(man.getUUID());
		if (asked == null || now - asked > WORD_WAIT) {
			man.addTag(REFUSED_TAG);
			return false;
		}
		man.getNavigation().stop();
		return true;
	}

	private static void refused(ServerPlayer crook, LivingEntity man, String base) {
		if (man.entityTags().contains(REFUSED_TAG)) {
			return;
		}
		man.addTag(REFUSED_TAG);
		ZFighterTales.tell(crook, man, Component.translatable(key(base + ".refused", LINES, man)));
	}

	/** How much of his blows he puts behind them: half until he's below half his health (and he says so when he stops). */
	static float holdBack(PathfinderMob man, ServerPlayer crook) {
		if (man.getHealth() > man.getMaxHealth() * HOLD_UNTIL) {
			return HOLD_BACK;
		}
		if (!man.entityTags().contains(UNLEASHED_TAG)) {
			man.addTag(UNLEASHED_TAG);
			ZFighterTales.tell(crook, man, Component.translatable(key("patrol.jaymospowers.arrest.unleashed", LINES, man)));
		}
		return 1.0F;
	}

	// ---------------------------------------------------------------- GP6, relief

	/** A relief run is taken: one in three, a bandit's lure waits on the road. */
	static void runTaken(ServerPlayer player) {
		CompoundTag notes = notes(player);
		long now = player.level().getGameTime();
		notes.putBoolean("lure", player.getRandom().nextInt(LURE_ONE_IN) == 0);
		notes.putLong("lure_at", now + LURE_AFTER);
		save(player, notes);
	}

	/** The leaves are handed over: the healer sees to the patient, who gets up. */
	static void delivered(ServerPlayer player, Villager healer) {
		CompoundTag notes = notes(player);
		notes.putBoolean("lure", false);
		save(player, notes);
		Patient p = patientFor(player.getUUID());
		if (p == null) {
			return;
		}
		p.up = true;
		ZFighterTales.tell(player, healer, Component.translatable(key("patrol.jaymospowers.relief.healer", LINES, healer)));
		ZFighterSagaBeats.later(60, () -> {
			if (!p.patient.isAlive()) {
				return;
			}
			p.patient.stopSleeping();
			if (p.patient instanceof Mob mob) {
				mob.setNoAi(false);
			}
			ZFighterTales.tell(player, p.patient, Component.translatable(key("patrol.jaymospowers.relief.up", LINES, p.patient)));
		});
		ZFighterSagaBeats.later(260, () -> {
			PATIENTS.remove(p);
			sendHome(p);
		});
	}

	private static @Nullable Patient patientFor(UUID player) {
		for (Patient p : PATIENTS) {
			if (p.player.equals(player)) {
				return p;
			}
		}
		return null;
	}

	private static boolean patient(Entity e) {
		for (Patient p : PATIENTS) {
			if (p.patient == e) {
				return true;
			}
		}
		return false;
	}

	/** The patient goes on their way (gone), and a straw bed put down for them is taken up. */
	private static void sendHome(Patient p) {
		if (p.patient.isAlive() && p.patient.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.POOF, p.patient.getX(), p.patient.getY() + 0.5, p.patient.getZ(), 6, 0.3, 0.3, 0.3, 0.02);
			p.patient.discard();
		}
		if (p.placedFoot != null && p.patient.level() instanceof ServerLevel level) {
			if (level.getBlockState(p.head).is(Blocks.STRAW_BED)) {
				level.setBlock(p.head, Blocks.AIR.defaultBlockState(), 3);
			}
			if (level.getBlockState(p.placedFoot).is(Blocks.STRAW_BED)) {
				level.setBlock(p.placedFoot, Blocks.AIR.defaultBlockState(), 3);
			}
		}
	}

	/** Officers on a relief run near a cleric: a patient is laid down by the cleric if none is yet. Patients groan when you come near. */
	private static void patients(MinecraftServer server) {
		for (Iterator<Patient> it = PATIENTS.iterator(); it.hasNext();) {
			Patient p = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(p.player);
			if (p.up) {
				continue;
			}
			if (player == null || !p.patient.isAlive() || player.level() != p.patient.level() || player.distanceTo(p.patient) > PATIENT_LOST
				|| !ZFighterPatrolRelief.of(player).open()) {
				it.remove();
				sendHome(p);
				continue;
			}
			if (!p.groaned && player.distanceTo(p.patient) < 8.0) {
				p.groaned = true;
				ZFighterTales.tell(player, p.patient, Component.translatable(key("patrol.jaymospowers.relief.ill", LINES, p.patient)));
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !ZFighterPatrolRelief.of(player).open() || patientFor(player.getUUID()) != null) {
				continue;
			}
			ServerLevel level = player.level();
			Villager cleric = null;
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(PATIENT_NEAR),
				v -> v.isAlive() && !v.isBaby() && v.getVillagerData().profession().is(VillagerProfession.CLERIC))) {
				cleric = v;
			}
			if (cleric != null) {
				layDown(level, player, cleric);
			}
		}
	}

	/** A patient laid in a bed by {@code cleric}: a free one near, or a straw bed put down beside them. */
	private static void layDown(ServerLevel level, ServerPlayer player, Villager cleric) {
		BlockPos head = null;
		BlockPos placedFoot = null;
		BlockPos at = cleric.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-BED_SEARCH, -2, -BED_SEARCH), at.offset(BED_SEARCH, 2, BED_SEARCH))) {
			BlockState s = level.getBlockState(pos);
			if (s.getBlock() instanceof AbstractBedBlock && s.getValue(AbstractBedBlock.PART) == BedPart.HEAD && !s.getValue(AbstractBedBlock.OCCUPIED)) {
				head = pos.immutable();
				break;
			}
		}
		if (head == null) {
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				BlockPos foot = at.relative(dir.getClockWise(), 2);
				BlockPos top = foot.relative(dir);
				if (room(level, foot) && room(level, top)) {
					BlockState bed = Blocks.STRAW_BED.defaultBlockState().setValue(AbstractBedBlock.FACING, dir);
					level.setBlock(foot, bed.setValue(AbstractBedBlock.PART, BedPart.FOOT), 3);
					level.setBlock(top, bed.setValue(AbstractBedBlock.PART, BedPart.HEAD), 3);
					head = top;
					placedFoot = foot;
					break;
				}
			}
		}
		if (head == null) {
			return;
		}
		LivingEntity patient = ZFighterNpcs.villager(level, Vec3.atBottomCenterOf(head), 0.0F, PATIENT_TAG, "entity.jaymospowers.patrol_patient",
			level.getRandom().nextBoolean());
		if (patient == null) {
			if (placedFoot != null) {
				level.setBlock(head, Blocks.AIR.defaultBlockState(), 3);
				level.setBlock(placedFoot, Blocks.AIR.defaultBlockState(), 3);
			}
			return;
		}
		if (patient instanceof Mob mob) {
			mob.setNoAi(true);
		}
		patient.startSleeping(head);
		PATIENTS.add(new Patient(player.getUUID(), patient, head, placedFoot));
	}

	private static boolean room(ServerLevel level, BlockPos at) {
		BlockState under = level.getBlockState(at.below());
		return level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && under.isSolidRender() && under.getFluidState().isEmpty();
	}

	/** Officers carrying a run's leaves on the road: the bandit who waits for one run in three. And lures under way. */
	private static void lures(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		// Walk a copy: lure() drops a lure from LURES itself once the handed-over leaves have had their time.
		for (Lure l : new ArrayList<>(LURES)) {
			if (!LURES.contains(l)) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(l.player);
			if (player == null || !l.bandit.isAlive() && l.band.stream().noneMatch(LivingEntity::isAlive) || player.level() != l.bandit.level()
				|| player.distanceTo(l.bandit) > LURE_LOST && l.band.stream().noneMatch(b -> b.isAlive() && b.distanceTo(player) <= LURE_LOST)) {
				LURES.remove(l);
				clearLure(l);
				continue;
			}
			lure(player, l, now);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			CompoundTag notes = notes(player);
			if (!notes.getBooleanOr("lure", false) || now < notes.getLongOr("lure_at", Long.MAX_VALUE) || !ZFighterPatrolRelief.of(player).open()
				|| lureFor(player.getUUID()) != null || player.isSpectator() || !player.onGround() || !carrying(player)) {
				continue;
			}
			ServerLevel level = player.level();
			boolean road = level.getBlockState(player.blockPosition().below()).is(Blocks.DIRT_PATH)
				|| now >= notes.getLongOr("lure_at", now) + LURE_ANY_ROAD - LURE_AFTER;
			if (!road || !level.canSeeSky(player.blockPosition().above())
				|| !level.getEntitiesOfClass(AbstractVillager.class, player.getBoundingBox().inflate(TOWN_NEAR), LivingEntity::isAlive).isEmpty()) {
				continue;
			}
			Vec3 ahead = player.getLookAngle().multiply(1.0, 0.0, 1.0);
			ahead = ahead.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : ahead.normalize();
			Vec3 at = player.position().add(ahead.scale(LURE_AHEAD));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
			ZFighterRogue bandit = ZFighterRaiders.raider(level, ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, false, 0, BANDIT_TAG, r -> {
			});
			if (bandit == null) {
				continue;
			}
			bandit.setCustomName(Component.translatable("entity.jaymospowers.patrol_bandit"));
			notes.putBoolean("lure", false);
			save(player, notes);
			LURES.add(new Lure(player.getUUID(), bandit, now));
		}
	}

	private static void lure(ServerPlayer player, Lure l, long now) {
		ZFighterRogue bandit = l.bandit;
		if (l.stage == 0 && bandit.isAlive()) {
			bandit.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (bandit.distanceTo(player) > LURE_CLOSE) {
				bandit.getNavigation().moveTo(player, 0.7);
				return;
			}
			bandit.getNavigation().stop();
			l.stage = 1;
			l.asked = now;
			ZFighterNpcs.ask(player, bandit, Component.translatable(key("patrol.jaymospowers.relief.lure.ask", LINES, bandit)), List.of(
				ZFighterNpcs.Option.of("patrol.jaymospowers.relief.lure.opt.give", true, () -> handOver(player, l)),
				ZFighterNpcs.Option.of("patrol.jaymospowers.relief.lure.opt.refuse", true, () -> bandOut(player, l))));
		} else if (l.stage == 1 && now - l.asked > LURE_ASK_WAIT) {
			bandOut(player, l);
		} else if (l.stage == 3 && now - l.asked > 200) {
			clearLure(l);
			LURES.remove(l);
		}
	}

	/** The bundle given up: he grins and walks off with it (the run needs leaves again). */
	private static void handOver(ServerPlayer player, Lure l) {
		if (l.stage != 1 || !l.bandit.isAlive()) {
			return;
		}
		int left = ZFighterPatrolRelief.LEAVES;
		for (ItemStack stack : player.getInventory()) {
			if (left > 0 && stack.is(Eden.DRIED_LIMPHIUM_LEAF)) {
				int took = Math.min(left, stack.getCount());
				stack.shrink(took);
				left -= took;
			}
		}
		ZFighterTales.tell(player, l.bandit, Component.translatable(key("patrol.jaymospowers.relief.lure.thanks", LINES, l.bandit)));
		l.stage = 3;
		l.asked = player.level().getGameTime();
		Vec3 away = l.bandit.position().add(l.bandit.position().subtract(player.position()).normalize().scale(20.0));
		l.bandit.getNavigation().moveTo(away.x, away.y, away.z, 0.9);
	}

	/** Refused: he whistles, and his band steps out of hiding around you. */
	private static void bandOut(ServerPlayer player, Lure l) {
		if (l.stage != 1 && l.stage != 0) {
			return;
		}
		l.stage = 2;
		ServerLevel level = player.level();
		if (l.bandit.isAlive()) {
			ZFighterTales.tell(player, l.bandit, Component.translatable(key("patrol.jaymospowers.relief.lure.signal", LINES, l.bandit)));
			level.playSound(null, l.bandit.getX(), l.bandit.getY(), l.bandit.getZ(), WHISTLE, SoundSource.HOSTILE, 1.0F, 0.9F);
		}
		int count = BAND_MIN + level.getRandom().nextInt(BAND_MAX - BAND_MIN + 1);
		for (int i = 0; i < count; i++) {
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			double distance = 9.0 + level.getRandom().nextDouble() * 5.0;
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(player.getX() + Math.cos(angle) * distance, 0, player.getZ() + Math.sin(angle) * distance));
			ZFighterRogue man = ZFighterRaiders.raider(level, ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, false, 0, BANDIT_TAG, r -> {
			});
			if (man != null) {
				man.setCustomName(Component.translatable("entity.jaymospowers.patrol_bandit.band"));
				level.playSound(null, ground, SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.HOSTILE, 1.0F, 0.8F);
				l.band.add(man);
				man.setTarget(player);
			}
		}
		if (l.bandit.isAlive()) {
			l.bandit.setTarget(player);
		}
	}

	private static void clearLure(Lure l) {
		if (l.bandit.isAlive() && (l.stage == 3 || !com.jaymospowers.core.wounds.Downed.isDowned(l.bandit))) {
			if (l.bandit.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.POOF, l.bandit.getX(), l.bandit.getY() + 0.5, l.bandit.getZ(), 6, 0.3, 0.3, 0.3, 0.02);
			}
			l.bandit.discard();
		}
		for (ZFighterRogue man : l.band) {
			if (man.isAlive() && !com.jaymospowers.core.wounds.Downed.isDowned(man)) {
				man.discard();
			}
		}
	}

	private static @Nullable Lure lureFor(UUID player) {
		for (Lure l : LURES) {
			if (l.player.equals(player)) {
				return l;
			}
		}
		return null;
	}

	private static boolean lured(Entity e) {
		for (Lure l : LURES) {
			if (l.bandit == e || l.band.contains(e)) {
				return true;
			}
		}
		return false;
	}

	private static boolean carrying(ServerPlayer player) {
		int count = 0;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(Eden.DRIED_LIMPHIUM_LEAF)) {
				count += stack.getCount();
			}
		}
		return count >= ZFighterPatrolRelief.LEAVES;
	}

	/** A road bandit holds off while he talks his lure. */
	static boolean holds(ZFighterRogue rogue, @Nullable LivingEntity target) {
		if (!rogue.entityTags().contains(BANDIT_TAG)) {
			return false;
		}
		for (Lure l : LURES) {
			if (l.bandit == rogue) {
				return l.stage < 2;
			}
		}
		return false;
	}

	/** Whether {@code rogue} is one of the road bandits (kept like a raider band's men). */
	static boolean bandit(ZFighterRogue rogue) {
		return rogue.entityTags().contains(BANDIT_TAG);
	}

	// ---------------------------------------------------------------- GP7, the skip writ

	/** The Commander has landed: he grumbles, and asks why you couldn't handle it. */
	public static void writLanded(ServerPlayer player, LivingEntity man) {
		ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.writ.grumble", LINES, man)));
		ZFighterSagaBeats.later(70, () -> {
			if (man.isAlive() && !player.isRemoved()) {
				ZFighterTales.tell(player, man, Component.translatable(key("patrol.jaymospowers.writ.why", LINES, man)));
			}
		});
	}

	/**
	 * The captains are down: the Commander stays a moment to tell {@code player} about planet {@code planet}'s boss (who then takes a
	 * little more from them), and goes.
	 */
	public static void writDone(ServerLevel level, ServerPlayer player, LivingEntity man, @Nullable PodEntity pod, int planet) {
		if (planet >= 0) {
			CompoundTag notes = notes(player);
			notes.putInt("briefed", notes.getIntOr("briefed", 0) | 1 << planet);
			save(player, notes);
			if (man instanceof Mob mob) {
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			}
			ZFighterTales.tell(player, man, Component.translatable("patrol.jaymospowers.writ.boss." + ZFighterSpaceMissions.key(planet)));
		}
		ZFighterSagaBeats.later(WRIT_STAY, () -> {
			Vec3 at = man.position();
			level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.5, at.z, 20, 0.6, 0.3, 0.6, 0.05);
			man.discard();
			if (pod != null && !pod.isRemoved()) {
				ZFighterPatrol.writLeave(level, pod);
			}
		});
	}

	/** (From {@link ZFighterHooks#modifyDamage}) A boss the Commander told you about takes a little more from you. */
	public static float briefed(LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0.0F || !(source.getEntity() instanceof ServerPlayer player) || !victim.entityTags().contains(ZFighterSpaceMissions.BOSS_TAG)) {
			return damage;
		}
		int planet = ZFighterSpaceMissions.planetOf(victim.level());
		return planet >= 0 && (player.getAttachedOrElse(NOTES, new CompoundTag()).getIntOr("briefed", 0) & 1 << planet) != 0 ? damage * BRIEFED : damage;
	}

	// ---------------------------------------------------------------- the hails wheel

	/**
	 * (From {@link ZFighterWords#hailed}) A word to someone on the world of your warrant (where he was seen), or to your partner
	 * (his word: argue, or play your parts). True if answered here.
	 */
	static boolean hailed(ServerPlayer player, LivingEntity who, String act) {
		boolean mean = switch (act) {
			case "antagonize", "mock", "rude_gesture", "tease" -> true;
			default -> false;
		};
		LivingEntity partner = partnerOf(player);
		if (partner == who) {
			partnerWord(player, who, null);
			return true;
		}
		return !mean && PatrolCases.asked(player, who);
	}

	// ---------------------------------------------------------------- listeners

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 20 == 0) {
			patients(server);
		}
		if (now % 10 == 0) {
			lures(server);
		}
	}

	private static void hurt(LivingEntity entity, DamageSource source, float taken) {
		if (taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		// a raider band's man hit: you fought the band
		if (entity.entityTags().contains(ZFighterRaiders.TAG)) {
			UUID band = ZFighterRaiders.bandOf(entity.getUUID());
			if (band != null) {
				BAND_FOES.computeIfAbsent(band, k -> new HashSet<>()).add(player.getUUID());
			}
		}
		// the crook hits the patrolman come for them: that's a refusal
		if (entity.entityTags().contains(ZFighterPatrol.TAG)) {
			ZFighterPatrol.Visit visit = entity.getAttached(ZFighterPatrol.VISIT);
			if (visit != null && visit.cause() == ZFighterPatrol.Cause.ARREST && visit.target().filter(player.getUUID()::equals).isPresent()
				&& !entity.entityTags().contains(REFUSED_TAG)) {
				refused(player, entity, notes(player).getBooleanOr("sent_old", false) ? "patrol.jaymospowers.arrest.old" : "patrol.jaymospowers.arrest");
			}
		}
	}

	/** A world's boss down: the Commander's word on it is spent. */
	private static void died(LivingEntity dead, DamageSource source) {
		if (!dead.entityTags().contains(ZFighterSpaceMissions.BOSS_TAG) || !(dead.level() instanceof ServerLevel level)) {
			return;
		}
		int planet = ZFighterSpaceMissions.planetOf(level);
		if (planet < 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			CompoundTag notes = notes(player);
			int briefed = notes.getIntOr("briefed", 0);
			if ((briefed & 1 << planet) != 0 && player.distanceTo(dead) < 96.0) {
				notes.putInt("briefed", briefed & ~(1 << planet));
				save(player, notes);
			}
		}
	}
}
