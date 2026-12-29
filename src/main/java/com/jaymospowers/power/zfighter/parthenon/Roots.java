package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.chrono.future.FutureMachines;
import com.jaymospowers.power.chrono.future.FutureMech;
import com.jaymospowers.power.zfighter.ZFighterPlanetBeats;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Parthenon}'s roots on the world it holds: {@link #MANY} trunks of welded wrecks, down out of the sky and into the ground, plated
 * to suit the land. Each hangs on a {@link Hull.Knot} at its foot. Break three and the last is the way up; its own knot won't open.
 * <ul>
 * <li><b>Guards</b>: {@link LampSoldier}s on their rounds, more sent down as they fall, and the Iron-Master's Hands from the works on
 * Rustfall, one root with his Foreman.</li>
 * <li><b>People</b>: a soldier marches some of the world's folk to a root on a rope, and up it, to be burnt for their heat. Beat the soldier
 * and they run. How many it has had is kept ({@link Site#taken}): they're inside, till somebody gets them out.</li>
 * <li><b>Metal</b>: dropped metal, iron golems and broken pods near a root somebody's by are dragged to it. It makes a soldier of them, or if
 * the root's down, mends it: {@link #MENDS} pieces and it stands again, till three are down at once.</li>
 * </ul>
 * All of it only with somebody near ({@link #NEAR}): a root nobody's by does nothing.
 */
public final class Roots {
	// ---- tuning ----
	static final int MANY = 4, BREAK = 3;
	/** How far out from the first one to come there they stand (blocks; each its own), and how far one is moved for better ground. */
	private static final int[] OUT = {72, 118, 150, 184};
	private static final int SHIFT = 28, TRIES = 40;
	/** How high one stands off the ground, how deep it goes in, and what's left of one that's down (blocks). */
	public static final int HIGH = 58;
	static final int DEEP = 4, STUMP = 5;
	/** Under a roof of rock, the most height there is to stand in, and the room cleared round its foot. */
	private static final int ROOF = 122, ROOM = 8;
	/** How far off its middle any of it is (blocks). */
	private static final int WIDE = 9;
	/** Layers it grows, and comes down, in one go; and how often (ticks). */
	private static final int GROWS = 2, FALLS = 3, EVERY = 2;
	/** Somebody this near and it's awake (blocks). */
	static final double NEAR = 72.0, BUILDS = 150.0;
	/** Soldiers round each root, and more for every world it has had; the most awake at once round one player; how often one more comes (ticks). */
	private static final int SOLDIERS = 4, MORE = 1, MOST = 12, SOLDIER_EVERY = 500;
	/** Tougher (share more health) for each more player on that world, and for each world it has had. */
	private static final double PLAYERS_MORE = 0.35, VISITS_MORE = 0.15;
	private static final int HANDS = 2;
	static final double HAND_HEALTH = 160.0, FOREMAN_HEALTH = 440.0;
	/** Metal: how near it's taken from, how often it's looked for (ticks), how long a dropped thing is left lying first, and how fast it's dragged. */
	private static final double PULLS = 20.0, DRAG = 0.34;
	private static final int PULL_EVERY = 10, LIES = 60;
	/** Pieces of metal that mend a root, and that make a soldier; a golem and a wreck in pieces. */
	static final int MENDS = 48, SOLDIER_METAL = 12, GOLEM = 32, WRECK = 24;
	/** People: how often some are marched off (ticks), how many, the most it has of them, how near a root they're found, and how fast they're taken up. */
	private static final int MARCH_EVERY = 1800, MARCHED = 3;
	public static final int MOST_TAKEN = 9;
	private static final double FOLK_NEAR = 56.0, UP = 0.16;

	/** On its soldiers and machines, and on the people they lead off. */
	public static final String GUARD = "jaymospowers_parthenon", CAPTIVE = "jaymospowers_parthenon_captive";
	/** On those of a world's people it has fetched from out of sight. */
	private static final String FOLK = "jaymospowers_parthenon_folk";

	private static final List<TagKey<Item>> METAL = List.of(common("ingots"), common("nuggets"), common("raw_materials"), common("storage_blocks/iron"),
		common("storage_blocks/copper"), common("storage_blocks/gold"), common("storage_blocks/raw_iron"));

	/** One root: where it stands (its height not known till its land is seen), how many layers of it there are, whether it's down, the metal it has had, and whether its machines are out. */
	record Root(BlockPos foot, boolean seated, int layers, boolean down, int metal, boolean manned) {
		static final Codec<Root> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("foot").forGetter(Root::foot),
			Codec.BOOL.optionalFieldOf("seated", false).forGetter(Root::seated),
			Codec.INT.optionalFieldOf("layers", 0).forGetter(Root::layers),
			Codec.BOOL.optionalFieldOf("down", false).forGetter(Root::down),
			Codec.INT.optionalFieldOf("metal", 0).forGetter(Root::metal),
			Codec.BOOL.optionalFieldOf("manned", false).forGetter(Root::manned)).apply(i, Root::new));

		Root seat(BlockPos at) {
			return new Root(at, true, this.layers, this.down, this.metal, this.manned);
		}

		Root layers(int layers) {
			return new Root(this.foot, this.seated, layers, this.down, this.metal, this.manned);
		}

		Root down(boolean down) {
			return new Root(this.foot, this.seated, this.layers, down, 0, this.manned);
		}

		Root metal(int metal) {
			return new Root(this.foot, this.seated, this.layers, this.down, metal, this.manned);
		}

		Root man() {
			return new Root(this.foot, this.seated, this.layers, this.down, this.metal, true);
		}

		BlockPos knot() {
			return this.foot.offset(0, 2, 4);
		}
	}

	/** The roots of one hold ({@link Parthenon.Star#hold}), and how many people it has had up them. */
	record Site(int hold, int world, List<Root> roots, int taken) {
		static final Site NONE = new Site(-1, Parthenon.NONE, List.of(), 0);
		static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("hold").forGetter(Site::hold),
			Codec.INT.fieldOf("world").forGetter(Site::world),
			Root.CODEC.listOf().fieldOf("roots").forGetter(Site::roots),
			Codec.INT.optionalFieldOf("taken", 0).forGetter(Site::taken)).apply(i, Site::new));

		int down() {
			return (int) this.roots.stream().filter(Root::down).count();
		}

		Site with(int index, Root root) {
			List<Root> roots = new ArrayList<>(this.roots);
			roots.set(index, root);
			return new Site(this.hold, this.world, List.copyOf(roots), this.taken);
		}

		Site taken(int taken) {
			return new Site(this.hold, this.world, this.roots, taken);
		}
	}

	/** Server → client: where the roots stand, and which are down (a bit each). */
	public record Sync(int world, List<BlockPos> feet, int down) implements CustomPacketPayload {
		public static final Sync NONE = new Sync(Parthenon.NONE, List.of(), 0);
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("parthenon_roots"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.world - Parthenon.NONE);
				buf.writeVarInt(p.feet.size());
				p.feet.forEach(buf::writeBlockPos);
				buf.writeVarInt(p.down);
			},
			buf -> {
				int world = buf.readVarInt() + Parthenon.NONE, many = buf.readVarInt();
				List<BlockPos> feet = new ArrayList<>();
				for (int i = 0; i < many; i++) {
					feet.add(buf.readBlockPos());
				}
				return new Sync(world, List.copyOf(feet), buf.readVarInt());
			});

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	/** On the Overworld: the roots of the hold it has now, or had last. */
	static final AttachmentType<Site> SITE = AttachmentRegistry.create(JaymosPowers.id("parthenon_roots"), b -> b.persistent(Site.CODEC));

	/** What one root's layers were laid over (its foot, then each block's place and what it was): put back as they go. */
	record Was(BlockPos foot, List<BlockState> kinds, List<Integer> at) {
		static final Codec<Was> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("foot").forGetter(Was::foot),
			BlockState.CODEC.listOf().fieldOf("kinds").forGetter(Was::kinds),
			Codec.INT.listOf().fieldOf("at").forGetter(Was::at)).apply(i, Was::new));

		static int pack(int x, int h, int z, int kind) {
			return x + WIDE | z + WIDE << 5 | h + DEEP << 10 | kind << 17;
		}

		static int high(int packed) {
			return (packed >> 10 & 127) - DEEP;
		}
	}

	/** On the world they stand on: what was there before them. */
	static final AttachmentType<List<Was>> WAS = AttachmentRegistry.create(JaymosPowers.id("parthenon_was"), b -> b.persistent(Was.CODEC.listOf()));
	/** On a world: where roots were left standing by a hold that's over. They come down when somebody next comes by. */
	static final AttachmentType<List<BlockPos>> LEFT = AttachmentRegistry.create(JaymosPowers.id("parthenon_left"), b -> b.persistent(BlockPos.CODEC.listOf()));

	/** Of those, how far down each coming down now has got (its top). */
	private static final Map<BlockPos, Integer> COMING_DOWN = new HashMap<>();

	public static EntityType<LampSoldier> SOLDIER;

	/** The client's. */
	private static volatile Sync seen = Sync.NONE;

	private Roots() {
	}

	private static TagKey<Item> common(String path) {
		return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", path));
	}

	static void init() {
		Hull.init();
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("lamp_soldier"));
		SOLDIER = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<LampSoldier>of(LampSoldier::new, MobCategory.MONSTER)
			.sized(0.7F, 2.1F).eyeHeight(1.85F).clientTrackingRange(8).noLootTable().build(key));
		FabricDefaultAttributeRegistry.register(SOLDIER, LampSoldier.createAttributes());
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (one saved far off before the hold ended)
			if (entity instanceof Mob mob && stray(mob, level)) {
				level.getServer().execute(() -> {
					if (mob.entityTags().contains(CAPTIVE)) {
						free(mob);
					} else {
						mob.discard();
					}
				});
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, sync(server)));
	}

	/** Whether {@code mob} is of a hold that's over: one of its soldiers, machines or captives on a world it takes, and hasn't got now. */
	static boolean stray(Mob mob, ServerLevel level) {
		if (!mob.entityTags().contains(GUARD) && !mob.entityTags().contains(CAPTIVE)) {
			return false;
		}
		int world = ZFighterSpace.indexOf(level.dimension());
		Parthenon.Star star = Parthenon.at(level.getServer());
		return Arrays.stream(Parthenon.WORLDS).anyMatch(w -> w == world) && !(star.holds() && star.world() == world);
	}

	static void forget() {
		seen = Sync.NONE;
		COMING_DOWN.clear();
	}

	/** The client's roots. */
	public static Sync seen() {
		return seen;
	}

	public static void seen(Sync sync) {
		seen = sync;
	}

	static Site at(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(SITE, Site.NONE);
	}

	private static Sync sync(MinecraftServer server) {
		Site site = at(server);
		Parthenon.Star star = Parthenon.at(server);
		if (!star.holds() || site.hold != star.hold()) {
			return Sync.NONE;
		}
		int down = 0;
		for (int i = 0; i < site.roots.size(); i++) {
			down |= site.roots.get(i).down ? 1 << i : 0;
		}
		return new Sync(site.world, site.roots.stream().map(Root::foot).toList(), down);
	}

	static void set(MinecraftServer server, Site site, boolean tell) {
		server.overworld().setAttached(SITE, site);
		if (tell) {
			tell(server);
		}
	}

	static void tell(MinecraftServer server) {
		Sync sync = sync(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, sync);
		}
	}

	/** Whether three are down and the last is the way up. */
	static boolean open(Site site) {
		return site.down() >= BREAK;
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server, Parthenon.Star star) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (int world : Parthenon.WORLDS) {
			ServerLevel level = Parthenon.level(server, world);
			if (level != null && !level.players().isEmpty()) {
				clear(level);
			}
		}
		ServerLevel level = star.holds() ? Parthenon.level(server, star.world()) : null;
		if (level == null || level.players().isEmpty()) {
			return;
		}
		if (Inside.ending(server)) {
			// (its heart has stopped: they stand till the whole of it goes)
			return;
		}
		if (at(server).hold != star.hold()) {
			over(server);
			strike(server, level, star);
			return;
		}
		Copies.tick(server, level, star);
		Inside.climbed(server, level, at(server));
		for (int i = 0; i < at(server).roots.size(); i++) {
			// (each may change the site)
			Root root = at(server).roots.get(i);
			if (near(level, root.foot, BUILDS) != null && made(level, root.foot)) {
				stand(server, level, star, i, root);
			}
		}
	}

	/** The hold's over: whatever ran its soldiers has stopped, and its roots come down as somebody comes by each ({@link #clear}). */
	static void over(MinecraftServer server) {
		Site site = at(server);
		ServerLevel level = Parthenon.level(server, site.world);
		if (level != null) {
			List<BlockPos> left = new ArrayList<>(level.getAttachedOrElse(LEFT, List.of()));
			site.roots.stream().filter(root -> root.layers > 0).map(Root::foot).forEach(left::add);
			level.setAttached(LEFT, List.copyOf(left));
			level.players().forEach(p -> letGo(level, p.getBoundingBox().inflate(NEAR * 2.0)));
		}
		if (site.world != Parthenon.NONE) {
			set(server, Site.NONE, true);
			Copies.over(server);
		}
	}

	/** Roots left standing on {@code level} by a hold that's over come down from the top as somebody comes by. */
	private static void clear(ServerLevel level) {
		List<BlockPos> all = level.getAttachedOrElse(LEFT, List.of());
		for (BlockPos foot : all) {
			if (near(level, foot, BUILDS) == null || !made(level, foot)) {
				continue;
			}
			int top = COMING_DOWN.getOrDefault(foot, HIGH);
			if (top == HIGH) {
				letGo(level, new AABB(foot).inflate(NEAR));
			}
			for (int i = 0; i < FALLS && top >= -DEEP; i++) {
				unlay(level, foot, top--);
			}
			crumble(level, foot, top);
			COMING_DOWN.put(foot, top);
			if (top < -DEEP) {
				COMING_DOWN.remove(foot);
				List<BlockPos> rest = new ArrayList<>(level.getAttachedOrElse(LEFT, List.of()));
				rest.remove(foot);
				level.setAttached(LEFT, List.copyOf(rest));
				List<Was> was = new ArrayList<>(level.getAttachedOrElse(WAS, List.of()));
				was.removeIf(w -> w.foot.equals(foot));
				level.setAttached(WAS, List.copyOf(was));
			}
		}
	}

	private static void crumble(ServerLevel level, BlockPos foot, int h) {
		if (Math.floorMod(h, 6) < FALLS) {
			BlockPos top = foot.above(Math.max(0, h));
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Hull.PLATE.defaultBlockState()), true, false, top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 50, 2.0, 1.0, 2.0, 0.2);
			level.playSound(null, top, SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 4.0F, 0.5F);
		}
	}

	private static @Nullable ServerPlayer near(ServerLevel level, BlockPos at, double far) {
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && Math.hypot(player.getX() - at.getX(), player.getZ() - at.getZ()) < far) {
				return player;
			}
		}
		return null;
	}

	private static boolean made(ServerLevel level, BlockPos at) {
		return Loaded.made(level, at.getX() - 14, at.getZ() - 14, at.getX() + 14, at.getZ() + 14);
	}

	/** They strike down round whoever's first there. */
	private static void strike(MinecraftServer server, ServerLevel level, Parthenon.Star star) {
		ServerPlayer first = level.players().getFirst();
		RandomSource random = level.getRandom();
		double turn = random.nextDouble() * Math.PI * 2.0;
		List<Root> roots = new ArrayList<>();
		for (int i = 0; i < MANY; i++) {
			double a = turn + Math.PI * 2.0 * i / MANY + (random.nextDouble() - 0.5) * 0.6;
			roots.add(new Root(BlockPos.containing(first.getX() + Math.cos(a) * OUT[i], first.getY(), first.getZ() + Math.sin(a) * OUT[i]), false, 0, false, 0, false));
		}
		set(server, new Site(star.hold(), star.world(), List.copyOf(roots), 0), true);
	}

	private static void stand(MinecraftServer server, ServerLevel level, Parthenon.Star star, int index, Root root) {
		if (!root.seated) {
			BlockPos seat = seat(level, root.foot);
			set(server, at(server).with(index, root.seat(seat)), true);
			if (level.dimensionType().hasCeiling()) {
				room(level, seat);
			}
			level.playSound(null, seat, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.AMBIENT, 6.0F, 0.5F);
			Shakes.around(level, Vec3.atCenterOf(seat), 80.0, 1.2F);
			return;
		}
		int full = HIGH + DEEP + 1;
		if (root.down) {
			fall(server, level, index, root);
		} else if (root.layers < full) {
			// (it comes down out of the sky: the top of it is there first)
			Root now = root;
			for (int i = 0; i < GROWS && now.layers < full; i++) {
				lay(level, root.foot, star.world(), HIGH - now.layers, open(at(server)));
				now = now.layers(now.layers + 1);
			}
			set(server, at(server).with(index, now), false);
			if (now.layers >= full) {
				landed(level, root.foot);
			}
			return;
		} else if (!knotted(server, level, index, root)) {
			return;
		} else if (open(at(server))) {
			// (the way up: whatever's shot off it grows back, a layer at a time)
			lay(level, root.foot, star.world(), server.getTickCount() / EVERY % full - DEEP, true);
		}
		ServerPlayer near = near(level, root.foot, NEAR);
		if (near == null || !level.isPositionEntityTicking(root.foot)) {
			return;
		}
		int now = server.getTickCount();
		if (!root.manned && !root.down) {
			machines(level, root.foot, index);
			for (int i = 0; i < SOLDIERS; i++) {
				soldier(level, root.foot);
			}
			set(server, at(server).with(index, root.man()), false);
		}
		if (!root.down && (now + index * 40) % SOLDIER_EVERY < EVERY && soldiers(level, root.foot, 40.0) < SOLDIERS + MORE * star.visits()) {
			soldier(level, root.foot);
		}
		if ((now + index) % PULL_EVERY < EVERY) {
			metal(server, level, index);
			folk(server, level, index);
		}
		if (!root.down && (now + index * 450) % MARCH_EVERY < EVERY) {
			march(server, level, root.foot);
		}
	}

	private static void landed(ServerLevel level, BlockPos foot) {
		level.playSound(null, foot, SoundEvents.ANVIL_LAND, SoundSource.AMBIENT, 6.0F, 0.4F);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, false, foot.getX() + 0.5, foot.getY() + 1.0, foot.getZ() + 0.5, 60, 5.0, 0.6, 5.0, 0.03);
		Shakes.around(level, Vec3.atCenterOf(foot), 60.0, 1.8F);
	}

	/** Sees to its knot: shut on the last one left; and if it's been broken, the root is down. False once it is. */
	private static boolean knotted(MinecraftServer server, ServerLevel level, int index, Root root) {
		Site site = at(server);
		BlockState knot = level.getBlockState(root.knot()), wanted = Hull.KNOT.defaultBlockState().setValue(Hull.Knot.SHUT, open(site));
		if (knot == wanted) {
			return true;
		}
		if (knot.is(Hull.KNOT) || open(site)) {
			level.setBlock(root.knot(), wanted, Block.UPDATE_ALL);
			return true;
		}
		set(server, site.with(index, root.down(true)), true);
		int down = site.down() + 1;
		Vec3 at = Vec3.atCenterOf(root.knot());
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, at.x, at.y, at.z, 2, 1.0, 1.0, 1.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 5.0F, 0.5F);
		Shakes.around(level, at, 70.0, 2.2F);
		for (ServerPlayer player : level.players()) {
			player.sendOverlayMessage(down >= BREAK ? Component.translatable("message.jaymospowers.parthenon.root_last")
				: Component.translatable("message.jaymospowers.parthenon.root_down", down, BREAK));
		}
		return false;
	}

	/** It comes down from the top, till only its stump's left. */
	private static void fall(MinecraftServer server, ServerLevel level, int index, Root root) {
		int have = root.layers;
		if (have <= STUMP + DEEP) {
			return;
		}
		for (int i = 0; i < FALLS && have > STUMP + DEEP; i++) {
			have--;
			unlay(level, root.foot, have - DEEP);
		}
		crumble(level, root.foot, have - DEEP);
		set(server, at(server).with(index, root.layers(have)), false);
	}

	// ---------------------------------------------------------------- what it's made of

	/** How thick it is, {@code h} blocks up from its foot. */
	private static double thick(int h) {
		return h < 3 ? 4.2 : h < 8 ? 3.4 : h < 30 ? 2.9 : 2.3;
	}

	/** Whether (x, z) off its middle is part of it, {@code h} blocks up: the trunk, and near the ground four fins. */
	private static boolean part(int x, int z, int h) {
		double thick = thick(h);
		if (x * x + z * z <= thick * thick) {
			return true;
		}
		return h < 14 && Math.abs(x) == Math.abs(z) && Math.abs(x) * 1.42 <= thick + (14 - h) * 0.42;
	}

	/** Lays layer {@code h}, plated for {@code world}: over whatever's there, but nothing that's built. */
	static void lay(ServerLevel level, BlockPos foot, int world, int h, boolean shut) {
		int rung = (int) Math.floor(thick(h)) + 1;
		BlockState plate = Hull.plate(world);
		List<BlockState> kinds = new ArrayList<>();
		List<Integer> was = new ArrayList<>();
		for (int x = -WIDE; x <= WIDE; x++) {
			for (int z = -WIDE; z <= WIDE; z++) {
				if (part(x, z, h)) {
					put(level, foot, x, h, z, hot(x, z, h) ? Hull.WELD.defaultBlockState() : plate, kinds, was);
				} else if (h >= 0 && z == 0 && Math.abs(x) == rung) {
					put(level, foot, x, h, z, Hull.RUNGS.defaultBlockState().setValue(LadderBlock.FACING, x > 0 ? Direction.EAST : Direction.WEST), kinds, was);
				}
			}
		}
		if (h >= 0 && h <= 3) {
			// (nothing over its knot's face)
			for (int x = -1; x <= 1; x++) {
				put(level, foot, x, h, 5, Blocks.AIR.defaultBlockState(), kinds, was);
			}
		}
		if (h == 2) {
			put(level, foot, 0, h, 4, Hull.KNOT.defaultBlockState().setValue(Hull.Knot.SHUT, shut), kinds, was);
			put(level, foot, -1, h, 4, Hull.WELD.defaultBlockState(), kinds, was);
			put(level, foot, 1, h, 4, Hull.WELD.defaultBlockState(), kinds, was);
		}
		if (!was.isEmpty()) {
			keep(level, foot, kinds, was);
		}
	}

	private static void put(ServerLevel level, BlockPos foot, int x, int h, int z, BlockState state, List<BlockState> kinds, List<Integer> was) {
		BlockPos at = foot.offset(x, h, z);
		BlockState there = level.getBlockState(at);
		if (there == state || !level.isInWorldBounds(at) || there.hasBlockEntity() || GreyLand.built(there) || there.is(Blocks.BEDROCK)) {
			return;
		}
		if (!there.isAir() && !Hull.of(there)) {
			int kind = kinds.indexOf(there);
			if (kind < 0) {
				kind = kinds.size();
				kinds.add(there);
			}
			was.add(Was.pack(x, h, z, kind));
		}
		level.setBlock(at, state, state.is(Hull.KNOT) ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	/** Adds what a layer was laid over to what's kept of the root at {@code foot}. */
	private static void keep(ServerLevel level, BlockPos foot, List<BlockState> kinds, List<Integer> was) {
		List<Was> all = new ArrayList<>(level.getAttachedOrElse(WAS, List.of()));
		Was old = all.stream().filter(w -> w.foot.equals(foot)).findFirst().orElse(new Was(foot, List.of(), List.of()));
		all.remove(old);
		List<BlockState> kept = new ArrayList<>(old.kinds);
		List<Integer> at = new ArrayList<>(old.at);
		for (int one : was) {
			BlockState state = kinds.get(one >>> 17);
			int kind = kept.indexOf(state);
			if (kind < 0) {
				kind = kept.size();
				kept.add(state);
			}
			at.add(one & (1 << 17) - 1 | kind << 17);
		}
		all.add(new Was(foot, List.copyOf(kept), List.copyOf(at)));
		level.setAttached(WAS, List.copyOf(all));
	}

	/** Whether the weld at (x, z), {@code h} up, is still hot: a line of them winding up it. */
	private static boolean hot(int x, int z, int h) {
		double thick = thick(h);
		if (x * x + z * z < (thick - 1.2) * (thick - 1.2)) {
			return false;
		}
		double a = Math.atan2(z, x) + h * 0.32;
		return Math.abs(Mth.wrapDegrees(Math.toDegrees(a))) < 16.0 || h % 11 == 7;
	}

	/** Takes layer {@code h} away again, and puts back what it was laid over. */
	static void unlay(ServerLevel level, BlockPos foot, int h) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = -WIDE; x <= WIDE; x++) {
			for (int z = -WIDE; z <= WIDE; z++) {
				if (Hull.of(level.getBlockState(at.set(foot.getX() + x, foot.getY() + h, foot.getZ() + z)))) {
					level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
		List<Was> all = level.getAttachedOrElse(WAS, List.of());
		Was was = all.stream().filter(w -> w.foot.equals(foot)).findFirst().orElse(null);
		if (was == null || was.at.stream().noneMatch(one -> Was.high(one) == h)) {
			return;
		}
		List<Integer> rest = new ArrayList<>();
		for (int one : was.at) {
			if (Was.high(one) != h) {
				rest.add(one);
				continue;
			}
			at.set(foot.getX() + (one & 31) - WIDE, foot.getY() + h, foot.getZ() + (one >> 5 & 31) - WIDE);
			if (level.getBlockState(at).isAir()) {
				level.setBlock(at, was.kinds.get(one >>> 17), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		List<Was> now = new ArrayList<>(all);
		now.remove(was);
		now.add(new Was(foot, was.kinds, List.copyOf(rest)));
		level.setAttached(WAS, List.copyOf(now));
	}

	/** Good ground for it near {@code about}: dry, open and not built on, or the best of what there is. */
	private static BlockPos seat(ServerLevel level, BlockPos about) {
		RandomSource random = level.getRandom();
		BlockPos last = about;
		boolean roof = level.dimensionType().hasCeiling();
		for (int i = 0; i < TRIES; i++) {
			int off = i == 0 ? 0 : SHIFT * i / TRIES + 4;
			int x = about.getX() + (off == 0 ? 0 : random.nextInt(off * 2 + 1) - off), z = about.getZ() + (off == 0 ? 0 : random.nextInt(off * 2 + 1) - off);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos at = new BlockPos(x, roof ? floor(level, x, z) : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			last = at;
			BlockState ground = level.getBlockState(at.below());
			if (ground.getFluidState().isEmpty() && (ground.is(GreyLand.SPENT) || GreyLand.after(ground) != null) && !built(level, at)) {
				return at;
			}
		}
		return last;
	}

	private static boolean built(ServerLevel level, BlockPos at) {
		for (int x = -8; x <= 8; x += 2) {
			for (int z = -8; z <= 8; z += 2) {
				for (int y = -1; y <= 3; y += 2) {
					BlockState state = level.getBlockState(at.offset(x, y, z));
					if (GreyLand.built(state) || state.hasBlockEntity()) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** A cave's floor at (x, z), or half way up if it's all rock there. */
	private static int floor(ServerLevel level, int x, int z) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int open = 0;
		for (int y = ROOF - HIGH; y > 30; y--) {
			boolean air = level.getBlockState(at.set(x, y, z)).isAir();
			if (!air && open >= 4) {
				return y + 1;
			}
			open = air ? open + 1 : 0;
		}
		return 48;
	}

	/** Under a roof of rock: room to stand in round its foot. */
	private static void room(ServerLevel level, BlockPos foot) {
		for (BlockPos at : BlockPos.betweenClosed(foot.offset(-ROOM - 3, 0, -ROOM - 3), foot.offset(ROOM + 3, 6, ROOM + 3))) {
			double x = at.getX() - foot.getX(), y = at.getY() - foot.getY(), z = at.getZ() - foot.getZ();
			BlockState state = level.getBlockState(at);
			if (x * x + z * z + y * y * 2.2 < (ROOM + 3) * (ROOM + 3) && !state.isAir() && !state.is(Blocks.BEDROCK) && !state.hasBlockEntity() && !GreyLand.built(state)) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
	}

	// ---------------------------------------------------------------- what guards it

	/** Its soldiers within {@code far} of {@code at}. */
	private static int soldiers(ServerLevel level, BlockPos at, double far) {
		return level.getEntitiesOfClass(LampSoldier.class, new AABB(at).inflate(far), LivingEntity::isAlive).size();
	}

	/** One more soldier climbs down the root at {@code foot}, if there aren't enough awake already. */
	static @Nullable LampSoldier soldier(ServerLevel level, BlockPos foot) {
		return soldiers(level, foot, NEAR * 1.5) >= MOST ? null : spawn(level, spot(level, foot, 7, 14), foot);
	}

	static @Nullable LampSoldier spawn(ServerLevel level, @Nullable Vec3 at, BlockPos home) {
		LampSoldier soldier = at == null ? null : SOLDIER.create(level, EntitySpawnReason.EVENT);
		if (soldier == null) {
			return null;
		}
		soldier.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		soldier.addTag(GUARD);
		soldier.setHomeTo(home, 22);
		toughen(level, soldier, soldier.getMaxHealth());
		level.addFreshEntity(soldier);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1.0, at.z, 10, 0.3, 0.6, 0.3, 0.1);
		return soldier;
	}

	/** {@code health} to it, and more with more players there and for every world the star has had. */
	static void toughen(ServerLevel level, LivingEntity who, double health) {
		double more = 1.0 + PLAYERS_MORE * Math.max(0, Math.min(3, level.players().size() - 1)) + VISITS_MORE * Parthenon.at(level.getServer()).visits();
		who.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health * more);
		who.setHealth(who.getMaxHealth());
	}

	/** Somewhere to stand {@code least} to {@code most} blocks off {@code foot}, on about its level. */
	static @Nullable Vec3 spot(ServerLevel level, BlockPos foot, int least, int most) {
		RandomSource random = level.getRandom();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < 24; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, off = least + random.nextDouble() * (most - least);
			int x = Mth.floor(foot.getX() + Math.cos(a) * off), z = Mth.floor(foot.getZ() + Math.sin(a) * off);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			for (int y = foot.getY() + 7; y > foot.getY() - 9; y--) {
				if (level.getBlockState(at.set(x, y - 1, z)).isFaceSturdy(level, at, Direction.UP) && level.getBlockState(at.set(x, y, z)).getCollisionShape(level, at).isEmpty()
					&& level.getBlockState(at.set(x, y + 1, z)).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.set(x, y + 2, z)).getCollisionShape(level, at).isEmpty()
					&& level.getFluidState(at.set(x, y, z)).isEmpty()) {
					return new Vec3(x + 0.5, y, z + 0.5);
				}
			}
		}
		return null;
	}

	/** The Iron-Master's machines at the root at {@code foot}: his Hands, and at the third his Foreman. */
	private static void machines(ServerLevel level, BlockPos foot, int index) {
		for (int i = 0; i < HANDS + (index == 2 ? 1 : 0); i++) {
			boolean foreman = i == HANDS;
			Vec3 at = spot(level, foot, 9, 18);
			FutureMech mech = at == null ? null : (foreman ? FutureMachines.MECH : FutureMachines.ANDROID_MECH).create(level, EntitySpawnReason.EVENT);
			if (mech == null) {
				continue;
			}
			mech.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
			mech.addTag(GUARD);
			if (!foreman) {
				mech.addTag(FutureMech.QUIET_TAG);
			}
			mech.setCustomName(Component.translatable("entity.jaymospowers.factory." + (foreman ? "foreman" : "hand")));
			toughen(level, mech, foreman ? FOREMAN_HEALTH : HAND_HEALTH);
			mech.setPersistenceRequired();
			mech.setHomeTo(foot, 20);
			level.addFreshEntity(mech);
		}
	}

	/** Whatever ran them has stopped: its soldiers and machines in {@code box} drop where they stand, and the people it had on a rope are free. */
	static void letGo(ServerLevel level, AABB box) {
		for (Mob mob : level.getEntitiesOfClass(Mob.class, box, e -> e.isAlive() && (e.entityTags().contains(GUARD) || e.entityTags().contains(CAPTIVE)))) {
			if (mob.entityTags().contains(CAPTIVE)) {
				free(mob);
			} else if (mob instanceof LampSoldier soldier) {
				soldier.drop(level);
			} else {
				mob.kill(level);
			}
		}
	}

	// ---------------------------------------------------------------- the metal

	static boolean metal(ItemEntity item) {
		return METAL.stream().anyMatch(item.getItem()::is);
	}

	/** Loose metal near the root is dragged to it, and what reaches it is used. */
	private static void metal(MinecraftServer server, ServerLevel level, int index) {
		Root root = at(server).roots.get(index);
		if (root.down && open(at(server))) {
			return;
		}
		Vec3 mouth = Vec3.atCenterOf(root.knot()).add(0.0, -1.0, 1.0);
		int fed = 0;
		for (Entity loose : level.getEntities((Entity) null, new AABB(root.foot).inflate(PULLS, 14.0, PULLS), Roots::loose)) {
			Vec3 to = mouth.subtract(loose.position());
			if (to.horizontalDistance() < 3.2) {
				fed += use(level, loose);
				continue;
			}
			Vec3 way = to.normalize();
			loose.setDeltaMovement(way.x * DRAG, loose.onGround() ? 0.16 : loose.getDeltaMovement().y, way.z * DRAG);
			loose.needsSync = true;
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, loose.getX(), loose.getY() + 0.3, loose.getZ(), 2, 0.2, 0.2, 0.2, 0.02);
		}
		if (fed == 0) {
			return;
		}
		level.playSound(null, root.knot(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.2F, 0.6F);
		level.sendParticles(ParticleTypes.LAVA, mouth.x, mouth.y + 1.0, mouth.z, 8, 0.4, 0.4, 0.4, 0.0);
		int metal = root.metal + fed;
		if (root.down) {
			if (metal >= MENDS) {
				// (it grows again from its stump: laid anew from the top, as it first came)
				set(server, at(server).with(index, root.down(false).layers(0)), true);
				level.players().forEach(p -> p.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.root_mended")));
				return;
			}
		} else if (metal >= SOLDIER_METAL && soldier(level, root.foot) != null) {
			metal -= SOLDIER_METAL;
		}
		set(server, at(server).with(index, root.metal(Math.min(metal, MENDS))), false);
	}

	private static boolean loose(Entity e) {
		return e instanceof ItemEntity item ? item.isAlive() && item.getAge() > LIES && metal(item)
			: e instanceof IronGolem golem ? golem.isAlive() : e instanceof PodEntity pod && !pod.complete() && pod.getPassengers().isEmpty();
	}

	/** What's reached it goes in: how many pieces of metal that was. */
	private static int use(ServerLevel level, Entity loose) {
		if (loose instanceof ItemEntity item) {
			int count = item.getItem().getCount();
			item.discard();
			return count;
		}
		if (loose instanceof IronGolem golem) {
			golem.hurtServer(level, level.damageSources().generic(), 8.0F);
			return golem.isAlive() ? 0 : GOLEM;
		}
		loose.discard();
		return WRECK;
	}

	// ---------------------------------------------------------------- the people

	/** A soldier marches some of the world's people off to the root at {@code foot}: those living near it, or some it has fetched from farther off. */
	static void march(MinecraftServer server, ServerLevel level, BlockPos foot) {
		AABB about = new AABB(foot).inflate(FOLK_NEAR, 24.0, FOLK_NEAR);
		List<Mob> had = level.getEntitiesOfClass(Mob.class, about, e -> e.entityTags().contains(CAPTIVE));
		if (at(server).taken + had.size() >= MOST_TAKEN || !had.isEmpty()) {
			return;
		}
		List<Mob> folk = new ArrayList<>(level.getEntitiesOfClass(Mob.class, about, e -> mayTake(e)));
		Vec3 from = folk.isEmpty() ? spot(level, foot, 26, 40) : folk.getFirst().position();
		LampSoldier escort = from == null ? null : spawn(level, from.add(1.0, 0.0, 0.0), foot);
		if (escort == null) {
			return;
		}
		for (int i = folk.size(); i < MARCHED; i++) {
			Mob one = person(level, from.add(level.getRandom().nextDouble() * 2.0 - 1.0, 0.0, level.getRandom().nextDouble() * 2.0 - 1.0), foot);
			if (one != null) {
				folk.add(one);
			}
		}
		for (Mob one : folk.subList(0, Math.min(MARCHED, folk.size()))) {
			one.addTag(CAPTIVE);
			one.setPersistenceRequired();
			one.setLeashedTo(escort, true);
		}
	}

	/** Whether {@code who} is somebody it may march off: not a child, nobody's companion or ruler, and none of a camp's people with a part to play. */
	private static boolean mayTake(Mob who) {
		return Carry.isVillager(who) && who.isAlive() && !who.isBaby() && !who.isPassenger() && !who.isLeashed()
			&& !who.entityTags().contains(ZFighterPlanetBeats.NATIVE_TAG)
			&& (!(who instanceof PathfinderMob folk) || !(KingdomsCompat.call("StarMuster", "mayGo", new Class<?>[] {PathfinderMob.class}, true, folk) instanceof Boolean may) || may);
	}

	/** One of the world's people, from out of sight: Kingdoms' makes them, or without it a villager. */
	static @Nullable Mob person(ServerLevel level, Vec3 at, BlockPos home) {
		if (KingdomsCompat.call("OrbHunt", "keeper", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, boolean.class, boolean.class, BlockPos.class,
			String.class}, null, level, at, 0.0F, level.getRandom().nextBoolean(), false, false, home, FOLK) instanceof Mob person) {
			return person;
		}
		Mob villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
		if (villager != null) {
			villager.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			level.addFreshEntity(villager);
		}
		return villager;
	}

	/** Those on a rope near root {@code index}: on toward it behind their soldier, up it once they're there; free if he's gone or it's down. */
	private static void folk(MinecraftServer server, ServerLevel level, int index) {
		Root root = at(server).roots.get(index);
		Vec3 mouth = Vec3.atCenterOf(root.knot()).add(0.0, -1.5, 1.5);
		for (Mob one : level.getEntitiesOfClass(Mob.class, new AABB(root.foot).inflate(FOLK_NEAR, HIGH + 8.0, FOLK_NEAR), e -> e.isAlive() && e.entityTags().contains(CAPTIVE))) {
			if (nearest(server, one.position()) != index) {
				continue;
			}
			if (one.isNoGravity()) {
				// (on the way up, hauled hand over hand)
				if (root.down) {
					free(one);
				} else if (one.getY() > root.foot.getY() + HIGH - 6) {
					one.discard();
					set(server, at(server).taken(at(server).taken + 1), false);
					level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 3.0F, 0.5F);
				} else {
					one.setDeltaMovement(0.0, UP, 0.0);
					one.needsSync = true;
				}
				continue;
			}
			LampSoldier escort = one.getLeashHolder() instanceof LampSoldier s && s.isAlive() ? s : null;
			if (escort == null || root.down) {
				free(one);
				continue;
			}
			if (one.position().distanceTo(mouth) < 3.0) {
				one.removeLeash();
				one.setNoGravity(true);
				one.getNavigation().stop();
				one.snapTo(mouth.x + (one.getId() % 3 - 1) * 0.9, one.getY(), mouth.z + 0.6, 180.0F, 0.0F);
				one.setDeltaMovement(0.0, UP, 0.0);
				continue;
			}
			one.getNavigation().moveTo(mouth.x, mouth.y, mouth.z, 0.7);
			if (escort.getTarget() == null) {
				escort.getNavigation().moveTo(mouth.x, mouth.y, mouth.z, 0.75);
			}
		}
	}

	private static int nearest(MinecraftServer server, Vec3 at) {
		List<Root> roots = at(server).roots;
		int found = 0;
		for (int i = 1; i < roots.size(); i++) {
			if (Vec3.atCenterOf(roots.get(i).foot).distanceToSqr(at) < Vec3.atCenterOf(roots.get(found).foot).distanceToSqr(at)) {
				found = i;
			}
		}
		return found;
	}

	/** {@code one} is off the rope, and runs. */
	static void free(Mob one) {
		one.removeTag(CAPTIVE);
		one.removeLeash();
		if (one.isNoGravity()) {
			one.setNoGravity(false);
			one.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0, false, false));
		}
		one.addEffect(new MobEffectInstance(MobEffects.SPEED, 200, 0, false, false));
	}
}
