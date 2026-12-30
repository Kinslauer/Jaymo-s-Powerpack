package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.past.Cases;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

/**
 * The cells in the Patrol's floor of the rock (Andy's pick, 2026-12-29: "crooks go to cells in the rock instead of vanishing and you can question them").
 * Whoever's brought in on a case or a warrant is in one the next time you're there, by their own name and face, the last {@link #MANY} of them. Ask, and
 * each gives up one more of their friends: another case on your board.
 */
public final class PatrolCells {
	/** How many are held at once: the oldest is moved on when there's another. */
	static final int MANY = 4;
	private static final String TAG = "jaymospowers_patrol_held", ANY = "talk.jaymospowers.cells.";
	private static final int LINES = 3;

	/** Somebody held: their name, their look (none: any), what for ({@link Cases.Kind}'s key, or "wanted"), and whether they've given anybody up. */
	record Held(String name, CompoundTag look, String why, boolean told) {
		static final Codec<Held> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Held::name),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Held::look),
			Codec.STRING.fieldOf("why").forGetter(Held::why),
			Codec.BOOL.optionalFieldOf("told", false).forGetter(Held::told)).apply(i, Held::new));
	}

	/** On deep space: who's held, oldest first. */
	static final AttachmentType<List<Held>> HELD = AttachmentRegistry.create(JaymosPowers.id("farwatch_held"), b -> b.persistent(Held.CODEC.listOf()));

	/** Those standing in their cells now, by who they are. */
	private static final Map<Held, PathfinderMob> HERE = new HashMap<>();
	private static boolean making;

	private PatrolCells() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!making && entity.entityTags().contains(TAG) && !HERE.containsValue(entity)) {
				level.getServer().execute(entity::discard);
			}
		});
	}

	/** {@code who} is brought in, for {@code why}. */
	public static void take(MinecraftServer server, Entity who, String why) {
		CompoundTag look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, who) instanceof CompoundTag tag ? tag : new CompoundTag();
		take(server, new Held(who.getName().getString(), look, why, false));
	}

	/** Somebody a warrant was out for is brought in, whom only their name is known of. */
	public static void wanted(MinecraftServer server, String name) {
		take(server, new Held(name, new CompoundTag(), "wanted", false));
	}

	static void take(MinecraftServer server, Held one) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			return;
		}
		List<Held> held = new ArrayList<>(space.getAttachedOrElse(HELD, List.of()));
		held.add(one);
		while (held.size() > MANY) {
			PathfinderMob gone = HERE.remove(held.removeFirst());
			if (gone != null) {
				gone.discard();
			}
		}
		space.setAttached(HELD, List.copyOf(held));
	}

	/** With somebody in the rock: whoever's held is in their cell. {@code c}: the rock's middle. */
	static void keep(ServerLevel space, BlockPos c) {
		HERE.values().removeIf(Entity::isRemoved);
		List<Held> held = space.getAttachedOrElse(HELD, List.of());
		for (int i = 0; i < held.size(); i++) {
			Held one = held.get(i);
			Vec3 at = PatrolQuarters.cell(c, i);
			PathfinderMob mob = HERE.get(one);
			if (mob == null) {
				making = true;
				try {
					if (!(KingdomsCompat.call("WrothFolk", "defender", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, String.class, CompoundTag.class}, null,
						space, at, PatrolQuarters.cellYaw(c, i), one.look().getBooleanOr("female", false), "", one.look().isEmpty() ? "" : one.name(), one.look()) instanceof PathfinderMob made)) {
						return;
					}
					mob = made;
					mob.addTag(TAG);
					if (one.look().isEmpty()) {
						mob.setCustomName(Component.literal(one.name()));
					}
					mob.setPermanentlyInvulnerable(true);
					HERE.put(one, mob);
				} finally {
					making = false;
				}
			}
			mob.setTarget(null);
			if (mob.position().distanceTo(at) > 0.8) {
				mob.teleportTo(at.x, at.y, at.z);
			}
		}
	}

	static void empty() {
		HERE.values().forEach(PathfinderMob::discard);
		HERE.clear();
	}

	/** Talking to one of them through the bars. False if {@code npc} isn't one. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!npc.entityTags().contains(TAG)) {
			return false;
		}
		for (Map.Entry<Held, PathfinderMob> one : HERE.entrySet()) {
			if (one.getValue() == npc) {
				menu(player, npc, one.getKey(), Component.translatable(ANY + "hello." + npc.getRandom().nextInt(LINES)));
				return true;
			}
		}
		return true;
	}

	private static void menu(ServerPlayer player, LivingEntity npc, Held one, Component words) {
		ZFighterNpcs.ask(player, npc, words, List.of(
			ZFighterNpcs.Option.of(ANY + "opt.why", true, () -> menu(player, npc, one, Component.translatable(ANY + "why." + one.why()))),
			ZFighterNpcs.Option.of(ANY + "opt.who", Cases.may(player), () -> who(player, npc, one)),
			ZFighterNpcs.Option.of(ANY + "opt.fed", true, () -> menu(player, npc, one, Component.translatable(ANY + "fed." + npc.getRandom().nextInt(LINES))))));
	}

	/** "Who else is out there?": one name, once. */
	private static void who(ServerPlayer player, LivingEntity npc, Held one) {
		Held now = current(npc);
		if (now == null) {
			return;
		}
		if (now.told()) {
			menu(player, npc, now, Component.translatable(ANY + "nobody"));
			return;
		}
		Component lead = Cases.lead(player);
		if (lead == null) {
			menu(player, npc, now, Component.translatable(ANY + "full"));
			return;
		}
		ServerLevel space = (ServerLevel) npc.level();
		Held told = new Held(now.name(), now.look(), now.why(), true);
		space.setAttached(HELD, space.getAttachedOrElse(HELD, List.of()).stream().map(held -> held.equals(now) ? told : held).toList());
		PathfinderMob mob = HERE.remove(now);
		if (mob != null) {
			HERE.put(told, mob);
		}
		menu(player, npc, told, Component.translatable(ANY + "gives." + npc.getRandom().nextInt(LINES), lead));
	}

	private static @org.jspecify.annotations.Nullable Held current(LivingEntity npc) {
		return HERE.entrySet().stream().filter(one -> one.getValue() == npc).map(Map.Entry::getKey).findFirst().orElse(null);
	}
}
