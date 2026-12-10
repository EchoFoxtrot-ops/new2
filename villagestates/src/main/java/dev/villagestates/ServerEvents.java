package dev.villagestates;

import dev.villagestates.sim.Culture;
import dev.villagestates.sim.PlayerRecord;
import dev.villagestates.sim.Settlement;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

@EventBusSubscriber(modid = VillageStates.MOD_ID)
public final class ServerEvents {
    private static final Random RANDOM = new Random();
    /** На чьей территории игрок был в прошлый раз. */
    private static final Map<UUID, String> LAST_TERRITORY = new HashMap<>();

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 40 != 0) return;
        StateData data = StateData.get(server);

        long gameDay = server.overworld().getDayTime() / 24000L;
        if (data.lastGameDay < 0 || gameDay < data.lastGameDay) {
            data.lastGameDay = gameDay;
            data.setDirty();
        } else if (gameDay > data.lastGameDay) {
            int passed = (int) Math.min(5, gameDay - data.lastGameDay);
            data.lastGameDay = gameDay;
            advance(server, data, passed);
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.serverLevel();
            if (level.dimension() != Level.OVERWORLD) continue;
            discover(level, player.blockPosition(), data);
            announceTerritory(player, data);
            Army.garrison(player, data);
            Buildings.tick(player, data);
            Army.capture(player, data);
            checkQuest(player, data);
        }
    }

    public static void advance(MinecraftServer server, StateData data, int days) {
        for (int i = 0; i < days; i++) {
            List<String> news = data.world.advanceDay(RANDOM);
            for (String line : news) broadcast(server, line);
        }
        data.setDirty();
    }

    public static void broadcast(MinecraftServer server, String text) {
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("[Хроника] " + text).withStyle(ChatFormatting.GOLD), false);
    }

    private static void checkQuest(ServerPlayer player, StateData data) {
        PlayerRecord record = data.player(player.getUUID());
        int merit = 0;
        if (record.quest == PlayerRecord.Quest.CAPTURE) {
            Settlement target = data.world.byName(record.target);
            if (target == null) record.clearQuest();
            else if (target.realm.equals(record.realm)) merit = 100;
        } else if (record.quest == PlayerRecord.Quest.KILL && record.progress >= PlayerRecord.KILL_GOAL) {
            merit = 60;
        }
        if (merit == 0) return;
        record.merit += merit;
        record.clearQuest();
        data.setDirty();
        ItemStack reward = new ItemStack(Items.EMERALD, merit / 10);
        if (!player.getInventory().add(reward)) player.drop(reward, false);
        player.sendSystemMessage(Component.literal("Задание выполнено! Заслуги +" + merit
                + ", звание: " + record.rank()).withStyle(ChatFormatting.GREEN));
    }

    private static void discover(ServerLevel level, BlockPos pos, StateData data) {
        StructureStart village = level.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE);
        if (!village.isValid()) return;
        BlockPos center = village.getBoundingBox().getCenter();
        if (data.world.near(center.getX(), center.getZ()) != null) return;

        Settlement s = data.world.found(cultureAt(level, pos), center.getX(), center.getZ(), RANDOM);
        data.setDirty();
        broadcast(level.getServer(), "Открыто поселение " + s.name + " (" + s.culture.title + ").");
    }

    public static Culture cultureAt(ServerLevel level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        if (biome.is(Biomes.DESERT) || biome.is(BiomeTags.IS_SAVANNA) || biome.is(BiomeTags.IS_BADLANDS)) {
            return Culture.DESERT;
        }
        if (biome.is(Biomes.SNOWY_PLAINS) || biome.is(BiomeTags.IS_TAIGA)) return Culture.NORTH;
        return Culture.FOREST;
    }

    private static void announceTerritory(ServerPlayer player, StateData data) {
        BlockPos pos = player.blockPosition();
        Settlement owner = data.world.ownerOfChunk(pos.getX() >> 4, pos.getZ() >> 4);
        String name = owner == null ? "" : owner.name;
        String previous = LAST_TERRITORY.put(player.getUUID(), name);
        if (name.equals(previous) || (previous == null && name.isEmpty())) return;
        String text = owner == null ? "Ничейные земли"
                : "Территория: " + owner.name + " · " + owner.government.title;
        player.displayClientMessage(Component.literal(text), true);
    }
}
