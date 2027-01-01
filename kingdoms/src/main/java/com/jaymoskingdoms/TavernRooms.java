package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.skills.Classes;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Taverns &amp; Adventurers picks r4 and h4 (2026-12-18): a tavern's rooms are places people use, and each of its
 * adventurers wishes for one.
 * <ul>
 * <li>Kitchen (a stove with a cauldron by it): the chef works at that stove ({@link Taverns}).</li>
 * <li>Infirmary (beds with a brewing stand and a cauldron by them): the company's hurt lie down in its beds and heal there
 * at twice a well-fed player's mending; a player asleep in one heals twice as fast as they would. A healer is taken on to tend them
 * ({@link TavernStaff}).</li>
 * <li>Map room (a lectern with a cartography table and a bookshelf by it): by day one of the company keeps it, the
 * rumour-teller, and sells rumours there for less ({@link Adventurers}).</li>
 * <li>Armoury (a chest or barrel by a smithing table, a grindstone or an armour stand, or one named "Armoury"): companions
 * taken on by a player re-arm out of it when they're in the house, leaving what they had in its place.</li>
 * <li>Treasury (gold blocks or a guild's gold hoard by a chest or barrel): the tavern's takings (hire fees, rumours) are
 * piled up there, a gold block's worth for every {@link #HOARD_STEP} coins: a hoard rises a step, up to four, and a new
 * pile begun is a hoard ({@link GuildStores}).</li>
 * </ul>
 * An adventurer's wish comes from their MCA personality and they say it when asked. When the house has it they stay longer
 * and fight better.
 */
final class TavernRooms {
	enum Room {
		KITCHEN, INFIRMARY, MAP_ROOM, ARMORY, TREASURY;

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	static final int EVERY = 20, LOOK = 1200, NEAR = 4, ARMS_NEAR = 3, HOARD_NEAR = 2;
	static final double WATCHED = 64.0;
	/** Below this share of their health one of the company goes to lie down; up again at {@link #MENDED}. */
	static final float HURT = 0.6F, MENDED = 0.95F;
	/**
	 * Health back every {@link #EVERY} ticks (a second) in an infirmary bed: twice a well-fed player's own mending (a point
	 * every 4 s). A player asleep in one gets the same again on top of their own.
	 */
	static final float HEAL = 0.5F, PLAYER_HEAL = 0.25F;
	/** The rumour-teller keeps the map room in these hours. */
	static final long TELL_FROM = 1000L, TELL_TO = 11000L;
	/** Coins' worth (emeralds) a block of the hoard stands for. */
	static final int HOARD_STEP = 16;
	/** A company's re-arming is looked at this often (ticks); wishes this often. */
	static final int ARM_EVERY = 200, WISH_EVERY = 400;
	static final double WISH_BLOWS = 0.2, WISH_ARMOUR = 2.0;
	static final Identifier WISH_ID = JaymosKingdoms.id("tavern_wish");
	static final String STAYED_TAG = "jaymoskingdoms.wish_stayed";

	/** Each tavern's takings not yet piled up, by its house's centre. */
	static final AttachmentType<Map<String, Long>> TAKINGS = AttachmentRegistry.create(JaymosKingdoms.id("tavern_takings"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	record Found(EnumMap<Room, BlockPos> at, List<BlockPos> beds, @Nullable BlockPos lectern, @Nullable BlockPos armory, List<BlockPos> hoard, long looked) {
		boolean has(Room room) {
			return at.containsKey(room);
		}
	}

	private static final Map<BoundingBox, Found> FOUND = new HashMap<>();
	private static final Map<BoundingBox, UUID> TELLERS = new HashMap<>();
	private static final Set<UUID> RESTING = new HashSet<>();

	private TavernRooms() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TavernRooms::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FOUND.clear();
			TELLERS.clear();
			RESTING.clear();
		});
	}

	// ---- finding the rooms -------------------------------------------------------------------------------------------

	static Found of(ServerLevel level, BoundingBox house) {
		long now = level.getGameTime();
		Found f = FOUND.get(house);
		if (f == null || now - f.looked() > LOOK) {
			f = look(level, house, now);
			FOUND.put(house, f);
		}
		return f;
	}

	/** The tavern whose house holds {@code at}, if any. */
	static @Nullable BoundingBox houseAt(ServerLevel level, BlockPos at) {
		for (BoundingBox b : Taverns.houses(level)) {
			if (b.inflatedBy(1).isInside(at)) {
				return b;
			}
		}
		return null;
	}

	private static Found look(ServerLevel level, BoundingBox house, long now) {
		List<BlockPos> stoves = new ArrayList<>(), cauldrons = new ArrayList<>(), beds = new ArrayList<>(), brews = new ArrayList<>(),
			lecterns = new ArrayList<>(), maps = new ArrayList<>(), books = new ArrayList<>(), boxes = new ArrayList<>(), smiths = new ArrayList<>(),
			gold = new ArrayList<>();
		BlockPos armory = null;
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
			BlockState s = level.getBlockState(p);
			if (s.isAir()) {
				continue;
			}
			BlockPos at = p.immutable();
			if (WorkScenes.isStove(s)) {
				stoves.add(at);
			} else if (s.is(BlockTags.CAULDRONS)) {
				cauldrons.add(at);
			} else if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) {
				beds.add(at);
			} else if (s.is(Blocks.BREWING_STAND)) {
				brews.add(at);
			} else if (s.is(Blocks.LECTERN)) {
				lecterns.add(at);
			} else if (s.is(Blocks.CARTOGRAPHY_TABLE)) {
				maps.add(at);
			} else if (s.is(Blocks.BOOKSHELF) || s.is(Blocks.CHISELED_BOOKSHELF)) {
				books.add(at);
			} else if (s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST) || s.is(Blocks.BARREL) || GuildStores.store(s)) {
				boxes.add(at);
				if (armory == null && level.getBlockEntity(at) instanceof Nameable n && n.getCustomName() != null) {
					String name = n.getCustomName().getString().toLowerCase(Locale.ROOT);
					if (name.contains("armory") || name.contains("armoury")) {
						armory = at;
					}
				}
			} else if (s.is(Blocks.SMITHING_TABLE) || s.is(Blocks.GRINDSTONE)) {
				smiths.add(at);
			} else if (s.is(Blocks.GOLD_BLOCK) || GuildStores.hoard(s)) {
				gold.add(at);
			}
		}
		EnumMap<Room, BlockPos> rooms = new EnumMap<>(Room.class);
		for (BlockPos p : stoves) {
			if (near(p, cauldrons, NEAR)) {
				rooms.put(Room.KITCHEN, p);
				break;
			}
		}
		List<BlockPos> sick = new ArrayList<>();
		for (BlockPos b : brews) {
			if (near(b, cauldrons, NEAR)) {
				for (BlockPos bed : beds) {
					if (near(bed, List.of(b), NEAR)) {
						sick.add(bed);
					}
				}
				if (!sick.isEmpty()) {
					rooms.put(Room.INFIRMARY, b);
					break;
				}
			}
		}
		BlockPos lectern = null;
		for (BlockPos l : lecterns) {
			if (near(l, maps, NEAR) && near(l, books, NEAR)) {
				rooms.put(Room.MAP_ROOM, l);
				lectern = l;
				break;
			}
		}
		if (armory == null) {
			List<BlockPos> stands = new ArrayList<>();
			for (ArmorStand a : level.getEntitiesOfClass(ArmorStand.class, AABB.of(house))) {
				stands.add(a.blockPosition());
			}
			for (BlockPos box : boxes) {
				if (near(box, smiths, ARMS_NEAR) || near(box, stands, ARMS_NEAR)) {
					armory = box;
					break;
				}
			}
		}
		if (armory != null) {
			rooms.put(Room.ARMORY, armory);
		}
		List<BlockPos> hoard = new ArrayList<>();
		for (BlockPos g : gold) {
			if (near(g, boxes, HOARD_NEAR)) {
				// (the pile: every gold block of it, round the first by the chest)
				for (BlockPos h : gold) {
					if (h.closerThan(g, 4.0)) {
						hoard.add(h);
					}
				}
				rooms.put(Room.TREASURY, g);
				break;
			}
		}
		return new Found(rooms, sick, lectern, armory, hoard, now);
	}

	private static boolean near(BlockPos p, List<BlockPos> those, int reach) {
		for (BlockPos q : those) {
			if (Math.abs(q.getX() - p.getX()) <= reach && Math.abs(q.getY() - p.getY()) <= 2 && Math.abs(q.getZ() - p.getZ()) <= reach) {
				return true;
			}
		}
		return false;
	}

	// ---- the round ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % EVERY != 7) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			for (BoundingBox house : Taverns.houses(level)) {
				BlockPos mid = house.getCenter();
				if (!level.isPositionEntityTicking(mid) || level.getNearestPlayer(mid.getX(), mid.getY(), mid.getZ(), WATCHED, false) == null) {
					continue;
				}
				Found f = of(level, house);
				List<Villager> company = level.getEntitiesOfClass(Villager.class, AABB.of(house).inflate(8.0),
					v -> v.isAlive() && Adventurers.is(v) && !Downed.isDowned(v));
				if (f.has(Room.INFIRMARY)) {
					infirmary(level, house, f, company);
				}
				if (f.has(Room.ARMORY) && tick % ARM_EVERY == 7) {
					armory(level, house, f);
				}
				if (tick % WISH_EVERY == 7) {
					for (Villager v : company) {
						wished(level, v, f);
					}
				}
			}
		}
	}

	/** {@code v} is lying in the infirmary or on their way to it: their table waits. */
	static boolean resting(Villager v) {
		return RESTING.contains(v.getUUID());
	}

	private static void infirmary(ServerLevel level, BoundingBox house, Found f, List<Villager> company) {
		for (Villager v : company) {
			boolean hurt = v.getHealth() < v.getMaxHealth() * HURT;
			boolean in = RESTING.contains(v.getUUID());
			if (!in && (!hurt || Adventurers.fighting(v) || Adventurers.leaving(v) || Hunters.busy(v) || Taverns.busy(v))) {
				continue;
			}
			if (in && (v.getHealth() >= v.getMaxHealth() * MENDED || Adventurers.fighting(v))) {
				RESTING.remove(v.getUUID());
				if (v.isSleeping()) {
					v.stopSleeping();
				}
				continue;
			}
			BlockPos bed = v.getSleepingPos().filter(f.beds()::contains).orElse(null);
			if (bed == null) {
				bed = free(level, f, v);
				if (bed == null) {
					RESTING.remove(v.getUUID());
					continue;
				}
			}
			RESTING.add(v.getUUID());
			GroundSeats.standUp(v);
			if (!v.isSleeping()) {
				if (v.position().distanceToSqr(Vec3.atCenterOf(bed)) > 2.5 * 2.5) {
					if (v.getNavigation().isDone()) {
						v.getNavigation().moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, 0.5);
					}
					continue;
				}
				v.getNavigation().stop();
				v.startSleeping(bed);
			}
			v.heal(HEAL);
		}
		// a player asleep in one mends there too
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, AABB.of(house), ServerPlayer::isSleeping)) {
			if (p.getSleepingPos().filter(f.beds()::contains).isPresent() && p.getHealth() < p.getMaxHealth()) {
				p.heal(PLAYER_HEAL);
			}
		}
	}

	private static @Nullable BlockPos free(ServerLevel level, Found f, Villager v) {
		BlockPos best = null;
		for (BlockPos bed : f.beds()) {
			BlockState s = level.getBlockState(bed);
			if (s.getBlock() instanceof BedBlock && !s.getValue(BedBlock.OCCUPIED) && (best == null || bed.distSqr(v.blockPosition()) < best.distSqr(v.blockPosition()))) {
				best = bed;
			}
		}
		return best;
	}

	/** The hurt lying in {@code house}'s infirmary, for its healer to go round. */
	static List<Villager> patients(ServerLevel level, BoundingBox house) {
		return level.getEntitiesOfClass(Villager.class, AABB.of(house), v -> RESTING.contains(v.getUUID()) && v.isSleeping());
	}

	// ---- the armoury -----------------------------------------------------------------------------------------------------

	private static final EquipmentSlot[] ARMS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};

	/** Companions taken on by a player and members of a player's guild ({@link TavernMembers}), in the house, take what's better out of its armoury and leave theirs in its place. */
	private static void armory(ServerLevel level, BoundingBox house, Found f) {
		if (!(level.getBlockEntity(f.armory()) instanceof Container box)) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, AABB.of(house), v -> v.isAlive() && (McaCompat.hiredMercenary(v) || TavernMembers.is(v)) && !Downed.isDowned(v))) {
			for (EquipmentSlot slot : ARMS) {
				if (TavernMembers.lent(v, slot)) {
					// (what a player lent a member stays on them)
					continue;
				}
				ItemStack worn = v.getItemBySlot(slot);
				int pick = -1;
				for (int i = 0; i < box.getContainerSize(); i++) {
					ItemStack piece = box.getItem(i);
					if (fits(piece, slot) && Ranks.better(v, slot, piece, pick < 0 ? worn : box.getItem(pick))) {
						pick = i;
					}
				}
				if (pick < 0) {
					continue;
				}
				ItemStack piece = box.removeItem(pick, 1);
				if (!worn.isEmpty()) {
					box.setItem(pick, worn.copy());
				}
				box.setChanged();
				v.setItemSlot(slot, piece);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 0.7F, 1.0F);
				Speech.say(level, v, Component.translatable("tavern.jaymoskingdoms.rearm." + level.getRandom().nextInt(3)), Speech.WHITE, 12.0);
				return;
			}
		}
	}

	private static boolean fits(ItemStack piece, EquipmentSlot slot) {
		if (piece.isEmpty()) {
			return false;
		}
		if (slot == EquipmentSlot.MAINHAND) {
			return Ranks.weapon(piece);
		}
		var eq = piece.get(DataComponents.EQUIPPABLE);
		return eq != null && eq.slot() == slot;
	}

	// ---- the treasury ----------------------------------------------------------------------------------------------------

	/** The tavern at {@code at} takes {@code milli} (a hire fee, a rumour): it goes on the hoard as it mounts up. */
	static void take(ServerLevel level, BlockPos at, long milli) {
		BoundingBox house = houseAt(level, at);
		if (house == null || milli <= 0L) {
			return;
		}
		String key = house.getCenter().toShortString();
		Map<String, Long> all = new HashMap<>(level.getAttachedOrElse(TAKINGS, Map.of()));
		long held = all.getOrDefault(key, 0L) + milli;
		long step = Money.worth(HOARD_STEP);
		Found f = of(level, house);
		// (a block of gold for every so much taken, while there's a treasury to pile it in and room by the pile)
		while (held >= step && f.has(Room.TREASURY) && grow(level, house, f)) {
			held -= step;
		}
		all.put(key, held);
		level.setAttached(TAKINGS, Map.copyOf(all));
	}

	/** One more block on the hoard: beside or on top of the pile, on something solid, inside the house. */
	private static boolean grow(ServerLevel level, BoundingBox house, Found f) {
		BlockPos first = f.at().get(Room.TREASURY);
		// (a guild's hoard rises before a new pile is begun: GuildStores)
		for (BlockPos h : f.hoard()) {
			BlockState was = level.getBlockState(h);
			if (GuildStores.hoard(was) && was.getValue(GuildStores.PILE) < GuildStores.PILES) {
				level.setBlock(h, was.setValue(GuildStores.PILE, was.getValue(GuildStores.PILE) + 1), Block.UPDATE_ALL);
				level.playSound(null, h, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.8F, 1.4F);
				level.sendParticles(ParticleTypes.WAX_ON, h.getX() + 0.5, h.getY() + 0.8, h.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.0);
				return true;
			}
		}
		BlockPos best = null;
		for (BlockPos h : f.hoard()) {
			for (Direction d : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP}) {
				BlockPos p = h.relative(d);
				if (!house.isInside(p) || !level.getBlockState(p).isAir() || p.getY() > first.getY() + 1
					|| !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) || !level.getBlockState(p.above()).isAir() && d != Direction.UP) {
					continue;
				}
				if (best == null || p.getY() < best.getY() || p.getY() == best.getY() && p.distSqr(first) < best.distSqr(first)) {
					best = p;
				}
			}
		}
		if (best == null) {
			return false;
		}
		level.setBlock(best, GuildStores.HOARD.defaultBlockState(), Block.UPDATE_ALL);
		level.playSound(null, best, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.8F, 1.2F);
		level.sendParticles(ParticleTypes.WAX_ON, best.getX() + 0.5, best.getY() + 0.8, best.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.0);
		List<BlockPos> hoard = new ArrayList<>(f.hoard());
		hoard.add(best);
		FOUND.put(house, new Found(f.at(), f.beds(), f.lectern(), f.armory(), hoard, f.looked()));
		return true;
	}

	// ---- the map room ------------------------------------------------------------------------------------------------------

	/** Where {@code v} keeps the map room just now, as the rumour-teller; null if they aren't, or not at this hour. */
	static @Nullable Vec3 post(ServerLevel level, Villager v) {
		if (!teller(level, v)) {
			return null;
		}
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		if (time < TELL_FROM || time >= TELL_TO) {
			return null;
		}
		BoundingBox house = houseAt(level, v.blockPosition());
		BlockPos lectern = house == null ? null : of(level, house).lectern();
		return lectern == null ? null : Vec3.atBottomCenterOf(Construction.standable(level, lectern, 1));
	}

	/** The lectern {@code v} looks at while keeping the map room. */
	static @Nullable BlockPos lectern(ServerLevel level, Villager v) {
		BoundingBox house = houseAt(level, v.blockPosition());
		return house == null ? null : of(level, house).lectern();
	}

	/**
	 * {@code v} is the rumour-teller of a tavern with a map room: the one of its company who knows the roads best (a thief,
	 * a ranger, a hunter or a marksman before the rest), chosen once and kept.
	 */
	static boolean teller(ServerLevel level, Villager v) {
		BoundingBox house = houseAt(level, v.blockPosition());
		if (house == null || !of(level, house).has(Room.MAP_ROOM)) {
			return false;
		}
		UUID now = TELLERS.get(house);
		if (now != null && level.getEntity(now) instanceof Villager t && t.isAlive() && Adventurers.is(t)) {
			return now.equals(v.getUUID());
		}
		Villager best = null;
		int bestScore = -1;
		for (Villager c : level.getEntitiesOfClass(Villager.class, AABB.of(house).inflate(8.0), c -> c.isAlive() && Adventurers.is(c))) {
			Classes.PlayerClass cls = AdventurerClasses.of(c);
			int score = cls == Classes.PlayerClass.THIEF || cls == Classes.PlayerClass.RANGER || cls == Classes.PlayerClass.HUNTER
				|| cls == Classes.PlayerClass.MARKSMAN ? 100 : 0;
			score += AdventurerClasses.level(c);
			if (score > bestScore) {
				best = c;
				bestScore = score;
			}
		}
		if (best == null) {
			return false;
		}
		TELLERS.put(house, best.getUUID());
		return best == v;
	}

	// ---- wishes --------------------------------------------------------------------------------------------------------------

	/** What {@code v} wishes the tavern had, by their temper. */
	static Room wish(Villager v) {
		return switch (McaCompat.personality(v)) {
			case "relaxed", "upbeat", "friendly" -> Room.KITCHEN;
			case "anxious", "sensitive", "peaceful", "gloomy" -> Room.INFIRMARY;
			case "odd", "introverted", "playful" -> Room.MAP_ROOM;
			case "crabby", "extroverted" -> Room.ARMORY;
			case "greedy", "flirty" -> Room.TREASURY;
			default -> Room.values()[Math.floorMod(v.getUUID().hashCode(), Room.values().length)];
		};
	}

	/** Whether {@code v}'s tavern has what they wish for. */
	static boolean met(ServerLevel level, Villager v) {
		BoundingBox house = houseAt(level, v.blockPosition());
		return house != null && of(level, house).has(wish(v));
	}

	/** {@code v}'s wish met: they stay on longer (once) and fight better while it is; not, and the fight bonus goes. */
	private static void wished(ServerLevel level, Villager v, Found f) {
		boolean met = f.has(wish(v));
		AttributeInstance blows = v.getAttribute(Attributes.ATTACK_DAMAGE), armour = v.getAttribute(Attributes.ARMOR);
		if (met) {
			if (blows != null) {
				blows.addOrUpdateTransientModifier(new AttributeModifier(WISH_ID, WISH_BLOWS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			if (armour != null) {
				armour.addOrUpdateTransientModifier(new AttributeModifier(WISH_ID, WISH_ARMOUR, AttributeModifier.Operation.ADD_VALUE));
			}
			if (!v.entityTags().contains(STAYED_TAG)) {
				v.addTag(STAYED_TAG);
				v.setAttached(Adventurers.LEAVES, v.getAttachedOrElse(Adventurers.LEAVES, level.getGameTime()) + Adventurers.STAY);
			}
		} else {
			if (blows != null) {
				blows.removeModifier(WISH_ID);
			}
			if (armour != null) {
				armour.removeModifier(WISH_ID);
			}
		}
	}

	/** What {@code v} says when asked what the tavern wants. */
	static Component wishWords(ServerLevel level, Villager v) {
		return Component.translatable("adventurer.jaymoskingdoms.wish." + wish(v).key() + "." + (met(level, v) ? "met" : "want"));
	}
}
