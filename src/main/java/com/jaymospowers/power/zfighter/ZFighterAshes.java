package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The first saga's beats, A Spark in the Ashes (Andy's Z Fighter beat sheet, A1 to A5).
 * <ul>
 * <li><b>A1, the palm</b> ({@link #palm}): before he says a word the master holds out his open palm for your best blow.
 * He doesn't move; the view goes to his face as he smiles. A pupil of his sulks: he's asked for this story for years.</li>
 * <li><b>A2</b>: that pupil trains beside you, racing you through the master's tasks, and says a little more each time
 * ({@link ZFighterTasks#FINISHED}).</li>
 * <li><b>A3, where the sky fell</b> ({@link #traces}, {@link #footprints}, {@link #stoneHums}): someone came before you:
 * a cloth on a post by the shrine, scuffed footprints round its stone. Stand there and the stone hums and the view goes
 * once round it; and standing where the sky fell, you can fly (Andy's note: flight opens here,
 * {@link #flies}).</li>
 * <li><b>A4, the Ash Rival</b> ({@link #perch}, {@link #perched}): he's sat up on the shrine's tallest stones the whole
 * time, and comes down when you touch the stone (or walk off, or wait long enough).</li>
 * <li><b>A5, back to the master</b> ({@link #lesson}): he asks how it ended and says what he makes of it; then Ki Barrier
 * is shown, not handed over: a stone dropped on his own dome, then thrown at you until you raise yours. The stone is set
 * in his yard, and the pupil looks at you differently.</li>
 * </ul>
 */
final class ZFighterAshes {
	/** How long the palm is held out for your blow (ticks), and the moments of the scene after it lands. */
	static final int PALM_TICKS = 2400, SMILE_AT = 30, SULK_AT = 70, PALM_DONE = 100;
	/** How many lines the racing pupil has (he says the next each time a task is done). */
	static final int RACE_LINES = 4;
	/** The rival on the stones: how far from the shrine you can walk before he comes anyway, how long he waits (ticks). */
	static final double PERCH_LEAVE = 40.0;
	static final int PERCH_WAIT = 2400;
	/** Touching the stone: within this many blocks of it. */
	static final double TOUCH = 2.5;
	/** The barrier lesson: stones thrown at you at most, the gap between (ticks), their speed, the dome's size. */
	static final int LESSON_THROWS = 4, THROW_GAP = 80;
	static final double STONE_SPEED = 0.7, DOME = 2.6;
	static final int DOME_COLOR = 0x9FE8FF;
	/** Footprints round the stone: how far out, how many. */
	static final double PRINTS_RADIUS = 3.2;
	static final int PRINTS = 10;
	/** The view going round the stone: its radius (blocks). */
	static final float ORBIT_RADIUS = 6.0F;

	private static final Identifier PALM_FIRST = JaymosPowers.id("zfighter_palm_first");

	private record Palm(UUID master, Runnable then, long until) {
	}

	private static final class Perch {
		final UUID player;
		final ZFighterRogue rival;
		final BlockPos stone;
		final Runnable begin;
		final long since;
		boolean down;
		long landedBy;

		Perch(UUID player, ZFighterRogue rival, BlockPos stone, Runnable begin, long since) {
			this.player = player;
			this.rival = rival;
			this.stone = stone;
			this.begin = begin;
			this.since = since;
		}
	}

	private static final class Lesson {
		final LivingEntity master;
		final Runnable then;
		int ticks, thrown;
		@Nullable Vec3 stone, velocity;
		boolean mine, done;

		Lesson(LivingEntity master, Runnable then) {
			this.master = master;
			this.then = then;
		}
	}

	private static final Map<UUID, Palm> PALMS = new HashMap<>();
	private static final Map<UUID, Perch> PERCHES = new HashMap<>();
	private static final Map<UUID, Lesson> LESSONS = new HashMap<>();
	/** How many tasks each fighter's racing pupil has seen them through (his lines go on from there). */
	private static final Map<UUID, Integer> RACED = new HashMap<>();

	private ZFighterAshes() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterAshes::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PALMS.clear();
			PERCHES.clear();
			LESSONS.clear();
			RACED.clear();
		});
		// (the blow on his palm is caught before anything else hears of it: no crime, no hurt)
		AttackEntityCallback.EVENT.addPhaseOrdering(PALM_FIRST, Event.DEFAULT_PHASE);
		AttackEntityCallback.EVENT.register(PALM_FIRST, (player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer server) || !(entity instanceof LivingEntity master)) {
				return InteractionResult.PASS;
			}
			return struck(server, master) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(source.getEntity() instanceof ServerPlayer player) || !struck(player, entity));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND) {
				for (Perch perch : PERCHES.values()) {
					if (!perch.down && perch.player.equals(player.getUUID()) && Vec3.atCenterOf(perch.stone).distanceTo(hit.getLocation()) <= TOUCH) {
						drop(perch, (ServerPlayer)player);
					}
				}
			}
			return InteractionResult.PASS;
		});
		ZFighterTasks.FINISHED.add(ZFighterAshes::raced);
	}

	// ---- A1: the palm ------------------------------------------------------------------------------------------------

	/** The master holds out his palm for {@code player}'s best blow; {@code then} once it's landed and he's smiled. */
	static void palm(ServerPlayer player, LivingEntity master, Runnable then) {
		Palm held = PALMS.get(player.getUUID());
		long now = player.level().getGameTime();
		if (held != null && held.master().equals(master.getUUID()) && held.until() > now) {
			return;
		}
		PALMS.put(player.getUUID(), new Palm(master.getUUID(), then, now + PALM_TICKS));
		if (master instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player);
		}
		master.swing(InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.ashes.palm.ask"));
	}

	/** Whether {@code player}'s blow at {@code target} was the one on his palm (and so it's caught). */
	private static boolean struck(ServerPlayer player, LivingEntity target) {
		Palm palm = PALMS.get(player.getUUID());
		if (palm == null || !palm.master().equals(target.getUUID())) {
			return false;
		}
		PALMS.remove(player.getUUID());
		ServerLevel level = player.level();
		Vec3 at = target.getEyePosition().add(player.position().subtract(target.position()).horizontal().normalize().scale(0.5)).add(0.0, -0.4, 0.0);
		// the blow stops dead on his hand: a crack, a ring of dust, and he hasn't moved
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_AIR, SoundSource.PLAYERS, 1.0F, 0.9F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		MagicFx.ring(level, at, 1.2F, 0xFFE8C8);
		target.setDeltaMovement(Vec3.ZERO);
		ZFighterScenes.glance(player, target);
		ZFighterSagaBeats.later(SMILE_AT, () -> ZFighterTales.tell(player, target, Component.translatable("beats.jaymospowers.ashes.palm.smile")));
		ZFighterSagaBeats.later(SULK_AT, () -> {
			Villager pupil = ZFighterTales.pupil(level, target);
			if (pupil != null) {
				pupil.getLookControl().setLookAt(player);
				ZFighterKingdoms.say(pupil, Component.translatable("beats.jaymospowers.ashes.pupil.sulk"), 0xC8C8C8, 16.0);
			}
		});
		ZFighterSagaBeats.later(PALM_DONE, palm.then());
		return true;
	}

	// ---- A2: the pupil races you ---------------------------------------------------------------------------------------

	/** A task done for a master on the first saga: his pupil, training beside you, says the next of his lines. */
	private static void raced(ServerPlayer player, @Nullable LivingEntity master) {
		ZFighterSagas.Data data = ZFighterSagas.of(player);
		if (master == null || !data.active() || !ZFighterSagas.key(data.saga()).equals("ashes")) {
			return;
		}
		Villager pupil = ZFighterTales.pupil(player.level(), master);
		if (pupil == null) {
			return;
		}
		int n = RACED.merge(player.getUUID(), 1, Integer::sum) - 1;
		pupil.getLookControl().setLookAt(player);
		pupil.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ZFighterKingdoms.say(pupil, Component.translatable("beats.jaymospowers.ashes.pupil.race." + Math.min(n, RACE_LINES - 1)), 0xC8C8C8, 16.0);
	}

	// ---- A3: where the sky fell ----------------------------------------------------------------------------------------

	/** The shrine nearest {@code player}, or null (none in the world). */
	static @Nullable BlockPos nearestShrine(ServerPlayer player) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos spot : ZFighterSites.data(player.level().getServer()).shrines()) {
			double dx = spot.getX() + 0.5 - player.getX(), dz = spot.getZ() + 0.5 - player.getZ();
			double d = dx * dx + dz * dz;
			if (d < bestD) {
				best = spot;
				bestD = d;
			}
		}
		return best;
	}

	/** The shrine's carved middle stone at {@code spot}, or null if it isn't loaded or has gone. */
	static @Nullable BlockPos stone(ServerLevel level, BlockPos spot) {
		if (!Loaded.made(level, spot)) {
			return null;
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.getX(), spot.getZ());
		for (int y = top + 1; y > top - 8; y--) {
			BlockPos at = new BlockPos(spot.getX(), y, spot.getZ());
			if (level.getBlockState(at).is(Blocks.CHISELED_STONE_BRICKS)) {
				return at;
			}
		}
		return null;
	}

	/** Someone came before you: a white cloth on a post by the nearest shrine (where there's ground for it). */
	static void traces(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos spot = nearestShrine(player);
		if (spot == null || !Loaded.made(level, spot) || !Loaded.made(level, spot.offset(4, 0, 3))) {
			return;
		}
		BlockPos post = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.offset(4, 0, 3));
		if (level.getBlockState(post).isAir() && level.getBlockState(post.below()).isSolid()) {
			level.setBlockAndUpdate(post, Blocks.BANNER.white().defaultBlockState().setValue(BannerBlock.ROTATION, player.getRandom().nextInt(16)));
		}
	}

	/** While the shrine step is open and you're near: fresh footprints round its stone, scuffed in the dust. */
	static void footprints(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos spot = nearestShrine(player);
		if (spot == null || level.getGameTime() % 40 != 0 || spot.distSqr(player.blockPosition()) > 24 * 24) {
			return;
		}
		double start = (level.getGameTime() / 40 % PRINTS) * (Math.PI * 2.0 / PRINTS);
		for (int i = 0; i < 3; i++) {
			double a = start + i * 0.35;
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(spot.getX() + 0.5 + Math.cos(a) * PRINTS_RADIUS, 0, spot.getZ() + 0.5 + Math.sin(a) * PRINTS_RADIUS));
			BlockState under = level.getBlockState(ground.below());
			if (!under.isAir()) {
				level.sendParticles(player, new BlockParticleOption(ParticleTypes.BLOCK, under), false, false,
					ground.getX() + 0.5, ground.getY() + 0.05, ground.getZ() + 0.5, 4, 0.12, 0.0, 0.12, 0.0);
			}
		}
	}

	/** Stood where the sky fell: the stone hums, the view goes once round it, and its warmth lifts you a moment. */
	static void stoneHums(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos spot = nearestShrine(player);
		BlockPos stone = spot == null ? null : stone(level, spot);
		Vec3 at = stone != null ? Vec3.atCenterOf(stone).add(0.0, 1.0, 0.0) : player.position();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.6F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.2F, 0.5F);
		for (int i = 0; i < 24; i++) {
			double a = i * 0.5;
			level.sendParticles(MagicFx.mote(0xFFE8B0, 0.6F), true, false, at.x + Math.cos(a) * 0.6, at.y + i * 0.12, at.z + Math.sin(a) * 0.6,
				1, 0.0, 0.0, 0.0, 0.0);
		}
		ZFighterScenes.orbit(player, at, ORBIT_RADIUS);
		// (Andy: standing where the sky fell gives you flight) the stone's warmth takes your feet off the ground a moment
		player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 30, 0, false, false));
		player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0, false, false));
	}

	/**
	 * Whether {@code player} can fly for having stood where the sky fell (the first saga past its shrine, or told), as well
	 * as by mastery. Read on both sides (the saga is synced).
	 */
	static boolean flies(net.minecraft.world.entity.player.Player player) {
		ZFighterSagas.Data data = ZFighterSagas.of(player);
		int ashes = ZFighterSagas.index("ashes");
		return data.finished(ashes) || data.active() && data.saga() == ashes && data.step() > 2;
	}

	// ---- A4: the Ash Rival on the stones -------------------------------------------------------------------------------

	/** Where the Ash Rival sits, on the tallest of the shrine's stones, if {@code player} is at a shrine; else null. */
	static @Nullable BlockPos perch(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos spot = nearestShrine(player);
		if (spot == null || spot.distSqr(player.blockPosition().atY(spot.getY())) > (ZFighterSagas.SHRINE_RANGE + 10) * (ZFighterSagas.SHRINE_RANGE + 10)
			|| stone(level, spot) == null) {
			return null;
		}
		BlockPos best = null;
		for (int[] corner : new int[][] {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.offset(corner[0], 0, corner[1]));
			if (best == null || top.getY() > best.getY()) {
				best = top;
			}
		}
		return best;
	}

	/** The Ash Rival waits on the stones, still, until {@code player} touches the stone; then {@code begin} (his words). */
	static void perched(ServerPlayer player, ZFighterRogue rival, Runnable begin) {
		BlockPos spot = nearestShrine(player);
		BlockPos stone = spot == null ? null : stone(player.level(), spot);
		if (stone == null) {
			begin.run();
			return;
		}
		rival.setNoAi(true);
		rival.setShiftKeyDown(true);
		rival.setYRot((float)Math.toDegrees(Math.atan2(stone.getZ() + 0.5 - rival.getZ(), stone.getX() + 0.5 - rival.getX())) - 90.0F);
		PERCHES.put(rival.getUUID(), new Perch(player.getUUID(), rival, stone, begin, player.level().getGameTime()));
	}

	/** He comes down off the stones, at you. */
	private static void drop(Perch perch, ServerPlayer player) {
		perch.down = true;
		perch.landedBy = player.level().getGameTime() + 80;
		ZFighterRogue rival = perch.rival;
		rival.setNoAi(false);
		rival.setShiftKeyDown(false);
		Vec3 toward = player.position().subtract(rival.position()).horizontal();
		toward = toward.lengthSqr() < 1.0E-4 ? Vec3.ZERO : toward.normalize().scale(0.35);
		rival.setDeltaMovement(toward.x, 0.45, toward.z);
		rival.syncVelocity = true;
		player.level().playSound(null, rival.getX(), rival.getY(), rival.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.HOSTILE, 1.0F, 0.7F);
		perch.begin.run();
	}

	// ---- A5: back to the master, and Ki Barrier shown ----------------------------------------------------------------

	/** Back with the master: he asks how it ended, then shows Ki Barrier, then it's your turn; {@code then} when it's over. */
	static void lesson(ServerPlayer player, LivingEntity master, Runnable then) {
		Lesson running = LESSONS.get(player.getUUID());
		if (running != null && !running.done) {
			return;
		}
		LESSONS.put(player.getUUID(), new Lesson(master, then));
		String fate = ZFighterMemory.fate(player, "rival");
		ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.ashes.lesson.fate." + (fate == null ? "none" : fate)));
		if (master instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player);
		}
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		PALMS.entrySet().removeIf(e -> e.getValue().until() < now);
		Iterator<Perch> perches = PERCHES.values().iterator();
		while (perches.hasNext()) {
			Perch perch = perches.next();
			ServerPlayer player = server.getPlayerList().getPlayer(perch.player);
			if (!perch.rival.isAlive() || perch.rival.isRemoved()) {
				perches.remove();
				continue;
			}
			if (perch.down) {
				// (a fall he meant to take)
				perch.rival.resetFallDistance();
				if (perch.rival.onGround() || now > perch.landedBy) {
					ZFighterScenes.ring((ServerLevel)perch.rival.level(), perch.rival.position());
					perches.remove();
				}
				continue;
			}
			if (player == null || player.level() != perch.rival.level()) {
				continue;
			}
			if (player.distanceTo(perch.rival) > PERCH_LEAVE || now - perch.since > PERCH_WAIT) {
				drop(perch, player);
			}
		}
		Iterator<Map.Entry<UUID, Lesson>> lessons = LESSONS.entrySet().iterator();
		while (lessons.hasNext()) {
			Map.Entry<UUID, Lesson> e = lessons.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Lesson lesson = e.getValue();
			if (player == null || !lesson.master.isAlive() || lesson.done) {
				lessons.remove();
				continue;
			}
			lesson(player, lesson);
		}
	}

	/** One tick of the barrier lesson. */
	private static void lesson(ServerPlayer player, Lesson lesson) {
		ServerLevel level = player.level();
		LivingEntity master = lesson.master;
		int t = ++lesson.ticks;
		if (master instanceof Mob mob) {
			mob.getLookControl().setLookAt(player);
		}
		if (t == 70) {
			ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.ashes.lesson.watch"));
		}
		if (t >= 100 && t < 170) {
			// his dome: ki in a shell round him, and a stone dropped on it from above burns up there
			Vec3 centre = master.getBoundingBox().getCenter();
			if (t % 2 == 0) {
				for (int i = 0; i < 10; i++) {
					Vec3 dir = new Vec3(player.getRandom().nextGaussian(), Math.abs(player.getRandom().nextGaussian()), player.getRandom().nextGaussian()).normalize();
					Vec3 at = centre.add(dir.scale(DOME));
					level.sendParticles(MagicFx.wisp(DOME_COLOR, 1.0F), true, false, at.x, at.y - 0.6, at.z, 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
			if (t == 100) {
				level.playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.NEUTRAL, 1.0F, 1.2F);
				lesson.stone = centre.add(0.0, 6.0, 0.0);
				lesson.velocity = new Vec3(0.0, -0.1, 0.0);
				lesson.mine = false;
			}
		}
		if (t == 180) {
			ZFighterTraining.Data training = ZFighterTraining.of(player);
			if (!training.knows(ZFighterTraining.KI_BARRIER)) {
				ZFighterTraining.learn(player, training, ZFighterTraining.KI_BARRIER);
			}
			ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.ashes.lesson.your_turn"));
		}
		if (t > 220 && lesson.stone == null && (t - 220) % THROW_GAP == 0) {
			if (lesson.thrown >= LESSON_THROWS) {
				finishLesson(player, lesson, "enough");
				return;
			}
			lesson.thrown++;
			Vec3 hand = master.getEyePosition().add(master.getLookAngle().scale(0.4)).add(0.0, -0.3, 0.0);
			Vec3 aim = player.getBoundingBox().getCenter();
			lesson.stone = hand;
			lesson.velocity = aim.subtract(hand).normalize().scale(STONE_SPEED);
			lesson.mine = true;
			master.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.7F, 0.5F);
		}
		if (lesson.stone != null && lesson.velocity != null) {
			lesson.stone = lesson.stone.add(lesson.velocity);
			lesson.velocity = lesson.velocity.add(0.0, -0.03, 0.0);
			Vec3 at = lesson.stone;
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), at.x, at.y, at.z, 2, 0.02, 0.02, 0.02, 0.0);
			if (!lesson.mine && master.getBoundingBox().getCenter().distanceTo(at) <= DOME) {
				burns(level, at);
				lesson.stone = null;
			} else if (lesson.mine && player.getBoundingBox().getCenter().distanceTo(at) <= ZFighterTechniques.BARRIER_RADIUS
				&& ZFighterPower.live(player).barrierTicks > 0) {
				burns(level, at);
				lesson.stone = null;
				finishLesson(player, lesson, "nod");
			} else if (lesson.mine && player.getBoundingBox().inflate(0.3).contains(at)) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.8F, 1.2F);
				player.setDeltaMovement(player.getDeltaMovement().add(lesson.velocity.x * 0.6, 0.2, lesson.velocity.z * 0.6));
				player.syncVelocity = true;
				lesson.stone = null;
				ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.ashes.lesson.again"));
			} else if (at.y < master.getY() - 3.0 || at.distanceTo(master.position()) > 24.0) {
				lesson.stone = null;
			}
		}
	}

	private static void burns(ServerLevel level, Vec3 at) {
		level.sendParticles(MagicFx.wisp(DOME_COLOR, 1.5F), true, false, at.x, at.y, at.z, 8, 0.15, 0.15, 0.15, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK.value(), SoundSource.NEUTRAL, 0.8F, 1.5F);
	}

	/** The lesson's over: his word, the stone set in his yard, and his pupil looks at you differently. */
	private static void finishLesson(ServerPlayer player, Lesson lesson, String how) {
		lesson.done = true;
		LivingEntity master = lesson.master;
		ServerLevel level = player.level();
		ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.ashes.lesson." + how));
		BlockPos yard = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, master.blockPosition().offset(2, 0, 2));
		if (level.getBlockState(yard).isAir() && level.getBlockState(yard.below()).isSolid()) {
			level.setBlockAndUpdate(yard, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
			level.playSound(null, yard, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		}
		ZFighterSagaBeats.later(60, () -> {
			Villager pupil = ZFighterTales.pupil(level, master);
			if (pupil != null) {
				pupil.getLookControl().setLookAt(player);
				ZFighterKingdoms.say(pupil, Component.translatable("beats.jaymospowers.ashes.lesson.pupil"), 0xC8C8C8, 16.0);
			}
			RACED.remove(player.getUUID());
		});
		ZFighterSagaBeats.later(80, lesson.then);
	}
}
