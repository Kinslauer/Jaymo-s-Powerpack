package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A master's side jobs out in his town (Z Fighter beat sheet, J1, J2, J4's thanks). {@link ZFighterSideQuests} keeps the
 * jobs; this is where they happen.
 * <ul>
 * <li><b>A trouble</b> (J1): a foes job is a named villager's trouble at their home ({@link #TROUBLES}): spiders in the
 * barn, wolves after the flock, the dead at the door, vermin in the grain. The foes come out when you get near
 * ({@link #SET_OUT}), set on you, and only they count. When the last is gone the person comes over, says their piece
 * and gives you something from the house.</li>
 * <li><b>A delivery</b> (J2): the goods are for someone he names (the food to one of his pupils, iron, gold and coal to a
 * smith, wheat to a farmer, anyone in town where there's nobody of that trade), and you take them to that person, who
 * uses them in front of you. One delivery in {@link #TIMED_ONE_IN} is a training run: on foot, before it goes cold. The
 * clock is seen, not shown: steam rises off you while it's warm, thinner as the time runs down, and the last seconds
 * tick. Fly, or let it go cold, and the run's spoilt: still wanted, but it pays half and teaches nothing.</li>
 * <li><b>Thanks</b> (J4): the kingdom thinks better of you a day or two later, when the person you helped sees you
 * about and thanks you ({@link #THANKS}). If you never pass them, it comes on its own a few days after.</li>
 * </ul>
 */
final class ZFighterJobs {
	/** {@link ZFighterSideQuests.Job#who} for a sparring job against a master's pupils. */
	static final String PUPILS = "pupils";
	static final String[] TROUBLES = {"spiders", "wolves", "dead", "vermin"};
	/** Foes for each trouble (fewest, most). */
	private static final int[][] TROUBLE_COUNT = {{3, 5}, {3, 5}, {4, 6}, {6, 10}};
	static final int TIMED_ONE_IN = 3;
	/** How near the trouble's place you come before its foes are out; how near you must be for the count to be kept; how far round the place it looks. */
	static final double SET_OUT = 32.0, COUNT_NEAR = 48.0, WATCH = 96.0;
	/** The settlement a master belongs to is within this of him. */
	static final double TOWN = 160.0;
	/** Within this of the person the goods are handed over. */
	static final double HAND = 3.0;
	/** A timed run: so long to start, and so long for each block to the person (ticks); the last ticking seconds. */
	static final int RUN_BASE = 20 * 30, RUN_PER_BLOCK = 12, TICKING = 10;
	/** The thanks come this long after (and up to a day more), and on their own this long after that. */
	static final long THANKS_AFTER = 24000L, THANKS_ANYWAY = 24000L * 5;
	static final double THANKS_NEAR = 16.0;
	static final String FOE_TAG = "jaymospowers_job_foe";

	/** Thanks owed: who, the town, when they're due. */
	record Thanks(String who, int town, long due) {
		static final Codec<Thanks> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("who").forGetter(Thanks::who),
			Codec.INT.fieldOf("town").forGetter(Thanks::town),
			Codec.LONG.fieldOf("due").forGetter(Thanks::due)).apply(i, Thanks::new));
	}

	public static final AttachmentType<List<Thanks>> THANKS = AttachmentRegistry.create(JaymosPowers.id("zfighter_job_thanks"),
		builder -> builder.persistent(Thanks.CODEC.listOf()).copyOnDeath());

	private ZFighterJobs() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterJobs::tick);
	}

	// ---------------------------------------------------------------- setting a job

	/** A master's new job given its place and person, where there's a town round him; else as it was. */
	static ZFighterSideQuests.Job dress(ServerPlayer player, Entity giver, ZFighterSideQuests.Job job) {
		if (!(giver instanceof LivingEntity master) || !ZFighterKingdoms.present() || !(player.level() instanceof ServerLevel level)) {
			return job;
		}
		ZFighterKingdoms.Settlement town = townOf(level, master);
		if (town == null) {
			return job;
		}
		RandomSource random = level.getRandom();
		List<Villager> folk = new ArrayList<>();
		for (Villager v : ZFighterKingdoms.people(level, town)) {
			if (v != master && v.isAlive() && !v.isBaby() && ZFighterNpcs.tag(v) == null && ZFighterPupils.of(v) == null
				&& !v.entityTags().contains(ZFighterMasters.TAG) && !v.entityTags().contains(ZFighterMasters.DARK_TAG)) {
				folk.add(v);
			}
		}
		switch (job.kind()) {
			case ZFighterSideQuests.FOES -> {
				if (folk.isEmpty()) {
					return job;
				}
				Villager person = folk.get(random.nextInt(folk.size()));
				int trouble = random.nextInt(TROUBLES.length);
				int need = TROUBLE_COUNT[trouble][0] + random.nextInt(TROUBLE_COUNT[trouble][1] - TROUBLE_COUNT[trouble][0] + 1);
				BlockPos place = home(level, person);
				return new ZFighterSideQuests.Job(job.kind(), 0, need, 0, job.giver(), person.getStringUUID(), person.getDisplayName().getString(),
					place.asLong(), trouble, 0L, 0, town.id());
			}
			case ZFighterSideQuests.DELIVER -> {
				Villager to = recipient(level, master, folk, job.param());
				if (to == null) {
					return job;
				}
				long until = 0L;
				if (random.nextInt(TIMED_ONE_IN) == 0) {
					until = level.getGameTime() + RUN_BASE + (long)(RUN_PER_BLOCK * Math.sqrt(to.distanceToSqr(master)));
				}
				return new ZFighterSideQuests.Job(job.kind(), job.param(), job.need(), 0, job.giver(), to.getStringUUID(), to.getDisplayName().getString(),
					0L, -1, until, 0, town.id());
			}
			case ZFighterSideQuests.SPAR -> {
				if (ZFighterPupils.pupils(level, master).isEmpty()) {
					return job;
				}
				return new ZFighterSideQuests.Job(job.kind(), 0, job.need(), 0, job.giver(), PUPILS, job.giver(), 0L, -1, 0L, 0, town.id());
			}
			default -> {
				return job;
			}
		}
	}

	/** What the master says, setting it. */
	static Component setLine(ZFighterSideQuests.Job job) {
		if (job.kind() == ZFighterSideQuests.FOES && job.trouble() >= 0) {
			return Component.translatable("jobs.jaymospowers.set.trouble." + job.trouble(), job.whoName());
		}
		if (job.kind() == ZFighterSideQuests.DELIVER && job.personal()) {
			return Component.translatable(job.until() > 0L ? "jobs.jaymospowers.set.run" : "jobs.jaymospowers.set.deliver", job.need(),
				ZFighterSideQuests.item(job.param()), job.whoName());
		}
		if (job.kind() == ZFighterSideQuests.SPAR && job.personal()) {
			return Component.translatable("jobs.jaymospowers.set.pupils", job.need());
		}
		return Component.translatable("jobs.jaymospowers.set", ZFighterSideQuests.describe(job));
	}

	private static ZFighterKingdoms.@Nullable Settlement townOf(ServerLevel level, LivingEntity master) {
		ZFighterKingdoms.Settlement best = null;
		double bestD = TOWN * TOWN;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(level.getServer())) {
			double d = s.seat().distSqr(master.blockPosition());
			if (d < bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	private static ZFighterKingdoms.@Nullable Settlement town(MinecraftServer server, int id) {
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(server)) {
			if (s.id() == id) {
				return s;
			}
		}
		return null;
	}

	/** Where {@code v} lives (their bed, through Kingdoms), else where they stand. */
	@SuppressWarnings("unchecked")
	private static BlockPos home(ServerLevel level, Villager v) {
		Object home = KingdomsCompat.call("McaCompat", "home", new Class<?>[] {Villager.class}, Optional.empty(), v);
		if (home instanceof Optional<?> o && o.orElse(null) instanceof GlobalPos pos && pos.dimension() == level.dimension()
			&& pos.pos().distSqr(v.blockPosition()) < WATCH * WATCH) {
			return pos.pos();
		}
		return v.blockPosition();
	}

	/** Who the goods are for: food to one of his pupils, metal and coal to a smith, wheat to a farmer; else anyone. */
	private static @Nullable Villager recipient(ServerLevel level, LivingEntity master, List<Villager> folk, int goods) {
		RandomSource random = level.getRandom();
		String id = ZFighterSideQuests.GOODS[Math.floorMod(goods, ZFighterSideQuests.GOODS.length)];
		if (id.equals("minecraft:bread") || id.equals("minecraft:cooked_beef")) {
			List<Villager> pupils = ZFighterPupils.pupils(level, master);
			if (!pupils.isEmpty()) {
				return pupils.get(random.nextInt(pupils.size()));
			}
		}
		List<Villager> trade = new ArrayList<>();
		for (Villager v : folk) {
			var p = v.getVillagerData().profession();
			boolean smith = p.is(VillagerProfession.ARMORER) || p.is(VillagerProfession.TOOLSMITH) || p.is(VillagerProfession.WEAPONSMITH);
			if (id.equals("minecraft:wheat") ? p.is(VillagerProfession.FARMER) : !id.equals("minecraft:bread") && !id.equals("minecraft:cooked_beef") && smith) {
				trade.add(v);
			}
		}
		List<Villager> from = trade.isEmpty() ? folk : trade;
		return from.isEmpty() ? null : from.get(random.nextInt(from.size()));
	}

	// ---------------------------------------------------------------- the jobs, out in the world

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 10 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Powers.has(player, ZFighterPower.INSTANCE)) {
				continue;
			}
			for (ZFighterSideQuests.Job job : ZFighterSideQuests.of(player).jobs()) {
				if (job.done()) {
					continue;
				}
				if (job.kind() == ZFighterSideQuests.FOES && job.trouble() >= 0) {
					trouble(player, job, now);
				} else if (job.kind() == ZFighterSideQuests.DELIVER && job.personal() && !PUPILS.equals(job.who())) {
					deliver(player, job, now);
				}
			}
			if (now % 40 == 0) {
				thanks(player, now);
			}
		}
	}

	private static String tag(ServerPlayer player, ZFighterSideQuests.Job job) {
		return "jaymospowers_job:" + player.getStringUUID() + ":" + job.place();
	}

	/** J1: the trouble's foes come out as you near, and when the last is gone the person has their say. */
	private static void trouble(ServerPlayer player, ZFighterSideQuests.Job job, long now) {
		ServerLevel level = player.level();
		if (level.dimension() != Level.OVERWORLD) {
			return;
		}
		BlockPos place = BlockPos.of(job.place());
		double d = Math.sqrt(player.blockPosition().distSqr(place));
		if (!job.has(ZFighterSideQuests.SPAWNED)) {
			if (d <= SET_OUT && Loaded.made(level, place.offset(-6, 0, -6), place.offset(6, 0, 6))) {
				spawn(level, player, job, place);
				ZFighterSideQuests.replace(player, job, job.flag(ZFighterSideQuests.SPAWNED));
			}
			return;
		}
		if (d > COUNT_NEAR) {
			// (any farther and a foe that went after you might be out of the loaded world, and counted gone)
			return;
		}
		String tag = tag(player, job);
		int alive = level.getEntitiesOfClass(LivingEntity.class, new AABB(place).inflate(WATCH), e -> e.isAlive() && e.entityTags().contains(tag)).size();
		int have = Math.max(job.have(), job.need() - alive);
		if (have == job.have()) {
			return;
		}
		ZFighterSideQuests.Job now2 = job.with(Math.min(job.need(), have));
		if (now2.done()) {
			now2 = now2.flag(ZFighterSideQuests.SEEN_TO);
			ZFighterSideQuests.replace(player, job, now2);
			cleared(level, player, now2, place, now);
			ZFighterSideQuests.finished(player, now2);
		} else {
			ZFighterSideQuests.replace(player, job, now2);
		}
	}

	private static void spawn(ServerLevel level, ServerPlayer player, ZFighterSideQuests.Job job, BlockPos place) {
		RandomSource random = level.getRandom();
		String tag = tag(player, job);
		for (int i = 0; i < job.need(); i++) {
			EntityType<? extends Mob> type = switch (job.trouble()) {
				case 0 -> random.nextInt(3) == 0 ? EntityTypes.CAVE_SPIDER : EntityTypes.SPIDER;
				case 1 -> EntityTypes.WOLF;
				case 2 -> EntityTypes.ZOMBIE;
				default -> EntityTypes.SILVERFISH;
			};
			BlockPos at = spot(level, place, random);
			if (at == null) {
				continue;
			}
			Mob mob = type.create(level, EntitySpawnReason.EVENT);
			if (mob == null) {
				continue;
			}
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			mob.setPersistenceRequired();
			mob.addTag(FOE_TAG);
			mob.addTag(tag);
			if (job.trouble() == 2) {
				// the dead at the door don't burn off in the morning on their own
				mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
			}
			level.addFreshEntity(mob);
			mob.setTarget(player);
		}
	}

	/** A free spot (air over solid ground) round {@code place}, or null. */
	private static @Nullable BlockPos spot(ServerLevel level, BlockPos place, RandomSource random) {
		for (int tries = 0; tries < 24; tries++) {
			BlockPos column = place.offset(random.nextInt(13) - 6, 0, random.nextInt(13) - 6);
			for (int dy = 3; dy >= -3; dy--) {
				BlockPos at = column.above(dy);
				if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
					&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) {
					return at;
				}
			}
		}
		return null;
	}

	/** The trouble's gone: the person (if they're about) comes over, has their say and gives you something; the thanks come later. */
	private static void cleared(ServerLevel level, ServerPlayer player, ZFighterSideQuests.Job job, BlockPos place, long now) {
		owe(player, job, now);
		if (!(level.getEntity(UUID.fromString(job.who())) instanceof Villager person) || !person.isAlive() || person.distanceTo(player) > WATCH) {
			return;
		}
		person.getNavigation().moveTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5, 0.6);
		ZFighterTales.tell(player, person, Component.translatable("jobs.jaymospowers.cleared." + job.trouble()));
		ItemStack gift = switch (job.trouble()) {
			case 0 -> new ItemStack(Items.BREAD, 3);
			case 1 -> new ItemStack(Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), 2);
			case 2 -> new ItemStack(Items.BAKED_POTATO, 4);
			default -> new ItemStack(Items.WHEAT, 6);
		};
		give(level, person, player, gift);
	}

	private static void give(ServerLevel level, LivingEntity from, ServerPlayer to, ItemStack gift) {
		from.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 at = from.getEyePosition().subtract(0.0, 0.3, 0.0);
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, gift);
		Vec3 toss = to.position().subtract(from.position()).normalize().scale(0.25);
		item.setDeltaMovement(toss.x, 0.2, toss.z);
		item.setPickUpDelay(10);
		level.addFreshEntity(item);
	}

	/** J2: the timed run's clock, and the goods handed over when you reach the person. */
	private static void deliver(ServerPlayer player, ZFighterSideQuests.Job job, long now) {
		ServerLevel level = player.level();
		if (job.until() > 0L && !job.has(ZFighterSideQuests.COLD)) {
			if (now > job.until() || flying(player)) {
				ZFighterSideQuests.Job cold = job.flag(ZFighterSideQuests.COLD);
				ZFighterSideQuests.replace(player, job, cold);
				job = cold;
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4F, 1.4F);
				player.sendOverlayMessage(Component.translatable(flying(player) ? "jobs.jaymospowers.run.flew" : "jobs.jaymospowers.run.cold")
					.withStyle(ChatFormatting.GRAY));
			} else {
				steam(level, player, job, now);
			}
		}
		if (!(level.getEntity(UUID.fromString(job.who())) instanceof Villager to) || !to.isAlive() || to.distanceTo(player) > HAND) {
			return;
		}
		int goods = Math.floorMod(job.param(), ZFighterSideQuests.GOODS.length);
		int gave = ZFighterSideQuests.take(player, ZFighterSideQuests.GOODS[goods], job.need() - job.have());
		if (gave <= 0) {
			return;
		}
		ZFighterSideQuests.Job after = job.with(job.have() + gave);
		used(level, to, goods);
		if (after.done()) {
			after = after.flag(ZFighterSideQuests.SEEN_TO);
			ZFighterSideQuests.replace(player, job, after);
			ZFighterTales.tell(player, to, Component.translatable("jobs.jaymospowers.used." + goods));
			owe(player, after, now);
			ZFighterSideQuests.finished(player, after);
		} else {
			ZFighterSideQuests.replace(player, job, after);
			ZFighterTales.tell(player, to, Component.translatable("jobs.jaymospowers.more", after.need() - after.have(), ZFighterSideQuests.item(goods)));
		}
	}

	private static boolean flying(ServerPlayer player) {
		return player.getAbilities().flying || player.isFallFlying() || (ZFighterPower.state(player).flags() & ZFighterState.FLYING) != 0;
	}

	/** Steam off the goods you carry, thinner as the run's time goes; the last seconds tick. */
	private static void steam(ServerLevel level, ServerPlayer player, ZFighterSideQuests.Job job, long now) {
		long left = job.until() - now;
		int puffs = left > 20L * 60L ? 4 : left > 20L * 30L ? 3 : left > 20L * 15L ? 2 : 1;
		Vec3 at = player.position().add(player.getLookAngle().multiply(0.4, 0.0, 0.4)).add(0.0, 1.0, 0.0);
		level.sendParticles(ParticleTypes.WHITE_SMOKE, at.x, at.y, at.z, puffs, 0.1, 0.05, 0.1, 0.01);
		if (left <= TICKING * 20L && now % 20 == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
		}
	}

	/** The person uses what you brought, in front of you: eats it, takes it to the anvil, or feeds a fire with it. */
	private static void used(ServerLevel level, Villager to, int goods) {
		String id = ZFighterSideQuests.GOODS[goods];
		to.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 mouth = to.getEyePosition().add(to.getLookAngle().scale(0.3));
		switch (id) {
			case "minecraft:bread", "minecraft:cooked_beef", "minecraft:wheat" -> {
				ItemStack food = id.equals("minecraft:bread") ? new ItemStack(Items.BREAD) : id.equals("minecraft:wheat") ? new ItemStack(Items.WHEAT)
					: new ItemStack(Items.COOKED_BEEF);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food.getItem()), mouth.x, mouth.y - 0.2, mouth.z, 8, 0.1, 0.1, 0.1, 0.05);
				level.playSound(null, to.getX(), to.getY(), to.getZ(), id.equals("minecraft:wheat") ? SoundEvents.COMPOSTER_FILL : SoundEvents.GENERIC_EAT.value(),
					SoundSource.NEUTRAL, 0.8F, 1.0F);
			}
			case "minecraft:coal" -> {
				level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, to.getX(), to.getY() + 1.0, to.getZ(), 3, 0.2, 0.1, 0.2, 0.01);
				level.playSound(null, to.getX(), to.getY(), to.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.5F, 0.8F);
			}
			default -> {
				level.sendParticles(ParticleTypes.CRIT, mouth.x, mouth.y - 0.4, mouth.z, 6, 0.15, 0.1, 0.15, 0.1);
				level.playSound(null, to.getX(), to.getY(), to.getZ(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.5F, 1.2F);
			}
		}
	}

	// ---------------------------------------------------------------- the thanks

	private static void owe(ServerPlayer player, ZFighterSideQuests.Job job, long now) {
		if (job.town() < 0 || job.who().isEmpty() || PUPILS.equals(job.who())) {
			return;
		}
		List<Thanks> owed = new ArrayList<>(player.getAttachedOrElse(THANKS, List.of()));
		owed.add(new Thanks(job.who(), job.town(), now + THANKS_AFTER + player.level().getRandom().nextInt((int)THANKS_AFTER)));
		player.setAttached(THANKS, List.copyOf(owed));
	}

	/** Thanks due: said by the person when you're about (the kingdom's good word with it), or the word arrives on its own in time. */
	private static void thanks(ServerPlayer player, long now) {
		List<Thanks> owed = player.getAttached(THANKS);
		if (owed == null || owed.isEmpty()) {
			return;
		}
		List<Thanks> left = new ArrayList<>(owed);
		boolean changed = false;
		for (Thanks t : owed) {
			if (now < t.due()) {
				continue;
			}
			Entity person = player.level().getEntity(UUID.fromString(t.who()));
			boolean here = person instanceof Villager v && v.isAlive() && v.distanceTo(player) <= THANKS_NEAR;
			if (!here && now < t.due() + THANKS_ANYWAY) {
				continue;
			}
			if (here) {
				ZFighterTales.tell(player, person, Component.translatable("jobs.jaymospowers.thanks." + player.level().getRandom().nextInt(3)));
			}
			ZFighterKingdoms.Settlement town = town(player.level().getServer(), t.town());
			if (town != null) {
				ZFighterKingdoms.changeReputation(player, town, ZFighterSideQuests.REPUTATION);
			}
			left.remove(t);
			changed = true;
		}
		if (changed) {
			player.setAttached(THANKS, List.copyOf(left));
		}
	}
}
