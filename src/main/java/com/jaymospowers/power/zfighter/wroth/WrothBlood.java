package com.jaymospowers.power.zfighter.wroth;

import com.jaymoskitchen.butchery.BloodGrateBlock;
import com.jaymoskitchen.butchery.Butchery;
import com.jaymoskitchen.climate.Thirst;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Hanging;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.Straps;
import com.jaymospowers.power.web.KitchenCompat;
import com.mojang.serialization.Codec;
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
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the holds of the {@link Wroth} drink (Andy, 2026-12-26: "they probably drink blood for their water intake, as everything
 * else dried up"; his picks): every hold has a cistern in its middle, Jaymo's Kitchen's grates under its hooks, as full as the
 * hold's stores are ({@link WrothHolds.Life#drink}). It's filled three ways: what they've killed is carried in, hung and drained;
 * the beasts in the pen are bled alive; and so are the captives chained by it. Whoever takes any out of it takes it from the hold,
 * and whoever pours any in adds to it.
 * <p>
 * A Vile soul born there drinks it like water. A visitor's thirst goes down too, but it turns their stomach, less each time. A
 * captive can be let go by anyone who gets to them; and one of us struck down near a hold can wake chained there.
 */
public final class WrothBlood {
	// ---- tuning ----
	/** What a mouthful from the cistern and a bottle are worth to one who drinks it (points of thirst). */
	private static final int SIP = 3, BOTTLE = 5;
	/** A visitor's stomach has got used to it after this many drinks. */
	static final int USED_TO_IT = 12;
	private static final int NAUSEA = 160, HUNGER = 300;
	/** How far from its middle a hold hauls bodies in from, how long a drained one is left hanging (ticks), and how far past its bounds it's thrown (blocks). */
	private static final double HAULS = 40.0;
	private static final int LEFT_HANGING = 900;
	/** The most beasts that are ever about in a pen (the rest are only counted), and captives by a cistern. */
	private static final int BEASTS = 4, CHAINED = 4;
	/** One of us struck down by a hold's crew wakes in its chains one time in so many; how many heaves it takes to get out, and every how long they're bled there (ticks), and down to what health. */
	private static final int TAKEN_IN = 2, HEAVES = 22, BLED_EVERY = 500;
	private static final float BLED = 2.0F, BLED_TO = 6.0F;

	/** What a body is worth to those who eat the dead (a day's food for one). */
	private static final float EATEN = 3.0F;

	/** On a player: how many times they've drunk it without being of the Wroth. */
	public static final AttachmentType<Integer> DRUNK = AttachmentRegistry.create(JaymosPowers.id("wroth_drunk"), b -> b.persistent(Codec.INT).copyOnDeath());

	/** On a captive (with the hold's middle after it), and on a hold's beasts. */
	static final String CAPTIVE = "jaymospowers_wroth_captive_", HERD = "jaymospowers_wroth_herd_";

	/** By a hold's middle: how many levels its grates held when last looked at, and who's out by it. */
	private static final Map<BlockPos, Integer> HELD = new HashMap<>();
	private static final Map<BlockPos, List<Animal>> PENNED = new HashMap<>();
	private static final Map<BlockPos, List<PathfinderMob>> CHAINS = new HashMap<>();
	/** Players in chains, and at which hold. */
	private static final Map<UUID, BlockPos> TAKEN = new HashMap<>();
	/** Bodies somebody's seeing to, and when a drained one was done with. */
	private static final Set<UUID> SEEN_TO = new HashSet<>();
	private static final Map<UUID, Integer> DRAINED = new HashMap<>();

	private WrothBlood() {
	}

	static void init() {
		Butchery.addOnDrink(player -> drinks(player, BOTTLE));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer drinker) || level.dimension() != Wroth.LEVEL || player.isShiftKeyDown()
				|| player.isSpectator() || !player.getMainHandItem().isEmpty() || Thirst.water(player) >= Thirst.MAX) {
				return InteractionResult.PASS;
			}
			BlockState grate = level.getBlockState(hit.getBlockPos());
			if (!grate.is(Butchery.BLOOD_GRATE) || grate.getValue(BloodGrateBlock.LEVEL) == 0) {
				return InteractionResult.PASS;
			}
			level.setBlockAndUpdate(hit.getBlockPos(), grate.setValue(BloodGrateBlock.LEVEL, grate.getValue(BloodGrateBlock.LEVEL) - 1));
			level.playSound(null, hit.getBlockPos(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
			drinks(drinker, SIP);
			return InteractionResult.SUCCESS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer freer) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (entity instanceof PathfinderMob mob && captive(mob)) {
				free(freer, mob);
				return InteractionResult.SUCCESS;
			}
			if (entity instanceof ServerPlayer other && TAKEN.containsKey(other.getUUID()) && Straps.strapped(other)) {
				Straps.loose(other);
				loosed(other);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && level.dimension() == Wroth.LEVEL) {
				lost(level, entity);
			}
		});
		Mortality.WAKEUPS.add(0, WrothBlood::wake);
	}

	static void clear() {
		HELD.clear();
		PENNED.clear();
		CHAINS.clear();
		TAKEN.clear();
		SEEN_TO.clear();
		DRAINED.clear();
		WrothChores.clear();
	}

	// ---------------------------------------------------------------- drinking it

	/** {@code player} has drunk some. True if they keep it down. */
	static boolean drinks(ServerPlayer player, int water) {
		if (player.getAttachedOrElse(Wroth.OF_IT, false)) {
			Thirst.drink(player, water, true, 0.0F);
			return true;
		}
		int before = player.getAttachedOrElse(DRUNK, 0);
		if (player.level().dimension() != Wroth.LEVEL && before < USED_TO_IT) {
			return false;
		}
		Thirst.drink(player, water, false, 0.0F);
		turns(player, before);
		return true;
	}

	/**
	 * {@code player} has had some of the dead, anywhere: {@code water} off their wounds, or (0) a mouthful of them
	 * ({@link com.jaymospowers.core.FeedOnDead}). The Wroth-born keep it down, and true is returned for them; it turns anyone
	 * else's stomach as the blood of the cistern does, less each time.
	 */
	public static boolean offTheDead(ServerPlayer player, int water) {
		boolean born = player.getAttachedOrElse(Wroth.OF_IT, false);
		if (water > 0) {
			Thirst.drink(player, water, born, 0.0F);
		}
		if (!born) {
			turns(player, player.getAttachedOrElse(DRUNK, 0));
		}
		return born;
	}

	/** It turns the stomach of one who's had it {@code before} times, less each time. */
	private static void turns(ServerPlayer player, int before) {
		player.setAttached(DRUNK, Math.min(USED_TO_IT, before + 1));
		if (player.getRandom().nextInt(USED_TO_IT) >= before) {
			float left = 1.0F - before / (float) USED_TO_IT;
			player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, Math.round(NAUSEA * left), 0));
			player.addEffect(new MobEffectInstance(MobEffects.HUNGER, Math.round(HUNGER * left), 0));
		}
	}

	// ---------------------------------------------------------------- the cistern

	/** Every couple of seconds for a hold with a player near: its cistern as full as its stores are, its pen and its chains filled. */
	static WrothHolds.Hold mind(ServerLevel level, WrothHolds.Hold hold) {
		WrothBuilds.Built cistern = cistern(hold);
		if (cistern == null || !level.isLoaded(cistern.at())) {
			return hold;
		}
		List<BlockPos> grates = grates(level, cistern);
		if (!grates.isEmpty()) {
			hold = poured(level, hold, grates);
		}
		penned(level, hold);
		chained(level, hold, cistern);
		return hold;
	}

	static WrothBuilds.@Nullable Built cistern(WrothHolds.Hold hold) {
		WrothBuilds.Built best = null;
		for (WrothBuilds.Built built : hold.life().built()) {
			if (built.what().equals("cistern") || best == null && built.what().equals("basin")) {
				best = built;
			}
		}
		return best;
	}

	private static List<BlockPos> grates(ServerLevel level, WrothBuilds.Built cistern) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos at : BlockPos.betweenClosed(cistern.at().offset(-1, 0, -1), cistern.at().offset(1, 0, 1))) {
			if (level.getBlockState(at).is(Butchery.BLOOD_GRATE)) {
				out.add(at.immutable());
			}
		}
		return out;
	}

	private static WrothHolds.Hold poured(ServerLevel level, WrothHolds.Hold hold, List<BlockPos> grates) {
		int held = 0, most = grates.size() * BloodGrateBlock.MAX;
		for (BlockPos at : grates) {
			held += level.getBlockState(at).getValue(BloodGrateBlock.LEVEL);
		}
		float each = WrothLife.keeps(hold.people()) / most;
		Integer was = HELD.get(hold.at());
		if (was != null && held != was) {
			// (somebody's taken some, or something's bled into it)
			hold = hold.living(hold.life().drink(Mth.clamp(hold.life().drink() + (held - was) * each, 0.0F, most * each)));
		}
		int wants = Mth.clamp(Math.round(hold.life().drink() / each), 0, most);
		HELD.put(hold.at(), wants);
		if (wants != held) {
			for (int i = 0; i < grates.size(); i++) {
				int one = wants / grates.size() + (i < wants % grates.size() ? 1 : 0);
				BlockState state = level.getBlockState(grates.get(i));
				if (state.getValue(BloodGrateBlock.LEVEL) != one) {
					level.setBlock(grates.get(i), state.setValue(BloodGrateBlock.LEVEL, one), Block.UPDATE_CLIENTS);
				}
			}
		}
		return hold;
	}

	// ---------------------------------------------------------------- the pen

	private static void penned(ServerLevel level, WrothHolds.Hold hold) {
		WrothBuilds.Built pen = hold.life().built().stream().filter(b -> b.what().equals("pen")).findFirst().orElse(null);
		List<Animal> beasts = PENNED.computeIfAbsent(hold.at(), k -> new ArrayList<>());
		beasts.removeIf(Entity::isRemoved);
		if (pen == null || !WrothBuilds.done(hold)) {
			return;
		}
		while (beasts.size() > Math.min(BEASTS, hold.life().herd())) {
			beasts.removeLast().discard();
		}
		if (beasts.size() < Math.min(BEASTS, hold.life().herd())) {
			EntityType<?>[] kinds = {EntityTypes.PIG, EntityTypes.GOAT, EntityTypes.COW, EntityTypes.SHEEP};
			Entity made = kinds[Math.floorMod(hold.at().hashCode(), kinds.length)].create(level, EntitySpawnReason.EVENT);
			if (made instanceof Animal beast) {
				RandomSource random = level.getRandom();
				beast.snapTo(pen.at().getX() + 0.5 + random.nextInt(3) - 1, pen.at().getY(), pen.at().getZ() + 0.5 + random.nextInt(3) - 1, random.nextFloat() * 360.0F, 0.0F);
				beast.addTag(HERD + hold.at().asLong());
				beasts.add(beast);
				level.addFreshEntity(beast);
			}
		}
	}

	// ---------------------------------------------------------------- the chains

	/** Whether {@code e} is a captive in chains. */
	static boolean captive(Entity e) {
		return tagged(e, CAPTIVE) != null || e instanceof Player player && TAKEN.containsKey(player.getUUID()) && Straps.strapped(player);
	}

	/** Whether {@code e} was somebody's captive or beast when the world was last saved, and nobody's now. */
	static boolean stale(Entity e) {
		String at = tagged(e, CAPTIVE) != null ? tagged(e, CAPTIVE) : tagged(e, HERD);
		return at != null && CHAINS.values().stream().noneMatch(all -> all.contains(e)) && PENNED.values().stream().noneMatch(all -> all.contains(e));
	}

	private static @Nullable String tagged(Entity e, String tag) {
		for (String one : e.entityTags()) {
			if (one.startsWith(tag)) {
				return one.substring(tag.length());
			}
		}
		return null;
	}

	/** Where the captives stand by {@code cistern}. */
	static List<BlockPos> posts(WrothBuilds.Built cistern) {
		int[][] at = cistern.what().equals("cistern") ? new int[][] {{3, 2}, {-3, -2}, {3, -2}, {-3, 2}} : new int[][] {{1, 1}};
		List<BlockPos> out = new ArrayList<>();
		for (int[] one : at) {
			out.add(cistern.at().offset(new BlockPos(one[0], 0, one[1]).rotate(Rotation.values()[cistern.turn() & 3])));
		}
		return out;
	}

	private static void chained(ServerLevel level, WrothHolds.Hold hold, WrothBuilds.Built cistern) {
		List<PathfinderMob> chained = CHAINS.computeIfAbsent(hold.at(), k -> new ArrayList<>());
		chained.removeIf(Entity::isRemoved);
		List<BlockPos> posts = posts(cistern);
		// (one of us may have the first of them)
		int room = Math.min(CHAINED, posts.size()) - (int) TAKEN.values().stream().filter(hold.at()::equals).count(), wants = Math.min(room, hold.life().captives());
		while (chained.size() > Math.max(0, wants)) {
			chained.removeLast().discard();
		}
		if (chained.size() < wants) {
			WrothSides.Side side = hold.life().side() == WrothSides.Side.HUMAN ? WrothSides.Side.OTHER : WrothSides.Side.HUMAN;
			WrothHolds.Life theirs = WrothHolds.Life.of(side, true, 0, level.getRandom(), 0L);
			for (BlockPos post : posts.reversed()) {
				if (chained.stream().anyMatch(c -> c.blockPosition().closerThan(post, 1.2)) || !level.getBlockState(post).getCollisionShape(level, post).isEmpty()) {
					continue;
				}
				Vec3 in = Vec3.atBottomCenterOf(post);
				PathfinderMob mob = WrothHolds.body(level, WrothHolds.Member.newcomer(level.getRandom(), theirs), side, 1, 2, in, yaw(cistern.at(), post));
				if (mob != null) {
					String id = WrothHolds.id(mob);
					mob.removeTag(WrothHolds.ID + id);
					mob.addTag(CAPTIVE + hold.at().asLong());
					mob.setNoAi(true);
					mob.setPersistenceRequired();
					mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
					mob.setHealth(mob.getMaxHealth() * 0.4F);
					chained.add(mob);
				}
				return;
			}
		}
	}

	private static float yaw(BlockPos from, BlockPos to) {
		return (float) (Mth.atan2(to.getZ() - from.getZ(), to.getX() - from.getX()) * Mth.RAD_TO_DEG) - 90.0F;
	}

	/** {@code player} lets {@code mob} out of their chains: they make off, and whoever had them won't forget it. */
	private static void free(ServerPlayer player, PathfinderMob mob) {
		String at = tagged(mob, CAPTIVE);
		ServerLevel level = player.level();
		mob.removeTag(CAPTIVE + at);
		mob.setNoAi(false);
		CHAINS.values().forEach(all -> all.remove(mob));
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1.0F, 0.8F);
		WrothTalk.say(mob, "freed");
		WrothHolds.leaves(level, mob);
		WrothHolds.Hold hold = at == null ? null : WrothHolds.at(level, BlockPos.of(Long.parseLong(at)));
		if (hold != null) {
			WrothHolds.put(level, hold.living(hold.life().captives(Math.max(0, hold.life().captives() - 1))));
			if (!hold.owned(player)) {
				WrothHolds.against(level, hold, player);
			}
		}
	}

	private static void lost(ServerLevel level, LivingEntity dead) {
		boolean beast = tagged(dead, HERD) != null;
		String at = beast ? tagged(dead, HERD) : tagged(dead, CAPTIVE);
		WrothHolds.Hold hold = at == null ? null : WrothHolds.at(level, BlockPos.of(Long.parseLong(at)));
		if (hold != null) {
			WrothHolds.Life life = hold.life();
			WrothHolds.put(level, hold.living(beast ? life.day(life.step(), life.drink(), life.food(), Math.max(0, life.herd() - 1)) : life.captives(Math.max(0, life.captives() - 1))));
		}
		TAKEN.remove(dead.getUUID());
	}

	// ---------------------------------------------------------------- one of us in them

	/** {@link Mortality#WAKEUPS}: {@code player}, struck down by one of a hold's crew, is dragged in and chained by its cistern. */
	private static Mortality.@Nullable Taken wake(ServerPlayer player, @Nullable Entity by) {
		if (player.level().dimension() != Wroth.LEVEL || !Mortality.waking(player) || by == null || player.getRandom().nextInt(TAKEN_IN) != 0) {
			return null;
		}
		ServerLevel level = player.level();
		String id = WrothHolds.id(by);
		WrothHolds.Hold hold = id == null ? null : WrothHolds.of(level, id);
		WrothBuilds.Built cistern = hold == null || hold.rung(player.getStringUUID()) >= 0 ? null : cistern(hold);
		if (cistern == null) {
			return null;
		}
		BlockPos post = posts(cistern).getFirst(), middle = hold.at();
		return new Mortality.Taken(GlobalPos.of(level.dimension(), post), "wroth_chains", p -> {
			for (PathfinderMob mob : List.copyOf(CHAINS.getOrDefault(middle, List.of()))) {
				if (mob.blockPosition().closerThan(post, 1.2)) {
					mob.discard();
				}
			}
			TAKEN.put(p.getUUID(), middle);
			Straps.strap(p, post, HEAVES, WrothBlood::loosed);
		});
	}

	private static void loosed(ServerPlayer player) {
		TAKEN.remove(player.getUUID());
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** Now and then whoever of us is in their chains is bled, never to death. */
	static void tick(ServerLevel level, int now) {
		if (now % BLED_EVERY != 0) {
			return;
		}
		for (Map.Entry<UUID, BlockPos> one : List.copyOf(TAKEN.entrySet())) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(one.getKey());
			if (player == null || !Straps.strapped(player) || player.level() != level) {
				TAKEN.remove(one.getKey());
				continue;
			}
			WrothHolds.Hold hold = WrothHolds.at(level, one.getValue());
			if (hold == null || hold.people() == 0 || player.getHealth() <= BLED_TO) {
				continue;
			}
			player.setHealth(Math.max(BLED_TO, player.getHealth() - BLED));
			drips(level, player.position().add(0.0, player.getBbHeight() * 0.6, 0.0));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.7F, 0.9F);
			WrothHolds.put(level, hold.living(hold.life().drink(hold.life().drink() + 1.0F)));
		}
	}

	// ---------------------------------------------------------------- their work with it

	/** Something of this for {@code mob} to be getting on with, or null. */
	static WrothChores.@Nullable Chore chore(ServerLevel level, WrothHolds.Hold hold, PathfinderMob mob) {
		WrothBuilds.Built cistern = cistern(hold);
		if (cistern == null || !WrothBuilds.done(hold)) {
			return null;
		}
		RandomSource random = level.getRandom();
		BlockPos side = beside(cistern, random);
		CorpseEntity body = body(level, hold, cistern);
		if (body != null) {
			SEEN_TO.add(body.getUUID());
			return body.hook() != null ? takenDown(level, hold, body, side) : hauled(level, cistern, body, side);
		}
		List<Animal> beasts = PENNED.getOrDefault(hold.at(), List.of());
		List<PathfinderMob> chained = CHAINS.getOrDefault(hold.at(), List.of());
		int roll = random.nextInt(4);
		if (roll == 0 && !beasts.isEmpty()) {
			Animal beast = beasts.get(random.nextInt(beasts.size()));
			WrothBuilds.Built pen = hold.life().built().stream().filter(b -> b.what().equals("pen")).findFirst().orElse(cistern);
			BlockPos gate = pen.at().offset(new BlockPos(0, 0, 4).rotate(Rotation.values()[pen.turn() & 3]));
			return new WrothChores.Chore(List.of(new WrothChores.Stop(() -> gate, 2.5, 30, "", "stone_axe", m -> bled(level, beast)), pours(level, side)));
		}
		if (roll == 1 && !chained.isEmpty()) {
			PathfinderMob captive = chained.get(random.nextInt(chained.size()));
			return new WrothChores.Chore(List.of(new WrothChores.Stop(captive::blockPosition, 2.0, 30, "", "stone_axe", m -> bled(level, captive)), pours(level, side)));
		}
		// (the rest of the time they come for a drink)
		return hold.life().drink() < 1.0F ? null : new WrothChores.Chore(List.of(new WrothChores.Stop(() -> side, 1.8, 30, "", "glass_bottle", m -> {
			level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.7F, 0.8F);
			drips(level, m.getEyePosition().add(m.getLookAngle().scale(0.4)));
		})));
	}

	private static BlockPos beside(WrothBuilds.Built cistern, RandomSource random) {
		int out = cistern.what().equals("cistern") ? 3 : 2;
		return cistern.at().offset(new BlockPos(random.nextInt(3) - 1, 0, random.nextBoolean() ? out : -out).rotate(Rotation.values()[cistern.turn() & 3]));
	}

	private static WrothChores.Stop pours(ServerLevel level, BlockPos side) {
		return new WrothChores.Stop(() -> side, 1.8, 20, "", "bucket", m -> {
			level.playSound(null, side, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.7F, 0.6F);
			drips(level, Vec3.atCenterOf(side));
		});
	}

	/** {@code body} fetched in, hung and its throat opened. */
	private static WrothChores.Chore hauled(ServerLevel level, WrothBuilds.Built cistern, CorpseEntity body, BlockPos side) {
		return new WrothChores.Chore(List.of(
			new WrothChores.Stop(body::blockPosition, 2.5, 10, "", "", body::carryBy),
			new WrothChores.Stop(() -> side, 2.0, 15, "", "", m -> {
				BlockPos hook = freeHook(level, cistern);
				if (body.isRemoved() || body.carrier() != m) {
					return;
				}
				if (hook == null || !KitchenCompat.drain(level, body, hook)) {
					body.throwAt(m.position().add(m.getLookAngle().scale(2.0)));
				}
			})), body);
	}

	/** {@code body}, drained, taken off its hook and thrown out past the hold's bounds. */
	private static WrothChores.Chore takenDown(ServerLevel level, WrothHolds.Hold hold, CorpseEntity body, BlockPos side) {
		if (hold.life().has(WrothLife.Way.DEAD)) {
			// (these eat what's left)
			return new WrothChores.Chore(List.of(new WrothChores.Stop(() -> side, 2.0, 60, "", "stone_axe", m -> {
				if (!body.isRemoved() && body.hook() != null) {
					level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 1.0F, 0.6F);
					drips(level, body.position().add(0.0, 0.6, 0.0));
					body.discard();
					Block.popResource(level, side, new ItemStack(net.minecraft.world.item.Items.BONE, 2));
					WrothHolds.Hold now = WrothHolds.at(level, hold.at());
					if (now != null) {
						WrothHolds.Life life = now.life();
						WrothHolds.put(level, now.living(life.day(life.step(), life.drink(), Math.min(WrothLife.keeps(now.people()), life.food() + EATEN), life.herd())));
					}
				}
			})), body);
		}
		double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = hold.life().reach() + 5.0;
		BlockPos out = BlockPos.containing(hold.at().getX() + Math.cos(a) * r, hold.at().getY(), hold.at().getZ() + Math.sin(a) * r);
		return new WrothChores.Chore(List.of(
			new WrothChores.Stop(() -> side, 2.0, 10, "", "", m -> {
				body.unhook();
				body.carryBy(m);
			}),
			new WrothChores.Stop(() -> out, 5.0, 5, "", "", m -> {
				if (body.carrier() == m) {
					body.throwAt(m.position().add(Math.cos(a) * 3.0, 0.5, Math.sin(a) * 3.0));
				}
			})), body);
	}

	/** A body to see to: one to bring in while there's a hook for it, or one that's hung long enough. */
	private static @Nullable CorpseEntity body(ServerLevel level, WrothHolds.Hold hold, WrothBuilds.Built cistern) {
		SEEN_TO.removeIf(id -> !WrothChores.busy(id));
		boolean room = freeHook(level, cistern) != null;
		int now = level.getServer().getTickCount();
		double far = Math.min(HAULS, hold.life().reach() + 10.0);
		for (CorpseEntity body : level.getEntitiesOfClass(CorpseEntity.class, new AABB(hold.at()).inflate(far, 16.0, far))) {
			if (SEEN_TO.contains(body.getUUID()) || body.carrier() != null) {
				continue;
			}
			if (body.hook() != null && body.butcherStage() >= Hanging.DRAINED) {
				if (now - DRAINED.computeIfAbsent(body.getUUID(), k -> now) > LEFT_HANGING) {
					DRAINED.remove(body.getUUID());
					return body;
				}
			} else if (room && body.hook() == null && body.butcherStage() == Hanging.FRESH && KitchenCompat.canHang(body)) {
				return body;
			}
		}
		return null;
	}

	private static @Nullable BlockPos freeHook(ServerLevel level, WrothBuilds.Built cistern) {
		for (BlockPos at : BlockPos.betweenClosed(cistern.at().offset(-2, 2, -2), cistern.at().offset(2, 4, 2))) {
			if (Butchery.isHook(level.getBlockState(at)) && level.getEntitiesOfClass(CorpseEntity.class, new AABB(at).inflate(2.0), c -> at.equals(c.hook())).isEmpty()) {
				return at.immutable();
			}
		}
		return null;
	}

	/** {@code who} is bled a little: it hurts, and it doesn't kill them. */
	private static void bled(ServerLevel level, LivingEntity who) {
		if (!who.isAlive()) {
			return;
		}
		SoundEvent cry = who instanceof Animal ? SoundEvents.GENERIC_HURT : SoundEvents.PLAYER_HURT;
		level.playSound(null, who.getX(), who.getY(), who.getZ(), cry, SoundSource.NEUTRAL, 0.6F, who.getVoicePitch());
		drips(level, who.position().add(0.0, who.getBbHeight() * 0.7, 0.0));
		level.broadcastDamageEvent(who, level.damageSources().generic());
	}

	private static void drips(ServerLevel level, Vec3 at) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()), at.x, at.y, at.z, 10, 0.12, 0.12, 0.12, 0.02);
	}
}
