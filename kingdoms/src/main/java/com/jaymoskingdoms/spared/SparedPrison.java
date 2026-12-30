package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SparedPeople;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The prison of the {@link Spared} (Andy's pick, 2026-12-29: it hangs on the edge of the Guttering, Jaymo's Powers' place between worlds). Its
 * gate stands in the north of the east's land with nothing behind it. Beaten down by the east's watch you wake inside, and so does
 * whoever walks through: everything you carry's been taken, your gift is quiet, and there's a door with a lock.
 * <p>
 * A last shot hidden on you breaks the lock (and the old one in the next cell has another). Then there's the watch, a store with your things
 * in it, others to let out, and four stones that hold the gate. With all four broken it goes, and takes a piece of the country with it
 * ({@link SparedPiece}); there's no prison after that. Or sit it out, and they put you back outside.
 */
public final class SparedPrison {
	// ---- tuning ----
	/** Sat out, it takes this long; the old one won't be asked for anything sooner than this (ticks). */
	private static final int SERVED = 12000, BORED = 1200;
	/** How near the lock a shot has to land, and how far off the place anybody can get before they're fetched (blocks). */
	private static final double LOCK = 3.0, FAR = 75.0;
	/** What the watch have and do. */
	private static final double WATCH = 24.0, WARDEN = 44.0;
	private static final float BLOW = 4.0F, HARDER = 6.0F;
	/** The gate goes this long after the last stone (ticks). */
	private static final int GOES = 80;
	/** How long the land has to be ready, least and most (ticks). */
	private static final int WAITS = 40, GIVES_UP = 1200;

	/** Jaymo's Powers' Guttering, and the middle of the prison, well north of anywhere anybody's put out to. */
	static final ResourceKey<Level> THERE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "guttering"));
	static final BlockPos MIDDLE = new BlockPos(8, 92, -6136);
	/** How far out it goes. */
	static final int ROUND = 30;
	/** The cells, from the west: how many, how far apart, and where their fronts are; the ones players are put in, and the others'. */
	static final int CELLS = 5, APART = 6, FRONT = 8;
	private static final int[] YOURS = {1, 3};
	private static final String[] OTHERS = {"ice", "", "old", "", "stone"};
	/** The gate, the stones that hold it, and the barrel with what's been taken. */
	static final int GATE = -18;
	static final BlockPos[] STONES = {new BlockPos(-8, 1, GATE + 3), new BlockPos(8, 1, GATE + 3), new BlockPos(-8, 1, GATE - 3), new BlockPos(8, 1, GATE - 3)};
	static final BlockPos STORE = new BlockPos(22, 1, 0);
	private static final int STORE_X = 17;

	private static final AttachmentType<CompoundTag> HELD = AttachmentRegistry.create(JaymosKingdoms.id("spared_prisoner"), b -> b.persistent(CompoundTag.CODEC).copyOnDeath());
	private static final AttachmentType<List<ItemStack>> THINGS = AttachmentRegistry.create(JaymosKingdoms.id("spared_taken"),
		b -> b.persistent(ItemStack.OPTIONAL_CODEC.listOf()).copyOnDeath());
	private static final TicketType KEEP = new TicketType(100L, TicketType.FLAG_LOADING);
	private static final Identifier FIRST = JaymosKingdoms.id("spared_prison");
	private static final String OUT = "prison_out";

	/** Somebody on their way there, or back. */
	private record Move(boolean in, String how, int began) {
	}

	private static final Map<UUID, Move> MOVES = new HashMap<>();
	private static final Map<String, PathfinderMob> ABOUT = new HashMap<>();
	/** Those of the others whose doors have been opened. */
	private static final Set<String> FREED = new HashSet<>();
	private static final List<Entity> STALE = new ArrayList<>();
	/** Players dragged back who may be lying down still. */
	private static final Set<UUID> LIES = new HashSet<>();
	private static @Nullable SparedSketch drawn;
	private static boolean built;
	private static int goes = -1;

	private SparedPrison() {
	}

	static void register() {
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(FIRST, (entity, source, amount) -> !(entity instanceof ServerPlayer player) || !turned(player, source));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer) || !MOVES.containsKey(entity.getUUID()));
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> level.dimension() != THERE || player.isCreative() || !player.hasAttached(HELD) || stone(pos) >= 0);
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (level instanceof ServerLevel there && there.dimension() == THERE && stone(pos) >= 0) {
				broke(there, stone(pos));
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> player instanceof ServerPlayer who && level.dimension() == THERE && who.hasAttached(HELD) && use(who, hit.getBlockPos())
			? InteractionResult.SUCCESS : InteractionResult.PASS);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (level.dimension() == THERE && SparedPeople.is(entity)) {
				STALE.add(entity);
			}
		});
	}

	static void clear() {
		MOVES.clear();
		ABOUT.clear();
		FREED.clear();
		STALE.clear();
		LIES.clear();
		built = false;
		goes = -1;
		SparedPiece.clear();
	}

	/** Whether there's a prison to be put in. */
	static boolean stands(ServerLevel spared) {
		return !SparedEnd.open(spared) && !SparedPiece.gone(spared) && spared.getServer().getLevel(THERE) != null;
	}

	// ---------------------------------------------------------------- what it is

	/** All of it, from its middle: the rock it hangs on, the cells, the store and the gate. */
	static synchronized SparedSketch sketch() {
		if (drawn != null) {
			return drawn;
		}
		SparedSketch to = new SparedSketch();
		for (int i = 1; i <= 12; i++) {
			to.disc(i % 3 - 1, -i, i % 2, ROUND - 1.0 - i * i * 0.18, i % 4 == 0 ? "blackstone" : "deepslate");
		}
		to.disc(0, 0, 0, ROUND, "blackstone").disc(0, 0, 0, ROUND - 3.0, "polished_blackstone_bricks").disc(0, 0, -4, 6.0, "chiseled_polished_blackstone").disc(0, 0, -4, 5.0, "polished_blackstone");
		for (int i = 0; i < 40; i++) {
			// (what's left of a wall round the edge)
			double a = i * Math.PI / 20.0;
			int x = (int) Math.round(Math.cos(a) * (ROUND - 1.5)), z = (int) Math.round(Math.sin(a) * (ROUND - 1.5));
			if (i % 5 != 0) {
				to.fill(x, 1, z, x, 1 + i % 3, z, "polished_blackstone_brick_wall");
			}
		}
		// the cells
		int west = cell(0) - 3, east = cell(CELLS - 1) + 3;
		to.fill(west, 0, FRONT, east, 0, FRONT + 6, "polished_blackstone").fill(west, 1, FRONT, east, 5, FRONT + 6, "polished_blackstone_bricks");
		for (int i = 0; i < CELLS; i++) {
			int x = cell(i);
			to.fill(x - 2, 1, FRONT + 1, x + 2, 4, FRONT + 5, "air").fill(x - 2, 1, FRONT, x + 2, 3, FRONT, "iron_bars");
			to.fill(x, 3, FRONT, x, 3, FRONT, "polished_blackstone_bricks");
			to.put(x, 1, FRONT, "iron_door[facing=north,half=lower]").put(x, 2, FRONT, "iron_door[facing=north,half=upper]");
			to.fill(x - 2, 1, FRONT + 5, x - 1, 1, FRONT + 5, "polished_blackstone_slab").put(x + 2, 4, FRONT + 5, "soul_lantern[hanging=true]");
			if (i > 0) {
				// (a brick that's come out, and a loose one under it)
				to.put(x - 3, 2, FRONT + 3, "air").put(x - 3, 1, FRONT + 3, "cracked_polished_blackstone_bricks");
			}
		}
		// where they put what they've taken
		to.fill(STORE_X, 1, -3, STORE_X + 6, 4, 3, "polished_blackstone_bricks").fill(STORE_X + 1, 1, -2, STORE_X + 5, 3, 2, "air").fill(STORE_X, 1, 0, STORE_X, 2, 0, "air");
		to.put(STORE.getX(), 1, 0, "barrel[facing=west]").put(STORE.getX(), 1, 1, "barrel[facing=up]").put(STORE.getX(), 2, 1, "barrel[facing=west]").put(STORE.getX(), 3, -2, "soul_lantern[hanging=true]");
		// the gate, from its other side
		to.fill(-4, 1, GATE, 4, 9, GATE, "polished_blackstone_bricks").fill(-2, 1, GATE, 2, 7, GATE, "black_stained_glass");
		to.fill(-5, 1, GATE - 1, -4, 10, GATE + 1, "polished_blackstone").fill(4, 1, GATE - 1, 5, 10, GATE + 1, "polished_blackstone").fill(-5, 10, GATE - 1, 5, 11, GATE + 1, "chiseled_polished_blackstone");
		for (BlockPos stone : STONES) {
			int s = stone.getX() < 0 ? -1 : 1, n = stone.getZ() < GATE ? -1 : 1;
			to.put(stone.getX(), 0, stone.getZ(), "crying_obsidian").put(stone.getX(), 1, stone.getZ(), "chiseled_polished_blackstone");
			for (int i = 0; i < 2; i++) {
				to.fill(stone.getX() - s * (i + 1), 2 + i * 3, stone.getZ() - n * i, stone.getX() - s * (i + 1), 4 + i * 3, stone.getZ() - n * i, "iron_chain[axis=y]");
			}
		}
		for (int s : new int[] {-1, 1}) {
			to.fill(s * 6, 1, 2, s * 6, 3, 2, "polished_blackstone_wall").put(s * 6, 4, 2, "soul_lantern").fill(s * 12, 1, -10, s * 12, 3, -10, "polished_blackstone_wall").put(s * 12, 4, -10, "soul_lantern");
		}
		return drawn = to.done();
	}

	/** The middle of the {@code i}th cell, west to east. */
	static int cell(int i) {
		return (i - CELLS / 2) * APART;
	}

	private static BlockPos at(int x, int y, int z) {
		return MIDDLE.offset(x, y, z);
	}

	/** Which of the stones {@code pos} is, or -1. */
	private static int stone(BlockPos pos) {
		for (int i = 0; i < STONES.length; i++) {
			if (MIDDLE.offset(STONES[i]).equals(pos)) {
				return i;
			}
		}
		return -1;
	}

	/** All of it's put up afresh, with everybody in their place. */
	private static void build(ServerLevel there) {
		Map<BlockPos, BlockState> all = sketch().all();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = -ROUND - 3; x <= ROUND + 3; x++) {
			for (int z = -ROUND - 3; z <= ROUND + 3; z++) {
				for (int y = 1; y <= 18; y++) {
					if (!all.containsKey(new BlockPos(x, y, z)) && !there.getBlockState(pos.setWithOffset(MIDDLE, x, y, z)).isAir()) {
						there.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		all.forEach((at, state) -> {
			BlockPos to = MIDDLE.offset(at);
			if (there.getBlockState(to) != state) {
				there.setBlock(to, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		});
		// (bars and walls join up once their neighbours are there)
		all.forEach((at, state) -> {
			if (state.is(Blocks.IRON_BARS) || state.is(net.minecraft.tags.BlockTags.WALLS)) {
				BlockPos to = MIDDLE.offset(at);
				there.setBlock(to, Block.updateFromNeighbourShapes(state, there, to), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		});
		built = true;
		goes = -1;
		FREED.clear();
		home();
		people(there);
	}

	private static void door(ServerLevel there, int cell, boolean open) {
		for (int y = 1; y <= 2; y++) {
			BlockPos pos = at(cell(cell), y, FRONT);
			BlockState state = there.getBlockState(pos);
			if (state.is(Blocks.IRON_DOOR)) {
				there.setBlock(pos, state.setValue(DoorBlock.OPEN, open), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		there.playSound(null, at(cell(cell), 1, FRONT), open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.8F);
	}

	// ---------------------------------------------------------------- the others there

	private static void home() {
		ABOUT.values().forEach(Entity::discard);
		ABOUT.clear();
	}

	/** Whoever ought to be there and isn't. */
	private static void people(ServerLevel there) {
		put(there, "watch_0", at(0, 1, 2), WATCH, Items.IRON_SWORD);
		put(there, "watch_1", at(-10, 1, -4), WATCH, Items.IRON_SWORD);
		put(there, "watch_2", at(10, 1, -4), WATCH, Items.IRON_SWORD);
		put(there, "warden", at(0, 1, -11), WARDEN, Items.IRON_AXE);
		for (int i = 0; i < CELLS; i++) {
			if (!OTHERS[i].isEmpty() && !FREED.contains(OTHERS[i])) {
				put(there, OTHERS[i], at(cell(i), 1, FRONT + 3), 30.0, null);
			}
		}
	}

	private static void put(ServerLevel there, String id, BlockPos at, double health, @Nullable Item holds) {
		PathfinderMob was = ABOUT.get(id);
		if (was != null && was.isAlive() && !was.isRemoved()) {
			return;
		}
		boolean watch = watch(id);
		if (!watch && dead(there, id)) {
			return;
		}
		ServerLevel spared = Spared.level(there.getServer());
		CompoundTag kept = watch || spared == null ? new CompoundTag() : SparedBook.person(spared, freed(id));
		boolean female = kept.isEmpty() ? there.getRandom().nextBoolean() : kept.getBooleanOr("female", false);
		PathfinderMob mob = SparedPeople.spawn(there, Vec3.atBottomCenterOf(at), watch ? 0.0F : 180.0F, female, watch ? "guard_" + Math.floorMod(id.hashCode(), 2) : "west_" + Math.floorMod(id.hashCode(), 4),
			kept.getStringOr("name", ""), kept.getCompoundOrEmpty("look"));
		if (mob == null) {
			return;
		}
		AttributeInstance most = mob.getAttribute(Attributes.MAX_HEALTH);
		if (most != null) {
			most.setBaseValue(health);
			mob.setHealth(mob.getMaxHealth());
		}
		if (holds != null) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(holds));
			mob.setDropChance(EquipmentSlot.MAINHAND, 1.0F);
			mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(id.equals("warden") ? Items.IRON_CHESTPLATE : Items.CHAINMAIL_CHESTPLATE));
			mob.setDropChance(EquipmentSlot.CHEST, 0.0F);
		}
		ABOUT.put(id, mob);
		if (!watch && spared != null && kept.isEmpty()) {
			// (the same person later, in the free town)
			CompoundTag who = new CompoundTag();
			who.putString("name", mob.getName().getString());
			who.putBoolean("female", female);
			who.put("look", SparedPeople.look(mob));
			SparedBook.person(spared, freed(id), who);
		}
	}

	private static boolean watch(String id) {
		return id.startsWith("wa");
	}

	private static String freed(String id) {
		return "freed_" + id;
	}

	/** Whether one of the others there has died, whichever time it was. */
	static boolean dead(ServerLevel there, String id) {
		ServerLevel spared = Spared.level(there.getServer());
		return spared != null && SparedBook.person(spared, freed(id)).getBooleanOr("dead", false);
	}

	/** One of the others there is dead, and stays dead: there's no letting them out after that, and nobody by that name in the free town. */
	private static void died(ServerLevel there, String id) {
		FREED.remove(id);
		ServerLevel spared = Spared.level(there.getServer());
		if (spared != null) {
			CompoundTag who = SparedBook.person(spared, freed(id)).copy();
			who.putBoolean("dead", true);
			SparedBook.person(spared, freed(id), who);
		}
	}

	private static @Nullable String who(Entity e) {
		for (Map.Entry<String, PathfinderMob> one : ABOUT.entrySet()) {
			if (one.getValue() == e) {
				return one.getKey();
			}
		}
		return null;
	}

	/** Those who were let out live in the free town from then on. */
	static void posts(ServerLevel spared, List<Post> all) {
		if (!SparedPiece.gone(spared)) {
			return;
		}
		String out = SparedBook.read(spared).getStringOr(OUT, "");
		for (int i = 0; i < CELLS; i++) {
			if (!OTHERS[i].isEmpty() && out.contains(OTHERS[i])) {
				all.add(new Post(freed(OTHERS[i]), Role.WEST, Place.TOWN, i * 5 - 10, 5, 12));
			}
		}
	}

	// ---------------------------------------------------------------- put in, and out

	/** Whether {@code player}, who'd have died of that, is somewhere worse instead. */
	private static boolean turned(ServerPlayer player, DamageSource source) {
		if (source.is(DamageTypes.GENERIC_KILL)) {
			return false;
		}
		if (player.level().dimension() == THERE && player.hasAttached(HELD)) {
			caught(player.level(), player);
			return true;
		}
		if (!Spared.in(player.level())) {
			return false;
		}
		Post post = SparedFolk.post(source.getEntity());
		boolean east = source.getEntity() instanceof SparedMachine || post != null && (post.role() == Role.GUARD || post.role() == Role.CAPTAIN);
		return east && take(player, "taken");
	}

	/** {@code player} is put in it. False if there isn't one any more. */
	static boolean take(ServerPlayer player, String how) {
		if (MOVES.containsKey(player.getUUID()) || !Spared.in(player.level()) || !stands(player.level()) || player.isCreative() || player.isSpectator()) {
			return false;
		}
		player.setHealth(player.getMaxHealth() * 0.6F);
		player.clearFire();
		player.stopRiding();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 160, 0, false, false, false));
		MOVES.put(player.getUUID(), new Move(true, how, player.level().getServer().getTickCount()));
		SparedLaw.say(player, "prison." + how, ChatFormatting.GRAY);
		return true;
	}

	static void tick(MinecraftServer server) {
		ServerLevel spared = Spared.level(server), there = server.getLevel(THERE);
		if (spared == null || there == null) {
			return;
		}
		int now = server.getTickCount();
		for (Map.Entry<UUID, Move> e : List.copyOf(MOVES.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive() || moved(spared, there, player, e.getValue(), now)) {
				MOVES.remove(e.getKey());
			}
		}
		for (Entity stale : List.copyOf(STALE)) {
			if (who(stale) == null) {
				stale.discard();
			}
		}
		STALE.clear();
		if (now % 20 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(HELD) && player.level() != there && player.isAlive() && !MOVES.containsKey(player.getUUID())) {
					// (somebody's fetched them out some other way)
					lets(player);
				}
			}
		}
		List<ServerPlayer> held = there.players().stream().filter(p -> p.hasAttached(HELD)).toList();
		if (held.isEmpty()) {
			if (built) {
				home();
				built = false;
				goes = -1;
			}
			return;
		}
		held.stream().filter(p -> LIES.remove(p.getUUID())).forEach(p -> patched(there, p));
		if (goes >= 0) {
			going(spared, there, held, now);
			return;
		}
		if (SparedPiece.gone(spared)) {
			held.forEach(p -> MOVES.putIfAbsent(p.getUUID(), new Move(false, "broke", now)));
			return;
		}
		if (!built) {
			// (they were in it when the server stopped)
			if (Loaded.made(there, MIDDLE.getX() - ROUND, MIDDLE.getZ() - ROUND, MIDDLE.getX() + ROUND, MIDDLE.getZ() + ROUND)) {
				build(there);
				held.forEach(p -> lock(there, p));
			}
			return;
		}
		if (now % 5 == 0) {
			held.forEach(p -> sits(there, p, now));
			thinks(there, held);
		}
	}

	/** On with somebody on their way. Whether they're there. */
	private static boolean moved(ServerLevel spared, ServerLevel there, ServerPlayer player, Move move, int now) {
		Country land = SparedPlan.now();
		if (land == null) {
			return true;
		}
		ServerLevel to = move.in ? there : spared;
		BlockPos middle = move.in ? MIDDLE : land.at(Place.PRISON);
		int took = now - move.began, off = ROUND + 4;
		if (took % 20 == 0) {
			to.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(middle), 4);
		}
		if (took < (move.in ? WAITS : 5) || !Loaded.made(to, middle.getX() - off, middle.getZ() - off, middle.getX() + off, middle.getZ() + off)) {
			// (one who can't be put in is let be; one who's on their way out always gets there)
			return move.in && took > GIVES_UP;
		}
		if (move.in) {
			if (!built) {
				build(there);
			}
			holds(there, player);
			return true;
		}
		BlockPos ground = middle.atY(SparedFolk.ground(spared, land, Place.PRISON));
		BlockPos at = SparedFolk.top(spared, ground.getX(), ground.getZ() + (move.how.equals("broke") ? SparedPiece.WIDE + 7.0 : 7.0));
		Vec3 feet = Vec3.atBottomCenterOf(at == null ? ground.offset(0, 1, 7) : at);
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(spared, feet.x, feet.y, feet.z, Set.of(), 180.0F, 0.0F, true);
		player.resetFallDistance();
		lets(player);
		Standing how = SparedBook.of(player);
		if (move.how.equals("broke")) {
			how.wanted = true;
			how.signed = false;
			how.west += 2;
		} else {
			how.wanted = false;
			SparedLaw.forgive(how);
			SparedFolk.anger(Side.EAST, player, 0L);
		}
		how.save(player);
		SparedLaw.say(player, "prison." + move.how, ChatFormatting.YELLOW);
		return true;
	}

	/** {@code player} wakes in a cell, with nothing. */
	private static void holds(ServerLevel there, ServerPlayer player) {
		CompoundTag held = new CompoundTag();
		int cell = YOURS[0];
		for (int one : YOURS) {
			if (there.players().stream().noneMatch(p -> p != player && kept(p).getIntOr("cell", -1) == one)) {
				cell = one;
				break;
			}
		}
		held.putInt("cell", cell);
		held.putLong("since", there.getGameTime());
		held.putBoolean("quiet", PowersCompat.silenced(player));
		player.setAttached(HELD, held);
		lock(there, player);
		patched(there, player);
		PowersCompat.silence(player);
		SparedLaw.say(player, "prison.wake", ChatFormatting.GRAY);
	}

	/** On their feet, and not bleeding: they're no use to anybody dead. */
	private static void patched(ServerLevel there, ServerPlayer player) {
		if (PowersCompat.downedState(player) > 0) {
			PowersCompat.undown(there, player);
		}
		for (int i = 0; i < 16 && PowersCompat.closeCut(player); i++) {
			// (one at a time)
		}
	}

	private static CompoundTag kept(ServerPlayer player) {
		CompoundTag held = player.getAttached(HELD);
		return held == null ? new CompoundTag() : held.copy();
	}

	/** Back behind the door, with whatever they'd got hold of taken off them. */
	private static void lock(ServerLevel there, ServerPlayer player) {
		CompoundTag held = kept(player);
		int cell = held.getIntOr("cell", YOURS[0]);
		held.putBoolean("loose", false);
		held.putLong("shut", there.getGameTime());
		player.setAttached(HELD, held);
		strips(player);
		player.setDeltaMovement(Vec3.ZERO);
		player.stopRiding();
		BlockPos at = at(cell(cell), 1, FRONT + 3);
		player.teleportTo(there, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), 180.0F, 0.0F, true);
		player.resetFallDistance();
		door(there, cell, false);
	}

	/** Everything {@code player} carries is taken, on top of what already was. */
	static void strips(ServerPlayer player) {
		Inventory pack = player.getInventory();
		List<ItemStack> things = new ArrayList<>(player.getAttachedOrElse(THINGS, List.of()));
		while (things.size() % pack.getContainerSize() != 0) {
			things.add(ItemStack.EMPTY);
		}
		boolean any = false;
		List<ItemStack> now = new ArrayList<>();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			any |= !stack.isEmpty();
			now.add(stack.copy());
			pack.setItem(i, ItemStack.EMPTY);
		}
		if (any) {
			things.addAll(now);
			player.setAttached(THINGS, List.copyOf(things));
		}
	}

	/** They've their things back, each where it was if there's room. Whether there were any. */
	static boolean gives(ServerPlayer player) {
		List<ItemStack> things = player.removeAttached(THINGS);
		if (things == null || things.isEmpty()) {
			return false;
		}
		Inventory pack = player.getInventory();
		List<ItemStack> over = new ArrayList<>();
		for (int i = 0; i < things.size(); i++) {
			ItemStack stack = things.get(i).copy();
			int slot = i % pack.getContainerSize();
			if (stack.isEmpty()) {
				continue;
			}
			if (pack.getItem(slot).isEmpty()) {
				pack.setItem(slot, stack);
			} else {
				over.add(stack);
			}
		}
		for (ItemStack stack : over) {
			if (!pack.add(stack)) {
				player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		return true;
	}

	/** {@code player} is nobody's prisoner. */
	private static void lets(ServerPlayer player) {
		boolean quiet = kept(player).getBooleanOr("quiet", false);
		player.removeAttached(HELD);
		gives(player);
		if (!quiet) {
			PowersCompat.unsilence(player);
		}
	}

	// ---------------------------------------------------------------- breaking out

	/** Powers' last shot, fired in a cell with nobody in the way: the lock goes. */
	public static boolean shot(ServerPlayer player, @Nullable BlockPos struck) {
		if (struck == null || player.level().dimension() != THERE || !player.hasAttached(HELD) || loose(player)) {
			return false;
		}
		int cell = kept(player).getIntOr("cell", YOURS[0]);
		if (Vec3.atCenterOf(struck).distanceTo(Vec3.atCenterOf(at(cell(cell), 2, FRONT))) > LOCK) {
			return false;
		}
		ServerLevel there = player.level();
		there.playSound(null, struck, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
		door(there, cell, true);
		out(there, player);
		return true;
	}

	private static boolean loose(ServerPlayer player) {
		return kept(player).getBooleanOr("loose", false);
	}

	private static void out(ServerLevel there, ServerPlayer player) {
		CompoundTag held = kept(player);
		held.putBoolean("loose", true);
		player.setAttached(HELD, held);
		there.playSound(null, at(0, 4, 0), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 4.0F, 0.6F);
		SparedLaw.say(player, "prison.loose", ChatFormatting.GOLD);
		says(there, "warden", "warden_out", Speech.RED);
		says(there, "ice", "ice_out", Speech.WHITE);
	}

	private static void says(ServerLevel there, String id, String what, int colour) {
		PathfinderMob mob = ABOUT.get(id);
		if (mob != null && mob.isAlive() && !FREED.contains(id)) {
			Speech.say(there, mob, Component.translatable("speech.jaymoskingdoms.spared.prison." + what), colour, 48.0);
		}
	}

	/** Beaten down in there: back in the cell, and with nobody else loose it's all as it was, but for the stones. */
	private static void caught(ServerLevel there, ServerPlayer player) {
		player.setHealth(player.getMaxHealth() * 0.6F);
		player.clearFire();
		// (not here: whatever has just let them die isn't done with them yet)
		LIES.add(player.getUUID());
		if (goes >= 0) {
			return;
		}
		lock(there, player);
		SparedLaw.say(player, "prison.caught", ChatFormatting.GRAY);
		if (there.players().stream().noneMatch(p -> p.hasAttached(HELD) && loose(p))) {
			for (int i = 0; i < CELLS; i++) {
				PathfinderMob mob = ABOUT.remove(OTHERS[i]);
				if (mob != null) {
					if (mob.isDeadOrDying()) {
						died(there, OTHERS[i]);
					}
					mob.discard();
					door(there, i, false);
				}
			}
			FREED.clear();
			people(there);
		}
	}

	/** Every few ticks, whoever's in there. */
	private static void sits(ServerLevel there, ServerPlayer player, int now) {
		if (player.isCreative() || player.isSpectator() || MOVES.containsKey(player.getUUID())) {
			return;
		}
		CompoundTag held = kept(player);
		int cell = held.getIntOr("cell", YOURS[0]);
		if (player.getY() < MIDDLE.getY() - 20 || player.position().distanceTo(Vec3.atCenterOf(MIDDLE)) > FAR) {
			// (off the edge of it, which isn't a way out)
			BlockPos back = at(cell(cell), 1, FRONT + (loose(player) ? -2 : 3));
			player.setDeltaMovement(Vec3.ZERO);
			player.teleportTo(there, back.getX() + 0.5, back.getY(), back.getZ() + 0.5, Set.of(), 180.0F, 0.0F, true);
			player.resetFallDistance();
			SparedLaw.say(player, "prison.edge", ChatFormatting.GRAY);
			return;
		}
		if (loose(player)) {
			if (now % 100 == 0) {
				int left = 0;
				for (BlockPos stone : STONES) {
					left += there.getBlockState(MIDDLE.offset(stone)).isAir() ? 0 : 1;
				}
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared.prison.stones", left).withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		double x = player.getX() - MIDDLE.getX() - 0.5 - cell(cell), z = player.getZ() - MIDDLE.getZ() - 0.5;
		if (Math.abs(x) > 3.2 || z < FRONT - 0.6 || z > FRONT + 6.2) {
			// (out some way of their own)
			out(there, player);
		} else if (there.getGameTime() - held.getLongOr("since", 0L) > SERVED) {
			MOVES.put(player.getUUID(), new Move(false, "served", now));
		}
	}

	/** A hand on something there. Whether it did anything. */
	private static boolean use(ServerPlayer player, BlockPos pos) {
		ServerLevel there = player.level();
		BlockPos in = pos.subtract(MIDDLE);
		if (there.getBlockState(pos).is(Blocks.BARREL)) {
			if (gives(player)) {
				there.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1.0F, 1.0F);
				SparedLaw.say(player, "prison.things", ChatFormatting.GREEN);
			}
			return true;
		}
		for (int i = 0; i < CELLS; i++) {
			if (loose(player) && in.getX() == cell(i) && in.getZ() == FRONT && (in.getY() == 1 || in.getY() == 2) && !OTHERS[i].isEmpty()) {
				if (!dead(there, OTHERS[i]) && FREED.add(OTHERS[i])) {
					door(there, i, true);
					PathfinderMob mob = ABOUT.get(OTHERS[i]);
					if (mob != null) {
						Speech.say(there, mob, Component.translatable("speech.jaymoskingdoms.spared.prison." + OTHERS[i] + "_free"), Speech.YELLOW, 32.0);
					}
				}
				return true;
			}
		}
		if (there.getBlockState(pos).is(Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS)) {
			PathfinderMob old = ABOUT.get("old");
			if (old != null && old.isAlive()) {
				talk(player, old);
				return true;
			}
			if (dead(there, "old") && !loose(player)) {
				// (nobody left to hand it through, but it's still where it was)
				Item barrel = barrel();
				boolean has = barrel != null && player.getInventory().contains(stack -> stack.is(barrel)), wait = barrel == null || there.getGameTime() - kept(player).getLongOr("shut", 0L) < BORED;
				if (!has && !wait) {
					player.getInventory().add(new ItemStack(barrel));
				}
				SparedLaw.say(player, has ? "prison.brick_has" : wait ? "prison.brick_wait" : "prison.brick", ChatFormatting.GRAY);
				return true;
			}
		}
		return false;
	}

	/** One of the four stones is broken. */
	private static void broke(ServerLevel there, int stone) {
		BlockPos of = STONES[stone];
		int s = of.getX() < 0 ? -1 : 1, n = of.getZ() < GATE ? -1 : 1, left = 0;
		for (int i = 0; i < 2; i++) {
			for (int y = 2 + i * 3; y <= 4 + i * 3; y++) {
				there.destroyBlock(at(of.getX() - s * (i + 1), y, of.getZ() - n * i), false);
			}
		}
		there.playSound(null, MIDDLE.offset(of), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 3.0F, 0.5F);
		for (BlockPos one : STONES) {
			left += there.getBlockState(MIDDLE.offset(one)).isAir() ? 0 : 1;
		}
		if (left == 0 && goes < 0) {
			goes = there.getServer().getTickCount();
			there.playSound(null, at(0, 4, GATE), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.BLOCKS, 6.0F, 0.5F);
			says(there, "warden", "warden_gate", Speech.RED);
		}
	}

	/** The gate's going, and everything there with it. */
	private static void going(ServerLevel spared, ServerLevel there, List<ServerPlayer> held, int now) {
		int in = now - goes;
		Vec3 gate = Vec3.atCenterOf(at(0, 4, GATE));
		if (in == 1) {
			for (int x = -2; x <= 2; x++) {
				for (int y = 1; y <= 7; y++) {
					there.destroyBlock(at(x, y, GATE), false);
				}
			}
		}
		there.sendParticles(ParticleTypes.REVERSE_PORTAL, gate.x, gate.y, gate.z, 30 + in, 1.5, 2.5, 0.3, 0.4);
		if (in % 16 == 0) {
			there.playSound(null, at(0, 4, GATE), SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 5.0F, 0.5F);
		}
		List<LivingEntity> all = new ArrayList<>(held);
		all.addAll(ABOUT.values());
		for (LivingEntity body : all) {
			Vec3 way = gate.subtract(body.position());
			if (in > 20 && way.length() > 2.0) {
				body.push(way.normalize().scale(0.02 + in * 0.0016));
				body.syncVelocity = true;
			}
		}
		if (in < GOES) {
			return;
		}
		buried(there);
		goes = -1;
		SparedPiece.goes(spared);
		SparedBook.write(spared, book -> book.putString(OUT, String.join(",", FREED)));
		held.forEach(p -> MOVES.put(p.getUUID(), new Move(false, "broke", now)));
	}

	// ---------------------------------------------------------------- what the others do

	/** Any of the others who's died and hasn't been written down yet. */
	private static void buried(ServerLevel there) {
		ABOUT.forEach((id, mob) -> {
			if (!watch(id) && mob.isDeadOrDying()) {
				died(there, id);
			}
		});
	}

	private static void thinks(ServerLevel there, List<ServerPlayer> held) {
		for (Map.Entry<String, PathfinderMob> e : List.copyOf(ABOUT.entrySet())) {
			PathfinderMob mob = e.getValue();
			String id = e.getKey();
			if (!mob.isAlive() || mob.isRemoved()) {
				if (!watch(id) && mob.isDeadOrDying()) {
					died(there, id);
				}
				ABOUT.remove(id);
				continue;
			}
			LivingEntity foe = null;
			ServerPlayer near = null;
			for (ServerPlayer player : held) {
				if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
					continue;
				}
				near = near == null || player.distanceToSqr(mob) < near.distanceToSqr(mob) ? player : near;
				if (watch(id) && loose(player) && (foe == null || player.distanceToSqr(mob) < foe.distanceToSqr(mob))) {
					foe = player;
				}
			}
			for (Map.Entry<String, PathfinderMob> other : ABOUT.entrySet()) {
				PathfinderMob one = other.getValue();
				boolean fights = watch(id) ? FREED.contains(other.getKey()) : FREED.contains(id) && watch(other.getKey());
				if (fights && one.isAlive() && one.distanceToSqr(mob) < 24.0 * 24.0 && (foe == null || one.distanceToSqr(mob) < foe.distanceToSqr(mob))) {
					foe = one;
				}
			}
			if (foe != null) {
				PowersCompat.brawl(there, mob, foe, id.equals("warden") ? HARDER : watch(id) ? BLOW : 3.0F, id.equals("warden") ? 3 : 1);
				continue;
			}
			mob.setTarget(null);
			if (FREED.contains(id)) {
				if (near != null && mob.distanceToSqr(near) > 25.0) {
					mob.getNavigation().moveTo(near, 1.1);
				}
			} else if (id.equals("old")) {
				// (to the wall whoever's nearest is behind)
				if (near != null && mob.getNavigation().isDone()) {
					double x = MIDDLE.getX() + 0.5 + (near.getX() < mob.getX() ? -1.7 : 1.7);
					if (Math.abs(mob.getX() - x) > 0.9) {
						mob.getNavigation().moveTo(x, MIDDLE.getY() + 1, MIDDLE.getZ() + FRONT + 3.5, 0.6);
					} else {
						mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
					}
				}
			} else if (watch(id) && mob.getNavigation().isDone() && mob.getRandom().nextInt(20) == 0) {
				BlockPos to = at(mob.getRandom().nextInt(25) - 12, 1, mob.getRandom().nextInt(17) - 12);
				mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.6);
			}
		}
	}

	/** Powers' last shot, or null without it. */
	private static @Nullable Item barrel() {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "last_shot")).orElse(null);
	}

	/** {@code player} says something to one of those in there. */
	static void talk(ServerPlayer player, LivingEntity speaker) {
		String id = who(speaker);
		if (id == null || !(speaker.level() instanceof ServerLevel there)) {
			return;
		}
		if (!id.equals("old")) {
			SparedTalk.tell(there, player, speaker, "prison." + (watch(id) ? id.equals("warden") ? "warden" : "watch" : id + (FREED.contains(id) ? ".free" : "")));
			return;
		}
		if (loose(player) || FREED.contains(id)) {
			SparedTalk.tell(there, player, speaker, FREED.contains(id) ? "prison.old.free" : "prison.old.loose");
			return;
		}
		Item barrel = barrel();
		if (barrel == null || there.getGameTime() - kept(player).getLongOr("shut", 0L) < BORED) {
			SparedTalk.tell(there, player, speaker, "prison.old.wait");
		} else if (player.getInventory().contains(stack -> stack.is(barrel))) {
			SparedTalk.tell(there, player, speaker, "prison.old.gave");
		} else {
			player.getInventory().add(new ItemStack(barrel));
			SparedTalk.tell(there, player, speaker, "prison.old.gives");
		}
	}

	// ---------------------------------------------------------------- its gate, on the Spared

	/** Whoever walks through it is inside; whoever comes near it can see there's nothing behind it. */
	static void gate(ServerLevel spared, Country land) {
		SparedPiece.tick(spared, land);
		long time = spared.getGameTime();
		if (time % 2L != 0L || !stands(spared)) {
			return;
		}
		BlockPos middle = land.at(Place.PRISON);
		for (ServerPlayer player : spared.players()) {
			double x = player.getX() - middle.getX() - 0.5, z = player.getZ() - middle.getZ() - 0.5;
			if (Math.hypot(x, z) > 11.0 || MOVES.containsKey(player.getUUID())) {
				continue;
			}
			double up = player.getY() - SparedFolk.ground(spared, land, Place.PRISON);
			if (Math.abs(x) < 2.5 && Math.abs(z) < 0.6 && up > 0.0 && up < 8.0) {
				take(player, "walked");
			} else if (time % 80L == 0L) {
				SparedLaw.say(player, "prison.near", ChatFormatting.DARK_PURPLE);
			}
		}
	}
}
