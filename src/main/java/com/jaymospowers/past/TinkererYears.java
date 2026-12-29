package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.jaymospowers.power.zfighter.pod.PodParts;
import com.jaymospowers.power.zfighter.pod.ShipHull;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Tinkerer's long years (Andy's pick, 2026-12-29: "A city still alive, far ahead, where he built his ships before it fell"): one of the times on the Waydial's
 * ring ({@link PastVisits#TIMES}), and its land is {@link YearsLand}.
 * <p>
 * The people of it go about the pavements near you and ships go over between the towers. In the yard over the street from where you come out stand the ships he
 * drew, one to a berth, and the big one on its slip; he goes from one to the next, and he'll talk, though not about everything. The ships aren't yours: nobody
 * gets into one. But the parts chests by the berths aren't locked, and a day's rule holds: one thing home.
 */
public final class TinkererYears {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("tinkerer_years"));
	// ---- tuning ----
	private static final int LOOKS = 20;
	/** How many people are about for each visitor, from how near and how far they come, and how far off they're gone (blocks). */
	private static final int PEOPLE = 9, CLOTHES = 6;
	private static final double COMES = 18.0, FAR = 44.0, GONE = 64.0;
	/** Ships going over: how many, how high over the street, how fast (blocks a tick), and from how far off (blocks). */
	private static final int FLYERS = 5, LOW = 34, HIGH = 46;
	private static final double PACE = 0.95, FROM = 104.0;
	/** One of those near says something about this often (ticks), and how many things there are to say. */
	private static final int SPEAKS = 360, LINES = 8, COLOR = 0xFFE8E0D0, HIS = 0xFF8FF0C8;
	private static final String FOLK = "jaymospowers_years_folk", HIM = "jaymospowers_years_tinkerer", SHIP = "jaymospowers_years_ship", KEY = "talk.jaymospowers.years.";

	/** What stands in each berth: a hull of his own, or whose it's for. One of them isn't finished. */
	private record Berth(ShipHull hull, PodLook look, boolean whole) {
	}

	private static final List<Berth> YARD = List.of(new Berth(ShipHull.POD, PodLook.OWN, true), new Berth(ShipHull.DART, PodLook.OWN, true), new Berth(ShipHull.MULE, PodLook.OWN, true),
		new Berth(ShipHull.DART, PodLook.OWN, false), new Berth(ShipHull.POD, PodLook.HUNTER, true), new Berth(ShipHull.POD, PodLook.CUTTER, true), new Berth(ShipHull.POD, PodLook.CHIEF, true),
		new Berth(ShipHull.POD, PodLook.OUTRIDER, true));

	private static final class Flyer {
		final PodEntity ship;
		final Vec3 way;
		int left;

		Flyer(PodEntity ship, Vec3 way) {
			this.ship = ship;
			this.way = way;
			this.left = (int) (FROM * 2.0 / PACE);
		}
	}

	/** This visit's: who's about, him, what's overhead, whether the yard's laid out. */
	private static final List<PathfinderMob> PASSING = new ArrayList<>();
	private static final List<Flyer> FLYING = new ArrayList<>();
	private static @Nullable PathfinderMob him;
	private static int at = 1;
	private static boolean laid;

	private TinkererYears() {
	}

	static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("tinkerer_years"), YearsLand.CODEC);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> forget());
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(entity instanceof PodEntity) || level.dimension() != LEVEL || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer one) {
				if (him != null && him.isAlive() && him.distanceTo(one) < 24.0) {
					ZFighterKingdoms.say(him, Component.translatable(KEY + "hands." + him.getRandom().nextInt(3)), HIS, 32.0);
				} else {
					one.sendOverlayMessage(Component.translatable("message.jaymospowers.years.locked").withStyle(ChatFormatting.GOLD));
				}
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static void forget() {
		PASSING.clear();
		FLYING.clear();
		him = null;
		at = 1;
		laid = false;
	}

	/** Its land is laid afresh for a visit. */
	static void open(ServerLevel level) {
		forget();
	}

	static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(LEVEL);
		if (level == null || level.players().isEmpty()) {
			return;
		}
		over(level);
		if (server.getTickCount() % LOOKS != 0) {
			return;
		}
		if (!laid && ready(level)) {
			laid = true;
			lay(level);
		}
		if (laid) {
			works(level);
		}
		people(level);
		if (FLYING.size() < FLYERS && level.getRandom().nextInt(3) == 0) {
			sets(level);
		}
	}

	private static boolean ready(ServerLevel level) {
		for (int i = 0; i < YARD.size(); i++) {
			if (!level.isPositionEntityTicking(YearsLand.berth(i))) {
				return false;
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- the yard

	private static void lay(ServerLevel level) {
		for (int i = 0; i < YARD.size(); i++) {
			Berth berth = YARD.get(i);
			BlockPos pos = YearsLand.berth(i);
			PodEntity ship = PodEntity.spawn(level, Vec3.atBottomCenterOf(pos), true, 0);
			ship.addTag(SHIP);
			ship.setHull(berth.hull());
			ship.setLook(berth.look());
			ship.setYRot(i % 2 == 0 ? -90.0F : 90.0F);
			if (!berth.whole()) {
				ship.setParts(PodPart.KEEL.bits() | PodPart.BELL.bits() | PodPart.TANK.bits(), 0);
				ship.setFinished(false);
			}
		}
		// (what he'd miss, and what he wouldn't)
		RandomSource random = level.getRandom();
		List<ItemStack> parts = new ArrayList<>(List.of(PodParts.keelOf(ShipHull.DART, false, 2), PodParts.itemOf(PodPart.CANOPY, false), PodParts.itemOf(PodPart.BELL, false),
			PodParts.itemOf(PodPart.TANK, false), PodParts.itemOf(PodPart.FIN, false), PodParts.itemOf(PodPart.MAST, false), PodParts.keelOf(ShipHull.MULE, false, 2)));
		for (int side = -1; side <= 1; side += 2) {
			for (int i = 0; i < 2; i++) {
				BlockPos pos = new BlockPos(side * 21, YearsLand.FLOOR, YearsLand.BERTHS + 8 + i * 30);
				level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
				if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
					for (int k = 0; k < 2 && !parts.isEmpty(); k++) {
						chest.setItem(random.nextInt(27), parts.remove(0));
					}
				}
			}
			level.setBlockAndUpdate(new BlockPos(side * 21, YearsLand.FLOOR, YearsLand.BERTHS + 22), Blocks.SMITHING_TABLE.defaultBlockState());
			level.setBlockAndUpdate(new BlockPos(side * 21, YearsLand.FLOOR, YearsLand.BERTHS + 23), Blocks.ANVIL.defaultBlockState());
			level.setBlockAndUpdate(new BlockPos(side * 21, YearsLand.FLOOR, YearsLand.BERTHS + 24), Blocks.CRAFTING_TABLE.defaultBlockState());
		}
	}

	private static @Nullable PathfinderMob body(ServerLevel level, Object made, String tag) {
		if (!(made instanceof PathfinderMob mob)) {
			return null;
		}
		mob.addTag(tag);
		mob.setPermanentlyInvulnerable(true);
		return mob;
	}

	/** He's at one ship or another, sparks flying, till somebody comes near enough to look at. */
	private static void works(ServerLevel level) {
		if (him == null || him.isRemoved()) {
			Vec3 pos = beside(at);
			him = !level.isPositionEntityTicking(BlockPos.containing(pos)) ? null : body(level, KingdomsCompat.call("FarwatchFolk", "spawn",
				new Class<?>[] {ServerLevel.class, Vec3.class, float.class, String.class, String.class, boolean.class, String.class}, null, level, pos, 0.0F, "tinkerer_years",
				Component.translatable("talk.jaymospowers.years.name").getString(), false, "earthling"), HIM);
			return;
		}
		RandomSource random = level.getRandom();
		ServerPlayer near = null;
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.distanceTo(him) < 7.0F && (near == null || player.distanceTo(him) < near.distanceTo(him))) {
				near = player;
			}
		}
		if (near != null) {
			him.getNavigation().stop();
			him.getLookControl().setLookAt(near, 30.0F, 30.0F);
			return;
		}
		if (random.nextInt(30) == 0) {
			at = random.nextInt(YARD.size());
		}
		Vec3 to = beside(at), ship = Vec3.atCenterOf(YearsLand.berth(at));
		if (him.position().distanceToSqr(to) > 4.0) {
			him.getNavigation().moveTo(to.x, to.y, to.z, 0.8);
			return;
		}
		him.getLookControl().setLookAt(ship.x, ship.y + 0.5, ship.z);
		if (random.nextInt(3) == 0) {
			Vec3 spark = ship.add(to.subtract(ship).normalize().scale(1.3)).add(0.0, 0.6, 0.0);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, spark.x, spark.y, spark.z, 10, 0.1, 0.1, 0.1, 0.1);
			level.sendParticles(ParticleTypes.LAVA, spark.x, spark.y, spark.z, 2, 0.05, 0.05, 0.05, 0.0);
			level.playSound(null, spark.x, spark.y, spark.z, random.nextBoolean() ? SoundEvents.ANVIL_HIT : SoundEvents.SMITHING_TABLE_USE, SoundSource.NEUTRAL, 0.5F, 1.3F);
		} else if (random.nextInt(24) == 0) {
			ZFighterKingdoms.say(him, Component.translatable(KEY + "mutter." + random.nextInt(4)), HIS, 20.0);
		}
	}

	private static Vec3 beside(int berth) {
		BlockPos pos = YearsLand.berth(berth);
		return Vec3.atBottomCenterOf(pos).add(berth % 2 == 0 ? 3.6 : -3.6, 0.0, 0.8);
	}

	// ---------------------------------------------------------------- the people

	private static void people(ServerLevel level) {
		RandomSource random = level.getRandom();
		PASSING.removeIf(one -> {
			if (!one.isRemoved() && level.players().stream().allMatch(player -> player.distanceTo(one) > GONE)) {
				one.discard();
			}
			return one.isRemoved();
		});
		for (ServerPlayer player : level.players()) {
			if (PASSING.stream().filter(one -> one.distanceTo(player) < GONE).count() >= PEOPLE) {
				continue;
			}
			double turn = random.nextDouble() * Mth.TWO_PI, off = COMES + random.nextDouble() * (FAR - COMES);
			Vec3 on = pavement(player.getX() + Math.cos(turn) * off, player.getZ() + Math.sin(turn) * off, random.nextBoolean());
			BlockPos pos = BlockPos.containing(on);
			if (level.isPositionEntityTicking(pos) && level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()) {
				boolean female = random.nextBoolean();
				PathfinderMob one = body(level, KingdomsCompat.call("FarwatchFolk", "dressed", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class}, null,
					level, on, random.nextFloat() * 360.0F, female, "years/" + random.nextInt(CLOTHES)), FOLK);
				if (one != null) {
					PASSING.add(one);
				}
			}
		}
		for (PathfinderMob one : PASSING) {
			ServerPlayer player = level.getNearestPlayer(one, 5.0) instanceof ServerPlayer near && !near.isSpectator() ? near : null;
			if (player != null && random.nextInt(SPEAKS / LOOKS) == 0) {
				one.getLookControl().setLookAt(player, 30.0F, 30.0F);
				ZFighterKingdoms.say(one, Component.translatable(KEY + "folk." + random.nextInt(LINES)), COLOR, 16.0);
			}
			if (one.getNavigation().isDone() && random.nextInt(4) == 0) {
				Vec3 to = pavement(one.getX() + random.nextInt(41) - 20, one.getZ() + random.nextInt(41) - 20, random.nextBoolean());
				one.getNavigation().moveTo(to.x, to.y, to.z, 0.6);
			}
		}
	}

	/** The nearest bit of pavement to {@code (x, z)}: along a street going south, or one going east. */
	private static Vec3 pavement(double x, double z, boolean south) {
		return south ? new Vec3(walk(x), YearsLand.FLOOR, z) : new Vec3(x, YearsLand.FLOOR, walk(z));
	}

	private static double walk(double along) {
		double middle = Math.floor((along + YearsLand.BLOCK / 2.0) / YearsLand.BLOCK) * YearsLand.BLOCK;
		return middle + (along < middle ? -YearsLand.PATH : YearsLand.PATH) + 0.5;
	}

	// ---------------------------------------------------------------- overhead

	/** Another ship over one of the streets near somebody, or one of the avenues. */
	private static void sets(ServerLevel level) {
		RandomSource random = level.getRandom();
		ServerPlayer player = level.players().get(random.nextInt(level.players().size()));
		boolean south = random.nextBoolean(), back = random.nextBoolean();
		double street = (Math.floor((south ? player.getX() : player.getZ()) / YearsLand.BLOCK) + 0.5 + random.nextInt(3) - 1) * YearsLand.BLOCK + (back ? -2.5 : 2.5);
		double from = (south ? player.getZ() : player.getX()) + (back ? FROM : -FROM), up = YearsLand.FLOOR + Mth.nextInt(random, LOW, HIGH);
		Vec3 pos = south ? new Vec3(street, up, from) : new Vec3(from, up, street), way = (south ? new Vec3(0.0, 0.0, 1.0) : new Vec3(1.0, 0.0, 0.0)).scale(back ? -PACE : PACE);
		if (!level.isPositionEntityTicking(BlockPos.containing(pos))) {
			return;
		}
		PodEntity ship = PodEntity.spawn(level, pos, true, 0);
		ship.addTag(SHIP);
		ship.setHovering(true);
		int which = random.nextInt(4);
		if (which == 0) {
			ship.setLook(PodLook.CUTTER);
		} else {
			ship.setHull(which == 1 ? ShipHull.MULE : ShipHull.DART);
		}
		ship.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
		ship.setBurn(PodEntity.BURNING);
		FLYING.add(new Flyer(ship, way));
	}

	private static void over(ServerLevel level) {
		FLYING.removeIf(flyer -> {
			Vec3 to = flyer.ship.position().add(flyer.way);
			if (--flyer.left <= 0 || flyer.ship.isRemoved() || !level.isPositionEntityTicking(BlockPos.containing(to))) {
				flyer.ship.discard();
				return true;
			}
			flyer.ship.setPos(to.x, to.y, to.z);
			return false;
		});
	}

	// ---------------------------------------------------------------- talk

	/** {@code player} talks to {@code npc}. False if that isn't anybody of theirs. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (npc.entityTags().contains(FOLK)) {
			ZFighterKingdoms.say(npc, Component.translatable(KEY + "folk." + npc.getRandom().nextInt(LINES)), COLOR, 16.0);
			return true;
		}
		if (!npc.entityTags().contains(HIM)) {
			return false;
		}
		menu(player, npc, "hello." + npc.getRandom().nextInt(3));
		return true;
	}

	private static void menu(ServerPlayer player, LivingEntity npc, String words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String about : new String[] {"place", "ships", "big", "who", "after", "oskar"}) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt." + about, true, () -> menu(player, npc, about)));
		}
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + words), options);
	}
}
