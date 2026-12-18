package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's Taverns &amp; Adventurers pick h1 (2026-12-18): a tavern sounds like one. Each house with a company ({@link Taverns})
 * has the talk of those inside, quiet with a few and a crowd's roar with many and louder the more there are, mugs set down
 * at the tables where people really sit, and the crackle of its lit hearths. The talk is sent to each listener from the
 * nearest point of the house to them: all round them inside, from the walls as they walk off, gone a way out.
 * <p>
 * Our own recordings, all Creative Commons 0 from Freesound (sounds/tavern/CREDITS.txt), not the mod's (their origin isn't
 * stated).
 */
final class TavernSounds {
	static final int EVERY = 20;
	/** The talk clips run 12 s: the next is sent a little before one ends. */
	static final int CHATTER = 220, CHATTER_MORE = 30;
	/** From this many people inside it's a crowd. */
	static final int CROWD = 6;
	/** Out to this far from the walls the talk is sent at all (it fades out over 16 blocks). */
	static final double HEARD = 14.0;
	/** One sitting sets their mug down about once in this many seconds; this many a house a second at most. */
	static final int MUG_ONCE_IN = 25, MUGS = 2;
	/** A hearth crackles this often (ticks); the house's fires are looked for again this often. */
	static final int HEARTH = 200, HEARTH_LOOK = 600;

	static final Holder<SoundEvent> QUIET = sound("tavern.chatter_quiet"), BUSY = sound("tavern.chatter_busy"), MUG = sound("tavern.mug"),
		FIRE = sound("tavern.hearth"), BELL = sound("tavern.bell");

	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final Map<BoundingBox, Fires> FIRES = new HashMap<>();

	private record Fires(List<BlockPos> at, long looked) {
	}

	private TavernSounds() {
	}

	private static Holder<SoundEvent> sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TavernSounds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NEXT.clear();
			FIRES.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 3) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			for (BoundingBox house : Taverns.houses(level)) {
				AABB box = AABB.of(house);
				AABB near = box.inflate(HEARD);
				List<ServerPlayer> by = level.getEntitiesOfClass(ServerPlayer.class, near, p -> !p.isSpectator());
				if (by.isEmpty() || !level.isPositionEntityTicking(house.getCenter())) {
					continue;
				}
				sound(level, house, box, by);
			}
		}
	}

	private static void sound(ServerLevel level, BoundingBox house, AABB box, List<ServerPlayer> by) {
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !v.isSleeping() && !Downed.isDowned(v));
		int players = level.getEntitiesOfClass(ServerPlayer.class, box, p -> !p.isSpectator()).size();
		// the talk: each listener their own, from the nearest point of the house
		for (ServerPlayer p : by) {
			int others = folk.size() + players - (box.contains(p.position()) ? 1 : 0);
			if (others <= 0 || now < NEXT.getOrDefault(p.getUUID(), 0L)) {
				continue;
			}
			NEXT.put(p.getUUID(), now + CHATTER + random.nextInt(CHATTER_MORE));
			Vec3 eye = p.getEyePosition();
			Vec3 at = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
			float volume = Math.min(1.0F, 0.3F + 0.06F * others);
			p.connection.send(new ClientboundSoundPacket(others >= CROWD ? BUSY : QUIET, SoundSource.AMBIENT, at.x, at.y, at.z, volume,
				0.95F + random.nextFloat() * 0.1F, random.nextLong()));
		}
		// mugs at the tables, where someone sits
		int mugs = 0;
		for (Villager v : folk) {
			Entity seat = v.getVehicle();
			if (mugs < MUGS && seat != null && !(seat instanceof LivingEntity) && random.nextInt(MUG_ONCE_IN) == 0) {
				mugs++;
				level.playSound(null, v.getX(), v.getY() + 0.6, v.getZ(), MUG, SoundSource.NEUTRAL, 0.45F + random.nextFloat() * 0.2F, 0.9F + random.nextFloat() * 0.25F);
			}
		}
		// the hearth
		if (now % HEARTH < EVERY) {
			Fires fires = FIRES.get(house);
			if (fires == null || now - fires.looked() > HEARTH_LOOK) {
				fires = new Fires(fires(level, house), now);
				FIRES.put(house, fires);
			}
			if (!fires.at().isEmpty()) {
				BlockPos f = fires.at().get(random.nextInt(fires.at().size()));
				if (lit(level.getBlockState(f))) {
					level.playSound(null, f, FIRE.value(), SoundSource.BLOCKS, 0.7F, 0.9F + random.nextFloat() * 0.2F);
				}
			}
		}
	}

	/** The house's lit fires: campfires, fires and lit ovens under its roof. */
	private static List<BlockPos> fires(ServerLevel level, BoundingBox house) {
		List<BlockPos> out = new java.util.ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
			if (lit(level.getBlockState(p)) && !level.canSeeSky(p.above())) {
				out.add(p.immutable());
			}
		}
		return out;
	}

	private static boolean lit(BlockState s) {
		return s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT) || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)
			|| s.getBlock() instanceof AbstractFurnaceBlock && s.getValue(AbstractFurnaceBlock.LIT);
	}

	/** The supper bell, rung by {@code who}. */
	static void bell(ServerLevel level, Entity who) {
		level.playSound(null, who.getX(), who.getEyeY(), who.getZ(), BELL, SoundSource.NEUTRAL, 1.6F, 0.95F + level.getRandom().nextFloat() * 0.1F);
	}
}
