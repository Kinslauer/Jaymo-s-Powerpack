package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Commandments;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Wells and springs (Andy's water picks, 2026-12-04, a1 and a3; built after the thirst wave, 2026-12-08).
 * <ul>
 * <li><b>A town's well is clean</b>: water inside a standing {@code well} of any settlement ({@link Works}) is clean,
 * however it's taken (a bottle, bowl, waterskin, bucket or a sip): Jaymo's Kitchen asks us ({@code WaterSources.SAYS}),
 * so nothing here needs the Kitchen jar.</li>
 * <li><b>Fouling it</b>: filth in its water ({@link #filth}: rotten flesh, offal, dung) or a body fouls it for
 * {@link #FOUL_TICKS} (three days). Whoever threw it in takes Malice ({@code foul_well}), and where a realm's law holds it's
 * a crime ({@link Theft.Crime#WELL}): townsfolk who see it cry out, and the law comes as for any other. Townsfolk won't
 * drink from a fouled well, and say so when asked the way to it.</li>
 * <li><b>Asking the way</b> ({@link Directions}): to the town's well, and to the nearest spring (Kitchen's spring rock,
 * found by its point of interest).</li>
 * <li><b>Animals gather at springs</b>: beasts near one wander down to drink now and then, and a Ranger reading spring
 * water ({@link FoulWater#read}) sees the tracks round it ({@link #tracks}).</li>
 * </ul>
 */
public final class Wells {
	/** A fouled well stays foul this long (ticks: three days). */
	static final long FOUL_TICKS = 3L * 24000L;
	/** How often wells are looked into for filth (ticks); a player this near a town's seat for it to be looked at (blocks). */
	static final int EVERY = 20;
	static final double WATCHED = 96.0;
	/** A well's water may lie this far under its floor (a deep shaft), and this far round a settlement's seat its wells are. */
	static final int SHAFT = 12;
	static final double TOWN = 192.0;
	/** Whoever stands this near a body that ends up in a well put it there (blocks). */
	static final double BODY_THROWER = 8.0;
	/** Springs are sought this far (blocks); a beast this near one may go down to drink, one look in this many. */
	static final int SPRING_FAR = 256, SPRING_BEASTS = 24, DRINK_ODDS = 8;
	/** How often beasts near springs are looked at (ticks); how far from a player a spring is looked for (blocks). */
	static final int BEASTS_EVERY = 200, BEASTS_WATCHED = 48;
	/** A beast walks down to drink at this pace, and stays at the water this long (ticks). */
	static final double DRINK_SPEED = 0.9;
	static final int DRINK_TICKS = 120;
	/** The tracks a Ranger sees round a spring: how many, how far out (blocks), their colour. */
	static final int TRACKS = 6, TRACK_REACH = 3, TRACK_COLOR = 0x6B4F2A;

	private static final Identifier SPRING = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "spring");
	private static final Identifier OFFAL = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "offal");
	private static final Identifier MANURE = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "manure");

	/** On the overworld: each fouled well (by its lowest corner, {@link BlockPos#asLong}) and the game time it's clean again. Saved. */
	static final AttachmentType<Map<String, Long>> FOULED = AttachmentRegistry.create(JaymosKingdoms.id("fouled_wells"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Beasts gone down to drink at a spring: where, and when they give it up. */
	private record Drinking(BlockPos water, long until) {
	}

	private static final Map<UUID, Drinking> DRINKING = new HashMap<>();

	private Wells() {
	}

	@SuppressWarnings("unchecked")
	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Wells::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DRINKING.clear());
		if (!FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			return;
		}
		try {
			List<java.util.function.BiFunction<Level, BlockPos, Boolean>> says = (List<java.util.function.BiFunction<Level, BlockPos, Boolean>>)
				Class.forName("com.jaymoskitchen.climate.WaterSources").getField("SAYS").get(null);
			says.add(Wells::say);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for clean wells: {}", e.toString());
		}
	}

	/** Kitchen's question: the water at {@code pos} is a well's, clean (true) or fouled (false); null if it's no well's. */
	private static @Nullable Boolean say(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel server)) {
			return null;
		}
		Works.Built well = wellAt(server, pos);
		return well == null ? null : !fouled(server, well);
	}

	// ---- finding wells ------------------------------------------------------------------------------------------------

	/** The standing well whose shaft holds {@code pos}, or null. */
	static Works.@Nullable Built wellAt(ServerLevel level, BlockPos pos) {
		MinecraftServer server = level.getServer();
		if (level != Factions.level(server)) {
			return null;
		}
		Faction f = Factions.around(server, level, pos, TOWN);
		if (f == null) {
			return null;
		}
		for (Works.Built b : Works.of(server, f.id()).built()) {
			if (isWell(b) && inside(b, pos)) {
				return b;
			}
		}
		return null;
	}

	private static boolean isWell(Works.Built b) {
		return b.ruined() == 0L && b.entry().equals("well");
	}

	private static boolean inside(Works.Built b, BlockPos pos) {
		return pos.getX() >= b.min().getX() && pos.getX() <= b.max().getX() && pos.getZ() >= b.min().getZ() && pos.getZ() <= b.max().getZ()
			&& pos.getY() >= b.min().getY() - SHAFT && pos.getY() <= b.max().getY() + 1;
	}

	private static AABB box(Works.Built b) {
		return new AABB(b.min().getX(), b.min().getY() - SHAFT, b.min().getZ(), b.max().getX() + 1, b.max().getY() + 2, b.max().getZ() + 1);
	}

	/** {@code f}'s standing wells. */
	static List<Works.Built> of(MinecraftServer server, Faction f) {
		return Works.of(server, f.id()).built().stream().filter(Wells::isWell).toList();
	}

	/** The nearest of {@code f}'s standing wells to {@code from} (a clean one only, if {@code clean}), or null. */
	static Works.@Nullable Built nearest(ServerLevel level, Faction f, BlockPos from, boolean clean) {
		Works.Built best = null;
		double bestD = Double.MAX_VALUE;
		for (Works.Built b : of(level.getServer(), f)) {
			if (clean && fouled(level, b)) {
				continue;
			}
			double d = middle(b).distSqr(from);
			if (d < bestD) {
				best = b;
				bestD = d;
			}
		}
		return best;
	}

	static BlockPos middle(Works.Built b) {
		return new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY() + 1, (b.min().getZ() + b.max().getZ()) / 2);
	}

	/** The top water source in {@code b}'s shaft (what a bucket dips into), or null if it's dry or not loaded. */
	static @Nullable BlockPos water(ServerLevel level, Works.Built b) {
		if (!Loaded.made(level, b.min(), b.max())) {
			return null;
		}
		for (int y = b.max().getY() + 1; y >= b.min().getY() - SHAFT; y--) {
			for (BlockPos p : BlockPos.betweenClosed(b.min().getX(), y, b.min().getZ(), b.max().getX(), y, b.max().getZ())) {
				if (level.getFluidState(p).is(FluidTags.WATER) && level.getFluidState(p).isSource()) {
					return p.immutable();
				}
			}
		}
		return null;
	}

	// ---- fouling ------------------------------------------------------------------------------------------------------

	/** Whether {@code b} is fouled just now. */
	static boolean fouled(ServerLevel level, Works.Built b) {
		Map<String, Long> fouled = level.getServer().overworld().getAttached(FOULED);
		if (fouled == null) {
			return false;
		}
		Long until = fouled.get(Long.toString(b.min().asLong()));
		return until != null && until > level.getGameTime();
	}

	/** Filth that fouls a well: rotten flesh, Kitchen's offal and dung. */
	static boolean filth(ItemStack stack) {
		if (stack.is(Items.ROTTEN_FLESH)) {
			return true;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.equals(OFFAL) || id.equals(MANURE);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY == 0) {
			for (Faction f : Factions.all(server)) {
				if (f.fallen() || f.type() == FactionType.BARBARIAN || !watched(level, f.seat(), WATCHED)) {
					continue;
				}
				for (Works.Built b : of(server, f)) {
					if (Loaded.made(level, b.min(), b.max())) {
						look(level, f, b, now);
					}
				}
			}
			forget(level, now);
		}
		if (now % BEASTS_EVERY == 0) {
			beasts(level, now);
		}
		if (!DRINKING.isEmpty() && now % 20 == 0) {
			drinking(level, now);
		}
	}

	private static boolean watched(ServerLevel level, BlockPos at, double range) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(at, range)) {
				return true;
			}
		}
		return false;
	}

	/** Filth or a body in {@code b}'s water: it's fouled (filth sinks and is gone; a body stays where it fell). */
	private static void look(ServerLevel level, Faction f, Works.Built b, long now) {
		AABB box = box(b);
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box, i -> i.isAlive() && filth(i.getItem()) && i.isInWater())) {
			Entity thrower = item.getOwner();
			BlockPos at = item.blockPosition();
			item.discard();
			foul(level, f, b, at, thrower instanceof ServerPlayer p ? p : null, now);
		}
		if (fouled(level, b)) {
			return;
		}
		for (Entity body : level.getEntitiesOfClass(Entity.class, box, e -> e.isAlive() && KitchenCompat.isCorpse(e) && e.isInWater())) {
			ServerPlayer thrower = null;
			double best = BODY_THROWER * BODY_THROWER;
			for (ServerPlayer p : level.players()) {
				double d = p.distanceToSqr(body);
				if (!p.isSpectator() && !p.isCreative() && d <= best) {
					thrower = p;
					best = d;
				}
			}
			foul(level, f, b, body.blockPosition(), thrower, now);
			return;
		}
	}

	/** {@code b} is fouled (by {@code by}, if anyone): for three days from now; Malice, and a crime where a realm's law holds. */
	static void foul(ServerLevel level, Faction f, Works.Built b, BlockPos at, @Nullable ServerPlayer by, long now) {
		Map<String, Long> fouled = new HashMap<>(level.getServer().overworld().getAttachedOrElse(FOULED, Map.of()));
		fouled.put(Long.toString(b.min().asLong()), now + FOUL_TICKS);
		level.getServer().overworld().setAttached(FOULED, fouled);
		level.sendParticles(ParticleTypes.SPLASH, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0.0);
		level.playSound(null, at, SoundEvents.SLIME_SQUISH, SoundSource.BLOCKS, 0.7F, 0.6F);
		if (by == null || by.isCreative() || by.isSpectator()) {
			return;
		}
		Commandments.act(by, "foul_well");
		Faction law = Theft.lawAt(level, at);
		if (law != null) {
			Theft.commit(by, level, law, Theft.Crime.WELL, at, null, false);
		}
	}

	/** Wells clean again are let go. */
	private static void forget(ServerLevel level, long now) {
		Map<String, Long> fouled = level.getServer().overworld().getAttached(FOULED);
		if (fouled == null || fouled.values().stream().noneMatch(until -> until <= now)) {
			return;
		}
		Map<String, Long> left = new HashMap<>(fouled);
		left.values().removeIf(until -> until <= now);
		if (left.isEmpty()) {
			level.getServer().overworld().removeAttached(FOULED);
		} else {
			level.getServer().overworld().setAttached(FOULED, left);
		}
	}

	// ---- springs ------------------------------------------------------------------------------------------------------

	/** The nearest spring rock to {@code from} (within {@link #SPRING_FAR}), or null (none, or no Kitchen). */
	static @Nullable BlockPos nearestSpring(ServerLevel level, BlockPos from, int far) {
		if (!FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			return null;
		}
		return level.getPoiManager().findClosest(h -> h.unwrapKey().map(k -> k.identifier().equals(SPRING)).orElse(false), from, far,
			PoiManager.Occupancy.ANY).orElse(null);
	}

	/** Whether a spring's rock lies right under {@code water}: its own pool. */
	static boolean springPool(ServerLevel level, BlockPos water) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(water.below()).getBlock());
		return id.getNamespace().equals(KitchenCompat.MOD) && id.getPath().equals("spring_rock");
	}

	/** A Ranger reading a spring's water sees where the beasts come down to drink: hoof and paw marks round it. */
	static void tracks(ServerLevel level, ServerPlayer reader, BlockPos water) {
		if (!springPool(level, water)) {
			return;
		}
		var random = level.getRandom();
		for (int i = 0; i < TRACKS; i++) {
			int dx = random.nextInt(TRACK_REACH * 2 + 1) - TRACK_REACH, dz = random.nextInt(TRACK_REACH * 2 + 1) - TRACK_REACH;
			BlockPos column = water.offset(dx, 0, dz);
			BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(ground.getY() - water.getY()) > 3 || !level.getFluidState(ground.below()).isEmpty()) {
				continue;
			}
			level.sendParticles(reader, Fx.mote(TRACK_COLOR, 0.8F), true, false, ground.getX() + 0.5, ground.getY() + 0.05, ground.getZ() + 0.5,
				0, 0.0, 1.0, 0.0, 0.01);
		}
	}

	/** Beasts near springs that players are near: now and then one wanders down to drink. */
	private static void beasts(ServerLevel level, long now) {
		if (!FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			return;
		}
		Set<BlockPos> springs = new HashSet<>();
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator()) {
				continue;
			}
			BlockPos rock = nearestSpring(level, p.blockPosition(), BEASTS_WATCHED);
			if (rock != null) {
				springs.add(rock);
			}
		}
		var random = level.getRandom();
		for (BlockPos rock : springs) {
			BlockPos water = rock.above();
			if (!level.getFluidState(water).is(FluidTags.WATER)) {
				continue;
			}
			for (Animal beast : level.getEntitiesOfClass(Animal.class, new AABB(water).inflate(SPRING_BEASTS),
				a -> a.isAlive() && !a.isBaby() && !a.isLeashed() && !a.isVehicle() && !a.isPassenger() && !DRINKING.containsKey(a.getUUID())
					&& !(a instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()))) {
				if (random.nextInt(DRINK_ODDS) != 0) {
					continue;
				}
				DRINKING.put(beast.getUUID(), new Drinking(water, now + DRINK_TICKS * 4L));
				Vec3 to = Vec3.atBottomCenterOf(water);
				beast.getNavigation().moveTo(to.x, to.y, to.z, DRINK_SPEED);
			}
		}
	}

	/** Beasts gone to drink: at the water, they dip their heads and drink; too long getting there, and they give it up. */
	private static void drinking(ServerLevel level, long now) {
		var it = DRINKING.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			Entity entity = level.getEntity(e.getKey());
			Drinking d = e.getValue();
			if (!(entity instanceof Animal beast) || !beast.isAlive() || now > d.until() || beast.getTarget() != null) {
				it.remove();
				continue;
			}
			if (beast.position().distanceToSqr(Vec3.atBottomCenterOf(d.water())) > 2.5 * 2.5) {
				if (beast.getNavigation().isDone()) {
					beast.getNavigation().moveTo(d.water().getX() + 0.5, d.water().getY(), d.water().getZ() + 0.5, DRINK_SPEED);
				}
				continue;
			}
			beast.getNavigation().stop();
			beast.getLookControl().setLookAt(d.water().getX() + 0.5, d.water().getY() - 0.5, d.water().getZ() + 0.5);
			if (level.getRandom().nextBoolean()) {
				level.playSound(null, beast.getX(), beast.getY(), beast.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.4F, 0.8F);
				level.sendParticles(ParticleTypes.SPLASH, d.water().getX() + 0.5, d.water().getY() + 0.9, d.water().getZ() + 0.5, 3, 0.2, 0.0, 0.2, 0.0);
			}
			if (d.until() - now > DRINK_TICKS * 3L) {
				// (there now: they drink a little while, then go)
				e.setValue(new Drinking(d.water(), now + DRINK_TICKS));
			}
		}
	}
}
