package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.past.PastShade;
import com.jaymospowers.power.web.reef.ReefLand;
import com.jaymospowers.power.web.reef.UnburiedShape;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The Unburied, a headless giant that hangs in the dark far out past the King's seat, between living and dead (Andy's pick, 2026-12-29). The
 * land itself has its body ({@link UnburiedShape}). What's here is who's in it, and what it does for him:
 * <ul>
 * <li>{@link #FEWEST} to {@link #MOST} of the people he's killed sleep on it in pale cocoons, your own dead who died in the black among them
 * ({@link BlackDead}), each in a dream of their best day. Put a hand on one and you're in it ({@link BestDay}).</li>
 * <li>With all of them awake a black thread shows, from its neck down into the dark. A Star Piece cuts it.</li>
 * <li>It's what stands him up again: once it's cut, he dies where he falls, wherever that is, and whoever beat him has his place. The two
 * ways there were before ({@link KingSeized}) stay, for whoever never finds this.</li>
 * </ul>
 * It doesn't fight. His drakes circle it. Until it's cut, and once his cage has been opened, the red in the ground runs its way at every beat.
 */
public final class Unburied {
	// ---- tuning ----
	static final int FEWEST = 6, MOST = 10;
	/** Of them, this many at most are your own dead. */
	private static final int OURS = 5;
	/** This near its middle it's about its business, and this near a cocoon whoever's in it is there to be seen (blocks). */
	private static final double NEAR = 260.0, SEEN = 72.0;
	/** How near you come to a sleeper before their day gets ready (blocks). */
	private static final double REACHED = 16.0;
	/** Its guard: how many, how often one comes (ticks), and how far out they go round. */
	private static final int DRAKES = 4, DRAKE_EVERY = 300;
	private static final double OUT = 46.0;
	/** How long the thread can be (blocks), and how fast it goes once it's cut (blocks a tick, each way). */
	private static final int LONGEST = 260, PARTS = 5;
	private static final int BLACK = 0x16121C, RED = 0xD91622, PALE = 0xFFF0C8;
	/** On the figures in the cocoons. */
	static final String TAG = "jaymospowers_unburied";

	/** One of them: which dream ({@link BestDay.Kind}), whose character they were (or nobody's now), what they're called, how they look, and whether they're awake. */
	record Sleeper(String dream, Optional<UUID> player, String name, CompoundTag face, boolean awake) {
		static final Codec<Sleeper> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.STRING.fieldOf("dream").forGetter(Sleeper::dream),
			UUIDUtil.STRING_CODEC.optionalFieldOf("player").forGetter(Sleeper::player), Codec.STRING.optionalFieldOf("name", "").forGetter(Sleeper::name),
			CompoundTag.CODEC.optionalFieldOf("face", new CompoundTag()).forGetter(Sleeper::face), Codec.BOOL.fieldOf("awake").forGetter(Sleeper::awake)).apply(i, Sleeper::new));

		Sleeper faced(CompoundTag face) {
			return new Sleeper(this.dream, this.player, face.getStringOr("name", this.name), face, this.awake);
		}

		Sleeper wakes() {
			return new Sleeper(this.dream, this.player, this.name, this.face, true);
		}
	}

	/** On the Overworld: who's asleep on it, by their place. And that its thread has been cut. */
	static final AttachmentType<List<Sleeper>> SLEEPERS = AttachmentRegistry.create(JaymosPowers.id("unburied_sleepers"), b -> b.persistent(Sleeper.CODEC.listOf()));
	static final AttachmentType<Boolean> CUT = AttachmentRegistry.create(JaymosPowers.id("unburied_cut"), b -> b.persistent(Codec.BOOL));

	public static Block COCOON, THREAD;

	/** On each of those we've made since the server started: any other was saved with its land, and isn't wanted. */
	private static final AttachmentType<Boolean> MADE = AttachmentRegistry.create(JaymosPowers.id("unburied_made"));

	/** Those just loaded that aren't wanted. They go once the tick is over, not while the game is still putting them in. */
	private static final List<Entity> STALE = new java.util.ArrayList<>();
	/** Whoever's in each cocoon just now. */
	private static final Map<Integer, LivingEntity> BODIES = new HashMap<>();
	/** The thread parting: from where, up and down. And that there's none left of it since the server started. */
	private static @Nullable BlockPos parts;
	private static int parted;
	private static boolean clean;

	private Unburied() {
	}

	// ---------------------------------------------------------------- its blocks

	/** A pale cocoon with one of them in it, open at the face. Nothing breaks it. */
	static final class PaleCocoon extends Block {
		static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
		static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

		PaleCocoon(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, HALF);
		}
	}

	/** A length of the thread. */
	static final class Thread extends Block {
		private static final VoxelShape SHAPE = Block.box(5.0, 0.0, 5.0, 11.0, 16.0, 11.0);

		Thread(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}
	}

	static void register() {
		ResourceKey<Block> cocoon = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("pale_cocoon"));
		COCOON = Registry.register(BuiltInRegistries.BLOCK, cocoon, new PaleCocoon(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(-1.0F, 3_600_000.0F).noOcclusion().noLootTable()
			.sound(SoundType.WOOL).lightLevel(state -> 5).setId(cocoon)));
		ResourceKey<Block> thread = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("black_thread"));
		THREAD = Registry.register(BuiltInRegistries.BLOCK, thread, new Thread(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(-1.0F, 3_600_000.0F).noOcclusion().noCollision().noLootTable()
			.sound(SoundType.HONEY_BLOCK).setId(thread)));
		BestDay.register();
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockState state = level.getBlockState(hit.getBlockPos());
			if (player.isSpectator() || level.dimension() != ReefWorld.where || !state.is(COCOON) && !state.is(THREAD)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer by && level instanceof ServerLevel server) {
				if (state.is(COCOON)) {
					dreams(server, hit.getBlockPos(), by);
				} else if (player.getItemInHand(hand).is(PodFuel.STAR_PIECE)) {
					if (cuts(server, hit.getBlockPos())) {
						player.getItemInHand(hand).consume(1, player);
					}
				} else if (hand == net.minecraft.world.InteractionHand.MAIN_HAND && !player.getOffhandItem().is(PodFuel.STAR_PIECE)) {
					by.sendOverlayMessage(Component.translatable("message.jaymospowers.unburied.thread").withStyle(ChatFormatting.GRAY));
				}
			}
			return player.getItemInHand(hand).is(PodFuel.STAR_PIECE) || hand == net.minecraft.world.InteractionHand.MAIN_HAND && !player.getOffhandItem().is(PodFuel.STAR_PIECE) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!entity.entityTags().contains(TAG) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer by && level instanceof ServerLevel server && level.dimension() == ReefWorld.where) {
				dreams(server, entity.blockPosition(), by);
			}
			return InteractionResult.SUCCESS;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !entity.hasAttached(MADE)) {
				// (one that was saved with its land: they're made again)
				STALE.add(entity);
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!STALE.isEmpty()) {
				STALE.forEach(Entity::discard);
				STALE.clear();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BODIES.clear();
			STALE.clear();
			parts = null;
			clean = false;
		});
	}

	// ---------------------------------------------------------------- how it stands

	/** Whether its thread has been cut: he dies where he falls. */
	public static boolean cut(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(CUT, false);
	}

	static List<Sleeper> sleepers(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(SLEEPERS, List.of());
	}

	/** How many are still asleep. */
	static int asleep(MinecraftServer server) {
		return (int) sleepers(server).stream().filter(one -> !one.awake()).count();
	}

	private static boolean allAwake(MinecraftServer server) {
		return !sleepers(server).isEmpty() && asleep(server) == 0;
	}

	/** Everybody back to sleep, and its thread whole: as if nobody had ever come (operators). */
	static void reset(MinecraftServer server) {
		server.overworld().removeAttached(CUT);
		server.overworld().removeAttached(SLEEPERS);
		clean = false;
		parts = null;
		BODIES.values().forEach(Entity::discard);
		BODIES.clear();
	}

	/** Who sleeps on it, chosen once: your own who died in the black first, the rest people of long ago. */
	static List<Sleeper> chosen(MinecraftServer server, RandomSource random) {
		List<Sleeper> all = new ArrayList<>();
		int many = Mth.nextInt(random, FEWEST, MOST), first = random.nextInt(BestDay.Kind.values().length);
		for (BlackDead.One one : BlackDead.all(server, null, BlackDead.One::black)) {
			if (all.size() < Math.min(OURS, many)) {
				all.add(new Sleeper(dream(first + all.size()), Optional.of(one.player()), one.name(), one.face(), false));
			}
		}
		while (all.size() < many) {
			all.add(new Sleeper(dream(first + all.size()), Optional.empty(), "", new CompoundTag(), false));
		}
		return List.copyOf(all);
	}

	private static String dream(int i) {
		BestDay.Kind[] kinds = BestDay.Kind.values();
		return kinds[i % kinds.length].name().toLowerCase(java.util.Locale.ROOT);
	}

	private static void put(MinecraftServer server, int place, Sleeper now) {
		List<Sleeper> all = new ArrayList<>(sleepers(server));
		all.set(place, now);
		server.overworld().setAttached(SLEEPERS, List.copyOf(all));
	}

	// ---------------------------------------------------------------- every tick

	/** For the Reef, while anybody's on it. */
	static void tick(ServerLevel reef, long now) {
		if (parts != null) {
			parting(reef);
		}
		MinecraftServer server = reef.getServer();
		BlockPos hips = ReefLand.unburied(reef);
		if (com.jaymospowers.power.web.ReefHeart.beats(now) && BlackShell.opened(server) && !cut(server)) {
			for (ServerPlayer player : reef.players()) {
				runs(reef, player, hips);
			}
		}
		if (now % 20 != 0) {
			return;
		}
		Vec3 middle = Vec3.atCenterOf(hips);
		if (reef.players().stream().noneMatch(player -> !player.isSpectator() && player.position().distanceToSqr(middle) < NEAR * NEAR)) {
			if (!BODIES.isEmpty()) {
				BODIES.values().forEach(Entity::discard);
				BODIES.clear();
			}
			return;
		}
		if (cut(server)) {
			if (!clean && parts == null) {
				clean = sweep(reef);
			}
			return;
		}
		if (sleepers(server).isEmpty()) {
			server.overworld().setAttached(SLEEPERS, chosen(server, reef.getRandom()));
		}
		lie(reef);
		if (allAwake(server)) {
			hang(reef);
		}
		Vec3 neck = Vec3.atCenterOf(ReefLand.neck(reef));
		if (now % 100 == 0) {
			// (still going, after a fashion)
			reef.playSound(null, neck.x, neck.y, neck.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 5.0F, 0.5F);
			MagicFx.ring(reef, neck, 6.0F, RED);
		}
		if (now % DRAKE_EVERY == 0 && reef.getEntitiesOfClass(ReefDrake.class, AABB.ofSize(middle, 240.0, 160.0, 240.0)).size() < DRAKES) {
			double turn = reef.getRandom().nextDouble() * Math.PI * 2.0;
			ReefDrake drake = ReefWorld.drakeNear(reef, middle.add(Math.cos(turn) * OUT, 30.0, Math.sin(turn) * OUT), reef.getRandom());
			if (drake != null) {
				drake.drawn(middle.add(Math.cos(turn) * OUT, 30.0, Math.sin(turn) * OUT));
			}
		}
	}

	/** The red in the ground under {@code player} runs toward it. */
	private static void runs(ServerLevel reef, ServerPlayer player, BlockPos hips) {
		Vec3 at = player.position(), way = Vec3.atCenterOf(hips).subtract(at).multiply(1.0, 0.0, 1.0);
		if (player.isSpectator() || way.length() < 120.0 || ReefLand.inside(reef, at)) {
			return;
		}
		way = way.normalize();
		Vec3 last = null;
		for (int step = 2; step <= 26; step += 4) {
			Vec3 to = at.add(way.scale(step));
			int ground = reef.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(to.x), Mth.floor(to.z));
			to = new Vec3(to.x, Math.abs(ground - at.y) > 14.0 ? at.y : ground + 0.15, to.z);
			if (last != null) {
				MagicFx.stroke(reef, last, to, null, 0.22F, RED, 24 + step);
			}
			last = to;
		}
	}

	private static boolean there(ServerLevel reef, BlockPos pos) {
		return reef.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}

	/** Which way a cocoon at {@code place} is open: toward the giant's feet side, out of the wind. The same always. */
	private static Direction open(int place) {
		return Direction.from2DDataValue(place * 3);
	}

	/** The cocoons of whoever's still asleep are where they should be, and they're in them. */
	private static void lie(ServerLevel reef) {
		List<Sleeper> all = sleepers(reef.getServer());
		for (int i = 0; i < all.size() && i < UnburiedShape.SEATS; i++) {
			BlockPos foot = ReefLand.sleeper(reef, i);
			LivingEntity body = BODIES.get(i);
			if (!there(reef, foot)) {
				BODIES.remove(i);
				continue;
			}
			if (all.get(i).awake()) {
				continue;
			}
			if (!reef.getBlockState(foot).is(COCOON)) {
				BlockState lower = COCOON.defaultBlockState().setValue(PaleCocoon.FACING, open(i));
				reef.setBlock(foot, lower, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				reef.setBlock(foot.above(), lower.setValue(PaleCocoon.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
			Vec3 at = Vec3.atBottomCenterOf(foot).add(0.0, 0.1875, 0.0);
			boolean seen = reef.players().stream().anyMatch(player -> player.position().distanceToSqr(at) < SEEN * SEEN);
			if (reef.players().stream().anyMatch(player -> player.position().distanceToSqr(at) < REACHED * REACHED)) {
				// (their day's land is made while you walk up to them)
				BestDay.ready(reef.getServer(), i);
			}
			if (!seen && body != null) {
				body.discard();
				BODIES.remove(i);
			} else if (seen && (body == null || body.isRemoved())) {
				Sleeper one = all.get(i);
				LivingEntity made = figure(reef, at, open(i).toYRot(), one.player().orElse(null), one.face());
				if (made == null) {
					continue;
				}
				made.setXRot(38.0F);
				BODIES.put(i, made);
				if (one.face().isEmpty() && again(made) instanceof CompoundTag face) {
					// (somebody of long ago has whatever face they first had)
					put(reef.getServer(), i, one.faced(face));
				}
			}
			if (seen && reef.getRandom().nextInt(4) == 0) {
				reef.sendParticles(MagicFx.wisp(PALE, 0.7F), at.x, at.y + 2.1, at.z, 2, 0.2, 0.1, 0.2, 0.005);
			}
		}
	}

	private static @Nullable CompoundTag again(LivingEntity figure) {
		return KingdomsCompat.call("PastFolk", "again", new Class<?>[] {Entity.class}, null, figure) instanceof CompoundTag face ? face : null;
	}

	/** A figure of somebody, that doesn't think, can't be hurt and isn't kept: with a face, them; of a player with none, their pale shade; else anybody. */
	static @Nullable LivingEntity figure(ServerLevel level, Vec3 at, float yaw, @Nullable UUID player, CompoundTag face) {
		LivingEntity body;
		if (player != null && face.isEmpty()) {
			body = PastShade.stand(level, player, at, yaw);
		} else {
			CompoundTag look = face;
			if (face.isEmpty() || face.size() == 1 && face.contains("child")) {
				look = face.copy();
				CompoundTag any = new CompoundTag();
				any.putBoolean("female", level.getRandom().nextBoolean());
				look.put("look", any);
			}
			body = KingdomsCompat.call("PastFolk", "figure", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, CompoundTag.class}, null, level, at, yaw, look) instanceof LivingEntity one ? one
				: plain(level, at, yaw, face.getBooleanOr("child", false));
		}
		if (body != null) {
			body.setAttached(MADE, true);
			body.addTag(TAG);
			body.setYRot(yaw);
			body.setYHeadRot(yaw);
			body.setYBodyRot(yaw);
		}
		return body;
	}

	/** (Without Kingdoms or MCA) One of the game's own villagers. */
	private static @Nullable LivingEntity plain(ServerLevel level, Vec3 at, float yaw, boolean child) {
		Villager one = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
		if (one == null) {
			return null;
		}
		one.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		one.setBaby(child);
		one.setNoAi(true);
		one.setNoGravity(true);
		one.setSilent(true);
		one.setPermanentlyInvulnerable(true);
		return level.addFreshEntity(one) ? one : null;
	}

	// ---------------------------------------------------------------- waking them

	/** {@code by} has put a hand on the cocoon at {@code pos}, or on whoever's in it. */
	private static void dreams(ServerLevel reef, BlockPos pos, ServerPlayer by) {
		int place = place(reef, pos);
		if (place >= 0 && by.isAlive() && !com.jaymospowers.core.wounds.Downed.isDowned(by)) {
			BestDay.drift(by, place, sleepers(reef.getServer()).get(place));
		}
	}

	/** Whose cocoon is at {@code pos}, or -1. */
	static int place(ServerLevel reef, BlockPos pos) {
		List<Sleeper> all = sleepers(reef.getServer());
		for (int i = 0; i < all.size() && i < UnburiedShape.SEATS; i++) {
			BlockPos foot = ReefLand.sleeper(reef, i);
			if (!all.get(i).awake() && foot.getX() == pos.getX() && foot.getZ() == pos.getZ() && Math.abs(foot.getY() - pos.getY()) <= 1) {
				return i;
			}
		}
		return -1;
	}

	/** Where somebody stands who has woken beside the {@code place}th of them. */
	static Vec3 beside(ServerLevel reef, int place) {
		return Vec3.atBottomCenterOf(ReefLand.sleeper(reef, place).relative(open(place), 2));
	}

	/** The {@code place}th of them wakes: the cocoon falls in, and they go quiet into the dark. */
	static void wakes(MinecraftServer server, int place) {
		List<Sleeper> all = sleepers(server);
		ServerLevel reef = ReefWorld.of(server);
		if (place >= all.size() || all.get(place).awake() || reef == null) {
			return;
		}
		put(server, place, all.get(place).wakes());
		BlockPos foot = ReefLand.sleeper(reef, place);
		reef.getChunk(foot.getX() >> 4, foot.getZ() >> 4);
		reef.setBlock(foot.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		reef.setBlock(foot, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		LivingEntity body = BODIES.remove(place);
		Vec3 at = Vec3.atBottomCenterOf(foot);
		if (body != null) {
			body.discard();
		}
		MagicFx.ring(reef, at.add(0.0, 0.2, 0.0), 3.0F, PALE);
		MagicFx.blast(reef, at.add(0.0, 1.0, 0.0), 2.2F, PALE);
		MagicFx.beam(reef, at.add(0.0, 1.0, 0.0), at.add(0.0, 46.0, 0.0), 0.5F, PALE, 50);
		reef.sendParticles(MagicFx.wisp(PALE, 1.1F), at.x, at.y + 1.0, at.z, 24, 0.3, 0.7, 0.3, 0.03);
		reef.playSound(null, at.x, at.y, at.z, SoundEvents.WOOL_BREAK, SoundSource.NEUTRAL, 1.4F, 0.6F);
		reef.playSound(null, at.x, at.y, at.z, SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, SoundSource.NEUTRAL, 1.6F, 0.6F);
		if (allAwake(server)) {
			Vec3 neck = Vec3.atCenterOf(ReefLand.neck(reef));
			hang(reef);
			Shakes.around(reef, neck, 260.0, 1.4F);
			reef.playSound(null, neck.x, neck.y, neck.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 8.0F, 0.5F);
			MagicFx.ring(reef, neck, 24.0F, RED);
		}
	}

	// ---------------------------------------------------------------- the thread

	/** The thread runs from its neck down to the ground, if it's not there already. */
	static void hang(ServerLevel reef) {
		BlockPos neck = ReefLand.neck(reef);
		if (!there(reef, neck) || reef.getBlockState(neck).is(THREAD)) {
			return;
		}
		BlockState thread = THREAD.defaultBlockState();
		for (int down = 0; down < LONGEST; down++) {
			BlockPos at = neck.below(down);
			if (down > 0 && !reef.getBlockState(at).isAir()) {
				break;
			}
			reef.setBlock(at, thread, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	/** Cut, at {@code pos}. False if it can't be: it's going already, or somebody's still asleep. */
	static boolean cuts(ServerLevel reef, BlockPos pos) {
		MinecraftServer server = reef.getServer();
		if (cut(server) || !allAwake(server)) {
			return false;
		}
		server.overworld().setAttached(CUT, true);
		parts = pos.immutable();
		parted = 0;
		Vec3 at = Vec3.atCenterOf(pos), neck = Vec3.atCenterOf(ReefLand.neck(reef));
		MagicFx.blast(reef, at, 5.0F, 0xFFD070);
		MagicFx.shardBurst(reef, at, 16, 7.0F, 1.0F, BLACK, 40);
		MagicFx.ring(reef, neck, 40.0F, PALE);
		reef.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 4.0F, 0.5F);
		reef.playSound(null, neck.x, neck.y, neck.z, SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 10.0F, 0.5F);
		Shakes.around(reef, at, 300.0, 2.0F);
		// (the light goes out of its neck)
		BlockPos end = ReefLand.neck(reef);
		for (BlockPos near : BlockPos.betweenClosed(end.offset(-15, -15, -15), end.offset(15, 15, 15))) {
			if (there(reef, near) && reef.getBlockState(near) == com.jaymospowers.power.web.reef.ReefBlocks.VEIN.defaultBlockState().setValue(BlockStateProperties.LIT, true)) {
				reef.setBlock(near, com.jaymospowers.power.web.reef.ReefBlocks.VEIN.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		// (and wherever he is, he knows)
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.level().playSound(null, player.getX(), player.getY() + 8.0, player.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.AMBIENT, 1.6F, 0.4F);
			if (ReefWorld.is(player.level())) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.unburied.cut").withStyle(ChatFormatting.DARK_RED));
			}
		}
		return true;
	}

	/** It goes, up and down from where it was cut. */
	private static void parting(ServerLevel reef) {
		BlockPos from = parts;
		for (int i = 0; i < PARTS && from != null; i++, parted++) {
			boolean any = false;
			for (BlockPos at : parted == 0 ? new BlockPos[] {from} : new BlockPos[] {from.above(parted), from.below(parted)}) {
				if (there(reef, at) && reef.getBlockState(at).is(THREAD)) {
					reef.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					any = true;
					if (parted % 4 == 0) {
						reef.sendParticles(MagicFx.wisp(BLACK, 1.2F), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 3, 0.2, 0.4, 0.2, 0.04);
					}
				}
			}
			if (!any && parted > 0) {
				parts = null;
				return;
			}
		}
	}

	/** Whatever's left of it after a restart goes. True once it has been looked for. */
	private static boolean sweep(ServerLevel reef) {
		BlockPos neck = ReefLand.neck(reef);
		if (!there(reef, neck)) {
			return false;
		}
		for (int down = 0; down < LONGEST; down++) {
			if (reef.getBlockState(neck.below(down)).is(THREAD)) {
				reef.setBlock(neck.below(down), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- what it does to him

	/** With the thread cut, he's beaten and there's nothing to stand him up: that's the last of him, and {@code by} has his place. */
	static void dies(ServerLevel level, Mob king, @Nullable ServerPlayer by) {
		Vec3 at = king.position().add(0.0, 1.5, 0.0);
		MagicFx.blast(level, at, 14.0F, BLACK);
		MagicFx.shardBurst(level, at, 40, 18.0F, 1.5F, BLACK, 70);
		MagicFx.ring(level, at, 30.0F, PALE);
		MagicFx.pool(level, king.position().add(0.0, 0.05, 0.0), 6.0F, BLACK, 120);
		Shakes.around(level, at, 160.0, 2.0F);
		king.discard();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			player.level().playSound(null, player.getX(), player.getY() + 10.0, player.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.AMBIENT, 3.0F, 0.4F);
		}
		BlackShell.finish(level.getServer());
		if (by != null) {
			ReefCrown.give(by);
		} else {
			level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y, at.z, new net.minecraft.world.item.ItemStack(ReefWorld.LIVING_BLADE)));
		}
	}

	/** Who beat {@code king}: the last of you to have hurt him, or the nearest of you there. */
	static @Nullable ServerPlayer beater(ServerLevel level, Mob king) {
		if (king.getLastHurtByPlayer() instanceof ServerPlayer by && by.isAlive() && !by.isSpectator()) {
			return by;
		}
		Player near = level.getNearestPlayer(king.getX(), king.getY(), king.getZ(), 96.0, one -> one instanceof Player player && player.isAlive() && !player.isSpectator() && !player.isCreative());
		return near instanceof ServerPlayer by ? by : null;
	}
}
