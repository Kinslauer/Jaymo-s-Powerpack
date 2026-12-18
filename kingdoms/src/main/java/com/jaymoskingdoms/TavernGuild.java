package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Taverns &amp; Adventurers pick g9 (2026-12-18): a player's guild tavern has its own board, fed by the town's
 * bounties and notices, and the guild's name grows with the jobs it does.
 * <ul>
 * <li>The board: the bounty board in the guild's tavern (their drawings have one: {@link GuildTaverns}). By day the
 * town's folk come in as patrons, now and then one at a time, walk to it and pin up a copy of something on the town's
 * own board ({@link Bounties}: a wanted notice, a town notice, a decree), so the guild sees the town's work without
 * crossing town. A copy is taken down again once the town's board has dropped it. Pulling a copy is pulling the
 * notice itself.</li>
 * <li>Renown: jobs done by the guild count to its name: a trip won ({@link TavernTrips}), a bounty paid out to its
 * master ({@link Bounties}), a quest of theirs paid ({@link Quests}). Its name goes Unknown, Known, Respected, Famed,
 * Legendary ({@link #TIERS}); each step is said aloud in the house by one of its members. A better name brings better
 * adventurers in off the road ({@link #RECRUIT_LEVELS} more a step: {@link Adventurers}) and better pay for its trips
 * ({@link #PAY_SHARE} more a step: {@link TavernTrips}).</li>
 * </ul>
 */
final class TavernGuild {
	/** Renown each name starts at: Unknown, Known, Respected, Famed, Legendary. */
	static final int[] TIERS = {0, 10, 30, 70, 150};
	/** Renown for a trip to the place the talk was of, a raid on a camp, a bounty paid, a quest paid. */
	static final int TRIP = 2, RAID = 3, BOUNTY = 3, QUEST = 1;
	/** A step of renown: so many levels more for those who come to its tavern, and this share more for its trips. */
	static final int RECRUIT_LEVELS = 1;
	static final float PAY_SHARE = 0.25F;
	/** Patrons come by day, one to a tavern at a time, this often at most (ticks); this far they're sought (blocks); given up after this long (ticks). */
	static final long PATRONS_FROM = 2000L, PATRONS_TO = 10000L;
	static final int PATRON_EVERY = 2400, PATRON_GIVE_UP = 900, EVERY = 40;
	static final double PATRON_FROM = 64.0, AT_BOARD = 2.5;

	/** On the Overworld: each guild tavern's renown, by its order. */
	static final AttachmentType<Map<String, Integer>> RENOWN = AttachmentRegistry.create(JaymosKingdoms.id("guild_renown"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	/** A patron on their way to a tavern's board with a notice to pin: who, the board block, the notice's key, since when. */
	private record Patron(UUID who, BlockPos spot, String key, long since) {
	}

	private static final Map<String, Patron> PATRONS = new HashMap<>();
	private static final Map<String, Long> NEXT = new HashMap<>();

	private TavernGuild() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TavernGuild::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PATRONS.clear();
			NEXT.clear();
		});
	}

	// ---- renown --------------------------------------------------------------------------------------------------------

	static int renown(MinecraftServer server, String order) {
		return Factions.level(server).getAttachedOrElse(RENOWN, Map.<String, Integer>of()).getOrDefault(order, 0);
	}

	/** The step of the guild's name, 0 (Unknown) to 4 (Legendary). */
	static int tier(MinecraftServer server, String order) {
		int r = renown(server, order), t = 0;
		for (int i = 0; i < TIERS.length; i++) {
			if (r >= TIERS[i]) {
				t = i;
			}
		}
		return t;
	}

	static Component title(MinecraftServer server, String order) {
		return Component.translatable("adventurer.jaymoskingdoms.guild.renown." + tier(server, order));
	}

	/** The step of the name of the guild whose tavern {@code at} is in (whoever's it is); 0 if it's in none. */
	static int tierAt(MinecraftServer server, BlockPos at) {
		for (HouseOrders.Order o : HouseOrders.all(server).values()) {
			if (o.stage == HouseOrders.HANDED && HouseOrders.guild(o) && BoundingBox.fromCorners(o.min, o.max).isInside(at)) {
				return tier(server, o.id);
			}
		}
		return 0;
	}

	/** The guild of the tavern {@code order} did a job worth {@code by}: its name grows, and a step up is said aloud in its house. */
	static void done(MinecraftServer server, String order, int by) {
		int was = tier(server, order);
		ServerLevel level = Factions.level(server);
		Map<String, Integer> all = new HashMap<>(level.getAttachedOrElse(RENOWN, Map.of()));
		all.merge(order, by, Integer::sum);
		level.setAttached(RENOWN, Map.copyOf(all));
		int now = tier(server, order);
		if (now <= was) {
			return;
		}
		HouseOrders.Order o = HouseOrders.get(server, order);
		if (o == null) {
			return;
		}
		AABB house = AABB.of(BoundingBox.fromCorners(o.min, o.max));
		for (Villager v : level.getEntitiesOfClass(Villager.class, house, v -> v.isAlive() && TavernMembers.is(v) && !v.isSleeping())) {
			Speech.say(level, v, Component.translatable("adventurer.jaymoskingdoms.guild.rose", title(server, order)), Speech.GOLD, 24.0);
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
			break;
		}
	}

	/** {@code player} did a job worth {@code by} (a bounty, a quest): it counts to each guild tavern they hold. */
	static void doneBy(ServerPlayer player, int by) {
		MinecraftServer server = player.level().getServer();
		for (HouseOrders.Order o : List.copyOf(HouseOrders.all(server).values())) {
			if (o.stage == HouseOrders.HANDED && HouseOrders.guild(o) && o.owner.equals(player.getUUID())) {
				done(server, o.id, by);
			}
		}
	}

	// ---- the board and its patrons -------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		Map<String, String> pinned = Bounties.pinned(level);
		for (HouseOrders.Order o : List.copyOf(HouseOrders.all(server).values())) {
			if (o.stage != HouseOrders.HANDED || !HouseOrders.guild(o)) {
				continue;
			}
			BoundingBox house = BoundingBox.fromCorners(o.min, o.max);
			if (!level.isPositionEntityTicking(house.getCenter()) || !Loaded.made(level, house.minX(), house.minZ(), house.maxX(), house.maxZ())) {
				continue;
			}
			List<BlockPos> spots = spots(level, house);
			if (spots.isEmpty()) {
				continue;
			}
			Set<String> town = townKeys(level, o.faction, pinned);
			// (copies the town has dropped come down)
			for (BlockPos s : spots) {
				String key = pinned.get(Long.toString(s.asLong()));
				if (key != null && !town.contains(key)) {
					Bounties.unpinAt(level, s);
				}
			}
			pinned = Bounties.pinned(level);
			Patron p = PATRONS.get(o.id);
			if (p != null) {
				walk(level, o.id, p, now);
				continue;
			}
			if (time < PATRONS_FROM || time >= PATRONS_TO || now < NEXT.getOrDefault(o.id, 0L)) {
				continue;
			}
			NEXT.put(o.id, now + PATRON_EVERY + level.getRandom().nextInt(PATRON_EVERY));
			Set<String> here = new HashSet<>();
			BlockPos bare = null;
			for (BlockPos s : spots) {
				String key = pinned.get(Long.toString(s.asLong()));
				if (key != null) {
					here.add(key);
				} else if (bare == null) {
					bare = s;
				}
			}
			List<String> wanting = new ArrayList<>(town);
			wanting.removeAll(here);
			if (bare == null || wanting.isEmpty()) {
				continue;
			}
			Villager patron = patron(level, house);
			if (patron == null) {
				continue;
			}
			PATRONS.put(o.id, new Patron(patron.getUUID(), bare, wanting.get(level.getRandom().nextInt(wanting.size())), now));
		}
	}

	/** The notice spots of the boards in {@code house}. */
	private static List<BlockPos> spots(ServerLevel level, BoundingBox house) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
			BlockState s = level.getBlockState(p);
			if (Bounties.BOARD != null && s.is(Bounties.BOARD) && BountyBoard.isAnchor(s)) {
				Direction facing = s.getValue(BountyBoard.FACING);
				BlockPos anchor = p.immutable();
				for (int c = 0; c < BountyBoard.WIDTH; c++) {
					for (int r = 0; r < BountyBoard.HEIGHT; r++) {
						BlockPos part = BountyBoard.part(anchor, facing, c, r);
						if (level.getBlockState(part).is(Bounties.BOARD)) {
							out.add(part);
						}
					}
				}
			}
		}
		return out;
	}

	/** What's pinned on the town {@code faction}'s own board. */
	private static Set<String> townKeys(ServerLevel level, int faction, Map<String, String> pinned) {
		Set<String> out = new HashSet<>();
		BlockPos board = level.getAttachedOrElse(Bounties.BOARDS, Map.<String, BlockPos>of()).get(Integer.toString(faction));
		if (board == null || !Loaded.made(level, board) || Bounties.BOARD == null || !level.getBlockState(board).is(Bounties.BOARD)) {
			return out;
		}
		BlockState s = level.getBlockState(board);
		BlockPos anchor = BountyBoard.anchor(board, s);
		Direction facing = s.getValue(BountyBoard.FACING);
		for (int c = 0; c < BountyBoard.WIDTH; c++) {
			for (int r = 0; r < BountyBoard.HEIGHT; r++) {
				String key = pinned.get(Long.toString(BountyBoard.part(anchor, facing, c, r).asLong()));
				if (key != null) {
					out.add(key);
				}
			}
		}
		return out;
	}

	/** One of the town's folk near the tavern, free to come in: grown, not at work on something of ours, not of the company. */
	private static @Nullable Villager patron(ServerLevel level, BoundingBox house) {
		Vec3 mid = Vec3.atCenterOf(house.getCenter());
		List<VillagerEntityMCA> near = level.getEntitiesOfClass(VillagerEntityMCA.class, new AABB(mid, mid).inflate(PATRON_FROM),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !Adventurers.is(v) && !TavernStaff.is(v)
				&& !McaCompat.busy(v) && McaCompat.following(v) == null && !Drifters.is(v));
		if (near.isEmpty()) {
			return null;
		}
		return near.get(level.getRandom().nextInt(near.size()));
	}

	/** The patron walks in to the board, and pins their copy when they're there. */
	private static void walk(ServerLevel level, String order, Patron p, long now) {
		if (!(level.getEntity(p.who()) instanceof Villager v) || !v.isAlive() || Downed.isDowned(v) || now - p.since() > PATRON_GIVE_UP) {
			PATRONS.remove(order);
			return;
		}
		if (v.position().distanceToSqr(Vec3.atCenterOf(p.spot())) > AT_BOARD * AT_BOARD) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, p.spot(), 0.5F, 1);
			return;
		}
		PATRONS.remove(order);
		if (Bounties.pinned(level).containsKey(Long.toString(p.spot().asLong()))) {
			return;
		}
		v.getLookControl().setLookAt(p.spot().getX() + 0.5, p.spot().getY() + 0.5, p.spot().getZ() + 0.5);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Bounties.post(level, p.spot(), p.key());
		level.playSound(null, p.spot(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1.0F, 1.0F);
		Speech.say(level, v, Component.translatable("adventurer.jaymoskingdoms.guild.patron." + level.getRandom().nextInt(3)), Speech.WHITE, 12.0);
	}
}
