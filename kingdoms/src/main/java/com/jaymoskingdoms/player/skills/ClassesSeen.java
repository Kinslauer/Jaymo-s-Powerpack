package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;

/**
 * The classes a player has seen this life. Andy (2026-11-29): "the class screen should only show your class until you
 * unlock multi classing. Then a hint should bring you to this window, and only the classes you have seen this life should
 * appear."
 * <ul>
 * <li>A class is seen by coming near, in sight, someone who practises it: a grown villager of a trade that grows it
 * ({@link SecondClass#grows}), or a player who holds it. It is kept for the whole life, through the deaths you wake from
 * (Andy, 2026-12-01: "classes should persist per life, when you reincarnate all is forgotten"); a new life forgets it with
 * the rest of the character (Jaymo's Powers' Mortality wipes every attachment of ours).</li>
 * <li>When multiclassing opens ({@link SecondClass#unlocked}) a hint names the Class page, and H opens it there
 * (client {@code HintLinks}).</li>
 * <li>The Sorcerer is never shown as a class to take second, seen or not: it is born, not taught ({@link SecondClass}).</li>
 * </ul>
 */
public final class ClassesSeen {
	/** How near (blocks) someone must be for their craft to be seen, and how often it's looked for (ticks). */
	static final double RANGE = 10.0;
	static final int EVERY = 20;

	/** The keys of the classes seen this life. Saved, kept through death (a new life wipes it), synced to its own player. */
	public static final AttachmentType<List<String>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("classes_seen"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));
	/** Set once the hint that multiclassing opened was given (cleared if it shuts again, a Writ's). Saved, kept through death. */
	public static final AttachmentType<Boolean> TOLD = AttachmentRegistry.create(JaymosKingdoms.id("second_class_told"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	private ClassesSeen() {
	}

	/** Whether {@code player} has seen {@code cls} practised this life (both sides). */
	public static boolean seen(Player player, PlayerClass cls) {
		List<String> seen = player.getAttached(SEEN);
		return seen != null && seen.contains(cls.key());
	}

	/** The classes {@code player}'s class screen lists: their own, and once multiclassing is open the ones seen, until a second is taken. */
	public static List<PlayerClass> shown(Player player) {
		List<PlayerClass> out = new ArrayList<>(Classes.both(player));
		if (Classes.second(player) == null && SecondClass.unlocked(player)) {
			for (PlayerClass cls : PlayerClass.values()) {
				// the Sorcerer is never offered as a second class (Andy: "Sorcerer CANNOT be multiclassed")
				if (!out.contains(cls) && cls != PlayerClass.SORCERER && seen(player, cls)) {
					out.add(cls);
				}
			}
		}
		return out;
	}

	/** From {@link Classes}' tick. */
	static void tick(ServerPlayer player) {
		if ((player.tickCount + player.getId()) % EVERY != 0 || Classes.classOf(player) == null) {
			return;
		}
		look(player);
		boolean open = SecondClass.unlocked(player) && Classes.second(player) == null;
		boolean told = player.getAttachedOrElse(TOLD, false);
		if (open && !told) {
			player.setAttached(TOLD, true);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.class.second_open").withStyle(ChatFormatting.GOLD));
		} else if (told && !SecondClass.unlocked(player)) {
			player.removeAttached(TOLD);
		}
	}

	private static void look(ServerPlayer player) {
		List<String> seen = new ArrayList<>(player.getAttachedOrElse(SEEN, List.of()));
		int before = seen.size();
		for (LivingEntity near : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
			e -> e != player && e.isAlive() && !e.isInvisible() && (e instanceof Villager v && !v.isBaby() || e instanceof Player p && !p.isSpectator()))) {
			List<PlayerClass> practised = near instanceof Player other ? Classes.both(other) : SecondClass.grows((Villager)near);
			if (practised.stream().anyMatch(c -> !seen.contains(c.key())) && player.hasLineOfSight(near)) {
				for (PlayerClass cls : practised) {
					if (!seen.contains(cls.key())) {
						seen.add(cls.key());
					}
				}
			}
		}
		if (seen.size() != before) {
			player.setAttached(SEEN, List.copyOf(seen));
		}
	}
}
