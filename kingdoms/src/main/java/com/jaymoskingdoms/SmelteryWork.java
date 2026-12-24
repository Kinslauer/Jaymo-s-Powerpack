package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's smeltery picks j1 to j5, u1) The town smeltery at work ({@link TownSmelteries}):
 * <ul>
 * <li><b>The smith</b> (j1, j3): in working hours, with the smeltery near their forge, a town smith takes a worn or spare
 * iron or bronze piece from the town's stores ({@link SmithRecycling#takeRecyclable}), lights the smeltery if it's cold
 * (with a bucket of the lava the town is taken to have: no lava supply to keep up), sets the piece in it, waits while it
 * melts, then goes round to the faucet, opens it over the casting table and carries each ingot cast to the stores. The
 * melting they did at the blast furnace moves here; a town without a smeltery standing still melts at its furnace.</li>
 * <li><b>Steel</b> (j2): a steel realm's smith alloys steel here too: an iron ingot set in to melt, and once it has
 * run, the coal and the second ingot tipped in to fine it into two ingots of steel, to be poured
 * ({@link SteelRealms#ready}). The steel the town makes while nobody's near goes on as before.</li>
 * <li><b>Storms</b> (j4): a town smeltery keeps the same rules as yours. A storm on an open one puts it out and cracks a
 * brick; its smith lights it again at their next work, and the town's mason comes to grout the cracks.</li>
 * <li><b>For you</b> (u1, and Andy's note: "you can also pay them to do it for you"): a smith with a smeltery by them
 * takes what metal you hold out to melt for a fee by the ingot (less the better their town thinks of you), and hands back
 * the ingots and nuggets it pours a quarter of a day later; or hires you the smeltery itself
 * ({@link TownSmelteries#hire}).</li>
 * </ul>
 * Nothing here runs without Powers' smeltery.
 */
public final class SmelteryWork {
	static final double ARRIVE = 2.2;
	static final float WALK = 0.55F;
	/** A smith lights it when it holds less lava than this (mB). */
	static final int LOW_FUEL = 500;
	/** The longest one round at the smeltery takes, and the longest a piece is waited on to melt (ticks). */
	static final int TRIP_MAX = 3600, MELT_MAX = 1800;
	/** Once melted, the pool is left this long to run together before it's poured (ticks). */
	static final int SETTLE_TICKS = 40;
	/** How long a smith waits at the table for nothing to come of it (a short pour, cooling) before going (ticks). */
	static final int POUR_IDLE = 300;
	/** Ingots poured in one round at most. */
	static final int POURS_MAX = 8;
	/** How long between rounds (ticks). */
	static final long COOLDOWN_TICKS = 600L;
	/** A steel round: the ingot of iron set in, and the ingot tipped in with the coal, both steel once fined (mB). */
	static final int STEEL = 180;
	/** How far a mason goes to grout a town smeltery's cracks, and how often they look (blocks, ticks). */
	static final int GROUT_REACH = 96;
	static final long GROUT_LOOK_TICKS = 1200L;
	/** The smith's fees: hiring the smeltery, and each ingot smelted for you (milli: 100 is a bit). */
	static final long HIRE_FEE = 300L, INGOT_FEE = 60L, LEAST_FEE = 100L;
	static final float FEE_LEAST = 0.5F, FEE_MOST = 1.5F;
	/** How long a lot of yours takes to be smelted and poured (ticks: a quarter of a day). */
	static final long SMELT_TICKS = 6000L;
	static final int LINES = 3;

	private enum Stage {
		TO_IT, LIGHT, FEED, MELT, SETTLE, POUR
	}

	private static final class Job {
		final BlockPos controller, stand;
		final @Nullable BlockPos faucet, table, pourStand;
		final int factionId;
		ItemStack piece;
		final boolean steel;
		final long started;
		Stage stage = Stage.TO_IT;
		long since;
		int poured;
		boolean lit;

		Job(BlockPos controller, BlockPos stand, @Nullable BlockPos faucet, @Nullable BlockPos table, @Nullable BlockPos pourStand, int factionId,
			ItemStack piece, boolean steel, long started) {
			this.controller = controller;
			this.stand = stand;
			this.faucet = faucet;
			this.table = table;
			this.pourStand = pourStand;
			this.factionId = factionId;
			this.piece = piece;
			this.steel = steel;
			this.started = started;
			this.since = started;
		}
	}

	private record Grout(BlockPos brick, BlockPos stand, long started) {
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();
	private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
	private static final Map<UUID, Grout> GROUTING = new HashMap<>();

	/** A lot left with a smith: what it pours into ("id*count" each), and when it's ready. */
	record Lot(List<String> out, long ready) {
		static final Codec<Lot> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.listOf().fieldOf("out").forGetter(Lot::out),
			Codec.LONG.fieldOf("ready").forGetter(Lot::ready)
		).apply(i, Lot::new));
	}

	/** Smith and player ("smith/player") → their lot, on the Overworld. */
	static final AttachmentType<Map<String, Lot>> LOTS = AttachmentRegistry.create(JaymosKingdoms.id("smelters_lots"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Lot.CODEC)));

	private SmelteryWork() {
	}

	static void register() {
		java.util.Objects.requireNonNull(LOTS);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			COOLDOWN.clear();
			GROUTING.clear();
		});
	}

	static boolean smith(Villager v) {
		var prof = v.getVillagerData().profession();
		return prof.is(VillagerProfession.ARMORER) || prof.is(VillagerProfession.TOOLSMITH) || prof.is(VillagerProfession.WEAPONSMITH);
	}

	static boolean busy(Villager v) {
		return JOBS.containsKey(v.getUUID()) || GROUTING.containsKey(v.getUUID());
	}

	// ---- the smith ----------------------------------------------------------------------------------------------------

	/**
	 * Called from {@link WorkScenes} for a smith at work with nothing else to make: a round at the town's smeltery. True
	 * while they're at it. With no smeltery near their forge, one is asked for ({@link TownSmelteries#want}).
	 */
	static boolean step(ServerLevel level, Villager v, BlockPos site, long now) {
		if (!smith(v)) {
			return false;
		}
		Job job = JOBS.get(v.getUUID());
		if (job == null) {
			job = start(level, v, site, now);
			if (job == null) {
				return false;
			}
			JOBS.put(v.getUUID(), job);
		}
		if (now - job.started > TRIP_MAX || Downed.isDowned(v) || Frights.afraid(v.getUUID())) {
			end(level, v, job, true);
			return false;
		}
		switch (job.stage) {
			case TO_IT -> {
				if (walk(v, job.stand)) {
					return true;
				}
				job.stage = TownSmelteries.Reach.fuel(level, job.controller) < LOW_FUEL ? Stage.LIGHT : Stage.FEED;
				job.since = now;
			}
			case LIGHT -> {
				face(v, job.controller);
				if (!job.lit) {
					job.lit = true;
					// (j3) the town's lava, a bucket of it tipped in: unless a storm's falling on it (it'd be put straight out)
					BlockPos top = job.controller.above(3);
					if (!(level.isThundering() && level.isRainingAt(top))) {
						v.setItemSlot(EquipmentSlot.OFFHAND, WorkScenes.marked(Items.LAVA_BUCKET));
						v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
						if (TownSmelteries.Reach.light(level, job.controller)) {
							level.playSound(null, job.controller, SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 0.8F, 1.0F);
							Vec3 at = Vec3.atCenterOf(job.controller);
							level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.6, at.z, 4, 0.3, 0.2, 0.3, 0.0);
						}
					}
				}
				if (now - job.since >= 20) {
					job.stage = Stage.FEED;
					job.since = now;
				}
			}
			case FEED -> {
				face(v, job.controller);
				if (!job.piece.isEmpty()) {
					v.setItemSlot(EquipmentSlot.OFFHAND, WorkScenes.marked(job.piece.getItem()));
					v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
					if (TownSmelteries.Reach.insert(level, job.controller, job.piece)) {
						job.piece = ItemStack.EMPTY;
						level.playSound(null, job.controller, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6F, 0.9F);
					} else {
						// (full, or cold and broken: it goes back to the stores, and what's in it is poured)
						refund(level, job);
					}
				}
				unmark(v);
				job.stage = Stage.MELT;
				job.since = now;
			}
			case MELT -> {
				face(v, job.controller);
				boolean melting = TownSmelteries.Reach.melting(level, job.controller);
				if ((now - job.since) % 25 == 0 && melting) {
					// (tending it: the bellows worked, the fire watched)
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					Vec3 at = Vec3.atCenterOf(job.controller);
					level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.4, at.z, 2, 0.2, 0.1, 0.2, 0.01);
				}
				if (!melting || now - job.since > MELT_MAX || TownSmelteries.Reach.fuel(level, job.controller) <= 0) {
					if (job.steel && !melting && TownSmelteries.Reach.fine(level, job.controller, STEEL)) {
						// (j2) the coal and the second ingot tipped into the molten iron, fined into steel
						Vec3 at = Vec3.atCenterOf(job.controller);
						level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 0.8, at.z, 6, 0.2, 0.2, 0.2, 0.02);
						level.playSound(null, job.controller, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6F, 0.7F);
					}
					job.stage = Stage.SETTLE;
					job.since = now;
				}
			}
			case SETTLE -> {
				face(v, job.controller);
				if (now - job.since >= SETTLE_TICKS) {
					job.stage = Stage.POUR;
					job.since = now;
				}
			}
			case POUR -> {
				if (job.faucet == null || job.table == null || job.pourStand == null) {
					end(level, v, job, false);
					return false;
				}
				if (walk(v, job.pourStand)) {
					return true;
				}
				face(v, job.faucet);
				ItemStack cast = TownSmelteries.Reach.take(level, job.table);
				if (!cast.isEmpty()) {
					job.since = now;
					// (j1) each ingot carried to the stores
					v.setItemSlot(EquipmentSlot.OFFHAND, WorkScenes.marked(cast.getItem()));
					v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
					Faction f = Factions.get(level.getServer(), job.factionId);
					ItemStack left = f != null && !f.fallen() && Storage.loaded(level, f) ? Storage.put(level, f, cast) : cast;
					if (!left.isEmpty()) {
						v.spawnAtLocation(level, left);
					}
					job.poured++;
				}
				if (job.poured >= POURS_MAX) {
					end(level, v, job, false);
					return false;
				}
				boolean pouring = TownSmelteries.Reach.pouring(level, job.faucet);
				if (!pouring && !TownSmelteries.Reach.filling(level, job.table) && cast.isEmpty()) {
					if (!TownSmelteries.Reach.pours(level, job.controller) || !TownSmelteries.Reach.pour(level, job.faucet)) {
						end(level, v, job, false);
						return false;
					}
					job.since = now;
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, job.faucet, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 0.8F);
				} else if (!pouring && cast.isEmpty() && now - job.since > POUR_IDLE) {
					// (the last of the pool too little for an ingot: it waits on the table for the next round's)
					end(level, v, job, false);
					return false;
				}
			}
		}
		return true;
	}

	/** What a smith at {@code site} has to do at the smeltery now, or null (nothing, or none near). */
	private static @Nullable Job start(ServerLevel level, Villager v, BlockPos site, long now) {
		if (now < COOLDOWN.getOrDefault(v.getUUID(), 0L)) {
			return null;
		}
		Faction f = TownWork.realm(level, site);
		if (f == null || !Storage.loaded(level, f) || !TownSmelteries.available()) {
			return null;
		}
		BlockPos controller = TownSmelteries.near(level, site, TownSmelteries.NEAR);
		if (controller == null) {
			TownSmelteries.want(level, site, f);
			return null;
		}
		if (!TownSmelteries.Reach.formed(level, controller)) {
			COOLDOWN.put(v.getUUID(), now + COOLDOWN_TICKS);
			return null;
		}
		ItemStack piece = SmithRecycling.takeRecyclable(level, f);
		boolean steel = false;
		if (piece.isEmpty() && SteelRealms.ready(level, f)) {
			Storage.take(level, f, Items.IRON_INGOT, SteelRealms.IRON_PER_STEEL);
			Storage.take(level, f, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), 1);
			piece = new ItemStack(Items.IRON_INGOT);
			steel = true;
		}
		if (piece.isEmpty() && !TownSmelteries.Reach.pours(level, controller)) {
			COOLDOWN.put(v.getUUID(), now + COOLDOWN_TICKS);
			return null;
		}
		BlockState state = level.getBlockState(controller);
		Direction front = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
		BlockPos faucet = null, table = null, pourStand = null;
		Block tableBlock = JobHalls.byId(TownSmelteries.TABLE).getBlock(), faucetBlock = JobHalls.byId(TownSmelteries.FAUCET).getBlock();
		for (BlockPos p : BlockPos.betweenClosed(controller.offset(-7, -1, -7), controller.offset(7, 3, 7))) {
			BlockState here = level.getBlockState(p);
			if (here.is(faucetBlock) && level.getBlockState(p.below()).is(tableBlock)) {
				faucet = p.immutable();
				table = p.below();
				// (a faucet can hang under a tank too, facing down: then it's stood at from the front)
				Direction out = here.getValueOrElse(BlockStateProperties.FACING_HOPPER, front);
				if (out.getAxis().isVertical()) {
					out = front;
				}
				pourStand = table.relative(out);
				if (!standable(level, pourStand)) {
					// (a side pour-off: stood beside the table, under the lean-to)
					pourStand = standable(level, table.relative(out.getCounterClockWise())) ? table.relative(out.getCounterClockWise())
						: table.relative(out.getClockWise());
				}
				TownSmelteries.Reach.cast(level, table);
				break;
			}
		}
		return new Job(controller, controller.relative(front), faucet, table, pourStand, f.id(), piece, steel, now);
	}

	/** Whether one can stand at {@code p}: room for them, and ground under it. */
	private static boolean standable(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
			&& !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty();
	}

	/** Walks {@code v} toward {@code to}; true while still on the way. */
	private static boolean walk(Villager v, BlockPos to) {
		if (v.position().distanceToSqr(Vec3.atBottomCenterOf(to)) > ARRIVE * ARRIVE) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK, 0);
			return true;
		}
		v.getNavigation().stop();
		return false;
	}

	private static void face(Villager v, BlockPos at) {
		Vec3 c = Vec3.atCenterOf(at);
		v.getLookControl().setLookAt(c.x, c.y, c.z);
	}

	private static void unmark(Villager v) {
		if (WorkScenes.isMarked(v.getOffhandItem())) {
			v.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
	}

	/** What the smith carried that never went in goes back to the stores (a steel round's iron and coal too). */
	private static void refund(ServerLevel level, Job job) {
		if (job.piece.isEmpty()) {
			return;
		}
		Faction f = Factions.get(level.getServer(), job.factionId);
		if (f != null && !f.fallen() && Storage.loaded(level, f)) {
			if (job.steel) {
				Storage.put(level, f, Items.IRON_INGOT, SteelRealms.IRON_PER_STEEL);
				Storage.put(level, f, Items.COAL, 1);
			} else {
				Storage.put(level, f, job.piece);
			}
		}
		job.piece = ItemStack.EMPTY;
	}

	private static void end(ServerLevel level, Villager v, Job job, boolean aborted) {
		if (aborted) {
			refund(level, job);
		}
		JOBS.remove(v.getUUID());
		unmark(v);
		COOLDOWN.put(v.getUUID(), level.getGameTime() + COOLDOWN_TICKS);
	}

	// ---- the mason ----------------------------------------------------------------------------------------------------

	/**
	 * (j4) Called from {@link WorkScenes} for a mason at work with nothing else to do: a cracked brick of a town smeltery
	 * near grouted whole. True while they're at it.
	 */
	static boolean grout(ServerLevel level, Villager v, BlockPos site, long now) {
		if (!v.getVillagerData().profession().is(VillagerProfession.MASON) || !TownSmelteries.available()) {
			return false;
		}
		Grout g = GROUTING.get(v.getUUID());
		if (g == null) {
			if (now < COOLDOWN.getOrDefault(v.getUUID(), 0L)) {
				return false;
			}
			COOLDOWN.put(v.getUUID(), now + GROUT_LOOK_TICKS);
			BlockPos controller = TownSmelteries.near(level, site, GROUT_REACH);
			BlockPos brick = controller == null ? null : cracked(level, controller);
			if (brick == null) {
				return false;
			}
			BlockPos stand = null;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos side = brick.relative(d);
				if (level.getBlockState(side).isAir() && level.getBlockState(side.above()).isAir() && !level.getBlockState(side.below()).isAir()) {
					stand = side;
					break;
				}
				BlockPos down = side.below();
				if (level.getBlockState(down).isAir() && level.getBlockState(side).isAir() && !level.getBlockState(down.below()).isAir()) {
					stand = down;
					break;
				}
			}
			if (stand == null) {
				return false;
			}
			g = new Grout(brick, stand, now);
			GROUTING.put(v.getUUID(), g);
			v.setItemSlot(EquipmentSlot.OFFHAND, WorkScenes.marked(Items.CLAY_BALL));
		}
		if (now - g.started() > TRIP_MAX || Downed.isDowned(v) || Frights.afraid(v.getUUID())) {
			GROUTING.remove(v.getUUID());
			unmark(v);
			return false;
		}
		if (walk(v, g.stand())) {
			return true;
		}
		face(v, g.brick());
		long at = now - g.started();
		if (at % 15 == 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, g.brick(), SoundEvents.MUD_BRICKS_PLACE, SoundSource.BLOCKS, 0.6F, 0.9F);
		}
		if (at >= 60) {
			BlockState state = level.getBlockState(g.brick());
			BlockState whole = JobHalls.byId(TownSmelteries.BRICKS);
			if (whole != null && isCracked(state)) {
				level.setBlock(g.brick(), whole, Block.UPDATE_ALL);
				level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, g.brick(), Block.getId(state));
			}
			GROUTING.remove(v.getUUID());
			unmark(v);
			return false;
		}
		return true;
	}

	/** Whether {@code state} is a cracked seared brick (a block of its own). */
	private static boolean isCracked(BlockState state) {
		BlockState cracked = JobHalls.byId(TownSmelteries.CRACKED);
		return cracked != null && state.is(cracked.getBlock());
	}

	/** A cracked seared brick of the smeltery at {@code controller}, or null. */
	private static @Nullable BlockPos cracked(ServerLevel level, BlockPos controller) {
		for (BlockPos p : BlockPos.betweenClosed(controller.offset(-7, -1, -7), controller.offset(7, 4, 7))) {
			if (isCracked(level.getBlockState(p))) {
				return p.immutable();
			}
		}
		return null;
	}

	// ---- for players --------------------------------------------------------------------------------------------------

	/** The town smeltery by {@code mob}, a grown town smith (its controller), or null. */
	static @Nullable BlockPos smelteryBy(Mob mob) {
		if (!(mob instanceof Villager v) || !v.isAlive() || v.isBaby() || Downed.isDowned(v) || Captives.bound(v) || !smith(v)
			|| !(v.level() instanceof ServerLevel level) || !TownSmelteries.available()) {
			return null;
		}
		return TownSmelteries.near(level, v.blockPosition(), TownSmelteries.NEAR);
	}

	/** The hail wheel offers hiring it, and smelting for you, to a smith with a smeltery by them. */
	static boolean offered(ServerPlayer player, Mob mob) {
		return smelteryBy(mob) != null;
	}

	/** The share of a fee the smith asks: less the better their town thinks of you, more the worse. */
	private static float share(ServerPlayer player, @Nullable Faction f) {
		if (f == null) {
			return 1.0F;
		}
		return Mth.clamp(1.0F - Reputation.get(player, f.id()) / (float) (2 * Reputation.MAX), FEE_LEAST, FEE_MOST);
	}

	/** {@code player} asked {@code mob} to hire their smeltery, for a few coins, until they walk off. */
	static void hire(ServerLevel level, ServerPlayer player, Mob mob) {
		BlockPos controller = smelteryBy(mob);
		if (controller == null) {
			return;
		}
		if (Recollections.rememberer(mob) && Recollections.refuses(mob, player)) {
			say(level, player, mob, "hire.no");
			return;
		}
		if (TownSmelteries.hired(player, controller)) {
			say(level, player, mob, "hire.already");
			return;
		}
		Faction f = Factions.around(level.getServer(), level, mob.blockPosition(), Wells.TOWN);
		long fee = Math.max(LEAST_FEE, Math.round(HIRE_FEE * share(player, f)));
		if (!Money.charge(player, f, fee)) {
			Speech.tell(level, mob, player, Component.translatable("smeltery.jaymoskingdoms.poor", Money.text(f, fee)), Speech.WHITE);
			return;
		}
		if (f != null) {
			Meals.pay(level.getServer(), f, (int) Math.max(1L, fee / 100L));
		}
		TownSmelteries.hire(player, controller);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Speech.tell(level, mob, player, Component.translatable("smeltery.jaymoskingdoms.hire.done." + level.getRandom().nextInt(LINES),
			Money.text(f, fee)), Speech.WHITE);
	}

	/** {@code player} asked {@code mob} to smelt the metal they hold out, or for what they left to be smelted. */
	static void smelt(ServerLevel level, ServerPlayer player, Mob mob) {
		BlockPos controller = smelteryBy(mob);
		if (controller == null) {
			return;
		}
		ServerLevel home = Factions.level(level.getServer());
		Map<String, Lot> lots = home.getAttachedOrElse(LOTS, Map.of());
		String key = mob.getUUID() + "/" + player.getUUID();
		Lot lot = lots.get(key);
		if (lot != null) {
			if (lot.ready() > level.getGameTime()) {
				say(level, player, mob, "smelt.wait");
				return;
			}
			Map<String, Lot> less = new HashMap<>(lots);
			less.remove(key);
			home.setAttached(LOTS, less);
			for (String entry : lot.out()) {
				ItemStack stack = unpack(entry);
				if (!stack.isEmpty() && !player.getInventory().add(stack)) {
					player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
			}
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
			say(level, player, mob, "smelt.done");
			return;
		}
		if (Recollections.rememberer(mob) && Recollections.refuses(mob, player)) {
			say(level, player, mob, "hire.no");
			return;
		}
		InteractionHand hand = null;
		for (InteractionHand h : InteractionHand.values()) {
			if (TownSmelteries.Reach.meltable(player.getItemInHand(h))) {
				hand = h;
				break;
			}
		}
		if (hand == null) {
			say(level, player, mob, "smelt.bring");
			return;
		}
		ItemStack held = player.getItemInHand(hand);
		List<ItemStack> out = TownSmelteries.Reach.poured(held);
		int ingots = 0;
		for (ItemStack stack : out) {
			if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("nugget")) {
				ingots += stack.getCount();
			}
		}
		if (out.isEmpty()) {
			say(level, player, mob, "smelt.nothing");
			return;
		}
		Faction f = Factions.around(level.getServer(), level, mob.blockPosition(), Wells.TOWN);
		long fee = Math.max(LEAST_FEE, Math.round(ingots * INGOT_FEE * share(player, f)));
		if (!Money.charge(player, f, fee)) {
			Speech.tell(level, mob, player, Component.translatable("smeltery.jaymoskingdoms.poor", Money.text(f, fee)), Speech.WHITE);
			return;
		}
		if (f != null) {
			Meals.pay(level.getServer(), f, (int) Math.max(1L, fee / 100L));
		}
		List<String> packed = new ArrayList<>();
		for (ItemStack stack : out) {
			packed.add(BuiltInRegistries.ITEM.getKey(stack.getItem()) + "*" + stack.getCount());
		}
		Map<String, Lot> more = new HashMap<>(lots);
		more.put(key, new Lot(packed, level.getGameTime() + SMELT_TICKS));
		home.setAttached(LOTS, more);
		player.setItemInHand(hand, ItemStack.EMPTY);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, controller, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6F, 0.9F);
		Speech.tell(level, mob, player, Component.translatable("smeltery.jaymoskingdoms.smelt.taken." + level.getRandom().nextInt(LINES),
			Math.max(1, ingots), Money.text(f, fee)), Speech.WHITE);
	}

	private static ItemStack unpack(String entry) {
		int star = entry.lastIndexOf('*');
		Identifier id = Identifier.tryParse(star < 0 ? entry : entry.substring(0, star));
		Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
		int count = star < 0 ? 1 : Integer.parseInt(entry.substring(star + 1));
		return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
	}

	private static void say(ServerLevel level, ServerPlayer player, Mob speaker, String kind) {
		Speech.tell(level, speaker, player, Component.translatable("smeltery.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(LINES)),
			Speech.WHITE);
	}

	// ---- a camp's rough one -------------------------------------------------------------------------------------------

	/** The camp forge's id among a barbarian camp's buildings. */
	static final String CAMP_FORGE = "camp_forge";

	/**
	 * (Andy's pick w2) A camp's rough smeltery, in the camp's own stone: a melter on a heater walled in rough stone, a
	 * faucet on its front over a casting table. Barbarian camps (Grim's ruins and the plain ones) put one up once they've
	 * grown ({@link #CAMP_FORGE_FROM}).
	 */
	static Blueprint campForge(ServerLevel level, Faction f) {
		Buildings.Sketch s = new Buildings.Sketch(CAMP_FORGE, 3, 3, 4);
		Palette p = Palette.at(level, f.seat());
		BlockState melter = JobHalls.byId(TownSmelteries.MELTER), faucet = JobHalls.byId(TownSmelteries.FAUCET),
			table = JobHalls.byId(TownSmelteries.TABLE), heater = JobHalls.byId(TownSmelteries.HEATER);
		for (int x = 0; x < 3; x++) {
			for (int z = 0; z < 3; z++) {
				s.set(x, 0, z, p.mossy());
				if (z == 2 || x != 1) {
					s.set(x, 1, z, x == 1 || z == 2 ? p.wall() : p.cracked());
				}
				if (z >= 1 && x != 1 || z == 2) {
					s.set(x, 2, z, p.wall());
				}
			}
		}
		if (melter == null || faucet == null || table == null || heater == null) {
			s.set(1, 1, 1, Blocks.CAMPFIRE.defaultBlockState());
			return s.done();
		}
		// (a melter burns what's in the heater under it: it's no use over a bare fire)
		s.set(1, 1, 1, heater);
		s.set(1, 2, 1, Buildings.Sketch.facing(melter.getBlock(), Direction.NORTH));
		s.set(1, 1, 0, table);
		s.set(1, 2, 0, Buildings.Sketch.facing(faucet.getBlock(), Direction.NORTH));
		return s.done();
	}

	/** A camp puts its forge up once it's this many strong. */
	static final int CAMP_FORGE_FROM = 6;
}
