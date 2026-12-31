package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.Vampires;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The blood witch at a haunted castle's court ({@link CastleCourts}), who has Ochre Avarice, one of Jaymo's Powers' nine sigil wreaths
 * ({@code wreaths.WreathKeepers}). There's one in the world: at the first of the vampires' castles anybody comes to while the wreath is still
 * hers. She keeps by the throne, alive, and the court leaves her be. By day she's nobody's trouble who isn't hers; by night she goes, as the
 * court does, for whoever of the living is inside its walls. She fights as every blood witch does ({@link Casters}), and with the wreath.
 * <ul>
 * <li>Killed by a player, the wreath is that player's, and no other ever comes.</li>
 * <li>Killed by anybody else, another has it, and comes to the court.</li>
 * <li>Her court put down round her, she's gone with it, wreath and all, and turns up at the next.</li>
 * </ul>
 * She's never on the realm's roster: nobody's hired in her place. Needs Minecraft Comes Alive and Powers.
 */
public final class CourtWitch {
	private static final String TAG = "jaymoskingdoms_court_witch", WREATH = "AVARICE";
	/** Somebody this near the throne brings her out (blocks), and she's looked for this many times before she's held to be gone for good. */
	private static final double NEAR = 64.0;
	private static final int LOOKS = 4, HOME = 8;

	/** Who she is, and whose court she's at. */
	record Here(UUID who, int court) {
		static final Codec<Here> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("who").forGetter(Here::who),
			Codec.INT.fieldOf("court").forGetter(Here::court)).apply(i, Here::new));
	}

	/** On the overworld: the one there is. */
	static final AttachmentType<Here> HERE = AttachmentRegistry.create(JaymosKingdoms.id("court_witch"), builder -> builder.persistent(Here.CODEC));

	private static int missed;

	private CourtWitch() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (is(entity)) {
				// (one who was out of sight when another took her place)
				level.getServer().execute(() -> {
					Here here = level.getServer().overworld().getAttached(HERE);
					if (!entity.isRemoved() && (here == null || !here.who().equals(entity.getUUID()))) {
						entity.discard();
					}
				});
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> missed = 0);
	}

	public static boolean is(Entity e) {
		return e.entityTags().contains(TAG);
	}

	/** Every five seconds with somebody about {@code f}'s court, a haunted castle's that still stands: she's there, if she's anywhere. */
	static void tend(ServerLevel level, Faction f) {
		BlockPos throne = Crowns.throne(level.getServer(), f);
		if (!McaCompat.LOADED || !Raids.playerNear(level, throne, NEAR) || !level.isPositionEntityTicking(throne) || !PowersCompat.wreathKept(level.getServer(), WREATH)) {
			return;
		}
		Here here = level.getAttached(HERE);
		if (here != null) {
			if (here.court() != f.id() && CastleCourts.vampires(level.getServer(), Factions.get(level.getServer(), here.court()))) {
				return;
			}
			if (here.court() == f.id()) {
				if (level.getEntity(here.who()) instanceof PathfinderMob her && her.isAlive()) {
					missed = 0;
					// (nothing if she has it on already)
					PowersCompat.wreathOn(her, WREATH);
					return;
				}
				if (++missed < LOOKS) {
					return;
				}
			}
		}
		missed = 0;
		come(level, f, throne);
	}

	/** She comes to {@code f}'s court, by {@code throne}; null if she can't. */
	static @Nullable PathfinderMob come(ServerLevel level, Faction f, BlockPos throne) {
		PathfinderMob her = McaBridge.courtWitch(level, f.id(), beside(level, throne), throne, HOME, TAG,
			who -> level.setAttached(HERE, new Here(who, f.id())));
		if (her != null) {
			her.setAttached(CastleCourts.COURTIER, f.id());
			PowersCompat.wreathOn(her, WREATH);
		}
		return her;
	}

	/** A free spot on the floor by {@code throne}, never the roof over it; the throne's own with none. */
	private static Vec3 beside(ServerLevel level, BlockPos throne) {
		for (int r = 1; r <= 4; r++) {
			for (BlockPos p : BlockPos.betweenClosed(throne.offset(-r, -1, -r), throne.offset(r, 1, r))) {
				if (Math.max(Math.abs(p.getX() - throne.getX()), Math.abs(p.getZ() - throne.getZ())) == r && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
					&& level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
					&& level.getFluidState(p).isEmpty()) {
					return Vec3.atBottomCenterOf(p);
				}
			}
		}
		return Vec3.atBottomCenterOf(throne);
	}

	/** Whether {@code mob} is her and goes for {@code e}: somebody the court would hunt, by night, inside its walls. */
	static boolean hunts(PathfinderMob mob, LivingEntity e) {
		return is(mob) && mob.level() instanceof ServerLevel level && Vampires.about(level.getServer(), level.getOverworldClockTime()) && CastleCourts.still(level, mob, e);
	}

	/** (from {@link Casters}) {@code mob} is fighting {@code foe}: hers is the wreath's fight too. */
	static void fights(PathfinderMob mob, LivingEntity foe) {
		if (is(mob)) {
			PowersCompat.wreathAgainst(mob, foe);
		}
	}
}
