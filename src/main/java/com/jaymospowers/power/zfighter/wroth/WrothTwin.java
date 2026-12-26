package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The other one of you (Andy's picks): in our world a good person has the face of the Vile soul born in the {@link Wroth}, and
 * lives in the first of our towns that one comes to, loved by everybody there.
 * <ul>
 * <li><b>Kill them</b> with nobody told, and their life's yours: the whole town takes you for them, till somebody notices. The
 * longer you stay the likelier, and hurting anybody there is noticed at once.</li>
 * <li><b>Leave them</b>, and one day, once you've done enough, they come to stop you. They're as good as you are.</li>
 * </ul>
 */
public final class WrothTwin {
	// ---- tuning ----
	private static final long DAY = 24000L;
	/** They live where the player first comes this near a town, and are let be by a second look every so often (ticks). */
	private static final int LOOKS_EVERY = 100;
	/** How fond everyone is of them, and how they take it when they know (MCA's hearts). */
	private static final int LOVED = 70, KNOWN = -160;
	/** Whether somebody notices, each day you live their life. */
	private static final float NOTICED = 0.12F;
	/** They come to stop you no sooner than this after you first saw them, once the urge has had its way this often, and again this long after a fight they walked away from. */
	private static final long COMES = 12 * DAY, AGAIN = 6 * DAY;
	private static final int ENOUGH = 2;
	private static final double HEALTH = 90.0, FROM = 22.0, QUITS = 64.0;
	private static final float BLOW = 9.0F;
	private static final int STAYS = 4800, LINES = 3, COLOR = 0xFFE8F0FF;

	/** Their state: not met with yet, living there, dead with you in their place, found out, or gone for good. */
	static final int UNMET = 0, LIVES = 1, YOURS = 2, KNOWN_OF = 3, GONE = 4;

	record Twin(int state, BlockPos home, String body, long since) {
		static final Twin NONE = new Twin(UNMET, BlockPos.ZERO, "", 0L);
		static final Codec<Twin> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("state", UNMET).forGetter(Twin::state),
			BlockPos.CODEC.optionalFieldOf("home", BlockPos.ZERO).forGetter(Twin::home),
			Codec.STRING.optionalFieldOf("body", "").forGetter(Twin::body),
			Codec.LONG.optionalFieldOf("since", 0L).forGetter(Twin::since)).apply(i, Twin::new));

		Twin at(int state, long since) {
			return new Twin(state, this.home, this.body, since);
		}
	}

	/** On the Vile soul: the other one of them. */
	public static final AttachmentType<Twin> TWIN = AttachmentRegistry.create(JaymosPowers.id("wroth_twin"), b -> b.persistent(Twin.CODEC).copyOnDeath());
	/** On one who's come to stop them ({@code WrothSoul.TWIN_TAG} in Kingdoms has the same). */
	private static final String TAG = "jaymospowers_wroth_twin";

	private record Fight(PathfinderMob mob, int until) {
	}

	private static final Map<UUID, Fight> FIGHTS = new HashMap<>();

	private WrothTwin() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> died(entity, source.getEntity()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// anybody of the town they're living in sees who that was
			if (source.getEntity() instanceof ServerPlayer player && WrothUrge.person(entity) && player.hasAttached(TWIN)) {
				Twin twin = player.getAttached(TWIN);
				if (twin.state() == YOURS && entity.distanceToSqr(Vec3.atCenterOf(twin.home())) < 80.0 * 80.0) {
					known(player, twin);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FIGHTS.clear());
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 5 == 0) {
			FIGHTS.entrySet().removeIf(e -> fights(server, e.getKey(), e.getValue(), now));
		}
		if (now % LOOKS_EVERY != 0) {
			return;
		}
		long time = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.hasAttached(WrothUrge.URGE) || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			Twin twin = player.getAttachedOrElse(TWIN, Twin.NONE);
			switch (twin.state()) {
				case UNMET -> settles(player, time);
				case LIVES -> {
					if (time - twin.since() > COMES && WrothUrge.had(player) >= ENOUGH && !FIGHTS.containsKey(player.getUUID())) {
						comes(player, twin, now);
					}
				}
				case YOURS -> {
					if (time % DAY < LOOKS_EVERY && player.level().dimension() == Level.OVERWORLD && player.distanceToSqr(Vec3.atCenterOf(twin.home())) < 96.0 * 96.0
						&& player.getRandom().nextFloat() < NOTICED) {
						known(player, twin);
					}
				}
				default -> {
				}
			}
		}
	}

	/** The first town of ours they come to is where the other one lives. */
	private static void settles(ServerPlayer player, long time) {
		ServerLevel level = player.level();
		if (level.dimension() != Level.OVERWORLD
			|| !(KingdomsCompat.call("WrothSoul", "town", new Class<?>[] {ServerLevel.class, BlockPos.class}, null, level, player.blockPosition()) instanceof BlockPos town)) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(town);
		if (KingdomsCompat.call("WrothSoul", "twin", new Class<?>[] {ServerPlayer.class, ServerLevel.class, Vec3.class, boolean.class}, null, player, level, at, false)
			instanceof LivingEntity body) {
			player.setAttached(TWIN, new Twin(LIVES, town, body.getStringUUID(), time));
		}
	}

	private static void died(LivingEntity dead, @Nullable Entity by) {
		if (!(dead.level() instanceof ServerLevel level)) {
			return;
		}
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			Twin twin = player.getAttached(TWIN);
			if (twin == null || twin.state() != LIVES || !twin.body().equals(dead.getStringUUID())) {
				continue;
			}
			long time = level.getServer().overworld().getGameTime();
			FIGHTS.remove(player.getUUID());
			if (by == player && !dead.entityTags().contains(TAG)) {
				// nobody's told. The town takes you for them
				player.setAttached(TWIN, twin.at(YOURS, time));
				loved(player, twin, LOVED);
				WrothHunted.held(player, WrothHunted.TWIN);
				level.playSound(null, dead.getX(), dead.getY(), dead.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 2.0F, 0.6F);
			} else {
				player.setAttached(TWIN, twin.at(GONE, time));
			}
		}
	}

	private static void loved(ServerPlayer player, Twin twin, int hearts) {
		KingdomsCompat.call("WrothSoul", "hearts", new Class<?>[] {ServerLevel.class, BlockPos.class, ServerPlayer.class, int.class}, null,
			player.level().getServer().overworld(), twin.home(), player, hearts);
	}

	/** Somebody's looked twice. */
	private static void known(ServerPlayer player, Twin twin) {
		player.setAttached(TWIN, twin.at(KNOWN_OF, player.level().getServer().overworld().getGameTime()));
		loved(player, twin, KNOWN);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 3.0F, 0.7F);
	}

	// ---------------------------------------------------------------- when they come

	/** The other one comes for {@code player}, wherever in our world they are. */
	static boolean comes(ServerPlayer player, Twin twin, int now) {
		ServerLevel level = player.level();
		if (level.dimension() != Level.OVERWORLD || player.isCreative() || !level.canSeeSky(player.blockPosition())) {
			return false;
		}
		double a = player.getRandom().nextDouble() * Math.PI * 2.0;
		int x = Mth.floor(player.getX() + Math.cos(a) * FROM), z = Mth.floor(player.getZ() + Math.sin(a) * FROM);
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		if (Math.abs(y - player.getY()) > 12.0 || !level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()
			|| !(KingdomsCompat.call("WrothSoul", "twin", new Class<?>[] {ServerPlayer.class, ServerLevel.class, Vec3.class, boolean.class}, null, player, level,
				new Vec3(x + 0.5, y, z + 0.5), true) instanceof PathfinderMob mob)) {
			return false;
		}
		// (the one who lived in the town has left it)
		if (!twin.body().isEmpty() && level.getEntity(UUID.fromString(twin.body())) instanceof Entity left) {
			left.discard();
		}
		var health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH);
			mob.setHealth(mob.getMaxHealth());
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
		mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		mob.setDropChance(EquipmentSlot.CHEST, 0.0F);
		player.setAttached(TWIN, new Twin(LIVES, twin.home(), mob.getStringUUID(), level.getServer().overworld().getGameTime()));
		FIGHTS.put(player.getUUID(), new Fight(mob, now + STAYS));
		say(mob, "comes");
		return true;
	}

	private static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.wroth.twin." + what + "." + mob.getRandom().nextInt(LINES)), COLOR, 40.0);
	}

	/** A moment of it; true once it's over. */
	private static boolean fights(MinecraftServer server, UUID id, Fight fight, int now) {
		ServerPlayer player = server.getPlayerList().getPlayer(id);
		PathfinderMob mob = fight.mob();
		if (mob.isRemoved()) {
			return true;
		}
		boolean lost = player == null || !player.isAlive();
		if (lost || now > fight.until() || player.level() != mob.level() || mob.distanceTo(player) > QUITS) {
			// they've stopped you, or lost you: they go, and they'll be back
			if (lost) {
				say(mob, "won");
			}
			if (mob.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 1.0, mob.getZ(), 20, 0.4, 0.8, 0.4, 0.03);
			}
			if (player != null && player.getAttached(TWIN) instanceof Twin twin) {
				player.setAttached(TWIN, twin.at(LIVES, server.overworld().getGameTime() - COMES + AGAIN));
			}
			mob.discard();
			return true;
		}
		ZFighterPatrol.brawl((ServerLevel) mob.level(), mob, player, BLOW, 4);
		if (now % 300 == 0) {
			say(mob, "fights");
		}
		return false;
	}
}
