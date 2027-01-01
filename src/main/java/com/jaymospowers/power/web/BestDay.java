package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.chrono.future.Future;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The best day of somebody asleep on {@link Unburied}: a small bright room with them and the people they had about them in it, in a world that's
 * only such rooms. One thing in it is wrong, and it's all that holds them there: strike it and they wake, and so do you. After a while it
 * shows a little. Nothing in there can be hurt, moved or taken, and nor can you. Anybody else who puts a hand on the same sleeper is in the same dream.
 * <p>
 * It holds you too. Stay past {@link #DROWSY} and you come out slow and heavy-eyed, the longer the worse; at {@link #LONGEST} it lets you
 * drop out with nothing done. To leave before that, use the door.
 */
public final class BestDay {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("best_day"));
	/** The world the days are in: {@link #LEVEL}, but for the game tests, whose server has only the ordinary three. */
	static ResourceKey<Level> where = LEVEL;

	// ---- tuning ----
	/** How long you can be in one and come out clear-headed, and the longest you can stay (ticks). */
	static final int DROWSY = 900, LONGEST = 4800;
	/** How many ticks of heaviness each tick past that brings, and the most; what striking the wrong thing costs you. */
	private static final float HEAVY = 0.5F;
	private static final int HEAVIEST = 1400, WRONG = 120;
	/** When what's wrong begins to show, and how often (ticks). How long it takes them to wake once it's struck. */
	private static final int SHOWS = 700, SHOWS_EVERY = 90, WAKING = 50;
	/** Between rooms (blocks), their floor, and half their width and depth, and how high they are inside. */
	private static final int APART = 256, FLOOR = 64, WIDE = 7, DEEP = 5, HIGH = 5;
	private static final int BLACK = 0x16121C, PALE = 0xFFF0C8;
	private static final Identifier FIRST = JaymosPowers.id("best_day");

	/** What the days are of. */
	enum Kind {
		FEAST, WEDDING, HARVEST, FIRST_STEPS;

		static Kind of(String name) {
			for (Kind kind : values()) {
				if (kind.name().equalsIgnoreCase(name)) {
					return kind;
				}
			}
			return FEAST;
		}
	}

	/** On a player in one: where they left from. */
	public static final AttachmentType<Future.Return> LEFT = AttachmentRegistry.create(JaymosPowers.id("best_day_left"), b -> b.persistent(Future.Return.CODEC).copyOnDeath());

	/** A thing that could be the wrong one: where, and what it is when it is. */
	private record Wrong(BlockPos at, BlockState as) {
	}

	/** One of them being dreamt. */
	static final class Room {
		final int place;
		final BlockPos middle;
		final List<LivingEntity> people = new ArrayList<>();
		final List<Wrong> could = new ArrayList<>();
		@Nullable BlockPos wrong;
		int waking = -1, struck;

		Room(int place) {
			this.place = place;
			this.middle = new BlockPos(place * APART, FLOOR, 0);
		}
	}

	private static final Map<Integer, Room> ROOMS = new HashMap<>();
	/** How long each of you has been in one (ticks). */
	private static final Map<UUID, Integer> IN = new HashMap<>();
	/** Keeps the land a room stands on for a while, once it's been asked for. */
	private static final TicketType LAND = new TicketType(200L, TicketType.FLAG_LOADING);
	/** How often a day that waits for its land is looked at, how often they're told (ticks), and how far from the sleeper they may go. */
	private static final int LOOK = 5, TELL = 40;
	private static final double STAYS = 6.0;
	/** Whoever has a hand on a sleeper whose room's land isn't made yet. */
	private static final Map<UUID, Drift> DRIFTING = new HashMap<>();

	/** Waiting for the {@code place}th of them's day, from {@code at}. */
	private record Drift(int place, Unburied.Sleeper one, ServerLevel from, Vec3 at) {
	}

	private BestDay() {
	}

	static void register() {
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> in(player) ? struck(player, pos) : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> in(player) ? struck(player, hit.getBlockPos()) : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> in(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> in(player) && !(entity instanceof Player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> in(player) && !(entity instanceof Player) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> level.dimension() != where);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> entity.level().dimension() != where);
		// (and if something does for them all the same, they wake)
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(FIRST, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(FIRST, (entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || player.level().dimension() != where) {
				return true;
			}
			player.setHealth(Math.max(1.0F, player.getHealth()));
			out(player);
			return false;
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
			if (handler.player.level().dimension() == where) {
				out(handler.player);
			}
		}));
		ServerTickEvents.END_SERVER_TICK.register(BestDay::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ROOMS.clear();
			IN.clear();
			DRIFTING.clear();
		});
	}

	private static boolean in(Player player) {
		return player.level().dimension() == where && !player.isSpectator();
	}

	// ---------------------------------------------------------------- in, and out

	/** The land of the {@code place}th room is made; if it isn't, it's asked for, and made without anything waiting for it. */
	static boolean ready(MinecraftServer server, int place) {
		ServerLevel level = server.getLevel(where);
		if (level == null) {
			return false;
		}
		int x = place * APART >> 4;
		if (Loaded.made(level, x - 1 << 4, -16, (x + 1 << 4) + 15, 31)) {
			return true;
		}
		level.getChunkSource().addTicketWithRadius(LAND, new ChunkPos(x, 0), 1);
		return false;
	}

	/** {@link #enter} as soon as the room's land is there: {@code player} drifts off where they are till then, unless they walk away. */
	static void drift(ServerPlayer player, int place, Unburied.Sleeper one) {
		if (ready(player.level().getServer(), place)) {
			DRIFTING.remove(player.getUUID());
			enter(player, place, one);
		} else if (DRIFTING.put(player.getUUID(), new Drift(place, one, player.level(), player.position())) == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.unburied.drifting").withStyle(ChatFormatting.GRAY));
		}
	}

	private static void drifting(MinecraftServer server) {
		for (Map.Entry<UUID, Drift> entry : List.copyOf(DRIFTING.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Drift to = entry.getValue();
			if (player == null || !player.isAlive() || Downed.isDowned(player) || player.level() != to.from || player.position().distanceToSqr(to.at) > STAYS * STAYS) {
				DRIFTING.remove(entry.getKey());
			} else if (ready(server, to.place)) {
				DRIFTING.remove(entry.getKey());
				enter(player, to.place, to.one);
			} else if (server.getTickCount() % TELL == 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.unburied.drifting").withStyle(ChatFormatting.GRAY));
			}
		}
	}

	/** {@code player} is in the dream of the {@code place}th of them. */
	static boolean enter(ServerPlayer player, int place, Unburied.Sleeper one) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = server.getLevel(where);
		if (level == null || player.level() == level) {
			return false;
		}
		Room room = ROOMS.get(place);
		if (room == null || room.waking >= 0) {
			room = open(level, place, one);
		}
		ServerLevel from = player.level();
		player.stopRiding();
		Vec3 back = from.dimension() == ReefWorld.where ? Unburied.beside(from, place) : player.position();
		player.setAttached(LEFT, new Future.Return(from.dimension(), back, player.getYRot(), player.getXRot()));
		MagicFx.ring(from, player.position().add(0.0, 1.0, 0.0), 2.4F, PALE);
		from.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0F, 0.5F);
		// (a little up: there can be a carpet there)
		Vec3 at = Vec3.atBottomCenterOf(room.middle.offset(0, 0, DEEP - 1)).add(0.0, 0.1, 0.0);
		player.fallDistance = 0.0;
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), 180.0F, 0.0F, true);
		IN.put(player.getUUID(), 0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 1.2F, 0.7F);
		player.sendOverlayMessage((one.name().isBlank() ? Component.translatable("message.jaymospowers.unburied.dream") : Component.translatable("message.jaymospowers.unburied.dream.of", one.name())).withStyle(ChatFormatting.GOLD));
		return true;
	}

	/** {@code player} wakes where they left from, heavy with however long they stayed. */
	static void out(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		int stayed = IN.getOrDefault(player.getUUID(), 0);
		IN.remove(player.getUUID());
		Future.Return left = player.removeAttached(LEFT);
		ServerLevel to = left == null ? null : server.getLevel(left.dimension());
		Vec3 at = to == null ? Vec3.atBottomCenterOf(server.overworld().getRespawnData().pos()) : left.pos();
		player.stopRiding();
		player.fallDistance = 0.0;
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(to == null ? server.overworld() : to, at.x, at.y, at.z, Set.of(), left == null ? 0.0F : left.yaw(), 0.0F, true);
		int heavy = heavy(stayed);
		if (heavy > 0) {
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, heavy, stayed > LONGEST / 2 ? 2 : 1, false, false, true));
			player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, heavy, 0, false, false, true));
			player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, Math.max(80, heavy / 2), 0, false, false, true));
		}
	}

	/** How long somebody is heavy who stayed in one for {@code stayed} (ticks). */
	static int heavy(int stayed) {
		return stayed <= DROWSY ? 0 : Math.min(HEAVIEST, 100 + (int) ((stayed - DROWSY) * HEAVY));
	}

	// ---------------------------------------------------------------- what's wrong

	/** {@code player} strikes what's at {@code pos}. */
	private static InteractionResult struck(Player player, BlockPos pos) {
		if (!(player instanceof ServerPlayer by)) {
			// (so that the server hears of it)
			return InteractionResult.SUCCESS;
		}
		Room room = room(by.position());
		if (room == null || room.waking >= 0) {
			return InteractionResult.SUCCESS;
		}
		if (pos.equals(room.wrong)) {
			right(by.level(), room);
		} else if (by.level().getBlockState(pos).is(net.minecraft.tags.BlockTags.DOORS)) {
			by.level().getServer().execute(() -> {
				if (in(by)) {
					out(by);
				}
			});
		} else if (room.could.stream().anyMatch(one -> one.at.equals(pos)) && by.tickCount - room.struck > 5) {
			// (as it should be: it holds you the harder)
			room.struck = by.tickCount;
			IN.merge(by.getUUID(), WRONG, Integer::sum);
			by.level().playSound(null, pos, SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), SoundSource.BLOCKS, 0.7F, 0.6F);
		}
		return InteractionResult.SUCCESS;
	}

	/** That was it: it goes, and the day with it. */
	static void right(ServerLevel level, Room room) {
		BlockPos pos = room.wrong;
		if (pos == null || room.waking >= 0) {
			return;
		}
		Vec3 at = Vec3.atCenterOf(pos);
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		MagicFx.blast(level, at, 1.6F, BLACK);
		MagicFx.ring(level, Vec3.atCenterOf(room.middle), 11.0F, PALE);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.4F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 2.0F, 0.5F);
		room.waking = WAKING;
	}

	static @Nullable Room room(Vec3 at) {
		return ROOMS.get(Math.round((float) (at.x / APART)));
	}

	private static void tick(MinecraftServer server) {
		if (!DRIFTING.isEmpty() && server.getTickCount() % LOOK == 0) {
			drifting(server);
		}
		if (ROOMS.isEmpty()) {
			return;
		}
		ServerLevel level = server.getLevel(where);
		if (level == null) {
			ROOMS.clear();
			return;
		}
		for (Room room : new ArrayList<>(ROOMS.values())) {
			List<ServerPlayer> here = new ArrayList<>();
			for (ServerPlayer player : level.players()) {
				if (room(player.position()) == room) {
					here.add(player);
				}
			}
			if (room.waking > 0) {
				room.waking--;
				if (room.waking % 6 == 0) {
					level.sendParticles(MagicFx.wisp(PALE, 1.4F), room.middle.getX() + 0.5, FLOOR + 2.0, 0.5, 20, WIDE * 0.5, 1.4, DEEP * 0.5, 0.02);
				}
			} else if (room.waking == 0) {
				here.forEach(BestDay::out);
				Unburied.wakes(server, room.place);
				here.clear();
			}
			if (here.isEmpty()) {
				close(level, room);
				continue;
			}
			for (ServerPlayer player : here) {
				holds(level, room, player);
			}
			int now = server.getTickCount();
			if (now % 4 == 0) {
				look(room, here);
			}
			if (room.wrong != null && room.waking < 0 && now % SHOWS_EVERY == 0 && here.stream().anyMatch(player -> IN.getOrDefault(player.getUUID(), 0) > SHOWS)) {
				Vec3 at = Vec3.atCenterOf(room.wrong);
				level.sendParticles(MagicFx.wisp(BLACK, 0.8F), at.x, at.y + 0.3, at.z, 7, 0.25, 0.25, 0.25, 0.01);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.BLOCKS, 1.6F, 0.6F);
			}
		}
	}

	/** One more tick of it for {@code player}. */
	private static void holds(ServerLevel level, Room room, ServerPlayer player) {
		int stayed = IN.merge(player.getUUID(), 1, Integer::sum);
		if (player.getY() < FLOOR - 6) {
			// (they got out of the room, and there's nothing there)
			player.fallDistance = 0.0;
			player.teleportTo(level, room.middle.getX() + 0.5, FLOOR + 0.1, DEEP - 0.5, Set.of(), 180.0F, 0.0F, true);
		}
		if (stayed >= LONGEST) {
			out(player);
		} else if (stayed > DROWSY && stayed % 100 == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 0.7F, 0.5F);
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 110, 0, false, false, false));
		}
	}

	/** They look round at whoever's nearest; once it's over, all of them at once. */
	private static void look(Room room, List<ServerPlayer> here) {
		for (int i = 0; i < room.people.size(); i++) {
			LivingEntity one = room.people.get(i);
			ServerPlayer near = null;
			for (ServerPlayer player : here) {
				if (near == null || player.distanceToSqr(one) < near.distanceToSqr(one)) {
					near = player;
				}
			}
			if (near == null || room.waking < 0 && near.distanceTo(one) > 3.2) {
				continue;
			}
			float yaw = (float) (Mth.atan2(near.getZ() - one.getZ(), near.getX() - one.getX()) * Mth.RAD_TO_DEG) - 90.0F;
			one.setYHeadRot(Mth.rotLerp(0.4F, one.getYHeadRot(), yaw));
			if (room.waking >= 0) {
				one.setYRot(Mth.rotLerp(0.3F, one.getYRot(), yaw));
				one.setYBodyRot(one.getYRot());
			}
		}
	}

	/** Nobody's in it any more. Whatever they dropped goes back out with them. */
	private static void close(ServerLevel level, Room room) {
		ROOMS.remove(room.place);
		room.people.forEach(Entity::discard);
		ServerLevel reef = ReefWorld.of(level.getServer());
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(room.middle).inflate(40.0, 80.0, 40.0))) {
			if (reef != null) {
				Vec3 to = Unburied.beside(reef, room.place);
				item.teleportTo(reef, to.x, to.y + 0.3, to.z, Set.of(), 0.0F, 0.0F, false);
			}
		}
	}

	// ---------------------------------------------------------------- the rooms

	/** The {@code place}th room, made afresh for {@code one}'s day, with one thing in it wrong. */
	static Room open(ServerLevel level, int place, Unburied.Sleeper one) {
		Room old = ROOMS.get(place);
		if (old != null) {
			old.people.forEach(Entity::discard);
		}
		Room room = new Room(place);
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				level.getChunk((room.middle.getX() >> 4) + x, z);
			}
		}
		Builder b = new Builder(level, room);
		switch (Kind.of(one.dream())) {
			case FEAST -> feast(b);
			case WEDDING -> wedding(b);
			case HARVEST -> harvest(b);
			case FIRST_STEPS -> steps(b);
		}
		RandomSource random = level.getRandom();
		Wrong wrong = room.could.get(random.nextInt(room.could.size()));
		level.setBlock(wrong.at, wrong.as, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		room.wrong = wrong.at;
		// (whose day it is, in the best place there)
		LivingEntity them = Unburied.figure(level, b.at(b.place[0], b.place[1]), b.place[2], one.player().orElse(null), one.face());
		if (them != null) {
			room.people.add(0, them);
		}
		ROOMS.put(place, room);
		return room;
	}

	/** Puts a room up: x to the right as you come in, z toward the door, y from the floor. */
	private static final class Builder {
		final ServerLevel level;
		final Room room;
		/** Where the sleeper is, and which way they face. */
		int[] place = {0, 0, 0};

		Builder(ServerLevel level, Room room) {
			this.level = level;
			this.room = room;
		}

		BlockPos pos(int x, int y, int z) {
			return this.room.middle.offset(x, y, z);
		}

		Vec3 at(int x, int z) {
			return Vec3.atBottomCenterOf(this.pos(x, 0, z));
		}

		void set(int x, int y, int z, BlockState state) {
			this.level.setBlock(this.pos(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		void set(int x, int y, int z, Block block) {
			this.set(x, y, z, block.defaultBlockState());
		}

		/** The same, and it could be the wrong one: then it's {@code as}. */
		void could(int x, int y, int z, BlockState right, BlockState as) {
			this.set(x, y, z, right);
			this.room.could.add(new Wrong(this.pos(x, y, z), as));
		}

		/** Floor, walls with posts and windows of {@code glass} in them, and a roof on beams. */
		void shell(BlockState floor, BlockState wall, BlockState post, BlockState beam, BlockState roof, Block glass) {
			for (int x = -WIDE - 1; x <= WIDE + 1; x++) {
				for (int z = -DEEP - 1; z <= DEEP + 1; z++) {
					boolean side = Math.abs(x) == WIDE + 1, end = Math.abs(z) == DEEP + 1;
					this.set(x, -1, z, floor);
					this.set(x, HIGH, z, side || end ? beam : Math.floorMod(x, 4) == 0 ? beam : roof);
					for (int y = 0; y < HIGH; y++) {
						boolean posts = side && end || side && z % 4 == 0 || end && x % 4 == 0 && !(z > 0 && x == 0);
						boolean window = (side || end) && !posts && (y == 1 || y == 2) && !(z > 0 && Math.abs(x) <= 1);
						this.set(x, y, z, !side && !end ? Blocks.AIR.defaultBlockState() : posts ? post : window ? pane(glass, side) : wall);
					}
				}
			}
		}

		static BlockState pane(Block glass, boolean side) {
			return glass.defaultBlockState().setValue(side ? BlockStateProperties.NORTH : BlockStateProperties.EAST, true).setValue(side ? BlockStateProperties.SOUTH : BlockStateProperties.WEST, true);
		}

		void door(Block door) {
			BlockState lower = door.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
			this.set(0, 0, DEEP + 1, lower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
			this.set(0, 1, DEEP + 1, lower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
		}

		void lamps(int... at) {
			for (int i = 0; i < at.length; i += 2) {
				this.set(at[i], HIGH - 1, at[i + 1], Blocks.IRON_CHAIN);
				this.could(at[i], HIGH - 2, at[i + 1], Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
			}
		}

		void person(int x, int z, float yaw, boolean child) {
			CompoundTag face = new CompoundTag();
			if (child) {
				face.putBoolean("child", true);
			}
			LivingEntity one = Unburied.figure(this.level, this.at(x, z), yaw, null, face);
			if (one != null) {
				this.room.people.add(one);
			}
		}

		void hearth(int x, Block stone) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int y = 0; y < HIGH; y++) {
					this.set(x + dx, y, -DEEP, Math.abs(dx) == 2 || y > 1 ? stone.defaultBlockState() : Blocks.AIR.defaultBlockState());
				}
			}
			this.set(x, 0, -DEEP, Blocks.CAMPFIRE.defaultBlockState());
			this.set(x - 1, 0, -DEEP, Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
			this.set(x + 1, 0, -DEEP, Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
		}
	}

	private static BlockState seat(Block stairs, Direction back) {
		return stairs.defaultBlockState().setValue(StairBlock.FACING, back);
	}

	private static BlockState candles(int many) {
		return Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, many).setValue(CandleBlock.LIT, true);
	}

	/** A long table with everybody at it, and the fire lit. */
	private static void feast(Builder b) {
		b.shell(Blocks.SPRUCE_PLANKS.defaultBlockState(), Blocks.STRIPPED_OAK_WOOD.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z),
			Blocks.SPRUCE_PLANKS.defaultBlockState(), Blocks.GLASS_PANE);
		b.door(Blocks.SPRUCE_DOOR);
		b.hearth(0, Blocks.BRICKS);
		b.lamps(-4, 0, 0, 0, 4, 0);
		BlockState cold = Blocks.DYED_CANDLE.pick(DyeColor.BLACK).defaultBlockState().setValue(CandleBlock.CANDLES, 3).setValue(CandleBlock.LIT, false);
		for (int x = -4; x <= 4; x++) {
			b.set(x, 0, 0, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
			b.set(x, 0, 1, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
			if (x % 2 == 0) {
				// (one with its back to everybody)
				b.could(x, 0, -1, seat(Blocks.SPRUCE_STAIRS, Direction.NORTH), seat(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
				b.could(x, 0, 2, seat(Blocks.SPRUCE_STAIRS, Direction.SOUTH), seat(Blocks.SPRUCE_STAIRS, Direction.NORTH));
			}
		}
		BlockState black = com.jaymospowers.power.web.reef.ReefBlocks.LIVING_BLACK.defaultBlockState();
		b.could(-4, 1, 0, Blocks.CAKE.defaultBlockState(), black);
		b.could(0, 1, 1, Blocks.CAKE.defaultBlockState(), black);
		b.could(3, 1, 0, Blocks.PUMPKIN.defaultBlockState(), Blocks.CARVED_PUMPKIN.defaultBlockState());
		b.could(-2, 1, 1, candles(3), cold);
		b.could(2, 1, 1, candles(2), cold);
		b.set(-1, 1, 0, Blocks.POTTED_POPPY);
		b.set(4, 1, 1, Blocks.POTTED_DANDELION);
		b.set(-WIDE, 0, -DEEP, Blocks.BARREL);
		b.set(-WIDE, 1, -DEEP, Blocks.BARREL);
		b.set(WIDE, 0, -DEEP, Blocks.BARREL);
		b.place = new int[] {0, -2, 0};
		b.person(-3, -2, 0.0F, false);
		b.person(3, -2, 0.0F, false);
		b.person(-3, 3, 180.0F, false);
		b.person(3, 3, 180.0F, false);
		b.person(5, 0, 90.0F, true);
	}

	/** An aisle between the benches, and an arch in flower at the end of it. */
	private static void wedding(Builder b) {
		b.shell(Blocks.BIRCH_PLANKS.defaultBlockState(), Blocks.DYED_TERRACOTTA.pick(DyeColor.WHITE).defaultBlockState(), Blocks.STRIPPED_BIRCH_LOG.defaultBlockState(), Blocks.STRIPPED_BIRCH_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z),
			Blocks.BIRCH_PLANKS.defaultBlockState(), Blocks.GLASS_PANE);
		b.door(Blocks.BIRCH_DOOR);
		b.lamps(-4, -1, 4, -1, -4, 3, 4, 3);
		for (int z = -DEEP + 1; z <= DEEP; z++) {
			b.could(0, 0, z, Blocks.CARPET.pick(DyeColor.WHITE).defaultBlockState(), Blocks.CARPET.pick(DyeColor.BLACK).defaultBlockState());
		}
		for (int z = -1; z <= 3; z += 2) {
			for (int x = 2; x <= 5; x++) {
				b.set(x, 0, z, seat(Blocks.BIRCH_STAIRS, Direction.SOUTH));
				b.set(-x, 0, z, seat(Blocks.BIRCH_STAIRS, Direction.SOUTH));
			}
			for (int side = -1; side <= 1; side += 2) {
				b.set(side * 6, 0, z, Blocks.BIRCH_FENCE);
				b.could(side * 6, 1, z, Blocks.POTTED_LILY_OF_THE_VALLEY.defaultBlockState(), Blocks.POTTED_WITHER_ROSE.defaultBlockState());
			}
		}
		for (int side = -1; side <= 1; side += 2) {
			for (int y = 0; y < 3; y++) {
				b.set(side * 2, y, -DEEP, Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
			}
		}
		for (int x = -2; x <= 2; x++) {
			b.set(x, 3, -DEEP, Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
		}
		b.place = new int[] {-1, -DEEP + 1, -90};
		b.person(1, -DEEP + 1, 90.0F, false);
		b.person(-3, 0, 180.0F, false);
		b.person(4, 0, 180.0F, false);
		b.person(-4, 2, 180.0F, false);
		b.person(3, 2, 180.0F, true);
	}

	/** The barn, with all of it in. */
	private static void harvest(Builder b) {
		b.shell(Blocks.PACKED_MUD.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(), Blocks.STRIPPED_OAK_LOG.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z),
			Blocks.OAK_PLANKS.defaultBlockState(), Blocks.GLASS_PANE);
		b.door(Blocks.OAK_DOOR);
		b.lamps(-4, 1, 0, -1, 4, 1);
		BlockState hay = Blocks.HAY_BLOCK.defaultBlockState(), bones = Blocks.BONE_BLOCK.defaultBlockState();
		for (int x = -WIDE; x <= -3; x++) {
			for (int y = 0; y <= Math.min(2, -3 - x); y++) {
				b.could(x, y, -DEEP + 1, hay, bones);
				b.set(x, y, -DEEP, hay);
			}
		}
		for (int i = 0; i < 4; i++) {
			b.could(WIDE - i, 0, -DEEP, Blocks.PUMPKIN.defaultBlockState(), Blocks.CARVED_PUMPKIN.defaultBlockState());
			b.could(WIDE, 0, -DEEP + 2 + i, i % 2 == 0 ? Blocks.MELON.defaultBlockState() : Blocks.PUMPKIN.defaultBlockState(), com.jaymospowers.power.web.reef.ReefBlocks.HIDE.defaultBlockState());
		}
		for (int z = 0; z <= 3; z++) {
			for (int x = -WIDE; x <= -WIDE + 1; x++) {
				b.set(x, -1, z, Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7));
				b.could(x, 0, z, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7), Blocks.DEAD_BUSH.defaultBlockState());
			}
		}
		b.set(2, 0, -DEEP, Blocks.BARREL);
		b.set(1, 0, -DEEP, Blocks.COMPOSTER);
		b.set(WIDE - 1, 1, -DEEP, Blocks.BARREL);
		b.set(3, 0, DEEP, Blocks.OAK_FENCE);
		b.place = new int[] {0, -2, 0};
		b.person(2, -2, 20.0F, false);
		b.person(-3, 1, 250.0F, false);
		b.person(4, 2, 100.0F, true);
		b.person(-2, -2, 330.0F, false);
	}

	/** A rug before the fire, and somebody very small crossing it. */
	private static void steps(Builder b) {
		b.shell(Blocks.OAK_PLANKS.defaultBlockState(), Blocks.DYED_TERRACOTTA.pick(DyeColor.YELLOW).defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(), Blocks.STRIPPED_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z),
			Blocks.BIRCH_PLANKS.defaultBlockState(), Blocks.GLASS_PANE);
		b.door(Blocks.OAK_DOOR);
		b.hearth(0, Blocks.COBBLESTONE);
		b.lamps(-4, 1, 4, 1);
		for (int x = -3; x <= 3; x++) {
			for (int z = -2; z <= 1; z++) {
				boolean edge = Math.abs(x) == 3 || z == -2 || z == 1;
				b.could(x, 0, z, Blocks.CARPET.pick(edge ? DyeColor.RED : DyeColor.ORANGE).defaultBlockState(), Blocks.CARPET.pick(DyeColor.BLACK).defaultBlockState());
			}
		}
		// (night, in one window of a bright day)
		for (int z = -3; z <= 3; z += 2) {
			b.could(-WIDE - 1, 1, z, Builder.pane(Blocks.GLASS_PANE, true), Builder.pane(Blocks.STAINED_GLASS_PANE.pick(DyeColor.BLACK), true));
			b.could(WIDE + 1, 2, z, Builder.pane(Blocks.GLASS_PANE, true), Builder.pane(Blocks.STAINED_GLASS_PANE.pick(DyeColor.BLACK), true));
		}
		for (int y = 0; y < 3; y++) {
			b.could(-WIDE, y, -DEEP, Blocks.BOOKSHELF.defaultBlockState(), com.jaymospowers.power.web.reef.ReefBlocks.HIDE.defaultBlockState());
			b.set(-WIDE + 1, y, -DEEP, Blocks.BOOKSHELF);
		}
		b.set(WIDE, 0, -DEEP, Blocks.CRAFTING_TABLE);
		b.could(WIDE, 1, -DEEP, Blocks.POTTED_POPPY.defaultBlockState(), Blocks.POTTED_DEAD_BUSH.defaultBlockState());
		b.set(WIDE, 0, 3, Blocks.DYED_CANDLE.pick(DyeColor.WHITE).defaultBlockState().setValue(CandleBlock.LIT, true));
		b.set(-WIDE, 0, 3, seat(Blocks.OAK_STAIRS, Direction.WEST));
		b.place = new int[] {-2, 0, -90};
		b.person(2, 0, 90.0F, false);
		b.person(0, 0, 90.0F, true);
	}
}
