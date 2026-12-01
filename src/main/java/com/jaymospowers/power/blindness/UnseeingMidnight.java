package com.jaymospowers.power.blindness;

import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The midnight rite (Andy's Black Panther pick C1, 2026-11-27: "the blindness rituals by whatever faction does that should
 * wrap into this"). Bigger than a {@link BlindnessService}: at midnight, on open ground {@link #NEAR}-{@link #FAR} blocks
 * from a survival player who is near a village, the Unseeing gather round {@link #TAKEN} kneeling villagers. A high priest
 * (gouged, shears in hand, {@link #PRIEST_HEALTH} health) stands at the head; {@link #KEEPERS} keepers in a ring; candles
 * round the edge. The chant runs {@link #RITE_TICKS} ticks, shown by a sigil on the ground that darkens as it goes, and the
 * priest's hush lies over it (no power answers within {@link #HUSH_RADIUS}).
 * <ul>
 * <li>Strike a keeper and the keepers wake and fight; the priest keeps chanting.</li>
 * <li><b>Broken</b>: the priest down (or dead) before the chant ends. The keepers turn on whoever brought him down; the
 * kneeling ones get up as villagers again, thank them and go.</li>
 * <li><b>Finished</b>: every kneeling one is gouged and joins them, and anyone watching within {@link #WATCH} who still has
 * their sight (and is not devout) goes half-blind ({@link #HALF_BLIND} ticks of darkness).</li>
 * </ul>
 * At most once every {@link #GAP_DAYS} days for each player ({@link #LAST}, not saved). A rite the server stopped in the
 * middle of is let go as it loads back.
 */
public final class UnseeingMidnight {
	// ---- tuning ----
	/** How often (ticks) each player is looked at, and the odds a look at midnight near a village starts a rite. */
	static final int CHECK_EVERY = 200;
	static final float CHANCE = 0.03F;
	/** In-game days between one player's rites. */
	static final int GAP_DAYS = 4;
	/** Midnight: the time of day the rite may start between. */
	static final long FROM = 17000L, UNTIL = 19000L;
	/** The player must be within this many sections (16 blocks) of a village; the rite's spot at least this far from one. */
	static final int VILLAGE_NEAR = 4, VILLAGE_CLEAR = 1;
	/** How far off it is set up (blocks), how many kneel, how many keepers ring them and how far out, the candles' ring. */
	static final int NEAR = 24, FAR = 40, TAKEN = 2, KEEPERS = 5;
	static final double RING = 3.0, CANDLES = 5.0;
	static final int CANDLE_COUNT = 8;
	/** The priest's health. */
	static final double PRIEST_HEALTH = 50.0;
	/** The chant (ticks): a line every CHANT, the cut at RITE_TICKS, how long the gouging bleeds, when it lets go. */
	static final int CHANT = 300, RITE_TICKS = CHANT * 6, BLEED = 80, END_AT = RITE_TICKS + 120;
	/** The hush: its reach (blocks), how often its ring and the sigil show (ticks). */
	static final double HUSH_RADIUS = 12.0;
	static final int SHOW_EVERY = 40;
	static final int HUSH_COLOR = 0x8C8C9A, BLOOD_COLOR = 0x8A0F14;
	/** Who hears it, who counts as watching when it ends, and how long the watchers' sight goes dark (ticks). */
	static final double HEAR = 48.0, WATCH = 24.0;
	static final int HALF_BLIND = 400;
	static final String TAG = "jaymospowers_unseeing_midnight";

	private static final List<Rite> RITES = new ArrayList<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** True while a rite is being set up (its people load before it's listed). */
	private static boolean starting;

	private UnseeingMidnight() {
	}

	private static final class Rite {
		final ServerLevel level;
		final BlockPos centre;
		final Unseeing priest;
		final List<Unseeing> keepers;
		final List<Unseeing> taken;
		boolean woken;
		int age;

		Rite(ServerLevel level, BlockPos centre, Unseeing priest, List<Unseeing> keepers, List<Unseeing> taken) {
			this.level = level;
			this.centre = centre;
			this.priest = priest;
			this.keepers = keepers;
			this.taken = taken;
		}

		boolean holds(Unseeing one) {
			return this.priest == one || this.keepers.contains(one) || this.taken.contains(one);
		}

		List<Unseeing> everyone() {
			List<Unseeing> all = new ArrayList<>(this.keepers);
			all.add(this.priest);
			all.addAll(this.taken);
			return all;
		}
	}

	static void init() {
		com.jaymospowers.core.Powers.addSilencer(UnseeingMidnight::hushed);
		ServerTickEvents.END_SERVER_TICK.register(UnseeingMidnight::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!starting && entity instanceof Unseeing one && one.entityTags().contains(TAG) && RITES.stream().noneMatch(r -> r.holds(one))) {
				release(one);
			}
		});
		// a keeper struck: the ring wakes and fights (the priest chants on)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Unseeing one && source.getEntity() instanceof LivingEntity by) {
				for (Rite rite : RITES) {
					if (rite.keepers.contains(one) || rite.priest == one) {
						wake(rite, by);
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			RITES.forEach(r -> r.everyone().forEach(UnseeingMidnight::release));
			RITES.clear();
			LAST.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("powerdebug")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("unseeing").then(Commands.literal("midnight").executes(c -> {
				// a midnight rite near you now, whatever the hour or the village (for testing)
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!start(player.level(), player, false)) {
					c.getSource().sendFailure(Component.literal("No open ground for it nearby."));
					return 0;
				}
				c.getSource().sendSuccess(() -> Component.literal("The Unseeing gather for a midnight rite."), false);
				return 1;
			})))));
	}

	/** Whether {@code player} stands in a rite's hush: the priest keeps it silent while he stands. */
	public static boolean hushed(ServerPlayer player) {
		for (Rite rite : RITES) {
			if (rite.level == player.level() && standing(rite.priest)
				&& player.distanceToSqr(Vec3.atCenterOf(rite.centre)) <= HUSH_RADIUS * HUSH_RADIUS) {
				return true;
			}
		}
		return false;
	}

	private static boolean standing(LivingEntity one) {
		return one.isAlive() && !Downed.isDowned(one);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Rite> it = RITES.iterator(); it.hasNext(); ) {
			Rite rite = it.next();
			if (!step(rite)) {
				rite.everyone().forEach(UnseeingMidnight::release);
				it.remove();
			}
		}
		if (server.getTickCount() % CHECK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
			if (player.isCreative() || player.isSpectator() || level.dimension() != Level.OVERWORLD || time < FROM || time > UNTIL
				|| !level.isCloseToVillage(player.blockPosition(), VILLAGE_NEAR) || level.getRandom().nextFloat() >= CHANCE) {
				continue;
			}
			long day = level.getOverworldClockTime() / 24000L;
			Long last = LAST.get(player.getUUID());
			if (last != null && day - last < GAP_DAYS) {
				continue;
			}
			if (start(level, player, true)) {
				LAST.put(player.getUUID(), day);
			}
		}
	}

	/** Sets up a rite near {@code player}; {@code clearOfVillage}: its spot must be off the village's ground. */
	static boolean start(ServerLevel level, ServerPlayer player, boolean clearOfVillage) {
		starting = true;
		try {
			return setUp(level, player, clearOfVillage);
		} finally {
			starting = false;
		}
	}

	private static boolean setUp(ServerLevel level, ServerPlayer player, boolean clearOfVillage) {
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 10; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = NEAR + random.nextDouble() * (FAR - NEAR);
			BlockPos centre = BlindnessService.ground(level, Mth.floor(player.getX() + Math.cos(angle) * distance), Mth.floor(player.getZ() + Math.sin(angle) * distance));
			if (centre == null || clearOfVillage && level.isCloseToVillage(centre, VILLAGE_CLEAR)) {
				continue;
			}
			// the priest at the head, the keepers round the rest of the ring
			List<BlockPos> ring = new ArrayList<>();
			for (int i = 0; i <= KEEPERS; i++) {
				double a = Math.PI * 2.0 * i / (KEEPERS + 1);
				BlockPos spot = BlindnessService.ground(level, Mth.floor(centre.getX() + 0.5 + Math.cos(a) * RING), Mth.floor(centre.getZ() + 0.5 + Math.sin(a) * RING));
				if (spot != null && Math.abs(spot.getY() - centre.getY()) <= 1) {
					ring.add(spot);
				}
			}
			if (ring.size() < KEEPERS) {
				continue;
			}
			Unseeing priest = person(level, ring.get(0), centre, Unseeing.Look.GOUGED);
			if (priest == null) {
				return false;
			}
			priest.setElder(true);
			priest.setPriest(true);
			priest.getAttribute(Attributes.MAX_HEALTH).setBaseValue(PRIEST_HEALTH);
			priest.setHealth((float) PRIEST_HEALTH);
			priest.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHEARS));
			priest.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			List<Unseeing> keepers = new ArrayList<>();
			for (int i = 1; i < ring.size(); i++) {
				Unseeing keeper = person(level, ring.get(i), centre, random.nextBoolean() ? Unseeing.Look.BLINDFOLD : Unseeing.Look.GOUGED);
				if (keeper != null) {
					keepers.add(keeper);
				}
			}
			List<Unseeing> taken = new ArrayList<>();
			for (int i = 0; i < TAKEN; i++) {
				BlockPos at = BlindnessService.ground(level, centre.getX() + (i == 0 ? 0 : 1), centre.getZ());
				Unseeing one = person(level, at == null ? centre : at, ring.get(0), Unseeing.Look.FOLLOWER);
				if (one != null) {
					one.setPose(Pose.CROUCHING);
					taken.add(one);
				}
			}
			if (taken.isEmpty()) {
				priest.discard();
				keepers.forEach(Unseeing::discard);
				return false;
			}
			for (int i = 0; i < CANDLE_COUNT; i++) {
				double a = Math.PI * 2.0 * i / CANDLE_COUNT;
				BlindnessService.candle(level, centre.offset(Mth.floor(Math.cos(a) * CANDLES), 0, Mth.floor(Math.sin(a) * CANDLES)));
			}
			RITES.add(new Rite(level, centre, priest, keepers, taken));
			return true;
		}
		return false;
	}

	/** The ring wakes: the keepers go for {@code by}. */
	private static void wake(Rite rite, LivingEntity by) {
		for (Unseeing keeper : rite.keepers) {
			if (keeper.isAlive()) {
				keeper.setNoAi(false);
				if (!(by instanceof Unseeing)) {
					keeper.setTarget(by);
				}
			}
		}
		if (!rite.woken) {
			rite.woken = true;
			say(rite, rite.priest, "message.jaymospowers.blindness.midnight.woken");
		}
	}

	/** One tick of a rite; false when it's over. */
	private static boolean step(Rite rite) {
		ServerLevel level = rite.level;
		rite.taken.removeIf(one -> !one.isAlive());
		if (rite.taken.isEmpty()) {
			return false;
		}
		int age = rite.age++;
		if (age < RITE_TICKS && !standing(rite.priest)) {
			broken(rite);
			return false;
		}
		Vec3 floor = Vec3.atBottomCenterOf(rite.centre).add(0.0, 0.1, 0.0);
		if (age < RITE_TICKS && age % SHOW_EVERY == 0) {
			// the hush's edge, and the sigil under the kneeling ones, going from grey to blood as the chant runs
			MagicFx.ring(level, floor, (float) HUSH_RADIUS, HUSH_COLOR);
			int color = blend(HUSH_COLOR, BLOOD_COLOR, (float) age / RITE_TICKS);
			MagicFx.sigil(level, floor, new Vec3(0.0, 1.0, 0.0), (float) (1.5 + 1.5 * age / RITE_TICKS), color, SHOW_EVERY + 5);
		}
		if (age > 0 && age < RITE_TICKS && age % CHANT == 0) {
			int line = age / CHANT;
			Unseeing speaker = line % 2 == 0 || rite.keepers.isEmpty() ? rite.priest : rite.keepers.get((line / 2) % rite.keepers.size());
			say(rite, speaker.isAlive() ? speaker : rite.priest, "message.jaymospowers.blindness.midnight.chant." + line);
			level.playSound(null, rite.centre, SoundEvents.AMBIENT_CAVE.value(), SoundSource.NEUTRAL, 0.8F, 0.5F);
		}
		if (age == RITE_TICKS) {
			say(rite, rite.priest, "message.jaymospowers.blindness.midnight.cut");
			for (Unseeing one : rite.taken) {
				level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 1.0F, 0.6F);
				level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 0.7F);
				one.setLook(Unseeing.Look.GOUGED);
				one.setPose(Pose.STANDING);
			}
			MagicFx.blast(level, floor, (float) RING, BLOOD_COLOR);
			for (ServerPlayer watcher : level.getEntitiesOfClass(ServerPlayer.class, new AABB(rite.centre).inflate(WATCH))) {
				if (!watcher.isSpectator() && !watcher.isCreative() && !BlindnessDevotion.devout(watcher)) {
					watcher.addEffect(new MobEffectInstance(MobEffects.DARKNESS, HALF_BLIND, 0));
				}
			}
		}
		if (age > RITE_TICKS && age < RITE_TICKS + BLEED && age % 10 == 0) {
			rite.taken.forEach(one -> BladeBlood.drip(level, one, 0.85, true));
		}
		if (age == RITE_TICKS + BLEED) {
			say(rite, rite.taken.get(0), "message.jaymospowers.blindness.midnight.thanks");
		}
		return age < END_AT;
	}

	/** The priest is down before the cut: the keepers turn on whoever did it, and the kneeling ones go home with their eyes. */
	private static void broken(Rite rite) {
		ServerLevel level = rite.level;
		LivingEntity by = rite.priest.getLastHurtByMob();
		say(rite, rite.taken.get(0), "message.jaymospowers.blindness.midnight.broken");
		if (by != null) {
			wake(rite, by);
		}
		for (Unseeing one : rite.taken) {
			Villager freed = net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
			if (freed == null) {
				continue;
			}
			freed.snapTo(one.getX(), one.getY(), one.getZ(), one.getYRot(), 0.0F);
			one.discard();
			level.addFreshEntity(freed);
			level.sendParticles(MagicFx.mote(HUSH_COLOR, 1.0F), freed.getX(), freed.getY() + 1.0, freed.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		}
		rite.taken.clear();
		level.playSound(null, rite.centre, SoundEvents.CANDLE_EXTINGUISH, SoundSource.NEUTRAL, 1.0F, 0.8F);
		if (by instanceof ServerPlayer player) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.blindness.midnight.freed").withStyle(ChatFormatting.GRAY));
		}
	}

	private static int blend(int from, int to, float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		int r = (int) Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF);
		int g = (int) Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF);
		int b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
		return r << 16 | g << 8 | b;
	}

	/** A line from {@code speaker} to everyone within {@link #HEAR} blocks. */
	private static void say(Rite rite, Unseeing speaker, String key) {
		Component line = Component.translatable("message.jaymospowers.blindness.service.says", speaker.getDisplayName(), Component.translatable(key))
			.withStyle(ChatFormatting.GRAY);
		for (ServerPlayer player : rite.level.getEntitiesOfClass(ServerPlayer.class, new AABB(rite.centre).inflate(HEAR))) {
			player.sendSystemMessage(line);
		}
	}

	/** Lets one of a rite's people go about their own business round the spot. */
	private static void release(Unseeing one) {
		one.setNoAi(false);
		one.setPose(Pose.STANDING);
		one.removeTag(TAG);
	}

	/** A still one of the Unseeing at {@code at}, facing {@code centre} (not a service's: its own tag only). */
	private static @Nullable Unseeing person(ServerLevel level, BlockPos at, BlockPos centre, Unseeing.Look look) {
		Unseeing one = Unseeing.TYPE.create(level, EntitySpawnReason.EVENT);
		if (one == null) {
			return null;
		}
		one.addTag(TAG);
		one.setNoAi(true);
		double dx = centre.getX() - at.getX(), dz = centre.getZ() - at.getZ();
		float yaw = dx == 0 && dz == 0 ? level.getRandom().nextFloat() * 360.0F : (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		one.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		one.setYHeadRot(yaw);
		one.setYBodyRot(yaw);
		one.setLook(look);
		one.setHomeTo(centre, BlindnessService.HOME_RANGE);
		level.addFreshEntity(one);
		return one;
	}

}
