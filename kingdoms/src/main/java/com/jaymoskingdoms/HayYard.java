package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Where Tavi came down (docs/Solmeri-Quests-Plan.md, "The Child Who Fell"): a haystack and a small barn on open ground near the farm
 * of whoever tells the tale, a low wall to put bread on, a hay cart and a calf.
 * <p>She is a person of the tale like any other ({@link TaleCast}); this has her where each day of it finds her: at the hay, up on the
 * roof at night, holding up the end of the cart, with the calf on a string. The yard and the calf stay when the tale is over. Places of
 * the tale ({@code "at": "hay"}, {@code "mark"}) are read off the layout ({@link #mark}).
 */
final class HayYard {
	static final String TALE = "the_child_who_fell";

	// ---- tuning ----
	/** The middle of the hay, the cart's axle and the line of the wall, from the yard's middle; the wall's ends. */
	private static final int HAY_X = -6, CART_Z = 3, WALL_Z = -4, WALL_X0 = -8, WALL_X1 = 2;
	/** The seat on the ridge of the barn: this far along and up. */
	private static final double ROOF_X = 7.5, ROOF_Y = 7.5, ROOF_Z = 0.5;
	/** How far the cart's end is held up (degrees). */
	private static final float HELD = 17.0F;
	/** What goes on in the yard goes on with a player of the tale this near. */
	static final double NEAR = 64.0;
	/** The farmer is fetched over from this far, and stands this near. */
	private static final double FETCHED = 96.0, BESIDE = 3.0;
	/** She is heard to come down this near a player, this far from the farmer (blocks). */
	private static final double HEARD = 72.0, FALLS = 26.0;
	private static final int MOST = 60;
	/** A calf's age, grown in five days (ticks). */
	private static final int CALF_AGE = -5 * 24000;
	static final String CALF_TAG = "jaymoskingdoms.tavis_calf", FELL_TAG = "jaymoskingdoms.child_fell";
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	/** The steps at which the calf is hers to hold. */
	private static final Set<String> CALF = Set.of("calf", "rest_3", "bread", "which", "bed", "sky", "leave");

	/** One: whose tale ({@code home}, where the asker stood), its middle, whether it stands (no ground for it: only a spot), whether the calf and the coat have come. */
	record Yard(BlockPos home, BlockPos at, boolean stands, boolean calf, boolean coat) {
		static final Codec<Yard> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("home").forGetter(Yard::home),
			BlockPos.CODEC.fieldOf("at").forGetter(Yard::at),
			Codec.BOOL.fieldOf("stands").forGetter(Yard::stands),
			Codec.BOOL.fieldOf("calf").forGetter(Yard::calf),
			Codec.BOOL.fieldOf("coat").forGetter(Yard::coat)).apply(i, Yard::new));
	}

	private static final AttachmentType<List<Yard>> YARDS = AttachmentRegistry.create(JaymosKingdoms.id("hay_yards"),
		builder -> builder.persistent(Yard.CODEC.listOf()));

	private static final List<DobsWall.Piece> CART = List.of(
		piece(Blocks.SPRUCE_PLANKS, 0.0F, 0.62F, 0.0F, 1.2F, 0.1F, 2.2F, 0.0F),
		piece(Blocks.SPRUCE_PLANKS, -0.57F, 0.82F, 0.0F, 0.06F, 0.34F, 2.2F, 0.0F),
		piece(Blocks.SPRUCE_PLANKS, 0.57F, 0.82F, 0.0F, 0.06F, 0.34F, 2.2F, 0.0F),
		piece(Blocks.STRIPPED_SPRUCE_LOG, 0.0F, 0.42F, 0.0F, 1.5F, 0.1F, 0.1F, 0.0F),
		piece(Blocks.STRIPPED_SPRUCE_LOG, -0.45F, 0.6F, 1.6F, 0.08F, 0.08F, 1.1F, 0.0F),
		piece(Blocks.STRIPPED_SPRUCE_LOG, 0.45F, 0.6F, 1.6F, 0.08F, 0.08F, 1.1F, 0.0F),
		// (a wheel at each side)
		piece(Blocks.DARK_OAK_PLANKS, -0.72F, 0.42F, 0.0F, 0.08F, 0.8F, 0.8F, 0.0F),
		piece(Blocks.DARK_OAK_PLANKS, -0.72F, 0.42F, 0.0F, 0.09F, 0.8F, 0.8F, 45.0F),
		piece(Blocks.DARK_OAK_PLANKS, 0.72F, 0.42F, 0.0F, 0.08F, 0.8F, 0.8F, 0.0F),
		piece(Blocks.DARK_OAK_PLANKS, 0.72F, 0.42F, 0.0F, 0.09F, 0.8F, 0.8F, 45.0F),
		piece(Blocks.HAY_BLOCK, 0.0F, 1.0F, -0.5F, 1.0F, 0.8F, 1.0F, 0.0F),
		piece(Blocks.HAY_BLOCK, 0.0F, 0.9F, 0.45F, 0.95F, 0.6F, 0.8F, 0.0F));

	private static DobsWall.Piece piece(Block block, float x, float y, float z, float w, float h, float d, float turn) {
		return new DobsWall.Piece(block.defaultBlockState(), new Vector3f(x, y, z), new Vector3f(w, h, d), turn);
	}

	/** The cart in each yard a player is by, by the yard's farm. */
	private static final Map<BlockPos, List<Display.BlockDisplay>> CARTS = new HashMap<>();

	private HayYard() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HayYard::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CARTS.clear());
	}

	// ---- where it is -------------------------------------------------------------------------------------------------------

	/** The one near {@code home}, or null while there is none. */
	static @Nullable Yard of(ServerLevel level, BlockPos home) {
		for (Yard y : level.getAttachedOrElse(YARDS, List.of())) {
			if (y.home().equals(home)) {
				return y;
			}
		}
		return null;
	}

	/** The one near {@code home}: found and built now, if there is none and its land is there. */
	static @Nullable Yard wanted(ServerLevel level, BlockPos home) {
		Yard had = of(level, home);
		if (had != null || !level.isLoaded(home)) {
			return had;
		}
		BlockPos at = DobsWall.choose(level, home);
		if (at != null) {
			build(level, at);
		}
		return keep(level, new Yard(home, at == null ? DobsWall.spot(level, home) : at, at != null, false, false));
	}

	static Yard keep(ServerLevel level, Yard yard) {
		List<Yard> all = new ArrayList<>(level.getAttachedOrElse(YARDS, List.of()));
		all.removeIf(y -> y.home().equals(yard.home()));
		all.add(yard);
		while (all.size() > MOST) {
			all.removeFirst();
		}
		level.setAttached(YARDS, List.copyOf(all));
		return yard;
	}

	/** A spot of {@code yard}'s: {@code hay}, in front of it, {@code cart}, at the end of it, {@code calf}, {@code wall}, by it, {@code barn}, below the roof. */
	static BlockPos mark(Yard yard, String mark) {
		if (!yard.stands()) {
			return yard.at();
		}
		return switch (mark) {
			case "cart" -> yard.at().offset(-2, 0, CART_Z);
			case "calf" -> yard.at().offset(1, 0, 0);
			case "wall" -> yard.at().offset(-2, 0, WALL_Z + 1);
			case "barn" -> yard.at().offset(4, 0, 0);
			default -> yard.at().offset(HAY_X + 3, 0, 0);
		};
	}

	/** The seat on the barn's ridge; null without a barn. */
	static @Nullable Vec3 roof(Yard yard) {
		return yard.stands() ? Vec3.atLowerCornerOf(yard.at()).add(ROOF_X, ROOF_Y, ROOF_Z) : null;
	}

	// ---- laid out -----------------------------------------------------------------------------------------------------------

	/** The ground evened, the barn and the low wall put up, and the hay as she left it, with {@code at} its middle. */
	static void build(ServerLevel level, BlockPos at) {
		DobsWall.even(level, at);
		DobsWall.barn(level, at);
		BlockState hay = Blocks.HAY_BLOCK.defaultBlockState(), wall = Blocks.COBBLESTONE_WALL.defaultBlockState();
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				int out = Math.max(Math.abs(x), Math.abs(z));
				// (its corners are gone, and there is a hole in the top of it)
				if (Math.abs(x) + Math.abs(z) < 4) {
					DobsWall.set(level, at, HAY_X + x, 0, z, hay);
				}
				if (out == 1) {
					DobsWall.set(level, at, HAY_X + x, 1, z, hay);
				}
			}
		}
		DobsWall.set(level, at, HAY_X - 1, 2, 0, hay);
		for (int[] off : new int[][] {{-10, 3}, {-3, 4}, {-2, -2}}) {
			DobsWall.set(level, at, off[0], 0, off[1], hay);
		}
		for (int x = WALL_X0; x <= WALL_X1; x++) {
			// (each placed as a player would, so they join)
			BlockPos p = at.offset(x, 0, WALL_Z);
			level.setBlock(p, wall, Block.UPDATE_CLIENTS);
		}
		for (int x = WALL_X0; x <= WALL_X1; x++) {
			BlockPos p = at.offset(x, 0, WALL_Z);
			level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), FLAGS);
		}
	}

	// ---- its days ------------------------------------------------------------------------------------------------------------

	/** Where the open step {@code step} has her. */
	static String stands(String step) {
		return switch (step) {
			case "cart" -> "cart";
			case "calf", "rest_3" -> "calf";
			case "bread" -> "wall";
			default -> "hay";
		};
	}

	private static void tick(MinecraftServer server) {
		int ticks = server.getTickCount();
		if (ticks % 10 != 6) {
			return;
		}
		ServerLevel level = Factions.level(server);
		Set<BlockPos> by = new java.util.HashSet<>();
		for (ServerPlayer player : level.players()) {
			Tales.Run run = player.isSpectator() ? null : Tales.runOf(player, TALE);
			Yard yard = run == null ? null : of(level, BlockPos.of(run.home));
			if (yard != null && player.distanceToSqr(Vec3.atCenterOf(yard.at())) < NEAR * NEAR) {
				by.add(yard.home());
				day(level, player, run, yard);
			}
			if (ticks % 100 == 6 && evening(level)) {
				falls(level, player);
			}
		}
		for (Iterator<Map.Entry<BlockPos, List<Display.BlockDisplay>>> it = CARTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<BlockPos, List<Display.BlockDisplay>> e = it.next();
			if (!by.contains(e.getKey()) || e.getValue().stream().anyMatch(Display.BlockDisplay::isRemoved)) {
				DobsWall.gone(e.getValue());
				it.remove();
			}
		}
	}

	private static void day(ServerLevel level, ServerPlayer player, Tales.Run run, Yard yard) {
		String step = run.step;
		Mob tavi = CameDown.who(player, TALE, "tavi");
		if (tavi != null) {
			BlockPos to = mark(yard, stands(step));
			Vec3 roof = (step.startsWith("roof") || step.equals("rest_1")) && Approaches.night(level) ? roof(yard) : null;
			if (roof != null) {
				up(level, tavi, yard, roof);
			} else {
				down(level, tavi, yard);
				TaleCast.send(tavi, to);
				if (tavi.distanceToSqr(Vec3.atBottomCenterOf(to)) > 1.5 * 1.5 && tavi.getNavigation().isDone()) {
					tavi.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.7);
				}
			}
			if (CALF.contains(step)) {
				calf(level, yard, tavi);
			}
		}
		if (yard.stands()) {
			cart(level, yard, step.equals("cart"), tavi);
		}
		if (step.equals("cart") || step.equals("bread")) {
			// (over from the house for it)
			Mob giver = TaleScenes.who(level, player, run, "giver") instanceof Mob m ? m : null;
			BlockPos to = step.equals("cart") ? yard.at().offset(0, 0, CART_Z - 2) : mark(yard, "wall").east(2);
			if (giver != null && !giver.isSleeping() && giver.distanceToSqr(Vec3.atBottomCenterOf(to)) > BESIDE * BESIDE
				&& giver.distanceToSqr(Vec3.atBottomCenterOf(to)) < FETCHED * FETCHED) {
				TaleScenes.walkTo(giver, Vec3.atBottomCenterOf(to), 0.6F);
			}
		}
		if (step.equals("coat") && !yard.coat()) {
			coat(level, yard);
		}
	}

	/** She is up on the ridge, sat down, as anyone is who can fly. */
	private static void up(ServerLevel level, Mob tavi, Yard yard, Vec3 roof) {
		if (tavi.isPassenger() && tavi.distanceToSqr(roof) < 4.0) {
			return;
		}
		TaleCast.send(tavi, mark(yard, "barn"));
		if (tavi.distanceToSqr(roof) > 1.0) {
			GroundSeats.standUp(tavi);
			puff(level, tavi.position());
			tavi.getNavigation().stop();
			tavi.snapTo(roof.x, roof.y, roof.z, 90.0F, -30.0F);
			puff(level, roof);
		}
		tavi.setOnGround(true);
		GroundSeats.sitDown(tavi, roof.add(-6.0, 4.0, 0.0));
	}

	private static void down(ServerLevel level, Mob tavi, Yard yard) {
		if (yard.stands() && tavi.getY() > yard.at().getY() + 4.0 && tavi.distanceToSqr(Vec3.atCenterOf(yard.at())) < 20.0 * 20.0) {
			GroundSeats.standUp(tavi);
			Vec3 at = Vec3.atBottomCenterOf(mark(yard, "hay"));
			puff(level, tavi.position());
			tavi.snapTo(at.x, at.y, at.z, -90.0F, 0.0F);
			puff(level, at);
		}
	}

	private static void puff(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.1, at.z, 6, 0.2, 0.05, 0.2, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.NEUTRAL, 0.3F, 1.7F);
	}

	/** The calf, on its string while she is by; it is the farm's, and stays. */
	private static void calf(ServerLevel level, Yard yard, Mob tavi) {
		if (!yard.calf()) {
			Cow calf = EntityTypes.COW.create(level, EntitySpawnReason.EVENT);
			if (calf != null) {
				Vec3 at = Vec3.atBottomCenterOf(mark(yard, "calf").south());
				calf.snapTo(at.x, at.y, at.z, 180.0F, 0.0F);
				calf.finalizeSpawn(level, level.getCurrentDifficultyAt(calf.blockPosition()), EntitySpawnReason.EVENT, null);
				calf.setAge(CALF_AGE);
				calf.addTag(CALF_TAG);
				calf.setPersistenceRequired();
				level.addFreshEntity(calf);
			}
			keep(level, new Yard(yard.home(), yard.at(), yard.stands(), true, yard.coat()));
			return;
		}
		for (Cow calf : level.getEntitiesOfClass(Cow.class, tavi.getBoundingBox().inflate(7.0), c -> c.entityTags().contains(CALF_TAG) && c.isAlive())) {
			if (!calf.isLeashed()) {
				calf.setLeashedTo(tavi, true);
			}
		}
	}

	/** The string is let go of. */
	static void letGo(Mob tavi) {
		for (Cow calf : tavi.level().getEntitiesOfClass(Cow.class, tavi.getBoundingBox().inflate(16.0), c -> c.getLeashHolder() == tavi)) {
			calf.removeLeash();
		}
	}

	private static void cart(ServerLevel level, Yard yard, boolean held, @Nullable Mob tavi) {
		List<Display.BlockDisplay> pieces = CARTS.get(yard.home());
		Vec3 at = Vec3.atBottomCenterOf(yard.at().offset(0, 0, CART_Z));
		if (pieces == null) {
			pieces = DobsWall.made(level, CART);
			for (Display.BlockDisplay d : pieces) {
				d.setPosRotInterpolationDuration(8);
				d.snapTo(at.x, at.y, at.z, 90.0F, 0.0F);
				level.addFreshEntity(d);
			}
			CARTS.put(yard.home(), pieces);
			return;
		}
		boolean up = held && tavi != null && tavi.distanceToSqr(Vec3.atBottomCenterOf(mark(yard, "cart"))) < 4.0;
		for (Display.BlockDisplay d : pieces) {
			d.snapTo(at.x, at.y, at.z, 90.0F, up ? -HELD : 0.0F);
		}
		if (up) {
			tavi.getNavigation().stop();
			tavi.getLookControl().setLookAt(at.x, at.y + 1.0, at.z, 30.0F, 30.0F);
			Gravitas.show(tavi, 40);
		}
	}

	/** Folded on the wall, a size too large. */
	static void coat(ServerLevel level, Yard yard) {
		BlockPos p = mark(yard, "wall").offset(0, 1, -1);
		if (yard.stands() && level.getBlockState(p).canBeReplaced() && !level.getBlockState(p.below()).isAir()) {
			level.setBlock(p, Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.GREEN).defaultBlockState(), Block.UPDATE_ALL);
		}
		keep(level, new Yard(yard.home(), yard.at(), yard.stands(), yard.calf(), true));
	}

	// ---- the evening it begins ---------------------------------------------------------------------------------------------------

	/** From when the sun is low till it is dark. */
	private static boolean evening(ServerLevel level) {
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return time >= 11000L && time < 15000L;
	}

	/** A farmer near {@code player} has the tale to tell, and it is evening: something comes down out there, once. */
	private static void falls(ServerLevel level, ServerPlayer player) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(HEARD), v -> v.isAlive() && v.hasAttached(Quests.OFFER)
			&& !v.entityTags().contains(FELL_TAG))) {
			Quest q = v.getAttached(Quests.OFFER).quest().orElse(null);
			if (q == null || !q.template().equals(Tales.QUEST + TALE)) {
				continue;
			}
			v.addTag(FELL_TAG);
			RandomSource random = level.getRandom();
			double turn = random.nextDouble() * Math.PI * 2.0;
			fall(level, v.position().add(Math.cos(turn) * FALLS, 0.0, Math.sin(turn) * FALLS));
			return;
		}
	}

	private static void fall(ServerLevel level, Vec3 to) {
		// (a gold line down the sky, and a noise like a slammed door)
		for (int i = 0; i < 24; i++) {
			int step = i;
			ErrandScenes.later(level, i / 2 + 1, () -> {
				double up = (24 - step) * 3.0;
				level.sendParticles(ParticleTypes.WAX_ON, to.x + up * 0.4, to.y + up, to.z, 10, 0.3, 1.0, 0.3, 0.0);
			});
		}
		ErrandScenes.later(level, 14, () -> {
			level.playSound(null, to.x, to.y, to.z, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.NEUTRAL, 6.0F, 0.5F);
			level.playSound(null, to.x, to.y, to.z, SoundEvents.GRASS_BREAK, SoundSource.NEUTRAL, 4.0F, 0.6F);
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.HAY_BLOCK.defaultBlockState()), to.x, to.y + 2.0, to.z, 80, 1.5, 1.5,
				1.5, 0.2);
		});
	}
}
