package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

/**
 * Agnoia, the druids' island (VarunaLLC's map, built by Chloriz), by Andy's picks of 2026-12-24: "sylvan druids quietly live
 * there"; they let you stay and heal you if you harm no tree or beast there. Cut one or strike the other (or a druid), and the
 * mist comes down: you are set on the open sea in a boat, and for {@value #DAYS} days whoever comes near again only finds the
 * same mist. There is one in the world and nobody can say where ({@link FarPlaces}).
 */
final class Agnoia implements FarSites.Keeper {
	static final String NAME = "agnoia";
	private static final List<String> QUARTERS = List.of("agnoia_nw", "agnoia_ne", "agnoia_sw", "agnoia_se");
	private static final String DRUID = "agnoia_druid";
	static final int DRUIDS = 4, DAYS = 10;
	/** How near one must be to a druid to be tended, and how far past the island the mist lies (blocks). */
	private static final double TEND = 24.0, MIST = 24.0;
	/** How far from its middle whoever is put out is left (blocks). */
	static final double OUT = 270.0;
	private static final long LINE_GAP = 20L * 90;
	private static final int LINES = 3;

	/** On a player who did harm there: the day the mist lets them through again. */
	static final AttachmentType<Long> SHUT = AttachmentRegistry.create(JaymosKingdoms.id("agnoia_shut"), builder -> builder.persistent(Codec.LONG).copyOnDeath());
	private static final java.util.Map<java.util.UUID, Long> SAID = new java.util.HashMap<>();

	static void register() {
		Agnoia keeper = new Agnoia();
		QUARTERS.forEach(q -> FarSites.keep(q, keeper));
		FarFolk.role(DRUID, (level, p, who, role) -> FarFolk.say(level, who, p, "agnoia.druid", LINES * 2));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SAID.clear());
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (player instanceof ServerPlayer p && level instanceof ServerLevel here && tree(state) && on(here, p)) {
				harmed(here, p);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((hurt, source, base, taken, blocked) -> {
			if (hurt.level() instanceof ServerLevel level && source.getEntity() instanceof ServerPlayer p && beast(hurt) && on(level, hurt)) {
				harmed(level, p);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (dead.level() instanceof ServerLevel level && source.getEntity() instanceof ServerPlayer p && beast(dead) && on(level, dead)) {
				harmed(level, p);
			}
		});
	}

	private static boolean tree(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(BlockTags.SAPLINGS);
	}

	private static boolean beast(LivingEntity e) {
		return e instanceof Animal || DRUID.equals(FarFolk.roleOf(e));
	}

	private static boolean on(ServerLevel level, Entity e) {
		return level == level.getServer().overworld() && FarSites.all(level.getServer()).values().stream().anyMatch(s -> s.name().startsWith(NAME) && s.inside(e));
	}

	static boolean shut(ServerPlayer p) {
		return p.getAttachedOrElse(SHUT, -1L) > Production.day(p.level().getServer());
	}

	/** {@code p} has done harm there: out, and no way back for a while. */
	static void harmed(ServerLevel level, ServerPlayer p) {
		if (p.isCreative() || p.isSpectator() || shut(p)) {
			return;
		}
		p.setAttached(SHUT, Production.day(level.getServer()) + DAYS);
		List<Villager> near = FarFolk.near(level, p, DRUID, 48.0);
		if (!near.isEmpty()) {
			FarFolk.say(level, near.getFirst(), p, "agnoia.out", LINES);
		}
		p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200, 0, true, false, false));
	}

	@Override
	public FarSites.Site settle(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
		List<BlockPos> beds = FarSites.beds(level, site, site.middle());
		for (int i = 0; i < DRUIDS; i++) {
			Villager v = FarSites.lodge(level, beds, i, site.middle(), DRUID, i % 2 == 0 ? VillagerProfession.CLERIC : VillagerProfession.FARMER, i % 2 == 0);
			if (v != null) {
				VillagerHeritage.born(v, Heritage.Kind.SYLVAN, null);
			}
		}
		return site;
	}

	@Override
	public void live(ServerLevel level, String key, FarSites.Site site, List<ServerPlayer> here, long now) {
		for (ServerPlayer p : here) {
			if (shut(p) && !p.isCreative()) {
				if (site.around().inflate(MIST).contains(p.position())) {
					putOut(level, p);
				}
			} else if (site.inside(p)) {
				FarPlaces.learn(p, NAME);
				tend(level, p, now);
			}
		}
	}

	/** A druid near sees to whatever ails {@code p}, and now and then has a quiet word. */
	private static void tend(ServerLevel level, ServerPlayer p, long now) {
		List<Villager> near = FarFolk.near(level, p, DRUID, TEND).stream().filter(v -> !v.isSleeping() && !Downed.isDowned(v)).toList();
		if (near.isEmpty()) {
			return;
		}
		boolean hurt = p.getHealth() < p.getMaxHealth();
		if (hurt) {
			p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1, true, false, true));
		}
		if (now - SAID.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) >= LINE_GAP && near.getFirst().distanceToSqr(p) < 144.0) {
			SAID.put(p.getUUID(), now);
			FarFolk.say(level, near.getFirst(), p, hurt ? "agnoia.heal" : "agnoia.stay", LINES);
		}
	}

	/** The mist takes {@code p}, and whatever they sail in, back out on the open sea the way they came. */
	static void putOut(ServerLevel level, ServerPlayer p) {
		BlockPos middle = Lone.find(level, JaymosKingdoms.id("agnoia_nw"));
		if (middle == null) {
			return;
		}
		p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, true, false, false));
		double way = Math.atan2(p.getZ() - middle.getZ(), p.getX() - middle.getX());
		for (int i = 0; i < 8; i++) {
			double a = way + (i % 2 == 0 ? i : -i) * 0.2;
			BlockPos to = new BlockPos((int)(middle.getX() + Math.cos(a) * OUT), level.getSeaLevel() - 1, (int)(middle.getZ() + Math.sin(a) * OUT));
			// (its chunk is made if it must be: a player is about to stand in it)
			level.getChunk(to);
			if (!level.getFluidState(to).is(FluidTags.WATER) || !level.getBlockState(to.above()).isAir()) {
				continue;
			}
			Entity craft = p.getRootVehicle();
			Vec3 at = new Vec3(to.getX() + 0.5, to.getY() + 1.0, to.getZ() + 0.5);
			if (craft == p) {
				Entity boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.EVENT);
				p.teleportTo(at.x, at.y, at.z);
				if (boat != null) {
					boat.snapTo(at.x, at.y, at.z, p.getYRot(), 0.0F);
					level.addFreshEntity(boat);
					p.startRiding(boat, true, false);
				}
			} else {
				craft.teleportTo(at.x, at.y, at.z);
			}
			level.playSound(null, to, SoundEvents.AMBIENT_UNDERWATER_EXIT, SoundSource.AMBIENT, 1.0F, 0.6F);
			p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.agnoia.mist"));
			return;
		}
	}
}
