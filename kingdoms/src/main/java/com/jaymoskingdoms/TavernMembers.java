package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Taverns &amp; Adventurers picks g3 and g7 (2026-12-18): the members of a player's own guild tavern
 * ({@link HouseOrders#guild}, bought from a steward or built by a town's builders).
 * <ul>
 * <li>Signing on (g3): an adventurer of the company sitting in your own tavern can be signed on to your guild, for their
 * price (nothing once you know each other: {@link Adventurers#KNOWN}). A member lives there and doesn't follow you: they
 * keep their seat and eat and drink with the company, sleep in the tavern's beds at night, and never go back to the
 * road. The places are the tavern's tier's ({@link #PLACES}, the guild's own numbers for its eight houses), so a
 * grown tavern holds more.</li>
 * <li>Lent gear comes back (g3): hand a member a weapon, a shield or a piece of armour and they wear it, setting their own
 * aside; ask for it back, or let them go, and what's in that place comes back to you and they put their own on again.
 * One who dies for good drops what was lent where they fall. The tavern's armoury kits them out as it does a hired hand
 * ({@link TavernRooms}), and leaves lent pieces be.</li>
 * <li>Paths (g7): members learn from the fights they win, a level at a time, never more than {@link AdventurerClasses#OVER}
 * above you; at each crossroads of their own class's tree ({@link ClassTrees.Node#forks}) their level reaches they take
 * one way, their own choice, and it shows on their card. Each branch taken makes what their class does in a fight
 * stronger ({@link #BRANCH_EDGE}) and them a little tougher ({@link #BRANCH_HEALTH}).</li>
 * </ul>
 * Tempers and bonds (g8) change trips, so they come with the trips (docs/TavernsAdventurers-Plan.md, PR 4).
 */
final class TavernMembers {
	/** Members a tavern of each tier has room for (the guild's own numbers, tiers 1 to 8). */
	static final int[] PLACES = {3, 5, 8, 12, 16, 20, 24, 28};
	/** Abed between these times (day ticks), if there's a free bed in the house. */
	static final long NIGHT_FROM = 13500L, NIGHT_TO = 23500L;
	/** Each branch taken: what their class does this share stronger, and this much more health. */
	static final float BRANCH_EDGE = 0.1F;
	static final double BRANCH_HEALTH = 2.0;
	/** Fights won for a level: a least, and one more every so many levels. */
	static final int WINS = 2, WINS_LEVELS = 4;
	/** How often a tavern's beds are looked for again (ticks). */
	static final int BEDS_EVERY = 1200;

	/** On a member: whose guild, and the order of the tavern they live at ({@link HouseOrders}). */
	record Member(UUID owner, String order) {
		static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Member::owner), Codec.STRING.fieldOf("order").forGetter(Member::order)).apply(i, Member::new));
	}

	static final AttachmentType<Member> MEMBER = AttachmentRegistry.create(JaymosKingdoms.id("guild_member"), b -> b.persistent(Member.CODEC));
	/** On a member: by slot, their own piece set aside for one lent to them. */
	static final AttachmentType<Map<String, ItemStack>> LENT = AttachmentRegistry.create(JaymosKingdoms.id("guild_lent"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, ItemStack.OPTIONAL_CODEC)));
	/** On a member: fights won toward their next level. */
	static final AttachmentType<Integer> WON = AttachmentRegistry.create(JaymosKingdoms.id("guild_wins"), b -> b.persistent(Codec.INT));
	/** On a member: the branches of their class's tree they've taken (node keys). */
	static final AttachmentType<List<String>> BRANCHES = AttachmentRegistry.create(JaymosKingdoms.id("guild_branches"),
		b -> b.persistent(Codec.STRING.listOf()));
	/** On the Overworld: each guild tavern's members, by its order. */
	static final AttachmentType<Map<String, List<UUID>>> ROLL = AttachmentRegistry.create(JaymosKingdoms.id("guild_roll"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, UUIDUtil.CODEC.listOf())));
	/** On the Overworld: each member's line on the ledger's roll as last seen (name, class, level, ways), for when they're out of reach. */
	static final AttachmentType<Map<UUID, Component>> NAMES = AttachmentRegistry.create(JaymosKingdoms.id("guild_roll_names"),
		b -> b.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, ComponentSerialization.CODEC)));

	private static final Set<Villager> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Those put to bed here (woken in the morning here; MCA's own sleepers are left to it). */
	private static final Set<UUID> ABED = new HashSet<>();
	/** A tavern's beds, as last looked for, and when. */
	private record Beds(List<BlockPos> heads, long looked) {
	}

	private static final Map<String, Beds> BEDS = new HashMap<>();

	private TavernMembers() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(MEMBER)) {
				LOADED.add(v);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v) {
				LOADED.remove(v);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			ABED.clear();
			BEDS.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(TavernMembers::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.level() instanceof ServerLevel level)) {
				return;
			}
			if (source.getEntity() instanceof Villager v && is(v) && v != entity) {
				won(level, v);
			}
			if (entity instanceof Villager dead && is(dead)) {
				// (gone for good: what was lent falls where they did)
				for (EquipmentSlot slot : EquipmentSlot.values()) {
					if (dead.getAttachedOrElse(LENT, Map.<String, ItemStack>of()).containsKey(slot.getName()) && !dead.getItemBySlot(slot).isEmpty()) {
						dead.spawnAtLocation(level, dead.getItemBySlot(slot).copy());
						dead.setItemSlot(slot, ItemStack.EMPTY);
					}
				}
				unroll(level.getServer(), dead);
				dead.removeAttached(MEMBER);
				dead.removeAttached(LENT);
				LOADED.remove(dead);
			}
		});
		Identifier first = JaymosKingdoms.id("guild_lend");
		UseEntityCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(first, (player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND || sp.isSpectator() || sp.isShiftKeyDown()
				|| !(entity instanceof Villager v) || !of(v, sp) || Downed.isDowned(v) || PowersCompat.outOfPlay(sp)) {
				return InteractionResult.PASS;
			}
			ItemStack held = sp.getMainHandItem();
			EquipmentSlot slot = slotFor(held);
			if (slot == null) {
				return InteractionResult.PASS;
			}
			lend(sp, v, held, slot);
			return InteractionResult.SUCCESS;
		});
	}

	static boolean is(LivingEntity e) {
		return e.hasAttached(MEMBER);
	}

	/** {@code e} is a member of {@code player}'s guild. */
	static boolean of(LivingEntity e, ServerPlayer player) {
		Member m = e.getAttached(MEMBER);
		return m != null && m.owner().equals(player.getUUID());
	}

	static List<String> branches(LivingEntity e) {
		return e.getAttachedOrElse(BRANCHES, List.of());
	}

	static boolean lent(LivingEntity e, EquipmentSlot slot) {
		return e.getAttachedOrElse(LENT, Map.<String, ItemStack>of()).containsKey(slot.getName());
	}

	// ---- the roll ----------------------------------------------------------------------------------------------------

	private static Map<String, List<UUID>> roll(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(ROLL, Map.of());
	}

	private static void setRoll(MinecraftServer server, Map<String, List<UUID>> all) {
		Factions.level(server).setAttached(ROLL, Map.copyOf(all));
	}

	private static void unroll(MinecraftServer server, LivingEntity v) {
		Member m = v.getAttached(MEMBER);
		if (m == null) {
			return;
		}
		Map<String, List<UUID>> all = new HashMap<>(roll(server));
		List<UUID> list = new ArrayList<>(all.getOrDefault(m.order(), List.of()));
		list.remove(v.getUUID());
		Map<UUID, Component> names = new HashMap<>(Factions.level(server).getAttachedOrElse(NAMES, Map.of()));
		if (names.remove(v.getUUID()) != null) {
			Factions.level(server).setAttached(NAMES, Map.copyOf(names));
		}
		if (list.isEmpty()) {
			all.remove(m.order());
		} else {
			all.put(m.order(), List.copyOf(list));
		}
		setRoll(server, all);
	}

	/** {@code player}'s own guild tavern that adventurer {@code v} sits in; null if it isn't one of theirs. */
	static HouseOrders.@Nullable Order tavernFor(ServerPlayer player, Villager v) {
		Adventurers.Place place = v.getAttached(Adventurers.PLACE);
		return place == null ? null : HouseOrders.guildAt(player.level().getServer(), player.getUUID(), place.seat());
	}

	/** Members it has; places it has (by its tier). */
	static int members(MinecraftServer server, HouseOrders.Order o) {
		return roll(server).getOrDefault(o.id, List.of()).size();
	}

	/** The members of {@code order}'s tavern, in the order they signed on. */
	static List<UUID> rollOf(MinecraftServer server, String order) {
		return roll(server).getOrDefault(order, List.of());
	}

	/** Member {@code v}'s line on the roll: their name, class and level, and how many ways they've taken. */
	private static Component lineOf(Villager v) {
		PlayerClass cls = AdventurerClasses.of(v);
		Component what = cls == null ? Component.translatable("guild.jaymoskingdoms.ledger.no_class")
			: Component.translatable("class.jaymoskingdoms." + cls.key());
		int ways = branches(v).size();
		return ways == 0 ? Component.translatable("guild.jaymoskingdoms.ledger.member", v.getName(), what, AdventurerClasses.level(v))
			: Component.translatable("guild.jaymoskingdoms.ledger.member.ways", v.getName(), what, AdventurerClasses.level(v), ways);
	}

	/** {@code v}'s line kept for the ledger. */
	static void note(Villager v) {
		if (!(v.level() instanceof ServerLevel level) || !is(v)) {
			return;
		}
		ServerLevel home = Factions.level(level.getServer());
		Map<UUID, Component> names = new HashMap<>(home.getAttachedOrElse(NAMES, Map.of()));
		names.put(v.getUUID(), lineOf(v));
		home.setAttached(NAMES, Map.copyOf(names));
	}

	/** Member {@code id}'s line on the roll: as they are, if they're about; as last seen, if not; "out" if they're away on a trip. */
	static Component line(MinecraftServer server, UUID id, Set<UUID> away) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof Villager v && is(v)) {
				note(v);
				return lineOf(v);
			}
		}
		Component kept = Factions.level(server).getAttachedOrElse(NAMES, Map.<UUID, Component>of()).get(id);
		Component line = kept == null ? Component.translatable("guild.jaymoskingdoms.ledger.unknown") : kept;
		return away.contains(id) ? Component.translatable("guild.jaymoskingdoms.ledger.out", line) : line;
	}

	static int places(HouseOrders.Order o) {
		return PLACES[Math.clamp(GuildTaverns.tierOf(o.variant), 1, PLACES.length) - 1];
	}

	// ---- signing on and letting go -----------------------------------------------------------------------------------

	/** {@code v} signs on with {@code player}'s guild, at {@code o}, for {@code price} (emeralds' worth). */
	static void signOn(ServerPlayer player, Villager v, HouseOrders.Order o, int price) {
		MinecraftServer server = player.level().getServer();
		if (!(v.level() instanceof ServerLevel level) || !Adventurers.is(v) || is(v) || members(server, o) >= places(o)) {
			return;
		}
		if (price > 0 && !Money.charge(player, Money.worth(price))) {
			return;
		}
		v.setAttached(MEMBER, new Member(player.getUUID(), o.id));
		Map<String, List<UUID>> all = new HashMap<>(roll(server));
		List<UUID> list = new ArrayList<>(all.getOrDefault(o.id, List.of()));
		list.add(v.getUUID());
		all.put(o.id, List.copyOf(list));
		setRoll(server, all);
		LOADED.add(v);
		note(v);
		Adventurers.stays(v);
		McaCompat.hearts(v, player, 5);
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.member.signed." + level.getRandom().nextInt(3)), Speech.GOLD);
		// (the house cheers one of its own)
		Adventurers.welcome(level, v, true);
	}

	/** {@code v} leaves {@code player}'s guild: what was lent comes back, and in time they take to the road again. */
	static void dismiss(ServerPlayer player, Villager v) {
		if (!of(v, player) || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		giveBack(player, v);
		lapse(level, v);
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.member.dismissed." + level.getRandom().nextInt(2)), Speech.WHITE);
	}

	/** {@code v} isn't a member any more: one of the company again, who'll leave in a while. */
	private static void lapse(ServerLevel level, Villager v) {
		unroll(level.getServer(), v);
		v.removeAttached(MEMBER);
		LOADED.remove(v);
		v.setAttached(Adventurers.LEAVES, level.getGameTime() + Adventurers.STAY);
		if (ABED.remove(v.getUUID()) && v.isSleeping()) {
			v.stopSleeping();
		}
	}

	// ---- lent gear -----------------------------------------------------------------------------------------------------

	/** Where {@code piece} is worn or held: a weapon in the hand, a shield in the other, armour where it goes; null for anything else. */
	static @Nullable EquipmentSlot slotFor(ItemStack piece) {
		if (piece.isEmpty()) {
			return null;
		}
		if (piece.is(Items.SHIELD)) {
			return EquipmentSlot.OFFHAND;
		}
		var eq = piece.get(DataComponents.EQUIPPABLE);
		if (eq != null && eq.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
			return eq.slot();
		}
		return Ranks.weapon(piece) ? EquipmentSlot.MAINHAND : null;
	}

	private static void lend(ServerPlayer player, Villager v, ItemStack held, EquipmentSlot slot) {
		if (!(v.level() instanceof ServerLevel level)) {
			return;
		}
		ItemStack piece = player.hasInfiniteMaterials() ? held.copyWithCount(1) : held.split(1);
		Map<String, ItemStack> lent = new HashMap<>(v.getAttachedOrElse(LENT, Map.of()));
		ItemStack worn = v.getItemBySlot(slot);
		if (lent.containsKey(slot.getName())) {
			// (another lent piece there already: it comes back)
			hand(player, worn.copy());
		} else {
			lent.put(slot.getName(), worn.copy());
		}
		v.setItemSlot(slot, piece);
		v.setDropChance(slot, 0.0F);
		v.setAttached(LENT, Map.copyOf(lent));
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, v.blockPosition(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.member.lent." + level.getRandom().nextInt(3)), Speech.WHITE);
	}

	/** What {@code v} was lent goes back to {@code player} (whatever stands in its place now), and they wear their own again. */
	static void giveBack(ServerPlayer player, Villager v) {
		Map<String, ItemStack> lent = v.getAttachedOrElse(LENT, Map.of());
		if (lent.isEmpty()) {
			return;
		}
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack own = lent.get(slot.getName());
			if (own == null) {
				continue;
			}
			ItemStack worn = v.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				hand(player, worn.copy());
			}
			v.setItemSlot(slot, own.copy());
		}
		v.removeAttached(LENT);
		if (v.level() instanceof ServerLevel level) {
			level.playSound(null, v.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
			Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.member.returned." + level.getRandom().nextInt(2)), Speech.WHITE);
		}
	}

	private static void hand(ServerPlayer player, ItemStack stack) {
		if (!stack.isEmpty() && !player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	// ---- living there ------------------------------------------------------------------------------------------------

	/** Members whose tavern is no longer their guild's (sold, lost, fallen to ruin) let go, every few seconds. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 100 != 37) {
			return;
		}
		for (Villager v : List.copyOf(LOADED)) {
			Member m = v.getAttached(MEMBER);
			if (!v.isAlive() || v.isRemoved() || m == null || !(v.level() instanceof ServerLevel level)) {
				LOADED.remove(v);
				continue;
			}
			if (house(server, m) == null || !Adventurers.is(v)) {
				ServerPlayer owner = server.getPlayerList().getPlayer(m.owner());
				if (owner != null) {
					giveBack(owner, v);
				} else {
					for (ItemStack own : v.getAttachedOrElse(LENT, Map.<String, ItemStack>of()).values()) {
						if (!own.isEmpty()) {
							v.spawnAtLocation(level, own.copy());
						}
					}
					v.removeAttached(LENT);
				}
				lapse(level, v);
			}
		}
	}

	/** The order of {@code v}'s tavern, while they're a member and it's still their guild's; null otherwise. */
	static HouseOrders.@Nullable Order orderOf(MinecraftServer server, Villager v) {
		Member m = v.getAttached(MEMBER);
		return m == null || house(server, m) == null ? null : HouseOrders.get(server, m.order());
	}

	/** Member {@code v} fell on a trip ({@link TavernTrips}): off the roll, and what they were lent dropped by them. */
	static void fell(ServerLevel level, Villager v) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (lent(v, slot) && !v.getItemBySlot(slot).isEmpty()) {
				v.spawnAtLocation(level, v.getItemBySlot(slot).copy());
				v.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		unroll(level.getServer(), v);
		v.removeAttached(MEMBER);
		v.removeAttached(LENT);
		LOADED.remove(v);
	}

	/** The house of member {@code m}'s tavern, while it's still their guild's; null otherwise. */
	private static @Nullable BoundingBox house(MinecraftServer server, Member m) {
		HouseOrders.Order o = HouseOrders.get(server, m.order());
		return o == null || !o.owner.equals(m.owner()) || o.stage != HouseOrders.HANDED || !HouseOrders.guild(o) ? null
			: BoundingBox.fromCorners(o.min, o.max);
	}

	/**
	 * From {@link Adventurers}' round: at night a member goes up to a free bed of their tavern and sleeps there, and gets up
	 * in the morning. True while that's what they're doing (the table waits).
	 */
	static boolean bedtime(ServerLevel level, Villager v) {
		Member m = v.getAttached(MEMBER);
		if (m == null) {
			return false;
		}
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		if (t < NIGHT_FROM || t >= NIGHT_TO) {
			// (morning: up, whoever put them to bed; the infirmary's hurt never come here, TavernRooms keeps them)
			ABED.remove(v.getUUID());
			if (v.isSleeping()) {
				v.stopSleeping();
			}
			return false;
		}
		if (v.isSleeping()) {
			return true;
		}
		BoundingBox house = house(level.getServer(), m);
		BlockPos bed = house == null ? null : bed(level, m.order(), house, v);
		if (bed == null) {
			// (no bed free: they sit up with the company)
			return false;
		}
		GroundSeats.standUp(v);
		if (v.position().distanceToSqr(Vec3.atCenterOf(bed)) > 2.5 * 2.5) {
			if (v.getNavigation().isDone()) {
				v.getNavigation().moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, 0.5);
			}
			return true;
		}
		v.startSleeping(bed);
		ABED.add(v.getUUID());
		return true;
	}

	/** The nearest free bed in {@code house}; null if there's none. */
	private static @Nullable BlockPos bed(ServerLevel level, String order, BoundingBox house, Villager v) {
		long now = level.getGameTime();
		Beds known = BEDS.get(order);
		if (known == null || now - known.looked() > BEDS_EVERY) {
			List<BlockPos> heads = new ArrayList<>();
			if (Loaded.made(level, house.minX(), house.minZ(), house.maxX(), house.maxZ())) {
				for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
					BlockState s = level.getBlockState(p);
					if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) {
						heads.add(p.immutable());
					}
				}
			}
			known = new Beds(List.copyOf(heads), now);
			BEDS.put(order, known);
		}
		BlockPos best = null;
		for (BlockPos p : known.heads()) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof BedBlock && !s.getValue(BedBlock.OCCUPIED) && (best == null || p.distSqr(v.blockPosition()) < best.distSqr(v.blockPosition()))) {
				best = p;
			}
		}
		return best;
	}

	// ---- levels and paths --------------------------------------------------------------------------------------------

	/** Member {@code v} won a fight: a level when they've won enough (and aren't past their guild master by more than a little). */
	static void won(ServerLevel level, Villager v) {
		Member m = v.getAttached(MEMBER);
		ServerPlayer owner = m == null ? null : level.getServer().getPlayerList().getPlayer(m.owner());
		int lv = AdventurerClasses.level(v);
		int wins = v.getAttachedOrElse(WON, 0) + 1;
		int need = WINS + lv / WINS_LEVELS;
		if (wins < need || owner == null || lv >= Stats.characterLevel(Skills.of(owner)) + AdventurerClasses.OVER) {
			// (held till their guild master is about, or has caught up)
			v.setAttached(WON, Math.min(wins, need));
			return;
		}
		v.setAttached(WON, 0);
		v.setAttached(AdventurerClasses.LEVEL, lv + 1);
		String took = branch(v);
		AdventurerClasses.restat(v);
		note(v);
		Fx.ring(level, v.position(), 1.0F, 0xFFD966);
		level.playSound(null, v.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.6F, 1.2F);
		Component words = took == null ? Component.translatable("adventurer.jaymoskingdoms.member.level." + level.getRandom().nextInt(3), lv + 1)
			: Component.translatable("adventurer.jaymoskingdoms.member.branch", Component.translatable(ClassTrees.node(took).nameKey()));
		Speech.say(level, v, words, Speech.GOLD, 16.0);
	}

	/**
	 * The first crossroads of {@code v}'s class's tree their level reaches that they haven't chosen at: they take one way
	 * (their own pick, the same each time for them). The node's key, or null if there's none to take.
	 */
	static @Nullable String branch(Villager v) {
		PlayerClass cls = AdventurerClasses.of(v);
		if (cls == null) {
			return null;
		}
		int lv = AdventurerClasses.level(v);
		List<String> have = new ArrayList<>(branches(v));
		Set<String> seen = new HashSet<>();
		for (ClassTrees.Node n : ClassTrees.tree(cls)) {
			if (n.forks().isEmpty() || n.minLevel() > lv) {
				continue;
			}
			List<String> ways = new ArrayList<>();
			for (String k : n.forks()) {
				ClassTrees.Node other = ClassTrees.node(k);
				if (other != null && other.of(cls)) {
					ways.add(k);
				}
			}
			ways.add(n.key());
			Collections.sort(ways);
			String crossroads = String.join("|", ways);
			if (!seen.add(crossroads) || ways.stream().anyMatch(have::contains)) {
				continue;
			}
			String pick = ways.get(Math.floorMod((v.getUUID() + crossroads).hashCode(), ways.size()));
			have.add(pick);
			v.setAttached(BRANCHES, List.copyOf(have));
			return pick;
		}
		return null;
	}

	/** {@code card} (their greeting card), with the ways they've taken after it. */
	static Component card(Villager v, Component card) {
		List<String> have = branches(v);
		if (have.isEmpty()) {
			return card;
		}
		MutableComponent ways = Component.empty();
		for (int i = 0; i < have.size(); i++) {
			ClassTrees.Node n = ClassTrees.node(have.get(i));
			if (i > 0) {
				ways.append(", ");
			}
			ways.append(n == null ? Component.literal(have.get(i)) : Component.translatable(n.nameKey()));
		}
		return Component.translatable("adventurer.jaymoskingdoms.member.card", card, ways);
	}
}
