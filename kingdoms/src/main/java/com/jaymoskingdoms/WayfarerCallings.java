package com.jaymoskingdoms;

import com.jaymoskingdoms.films.LoreFilms;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The six callings Andy added for the wayfarers in patch 8 (docs/TravellerNPCs-Plan.md, pick r1: "each with its help"). Each
 * helps only their host, while they live with them ({@link Wayfarers#STAYING}).
 * <ul>
 * <li><b>The Musician</b>: plays at their host's music hall in their free hours (they go there before anywhere else), and
 * while they play the hall's real song sounds for everyone near ({@link #playing}, the client's {@code PlaceMusic}): the
 * hall's own song if it was given one, else the one they pick for the day out of the Medieval Music pack's
 * ({@link Landmarks#SONGS}).</li>
 * <li><b>The Cook</b>: once a day, in their working hours, goes home and cooks what's in the house's chests and barrels
 * (round their bed, {@link #HOUSE}): raw meat and fish cooked, wheat baked into bread, a stew or soup where there's a bowl and
 * what it takes; with nothing in the house to eat, they bring in bread of their own, a loaf for each who lives there.</li>
 * <li><b>The Gardener</b>: in their working hours, tends the crops and flowers round their host's Home landmark and gardens
 * ({@link #TEND_REACH}): picks what's ripe and plants it again (the harvest goes in a chest by the place, else on the
 * ground), brings on what's still growing, and sets new flowers beside the ones there.</li>
 * <li><b>The Mender</b>: "Could you mend this?": every piece you wear and hold made whole, once a day; never in a fight
 * (Andy's armour rule: no repairs on the battlefield).</li>
 * <li><b>The Storyteller</b>: "Tell me a tale": the first time, the old war as a film (as an elder mage tells it:
 * {@link LoreFilms#told}); after that a tale the folk tell, one a day, a new one each time while there are new ones. The
 * tales are hearsay, never the answer (the lore's rule: nothing explains the old war).</li>
 * <li><b>The Hunter</b>: goes out after wild game once a day in their working hours and brings it home (a camp hunter's
 * outing, {@link Hunters#send}: the carcass to the house, or the meat into its chests); "Take me hunting?" sets them out
 * after the nearest game to you then and there, once a day.</li>
 * </ul>
 */
public final class WayfarerCallings {
	// ===== the knobs ================================================================================================
	/** How far round the Home landmark and each garden the Gardener tends (blocks), how often they look for work (ticks). */
	static final int TEND_REACH = 20, TEND_RISE = 4;
	static final long TEND_LOOK = 200L;
	/** The chance one visit brings a growing crop on a stage; at most this many flowers within 3 blocks of a new one. */
	static final float GROW_CHANCE = 0.5F;
	static final int FLOWERS_MOST = 6;
	/** How near the work they must be to do it (blocks). */
	static final double REACH = 2.5;
	/** How far round the bed the house's chests are (blocks), and round a garden its chest. */
	static final int HOUSE = 6, BY_GARDEN = 8;
	/** The most the Cook cooks in a day: things over the fire, loaves, and stews. */
	static final int COOK_MOST = 16, BREAD_MOST = 4, STEWS_MOST = 2;
	/** Between two of each for one player (ticks). */
	static final long MEND_EVERY = 24000L, TALE_EVERY = 24000L, HUNT_EVERY = 24000L;
	/** The folk tales ({@code wayfarer.jaymoskingdoms.tale.<tale>.<n>}), the lines each, and between two lines (ticks). */
	static final List<String> TALES = List.of("keep", "lights", "green_stone", "council", "sleepers", "song_stone", "pilgrim", "orc_host");
	static final int TALE_LINES = 4;
	static final long TALE_GAP = 80L;
	/** How long a tune is heard after the Musician last played a beat (ticks). */
	static final long PLAY_HEARD = 60L;
	/** One check in this many, the Gardener or the Musician says a word at their work. */
	static final int WORD_ODDS = 8;
	// ================================================================================================================

	/** The tale that is the film ({@link LoreFilms#LONG_DEFENCE}), first of all. */
	static final String FILM = "film";

	/** The day (game day) each Cook last cooked, and each Hunter last went out. On the wayfarer. */
	static final AttachmentType<Long> COOKED = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_cooked"),
		builder -> builder.persistent(Codec.LONG));
	static final AttachmentType<Long> HUNTED = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_hunted"),
		builder -> builder.persistent(Codec.LONG));
	/** The tales a player has been told ({@link #FILM}, then {@link #TALES}). Saved, kept through death. */
	static final AttachmentType<List<String>> TOLD = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_tales"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** What raw thing the Cook cooks into what. */
	static final Map<Item, Item> FIRE = Map.of(Items.BEEF, Items.COOKED_BEEF, Items.PORKCHOP, Items.COOKED_PORKCHOP, Items.CHICKEN,
		Items.COOKED_CHICKEN, Items.MUTTON, Items.COOKED_MUTTON, Items.RABBIT, Items.COOKED_RABBIT, Items.COD, Items.COOKED_COD, Items.SALMON,
		Items.COOKED_SALMON, Items.POTATO, Items.BAKED_POTATO, Items.KELP, Items.DRIED_KELP);

	private record Played(BlockPos post, String song, long at) {
	}

	private static final class Tend {
		@Nullable BlockPos target;
		long lookAt;
	}

	private static final class Telling {
		final UUID player, teller;
		final String tale;
		int line;
		long next;

		Telling(UUID player, UUID teller, String tale, long next) {
			this.player = player;
			this.teller = teller;
			this.tale = tale;
			this.next = next;
		}
	}

	private static final Map<UUID, Played> PLAYING = new HashMap<>();
	private static final Map<UUID, Tend> TENDING = new HashMap<>();
	private static final List<Telling> TELLING = new ArrayList<>();

	private WayfarerCallings() {
	}

	/** (loads the attachments) */
	static void init() {
	}

	static void clear() {
		PLAYING.clear();
		TENDING.clear();
		TELLING.clear();
	}

	// ---- their working hours (from Wayfarers' days) -------------------------------------------------------------------

	/**
	 * (each second, for a wayfarer who lives with their host) The work of their calling, in their working hours: the Cook's
	 * meals, the Gardener's tending, the Hunter's day out. True while it keeps them (their days leave them be).
	 */
	static boolean work(ServerLevel level, Wayfarers.Wayfarer w, Wayfarers.Stay s, Villager v, long now, long t) {
		if ("hunter".equals(w.calling()) && Hunters.busy(v)) {
			// (out after game: the hunt runs on whatever the hour)
			return true;
		}
		if (Routines.freeOf(v, t) || !level.isBrightOutside() || HearthDays.busy(v) || Downed.isDowned(v)
			|| WayfarerFeasts.keeping(level) != null) {
			TENDING.remove(v.getUUID());
			return false;
		}
		return switch (w.calling()) {
			case "cook" -> cook(level, w, s, v, now);
			case "gardener" -> tend(level, s, v, now);
			case "hunter" -> goHunting(level, s, v, now);
			default -> false;
		};
	}

	/** Where {@code v} lives (their bed), else their host's Home landmark. */
	private static BlockPos house(Villager v, Wayfarers.Stay s) {
		return McaCompat.home(v).map(GlobalPos::pos).orElse(s.home());
	}

	private static long day(ServerLevel level) {
		return Deeds.today(level.getServer());
	}

	// ---- the Musician ---------------------------------------------------------------------------------------------------

	/** (from {@link Wayfarers}' outings) {@code v}, a Musician, plays a beat at {@code hall}: its song is heard round it. */
	static void played(ServerLevel level, Villager v, Landmarks.Mark hall, long now) {
		String song = hall.song().isEmpty() ? Landmarks.SONGS.get(Math.floorMod(day(level) * 31L + v.getUUID().hashCode(), Landmarks.SONGS.size()))
			: hall.song();
		PLAYING.put(v.getUUID(), new Played(hall.pos(), song, now));
		if (level.getRandom().nextInt(WORD_ODDS * 15) == 0 && level.getNearestPlayer(v, Wayfarers.SPEECH_RANGE) != null) {
			Speech.say(level, v, Component.translatable(Wayfarers.helpKey(v, "music") + "." + level.getRandom().nextInt(WayfarerHelp.LINES)),
				Speech.WHITE, Wayfarers.SPEECH_RANGE);
		}
	}

	/** The song a Musician is playing within earshot of {@code pos} just now ({@link Landmarks#SONG_RADIUS}), or "". */
	static String playing(ServerLevel level, BlockPos pos) {
		long now = level.getGameTime();
		for (Iterator<Played> it = PLAYING.values().iterator(); it.hasNext();) {
			Played p = it.next();
			if (now - p.at() > PLAY_HEARD) {
				it.remove();
			} else if (p.post().closerThan(pos, Landmarks.SONG_RADIUS)) {
				return p.song();
			}
		}
		return "";
	}

	/** Whether {@code w} is a Musician (they play the hall's real song, so the lute's own notes are left off: WayfarerDays). */
	static boolean musician(Villager v) {
		Wayfarers.Wayfarer w = Wayfarers.cast(v);
		return w != null && "musician".equals(w.calling());
	}

	// ---- the Cook ---------------------------------------------------------------------------------------------------------

	/** Once a day: home to the house, and the cooking done there. True while on the way. */
	private static boolean cook(ServerLevel level, Wayfarers.Wayfarer w, Wayfarers.Stay s, Villager v, long now) {
		long today = day(level);
		if (v.getAttachedOrElse(COOKED, -1L) == today) {
			return false;
		}
		BlockPos bed = house(v, s);
		if (!v.blockPosition().closerThan(bed, HOUSE)) {
			if (v.getNavigation().isDone()) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, Construction.standable(level, bed, 2), 0.5F, 1);
			}
			return true;
		}
		v.setAttached(COOKED, today);
		List<Container> larder = containers(level, bed, HOUSE);
		if (larder.isEmpty()) {
			return false;
		}
		int made = 0;
		// over the fire: raw meat, fish and potatoes
		for (Container box : larder) {
			for (int i = 0; i < box.getContainerSize() && made < COOK_MOST; i++) {
				ItemStack in = box.getItem(i);
				Item done = FIRE.get(in.getItem());
				if (done == null) {
					continue;
				}
				int n = Math.min(in.getCount(), COOK_MOST - made);
				in.shrink(n);
				box.setChanged();
				made += n;
				spill(level, bed, put(larder, new ItemStack(done, n)));
			}
		}
		// bread from the wheat
		int loaves = Math.min(count(larder, Items.WHEAT) / 3, BREAD_MOST);
		if (loaves > 0) {
			take(larder, Items.WHEAT, loaves * 3);
			spill(level, bed, put(larder, new ItemStack(Items.BREAD, loaves)));
			made += loaves;
		}
		// a stew or a soup where there's a bowl and what it takes
		for (int n = 0; n < STEWS_MOST && count(larder, Items.BOWL) > 0; n++) {
			Item stew = null;
			if (count(larder, Items.COOKED_RABBIT) > 0 && count(larder, Items.CARROT) > 0 && count(larder, Items.BAKED_POTATO) > 0
				&& (count(larder, Items.BROWN_MUSHROOM) > 0 || count(larder, Items.RED_MUSHROOM) > 0)) {
				take(larder, Items.COOKED_RABBIT, 1);
				take(larder, Items.CARROT, 1);
				take(larder, Items.BAKED_POTATO, 1);
				take(larder, count(larder, Items.BROWN_MUSHROOM) > 0 ? Items.BROWN_MUSHROOM : Items.RED_MUSHROOM, 1);
				stew = Items.RABBIT_STEW;
			} else if (count(larder, Items.BROWN_MUSHROOM) > 0 && count(larder, Items.RED_MUSHROOM) > 0) {
				take(larder, Items.BROWN_MUSHROOM, 1);
				take(larder, Items.RED_MUSHROOM, 1);
				stew = Items.MUSHROOM_STEW;
			} else if (count(larder, Items.BEETROOT) >= 6) {
				take(larder, Items.BEETROOT, 6);
				stew = Items.BEETROOT_SOUP;
			}
			if (stew == null) {
				break;
			}
			take(larder, Items.BOWL, 1);
			spill(level, bed, put(larder, new ItemStack(stew)));
			made++;
		}
		String moment = "cook.done";
		if (made == 0 && !anyFood(larder)) {
			// nothing in the house to eat: bread of their own, a loaf for each who lives there
			int folk = 1;
			for (Map.Entry<String, Wayfarers.Stay> e : Wayfarers.stays(level).entrySet()) {
				Wayfarers.Stay o = e.getValue();
				if (!e.getKey().equals(w.id()) && o.state() == Wayfarers.STAYING && o.host().equals(s.host()) && o.home().equals(s.home())) {
					folk++;
				}
			}
			spill(level, bed, put(larder, new ItemStack(Items.BREAD, Math.min(folk, BREAD_MOST))));
			moment = "cook.own";
			made = 1;
		}
		if (made > 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, v.getX(), v.getY() + 1.2, v.getZ(), 3, 0.3, 0.2, 0.3, 0.01);
			level.playSound(null, v.blockPosition(), SoundEvents.CAMPFIRE_CRACKLE, SoundSource.NEUTRAL, 0.8F, 1.0F);
			if (level.getNearestPlayer(v, Wayfarers.SPEECH_RANGE) != null) {
				Speech.say(level, v, Component.translatable(Wayfarers.helpKey(v, moment) + "." + level.getRandom().nextInt(WayfarerHelp.LINES)),
					Speech.WHITE, Wayfarers.SPEECH_RANGE);
			}
		}
		return false;
	}

	/** The chests and barrels within {@code reach} of {@code at}. */
	private static List<Container> containers(ServerLevel level, BlockPos at, int reach) {
		List<Container> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 3, reach))) {
			BlockEntity be = level.getBlockEntity(p);
			if (be instanceof Container c) {
				out.add(c);
			}
		}
		return out;
	}

	private static int count(List<Container> boxes, Item item) {
		int n = 0;
		for (Container box : boxes) {
			for (int i = 0; i < box.getContainerSize(); i++) {
				if (box.getItem(i).is(item)) {
					n += box.getItem(i).getCount();
				}
			}
		}
		return n;
	}

	private static boolean anyFood(List<Container> boxes) {
		for (Container box : boxes) {
			for (int i = 0; i < box.getContainerSize(); i++) {
				if (box.getItem(i).has(net.minecraft.core.component.DataComponents.FOOD)) {
					return true;
				}
			}
		}
		return false;
	}

	private static void take(List<Container> boxes, Item item, int n) {
		for (Container box : boxes) {
			for (int i = 0; i < box.getContainerSize() && n > 0; i++) {
				ItemStack in = box.getItem(i);
				if (in.is(item)) {
					int k = Math.min(n, in.getCount());
					in.shrink(k);
					n -= k;
					box.setChanged();
				}
			}
		}
	}

	/** {@code stack} into the chests (onto stacks of its kind first, then an empty slot); what didn't fit. */
	private static ItemStack put(List<Container> boxes, ItemStack stack) {
		for (Container box : boxes) {
			for (int i = 0; i < box.getContainerSize() && !stack.isEmpty(); i++) {
				ItemStack in = box.getItem(i);
				if (!in.isEmpty() && ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) {
					int k = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
					in.grow(k);
					stack.shrink(k);
					box.setChanged();
				}
			}
		}
		for (Container box : boxes) {
			for (int i = 0; i < box.getContainerSize() && !stack.isEmpty(); i++) {
				if (box.getItem(i).isEmpty() && box.canPlaceItem(i, stack)) {
					box.setItem(i, stack.split(stack.getCount()));
					box.setChanged();
				}
			}
		}
		return stack;
	}

	/** What didn't fit, set down at {@code at}. */
	private static void spill(ServerLevel level, BlockPos at, ItemStack left) {
		if (!left.isEmpty()) {
			Block.popResource(level, at.above(), left);
		}
	}

	// ---- the Gardener -----------------------------------------------------------------------------------------------------

	/** Working hours: to the next crop or flower round the Home landmark and gardens, and its tending. True while at it. */
	private static boolean tend(ServerLevel level, Wayfarers.Stay s, Villager v, long now) {
		Tend t = TENDING.computeIfAbsent(v.getUUID(), k -> new Tend());
		if (t.target != null && !tendable(level, t.target)) {
			t.target = null;
		}
		if (t.target == null) {
			if (now < t.lookAt) {
				return false;
			}
			t.lookAt = now + TEND_LOOK;
			t.target = pick(level, s, v);
			if (t.target == null) {
				return false;
			}
		}
		BlockPos at = t.target;
		if (!v.position().closerThan(Vec3.atCenterOf(at), REACH)) {
			if (v.getNavigation().isDone()) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, at, 0.5F, 1);
			}
			return true;
		}
		v.getNavigation().stop();
		v.getLookControl().setLookAt(Vec3.atCenterOf(at));
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		see(level, s, v, at);
		t.target = null;
		t.lookAt = now + 40L;
		if (level.getRandom().nextInt(WORD_ODDS) == 0 && level.getNearestPlayer(v, Wayfarers.SPEECH_RANGE) != null) {
			Speech.say(level, v, Component.translatable(Wayfarers.helpKey(v, "garden") + "." + level.getRandom().nextInt(WayfarerHelp.LINES)),
				Speech.WHITE, Wayfarers.SPEECH_RANGE);
		}
		return true;
	}

	/** Where the Gardener works: round the host's Home landmark, and their gardens near it. */
	private static List<BlockPos> grounds(ServerLevel level, Wayfarers.Stay s) {
		List<BlockPos> out = new ArrayList<>();
		out.add(s.home());
		UUID host = Wayfarers.hostId(s);
		if (host != null) {
			for (Landmarks.Mark m : Landmarks.owned(level, host, s.home(), Wayfarers.LIFE_RANGE, Landmarks.Kind.GARDEN)) {
				out.add(m.pos());
			}
		}
		return out;
	}

	private static boolean tendable(ServerLevel level, BlockPos p) {
		BlockState state = level.getBlockState(p);
		return state.getBlock() instanceof CropBlock || state.is(BlockTags.SMALL_FLOWERS);
	}

	/** The next thing to see to: the nearest ripe crop, else a growing one, else a flower to set another beside. */
	private static @Nullable BlockPos pick(ServerLevel level, Wayfarers.Stay s, Villager v) {
		BlockPos ripe = null;
		double ripeD = Double.MAX_VALUE;
		List<BlockPos> growing = new ArrayList<>(), flowers = new ArrayList<>();
		for (BlockPos c : grounds(level, s)) {
			for (BlockPos p : BlockPos.betweenClosed(c.offset(-TEND_REACH, -TEND_RISE, -TEND_REACH), c.offset(TEND_REACH, TEND_RISE, TEND_REACH))) {
				if (!Loaded.made(level, p)) {
					continue;
				}
				BlockState state = level.getBlockState(p);
				if (state.getBlock() instanceof CropBlock crop) {
					if (crop.isMaxAge(state)) {
						double d = p.distSqr(v.blockPosition());
						if (d < ripeD) {
							ripeD = d;
							ripe = p.immutable();
						}
					} else {
						growing.add(p.immutable());
					}
				} else if (state.is(BlockTags.SMALL_FLOWERS)) {
					flowers.add(p.immutable());
				}
			}
		}
		RandomSource random = level.getRandom();
		if (ripe != null) {
			return ripe;
		}
		if (!growing.isEmpty()) {
			return growing.get(random.nextInt(growing.size()));
		}
		return flowers.isEmpty() ? null : flowers.get(random.nextInt(flowers.size()));
	}

	/** Seeing to {@code p}: a ripe crop picked and planted again, a growing one brought on, a new flower beside a flower. */
	private static void see(ServerLevel level, Wayfarers.Stay s, Villager v, BlockPos p) {
		BlockState state = level.getBlockState(p);
		RandomSource random = level.getRandom();
		if (state.getBlock() instanceof CropBlock crop) {
			if (crop.isMaxAge(state)) {
				List<ItemStack> drops = new ArrayList<>(Block.getDrops(state, level, p, null));
				// (one seed back in the ground)
				Item seed = crop.asItem();
				for (ItemStack d : drops) {
					if (d.is(seed)) {
						d.shrink(1);
						break;
					}
				}
				level.setBlock(p, crop.getStateForAge(0), Block.UPDATE_ALL);
				level.playSound(null, p, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8F, 1.0F);
				BlockPos by = nearest(grounds(level, s), p);
				List<Container> chests = containers(level, by, BY_GARDEN);
				for (ItemStack d : drops) {
					if (!d.isEmpty()) {
						spill(level, p, chests.isEmpty() ? d : put(chests, d));
					}
				}
			} else if (random.nextFloat() < GROW_CHANCE) {
				level.setBlock(p, crop.getStateForAge(crop.getAge(state) + 1), Block.UPDATE_CLIENTS);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 4, 0.3, 0.2, 0.3, 0.0);
			}
			return;
		}
		if (!state.is(BlockTags.SMALL_FLOWERS)) {
			return;
		}
		int near = 0;
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -1, -3), p.offset(3, 1, 3))) {
			if (level.getBlockState(q).is(BlockTags.SMALL_FLOWERS)) {
				near++;
			}
		}
		if (near >= FLOWERS_MOST) {
			return;
		}
		for (int tries = 0; tries < 6; tries++) {
			BlockPos q = p.offset(random.nextInt(5) - 2, random.nextInt(3) - 1, random.nextInt(5) - 2);
			BlockState flower = state.getBlock().defaultBlockState();
			if (level.getBlockState(q).isAir() && flower.canSurvive(level, q)) {
				level.setBlock(q, flower, Block.UPDATE_ALL);
				level.playSound(null, q, flower.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 1.0F);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5, 4, 0.3, 0.2, 0.3, 0.0);
				return;
			}
		}
	}

	private static BlockPos nearest(List<BlockPos> of, BlockPos to) {
		BlockPos best = of.getFirst();
		for (BlockPos p : of) {
			if (p.distSqr(to) < best.distSqr(to)) {
				best = p;
			}
		}
		return best;
	}

	// ---- the Hunter -------------------------------------------------------------------------------------------------------

	/** Once a day in working hours: out after the nearest wild game round the home, and back with it to the house. */
	private static boolean goHunting(ServerLevel level, Wayfarers.Stay s, Villager v, long now) {
		long today = day(level);
		if (v.getAttachedOrElse(HUNTED, -1L) == today) {
			return false;
		}
		if (!Hunters.send(level, "w:" + v.getUUID(), s.home(), house(v, s), v, now)) {
			return false;
		}
		v.setAttached(HUNTED, today);
		if (level.getNearestPlayer(v, Wayfarers.SPEECH_RANGE) != null) {
			Speech.say(level, v, Component.translatable(Wayfarers.helpKey(v, "hunt.out") + "." + level.getRandom().nextInt(WayfarerHelp.LINES)),
				Speech.WHITE, Wayfarers.SPEECH_RANGE);
		}
		return true;
	}

	/** "Take me hunting?": they set out after the nearest game to {@code player} now, and bring it home after. Once a day. */
	static void hunt(ServerLevel level, ServerPlayer player, Villager hunter, Wayfarers.Wayfarer w) {
		if (Hunters.busy(hunter)) {
			WayfarerHelp.line(level, hunter, player, "hunt.busy");
			return;
		}
		if (WayfarerHelp.tooSoon(level, player, WayfarerHelp.Help.HUNT, HUNT_EVERY)) {
			WayfarerHelp.line(level, hunter, player, "hunt.later");
			return;
		}
		Wayfarers.Stay s = Wayfarers.stays(level).get(w.id());
		BlockPos drop = s == null ? player.blockPosition() : house(hunter, s);
		if (!Hunters.send(level, "wp:" + player.getUUID(), player.blockPosition(), drop, hunter, level.getGameTime())) {
			// no game near enough: the day isn't spent
			WayfarerHelp.ungiven(player, WayfarerHelp.Help.HUNT);
			WayfarerHelp.line(level, hunter, player, "hunt.none");
			return;
		}
		WayfarerHelp.line(level, hunter, player, "hunt.go");
	}

	// ---- the Mender -------------------------------------------------------------------------------------------------------

	/** "Could you mend this?": all you wear and hold made whole, once a day, never in a fight. */
	static void mend(ServerLevel level, ServerPlayer player, Villager mender) {
		if (PowersCompat.inCombat(player)) {
			WayfarerHelp.line(level, mender, player, "mend.fight");
			return;
		}
		List<ItemStack> worn = new ArrayList<>();
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
			EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isDamageableItem() && stack.isDamaged()) {
				worn.add(stack);
			}
		}
		if (worn.isEmpty()) {
			WayfarerHelp.line(level, mender, player, "mend.none");
			return;
		}
		if (WayfarerHelp.tooSoon(level, player, WayfarerHelp.Help.MEND, MEND_EVERY)) {
			WayfarerHelp.line(level, mender, player, "mend.later");
			return;
		}
		for (ItemStack stack : worn) {
			stack.setDamageValue(0);
		}
		mender.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.NEUTRAL, 0.7F, 1.1F);
		level.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.4, 0.5, 0.4, 0.05);
		WayfarerHelp.line(level, mender, player, "mend.done");
	}

	// ---- the Storyteller --------------------------------------------------------------------------------------------------

	/** "Tell me a tale": the old war as a film the first time, then a folk tale, one a day, the new ones first. */
	static void tale(ServerLevel level, ServerPlayer player, Villager teller) {
		for (Telling t : TELLING) {
			if (t.player.equals(player.getUUID())) {
				// (still telling one)
				return;
			}
		}
		if (WayfarerHelp.tooSoon(level, player, WayfarerHelp.Help.TALE, TALE_EVERY)) {
			WayfarerHelp.line(level, teller, player, "tale.later");
			return;
		}
		List<String> told = new ArrayList<>(player.getAttachedOrElse(TOLD, List.of()));
		long now = level.getGameTime();
		String tale;
		if (!told.contains(FILM) && LoreFilms.canPlay(player)) {
			tale = FILM;
			WayfarerHelp.line(level, teller, player, "tale.film");
		} else {
			List<String> fresh = new ArrayList<>(TALES);
			fresh.removeAll(told);
			if (fresh.isEmpty()) {
				WayfarerHelp.line(level, teller, player, "tale.all");
				tale = TALES.get(level.getRandom().nextInt(TALES.size()));
			} else {
				WayfarerHelp.line(level, teller, player, "tale.begin");
				tale = fresh.get(level.getRandom().nextInt(fresh.size()));
			}
		}
		if (!told.contains(tale)) {
			told.add(tale);
			player.setAttached(TOLD, List.copyOf(told));
		}
		TELLING.add(new Telling(player.getUUID(), teller.getUUID(), tale, now + TALE_GAP / 2));
	}

	/** (each second, from {@link Wayfarers}) A tale goes on a line at a time; a teller who's gone or far off leaves it there. */
	static void tick(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Telling> it = TELLING.iterator(); it.hasNext();) {
			Telling t = it.next();
			if (now < t.next) {
				continue;
			}
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(t.player);
			if (player == null || !(level.getEntity(t.teller) instanceof Villager teller) || !teller.isAlive() || Downed.isDowned(teller)
				|| player.distanceToSqr(teller) > Wayfarers.SPEECH_RANGE * Wayfarers.SPEECH_RANGE) {
				it.remove();
				continue;
			}
			teller.getLookControl().setLookAt(player);
			if (FILM.equals(t.tale)) {
				LoreFilms.told(player, teller);
				it.remove();
				continue;
			}
			Speech.sayTo(level, teller, player, Component.translatable("wayfarer.jaymoskingdoms.tale." + t.tale + "." + t.line), Speech.WHITE);
			t.line++;
			t.next = now + TALE_GAP;
			if (t.line >= TALE_LINES) {
				it.remove();
			}
		}
	}
}
