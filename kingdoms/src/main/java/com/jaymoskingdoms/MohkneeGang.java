package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.Mohknee;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The crimson gang (Black Panther track k6, after the Black Panther Mod's red ninja band; our own blossom folk, no Marvel
 * look). Andy: "gang from mohknee that make the trek and take what they can. stealthily."
 *
 * <p>Now and then, at night, a band of {@link #GANG_MIN} to {@link #GANG_MAX} blossom folk who made the crossing turns up
 * at a town or a camp on the home continent near a player: by the realm's den if it has one dug ({@link Underworld}: they
 * come in where its thieves drink), else on a road out of it. They are MCA villagers in blossom kosode and the ronin
 * harness in crimson ({@link Outfits#ronin}), and crooks ({@link Crooks}): they work the place quietly, lifting from a
 * neighbour's pack or a player's pocket ({@link Crooks#setAboutQuietly}, never a mugging or a fire), so whatever they
 * take is really there to take, a witness cries thief and the board posts them as any crook ({@link Bounties}), and
 * downing one gives back what they took.
 *
 * <p>They carry their arms in their pockets ({@link NpcPockets}), for anyone who searches or picks them to find: Tinkers
 * shuriken ({@link #STARS}; Jaymo's Powers' throwing stars without its Tinkering) and smoke bombs ({@link #BOMBS}).
 * Struck, they don't run: they keep their distance and throw a star every {@link #STAR_GAP} ticks while they have one,
 * and close-pressed or hurt they throw a bomb down at their own feet, vanish in its smoke and slip away. When the stars
 * are gone they run. At first light they leave the way they came and are gone, with what they took.
 */
public final class MohkneeGang {
	// ================================================================================================================
	// Tuning
	/** How many come together. */
	static final int GANG_MIN = 3, GANG_MAX = 4;
	/** How often players are looked over for one (ticks), the chance each time, and the least wait between two gangs (ticks: three days). */
	static final int LOOK_TICKS = 1200;
	static final float CHANCE = 0.04F;
	static final long GAP_TICKS = 72000L;
	/** They come only to a settlement within this many blocks of a player, and only from this time of night to this. */
	static final double PLAYER_RANGE = 64.0;
	static final long DUSK = 13500L, LATE = 20000L;
	/** What each carries: stars, bombs. */
	static final int STARS = 6, BOMBS = 2;
	/** How often a free one looks for a theft (ticks), and the chance each time. */
	static final int THINK_TICKS = 40;
	static final float THEFT_CHANCE = 0.3F;
	/** Fighting: how often looked over (ticks); a star at most this often (ticks), only this near and no nearer than a step. */
	static final int FIGHT_TICKS = 5, STAR_GAP = 30;
	static final double STAR_RANGE = 18.0, CLOSE = 3.5;
	/** A bomb at most this often (ticks); thrown down when a foe is within {@link #CLOSE} or they're below this share of health. */
	static final int BOMB_GAP = 200;
	static final float BOMB_HEALTH = 0.5F;
	/** A foe further than this, or this long gone, is forgotten. */
	static final double FOE_RANGE = 32.0;
	/** Leaving at dawn: they make for a spot this far off, and are gone once no player is this near, or after this long (ticks). */
	static final double LEAVE_DISTANCE = 64.0, UNSEEN = 40.0;
	static final int LEAVE_TICKS = 20 * 60;
	/** Their pace leaving, and backing off. */
	static final float WALK = 0.6F, BACK_OFF = 0.8F;
	// ================================================================================================================

	/** The entity tag on each of the gang (saved with them). */
	public static final String TAG = "jaymoskingdoms_crimson_gang";
	/** When the last gang came (game time), kept on the overworld. Saved. */
	static final AttachmentType<Long> LAST = AttachmentRegistry.create(JaymosKingdoms.id("crimson_gang_last"), b -> b.persistent(Codec.LONG));
	/** Jaymo's Powers' throwing star and smoke bomb. */
	static final Identifier STAR_ID = Identifier.fromNamespaceAndPath("jaymospowers", "throwing_star"),
		BOMB_ID = Identifier.fromNamespaceAndPath("jaymospowers", "smoke_bomb");

	/** The gang about (loaded), each one's foe, when each last threw, and who is leaving since when. */
	private static final Set<Villager> LOADED = new HashSet<>();
	private static final Map<UUID, UUID> FOES = new HashMap<>();
	private static final Map<UUID, Long> NEXT_STAR = new HashMap<>(), NEXT_BOMB = new HashMap<>(), LEAVING = new HashMap<>();

	private MohkneeGang() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && is(v)) {
				LOADED.add(v);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v) {
				LOADED.remove(v);
			}
		});
		// struck: whoever struck them is their foe (they fight back from a distance)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Villager v && is(v) && source.getEntity() instanceof LivingEntity from && from != v && !is(from)) {
				for (Villager mate : LOADED) {
					if (mate.distanceToSqr(v) <= FOE_RANGE * FOE_RANGE) {
						FOES.putIfAbsent(mate.getUUID(), from.getUUID());
					}
				}
				FOES.put(v.getUUID(), from.getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(MohkneeGang::tick);
		// (a test hook for gamemasters: a gang comes to the settlement nearest you now)
		net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
			net.minecraft.commands.Commands.literal("kingdom").then(net.minecraft.commands.Commands.literal("gang")
				.requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS))
				.executes(c -> {
					int came = summonFor(c.getSource().getPlayerOrException());
					c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Crimson gang: " + came + " came"), false);
					return came;
				}))));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			FOES.clear();
			NEXT_STAR.clear();
			NEXT_BOMB.clear();
			LEAVING.clear();
		});
	}

	/** {@code e} is one of the crimson gang. */
	public static boolean is(Entity e) {
		return e.entityTags().contains(TAG);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		ServerLevel level = server.overworld();
		if (t % LOOK_TICKS == 0) {
			look(level);
		}
		if (LOADED.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		boolean day = !night(level);
		for (Villager v : List.copyOf(LOADED)) {
			if (v.isRemoved() || !v.isAlive() || !(v.level() instanceof ServerLevel here)) {
				LOADED.remove(v);
				continue;
			}
			if (Downed.isDowned(v)) {
				continue;
			}
			if (day && !LEAVING.containsKey(v.getUUID())) {
				LEAVING.put(v.getUUID(), now);
			}
			if (t % FIGHT_TICKS == 0 && fight(here, v, now)) {
				continue;
			}
			Long leaving = LEAVING.get(v.getUUID());
			if (leaving != null) {
				if (t % 20 == 0) {
					leave(here, v, now - leaving);
				}
				continue;
			}
			if (t % THINK_TICKS == 0 && here.getRandom().nextFloat() < THEFT_CHANCE) {
				Crooks.setAboutQuietly(here, v);
			}
		}
	}

	// ---- coming over ---------------------------------------------------------------------------------------------------

	/** Now and then, at night, a gang comes to a settlement near a player on the home continent. */
	private static void look(ServerLevel level) {
		long time = level.getOverworldClockTime() % 24000L;
		if (time < DUSK || time > LATE || !McaCompat.LOADED) {
			return;
		}
		long now = level.getGameTime();
		long last = level.getAttachedOrElse(LAST, Long.MIN_VALUE / 2);
		if (now - last < GAP_TICKS) {
			return;
		}
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || Mohknee.distance(player.getX(), player.getZ()) < Mohknee.edge() || random.nextFloat() >= CHANCE) {
				continue;
			}
			Faction f = Factions.around(level.getServer(), level, player.blockPosition(), PLAYER_RANGE);
			if (f == null || f.fallen()) {
				continue;
			}
			if (arrive(level, f, random) > 0) {
				level.setAttached(LAST, now);
				return;
			}
		}
	}

	/** A gang turns up at {@code f}: by its den if it has one dug, else on a road out of it. How many came (0: nowhere to come). */
	static int arrive(ServerLevel level, Faction f, RandomSource random) {
		BlockPos at = null;
		Underworld.Den den = Underworld.builtDen(level.getServer(), f);
		if (den != null) {
			at = BlockPos.containing(DenWays.topside(level, den));
		}
		if (at == null) {
			at = Drifters.onRoad(level, f, random);
		}
		if (at == null) {
			at = Construction.standable(level, level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				f.seat().offset(random.nextInt(33) - 16, 0, random.nextInt(33) - 16)), 4);
		}
		if (!level.isPositionEntityTicking(at)) {
			return 0;
		}
		int n = GANG_MIN + random.nextInt(GANG_MAX - GANG_MIN + 1), made = 0;
		for (int i = 0; i < n; i++) {
			BlockPos spot = Construction.standable(level, at.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2), 3);
			if (make(level, Vec3.atBottomCenterOf(spot)) != null) {
				made++;
			}
		}
		if (made > 0) {
			JaymosKingdoms.LOGGER.debug("The crimson gang came to {}", f.name());
		}
		return made;
	}

	/** One of the gang, standing at {@code at}. */
	static @Nullable Villager make(ServerLevel level, Vec3 at) {
		VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NITWIT).value();
		Villager made = McaCompat.visitor(level, at, job, false);
		if (made == null) {
			return null;
		}
		made.addTag(TAG);
		made.setAttached(Crooks.CROOK, true);
		made.setPersistenceRequired();
		kosode(level, made);
		Outfits.ronin(made, DyeColor.RED);
		arm(level, made);
		LOADED.add(made);
		return made;
	}

	/** {@code villager}, one of MCA's, in a kosode of the blossom land's, and kept in it. */
	static void kosode(ServerLevel level, Villager villager) {
		if (villager instanceof VillagerEntityMCA v) {
			List<String> kosode = v.getGenetics().getGender() == Gender.FEMALE ? Uniforms.BLOSSOM_WOMEN : Uniforms.BLOSSOM_MEN;
			v.setClothes(kosode.get(level.getRandom().nextInt(kosode.size())));
			v.setClothingLocked(true);
		}
	}

	/** Their stars and bombs, in their pockets. */
	private static void arm(ServerLevel level, Villager v) {
		ItemStack stars = PowersCompat.tinkerShuriken("iron", STARS);
		if (stars == null) {
			stars = stack(STAR_ID, STARS);
		}
		if (!stars.isEmpty()) {
			NpcPockets.give(level, v, stars);
		}
		ItemStack bombs = stack(BOMB_ID, BOMBS);
		if (!bombs.isEmpty()) {
			NpcPockets.give(level, v, bombs);
		}
	}

	private static ItemStack stack(Identifier id, int count) {
		return BuiltInRegistries.ITEM.getOptional(id).map(item -> new ItemStack(item, count)).orElse(ItemStack.EMPTY);
	}

	// ---- fighting -----------------------------------------------------------------------------------------------------

	/** {@code v} fights its foe if it has one: keeps its distance, throws stars, throws a bomb down when pressed. False with no foe. */
	private static boolean fight(ServerLevel level, Villager v, long now) {
		UUID foeId = FOES.get(v.getUUID());
		Entity found = foeId == null ? null : level.getEntity(foeId);
		if (!(found instanceof LivingEntity foe) || !foe.isAlive() || Downed.isDowned(foe) || foe.distanceToSqr(v) > FOE_RANGE * FOE_RANGE
			|| foe instanceof ServerPlayer p && (p.isSpectator() || p.isCreative())) {
			if (foeId != null) {
				FOES.remove(v.getUUID());
			}
			return false;
		}
		v.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		double d = v.distanceTo(foe);
		boolean pressed = d <= CLOSE || v.getHealth() < v.getMaxHealth() * BOMB_HEALTH;
		if (pressed && now >= NEXT_BOMB.getOrDefault(v.getUUID(), 0L)) {
			ItemStack bomb = take(level, v, s -> s.is(BuiltInRegistries.ITEM.getValue(BOMB_ID)));
			if (!bomb.isEmpty() && PowersCompat.mobThrow(level, v, bomb, v.position().add(0.0, 0.2, 0.0))) {
				// down at their own feet: they vanish in it and slip off
				NEXT_BOMB.put(v.getUUID(), now + BOMB_GAP);
				Crooks.flee(level, v, foe.position());
				return true;
			}
		}
		if (d <= STAR_RANGE && now >= NEXT_STAR.getOrDefault(v.getUUID(), 0L) && v.hasLineOfSight(foe)) {
			ItemStack star = take(level, v, MohkneeGang::star);
			if (star.isEmpty()) {
				// nothing left to throw: they run
				FOES.remove(v.getUUID());
				Crooks.flee(level, v, foe.position());
				return true;
			}
			if (PowersCompat.mobThrow(level, v, star, foe.getEyePosition().add(0.0, -0.4, 0.0))) {
				NEXT_STAR.put(v.getUUID(), now + STAR_GAP);
				v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
		}
		if (d < CLOSE * 2.0) {
			// keep their distance
			Vec3 away = v.position().subtract(foe.position()).normalize().scale(6.0).add(v.position());
			v.getNavigation().moveTo(away.x, away.y, away.z, BACK_OFF);
		} else {
			v.getNavigation().stop();
		}
		return true;
	}

	/** A throwing star or a Tinkers shuriken. */
	private static boolean star(ItemStack s) {
		Identifier id = BuiltInRegistries.ITEM.getKey(s.getItem());
		return id.equals(STAR_ID) || id.getPath().contains("shuriken") && (id.getNamespace().equals("jaymospowers") || id.getNamespace().equals(Tinkered.NAMESPACE));
	}

	/** One of what {@code match}es, taken from {@code v}'s pockets (empty: none). */
	private static ItemStack take(ServerLevel level, Villager v, java.util.function.Predicate<ItemStack> match) {
		List<ItemStack> pockets = NpcPockets.pockets(level, v);
		for (int i = 0; i < pockets.size(); i++) {
			ItemStack s = pockets.get(i);
			if (!s.isEmpty() && match.test(s)) {
				ItemStack left = s.copy();
				ItemStack one = left.split(1);
				NpcPockets.set(v, i, left);
				return one;
			}
		}
		return ItemStack.EMPTY;
	}

	// ---- leaving at dawn ----------------------------------------------------------------------------------------------

	/** At first light they make off, and are gone once nobody sees (or after a while), with what they took. */
	private static void leave(ServerLevel level, Villager v, long since) {
		boolean seen = level.getNearestPlayer(v, UNSEEN) != null;
		if (!seen || since >= LEAVE_TICKS) {
			Crooks.vanish(v);
			FOES.remove(v.getUUID());
			NEXT_STAR.remove(v.getUUID());
			NEXT_BOMB.remove(v.getUUID());
			LEAVING.remove(v.getUUID());
			LOADED.remove(v);
			v.discard();
			return;
		}
		if (v.getNavigation().isDone()) {
			// away from the nearest player, a long way
			ServerPlayer near = (ServerPlayer)level.getNearestPlayer(v, UNSEEN);
			Vec3 from = near != null ? near.position() : v.position().add(1.0, 0.0, 0.0);
			Vec3 to = v.position().subtract(from).normalize().scale(LEAVE_DISTANCE).add(v.position());
			v.getNavigation().moveTo(to.x, v.getY(), to.z, WALK);
		}
	}

	private static boolean night(ServerLevel level) {
		long time = level.getOverworldClockTime() % 24000L;
		return time >= 12500L && time < 23000L;
	}

	/** (Black Panther k6, {@code /kingdom gang}) A gang comes to the settlement nearest {@code player} now. How many came. */
	public static int summonFor(ServerPlayer player) {
		ServerLevel level = player.level();
		Faction f = Factions.around(level.getServer(), level, player.blockPosition(), PLAYER_RANGE * 2.0);
		return f == null ? 0 : arrive(level, f, level.getRandom());
	}
}
