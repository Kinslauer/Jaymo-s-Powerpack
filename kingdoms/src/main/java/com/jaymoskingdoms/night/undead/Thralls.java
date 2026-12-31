package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.BioBud;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Relation;
import com.jaymoskingdoms.Relations;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.Worker;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.37) The risen dead: vanilla zombies, skeletons (and their kin) raised by a necromancer ({@link Sorcery}) or a
 * player's Scroll of Raising ({@link Scrolls}). Each carries a {@link #TAG}: the side it fights for (a faction, or a
 * player), who raised it, and when it falls back to dust. A thrall never turns on its own side ({@link #refuses}, through
 * {@code ThrallTargetMixin}), and its side's folk leave it be. It goes for its master's foe, keeps near its master, and
 * crumbles when its time is up or its master is gone. A grey rag on its head keeps the sun off.
 */
public final class Thralls {
	/** How often they look about (ticks). */
	static final int THINK_TICKS = 10;
	/** How far a thrall strays from its master before it's called back, and how far it looks for a foe of its own. */
	static final double LEASH = 10.0, SIGHT = 16.0;
	/** The rag it wears (a rotten grey). */
	static final int RAG = 0x5F5B52;

	/** What a thrall is: its side (a faction id; -1 for a player's), who raised it, whether that was a player, and the game time it crumbles. */
	public record Tag(int faction, UUID master, boolean player, long expires) {
		public static final Codec<Tag> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("faction").forGetter(Tag::faction),
				UUIDUtil.CODEC.fieldOf("master").forGetter(Tag::master),
				Codec.BOOL.optionalFieldOf("player", false).forGetter(Tag::player),
				Codec.LONG.fieldOf("expires").forGetter(Tag::expires))
			.apply(i, Tag::new));
	}

	public static final AttachmentType<Tag> TAG = AttachmentRegistry.create(JaymosKingdoms.id("thrall"), builder -> builder.persistent(Tag.CODEC));

	private static final Set<Mob> LOADED = new HashSet<>();

	/**
	 * Andy (2026-11-27): "some bad pop in with these summons from the necromancer". The raised dead don't appear whole
	 * where they stand: each climbs up out of the ground over {@link #RISE_TICKS}, sunk to the crown at first, held still
	 * (no thinking, no falling, not caught in the earth) while the soil breaks round it. Fliers (a vex, a phantom) and
	 * anything raised where there is no ground under it just appear, as before.
	 */
	static final int RISE_TICKS = 60;
	/** The height it stands at when it's out (saved, so one caught half-risen when the world stops is out on load). */
	static final AttachmentType<Double> RISE_TOP = AttachmentRegistry.create(JaymosKingdoms.id("thrall_rise"), builder -> builder.persistent(Codec.DOUBLE));
	/** What's climbing out now, and how many ticks it has been at it. */
	private static final Map<Mob, Integer> RISING = new HashMap<>();

	private Thralls() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && tag(mob) != null) {
				LOADED.add(mob);
			}
			if (entity instanceof Mob mob && !RISING.containsKey(mob) && mob.getAttached(RISE_TOP) != null) {
				// saved half out of the ground: it's out
				risen(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				LOADED.remove(mob);
				RISING.remove(mob);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Thralls::rising);
		ServerTickEvents.END_SERVER_TICK.register(Thralls::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			RISING.clear();
		});
	}

	public static @Nullable Tag tag(Entity entity) {
		return entity.getAttached(TAG);
	}

	public static boolean isThrall(Entity entity) {
		return entity instanceof Mob && tag(entity) != null;
	}

	/** How many thralls {@code master} has up now. */
	public static int count(UUID master) {
		int n = 0;
		for (Mob mob : LOADED) {
			Tag tag = tag(mob);
			if (tag != null && mob.isAlive() && tag.master().equals(master)) {
				n++;
			}
		}
		return n;
	}

	/** {@code master}'s thralls, now. */
	public static List<Mob> of(UUID master) {
		List<Mob> out = new ArrayList<>();
		for (Mob mob : LOADED) {
			Tag tag = tag(mob);
			if (tag != null && mob.isAlive() && tag.master().equals(master)) {
				out.add(mob);
			}
		}
		return out;
	}

	/**
	 * Raises a thrall of {@code type} at {@code at} for {@code faction} (or for the player {@code master} if {@code player}),
	 * for {@code life} ticks, set on {@code foe} if there is one. It climbs out of the ground in a burst of souls ({@link #rise}).
	 */
	public static @Nullable Mob raise(ServerLevel level, EntityType<? extends Mob> type, Vec3 at, int faction, UUID master, boolean player, int life,
		@Nullable LivingEntity foe) {
		Mob mob = type.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (mob == null) {
			return null;
		}
		mob.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		if (mob instanceof Zombie zombie) {
			zombie.setBaby(false);
		}
		if (type == net.minecraft.world.entity.EntityTypes.SKELETON || type == net.minecraft.world.entity.EntityTypes.STRAY
			|| type == net.minecraft.world.entity.EntityTypes.BOGGED) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		} else if (mob instanceof Zombie && level.getRandom().nextInt(3) == 0) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.getRandom().nextBoolean() ? Items.STONE_SWORD : Items.IRON_SHOVEL));
		}
		if (!(mob instanceof AbstractHorse)) {
			ItemStack rag = new ItemStack(Items.LEATHER_HELMET);
			rag.set(DataComponents.DYED_COLOR, new DyedItemColor(RAG));
			mob.setItemSlot(EquipmentSlot.HEAD, rag);
		}
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			mob.setDropChance(slot, 0.0F);
		}
		mob.setCanPickUpLoot(false);
		mob.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(SIGHT + 8.0);
		mob.setAttached(TAG, new Tag(faction, master, player, level.getGameTime() + life));
		level.addFreshEntity(mob);
		LOADED.add(mob);
		if (foe != null && foe.isAlive() && !refuses(mob, foe)) {
			mob.setTarget(foe);
		}
		if (type != BioBud.TYPE) {
			// (a Bio-built's bud is split off its maker, not raised from the earth)
			rise(level, mob);
		}
		level.sendParticles(ParticleTypes.SOUL, at.x, at.y + 0.3, at.z, 14, 0.35, 0.2, 0.35, 0.03);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.1, at.z, 8, 0.35, 0.1, 0.35, 0.01);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_INFECT, SoundSource.HOSTILE, 1.0F, 0.7F);
		return mob;
	}

	/** {@code mob}, just added where it should stand, starts climbing up out of the ground there (see {@link #RISE_TICKS}). */
	static void rise(ServerLevel level, Mob mob) {
		if (mob.isNoGravity() || mob instanceof Vex || mob.getNavigation() instanceof FlyingPathNavigation) {
			return;
		}
		BlockPos under = BlockPos.containing(mob.getX(), mob.getY() - 0.2, mob.getZ());
		if (!level.getBlockState(under).isFaceSturdy(level, under, net.minecraft.core.Direction.UP)) {
			return;
		}
		double top = mob.getY();
		mob.setAttached(RISE_TOP, top);
		mob.setNoAi(true);
		mob.setNoGravity(true);
		mob.noPhysics = true;
		mob.setDeltaMovement(Vec3.ZERO);
		mob.setPos(mob.getX(), top - mob.getBbHeight(), mob.getZ());
		RISING.put(mob, 0);
	}

	/** One tick of everything climbing out: up a little (fast at first, slowing as it comes clear), soil breaking round it. */
	private static void rising(MinecraftServer server) {
		if (RISING.isEmpty()) {
			return;
		}
		for (Map.Entry<Mob, Integer> e : List.copyOf(RISING.entrySet())) {
			Mob mob = e.getKey();
			Double top = mob.getAttached(RISE_TOP);
			if (mob.isRemoved() || top == null || !(mob.level() instanceof ServerLevel level)) {
				RISING.remove(mob);
				continue;
			}
			int t = e.getValue() + 1;
			if (t >= RISE_TICKS || !mob.isAlive()) {
				RISING.remove(mob);
				risen(mob);
				continue;
			}
			RISING.put(mob, t);
			double left = 1.0 - (double) t / RISE_TICKS;
			mob.setDeltaMovement(Vec3.ZERO);
			mob.setPos(mob.getX(), top - mob.getBbHeight() * left * left, mob.getZ());
			if (t % 3 == 1) {
				BlockState ground = ground(level, mob, top);
				double w = mob.getBbWidth() * 0.6;
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), mob.getX(), top + 0.05, mob.getZ(), 6, w, 0.05, w, 0.1);
				level.sendParticles(ParticleTypes.SOUL, mob.getX(), top + 0.2, mob.getZ(), 1, w, 0.1, w, 0.02);
			}
			if (t == 1 || t == RISE_TICKS / 2) {
				level.playSound(null, mob.getX(), top, mob.getZ(), ground(level, mob, top).getSoundType().getBreakSound(), SoundSource.HOSTILE, 0.8F, 0.7F);
			}
		}
	}

	private static BlockState ground(ServerLevel level, Mob mob, double top) {
		return level.getBlockState(BlockPos.containing(mob.getX(), top - 0.2, mob.getZ()));
	}

	/** Out of the ground: standing where it should, and itself again. */
	private static void risen(Mob mob) {
		Double top = mob.getAttached(RISE_TOP);
		mob.removeAttached(RISE_TOP);
		if (top != null) {
			mob.setPos(mob.getX(), top, mob.getZ());
		}
		mob.noPhysics = false;
		mob.setNoGravity(false);
		mob.setNoAi(false);
		mob.setDeltaMovement(Vec3.ZERO);
	}

	/** What rose as itself, for the Reaper (a scoreboard tag): it smokes black, and anything with no fight of its own is given one. */
	public static final String RISEN_TAG = "jaymoskingdoms.reaper_risen";
	/** Nothing with more health than this gets up as itself (no giants, no bosses). */
	static final float RISEN_MOST_HEALTH = 150.0F;
	/** What a risen body has at least, as a risen player does: how far it sees, its armour, its blow. */
	static final double RISEN_SIGHT = 64.0, RISEN_ARMOUR = 2.0, RISEN_BLOW = 3.0;

	/**
	 * The dead get up as who they were, for the player {@code master}: a mob of {@code type} with the body's own saved
	 * data {@code look} (its name, its face, what it wore), whole again, for {@code life} ticks. Null if it can't
	 * (not a mob, or too great a thing).
	 */
	public static @Nullable Mob raiseAs(ServerLevel level, EntityType<?> type, net.minecraft.nbt.@Nullable CompoundTag look, Vec3 at, UUID master, int life) {
		if (!(type.create(level, EntitySpawnReason.MOB_SUMMONED) instanceof Mob mob)) {
			return null;
		}
		if (look != null) {
			for (String gone : new String[] {"UUID", "Health", "DeathTime", "HurtTime", "Pos", "Motion", "Rotation", "Passengers", "leash", "Fire", "Brain", "NoAI"}) {
				look.remove(gone);
			}
			try {
				mob.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), look));
			} catch (RuntimeException e) {
				// (another mod's saved part that won't load: the body keeps what was read before it)
				JaymosKingdoms.LOGGER.warn("A risen {} only partly loaded: {}", type, e.toString());
			}
			mob.setUUID(UUID.randomUUID());
			mob.entityTags().removeIf(t -> t.contains("downed"));
			if (mob.getAttached(RISE_TOP) != null) {
				// it died climbing out last time: its climb isn't carried over
				mob.removeAttached(RISE_TOP);
				mob.setNoGravity(false);
			}
		}
		if (mob.getMaxHealth() > RISEN_MOST_HEALTH) {
			mob.discard();
			return null;
		}
		mob.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		mob.setHealth(mob.getMaxHealth());
		mob.clearFire();
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			mob.setDropChance(slot, 0.0F);
		}
		level.addFreshEntity(mob);
		bind(level, mob, master, life);
		rise(level, mob);
		level.sendParticles(ParticleTypes.SOUL, at.x, at.y + 0.3, at.z, 14, 0.35, 0.2, 0.35, 0.03);
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.6F), at.x, at.y + 0.6, at.z, 24, 0.35, 0.5, 0.35, 0.01);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_INFECT, SoundSource.HOSTILE, 1.0F, 0.7F);
		return mob;
	}

	/**
	 * {@code mob}, already in the world, is the Reaper's risen from now on, for the player {@code master}: a thrall for
	 * {@code life} ticks, and one of the undead ({@link #risenDead}) with a risen player's sharpness: it sees as far, and
	 * what was no fighter in life hits and shrugs off blows as a zombie does.
	 */
	public static void bind(ServerLevel level, Mob mob, UUID master, int life) {
		mob.setCanPickUpLoot(false);
		mob.setPersistenceRequired();
		var sight = mob.getAttribute(Attributes.FOLLOW_RANGE);
		if (sight != null) {
			sight.setBaseValue(Math.max(sight.getBaseValue(), RISEN_SIGHT));
		}
		var armour = mob.getAttribute(Attributes.ARMOR);
		if (armour != null) {
			armour.setBaseValue(Math.max(armour.getBaseValue(), RISEN_ARMOUR));
		}
		var blow = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (blow != null) {
			blow.setBaseValue(Math.max(blow.getBaseValue(), RISEN_BLOW));
		}
		mob.addTag(RISEN_TAG);
		mob.setAttached(TAG, new Tag(-1, master, true, level.getGameTime() + life));
		LOADED.add(mob);
	}

	/** One of the Reaper's risen: whatever it was in life, it is one of the undead now. */
	public static boolean risenDead(Entity entity) {
		return entity.entityTags().contains(RISEN_TAG);
	}

	/** A living foe whose will was broken (Varro's): it fights for the one who broke it, and is itself again after. */
	public static final String BROKEN_TAG = "jaymoskingdoms.will_broken";

	/** {@code mob}'s will is broken to the player {@code master} for {@code life} ticks; then it is let go, alive. */
	public static void sway(ServerLevel level, Mob mob, UUID master, int life) {
		mob.addTag(BROKEN_TAG);
		mob.setTarget(null);
		mob.setAttached(TAG, new Tag(-1, master, true, level.getGameTime() + life));
		LOADED.add(mob);
	}

	/** Falls back to dust: a puff of souls and bone meal, and it's gone. */
	public static void crumble(ServerLevel level, Mob mob) {
		if (mob.entityTags().contains(BROKEN_TAG)) {
			// only its will was taken: it is let go, not unmade
			mob.removeTag(BROKEN_TAG);
			mob.removeAttached(TAG);
			mob.setTarget(null);
			LOADED.remove(mob);
			return;
		}
		if (risenDead(mob) && EntityType.getKey(mob.getType()).getNamespace().equals("jaymoskitchen")) {
			// a risen player: put down properly, so what it carried of theirs is dropped, not lost
			LOADED.remove(mob);
			mob.kill(level);
			return;
		}
		level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + 1.0, mob.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
		level.sendParticles(ParticleTypes.ASH, mob.getX(), mob.getY() + 0.8, mob.getZ(), 30, 0.3, 0.6, 0.3, 0.02);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SKELETON_DEATH, SoundSource.HOSTILE, 0.6F, 0.6F);
		LOADED.remove(mob);
		mob.discard();
	}

	/** Every thrall of {@code master} crumbles (its necromancer fell). */
	public static void release(ServerLevel level, UUID master) {
		for (Mob mob : of(master)) {
			if (mob.level() instanceof ServerLevel here) {
				crumble(here, mob);
			}
		}
	}

	/** Side {@code a} and side {@code b} are one (the same faction, or allied). */
	static boolean side(@Nullable MinecraftServer server, int a, int b) {
		return a == b || server != null && a >= 0 && b >= 0 && Relations.between(server, a, b) == Relation.ALLIED;
	}

	/**
	 * {@code attacker} won't take {@code target} for a foe: a thrall spares its master and its master's side; its side's
	 * folk spare it. A player's thrall fights only monsters and whoever fights its master, never a player; folk leave it be
	 * unless they hold its master hostile.
	 */
	public static boolean refuses(LivingEntity attacker, LivingEntity target) {
		Tag a = tag(attacker), t = tag(target);
		if (a == null && t == null) {
			return false;
		}
		MinecraftServer server = attacker.level().getServer();
		if (a != null) {
			if (target.getUUID().equals(a.master())) {
				return true;
			}
			if (a.player()) {
				if (target instanceof Player || t != null && t.master().equals(a.master())) {
					return true;
				}
				ServerPlayer owner = server == null ? null : server.getPlayerList().getPlayer(a.master());
				if (owner != null && (target == owner.getLastHurtByMob() || target == owner.getLastHurtMob())) {
					return false;
				}
				return !(target instanceof Enemy);
			}
			if (t != null) {
				return !t.player() && side(server, a.faction(), t.faction());
			}
			if (target instanceof Folk folk) {
				return side(server, a.faction(), folk.factionId());
			}
			// a court necromancer's dead spare the realm's villagers, and every player it doesn't hold hostile
			Faction realm = server == null ? null : Factions.get(server, a.faction());
			if (realm != null && realm.type().isRealm()) {
				if (target instanceof ServerPlayer p) {
					return Reputation.get(p, a.faction()) > Reputation.HOSTILE;
				}
				return target instanceof net.minecraft.world.entity.npc.villager.AbstractVillager;
			}
			return false;
		}
		if (attacker.getUUID().equals(t.master())) {
			return true;
		}
		// (0.5.54) a realm's MCA villager in its service (a court wizard) sides as its folk do
		if (t.player()) {
			if (attacker instanceof Worker w && w.factionId() >= 0) {
				ServerPlayer owner = server == null ? null : server.getPlayerList().getPlayer(t.master());
				return owner == null || Reputation.get(owner, w.factionId()) > Reputation.HOSTILE;
			}
			return false;
		}
		return attacker instanceof Worker w && w.factionId() >= 0 && side(server, w.factionId(), t.faction());
	}

	private static void tick(MinecraftServer server) {
		if (LOADED.isEmpty()) {
			return;
		}
		long now = Factions.level(server).getGameTime();
		if (now % THINK_TICKS != 0) {
			return;
		}
		for (Mob mob : List.copyOf(LOADED)) {
			if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
				LOADED.remove(mob);
				continue;
			}
			Tag tag = tag(mob);
			if (tag == null) {
				LOADED.remove(mob);
				continue;
			}
			LivingEntity master = tag.player() ? server.getPlayerList().getPlayer(tag.master())
				: level.getEntity(tag.master()) instanceof LivingEntity l ? l : null;
			if (level.getGameTime() >= tag.expires() || master == null || !master.isAlive() || master.level() != level) {
				crumble(level, mob);
				continue;
			}
			think(level, mob, tag, master);
		}
	}

	/** Takes up its master's fight (or the nearest foe in sight); with none, keeps near its master. */
	private static void think(ServerLevel level, Mob mob, Tag tag, LivingEntity master) {
		LivingEntity target = mob.getTarget();
		if (target == null || !target.isAlive()) {
			LivingEntity wanted = master instanceof Mob m ? m.getTarget() : master.getLastHurtByMob() != null ? master.getLastHurtByMob() : master.getLastHurtMob();
			if (wanted != null && wanted.isAlive() && wanted != mob && !refuses(mob, wanted) && wanted.distanceTo(mob) < SIGHT * 2) {
				mob.setTarget(wanted);
				return;
			}
			if (tag.player()) {
				LivingEntity monster = level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(SIGHT),
						m -> m.isAlive() && m instanceof Enemy && tag(m) == null && mob.getSensing().hasLineOfSight(m)).stream()
					.min(java.util.Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
				if (monster != null) {
					mob.setTarget(monster);
					return;
				}
			}
			if (mob.distanceTo(master) > LEASH) {
				mob.getNavigation().moveTo(master, 1.1);
			}
		}
	}

	public static void clear() {
		LOADED.clear();
	}
}
