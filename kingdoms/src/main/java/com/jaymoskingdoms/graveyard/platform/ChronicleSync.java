// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.platform;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.chronicle.Chronicle;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public record ChronicleSync(Set<String> found, @Nullable String newlyFound) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ChronicleSync> TYPE = new CustomPacketPayload.Type<>(Graveyard.id("chronicle"));

    public static final StreamCodec<FriendlyByteBuf, ChronicleSync> STREAM_CODEC = StreamCodec.of(ChronicleSync::write, ChronicleSync::read);

    @Override
    public CustomPacketPayload.Type<ChronicleSync> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, Collection<String> found, @Nullable String newlyFound) {
        ServerPlayNetworking.send(player, new ChronicleSync(new LinkedHashSet<>(found), newlyFound));
    }

    private static void write(FriendlyByteBuf buf, ChronicleSync payload) {
        List<String> valid = payload.found().stream()
                .filter(Chronicle::isValidId)
                .toList();
        buf.writeVarInt(valid.size());
        valid.forEach(buf::writeUtf);
        boolean sendNew = Chronicle.isValidId(payload.newlyFound());
        buf.writeBoolean(sendNew);

        if (sendNew) {
            buf.writeUtf(payload.newlyFound());
        }
    }

    private static ChronicleSync read(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        Set<String> found = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) {
            found.add(buf.readUtf());
        }
        String newlyFound = buf.readBoolean() ? buf.readUtf() : null;
        return new ChronicleSync(found, newlyFound);
    }
}
