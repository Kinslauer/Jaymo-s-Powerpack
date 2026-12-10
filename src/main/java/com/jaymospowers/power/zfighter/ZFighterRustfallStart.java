package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.wounds.Tripped;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Escaped the Iron-Master's mines (Andy's Z Fighter beat sheet Y3, wave 6 q19 to q22, all on the suggestions).
 * <ul>
 * <li><b>The escape</b> (q19): an opening once they press Begin Journey ({@link ZFighterOpenings}). It opens in the dark
 * of the mine looking up the tunnel: a fellow prisoner (a Rustfall native, an MCA villager of the planet's) heaves them up
 * out of the mine mouth just as an overseer grabs him from behind, and the bars slam down between them. The alarm bell
 * starts across the camp; the camera holds on his face behind the bars, swings to them, and the overseers' hunt begins
 * ({@link ZFighterStarts#hunt}) as the bars fade.</li>
 * <li><b>Later</b> (q20): when they come back to Rustfall and its natives' camp stands ({@link ZFighterPlanetBeats}), he is
 * there, chained at the mine post (post 0, the first captain's) as one of its hands, the same man by name and face.
 * Beating that captain frees him with the others, and he knows them at once.</li>
 * <li><b>He remembers</b> (q21): he calls them by name, and follows them to the next post throwing rocks as the freed hands
 * do. At the feast he gives back the broken shackle (a keepsake), then lives at the camp and greets them every visit.</li>
 * <li><b>Conquered</b> (q22): he stays in chains at his post, the camp's new overseer over him, and turns his face away
 * whenever they come near.</li>
 * </ul>
 */
public final class ZFighterRustfallStart {
	/** The tunnel behind the mine mouth: how deep it runs (blocks), dropping a block every this many. */
	static final int TUNNEL = 8, DROP_EVERY = 2;
	/** The escape's shots (ticks): the dark of the mine, the grab, his face behind the bars, the swing to them, home into their eyes. */
	static final int DARK_TICKS = 50, GRAB_TICKS = 40, FACE_TICKS = 55, SWING_TICKS = 45, BACK_TICKS = 25;
	/** The alarm bell: how many rings, how far apart (ticks), how far off toward the pad (blocks). */
	static final int BELLS = 6, BELL_GAP = 22;
	static final double BELL_OFF = 28.0;
	/** Once they're this far from the mouth (blocks), the two behind the bars are gone down the mine. */
	static final double GONE_FAR = 40.0;
	/** He's put at the camp once they're this near his post (blocks); he's kept this near his stake. */
	static final double PLACE_NEAR = 64.0, STAKE_REACH = 2.5;
	/** He follows them this near (blocks) while freeing Rustfall, if they're within reach. */
	static final double FOLLOW = 4.0, FOLLOW_REACH = 48.0;
	/** He turns away from them this near (blocks), conquered; greets them this near. */
	static final double TURN_NEAR = 10.0;
	/** How many lines he has to greet them with. */
	static final int GREETS = 3;

	/** On the miner who got someone out (anyone's); on the two left behind the bars in the opening (gone once out of sight). */
	public static final String PRISONER_TAG = "jaymospowers_rustfall_prisoner";
	static final String BEHIND_TAG = "jaymospowers_rustfall_behind";
	static final String L = "rustfall.jaymospowers.prisoner.";

	/** Behind the bars (not yet at the camp); chained at the mine post; freed; home at the camp (shackle given); kept in chains. */
	static final int BEHIND = 0, CHAINED = 1, FREED = 2, HOME = 3, KEPT = 4;

	/** Their story: the mouth they got out of, who got them out (his name and look, and him now), how far along, and his stake. */
	static final class Story {
		BlockPos mouth;
		String name;
		CompoundTag look;
		Optional<UUID> miner;
		int stage;
		BlockPos stake;

		static final Codec<Story> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("mouth").forGetter(s -> s.mouth),
			Codec.STRING.optionalFieldOf("name", "").forGetter(s -> s.name),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(s -> s.look),
			UUIDUtil.CODEC.optionalFieldOf("miner").forGetter(s -> s.miner),
			Codec.INT.optionalFieldOf("stage", BEHIND).forGetter(s -> s.stage),
			BlockPos.CODEC.optionalFieldOf("stake", BlockPos.ZERO).forGetter(s -> s.stake)).apply(i, Story::new));

		Story(BlockPos mouth, String name, CompoundTag look, Optional<UUID> miner, int stage, BlockPos stake) {
			this.mouth = mouth;
			this.name = name;
			this.look = look;
			this.miner = miner;
			this.stage = stage;
			this.stake = stake;
		}
	}

	public static final AttachmentType<Story> STORY = AttachmentRegistry.create(JaymosPowers.id("zfighter_rustfall_story"),
		builder -> builder.persistent(Story.CODEC).copyOnDeath());

	private ZFighterRustfallStart() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterRustfallStart::tick);
		// (the two behind the bars, left over from before a restart: gone down the mine)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(BEHIND_TAG)) {
				entity.discard();
			}
		});
	}

	// ---------------------------------------------------------------- the mine

	/** The dark of the mine behind the mouth at {@code mouth}: a walled tunnel sloping down north, rails along its floor. */
	static void tunnel(ServerLevel level, BlockPos mouth) {
		BlockState wall = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
		for (int d = 0; d <= TUNNEL; d++) {
			BlockPos row = mouth.north(d).below(d / DROP_EVERY);
			for (int x = -2; x <= 2; x++) {
				for (int y = -1; y <= 3; y++) {
					BlockPos p = row.offset(x, y, 0);
					boolean edge = x == -2 || x == 2 || y == -1 || y == 3;
					if (d == 0 && edge) {
						// (the mouth's own frame stands here)
						continue;
					}
					if (edge || d == TUNNEL) {
						if (level.getBlockState(p).canBeReplaced() || !level.getBlockState(p).getFluidState().isEmpty()) {
							level.setBlock(p, wall, Block.UPDATE_CLIENTS);
						}
					} else {
						level.setBlock(p, y == 0 && x == 0 && d > 0 ? Blocks.RAIL.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}

	/** The floor of the tunnel {@code d} blocks in from {@code mouth}. */
	private static BlockPos floor(BlockPos mouth, int d) {
		return mouth.north(d).below(d / DROP_EVERY);
	}

	// ---------------------------------------------------------------- the escape (q19)

	/** (From {@link ZFighterStarts}) {@code player} got out of the mine at {@code mouth}; the pad is at {@code pad}. The escape plays once they begin. */
	static void landed(ServerPlayer player, BlockPos mouth, BlockPos pad) {
		player.setAttached(STORY, new Story(mouth, "", new CompoundTag(), Optional.empty(), BEHIND, BlockPos.ZERO));
		ZFighterOpenings.afterBegin(player, () -> escape(player, pad));
	}

	static void escape(ServerPlayer player, BlockPos pad) {
		Story s = player.getAttached(STORY);
		if (s == null || !s.name.isEmpty() || player.isRemoved()) {
			return;
		}
		ServerLevel level = player.level();
		if (level.dimension() != ZFighterSpace.DESTS[ZFighterSpace.RUSTFALL].level()) {
			return;
		}
		BlockPos mouth = s.mouth;
		Vec3 m = Vec3.atBottomCenterOf(mouth);
		// he's half out of the mouth, heaving them up; the overseer is down in the dark behind him
		LivingEntity miner = KingdomsCompat.call("OrbHunt", "keeper", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class,
			boolean.class, boolean.class, BlockPos.class, String.class}, null, level, m, 0.0F, false, false, false, mouth,
			ZFighterPlanetBeats.NATIVE_TAG) instanceof LivingEntity e ? e : null;
		if (miner != null) {
			miner.addTag(PRISONER_TAG);
			miner.addTag(BEHIND_TAG);
			hold(miner);
			s.name = miner.getName().getString();
			Object look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, new CompoundTag(), miner);
			s.look = look instanceof CompoundTag t ? t : new CompoundTag();
			player.setAttached(STORY, s);
		}
		Vindicator overseer = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
		Vec3 deep = Vec3.atBottomCenterOf(floor(mouth, TUNNEL - 2));
		if (overseer != null) {
			overseer.snapTo(deep.x, deep.y, deep.z, 0.0F, 0.0F);
			overseer.setCustomName(Component.translatable("entity.jaymospowers.overseer"));
			overseer.setNoAi(true);
			level.addFreshEntity(overseer);
			// (tagged once in: a tagged one coming into the world is taken for one left from before a restart)
			overseer.addTag(BEHIND_TAG);
		}
		Vec3 you = player.position();
		double eyes = player.getDimensions(Pose.STANDING).eyeHeight();
		Vec3 eye = you.add(0.0, eyes, 0.0);
		Vec3 padAt = Vec3.atBottomCenterOf(pad);
		Vec3 away = new Vec3(padAt.x - you.x, 0.0, padAt.z - you.z);
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : away.normalize();
		Vec3 dark = Vec3.atBottomCenterOf(floor(mouth, 5)).add(0.0, 1.3, 0.0);
		Vec3 low = you.add(1.8, 0.7, 0.6);
		Vec3 barsFar = m.add(0.0, 1.55, 1.5), barsNear = m.add(0.0, 1.6, 1.0);
		Vec3 front = eye.add(away.scale(2.6)).add(new Vec3(-away.z, 0.0, away.x).scale(0.9)).add(0.0, 0.1, 0.0);
		List<ZFighterOpenings.Cut> cuts = List.of(
			// the dark of the mine, up the tunnel to the light: him at the mouth, heaving them out
			ZFighterOpenings.follow(dark, dark.add(0.0, 0.1, 1.0), miner, m.add(0.0, 1.0, 0.0), DARK_TICKS),
			// outside, low by them where they fell: the grab, the bars
			ZFighterOpenings.cut(low, low.add(0.3, 0.1, 0.2), m.add(0.0, 1.3, 0.0), GRAB_TICKS),
			// his face behind the bars, the bell going
			ZFighterOpenings.follow(barsFar, barsNear, miner, m.add(0.0, 1.5, -1.0), FACE_TICKS),
			// and round to them, getting up
			ZFighterOpenings.follow(barsNear, front, player, eye, SWING_TICKS));
		int total = ZFighterOpenings.play(player, cuts, BACK_TICKS, ZFighterOpenings.yaw(eye, eye.add(away)), 2.0F);
		if (total == 0) {
			bars(level, mouth);
			if (miner != null) {
				miner.teleportTo(m.x, m.y, m.z - 1.0);
			}
			ZFighterStarts.hunt(player, level);
			return;
		}
		// thrown down on the ground outside, up as the camera comes round to them
		Tripped.knockDown(player, DARK_TICKS + GRAB_TICKS + FACE_TICKS);
		later(player, 8, () -> {
			if (miner != null && miner.isAlive()) {
				miner.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			level.playSound(null, you.x, you.y, you.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(BlockPos.containing(you).below())), you.x, you.y + 0.1, you.z,
				14, 0.4, 0.05, 0.4, 0.05);
		});
		// the grab: the overseer out of the dark behind him, and he's dragged back
		Vec3 behind = Vec3.atBottomCenterOf(floor(mouth, 2)), pulled = Vec3.atBottomCenterOf(floor(mouth, 1));
		later(player, DARK_TICKS + 6, () -> {
			if (overseer != null && overseer.isAlive()) {
				overseer.teleportTo(behind.x, behind.y, behind.z);
				face(overseer, m);
				level.playSound(null, behind.x, behind.y, behind.z, SoundEvents.VINDICATOR_AMBIENT, SoundSource.HOSTILE, 1.2F, 0.8F);
			}
		});
		later(player, DARK_TICKS + 14, () -> {
			if (overseer != null && overseer.isAlive()) {
				overseer.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			if (miner != null && miner.isAlive()) {
				miner.teleportTo(pulled.x, pulled.y, pulled.z);
				face(miner, you);
				level.playSound(null, pulled.x, pulled.y, pulled.z, SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 0.9F);
			}
		});
		later(player, DARK_TICKS + 18, () -> bars(level, mouth));
		// the alarm bell, across the camp toward the pad
		Vec3 bell = you.add(away.scale(BELL_OFF)).add(0.0, 4.0, 0.0);
		for (int i = 0; i < BELLS; i++) {
			later(player, DARK_TICKS + 26 + i * BELL_GAP, () -> level.playSound(null, bell.x, bell.y, bell.z, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F,
				0.9F));
		}
		later(player, DARK_TICKS + GRAB_TICKS + 18, () -> {
			if (miner != null && miner.isAlive()) {
				ZFighterTales.tell(player, miner, Component.translatable(L + "run"));
			}
		});
		later(player, total, () -> ZFighterStarts.hunt(player, level));
	}

	/** The bars slam down across the mine mouth. */
	private static void bars(ServerLevel level, BlockPos mouth) {
		BlockState bar = Blocks.IRON_BARS.defaultBlockState().setValue(CrossCollisionBlock.EAST, true).setValue(CrossCollisionBlock.WEST, true);
		for (int x = -1; x <= 1; x++) {
			for (int y = 0; y <= 2; y++) {
				BlockPos p = mouth.offset(x, y, 0);
				if (level.getBlockState(p).canBeReplaced() || level.getBlockState(p).is(Blocks.RAIL)) {
					level.setBlock(p, bar, Block.UPDATE_ALL);
				}
			}
		}
		Vec3 m = Vec3.atBottomCenterOf(mouth);
		level.playSound(null, m.x, m.y + 1.0, m.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.6F, 0.6F);
		level.playSound(null, m.x, m.y + 1.0, m.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.6F, 0.7F);
		level.sendParticles(ParticleTypes.CRIT, m.x, m.y + 1.5, m.z, 10, 0.8, 0.6, 0.1, 0.2);
	}

	private static void later(ServerPlayer player, int ticks, Runnable run) {
		ZFighterSagaBeats.later(Math.max(1, ticks), () -> {
			if (!player.isRemoved()) {
				run.run();
			}
		});
	}

	// ---------------------------------------------------------------- after: behind the bars, at the camp (q20 to q22)

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 3) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Story s = player.getAttached(STORY);
			if (s == null || s.name.isEmpty() || !player.isAlive()) {
				continue;
			}
			ServerLevel level = player.level();
			int planet = ZFighterSpaceMissions.planetOf(level);
			if (planet < 0 || !"rustfall".equals(ZFighterSpaceMissions.key(planet))) {
				continue;
			}
			if (s.stage == BEHIND) {
				behind(level, player, s);
				placeAtCamp(level, player, s, planet);
				continue;
			}
			LivingEntity miner = miner(level, s);
			if (miner == null) {
				continue;
			}
			ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
			if (s.stage == CHAINED) {
				if (!miner.entityTags().contains(KEPT_CHAIN)) {
					// (someone else beat his captain: he's free, and knows them when they come)
					s.stage = FREED;
					player.setAttached(STORY, s);
				} else if (data.conqueredPlanet(planet)) {
					s.stage = KEPT;
					player.setAttached(STORY, s);
				}
			}
			if (s.stage == CHAINED || s.stage == KEPT) {
				keepNear(miner, s.stake);
				if (ZFighterSpaceMissions.mode(data.of(planet)) == ZFighterSpaceMissions.CONQUER || s.stage == KEPT) {
					// he turns his face away from them
					if (player.distanceToSqr(miner) < TURN_NEAR * TURN_NEAR) {
						face(miner, miner.position().add(miner.position().subtract(player.position())));
					}
				}
			} else if (s.stage == FREED && ZFighterSpaceMissions.mode(data.of(planet)) == ZFighterSpaceMissions.FREE) {
				double d = miner.distanceToSqr(player);
				if (d > FOLLOW * FOLLOW && d < FOLLOW_REACH * FOLLOW_REACH && miner instanceof Mob mob && mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(player.getX(), player.getY(), player.getZ(), 0.8);
				}
			}
		}
	}

	/** Kingdoms' tag on someone kept in a chain (Shackles.CHAINED_TAG). */
	static final String KEPT_CHAIN = "jaymoskingdoms_kept_chained";

	/** Once they've gone off from the mouth, the two behind the bars are gone down the mine. */
	private static void behind(ServerLevel level, ServerPlayer player, Story s) {
		if (player.distanceToSqr(Vec3.atCenterOf(s.mouth)) < GONE_FAR * GONE_FAR || !com.jaymospowers.core.Loaded.made(level, s.mouth)) {
			return;
		}
		for (Entity e : level.getEntities((Entity)null, new net.minecraft.world.phys.AABB(s.mouth).inflate(TUNNEL + 2), e -> e.entityTags().contains(BEHIND_TAG))) {
			e.discard();
		}
	}

	/** Back at Rustfall with its natives' camp standing: he's at the mine post, chained (or, the world already freed, free). */
	private static void placeAtCamp(ServerLevel level, ServerPlayer player, Story s, int planet) {
		BlockPos post = ZFighterPlanetBeats.postOf(level.getServer(), planet, 0);
		if (post == null || player.distanceToSqr(Vec3.atCenterOf(post)) > PLACE_NEAR * PLACE_NEAR || !com.jaymospowers.core.Loaded.made(level, post)) {
			return;
		}
		ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
		boolean freed = data.freedPlanet(planet);
		BlockPos at = freed ? ZFighterPlanetBeats.centreOf(level.getServer(), planet) : post.offset(0, 0, 3);
		if (at == null) {
			return;
		}
		at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		LivingEntity miner = KingdomsCompat.call("OrbHunt", "keeper", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class,
			boolean.class, boolean.class, BlockPos.class, String.class}, null, level, Vec3.atBottomCenterOf(at), 0.0F, false, false, false, post,
			ZFighterPlanetBeats.NATIVE_TAG) instanceof LivingEntity e ? e : null;
		if (miner == null) {
			return;
		}
		miner.addTag(PRISONER_TAG);
		KingdomsCompat.call("ZFighterFolk", "dress", new Class<?>[] {LivingEntity.class, String.class, CompoundTag.class}, null, miner, s.name, s.look);
		s.miner = Optional.of(miner.getUUID());
		if (freed) {
			// (they freed it without coming by his post: he's at the camp, and gives the shackle back now)
			s.stage = FREED;
			player.setAttached(STORY, s);
			knows(player, miner);
			ZFighterSagaBeats.later(120, () -> giveShackle(player, planet));
			return;
		}
		ZFighterPlanetBeats.hand(level.getServer(), planet, 0, miner);
		BlockPos stake = at.east();
		if (level.getBlockState(stake).canBeReplaced()) {
			level.setBlock(stake, Blocks.COBBLESTONE_WALL.defaultBlockState(), Block.UPDATE_ALL);
		}
		KingdomsCompat.call("Shackles", "chain", new Class<?>[] {LivingEntity.class, BlockPos.class}, null, miner, stake);
		s.stake = stake;
		s.stage = data.conqueredPlanet(planet) ? KEPT : CHAINED;
		player.setAttached(STORY, s);
	}

	/** (From {@link ZFighterPlanetBeats#counted}) the captain of post {@code post} is beaten by {@code killer}: the mine post's chained miner goes free. */
	static void freed(ServerLevel level, ServerPlayer killer, int planet, int post) {
		if (post != 0 || !"rustfall".equals(ZFighterSpaceMissions.key(planet))) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			Story s = p.getAttached(STORY);
			LivingEntity miner = s == null || s.stage != CHAINED ? null : miner(level, s);
			if (miner == null) {
				continue;
			}
			KingdomsCompat.call("Shackles", "unchain", new Class<?>[] {LivingEntity.class}, null, miner);
			s.stage = FREED;
			p.setAttached(STORY, s);
			if (p == killer) {
				knows(p, miner);
			}
		}
	}

	/** He knows them at once, and calls them by name in front of everyone. */
	private static void knows(ServerPlayer player, LivingEntity miner) {
		ZFighterSagaBeats.later(50, () -> {
			if (player.isRemoved() || !miner.isAlive()) {
				return;
			}
			face(miner, player.position());
			ZFighterTales.tell(player, miner, Component.translatable(L + "knows", ZFighterVerdantStart.who(player)));
		});
		ZFighterSagaBeats.later(110, () -> {
			if (!player.isRemoved() && miner.isAlive()) {
				ZFighterTales.tell(player, miner, Component.translatable(L + "with_you"));
			}
		});
	}

	/** (From {@link ZFighterPlanetBeats}'s feast) he comes to them at the table and gives back the broken shackle. */
	static void feast(ServerPlayer player, int planet, Vec3 table) {
		Story s = player.getAttached(STORY);
		if (s == null || !"rustfall".equals(ZFighterSpaceMissions.key(planet)) || s.stage != CHAINED && s.stage != FREED) {
			return;
		}
		LivingEntity miner = miner(player.level(), s);
		if (miner != null && s.stage == CHAINED) {
			KingdomsCompat.call("Shackles", "unchain", new Class<?>[] {LivingEntity.class}, null, miner);
			s.stage = FREED;
			player.setAttached(STORY, s);
		}
		if (miner instanceof Mob mob) {
			mob.getNavigation().moveTo(player.getX(), player.getY(), player.getZ(), 0.7);
		}
		ZFighterSagaBeats.later(100, () -> giveShackle(player, planet));
	}

	private static void giveShackle(ServerPlayer player, int planet) {
		Story s = player.getAttached(STORY);
		if (player.isRemoved() || s == null || s.stage != FREED) {
			return;
		}
		LivingEntity miner = miner(player.level(), s);
		if (miner != null) {
			face(miner, player.position());
			miner.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			ZFighterTales.tell(player, miner, Component.translatable(L + "shackle"));
		}
		ZFighterSagas.give(player, shackle(s.name));
		s.stage = HOME;
		player.setAttached(STORY, s);
	}

	/** The broken shackle they slipped in the mine, kept by the one who got them out. */
	static ItemStack shackle(String name) {
		ItemStack stack = new ItemStack(Items.IRON_CHAIN);
		stack.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.broken_shackle"));
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.broken_shackle.lore", name))));
		return stack;
	}

	/** (From {@link ZFighterPlanetBeats}'s visit to a freed world) he walks over and greets them. */
	static void visit(ServerPlayer player, int planet) {
		Story s = player.getAttached(STORY);
		if (s == null || s.stage != HOME || !"rustfall".equals(ZFighterSpaceMissions.key(planet))) {
			return;
		}
		LivingEntity miner = miner(player.level(), s);
		if (miner == null) {
			return;
		}
		if (miner instanceof Mob mob) {
			mob.getNavigation().moveTo(player.getX(), player.getY(), player.getZ(), 0.7);
		}
		ZFighterSagaBeats.later(90, () -> {
			if (!player.isRemoved() && miner.isAlive()) {
				face(miner, player.position());
				ZFighterTales.tell(player, miner, Component.translatable(L + "greet." + (1 + player.getRandom().nextInt(GREETS)), ZFighterVerdantStart.who(player)));
			}
		});
	}

	// ---------------------------------------------------------------- small helpers

	private static @Nullable LivingEntity miner(ServerLevel level, Story s) {
		return s.miner.isPresent() && level.getEntity(s.miner.get()) instanceof LivingEntity e && e.isAlive() ? e : null;
	}

	/** He stands where he's put, still (Andy's speaker stops to talk). */
	private static void hold(LivingEntity who) {
		if (who instanceof Mob mob) {
			mob.setNoAi(true);
		}
	}

	private static void keepNear(LivingEntity miner, BlockPos stake) {
		Vec3 at = Vec3.atBottomCenterOf(stake);
		if (miner.distanceToSqr(at) > STAKE_REACH * STAKE_REACH * 4) {
			miner.teleportTo(at.x - 1.0, at.y, at.z);
		} else if (miner.distanceToSqr(at) > STAKE_REACH * STAKE_REACH && miner instanceof Mob mob) {
			mob.getNavigation().moveTo(at.x - 1.0, at.y, at.z, 0.6);
		}
	}

	private static void face(LivingEntity who, Vec3 at) {
		float yaw = ZFighterOpenings.yaw(who.position(), at);
		who.setYRot(yaw);
		who.setYHeadRot(yaw);
		who.setYBodyRot(yaw);
	}

	/** Whether {@code e} is the miner who got someone out of Rustfall's mine (anyone's). */
	public static boolean prisoner(Entity e) {
		return e.entityTags().contains(PRISONER_TAG);
	}
}
