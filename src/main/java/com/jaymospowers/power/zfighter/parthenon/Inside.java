package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.Straps;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Inside the {@link Parthenon}: a place of its own ({@link HullLand}), and nothing in it moves unless one of you is there.
 * <ul>
 * <li><b>In</b>: up the last root ({@link #climbed}), through the hull in a pod ({@link #breached}), or beaten down by one of its own and
 * waking wired to the heart with your things in a crate down the hall ({@link #wake}).</li>
 * <li><b>The people</b> it took are in the cells: get to them and they're away. Whoever's still there when it goes, goes with it.</li>
 * <li><b>The heart</b>: break its cables one by one, or give it more power than it can hold ({@link StarHeart}); each cable gone, and each
 * root broken before you came, and it holds less.</li>
 * <li><b>Out</b>: when it stops, every soldier and copy drops, and in {@link #LEFT} ticks the whole of it goes. The way out is the way in.</li>
 * </ul>
 */
public final class Inside {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("parthenon"));

	// ---- tuning ----
	/** How long there is to get out (ticks). */
	static final int LEFT = 2400;
	/** What the heart can hold, more for each more player and each world it has had; and less (share of all of it) for each root broken and each cable. */
	static final float HOLDS = 900.0F;
	private static final float PLAYERS_MORE = 0.5F, VISITS_MORE = 0.15F, ROOT_LESS = 0.14F, CABLE_LESS = 0.08F;
	/** It loses this share of what it can hold each second, once nothing has struck it for this long (ticks). */
	private static final float COOLS = 0.02F;
	private static final int COOLS_AFTER = 120;
	/** Over half full it flares: how often (ticks), how long before you're warned, how far (blocks) and how hard. */
	private static final int FLARES = 140, WARNS = 30;
	private static final double FLARE_FAR = 11.0;
	private static final float FLARE = 9.0F;
	/** Soldiers and copies awake inside at once, and how often one more comes (ticks). */
	private static final int SOLDIERS = 6, COPIES = 2, MORE_EVERY = 300;
	/** The chance that one beaten by its own is wired up instead of left (one in), and the heaves it takes to get off the wires. */
	private static final int WIRED_IN = 2, HEAVES = 14;
	/** How near one of the people you get to have them out (blocks). */
	private static final double REACHES = 2.6;
	private static final int SLOW_FALL = 600;

	/** One hold's inside: its cables gone (a bit each), what the heart has taken in, the ticks left (under 0 till it's stopped), and whether its cells have been filled. */
	record Run(int hold, int cables, float heat, int left, boolean peopled) {
		static final Run NONE = new Run(-1, 0, 0.0F, -1, false);
		static final Codec<Run> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("hold").forGetter(Run::hold),
			Codec.INT.optionalFieldOf("cables", 0).forGetter(Run::cables),
			Codec.FLOAT.optionalFieldOf("heat", 0.0F).forGetter(Run::heat),
			Codec.INT.optionalFieldOf("left", -1).forGetter(Run::left),
			Codec.BOOL.optionalFieldOf("peopled", false).forGetter(Run::peopled)).apply(i, Run::new));

		Run cables(int cables) {
			return new Run(this.hold, cables, this.heat, this.left, this.peopled);
		}

		Run heat(float heat) {
			return new Run(this.hold, this.cables, heat, this.left, this.peopled);
		}

		Run left(int left) {
			return new Run(this.hold, this.cables, this.heat, left, this.peopled);
		}

		Run fill() {
			return new Run(this.hold, this.cables, this.heat, this.left, true);
		}

		boolean stopped() {
			return this.left >= 0;
		}
	}

	/** On the Overworld. */
	static final AttachmentType<Run> RUN = AttachmentRegistry.create(JaymosPowers.id("parthenon_inside"), b -> b.persistent(Run.CODEC));
	/** On a player who came in through the hull: where in deep space their pod was left. */
	static final AttachmentType<Vec3> POD = AttachmentRegistry.create(JaymosPowers.id("parthenon_pod"), b -> b.persistent(Vec3.CODEC).copyOnDeath());

	/** On the people in its cells. */
	private static final String INMATE = "jaymospowers_parthenon_inmate";

	public static EntityType<StarHeart> HEART;

	private static @Nullable ServerBossEvent bar;
	private static int struckAt;

	private Inside() {
	}

	static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("parthenon"), HullLand.CODEC);
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("star_heart"));
		HEART = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<StarHeart>of(StarHeart::new, MobCategory.MISC)
			.sized(6.0F, 6.0F).eyeHeight(3.0F).clientTrackingRange(8).fireImmune().noLootTable().build(key));
		FabricDefaultAttributeRegistry.register(HEART, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 1000.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0));
		Mortality.WAKEUPS.add(0, Inside::wake);
	}

	static void forget() {
		bar = null;
		struckAt = 0;
	}

	static Run at(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(RUN, Run.NONE);
	}

	private static void set(MinecraftServer server, Run run) {
		server.overworld().setAttached(RUN, run);
	}

	/** This hold's, a new one if it's the first anyone has seen of it. */
	private static Run now(MinecraftServer server, Parthenon.Star star) {
		Run run = at(server);
		if (run.hold != star.hold()) {
			run = new Run(star.hold(), 0, 0.0F, -1, false);
			set(server, run);
		}
		return run;
	}

	/** Whether its heart has stopped and it's coming apart. */
	static boolean ending(MinecraftServer server) {
		Run run = at(server);
		return run.stopped() && run.hold == Parthenon.at(server).hold();
	}

	/** Where across the inside of hold {@code hold} is. */
	static int middle(int hold) {
		return Math.floorMod(hold, 4096) * HullLand.APART;
	}

	private static Vec3 in(int hold, BlockPos local) {
		return Vec3.atBottomCenterOf(local).add(middle(hold), 0.0, 0.0);
	}

	private static BlockPos block(int hold, BlockPos local) {
		return local.offset(middle(hold), 0, 0);
	}

	// ---------------------------------------------------------------- in and out

	/** Whether there's an inside to go into: it has hold, and hasn't stopped. */
	private static @Nullable ServerLevel opens(MinecraftServer server) {
		return Parthenon.at(server).holds() && !ending(server) ? server.getLevel(LEVEL) : null;
	}

	/** Those at the top of the last root go up into it. */
	static void climbed(MinecraftServer server, ServerLevel world, Roots.Site site) {
		for (ServerPlayer player : List.copyOf(world.players())) {
			for (Roots.Root root : site.roots()) {
				if (root.down() || root.layers() < Roots.HIGH || !player.isAlive() || player.isSpectator()
					|| Math.hypot(player.getX() - root.foot().getX() - 0.5, player.getZ() - root.foot().getZ() - 0.5) > 5.0 || Math.abs(player.getY() - root.foot().getY() - Roots.HIGH) > 3.0) {
					continue;
				}
				ServerLevel inside = opens(server);
				if (inside == null) {
					continue;
				}
				if (!Roots.open(site)) {
					if (server.getTickCount() % 40 == 0) {
						player.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.shut", Roots.BREAK - site.down()));
					}
					continue;
				}
				player.removeAttached(POD);
				enter(inside, player, new BlockPos(0, HullLand.FLOOR + 1, 3), 0.0F);
				break;
			}
		}
	}

	/** Those in {@code who} break in through its hull out of {@code pod}, which stays where it is. False when there's no way in. */
	public static boolean breached(MinecraftServer server, PodEntity pod, List<ServerPlayer> who) {
		ServerLevel inside = opens(server);
		if (inside == null) {
			return false;
		}
		for (ServerPlayer player : who) {
			player.setAttached(POD, pod.position());
			enter(inside, player, HullLand.BREACH.at(5, 1, 0), HullLand.BREACH.side() < 0 ? -90.0F : 90.0F);
			inside.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.0F, 0.7F);
			Shakes.send(player, 1.4F, player.position());
		}
		return true;
	}

	static void enter(ServerLevel inside, ServerPlayer player, BlockPos local, float yaw) {
		MinecraftServer server = inside.getServer();
		Parthenon.Star star = Parthenon.at(server);
		now(server, star);
		Vec3 at = in(star.hold(), local);
		player.stopRiding();
		player.teleportTo(inside, at.x, at.y, at.z, Set.of(), yaw, 0.0F, true);
		player.resetFallDistance();
		inside.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_AMBIENT, SoundSource.AMBIENT, 2.0F, 0.5F);
	}

	/** {@code player} is out of it: beside their pod if that's how they came, else down by the root on the world it holds. */
	static void out(ServerPlayer player, boolean byPod) {
		MinecraftServer server = player.level().getServer();
		Vec3 pod = player.getAttached(POD);
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		player.removeAttached(POD);
		Straps.loose(player);
		if (byPod && pod != null && space != null) {
			player.teleportTo(space, pod.x + 2.5, pod.y + 1.0, pod.z, Set.of(), player.getYRot(), 0.0F, true);
			return;
		}
		int world = Parthenon.at(server).world();
		ServerLevel to = Parthenon.level(server, world == Parthenon.NONE ? Parthenon.WORLDS[0] : world);
		Vec3 at = down(server, to);
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL, 0, false, false, true));
	}

	/** Where whoever leaves it for {@code to} comes down: over the ground by the last root standing, or any of them. */
	private static Vec3 down(MinecraftServer server, ServerLevel to) {
		BlockPos foot = null;
		for (Roots.Root root : Roots.at(server).roots()) {
			if (root.seated() && (foot == null || !root.down())) {
				foot = root.foot();
			}
		}
		if (foot == null) {
			to.getChunk(0, 0);
			foot = new BlockPos(0, to.dimensionType().hasCeiling() ? 64 : to.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0), 0);
			return Vec3.atBottomCenterOf(foot);
		}
		to.getChunk(foot.getX() >> 4, foot.getZ() + 9 >> 4);
		Vec3 spot = Roots.spot(to, foot, 6, 12);
		// (under a roof of rock the spot itself; else out of the sky over it)
		return spot == null ? Vec3.atBottomCenterOf(foot.offset(0, 1, 7)) : to.dimensionType().hasCeiling() ? spot : spot.add(0.0, Roots.HIGH * 0.6, 0.0);
	}

	/** {@link Mortality#WAKEUPS}: beaten down by one of its own, {@code player} may be carried off and wired to the heart. */
	private static Mortality.@Nullable Taken wake(ServerPlayer player, @Nullable Entity by) {
		MinecraftServer server = player.level().getServer();
		ServerLevel inside = opens(server);
		boolean within = player.level().dimension() == LEVEL;
		if (inside == null || !Mortality.waking(player) || !within && (by == null || !by.entityTags().contains(Roots.GUARD) || player.getRandom().nextInt(WIRED_IN) != 0)) {
			return null;
		}
		int hold = Parthenon.at(server).hold();
		now(server, Parthenon.at(server));
		BlockPos post = block(hold, HullLand.WIRED.at(HullLand.WIRED.deep() - 1, 1, (player.getUUID().hashCode() & 1) * 4 - 2));
		return new Mortality.Taken(GlobalPos.of(LEVEL, post), "parthenon", p -> {
			crate(inside, hold, p);
			if (!within) {
				p.removeAttached(POD);
			}
			Straps.strap(p, post, HEAVES, loosed -> loosed.level().playSound(null, loosed.getX(), loosed.getY(), loosed.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F));
		});
	}

	/** {@code player}'s things go in a crate in the room down the hall from the wires. */
	private static void crate(ServerLevel inside, int hold, ServerPlayer player) {
		List<ItemStack> things = new ArrayList<>();
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && !net.minecraft.world.item.enchantment.EnchantmentHelper.has(stack, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
				things.add(stack);
				inventory.setItem(i, ItemStack.EMPTY);
			}
		}
		for (BlockPos local : crates()) {
			if (things.isEmpty()) {
				return;
			}
			BlockPos at = block(hold, local);
			inside.getChunkAt(at);
			if (!inside.getBlockState(at).is(Blocks.BARREL)) {
				inside.setBlock(at, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
			}
			if (inside.getBlockEntity(at) instanceof BaseContainerBlockEntity box) {
				for (int i = 0; i < box.getContainerSize() && !things.isEmpty(); i++) {
					if (box.getItem(i).isEmpty()) {
						box.setItem(i, things.removeFirst());
					}
				}
			}
		}
		// (no room left in there: they keep the rest)
		things.forEach(stack -> inventory.placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY));
	}

	private static List<BlockPos> crates() {
		List<BlockPos> all = new ArrayList<>();
		for (int along = -2; along <= 2; along += 2) {
			for (int up = 1; up <= 2; up++) {
				all.add(HullLand.CRATES.at(HullLand.CRATES.deep() - 1, up, along));
			}
		}
		return all;
	}

	/** What's left in the crates when it goes is thrown clear, down by the root. */
	private static void spill(MinecraftServer server, ServerLevel inside, int hold) {
		ServerLevel to = Parthenon.level(server, Parthenon.at(server).world());
		if (to == null) {
			return;
		}
		Vec3 at = null;
		for (BlockPos local : crates()) {
			BlockPos box = block(hold, local);
			inside.getChunkAt(box);
			if (inside.getBlockEntity(box) instanceof BaseContainerBlockEntity crate && !crate.isEmpty()) {
				at = at == null ? down(server, to) : at;
				for (int i = 0; i < crate.getContainerSize(); i++) {
					if (!crate.getItem(i).isEmpty()) {
						net.minecraft.world.Containers.dropItemStack(to, at.x, at.y, at.z, crate.removeItemNoUpdate(i));
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- while somebody's in it

	static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(LEVEL);
		if (level == null) {
			return;
		}
		Parthenon.Star star = Parthenon.at(server);
		Run run = at(server);
		if (run.stopped() && run.hold == star.hold() && star.on()) {
			going(server, level, run);
		}
		if (server.getTickCount() % 5 != 0 || level.players().isEmpty()) {
			return;
		}
		int hold = star.hold(), middle = middle(hold);
		for (ServerPlayer player : List.copyOf(level.players())) {
			double x = player.getX() - middle, y = player.getY(), z = player.getZ();
			if (!star.holds() || Math.abs(x) > HullLand.APART / 2.0) {
				// (one who was in it when it went, or let go of that world)
				out(player, player.hasAttached(POD));
			} else if (y < HullLand.FLOOR - 4 && HullLand.shaft(Mth.floor(x), Mth.floor(z))) {
				out(player, false);
			} else if (y < 24.0 || Math.abs(x) > 42.0 || z < -18.0) {
				// (out through the tear, or through a hole of their own)
				out(player, player.hasAttached(POD));
			}
		}
		if (!star.holds() || level.players().isEmpty()) {
			return;
		}
		run = now(server, star);
		if (!run.peopled && Loaded.made(level, block(hold, HullLand.CELLS[0].at(4, 1, 0))) && Loaded.made(level, block(hold, HullLand.CELLS[2].at(4, 1, 0)))) {
			fill(server, level, hold);
			run = now(server, star);
		}
		people(server, level, hold);
		if (run.stopped()) {
			return;
		}
		heart(server, level, star, run);
		if (server.getTickCount() % MORE_EVERY == 0) {
			more(level, hold);
		}
	}

	/** One more soldier in the hall ahead of somebody, and by the heart a copy. */
	private static void more(ServerLevel level, int hold) {
		ServerPlayer near = level.players().get(level.getRandom().nextInt(level.players().size()));
		AABB all = new AABB(new BlockPos(middle(hold), HullLand.FLOOR, 60)).inflate(90.0);
		if (near.isCreative() || near.isSpectator()) {
			return;
		}
		if (level.getEntitiesOfClass(LampSoldier.class, all, Entity::isAlive).size() < SOLDIERS) {
			int z = Mth.clamp((int) near.getZ() + 16 + level.getRandom().nextInt(20), 14, 108);
			BlockPos at = block(hold, new BlockPos(HullLand.mid(z), HullLand.FLOOR + 1, z));
			if (Loaded.made(level, at) && level.getBlockState(at).isAir()) {
				LampSoldier soldier = Roots.spawn(level, Vec3.atBottomCenterOf(at), at);
				if (soldier != null) {
					soldier.setHomeTo(at, 30);
				}
			}
		}
		BlockPos by = block(hold, new BlockPos(0, HullLand.FLOOR + 1, HullLand.HEART_Z + 12));
		if (near.getZ() > HullLand.HEART_Z - 34 && Loaded.made(level, by) && Copies.in(level, all).size() < Math.min(COPIES, 1 + level.players().size() / 2 + Parthenon.at(level.getServer()).visits())) {
			IronCopy copy = Copies.spawn(level, Vec3.atBottomCenterOf(by));
			if (copy != null) {
				copy.setTarget(near);
			}
		}
	}

	// ---------------------------------------------------------------- the people

	/** Everybody its soldiers have marched up the roots, in the cells. */
	private static void fill(MinecraftServer server, ServerLevel level, int hold) {
		int taken = Roots.at(server).taken();
		for (int i = 0; i < taken; i++) {
			HullLand.Room cell = HullLand.CELLS[i % HullLand.CELLS.length];
			BlockPos at = block(hold, cell.at(5 + i / 3 % 3, 1, i / 3 - 1));
			Mob one = Roots.person(level, Vec3.atBottomCenterOf(at), at);
			if (one != null) {
				one.addTag(INMATE);
				one.setPersistenceRequired();
			}
		}
		set(server, at(server).fill());
	}

	/** Whoever gets to one of them has them out: they're down by the root, and away. */
	private static void people(MinecraftServer server, ServerLevel level, int hold) {
		for (ServerPlayer player : level.players()) {
			for (Mob one : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(REACHES), e -> e.isAlive() && e.entityTags().contains(INMATE))) {
				level.sendParticles(ParticleTypes.CLOUD, one.getX(), one.getY() + 1.0, one.getZ(), 12, 0.3, 0.6, 0.3, 0.03);
				level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
				one.discard();
				Roots.Site site = Roots.at(server);
				Roots.set(server, site.taken(Math.max(0, site.taken() - 1)), false);
				ServerLevel to = Parthenon.level(server, site.world());
				if (to != null) {
					Vec3 at = down(server, to);
					Mob away = Roots.person(to, at, BlockPos.containing(at));
					if (away != null) {
						away.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL, 0, false, false));
					}
				}
				int left = level.getEntitiesOfClass(Mob.class, new AABB(new BlockPos(middle(hold), HullLand.FLOOR, 40)).inflate(60.0), e -> e.isAlive() && e.entityTags().contains(INMATE)).size();
				player.sendOverlayMessage(left == 0 ? Component.translatable("message.jaymospowers.parthenon.people_all") : Component.translatable("message.jaymospowers.parthenon.people_out", left));
			}
		}
	}

	// ---------------------------------------------------------------- the heart

	/** What the heart can hold now. */
	static float holds(int players, int visits, int rootsDown, int cables) {
		return HOLDS * (1.0F + PLAYERS_MORE * Math.max(0, players - 1)) * (1.0F + VISITS_MORE * visits)
			* Math.max(0.1F, 1.0F - ROOT_LESS * Math.min(Roots.BREAK, rootsDown) - CABLE_LESS * Integer.bitCount(cables));
	}

	private static float holds(MinecraftServer server, ServerLevel level, Run run) {
		return holds(level.players().size(), Parthenon.at(server).visits(), Roots.at(server).down(), run.cables);
	}

	private static void heart(MinecraftServer server, ServerLevel level, Parthenon.Star star, Run run) {
		int hold = star.hold();
		BlockPos centre = block(hold, new BlockPos(0, HullLand.FLOOR + HullLand.HEART_UP, HullLand.HEART_Z));
		if (!Loaded.made(level, centre.getX() - 26, centre.getZ() - 26, centre.getX() + 26, centre.getZ() + 26) || !level.isPositionEntityTicking(centre)) {
			return;
		}
		StarHeart heart = null;
		for (StarHeart one : level.getEntitiesOfClass(StarHeart.class, new AABB(centre).inflate(8.0))) {
			heart = one;
		}
		if (heart == null) {
			heart = HEART.create(level, EntitySpawnReason.EVENT);
			if (heart == null) {
				return;
			}
			heart.snapTo(centre.getX() + 0.5, centre.getY() - 2.5, centre.getZ() + 0.5, 0.0F, 0.0F);
			level.addFreshEntity(heart);
		}
		// its cables
		int cables = run.cables;
		for (int i = 0; i < HullLand.CABLES; i++) {
			if ((cables >> i & 1) == 0 && !level.getBlockState(block(hold, HullLand.clamp(i))).is(Hull.CLAMP)) {
				cables |= 1 << i;
				cut(level, hold, i);
			}
		}
		if (cables != run.cables) {
			run = run.cables(cables);
			set(server, run);
			int gone = Integer.bitCount(cables);
			level.players().forEach(p -> p.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.cable", gone, HullLand.CABLES)));
			if (gone == HullLand.CABLES) {
				stop(server, level);
				return;
			}
		}
		// what it has taken in, going again
		float most = holds(server, level, run);
		int now = server.getTickCount();
		if (run.heat > 0.0F && now - struckAt > COOLS_AFTER && now % 20 == 0) {
			run = run.heat(Math.max(0.0F, run.heat - most * COOLS));
			set(server, run);
		}
		float full = Mth.clamp(run.heat / most, 0.0F, 1.0F);
		heart.heat(full);
		bar(level, heart, full);
		if (full > 0.5F) {
			flare(level, heart, now % FLARES);
		}
	}

	/** One of its cables falls: its blocks go, all along it. */
	private static void cut(ServerLevel level, int hold, int i) {
		Vec3 from = Vec3.atCenterOf(block(hold, new BlockPos(0, HullLand.FLOOR + HullLand.HEART_UP, HullLand.HEART_Z))), to = Vec3.atCenterOf(block(hold, HullLand.clamp(i)));
		for (double t = 0.1; t <= 1.0; t += 0.03) {
			Vec3 on = from.lerp(to, t);
			BlockPos about = BlockPos.containing(on);
			for (BlockPos at : BlockPos.betweenClosed(about.offset(-1, -1, -1), about.offset(1, 1, 1))) {
				if (level.getBlockState(at).is(Hull.CABLE)) {
					level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, on.x, on.y, on.z, 2, 0.3, 0.3, 0.3, 0.05);
		}
		level.playSound(null, to.x, to.y, to.z, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 4.0F, 0.5F);
		Shakes.around(level, from, 40.0, 1.0F);
	}

	private static void bar(ServerLevel level, StarHeart heart, float full) {
		if (bar == null) {
			bar = new ServerBossEvent(heart.getUUID(), Component.translatable("entity.jaymospowers.star_heart"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
		}
		bar.setProgress(full);
		for (ServerPlayer player : List.copyOf(bar.getPlayers())) {
			if (player.level() != level || player.distanceToSqr(heart) > 60.0 * 60.0) {
				bar.removePlayer(player);
			}
		}
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(heart) < 45.0 * 45.0 && !bar.getPlayers().contains(player)) {
				bar.addPlayer(player);
			}
		}
	}

	/** Too hot to be near, for a moment: it draws in, and then flares. */
	private static void flare(ServerLevel level, StarHeart heart, int at) {
		Vec3 centre = heart.getBoundingBox().getCenter();
		if (at >= FLARES - WARNS && at < FLARES - 5) {
			level.sendParticles(ParticleTypes.FLAME, centre.x, centre.y, centre.z, 40, 5.0, 5.0, 5.0, 0.01);
			if (at < FLARES - WARNS + 5) {
				level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 4.0F, 0.5F);
			}
		} else if (at >= FLARES - 5) {
			level.sendParticles(ParticleTypes.LAVA, centre.x, centre.y, centre.z, 60, 4.0, 4.0, 4.0, 0.0);
			level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 4.0F, 0.5F);
			for (ServerPlayer player : level.players()) {
				if (player.position().distanceTo(centre) < FLARE_FAR && player.hasLineOfSight(heart)) {
					player.hurtServer(level, level.damageSources().onFire(), FLARE);
					player.setRemainingFireTicks(60);
				}
			}
		}
	}

	/** The heart is struck, {@code power} of it power. */
	static void struck(ServerLevel level, StarHeart heart, DamageSource source, float power) {
		MinecraftServer server = level.getServer();
		if (level.dimension() != LEVEL || ending(server)) {
			return;
		}
		if (power <= 0.0F) {
			if (source.getEntity() instanceof ServerPlayer player && heart.tickCount % 3 == 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.heart_blade"));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.5F, 1.8F);
			}
			return;
		}
		struckAt = server.getTickCount();
		Run run = at(server);
		run = run.heat(run.heat + power);
		set(server, run);
		Vec3 centre = heart.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, centre.x, centre.y, centre.z, 10, 2.5, 2.5, 2.5, 0.2);
		if (run.heat >= holds(server, level, run)) {
			stop(server, level);
		}
	}

	/** It stops: everything it ran drops where it stands, here and down there, and it starts to go. */
	static void stop(MinecraftServer server, ServerLevel level) {
		Parthenon.Star star = Parthenon.at(server);
		Run run = now(server, star);
		if (run.stopped()) {
			return;
		}
		set(server, run.left(LEFT));
		if (bar != null) {
			bar.removeAllPlayers();
			bar = null;
		}
		BlockPos centre = block(star.hold(), new BlockPos(0, HullLand.FLOOR + HullLand.HEART_UP, HullLand.HEART_Z));
		for (StarHeart heart : level.getEntitiesOfClass(StarHeart.class, new AABB(centre).inflate(8.0))) {
			heart.discard();
		}
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, centre.getX(), centre.getY(), centre.getZ(), 6, 3.0, 3.0, 3.0, 0.0);
		letGo(server, level);
		SmallStar.left(level, Vec3.atCenterOf(centre), star.visits());
		for (ServerPlayer player : level.players()) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 4.0F, 0.5F);
			Shakes.send(player, 2.5F, Vec3.atCenterOf(centre));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.stopped"));
		}
	}

	private static void letGo(MinecraftServer server, ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			Roots.letGo(level, player.getBoundingBox().inflate(160.0));
		}
		ServerLevel world = Parthenon.level(server, Parthenon.at(server).world());
		if (world != null) {
			world.players().forEach(p -> Roots.letGo(world, p.getBoundingBox().inflate(Roots.NEAR * 2.0)));
		}
	}

	/** It's coming apart: the ticks run down, bits of it fall on whoever's still there, and then it goes, and they with it. */
	private static void going(MinecraftServer server, ServerLevel level, Run run) {
		int now = server.getTickCount();
		if (now % 10 != 0) {
			return;
		}
		int left = run.left - 10;
		if (left <= 0) {
			gone(server, level, run);
			return;
		}
		set(server, run.left(left));
		for (ServerPlayer player : level.players()) {
			if (now % 20 == 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.parthenon.left", left / 1200, String.format("%02d", left / 20 % 60)));
				Shakes.send(player, 0.5F + 1.2F * (1.0F - left / (float) LEFT), player.position());
			}
			BlockPos about = player.blockPosition().offset(level.getRandom().nextInt(13) - 6, 0, level.getRandom().nextInt(13) - 6);
			for (int up = 1; up < 12; up++) {
				BlockPos over = about.above(up);
				if (Loaded.made(level, over) && Hull.of(level.getBlockState(over)) && level.getBlockState(over.below()).isAir()) {
					FallingBlockEntity falling = FallingBlockEntity.fall(level, over, level.getBlockState(over));
					falling.setHurtsEntities(1.5F, 12);
					falling.disableDrop();
					falling.dropItem = false;
					break;
				}
			}
			level.sendParticles(ParticleTypes.LAVA, player.getX(), player.getY() + 2.0, player.getZ(), 3, 5.0, 2.0, 5.0, 0.0);
			if (now % 60 == 0) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.0F, 0.5F);
			}
		}
	}

	/** The whole of it goes. Whoever's still in it goes too: they, and their things, come down by the root. */
	private static void gone(MinecraftServer server, ServerLevel level, Run run) {
		spill(server, level, run.hold);
		for (ServerPlayer player : List.copyOf(level.players())) {
			boolean goes = !player.isCreative() && !player.isSpectator();
			out(player, false);
			if (goes) {
				player.hurtServer(player.level(), player.level().damageSources().explosion(null, null), 10000.0F);
			}
		}
		ServerLevel world = Parthenon.level(server, Parthenon.at(server).world());
		if (world != null) {
			for (ServerPlayer player : world.players()) {
				world.playSound(null, player.getX(), player.getY() + 12.0, player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, 6.0F, 0.4F);
				Shakes.send(player, 2.5F, player.position().add(0.0, 40.0, 0.0));
				player.sendOverlayMessage(Component.translatable(player.getInventory().contains(s -> s.is(SmallStar.PART.asItem()))
					? "message.jaymospowers.parthenon.part" : "message.jaymospowers.parthenon.gone"));
			}
		}
		set(server, Run.NONE);
		Parthenon.stop(server);
	}
}
