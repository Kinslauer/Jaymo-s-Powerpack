package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.seas.SeaTop;
import com.jaymoskingdoms.sailing.HelmBlock;
import com.jaymoskingdoms.sailing.SailBlock;
import com.jaymoskingdoms.sailing.Sailing;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Ancient trader's raft (Andy, 2026-12-11, on Moog's wanderer raft in his clip: "ancient trader doesnt have a real
 * boat"). His answers on the trader's boat page:
 * <ul>
 * <li>Moog's raft itself is made a real ship: her white banners become our sailcloth where they hung, a helm goes on her
 * deck when she's made ({@link #rig}), and she casts off as one of our ships ({@link #putToSea}), her look kept.</li>
 * <li>The Ancient trader becomes an MCA road trader ({@link RoadTraders#afloat}), his wares kept, his packs by him, and
 * skippers her from the helm; Moog's drifter stays aboard as his deckhand, still for hire.</li>
 * <li>She wanders the sea the way the wandering trader wanders the land ({@link ShipRounds#WANDER}): lying 3 to 5 minutes
 * at one stretch of water, then off to another a few hundred blocks away, now and then calling at a Tideborn isle or a
 * realm's harbour; hove to while a player is near, so you can climb aboard and trade.</li>
 * <li>Her Lootr chests and barrels go with her, each player their own share ({@code ShipLoot}).</li>
 * <li>Passage to his next landfall for the ferry fare ({@link ShipRounds#offers}).</li>
 * <li>His helm isn't taken from him: he sells her ("Buy Her", {@link #PRICE}), rides along till she makes land, and goes
 * ashore there with his hand ({@link #tick}).</li>
 * <li>She stays in the world, moves only where things move, and is never stowed: only sinking ends her.</li>
 * </ul>
 */
public final class TraderRafts {
	/** "Buy Her" on the raft trader's Interact page. */
	public static final String ACTION = "buy_raft";
	/** The raft trader and his deckhand (entity tags, kept in their saves). */
	static final String TRADER_TAG = "jaymoskingdoms.raft_trader", HAND_TAG = "jaymoskingdoms.raft_hand";
	/** What he asks for her (emeralds' worth): three ferry fares, never less than one. */
	static final int PRICE = Ferries.FARE * 3;
	/** How near land must be to set them ashore (blocks from her middle), and how often it's looked for (ticks). */
	static final int SHORE = 14, LOOK = 20;
	/** A hired deckhand follows his new master off her when they've gone this far from her (blocks). */
	static final double LEFT_HER = 6.0;
	/** Player → the raft trader who named them his price. */
	private static final Map<UUID, Integer> ASKED = new HashMap<>();

	private TraderRafts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TraderRafts::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ASKED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ASKED.clear());
	}

	// ---- rigging her ----------------------------------------------------------------------------------------------------

	/** Moog's raft in {@code box} rigged: sailcloth where her banners hung ({@link #sailcloth}) and her helm ({@link #helm}). Where it went, or null. */
	static @Nullable BlockPos rig(ServerLevel level, BoundingBox box) {
		sailcloth(level, box);
		return helm(level, box);
	}

	/** Every wall banner of hers made our sailcloth in its place, facing as it hung (so the wind fills it and it bellies). */
	private static void sailcloth(ServerLevel level, BoundingBox box) {
		List<BlockPos> hung = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof WallBannerBlock) {
				level.setBlock(p, Sailing.SAIL.defaultBlockState().setValue(SailBlock.FACING, state.getValue(WallBannerBlock.FACING)), Block.UPDATE_CLIENTS);
				hung.add(p.immutable());
			}
		}
		// (the cloth joined up into sheets once it's all hung)
		for (BlockPos p : hung) {
			level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), Block.UPDATE_CLIENTS);
		}
	}

	/**
	 * Her helm, on her deck near one end of her length, as near her middle line as it can be, with deck behind it for her
	 * skipper to stand on; facing the far end, her bow from then on. Her deck lies in the top of the sea (waterlogged slabs
	 * and hatches), so unlike Moog's other boats ({@link SeaSites#helm}) a deck with water in it counts. Null if none.
	 */
	static @Nullable BlockPos helm(ServerLevel level, BoundingBox box) {
		boolean alongX = box.getXSpan() >= box.getZSpan();
		int lo = alongX ? box.minX() : box.minZ(), hi = alongX ? box.maxX() : box.maxZ();
		int mid = alongX ? (box.minZ() + box.maxZ()) / 2 : (box.minX() + box.maxX()) / 2;
		int sea = SeaTop.at(level, box);
		for (int step = 1; step <= (hi - lo) / 2; step++) {
			for (boolean fromLo : new boolean[] {true, false}) {
				int along = fromLo ? lo + step : hi - step;
				for (int off : new int[] {0, 1, -1, 2, -2}) {
					for (int y = sea - 1; y <= Math.min(box.maxY(), sea + 3); y++) {
						BlockPos at = alongX ? new BlockPos(along, y, mid + off) : new BlockPos(mid + off, y, along);
						BlockPos behind = alongX ? at.offset(fromLo ? -1 : 1, 0, 0) : at.offset(0, 0, fromLo ? -1 : 1);
						if (room(level, at) && room(level, at.above()) && deck(level, at.below()) && room(level, behind) && room(level, behind.above())
							&& deck(level, behind.below())) {
							Direction bow = alongX ? (fromLo ? Direction.EAST : Direction.WEST) : (fromLo ? Direction.SOUTH : Direction.NORTH);
							level.setBlockAndUpdate(at, Sailing.HELM.defaultBlockState().setValue(HelmBlock.FACING, bow));
							return at;
						}
					}
				}
			}
		}
		return null;
	}

	/** Whether there's still a raft in {@code box} (one cast off and sailed away, or sunk, has none). */
	static boolean afloat(ServerLevel level, BoundingBox box) {
		int sea = SeaTop.at(level, box), found = 0;
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), Math.max(box.minY(), sea - 2), box.minZ(), box.maxX(), Math.min(box.maxY(), sea + 1), box.maxZ())) {
			if (deck(level, p) && ++found >= 6) {
				return true;
			}
		}
		return false;
	}

	private static boolean room(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty();
	}

	/** A deck plank: something solid whose top is level with the top of its block (a top slab or hatch, a log), not a chest or a fire. */
	private static boolean deck(ServerLevel level, BlockPos at) {
		BlockState state = level.getBlockState(at);
		var shape = state.getCollisionShape(level, at);
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.9 && level.getBlockEntity(at) == null;
	}

	// ---- putting to sea -------------------------------------------------------------------------------------------------

	/**
	 * Moog's raft in {@code box} (started in the chunk {@code ref}) cast off with her trader at the helm and her drifter on
	 * deck, wandering ({@link ShipRounds#wander}): {@link SeaSites#SAILED} if she went; {@link SeaSites#MOORED} if she
	 * couldn't (no deck for a helm, or she wouldn't cast off: left as she lies); null, nothing done, while she isn't where
	 * things move (looked at again later).
	 */
	static @Nullable String putToSea(ServerLevel level, long ref, BoundingBox box) {
		if (!level.isPositionEntityTicking(box.getCenter())) {
			return null;
		}
		if (!afloat(level, box)) {
			return SeaSites.MOORED;
		}
		BlockPos helm = SeaSites.helmOf(level, ref, SeaSites.RAFT, box);
		if (helm == null) {
			return SeaSites.MOORED;
		}
		WanderingTrader old = null;
		for (WanderingTrader t : level.getEntitiesOfClass(WanderingTrader.class, AABB.of(box).inflate(2.0))) {
			old = t;
		}
		// (his wares read before she leaves: the game's trader is gone once ours takes his place)
		MerchantOffers wares = old != null ? old.getOffers() : null;
		Crew crew = new Crew(Crew.Side.MERCHANT, -1, Pirates.merchantShip(level.getRandom()), helm);
		crew.flag = ShipRounds.WANDER;
		crew.mode = ShipRounds.LYING;
		Ship ship = Fleet.castOff(level, helm, crew);
		if (ship == null) {
			return SeaSites.MOORED;
		}
		// (no chest of hers is kept from players: her loot is Moog's, each player their own share)
		crew.hold = Crew.NO_HOLD;
		Fleet.Stations stations = Fleet.stations(ship);
		List<Vec3> deck = new ArrayList<>(stations.deck());
		java.util.Collections.shuffle(deck, new java.util.Random(level.getRandom().nextLong()));
		Vec3 seat = stations.helm() != null ? stations.helm() : deck.isEmpty() ? null : deck.remove(0);
		LivingEntity skipper = null;
		if (seat != null) {
			Vec3 at = ship.toWorld(seat.x, seat.y, seat.z);
			skipper = RoadTraders.afloat(level, at, ship.getYRot(), wares);
			if (skipper != null) {
				skipper.addTag(TRADER_TAG);
				if (old != null) {
					old.discard();
				}
			} else {
				// (no MCA: the game's trader keeps her helm himself)
				skipper = old;
			}
			if (skipper != null && ship.takeAboard(skipper, seat)) {
				crew.captain = skipper.getUUID();
			}
		}
		if (!deck.isEmpty()) {
			Vec3 spot = deck.remove(0);
			PathfinderMob hand = McaCompat.adrift(level, BlockPos.containing(ship.toWorld(spot.x, spot.y, spot.z)));
			if (hand != null) {
				hand.addTag(HAND_TAG);
				if (!ship.takeAboard(hand, spot)) {
					hand.discard();
				}
			}
		}
		ShipRounds.wander(level, ship, crew);
		JaymosKingdoms.LOGGER.info("The raft trader's {} puts to sea at {} ({})", crew.name, helm.toShortString(),
			skipper == null ? "nobody at her helm" : skipper.getName().getString());
		return SeaSites.SAILED;
	}

	// ---- selling her ----------------------------------------------------------------------------------------------------

	/** "Buy Her" shows on {@code v}'s Interact page: the raft trader at her helm, near enough, she not going down. */
	static boolean offers(ServerPlayer player, LivingEntity v) {
		return v.entityTags().contains(TRADER_TAG) && v.getVehicle() instanceof Ship ship && ShipRounds.wanders(ship.crew)
			&& v.getUUID().equals(ship.crew.captain) && !ship.foundering() && v.distanceTo(player) <= ShipRounds.NEAR;
	}

	/** {@code player} pressed "Buy Her": his price. */
	static void talk(ServerPlayer player, LivingEntity v) {
		if (!offers(player, v)) {
			return;
		}
		ServerLevel level = player.level();
		Component words = Component.translatable("talk.jaymoskingdoms.raft.sale", PRICE);
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			Speech.tell(level, v, player, words, Speech.WHITE);
			return;
		}
		ShipRounds.unask(player);
		ASKED.put(player.getUUID(), v.getId());
		ServerPlayNetworking.send(player, new TalkNet.Ask(v.getId(), Introductions.called(player, v), words,
			List.of(Component.translatable("talk.jaymoskingdoms.raft.option.pay", PRICE), Component.translatable("talk.jaymoskingdoms.work.close")),
			List.of(player.isCreative() || Money.canPay(player, Money.worth(PRICE)), true)));
	}

	/** {@code player} no longer has his price named to them (a skipper named them a fare instead). */
	static void unask(ServerPlayer player) {
		ASKED.remove(player.getUUID());
	}

	/** An answer to his price; false when it wasn't one. */
	static boolean answer(ServerPlayer player, TalkNet.Answer answer) {
		Integer asked = ASKED.get(player.getUUID());
		if (asked == null || asked != answer.entityId()) {
			return false;
		}
		ASKED.remove(player.getUUID());
		ServerLevel level = player.level();
		if (answer.option() != 0 || !(level.getEntity(answer.entityId()) instanceof LivingEntity v) || !offers(player, v)
			|| !(v.getVehicle() instanceof Ship ship)) {
			return true;
		}
		if (!player.isCreative() && !Money.charge(player, Money.worth(PRICE))) {
			return true;
		}
		sell(level, ship, v);
		Introductions.learn(player, v);
		Speech.tell(level, v, player, Component.translatable("talk.jaymoskingdoms.raft.sold"), Speech.WHITE);
		JaymosKingdoms.LOGGER.info("{} bought the raft trader's {}", player.getScoreboardName(), ship.getUUID());
		return true;
	}

	/** She's sold: no crew of hers any more (her helm is free), her trader off it and on her deck till she makes land. */
	private static void sell(ServerLevel level, Ship ship, LivingEntity trader) {
		ShipRounds.sold(ship);
		ship.crew = null;
		List<Vec3> deck = new ArrayList<>(Fleet.stations(ship).deck());
		Set<Vec3> taken = new java.util.HashSet<>();
		for (Entity e : ship.getPassengers()) {
			if (e.getAttached(Ship.SEAT) instanceof Vec3 s) {
				taken.add(s);
			}
		}
		deck.removeIf(taken::contains);
		if (!deck.isEmpty()) {
			trader.setAttached(Ship.SEAT, deck.get(level.getRandom().nextInt(deck.size())));
		}
	}

	// ---- on her deck -----------------------------------------------------------------------------------------------------

	/** Whether {@code mob} is her deckhand, at his station aboard. */
	static boolean onDeck(Entity mob) {
		return mob.entityTags().contains(HAND_TAG) && mob.getVehicle() instanceof Ship;
	}

	/** Her deckhand's step aboard ({@code Workers.step}): he looks at whoever comes near; his brain waits, but for a talk. */
	static boolean handStep(PathfinderMob mob) {
		if (McaCompat.busy(mob)) {
			return false;
		}
		net.minecraft.world.entity.player.Player near = mob.level().getNearestPlayer(mob, 6.0);
		if (near != null) {
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
		return true;
	}

	// ---- going ashore ---------------------------------------------------------------------------------------------------

	/**
	 * Every {@link #LOOK} ticks, the raft folk aboard any ship: once she's sold (no crew of hers), they go ashore at the first
	 * land she comes to; a deckhand someone hired follows them off her.
	 */
	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level == null || level.getGameTime() % LOOK != 0) {
			return;
		}
		for (Ship ship : Ships.in(level)) {
			if (ship.getPassengers().isEmpty()) {
				continue;
			}
			BlockPos land = null;
			boolean looked = false;
			for (Entity e : List.copyOf(ship.getPassengers())) {
				if (!(e instanceof PathfinderMob mob) || !mob.isAlive()) {
					continue;
				}
				boolean trader = mob.entityTags().contains(TRADER_TAG), hand = mob.entityTags().contains(HAND_TAG);
				if (!trader && !hand) {
					continue;
				}
				if (hand && McaCompat.LOADED && !Drifters.is(mob)) {
					// hired: he goes with whoever hired him once they've stepped off her
					ServerPlayer master = (ServerPlayer)level.getNearestPlayer(mob, 48.0);
					if (master != null && Ships.aboard(master) != ship && master.distanceTo(ship) > LEFT_HER) {
						mob.removeTag(HAND_TAG);
						off(mob, master.position());
					}
					continue;
				}
				if (ShipRounds.wanders(ship.crew)) {
					continue;
				}
				if (!looked) {
					land = land(level, ship);
					looked = true;
				}
				if (land == null) {
					continue;
				}
				ashore(level, mob, land, trader);
			}
		}
	}

	/** {@code mob} off her deck (his station given up) and set down at {@code at}. */
	private static void off(PathfinderMob mob, Vec3 at) {
		mob.stopRiding();
		mob.removeAttached(Ship.SEAT);
		mob.teleportTo(at.x, at.y, at.z);
		mob.getNavigation().stop();
	}

	/** Raft folk off her at {@code land}: her old trader a road trader of the land from now on, her hand a drifter ashore. */
	private static void ashore(ServerLevel level, PathfinderMob mob, BlockPos land, boolean trader) {
		BlockPos at = Construction.standable(level, land, 3);
		off(mob, Vec3.atBottomCenterOf(at));
		if (trader) {
			mob.removeTag(TRADER_TAG);
			RoadTraders.ashore(level, mob, at);
			Speech.say(level, mob, Component.translatable("talk.jaymoskingdoms.raft.ashore"), Speech.WHITE, 16.0);
		} else {
			mob.removeTag(HAND_TAG);
			if (McaCompat.LOADED) {
				Drifters.ashore(level, mob, at);
			}
		}
	}

	/** The first dry land within {@link #SHORE} of her middle (the top of it), or null while there's none. */
	private static @Nullable BlockPos land(ServerLevel level, Ship ship) {
		BlockPos mid = ship.blockPosition();
		int sea = Stacked.seaLevel(level);
		for (int r = 4; r <= SHORE; r += 2) {
			for (int i = 0; i < 16; i++) {
				double a = i * Math.PI / 8.0;
				int x = mid.getX() + Mth.floor(Math.cos(a) * r), z = mid.getZ() + Mth.floor(Math.sin(a) * r);
				if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
				BlockPos under = top.below();
				if (top.getY() >= sea && level.getFluidState(under).isEmpty() && level.getFluidState(top).isEmpty()
					&& !level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
					return top;
				}
			}
		}
		return null;
	}
}
