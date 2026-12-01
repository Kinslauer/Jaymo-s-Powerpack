package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-29), of a ruler that Jaymo's Powers' vaporization unmakes (nothing is left of the body): "Ash in an urn",
 * recovered as usual. Where they fell an urn of their ashes stands ({@link #URN}). As with a ruler's body
 * ({@link RoyalRemains}), one of the realm's own comes for it once no foe stands over it, a guard first: they take it
 * up, carry it to the cleric (or the seat), the cleric says the rites over it, and it's buried in the graveyard, under a
 * headstone with a candle lit on it, the urn set on the grave, and mourned ({@link Bearers#buryUrn}). With no ground
 * for a grave it stands in state at the seat. Only when nobody of the realm is near enough does it stay where it fell.
 * <p>
 * The urns waiting are this session's: after a restart an urn not yet fetched stays where it is, a keepsake anyone can
 * take up (it drops itself).
 */
public final class AshUrns {
	/** How often urns are looked to (ticks), and duties walked. */
	static final int ASSIGN = 40, STEP = 5;
	/** How long a duty may take (ticks) before the urn is set down and tried again; how long before a try again. */
	static final long GIVE_UP = 3600L, RETRY = 200L;
	/** Close enough to take the urn up; to the cleric or the seat to set it down. */
	static final double REACH = 2.2, SAFE_REACH = 3.0;
	static final int RITE_TICKS = 120, RITE_LINES = 4, CALL_LINES = 3, TAKE_LINES = 3;
	static final double SAY_RANGE = 20.0;

	public static Block URN;
	public static Item URN_ITEM;

	enum Stage { FETCH, HAUL, RITE, INTER }

	/** An urn waiting to be fetched: where it stands, whose ashes, and when it may next be tried. */
	private static final class Urn {
		BlockPos at;
		final Bearers.Dead dead;
		long retry;
		@Nullable UUID bearer;
		@Nullable UUID cleric;
		Stage stage = Stage.FETCH;
		long until;
		int rite;

		Urn(BlockPos at, Bearers.Dead dead) {
			this.at = at;
			this.dead = dead;
		}
	}

	private static final List<Urn> URNS = new ArrayList<>();
	/** Rulers just unmade, and theirs, to stand their urn once they're dead (a totem may yet keep them). */
	private static final Map<LivingEntity, Bearers.Dead> PENDING = new java.util.WeakHashMap<>();

	private AshUrns() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("ash_urn"));
		URN = Registry.register(BuiltInRegistries.BLOCK, key, new UrnBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.TERRACOTTA_GRAY).strength(0.6F).sound(SoundType.DECORATED_POT).noOcclusion().setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("ash_urn"));
		URN_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(URN, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.insertAfter(Items.DECORATED_POT, URN_ITEM));
		ServerTickEvents.END_SERVER_TICK.register(AshUrns::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			URNS.clear();
			PENDING.clear();
		});
	}

	/**
	 * Jaymo's Powers (by name), as its vaporization takes {@code ruler}: if they rule a realm, an urn of their ashes will
	 * stand where they fell, to be fetched and buried. True if they were a ruler.
	 */
	public static boolean fell(Entity ruler) {
		if (!(ruler instanceof LivingEntity living) || !(ruler.level() instanceof ServerLevel level)) {
			return false;
		}
		int realm = -1;
		for (Faction f : Factions.all(level.getServer())) {
			if (f.type().isRealm() && f.leader().isPresent() && f.leader().get().equals(ruler.getUUID())) {
				realm = f.id();
				break;
			}
		}
		if (realm < 0) {
			return false;
		}
		PENDING.put(living, new Bearers.Dead(ruler.getType(), Optional.of(ruler.getUUID()), ruler.getName().copy(), realm, Rulers.role(ruler)));
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (!PENDING.isEmpty()) {
			for (Iterator<Map.Entry<LivingEntity, Bearers.Dead>> it = PENDING.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<LivingEntity, Bearers.Dead> e = it.next();
				LivingEntity body = e.getKey();
				if (body.isAlive() && !body.isRemoved()) {
					// (still standing a tick on: kept from death after all)
					if (body.tickCount > 0 && body.getHealth() > 0.0F) {
						it.remove();
					}
					continue;
				}
				it.remove();
				if (body.level() instanceof ServerLevel level) {
					stand(level, body.blockPosition(), e.getValue());
				}
			}
		}
		if (URNS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % STEP != 0) {
			return;
		}
		for (Iterator<Urn> it = URNS.iterator(); it.hasNext(); ) {
			Urn u = it.next();
			if (!step(level, u, now)) {
				it.remove();
			}
		}
	}

	/** The urn set down at {@code near} (the first open spot on the ground there), waiting to be fetched. */
	private static void stand(ServerLevel level, BlockPos near, Bearers.Dead dead) {
		BlockPos at = place(level, near);
		if (at == null) {
			return;
		}
		level.playSound(null, at, SoundEvents.DECORATED_POT_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		URNS.add(new Urn(at, dead));
	}

	/** Puts an urn on the ground at or near {@code near}: where it stands, or null if there's nowhere. */
	private static @Nullable BlockPos place(ServerLevel level, BlockPos near) {
		BlockPos.MutableBlockPos pos = near.mutable();
		for (int down = 0; down < 6 && level.getBlockState(pos.below()).canBeReplaced() && pos.getY() > level.getMinY(); down++) {
			pos.move(net.minecraft.core.Direction.DOWN);
		}
		for (int up = 0; up < 4; up++, pos.move(net.minecraft.core.Direction.UP)) {
			if (level.getBlockState(pos).canBeReplaced() && !level.getBlockState(pos.below()).canBeReplaced()) {
				level.setBlock(pos, URN.defaultBlockState(), Block.UPDATE_ALL);
				return pos.immutable();
			}
		}
		return null;
	}

	/** Walks one urn on; false once it's buried, gone (broken or taken by a player), or its realm is no more. */
	private static boolean step(ServerLevel level, Urn u, long now) {
		Faction f = Factions.get(level.getServer(), u.dead.realm());
		if (f == null) {
			return false;
		}
		boolean carried = u.stage != Stage.FETCH && u.bearer != null;
		if (!carried && !level.getBlockState(u.at).is(URN)) {
			// broken, or taken up by a player: theirs now
			return false;
		}
		PathfinderMob bearer = u.bearer != null && level.getEntity(u.bearer) instanceof PathfinderMob m && m.isAlive() ? m : null;
		if (u.bearer == null || bearer == null) {
			if (carried) {
				// the one carrying it fell: it's set down where they were last seen (at the urn's last spot)
				u.stage = Stage.FETCH;
			}
			u.bearer = null;
			if (now < u.retry || now % ASSIGN != 0) {
				return true;
			}
			assign(level, f, u, now);
			return true;
		}
		if (bearer.getTarget() != null && !RoyalRemains.guard(bearer) || Downed.isDowned(bearer) || now > u.until) {
			// set upon (or taking too long): put down, and fetched again once it's safe
			if (carried) {
				BlockPos at = place(level, bearer.blockPosition());
				if (at == null) {
					return false;
				}
				u.at = at;
			}
			u.stage = Stage.FETCH;
			u.bearer = null;
			u.retry = now + RETRY;
			return true;
		}
		if (RoyalRemains.guard(bearer)) {
			RoyalRemains.disengage(bearer);
		}
		switch (u.stage) {
			case FETCH -> {
				if (bearer.distanceToSqr(Vec3.atCenterOf(u.at)) > REACH * REACH) {
					RoyalRemains.go(bearer, u.at);
					return true;
				}
				level.removeBlock(u.at, false);
				level.playSound(null, u.at, SoundEvents.DECORATED_POT_HIT, SoundSource.NEUTRAL, 0.8F, 0.9F);
				Speech.say(level, bearer, Component.translatable("message.jaymoskingdoms.ash_urn.take." + level.getRandom().nextInt(TAKE_LINES),
					u.dead.name()), Speech.WHITE, SAY_RANGE);
				u.stage = Stage.HAUL;
			}
			case HAUL -> {
				Villager cleric = cleric(level, u);
				BlockPos safe = cleric != null ? cleric.blockPosition() : f.seat();
				u.at = bearer.blockPosition();
				if (Bearers.horizontalDistSqr(bearer, safe) > SAFE_REACH * SAFE_REACH) {
					RoyalRemains.go(bearer, safe);
					return true;
				}
				bearer.getNavigation().stop();
				u.stage = cleric != null ? Stage.RITE : Stage.INTER;
				if (cleric != null) {
					level.playSound(null, bearer.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.2F, 0.7F);
				}
			}
			case RITE -> {
				Villager cleric = cleric(level, u);
				u.at = bearer.blockPosition();
				if (cleric == null) {
					u.stage = Stage.INTER;
					return true;
				}
				bearer.getNavigation().stop();
				if (cleric.distanceToSqr(bearer) > SAFE_REACH * SAFE_REACH) {
					Undertakers.walk(cleric, bearer.blockPosition());
					return true;
				}
				cleric.getNavigation().stop();
				cleric.getLookControl().setLookAt(bearer);
				if (u.rite % (RITE_TICKS / 2) == 0) {
					Speech.say(level, cleric, Component.translatable("message.jaymoskingdoms.royal_remains.rite." + level.getRandom().nextInt(RITE_LINES),
						u.dead.name()), Speech.GOLD, SAY_RANGE);
				}
				Vec3 at = bearer.position();
				level.sendParticles(Fx.LIGHT, at.x, at.y + 1.0, at.z, 2, 0.3, 0.2, 0.3, 0.01);
				u.rite += STEP;
				if (u.rite >= RITE_TICKS) {
					u.stage = Stage.INTER;
				}
			}
			case INTER -> {
				if (Bearers.buryUrn(level, f, bearer, u.dead, now)) {
					return false;
				}
				// no ground for a grave: it stands in state at the seat, and is mourned there
				BlockPos at = place(level, bearer.blockPosition());
				if (at != null) {
					Bearers.lieInState(level, f, u.dead, at, now);
				}
				return false;
			}
		}
		return true;
	}

	/** One of the realm's own to go for the urn, and the cleric it's taken to. */
	private static void assign(ServerLevel level, Faction f, Urn u, long now) {
		boolean danger = RoyalRemains.danger(level, u.at);
		PathfinderMob bearer = RoyalRemains.bearer(level, f, u.at, danger);
		if (bearer == null) {
			u.retry = now + RETRY;
			return;
		}
		Villager cleric = RoyalRemains.cleric(level, f, bearer);
		u.bearer = bearer.getUUID();
		u.cleric = cleric == null ? null : cleric.getUUID();
		u.stage = Stage.FETCH;
		u.until = now + GIVE_UP;
		u.rite = 0;
		Speech.say(level, bearer, Component.translatable("message.jaymoskingdoms.royal_remains.call." + level.getRandom().nextInt(CALL_LINES),
			u.dead.name()), Speech.GOLD, SAY_RANGE);
	}

	private static @Nullable Villager cleric(ServerLevel level, Urn u) {
		return u.cleric != null && level.getEntity(u.cleric) instanceof Villager v && v.isAlive() && !v.isSleeping() && !Downed.isDowned(v)
			&& v.getTarget() == null ? v : null;
	}

	/** Whether {@code mob} is carrying an urn home. */
	static boolean busy(Entity mob) {
		for (Urn u : URNS) {
			if (mob.getUUID().equals(u.bearer)) {
				return true;
			}
		}
		return false;
	}

	/** The urn: a small grey urn of ashes, stoppered. Picked up whole when broken. */
	static final class UrnBlock extends Block {
		private static final VoxelShape SHAPE = Block.box(4.0, 0.0, 4.0, 12.0, 13.0, 12.0);

		UrnBlock(Properties properties) {
			super(properties);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}
	}
}
