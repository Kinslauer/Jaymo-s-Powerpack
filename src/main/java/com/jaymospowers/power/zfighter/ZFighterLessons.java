package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A master's lesson as a scene (Z Fighter beat sheet M2, M3).
 * <ul>
 * <li><b>A good master</b> shows the technique on a target (a tree by him, or a boulder he has you set up), then you try
 * it: a ring closes on the target and you strike (swing) as it meets ({@link #MEET_EARLY}/{@link #MEET_LATE} ticks
 * either side). Miss and he shows it again; there's no limit. Land it and it's learned. What he teaches answers what's
 * been beating you lately ({@link ZFighterMasterWays#answer}), else his usual order.</li>
 * <li><b>A dark master</b> first asks something cruel of you ({@link #ACTS}): down a town guard, make a child run from
 * you in fear, lift something from a beggar, or kill a farm's animal in front of the farmer. Doing it weighs on your life
 * ({@link #CRUEL_KARMA}). Refuse and there's no lesson that day. Done, the lesson is a beating you must lose: he lands
 * blow after blow ({@link #BLOWS}) and you wake with the technique and the bruise.</li>
 * </ul>
 */
public final class ZFighterLessons {
	/** The show, the ring closing, and the window either side of its meeting the target (ticks). */
	static final int SHOW_TICKS = 60, DEMO_AT = 25, RING_TICKS = 50, MEET_EARLY = 6, MEET_LATE = 4;
	/** Walk off this far and the lesson's off (not spent); how far a tree may be for a target, and where a boulder goes. */
	static final double WALKED_OFF = 24.0, TREE_NEAR = 8.0, BOULDER_OFF = 5.0, STRIKE_FROM = 16.0;
	static final float AIMED = 0.75F;
	static final int LESSON_COLOR = 0x9FE3FF, YOUR_COLOR = 0xFFE27A;
	/** The dark master's asks; what a cruel act weighs; the beating (blows, ticks apart, what each takes, never below that). */
	static final String[] ACTS = {"guard", "child", "beggar", "animal"};
	static final int GUARD = 0, CHILD = 1, BEGGAR = 2, ANIMAL = 3;
	static final float CRUEL_KARMA = -6.0F;
	static final int BLOWS = 5, BLOW_EVERY = 14, OUT_TICKS = 100;
	static final float BLOW_HARM = 3.0F, STRUCK_HARM = 5.0F, LEAST_LEFT = 3.0F;
	static final double CHILD_NEAR = 3.0, FARMER_SEES = 16.0;
	static final int DARK_COLOR = 0x5A1E6E;

	private enum Phase { SHOW, TRY, WALK, BEAT, OUT }

	private static final class Scene {
		final UUID player, master;
		final boolean dark;
		final int prefer;
		Phase phase;
		long at;
		Vec3 target = Vec3.ZERO;
		final List<BlockPos> boulder = new ArrayList<>();
		int tries, blows;
		boolean struck;

		Scene(UUID player, UUID master, boolean dark, int prefer, Phase phase, long at) {
			this.player = player;
			this.master = master;
			this.dark = dark;
			this.prefer = prefer;
			this.phase = phase;
			this.at = at;
		}
	}

	private static final Identifier FIRST = com.jaymospowers.JaymosPowers.id("zfighter_dark_lesson");
	private static final Map<UUID, Scene> SCENES = new HashMap<>();
	/** A guard you struck lately (for the dark master's ask): who, when. */
	private static final Map<UUID, Map<UUID, Long>> STRUCK_GUARDS = new HashMap<>();

	private ZFighterLessons() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterLessons::tick);
		AttackEntityCallback.EVENT.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		AttackEntityCallback.EVENT.register(FIRST, (player, world, hand, entity, hit) -> {
			Scene s = world.isClientSide() ? null : SCENES.get(player.getUUID());
			if (s == null || !s.dark || !entity.getUUID().equals(s.master)) {
				return InteractionResult.PASS;
			}
			// (struck back at: no crime, no harm to him, and the blows come harder)
			s.struck = true;
			return InteractionResult.FAIL;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			for (Scene s : SCENES.values()) {
				if (s.dark && entity.getUUID().equals(s.master)) {
					// (you can't win this one: he takes no harm, and you only make it worse)
					if (source.getEntity() instanceof ServerPlayer sp && sp.getUUID().equals(s.player)) {
						s.struck = true;
					}
					return false;
				}
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player && asked(player) == GUARD && guard(entity)) {
				STRUCK_GUARDS.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).put(entity.getUUID(), player.level().getGameTime());
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && asked(player) == ANIMAL && entity instanceof Animal animal
				&& !(animal instanceof TamableAnimal pet && pet.isTame())) {
				LivingEntity farmer = farmerWatching(player.level(), animal);
				if (farmer != null) {
					ZFighterTales.tell(player, farmer, Component.translatable("lesson.jaymospowers.dark.farmer"));
					done(player);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Scene s : SCENES.values()) {
				for (ServerLevel level : server.getAllLevels()) {
					clearBoulder(level, s);
				}
			}
			SCENES.clear();
			STRUCK_GUARDS.clear();
		});
	}

	static boolean busy(ServerPlayer player) {
		return SCENES.containsKey(player.getUUID());
	}

	// ---------------------------------------------------------------- starting

	/** {@code master} has agreed to teach {@code player} today: the scene begins (a dark master asks his price first). */
	static void begin(ServerPlayer player, LivingEntity master, boolean dark) {
		if (busy(player)) {
			return;
		}
		long now = player.level().getGameTime();
		if (!dark) {
			Scene s = new Scene(player.getUUID(), master.getUUID(), false, ZFighterMasterWays.answer(player), Phase.SHOW, now);
			s.target = target(player.level(), master, player, s);
			SCENES.put(player.getUUID(), s);
			ZFighterTales.tell(player, master, Component.translatable("lesson.jaymospowers.show.first"));
			return;
		}
		int act = asked(player);
		if (act < 0) {
			ask(player, master);
			return;
		}
		if (!doneAsk(player)) {
			ZFighterTales.tell(player, master, Component.translatable("lesson.jaymospowers.dark.not_yet." + ACTS[act]));
			return;
		}
		SCENES.put(player.getUUID(), new Scene(player.getUUID(), master.getUUID(), true, ZFighterMasterWays.answer(player), Phase.WALK, now));
		ZFighterTales.tell(player, master, Component.translatable("lesson.jaymospowers.dark.stand"));
	}

	/** The dark master names his price. */
	private static void ask(ServerPlayer player, LivingEntity master) {
		List<Integer> can = new ArrayList<>(List.of(CHILD, ANIMAL));
		if (ZFighterKingdoms.present()) {
			can.add(GUARD);
			can.add(BEGGAR);
		}
		int act = can.get(player.getRandom().nextInt(can.size()));
		ZFighterNpcs.ask(player, master, Component.translatable("lesson.jaymospowers.dark.ask." + ACTS[act]), List.of(
			ZFighterNpcs.Option.of("lesson.jaymospowers.dark.yes", true, () -> {
				CompoundTag tag = ZFighterMasterWays.ways(player);
				tag.putInt("ask", act);
				tag.putBoolean("askDone", false);
				ZFighterMasterWays.keep(player, tag);
				ZFighterTales.tell(player, master, Component.translatable("lesson.jaymospowers.dark.go"));
			}),
			ZFighterNpcs.Option.of("lesson.jaymospowers.dark.no", true, () -> {
				// refused: no lesson today
				player.setAttached(ZFighterMasters.LESSON, player.level().getGameTime() / ZFighterMasters.DAY);
				ZFighterTales.tell(player, master, Component.translatable("lesson.jaymospowers.dark.refused"));
			})));
	}

	/** The cruel act the dark master asked of {@code player} and still waits on, or -1. */
	static int asked(ServerPlayer player) {
		CompoundTag tag = player.getAttached(ZFighterMasterWays.WAYS);
		return tag == null || !tag.contains("ask") ? -1 : tag.getIntOr("ask", -1);
	}

	private static boolean doneAsk(ServerPlayer player) {
		CompoundTag tag = player.getAttached(ZFighterMasterWays.WAYS);
		return tag != null && tag.getBooleanOr("askDone", false);
	}

	/** The asked act is done: it weighs on the life, and the colour goes out of things a moment. */
	private static void done(ServerPlayer player) {
		if (doneAsk(player)) {
			return;
		}
		CompoundTag tag = ZFighterMasterWays.ways(player);
		tag.putBoolean("askDone", true);
		ZFighterMasterWays.keep(player, tag);
		Karma.add(player, CRUEL_KARMA);
		ZFighterScenes.dread(player);
	}

	// ---------------------------------------------------------------- the cruel acts

	private static boolean guard(Entity e) {
		return e instanceof LivingEntity l && Boolean.TRUE.equals(KingdomsCompat.call("Downed", "isGuard", new Class<?>[] {LivingEntity.class}, false, l));
	}

	private static boolean downed(Entity e) {
		return !e.isAlive() || Downed.isDowned(e) || Boolean.TRUE.equals(KingdomsCompat.call("Downed", "isDowned", new Class<?>[] {Entity.class}, false, e));
	}

	private static @Nullable LivingEntity farmerWatching(ServerLevel level, LivingEntity animal) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, animal.getBoundingBox().inflate(FARMER_SEES),
			v -> v.isAlive() && !v.isBaby() && v.getVillagerData().profession().is(VillagerProfession.FARMER) && v.hasLineOfSight(animal))) {
			return v;
		}
		return null;
	}

	/** (Jaymo's Kingdoms' pickpocketing, by name) {@code player} lifted something from {@code mark}; {@code beggar}: a drifter. */
	public static void lifted(ServerPlayer player, LivingEntity mark, boolean beggar) {
		if (beggar && asked(player) == BEGGAR) {
			done(player);
		}
	}

	/** (From the swing hook) {@code player} swung: a strike at a lesson's ring, or a child scared off. */
	public static void swung(ServerPlayer player) {
		ZFighterStyleSpar.swung(player);
		// (L5) one watching the trial from the doorway shouts
		ZFighterTrialBeats.swung(player);
		Scene s = SCENES.get(player.getUUID());
		if (s != null && s.phase == Phase.TRY) {
			strike(player, s);
			return;
		}
		if (asked(player) == CHILD && !doneAsk(player)) {
			Vec3 look = player.getLookAngle();
			for (Villager child : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(CHILD_NEAR), Villager::isBaby)) {
				Vec3 to = child.position().subtract(player.position()).normalize();
				if (to.dot(look) > 0.5) {
					// they run, crying
					Vec3 away = child.position().add(child.position().subtract(player.position()).multiply(1.0, 0.0, 1.0).normalize().scale(14.0));
					child.getNavigation().moveTo(away.x, away.y, away.z, 0.9);
					child.playSound(SoundEvents.VILLAGER_HURT, 1.0F, 1.6F);
					ZFighterTales.tell(player, child, Component.translatable("lesson.jaymospowers.dark.child"));
					done(player);
					return;
				}
			}
		}
	}

	// ---------------------------------------------------------------- the good master's scene

	/** What he shows it on: a tree near him, else a boulder set down a few steps from him (taken up after). */
	private static Vec3 target(ServerLevel level, LivingEntity master, ServerPlayer player, Scene s) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		BlockPos at = master.blockPosition();
		int r = (int)TREE_NEAR;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, 0, -r), at.offset(r, 3, r))) {
			if (level.getBlockState(p).is(BlockTags.LOGS)) {
				double d = p.distSqr(at);
				if (d < bestD && d > 4.0) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		if (best != null) {
			return Vec3.atCenterOf(best);
		}
		Vec3 side = master.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(master.position().add(side.scale(BOULDER_OFF))));
		for (int i = 0; i < 2; i++) {
			BlockPos p = ground.above(i);
			if (level.getBlockState(p).isAir()) {
				level.setBlockAndUpdate(p, i == 0 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.MOSSY_COBBLESTONE.defaultBlockState());
				s.boulder.add(p);
			}
		}
		return Vec3.atCenterOf(ground.above(s.boulder.isEmpty() ? 0 : s.boulder.size() - 1));
	}

	private static void clearBoulder(ServerLevel level, Scene s) {
		for (BlockPos p : s.boulder) {
			if (level.getBlockState(p).is(Blocks.COBBLESTONE) || level.getBlockState(p).is(Blocks.MOSSY_COBBLESTONE)) {
				level.removeBlock(p, false);
			}
		}
		s.boulder.clear();
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Scene> it = SCENES.values().iterator(); it.hasNext(); ) {
			Scene s = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(s.player);
			ServerLevel level = player == null ? null : player.level();
			LivingEntity master = level != null && level.getEntity(s.master) instanceof LivingEntity m && m.isAlive() ? m : null;
			if (player == null || master == null || !player.isAlive() || player.distanceTo(master) > WALKED_OFF && s.phase != Phase.OUT) {
				// walked off (or gone): the lesson isn't spent
				if (level != null) {
					clearBoulder(level, s);
				}
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			boolean over = s.dark ? beating(level, player, master, s, now) : showing(level, player, master, s, now);
			if (over) {
				clearBoulder(level, s);
				it.remove();
			}
		}
		if (server.getTickCount() % 10 == 0) {
			guards(server);
		}
	}

	/** A guard you struck for the dark master's ask, gone down. */
	private static void guards(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Map<UUID, Long>>> it = STRUCK_GUARDS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Map<UUID, Long>> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || asked(player) != GUARD || doneAsk(player)) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			entry.getValue().entrySet().removeIf(g -> {
				Entity guard = player.level().getEntity(g.getKey());
				if (guard != null && downed(guard)) {
					done(player);
					return true;
				}
				return guard == null || now - g.getValue() > 100L;
			});
		}
	}

	private static boolean showing(ServerLevel level, ServerPlayer player, LivingEntity master, Scene s, long now) {
		long t = now - s.at;
		if (master instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(s.target.x, s.target.y, s.target.z);
		}
		if (s.phase == Phase.SHOW) {
			if (t == DEMO_AT) {
				demo(level, master, s.target);
			}
			if (t >= SHOW_TICKS) {
				s.phase = Phase.TRY;
				s.at = now;
				ZFighterTales.tell(player, master, Component.translatable(s.tries == 0 ? "lesson.jaymospowers.try.first" : "lesson.jaymospowers.try.again"));
			}
			return false;
		}
		// the ring closes on the target
		if (t % 4 == 0 && t <= RING_TICKS) {
			float radius = 0.3F + 2.7F * (1.0F - (float)t / RING_TICKS);
			MagicFx.ring(level, s.target, null, radius, t >= RING_TICKS - MEET_EARLY ? YOUR_COLOR : LESSON_COLOR, 5);
		}
		if (t == RING_TICKS) {
			MagicFx.sigil(level, s.target, 0.4F, YOUR_COLOR, 6);
			level.playSound(null, s.target.x, s.target.y, s.target.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 0.6F, 1.6F);
		}
		if (t > RING_TICKS + MEET_LATE) {
			miss(player, master, s, now, "late");
		}
		return false;
	}

	/** He shows it: turns to the target, swings, and the technique leaves his hand and bursts on it. */
	private static void demo(ServerLevel level, LivingEntity master, Vec3 target) {
		master.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 hand = master.getEyePosition().add(target.subtract(master.getEyePosition()).normalize().scale(0.6)).subtract(0.0, 0.4, 0.0);
		MagicFx.orb(level, hand, 0.25F, LESSON_COLOR, 6);
		MagicFx.stroke(level, hand, target, 0.15F, LESSON_COLOR);
		MagicFx.blast(level, target, 0.8F, LESSON_COLOR);
		level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.5F, 1.6F);
		level.playSound(null, target.x, target.y, target.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 0.3F, 1.8F);
	}

	/** {@code player} struck while the ring closed: in time and aimed, it lands; else he shows it again. */
	private static void strike(ServerPlayer player, Scene s) {
		ServerLevel level = player.level();
		long t = level.getGameTime() - s.at;
		LivingEntity master = level.getEntity(s.master) instanceof LivingEntity m ? m : null;
		if (master == null) {
			return;
		}
		Vec3 to = s.target.subtract(player.getEyePosition());
		boolean aimed = to.length() <= STRIKE_FROM && to.normalize().dot(player.getLookAngle()) >= AIMED;
		if (!aimed) {
			// (a swing at nothing much: not a try)
			return;
		}
		if (t < RING_TICKS - MEET_EARLY) {
			miss(player, master, s, level.getGameTime(), "soon");
			return;
		}
		// it lands
		Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.6)).subtract(0.0, 0.3, 0.0);
		MagicFx.orb(level, hand, 0.3F, YOUR_COLOR, 6);
		MagicFx.stroke(level, hand, s.target, 0.2F, YOUR_COLOR);
		MagicFx.blast(level, s.target, 1.1F, YOUR_COLOR);
		level.playSound(null, s.target.x, s.target.y, s.target.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, 1.4F);
		ZFighterTales.tell(player, master, Component.translatable(s.tries == 0 ? "lesson.jaymospowers.landed.first" : "lesson.jaymospowers.landed"));
		ZFighterMasters.taught(player, master, false, s.prefer);
		clearBoulder(level, s);
		SCENES.remove(player.getUUID());
	}

	private static void miss(ServerPlayer player, LivingEntity master, Scene s, long now, String how) {
		s.tries++;
		s.phase = Phase.SHOW;
		s.at = now;
		ZFighterTales.tell(player, master, Component.translatable("lesson.jaymospowers.miss." + how));
	}

	// ---------------------------------------------------------------- the dark master's beating

	private static boolean beating(ServerLevel level, ServerPlayer player, LivingEntity master, Scene s, long now) {
		long t = now - s.at;
		switch (s.phase) {
			case WALK -> {
				if (master instanceof Mob sat && sat.isNoAi() && master.entityTags().contains(ZFighterMasterWays.WANDER_TAG)) {
					// (up off his rock)
					sat.setNoAi(false);
					master.setShiftKeyDown(false);
				}
				if (master instanceof PathfinderMob walker) {
					walker.getLookControl().setLookAt(player, 30.0F, 30.0F);
					if (walker.distanceTo(player) > 2.2) {
						walker.getNavigation().moveTo(player, 0.8);
					} else {
						walker.getNavigation().stop();
					}
				}
				if (t >= 40 && master.distanceTo(player) <= 3.0 || t >= 160) {
					s.phase = Phase.BEAT;
					s.at = now;
				}
				return false;
			}
			case BEAT -> {
				if (master instanceof Mob mob) {
					mob.getNavigation().stop();
					mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				}
				if (t % BLOW_EVERY != 0) {
					return false;
				}
				blow(level, player, master, s);
				if (++s.blows >= BLOWS) {
					s.phase = Phase.OUT;
					s.at = now;
					if (!Downed.knockOut(level, player, OUT_TICKS)) {
						ZFighterScenes.wake(player, OUT_TICKS);
					}
				}
				return false;
			}
			default -> {
				if (t < OUT_TICKS + 20 && (Downed.isDowned(player) || t < OUT_TICKS)) {
					return false;
				}
				ZFighterTales.tell(player, master, Component.translatable(s.struck ? "lesson.jaymospowers.dark.woke_struck" : "lesson.jaymospowers.dark.woke"));
				CompoundTag tag = ZFighterMasterWays.ways(player);
				tag.remove("ask");
				tag.remove("askDone");
				ZFighterMasterWays.keep(player, tag);
				ZFighterMasters.taught(player, master, true, s.prefer);
				return true;
			}
		}
	}

	/** One of his blows: soul-dark, never quite finishing you (struck back at, they land harder). */
	private static void blow(ServerLevel level, ServerPlayer player, LivingEntity master, Scene s) {
		master.swing(s.blows % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		Vec3 chest = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0);
		MagicFx.blast(level, chest, 0.5F, DARK_COLOR);
		float harm = Math.min(s.struck ? STRUCK_HARM : BLOW_HARM, player.getHealth() - LEAST_LEFT);
		if (harm > 0.0F) {
			player.hurtServer(level, level.damageSources().mobAttack(master), harm);
		}
		Vec3 shove = player.position().subtract(master.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.5);
		player.push(shove.x, 0.15, shove.z);
		player.syncVelocity = true;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.0F, 0.7F);
		if (s.blows == 1) {
			ZFighterTales.tell(player, master, Component.translatable("lesson.jaymospowers.dark.blows"));
		}
	}

	/** Whether a scene holds {@code master} (his own business waits). */
	static boolean holds(UUID master) {
		for (Scene s : SCENES.values()) {
			if (s.master.equals(master)) {
				return true;
			}
		}
		return false;
	}
}
