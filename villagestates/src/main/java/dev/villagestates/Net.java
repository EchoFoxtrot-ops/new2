package dev.villagestates;

import dev.villagestates.client.ClientSetup;
import dev.villagestates.sim.PlayerRecord;
import dev.villagestates.sim.Settlement;
import dev.villagestates.sim.World;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;

public final class Net {
    /** Клиент просит карту. */
    public record MapRequest() implements CustomPacketPayload {
        public static final Type<MapRequest> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(VillageStates.MOD_ID, "map_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapRequest> CODEC =
                StreamCodec.unit(new MapRequest());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Entry(String name, String realm, String culture, String government, int x, int z,
                        int radius, int population, int military, boolean enemy) {
    }

    /** Сервер присылает всё, что нужно нарисовать. */
    public record MapData(int day, String era, String myRealm, List<Entry> entries, List<String> wars)
            implements CustomPacketPayload {
        public static final Type<MapData> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(VillageStates.MOD_ID, "map_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapData> CODEC =
                StreamCodec.of(MapData::write, MapData::read);

        private static void write(RegistryFriendlyByteBuf buf, MapData data) {
            buf.writeVarInt(data.day);
            buf.writeUtf(data.era);
            buf.writeUtf(data.myRealm);
            buf.writeVarInt(data.entries.size());
            for (Entry e : data.entries) {
                buf.writeUtf(e.name);
                buf.writeUtf(e.realm);
                buf.writeUtf(e.culture);
                buf.writeUtf(e.government);
                buf.writeInt(e.x);
                buf.writeInt(e.z);
                buf.writeVarInt(e.radius);
                buf.writeVarInt(e.population);
                buf.writeVarInt(e.military);
                buf.writeBoolean(e.enemy);
            }
            buf.writeVarInt(data.wars.size());
            for (String war : data.wars) buf.writeUtf(war);
        }

        private static MapData read(RegistryFriendlyByteBuf buf) {
            int day = buf.readVarInt();
            String era = buf.readUtf();
            String myRealm = buf.readUtf();
            int count = buf.readVarInt();
            List<Entry> entries = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                entries.add(new Entry(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readUtf(),
                        buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readBoolean()));
            }
            int warCount = buf.readVarInt();
            List<String> wars = new ArrayList<>();
            for (int i = 0; i < warCount; i++) wars.add(buf.readUtf());
            return new MapData(day, era, myRealm, entries, wars);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(MapRequest.TYPE, MapRequest.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) sendMap(player);
                }));
        registrar.playToClient(MapData.TYPE, MapData.CODEC, (payload, context) ->
                context.enqueueWork(() -> ClientSetup.openMap(payload)));
    }

    public static void sendMap(ServerPlayer player) {
        StateData data = StateData.get(player.server);
        World world = data.world;
        PlayerRecord record = data.player(player.getUUID());
        List<Entry> entries = new ArrayList<>();
        for (Settlement s : world.settlements) {
            entries.add(new Entry(s.name, s.realm, s.culture.title, s.government.title, s.x, s.z,
                    s.radius(), s.population, s.military(world.era()), world.atWar(record.realm, s.realm)));
        }
        List<String> wars = new ArrayList<>();
        world.relations.forEach((key, relation) -> {
            if (relation.war) wars.add(key.replace(World.SEPARATOR, " × "));
        });
        PacketDistributor.sendToPlayer(player,
                new MapData(world.day, world.era().title, record.realm, entries, wars));
    }
}
