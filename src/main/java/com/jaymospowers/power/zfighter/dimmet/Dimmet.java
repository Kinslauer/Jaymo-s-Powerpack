package com.jaymospowers.power.zfighter.dimmet;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.BlackShell;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.web.Taken;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Dimmet (Andy's picks, 2026-12-29: "Its people put out every fire they had and have not raised their voices since"): the one world near the
 * Black Reef that's still alive, because the Reef doesn't know it's there. It's on nobody's map. One of the lost, let go on the Reef,
 * tells whoever freed them where it is, or you can fly near enough to notice it.
 * <ul>
 * <li>There's no light on it at all: dark hills, a dead wood, and one village with wool over its windows ({@link DimmetLand},
 * {@link DimmetVillage}). There's air to breathe.</li>
 * <li>Its people whisper ({@link DimmetTalk}). They'll beg you to put out a light you carry, and a light left burning by the village is
 * seen from the Reef: drakes come for whoever is under it, and can take somebody.</li>
 * <li>Once the King is finished they light every lamp they have, ring the bell, and thank whoever comes.</li>
 * </ul>
 */
public final class Dimmet {
	// ---- tuning ----
	/** Where it hangs, under the Reef and off to one side, and how big it is (blocks). */
	public static final Vec3 CENTRE = Hollow.REEF.add(1600.0, -1100.0, 1900.0);
	public static final double RADIUS = 260.0;
	/** Fly this near it and you've found it (blocks). */
	private static final double FOUND = 1300.0;
	/** How many live there, how near a player has to be for them to be about, and how far from the middle they stray (blocks). */
	private static final int FOLK_MOST = 10;
	private static final double ABOUT = 96.0, STRAYS = 26.0;
	/** They notice a light carried this near one of them, and one burning this near the middle (blocks); how bright either has to be. */
	private static final double NOTICES = 14.0, SEEN = 44.0;
	private static final int BRIGHT = 8, LOOKS_EVERY = 6;
	/** How long a light burns before the Reef has seen it, how long after that before it can again, and how long what comes stays (ticks). */
	private static final int BURNS = 600, RESTS = 6000, STAYS = 1200;
	/** How often somebody whispers something to you, and how near you have to be to hear (ticks, blocks). */
	private static final int WHISPERS = 500, BEGS = 160;
	private static final double HEARS = 7.0;
	private static final int GREY = 0xFF8E8A98, PALE = 0xFFFFF0C8, LAMP = 0xFFC860;
	static final int BARKS = 6, FREE_BARKS = 4, BEGGING = 3, NAMES = 10;

	/** On somebody who lives there, and on the one who speaks for them. */
	static final String TAG = "jaymospowers_dimmet", ELDER = "jaymospowers_dimmet_elder";

	/** On a player: they know where it is. Their own game is told, for their map and the marks on the glass. */
	public static final AttachmentType<Boolean> CHARTED = AttachmentRegistry.create(JaymosPowers.id("dimmet_charted"),
		b -> b.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
	/** On a player: they've been thanked. */
	static final AttachmentType<Boolean> THANKED = AttachmentRegistry.create(JaymosPowers.id("dimmet_thanked"), b -> b.persistent(Codec.BOOL).copyOnDeath());
	/** On its level: how many of its people have been put there, whether its lamps are lit, how long a light has burnt, and till when it isn't looked for. */
	private static final AttachmentType<Integer> FOLK = AttachmentRegistry.create(JaymosPowers.id("dimmet_folk"), b -> b.persistent(Codec.INT));
	private static final AttachmentType<Boolean> LIT = AttachmentRegistry.create(JaymosPowers.id("dimmet_lit"), b -> b.persistent(Codec.BOOL));

	private static int burnt;
	private static long quiet, begged;

	private Dimmet() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("dimmet_land"), DimmetGenerator.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Dimmet::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			burnt = 0;
			quiet = begged = 0L;
		});
		Taken.FREED.add((mob, by) -> {
			if (by != null && ReefWorld.is(mob.level()) && !charted(by)) {
				ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.dimmet.told"), PALE, 24.0);
				chart(by);
			}
		});
	}

	public static boolean is(Level level) {
		return level.dimension() == ZFighterSpace.DESTS[ZFighterSpace.DIMMET].level();
	}

	public static boolean lives(Entity entity) {
		return entity.entityTags().contains(TAG);
	}

	// ---------------------------------------------------------------- knowing where it is

	public static boolean charted(Player player) {
		return player.getAttachedOrElse(CHARTED, false);
	}

	/** Marks it on {@code player}'s map; true if it was new. */
	public static boolean chart(ServerPlayer player) {
		if (charted(player)) {
			return false;
		}
		player.setAttached(CHARTED, true);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.dimmet.charted").withStyle(ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CANDLE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	// ---------------------------------------------------------------- every second

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space != null) {
			for (ServerPlayer player : space.players()) {
				if (player.position().distanceToSqr(CENTRE) < FOUND * FOUND) {
					chart(player);
				}
			}
		}
		ServerLevel level = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.DIMMET].level());
		if (level == null || level.players().isEmpty()) {
			burnt = 0;
			return;
		}
		Vec3 middle = Vec3.atBottomCenterOf(DimmetVillage.BELL);
		boolean near = false;
		for (ServerPlayer player : level.players()) {
			chart(player);
			near |= !player.isSpectator() && player.position().distanceToSqr(middle) < ABOUT * ABOUT;
		}
		if (!near || !level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.containing(DimmetVillage.BELL).pack())) {
			burnt = 0;
			return;
		}
		comes(level);
		boolean free = BlackShell.finished(server);
		if (free && !level.getAttachedOrElse(LIT, false)) {
			lit(level);
		}
		List<Mob> folk = folk(level);
		for (Mob one : folk) {
			if (one.position().distanceToSqr(middle) > STRAYS * STRAYS && !Taken.is(one)) {
				one.getNavigation().moveTo(middle.x, middle.y, middle.z, 0.6);
			}
		}
		if (!free) {
			lights(level, folk);
		}
		if (level.getRandom().nextInt(WHISPERS / 20) == 0) {
			whisper(folk, free);
		}
	}

	/** Its people, those about now. */
	static List<Mob> folk(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, new AABB(DimmetVillage.BELL).inflate(ABOUT), mob -> mob.isAlive() && lives(mob));
	}

	/** They're put there the first time anybody comes near, one a second (MCA's people aren't cheap to make), and never again. */
	private static void comes(ServerLevel level) {
		int there = level.getAttachedOrElse(FOLK, 0);
		if (there >= FOLK_MOST) {
			return;
		}
		BlockPos at = there == 0 ? DimmetVillage.FIRE.offset(2, 0, 3) : there <= DimmetVillage.HOUSES ? DimmetVillage.house(there - 1) : DimmetVillage.FIRE.offset(-2, 0, 3);
		if (person(level, at, there) != null) {
			level.setAttached(FOLK, there + 1);
		}
	}

	/** Person {@code which} of them, at {@code at}: MCA's own, or without it a villager. */
	private static @Nullable LivingEntity person(ServerLevel level, BlockPos at, int which) {
		Vec3 spot = Vec3.atBottomCenterOf(at);
		String name = "entity.jaymospowers.dimmet." + which % NAMES;
		LivingEntity one = ZFighterNpcs.villager(level, spot, level.getRandom().nextFloat() * 360.0F, TAG, name, which % 2 == 0);
		if (one == null) {
			Mob plain = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
			if (plain == null) {
				return null;
			}
			plain.snapTo(spot.x, spot.y, spot.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
			plain.addTag(TAG);
			plain.setCustomName(Component.translatable(name));
			if (!level.addFreshEntity(plain)) {
				return null;
			}
			one = plain;
		}
		if (which == 0) {
			one.addTag(ELDER);
		}
		if (one instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		return one;
	}

	private static void whisper(List<Mob> folk, boolean free) {
		for (Mob one : folk) {
			if (!Taken.is(one) && one.level().getNearestPlayer(one, HEARS) != null) {
				int which = one.getRandom().nextInt(free ? FREE_BARKS : BARKS);
				ZFighterKingdoms.say(one, Component.translatable("talk.jaymospowers.dimmet." + (free ? "free_bark." : "bark.") + which), free ? PALE : GREY, free ? 16.0 : HEARS + 2.0);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- lights

	/** Whether {@code stack} gives light when it's carried. */
	static boolean shines(ItemStack stack) {
		return stack.is(Items.LAVA_BUCKET) || stack.getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().getLightEmission() >= BRIGHT;
	}

	public static boolean carries(Player player) {
		return shines(player.getMainHandItem()) || shines(player.getOffhandItem()) || player.isOnFire();
	}

	/** A light burning by the village, or null. */
	private static @Nullable BlockPos burning(ServerLevel level) {
		for (int x = -DimmetVillage.REACH; x <= DimmetVillage.REACH; x += LOOKS_EVERY) {
			for (int z = -DimmetVillage.REACH; z <= DimmetVillage.REACH; z += LOOKS_EVERY) {
				BlockPos at = new BlockPos(x, DimmetVillage.FLOOR + 1, z);
				if (level.getBrightness(LightLayer.BLOCK, at) >= BRIGHT) {
					return at;
				}
			}
		}
		return null;
	}

	/** They beg you to put it out. If nobody does, the Reef sees it, and something comes. */
	private static void lights(ServerLevel level, List<Mob> folk) {
		long now = level.getGameTime();
		BlockPos lamp = burning(level);
		Vec3 at = lamp == null ? null : Vec3.atCenterOf(lamp);
		for (ServerPlayer player : level.players()) {
			if (at == null && !player.isSpectator() && carries(player) && player.position().distanceTo(Vec3.atBottomCenterOf(DimmetVillage.BELL)) < SEEN) {
				at = player.position();
			}
		}
		if (at == null) {
			burnt = Math.max(0, burnt - 40);
			return;
		}
		if (now >= begged) {
			Mob first = null;
			for (Mob one : folk) {
				if (!Taken.is(one) && (first == null || one.distanceToSqr(at) < first.distanceToSqr(at)) && level.getNearestPlayer(one, NOTICES) != null) {
					first = one;
				}
			}
			if (first != null) {
				begged = now + BEGS;
				ZFighterKingdoms.say(first, Component.translatable("talk.jaymospowers.dimmet.out." + level.getRandom().nextInt(BEGGING)), GREY, NOTICES + 4.0);
				first.getLookControl().setLookAt(at);
			}
		}
		if (now < quiet) {
			return;
		}
		burnt += 20;
		if (burnt >= BURNS) {
			burnt = 0;
			quiet = now + RESTS;
			seen(level, at);
		}
	}

	/** (For operators.) Puts {@code player} down on it, by the village. */
	public static boolean visit(ServerPlayer player) {
		ServerLevel level = player.level().getServer().getLevel(ZFighterSpace.DESTS[ZFighterSpace.DIMMET].level());
		if (level == null) {
			return false;
		}
		BlockPos at = DimmetVillage.FIRE.south(4);
		player.stopRiding();
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), 180.0F, 0.0F, true);
		return true;
	}

	/** The Reef has seen a light at {@code at}. */
	public static void seen(ServerLevel level, Vec3 at) {
		level.playSound(null, at.x, at.y + 20.0, at.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0F, 0.6F);
		ReefWorld.hunts(level, at, STAYS);
		if (level.getRandom().nextBoolean()) {
			ReefWorld.hunts(level, at, STAYS);
		}
	}

	/** There's nothing left to hide from: the wool comes down, every lamp is lit, and the bell is rung. */
	static void lit(ServerLevel level) {
		level.setAttached(LIT, true);
		DimmetVillage.light(level);
		Vec3 bell = Vec3.atCenterOf(DimmetVillage.BELL);
		for (int i = 0; i < 3; i++) {
			level.playSound(null, bell.x, bell.y, bell.z, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, 0.9F + i * 0.05F);
		}
		MagicFx.ring(level, bell, new Vec3(0.0, 1.0, 0.0), 26.0F, LAMP, 40);
	}
}
