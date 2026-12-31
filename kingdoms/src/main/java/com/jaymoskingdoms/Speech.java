package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Deafened;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import org.jspecify.annotations.Nullable;

/**
 * Words spoken aloud in the world (a ruler's temper, a witness crying thief): they float above the speaker's head for
 * the players nearby and fade, instead of going to chat. The client half draws them ({@code SpeechBubbles}), and MCA
 * villagers' own talk goes the same way there. (0.7.20) Townsfolk speaking a tongue a player doesn't know
 * ({@link Languages}) come out as gibberish for that player.
 */
public final class Speech {
	/** Bubble colours (RGB): plain talk, a warning, an angry shout. */
	public static final int WHITE = 0xFFFFFF, GOLD = 0xFFD966, YELLOW = 0xFFFF66, RED = 0xFF6655;
	/**
	 * {@link Said#tint}: none (the plain dark background), else the RGB of the chat box the words stand in. Two (or more)
	 * talking to each other share one ({@link Chats#colour}), so whose words answer whose reads at a glance.
	 */
	public static final int NO_TINT = -1;
	/**
	 * (Andy, 2026-12-15: "if they are saying or muttering something toward you, that is when you should see it, either bold
	 * or faint respectively, but always outlined or colored specifically") Who a line is for, as each player gets it
	 * ({@link Said#manner}): said aloud to no one in particular; said to you (bold, in its box); muttered at or about you
	 * (faint, in its own box); said to someone else (overheard); or a line of a talk between people ({@link #chat}, its
	 * tinted box). The client shows only what's for you, talks between people, and shouts ({@code SpeechBubbles}).
	 */
	public static final int ALOUD = 0, TO_YOU = 1, MUTTER = 2, OVERHEARD = 3, CHAT = 4;
	/** (0.7.51) How near (blocks) others see words said to one player. */
	public static final double OVERHEARD_RANGE = 16.0;

	/**
	 * Server → nearby players: {@code entityId} says {@code text}, drawn in {@code color}. {@code toYou} marks words said to
	 * this player (a hail back, a quest-giver's answer): their bubble gets a solid background so it reads as meant for them.
	 * {@code manner}: who it's for ({@link #ALOUD}, {@link #TO_YOU}, {@link #MUTTER}, {@link #OVERHEARD}, {@link #CHAT}).
	 */
	public record Said(int entityId, Component text, int color, int manner, int tint) implements CustomPacketPayload {
		public Said(int entityId, Component text, int color) {
			this(entityId, text, color, ALOUD, NO_TINT);
		}

		public Said(int entityId, Component text, int color, boolean toYou) {
			this(entityId, text, color, toYou ? TO_YOU : ALOUD, NO_TINT);
		}

		public Said(int entityId, Component text, int color, boolean toYou, int tint) {
			this(entityId, text, color, toYou ? TO_YOU : tint >= 0 ? CHAT : ALOUD, tint);
		}

		/** Words said to this player. */
		public boolean toYou() {
			return manner == TO_YOU;
		}

		public static final Type<Said> TYPE = new Type<>(JaymosKingdoms.id("said"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Said> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.text);
				buf.writeInt(p.color);
				buf.writeVarInt(p.manner);
				buf.writeInt(p.tint);
			},
			buf -> new Said(buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readInt(), buf.readVarInt(), buf.readInt()));

		@Override
		public Type<Said> type() {
			return TYPE;
		}
	}

	private Speech() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Said.TYPE, Said.CODEC);
	}

	/**
	 * A bubble over {@code speaker} that only {@code player} sees (a whisper, an animal heard by one ear); nothing is sent to
	 * anyone else, and a player without the mod gets a line of chat.
	 */
	public static void privately(Entity speaker, ServerPlayer player, Component words, int color) {
		// (a goblin's words in its broken English, an old-tongued knight's in the old tongue: Dialects.voiced)
		words = Dialects.voiced(speaker, words);
		LastWords.heard(speaker, player, words);
		if (ServerPlayNetworking.canSend(player, Said.TYPE)) {
			ServerPlayNetworking.send(player, new Said(speaker.getId(), words, color, true));
		} else {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.says", Introductions.called(player, speaker), words).withColor(color));
		}
	}

	/**
	 * (0.7.20) {@code speaker} says {@code words} to {@code player} alone; everyone near sees it too ({@link #overheard}).
	 * (Andy, 2026-11-14: a villager whose tongue he didn't speak said one line in plain English, then went back to her own.)
	 * In the speaker's tongue, as {@link #tell} is: a player who doesn't speak it gets words they don't know. Only what is
	 * meant to be followed by anyone goes through {@link #sayPlainly}.
	 */
	public static void sayTo(ServerLevel level, Entity speaker, ServerPlayer player, Component words, int color) {
		if (speaker instanceof IronGolem) {
			return;
		}
		Component heard = Languages.heard(player, speaker, words);
		LastWords.heard(speaker, player, heard);
		LastWords.toYou(speaker, player, heard);
		if (speaker instanceof net.minecraft.world.entity.LivingEntity living && Languages.understands(player, living)) {
			// (Andy 2026-12-09) a question to them is the open topic between them till it's answered
			OpenTopics.heardTo(living, player, words);
		}
		if (ServerPlayNetworking.canSend(player, Said.TYPE)) {
			ServerPlayNetworking.send(player, new Said(speaker.getId(), heard, color, true));
		} else {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.says", Introductions.called(player, speaker), heard).withColor(color));
		}
		overheard(level, speaker, player, words, color);
	}

	/**
	 * {@code speaker} says {@code words} to {@code player} alone, slowly and simply, with a gesture: a local remarking on a
	 * learner's accent ({@link Languages}), the family that takes a farmhand in ({@link FarmhandWake}). (Andy's pick l4,
	 * 2026-12-18) The gesture is seen by anyone; the words are heard word by word like any others ({@link Languages#heard}).
	 * Everyone near sees it in the speaker's tongue ({@link #overheard}).
	 */
	public static void sayPlainly(ServerLevel level, Entity speaker, ServerPlayer player, Component words, int color) {
		if (speaker instanceof IronGolem) {
			return;
		}
		// (Andy's pick l4, 2026-12-18: the gesture in *stars* or (brackets) is seen by anyone, but the words are still theirs,
		// heard word by word as the player learns the tongue: Languages.heard; a goblin's still broken, Dialects.broken)
		Component plain = Languages.heard(player, speaker, words);
		LastWords.heard(speaker, player, plain);
		LastWords.toYou(speaker, player, plain);
		if (ServerPlayNetworking.canSend(player, Said.TYPE)) {
			ServerPlayNetworking.send(player, new Said(speaker.getId(), plain, color, true));
		} else {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.says", Introductions.called(player, speaker), plain).withColor(color));
		}
		overheard(level, speaker, player, words, color);
	}

	/**
	 * (0.7.51) Words said to {@code player} are seen by everyone near too (a bubble over the speaker's head, in the
	 * speaker's tongue for each of them): anyone can watch a conversation, as with {@link #say}. Bubbles only, no chat.
	 */
	public static void overheard(ServerLevel level, Entity speaker, ServerPlayer player, Component words, int color) {
		if (speaker instanceof IronGolem) {
			return;
		}
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, speaker.getBoundingBox().inflate(OVERHEARD_RANGE))) {
			if (p != player && ServerPlayNetworking.canSend(p, Said.TYPE)) {
				Component heard = Languages.heard(p, speaker, words);
				LastWords.heard(speaker, p, heard);
				ServerPlayNetworking.send(p, new Said(speaker.getId(), heard, color, OVERHEARD, NO_TINT));
			}
		}
	}

	/**
	 * (Andy, 2026-12-15) {@code speaker} mutters {@code words} at or about {@code player}, under their breath: faint over
	 * their head for that player; anyone else within {@code range} sees it as a line said to no one in particular. Not a
	 * question put to them, so no open topic, and not their last words to the player for Reply.
	 */
	public static void mutter(ServerLevel level, Entity speaker, ServerPlayer player, Component words, int color, double range) {
		if (speaker instanceof IronGolem || Hush.hushed(speaker)) {
			return;
		}
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, speaker.getBoundingBox().inflate(range))) {
			if (p != player && Deafened.unheard(p, speaker)) {
				continue;
			}
			Component heard = Languages.heard(p, speaker, words);
			LastWords.heard(speaker, p, heard);
			if (ServerPlayNetworking.canSend(p, Said.TYPE)) {
				ServerPlayNetworking.send(p, new Said(speaker.getId(), heard, color, p == player ? MUTTER : ALOUD, NO_TINT));
			} else if (p == player) {
				p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.says", Introductions.called(p, speaker), heard).withColor(color));
			}
		}
	}

	/**
	 * (0.7.51) {@code speaker} says {@code words} to {@code player}, in a conversation of theirs (an approach, a quest, the
	 * wizard), in the speaker's tongue; everyone near sees it too ({@link #overheard}).
	 */
	public static void tell(ServerLevel level, Entity speaker, @Nullable ServerPlayer player, Component words, int color) {
		if (player == null || speaker instanceof IronGolem) {
			return;
		}
		Component heard = Languages.heard(player, speaker, words);
		LastWords.heard(speaker, player, heard);
		LastWords.toYou(speaker, player, heard);
		Conversations.heard(player, speaker, words);
		if (ServerPlayNetworking.canSend(player, Said.TYPE)) {
			ServerPlayNetworking.send(player, new Said(speaker.getId(), heard, color, true));
		}
		overheard(level, speaker, player, words, color);
	}

	/** (Andy, 2026-12-15) Said aloud, but to you: facing you from this near (blocks), within this many degrees of you. */
	static final double FACING_NEAR = 8.0, FACING_DEGREES = 35.0;
	private static final double FACING_COS = Math.cos(Math.toRadians(FACING_DEGREES));

	/**
	 * (Andy, 2026-12-15) Words said aloud ({@link #say}) are to {@code player} when they name them, when the speaker is
	 * fighting them, or when the speaker faces them from near ({@link #FACING_NEAR}) and no other player is nearer in front.
	 */
	static boolean towardYou(ServerLevel level, Entity speaker, ServerPlayer player, Component words) {
		if (speaker == player) {
			return false;
		}
		if (speaker instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == player) {
			return true;
		}
		// A player's name, display name and shown name are often the same, and Set.of throws on repeats.
		java.util.Set<String> theirs = new java.util.HashSet<>();
		theirs.add(player.getName().getString());
		theirs.add(player.getDisplayName().getString());
		theirs.add(Identities.shownName(player).getString());
		if (names(words, theirs)) {
			return true;
		}
		double near = player.distanceTo(speaker);
		if (near > FACING_NEAR || !facing(speaker, player)) {
			return false;
		}
		for (ServerPlayer other : level.getEntitiesOfClass(ServerPlayer.class, speaker.getBoundingBox().inflate(near))) {
			if (other != player && other != speaker && other.distanceTo(speaker) < near && facing(speaker, other)) {
				return false;
			}
		}
		return true;
	}

	/** {@code speaker}'s head turned toward {@code at}, within {@link #FACING_DEGREES}. */
	private static boolean facing(Entity speaker, Entity at) {
		net.minecraft.world.phys.Vec3 to = at.getEyePosition().subtract(speaker.getEyePosition());
		double length = to.horizontalDistance();
		if (length < 1.0E-3) {
			return true;
		}
		net.minecraft.world.phys.Vec3 look = net.minecraft.world.phys.Vec3.directionFromRotation(0.0F, speaker.getYHeadRot());
		return (to.x * look.x + to.z * look.z) / length >= FACING_COS;
	}

	/** Whether {@code words} name one of {@code names}: as a filled-in part of a line, or a part of its own. */
	private static boolean names(Component words, java.util.Set<String> names) {
		if (words.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t) {
			for (Object arg : t.getArgs()) {
				if (arg instanceof Component c ? names(c, names) : arg != null && names.contains(arg.toString())) {
					return true;
				}
			}
		} else if (words.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain && names.contains(plain.text())) {
			return true;
		}
		for (Component sibling : words.getSiblings()) {
			if (names(sibling, names)) {
				return true;
			}
		}
		return false;
	}

	/** What a quiet word looks like from too far off to make out: dots, in the talk's colour ({@link #quietly}). */
	static final Component DOTS = Component.literal("\u2022 \u2022 \u2022");

	/**
	 * (Andy's pick w1) {@code speaker} says {@code words} quietly, in a talk of {@code tint}: a player within {@code near}, or
	 * sneaking within {@code sneakNear}, reads them; anyone else within {@code range} sees only dots in the talk's colour.
	 * Returns the players who read them.
	 */
	public static java.util.List<ServerPlayer> quietly(ServerLevel level, Entity speaker, Component words, int tint, double range, double near,
		double sneakNear) {
		java.util.List<ServerPlayer> read = new java.util.ArrayList<>();
		if (speaker instanceof IronGolem || Hush.hushed(speaker)) {
			return read;
		}
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, speaker.getBoundingBox().inflate(range))) {
			if (Deafened.unheard(p, speaker)) {
				continue;
			}
			double d = p.distanceToSqr(speaker);
			boolean reads = d <= near * near || p.isShiftKeyDown() && d <= sneakNear * sneakNear;
			Component heard = reads ? Languages.heard(p, speaker, words) : DOTS;
			if (reads) {
				LastWords.heard(speaker, p, heard);
				read.add(p);
			}
			if (ServerPlayNetworking.canSend(p, Said.TYPE)) {
				ServerPlayNetworking.send(p, new Said(speaker.getId(), heard, WHITE, CHAT, tint));
			} else if (reads) {
				p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.says", Introductions.called(p, speaker), heard).withColor(WHITE));
			}
		}
		return read;
	}

	/**
	 * {@code speaker} says {@code words} aloud as a line of a story scene (Jaymo's Powers' scenes): as {@link #say}, and they
	 * keep that scene's mood a while ({@link SceneMood}), so no everyday line of theirs breaks it.
	 */
	public static void scene(ServerLevel level, Entity speaker, Component words, int color, double range) {
		SceneMood.hold(speaker);
		say(level, speaker, words, color, range, NO_TINT);
	}

	/**
	 * {@code speaker} says {@code words} aloud: every player within {@code range} sees it over their head. Andy's pick c3
	 * (2026-12-17): not while they're in a talk or just out of one ({@link Conversations#hushed}): the line is dropped, so
	 * nothing else (a stray, a hunt, chatter, a war call, an idle remark) cuts across what you're talking about. Real danger
	 * is {@link #urgent}; a word answering what you just did to them is {@link #answer}.
	 */
	public static void say(ServerLevel level, Entity speaker, Component words, int color, double range) {
		if (Conversations.hushed(speaker)) {
			return;
		}
		say(level, speaker, words, color, range, NO_TINT);
	}

	/**
	 * (Andy's pick c3) {@code speaker} cries out about real danger (a fire, an attack, a monster among them): said even in a
	 * talk, which it breaks off at once ({@code cause}), so the cry over their head is why.
	 */
	public static void urgent(ServerLevel level, Entity speaker, Component words, int color, double range, CutTalks.Cause cause) {
		Conversations.cried(speaker, cause);
		say(level, speaker, words, color, range, NO_TINT);
	}

	/** As {@link #say}, but said even just after a talk: {@code speaker} answers something the player has just done to them. */
	public static void answer(ServerLevel level, Entity speaker, Component words, int color, double range) {
		say(level, speaker, words, color, range, NO_TINT);
	}

	/**
	 * {@code speaker} says {@code words} aloud to someone, in a talk of theirs: the words stand in a chat box of {@code tint}
	 * (RGB), the same colour as the others' in that talk, so a talk between people reads as one ({@link Chats}).
	 */
	public static void chat(ServerLevel level, Entity speaker, Component words, int tint, double range) {
		chat(level, speaker, words, WHITE, tint, range);
	}

	/** As {@link #chat}, the words themselves in {@code color} (a spat's yellow, a quarrel's red). */
	public static void chat(ServerLevel level, Entity speaker, Component words, int color, int tint, double range) {
		if (Conversations.hushed(speaker)) {
			// ((c3) one talking with you doesn't chat with anyone else meanwhile)
			return;
		}
		say(level, speaker, words, color, range, tint);
	}

	private static void say(ServerLevel level, Entity speaker, Component words, int color, double range, int tint) {
		if (speaker instanceof IronGolem) {
			// (0.5.42) golems never speak
			return;
		}
		if (Hush.hushed(speaker)) {
			// shushed by the one they follow (the ] wheel's Shush): keeping quiet
			return;
		}
		if (speaker instanceof net.minecraft.world.entity.Mob sleeper && (CampNights.asleep(sleeper) || sleeper.isSleeping())) {
			// (Andy, 2026-12-18: "NOONE IN THE CAMP WAS ACTUALLY ASLEEP, THEY WERE STILL MOVING AND SPEAKING ON THE GROUND")
			// asleep, at a camp's night or post or in a bed: nothing said till they're woken (waking clears it first)
			return;
		}
		// a villager's cry ("Help! Thief!") is something they'll tell you about if you ask what's wrong (Outcry)
		Outcry.cried(speaker, words);
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, speaker.getBoundingBox().inflate(range))) {
			// one whose ears ring hears no callouts but from close by
			if (Deafened.unheard(p, speaker)) {
				continue;
			}
			// (0.7.20) in a tongue they don't speak, it's words they don't know
			Component heard = Languages.heard(p, speaker, words);
			// (what they last said in your hearing: the stranger's Confront answers it, IntroTones)
			LastWords.heard(speaker, p, heard);
			if (ServerPlayNetworking.canSend(p, Said.TYPE)) {
				int manner = tint >= 0 ? CHAT : towardYou(level, speaker, p, words) ? TO_YOU : ALOUD;
				ServerPlayNetworking.send(p, new Said(speaker.getId(), heard, color, manner, tint));
			} else {
				// (a client without the mod: chat, as before)
				p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.says", Introductions.called(p, speaker), heard)
					.withColor(color));
			}
		}
	}
}
