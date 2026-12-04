package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;

/**
 * Masters (needs Jaymo's Kingdoms). Every kingdom has one: its eldest villager (an elder of 8 days or more where folk
 * age), who teaches a Z Fighter the kingdom thinks well of ({@link #GOOD_REPUTATION}) and who isn't on the Rogue's
 * path. Every barbarian camp has a dark master, who teaches Rogues and fighters beaten often enough to be hungry
 * ({@link #DARK_DEFEATS}), and whose lessons draw blood. A master is marked with a tag, and a faint glow of motes once
 * you've found him ({@link ZFighterMasterWays}: watch a good one's dawn form; a dark one finds you).
 * <p>
 * Ask one for today's lesson, once a day: a master who won't teach you says why ({@link ZFighterMasterWays#refusal}); one
 * who will plays it out ({@link ZFighterLessons}: a good one's shown-then-tried technique, a dark one's cruel ask and
 * beating). He teaches a technique you haven't learned (the one that answers what's been beating you, if you lack it; else
 * good masters favour guarding ones, dark masters killing ones, never the Spirit Bomb) and, once you know them all, a step
 * in your form instead (mastery of your highest form; before Super, a share of the hardship that opens it). Every lesson
 * also pays TP. A style is picked by sparring and taken by practice ({@link ZFighterStyleSpar}).
 */
final class ZFighterMasters {
	static final String TAG = "jaymospowers_master";
	static final String DARK_TAG = "jaymospowers_dark_master";
	static final int GOOD_REPUTATION = 100;
	static final int DARK_DEFEATS = 3;
	static final long ELDER_DAYS = 8L;
	static final int LESSON_TP = 75;
	static final int LESSON_MASTERY = 1000;
	static final int DARK_HARDSHIP = 6;
	static final float DARK_PRICE = 6.0F;
	static final int SCAN = 200;
	static final double NEAR = 96.0;
	static final double CAMP = 48.0;
	static final long DAY = 24000L;
	/** Good masters teach these first, then the rest; dark masters the other order. */
	private static final int[] GOOD_ORDER = {ZFighterTraining.KI_BARRIER, ZFighterTraining.SOLAR_FLASH, ZFighterTraining.HOMING_VOLLEY,
		ZFighterTraining.KI_DISC, ZFighterTraining.KI_BOMB};
	private static final int[] DARK_ORDER = {ZFighterTraining.KI_DISC, ZFighterTraining.KI_BOMB, ZFighterTraining.HOMING_VOLLEY,
		ZFighterTraining.SOLAR_FLASH, ZFighterTraining.KI_BARRIER};

	/** The day (game time / a day) of his last lesson. */
	public static final AttachmentType<Long> LESSON = AttachmentRegistry.create(JaymosPowers.id("zfighter_lesson"),
		builder -> builder.persistent(Codec.LONG));

	private ZFighterMasters() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterMasters::tick);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			boolean dark = entity.entityTags().contains(DARK_TAG);
			if (!dark && !entity.entityTags().contains(TAG) || hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()
				|| !player.isShiftKeyDown() || ZFighterNpcs.viaMca(entity)) {
				// ((0.17.146) with MCA, "Talk about training" in his menu: talk)
				return InteractionResult.PASS;
			}
			if (!level.isClientSide() && player instanceof ServerPlayer server) {
				teach(server, entity, dark);
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (now % 20 == 0) {
			glow(level);
		}
		// (0.17.53) a master held for a fusion is out of the world: don't pick another meanwhile
		if (now % SCAN != 0 || !ZFighterKingdoms.present() || ZFighterMasterFusion.holding()) {
			return;
		}
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(server)) {
			boolean kingdom = "KINGDOM".equals(s.type());
			boolean camp = "BARBARIAN".equals(s.type());
			if (!kingdom && !camp || level.getNearestPlayer(s.seat().getX(), s.seat().getY(), s.seat().getZ(), NEAR, false) == null) {
				continue;
			}
			String tag = kingdom ? TAG : DARK_TAG;
			AABB around = new AABB(s.seat()).inflate(CAMP);
			if (!level.getEntitiesOfClass(LivingEntity.class, around, e -> e.isAlive() && e.entityTags().contains(tag)).isEmpty()) {
				continue;
			}
			LivingEntity pick = kingdom ? elder(level, s) : camper(level, s, around);
			if (pick != null) {
				pick.addTag(tag);
				if (pick instanceof Mob mob) {
					mob.setPersistenceRequired();
				}
			}
		}
	}

	/** A kingdom's eldest grown villager (8 days or more where folk age; any grown one where they don't). */
	private static LivingEntity elder(ServerLevel level, ZFighterKingdoms.Settlement s) {
		List<Villager> people = ZFighterKingdoms.people(level, s).stream().filter(v -> !v.isBaby()).toList();
		boolean ageing = people.stream().anyMatch(v -> ZFighterKingdoms.grownDays(level, v) >= 0);
		if (!ageing) {
			return people.isEmpty() ? null : people.get(level.getRandom().nextInt(people.size()));
		}
		return people.stream().filter(v -> ZFighterKingdoms.grownDays(level, v) >= ELDER_DAYS)
			.max(Comparator.comparingLong(v -> ZFighterKingdoms.grownDays(level, v))).orElse(null);
	}

	/** One of a barbarian camp's own (never its chief, who sits nearest the seat). */
	private static LivingEntity camper(ServerLevel level, ZFighterKingdoms.Settlement s, AABB around) {
		List<LivingEntity> folk = level.getEntitiesOfClass(LivingEntity.class, around,
			e -> e.isAlive() && !e.isBaby() && ZFighterKingdoms.factionOf(e) == s.id());
		if (folk.size() < 2) {
			return null;
		}
		LivingEntity chief = folk.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(s.seat())))).orElse(null);
		return folk.stream().filter(e -> e != chief).max(Comparator.comparingDouble(e -> e.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(s.seat())))).orElse(null);
	}

	/** Masters near a player shimmer: pale motes for a master, soul fire for a dark one. */
	private static void glow(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (!Powers.has(player, ZFighterPower.INSTANCE)) {
				continue;
			}
			for (LivingEntity master : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(24.0),
				e -> e.entityTags().contains(TAG) || e.entityTags().contains(DARK_TAG))) {
				boolean dark = master.entityTags().contains(DARK_TAG);
				if (!ZFighterMasterWays.found(player, master)) {
					// (M1: no motes on one you haven't found)
					continue;
				}
				player.level().sendParticles(player, dark ? ParticleTypes.SOUL_FIRE_FLAME : MagicFx.LIGHT, false, false, master.getX(),
					master.getY() + master.getBbHeight() + 0.3, master.getZ(), 2, 0.25, 0.1, 0.25, 0.01);
			}
		}
	}

	/**
	 * (0.17.146) A master's talk (MCA's "Talk about training"): his lesson for the day, and the old story and its jobs
	 * (the sagas, side jobs and the town's errands, {@link ZFighterSagas#speak}).
	 */
	static void talk(ServerPlayer player, LivingEntity master) {
		boolean dark = master.entityTags().contains(DARK_TAG);
		Long last = player.getAttached(LESSON);
		boolean today = last != null && last >= player.level().getGameTime() / DAY && !player.isCreative();
		Runnable back = () -> talk(player, master);
		boolean fighter = Powers.has(player, ZFighterPower.INSTANCE);
		java.util.List<ZFighterNpcs.Option> options = new java.util.ArrayList<>(java.util.List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.lesson", fighter && !today, () -> ZFighterNpcs.reply(player, master, () -> teach(player, master, dark), back)),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.story", fighter, () -> ZFighterNpcs.reply(player, master, () -> ZFighterSagas.speak(player, master, false), back)),
			// (gaps 2, M5) a fighting style, learned once: he spars you and picks, then you practise its form with him
			styleOption(player, master, fighter, back)));
		if (ZFighterPotential.verdantElder(master)) {
			// (gaps 2) a Verdant elder's rite
			options.add(ZFighterPotential.option(player, master, false, back));
		}
		// (Z Fighter beat sheet, Z10) he greets you by what he remembers of you
		if (fighter && !ZFighterMasterWays.found(player, master)) {
			// (M1) one you haven't found doesn't know you
			ZFighterNpcs.ask(player, master, Component.translatable("ways.jaymospowers.stranger." + (dark ? "dark" : "good")), options);
			return;
		}
		// (M6) the fight you shared, while it's fresh
		String fought = fighter && !dark ? ZFighterMasterVoice.greeting(player, master) : null;
		String greet = !fighter ? "no_spark" : fought != null ? fought : today ? "greet_today" : ZFighterMemory.greeting(player, dark);
		if ("greet_watched".equals(greet)) {
			ZFighterMemory.watched(player, false);
		}
		ZFighterNpcs.ask(player, master, Component.translatable((dark ? "talk.jaymospowers.dark_master." : "talk.jaymospowers.master.") + greet), options);
	}

	/** The style part of his talk: learn one (he spars you to pick it), or practise the one he picked. */
	private static ZFighterNpcs.Option styleOption(ServerPlayer player, LivingEntity master, boolean fighter, Runnable back) {
		int pending = ZFighterStyleSpar.pending(player);
		if (pending >= 0) {
			net.minecraft.nbt.CompoundTag tag = player.getAttached(ZFighterMasterWays.WAYS);
			boolean his = tag != null && master.getStringUUID().equals(tag.getStringOr("styleMaster", ""));
			return ZFighterNpcs.Option.of("talk.jaymospowers.master.practise", fighter && his && ZFighterStyleSpar.canPractise(player),
				() -> ZFighterNpcs.reply(player, master, () -> ZFighterStyleSpar.practise(player, master), back));
		}
		return ZFighterNpcs.Option.of("talk.jaymospowers.master.learn_style", fighter && !ZFighterStyles.learned(player),
			() -> ZFighterNpcs.reply(player, master, () -> {
				boolean dark = master.entityTags().contains(DARK_TAG);
				if (!ZFighterMasterWays.found(player, master)) {
					ZFighterTales.tell(player, master, Component.translatable("ways.jaymospowers.stranger." + (dark ? "dark" : "good")));
					return;
				}
				int id = dark ? -1 : settlementOf(player, master);
				String refusal = ZFighterMasterWays.refusal(player, master, dark, id < 0 ? GOOD_REPUTATION : ZFighterKingdoms.reputation(player, id));
				if (refusal != null) {
					ZFighterTales.tell(player, master, Component.translatable("ways.jaymospowers.refuse." + refusal));
					return;
				}
				ZFighterStyleSpar.spar(player, master);
			}, back));
	}

	/**
	 * {@code player} asks {@code master} for today's lesson: a master you haven't found doesn't know you (M1), one who won't
	 * teach says why and what would change it (M4), and one who will begins the lesson's scene ({@link ZFighterLessons}).
	 */
	private static void teach(ServerPlayer player, Entity master, boolean dark) {
		if (!(master instanceof LivingEntity living)) {
			return;
		}
		String who = dark ? "dark_master" : "master";
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			ZFighterTales.tell(player, living, Component.translatable("talk.jaymospowers." + who + ".no_spark"));
			return;
		}
		if (!ZFighterMasterWays.found(player, living)) {
			ZFighterTales.tell(player, living, Component.translatable("ways.jaymospowers.stranger." + (dark ? "dark" : "good")));
			return;
		}
		int id = dark ? -1 : settlementOf(player, master);
		int reputation = id < 0 ? GOOD_REPUTATION : ZFighterKingdoms.reputation(player, id);
		String refusal = ZFighterMasterWays.refusal(player, living, dark, reputation);
		if (refusal != null) {
			ZFighterTales.tell(player, living, Component.translatable("ways.jaymospowers.refuse." + refusal));
			return;
		}
		long day = player.level().getGameTime() / DAY;
		Long last = player.getAttached(LESSON);
		if (last != null && last >= day && !player.isCreative()) {
			ZFighterTales.tell(player, living, Component.translatable("talk.jaymospowers." + who + ".greet_today"));
			return;
		}
		if (ZFighterLessons.busy(player)) {
			return;
		}
		ZFighterLessons.begin(player, living, dark);
	}

	/**
	 * The lesson's scene is done (the ring met, or the beating taken): the technique is {@code player}'s (the one that answers
	 * what's been beating them, {@code prefer}, if they lack it), with its TP, and a dark one's hardship and corruption.
	 */
	static void taught(ServerPlayer player, LivingEntity master, boolean dark, int prefer) {
		player.setAttached(LESSON, player.level().getGameTime() / DAY);
		// (Z10) remembered: who taught you, and whether you bled for a dark one (a good master grows cold to that)
		boolean cold = !dark && ZFighterMemory.cold(player);
		ZFighterMemory.lesson(player, master.getUUID(), dark);
		// (L8) his name kept, for the god form's ring: a master who taught you stands in it as a spirit
		ZFighterMemory.teacherName(player, master.getUUID(), master.getName().getString());
		if (dark) {
			ZFighterMasterWays.darkTaken(player);
		} else {
			// (0.17.50) a good master's lesson is a bond the god form's ring can call on
			ZFighterGodRitual.lessonTaught(player);
		}
		Component lesson = lesson(player, dark, prefer);
		ZFighterTraining.grant(player, cold ? LESSON_TP / 2 : LESSON_TP);
		ZFighterTales.tell(player, master, Component.translatable((dark ? "lesson.jaymospowers.dark.taught" : cold ? "lesson.jaymospowers.taught_cold"
			: "lesson.jaymospowers.taught"), lesson));
		player.sendOverlayMessage(Component.translatable("lesson.jaymospowers.learned", lesson).withStyle(dark ? ChatFormatting.DARK_PURPLE : ChatFormatting.AQUA));
		ServerLevel level = player.level();
		if (dark) {
			// (the beating was the price in blood)
			ZFighterPower.addHardship(player, DARK_HARDSHIP);
			ZFighterCorruption.darkLesson(player);
			level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.6F, 1.4F);
		} else {
			level.sendParticles(MagicFx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
	}

	/** The kingdom a master lives in: the nearest standing kingdom seat. */
	private static int settlementOf(ServerPlayer player, Entity master) {
		int best = -1;
		double bestDistance = Double.MAX_VALUE;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(player.level().getServer())) {
			double d = s.seat().distSqr(master.blockPosition());
			if ("KINGDOM".equals(s.type()) && d < bestDistance) {
				bestDistance = d;
				best = s.id();
			}
		}
		return best;
	}

	/** Teaches the lesson and says what it was. */
	static Component lesson(ServerPlayer player, boolean dark) {
		return lesson(player, dark, -1);
	}

	/** Teaches the lesson ({@code prefer} first if they lack it: what's been beating them) and says what it was. */
	static Component lesson(ServerPlayer player, boolean dark, int prefer) {
		ZFighterTraining.Data data = ZFighterTraining.of(player);
		if (prefer >= 0 && !data.knows(prefer)) {
			ZFighterTraining.learn(player, data, prefer);
			ZFighterMasterWays.answered(player);
			return Component.translatable(ZFighterLineage.techniqueKey(player, prefer));
		}
		for (int technique : dark ? DARK_ORDER : GOOD_ORDER) {
			if (!data.knows(technique)) {
				ZFighterTraining.learn(player, data, technique);
				return Component.translatable(ZFighterLineage.techniqueKey(player, technique));
			}
		}
		int open = ZFighterTraining.formsOpen(player);
		if (open == 0) {
			ZFighterPower.addHardship(player, ZFighterBattle.SUPER_HARDSHIP / 4);
			return Component.translatable("message.jaymospowers.zfighter_lesson_hardship");
		}
		ZFighterTraining.master(player, open, LESSON_MASTERY);
		return Component.translatable("message.jaymospowers.zfighter_lesson_mastery", Component.translatable(ZFighterLineage.formKey(player, open)));
	}
}
