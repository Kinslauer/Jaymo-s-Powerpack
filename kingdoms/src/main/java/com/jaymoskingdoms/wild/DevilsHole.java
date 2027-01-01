package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.Crumbs;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Bucketable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The Devil's Hole: the first Devil's Palm's living pool ({@link DevilsPalm#pool}), the one place the pupfish live, and
 * whether it lives or dies (Andy's picks f1-f4 and r2, 2026-12-17).
 * <p>
 * <b>Its health</b> runs from 0 to {@link #FULL}. Alex's Mobs' own spawn rules bring the fish (no cap of ours), but only
 * while the pool is well: on a day it was harmed none come, and on other days a try lands only health/{@link #FULL} of the
 * time ({@link #lets}). Harm is: a pupfish killed or scooped into a bucket there, a block broken in or by the hole, the
 * water fouled (anything but water where the pool's middle should be), and snow or ice near it. Each takes a step off (the
 * fouling and the cold once a day while they last). Left alone a whole day, with light on the water (sky or a lamp), it
 * climbs back a step a day. At 0 it stays empty until a pupfish from a bucket is let go in it.
 * <p>
 * <b>Its keeper</b> is the last one to have come by without harming it. Each in-game week the pool stays full, the
 * keeper gets the next page of notes on the Devil's Hole pupfish in their journal (its Bestiary, by the Fisher's Journal's
 * pages; {@link #PAGES} of them) and a little Survival experience ({@link #XP}); the first full week, Jung's ancient tablet
 * too ({@link com.jaymoskingdoms.spirits.SpiritTablets}, Andy's pick r3). A keeper who's away gets it when they're next on. Nothing is said in the chat: the page is just there next time the book opens.
 */
public final class DevilsHole {
	/** The pool's health when full. */
	static final int FULL = 10;
	/** How often the pool is looked at (ticks), and how near a player must come to be its keeper (blocks). */
	static final int LOOK_EVERY = 100, KEEPER_NEAR = 24;
	/** How far round the rim snow or ice chills it (blocks). */
	static final int COLD_REACH = 8;
	/** A full week (in-game days) earns the keeper a page and this much Survival experience. */
	static final int WEEK = 7, XP = 30;
	/** The journal's pages on the fish, given in order, one a week. */
	static final int PAGES = 6;
	static final Identifier PUPFISH = Identifier.fromNamespaceAndPath("alexsmobs", "devils_hole_pupfish");

	/**
	 * The pool's state, kept on the Overworld: its health, the day it was last harmed, the last day it was looked at, the
	 * day it was last found not full (a week from then is the keeper's due), the keeper and how many weeks they're owed.
	 */
	record State(int health, long harmedDay, long lastDay, long fullSince, String keeper, int owed) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("health").forGetter(State::health),
			Codec.LONG.optionalFieldOf("harmed_day", -10L).forGetter(State::harmedDay),
			Codec.LONG.optionalFieldOf("last_day", -1L).forGetter(State::lastDay),
			Codec.LONG.optionalFieldOf("full_since", 0L).forGetter(State::fullSince),
			Codec.STRING.optionalFieldOf("keeper", "").forGetter(State::keeper),
			Codec.INT.optionalFieldOf("owed", 0).forGetter(State::owed)).apply(i, State::new));
		static final State NEW = new State(FULL, -10L, -1L, 0L, "", 0);
	}

	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("devils_hole"), builder -> builder.persistent(State.CODEC));
	/** How many of the pool's pages this player has. */
	static final AttachmentType<Integer> PAGES_READ = AttachmentRegistry.create(JaymosKingdoms.id("devils_hole_pages"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** Whether this player has had the pool's tablet (once, for their first full week). */
	static final AttachmentType<Boolean> TABLET_GIVEN = AttachmentRegistry.create(JaymosKingdoms.id("devils_hole_tablet"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	private DevilsHole() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % LOOK_EVERY == 0) {
				look(server.overworld());
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (pupfish(entity) && entity.level() instanceof ServerLevel level) {
				harmAt(level, entity.blockPosition(), source.getEntity() instanceof ServerPlayer p ? p : null);
			}
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!world.isClientSide() && world instanceof ServerLevel level && pupfish(entity) && player.getItemInHand(hand).is(Items.WATER_BUCKET)) {
				harmAt(level, entity.blockPosition(), player instanceof ServerPlayer p ? p : null);
			}
			return InteractionResult.PASS;
		});
		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
			if (world instanceof ServerLevel level) {
				DevilsPalm.Pool pool = pool(level);
				if (pool != null && pool.around(pos)) {
					harm(level, player instanceof ServerPlayer p ? p : null);
				}
			}
		});
	}

	static boolean pupfish(Entity entity) {
		return PUPFISH.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
	}

	/** The living pool, if this is the Overworld and it's known. */
	static DevilsPalm.@Nullable Pool pool(ServerLevel level) {
		ServerLevel overworld = level.getServer().overworld();
		return level == overworld ? DevilsPalm.pool(overworld) : null;
	}

	static State state(ServerLevel overworld) {
		return overworld.getAttachedOrElse(STATE, State.NEW);
	}

	static long day(ServerLevel level) {
		return Math.floorDiv(level.getOverworldClockTime(), 24000L);
	}

	/**
	 * (From {@code mixin/alexsmobs/PupfishCaveMixin}, Alex's "may a pupfish spawn here") A pupfish may spawn at
	 * {@code pos} in the pool's water while it's well: not on a day it was harmed, and then only health/{@link #FULL} of the
	 * tries. Anywhere else in the pupfish's chunk, never.
	 */
	public static boolean lets(ServerLevel level, BlockPos pos) {
		DevilsPalm.Pool pool = pool(level);
		if (pool == null || !pool.holds(pos)) {
			return false;
		}
		State s = state(level);
		if (s.health() <= 0 || s.harmedDay() >= day(level)) {
			return false;
		}
		return level.getRandom().nextInt(FULL) < s.health();
	}

	private static void harmAt(ServerLevel level, BlockPos pos, @Nullable ServerPlayer by) {
		DevilsPalm.Pool pool = pool(level);
		if (pool != null && pool.around(pos)) {
			harm(level, by);
		}
	}

	/** The pool loses a step; whoever did it isn't its keeper any more. */
	static void harm(ServerLevel level, @Nullable ServerPlayer by) {
		State s = state(level);
		long today = day(level);
		String keeper = by != null && by.getStringUUID().equals(s.keeper()) ? "" : s.keeper();
		level.setAttached(STATE, new State(Math.max(0, s.health() - 1), today, s.lastDay(), today, keeper, keeper.equals(s.keeper()) ? s.owed() : 0));
	}

	/** Every {@link #LOOK_EVERY} ticks: fouling, cold, a bucketed fish let go at zero, the day's mending, the keeper. */
	static void look(ServerLevel level) {
		DevilsPalm.Pool pool = DevilsPalm.pool(level);
		if (pool == null || !level.hasChunkAt(pool.middle())) {
			return;
		}
		State s = state(level);
		long today = day(level);
		int health = s.health();
		long harmed = s.harmedDay(), fullSince = s.fullSince();
		String keeper = s.keeper();
		int owed = s.owed();
		// a new day: mend a step if yesterday went by unharmed and light reaches the water
		if (s.lastDay() >= 0 && today > s.lastDay() && health > 0 && health < FULL && harmed < today - 1 && lit(level, pool)) {
			health++;
			if (health == FULL) {
				fullSince = today;
			}
		}
		// fouled or chilled: a step off, once a day while it lasts
		if (harmed < today && (fouled(level, pool) || cold(level, pool))) {
			health = Math.max(0, health - 1);
			harmed = today;
			fullSince = today;
		}
		// emptied, it waits for a pupfish from a bucket to be let go in it
		if (health == 0 && released(level, pool)) {
			health = 1;
		}
		if (health < FULL) {
			fullSince = Math.max(fullSince, today);
		}
		// the keeper: the last to come by without harming it
		ServerPlayer near = nearest(level, pool);
		if (near != null && !near.getStringUUID().equals(keeper)) {
			keeper = near.getStringUUID();
			owed = 0;
		}
		// a full week: the keeper's due
		if (health == FULL && !keeper.isEmpty() && today - fullSince >= WEEK) {
			owed++;
			fullSince = today;
		}
		if (owed > 0 && !keeper.isEmpty()) {
			ServerPlayer kept = level.getServer().getPlayerList().getPlayer(UUID.fromString(keeper));
			if (kept != null) {
				for (int i = 0; i < owed; i++) {
					reward(kept, pool);
				}
				owed = 0;
			}
		}
		level.setAttached(STATE, new State(health, harmed, today, fullSince, keeper, owed));
	}

	private static boolean lit(ServerLevel level, DevilsPalm.Pool pool) {
		BlockPos over = pool.middle().atY(pool.waterTop() + 1);
		return level.getBrightness(LightLayer.SKY, over) > 0 || level.getBrightness(LightLayer.BLOCK, over) >= 8;
	}

	/** Anything but water at the pool's middle, where the water should stand (a block dropped in, the water drained). */
	private static boolean fouled(ServerLevel level, DevilsPalm.Pool pool) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				for (int y = pool.waterTop() - 1; y <= pool.waterTop(); y++) {
					at.set(pool.middle().getX() + dx, y, pool.middle().getZ() + dz);
					if (!level.getBlockState(at).is(Blocks.WATER)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Snow or ice in or round the hole. */
	private static boolean cold(ServerLevel level, DevilsPalm.Pool pool) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		BlockPos m = pool.middle();
		for (int dx = -COLD_REACH; dx <= COLD_REACH; dx++) {
			for (int dz = -COLD_REACH; dz <= COLD_REACH; dz++) {
				for (int y = pool.waterTop() - 1; y <= m.getY() + 2; y++) {
					at.set(m.getX() + dx, y, m.getZ() + dz);
					BlockState state = level.getBlockState(at);
					if (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)
						|| state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** A pupfish let go from a bucket, swimming in the pool. */
	private static boolean released(ServerLevel level, DevilsPalm.Pool pool) {
		BlockPos m = pool.middle();
		AABB box = new AABB(m.getX() - DevilsPalm.HOLE_RADIUS - 1, pool.waterTop() - DevilsPalm.DEPTH, m.getZ() - DevilsPalm.HOLE_RADIUS - 1,
			m.getX() + DevilsPalm.HOLE_RADIUS + 2, pool.waterTop() + 2, m.getZ() + DevilsPalm.HOLE_RADIUS + 2);
		return !level.getEntities((Entity) null, box, e -> pupfish(e) && e instanceof Bucketable b && b.fromBucket()).isEmpty();
	}

	private static @Nullable ServerPlayer nearest(ServerLevel level, DevilsPalm.Pool pool) {
		BlockPos m = pool.middle();
		ServerPlayer best = null;
		double bestDistance = (double) KEEPER_NEAR * KEEPER_NEAR;
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			double dx = player.getX() - m.getX() - 0.5, dz = player.getZ() - m.getZ() - 0.5;
			double d = dx * dx + dz * dz;
			if (d <= bestDistance) {
				bestDistance = d;
				best = player;
			}
		}
		return best;
	}

	/** A full week's due: the next page on the fish, and a little Survival experience. */
	static void reward(ServerPlayer player, DevilsPalm.Pool pool) {
		int read = player.getAttachedOrElse(PAGES_READ, 0);
		if (read < PAGES) {
			Crumbs.note(player, Crumbs.BESTIARY, "fish:devils_hole_pupfish", Component.translatable("journal.jaymoskingdoms.devils_hole.name"),
				Component.translatable("journal.jaymoskingdoms.devils_hole.page." + read), pool.middle());
			player.setAttached(PAGES_READ, read + 1);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6F, 1.0F);
		}
		Skills.grant(player, Skills.Pillar.SURVIVAL, XP);
		// (Andy's pick r3) the first full week, Jung's ancient tablet too: the way to a spirit by a night at a thin place
		if (!player.getAttachedOrElse(TABLET_GIVEN, false)) {
			player.setAttached(TABLET_GIVEN, true);
			player.getInventory().placeItemBackInInventory(com.jaymoskingdoms.spirits.SpiritTablets.make(player.getRandom()), net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}
}
