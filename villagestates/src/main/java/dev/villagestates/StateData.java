package dev.villagestates;

import dev.villagestates.sim.Culture;
import dev.villagestates.sim.Government;
import dev.villagestates.sim.PlayerRecord;
import dev.villagestates.sim.Relation;
import dev.villagestates.sim.Settlement;
import dev.villagestates.sim.World;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Сохраняет симуляцию вместе с миром. */
public final class StateData extends SavedData {
    public final World world = new World();
    /** Последний увиденный игровой день, -1 пока не известен. */
    public long lastGameDay = -1;

    public PlayerRecord player(java.util.UUID id) {
        return world.players.computeIfAbsent(id.toString(), k -> new PlayerRecord());
    }

    public static StateData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(StateData::new, StateData::load), VillageStates.MOD_ID);
    }

    private static StateData load(CompoundTag tag, HolderLookup.Provider registries) {
        StateData data = new StateData();
        data.world.day = tag.getInt("day");
        data.lastGameDay = tag.getLong("lastGameDay");
        ListTag list = tag.getList("settlements", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            Settlement s = new Settlement(t.getString("name"), Culture.valueOf(t.getString("culture")),
                    t.getInt("x"), t.getInt("z"));
            s.government = Government.valueOf(t.getString("government"));
            s.population = t.getInt("population");
            s.food = t.getDouble("food");
            s.wood = t.getDouble("wood");
            s.iron = t.getDouble("iron");
            s.stability = t.getDouble("stability");
            s.rebellions = t.getInt("rebellions");
            if (t.contains("realm")) s.realm = t.getString("realm");
            s.built = t.getInt("built");
            s.garrisonDay = t.getInt("garrisonDay");
            data.world.settlements.add(s);
        }
        CompoundTag relations = tag.getCompound("relations");
        for (String key : relations.getAllKeys()) {
            CompoundTag t = relations.getCompound(key);
            Relation r = new Relation();
            r.score = t.getInt("score");
            r.war = t.getBoolean("war");
            r.alliance = t.getBoolean("alliance");
            r.since = t.getInt("since");
            data.world.relations.put(key, r);
        }
        CompoundTag players = tag.getCompound("players");
        for (String key : players.getAllKeys()) {
            CompoundTag t = players.getCompound(key);
            PlayerRecord p = new PlayerRecord();
            p.realm = t.getString("realm");
            p.ruler = t.getBoolean("ruler");
            p.merit = t.getInt("merit");
            p.quest = PlayerRecord.Quest.valueOf(t.getString("quest"));
            p.target = t.getString("target");
            p.progress = t.getInt("progress");
            data.world.players.put(key, p);
        }
        CompoundTag protection = tag.getCompound("protected");
        for (String key : protection.getAllKeys()) {
            data.world.protectedUntil.put(key, protection.getInt(key));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("day", world.day);
        tag.putLong("lastGameDay", lastGameDay);
        ListTag list = new ListTag();
        for (Settlement s : world.settlements) {
            CompoundTag t = new CompoundTag();
            t.putString("name", s.name);
            t.putString("culture", s.culture.name());
            t.putString("government", s.government.name());
            t.putInt("x", s.x);
            t.putInt("z", s.z);
            t.putInt("population", s.population);
            t.putDouble("food", s.food);
            t.putDouble("wood", s.wood);
            t.putDouble("iron", s.iron);
            t.putDouble("stability", s.stability);
            t.putInt("rebellions", s.rebellions);
            t.putString("realm", s.realm);
            t.putInt("built", s.built);
            t.putInt("garrisonDay", s.garrisonDay);
            list.add(t);
        }
        tag.put("settlements", list);
        CompoundTag relations = new CompoundTag();
        world.relations.forEach((key, r) -> {
            CompoundTag t = new CompoundTag();
            t.putInt("score", r.score);
            t.putBoolean("war", r.war);
            t.putBoolean("alliance", r.alliance);
            t.putInt("since", r.since);
            relations.put(key, t);
        });
        tag.put("relations", relations);
        CompoundTag players = new CompoundTag();
        world.players.forEach((key, p) -> {
            CompoundTag t = new CompoundTag();
            t.putString("realm", p.realm);
            t.putBoolean("ruler", p.ruler);
            t.putInt("merit", p.merit);
            t.putString("quest", p.quest.name());
            t.putString("target", p.target);
            t.putInt("progress", p.progress);
            players.put(key, t);
        });
        tag.put("players", players);
        CompoundTag protection = new CompoundTag();
        world.protectedUntil.forEach(protection::putInt);
        tag.put("protected", protection);
        return tag;
    }
}
