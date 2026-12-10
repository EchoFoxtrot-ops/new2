package dev.villagestates;

import dev.villagestates.sim.Era;
import dev.villagestates.sim.Government;
import dev.villagestates.sim.PlayerRecord;
import dev.villagestates.sim.Settlement;
import dev.villagestates.sim.World;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Army {
    /** Сколько проверок (по 2 секунды) нужно удерживать центр. */
    private static final int CAPTURE_STEPS = 15;
    private static final Map<UUID, Integer> CAPTURE = new HashMap<>();

    public static void equip(SoldierEntity soldier, StateData data, Settlement s) {
        equip(soldier, data.world.era(), s.government, soldier.realm());
    }

    private static void equip(SoldierEntity soldier, Era era, Government government, String realm) {
        ServerLevel level = (ServerLevel) soldier.level();
        boolean archer = soldier.getRandom().nextBoolean();
        Item weapon = Items.WOODEN_SWORD;
        Item helmet = null;
        ItemStack gun = ItemStack.EMPTY;
        switch (era) {
            case WOOD -> {
            }
            case IRON -> {
                weapon = archer ? Items.BOW : Items.IRON_SWORD;
                helmet = Items.CHAINMAIL_HELMET;
            }
            case MEDIEVAL, INDUSTRIAL -> {
                weapon = archer ? Items.BOW : Items.IRON_SWORD;
                helmet = Items.IRON_HELMET;
            }
            case FIREARMS -> {
                String id = switch (government) {
                    case COMMUNISM -> "ak47";
                    case TOTALITARIAN -> "m870";
                    default -> "kar98";
                };
                gun = Guns.create(level.registryAccess(), id);
                weapon = Items.BOW;
                helmet = Items.IRON_HELMET;
            }
        }
        soldier.setItemSlot(EquipmentSlot.MAINHAND, gun.isEmpty() ? new ItemStack(weapon) : gun);
        ItemStack coat = new ItemStack(Items.LEATHER_CHESTPLATE);
        coat.set(DataComponents.DYED_COLOR, new DyedItemColor(World.color(realm), false));
        soldier.setItemSlot(EquipmentSlot.CHEST, coat);
        soldier.setItemSlot(EquipmentSlot.HEAD, helmet == null ? ItemStack.EMPTY : new ItemStack(helmet));
        for (EquipmentSlot slot : EquipmentSlot.values()) soldier.setDropChance(slot, 0);
        soldier.setCustomName(Component.literal("Солдат · " + realm));
    }

    @Nullable
    private static SoldierEntity spawn(ServerLevel level, BlockPos near, StateData data, String realm,
                                       Government government, String home, @Nullable UUID owner) {
        int x = near.getX() + level.random.nextInt(9) - 4;
        int z = near.getZ() + level.random.nextInt(9) - 4;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        // Под крышей или в пещере не прыгаем на самый верх.
        if (owner != null && Math.abs(y - near.getY()) > 6) {
            x = near.getX();
            y = near.getY();
            z = near.getZ();
        }
        SoldierEntity soldier = VillageStates.SOLDIER.get().create(level);
        if (soldier == null) return null;
        soldier.moveTo(x + 0.5, y, z + 0.5, level.random.nextFloat() * 360, 0);
        soldier.enlist(realm, home, owner, new BlockPos(x, y, z));
        equip(soldier, data.world.era(), government, realm);
        level.addFreshEntity(soldier);
        return soldier;
    }

    private static List<SoldierEntity> garrisonOf(ServerLevel level, Settlement s, BlockPos center) {
        return level.getEntitiesOfClass(SoldierEntity.class, new AABB(center).inflate(80, 64, 80),
                e -> e.isAlive() && e.isGarrison() && e.home().equals(s.name));
    }

    private static BlockPos center(ServerLevel level, Settlement s) {
        return new BlockPos(s.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x, s.z), s.z);
    }

    /** Раз в день выставляет гарнизон, когда игрок рядом. */
    public static void garrison(ServerPlayer player, StateData data) {
        ServerLevel level = player.serverLevel();
        for (Settlement s : data.world.settlements) {
            if (s.garrisonDay == data.world.day) continue;
            if (Math.hypot(player.getX() - s.x, player.getZ() - s.z) > 64) continue;
            if (!level.hasChunk(s.x >> 4, s.z >> 4)) continue;
            BlockPos center = center(level, s);
            int wanted = Math.min(10, Math.max(2, s.military(data.world.era()) / 2));
            for (int i = garrisonOf(level, s, center).size(); i < wanted; i++) {
                spawn(level, center, data, s.realm, s.government, s.name, null);
            }
            s.garrisonDay = data.world.day;
            data.setDirty();
        }
    }

    /** Захват: враг стоит в центре, а защитников не осталось. */
    public static void capture(ServerPlayer player, StateData data) {
        PlayerRecord record = data.player(player.getUUID());
        ServerLevel level = player.serverLevel();
        Settlement target = null;
        if (record.inRealm() && !player.isSpectator()) {
            for (Settlement s : data.world.settlements) {
                if (data.world.atWar(record.realm, s.realm)
                        && Math.hypot(player.getX() - s.x, player.getZ() - s.z) <= 24) {
                    target = s;
                    break;
                }
            }
        }
        if (target == null || target.garrisonDay != data.world.day) {
            CAPTURE.remove(player.getUUID());
            return;
        }
        if (!garrisonOf(level, target, center(level, target)).isEmpty()) {
            CAPTURE.remove(player.getUUID());
            player.displayClientMessage(Component.literal("Сначала разбейте защитников " + target.name), true);
            return;
        }
        int step = CAPTURE.merge(player.getUUID(), 1, Integer::sum);
        player.displayClientMessage(Component.literal(
                "Захват " + target.name + ": " + step * 100 / CAPTURE_STEPS + "%"), true);
        if (step < CAPTURE_STEPS) return;
        CAPTURE.remove(player.getUUID());
        List<String> news = new java.util.ArrayList<>();
        data.world.capture(target, record.realm, news);
        record.merit += 40;
        data.world.cleanup(news);
        news.forEach(line -> ServerEvents.broadcast(level.getServer(), line));
        data.setDirty();
    }

    public static int count(ServerPlayer player) {
        return nearbyOwned(player, 128).size();
    }

    public static List<SoldierEntity> nearbyOwned(ServerPlayer player, double range) {
        return player.serverLevel().getEntitiesOfClass(SoldierEntity.class,
                player.getBoundingBox().inflate(range), e -> e.isAlive() && e.ownedBy(player.getUUID()));
    }

    public static void recruit(ServerPlayer player, StateData data, Settlement from, int amount) {
        PlayerRecord record = data.player(player.getUUID());
        for (int i = 0; i < amount; i++) {
            spawn(player.serverLevel(), player.blockPosition(), data, record.realm,
                    from.government, "", player.getUUID());
        }
    }
}
