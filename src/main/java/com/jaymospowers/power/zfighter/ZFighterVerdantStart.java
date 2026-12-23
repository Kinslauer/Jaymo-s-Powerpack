package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.eden.Eden;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Raised under the green sky (Andy's Z Fighter beat sheet Y2, wave 6 q12 to q18, all on the suggestions). A Verdant-born
 * fighter who starts in the Verdant World wakes in their foster mother's house:
 * <ul>
 * <li><b>Her</b> (q12, q13): a grown Verdant villager of that village (MCA), with a name and face of her own, kept for good
 * and living round the house they wake in (Kingdoms' {@code ZFighterFolk.fosterMother}). She is their mother in MCA's
 * family tree, so MCA's own talk, gifts and mail treat her as their parent. Whenever they come back to the Verdant World
 * she says so ({@link #HOME_LINES}).</li>
 * <li><b>The farewell</b> (q14): an opening once they press Begin Journey ({@link ZFighterOpenings}). They wake by the
 * bed; she walks them to the door, stops, and gives them the compass to the gate with a line or two over her head. Her hand
 * on their shoulder, she steps back into the doorway, and the bars fade as they step out. With no bed or door to be found
 * near, the same words and compass where they stand.</li>
 * <li><b>Her letters</b> (q15 to q17): by Kingdoms' own post (a pigeon, or a townsman in a town), only while they're in
 * the Overworld: off-world they wait. The first about {@link #FIRST_LETTER} after they first come to the Overworld, then
 * one every {@link #LETTER_MIN} to {@link #LETTER_MAX}, for good; visiting her puts the next back by {@link #VISIT_PUSH}.
 * Each has village news and her asking after them, and what they've done since the last one (sagas told, forms opened,
 * worlds freed, tournaments won). One in {@link #GIFT_ONE_IN} has a little gift folded in (dried limphium or a gravilite
 * chip) that falls out into their pack when it reaches them.</li>
 * <li><b>Writing back</b> (q18): a Kingdoms letter sealed to her name and given to a pigeon or a townsman reaches her,
 * even off-world (Kingdoms' {@code PowersCompat.letterOut} hands it to {@link #written}). Her next letter comes within
 * {@link #REPLY_SOON} and answers a line of theirs.</li>
 * </ul>
 * If she dies, her letters stop; one last one comes from the village to say so.
 */
public final class ZFighterVerdantStart {
	/** How far round where they wake a bed is looked for (blocks across, and up and down), and how far from it a door. */
	static final int BED_REACH = 40, BED_HEIGHT = 12, DOOR_REACH = 8;
	/** The farewell's shots (ticks): waking, the walk to the door, at the door, stepping out, home into their eyes. */
	static final int WAKE_TICKS = 70, WALK_TICKS = 60, DOOR_TICKS = 110, OUT_TICKS = 60, BACK_TICKS = 25;
	/** The letters' clock (game ticks): the first, then each next between the two, a visit's push, an answer's haste. */
	static final long DAY = 24000L;
	static final long FIRST_LETTER = DAY * 2, LETTER_MIN = DAY * 4, LETTER_MAX = DAY * 6, VISIT_PUSH = DAY, REPLY_SOON = DAY / 2;
	/** One letter in this many has a gift folded in; the dried leaves in one. */
	static final int GIFT_ONE_IN = 3, LEAVES = 3;
	/** How near she greets them, home again (blocks). */
	static final double GREET_NEAR = 6.0;
	/** How many of each kind of line there are (lang keys numbered from 1). */
	static final int NEWS = 8, ASKS = 5, ANSWERS = 3, HOME_LINES = 3;
	/** The most of their letter she quotes back (characters). */
	static final int QUOTE_MOST = 90;

	public static final String MOTHER_TAG = "jaymospowers_verdant_mother";
	/** On a letter of hers: the gift folded in it ("limphium" or "gravilite"), till it falls out. */
	static final String GIFT_KEY = "jaymospowers_mother_gift";
	static final String L = "verdant.jaymospowers.mother.";

	/** Still in the Verdant World since they woke; gone out into the world. */
	static final int RAISED = 0, AWAY = 1;

	/**
	 * Their story: their mother (and her name), her house, the gate, how far along, when her next letter comes and how many
	 * there have been, what they'd done when she last wrote (sagas, forms, worlds freed, tournaments told of) and the
	 * tournaments they've won, a line of theirs still to answer, whether she's greeted them this visit, and whether she's gone
	 * (and that told).
	 */
	static final class Story {
		Optional<UUID> mother;
		String name;
		BlockPos house, gate;
		int stage;
		long next;
		int letters, sagas, forms, freed, told, wins;
		String reply;
		boolean greeted, gone, mourned;

		static final Codec<Story> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.optionalFieldOf("mother").forGetter(s -> s.mother),
			Codec.STRING.optionalFieldOf("name", "").forGetter(s -> s.name),
			BlockPos.CODEC.optionalFieldOf("house", BlockPos.ZERO).forGetter(s -> s.house),
			BlockPos.CODEC.optionalFieldOf("gate", BlockPos.ZERO).forGetter(s -> s.gate),
			Codec.INT.optionalFieldOf("stage", RAISED).forGetter(s -> s.stage),
			Codec.LONG.optionalFieldOf("next", -1L).forGetter(s -> s.next),
			Codec.INT.optionalFieldOf("letters", 0).forGetter(s -> s.letters),
			Codec.INT.optionalFieldOf("sagas", 0).forGetter(s -> s.sagas),
			Codec.INT.optionalFieldOf("forms", 0).forGetter(s -> s.forms),
			Codec.INT.optionalFieldOf("freed", 0).forGetter(s -> s.freed),
			Codec.INT.optionalFieldOf("told", 0).forGetter(s -> s.told),
			Codec.INT.optionalFieldOf("wins", 0).forGetter(s -> s.wins),
			Codec.STRING.optionalFieldOf("reply", "").forGetter(s -> s.reply),
			Codec.BOOL.optionalFieldOf("greeted", false).forGetter(s -> s.greeted),
			Codec.BOOL.optionalFieldOf("gone", false).forGetter(s -> s.gone),
			Codec.BOOL.optionalFieldOf("mourned", false).forGetter(s -> s.mourned)).apply(i, Story::new));

		Story(Optional<UUID> mother, String name, BlockPos house, BlockPos gate, int stage, long next, int letters, int sagas, int forms,
			int freed, int told, int wins, String reply, boolean greeted, boolean gone, boolean mourned) {
			this.mother = mother;
			this.name = name;
			this.house = house;
			this.gate = gate;
			this.stage = stage;
			this.next = next;
			this.letters = letters;
			this.sagas = sagas;
			this.forms = forms;
			this.freed = freed;
			this.told = told;
			this.wins = wins;
			this.reply = reply;
			this.greeted = greeted;
			this.gone = gone;
			this.mourned = mourned;
		}
	}

	public static final AttachmentType<Story> STORY = AttachmentRegistry.create(JaymosPowers.id("zfighter_verdant_story"),
		builder -> builder.persistent(Story.CODEC).copyOnDeath());

	/** Mothers who have died (their ids), for their children who were away. Not saved: a child on at the time hears at once. */
	private static final Set<UUID> LOST = new HashSet<>();

	private ZFighterVerdantStart() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterVerdantStart::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.entityTags().contains(MOTHER_TAG) && entity.level() instanceof ServerLevel level) {
				LOST.add(entity.getUUID());
				for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
					Story s = p.getAttached(STORY);
					if (s != null && s.mother.isPresent() && s.mother.get().equals(entity.getUUID())) {
						s.gone = true;
						p.setAttached(STORY, s);
					}
				}
			}
		});
		// (a farewell cut short by a restart leaves her standing still: she walks again)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && entity.entityTags().contains(MOTHER_TAG) && mob.isNoAi()) {
				mob.setNoAi(false);
			}
		});
	}

	// ---------------------------------------------------------------- the start (behind the loading screen)

	/** (From {@link ZFighterStarts}) {@code player} wakes in the Verdant World; the gate is at {@code gate}. The farewell plays once they begin. */
	static void landed(ServerPlayer player, BlockPos gate) {
		player.setAttached(STORY, new Story(Optional.empty(), "", BlockPos.ZERO, gate, RAISED, -1L, 0, 0, 0, 0, 0, 0, "", false, false, false));
		ZFighterOpenings.afterBegin(player, () -> farewell(player));
	}

	private static ItemStack compass(Story s) {
		return ZFighterStarts.compass(ZFighterSites.VERDANT_WORLD, s.gate);
	}

	// ---------------------------------------------------------------- the farewell (q14)

	/** A spot to stand by a bed, and the bed's head. */
	private record Bedside(BlockPos spot, BlockPos head) {
	}

	/** A door (its lower half), the floor inside it and outside it, and the way out. */
	private record Door(BlockPos door, BlockPos inside, BlockPos outside, Direction out) {
	}

	static void farewell(ServerPlayer player) {
		Story s = player.getAttached(STORY);
		if (s == null || s.mother.isPresent() || player.isRemoved()) {
			return;
		}
		ServerLevel level = player.level();
		if (level.dimension() != ZFighterSites.VERDANT_WORLD) {
			ZFighterSagas.give(player, compass(s));
			return;
		}
		Bedside bed = bedside(level, player.blockPosition());
		Door door = bed == null ? null : door(level, bed.head());
		Vec3 at = door != null ? Vec3.atBottomCenterOf(door.inside()) : player.position().add(player.getLookAngle().horizontal().normalize().scale(2.0));
		BlockPos home = bed != null ? bed.head() : player.blockPosition();
		Object made = KingdomsCompat.call("ZFighterFolk", "fosterMother", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, BlockPos.class,
			ServerPlayer.class}, null, level, at, ZFighterOpenings.yaw(at, player.position()), home, player);
		if (!(made instanceof LivingEntity mother)) {
			// (no MCA: no one to say goodbye, only the compass the village keyed)
			ZFighterSagas.give(player, compass(s));
			return;
		}
		mother.addTag(MOTHER_TAG);
		s.mother = Optional.of(mother.getUUID());
		s.name = mother.getName().getString();
		s.house = home;
		player.setAttached(STORY, s);
		KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, mother);
		if (bed != null && door != null) {
			house(player, s, mother, bed, door);
		} else {
			here(player, s, mother);
		}
	}

	/** The farewell in her house: waking by the bed, the walk to the door, the compass, stepping out. */
	private static void house(ServerPlayer player, Story s, LivingEntity mother, Bedside bed, Door door) {
		ServerLevel level = player.level();
		Vec3 by = Vec3.atBottomCenterOf(bed.spot()), in = Vec3.atBottomCenterOf(door.inside()), doorway = Vec3.atBottomCenterOf(door.door()),
			outside = Vec3.atBottomCenterOf(door.outside());
		Vec3 outward = new Vec3(door.out().getStepX(), 0.0, door.out().getStepZ());
		Vec3 side = new Vec3(-outward.z, 0.0, outward.x);
		double eyes = player.getDimensions(Pose.STANDING).eyeHeight();
		float yawOut = ZFighterOpenings.yaw(outside, outside.add(outward));
		player.teleportTo(level, by.x, by.y, by.z, Set.of(), ZFighterOpenings.yaw(by, in), 0.0F, false);
		Vec3 pillow = Vec3.atCenterOf(bed.head()).add(0.0, 0.45, 0.0);
		Vec3 high = by.add(0.0, eyes + 0.7, 0.0).add(by.subtract(in).normalize().scale(0.6));
		Vec3 front = outside.add(outward.scale(2.8)).add(side.scale(1.1)).add(0.0, eyes - 0.1, 0.0);
		Vec3 wide = outside.add(outward.scale(3.4)).add(side.scale(-0.9)).add(0.0, eyes + 0.1, 0.0);
		List<ZFighterOpenings.Cut> cuts = List.of(
			// waking: from the pillow, up to her, coming to the bed
			ZFighterOpenings.follow(pillow, pillow.add(0.0, 0.35, 0.0), mother, in.add(0.0, eyes, 0.0), WAKE_TICKS),
			// over the bed, after her to the door
			ZFighterOpenings.follow(high, high.add(in.subtract(by).normalize().scale(0.8)), mother, in.add(0.0, eyes, 0.0), WALK_TICKS),
			// at the door, from outside: her behind them, the compass
			ZFighterOpenings.cut(front, front.subtract(outward.scale(0.4)), doorway.add(0.0, eyes - 0.1, 0.0), DOOR_TICKS),
			// they step out; she stands in the doorway
			ZFighterOpenings.cut(wide, wide.subtract(outward.scale(0.6)).add(0.0, 0.15, 0.0), doorway.add(0.0, eyes - 0.2, 0.0), OUT_TICKS));
		int total = ZFighterOpenings.play(player, cuts, BACK_TICKS, yawOut, 4.0F);
		if (total == 0) {
			give(player, s, mother);
			return;
		}
		// she comes to the bed, and says they're awake
		walk(mother, by.add(in.subtract(by).normalize().scale(1.2)), 0.5);
		later(player, mother, 30, () -> tell(player, mother, "wake.1"));
		// then to the door, and asks them along
		int walk = WAKE_TICKS;
		later(player, mother, walk, () -> {
			walk(mother, in, 0.55);
			tell(player, mother, "wake.2");
		});
		later(player, mother, walk + WALK_TICKS - 8, () -> open(level, door.door(), true));
		// at the door: them in the doorway looking out, her just behind; the compass, her words, her hand on their shoulder
		int at = walk + WALK_TICKS;
		later(player, mother, at, () -> {
			ZFighterOpenings.place(player, doorway, yawOut);
			stand(mother, in, ZFighterOpenings.yaw(in, doorway));
		});
		later(player, mother, at + 14, () -> give(player, s, mother));
		later(player, mother, at + 22, () -> tell(player, mother, "door.1"));
		later(player, mother, at + 50, () -> mother.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true));
		later(player, mother, at + 64, () -> tell(player, mother, "door.2"));
		// they step out, and she steps back into the doorway
		int out = at + DOOR_TICKS;
		later(player, mother, out, () -> {
			ZFighterOpenings.place(player, outside, yawOut);
			stand(mother, doorway, yawOut);
		});
		later(player, mother, total, () -> {
			if (mother instanceof Mob mob) {
				mob.setNoAi(false);
			}
		});
	}

	/** The farewell where they stand (no bed or door near): her words and the compass, the camera beside the two of them. */
	private static void here(ServerPlayer player, Story s, LivingEntity mother) {
		double eyes = player.getDimensions(Pose.STANDING).eyeHeight();
		Vec3 you = player.position(), her = mother.position();
		Vec3 mid = you.add(her).scale(0.5);
		Vec3 across = her.subtract(you).horizontal().normalize();
		Vec3 side = new Vec3(-across.z, 0.0, across.x);
		Vec3 cam = mid.add(side.scale(3.2)).add(0.0, eyes, 0.0);
		List<ZFighterOpenings.Cut> cuts = List.of(ZFighterOpenings.cut(cam, cam.add(side.scale(-0.6)), mid.add(0.0, eyes - 0.1, 0.0), DOOR_TICKS));
		int total = ZFighterOpenings.play(player, cuts, BACK_TICKS, ZFighterOpenings.yaw(you, her), 4.0F);
		if (total == 0) {
			give(player, s, mother);
			return;
		}
		stand(mother, her, ZFighterOpenings.yaw(her, you));
		later(player, mother, 14, () -> give(player, s, mother));
		later(player, mother, 22, () -> tell(player, mother, "door.1"));
		later(player, mother, 50, () -> mother.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true));
		later(player, mother, 64, () -> tell(player, mother, "door.2"));
		later(player, mother, total, () -> {
			if (mother instanceof Mob mob) {
				mob.setNoAi(false);
			}
		});
	}

	/** She hands them the compass to the gate. */
	private static void give(ServerPlayer player, Story s, LivingEntity mother) {
		mother.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		ZFighterSagas.give(player, compass(s));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.1F);
	}

	/** One of the beds near {@code at} with a floor to stand on beside it, the nearest; null if none is in loaded land. */
	private static @Nullable Bedside bedside(ServerLevel level, BlockPos at) {
		Bedside best = null;
		double bestD = Double.MAX_VALUE;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int x = at.getX() - BED_REACH; x <= at.getX() + BED_REACH; x++) {
			for (int z = at.getZ() - BED_REACH; z <= at.getZ() + BED_REACH; z++) {
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				for (int y = at.getY() - BED_HEIGHT; y <= at.getY() + BED_HEIGHT; y++) {
					p.set(x, y, z);
					BlockState state = level.getBlockState(p);
					if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.PART) != BedPart.FOOT) {
						continue;
					}
					double d = p.distSqr(at);
					if (d >= bestD) {
						continue;
					}
					for (Direction dir : Direction.Plane.HORIZONTAL) {
						BlockPos side = p.relative(dir);
						if (clear(level, side)) {
							best = new Bedside(side.immutable(), p.relative(state.getValue(BedBlock.FACING)).immutable());
							bestD = d;
							break;
						}
					}
				}
			}
		}
		return best;
	}

	/** The door nearest the bed at {@code head}, with floor to stand on both sides; null if none. */
	private static @Nullable Door door(ServerLevel level, BlockPos head) {
		Door best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(head.offset(-DOOR_REACH, -2, -DOOR_REACH), head.offset(DOOR_REACH, 2, DOOR_REACH))) {
			BlockState state = level.getBlockState(p);
			if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) {
				continue;
			}
			double d = p.distSqr(head);
			if (d >= bestD) {
				continue;
			}
			Direction facing = state.getValue(DoorBlock.FACING);
			BlockPos a = p.relative(facing), b = p.relative(facing.getOpposite());
			if (!clear(level, a) || !clear(level, b)) {
				continue;
			}
			// (outside is the side under the open sky, else the side further from the bed)
			boolean aOut = level.canSeeSky(a.above()) != level.canSeeSky(b.above()) ? level.canSeeSky(a.above()) : a.distSqr(head) > b.distSqr(head);
			best = aOut ? new Door(p.immutable(), b.immutable(), a.immutable(), facing) : new Door(p.immutable(), a.immutable(), b.immutable(), facing.getOpposite());
			bestD = d;
		}
		return best;
	}

	/** Two clear blocks over a firm floor at {@code at}. */
	private static boolean clear(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP);
	}

	private static void open(ServerLevel level, BlockPos door, boolean open) {
		BlockState state = level.getBlockState(door);
		if (state.getBlock() instanceof DoorBlock block && state.getValue(DoorBlock.OPEN) != open) {
			block.setOpen(null, level, state, door, open);
		}
	}

	private static void walk(LivingEntity who, Vec3 to, double speed) {
		if (who instanceof Mob mob) {
			mob.setNoAi(false);
			mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
		}
	}

	/** {@code who} stands still at {@code at} facing {@code yaw} (to talk: Andy's speaker stops to talk). */
	private static void stand(LivingEntity who, Vec3 at, float yaw) {
		if (who instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setNoAi(true);
		}
		who.teleportTo(at.x, at.y, at.z);
		who.setYRot(yaw);
		who.setYHeadRot(yaw);
		who.setYBodyRot(yaw);
	}

	private static void later(ServerPlayer player, LivingEntity mother, int ticks, Runnable run) {
		ZFighterSagaBeats.later(Math.max(1, ticks), () -> {
			if (!player.isRemoved() && mother.isAlive()) {
				run.run();
			}
		});
	}

	private static void tell(ServerPlayer player, LivingEntity mother, String key) {
		ZFighterTales.tell(player, mother, Component.translatable(L + key));
	}

	// ---------------------------------------------------------------- after: home again, and her letters

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 7) {
			return;
		}
		long now = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Story s = player.getAttached(STORY);
			if (s == null || s.mother.isEmpty() || !player.isAlive()) {
				continue;
			}
			unfold(player);
			boolean changed = false;
			if (!s.gone && LOST.contains(s.mother.get())) {
				s.gone = true;
				changed = true;
			}
			if (player.level().dimension() == ZFighterSites.VERDANT_WORLD) {
				changed |= home(player, s);
			} else if (s.greeted) {
				s.greeted = false;
				changed = true;
			}
			if (player.level().dimension() == Level.OVERWORLD) {
				if (s.stage == RAISED) {
					// (first out into the world: what they've done counts from here)
					s.stage = AWAY;
					s.next = now + FIRST_LETTER;
					s.sagas = sagas(player);
					s.forms = ZFighterTraining.formsOpen(player);
					s.freed = freed(player);
					s.told = s.wins;
					changed = true;
				} else if (s.gone) {
					if (!s.mourned) {
						mourning(player, s);
						s.mourned = true;
						changed = true;
					}
				} else if (s.next >= 0 && now >= s.next) {
					letter(player, s);
					s.next = now + LETTER_MIN + player.getRandom().nextInt((int)(LETTER_MAX - LETTER_MIN + 1));
					changed = true;
				}
			}
			if (changed) {
				player.setAttached(STORY, s);
			}
		}
	}

	/** Back in the Verdant World: she greets them as her child, once a visit, and her next letter waits a little. */
	private static boolean home(ServerPlayer player, Story s) {
		if (s.greeted || s.stage != AWAY || s.gone || !(player.level().getEntity(s.mother.get()) instanceof LivingEntity mother) || !mother.isAlive()
			|| player.distanceToSqr(mother) > GREET_NEAR * GREET_NEAR || !player.hasLineOfSight(mother)) {
			return false;
		}
		s.greeted = true;
		if (s.next >= 0) {
			s.next += VISIT_PUSH;
		}
		if (mother instanceof Mob mob) {
			mob.getLookControl().setLookAt(player);
		}
		ZFighterTales.tell(player, mother, Component.translatable(L + "home." + (1 + player.getRandom().nextInt(HOME_LINES)), who(player)));
		return true;
	}

	/** Her next letter: news, what they've done, an answer to theirs, her asking after them; now and then a gift. */
	private static void letter(ServerPlayer player, Story s) {
		RandomSource random = player.getRandom();
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable(L + "letter.dear", who(player)));
		if (!s.reply.isEmpty()) {
			lines.add(Component.translatable(L + "letter.you_wrote", s.reply));
			lines.add(Component.translatable(L + "letter.answer." + (1 + random.nextInt(ANSWERS))));
			s.reply = "";
		}
		lines.add(Component.translatable(L + "letter.news." + (1 + random.nextInt(NEWS))));
		// what they've done since she last wrote
		int sagas = sagas(player), forms = ZFighterTraining.formsOpen(player), freed = freed(player);
		boolean any = false;
		if (sagas > s.sagas) {
			lines.add(Component.translatable(L + "letter.deed.saga"));
			any = true;
		}
		if (forms > s.forms) {
			lines.add(Component.translatable(L + "letter.deed.form"));
			any = true;
		}
		if (freed > s.freed) {
			lines.add(Component.translatable(L + "letter.deed.world"));
			any = true;
		}
		if (s.wins > s.told) {
			lines.add(Component.translatable(L + "letter.deed.tourney"));
			any = true;
		}
		if (!any && s.letters > 0) {
			lines.add(Component.translatable(L + "letter.deed.none"));
		}
		s.sagas = sagas;
		s.forms = forms;
		s.freed = freed;
		s.told = s.wins;
		lines.add(Component.translatable(L + "letter.ask." + (1 + random.nextInt(ASKS))));
		CompoundTag extra = new CompoundTag();
		if (random.nextInt(GIFT_ONE_IN) == 0) {
			String gift = random.nextBoolean() ? "limphium" : "gravilite";
			extra.putString(GIFT_KEY, gift);
			lines.add(Component.translatable(L + "letter.gift." + gift));
		}
		lines.add(Component.translatable(L + "letter.sign", s.name));
		s.letters++;
		post(player, Component.literal(s.name), lines, extra);
	}

	/** The village's letter that she has died. */
	private static void mourning(ServerPlayer player, Story s) {
		List<Component> lines = List.of(Component.translatable(L + "letter.dear", who(player)), Component.translatable(L + "lost.1", s.name),
			Component.translatable(L + "lost.2"), Component.translatable(L + "lost.sign"));
		post(player, Component.translatable(L + "lost.from"), lines, new CompoundTag());
	}

	private static void post(ServerPlayer player, Component from, List<Component> lines, CompoundTag extra) {
		KingdomsCompat.call("Post", "letter", new Class<?>[] {ServerPlayer.class, Component.class, List.class, CompoundTag.class}, null, player, from,
			lines, extra);
	}

	/** A letter of hers just come into their pack lets its gift fall out. */
	private static void unfold(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			CustomData data = stack.get(DataComponents.CUSTOM_DATA);
			if (data == null || !data.copyTag().contains(GIFT_KEY)) {
				continue;
			}
			CompoundTag tag = data.copyTag();
			String gift = tag.getStringOr(GIFT_KEY, "");
			tag.remove(GIFT_KEY);
			if (tag.isEmpty()) {
				stack.remove(DataComponents.CUSTOM_DATA);
			} else {
				stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
			}
			ItemStack folded = "gravilite".equals(gift) ? new ItemStack(Eden.GRAVILITE_SHARDS.asItem()) : new ItemStack(Eden.DRIED_LIMPHIUM_LEAF, LEAVES);
			ZFighterSagas.give(player, folded);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7F, 1.2F);
			return;
		}
	}

	private static int sagas(ServerPlayer player) {
		return Integer.bitCount(ZFighterSagas.of(player).done());
	}

	private static int freed(ServerPlayer player) {
		return Integer.bitCount(ZFighterSpaceMissions.of(player).freed());
	}

	/** What {@code player} goes by (their character name, with Kingdoms). */
	static Component who(ServerPlayer player) {
		Object name = KingdomsCompat.call("CharacterNames", "character", new Class<?>[] {ServerPlayer.class}, null, player);
		return name instanceof String n && !n.isBlank() ? Component.literal(n) : com.jaymospowers.core.Names.of(player);
	}

	// ---------------------------------------------------------------- writing back (q18), and tournaments won

	/**
	 * (Called by Jaymo's Kingdoms, PowersCompat.letterOut) {@code sender} sends a sealed letter to {@code to} saying
	 * {@code words}: taken if it's for their foster mother (she answers a line of it in her next letter, which comes soon).
	 */
	public static boolean written(ServerPlayer sender, String to, String words) {
		Story s = sender.getAttached(STORY);
		if (s == null || s.gone || s.name.isEmpty() || !plain(to).equals(plain(s.name))) {
			return false;
		}
		s.reply = quote(words);
		long soon = sender.level().getServer().overworld().getGameTime() + REPLY_SOON;
		if (s.stage == AWAY && (s.next < 0 || s.next > soon)) {
			s.next = soon;
		}
		sender.setAttached(STORY, s);
		return true;
	}

	/** (From {@link ZFighterTournaments}) {@code player} has won a tournament: she'll hear of it. */
	static void won(ServerPlayer player) {
		Story s = player.getAttached(STORY);
		if (s != null) {
			s.wins++;
			player.setAttached(STORY, s);
		}
	}

	/** The first sentence of {@code words}, cut short at a word if long. */
	static String quote(String words) {
		String line = words.strip();
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if ((c == '.' || c == '!' || c == '?') && i > 0) {
				line = line.substring(0, i + 1);
				break;
			}
		}
		if (line.length() > QUOTE_MOST) {
			int cut = line.lastIndexOf(' ', QUOTE_MOST);
			line = line.substring(0, cut > 0 ? cut : QUOTE_MOST) + "...";
		}
		return line;
	}

	private static String plain(String s) {
		return s.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	/** Whether {@code e} is a Verdant-born fighter's foster mother (anyone's). */
	public static boolean mother(Entity e) {
		return e.entityTags().contains(MOTHER_TAG);
	}
}
