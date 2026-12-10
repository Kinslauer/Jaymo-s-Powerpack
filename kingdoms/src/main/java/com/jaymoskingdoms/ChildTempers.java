package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Children take after you (Andy's pick E10, q67): "Their temper is picked as they grow up, weighted by your Karma and how
 * often you were with them."
 * <p>
 * A child of a player (in MCA's family tree) is drawn a temperament like anyone ({@link Temperaments#of}) while young, but
 * that draw is thrown away when they reach their teens and a new one is made, a weighted random pick (never a fixed
 * outcome): every temper starts at weight 1; the more of the child's young years a parent was by them (a check every ten
 * seconds with the parent player within {@link #NEAR} blocks, up to {@link #FULL} checks for the whole pull), the more the
 * parent's Karma weighs: light leans to the warm tempers, blood and malice to the hard ones. A child left alone a lot leans
 * to timid and gloomy. Both parents count when both are players. An absent parent's Karma is the last seen (kept on the
 * child); with none ever seen, the plain random pick stands.
 */
public final class ChildTempers {
	/** How near a parent player must be (blocks) for a check to count as time together. */
	static final double NEAR = 16.0;
	/** Ticks between checks (ten seconds). */
	static final int EVERY = 200;
	/** Checks of time together after which the parent's Karma pulls at its fullest (an hour of being by them). */
	static final int FULL = 360;
	/** The most a full pull adds to a temper's weight (its base is 1): the matching Karma at its highest. */
	static final float PULL = 6.0F;
	/** What a parent's other dark trait adds, as a share of {@link #PULL} for the tempers it leans on less. */
	static final float SIDE = 0.35F;
	/** What a child left wholly alone adds to timid and gloomy. */
	static final float LONELY = 1.5F;
	/** How far (blocks) a parent can see the child grow up for the overlay. */
	static final double SIGHT = 24.0;

	/**
	 * What we know of a young player's child: checks a parent player was near, the parents' Karma as last seen (0 to 100
	 * each), whether any was seen, and whether their temper has been picked.
	 */
	record Bond(int checks, float light, float blood, float malice, boolean known, boolean done) {
		static final Bond NEW = new Bond(0, 0.0F, 0.0F, 0.0F, false, false);
		static final Codec<Bond> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("checks").forGetter(Bond::checks),
				Codec.FLOAT.fieldOf("light").forGetter(Bond::light),
				Codec.FLOAT.fieldOf("blood").forGetter(Bond::blood),
				Codec.FLOAT.fieldOf("malice").forGetter(Bond::malice),
				Codec.BOOL.fieldOf("known").forGetter(Bond::known),
				Codec.BOOL.fieldOf("done").forGetter(Bond::done))
			.apply(i, Bond::new));
	}

	/** On a player's child, saved: {@link Bond}. A grown villager without one was never watched and keeps their temper. */
	static final AttachmentType<Bond> BOND = AttachmentRegistry.create(JaymosKingdoms.id("child_temper_bond"),
		builder -> builder.persistent(Bond.CODEC));

	private ChildTempers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				together(server);
			}
		});
	}

	/** Every {@link #EVERY} ticks: each young child of a player, with that parent near, has a check counted. */
	private static void together(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				UUID id = player.getUUID();
				for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR),
					c -> c.isAlive() && McaCompat.isMca(c) && !McaCompat.teenOrOlder(c) && McaCompat.parents(c).contains(id))) {
					Bond b = v.getAttachedOrElse(BOND, Bond.NEW);
					if (!b.done()) {
						v.setAttached(BOND, seen(server, v, new Bond(Math.min(FULL, b.checks() + 1), b.light(), b.blood(), b.malice(), b.known(), false)));
					}
				}
			}
		}
	}

	/**
	 * From {@link Workers#step} (every second, for an MCA villager): a young child of a player is marked and has their
	 * parents' Karma noted; the first time they're seen as a teen or older, their temper is picked anew.
	 */
	static void step(ServerLevel level, PathfinderMob mob) {
		if (mob.tickCount % EVERY != 0 || !(mob instanceof Villager v) || !McaCompat.isMca(v)) {
			return;
		}
		Bond b = v.getAttached(BOND);
		if (b != null && b.done()) {
			return;
		}
		if (!McaCompat.teenOrOlder(v)) {
			if (b == null && !McaCompat.playerFamily(v)) {
				return;
			}
			v.setAttached(BOND, seen(level.getServer(), v, b == null ? Bond.NEW : b));
			return;
		}
		if (b == null) {
			// grown before this was watched (an older world): their own temper stands
			return;
		}
		Bond now = seen(level.getServer(), v, b);
		v.setAttached(BOND, new Bond(now.checks(), now.light(), now.blood(), now.malice(), now.known(), true));
		Temperament t = pick(now, level.getRandom());
		v.setAttached(Temperaments.TEMPERAMENT, t.key());
		overlay(level, v, t);
	}

	/** {@code b} with the Karma of the parents who are online now (averaged) noted; as it was if none are. */
	private static Bond seen(MinecraftServer server, Villager child, Bond b) {
		float light = 0.0F, blood = 0.0F, malice = 0.0F;
		int n = 0;
		for (UUID parent : McaCompat.parents(child)) {
			ServerPlayer p = server.getPlayerList().getPlayer(parent);
			if (p != null) {
				light += Karma.light(p);
				blood += Karma.blood(p);
				malice += Karma.malice(p);
				n++;
			}
		}
		return n == 0 ? b : new Bond(b.checks(), light / n, blood / n, malice / n, true, b.done());
	}

	/** The weighted random pick of a temper from what's known of the child ({@link Bond}). */
	static Temperament pick(Bond b, RandomSource random) {
		Temperament[] all = Temperament.values();
		float[] w = weights(b);
		float total = 0.0F;
		for (float x : w) {
			total += x;
		}
		float roll = random.nextFloat() * total;
		for (int i = 0; i < all.length; i++) {
			roll -= w[i];
			if (roll < 0.0F) {
				return all[i];
			}
		}
		return all[all.length - 1];
	}

	/** Each temper's weight, in {@link Temperament#values} order. */
	static float[] weights(Bond b) {
		Temperament[] all = Temperament.values();
		float[] w = new float[all.length];
		float together = Math.min(1.0F, b.checks() / (float) FULL);
		float light = b.known() ? b.light() / Karma.MOST : 0.0F;
		float blood = b.known() ? b.blood() / Karma.MOST : 0.0F;
		float malice = b.known() ? b.malice() / Karma.MOST : 0.0F;
		for (int i = 0; i < all.length; i++) {
			float add = switch (all[i]) {
				case KINDHEARTED, CHEERFUL, DEVOUT, DUTIFUL, BRAVE -> PULL * together * light;
				case HOTHEADED, PROUD -> PULL * together * (blood + SIDE * malice);
				case SPITEFUL, GREEDY, SUSPICIOUS -> PULL * together * (malice + SIDE * blood);
				case TIMID, GLOOMY -> b.known() ? LONELY * (1.0F - together) : 0.0F;
			};
			w[i] = 1.0F + add;
		}
		return w;
	}

	/** A parent who can see the child grow up gets a short line over their hotbar; nobody gets chat. */
	private static void overlay(ServerLevel level, Villager child, Temperament t) {
		for (UUID parent : McaCompat.parents(child)) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(parent);
			if (p != null && p.level() == level && p.distanceToSqr(child) <= SIGHT * SIGHT && p.hasLineOfSight(child)) {
				p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.child_temper", child.getName(),
					Component.translatable("temperament.jaymoskingdoms." + t.key())).withStyle(ChatFormatting.GOLD));
			}
		}
	}
}
