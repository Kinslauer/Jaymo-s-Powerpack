package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Your gear, in someone else's hands. Andy (2026-12-17): "When one does trigger a spawn it should be someone from a nearby
 * speakeasy or bandit camp and you should be able to run into them later with peices of your gear they stole", with his
 * picks (db picks/andy, the battlefield looters page) and his note on g1: "any humanoid who downs you will loot you now, or
 * take your body like diggers if they have use".
 * <ul>
 * <li><b>The mark</b> ({@link #TAKEN}, g4): whatever a looter ({@link Looters}), a mugger ({@link Muggings}), a camp that
 * took you captive ({@link Captors}) or a goblin who grabbed it mid-fight ({@link Scavengers}) takes from a player carries
 * whose it was, who took it and the day. Its owner's tooltip reads that it's theirs; back in its owner's own pack the mark
 * comes off ({@link #ownBack}). Marked and unmarked things don't stack together.</li>
 * <li><b>Who took it</b> ({@link #keep}, g2, g3): up to {@link #MOST} of the best pieces ({@link #worth}). He puts on what
 * fits him (your sword in his hand, your helmet on his head) and keeps the rest in his pockets ({@link NpcPockets}, kept
 * through their daily roll). He drops it all when he dies, and a search of him finds what's in his pockets.</li>
 * <li><b>The glint</b> (g4): its owner sees a quiet glint on anyone within {@link #GLINT_RANGE} who carries something of
 * theirs (only they see it).</li>
 * <li><b>He knows your face</b> ({@link #faces}, g6): one who took from you bolts when you come near, and fights if you
 * corner him or his own are with him.</li>
 * <li><b>Over time</b> ({@link #sacks}, g5): what he wears he keeps for good. After {@link #SACK_DAYS} days at home, what's
 * in his pockets goes to his camp's loot pile ({@link CampLoot#lockAway}), or a speakeasy's crook sells it to his den's
 * fence ({@link #FENCED}), who sells it on: you can buy it back.</li>
 * <li><b>Evidence</b> (g7): a guard who finds it on someone, living or dead ({@link GuardSearches}), or takes in a looter
 * handed over ({@link Looters}), keeps it ({@link #confiscate}).</li>
 * </ul>
 */
public final class TakenGear {
	/** The most a robber takes from a player at once (g2). */
	static final int MOST = 3;
	/** The owner sees the glint this far off (blocks), this often (ticks). */
	static final double GLINT_RANGE = 16.0;
	static final int GLINT_EVERY = 40;
	/** A robber knows you this far off (blocks) if he can see you; this near, you've cornered him; this many of his own near him and he stands. */
	static final double KNOW_RANGE = 14.0, CORNERED = 3.0, MATES_RANGE = 16.0;
	static final int MATES = 2, FACES_EVERY = 10;
	/** He runs this far (blocks) at this pace, and doesn't look round again for this long (ticks). */
	static final int FLEE_BLOCKS = 16, FLEE_TICKS = 60;
	static final double FLEE_PACE = 1.35;
	/** After this many days at home (g5) what's in his pockets goes to his camp's pile or his den's fence; he's at home this near it (blocks). */
	static final int SACK_DAYS = 3;
	static final long DAY_TICKS = 24000L;
	static final double HOME_REACH = 48.0;
	static final int SACK_EVERY = 200, OWN_EVERY = 20;
	/** A fence's price for one of these, in emeralds: so many and one more for so much of its {@link #worth}, up to this. */
	static final int FENCE_LEAST = 3, FENCE_PER_WORTH = 6, FENCE_MOST = 40;

	/** Whose it was (their UUID and name), who took it (a camp's or den's name, or ""), and the day. */
	public record Taken(UUID owner, String name, String by, long day) {
		public static final Codec<Taken> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Taken::owner),
			Codec.STRING.optionalFieldOf("name", "").forGetter(Taken::name),
			Codec.STRING.optionalFieldOf("by", "").forGetter(Taken::by),
			Codec.LONG.optionalFieldOf("day", 0L).forGetter(Taken::day)
		).apply(i, Taken::new));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Taken> STREAM_CODEC = StreamCodec.composite(
			UUIDUtil.STREAM_CODEC, Taken::owner, ByteBufCodecs.STRING_UTF8, Taken::name, ByteBufCodecs.STRING_UTF8, Taken::by,
			ByteBufCodecs.VAR_LONG, Taken::day, Taken::new);
	}

	/** Where a robber lives: a camp ({@code den} false: the camp's faction id) or a realm's speakeasy ({@code den} true: the realm's id). */
	public record Home(int id, boolean den) {
		static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("id").forGetter(Home::id),
			Codec.BOOL.optionalFieldOf("den", false).forGetter(Home::den)
		).apply(i, Home::new));
	}

	public static DataComponentType<Taken> TAKEN;
	/** On a robber: the players he took from (he knows their faces). Saved. */
	static final AttachmentType<List<UUID>> KNOWS = AttachmentRegistry.create(JaymosKingdoms.id("taken_gear_knows"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()));
	/** On a robber: when what's in his pockets was taken (game time). Saved. */
	static final AttachmentType<Long> SACK_SINCE = AttachmentRegistry.create(JaymosKingdoms.id("taken_gear_since"),
		builder -> builder.persistent(Codec.LONG));
	/** On a robber: where he lives. Saved. */
	static final AttachmentType<Home> HOME = AttachmentRegistry.create(JaymosKingdoms.id("taken_gear_home"), builder -> builder.persistent(Home.CODEC));
	/** On the overworld: a realm's id → what its den's fence has to sell of what its crooks brought in. Saved. */
	static final AttachmentType<Map<String, List<ItemStack>>> FENCED = AttachmentRegistry.create(JaymosKingdoms.id("taken_gear_fenced"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, ItemStack.CODEC.listOf())));

	/** Robbers in the world now (loaded, with {@link #KNOWS}). */
	private static final Set<Mob> CARRIERS = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	/** A fleeing robber → till when (game time) he runs before looking round again. */
	private static final Map<Mob, Long> FLEEING = new java.util.IdentityHashMap<>();

	private TakenGear() {
	}

	static void register() {
		TAKEN = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("taken"),
			DataComponentType.<Taken>builder().persistent(Taken.CODEC).networkSynchronized(Taken.STREAM_CODEC).build());
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.hasAttached(KNOWS)) {
				CARRIERS.add(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				CARRIERS.remove(mob);
				FLEEING.remove(mob);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CARRIERS.clear();
			FLEEING.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(TakenGear::tick);
	}

	// ---- the mark ---------------------------------------------------------------------------------------------------------

	/** What a robber makes of a thing: nothing for what isn't worth his while; gear first, then what's rare, enchanted or worth coin. */
	static int worth(ItemStack stack) {
		if (stack.isEmpty()) {
			return 0;
		}
		int w = Math.round(Lockpicking.worth(List.of(stack)) * 10.0F);
		if (Captors.slotFor(stack) != null) {
			w += 20 + stack.getMaxDamage() / 25;
		} else if (stack.isDamageableItem()) {
			w += 5 + stack.getMaxDamage() / 50;
		}
		return Math.max(0, w);
	}

	/** Marks {@code stack} as taken from {@code owner} (called {@code name}) by {@code by}. */
	public static void mark(ServerLevel level, ItemStack stack, UUID owner, String name, String by) {
		if (TAKEN != null && !stack.isEmpty()) {
			stack.set(TAKEN, new Taken(owner, name, by, level.getGameTime() / DAY_TICKS));
		}
	}

	/** Whose {@code stack} was before it was taken, or null. */
	static @Nullable UUID owner(ItemStack stack) {
		Taken t = TAKEN == null || stack.isEmpty() ? null : stack.get(TAKEN);
		return t == null ? null : t.owner();
	}

	static boolean marked(ItemStack stack) {
		return owner(stack) != null;
	}

	/** {@code stack} was taken from {@code player}: it's theirs, and taking it back is no theft. */
	static boolean theirs(ItemStack stack, net.minecraft.world.entity.player.Player player) {
		return player.getUUID().equals(owner(stack));
	}

	/** The name a robber's home goes by ("" for none). */
	public static String byName(MinecraftServer server, @Nullable Home home) {
		if (home == null) {
			return "";
		}
		Faction f = Factions.get(server, home.id());
		return f == null ? "" : f.name();
	}

	/** The name {@code robber}'s people go by: his home's, else his camp's or settlement's, else "". */
	public static String byName(MinecraftServer server, Mob robber) {
		Home home = robber.getAttached(HOME);
		if (home != null) {
			return byName(server, home);
		}
		if (robber instanceof Worker w && w.factionId() >= 0 && Factions.get(server, w.factionId()) instanceof Faction f) {
			return f.name();
		}
		return "";
	}

	// ---- taking ------------------------------------------------------------------------------------------------------------

	/** {@code player} carries something a robber would take. */
	static boolean hasWorth(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (worth(inventory.getItem(i)) > 0) {
				return true;
			}
		}
		return false;
	}

	/** Up to {@code most} of the best things off {@code player} (their pack, armour and off hand), taken out of it. */
	public static List<ItemStack> takeFrom(ServerPlayer player, int most) {
		Inventory inventory = player.getInventory();
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (worth(inventory.getItem(i)) > 0) {
				slots.add(i);
			}
		}
		slots.sort((a, b) -> Integer.compare(worth(inventory.getItem(b)), worth(inventory.getItem(a))));
		List<ItemStack> taken = new ArrayList<>();
		for (int i = 0; i < slots.size() && taken.size() < most; i++) {
			int slot = slots.get(i);
			taken.add(inventory.getItem(slot).copy());
			inventory.setItem(slot, ItemStack.EMPTY);
		}
		if (!taken.isEmpty()) {
			inventory.setChanged();
		}
		return taken;
	}

	/**
	 * {@code robber} keeps what he took from {@code owner} (called {@code name}): marked, what fits him put on (g3), the rest in
	 * his pockets; he knows their face now.
	 */
	public static void keep(ServerLevel level, Mob robber, List<ItemStack> taken, UUID owner, String name) {
		if (taken.isEmpty()) {
			return;
		}
		String by = byName(level.getServer(), robber);
		boolean pocketed = false;
		for (ItemStack stack : taken) {
			if (stack.isEmpty()) {
				continue;
			}
			if (!marked(stack)) {
				mark(level, stack, owner, name, by);
			}
			if (wear(robber, stack)) {
				continue;
			}
			if (NpcPockets.has(robber) && NpcPockets.stash(level, robber, stack)) {
				pocketed = true;
				continue;
			}
			// nowhere to put it: it falls at his feet
			ItemEntity drop = new ItemEntity(level, robber.getX(), robber.getY() + 0.5, robber.getZ(), stack);
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
		}
		if (pocketed && !robber.hasAttached(SACK_SINCE)) {
			robber.setAttached(SACK_SINCE, level.getGameTime());
		}
		knows(robber, owner);
	}

	/** {@code robber} knows {@code owner}'s face from now on. */
	public static void knows(Mob robber, UUID owner) {
		List<UUID> known = new ArrayList<>(robber.getAttachedOrElse(KNOWS, List.of()));
		if (!known.contains(owner)) {
			known.add(owner);
			robber.setAttached(KNOWS, List.copyOf(known));
		}
		CARRIERS.add(robber);
	}

	/** Puts {@code stack} on {@code robber} if it's gear that fits him and better than what he has there; false if not. */
	private static boolean wear(Mob robber, ItemStack stack) {
		EquipmentSlot slot = Captors.slotFor(stack);
		if (slot == null) {
			return false;
		}
		ItemStack now = robber.getItemBySlot(slot);
		if (!now.isEmpty() && (marked(now) || worth(now) >= worth(stack))) {
			return false;
		}
		robber.setItemSlot(slot, stack);
		robber.setGuaranteedDrop(slot);
		return true;
	}

	/** Takes off {@code mob} (worn, held and pocketed) everything taken from a player: the guard keeps it (g7). What was taken. */
	static List<ItemStack> confiscate(ServerLevel level, Mob mob) {
		List<ItemStack> out = new ArrayList<>();
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack worn = mob.getItemBySlot(slot);
			if (marked(worn)) {
				out.add(worn.copy());
				mob.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		if (NpcPockets.has(mob)) {
			List<ItemStack> pockets = NpcPockets.pockets(level, mob);
			for (int i = 0; i < pockets.size(); i++) {
				if (marked(pockets.get(i))) {
					out.add(pockets.get(i).copy());
					NpcPockets.set(mob, i, ItemStack.EMPTY);
				}
			}
		}
		return out;
	}

	// ---- every tick --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % OWN_EVERY == 3) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				ownBack(player);
			}
		}
		if (CARRIERS.isEmpty()) {
			return;
		}
		CARRIERS.removeIf(m -> !m.isAlive() || m.isRemoved());
		if (t % FACES_EVERY == 5) {
			faces(server);
		}
		if (t % GLINT_EVERY == 11) {
			glints(server);
		}
		if (t % SACK_EVERY == 17) {
			sacks(server);
		}
	}

	/** Back in its owner's own pack, a thing is just theirs again. */
	private static void ownBack(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (theirs(stack, player)) {
				stack.remove(TAKEN);
			}
		}
	}

	/** The players {@code mob} took from who are in the world, on its level. */
	private static List<ServerPlayer> owners(MinecraftServer server, Mob mob) {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : mob.getAttachedOrElse(KNOWS, List.of())) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null && p.level() == mob.level() && !p.isSpectator()) {
				out.add(p);
			}
		}
		return out;
	}

	/** (g6) A robber who sees someone he took from bolts; cornered, or with his own about him, he fights. */
	private static void faces(MinecraftServer server) {
		for (Mob mob : new ArrayList<>(CARRIERS)) {
			if (!(mob.level() instanceof ServerLevel level) || !(mob instanceof PathfinderMob runner) || Downed.isDowned(mob) || Arrests.held(mob)
				|| Looters.busy(mob) || Muggings.busy(mob) || mob.hasAttached(Captives.CAPTIVE)) {
				continue;
			}
			long now = level.getGameTime();
			for (ServerPlayer player : owners(server, mob)) {
				if (player.isCreative() || PowersCompat.downedState(player) > 0 || player.distanceTo(mob) > KNOW_RANGE || !mob.hasLineOfSight(player)) {
					continue;
				}
				if (mob.getTarget() == player) {
					break;
				}
				if (player.distanceTo(mob) <= CORNERED || mates(level, mob) >= MATES) {
					mob.setTarget(player);
					FLEEING.remove(mob);
					break;
				}
				if (FLEEING.getOrDefault(mob, 0L) > now) {
					break;
				}
				Vec3 away = LandRandomPos.getPosAway(runner, FLEE_BLOCKS, 7, player.position());
				if (away != null) {
					runner.getNavigation().moveTo(away.x, away.y, away.z, FLEE_PACE);
					FLEEING.put(mob, now + FLEE_TICKS);
				}
				break;
			}
		}
	}

	/** Others of {@code mob}'s own camp or settlement close about him. */
	private static int mates(ServerLevel level, Mob mob) {
		if (!(mob instanceof Worker w) || w.factionId() < 0) {
			return 0;
		}
		int id = w.factionId();
		return level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(MATES_RANGE),
			m -> m != mob && m.isAlive() && !Downed.isDowned(m) && m instanceof Worker o && o.factionId() == id).size();
	}

	/** (g4) A quiet glint, for its owner's eyes only, on anyone near them carrying something of theirs. */
	private static void glints(MinecraftServer server) {
		for (Mob mob : CARRIERS) {
			if (!(mob.level() instanceof ServerLevel level)) {
				continue;
			}
			for (ServerPlayer player : owners(server, mob)) {
				if (player.distanceTo(mob) > GLINT_RANGE || !carries(level, mob, player.getUUID())) {
					continue;
				}
				level.sendParticles(player, ParticleTypes.WAX_OFF, false, false, mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ(), 2,
					mob.getBbWidth() * 0.4, mob.getBbHeight() * 0.25, mob.getBbWidth() * 0.4, 0.0);
			}
		}
	}

	/** {@code mob} has something of {@code owner}'s on him (worn, held, or in his pockets). */
	static boolean carries(ServerLevel level, Mob mob, UUID owner) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (owner.equals(owner(mob.getItemBySlot(slot)))) {
				return true;
			}
		}
		for (ItemStack s : mob.getAttachedOrElse(NpcPockets.POCKETS, List.<ItemStack>of())) {
			if (owner.equals(owner(s))) {
				return true;
			}
		}
		return false;
	}

	/** (g5) After {@link #SACK_DAYS} days at home, what's in his pockets goes to his camp's pile or his den's fence. */
	private static void sacks(MinecraftServer server) {
		for (Mob mob : new ArrayList<>(CARRIERS)) {
			Long since = mob.getAttached(SACK_SINCE);
			Home home = mob.getAttached(HOME);
			if (since == null || home == null || !(mob.level() instanceof ServerLevel level) || level != Factions.level(server)
				|| level.getGameTime() - since < SACK_DAYS * DAY_TICKS || Looters.busy(mob) || Downed.isDowned(mob) || Arrests.held(mob)) {
				continue;
			}
			BlockPos at = homeSpot(server, home);
			if (at == null || mob.blockPosition().distSqr(at) > HOME_REACH * HOME_REACH) {
				continue;
			}
			List<ItemStack> goods = new ArrayList<>();
			List<ItemStack> pockets = NpcPockets.pockets(level, mob);
			for (int i = 0; i < pockets.size(); i++) {
				if (marked(pockets.get(i))) {
					goods.add(pockets.get(i).copy());
					NpcPockets.set(mob, i, ItemStack.EMPTY);
				}
			}
			mob.removeAttached(SACK_SINCE);
			if (goods.isEmpty()) {
				continue;
			}
			if (home.den()) {
				fence(server, home.id(), goods);
				continue;
			}
			Faction camp = Factions.get(server, home.id());
			if (camp == null || camp.fallen()) {
				continue;
			}
			List<ItemStack> left = CampLoot.lockAway(level, camp, CampLoot.chief(level, camp), goods);
			Captors.bury(level, camp.seat(), left, level.getRandom());
		}
	}

	/** Where {@code home} is: the camp's middle, or a spot in the den; null if it's gone. */
	static @Nullable BlockPos homeSpot(MinecraftServer server, Home home) {
		if (home.den()) {
			Underworld.Den d = Underworld.den(server, home.id());
			return d != null && d.has() && d.built() ? BlockPos.containing(Speakeasy.fenceSpot(d.hatch())) : null;
		}
		Faction f = Factions.get(server, home.id());
		Camps.CampData data = f == null || f.fallen() ? null : Camps.data(server, home.id());
		return data == null ? null : data.center();
	}

	// ---- the fence ---------------------------------------------------------------------------------------------------------

	/** {@code goods} go to realm {@code realm}'s den's fence, to be sold on. */
	static void fence(MinecraftServer server, int realm, List<ItemStack> goods) {
		ServerLevel level = Factions.level(server);
		Map<String, List<ItemStack>> all = new HashMap<>(level.getAttachedOrElse(FENCED, Map.of()));
		List<ItemStack> list = new ArrayList<>(all.getOrDefault(Integer.toString(realm), List.of()));
		for (ItemStack s : goods) {
			list.add(s.copy());
		}
		all.put(Integer.toString(realm), List.copyOf(list));
		level.setAttached(FENCED, Map.copyOf(all));
	}

	/** (From {@link Underworld}'s fence laying out his stock) what his crooks brought in, one offer each. */
	static void fenceOffers(MinecraftServer server, int realm, MerchantOffers offers) {
		for (ItemStack s : Factions.level(server).getAttachedOrElse(FENCED, Map.<String, List<ItemStack>>of()).getOrDefault(Integer.toString(realm), List.of())) {
			int price = Math.min(FENCE_MOST, FENCE_LEAST + worth(s) / FENCE_PER_WORTH);
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, price), s.copy(), 1, 1, 0.0F));
		}
	}

	/** (From {@link Underworld#traded}) one of them was bought: off his list. */
	static void sold(MinecraftServer server, int realm, ItemStack bought) {
		if (!marked(bought)) {
			return;
		}
		ServerLevel level = Factions.level(server);
		Map<String, List<ItemStack>> all = new HashMap<>(level.getAttachedOrElse(FENCED, Map.of()));
		List<ItemStack> list = new ArrayList<>(all.getOrDefault(Integer.toString(realm), List.of()));
		for (int i = 0; i < list.size(); i++) {
			if (ItemStack.isSameItemSameComponents(list.get(i), bought)) {
				list.remove(i);
				break;
			}
		}
		if (list.isEmpty()) {
			all.remove(Integer.toString(realm));
		} else {
			all.put(Integer.toString(realm), List.copyOf(list));
		}
		level.setAttached(FENCED, Map.copyOf(all));
	}

	/** The players {@code stacks} were taken from. */
	static Set<UUID> ownersOf(List<ItemStack> stacks) {
		Set<UUID> out = new HashSet<>();
		for (ItemStack s : stacks) {
			UUID o = owner(s);
			if (o != null) {
				out.add(o);
			}
		}
		return out;
	}
}
